// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import EChartCanvas from '@/components/dashboard/EChartCanvas.vue'

const chartMock = vi.hoisted(() => ({
  setOption: vi.fn(),
  resize: vi.fn(),
  dispose: vi.fn(),
  clear: vi.fn(),
}))
const initMock = vi.hoisted(() => vi.fn((..._args: unknown[]) => chartMock))
const useMock = vi.hoisted(() => vi.fn())

vi.mock('echarts/core', () => ({
  init: initMock,
  use: useMock,
}))
vi.mock('echarts/charts', () => ({ BarChart: {}, LineChart: {}, PieChart: {} }))
vi.mock('echarts/components', () => ({
  GridComponent: {},
  LegendComponent: {},
  TitleComponent: {},
  TooltipComponent: {},
}))
vi.mock('echarts/renderers', () => ({ SVGRenderer: {} }))

const observed: Element[] = []
const disconnectMock = vi.fn()

class ResizeObserverMock {
  private readonly callback: ResizeObserverCallback
  constructor(callback: ResizeObserverCallback) {
    this.callback = callback
  }
  observe(element: Element) {
    observed.push(element)
  }
  disconnect() {
    disconnectMock()
  }
  trigger() {
    this.callback([], this as unknown as ResizeObserver)
  }
}

let wrapper: VueWrapper | null = null

beforeEach(() => {
  vi.clearAllMocks()
  observed.length = 0
  vi.stubGlobal('ResizeObserver', ResizeObserverMock)
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.unstubAllGlobals()
})

describe('EChartCanvas', () => {
  it('挂载时以 SVG 渲染器初始化、响应式更新并正确清理', async () => {
    const option = { series: [{ type: 'bar', data: [1, 2] }] }
    const nextOption = { series: [{ type: 'bar', data: [3, 4] }] }

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option, chartLabel: '测试图表' },
    })

    expect(initMock).toHaveBeenCalledTimes(1)
    expect(initMock.mock.calls[0]?.[2]).toEqual({ renderer: 'svg' })
    expect(chartMock.setOption).toHaveBeenCalledWith(option, { notMerge: true })
    expect(observed).toHaveLength(1)
    const container = wrapper.find('.echart-canvas')
    expect(container.attributes('role')).toBe('img')
    expect(container.attributes('aria-label')).toBe('测试图表')

    await wrapper.setProps({ option: nextOption })
    expect(chartMock.setOption).toHaveBeenLastCalledWith(nextOption, { notMerge: true })

    window.dispatchEvent(new Event('resize'))
    expect(chartMock.resize).toHaveBeenCalled()

    await wrapper.setProps({ option: null })
    expect(chartMock.clear).toHaveBeenCalled()

    wrapper.unmount()
    expect(disconnectMock).toHaveBeenCalled()
    expect(chartMock.dispose).toHaveBeenCalled()
    wrapper = null
  })
})