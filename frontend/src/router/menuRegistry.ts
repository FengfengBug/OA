import type { Component } from 'vue'
import type { MenuNode } from '@/api/types'

type LazyPage = () => Promise<{ default: Component }>

export interface MenuViewDefinition {
  component: LazyPage
  props?: Record<string, unknown>
}

/**
 * 动态路由组件白名单：sys_menu.component 只能映射到此处登记的页面，
 * 后端数据无法注入任意模块路径。
 *
 * 约定：component 值使用「模块/页面/index」形式，例如 dashboard/index。
 */
const MENU_VIEWS: Record<string, MenuViewDefinition> = {
  'dashboard/index': {
    component: () => import('@/views/DashboardView.vue'),
  },
  'approvals/index': {
    component: () => import('@/views/ApprovalCenterView.vue'),
  },
  'applications/index': {
    component: () => import('@/views/ApplicationStartView.vue'),
  },
  'forms/index': {
    component: () => import('@/views/DynamicFormLabView.vue'),
  },
  'collaboration/index': {
    component: () => import('@/views/AnnouncementCenterView.vue'),
  },
  'announcements/index': {
    component: () => import('@/views/AnnouncementCenterView.vue'),
  },
  'meetings/index': {
    component: () => import('@/views/MeetingRoomView.vue'),
  },
  'meeting-rooms/index': {
    component: () => import('@/views/MeetingRoomView.vue'),
  },
  'attendance/index': {
    component: () => import('@/views/AttendanceView.vue'),
  },
  'attendance-records/index': {
    component: () => import('@/views/AttendanceView.vue'),
  },
  'files/index': {
    component: () => import('@/views/FileCenterView.vue'),
  },
  'file-center/index': {
    component: () => import('@/views/FileCenterView.vue'),
  },
  'design-system/index': {
    component: () => import('@/views/DesignSystemView.vue'),
  },
  'system/access/index': {
    component: () => import('@/views/SystemAccessView.vue'),
  },
}

const RESERVED_PATHS = new Set(['/', '/login', '/forbidden'])

export function getMenuViewDefinition(component: string | null | undefined): MenuViewDefinition | null {
  if (!component) return null
  return MENU_VIEWS[component] ?? null
}

/** 规范化 sys_menu.path 为以 / 开头的站内路径；非法或保留路径返回 null。 */
export function normalizeMenuPath(path: string | null | undefined): string | null {
  if (!path) return null
  const trimmed = path.trim()
  if (!trimmed || trimmed.includes('://')) return null
  const normalized = trimmed.startsWith('/') ? trimmed : `/${trimmed}`
  if (RESERVED_PATHS.has(normalized)) return null
  if (normalized.startsWith('/login/') || normalized.startsWith('/forbidden/')) return null
  if (normalized.includes('?') || normalized.includes('#')) return null
  return normalized
}

/** 菜单是否可作为前端页面路由与侧栏入口。 */
export function isNavigableMenu(menu: MenuNode): boolean {
  return (
    menu.type === 'C' &&
    normalizeMenuPath(menu.path) !== null &&
    getMenuViewDefinition(menu.component) !== null
  )
}