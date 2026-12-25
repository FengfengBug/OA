<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import type { Component } from 'vue'
import {
  AlertTriangle,
  CalendarDays,
  ChevronLeft,
  ChevronRight,
  ClipboardCheck,
  Clock3,
  FileSpreadsheet,
  RefreshCw,
  ShieldAlert,
  Workflow,
} from '@lucide/vue'
import {
  getApprovalMetricsApi,
  getAttendanceDashboardApi,
  getExpenseRankingApi,
} from '@/api/dashboard'
import type {
  ApprovalMetricsView,
  AttendanceDashboardView,
  ExpenseRankingView,
} from '@/api/dashboard'
import { GlassSurface, MagneticButton } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import EChartCanvas from '@/components/dashboard/EChartCanvas.vue'
import SpringNumber from '@/components/dashboard/SpringNumber.vue'
import {
  DASHBOARD_PERMISSION,
  DASHBOARD_RANKING_LIMIT,
  DASHBOARD_TREND_MONTHS,
  DATE_RANGE_PRESETS,
  attendanceStatusLabel,
  buildExpenseTrendPoints,
  currentMonthString,
  detectDateRangePreset,
  errorMessageOf,
  formatApprovalDuration,
  formatCurrency,
  formatInteger,
  formatPercent,
  isAbortError,
  isForbiddenError,
  isValidMonthString,
  monthBounds,
  monthLabel,
  processLabel,
  processRateTone,
  recentMonths,
  resolveApprovalDurationCounter,
  resolveDateRangePreset,
  shiftMonth,
  validateDateRange,
} from '@/components/dashboard/dashboard-presenter'
import type {
  DateRangePreset,
  DateRangeValue,
  ExpenseTrendAmounts,
  ExpenseTrendPoint,
} from '@/components/dashboard/dashboard-presenter'
import {
  buildApprovalDonutOption,
  buildAttendanceDailyOption,
  buildAttendanceDonutOption,
  buildExpenseRankingOption,
  buildExpenseTrendOption,
  resolveChartPalette,
} from '@/components/dashboard/dashboard-charts'

interface KpiCard {
  key: string
  label: string
  /** 无数据时展示的占位文案 */
  value: string
  hint: string
  icon: Component
  tone: 'blue' | 'green' | 'amber' | 'violet'
  /** 数字 spring 计数的目标值；null 表示暂无数据 */
  target: number | null
  formatKey: string
  format: (value: number) => string
}

const auth = useAuthStore()

const canView = computed(() => auth.hasPermission(DASHBOARD_PERMISSION))
const forbiddenByApi = ref(false)
const hasAccess = computed(() => canView.value && !forbiddenByApi.value)

const initialNow = new Date()
const currentMonth = currentMonthString(initialNow)
const defaultRange = resolveDateRangePreset('90d', initialNow)
const filters = reactive<DateRangeValue>({ ...defaultRange })
const appliedFilters = reactive<DateRangeValue>({ ...defaultRange })
const activePreset = ref<DateRangePreset>('90d')
const filterError = ref('')

/* -------------------------------------------------------------------------- */
/* 主题与动效偏好                                                             */
/* -------------------------------------------------------------------------- */

const themeVersion = ref(0)
const reducedMotion = ref(false)
let themeObserver: MutationObserver | null = null
let motionQuery: MediaQueryList | null = null

function handleMotionChange(event: MediaQueryListEvent) {
  reducedMotion.value = event.matches
}

const palette = computed(() => {
  themeVersion.value
  return resolveChartPalette()
})
const animated = computed(() => !reducedMotion.value)

/* -------------------------------------------------------------------------- */
/* KPI 卡鼠标追踪柔光（微交互；触摸与 reduced-motion 不追踪）                  */
/* -------------------------------------------------------------------------- */

function handleKpiPointerMove(event: PointerEvent): void {
  if (!animated.value || event.pointerType === 'touch') return
  const element = event.currentTarget as HTMLElement | null
  if (!element) return
  const rect = element.getBoundingClientRect()
  element.style.setProperty('--kpi-pointer-x', `${event.clientX - rect.left}px`)
  element.style.setProperty('--kpi-pointer-y', `${event.clientY - rect.top}px`)
}

function handleKpiPointerLeave(event: PointerEvent): void {
  const element = event.currentTarget as HTMLElement | null
  if (!element) return
  element.style.removeProperty('--kpi-pointer-x')
  element.style.removeProperty('--kpi-pointer-y')
}

/* -------------------------------------------------------------------------- */
/* 审批效率                                                                   */
/* -------------------------------------------------------------------------- */

const approval = ref<ApprovalMetricsView | null>(null)
const approvalLoading = ref(false)
const approvalError = ref('')
let approvalAbort: AbortController | null = null

async function loadApproval(): Promise<void> {
  if (!hasAccess.value) return
  approvalAbort?.abort()
  const controller = new AbortController()
  approvalAbort = controller
  approvalLoading.value = true
  approvalError.value = ''
  try {
    const data = await getApprovalMetricsApi(
      {
        from: appliedFilters.from || undefined,
        to: appliedFilters.to || undefined,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    approval.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    if (isForbiddenError(error)) {
      handleForbidden()
      return
    }
    approvalError.value = errorMessageOf(error, '审批效率数据加载失败，请稍后重试')
    approval.value = null
  } finally {
    if (approvalAbort === controller) {
      approvalAbort = null
      approvalLoading.value = false
    }
  }
}

/* -------------------------------------------------------------------------- */
/* 部门报销排行                                                               */
/* -------------------------------------------------------------------------- */

const ranking = ref<ExpenseRankingView | null>(null)
const rankingLoading = ref(false)
const rankingError = ref('')
let rankingAbort: AbortController | null = null

async function loadRanking(): Promise<void> {
  if (!hasAccess.value) return
  rankingAbort?.abort()
  const controller = new AbortController()
  rankingAbort = controller
  rankingLoading.value = true
  rankingError.value = ''
  try {
    const data = await getExpenseRankingApi(
      {
        from: appliedFilters.from || undefined,
        to: appliedFilters.to || undefined,
        limit: DASHBOARD_RANKING_LIMIT,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    ranking.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    if (isForbiddenError(error)) {
      handleForbidden()
      return
    }
    rankingError.value = errorMessageOf(error, '部门报销排行加载失败，请稍后重试')
    ranking.value = null
  } finally {
    if (rankingAbort === controller) {
      rankingAbort = null
      rankingLoading.value = false
    }
  }
}

/* -------------------------------------------------------------------------- */
/* 报销趋势（前端按月组合报销排行总额，近 6 个月）                             */
/* -------------------------------------------------------------------------- */

const trend = ref<ExpenseTrendPoint[]>([])
const trendLoading = ref(false)
const trendError = ref('')
const trendCache = new Map<string, ExpenseTrendAmounts>()
let trendAbort: AbortController | null = null

const trendEndMonth = computed(() => {
  const monthPart = appliedFilters.to.slice(0, 7)
  return isValidMonthString(monthPart) ? monthPart : currentMonthString()
})
const trendMonths = computed(() =>
  recentMonths(trendEndMonth.value, DASHBOARD_TREND_MONTHS),
)

async function loadTrend(): Promise<void> {
  if (!hasAccess.value) return
  trendAbort?.abort()
  const controller = new AbortController()
  trendAbort = controller
  trendLoading.value = true
  trendError.value = ''
  const months = [...trendMonths.value]
  try {
    const missing = months.filter((month) => !trendCache.has(month))
    await Promise.all(
      missing.map(async (month) => {
        const bounds = monthBounds(month)
        const result = await getExpenseRankingApi(
          { from: bounds.from, to: bounds.to, limit: 1 },
          controller.signal,
        )
        if (controller.signal.aborted) return
        trendCache.set(month, {
          totalAmount: Number(result.grandTotalAmount ?? 0),
          approvedAmount: Number(result.grandApprovedAmount ?? 0),
        })
      }),
    )
    if (controller.signal.aborted) return
    trend.value = buildExpenseTrendPoints(months, trendCache)
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    if (isForbiddenError(error)) {
      handleForbidden()
      return
    }
    trendError.value = errorMessageOf(error, '报销趋势加载失败，请稍后重试')
    trend.value = []
  } finally {
    if (trendAbort === controller) {
      trendAbort = null
      trendLoading.value = false
    }
  }
}

/* -------------------------------------------------------------------------- */
/* 月度考勤看板                                                               */
/* -------------------------------------------------------------------------- */

const attendance = ref<AttendanceDashboardView | null>(null)
const attendanceLoading = ref(false)
const attendanceError = ref('')
const attendanceMonth = ref(currentMonth)
const attendanceMonthError = ref('')
let attendanceAbort: AbortController | null = null

async function loadAttendance(): Promise<void> {
  if (!hasAccess.value) return
  attendanceAbort?.abort()
  const controller = new AbortController()
  attendanceAbort = controller
  attendanceLoading.value = true
  attendanceError.value = ''
  try {
    const data = await getAttendanceDashboardApi(
      { month: attendanceMonth.value },
      controller.signal,
    )
    if (controller.signal.aborted) return
    attendance.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    if (isForbiddenError(error)) {
      handleForbidden()
      return
    }
    attendanceError.value = errorMessageOf(error, '月度考勤看板加载失败，请稍后重试')
    attendance.value = null
  } finally {
    if (attendanceAbort === controller) {
      attendanceAbort = null
      attendanceLoading.value = false
    }
  }
}

const prevMonth = computed(() => shiftMonth(attendanceMonth.value, -1))
const nextMonth = computed(() => shiftMonth(attendanceMonth.value, 1))

function changeAttendanceMonth(next: string): void {
  if (!next || next === attendanceMonth.value) return
  if (!isValidMonthString(next)) {
    attendanceMonthError.value = '月份格式应为 yyyy-MM，年份范围 2000–2100'
    return
  }
  attendanceMonth.value = next
  attendanceMonthError.value = ''
  attendance.value = null
  void loadAttendance()
}

function handleAttendanceMonthInput(event: Event): void {
  const input = event.target as HTMLInputElement
  const value = input.value
  if (!isValidMonthString(value)) {
    attendanceMonthError.value = '月份格式应为 yyyy-MM，年份范围 2000–2100'
    input.value = attendanceMonth.value
    return
  }
  changeAttendanceMonth(value)
}

function resetAttendanceMonth(): void {
  changeAttendanceMonth(currentMonth)
}

/* -------------------------------------------------------------------------- */
/* 全局操作与生命周期                                                         */
/* -------------------------------------------------------------------------- */

const refreshing = computed(
  () =>
    approvalLoading.value ||
    rankingLoading.value ||
    trendLoading.value ||
    attendanceLoading.value,
)

function abortAll(): void {
  approvalAbort?.abort()
  approvalAbort = null
  approvalLoading.value = false
  rankingAbort?.abort()
  rankingAbort = null
  rankingLoading.value = false
  trendAbort?.abort()
  trendAbort = null
  trendLoading.value = false
  attendanceAbort?.abort()
  attendanceAbort = null
  attendanceLoading.value = false
}

function handleForbidden(): void {
  forbiddenByApi.value = true
  abortAll()
}

function markCustom(): void {
  activePreset.value = 'custom'
  filterError.value = ''
}

function applyFilters(): void {
  const error = validateDateRange(filters.from, filters.to)
  if (error) {
    filterError.value = error
    return
  }
  filterError.value = ''
  appliedFilters.from = filters.from.trim()
  appliedFilters.to = filters.to.trim()
  activePreset.value = detectDateRangePreset(appliedFilters.from, appliedFilters.to)
  approval.value = null
  ranking.value = null
  trend.value = []
  void loadApproval()
  void loadRanking()
  void loadTrend()
}

function selectPreset(preset: Exclude<DateRangePreset, 'custom'>): void {
  const range = resolveDateRangePreset(preset)
  filters.from = range.from
  filters.to = range.to
  activePreset.value = preset
  applyFilters()
}

function refreshAll(): void {
  if (!hasAccess.value) return
  trendCache.clear()
  void loadApproval()
  void loadRanking()
  void loadTrend()
  void loadAttendance()
}

onMounted(() => {
  if (typeof MutationObserver !== 'undefined') {
    themeObserver = new MutationObserver(() => {
      themeVersion.value += 1
    })
    themeObserver.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ['data-theme'],
    })
  }
  if (typeof window.matchMedia === 'function') {
    motionQuery = window.matchMedia('(prefers-reduced-motion: reduce)')
    reducedMotion.value = motionQuery.matches
    motionQuery.addEventListener?.('change', handleMotionChange)
  }
  if (hasAccess.value) {
    refreshAll()
  }
})

onBeforeUnmount(() => {
  themeObserver?.disconnect()
  themeObserver = null
  motionQuery?.removeEventListener?.('change', handleMotionChange)
  motionQuery = null
  abortAll()
})

/* -------------------------------------------------------------------------- */
/* 展示派生数据                                                               */
/* -------------------------------------------------------------------------- */

const kpiCards = computed<KpiCard[]>(() => {
  const summary = approval.value?.summary
  const expense = ranking.value
  const attendanceSummary = attendance.value?.summary
  const durationCounter = summary
    ? resolveApprovalDurationCounter(
        summary.avgApprovalDurationHours,
        summary.avgApprovalDurationSeconds,
      )
    : null
  const finiteNumber = (value: unknown): number => {
    const numeric = Number(value ?? 0)
    return Number.isFinite(numeric) ? numeric : 0
  }

  const fallbackHint = (
    loading: boolean,
    error: string,
    loadingText: string,
    errorText: string,
  ) => (loading ? loadingText : error ? errorText : '等待加载指标数据')

  return [
    {
      key: 'duration',
      label: '平均审批耗时',
      icon: Clock3,
      tone: 'blue',
      value: summary
        ? formatApprovalDuration(
            summary.avgApprovalDurationHours,
            summary.avgApprovalDurationSeconds,
          )
        : '—',
      target: durationCounter ? durationCounter.target : null,
      formatKey: durationCounter ? durationCounter.formatKey : 'minutes',
      format:
        durationCounter?.format ??
        ((value: number) => `${Math.round(Math.max(0, value))} 分钟`),
      hint: summary
        ? `已决 ${formatInteger(summary.decidedInstances)} 单 · 通过率 ${formatPercent(summary.approvalPassRate)}`
        : fallbackHint(
            approvalLoading.value,
            approvalError.value,
            '正在加载审批数据…',
            '审批数据暂不可用',
          ),
    },
    {
      key: 'pass-rate',
      label: '审批通过率',
      icon: ClipboardCheck,
      tone: 'green',
      value: summary ? formatPercent(summary.approvalPassRate) : '—',
      target: summary ? finiteNumber(summary.approvalPassRate) : null,
      formatKey: 'percent',
      format: formatPercent,
      hint: summary
        ? `通过 ${formatInteger(summary.approvedInstances)} · 驳回 ${formatInteger(summary.rejectedInstances)} · 进行中 ${formatInteger(summary.runningInstances)}`
        : fallbackHint(
            approvalLoading.value,
            approvalError.value,
            '正在加载审批数据…',
            '审批数据暂不可用',
          ),
    },
    {
      key: 'expense-total',
      label: '报销申请总额',
      icon: FileSpreadsheet,
      tone: 'amber',
      value: expense ? formatCurrency(expense.grandTotalAmount) : '—',
      target: expense ? finiteNumber(expense.grandTotalAmount) : null,
      formatKey: 'currency',
      format: formatCurrency,
      hint: expense
        ? `已通过 ${formatCurrency(expense.grandApprovedAmount)} · ${formatInteger(expense.totalDepartments)} 个部门`
        : fallbackHint(
            rankingLoading.value,
            rankingError.value,
            '正在加载报销数据…',
            '报销数据暂不可用',
          ),
    },
    {
      key: 'attendance-rate',
      label: '月度出勤率',
      icon: CalendarDays,
      tone: 'violet',
      value: attendanceSummary ? formatPercent(attendanceSummary.attendanceRate) : '—',
      target: attendanceSummary ? finiteNumber(attendanceSummary.attendanceRate) : null,
      formatKey: 'percent',
      format: formatPercent,
      hint: attendanceSummary && attendance.value
        ? `${monthLabel(attendance.value.month)} · 已出勤 ${formatInteger(attendanceSummary.presentDays)} / 应出勤 ${formatInteger(attendanceSummary.totalExpectedDays)} 天`
        : fallbackHint(
            attendanceLoading.value,
            attendanceError.value,
            '正在加载考勤数据…',
            '考勤数据暂不可用',
          ),
    },
  ]
})

const approvalLegend = computed(() => {
  const summary = approval.value?.summary
  if (!summary) return []
  const total = Math.max(0, Number(summary.totalInstances ?? 0))
  const items = [
    { key: 'approved', label: '审批通过', value: Number(summary.approvedInstances ?? 0), color: palette.value.green },
    { key: 'rejected', label: '审批驳回', value: Number(summary.rejectedInstances ?? 0), color: palette.value.red },
    { key: 'running', label: '进行中', value: Number(summary.runningInstances ?? 0), color: palette.value.blue },
    { key: 'withdrawn', label: '已撤回', value: Number(summary.withdrawnInstances ?? 0), color: palette.value.textQuaternary },
  ]
  return items.map((item) => ({
    ...item,
    share: total > 0 ? (item.value / total) * 100 : 0,
  }))
})

const approvalChartOption = computed(() => {
  const summary = approval.value?.summary
  if (!summary || Number(summary.totalInstances ?? 0) <= 0) return null
  return buildApprovalDonutOption(summary, palette.value, animated.value)
})

const approvalChartAria = computed(() => {
  const summary = approval.value?.summary
  if (!summary) return '审批实例状态分布环形图'
  return `审批实例状态分布环形图：通过 ${summary.approvedInstances}，驳回 ${summary.rejectedInstances}，进行中 ${summary.runningInstances}，已撤回 ${summary.withdrawnInstances}`
})

const trendHasData = computed(() =>
  trend.value.some((point) => point.totalAmount > 0 || point.approvedAmount > 0),
)
const trendTotals = computed(() =>
  trend.value.reduce(
    (acc, point) => ({
      totalAmount: acc.totalAmount + point.totalAmount,
      approvedAmount: acc.approvedAmount + point.approvedAmount,
    }),
    { totalAmount: 0, approvedAmount: 0 },
  ),
)
const trendSummaryText = computed(() => {
  if (trend.value.length === 0) return ''
  const first = trend.value[0]!
  const last = trend.value[trend.value.length - 1]!
  return first.month === last.month ? first.month : `${first.month} 至 ${last.month}`
})
const trendChartOption = computed(() =>
  trend.value.length > 0 && trendHasData.value
    ? buildExpenseTrendOption(trend.value, palette.value, animated.value)
    : null,
)
const trendChartAria = computed(
  () =>
    `报销趋势折线图，${trendSummaryText.value}，申请总额 ${formatCurrency(trendTotals.value.totalAmount)}，已通过金额 ${formatCurrency(trendTotals.value.approvedAmount)}`,
)

const rankingChartOption = computed(() => {
  const records = ranking.value?.records ?? []
  if (!ranking.value || records.length === 0) return null
  return buildExpenseRankingOption(records, palette.value, animated.value)
})
const rankingChartHeight = computed(() => {
  const count = ranking.value?.records.length ?? 0
  return Math.min(480, Math.max(220, count * 42 + 28))
})
const rankingChartAria = computed(() => {
  const data = ranking.value
  if (!data || data.records.length === 0) return '部门报销排行柱状图'
  const first = data.records[0]!
  return `部门报销排行柱状图，共 ${data.records.length} 个部门，第一名 ${first.deptName}，申请总额 ${formatCurrency(first.totalAmount)}`
})

const attendanceHighlights = computed(() => {
  const summary = attendance.value?.summary
  if (!summary) return []
  return [
    {
      label: '出勤率',
      value: formatPercent(summary.attendanceRate),
      hint: '已出勤 / 应出勤',
    },
    {
      label: '已出勤 / 应出勤',
      value: `${formatInteger(summary.presentDays)} / ${formatInteger(summary.totalExpectedDays)}`,
      hint: '天',
    },
    {
      label: '记录天数',
      value: `${formatInteger(summary.recordDays)} 天`,
      hint: `工作日 ${formatInteger(summary.requiredWorkdays)} 天`,
    },
    {
      label: '缺勤天数',
      value: `${formatInteger(summary.missingDays)} 天`,
      hint: `迟到 ${formatInteger(summary.lateOccurrences)} · 早退 ${formatInteger(summary.earlyLeaveOccurrences)}`,
    },
  ]
})

const attendanceLegend = computed(() =>
  (attendance.value?.statusDistribution ?? []).map((item) => ({
    ...item,
    label: item.label?.trim() || attendanceStatusLabel(item.status),
    color: palette.value.status[item.status] ?? palette.value.textTertiary,
  })),
)

const attendanceChartOption = computed(() => {
  const data = attendance.value
  if (!data || Number(data.summary.recordDays ?? 0) <= 0) return null
  return buildAttendanceDonutOption(data.statusDistribution, palette.value, animated.value)
})
const attendanceDailyOption = computed(() => {
  const data = attendance.value
  if (!data || Number(data.summary.recordDays ?? 0) <= 0 || data.daily.length === 0) {
    return null
  }
  return buildAttendanceDailyOption(data.daily, palette.value, animated.value)
})
const attendanceChartAria = computed(() => {
  const data = attendance.value
  if (!data) return '考勤状态分布环形图'
  const parts = data.statusDistribution.map(
    (item) => `${item.label || attendanceStatusLabel(item.status)} ${item.count}`,
  )
  return `考勤状态分布环形图：${parts.join('，')}`
})
const attendanceDailyAria = computed(() => {
  const data = attendance.value
  if (!data) return '每日考勤记录堆叠柱状图'
  return `每日考勤记录堆叠柱状图，${data.month} 共 ${data.daily.length} 天，记录 ${data.summary.recordDays} 条`
})
</script>

<template>
  <div class="dash-page" data-testid="dashboard-page">
    <header class="dash-head">
      <div class="dash-head__copy">
        <p class="eyebrow">TASK 8.4 · LIQUID GLASS DATA DASHBOARD</p>
        <h1>数据看板</h1>
        <p class="lead">审批效率、报销趋势、部门排行与月度考勤，一屏呈现实时聚合指标。</p>
      </div>
      <div class="dash-head__actions">
        <span class="scope-pill" data-testid="dashboard-scope-hint">
          数据范围按当前账号实时过滤
        </span>
        <MagneticButton
          v-if="hasAccess"
          variant="secondary"
          size="sm"
          :loading="refreshing"
          data-testid="refresh-dashboard"
          @click="refreshAll"
        >
          <RefreshCw
            class="dash-refresh-icon"
            :class="{ 'is-spinning': refreshing }"
            :size="14"
            :stroke-width="1.8"
            aria-hidden="true"
          />
          刷新数据
        </MagneticButton>
      </div>
    </header>

    <section v-if="!hasAccess" class="dash-forbidden" data-testid="dashboard-forbidden">
      <div class="dash-forbidden__icon" aria-hidden="true">
        <ShieldAlert :size="30" :stroke-width="1.6" />
      </div>
      <h2>暂无数据看板访问权限</h2>
      <p>
        数据看板仅向拥有 <code>dashboard:metrics:view</code> 权限的账号开放。
        请联系管理员在角色权限中授予该按钮权限后刷新页面重试。
      </p>
    </section>

    <template v-else>
      <form class="dash-filter" @submit.prevent="applyFilters">
        <div class="dash-filter__row">
          <div class="dash-filter__presets" role="group" aria-label="快捷日期范围">
            <button
              v-for="preset in DATE_RANGE_PRESETS"
              :key="preset.value"
              type="button"
              class="preset-chip"
              :class="{ 'is-active': activePreset === preset.value }"
              :aria-pressed="activePreset === preset.value"
              :data-testid="`date-preset-${preset.value}`"
              @click="selectPreset(preset.value)"
            >
              {{ preset.label }}
            </button>
          </div>
          <div class="dash-filter__fields">
            <label class="field" for="dashboard-from">
              <span>开始日期</span>
              <input
                id="dashboard-from"
                v-model="filters.from"
                type="date"
                min="2000-01-01"
                max="2100-12-31"
                data-testid="dashboard-from"
                @input="markCustom"
              />
            </label>
            <span class="field-sep" aria-hidden="true">至</span>
            <label class="field" for="dashboard-to">
              <span>结束日期</span>
              <input
                id="dashboard-to"
                v-model="filters.to"
                type="date"
                min="2000-01-01"
                max="2100-12-31"
                data-testid="dashboard-to"
                @input="markCustom"
              />
            </label>
            <MagneticButton
              type="submit"
              size="sm"
              :magnetic="false"
              data-testid="apply-date-filter"
            >
              应用
            </MagneticButton>
          </div>
        </div>
        <p v-if="filterError" class="filter-error" role="alert" data-testid="filter-error">
          <AlertTriangle :size="14" aria-hidden="true" />
          {{ filterError }}
        </p>
        <p class="dash-filter__hint">
          日期范围作用于审批效率与部门报销排行；报销趋势按结束日期所在月向前取 6 个月；月度考勤在面板内单独切换月份。
        </p>
      </form>

      <section class="kpi-grid" aria-label="核心指标">
        <article
          v-for="card in kpiCards"
          :key="card.key"
          class="kpi-card"
          :class="`kpi-card--${card.tone}`"
          :data-testid="`kpi-${card.key}`"
          @pointermove="handleKpiPointerMove"
          @pointerleave="handleKpiPointerLeave"
          @pointercancel="handleKpiPointerLeave"
        >
          <span class="kpi-card__spotlight" aria-hidden="true"></span>
          <div class="kpi-card__head">
            <span class="kpi-card__label">{{ card.label }}</span>
            <span class="kpi-card__icon" aria-hidden="true">
              <component :is="card.icon" :size="18" :stroke-width="1.75" />
            </span>
          </div>
          <SpringNumber
            class="kpi-card__value"
            :target="card.target"
            :format="card.format"
            :format-key="card.formatKey"
            :fallback="card.value"
            :animated="animated"
            :data-testid="`kpi-value-${card.key}`"
          />
          <span class="kpi-card__hint">{{ card.hint }}</span>
        </article>
      </section>

      <section class="dash-grid">
        <GlassSurface
          variant="regular"
          radius="card"
          padding="md"
          glow
          class="dash-panel dash-panel--approval"
          data-testid="approval-panel"
        >
          <header class="panel-head">
            <div>
              <p class="panel-eyebrow">APPROVAL</p>
              <h2>审批效率</h2>
              <p>已决实例通过率与平均耗时，按流程拆分。</p>
            </div>
            <span v-if="approval" class="panel-pill">
              {{ formatInteger(approval.summary.totalInstances) }} 个实例
            </span>
          </header>

          <div
            v-if="approvalError"
            class="panel-state panel-state--error"
            role="alert"
            data-testid="approval-error"
          >
            <AlertTriangle :size="18" aria-hidden="true" />
            <div>
              <strong>审批效率加载失败</strong>
              <p>{{ approvalError }}</p>
            </div>
            <MagneticButton variant="secondary" size="sm" @click="loadApproval">
              重试
            </MagneticButton>
          </div>

          <div
            v-else-if="approvalLoading && !approval"
            class="panel-skeleton"
            aria-busy="true"
            data-testid="approval-loading"
          >
            <div class="skeleton skeleton--donut"></div>
            <div class="skeleton-lines">
              <span class="skeleton"></span>
              <span class="skeleton"></span>
              <span class="skeleton"></span>
              <span class="skeleton"></span>
            </div>
          </div>

          <div
            v-else-if="approval && approval.summary.totalInstances === 0"
            class="panel-empty"
            data-testid="approval-empty"
          >
            <Workflow :size="30" :stroke-width="1.5" aria-hidden="true" />
            <div>
              <strong>所选日期范围内暂无流程实例</strong>
              <p>调整日期范围或发起审批后，这里会展示通过率与平均审批耗时。</p>
            </div>
          </div>

          <div v-else-if="approval" class="approval-layout">
            <div class="approval-donut">
              <div class="chart-well chart-well--donut">
                <EChartCanvas
                  v-if="approvalChartOption"
                  :option="approvalChartOption"
                  :chart-label="approvalChartAria"
                />
              </div>
              <ul class="legend-list" data-testid="approval-legend">
                <li
                  v-for="item in approvalLegend"
                  :key="item.key"
                  :data-testid="`approval-legend-${item.key}`"
                >
                  <span
                    class="legend-dot"
                    :style="{ background: item.color }"
                    aria-hidden="true"
                  ></span>
                  <span class="legend-name">{{ item.label }}</span>
                  <strong>{{ formatInteger(item.value) }}</strong>
                  <small>{{ formatPercent(item.share) }}</small>
                </li>
              </ul>
            </div>

            <div class="process-block">
              <div class="sub-head">
                <h3>按流程拆分</h3>
                <span>耗时仅统计已决实例</span>
              </div>
              <div v-if="approval.byProcess.length === 0" class="mini-empty">
                暂无流程拆分数据
              </div>
              <div v-else class="table-scroll table-scroll--process" data-lenis-prevent>
                <table class="dash-table" data-testid="approval-process-table">
                  <thead>
                    <tr>
                      <th>流程</th>
                      <th class="num">实例</th>
                      <th class="num">通过率</th>
                      <th class="num">平均耗时</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr
                      v-for="item in approval.byProcess"
                      :key="item.processDefinitionKey"
                      :data-testid="`approval-process-${item.processDefinitionKey}`"
                    >
                      <td>
                        <span class="process-name">{{ processLabel(item.processDefinitionKey) }}</span>
                        <small class="process-key">{{ item.processDefinitionKey }}</small>
                      </td>
                      <td class="num">{{ formatInteger(item.totalInstances) }}</td>
                      <td class="num">
                        <span
                          class="rate-badge"
                          :class="`rate-badge--${processRateTone(item.decidedInstances, item.approvalPassRate)}`"
                        >
                          {{ formatPercent(item.approvalPassRate) }}
                        </span>
                      </td>
                      <td class="num">
                        {{ formatApprovalDuration(item.avgApprovalDurationHours, item.avgApprovalDurationSeconds) }}
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </GlassSurface>

        <GlassSurface
          variant="regular"
          radius="card"
          padding="md"
          glow
          class="dash-panel dash-panel--trend"
          data-testid="trend-panel"
        >
          <header class="panel-head">
            <div>
              <p class="panel-eyebrow">EXPENSE TREND</p>
              <h2>报销趋势</h2>
              <p>按申请创建月份汇总，近 6 个月（截至 {{ monthLabel(trendEndMonth) }}）。</p>
            </div>
            <span v-if="trendSummaryText" class="panel-pill" data-testid="trend-range-label">
              {{ trendSummaryText }}
            </span>
          </header>

          <div
            v-if="trendError"
            class="panel-state panel-state--error"
            role="alert"
            data-testid="trend-error"
          >
            <AlertTriangle :size="18" aria-hidden="true" />
            <div>
              <strong>报销趋势加载失败</strong>
              <p>{{ trendError }}</p>
            </div>
            <MagneticButton variant="secondary" size="sm" @click="loadTrend">
              重试
            </MagneticButton>
          </div>

          <div
            v-else-if="trendLoading && trend.length === 0"
            class="panel-skeleton panel-skeleton--stack"
            aria-busy="true"
            data-testid="trend-loading"
          >
            <span class="skeleton skeleton--chart"></span>
            <div class="skeleton-lines">
              <span class="skeleton"></span>
              <span class="skeleton"></span>
            </div>
          </div>

          <div
            v-else-if="!trendHasData"
            class="panel-empty"
            data-testid="trend-empty"
          >
            <FileSpreadsheet :size="30" :stroke-width="1.5" aria-hidden="true" />
            <div>
              <strong>近 6 个月暂无报销申请</strong>
              <p>报销数据产生后，将按月展示申请总额与已通过金额趋势。</p>
            </div>
          </div>

          <template v-else>
            <div class="trend-legend">
              <span>
                <i class="legend-dot" :style="{ background: palette.blue }" aria-hidden="true"></i>
                申请总额 <strong>{{ formatCurrency(trendTotals.totalAmount) }}</strong>
              </span>
              <span>
                <i class="legend-dot" :style="{ background: palette.green }" aria-hidden="true"></i>
                已通过 <strong>{{ formatCurrency(trendTotals.approvedAmount) }}</strong>
              </span>
            </div>
            <div class="chart-well chart-well--trend">
              <EChartCanvas
                v-if="trendChartOption"
                :option="trendChartOption"
                :chart-label="trendChartAria"
              />
            </div>
          </template>
        </GlassSurface>
      </section>

      <GlassSurface
        variant="regular"
        radius="card"
        padding="md"
        glow
        class="dash-panel dash-panel--ranking"
        data-testid="ranking-panel"
      >
        <header class="panel-head panel-head--spread">
          <div>
            <p class="panel-eyebrow">DEPARTMENT RANKING</p>
            <h2>部门报销排行</h2>
            <p>按申请总额降序，展示前 {{ DASHBOARD_RANKING_LIMIT }} 个部门；金额统计未截断。</p>
          </div>
          <div v-if="ranking" class="ranking-totals" data-testid="ranking-totals">
            <span>申请总额 <strong>{{ formatCurrency(ranking.grandTotalAmount) }}</strong></span>
            <span>已通过 <strong>{{ formatCurrency(ranking.grandApprovedAmount) }}</strong></span>
            <span>共 {{ formatInteger(ranking.totalDepartments) }} 个部门</span>
          </div>
        </header>

        <div
          v-if="rankingError"
          class="panel-state panel-state--error"
          role="alert"
          data-testid="ranking-error"
        >
          <AlertTriangle :size="18" aria-hidden="true" />
          <div>
            <strong>部门报销排行加载失败</strong>
            <p>{{ rankingError }}</p>
          </div>
          <MagneticButton variant="secondary" size="sm" @click="loadRanking">
            重试
          </MagneticButton>
        </div>

        <div
          v-else-if="rankingLoading && !ranking"
          class="panel-skeleton panel-skeleton--stack"
          aria-busy="true"
          data-testid="ranking-loading"
        >
          <span class="skeleton skeleton--chart"></span>
          <div class="skeleton-lines">
            <span class="skeleton"></span>
            <span class="skeleton"></span>
          </div>
        </div>

        <div
          v-else-if="ranking && ranking.records.length === 0"
          class="panel-empty"
          data-testid="ranking-empty"
        >
          <FileSpreadsheet :size="30" :stroke-width="1.5" aria-hidden="true" />
          <div>
            <strong>所选范围内暂无报销申请</strong>
            <p>调整日期范围或提交报销申请后，这里会展示部门金额排行。</p>
          </div>
        </div>

        <div v-else-if="ranking" class="ranking-layout">
          <div class="ranking-chart">
            <div class="sub-head">
              <h3>部门金额对比</h3>
              <span>申请总额 / 已通过金额</span>
            </div>
            <div
              class="chart-well ranking-well"
              :style="{ height: `${rankingChartHeight}px` }"
            >
              <EChartCanvas
                v-if="rankingChartOption"
                :option="rankingChartOption"
                :chart-label="rankingChartAria"
              />
            </div>
          </div>

          <div class="ranking-detail">
            <div class="sub-head">
              <h3>排行明细</h3>
              <span>单位：元</span>
            </div>
            <div class="table-scroll table-scroll--ranking" data-lenis-prevent>
              <table class="dash-table dash-table--ranking" data-testid="ranking-table">
                <thead>
                  <tr>
                    <th>排名</th>
                    <th>部门</th>
                    <th class="num">申请 / 通过</th>
                    <th class="num">申请总额</th>
                    <th class="num">已通过</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="item in ranking.records"
                    :key="item.deptId"
                    :data-testid="`ranking-row-${item.rank}`"
                  >
                    <td>
                      <span
                        class="rank-badge"
                        :class="{ 'rank-badge--top': item.rank <= 3 }"
                      >
                        {{ item.rank }}
                      </span>
                    </td>
                    <td>
                      <span class="ranking-dept" :title="item.deptName">{{ item.deptName }}</span>
                    </td>
                    <td
                      class="num"
                      :title="`进行中 ${item.runningCount} · 驳回 ${item.rejectedCount} · 撤回 ${item.withdrawnCount}`"
                    >
                      {{ formatInteger(item.applyCount) }} / {{ formatInteger(item.approvedCount) }}
                    </td>
                    <td class="num amount-strong">{{ formatCurrency(item.totalAmount) }}</td>
                    <td class="num amount-approved">{{ formatCurrency(item.approvedAmount) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </div>
      </GlassSurface>

      <GlassSurface
        variant="regular"
        radius="card"
        padding="md"
        glow
        class="dash-panel dash-panel--attendance"
        data-testid="attendance-panel"
      >
        <header class="panel-head panel-head--spread">
          <div>
            <p class="panel-eyebrow">ATTENDANCE</p>
            <h2>月度考勤看板</h2>
            <p>月度汇总、8 类状态分布与每日记录趋势。</p>
          </div>
          <div class="month-switcher">
            <MagneticButton
              variant="ghost"
              size="sm"
              :magnetic="false"
              :icon-only="true"
              aria-label="上个月"
              data-testid="attendance-prev-month"
              :disabled="!prevMonth"
              @click="changeAttendanceMonth(prevMonth)"
            >
              <ChevronLeft :size="16" :stroke-width="1.9" aria-hidden="true" />
            </MagneticButton>
            <label class="sr-only" for="dashboard-attendance-month">考勤月份</label>
            <input
              id="dashboard-attendance-month"
              class="month-input"
              type="month"
              min="2000-01"
              max="2100-12"
              :value="attendanceMonth"
              data-testid="attendance-month"
              @change="handleAttendanceMonthInput"
            />
            <MagneticButton
              variant="ghost"
              size="sm"
              :magnetic="false"
              :icon-only="true"
              aria-label="下个月"
              data-testid="attendance-next-month"
              :disabled="!nextMonth"
              @click="changeAttendanceMonth(nextMonth)"
            >
              <ChevronRight :size="16" :stroke-width="1.9" aria-hidden="true" />
            </MagneticButton>
            <MagneticButton
              variant="ghost"
              size="sm"
              :magnetic="false"
              :disabled="attendanceMonth === currentMonth"
              data-testid="attendance-current-month"
              @click="resetAttendanceMonth"
            >
              本月
            </MagneticButton>
          </div>
        </header>

        <p
          v-if="attendanceMonthError"
          class="filter-error"
          role="alert"
          data-testid="attendance-month-error"
        >
          <AlertTriangle :size="14" aria-hidden="true" />
          {{ attendanceMonthError }}
        </p>

        <div
          v-if="attendanceError"
          class="panel-state panel-state--error"
          role="alert"
          data-testid="attendance-error"
        >
          <AlertTriangle :size="18" aria-hidden="true" />
          <div>
            <strong>月度考勤看板加载失败</strong>
            <p>{{ attendanceError }}</p>
          </div>
          <MagneticButton variant="secondary" size="sm" @click="loadAttendance">
            重试
          </MagneticButton>
        </div>

        <div
          v-else-if="attendanceLoading && !attendance"
          class="panel-skeleton panel-skeleton--stack"
          aria-busy="true"
          data-testid="attendance-loading"
        >
          <span class="skeleton skeleton--chart"></span>
          <div class="skeleton-lines">
            <span class="skeleton"></span>
            <span class="skeleton"></span>
          </div>
        </div>

        <template v-else-if="attendance">
          <div class="attendance-highlights" data-testid="attendance-highlights">
            <div
              v-for="item in attendanceHighlights"
              :key="item.label"
              class="attendance-highlight"
            >
              <span>{{ item.label }}</span>
              <strong>{{ item.value }}</strong>
              <small>{{ item.hint }}</small>
            </div>
          </div>

          <div
            v-if="attendance.summary.recordDays === 0"
            class="panel-empty"
            data-testid="attendance-empty"
          >
            <CalendarDays :size="30" :stroke-width="1.5" aria-hidden="true" />
            <div>
              <strong>{{ monthLabel(attendance.month) }}暂无考勤记录</strong>
              <p>完成打卡或管理员补录后，这里会展示状态分布与每日记录趋势。</p>
            </div>
          </div>

          <div v-else class="attendance-layout">
            <div class="attendance-distribution">
              <div class="sub-head">
                <h3>状态分布</h3>
                <span>{{ monthLabel(attendance.month) }}</span>
              </div>
              <div class="chart-well chart-well--attendance-donut">
                <EChartCanvas
                  v-if="attendanceChartOption"
                  :option="attendanceChartOption"
                  :chart-label="attendanceChartAria"
                />
              </div>
              <ul class="attendance-legend" data-testid="attendance-legend">
                <li
                  v-for="item in attendanceLegend"
                  :key="item.status"
                  :data-testid="`attendance-legend-${item.status}`"
                >
                  <span
                    class="legend-dot"
                    :style="{ background: item.color }"
                    aria-hidden="true"
                  ></span>
                  <span>{{ item.label }}</span>
                  <strong>{{ formatInteger(item.count) }}</strong>
                </li>
              </ul>
            </div>

            <div class="attendance-daily">
              <div class="sub-head">
                <h3>每日记录</h3>
                <span>单位：条 · 悬浮查看 8 状态明细</span>
              </div>
              <div class="chart-well chart-well--daily">
                <EChartCanvas
                  v-if="attendanceDailyOption"
                  :option="attendanceDailyOption"
                  :chart-label="attendanceDailyAria"
                />
              </div>
            </div>
          </div>
        </template>
      </GlassSurface>
    </template>
  </div>
</template>

<style scoped>
.dash-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.dash-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: var(--space-4);
  flex-wrap: wrap;
}

.dash-head__copy {
  min-width: 0;
  flex: 1 1 420px;
}

.eyebrow {
  margin: 0 0 8px;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  color: var(--accent-blue-ink);
}

.dash-head h1 {
  margin: 0 0 8px;
  font-family: var(--font-display);
  font-size: clamp(28px, 3.6vw, 38px);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: 1.08;
  color: var(--text-primary);
}

.lead {
  margin: 0;
  max-width: 660px;
  color: var(--text-tertiary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.dash-head__actions {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  flex-wrap: wrap;
}

.dash-refresh-icon {
  flex: none;
  transform-origin: center;
}

.dash-refresh-icon.is-spinning {
  animation: dash-refresh-spin 0.9s linear infinite;
}

.scope-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 12px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.dash-forbidden {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: var(--space-3);
  padding: var(--space-12) var(--space-6);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.dash-forbidden__icon {
  width: 64px;
  height: 64px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.dash-forbidden h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  color: var(--text-primary);
}

.dash-forbidden p {
  margin: 0;
  max-width: 540px;
  color: var(--text-tertiary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.dash-forbidden code {
  padding: 2px 6px;
  border-radius: 6px;
  background: var(--bg-subtle);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-sm);
}

.dash-filter {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-4) var(--space-5);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.dash-filter__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  flex-wrap: wrap;
}

.dash-filter__presets {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.preset-chip {
  height: 32px;
  padding: 0 12px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-spring);
}

.preset-chip:hover {
  color: var(--text-primary);
  border-color: var(--border-default);
  background: var(--surface-control-hover);
}

.preset-chip:active {
  transform: scale(var(--press-scale));
}

.preset-chip.is-active {
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
  color: var(--accent-blue-ink);
  box-shadow: var(--glass-inner-highlight);
}

.dash-filter__fields {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex-wrap: wrap;
}

.field {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.field input {
  height: 36px;
  padding: 0 10px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-primary);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  transition:
    border-color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard);
}

.field input:hover {
  border-color: var(--border-strong);
}

.field input:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 1px;
}

.field-sep {
  color: var(--text-quaternary);
  font-size: var(--font-size-sm);
}

.filter-error {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
}

.dash-filter__hint {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-4);
}

.kpi-card {
  --kpi-accent: var(--accent-blue);
  --kpi-accent-alt: var(--accent-teal);
  position: relative;
  isolation: isolate;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: var(--space-5);
  border-radius: var(--radius-lg);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
  transition:
    transform var(--duration-base) var(--ease-spring-soft),
    border-color var(--duration-base) var(--ease-standard),
    box-shadow var(--duration-base) var(--ease-standard);
}

.kpi-card::before {
  content: '';
  position: absolute;
  inset: 0 0 auto;
  z-index: 1;
  height: 2px;
  background: linear-gradient(
    90deg,
    var(--kpi-accent),
    var(--kpi-accent-alt),
    var(--kpi-accent)
  );
  background-size: 220% 100%;
  opacity: 0.9;
  animation: dash-accent-shift 22s var(--ease-standard) infinite alternate;
}

.kpi-card::after {
  content: '';
  position: absolute;
  top: -44px;
  right: -34px;
  z-index: 0;
  width: 148px;
  height: 148px;
  border-radius: var(--radius-circle);
  background: radial-gradient(
    circle,
    color-mix(in srgb, var(--kpi-accent-alt) 24%, transparent) 0%,
    transparent 68%
  );
  opacity: 0.5;
  pointer-events: none;
  animation: dash-module-breathe 24s var(--ease-standard) infinite alternate;
}

.kpi-card:nth-child(2)::after {
  animation-delay: -6s;
}

.kpi-card:nth-child(3)::after {
  animation-delay: -12s;
}

.kpi-card:nth-child(4)::after {
  animation-delay: -18s;
}

.kpi-card__spotlight {
  position: absolute;
  inset: 0;
  z-index: 0;
  border-radius: inherit;
  pointer-events: none;
  opacity: 0;
  background: radial-gradient(
    260px circle at var(--kpi-pointer-x, 50%) var(--kpi-pointer-y, 30%),
    color-mix(in srgb, var(--kpi-accent) 22%, transparent),
    transparent 64%
  );
  transition: opacity var(--duration-base) var(--ease-standard);
}

.kpi-card:hover .kpi-card__spotlight {
  opacity: 0.9;
}

.kpi-card > :deep(.kpi-card__head),
.kpi-card > :deep(.spring-number),
.kpi-card > :deep(.kpi-card__hint) {
  position: relative;
  z-index: 1;
}

.kpi-card:hover {
  transform: translateY(var(--hover-lift));
  border-color: var(--border-default);
  box-shadow: var(--shadow-md);
}

.kpi-card--green {
  --kpi-accent: var(--accent-green);
  --kpi-accent-alt: var(--accent-teal);
}

.kpi-card--amber {
  --kpi-accent: var(--accent-amber);
  --kpi-accent-alt: var(--accent-red);
}

.kpi-card--violet {
  --kpi-accent: var(--accent-purple);
  --kpi-accent-alt: var(--accent-blue);
}

.kpi-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.kpi-card__label {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.kpi-card__icon {
  width: 34px;
  height: 34px;
  display: grid;
  place-items: center;
  flex: none;
  border-radius: var(--radius-sm);
  background: color-mix(in srgb, var(--kpi-accent) 14%, transparent);
  color: var(--kpi-accent);
  transition:
    transform var(--duration-base) var(--ease-spring),
    background-color var(--duration-base) var(--ease-standard);
}

.kpi-card:hover .kpi-card__icon {
  transform: translateY(-1px) scale(1.06);
  background: color-mix(in srgb, var(--kpi-accent) 20%, transparent);
}

.kpi-card__value {
  font-family: var(--font-display);
  font-size: clamp(24px, 2.7vw, 32px);
  font-weight: var(--font-weight-bold);
  line-height: 1.1;
  letter-spacing: var(--letter-spacing-tighter);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.kpi-card__hint {
  font-size: var(--font-size-sm);
  line-height: 1.5;
  color: var(--text-tertiary);
}

.dash-grid {
  display: grid;
  grid-template-columns: minmax(0, 7fr) minmax(0, 5fr);
  gap: var(--space-4);
  align-items: stretch;
}

.dash-panel {
  --panel-accent: var(--accent-blue);
  --panel-accent-alt: var(--accent-teal);
  --panel-tint-delay: 0s;
  position: relative;
  min-width: 0;
}

.dash-panel--trend {
  --panel-accent: var(--accent-green);
  --panel-accent-alt: var(--accent-teal);
  --panel-tint-delay: -6s;
}

.dash-panel--ranking {
  --panel-accent: var(--accent-amber);
  --panel-accent-alt: var(--accent-purple);
  --panel-tint-delay: -12s;
}

.dash-panel--attendance {
  --panel-accent: var(--accent-purple);
  --panel-accent-alt: var(--accent-blue);
  --panel-tint-delay: -18s;
}

.dash-panel::before,
.dash-panel::after {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 0;
  border-radius: inherit;
  pointer-events: none;
}

.dash-panel::before {
  background: radial-gradient(
    120% 95% at 8% 0%,
    color-mix(in srgb, var(--panel-accent) 16%, transparent),
    transparent 58%
  );
  opacity: 0.5;
  animation: dash-panel-glow-a 26s var(--ease-standard) var(--panel-tint-delay) infinite alternate;
}

.dash-panel::after {
  background: radial-gradient(
    115% 95% at 94% 8%,
    color-mix(in srgb, var(--panel-accent-alt) 14%, transparent),
    transparent 60%
  );
  opacity: 0.45;
  animation: dash-panel-glow-b 26s var(--ease-standard) var(--panel-tint-delay) infinite alternate;
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
  margin-bottom: var(--space-4);
}

.panel-head--spread {
  align-items: center;
}

.panel-eyebrow {
  margin: 0 0 6px;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  color: var(--accent-blue-ink);
}

.panel-head h2 {
  margin: 0 0 6px;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.panel-head p:last-child {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: 1.55;
  color: var(--text-tertiary);
}

.panel-pill {
  flex: none;
  padding: 5px 10px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.chart-well {
  padding: var(--space-2);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  overflow: hidden;
}

.chart-well--donut {
  height: 220px;
}

.chart-well--trend {
  height: 250px;
}

.chart-well--attendance-donut {
  height: 224px;
}

.chart-well--daily {
  height: 260px;
}

.approval-layout {
  display: grid;
  grid-template-columns: minmax(190px, 0.9fr) minmax(0, 1.35fr);
  gap: var(--space-4);
  align-items: start;
}

.approval-donut,
.process-block,
.ranking-chart,
.ranking-detail,
.attendance-distribution,
.attendance-daily {
  min-width: 0;
}

.legend-dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  flex: none;
}

.legend-list {
  list-style: none;
  margin: var(--space-3) 0 0;
  padding: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 6px;
}

.legend-list li {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.legend-list strong {
  margin-left: auto;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.legend-list small {
  min-width: 42px;
  text-align: right;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.legend-name {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-2);
  margin-bottom: var(--space-2);
}

.sub-head h3 {
  margin: 0;
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.sub-head span {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.table-scroll {
  overflow: auto;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.table-scroll--process {
  max-height: 268px;
}

.table-scroll--ranking {
  max-height: 480px;
}

.dash-table {
  width: 100%;
  border-collapse: collapse;
  font-size: var(--font-size-sm);
}

.dash-table th {
  position: sticky;
  top: 0;
  z-index: 1;
  padding: 9px 10px;
  text-align: left;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  color: var(--text-tertiary);
  background: var(--bg-muted);
  border-bottom: 1px solid var(--border-subtle);
  white-space: nowrap;
}

.dash-table td {
  padding: 9px 10px;
  border-bottom: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  vertical-align: middle;
}

.dash-table tbody tr:last-child td {
  border-bottom: 0;
}

.dash-table tbody tr:hover td {
  background: var(--surface-hover);
}

.dash-table .num {
  text-align: right;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.process-name {
  display: block;
  color: var(--text-primary);
  font-weight: var(--font-weight-medium);
}

.process-key {
  display: block;
  max-width: 140px;
  margin-top: 1px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-quaternary);
  font-family: var(--font-mono);
  font-size: 10px;
}

.rate-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 62px;
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.rate-badge--good {
  background: var(--success-soft);
  color: var(--success-ink);
}

.rate-badge--mid {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.rate-badge--low {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.rate-badge--neutral {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.trend-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  margin-bottom: var(--space-2);
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.trend-legend span {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.trend-legend strong {
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.ranking-totals {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.ranking-totals span {
  padding: 5px 10px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.ranking-totals strong {
  margin-left: 3px;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.ranking-layout {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
  gap: var(--space-4);
  align-items: start;
}

.ranking-well {
  min-height: 240px;
}

.ranking-detail .table-scroll {
  max-height: 480px;
}

.rank-badge {
  width: 24px;
  height: 24px;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  font-variant-numeric: tabular-nums;
}

.rank-badge--top {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.ranking-dept {
  display: block;
  max-width: 160px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-primary);
  font-weight: var(--font-weight-medium);
}

.amount-strong {
  color: var(--text-primary);
  font-weight: var(--font-weight-semibold);
}

.amount-approved {
  color: var(--success-ink);
}

.month-switcher {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.month-input {
  height: 32px;
  padding: 0 8px;
  border: 0;
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.month-input:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 1px;
}

.attendance-highlights {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.attendance-highlight {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  padding: 14px 16px;
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
}

.attendance-highlight span {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.attendance-highlight strong {
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.attendance-highlight small {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.attendance-layout {
  display: grid;
  grid-template-columns: minmax(0, 5fr) minmax(0, 7fr);
  gap: var(--space-4);
  align-items: start;
}

.attendance-legend {
  list-style: none;
  margin: var(--space-3) 0 0;
  padding: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 7px 14px;
}

.attendance-legend li {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.attendance-legend strong {
  margin-left: auto;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.panel-state {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  flex-wrap: wrap;
  padding: var(--space-4);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
}

.panel-state--error {
  border-color: color-mix(in srgb, var(--danger) 32%, var(--border-subtle));
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.panel-state > div {
  flex: 1 1 200px;
  min-width: 0;
}

.panel-state strong {
  display: block;
  font-size: 13px;
  color: var(--text-primary);
}

.panel-state p {
  margin: 2px 0 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.panel-empty {
  display: flex;
  align-items: center;
  gap: var(--space-4);
  padding: var(--space-8) var(--space-5);
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-default);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
}

.panel-empty strong {
  display: block;
  margin-bottom: 4px;
  font-size: 14px;
  color: var(--text-primary);
}

.panel-empty p {
  margin: 0;
  max-width: 560px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.panel-skeleton {
  display: grid;
  grid-template-columns: 190px minmax(0, 1fr);
  gap: var(--space-4);
  align-items: center;
}

.panel-skeleton--stack {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  align-items: stretch;
}

.skeleton {
  display: block;
  border-radius: var(--radius-sm);
  background: linear-gradient(90deg, var(--bg-subtle), var(--bg-muted), var(--bg-subtle));
  background-size: 200% 100%;
  animation: dash-shimmer 1.6s linear infinite;
}

.skeleton--donut {
  width: 176px;
  height: 176px;
  margin: 12px auto;
  border-radius: var(--radius-circle);
}

.skeleton--chart {
  width: 100%;
  height: 210px;
}

.skeleton-lines {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.skeleton-lines .skeleton {
  height: 16px;
}

.skeleton-lines .skeleton:nth-child(2) {
  width: 82%;
}

.skeleton-lines .skeleton:nth-child(3) {
  width: 64%;
}

.skeleton-lines .skeleton:nth-child(4) {
  width: 74%;
}

.mini-empty {
  padding: var(--space-5);
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-default);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

@keyframes dash-shimmer {
  from {
    background-position: 200% 0;
  }
  to {
    background-position: -200% 0;
  }
}

@keyframes dash-accent-shift {
  from {
    background-position: 0% 50%;
  }
  to {
    background-position: 100% 50%;
  }
}

@keyframes dash-module-breathe {
  from {
    opacity: 0.42;
    transform: translate3d(0, 0, 0) scale(0.96);
  }
  to {
    opacity: 0.78;
    transform: translate3d(-8px, 10px, 0) scale(1.06);
  }
}

@keyframes dash-panel-glow-a {
  from {
    opacity: 0.42;
  }
  to {
    opacity: 0.92;
  }
}

@keyframes dash-panel-glow-b {
  from {
    opacity: 0.82;
  }
  to {
    opacity: 0.28;
  }
}

@keyframes dash-refresh-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (max-width: 1120px) {
  .kpi-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .dash-grid,
  .ranking-layout,
  .attendance-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .ranking-detail .table-scroll {
    max-height: 340px;
  }
}

@media (max-width: 760px) {
  .dash-filter {
    padding: var(--space-4);
  }

  .dash-head__actions {
    width: 100%;
    justify-content: space-between;
  }

  .approval-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .attendance-highlights {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .panel-head--spread {
    align-items: flex-start;
  }
}

@media (max-width: 560px) {
  .kpi-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .dash-filter__fields {
    width: 100%;
  }

  .field {
    flex: 1 1 140px;
    flex-direction: column;
    align-items: flex-start;
    gap: 4px;
  }

  .field input {
    width: 100%;
    min-width: 0;
  }

  .field-sep {
    display: none;
  }

  .dash-filter__fields :deep(.magnetic-button) {
    width: 100%;
  }

  .legend-list {
    grid-template-columns: minmax(0, 1fr);
  }

  .panel-skeleton {
    grid-template-columns: minmax(0, 1fr);
  }

  .panel-empty {
    align-items: flex-start;
    padding: var(--space-5);
  }

  .attendance-highlights {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (prefers-reduced-motion: reduce) {
  .skeleton,
  .kpi-card::before,
  .kpi-card::after,
  .dash-panel::before,
  .dash-panel::after,
  .dash-refresh-icon.is-spinning {
    animation: none;
  }

  .kpi-card {
    transition: none;
  }

  .kpi-card:hover {
    transform: none;
  }

  .kpi-card__spotlight {
    transition: none;
  }

  .kpi-card__icon {
    transition: none;
  }

  .kpi-card:hover .kpi-card__icon {
    transform: none;
  }

  .preset-chip,
  .field input {
    transition: none;
  }

  .preset-chip:active {
    transform: none;
  }
}
</style>