<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import {
  ChevronDown,
  ChevronUp,
  History,
  Info,
  RefreshCw,
  TriangleAlert,
  Waypoints,
  Workflow,
} from '@lucide/vue'
import { ApiError, getWorkflowDiagramApi, getWorkflowTransitionsApi } from '@/api'
import type { WorkflowDiagram, WorkflowTransitions } from '@/api/workflow'
import WorkflowNodeGraph from './WorkflowNodeGraph.vue'
import WorkflowTimeline from './WorkflowTimeline.vue'
import {
  WORKFLOW_DIAGRAM_PERMISSION,
  countReachedNodes,
  resolveFlowStatusMeta,
} from './approval-flow'

type FlowPanelTab = 'graph' | 'timeline'

const props = withDefaults(
  defineProps<{
    processInstanceId: string
    open: boolean
    canView?: boolean
  }>(),
  {
    canView: false,
  },
)

const tab = ref<FlowPanelTab>('graph')
const collapsed = ref(false)
const diagram = ref<WorkflowDiagram | null>(null)
const transitions = ref<WorkflowTransitions | null>(null)
const graphLoading = ref(false)
const timelineLoading = ref(false)
const graphError = ref('')
const timelineError = ref('')
const graphTabRef = ref<HTMLButtonElement | null>(null)
const timelineTabRef = ref<HTMLButtonElement | null>(null)

let graphController: AbortController | null = null
let timelineController: AbortController | null = null

const statusMeta = computed(() => {
  const status = diagram.value?.status ?? transitions.value?.status
  return status ? resolveFlowStatusMeta(status) : null
})
const reachedCount = computed(() => countReachedNodes(diagram.value))
const nodeCount = computed(() => diagram.value?.nodes.length ?? 0)
const timelineCount = computed(() => transitions.value?.records.length ?? 0)
const flowMetaText = computed(() => {
  const current = diagram.value
  if (!current) return ''
  const parts = [
    `${current.processDefinitionName || current.processDefinitionKey} · 已到达 ${reachedCount.value}/${nodeCount.value} 个节点`,
  ]
  if (current.processDefinitionVersion > 0) parts.push(`v${current.processDefinitionVersion}`)
  return parts.join(' · ')
})

function isAbortError(error: unknown): boolean {
  return (
    typeof error === 'object' &&
    error !== null &&
    'name' in error &&
    (error as { name?: string }).name === 'AbortError'
  )
}

function describeLoadError(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    if (error.status === 403) {
      return `缺少查看流程轨迹的权限（${WORKFLOW_DIAGRAM_PERMISSION}），请联系管理员授权。`
    }
    if (error.status === 404) {
      return error.message || '流程实例或流程定义模型不存在。'
    }
    return error.message || fallback
  }
  if (error instanceof Error && error.message) return error.message
  return fallback
}

function abortGraph(): void {
  graphController?.abort()
}

function abortTimeline(): void {
  timelineController?.abort()
}

async function loadDiagram(): Promise<void> {
  const instanceId = props.processInstanceId?.trim()
  if (!instanceId || !props.open || !props.canView) return
  abortGraph()
  const controller = new AbortController()
  graphController = controller
  graphLoading.value = true
  graphError.value = ''
  diagram.value = null
  try {
    const result = await getWorkflowDiagramApi(instanceId, controller.signal)
    if (graphController !== controller || controller.signal.aborted) return
    diagram.value = result ?? null
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error) || graphController !== controller) return
    graphError.value = describeLoadError(error, '流程节点加载失败，请稍后重试。')
  } finally {
    if (graphController === controller) {
      graphLoading.value = false
      graphController = null
    }
  }
}

async function loadTimeline(): Promise<void> {
  const instanceId = props.processInstanceId?.trim()
  if (!instanceId || !props.open || !props.canView) return
  abortTimeline()
  const controller = new AbortController()
  timelineController = controller
  timelineLoading.value = true
  timelineError.value = ''
  transitions.value = null
  try {
    const result = await getWorkflowTransitionsApi(instanceId, controller.signal)
    if (timelineController !== controller || controller.signal.aborted) return
    transitions.value = result ?? null
  } catch (error) {
    if (controller.signal.aborted || isAbortError(error) || timelineController !== controller) return
    timelineError.value = describeLoadError(error, '流转记录加载失败，请稍后重试。')
  } finally {
    if (timelineController === controller) {
      timelineLoading.value = false
      timelineController = null
    }
  }
}

function selectTab(next: FlowPanelTab): void {
  tab.value = next
}

async function handleTabKeydown(event: KeyboardEvent): Promise<void> {
  if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return
  event.preventDefault()
  const next: FlowPanelTab = tab.value === 'graph' ? 'timeline' : 'graph'
  tab.value = next
  await nextTick()
  if (next === 'graph') graphTabRef.value?.focus()
  else timelineTabRef.value?.focus()
}

watch(
  () => [props.open, props.processInstanceId, props.canView] as const,
  ([open, instanceId, canView]) => {
    abortGraph()
    abortTimeline()
    graphController = null
    timelineController = null
    graphLoading.value = false
    timelineLoading.value = false
    graphError.value = ''
    timelineError.value = ''
    diagram.value = null
    transitions.value = null
    if (!open || !canView || !instanceId?.trim()) return
    void loadDiagram()
    void loadTimeline()
  },
  { immediate: true },
)

watch(
  () => props.processInstanceId,
  () => {
    tab.value = 'graph'
    collapsed.value = false
  },
)

onBeforeUnmount(() => {
  abortGraph()
  abortTimeline()
})
</script>

<template>
  <section class="flow-panel" data-testid="flow-panel" aria-label="流程轨迹">
    <div class="flow-panel__header">
      <div class="flow-panel__title-wrap">
        <span class="flow-panel__icon" aria-hidden="true">
          <Workflow :size="16" :stroke-width="1.8" />
        </span>
        <div class="flow-panel__heading">
          <div class="flow-panel__title-row">
            <span class="flow-panel__title">流程轨迹</span>
            <span
              v-if="statusMeta"
              class="flow-panel__status"
              :class="`is-${statusMeta.tone}`"
              data-testid="flow-status"
            >
              {{ statusMeta.label }}
            </span>
          </div>
          <span v-if="diagram && canView" class="flow-panel__meta" data-testid="flow-meta">
            {{ flowMetaText }}
          </span>
          <span v-else class="flow-panel__meta">查看流程节点状态与审批流转时间线</span>
        </div>
      </div>
      <button
        type="button"
        class="flow-panel__toggle"
        :aria-expanded="!collapsed"
        :aria-label="collapsed ? '展开流程轨迹' : '收起流程轨迹'"
        data-testid="flow-panel-toggle"
        @click="collapsed = !collapsed"
      >
        <span>{{ collapsed ? '展开' : '收起' }}</span>
        <component
          :is="collapsed ? ChevronDown : ChevronUp"
          :size="15"
          :stroke-width="1.8"
          aria-hidden="true"
        />
      </button>
    </div>

    <div v-if="!collapsed" class="flow-panel__body">
      <div v-if="!canView" class="flow-panel__notice" data-testid="flow-no-permission">
        <Info :size="15" :stroke-width="1.8" aria-hidden="true" />
        <span>当前账号暂无流程轨迹查看权限（{{ WORKFLOW_DIAGRAM_PERMISSION }}），请联系管理员授权。</span>
      </div>

      <template v-else>
        <div class="flow-panel__tabs" role="tablist" aria-label="流程轨迹视图">
          <button
            ref="graphTabRef"
            type="button"
            role="tab"
            class="flow-panel__tab"
            :class="{ 'is-active': tab === 'graph' }"
            :aria-selected="tab === 'graph'"
            :tabindex="tab === 'graph' ? 0 : -1"
            data-testid="flow-tab-graph"
            @click="selectTab('graph')"
            @keydown="handleTabKeydown"
          >
            <Waypoints :size="14" :stroke-width="1.8" aria-hidden="true" />
            节点图
            <span v-if="diagram" class="flow-panel__count">{{ nodeCount }}</span>
          </button>
          <button
            ref="timelineTabRef"
            type="button"
            role="tab"
            class="flow-panel__tab"
            :class="{ 'is-active': tab === 'timeline' }"
            :aria-selected="tab === 'timeline'"
            :tabindex="tab === 'timeline' ? 0 : -1"
            data-testid="flow-tab-timeline"
            @click="selectTab('timeline')"
            @keydown="handleTabKeydown"
          >
            <History :size="14" :stroke-width="1.8" aria-hidden="true" />
            时间线
            <span v-if="transitions" class="flow-panel__count">{{ timelineCount }}</span>
          </button>
        </div>

        <div
          v-if="tab === 'graph'"
          class="flow-panel__pane"
          role="tabpanel"
          aria-label="节点图"
          data-testid="flow-graph-pane"
        >
          <div
            v-if="graphLoading"
            class="flow-panel__skeleton"
            data-testid="flow-graph-loading"
            aria-busy="true"
          >
            <div class="flow-panel__skeleton-row">
              <span class="flow-panel__skeleton-pill"></span>
              <span class="flow-panel__skeleton-pill flow-panel__skeleton-pill--sm"></span>
              <span class="flow-panel__skeleton-pill"></span>
            </div>
            <span class="flow-panel__skeleton-text">正在加载流程节点…</span>
          </div>

          <div
            v-else-if="graphError"
            class="flow-panel__state"
            role="alert"
            data-testid="flow-graph-error"
          >
            <TriangleAlert :size="15" :stroke-width="1.8" aria-hidden="true" />
            <span class="flow-panel__state-text">{{ graphError }}</span>
            <button
              type="button"
              class="flow-panel__retry"
              data-testid="flow-graph-retry"
              @click="loadDiagram"
            >
              <RefreshCw :size="12" :stroke-width="1.9" aria-hidden="true" />
              重试
            </button>
          </div>

          <WorkflowNodeGraph v-else-if="diagram" :diagram="diagram" />

          <div v-else class="flow-panel__notice" data-testid="flow-graph-empty">
            <Info :size="15" :stroke-width="1.8" aria-hidden="true" />
            <span>暂无可展示的流程节点。</span>
          </div>
        </div>

        <div
          v-else
          class="flow-panel__pane"
          role="tabpanel"
          aria-label="流转时间线"
          data-testid="flow-timeline-pane"
        >
          <div
            v-if="timelineLoading"
            class="flow-panel__skeleton"
            data-testid="flow-timeline-loading"
            aria-busy="true"
          >
            <div class="flow-panel__skeleton-row">
              <span class="flow-panel__skeleton-pill flow-panel__skeleton-pill--sm"></span>
              <span class="flow-panel__skeleton-line flow-panel__skeleton-line--lg"></span>
            </div>
            <span class="flow-panel__skeleton-line flow-panel__skeleton-line--md"></span>
            <span class="flow-panel__skeleton-line flow-panel__skeleton-line--lg"></span>
            <span class="flow-panel__skeleton-text">正在加载流转记录…</span>
          </div>

          <div
            v-else-if="timelineError"
            class="flow-panel__state"
            role="alert"
            data-testid="flow-timeline-error"
          >
            <TriangleAlert :size="15" :stroke-width="1.8" aria-hidden="true" />
            <span class="flow-panel__state-text">{{ timelineError }}</span>
            <button
              type="button"
              class="flow-panel__retry"
              data-testid="flow-timeline-retry"
              @click="loadTimeline"
            >
              <RefreshCw :size="12" :stroke-width="1.9" aria-hidden="true" />
              重试
            </button>
          </div>

          <WorkflowTimeline v-else-if="transitions" :records="transitions.records" />

          <div v-else class="flow-panel__notice" data-testid="flow-timeline-fallback">
            <History :size="15" :stroke-width="1.8" aria-hidden="true" />
            <span>暂无可展示的流转记录。</span>
          </div>
        </div>
      </template>
    </div>
  </section>
</template>

<style scoped>
.flow-panel {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
  padding: var(--space-3);
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
  color: var(--text-primary);
}

.flow-panel__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.flow-panel__title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.flow-panel__icon {
  width: 30px;
  height: 30px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-sm);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.flow-panel__heading {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.flow-panel__title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
  min-width: 0;
}

.flow-panel__title {
  color: var(--text-primary);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
}

.flow-panel__meta {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-snug);
  overflow-wrap: anywhere;
}

.flow-panel__status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-height: 20px;
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.flow-panel__status::before {
  content: '';
  width: 5px;
  height: 5px;
  flex: none;
  border-radius: var(--radius-circle);
  background: currentColor;
}

.flow-panel__status.is-blue {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.flow-panel__status.is-green {
  background: var(--success-soft);
  color: var(--success-ink);
}

.flow-panel__status.is-amber {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.flow-panel__status.is-red {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.flow-panel__toggle {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  min-height: 28px;
  padding: 0 8px;
  flex: none;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--surface-control);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  transition: var(--transition-colors);
}

.flow-panel__toggle:hover {
  color: var(--text-primary);
  border-color: var(--border-default);
  background: var(--surface-control-hover);
}

.flow-panel__body {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
}

.flow-panel__tabs {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 3px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.flow-panel__tab {
  flex: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  min-height: 30px;
  padding: 0 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
  transition: var(--transition-colors);
}

.flow-panel__tab:hover:not(.is-active) {
  color: var(--text-primary);
  background: var(--surface-hover);
}

.flow-panel__tab.is-active {
  border-color: var(--border-subtle);
  background: var(--surface-content);
  color: var(--text-primary);
  box-shadow: var(--shadow-xs);
}

.flow-panel__tab:focus-visible,
.flow-panel__toggle:focus-visible,
.flow-panel__retry:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 1px;
}

.flow-panel__count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

.flow-panel__tab.is-active .flow-panel__count {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.flow-panel__pane {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.flow-panel__notice {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
  overflow-wrap: anywhere;
}

.flow-panel__notice svg {
  flex: none;
  margin-top: 2px;
  color: var(--text-quaternary);
}

.flow-panel__state {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--danger) 28%, var(--border-subtle));
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
}

.flow-panel__state > svg {
  flex: none;
  margin-top: 2px;
}

.flow-panel__state-text {
  flex: 1;
  min-width: 0;
  overflow-wrap: anywhere;
}

.flow-panel__retry {
  flex: none;
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 26px;
  padding: 0 8px;
  border-radius: var(--radius-pill);
  border: 1px solid color-mix(in srgb, var(--danger) 35%, transparent);
  background: var(--surface-content);
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  transition: var(--transition-colors);
}

.flow-panel__retry:hover {
  border-color: var(--danger);
  background: var(--surface-control-hover);
}

.flow-panel__skeleton {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 12px;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--bg-inset);
}

.flow-panel__skeleton-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.flow-panel__skeleton-pill {
  width: 112px;
  height: 36px;
  flex: none;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
}

.flow-panel__skeleton-pill--sm {
  width: 88px;
}

.flow-panel__skeleton-line {
  height: 10px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
}

.flow-panel__skeleton-line--lg {
  width: 72%;
}

.flow-panel__skeleton-line--md {
  width: 48%;
}

.flow-panel__skeleton-pill,
.flow-panel__skeleton-line {
  animation: flow-skeleton-pulse var(--duration-slower) var(--ease-standard) infinite alternate;
}

.flow-panel__skeleton-text {
  color: var(--text-quaternary);
  font-size: var(--font-size-xs);
}

@keyframes flow-skeleton-pulse {
  from {
    opacity: 0.45;
  }
  to {
    opacity: 0.9;
  }
}

@media (max-width: 560px) {
  .flow-panel__header {
    gap: var(--space-2);
  }

  .flow-panel__toggle span {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .flow-panel__skeleton-pill,
  .flow-panel__skeleton-line {
    animation: none;
  }
}
</style>