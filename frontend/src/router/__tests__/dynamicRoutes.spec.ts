// @vitest-environment happy-dom
import { afterEach, describe, expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'
import type { MenuNode } from '@/api/types'
import { resetDynamicRoutes, syncDynamicRoutes } from '../dynamicRoutes'

const Dummy = { template: '<div />' }

function makeMenu(overrides: Partial<MenuNode> = {}): MenuNode {
  return {
    id: 101,
    parentId: 0,
    name: '数据看板',
    type: 'C',
    path: '/dashboard',
    component: 'dashboard/index',
    redirect: null,
    permission: 'dashboard:metrics:view',
    icon: 'LayoutDashboard',
    sortOrder: 1,
    visible: 1,
    children: [],
    ...overrides,
  }
}

function makeRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      {
        path: '/',
        name: 'shell',
        component: Dummy,
        children: [
          { path: '', name: 'home', component: Dummy },
          { path: 'forbidden', name: 'forbidden', component: Dummy },
          { path: ':pathMatch(.*)*', name: 'not-found', component: Dummy },
        ],
      },
    ],
  })
}

let router: Router | null = null

afterEach(() => {
  if (router) {
    resetDynamicRoutes(router)
    router = null
  }
})

describe('syncDynamicRoutes', () => {
  it('registers navigable child menus under the shell and exposes route metadata', () => {
    router = makeRouter()
    const menus: MenuNode[] = [
      makeMenu({
        id: 100,
        name: '工作台',
        type: 'M',
        path: '/workspace',
        component: null,
        permission: null,
        icon: 'FolderTree',
        children: [
          makeMenu(),
          makeMenu({
            id: 102,
            parentId: 100,
            name: '流程审批',
            path: '/approvals',
            component: 'approvals/index',
            permission: 'approval:task:list',
            icon: 'ClipboardCheck',
            sortOrder: 2,
          }),
          // 重复路径只注册第一个
          makeMenu({ id: 109, name: '重复看板', path: '/dashboard' }),
        ],
      }),
    ]

    expect(syncDynamicRoutes(router, menus)).toBe(true)
    expect(router.hasRoute('menu-101')).toBe(true)
    expect(router.hasRoute('menu-102')).toBe(true)
    expect(router.hasRoute('menu-109')).toBe(false)

    const dashboard = router.resolve('/dashboard')
    expect(dashboard.name).toBe('menu-101')
    expect(dashboard.meta).toMatchObject({
      title: '数据看板',
      menuId: 101,
      icon: 'LayoutDashboard',
      permission: 'dashboard:metrics:view',
      fromMenu: true,
    })
    expect(router.resolve('/approvals').name).toBe('menu-102')
  })

  it('returns false when the same menu structure is synchronized again', () => {
    router = makeRouter()
    const menus = [makeMenu()]

    expect(syncDynamicRoutes(router, menus)).toBe(true)
    expect(syncDynamicRoutes(router, menus)).toBe(false)
    expect(syncDynamicRoutes(router, [makeMenu()])).toBe(false)
  })

  it('replaces previously registered routes when menus change', () => {
    router = makeRouter()
    const initial = [makeMenu(), makeMenu({ id: 102, name: '流程审批', path: '/approvals', component: 'approvals/index' })]
    expect(syncDynamicRoutes(router, initial)).toBe(true)

    const changed = [
      makeMenu({ id: 103, name: '设计系统', path: '/design-system', component: 'design-system/index' }),
    ]
    expect(syncDynamicRoutes(router, changed)).toBe(true)
    expect(router.hasRoute('menu-101')).toBe(false)
    expect(router.hasRoute('menu-102')).toBe(false)
    expect(router.hasRoute('menu-103')).toBe(true)
    expect(router.resolve('/design-system').name).toBe('menu-103')
    expect(router.resolve('/dashboard').name).toBe('not-found')
  })

  it('skips invalid, reserved, duplicate, non-navigable and unknown-component menus', () => {
    router = makeRouter()
    const menus: MenuNode[] = [
      makeMenu({ id: 201, type: 'F', path: null, component: null, permission: 'dashboard:metrics:view' }),
      makeMenu({ id: 202, type: 'M', path: '/empty-dir', component: null }),
      makeMenu({ id: 203, path: '/login', component: 'dashboard/index' }),
      makeMenu({ id: 204, path: '/forbidden', component: 'dashboard/index' }),
      makeMenu({ id: 205, path: 'https://evil.example/x', component: 'dashboard/index' }),
      makeMenu({ id: 206, path: '/dashboard', component: 'unknown/index' }),
      makeMenu({ id: 207, path: '/dashboard?tab=1', component: 'dashboard/index' }),
    ]

    expect(syncDynamicRoutes(router, menus)).toBe(false)
    expect(router.hasRoute('menu-201')).toBe(false)
    expect(router.hasRoute('menu-203')).toBe(false)
    expect(router.hasRoute('menu-206')).toBe(false)
  })

  it('normalizes paths without a leading slash and supports root-level menu entries', () => {
    router = makeRouter()
    const menus = [makeMenu({ id: 301, path: 'design-system', component: 'design-system/index' })]

    expect(syncDynamicRoutes(router, menus)).toBe(true)
    const resolved = router.resolve('/design-system')
    expect(resolved.name).toBe('menu-301')
    expect(resolved.meta.title).toBe('数据看板')
  })

  it('resetDynamicRoutes removes every installed route and allows clean re-sync', () => {
    router = makeRouter()
    const menus = [makeMenu(), makeMenu({ id: 102, path: '/approvals', component: 'approvals/index' })]
    syncDynamicRoutes(router, menus)

    resetDynamicRoutes(router)
    expect(router.hasRoute('menu-101')).toBe(false)
    expect(router.hasRoute('menu-102')).toBe(false)

    // 重复 reset 安全
    resetDynamicRoutes(router)
    expect(syncDynamicRoutes(router, menus)).toBe(true)
    expect(router.hasRoute('menu-101')).toBe(true)
  })
})