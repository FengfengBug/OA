import { apiRequest } from './http'
import type { MenuNode } from './types'

/** 系统菜单只读查询：后端要求 system:menu:list 按钮权限，无权限返回 403。 */
export function getSystemMenusApi(): Promise<MenuNode[]> {
  return apiRequest<MenuNode[]>('/system/menus')
}