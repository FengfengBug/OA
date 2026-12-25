import { ApiError } from '@/api/http'
import type { FileCategory, FileItem } from '@/api/files'

export const FILE_PERMISSIONS = {
  list: 'collaboration:file:list',
  upload: 'collaboration:file:upload',
  download: 'collaboration:file:download',
  delete: 'collaboration:file:delete',
  manage: 'collaboration:file:manage',
  attendanceManage: 'business:attendance:manage',
  annualStats: 'business:attendance:annual:stats',
} as const

export const FILE_LIMITS = {
  maxSizeBytes: 20 * 1024 * 1024,
  maxSizeMb: 20,
  maxRemark: 200,
  maxKeyword: 64,
  pageSize: 10,
  importMaxFileBytes: 10 * 1024 * 1024,
  importMaxRows: 2000,
  exportMaxRows: 5000,
} as const

export const FILE_ALLOWED_EXTENSIONS = [
  'pdf',
  'doc',
  'docx',
  'xls',
  'xlsx',
  'ppt',
  'pptx',
  'txt',
  'md',
  'csv',
  'png',
  'jpg',
  'jpeg',
  'webp',
  'gif',
  'zip',
] as const

export type FileCategoryFilter = 'ALL' | FileCategory

export const FILE_CATEGORY_OPTIONS: Array<{ value: FileCategory; label: string }> = [
  { value: 'GENERAL', label: '通用文件' },
  { value: 'CONTRACT', label: '合同文件' },
  { value: 'INVOICE', label: '发票凭证' },
  { value: 'ATTENDANCE', label: '考勤资料' },
  { value: 'OTHER', label: '其他' },
]

export const FILE_CATEGORY_FILTER_OPTIONS: Array<{ value: FileCategoryFilter; label: string }> = [
  { value: 'ALL', label: '全部分类' },
  ...FILE_CATEGORY_OPTIONS,
]

export const ATTENDANCE_EXPORT_STATUS_OPTIONS: Array<{ value: string; label: string }> = [
  { value: 'ALL', label: '全部状态' },
  { value: 'NORMAL', label: '正常' },
  { value: 'LATE', label: '迟到' },
  { value: 'EARLY_LEAVE', label: '早退' },
  { value: 'ABSENT', label: '缺勤' },
  { value: 'LEAVE', label: '请假' },
  { value: 'BUSINESS_TRIP', label: '出差' },
  { value: 'FIELD', label: '外勤' },
  { value: 'REST', label: '休息' },
]

export function fileCategoryLabel(category: string | null | undefined): string {
  return FILE_CATEGORY_OPTIONS.find((item) => item.value === category)?.label ?? '通用文件'
}

export function fileCategoryTone(category: string | null | undefined): string {
  switch (category) {
    case 'CONTRACT':
      return 'contract'
    case 'INVOICE':
      return 'invoice'
    case 'ATTENDANCE':
      return 'attendance'
    case 'OTHER':
      return 'other'
    default:
      return 'general'
  }
}

export function formatFileSize(bytes: number | null | undefined): string {
  const value = Number(bytes ?? 0)
  if (!Number.isFinite(value) || value <= 0) return '0 B'
  if (value < 1024) return `${Math.round(value)} B`
  if (value < 1024 * 1024) {
    const kb = value / 1024
    return `${kb >= 100 ? Math.round(kb) : Number(kb.toFixed(1))} KB`
  }
  const mb = value / (1024 * 1024)
  return `${mb >= 100 ? Math.round(mb) : Number(mb.toFixed(1))} MB`
}

export function fileExtensionLabel(item: Pick<FileItem, 'extension' | 'originalName'>): string {
  const ext = (item.extension || item.originalName.split('.').pop() || '').trim().toUpperCase()
  return ext.length > 0 && ext.length <= 5 ? ext : 'FILE'
}

export function formatFileDateTime(value: string | null | undefined): string {
  if (!value) return '—'
  const normalized = value.replace('T', ' ')
  return normalized.length >= 16 ? normalized.slice(0, 16) : normalized
}

export function currentMonthValue(date: Date = new Date()): string {
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  return `${year}-${month}`
}

export function fileExtensionOf(name: string): string {
  const dot = name.lastIndexOf('.')
  if (dot <= 0 || dot === name.length - 1) return ''
  return name.slice(dot + 1).toLowerCase()
}

export function validateUploadFile(
  file: Pick<File, 'name' | 'size'> | null | undefined,
): string {
  if (!file) return '请选择要上传的文件'
  if (file.size <= 0) return '文件内容不能为空'
  if (file.size > FILE_LIMITS.maxSizeBytes) {
    return `文件大小不能超过 ${FILE_LIMITS.maxSizeMb} MB`
  }
  const extension = fileExtensionOf(file.name)
  if (!extension || !(FILE_ALLOWED_EXTENSIONS as readonly string[]).includes(extension)) {
    return `不支持的文件类型，仅允许上传：${FILE_ALLOWED_EXTENSIONS.join('、')} 文件`
  }
  return ''
}

export function validateImportFile(file: Pick<File, 'name' | 'size'> | null | undefined): string {
  if (!file) return '请选择要导入的 Excel 文件'
  if (file.size <= 0) return '文件内容不能为空'
  if (file.size > FILE_LIMITS.importMaxFileBytes) return '导入文件不能超过 10 MB'
  const lower = file.name.toLowerCase()
  if (!lower.endsWith('.xlsx') && !lower.endsWith('.xls')) {
    return '仅支持 .xlsx 或 .xls 格式的 Excel 文件'
  }
  return ''
}

export function canDeleteFileItem(
  item: Pick<FileItem, 'uploaderId'>,
  currentUserId: number | null | undefined,
  canDelete: boolean,
  canManage: boolean,
): boolean {
  if (!canDelete) return false
  return canManage || (currentUserId != null && item.uploaderId === currentUserId)
}

export function exportRecordsFilename(month: string): string {
  const value = month.trim() || currentMonthValue()
  return `考勤记录-${value}.xlsx`
}

export function exportAnnualFilename(year: number | string): string {
  return `年假统计-${String(year).trim() || new Date().getFullYear()}.xlsx`
}

export function isAbortError(error: unknown): boolean {
  return error instanceof DOMException
    ? error.name === 'AbortError'
    : error instanceof Error && error.name === 'AbortError'
}

export function errorMessageOf(error: unknown, fallback: string): string {
  if (error instanceof ApiError) return error.message || fallback
  if (error instanceof Error && error.message) return error.message
  return fallback
}

/**
 * 触发浏览器保存 Blob（通过临时 anchor + object URL，不导航离开当前页面）。
 */
export function triggerBlobDownload(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = filename
  anchor.rel = 'noopener'
  anchor.style.display = 'none'
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  window.setTimeout(() => URL.revokeObjectURL(url), 0)
}