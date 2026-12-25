// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'

vi.mock('motion-v', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    motion: {
      div: defineComponent({
        name: 'MotionDivStub',
        inheritAttrs: false,
        props: {
          initial: { type: null, default: undefined },
          animate: { type: null, default: undefined },
          exit: { type: null, default: undefined },
          transition: { type: null, default: undefined },
          layout: { type: null, default: undefined },
        },
        setup(_props, { attrs, slots }) {
          return () => h('div', { ...attrs, 'data-toast-id': attrs['data-toast-id'] }, slots.default?.())
        },
      }),
    },
    AnimatePresence: defineComponent({
      name: 'AnimatePresenceStub',
      setup(_props, { slots }) {
        return () => h('div', { class: 'animate-presence-stub' }, slots.default?.())
      },
    }),
    useReducedMotion: () => ({ value: true }),
  }
})

import ToastIsland from '../ToastIsland.vue'
import { useToast } from '../toast'

const { push, clear } = useToast()
const wrappers: VueWrapper[] = []

async function flush() {
  await nextTick()
  await flushPromises()
  await nextTick()
}

function mountIsland(props: Record<string, unknown> = {}) {
  const wrapper = mount(ToastIsland, {
    attachTo: document.body,
    props,
  })
  wrappers.push(wrapper)
  return wrapper
}

function island(): HTMLElement | null {
  return document.body.querySelector<HTMLElement>('[data-testid="toast-island"]')
}

beforeEach(() => {
  clear()
})

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  clear()
  vi.useRealTimers()
})

describe('ToastIsland', () => {
  it('renders the first toast with details expanded and supports manual dismiss', async () => {
    push({
      id: 't-1',
      title: '审批已通过',
      description: '你的报销申请已完成审批',
      tone: 'success',
      duration: 0,
    })
    mountIsland()
    await flush()

    const root = island()
    expect(root).not.toBeNull()
    expect(root?.textContent).toContain('审批已通过')
    expect(root?.textContent).toContain('你的报销申请已完成审批')
    expect(root?.querySelector('[role="status"]')).not.toBeNull()
    expect(root?.querySelector('[role="status"]')?.getAttribute('aria-atomic')).toBe('true')
    expect(root?.classList.contains('toast-island')).toBe(true)
    expect(root?.classList.contains('is-expanded')).toBe(true)
    const toggle = root?.querySelector<HTMLButtonElement>('.toast-island__toggle')
    const details = root?.querySelector<HTMLElement>('.toast-island__details')
    expect(toggle?.getAttribute('aria-expanded')).toBe('true')
    expect(toggle?.getAttribute('aria-controls')).toBe(details?.id)
    expect(details?.id).toBe('toast-details-t-1')

    root?.querySelector<HTMLButtonElement>('button[aria-label="关闭通知"]')?.click()
    await flush()
    expect(island()).toBeNull()
  })

  it('queues additional toasts and promotes the next one after dismiss', async () => {
    push({ id: 't-1', title: '第一条通知', tone: 'info', duration: 0 })
    push({ id: 't-2', title: '第二条通知', tone: 'danger', duration: 0 })
    mountIsland()
    await flush()

    let root = island()
    expect(root?.textContent).toContain('第一条通知')
    expect(root?.textContent).toContain('+1')
    expect(root?.querySelector('.toast-island__queue')?.getAttribute('aria-label')).toBe(
      '还有 1 条待展示通知',
    )
    expect(root?.querySelector('[role="status"]')).not.toBeNull()

    root?.querySelector<HTMLButtonElement>('button[aria-label="关闭通知"]')?.click()
    await flush()

    root = island()
    expect(root?.textContent).toContain('第二条通知')
    expect(root?.textContent).not.toContain('+1')
    expect(root?.querySelector('[role="alert"]')).not.toBeNull()
    expect(root?.querySelector('[role="alert"]')?.getAttribute('aria-live')).toBe('assertive')
  })

  it('runs and dismisses a toast action when clicked', async () => {
    const onAction = vi.fn()
    push({
      id: 'action-toast',
      title: '收到新的待办',
      actionLabel: '查看详情',
      onAction,
      duration: 0,
    })
    mountIsland()
    await flush()

    const actionButton = island()?.querySelector<HTMLButtonElement>('.toast-island__action')
    expect(actionButton?.textContent).toContain('查看详情')
    actionButton?.click()
    await flush()

    expect(onAction).toHaveBeenCalledTimes(1)
    expect(island()).toBeNull()
  })

  it('auto-dismisses after the configured duration and pauses on hover', async () => {
    vi.useFakeTimers()
    push({ id: 'auto-close', title: '自动关闭通知', tone: 'warning', duration: 1000 })
    mountIsland()
    await flush()

    const root = island()
    root?.dispatchEvent(new Event('pointerenter'))
    vi.advanceTimersByTime(1500)
    await flush()
    expect(island()).not.toBeNull()

    root?.dispatchEvent(new Event('pointerleave'))
    vi.advanceTimersByTime(1000)
    await flush()
    expect(island()).toBeNull()
  })
})