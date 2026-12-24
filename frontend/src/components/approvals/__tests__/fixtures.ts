import type { TodoTaskItem } from '@/api/workflow'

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