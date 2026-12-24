export type NotificationTone = 'info' | 'success' | 'warning' | 'danger'

export interface RealtimeNotification {
  id: string
  type: string
  title: string
  description: string
  tone: NotificationTone
  occurredAt: string
  processInstanceId?: string | null
  processDefinitionKey?: string | null
  businessKey?: string | null
  taskId?: string | null
  taskName?: string | null
  actionLabel?: string | null
  actionUrl?: string | null
}

export interface NotificationConnectedPayload {
  connectionId: string
  userId: number
  heartbeatIntervalSeconds: number
  serverTime: string
  replayBufferSize: number
}

export interface NotificationHeartbeatPayload {
  time: string
}

export interface ParsedSseEvent {
  id?: string
  event: string
  data: string
}

const SSE_BLOCK_SEPARATOR = /\r\n\r\n|\n\n|\r\r/

/**
 * 纯函数式 SSE 增量解析器：按空行切分事件块，支持 CRLF/LF/CR 行尾、多行 data、
 * 注释行与任意网络分块边界（包括分隔符被拆到两个 chunk 的情况）。
 */
export class SseEventParser {
  private buffer = ''

  feed(chunk: string): ParsedSseEvent[] {
    if (!chunk) return []
    this.buffer += chunk
    const events: ParsedSseEvent[] = []
    let match = SSE_BLOCK_SEPARATOR.exec(this.buffer)
    while (match) {
      const rawBlock = this.buffer.slice(0, match.index)
      this.buffer = this.buffer.slice(match.index + match[0].length)
      const parsed = parseSseBlock(rawBlock)
      if (parsed) events.push(parsed)
      match = SSE_BLOCK_SEPARATOR.exec(this.buffer)
    }
    return events
  }

  reset(): void {
    this.buffer = ''
  }

  get pending(): string {
    return this.buffer
  }
}

function parseSseBlock(block: string): ParsedSseEvent | null {
  if (!block) return null
  let eventName = 'message'
  let eventId: string | undefined
  const dataLines: string[] = []

  for (const line of block.split(/\r\n|\n|\r/)) {
    if (!line || line.startsWith(':')) continue
    const colon = line.indexOf(':')
    const field = colon === -1 ? line : line.slice(0, colon)
    let value = colon === -1 ? '' : line.slice(colon + 1)
    if (value.startsWith(' ')) value = value.slice(1)
    if (field === 'event') {
      eventName = value || 'message'
    } else if (field === 'id') {
      if (!value.includes('\0')) eventId = value
    } else if (field === 'data') {
      dataLines.push(value)
    }
  }

  if (dataLines.length === 0) return null
  return {
    ...(eventId ? { id: eventId } : {}),
    event: eventName,
    data: dataLines.join('\n'),
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function parseJson(data: string): unknown {
  try {
    return JSON.parse(data) as unknown
  } catch {
    return null
  }
}

function optionalString(value: unknown): string | null {
  return typeof value === 'string' && value.trim().length > 0 ? value : null
}

export function normalizeNotificationTone(value: unknown): NotificationTone {
  return value === 'success' || value === 'warning' || value === 'danger' || value === 'info'
    ? value
    : 'info'
}

export function parseNotification(data: string): RealtimeNotification | null {
  const payload = parseJson(data)
  if (!isRecord(payload)) return null
  const id = optionalString(payload.id)
  const title = optionalString(payload.title)
  if (!id || !title) return null
  return {
    id,
    type: optionalString(payload.type) ?? 'UNKNOWN',
    title,
    description: typeof payload.description === 'string' ? payload.description : '',
    tone: normalizeNotificationTone(payload.tone),
    occurredAt: optionalString(payload.occurredAt) ?? new Date().toISOString(),
    processInstanceId: optionalString(payload.processInstanceId),
    processDefinitionKey: optionalString(payload.processDefinitionKey),
    businessKey: optionalString(payload.businessKey),
    taskId: optionalString(payload.taskId),
    taskName: optionalString(payload.taskName),
    actionLabel: optionalString(payload.actionLabel),
    actionUrl: optionalString(payload.actionUrl),
  }
}

export function parseConnectedPayload(data: string): NotificationConnectedPayload | null {
  const payload = parseJson(data)
  if (!isRecord(payload)) return null
  const connectionId = optionalString(payload.connectionId)
  if (!connectionId) return null
  const heartbeatRaw = payload.heartbeatIntervalSeconds
  const heartbeatIntervalSeconds =
    typeof heartbeatRaw === 'number' && Number.isFinite(heartbeatRaw) && heartbeatRaw > 0
      ? Math.max(1, Math.round(heartbeatRaw))
      : 20
  return {
    connectionId,
    userId: typeof payload.userId === 'number' && Number.isFinite(payload.userId) ? payload.userId : 0,
    heartbeatIntervalSeconds,
    serverTime: optionalString(payload.serverTime) ?? new Date().toISOString(),
    replayBufferSize:
      typeof payload.replayBufferSize === 'number' && Number.isFinite(payload.replayBufferSize)
        ? Math.max(0, Math.round(payload.replayBufferSize))
        : 0,
  }
}

export function parseHeartbeatPayload(data: string): NotificationHeartbeatPayload | null {
  const payload = parseJson(data)
  if (!isRecord(payload)) return null
  const time = optionalString(payload.time)
  return time ? { time } : null
}

export function formatNotificationTime(value: string, nowMs = Date.now()): string {
  const timestamp = Date.parse(value)
  if (!Number.isFinite(timestamp)) return ''
  const diff = Math.max(0, nowMs - timestamp)
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)} 分钟前`
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)} 小时前`
  const date = new Date(timestamp)
  const pad = (part: number) => String(part).padStart(2, '0')
  return `${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}