import type {
  DiagramEdge,
  DiagramNode,
  TodoTaskItem,
  TransitionRecord,
  WorkflowDiagram,
  WorkflowTransitions,
} from '@/api/workflow'

export function makeTodo(overrides: Partial<TodoTaskItem> = {}): TodoTaskItem {
  const taskId = overrides.taskId ?? 'task-1'
  return {
    taskId,
    taskName: '部门负责人审批',
    taskDefinitionKey: 'deptLeaderApprove',
    processInstanceId: `pi-${taskId}`,
    processDefinitionId: `pd-${taskId}`,
    processDefinitionKey: 'leaveFlow',
    processDefinitionName: '请假审批流程',
    businessKey: `LV-2026-${taskId}`,
    formKey: 'leaveForm',
    initiatorId: '1001',
    initiatorName: '张三',
    assigneeId: '2001',
    ownerId: null,
    delegationState: null,
    addSignTask: false,
    pendingUserIds: [],
    urgeCount: 0,
    createdAt: '2026-12-24T02:30:00Z',
    dueDate: null,
    suspended: false,
    ...overrides,
  }
}

export function makeDiagramNode(overrides: Partial<DiagramNode> = {}): DiagramNode {
  const nodeId = overrides.nodeId ?? 'deptApprove'
  const status = overrides.status ?? 'ACTIVE'
  const reached = overrides.reached ?? status !== 'NOT_STARTED'
  return {
    nodeId,
    name: '部门负责人审批',
    type: 'USER_TASK',
    category: 'TASK',
    status,
    reached,
    visitCount: 1,
    assigneeId: status === 'NOT_STARTED' ? null : '2001',
    ownerId: null,
    activeTaskIds: status === 'ACTIVE' ? [`task-${nodeId}`] : [],
    firstStartedAt: status === 'NOT_STARTED' ? null : '2026-12-24T02:30:00Z',
    lastStartedAt: status === 'NOT_STARTED' ? null : '2026-12-24T02:30:00Z',
    lastEndedAt: null,
    durationInMillis: 0,
    deleteReason: null,
    ...overrides,
  }
}

export function makeDiagramEdge(overrides: Partial<DiagramEdge> = {}): DiagramEdge {
  return {
    edgeId: 'flow-1',
    sourceRef: 'start',
    targetRef: 'deptApprove',
    name: null,
    conditionExpression: null,
    defaultFlow: false,
    status: 'TAKEN',
    traversedCount: 1,
    lastTraversedAt: '2026-12-24T02:30:00Z',
    ...overrides,
  }
}

/** 真实 leaveFlow 模型形状：start → deptApprove → daysGateway →（>3 天）gmApprove → end，否则默认分支直达 end。 */
export function makeLeaveDiagram(overrides: Partial<WorkflowDiagram> = {}): WorkflowDiagram {
  const nodes: DiagramNode[] = [
    makeDiagramNode({
      nodeId: 'start',
      name: '提交请假申请',
      type: 'START_EVENT',
      category: 'EVENT',
      status: 'COMPLETED',
      reached: true,
      assigneeId: null,
      activeTaskIds: [],
      firstStartedAt: '2026-12-24T02:00:00Z',
      lastStartedAt: '2026-12-24T02:00:00Z',
      lastEndedAt: '2026-12-24T02:00:00Z',
      durationInMillis: 0,
    }),
    makeDiagramNode({
      nodeId: 'deptApprove',
      name: '部门负责人审批',
      status: 'ACTIVE',
      assigneeId: '16002',
      activeTaskIds: ['task-dept-1'],
      firstStartedAt: '2026-12-24T02:00:01Z',
      lastStartedAt: '2026-12-24T02:00:01Z',
    }),
    makeDiagramNode({
      nodeId: 'daysGateway',
      name: '请假天数是否大于3天',
      type: 'EXCLUSIVE_GATEWAY',
      category: 'GATEWAY',
      status: 'NOT_STARTED',
      reached: false,
      assigneeId: null,
      activeTaskIds: [],
      firstStartedAt: null,
      lastStartedAt: null,
    }),
    makeDiagramNode({
      nodeId: 'gmApprove',
      name: '总经理审批',
      status: 'NOT_STARTED',
      assigneeId: null,
      activeTaskIds: [],
      firstStartedAt: null,
      lastStartedAt: null,
    }),
    makeDiagramNode({
      nodeId: 'end',
      name: '流程结束',
      type: 'END_EVENT',
      category: 'EVENT',
      status: 'NOT_STARTED',
      reached: false,
      assigneeId: null,
      activeTaskIds: [],
      firstStartedAt: null,
      lastStartedAt: null,
    }),
  ]
  const edges: DiagramEdge[] = [
    makeDiagramEdge({
      edgeId: 'flowStartToDept',
      sourceRef: 'start',
      targetRef: 'deptApprove',
      status: 'TAKEN',
      traversedCount: 1,
      lastTraversedAt: '2026-12-24T02:00:01Z',
    }),
    makeDiagramEdge({
      edgeId: 'flowDeptToGateway',
      sourceRef: 'deptApprove',
      targetRef: 'daysGateway',
      status: 'NOT_TAKEN',
      traversedCount: 0,
      lastTraversedAt: null,
    }),
    makeDiagramEdge({
      edgeId: 'flowNeedGm',
      sourceRef: 'daysGateway',
      targetRef: 'gmApprove',
      conditionExpression: '${days > 3}',
      status: 'NOT_TAKEN',
      traversedCount: 0,
      lastTraversedAt: null,
    }),
    makeDiagramEdge({
      edgeId: 'flowShortEnd',
      sourceRef: 'daysGateway',
      targetRef: 'end',
      defaultFlow: true,
      status: 'NOT_TAKEN',
      traversedCount: 0,
      lastTraversedAt: null,
    }),
    makeDiagramEdge({
      edgeId: 'flowGmEnd',
      sourceRef: 'gmApprove',
      targetRef: 'end',
      status: 'NOT_TAKEN',
      traversedCount: 0,
      lastTraversedAt: null,
    }),
  ]
  return {
    processInstanceId: 'pi-t-1-1',
    processDefinitionId: 'leaveFlow:12:9001',
    processDefinitionKey: 'leaveFlow',
    processDefinitionName: '请假审批流程',
    processDefinitionVersion: 12,
    businessKey: 'LV-2026-0001',
    formKey: 'leaveForm',
    status: 'RUNNING',
    finished: false,
    deleteReason: null,
    initiatorId: '16001',
    initiatorName: '张三',
    startedAt: '2026-12-24T02:00:00Z',
    endedAt: null,
    durationInMillis: null,
    activeNodeIds: ['deptApprove'],
    nodes,
    edges,
    ...overrides,
  }
}

export function makeTransition(overrides: Partial<TransitionRecord> = {}): TransitionRecord {
  return {
    sequence: 1,
    recordId: 9001,
    action: 'START',
    resultStatus: 'RUNNING',
    taskId: null,
    nodeId: 'start',
    nodeName: '提交请假申请',
    operatorId: '16001',
    targetUserId: null,
    targetNode: null,
    targetNodeName: null,
    comment: null,
    commentId: null,
    occurredAt: '2026-12-24T02:00:00Z',
    ...overrides,
  }
}

export function makeTransitions(
  records: TransitionRecord[] = [],
  overrides: Partial<WorkflowTransitions> = {},
): WorkflowTransitions {
  return {
    processInstanceId: 'pi-t-1-1',
    processDefinitionId: 'leaveFlow:12:9001',
    processDefinitionKey: 'leaveFlow',
    processDefinitionName: '请假审批流程',
    businessKey: 'LV-2026-0001',
    status: 'RUNNING',
    finished: false,
    records,
    ...overrides,
  }
}