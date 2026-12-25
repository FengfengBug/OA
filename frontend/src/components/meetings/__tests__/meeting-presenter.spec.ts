import { describe, expect, it } from 'vitest'
import {
  BOOKING_STATUS_FILTER_OPTIONS,
  MEETING_LIMITS,
  MEETING_PERMISSIONS,
  ROOM_STATUS_OPTIONS,
  bookingFormFromRoom,
  bookingStatusLabel,
  bookingStatusTone,
  canCancelBooking,
  dateStringFrom,
  formatClock,
  formatDateLabel,
  formatMeetingDateTime,
  formatTimeRange,
  isValidClock,
  isValidDateString,
  roomFormFromView,
  roomStatusLabel,
  roomUpdatePayload,
  toDateTimeInputValue,
  validateBookingForm,
  validateCancelReason,
  validateRoomForm,
} from '../meeting-presenter'
import type { MeetingBookingView, MeetingRoomView } from '@/api/meetings'

const NOW = new Date(2026, 11, 25, 10, 0, 0)

function makeRoom(overrides: Partial<MeetingRoomView> = {}): MeetingRoomView {
  return {
    id: 10,
    name: '云杉会议室',
    location: '3F 东区 305',
    capacity: 10,
    equipment: '4K 电视、白板',
    description: '适合评审',
    status: 'ENABLED',
    sortOrder: 3,
    createdAt: '2026-12-25T09:00:00',
    updatedAt: '2026-12-25T09:00:00',
    ...overrides,
  }
}

function makeBooking(overrides: Partial<MeetingBookingView> = {}): MeetingBookingView {
  return {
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
    ...overrides,
  }
}

describe('meeting-presenter', () => {
  it('声明会议室六个按钮权限与选项常量', () => {
    expect(MEETING_PERMISSIONS).toEqual({
      roomList: 'collaboration:meeting:room:list',
      roomManage: 'collaboration:meeting:room:manage',
      bookingList: 'collaboration:meeting:booking:list',
      bookingManage: 'collaboration:meeting:booking:manage',
      bookingCreate: 'collaboration:meeting:booking:create',
      bookingCancel: 'collaboration:meeting:booking:cancel',
    })
    expect(ROOM_STATUS_OPTIONS.map((item) => item.value)).toEqual(['ENABLED', 'DISABLED'])
    expect(BOOKING_STATUS_FILTER_OPTIONS.map((item) => item.value)).toEqual(['ALL', 'BOOKED', 'CANCELLED'])
    expect(MEETING_LIMITS.maxDurationMinutes).toBe(720)
  })

  it('转换状态标签与色调', () => {
    expect(roomStatusLabel('ENABLED')).toBe('可用')
    expect(roomStatusLabel('DISABLED')).toBe('停用')
    expect(roomStatusLabel(null)).toBe('未知')
    expect(bookingStatusLabel('BOOKED')).toBe('已预约')
    expect(bookingStatusLabel('CANCELLED')).toBe('已取消')
    expect(bookingStatusTone('BOOKED')).toBe('booked')
    expect(bookingStatusTone('CANCELLED')).toBe('cancelled')
    expect(bookingStatusTone(undefined)).toBe('booked')
  })

  it('格式化本地日期时间、时钟与时段', () => {
    expect(formatMeetingDateTime('2026-12-26T09:00:00')).toBe('2026-12-26 09:00')
    expect(formatMeetingDateTime('2026-12-26 09:05:30')).toBe('2026-12-26 09:05')
    expect(formatMeetingDateTime(null)).toBe('—')
    expect(formatMeetingDateTime('not-a-date')).toBe('—')
    expect(formatClock('2026-12-26T09:30:00')).toBe('09:30')
    expect(formatClock(null)).toBe('—')
    expect(formatTimeRange('2026-12-26T09:00:00', '2026-12-26T10:30:00')).toBe('09:00 – 10:30')
    expect(formatTimeRange('2026-12-26T23:00:00', '2026-12-27T01:00:00')).toBe(
      '2026-12-26 23:00 – 2026-12-27 01:00',
    )
    expect(formatTimeRange(null, '2026-12-26T10:00:00')).toBe('—')
    expect(toDateTimeInputValue('2026-12-26T09:00:00')).toBe('2026-12-26T09:00')
    expect(toDateTimeInputValue('bad')).toBe('')
    expect(formatDateLabel('2026-12-26')).toBe('2026-12-26 周六')
    expect(formatDateLabel('bad')).toBe('bad')
    expect(formatDateLabel(null)).toBe('—')
  })

  it('按本地时间计算日期字符串与合法性', () => {
    expect(dateStringFrom(NOW)).toBe('2026-12-25')
    expect(dateStringFrom(NOW, 1)).toBe('2026-12-26')
    expect(dateStringFrom(NOW, -1)).toBe('2026-12-24')
    expect(isValidDateString('2026-12-26')).toBe(true)
    expect(isValidDateString('2026-02-30')).toBe(false)
    expect(isValidDateString('2026/12/26')).toBe(false)
    expect(isValidClock('09:30')).toBe(true)
    expect(isValidClock('24:00')).toBe(false)
    expect(isValidClock('9:30')).toBe(false)
  })

  it('判断预约取消权限', () => {
    const own = makeBooking()
    const other = makeBooking({ organizerId: 99 })
    const cancelled = makeBooking({ status: 'CANCELLED' })
    expect(canCancelBooking(own, 11, false)).toBe(true)
    expect(canCancelBooking(own, 11, true)).toBe(true)
    expect(canCancelBooking(other, 11, false)).toBe(false)
    expect(canCancelBooking(other, 11, true)).toBe(true)
    expect(canCancelBooking(cancelled, 11, true)).toBe(false)
    expect(canCancelBooking(null, 11, true)).toBe(false)
  })

  it('校验会议室表单并生成请求载荷', () => {
    const valid = validateRoomForm({
      name: '  云杉会议室  ',
      location: ' 3F 东区 305 ',
      capacity: '12',
      equipment: ' 4K 电视 ',
      description: '  ',
      status: 'ENABLED',
      sortOrder: '-5',
    })
    expect(valid.valid).toBe(true)
    expect(valid.errors).toEqual({})
    expect(valid.payload).toEqual({
      name: '云杉会议室',
      location: '3F 东区 305',
      capacity: 12,
      equipment: '4K 电视',
      description: undefined,
      status: 'ENABLED',
      sortOrder: -5,
    })

    const emptySort = validateRoomForm({
      name: '室',
      location: '1F',
      capacity: '1',
      equipment: '',
      description: '',
      status: 'DISABLED',
      sortOrder: '',
    })
    expect(emptySort.valid).toBe(true)
    expect(emptySort.payload?.sortOrder).toBe(0)

    const invalid = validateRoomForm({
      name: ' ',
      location: ' ',
      capacity: 'abc',
      equipment: '设'.repeat(256),
      description: '说'.repeat(501),
      status: 'PAUSED' as 'ENABLED',
      sortOrder: '10000',
    })
    expect(invalid.valid).toBe(false)
    expect(invalid.payload).toBeNull()
    expect(Object.keys(invalid.errors).sort()).toEqual(
      ['capacity', 'description', 'equipment', 'location', 'name', 'sortOrder', 'status'].sort(),
    )
    expect(validateRoomForm({ ...emptySortForm(), capacity: '0' }).errors.capacity).toContain('1–500')
    expect(validateRoomForm({ ...emptySortForm(), capacity: '501' }).errors.capacity).toContain('1–500')
    expect(validateRoomForm({ ...emptySortForm(), name: '名'.repeat(65) }).errors.name).toContain('64')
    expect(validateRoomForm({ ...emptySortForm(), sortOrder: '1.5' }).errors.sortOrder).toContain('整数')
  })

  it('由会议室视图还原表单并生成启停更新载荷', () => {
    const room = makeRoom()
    expect(roomFormFromView(room)).toEqual({
      name: '云杉会议室',
      location: '3F 东区 305',
      capacity: '10',
      equipment: '4K 电视、白板',
      description: '适合评审',
      status: 'ENABLED',
      sortOrder: '3',
    })
    expect(roomFormFromView(null)).toMatchObject({ name: '', capacity: '10', status: 'ENABLED' })
    expect(roomUpdatePayload(room, { status: 'DISABLED' })).toEqual({
      name: '云杉会议室',
      location: '3F 东区 305',
      capacity: 10,
      equipment: '4K 电视、白板',
      description: '适合评审',
      status: 'DISABLED',
      sortOrder: 3,
    })
    expect(roomUpdatePayload(makeRoom({ equipment: null, description: null }))).toMatchObject({
      equipment: undefined,
      description: undefined,
    })
  })

  it('校验预约表单：有效提交与日期时长时间顺序', () => {
    const form = {
      ...bookingFormFromRoom(10, '2026-12-26', { startTime: '09:00', endTime: '10:30' }),
      title: '  产品周会  ',
      purpose: '  评审路线图  ',
      attendeeCount: '8',
    }
    const valid = validateBookingForm(form, 10, NOW)
    expect(valid.valid).toBe(true)
    expect(valid.payload).toEqual({
      roomId: 10,
      title: '产品周会',
      purpose: '评审路线图',
      attendeeCount: 8,
      startTime: '2026-12-26T09:00:00',
      endTime: '2026-12-26T10:30:00',
    })

    const minimal = validateBookingForm(
      { ...bookingFormFromRoom(10, '2026-12-26'), title: '周会' },
      10,
      NOW,
    )
    expect(minimal.valid).toBe(true)
    expect(minimal.payload).toMatchObject({ purpose: undefined, attendeeCount: undefined })

    const exact12 = validateBookingForm(
      { ...bookingFormFromRoom(10, '2026-12-26', { startTime: '08:00', endTime: '20:00' }), title: '全天' },
      10,
      NOW,
    )
    expect(exact12.valid).toBe(true)
  })

  it('预约表单校验错误覆盖必填、长度、容量、时段与时长', () => {
    const base = { ...bookingFormFromRoom(10, '2026-12-26'), title: '周会' }
    expect(validateBookingForm({ ...base, roomId: null }, 10, NOW).errors.roomId).toBeTruthy()
    expect(validateBookingForm({ ...base, title: ' ' }, 10, NOW).errors.title).toBe('请填写会议主题')
    expect(validateBookingForm({ ...base, title: '题'.repeat(101) }, 10, NOW).errors.title).toContain('100')
    expect(validateBookingForm({ ...base, purpose: '说'.repeat(501) }, 10, NOW).errors.purpose).toContain('500')
    expect(validateBookingForm({ ...base, attendeeCount: 'x' }, 10, NOW).errors.attendeeCount).toContain('正整数')
    expect(validateBookingForm({ ...base, attendeeCount: '0' }, 10, NOW).errors.attendeeCount).toContain('1–500')
    expect(validateBookingForm({ ...base, attendeeCount: '501' }, 10, NOW).errors.attendeeCount).toContain('1–500')
    expect(validateBookingForm({ ...base, attendeeCount: '11' }, 10, NOW).errors.attendeeCount).toContain(
      '不能超过会议室容量（10 人）',
    )
    expect(validateBookingForm({ ...base, date: '2026-02-30' }, 10, NOW).errors.date).toBeTruthy()
    expect(validateBookingForm({ ...base, startTime: 'bad' }, 10, NOW).errors.startTime).toBeTruthy()
    expect(validateBookingForm({ ...base, endTime: '25:00' }, 10, NOW).errors.endTime).toBeTruthy()
    expect(
      validateBookingForm(
        { ...base, startTime: '10:00', endTime: '10:00' } as typeof base,
        10,
        NOW,
      ).errors.endTime,
    ).toBe('结束时间必须晚于开始时间')
    expect(
      validateBookingForm(
        { ...base, startTime: '11:00', endTime: '10:00' } as typeof base,
        10,
        NOW,
      ).errors.endTime,
    ).toBe('结束时间必须晚于开始时间')
    expect(
      validateBookingForm(
        { ...base, startTime: '08:00', endTime: '20:01' } as typeof base,
        10,
        NOW,
      ).errors.endTime,
    ).toBe('单次预约时长不能超过 12 小时')
    expect(
      validateBookingForm(
        { ...base, date: '2026-12-25', startTime: '09:00', endTime: '10:00' } as typeof base,
        10,
        NOW,
      ).errors.startTime,
    ).toBe('预约开始时间必须晚于当前时间')
    expect(validateBookingForm({ ...base, date: '2026-12-26', startTime: '10:00', endTime: '11:00' }, 10, NOW).valid)
      .toBe(true)
  })

  it('兼容数字输入 v-model 自动转成的 number 值', () => {
    const room = validateRoomForm({
      name: '云杉会议室',
      location: '3F 东区 305',
      capacity: 10,
      equipment: '',
      description: '',
      status: 'ENABLED',
      sortOrder: 0,
    })
    expect(room.valid).toBe(true)
    expect(room.payload).toMatchObject({ capacity: 10, sortOrder: 0 })

    const booking = validateBookingForm(
      {
        ...bookingFormFromRoom(10, '2026-12-26'),
        title: '数字人数会议',
        attendeeCount: 8,
      },
      10,
      NOW,
    )
    expect(booking.valid).toBe(true)
    expect(booking.payload?.attendeeCount).toBe(8)
  })

  it('校验取消原因长度', () => {
    expect(validateCancelReason('')).toBe('')
    expect(validateCancelReason('因'.repeat(200))).toBe('')
    expect(validateCancelReason('因'.repeat(201))).toContain('200')
  })
})

function emptySortForm() {
  return {
    name: '室',
    location: '1F',
    capacity: '10',
    equipment: '',
    description: '',
    status: 'ENABLED' as const,
    sortOrder: '0',
  }
}