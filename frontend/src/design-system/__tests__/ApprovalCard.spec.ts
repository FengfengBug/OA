// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent } from 'vue'
import ApprovalCard from '../ApprovalCard.vue'

const GlassSurfaceStub = defineComponent({
  name: 'GlassSurface',
  inheritAttrs: false,
  props: {
    variant: { type: String, default: 'regular' },
    radius: { type: String, default: 'card' },
    padding: { type: String, default: 'none' },
    blur: { type: Boolean, default: true },
    interactive: Boolean,
    glow: Boolean,
  },
  emits: ['click', 'keydown'],
  template: `
    <div
      class="glass-stub"
      :data-variant="variant"
      :data-radius="radius"
      :data-padding="padding"
      :data-blur="String(blur)"
      :data-interactive="String(interactive)"
      :data-glow="String(glow)"
      :tabindex="$attrs.tabindex"
      :role="$attrs.role"
      @click="$emit('click', $event)"
      @keydown="$emit('keydown', $event)"
    ><slot /></div>
  `,
})

const MagneticButtonStub = defineComponent({
  name: 'MagneticButton',
  inheritAttrs: false,
  props: {
    variant: { type: String, default: 'primary' },
    size: { type: String, default: 'md' },
    magnetic: { type: Boolean, default: true },
  },
  emits: ['click'],
  template:
    '<button type="button" v-bind="$attrs" :data-variant="variant" :data-magnetic="String(magnetic)" @click.stop="$emit(\'click\', $event)"><slot /></button>',
})

function mountCard(props: Record<string, unknown> = {}, slots: Record<string, string> = {}) {
  return mount(ApprovalCard, {
    props: {
      id: 'AP-2026-001',
      title: '差旅报销申请',
      applicant: '谢雨峰',
      department: '人工智能学院',
      type: '费用报销',
      amount: 1280.5,
      summary: '武汉至北京出差交通与住宿费用',
      submittedAt: '2026-12-25 09:30',
      status: 'pending',
      priority: 'urgent',
      tags: ['差旅', '教学'],
      ...props,
    },
    slots,
    global: {
      stubs: {
        GlassSurface: GlassSurfaceStub,
        MagneticButton: MagneticButtonStub,
      },
    },
  })
}

describe('ApprovalCard', () => {
  it('renders approval summary, badges, formatted amount and tags', () => {
    const wrapper = mountCard()
    const text = wrapper.text()

    expect(text).toContain('谢雨峰')
    expect(text).toContain('人工智能学院')
    expect(text).toContain('2026-12-25 09:30')
    expect(text).toContain('待审批')
    expect(text).toContain('加急')
    expect(text).toContain('差旅报销申请')
    expect(text).toContain('费用报销')
    expect(text).toContain('武汉至北京出差交通与住宿费用')
    expect(text).toContain('¥ 1,280.5')
    expect(text).toContain('编号 AP-2026-001')
    expect(wrapper.findAll('.approval-card__tag').map((tag) => tag.text())).toEqual([
      '差旅',
      '教学',
    ])

    const surface = wrapper.find('.glass-stub')
    expect(surface.attributes('data-variant')).toBe('strong')
    expect(surface.attributes('data-radius')).toBe('card')
    expect(surface.attributes('data-padding')).toBe('md')
    expect(surface.attributes('data-blur')).toBe('true')
    expect(surface.attributes('data-interactive')).toBe('false')
    expect(surface.attributes('data-glow')).toBe('false')
  })

  it('emits status and action events when approve or reject is clicked', async () => {
    const wrapper = mountCard()
    const buttons = wrapper.findAll('button')
    const reject = buttons.find((button) => button.text().includes('驳回'))
    const approve = buttons.find((button) => button.text().includes('批准'))
    expect(reject?.exists()).toBe(true)
    expect(approve?.exists()).toBe(true)

    await reject!.trigger('click')
    expect(wrapper.emitted('update:status')?.[0]).toEqual(['rejected'])
    expect(wrapper.emitted('action')?.[0]?.[0]).toBe('reject')
    expect(wrapper.emitted('action')?.[0]?.[1]).toMatchObject({
      id: 'AP-2026-001',
      title: '差旅报销申请',
    })

    await approve!.trigger('click')
    expect(wrapper.emitted('update:status')?.[1]).toEqual(['approved'])
    expect(wrapper.emitted('action')?.[1]?.[0]).toBe('approve')
  })

  it('shows withdraw action for approved cards and hides actions for non-pending statuses', async () => {
    const approved = mountCard({ status: 'approved', priority: 'normal' })
    const withdraw = approved.findAll('button').find((button) => button.text().includes('撤回'))
    expect(withdraw?.exists()).toBe(true)
    await withdraw!.trigger('click')
    expect(approved.emitted('action')?.[0]?.[0]).toBe('withdraw')
    expect(approved.emitted('update:status')?.[0]).toEqual(['withdrawn'])

    const rejected = mountCard({ status: 'rejected' })
    expect(rejected.findAll('button')).toHaveLength(0)
    expect(rejected.find('.approval-card__footer').exists()).toBe(true)
  })

  it('supports custom actions slot, avatar override and hiding footer', () => {
    const withSlot = mountCard(
      { status: 'pending', priority: 'normal', avatarText: '周组长' },
      { actions: '<button class="custom-action">转交</button>' },
    )
    expect(withSlot.find('.approval-card__avatar').text()).toBe('周组')
    expect(withSlot.find('.custom-action').exists()).toBe(true)
    expect(withSlot.text()).not.toContain('批准')

    const noFooter = mountCard({ id: '', showActions: false })
    expect(noFooter.find('.approval-card__footer').exists()).toBe(false)
    expect(noFooter.find('.approval-card__avatar').text()).toBe('谢')
  })

  it('keeps clickable selection as a pointer convenience without nesting interactive controls', async () => {
    const clickable = mountCard({ clickable: true, status: 'approved', priority: 'normal' })
    const surface = clickable.find('.glass-stub')
    expect(surface.attributes('role')).toBeUndefined()
    expect(surface.attributes('tabindex')).toBeUndefined()
    expect(surface.attributes('data-interactive')).toBe('true')
    expect(surface.attributes('data-glow')).toBe('true')

    await surface.trigger('click')
    expect(clickable.emitted('select')).toHaveLength(1)
    expect(clickable.emitted('select')?.[0]?.[0]).toMatchObject({ id: 'AP-2026-001' })

    const selectButton = clickable
      .findAll('button')
      .find((button) => button.text().trim() === '选择')
    expect(selectButton?.exists()).toBe(true)
    expect(selectButton?.attributes('aria-label')).toBe('选择 差旅报销申请')
    await selectButton!.trigger('click')
    expect(clickable.emitted('select')).toHaveLength(2)

    const withdrawButton = clickable
      .findAll('button')
      .find((button) => button.text().includes('撤回'))
    await withdrawButton!.trigger('click')
    expect(clickable.emitted('select')).toHaveLength(2)
    expect(clickable.emitted('action')?.[0]?.[0]).toBe('withdraw')

    const staticCard = mountCard({ clickable: false })
    const staticSurface = staticCard.find('.glass-stub')
    expect(staticSurface.attributes('role')).toBeUndefined()
    expect(staticCard.findAll('button').some((button) => button.text().trim() === '选择')).toBe(false)
    await staticSurface.trigger('click')
    expect(staticCard.emitted('select')).toBeUndefined()
  })
})