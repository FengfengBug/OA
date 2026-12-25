import type {
  AnnualLeaveApplicationItem,
  AnnualLeaveMonthUsage,
  AttendanceEmployee,
  AttendanceRecord,
  AttendanceStatus,
  AttendanceSummary,
  SaveAttendanceRecordPayload,
} from '@/api/attendance'

export const ATTENDANCE_PERMISSIONS = {
  list: 'business:attendance:list',
  clock: 'business:attendance:clock',
  manage: 'business:attendance:manage',
  annualStats: 'business:attendance:annual:stats',
} as const

export const ATTENDANCE_LIMITS = {
  remark: 200,
  keyword: 64,
  pageSize: 8,
  annualPageSize: 8,
  maxPageSize: 100,
} as const

export interface AttendanceOption<T extends string = string> {
  value: T
  label: string
}

export const ATTENDANCE_STATUS_OPTIONS: AttendanceOption<AttendanceStatus>[] = [
  { value: 'NORMAL', label: '正常' },
  { value: 'LATE', label: '迟到' },
  { value: 'EARLY_LEAVE', label: '早退' },
  { value: 'ABSENT', label: '缺勤' },
  { value: 'LEAVE', label: '请假' },
  { value: 'BUSINESS_TRIP', label: '出差' },
  { value: 'FIELD', label: '外勤' },
  { value: 'REST', label: '休息' },
]

export const ATTENDANCE_STATUS_FILTER_OPTIONS: AttendanceOption<'ALL' | AttendanceStatus>[] = [
  { value: 'ALL', label: '全部状态' },
  ...ATTENDANCE_STATUS_OPTIONS,
]

export const ANNUAL_LEAVE_STATUS_OPTIONS: AttendanceOption[] = [
  { value: 'RUNNING', label: '审批中' },
  { value: 'APPROVED', label: '已通过' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'WITHDRAWN', label: '已撤回' },
  { value: 'CLOSED', label: '已销假' },
]

const STATUS_LABEL: Record<string, string> = Object.fromEntries(
  ATTENDANCE_STATUS_OPTIONS.map((item) => [item.value, item.label]),
)
const LEAVE_STATUS_LABEL: Record<string, string> = Object.fromEntries(
  ANNUAL_LEAVE_STATUS_OPTIONS.map((item) => [item.value, item.label]),
)
const REQUIRED_TIME_STATUSES = new Set<AttendanceStatus>(['NORMAL', 'LATE', 'EARLY_LEAVE'])

export type AttendanceStatusTone =
  | 'normal'
  | 'late'
  | 'early'
  | 'absent'
  | 'leave'
  | 'trip'
  | 'field'
  | 'rest'
  | 'unknown'

const STATUS_TONE: Record<string, AttendanceStatusTone> = {
  NORMAL: 'normal',
  LATE: 'late',
  EARLY_LEAVE: 'early',
  ABSENT: 'absent',
  LEAVE: 'leave',
  BUSINESS_TRIP: 'trip',
  FIELD: 'field',
  REST: 'rest',
}

export function attendanceStatusLabel(value: string | null | undefined): string {
  return (value && STATUS_LABEL[value]) || '未知'
}

export function attendanceStatusTone(value: string | null | undefined): AttendanceStatusTone {
  return (value && STATUS_TONE[value]) || 'unknown'
}

export function attendanceSourceLabel(value: string | null | undefined): string {
  if (value === 'CLOCK') return '打卡'
  if (value === 'MANUAL') return '补录'
  return '未知'
}

export function annualLeaveStatusLabel(value: string | null | undefined): string {
  return (value && LEAVE_STATUS_LABEL[value]) || '未知'
}

export function annualLeaveStatusTone(value: string | null | undefined): string {
  if (value === 'APPROVED' || value === 'CLOSED') return 'approved'
  if (value === 'RUNNING') return 'running'
  if (value === 'REJECTED') return 'rejected'
  return 'withdrawn'
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

export function isValidMonthString(value: string): boolean {
  const matched = /^(\d{4})-(\d{2})$/.exec(value)
  if (!matched) return false
  const year = Number(matched[1])
  const month = Number(matched[2])
  return year >= 2000 && year <= 2100 && month >= 1 && month <= 12
}

export function currentMonthString(date: Date = new Date()): string {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}`
}

export function shiftMonth(month: string, offset: number): string {
  const safe = isValidMonthString(month) ? month : currentMonthString()
  const [year, monthNumber] = safe.split('-').map(Number)
  const shifted = new Date(year!, monthNumber! - 1 + offset, 1)
  return `${shifted.getFullYear()}-${pad2(shifted.getMonth() + 1)}`
}

export function monthLabel(month: string): string {
  if (!isValidMonthString(month)) return month || '—'
  const [year, monthNumber] = month.split('-')
  return `${year} 年 ${Number(monthNumber)} 月`
}

export function isValidDateString(value: string): boolean {
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  if (!matched) return false
  const year = Number(matched[1])
  const month = Number(matched[2])
  const day = Number(matched[3])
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

const WEEKDAY_LABEL = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

export function formatDateLabel(date: string | null | undefined): string {
  if (!date) return '—'
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!matched) return date
  const parsed = new Date(Number(matched[1]), Number(matched[2]) - 1, Number(matched[3]))
  if (Number.isNaN(parsed.getTime())) return date
  return `${date} ${WEEKDAY_LABEL[parsed.getDay()]}`
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(value)
  if (matched) return `${matched[1]} ${matched[2]}`
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}

export function formatClock(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /[T ](\d{2}:\d{2})/.exec(value)
  return matched ? matched[1] : '—'
}

export function formatRecordTimes(
  checkIn: string | null | undefined,
  checkOut: string | null | undefined,
): string {
  if (!checkIn && !checkOut) return '—'
  const inText = checkIn ? formatClock(checkIn) : '未打卡'
  const outText = checkOut ? formatClock(checkOut) : '未打卡'
  return `${inText} – ${outText}`
}

export function formatMinutes(minutes: number | null | undefined): string {
  const safe = Math.max(0, Math.round(Number(minutes ?? 0)))
  const hours = Math.floor(safe / 60)
  const rest = safe % 60
  if (hours <= 0) return `${rest} 分钟`
  if (rest === 0) return `${hours} 小时`
  return `${hours} 小时 ${rest} 分`
}

export function formatDays(days: number | string | null | undefined): string {
  const value = Number(days ?? 0)
  return `${Number.isFinite(value) ? value.toFixed(1) : '0.0'} 天`
}

export function formatPercent(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  return `${Number.isFinite(numeric) ? numeric.toFixed(2) : '0.00'}%`
}

export function formatRate(value: number | string | null | undefined): string {
  const numeric = Number(value ?? 0)
  return `${Number.isFinite(numeric) ? numeric.toFixed(2) : '0.00'}`
}

export function maxMonthlyLeaveDays(usage: AnnualLeaveMonthUsage[]): number {
  const max = usage.reduce((current, item) => Math.max(current, Number(item.days ?? 0)), 0)
  return Math.max(1, max)
}

export function annualLeaveBarWidth(days: number | string, max: number): string {
  const value = Number(days ?? 0)
  if (!Number.isFinite(value) || value <= 0 || max <= 0) return '0%'
  return `${Math.min(100, Math.round((value / max) * 100))}%`
}

export function attendanceRateTone(value: number | null | undefined): string {
  const rate = Number(value ?? 0)
  if (rate >= 90) return 'good'
  if (rate >= 70) return 'warn'
  return 'danger'
}

export function displayEmployeeName(employee: AttendanceEmployee): string {
  return employee.deptName ? `${employee.displayName} · ${employee.deptName}` : employee.displayName
}

export function summaryWorkLabel(summary: AttendanceSummary): string {
  return formatMinutes(summary.workMinutes)
}

export function applicationEffectiveDays(item: AnnualLeaveApplicationItem): number {
  if (item.status !== 'CLOSED') return Number(item.totalDays ?? 0)
  return Math.max(0, Number(item.totalDays ?? 0) - Number(item.cancelledDays ?? 0))
}

export function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
}

export function errorMessageOf(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof Error && error.message.trim()) return error.message
  return fallback
}

// ---------------------------------------------------------------------------
// 考勤补录/修正表单
// ---------------------------------------------------------------------------

export interface AttendanceRecordFormState {
  userId: string | number | null
  attendanceDate: string
  status: AttendanceStatus
  checkInTime: string
  checkOutTime: string
  remark: string
}

export type AttendanceRecordFormField = keyof AttendanceRecordFormState
export type AttendanceRecordFormErrors = Partial<Record<AttendanceRecordFormField, string>>

export interface AttendanceRecordFormValidation {
  valid: boolean
  errors: AttendanceRecordFormErrors
  payload: SaveAttendanceRecordPayload | null
}

export function emptyRecordForm(
  userId: string | number | null = '',
  today: string = todayDateString(),
): AttendanceRecordFormState {
  return {
    userId,
    attendanceDate: today,
    status: 'NORMAL',
    checkInTime: '',
    checkOutTime: '',
    remark: '',
  }
}

export function recordFormFromRecord(record: AttendanceRecord): AttendanceRecordFormState {
  return {
    userId: String(record.userId),
    attendanceDate: record.attendanceDate,
    status: record.status,
    checkInTime: record.checkInTime ? formatClock(record.checkInTime) : '',
    checkOutTime: record.checkOutTime ? formatClock(record.checkOutTime) : '',
    remark: record.remark ?? '',
  }
}

function isValidClock(value: string): boolean {
  return /^([01]\d|2[0-3]):[0-5]\d$/.test(value)
}

export function validateRecordForm(
  form: AttendanceRecordFormState,
  today: string = todayDateString(),
): AttendanceRecordFormValidation {
  const errors: AttendanceRecordFormErrors = {}
  const userIdText = String(form.userId ?? '').trim()
  const attendanceDate = form.attendanceDate.trim()
  const checkInTime = form.checkInTime.trim()
  const checkOutTime = form.checkOutTime.trim()
  const remark = form.remark.trim()

  let userId = 0
  if (!userIdText) {
    errors.userId = '请选择员工'
  } else if (!/^\d+$/.test(userIdText) || Number(userIdText) <= 0) {
    errors.userId = '请选择有效的员工'
  } else {
    userId = Number(userIdText)
  }

  if (!isValidDateString(attendanceDate)) {
    errors.attendanceDate = '请选择有效的考勤日期'
  } else if (attendanceDate > today) {
    errors.attendanceDate = '考勤日期不能晚于今天'
  }

  const validStatus = ATTENDANCE_STATUS_OPTIONS.some((item) => item.value === form.status)
  if (!validStatus) {
    errors.status = '请选择考勤状态'
  }

  const checkInOk = !checkInTime || isValidClock(checkInTime)
  const checkOutOk = !checkOutTime || isValidClock(checkOutTime)
  if (!checkInOk) errors.checkInTime = '上班时间格式应为 HH:mm'
  if (!checkOutOk) errors.checkOutTime = '下班时间格式应为 HH:mm'

  if (validStatus && REQUIRED_TIME_STATUSES.has(form.status) && !checkInTime) {
    errors.checkInTime = '正常 / 迟到 / 早退状态必须填写上班时间'
  }
  if (checkInOk && checkOutOk && checkInTime && checkOutTime && checkOutTime <= checkInTime) {
    errors.checkOutTime = '下班时间必须晚于上班时间'
  }
  if (remark.length > ATTENDANCE_LIMITS.remark) {
    errors.remark = `备注不能超过 ${ATTENDANCE_LIMITS.remark} 个字符`
  }

  const valid = Object.keys(errors).length === 0
  return {
    valid,
    errors,
    payload: valid
      ? {
          userId,
          attendanceDate,
          status: form.status,
          checkInTime: checkInTime ? `${attendanceDate}T${checkInTime}:00` : undefined,
          checkOutTime: checkOutTime ? `${attendanceDate}T${checkOutTime}:00` : undefined,
          remark: remark || undefined,
        }
      : null,
  }
}