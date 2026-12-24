export type ApprovalStatus = 'pending' | 'approved' | 'rejected' | 'withdrawn'

export type ApprovalPriority = 'normal' | 'urgent'

export interface ApprovalCardProps {
  id?: string | number
  title: string
  applicant: string
  department?: string
  type?: string
  amount?: string | number
  summary?: string
  submittedAt?: string
  status?: ApprovalStatus
  priority?: ApprovalPriority
  tags?: string[]
  avatarText?: string
  showActions?: boolean
  clickable?: boolean
  /** 是否启用背景模糊；同屏多张卡片列表建议关闭，保持实色可读性与性能预算 */
  blur?: boolean
}