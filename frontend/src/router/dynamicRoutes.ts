import type { RouteRecordRaw, Router } from 'vue-router'
import type { MenuNode } from '@/api/types'
import { getMenuViewDefinition, isNavigableMenu, normalizeMenuPath } from './menuRegistry'

interface DynamicRouteEntry {
  name: string
  path: string
  route: RouteRecordRaw
}

let installedRouteNames: string[] = []
let installedSignature = ''

function collectRoutes(nodes: MenuNode[], out: MenuNode[]): void {
  for (const node of nodes) {
    if (isNavigableMenu(node)) {
      out.push(node)
    } else if (node.type === 'M') {
      collectRoutes(node.children, out)
    }
  }
}

function routeSignature(nodes: MenuNode[]): string {
  return nodes
    .map((node) =>
      [node.id, node.name, node.path, node.component, node.icon, node.permission, node.sortOrder].join('|'),
    )
    .join(';')
}

function buildEntries(menus: MenuNode[]): DynamicRouteEntry[] {
  const navigable: MenuNode[] = []
  collectRoutes(menus, navigable)

  const entries: DynamicRouteEntry[] = []
  const seenPaths = new Set<string>()
  for (const menu of navigable) {
    const fullPath = normalizeMenuPath(menu.path)
    const definition = getMenuViewDefinition(menu.component)
    if (!fullPath || !definition || seenPaths.has(fullPath)) continue
    seenPaths.add(fullPath)

    const name = `menu-${menu.id}`
    const routePath = fullPath.replace(/^\//, '')
    const route: RouteRecordRaw = {
      path: routePath,
      name,
      component: definition.component,
      ...(definition.props ? { props: definition.props } : {}),
      meta: {
        title: menu.name,
        menuId: menu.id,
        icon: menu.icon ?? undefined,
        permission: menu.permission ?? undefined,
        fromMenu: true,
      },
    }
    entries.push({ name, path: fullPath, route })
  }
  return entries
}

/**
 * 同步后端菜单对应的动态路由（挂载在 AppShell 的 shell 路由下）。
 * 返回是否发生了路由结构变更，供路由守卫判断是否需要重新解析当前地址。
 */
export function syncDynamicRoutes(router: Router, menus: MenuNode[]): boolean {
  const navigable: MenuNode[] = []
  collectRoutes(menus, navigable)
  const signature = routeSignature(navigable)
  const entries = buildEntries(menus)

  if (signature === installedSignature && installedRouteNames.length === entries.length) {
    return false
  }

  resetDynamicRoutes(router)
  for (const entry of entries) {
    router.addRoute('shell', entry.route)
    installedRouteNames.push(entry.name)
  }
  installedSignature = signature
  return true
}

/** 移除全部动态路由（退出登录或重新同步前调用）。 */
export function resetDynamicRoutes(router: Router): void {
  for (const name of installedRouteNames) {
    if (router.hasRoute(name)) {
      router.removeRoute(name)
    }
  }
  installedRouteNames = []
  installedSignature = ''
}