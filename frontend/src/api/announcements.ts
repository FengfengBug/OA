import { apiRequest } from './http'
import type { PageResult } from './types'

export type { PageResult } from './types'

export type AnnouncementCategory = 'NOTICE' | 'POLICY' | 'ACTIVITY' | 'SYSTEM'
export type AnnouncementPriority = 'NORMAL' | 'IMPORTANT' | 'URGENT'
export type AnnouncementStatus = 'DRAFT' | 'PUBLISHED' | 'WITHDRAWN'
export type AnnouncementReadStatus = 'ALL' | 'READ' | 'UNREAD'

export interface AnnouncementSummary {
  id: number
  noticeNo: string
  title: string
  summary: string | null
  category: AnnouncementCategory
  priority: AnnouncementPriority
  pinned: boolean
  status: AnnouncementStatus
  publisherName: string
  publishedAt: string | null
  createdAt: string
  read: boolean
  readAt: string | null
}

export interface AnnouncementDetail {
  id: number
  noticeNo: string
  title: string
  category: AnnouncementCategory
  priority: AnnouncementPriority
  pinned: boolean
  summary: string | null
  content: string
  status: AnnouncementStatus
  publisherId: number
  publisherName: string
  publishedAt: string | null
  withdrawnAt: string | null
  withdrawnBy: number | null
  withdrawReason: string | null
  createdAt: string
  updatedAt: string
  read: boolean
  readAt: string | null
}

export interface AnnouncementOverview {
  publishedCount: number
  readCount: number
  unreadCount: number
  urgentUnreadCount: number
}

export interface AnnouncementReadResult {
  noticeId: number
  readAt: string
  alreadyRead: boolean
}

export interface AnnouncementReadAllResult {
  markedCount: number
  unreadCount: number
}

export interface AnnouncementManageSummary {
  id: number
  noticeNo: string
  title: string
  summary: string | null
  category: AnnouncementCategory
  priority: AnnouncementPriority
  pinned: boolean
  status: AnnouncementStatus
  publisherId: number
  publisherName: string
  publishedAt: string | null
  withdrawnAt: string | null
  createdAt: string
  updatedAt: string
  totalRecipients: number
  readCount: number
  unreadCount: number
  readRate: number
}

export interface AnnouncementStats {
  noticeId: number
  noticeNo: string
  title: string
  status: AnnouncementStatus
  publisherName: string
  publishedAt: string | null
  withdrawnAt: string | null
  totalRecipients: number
  readCount: number
  unreadCount: number
  readRate: number
}

export interface AnnouncementRecipient {
  userId: number
  username: string
  realName: string
  deptName: string | null
  read: boolean
  readAt: string | null
}

export interface AnnouncementQuery {
  page?: number
  size?: number
  category?: AnnouncementCategory | ''
  priority?: AnnouncementPriority | ''
  readStatus?: AnnouncementReadStatus
  keyword?: string
}

export interface AnnouncementManageQuery {
  page?: number
  size?: number
  status?: AnnouncementStatus | ''
  category?: AnnouncementCategory | ''
  priority?: AnnouncementPriority | ''
  keyword?: string
}

export interface AnnouncementReaderQuery {
  page?: number
  size?: number
  readStatus?: AnnouncementReadStatus
  keyword?: string
}

export interface SaveAnnouncementPayload {
  title: string
  category: AnnouncementCategory
  priority: AnnouncementPriority
  pinned: boolean
  summary?: string
  content: string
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

export function listAnnouncementsApi(
  query: AnnouncementQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<AnnouncementSummary>> {
  return apiRequest<PageResult<AnnouncementSummary>>(
    withQuery('/announcements', { ...query, readStatus: query.readStatus && query.readStatus !== 'ALL' ? query.readStatus : undefined }),
    { signal },
  )
}

export function getAnnouncementOverviewApi(signal?: AbortSignal): Promise<AnnouncementOverview> {
  return apiRequest<AnnouncementOverview>('/announcements/overview', { signal })
}

export function getAnnouncementDetailApi(id: number): Promise<AnnouncementDetail> {
  return apiRequest<AnnouncementDetail>(`/announcements/${id}`)
}

export function markAnnouncementReadApi(id: number): Promise<AnnouncementReadResult> {
  return apiRequest<AnnouncementReadResult>(`/announcements/${id}/read`, { method: 'POST' })
}

export function markAllAnnouncementsReadApi(): Promise<AnnouncementReadAllResult> {
  return apiRequest<AnnouncementReadAllResult>('/announcements/read-all', { method: 'POST' })
}

export function createAnnouncementApi(payload: SaveAnnouncementPayload): Promise<AnnouncementDetail> {
  return apiRequest<AnnouncementDetail>('/announcements', { method: 'POST', body: payload })
}

export function updateAnnouncementApi(
  id: number,
  payload: SaveAnnouncementPayload,
): Promise<AnnouncementDetail> {
  return apiRequest<AnnouncementDetail>(`/announcements/${id}`, { method: 'PUT', body: payload })
}

export function publishAnnouncementApi(id: number): Promise<AnnouncementDetail> {
  return apiRequest<AnnouncementDetail>(`/announcements/${id}/publish`, { method: 'POST' })
}

export function withdrawAnnouncementApi(
  id: number,
  reason?: string,
): Promise<AnnouncementDetail> {
  const trimmed = reason?.trim()
  return apiRequest<AnnouncementDetail>(`/announcements/${id}/withdraw`, {
    method: 'POST',
    body: trimmed ? { reason: trimmed } : {},
  })
}

export function deleteAnnouncementApi(id: number): Promise<void> {
  return apiRequest<void>(`/announcements/${id}`, { method: 'DELETE' })
}

export function listManageAnnouncementsApi(
  query: AnnouncementManageQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<AnnouncementManageSummary>> {
  return apiRequest<PageResult<AnnouncementManageSummary>>(
    withQuery('/announcements/manage', query),
    { signal },
  )
}

export function getAnnouncementStatsApi(id: number): Promise<AnnouncementStats> {
  return apiRequest<AnnouncementStats>(`/announcements/${id}/stats`)
}

export function listAnnouncementReadersApi(
  id: number,
  query: AnnouncementReaderQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<AnnouncementRecipient>> {
  return apiRequest<PageResult<AnnouncementRecipient>>(
    withQuery(`/announcements/${id}/readers`, {
      ...query,
      readStatus: query.readStatus && query.readStatus !== 'ALL' ? query.readStatus : undefined,
    }),
    { signal },
  )
}