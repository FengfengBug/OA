// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest'
import { nextTick } from 'vue'
import { mount } from '@vue/test-utils'
import WorkflowNodeGraph from '../WorkflowNodeGraph.vue'
import { makeDiagramEdge, makeDiagramNode, makeLeaveDiagram } from './fixtures'

function mountGraph(diagram = makeLeaveDiagram()) {
  return mount(WorkflowNodeGraph, { props: { diagram } })
}

describe('WorkflowNodeGraph', () => {
  it('渲染 SVG 玻璃胶囊节点图：节点状态、活动节点摘要、图例与已流转/条件分支连线', () => {
    const wrapper = mountGraph()
    const svg = wrapper.find('svg.flow-graph__svg')
    expect(svg.exists()).toBe(true)
    expect(svg.attributes('viewBox')).toBe('0 0 1044 106')
    expect(svg.attributes('aria-label')).toBe('流程节点图')

    const nodes = wrapper.findAll('[data-testid="flow-node"]')
    expect(nodes).toHaveLength(5)
    expect(nodes.every((node) => node.findAll('.flow-node__glyph').length > 0)).toBe(true)

    const start = wrapper.find('[data-node-id="start"]')
    expect(start.classes()).toContain('is-completed')
    expect(start.text()).toContain('提交请假申请')
    expect(start.text()).toContain('已完成')
    expect(start.find('.flow-node__pulse-ring').exists()).toBe(false)
    expect(start.find('.flow-node__status-dot').exists()).toBe(true)

    const dept = wrapper.find('[data-node-id="deptApprove"]')
    expect(dept.attributes('data-status')).toBe('ACTIVE')
    expect(dept.classes()).toContain('is-active')
    expect(dept.text()).toContain('部门负责人审批')
    expect(dept.text()).toContain('进行中 · 16002')
    expect(dept.find('title').text()).toContain('办理人：16002')
    expect(dept.find('.flow-node__pulse-ring').exists()).toBe(true)
    expect(dept.attributes('aria-label')).toContain('部门负责人审批')

    const gateway = wrapper.find('[data-node-id="daysGateway"]')
    expect(gateway.classes()).toContain('is-not-started')
    expect(gateway.find('title').text()).toContain('请假天数是否大于3天')
    expect(gateway.text()).toContain('未开始')

    const edges = wrapper.findAll('[data-testid="flow-edge"]')
    expect(edges).toHaveLength(5)
    const startEdge = wrapper.find('[data-edge-id="flowStartToDept"]')
    expect(startEdge.classes()).toContain('is-taken')
    expect(startEdge.attributes('data-status')).toBe('TAKEN')
    expect(startEdge.find('.flow-edge__path').attributes('marker-end')).toContain(
      'flow-graph-arrow-taken-',
    )
    expect(startEdge.find('.flow-edge__label').exists()).toBe(false)

    const gmEdge = wrapper.find('[data-edge-id="flowNeedGm"]')
    expect(gmEdge.classes()).toContain('is-not-taken')
    expect(gmEdge.find('.flow-edge__label-text').text()).toBe('days > 3')
    expect(gmEdge.find('.flow-edge__path').attributes('marker-end')).toContain(
      'flow-graph-arrow-muted-',
    )
    expect(wrapper.find('[data-edge-id="flowShortEnd"]').find('.flow-edge__label-text').text()).toBe(
      '默认分支',
    )
    expect(wrapper.find('[data-edge-id="flowGmEnd"]').find('.flow-edge__label').exists()).toBe(false)

    const summary = wrapper.find('[data-testid="flow-graph-summary"]')
    expect(summary.text()).toContain('当前节点')
    expect(summary.text()).toContain('部门负责人审批')
    expect(summary.text()).toContain('办理人 16002')
    expect(summary.text()).toContain('已到达 2/5 个节点')
    expect(wrapper.findAll('[data-testid="flow-active-node"]')).toHaveLength(1)
    expect(wrapper.findAll('.flow-graph__legend-item')).toHaveLength(4)
    expect(wrapper.text()).toContain('左右滑动查看完整流程')
  })

  it('已结束流程展示终止节点与总耗时，多个活动节点全部列入摘要', () => {
    const finished = makeLeaveDiagram({
      status: 'COMPLETED',
      finished: true,
      activeNodeIds: [],
      durationInMillis: 90_000_000,
      nodes: [
        makeDiagramNode({
          nodeId: 'start',
          name: '提交请假申请',
          type: 'START_EVENT',
          category: 'EVENT',
          status: 'COMPLETED',
          assigneeId: null,
          activeTaskIds: [],
          lastEndedAt: '2026-12-24T02:00:00Z',
        }),
        makeDiagramNode({
          nodeId: 'end',
          name: '流程结束',
          type: 'END_EVENT',
          category: 'EVENT',
          status: 'TERMINATED',
          assigneeId: null,
          activeTaskIds: [],
          visitCount: 2,
          deleteReason: '驳回终止',
        }),
      ],
      edges: [
        makeDiagramEdge({
          edgeId: 'flow-start-end',
          sourceRef: 'start',
          targetRef: 'end',
          status: 'TAKEN',
          traversedCount: 1,
        }),
      ],
    })
    const wrapper = mountGraph(finished)
    const end = wrapper.find('[data-node-id="end"]')
    expect(end.classes()).toContain('is-terminated')
    expect(end.text()).toContain('流程结束')
    expect(end.text()).toContain('已终止 ×2')
    expect(end.find('title').text()).toContain('离开原因：驳回终止')
    const summary = wrapper.find('[data-testid="flow-graph-summary"]')
    expect(summary.text()).toContain('流程已结束')
    expect(summary.text()).toContain('总耗时 1 天 1 小时')
    expect(summary.text()).toContain('已到达 2/2 个节点')
    expect(wrapper.findAll('[data-testid="flow-active-node"]')).toHaveLength(0)
    expect(wrapper.find('[data-edge-id="flow-start-end"]').classes()).toContain('is-taken')

    const parallel = makeLeaveDiagram({
      nodes: [
        makeDiagramNode({ nodeId: 'a', name: '财务复核', status: 'ACTIVE', assigneeId: '16002' }),
        makeDiagramNode({ nodeId: 'b', name: '总经理审批', status: 'ACTIVE', assigneeId: null }),
      ],
      edges: [makeDiagramEdge({ edgeId: 'a-b', sourceRef: 'a', targetRef: 'b', status: 'NOT_TAKEN' })],
      activeNodeIds: ['a', 'b'],
    })
    const parallelWrapper = mountGraph(parallel)
    const chips = parallelWrapper.findAll('[data-testid="flow-active-node"]')
    expect(chips).toHaveLength(2)
    expect(chips[0]!.text()).toContain('财务复核')
    expect(chips[0]!.text()).toContain('办理人 16002')
    expect(chips[1]!.text()).toContain('总经理审批')
    expect(parallelWrapper.find('[data-node-id="b"]').text()).toContain('进行中')
    expect(parallelWrapper.find('[data-testid="flow-graph-summary"]').text()).toContain('已到达 2/2 个节点')
  })

  it('空节点图展示降级空状态且不渲染 SVG', () => {
    const wrapper = mountGraph(makeLeaveDiagram({ nodes: [], edges: [] }))
    expect(wrapper.find('[data-testid="flow-graph-empty"]').text()).toContain('暂无可展示的节点')
    expect(wrapper.find('svg').exists()).toBe(false)
  })

  it('窄视口打开时将当前活动节点滚动到可视区域，避免当前办理节点被裁切在右侧', async () => {
    const base = makeLeaveDiagram()
    const gmActive = makeLeaveDiagram({
      activeNodeIds: ['gmApprove'],
      nodes: base.nodes.map((node) => ({
        ...node,
        status:
          node.nodeId === 'gmApprove'
            ? 'ACTIVE'
            : ['start', 'deptApprove', 'daysGateway'].includes(node.nodeId)
              ? 'COMPLETED'
              : 'NOT_STARTED',
        activeTaskIds: node.nodeId === 'gmApprove' ? ['task-gm'] : [],
        assigneeId: node.nodeId === 'gmApprove' ? '16003' : node.assigneeId,
      })),
    })
    const wrapper = mountGraph()
    const scroller = wrapper.find('.flow-graph__scroller').element as HTMLElement
    Object.defineProperty(scroller, 'clientWidth', { configurable: true, value: 490 })
    Object.defineProperty(scroller, 'scrollWidth', { configurable: true, value: 1044 })
    await wrapper.setProps({ diagram: gmActive })
    await nextTick()
    await nextTick()
    expect(scroller.scrollLeft).toBeGreaterThan(0)
    expect(scroller.scrollLeft).toBeLessThanOrEqual(1044 - 490)
  })
})