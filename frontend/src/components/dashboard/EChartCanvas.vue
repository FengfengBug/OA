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

onMounted(() => {
  const container = containerRef.value
  if (!container) return
  void loadECharts()
    .then(({ init }) => {
      if (disposed) return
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
      if (disposed) return
      state.value = 'error'
    })
})

watch(
  () => props.option,
  () => render(),
)

onBeforeUnmount(() => {
  disposed = true
  resizeObserver?.disconnect()
  resizeObserver = null
  window.removeEventListener('resize', handleWindowResize)
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div
    ref="containerRef"
    class="echart-canvas"
    role="img"
    :aria-label="chartLabel"
    :data-chart-state="state"
  >
    <p v-if="state === 'error'" class="echart-canvas__fallback">
      图表组件加载失败，请刷新页面重试。
    </p>
  </div>
</template>

<style scoped>
.echart-canvas {
  width: 100%;
  height: 100%;
  min-height: 160px;
}

.echart-canvas__fallback {
  display: grid;
  place-items: center;
  height: 100%;
  margin: 0;
  padding: var(--space-4);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}
</style>