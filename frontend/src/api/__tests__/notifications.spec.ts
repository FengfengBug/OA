import { describe, expect, it } from 'vitest'
import {
  SseEventParser,
  formatNotificationTime,
  normalizeNotificationTone,
  parseConnectedPayload,
  parseHeartbeatPayload,
  parseNotification,
} from '@/api/notifications'

describe('SseEventParser', () => {
  it('parses events split across arbitrary chunks including CRLF separators', () => {
    const parser = new SseEventParser()
    expect(parser.feed('event: connected\r\ndata: {"connectionId":"c1"}\r\n\r')).toEqual([])
    expect(parser.feed('\nevent: notification\r\nid: ntf-1\r\ndata: {"title":"新待办"}\r\n\r\n')).toEqual([
      { event: 'connected', data: '{"connectionId":"c1"}' },
      { id: 'ntf-1', event: 'notification', data: '{"title":"新待办"}' },
    ])
    expect(parser.pending).toBe('')
  })

  it('ignores comments, empty blocks and blocks without data', () => {
    const parser = new SseEventParser()
    expect(parser.feed(': keep-alive\n\n')).toEqual([])
    expect(parser.feed('event: heartbeat\n\n')).toEqual([])
    expect(parser.feed(': ping\nevent: heartbeat\ndata: {"time":"2026-12-24T10:00:00Z"}\n\n')).toEqual([
      { event: 'heartbeat', data: '{"time":"2026-12-24T10:00:00Z"}' },
    ])
  })

  it('supports multi-line data, fields without space and default message event', () => {
    const parser = new SseEventParser()
    const events = parser.feed('id: 7\ndata:line-1\ndata: line-2\n\n')
    expect(events).toEqual([{ id: '7', event: 'message', data: 'line-1\nline-2' }])
  })

  it('keeps incomplete blocks buffered until a separator arrives and resets cleanly', () => {
    const parser = new SseEventParser()
    expect(parser.feed('event: connected\ndata: {"userId":7}')).toEqual([])
    expect(parser.pending).toContain('event: connected')
    expect(parser.feed('\n\n')).toEqual([{ event: 'connected', data: '{"userId":7}' }])
    parser.reset()
    expect(parser.pending).toBe('')
    expect(parser.feed('data: after-reset\n\n')).toEqual([{ event: 'message', data: 'after-reset' }])
  })
})

describe('notification payload parsers', () => {
  it('parses a full notification payload with Chinese text', () => {
    const parsed = parseNotification(
      JSON.stringify({
        id: 'ntf-12',
        type: 'TASK_CREATED',
        title: '新待办 · 请假申请',
        description: '周儒垚 将「部门审批」分配给你（单号 LV-1），请及时处理。',
        tone: 'warning',
        occurredAt: '2026-12-24T10:00:00Z',
        processInstanceId: 'pid-1',
        processDefinitionKey: 'leaveFlow',
        businessKey: 'LV-1',
        taskId: 'task-1',
        taskName: '部门审批',
        actionLabel: '前往审批中心',
        actionUrl: '/approvals',
      }),
    )
    expect(parsed).toEqual({
      id: 'ntf-12',
      type: 'TASK_CREATED',
      title: '新待办 · 请假申请',
      description: '周儒垚 将「部门审批」分配给你（单号 LV-1），请及时处理。',
      tone: 'warning',
      occurredAt: '2026-12-24T10:00:00Z',
      processInstanceId: 'pid-1',
      processDefinitionKey: 'leaveFlow',
      businessKey: 'LV-1',
      taskId: 'task-1',
      taskName: '部门审批',
      actionLabel: '前往审批中心',
      actionUrl: '/approvals',
    })
  })

  it('rejects malformed notifications and normalizes optional fields', () => {
    expect(parseNotification('not-json')).toBeNull()
    expect(parseNotification(JSON.stringify({ title: '缺少 ID' }))).toBeNull()
    expect(parseNotification(JSON.stringify({ id: 'ntf-1', title: '  ' }))).toBeNull()
    const minimal = parseNotification(JSON.stringify({ id: 'ntf-2', title: '最小通知', tone: 'unknown' }))
    expect(minimal).not.toBeNull()
    expect(minimal?.tone).toBe('info')
    expect(minimal?.description).toBe('')
    expect(minimal?.type).toBe('UNKNOWN')
    expect(minimal?.actionUrl).toBeNull()
    expect(minimal?.occurredAt).toBeTruthy()
  })

  it('parses connected and heartbeat payloads with safe defaults', () => {
    expect(
      parseConnectedPayload(
        JSON.stringify({
          connectionId: 'c-1',
          userId: 7,
          heartbeatIntervalSeconds: 15,
          serverTime: '2026-12-24T10:00:00Z',
          replayBufferSize: 50,
        }),
      ),
    ).toEqual({
      connectionId: 'c-1',
      userId: 7,
      heartbeatIntervalSeconds: 15,
      serverTime: '2026-12-24T10:00:00Z',
      replayBufferSize: 50,
    })
    expect(parseConnectedPayload(JSON.stringify({ connectionId: 'c-2', heartbeatIntervalSeconds: -1 }))).toMatchObject({
      connectionId: 'c-2',
      heartbeatIntervalSeconds: 20,
      replayBufferSize: 0,
    })
    expect(parseConnectedPayload('bad')).toBeNull()
    expect(parseConnectedPayload(JSON.stringify({ userId: 7 }))).toBeNull()
    expect(parseHeartbeatPayload(JSON.stringify({ time: '2026-12-24T10:00:20Z' }))).toEqual({
      time: '2026-12-24T10:00:20Z',
    })
    expect(parseHeartbeatPayload(JSON.stringify({ time: '' }))).toBeNull()
  })

  it('normalizes tones', () => {
    expect(normalizeNotificationTone('success')).toBe('success')
    expect(normalizeNotificationTone('warning')).toBe('warning')
    expect(normalizeNotificationTone('danger')).toBe('danger')
    expect(normalizeNotificationTone('info')).toBe('info')
    expect(normalizeNotificationTone('error')).toBe('info')
    expect(normalizeNotificationTone(undefined)).toBe('info')
  })

  it('formats relative notification times', () => {
    const now = Date.parse('2026-12-24T10:00:00Z')
    expect(formatNotificationTime('2026-12-24T09:59:40Z', now)).toBe('刚刚')
    expect(formatNotificationTime('2026-12-24T09:55:00Z', now)).toBe('5 分钟前')
    expect(formatNotificationTime('2026-12-24T08:00:00Z', now)).toBe('2 小时前')
    expect(formatNotificationTime('2026-12-22T08:00:00Z', now)).toMatch(/^\d{2}-\d{2} \d{2}:\d{2}$/)
    expect(formatNotificationTime('invalid', now)).toBe('')
  })
})