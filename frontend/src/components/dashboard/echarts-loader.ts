/**
 * Task8.4 性能预算：ECharts 按需异步加载。
 * 将 ECharts 运行时从 DashboardView 路由 chunk 中拆出，首屏只加载看板自身代码，
 * 图表容器挂载后再按需拉取并注册所需图表/组件/SVG 渲染器；加载失败时允许下次重试。
 */
import type { EChartsCoreOption } from 'echarts/core'

type EChartsCoreModule = typeof import('echarts/core')

let loaderPromise: Promise<EChartsCoreModule> | null = null

export function loadECharts(): Promise<EChartsCoreModule> {
  if (!loaderPromise) {
    loaderPromise = Promise.all([
      import('echarts/core'),
      import('echarts/charts'),
      import('echarts/components'),
      import('echarts/renderers'),
    ])
      .then(([core, charts, components, renderers]) => {
        core.use([
          charts.BarChart,
          charts.LineChart,
          charts.PieChart,
          components.GridComponent,
          components.LegendComponent,
          components.TitleComponent,
          components.TooltipComponent,
          renderers.SVGRenderer,
        ])
        return core
      })
      .catch((error: unknown) => {
        loaderPromise = null
        throw error
      })
  }
  return loaderPromise
}

/** 仅用于单元测试隔离模块级缓存 */
export function resetEChartsLoader(): void {
  loaderPromise = null
}

export type { EChartsCoreOption }