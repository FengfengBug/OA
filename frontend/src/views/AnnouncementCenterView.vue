<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import {
  AlertTriangle,
  Archive,
  BarChart3,
  CheckCheck,
  Clock3,
  Eye,
  FilePlus2,
  Inbox,
  Mail,
  MailOpen,
  Megaphone,
  Pencil,
  Pin,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
  Send,
  ShieldAlert,
  Trash2,
  UserRound,
} from '@lucide/vue'
import {
  ApiError,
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
} from '@/api'
import type {
  AnnouncementCategory,
  AnnouncementDetail,
  AnnouncementManageSummary,
  AnnouncementOverview,
  AnnouncementPriority,
  AnnouncementReadStatus,
  AnnouncementRecipient,
  AnnouncementStats,
  AnnouncementStatus,
  AnnouncementSummary,
  PageResult,
  SaveAnnouncementPayload,
} from '@/api/announcements'
import {
  FluidTabs,
  GlassSurface,
  MagneticButton,
  SpringModal,
  useToast,
} from '@/design-system'
import type { FluidTabItem } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import AnnouncementDetailModal from '@/components/announcements/AnnouncementDetailModal.vue'
import AnnouncementEditorModal from '@/components/announcements/AnnouncementEditorModal.vue'
import AnnouncementPagination from '@/components/announcements/AnnouncementPagination.vue'
import AnnouncementStatsModal from '@/components/announcements/AnnouncementStatsModal.vue'
import type { AnnouncementStatsQuery } from '@/components/announcements/AnnouncementStatsModal.vue'
import {
  ANNOUNCEMENT_LIMITS,
  ANNOUNCEMENT_PERMISSIONS,
  CATEGORY_OPTIONS,
  PRIORITY_OPTIONS,
  READ_STATUS_OPTIONS,
  STATUS_OPTIONS,
  categoryLabel,
  formatAnnouncementDateTime,
  formatReadRate,
  isAbortError,
  priorityLabel,
  priorityTone,
  readRateWidth,
  statusLabel,
  statusTone,
  validateWithdrawReason,
} from '@/components/announcements/announcement-presenter'

type AnnouncementTab = 'feed' | 'manage'
type ConfirmKind = 'publish' | 'withdraw' | 'delete'

const FEED_PAGE_SIZE = 8
const MANAGE_PAGE_SIZE = 8
const STATS_PAGE_SIZE = 10

const auth = useAuthStore()
const { push: pushToast } = useToast()

const canList = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.list))
const canManage = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.manage))
const canCreate = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.create))
const canUpdate = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.update))
const canPublish = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.publish))
const canDelete = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.delete))
const canStats = computed(() => auth.hasPermission(ANNOUNCEMENT_PERMISSIONS.stats))

const activeTab = ref<AnnouncementTab>('feed')

const tabItems = computed<FluidTabItem[]>(() => {
  const items: FluidTabItem[] = []
  if (canList.value) {
    const unread = overview.value.unreadCount
    items.push({
      value: 'feed',
      label: '全部公告',
      icon: Megaphone,
      badge: unread > 0 ? unread : undefined,
    })
  }
  if (canManage.value) {
    items.push({
      value: 'manage',
      label: '公告管理',
      icon: FilePlus2,
    })
  }
  return items
})

const hasAnyAccess = computed(() => tabItems.value.length > 0)

// ---------------------------------------------------------------------------
// 概览
// ---------------------------------------------------------------------------

const overview = ref<AnnouncementOverview>({
  publishedCount: 0,
  readCount: 0,
  unreadCount: 0,
  urgentUnreadCount: 0,
})
const overviewError = ref('')
let overviewSeq = 0

async function loadOverview() {
  if (!canList.value) return
  const seq = ++overviewSeq
  try {
    const data = await getAnnouncementOverviewApi()
    if (seq !== overviewSeq) return
    overview.value = data
    overviewError.value = ''
  } catch (error) {
    if (seq !== overviewSeq) return
    overviewError.value = errorMessage(error, '公告概览加载失败')
  }
}

// ---------------------------------------------------------------------------
// 阅读列表
// ---------------------------------------------------------------------------

const feedFilters = reactive<{
  readStatus: AnnouncementReadStatus
  category: AnnouncementCategory | ''
  priority: AnnouncementPriority | ''
  keyword: string
}>({
  readStatus: 'ALL',
  category: '',
  priority: '',
  keyword: '',
})
const feedRecords = ref<AnnouncementSummary[]>([])
const feedTotal = ref(0)
const feedPage = ref(1)
const feedLoading = ref(false)
const feedError = ref('')
let feedSeq = 0
let feedAbort: AbortController | null = null

const feedHasFilters = computed(
  () =>
    feedFilters.readStatus !== 'ALL' ||
    Boolean(feedFilters.category) ||
    Boolean(feedFilters.priority) ||
    feedFilters.keyword.trim().length > 0,
)

async function loadFeed() {
  if (!canList.value) return
  if (feedAbort) feedAbort.abort()
  const controller = new AbortController()
  feedAbort = controller
  const seq = ++feedSeq
  feedLoading.value = true
  feedError.value = ''
  try {
    const data = await listAnnouncementsApi(
      {
        page: feedPage.value,
        size: FEED_PAGE_SIZE,
        readStatus: feedFilters.readStatus,
        category: feedFilters.category || undefined,
        priority: feedFilters.priority || undefined,
        keyword: feedFilters.keyword.trim() || undefined,
      },
      controller.signal,
    )
    if (seq !== feedSeq) return
    if (data.records.length === 0 && data.total > 0 && feedPage.value > 1) {
      feedPage.value = Math.max(1, Math.ceil(data.total / FEED_PAGE_SIZE))
      await loadFeed()
      return
    }
    feedRecords.value = data.records
    feedTotal.value = data.total
  } catch (error) {
    if (seq !== feedSeq || isAbortError(error)) return
    feedRecords.value = []
    feedTotal.value = 0
    feedError.value = errorMessage(error, '加载公告列表失败，请稍后重试')
  } finally {
    if (seq === feedSeq) feedLoading.value = false
    if (feedAbort === controller) feedAbort = null
  }
}

function applyFeedFilters() {
  feedPage.value = 1
  void loadFeed()
}

function resetFeedFilters() {
  feedFilters.readStatus = 'ALL'
  feedFilters.category = ''
  feedFilters.priority = ''
  feedFilters.keyword = ''
  applyFeedFilters()
}

function handleFeedPage(next: number) {
  if (next === feedPage.value || feedLoading.value) return
  feedPage.value = next
  void loadFeed()
}

// ---------------------------------------------------------------------------
// 管理列表
// ---------------------------------------------------------------------------

const manageFilters = reactive<{
  status: AnnouncementStatus | ''
  category: AnnouncementCategory | ''
  priority: AnnouncementPriority | ''
  keyword: string
}>({
  status: '',
  category: '',
  priority: '',
  keyword: '',
})
const manageRecords = ref<AnnouncementManageSummary[]>([])
const manageTotal = ref(0)
const managePage = ref(1)
const manageLoading = ref(false)
const manageError = ref('')
let manageSeq = 0
let manageAbort: AbortController | null = null

const manageHasFilters = computed(
  () =>
    Boolean(manageFilters.status) ||
    Boolean(manageFilters.category) ||
    Boolean(manageFilters.priority) ||
    manageFilters.keyword.trim().length > 0,
)

async function loadManage() {
  if (!canManage.value) return
  if (manageAbort) manageAbort.abort()
  const controller = new AbortController()
  manageAbort = controller
  const seq = ++manageSeq
  manageLoading.value = true
  manageError.value = ''
  try {
    const data = await listManageAnnouncementsApi(
      {
        page: managePage.value,
        size: MANAGE_PAGE_SIZE,
        status: manageFilters.status || undefined,
        category: manageFilters.category || undefined,
        priority: manageFilters.priority || undefined,
        keyword: manageFilters.keyword.trim() || undefined,
      },
      controller.signal,
    )
    if (seq !== manageSeq) return
    if (data.records.length === 0 && data.total > 0 && managePage.value > 1) {
      managePage.value = Math.max(1, Math.ceil(data.total / MANAGE_PAGE_SIZE))
      await loadManage()
      return
    }
    manageRecords.value = data.records
    manageTotal.value = data.total
  } catch (error) {
    if (seq !== manageSeq || isAbortError(error)) return
    manageRecords.value = []
    manageTotal.value = 0
    manageError.value = errorMessage(error, '加载公告管理列表失败，请稍后重试')
  } finally {
    if (seq === manageSeq) manageLoading.value = false
    if (manageAbort === controller) manageAbort = null
  }
}

function applyManageFilters() {
  managePage.value = 1
  void loadManage()
}

function resetManageFilters() {
  manageFilters.status = ''
  manageFilters.category = ''
  manageFilters.priority = ''
  manageFilters.keyword = ''
  applyManageFilters()
}

function handleManagePage(next: number) {
  if (next === managePage.value || manageLoading.value) return
  managePage.value = next
  void loadManage()
}

function handleTabChange(value: string) {
  const next: AnnouncementTab = value === 'manage' ? 'manage' : 'feed'
  if (next === 'manage' && !canManage.value) return
  if (next === 'feed' && !canList.value) return
  if (next === activeTab.value) return
  activeTab.value = next
  if (next === 'feed') {
    void loadOverview()
    void loadFeed()
  } else {
    void loadManage()
  }
}

function refreshActive() {
  if (activeTab.value === 'feed') {
    void loadOverview()
    void loadFeed()
  } else {
    void loadManage()
  }
}

// ---------------------------------------------------------------------------
// 全部标为已读
// ---------------------------------------------------------------------------

const markingAll = ref(false)
const showMarkAll = computed(
  () => canList.value && overview.value.unreadCount > 0,
)

async function markAllRead() {
  if (markingAll.value || !canList.value) return
  markingAll.value = true
  try {
    const result = await markAllAnnouncementsReadApi()
    pushToast({
      title: '已全部标为已读',
      description:
        result.markedCount > 0
          ? `本次新标记 ${result.markedCount} 条公告，当前未读 ${result.unreadCount} 条`
          : '当前没有需要标记的未读公告',
      tone: 'success',
      duration: 3000,
    })
    await Promise.all([
      loadOverview(),
      loadFeed(),
      ...(canManage.value ? [loadManage()] : []),
    ])
  } catch (error) {
    pushToast({
      title: '一键已读失败',
      description: errorMessage(error, '请稍后重试'),
      tone: 'danger',
      duration: 3600,
    })
  } finally {
    markingAll.value = false
  }
}

// ---------------------------------------------------------------------------
// 公告详情与自动已读
// ---------------------------------------------------------------------------

const detailOpen = ref(false)
const detailLoading = ref(false)
const detailError = ref('')
const detailRecord = ref<AnnouncementDetail | null>(null)
let detailSeq = 0

async function openDetail(id: number, fromTab: AnnouncementTab = activeTab.value) {
  const seq = ++detailSeq
  detailOpen.value = true
  detailLoading.value = true
  detailError.value = ''
  detailRecord.value = null
  try {
    const detail = await getAnnouncementDetailApi(id)
    if (seq !== detailSeq) return
    detailRecord.value = detail
    detailLoading.value = false
    if (
      fromTab === 'feed' &&
      canList.value &&
      detail.status === 'PUBLISHED' &&
      !detail.read
    ) {
      try {
        const result = await markAnnouncementReadApi(id)
        if (seq !== detailSeq) return
        detailRecord.value = { ...detail, read: true, readAt: result.readAt }
        pushToast({
          title: '已标记为已读',
          description: detail.title,
          tone: 'success',
          duration: 2200,
        })
        await Promise.all([
          loadOverview(),
          ...(activeTab.value === 'feed' ? [loadFeed()] : []),
          ...(canManage.value ? [loadManage()] : []),
        ])
      } catch (error) {
        if (seq !== detailSeq) return
        pushToast({
          title: '标记已读失败',
          description: errorMessage(error, '请稍后重试'),
          tone: 'warning',
          duration: 3200,
        })
      }
    }
  } catch (error) {
    if (seq !== detailSeq) return
    detailLoading.value = false
    detailError.value = errorMessage(error, '加载公告详情失败，请稍后重试')
  }
}

function handleDetailOpen(value: boolean) {
  detailOpen.value = value
  if (!value) detailSeq += 1
}

// ---------------------------------------------------------------------------
// 新建 / 编辑草稿
// ---------------------------------------------------------------------------

const editorOpen = ref(false)
const editorMode = ref<'create' | 'edit'>('create')
const editorInitial = ref<AnnouncementDetail | null>(null)
const editorSubmitting = ref(false)
const editorError = ref('')
const openingEditorId = ref<number | null>(null)

function openCreate() {
  if (!canCreate.value) return
  editorMode.value = 'create'
  editorInitial.value = null
  editorError.value = ''
  editorOpen.value = true
}

async function openEdit(item: AnnouncementManageSummary) {
  if (!canUpdate.value || item.status !== 'DRAFT' || openingEditorId.value !== null) return
  openingEditorId.value = item.id
  try {
    const detail = await getAnnouncementDetailApi(item.id)
    editorMode.value = 'edit'
    editorInitial.value = detail
    editorError.value = ''
    editorOpen.value = true
  } catch (error) {
    pushToast({
      title: '加载草稿失败',
      description: errorMessage(error, '请稍后重试'),
      tone: 'danger',
      duration: 3200,
    })
  } finally {
    openingEditorId.value = null
  }
}

async function handleEditorSubmit(payload: SaveAnnouncementPayload) {
  if (editorSubmitting.value) return
  editorSubmitting.value = true
  editorError.value = ''
  try {
    if (editorMode.value === 'edit' && editorInitial.value) {
      const updated = await updateAnnouncementApi(editorInitial.value.id, payload)
      pushToast({
        title: '草稿已保存',
        description: `${updated.noticeNo} 已更新，可继续编辑或发布`,
        tone: 'success',
        duration: 2800,
      })
    } else {
      const created = await createAnnouncementApi(payload)
      pushToast({
        title: '草稿已创建',
        description: `${created.noticeNo} 已保存，发布后启用用户才会看到`,
        tone: 'success',
        duration: 2800,
      })
    }
    editorOpen.value = false
    await Promise.all([
      loadManage(),
      ...(canList.value ? [loadOverview()] : []),
    ])
  } catch (error) {
    editorError.value = errorMessage(error, '保存公告草稿失败，请稍后重试')
  } finally {
    editorSubmitting.value = false
  }
}

// ---------------------------------------------------------------------------
// 发布 / 下架 / 删除确认
// ---------------------------------------------------------------------------

const confirmOpen = ref(false)
const confirmKind = ref<ConfirmKind>('publish')
const confirmTarget = ref<AnnouncementManageSummary | null>(null)
const confirmSubmitting = ref(false)
const confirmError = ref('')
const withdrawReason = ref('')

const confirmTitle = computed(() => {
  if (confirmKind.value === 'publish') return '发布公告'
  if (confirmKind.value === 'withdraw') return '下架公告'
  return '删除公告草稿'
})

const confirmDescription = computed(() => {
  if (confirmKind.value === 'publish') {
    return '发布后将立即出现在已发布公告列表，并向所有启用用户推送实时通知（操作人自动标记为已读）。该操作不可直接撤回编辑，请确认内容无误。'
  }
  if (confirmKind.value === 'withdraw') {
    return '下架后普通读者将不再看到该公告，已读统计仍保留；可在管理列表继续查看该公告及其统计。'
  }
  return '仅草稿可删除；删除为逻辑删除，删除后无法恢复。'
})

const confirmButtonLabel = computed(() => {
  if (confirmSubmitting.value) return '处理中…'
  if (confirmKind.value === 'publish') return '确认发布'
  if (confirmKind.value === 'withdraw') return '确认下架'
  return '确认删除'
})

const confirmButtonVariant = computed<'primary' | 'danger' | 'danger-ghost'>(() => {
  if (confirmKind.value === 'publish') return 'primary'
  if (confirmKind.value === 'delete') return 'danger'
  return 'danger-ghost'
})

function askConfirm(kind: ConfirmKind, item: AnnouncementManageSummary) {
  if (kind === 'publish' && (!canPublish.value || item.status !== 'DRAFT')) return
  if (kind === 'withdraw' && (!canPublish.value || item.status !== 'PUBLISHED')) return
  if (kind === 'delete' && (!canDelete.value || item.status !== 'DRAFT')) return
  confirmKind.value = kind
  confirmTarget.value = item
  confirmError.value = ''
  withdrawReason.value = ''
  confirmOpen.value = true
}

function handleConfirmOpen(value: boolean) {
  if (confirmSubmitting.value) return
  confirmOpen.value = value
  if (!value) confirmTarget.value = null
}

async function submitConfirm() {
  if (confirmSubmitting.value || !confirmTarget.value) return
  const target = confirmTarget.value
  if (confirmKind.value === 'withdraw') {
    const reasonError = validateWithdrawReason(withdrawReason.value)
    if (reasonError) {
      confirmError.value = reasonError
      return
    }
  }
  confirmSubmitting.value = true
  confirmError.value = ''
  try {
    if (confirmKind.value === 'publish') {
      const published = await publishAnnouncementApi(target.id)
      pushToast({
        title: '公告已发布',
        description: `${published.noticeNo} 已发布，已向启用用户推送实时通知`,
        tone: 'success',
        duration: 3200,
      })
    } else if (confirmKind.value === 'withdraw') {
      await withdrawAnnouncementApi(target.id, withdrawReason.value)
      pushToast({
        title: '公告已下架',
        description: `${target.noticeNo} 已下架，普通读者不再可见`,
        tone: 'info',
        duration: 2800,
      })
    } else {
      await deleteAnnouncementApi(target.id)
      pushToast({
        title: '公告草稿已删除',
        description: `${target.noticeNo} · ${target.title}`,
        tone: 'success',
        duration: 2600,
      })
    }
    confirmOpen.value = false
    confirmTarget.value = null
    await Promise.all([
      loadManage(),
      ...(canList.value ? [loadOverview(), loadFeed()] : []),
    ])
  } catch (error) {
    confirmError.value = errorMessage(error, '操作失败，请稍后重试')
  } finally {
    confirmSubmitting.value = false
  }
}

// ---------------------------------------------------------------------------
// 已读 / 未读统计
// ---------------------------------------------------------------------------

const statsOpen = ref(false)
const statsTarget = ref<AnnouncementManageSummary | null>(null)
const statsData = ref<AnnouncementStats | null>(null)
const readersPage = ref<PageResult<AnnouncementRecipient> | null>(null)
const statsLoading = ref(false)
const readersLoading = ref(false)
const statsError = ref('')
const statsPage = ref(1)
const statsReaderFilter = reactive<{
  readStatus: AnnouncementReadStatus
  keyword: string
}>({
  readStatus: 'ALL',
  keyword: '',
})
let statsSeq = 0
let readersSeq = 0
let readersAbort: AbortController | null = null

async function loadReaders() {
  const target = statsTarget.value
  if (!target) return
  if (readersAbort) readersAbort.abort()
  const controller = new AbortController()
  readersAbort = controller
  const seq = ++readersSeq
  readersLoading.value = true
  try {
    const data = await listAnnouncementReadersApi(
      target.id,
      {
        page: statsPage.value,
        size: STATS_PAGE_SIZE,
        readStatus: statsReaderFilter.readStatus,
        keyword: statsReaderFilter.keyword || undefined,
      },
      controller.signal,
    )
    if (seq !== readersSeq) return
    if (data.records.length === 0 && data.total > 0 && statsPage.value > 1) {
      statsPage.value = Math.max(1, Math.ceil(data.total / STATS_PAGE_SIZE))
      await loadReaders()
      return
    }
    readersPage.value = data
    statsError.value = ''
  } catch (error) {
    if (seq !== readersSeq || isAbortError(error)) return
    statsError.value = errorMessage(error, '加载接收人明细失败，请稍后重试')
  } finally {
    if (seq === readersSeq) readersLoading.value = false
    if (readersAbort === controller) readersAbort = null
  }
}

async function loadStatsAndReaders() {
  const target = statsTarget.value
  if (!target) return
  const seq = ++statsSeq
  statsLoading.value = true
  statsError.value = ''
  try {
    const data = await getAnnouncementStatsApi(target.id)
    if (seq !== statsSeq) return
    statsData.value = data
    await loadReaders()
  } catch (error) {
    if (seq !== statsSeq) return
    statsError.value = errorMessage(error, '加载公告统计失败，请稍后重试')
  } finally {
    if (seq === statsSeq) statsLoading.value = false
  }
}

function openStats(item: AnnouncementManageSummary) {
  if (!canStats.value || item.status === 'DRAFT') return
  statsTarget.value = item
  statsData.value = null
  readersPage.value = null
  statsError.value = ''
  statsPage.value = 1
  statsReaderFilter.readStatus = 'ALL'
  statsReaderFilter.keyword = ''
  statsOpen.value = true
  void loadStatsAndReaders()
}

function handleStatsOpen(value: boolean) {
  statsOpen.value = value
  if (!value) {
    statsSeq += 1
    readersSeq += 1
    if (readersAbort) {
      readersAbort.abort()
      readersAbort = null
    }
  }
}

function handleStatsQuery(query: AnnouncementStatsQuery) {
  statsReaderFilter.readStatus = query.readStatus
  statsReaderFilter.keyword = query.keyword
  statsPage.value = query.page
  if (!statsData.value) {
    void loadStatsAndReaders()
    return
  }
  void loadReaders()
}

// ---------------------------------------------------------------------------
// 生命周期
// ---------------------------------------------------------------------------

function errorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    return error.message || fallback
  }
  return fallback
}

const busy = computed(() => (activeTab.value === 'feed' ? feedLoading.value : manageLoading.value))

watch(
  tabItems,
  (items) => {
    if (items.length === 0) return
    if (!items.some((item) => item.value === activeTab.value)) {
      activeTab.value = items[0]!.value as AnnouncementTab
    }
  },
  { immediate: true },
)

onMounted(() => {
  if (canList.value) {
    activeTab.value = 'feed'
    void loadOverview()
    void loadFeed()
  } else if (canManage.value) {
    activeTab.value = 'manage'
    void loadManage()
  }
})

onBeforeUnmount(() => {
  feedAbort?.abort()
  manageAbort?.abort()
  readersAbort?.abort()
})
</script>

<template>
  <div class="announcement-page">
    <GlassSurface class="ann-hero" variant="regular" radius="card" padding="lg">
      <div class="ann-hero__copy">
        <span class="ann-hero__eyebrow">
          <Megaphone :size="15" :stroke-width="1.9" aria-hidden="true" />
          Task7.1 · 公告通知与已读统计
        </span>
        <h2>公告中心</h2>
        <p>
          集中查看公司通知、制度、活动与系统公告；打开未读公告会自动记录已读回执。具备管理权限的成员可起草、编辑、发布、下架公告，并实时查看已读率与接收人明细。
        </p>
      </div>

      <div v-if="canList" class="ann-hero__stats" aria-label="公告概览">
        <div class="hero-stat">
          <span class="hero-stat__label">
            <Megaphone :size="14" :stroke-width="1.8" aria-hidden="true" />
            已发布公告
          </span>
          <strong data-testid="overview-published">{{ overview.publishedCount }}</strong>
        </div>
        <div class="hero-stat">
          <span class="hero-stat__label">
            <MailOpen :size="14" :stroke-width="1.8" aria-hidden="true" />
            我已读
          </span>
          <strong data-testid="overview-read">{{ overview.readCount }}</strong>
        </div>
        <div class="hero-stat" :class="{ 'is-highlight': overview.unreadCount > 0 }">
          <span class="hero-stat__label">
            <Mail :size="14" :stroke-width="1.8" aria-hidden="true" />
            我未读
          </span>
          <strong data-testid="overview-unread">{{ overview.unreadCount }}</strong>
        </div>
        <div class="hero-stat" :class="{ 'is-danger': overview.urgentUnreadCount > 0 }">
          <span class="hero-stat__label">
            <AlertTriangle :size="14" :stroke-width="1.8" aria-hidden="true" />
            未读紧急
          </span>
          <strong data-testid="overview-urgent">{{ overview.urgentUnreadCount }}</strong>
        </div>
      </div>
      <p v-if="overviewError && canList" class="ann-hero__warn" role="status">
        {{ overviewError }}
      </p>
    </GlassSurface>

    <div v-if="!hasAnyAccess" class="ann-empty" data-testid="announcement-no-permission">
      <ShieldAlert :size="34" :stroke-width="1.5" aria-hidden="true" />
      <h3>暂无公告访问权限</h3>
      <p>
        当前账号还没有公告权限（如 <code>collaboration:announcement:list</code>），请联系管理员在
        RBAC 中授权后再访问。
      </p>
    </div>

    <template v-else>
      <section class="ann-toolbar" aria-label="公告操作栏">
        <FluidTabs
          :items="tabItems"
          :model-value="activeTab"
          size="md"
          aria-label="公告视图切换"
          @update:model-value="handleTabChange"
        />

        <div class="ann-toolbar__actions">
          <MagneticButton
            v-if="showMarkAll"
            variant="secondary"
            size="sm"
            :loading="markingAll"
            data-testid="mark-all-read"
            @click="markAllRead"
          >
            <CheckCheck v-if="!markingAll" :size="14" :stroke-width="1.8" aria-hidden="true" />
            全部标为已读
          </MagneticButton>
          <MagneticButton
            v-if="canManage && canCreate"
            variant="primary"
            size="sm"
            data-testid="create-announcement"
            @click="openCreate"
          >
            <Plus :size="15" :stroke-width="2" aria-hidden="true" />
            新建公告
          </MagneticButton>
          <MagneticButton
            variant="ghost"
            size="sm"
            :icon-only="true"
            :magnetic="false"
            :loading="busy"
            aria-label="刷新当前公告列表"
            data-testid="refresh-announcements"
            @click="refreshActive"
          >
            <RefreshCw v-if="!busy" :size="15" :stroke-width="1.8" aria-hidden="true" />
          </MagneticButton>
        </div>
      </section>

      <!-- 阅读端 -->
      <FluidTabs
        v-if="tabItems.length > 0"
        :items="tabItems"
        :model-value="activeTab"
        class="ann-tabs-body"
        aria-label="公告内容"
        @update:model-value="handleTabChange"
      >
        <template #panel-feed>
          <div v-if="canList" class="ann-panel" data-testid="feed-panel">
            <section class="ann-filters" aria-label="公告筛选">
              <div class="ann-filter-field ann-filter-field--grow">
                <label for="feed-keyword">搜索公告</label>
                <div class="ann-input-wrap">
                  <Search :size="15" :stroke-width="1.75" aria-hidden="true" />
                  <input
                    id="feed-keyword"
                    v-model="feedFilters.keyword"
                    type="search"
                    :maxlength="ANNOUNCEMENT_LIMITS.keyword"
                    placeholder="搜索编号、标题、摘要或正文"
                    autocomplete="off"
                    data-testid="feed-keyword"
                    @keydown.enter.prevent="applyFeedFilters"
                  />
                </div>
              </div>
              <div class="ann-filter-field">
                <label for="feed-read-status">阅读状态</label>
                <select
                  id="feed-read-status"
                  v-model="feedFilters.readStatus"
                  class="ann-select"
                  data-testid="feed-filter-read"
                  @change="applyFeedFilters"
                >
                  <option v-for="item in READ_STATUS_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-field">
                <label for="feed-category">公告分类</label>
                <select
                  id="feed-category"
                  v-model="feedFilters.category"
                  class="ann-select"
                  data-testid="feed-filter-category"
                  @change="applyFeedFilters"
                >
                  <option value="">全部分类</option>
                  <option v-for="item in CATEGORY_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-field">
                <label for="feed-priority">优先级</label>
                <select
                  id="feed-priority"
                  v-model="feedFilters.priority"
                  class="ann-select"
                  data-testid="feed-filter-priority"
                  @change="applyFeedFilters"
                >
                  <option value="">全部优先级</option>
                  <option v-for="item in PRIORITY_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-actions">
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :disabled="!feedHasFilters"
                  data-testid="feed-reset-filters"
                  @click="resetFeedFilters"
                >
                  <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
                  重置
                </MagneticButton>
                <MagneticButton
                  variant="secondary"
                  size="sm"
                  :magnetic="false"
                  data-testid="feed-search"
                  @click="applyFeedFilters"
                >
                  查询
                </MagneticButton>
              </div>
            </section>

            <div v-if="feedLoading" class="ann-skeleton" role="status" aria-live="polite" data-testid="feed-loading">
              <div v-for="index in 3" :key="index" class="ann-skeleton__card">
                <span></span><span></span><span></span>
              </div>
              <span class="ann-sr-only">正在加载公告列表…</span>
            </div>

            <div v-else-if="feedError" class="ann-state ann-state--error" role="alert" data-testid="feed-error">
              <AlertTriangle :size="26" :stroke-width="1.6" aria-hidden="true" />
              <h3>公告加载失败</h3>
              <p>{{ feedError }}</p>
              <MagneticButton
                variant="secondary"
                size="sm"
                :magnetic="false"
                data-testid="feed-retry"
                @click="loadFeed"
              >
                <RefreshCw :size="14" :stroke-width="1.75" aria-hidden="true" />
                重新加载
              </MagneticButton>
            </div>

            <div v-else-if="feedRecords.length === 0" class="ann-state" data-testid="feed-empty">
              <Inbox :size="30" :stroke-width="1.5" aria-hidden="true" />
              <h3>{{ feedHasFilters ? '没有符合条件的公告' : '暂时没有已发布公告' }}</h3>
              <p>
                {{ feedHasFilters ? '试试清空筛选条件或更换关键词。' : '有新的公告发布后，会第一时间出现在这里并推送实时通知。' }}
              </p>
              <MagneticButton
                v-if="feedHasFilters"
                variant="ghost"
                size="sm"
                :magnetic="false"
                data-testid="feed-empty-reset"
                @click="resetFeedFilters"
              >
                清空筛选
              </MagneticButton>
            </div>

            <template v-else>
              <div class="feed-list" data-testid="feed-list">
                <article
                  v-for="item in feedRecords"
                  :key="item.id"
                  class="feed-card"
                  :class="{ 'is-unread': !item.read, 'is-pinned': item.pinned }"
                  :data-priority="priorityTone(item.priority)"
                  :data-testid="`feed-card-${item.id}`"
                  @click="openDetail(item.id, 'feed')"
                >
                  <div class="feed-card__rail" aria-hidden="true"></div>
                  <div class="feed-card__main">
                    <div class="feed-card__badges">
                      <span v-if="!item.read" class="feed-card__unread" :data-testid="`feed-unread-${item.id}`">
                        未读
                      </span>
                      <span v-else class="feed-card__read">已读</span>
                      <span v-if="item.pinned" class="ann-pill" data-tone="pinned">
                        <Pin :size="12" :stroke-width="1.9" aria-hidden="true" />
                        置顶
                      </span>
                      <span class="ann-pill" :data-tone="priorityTone(item.priority)">
                        {{ priorityLabel(item.priority) }}
                      </span>
                      <span class="ann-pill" data-tone="neutral">
                        {{ categoryLabel(item.category) }}
                      </span>
                    </div>

                    <h3 class="feed-card__title">
                      <button
                        type="button"
                        :data-testid="`feed-card-open-${item.id}`"
                        @click.stop="openDetail(item.id, 'feed')"
                      >
                        {{ item.title }}
                      </button>
                    </h3>
                    <p class="feed-card__summary">{{ item.summary || '暂无摘要，点击查看公告正文。' }}</p>

                    <div class="feed-card__meta">
                      <span>
                        <UserRound :size="13" :stroke-width="1.75" aria-hidden="true" />
                        {{ item.publisherName }}
                      </span>
                      <span>
                        <Clock3 :size="13" :stroke-width="1.75" aria-hidden="true" />
                        {{ formatAnnouncementDateTime(item.publishedAt || item.createdAt) }}
                      </span>
                      <span v-if="item.read && item.readAt" data-testid="`feed-read-at-${item.id}`">
                        已读于 {{ formatAnnouncementDateTime(item.readAt) }}
                      </span>
                      <span v-else-if="!item.read" class="feed-card__hint">打开详情自动标记已读</span>
                    </div>
                  </div>

                  <div class="feed-card__action">
                    <MagneticButton
                      variant="ghost"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`feed-open-btn-${item.id}`"
                      @click.stop="openDetail(item.id, 'feed')"
                    >
                      查看详情
                    </MagneticButton>
                  </div>
                </article>
              </div>

              <AnnouncementPagination
                :page="feedPage"
                :total="feedTotal"
                :size="FEED_PAGE_SIZE"
                :disabled="feedLoading"
                aria-label="公告列表分页"
                test-id-prefix="feed-pagination"
                @change="handleFeedPage"
              />
            </template>
          </div>
        </template>

        <template #panel-manage>
          <div v-if="canManage" class="ann-panel" data-testid="manage-panel">
            <section class="ann-filters" aria-label="公告管理筛选">
              <div class="ann-filter-field ann-filter-field--grow">
                <label for="manage-keyword">搜索管理列表</label>
                <div class="ann-input-wrap">
                  <Search :size="15" :stroke-width="1.75" aria-hidden="true" />
                  <input
                    id="manage-keyword"
                    v-model="manageFilters.keyword"
                    type="search"
                    :maxlength="ANNOUNCEMENT_LIMITS.keyword"
                    placeholder="搜索编号、标题、摘要或发布人"
                    autocomplete="off"
                    data-testid="manage-keyword"
                    @keydown.enter.prevent="applyManageFilters"
                  />
                </div>
              </div>
              <div class="ann-filter-field">
                <label for="manage-status">公告状态</label>
                <select
                  id="manage-status"
                  v-model="manageFilters.status"
                  class="ann-select"
                  data-testid="manage-filter-status"
                  @change="applyManageFilters"
                >
                  <option value="">全部状态</option>
                  <option v-for="item in STATUS_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-field">
                <label for="manage-category">公告分类</label>
                <select
                  id="manage-category"
                  v-model="manageFilters.category"
                  class="ann-select"
                  data-testid="manage-filter-category"
                  @change="applyManageFilters"
                >
                  <option value="">全部分类</option>
                  <option v-for="item in CATEGORY_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-field">
                <label for="manage-priority">优先级</label>
                <select
                  id="manage-priority"
                  v-model="manageFilters.priority"
                  class="ann-select"
                  data-testid="manage-filter-priority"
                  @change="applyManageFilters"
                >
                  <option value="">全部优先级</option>
                  <option v-for="item in PRIORITY_OPTIONS" :key="item.value" :value="item.value">
                    {{ item.label }}
                  </option>
                </select>
              </div>
              <div class="ann-filter-actions">
                <MagneticButton
                  variant="ghost"
                  size="sm"
                  :magnetic="false"
                  :disabled="!manageHasFilters"
                  data-testid="manage-reset-filters"
                  @click="resetManageFilters"
                >
                  <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
                  重置
                </MagneticButton>
                <MagneticButton
                  variant="secondary"
                  size="sm"
                  :magnetic="false"
                  data-testid="manage-search"
                  @click="applyManageFilters"
                >
                  查询
                </MagneticButton>
              </div>
            </section>

            <div v-if="manageLoading" class="ann-skeleton" role="status" aria-live="polite" data-testid="manage-loading">
              <div v-for="index in 3" :key="index" class="ann-skeleton__card">
                <span></span><span></span><span></span>
              </div>
              <span class="ann-sr-only">正在加载公告管理列表…</span>
            </div>

            <div v-else-if="manageError" class="ann-state ann-state--error" role="alert" data-testid="manage-error">
              <AlertTriangle :size="26" :stroke-width="1.6" aria-hidden="true" />
              <h3>管理列表加载失败</h3>
              <p>{{ manageError }}</p>
              <MagneticButton
                variant="secondary"
                size="sm"
                :magnetic="false"
                data-testid="manage-retry"
                @click="loadManage"
              >
                <RefreshCw :size="14" :stroke-width="1.75" aria-hidden="true" />
                重新加载
              </MagneticButton>
            </div>

            <div v-else-if="manageRecords.length === 0" class="ann-state" data-testid="manage-empty">
              <Inbox :size="30" :stroke-width="1.5" aria-hidden="true" />
              <h3>{{ manageHasFilters ? '没有符合条件的公告' : '还没有任何公告' }}</h3>
              <p>
                {{ manageHasFilters ? '调整或清空筛选条件后再试。' : '点击右上角「新建公告」保存第一份草稿，再发布给全员。' }}
              </p>
              <MagneticButton
                v-if="manageHasFilters"
                variant="ghost"
                size="sm"
                :magnetic="false"
                data-testid="manage-empty-reset"
                @click="resetManageFilters"
              >
                清空筛选
              </MagneticButton>
              <MagneticButton
                v-else-if="canCreate"
                variant="primary"
                size="sm"
                :magnetic="false"
                data-testid="manage-empty-create"
                @click="openCreate"
              >
                <Plus :size="14" :stroke-width="1.9" aria-hidden="true" />
                新建公告
              </MagneticButton>
            </div>

            <template v-else>
              <div class="manage-list" data-testid="manage-list">
                <article
                  v-for="item in manageRecords"
                  :key="item.id"
                  class="manage-card"
                  :data-status="statusTone(item.status)"
                  :data-testid="`manage-card-${item.id}`"
                >
                  <div class="manage-card__head">
                    <div class="manage-card__title-wrap">
                      <div class="manage-card__badges">
                        <span class="ann-pill" :data-tone="statusTone(item.status)">
                          {{ statusLabel(item.status) }}
                        </span>
                        <span class="ann-pill" :data-tone="priorityTone(item.priority)">
                          {{ priorityLabel(item.priority) }}
                        </span>
                        <span class="ann-pill" data-tone="neutral">
                          {{ categoryLabel(item.category) }}
                        </span>
                        <span v-if="item.pinned" class="ann-pill" data-tone="pinned">
                          <Pin :size="12" :stroke-width="1.9" aria-hidden="true" />
                          置顶
                        </span>
                      </div>
                      <h3>{{ item.title }}</h3>
                      <p class="manage-card__meta">
                        <span>{{ item.noticeNo }}</span>
                        <span>发布人 {{ item.publisherName }}</span>
                        <span v-if="item.publishedAt">发布于 {{ formatAnnouncementDateTime(item.publishedAt) }}</span>
                        <span v-else>创建于 {{ formatAnnouncementDateTime(item.createdAt) }}</span>
                        <span v-if="item.withdrawnAt">下架于 {{ formatAnnouncementDateTime(item.withdrawnAt) }}</span>
                      </p>
                      <p v-if="item.summary" class="manage-card__summary">{{ item.summary }}</p>
                    </div>
                  </div>

                  <div v-if="item.status !== 'DRAFT'" class="manage-card__metrics">
                    <div class="manage-metric">
                      <span>接收人</span>
                      <strong :data-testid="`manage-total-${item.id}`">{{ item.totalRecipients }}</strong>
                    </div>
                    <div class="manage-metric">
                      <span>已读</span>
                      <strong :data-testid="`manage-read-${item.id}`">{{ item.readCount }}</strong>
                    </div>
                    <div class="manage-metric">
                      <span>未读</span>
                      <strong :data-testid="`manage-unread-${item.id}`">{{ item.unreadCount }}</strong>
                    </div>
                    <div class="manage-metric">
                      <span>已读率</span>
                      <strong :data-testid="`manage-rate-${item.id}`">{{ formatReadRate(item.readRate) }}</strong>
                    </div>
                  </div>
                  <div v-if="item.status !== 'DRAFT'" class="manage-card__progress" aria-hidden="true">
                    <div :style="{ width: `${readRateWidth(item.readRate)}%` }"></div>
                  </div>
                  <p v-else class="manage-card__draft-note">
                    草稿仅管理端可见，发布后开始向启用用户推送通知并统计已读情况。
                  </p>

                  <div class="manage-card__actions">
                    <MagneticButton
                      variant="ghost"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`manage-view-${item.id}`"
                      @click="openDetail(item.id, 'manage')"
                    >
                      <Eye :size="14" :stroke-width="1.75" aria-hidden="true" />
                      查看
                    </MagneticButton>
                    <MagneticButton
                      v-if="item.status === 'DRAFT' && canUpdate"
                      variant="secondary"
                      size="sm"
                      :magnetic="false"
                      :loading="openingEditorId === item.id"
                      :data-testid="`manage-edit-${item.id}`"
                      @click="openEdit(item)"
                    >
                      <Pencil v-if="openingEditorId !== item.id" :size="14" :stroke-width="1.75" aria-hidden="true" />
                      编辑
                    </MagneticButton>
                    <MagneticButton
                      v-if="item.status === 'DRAFT' && canPublish"
                      variant="primary"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`manage-publish-${item.id}`"
                      @click="askConfirm('publish', item)"
                    >
                      <Send :size="14" :stroke-width="1.75" aria-hidden="true" />
                      发布
                    </MagneticButton>
                    <MagneticButton
                      v-if="item.status === 'PUBLISHED' && canPublish"
                      variant="danger-ghost"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`manage-withdraw-${item.id}`"
                      @click="askConfirm('withdraw', item)"
                    >
                      <Archive :size="14" :stroke-width="1.75" aria-hidden="true" />
                      下架
                    </MagneticButton>
                    <MagneticButton
                      v-if="item.status !== 'DRAFT' && canStats"
                      variant="secondary"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`manage-stats-${item.id}`"
                      @click="openStats(item)"
                    >
                      <BarChart3 :size="14" :stroke-width="1.75" aria-hidden="true" />
                      已读统计
                    </MagneticButton>
                    <MagneticButton
                      v-if="item.status === 'DRAFT' && canDelete"
                      variant="danger-ghost"
                      size="sm"
                      :magnetic="false"
                      :data-testid="`manage-delete-${item.id}`"
                      @click="askConfirm('delete', item)"
                    >
                      <Trash2 :size="14" :stroke-width="1.75" aria-hidden="true" />
                      删除
                    </MagneticButton>
                  </div>
                </article>
              </div>

              <AnnouncementPagination
                :page="managePage"
                :total="manageTotal"
                :size="MANAGE_PAGE_SIZE"
                :disabled="manageLoading"
                aria-label="公告管理分页"
                test-id-prefix="manage-pagination"
                @change="handleManagePage"
              />
            </template>
          </div>
        </template>
      </FluidTabs>
    </template>

    <AnnouncementDetailModal
      :open="detailOpen"
      :detail="detailRecord"
      :loading="detailLoading"
      :error="detailError"
      @update:open="handleDetailOpen"
    />

    <AnnouncementEditorModal
      :open="editorOpen"
      :mode="editorMode"
      :initial="editorInitial"
      :submitting="editorSubmitting"
      :error="editorError"
      @update:open="editorOpen = $event"
      @submit="handleEditorSubmit"
    />

    <AnnouncementStatsModal
      :open="statsOpen"
      :notice-no="statsTarget?.noticeNo"
      :title="statsTarget?.title"
      :stats="statsData"
      :readers="readersPage"
      :loading="statsLoading"
      :readers-loading="readersLoading"
      :error="statsError"
      :filter="statsReaderFilter"
      :page="statsPage"
      :page-size="STATS_PAGE_SIZE"
      @update:open="handleStatsOpen"
      @query="handleStatsQuery"
    />

    <SpringModal
      :open="confirmOpen"
      :title="confirmTitle"
      :description="confirmDescription"
      size="md"
      :close-on-overlay="!confirmSubmitting"
      :close-on-esc="!confirmSubmitting"
      @update:open="handleConfirmOpen"
    >
      <div v-if="confirmTarget" class="confirm-body" data-testid="confirm-dialog">
        <div class="confirm-target">
          <span class="ann-pill" :data-tone="priorityTone(confirmTarget.priority)">
            {{ priorityLabel(confirmTarget.priority) }}
          </span>
          <strong>{{ confirmTarget.title }}</strong>
          <small>{{ confirmTarget.noticeNo }} · {{ confirmTarget.publisherName }}</small>
        </div>

        <div v-if="confirmKind === 'withdraw'" class="confirm-field">
          <label for="withdraw-reason">下架原因（可选，最多 {{ ANNOUNCEMENT_LIMITS.withdrawReason }} 字）</label>
          <textarea
            id="withdraw-reason"
            v-model="withdrawReason"
            rows="3"
            :maxlength="ANNOUNCEMENT_LIMITS.withdrawReason"
            placeholder="例如：内容需要更新，暂时下架"
            data-testid="withdraw-reason-input"
          ></textarea>
          <span class="confirm-counter">{{ withdrawReason.trim().length }} / {{ ANNOUNCEMENT_LIMITS.withdrawReason }}</span>
        </div>

        <p v-if="confirmError" class="confirm-error" role="alert" data-testid="confirm-error">
          <AlertTriangle :size="15" :stroke-width="1.8" aria-hidden="true" />
          {{ confirmError }}
        </p>
      </div>

      <template #footer>
        <MagneticButton
          variant="ghost"
          size="sm"
          :magnetic="false"
          :disabled="confirmSubmitting"
          data-testid="confirm-cancel"
          @click="handleConfirmOpen(false)"
        >
          取消
        </MagneticButton>
        <MagneticButton
          :variant="confirmButtonVariant"
          size="sm"
          :magnetic="false"
          :loading="confirmSubmitting"
          data-testid="confirm-submit"
          @click="submitConfirm"
        >
          {{ confirmButtonLabel }}
        </MagneticButton>
      </template>
    </SpringModal>
  </div>
</template>

<style scoped>
.announcement-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.ann-hero {
  display: flex;
  justify-content: space-between;
  align-items: stretch;
  flex-wrap: wrap;
  gap: var(--space-6);
}

.ann-hero__copy {
  flex: 1 1 420px;
  min-width: 0;
}

.ann-hero__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
}

.ann-hero h2 {
  margin: 0 0 10px;
  font-family: var(--font-display);
  font-size: clamp(26px, 4vw, var(--font-size-3xl));
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.ann-hero__copy p {
  margin: 0;
  max-width: 680px;
  color: var(--text-tertiary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.ann-hero__stats {
  display: grid;
  grid-template-columns: repeat(2, minmax(120px, 1fr));
  gap: var(--space-3);
  flex: 0 1 420px;
  align-content: start;
}

.hero-stat {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.hero-stat__label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  white-space: nowrap;
}

.hero-stat strong {
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  line-height: 1.1;
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.hero-stat.is-highlight strong {
  color: var(--accent-blue-ink);
}

.hero-stat.is-danger strong {
  color: var(--accent-red);
}

.ann-hero__warn {
  flex: 1 1 100%;
  margin: 0;
  color: var(--accent-amber);
  font-size: var(--font-size-sm);
}

.ann-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.ann-toolbar__actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.ann-tabs-body :deep(.fluid-tabs__list) {
  display: none;
}

.ann-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.ann-filters {
  display: flex;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding: var(--space-4);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.ann-filter-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 132px;
}

.ann-filter-field--grow {
  flex: 1 1 240px;
  min-width: 200px;
}

.ann-filter-field label {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  color: var(--text-tertiary);
}

.ann-input-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 11px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-input, var(--bg-subtle));
  color: var(--text-tertiary);
  transition:
    border-color var(--duration-fast) var(--ease-standard),
    box-shadow var(--duration-fast) var(--ease-standard);
}

.ann-input-wrap:focus-within {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.ann-input-wrap input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
}

.ann-input-wrap input::placeholder {
  color: var(--text-tertiary);
}

.ann-select {
  height: 36px;
  min-width: 0;
  padding: 0 30px 0 11px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-input, var(--bg-subtle));
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
  outline: none;
}

.ann-select:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.ann-filter-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
}

.ann-skeleton {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.ann-skeleton__card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: var(--space-5);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.ann-skeleton__card span {
  height: 12px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  animation: ann-pulse 1.4s ease-in-out infinite;
}

.ann-skeleton__card span:nth-child(1) {
  width: 28%;
}

.ann-skeleton__card span:nth-child(2) {
  width: 64%;
  height: 16px;
}

.ann-skeleton__card span:nth-child(3) {
  width: 88%;
}

@keyframes ann-pulse {
  0%,
  100% {
    opacity: 0.55;
  }
  50% {
    opacity: 1;
  }
}

.ann-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-10) var(--space-5);
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-default);
  background: var(--surface-content);
  color: var(--text-tertiary);
  text-align: center;
}

.ann-state h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
}

.ann-state p {
  margin: 0;
  max-width: 440px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.ann-state--error {
  border-color: color-mix(in srgb, var(--accent-red) 34%, transparent);
}

.ann-state--error svg {
  color: var(--accent-red);
}

.feed-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.feed-card {
  position: relative;
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-5);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-card);
  cursor: pointer;
  overflow: hidden;
  transition:
    border-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-base) var(--ease-out),
    background-color var(--duration-fast) var(--ease-standard);
}

.feed-card:hover {
  border-color: var(--border-default);
  transform: translateY(-1px);
}

.feed-card:focus-within {
  border-color: var(--accent-blue);
}

.feed-card.is-unread {
  background: color-mix(in srgb, var(--accent-blue) 5%, var(--surface-card));
  border-color: color-mix(in srgb, var(--accent-blue) 24%, var(--border-subtle));
}

.feed-card__rail {
  position: absolute;
  inset: 0 auto 0 0;
  width: 4px;
  background: transparent;
}

.feed-card.is-unread .feed-card__rail {
  background: var(--accent-blue);
}

.feed-card[data-priority='urgent'] .feed-card__rail {
  background: var(--accent-red);
}

.feed-card[data-priority='important'] .feed-card__rail {
  background: var(--accent-amber);
}

.feed-card__main {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.feed-card__badges,
.manage-card__badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.ann-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  line-height: 1.45;
  white-space: nowrap;
}

.ann-pill[data-tone='urgent'] {
  background: color-mix(in srgb, var(--accent-red) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-red) 36%, transparent);
  color: var(--accent-red);
}

.ann-pill[data-tone='important'] {
  background: color-mix(in srgb, var(--accent-amber) 16%, transparent);
  border-color: color-mix(in srgb, var(--accent-amber) 38%, transparent);
  color: var(--accent-amber);
}

.ann-pill[data-tone='published'] {
  background: color-mix(in srgb, var(--accent-green) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-green) 34%, transparent);
  color: var(--accent-green);
}

.ann-pill[data-tone='draft'] {
  background: color-mix(in srgb, var(--accent-purple) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-purple) 34%, transparent);
  color: var(--accent-purple);
}

.ann-pill[data-tone='withdrawn'] {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.ann-pill[data-tone='pinned'] {
  background: color-mix(in srgb, var(--accent-teal) 16%, transparent);
  border-color: color-mix(in srgb, var(--accent-teal) 36%, transparent);
  color: var(--accent-teal);
}

.feed-card__unread,
.feed-card__read {
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  line-height: 1.45;
}

.feed-card__unread {
  background: var(--accent-blue);
  color: #fff;
}

.feed-card__read {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.feed-card__title {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-snug);
  letter-spacing: var(--letter-spacing-tight);
}

.feed-card__title button {
  padding: 0;
  border: 0;
  background: none;
  color: var(--text-primary);
  font: inherit;
  letter-spacing: inherit;
  text-align: left;
  cursor: pointer;
}

.feed-card__title button:hover {
  color: var(--accent-blue-ink);
}

.feed-card__title button:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 3px;
  border-radius: 4px;
}

.feed-card__summary {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.feed-card__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 14px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.feed-card__meta span {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.feed-card__hint {
  color: var(--accent-blue-ink);
}

.feed-card__action {
  flex: none;
  align-self: center;
}

.manage-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.manage-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-5);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-card);
  min-width: 0;
}

.manage-card[data-status='draft'] {
  border-style: dashed;
}

.manage-card__title-wrap {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.manage-card__title-wrap h3 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-snug);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
  overflow-wrap: anywhere;
}

.manage-card__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.manage-card__summary {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.manage-card__metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-2);
}

.manage-metric {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  min-width: 0;
}

.manage-metric span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.manage-metric strong {
  color: var(--text-primary);
  font-family: var(--font-mono);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.manage-card__progress {
  height: 6px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  overflow: hidden;
}

.manage-card__progress div {
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--accent-blue), var(--accent-green));
  transition: width var(--duration-base) var(--ease-out);
}

.manage-card__draft-note {
  margin: 0;
  padding: var(--space-3);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.manage-card__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2);
  padding-top: var(--space-1);
}

.ann-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-12) var(--space-5);
  border-radius: var(--radius-card);
  border: 1px dashed var(--border-default);
  background: var(--surface-content);
  color: var(--text-tertiary);
  text-align: center;
}

.ann-empty h3 {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-lg);
}

.ann-empty p {
  margin: 0;
  max-width: 460px;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.ann-empty code {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  padding: 1px 5px;
  border-radius: 4px;
  background: var(--bg-muted);
}

.ann-sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}

.confirm-body {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.confirm-target {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.confirm-target strong {
  color: var(--text-primary);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  overflow-wrap: anywhere;
}

.confirm-target small {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.confirm-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.confirm-field label {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.confirm-field textarea {
  width: 100%;
  padding: 10px 12px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-input, var(--surface-content));
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  resize: vertical;
  outline: none;
}

.confirm-field textarea:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.confirm-counter {
  align-self: flex-end;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.confirm-error {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  margin: 0;
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--accent-red) 36%, transparent);
  background: color-mix(in srgb, var(--accent-red) 10%, transparent);
  color: var(--accent-red);
  font-size: var(--font-size-sm);
}

@media (max-width: 720px) {
  .ann-hero__stats {
    flex-basis: 100%;
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .feed-card {
    flex-direction: column;
  }

  .feed-card__action {
    align-self: flex-start;
  }
}

@media (max-width: 520px) {
  .ann-filter-field,
  .ann-filter-field--grow {
    flex: 1 1 100%;
    min-width: 0;
  }

  .ann-filter-actions {
    margin-left: 0;
    width: 100%;
    justify-content: flex-end;
  }

  .manage-card__metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .ann-hero h2 {
    font-size: var(--font-size-2xl);
  }
}

@media (prefers-reduced-motion: reduce) {
  .ann-skeleton__card span {
    animation: none;
  }

  .feed-card,
  .manage-card__progress div {
    transition: none;
  }
}
</style>