// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api/http'
import type {
  ApprovalMetricsView,
  AttendanceDashboardView,
  ExpenseRankingView,
} from '@/api/dashboard'
import { useAuthStore } from '@/stores/auth'
import DashboardView from '@/views/DashboardView.vue'
import {
  currentMonthString,
  formatCurrency,
  monthBounds,
  recentMonths,
  resolveDateRangePreset,
  shiftMonth,
} from '@/components/dashboard/dashboard-presenter'

const mocks = vi.hoisted(() => ({
  getApprovalMetricsApi: vi.fn(),
  getExpenseRankingApi: vi.fn(),
  getAttendanceDashboardApi: vi.fn(),
}))

vi.mock('@/api/dashboard', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/dashboard')>()
  return {
    ...actual,
    getApprovalMetricsApi: mocks.getApprovalMetricsApi,
    getExpenseRankingApi: mocks.getExpenseRankingApi,
    getAttendanceDashboardApi: mocks.getAttendanceDashboardApi,
  }
})

vi.mock('@/components/dashboard/EChartCanvas.vue', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    default: defineComponent({
      name: 'EChartCanvasStub',
      props: {
        option: { type: Object, default: null },
        chartLabel: { type: String, default: '' },
      },
      setup(props) {
        return () =>
          h('div', {
            class: 'echart-stub',
            role: 'img',
            'aria-label': props.chartLabel,
          })
      },
    }),
  }
})

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')

  const GlassSurface = defineComponent({
    name: 'GlassSurface',
    inheritAttrs: false,
    props: {
      variant: { type: String, default: 'regular' },
      radius: { type: String, default: 'card' },
      padding: { type: String, default: 'md' },
      glow: Boolean,
    },
    setup(props, { attrs, slots }) {
      return () =>
        h(
          'div',
          { ...attrs, class: ['glass-surface', attrs.class] },
          [
            props.glow ? h('span', { class: 'glass-surface__glow' }) : null,
            slots.default?.(),
          ],
        )
    },
  })

  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      variant: { type: String, default: 'primary' },
      size: { type: String, default: 'md' },
      type: { type: String, default: 'button' },
      loading: Boolean,
      disabled: Boolean,
      magnetic: { type: Boolean, default: true },
      iconOnly: Boolean,
    },
    setup(props, { attrs, slots }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: props.type,
            disabled: props.disabled || props.loading,
          },
          slots.default?.(),
        )
    },
  })

  return {
    ...actual,
    GlassSurface,
    MagneticButton,
  }
})

const APPROVAL_VIEW: ApprovalMetricsView = {
  from: null,
  to: null,
  deptId: null,
  summary: {
    totalInstances: 12,
    runningInstances: 2,
    approvedInstances: 8,
    rejectedInstances: 1,
    withdrawnInstances: 1,
    decidedInstances: 9,
    approvalPassRate: 88.89,
    avgApprovalDurationSeconds: 5400,
    avgApprovalDurationHours: 1.5,
  },
  byProcess: [
    {
      processDefinitionKey: 'expenseFlow',
      totalInstances: 7,
      runningInstances: 1,
      approvedInstances: 5,
      rejectedInstances: 1,
      withdrawnInstances: 0,
      decidedInstances: 6,
      approvalPassRate: 83.33,
      avgApprovalDurationSeconds: 7200,
      avgApprovalDurationHours: 2,
    },
    {
      processDefinitionKey: 'leaveFlow',
      totalInstances: 5,
      runningInstances: 1,
      approvedInstances: 3,
      rejectedInstances: 0,
      withdrawnInstances: 1,
      decidedInstances: 3,
      approvalPassRate: 100,
      avgApprovalDurationSeconds: 1800,
      avgApprovalDurationHours: 0.5,
    },
  ],
}

const ZERO_APPROVAL_VIEW: ApprovalMetricsView = {
  from: null,
  to: null,
  deptId: null,
  summary: {
    totalInstances: 0,
    runningInstances: 0,
    approvedInstances: 0,
    rejectedInstances: 0,
    withdrawnInstances: 0,
    decidedInstances: 0,
    approvalPassRate: 0,
    avgApprovalDurationSeconds: 0,
    avgApprovalDurationHours: 0,
  },
  byProcess: [],
}

const RANKING_VIEW: ExpenseRankingView = {
  from: null,
  to: null,
  deptId: null,
  limit: 10,
  totalDepartments: 3,
  grandTotalAmount: 128000.5,
  grandApprovedAmount: 98000.25,
  records: [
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
    {
      rank: 3,
      deptId: 30,
      deptName: '行政部',
      applyCount: 2,
      approvedCount: 2,
      runningCount: 0,
      rejectedCount: 0,
      withdrawnCount: 0,
      totalAmount: 18000,
      approvedAmount: 10000,
    },
  ],
}

const ZERO_RANKING_VIEW: ExpenseRankingView = {
  from: null,
  to: null,
  deptId: null,
  limit: 10,
  totalDepartments: 0,
  grandTotalAmount: 0,
  grandApprovedAmount: 0,
  records: [],
}

const STATUS_COUNTS = [
  { status: 'NORMAL' as const, label: '正常', count: 20 },
  { status: 'LATE' as const, label: '迟到', count: 2 },
  { status: 'EARLY_LEAVE' as const, label: '早退', count: 1 },
  { status: 'ABSENT' as const, label: '缺勤', count: 1 },
  { status: 'LEAVE' as const, label: '请假', count: 2 },
  { status: 'BUSINESS_TRIP' as const, label: '出差', count: 2 },
  { status: 'FIELD' as const, label: '外勤', count: 1 },
  { status: 'REST' as const, label: '休息', count: 1 },
]

function attendanceFixture(month: string, empty = false): AttendanceDashboardView {
  const bounds = monthBounds(month)
  if (empty) {
    return {
      month,
      from: bounds.from,
      to: bounds.to,
      deptId: null,
      summary: {
        requiredWorkdays: 22,
        employeeCount: 2,
        totalExpectedDays: 44,
        recordDays: 0,
        normalDays: 0,
        lateDays: 0,
        earlyLeaveDays: 0,
        absentDays: 0,
        leaveDays: 0,
        businessTripDays: 0,
        fieldDays: 0,
        restDays: 0,
        presentDays: 0,
        missingDays: 0,
        lateOccurrences: 0,
        earlyLeaveOccurrences: 0,
        workMinutes: 0,
        attendanceRate: 0,
      },
      statusDistribution: STATUS_COUNTS.map((item) => ({ ...item, count: 0 })),
      daily: [],
    }
  }
  return {
    month,
    from: bounds.from,
    to: bounds.to,
    deptId: null,
    summary: {
      requiredWorkdays: 22,
      employeeCount: 2,
      totalExpectedDays: 44,
      recordDays: 30,
      normalDays: 20,
      lateDays: 2,
      earlyLeaveDays: 1,
      absentDays: 1,
      leaveDays: 2,
      businessTripDays: 2,
      fieldDays: 1,
      restDays: 1,
      presentDays: 22,
      missingDays: 1,
      lateOccurrences: 2,
      earlyLeaveOccurrences: 1,
      workMinutes: 12000,
      attendanceRate: 81.82,
    },
    statusDistribution: STATUS_COUNTS,
    daily: [
      {
        date: `${month}-01`,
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
        date: `${month}-02`,
        recordDays: 3,
        normalDays: 2,
        lateDays: 0,
        earlyLeaveDays: 0,
        absentDays: 0,
        leaveDays: 0,
        businessTripDays: 1,
        fieldDays: 0,
        restDays: 0,
      },
      {
        date: `${month}-03`,
        recordDays: 2,
        normalDays: 1,
        lateDays: 0,
        earlyLeaveDays: 0,
        absentDays: 0,
        leaveDays: 0,
        businessTripDays: 0,
        fieldDays: 0,
        restDays: 1,
      },
    ],
  }
}

function trendAmountsFor(month: string) {
  const [year, monthNumber] = month.split('-').map(Number)
  return {
    totalAmount: year! + monthNumber! * 100,
    approvedAmount: year! + monthNumber! * 60,
  }
}

const wrappers: VueWrapper[] = []

let approvalShouldFail = false
let attendanceEmpty = false
let rankingEmpty = false

function installDefaultMocks(): void {
  mocks.getApprovalMetricsApi.mockImplementation(async () => {
    if (approvalShouldFail) throw new Error('审批指标服务不可用')
    return APPROVAL_VIEW
  })
  mocks.getExpenseRankingApi.mockImplementation(
    async (query: { from?: string; to?: string; limit?: number } = {}) => {
      if (query.limit === 1) {
        const month = query.from?.slice(0, 7) ?? ''
        const amounts = trendAmountsFor(month)
        return {
          ...RANKING_VIEW,
          from: query.from ?? null,
          to: query.to ?? null,
          limit: 1,
          totalDepartments: 1,
          grandTotalAmount: amounts.totalAmount,
          grandApprovedAmount: amounts.approvedAmount,
          records: [],
        } satisfies ExpenseRankingView
      }
      if (rankingEmpty) {
        return {
          ...ZERO_RANKING_VIEW,
          from: query.from ?? null,
          to: query.to ?? null,
          limit: query.limit ?? 10,
        } satisfies ExpenseRankingView
      }
      return {
        ...RANKING_VIEW,
        from: query.from ?? null,
        to: query.to ?? null,
        limit: query.limit ?? 10,
      } satisfies ExpenseRankingView
    },
  )
  mocks.getAttendanceDashboardApi.mockImplementation(
    async (query: { month?: string } = {}) =>
      attendanceFixture(query.month ?? currentMonthString(), attendanceEmpty),
  )
}

async function mountView(
  permissions: string[] = ['dashboard:metrics:view'],
): Promise<VueWrapper> {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.permissions = permissions
  auth.loaded = true
  const wrapper = mount(DashboardView, {
    attachTo: document.body,
    global: { plugins: [pinia] },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

function trendCalls(): Array<[Record<string, unknown>, AbortSignal | undefined]> {
  return mocks.getExpenseRankingApi.mock.calls.filter(
    (call) => call[0]?.limit === 1,
  ) as Array<[Record<string, unknown>, AbortSignal | undefined]>
}

function fullRankingCalls(): Array<[Record<string, unknown>, AbortSignal | undefined]> {
  return mocks.getExpenseRankingApi.mock.calls.filter(
    (call) => call[0]?.limit !== 1,
  ) as Array<[Record<string, unknown>, AbortSignal | undefined]>
}

const originalMatchMedia = window.matchMedia?.bind(window)

function mockMatchMedia(reducedMotion: boolean): void {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    configurable: true,
    value: (query: string) => ({
      matches: query.includes('prefers-reduced-motion') ? reducedMotion : false,
      media: query,
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(() => false),
    }),
  })
}

beforeEach(() => {
  vi.clearAllMocks()
  approvalShouldFail = false
  attendanceEmpty = false
  rankingEmpty = false
  mockMatchMedia(true)
  installDefaultMocks()
})

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  document.body.innerHTML = ''
  if (originalMatchMedia) {
    Object.defineProperty(window, 'matchMedia', {
      writable: true,
      configurable: true,
      value: originalMatchMedia,
    })
  }
})

describe('DashboardView', () => {
  it('无 dashboard:metrics:view 权限时展示无权限态且不发起任何请求', async () => {
    const wrapper = await mountView([])

    expect(wrapper.find('[data-testid="dashboard-forbidden"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="dashboard-forbidden"]').text()).toContain(
      'dashboard:metrics:view',
    )
    expect(wrapper.find('[data-testid="refresh-dashboard"]').exists()).toBe(false)
    expect(mocks.getApprovalMetricsApi).not.toHaveBeenCalled()
    expect(mocks.getExpenseRankingApi).not.toHaveBeenCalled()
    expect(mocks.getAttendanceDashboardApi).not.toHaveBeenCalled()
  })

  it('按默认近 90 天加载三个指标接口与 6 个月趋势，并渲染 KPI、表格和 5 个图表', async () => {
    const wrapper = await mountView()
    const defaultRange = resolveDateRangePreset('90d')
    const months = recentMonths(currentMonthString(), 6)
    const expectedTotal = months.reduce(
      (sum, month) => sum + trendAmountsFor(month).totalAmount,
      0,
    )

    expect(wrapper.find('[data-testid="date-preset-90d"]').classes()).toContain('is-active')
    expect(mocks.getApprovalMetricsApi).toHaveBeenCalledTimes(1)
    expect(mocks.getApprovalMetricsApi.mock.calls[0]![0]).toEqual(defaultRange)
    expect(fullRankingCalls()).toHaveLength(1)
    expect(fullRankingCalls()[0]![0]).toEqual({ ...defaultRange, limit: 10 })
    expect(mocks.getAttendanceDashboardApi).toHaveBeenCalledWith(
      { month: currentMonthString() },
      expect.anything(),
    )
    expect(trendCalls()).toHaveLength(6)
    for (const month of months) {
      const bounds = monthBounds(month)
      expect(
        trendCalls().some(
          (call) => call[0]?.from === bounds.from && call[0]?.to === bounds.to,
        ),
      ).toBe(true)
    }

    expect(wrapper.find('[data-testid="kpi-value-duration"]').text()).toBe('1.50 小时')
    expect(wrapper.find('[data-testid="kpi-value-duration"]').attributes('data-settled')).toBe('true')
    expect(wrapper.find('[data-testid="kpi-value-duration"]').classes()).toContain('spring-number')
    expect(wrapper.find('[data-testid="kpi-value-pass-rate"]').text()).toBe('88.89%')
    expect(wrapper.find('[data-testid="kpi-value-expense-total"]').text()).toBe('¥128,000.50')
    expect(wrapper.find('[data-testid="kpi-value-attendance-rate"]').text()).toBe('81.82%')
    expect(wrapper.find('[data-testid="approval-panel"]').classes()).toContain('dash-panel--approval')
    expect(wrapper.find('[data-testid="trend-panel"]').classes()).toContain('dash-panel--trend')
    expect(wrapper.find('[data-testid="ranking-panel"]').classes()).toContain('dash-panel--ranking')
    expect(wrapper.find('[data-testid="attendance-panel"]').classes()).toContain('dash-panel--attendance')
    expect(wrapper.find('[data-testid="kpi-duration"]').text()).toContain('已决 9 单')

    const expenseRow = wrapper.find('[data-testid="approval-process-expenseFlow"]')
    expect(expenseRow.text()).toContain('费用报销')
    expect(expenseRow.text()).toContain('83.33%')
    expect(expenseRow.text()).toContain('2.00 小时')
    expect(wrapper.find('[data-testid="approval-process-leaveFlow"]').text()).toContain('100.00%')
    expect(wrapper.find('[data-testid="approval-legend-approved"]').text()).toContain('8')

    expect(wrapper.find('[data-testid="ranking-row-1"]').text()).toContain('研发部')
    expect(wrapper.find('[data-testid="ranking-row-1"]').text()).toContain('¥80,000.00')
    expect(wrapper.find('[data-testid="ranking-totals"]').text()).toContain('共 3 个部门')
    expect(wrapper.find('[data-testid="attendance-legend-NORMAL"]').text()).toContain('20')
    expect(wrapper.find('[data-testid="attendance-highlights"]').text()).toContain('81.82%')

    expect(wrapper.find('[data-testid="trend-range-label"]').text()).toBe(
      `${months[0]} 至 ${months[months.length - 1]}`,
    )
    expect(wrapper.find('[data-testid="trend-panel"]').text()).toContain(
      formatCurrency(expectedTotal),
    )
    expect(wrapper.findAll('.echart-stub')).toHaveLength(5)
  })

  it('日期范围非法时拦截提交，修正后应用并重新加载审批、排行与趋势', async () => {
    const wrapper = await mountView()
    const approvalCallsBefore = mocks.getApprovalMetricsApi.mock.calls.length

    await wrapper.find('[data-testid="dashboard-from"]').setValue('2026-05-02')
    await wrapper.find('[data-testid="dashboard-to"]').setValue('2026-05-01')
    await wrapper.find('form.dash-filter').trigger('submit')

    expect(wrapper.find('[data-testid="filter-error"]').text()).toContain(
      '开始日期不能晚于结束日期',
    )
    expect(mocks.getApprovalMetricsApi).toHaveBeenCalledTimes(approvalCallsBefore)
    expect(wrapper.findAll('.preset-chip.is-active')).toHaveLength(0)

    await wrapper.find('[data-testid="dashboard-from"]').setValue('2026-05-01')
    await wrapper.find('form.dash-filter').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[data-testid="filter-error"]').exists()).toBe(false)
    expect(mocks.getApprovalMetricsApi).toHaveBeenLastCalledWith(
      { from: '2026-05-01', to: '2026-05-01' },
      expect.anything(),
    )
    expect(fullRankingCalls().at(-1)![0]).toEqual({
      from: '2026-05-01',
      to: '2026-05-01',
      limit: 10,
    })
    expect(
      trendCalls().some(
        (call) =>
          call[0]?.from === monthBounds('2026-05').from &&
          call[0]?.to === monthBounds('2026-05').to,
      ),
    ).toBe(true)
  })

  it('点击“全部”快捷范围立即清空日期并请求不限范围数据', async () => {
    const wrapper = await mountView()

    await wrapper.find('[data-testid="date-preset-all"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="date-preset-all"]').classes()).toContain('is-active')
    expect((wrapper.find('[data-testid="dashboard-from"]').element as HTMLInputElement).value).toBe('')
    expect(mocks.getApprovalMetricsApi).toHaveBeenLastCalledWith(
      { from: undefined, to: undefined },
      expect.anything(),
    )
    expect(fullRankingCalls().at(-1)![0]).toEqual({
      from: undefined,
      to: undefined,
      limit: 10,
    })
  })

  it('审批接口失败仅影响审批面板，展示错误并可重试恢复', async () => {
    approvalShouldFail = true
    const wrapper = await mountView()

    expect(wrapper.find('[data-testid="approval-error"]').text()).toContain(
      '审批指标服务不可用',
    )
    expect(wrapper.find('[data-testid="kpi-value-duration"]').text()).toBe('—')
    expect(wrapper.find('[data-testid="ranking-table"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="attendance-legend"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="trend-panel"] .echart-stub').exists()).toBe(true)

    approvalShouldFail = false
    await wrapper.find('[data-testid="approval-error"] button').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="approval-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="approval-process-expenseFlow"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="kpi-value-duration"]').text()).toBe('1.50 小时')
  })

  it('全部接口返回空数据时各面板展示空态与零值 KPI', async () => {
    mocks.getApprovalMetricsApi.mockResolvedValue(ZERO_APPROVAL_VIEW)
    rankingEmpty = true
    attendanceEmpty = true
    mocks.getExpenseRankingApi.mockImplementation(
      async (query: { from?: string; to?: string; limit?: number } = {}) => ({
        ...ZERO_RANKING_VIEW,
        from: query.from ?? null,
        to: query.to ?? null,
        limit: query.limit ?? 10,
      }),
    )

    const wrapper = await mountView()

    expect(wrapper.find('[data-testid="approval-empty"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="trend-empty"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="ranking-empty"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="attendance-empty"]').exists()).toBe(true)
    expect(wrapper.findAll('.echart-stub')).toHaveLength(0)
    expect(wrapper.find('[data-testid="kpi-value-duration"]').text()).toBe('0 分钟')
    expect(wrapper.find('[data-testid="kpi-value-pass-rate"]').text()).toBe('0.00%')
    expect(wrapper.find('[data-testid="kpi-value-expense-total"]').text()).toBe('¥0.00')
    expect(wrapper.find('[data-testid="kpi-value-attendance-rate"]').text()).toBe('0.00%')
  })

  it('切换考勤月份只重新请求考勤接口，并校验非法月份输入', async () => {
    const wrapper = await mountView()
    const previousMonth = shiftMonth(currentMonthString(), -1)
    const attendanceCallsBefore = mocks.getAttendanceDashboardApi.mock.calls.length

    await wrapper.find('[data-testid="attendance-prev-month"]').trigger('click')
    await flushPromises()

    expect(mocks.getAttendanceDashboardApi).toHaveBeenLastCalledWith(
      { month: previousMonth },
      expect.anything(),
    )
    expect(mocks.getApprovalMetricsApi).toHaveBeenCalledTimes(1)
    expect(fullRankingCalls()).toHaveLength(1)

    const monthInput = wrapper.find('[data-testid="attendance-month"]')
    ;(monthInput.element as HTMLInputElement).value = '2026-13'
    await monthInput.trigger('change')

    expect(wrapper.find('[data-testid="attendance-month-error"]').exists()).toBe(true)
    expect(mocks.getAttendanceDashboardApi).toHaveBeenCalledTimes(
      attendanceCallsBefore + 1,
    )

    ;(monthInput.element as HTMLInputElement).value = '2025-02'
    await monthInput.trigger('change')
    await flushPromises()

    expect(wrapper.find('[data-testid="attendance-month-error"]').exists()).toBe(false)
    expect(mocks.getAttendanceDashboardApi).toHaveBeenLastCalledWith(
      { month: '2025-02' },
      expect.anything(),
    )

    await wrapper.find('[data-testid="attendance-current-month"]').trigger('click')
    await flushPromises()

    expect(mocks.getAttendanceDashboardApi).toHaveBeenLastCalledWith(
      { month: currentMonthString() },
      expect.anything(),
    )
  })

  it('任一指标接口返回 403 时切换为无权限态', async () => {
    mocks.getApprovalMetricsApi.mockRejectedValueOnce(
      new ApiError('无权限访问数据看板', 403, 40300),
    )

    const wrapper = await mountView()

    expect(wrapper.find('[data-testid="dashboard-forbidden"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="dashboard-forbidden"]').text()).toContain(
      '暂无数据看板访问权限',
    )
    expect(wrapper.find('[data-testid="approval-panel"]').exists()).toBe(false)
  })

  it('手动刷新会清空趋势缓存并重新加载全部接口', async () => {
    const wrapper = await mountView()

    expect(trendCalls()).toHaveLength(6)
    expect(mocks.getApprovalMetricsApi).toHaveBeenCalledTimes(1)
    expect(mocks.getAttendanceDashboardApi).toHaveBeenCalledTimes(1)

    let resolveRefresh!: (value: ApprovalMetricsView) => void
    mocks.getApprovalMetricsApi.mockImplementationOnce(
      () => new Promise<ApprovalMetricsView>((resolve) => {
        resolveRefresh = resolve
      }),
    )

    await wrapper.find('[data-testid="refresh-dashboard"]').trigger('click')
    expect(wrapper.find('.dash-refresh-icon').classes()).toContain('is-spinning')

    resolveRefresh(APPROVAL_VIEW)
    await flushPromises()

    expect(wrapper.find('.dash-refresh-icon').classes()).not.toContain('is-spinning')
    expect(trendCalls()).toHaveLength(12)
    expect(mocks.getApprovalMetricsApi).toHaveBeenCalledTimes(2)
    expect(mocks.getAttendanceDashboardApi).toHaveBeenCalledTimes(2)
  })

  it('KPI 卡悬停追踪柔光、面板启用鼠标 glow，并在 reduced-motion 下跳过追踪', async () => {
    const reducedWrapper = await mountView()
    const reducedCard = reducedWrapper.find('[data-testid="kpi-duration"]')
    await reducedCard.trigger('pointermove', { clientX: 40, clientY: 18, pointerType: 'mouse' })
    expect(
      (reducedCard.element as HTMLElement).style.getPropertyValue('--kpi-pointer-x'),
    ).toBe('')
    expect(reducedWrapper.findAll('.kpi-card__spotlight')).toHaveLength(4)
    expect(reducedWrapper.findAll('.glass-surface__glow')).toHaveLength(4)
    limitedWrapperCleanup(reducedWrapper)

    mockMatchMedia(false)
    const wrapper = await mountView()
    const card = wrapper.find('[data-testid="kpi-duration"]')
    const element = card.element as HTMLElement
    element.getBoundingClientRect = () =>
      ({ left: 10, top: 20, width: 200, height: 100 } as DOMRect)

    await card.trigger('pointermove', { clientX: 60, clientY: 50, pointerType: 'mouse' })
    expect(element.style.getPropertyValue('--kpi-pointer-x')).toBe('50px')
    expect(element.style.getPropertyValue('--kpi-pointer-y')).toBe('30px')

    await card.trigger('pointerleave')
    expect(element.style.getPropertyValue('--kpi-pointer-x')).toBe('')
    expect(element.style.getPropertyValue('--kpi-pointer-y')).toBe('')
  })
})

function limitedWrapperCleanup(wrapper: VueWrapper): void {
  wrapper.unmount()
  const index = wrappers.indexOf(wrapper)
  if (index >= 0) wrappers.splice(index, 1)
}