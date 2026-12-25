import type { EChartsCoreOption } from 'echarts/core'
import type {
  ApprovalMetricsSummary,
  AttendanceDailyMetric,
  AttendanceStatus,
  AttendanceStatusCount,
  ExpenseDeptRankItem,
} from '@/api/dashboard'
import {
  attendanceStatusLabel,
  formatCompactCurrency,
  formatCurrency,
  formatInteger,
  formatPercent,
} from './dashboard-presenter'
import type { ExpenseTrendPoint } from './dashboard-presenter'

export interface DashboardChartPalette {
  blue: string
  green: string
  amber: string
  red: string
  purple: string
  teal: string
  textPrimary: string
  textSecondary: string
  textTertiary: string
  textQuaternary: string
  gridLine: string
  surface: string
  tooltipBg: string
  tooltipBorder: string
  fontFamily: string
  status: Record<AttendanceStatus, string>
}

function readToken(
  style: CSSStyleDeclaration | null,
  name: string,
  fallback: string,
): string {
  if (!style) return fallback
  const value = style.getPropertyValue(name).trim()
  return value || fallback
}

/**
 * 从当前主题的 CSS 令牌解析 ECharts 需要的真实颜色值（ECharts 无法直接解析 CSS 变量）。
 * 所有颜色均来自 design-system/tokens.css，不在此处硬编码色值。
 */
export function resolveChartPalette(root?: Element | null): DashboardChartPalette {
  const element =
    root ?? (typeof document !== 'undefined' ? document.documentElement : null)
  let style: CSSStyleDeclaration | null = null
  if (element && typeof getComputedStyle === 'function') {
    try {
      style = getComputedStyle(element)
    } catch {
      style = null
    }
  }
  const token = (name: string, fallbackToken = '--accent-blue') =>
    readToken(style, name, readToken(style, fallbackToken, 'transparent'))

  const blue = token('--accent-blue')
  const green = token('--accent-green')
  const amber = token('--accent-amber')
  const red = token('--accent-red')
  const purple = token('--accent-purple')
  const teal = token('--accent-teal')
  const textPrimary = token('--text-primary')
  const textSecondary = token('--text-secondary')
  const textTertiary = token('--text-tertiary')
  const textQuaternary = token('--text-quaternary', '--text-tertiary')
  const gridLine = token('--border-subtle', '--border-default')
  const surface = token('--surface-card', '--bg-elevated')
  const tooltipBg = token('--surface-control', '--surface-card')
  const tooltipBorder = token('--border-default', '--border-subtle')
  const warningInk = token('--warning-ink', '--accent-amber')

  return {
    blue,
    green,
    amber,
    red,
    purple,
    teal,
    textPrimary,
    textSecondary,
    textTertiary,
    textQuaternary,
    gridLine,
    surface,
    tooltipBg,
    tooltipBorder,
    fontFamily: readToken(style, '--font-sans', 'sans-serif'),
    status: {
      NORMAL: green,
      LATE: amber,
      EARLY_LEAVE: warningInk,
      ABSENT: red,
      LEAVE: purple,
      BUSINESS_TRIP: blue,
      FIELD: teal,
      REST: textQuaternary,
    },
  }
}

interface TooltipParam {
  dataIndex?: number
  name?: string
  value?: unknown
  percent?: number
}

function toParamList(params: unknown): TooltipParam[] {
  return Array.isArray(params)
    ? (params as TooltipParam[])
    : [params as TooltipParam]
}

function escapeHtml(value: string): string {
  return value
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;')
}

function tooltipBase(
  palette: DashboardChartPalette,
  animated: boolean,
): Record<string, unknown> {
  return {
    confine: true,
    backgroundColor: palette.tooltipBg,
    borderColor: palette.tooltipBorder,
    borderWidth: 1,
    padding: [10, 12],
    transitionDuration: animated ? 0.18 : 0,
    textStyle: {
      color: palette.textPrimary,
      fontSize: 12,
      fontFamily: palette.fontFamily,
    },
    extraCssText:
      'border-radius:14px;box-shadow:var(--shadow-lg);backdrop-filter:var(--glass-blur);-webkit-backdrop-filter:var(--glass-blur);',
  }
}

function animationBase(animated: boolean): Record<string, unknown> {
  return {
    animation: animated,
    animationDuration: animated ? 520 : 0,
    animationEasing: 'cubicOut',
    animationDurationUpdate: animated ? 320 : 0,
  }
}

function tooltipHeader(title: string, palette: DashboardChartPalette): string {
  return `<div style="font-size:12px;font-weight:600;color:${palette.textPrimary};margin-bottom:6px;">${escapeHtml(title)}</div>`
}

function tooltipRow(
  label: string,
  value: string,
  color: string,
  palette: DashboardChartPalette,
): string {
  return `<div style="display:flex;align-items:center;justify-content:space-between;gap:18px;font-size:12px;line-height:1.75;color:${palette.textSecondary};"><span style="display:inline-flex;align-items:center;gap:6px;"><span style="width:7px;height:7px;border-radius:50%;background:${color};flex:none;"></span>${escapeHtml(label)}</span><strong style="color:${palette.textPrimary};font-weight:600;font-variant-numeric:tabular-nums;">${escapeHtml(value)}</strong></div>`
}

export function buildApprovalDonutOption(
  summary: ApprovalMetricsSummary,
  palette: DashboardChartPalette,
  animated: boolean,
): EChartsCoreOption {
  const total = Math.max(0, Number(summary.totalInstances ?? 0))
  const items = [
    { name: '审批通过', value: Number(summary.approvedInstances ?? 0), color: palette.green },
    { name: '审批驳回', value: Number(summary.rejectedInstances ?? 0), color: palette.red },
    { name: '进行中', value: Number(summary.runningInstances ?? 0), color: palette.blue },
    { name: '已撤回', value: Number(summary.withdrawnInstances ?? 0), color: palette.textQuaternary },
  ]
  const data = items
    .filter((item) => item.value > 0)
    .map((item) => ({
      name: item.name,
      value: item.value,
      itemStyle: { color: item.color },
    }))

  return {
    ...animationBase(animated),
    title: {
      text: formatInteger(total),
      subtext: '流程实例',
      left: 'center',
      top: '38%',
      textAlign: 'center',
      itemGap: 4,
      textStyle: {
        color: palette.textPrimary,
        fontSize: 30,
        fontWeight: 700,
        fontFamily: palette.fontFamily,
      },
      subtextStyle: {
        color: palette.textTertiary,
        fontSize: 12,
        fontFamily: palette.fontFamily,
      },
    },
    tooltip: {
      ...tooltipBase(palette, animated),
      trigger: 'item',
      formatter: (params: unknown) => {
        const param = toParamList(params)[0]
        if (!param) return ''
        const value = Number(param.value ?? 0)
        const percent = total > 0 ? (value / total) * 100 : 0
        return [
          tooltipHeader(param.name ?? '', palette),
          `<div style="display:flex;justify-content:space-between;gap:18px;font-size:12px;color:${palette.textSecondary};"><span>${formatInteger(value)} 个实例</span><strong style="color:${palette.textPrimary};">${formatPercent(percent)}</strong></div>`,
        ].join('')
      },
    },
    series: [
      {
        name: '流程实例',
        type: 'pie',
        radius: ['64%', '84%'],
        center: ['50%', '50%'],
        avoidLabelOverlap: false,
        minAngle: 2,
        itemStyle: {
          borderColor: palette.surface,
          borderWidth: 3,
          borderRadius: 5,
        },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scale: true, scaleSize: 5 },
        data,
      },
    ],
  }
}

export function buildExpenseTrendOption(
  points: ExpenseTrendPoint[],
  palette: DashboardChartPalette,
  animated: boolean,
): EChartsCoreOption {
  return {
    ...animationBase(animated),
    grid: { left: 8, right: 16, top: 44, bottom: 6, containLabel: true },
    legend: {
      top: 0,
      right: 0,
      itemWidth: 10,
      itemHeight: 10,
      itemGap: 16,
      icon: 'roundRect',
      textStyle: {
        color: palette.textSecondary,
        fontSize: 12,
        fontFamily: palette.fontFamily,
      },
      data: ['申请总额', '已通过'],
    },
    tooltip: {
      ...tooltipBase(palette, animated),
      trigger: 'axis',
      axisPointer: {
        type: 'line',
        lineStyle: { color: palette.gridLine, width: 1, type: 'dashed' },
      },
      formatter: (params: unknown) => {
        const list = toParamList(params)
        const index = list[0]?.dataIndex ?? 0
        const point = points[index]
        if (!point) return ''
        return [
          tooltipHeader(`${point.month} 报销金额`, palette),
          tooltipRow('申请总额', formatCurrency(point.totalAmount), palette.blue, palette),
          tooltipRow('已通过金额', formatCurrency(point.approvedAmount), palette.green, palette),
        ].join('')
      },
    },
    xAxis: {
      type: 'category',
      boundaryGap: false,
      data: points.map((point) => point.label),
      axisLine: { lineStyle: { color: palette.gridLine } },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textTertiary,
        fontSize: 11,
        margin: 12,
        fontFamily: palette.fontFamily,
      },
    },
    yAxis: {
      type: 'value',
      splitNumber: 4,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textTertiary,
        fontSize: 11,
        fontFamily: palette.fontFamily,
        formatter: (value: number) => formatCompactCurrency(value),
      },
      splitLine: { lineStyle: { color: palette.gridLine, type: 'dashed' } },
    },
    series: [
      {
        name: '申请总额',
        type: 'line',
        smooth: 0.35,
        symbol: 'circle',
        symbolSize: 7,
        showSymbol: true,
        lineStyle: { color: palette.blue, width: 3 },
        itemStyle: {
          color: palette.blue,
          borderColor: palette.surface,
          borderWidth: 2,
        },
        areaStyle: { color: palette.blue, opacity: 0.16 },
        emphasis: { focus: 'series' },
        data: points.map((point) => point.totalAmount),
      },
      {
        name: '已通过',
        type: 'line',
        smooth: 0.35,
        symbol: 'circle',
        symbolSize: 6,
        showSymbol: true,
        lineStyle: { color: palette.green, width: 2.5 },
        itemStyle: {
          color: palette.green,
          borderColor: palette.surface,
          borderWidth: 2,
        },
        areaStyle: { color: palette.green, opacity: 0.12 },
        emphasis: { focus: 'series' },
        data: points.map((point) => point.approvedAmount),
      },
    ],
  }
}

export function buildExpenseRankingOption(
  records: ExpenseDeptRankItem[],
  palette: DashboardChartPalette,
  animated: boolean,
): EChartsCoreOption {
  return {
    ...animationBase(animated),
    grid: { left: 4, right: 66, top: 12, bottom: 4, containLabel: true },
    tooltip: {
      ...tooltipBase(palette, animated),
      trigger: 'axis',
      axisPointer: {
        type: 'shadow',
        shadowStyle: { color: palette.gridLine, opacity: 0.3 },
      },
      formatter: (params: unknown) => {
        const list = toParamList(params)
        const index = list[0]?.dataIndex ?? 0
        const item = records[index]
        if (!item) return ''
        return [
          tooltipHeader(item.deptName, palette),
          tooltipRow('申请总额', formatCurrency(item.totalAmount), palette.blue, palette),
          tooltipRow('已通过金额', formatCurrency(item.approvedAmount), palette.green, palette),
          `<div style="margin-top:6px;padding-top:6px;border-top:1px solid ${palette.gridLine};font-size:11px;line-height:1.7;color:${palette.textTertiary};">申请 ${formatInteger(item.applyCount)} 单 · 通过 ${formatInteger(item.approvedCount)} · 进行中 ${formatInteger(item.runningCount)} · 驳回 ${formatInteger(item.rejectedCount)} · 撤回 ${formatInteger(item.withdrawnCount)}</div>`,
        ].join('')
      },
    },
    xAxis: {
      type: 'value',
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textTertiary,
        fontSize: 11,
        fontFamily: palette.fontFamily,
        formatter: (value: number) => formatCompactCurrency(value),
      },
      splitLine: { lineStyle: { color: palette.gridLine, type: 'dashed' } },
    },
    yAxis: {
      type: 'category',
      inverse: true,
      data: records.map((item) => item.deptName),
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textSecondary,
        fontSize: 12,
        margin: 10,
        width: 96,
        overflow: 'truncate',
        ellipsis: '…',
        fontFamily: palette.fontFamily,
      },
    },
    series: [
      {
        name: '申请总额',
        type: 'bar',
        barWidth: 11,
        barGap: '28%',
        itemStyle: { color: palette.blue, borderRadius: [0, 5, 5, 0] },
        label: {
          show: true,
          position: 'right',
          distance: 6,
          color: palette.textSecondary,
          fontSize: 11,
          fontFamily: palette.fontFamily,
          formatter: (params: { value?: unknown }) =>
            formatCompactCurrency(Number(params?.value ?? 0)),
        },
        emphasis: { focus: 'series' },
        data: records.map((item) => Number(item.totalAmount ?? 0)),
      },
      {
        name: '已通过金额',
        type: 'bar',
        barWidth: 11,
        itemStyle: { color: palette.green, borderRadius: [0, 5, 5, 0] },
        emphasis: { focus: 'series' },
        data: records.map((item) => Number(item.approvedAmount ?? 0)),
      },
    ],
  }
}

export function buildAttendanceDonutOption(
  distribution: AttendanceStatusCount[],
  palette: DashboardChartPalette,
  animated: boolean,
): EChartsCoreOption {
  const total = distribution.reduce(
    (sum, item) => sum + Math.max(0, Number(item.count ?? 0)),
    0,
  )
  const data = distribution
    .filter((item) => Number(item.count ?? 0) > 0)
    .map((item) => ({
      name: item.label?.trim() || attendanceStatusLabel(item.status),
      value: Number(item.count ?? 0),
      itemStyle: {
        color: palette.status[item.status] ?? palette.textTertiary,
      },
    }))

  return {
    ...animationBase(animated),
    title: {
      text: formatInteger(total),
      subtext: '记录天数',
      left: 'center',
      top: '38%',
      textAlign: 'center',
      itemGap: 4,
      textStyle: {
        color: palette.textPrimary,
        fontSize: 28,
        fontWeight: 700,
        fontFamily: palette.fontFamily,
      },
      subtextStyle: {
        color: palette.textTertiary,
        fontSize: 12,
        fontFamily: palette.fontFamily,
      },
    },
    tooltip: {
      ...tooltipBase(palette, animated),
      trigger: 'item',
      formatter: (params: unknown) => {
        const param = toParamList(params)[0]
        if (!param) return ''
        const value = Number(param.value ?? 0)
        const percent = total > 0 ? (value / total) * 100 : 0
        return [
          tooltipHeader(param.name ?? '', palette),
          `<div style="display:flex;justify-content:space-between;gap:18px;font-size:12px;color:${palette.textSecondary};"><span>${formatInteger(value)} 人次</span><strong style="color:${palette.textPrimary};">${formatPercent(percent)}</strong></div>`,
        ].join('')
      },
    },
    series: [
      {
        name: '考勤状态',
        type: 'pie',
        radius: ['64%', '84%'],
        center: ['50%', '50%'],
        avoidLabelOverlap: false,
        minAngle: 2,
        itemStyle: {
          borderColor: palette.surface,
          borderWidth: 3,
          borderRadius: 5,
        },
        label: { show: false },
        labelLine: { show: false },
        emphasis: { scale: true, scaleSize: 5 },
        data,
      },
    ],
  }
}

interface AttendanceDailySeries {
  name: string
  color: string
  value: (item: AttendanceDailyMetric) => number
}

export function buildAttendanceDailyOption(
  daily: AttendanceDailyMetric[],
  palette: DashboardChartPalette,
  animated: boolean,
): EChartsCoreOption {
  const seriesDefs: AttendanceDailySeries[] = [
    { name: '正常', color: palette.status.NORMAL, value: (item) => Number(item.normalDays ?? 0) },
    {
      name: '异常',
      color: palette.status.LATE,
      value: (item) =>
        Number(item.lateDays ?? 0) +
        Number(item.earlyLeaveDays ?? 0) +
        Number(item.absentDays ?? 0),
    },
    {
      name: '假勤/外勤',
      color: palette.status.LEAVE,
      value: (item) =>
        Number(item.leaveDays ?? 0) +
        Number(item.businessTripDays ?? 0) +
        Number(item.fieldDays ?? 0),
    },
    { name: '休息', color: palette.status.REST, value: (item) => Number(item.restDays ?? 0) },
  ]

  const statusRows: Array<{
    key: keyof AttendanceDailyMetric
    status: AttendanceStatus
  }> = [
    { key: 'normalDays', status: 'NORMAL' },
    { key: 'lateDays', status: 'LATE' },
    { key: 'earlyLeaveDays', status: 'EARLY_LEAVE' },
    { key: 'absentDays', status: 'ABSENT' },
    { key: 'leaveDays', status: 'LEAVE' },
    { key: 'businessTripDays', status: 'BUSINESS_TRIP' },
    { key: 'fieldDays', status: 'FIELD' },
    { key: 'restDays', status: 'REST' },
  ]

  return {
    ...animationBase(animated),
    grid: { left: 4, right: 10, top: 18, bottom: 4, containLabel: true },
    tooltip: {
      ...tooltipBase(palette, animated),
      trigger: 'axis',
      axisPointer: {
        type: 'shadow',
        shadowStyle: { color: palette.gridLine, opacity: 0.3 },
      },
      formatter: (params: unknown) => {
        const list = toParamList(params)
        const index = list[0]?.dataIndex ?? 0
        const item = daily[index]
        if (!item) return ''
        const rows = statusRows
          .map(({ key, status }) => ({
            status,
            value: Number(item[key] ?? 0),
          }))
          .filter((entry) => entry.value > 0)
        const header = `${item.date} · ${formatInteger(item.recordDays)} 条记录`
        if (rows.length === 0) {
          return `${tooltipHeader(header, palette)}<div style="font-size:12px;color:${palette.textTertiary};">当日无考勤记录</div>`
        }
        return [
          tooltipHeader(header, palette),
          ...rows.map((entry) =>
            tooltipRow(
              attendanceStatusLabel(entry.status),
              `${formatInteger(entry.value)} 人次`,
              palette.status[entry.status],
              palette,
            ),
          ),
        ].join('')
      },
    },
    xAxis: {
      type: 'category',
      data: daily.map((item) => String(Number(item.date.slice(8, 10)))),
      axisLine: { lineStyle: { color: palette.gridLine } },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textTertiary,
        fontSize: 11,
        margin: 10,
        hideOverlap: true,
        fontFamily: palette.fontFamily,
      },
    },
    yAxis: {
      type: 'value',
      minInterval: 1,
      splitNumber: 4,
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        color: palette.textTertiary,
        fontSize: 11,
        fontFamily: palette.fontFamily,
      },
      splitLine: { lineStyle: { color: palette.gridLine, type: 'dashed' } },
    },
    series: seriesDefs.map((def) => ({
      name: def.name,
      type: 'bar',
      stack: 'daily',
      barMaxWidth: 10,
      itemStyle: {
        color: def.color,
        borderRadius: [3, 3, 0, 0],
      },
      emphasis: { focus: 'series' },
      data: daily.map((item) => def.value(item)),
    })),
  }
}