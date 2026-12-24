import {
  SseEventParser,
  parseConnectedPayload,
  parseHeartbeatPayload,
  parseNotification,
} from './notifications'
import type {
  NotificationConnectedPayload,
  ParsedSseEvent,
  RealtimeNotification,
} from './notifications'

export type NotificationStreamState =
  | 'idle'
  | 'connecting'
  | 'connected'
  | 'reconnecting'
  | 'closed'

export interface NotificationStreamCallbacks {
  onStateChange?: (state: NotificationStreamState, error?: string) => void
  onConnected?: (payload: NotificationConnectedPayload) => void
  onNotification?: (notification: RealtimeNotification, eventId: string | null) => void
  onHeartbeat?: (time: string) => void
  onLastEventId?: (eventId: string) => void
}

export type StreamTimeoutScheduler = (handler: () => void, timeout: number) => unknown
export type StreamTimeoutCanceller = (handle: unknown) => void

export interface NotificationStreamOptions {
  url?: string
  fetchImpl?: typeof fetch
  getToken: () => string | null
  refreshAccessToken?: () => Promise<string | null>
  getLastEventId?: () => string | null
  callbacks: NotificationStreamCallbacks
  reconnectBaseDelayMs?: number
  reconnectMaxDelayMs?: number
  random?: () => number
  setTimeoutImpl?: StreamTimeoutScheduler
  clearTimeoutImpl?: StreamTimeoutCanceller
  heartbeatWatchdogMultiplier?: number
}

const DEFAULT_URL = '/api/v1/notifications/stream'
const DEFAULT_RECONNECT_BASE_MS = 1000
const DEFAULT_RECONNECT_MAX_MS = 15_000
const DEFAULT_HEARTBEAT_SECONDS = 20

/**
 * 基于 fetch + ReadableStream 的 SSE 客户端（Task6.5）。
 *
 * <p>浏览器原生 EventSource 无法携带 Authorization 请求头，因此这里使用 fetch 流自行解析
 * SSE，并在收到 {@code connected} 事件后启动心跳看门狗；连接断开或心跳超时按指数退避重连，
 * 重连请求自动携带 {@code Last-Event-ID} 让服务端回放遗漏通知。</p>
 */
export class NotificationStreamClient {
  private readonly options: NotificationStreamOptions
  private readonly parser = new SseEventParser()
  private running = false
  private connecting = false
  private state: NotificationStreamState = 'idle'
  private attempt = 0
  private heartbeatIntervalSeconds = DEFAULT_HEARTBEAT_SECONDS
  private timeoutMessage: string | null = null
  private abortController: AbortController | null = null
  private reconnectTimer: unknown = null
  private watchdogTimer: unknown = null

  constructor(options: NotificationStreamOptions) {
    this.options = options
  }

  start(): void {
    if (this.running) return
    this.running = true
    this.attempt = 0
    this.timeoutMessage = null
    this.parser.reset()
    if (typeof window !== 'undefined') {
      window.addEventListener('online', this.handleOnline)
    }
    void this.connect()
  }

  stop(): void {
    if (!this.running && this.state === 'idle') return
    this.running = false
    if (typeof window !== 'undefined') {
      window.removeEventListener('online', this.handleOnline)
    }
    this.clearReconnectTimer()
    this.clearWatchdog()
    this.abortController?.abort()
    this.abortController = null
    this.parser.reset()
    this.setState('idle')
  }

  reconnectNow(): void {
    if (!this.running || this.connecting) return
    if (this.state !== 'reconnecting') return
    this.clearReconnectTimer()
    void this.connect()
  }

  private readonly handleOnline = () => {
    if (!this.running) return
    if (this.state === 'reconnecting') {
      this.reconnectNow()
    }
  }

  private async connect(): Promise<void> {
    if (!this.running || this.connecting) return
    const token = this.options.getToken()
    if (!token) {
      this.closeWithError('登录状态已过期，请重新登录')
      return
    }
    this.connecting = true
    const controller = new AbortController()
    this.abortController = controller
    this.timeoutMessage = null
    this.setState(this.attempt > 0 ? 'reconnecting' : 'connecting')

    try {
      let response = await this.requestStream(token, controller.signal)
      if (response.status === 401) {
        const refreshed = this.options.refreshAccessToken
          ? await this.options.refreshAccessToken()
          : null
        if (!this.running || controller.signal.aborted) return
        if (!refreshed) {
          this.closeWithError('登录状态已过期，请重新登录')
          return
        }
        response = await this.requestStream(refreshed, controller.signal)
      }
      if (response.status === 401) {
        this.closeWithError('登录状态已过期，请重新登录')
        return
      }
      if (response.status === 403) {
        this.closeWithError('当前账号无权订阅实时通知')
        return
      }
      if (!response.ok || !response.body) {
        throw new Error(`实时通知服务响应异常（HTTP ${response.status}）`)
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      this.parser.reset()
      while (this.running && !controller.signal.aborted) {
        const { value, done } = await reader.read()
        if (done) break
        if (!value) continue
        this.touchWatchdog()
        const text = decoder.decode(value, { stream: true })
        for (const event of this.parser.feed(text)) {
          this.handleEvent(event)
        }
      }
      if (!this.running || controller.signal.aborted) return
      throw new Error('实时通知连接已断开')
    } catch (error) {
      if (!this.running) return
      const message =
        this.timeoutMessage ??
        this.describeError(error, controller.signal.aborted)
      this.timeoutMessage = null
      this.scheduleReconnect(message)
    } finally {
      this.connecting = false
      if (this.abortController === controller) {
        this.abortController = null
        this.clearWatchdog()
      }
    }
  }

  private requestStream(token: string, signal: AbortSignal): Promise<Response> {
    const headers: Record<string, string> = {
      Accept: 'text/event-stream',
      Authorization: `Bearer ${token}`,
      'Cache-Control': 'no-cache',
    }
    const lastEventId = this.options.getLastEventId?.()
    if (lastEventId) {
      headers['Last-Event-ID'] = lastEventId
    }
    const fetchImpl = this.options.fetchImpl ?? fetch
    return fetchImpl(this.options.url ?? DEFAULT_URL, {
      method: 'GET',
      headers,
      signal,
      cache: 'no-store',
    })
  }

  private handleEvent(event: ParsedSseEvent): void {
    if (!this.running) return
    if (event.event === 'connected') {
      const payload = parseConnectedPayload(event.data)
      if (!payload) return
      this.heartbeatIntervalSeconds = payload.heartbeatIntervalSeconds
      this.attempt = 0
      this.timeoutMessage = null
      this.setState('connected')
      this.touchWatchdog(payload.heartbeatIntervalSeconds)
      this.options.callbacks.onConnected?.(payload)
      return
    }
    if (event.event === 'notification') {
      const notification = parseNotification(event.data)
      if (!notification) return
      const eventId = event.id || notification.id
      this.options.callbacks.onLastEventId?.(eventId)
      this.touchWatchdog()
      this.options.callbacks.onNotification?.(notification, eventId)
      return
    }
    if (event.event === 'heartbeat') {
      const payload = parseHeartbeatPayload(event.data)
      if (payload) {
        this.options.callbacks.onHeartbeat?.(payload.time)
      }
      this.touchWatchdog()
    }
  }

  private touchWatchdog(seconds = this.heartbeatIntervalSeconds): void {
    this.clearWatchdog()
    if (!this.running) return
    const multiplier = this.options.heartbeatWatchdogMultiplier ?? 2.5
    const delay = Math.max(1_000, Math.round(seconds * multiplier * 1000))
    this.watchdogTimer = this.schedule(() => {
      this.watchdogTimer = null
      if (!this.running) return
      this.timeoutMessage = '实时通知心跳超时，正在重连'
      this.abortController?.abort()
    }, delay)
  }

  private scheduleReconnect(message: string): void {
    if (!this.running) return
    this.clearWatchdog()
    this.clearReconnectTimer()
    this.setState('reconnecting', message)
    const base = Math.max(1, this.options.reconnectBaseDelayMs ?? DEFAULT_RECONNECT_BASE_MS)
    const max = Math.max(base, this.options.reconnectMaxDelayMs ?? DEFAULT_RECONNECT_MAX_MS)
    const backoff = Math.min(max, base * 2 ** Math.min(this.attempt, 10))
    const jitterCap = Math.min(backoff * 0.25, 1000)
    const random = this.options.random ?? Math.random
    const jitter = Math.round(random() * jitterCap)
    const delay = Math.min(max, backoff + jitter)
    this.attempt += 1
    this.reconnectTimer = this.schedule(() => {
      this.reconnectTimer = null
      void this.connect()
    }, delay)
  }

  private closeWithError(message: string): void {
    this.running = false
    if (typeof window !== 'undefined') {
      window.removeEventListener('online', this.handleOnline)
    }
    this.clearReconnectTimer()
    this.clearWatchdog()
    this.abortController?.abort()
    this.abortController = null
    this.setState('closed', message)
  }

  private describeError(error: unknown, aborted: boolean): string {
    if (aborted) return '实时通知连接中断，正在重连'
    if (error instanceof Error && error.message) {
      if (/failed to fetch|fetch failed|networkerror|load failed/i.test(error.message)) {
        return '无法连接实时通知服务'
      }
      return error.message
    }
    return '无法连接实时通知服务'
  }

  private schedule(handler: () => void, timeout: number): unknown {
    if (this.options.setTimeoutImpl) {
      return this.options.setTimeoutImpl(handler, timeout)
    }
    return setTimeout(handler, timeout)
  }

  private cancel(handle: unknown): void {
    if (handle === null || handle === undefined) return
    if (this.options.clearTimeoutImpl) {
      this.options.clearTimeoutImpl(handle)
      return
    }
    clearTimeout(handle as ReturnType<typeof setTimeout>)
  }

  private clearReconnectTimer(): void {
    if (this.reconnectTimer !== null) {
      this.cancel(this.reconnectTimer)
      this.reconnectTimer = null
    }
  }

  private clearWatchdog(): void {
    if (this.watchdogTimer !== null) {
      this.cancel(this.watchdogTimer)
      this.watchdogTimer = null
    }
  }

  private setState(next: NotificationStreamState, error?: string): void {
    this.state = next
    this.options.callbacks.onStateChange?.(next, error)
  }
}