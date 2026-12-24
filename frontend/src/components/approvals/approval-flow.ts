import type {
  DiagramEdge,
  DiagramNode,
  DiagramNodeStatus,
  TransitionRecord,
  WorkflowDiagram,
  WorkflowInstanceStatus,
} from '@/api/workflow'
import { formatDateTime } from './approval-presenter'

/** 查看流程节点图与流转记录所需的后端按钮权限。 */
export const WORKFLOW_DIAGRAM_PERMISSION = 'workflow:instance:diagram'

export type FlowTone = 'blue' | 'green' | 'amber' | 'red' | 'neutral'

export interface FlowStatusMeta {
  label: string
  tone: FlowTone
}

export const FLOW_STATUS_META: Record<WorkflowInstanceStatus, FlowStatusMeta> = {
  RUNNING: { label: '进行中', tone: 'blue' },
  COMPLETED: { label: '已完成', tone: 'green' },
  WITHDRAWN: { label: '已撤回', tone: 'amber' },
  REJECTED: { label: '已驳回', tone: 'red' },
}

export function resolveFlowStatusMeta(status: string | null | undefined): FlowStatusMeta {
  if (status && status in FLOW_STATUS_META) {
    return FLOW_STATUS_META[status as WorkflowInstanceStatus]
  }
  return { label: status?.trim() || '未知状态', tone: 'neutral' }
}

export const NODE_STATUS_LABELS: Record<DiagramNodeStatus, string> = {
  NOT_STARTED: '未开始',
  ACTIVE: '进行中',
  COMPLETED: '已完成',
  TERMINATED: '已终止',
}

export function resolveNodeStatusLabel(status: string | null | undefined): string {
  if (status && status in NODE_STATUS_LABELS) {
    return NODE_STATUS_LABELS[status as DiagramNodeStatus]
  }
  return status?.trim() || '未知'
}

/** 将后端毫秒耗时格式化为紧凑中文时长；空值/非法值返回 `—`。 */
export function formatFlowDuration(ms: number | null | undefined): string {
  if (ms === null || ms === undefined || !Number.isFinite(ms) || ms < 0) return '—'
  if (ms < 1000) return '不足 1 秒'
  const totalSeconds = Math.floor(ms / 1000)
  const days = Math.floor(totalSeconds / 86400)
  const hours = Math.floor((totalSeconds % 86400) / 3600)
  const minutes = Math.floor((totalSeconds % 3600) / 60)
  const seconds = totalSeconds % 60
  if (days > 0) return hours > 0 ? `${days} 天 ${hours} 小时` : `${days} 天`
  if (hours > 0) return minutes > 0 ? `${hours} 小时 ${minutes} 分` : `${hours} 小时`
  if (minutes > 0) return seconds > 0 ? `${minutes} 分 ${seconds} 秒` : `${minutes} 分`
  return `${seconds} 秒`
}

export function truncateFlowLabel(text: string, maxLength = 8): string {
  const normalized = (text || '').replace(/\s+/g, ' ').trim()
  if (!normalized) return '未命名节点'
  if (normalized.length <= maxLength) return normalized
  return `${normalized.slice(0, Math.max(1, maxLength - 1))}…`
}

export function resolveNodeDisplayName(node: DiagramNode): string {
  return node.name?.trim() || node.nodeId
}

export type FlowNodeGlyph = 'start' | 'end' | 'gateway' | 'person' | 'event' | 'task' | 'other'

export function resolveNodeGlyph(node: DiagramNode): FlowNodeGlyph {
  const type = (node.type || '').toUpperCase()
  if (type === 'START_EVENT') return 'start'
  if (type === 'END_EVENT') return 'end'
  if (node.category === 'GATEWAY' || type.endsWith('GATEWAY')) return 'gateway'
  if (type === 'USER_TASK' || type === 'MANUAL_TASK') return 'person'
  if (node.category === 'TASK') return 'task'
  if (node.category === 'EVENT' || type.endsWith('_EVENT')) return 'event'
  return 'other'
}

/** 节点展示副标题：活动节点优先显示当前办理人 ID，多次进入追加 ×N。 */
export function resolveNodeSubtitle(node: DiagramNode): string {
  const statusLabel = resolveNodeStatusLabel(node.status)
  const visitSuffix = node.visitCount > 1 ? ` ×${node.visitCount}` : ''
  if (node.status === 'ACTIVE' && node.assigneeId?.trim()) {
    return `${statusLabel} · ${node.assigneeId.trim()}`
  }
  return `${statusLabel}${visitSuffix}`
}

/** 节点无障碍标签与 `<title>` 提示文案。 */
export function describeDiagramNode(node: DiagramNode): string {
  const lines = [resolveNodeDisplayName(node)]
  const status = resolveNodeStatusLabel(node.status)
  lines.push(node.visitCount > 1 ? `状态：${status} · 第 ${node.visitCount} 次进入` : `状态：${status}`)
  if (node.assigneeId?.trim()) {
    lines.push(`办理人：${node.assigneeId.trim()}`)
  }
  if (node.ownerId?.trim()) {
    lines.push(`原办理人：${node.ownerId.trim()}`)
  }
  if (node.activeTaskIds.length > 0) {
    lines.push(`活动任务：${node.activeTaskIds.length} 个`)
  }
  if (node.durationInMillis > 0) {
    lines.push(`累计耗时：${formatFlowDuration(node.durationInMillis)}`)
  }
  if (node.deleteReason?.trim()) {
    lines.push(`离开原因：${node.deleteReason.trim()}`)
  }
  if (node.firstStartedAt) {
    lines.push(`首次进入：${formatDateTime(node.firstStartedAt, { seconds: true })}`)
  }
  if (node.lastEndedAt) {
    lines.push(`最近离开：${formatDateTime(node.lastEndedAt, { seconds: true })}`)
  }
  return lines.join('\n')
}

/** 提取连线展示文案：名称优先，其次条件表达式（去掉 `${}`），最后默认分支。 */
export function resolveEdgeLabel(edge: DiagramEdge): string | null {
  const name = edge.name?.trim()
  if (name) return truncateFlowLabel(name, 12)
  const condition = edge.conditionExpression?.trim()
  if (condition) {
    const normalized = condition.replace(/^\$\{\s*/, '').replace(/\s*\}$/, '').trim() || condition
    return truncateFlowLabel(normalized, 12)
  }
  if (edge.defaultFlow) return '默认分支'
  return null
}

export const FLOW_GRAPH_METRICS = {
  nodeWidth: 156,
  nodeHeight: 58,
  gapX: 54,
  gapY: 32,
  padding: 24,
} as const

export interface FlowGraphNodeLayout {
  node: DiagramNode
  layer: number
  row: number
  /** 胶囊左上角坐标。 */
  x: number
  y: number
  centerX: number
  centerY: number
}

export interface FlowGraphEdgeLayout {
  edge: DiagramEdge
  path: string
  label: string | null
  labelX: number
  labelY: number
}

export interface FlowGraphLayout {
  width: number
  height: number
  layers: number
  nodes: FlowGraphNodeLayout[]
  edges: FlowGraphEdgeLayout[]
}

function roundCoord(value: number): number {
  return Math.round(value * 10) / 10
}

/**
 * 将主流程 BPMN 节点与顺序流布局为从左到右的分层图。
 *
 * <p>采用 Kahn 拓扑分层 + 同层垂直居中：普通节点沿最长路径推进，条件分支进入同一层不同行；
 * 遇到环或重复边时仍保证每个节点有确定坐标，不抛异常。</p>
 */
export function layoutWorkflowGraph(diagram: WorkflowDiagram): FlowGraphLayout {
  const { nodeWidth: W, nodeHeight: H, gapX, gapY, padding } = FLOW_GRAPH_METRICS
  const sourceNodes = diagram.nodes ?? []
  const sourceEdges = diagram.edges ?? []
  if (sourceNodes.length === 0) {
    return { width: 0, height: 0, layers: 0, nodes: [], edges: [] }
  }

  const nodeIds = new Set(sourceNodes.map((node) => node.nodeId))
  const outgoing = new Map<string, string[]>()
  const incoming = new Map<string, string[]>()
  const indegree = new Map<string, number>()
  for (const node of sourceNodes) {
    outgoing.set(node.nodeId, [])
    incoming.set(node.nodeId, [])
    indegree.set(node.nodeId, 0)
  }

  const validEdges: DiagramEdge[] = []
  for (const edge of sourceEdges) {
    if (!nodeIds.has(edge.sourceRef) || !nodeIds.has(edge.targetRef)) continue
    if (edge.sourceRef === edge.targetRef) continue
    validEdges.push(edge)
    outgoing.get(edge.sourceRef)!.push(edge.targetRef)
    incoming.get(edge.targetRef)!.push(edge.sourceRef)
    indegree.set(edge.targetRef, (indegree.get(edge.targetRef) ?? 0) + 1)
  }

  const rawLayer = new Map<string, number>()
  const queue: string[] = []
  for (const node of sourceNodes) {
    if ((indegree.get(node.nodeId) ?? 0) === 0) {
      rawLayer.set(node.nodeId, 0)
      queue.push(node.nodeId)
    }
  }
  let cursor = 0
  while (cursor < queue.length) {
    const current = queue[cursor]!
    cursor += 1
    const base = rawLayer.get(current) ?? 0
    for (const next of outgoing.get(current) ?? []) {
      rawLayer.set(next, Math.max(rawLayer.get(next) ?? 0, base + 1))
      const remaining = (indegree.get(next) ?? 1) - 1
      indegree.set(next, remaining)
      if (remaining === 0) queue.push(next)
    }
  }

  // 环或异常残留节点：按模型顺序依次铺在后继层，保证可渲染。
  let fallbackLayer = 0
  for (const node of sourceNodes) {
    if (rawLayer.has(node.nodeId)) continue
    const predLayers = (incoming.get(node.nodeId) ?? [])
      .map((pred) => rawLayer.get(pred))
      .filter((value): value is number => value !== undefined)
    const nextLayer = predLayers.length > 0 ? Math.max(...predLayers) + 1 : fallbackLayer
    rawLayer.set(node.nodeId, nextLayer)
    fallbackLayer = Math.max(fallbackLayer, nextLayer + 1)
  }

  // 压缩层号，避免长链/断连导致空洞。
  const distinctLayers = Array.from(new Set(sourceNodes.map((node) => rawLayer.get(node.nodeId) ?? 0))).sort(
    (a, b) => a - b,
  )
  const compressedLayer = new Map(distinctLayers.map((value, index) => [value, index]))
  const layerCount = distinctLayers.length
  const rowsByLayer: DiagramNode[][] = Array.from({ length: layerCount }, () => [])
  for (const node of sourceNodes) {
    const layer = compressedLayer.get(rawLayer.get(node.nodeId) ?? 0) ?? 0
    rowsByLayer[layer]!.push(node)
  }
  const maxRows = Math.max(...rowsByLayer.map((rows) => rows.length), 1)
  const width = padding * 2 + layerCount * W + Math.max(0, layerCount - 1) * gapX
  const height = padding * 2 + maxRows * H + Math.max(0, maxRows - 1) * gapY
  const centerY = height / 2

  const nodeLayouts: FlowGraphNodeLayout[] = []
  const layoutByNodeId = new Map<string, FlowGraphNodeLayout>()
  rowsByLayer.forEach((rows, layer) => {
    rows.forEach((node, row) => {
      const x = padding + layer * (W + gapX)
      const y = centerY + (row - (rows.length - 1) / 2) * (H + gapY) - H / 2
      const layout: FlowGraphNodeLayout = {
        node,
        layer,
        row,
        x: roundCoord(x),
        y: roundCoord(y),
        centerX: roundCoord(x + W / 2),
        centerY: roundCoord(y + H / 2),
      }
      nodeLayouts.push(layout)
      layoutByNodeId.set(node.nodeId, layout)
    })
  })

  const outgoingEdges = new Map<string, DiagramEdge[]>()
  const incomingEdges = new Map<string, DiagramEdge[]>()
  for (const node of sourceNodes) {
    outgoingEdges.set(node.nodeId, [])
    incomingEdges.set(node.nodeId, [])
  }
  for (const edge of validEdges) {
    outgoingEdges.get(edge.sourceRef)!.push(edge)
    incomingEdges.get(edge.targetRef)!.push(edge)
  }

  const edgeLayouts: FlowGraphEdgeLayout[] = []
  for (const edge of validEdges) {
    const source = layoutByNodeId.get(edge.sourceRef)
    const target = layoutByNodeId.get(edge.targetRef)
    if (!source || !target) continue

    const outList = outgoingEdges.get(edge.sourceRef) ?? []
    const inList = incomingEdges.get(edge.targetRef) ?? []
    const outIndex = outList.indexOf(edge)
    const inIndex = inList.indexOf(edge)
    const outCount = outList.length
    const inCount = inList.length
    const startOffset = (outIndex - (outCount - 1) / 2) * 8
    const endOffset = (inIndex - (inCount - 1) / 2) * 8
    const startX = source.centerX + W / 2
    const startY = source.centerY + startOffset
    const endX = target.centerX - W / 2
    const endY = target.centerY + endOffset
    const label = resolveEdgeLabel(edge)

    let path: string
    let labelX: number
    let labelY: number
    if (endX - startX >= 12) {
      const bend = Math.max(20, (endX - startX) * 0.45)
      path = `M ${roundCoord(startX)} ${roundCoord(startY)} C ${roundCoord(startX + bend)} ${roundCoord(startY)}, ${roundCoord(endX - bend)} ${roundCoord(endY)}, ${roundCoord(endX)} ${roundCoord(endY)}`
      labelX = roundCoord((startX + endX) / 2)
      labelY = roundCoord((startY + endY) / 2 - 9)
    } else {
      // 回边（环）从节点上方绕行。
      const topStartX = source.centerX
      const topStartY = source.centerY - H / 2
      const topEndX = target.centerX
      const topEndY = target.centerY - H / 2
      const arch = 46
      path = `M ${roundCoord(topStartX)} ${roundCoord(topStartY)} C ${roundCoord(topStartX)} ${roundCoord(topStartY - arch)}, ${roundCoord(topEndX)} ${roundCoord(topEndY - arch)}, ${roundCoord(topEndX)} ${roundCoord(topEndY)}`
      labelX = roundCoord((topStartX + topEndX) / 2)
      labelY = roundCoord(Math.min(topStartY, topEndY) - arch * 0.8)
    }

    edgeLayouts.push({
      edge,
      path,
      label,
      labelX,
      labelY,
    })
  }

  return {
    width: roundCoord(width),
    height: roundCoord(height),
    layers: layerCount,
    nodes: nodeLayouts,
    edges: edgeLayouts,
  }
}

export function countReachedNodes(diagram: WorkflowDiagram | null | undefined): number {
  if (!diagram) return 0
  return diagram.nodes.filter((node) => node.reached || node.status !== 'NOT_STARTED').length
}

export function resolveActiveNodes(diagram: WorkflowDiagram | null | undefined): DiagramNode[] {
  if (!diagram) return []
  return diagram.nodes.filter((node) => node.status === 'ACTIVE')
}

export interface FlowActionMeta {
  label: string
  tone: FlowTone
}

export const TRANSITION_ACTION_META: Record<string, FlowActionMeta> = {
  START: { label: '发起流程', tone: 'blue' },
  APPROVE: { label: '同意', tone: 'green' },
  REJECT: { label: '驳回', tone: 'red' },
  WITHDRAW: { label: '撤回', tone: 'amber' },
  TRANSFER: { label: '转办', tone: 'blue' },
  ADD_SIGN: { label: '加签', tone: 'blue' },
  DELEGATE: { label: '委派', tone: 'blue' },
  URGE: { label: '催办', tone: 'amber' },
  CC: { label: '抄送', tone: 'neutral' },
}

export function resolveActionMeta(action: string | null | undefined): FlowActionMeta {
  if (action && action in TRANSITION_ACTION_META) return TRANSITION_ACTION_META[action]!
  return { label: action?.trim() || '流程操作', tone: 'neutral' }
}

export const RESULT_STATUS_LABELS: Record<string, string> = {
  RUNNING: '流程进行中',
  APPROVED: '已同意',
  COMPLETED: '已完成',
  SIGN_PENDING: '待共同同意',
  DELEGATE_RESOLVED: '委派已退回',
  REJECTED: '已终止',
  REJECTED_TO_NODE: '已退回节点',
  WITHDRAWN: '已撤回',
  TRANSFERRED: '已转办',
  DELEGATED: '已委派',
  URGED: '已催办',
  CC: '已抄送',
}

export function resolveResultStatusLabel(status: string | null | undefined): string {
  const normalized = status?.trim()
  if (!normalized) return '—'
  return RESULT_STATUS_LABELS[normalized] ?? normalized
}

export function resolveActorLabel(operatorId: string | null | undefined): string {
  const id = operatorId?.trim()
  return id ? `操作人 ${id}` : '系统操作'
}

export function resolveTransitionTargetLabel(record: TransitionRecord): string | null {
  if (record.targetUserId?.trim()) return `目标用户 ${record.targetUserId.trim()}`
  if (record.targetNode?.trim()) {
    return `退回至 ${record.targetNodeName?.trim() || record.targetNode.trim()}`
  }
  return null
}

/** 按顺序生成时间线序号兜底：缺少 sequence 时退回数组下标。 */
export function resolveTransitionSequence(record: TransitionRecord, index: number): number {
  return Number.isFinite(record.sequence) && record.sequence > 0 ? record.sequence : index + 1
}