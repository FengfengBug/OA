<script setup lang="ts">
import { computed, useSlots } from 'vue'
import type { Component } from 'vue'
import {
  CheckCircle,
  CircleDashed,
  Clock3,
  RotateCcw,
  Undo2,
  XCircle,
} from '@lucide/vue'
import GlassSurface from './GlassSurface.vue'
import MagneticButton from './MagneticButton.vue'
import type { ApprovalCardProps, ApprovalStatus } from './approval'

const props = withDefaults(defineProps<ApprovalCardProps>(), {
  showActions: true,
  blur: true,
})
const slots = useSlots()

const emit = defineEmits<{
  action: [action: 'approve' | 'reject' | 'withdraw', card: ApprovalCardProps]
  'update:status': [status: ApprovalStatus]
  select: [card: ApprovalCardProps]
}>()

const statusMeta: Record<
  ApprovalStatus,
  { label: string; icon: Component }
> = {
  pending: { label: '待审批', icon: Clock3 },
  approved: { label: '已通过', icon: CheckCircle },
  rejected: { label: '已驳回', icon: XCircle },
  withdrawn: { label: '已撤回', icon: Undo2 },
}

const status = computed<ApprovalStatus>(() => props.status ?? 'pending')
const priority = computed(() => props.priority ?? 'normal')
const meta = computed(() => statusMeta[status.value])
const showActions = computed(() => props.showActions !== false)
const clickable = computed(() => props.clickable === true)
const avatar = computed(() => {
  if (props.avatarText) return props.avatarText.slice(0, 2)
  const name = props.applicant.trim()
  return name ? name.slice(0, 1) : '?'
})
const formattedAmount = computed(() => {
  const { amount } = props
  if (typeof amount === 'number') {
    return `¥ ${new Intl.NumberFormat('zh-CN', { maximumFractionDigits: 2 }).format(amount)}`
  }
  return amount ?? ''
})
const hasCustomActions = computed(() => Boolean(slots.actions))
const showQuickSelect = computed(() => clickable.value && !hasCustomActions.value)
const showFooter = computed(
  () =>
    Boolean(props.id !== undefined && props.id !== '') ||
    (status.value === 'pending' && showActions.value) ||
    clickable.value,
)

function emitAction(action: 'approve' | 'reject') {
  const next: ApprovalStatus = action === 'approve' ? 'approved' : 'rejected'
  emit('update:status', next)
  emit('action', action, props)
}

function handleWithdraw() {
  emit('update:status', 'withdrawn')
  emit('action', 'withdraw', props)
}

function handleSelect() {
  if (clickable.value) emit('select', props)
}

function handleCardClick(event: MouseEvent) {
  if (!clickable.value) return
  const target = event.target as HTMLElement | null
  if (target?.closest('button, a, input, select, textarea, [role="button"]')) return
  emit('select', props)
}
</script>

<template>
  <GlassSurface
    class="approval-card"
    :class="{ 'is-clickable': clickable }"
    :variant="priority === 'urgent' ? 'strong' : 'regular'"
    radius="card"
    padding="md"
    :blur="blur"
    :interactive="clickable"
    :glow="clickable"
    @click="handleCardClick"
  >
    <div class="approval-card__inner">
      <header class="approval-card__header">
        <div class="approval-card__identity">
          <span class="approval-card__avatar" aria-hidden="true">{{ avatar }}</span>
          <div class="approval-card__identity-text">
            <div class="approval-card__applicant-row">
              <span class="approval-card__applicant">{{ applicant }}</span>
              <span v-if="department" class="approval-card__department">
                {{ department }}
              </span>
            </div>
            <span v-if="submittedAt" class="approval-card__time">
              <Clock3 :size="12" :stroke-width="1.75" aria-hidden="true" />
              {{ submittedAt }}
            </span>
          </div>
        </div>

        <div class="approval-card__badges">
          <span v-if="priority === 'urgent'" class="approval-card__urgent">
            <CircleDashed :size="12" :stroke-width="2" aria-hidden="true" />
            加急
          </span>
          <span
            class="approval-card__status"
            :class="`approval-card__status--${status}`"
          >
            <component
              :is="meta.icon"
              :size="12"
              :stroke-width="1.9"
              aria-hidden="true"
            />
            {{ meta.label }}
          </span>
        </div>
      </header>

      <div class="approval-card__main">
        <div class="approval-card__title-row">
          <h3 class="approval-card__title">{{ title }}</h3>
          <span v-if="type" class="approval-card__type">{{ type }}</span>
        </div>
        <p v-if="summary" class="approval-card__summary">{{ summary }}</p>
        <div
          v-if="formattedAmount"
          class="approval-card__amount-row"
        >
          <span class="approval-card__amount-label">涉及金额</span>
          <span class="approval-card__amount">{{ formattedAmount }}</span>
        </div>
        <div v-if="tags?.length" class="approval-card__tags">
          <span v-for="tag in tags" :key="tag" class="approval-card__tag">
            {{ tag }}
          </span>
        </div>
      </div>

      <footer v-if="showFooter" class="approval-card__footer">
        <span v-if="id !== undefined && id !== ''" class="approval-card__id">
          编号 {{ id }}
        </span>
        <div
          v-if="showActions || clickable"
          class="approval-card__actions"
        >
          <template v-if="hasCustomActions && showActions">
            <slot name="actions" :card="props" :withdraw="handleWithdraw" />
          </template>
          <template v-else>
            <MagneticButton
              v-if="showQuickSelect"
              variant="ghost"
              size="sm"
              :magnetic="false"
              :aria-label="`选择 ${title}`"
              @click.stop="handleSelect"
            >
              选择
            </MagneticButton>
            <template v-if="status === 'pending' && showActions">
              <MagneticButton
                variant="danger-ghost"
                size="sm"
                :magnetic="false"
                @click.stop="emitAction('reject')"
              >
                <XCircle :size="14" :stroke-width="1.75" aria-hidden="true" />
                驳回
              </MagneticButton>
              <MagneticButton
                variant="primary"
                size="sm"
                :magnetic="false"
                @click.stop="emitAction('approve')"
              >
                <CheckCircle :size="14" :stroke-width="1.75" aria-hidden="true" />
                批准
              </MagneticButton>
            </template>
            <MagneticButton
              v-else-if="status === 'approved' && showActions"
              variant="ghost"
              size="sm"
              :magnetic="false"
              @click.stop="handleWithdraw"
            >
              <RotateCcw :size="14" :stroke-width="1.75" aria-hidden="true" />
              撤回
            </MagneticButton>
          </template>
        </div>
      </footer>
    </div>
  </GlassSurface>
</template>

<style scoped>
.approval-card {
  display: block;
  width: 100%;
  min-width: 0;
}

.approval-card.is-clickable:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.approval-card__inner {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.approval-card__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
}

.approval-card__identity {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 0;
}

.approval-card__avatar {
  width: 36px;
  height: 36px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: linear-gradient(135deg, var(--accent-blue-deep), var(--accent-teal));
  border: 1px solid var(--glass-border);
  box-shadow: var(--glass-inner-highlight);
  color: var(--text-on-accent);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-normal);
}

.approval-card__identity-text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.approval-card__applicant-row {
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
  gap: var(--space-2);
  min-width: 0;
}

.approval-card__applicant {
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-card__department {
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.approval-card__time {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.approval-card__badges {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 6px;
  flex: none;
}

.approval-card__status,
.approval-card__urgent {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 9px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  line-height: 1;
  white-space: nowrap;
}

.approval-card__status--pending {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.approval-card__status--approved {
  background: var(--success-soft);
  color: var(--success-ink);
}

.approval-card__status--rejected {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.approval-card__status--withdrawn {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.approval-card__urgent {
  background: var(--danger-soft);
  color: var(--danger-ink);
  border: 1px solid color-mix(in srgb, var(--danger) 28%, transparent);
}

.approval-card__main {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  min-width: 0;
}

.approval-card__title-row {
  display: flex;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.approval-card__title {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-snug);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-card__type {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  flex: none;
  border-radius: var(--radius-xs);
  background: var(--bg-muted);
  border: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  letter-spacing: var(--letter-spacing-wide);
}

.approval-card__summary {
  margin: 0;
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  color: var(--text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.approval-card__amount-row {
  display: flex;
  align-items: baseline;
  gap: var(--space-2);
  margin-top: 2px;
}

.approval-card__amount-label {
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.approval-card__amount {
  font-family: var(--font-mono);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.approval-card__tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 2px;
}

.approval-card__tag {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 8px;
  border-radius: var(--radius-pill);
  background: var(--surface-hover);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.approval-card__tag::before {
  content: '#';
  margin-right: 1px;
  color: var(--text-quaternary);
}

.approval-card__footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-subtle);
}

.approval-card__id {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-quaternary);
  font-variant-numeric: tabular-nums;
}

.approval-card__actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin-left: auto;
}

@media (max-width: 480px) {
  .approval-card__header {
    flex-direction: column;
    gap: var(--space-2);
  }

  .approval-card__badges {
    justify-content: flex-start;
  }
}
</style>