// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api/http'
import type { CurrentUserResponse, MenuNode } from '@/api/types'

const mocks = vi.hoisted(() => ({
  loginApi: vi.fn(),
  logoutApi: vi.fn(),
  getMeApi: vi.fn(),
  getMyMenusApi: vi.fn(),
}))

vi.mock('@/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api')>()
  return {
    ...actual,
    loginApi: mocks.loginApi,
    logoutApi: mocks.logoutApi,
    getMeApi: mocks.getMeApi,
    getMyMenusApi: mocks.getMyMenusApi,
  }
})

vi.mock('@/design-system/scroll', () => ({
  resizeSmoothScroll: vi.fn(),
  scrollTo: vi.fn(),
  scrollToTop: vi.fn(),
}))

vi.mock('@/layouts/AppShell.vue', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    default: defineComponent({
      name: 'AppShellStub',
      setup() {
        return () => h('div', 'shell')
      },
    }),
  }
})

// 路由守卫测试只关心重定向/动态路由解析，使用轻量 stub 避免加载 ECharts/设计系统等重型视图
const stubView = vi.hoisted(() => ({ default: { template: '<div />' } }))
vi.mock('@/views/LoginView.vue', () => stubView)
vi.mock('@/views/ForbiddenView.vue', () => stubView)
vi.mock('@/views/NotFoundView.vue', () => stubView)
vi.mock('@/views/DashboardView.vue', () => stubView)
vi.mock('@/views/ApprovalCenterView.vue', () => stubView)
vi.mock('@/views/DesignSystemView.vue', () => stubView)

import router from '../index'
import { resetDynamicRoutes } from '../dynamicRoutes'
import { clearSession, setSession } from '@/api/session'

const USER = {
  id: 2001,
  username: 'e2e_admin',
  realName: '谢雨峰',
  nickname: null,
  avatarUrl: null,
  deptId: 101,
  deptName: '人工智能学院',
  roles: ['ADMIN'],
}

const MENUS: MenuNode[] = [
  {
    id: 100,
    parentId: 0,
    name: '工作台',
    type: 'M',
    path: '/workspace',
    component: null,
    redirect: '/dashboard',
    permission: null,
    icon: 'FolderTree',
    sortOrder: 1,
    visible: 1,
    children: [
      {
        id: 101,
        parentId: 100,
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
      },
      {
        id: 102,
        parentId: 100,
        name: '流程审批',
        type: 'C',
        path: '/approvals',
        component: 'approvals/index',
        redirect: null,
        permission: 'approval:task:list',
        icon: 'ClipboardCheck',
        sortOrder: 2,
        visible: 1,
        children: [],
      },
    ],
  },
]

const ME_RESPONSE: CurrentUserResponse = {
  user: USER,
  permissions: ['dashboard:metrics:view', 'approval:task:list'],
}

let sequence = 0

async function resetLocation() {
  clearSession()
  setActivePinia(createPinia())
  resetDynamicRoutes(router)
  await router.replace({ path: '/login', query: { _t: String(++sequence) } })
}

function authenticate() {
  setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
}

beforeEach(async () => {
  vi.clearAllMocks()
  window.localStorage.clear()
  mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
  mocks.getMyMenusApi.mockResolvedValue(MENUS)
  await resetLocation()
})

afterEach(() => {
  resetDynamicRoutes(router)
})

describe('router authentication and dynamic route guard', () => {
  it('redirects unauthenticated visitors to login with the original full path', async () => {
    await router.push('/approvals?tab=todo')

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.redirect).toBe('/approvals?tab=todo')
    expect(mocks.getMeApi).not.toHaveBeenCalled()
  })

  it('omits the redirect query for the root path', async () => {
    await router.push('/')

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.redirect).toBeUndefined()
  })

  it('loads context for authenticated root visits and jumps to the first accessible menu', async () => {
    authenticate()

    await router.push('/')

    expect(mocks.getMeApi).toHaveBeenCalledTimes(1)
    expect(mocks.getMyMenusApi).toHaveBeenCalledTimes(1)
    expect(router.currentRoute.value.path).toBe('/dashboard')
    expect(router.currentRoute.value.name).toBe('menu-101')
    expect(router.hasRoute('menu-102')).toBe(true)
  })

  it('falls back to the forbidden page when the account has no navigable menus', async () => {
    authenticate()
    mocks.getMyMenusApi.mockResolvedValue([])

    await router.push('/')

    expect(router.currentRoute.value.path).toBe('/forbidden')
    expect(router.currentRoute.value.name).toBe('forbidden')
  })

  it('redirects authenticated login visits to the requested safe page', async () => {
    authenticate()

    await router.push('/login?redirect=/approvals%3Ftab%3Dtodo')

    expect(router.currentRoute.value.path).toBe('/approvals')
    expect(router.currentRoute.value.name).toBe('menu-102')
    expect(router.currentRoute.value.query.tab).toBe('todo')
  })

  it.each(['//evil.example/phish', '/forbidden', '/not-found', '/login', '/'])(
    'rejects unsafe or unusable login redirect %j and uses the first accessible menu',
    async (redirect) => {
      authenticate()

      await router.push({ path: '/login', query: { redirect } })

      expect(router.currentRoute.value.path).toBe('/dashboard')
      expect(router.currentRoute.value.name).toBe('menu-101')
    },
  )

  it('re-resolves the current path after dynamic routes are registered on first visit', async () => {
    authenticate()

    await router.push('/approvals?tab=todo')

    expect(router.currentRoute.value.path).toBe('/approvals')
    expect(router.currentRoute.value.name).toBe('menu-102')
    expect(router.currentRoute.value.query.tab).toBe('todo')
    expect(mocks.getMeApi).toHaveBeenCalledTimes(1)
  })

  it('redirects to login with the original path when context loading fails', async () => {
    authenticate()
    mocks.getMeApi.mockRejectedValue(new ApiError('登录已过期', 401, null))

    await router.push('/approvals?tab=todo')

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.redirect).toBe('/approvals?tab=todo')
  })

  it('resolves authenticated unknown paths to the not-found route without looping', async () => {
    authenticate()

    await router.push('/does-not-exist?from=smoke')

    expect(router.currentRoute.value.name).toBe('not-found')
    expect(router.currentRoute.value.fullPath).toBe('/does-not-exist?from=smoke')
    expect(router.currentRoute.value.matched[0]?.name).toBe('shell')
  })

  it('keeps public login accessible for unauthenticated visitors', async () => {
    await router.push('/login?redirect=/dashboard')

    expect(router.currentRoute.value.name).toBe('login')
    expect(router.currentRoute.value.query.redirect).toBe('/dashboard')
    expect(mocks.getMeApi).not.toHaveBeenCalled()
  })

  it('short-circuits context loading when the store is already loaded', async () => {
    authenticate()
    await router.push('/dashboard')
    const loadCount = mocks.getMeApi.mock.calls.length

    await router.push('/approvals')

    expect(mocks.getMeApi).toHaveBeenCalledTimes(loadCount)
    expect(router.currentRoute.value.name).toBe('menu-102')
  })
})