// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '@/api/http'
import {
  ATTENDANCE_EXPORT_STATUS_OPTIONS,
  FILE_ALLOWED_EXTENSIONS,
  FILE_CATEGORY_OPTIONS,
  FILE_LIMITS,
  FILE_PERMISSIONS,
  canDeleteFileItem,
  currentMonthValue,
  errorMessageOf,
  exportAnnualFilename,
  exportRecordsFilename,
  fileCategoryLabel,
  fileCategoryTone,
  fileExtensionLabel,
  fileExtensionOf,
  formatFileDateTime,
  formatFileSize,
  isAbortError,
  triggerBlobDownload,
  validateImportFile,
  validateUploadFile,
} from '../file-presenter'

afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
})

describe('file-presenter', () => {
  it('格式化文件大小与扩展名', () => {
    expect(formatFileSize(0)).toBe('0 B')
    expect(formatFileSize(512)).toBe('512 B')
    expect(formatFileSize(1536)).toBe('1.5 KB')
    expect(formatFileSize(1024 * 1024)).toBe('1 MB')
    expect(formatFileSize(12.5 * 1024 * 1024)).toBe('12.5 MB')
    expect(formatFileSize(200 * 1024)).toBe('200 KB')
    expect(fileExtensionLabel({ extension: 'pdf', originalName: 'a.pdf' })).toBe('PDF')
    expect(fileExtensionLabel({ extension: '', originalName: 'archive.tar' })).toBe('TAR')
    expect(fileExtensionLabel({ extension: '', originalName: 'noext' })).toBe('NOEXT')
    expect(fileExtensionLabel({ extension: 'verylongext', originalName: 'x' })).toBe('FILE')
    expect(fileExtensionOf('report.Final.PDF')).toBe('pdf')
    expect(fileExtensionOf('noext')).toBe('')
  })

  it('映射分类标签、色调与导出状态选项', () => {
    expect(FILE_CATEGORY_OPTIONS.map((item) => item.value)).toEqual([
      'GENERAL',
      'CONTRACT',
      'INVOICE',
      'ATTENDANCE',
      'OTHER',
    ])
    expect(fileCategoryLabel('CONTRACT')).toBe('合同文件')
    expect(fileCategoryLabel('UNKNOWN')).toBe('通用文件')
    expect(fileCategoryTone('INVOICE')).toBe('invoice')
    expect(fileCategoryTone(null)).toBe('general')
    expect(ATTENDANCE_EXPORT_STATUS_OPTIONS[0]).toEqual({ value: 'ALL', label: '全部状态' })
    expect(ATTENDANCE_EXPORT_STATUS_OPTIONS.some((item) => item.value === 'ABSENT' && item.label === '缺勤')).toBe(true)
    expect(FILE_PERMISSIONS.manage).toBe('collaboration:file:manage')
    expect(FILE_LIMITS.maxSizeBytes).toBe(20 * 1024 * 1024)
  })

  it('校验上传文件与 Excel 导入文件', () => {
    expect(validateUploadFile(null)).toBe('请选择要上传的文件')
    expect(validateUploadFile({ name: 'empty.pdf', size: 0 })).toBe('文件内容不能为空')
    expect(validateUploadFile({ name: 'big.pdf', size: 20 * 1024 * 1024 + 1 })).toBe(
      '文件大小不能超过 20 MB',
    )
    expect(validateUploadFile({ name: 'big.pdf', size: 20 * 1024 * 1024 })).toBe('')
    expect(validateUploadFile({ name: 'script.exe', size: 100 })).toContain('不支持的文件类型')
    expect(validateUploadFile({ name: 'policy.PDF', size: 100 })).toBe('')
    expect(FILE_ALLOWED_EXTENSIONS).toContain('xlsx')
    expect(FILE_ALLOWED_EXTENSIONS).toContain('zip')

    expect(validateImportFile(null)).toBe('请选择要导入的 Excel 文件')
    expect(validateImportFile({ name: 'empty.xlsx', size: 0 })).toBe('文件内容不能为空')
    expect(validateImportFile({ name: 'big.xlsx', size: 10 * 1024 * 1024 + 1 })).toBe(
      '导入文件不能超过 10 MB',
    )
    expect(validateImportFile({ name: 'data.csv', size: 100 })).toContain('.xlsx 或 .xls')
    expect(validateImportFile({ name: 'data.XLS', size: 100 })).toBe('')
  })

  it('判断删除权限与时间/文件名辅助函数', () => {
    expect(canDeleteFileItem({ uploaderId: 2 }, 2, true, false)).toBe(true)
    expect(canDeleteFileItem({ uploaderId: 2 }, 3, true, false)).toBe(false)
    expect(canDeleteFileItem({ uploaderId: 2 }, 3, true, true)).toBe(true)
    expect(canDeleteFileItem({ uploaderId: 2 }, 2, false, true)).toBe(false)
    expect(canDeleteFileItem({ uploaderId: 2 }, null, true, false)).toBe(false)
    expect(formatFileDateTime('2026-12-25T10:30:45')).toBe('2026-12-25 10:30')
    expect(formatFileDateTime(null)).toBe('—')
    expect(currentMonthValue(new Date(2026, 0, 5))).toBe('2026-01')
    expect(exportRecordsFilename('2026-12')).toBe('考勤记录-2026-12.xlsx')
    expect(exportAnnualFilename(2026)).toBe('年假统计-2026.xlsx')
  })

  it('提取错误信息并识别中止错误', () => {
    expect(errorMessageOf(new ApiError('无权限', 403, 40300), 'fallback')).toBe('无权限')
    expect(errorMessageOf(new Error('network'), 'fallback')).toBe('network')
    expect(errorMessageOf('unknown', 'fallback')).toBe('fallback')
    const abort = new DOMException('aborted', 'AbortError')
    expect(isAbortError(abort)).toBe(true)
    expect(isAbortError(new Error('other'))).toBe(false)
  })

  it('通过 object URL 触发浏览器下载并释放资源', () => {
    vi.useFakeTimers()
    const createObjectURL = vi.fn(() => 'blob:mock-url')
    const revokeObjectURL = vi.fn()
    const originalCreate = URL.createObjectURL
    const originalRevoke = URL.revokeObjectURL
    URL.createObjectURL = createObjectURL
    URL.revokeObjectURL = revokeObjectURL
    const clickSpy = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(function (this: HTMLAnchorElement) {
        expect(this.getAttribute('href')).toBe('blob:mock-url')
        expect(this.getAttribute('download')).toBe('合同.pdf')
      })
    try {
      const blob = new Blob(['hello'], { type: 'application/pdf' })
      triggerBlobDownload(blob, '合同.pdf')
      expect(createObjectURL).toHaveBeenCalledWith(blob)
      expect(clickSpy).toHaveBeenCalledTimes(1)
      expect(document.querySelector('a[download="合同.pdf"]')).toBeNull()
      vi.runAllTimers()
      expect(revokeObjectURL).toHaveBeenCalledWith('blob:mock-url')
    } finally {
      URL.createObjectURL = originalCreate
      URL.revokeObjectURL = originalRevoke
    }
  })
})