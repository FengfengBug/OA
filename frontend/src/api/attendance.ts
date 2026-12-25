import { apiRequest } from './http'
import type { PageResult } from './types'

export type { PageResult } from './types'

export type AttendanceStatus =
  | 'NORMAL'
  | 'LATE'
  | 'EARLY_LEAVE'
  | 'ABSENT'
  | 'LEAVE'
  | 'BUSINESS_TRIP'
  | 'FIELD'
  | 'REST'

export type AttendanceStatusFilter = 'ALL' | AttendanceStatus
export type AttendanceSource = 'CLOCK' | 'MANUAL'

export interface AttendanceSummary {
  requiredWorkdays: number
  employeeCount: number
  totalExpectedDays: number
  recordDays: number
  normalDays: number
  lateDays: number
  earlyLeaveDays: number
  absentDays: number
  leaveDays: number
  businessTripDays: number
  fieldDays: number
  restDays: number
  presentDays: number
  missingDays: number
  lateOccurrences: number
  earlyLeaveOccurrences: number
  workMinutes: number
  attendanceRate: number
}

export interface AttendanceRecord {
  id: number
  userId: number
  userName: string
  deptId: number
  deptName: string | null
  attendanceDate: string
  checkInTime: string | null
  checkOutTime: string | null
  status: AttendanceStatus
  source: AttendanceSource
  lateMinutes: number
  earlyLeaveMinutes: number
  workMinutes: number
  remark: string | null
  createdAt: string
  updatedAt: string
}

export interface AttendanceMonthView {
  month: string
  userId: number
  userName: string
  deptName: string | null
  summary: AttendanceSummary
  records: AttendanceRecord[]
  todayRecord: AttendanceRecord | null
}

export interface AttendanceMonthlyStatsView {
  month: string
  requiredWorkdays: number
  summary: AttendanceSummary
}

export interface AttendanceEmployee {
  userId: number
  username: string
  displayName: string
  deptId: number
  deptName: string
}

export interface SaveAttendanceRecordPayload {
  userId: number
  attendanceDate: string
  status: AttendanceStatus
  checkInTime?: string
  checkOutTime?: string
  remark?: string
}

export interface AttendanceRecordQuery {
  month?: string
  userId?: number
  deptId?: number
  status?: AttendanceStatusFilter
  keyword?: string
  page?: number
  size?: number
}

export interface AnnualLeaveMonthUsage {
  month: number
  days: number
}

export interface AnnualLeaveApplicationItem {
  id: number
  applyNo: string
  startDate: string
  endDate: string
  totalDays: number
  cancelledDays: number
  status: 'RUNNING' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN' | 'CLOSED'
  createdAt: string
}

export interface AnnualLeaveMineView {
  userId: number
  userName: string
  deptName: string | null
  year: number
  totalDays: number
  usedDays: number
  frozenDays: number
  availableDays: number
  initialized: boolean
  applicationCount: number
  approvedCount: number
  runningCount: number
  rejectedCount: number
  withdrawnCount: number
  closedCount: number
  monthlyUsage: AnnualLeaveMonthUsage[]
  applications: AnnualLeaveApplicationItem[]
}

export interface AnnualLeaveStatRow {
  userId: number
  username: string
  realName: string
  deptId: number
  deptName: string
  year: number
  totalDays: number
  usedDays: number
  frozenDays: number
  availableDays: number
  initialized: boolean
  annualApplicationCount: number
  runningCount: number
  approvedCount: number
  closedCount: number
}

export interface AnnualLeaveStatsSummary {
  employeeCount: number
  initializedCount: number
  totalDays: number
  usedDays: number
  frozenDays: number
  availableDays: number
  utilizationRate: number
}

export interface AnnualLeaveStatsView {
  year: number
  summary: AnnualLeaveStatsSummary
  total: number
  page: number
  size: number
  records: AnnualLeaveStatRow[]
}

export interface AnnualLeaveStatsQuery {
  year?: number
  deptId?: number
  keyword?: string
  page?: number
  size?: number
}

function appendParams(params: URLSearchParams, query: object): void {
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null) continue
    if (typeof value === 'string') {
      const trimmed = value.trim()
      if (trimmed) params.set(key, trimmed)
    } else {
      params.set(key, String(value))
    }
  }
}

function withQuery(path: string, query: object): string {
  const params = new URLSearchParams()
  appendParams(params, query)
  const search = params.toString()
  return search ? `${path}?${search}` : path
}

export function getMyAttendanceApi(
  month?: string,
  signal?: AbortSignal,
): Promise<AttendanceMonthView> {
  return apiRequest<AttendanceMonthView>(withQuery('/attendance/records/me', { month }), { signal })
}

export function clockInApi(signal?: AbortSignal): Promise<AttendanceRecord> {
  return apiRequest<AttendanceRecord>('/attendance/clock-in', { method: 'POST', signal })
}

export function clockOutApi(signal?: AbortSignal): Promise<AttendanceRecord> {
  return apiRequest<AttendanceRecord>('/attendance/clock-out', { method: 'POST', signal })
}

export function listAttendanceRecordsApi(
  query: AttendanceRecordQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<AttendanceRecord>> {
  return apiRequest<PageResult<AttendanceRecord>>(
    withQuery('/attendance/records', {
      ...query,
      status: query.status && query.status !== 'ALL' ? query.status : undefined,
    }),
    { signal },
  )
}

export function saveAttendanceRecordApi(
  payload: SaveAttendanceRecordPayload,
): Promise<AttendanceRecord> {
  return apiRequest<AttendanceRecord>('/attendance/records', { method: 'POST', body: payload })
}

export function listAttendanceEmployeesApi(
  keyword?: string,
  signal?: AbortSignal,
): Promise<AttendanceEmployee[]> {
  return apiRequest<AttendanceEmployee[]>(withQuery('/attendance/employees', { keyword }), {
    signal,
  })
}

export function getMonthlyAttendanceStatsApi(
  month?: string,
  deptId?: number,
  signal?: AbortSignal,
): Promise<AttendanceMonthlyStatsView> {
  return apiRequest<AttendanceMonthlyStatsView>(
    withQuery('/attendance/stats/monthly', { month, deptId }),
    { signal },
  )
}

export function getMyAnnualLeaveApi(
  year?: number,
  signal?: AbortSignal,
): Promise<AnnualLeaveMineView> {
  return apiRequest<AnnualLeaveMineView>(withQuery('/attendance/annual-leave/me', { year }), {
    signal,
  })
}

export function getAnnualLeaveStatsApi(
  query: AnnualLeaveStatsQuery = {},
  signal?: AbortSignal,
): Promise<AnnualLeaveStatsView> {
  return apiRequest<AnnualLeaveStatsView>(withQuery('/attendance/annual-leave/stats', query), {
    signal,
  })
}