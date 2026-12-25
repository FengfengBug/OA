// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import EChartCanvas from '@/components/dashboard/EChartCanvas.vue'

const chartMock = vi.hoisted(() => ({
  setOption: vi.fn(),
  resize: vi.fn(),
  dispose: vi.fn(),
  clear: vi.fn(),
}))
const initMock = vi.hoisted(() => vi.fn((..._args: unknown[]) => chartMock))
const loadEChartsMock = vi.hoisted(() => vi.fn())

vi.mock('@/components/dashboard/echarts-loader', () => ({
  loadECharts: loadEChartsMock,
}))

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

function deferred<T>() {
  let resolve!: (value: T) => void
  let reject!: (reason?: unknown) => void
  const promise = new Promise<T>((res, rej) => {
    resolve = res
    reject = rej
  })
  return { promise, resolve, reject }
}

beforeEach(() => {
  vi.clearAllMocks()
  observed.length = 0
  loadEChartsMock.mockResolvedValue({ init: initMock })
  vi.stubGlobal('ResizeObserver', ResizeObserverMock)
})

afterEach(() => {
  wrapper?.unmount()
  wrapper = null
  vi.unstubAllGlobals()
})

describe('EChartCanvas', () => {
  it('异步加载 ECharts 后以 SVG 渲染器初始化、响应式更新并正确清理', async () => {
    const option = { series: [{ type: 'bar', data: [1, 2] }] }
    const nextOption = { series: [{ type: 'bar', data: [3, 4] }] }

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option, chartLabel: '测试图表' },
    })

    const container = wrapper.find('.echart-canvas')
    expect(container.attributes('data-chart-state')).toBe('loading')
    expect(container.attributes('role')).toBe('img')
    expect(container.attributes('aria-label')).toBe('测试图表')
    expect(initMock).not.toHaveBeenCalled()

    await flushPromises()

    expect(loadEChartsMock).toHaveBeenCalledTimes(1)
    expect(initMock).toHaveBeenCalledTimes(1)
    expect(initMock.mock.calls[0]?.[2]).toEqual({ renderer: 'svg' })
    expect(chartMock.setOption).toHaveBeenCalledWith(option, { notMerge: true })
    expect(observed).toHaveLength(1)
    expect(container.attributes('data-chart-state')).toBe('ready')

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

  it('加载期间 option 已更新时，初始化完成后应用最新 option', async () => {
    const pending = deferred<{ init: typeof initMock }>()
    loadEChartsMock.mockReturnValueOnce(pending.promise)
    const firstOption = { series: [{ type: 'line', data: [1] }] }
    const latestOption = { series: [{ type: 'line', data: [9] }] }

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option: firstOption, chartLabel: '延迟图表' },
    })
    await wrapper.setProps({ option: latestOption })
    expect(chartMock.setOption).not.toHaveBeenCalled()

    pending.resolve({ init: initMock })
    await flushPromises()

    expect(chartMock.setOption).toHaveBeenCalledTimes(1)
    expect(chartMock.setOption).toHaveBeenCalledWith(latestOption, { notMerge: true })
  })

  it('ECharts 加载失败时展示降级文案，不初始化实例', async () => {
    loadEChartsMock.mockRejectedValueOnce(new Error('chunk load error'))

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option: null, chartLabel: '失败图表' },
    })
    await flushPromises()

    expect(initMock).not.toHaveBeenCalled()
    expect(wrapper.find('.echart-canvas').attributes('data-chart-state')).toBe('error')
    expect(wrapper.text()).toContain('图表组件加载失败')
  })

  it('加载完成前卸载组件时不会初始化或监听窗口事件', async () => {
    const pending = deferred<{ init: typeof initMock }>()
    loadEChartsMock.mockReturnValueOnce(pending.promise)

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option: { series: [] }, chartLabel: '卸载图表' },
    })
    wrapper.unmount()
    pending.resolve({ init: initMock })
    await flushPromises()

    expect(initMock).not.toHaveBeenCalled()
    expect(chartMock.dispose).not.toHaveBeenCalled()
    wrapper = null
  })
})