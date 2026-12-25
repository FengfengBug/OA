<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import type { ECharts, EChartsCoreOption } from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import {
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
} from 'echarts/components'
import { SVGRenderer } from 'echarts/renderers'

use([
  BarChart,
  LineChart,
  PieChart,
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
  SVGRenderer,
])

const props = defineProps<{
  option: EChartsCoreOption | null
  chartLabel: string
}>()

const containerRef = ref<HTMLDivElement | null>(null)
let chart: ECharts | null = null
let resizeObserver: ResizeObserver | null = null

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
  chart = init(container, undefined, { renderer: 'svg' })
  render()
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chart?.resize()
    })
    resizeObserver.observe(container)
  }
  window.addEventListener('resize', handleWindowResize)
})

watch(
  () => props.option,
  () => render(),
)

onBeforeUnmount(() => {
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
  ></div>
</template>

<style scoped>
.echart-canvas {
  width: 100%;
  height: 100%;
  min-height: 160px;
}
</style>