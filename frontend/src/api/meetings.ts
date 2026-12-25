import { apiRequest } from './http'
import type { PageResult } from './types'

export type { PageResult } from './types'

export type MeetingRoomStatus = 'ENABLED' | 'DISABLED'
export type MeetingBookingStatus = 'BOOKED' | 'CANCELLED'
export type MeetingBookingScope = 'MINE' | 'ALL'
export type MeetingBookingStatusFilter = 'ALL' | MeetingBookingStatus

export interface MeetingRoomView {
  id: number
  name: string
  location: string
  capacity: number
  equipment: string | null
  description: string | null
  status: MeetingRoomStatus
  sortOrder: number
  createdAt: string
  updatedAt: string
}

export interface MeetingBookingSlot {
  id: number
  bookingNo: string
  title: string
  organizerName: string
  startTime: string
  endTime: string
}

export interface MeetingRoomAvailability {
  roomId: number
  roomName: string
  location: string
  capacity: number
  equipment: string | null
  roomStatus: MeetingRoomStatus
  date: string
  bookings: MeetingBookingSlot[]
}

export interface MeetingBookingView {
  id: number
  bookingNo: string
  roomId: number
  roomName: string
  roomLocation: string
  roomCapacity: number
  title: string
  purpose: string | null
  attendeeCount: number | null
  organizerId: number
  organizerName: string
  startTime: string
  endTime: string
  status: MeetingBookingStatus
  cancelledAt: string | null
  cancelledBy: number | null
  cancelReason: string | null
  createdAt: string
  updatedAt: string
}

export interface SaveMeetingRoomPayload {
  name: string
  location: string
  capacity: number
  equipment?: string
  description?: string
  status?: MeetingRoomStatus
  sortOrder?: number
}

export interface CreateMeetingBookingPayload {
  roomId: number
  title: string
  purpose?: string
  attendeeCount?: number
  startTime: string
  endTime: string
}

export interface MeetingBookingQuery {
  page?: number
  size?: number
  scope?: MeetingBookingScope
  roomId?: number
  status?: MeetingBookingStatusFilter
  keyword?: string
  date?: string
}

function appendParams(params: URLSearchParams, query: object): void {
  for (const [key, value] of Object.entries(query)) {
    if (value === undefined || value === null) continue
    if (typeof value === 'string') {
      const trimmed = value.trim()
      if (trimmed) params.set(key, trimmed)
    } else {
      params.set(key, String(value))
    }
  }
}

function withQuery(path: string, query: object): string {
  const params = new URLSearchParams()
  appendParams(params, query)
  const search = params.toString()
  return search ? `${path}?${search}` : path
}

export function listMeetingRoomsApi(
  keyword?: string,
  signal?: AbortSignal,
): Promise<MeetingRoomView[]> {
  return apiRequest<MeetingRoomView[]>(withQuery('/meeting-rooms', { keyword }), { signal })
}

export function listManageMeetingRoomsApi(
  keyword?: string,
  signal?: AbortSignal,
): Promise<MeetingRoomView[]> {
  return apiRequest<MeetingRoomView[]>(withQuery('/meeting-rooms/manage', { keyword }), { signal })
}

export function getMeetingRoomApi(id: number, signal?: AbortSignal): Promise<MeetingRoomView> {
  return apiRequest<MeetingRoomView>(`/meeting-rooms/${id}`, { signal })
}

export function getMeetingRoomAvailabilityApi(
  id: number,
  date: string,
  signal?: AbortSignal,
): Promise<MeetingRoomAvailability> {
  return apiRequest<MeetingRoomAvailability>(withQuery(`/meeting-rooms/${id}/availability`, { date }), {
    signal,
  })
}

export function createMeetingRoomApi(payload: SaveMeetingRoomPayload): Promise<MeetingRoomView> {
  return apiRequest<MeetingRoomView>('/meeting-rooms', { method: 'POST', body: payload })
}

export function updateMeetingRoomApi(
  id: number,
  payload: SaveMeetingRoomPayload,
): Promise<MeetingRoomView> {
  return apiRequest<MeetingRoomView>(`/meeting-rooms/${id}`, { method: 'PUT', body: payload })
}

export function listMeetingBookingsApi(
  query: MeetingBookingQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<MeetingBookingView>> {
  return apiRequest<PageResult<MeetingBookingView>>(
    withQuery('/meeting-bookings', {
      ...query,
      status: query.status && query.status !== 'ALL' ? query.status : undefined,
    }),
    { signal },
  )
}

export function getMeetingBookingApi(id: number, signal?: AbortSignal): Promise<MeetingBookingView> {
  return apiRequest<MeetingBookingView>(`/meeting-bookings/${id}`, { signal })
}

export function createMeetingBookingApi(
  payload: CreateMeetingBookingPayload,
): Promise<MeetingBookingView> {
  return apiRequest<MeetingBookingView>('/meeting-bookings', { method: 'POST', body: payload })
}

export function cancelMeetingBookingApi(
  id: number,
  reason?: string,
): Promise<MeetingBookingView> {
  const trimmed = reason?.trim()
  return apiRequest<MeetingBookingView>(`/meeting-bookings/${id}/cancel`, {
    method: 'POST',
    body: trimmed ? { reason: trimmed } : {},
  })
}