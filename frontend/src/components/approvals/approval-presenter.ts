import type { ApprovalCardProps } from '@/design-system/approval'
import type { TodoTaskItem } from '@/api/workflow'

export type ApprovalViewMode = 'cards' | 'list'

export const APPROVAL_VIEW_MODE_KEY = 'oa.approvals.view-mode'
export const APPROVAL_PAGE_SIZES: Record<ApprovalViewMode, number> = {
  cards: 6,
  list: 10,
}

interface ProcessMeta {
  label: string
  shortLabel: string
}

const PROCESS_META: Record<string, ProcessMeta> = {
  leaveFlow: { label: '请假审批流程', shortLabel: '请假' },
  expenseFlow: { label: '费用报销审批流程', shortLabel: '报销' },
  purchaseFlow: { label: '采购申请审批流程', shortLabel: '采购' },
  sealFlow: { label: '用印申请审批流程', shortLabel: '用印' },
}

export const PROCESS_FILTER_OPTIONS: Array<{ value: string; label: string }> = [
  { value: '', label: '全部流程' },
  { value: 'leaveFlow', label: '请假审批流程' },
  { value: 'expenseFlow', label: '费用报销审批流程' },
  { value: 'purchaseFlow', label: '采购申请审批流程' },
  { value: 'sealFlow', label: '用印申请审批流程' },
]

export interface TodoFlags {
  urged: boolean
  addSign: boolean
  delegated: boolean
  suspended: boolean
}

export interface TodoStats {
  pageCount: number
  urgedCount: number
  specialCount: number
  addSignCount: number
  delegatedCount: number
  suspendedCount: number
}

export function parseViewMode(raw: string | null | undefined): ApprovalViewMode {
  return raw === 'list' ? 'list' : 'cards'
}

export function resolveProcessMeta(item: TodoTaskItem): ProcessMeta {
  const known = PROCESS_META[item.processDefinitionKey]
  const name = item.processDefinitionName?.trim()
  const label = name || known?.label || item.processDefinitionKey?.trim() || '通用审批流程'
  const shortLabel =
    known?.shortLabel ||
    (item.processDefinitionName?.trim() ? item.processDefinitionName.trim().slice(0, 2) : '审批')
  return { label, shortLabel }
}

export function resolveInitiatorName(item: TodoTaskItem): string {
  const name = item.initiatorName?.trim()
  if (name) return name
  const id = item.initiatorId?.trim()
  return id ? `用户 ${id}` : '未知发起人'
}

export function resolveTodoFlags(item: TodoTaskItem): TodoFlags {
  return {
    urged: item.urgeCount > 0,
    addSign: item.addSignTask,
    delegated: item.delegationState === 'PENDING',
    suspended: item.suspended,
  }
}

export function describeTodoFlags(item: TodoTaskItem): string[] {
  const flags = resolveTodoFlags(item)
  const tags: string[] = []
  if (flags.urged) tags.push(`催办 ×${item.urgeCount}`)
  if (flags.addSign) {
    const pending = item.pendingUserIds.length
    tags.push(pending > 0 ? `加签待 ${pending} 人` : '加签')
  }
  if (flags.delegated) tags.push('委派处理中')
  if (flags.suspended) tags.push('流程已挂起')
  return tags
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

/**
 * 格式化 ISO 时间为本地 `YYYY-MM-DD HH:mm`（可选带秒）；非法/空值返回 `—`。
 */
export function formatDateTime(
  value: string | null | undefined,
  options: { seconds?: boolean } = {},
): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  const base = `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
  return options.seconds ? `${base}:${pad2(date.getSeconds())}` : base
}

/** 卡片/表格紧凑时间：`MM-DD HH:mm`。 */
export function formatDateTimeShort(value: string | null | undefined): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return '—'
  return `${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(date.getHours())}:${pad2(date.getMinutes())}`
}

export function summarizeTodoStats(items: TodoTaskItem[]): TodoStats {
  const stats: TodoStats = {
    pageCount: items.length,
    urgedCount: 0,
    specialCount: 0,
    addSignCount: 0,
    delegatedCount: 0,
    suspendedCount: 0,
  }
  for (const item of items) {
    const flags = resolveTodoFlags(item)
    if (flags.urged) stats.urgedCount += 1
    if (flags.addSign || flags.delegated) stats.specialCount += 1
    if (flags.addSign) stats.addSignCount += 1
    if (flags.delegated) stats.delegatedCount += 1
    if (flags.suspended) stats.suspendedCount += 1
  }
  return stats
}

/** 将后端待办任务映射为设计系统 ApprovalCard 的展示属性。 */
export function toApprovalCard(item: TodoTaskItem): ApprovalCardProps {
  const meta = resolveProcessMeta(item)
  const flagTags = describeTodoFlags(item)
  const applicant = resolveInitiatorName(item)
  return {
    id: item.businessKey,
    title: meta.label,
    applicant,
    type: meta.shortLabel,
    summary: `当前节点「${item.taskName || item.taskDefinitionKey}」· 业务标识 ${item.businessKey}`,
    submittedAt: formatDateTime(item.createdAt),
    status: 'pending',
    priority: item.urgeCount > 0 ? 'urgent' : 'normal',
    ...(flagTags.length > 0 ? { tags: flagTags } : {}),
    avatarText: applicant.slice(0, 2),
    showActions: true,
    clickable: true,
    blur: false,
  }
}