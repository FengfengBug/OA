// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'

const motionMock = vi.hoisted(() => ({
  reduced: { value: false },
  motionValues: [] as Array<{ value: number }>,
}))

vi.mock('motion-v', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    motion: {
      button: defineComponent({
        name: 'MotionButtonStub',
        inheritAttrs: false,
        props: {
          whilePress: { type: null, default: undefined },
          transition: { type: null, default: undefined },
        },
        setup(_props, { attrs, slots }) {
          return () => h('button', { ...attrs, 'data-motion-button': 'true' }, slots.default?.())
        },
      }),
    },
    useReducedMotion: () => motionMock.reduced,
    useMotionValue: (initial: number) => {
      const state = { value: initial }
      motionMock.motionValues.push(state)
      return {
        get: () => state.value,
        set: (value: number) => {
          state.value = value
        },
      }
    },
    useSpring: (source: { get: () => number }) => ({
      get: () => source.get(),
    }),
  }
})

import MagneticButton from '../MagneticButton.vue'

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

function stubRect(element: Element, width = 100, height = 50) {
  vi.spyOn(element, 'getBoundingClientRect').mockReturnValue({
    left: 0,
    top: 0,
    width,
    height,
    right: width,
    bottom: height,
    x: 0,
    y: 0,
    toJSON: () => ({}),
  } as DOMRect)
}

beforeEach(() => {
  motionMock.reduced.value = false
  motionMock.motionValues.length = 0
})

describe('MagneticButton', () => {
  it('renders a default primary md button with slot content', () => {
    const wrapper = mount(MagneticButton, {
      slots: { default: '保存' },
      attrs: { 'data-testid': 'save-btn' },
    })

    const button = wrapper.find('button')
    expect(button.exists()).toBe(true)
    expect(button.attributes('type')).toBe('button')
    expect(button.attributes('disabled')).toBeUndefined()
    expect(button.attributes('aria-busy')).toBeUndefined()
    expect(button.classes()).toEqual(
      expect.arrayContaining(['magnetic-button--primary', 'magnetic-button--md']),
    )
    expect(button.attributes('data-testid')).toBe('save-btn')
    expect(button.text()).toContain('保存')
    expect(wrapper.find('.magnetic-button__spinner').exists()).toBe(false)
  })

  it('reflects type, size, block, icon-only and loading states', () => {
    const wrapper = mount(MagneticButton, {
      props: {
        type: 'submit',
        variant: 'danger',
        size: 'lg',
        block: true,
        iconOnly: true,
        loading: true,
      },
      slots: { default: '提交' },
    })

    const button = wrapper.find('button')
    expect(button.attributes('type')).toBe('submit')
    expect(button.attributes('disabled')).toBeDefined()
    expect(button.attributes('aria-busy')).toBe('true')
    expect(button.classes()).toEqual(
      expect.arrayContaining([
        'magnetic-button--danger',
        'magnetic-button--lg',
        'is-block',
        'is-icon-only',
        'is-loading',
      ]),
    )
    expect(wrapper.find('.magnetic-button__spinner').exists()).toBe(true)
  })

  it('tracks pointer movement and resets on pointer leave', async () => {
    const wrapper = mount(MagneticButton, { slots: { default: '按钮' } })
    const button = wrapper.find('button')
    stubRect(button.element)
    const [xState, yState] = motionMock.motionValues
    expect(xState?.value).toBe(0)
    expect(yState?.value).toBe(0)

    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 75, clientY: 25 }))
    expect(xState?.value).toBe(3)
    expect(yState?.value).toBe(0)

    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 50, clientY: 50 }))
    expect(xState?.value).toBe(0)
    expect(yState?.value).toBe(6)

    await button.trigger('pointerleave')
    expect(xState?.value).toBe(0)
    expect(yState?.value).toBe(0)
  })

  it('ignores tracking for touch pointers, reduced motion and disabled buttons', async () => {
    const wrapper = mount(MagneticButton, { slots: { default: '按钮' } })
    const button = wrapper.find('button')
    stubRect(button.element)
    const [xState] = motionMock.motionValues

    button.element.dispatchEvent(
      pointerEvent('pointermove', { clientX: 90, clientY: 25, pointerType: 'touch' }),
    )
    expect(xState?.value).toBe(0)

    motionMock.reduced.value = true
    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 90, clientY: 25 }))
    expect(xState?.value).toBe(0)
  })

  it('does not track when disabled or magnetic is false, and resets when loading starts', async () => {
    const wrapper = mount(MagneticButton, { props: { disabled: true } })
    const button = wrapper.find('button')
    stubRect(button.element)
    const [xState] = motionMock.motionValues
    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 90, clientY: 25 }))
    expect(xState?.value).toBe(0)

    await wrapper.setProps({ disabled: false, magnetic: false })
    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 90, clientY: 25 }))
    expect(xState?.value).toBe(0)

    await wrapper.setProps({ magnetic: true })
    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 90, clientY: 25 }))
    expect(xState?.value).toBeCloseTo(4.8)

    await wrapper.setProps({ loading: true })
    expect(xState?.value).toBe(0)
  })

  it('skips tracking when the button has no measurable layout', () => {
    const wrapper = mount(MagneticButton)
    const button = wrapper.find('button')
    stubRect(button.element, 0, 0)
    const [xState] = motionMock.motionValues

    button.element.dispatchEvent(pointerEvent('pointermove', { clientX: 90, clientY: 25 }))
    expect(xState?.value).toBe(0)
  })
})