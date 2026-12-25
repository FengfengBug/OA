<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, watch } from 'vue'
import { motion, useReducedMotion } from 'motion-v'
import {
  DialogContent,
  DialogDescription,
  DialogOverlay,
  DialogPortal,
  DialogRoot,
  DialogTitle,
} from 'reka-ui'
import { X } from '@lucide/vue'
import { springPresets } from './motion'
import type { ModalOrigin } from './modal-origin'
import { lockScroll, unlockScroll } from './scroll'

const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    description?: string
    size?: 'sm' | 'md' | 'lg'
    origin?: ModalOrigin | null
    closeOnOverlay?: boolean
    closeOnEsc?: boolean
    showClose?: boolean
  }>(),
  {
    description: undefined,
    size: 'md',
    origin: null,
    closeOnOverlay: true,
    closeOnEsc: true,
    showClose: true,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const reducedMotion = useReducedMotion()

let scrollLocked = false
let returnFocusTo: HTMLElement | null = null

function syncScrollLock(open: boolean) {
  if (open && !scrollLocked) {
    lockScroll()
    scrollLocked = true
  } else if (!open && scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
}

watch(() => props.open, syncScrollLock, { immediate: true })

watch(
  () => props.open,
  async (open, wasOpen) => {
    if (open) {
      const active = document.activeElement
      returnFocusTo =
        active instanceof HTMLElement && active !== document.body ? active : null
      return
    }
    if (!wasOpen) return
    const target = returnFocusTo
    returnFocusTo = null
    await nextTick()
    if (target?.isConnected) {
      target.focus({ preventScroll: true })
    }
  },
)

onBeforeUnmount(() => {
  if (scrollLocked) {
    unlockScroll()
    scrollLocked = false
  }
})

const overlayMotion = computed(() => ({ opacity: props.open ? 1 : 0 }))
const panelMotion = computed(() =>
  props.open
    ? { opacity: 1, scale: 1, y: 0 }
    : { opacity: 0, scale: 0.92, y: 10 },
)

const overlayTransition = computed(() =>
  reducedMotion.value
    ? { duration: 0 }
    : { duration: 0.22, ease: [0.2, 0, 0, 1] },
)

const panelTransition = computed(() =>
  reducedMotion.value ? { duration: 0 } : springPresets.modal,
)

const panelStyle = computed(() => ({
  transformOrigin: props.origin
    ? `calc(50% + ${props.origin.x}px - 50vw) calc(50% + ${props.origin.y}px - 50vh)`
    : '50% 50%',
}))

function handleOpenChange(value: boolean) {
  emit('update:open', value)
}

function closeModal() {
  emit('update:open', false)
}

function handlePointerDownOutside(event: Event) {
  if (!props.closeOnOverlay) {
    event.preventDefault()
  }
}

function handleEscapeKeyDown(event: KeyboardEvent) {
  if (!props.closeOnEsc) {
    event.preventDefault()
  }
}
</script>

<template>
  <DialogRoot :open="open" @update:open="handleOpenChange">
    <DialogPortal force-mount>
      <DialogOverlay as-child force-mount>
        <motion.div
          class="spring-modal__overlay"
          :initial="false"
          :animate="overlayMotion"
          :transition="overlayTransition"
          aria-hidden="true"
        />
      </DialogOverlay>

      <DialogContent
        as-child
        force-mount
        aria-modal="true"
        @pointer-down-outside="handlePointerDownOutside"
        @escape-key-down="handleEscapeKeyDown"
      >
        <motion.div
          class="spring-modal__panel"
          :class="`spring-modal__panel--${size}`"
          :initial="false"
          :animate="panelMotion"
          :transition="panelTransition"
          :style="panelStyle"
          :aria-hidden="!open || undefined"
          :inert="!open || undefined"
        >
          <header class="spring-modal__header">
            <div class="spring-modal__heading">
              <DialogTitle class="spring-modal__title">{{ title }}</DialogTitle>
              <DialogDescription v-if="description" class="spring-modal__description">
                {{ description }}
              </DialogDescription>
            </div>
            <button
              v-if="showClose"
              type="button"
              class="spring-modal__close"
              aria-label="关闭弹窗"
              @click="closeModal"
            >
              <X :size="18" :stroke-width="1.75" aria-hidden="true" />
            </button>
          </header>

          <div class="spring-modal__body" data-lenis-prevent>
            <slot />
          </div>

          <footer v-if="$slots.footer" class="spring-modal__footer">
            <slot name="footer" />
          </footer>
        </motion.div>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>

<style scoped>
.spring-modal__overlay {
  position: fixed;
  inset: 0;
  z-index: var(--z-modal);
  background: var(--overlay-scrim);
  backdrop-filter: blur(var(--blur-sm));
  -webkit-backdrop-filter: blur(var(--blur-sm));
}

.spring-modal__overlay[data-state='closed'] {
  pointer-events: none !important;
}

.spring-modal__panel {
  --modal-width: 520px;
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-modal) + 1);
  width: min(calc(100vw - 2 * var(--space-4)), var(--modal-width));
  height: fit-content;
  max-height: min(86vh, 780px);
  margin: auto;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border-radius: var(--radius-card);
  background-color: var(--glass-fallback-bg);
  background-image: var(--glass-bg-strong);
  border: 1px solid var(--glass-border-strong);
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow-float);
  backdrop-filter: var(--glass-blur);
  -webkit-backdrop-filter: var(--glass-blur);
  color: var(--text-primary);
}

.spring-modal__panel--sm {
  --modal-width: 420px;
}

.spring-modal__panel--md {
  --modal-width: 520px;
}

.spring-modal__panel--lg {
  --modal-width: 680px;
}

.spring-modal__panel[data-state='closed'] {
  pointer-events: none;
}

.spring-modal__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-6) var(--space-6) var(--space-3);
}

.spring-modal__heading {
  min-width: 0;
}

.spring-modal__title {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.spring-modal__description {
  margin: var(--space-2) 0 0;
  font-size: 13px;
  line-height: var(--line-height-normal);
  color: var(--text-tertiary);
}

.spring-modal__close {
  width: 32px;
  height: 32px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-circle);
  background: var(--surface-control);
  color: var(--text-secondary);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.spring-modal__close:hover {
  color: var(--text-primary);
  background: var(--surface-control-hover);
  border-color: var(--border-default);
}

.spring-modal__body {
  min-height: 0;
  padding: var(--space-2) var(--space-6) var(--space-6);
  overflow-y: auto;
  overscroll-behavior: contain;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.spring-modal__footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: var(--space-2);
  padding: var(--space-4) var(--space-6);
  border-top: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

@media (max-width: 520px) {
  .spring-modal__header {
    padding: var(--space-5) var(--space-5) var(--space-2);
  }

  .spring-modal__body {
    padding: var(--space-2) var(--space-5) var(--space-5);
  }

  .spring-modal__footer {
    padding: var(--space-3) var(--space-5);
  }
}
</style>