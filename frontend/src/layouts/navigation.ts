import type { Component } from 'vue'
import {
  BookOpen,
  CalendarDays,
  Circle,
  ClipboardCheck,
  Clock3,
  FileText,
  FileSpreadsheet,
  Files,
  FolderOpen,
  FolderTree,
  KeyRound,
  LayoutDashboard,
  LayoutGrid,
  ListTree,
  Megaphone,
  MessagesSquare,
  Palette,
  Settings,
  ShieldCheck,
  UserCog,
  Users,
} from '@lucide/vue'
import type { MenuNode } from '@/api/types'
import { isNavigableMenu, normalizeMenuPath } from '@/router/menuRegistry'

export interface ShellNavItem {
  to: string
  label: string
  hint: string
  icon: Component
  keywords: string[]
}

export interface ShellNavGroup {
  key: string
  label: string | null
  items: ShellNavItem[]
}

/** 图标注册表：sys_menu.icon 填 Lucide 图标组件名（PascalCase），未命中回退 Circle。 */
const ICON_MAP: Record<string, Component> = {
  BookOpen,
  CalendarDays,
  Circle,
  ClipboardCheck,
  Clock3,
  FileText,
  FileSpreadsheet,
  Files,
  FolderOpen,
  FolderTree,
  KeyRound,
  LayoutDashboard,
  LayoutGrid,
  ListTree,
  Megaphone,
  MessagesSquare,
  Palette,
  Settings,
  ShieldCheck,
  UserCog,
  Users,
}

export function resolveMenuIcon(name: string | null | undefined): Component {
  if (!name) return Circle
  return ICON_MAP[name.trim()] ?? Circle
}

function toNavItem(menu: MenuNode): ShellNavItem {
  const to = normalizeMenuPath(menu.path) ?? '/'
  const hint = to.replace(/^\//, '').replaceAll('/', ' / ')
  return {
    to,
    label: menu.name,
    hint,
    icon: resolveMenuIcon(menu.icon),
    keywords: [menu.name, to, hint, menu.component ?? '', menu.permission ?? ''].filter(Boolean),
  }
}

function collectNavigable(
  nodes: MenuNode[],
  out: ShellNavItem[],
  seenPaths: Set<string>,
): void {
  for (const node of nodes) {
    if (isNavigableMenu(node)) {
      const item = toNavItem(node)
      if (!seenPaths.has(item.to)) {
        seenPaths.add(item.to)
        out.push(item)
      }
    } else if (node.type === 'M') {
      collectNavigable(node.children, out, seenPaths)
    }
  }
}

/**
 * 将后端菜单树转换为侧栏分组：根级 C 菜单归入无标题分组，根级 M 目录各成一组（子菜单递归展开）。
 */
export function buildNavGroups(menus: MenuNode[]): ShellNavGroup[] {
  const groups: ShellNavGroup[] = []
  const rootItems: ShellNavItem[] = []
  const seenPaths = new Set<string>()

  for (const node of menus) {
    if (isNavigableMenu(node)) {
      const item = toNavItem(node)
      if (!seenPaths.has(item.to)) {
        seenPaths.add(item.to)
        rootItems.push(item)
      }
    } else if (node.type === 'M') {
      const items: ShellNavItem[] = []
      collectNavigable(node.children, items, seenPaths)
      if (items.length > 0) {
        groups.push({ key: `menu-${node.id}`, label: node.name, items })
      }
    }
  }

  if (rootItems.length > 0) {
    groups.unshift({ key: 'root', label: null, items: rootItems })
  }
  return groups
}

/** 扁平化全部可导航菜单（按侧栏顺序），供命令面板与首页跳转使用。 */
export function flattenNavItems(menus: MenuNode[]): ShellNavItem[] {
  return buildNavGroups(menus).flatMap((group) => group.items)
}