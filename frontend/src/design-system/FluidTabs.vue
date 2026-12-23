<script setup lang="ts">
import { TabsContent, TabsIndicator, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import type { FluidTabItem } from './tabs'

const props = withDefaults(
  defineProps<{
    items: FluidTabItem[]
    modelValue?: string
    defaultValue?: string
    ariaLabel?: string
    stretch?: boolean
    size?: 'sm' | 'md'
  }>(),
  {
    modelValue: undefined,
    defaultValue: undefined,
    ariaLabel: undefined,
    stretch: false,
    size: 'md',
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()

function handleUpdate(value: string | number) {
  emit('update:modelValue', String(value))
}
</script>

<template>
  <TabsRoot
    class="fluid-tabs"
    :class="[`fluid-tabs--${size}`, { 'is-stretch': stretch }]"
    :model-value="modelValue"
    :default-value="defaultValue ?? items[0]?.value"
    :unmount-on-hide="false"
    @update:model-value="handleUpdate"
  >
    <TabsList
      class="fluid-tabs__list"
      :class="{ 'is-stretch': stretch }"
      :aria-label="ariaLabel"
    >
      <TabsIndicator class="fluid-tabs__indicator" />
      <TabsTrigger
        v-for="item in items"
        :key="item.value"
        :value="item.value"
        :disabled="item.disabled"
        class="fluid-tabs__trigger"
      >
        <component
          :is="item.icon"
          v-if="item.icon"
          :size="size === 'sm' ? 14 : 16"
          :stroke-width="1.75"
          class="fluid-tabs__icon"
          aria-hidden="true"
        />
        <span class="fluid-tabs__label">{{ item.label }}</span>
        <span
          v-if="item.badge !== undefined && item.badge !== ''"
          class="fluid-tabs__badge"
        >
          {{ item.badge }}
        </span>
      </TabsTrigger>
    </TabsList>

    <TabsContent
      v-for="item in items"
      :key="`panel-${item.value}`"
      :value="item.value"
      class="fluid-tabs__panel"
    >
      <slot :name="`panel-${item.value}`" :item="item" />
    </TabsContent>
  </TabsRoot>
</template>

<style scoped>
.fluid-tabs {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.fluid-tabs__list {
  position: relative;
  display: inline-flex;
  align-items: center;
  align-self: flex-start;
  gap: 2px;
  padding: 4px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--glass-inner-highlight);
  max-width: 100%;
  overflow-x: auto;
  scrollbar-width: none;
}

.fluid-tabs__list::-webkit-scrollbar {
  display: none;
}

.fluid-tabs__list.is-stretch {
  display: flex;
  align-self: stretch;
  width: 100%;
}

.fluid-tabs__indicator {
  position: absolute;
  top: 4px;
  bottom: 4px;
  left: 0;
  width: var(--reka-tabs-indicator-size);
  transform: translateX(var(--reka-tabs-indicator-position));
  border-radius: var(--radius-pill);
  background: var(--surface-selected);
  border: 1px solid var(--border-default);
  box-shadow: var(--shadow-xs), var(--glass-inner-highlight);
  transition:
    transform var(--duration-base) var(--ease-spring-soft),
    width var(--duration-base) var(--ease-spring-soft);
  pointer-events: none;
  z-index: 0;
}

.fluid-tabs__trigger {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  flex: none;
  border: 0;
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-secondary);
  font-family: var(--font-sans);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  white-space: nowrap;
  transition: color var(--duration-fast) var(--ease-standard);
}

.fluid-tabs--sm .fluid-tabs__trigger {
  height: 30px;
  padding: 0 11px;
  font-size: var(--font-size-sm);
}

.fluid-tabs__list.is-stretch .fluid-tabs__trigger {
  flex: 1;
}

.fluid-tabs__trigger:hover:not(:disabled) {
  color: var(--text-primary);
}

.fluid-tabs__trigger[data-state='active'] {
  color: var(--text-primary);
}

.fluid-tabs__trigger:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.fluid-tabs__icon {
  flex: none;
}

.fluid-tabs__badge {
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.fluid-tabs__trigger[data-state='active'] .fluid-tabs__badge {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.fluid-tabs__panel {
  min-width: 0;
  outline: none;
  border-radius: var(--radius-sm);
}

.fluid-tabs__panel:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.fluid-tabs__panel[data-state='active'] {
  animation: fluid-tabs-panel-in var(--duration-base) var(--ease-out);
}

@keyframes fluid-tabs-panel-in {
  from {
    opacity: 0;
    transform: translateY(4px);
  }

  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .fluid-tabs__indicator,
  .fluid-tabs__trigger {
    transition: none;
  }

  .fluid-tabs__panel[data-state='active'] {
    animation: none;
  }
}
</style>