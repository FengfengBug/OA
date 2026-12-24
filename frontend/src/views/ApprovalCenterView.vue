<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  AlertTriangle,
  CheckCircle2,
  ClipboardCheck,
  Clock3,
  Inbox,
  Info,
  LayoutGrid,
  ListChecks,
  RefreshCw,
  RotateCcw,
  Search,
  ShieldAlert,
  X,
  XCircle,
} from '@lucide/vue'
import {
  ApiError,
  addSignWorkflowTaskApi,
  approveWorkflowTaskApi,
  createTaskIdempotencyKey,
  listTodoTasksApi,
  rejectWorkflowTaskApi,
  transferWorkflowTaskApi,
} from '@/api'
import type { TodoTaskItem, WorkflowCommandResult } from '@/api/workflow'
import {
  FluidTabs,
  GlassSurface,
  MagneticButton,
  SpringModal,
  useToast,
} from '@/design-system'
import type { FluidTabItem } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import ApprovalBatchTable from '@/components/approvals/ApprovalBatchTable.vue'
import ApprovalCardStream from '@/components/approvals/ApprovalCardStream.vue'
import ApprovalDrawer from '@/components/approvals/ApprovalDrawer.vue'
import ApprovalPagination from '@/components/approvals/ApprovalPagination.vue'
import type { ApprovalActionPayload } from '@/components/approvals/approval-actions'
import {
  APPROVAL_PAGE_SIZES,
  APPROVAL_VIEW_MODE_KEY,
  PROCESS_FILTER_OPTIONS,
  formatDateTime,
  parseViewMode,
  resolveProcessMeta,
  summarizeTodoStats,
} from '@/components/approvals/approval-presenter'
import type { ApprovalViewMode } from '@/components/approvals/approval-presenter'
import { WORKFLOW_DIAGRAM_PERMISSION } from '@/components/approvals/approval-flow'

type BatchAction = 'approve' | 'reject'

interface BatchFailure {
  taskId: string
  businessKey: string
  title: string
  message: string
}

interface BatchReport {
  action: BatchAction
  successCount: number
  failures: BatchFailure[]
  comment: string
}

const auth = useAuthStore()
const { push: pushToast } = useToast()

const viewMode = ref<ApprovalViewMode>(readViewMode())
const filters = reactive({
  processDefinitionKey: '',
  businessKey: '',
  taskName: '',
})
const tasks = ref<TodoTaskItem[]>([])
const total = ref(0)
const page = ref(1)
const loading = ref(true)
const loadError = ref('')

const selectedIds = ref<string[]>([])
const activeIndex = ref(0)
const expandedTaskId = ref<string | null>(null)

const batchModal = reactive<{
  open: boolean
  action: BatchAction
  comment: string
}>({
  open: false,
  action: 'approve',
  comment: '',
})
const batchSubmitting = ref(false)
const batchReport = ref<BatchReport | null>(null)

const drawerOpen = ref(false)
const drawerTask = ref<TodoTaskItem | null>(null)
const drawerSubmitting = ref(false)
const drawerError = ref('')
let drawerSignature = ''
let drawerIdempotencyKey = ''

let requestSeq = 0
let abortController: AbortController | null = null
let filterTimer: ReturnType<typeof setTimeout> | undefined

const pageSize = computed(() => APPROVAL_PAGE_SIZES[viewMode.value])
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize.value)))
const stats = computed(() => summarizeTodoStats(tasks.value))

const viewTabs = computed<FluidTabItem[]>(() => [
  {
    value: 'cards',
    label: '卡片流',
    icon: LayoutGrid,
  },
  {
    value: 'list',
    label: '批量列表',
    icon: ListChecks,
    badge: selectedIds.value.length > 0 ? selectedIds.value.length : undefined,
  },
])

const activeFilterCount = computed(
  () =>
    [filters.processDefinitionKey, filters.businessKey.trim(), filters.taskName.trim()].filter(
      Boolean,
    ).length,
)
const hasActiveFilters = computed(() => activeFilterCount.value > 0)

const canApprove = computed(() => auth.hasPermission('workflow:task:approve'))
const canReject = computed(() => auth.hasPermission('workflow:task:reject'))
const canTransfer = computed(() => auth.hasPermission('workflow:task:transfer'))
const canAddSign = computed(() => auth.hasPermission('workflow:task:add-sign'))
const canViewFlow = computed(() => auth.hasPermission(WORKFLOW_DIAGRAM_PERMISSION))
const canBatch = computed(() => canApprove.value || canReject.value)
const currentUserId = computed(() => auth.user?.id ?? null)

const selectedSet = computed(() => new Set(selectedIds.value))
const selectedTasks = computed(() =>
  tasks.value.filter((item) => selectedSet.value.has(item.taskId)),
)
const selectedPreview = computed(() =>
  selectedTasks.value.slice(0, 6).map((task) => ({
    task,
    meta: resolveProcessMeta(task),
  })),
)

const batchModalTitle = computed(
  () => `${batchModal.action === 'approve' ? '批量同意' : '批量驳回'} ${selectedTasks.value.length} 项待办`,
)
const batchModalDescription = computed(() =>
  batchModal.action === 'approve'
    ? '将按选中顺序逐条调用正式审批接口，结果写入操作日志与审批记录。'
    : '请注意：不指定回退节点的驳回会终止对应流程实例，且无法恢复。',
)
const batchConfirmLabel = computed(() => {
  if (batchSubmitting.value) return '处理中…'
  return batchModal.action === 'approve' ? '确认批量同意' : '确认批量驳回'
})

const batchReportTone = computed(() => {
  const report = batchReport.value
  if (!report) return 'success'
  if (report.failures.length === 0) return 'success'
  return report.successCount > 0 ? 'warning' : 'danger'
})
const batchReportTitle = computed(() => {
  const report = batchReport.value
  if (!report) return ''
  const actionLabel = report.action === 'approve' ? '同意' : '驳回'
  if (report.failures.length === 0) return `批量${actionLabel}完成：成功 ${report.successCount} 项`
  if (report.successCount > 0) {
    return `批量${actionLabel}部分完成：成功 ${report.successCount} 项，失败 ${report.failures.length} 项`
  }
  return `批量${actionLabel}未成功：${report.failures.length} 项全部失败`
})
const batchReportDescription = computed(() => {
  const report = batchReport.value
  if (!report) return ''
  const commentText = report.comment ? `审批意见「${report.comment}」` : '未填写审批意见'
  return `${commentText} · 已尝试 ${report.successCount + report.failures.length} 项，列表已刷新`
})

function readViewMode(): ApprovalViewMode {
  try {
    return parseViewMode(window.localStorage.getItem(APPROVAL_VIEW_MODE_KEY))
  } catch {
    return 'cards'
  }
}

function persistViewMode(mode: ApprovalViewMode) {
  try {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, mode)
  } catch {
    // 本地存储不可用时忽略，使用当前会话内状态
  }
}

function cancelFilterTimer() {
  if (filterTimer) {
    clearTimeout(filterTimer)
    filterTimer = undefined
  }
}

function resetInteractionState() {
  activeIndex.value = 0
  expandedTaskId.value = null
  selectedIds.value = []
}

async function loadTodos() {
  if (abortController) abortController.abort()
  const controller = new AbortController()
  abortController = controller
  const seq = ++requestSeq
  loading.value = true
  loadError.value = ''
  try {
    const data = await listTodoTasksApi(
      {
        page: page.value,
        size: pageSize.value,
        processDefinitionKey: filters.processDefinitionKey || undefined,
        businessKey: filters.businessKey.trim() || undefined,
        taskName: filters.taskName.trim() || undefined,
      },
      controller.signal,
    )
    if (seq !== requestSeq) return
    if (data.records.length === 0 && data.total > 0 && page.value > 1) {
      page.value = Math.max(1, Math.min(page.value - 1, Math.ceil(data.total / pageSize.value)))
      await loadTodos()
      return
    }
    tasks.value = data.records
    total.value = data.total
    const visible = new Set(data.records.map((item) => item.taskId))
    selectedIds.value = selectedIds.value.filter((id) => visible.has(id))
    if (expandedTaskId.value && !visible.has(expandedTaskId.value)) {
      expandedTaskId.value = null
    }
    if (activeIndex.value >= data.records.length) {
      activeIndex.value = Math.max(0, data.records.length - 1)
    }
  } catch (error) {
    if (seq !== requestSeq) return
    if (error instanceof DOMException && error.name === 'AbortError') return
    tasks.value = []
    total.value = 0
    if (error instanceof ApiError) {
      loadError.value =
        error.status === 403
          ? '当前账号缺少查看待办的权限（workflow:task:todo），请联系管理员授权。'
          : error.message
    } else {
      loadError.value = '加载待办失败，请稍后重试。'
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
    if (abortController === controller) {
      abortController = null
    }
  }
}

function applyFilters() {
  cancelFilterTimer()
  page.value = 1
  resetInteractionState()
  void loadTodos()
}

function scheduleReload() {
  cancelFilterTimer()
  filterTimer = setTimeout(() => {
    filterTimer = undefined
    applyFilters()
  }, 320)
}

function resetFilters() {
  cancelFilterTimer()
  filters.processDefinitionKey = ''
  filters.businessKey = ''
  filters.taskName = ''
  applyFilters()
}

function handleViewModeChange(value: string) {
  const next = parseViewMode(value)
  if (next === viewMode.value) return
  viewMode.value = next
  persistViewMode(next)
  page.value = 1
  resetInteractionState()
  batchReport.value = null
  batchModal.open = false
  void loadTodos()
}

function handlePageChange(next: number) {
  if (next === page.value || next < 1 || next > totalPages.value) return
  cancelFilterTimer()
  page.value = next
  resetInteractionState()
  void loadTodos()
}

function toggleDetails(taskId: string) {
  expandedTaskId.value = expandedTaskId.value === taskId ? null : taskId
}

function setActiveIndex(index: number) {
  if (index >= 0 && index < tasks.value.length) {
    activeIndex.value = index
  }
}

function moveActive(delta: number) {
  const count = tasks.value.length
  if (count === 0) return
  activeIndex.value = (activeIndex.value + delta + count) % count
  expandedTaskId.value = null
}

function toggleActiveSelection() {
  if (viewMode.value !== 'list' || !canBatch.value) return
  const item = tasks.value[activeIndex.value]
  if (!item) return
  const next = new Set(selectedIds.value)
  if (next.has(item.taskId)) next.delete(item.taskId)
  else next.add(item.taskId)
  selectedIds.value = tasks.value
    .filter((task) => next.has(task.taskId))
    .map((task) => task.taskId)
}

function isTypingTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false
  const tag = target.tagName
  return (
    tag === 'INPUT' ||
    tag === 'TEXTAREA' ||
    tag === 'SELECT' ||
    target.isContentEditable
  )
}

function handleGlobalKeydown(event: KeyboardEvent) {
  if (event.defaultPrevented || event.metaKey || event.ctrlKey || event.altKey) return
  if (batchModal.open || drawerOpen.value || isTypingTarget(event.target)) return
  if (loading.value || tasks.value.length === 0) return

  const key = event.key
  if (key === 'j' || key === 'J') {
    event.preventDefault()
    moveActive(1)
    return
  }
  if (key === 'k' || key === 'K') {
    event.preventDefault()
    moveActive(-1)
    return
  }
  if (key === 'Enter') {
    if (
      event.target instanceof HTMLElement &&
      event.target.closest('button, a, [role="button"], input, textarea, select')
    ) {
      return
    }
    const item = tasks.value[activeIndex.value]
    if (item) {
      event.preventDefault()
      toggleDetails(item.taskId)
    }
    return
  }
  if ((key === 'x' || key === 'X' || key === ' ') && viewMode.value === 'list') {
    event.preventDefault()
    toggleActiveSelection()
    return
  }
  if (key === 'Escape' && expandedTaskId.value) {
    event.preventDefault()
    expandedTaskId.value = null
  }
}

function openBatchModal(action: BatchAction) {
  if (batchSubmitting.value || selectedTasks.value.length === 0) return
  if (action === 'approve' && !canApprove.value) {
    pushToast({
      title: '缺少批量同意权限',
      description: '当前账号未授予 workflow:task:approve。',
      tone: 'warning',
      duration: 3600,
    })
    return
  }
  if (action === 'reject' && !canReject.value) {
    pushToast({
      title: '缺少批量驳回权限',
      description: '当前账号未授予 workflow:task:reject。',
      tone: 'warning',
      duration: 3600,
    })
    return
  }
  batchModal.action = action
  batchModal.comment = ''
  batchModal.open = true
}

function closeBatchModal() {
  if (batchSubmitting.value) return
  batchModal.open = false
}

function handleBatchOpenChange(open: boolean) {
  if (!open) closeBatchModal()
}

async function confirmBatch() {
  if (batchSubmitting.value) return
  const action = batchModal.action
  const targets = [...selectedTasks.value]
  if (targets.length === 0) {
    batchModal.open = false
    return
  }
  const comment = batchModal.comment.trim()
  batchSubmitting.value = true
  let successCount = 0
  const failures: BatchFailure[] = []

  for (const task of targets) {
    try {
      const idempotencyKey = createTaskIdempotencyKey(action)
      if (action === 'approve') {
        await approveWorkflowTaskApi(task.taskId, comment || undefined, idempotencyKey)
      } else {
        await rejectWorkflowTaskApi(task.taskId, comment || undefined, idempotencyKey)
      }
      successCount += 1
    } catch (error) {
      failures.push({
        taskId: task.taskId,
        businessKey: task.businessKey,
        title: task.taskName,
        message: error instanceof Error ? error.message : '操作失败',
      })
    }
  }

  batchSubmitting.value = false
  batchModal.open = false
  batchModal.comment = ''
  batchReport.value = { action, successCount, failures, comment }
  selectedIds.value = []

  const actionLabel = action === 'approve' ? '同意' : '驳回'
  if (failures.length === 0) {
    pushToast({
      id: `approval-batch-${Date.now()}`,
      title: `已批量${actionLabel} ${successCount} 项待办`,
      description: '审批结果已写入，待办列表已刷新。',
      tone: 'success',
      duration: 4200,
    })
  } else if (successCount > 0) {
    pushToast({
      id: `approval-batch-${Date.now()}`,
      title: `批量${actionLabel}部分完成`,
      description: `成功 ${successCount} 项，失败 ${failures.length} 项，请查看结果说明。`,
      tone: 'warning',
      duration: 5200,
    })
  } else {
    pushToast({
      id: `approval-batch-${Date.now()}`,
      title: `批量${actionLabel}未成功`,
      description: `${failures.length} 项均失败，请查看结果说明。`,
      tone: 'danger',
      duration: 5600,
    })
  }

  await loadTodos()
}

function openApprovalDrawer(taskId: string, index?: number) {
  if (drawerSubmitting.value) return
  const target = tasks.value.find((item) => item.taskId === taskId)
  if (!target) return
  if (typeof index === 'number' && index >= 0 && index < tasks.value.length) {
    activeIndex.value = index
  }
  drawerTask.value = target
  drawerError.value = ''
  drawerSignature = ''
  drawerIdempotencyKey = ''
  drawerOpen.value = true
}

function closeApprovalDrawer() {
  if (drawerSubmitting.value) return
  drawerOpen.value = false
  drawerError.value = ''
}

function handleDrawerOpenChange(open: boolean) {
  if (open) {
    drawerOpen.value = true
  } else {
    closeApprovalDrawer()
  }
}

function clearDrawerError() {
  drawerError.value = ''
}

function describeDrawerSuccess(
  payload: ApprovalActionPayload,
  result: WorkflowCommandResult,
): { title: string; description: string } {
  const task = drawerTask.value
  const businessKey = result.businessKey || task?.businessKey || '当前业务'
  switch (payload.action) {
    case 'approve': {
      if (result.status === 'COMPLETED' || result.processEnded) {
        return {
          title: '审批已通过，流程完成',
          description: `业务 ${businessKey} 已全部审批通过。`,
        }
      }
      if (result.status === 'SIGN_PENDING') {
        return {
          title: '已同意，等待加签参与人',
          description: `业务 ${businessKey} 仍有 ${result.pendingUserIds?.length ?? 0} 人待同意。`,
        }
      }
      if (result.status === 'DELEGATE_RESOLVED') {
        return {
          title: '已同意，退回原办理人确认',
          description: `业务 ${businessKey} 的委派任务已退回原办理人。`,
        }
      }
      return {
        title: '已同意，流程已推进',
        description: `业务 ${businessKey} 已进入下一节点。`,
      }
    }
    case 'reject': {
      const targetNode = result.targetNode || payload.targetNode
      if (targetNode) {
        return {
          title: `已驳回至节点 ${targetNode}`,
          description: `业务 ${businessKey} 已退回该节点重新办理。`,
        }
      }
      return {
        title: '已驳回，流程已终止',
        description: `业务 ${businessKey} 的流程实例已终止。`,
      }
    }
    case 'transfer': {
      const assignee = result.assignee || payload.targetUser
      return {
        title: `已转办给用户 ${assignee}`,
        description: `业务 ${businessKey} 已由目标用户继续办理。`,
      }
    }
    default: {
      const added = payload.users?.length ?? 0
      const pending = result.pendingUserIds?.length ?? added
      return {
        title: `已加签 ${added} 人`,
        description: `业务 ${businessKey} 待共同同意 ${pending} 人，全部同意后任务才会推进。`,
      }
    }
  }
}

async function submitApprovalAction(payload: ApprovalActionPayload) {
  if (drawerSubmitting.value) return
  const signature = JSON.stringify(payload)
  if (signature !== drawerSignature || !drawerIdempotencyKey) {
    drawerSignature = signature
    drawerIdempotencyKey = createTaskIdempotencyKey(payload.action)
  }
  drawerSubmitting.value = true
  drawerError.value = ''
  try {
    let result: WorkflowCommandResult
    if (payload.action === 'approve') {
      result = await approveWorkflowTaskApi(
        payload.taskId,
        payload.comment,
        drawerIdempotencyKey,
      )
    } else if (payload.action === 'reject') {
      result = await rejectWorkflowTaskApi(
        payload.taskId,
        payload.comment,
        drawerIdempotencyKey,
        payload.targetNode,
      )
    } else if (payload.action === 'transfer') {
      result = await transferWorkflowTaskApi(
        payload.taskId,
        payload.targetUser as number,
        payload.comment,
        drawerIdempotencyKey,
      )
    } else {
      result = await addSignWorkflowTaskApi(
        payload.taskId,
        payload.users as number[],
        payload.comment,
        drawerIdempotencyKey,
      )
    }
    const message = describeDrawerSuccess(payload, result)
    drawerOpen.value = false
    drawerTask.value = null
    drawerError.value = ''
    drawerSignature = ''
    drawerIdempotencyKey = ''
    pushToast({
      id: `approval-drawer-${Date.now()}`,
      title: message.title,
      description: message.description,
      tone: 'success',
      duration: 4400,
    })
    await loadTodos()
  } catch (error) {
    drawerError.value =
      error instanceof ApiError ? error.message : '办理失败，请稍后重试。'
  } finally {
    drawerSubmitting.value = false
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleGlobalKeydown)
  void loadTodos()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleGlobalKeydown)
  cancelFilterTimer()
  if (abortController) abortController.abort()
})
</script>

<template>
  <div class="approval-page">
    <GlassSurface class="approval-hero" variant="regular" radius="card" padding="lg">
      <div class="approval-hero__copy">
        <span class="approval-hero__eyebrow">
          <ClipboardCheck :size="15" :stroke-width="1.9" aria-hidden="true" />
          Task6.2 · 审批中心
        </span>
        <h2>待办审批</h2>
        <p>
          卡片流用于快速扫视与 J / K 聚焦，点击「办理」可在右侧抽屉完成同意、驳回、转办与加签；切换批量列表可勾选多条集中处理。
        </p>
      </div>
      <div class="approval-hero__stats" aria-label="待办概览">
        <div class="hero-stat">
          <span>待办总数</span>
          <strong data-testid="stat-total">{{ total }}</strong>
        </div>
        <div class="hero-stat">
          <span>当前页</span>
          <strong>{{ stats.pageCount }}</strong>
        </div>
        <div class="hero-stat">
          <span>本页催办</span>
          <strong :class="{ 'is-warning': stats.urgedCount > 0 }" data-testid="stat-urged">
            {{ stats.urgedCount }}
          </strong>
        </div>
        <div class="hero-stat">
          <span>本页加签 / 委派</span>
          <strong data-testid="stat-special">{{ stats.specialCount }}</strong>
        </div>
      </div>
    </GlassSurface>

    <section class="approval-filters" aria-label="待办筛选">
      <div class="approval-filter-field approval-filter-field--grow">
        <label for="approval-filter-business-key">业务标识</label>
        <div class="approval-input-wrap">
          <Search :size="15" :stroke-width="1.75" aria-hidden="true" />
          <input
            id="approval-filter-business-key"
            v-model="filters.businessKey"
            type="search"
            maxlength="128"
            placeholder="搜索业务单号，如 LV-2026..."
            autocomplete="off"
            data-testid="approval-filter-business-key"
            @input="scheduleReload"
            @keydown.enter.prevent="applyFilters"
          />
        </div>
      </div>
      <div class="approval-filter-field">
        <label for="approval-filter-task-name">当前节点</label>
        <div class="approval-input-wrap">
          <Search :size="15" :stroke-width="1.75" aria-hidden="true" />
          <input
            id="approval-filter-task-name"
            v-model="filters.taskName"
            type="search"
            maxlength="128"
            placeholder="如：部门审批"
            autocomplete="off"
            data-testid="approval-filter-task-name"
            @input="scheduleReload"
            @keydown.enter.prevent="applyFilters"
          />
        </div>
      </div>
      <div class="approval-filter-field">
        <label for="approval-filter-process">流程类型</label>
        <select
          id="approval-filter-process"
          v-model="filters.processDefinitionKey"
          class="approval-select"
          data-testid="approval-filter-process"
          @change="applyFilters"
        >
          <option v-for="option in PROCESS_FILTER_OPTIONS" :key="option.value" :value="option.value">
            {{ option.label }}
          </option>
        </select>
      </div>
      <div class="approval-filter-actions">
        <MagneticButton
          variant="ghost"
          size="sm"
          :magnetic="false"
          :disabled="!hasActiveFilters"
          data-testid="approval-filter-reset"
          @click="resetFilters"
        >
          <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
          重置
        </MagneticButton>
        <MagneticButton
          variant="secondary"
          size="sm"
          :loading="loading"
          data-testid="approval-refresh"
          @click="loadTodos()"
        >
          <RefreshCw v-if="!loading" :size="14" :stroke-width="1.75" aria-hidden="true" />
          刷新
        </MagneticButton>
      </div>
    </section>

    <section class="approval-board" aria-label="待办列表">
      <div class="approval-viewbar">
        <FluidTabs
          class="approval-tabs"
          :items="viewTabs"
          :model-value="viewMode"
          size="md"
          aria-label="待办视图模式"
          @update:model-value="handleViewModeChange"
        />
        <p class="approval-viewbar__hint">
          <template v-if="viewMode === 'cards'">
            <kbd>J</kbd> / <kbd>K</kbd> 移动焦点 · <kbd>Enter</kbd> 展开详情 · 每页 {{ pageSize }} 项
          </template>
          <template v-else>
            <kbd>J</kbd> / <kbd>K</kbd> 定位行 · <kbd>X</kbd> 或 <kbd>Space</kbd> 勾选 · 每页
            {{ pageSize }} 项
          </template>
        </p>
      </div>

      <div
        v-if="loading"
        class="approval-skeleton"
        :class="`approval-skeleton--${viewMode}`"
        role="status"
        aria-live="polite"
      >
        <span class="sr-only">正在加载待办任务</span>
        <template v-if="viewMode === 'cards'">
          <div v-for="index in 6" :key="index" class="skeleton-card" aria-hidden="true">
            <div class="skeleton-card__head">
              <span class="skeleton-block skeleton-block--avatar"></span>
              <div class="skeleton-card__lines">
                <span class="skeleton-block skeleton-block--w40"></span>
                <span class="skeleton-block skeleton-block--w24"></span>
              </div>
            </div>
            <span class="skeleton-block skeleton-block--w70 skeleton-block--lg"></span>
            <span class="skeleton-block skeleton-block--w90"></span>
            <span class="skeleton-block skeleton-block--w50"></span>
            <div class="skeleton-card__foot">
              <span class="skeleton-block skeleton-block--w30"></span>
              <span class="skeleton-block skeleton-block--w20"></span>
            </div>
          </div>
        </template>
        <div v-else class="skeleton-table" aria-hidden="true">
          <div v-for="index in 6" :key="index" class="skeleton-row">
            <span class="skeleton-block skeleton-block--checkbox"></span>
            <span class="skeleton-block skeleton-block--w30"></span>
            <span class="skeleton-block skeleton-block--w12"></span>
            <span class="skeleton-block skeleton-block--w20"></span>
            <span class="skeleton-block skeleton-block--w12"></span>
            <span class="skeleton-block skeleton-block--w12"></span>
          </div>
        </div>
      </div>

      <div v-else-if="loadError" class="approval-state approval-state--error" role="alert">
        <span class="approval-state__icon" aria-hidden="true">
          <ShieldAlert :size="26" :stroke-width="1.75" />
        </span>
        <h3>待办加载失败</h3>
        <p>{{ loadError }}</p>
        <div class="approval-state__actions">
          <MagneticButton variant="primary" size="sm" data-testid="approval-retry" @click="loadTodos()">
            <RefreshCw :size="14" :stroke-width="1.75" aria-hidden="true" />
            重新加载
          </MagneticButton>
          <MagneticButton
            v-if="hasActiveFilters"
            variant="secondary"
            size="sm"
            :magnetic="false"
            @click="resetFilters"
          >
            重置筛选
          </MagneticButton>
        </div>
      </div>

      <div v-else-if="tasks.length === 0" class="approval-state approval-state--empty" data-testid="approval-empty">
        <span class="approval-state__icon" aria-hidden="true">
          <Inbox :size="26" :stroke-width="1.75" />
        </span>
        <h3>{{ hasActiveFilters ? '没有匹配的待办' : '暂无待办任务' }}</h3>
        <p>
          {{
            hasActiveFilters
              ? '当前筛选条件下没有匹配的待办，试试放宽关键词或重置筛选条件。'
              : '当前没有需要你处理的流程任务；新的审批到达后会出现在这里。'
          }}
        </p>
        <div class="approval-state__actions">
          <MagneticButton
            v-if="hasActiveFilters"
            variant="primary"
            size="sm"
            data-testid="empty-reset-filters"
            @click="resetFilters"
          >
            <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
            重置筛选
          </MagneticButton>
          <MagneticButton variant="secondary" size="sm" :magnetic="false" @click="loadTodos()">
            <RefreshCw :size="14" :stroke-width="1.75" aria-hidden="true" />
            刷新
          </MagneticButton>
        </div>
      </div>

      <template v-else>
        <div v-if="viewMode === 'list'" class="batch-toolbar" role="region" aria-label="批量操作栏">
          <div class="batch-toolbar__info">
            <span class="batch-toolbar__selected" data-testid="batch-selected-count">
              已选 <strong>{{ selectedIds.length }}</strong> 项
            </span>
            <span v-if="!canBatch" class="batch-toolbar__note">
              <ShieldAlert :size="14" :stroke-width="1.75" aria-hidden="true" />
              当前账号缺少批量审批按钮权限，仅可查看
            </span>
            <span v-else class="batch-toolbar__note">
              <Info :size="14" :stroke-width="1.75" aria-hidden="true" />
              勾选本页待办后依次处理，任一项失败不影响其它已成功项
            </span>
          </div>
          <div class="batch-toolbar__actions">
            <MagneticButton
              v-if="canApprove"
              variant="primary"
              size="sm"
              :magnetic="false"
              :disabled="selectedIds.length === 0 || batchSubmitting"
              data-testid="batch-approve-button"
              @click="openBatchModal('approve')"
            >
              <CheckCircle2 :size="14" :stroke-width="1.9" aria-hidden="true" />
              批量同意
            </MagneticButton>
            <MagneticButton
              v-if="canReject"
              variant="danger"
              size="sm"
              :magnetic="false"
              :disabled="selectedIds.length === 0 || batchSubmitting"
              data-testid="batch-reject-button"
              @click="openBatchModal('reject')"
            >
              <XCircle :size="14" :stroke-width="1.9" aria-hidden="true" />
              批量驳回
            </MagneticButton>
            <MagneticButton
              variant="ghost"
              size="sm"
              :magnetic="false"
              :disabled="selectedIds.length === 0 || batchSubmitting"
              data-testid="batch-clear-button"
              @click="selectedIds = []"
            >
              清除选择
            </MagneticButton>
          </div>
        </div>

        <div
          v-if="viewMode === 'list' && batchReport"
          class="batch-report"
          :class="`batch-report--${batchReportTone}`"
          role="status"
          data-testid="batch-report"
        >
          <div class="batch-report__head">
            <div class="batch-report__copy">
              <strong>{{ batchReportTitle }}</strong>
              <p>{{ batchReportDescription }}</p>
            </div>
            <button
              type="button"
              class="batch-report__close"
              aria-label="关闭批量操作结果"
              data-testid="batch-report-close"
              @click="batchReport = null"
            >
              <X :size="16" :stroke-width="1.75" aria-hidden="true" />
            </button>
          </div>
          <ul v-if="batchReport.failures.length" class="batch-report__failures">
            <li v-for="failure in batchReport.failures" :key="failure.taskId">
              <span class="batch-report__key">{{ failure.businessKey }}</span>
              <span> · {{ failure.title }}：{{ failure.message }}</span>
            </li>
          </ul>
        </div>

        <ApprovalCardStream
          v-if="viewMode === 'cards'"
          :items="tasks"
          :active-index="activeIndex"
          :expanded-task-id="expandedTaskId"
          @toggle-details="toggleDetails"
          @update:active-index="setActiveIndex"
          @handle="openApprovalDrawer"
        />
        <ApprovalBatchTable
          v-else
          v-model:selected-ids="selectedIds"
          :items="tasks"
          :selectable="canBatch"
          :expanded-task-id="expandedTaskId"
          :active-index="activeIndex"
          @toggle-details="toggleDetails"
          @update:active-index="setActiveIndex"
          @handle="openApprovalDrawer"
        />

        <ApprovalPagination
          :page="page"
          :total="total"
          :size="pageSize"
          :disabled="loading"
          @change="handlePageChange"
        />
      </template>
    </section>

    <SpringModal
      :open="batchModal.open"
      :title="batchModalTitle"
      :description="batchModalDescription"
      size="md"
      :close-on-overlay="!batchSubmitting"
      :close-on-esc="!batchSubmitting"
      :show-close="!batchSubmitting"
      @update:open="handleBatchOpenChange"
    >
      <div class="batch-modal">
        <div
          v-if="batchModal.action === 'reject'"
          class="batch-modal__notice batch-modal__notice--danger"
          role="alert"
        >
          <AlertTriangle :size="18" :stroke-width="1.9" aria-hidden="true" />
          <div>
            <strong>批量驳回将终止流程实例</strong>
            <p>
              所选 {{ selectedTasks.length }} 项待办将按“不指定回退节点”的驳回处理，对应流程实例会立即终止，且无法恢复。若需退回中间节点修改，请改用单条审批抽屉中的「退回节点」。
            </p>
          </div>
        </div>
        <div v-else class="batch-modal__notice" role="note">
          <Info :size="18" :stroke-width="1.9" aria-hidden="true" />
          <div>
            <strong>批量同意说明</strong>
            <p>
              系统将按选中顺序依次调用正式审批接口；每条请求独立幂等，若某项因并发或业务校验失败，会在结果中列出原因，不影响其它已成功项。
            </p>
          </div>
        </div>

        <ul class="batch-modal__list" aria-label="待批量处理任务">
          <li v-for="entry in selectedPreview" :key="entry.task.taskId">
            <span class="batch-modal__type">{{ entry.meta.shortLabel }}</span>
            <span class="batch-modal__task">
              <strong>{{ entry.task.taskName }}</strong>
              <span>{{ entry.meta.label }} · {{ entry.task.businessKey }}</span>
            </span>
            <span class="batch-modal__time">
              <Clock3 :size="12" :stroke-width="1.75" aria-hidden="true" />
              {{ formatDateTime(entry.task.createdAt) }}
            </span>
          </li>
          <li v-if="selectedTasks.length > selectedPreview.length" class="batch-modal__more">
            以及另外 {{ selectedTasks.length - selectedPreview.length }} 项待办
          </li>
        </ul>

        <label class="batch-modal__field" for="batch-comment">
          <span>审批意见（可选，写入每条审批记录）</span>
          <textarea
            id="batch-comment"
            v-model="batchModal.comment"
            rows="3"
            maxlength="1000"
            placeholder="例如：批量审批同意，资料齐全。"
            data-testid="batch-comment-input"
          ></textarea>
          <span class="batch-modal__count">{{ batchModal.comment.length }} / 1000</span>
        </label>
      </div>

      <template #footer>
        <div class="batch-modal__footer">
          <MagneticButton
            variant="secondary"
            size="md"
            :magnetic="false"
            :disabled="batchSubmitting"
            data-testid="batch-cancel"
            @click="closeBatchModal"
          >
            取消
          </MagneticButton>
          <MagneticButton
            :variant="batchModal.action === 'reject' ? 'danger' : 'primary'"
            size="md"
            :loading="batchSubmitting"
            data-testid="batch-confirm"
            @click="confirmBatch"
          >
            {{ batchConfirmLabel }}
          </MagneticButton>
        </div>
      </template>
    </SpringModal>

    <ApprovalDrawer
      :open="drawerOpen"
      :task="drawerTask"
      :can-approve="canApprove"
      :can-reject="canReject"
      :can-transfer="canTransfer"
      :can-add-sign="canAddSign"
      :can-view-flow="canViewFlow"
      :submitting="drawerSubmitting"
      :error="drawerError"
      :current-user-id="currentUserId"
      @update:open="handleDrawerOpenChange"
      @submit="submitApprovalAction"
      @clear-error="clearDrawerError"
    />
  </div>
</template>

<style scoped>
.approval-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.approval-hero {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
}

.approval-hero__copy {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  max-width: 760px;
}

.approval-hero__eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  align-self: flex-start;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--accent-blue-ink);
}

.approval-hero h2 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-hero p {
  margin: 0;
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
  color: var(--text-secondary);
}

.approval-hero__stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-3);
}

.hero-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  min-width: 0;
}

.hero-stat span {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.hero-stat strong {
  font-family: var(--font-mono);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-tight);
  letter-spacing: var(--letter-spacing-tighter);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.hero-stat strong.is-warning {
  color: var(--warning-ink);
}

.approval-filters {
  display: flex;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding: var(--space-4);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.approval-filter-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 190px;
}

.approval-filter-field--grow {
  flex: 1 1 240px;
}

.approval-filter-field label {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.approval-input-wrap {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  height: 40px;
  padding: 0 var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  border: 1px solid var(--border-default);
  color: var(--text-tertiary);
  transition: var(--transition-colors);
}

.approval-input-wrap:focus-within {
  border-color: var(--border-accent);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
  color: var(--text-primary);
}

.approval-input-wrap input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-primary);
  font-size: var(--font-size-base);
}

.approval-input-wrap input::placeholder {
  color: var(--text-quaternary);
}

.approval-input-wrap input::-webkit-search-cancel-button {
  cursor: pointer;
}

.approval-select {
  height: 40px;
  padding: 0 var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  border: 1px solid var(--border-default);
  color: var(--text-primary);
  font-size: var(--font-size-base);
  transition: var(--transition-colors);
}

.approval-select:focus-visible {
  border-color: var(--border-accent);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.approval-filter-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
  padding-bottom: 2px;
}

.approval-board {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.approval-viewbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.approval-tabs :deep(.fluid-tabs__panel) {
  display: none;
}

.approval-tabs {
  gap: 0;
}

.approval-viewbar__hint {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.approval-viewbar__hint kbd {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  padding: 0 5px;
  margin: 0 1px;
  border-radius: 6px;
  background: var(--bg-subtle);
  border: 1px solid var(--border-default);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  line-height: 1;
}

.approval-skeleton--cards {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
}

.skeleton-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  padding: var(--space-5);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
}

.skeleton-card__head {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}

.skeleton-card__lines {
  display: flex;
  flex-direction: column;
  gap: 6px;
  flex: 1;
}

.skeleton-card__foot {
  display: flex;
  justify-content: space-between;
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-subtle);
}

.skeleton-table {
  display: flex;
  flex-direction: column;
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  overflow: hidden;
}

.skeleton-row {
  display: flex;
  align-items: center;
  gap: var(--space-5);
  padding: var(--space-4);
  border-bottom: 1px solid var(--border-subtle);
}

.skeleton-row:last-child {
  border-bottom: 0;
}

.skeleton-block {
  display: block;
  height: 12px;
  border-radius: var(--radius-pill);
  background: linear-gradient(
    90deg,
    var(--bg-muted) 0%,
    var(--surface-hover) 50%,
    var(--bg-muted) 100%
  );
  background-size: 200% 100%;
  animation: skeleton-shimmer 1.5s var(--ease-standard) infinite;
}

.skeleton-block--avatar {
  width: 36px;
  height: 36px;
  border-radius: var(--radius-circle);
  flex: none;
}

.skeleton-block--checkbox {
  width: 16px;
  height: 16px;
  border-radius: 4px;
  flex: none;
}

.skeleton-block--lg {
  height: 18px;
}

.skeleton-block--w12 {
  width: 12%;
}

.skeleton-block--w20 {
  width: 20%;
}

.skeleton-block--w24 {
  width: 24%;
}

.skeleton-block--w30 {
  width: 30%;
}

.skeleton-block--w40 {
  width: 40%;
}

.skeleton-block--w50 {
  width: 50%;
}

.skeleton-block--w70 {
  width: 70%;
}

.skeleton-block--w90 {
  width: 90%;
}

@keyframes skeleton-shimmer {
  from {
    background-position: 200% 0;
  }

  to {
    background-position: -200% 0;
  }
}

.approval-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-3);
  min-height: 300px;
  padding: var(--space-8) var(--space-5);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  text-align: center;
}

.approval-state__icon {
  display: grid;
  place-items: center;
  width: 56px;
  height: 56px;
  border-radius: var(--radius-circle);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
}

.approval-state--error .approval-state__icon {
  background: var(--danger-soft);
  border-color: var(--border-default);
  color: var(--danger-ink);
}

.approval-state h3 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-state p {
  margin: 0;
  max-width: 520px;
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
  color: var(--text-secondary);
}

.approval-state__actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--space-2);
  margin-top: var(--space-2);
}

.batch-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.batch-toolbar__info {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-3);
  min-width: 0;
}

.batch-toolbar__selected {
  font-size: var(--font-size-base);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}

.batch-toolbar__selected strong {
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-size: var(--font-size-lg);
}

.batch-toolbar__note {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.batch-toolbar__actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.batch-report {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.batch-report--success {
  background: var(--success-soft);
  border-color: var(--border-default);
}

.batch-report--warning {
  background: var(--warning-soft);
  border-color: var(--border-default);
}

.batch-report--danger {
  background: var(--danger-soft);
  border-color: var(--border-default);
}

.batch-report__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.batch-report__copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.batch-report__copy strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.batch-report__copy p {
  margin: 0;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.batch-report__close {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  flex: none;
  border: 0;
  border-radius: var(--radius-circle);
  background: transparent;
  color: var(--text-secondary);
}

.batch-report__close:hover {
  background: var(--surface-hover);
  color: var(--text-primary);
}

.batch-report__failures {
  margin: 0;
  padding-left: 18px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: var(--font-size-sm);
  color: var(--text-secondary);
}

.batch-report__key {
  font-family: var(--font-mono);
  color: var(--text-primary);
}

.batch-modal {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.batch-modal__notice {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-md);
  background: var(--accent-blue-soft);
  border: 1px solid var(--border-subtle);
  color: var(--accent-blue-ink);
}

.batch-modal__notice--danger {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.batch-modal__notice div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.batch-modal__notice strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
}

.batch-modal__notice p {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  color: var(--text-secondary);
}

.batch-modal__list {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  overflow: hidden;
  max-height: 220px;
  overflow-y: auto;
}

.batch-modal__list li {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  background: var(--surface-card);
  border-bottom: 1px solid var(--border-subtle);
  min-width: 0;
}

.batch-modal__list li:last-child {
  border-bottom: 0;
}

.batch-modal__type {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  flex: none;
  border-radius: var(--radius-xs);
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.batch-modal__task {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  flex: 1;
}

.batch-modal__task strong {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.batch-modal__task span {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.batch-modal__time {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex: none;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.batch-modal__more {
  justify-content: center;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
  background: var(--bg-subtle) !important;
}

.batch-modal__field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  position: relative;
}

.batch-modal__field > span:first-child {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.batch-modal__field textarea {
  width: 100%;
  resize: vertical;
  min-height: 86px;
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  border: 1px solid var(--border-default);
  color: var(--text-primary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  transition: var(--transition-colors);
}

.batch-modal__field textarea:focus {
  outline: none;
  border-color: var(--border-accent);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.batch-modal__field textarea::placeholder {
  color: var(--text-quaternary);
}

.batch-modal__count {
  align-self: flex-end;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.batch-modal__footer {
  display: flex;
  justify-content: flex-end;
  gap: var(--space-2);
  width: 100%;
}

@media (max-width: 900px) {
  .approval-hero__stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .approval-skeleton--cards {
    grid-template-columns: 1fr;
  }

  .approval-filter-actions {
    width: 100%;
    justify-content: flex-end;
    margin-left: 0;
  }
}

@media (max-width: 560px) {
  .approval-page {
    gap: var(--space-4);
  }

  .approval-filter-field {
    flex: 1 1 100%;
    min-width: 0;
  }

  .batch-toolbar__actions {
    width: 100%;
  }

  .batch-modal__time {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .skeleton-block {
    animation: none;
  }
}
</style>