<script setup lang="ts">
import { computed, ref, watchEffect } from 'vue'
import { ChevronDown } from '@lucide/vue'
import type { TodoTaskItem } from '@/api/workflow'
import ApprovalDetails from './ApprovalDetails.vue'
import {
  describeTodoFlags,
  formatDateTime,
  formatDateTimeShort,
  resolveInitiatorName,
  resolveProcessMeta,
} from './approval-presenter'

const props = withDefaults(
  defineProps<{
    items: TodoTaskItem[]
    selectedIds: string[]
    expandedTaskId: string | null
    activeIndex: number
    selectable?: boolean
  }>(),
  { selectable: true },
)

const emit = defineEmits<{
  'update:selectedIds': [ids: string[]]
  'toggle-details': [taskId: string]
  'update:activeIndex': [index: number]
  handle: [taskId: string, index: number]
}>()

const headerCheckboxRef = ref<HTMLInputElement | null>(null)

const rows = computed(() =>
  props.items.map((item) => ({
    item,
    meta: resolveProcessMeta(item),
    applicant: resolveInitiatorName(item),
    flags: describeTodoFlags(item),
    arrivedShort: formatDateTimeShort(item.createdAt),
    arrivedFull: formatDateTime(item.createdAt),
  })),
)

const selectedSet = computed(() => new Set(props.selectedIds))
const allSelected = computed(
  () => props.items.length > 0 && props.items.every((item) => selectedSet.value.has(item.taskId)),
)
const someSelected = computed(() =>
  props.items.some((item) => selectedSet.value.has(item.taskId)),
)

watchEffect(() => {
  if (headerCheckboxRef.value) {
    headerCheckboxRef.value.indeterminate = someSelected.value && !allSelected.value
  }
})

function toggleRow(taskId: string, checked: boolean) {
  if (!props.selectable) return
  const next = new Set(props.selectedIds)
  if (checked) next.add(taskId)
  else next.delete(taskId)
  emit(
    'update:selectedIds',
    props.items.filter((item) => next.has(item.taskId)).map((item) => item.taskId),
  )
}

function toggleAll(checked: boolean) {
  if (!props.selectable) return
  emit('update:selectedIds', checked ? props.items.map((item) => item.taskId) : [])
}

function toggleDetails(index: number, taskId: string) {
  emit('update:activeIndex', index)
  emit('toggle-details', taskId)
}

function handleRowClick(index: number, taskId: string, event: MouseEvent) {
  const target = event.target as HTMLElement | null
  if (target?.closest('input, button, a, label')) return
  toggleDetails(index, taskId)
}
</script>

<template>
  <div class="batch-table" data-testid="approval-batch-table">
    <div class="batch-table__scroll" data-lenis-prevent>
      <table class="batch-table__table">
        <caption class="sr-only">待办任务批量列表</caption>
        <thead>
          <tr>
            <th scope="col" class="batch-table__col-check">
              <input
                ref="headerCheckboxRef"
                type="checkbox"
                class="batch-table__checkbox"
                :checked="allSelected"
                :disabled="!selectable || items.length === 0"
                aria-label="全选本页待办"
                data-testid="batch-select-all"
                @change="toggleAll(($event.target as HTMLInputElement).checked)"
              />
            </th>
            <th scope="col">待办事项</th>
            <th scope="col">发起人</th>
            <th scope="col">业务标识</th>
            <th scope="col">标记</th>
            <th scope="col">到达时间</th>
            <th scope="col" class="batch-table__col-action">操作</th>
          </tr>
        </thead>
        <tbody>
          <template v-for="(row, index) in rows" :key="row.item.taskId">
            <tr
              class="batch-table__row"
              :class="{
                'is-active': index === activeIndex,
                'is-selected': selectedSet.has(row.item.taskId),
              }"
              :data-task-id="row.item.taskId"
              :data-row-index="index"
              @click="handleRowClick(index, row.item.taskId, $event)"
            >
              <td class="batch-table__col-check">
                <input
                  type="checkbox"
                  class="batch-table__checkbox"
                  :checked="selectedSet.has(row.item.taskId)"
                  :disabled="!selectable"
                  :aria-label="`选择待办：${row.item.taskName} ${row.item.businessKey}`"
                  :data-testid="`batch-row-check-${row.item.taskId}`"
                  @change="toggleRow(row.item.taskId, ($event.target as HTMLInputElement).checked)"
                />
              </td>
              <td>
                <div class="batch-table__task">
                  <span class="batch-table__type">{{ row.meta.shortLabel }}</span>
                  <strong class="batch-table__task-name">{{ row.item.taskName }}</strong>
                  <span class="batch-table__task-sub">
                    {{ row.meta.label }} · {{ row.item.processDefinitionKey }}
                  </span>
                </div>
              </td>
              <td>
                <div class="batch-table__person">
                  <span class="batch-table__avatar" aria-hidden="true">
                    {{ row.applicant.slice(0, 1) }}
                  </span>
                  <span class="batch-table__person-name">{{ row.applicant }}</span>
                </div>
              </td>
              <td>
                <div class="batch-table__business">
                  <span class="batch-table__mono">{{ row.item.businessKey }}</span>
                  <span v-if="row.item.formKey" class="batch-table__task-sub">
                    表单 {{ row.item.formKey }}
                  </span>
                </div>
              </td>
              <td>
                <div v-if="row.flags.length" class="batch-table__flags">
                  <span
                    v-for="flag in row.flags"
                    :key="flag"
                    class="batch-table__flag"
                    :class="{ 'batch-table__flag--urgent': flag.startsWith('催办') || flag === '流程已挂起' }"
                  >
                    {{ flag }}
                  </span>
                </div>
                <span v-else class="batch-table__muted">—</span>
              </td>
              <td>
                <div class="batch-table__time">
                  <span class="batch-table__time-short">{{ row.arrivedShort }}</span>
                  <span class="batch-table__task-sub">{{ row.arrivedFull }}</span>
                </div>
              </td>
              <td class="batch-table__col-action">
                <div class="batch-table__row-actions">
                  <button
                    type="button"
                    class="batch-table__handle-btn"
                    :aria-label="`办理待办：${row.item.taskName}`"
                    data-testid="row-handle-button"
                    @click.stop="emit('handle', row.item.taskId, index)"
                  >
                    办理
                  </button>
                  <button
                    type="button"
                    class="batch-table__details-btn"
                    :aria-expanded="expandedTaskId === row.item.taskId"
                    :aria-controls="`approval-row-details-${row.item.taskId}`"
                    :aria-label="`${expandedTaskId === row.item.taskId ? '收起' : '展开'}待办详情：${row.item.taskName}`"
                    data-testid="row-details-toggle"
                    @click.stop="toggleDetails(index, row.item.taskId)"
                  >
                    <ChevronDown
                      :size="15"
                      :stroke-width="1.9"
                      class="batch-table__chevron"
                      :class="{ 'is-rotated': expandedTaskId === row.item.taskId }"
                      aria-hidden="true"
                    />
                    {{ expandedTaskId === row.item.taskId ? '收起' : '详情' }}
                  </button>
                </div>
              </td>
            </tr>
            <tr
              v-if="expandedTaskId === row.item.taskId"
              class="batch-table__details-row"
              :id="`approval-row-details-${row.item.taskId}`"
            >
              <td colspan="7">
                <ApprovalDetails :item="row.item" />
              </td>
            </tr>
          </template>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.batch-table {
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
}

.batch-table__scroll {
  overflow: auto;
  max-height: min(64vh, 620px);
  overscroll-behavior: contain;
}

.batch-table__table {
  width: 100%;
  min-width: 1000px;
  border-collapse: separate;
  border-spacing: 0;
  font-size: var(--font-size-base);
}

.batch-table__table th {
  position: sticky;
  top: 0;
  z-index: 2;
  padding: var(--space-3) var(--space-4);
  background: var(--bg-subtle);
  border-bottom: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  text-align: left;
  white-space: nowrap;
}

.batch-table__table td {
  padding: var(--space-3) var(--space-4);
  border-bottom: 1px solid var(--border-subtle);
  background: var(--surface-card);
  color: var(--text-primary);
  vertical-align: middle;
}

.batch-table__row {
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-standard);
}

.batch-table__row:hover td {
  background: var(--surface-control-hover);
}

.batch-table__row.is-selected td {
  background: var(--accent-blue-soft);
}

.batch-table__row.is-active td:first-child {
  box-shadow: inset 3px 0 0 var(--accent-blue);
}

.batch-table__row:last-child td {
  border-bottom: 0;
}

.batch-table__col-check {
  width: 44px;
  text-align: center !important;
}

.batch-table__col-action {
  width: 172px;
  min-width: 172px;
  text-align: right !important;
  white-space: nowrap;
}

.batch-table__checkbox {
  width: 16px;
  height: 16px;
  margin: 0;
  accent-color: var(--accent-blue);
  cursor: pointer;
}

.batch-table__checkbox:disabled {
  cursor: not-allowed;
}

.batch-table__task {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 180px;
}

.batch-table__type {
  align-self: flex-start;
  display: inline-flex;
  align-items: center;
  height: 20px;
  padding: 0 7px;
  margin-bottom: 2px;
  border-radius: var(--radius-xs);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.batch-table__task-name {
  font-family: var(--font-display);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  letter-spacing: var(--letter-spacing-tight);
}

.batch-table__task-sub {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  line-height: var(--line-height-snug);
}

.batch-table__person {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  white-space: nowrap;
}

.batch-table__avatar {
  width: 24px;
  height: 24px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: linear-gradient(135deg, var(--accent-blue-deep), var(--accent-teal));
  color: var(--text-on-accent);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.batch-table__person-name {
  font-size: var(--font-size-base);
  color: var(--text-primary);
}

.batch-table__business {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 150px;
}

.batch-table__mono {
  font-family: var(--font-mono);
  font-size: var(--font-size-sm);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
  white-space: nowrap;
}

.batch-table__flags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  min-width: 120px;
}

.batch-table__flag {
  display: inline-flex;
  align-items: center;
  height: 22px;
  padding: 0 7px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
}

.batch-table__flag--urgent {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.batch-table__time {
  display: flex;
  flex-direction: column;
  gap: 1px;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.batch-table__time-short {
  font-size: var(--font-size-sm);
  color: var(--text-primary);
  font-weight: var(--font-weight-medium);
}

.batch-table__muted {
  color: var(--text-quaternary);
}

.batch-table__details-btn,
.batch-table__handle-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
  transition: var(--transition-colors);
}

.batch-table__details-btn:hover {
  color: var(--text-primary);
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.batch-table__row-actions {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.batch-table__handle-btn {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.batch-table__handle-btn:hover {
  background: var(--accent-blue);
  border-color: var(--accent-blue);
  color: var(--text-on-accent);
}

.batch-table__chevron {
  transition: transform var(--duration-base) var(--ease-spring-soft);
}

.batch-table__chevron.is-rotated {
  transform: rotate(180deg);
}

.batch-table__details-row td {
  padding: var(--space-3) var(--space-4) var(--space-4);
  background: var(--bg-inset);
  border-bottom: 1px solid var(--border-subtle);
}

.batch-table__details-row:last-child td {
  border-bottom: 0;
}

@media (prefers-reduced-motion: reduce) {
  .batch-table__row,
  .batch-table__details-btn,
  .batch-table__handle-btn,
  .batch-table__chevron {
    transition: none;
  }
}
</style>