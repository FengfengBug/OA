import { describe, expect, it, vi } from 'vitest'
import { NotificationStreamClient } from '@/api/notificationStream'
import type {
  NotificationStreamCallbacks,
  NotificationStreamOptions,
} from '@/api/notificationStream'

const encoder = new TextEncoder()

interface ScheduledTask {
  id: number
  fn: () => void
  delay: number
  cleared: boolean
}

function createScheduler() {
  let sequence = 0
  const tasks: ScheduledTask[] = []
  return {
    tasks,
    setTimeoutImpl: (fn: () => void, delay: number) => {
      const task: ScheduledTask = { id: ++sequence, fn, delay, cleared: false }
      tasks.push(task)
      return task
    },
    clearTimeoutImpl: (handle: unknown) => {
      ;(handle as ScheduledTask).cleared = true
    },
    active: () => tasks.filter((task) => !task.cleared),
    lastActive: () => tasks.filter((task) => !task.cleared).at(-1),
    runLast: () => {
      const task = tasks.filter((item) => !item.cleared).at(-1)
      if (!task) throw new Error('no active scheduled task')
      task.cleared = true
      task.fn()
    },
  }
}

interface StreamCall {
  url: string
  headers: Headers
  signal: AbortSignal | undefined
  push: (text: string) => void
  close: () => void
  error: (reason?: unknown) => void
}

function createMockFetch(initialStatuses: number[] = []) {
  const statuses = [...initialStatuses]
  const calls: StreamCall[] = []
  const fetchImpl = vi.fn((input: string | URL | Request, init?: RequestInit) => {
    const status = statuses.shift() ?? 200
    const headers = new Headers(init?.headers)
    const signal = init?.signal ?? undefined
    const url = String(input)
    if (status !== 200) {
      const call: StreamCall = {
        url,
        headers,
        signal,
        push: () => undefined,
        close: () => undefined,
        error: () => undefined,
      }
      calls.push(call)
      return Promise.resolve(
        new Response(JSON.stringify({ code: status * 100, message: 'error', data: null }), {
          status,
          headers: { 'Content-Type': 'application/json' },
        }),
      )
    }
    let controller!: ReadableStreamDefaultController<Uint8Array>
    const stream = new ReadableStream<Uint8Array>({
      start(nextController) {
        controller = nextController
        if (signal) {
          if (signal.aborted) {
            nextController.error(new DOMException('Aborted', 'AbortError'))
            return
          }
          signal.addEventListener(
            'abort',
            () => {
              try {
                nextController.error(new DOMException('Aborted', 'AbortError'))
              } catch {
                // 流已关闭
              }
            },
            { once: true },
          )
        }
      },
    })
    const call: StreamCall = {
      url,
      headers,
      signal,
      push: (text) => controller.enqueue(encoder.encode(text)),
      close: () => controller.close(),
      error: (reason) => controller.error(reason ?? new Error('stream error')),
    }
    calls.push(call)
    return Promise.resolve(
      new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' } }),
    )
  })
  return { fetchImpl: fetchImpl as unknown as typeof fetch, fetchMock: fetchImpl, calls }
}

function connectedFrame(heartbeatSeconds = 20): string {
  return `event: connected\ndata: ${JSON.stringify({
    connectionId: 'conn-1',
    userId: 7,
    heartbeatIntervalSeconds: heartbeatSeconds,
    serverTime: '2026-12-24T10:00:00Z',
    replayBufferSize: 50,
  })}\n\n`
}

function notificationFrame(id = 'ntf-1', title = '新待办 · 请假申请'): string {
  return `id: ${id}\nevent: notification\ndata: ${JSON.stringify({
    id,
    type: 'TASK_CREATED',
    title,
    description: '周儒垚 将「部门审批」分配给你，请及时处理。',
    tone: 'info',
    occurredAt: '2026-12-24T10:00:00Z',
    actionLabel: '前往审批中心',
    actionUrl: '/approvals',
  })}\n\n`
}

async function flush(ms = 0): Promise<void> {
  await new Promise((resolve) => setTimeout(resolve, ms))
}

function createClient(
  mockFetch: ReturnType<typeof createMockFetch>,
  scheduler: ReturnType<typeof createScheduler>,
  overrides: Partial<NotificationStreamOptions> = {},
) {
  const states: Array<{ state: string; error?: string }> = []
  const notifications: Array<{ id: string; eventId: string | null }> = []
  const connectedPayloads: unknown[] = []
  const heartbeats: string[] = []
  let lastEventId: string | null = null
  const callbacks: NotificationStreamCallbacks = {
    onStateChange: (state, error) => states.push({ state, error }),
    onConnected: (payload) => connectedPayloads.push(payload),
    onNotification: (notification, eventId) => notifications.push({ id: notification.id, eventId }),
    onHeartbeat: (time) => heartbeats.push(time),
    onLastEventId: (eventId) => {
      lastEventId = eventId
    },
  }
  const client = new NotificationStreamClient({
    fetchImpl: mockFetch.fetchImpl,
    getToken: () => 'token-1',
    getLastEventId: () => lastEventId,
    callbacks,
    reconnectBaseDelayMs: 100,
    reconnectMaxDelayMs: 400,
    random: () => 0,
    setTimeoutImpl: scheduler.setTimeoutImpl,
    clearTimeoutImpl: scheduler.clearTimeoutImpl,
    ...overrides,
  })
  return {
    client,
    states,
    notifications,
    connectedPayloads,
    heartbeats,
    getLastEventId: () => lastEventId,
  }
}

describe('NotificationStreamClient', () => {
  it('connects with bearer header and parses connected, notification and heartbeat events', async () => {
    const mockFetch = createMockFetch()
    const scheduler = createScheduler()
    const harness = createClient(mockFetch, scheduler)

    harness.client.start()
    await flush()
    expect(mockFetch.calls).toHaveLength(1)
    const call = mockFetch.calls[0]
    expect(call.url).toBe('/api/v1/notifications/stream')
    expect(call.headers.get('Authorization')).toBe('Bearer token-1')
    expect(call.headers.get('Accept')).toBe('text/event-stream')
    expect(call.headers.get('Last-Event-ID')).toBeNull()
    expect(harness.states.at(-1)?.state).toBe('connecting')

    call.push(connectedFrame(2))
    await flush()
    expect(harness.states.at(-1)?.state).toBe('connected')
    expect(harness.connectedPayloads).toHaveLength(1)
    expect(scheduler.lastActive()?.delay).toBe(5000)

    call.push(notificationFrame('ntf-10', '新待办 · 请假申请'))
    await flush()
    expect(harness.notifications).toEqual([{ id: 'ntf-10', eventId: 'ntf-10' }])
    expect(harness.getLastEventId()).toBe('ntf-10')

    call.push('event: heartbeat\ndata: {"time":"2026-12-24T10:00:20Z"}\n\n')
    await flush()
    expect(harness.heartbeats).toEqual(['2026-12-24T10:00:20Z'])

    harness.client.stop()
    await flush()
    expect(harness.states.at(-1)?.state).toBe('idle')
    expect(call.signal?.aborted).toBe(true)
    expect(scheduler.active()).toHaveLength(0)
    expect(mockFetch.calls).toHaveLength(1)
  })

  it('reconnects with exponential backoff, sends Last-Event-ID and resets attempt after connected', async () => {
    const mockFetch = createMockFetch()
    const scheduler = createScheduler()
    const harness = createClient(mockFetch, scheduler)

    harness.client.start()
    await flush()
    mockFetch.calls[0].push(connectedFrame())
    mockFetch.calls[0].push(notificationFrame('ntf-5'))
    await flush()
    expect(harness.getLastEventId()).toBe('ntf-5')

    mockFetch.calls[0].close()
    await flush()
    expect(harness.states.at(-1)).toEqual({ state: 'reconnecting', error: '实时通知连接已断开' })
    expect(scheduler.lastActive()?.delay).toBe(100)

    scheduler.runLast()
    await flush()
    expect(mockFetch.calls).toHaveLength(2)
    expect(mockFetch.calls[1].headers.get('Last-Event-ID')).toBe('ntf-5')
    expect(mockFetch.calls[1].headers.get('Authorization')).toBe('Bearer token-1')

    mockFetch.calls[1].close()
    await flush()
    expect(scheduler.lastActive()?.delay).toBe(200)

    scheduler.runLast()
    await flush()
    expect(mockFetch.calls).toHaveLength(3)
    expect(mockFetch.calls[2].headers.get('Last-Event-ID')).toBe('ntf-5')
    mockFetch.calls[2].push(connectedFrame())
    await flush()
    expect(harness.states.at(-1)?.state).toBe('connected')

    mockFetch.calls[2].close()
    await flush()
    expect(scheduler.lastActive()?.delay).toBe(100)
    harness.client.stop()
  })

  it('reconnects immediately when reconnectNow is called while waiting for backoff', async () => {
    const mockFetch = createMockFetch()
    const scheduler = createScheduler()
    const harness = createClient(mockFetch, scheduler)

    harness.client.start()
    await flush()
    mockFetch.calls[0].close()
    await flush()
    const pendingTimer = scheduler.lastActive()
    expect(pendingTimer?.delay).toBe(100)

    harness.client.reconnectNow()
    await flush()
    expect(mockFetch.calls).toHaveLength(2)
    expect(scheduler.active().some((task) => task.id === pendingTimer?.id)).toBe(false)
    mockFetch.calls[1].push(connectedFrame())
    await flush()
    expect(harness.states.at(-1)?.state).toBe('connected')
    harness.client.stop()
  })

  it('refreshes access token once after 401 and retries with the new token', async () => {
    const mockFetch = createMockFetch([401])
    const scheduler = createScheduler()
    const refreshAccessToken = vi.fn().mockResolvedValue('token-2')
    const harness = createClient(mockFetch, scheduler, { refreshAccessToken })

    harness.client.start()
    await flush()
    expect(refreshAccessToken).toHaveBeenCalledTimes(1)
    expect(mockFetch.calls).toHaveLength(2)
    expect(mockFetch.calls[0].headers.get('Authorization')).toBe('Bearer token-1')
    expect(mockFetch.calls[1].headers.get('Authorization')).toBe('Bearer token-2')

    mockFetch.calls[1].push(connectedFrame())
    await flush()
    expect(harness.states.at(-1)?.state).toBe('connected')
    harness.client.stop()
  })

  it('closes without reconnect loop when token refresh fails or access is forbidden', async () => {
    const failedAuthFetch = createMockFetch([401])
    const scheduler = createScheduler()
    const failedAuth = createClient(failedAuthFetch, scheduler, {
      refreshAccessToken: vi.fn().mockResolvedValue(null),
    })
    failedAuth.client.start()
    await flush()
    expect(failedAuth.states.at(-1)).toEqual({
      state: 'closed',
      error: '登录状态已过期，请重新登录',
    })
    expect(failedAuthFetch.calls).toHaveLength(1)
    expect(scheduler.active()).toHaveLength(0)

    const forbiddenFetch = createMockFetch([403])
    const forbidden = createClient(forbiddenFetch, createScheduler(), {
      refreshAccessToken: vi.fn(),
    })
    forbidden.client.start()
    await flush()
    expect(forbidden.states.at(-1)).toEqual({
      state: 'closed',
      error: '当前账号无权订阅实时通知',
    })
    expect(forbiddenFetch.calls).toHaveLength(1)
  })

  it('aborts and reconnects when heartbeat watchdog times out', async () => {
    const mockFetch = createMockFetch()
    const scheduler = createScheduler()
    const harness = createClient(mockFetch, scheduler)

    harness.client.start()
    await flush()
    mockFetch.calls[0].push(connectedFrame(1))
    await flush()
    expect(scheduler.lastActive()?.delay).toBe(2500)

    scheduler.runLast()
    await flush()
    expect(mockFetch.calls[0].signal?.aborted).toBe(true)
    expect(harness.states.at(-1)).toEqual({
      state: 'reconnecting',
      error: '实时通知心跳超时，正在重连',
    })
    expect(scheduler.lastActive()?.delay).toBe(100)

    scheduler.runLast()
    await flush()
    expect(mockFetch.calls).toHaveLength(2)
    mockFetch.calls[1].push(connectedFrame())
    await flush()
    expect(harness.states.at(-1)?.state).toBe('connected')
    harness.client.stop()
  })

  it('closes with auth hint when no access token exists', async () => {
    const mockFetch = createMockFetch()
    const scheduler = createScheduler()
    const harness = createClient(mockFetch, scheduler, { getToken: () => null })

    harness.client.start()
    await flush()
    expect(mockFetch.calls).toHaveLength(0)
    expect(harness.states.at(-1)).toEqual({
      state: 'closed',
      error: '登录状态已过期，请重新登录',
    })
    expect(scheduler.active()).toHaveLength(0)
  })
})