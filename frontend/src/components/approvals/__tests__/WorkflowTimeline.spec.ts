// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import type { TransitionRecord } from '@/api/workflow'
import { formatDateTime } from '../approval-presenter'
import WorkflowTimeline from '../WorkflowTimeline.vue'
import { makeTransition } from './fixtures'

function mountTimeline(records: TransitionRecord[]) {
  return mount(WorkflowTimeline, { props: { records } })
}

describe('WorkflowTimeline', () => {
  it('按顺序渲染流转记录：动作/结果标签、节点序号、操作人与目标、意见及时间', () => {
    const records: TransitionRecord[] = [
      makeTransition({
        sequence: 1,
        recordId: 9001,
        action: 'START',
        resultStatus: 'RUNNING',
        nodeId: 'start',
        nodeName: '提交请假申请',
        operatorId: '16001',
        occurredAt: '2026-12-24T02:00:00Z',
      }),
      makeTransition({
        sequence: 2,
        recordId: 9002,
        action: 'APPROVE',
        resultStatus: 'APPROVED',
        nodeId: 'deptApprove',
        nodeName: '部门负责人审批',
        operatorId: '16002',
        comment: '同意，资料齐全。',
        occurredAt: '2026-12-24T02:05:30Z',
      }),
      makeTransition({
        sequence: 3,
        recordId: 9003,
        action: 'TRANSFER',
        resultStatus: 'TRANSFERRED',
        nodeName: '财务复核',
        operatorId: '16002',
        targetUserId: '16003',
        comment: '请协助处理',
        occurredAt: '2026-12-24T02:06:00Z',
      }),
      makeTransition({
        sequence: 4,
        recordId: 9004,
        action: 'REJECT',
        resultStatus: 'REJECTED_TO_NODE',
        nodeId: 'gmApprove',
        nodeName: '总经理审批',
        operatorId: '16003',
        targetNode: 'deptApprove',
        targetNodeName: '部门负责人审批',
        comment: '请补充材料后重新提交',
        occurredAt: '2026-12-24T02:10:00Z',
      }),
      makeTransition({
        sequence: 5,
        recordId: 9005,
        action: 'ADD_SIGN',
        resultStatus: 'SIGN_PENDING',
        nodeName: '部门负责人审批',
        operatorId: '16002',
        targetUserId: '16004',
        occurredAt: '2026-12-24T02:12:00Z',
      }),
    ]
    const wrapper = mountTimeline(records)
    const items = wrapper.findAll('[data-testid="flow-timeline-item"]')
    expect(items).toHaveLength(5)
    expect(items.map((item) => item.attributes('data-action'))).toEqual([
      'START',
      'APPROVE',
      'TRANSFER',
      'REJECT',
      'ADD_SIGN',
    ])
    expect(items.map((item) => item.find('.flow-timeline__action').text())).toEqual([
      '发起流程',
      '同意',
      '转办',
      '驳回',
      '加签',
    ])
    expect(items.map((item) => item.find('.flow-timeline__result').text())).toEqual([
      '流程进行中',
      '已同意',
      '已转办',
      '已退回节点',
      '待共同同意',
    ])
    expect(items.map((item) => item.find('.flow-timeline__seq').text())).toEqual([
      '#1',
      '#2',
      '#3',
      '#4',
      '#5',
    ])
    expect(items[0]!.classes()).toContain('is-blue')
    expect(items[1]!.classes()).toContain('is-green')
    expect(items[3]!.classes()).toContain('is-red')
    expect(items[1]!.text()).toContain('操作人 16002')
    expect(items[1]!.find('.flow-timeline__comment').text()).toBe('同意，资料齐全。')
    expect(items[2]!.text()).toContain('目标用户 16003')
    expect(items[2]!.find('.flow-timeline__comment').text()).toBe('请协助处理')
    expect(items[3]!.text()).toContain('退回至 部门负责人审批')
    expect(items[4]!.text()).toContain('目标用户 16004')
    expect(items[4]!.find('.flow-timeline__comment').exists()).toBe(false)
    expect(items[1]!.find('time').text()).toBe(formatDateTime('2026-12-24T02:05:30Z', { seconds: true }))
    expect(items[1]!.find('time').attributes('datetime')).toBe('2026-12-24T02:05:30Z')
  })

  it('未知动作与缺失字段安全降级，空白意见不渲染', () => {
    const wrapper = mountTimeline([
      makeTransition({
        sequence: 0,
        action: 'CUSTOM' as never,
        resultStatus: '',
        nodeId: 'nodeX',
        nodeName: null,
        operatorId: '  ',
        targetUserId: null,
        targetNode: 'deptApprove',
        targetNodeName: null,
        comment: '   ',
        occurredAt: 'not-a-date',
      }),
    ])
    const item = wrapper.find('[data-testid="flow-timeline-item"]')
    expect(item.attributes('data-action')).toBe('CUSTOM')
    expect(item.classes()).toContain('is-neutral')
    expect(item.find('.flow-timeline__action').text()).toBe('CUSTOM')
    expect(item.find('.flow-timeline__result').text()).toBe('—')
    expect(item.find('.flow-timeline__seq').text()).toBe('#1')
    expect(item.find('.flow-timeline__node-name').text()).toBe('nodeX')
    expect(item.text()).toContain('系统操作')
    expect(item.text()).toContain('退回至 deptApprove')
    expect(item.find('time').text()).toBe('—')
    expect(item.find('.flow-timeline__comment').exists()).toBe(false)
  })

  it('无记录时展示空状态', () => {
    const wrapper = mountTimeline([])
    expect(wrapper.find('[data-testid="flow-timeline"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="flow-timeline-empty"]').text()).toContain('暂无流转记录')
    expect(wrapper.find('[data-testid="flow-timeline-item"]').exists()).toBe(false)
  })
})