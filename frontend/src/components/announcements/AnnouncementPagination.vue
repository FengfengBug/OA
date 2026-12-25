<script setup lang="ts">
import { computed } from 'vue'
import { ChevronLeft, ChevronRight } from '@lucide/vue'
import { MagneticButton } from '@/design-system'

const props = withDefaults(
  defineProps<{
    page: number
    total: number
    size: number
    ariaLabel?: string
    testIdPrefix?: string
    disabled?: boolean
  }>(),
  {
    ariaLabel: '分页',
    testIdPrefix: 'announcement-pagination',
    disabled: false,
  },
)

const emit = defineEmits<{
  change: [page: number]
}>()

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / Math.max(1, props.size))))
const currentPage = computed(() => Math.min(Math.max(1, props.page), totalPages.value))
const rangeStart = computed(() =>
  props.total === 0 ? 0 : (currentPage.value - 1) * props.size + 1,
)
const rangeEnd = computed(() => Math.min(props.total, currentPage.value * props.size))

function go(next: number) {
  if (props.disabled) return
  const clamped = Math.min(Math.max(1, next), totalPages.value)
  if (clamped !== props.page) emit('change', clamped)
}
</script>

<template>
  <nav class="announcement-pagination" :aria-label="ariaLabel">
    <span class="announcement-pagination__summary" :data-testid="`${testIdPrefix}-info`">
      <template v-if="total > 0">
        第 {{ rangeStart }}–{{ rangeEnd }} 条 · 共 {{ total }} 条
      </template>
      <template v-else>共 0 条</template>
    </span>
    <div class="announcement-pagination__controls">
      <MagneticButton
        variant="ghost"
        size="sm"
        :magnetic="false"
        :icon-only="true"
        :disabled="disabled || currentPage <= 1"
        aria-label="上一页"
        :data-testid="`${testIdPrefix}-prev`"
        @click="go(currentPage - 1)"
      >
        <ChevronLeft :size="16" :stroke-width="1.9" aria-hidden="true" />
      </MagneticButton>
      <span
        class="announcement-pagination__page"
        aria-live="polite"
        :data-testid="`${testIdPrefix}-page`"
      >
        {{ currentPage }} / {{ totalPages }}
      </span>
      <MagneticButton
        variant="ghost"
        size="sm"
        :magnetic="false"
        :icon-only="true"
        :disabled="disabled || currentPage >= totalPages"
        aria-label="下一页"
        :data-testid="`${testIdPrefix}-next`"
        @click="go(currentPage + 1)"
      >
        <ChevronRight :size="16" :stroke-width="1.9" aria-hidden="true" />
      </MagneticButton>
    </div>
  </nav>
</template>

<style scoped>
.announcement-pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
  padding-top: var(--space-2);
}

.announcement-pagination__summary {
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.announcement-pagination__controls {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
}

.announcement-pagination__page {
  min-width: 56px;
  text-align: center;
  font-family: var(--font-mono);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
  font-variant-numeric: tabular-nums;
}
</style>