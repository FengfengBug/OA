<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  Building2,
  CalendarDays,
  CalendarX2,
  Clock3,
  MapPin,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldAlert,
  UserRound,
  Users,
} from '@lucide/vue'
import {
  cancelMeetingBookingApi,
  createMeetingBookingApi,
  createMeetingRoomApi,
  getMeetingBookingApi,
  getMeetingRoomAvailabilityApi,
  listManageMeetingRoomsApi,
  listMeetingBookingsApi,
  listMeetingRoomsApi,
  updateMeetingRoomApi,
} from '@/api'
import type {
  CreateMeetingBookingPayload,
  MeetingBookingQuery,
  MeetingBookingSlot,
  MeetingBookingStatusFilter,
  MeetingBookingView,
  MeetingRoomAvailability,
  MeetingRoomView,
  PageResult,
  SaveMeetingRoomPayload,
} from '@/api/meetings'
import { FluidTabs, GlassSurface, MagneticButton, SpringModal, useToast } from '@/design-system'
import type { FluidTabItem } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import MeetingBookingModal from '@/components/meetings/MeetingBookingModal.vue'
import MeetingPagination from '@/components/meetings/MeetingPagination.vue'
import MeetingRoomModal from '@/components/meetings/MeetingRoomModal.vue'
import {
  BOOKING_STATUS_FILTER_OPTIONS,
  MEETING_LIMITS,
  MEETING_PERMISSIONS,
  bookingStatusLabel,
  bookingStatusTone,
  canCancelBooking,
  errorMessageOf,
  formatClock,
  formatDateLabel,
  formatMeetingDateTime,
  formatTimeRange,
  isAbortError,
  roomStatusLabel,
  roomUpdatePayload,
  todayDateString,
  validateCancelReason,
} from '@/components/meetings/meeting-presenter'

type MeetingTab = 'book' | 'mine' | 'manage'

const auth = useAuthStore()
const { push: pushToast } = useToast()

const canRoomList = computed(() =>
  auth.hasAnyPermission([MEETING_PERMISSIONS.roomList, MEETING_PERMISSIONS.roomManage]),
)
const canRoomManage = computed(() => auth.hasPermission(MEETING_PERMISSIONS.roomManage))
const canBookingList = computed(() => auth.hasPermission(MEETING_PERMISSIONS.bookingList))
const canBookingManage = computed(() => auth.hasPermission(MEETING_PERMISSIONS.bookingManage))
const canBookingCreate = computed(() => auth.hasPermission(MEETING_PERMISSIONS.bookingCreate))
const canBookingCancel = computed(() => auth.hasPermission(MEETING_PERMISSIONS.bookingCancel))
const currentUserId = computed(() => auth.user?.id ?? null)

const tabItems = computed<FluidTabItem[]>(() => {
  const items: FluidTabItem[] = []
  if (canRoomList.value) items.push({ value: 'book', label: '预约会议室', icon: CalendarDays })
  if (canBookingList.value) items.push({ value: 'mine', label: '我的预约', icon: Clock3 })
  if (canBookingManage.value || canRoomManage.value) {
    items.push({ value: 'manage', label: '管理', icon: Building2 })
  }
  return items
})
const activeTab = ref<MeetingTab>('book')
let mounted = false

watch(
  tabItems,
  (items) => {
    if (items.length === 0) return
    if (!items.some((item) => item.value === activeTab.value)) {
      activeTab.value = items[0]!.value as MeetingTab
    }
  },
  { immediate: true },
)

// ---------------------------------------------------------------------------
// 预约会议室
// ---------------------------------------------------------------------------

const selectedDate = ref(todayDateString(1))
const roomKeyword = ref('')
const rooms = ref<MeetingRoomView[]>([])
const roomsLoading = ref(false)
const roomsError = ref('')
const availabilityLoading = ref(false)
const availabilityError = ref('')
const roomAvailability = ref<Record<number, MeetingRoomAvailability>>({})
let roomsAbort: AbortController | null = null

async function loadAvailability(signal: AbortSignal): Promise<void> {
  if (rooms.value.length === 0) {
    roomAvailability.value = {}
    availabilityLoading.value = false
    return
  }
  availabilityLoading.value = true
  availabilityError.value = ''
  try {
    const entries = await Promise.all(
      rooms.value.map(async (room) => {
        const data = await getMeetingRoomAvailabilityApi(room.id, selectedDate.value, signal)
        return [room.id, data] as const
      }),
    )
    if (signal.aborted) return
    roomAvailability.value = Object.fromEntries(entries)
  } catch (error) {
    if (signal.aborted || isAbortError(error)) return
    availabilityError.value = errorMessageOf(error, '加载当日占用时段失败')
  } finally {
    if (!signal.aborted && roomsAbort?.signal === signal) availabilityLoading.value = false
  }
}

async function loadRooms(): Promise<void> {
  roomsAbort?.abort()
  const controller = new AbortController()
  roomsAbort = controller
  roomsLoading.value = true
  roomsError.value = ''
  try {
    const list = await listMeetingRoomsApi(roomKeyword.value.trim() || undefined, controller.signal)
    if (controller.signal.aborted) return
    rooms.value = list ?? []
    await loadAvailability(controller.signal)
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    roomsError.value = errorMessageOf(error, '加载会议室失败，请稍后重试')
    rooms.value = []
    roomAvailability.value = {}
  } finally {
    if (roomsAbort === controller) roomsLoading.value = false
  }
}

function refreshAvailability(): void {
  roomsAbort?.abort()
  const controller = new AbortController()
  roomsAbort = controller
  void loadAvailability(controller.signal)
}

function resetRoomFilters(): void {
  roomKeyword.value = ''
  void loadRooms()
}

function slotsForRoom(roomId: number): MeetingBookingSlot[] {
  return roomAvailability.value[roomId]?.bookings ?? []
}

// 预约弹窗
const bookingOpen = ref(false)
const bookingRoom = ref<MeetingRoomView | null>(null)
const bookingDate = ref('')
const bookingSlots = ref<MeetingBookingSlot[]>([])
const bookingSlotsLoading = ref(false)
const bookingSubmitting = ref(false)
const bookingError = ref('')
let bookingSlotsAbort: AbortController | null = null

function openBooking(room: MeetingRoomView): void {
  if (!canBookingCreate.value) return
  bookingRoom.value = room
  bookingDate.value = selectedDate.value
  bookingSlots.value = slotsForRoom(room.id)
  bookingSlotsLoading.value = false
  bookingError.value = ''
  bookingOpen.value = true
}

async function handleBookingDateChange(date: string): Promise<void> {
  bookingSlotsAbort?.abort()
  bookingSlots.value = []
  const room = bookingRoom.value
  if (!room || !date) {
    bookingSlotsLoading.value = false
    return
  }
  const controller = new AbortController()
  bookingSlotsAbort = controller
  bookingSlotsLoading.value = true
  try {
    const availability = await getMeetingRoomAvailabilityApi(room.id, date, controller.signal)
    if (controller.signal.aborted) return
    bookingSlots.value = availability.bookings ?? []
    if (date === selectedDate.value) {
      roomAvailability.value = { ...roomAvailability.value, [room.id]: availability }
    }
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    bookingSlots.value = []
  } finally {
    if (bookingSlotsAbort === controller) bookingSlotsLoading.value = false
  }
}

async function handleBookingSubmit(payload: CreateMeetingBookingPayload): Promise<void> {
  if (bookingSubmitting.value) return
  bookingSubmitting.value = true
  bookingError.value = ''
  try {
    const created = await createMeetingBookingApi(payload)
    pushToast({
      tone: 'success',
      title: '会议室预约成功',
      description: `${created.roomName} · ${formatTimeRange(created.startTime, created.endTime)}`,
    })
    bookingOpen.value = false
    if (activeTab.value === 'book') refreshAvailability()
  } catch (error) {
    bookingError.value = errorMessageOf(error, '提交预约失败，请稍后重试')
  } finally {
    bookingSubmitting.value = false
  }
}

// ---------------------------------------------------------------------------
// 我的预约
// ---------------------------------------------------------------------------

const myFilter = reactive<{
  status: MeetingBookingStatusFilter
  keyword: string
  date: string
}>({ status: 'ALL', keyword: '', date: '' })
const myPage = ref(1)
const myPageSize = MEETING_LIMITS.pageSize
const myData = ref<PageResult<MeetingBookingView>>({
  total: 0,
  page: 1,
  size: MEETING_LIMITS.pageSize,
  records: [],
})
const myLoading = ref(false)
const myError = ref('')
let myAbort: AbortController | null = null

async function loadMyBookings(page = myPage.value): Promise<void> {
  myAbort?.abort()
  const controller = new AbortController()
  myAbort = controller
  myLoading.value = true
  myError.value = ''
  try {
    const query: MeetingBookingQuery = {
      page,
      size: myPageSize,
      scope: 'MINE',
      status: myFilter.status,
      keyword: myFilter.keyword.trim() || undefined,
      date: myFilter.date || undefined,
    }
    const result = await listMeetingBookingsApi(query, controller.signal)
    if (controller.signal.aborted) return
    myData.value = result
    myPage.value = result.page || page
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    myError.value = errorMessageOf(error, '加载我的预约失败，请稍后重试')
  } finally {
    if (myAbort === controller) myLoading.value = false
  }
}

function applyMyFilters(): void {
  void loadMyBookings(1)
}

function resetMyFilters(): void {
  myFilter.status = 'ALL'
  myFilter.keyword = ''
  myFilter.date = ''
  void loadMyBookings(1)
}

// ---------------------------------------------------------------------------
// 管理：全部预约 + 会议室设置
// ---------------------------------------------------------------------------

const manageFilter = reactive<{
  status: MeetingBookingStatusFilter
  keyword: string
  date: string
  roomId: string
}>({ status: 'ALL', keyword: '', date: '', roomId: '' })
const managePage = ref(1)
const managePageSize = MEETING_LIMITS.managePageSize
const manageData = ref<PageResult<MeetingBookingView>>({
  total: 0,
  page: 1,
  size: MEETING_LIMITS.managePageSize,
  records: [],
})
const manageLoading = ref(false)
const manageError = ref('')
let manageAbort: AbortController | null = null

async function loadManageBookings(page = managePage.value): Promise<void> {
  if (!canBookingManage.value) return
  manageAbort?.abort()
  const controller = new AbortController()
  manageAbort = controller
  manageLoading.value = true
  manageError.value = ''
  try {
    const roomId = Number(manageFilter.roomId)
    const query: MeetingBookingQuery = {
      page,
      size: managePageSize,
      scope: 'ALL',
      status: manageFilter.status,
      keyword: manageFilter.keyword.trim() || undefined,
      date: manageFilter.date || undefined,
      roomId: manageFilter.roomId && Number.isInteger(roomId) && roomId > 0 ? roomId : undefined,
    }
    const result = await listMeetingBookingsApi(query, controller.signal)
    if (controller.signal.aborted) return
    manageData.value = result
    managePage.value = result.page || page
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    manageError.value = errorMessageOf(error, '加载全部预约失败，请稍后重试')
  } finally {
    if (manageAbort === controller) manageLoading.value = false
  }
}

function applyManageFilters(): void {
  void loadManageBookings(1)
}

function resetManageFilters(): void {
  manageFilter.status = 'ALL'
  manageFilter.keyword = ''
  manageFilter.date = ''
  manageFilter.roomId = ''
  void loadManageBookings(1)
}

const manageRoomKeyword = ref('')
const manageRooms = ref<MeetingRoomView[]>([])
const manageRoomsLoading = ref(false)
const manageRoomsError = ref('')
let manageRoomsAbort: AbortController | null = null

async function loadManageRooms(): Promise<void> {
  if (!canRoomManage.value) return
  manageRoomsAbort?.abort()
  const controller = new AbortController()
  manageRoomsAbort = controller
  manageRoomsLoading.value = true
  manageRoomsError.value = ''
  try {
    const list = await listManageMeetingRoomsApi(
      manageRoomKeyword.value.trim() || undefined,
      controller.signal,
    )
    if (controller.signal.aborted) return
    manageRooms.value = list ?? []
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    manageRoomsError.value = errorMessageOf(error, '加载会议室设置失败，请稍后重试')
  } finally {
    if (manageRoomsAbort === controller) manageRoomsLoading.value = false
  }
}

function applyManageRoomFilters(): void {
  void loadManageRooms()
}

function resetManageRoomFilters(): void {
  manageRoomKeyword.value = ''
  void loadManageRooms()
}

// 预约筛选下拉所需的会议室选项（仅预约管理员、无会议室管理权限时单独加载启用会议室）
const bookingRoomOptions = ref<MeetingRoomView[]>([])
async function ensureBookingRoomOptions(): Promise<void> {
  if (!canBookingManage.value || canRoomManage.value || !canRoomList.value) return
  if (bookingRoomOptions.value.length > 0) return
  try {
    bookingRoomOptions.value = (await listMeetingRoomsApi()) ?? []
  } catch {
    bookingRoomOptions.value = []
  }
}

const roomFilterOptions = computed(() =>
  canRoomManage.value ? manageRooms.value : bookingRoomOptions.value,
)

// 会议室弹窗
const roomModalOpen = ref(false)
const roomModalMode = ref<'create' | 'edit'>('create')
const roomModalInitial = ref<MeetingRoomView | null>(null)
const roomSubmitting = ref(false)
const roomError = ref('')
const togglingRoomId = ref<number | null>(null)

function openCreateRoom(): void {
  roomModalMode.value = 'create'
  roomModalInitial.value = null
  roomError.value = ''
  roomModalOpen.value = true
}

function openEditRoom(room: MeetingRoomView): void {
  roomModalMode.value = 'edit'
  roomModalInitial.value = room
  roomError.value = ''
  roomModalOpen.value = true
}

async function handleRoomSubmit(payload: SaveMeetingRoomPayload): Promise<void> {
  if (roomSubmitting.value) return
  roomSubmitting.value = true
  roomError.value = ''
  try {
    const saved =
      roomModalMode.value === 'edit' && roomModalInitial.value
        ? await updateMeetingRoomApi(roomModalInitial.value.id, payload)
        : await createMeetingRoomApi(payload)
    pushToast({
      tone: 'success',
      title: roomModalMode.value === 'edit' ? '会议室已更新' : '会议室已创建',
      description: `${saved.name} · ${saved.location}`,
    })
    roomModalOpen.value = false
    await loadManageRooms()
  } catch (error) {
    roomError.value = errorMessageOf(error, '保存会议室失败，请稍后重试')
  } finally {
    roomSubmitting.value = false
  }
}

async function toggleRoomStatus(room: MeetingRoomView): Promise<void> {
  if (togglingRoomId.value !== null || !canRoomManage.value) return
  togglingRoomId.value = room.id
  const nextStatus = room.status === 'ENABLED' ? 'DISABLED' : 'ENABLED'
  try {
    const updated = await updateMeetingRoomApi(room.id, roomUpdatePayload(room, { status: nextStatus }))
    pushToast({
      tone: 'success',
      title: nextStatus === 'ENABLED' ? '会议室已启用' : '会议室已停用',
      description: `${updated.name} 当前状态：${roomStatusLabel(updated.status)}`,
    })
    await loadManageRooms()
  } catch (error) {
    pushToast({
      tone: 'danger',
      title: '更新会议室状态失败',
      description: errorMessageOf(error),
    })
  } finally {
    togglingRoomId.value = null
  }
}

// ---------------------------------------------------------------------------
// 详情与取消弹窗
// ---------------------------------------------------------------------------

const detailOpen = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detailTarget = ref<MeetingBookingView | null>(null)
const detailBooking = ref<MeetingBookingView | null>(null)
let detailAbort: AbortController | null = null

async function openDetail(booking: MeetingBookingView): Promise<void> {
  detailTarget.value = booking
  detailBooking.value = booking
  detailError.value = ''
  detailOpen.value = true
  await loadDetail()
}

async function loadDetail(): Promise<void> {
  const target = detailTarget.value
  if (!target) return
  detailAbort?.abort()
  const controller = new AbortController()
  detailAbort = controller
  detailLoading.value = true
  detailError.value = ''
  try {
    const full = await getMeetingBookingApi(target.id, controller.signal)
    if (controller.signal.aborted) return
    detailBooking.value = full
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error)) return
    detailError.value = errorMessageOf(error, '加载预约详情失败')
  } finally {
    if (detailAbort === controller) detailLoading.value = false
  }
}

const cancelOpen = ref(false)
const cancelTarget = ref<MeetingBookingView | null>(null)
const cancelReason = ref('')
const cancelError = ref('')
const cancelSubmitting = ref(false)

function openCancel(booking: MeetingBookingView): void {
  cancelTarget.value = booking
  cancelReason.value = ''
  cancelError.value = ''
  cancelOpen.value = true
}

function cancelFromDetail(): void {
  const target = detailBooking.value
  if (!target) return
  detailOpen.value = false
  openCancel(target)
}

async function submitCancel(): Promise<void> {
  if (cancelSubmitting.value || !cancelTarget.value) return
  const reasonError = validateCancelReason(cancelReason.value)
  if (reasonError) {
    cancelError.value = reasonError
    return
  }
  cancelSubmitting.value = true
  cancelError.value = ''
  try {
    const cancelled = await cancelMeetingBookingApi(cancelTarget.value.id, cancelReason.value)
    pushToast({
      tone: 'success',
      title: '预约已取消',
      description: `${cancelled.title} · ${formatTimeRange(cancelled.startTime, cancelled.endTime)}`,
    })
    cancelOpen.value = false
    if (activeTab.value === 'mine') void loadMyBookings(myPage.value)
    else if (activeTab.value === 'manage') void loadManageBookings(managePage.value)
    else if (activeTab.value === 'book') refreshAvailability()
  } catch (error) {
    cancelError.value = errorMessageOf(error, '取消预约失败，请稍后重试')
  } finally {
    cancelSubmitting.value = false
  }
}

const detailCanCancel = computed(() => {
  const booking = detailBooking.value
  return (
    Boolean(booking) &&
    canBookingCancel.value &&
    canCancelBooking(booking, currentUserId.value, canBookingManage.value)
  )
})

// ---------------------------------------------------------------------------
// 页签加载
// ---------------------------------------------------------------------------

function loadActiveTab(): void {
  if (activeTab.value === 'book' && canRoomList.value) {
    void loadRooms()
  } else if (activeTab.value === 'mine' && canBookingList.value) {
    void loadMyBookings(1)
  } else if (activeTab.value === 'manage') {
    if (canBookingManage.value) {
      if (!canRoomManage.value) void ensureBookingRoomOptions()
      void loadManageBookings(1)
    }
    if (canRoomManage.value) void loadManageRooms()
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
  roomsAbort?.abort()
  bookingSlotsAbort?.abort()
  myAbort?.abort()
  manageAbort?.abort()
  manageRoomsAbort?.abort()
  detailAbort?.abort()
})
</script>

<template>
  <section class="meeting-page" aria-labelledby="meeting-page-title" data-testid="meeting-page">
    <header class="meeting-hero">
      <div class="meeting-hero__intro">
        <span class="meeting-hero__eyebrow">
          <CalendarDays :size="15" :stroke-width="1.9" aria-hidden="true" />
          协同办公 · 会议室
        </span>
        <h1 id="meeting-page-title">会议室预约</h1>
        <p>查看可用会议室与当日占用时段，按半开区间校验时间冲突，相邻时段可连续预约。</p>
      </div>
      <div class="meeting-hero__chips" aria-label="预约规则">
        <span><Clock3 :size="14" aria-hidden="true" />单次最长 12 小时</span>
        <span><Users :size="14" aria-hidden="true" />参会人数不超过容量</span>
        <span><CalendarX2 :size="14" aria-hidden="true" />取消后释放时段</span>
      </div>
    </header>

    <GlassSurface v-if="tabItems.length === 0" variant="regular" radius="card" padding="lg" data-testid="meeting-no-permission">
      <div class="meeting-empty">
        <ShieldAlert :size="34" :stroke-width="1.6" aria-hidden="true" />
        <h2>暂无可访问的会议室功能</h2>
        <p>当前账号未分配会议室查看、预约或管理权限，请联系管理员在角色权限中授权。</p>
      </div>
    </GlassSurface>

    <FluidTabs
      v-else
      v-model="activeTab"
      :items="tabItems"
      aria-label="会议室功能导航"
      class="meeting-tabs"
    >
      <template #panel-book>
        <div class="meeting-panel" data-testid="meeting-panel-book">
          <GlassSurface variant="regular" radius="card" padding="md" class="meeting-toolbar">
            <form class="meeting-toolbar__form" @submit.prevent="loadRooms">
              <div class="meeting-filter-field meeting-filter-field--date">
                <label for="meeting-book-date">预约日期</label>
                <input
                  id="meeting-book-date"
                  v-model="selectedDate"
                  type="date"
                  class="meeting-filter-input"
                  data-testid="book-date"
                  @change="refreshAvailability"
                />
              </div>
              <div class="meeting-filter-field meeting-filter-field--grow">
                <label for="meeting-room-keyword">搜索会议室</label>
                <input
                  id="meeting-room-keyword"
                  v-model="roomKeyword"
                  type="search"
                  class="meeting-filter-input"
                  :maxlength="MEETING_LIMITS.keyword"
                  placeholder="名称 / 位置 / 设备"
                  data-testid="book-room-keyword"
                />
              </div>
              <div class="meeting-toolbar__actions">
                <MagneticButton type="submit" size="sm" data-testid="book-room-search">
                  <Search :size="15" stroke-width="1.9" aria-hidden="true" />
                  查询
                </MagneticButton>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  data-testid="book-room-reset"
                  @click="resetRoomFilters"
                >
                  <RotateCcw :size="15" stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>
          </GlassSurface>

          <div class="meeting-panel__meta">
            <span><CalendarDays :size="15" aria-hidden="true" />{{ formatDateLabel(selectedDate) }}</span>
            <span data-testid="book-room-count">可用会议室 {{ rooms.length }} 间</span>
            <span v-if="availabilityLoading" class="meeting-panel__pulse" data-testid="book-availability-loading">
              正在同步占用时段…
            </span>
          </div>

          <div v-if="roomsError" class="meeting-alert" role="alert" data-testid="book-error">
            <AlertTriangle :size="17" aria-hidden="true" />
            <span>{{ roomsError }}</span>
            <MagneticButton variant="secondary" size="sm" data-testid="book-retry" @click="loadRooms">
              <RefreshCw :size="14" aria-hidden="true" />
              重试
            </MagneticButton>
          </div>

          <div v-if="availabilityError && !roomsError" class="meeting-alert meeting-alert--soft" role="alert" data-testid="availability-error">
            <AlertTriangle :size="17" aria-hidden="true" />
            <span>{{ availabilityError }}</span>
            <MagneticButton variant="secondary" size="sm" @click="refreshAvailability">
              <RefreshCw :size="14" aria-hidden="true" />
              重试
            </MagneticButton>
          </div>

          <div v-if="roomsLoading" class="meeting-card-grid" aria-busy="true" data-testid="book-loading">
            <div v-for="index in 3" :key="index" class="meeting-skeleton-card">
              <span />
              <span />
              <span />
            </div>
          </div>

          <div v-else-if="!roomsError && rooms.length === 0" class="meeting-empty meeting-empty--inline" data-testid="book-empty">
            <Building2 :size="30" :stroke-width="1.6" aria-hidden="true" />
            <h2>暂无可用会议室</h2>
            <p>当前筛选条件下没有启用中的会议室，可调整关键字或联系管理员维护会议室资料。</p>
          </div>

          <div v-else-if="!roomsError" class="meeting-card-grid" data-testid="book-room-grid">
            <GlassSurface
              v-for="room in rooms"
              :key="room.id"
              variant="regular"
              radius="card"
              padding="md"
              class="room-card"
              :data-testid="`room-card-${room.id}`"
            >
              <div class="room-card__head">
                <div>
                  <h2 class="room-card__name">{{ room.name }}</h2>
                  <p class="room-card__location">
                    <MapPin :size="14" aria-hidden="true" />{{ room.location }}
                  </p>
                </div>
                <span class="room-card__capacity">
                  <Users :size="14" aria-hidden="true" />{{ room.capacity }} 人
                </span>
              </div>

              <p v-if="room.equipment" class="room-card__equipment">{{ room.equipment }}</p>
              <p v-if="room.description" class="room-card__description">{{ room.description }}</p>

              <div class="room-card__slots">
                <h3>{{ formatDateLabel(selectedDate) }} 占用时段</h3>
                <p v-if="availabilityLoading" class="room-card__slot-hint">正在查询…</p>
                <p v-else-if="slotsForRoom(room.id).length === 0" class="room-card__slot-hint">
                  当日暂无占用，可预约任意时段。
                </p>
                <ul v-else class="room-card__slot-list">
                  <li v-for="slot in slotsForRoom(room.id)" :key="slot.id">
                    <span class="room-card__slot-time">{{ formatClock(slot.startTime) }} – {{ formatClock(slot.endTime) }}</span>
                    <span class="room-card__slot-title">{{ slot.title }}</span>
                    <span class="room-card__slot-owner">{{ slot.organizerName }}</span>
                  </li>
                </ul>
              </div>

              <div class="room-card__foot">
                <MagneticButton
                  size="sm"
                  :disabled="!canBookingCreate"
                  :data-testid="`room-book-${room.id}`"
                  @click="openBooking(room)"
                >
                  <Plus :size="15" stroke-width="1.9" aria-hidden="true" />
                  {{ canBookingCreate ? '预约会议室' : '仅可查看' }}
                </MagneticButton>
              </div>
            </GlassSurface>
          </div>
        </div>
      </template>

      <template #panel-mine>
        <div class="meeting-panel" data-testid="meeting-panel-mine">
          <GlassSurface variant="regular" radius="card" padding="md" class="meeting-toolbar">
            <form class="meeting-toolbar__form" @submit.prevent="applyMyFilters">
              <div class="meeting-filter-field">
                <label for="meeting-my-status">预约状态</label>
                <select
                  id="meeting-my-status"
                  v-model="myFilter.status"
                  class="meeting-filter-input"
                  data-testid="my-status"
                >
                  <option v-for="item in BOOKING_STATUS_FILTER_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="meeting-filter-field">
                <label for="meeting-my-date">预约日期</label>
                <input
                  id="meeting-my-date"
                  v-model="myFilter.date"
                  type="date"
                  class="meeting-filter-input"
                  data-testid="my-date"
                />
              </div>
              <div class="meeting-filter-field meeting-filter-field--grow">
                <label for="meeting-my-keyword">关键词</label>
                <input
                  id="meeting-my-keyword"
                  v-model="myFilter.keyword"
                  type="search"
                  class="meeting-filter-input"
                  :maxlength="MEETING_LIMITS.keyword"
                  placeholder="预约编号 / 会议主题 / 会议室"
                  data-testid="my-keyword"
                />
              </div>
              <div class="meeting-toolbar__actions">
                <MagneticButton type="submit" size="sm" data-testid="my-search">
                  <Search :size="15" stroke-width="1.9" aria-hidden="true" />
                  筛选
                </MagneticButton>
                <MagneticButton variant="ghost" size="sm" data-testid="my-reset" @click="resetMyFilters">
                  <RotateCcw :size="15" stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>
          </GlassSurface>

          <div v-if="myError" class="meeting-alert" role="alert" data-testid="my-error">
            <AlertTriangle :size="17" aria-hidden="true" />
            <span>{{ myError }}</span>
            <MagneticButton variant="secondary" size="sm" data-testid="my-retry" @click="loadMyBookings(myPage)">
              <RefreshCw :size="14" aria-hidden="true" />
              重试
            </MagneticButton>
          </div>

          <div v-if="myLoading" class="meeting-list" aria-busy="true" data-testid="my-loading">
            <div v-for="index in 3" :key="index" class="meeting-skeleton-row">
              <span />
              <span />
            </div>
          </div>

          <div v-else-if="!myError && myData.records.length === 0" class="meeting-empty meeting-empty--inline" data-testid="my-empty">
            <CalendarX2 :size="30" :stroke-width="1.6" aria-hidden="true" />
            <h2>暂无符合条件的预约</h2>
            <p>可以调整状态、日期或关键词筛选，也可以前往“预约会议室”创建新的预约。</p>
            <MagneticButton v-if="canRoomList" variant="secondary" size="sm" data-testid="my-go-book" @click="activeTab = 'book'">
              去预约会议室
            </MagneticButton>
          </div>

          <div v-else-if="!myError" class="meeting-list" data-testid="my-list">
            <GlassSurface
              v-for="booking in myData.records"
              :key="booking.id"
              variant="regular"
              radius="card"
              padding="md"
              class="booking-card"
              :data-testid="`booking-card-${booking.id}`"
            >
              <div class="booking-card__head">
                <div class="booking-card__title-wrap">
                  <span class="booking-status" :class="`booking-status--${bookingStatusTone(booking.status)}`">
                    {{ bookingStatusLabel(booking.status) }}
                  </span>
                  <h2>{{ booking.title }}</h2>
                </div>
                <span class="booking-card__no">{{ booking.bookingNo }}</span>
              </div>
              <div class="booking-card__meta">
                <span><Building2 :size="14" aria-hidden="true" />{{ booking.roomName }} · {{ booking.roomLocation }}</span>
                <span><Clock3 :size="14" aria-hidden="true" />{{ formatTimeRange(booking.startTime, booking.endTime) }}</span>
                <span><UserRound :size="14" aria-hidden="true" />{{ booking.organizerName }}</span>
                <span v-if="booking.attendeeCount"><Users :size="14" aria-hidden="true" />{{ booking.attendeeCount }} 人</span>
              </div>
              <p v-if="booking.purpose" class="booking-card__purpose">{{ booking.purpose }}</p>
              <p v-if="booking.status === 'CANCELLED' && booking.cancelReason" class="booking-card__cancel-note">
                取消原因：{{ booking.cancelReason }}
              </p>
              <div class="booking-card__actions">
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :data-testid="`booking-detail-${booking.id}`"
                  @click="openDetail(booking)"
                >
                  查看详情
                </MagneticButton>
                <MagneticButton
                  v-if="canBookingCancel && canCancelBooking(booking, currentUserId, canBookingManage)"
                  variant="danger-ghost"
                  size="sm"
                  :data-testid="`booking-cancel-${booking.id}`"
                  @click="openCancel(booking)"
                >
                  取消预约
                </MagneticButton>
              </div>
            </GlassSurface>
          </div>

          <MeetingPagination
            v-if="!myError && myData.total > 0"
            :page="myPage"
            :total="myData.total"
            :size="myPageSize"
            test-id-prefix="my-pagination"
            :disabled="myLoading"
            aria-label="我的预约分页"
            @change="loadMyBookings"
          />
        </div>
      </template>

      <template #panel-manage>
        <div class="meeting-panel" data-testid="meeting-panel-manage">
          <GlassSurface
            v-if="canBookingManage"
            variant="regular"
            radius="card"
            padding="md"
            class="manage-section"
            data-testid="manage-bookings-section"
          >
            <header class="manage-section__head">
              <div>
                <h2>全部预约</h2>
                <p>查看所有会议室预约，支持按状态、日期、会议室与关键词筛选并取消任意未开始的预约。</p>
              </div>
              <span class="manage-section__count" data-testid="manage-booking-total">{{ manageData.total }} 条</span>
            </header>

            <form class="meeting-toolbar__form manage-filter" @submit.prevent="applyManageFilters">
              <div class="meeting-filter-field">
                <label for="manage-booking-status">预约状态</label>
                <select
                  id="manage-booking-status"
                  v-model="manageFilter.status"
                  class="meeting-filter-input"
                  data-testid="manage-booking-status"
                >
                  <option v-for="item in BOOKING_STATUS_FILTER_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="meeting-filter-field">
                <label for="manage-booking-date">预约日期</label>
                <input
                  id="manage-booking-date"
                  v-model="manageFilter.date"
                  type="date"
                  class="meeting-filter-input"
                  data-testid="manage-booking-date"
                />
              </div>
              <div v-if="roomFilterOptions.length > 0" class="meeting-filter-field">
                <label for="manage-booking-room">会议室</label>
                <select
                  id="manage-booking-room"
                  v-model="manageFilter.roomId"
                  class="meeting-filter-input"
                  data-testid="manage-booking-room"
                >
                  <option value="">全部会议室</option>
                  <option v-for="room in roomFilterOptions" :key="room.id" :value="String(room.id)">
                    {{ room.name }}
                  </option>
                </select>
              </div>
              <div class="meeting-filter-field meeting-filter-field--grow">
                <label for="manage-booking-keyword">关键词</label>
                <input
                  id="manage-booking-keyword"
                  v-model="manageFilter.keyword"
                  type="search"
                  class="meeting-filter-input"
                  :maxlength="MEETING_LIMITS.keyword"
                  placeholder="预约编号 / 主题 / 预约人 / 会议室"
                  data-testid="manage-booking-keyword"
                />
              </div>
              <div class="meeting-toolbar__actions">
                <MagneticButton type="submit" size="sm" data-testid="manage-booking-search">
                  <Search :size="15" stroke-width="1.9" aria-hidden="true" />
                  筛选
                </MagneticButton>
                <MagneticButton variant="ghost" size="sm" data-testid="manage-booking-reset" @click="resetManageFilters">
                  <RotateCcw :size="15" stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>

            <div v-if="manageError" class="meeting-alert" role="alert" data-testid="manage-booking-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ manageError }}</span>
              <MagneticButton variant="secondary" size="sm" data-testid="manage-booking-retry" @click="loadManageBookings(managePage)">
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div v-if="manageLoading" class="meeting-list" aria-busy="true" data-testid="manage-booking-loading">
              <div v-for="index in 2" :key="index" class="meeting-skeleton-row">
                <span />
                <span />
              </div>
            </div>

            <div v-else-if="!manageError && manageData.records.length === 0" class="meeting-empty meeting-empty--inline" data-testid="manage-booking-empty">
              <CalendarX2 :size="28" :stroke-width="1.6" aria-hidden="true" />
              <h2>暂无预约记录</h2>
              <p>当前筛选条件下没有预约记录。</p>
            </div>

            <div v-else-if="!manageError" class="meeting-list" data-testid="manage-booking-list">
              <article
                v-for="booking in manageData.records"
                :key="booking.id"
                class="booking-card booking-card--compact"
                :data-testid="`manage-booking-${booking.id}`"
              >
                <div class="booking-card__head">
                  <div class="booking-card__title-wrap">
                    <span class="booking-status" :class="`booking-status--${bookingStatusTone(booking.status)}`">
                      {{ bookingStatusLabel(booking.status) }}
                    </span>
                    <h2>{{ booking.title }}</h2>
                  </div>
                  <span class="booking-card__no">{{ booking.bookingNo }}</span>
                </div>
                <div class="booking-card__meta">
                  <span><Building2 :size="14" aria-hidden="true" />{{ booking.roomName }} · {{ booking.roomLocation }}</span>
                  <span><Clock3 :size="14" aria-hidden="true" />{{ formatTimeRange(booking.startTime, booking.endTime) }}</span>
                  <span><UserRound :size="14" aria-hidden="true" />{{ booking.organizerName }}</span>
                  <span v-if="booking.attendeeCount"><Users :size="14" aria-hidden="true" />{{ booking.attendeeCount }} 人</span>
                </div>
                <div class="booking-card__actions">
                  <MagneticButton
                    variant="ghost"
                    size="sm"
                    :data-testid="`manage-booking-detail-${booking.id}`"
                    @click="openDetail(booking)"
                  >
                    查看详情
                  </MagneticButton>
                  <MagneticButton
                    v-if="canBookingCancel && canCancelBooking(booking, currentUserId, canBookingManage)"
                    variant="danger-ghost"
                    size="sm"
                    :data-testid="`manage-booking-cancel-${booking.id}`"
                    @click="openCancel(booking)"
                  >
                    取消预约
                  </MagneticButton>
                </div>
              </article>
            </div>

            <MeetingPagination
              v-if="!manageError && manageData.total > 0"
              :page="managePage"
              :total="manageData.total"
              :size="managePageSize"
              test-id-prefix="manage-booking-pagination"
              :disabled="manageLoading"
              aria-label="全部预约分页"
              @change="loadManageBookings"
            />
          </GlassSurface>

          <GlassSurface
            v-if="canRoomManage"
            variant="regular"
            radius="card"
            padding="md"
            class="manage-section"
            data-testid="manage-rooms-section"
          >
            <header class="manage-section__head">
              <div>
                <h2>会议室设置</h2>
                <p>新建或编辑会议室资料，启用后立即出现在预约列表；停用后不再接受新预约，已有预约不受影响。</p>
              </div>
              <MagneticButton size="sm" data-testid="room-create" @click="openCreateRoom">
                <Plus :size="15" stroke-width="1.9" aria-hidden="true" />
                新建会议室
              </MagneticButton>
            </header>

            <form class="meeting-toolbar__form manage-filter" @submit.prevent="applyManageRoomFilters">
              <div class="meeting-filter-field meeting-filter-field--grow">
                <label for="manage-room-keyword">搜索会议室</label>
                <input
                  id="manage-room-keyword"
                  v-model="manageRoomKeyword"
                  type="search"
                  class="meeting-filter-input"
                  :maxlength="MEETING_LIMITS.keyword"
                  placeholder="名称 / 位置 / 设备"
                  data-testid="manage-room-keyword"
                />
              </div>
              <div class="meeting-toolbar__actions">
                <MagneticButton type="submit" size="sm" data-testid="manage-room-search">
                  <Search :size="15" stroke-width="1.9" aria-hidden="true" />
                  查询
                </MagneticButton>
                <MagneticButton variant="ghost" size="sm" data-testid="manage-room-reset" @click="resetManageRoomFilters">
                  <RotateCcw :size="15" stroke-width="1.9" aria-hidden="true" />
                  重置
                </MagneticButton>
              </div>
            </form>

            <div v-if="manageRoomsError" class="meeting-alert" role="alert" data-testid="manage-room-error">
              <AlertTriangle :size="17" aria-hidden="true" />
              <span>{{ manageRoomsError }}</span>
              <MagneticButton variant="secondary" size="sm" data-testid="manage-room-retry" @click="loadManageRooms">
                <RefreshCw :size="14" aria-hidden="true" />
                重试
              </MagneticButton>
            </div>

            <div v-if="manageRoomsLoading" class="meeting-list" aria-busy="true" data-testid="manage-room-loading">
              <div v-for="index in 2" :key="index" class="meeting-skeleton-row">
                <span />
                <span />
              </div>
            </div>

            <div v-else-if="!manageRoomsError && manageRooms.length === 0" class="meeting-empty meeting-empty--inline" data-testid="manage-room-empty">
              <Building2 :size="28" :stroke-width="1.6" aria-hidden="true" />
              <h2>还没有会议室</h2>
              <p>点击“新建会议室”添加第一间可用会议室。</p>
            </div>

            <ul v-else-if="!manageRoomsError" class="manage-room-list" data-testid="manage-room-list">
              <li
                v-for="room in manageRooms"
                :key="room.id"
                class="manage-room-row"
                :data-testid="`manage-room-${room.id}`"
              >
                <div class="manage-room-row__main">
                  <div class="manage-room-row__title">
                    <strong>{{ room.name }}</strong>
                    <span class="room-status" :class="room.status === 'ENABLED' ? 'room-status--enabled' : 'room-status--disabled'">
                      {{ roomStatusLabel(room.status) }}
                    </span>
                    <span class="manage-room-row__sort">排序 {{ room.sortOrder }}</span>
                  </div>
                  <div class="manage-room-row__meta">
                    <span><MapPin :size="14" aria-hidden="true" />{{ room.location }}</span>
                    <span><Users :size="14" aria-hidden="true" />{{ room.capacity }} 人</span>
                    <span v-if="room.equipment">{{ room.equipment }}</span>
                  </div>
                </div>
                <div class="manage-room-row__actions">
                  <MagneticButton
                    variant="ghost"
                    size="sm"
                    :data-testid="`room-edit-${room.id}`"
                    @click="openEditRoom(room)"
                  >
                    <Pencil :size="14" stroke-width="1.9" aria-hidden="true" />
                    编辑
                  </MagneticButton>
                  <MagneticButton
                    :variant="room.status === 'ENABLED' ? 'secondary' : 'primary'"
                    size="sm"
                    :loading="togglingRoomId === room.id"
                    :disabled="togglingRoomId !== null && togglingRoomId !== room.id"
                    :data-testid="`room-toggle-${room.id}`"
                    @click="toggleRoomStatus(room)"
                  >
                    {{ room.status === 'ENABLED' ? '停用' : '启用' }}
                  </MagneticButton>
                </div>
              </li>
            </ul>
          </GlassSurface>
        </div>
      </template>
    </FluidTabs>

    <MeetingBookingModal
      :open="bookingOpen"
      :room="bookingRoom"
      :initial-date="bookingDate"
      :slots="bookingSlots"
      :slots-loading="bookingSlotsLoading"
      :submitting="bookingSubmitting"
      :error="bookingError"
      @update:open="bookingOpen = $event"
      @date-change="handleBookingDateChange"
      @submit="handleBookingSubmit"
    />

    <MeetingRoomModal
      :open="roomModalOpen"
      :mode="roomModalMode"
      :initial="roomModalInitial"
      :submitting="roomSubmitting"
      :error="roomError"
      @update:open="roomModalOpen = $event"
      @submit="handleRoomSubmit"
    />

    <SpringModal
      :open="detailOpen"
      title="预约详情"
      :description="detailBooking ? `${detailBooking.bookingNo} · ${detailBooking.roomName}` : ''"
      size="md"
      @update:open="detailOpen = $event"
    >
      <div class="meeting-detail" data-testid="booking-detail-modal">
        <div v-if="detailError" class="meeting-alert meeting-alert--soft" role="alert" data-testid="detail-error">
          <AlertTriangle :size="17" aria-hidden="true" />
          <span>{{ detailError }}</span>
          <MagneticButton variant="secondary" size="sm" @click="loadDetail">
            <RefreshCw :size="14" aria-hidden="true" />
            重试
          </MagneticButton>
        </div>
        <p v-if="detailLoading && !detailBooking" class="meeting-detail__loading">正在加载预约详情…</p>
        <template v-if="detailBooking">
          <div class="meeting-detail__head">
            <span class="booking-status" :class="`booking-status--${bookingStatusTone(detailBooking.status)}`">
              {{ bookingStatusLabel(detailBooking.status) }}
            </span>
            <h3>{{ detailBooking.title }}</h3>
          </div>
          <dl class="meeting-detail__grid">
            <div>
              <dt>预约编号</dt>
              <dd>{{ detailBooking.bookingNo }}</dd>
            </div>
            <div>
              <dt>会议室</dt>
              <dd>{{ detailBooking.roomName }} · {{ detailBooking.roomLocation }}</dd>
            </div>
            <div>
              <dt>预约时段</dt>
              <dd>{{ formatTimeRange(detailBooking.startTime, detailBooking.endTime) }}</dd>
            </div>
            <div>
              <dt>预约人</dt>
              <dd>{{ detailBooking.organizerName }}</dd>
            </div>
            <div>
              <dt>参会人数</dt>
              <dd>{{ detailBooking.attendeeCount ? `${detailBooking.attendeeCount} 人` : '未填写' }}</dd>
            </div>
            <div>
              <dt>会议室容量</dt>
              <dd>{{ detailBooking.roomCapacity }} 人</dd>
            </div>
            <div v-if="detailBooking.purpose" class="meeting-detail__wide">
              <dt>会议说明</dt>
              <dd>{{ detailBooking.purpose }}</dd>
            </div>
            <div v-if="detailBooking.status === 'CANCELLED'">
              <dt>取消时间</dt>
              <dd>{{ formatMeetingDateTime(detailBooking.cancelledAt) }}</dd>
            </div>
            <div v-if="detailBooking.status === 'CANCELLED'">
              <dt>取消原因</dt>
              <dd>{{ detailBooking.cancelReason || '未填写' }}</dd>
            </div>
            <div>
              <dt>创建时间</dt>
              <dd>{{ formatMeetingDateTime(detailBooking.createdAt) }}</dd>
            </div>
            <div>
              <dt>更新时间</dt>
              <dd>{{ formatMeetingDateTime(detailBooking.updatedAt) }}</dd>
            </div>
          </dl>
        </template>
      </div>
      <template #footer>
        <MagneticButton variant="ghost" @click="detailOpen = false">关闭</MagneticButton>
        <MagneticButton
          v-if="detailCanCancel"
          variant="danger"
          data-testid="detail-cancel-booking"
          @click="cancelFromDetail"
        >
          取消预约
        </MagneticButton>
      </template>
    </SpringModal>

    <SpringModal
      :open="cancelOpen"
      title="取消会议室预约"
      :description="cancelTarget ? `${cancelTarget.title} · ${formatTimeRange(cancelTarget.startTime, cancelTarget.endTime)}` : ''"
      size="sm"
      :close-on-overlay="!cancelSubmitting"
      :close-on-esc="!cancelSubmitting"
      @update:open="cancelOpen = $event"
    >
      <form id="meeting-cancel-form" class="meeting-cancel-form" novalidate @submit.prevent="submitCancel">
        <div v-if="cancelError" class="meeting-alert meeting-alert--soft" role="alert" data-testid="cancel-error">
          <AlertTriangle :size="17" aria-hidden="true" />
          <span>{{ cancelError }}</span>
        </div>
        <p class="meeting-cancel-form__hint">
          取消后该时段将立即释放给其他同事预约；已开始的预约仍可取消，请确认会议安排。
        </p>
        <div class="meeting-form__field">
          <label for="meeting-cancel-reason">取消原因（可选）</label>
          <textarea
            id="meeting-cancel-reason"
            v-model="cancelReason"
            class="meeting-form__input meeting-form__textarea"
            rows="3"
            :maxlength="MEETING_LIMITS.cancelReason"
            placeholder="例如：会议改期"
            data-testid="cancel-reason"
          />
          <div class="meeting-form__meta">
            <span />
            <span>{{ cancelReason.trim().length }} / {{ MEETING_LIMITS.cancelReason }}</span>
          </div>
        </div>
      </form>
      <template #footer>
        <MagneticButton
          variant="ghost"
          :disabled="cancelSubmitting"
          data-testid="cancel-keep"
          @click="cancelOpen = false"
        >
          暂不取消
        </MagneticButton>
        <MagneticButton
          type="submit"
          form="meeting-cancel-form"
          variant="danger"
          :loading="cancelSubmitting"
          data-testid="cancel-confirm"
        >
          确认取消
        </MagneticButton>
      </template>
    </SpringModal>
  </section>
</template>

<style scoped>
.meeting-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.meeting-hero {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--space-4);
}

.meeting-hero__intro {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  max-width: 640px;
}

.meeting-hero__eyebrow {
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

.meeting-hero h1 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: -0.02em;
}

.meeting-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.meeting-hero__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.meeting-hero__chips span {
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

.meeting-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.meeting-toolbar__form {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--space-3);
}

.meeting-filter-field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 140px;
  flex: 0 1 180px;
}

.meeting-filter-field--date {
  flex-basis: 170px;
}

.meeting-filter-field--grow {
  flex: 1 1 240px;
}

.meeting-filter-field label {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.meeting-filter-input {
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

.meeting-filter-input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.meeting-toolbar__actions {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
}

.meeting-panel__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2) var(--space-4);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.meeting-panel__meta span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
}

.meeting-panel__pulse {
  color: var(--accent-blue-ink);
}

.meeting-alert {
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

.meeting-alert--soft {
  border-color: var(--border-default);
  background: var(--surface-control);
  color: var(--text-secondary);
}

.meeting-alert span {
  flex: 1 1 200px;
}

.meeting-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-10) var(--space-4);
  color: var(--text-tertiary);
  text-align: center;
}

.meeting-empty--inline {
  padding: var(--space-8) var(--space-4);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.meeting-empty h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
}

.meeting-empty p {
  margin: 0;
  max-width: 460px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.meeting-card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: var(--space-4);
}

.room-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
}

.room-card__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.room-card__name {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  line-height: 1.3;
}

.room-card__location {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  margin: var(--space-1) 0 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.room-card__capacity {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  flex-shrink: 0;
  padding: var(--space-1) var(--space-2);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.room-card__equipment {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.room-card__description {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.room-card__slots {
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
}

.room-card__slots h3 {
  margin: 0 0 var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.02em;
}

.room-card__slot-hint {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.room-card__slot-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  margin: 0;
  padding: 0;
  list-style: none;
}

.room-card__slot-list li {
  display: flex;
  align-items: baseline;
  gap: var(--space-2);
  min-width: 0;
  font-size: var(--font-size-xs);
}

.room-card__slot-time {
  flex-shrink: 0;
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-weight: var(--font-weight-medium);
}

.room-card__slot-title {
  overflow: hidden;
  color: var(--text-primary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.room-card__slot-owner {
  margin-left: auto;
  flex-shrink: 0;
  color: var(--text-tertiary);
}

.room-card__foot {
  display: flex;
  justify-content: flex-end;
  margin-top: auto;
}

.meeting-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.booking-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
}

.booking-card--compact {
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-card);
}

.booking-card__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.booking-card__title-wrap {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  min-width: 0;
}

.booking-card__title-wrap h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
}

.booking-card__no {
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
}

.booking-status {
  display: inline-flex;
  align-items: center;
  padding: 1px var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.booking-status--booked {
  background: var(--success-soft);
  color: var(--success-ink);
}

.booking-status--cancelled {
  background: var(--surface-control);
  color: var(--text-tertiary);
}

.booking-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-4);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.booking-card__meta span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
}

.booking-card__purpose {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.booking-card__cancel-note {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.booking-card__actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.manage-section {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.manage-section__head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.manage-section__head h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
}

.manage-section__head p {
  margin: var(--space-1) 0 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.manage-section__count {
  padding: var(--space-1) var(--space-3);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.manage-filter {
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.manage-room-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.manage-room-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-card);
}

.manage-room-row__main {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  min-width: 0;
  flex: 1 1 320px;
}

.manage-room-row__title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.manage-room-row__title strong {
  color: var(--text-primary);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
}

.manage-room-row__sort {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.room-status {
  display: inline-flex;
  padding: 1px var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.room-status--enabled {
  background: var(--success-soft);
  color: var(--success-ink);
}

.room-status--disabled {
  background: var(--surface-control);
  color: var(--text-tertiary);
}

.manage-room-row__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-4);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.manage-room-row__meta span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
}

.manage-room-row__actions {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
}

.meeting-detail {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.meeting-detail__loading {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.meeting-detail__head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.meeting-detail__head h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
}

.meeting-detail__grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
  margin: 0;
}

.meeting-detail__grid > div {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
}

.meeting-detail__grid .meeting-detail__wide {
  grid-column: 1 / -1;
}

.meeting-detail__grid dt {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.meeting-detail__grid dd {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  overflow-wrap: anywhere;
}

.meeting-cancel-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.meeting-cancel-form__hint {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.meeting-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
}

.meeting-form__field label {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.meeting-form__input {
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

.meeting-form__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.meeting-form__textarea {
  resize: vertical;
}

.meeting-form__meta {
  display: flex;
  justify-content: space-between;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.meeting-skeleton-card,
.meeting-skeleton-row {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-card);
}

.meeting-skeleton-card span,
.meeting-skeleton-row span {
  display: block;
  height: 14px;
  border-radius: var(--radius-pill);
  background: linear-gradient(90deg, var(--surface-control) 25%, var(--surface-hover) 50%, var(--surface-control) 75%);
  background-size: 200% 100%;
  animation: meeting-shimmer 1.4s ease-in-out infinite;
}

.meeting-skeleton-card span:nth-child(1) {
  width: 55%;
  height: 20px;
}

.meeting-skeleton-card span:nth-child(2) {
  width: 78%;
}

.meeting-skeleton-card span:nth-child(3) {
  width: 40%;
}

.meeting-skeleton-row span:nth-child(1) {
  width: 46%;
  height: 18px;
}

.meeting-skeleton-row span:nth-child(2) {
  width: 72%;
}

@keyframes meeting-shimmer {
  0% {
    background-position: 200% 0;
  }

  100% {
    background-position: -200% 0;
  }
}

@media (max-width: 720px) {
  .meeting-toolbar__actions {
    margin-left: 0;
    width: 100%;
    justify-content: flex-end;
  }

  .meeting-filter-field,
  .meeting-filter-field--date {
    flex: 1 1 160px;
  }

  .meeting-detail__grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 520px) {
  .meeting-hero h1 {
    font-size: var(--font-size-2xl);
  }

  .meeting-filter-field,
  .meeting-filter-field--grow,
  .meeting-filter-field--date {
    flex: 1 1 100%;
    min-width: 0;
  }

  .room-card__head {
    flex-direction: column;
  }

  .manage-room-row__actions {
    width: 100%;
    justify-content: flex-end;
  }
}

@media (prefers-reduced-motion: reduce) {
  .meeting-skeleton-card span,
  .meeting-skeleton-row span {
    animation: none;
  }
}
</style>