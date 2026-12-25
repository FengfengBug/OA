// @vitest-environment happy-dom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import GlassSurface from '../GlassSurface.vue'

function pointerEvent(
  type: string,
  init: { clientX?: number; clientY?: number; pointerType?: string } = {},
): Event {
  const event = new Event(type, { bubbles: true, cancelable: true })
  Object.assign(event, {
    pointerType: init.pointerType ?? 'mouse',
    clientX: init.clientX ?? 0,
    clientY: init.clientY ?? 0,
  })
  return event
}

function stubMatchMedia(matches: boolean) {
  vi.stubGlobal(
    'matchMedia',
    vi.fn().mockReturnValue({
      matches,
      media: '(prefers-reduced-motion: reduce)',
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
    }),
  )
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('GlassSurface', () => {
  it('renders slot content with default surface classes', () => {
    const wrapper = mount(GlassSurface, {
      slots: { default: '<span>玻璃内容</span>' },
    })

    const root = wrapper.find('div.glass-surface')
    expect(root.exists()).toBe(true)
    expect(root.classes()).toEqual(
      expect.arrayContaining([
        'glass-surface--regular',
        'glass-surface--radius-card',
        'glass-surface--padding-none',
      ]),
    )
    expect(root.classes()).not.toContain('is-interactive')
    expect(root.classes()).not.toContain('has-glow')
    expect(root.classes()).not.toContain('is-no-blur')
    expect(wrapper.find('.glass-surface__glow').exists()).toBe(false)
    expect(root.text()).toContain('玻璃内容')
  })

  it('supports custom tag, variant, radius, padding, interactive and blur flags', () => {
    const wrapper = mount(GlassSurface, {
      props: {
        as: 'section',
        variant: 'strong',
        radius: 'pill',
        padding: 'md',
        interactive: true,
        blur: false,
      },
      attrs: { 'aria-label': '筛选区' },
      slots: { default: '内容' },
    })

    const root = wrapper.find('section.glass-surface')
    expect(root.exists()).toBe(true)
    expect(root.attributes('aria-label')).toBe('筛选区')
    expect(root.classes()).toEqual(
      expect.arrayContaining([
        'glass-surface--strong',
        'glass-surface--radius-pill',
        'glass-surface--padding-md',
        'is-interactive',
        'is-no-blur',
      ]),
    )
  })

  it('adds a decorative glow layer and tracks pointer position when glow is enabled', async () => {
    stubMatchMedia(false)
    const wrapper = mount(GlassSurface, {
      props: { glow: true },
      attrs: { class: 'custom-surface' },
    })
    const root = wrapper.find('.glass-surface')
    const rootEl = root.element as HTMLElement
    expect(wrapper.find('.glass-surface__glow').attributes('aria-hidden')).toBe('true')
    expect(root.classes()).toContain('custom-surface')

    vi.spyOn(rootEl, 'getBoundingClientRect').mockReturnValue({
      left: 10,
      top: 20,
      width: 200,
      height: 100,
      right: 210,
      bottom: 120,
      x: 10,
      y: 20,
      toJSON: () => ({}),
    } as DOMRect)

    await root.trigger('pointermove')
    rootEl.dispatchEvent(pointerEvent('pointermove', { clientX: 60, clientY: 70 }))

    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('50px')
    expect(rootEl.style.getPropertyValue('--pointer-y')).toBe('50px')

    await root.trigger('pointerleave')
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('')
    expect(rootEl.style.getPropertyValue('--pointer-y')).toBe('')
  })

  it('ignores touch pointers and reduced-motion preference for glow tracking', async () => {
    stubMatchMedia(true)
    const wrapper = mount(GlassSurface, { props: { glow: true } })
    const root = wrapper.find('.glass-surface')
    const rootEl = root.element as HTMLElement
    vi.spyOn(rootEl, 'getBoundingClientRect').mockReturnValue({
      left: 0,
      top: 0,
      width: 100,
      height: 100,
      right: 100,
      bottom: 100,
      x: 0,
      y: 0,
      toJSON: () => ({}),
    } as DOMRect)

    rootEl.dispatchEvent(pointerEvent('pointermove', { clientX: 25, clientY: 25 }))
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('')

    stubMatchMedia(false)
    rootEl.dispatchEvent(
      pointerEvent('pointermove', { clientX: 25, clientY: 25, pointerType: 'touch' }),
    )
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('')

    rootEl.dispatchEvent(pointerEvent('pointermove', { clientX: 25, clientY: 25 }))
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('25px')

    rootEl.dispatchEvent(pointerEvent('pointercancel'))
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('')
  })

  it('does not attach tracking behavior when glow is disabled', async () => {
    stubMatchMedia(false)
    const wrapper = mount(GlassSurface)
    const root = wrapper.find('.glass-surface')
    const rootEl = root.element as HTMLElement
    vi.spyOn(rootEl, 'getBoundingClientRect').mockReturnValue({
      left: 0,
      top: 0,
      width: 100,
      height: 100,
      right: 100,
      bottom: 100,
      x: 0,
      y: 0,
      toJSON: () => ({}),
    } as DOMRect)

    rootEl.dispatchEvent(pointerEvent('pointermove', { clientX: 40, clientY: 30 }))
    expect(rootEl.style.getPropertyValue('--pointer-x')).toBe('')
  })
})