import type {
  CreateMeetingBookingPayload,
  MeetingBookingStatus,
  MeetingBookingView,
  MeetingRoomStatus,
  MeetingRoomView,
  SaveMeetingRoomPayload,
} from '@/api/meetings'

export const MEETING_PERMISSIONS = {
  roomList: 'collaboration:meeting:room:list',
  roomManage: 'collaboration:meeting:room:manage',
  bookingList: 'collaboration:meeting:booking:list',
  bookingManage: 'collaboration:meeting:booking:manage',
  bookingCreate: 'collaboration:meeting:booking:create',
  bookingCancel: 'collaboration:meeting:booking:cancel',
} as const

export const MEETING_LIMITS = {
  roomName: 64,
  roomLocation: 128,
  roomEquipment: 255,
  roomDescription: 500,
  roomCapacityMin: 1,
  roomCapacityMax: 500,
  sortOrderMin: -9999,
  sortOrderMax: 9999,
  bookingTitle: 100,
  bookingPurpose: 500,
  attendeeMin: 1,
  attendeeMax: 500,
  cancelReason: 200,
  keyword: 64,
  maxDurationMinutes: 12 * 60,
  pageSize: 8,
  managePageSize: 8,
  maxPageSize: 100,
} as const

export interface MeetingOption<T extends string = string> {
  value: T
  label: string
}

export const ROOM_STATUS_OPTIONS: MeetingOption<MeetingRoomStatus>[] = [
  { value: 'ENABLED', label: '可用' },
  { value: 'DISABLED', label: '停用' },
]

export const BOOKING_STATUS_OPTIONS: MeetingOption<MeetingBookingStatus>[] = [
  { value: 'BOOKED', label: '已预约' },
  { value: 'CANCELLED', label: '已取消' },
]

export const BOOKING_STATUS_FILTER_OPTIONS: MeetingOption<'ALL' | MeetingBookingStatus>[] = [
  { value: 'ALL', label: '全部状态' },
  { value: 'BOOKED', label: '已预约' },
  { value: 'CANCELLED', label: '已取消' },
]

export const BOOKING_SCOPE_OPTIONS: MeetingOption<'MINE' | 'ALL'>[] = [
  { value: 'MINE', label: '我的预约' },
  { value: 'ALL', label: '全部预约' },
]

const ROOM_STATUS_LABEL: Record<string, string> = Object.fromEntries(
  ROOM_STATUS_OPTIONS.map((item) => [item.value, item.label]),
)
const BOOKING_STATUS_LABEL: Record<string, string> = Object.fromEntries(
  BOOKING_STATUS_OPTIONS.map((item) => [item.value, item.label]),
)

export function roomStatusLabel(value: string | null | undefined): string {
  return (value && ROOM_STATUS_LABEL[value]) || '未知'
}

export function bookingStatusLabel(value: string | null | undefined): string {
  return (value && BOOKING_STATUS_LABEL[value]) || '未知'
}

export type BookingStatusTone = 'booked' | 'cancelled'

export function bookingStatusTone(value: string | null | undefined): BookingStatusTone {
  return value === 'CANCELLED' ? 'cancelled' : 'booked'
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/** 展示本地时间 `YYYY-MM-DD HH:mm`；支持后端 ISO 本地时间字符串，空值/非法值返回 `—`。 */
export function formatMeetingDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(value)
  if (matched) return `${matched[1]} ${matched[2]}`
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}

export function formatClock(value: string | null | undefined): string {
  if (!value) return '—'
  const matched = /[T ](\d{2}:\d{2})/.exec(value)
  return matched ? matched[1] : '—'
}

/** 预约时段展示：同日显示 `HH:mm – HH:mm`，跨日显示完整起止时间。 */
export function formatTimeRange(
  start: string | null | undefined,
  end: string | null | undefined,
): string {
  if (!start || !end) return '—'
  const startDay = start.slice(0, 10)
  const endDay = end.slice(0, 10)
  if (startDay === endDay) return `${formatClock(start)} – ${formatClock(end)}`
  return `${formatMeetingDateTime(start)} – ${formatMeetingDateTime(end)}`
}

/** 本地日期字符串 `YYYY-MM-DD`，offsetDays 可为负/正。 */
export function dateStringFrom(date: Date, offsetDays = 0): string {
  const shifted = new Date(date.getFullYear(), date.getMonth(), date.getDate() + offsetDays)
  return `${shifted.getFullYear()}-${pad2(shifted.getMonth() + 1)}-${pad2(shifted.getDate())}`
}

export function todayDateString(offsetDays = 0): string {
  return dateStringFrom(new Date(), offsetDays)
}

const WEEKDAY_LABEL = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

/** 日期中文展示：`2026-12-26 周六`；非法输入原样返回或 `—`。 */
export function formatDateLabel(date: string | null | undefined): string {
  if (!date) return '—'
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!matched) return date
  const parsed = new Date(Number(matched[1]), Number(matched[2]) - 1, Number(matched[3]))
  if (Number.isNaN(parsed.getTime())) return date
  return `${date} ${WEEKDAY_LABEL[parsed.getDay()]}`
}

export function isValidDateString(value: string): boolean {
  const matched = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  if (!matched) return false
  const year = Number(matched[1])
  const month = Number(matched[2])
  const day = Number(matched[3])
  const parsed = new Date(year, month - 1, day)
  return (
    parsed.getFullYear() === year &&
    parsed.getMonth() === month - 1 &&
    parsed.getDate() === day
  )
}

export function isValidClock(value: string): boolean {
  return /^([01]\d|2[0-3]):[0-5]\d$/.test(value)
}

/** 将 `datetime-local` / 日期时间转为小时分钟输入值 `YYYY-MM-DDTHH:mm`。 */
export function toDateTimeInputValue(value: string | null | undefined): string {
  if (!value) return ''
  const matched = /^(\d{4}-\d{2}-\d{2})[T ](\d{2}:\d{2})/.exec(value)
  return matched ? `${matched[1]}T${matched[2]}` : ''
}

export function canCancelBooking(
  booking: MeetingBookingView | null | undefined,
  userId: number | null | undefined,
  canManage: boolean,
): boolean {
  if (!booking || booking.status !== 'BOOKED') return false
  return canManage || (userId !== null && userId !== undefined && booking.organizerId === userId)
}

// ---------------------------------------------------------------------------
// 会议室表单
// ---------------------------------------------------------------------------

export interface RoomFormState {
  name: string
  location: string
  capacity: string | number
  equipment: string
  description: string
  status: MeetingRoomStatus
  sortOrder: string | number
}

export type RoomFormField = keyof RoomFormState
export type RoomFormErrors = Partial<Record<RoomFormField, string>>

export interface RoomFormValidation {
  valid: boolean
  errors: RoomFormErrors
  payload: SaveMeetingRoomPayload | null
}

export function emptyRoomForm(): RoomFormState {
  return {
    name: '',
    location: '',
    capacity: '10',
    equipment: '',
    description: '',
    status: 'ENABLED',
    sortOrder: '0',
  }
}

export function roomFormFromView(room: MeetingRoomView | null | undefined): RoomFormState {
  if (!room) return emptyRoomForm()
  return {
    name: room.name,
    location: room.location,
    capacity: String(room.capacity),
    equipment: room.equipment ?? '',
    description: room.description ?? '',
    status: room.status,
    sortOrder: String(room.sortOrder),
  }
}

/** 将会议室视图转为更新请求（用于快捷启停，保留原排序值与资料）。 */
export function roomUpdatePayload(
  room: MeetingRoomView,
  overrides: Partial<SaveMeetingRoomPayload> = {},
): SaveMeetingRoomPayload {
  return {
    name: room.name,
    location: room.location,
    capacity: room.capacity,
    equipment: room.equipment ?? undefined,
    description: room.description ?? undefined,
    status: room.status,
    sortOrder: room.sortOrder,
    ...overrides,
  }
}

export function validateRoomForm(form: RoomFormState): RoomFormValidation {
  const errors: RoomFormErrors = {}
  const name = form.name.trim()
  const location = form.location.trim()
  const equipment = form.equipment.trim()
  const description = form.description.trim()
  const capacityText = String(form.capacity ?? '').trim()
  const sortText = String(form.sortOrder ?? '').trim()

  if (!name) errors.name = '请填写会议室名称'
  else if (name.length > MEETING_LIMITS.roomName) {
    errors.name = `会议室名称不能超过 ${MEETING_LIMITS.roomName} 个字符`
  }
  if (!location) errors.location = '请填写会议室位置'
  else if (location.length > MEETING_LIMITS.roomLocation) {
    errors.location = `会议室位置不能超过 ${MEETING_LIMITS.roomLocation} 个字符`
  }
  let capacity = 0
  if (!/^\d+$/.test(capacityText)) {
    errors.capacity = '容纳人数必须是正整数'
  } else {
    capacity = Number(capacityText)
    if (capacity < MEETING_LIMITS.roomCapacityMin || capacity > MEETING_LIMITS.roomCapacityMax) {
      errors.capacity = `容纳人数必须在 ${MEETING_LIMITS.roomCapacityMin}–${MEETING_LIMITS.roomCapacityMax} 之间`
    }
  }
  if (equipment.length > MEETING_LIMITS.roomEquipment) {
    errors.equipment = `设备说明不能超过 ${MEETING_LIMITS.roomEquipment} 个字符`
  }
  if (description.length > MEETING_LIMITS.roomDescription) {
    errors.description = `补充说明不能超过 ${MEETING_LIMITS.roomDescription} 个字符`
  }
  if (!ROOM_STATUS_OPTIONS.some((item) => item.value === form.status)) {
    errors.status = '请选择会议室状态'
  }
  let sortOrder = 0
  if (sortText) {
    if (!/^-?\d+$/.test(sortText)) {
      errors.sortOrder = '排序值必须是整数'
    } else {
      sortOrder = Number(sortText)
      if (sortOrder < MEETING_LIMITS.sortOrderMin || sortOrder > MEETING_LIMITS.sortOrderMax) {
        errors.sortOrder = `排序值必须在 ${MEETING_LIMITS.sortOrderMin}–${MEETING_LIMITS.sortOrderMax} 之间`
      }
    }
  }

  const valid = Object.keys(errors).length === 0
  return {
    valid,
    errors,
    payload: valid
      ? {
          name,
          location,
          capacity,
          equipment: equipment || undefined,
          description: description || undefined,
          status: form.status,
          sortOrder,
        }
      : null,
  }
}

// ---------------------------------------------------------------------------
// 预约表单
// ---------------------------------------------------------------------------

export interface BookingFormState {
  roomId: number | null
  title: string
  purpose: string
  attendeeCount: string | number
  date: string
  startTime: string
  endTime: string
}

export type BookingFormField = keyof BookingFormState
export type BookingFormErrors = Partial<Record<BookingFormField, string>>

export interface BookingFormValidation {
  valid: boolean
  errors: BookingFormErrors
  payload: CreateMeetingBookingPayload | null
}

export function emptyBookingForm(roomId: number | null = null, date = ''): BookingFormState {
  return {
    roomId,
    title: '',
    purpose: '',
    attendeeCount: '',
    date,
    startTime: '09:00',
    endTime: '10:00',
  }
}

export function bookingFormFromRoom(
  roomId: number,
  date: string,
  initial?: Partial<Pick<BookingFormState, 'startTime' | 'endTime'>>,
): BookingFormState {
  return {
    ...emptyBookingForm(roomId, date),
    startTime: initial?.startTime ?? '09:00',
    endTime: initial?.endTime ?? '10:00',
  }
}

export function validateBookingForm(
  form: BookingFormState,
  roomCapacity?: number | null,
  now: Date = new Date(),
): BookingFormValidation {
  const errors: BookingFormErrors = {}
  const title = form.title.trim()
  const purpose = form.purpose.trim()
  const attendeeText = String(form.attendeeCount ?? '').trim()

  if (form.roomId === null || form.roomId === undefined || form.roomId <= 0) {
    errors.roomId = '请选择会议室'
  }
  if (!title) errors.title = '请填写会议主题'
  else if (title.length > MEETING_LIMITS.bookingTitle) {
    errors.title = `会议主题不能超过 ${MEETING_LIMITS.bookingTitle} 个字符`
  }
  if (purpose.length > MEETING_LIMITS.bookingPurpose) {
    errors.purpose = `会议说明不能超过 ${MEETING_LIMITS.bookingPurpose} 个字符`
  }

  let attendeeCount: number | undefined
  if (attendeeText) {
    if (!/^\d+$/.test(attendeeText)) {
      errors.attendeeCount = '参会人数必须是正整数'
    } else {
      attendeeCount = Number(attendeeText)
      if (attendeeCount < MEETING_LIMITS.attendeeMin || attendeeCount > MEETING_LIMITS.attendeeMax) {
        errors.attendeeCount = `参会人数必须在 ${MEETING_LIMITS.attendeeMin}–${MEETING_LIMITS.attendeeMax} 之间`
      } else if (
        roomCapacity !== null &&
        roomCapacity !== undefined &&
        roomCapacity > 0 &&
        attendeeCount > roomCapacity
      ) {
        errors.attendeeCount = `参会人数不能超过会议室容量（${roomCapacity} 人）`
      }
    }
  }

  if (!isValidDateString(form.date)) {
    errors.date = '请选择有效的预约日期'
  }
  const startOk = isValidClock(form.startTime)
  const endOk = isValidClock(form.endTime)
  if (!startOk) errors.startTime = '请选择开始时间'
  if (!endOk) errors.endTime = '请选择结束时间'

  if (errors.date === undefined && startOk && endOk) {
    const start = new Date(`${form.date}T${form.startTime}:00`)
    const end = new Date(`${form.date}T${form.endTime}:00`)
    if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
      errors.date = '预约时间格式无效'
    } else if (end.getTime() <= start.getTime()) {
      errors.endTime = '结束时间必须晚于开始时间'
    } else if ((end.getTime() - start.getTime()) / 60000 > MEETING_LIMITS.maxDurationMinutes) {
      errors.endTime = '单次预约时长不能超过 12 小时'
    } else if (start.getTime() <= now.getTime()) {
      errors.startTime = '预约开始时间必须晚于当前时间'
    }
  }

  const valid = Object.keys(errors).length === 0
  return {
    valid,
    errors,
    payload:
      valid && form.roomId !== null
        ? {
            roomId: form.roomId,
            title,
            purpose: purpose || undefined,
            attendeeCount,
            startTime: `${form.date}T${form.startTime}:00`,
            endTime: `${form.date}T${form.endTime}:00`,
          }
        : null,
  }
}

export function validateCancelReason(reason: string): string {
  if (reason.trim().length > MEETING_LIMITS.cancelReason) {
    return `取消原因不能超过 ${MEETING_LIMITS.cancelReason} 个字符`
  }
  return ''
}

export function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && error.name === 'AbortError'
}

export function errorMessageOf(error: unknown, fallback = '操作失败，请稍后重试'): string {
  if (error instanceof Error && error.message.trim()) return error.message
  return fallback
}