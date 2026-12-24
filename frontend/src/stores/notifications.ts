import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { getSession } from '@/api/session'
import { refreshAccessToken } from '@/api/http'
import { normalizeNotificationTone } from '@/api/notifications'
import type { NotificationTone, RealtimeNotification } from '@/api/notifications'
import { NotificationStreamClient } from '@/api/notificationStream'
import type {
  NotificationStreamState,
  NotificationStreamOptions,
  StreamTimeoutCanceller,
  StreamTimeoutScheduler,
} from '@/api/notificationStream'
import { useToast } from '@/design-system/toast'

export const MAX_SESSION_NOTIFICATIONS = 50
export const REALTIME_TOAST_DURATION = 8000

export interface SessionNotification extends RealtimeNotification {
  read: boolean
}

export interface StartNotificationStreamOptions {
  url?: string
  fetchImpl?: typeof fetch
  getToken?: () => string | null
  refreshAccessToken?: () => Promise<string | null>
  reconnectBaseDelayMs?: number
  reconnectMaxDelayMs?: number
  random?: () => number
  setTimeoutImpl?: StreamTimeoutScheduler
  clearTimeoutImpl?: StreamTimeoutCanceller
  heartbeatWatchdogMultiplier?: number
}

type NotificationActionHandler = (url: string) => void

/**
 * 当前会话实时通知中心（Task6.5）：维护 SSE 连接状态、最近 50 条通知、未读数与 Dynamic Island toast。
 *
 * <p>通知仅保存在当前页面会话内（不持久化），完整持久化消息中心由后续 Task7.1 提供；
 * 断线后由 SSE 客户端携带 Last-Event-ID 回放服务端缓冲期内遗漏的通知。</p>
 */
export const useNotificationStore = defineStore('notifications', () => {
  const items = ref<SessionNotification[]>([])
  const state = ref<NotificationStreamState>('idle')
  const lastError = ref('')
  const lastEventId = ref<string | null>(null)
  const lastConnectedAt = ref<string | null>(null)
  const heartbeatAt = ref<string | null>(null)

  const toast = useToast()
  let client: NotificationStreamClient | null = null
  let actionHandler: NotificationActionHandler | null = null

  const unreadCount = computed(() => items.value.filter((item) => !item.read).length)

  function setActionHandler(handler: NotificationActionHandler | null): void {
    actionHandler = handler
  }

  function pushRealtimeToast(item: SessionNotification): void {
    const tone: NotificationTone = normalizeNotificationTone(item.tone)
    const actionLabel = item.actionLabel?.trim() || '查看详情'
    const hasAction = Boolean(item.actionUrl)
    toast.push({
      id: `realtime-${item.id}`,
      title: item.title,
      description: item.description,
      tone,
      duration: REALTIME_TOAST_DURATION,
      ...(hasAction
        ? {
            actionLabel,
            onAction: () => {
              markRead(item.id)
              if (item.actionUrl) actionHandler?.(item.actionUrl)
            },
          }
        : {}),
    })
  }

  function receiveNotification(notification: RealtimeNotification): boolean {
    if (!notification?.id || !notification.title) return false
    if (items.value.some((item) => item.id === notification.id)) return false
    const item: SessionNotification = {
      ...notification,
      tone: normalizeNotificationTone(notification.tone),
      read: false,
    }
    items.value = [item, ...items.value].slice(0, MAX_SESSION_NOTIFICATIONS)
    pushRealtimeToast(item)
    return true
  }

  function markRead(id: string): void {
    const target = items.value.find((item) => item.id === id)
    if (!target || target.read) return
    target.read = true
  }

  function markAllRead(): void {
    for (const item of items.value) {
      item.read = true
    }
  }

  function reset(): void {
    items.value = []
    toast.clear()
    state.value = 'idle'
    lastError.value = ''
    lastEventId.value = null
    lastConnectedAt.value = null
    heartbeatAt.value = null
  }

  function start(options: StartNotificationStreamOptions = {}): void {
    if (client) return
    const streamOptions: NotificationStreamOptions = {
      url: options.url,
      fetchImpl: options.fetchImpl,
      getToken: options.getToken ?? (() => getSession()?.accessToken ?? null),
      refreshAccessToken: options.refreshAccessToken ?? refreshAccessToken,
      getLastEventId: () => lastEventId.value,
      reconnectBaseDelayMs: options.reconnectBaseDelayMs,
      reconnectMaxDelayMs: options.reconnectMaxDelayMs,
      random: options.random,
      setTimeoutImpl: options.setTimeoutImpl,
      clearTimeoutImpl: options.clearTimeoutImpl,
      heartbeatWatchdogMultiplier: options.heartbeatWatchdogMultiplier,
      callbacks: {
        onStateChange: (next, error) => {
          state.value = next
          if (error !== undefined) {
            lastError.value = error
          } else if (next === 'connected') {
            lastError.value = ''
          }
        },
        onConnected: (payload) => {
          lastConnectedAt.value = payload.serverTime
          heartbeatAt.value = payload.serverTime
        },
        onHeartbeat: (time) => {
          heartbeatAt.value = time
        },
        onLastEventId: (eventId) => {
          lastEventId.value = eventId
        },
        onNotification: (notification, eventId) => {
          if (eventId) lastEventId.value = eventId
          receiveNotification(notification)
        },
      },
    }
    client = new NotificationStreamClient(streamOptions)
    client.start()
  }

  function stop(clearData = false): void {
    const active = client
    client = null
    active?.stop()
    state.value = 'idle'
    lastError.value = ''
    if (clearData) reset()
  }

  function reconnectNow(): void {
    client?.reconnectNow()
  }

  return {
    items,
    state,
    lastError,
    lastEventId,
    lastConnectedAt,
    heartbeatAt,
    unreadCount,
    setActionHandler,
    receiveNotification,
    markRead,
    markAllRead,
    reset,
    start,
    stop,
    reconnectNow,
  }
})