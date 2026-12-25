<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import type { Component } from 'vue'
import { AnimatePresence, motion, useReducedMotion } from 'motion-v'
import { ChevronDown, CircleCheck, CircleX, Info, TriangleAlert, X } from '@lucide/vue'
import GlassSurface from './GlassSurface.vue'
import { springPresets } from './motion'
import { useToast } from './toast'
import type { ToastTone } from './toast'

const props = withDefaults(
  defineProps<{
    position?: 'top-center' | 'top-right'
    defaultDuration?: number
  }>(),
  {
    position: 'top-center',
    defaultDuration: 4800,
  },
)

const toneIcons: Record<ToastTone, Component> = {
  info: Info,
  success: CircleCheck,
  warning: TriangleAlert,
  danger: CircleX,
}

const { toasts, dismiss } = useToast()
const reducedMotion = useReducedMotion()

const current = computed(() => toasts.value[0] ?? null)
const queuedCount = computed(() => Math.max(0, toasts.value.length - 1))
const hasDetails = computed(() =>
  Boolean(current.value?.description || current.value?.actionLabel),
)
const detailsId = computed(() =>
  current.value ? `toast-details-${current.value.id}` : undefined,
)
const expanded = ref(false)
const paused = ref(false)

let timer: ReturnType<typeof setTimeout> | null = null
let remaining = props.defaultDuration
let startedAt = 0

const toneIcon = computed<Component>(() => (current.value ? toneIcons[current.value.tone] : Info))

const enterMotion = computed(() =>
  reducedMotion.value ? { opacity: 1 } : { opacity: 0, y: -18, scale: 0.86 },
)
const animateMotion = { opacity: 1, y: 0, scale: 1 }
const exitMotion = computed(() =>
  reducedMotion.value ? { opacity: 0 } : { opacity: 0, y: -12, scale: 0.9 },
)
const toastTransition = computed(() =>
  reducedMotion.value ? { duration: 0 } : springPresets.toast,
)

function durationOf(): number {
  return current.value?.duration ?? props.defaultDuration
}

function clearTimer() {
  if (timer !== null) {
    clearTimeout(timer)
    timer = null
  }
}

function schedule() {
  clearTimer()
  const toast = current.value
  if (!toast || paused.value) return
  const total = durationOf()
  if (total <= 0) return
  if (remaining <= 0 || remaining > total) remaining = total
  startedAt = Date.now()
  timer = setTimeout(() => {
    if (current.value?.id === toast.id) {
      dismiss(toast.id)
    }
  }, remaining)
}

function pause() {
  if (!current.value) return
  if (!paused.value) {
    paused.value = true
    clearTimer()
    remaining = Math.max(0, remaining - (Date.now() - startedAt))
  }
}

function resume() {
  if (!paused.value) return
  paused.value = false
  schedule()
}

function handleFocusOut(event: FocusEvent) {
  const root = event.currentTarget as HTMLElement | null
  const next = event.relatedTarget as Node | null
  if (root && next && root.contains(next)) return
  resume()
}

function toastIdFromEvent(event: Event): string | null {
  const target = event.currentTarget as HTMLElement | null
  const host = target?.closest<HTMLElement>('[data-toast-id]')
  return host?.dataset.toastId ?? null
}

function toggleExpanded(event: MouseEvent) {
  const id = toastIdFromEvent(event)
  if (id && current.value?.id === id) expanded.value = !expanded.value
}

function dismissFromEvent(event: MouseEvent) {
  const id = toastIdFromEvent(event)
  if (id) dismiss(id)
}

function handleAction(event: MouseEvent) {
  const id = toastIdFromEvent(event)
  const toast = toasts.value.find((item) => item.id === id)
  if (!toast) return
  toast.onAction?.()
  dismiss(toast.id)
}

watch(
  () => current.value?.id,
  (id) => {
    pause()
    paused.value = false
    remaining = durationOf()
    expanded.value = Boolean(id && hasDetails.value)
    if (id) {
      schedule()
    } else {
      clearTimer()
    }
  },
  { immediate: true },
)

watch(
  () => hasDetails.value,
  (value) => {
    if (!value) expanded.value = false
  },
)

onBeforeUnmount(clearTimer)
</script>

<template>
  <Teleport to="body">
    <div class="toast-island-layer" :class="`toast-island-layer--${position}`">
      <AnimatePresence :initial="false" mode="wait">
        <motion.div
          v-if="current"
          :key="current.id"
          class="toast-island"
          :class="{ 'is-expanded': expanded }"
          data-testid="toast-island"
          :data-toast-id="current.id"
          :initial="enterMotion"
          :animate="animateMotion"
          :exit="exitMotion"
          :transition="toastTransition"
          :layout="true"
          @pointerenter="pause"
          @pointerleave="resume"
          @focusin="pause"
          @focusout="handleFocusOut"
        >
          <GlassSurface
            class="toast-island__surface"
            variant="strong"
            :radius="expanded ? 'card' : 'pill'"
          >
            <div
              class="toast-island__row"
              :role="current.tone === 'danger' ? 'alert' : 'status'"
              :aria-live="current.tone === 'danger' ? 'assertive' : 'polite'"
              aria-atomic="true"
            >
              <span
                class="toast-island__icon"
                :class="`toast-island__icon--${current.tone}`"
                aria-hidden="true"
              >
                <component :is="toneIcon" :size="16" :stroke-width="1.75" />
              </span>

              <button
                type="button"
                class="toast-island__toggle"
                :disabled="!hasDetails"
                :aria-expanded="expanded"
                :aria-controls="hasDetails ? detailsId : undefined"
                @click="toggleExpanded"
              >
                <span class="toast-island__title">{{ current.title }}</span>
                <ChevronDown
                  v-if="hasDetails"
                  class="toast-island__chevron"
                  :class="{ 'is-expanded': expanded }"
                  :size="14"
                  :stroke-width="1.75"
                  aria-hidden="true"
                />
              </button>

              <span
                v-if="queuedCount > 0"
                class="toast-island__queue"
                :title="`还有 ${queuedCount} 条通知`"
                :aria-label="`还有 ${queuedCount} 条待展示通知`"
              >
                +{{ queuedCount }}
              </span>

              <button
                type="button"
                class="toast-island__close"
                aria-label="关闭通知"
                @click="dismissFromEvent"
              >
                <X :size="14" :stroke-width="1.75" aria-hidden="true" />
              </button>
            </div>

            <div v-if="expanded && hasDetails" :id="detailsId" class="toast-island__details">
              <p v-if="current.description" class="toast-island__description">
                {{ current.description }}
              </p>
              <button
                v-if="current.actionLabel"
                type="button"
                class="toast-island__action"
                @click="handleAction"
              >
                {{ current.actionLabel }}
              </button>
            </div>
          </GlassSurface>
        </motion.div>
      </AnimatePresence>
    </div>
  </Teleport>
</template>

<style scoped>
.toast-island-layer {
  position: fixed;
  top: calc(env(safe-area-inset-top, 0px) + var(--space-4));
  z-index: var(--z-toast);
  display: flex;
  pointer-events: none;
}

.toast-island-layer--top-center {
  left: 0;
  right: 0;
  justify-content: center;
}

.toast-island-layer--top-right {
  right: var(--space-4);
  justify-content: flex-end;
}

.toast-island {
  pointer-events: auto;
  width: fit-content;
  max-width: calc(100vw - 2 * var(--space-4));
}

.toast-island.is-expanded {
  width: min(420px, calc(100vw - 2 * var(--space-4)));
}

.toast-island__surface {
  width: 100%;
}

.toast-island__row {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  min-height: 40px;
  padding: 6px 8px 6px 10px;
}

.toast-island__icon {
  width: 26px;
  height: 26px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.toast-island__icon--success {
  background: var(--success-soft);
  color: var(--success-ink);
}

.toast-island__icon--warning {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.toast-island__icon--danger {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.toast-island__toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  padding: 0;
  border: 0;
  background: transparent;
  color: var(--text-primary);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  text-align: left;
}

.toast-island__toggle:disabled {
  cursor: default;
}

.toast-island__title {
  min-width: 0;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.toast-island.is-expanded .toast-island__title {
  white-space: normal;
}

.toast-island__chevron {
  flex: none;
  color: var(--text-tertiary);
  transition: transform var(--duration-fast) var(--ease-spring-soft);
}

.toast-island__chevron.is-expanded {
  transform: rotate(180deg);
}

.toast-island__queue {
  min-width: 20px;
  height: 20px;
  padding: 0 5px;
  flex: none;
  display: inline-grid;
  place-items: center;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.toast-island__close {
  width: 26px;
  height: 26px;
  flex: none;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: var(--radius-circle);
  background: transparent;
  color: var(--text-tertiary);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard);
}

.toast-island__close:hover {
  color: var(--text-primary);
  background: var(--surface-hover);
}

.toast-island__details {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--space-3);
  padding: 0 14px 14px 46px;
}

.toast-island__description {
  margin: 0;
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
  color: var(--text-secondary);
}

.toast-island__action {
  padding: 5px 11px;
  border: 1px solid var(--border-accent);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.toast-island__action:hover {
  background: var(--accent-blue-soft-hover);
}

@media (prefers-reduced-motion: reduce) {
  .toast-island__chevron,
  .toast-island__close,
  .toast-island__action {
    transition: none;
  }
}
</style>