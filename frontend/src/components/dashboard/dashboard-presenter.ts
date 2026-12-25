import { ApiError } from '@/api/http'
import type { AttendanceStatus } from '@/api/dashboard'

export const DASHBOARD_PERMISSION = 'dashboard:metrics:view'
export const DASHBOARD_RANKING_LIMIT = 10
export const DASHBOARD_TREND_MONTHS = 6

export type DateRangePreset = '30d' | '90d' | 'year' | 'all' | 'custom'

export interface DateRangePresetOption {
  value: Exclude<DateRangePreset, 'custom'>
  label: string
}

export const DATE_RANGE_PRESETS: DateRangePresetOption[] = [
  { value: '30d', label: '近 30 天' },
  { value: '90d', label: '近 90 天' },
  { value: 'year', label: '今年' },
  { value: 'all', label: '全部' },
]

export interface DateRangeValue {
  from: string
  to: string
}

export interface ExpenseTrendPoint {
  month: string
  label: string
  totalAmount: number
  approvedAmount: number
}

export interface ExpenseTrendAmounts {
  totalAmount: number
  approvedAmount: number
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

export function isValidDateString(value: string): boolean {
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  if (!matched) return false
  const year = Number(matched[1])
  const month = Number(matched[2])
  const day = Number(matched[3])
  if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) {
    return false
  }
  const parsed = new Date(year, month - 1, day)
  return (
    parsed.getFullYear() === year &&
    parsed.getMonth() === month - 1 &&
    parsed.getDate() === day
  )
}

export function todayDateString(offsetDays = 0, now: Date = new Date()): string {
  const shifted = new Date(now.getFullYear(), now.getMonth(), now.getDate() + offsetDays)
  return `${shifted.getFullYear()}-${pad2(shifted.getMonth() + 1)}-${pad2(shifted.getDate())}`
}

export function validateDateRange(from: string, to: string): string {
  const start = from.trim()
  const end = to.trim()
  for (const value of [start, end]) {
    if (!value) continue
    const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
    if (!matched) return '日期格式应为 yyyy-MM-dd'
    const year = Number(matched[1])
    if (year < 2000 || year > 2100) return '日期超出允许范围'
    if (!isValidDateString(value)) return '日期格式应为 yyyy-MM-dd'
  }
  if (start && end && start > end) return '开始日期不能晚于结束日期'
  return ''
}

export function resolveDateRangePreset(
  preset: Exclude<DateRangePreset, 'custom'>,
  now: Date = new Date(),
): DateRangeValue {
  if (preset === 'all') return { from: '', to: '' }
  const today = todayDateString(0, now)
  if (preset === '30d') return { from: todayDateString(-29, now), to: today }
  if (preset === '90d') return { from: todayDateString(-89, now), to: today }
  return { from: `${now.getFullYear()}-01-01`, to: today }
}

export function detectDateRangePreset(
  from: string,
  to: string,
  now: Date = new Date(),
): DateRangePreset {
  const normalized = { from: from.trim(), to: to.trim() }
  for (const option of DATE_RANGE_PRESETS) {
    const candidate = resolveDateRangePreset(option.value, now)
    if (candidate.from === normalized.from && candidate.to === normalized.to) {
      return option.value
    }
  }
  return 'custom'
}

export function isValidMonthString(value: string): boolean {
  const matched = /^(\d{4})-(\d{2})$/.exec(value)
  if (!matched) return false
  const year = Number(matched[1])
  const month = Number(matched[2])
  return year >= 2000 && year <= 2100 && month >= 1 && month <= 12
}

export function currentMonthString(now: Date = new Date()): string {
  return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}`
}

export function shiftMonth(month: string, offset: number): string {
  if (!isValidMonthString(month)) return ''
  const [year, monthNumber] = month.split('-').map(Number)
  const shifted = new Date(year!, monthNumber! - 1 + offset, 1)
  const result = `${shifted.getFullYear()}-${pad2(shifted.getMonth() + 1)}`
  return isValidMonthString(result) ? result : ''
}

export function monthLabel(month: string): string {
  if (!isValidMonthString(month)) return month || '—'
  const [year, monthNumber] = month.split('-')
  return `${year} 年 ${Number(monthNumber)} 月`
}

export function monthBounds(month: string): DateRangeValue {
  if (!isValidMonthString(month)) return { from: '', to: '' }
  const [year, monthNumber] = month.split('-').map(Number)
  const lastDay = new Date(year!, monthNumber!, 0).getDate()
  return { from: `${month}-01`, to: `${month}-${pad2(lastDay)}` }
}

export function recentMonths(endingMonth: string, count = DASHBOARD_TREND_MONTHS): string[] {
  const safe = isValidMonthString(endingMonth) ? endingMonth : currentMonthString()
  const [year, monthNumber] = safe.split('-').map(Number)
  const months: string[] = []
  for (let offset = count - 1; offset >= 0; offset -= 1) {
    const shifted = new Date(year!, monthNumber! - 1 - offset, 1)
    const candidateYear = shifted.getFullYear()
    if (candidateYear < 2000 || candidateYear > 2100) continue
    months.push(`${candidateYear}-${pad2(shifted.getMonth() + 1)}`)
  }
  return months.length > 0 ? months : [safe]
}

export function buildExpenseTrendPoints(
  months: string[],
  cache: ReadonlyMap<string, ExpenseTrendAmounts>,
): ExpenseTrendPoint[] {
  return months.map((month) => {
    const amounts = cache.get(month)
    return {
      month,
      label: `${Number(month.slice(5, 7))}月`,
      totalAmount: Number(amounts?.totalAmount ?? 0),
      approvedAmount: Number(amounts?.approvedAmount ?? 0),
    }
  })
}

const currencyFormatter = new Intl.NumberFormat('zh-CN', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
})

const integerFormatter = new Intl.NumberFormat('zh-CN', {
  maximumFractionDigits: 0,
})

export function formatCurrency(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  return `¥${currencyFormatter.format(Number.isFinite(numeric) ? numeric : 0)}`
}

export function formatCompactCurrency(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  if (!Number.isFinite(numeric)) return '¥0'
  const absolute = Math.abs(numeric)
  if (absolute >= 10000) {
    const tenThousands = numeric / 10000
    const digits = Math.abs(tenThousands) >= 100 ? 0 : 1
    return `¥${tenThousands.toFixed(digits).replace(/\.0$/, '')}万`
  }
  return `¥${integerFormatter.format(Math.round(numeric))}`
}

export function formatInteger(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  return integerFormatter.format(Number.isFinite(numeric) ? numeric : 0)
}

export function formatPercent(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  return `${(Number.isFinite(numeric) ? numeric : 0).toFixed(2)}%`
}

export function formatApprovalDuration(
  hoursValue: number | string | null | undefined,
  secondsValue: number | string | null | undefined,
): string {
  const seconds = Math.max(0, Number(secondsValue ?? 0))
  const hours = Math.max(0, Number(hoursValue ?? 0))
  if (!Number.isFinite(seconds) || !Number.isFinite(hours)) return '0 分钟'
  if (seconds <= 0 && hours <= 0) return '0 分钟'
  if (seconds < 60) return `${Math.round(seconds)} 秒`
  if (seconds < 3600) return `${Math.round(seconds / 60)} 分钟`
  if (hours < 24) {
    const safeHours = hours > 0 ? hours : seconds / 3600
    return `${safeHours.toFixed(2)} 小时`
  }
  const safeHours = hours > 0 ? hours : seconds / 3600
  return `${(safeHours / 24).toFixed(2)} 天`
}

export interface ApprovalDurationCounter {
  /** 动画单位标识：单位变化时数字从 0 重新计数，避免把小时数套进分钟文案 */
  formatKey: string
  target: number
  format: (value: number) => string
}

/** 为平均审批耗时 KPI 选择与 formatApprovalDuration 一致的展示单位，并返回可计数的数值目标。 */
export function resolveApprovalDurationCounter(
  hoursValue: number | string | null | undefined,
  secondsValue: number | string | null | undefined,
): ApprovalDurationCounter {
  const seconds = Math.max(0, Number(secondsValue ?? 0))
  const hours = Math.max(0, Number(hoursValue ?? 0))
  if (!Number.isFinite(seconds) || !Number.isFinite(hours)) {
    return {
      formatKey: 'minutes',
      target: 0,
      format: (value) => `${Math.round(Math.max(0, value))} 分钟`,
    }
  }
  if (seconds <= 0 && hours <= 0) {
    return {
      formatKey: 'minutes',
      target: 0,
      format: (value) => `${Math.round(Math.max(0, value))} 分钟`,
    }
  }
  if (seconds < 60) {
    return {
      formatKey: 'seconds',
      target: seconds,
      format: (value) => `${Math.round(Math.max(0, value))} 秒`,
    }
  }
  if (seconds < 3600) {
    return {
      formatKey: 'minutes',
      target: seconds / 60,
      format: (value) => `${Math.round(Math.max(0, value))} 分钟`,
    }
  }
  const safeHours = hours > 0 ? hours : seconds / 3600
  if (hours < 24) {
    return {
      formatKey: 'hours',
      target: safeHours,
      format: (value) => `${Math.max(0, value).toFixed(2)} 小时`,
    }
  }
  return {
    formatKey: 'days',
    target: safeHours / 24,
    format: (value) => `${Math.max(0, value).toFixed(2)} 天`,
  }
}

const PROCESS_LABELS: Record<string, string> = {
  expenseFlow: '费用报销',
  leaveFlow: '请假申请',
  purchaseFlow: '采购申请',
  sealFlow: '用印申请',
}

export function processLabel(key: string | null | undefined): string {
  const safe = key?.trim()
  if (!safe) return '未命名流程'
  return PROCESS_LABELS[safe] ?? safe
}

export function processRateTone(
  decidedInstances: number | null | undefined,
  approvalPassRate: number | null | undefined,
): 'good' | 'mid' | 'low' | 'neutral' {
  if (Number(decidedInstances ?? 0) <= 0) return 'neutral'
  const rate = Number(approvalPassRate ?? 0)
  if (rate >= 80) return 'good'
  if (rate >= 50) return 'mid'
  return 'low'
}

const ATTENDANCE_LABELS: Record<AttendanceStatus, string> = {
  NORMAL: '正常',
  LATE: '迟到',
  EARLY_LEAVE: '早退',
  ABSENT: '缺勤',
  LEAVE: '请假',
  BUSINESS_TRIP: '出差',
  FIELD: '外勤',
  REST: '休息',
}

export function attendanceStatusLabel(status: string | null | undefined): string {
  if (status && status in ATTENDANCE_LABELS) {
    return ATTENDANCE_LABELS[status as AttendanceStatus]
  }
  return status || '未知'
}

export function errorStatusOf(error: unknown): number | null {
  if (error instanceof ApiError) return error.status
  if (typeof error === 'object' && error !== null && 'status' in error) {
    const status = (error as { status?: unknown }).status
    return typeof status === 'number' ? status : null
  }
  return null
}

export function isAbortError(error: unknown): boolean {
  if (error instanceof DOMException && error.name === 'AbortError') return true
  return (
    typeof error === 'object' &&
    error !== null &&
    'name' in error &&
    (error as { name?: unknown }).name === 'AbortError'
  )
}

export function isForbiddenError(error: unknown): boolean {
  return errorStatusOf(error) === 403
}

export function errorMessageOf(error: unknown, fallback: string): string {
  if (error instanceof Error && error.message.trim()) return error.message.trim()
  return fallback
}