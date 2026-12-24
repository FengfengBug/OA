<script setup lang="ts">
import { computed, nextTick, onMounted, ref, useId, watch } from 'vue'
import { ArrowRightLeft } from '@lucide/vue'
import type { DiagramEdge, WorkflowDiagram } from '@/api/workflow'
import { formatDateTime } from './approval-presenter'
import {
  FLOW_GRAPH_METRICS,
  NODE_STATUS_LABELS,
  countReachedNodes,
  describeDiagramNode,
  formatFlowDuration,
  layoutWorkflowGraph,
  resolveActiveNodes,
  resolveNodeDisplayName,
  resolveNodeGlyph,
  resolveNodeSubtitle,
  truncateFlowLabel,
} from './approval-flow'

const props = defineProps<{
  diagram: WorkflowDiagram
}>()

const uid = useId()
const scrollerRef = ref<HTMLElement | null>(null)
const sheenId = `flow-graph-sheen-${uid}`
const rimId = `flow-graph-rim-${uid}`
const takenMarkerId = `flow-graph-arrow-taken-${uid}`
const mutedMarkerId = `flow-graph-arrow-muted-${uid}`

const { nodeWidth, nodeHeight } = FLOW_GRAPH_METRICS

const layout = computed(() => layoutWorkflowGraph(props.diagram))
const activeNodes = computed(() => resolveActiveNodes(props.diagram))
const reachedCount = computed(() => countReachedNodes(props.diagram))

/**
 * 横向滚动视口较窄时，优先把当前活动节点滚入可视区域，避免审批人打开抽屉后
 * 只看到已完成节点、找不到当前办理节点；已完整可见时不主动移动视口。
 */
function revealActiveNode(): void {
  const scroller = scrollerRef.value
  if (!scroller || scroller.scrollWidth <= scroller.clientWidth + 1) return
  const active = layout.value.nodes.find((item) => item.node.status === 'ACTIVE')
  if (!active) return
  const left = active.x
  const right = active.x + nodeWidth
  const viewLeft = scroller.scrollLeft
  const viewRight = viewLeft + scroller.clientWidth
  const margin = 12
  if (left >= viewLeft + margin && right <= viewRight - margin) return
  const maxScroll = Math.max(0, scroller.scrollWidth - scroller.clientWidth)
  const centered = left + nodeWidth / 2 - scroller.clientWidth / 2
  scroller.scrollLeft = Math.max(0, Math.min(maxScroll, centered))
}

onMounted(() => {
  void nextTick(revealActiveNode)
})

watch(
  () => props.diagram,
  () => {
    void nextTick(revealActiveNode)
  },
)

const legendItems = [
  { status: 'COMPLETED', label: NODE_STATUS_LABELS.COMPLETED },
  { status: 'ACTIVE', label: NODE_STATUS_LABELS.ACTIVE },
  { status: 'NOT_STARTED', label: NODE_STATUS_LABELS.NOT_STARTED },
  { status: 'TERMINATED', label: NODE_STATUS_LABELS.TERMINATED },
]

function shortNodeName(name: string): string {
  return truncateFlowLabel(name, 8)
}

function statusClass(status: string): string {
  return `is-${status.toLowerCase().replace(/_/g, '-')}`
}

function nodeAriaLabel(node: Parameters<typeof describeDiagramNode>[0]): string {
  return describeDiagramNode(node).replace(/\n/g, '，')
}

function edgeAriaLabel(edge: DiagramEdge): string {
  const parts: string[] = [
    edge.name?.trim() || `${edge.sourceRef} 到 ${edge.targetRef}`,
    edge.status === 'TAKEN'
      ? `已流转${edge.traversedCount > 1 ? ` ${edge.traversedCount} 次` : ''}`
      : '未流转',
  ]
  const condition = edge.conditionExpression?.trim()
  if (condition) parts.push(`条件 ${condition}`)
  if (edge.defaultFlow) parts.push('默认分支')
  if (edge.lastTraversedAt) {
    parts.push(`最近流转 ${formatDateTime(edge.lastTraversedAt, { seconds: true })}`)
  }
  return parts.join('，')
}

function edgeLabelWidth(label: string): number {
  let width = 0
  for (const char of label) {
    width += /[\u2E80-\uFFFF]/.test(char) ? 9.5 : 5.8
  }
  return Math.max(34, Math.min(132, Math.round(width + 14)))
}
</script>

<template>
  <div class="flow-graph" data-testid="flow-graph">
    <div v-if="layout.nodes.length === 0" class="flow-graph__empty" data-testid="flow-graph-empty">
      流程定义暂无可展示的节点
    </div>

    <template v-else>
      <div class="flow-graph__viewport">
        <div
          ref="scrollerRef"
          class="flow-graph__scroller"
          data-lenis-prevent
          tabindex="0"
          role="region"
          aria-label="流程节点图，可左右滚动查看完整流程"
        >
          <svg
            class="flow-graph__svg"
            :width="layout.width"
            :height="layout.height"
            :viewBox="`0 0 ${layout.width} ${layout.height}`"
            role="group"
            aria-label="流程节点图"
          >
            <defs>
              <linearGradient :id="sheenId" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0" class="flow-graph__sheen-top" />
                <stop offset="0.55" class="flow-graph__sheen-mid" />
                <stop offset="1" class="flow-graph__sheen-bottom" />
              </linearGradient>
              <linearGradient :id="rimId" x1="0" y1="0" x2="1" y2="1">
                <stop offset="0" class="flow-graph__rim-strong" />
                <stop offset="0.45" class="flow-graph__rim-mid" />
                <stop offset="1" class="flow-graph__rim-soft" />
              </linearGradient>
              <marker
                :id="takenMarkerId"
                viewBox="0 0 7 7"
                markerWidth="7"
                markerHeight="7"
                refX="6.2"
                refY="3.5"
                orient="auto"
              >
                <path d="M 0 0.6 L 6.4 3.5 L 0 6.4 Z" class="flow-graph__marker-taken" />
              </marker>
              <marker
                :id="mutedMarkerId"
                viewBox="0 0 7 7"
                markerWidth="7"
                markerHeight="7"
                refX="6.2"
                refY="3.5"
                orient="auto"
              >
                <path d="M 0 0.6 L 6.4 3.5 L 0 6.4 Z" class="flow-graph__marker-muted" />
              </marker>
            </defs>

            <g class="flow-graph__edges" aria-hidden="false">
              <g
                v-for="item in layout.edges"
                :key="item.edge.edgeId"
                class="flow-edge"
                :class="item.edge.status === 'TAKEN' ? 'is-taken' : 'is-not-taken'"
                :data-edge-id="item.edge.edgeId"
                :data-status="item.edge.status"
                data-testid="flow-edge"
                :aria-label="edgeAriaLabel(item.edge)"
              >
                <title>{{ edgeAriaLabel(item.edge) }}</title>
                <path
                  class="flow-edge__path"
                  :d="item.path"
                  :marker-end="`url(#${item.edge.status === 'TAKEN' ? takenMarkerId : mutedMarkerId})`"
                />
                <g
                  v-if="item.label"
                  class="flow-edge__label"
                  :transform="`translate(${item.labelX} ${item.labelY})`"
                >
                  <rect
                    :x="-edgeLabelWidth(item.label) / 2"
                    y="-9"
                    :width="edgeLabelWidth(item.label)"
                    height="18"
                    rx="9"
                    class="flow-edge__label-bg"
                  />
                  <text text-anchor="middle" y="3" class="flow-edge__label-text">
                    {{ item.label }}
                  </text>
                </g>
              </g>
            </g>

            <g class="flow-graph__nodes">
              <g
                v-for="item in layout.nodes"
                :key="item.node.nodeId"
                class="flow-node"
                :class="[statusClass(item.node.status), { 'is-revisited': item.node.visitCount > 1 }]"
                :transform="`translate(${item.x} ${item.y})`"
                :data-node-id="item.node.nodeId"
                :data-status="item.node.status"
                data-testid="flow-node"
                role="img"
                :aria-label="nodeAriaLabel(item.node)"
              >
                <title>{{ describeDiagramNode(item.node) }}</title>
                <rect
                  class="flow-node__capsule"
                  x="0"
                  y="0"
                  :width="nodeWidth"
                  :height="nodeHeight"
                  :rx="nodeHeight / 2"
                />
                <rect
                  class="flow-node__sheen"
                  x="0"
                  y="0"
                  :width="nodeWidth"
                  :height="nodeHeight"
                  :rx="nodeHeight / 2"
                  :fill="`url(#${sheenId})`"
                />
                <rect
                  class="flow-node__rim"
                  x="1"
                  y="1"
                  :width="nodeWidth - 2"
                  :height="nodeHeight - 2"
                  :rx="(nodeHeight - 2) / 2"
                  fill="none"
                  :stroke="`url(#${rimId})`"
                />

                <g class="flow-node__icon" :transform="`translate(25 ${nodeHeight / 2})`">
                  <circle class="flow-node__icon-bg" cx="0" cy="0" r="13" />
                  <template v-if="resolveNodeGlyph(item.node) === 'start'">
                    <path d="M -2.5 -4 L 5 0 L -2.5 4 Z" class="flow-node__glyph flow-node__glyph--fill" />
                  </template>
                  <template v-else-if="resolveNodeGlyph(item.node) === 'end'">
                    <rect x="-3.8" y="-3.8" width="7.6" height="7.6" rx="1.6" class="flow-node__glyph flow-node__glyph--fill" />
                  </template>
                  <template v-else-if="resolveNodeGlyph(item.node) === 'gateway'">
                    <path d="M 0 -5 L 5 0 L 0 5 L -5 0 Z" class="flow-node__glyph" />
                    <circle cx="0" cy="0" r="1.2" class="flow-node__glyph flow-node__glyph--fill" />
                  </template>
                  <template v-else-if="resolveNodeGlyph(item.node) === 'person'">
                    <circle cx="0" cy="-2.4" r="2.2" class="flow-node__glyph" />
                    <path d="M -4.4 4.4 C -4.4 0.8, 4.4 0.8, 4.4 4.4" class="flow-node__glyph" />
                  </template>
                  <template v-else-if="resolveNodeGlyph(item.node) === 'event'">
                    <circle cx="0" cy="0" r="4.4" class="flow-node__glyph" />
                  </template>
                  <template v-else-if="resolveNodeGlyph(item.node) === 'task'">
                    <rect x="-4.4" y="-4.4" width="8.8" height="8.8" rx="2" class="flow-node__glyph" />
                    <path d="M -2 0 L -0.5 1.6 L 2.4 -1.6" class="flow-node__glyph" />
                  </template>
                  <template v-else>
                    <circle cx="-2.8" cy="0" r="1.1" class="flow-node__glyph flow-node__glyph--fill" />
                    <circle cx="0" cy="0" r="1.1" class="flow-node__glyph flow-node__glyph--fill" />
                    <circle cx="2.8" cy="0" r="1.1" class="flow-node__glyph flow-node__glyph--fill" />
                  </template>
                </g>

                <text x="45" y="25" class="flow-node__name">
                  {{ shortNodeName(resolveNodeDisplayName(item.node)) }}
                </text>
                <text x="45" y="42" class="flow-node__status">
                  {{ resolveNodeSubtitle(item.node) }}
                </text>

                <template v-if="item.node.status === 'ACTIVE'">
                  <circle
                    class="flow-node__pulse-ring"
                    :cx="nodeWidth - 14"
                    cy="14"
                    r="5.5"
                    aria-hidden="true"
                  />
                  <circle
                    class="flow-node__pulse-core"
                    :cx="nodeWidth - 14"
                    cy="14"
                    r="3"
                    aria-hidden="true"
                  />
                </template>
                <circle
                  v-else
                  class="flow-node__status-dot"
                  :cx="nodeWidth - 14"
                  cy="14"
                  r="3"
                  aria-hidden="true"
                />
              </g>
            </g>
          </svg>
        </div>
      </div>

      <div class="flow-graph__footer">
        <div class="flow-graph__legend" aria-label="节点状态图例">
          <span v-for="item in legendItems" :key="item.status" class="flow-graph__legend-item">
            <span
              class="flow-graph__legend-dot"
              :class="statusClass(item.status)"
              aria-hidden="true"
            ></span>
            {{ item.label }}
          </span>
        </div>
        <span class="flow-graph__hint">
          <ArrowRightLeft :size="12" :stroke-width="1.75" aria-hidden="true" />
          左右滑动查看完整流程
        </span>
      </div>

      <div class="flow-graph__summary" data-testid="flow-graph-summary">
        <span class="flow-graph__summary-label">进度</span>
        <span class="flow-graph__summary-main">
          <template v-if="activeNodes.length > 0">
            <span class="flow-graph__summary-muted">当前节点</span>
            <span
              v-for="node in activeNodes"
              :key="node.nodeId"
              class="flow-graph__active-chip"
              data-testid="flow-active-node"
            >
              <span class="flow-graph__active-dot" aria-hidden="true"></span>
              {{ resolveNodeDisplayName(node) }}
              <template v-if="node.assigneeId?.trim()"> · 办理人 {{ node.assigneeId }}</template>
            </span>
          </template>
          <template v-else-if="diagram.finished">
            <span>流程已结束</span>
            <span class="flow-graph__summary-muted">
              · 总耗时 {{ formatFlowDuration(diagram.durationInMillis) }}
            </span>
          </template>
          <span v-else class="flow-graph__summary-muted">暂无活动节点</span>
        </span>
        <span class="flow-graph__summary-muted flow-graph__summary-progress">
          已到达 {{ reachedCount }}/{{ layout.nodes.length }} 个节点
        </span>
      </div>
    </template>
  </div>
</template>

<style scoped>
.flow-graph {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
}

.flow-graph__empty {
  padding: var(--space-6) var(--space-4);
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-default);
  background: var(--bg-inset);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

.flow-graph__viewport {
  position: relative;
  overflow: hidden;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-subtle);
  background: var(--bg-inset);
}

.flow-graph__scroller {
  overflow-x: auto;
  overflow-y: hidden;
  overscroll-behavior: contain;
  scrollbar-width: thin;
  scrollbar-color: var(--border-default) transparent;
  background-image: radial-gradient(
    circle,
    color-mix(in srgb, var(--text-primary) 9%, transparent) 1px,
    transparent 1.4px
  );
  background-size: 18px 18px;
}

.flow-graph__scroller:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: -2px;
}

.flow-graph__scroller::-webkit-scrollbar {
  height: 8px;
}

.flow-graph__scroller::-webkit-scrollbar-thumb {
  border-radius: var(--radius-pill);
  background: var(--border-default);
}

.flow-graph__scroller::-webkit-scrollbar-track {
  background: transparent;
}

.flow-graph__svg {
  display: block;
  max-width: none;
  font-family: var(--font-sans);
  overflow: visible;
}

.flow-graph__sheen-top {
  stop-color: var(--text-on-accent);
  stop-opacity: 0.22;
}

.flow-graph__sheen-mid {
  stop-color: var(--text-on-accent);
  stop-opacity: 0.04;
}

.flow-graph__sheen-bottom {
  stop-color: var(--text-on-accent);
  stop-opacity: 0;
}

.flow-graph__rim-strong {
  stop-color: var(--text-on-accent);
  stop-opacity: 0.5;
}

.flow-graph__rim-mid {
  stop-color: var(--text-on-accent);
  stop-opacity: 0.08;
}

.flow-graph__rim-soft {
  stop-color: var(--text-on-accent);
  stop-opacity: 0.2;
}

.flow-graph__marker-taken {
  fill: var(--accent-blue);
}

.flow-graph__marker-muted {
  fill: var(--border-strong);
}

.flow-edge__path {
  fill: none;
  stroke-width: 1.75;
  stroke-linecap: round;
}

.flow-edge.is-taken .flow-edge__path {
  stroke: var(--accent-blue);
}

.flow-edge.is-not-taken .flow-edge__path {
  stroke: var(--border-strong);
  stroke-dasharray: 4 5;
  opacity: 0.85;
}

.flow-edge__label-bg {
  fill: var(--surface-content);
  stroke: var(--border-subtle);
  stroke-width: 1;
}

.flow-edge.is-taken .flow-edge__label-bg {
  stroke: color-mix(in srgb, var(--accent-blue) 36%, var(--border-subtle));
}

.flow-edge__label-text {
  fill: var(--text-tertiary);
  font-family: var(--font-sans);
  font-size: 9px;
  font-weight: 500;
  letter-spacing: var(--letter-spacing-normal);
}

.flow-edge.is-taken .flow-edge__label-text {
  fill: var(--accent-blue-ink);
}

.flow-node {
  --flow-color: var(--text-quaternary);
  --flow-ink: var(--text-tertiary);
}

.flow-node.is-active {
  --flow-color: var(--accent-blue);
  --flow-ink: var(--accent-blue-ink);
}

.flow-node.is-completed {
  --flow-color: var(--success);
  --flow-ink: var(--success-ink);
}

.flow-node.is-terminated {
  --flow-color: var(--danger);
  --flow-ink: var(--danger-ink);
}

.flow-node__capsule {
  fill: color-mix(in srgb, var(--surface-control) 88%, var(--flow-color) 12%);
  stroke: color-mix(in srgb, var(--flow-color) 36%, var(--border-default));
  stroke-width: 1.25;
}

.flow-node.is-not-started .flow-node__capsule {
  fill: color-mix(in srgb, var(--surface-control) 94%, var(--bg-muted) 6%);
  stroke: var(--border-default);
}

.flow-node.is-active .flow-node__capsule {
  fill: color-mix(in srgb, var(--surface-control) 78%, var(--accent-blue) 22%);
  stroke: var(--accent-blue);
  filter: drop-shadow(0 4px 12px color-mix(in srgb, var(--accent-blue) 34%, transparent));
}

.flow-node.is-completed .flow-node__capsule {
  filter: drop-shadow(0 4px 10px color-mix(in srgb, var(--success) 18%, transparent));
}

.flow-node.is-terminated .flow-node__capsule {
  fill: color-mix(in srgb, var(--surface-control) 82%, var(--danger) 18%);
  stroke: color-mix(in srgb, var(--danger) 62%, var(--border-default));
  filter: drop-shadow(0 4px 10px color-mix(in srgb, var(--danger) 18%, transparent));
}

.flow-node__sheen,
.flow-node__rim {
  pointer-events: none;
}

.flow-node__rim {
  stroke-width: 1;
}

.flow-node__icon-bg {
  fill: color-mix(in srgb, var(--flow-color) 16%, var(--surface-control));
  stroke: color-mix(in srgb, var(--flow-color) 30%, transparent);
  stroke-width: 1;
}

.flow-node.is-not-started .flow-node__icon-bg {
  fill: var(--bg-muted);
  stroke: var(--border-subtle);
}

.flow-node__glyph {
  fill: none;
  stroke: var(--flow-ink);
  stroke-width: 1.6;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.flow-node__glyph--fill {
  fill: var(--flow-ink);
  stroke: none;
}

.flow-node__name {
  fill: var(--text-primary);
  font-family: var(--font-sans);
  font-size: 12px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
}

.flow-node.is-not-started .flow-node__name {
  fill: var(--text-secondary);
}

.flow-node__status {
  fill: var(--flow-ink);
  font-family: var(--font-sans);
  font-size: 10px;
  font-weight: var(--font-weight-medium);
  font-variant-numeric: tabular-nums;
}

.flow-node__pulse-core {
  fill: var(--accent-blue);
}

.flow-node__pulse-ring {
  fill: none;
  stroke: var(--accent-blue);
  stroke-width: 1.2;
  transform-box: fill-box;
  transform-origin: center;
  animation: flow-node-pulse 2.4s var(--ease-standard) infinite;
}

.flow-node__status-dot {
  fill: var(--flow-color);
  opacity: 0.85;
}

.flow-node.is-not-started .flow-node__status-dot {
  fill: transparent;
  stroke: var(--text-quaternary);
  stroke-width: 1.2;
}

@keyframes flow-node-pulse {
  0% {
    transform: scale(0.7);
    opacity: 0.7;
  }
  70% {
    transform: scale(1.9);
    opacity: 0;
  }
  100% {
    transform: scale(1.9);
    opacity: 0;
  }
}

.flow-graph__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.flow-graph__legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 12px;
}

.flow-graph__legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.flow-graph__legend-dot {
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: var(--radius-circle);
  background: var(--text-quaternary);
}

.flow-graph__legend-dot.is-active {
  background: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.flow-graph__legend-dot.is-completed {
  background: var(--success);
}

.flow-graph__legend-dot.is-terminated {
  background: var(--danger);
}

.flow-graph__legend-dot.is-not-started {
  background: transparent;
  border: 1.5px solid var(--text-quaternary);
}

.flow-graph__hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--text-quaternary);
  font-size: var(--font-size-xs);
  white-space: nowrap;
}

.flow-graph__summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px 8px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
}

.flow-graph__summary-label {
  color: var(--text-quaternary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.flow-graph__summary-main {
  display: inline-flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
}

.flow-graph__summary-muted {
  color: var(--text-tertiary);
}

.flow-graph__summary-progress {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.flow-graph__active-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-weight: var(--font-weight-medium);
}

.flow-graph__active-dot {
  width: 6px;
  height: 6px;
  flex: none;
  border-radius: var(--radius-circle);
  background: var(--accent-blue);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--accent-blue) 18%, transparent);
}

@media (max-width: 560px) {
  .flow-graph__summary-progress {
    margin-left: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .flow-node__pulse-ring {
    animation: none;
    opacity: 0.45;
  }
}
</style>