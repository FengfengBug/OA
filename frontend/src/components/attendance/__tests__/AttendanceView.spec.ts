// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import type { Pinia } from 'pinia'
import { ApiError } from '@/api'
import type {
  AnnualLeaveMineView,
  AnnualLeaveStatRow,
  AnnualLeaveStatsSummary,
  AttendanceEmployee,
  AttendanceMonthView,
  AttendanceMonthlyStatsView,
  AttendanceRecord,
  AttendanceSummary,
} from '@/api/attendance'
import { useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import AttendancePage from '@/views/AttendanceView.vue'
import {
  ATTENDANCE_PERMISSIONS,
  currentMonthString,
  shiftMonth,
  todayDateString,
} from '@/components/attendance/attendance-presenter'

const mocks = vi.hoisted(() => ({
  getMyAttendanceApi: vi.fn(),
  clockInApi: vi.fn(),
  clockOutApi: vi.fn(),
  listAttendanceRecordsApi: vi.fn(),
  saveAttendanceRecordApi: vi.fn(),
  listAttendanceEmployeesApi: vi.fn(),
  getMonthlyAttendanceStatsApi: vi.fn(),
  getMyAnnualLeaveApi: vi.fn(),
  getAnnualLeaveStatsApi: vi.fn(),
}))

vi.mock('@/api/attendance', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/attendance')>()
  return {
    ...actual,
    getMyAttendanceApi: mocks.getMyAttendanceApi,
    clockInApi: mocks.clockInApi,
    clockOutApi: mocks.clockOutApi,
    listAttendanceRecordsApi: mocks.listAttendanceRecordsApi,
    saveAttendanceRecordApi: mocks.saveAttendanceRecordApi,
    listAttendanceEmployeesApi: mocks.listAttendanceEmployeesApi,
    getMonthlyAttendanceStatsApi: mocks.getMonthlyAttendanceStatsApi,
    getMyAnnualLeaveApi: mocks.getMyAnnualLeaveApi,
    getAnnualLeaveStatsApi: mocks.getAnnualLeaveStatsApi,
  }
})

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')

  const FluidTabs = defineComponent({
    name: 'FluidTabs',
    props: {
      items: {
        type: Array as () => Array<{ value: string; label: string; badge?: string | number }>,
        default: () => [],
      },
      modelValue: { type: String, default: '' },
      ariaLabel: { type: String, default: '' },
    },
    emits: ['update:modelValue'],
    setup(props, { emit, slots }) {
      return () =>
        h('div', { class: 'fluid-tabs-stub' }, [
          h(
            'div',
            { role: 'tablist', 'aria-label': props.ariaLabel },
            props.items.map((item) =>
              h(
                'button',
                {
                  key: item.value,
                  type: 'button',
                  role: 'tab',
                  'data-testid': `attendance-tab-${item.value}`,
                  'aria-selected': item.value === props.modelValue,
                  onClick: () => emit('update:modelValue', item.value),
                },
                item.label,
              ),
            ),
          ),
          h(
            'div',
            { class: 'fluid-tabs-stub__panel', key: props.modelValue },
            slots[`panel-${props.modelValue}`]?.(),
          ),
        ])
    },
  })

  const SpringModal = defineComponent({
    name: 'SpringModal',
    props: {
      open: Boolean,
      title: { type: String, default: '' },
      description: { type: String, default: '' },
      size: { type: String, default: 'md' },
      closeOnOverlay: Boolean,
      closeOnEsc: Boolean,
    },
    emits: ['update:open'],
    setup(props, { slots }) {
      return () => {
        if (!props.open) return null
        return h('div', { class: 'modal-stub', role: 'dialog', 'aria-label': props.title }, [
          h('h3', { 'data-testid': 'modal-title' }, props.title),
          props.description ? h('p', { 'data-testid': 'modal-description' }, props.description) : null,
          h('div', { class: 'modal-stub__body' }, slots.default?.()),
          h('div', { class: 'modal-stub__footer' }, slots.footer?.()),
        ])
      }
    },
  })

  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      disabled: Boolean,
      loading: Boolean,
      variant: { type: String, default: 'primary' },
      size: { type: String, default: 'md' },
      magnetic: { type: Boolean, default: true },
      iconOnly: Boolean,
    },
    emits: ['click'],
    setup(props, { attrs, slots, emit }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: (attrs.type as string | undefined) ?? 'button',
            disabled: props.disabled || props.loading,
            onClick: (event: MouseEvent) => emit('click', event),
          },
          slots.default?.(),
        )
    },
  })

  return { ...actual, FluidTabs, SpringModal, MagneticButton }
})

const TODAY = todayDateString()
const CURRENT_MONTH = currentMonthString()
const PREV_MONTH = shiftMonth(CURRENT_MONTH, -1)
const CURRENT_YEAR = new Date().getFullYear()

const BASE_SUMMARY: AttendanceSummary = {
  requiredWorkdays: 19,
  employeeCount: 1,
  totalExpectedDays: 19,
  recordDays: 2,
  normalDays: 1,
  lateDays: 1,
  earlyLeaveDays: 0,
  absentDays: 0,
  leaveDays: 0,
  businessTripDays: 0,
  fieldDays: 0,
  restDays: 0,
  presentDays: 2,
  missingDays: 17,
  lateOccurrences: 1,
  earlyLeaveOccurrences: 0,
  workMinutes: 540,
  attendanceRate: 10.53,
}

function makeRecord(overrides: Partial<AttendanceRecord> = {}): AttendanceRecord {
  return {
    id: 501,
    userId: 19401,
    userName: '考勤员工甲',
    deptId: 19400,
    deptName: '考勤研发部',
    attendanceDate: TODAY,
    checkInTime: `${TODAY}T09:00:00`,
    checkOutTime: null,
    status: 'NORMAL',
    source: 'CLOCK',
    lateMinutes: 0,
    earlyLeaveMinutes: 0,
    workMinutes: 0,
    remark: null,
    createdAt: `${TODAY}T09:00:00`,
    updatedAt: `${TODAY}T09:00:00`,
    ...overrides,
  }
}

function makeMonthView(todayRecord: AttendanceRecord | null): AttendanceMonthView {
  return {
    month: CURRENT_MONTH,
    userId: 1,
    userName: '谢雨峰',
    deptName: '研发部',
    summary: { ...BASE_SUMMARY, recordDays: todayRecord ? 1 : 0 },
    records: todayRecord ? [todayRecord] : [],
    todayRecord,
  }
}

const TODAY_OPEN = makeRecord()
const TODAY_CLOCKED_IN = makeRecord({ id: 502 })
const TODAY_DONE = makeRecord({
  id: 503,
  checkOutTime: `${TODAY}T18:05:00`,
  workMinutes: 545,
})

const EMPLOYEES: AttendanceEmployee[] = [
  { userId: 19401, username: 'att_emp_a', displayName: '考勤员工甲', deptId: 19400, deptName: '考勤研发部' },
  { userId: 19402, username: 'att_emp_b', displayName: '考勤员工乙', deptId: 19401, deptName: '考勤测试子部' },
]

const RECORD_A = makeRecord({
  id: 601,
  userId: 19401,
  userName: '考勤员工甲',
  deptId: 19400,
  deptName: '考勤研发部',
  attendanceDate: '2026-12-03',
  checkInTime: '2026-12-03T09:05:00',
  checkOutTime: '2026-12-03T18:30:00',
  status: 'LATE',
  source: 'MANUAL',
  lateMinutes: 5,
  workMinutes: 565,
  remark: '交通拥堵',
})

const RECORD_B = makeRecord({
  id: 602,
  userId: 19402,
  userName: '考勤员工乙',
  deptId: 19401,
  deptName: '考勤测试子部',
  attendanceDate: '2026-12-04',
  checkInTime: null,
  checkOutTime: null,
  status: 'ABSENT',
  source: 'MANUAL',
  lateMinutes: 0,
  earlyLeaveMinutes: 0,
  workMinutes: 0,
  remark: null,
})

const MONTHLY_STATS: AttendanceMonthlyStatsView = {
  month: CURRENT_MONTH,
  requiredWorkdays: 19,
  summary: {
    ...BASE_SUMMARY,
    employeeCount: 2,
    totalExpectedDays: 38,
    recordDays: 2,
    presentDays: 1,
    missingDays: 36,
    attendanceRate: 2.63,
  },
}

const ANNUAL_MINE: AnnualLeaveMineView = {
  userId: 1,
  userName: '谢雨峰',
  deptName: '研发部',
  year: CURRENT_YEAR,
  totalDays: 10,
  usedDays: 3.5,
  frozenDays: 1,
  availableDays: 5.5,
  initialized: true,
  applicationCount: 4,
  approvedCount: 1,
  runningCount: 1,
  rejectedCount: 1,
  withdrawnCount: 0,
  closedCount: 1,
  monthlyUsage: Array.from({ length: 12 }, (_, index) => ({
    month: index + 1,
    days: index + 1 === 3 ? 2 : index + 1 === 8 ? 1.5 : 0,
  })),
  applications: [
    {
      id: 1,
      applyNo: 'LV-IT-ATT-2026-001',
      startDate: '2026-03-02',
      endDate: '2026-03-03',
      totalDays: 2,
      cancelledDays: 0,
      status: 'APPROVED',
      createdAt: '2026-02-28T10:00:00',
    },
    {
      id: 2,
      applyNo: 'LV-IT-ATT-2026-002',
      startDate: '2026-07-01',
      endDate: '2026-07-01',
      totalDays: 1,
      cancelledDays: 0,
      status: 'RUNNING',
      createdAt: '2026-06-28T10:00:00',
    },
    {
      id: 3,
      applyNo: 'LV-IT-ATT-2026-003',
      startDate: '2026-08-03',
      endDate: '2026-08-04',
      totalDays: 2,
      cancelledDays: 0.5,
      status: 'CLOSED',
      createdAt: '2026-08-01T10:00:00',
    },
    {
      id: 4,
      applyNo: 'LV-IT-ATT-2026-004',
      startDate: '2026-09-01',
      endDate: '2026-09-01',
      totalDays: 1,
      cancelledDays: 0,
      status: 'REJECTED',
      createdAt: '2026-08-30T10:00:00',
    },
  ],
}

const ANNUAL_SUMMARY: AnnualLeaveStatsSummary = {
  employeeCount: 2,
  initializedCount: 1,
  totalDays: 15,
  usedDays: 3.5,
  frozenDays: 1,
  availableDays: 10.5,
  utilizationRate: 23.33,
}

const ANNUAL_ROW_A: AnnualLeaveStatRow = {
  userId: 19401,
  username: 'att_emp_a',
  realName: '考勤员工甲',
  deptId: 19400,
  deptName: '考勤研发部',
  year: CURRENT_YEAR,
  totalDays: 10,
  usedDays: 3.5,
  frozenDays: 1,
  availableDays: 5.5,
  initialized: true,
  annualApplicationCount: 4,
  runningCount: 1,
  approvedCount: 1,
  closedCount: 1,
}

const ANNUAL_ROW_B: AnnualLeaveStatRow = {
  userId: 19402,
  username: 'att_emp_b',
  realName: '考勤员工乙',
  deptId: 19401,
  deptName: '考勤测试子部',
  year: CURRENT_YEAR,
  totalDays: 5,
  usedDays: 0,
  frozenDays: 0,
  availableDays: 5,
  initialized: false,
  annualApplicationCount: 0,
  runningCount: 0,
  approvedCount: 0,
  closedCount: 0,
}

function pageResult<T>(records: T[], page = 1, size = 8, total = records.length) {
  return { total, page, size, records, totalPages: Math.max(1, Math.ceil(total / size)) }
}

function annualPageResult(records: AnnualLeaveStatRow[], page = 1, size = 8, total = records.length) {
  return {
    year: CURRENT_YEAR,
    summary: ANNUAL_SUMMARY,
    ...pageResult(records, page, size, total),
  }
}

let pinia: Pinia
const wrappers: VueWrapper[] = []

async function mountView(permissions: string[], userId = 1): Promise<VueWrapper> {
  const auth = useAuthStore()
  auth.permissions = permissions
  auth.user = {
    id: userId,
    username: userId === 1 ? 'manager' : 'employee',
    realName: userId === 1 ? '考勤管理员' : '考勤员工甲',
    nickname: null,
    avatarUrl: null,
    deptId: 19400,
    deptName: '考勤研发部',
    roles: [],
  }
  auth.loaded = true
  const wrapper = mount(AttendancePage, {
    attachTo: document.body,
    global: { plugins: [pinia] },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

const LIST_ONLY = [ATTENDANCE_PERMISSIONS.list]
const CLOCK_PERMISSIONS = [ATTENDANCE_PERMISSIONS.list, ATTENDANCE_PERMISSIONS.clock]
const MANAGE_PERMISSIONS = [ATTENDANCE_PERMISSIONS.manage]
const ANNUAL_PERMISSIONS = [ATTENDANCE_PERMISSIONS.list, ATTENDANCE_PERMISSIONS.annualStats]

beforeEach(() => {
  vi.clearAllMocks()
  useToast().clear()
  pinia = createPinia()
  setActivePinia(pinia)

  mocks.getMyAttendanceApi.mockResolvedValue(makeMonthView(null))
  mocks.clockInApi.mockResolvedValue(TODAY_CLOCKED_IN)
  mocks.clockOutApi.mockResolvedValue(TODAY_DONE)
  mocks.listAttendanceEmployeesApi.mockResolvedValue(EMPLOYEES)
  mocks.listAttendanceRecordsApi.mockImplementation(
    async (query: { page?: number; size?: number } = {}) =>
      pageResult(
        query.page === 2 ? [RECORD_B] : [RECORD_A, RECORD_B],
        query.page ?? 1,
        query.size ?? 8,
        9,
      ),
  )
  mocks.saveAttendanceRecordApi.mockResolvedValue(RECORD_A)
  mocks.getMonthlyAttendanceStatsApi.mockResolvedValue(MONTHLY_STATS)
  mocks.getMyAnnualLeaveApi.mockResolvedValue(ANNUAL_MINE)
  mocks.getAnnualLeaveStatsApi.mockImplementation(
    async (query: { page?: number; size?: number } = {}) =>
      annualPageResult(
        query.page === 2 ? [ANNUAL_ROW_B] : [ANNUAL_ROW_A, ANNUAL_ROW_B],
        query.page ?? 1,
        query.size ?? 8,
        9,
      ),
  )
})

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  document.body.innerHTML = ''
})

describe('AttendanceView 权限与我的考勤', () => {
  it('没有任何考勤权限时展示空状态且不请求接口', async () => {
    const wrapper = await mountView([])
    expect(wrapper.find('[data-testid="attendance-no-permission"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="attendance-no-permission"]').text()).toContain('暂无可访问的考勤功能')
    expect(mocks.getMyAttendanceApi).not.toHaveBeenCalled()
    expect(mocks.listAttendanceRecordsApi).not.toHaveBeenCalled()
    expect(mocks.getMyAnnualLeaveApi).not.toHaveBeenCalled()
  })

  it('加载我的考勤，并完成上班打卡与下班打卡', async () => {
    mocks.getMyAttendanceApi
      .mockResolvedValueOnce(makeMonthView(null))
      .mockResolvedValueOnce(makeMonthView(TODAY_CLOCKED_IN))
      .mockResolvedValueOnce(makeMonthView(TODAY_DONE))
    const wrapper = await mountView(CLOCK_PERMISSIONS)

    expect(mocks.getMyAttendanceApi).toHaveBeenCalledWith(CURRENT_MONTH, expect.anything())
    expect(wrapper.find('[data-testid="clock-today-status"]').text()).toContain('尚未打卡上班')
    const clockInButton = wrapper.find('[data-testid="clock-in-button"]')
    const clockOutButton = wrapper.find('[data-testid="clock-out-button"]')
    expect(clockInButton.attributes('disabled')).toBeUndefined()
    expect(clockOutButton.attributes('disabled')).toBeDefined()

    await clockInButton.trigger('click')
    await flushPromises()
    expect(mocks.clockInApi).toHaveBeenCalledTimes(1)
    expect(useToast().toasts.value.some((toast) => toast.title === '上班打卡成功')).toBe(true)
    expect(mocks.getMyAttendanceApi).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="clock-today-status"]').text()).toContain('上班 09:00')
    expect(wrapper.find('[data-testid="clock-in-button"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="clock-out-button"]').attributes('disabled')).toBeUndefined()

    await wrapper.find('[data-testid="clock-out-button"]').trigger('click')
    await flushPromises()
    expect(mocks.clockOutApi).toHaveBeenCalledTimes(1)
    expect(useToast().toasts.value.some((toast) => toast.title === '下班打卡成功')).toBe(true)
    expect(mocks.getMyAttendanceApi).toHaveBeenCalledTimes(3)
    const todayStatus = wrapper.find('[data-testid="clock-today-status"]').text()
    expect(todayStatus).toContain('上班 09:00')
    expect(todayStatus).toContain('下班 18:05')
    expect(wrapper.find('[data-testid="clock-out-button"]').attributes('disabled')).toBeDefined()
  })

  it('打卡冲突时在今日打卡卡片展示错误', async () => {
    mocks.clockInApi.mockRejectedValueOnce(new ApiError('今日已打卡上班', 409, 40900))
    const wrapper = await mountView(CLOCK_PERMISSIONS)

    await wrapper.find('[data-testid="clock-in-button"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="clock-error"]').text()).toContain('今日已打卡上班')
    expect(wrapper.find('[data-testid="clock-error"]').text()).not.toContain('今日已打卡上班今日')
    expect(mocks.getMyAttendanceApi).toHaveBeenCalledTimes(1)
  })

  it('无打卡权限时禁用打卡按钮并展示提示', async () => {
    const wrapper = await mountView(LIST_ONLY)
    expect(wrapper.find('[data-testid="clock-no-permission"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="clock-in-button"]').attributes('disabled')).toBeDefined()
    expect(wrapper.find('[data-testid="clock-out-button"]').attributes('disabled')).toBeDefined()
  })

  it('我的考勤加载失败可重试，并支持切换月份与回到本月', async () => {
    mocks.getMyAttendanceApi
      .mockRejectedValueOnce(new ApiError('考勤服务暂不可用', 500, 50000))
      .mockResolvedValueOnce(makeMonthView(TODAY_OPEN))
      .mockResolvedValueOnce({
        ...makeMonthView(null),
        month: PREV_MONTH,
        summary: { ...BASE_SUMMARY, recordDays: 1, presentDays: 1, missingDays: 0 },
      })
    const wrapper = await mountView(LIST_ONLY)

    expect(wrapper.find('[data-testid="my-error"]').text()).toContain('考勤服务暂不可用')
    await wrapper.find('[data-testid="my-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="my-error"]').exists()).toBe(false)
    expect(wrapper.find(`[data-testid="my-record-${TODAY}"]`).exists()).toBe(true)
    expect(wrapper.find('[data-testid="my-attendance-rate"]').text()).toBe('10.53%')
    expect(wrapper.find('[data-testid="my-summary-grid"]').text()).toContain('9 小时')

    await wrapper.find('[data-testid="my-month-prev"]').trigger('click')
    await flushPromises()
    expect(mocks.getMyAttendanceApi).toHaveBeenLastCalledWith(PREV_MONTH, expect.anything())
    expect(wrapper.find('[data-testid="my-month-label"]').text()).toBe(
      `${PREV_MONTH.slice(0, 4)} 年 ${Number(PREV_MONTH.slice(5, 7))} 月`,
    )
    expect(wrapper.find('[data-testid="clock-readonly-hint"]').text()).toContain('切换回本月后可打卡')
    expect(wrapper.find('[data-testid="clock-in-button"]').attributes('disabled')).toBeDefined()

    await wrapper.find('[data-testid="my-month-current"]').trigger('click')
    await flushPromises()
    expect(mocks.getMyAttendanceApi).toHaveBeenLastCalledWith(CURRENT_MONTH, expect.anything())
  })
})

describe('AttendanceView 考勤管理', () => {
  it('加载员工选项、月度汇总与记录，并支持筛选、重置与分页', async () => {
    const wrapper = await mountView(MANAGE_PERMISSIONS)

    expect(wrapper.find('[data-testid="attendance-tab-manage"]').attributes('aria-selected')).toBe('true')
    expect(mocks.listAttendanceEmployeesApi).toHaveBeenCalledWith(undefined, expect.anything())
    expect(mocks.listAttendanceRecordsApi).toHaveBeenCalledWith(
      expect.objectContaining({
        month: CURRENT_MONTH,
        deptId: undefined,
        userId: undefined,
        status: 'ALL',
        keyword: undefined,
        page: 1,
        size: 8,
      }),
      expect.anything(),
    )
    expect(mocks.getMonthlyAttendanceStatsApi).toHaveBeenCalledWith(
      CURRENT_MONTH,
      undefined,
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="manage-record-601"]').text()).toContain('考勤员工甲')
    expect(wrapper.find('[data-testid="manage-record-601"]').text()).toContain('迟到')
    expect(wrapper.find('[data-testid="manage-record-601"]').text()).toContain('09:05 – 18:30')
    expect(wrapper.find('[data-testid="manage-record-601"]').text()).toContain('交通拥堵')
    expect(wrapper.find('[data-testid="manage-record-602"]').text()).toContain('缺勤')
    expect(wrapper.find('[data-testid="manage-record-total"]').text()).toBe('9 条')
    expect(wrapper.find('[data-testid="manage-stats-grid"]').text()).toContain('2.63%')
    expect(wrapper.find('[data-testid="manage-stats-grid"]').text()).toContain('38 人天')

    await wrapper.find('[data-testid="manage-employee"]').setValue('19401')
    await wrapper.find('[data-testid="manage-dept"]').setValue('19400')
    await wrapper.find('[data-testid="manage-status"]').setValue('LATE')
    await wrapper.find('[data-testid="manage-keyword"]').setValue(' 甲 ')
    await wrapper
      .find('[data-testid="attendance-panel-manage"] form.attendance-filter')
      .trigger('submit')
    await flushPromises()

    expect(mocks.listAttendanceRecordsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        month: CURRENT_MONTH,
        deptId: 19400,
        userId: 19401,
        status: 'LATE',
        keyword: '甲',
        page: 1,
      }),
      expect.anything(),
    )
    expect(mocks.getMonthlyAttendanceStatsApi).toHaveBeenLastCalledWith(
      CURRENT_MONTH,
      19400,
      expect.anything(),
    )

    await wrapper.find('[data-testid="manage-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.listAttendanceRecordsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        deptId: undefined,
        userId: undefined,
        status: 'ALL',
        keyword: undefined,
        page: 1,
      }),
      expect.anything(),
    )
    expect(mocks.getMonthlyAttendanceStatsApi).toHaveBeenLastCalledWith(
      CURRENT_MONTH,
      undefined,
      expect.anything(),
    )

    expect(wrapper.find('[data-testid="manage-pagination-page"]').text()).toBe('1 / 2')
    await wrapper.find('[data-testid="manage-pagination-next"]').trigger('click')
    await flushPromises()
    expect(mocks.listAttendanceRecordsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 2 }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="manage-pagination-page"]').text()).toBe('2 / 2')
    expect(wrapper.find('[data-testid="manage-record-601"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-record-602"]').exists()).toBe(true)
  })

  it('员工选项加载失败可重试，失败时记录加载展示错误可重试', async () => {
    mocks.listAttendanceEmployeesApi
      .mockRejectedValueOnce(new ApiError('员工服务暂不可用', 500, 50000))
      .mockResolvedValue(EMPLOYEES)
    mocks.listAttendanceRecordsApi.mockRejectedValueOnce(new ApiError('考勤记录服务暂不可用', 500, 50000))
    const wrapper = await mountView(MANAGE_PERMISSIONS)

    expect(wrapper.find('[data-testid="manage-employees-error"]').text()).toContain('员工服务暂不可用')
    expect(wrapper.find('[data-testid="manage-error"]').text()).toContain('考勤记录服务暂不可用')
    expect(wrapper.find('[data-testid="manage-empty"]').exists()).toBe(false)

    await wrapper.find('[data-testid="manage-employees-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="manage-employees-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-employee"]').text()).toContain('考勤员工甲 · 考勤研发部')

    await wrapper.find('[data-testid="manage-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="manage-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="manage-record-601"]').exists()).toBe(true)
  })

  it('补录考勤：校验表单、展示服务端错误并在成功后关闭弹窗刷新列表', async () => {
    mocks.saveAttendanceRecordApi
      .mockRejectedValueOnce(new ApiError('保存失败，请稍后再试', 500, 50000))
      .mockResolvedValueOnce(
        makeRecord({
          id: 603,
          attendanceDate: TODAY,
          status: 'NORMAL',
          source: 'MANUAL',
          checkInTime: `${TODAY}T09:00:00`,
          checkOutTime: `${TODAY}T18:00:00`,
          workMinutes: 540,
          remark: '补录说明',
        }),
      )
    const wrapper = await mountView(MANAGE_PERMISSIONS)

    await wrapper.find('[data-testid="record-create"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="modal-title"]').text()).toBe('补录考勤记录')

    const form = wrapper.find('form[data-testid="attendance-record-modal"]')
    await form.trigger('submit')
    await flushPromises()
    expect(mocks.saveAttendanceRecordApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="record-error-userId"]').text()).toBe('请选择员工')
    expect(wrapper.find('[data-testid="record-error-checkInTime"]').text()).toBe(
      '正常 / 迟到 / 早退状态必须填写上班时间',
    )

    await wrapper.find('[data-testid="record-employee"]').setValue('19401')
    await wrapper.find('[data-testid="record-date"]').setValue(TODAY)
    await wrapper.find('[data-testid="record-status"]').setValue('ABSENT')
    await wrapper.find('form[data-testid="attendance-record-modal"]').trigger('submit')
    await flushPromises()
    expect(mocks.saveAttendanceRecordApi).toHaveBeenLastCalledWith({
      userId: 19401,
      attendanceDate: TODAY,
      status: 'ABSENT',
      checkInTime: undefined,
      checkOutTime: undefined,
      remark: undefined,
    })
    expect(wrapper.find('[data-testid="attendance-record-modal"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="record-server-error"]').text()).toContain('保存失败，请稍后再试')

    const listCallsBefore = mocks.listAttendanceRecordsApi.mock.calls.length
    await wrapper.find('[data-testid="record-status"]').setValue('NORMAL')
    await wrapper.find('[data-testid="record-check-in"]').setValue('09:00')
    await wrapper.find('[data-testid="record-check-out"]').setValue('18:00')
    await wrapper.find('[data-testid="record-remark"]').setValue(' 补录说明 ')
    await wrapper.find('form[data-testid="attendance-record-modal"]').trigger('submit')
    await flushPromises()

    expect(mocks.saveAttendanceRecordApi).toHaveBeenLastCalledWith({
      userId: 19401,
      attendanceDate: TODAY,
      status: 'NORMAL',
      checkInTime: `${TODAY}T09:00:00`,
      checkOutTime: `${TODAY}T18:00:00`,
      remark: '补录说明',
    })
    expect(wrapper.find('[data-testid="attendance-record-modal"]').exists()).toBe(false)
    expect(useToast().toasts.value.some((toast) => toast.title === '考勤记录已补录')).toBe(true)
    expect(mocks.listAttendanceRecordsApi.mock.calls.length).toBeGreaterThan(listCallsBefore)
    expect(mocks.listAttendanceRecordsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 1 }),
      expect.anything(),
    )
  })

  it('修正考勤：回填原记录并锁定员工与日期，服务端失败时保留弹窗', async () => {
    mocks.saveAttendanceRecordApi.mockRejectedValueOnce(new ApiError('考勤记录保存冲突', 409, 40900))
    const wrapper = await mountView(MANAGE_PERMISSIONS)

    await wrapper.find('[data-testid="manage-record-edit-601"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="modal-title"]').text()).toBe('修正考勤记录')

    const employee = wrapper.find('[data-testid="record-employee"]')
    const date = wrapper.find('[data-testid="record-date"]')
    expect((employee.element as HTMLSelectElement).value).toBe('19401')
    expect(employee.attributes('disabled')).toBeDefined()
    expect((date.element as HTMLInputElement).value).toBe('2026-12-03')
    expect(date.attributes('disabled')).toBeDefined()
    expect((wrapper.find('[data-testid="record-status"]').element as HTMLSelectElement).value).toBe('LATE')
    expect((wrapper.find('[data-testid="record-check-in"]').element as HTMLInputElement).value).toBe('09:05')
    expect((wrapper.find('[data-testid="record-check-out"]').element as HTMLInputElement).value).toBe('18:30')
    expect((wrapper.find('[data-testid="record-remark"]').element as HTMLTextAreaElement).value).toBe('交通拥堵')

    const listCallsBefore = mocks.listAttendanceRecordsApi.mock.calls.length
    await wrapper.find('form[data-testid="attendance-record-modal"]').trigger('submit')
    await flushPromises()
    expect(mocks.saveAttendanceRecordApi).toHaveBeenCalledWith({
      userId: 19401,
      attendanceDate: '2026-12-03',
      status: 'LATE',
      checkInTime: '2026-12-03T09:05:00',
      checkOutTime: '2026-12-03T18:30:00',
      remark: '交通拥堵',
    })
    expect(wrapper.find('[data-testid="attendance-record-modal"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="record-server-error"]').text()).toContain('考勤记录保存冲突')
    expect(mocks.listAttendanceRecordsApi.mock.calls.length).toBe(listCallsBefore)
  })
})

describe('AttendanceView 年假统计', () => {
  it('同时加载个人年假与全员统计，展示月度使用条、申请明细，并支持分页、筛选与年份切换', async () => {
    const wrapper = await mountView(ANNUAL_PERMISSIONS)
    expect(wrapper.find('[data-testid="attendance-tab-manage"]').exists()).toBe(false)

    await wrapper.find('[data-testid="attendance-tab-annual"]').trigger('click')
    await flushPromises()

    expect(mocks.getMyAnnualLeaveApi).toHaveBeenCalledWith(CURRENT_YEAR, expect.anything())
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR, keyword: undefined, page: 1, size: 8 }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="annual-my-available"]').text()).toBe('5.5 天')
    expect(wrapper.find('[data-testid="annual-my-initialized"]').text()).toBe('额度已初始化')
    expect(wrapper.find('[data-testid="annual-my-status-counts"]').text()).toContain('已通过')
    expect(wrapper.find('[data-testid="annual-my-status-counts"]').text()).toContain('4')

    expect(wrapper.find('[data-testid="annual-bar-3"]').text()).toContain('2.0 天')
    expect(wrapper.find('[data-testid="annual-bar-8"]').text()).toContain('1.5 天')
    const barFill = wrapper.find('[data-testid="annual-bar-8"] .annual-bars__fill')
    expect(barFill.attributes('style')).toContain('width: 75%')
    expect(wrapper.find('[data-testid="annual-bar-3"] .annual-bars__fill').attributes('style')).toContain(
      'width: 100%',
    )

    expect(wrapper.findAll('[data-testid^="annual-application-"]')).toHaveLength(4)
    expect(wrapper.find('[data-testid="annual-application-1"]').text()).toContain('已通过')
    expect(wrapper.find('[data-testid="annual-application-3"]').text()).toContain('已销假')
    expect(wrapper.find('[data-testid="annual-application-3"]').text()).toContain('1.5 天')
    expect(wrapper.find('[data-testid="annual-application-4"]').text()).toContain('已驳回')

    expect(wrapper.find('[data-testid="annual-utilization"]').text()).toBe('23.33%')
    expect(wrapper.find('[data-testid="annual-stats-summary"]').text()).toContain('15.0 天')
    expect(wrapper.find('[data-testid="annual-stat-19401"]').text()).toContain('已初始化')
    expect(wrapper.find('[data-testid="annual-stat-19402"]').text()).toContain('默认额度')
    expect(wrapper.find('[data-testid="annual-stats-total"]').text()).toBe('9 人')

    // 分页
    expect(wrapper.find('[data-testid="annual-pagination-page"]').text()).toBe('1 / 2')
    await wrapper.find('[data-testid="annual-pagination-next"]').trigger('click')
    await flushPromises()
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR, page: 2, size: 8 }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="annual-stat-19401"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="annual-stat-19402"]').exists()).toBe(true)

    // 关键字筛选与重置
    await wrapper.find('[data-testid="annual-keyword"]').setValue(' 乙 ')
    await wrapper
      .find('[data-testid="annual-stats-section"] form.attendance-filter')
      .trigger('submit')
    await flushPromises()
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR, keyword: '乙', page: 1 }),
      expect.anything(),
    )
    await wrapper.find('[data-testid="annual-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR, keyword: undefined, page: 1 }),
      expect.anything(),
    )

    // 年份切换与输入
    await wrapper.find('[data-testid="annual-year-prev"]').trigger('click')
    await flushPromises()
    expect(mocks.getMyAnnualLeaveApi).toHaveBeenLastCalledWith(CURRENT_YEAR - 1, expect.anything())
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR - 1, page: 1 }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="annual-year-label"]').text()).toBe(`${CURRENT_YEAR - 1} 年度`)
    expect((wrapper.find('[data-testid="annual-year-input"]').element as HTMLInputElement).value).toBe(
      String(CURRENT_YEAR - 1),
    )

    await wrapper.find('[data-testid="annual-year-input"]').setValue('2024')
    await flushPromises()
    expect(wrapper.find('[data-testid="annual-year-label"]').text()).toBe('2024 年度')
    expect(mocks.getMyAnnualLeaveApi).toHaveBeenLastCalledWith(2024, expect.anything())
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({ year: 2024, page: 1 }),
      expect.anything(),
    )

    await wrapper.find('[data-testid="annual-year-input"]').setValue('1999')
    await flushPromises()
    expect((wrapper.find('[data-testid="annual-year-input"]').element as HTMLInputElement).value).toBe('2024')
    expect(wrapper.find('[data-testid="annual-year-label"]').text()).toBe('2024 年度')
  })

  it('全员年假统计加载失败可重试，个人年假不受影响', async () => {
    mocks.getAnnualLeaveStatsApi
      .mockRejectedValueOnce(new ApiError('统计服务暂不可用', 500, 50000))
      .mockImplementation(async (query: { page?: number; size?: number } = {}) =>
        annualPageResult([ANNUAL_ROW_A, ANNUAL_ROW_B], query.page ?? 1, query.size ?? 8, 2),
      )
    const wrapper = await mountView(ANNUAL_PERMISSIONS)
    await wrapper.find('[data-testid="attendance-tab-annual"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-testid="annual-my-available"]').text()).toBe('5.5 天')
    expect(wrapper.find('[data-testid="annual-stats-error"]').text()).toContain('统计服务暂不可用')
    expect(wrapper.find('[data-testid="annual-stats-table"]').exists()).toBe(false)

    await wrapper.find('[data-testid="annual-stats-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="annual-stats-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="annual-stats-table"]').exists()).toBe(true)
  })

  it('仅年假统计权限时只加载全员统计并隐藏个人年假', async () => {
    const wrapper = await mountView([ATTENDANCE_PERMISSIONS.annualStats])
    await flushPromises()
    expect(wrapper.find('[data-testid="attendance-tab-mine"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="attendance-tab-annual"]').attributes('aria-selected')).toBe('true')
    expect(mocks.getMyAnnualLeaveApi).not.toHaveBeenCalled()
    expect(mocks.getAnnualLeaveStatsApi).toHaveBeenCalledWith(
      expect.objectContaining({ year: CURRENT_YEAR, page: 1, size: 8 }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="annual-mine-section"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="annual-stats-table"]').exists()).toBe(true)
  })

  it('仅考勤查看权限时可进入年假页签但只加载个人年假', async () => {
    const wrapper = await mountView(LIST_ONLY)
    await wrapper.find('[data-testid="attendance-tab-annual"]').trigger('click')
    await flushPromises()
    expect(mocks.getMyAnnualLeaveApi).toHaveBeenCalledWith(CURRENT_YEAR, expect.anything())
    expect(mocks.getAnnualLeaveStatsApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="annual-mine-section"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="annual-stats-section"]').exists()).toBe(false)
  })
})