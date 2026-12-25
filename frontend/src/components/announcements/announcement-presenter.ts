import type {
  AnnouncementCategory,
  AnnouncementDetail,
  AnnouncementPriority,
  AnnouncementReadStatus,
  AnnouncementStatus,
  SaveAnnouncementPayload,
} from '@/api/announcements'

export const ANNOUNCEMENT_PERMISSIONS = {
  list: 'collaboration:announcement:list',
  manage: 'collaboration:announcement:manage',
  create: 'collaboration:announcement:create',
  update: 'collaboration:announcement:update',
  publish: 'collaboration:announcement:publish',
  delete: 'collaboration:announcement:delete',
  stats: 'collaboration:announcement:stats',
} as const

export interface AnnouncementOption<T extends string = string> {
  value: T
  label: string
}

export const CATEGORY_OPTIONS: AnnouncementOption<AnnouncementCategory>[] = [
  { value: 'NOTICE', label: '通知' },
  { value: 'POLICY', label: '制度' },
  { value: 'ACTIVITY', label: '活动' },
  { value: 'SYSTEM', label: '系统' },
]

export const PRIORITY_OPTIONS: AnnouncementOption<AnnouncementPriority>[] = [
  { value: 'NORMAL', label: '普通' },
  { value: 'IMPORTANT', label: '重要' },
  { value: 'URGENT', label: '紧急' },
]

export const STATUS_OPTIONS: AnnouncementOption<AnnouncementStatus>[] = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'PUBLISHED', label: '已发布' },
  { value: 'WITHDRAWN', label: '已下架' },
]

export const READ_STATUS_OPTIONS: AnnouncementOption<AnnouncementReadStatus>[] = [
  { value: 'ALL', label: '全部状态' },
  { value: 'UNREAD', label: '仅看未读' },
  { value: 'READ', label: '仅看已读' },
]

const CATEGORY_LABEL: Record<string, string> = Object.fromEntries(
  CATEGORY_OPTIONS.map((item) => [item.value, item.label]),
)
const PRIORITY_LABEL: Record<string, string> = Object.fromEntries(
  PRIORITY_OPTIONS.map((item) => [item.value, item.label]),
)
const STATUS_LABEL: Record<string, string> = Object.fromEntries(
  STATUS_OPTIONS.map((item) => [item.value, item.label]),
)

export function categoryLabel(value: string | null | undefined): string {
  return (value && CATEGORY_LABEL[value]) || '其他'
}

export function priorityLabel(value: string | null | undefined): string {
  return (value && PRIORITY_LABEL[value]) || '普通'
}

export function statusLabel(value: string | null | undefined): string {
  return (value && STATUS_LABEL[value]) || '未知'
}

export type PriorityTone = 'normal' | 'important' | 'urgent'
export type StatusTone = 'draft' | 'published' | 'withdrawn'

export function priorityTone(value: string | null | undefined): PriorityTone {
  if (value === 'URGENT') return 'urgent'
  if (value === 'IMPORTANT') return 'important'
  return 'normal'
}

export function statusTone(value: string | null | undefined): StatusTone {
  if (value === 'PUBLISHED') return 'published'
  if (value === 'WITHDRAWN') return 'withdrawn'
  return 'draft'
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/** 本地时间 `YYYY-MM-DD HH:mm`；空值或非法时间返回 `—`。 */
export function formatAnnouncementDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}

/** 已读率统一保留两位小数并带百分号；非法值按 0.00%。 */
export function formatReadRate(value: number | string | null | undefined): string {
  const numeric = typeof value === 'number' ? value : Number(value ?? 0)
  if (!Number.isFinite(numeric)) return '0.00%'
  const clamped = Math.min(100, Math.max(0, numeric))
  return `${clamped.toFixed(2)}%`
}

/** 进度条宽度（0–100），用于内联 style，不拼接任意字符串。 */
export function readRateWidth(value: number | string | null | undefined): number {
  const numeric = typeof value === 'number' ? value : Number(value ?? 0)
  if (!Number.isFinite(numeric)) return 0
  return Math.min(100, Math.max(0, numeric))
}

export interface AnnouncementFormState {
  title: string
  category: AnnouncementCategory
  priority: AnnouncementPriority
  pinned: boolean
  summary: string
  content: string
}

export type AnnouncementFormField = keyof AnnouncementFormState
export type AnnouncementFormErrors = Partial<Record<AnnouncementFormField, string>>

export const ANNOUNCEMENT_LIMITS = {
  title: 150,
  summary: 255,
  content: 20000,
  withdrawReason: 200,
  keyword: 64,
} as const

export function emptyAnnouncementForm(): AnnouncementFormState {
  return {
    title: '',
    category: 'NOTICE',
    priority: 'NORMAL',
    pinned: false,
    summary: '',
    content: '',
  }
}

export function announcementFormFromDetail(
  detail: AnnouncementDetail | null | undefined,
): AnnouncementFormState {
  if (!detail) return emptyAnnouncementForm()
  return {
    title: detail.title,
    category: detail.category,
    priority: detail.priority,
    pinned: detail.pinned,
    summary: detail.summary ?? '',
    content: detail.content,
  }
}

export interface AnnouncementFormValidation {
  valid: boolean
  errors: AnnouncementFormErrors
  payload: SaveAnnouncementPayload | null
}

export function validateAnnouncementForm(form: AnnouncementFormState): AnnouncementFormValidation {
  const errors: AnnouncementFormErrors = {}
  const title = form.title.trim()
  const summary = form.summary.trim()
  const content = form.content.trim()

  if (!title) errors.title = '请填写公告标题'
  else if (title.length > ANNOUNCEMENT_LIMITS.title) {
    errors.title = `公告标题不能超过 ${ANNOUNCEMENT_LIMITS.title} 个字符`
  }
  if (!CATEGORY_OPTIONS.some((item) => item.value === form.category)) {
    errors.category = '请选择公告分类'
  }
  if (!PRIORITY_OPTIONS.some((item) => item.value === form.priority)) {
    errors.priority = '请选择优先级'
  }
  if (summary.length > ANNOUNCEMENT_LIMITS.summary) {
    errors.summary = `公告摘要不能超过 ${ANNOUNCEMENT_LIMITS.summary} 个字符`
  }
  if (!content) errors.content = '请填写公告正文'
  else if (content.length > ANNOUNCEMENT_LIMITS.content) {
    errors.content = `公告正文不能超过 ${ANNOUNCEMENT_LIMITS.content} 个字符`
  }

  const valid = Object.keys(errors).length === 0
  return {
    valid,
    errors,
    payload: valid
      ? {
          title,
          category: form.category,
          priority: form.priority,
          pinned: form.pinned,
          summary: summary || undefined,
          content,
        }
      : null,
  }
}

export function validateWithdrawReason(reason: string): string {
  const trimmed = reason.trim()
  if (trimmed.length > ANNOUNCEMENT_LIMITS.withdrawReason) {
    return `下架原因不能超过 ${ANNOUNCEMENT_LIMITS.withdrawReason} 个字符`
  }
  return ''
}

export function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
}