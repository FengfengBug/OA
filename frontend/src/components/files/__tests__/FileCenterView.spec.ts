// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import type { Pinia } from 'pinia'
import { ApiError } from '@/api/http'
import type { AttendanceImportResult, FileItem } from '@/api/files'
import { useAuthStore } from '@/stores/auth'
import FileCenterPage from '@/views/FileCenterView.vue'

const mocks = vi.hoisted(() => ({
  listFilesApi: vi.fn(),
  uploadFileApi: vi.fn(),
  deleteFileApi: vi.fn(),
  downloadFileApi: vi.fn(),
  downloadAttendanceTemplateApi: vi.fn(),
  importAttendanceExcelApi: vi.fn(),
  exportAttendanceRecordsApi: vi.fn(),
  exportAnnualLeaveStatsApi: vi.fn(),
  triggerBlobDownload: vi.fn(),
  toastPush: vi.fn(),
}))

vi.mock('@/api/files', () => ({
  listFilesApi: mocks.listFilesApi,
  uploadFileApi: mocks.uploadFileApi,
  deleteFileApi: mocks.deleteFileApi,
  downloadFileApi: mocks.downloadFileApi,
  downloadAttendanceTemplateApi: mocks.downloadAttendanceTemplateApi,
  importAttendanceExcelApi: mocks.importAttendanceExcelApi,
  exportAttendanceRecordsApi: mocks.exportAttendanceRecordsApi,
  exportAnnualLeaveStatsApi: mocks.exportAnnualLeaveStatsApi,
}))

vi.mock('@/components/files/file-presenter', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/components/files/file-presenter')>()
  return {
    ...actual,
    triggerBlobDownload: mocks.triggerBlobDownload,
  }
})

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')

  const FluidTabs = defineComponent({
    name: 'FluidTabs',
    props: {
      items: {
        type: Array as () => Array<{ value: string; label: string }>,
        default: () => [],
      },
      modelValue: { type: String, default: '' },
      ariaLabel: { type: String, default: '' },
    },
    emits: ['update:modelValue'],
    setup(props, { emit, slots }) {
      return () =>
        h('div', { class: 'fluid-tabs-stub' }, [
          h(
            'div',
            { role: 'tablist', 'aria-label': props.ariaLabel },
            props.items.map((item) =>
              h(
                'button',
                {
                  key: item.value,
                  type: 'button',
                  role: 'tab',
                  'data-testid': `file-tab-${item.value}`,
                  'aria-selected': item.value === props.modelValue,
                  onClick: () => emit('update:modelValue', item.value),
                },
                item.label,
              ),
            ),
          ),
          h(
            'div',
            { class: 'fluid-tabs-stub__panel', key: props.modelValue },
            slots[`panel-${props.modelValue}`]?.(),
          ),
        ])
    },
  })

  const SpringModal = defineComponent({
    name: 'SpringModal',
    props: {
      open: Boolean,
      title: { type: String, default: '' },
      description: { type: String, default: '' },
      size: { type: String, default: 'md' },
      closeOnOverlay: Boolean,
      closeOnEsc: Boolean,
    },
    emits: ['update:open'],
    setup(props, { slots }) {
      return () => {
        if (!props.open) return null
        return h('div', { class: 'modal-stub', role: 'dialog', 'aria-label': props.title }, [
          h('h3', { 'data-testid': 'modal-title' }, props.title),
          props.description ? h('p', { 'data-testid': 'modal-description' }, props.description) : null,
          h('div', { class: 'modal-stub__body' }, slots.default?.()),
          h('div', { class: 'modal-stub__footer' }, slots.footer?.()),
        ])
      }
    },
  })

  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      variant: { type: String, default: 'primary' },
      size: { type: String, default: 'md' },
      iconOnly: { type: Boolean, default: false },
      magnetic: { type: Boolean, default: true },
      loading: { type: Boolean, default: false },
      disabled: { type: Boolean, default: false },
      type: { type: String, default: 'button' },
    },
    setup(props, { attrs, slots }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: props.type,
            disabled: props.disabled || props.loading,
            class: 'magnetic-button-stub',
          },
          slots.default?.(),
        )
    },
  })

  return {
    ...actual,
    FluidTabs,
    SpringModal,
    MagneticButton,
    useToast: () => ({ push: mocks.toastPush }),
  }
})

const FILE_LIST = ['collaboration:file:list']
const FILE_FULL = [
  'collaboration:file:list',
  'collaboration:file:upload',
  'collaboration:file:download',
  'collaboration:file:delete',
]
const FILE_MANAGER = [...FILE_FULL, 'collaboration:file:manage']
const EXCEL_MANAGER = [...FILE_LIST, 'business:attendance:manage', 'business:attendance:annual:stats']

const mineFile: FileItem = {
  id: 101,
  originalName: 'policy-2026.pdf',
  extension: 'pdf',
  contentType: 'application/pdf',
  sizeBytes: 2048,
  category: 'CONTRACT',
  uploaderId: 101,
  uploaderName: '谢雨峰',
  deptId: 1,
  deptName: '研发部',
  remark: '年度合同',
  createdAt: '2026-12-25T10:30:00',
}

const otherFile: FileItem = {
  id: 102,
  originalName: 'template.docx',
  extension: 'docx',
  contentType: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  sizeBytes: 1536 * 1024,
  category: 'GENERAL',
  uploaderId: 999,
  uploaderName: '同事甲',
  deptId: 1,
  deptName: '研发部',
  remark: null,
  createdAt: '2026-12-24T09:05:00',
}

let pinia: Pinia

function loginAs(permissions: string[], userId = 101) {
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.user = {
    id: userId,
    username: 'tester',
    realName: '谢雨峰',
    nickname: null,
    avatarUrl: null,
    deptId: 1,
    deptName: '研发部',
    roles: [],
  }
  auth.permissions = [...permissions]
  auth.loaded = true
}

function mountView(): VueWrapper {
  return mount(FileCenterPage, {
    global: { plugins: [pinia] },
    attachTo: document.body,
  })
}

async function chooseFiles(wrapper: VueWrapper, selector: string, files: File[]) {
  const input = wrapper.find(selector)
  Object.defineProperty(input.element, 'files', { value: files, configurable: true })
  await input.trigger('change')
}

beforeEach(() => {
  vi.clearAllMocks()
  pinia = createPinia()
  mocks.listFilesApi.mockResolvedValue({
    total: 2,
    page: 1,
    size: 10,
    records: [mineFile, otherFile],
  })
  mocks.downloadFileApi.mockResolvedValue(new Blob(['pdf-bytes']))
  mocks.deleteFileApi.mockResolvedValue(undefined)
  mocks.downloadAttendanceTemplateApi.mockResolvedValue(new Blob(['template']))
  mocks.exportAttendanceRecordsApi.mockResolvedValue(new Blob(['records']))
  mocks.exportAnnualLeaveStatsApi.mockResolvedValue(new Blob(['annual']))
})

afterEach(() => {
  document.body.innerHTML = ''
})

describe('FileCenterView', () => {
  it('无任何权限时显示无权限提示且不发起请求', async () => {
    loginAs([])
    const wrapper = mountView()
    await flushPromises()
    expect(wrapper.find('[data-testid="file-center-no-permission"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-tabs"]').exists()).toBe(false)
    expect(mocks.listFilesApi).not.toHaveBeenCalled()
  })

  it('加载文件列表、按本人规则展示删除按钮，并完成下载与删除确认', async () => {
    loginAs(FILE_FULL, 101)
    const wrapper = mountView()
    await flushPromises()

    expect(mocks.listFilesApi).toHaveBeenCalledTimes(1)
    expect(mocks.listFilesApi).toHaveBeenCalledWith(
      { keyword: undefined, category: undefined, page: 1, size: 10 },
      expect.any(AbortSignal),
    )
    expect(wrapper.find('[data-testid="file-list-count"]').text()).toBe('共 2 个文件')
    expect(wrapper.find('[data-testid="file-table"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-name-101"]').text()).toBe('policy-2026.pdf')
    expect(wrapper.find('[data-testid="file-row-101"]').text()).toContain('合同文件')
    expect(wrapper.find('[data-testid="file-row-101"]').text()).toContain('2 KB')
    expect(wrapper.find('[data-testid="file-row-101"]').text()).toContain('2026-12-25 10:30')
    expect(wrapper.find('[data-testid="file-row-102"]').text()).toContain('1.5 MB')
    expect(wrapper.find('[data-testid="file-upload-button"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-download-101"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-download-102"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-delete-101"]').exists()).toBe(true)
    // 无 manage 权限：不能删除他人上传的文件
    expect(wrapper.find('[data-testid="file-delete-102"]').exists()).toBe(false)

    await wrapper.find('[data-testid="file-download-101"]').trigger('click')
    await flushPromises()
    expect(mocks.downloadFileApi).toHaveBeenCalledWith(101, expect.any(AbortSignal))
    expect(mocks.triggerBlobDownload).toHaveBeenCalledWith(expect.any(Blob), 'policy-2026.pdf')
    expect(mocks.toastPush).toHaveBeenCalledWith(
      expect.objectContaining({ title: '已开始下载', description: 'policy-2026.pdf', tone: 'success' }),
    )

    await wrapper.find('[data-testid="file-delete-101"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="file-delete-modal"]').exists()).toBe(true)
    await wrapper.find('[data-testid="file-delete-confirm"]').trigger('click')
    await flushPromises()
    expect(mocks.deleteFileApi).toHaveBeenCalledWith(101, expect.any(AbortSignal))
    expect(mocks.listFilesApi).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="file-delete-modal"]').exists()).toBe(false)
    expect(mocks.toastPush).toHaveBeenCalledWith(
      expect.objectContaining({ title: '文件已删除', tone: 'success' }),
    )
  })

  it('拥有 manage 权限时可删除他人文件', async () => {
    loginAs(FILE_MANAGER, 555)
    const wrapper = mountView()
    await flushPromises()
    expect(wrapper.find('[data-testid="file-delete-101"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="file-delete-102"]').exists()).toBe(true)
    await wrapper.find('[data-testid="file-delete-102"]').trigger('click')
    await nextTick()
    await wrapper.find('[data-testid="file-delete-confirm"]').trigger('click')
    await flushPromises()
    expect(mocks.deleteFileApi).toHaveBeenCalledWith(102, expect.any(AbortSignal))
  })

  it('筛选、重置与分页会以对应参数重新请求列表', async () => {
    mocks.listFilesApi.mockResolvedValue({
      total: 15,
      page: 1,
      size: 10,
      records: [mineFile],
    })
    loginAs(FILE_LIST)
    const wrapper = mountView()
    await flushPromises()

    await wrapper.find('[data-testid="file-pagination-next"]').trigger('click')
    await flushPromises()
    expect(mocks.listFilesApi).toHaveBeenLastCalledWith(
      { keyword: undefined, category: undefined, page: 2, size: 10 },
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="file-filter-keyword"]').setValue('  合同  ')
    await wrapper.find('[data-testid="file-filter-category"]').setValue('INVOICE')
    await wrapper.find('form[role="search"]').trigger('submit')
    await flushPromises()
    expect(mocks.listFilesApi).toHaveBeenLastCalledWith(
      { keyword: '合同', category: 'INVOICE', page: 1, size: 10 },
      expect.any(AbortSignal),
    )

    await wrapper.find('[data-testid="file-filter-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.listFilesApi).toHaveBeenLastCalledWith(
      { keyword: undefined, category: undefined, page: 1, size: 10 },
      expect.any(AbortSignal),
    )
    expect((wrapper.find('[data-testid="file-filter-keyword"]').element as HTMLInputElement).value).toBe('')
  })

  it('列表加载失败显示错误并支持重试与空态', async () => {
    mocks.listFilesApi
      .mockRejectedValueOnce(new ApiError('列表服务暂不可用', 503, 50000))
      .mockResolvedValueOnce({ total: 0, page: 1, size: 10, records: [] })
    loginAs(FILE_LIST)
    const wrapper = mountView()
    await flushPromises()
    expect(wrapper.find('[data-testid="file-list-error"]').text()).toContain('列表服务暂不可用')
    expect(wrapper.find('[data-testid="file-table"]').exists()).toBe(false)

    await wrapper.find('[data-testid="file-list-retry"]').trigger('click')
    await flushPromises()
    expect(mocks.listFilesApi).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="file-list-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="file-empty"]').exists()).toBe(true)
  })

  it('上传弹窗校验文件类型、提交表单并在失败时展示服务端错误', async () => {
    loginAs(FILE_FULL, 101)
    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('[data-testid="file-upload-button"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="file-upload-modal"]').exists()).toBe(true)

    const invalid = new File(['mz'], 'virus.exe', { type: 'application/octet-stream' })
    await chooseFiles(wrapper, '[data-testid="file-upload-input"]', [invalid])
    expect(wrapper.find('[data-testid="file-upload-local-error"]').text()).toContain('不支持的文件类型')
    expect(wrapper.find('[data-testid="file-upload-selected"]').exists()).toBe(false)

    const pdf = new File(['hello'], 'contract-2026.pdf', { type: 'application/pdf' })
    await chooseFiles(wrapper, '[data-testid="file-upload-input"]', [pdf])
    expect(wrapper.find('[data-testid="file-upload-selected"]').text()).toContain('contract-2026.pdf')
    expect(wrapper.find('[data-testid="file-upload-selected"]').text()).toContain('5 B')
    await wrapper.find('[data-testid="file-upload-category"]').setValue('CONTRACT')
    await wrapper.find('[data-testid="file-upload-remark"]').setValue('  年度合同  ')

    mocks.uploadFileApi.mockRejectedValueOnce(new ApiError('文件大小超过限制', 400, 40000))
    await wrapper.find('[data-testid="file-upload-modal"]').trigger('submit')
    await flushPromises()
    expect(mocks.uploadFileApi).toHaveBeenCalledWith(
      { file: pdf, category: 'CONTRACT', remark: '年度合同' },
      expect.any(AbortSignal),
    )
    expect(wrapper.find('[data-testid="file-upload-error"]').text()).toContain('文件大小超过限制')
    expect(wrapper.find('[data-testid="file-upload-modal"]').exists()).toBe(true)

    const created: FileItem = {
      ...mineFile,
      id: 103,
      originalName: 'contract-2026.pdf',
      extension: 'pdf',
      sizeBytes: 5,
      uploaderId: 101,
      uploaderName: '谢雨峰',
    }
    mocks.uploadFileApi.mockResolvedValueOnce(created)
    await wrapper.find('[data-testid="file-upload-modal"]').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="file-upload-modal"]').exists()).toBe(false)
    expect(mocks.listFilesApi).toHaveBeenCalledTimes(2)
    expect(mocks.toastPush).toHaveBeenCalledWith(
      expect.objectContaining({ title: '文件上传成功', tone: 'success' }),
    )
  })

  it('Excel 页签支持模板下载、预校验、正式导入、导出与错误提示', async () => {
    loginAs(EXCEL_MANAGER, 101)
    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('[data-testid="file-tab-excel"]').trigger('click')
    await nextTick()
    expect(wrapper.find('[data-testid="file-panel-excel"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="excel-import-card"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="excel-records-export"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="excel-annual-export"]').exists()).toBe(true)

    await wrapper.find('[data-testid="excel-template-button"]').trigger('click')
    await flushPromises()
    expect(mocks.downloadAttendanceTemplateApi).toHaveBeenCalledWith(expect.any(AbortSignal))
    expect(mocks.triggerBlobDownload).toHaveBeenCalledWith(expect.any(Blob), '考勤导入模板.xlsx')

    const badFile = new File(['csv'], 'attendance.csv', { type: 'text/csv' })
    await chooseFiles(wrapper, '[data-testid="excel-import-input"]', [badFile])
    expect(wrapper.find('[data-testid="excel-import-error"]').text()).toContain('.xlsx 或 .xls')
    expect(wrapper.find('[data-testid="excel-import-dry-run"]').attributes('disabled')).toBeDefined()

    const xlsx = new File(['xlsx-bytes'], '考勤导入.xlsx', {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    })
    await chooseFiles(wrapper, '[data-testid="excel-import-input"]', [xlsx])
    expect(wrapper.find('[data-testid="excel-import-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="excel-import-file"]').text()).toContain('考勤导入.xlsx')

    const dryRunResult: AttendanceImportResult = {
      dryRun: true,
      totalRows: 7,
      successCount: 5,
      failureCount: 2,
      errorsTruncated: false,
      errors: [
        { rowNumber: 4, message: '员工不存在' },
        { rowNumber: 5, message: '考勤日期格式不正确' },
      ],
    }
    mocks.importAttendanceExcelApi.mockResolvedValueOnce(dryRunResult)
    await wrapper.find('[data-testid="excel-import-dry-run"]').trigger('click')
    await flushPromises()
    expect(mocks.importAttendanceExcelApi).toHaveBeenCalledWith(xlsx, true, expect.any(AbortSignal))
    expect(wrapper.find('[data-testid="excel-import-result"]').text()).toContain('预校验结果')
    expect(wrapper.find('[data-testid="excel-import-stat-total"]').text()).toBe('7')
    expect(wrapper.find('[data-testid="excel-import-stat-success"]').text()).toBe('5')
    expect(wrapper.find('[data-testid="excel-import-stat-failure"]').text()).toBe('2')
    expect(wrapper.find('[data-testid="excel-import-errors"]').text()).toContain('第 4 行')
    expect(wrapper.find('[data-testid="excel-import-errors"]').text()).toContain('员工不存在')
    expect(mocks.toastPush).toHaveBeenCalledWith(
      expect.objectContaining({ title: '预校验完成', tone: 'warning' }),
    )

    mocks.importAttendanceExcelApi.mockResolvedValueOnce({
      dryRun: false,
      totalRows: 7,
      successCount: 7,
      failureCount: 0,
      errorsTruncated: false,
      errors: [],
    })
    await wrapper.find('[data-testid="excel-import-submit"]').trigger('click')
    await flushPromises()
    expect(mocks.importAttendanceExcelApi).toHaveBeenLastCalledWith(
      xlsx,
      false,
      expect.any(AbortSignal),
    )
    expect(wrapper.find('[data-testid="excel-import-result"]').text()).toContain('正式导入结果')
    expect(wrapper.find('[data-testid="excel-import-result"]').text()).toContain('全部数据已成功导入')
    expect(mocks.toastPush).toHaveBeenCalledWith(
      expect.objectContaining({ title: '导入完成', tone: 'success' }),
    )

    await wrapper.find('[data-testid="excel-export-month"]').setValue('2026-12')
    await wrapper.find('[data-testid="excel-export-status"]').setValue('LATE')
    await wrapper.find('[data-testid="excel-export-keyword"]').setValue(' 张三 ')
    await wrapper.find('[data-testid="excel-records-export"] form').trigger('submit')
    await flushPromises()
    expect(mocks.exportAttendanceRecordsApi).toHaveBeenCalledWith(
      { month: '2026-12', status: 'LATE', keyword: '张三' },
      expect.any(AbortSignal),
    )
    expect(mocks.triggerBlobDownload).toHaveBeenCalledWith(expect.any(Blob), '考勤记录-2026-12.xlsx')

    mocks.exportAttendanceRecordsApi.mockRejectedValueOnce(
      new ApiError('导出数据超过 5000 行，请缩小筛选范围后重试', 400, 40000),
    )
    await wrapper.find('[data-testid="excel-records-export"] form').trigger('submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="excel-records-export-error"]').text()).toContain(
      '导出数据超过 5000 行',
    )

    await wrapper.find('[data-testid="excel-export-year"]').setValue(2026)
    await wrapper.find('[data-testid="excel-export-annual-keyword"]').setValue('研发')
    await wrapper.find('[data-testid="excel-annual-export"] form').trigger('submit')
    await flushPromises()
    expect(mocks.exportAnnualLeaveStatsApi).toHaveBeenCalledWith(
      { year: 2026, keyword: '研发' },
      expect.any(AbortSignal),
    )
    expect(mocks.triggerBlobDownload).toHaveBeenCalledWith(expect.any(Blob), '年假统计-2026.xlsx')
  })

  it('仅有年假统计权限时直接展示 Excel 页签且不请求文件列表', async () => {
    loginAs(['business:attendance:annual:stats'])
    const wrapper = mountView()
    await flushPromises()
    expect(mocks.listFilesApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="file-panel-files"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="file-panel-excel"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="excel-import-card"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="excel-records-export"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="excel-annual-export"]').exists()).toBe(true)
  })
})