// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import { nextTick } from 'vue'
import SpringNumber from '@/components/dashboard/SpringNumber.vue'

let frames: Map<number, FrameRequestCallback>
let nextFrameId: number
let rafSpy: ReturnType<typeof vi.spyOn>
let cafSpy: ReturnType<typeof vi.spyOn>
const wrappers: VueWrapper[] = []

function runNextFrame(timestamp: number): number {
  const pending = [...frames.values()]
  frames.clear()
  for (const callback of pending) callback(timestamp)
  return pending.length
}

async function settleFrames(
  wrapper: VueWrapper,
  startTimestamp = 16,
  maxFrames = 400,
): Promise<{ frames: number; timestamp: number }> {
  let timestamp = startTimestamp
  let count = 0
  while (
    count < maxFrames &&
    wrapper.attributes('data-settled') === 'false' &&
    frames.size > 0
  ) {
    runNextFrame(timestamp)
    timestamp += 16.67
    count += 1
    await nextTick()
  }
  return { frames: count, timestamp }
}

beforeEach(() => {
  frames = new Map()
  nextFrameId = 1
  rafSpy = vi
    .spyOn(window, 'requestAnimationFrame')
    .mockImplementation((callback: FrameRequestCallback) => {
      const id = nextFrameId
      nextFrameId += 1
      frames.set(id, callback)
      return id
    })
  cafSpy = vi
    .spyOn(window, 'cancelAnimationFrame')
    .mockImplementation((id: number) => {
      frames.delete(id)
    })
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()?.unmount()
  document.body.innerHTML = ''
  vi.restoreAllMocks()
})

describe('SpringNumber', () => {
  it('无目标值时直接展示 fallback，不启动动画', () => {
    const wrapper = mount(SpringNumber, {
      props: { target: null, format: (value: number) => `${value.toFixed(0)}%`, fallback: '—' },
    })
    wrappers.push(wrapper)

    expect(wrapper.text()).toBe('—')
    expect(wrapper.attributes('data-settled')).toBe('true')
    expect(wrapper.attributes('data-animating')).toBe('false')
    expect(wrapper.attributes('aria-label')).toBe('—')
    expect(rafSpy).not.toHaveBeenCalled()
  })

  it('animated=false 时直接吸附到目标值（reduced-motion 降级）', () => {
    const wrapper = mount(SpringNumber, {
      props: {
        target: 128000.5,
        format: (value: number) => `¥${value.toFixed(2)}`,
        animated: false,
      },
    })
    wrappers.push(wrapper)

    expect(wrapper.text()).toBe('¥128000.50')
    expect(wrapper.attributes('data-settled')).toBe('true')
    expect(wrapper.attributes('aria-label')).toBe('¥128000.50')
    expect(rafSpy).not.toHaveBeenCalled()
  })

  it('开启动画时逐帧计数，过程中间值非跳变并最终收敛到终值', async () => {
    const wrapper = mount(SpringNumber, {
      props: {
        target: 100,
        format: (value: number) => `${value.toFixed(0)}`,
        formatKey: 'count',
      },
    })
    wrappers.push(wrapper)

    expect(wrapper.text()).toBe('0')
    expect(wrapper.attributes('data-settled')).toBe('false')
    expect(wrapper.attributes('data-animating')).toBe('true')
    expect(wrapper.attributes('aria-label')).toBe('100')
    expect(frames.size).toBe(1)

    runNextFrame(16)
    await nextTick()
    const firstFrameValue = Number(wrapper.text())
    expect(firstFrameValue).toBeGreaterThan(0)
    expect(firstFrameValue).toBeLessThan(100)
    expect(wrapper.attributes('data-settled')).toBe('false')

    const result = await settleFrames(wrapper, 32.67)
    const totalFrames = result.frames + 1
    expect(totalFrames).toBeGreaterThan(10)
    expect(totalFrames).toBeLessThan(180)
    expect(wrapper.attributes('data-settled')).toBe('true')
    expect(wrapper.attributes('data-animating')).toBe('false')
    expect(wrapper.text()).toBe('100')
    expect(frames.size).toBe(0)
  })

  it('单位（formatKey）变化时从 0 重新计数，不沿用旧单位数值', async () => {
    const wrapper = mount(SpringNumber, {
      props: {
        target: 1.5,
        formatKey: 'hours',
        format: (value: number) => `${value.toFixed(2)} 小时`,
      },
    })
    wrappers.push(wrapper)

    const settled = await settleFrames(wrapper)
    expect(settled.frames).toBeGreaterThan(0)
    expect(wrapper.text()).toBe('1.50 小时')
    expect(wrapper.attributes('data-settled')).toBe('true')

    await wrapper.setProps({
      target: 150,
      formatKey: 'minutes',
      format: (value: number) => `${Math.round(Math.max(0, value))} 分钟`,
    })
    await nextTick()

    expect(wrapper.text()).toBe('0 分钟')
    expect(wrapper.attributes('data-settled')).toBe('false')
    expect(wrapper.attributes('aria-label')).toBe('150 分钟')
    expect(frames.size).toBe(1)

    const nextSettled = await settleFrames(wrapper)
    expect(nextSettled.frames).toBeGreaterThan(10)
    expect(wrapper.text()).toBe('150 分钟')
    expect(wrapper.attributes('data-settled')).toBe('true')
  })

  it('同单位目标更新时从当前显示值继续，不回到 0', async () => {
    const wrapper = mount(SpringNumber, {
      props: {
        target: 100,
        formatKey: 'percent',
        format: (value: number) => `${value.toFixed(0)}%`,
      },
    })
    wrappers.push(wrapper)

    runNextFrame(16)
    await nextTick()
    const beforeUpdate = Number(wrapper.text().replace('%', ''))
    expect(beforeUpdate).toBeGreaterThan(0)
    expect(beforeUpdate).toBeLessThan(100)

    await wrapper.setProps({ target: 200 })
    await nextTick()
    const afterUpdate = Number(wrapper.text().replace('%', ''))
    expect(afterUpdate).toBeCloseTo(beforeUpdate, 5)
    expect(wrapper.attributes('data-settled')).toBe('false')

    await settleFrames(wrapper, 32.67, 400)
    expect(wrapper.text()).toBe('200%')
    expect(wrapper.attributes('data-settled')).toBe('true')
  })

  it('动画进行中切换为 reduced-motion 会立即吸附并取消帧请求', async () => {
    const wrapper = mount(SpringNumber, {
      props: {
        target: 80,
        format: (value: number) => `${value.toFixed(0)}`,
        animated: true,
      },
    })
    wrappers.push(wrapper)

    expect(frames.size).toBe(1)
    const pendingId = [...frames.keys()][0]
    await wrapper.setProps({ animated: false })
    await nextTick()

    expect(cafSpy).toHaveBeenCalledWith(pendingId)
    expect(frames.size).toBe(0)
    expect(wrapper.text()).toBe('80')
    expect(wrapper.attributes('data-settled')).toBe('true')
  })

  it('卸载时取消未完成的动画帧', () => {
    const wrapper = mount(SpringNumber, {
      props: { target: 50, format: (value: number) => `${value.toFixed(0)}` },
    })
    const pendingId = [...frames.keys()][0]
    expect(pendingId).toBeDefined()
    wrapper.unmount()

    expect(cafSpy).toHaveBeenCalledWith(pendingId)
    expect(frames.size).toBe(0)
  })
})