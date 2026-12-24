<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { ChevronDown } from '@lucide/vue'
import { ApprovalCard, MagneticButton } from '@/design-system'
import type { TodoTaskItem } from '@/api/workflow'
import ApprovalDetails from './ApprovalDetails.vue'
import { toApprovalCard } from './approval-presenter'

const props = defineProps<{
  items: TodoTaskItem[]
  activeIndex: number
  expandedTaskId: string | null
}>()

const emit = defineEmits<{
  'toggle-details': [taskId: string]
  'update:activeIndex': [index: number]
  handle: [taskId: string, index: number]
}>()

const containerRef = ref<HTMLElement | null>(null)

const cards = computed(() =>
  props.items.map((item) => ({
    item,
    card: toApprovalCard(item),
  })),
)

function handleSelect(index: number, taskId: string) {
  emit('update:activeIndex', index)
  emit('toggle-details', taskId)
}

function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

watch(
  () => props.activeIndex,
  async (index) => {
    await nextTick()
    const active = containerRef.value?.querySelector<HTMLElement>(
      `[data-card-index="${index}"]`,
    )
    active?.scrollIntoView({
      block: 'nearest',
      inline: 'nearest',
      behavior: prefersReducedMotion() ? 'auto' : 'smooth',
    })
  },
)
</script>

<template>
  <div
    ref="containerRef"
    class="card-stream"
    role="list"
    aria-label="待办卡片流"
    data-testid="approval-card-stream"
  >
    <article
      v-for="(entry, index) in cards"
      :key="entry.item.taskId"
      class="card-stream__item"
      :class="{
        'is-active': index === activeIndex,
        'is-expanded': expandedTaskId === entry.item.taskId,
      }"
      :data-card-index="index"
      :data-task-id="entry.item.taskId"
      role="listitem"
    >
      <ApprovalCard
        v-bind="entry.card"
        :data-testid="`approval-card-${entry.item.taskId}`"
        @select="handleSelect(index, entry.item.taskId)"
      >
        <template #actions>
          <MagneticButton
            variant="ghost"
            size="sm"
            :magnetic="false"
            :aria-expanded="expandedTaskId === entry.item.taskId"
            :aria-controls="`approval-card-details-${entry.item.taskId}`"
            data-testid="card-details-toggle"
            @click.stop="emit('toggle-details', entry.item.taskId)"
          >
            <ChevronDown
              :size="14"
              :stroke-width="1.9"
              class="card-stream__chevron"
              :class="{ 'is-rotated': expandedTaskId === entry.item.taskId }"
              aria-hidden="true"
            />
            {{ expandedTaskId === entry.item.taskId ? '收起详情' : '查看详情' }}
          </MagneticButton>
          <MagneticButton
            variant="primary"
            size="sm"
            :magnetic="false"
            data-testid="card-handle-button"
            @click.stop="emit('handle', entry.item.taskId, index)"
          >
            办理
          </MagneticButton>
        </template>
      </ApprovalCard>

      <Transition name="card-details">
        <div
          v-if="expandedTaskId === entry.item.taskId"
          :id="`approval-card-details-${entry.item.taskId}`"
          class="card-stream__details"
        >
          <ApprovalDetails :item="entry.item" />
        </div>
      </Transition>
    </article>
  </div>
</template>

<style scoped>
.card-stream {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
  align-items: start;
}

.card-stream__item {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
  border-radius: var(--radius-card);
  scroll-margin-top: calc(var(--layout-topbar-height) + var(--space-6));
  transition: box-shadow var(--duration-base) var(--ease-standard);
}

.card-stream__item.is-active {
  box-shadow: 0 0 0 2px var(--focus-ring);
}

.card-stream__chevron {
  transition: transform var(--duration-base) var(--ease-spring-soft);
}

.card-stream__chevron.is-rotated {
  transform: rotate(180deg);
}

.card-stream__details {
  overflow: hidden;
}

.card-details-enter-active,
.card-details-leave-active {
  transition:
    opacity var(--duration-base) var(--ease-out),
    transform var(--duration-base) var(--ease-out);
}

.card-details-enter-from,
.card-details-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

@media (max-width: 920px) {
  .card-stream {
    grid-template-columns: 1fr;
  }
}

@media (prefers-reduced-motion: reduce) {
  .card-stream__item,
  .card-stream__chevron,
  .card-details-enter-active,
  .card-details-leave-active {
    transition: none;
  }
}
</style>