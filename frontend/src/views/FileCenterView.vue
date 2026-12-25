<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  CheckCircle2,
  Download,
  FileSpreadsheet,
  FolderOpen,
  RefreshCw,
  Search,
  ShieldAlert,
  Trash2,
  Upload,
  UploadCloud,
  X,
} from '@lucide/vue'
import { FluidTabs, GlassSurface, MagneticButton, useToast } from '@/design-system'
import type { FluidTabItem } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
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
import type { AttendanceImportResult, FileCategory, FileItem } from '@/api/files'
import FilePagination from '@/components/files/FilePagination.vue'
import FileUploadModal from '@/components/files/FileUploadModal.vue'
import FileDeleteModal from '@/components/files/FileDeleteModal.vue'
import {
  ATTENDANCE_EXPORT_STATUS_OPTIONS,
  FILE_CATEGORY_FILTER_OPTIONS,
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
  formatFileDateTime,
  formatFileSize,
  isAbortError,
  triggerBlobDownload,
  validateImportFile,
} from '@/components/files/file-presenter'
import type { FileCategoryFilter } from '@/components/files/file-presenter'

type FileCenterTab = 'files' | 'excel'

const auth = useAuthStore()
const { push: pushToast } = useToast()

const canList = computed(() => auth.hasPermission(FILE_PERMISSIONS.list))
const canUpload = computed(() => auth.hasPermission(FILE_PERMISSIONS.upload))
const canDownload = computed(() => auth.hasPermission(FILE_PERMISSIONS.download))
const canDelete = computed(() => auth.hasPermission(FILE_PERMISSIONS.delete))
const canManage = computed(() => auth.hasPermission(FILE_PERMISSIONS.manage))
const canAttendanceManage = computed(() => auth.hasPermission(FILE_PERMISSIONS.attendanceManage))
const canAnnualStats = computed(() => auth.hasPermission(FILE_PERMISSIONS.annualStats))
const canExcelTab = computed(() => canAttendanceManage.value || canAnnualStats.value)
const currentUserId = computed<number | null>(() => auth.user?.id ?? null)

const tabItems = computed<FluidTabItem[]>(() => {
  const items: FluidTabItem[] = []
  if (canList.value) items.push({ value: 'files', label: '文件中心', icon: FolderOpen })
  if (canExcelTab.value) items.push({ value: 'excel', label: '考勤 Excel', icon: FileSpreadsheet })
  return items
})
const activeTab = ref<FileCenterTab>('files')
watch(
  tabItems,
  (items) => {
    if (items.length === 0) return
    if (!items.some((item) => item.value === activeTab.value)) {
      activeTab.value = (items[0]?.value as FileCenterTab) ?? 'files'
    }
  },
  { immediate: true },
)

/* -------------------------------------------------------------------------- */
/* 文件中心                                                                   */
/* -------------------------------------------------------------------------- */

const files = ref<FileItem[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = FILE_LIMITS.pageSize
const fileLoading = ref(false)
const listError = ref('')
const filesLoadedOnce = ref(false)
let listAbort: AbortController | null = null

const filters = reactive<{ keyword: string; category: FileCategoryFilter }>({
  keyword: '',
  category: 'ALL',
})
const appliedKeyword = ref('')
const appliedCategory = ref<FileCategoryFilter>('ALL')

function canDeleteItem(item: FileItem): boolean {
  return canDeleteFileItem(item, currentUserId.value, canDelete.value, canManage.value)
}

async function loadFiles(targetPage: number = page.value): Promise<void> {
  if (!canList.value) return
  listAbort?.abort()
  const controller = new AbortController()
  listAbort = controller
  fileLoading.value = true
  listError.value = ''
  page.value = Math.max(1, targetPage)
  try {
    const result = await listFilesApi(
      {
        keyword: appliedKeyword.value || undefined,
        category: appliedCategory.value === 'ALL' ? undefined : appliedCategory.value,
        page: page.value,
        size: pageSize,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    files.value = result.records ?? []
    total.value = result.total ?? 0
    filesLoadedOnce.value = true
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    listError.value = errorMessageOf(error, '文件列表加载失败，请稍后重试')
  } finally {
    if (listAbort === controller) {
      listAbort = null
      if (!controller.signal.aborted) fileLoading.value = false
    }
  }
}

function applyFileFilters() {
  const keyword = filters.keyword.trim()
  if (keyword.length > FILE_LIMITS.maxKeyword) {
    pushToast({
      title: '搜索关键词过长',
      description: `关键词不能超过 ${FILE_LIMITS.maxKeyword} 个字符`,
      tone: 'warning',
    })
    return
  }
  appliedKeyword.value = keyword
  appliedCategory.value = filters.category
  void loadFiles(1)
}

function resetFileFilters() {
  filters.keyword = ''
  filters.category = 'ALL'
  appliedKeyword.value = ''
  appliedCategory.value = 'ALL'
  void loadFiles(1)
}

function handlePageChange(nextPage: number) {
  if (nextPage === page.value || fileLoading.value) return
  void loadFiles(nextPage)
}

/* 上传 */
const uploadOpen = ref(false)
const uploading = ref(false)
const uploadError = ref('')

function openUpload() {
  uploadError.value = ''
  uploadOpen.value = true
}

function closeUpload() {
  if (uploading.value) return
  uploadOpen.value = false
  uploadError.value = ''
}

function handleUploadOpen(value: boolean) {
  if (value) {
    uploadOpen.value = true
  } else {
    closeUpload()
  }
}

function handleDeleteOpen(value: boolean) {
  if (!value) closeDelete()
}

async function handleUploadSubmit(payload: { file: File; category: FileCategory; remark: string }) {
  if (uploading.value) return
  uploading.value = true
  uploadError.value = ''
  const controller = newActionController()
  try {
    const created = await uploadFileApi(payload, controller.signal)
    if (controller.signal.aborted) return
    uploadOpen.value = false
    pushToast({
      title: '文件上传成功',
      description: `${created.originalName} · ${fileCategoryLabel(created.category)} · ${formatFileSize(created.sizeBytes)}`,
      tone: 'success',
    })
    await loadFiles(1)
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    uploadError.value = errorMessageOf(error, '文件上传失败，请稍后重试')
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) uploading.value = false
  }
}

/* 下载 */
const downloadingId = ref<number | null>(null)

async function handleDownloadFile(item: FileItem) {
  if (downloadingId.value !== null) return
  downloadingId.value = item.id
  const controller = newActionController()
  try {
    const blob = await downloadFileApi(item.id, controller.signal)
    if (controller.signal.aborted) return
    triggerBlobDownload(blob, item.originalName)
    pushToast({ title: '已开始下载', description: item.originalName, tone: 'success' })
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    pushToast({
      title: '文件下载失败',
      description: errorMessageOf(error, '请稍后重试'),
      tone: 'danger',
    })
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) downloadingId.value = null
  }
}

/* 删除 */
const deleteTarget = ref<FileItem | null>(null)
const deleting = ref(false)
const deleteError = ref('')

function askDelete(item: FileItem) {
  deleteError.value = ''
  deleteTarget.value = item
}

function closeDelete() {
  if (deleting.value) return
  deleteTarget.value = null
  deleteError.value = ''
}

async function handleDeleteConfirm() {
  const target = deleteTarget.value
  if (!target || deleting.value) return
  deleting.value = true
  deleteError.value = ''
  const controller = newActionController()
  try {
    await deleteFileApi(target.id, controller.signal)
    if (controller.signal.aborted) return
    const wasLastOnPage = files.value.length === 1 && page.value > 1
    deleteTarget.value = null
    pushToast({
      title: '文件已删除',
      description: `${target.originalName} 已被移除`,
      tone: 'success',
    })
    await loadFiles(wasLastOnPage ? page.value - 1 : page.value)
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    deleteError.value = errorMessageOf(error, '删除文件失败，请稍后重试')
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) deleting.value = false
  }
}

/* -------------------------------------------------------------------------- */
/* 考勤 Excel                                                                 */
/* -------------------------------------------------------------------------- */

const actionControllers = new Set<AbortController>()

function newActionController(): AbortController {
  const controller = new AbortController()
  actionControllers.add(controller)
  return controller
}

function releaseActionController(controller: AbortController) {
  actionControllers.delete(controller)
}

/* 模板下载 */
const templateDownloading = ref(false)

async function handleDownloadTemplate() {
  if (templateDownloading.value) return
  templateDownloading.value = true
  const controller = newActionController()
  try {
    const blob = await downloadAttendanceTemplateApi(controller.signal)
    if (controller.signal.aborted) return
    const filename = '考勤导入模板.xlsx'
    triggerBlobDownload(blob, filename)
    pushToast({ title: '模板已开始下载', description: filename, tone: 'success' })
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    pushToast({
      title: '模板下载失败',
      description: errorMessageOf(error, '请稍后重试'),
      tone: 'danger',
    })
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) templateDownloading.value = false
  }
}

/* 导入 */
const importInputRef = ref<HTMLInputElement | null>(null)
const importFile = ref<File | null>(null)
const importMode = ref<'idle' | 'dryRun' | 'submit'>('idle')
const importError = ref('')
const importResult = ref<AttendanceImportResult | null>(null)
const importing = computed(() => importMode.value !== 'idle')

function chooseImportFile() {
  if (importing.value) return
  importInputRef.value?.click()
}

function handleImportFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0] ?? null
  importResult.value = null
  if (!file) return
  const issue = validateImportFile(file)
  if (issue) {
    importFile.value = null
    importError.value = issue
    input.value = ''
    return
  }
  importFile.value = file
  importError.value = ''
}

function clearImportFile() {
  if (importing.value) return
  importFile.value = null
  importError.value = ''
  importResult.value = null
  if (importInputRef.value) importInputRef.value.value = ''
}

async function runImport(dryRun: boolean) {
  if (importing.value) return
  const file = importFile.value
  const issue = validateImportFile(file)
  if (issue || !file) {
    importError.value = issue || '请选择要导入的 Excel 文件'
    return
  }
  importMode.value = dryRun ? 'dryRun' : 'submit'
  importError.value = ''
  importResult.value = null
  const controller = newActionController()
  try {
    const result = await importAttendanceExcelApi(file, dryRun, controller.signal)
    if (controller.signal.aborted) return
    importResult.value = result
    const failed = result.failureCount > 0
    pushToast({
      title: result.dryRun ? '预校验完成' : '导入完成',
      description: `共 ${result.totalRows} 行，成功 ${result.successCount} 行，失败 ${result.failureCount} 行`,
      tone: failed ? 'warning' : 'success',
    })
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    importError.value = errorMessageOf(error, 'Excel 导入失败，请稍后重试')
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) importMode.value = 'idle'
  }
}

/* 导出考勤记录 */
const exportMonth = ref(currentMonthValue())
const exportStatus = ref('ALL')
const exportKeyword = ref('')
const exportingRecords = ref(false)
const exportRecordsError = ref('')
const MONTH_PATTERN = /^\d{4}-(0[1-9]|1[0-2])$/

async function handleExportRecords() {
  if (exportingRecords.value) return
  const month = exportMonth.value.trim()
  if (!MONTH_PATTERN.test(month)) {
    exportRecordsError.value = '请选择正确的月份（YYYY-MM）'
    return
  }
  const keyword = exportKeyword.value.trim()
  if (keyword.length > FILE_LIMITS.maxKeyword) {
    exportRecordsError.value = `关键词不能超过 ${FILE_LIMITS.maxKeyword} 个字符`
    return
  }
  exportingRecords.value = true
  exportRecordsError.value = ''
  const controller = newActionController()
  try {
    const blob = await exportAttendanceRecordsApi(
      {
        month,
        status: exportStatus.value === 'ALL' ? undefined : exportStatus.value,
        keyword: keyword || undefined,
      },
      controller.signal,
    )
    if (controller.signal.aborted) return
    const filename = exportRecordsFilename(month)
    triggerBlobDownload(blob, filename)
    pushToast({
      title: '考勤记录已开始下载',
      description: `${filename} · 最多导出 ${FILE_LIMITS.exportMaxRows} 行`,
      tone: 'success',
    })
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    exportRecordsError.value = errorMessageOf(error, '导出考勤记录失败，请稍后重试')
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) exportingRecords.value = false
  }
}

/* 导出年假统计 */
const exportYear = ref<number | ''>(new Date().getFullYear())
const annualKeyword = ref('')
const exportingAnnual = ref(false)
const annualExportError = ref('')

async function handleExportAnnual() {
  if (exportingAnnual.value) return
  const rawYear = exportYear.value
  if (rawYear === '' || !Number.isInteger(rawYear) || rawYear < 2000 || rawYear > 2100) {
    annualExportError.value = '年度需为 2000–2100 之间的整数'
    return
  }
  const keyword = annualKeyword.value.trim()
  if (keyword.length > FILE_LIMITS.maxKeyword) {
    annualExportError.value = `关键词不能超过 ${FILE_LIMITS.maxKeyword} 个字符`
    return
  }
  exportingAnnual.value = true
  annualExportError.value = ''
  const controller = newActionController()
  try {
    const blob = await exportAnnualLeaveStatsApi(
      { year: rawYear, keyword: keyword || undefined },
      controller.signal,
    )
    if (controller.signal.aborted) return
    const filename = exportAnnualFilename(rawYear)
    triggerBlobDownload(blob, filename)
    pushToast({ title: '年假统计已开始下载', description: filename, tone: 'success' })
  } catch (error) {
    if (isAbortError(error) || controller.signal.aborted) return
    annualExportError.value = errorMessageOf(error, '导出年假统计失败，请稍后重试')
  } finally {
    releaseActionController(controller)
    if (!controller.signal.aborted) exportingAnnual.value = false
  }
}

/* 生命周期 */
let mounted = false

watch(activeTab, (tab) => {
  if (!mounted) return
  if (tab === 'files' && canList.value && !filesLoadedOnce.value && !fileLoading.value) {
    void loadFiles(1)
  }
})

onMounted(() => {
  mounted = true
  if (activeTab.value === 'files' && canList.value) {
    void loadFiles(1)
  }
})

onBeforeUnmount(() => {
  mounted = false
  listAbort?.abort()
  listAbort = null
  for (const controller of actionControllers) {
    controller.abort()
  }
  actionControllers.clear()
})
</script>

<template>
  <section class="file-page" aria-labelledby="file-page-title" data-testid="file-center-page">
    <header class="file-hero">
      <div class="file-hero__intro">
        <span class="file-hero__eyebrow">
          <FolderOpen :size="15" :stroke-width="1.9" aria-hidden="true" />
          协同办公 · 文件与数据交换
        </span>
        <h1 id="file-page-title">文件中心与数据交换</h1>
        <p>统一管理企业文件上传、分类检索、数据范围隔离与安全下载，并通过 EasyExcel 完成考勤模板、导入校验与统计导出。</p>
      </div>
      <div class="file-hero__chips" aria-label="文件中心能力">
        <span><UploadCloud :size="14" aria-hidden="true" />MinIO 对象存储 · 单文件 ≤ {{ FILE_LIMITS.maxSizeMb }} MB</span>
        <span><ShieldAlert :size="14" aria-hidden="true" />数据范围隔离 · 下载带鉴权</span>
        <span><FileSpreadsheet :size="14" aria-hidden="true" />EasyExcel 模板 / 预校验 / 导出</span>
      </div>
    </header>

    <GlassSurface
      v-if="tabItems.length === 0"
      variant="regular"
      radius="card"
      padding="lg"
      data-testid="file-center-no-permission"
    >
      <div class="file-empty">
        <ShieldAlert :size="34" :stroke-width="1.6" aria-hidden="true" />
        <h2>暂无可访问的文件与数据功能</h2>
        <p>当前账号未分配文件中心（查看、上传、下载、删除）或考勤 Excel 管理 / 年假统计导出权限，请联系管理员在角色权限中授权。</p>
      </div>
    </GlassSurface>

    <FluidTabs
      v-else
      v-model="activeTab"
      :items="tabItems"
      aria-label="文件中心功能导航"
      class="file-tabs"
    >
      <!-- ================================================================ -->
      <!-- 文件中心                                                         -->
      <!-- ================================================================ -->
      <template #panel-files>
        <div v-if="canList" class="file-panel" data-testid="file-panel-files">
          <GlassSurface variant="regular" radius="card" padding="md" class="file-section">
            <header class="file-section__head">
              <div>
                <h2>文件列表</h2>
                <p>按数据范围展示可见文件；文件内容保存在私有桶中，下载需通过鉴权接口获取。</p>
              </div>
              <div class="file-section__actions">
                <span class="file-section__count" data-testid="file-list-count">共 {{ total }} 个文件</span>
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :disabled="fileLoading"
                  :loading="fileLoading"
                  data-testid="file-refresh-button"
                  @click="loadFiles(page)"
                >
                  <RefreshCw :size="15" :stroke-width="1.9" aria-hidden="true" />
                  刷新
                </MagneticButton>
                <MagneticButton
                  v-if="canUpload"
                  variant="primary"
                  size="sm"
                  data-testid="file-upload-button"
                  @click="openUpload"
                >
                  <Upload :size="15" :stroke-width="1.9" aria-hidden="true" />
                  上传文件
                </MagneticButton>
              </div>
            </header>

            <form class="file-filter" role="search" @submit.prevent="applyFileFilters">
              <div class="file-filter__field file-filter__field--keyword">
                <label for="file-filter-keyword">关键词</label>
                <div class="file-filter__search">
                  <Search :size="15" :stroke-width="1.9" aria-hidden="true" />
                  <input
                    id="file-filter-keyword"
                    v-model="filters.keyword"
                    type="search"
                    :maxlength="FILE_LIMITS.maxKeyword"
                    placeholder="搜索文件名 / 上传人 / 备注"
                    data-testid="file-filter-keyword"
                  />
                </div>
              </div>
              <div class="file-filter__field">
                <label for="file-filter-category">分类</label>
                <select
                  id="file-filter-category"
                  v-model="filters.category"
                  data-testid="file-filter-category"
                >
                  <option v-for="item in FILE_CATEGORY_FILTER_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="file-filter__actions">
                <MagneticButton type="submit" variant="secondary" size="sm" data-testid="file-filter-search">
                  查询
                </MagneticButton>
                <MagneticButton
                  type="button"
                  variant="ghost"
                  size="sm"
                  data-testid="file-filter-reset"
                  @click="resetFileFilters"
                >
                  重置
                </MagneticButton>
              </div>
            </form>

            <div v-if="listError" class="file-alert" role="alert" data-testid="file-list-error">
              <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
              <span>{{ listError }}</span>
              <MagneticButton
                variant="ghost"
                size="sm"
                :magnetic="false"
                data-testid="file-list-retry"
                @click="loadFiles(page)"
              >
                重试
              </MagneticButton>
            </div>

            <div v-if="fileLoading && files.length === 0" class="file-loading" data-testid="file-list-loading">
              <span class="file-loading__spinner" aria-hidden="true" />
              <span>正在加载文件列表…</span>
            </div>

            <div
              v-else-if="files.length === 0 && !listError"
              class="file-empty file-empty--inline"
              data-testid="file-empty"
            >
              <FolderOpen :size="30" :stroke-width="1.6" aria-hidden="true" />
              <h3>{{ appliedKeyword || appliedCategory !== 'ALL' ? '没有符合条件的文件' : '还没有已上传的文件' }}</h3>
              <p>
                {{ appliedKeyword || appliedCategory !== 'ALL'
                  ? '尝试调整关键词或分类筛选，或点击重置查看全部可见文件。'
                  : canUpload
                    ? '点击右上方「上传文件」添加第一个文件，支持拖拽与最多 20 MB 的常见办公文件。'
                    : '当前数据范围内暂无可见文件，可联系有上传权限的同事或管理员。' }}
              </p>
            </div>

            <div v-else-if="files.length > 0" class="file-table-wrap">
              <table class="file-table" data-testid="file-table">
                <thead>
                  <tr>
                    <th scope="col">文件</th>
                    <th scope="col">分类</th>
                    <th scope="col">大小</th>
                    <th scope="col">上传人 / 部门</th>
                    <th scope="col">上传时间</th>
                    <th scope="col">备注</th>
                    <th scope="col">操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="item in files" :key="item.id" :data-testid="`file-row-${item.id}`">
                    <td>
                      <div class="file-name-cell">
                        <span class="file-ext-badge" :class="`file-ext-badge--${fileCategoryTone(item.category)}`">
                          {{ fileExtensionLabel(item) }}
                        </span>
                        <div class="file-name-cell__meta">
                          <strong :data-testid="`file-name-${item.id}`">{{ item.originalName }}</strong>
                          <small>#{{ item.id }} · {{ item.contentType }}</small>
                        </div>
                      </div>
                    </td>
                    <td>
                      <span class="file-category" :class="`file-category--${fileCategoryTone(item.category)}`">
                        {{ fileCategoryLabel(item.category) }}
                      </span>
                    </td>
                    <td class="file-table__numeric">{{ formatFileSize(item.sizeBytes) }}</td>
                    <td>
                      <div class="file-user-cell">
                        <strong>{{ item.uploaderName }}</strong>
                        <small>{{ item.deptName || '—' }}</small>
                      </div>
                    </td>
                    <td class="file-table__time">{{ formatFileDateTime(item.createdAt) }}</td>
                    <td class="file-table__remark" :title="item.remark || ''">{{ item.remark || '—' }}</td>
                    <td>
                      <div class="file-row-actions">
                        <MagneticButton
                          v-if="canDownload"
                          variant="ghost"
                          size="sm"
                          :magnetic="false"
                          :loading="downloadingId === item.id"
                          :disabled="downloadingId !== null && downloadingId !== item.id"
                          :data-testid="`file-download-${item.id}`"
                          @click="handleDownloadFile(item)"
                        >
                          <Download :size="14" :stroke-width="1.9" aria-hidden="true" />
                          下载
                        </MagneticButton>
                        <MagneticButton
                          v-if="canDeleteItem(item)"
                          variant="danger-ghost"
                          size="sm"
                          :magnetic="false"
                          :data-testid="`file-delete-${item.id}`"
                          @click="askDelete(item)"
                        >
                          <Trash2 :size="14" :stroke-width="1.9" aria-hidden="true" />
                          删除
                        </MagneticButton>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <FilePagination
              v-if="!listError"
              :page="page"
              :total="total"
              :size="pageSize"
              :disabled="fileLoading"
              aria-label="文件列表分页"
              test-id-prefix="file-pagination"
              @change="handlePageChange"
            />
          </GlassSurface>
        </div>
      </template>

      <!-- ================================================================ -->
      <!-- 考勤 Excel                                                       -->
      <!-- ================================================================ -->
      <template #panel-excel>
        <div v-if="canExcelTab" class="file-panel" data-testid="file-panel-excel">
          <GlassSurface
            v-if="canAttendanceManage"
            variant="regular"
            radius="card"
            padding="md"
            class="file-section"
            data-testid="excel-import-card"
          >
            <header class="file-section__head">
              <div>
                <h2>考勤 Excel 导入</h2>
                <p>下载标准模板后上传文件；支持先「校验（不写入）」确认每行数据，再执行正式导入。仅支持 .xlsx / .xls，≤ 10 MB，单次最多 {{ FILE_LIMITS.importMaxRows }} 行。</p>
              </div>
              <MagneticButton
                variant="secondary"
                size="sm"
                :loading="templateDownloading"
                :disabled="templateDownloading"
                data-testid="excel-template-button"
                @click="handleDownloadTemplate"
              >
                <Download :size="15" :stroke-width="1.9" aria-hidden="true" />
                下载导入模板
              </MagneticButton>
            </header>

            <div v-if="importError" class="file-alert" role="alert" data-testid="excel-import-error">
              <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
              <span>{{ importError }}</span>
            </div>

            <div class="excel-import-bar">
              <input
                ref="importInputRef"
                class="excel-import-bar__input"
                type="file"
                accept=".xlsx,.xls"
                :disabled="importing"
                data-testid="excel-import-input"
                @change="handleImportFileChange"
              />
              <MagneticButton
                variant="secondary"
                size="sm"
                :magnetic="false"
                :disabled="importing"
                data-testid="excel-import-choose"
                @click="chooseImportFile"
              >
                <FileSpreadsheet :size="15" :stroke-width="1.9" aria-hidden="true" />
                选择 Excel 文件
              </MagneticButton>
              <div v-if="importFile" class="excel-import-file" data-testid="excel-import-file">
                <span class="file-ext-badge file-ext-badge--attendance">{{ fileExtensionLabel({ extension: '', originalName: importFile.name }) }}</span>
                <strong>{{ importFile.name }}</strong>
                <span>{{ formatFileSize(importFile.size) }}</span>
                <button
                  type="button"
                  class="excel-import-file__clear"
                  aria-label="移除已选 Excel 文件"
                  :disabled="importing"
                  data-testid="excel-import-clear"
                  @click="clearImportFile"
                >
                  <X :size="14" :stroke-width="2" aria-hidden="true" />
                </button>
              </div>
              <span v-else class="excel-import-bar__hint">尚未选择文件</span>
              <div class="excel-import-bar__buttons">
                <MagneticButton
                  variant="secondary"
                  size="sm"
                  :loading="importMode === 'dryRun'"
                  :disabled="!importFile || importing"
                  data-testid="excel-import-dry-run"
                  @click="runImport(true)"
                >
                  校验（不写入）
                </MagneticButton>
                <MagneticButton
                  variant="primary"
                  size="sm"
                  :loading="importMode === 'submit'"
                  :disabled="!importFile || importing"
                  data-testid="excel-import-submit"
                  @click="runImport(false)"
                >
                  <Upload :size="15" :stroke-width="1.9" aria-hidden="true" />
                  正式导入
                </MagneticButton>
              </div>
            </div>

            <div v-if="importResult" class="excel-result" data-testid="excel-import-result">
              <div class="excel-result__head">
                <span
                  class="excel-result__badge"
                  :class="importResult.failureCount > 0 ? 'is-warning' : 'is-success'"
                >
                  <CheckCircle2 v-if="importResult.failureCount === 0" :size="15" :stroke-width="1.9" aria-hidden="true" />
                  <AlertTriangle v-else :size="15" :stroke-width="1.9" aria-hidden="true" />
                  {{ importResult.dryRun ? '预校验结果' : '正式导入结果' }}
                </span>
                <span class="excel-result__summary">
                  {{ importResult.dryRun ? '校验通过的数据尚未写入数据库' : '已处理全部有效行' }}
                </span>
              </div>
              <div class="excel-result__stats">
                <div class="excel-stat">
                  <span>总行数</span>
                  <strong data-testid="excel-import-stat-total">{{ importResult.totalRows }}</strong>
                </div>
                <div class="excel-stat excel-stat--success">
                  <span>成功</span>
                  <strong data-testid="excel-import-stat-success">{{ importResult.successCount }}</strong>
                </div>
                <div class="excel-stat excel-stat--danger">
                  <span>失败</span>
                  <strong data-testid="excel-import-stat-failure">{{ importResult.failureCount }}</strong>
                </div>
              </div>
              <div v-if="importResult.errors.length > 0" class="excel-errors-wrap">
                <table class="file-table excel-errors-table" data-testid="excel-import-errors">
                  <thead>
                    <tr>
                      <th scope="col">Excel 行号</th>
                      <th scope="col">错误原因</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(item, index) in importResult.errors" :key="`${item.rowNumber}-${index}`">
                      <td class="excel-errors-table__row">第 {{ item.rowNumber }} 行</td>
                      <td>{{ item.message }}</td>
                    </tr>
                  </tbody>
                </table>
                <p v-if="importResult.errorsTruncated" class="excel-errors-note" data-testid="excel-import-errors-truncated">
                  错误明细超过 200 条，仅显示前 200 条；请修正后重新上传校验。
                </p>
              </div>
              <p v-else class="excel-result__ok">
                {{ importResult.dryRun ? '全部数据校验通过，可以执行正式导入。' : '全部数据已成功导入。' }}
              </p>
            </div>
          </GlassSurface>

          <GlassSurface
            v-if="canAttendanceManage"
            variant="regular"
            radius="card"
            padding="md"
            class="file-section"
            data-testid="excel-records-export"
          >
            <header class="file-section__head">
              <div>
                <h2>考勤记录导出</h2>
                <p>按月份、状态与关键词导出当前数据范围内的考勤记录（.xlsx，最多 {{ FILE_LIMITS.exportMaxRows }} 行）。</p>
              </div>
            </header>
            <div v-if="exportRecordsError" class="file-alert" role="alert" data-testid="excel-records-export-error">
              <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
              <span>{{ exportRecordsError }}</span>
            </div>
            <form class="file-filter" @submit.prevent="handleExportRecords">
              <div class="file-filter__field">
                <label for="excel-export-month">月份</label>
                <input
                  id="excel-export-month"
                  v-model="exportMonth"
                  type="month"
                  data-testid="excel-export-month"
                />
              </div>
              <div class="file-filter__field">
                <label for="excel-export-status">考勤状态</label>
                <select id="excel-export-status" v-model="exportStatus" data-testid="excel-export-status">
                  <option v-for="item in ATTENDANCE_EXPORT_STATUS_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="file-filter__field file-filter__field--keyword">
                <label for="excel-export-keyword">关键词</label>
                <input
                  id="excel-export-keyword"
                  v-model="exportKeyword"
                  type="text"
                  :maxlength="FILE_LIMITS.maxKeyword"
                  placeholder="员工姓名 / 部门 / 备注"
                  data-testid="excel-export-keyword"
                />
              </div>
              <div class="file-filter__actions">
                <MagneticButton
                  type="submit"
                  variant="primary"
                  size="sm"
                  :loading="exportingRecords"
                  :disabled="exportingRecords"
                  data-testid="excel-export-records-button"
                >
                  <Download :size="15" :stroke-width="1.9" aria-hidden="true" />
                  导出考勤记录
                </MagneticButton>
              </div>
            </form>
          </GlassSurface>

          <GlassSurface
            v-if="canAnnualStats"
            variant="regular"
            radius="card"
            padding="md"
            class="file-section"
            data-testid="excel-annual-export"
          >
            <header class="file-section__head">
              <div>
                <h2>年假统计导出</h2>
                <p>导出指定年度的员工年假明细与汇总两个 Sheet（.xlsx，最多 {{ FILE_LIMITS.exportMaxRows }} 行）。</p>
              </div>
            </header>
            <div v-if="annualExportError" class="file-alert" role="alert" data-testid="excel-annual-export-error">
              <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
              <span>{{ annualExportError }}</span>
            </div>
            <form class="file-filter" @submit.prevent="handleExportAnnual">
              <div class="file-filter__field">
                <label for="excel-export-year">统计年度</label>
                <input
                  id="excel-export-year"
                  v-model.number="exportYear"
                  type="number"
                  min="2000"
                  max="2100"
                  step="1"
                  data-testid="excel-export-year"
                />
              </div>
              <div class="file-filter__field file-filter__field--keyword">
                <label for="excel-export-annual-keyword">关键词</label>
                <input
                  id="excel-export-annual-keyword"
                  v-model="annualKeyword"
                  type="text"
                  :maxlength="FILE_LIMITS.maxKeyword"
                  placeholder="员工姓名 / 部门"
                  data-testid="excel-export-annual-keyword"
                />
              </div>
              <div class="file-filter__actions">
                <MagneticButton
                  type="submit"
                  variant="primary"
                  size="sm"
                  :loading="exportingAnnual"
                  :disabled="exportingAnnual"
                  data-testid="excel-export-annual-button"
                >
                  <Download :size="15" :stroke-width="1.9" aria-hidden="true" />
                  导出年假统计
                </MagneticButton>
              </div>
            </form>
          </GlassSurface>
        </div>
      </template>
    </FluidTabs>

    <FileUploadModal
      :open="uploadOpen"
      :submitting="uploading"
      :error="uploadError"
      @update:open="handleUploadOpen"
      @submit="handleUploadSubmit"
    />
    <FileDeleteModal
      :open="deleteTarget !== null"
      :file="deleteTarget"
      :deleting="deleting"
      :error="deleteError"
      @update:open="handleDeleteOpen"
      @confirm="handleDeleteConfirm"
    />
  </section>
</template>

<style scoped>
.file-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.file-hero {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--space-4);
}

.file-hero__intro {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  max-width: 700px;
}

.file-hero__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  align-self: flex-start;
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.03em;
}

.file-hero h1 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: -0.02em;
}

.file-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.file-hero__chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.file-hero__chips span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-card);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
}

.file-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.file-section {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.file-section__head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.file-section__head h2 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.01em;
}

.file-section__head p {
  margin: var(--space-1) 0 0;
  max-width: 760px;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.file-section__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.file-section__count {
  display: inline-flex;
  align-items: center;
  padding: var(--space-1) var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.file-filter {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: var(--space-3);
}

.file-filter__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 160px;
}

.file-filter__field--keyword {
  flex: 1 1 240px;
  max-width: 380px;
}

.file-filter__field label {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  color: var(--text-tertiary);
}

.file-filter__field input,
.file-filter__field select {
  height: 36px;
  width: 100%;
  padding: 0 0.7rem;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  outline: none;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.file-filter__field input:focus,
.file-filter__field select:focus {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.file-filter__search {
  position: relative;
  display: flex;
  align-items: center;
}

.file-filter__search svg {
  position: absolute;
  left: 10px;
  color: var(--text-tertiary);
  pointer-events: none;
}

.file-filter__search input {
  padding-left: 32px;
}

.file-filter__actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.file-alert {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  padding: var(--space-3);
  border: 1px solid color-mix(in srgb, var(--danger) 36%, transparent);
  border-radius: var(--radius-md);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: 1.5;
}

.file-alert span {
  flex: 1;
  min-width: 160px;
}

.file-loading {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  padding: var(--space-8) var(--space-4);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.file-loading__spinner {
  width: 16px;
  height: 16px;
  border: 2px solid var(--border-default);
  border-top-color: var(--accent-blue);
  border-radius: 50%;
  animation: file-spin 0.8s linear infinite;
}

@keyframes file-spin {
  to {
    transform: rotate(360deg);
  }
}

.file-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  padding: var(--space-8) var(--space-4);
  color: var(--text-tertiary);
  text-align: center;
}

.file-empty--inline {
  padding: var(--space-6) var(--space-4);
  border: 1px dashed var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-control);
}

.file-empty h2,
.file-empty h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
}

.file-empty h3 {
  font-size: var(--font-size-base);
}

.file-empty p {
  margin: 0;
  max-width: 560px;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.file-table-wrap {
  overflow-x: auto;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.file-table {
  width: 100%;
  min-width: 860px;
  border-collapse: collapse;
  font-size: var(--font-size-sm);
}

.file-table th {
  padding: var(--space-3);
  text-align: left;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  color: var(--text-tertiary);
  letter-spacing: 0.03em;
  white-space: nowrap;
  border-bottom: 1px solid var(--border-subtle);
}

.file-table td {
  padding: var(--space-3);
  vertical-align: middle;
  color: var(--text-secondary);
  border-bottom: 1px solid var(--border-subtle);
}

.file-table tbody tr:last-child td {
  border-bottom: none;
}

.file-table tbody tr:hover {
  background: var(--surface-hover);
}

.file-name-cell {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 220px;
}

.file-ext-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 42px;
  height: 24px;
  padding: 0 var(--space-2);
  border-radius: var(--radius-pill);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
  flex-shrink: 0;
}

.file-ext-badge--general {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.file-ext-badge--contract {
  background: var(--success-soft);
  color: var(--success-ink);
}

.file-ext-badge--invoice {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.file-ext-badge--attendance {
  background: color-mix(in srgb, var(--accent-purple) 18%, transparent);
  color: var(--accent-purple);
}

.file-ext-badge--other {
  background: var(--surface-hover);
  color: var(--text-secondary);
}

.file-name-cell__meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.file-name-cell__meta strong {
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 260px;
}

.file-name-cell__meta small {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
}

.file-category {
  display: inline-flex;
  align-items: center;
  padding: var(--space-1) var(--space-2);
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
}

.file-category--general {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.file-category--contract {
  background: var(--success-soft);
  color: var(--success-ink);
}

.file-category--invoice {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.file-category--attendance {
  background: color-mix(in srgb, var(--accent-purple) 18%, transparent);
  color: var(--accent-purple);
}

.file-category--other {
  background: var(--surface-hover);
  color: var(--text-secondary);
}

.file-table__numeric,
.file-table__time {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.file-table__time {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
}

.file-table__remark {
  max-width: 200px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-user-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  white-space: nowrap;
}

.file-user-cell strong {
  font-weight: var(--font-weight-medium);
  color: var(--text-primary);
}

.file-user-cell small {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.file-row-actions {
  display: flex;
  align-items: center;
  gap: var(--space-1);
  white-space: nowrap;
}

.excel-import-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.excel-import-bar__input {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
}

.excel-import-bar__hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.excel-import-file {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  min-width: 0;
  padding: var(--space-1) var(--space-2);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-card);
  font-size: var(--font-size-xs);
  color: var(--text-secondary);
}

.excel-import-file strong {
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--text-primary);
  font-weight: var(--font-weight-semibold);
}

.excel-import-file__clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border: none;
  border-radius: 50%;
  background: var(--surface-control);
  color: var(--text-secondary);
  cursor: pointer;
}

.excel-import-bar__buttons {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-left: auto;
}

.excel-result {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.excel-result__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
}

.excel-result__badge {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
  padding: var(--space-1) var(--space-3);
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.excel-result__badge.is-success {
  background: var(--success-soft);
  color: var(--success-ink);
}

.excel-result__badge.is-warning {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.excel-result__summary {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.excel-result__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-3);
}

.excel-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-card);
}

.excel-stat span {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.excel-stat strong {
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-bold);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.excel-stat--success strong {
  color: var(--success-ink);
}

.excel-stat--danger strong {
  color: var(--danger-ink);
}

.excel-errors-wrap {
  overflow-x: auto;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-card);
}

.excel-errors-table {
  min-width: 480px;
}

.excel-errors-table__row {
  white-space: nowrap;
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  color: var(--danger-ink);
}

.excel-errors-note {
  margin: 0;
  padding: var(--space-2) var(--space-3);
  font-size: var(--font-size-xs);
  color: var(--warning-ink);
  border-top: 1px solid var(--border-subtle);
}

.excel-result__ok {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--success-ink);
}

@media (max-width: 820px) {
  .file-hero h1 {
    font-size: var(--font-size-2xl);
  }

  .file-filter__field--keyword {
    max-width: none;
  }

  .excel-import-bar__buttons {
    margin-left: 0;
    width: 100%;
  }
}

@media (max-width: 520px) {
  .file-hero h1 {
    font-size: var(--font-size-xl);
  }

  .file-section__actions {
    width: 100%;
  }

  .file-filter__field {
    min-width: 100%;
  }

  .file-filter__actions {
    width: 100%;
  }

  .excel-result__stats {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .file-loading__spinner {
    animation: none;
  }
}
</style>