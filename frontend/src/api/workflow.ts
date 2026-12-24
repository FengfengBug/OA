import { apiRequest } from './http'
import type { PageResult } from './types'

/** 当前用户可办理的活动审批任务（GET /api/v1/workflow/tasks/todo）。 */
export interface TodoTaskItem {
  taskId: string
  taskName: string
  taskDefinitionKey: string
  processInstanceId: string
  processDefinitionId: string
  processDefinitionKey: string
  processDefinitionName: string
  businessKey: string
  formKey: string | null
  initiatorId: string | null
  initiatorName: string | null
  assigneeId: string
  ownerId: string | null
  delegationState: 'PENDING' | null
  addSignTask: boolean
  pendingUserIds: string[]
  urgeCount: number
  createdAt: string
  dueDate: string | null
  suspended: boolean
}

export interface TodoTaskQuery {
  page?: number
  size?: number
  processDefinitionKey?: string
  businessKey?: string
  taskName?: string
}

/** 工作流命令统一响应（与后端 WorkflowCommandResult 对齐）。 */
export interface WorkflowCommandResult {
  action: string
  processInstanceId: string
  processDefinitionId: string
  processDefinitionKey: string
  businessKey: string
  taskId: string | null
  taskDefinitionKey: string | null
  targetNode: string | null
  operatorId: string
  assignee: string | null
  ownerId: string | null
  status: string
  comment: string | null
  activeTaskIds: string[]
  pendingUserIds: string[]
  processEnded: boolean
  urgeCount: number
  idempotentReplay: boolean
  operatedAt: string
}

const MAX_IDEMPOTENCY_KEY_LENGTH = 64
const IDEMPOTENCY_KEY_PATTERN = /^[A-Za-z0-9._:-]+$/

function randomToken(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}-${Math.random().toString(36).slice(2, 10)}`
}

export type TaskIdempotencyAction = 'approve' | 'reject' | 'transfer' | 'add-sign'

/**
 * 生成符合后端校验规则的幂等键：1~64 位字母、数字、点、下划线、冒号或短横线。
 */
export function createTaskIdempotencyKey(action: TaskIdempotencyAction): string {
  let key = `web-task-${action}-${randomToken()}`
  if (key.length > MAX_IDEMPOTENCY_KEY_LENGTH || !IDEMPOTENCY_KEY_PATTERN.test(key)) {
    key = key.replace(/[^A-Za-z0-9._:-]/g, '-').slice(0, MAX_IDEMPOTENCY_KEY_LENGTH)
  }
  return key
}

function normalizeComment(comment?: string): string | undefined {
  const trimmed = comment?.trim()
  return trimmed ? trimmed : undefined
}

export function listTodoTasksApi(
  query: TodoTaskQuery = {},
  signal?: AbortSignal,
): Promise<PageResult<TodoTaskItem>> {
  const params = new URLSearchParams()
  if (query.page !== undefined) params.set('page', String(query.page))
  if (query.size !== undefined) params.set('size', String(query.size))
  if (query.processDefinitionKey?.trim()) {
    params.set('processDefinitionKey', query.processDefinitionKey.trim())
  }
  if (query.businessKey?.trim()) params.set('businessKey', query.businessKey.trim())
  if (query.taskName?.trim()) params.set('taskName', query.taskName.trim())
  const search = params.toString()
  return apiRequest<PageResult<TodoTaskItem>>(
    `/workflow/tasks/todo${search ? `?${search}` : ''}`,
    { signal },
  )
}

/** 同意当前待办任务；由后端校验办理人归属、幂等与并发锁。 */
export function approveWorkflowTaskApi(
  taskId: string,
  comment?: string,
  idempotencyKey?: string,
): Promise<WorkflowCommandResult> {
  const normalized = normalizeComment(comment)
  return apiRequest<WorkflowCommandResult>(
    `/workflow/tasks/${encodeURIComponent(taskId)}/approve`,
    {
      method: 'POST',
      body: normalized ? { comment: normalized } : {},
      ...(idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : {}),
    },
  )
}

/**
 * 驳回当前待办任务。
 *
 * <p>不传 targetNode 时后端按“驳回并终止流程实例”处理；批量驳回前 UI 必须明确提示该影响。</p>
 */
export function rejectWorkflowTaskApi(
  taskId: string,
  comment?: string,
  idempotencyKey?: string,
  targetNode?: string,
): Promise<WorkflowCommandResult> {
  const normalized = normalizeComment(comment)
  const target = targetNode?.trim()
  const body: Record<string, string> = {}
  if (normalized) body.comment = normalized
  if (target) body.targetNode = target
  return apiRequest<WorkflowCommandResult>(
    `/workflow/tasks/${encodeURIComponent(taskId)}/reject`,
    {
      method: 'POST',
      body,
      ...(idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : {}),
    },
  )
}

/** 转办当前待办任务给目标用户；目标用户须为启用用户且不能是当前办理人。 */
export function transferWorkflowTaskApi(
  taskId: string,
  targetUser: number,
  comment?: string,
  idempotencyKey?: string,
): Promise<WorkflowCommandResult> {
  const normalized = normalizeComment(comment)
  return apiRequest<WorkflowCommandResult>(
    `/workflow/tasks/${encodeURIComponent(taskId)}/transfer`,
    {
      method: 'POST',
      body: normalized ? { targetUser, comment: normalized } : { targetUser },
      ...(idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : {}),
    },
  )
}

/** 给当前待办任务加签共同办理人；全部参与人同意后任务才会完成。 */
export function addSignWorkflowTaskApi(
  taskId: string,
  users: number[],
  comment?: string,
  idempotencyKey?: string,
): Promise<WorkflowCommandResult> {
  const normalized = normalizeComment(comment)
  return apiRequest<WorkflowCommandResult>(
    `/workflow/tasks/${encodeURIComponent(taskId)}/add-sign`,
    {
      method: 'POST',
      body: normalized ? { users, comment: normalized } : { users },
      ...(idempotencyKey ? { headers: { 'Idempotency-Key': idempotencyKey } } : {}),
    },
  )
}