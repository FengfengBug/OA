// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import type { Pinia } from 'pinia'
import { ApiError } from '@/api'
import type {
  MeetingBookingView,
  MeetingRoomAvailability,
  MeetingRoomView,
  PageResult,
} from '@/api/meetings'
import { useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import MeetingRoomPage from '@/views/MeetingRoomView.vue'
import { MEETING_PERMISSIONS, dateStringFrom } from '@/components/meetings/meeting-presenter'

const mocks = vi.hoisted(() => ({
  listMeetingRoomsApi: vi.fn(),
  listManageMeetingRoomsApi: vi.fn(),
  getMeetingRoomApi: vi.fn(),
  getMeetingRoomAvailabilityApi: vi.fn(),
  createMeetingRoomApi: vi.fn(),
  updateMeetingRoomApi: vi.fn(),
  listMeetingBookingsApi: vi.fn(),
  getMeetingBookingApi: vi.fn(),
  createMeetingBookingApi: vi.fn(),
  cancelMeetingBookingApi: vi.fn(),
}))

vi.mock('@/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api')>()
  return {
    ...actual,
    listMeetingRoomsApi: mocks.listMeetingRoomsApi,
    listManageMeetingRoomsApi: mocks.listManageMeetingRoomsApi,
    getMeetingRoomApi: mocks.getMeetingRoomApi,
    getMeetingRoomAvailabilityApi: mocks.getMeetingRoomAvailabilityApi,
    createMeetingRoomApi: mocks.createMeetingRoomApi,
    updateMeetingRoomApi: mocks.updateMeetingRoomApi,
    listMeetingBookingsApi: mocks.listMeetingBookingsApi,
    getMeetingBookingApi: mocks.getMeetingBookingApi,
    createMeetingBookingApi: mocks.createMeetingBookingApi,
    cancelMeetingBookingApi: mocks.cancelMeetingBookingApi,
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
                  'data-testid': `meeting-tab-${item.value}`,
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

const ROOM_A: MeetingRoomView = {
  id: 10,
  name: '云杉会议室',
  location: '3F 东区 305',
  capacity: 10,
  equipment: '4K 电视、白板',
  description: '适合评审',
  status: 'ENABLED',
  sortOrder: 0,
  createdAt: '2026-12-25T09:00:00',
  updatedAt: '2026-12-25T09:00:00',
}

const ROOM_B: MeetingRoomView = {
  id: 11,
  name: '松风会议室',
  location: '2F 201',
  capacity: 4,
  equipment: '电视',
  description: '小型讨论室',
  status: 'ENABLED',
  sortOrder: 5,
  createdAt: '2026-12-25T09:00:00',
  updatedAt: '2026-12-25T09:00:00',
}

const BOOKING_OWN: MeetingBookingView = {
  id: 101,
  bookingNo: 'MB-20261225-00000001',
  roomId: 10,
  roomName: '云杉会议室',
  roomLocation: '3F 东区 305',
  roomCapacity: 10,
  title: '产品评审',
  purpose: '评审路线图',
  attendeeCount: 8,
  organizerId: 11,
  organizerName: '预约人甲',
  startTime: '2026-12-26T09:00:00',
  endTime: '2026-12-26T10:00:00',
  status: 'BOOKED',
  cancelledAt: null,
  cancelledBy: null,
  cancelReason: null,
  createdAt: '2026-12-25T09:00:00',
  updatedAt: '2026-12-25T09:00:00',
}

const BOOKING_CANCELLED: MeetingBookingView = {
  ...BOOKING_OWN,
  id: 102,
  bookingNo: 'MB-20261225-00000002',
  title: '已取消的会议',
  status: 'CANCELLED',
  cancelledAt: '2026-12-25T10:00:00',
  cancelledBy: 11,
  cancelReason: '会议改期',
}

const BOOKING_OTHER: MeetingBookingView = {
  ...BOOKING_OWN,
  id: 103,
  bookingNo: 'MB-20261225-00000003',
  roomId: 11,
  roomName: '松风会议室',
  roomLocation: '2F 201',
  roomCapacity: 4,
  title: '面试',
  organizerId: 22,
  organizerName: '预约人乙',
  startTime: '2026-12-27T14:00:00',
  endTime: '2026-12-27T15:00:00',
}

const BOOKER_PERMISSIONS = [
  MEETING_PERMISSIONS.roomList,
  MEETING_PERMISSIONS.bookingList,
  MEETING_PERMISSIONS.bookingCreate,
  MEETING_PERMISSIONS.bookingCancel,
]

const MANAGER_PERMISSIONS = [
  MEETING_PERMISSIONS.roomList,
  MEETING_PERMISSIONS.roomManage,
  MEETING_PERMISSIONS.bookingList,
  MEETING_PERMISSIONS.bookingManage,
  MEETING_PERMISSIONS.bookingCreate,
  MEETING_PERMISSIONS.bookingCancel,
]

const wrappers: VueWrapper[] = []
let pinia: Pinia

function pageResult<T>(records: T[], page = 1, size = 8, total = records.length): PageResult<T> {
  return { total, page, size, records }
}

function availability(room: MeetingRoomView, bookings: MeetingRoomAvailability['bookings'] = []): MeetingRoomAvailability {
  return {
    roomId: room.id,
    roomName: room.name,
    location: room.location,
    capacity: room.capacity,
    equipment: room.equipment,
    roomStatus: room.status,
    date: '2026-12-26',
    bookings,
  }
}

async function mountView(permissions: string[], userId = 11): Promise<VueWrapper> {
  const auth = useAuthStore()
  auth.permissions = permissions
  auth.user = {
    id: userId,
    username: userId === 1 ? 'manager' : 'booker',
    realName: userId === 1 ? '会议管理员' : '预约人甲',
    nickname: null,
    avatarUrl: null,
    deptId: 1,
    deptName: '会议室测试部',
    roles: [],
  }
  auth.loaded = true
  const wrapper = mount(MeetingRoomPage, {
    attachTo: document.body,
    global: { plugins: [pinia] },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  useToast().clear()
  pinia = createPinia()
  setActivePinia(pinia)

  mocks.listMeetingRoomsApi.mockResolvedValue([ROOM_A, ROOM_B])
  mocks.listManageMeetingRoomsApi.mockResolvedValue([ROOM_A, ROOM_B])
  mocks.getMeetingRoomAvailabilityApi.mockImplementation(async (roomId: number) => {
    if (roomId === 10) {
      return availability(ROOM_A, [
        {
          id: 101,
          bookingNo: BOOKING_OWN.bookingNo,
          title: '产品评审',
          organizerName: '预约人甲',
          startTime: '2026-12-26T09:00:00',
          endTime: '2026-12-26T10:00:00',
        },
      ])
    }
    return availability(ROOM_B, [])
  })
  mocks.listMeetingBookingsApi.mockImplementation(async (query: { scope?: string; page?: number; size?: number }) => {
    if (query.scope === 'ALL') {
      return pageResult([BOOKING_OWN, BOOKING_OTHER], query.page ?? 1, query.size ?? 8, 2)
    }
    return pageResult([BOOKING_OWN, BOOKING_CANCELLED], query.page ?? 1, query.size ?? 8, 2)
  })
  mocks.getMeetingBookingApi.mockResolvedValue(BOOKING_OWN)
  mocks.createMeetingBookingApi.mockResolvedValue(BOOKING_OWN)
  mocks.cancelMeetingBookingApi.mockImplementation(async (id: number) => ({
    ...(id === 101 ? BOOKING_OWN : BOOKING_OTHER),
    status: 'CANCELLED' as const,
    cancelledAt: '2026-12-25T11:00:00',
    cancelledBy: 11,
  }))
  mocks.createMeetingRoomApi.mockResolvedValue({ ...ROOM_B, id: 12, name: '松风会议室' })
  mocks.updateMeetingRoomApi.mockImplementation(async (id: number, payload: Partial<MeetingRoomView>) => ({
    ...(id === 10 ? ROOM_A : ROOM_B),
    ...payload,
  }))
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()!.unmount()
  document.body.innerHTML = ''
  useToast().clear()
})

describe('MeetingRoomView 预约会议室', () => {
  it('展示可用会议室与当日占用，提交预约并刷新占用', async () => {
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    const tomorrow = dateStringFrom(new Date(), 1)

    expect(wrapper.find('[data-testid="meeting-tab-book"]').attributes('aria-selected')).toBe('true')
    expect(wrapper.find('[data-testid="meeting-tab-mine"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="meeting-tab-manage"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="book-room-count"]').text()).toContain('可用会议室 2 间')

    const roomCard = wrapper.find('[data-testid="room-card-10"]')
    expect(roomCard.exists()).toBe(true)
    expect(roomCard.text()).toContain('云杉会议室')
    expect(roomCard.text()).toContain('3F 东区 305')
    expect(roomCard.text()).toContain('10 人')
    expect(roomCard.text()).toContain('09:00 – 10:00')
    expect(roomCard.text()).toContain('产品评审')
    expect(wrapper.find('[data-testid="room-card-11"]').text()).toContain('当日暂无占用')
    expect(mocks.getMeetingRoomAvailabilityApi.mock.calls.map((call) => call.slice(0, 2))).toEqual([
      [10, tomorrow],
      [11, tomorrow],
    ])

    await wrapper.find('[data-testid="room-book-10"]').trigger('click')
    expect(wrapper.find('[data-testid="meeting-booking-modal"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="booking-room-brief"]').text()).toContain('云杉会议室')

    // 空主题提交被前端拦截
    await wrapper.find('form[data-testid="meeting-booking-modal"]').trigger('submit')
    expect(wrapper.find('[data-testid="booking-error-title"]').text()).toBe('请填写会议主题')
    expect(mocks.createMeetingBookingApi).not.toHaveBeenCalled()

    // 修改日期时刷新占用时段
    const otherDate = dateStringFrom(new Date(), 3)
    const dateInput = wrapper.find('[data-testid="booking-date"]')
    await dateInput.setValue(otherDate)
    await flushPromises()
    expect(mocks.getMeetingRoomAvailabilityApi.mock.calls.some((call) => call[0] === 10 && call[1] === otherDate)).toBe(
      true,
    )

    await wrapper.find('[data-testid="booking-title"]').setValue('  新周会  ')
    await wrapper.find('[data-testid="booking-attendees"]').setValue('5')
    await wrapper.find('[data-testid="booking-purpose"]').setValue('  评审路线图  ')
    await wrapper.find('[data-testid="booking-start"]').setValue('09:00')
    await wrapper.find('[data-testid="booking-end"]').setValue('10:30')

    const availabilityCallsBefore = mocks.getMeetingRoomAvailabilityApi.mock.calls.length
    await wrapper.find('form[data-testid="meeting-booking-modal"]').trigger('submit')
    await flushPromises()

    expect(mocks.createMeetingBookingApi).toHaveBeenCalledTimes(1)
    expect(mocks.createMeetingBookingApi).toHaveBeenCalledWith({
      roomId: 10,
      title: '新周会',
      purpose: '评审路线图',
      attendeeCount: 5,
      startTime: `${otherDate}T09:00:00`,
      endTime: `${otherDate}T10:30:00`,
    })
    expect(wrapper.find('[data-testid="meeting-booking-modal"]').exists()).toBe(false)
    expect(useToast().toasts.value[0]?.title).toBe('会议室预约成功')
    // 提交成功后刷新当前日期占用
    expect(mocks.getMeetingRoomAvailabilityApi.mock.calls.length).toBeGreaterThan(availabilityCallsBefore)
  })

  it('提交冲突时在弹窗内展示服务端错误并保留表单', async () => {
    mocks.createMeetingBookingApi.mockRejectedValueOnce(
      new ApiError('该时间段与已有预约冲突（09:00-10:00），请选择其他时间', 409, 40900),
    )
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    await wrapper.find('[data-testid="room-book-10"]').trigger('click')
    await wrapper.find('[data-testid="booking-title"]').setValue('冲突会议')
    await wrapper.find('form[data-testid="meeting-booking-modal"]').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[data-testid="meeting-booking-modal"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="booking-server-error"]').text()).toContain('该时间段与已有预约冲突')
    expect((wrapper.find('[data-testid="booking-title"]').element as HTMLInputElement).value).toBe('冲突会议')
  })

  it('加载会议室失败展示错误并可重试', async () => {
    mocks.listMeetingRoomsApi.mockRejectedValueOnce(new ApiError('会议室服务暂不可用', 500, 50000))
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    expect(wrapper.find('[data-testid="book-error"]').text()).toContain('会议室服务暂不可用')

    await wrapper.find('[data-testid="book-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="book-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="room-card-10"]').exists()).toBe(true)
  })

  it('按关键字查询与重置会议室', async () => {
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    await wrapper.find('[data-testid="book-room-keyword"]').setValue('  松风  ')
    await wrapper.find('[data-testid="book-room-search"]').trigger('click')
    await flushPromises()
    expect(mocks.listMeetingRoomsApi).toHaveBeenLastCalledWith('松风', expect.anything())

    await wrapper.find('[data-testid="book-room-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.listMeetingRoomsApi).toHaveBeenLastCalledWith(undefined, expect.anything())
  })
})

describe('MeetingRoomView 我的预约', () => {
  it('切换页签加载我的预约，筛选、查看详情并取消', async () => {
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    await wrapper.find('[data-testid="meeting-tab-mine"]').trigger('click')
    await flushPromises()

    expect(mocks.listMeetingBookingsApi).toHaveBeenCalledWith(
      expect.objectContaining({
        scope: 'MINE',
        status: 'ALL',
        page: 1,
        size: 8,
        keyword: undefined,
        date: undefined,
      }),
      expect.anything(),
    )
    expect(wrapper.find('[data-testid="booking-card-101"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="booking-card-102"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="booking-card-101"]').text()).toContain('云杉会议室')
    expect(wrapper.find('[data-testid="booking-card-101"]').text()).toContain('09:00 – 10:00')
    expect(wrapper.find('[data-testid="booking-cancel-101"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="booking-cancel-102"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="my-pagination-info"]').text()).toContain('共 2 条')

    // 查看详情并直接从详情发起取消
    await wrapper.find('[data-testid="booking-detail-101"]').trigger('click')
    await flushPromises()
    expect(mocks.getMeetingBookingApi).toHaveBeenCalledWith(101, expect.anything())
    const detail = wrapper.find('[data-testid="booking-detail-modal"]')
    expect(detail.exists()).toBe(true)
    expect(detail.text()).toContain('MB-20261225-00000001')
    expect(detail.text()).toContain('产品评审')
    expect(detail.text()).toContain('云杉会议室 · 3F 东区 305')
    expect(detail.text()).toContain('评审路线图')
    expect(wrapper.find('[data-testid="detail-cancel-booking"]').exists()).toBe(true)

    await wrapper.find('[data-testid="detail-cancel-booking"]').trigger('click')
    expect(wrapper.find('[data-testid="booking-detail-modal"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="cancel-reason"]').exists()).toBe(true)

    await wrapper.find('[data-testid="cancel-reason"]').setValue('会议改期')
    const callsBeforeCancel = mocks.listMeetingBookingsApi.mock.calls.length
    await wrapper.find('#meeting-cancel-form').trigger('submit')
    await flushPromises()
    expect(mocks.cancelMeetingBookingApi).toHaveBeenCalledWith(101, '会议改期')
    expect(wrapper.find('[data-testid="cancel-reason"]').exists()).toBe(false)
    expect(useToast().toasts.value[0]?.title).toBe('预约已取消')
    expect(mocks.listMeetingBookingsApi.mock.calls.length).toBeGreaterThan(callsBeforeCancel)

    // 筛选与重置
    await wrapper.find('[data-testid="my-status"]').setValue('CANCELLED')
    await wrapper.find('[data-testid="my-date"]').setValue('2026-12-30')
    await wrapper.find('[data-testid="my-keyword"]').setValue(' 周会 ')
    await wrapper.find('[data-testid="meeting-panel-mine"] form').trigger('submit')
    await flushPromises()
    expect(mocks.listMeetingBookingsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        scope: 'MINE',
        page: 1,
        status: 'CANCELLED',
        keyword: '周会',
        date: '2026-12-30',
      }),
      expect.anything(),
    )

    await wrapper.find('[data-testid="my-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.listMeetingBookingsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        scope: 'MINE',
        page: 1,
        status: 'ALL',
        keyword: undefined,
        date: undefined,
      }),
      expect.anything(),
    )
  })

  it('取消失败时在弹窗内显示错误，空列表可跳转预约页签', async () => {
    mocks.listMeetingBookingsApi.mockResolvedValue(pageResult([BOOKING_OWN], 1, 8, 1))
    mocks.cancelMeetingBookingApi.mockRejectedValueOnce(new ApiError('预约状态已变更，请刷新后重试', 409, 40900))
    const wrapper = await mountView(BOOKER_PERMISSIONS)
    await wrapper.find('[data-testid="meeting-tab-mine"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-testid="booking-cancel-101"]').trigger('click')
    await wrapper.find('#meeting-cancel-form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="cancel-error"]').text()).toContain('预约状态已变更')
    expect(wrapper.find('[data-testid="cancel-reason"]').exists()).toBe(true)

    await wrapper.find('[data-testid="cancel-keep"]').trigger('click')
    mocks.listMeetingBookingsApi.mockResolvedValue(pageResult([], 1, 8, 0))
    await wrapper.find('[data-testid="my-reset"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="my-empty"]').exists()).toBe(true)
    await wrapper.find('[data-testid="my-go-book"]').trigger('click')
    expect(wrapper.find('[data-testid="meeting-tab-book"]').attributes('aria-selected')).toBe('true')
  })
})

describe('MeetingRoomView 管理页签', () => {
  it('展示全部预约与会议室设置，新建、编辑、启停与取消', async () => {
    mocks.listManageMeetingRoomsApi.mockResolvedValue([ROOM_A, { ...ROOM_B, status: 'DISABLED' }])
    const wrapper = await mountView(MANAGER_PERMISSIONS, 1)
    await wrapper.find('[data-testid="meeting-tab-manage"]').trigger('click')
    await flushPromises()

    expect(mocks.listMeetingBookingsApi).toHaveBeenCalledWith(
      expect.objectContaining({ scope: 'ALL', page: 1, size: 8, status: 'ALL' }),
      expect.anything(),
    )
    expect(mocks.listManageMeetingRoomsApi).toHaveBeenCalled()
    expect(wrapper.find('[data-testid="manage-booking-total"]').text()).toBe('2 条')
    expect(wrapper.find('[data-testid="manage-booking-101"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-booking-103"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-booking-room"]').findAll('option')).toHaveLength(3)
    expect(wrapper.find('[data-testid="manage-room-10"]').text()).toContain('云杉会议室')
    expect(wrapper.find('[data-testid="manage-room-11"]').text()).toContain('停用')

    // 新建会议室
    await wrapper.find('[data-testid="room-create"]').trigger('click')
    await wrapper.find('[data-testid="room-name"]').setValue(' 松风会议室 ')
    await wrapper.find('[data-testid="room-location"]').setValue(' 2F 201 ')
    await wrapper.find('[data-testid="room-capacity"]').setValue('6')
    await wrapper.find('[data-testid="room-equipment"]').setValue(' 白板 ')
    await wrapper.find('[data-testid="room-sort"]').setValue('5')
    await wrapper.find('[data-testid="room-description"]').setValue(' 小型讨论室 ')
    const manageRoomCallsBeforeCreate = mocks.listManageMeetingRoomsApi.mock.calls.length
    await wrapper.find('form[data-testid="meeting-room-modal"]').trigger('submit')
    await flushPromises()
    expect(mocks.createMeetingRoomApi).toHaveBeenCalledWith({
      name: '松风会议室',
      location: '2F 201',
      capacity: 6,
      equipment: '白板',
      description: '小型讨论室',
      status: 'ENABLED',
      sortOrder: 5,
    })
    expect(wrapper.find('form[data-testid="meeting-room-modal"]').exists()).toBe(false)
    expect(mocks.listManageMeetingRoomsApi.mock.calls.length).toBeGreaterThan(manageRoomCallsBeforeCreate)

    // 编辑会议室
    await wrapper.find('[data-testid="room-edit-10"]').trigger('click')
    expect((wrapper.find('[data-testid="room-name"]').element as HTMLInputElement).value).toBe('云杉会议室')
    await wrapper.find('[data-testid="room-name"]').setValue('云杉会议室（新）')
    await wrapper.find('form[data-testid="meeting-room-modal"]').trigger('submit')
    await flushPromises()
    expect(mocks.updateMeetingRoomApi).toHaveBeenCalledWith(
      10,
      expect.objectContaining({
        name: '云杉会议室（新）',
        location: '3F 东区 305',
        capacity: 10,
        status: 'ENABLED',
        sortOrder: 0,
      }),
    )

    // 快捷启用停用会议室
    const updateCallsBeforeToggle = mocks.updateMeetingRoomApi.mock.calls.length
    await wrapper.find('[data-testid="room-toggle-11"]').trigger('click')
    await flushPromises()
    expect(mocks.updateMeetingRoomApi.mock.calls.length).toBe(updateCallsBeforeToggle + 1)
    expect(mocks.updateMeetingRoomApi).toHaveBeenLastCalledWith(
      11,
      expect.objectContaining({ name: '松风会议室', status: 'ENABLED', capacity: 4, sortOrder: 5 }),
    )

    // 管理端取消任意预约
    await wrapper.find('[data-testid="manage-booking-cancel-101"]').trigger('click')
    await wrapper.find('#meeting-cancel-form').trigger('submit')
    await flushPromises()
    expect(mocks.cancelMeetingBookingApi).toHaveBeenCalledWith(101, '')
    expect(wrapper.find('[data-testid="cancel-reason"]').exists()).toBe(false)

    // 管理端筛选
    await wrapper.find('[data-testid="manage-booking-status"]').setValue('CANCELLED')
    await wrapper.find('[data-testid="manage-booking-date"]').setValue('2026-12-26')
    await wrapper.find('[data-testid="manage-booking-room"]').setValue('10')
    await wrapper.find('[data-testid="manage-booking-keyword"]').setValue(' 评审 ')
    await wrapper.find('[data-testid="manage-bookings-section"] form').trigger('submit')
    await flushPromises()
    expect(mocks.listMeetingBookingsApi).toHaveBeenLastCalledWith(
      expect.objectContaining({
        scope: 'ALL',
        page: 1,
        status: 'CANCELLED',
        date: '2026-12-26',
        roomId: 10,
        keyword: '评审',
      }),
      expect.anything(),
    )
  })

  it('仅会议室管理权限时只展示会议室设置，不加载全部预约', async () => {
    const wrapper = await mountView([MEETING_PERMISSIONS.roomList, MEETING_PERMISSIONS.roomManage], 1)
    await wrapper.find('[data-testid="meeting-tab-manage"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="manage-rooms-section"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="manage-bookings-section"]').exists()).toBe(false)
    expect(mocks.listMeetingBookingsApi).not.toHaveBeenCalled()
  })
})

describe('MeetingRoomView 权限空态', () => {
  it('无任何会议室权限时显示提示且不请求接口', async () => {
    const wrapper = await mountView([])
    expect(wrapper.find('[data-testid="meeting-no-permission"]').text()).toContain('暂无可访问的会议室功能')
    expect(wrapper.find('[data-testid="meeting-tab-book"]').exists()).toBe(false)
    expect(mocks.listMeetingRoomsApi).not.toHaveBeenCalled()
    expect(mocks.listMeetingBookingsApi).not.toHaveBeenCalled()
  })
})