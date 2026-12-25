import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  createAnnouncementApi,
  deleteAnnouncementApi,
  getAnnouncementDetailApi,
  getAnnouncementOverviewApi,
  getAnnouncementStatsApi,
  listAnnouncementReadersApi,
  listAnnouncementsApi,
  listManageAnnouncementsApi,
  markAllAnnouncementsReadApi,
  markAnnouncementReadApi,
  publishAnnouncementApi,
  updateAnnouncementApi,
  withdrawAnnouncementApi,
} from '@/api/announcements'

interface FetchCall {
  url: string
  method: string
  body: unknown
}

const calls: FetchCall[] = []
const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
  const url = String(input)
  const method = init?.method ?? 'GET'
  const body = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined
  calls.push({ url, method, body })
  return new Response(
    JSON.stringify({ code: 0, message: 'ok', data: { ok: true }, timestamp: '2026-12-25T00:00:00Z' }),
    { status: 200, headers: { 'Content-Type': 'application/json' } },
  )
})

beforeEach(() => {
  calls.length = 0
  fetchMock.mockClear()
  vi.stubGlobal('fetch', fetchMock)
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('announcements API', () => {
  it('builds reader list query and omits ALL read status', async () => {
    await listAnnouncementsApi({
      page: 2,
      size: 8,
      category: 'NOTICE',
      priority: 'URGENT',
      readStatus: 'ALL',
      keyword: '  放假  ',
    })
    expect(calls[0]!.url).toBe(
      '/api/v1/announcements?page=2&size=8&category=NOTICE&priority=URGENT&keyword=%E6%94%BE%E5%81%87',
    )
    expect(calls[0]!.method).toBe('GET')

    await listAnnouncementsApi({ readStatus: 'UNREAD' })
    expect(calls[1]!.url).toBe('/api/v1/announcements?readStatus=UNREAD')
  })

  it('calls overview, detail, mark read and mark all read endpoints', async () => {
    await getAnnouncementOverviewApi()
    await getAnnouncementDetailApi(9)
    await markAnnouncementReadApi(9)
    await markAllAnnouncementsReadApi()
    expect(calls.map((call) => `${call.method} ${call.url}`)).toEqual([
      'GET /api/v1/announcements/overview',
      'GET /api/v1/announcements/9',
      'POST /api/v1/announcements/9/read',
      'POST /api/v1/announcements/read-all',
    ])
  })

  it('sends create, update, publish, withdraw and delete requests', async () => {
    const payload = {
      title: '放假通知',
      category: 'NOTICE' as const,
      priority: 'IMPORTANT' as const,
      pinned: true,
      summary: '摘要',
      content: '正文',
    }
    await createAnnouncementApi(payload)
    await updateAnnouncementApi(5, payload)
    await publishAnnouncementApi(5)
    await withdrawAnnouncementApi(5, '  内容更新  ')
    await withdrawAnnouncementApi(5, '   ')
    await deleteAnnouncementApi(5)

    expect(calls.map((call) => `${call.method} ${call.url}`)).toEqual([
      'POST /api/v1/announcements',
      'PUT /api/v1/announcements/5',
      'POST /api/v1/announcements/5/publish',
      'POST /api/v1/announcements/5/withdraw',
      'POST /api/v1/announcements/5/withdraw',
      'DELETE /api/v1/announcements/5',
    ])
    expect(calls[0]!.body).toEqual(payload)
    expect(calls[1]!.body).toEqual(payload)
    expect(calls[3]!.body).toEqual({ reason: '内容更新' })
    expect(calls[4]!.body).toEqual({})
  })

  it('builds manage list, stats and readers endpoints', async () => {
    await listManageAnnouncementsApi({
      page: 1,
      size: 8,
      status: 'DRAFT',
      category: 'POLICY',
      priority: 'NORMAL',
      keyword: '元旦',
    })
    await getAnnouncementStatsApi(7)
    await listAnnouncementReadersApi(7, {
      page: 2,
      size: 10,
      readStatus: 'READ',
      keyword: '谢',
    })
    await listAnnouncementReadersApi(7, { readStatus: 'ALL', keyword: '  ' })

    expect(calls[0]!.url).toBe(
      '/api/v1/announcements/manage?page=1&size=8&status=DRAFT&category=POLICY&priority=NORMAL&keyword=%E5%85%83%E6%97%A6',
    )
    expect(calls[1]!.url).toBe('/api/v1/announcements/7/stats')
    expect(calls[2]!.url).toBe(
      '/api/v1/announcements/7/readers?page=2&size=10&readStatus=READ&keyword=%E8%B0%A2',
    )
    expect(calls[3]!.url).toBe('/api/v1/announcements/7/readers')
  })
})