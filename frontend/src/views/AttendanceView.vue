<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  AlertTriangle,
  CalendarDays,
  CalendarRange,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  Clock3,
  LogIn,
  LogOut,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldAlert,
} from '@lucide/vue'
import {
  clockInApi,
  clockOutApi,
  getAnnualLeaveStatsApi,
  getMonthlyAttendanceStatsApi,
  getMyAnnualLeaveApi,
  getMyAttendanceApi,
  listAttendanceEmployeesApi,
  listAttendanceRecordsApi,
  saveAttendanceRecordApi,
} from '@/api/attendance'
import type {
  AnnualLeaveMineView,
  AnnualLeaveStatRow,
  AnnualLeaveStatsSummary,
  AttendanceEmployee,
  AttendanceMonthView,
  AttendanceMonthlyStatsView,
  AttendanceRecord,
  AttendanceStatusFilter,
  SaveAttendanceRecordPayload,
} from '@/api/attendance'
import { FluidTabs, GlassSurface, MagneticButton, useToast } from '@/design-system'
import type { FluidTabItem } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import AttendancePagination from '@/components/attendance/AttendancePagination.vue'
import AttendanceRecordModal from '@/components/attendance/AttendanceRecordModal.vue'
import {
  ANNUAL_LEAVE_STATUS_OPTIONS,
  ATTENDANCE_LIMITS,
  ATTENDANCE_PERMISSIONS,
  ATTENDANCE_STATUS_FILTER_OPTIONS,
  annualLeaveBarWidth,
  annualLeaveStatusLabel,
  annualLeaveStatusTone,
  applicationEffectiveDays,
  attendanceRateTone,
  attendanceStatusLabel,
  attendanceStatusTone,
  attendanceSourceLabel,
  currentMonthString,
  displayEmployeeName,
  errorMessageOf,
  formatClock,
  formatDateLabel,
  formatDateTime,
  formatDays,
  formatMinutes,
  formatPercent,
  formatRecordTimes,
  formatRate,
  isAbortError,
  maxMonthlyLeaveDays,
  monthLabel,
  shiftMonth,
  todayDateString,
} from '@/components/attendance/attendance-presenter'

type AttendanceTab = 'mine' | 'manage' | 'annual'

const auth = useAuthStore()
const { push: pushToast } = useToast()

const canList = computed(() => auth.hasPermission(ATTENDANCE_PERMISSIONS.list))
const canClock = computed(() => auth.hasPermission(ATTENDANCE_PERMISSIONS.clock))
const canManage = computed(() => auth.hasPermission(ATTENDANCE_PERMISSIONS.manage))
const canAnnualStats = computed(() => auth.hasPermission(ATTENDANCE_PERMISSIONS.annualStats))

const tabItems = computed<FluidTabItem[]>(() => {
  const items: FluidTabItem[] = []
  if (canList.value) items.push({ value: 'mine', label: '我的考勤', icon: Clock3 })
  if (canManage.value) items.push({ value: 'manage', label: '考勤管理', icon: ClipboardList })
  if (canList.value || canAnnualStats.value) {
    items.push({ value: 'annual', label: '年假统计', icon: CalendarRange })
  }
  return items
})
const activeTab = ref<AttendanceTab>('mine')
let mounted = false

watch(
  tabItems,
  (items) => {
    if (items.length === 0) return
    if (!items.some((item) => item.value === activeTab.value)) {
      activeTab.value = items[0]!.value as AttendanceTab
    }
  },
  { immediate: true },
)

function parseOptionalId(value: string | number | null | undefined): number | undefined {
  const text = String(value ?? '').trim()
  if (!/^\d+$/.test(text)) return undefined
  const numeric = Number(text)
  return numeric > 0 ? numeric : undefined
}

// ---------------------------------------------------------------------------
// 我的考勤
// ---------------------------------------------------------------------------

const today = todayDateString()
const currentMonth = currentMonthString()
const myMonth = ref(currentMonth)
const myData = ref<AttendanceMonthView | null>(null)
const myLoading = ref(false)
const myError = ref('')
const clocking = ref<'in' | 'out' | ''>('')
const clockError = ref('')
let myAbort: AbortController | null = null

async function loadMyMonth(): Promise<void> {
  myAbort?.abort()
  const controller = new AbortController()
  myAbort = controller
  myLoading.value = true
  myError.value = ''
  try {
    const data = await getMyAttendanceApi(myMonth.value, controller.signal)
    if (controller.signal.aborted) return
    myData.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    myError.value = errorMessageOf(error, '加载我的考勤失败，请稍后重试')
    myData.value = null
  } finally {
    if (myAbort === controller) myLoading.value = false
  }
}

function changeMyMonth(offset: number): void {
  const next = shiftMonth(myMonth.value, offset)
  if (next === myMonth.value) return
  myMonth.value = next
  myData.value = null
  clockError.value = ''
  void loadMyMonth()
}

function resetMyMonth(): void {
  if (myMonth.value === currentMonth) return
  myMonth.value = currentMonth
  myData.value = null
  clockError.value = ''
  void loadMyMonth()
}

const todayRecord = computed<AttendanceRecord | null>(() => myData.value?.todayRecord ?? null)
const canClockInNow = computed(
  () =>
    canClock.value &&
    !!myData.value &&
    myData.value.month === currentMonth &&
    !todayRecord.value,
)
const canClockOutNow = computed(
  () =>
    canClock.value &&
    !!myData.value &&
    myData.value.month === currentMonth &&
    !!todayRecord.value &&
    !todayRecord.value.checkOutTime,
)

async function handleClock(type: 'in' | 'out'): Promise<void> {
  if (clocking.value) return
  if (type === 'in' && !canClockInNow.value) return
  if (type === 'out' && !canClockOutNow.value) return
  clocking.value = type
  clockError.value = ''
  try {
    const record = type === 'in' ? await clockInApi() : await clockOutApi()
    pushToast({
      tone: 'success',
      title: type === 'in' ? '上班打卡成功' : '下班打卡成功',
      description: `${record.attendanceDate} · ${formatClock(
        type === 'in' ? record.checkInTime : record.checkOutTime,
      )} · ${attendanceStatusLabel(record.status)}`,
    })
    await loadMyMonth()
  } catch (error) {
    clockError.value = errorMessageOf(error, type === 'in' ? '上班打卡失败' : '下班打卡失败')
  } finally {
    clocking.value = ''
  }
}

// ---------------------------------------------------------------------------
// 考勤管理
// ---------------------------------------------------------------------------

const manageMonth = ref(currentMonth)
const manageDeptId = ref('')
const manageUserId = ref('')
const manageStatus = ref<AttendanceStatusFilter>('ALL')
const manageKeyword = ref('')
const manageRecords = ref<AttendanceRecord[]>([])
const manageTotal = ref(0)
const managePage = ref(1)
const managePageSize = ATTENDANCE_LIMITS.pageSize
const manageLoading = ref(false)
const manageError = ref('')
let manageAbort: AbortController | null = null

const statsData = ref<AttendanceMonthlyStatsView | null>(null)
const statsLoading = ref(false)
const statsError = ref('')
let statsAbort: AbortController | null = null

const employees = ref<AttendanceEmployee[]>([])
const employeesLoading = ref(false)
const employeesError = ref('')
let employeesAbort: AbortController | null = null
let employeesLoaded = false

const manageDepartments = computed(() => {
  const seen = new Map<number, string>()
  for (const employee of employees.value) {
    if (!seen.has(employee.deptId)) seen.set(employee.deptId, employee.deptName)
  }
  return Array.from(seen.entries()).map(([deptId, deptName]) => ({ deptId, deptName }))
})

async function loadEmployees(): Promise<void> {
  employeesAbort?.abort()
  const controller = new AbortController()
  employeesAbort = controller
  employeesLoading.value = true
  employeesError.value = ''
  try {
    const list = await listAttendanceEmployeesApi(undefined, controller.signal)
    if (controller.signal.aborted) return
    employees.value = list ?? []
    employeesLoaded = true
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    employeesError.value = errorMessageOf(error, '加载员工选项失败')
  } finally {
    if (employeesAbort === controller) employeesLoading.value = false
  }
}

function ensureEmployees(): void {
  if (!employeesLoaded && !employeesLoading.value) void loadEmployees()
}

async function loadManageRecords(page: number = managePage.value): Promise<void> {
  manageAbort?.abort()
  const controller = new AbortController()
  manageAbort = controller
  managePage.value = page
  manageLoading.value = true
  manageError.value = ''
  try {
    const data = await listAttendanceRecordsApi(
      {
        month: manageMonth.value || undefined,
        deptId: parseOptionalId(manageDeptId.value),
        userId: parseOptionalId(manageUserId.value),
        status: manageStatus.value,
        keyword: manageKeyword.value.trim() || undefined,
        page,
        size: managePageSize,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    manageRecords.value = data.records ?? []
    manageTotal.value = Number(data.total ?? 0)
    managePage.value = data.page || page
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    manageError.value = errorMessageOf(error, '加载考勤记录失败，请稍后重试')
    manageRecords.value = []
    manageTotal.value = 0
  } finally {
    if (manageAbort === controller) manageLoading.value = false
  }
}

async function loadMonthlyStats(): Promise<void> {
  statsAbort?.abort()
  const controller = new AbortController()
  statsAbort = controller
  statsLoading.value = true
  statsError.value = ''
  try {
    const data = await getMonthlyAttendanceStatsApi(
      manageMonth.value || undefined,
      parseOptionalId(manageDeptId.value),
      controller.signal,
    )
    if (controller.signal.aborted) return
    statsData.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    statsError.value = errorMessageOf(error, '加载月度汇总失败，请稍后重试')
    statsData.value = null
  } finally {
    if (statsAbort === controller) statsLoading.value = false
  }
}

function applyManageFilters(): void {
  void loadManageRecords(1)
  void loadMonthlyStats()
}

function resetManageFilters(): void {
  manageMonth.value = currentMonth
  manageDeptId.value = ''
  manageUserId.value = ''
  manageStatus.value = 'ALL'
  manageKeyword.value = ''
  applyManageFilters()
}

function onManageDeptChange(): void {
  if (manageUserId.value) {
    const selected = employees.value.find(
      (employee) => String(employee.userId) === String(manageUserId.value),
    )
    if (!selected || String(selected.deptId) !== String(manageDeptId.value)) {
      manageUserId.value = ''
    }
  }
}

const recordModalOpen = ref(false)
const recordModalMode = ref<'create' | 'edit'>('create')
const editingRecord = ref<AttendanceRecord | null>(null)
const recordSubmitting = ref(false)
const recordModalError = ref('')

function openCreateRecord(): void {
  recordModalMode.value = 'create'
  editingRecord.value = null
  recordModalError.value = ''
  recordModalOpen.value = true
  ensureEmployees()
}

function openEditRecord(record: AttendanceRecord): void {
  recordModalMode.value = 'edit'
  editingRecord.value = record
  recordModalError.value = ''
  recordModalOpen.value = true
  ensureEmployees()
}

async function handleRecordSubmit(payload: SaveAttendanceRecordPayload): Promise<void> {
  if (recordSubmitting.value) return
  const wasCreate = recordModalMode.value === 'create'
  recordSubmitting.value = true
  recordModalError.value = ''
  try {
    const saved = await saveAttendanceRecordApi(payload)
    recordModalOpen.value = false
    pushToast({
      tone: 'success',
      title: wasCreate ? '考勤记录已补录' : '考勤记录已修正',
      description: `${saved.userName} · ${saved.attendanceDate} · ${attendanceStatusLabel(saved.status)}`,
    })
    await Promise.all([
      loadManageRecords(wasCreate ? 1 : managePage.value),
      loadMonthlyStats(),
    ])
  } catch (error) {
    recordModalError.value = errorMessageOf(error, '保存考勤记录失败，请稍后重试')
  } finally {
    recordSubmitting.value = false
  }
}

// ---------------------------------------------------------------------------
// 年假统计
// ---------------------------------------------------------------------------

const initialYear = new Date().getFullYear()
const annualYear = ref(initialYear)

const myAnnual = ref<AnnualLeaveMineView | null>(null)
const myAnnualLoading = ref(false)
const myAnnualError = ref('')
let myAnnualAbort: AbortController | null = null

const annualKeyword = ref('')
const annualAppliedKeyword = ref('')
const annualRecords = ref<AnnualLeaveStatRow[]>([])
const annualSummary = ref<AnnualLeaveStatsSummary | null>(null)
const annualTotal = ref(0)
const annualPage = ref(1)
const annualPageSize = ATTENDANCE_LIMITS.annualPageSize
const annualLoading = ref(false)
const annualError = ref('')
let annualAbort: AbortController | null = null

const myMonthlyUsage = computed(() => myAnnual.value?.monthlyUsage ?? [])
const myMonthlyMax = computed(() => maxMonthlyLeaveDays(myMonthlyUsage.value))
const myApplications = computed(() => myAnnual.value?.applications ?? [])

async function loadMyAnnual(): Promise<void> {
  myAnnualAbort?.abort()
  const controller = new AbortController()
  myAnnualAbort = controller
  myAnnualLoading.value = true
  myAnnualError.value = ''
  try {
    const data = await getMyAnnualLeaveApi(annualYear.value, controller.signal)
    if (controller.signal.aborted) return
    myAnnual.value = data
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    myAnnualError.value = errorMessageOf(error, '加载我的年假失败，请稍后重试')
    myAnnual.value = null
  } finally {
    if (myAnnualAbort === controller) myAnnualLoading.value = false
  }
}

async function loadAnnualStats(page: number = annualPage.value): Promise<void> {
  annualAbort?.abort()
  const controller = new AbortController()
  annualAbort = controller
  annualPage.value = page
  annualLoading.value = true
  annualError.value = ''
  try {
    const data = await getAnnualLeaveStatsApi(
      {
        year: annualYear.value,
        keyword: annualAppliedKeyword.value || undefined,
        page,
        size: annualPageSize,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    annualSummary.value = data.summary
    annualRecords.value = data.records ?? []
    annualTotal.value = Number(data.total ?? 0)
    annualPage.value = data.page || page
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    annualError.value = errorMessageOf(error, '加载全员年假统计失败，请稍后重试')
    annualSummary.value = null
    annualRecords.value = []
    annualTotal.value = 0
  } finally {
    if (annualAbort === controller) annualLoading.value = false
  }
}

function reloadAnnual(): void {
  if (canList.value) void loadMyAnnual()
  if (canAnnualStats.value) void loadAnnualStats(1)
}

function setAnnualYear(next: number): void {
  if (!Number.isInteger(next) || next < 2000 || next > 2100 || next === annualYear.value) return
  annualYear.value = next
  reloadAnnual()
}

function handleAnnualYearInput(event: Event): void {
  const input = event.target as HTMLInputElement
  const raw = Number(input.value)
  if (!Number.isInteger(raw) || raw < 2000 || raw > 2100) {
    input.value = String(annualYear.value)
    return
  }
  setAnnualYear(raw)
}

function applyAnnualFilters(): void {
  annualAppliedKeyword.value = annualKeyword.value.trim()
  void loadAnnualStats(1)
}

function resetAnnualFilters(): void {
  annualKeyword.value = ''
  annualAppliedKeyword.value = ''
  void loadAnnualStats(1)
}

// ---------------------------------------------------------------------------
// 生命周期
// ---------------------------------------------------------------------------

function loadActiveTab(): void {
  if (activeTab.value === 'mine' && canList.value) {
    void loadMyMonth()
  } else if (activeTab.value === 'manage' && canManage.value) {
    ensureEmployees()
    void loadManageRecords(1)
    void loadMonthlyStats()
  } else if (activeTab.value === 'annual') {
    if (canList.value) void loadMyAnnual()
    if (canAnnualStats.value) void loadAnnualStats(1)
  }
}

watch(activeTab, () => {
  if (mounted) loadActiveTab()
})

onMounted(() => {
  mounted = true
  loadActiveTab()
})

onBeforeUnmount(() => {
  mounted = false
  myAbort?.abort()
  manageAbort?.abort()
  statsAbort?.abort()
  employeesAbort?.abort()
  myAnnualAbort?.abort()
  annualAbort?.abort()
})
</script>

<template>
  <section class="attendance-page" aria-labelledby="attendance-page-title" data-testid="attendance-page">
    <header class="attendance-hero">
      <div class="attendance-hero__intro">
        <span class="attendance-hero__eyebrow">
          <Clock3 :size="15" :stroke-width="1.9" aria-hidden="true" />
          协同办公 · 考勤与年假
        </span>
        <h1 id="attendance-page-title">考勤与年假统计</h1>
        <p>上下班打卡、月度考勤汇总与年假额度统计，管理员可在数据范围内补录或修正考勤记录。</p>
      </div>
      <div class="attendance-hero__chips" aria-label="考勤规则">
        <span><LogIn :size="14" aria-hidden="true" />每日一次上班 / 下班打卡</span>
        <span><Pencil :size="14" aria-hidden="true" />按员工与日期覆盖补录</span>
        <span><CalendarRange :size="14" aria-hidden="true" />年假按年度与数据范围统计</span>
      </div>
    </header>

    <GlassSurface
      v-if="tabItems.length === 0"
      variant="regular"
      radius="card"
      padding="lg"
      data-testid="attendance-no-permission"
    >
      <div class="attendance-empty">
        <ShieldAlert :size="34" :stroke-width="1.6" aria-hidden="true" />
        <h2>暂无可访问的考勤功能</h2>
        <p>当前账号未分配考勤查看、打卡、管理或年假统计权限，请联系管理员在角色权限中授权。</p>
      </div>
    </GlassSurface>

    <FluidTabs
      v-else
      v-model="activeTab"
      :items="tabItems"
      aria-label="考勤功能导航"
      class="attendance-tabs"
    >
      <!-- ================================================================ -->
      <!-- 我的考勤                                                         -->
      <!-- ================================================================ -->
      <template #panel-mine>
        <div class="attendance-panel" data-testid="attendance-panel-mine">
          <GlassSurface
            variant="regular"
            radius="card"
            padding="md"
            class="attendance-clock-card"
            data-testid="attendance-clock-card"
          >
            <div class="attendance-clock-card__main">
              <div class="attendance-clock-card__intro">
                <span class="attendance-section__eyebrow">
                  <Clock3 :size="14" :stroke-width="1.9" aria-hidden="true" />
                  今日打卡
                </span>
                <h2>{{ formatDateLabel(today) }}</h2>
                <p v-if="myLoading && !myData">正在加载今日考勤状态…</p>
                <p v-else-if="!myData">加载考勤后可进行今日打卡。</p>
                <p v-else-if="myData.month !== currentMonth" data-testid="clock-readonly-hint">
                  当前正在查看 {{ monthLabel(myData.month) }}，切换回本月后可打卡。
                </p>
                <p v-else-if="!todayRecord" data-testid="clock-today-status">
                  尚未打卡上班，点击“上班打卡”开始今天的工作。
                </p>
                <p v-else data-testid="clock-today-status">
                  上班 {{ formatClock(todayRecord.checkInTime) }}
                  <template v-if="todayRecord.checkOutTime">
                    · 下班 {{ formatClock(todayRecord.checkOutTime) }}
                  </template>
                  · 状态 {{ attendanceStatusLabel(todayRecord.status) }}
                </p>
              </div>
              <div class="attendance-clock-card__actions">
                <MagneticButton
                  data-testid="clock-in-button"
                  :disabled="!canClockInNow"
                  :loading="clocking === 'in'"
                  @click="handleClock('in')"
                >
                  <LogIn :size="16" :stroke-width="1.9" aria-hidden="true" />
                  上班打卡
                </MagneticButton>
                <MagneticButton
                  variant="secondary"
                  data-testid="clock-out-button"
                  :disabled="!canClockOutNow"
                  :loading="clocking === 'out'"
                  @click="handleClock('out')"
                >
                  <LogOut :size="16" :stroke-width="1.9" aria-hidden="true" />
                  下班打卡
                </MagneticButton>
              </div>
            </div>
            <p v-if="!canClock" class="attendance-hint" data-testid="clock-no-permission">
              当前账号没有打卡权限，仅可查看考勤记录。
            </p>
            <div v-if="clockError" class="attendance-alert" role="alert" data-testid="clock-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ clockError }}</span>
            </div>
          </GlassSurface>

          <GlassSurface variant="regular" radius="card" padding="md" class="attendance-section">
            <header class="attendance-section__head">
              <div>
                <h2>我的月度考勤</h2>
                <p v-if="myData">
                  {{ myData.userName }}
                  <template v-if="myData.deptName"> · {{ myData.deptName }}</template>
                  · {{ monthLabel(myData.month) }}
                </p>
                <p v-else>{{ monthLabel(myMonth) }} · 查看每日打卡与月度汇总</p>
              </div>
              <div class="attendance-month-nav">
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :icon-only="true"
                  aria-label="上个月"
                  data-testid="my-month-prev"
                  @click="changeMyMonth(-1)"
                >
                  <ChevronLeft :size="16" :stroke-width="1.9" aria-hidden="true" />
                </MagneticButton>
                <span class="attendance-month-nav__label" data-testid="my-month-label">
                  {{ monthLabel(myMonth) }}
                </span>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :icon-only="true"
                  aria-label="下个月"
                  data-testid="my-month-next"
                  @click="changeMyMonth(1)"
                >
                  <ChevronRight :size="16" :stroke-width="1.9" aria-hidden="true" />
                </MagneticButton>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  data-testid="my-month-current"
                  :disabled="myMonth === currentMonth"
                  @click="resetMyMonth"
                >
                  回到本月
                </MagneticButton>
              </div>
            </header>

            <div v-if="myError" class="attendance-alert" role="alert" data-testid="my-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ myError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="my-retry"
                @click="loadMyMonth"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div
              v-if="myLoading && !myData"
              class="attendance-skeleton"
              aria-busy="true"
              data-testid="my-loading"
            >
              <span />
              <span />
              <span />
            </div>
          </GlassSurface>

          <template v-if="myData && !myError">
            <div class="attendance-stat-grid" data-testid="my-summary-grid">
              <article class="attendance-stat attendance-stat--hero">
                <span class="attendance-stat__label">出勤率</span>
                <strong
                  class="attendance-stat__value"
                  :class="`attendance-stat__value--${attendanceRateTone(myData.summary.attendanceRate)}`"
                  data-testid="my-attendance-rate"
                >
                  {{ formatPercent(myData.summary.attendanceRate) }}
                </strong>
                <span class="attendance-stat__hint">
                  已出勤 {{ myData.summary.presentDays }} / 应出勤 {{ myData.summary.totalExpectedDays }} 天
                </span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">应出勤工作日</span>
                <strong class="attendance-stat__value">{{ myData.summary.requiredWorkdays }} 天</strong>
                <span class="attendance-stat__hint">按周一至周五计算</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">缺勤</span>
                <strong class="attendance-stat__value attendance-stat__value--danger">
                  {{ myData.summary.missingDays }} 天
                </strong>
                <span class="attendance-stat__hint">未记录工作日 {{ myData.summary.missingDays }} 天</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">迟到 / 早退</span>
                <strong class="attendance-stat__value attendance-stat__value--warn">
                  {{ myData.summary.lateOccurrences }} / {{ myData.summary.earlyLeaveOccurrences }} 次
                </strong>
                <span class="attendance-stat__hint">按打卡记录统计</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">工作时长</span>
                <strong class="attendance-stat__value">{{ formatMinutes(myData.summary.workMinutes) }}</strong>
                <span class="attendance-stat__hint">已有 {{ myData.summary.recordDays }} 条考勤记录</span>
              </article>
            </div>

            <GlassSurface
              variant="regular"
              radius="card"
              padding="md"
              class="attendance-section"
              data-testid="my-records-section"
            >
              <header class="attendance-section__head">
                <div>
                  <h2>每日考勤记录</h2>
                  <p>按日期查看打卡时间、考勤状态与来源。</p>
                </div>
                <span class="attendance-section__count" data-testid="my-record-count">
                  {{ myData.records.length }} 条
                </span>
              </header>

              <div
                v-if="myData.records.length === 0"
                class="attendance-empty attendance-empty--inline"
                data-testid="my-records-empty"
              >
                <CalendarDays :size="28" :stroke-width="1.6" aria-hidden="true" />
                <h3>本月暂无考勤记录</h3>
                <p>完成上下班打卡，或等待管理员补录后在此查看。</p>
              </div>

              <div v-else class="attendance-table-wrap">
                <table class="attendance-table" data-testid="my-records-table">
                  <thead>
                    <tr>
                      <th>日期</th>
                      <th>状态</th>
                      <th>上下班时间</th>
                      <th>迟到 / 早退</th>
                      <th>工作时长</th>
                      <th>来源</th>
                      <th>备注</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr
                      v-for="record in myData.records"
                      :key="record.id"
                      :data-testid="`my-record-${record.attendanceDate}`"
                    >
                      <td>{{ formatDateLabel(record.attendanceDate) }}</td>
                      <td>
                        <span class="attendance-badge" :class="`attendance-badge--${attendanceStatusTone(record.status)}`">
                          {{ attendanceStatusLabel(record.status) }}
                        </span>
                      </td>
                      <td class="attendance-table__mono">
                        {{ formatRecordTimes(record.checkInTime, record.checkOutTime) }}
                      </td>
                      <td>
                        {{ record.lateMinutes }} / {{ record.earlyLeaveMinutes }} 分钟
                      </td>
                      <td>{{ formatMinutes(record.workMinutes) }}</td>
                      <td>{{ attendanceSourceLabel(record.source) }}</td>
                      <td>{{ record.remark || '—' }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </GlassSurface>
          </template>
        </div>
      </template>

      <!-- ================================================================ -->
      <!-- 考勤管理                                                         -->
      <!-- ================================================================ -->
      <template #panel-manage>
        <div class="attendance-panel" data-testid="attendance-panel-manage">
          <GlassSurface variant="regular" radius="card" padding="md" class="attendance-section">
            <form class="attendance-filter" @submit.prevent="applyManageFilters">
              <div class="attendance-filter__field">
                <label for="attendance-manage-month">月份</label>
                <input
                  id="attendance-manage-month"
                  v-model="manageMonth"
                  type="month"
                  min="2000-01"
                  max="2100-12"
                  class="attendance-filter__input"
                  data-testid="manage-month"
                />
              </div>
              <div class="attendance-filter__field">
                <label for="attendance-manage-dept">部门</label>
                <select
                  id="attendance-manage-dept"
                  v-model="manageDeptId"
                  class="attendance-filter__input"
                  data-testid="manage-dept"
                  @change="onManageDeptChange"
                >
                  <option value="">全部部门</option>
                  <option
                    v-for="dept in manageDepartments"
                    :key="dept.deptId"
                    :value="String(dept.deptId)"
                  >
                    {{ dept.deptName }}
                  </option>
                </select>
              </div>
              <div class="attendance-filter__field">
                <label for="attendance-manage-employee">员工</label>
                <select
                  id="attendance-manage-employee"
                  v-model="manageUserId"
                  class="attendance-filter__input"
                  data-testid="manage-employee"
                  :disabled="employeesLoading && employees.length === 0"
                >
                  <option value="">全部员工</option>
                  <option
                    v-for="employee in employees"
                    :key="employee.userId"
                    :value="String(employee.userId)"
                  >
                    {{ displayEmployeeName(employee) }}
                  </option>
                </select>
              </div>
              <div class="attendance-filter__field">
                <label for="attendance-manage-status">状态</label>
                <select
                  id="attendance-manage-status"
                  v-model="manageStatus"
                  class="attendance-filter__input"
                  data-testid="manage-status"
                >
                  <option
                    v-for="item in ATTENDANCE_STATUS_FILTER_OPTIONS"
                    :key="item.value"
                    :value="item.value"
                  >
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="attendance-filter__field attendance-filter__field--grow">
                <label for="attendance-manage-keyword">关键词</label>
                <input
                  id="attendance-manage-keyword"
                  v-model="manageKeyword"
                  type="search"
                  :maxlength="ATTENDANCE_LIMITS.keyword"
                  class="attendance-filter__input"
                  placeholder="姓名 / 账号 / 备注"
                  data-testid="manage-keyword"
                />
              </div>
              <div class="attendance-filter__actions">
                <MagneticButton type="submit" size="sm" data-testid="manage-search">
                  <Search :size="15" :stroke-width="1.9" aria-hidden="true" />
                  查询
                </MagneticButton>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  data-testid="manage-reset"
                  @click="resetManageFilters"
                >
                  <RotateCcw :size="15" :stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>

            <div
              v-if="employeesError"
              class="attendance-alert attendance-alert--soft"
              role="alert"
              data-testid="manage-employees-error"
            >
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ employeesError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="manage-employees-retry"
                @click="loadEmployees"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>
          </GlassSurface>

          <GlassSurface
            variant="regular"
            radius="card"
            padding="md"
            class="attendance-section"
            data-testid="manage-stats-section"
          >
            <header class="attendance-section__head">
              <div>
                <h2>月度汇总</h2>
                <p>{{ monthLabel(manageMonth) }} · 应出勤按周一至周五计算，出勤率按已出勤人天 / 应出勤人天计算。</p>
              </div>
              <MagneticButton size="sm" data-testid="record-create" @click="openCreateRecord">
                <Plus :size="15" :stroke-width="1.9" aria-hidden="true" />
                补录考勤
              </MagneticButton>
            </header>

            <div v-if="statsError" class="attendance-alert" role="alert" data-testid="manage-stats-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ statsError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="manage-stats-retry"
                @click="loadMonthlyStats"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div
              v-else-if="statsData"
              class="attendance-stat-grid"
              data-testid="manage-stats-grid"
            >
              <article class="attendance-stat attendance-stat--hero">
                <span class="attendance-stat__label">出勤率</span>
                <strong
                  class="attendance-stat__value"
                  :class="`attendance-stat__value--${attendanceRateTone(statsData.summary.attendanceRate)}`"
                  data-testid="manage-attendance-rate"
                >
                  {{ formatPercent(statsData.summary.attendanceRate) }}
                </strong>
                <span class="attendance-stat__hint">
                  {{ formatRate(statsData.summary.presentDays) }} / {{ formatRate(statsData.summary.totalExpectedDays) }} 人天
                </span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">应出勤工作日</span>
                <strong class="attendance-stat__value">{{ statsData.requiredWorkdays }} 天</strong>
                <span class="attendance-stat__hint">统计人数 {{ statsData.summary.employeeCount }} 人</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">应出勤人天</span>
                <strong class="attendance-stat__value">{{ statsData.summary.totalExpectedDays }} 人天</strong>
                <span class="attendance-stat__hint">已记录 {{ statsData.summary.recordDays }} 人天</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">已出勤</span>
                <strong class="attendance-stat__value attendance-stat__value--good">
                  {{ statsData.summary.presentDays }} 人天
                </strong>
                <span class="attendance-stat__hint">
                  正常 {{ statsData.summary.normalDays }} · 迟到 {{ statsData.summary.lateDays }} · 早退 {{ statsData.summary.earlyLeaveDays }}
                </span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">缺勤</span>
                <strong class="attendance-stat__value attendance-stat__value--danger">
                  {{ statsData.summary.missingDays }} 人天
                </strong>
                <span class="attendance-stat__hint">请假 {{ statsData.summary.leaveDays }} 人天</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">出差 / 外勤</span>
                <strong class="attendance-stat__value">
                  {{ statsData.summary.businessTripDays }} / {{ statsData.summary.fieldDays }} 天
                </strong>
                <span class="attendance-stat__hint">休息 {{ statsData.summary.restDays }} 天</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">迟到 / 早退</span>
                <strong class="attendance-stat__value attendance-stat__value--warn">
                  {{ statsData.summary.lateOccurrences }} / {{ statsData.summary.earlyLeaveOccurrences }} 次
                </strong>
                <span class="attendance-stat__hint">按记录晚于 / 早于阈值统计</span>
              </article>
              <article class="attendance-stat">
                <span class="attendance-stat__label">工作时长</span>
                <strong class="attendance-stat__value">{{ formatMinutes(statsData.summary.workMinutes) }}</strong>
                <span class="attendance-stat__hint">仅统计有上下班时间的记录</span>
              </article>
            </div>

            <div
              v-else-if="statsLoading"
              class="attendance-skeleton"
              aria-busy="true"
              data-testid="manage-stats-loading"
            >
              <span />
              <span />
              <span />
            </div>
          </GlassSurface>

          <GlassSurface
            variant="regular"
            radius="card"
            padding="md"
            class="attendance-section"
            data-testid="manage-records-section"
          >
            <header class="attendance-section__head">
              <div>
                <h2>考勤记录</h2>
                <p>按数据范围展示员工考勤；管理员可修正任意记录，保存后来源记为补录。</p>
              </div>
              <span class="attendance-section__count" data-testid="manage-record-total">
                {{ manageTotal }} 条
              </span>
            </header>

            <div v-if="manageError" class="attendance-alert" role="alert" data-testid="manage-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ manageError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="manage-retry"
                @click="loadManageRecords(managePage)"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div
              v-if="manageLoading"
              class="attendance-skeleton"
              aria-busy="true"
              data-testid="manage-loading"
            >
              <span />
              <span />
              <span />
            </div>

            <div
              v-else-if="!manageError && manageRecords.length === 0"
              class="attendance-empty attendance-empty--inline"
              data-testid="manage-empty"
            >
              <CalendarDays :size="28" :stroke-width="1.6" aria-hidden="true" />
              <h3>暂无考勤记录</h3>
              <p>当前筛选条件下没有记录，可调整筛选或点击“补录考勤”。</p>
            </div>

            <div v-else-if="!manageError" class="attendance-table-wrap">
              <table class="attendance-table" data-testid="manage-records-table">
                <thead>
                  <tr>
                    <th>日期</th>
                    <th>员工</th>
                    <th>部门</th>
                    <th>状态</th>
                    <th>上下班时间</th>
                    <th>迟到 / 早退</th>
                    <th>工作时长</th>
                    <th>来源</th>
                    <th>备注</th>
                    <th>操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="record in manageRecords"
                    :key="record.id"
                    :data-testid="`manage-record-${record.id}`"
                  >
                    <td>{{ record.attendanceDate }}</td>
                    <td>
                      <strong>{{ record.userName }}</strong>
                    </td>
                    <td>{{ record.deptName || '—' }}</td>
                    <td>
                      <span class="attendance-badge" :class="`attendance-badge--${attendanceStatusTone(record.status)}`">
                        {{ attendanceStatusLabel(record.status) }}
                      </span>
                    </td>
                    <td class="attendance-table__mono">
                      {{ formatRecordTimes(record.checkInTime, record.checkOutTime) }}
                    </td>
                    <td>{{ record.lateMinutes }} / {{ record.earlyLeaveMinutes }} 分钟</td>
                    <td>{{ formatMinutes(record.workMinutes) }}</td>
                    <td>{{ attendanceSourceLabel(record.source) }}</td>
                    <td>{{ record.remark || '—' }}</td>
                    <td>
                      <MagneticButton
                        variant="ghost"
                        size="sm"
                        :magnetic="false"
                        :data-testid="`manage-record-edit-${record.id}`"
                        @click="openEditRecord(record)"
                      >
                        <Pencil :size="14" :stroke-width="1.9" aria-hidden="true" />
                        修正
                      </MagneticButton>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <AttendancePagination
              v-if="!manageError && manageTotal > 0"
              :page="managePage"
              :total="manageTotal"
              :size="managePageSize"
              test-id-prefix="manage-pagination"
              :disabled="manageLoading"
              aria-label="考勤记录分页"
              @change="loadManageRecords"
            />
          </GlassSurface>

          <AttendanceRecordModal
            v-model:open="recordModalOpen"
            :mode="recordModalMode"
            :employees="employees"
            :initial="editingRecord"
            :submitting="recordSubmitting"
            :error="recordModalError"
            @submit="handleRecordSubmit"
          />
        </div>
      </template>

      <!-- ================================================================ -->
      <!-- 年假统计                                                         -->
      <!-- ================================================================ -->
      <template #panel-annual>
        <div class="attendance-panel" data-testid="attendance-panel-annual">
          <GlassSurface variant="regular" radius="card" padding="md" class="attendance-section">
            <header class="attendance-toolbar__head">
              <div>
                <h2>年假与年度统计</h2>
                <p>个人年假余额、月度使用与全员年假汇总；已销假申请按扣除销假天数后的有效天数计入使用。</p>
              </div>
              <div class="attendance-month-nav">
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :icon-only="true"
                  aria-label="上一年"
                  data-testid="annual-year-prev"
                  :disabled="annualYear <= 2000"
                  @click="setAnnualYear(annualYear - 1)"
                >
                  <ChevronLeft :size="16" :stroke-width="1.9" aria-hidden="true" />
                </MagneticButton>
                <label class="attendance-year-field">
                  <span class="attendance-visually-hidden">统计年份</span>
                  <input
                    type="number"
                    min="2000"
                    max="2100"
                    step="1"
                    class="attendance-filter__input attendance-year-field__input"
                    :value="annualYear"
                    data-testid="annual-year-input"
                    @change="handleAnnualYearInput"
                  />
                </label>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :icon-only="true"
                  aria-label="下一年"
                  data-testid="annual-year-next"
                  :disabled="annualYear >= 2100"
                  @click="setAnnualYear(annualYear + 1)"
                >
                  <ChevronRight :size="16" :stroke-width="1.9" aria-hidden="true" />
                </MagneticButton>
                <span class="attendance-month-nav__label" data-testid="annual-year-label">
                  {{ annualYear }} 年度
                </span>
              </div>
            </header>
          </GlassSurface>

          <!-- 我的年假 -->
          <GlassSurface
            v-if="canList"
            variant="regular"
            radius="card"
            padding="md"
            class="attendance-section"
            data-testid="annual-mine-section"
          >
            <header class="attendance-section__head">
              <div>
                <h2>我的年假</h2>
                <p v-if="myAnnual">
                  {{ myAnnual.userName }}
                  <template v-if="myAnnual.deptName"> · {{ myAnnual.deptName }}</template>
                  · {{ myAnnual.year }} 年度年假额度与申请记录
                </p>
                <p v-else>{{ annualYear }} 年度年假额度与申请记录</p>
              </div>
              <span
                v-if="myAnnual"
                class="attendance-badge"
                :class="myAnnual.initialized ? 'attendance-badge--normal' : 'attendance-badge--rest'"
                data-testid="annual-my-initialized"
              >
                {{ myAnnual.initialized ? '额度已初始化' : '默认额度（未初始化）' }}
              </span>
            </header>

            <div v-if="myAnnualError" class="attendance-alert" role="alert" data-testid="annual-my-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ myAnnualError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="annual-my-retry"
                @click="loadMyAnnual"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div
              v-if="myAnnualLoading && !myAnnual"
              class="attendance-skeleton"
              aria-busy="true"
              data-testid="annual-my-loading"
            >
              <span />
              <span />
              <span />
            </div>

            <template v-else-if="myAnnual && !myAnnualError">
              <div class="annual-balance-grid">
                <article class="annual-balance-hero">
                  <span class="annual-balance-hero__label">可用年假</span>
                  <strong class="annual-balance-hero__value" data-testid="annual-my-available">
                    {{ formatDays(myAnnual.availableDays) }}
                  </strong>
                  <span class="annual-balance-hero__hint">
                    年度总额度 {{ formatDays(myAnnual.totalDays) }} · 已使用 {{ formatDays(myAnnual.usedDays) }} · 冻结中 {{ formatDays(myAnnual.frozenDays) }}
                  </span>
                </article>
                <div class="annual-balance-mini-grid">
                  <article class="attendance-stat">
                    <span class="attendance-stat__label">年度总额度</span>
                    <strong class="attendance-stat__value">{{ formatDays(myAnnual.totalDays) }}</strong>
                  </article>
                  <article class="attendance-stat">
                    <span class="attendance-stat__label">已使用</span>
                    <strong class="attendance-stat__value">{{ formatDays(myAnnual.usedDays) }}</strong>
                  </article>
                  <article class="attendance-stat">
                    <span class="attendance-stat__label">冻结中</span>
                    <strong class="attendance-stat__value attendance-stat__value--warn">
                      {{ formatDays(myAnnual.frozenDays) }}
                    </strong>
                  </article>
                  <article class="attendance-stat">
                    <span class="attendance-stat__label">年假申请</span>
                    <strong class="attendance-stat__value">{{ myAnnual.applicationCount }} 条</strong>
                    <span class="attendance-stat__hint">
                      已通过 {{ myAnnual.approvedCount }} · 审批中 {{ myAnnual.runningCount }}
                    </span>
                  </article>
                </div>
              </div>

              <div class="annual-chip-row" data-testid="annual-my-status-counts">
                <span class="annual-chip">
                  <span class="attendance-badge">全部申请</span>
                  <strong>{{ myAnnual.applicationCount }}</strong>
                </span>
                <span v-for="item in ANNUAL_LEAVE_STATUS_OPTIONS" :key="item.value" class="annual-chip">
                  <span class="attendance-badge" :class="`attendance-badge--leave-${annualLeaveStatusTone(item.value)}`">
                    {{ item.label }}
                  </span>
                  <strong>
                    {{
                      item.value === 'RUNNING'
                        ? myAnnual.runningCount
                        : item.value === 'APPROVED'
                          ? myAnnual.approvedCount
                          : item.value === 'REJECTED'
                            ? myAnnual.rejectedCount
                            : item.value === 'WITHDRAWN'
                              ? myAnnual.withdrawnCount
                              : myAnnual.closedCount
                    }}
                  </strong>
                </span>
              </div>

              <section class="annual-bars" aria-labelledby="annual-bars-title" data-testid="annual-my-bars">
                <h3 id="annual-bars-title">月度使用（天）</h3>
                <div
                  v-for="item in myMonthlyUsage"
                  :key="item.month"
                  class="annual-bars__row"
                  :data-testid="`annual-bar-${item.month}`"
                >
                  <span class="annual-bars__label">{{ item.month }} 月</span>
                  <div class="annual-bars__track" aria-hidden="true">
                    <span
                      class="annual-bars__fill"
                      :style="{ width: annualLeaveBarWidth(item.days, myMonthlyMax) }"
                    />
                  </div>
                  <span class="annual-bars__value">{{ formatDays(item.days) }}</span>
                </div>
              </section>

              <section aria-labelledby="annual-apps-title">
                <h3 id="annual-apps-title" class="attendance-subtitle">年假申请明细</h3>
                <div
                  v-if="myApplications.length === 0"
                  class="attendance-empty attendance-empty--inline"
                  data-testid="annual-my-applications-empty"
                >
                  <CalendarRange :size="26" :stroke-width="1.6" aria-hidden="true" />
                  <p>{{ annualYear }} 年度暂无年假申请记录。</p>
                </div>
                <div v-else class="attendance-table-wrap">
                  <table class="attendance-table" data-testid="annual-my-applications">
                    <thead>
                      <tr>
                        <th>申请编号</th>
                        <th>起止日期</th>
                        <th>申请天数</th>
                        <th>已销假</th>
                        <th>计入使用</th>
                        <th>状态</th>
                        <th>提交时间</th>
                      </tr>
                    </thead>
                    <tbody>
                      <tr
                        v-for="item in myApplications"
                        :key="item.id"
                        :data-testid="`annual-application-${item.id}`"
                      >
                        <td class="attendance-table__mono">{{ item.applyNo }}</td>
                        <td>{{ item.startDate }} 至 {{ item.endDate }}</td>
                        <td>{{ formatDays(item.totalDays) }}</td>
                        <td>{{ formatDays(item.cancelledDays) }}</td>
                        <td>{{ formatDays(applicationEffectiveDays(item)) }}</td>
                        <td>
                          <span class="attendance-badge" :class="`attendance-badge--leave-${annualLeaveStatusTone(item.status)}`">
                            {{ annualLeaveStatusLabel(item.status) }}
                          </span>
                        </td>
                        <td>{{ formatDateTime(item.createdAt) }}</td>
                      </tr>
                    </tbody>
                  </table>
                </div>
              </section>
            </template>
          </GlassSurface>

          <!-- 全员年假统计 -->
          <GlassSurface
            v-if="canAnnualStats"
            variant="regular"
            radius="card"
            padding="md"
            class="attendance-section"
            data-testid="annual-stats-section"
          >
            <header class="attendance-section__head">
              <div>
                <h2>全员年假统计</h2>
                <p>按数据范围汇总启用员工的年度年假额度与申请情况；未初始化额度的员工按默认额度展示。</p>
              </div>
              <span class="attendance-section__count" data-testid="annual-stats-total">
                {{ annualTotal }} 人
              </span>
            </header>

            <form class="attendance-filter" @submit.prevent="applyAnnualFilters">
              <div class="attendance-filter__field attendance-filter__field--grow">
                <label for="attendance-annual-keyword">员工关键词</label>
                <input
                  id="attendance-annual-keyword"
                  v-model="annualKeyword"
                  type="search"
                  :maxlength="ATTENDANCE_LIMITS.keyword"
                  class="attendance-filter__input"
                  placeholder="姓名 / 账号"
                  data-testid="annual-keyword"
                />
              </div>
              <div class="attendance-filter__actions">
                <MagneticButton type="submit" size="sm" data-testid="annual-search">
                  <Search :size="15" :stroke-width="1.9" aria-hidden="true" />
                  查询
                </MagneticButton>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  data-testid="annual-reset"
                  @click="resetAnnualFilters"
                >
                  <RotateCcw :size="15" :stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>

            <div v-if="annualError" class="attendance-alert" role="alert" data-testid="annual-stats-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ annualError }}</span>
              <MagneticButton
                variant="secondary"
                size="sm"
                data-testid="annual-stats-retry"
                @click="loadAnnualStats(annualPage)"
              >
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div
              v-if="annualLoading"
              class="attendance-skeleton"
              aria-busy="true"
              data-testid="annual-stats-loading"
            >
              <span />
              <span />
              <span />
            </div>

            <template v-else-if="!annualError && annualSummary">
              <div class="attendance-stat-grid" data-testid="annual-stats-summary">
                <article class="attendance-stat attendance-stat--hero">
                  <span class="attendance-stat__label">年假使用率</span>
                  <strong class="attendance-stat__value" data-testid="annual-utilization">
                    {{ formatPercent(annualSummary.utilizationRate) }}
                  </strong>
                  <span class="attendance-stat__hint">
                    已使用 {{ formatDays(annualSummary.usedDays) }} / 总额度 {{ formatDays(annualSummary.totalDays) }}
                  </span>
                </article>
                <article class="attendance-stat">
                  <span class="attendance-stat__label">统计员工</span>
                  <strong class="attendance-stat__value">{{ annualSummary.employeeCount }} 人</strong>
                  <span class="attendance-stat__hint">已初始化 {{ annualSummary.initializedCount }} 人</span>
                </article>
                <article class="attendance-stat">
                  <span class="attendance-stat__label">年度总额度</span>
                  <strong class="attendance-stat__value">{{ formatDays(annualSummary.totalDays) }}</strong>
                  <span class="attendance-stat__hint">包含默认额度员工</span>
                </article>
                <article class="attendance-stat">
                  <span class="attendance-stat__label">冻结中</span>
                  <strong class="attendance-stat__value attendance-stat__value--warn">
                    {{ formatDays(annualSummary.frozenDays) }}
                  </strong>
                  <span class="attendance-stat__hint">审批中申请占用</span>
                </article>
                <article class="attendance-stat">
                  <span class="attendance-stat__label">可用年假</span>
                  <strong class="attendance-stat__value attendance-stat__value--good">
                    {{ formatDays(annualSummary.availableDays) }}
                  </strong>
                  <span class="attendance-stat__hint">总额度 − 已使用 − 冻结</span>
                </article>
              </div>

              <div
                v-if="annualRecords.length === 0"
                class="attendance-empty attendance-empty--inline"
                data-testid="annual-stats-empty"
              >
                <CalendarRange :size="28" :stroke-width="1.6" aria-hidden="true" />
                <h3>暂无员工年假数据</h3>
                <p>当前年份与筛选条件下没有可统计的员工。</p>
              </div>

              <div v-else class="attendance-table-wrap">
                <table class="attendance-table" data-testid="annual-stats-table">
                  <thead>
                    <tr>
                      <th>员工</th>
                      <th>部门</th>
                      <th>年度额度</th>
                      <th>已使用</th>
                      <th>冻结中</th>
                      <th>可用</th>
                      <th>额度状态</th>
                      <th>年假申请</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr
                      v-for="row in annualRecords"
                      :key="row.userId"
                      :data-testid="`annual-stat-${row.userId}`"
                    >
                      <td>
                        <strong>{{ row.realName }}</strong>
                        <span class="attendance-table__sub">@{{ row.username }}</span>
                      </td>
                      <td>{{ row.deptName }}</td>
                      <td>{{ formatDays(row.totalDays) }}</td>
                      <td>{{ formatDays(row.usedDays) }}</td>
                      <td>{{ formatDays(row.frozenDays) }}</td>
                      <td>{{ formatDays(row.availableDays) }}</td>
                      <td>
                        <span
                          class="attendance-badge"
                          :class="row.initialized ? 'attendance-badge--normal' : 'attendance-badge--rest'"
                        >
                          {{ row.initialized ? '已初始化' : '默认额度' }}
                        </span>
                      </td>
                      <td>
                        {{ row.annualApplicationCount }} 条
                        <span class="attendance-table__sub">
                          审批中 {{ row.runningCount }} · 已通过 {{ row.approvedCount }} · 已销假 {{ row.closedCount }}
                        </span>
                      </td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <AttendancePagination
                v-if="annualTotal > 0"
                :page="annualPage"
                :total="annualTotal"
                :size="annualPageSize"
                test-id-prefix="annual-pagination"
                :disabled="annualLoading"
                aria-label="全员年假统计分页"
                @change="loadAnnualStats"
              />
            </template>
          </GlassSurface>
        </div>
      </template>
    </FluidTabs>
  </section>
</template>

<style scoped>
.attendance-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.attendance-hero {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--space-4);
}

.attendance-hero__intro {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  max-width: 680px;
}

.attendance-hero__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  align-self: flex-start;
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.03em;
}

.attendance-hero h1 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: -0.02em;
}

.attendance-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.attendance-hero__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.attendance-hero__chips span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-card);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
}

.attendance-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.attendance-section {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.attendance-section__head,
.attendance-toolbar__head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.attendance-section__head h2,
.attendance-toolbar__head h2,
.attendance-clock-card__intro h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.01em;
}

.attendance-section__head p,
.attendance-toolbar__head p,
.attendance-clock-card__intro p {
  margin: var(--space-1) 0 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.attendance-section__count {
  display: inline-flex;
  align-items: center;
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.attendance-section__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  align-self: flex-start;
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
}

/* 今日打卡 */
.attendance-clock-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.attendance-clock-card__main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
}

.attendance-clock-card__intro {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
  flex: 1 1 320px;
}

.attendance-clock-card__actions {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.attendance-hint {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

/* 月份 / 年份导航 */
.attendance-month-nav {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-1);
}

.attendance-month-nav__label {
  min-width: 96px;
  text-align: center;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.attendance-year-field {
  display: inline-flex;
}

.attendance-year-field__input {
  width: 84px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.attendance-visually-hidden {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: -1px;
  padding: 0;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

/* 筛选栏 */
.attendance-filter {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--space-3);
}

.attendance-filter__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 140px;
  flex: 0 1 170px;
}

.attendance-filter__field--grow {
  flex: 1 1 220px;
}

.attendance-filter__field label {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.attendance-filter__input {
  width: 100%;
  padding: var(--space-2) var(--space-3);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  outline: none;
}

.attendance-filter__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.attendance-filter__input:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.attendance-filter__actions {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
}

/* 统计卡片 */
.attendance-stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: var(--space-3);
}

.attendance-stat {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
  min-width: 0;
}

.attendance-stat--hero {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
}

.attendance-stat__label {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.attendance-stat__value {
  color: var(--text-primary);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: -0.01em;
  font-variant-numeric: tabular-nums;
}

.attendance-stat__value--good {
  color: var(--success-ink);
}

.attendance-stat__value--warn {
  color: var(--warning-ink);
}

.attendance-stat__value--danger {
  color: var(--danger-ink);
}

.attendance-stat__hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-snug);
}

/* 表格 */
.attendance-table-wrap {
  overflow-x: auto;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.attendance-table {
  width: 100%;
  border-collapse: collapse;
  font-size: var(--font-size-sm);
}

.attendance-table th {
  padding: var(--space-3);
  text-align: left;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
  border-bottom: 1px solid var(--border-subtle);
}

.attendance-table td {
  padding: var(--space-3);
  color: var(--text-secondary);
  vertical-align: middle;
  border-bottom: 1px solid var(--border-subtle);
  white-space: nowrap;
}

.attendance-table tbody tr:last-child td {
  border-bottom: none;
}

.attendance-table td strong {
  color: var(--text-primary);
  font-weight: var(--font-weight-semibold);
}

.attendance-table__mono {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.attendance-table__sub {
  display: block;
  margin-top: 2px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

/* 状态徽标 */
.attendance-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 9px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.attendance-badge--normal,
.attendance-badge--leave-approved {
  border-color: color-mix(in srgb, var(--success) 34%, transparent);
  background: var(--success-soft);
  color: var(--success-ink);
}

.attendance-badge--late,
.attendance-badge--early,
.attendance-badge--leave-running {
  border-color: color-mix(in srgb, var(--warning) 34%, transparent);
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.attendance-badge--absent,
.attendance-badge--leave-rejected {
  border-color: color-mix(in srgb, var(--danger) 34%, transparent);
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.attendance-badge--leave {
  border-color: color-mix(in srgb, var(--accent-purple) 34%, transparent);
  background: color-mix(in srgb, var(--accent-purple) 14%, transparent);
  color: var(--accent-purple);
}

.attendance-badge--trip,
.attendance-badge--field {
  border-color: color-mix(in srgb, var(--accent-teal) 34%, transparent);
  background: color-mix(in srgb, var(--accent-teal) 14%, transparent);
  color: var(--accent-teal);
}

.attendance-badge--rest,
.attendance-badge--leave-withdrawn {
  color: var(--text-tertiary);
}

/* 年度余额 */
.annual-balance-grid {
  display: grid;
  grid-template-columns: minmax(240px, 1fr) minmax(0, 1.6fr);
  gap: var(--space-3);
}

.annual-balance-hero {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-5);
  border: 1px solid var(--border-accent);
  border-radius: var(--radius-md);
  background: linear-gradient(135deg, var(--accent-blue-soft), var(--surface-control));
}

.annual-balance-hero__label {
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
}

.annual-balance-hero__value {
  color: var(--text-primary);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-bold);
  line-height: var(--line-height-tight);
  font-variant-numeric: tabular-nums;
}

.annual-balance-hero__hint {
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.annual-balance-mini-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
}

.annual-chip-row {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.annual-chip {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.annual-chip strong {
  color: var(--text-primary);
}

.annual-bars {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.annual-bars h3,
.attendance-subtitle {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.annual-bars__row {
  display: grid;
  grid-template-columns: 48px minmax(0, 1fr) 64px;
  align-items: center;
  gap: var(--space-3);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.annual-bars__label {
  color: var(--text-tertiary);
}

.annual-bars__track {
  height: 8px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  overflow: hidden;
}

.annual-bars__fill {
  display: block;
  height: 100%;
  border-radius: var(--radius-pill);
  background: linear-gradient(90deg, var(--accent-blue), var(--accent-teal));
  transition: width var(--duration-base) var(--ease-standard);
}

.annual-bars__value {
  text-align: right;
  color: var(--text-secondary);
}

/* 提示与空状态 */
.attendance-alert {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-4);
  border: 1px solid color-mix(in srgb, var(--danger) 32%, transparent);
  border-radius: var(--radius-md);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
}

.attendance-alert--soft {
  border-color: var(--border-default);
  background: var(--surface-control);
  color: var(--text-secondary);
}

.attendance-alert span {
  flex: 1 1 200px;
}

.attendance-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-10) var(--space-4);
  text-align: center;
  color: var(--text-tertiary);
}

.attendance-empty--inline {
  padding: var(--space-8) var(--space-4);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-md);
}

.attendance-empty h2,
.attendance-empty h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
}

.attendance-empty p {
  margin: 0;
  max-width: 420px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.attendance-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.attendance-skeleton span {
  display: block;
  height: 16px;
  border-radius: var(--radius-xs);
  background: linear-gradient(90deg, var(--bg-muted), var(--surface-control-hover), var(--bg-muted));
  background-size: 200% 100%;
  animation: attendance-shimmer 1.4s ease infinite;
}

.attendance-skeleton span:nth-child(2) {
  width: 82%;
}

.attendance-skeleton span:nth-child(3) {
  width: 64%;
}

@keyframes attendance-shimmer {
  from {
    background-position: 200% 0;
  }
  to {
    background-position: -200% 0;
  }
}

@media (max-width: 820px) {
  .annual-balance-grid {
    grid-template-columns: 1fr;
  }

  .attendance-filter__actions {
    margin-left: 0;
  }
}

@media (max-width: 520px) {
  .annual-balance-mini-grid {
    grid-template-columns: 1fr;
  }

  .attendance-hero h1 {
    font-size: var(--font-size-2xl);
  }
}

@media (prefers-reduced-motion: reduce) {
  .attendance-skeleton span {
    animation: none;
  }

  .annual-bars__fill {
    transition: none;
  }
}
</style>