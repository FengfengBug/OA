<script setup lang="ts">
import { computed, watch } from 'vue'
import { motion, useMotionValue, useReducedMotion, useSpring } from 'motion-v'
import { springPresets } from './motion'

type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'danger-ghost'
type ButtonSize = 'sm' | 'md' | 'lg'

const props = withDefaults(
  defineProps<{
    variant?: ButtonVariant
    size?: ButtonSize
    type?: 'button' | 'submit' | 'reset'
    disabled?: boolean
    loading?: boolean
    magnetic?: boolean
    strength?: number
    block?: boolean
    iconOnly?: boolean
  }>(),
  {
    variant: 'primary',
    size: 'md',
    type: 'button',
    disabled: false,
    loading: false,
    magnetic: true,
    strength: 6,
    block: false,
    iconOnly: false,
  },
)

const reducedMotion = useReducedMotion()
const isInteractive = computed(() => !props.disabled && !props.loading)

const targetX = useMotionValue(0)
const targetY = useMotionValue(0)
const x = useSpring(targetX, {
  stiffness: springPresets.press.stiffness,
  damping: springPresets.press.damping,
  mass: springPresets.press.mass,
})
const y = useSpring(targetY, {
  stiffness: springPresets.press.stiffness,
  damping: springPresets.press.damping,
  mass: springPresets.press.mass,
})

const pressAnimation = computed(() =>
  isInteractive.value && !reducedMotion.value ? { scale: 0.97 } : undefined,
)

function resetMagnetic() {
  targetX.set(0)
  targetY.set(0)
}

function handlePointerMove(event: PointerEvent) {
  if (
    !props.magnetic ||
    !isInteractive.value ||
    reducedMotion.value ||
    event.pointerType === 'touch'
  ) {
    return
  }

  const element = event.currentTarget as HTMLElement | null
  if (!element) return

  const rect = element.getBoundingClientRect()
  if (rect.width === 0 || rect.height === 0) return

  const relativeX = (event.clientX - rect.left) / rect.width - 0.5
  const relativeY = (event.clientY - rect.top) / rect.height - 0.5
  targetX.set(relativeX * props.strength * 2)
  targetY.set(relativeY * props.strength * 2)
}

function handlePointerLeave() {
  resetMagnetic()
}

watch(
  () => [props.disabled, props.loading, props.magnetic, reducedMotion.value],
  () => {
    if (props.disabled || props.loading || !props.magnetic || reducedMotion.value) {
      resetMagnetic()
    }
  },
)
</script>

<template>
  <motion.button
    :type="type"
    class="magnetic-button"
    :class="[
      `magnetic-button--${variant}`,
      `magnetic-button--${size}`,
      {
        'is-block': block,
        'is-icon-only': iconOnly,
        'is-loading': loading,
      },
    ]"
    :disabled="disabled || loading"
    :aria-busy="loading || undefined"
    :while-press="pressAnimation"
    :transition="springPresets.press"
    :style="{ x, y }"
    @pointermove="handlePointerMove"
    @pointerleave="handlePointerLeave"
    @pointercancel="handlePointerLeave"
    @blur="resetMagnetic"
  >
    <span v-if="loading" class="magnetic-button__spinner" aria-hidden="true"></span>
    <span class="magnetic-button__content" :class="{ 'is-loading': loading }">
      <slot />
    </span>
  </motion.button>
</template>

<style scoped>
.magnetic-button {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  font-family: var(--font-sans);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  line-height: 1;
  white-space: nowrap;
  user-select: none;
  -webkit-tap-highlight-color: transparent;
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    box-shadow var(--duration-fast) var(--ease-standard),
    opacity var(--duration-fast) var(--ease-standard);
}

.magnetic-button:disabled {
  opacity: 0.56;
}

.magnetic-button--sm {
  height: 32px;
  padding: 0 var(--space-3);
  font-size: var(--font-size-sm);
}

.magnetic-button--md {
  height: 40px;
  padding: 0 var(--space-4);
  font-size: var(--font-size-base);
}

.magnetic-button--lg {
  height: 48px;
  padding: 0 22px;
  font-size: var(--font-size-md);
}

.magnetic-button.is-block {
  display: flex;
  width: 100%;
}

.magnetic-button.is-icon-only {
  padding: 0;
  aspect-ratio: 1;
  border-radius: var(--radius-circle);
}

.magnetic-button--sm.is-icon-only {
  width: 32px;
}

.magnetic-button--md.is-icon-only {
  width: 40px;
}

.magnetic-button--lg.is-icon-only {
  width: 48px;
}

.magnetic-button--primary {
  color: var(--text-on-accent);
  background: linear-gradient(135deg, var(--accent-blue-deep), var(--accent-blue-deep-2));
  box-shadow: var(--shadow-accent);
}

.magnetic-button--primary:hover:not(:disabled) {
  border-color: var(--glass-border-strong);
  box-shadow: 0 10px 28px color-mix(in srgb, var(--accent-blue) 34%, transparent);
}

.magnetic-button--secondary {
  color: var(--text-primary);
  background: var(--surface-control);
  border-color: var(--border-default);
  box-shadow: var(--shadow-xs);
}

.magnetic-button--secondary:hover:not(:disabled) {
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.magnetic-button--ghost {
  color: var(--text-secondary);
  background: transparent;
}

.magnetic-button--ghost:hover:not(:disabled) {
  color: var(--text-primary);
  background: var(--surface-hover);
}

.magnetic-button--danger {
  color: var(--danger-ink);
  background: var(--danger-soft);
  border-color: var(--border-default);
}

.magnetic-button--danger:hover:not(:disabled) {
  background: color-mix(in srgb, var(--danger-soft) 68%, var(--danger) 32%);
}

.magnetic-button--danger-ghost {
  color: var(--danger-ink);
  background: transparent;
}

.magnetic-button--danger-ghost:hover:not(:disabled) {
  background: var(--danger-soft);
}

.magnetic-button__content {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
}

.magnetic-button__content.is-loading {
  opacity: 0.72;
}

.magnetic-button__spinner {
  width: 14px;
  height: 14px;
  flex: none;
  border-radius: var(--radius-circle);
  border: 2px solid currentColor;
  border-right-color: transparent;
  animation: magnetic-button-spin 0.7s linear infinite;
}

@keyframes magnetic-button-spin {
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .magnetic-button {
    transition: none;
  }

  .magnetic-button__spinner {
    animation: none;
  }
}
</style>