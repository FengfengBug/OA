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
    expect(container.attributes('aria-busy')).toBe('true')
    expect(container.attributes('aria-label')).toBe('测试图表')
    expect(container.text()).toContain('图表加载中')
    expect(initMock).not.toHaveBeenCalled()

    await flushPromises()

    expect(loadEChartsMock).toHaveBeenCalledTimes(1)
    expect(initMock).toHaveBeenCalledTimes(1)
    expect(initMock.mock.calls[0]?.[2]).toEqual({ renderer: 'svg' })
    expect(chartMock.setOption).toHaveBeenCalledWith(option, { notMerge: true })
    expect(observed).toHaveLength(1)
    expect(container.attributes('data-chart-state')).toBe('ready')
    expect(container.attributes('aria-busy')).toBeUndefined()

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

  it('ECharts 加载失败时展示降级文案与重试入口，不初始化实例', async () => {
    loadEChartsMock.mockRejectedValueOnce(new Error('chunk load error'))

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option: null, chartLabel: '失败图表' },
    })
    await flushPromises()

    const container = wrapper.find('.echart-canvas')
    expect(initMock).not.toHaveBeenCalled()
    expect(container.attributes('data-chart-state')).toBe('error')
    expect(container.attributes('role')).toBe('group')
    expect(wrapper.text()).toContain('图表组件加载失败')
    expect(wrapper.find('.echart-canvas__retry').exists()).toBe(true)
  })

  it('失败后点击重试会重新加载 ECharts 并完成初始化', async () => {
    const retryPending = deferred<{ init: typeof initMock }>()
    loadEChartsMock.mockRejectedValueOnce(new Error('chunk load error'))
    const option = { series: [{ type: 'pie', data: [1, 2] }] }

    wrapper = mount(EChartCanvas, {
      attachTo: document.body,
      props: { option, chartLabel: '重试图表' },
    })
    await flushPromises()
    expect(wrapper.find('.echart-canvas').attributes('data-chart-state')).toBe('error')

    loadEChartsMock.mockReturnValueOnce(retryPending.promise)
    await wrapper.find('.echart-canvas__retry').trigger('click')
    expect(wrapper.find('.echart-canvas').attributes('data-chart-state')).toBe('loading')
    expect(wrapper.find('.echart-canvas__loading').text()).toContain('图表加载中')

    retryPending.resolve({ init: initMock })
    await flushPromises()
    expect(loadEChartsMock).toHaveBeenCalledTimes(2)
    expect(initMock).toHaveBeenCalledTimes(1)
    expect(chartMock.setOption).toHaveBeenCalledWith(option, { notMerge: true })
    expect(wrapper.find('.echart-canvas').attributes('data-chart-state')).toBe('ready')
    expect(wrapper.find('.echart-canvas__retry').exists()).toBe(false)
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