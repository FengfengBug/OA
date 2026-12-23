import type { Component } from 'vue'
import { ClipboardCheck, FileText, LayoutDashboard, MessagesSquare, Palette } from '@lucide/vue'

export interface ShellNavItem {
  to: string
  label: string
  hint: string
  icon: Component
  keywords: string[]
}

export const shellNavItems: readonly ShellNavItem[] = [
  {
    to: '/dashboard',
    label: '工作台',
    hint: 'Dashboard',
    icon: LayoutDashboard,
    keywords: ['工作台', '首页', 'dashboard', 'home', 'overview'],
  },
  {
    to: '/approvals',
    label: '审批中心',
    hint: 'Approvals',
    icon: ClipboardCheck,
    keywords: ['审批', '待办', '流程', 'approvals', 'workflow', 'tasks'],
  },
  {
    to: '/applications',
    label: '业务单据',
    hint: 'Business',
    icon: FileText,
    keywords: ['单据', '请假', '报销', '采购', '用印', 'applications', 'forms'],
  },
  {
    to: '/collaboration',
    label: '协同办公',
    hint: 'Collaboration',
    icon: MessagesSquare,
    keywords: ['协同', '公告', '会议', '考勤', '文件', 'collaboration', 'notice'],
  },
  {
    to: '/design-system',
    label: '设计系统',
    hint: 'Design System',
    icon: Palette,
    keywords: ['设计系统', '组件', '令牌', '材质', '动画', '展示', 'design', 'system', 'tokens', 'glass', 'ui'],
  },
]