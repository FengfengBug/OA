import { apiDownload, apiRequest, apiUpload } from './http'
import type { PageResult } from './types'

export type { PageResult } from './types'

export type FileCategory = 'GENERAL' | 'CONTRACT' | 'INVOICE' | 'ATTENDANCE' | 'OTHER'

export interface FileItem {
  id: number
  originalName: string
  extension: string
  contentType: string
  sizeBytes: number
  category: FileCategory
  uploaderId: number
  uploaderName: string
  deptId: number
  deptName: string | null
  remark: string | null
  createdAt: string
}

export interface FileListQuery {
  keyword?: string
  category?: FileCategory | ''
  page?: number
  size?: number
}

export interface UploadFilePayload {
  file: File
  category?: FileCategory
  remark?: string
}

export interface AttendanceImportError {
  rowNumber: number
  message: string
}

export interface AttendanceImportResult {
  dryRun: boolean
  totalRows: number
  successCount: number
  failureCount: number
  errorsTruncated: boolean
  errors: AttendanceImportError[]
}

export interface AttendanceExportQuery {
  month?: string
  userId?: number
  deptId?: number
  status?: string
  keyword?: string
}

export interface AnnualLeaveExportQuery {
  year?: number
  deptId?: number
  keyword?: string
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

export function listFilesApi(
  query: FileListQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<FileItem>> {
  return apiRequest<PageResult<FileItem>>(
    withQuery('/files', {
      keyword: query.keyword,
      category: query.category || undefined,
      page: query.page,
      size: query.size,
    }),
    { signal },
  )
}

export function uploadFileApi(
  payload: UploadFilePayload,
  signal?: AbortSignal,
): Promise<FileItem> {
  const form = new FormData()
  form.append('file', payload.file, payload.file.name)
  if (payload.category) form.append('category', payload.category)
  const remark = payload.remark?.trim()
  if (remark) form.append('remark', remark)
  return apiUpload<FileItem>('/files', form, { signal })
}

export function deleteFileApi(id: number, signal?: AbortSignal): Promise<void> {
  return apiRequest<void>(`/files/${id}`, { method: 'DELETE', signal })
}

export function downloadFileApi(id: number, signal?: AbortSignal): Promise<Blob> {
  return apiDownload(`/files/${id}/download`, { signal })
}

export function downloadAttendanceTemplateApi(signal?: AbortSignal): Promise<Blob> {
  return apiDownload('/attendance/excel/template', { signal })
}

export function importAttendanceExcelApi(
  file: File,
  dryRun: boolean,
  signal?: AbortSignal,
): Promise<AttendanceImportResult> {
  const form = new FormData()
  form.append('file', file, file.name)
  return apiUpload<AttendanceImportResult>(
    `/attendance/excel/import?dryRun=${dryRun ? 'true' : 'false'}`,
    form,
    { signal },
  )
}

export function exportAttendanceRecordsApi(
  query: AttendanceExportQuery = {},
  signal?: AbortSignal,
): Promise<Blob> {
  return apiDownload(
    withQuery('/attendance/excel/records/export', {
      month: query.month,
      userId: query.userId,
      deptId: query.deptId,
      status: query.status && query.status !== 'ALL' ? query.status : undefined,
      keyword: query.keyword,
    }),
    { signal },
  )
}

export function exportAnnualLeaveStatsApi(
  query: AnnualLeaveExportQuery = {},
  signal?: AbortSignal,
): Promise<Blob> {
  return apiDownload(
    withQuery('/attendance/excel/annual-leave/export', {
      year: query.year,
      deptId: query.deptId,
      keyword: query.keyword,
    }),
    { signal },
  )
}