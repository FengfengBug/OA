// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  getApprovalMetricsApi,
  getAttendanceDashboardApi,
  getExpenseRankingApi,
} from '@/api/dashboard'
import { clearSession, setSession } from '@/api/session'

interface CapturedCall {
  url: string
  method: string
  headers: Headers
  signal: AbortSignal | null | undefined
}

const calls: CapturedCall[] = []
let responder: (call: CapturedCall) => Response

const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
  const call: CapturedCall = {
    url: String(input),
    method: init?.method ?? 'GET',
    headers: new Headers(init?.headers),
    signal: init?.signal,
  }
  calls.push(call)
  return responder(call)
})

function jsonResponse(data: unknown, status = 200, code = 0, message = 'ok'): Response {
  return new Response(JSON.stringify({ code, message, data, timestamp: '2026-12-25T10:30:00' }), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

beforeEach(() => {
  calls.length = 0
  fetchMock.mockClear()
  responder = () => jsonResponse(null)
  vi.stubGlobal('fetch', fetchMock)
  setSession({ accessToken: 'token-1', refreshToken: 'refresh-1' })
})

afterEach(() => {
  clearSession()
  vi.unstubAllGlobals()
})

describe('dashboard API', () => {
  it('审批指标接口裁剪空白参数、编码查询参数并传递中止信号', async () => {
    const payload = { from: null, to: null, deptId: null, summary: {}, byProcess: [] }
    responder = () => jsonResponse(payload)
    const controller = new AbortController()

    const result = await getApprovalMetricsApi(
      { from: ' 2026-01-01 ', to: '2026-01-31', deptId: 12 },
      controller.signal,
    )

    expect(result).toEqual(payload)
    expect(calls[0]!.url).toBe(
      '/api/v1/dashboard/approval-metrics?from=2026-01-01&to=2026-01-31&deptId=12',
    )
    expect(calls[0]!.method).toBe('GET')
    expect(calls[0]!.headers.get('Authorization')).toBe('Bearer token-1')
    expect(calls[0]!.headers.get('Accept')).toBe('application/json')
    expect(calls[0]!.signal).toBe(controller.signal)

    await getApprovalMetricsApi({ from: '   ', to: undefined })
    expect(calls[1]!.url).toBe('/api/v1/dashboard/approval-metrics')
  })

  it('部门报销排行接口按参数构造 limit 与日期范围，缺省时不附带查询串', async () => {
    responder = () => jsonResponse({ records: [] })

    await getExpenseRankingApi({ from: '2026-02-01', to: '2026-02-28', limit: 20, deptId: 7 })

    expect(calls[0]!.url).toBe(
      '/api/v1/dashboard/expense-ranking?from=2026-02-01&to=2026-02-28&deptId=7&limit=20',
    )
    expect(calls[0]!.method).toBe('GET')

    await getExpenseRankingApi()
    expect(calls[1]!.url).toBe('/api/v1/dashboard/expense-ranking')
  })

  it('月度考勤接口构造月份参数并返回服务端业务错误', async () => {
    responder = () => jsonResponse({ month: '2026-12' })

    await getAttendanceDashboardApi({ month: '2026-12', deptId: 3 })

    expect(calls[0]!.url).toBe(
      '/api/v1/dashboard/attendance-monthly?month=2026-12&deptId=3',
    )

    responder = () =>
      jsonResponse(null, 403, 40300, '无权限访问数据看板')
    await expect(
      getAttendanceDashboardApi({ month: '2026-12' }),
    ).rejects.toMatchObject({
      status: 403,
      code: 40300,
      message: '无权限访问数据看板',
    })
  })
})