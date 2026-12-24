// @vitest-environment happy-dom
import { defineComponent, nextTick } from 'vue'
import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import type { TodoTaskItem } from '@/api/workflow'
import ApprovalBatchTable from '../ApprovalBatchTable.vue'
import { makeTodo } from './fixtures'

const MagneticButtonStub = defineComponent({
  inheritAttrs: false,
  props: {
    disabled: Boolean,
    loading: Boolean,
  },
  emits: ['click'],
  template:
    '<button type="button" v-bind="$attrs" :disabled="disabled || loading" @click="$emit(\'click\')"><slot /></button>',
})

function mountTable(overrides: {
  items?: TodoTaskItem[]
  selectedIds?: string[]
  expandedTaskId?: string | null
  activeIndex?: number
  selectable?: boolean
} = {}) {
  return mount(ApprovalBatchTable, {
    props: {
      items: [makeTodo({ taskId: 't1' }), makeTodo({ taskId: 't2', businessKey: 'LV-002' })],
      selectedIds: [],
      expandedTaskId: null,
      activeIndex: 0,
      ...overrides,
    },
    global: {
      stubs: { MagneticButton: MagneticButtonStub },
    },
  })
}

describe('ApprovalBatchTable', () => {
  it('渲染任务行、标记与到达时间', () => {
    const wrapper = mountTable({
      items: [
        makeTodo({
          taskId: 't1',
          urgeCount: 2,
          addSignTask: true,
          pendingUserIds: ['u1'],
          delegationState: 'PENDING',
          suspended: true,
        }),
      ],
    })
    const text = wrapper.text()
    expect(text).toContain('请假审批流程')
    expect(text).toContain('部门负责人审批')
    expect(text).toContain('LV-2026-t1')
    expect(text).toContain('张三')
    expect(text).toContain('催办 ×2')
    expect(text).toContain('加签待 1 人')
    expect(text).toContain('委派处理中')
    expect(text).toContain('流程已挂起')
    expect(wrapper.findAll('tbody tr')).toHaveLength(1)
  })

  it('单选、全选与半选 indeterminate 状态由父级选中列表驱动', async () => {
    const wrapper = mountTable()
    const header = wrapper.find('[data-testid="batch-select-all"]')
    expect((header.element as HTMLInputElement).indeterminate).toBe(false)

    await wrapper.find('[data-testid="batch-row-check-t2"]').setValue(true)
    expect(wrapper.emitted('update:selectedIds')?.at(-1)).toEqual([['t2']])

    await wrapper.setProps({ selectedIds: ['t2'] })
    await nextTick()
    expect((header.element as HTMLInputElement).indeterminate).toBe(true)
    expect((header.element as HTMLInputElement).checked).toBe(false)

    await header.setValue(true)
    expect(wrapper.emitted('update:selectedIds')?.at(-1)).toEqual([['t1', 't2']])

    await wrapper.setProps({ selectedIds: ['t1', 't2'] })
    await nextTick()
    expect((header.element as HTMLInputElement).indeterminate).toBe(false)
    expect((header.element as HTMLInputElement).checked).toBe(true)

    await header.setValue(false)
    expect(wrapper.emitted('update:selectedIds')?.at(-1)).toEqual([[]])
  })

  it('无批量权限时禁用所有选择框且不触发选择事件', async () => {
    const wrapper = mountTable({ selectable: false })
    const header = wrapper.find('[data-testid="batch-select-all"]')
    const rowCheck = wrapper.find('[data-testid="batch-row-check-t1"]')
    expect((header.element as HTMLInputElement).disabled).toBe(true)
    expect((rowCheck.element as HTMLInputElement).disabled).toBe(true)
    await rowCheck.setValue(true)
    await header.setValue(true)
    expect(wrapper.emitted('update:selectedIds')).toBeUndefined()
  })

  it('点击详情按钮或行主体触发激活与展开事件，且按钮点击不重复触发', async () => {
    const wrapper = mountTable()
    const rows = wrapper.findAll('tbody tr')
    expect(rows).toHaveLength(2)

    await rows[0]!.find('[data-testid="row-details-toggle"]').trigger('click')
    expect(wrapper.emitted('update:activeIndex')?.at(-1)).toEqual([0])
    expect(wrapper.emitted('toggle-details')?.at(-1)).toEqual(['t1'])
    expect(wrapper.emitted('toggle-details')).toHaveLength(1)

    await rows[1]!.find('td:nth-child(2)').trigger('click')
    expect(wrapper.emitted('update:activeIndex')?.at(-1)).toEqual([1])
    expect(wrapper.emitted('toggle-details')?.at(-1)).toEqual(['t2'])
  })

  it('展开后渲染详情行并保持 aria-expanded / aria-controls 关联', async () => {
    const wrapper = mountTable({ expandedTaskId: 't1' })
    const toggle = wrapper.find('[data-testid="row-details-toggle"]')
    expect(toggle.attributes('aria-expanded')).toBe('true')
    expect(toggle.attributes('aria-controls')).toBe('approval-row-details-t1')
    const detailsRow = wrapper.find('#approval-row-details-t1')
    expect(detailsRow.exists()).toBe(true)
    expect(detailsRow.find('[data-testid="approval-details-t1"]').exists()).toBe(true)
    expect(detailsRow.text()).toContain('部门负责人审批')
    expect(detailsRow.text()).toContain('任务 ID')
  })
})