<script setup lang="ts">
import type { Component } from 'vue'
import {
  ArrowRightLeft,
  BellRing,
  CheckCircle2,
  Circle,
  CornerDownRight,
  History,
  Play,
  Send,
  Undo2,
  UserCheck,
  UserPlus,
  XCircle,
} from '@lucide/vue'
import type { TransitionRecord } from '@/api/workflow'
import { formatDateTime } from './approval-presenter'
import {
  resolveActionMeta,
  resolveActorLabel,
  resolveResultStatusLabel,
  resolveTransitionSequence,
  resolveTransitionTargetLabel,
} from './approval-flow'

defineProps<{
  records: TransitionRecord[]
}>()

const actionIcons: Record<string, Component> = {
  START: Play,
  APPROVE: CheckCircle2,
  REJECT: XCircle,
  WITHDRAW: Undo2,
  TRANSFER: ArrowRightLeft,
  ADD_SIGN: UserPlus,
  DELEGATE: UserCheck,
  URGE: BellRing,
  CC: Send,
}

function iconFor(action: string): Component {
  return actionIcons[action] ?? Circle
}

function nodeLabel(record: TransitionRecord): string {
  return record.nodeName?.trim() || record.nodeId?.trim() || '流程节点'
}
</script>

<template>
  <div class="flow-timeline__wrap" data-testid="flow-timeline">
    <ol v-if="records.length > 0" class="flow-timeline">
      <li
        v-for="(record, index) in records"
        :key="`${record.recordId}-${record.sequence}-${index}`"
        class="flow-timeline__item"
        :class="`is-${resolveActionMeta(record.action).tone}`"
        :data-action="record.action"
        data-testid="flow-timeline-item"
      >
        <div class="flow-timeline__rail" aria-hidden="true">
          <span class="flow-timeline__dot">
            <component :is="iconFor(record.action)" :size="13" :stroke-width="1.9" />
          </span>
        </div>
        <div class="flow-timeline__content">
          <div class="flow-timeline__head">
            <span class="flow-timeline__action">{{ resolveActionMeta(record.action).label }}</span>
            <span class="flow-timeline__result">{{ resolveResultStatusLabel(record.resultStatus) }}</span>
            <time class="flow-timeline__time" :datetime="record.occurredAt">
              {{ formatDateTime(record.occurredAt, { seconds: true }) }}
            </time>
          </div>
          <div class="flow-timeline__node">
            <span class="flow-timeline__seq">#{{ resolveTransitionSequence(record, index) }}</span>
            <span class="flow-timeline__node-name">{{ nodeLabel(record) }}</span>
          </div>
          <div class="flow-timeline__meta">
            <span>{{ resolveActorLabel(record.operatorId) }}</span>
            <span v-if="resolveTransitionTargetLabel(record)" class="flow-timeline__target">
              <CornerDownRight :size="12" :stroke-width="1.8" aria-hidden="true" />
              {{ resolveTransitionTargetLabel(record) }}
            </span>
          </div>
          <p v-if="record.comment?.trim()" class="flow-timeline__comment">
            {{ record.comment.trim() }}
          </p>
        </div>
      </li>
    </ol>

    <div v-else class="flow-timeline__empty" data-testid="flow-timeline-empty">
      <span class="flow-timeline__empty-icon">
        <History :size="18" :stroke-width="1.7" aria-hidden="true" />
      </span>
      <strong>暂无流转记录</strong>
      <span>该流程暂无审批记录，历史流程可能未落库审批记录。</span>
    </div>
  </div>
</template>

<style scoped>
.flow-timeline__wrap {
  min-width: 0;
}

.flow-timeline {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
}

.flow-timeline__item {
  --timeline-color: var(--text-quaternary);
  --timeline-ink: var(--text-tertiary);
  --timeline-soft: var(--bg-muted);
  position: relative;
  display: grid;
  grid-template-columns: 26px minmax(0, 1fr);
  column-gap: var(--space-3);
  padding-bottom: var(--space-3);
}

.flow-timeline__item:last-child {
  padding-bottom: 0;
}

.flow-timeline__item:not(:last-child)::before {
  content: '';
  position: absolute;
  left: 12.5px;
  top: 27px;
  bottom: -3px;
  width: 1px;
  background: var(--border-subtle);
}

.flow-timeline__item.is-blue {
  --timeline-color: var(--accent-blue);
  --timeline-ink: var(--accent-blue-ink);
  --timeline-soft: var(--accent-blue-soft);
}

.flow-timeline__item.is-green {
  --timeline-color: var(--success);
  --timeline-ink: var(--success-ink);
  --timeline-soft: var(--success-soft);
}

.flow-timeline__item.is-amber {
  --timeline-color: var(--warning);
  --timeline-ink: var(--warning-ink);
  --timeline-soft: var(--warning-soft);
}

.flow-timeline__item.is-red {
  --timeline-color: var(--danger);
  --timeline-ink: var(--danger-ink);
  --timeline-soft: var(--danger-soft);
}

.flow-timeline__rail {
  position: relative;
  z-index: 1;
  display: flex;
  justify-content: center;
}

.flow-timeline__dot {
  width: 26px;
  height: 26px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  border: 1px solid color-mix(in srgb, var(--timeline-color) 30%, transparent);
  background: var(--timeline-soft);
  color: var(--timeline-ink);
}

.flow-timeline__content {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.flow-timeline__head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 8px;
}

.flow-timeline__action {
  color: var(--text-primary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}

.flow-timeline__result {
  display: inline-flex;
  align-items: center;
  min-height: 20px;
  padding: 1px 7px;
  border-radius: var(--radius-pill);
  background: var(--timeline-soft);
  color: var(--timeline-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
}

.flow-timeline__time {
  margin-left: auto;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.flow-timeline__node {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.flow-timeline__seq {
  flex: none;
  display: inline-flex;
  align-items: center;
  min-height: 18px;
  padding: 0 5px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
  color: var(--text-quaternary);
  font-family: var(--font-mono);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

.flow-timeline__node-name {
  font-weight: var(--font-weight-medium);
  overflow-wrap: anywhere;
}

.flow-timeline__meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px 10px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.flow-timeline__target {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--timeline-ink);
  font-weight: var(--font-weight-medium);
}

.flow-timeline__comment {
  margin: 3px 0 0;
  padding: 7px 9px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.flow-timeline__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: var(--space-6) var(--space-4);
  border-radius: var(--radius-md);
  border: 1px dashed var(--border-default);
  background: var(--bg-inset);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-snug);
  text-align: center;
}

.flow-timeline__empty-icon {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  margin-bottom: 2px;
  border-radius: var(--radius-circle);
  background: var(--bg-muted);
  color: var(--text-quaternary);
}

.flow-timeline__empty strong {
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}
</style>