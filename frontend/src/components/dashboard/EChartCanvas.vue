<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { ECharts, EChartsCoreOption } from 'echarts/core'
import { loadECharts } from './echarts-loader'

const props = defineProps<{
  option: EChartsCoreOption | null
  chartLabel: string
}>()

const containerRef = ref<HTMLDivElement | null>(null)
const state = ref<'loading' | 'ready' | 'error'>('loading')
let chart: ECharts | null = null
let resizeObserver: ResizeObserver | null = null
let disposed = false
let loadToken = 0

function render() {
  if (!chart) return
  if (!props.option) {
    chart.clear()
    return
  }
  chart.setOption(props.option, { notMerge: true })
}

function handleWindowResize() {
  chart?.resize()
}

function cleanupChart() {
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', handleWindowResize)
  chart?.dispose()
  chart = null
}

function startLoad() {
  const container = containerRef.value
  if (!container || disposed) return
  const token = ++loadToken
  state.value = 'loading'
  void loadECharts()
    .then(({ init }) => {
      if (disposed || token !== loadToken) return
      cleanupChart()
      chart = init(container, undefined, { renderer: 'svg' })
      state.value = 'ready'
      render()
      if (typeof ResizeObserver !== 'undefined') {
        resizeObserver = new ResizeObserver(() => {
          chart?.resize()
        })
        resizeObserver.observe(container)
      }
      window.addEventListener('resize', handleWindowResize)
    })
    .catch(() => {
      if (disposed || token !== loadToken) return
      state.value = 'error'
    })
}

function retryLoad() {
  startLoad()
}

onMounted(startLoad)

watch(
  () => props.option,
  () => render(),
)

onBeforeUnmount(() => {
  disposed = true
  loadToken += 1
  cleanupChart()
})
</script>

<template>
  <div
    ref="containerRef"
    class="echart-canvas"
    :role="state === 'error' ? 'group' : 'img'"
    :aria-label="chartLabel"
    :aria-busy="state === 'loading' ? 'true' : undefined"
    :data-chart-state="state"
  >
    <p v-if="state === 'loading'" class="echart-canvas__loading" aria-hidden="true">
      图表加载中…
    </p>
    <div v-else-if="state === 'error'" class="echart-canvas__fallback" role="alert">
      <p class="echart-canvas__fallback-text">图表组件加载失败</p>
      <button type="button" class="echart-canvas__retry" @click="retryLoad">重试</button>
      <p class="echart-canvas__fallback-hint">若多次失败，请刷新页面重试。</p>
    </div>
  </div>
</template>

<style scoped>
.echart-canvas {
  width: 100%;
  height: 100%;
  min-height: 160px;
}

.echart-canvas__loading {
  display: grid;
  place-items: center;
  height: 100%;
  margin: 0;
  padding: var(--space-4);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

.echart-canvas__fallback {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 100%;
  padding: var(--space-4);
  text-align: center;
}

.echart-canvas__fallback-text,
.echart-canvas__fallback-hint {
  margin: 0;
}

.echart-canvas__fallback-text {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.echart-canvas__fallback-hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.echart-canvas__retry {
  height: 28px;
  padding: 0 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font: inherit;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  cursor: pointer;
  transition:
    color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard);
}

.echart-canvas__retry:hover {
  border-color: var(--border-strong);
  background: var(--surface-control-hover);
  color: var(--text-primary);
}

.echart-canvas__retry:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

@media (prefers-reduced-motion: reduce) {
  .echart-canvas__retry {
    transition: none;
  }
}
</style>