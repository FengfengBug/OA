<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import {
  COUNTER_EPSILON,
  COUNTER_SPRING,
  createSpringCounterState,
  stepSpringCounter,
} from './spring-number'
import type { SpringCounterState } from './spring-number'

const props = withDefaults(
  defineProps<{
    /** 动画目标值；null 表示暂无数据，直接展示 fallback */
    target: number | null
    /** 将当前弹簧数值格式化为展示文案（小数位决定收敛后稳定性） */
    format: (value: number) => string
    /** 展示单位标识；单位切换时从 0 重新计数，避免旧单位数值套用新单位 */
    formatKey?: string
    fallback?: string
    /** 关闭时直接展示目标值（reduced-motion） */
    animated?: boolean
    /** 数字下界，避免弹簧回弹瞬间出现负数展示 */
    min?: number
  }>(),
  {
    formatKey: 'default',
    fallback: '—',
    animated: true,
    min: 0,
  },
)

const state = ref<SpringCounterState>(createSpringCounterState(0, true))
let rafId: number | null = null
let lastTimestamp: number | null = null

function cancelFrame(): void {
  if (rafId !== null && typeof cancelAnimationFrame === 'function') {
    cancelAnimationFrame(rafId)
  }
  rafId = null
  lastTimestamp = null
}

function hasTarget(): boolean {
  return props.target !== null && Number.isFinite(props.target)
}

function snapTo(target: number | null): void {
  cancelFrame()
  if (target === null || !Number.isFinite(target)) {
    state.value = createSpringCounterState(0, true)
    return
  }
  state.value = createSpringCounterState(target, true)
}

function scheduleFrame(): void {
  if (rafId !== null || !props.animated || !hasTarget()) return
  if (typeof requestAnimationFrame !== 'function') {
    snapTo(props.target)
    return
  }
  rafId = requestAnimationFrame(tick)
}

function tick(timestamp: number): void {
  rafId = null
  const target = props.target
  if (!props.animated || target === null || !Number.isFinite(target)) return
  const now =
    Number.isFinite(timestamp) && timestamp >= 0
      ? timestamp
      : typeof performance !== 'undefined'
        ? performance.now()
        : Date.now()
  const dt =
    lastTimestamp === null
      ? 1 / 60
      : Math.min(0.05, Math.max(0.001, (now - lastTimestamp) / 1000))
  lastTimestamp = now
  const next = stepSpringCounter(
    state.value,
    target,
    dt,
    COUNTER_SPRING,
    COUNTER_EPSILON,
  )
  state.value = next
  if (next.settled) {
    lastTimestamp = null
    return
  }
  scheduleFrame()
}

watch(
  () => [props.target, props.formatKey, props.animated] as const,
  ([target, formatKey, isAnimated], previous) => {
    if (target === null || !Number.isFinite(target)) {
      snapTo(null)
      return
    }
    if (!isAnimated) {
      snapTo(target)
      return
    }

    const prevTarget = previous?.[0]
    const prevKey = previous?.[1]
    const prevAnimated = previous?.[2]
    const keyChanged = previous !== undefined && prevKey !== formatKey
    const targetChanged = previous === undefined || prevTarget !== target

    if (previous === undefined || keyChanged) {
      // 首次进入或单位变化：从 0 开始计数；单位变化时不沿用旧单位数值
      cancelFrame()
      state.value = createSpringCounterState(0, target === 0)
      if (target !== 0) {
        lastTimestamp = null
        scheduleFrame()
      }
      return
    }

    if (!targetChanged && prevAnimated === isAnimated) return

    // 同单位目标变化（筛选/月份切换/刷新）：从当前显示值与速度继续弹簧
    cancelFrame()
    const current = state.value
    if (Math.abs(target - current.value) <= COUNTER_EPSILON) {
      state.value = createSpringCounterState(target, true)
      return
    }
    state.value = {
      value: current.value,
      velocity: current.settled ? 0 : current.velocity,
      settled: false,
    }
    lastTimestamp = null
    scheduleFrame()
  },
  { immediate: true },
)

const displayText = computed(() => {
  if (props.target === null || !Number.isFinite(props.target)) {
    return props.fallback || '—'
  }
  return props.format(Math.max(props.min, state.value.value))
})

const finalText = computed(() => {
  if (props.target === null || !Number.isFinite(props.target)) {
    return props.fallback || '—'
  }
  return props.format(Math.max(props.min, props.target))
})

const settled = computed(
  () =>
    props.target === null ||
    !Number.isFinite(props.target) ||
    state.value.settled,
)
const animating = computed(() => !settled.value)

onBeforeUnmount(cancelFrame)
</script>

<template>
  <strong
    class="spring-number"
    :data-settled="settled ? 'true' : 'false'"
    :data-animating="animating ? 'true' : 'false'"
    :aria-label="finalText"
  >
    <span aria-hidden="true">{{ displayText }}</span>
  </strong>
</template>

<style scoped>
.spring-number {
  display: inline-block;
  font-variant-numeric: tabular-nums;
}
</style>