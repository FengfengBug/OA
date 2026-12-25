<script setup lang="ts">
withDefaults(
  defineProps<{
    as?: string
    variant?: 'regular' | 'strong' | 'subtle'
    radius?: 'none' | 'sm' | 'md' | 'lg' | 'card' | 'xl' | 'pill'
    padding?: 'none' | 'sm' | 'md' | 'lg'
    interactive?: boolean
    glow?: boolean
    blur?: boolean
  }>(),
  {
    as: 'div',
    variant: 'regular',
    radius: 'card',
    padding: 'none',
    interactive: false,
    glow: false,
    blur: true,
  },
)

function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

function handlePointerMove(event: PointerEvent) {
  if (event.pointerType === 'touch' || prefersReducedMotion()) return
  const element = event.currentTarget as HTMLElement | null
  if (!element) return
  const rect = element.getBoundingClientRect()
  element.style.setProperty('--pointer-x', `${event.clientX - rect.left}px`)
  element.style.setProperty('--pointer-y', `${event.clientY - rect.top}px`)
}

function handlePointerLeave(event: PointerEvent) {
  const element = event.currentTarget as HTMLElement | null
  if (!element) return
  element.style.removeProperty('--pointer-x')
  element.style.removeProperty('--pointer-y')
}
</script>

<template>
  <component
    :is="as"
    class="glass-surface"
    :class="[
      `glass-surface--${variant}`,
      `glass-surface--radius-${radius}`,
      `glass-surface--padding-${padding}`,
      {
        'is-interactive': interactive,
        'has-glow': glow,
        'is-no-blur': !blur,
      },
    ]"
    @pointermove="glow ? handlePointerMove($event) : undefined"
    @pointerleave="glow ? handlePointerLeave($event) : undefined"
    @pointercancel="glow ? handlePointerLeave($event) : undefined"
  >
    <span v-if="glow" class="glass-surface__glow" aria-hidden="true"></span>
    <div class="glass-surface__content">
      <slot />
    </div>
  </component>
</template>

<style scoped>
.glass-surface {
  position: relative;
  isolation: isolate;
  color: var(--text-primary);
  background-color: var(--glass-fallback-bg);
  background-image: var(--glass-bg);
  border: 1px solid var(--glass-border);
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow);
  backdrop-filter: var(--glass-blur);
  -webkit-backdrop-filter: var(--glass-blur);
  transition:
    transform var(--duration-base) var(--ease-spring),
    border-radius var(--duration-base) var(--ease-spring-soft),
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard),
    box-shadow var(--duration-base) var(--ease-standard);
}

.glass-surface--regular {
  background-image: var(--glass-bg);
}

.glass-surface--strong {
  background-image: var(--glass-bg-strong);
  border-color: var(--glass-border-strong);
}

.glass-surface--subtle {
  background-image: var(--glass-bg-subtle);
}

.glass-surface.is-no-blur {
  backdrop-filter: none;
  -webkit-backdrop-filter: none;
}

.glass-surface--radius-none {
  border-radius: 0;
}

.glass-surface--radius-sm {
  border-radius: var(--radius-sm);
}

.glass-surface--radius-md {
  border-radius: var(--radius-md);
}

.glass-surface--radius-lg {
  border-radius: var(--radius-lg);
}

.glass-surface--radius-card {
  border-radius: var(--radius-card);
}

.glass-surface--radius-xl {
  border-radius: var(--radius-xl);
}

.glass-surface--radius-pill {
  border-radius: var(--radius-pill);
}

.glass-surface--padding-none {
  padding: 0;
}

.glass-surface--padding-sm {
  padding: var(--space-3) var(--space-4);
}

.glass-surface--padding-md {
  padding: var(--space-5);
}

.glass-surface--padding-lg {
  padding: var(--space-7);
}

.glass-surface.is-interactive {
  cursor: pointer;
}

.glass-surface.is-interactive:hover {
  transform: translateY(var(--hover-lift));
  border-color: var(--glass-border-strong);
  box-shadow: var(--glass-inner-highlight), var(--glass-shadow-float);
}

.glass-surface__glow {
  position: absolute;
  inset: 0;
  z-index: 0;
  border-radius: inherit;
  pointer-events: none;
  opacity: 0;
  background: radial-gradient(
    420px circle at var(--pointer-x, 50%) var(--pointer-y, 50%),
    var(--glass-glow-color),
    transparent 58%
  );
  transition: opacity var(--duration-base) var(--ease-standard);
}

.glass-surface.has-glow:hover .glass-surface__glow,
.glass-surface.has-glow:focus-within .glass-surface__glow {
  opacity: 1;
}

.glass-surface__content {
  position: relative;
  z-index: 1;
}

@media (prefers-reduced-motion: reduce) {
  .glass-surface,
  .glass-surface__glow {
    transition: none;
  }

  .glass-surface.is-interactive:hover {
    transform: none;
  }
}
</style>