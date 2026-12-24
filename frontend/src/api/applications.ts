import { apiRequest } from './http'

export type ApplicationType = 'leave' | 'expense' | 'purchase' | 'seal'

export interface CreateLeaveApplicationPayload {
  leaveType: string
  startDate: string
  endDate: string
  startPeriod: string
  endPeriod: string
  reason: string
  contactPhone?: string
  handoverRemark?: string
}

export interface ExpenseItemPayload {
  expenseDate: string
  category: string
  description: string
  amount: number
  remark?: string
}

export interface CreateExpenseApplicationPayload {
  title: string
  remark?: string
  items: ExpenseItemPayload[]
}

export interface PurchaseItemPayload {
  itemName: string
  specification?: string
  unit: string
  quantity: number
  unitPrice: number
  remark?: string
}

export interface CreatePurchaseApplicationPayload {
  title: string
  remark?: string
  items: PurchaseItemPayload[]
}

export interface CreateSealApplicationPayload {
  title: string
  sealType: string
  documentName: string
  copies: number
  useDate: string
  contractAmount?: number
  counterparty?: string
  remark?: string
}

/** 发起申请请求体（按类型区分，映射后端 §4.20–§4.23）。 */
export type ApplicationPayload =
  | CreateLeaveApplicationPayload
  | CreateExpenseApplicationPayload
  | CreatePurchaseApplicationPayload
  | CreateSealApplicationPayload

/** 提交成功后的申请详情摘要（覆盖四类业务详情中本页展示所需字段）。 */
export interface ApplicationDetailSummary {
  id: number
  applyNo: string
  archiveNo?: string | null
  status: string
  processDefinitionKey?: string | null
  processInstanceId?: string | null
  // 请假
  leaveType?: string
  startDate?: string
  endDate?: string
  totalDays?: number
  // 报销 / 采购
  title?: string
  totalAmount?: number
  // 用印
  sealType?: string
  documentName?: string
  copies?: number
  useDate?: string
  contractAmount?: number
}

export interface ApplicationSubmitResponse {
  idempotentReplay: boolean
  application: ApplicationDetailSummary
}

const APPLICATION_PATHS: Record<ApplicationType, string> = {
  leave: '/leave/applications',
  expense: '/expenses/applications',
  purchase: '/purchases/applications',
  seal: '/seals/applications',
}

const MAX_IDEMPOTENCY_KEY_LENGTH = 64
const IDEMPOTENCY_KEY_PATTERN = /^[A-Za-z0-9._:-]+$/

function randomToken(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}-${Math.random().toString(36).slice(2, 10)}`
}

/** 生成符合后端规则的幂等键：web-apply-<type>-<uuid>，仅含字母/数字/点/下划线/冒号/短横线，≤64 位。 */
export function createApplicationIdempotencyKey(type: ApplicationType): string {
  let key = `web-apply-${type}-${randomToken()}`
  if (key.length > MAX_IDEMPOTENCY_KEY_LENGTH || !IDEMPOTENCY_KEY_PATTERN.test(key)) {
    key = key.replace(/[^A-Za-z0-9._:-]/g, '-').slice(0, MAX_IDEMPOTENCY_KEY_LENGTH)
  }
  return key
}

/**
 * 提交申请并启动审批流程。
 * 四类申请均要求权限 `business:<type>:create`，并携带 `Idempotency-Key` 防止重复提交。
 */
export function submitApplicationApi(
  type: ApplicationType,
  payload: ApplicationPayload,
  idempotencyKey?: string,
): Promise<ApplicationSubmitResponse> {
  const path = APPLICATION_PATHS[type]
  return apiRequest<ApplicationSubmitResponse>(path, {
    method: 'POST',
    body: payload,
    headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined,
  })
}