import type { TaskIdempotencyAction } from '@/api/workflow'

export type ApprovalAction = TaskIdempotencyAction

export type RejectTargetMode = 'terminate' | 'return'

export interface ApprovalActionPayload {
  action: ApprovalAction
  taskId: string
  comment?: string
  /** 仅 reject + return 模式存在 */
  targetNode?: string
  /** 仅 transfer 存在 */
  targetUser?: number
  /** 仅 add-sign 存在 */
  users?: number[]
}

export interface ApprovalActionMeta {
  value: ApprovalAction
  label: string
  shortDescription: string
  permission: string
}

export const APPROVAL_ACTIONS: ApprovalActionMeta[] = [
  {
    value: 'approve',
    label: '同意',
    shortDescription: '推进流程至下一节点',
    permission: 'workflow:task:approve',
  },
  {
    value: 'reject',
    label: '驳回',
    shortDescription: '终止流程或退回指定节点',
    permission: 'workflow:task:reject',
  },
  {
    value: 'transfer',
    label: '转办',
    shortDescription: '将任务交由其他用户办理',
    permission: 'workflow:task:transfer',
  },
  {
    value: 'add-sign',
    label: '加签',
    shortDescription: '邀请其他用户共同审批',
    permission: 'workflow:task:add-sign',
  },
]

export const APPROVAL_ACTION_PHRASES: Record<ApprovalAction, string[]> = {
  approve: [
    '同意，资料齐全。',
    '情况属实，同意办理。',
    '同意，请按流程继续。',
    '同意，金额核对无误。',
  ],
  reject: [
    '资料不全，请补充后重新提交。',
    '明细与申请不符，请核对后重提。',
    '不符合相关规定，不予通过。',
    '请补充说明后重新提交。',
  ],
  transfer: ['出差期间，请代为处理。', '请协助处理本项审批。', '请优先处理，谢谢。'],
  'add-sign': ['请共同复核并给出意见。', '请协助审核相关材料。', '情况紧急，请优先会签。'],
}

export const MAX_COMMENT_LENGTH = 1000
export const MAX_TARGET_NODE_LENGTH = 128
export const MAX_ADD_SIGN_USERS = 20

/** 解析正整数用户 ID；无效（空、非数字、小数、<=0、超过安全整数）返回 null。 */
export function parsePositiveUserId(raw: string): number | null {
  const trimmed = raw.trim()
  if (!/^[1-9]\d*$/.test(trimmed)) return null
  const parsed = Number(trimmed)
  if (!Number.isSafeInteger(parsed)) return null
  return parsed
}

/**
 * 解析加签用户输入（支持逗号、空格、分号分隔）：去重并保留出现顺序，同时收集非法片段。
 */
export function parseSignUserTokens(raw: string): { ids: number[]; invalidTokens: string[] } {
  const tokens = raw
    .split(/[\s,，;；、]+/)
    .map((token) => token.trim())
    .filter((token) => token.length > 0)
  const ids: number[] = []
  const seen = new Set<number>()
  const invalidTokens: string[] = []
  for (const token of tokens) {
    const id = parsePositiveUserId(token)
    if (id === null) {
      invalidTokens.push(token)
      continue
    }
    if (!seen.has(id)) {
      seen.add(id)
      ids.push(id)
    }
  }
  return { ids, invalidTokens }
}