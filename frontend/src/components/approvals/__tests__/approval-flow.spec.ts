import { describe, expect, it } from 'vitest'
import type { WorkflowDiagram } from '@/api/workflow'
import {
  FLOW_STATUS_META,
  countReachedNodes,
  describeDiagramNode,
  formatFlowDuration,
  layoutWorkflowGraph,
  resolveActionMeta,
  resolveActorLabel,
  resolveActiveNodes,
  resolveEdgeLabel,
  resolveFlowStatusMeta,
  resolveNodeGlyph,
  resolveNodeStatusLabel,
  resolveNodeSubtitle,
  resolveResultStatusLabel,
  resolveTransitionTargetLabel,
  resolveTransitionSequence,
  truncateFlowLabel,
} from '../approval-flow'
import {
  makeDiagramEdge,
  makeDiagramNode,
  makeLeaveDiagram,
  makeTransition,
} from './fixtures'

describe('approval-flow 流程轨迹工具', () => {
  it('将真实的请假流程模型分层布局为 5 层横向流程，分支与条件标签稳定', () => {
    const layout = layoutWorkflowGraph(makeLeaveDiagram())
    expect(layout.layers).toBe(5)
    expect(layout.width).toBe(1044)
    expect(layout.height).toBe(106)
    expect(layout.nodes.map((item) => item.node.nodeId)).toEqual([
      'start',
      'deptApprove',
      'daysGateway',
      'gmApprove',
      'end',
    ])
    expect(layout.nodes.map((item) => item.layer)).toEqual([0, 1, 2, 3, 4])
    expect(layout.nodes.map((item) => item.centerX)).toEqual([102, 312, 522, 732, 942])
    expect(layout.nodes.every((item) => item.centerY === 53)).toBe(true)
    expect(layout.nodes[0]!.x).toBe(24)

    const edges = new Map(layout.edges.map((item) => [item.edge.edgeId, item]))
    expect(edges.size).toBe(5)
    expect(edges.get('flowStartToDept')!.path).toContain(' C ')
    expect(edges.get('flowStartToDept')!.label).toBeNull()
    expect(edges.get('flowNeedGm')!.label).toBe('days > 3')
    expect(edges.get('flowShortEnd')!.label).toBe('默认分支')
    expect(edges.get('flowGmEnd')!.label).toBeNull()
  })

  it('条件分支进入同一层不同行并围绕画布垂直居中，连线锚点按出入序号错开', () => {
    const diagram: WorkflowDiagram = {
      ...makeLeaveDiagram(),
      nodes: [
        makeDiagramNode({ nodeId: 'gateway', name: '条件网关', type: 'EXCLUSIVE_GATEWAY', category: 'GATEWAY', status: 'ACTIVE' }),
        makeDiagramNode({ nodeId: 'branchA', name: '分支 A', status: 'ACTIVE' }),
        makeDiagramNode({ nodeId: 'branchB', name: '分支 B', status: 'NOT_STARTED' }),
      ],
      edges: [
        makeDiagramEdge({ edgeId: 'g-a', sourceRef: 'gateway', targetRef: 'branchA' }),
        makeDiagramEdge({ edgeId: 'g-b', sourceRef: 'gateway', targetRef: 'branchB' }),
      ],
      activeNodeIds: ['gateway', 'branchA'],
    }
    const layout = layoutWorkflowGraph(diagram)
    expect(layout.layers).toBe(2)
    expect(layout.height).toBe(196)
    const gateway = layout.nodes.find((item) => item.node.nodeId === 'gateway')!
    const branchA = layout.nodes.find((item) => item.node.nodeId === 'branchA')!
    const branchB = layout.nodes.find((item) => item.node.nodeId === 'branchB')!
    expect(gateway.centerY).toBe(98)
    expect(branchA.centerX).toBe(branchB.centerX)
    expect(branchA.layer).toBe(1)
    expect(branchB.layer).toBe(1)
    expect(branchA.centerY).toBe(53)
    expect(branchB.centerY).toBe(143)
    expect(branchA.centerY).toBeLessThan(gateway.centerY)
    expect(branchB.centerY).toBeGreaterThan(gateway.centerY)

    const edgeA = layout.edges.find((item) => item.edge.edgeId === 'g-a')!
    const edgeB = layout.edges.find((item) => item.edge.edgeId === 'g-b')!
    expect(edgeA.path).not.toBe(edgeB.path)
    expect(edgeA.path).toContain('C ')
  })

  it('环、回边、自环、悬空边与空图均能安全布局', () => {
    const emptyLayout = layoutWorkflowGraph({ ...makeLeaveDiagram(), nodes: [], edges: [] })
    expect(emptyLayout).toEqual({ width: 0, height: 0, layers: 0, nodes: [], edges: [] })

    const diagram: WorkflowDiagram = {
      ...makeLeaveDiagram(),
      nodes: [
        makeDiagramNode({ nodeId: 'a', name: '节点 A', status: 'COMPLETED' }),
        makeDiagramNode({ nodeId: 'b', name: '节点 B', status: 'ACTIVE' }),
      ],
      edges: [
        makeDiagramEdge({ edgeId: 'a-b', sourceRef: 'a', targetRef: 'b' }),
        makeDiagramEdge({ edgeId: 'b-a', sourceRef: 'b', targetRef: 'a' }),
        makeDiagramEdge({ edgeId: 'self', sourceRef: 'a', targetRef: 'a' }),
        makeDiagramEdge({ edgeId: 'dangling', sourceRef: 'a', targetRef: 'missing' }),
      ],
    }
    const layout = layoutWorkflowGraph(diagram)
    expect(layout.nodes).toHaveLength(2)
    expect(layout.edges.map((item) => item.edge.edgeId)).toEqual(['a-b', 'b-a'])
    const backEdge = layout.edges.find((item) => item.edge.edgeId === 'b-a')!
    expect(backEdge.path).toContain('C ')
    expect(backEdge.labelX).toBeGreaterThan(0)
  })

  it('连线文案优先级：名称 > 条件表达式（去掉 ${}）> 默认分支', () => {
    expect(resolveEdgeLabel(makeDiagramEdge({ name: '同意分支', conditionExpression: '${x}', defaultFlow: true }))).toBe(
      '同意分支',
    )
    expect(resolveEdgeLabel(makeDiagramEdge({ conditionExpression: '${days > 3}' }))).toBe('days > 3')
    expect(resolveEdgeLabel(makeDiagramEdge({ defaultFlow: true }))).toBe('默认分支')
    expect(resolveEdgeLabel(makeDiagramEdge())).toBeNull()
    expect(
      resolveEdgeLabel(makeDiagramEdge({ name: '非常长的条件分支名称需要截断展示' })),
    ).toBe('非常长的条件分支名称需…')
  })

  it('格式化耗时覆盖毫秒、秒、分、小时、天与非法值', () => {
    expect(formatFlowDuration(null)).toBe('—')
    expect(formatFlowDuration(undefined)).toBe('—')
    expect(formatFlowDuration(-1)).toBe('—')
    expect(formatFlowDuration(Number.NaN)).toBe('—')
    expect(formatFlowDuration(0)).toBe('不足 1 秒')
    expect(formatFlowDuration(999)).toBe('不足 1 秒')
    expect(formatFlowDuration(1000)).toBe('1 秒')
    expect(formatFlowDuration(65_000)).toBe('1 分 5 秒')
    expect(formatFlowDuration(3_600_000)).toBe('1 小时')
    expect(formatFlowDuration(3_720_000)).toBe('1 小时 2 分')
    expect(formatFlowDuration(90_000_000)).toBe('1 天 1 小时')
  })

  it('节点与流程状态、图标、副标题、提示文案映射完整', () => {
    expect(resolveFlowStatusMeta('RUNNING')).toEqual(FLOW_STATUS_META.RUNNING)
    expect(resolveFlowStatusMeta('WITHDRAWN')).toEqual({ label: '已撤回', tone: 'amber' })
    expect(resolveFlowStatusMeta('UNKNOWN')).toEqual({ label: 'UNKNOWN', tone: 'neutral' })
    expect(resolveFlowStatusMeta(null).label).toBe('未知状态')
    expect(resolveNodeStatusLabel('ACTIVE')).toBe('进行中')
    expect(resolveNodeStatusLabel('SOMETHING')).toBe('SOMETHING')
    expect(resolveNodeStatusLabel(null)).toBe('未知')

    expect(resolveNodeGlyph(makeDiagramNode({ type: 'START_EVENT', category: 'EVENT' }))).toBe('start')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'END_EVENT', category: 'EVENT' }))).toBe('end')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'EXCLUSIVE_GATEWAY', category: 'GATEWAY' }))).toBe('gateway')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'USER_TASK', category: 'TASK' }))).toBe('person')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'SERVICE_TASK', category: 'TASK' }))).toBe('task')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'BOUNDARY_EVENT', category: 'EVENT' }))).toBe('event')
    expect(resolveNodeGlyph(makeDiagramNode({ type: 'FLOW_NODE', category: 'OTHER' }))).toBe('other')

    expect(resolveNodeSubtitle(makeDiagramNode({ status: 'ACTIVE', assigneeId: '16002' }))).toBe('进行中 · 16002')
    expect(resolveNodeSubtitle(makeDiagramNode({ status: 'COMPLETED', visitCount: 2 }))).toBe('已完成 ×2')
    expect(resolveNodeSubtitle(makeDiagramNode({ status: 'NOT_STARTED', assigneeId: null }))).toBe('未开始')

    const active = makeDiagramNode({
      name: '部门负责人审批',
      status: 'ACTIVE',
      assigneeId: '16002',
      ownerId: '16001',
      visitCount: 2,
      firstStartedAt: '2026-12-24T02:30:00Z',
    })
    const description = describeDiagramNode(active)
    expect(description).toContain('部门负责人审批')
    expect(description).toContain('状态：进行中 · 第 2 次进入')
    expect(description).toContain('办理人：16002')
    expect(description).toContain('原办理人：16001')
    expect(description).toContain('活动任务：1 个')

    const finished = makeLeaveDiagram({
      status: 'COMPLETED',
      finished: true,
      activeNodeIds: [],
      durationInMillis: 90_000_000,
      nodes: [
        makeDiagramNode({ nodeId: 'start', status: 'COMPLETED' }),
        makeDiagramNode({ nodeId: 'end', status: 'TERMINATED', deleteReason: '撤回' }),
      ],
    })
    expect(countReachedNodes(finished)).toBe(2)
    expect(resolveActiveNodes(finished)).toEqual([])
    expect(describeDiagramNode(finished.nodes[1]!)).toContain('离开原因：撤回')
  })

  it('流转动作、结果状态、操作人与目标标签映射含降级', () => {
    expect(resolveActionMeta('APPROVE')).toEqual({ label: '同意', tone: 'green' })
    expect(resolveActionMeta('ADD_SIGN').label).toBe('加签')
    expect(resolveActionMeta('CUSTOM')).toEqual({ label: 'CUSTOM', tone: 'neutral' })
    expect(resolveActionMeta(null).label).toBe('流程操作')
    expect(resolveResultStatusLabel('REJECTED_TO_NODE')).toBe('已退回节点')
    expect(resolveResultStatusLabel('SIGN_PENDING')).toBe('待共同同意')
    expect(resolveResultStatusLabel('SOMETHING_ELSE')).toBe('SOMETHING_ELSE')
    expect(resolveResultStatusLabel('')).toBe('—')
    expect(resolveActorLabel('16002')).toBe('操作人 16002')
    expect(resolveActorLabel('')).toBe('系统操作')

    expect(resolveTransitionTargetLabel(makeTransition({ targetUserId: '16003' }))).toBe('目标用户 16003')
    expect(
      resolveTransitionTargetLabel(
        makeTransition({ targetNode: 'deptApprove', targetNodeName: '部门负责人审批' }),
      ),
    ).toBe('退回至 部门负责人审批')
    expect(resolveTransitionTargetLabel(makeTransition({ targetNode: 'deptApprove' }))).toBe('退回至 deptApprove')
    expect(resolveTransitionTargetLabel(makeTransition())).toBeNull()
    expect(resolveTransitionSequence(makeTransition({ sequence: 3 }), 0)).toBe(3)
    expect(resolveTransitionSequence(makeTransition({ sequence: 0 }), 4)).toBe(5)
    expect(truncateFlowLabel('  非常长的节点名称需要截断  ', 8)).toBe('非常长的节点名…')
  })
})