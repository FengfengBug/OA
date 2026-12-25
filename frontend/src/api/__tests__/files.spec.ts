// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError, apiDownload } from '@/api/http'
import {
  deleteFileApi,
  downloadAttendanceTemplateApi,
  downloadFileApi,
  exportAnnualLeaveStatsApi,
  exportAttendanceRecordsApi,
  importAttendanceExcelApi,
  listFilesApi,
  uploadFileApi,
} from '@/api/files'
import { clearSession, setSession } from '@/api/session'

interface CapturedCall {
  url: string
  method: string
  headers: Headers
  body: BodyInit | null | undefined
}

const calls: CapturedCall[] = []
let responder: (call: CapturedCall) => Response

const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
  const call: CapturedCall = {
    url: String(input),
    method: init?.method ?? 'GET',
    headers: new Headers(init?.headers),
    body: init?.body,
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

describe('files API', () => {
  it('查询文件列表时构造查询参数并携带令牌', async () => {
    const page = { total: 1, page: 2, size: 10, records: [] }
    responder = () => jsonResponse(page)
    const result = await listFilesApi({
      keyword: '  合同  ',
      category: 'CONTRACT',
      page: 2,
      size: 10,
    })
    expect(result).toEqual(page)
    expect(calls[0]!.url).toBe(
      '/api/v1/files?keyword=%E5%90%88%E5%90%8C&category=CONTRACT&page=2&size=10',
    )
    expect(calls[0]!.headers.get('Authorization')).toBe('Bearer token-1')
    expect(calls[0]!.headers.get('Accept')).toBe('application/json')

    await listFilesApi({ category: '', keyword: '   ' })
    expect(calls[1]!.url).toBe('/api/v1/files')
  })

  it('上传文件使用 multipart 表单且不手动设置 Content-Type', async () => {
    const created = { id: 1, originalName: 'policy.pdf' }
    responder = () => jsonResponse(created)
    const file = new File(['hello'], 'policy.pdf', { type: 'application/pdf' })
    const result = await uploadFileApi({ file, category: 'CONTRACT', remark: '  年度合同  ' })
    expect(result).toEqual(created)
    expect(calls[0]!.method).toBe('POST')
    expect(calls[0]!.url).toBe('/api/v1/files')
    expect(calls[0]!.headers.get('Content-Type')).toBeNull()
    expect(calls[0]!.headers.get('Authorization')).toBe('Bearer token-1')
    const form = calls[0]!.body as FormData
    expect(form).toBeInstanceOf(FormData)
    expect(form.get('category')).toBe('CONTRACT')
    expect(form.get('remark')).toBe('年度合同')
    expect((form.get('file') as File).name).toBe('policy.pdf')

    await uploadFileApi({ file })
    const second = calls[1]!.body as FormData
    expect(second.get('category')).toBeNull()
    expect(second.get('remark')).toBeNull()
  })

  it('下载、删除与 Excel 接口使用正确路径与查询参数', async () => {
    responder = (call) => {
      if (call.url.includes('/attendance/excel/import')) {
        return jsonResponse({
          dryRun: true,
          totalRows: 1,
          successCount: 1,
          failureCount: 0,
          errorsTruncated: false,
          errors: [],
        })
      }
      if (call.url.includes('/download') || call.url.includes('/attendance/excel/')) {
        return new Response(new Blob(['excel-bytes']), {
          status: 200,
          headers: { 'Content-Type': 'application/octet-stream' },
        })
      }
      return jsonResponse(null)
    }
    const blob = await downloadFileApi(7)
    expect(blob).toBeInstanceOf(Blob)
    await deleteFileApi(7)
    await downloadAttendanceTemplateApi()
    const importFile = new File(['xlsx'], '考勤.xlsx')
    await importAttendanceExcelApi(importFile, true)
    await exportAttendanceRecordsApi({
      month: '2026-12',
      status: 'ALL',
      keyword: ' 张三 ',
    })
    await exportAttendanceRecordsApi({ month: '2026-12', status: 'LATE' })
    await exportAnnualLeaveStatsApi({ year: 2026, keyword: '' })

    expect(calls.map((call) => `${call.method} ${call.url}`)).toEqual([
      'GET /api/v1/files/7/download',
      'DELETE /api/v1/files/7',
      'GET /api/v1/attendance/excel/template',
      'POST /api/v1/attendance/excel/import?dryRun=true',
      'GET /api/v1/attendance/excel/records/export?month=2026-12&keyword=%E5%BC%A0%E4%B8%89',
      'GET /api/v1/attendance/excel/records/export?month=2026-12&status=LATE',
      'GET /api/v1/attendance/excel/annual-leave/export?year=2026',
    ])
    const importForm = calls[3]!.body as FormData
    expect(importForm.get('file')).toBeInstanceOf(File)
    expect(calls[0]!.headers.get('Accept')).toBe('*/*')
  })

  it('下载遇到 JSON 错误信封时抛出 ApiError 并保留状态码与业务码', async () => {
    responder = () => jsonResponse(null, 404, 40400, '文件不存在')
    await expect(apiDownload('/files/99/download')).rejects.toMatchObject({
      name: 'ApiError',
      message: '文件不存在',
      status: 404,
      code: 40400,
    })
  })

  it('访问令牌过期时上传请求单飞刷新并重试一次', async () => {
    responder = (call) => {
      if (call.url === '/api/v1/files' && call.headers.get('Authorization') === 'Bearer expired') {
        return jsonResponse(null, 401, 40100, '未登录或登录已过期')
      }
      if (call.url === '/api/v1/auth/refresh') {
        return jsonResponse({
          tokenType: 'Bearer',
          accessToken: 'fresh',
          refreshToken: 'refresh-2',
          expiresIn: 7200,
          user: { id: 1, username: 'u', realName: 'U', nickname: null, avatarUrl: null, deptId: 1, deptName: 'D', roles: [], permissions: [] },
        })
      }
      return jsonResponse({ id: 9, originalName: 'retry.txt' })
    }
    setSession({ accessToken: 'expired', refreshToken: 'refresh-1' })
    const file = new File(['retry'], 'retry.txt')
    const result = await uploadFileApi({ file })
    expect(result).toMatchObject({ id: 9 })
    expect(calls.map((call) => `${call.method} ${call.url}`)).toEqual([
      'POST /api/v1/files',
      'POST /api/v1/auth/refresh',
      'POST /api/v1/files',
    ])
    expect(calls[0]!.headers.get('Authorization')).toBe('Bearer expired')
    expect(calls[2]!.headers.get('Authorization')).toBe('Bearer fresh')
    expect(calls[2]!.headers.get('Content-Type')).toBeNull()
  })

  it('上传业务失败时抛出 ApiError', async () => {
    responder = () => jsonResponse(null, 400, 40000, '不支持的文件类型')
    const file = new File(['x'], 'a.exe')
    await expect(uploadFileApi({ file })).rejects.toBeInstanceOf(ApiError)
    await expect(uploadFileApi({ file })).rejects.toMatchObject({
      status: 400,
      code: 40000,
      message: '不支持的文件类型',
    })
  })
})