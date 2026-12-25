import { apiRequest } from './http'
import type { AttendanceStatus, AttendanceSummary } from './attendance'

export type { AttendanceStatus, AttendanceSummary } from './attendance'

export interface ApprovalMetricsQuery {
  from?: string
  to?: string
  deptId?: number
}

export interface ApprovalMetricsSummary {
  totalInstances: number
  runningInstances: number
  approvedInstances: number
  rejectedInstances: number
  withdrawnInstances: number
  decidedInstances: number
  approvalPassRate: number
  avgApprovalDurationSeconds: number
  avgApprovalDurationHours: number
}

export interface ApprovalProcessMetric extends ApprovalMetricsSummary {
  processDefinitionKey: string
}

export interface ApprovalMetricsView {
  from: string | null
  to: string | null
  deptId: number | null
  summary: ApprovalMetricsSummary
  byProcess: ApprovalProcessMetric[]
}

export interface ExpenseRankingQuery {
  from?: string
  to?: string
  deptId?: number
  limit?: number
}

export interface ExpenseDeptRankItem {
  rank: number
  deptId: number
  deptName: string
  applyCount: number
  approvedCount: number
  runningCount: number
  rejectedCount: number
  withdrawnCount: number
  totalAmount: number
  approvedAmount: number
}

export interface ExpenseRankingView {
  from: string | null
  to: string | null
  deptId: number | null
  limit: number
  totalDepartments: number
  grandTotalAmount: number
  grandApprovedAmount: number
  records: ExpenseDeptRankItem[]
}

export interface AttendanceDashboardQuery {
  month?: string
  deptId?: number
}

export interface AttendanceStatusCount {
  status: AttendanceStatus
  label: string
  count: number
}

export interface AttendanceDailyMetric {
  date: string
  recordDays: number
  normalDays: number
  lateDays: number
  earlyLeaveDays: number
  absentDays: number
  leaveDays: number
  businessTripDays: number
  fieldDays: number
  restDays: number
}

export interface AttendanceDashboardView {
  month: string
  from: string
  to: string
  deptId: number | null
  summary: AttendanceSummary
  statusDistribution: AttendanceStatusCount[]
  daily: AttendanceDailyMetric[]
}

type QueryValue = string | number | null | undefined

function buildQuery(params: Record<string, QueryValue>): string {
  const search = new URLSearchParams()
  for (const [key, raw] of Object.entries(params)) {
    if (raw === undefined || raw === null) continue
    const value = String(raw).trim()
    if (!value) continue
    search.set(key, value)
  }
  const query = search.toString()
  return query ? `?${query}` : ''
}

/** 数据看板指标 API：统一权限 dashboard:metrics:view，均为只读 GET。 */
export function getApprovalMetricsApi(
  query: ApprovalMetricsQuery = {},
  signal?: AbortSignal,
): Promise<ApprovalMetricsView> {
  const search = buildQuery({
    from: query.from,
    to: query.to,
    deptId: query.deptId,
  })
  return apiRequest<ApprovalMetricsView>(`/dashboard/approval-metrics${search}`, {
    signal,
  })
}

export function getExpenseRankingApi(
  query: ExpenseRankingQuery = {},
  signal?: AbortSignal,
): Promise<ExpenseRankingView> {
  const search = buildQuery({
    from: query.from,
    to: query.to,
    deptId: query.deptId,
    limit: query.limit,
  })
  return apiRequest<ExpenseRankingView>(`/dashboard/expense-ranking${search}`, {
    signal,
  })
}

export function getAttendanceDashboardApi(
  query: AttendanceDashboardQuery = {},
  signal?: AbortSignal,
): Promise<AttendanceDashboardView> {
  const search = buildQuery({
    month: query.month,
    deptId: query.deptId,
  })
  return apiRequest<AttendanceDashboardView>(`/dashboard/attendance-monthly${search}`, {
    signal,
  })
}