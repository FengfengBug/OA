// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api/http'
import type { MenuNode, UserProfile } from '@/api/types'
import type { AuthTokenResponse, CurrentUserResponse } from '@/api/types'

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

import { clearSession, getSession, setSession } from '@/api/session'
import { useAuthStore } from '../auth'

const USER: UserProfile = {
  id: 2001,
  username: 'e2e_admin',
  realName: '谢雨峰',
  nickname: '阿峰',
  avatarUrl: null,
  deptId: 101,
  deptName: '人工智能学院',
  roles: ['ADMIN', 'DEPT_MANAGER'],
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

const TOKEN_RESPONSE: AuthTokenResponse = {
  tokenType: 'Bearer',
  accessToken: 'access-token-1',
  refreshToken: 'refresh-token-1',
  expiresIn: 1800,
  user: USER,
}

const ME_RESPONSE: CurrentUserResponse = {
  user: USER,
  permissions: ['dashboard:metrics:view', 'approval:task:list', 'system:user:create'],
}

beforeEach(() => {
  vi.clearAllMocks()
  window.localStorage.clear()
  clearSession()
  setActivePinia(createPinia())
})

describe('useAuthStore', () => {
  it('starts unauthenticated with safe defaults', async () => {
    const auth = useAuthStore()

    expect(auth.isAuthenticated).toBe(false)
    expect(auth.loaded).toBe(false)
    expect(auth.displayName).toBe('未登录')
    expect(auth.userSubtitle).toBe('')
    expect(auth.avatarText).toBe('未')
    expect(auth.firstAccessiblePath).toBe('/forbidden')
    expect(auth.navGroups).toEqual([])
    expect(auth.navItems).toEqual([])
    expect(await auth.ensureContext()).toBe(false)
    expect(mocks.getMeApi).not.toHaveBeenCalled()
    expect(mocks.getMyMenusApi).not.toHaveBeenCalled()
  })

  it('checks exact trimmed permissions, any-of permissions and role codes', async () => {
    const auth = useAuthStore()
    auth.permissions = ['dashboard:metrics:view', 'system:user:create']
    auth.user = USER

    expect(auth.hasPermission('dashboard:metrics:view')).toBe(true)
    expect(auth.hasPermission(' system:user:create ')).toBe(true)
    expect(auth.hasPermission('system:user:create')).toBe(true)
    expect(auth.hasPermission('SYSTEM:USER:CREATE')).toBe(false)
    expect(auth.hasPermission('system:user:delete')).toBe(false)
    expect(auth.hasPermission('   ')).toBe(false)
    expect(auth.hasPermission('')).toBe(false)
    expect(auth.hasAnyPermission(['missing', 'dashboard:metrics:view'])).toBe(true)
    expect(auth.hasAnyPermission(['missing', 'other'])).toBe(false)
    expect(auth.hasAnyPermission([])).toBe(false)
    expect(auth.hasRole('ADMIN')).toBe(true)
    expect(auth.hasRole('DEPT_MANAGER')).toBe(true)
    expect(auth.hasRole('GUEST')).toBe(false)
    expect(auth.hasRole('')).toBe(false)
  })

  it('deduplicates concurrent ensureContext loads and computes navigation state', async () => {
    let resolveMe: (value: CurrentUserResponse) => void = () => undefined
    let resolveMenus: (value: MenuNode[]) => void = () => undefined
    mocks.getMeApi.mockReturnValue(
      new Promise<CurrentUserResponse>((resolve) => {
        resolveMe = resolve
      }),
    )
    mocks.getMyMenusApi.mockReturnValue(
      new Promise<MenuNode[]>((resolve) => {
        resolveMenus = resolve
      }),
    )
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
    const auth = useAuthStore()
    expect(auth.isAuthenticated).toBe(true)

    const first = auth.ensureContext()
    const second = auth.ensureContext()
    expect(mocks.getMeApi).toHaveBeenCalledTimes(1)
    expect(mocks.getMyMenusApi).toHaveBeenCalledTimes(1)

    resolveMe(ME_RESPONSE)
    resolveMenus(MENUS)
    expect(await Promise.all([first, second])).toEqual([true, true])

    expect(auth.loaded).toBe(true)
    expect(auth.user).toEqual(USER)
    expect(auth.permissions).toEqual(ME_RESPONSE.permissions)
    expect(auth.menus).toEqual(MENUS)
    expect(auth.navGroups).toHaveLength(1)
    expect(auth.navGroups[0]?.label).toBe('工作台')
    expect(auth.navItems.map((item) => item.to)).toEqual(['/dashboard', '/approvals'])
    expect(auth.firstAccessiblePath).toBe('/dashboard')
    expect(auth.displayName).toBe('谢雨峰')
    expect(auth.userSubtitle).toBe('人工智能学院')
    expect(auth.avatarText).toBe('谢')

    // 已加载且有用户时短路
    expect(await auth.ensureContext()).toBe(true)
    expect(mocks.getMeApi).toHaveBeenCalledTimes(1)

    // reloadContext 强制重新加载
    mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    expect(await auth.reloadContext()).toBe(true)
    expect(mocks.getMeApi).toHaveBeenCalledTimes(2)
  })

  it('falls back through nickname, username, roles and no accessible menu', async () => {
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
    mocks.getMeApi.mockResolvedValue({
      user: {
        ...USER,
        realName: '  ',
        nickname: ' 阿峰 ',
        deptName: '',
        roles: ['ADMIN', 'DEPT_MANAGER'],
      },
      permissions: [],
    })
    mocks.getMyMenusApi.mockResolvedValue([])
    const auth = useAuthStore()

    expect(await auth.ensureContext()).toBe(true)
    expect(auth.displayName).toBe('阿峰')
    expect(auth.avatarText).toBe('阿')
    expect(auth.userSubtitle).toBe('ADMIN · DEPT_MANAGER')
    expect(auth.firstAccessiblePath).toBe('/forbidden')

    auth.user = { ...USER, realName: '', nickname: null, deptName: null, roles: [] }
    expect(auth.displayName).toBe('e2e_admin')
    expect(auth.userSubtitle).toBe('e2e_admin')
  })

  it('clears the session when context loading returns 401 but preserves it on other errors', async () => {
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
    mocks.getMeApi.mockRejectedValue(new ApiError('登录已过期', 401, null))
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    const auth = useAuthStore()

    expect(await auth.ensureContext()).toBe(false)
    expect(getSession()).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.loaded).toBe(false)

    setSession({ accessToken: 'access-2', refreshToken: 'refresh-2' })
    mocks.getMeApi.mockRejectedValue(new ApiError('服务暂时不可用', 503, null))
    expect(await auth.ensureContext()).toBe(false)
    expect(getSession()).toEqual({ accessToken: 'access-2', refreshToken: 'refresh-2' })
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.loaded).toBe(false)
  })

  it('logs in, stores the session, trims the username and loads the permission context', async () => {
    mocks.loginApi.mockResolvedValue(TOKEN_RESPONSE)
    mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    const auth = useAuthStore()

    await auth.login('  e2e_admin  ', 'DashE2e#2026')

    expect(mocks.loginApi).toHaveBeenCalledWith('e2e_admin', 'DashE2e#2026')
    expect(getSession()).toEqual({
      accessToken: 'access-token-1',
      refreshToken: 'refresh-token-1',
    })
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.loaded).toBe(true)
    expect(auth.user).toEqual(USER)
    expect(auth.firstAccessiblePath).toBe('/dashboard')
  })

  it('clears the session and throws an ApiError when context loading fails after login', async () => {
    mocks.loginApi.mockResolvedValue(TOKEN_RESPONSE)
    mocks.getMeApi.mockRejectedValue(new ApiError('权限服务异常', 500, null))
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    const auth = useAuthStore()

    await expect(auth.login('e2e_admin', 'DashE2e#2026')).rejects.toMatchObject({
      name: 'ApiError',
      status: 500,
      message: '登录成功但加载权限上下文失败，请稍后重试',
    })
    expect(getSession()).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.loaded).toBe(false)
  })

  it('logs out with the refresh token and clears local state even when the API fails', async () => {
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
    mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    mocks.logoutApi.mockResolvedValue(undefined)
    const auth = useAuthStore()
    await auth.ensureContext()
    expect(auth.loaded).toBe(true)

    await auth.logout()

    expect(mocks.logoutApi).toHaveBeenCalledWith('refresh-1')
    expect(getSession()).toBeNull()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.user).toBeNull()
    expect(auth.permissions).toEqual([])
    expect(auth.menus).toEqual([])
    expect(auth.loaded).toBe(false)

    setSession({ accessToken: 'access-2', refreshToken: 'refresh-2' })
    mocks.logoutApi.mockRejectedValue(new ApiError('网络异常', 0, null))
    await auth.logout()
    expect(getSession()).toBeNull()
  })

  it('skips logout API call when there is no refresh token and resets on external session clear', async () => {
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
    mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
    mocks.getMyMenusApi.mockResolvedValue(MENUS)
    const auth = useAuthStore()
    await auth.ensureContext()

    clearSession()
    expect(auth.isAuthenticated).toBe(false)
    expect(auth.loaded).toBe(false)
    expect(auth.user).toBeNull()

    await auth.logout()
    expect(mocks.logoutApi).not.toHaveBeenCalled()
    expect(getSession()).toBeNull()
  })

  it('keeps the session synced when another tab or caller sets a new session', () => {
    const auth = useAuthStore()
    expect(auth.isAuthenticated).toBe(false)

    setSession({ accessToken: 'access-9', refreshToken: 'refresh-9' })
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.session).toEqual({ accessToken: 'access-9', refreshToken: 'refresh-9' })
  })
})