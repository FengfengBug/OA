import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import type { RealtimeNotification } from '@/api/notifications'
import { useToast } from '@/design-system/toast'
import {
  MAX_SESSION_NOTIFICATIONS,
  REALTIME_TOAST_DURATION,
  useNotificationStore,
} from '@/stores/notifications'

const encoder = new TextEncoder()

function makeNotification(id: string, overrides: Partial<RealtimeNotification> = {}): RealtimeNotification {
  return {
    id,
    type: 'TASK_CREATED',
    title: `新待办 · 请假申请 ${id}`,
    description: '周儒垚 将「部门审批」分配给你（单号 LV-1），请及时处理。',
    tone: 'info',
    occurredAt: '2026-12-24T10:00:00Z',
    processInstanceId: 'pid-1',
    processDefinitionKey: 'leaveFlow',
    businessKey: 'LV-1',
    taskId: `task-${id}`,
    taskName: '部门审批',
    actionLabel: '前往审批中心',
    actionUrl: '/approvals',
    ...overrides,
  }
}

async function flush(ms = 0): Promise<void> {
  await new Promise((resolve) => setTimeout(resolve, ms))
}

function createStreamFetch() {
  const calls: Array<{
    headers: Headers
    push: (text: string) => void
    close: () => void
  }> = []
  const fetchImpl = vi.fn((_input: string | URL | Request, init?: RequestInit) => {
    const headers = new Headers(init?.headers)
    let controller!: ReadableStreamDefaultController<Uint8Array>
    const stream = new ReadableStream<Uint8Array>({
      start(nextController) {
        controller = nextController
        const signal = init?.signal
        signal?.addEventListener(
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
      },
    })
    calls.push({
      headers,
      push: (text) => controller.enqueue(encoder.encode(text)),
      close: () => controller.close(),
    })
    return Promise.resolve(
      new Response(stream, { status: 200, headers: { 'Content-Type': 'text/event-stream' } }),
    )
  })
  return { fetchImpl: fetchImpl as unknown as typeof fetch, fetchMock: fetchImpl, calls, url: String }
}

describe('useNotificationStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    useToast().clear()
  })

  it('adds notifications with dedupe, unread tracking and Dynamic Island toast actions', () => {
    const store = useNotificationStore()
    const toast = useToast()
    const actionHandler = vi.fn()
    store.setActionHandler(actionHandler)

    expect(store.receiveNotification(makeNotification('ntf-1'))).toBe(true)
    expect(store.receiveNotification(makeNotification('ntf-1'))).toBe(false)
    expect(store.items).toHaveLength(1)
    expect(store.unreadCount).toBe(1)
    expect(toast.toasts.value).toHaveLength(1)
    const pushed = toast.toasts.value[0]
    expect(pushed).toMatchObject({
      id: 'realtime-ntf-1',
      title: '新待办 · 请假申请 ntf-1',
      description: '周儒垚 将「部门审批」分配给你（单号 LV-1），请及时处理。',
      tone: 'info',
      duration: REALTIME_TOAST_DURATION,
      actionLabel: '前往审批中心',
    })

    pushed.onAction?.()
    expect(store.items[0]?.read).toBe(true)
    expect(store.unreadCount).toBe(0)
    expect(actionHandler).toHaveBeenCalledWith('/approvals')
    expect(toast.toasts.value[0]?.id).toBe('realtime-ntf-1')
  })

  it('marks items read, clears all unread and ignores notifications without action target', () => {
    const store = useNotificationStore()
    const toast = useToast()

    store.receiveNotification(makeNotification('ntf-1', { tone: 'warning' }))
    store.receiveNotification(
      makeNotification('ntf-2', { tone: 'success', actionLabel: null, actionUrl: null }),
    )
    expect(store.unreadCount).toBe(2)
    expect(toast.toasts.value[1]).toMatchObject({ id: 'realtime-ntf-2', tone: 'success' })
    expect(toast.toasts.value[1]?.actionLabel).toBeUndefined()

    store.markRead('ntf-1')
    expect(store.unreadCount).toBe(1)
    store.markRead('missing-id')
    expect(store.unreadCount).toBe(1)
    store.markAllRead()
    expect(store.unreadCount).toBe(0)
    expect(store.items.every((item) => item.read)).toBe(true)
  })

  it('keeps only the latest 50 notifications in the session', () => {
    const store = useNotificationStore()
    for (let index = 1; index <= MAX_SESSION_NOTIFICATIONS + 5; index += 1) {
      expect(store.receiveNotification(makeNotification(`ntf-${index}`))).toBe(true)
    }
    expect(store.items).toHaveLength(MAX_SESSION_NOTIFICATIONS)
    expect(store.items[0]?.id).toBe(`ntf-${MAX_SESSION_NOTIFICATIONS + 5}`)
    expect(store.items.at(-1)?.id).toBe('ntf-6')
    expect(store.unreadCount).toBe(MAX_SESSION_NOTIFICATIONS)
    expect(store.receiveNotification(makeNotification(''))).toBe(false)
  })

  it('wires SSE events into connection state, lastEventId, notifications and heartbeats', async () => {
    const store = useNotificationStore()
    const toast = useToast()
    const mockFetch = createStreamFetch()

    store.start({
      fetchImpl: mockFetch.fetchImpl,
      getToken: () => 'token-1',
      refreshAccessToken: async () => 'token-2',
      reconnectBaseDelayMs: 5,
      reconnectMaxDelayMs: 10,
      random: () => 0,
    })
    await flush()
    expect(mockFetch.calls).toHaveLength(1)
    expect(mockFetch.calls[0]?.headers.get('Authorization')).toBe('Bearer token-1')
    expect(store.state).toBe('connecting')

    mockFetch.calls[0]?.push(
      `event: connected\ndata: ${JSON.stringify({
        connectionId: 'conn-1',
        userId: 7,
        heartbeatIntervalSeconds: 2,
        serverTime: '2026-12-24T10:00:00Z',
        replayBufferSize: 50,
      })}\n\n`,
    )
    await flush()
    expect(store.state).toBe('connected')
    expect(store.lastConnectedAt).toBe('2026-12-24T10:00:00Z')
    expect(store.heartbeatAt).toBe('2026-12-24T10:00:00Z')
    expect(store.lastError).toBe('')

    mockFetch.calls[0]?.push(
      `id: ntf-1\nevent: notification\ndata: ${JSON.stringify(makeNotification('ntf-1'))}\n\n`,
    )
    await flush()
    expect(store.lastEventId).toBe('ntf-1')
    expect(store.items).toHaveLength(1)
    expect(store.unreadCount).toBe(1)
    expect(toast.toasts.value.at(-1)?.title).toBe('新待办 · 请假申请 ntf-1')

    mockFetch.calls[0]?.push('event: heartbeat\ndata: {"time":"2026-12-24T10:00:02Z"}\n\n')
    await flush()
    expect(store.heartbeatAt).toBe('2026-12-24T10:00:02Z')

    store.stop(true)
    expect(store.state).toBe('idle')
    expect(store.items).toHaveLength(0)
    expect(store.lastEventId).toBeNull()
    expect(store.unreadCount).toBe(0)
    expect(toast.toasts.value).toHaveLength(0)
    expect(mockFetch.fetchMock).toHaveBeenCalledTimes(1)
  })
})