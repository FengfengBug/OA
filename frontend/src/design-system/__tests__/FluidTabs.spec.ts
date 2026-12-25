// @vitest-environment happy-dom
import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'

vi.mock('reka-ui', async () => {
  const { computed } = await import('vue')
  return {
    TabsRoot: defineComponent({
      name: 'TabsRootStub',
      props: {
        modelValue: { type: String, default: undefined },
        defaultValue: { type: String, default: undefined },
      },
      emits: ['update:modelValue'],
      setup(props, { slots }) {
        return () =>
          h(
            'div',
            {
              class: 'tabs-root-stub',
              'data-model': props.modelValue,
              'data-default': props.defaultValue,
            },
            slots.default?.(),
          )
      },
    }),
    TabsList: defineComponent({
      name: 'TabsListStub',
      props: { ariaLabel: { type: String, default: undefined } },
      setup(props, { slots }) {
        return () => h('div', { class: 'tabs-list-stub', 'aria-label': props.ariaLabel }, slots.default?.())
      },
    }),
    TabsIndicator: defineComponent({
      name: 'TabsIndicatorStub',
      setup() {
        return () => h('span', { class: 'tabs-indicator-stub' })
      },
    }),
    TabsTrigger: defineComponent({
      name: 'TabsTriggerStub',
      props: {
        value: { type: String, required: true },
        disabled: { type: Boolean, default: false },
      },
      setup(props, { slots }) {
        return () =>
          h(
            'button',
            {
              type: 'button',
              class: 'tabs-trigger-stub',
              'data-value': props.value,
              disabled: props.disabled,
            },
            slots.default?.(),
          )
      },
    }),
    TabsContent: defineComponent({
      name: 'TabsContentStub',
      props: {
        value: { type: String, required: true },
      },
      setup(props, { slots }) {
        const item = computed(() => ({ value: props.value }))
        return () =>
          h('div', { class: 'tabs-content-stub', 'data-value': props.value }, slots.default?.({ item: item.value }))
      },
    }),
  }
})

import FluidTabs from '../FluidTabs.vue'
import type { FluidTabItem } from '../tabs'

const items = [
  { value: 'todo', label: '待办审批', badge: 3 },
  { value: 'done', label: '已办审批', disabled: true },
  { value: 'cc', label: '抄送给我', badge: 0 },
]

describe('FluidTabs', () => {
  it('renders all triggers, badges and default active value', () => {
    const wrapper = mount(FluidTabs, {
      props: { items, ariaLabel: '审批视图' },
      slots: {
        'panel-todo': '<p>待办内容</p>',
        'panel-done': '<p>已办内容</p>',
        'panel-cc': '<p>抄送内容</p>',
      },
    })

    const root = wrapper.find('.tabs-root-stub')
    expect(root.attributes('data-default')).toBe('todo')
    expect(root.classes()).toEqual(
      expect.arrayContaining(['fluid-tabs', 'fluid-tabs--md']),
    )

    const list = wrapper.find('.tabs-list-stub')
    expect(list.attributes('aria-label')).toBe('审批视图')
    const triggers = wrapper.findAll('.tabs-trigger-stub')
    expect(triggers.map((trigger) => trigger.attributes('data-value'))).toEqual([
      'todo',
      'done',
      'cc',
    ])
    expect(triggers[0]?.text()).toContain('待办审批')
    expect(triggers[0]?.find('.fluid-tabs__badge').text()).toBe('3')
    expect(triggers[1]?.attributes('disabled')).toBeDefined()
    // 0 也是有效角标，只有 undefined / 空串才隐藏
    expect(triggers[2]?.find('.fluid-tabs__badge').text()).toBe('0')
    expect(wrapper.find('.tabs-indicator-stub').exists()).toBe(true)
    expect(wrapper.text()).toContain('待办内容')
    expect(wrapper.text()).toContain('已办内容')
  })

  it('forwards model value, stretch and size modifiers', () => {
    const wrapper = mount(FluidTabs, {
      props: {
        items,
        modelValue: 'cc',
        stretch: true,
        size: 'sm',
      },
    })

    const root = wrapper.find('.tabs-root-stub')
    expect(root.attributes('data-model')).toBe('cc')
    expect(root.classes()).toContain('fluid-tabs--sm')
    expect(root.classes()).toContain('is-stretch')
    expect(wrapper.find('.tabs-list-stub').classes()).toContain('is-stretch')
    expect(wrapper.find('.tabs-trigger-stub').attributes('disabled')).toBeUndefined()
  })

  it('emits update:modelValue when the tabs root reports a selection', async () => {
    const wrapper = mount(FluidTabs, {
      props: { items, modelValue: 'todo' },
    })

    const root = wrapper.findComponent({ name: 'TabsRootStub' })
    root.vm.$emit('update:modelValue', 'done')
    root.vm.$emit('update:modelValue', 7)

    expect(wrapper.emitted('update:modelValue')).toEqual([['done'], ['7']])
  })

  it('passes item metadata to named panel slots', () => {
    const wrapper = mount(FluidTabs, {
      props: { items },
      slots: {
        'panel-todo': (slotProps: { item: FluidTabItem }) =>
          h('span', { class: 'slot-value' }, `${slotProps.item.value}:${slotProps.item.label}`),
      },
    })

    const contents = wrapper.findAll('.tabs-content-stub')
    expect(contents).toHaveLength(3)
    expect(wrapper.find('.slot-value').text()).toBe('todo:待办审批')
  })
})