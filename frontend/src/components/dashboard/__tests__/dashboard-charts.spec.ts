// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest'
import type {
  ApprovalMetricsSummary,
  AttendanceDailyMetric,
  AttendanceStatusCount,
  ExpenseDeptRankItem,
} from '@/api/dashboard'
import {
  buildApprovalDonutOption,
  buildAttendanceDailyOption,
  buildAttendanceDonutOption,
  buildExpenseRankingOption,
  buildExpenseTrendOption,
  resolveChartPalette,
} from '@/components/dashboard/dashboard-charts'
import type { DashboardChartPalette } from '@/components/dashboard/dashboard-charts'
import type { ExpenseTrendPoint } from '@/components/dashboard/dashboard-presenter'

const palette: DashboardChartPalette = {
  blue: 'blue-token',
  green: 'green-token',
  amber: 'amber-token',
  red: 'red-token',
  purple: 'purple-token',
  teal: 'teal-token',
  textPrimary: 'text-primary-token',
  textSecondary: 'text-secondary-token',
  textTertiary: 'text-tertiary-token',
  textQuaternary: 'text-quaternary-token',
  gridLine: 'grid-line-token',
  surface: 'surface-token',
  tooltipBg: 'tooltip-bg-token',
  tooltipBorder: 'tooltip-border-token',
  fontFamily: 'font-token',
  status: {
    NORMAL: 'status-normal',
    LATE: 'status-late',
    EARLY_LEAVE: 'status-early',
    ABSENT: 'status-absent',
    LEAVE: 'status-leave',
    BUSINESS_TRIP: 'status-trip',
    FIELD: 'status-field',
    REST: 'status-rest',
  },
}

const SUMMARY: ApprovalMetricsSummary = {
  totalInstances: 12,
  runningInstances: 2,
  approvedInstances: 8,
  rejectedInstances: 1,
  withdrawnInstances: 1,
  decidedInstances: 9,
  approvalPassRate: 88.89,
  avgApprovalDurationSeconds: 5400,
  avgApprovalDurationHours: 1.5,
}

const TREND: ExpenseTrendPoint[] = [
  { month: '2026-11', label: '11月', totalAmount: 100, approvedAmount: 80 },
  { month: '2026-12', label: '12月', totalAmount: 250.5, approvedAmount: 200 },
]

const RECORDS: ExpenseDeptRankItem[] = [
  {
    rank: 1,
    deptId: 10,
    deptName: '研发部',
    applyCount: 6,
    approvedCount: 4,
    runningCount: 1,
    rejectedCount: 1,
    withdrawnCount: 0,
    totalAmount: 80000,
    approvedAmount: 65000,
  },
  {
    rank: 2,
    deptId: 20,
    deptName: '财务部',
    applyCount: 3,
    approvedCount: 2,
    runningCount: 1,
    rejectedCount: 0,
    withdrawnCount: 0,
    totalAmount: 30000.5,
    approvedAmount: 23000.25,
  },
]

const DISTRIBUTION: AttendanceStatusCount[] = [
  { status: 'NORMAL', label: '正常', count: 20 },
  { status: 'LATE', label: '迟到', count: 2 },
  { status: 'EARLY_LEAVE', label: '早退', count: 0 },
  { status: 'ABSENT', label: '缺勤', count: 1 },
  { status: 'LEAVE', label: '请假', count: 2 },
  { status: 'BUSINESS_TRIP', label: '出差', count: 2 },
  { status: 'FIELD', label: '外勤', count: 1 },
  { status: 'REST', label: '休息', count: 1 },
]

const DAILY: AttendanceDailyMetric[] = [
  {
    date: '2026-12-01',
    recordDays: 4,
    normalDays: 2,
    lateDays: 1,
    earlyLeaveDays: 0,
    absentDays: 0,
    leaveDays: 1,
    businessTripDays: 0,
    fieldDays: 0,
    restDays: 0,
  },
  {
    date: '2026-12-02',
    recordDays: 3,
    normalDays: 2,
    lateDays: 0,
    earlyLeaveDays: 1,
    absentDays: 0,
    leaveDays: 0,
    businessTripDays: 0,
    fieldDays: 0,
    restDays: 0,
  },
]

type SeriesOption = {
  name: string
  data: unknown[]
  itemStyle: Record<string, unknown>
  stack?: string
}

function seriesOf(option: unknown): SeriesOption[] {
  return (option as { series: SeriesOption[] }).series
}

describe('dashboard charts · 主题与配置生成', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('从 CSS 令牌解析图表配色并映射 8 类考勤状态色', () => {
    const tokenMap: Record<string, string> = {
      '--accent-blue': 'blue',
      '--accent-green': 'green',
      '--accent-amber': 'amber',
      '--accent-red': 'red',
      '--accent-purple': 'purple',
      '--accent-teal': 'teal',
      '--text-primary': 'text-1',
      '--text-secondary': 'text-2',
      '--text-tertiary': 'text-3',
      '--text-quaternary': 'text-4',
      '--border-subtle': 'border-subtle',
      '--border-default': 'border-default',
      '--surface-card': 'surface-card',
      '--surface-control': 'surface-control',
      '--warning-ink': 'warning-ink',
      '--font-sans': 'font-sans',
    }
    vi.spyOn(window, 'getComputedStyle').mockReturnValue({
      getPropertyValue: (name: string) => tokenMap[name] ?? '',
    } as CSSStyleDeclaration)

    const resolved = resolveChartPalette(document.documentElement)

    expect(resolved.blue).toBe('blue')
    expect(resolved.textPrimary).toBe('text-1')
    expect(resolved.tooltipBg).toBe('surface-control')
    expect(resolved.fontFamily).toBe('font-sans')
    expect(resolved.status).toEqual({
      NORMAL: 'green',
      LATE: 'amber',
      EARLY_LEAVE: 'warning-ink',
      ABSENT: 'red',
      LEAVE: 'purple',
      BUSINESS_TRIP: 'blue',
      FIELD: 'teal',
      REST: 'text-4',
    })
  })

  it('审批环形图过滤零值状态、保留中心总量并支持关闭动画', () => {
    const option = buildApprovalDonutOption(SUMMARY, palette, false) as {
      animation: boolean
      title: { text: string; subtext: string }
      tooltip: { formatter: (params: unknown) => string }
    }
    const series = seriesOf(option)[0]!

    expect(option.animation).toBe(false)
    expect(option.title).toMatchObject({ text: '12', subtext: '流程实例' })
    expect(series.data).toHaveLength(4)
    expect(series.data[0]).toMatchObject({
      name: '审批通过',
      value: 8,
      itemStyle: { color: 'green-token' },
    })
    expect(option.tooltip.formatter({ name: '审批通过', value: 8 })).toContain('66.67%')
  })

  it('报销趋势折线图生成双系列数据、图例与金额 Tooltip', () => {
    const option = buildExpenseTrendOption(TREND, palette, true) as {
      animation: boolean
      legend: { data: string[] }
      tooltip: { formatter: (params: unknown) => string }
      xAxis: { data: string[] }
    }
    const series = seriesOf(option)

    expect(option.animation).toBe(true)
    expect(option.legend.data).toEqual(['申请总额', '已通过'])
    expect(option.xAxis.data).toEqual(['11月', '12月'])
    expect(series.map((item) => item.name)).toEqual(['申请总额', '已通过'])
    expect(series[0]!.data).toEqual([100, 250.5])
    expect(series[1]!.data).toEqual([80, 200])
    expect(series[0]!.itemStyle.color).toBe('blue-token')
    expect(option.tooltip.formatter([{ dataIndex: 1 }])).toContain('¥250.50')
    expect(option.tooltip.formatter([{ dataIndex: 1 }])).toContain('¥200.00')
  })

  it('部门排行横向柱状图按原顺序渲染总额与已通过金额', () => {
    const option = buildExpenseRankingOption(RECORDS, palette, true) as {
      yAxis: { inverse: boolean; data: string[] }
      tooltip: { formatter: (params: unknown) => string }
    }
    const series = seriesOf(option)

    expect(option.yAxis.inverse).toBe(true)
    expect(option.yAxis.data).toEqual(['研发部', '财务部'])
    expect(series[0]!.name).toBe('申请总额')
    expect(series[0]!.data).toEqual([80000, 30000.5])
    expect(series[1]!.name).toBe('已通过金额')
    expect(series[1]!.data).toEqual([65000, 23000.25])
    expect(series[0]!.itemStyle).toMatchObject({
      color: 'blue-token',
      borderRadius: [0, 5, 5, 0],
    })
    const tooltip = option.tooltip.formatter([{ dataIndex: 1 }])
    expect(tooltip).toContain('财务部')
    expect(tooltip).toContain('¥30,000.50')
    expect(tooltip).toContain('申请 3 单')
  })

  it('考勤环形图汇总记录天数并过滤零值状态', () => {
    const option = buildAttendanceDonutOption(DISTRIBUTION, palette, true) as {
      title: { text: string; subtext: string }
      tooltip: { formatter: (params: unknown) => string }
    }
    const series = seriesOf(option)[0]!

    expect(option.title).toMatchObject({ text: '29', subtext: '记录天数' })
    expect(series.data).toHaveLength(7)
    expect(series.data[0]).toMatchObject({
      name: '正常',
      value: 20,
      itemStyle: { color: 'status-normal' },
    })
  })

  it('考勤每日堆叠柱状图合并异常/假勤分组并在 Tooltip 展开 8 状态', () => {
    const option = buildAttendanceDailyOption(DAILY, palette, false) as {
      animation: boolean
      xAxis: { data: string[] }
      tooltip: { formatter: (params: unknown) => string }
    }
    const series = seriesOf(option)

    expect(option.animation).toBe(false)
    expect(option.xAxis.data).toEqual(['1', '2'])
    expect(series.map((item) => item.name)).toEqual(['正常', '异常', '假勤/外勤', '休息'])
    expect(series.every((item) => item.stack === 'daily')).toBe(true)
    expect(series[0]!.data).toEqual([2, 2])
    expect(series[1]!.data).toEqual([1, 1])
    expect(series[2]!.data).toEqual([1, 0])
    expect(series[3]!.data).toEqual([0, 0])

    const tooltip = option.tooltip.formatter([{ dataIndex: 0 }])
    expect(tooltip).toContain('2026-12-01 · 4 条记录')
    expect(tooltip).toContain('迟到')
    expect(tooltip).toContain('请假')
    expect(tooltip).not.toContain('早退')
  })
})