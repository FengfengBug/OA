<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { Check, Copy } from '@lucide/vue'
import { MagneticButton, useToast } from '@/design-system'
import type { TodoTaskItem } from '@/api/workflow'
import {
  formatDateTime,
  resolveInitiatorName,
  resolveProcessMeta,
} from './approval-presenter'

const props = defineProps<{
  item: TodoTaskItem
}>()

const { push: pushToast } = useToast()
const copied = ref(false)
let copiedTimer: ReturnType<typeof setTimeout> | undefined

interface DetailRow {
  label: string
  value: string
  mono?: boolean
  wide?: boolean
}

const detailRows = computed<DetailRow[]>(() => {
  const item = props.item
  const meta = resolveProcessMeta(item)
  const collaboration = item.delegationState === 'PENDING'
    ? `委派处理中（原办理人 ${item.ownerId || '—'}）`
    : item.addSignTask
      ? `加签任务（待 ${item.pendingUserIds.length} 人同意）`
      : '普通任务'
  return [
    { label: '流程定义', value: `${meta.label}（${item.processDefinitionKey}）` },
    { label: '当前节点', value: `${item.taskName}（${item.taskDefinitionKey}）` },
    {
      label: '发起人',
      value: `${resolveInitiatorName(item)}${item.initiatorId ? `（ID ${item.initiatorId}）` : ''}`,
    },
    { label: '当前办理人', value: item.assigneeId, mono: true },
    { label: '协同状态', value: collaboration },
    {
      label: '催办与到期',
      value: `催办 ${item.urgeCount} 次 · 到期 ${item.dueDate ? formatDateTime(item.dueDate) : '未设置'}`,
    },
    { label: '到达时间', value: formatDateTime(item.createdAt, { seconds: true }) },
    { label: '表单标识', value: item.formKey || '未绑定表单', mono: Boolean(item.formKey) },
    { label: '流程状态', value: item.suspended ? '流程定义已挂起，暂不可办理' : '可办理' },
    { label: '流程实例 ID', value: item.processInstanceId, mono: true, wide: true },
    { label: '任务 ID', value: item.taskId, mono: true, wide: true },
  ]
})

async function copyTaskId() {
  try {
    if (!navigator.clipboard?.writeText) {
      throw new Error('clipboard unavailable')
    }
    await navigator.clipboard.writeText(props.item.taskId)
    copied.value = true
    if (copiedTimer) clearTimeout(copiedTimer)
    copiedTimer = setTimeout(() => {
      copied.value = false
      copiedTimer = undefined
    }, 1600)
    pushToast({
      id: `approval-copy-${props.item.taskId}`,
      title: '已复制任务 ID',
      description: props.item.taskId,
      tone: 'success',
      duration: 2400,
    })
  } catch {
    pushToast({
      id: `approval-copy-fail-${props.item.taskId}`,
      title: '复制失败',
      description: '当前浏览器不允许访问剪贴板，请手动选择任务 ID。',
      tone: 'danger',
      duration: 3600,
    })
  }
}

onBeforeUnmount(() => {
  if (copiedTimer) clearTimeout(copiedTimer)
})
</script>

<template>
  <section
    class="approval-details"
    :data-testid="`approval-details-${item.taskId}`"
    aria-label="待办任务详情"
  >
    <header class="approval-details__head">
      <div class="approval-details__heading">
        <span class="approval-details__eyebrow">任务元数据</span>
        <h4 class="approval-details__title">{{ item.taskName }}</h4>
      </div>
      <MagneticButton
        variant="ghost"
        size="sm"
        :magnetic="false"
        data-testid="copy-task-id"
        @click="copyTaskId"
      >
        <Check v-if="copied" :size="14" :stroke-width="1.9" aria-hidden="true" />
        <Copy v-else :size="14" :stroke-width="1.75" aria-hidden="true" />
        {{ copied ? '已复制' : '复制任务 ID' }}
      </MagneticButton>
    </header>

    <dl class="approval-details__grid">
      <div
        v-for="row in detailRows"
        :key="row.label"
        class="approval-details__row"
        :class="{ 'is-wide': row.wide }"
      >
        <dt>{{ row.label }}</dt>
        <dd :class="{ 'is-mono': row.mono }">{{ row.value }}</dd>
      </div>
    </dl>
  </section>
</template>

<style scoped>
.approval-details {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  padding: var(--space-4);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  color: var(--text-primary);
}

.approval-details__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-3);
  flex-wrap: wrap;
}

.approval-details__heading {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.approval-details__eyebrow {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-quaternary);
}

.approval-details__title {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.approval-details__grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--space-3) var(--space-5);
  margin: 0;
}

.approval-details__row {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.approval-details__row.is-wide {
  grid-column: 1 / -1;
}

.approval-details__row dt {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.approval-details__row dd {
  margin: 0;
  font-size: var(--font-size-base);
  line-height: var(--line-height-snug);
  color: var(--text-secondary);
  overflow-wrap: anywhere;
}

.approval-details__row dd.is-mono {
  font-family: var(--font-mono);
  font-size: var(--font-size-sm);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
}

@media (max-width: 560px) {
  .approval-details {
    padding: var(--space-3);
  }

  .approval-details__grid {
    grid-template-columns: 1fr;
  }
}
</style>