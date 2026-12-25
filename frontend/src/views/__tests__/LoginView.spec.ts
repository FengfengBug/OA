// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { defineComponent, h } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api/http'
import type { AuthTokenResponse, CurrentUserResponse, MenuNode } from '@/api/types'

const mocks = vi.hoisted(() => ({
  route: { query: {} as Record<string, string> },
  replace: vi.fn(),
  resolve: vi.fn(),
  syncDynamicRoutes: vi.fn(),
  applyTheme: vi.fn(),
  resolveTheme: vi.fn(() => 'light'),
  loginApi: vi.fn(),
  logoutApi: vi.fn(),
  getMeApi: vi.fn(),
  getMyMenusApi: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRoute: () => mocks.route,
  useRouter: () => ({
    resolve: mocks.resolve,
    replace: mocks.replace,
  }),
}))

vi.mock('@/router/dynamicRoutes', () => ({
  syncDynamicRoutes: mocks.syncDynamicRoutes,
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

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const GlassSurface = defineComponent({
    name: 'GlassSurface',
    inheritAttrs: false,
    props: {
      variant: { type: String, default: 'regular' },
      radius: { type: String, default: 'card' },
      glow: Boolean,
    },
    setup(_props, { attrs, slots }) {
      return () => h('div', { ...attrs, class: ['glass-surface', attrs.class] }, slots.default?.())
    },
  })
  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      variant: { type: String, default: 'primary' },
      size: { type: String, default: 'md' },
      type: { type: String, default: 'button' },
      loading: Boolean,
      disabled: Boolean,
      block: Boolean,
    },
    setup(props, { attrs, slots }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: props.type,
            disabled: props.disabled || props.loading,
            'data-loading': String(props.loading),
          },
          slots.default?.(),
        )
    },
  })
  return {
    ...actual,
    GlassSurface,
    MagneticButton,
    applyTheme: mocks.applyTheme,
    resolveTheme: mocks.resolveTheme,
  }
})

import LoginView from '../LoginView.vue'
import { clearSession } from '@/api/session'
import { useAuthStore } from '@/stores/auth'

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

const TOKEN_RESPONSE: AuthTokenResponse = {
  tokenType: 'Bearer',
  accessToken: 'access-1',
  refreshToken: 'refresh-1',
  expiresIn: 1800,
  user: USER,
}

const ME_RESPONSE: CurrentUserResponse = {
  user: USER,
  permissions: ['dashboard:metrics:view', 'approval:task:list'],
}

function resetMocks(query: Record<string, string> = {}) {
  vi.clearAllMocks()
  window.localStorage.clear()
  clearSession()
  setActivePinia(createPinia())
  mocks.route.query = query
  mocks.resolveTheme.mockReturnValue('light')
  mocks.resolve.mockImplementation((raw: string) => {
    if (raw === '/forbidden') return { name: 'forbidden' }
    if (raw === '/not-found') return { name: 'not-found' }
    if (raw === '/') return { name: 'home' }
    return { name: 'menu-101' }
  })
  mocks.replace.mockResolvedValue(undefined)
  mocks.loginApi.mockResolvedValue(TOKEN_RESPONSE)
  mocks.getMeApi.mockResolvedValue(ME_RESPONSE)
  mocks.getMyMenusApi.mockResolvedValue(MENUS)
}

function mountLogin() {
  return mount(LoginView, {
    attachTo: document.body,
  })
}

async function fillAndSubmit(
  wrapper: ReturnType<typeof mountLogin>,
  username = 'e2e_admin',
  password = 'DashE2e#2026',
) {
  await wrapper.find('[data-testid="login-username"]').setValue(username)
  await wrapper.find('[data-testid="login-password"]').setValue(password)
  await wrapper.find('form').trigger('submit')
  await flushPromises()
}

beforeEach(() => {
  resetMocks()
})

describe('LoginView', () => {
  it('renders the login form and rejects empty credentials locally', async () => {
    const wrapper = mountLogin()

    expect(wrapper.find('h1').text()).toBe('欢迎回来')
    expect(wrapper.find('[data-testid="login-username"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="login-password"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="login-submit"]').text()).toContain('登录')

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.find('[data-testid="login-error"]').text()).toBe('请输入账号和密码')
    expect(mocks.loginApi).not.toHaveBeenCalled()
    expect(mocks.replace).not.toHaveBeenCalled()
    for (const testId of ['login-username', 'login-password']) {
      const input = wrapper.find(`[data-testid="${testId}"]`)
      expect(input.attributes('aria-invalid')).toBe('true')
      expect(input.attributes('aria-describedby')).toBe('login-error')
    }
    expect(wrapper.find('#login-error').attributes('role')).toBe('alert')
    expect(document.activeElement).toBe(
      wrapper.find('[data-testid="login-username"]').element,
    )
  })

  it('logs in, syncs dynamic routes and navigates to a safe redirect target', async () => {
    resetMocks({ redirect: '/approvals?tab=todo' })
    const wrapper = mountLogin()

    await fillAndSubmit(wrapper, '  e2e_admin  ', 'DashE2e#2026')

    expect(mocks.loginApi).toHaveBeenCalledWith('e2e_admin', 'DashE2e#2026')
    expect(mocks.getMeApi).toHaveBeenCalledTimes(1)
    expect(mocks.getMyMenusApi).toHaveBeenCalledTimes(1)
    expect(mocks.syncDynamicRoutes).toHaveBeenCalledTimes(1)
    expect(mocks.syncDynamicRoutes.mock.calls[0]?.[1]).toEqual(MENUS)
    expect(mocks.replace).toHaveBeenCalledWith('/approvals?tab=todo')
    expect(wrapper.find('[data-testid="login-error"]').exists()).toBe(false)
    expect(
      (wrapper.find('[data-testid="login-submit"]').element as HTMLButtonElement).disabled,
    ).toBe(false)
  })

  it.each([
    ['', '/dashboard'],
    ['//evil.example/phish', '/dashboard'],
    ['https://evil.example', '/dashboard'],
    ['/login', '/dashboard'],
    ['/login?redirect=/dashboard', '/dashboard'],
    ['/login/reset', '/dashboard'],
    ['/', '/dashboard'],
    ['/forbidden', '/dashboard'],
    ['/not-found', '/dashboard'],
  ])('falls back to the first accessible path for unsafe redirect %j', async (redirect, expected) => {
    resetMocks({ redirect })
    const wrapper = mountLogin()

    await fillAndSubmit(wrapper)

    expect(mocks.replace).toHaveBeenCalledWith(expected)
  })

  it('shows the API error message, clears the password and allows retry', async () => {
    resetMocks({ redirect: '/dashboard' })
    mocks.loginApi.mockRejectedValueOnce(new ApiError('账号或密码错误', 401, null))
    const wrapper = mountLogin()

    await fillAndSubmit(wrapper, 'e2e_admin', 'WrongPass#1')

    expect(wrapper.find('[data-testid="login-error"]').text()).toBe('账号或密码错误')
    expect(
      (wrapper.find('[data-testid="login-password"]').element as HTMLInputElement).value,
    ).toBe('')
    expect(
      (wrapper.find('[data-testid="login-username"]').element as HTMLInputElement).value,
    ).toBe('e2e_admin')
    expect(mocks.replace).not.toHaveBeenCalled()
    expect(document.activeElement).toBe(
      wrapper.find('[data-testid="login-password"]').element,
    )

    await wrapper.find('[data-testid="login-password"]').setValue('DashE2e#2026')
    await wrapper.find('form').trigger('submit')
    await flushPromises()
    expect(mocks.replace).toHaveBeenCalledWith('/dashboard')
    expect(wrapper.find('[data-testid="login-error"]').exists()).toBe(false)
  })

  it('shows a generic message for non-API failures', async () => {
    mocks.loginApi.mockRejectedValueOnce(new Error('network down'))
    const wrapper = mountLogin()

    await fillAndSubmit(wrapper)

    expect(wrapper.find('[data-testid="login-error"]').text()).toBe('登录失败，请稍后重试')
    expect(mocks.replace).not.toHaveBeenCalled()
  })

  it('prevents duplicate submissions while login is pending', async () => {
    let resolveLogin: (value: AuthTokenResponse) => void = () => undefined
    mocks.loginApi.mockReturnValueOnce(
      new Promise<AuthTokenResponse>((resolve) => {
        resolveLogin = resolve
      }),
    )
    const wrapper = mountLogin()
    await wrapper.find('[data-testid="login-username"]').setValue('e2e_admin')
    await wrapper.find('[data-testid="login-password"]').setValue('DashE2e#2026')

    await wrapper.find('form').trigger('submit')
    await wrapper.vm.$nextTick()
    expect(
      (wrapper.find('[data-testid="login-submit"]').element as HTMLButtonElement).disabled,
    ).toBe(true)
    expect(wrapper.find('[data-testid="login-submit"]').attributes('data-loading')).toBe('true')

    await wrapper.find('form').trigger('submit')
    expect(mocks.loginApi).toHaveBeenCalledTimes(1)

    resolveLogin(TOKEN_RESPONSE)
    await flushPromises()
    expect(mocks.replace).toHaveBeenCalledWith('/dashboard')
    expect(wrapper.find('[data-testid="login-submit"]').attributes('data-loading')).toBe('false')
  })

  it('toggles and persists the theme from the login page', async () => {
    const wrapper = mountLogin()
    const toggle = wrapper.find('.login-theme-toggle')
    expect(toggle.attributes('aria-label')).toBe('切换为深色主题')

    await toggle.trigger('click')
    expect(mocks.applyTheme).toHaveBeenLastCalledWith('dark', { persist: true })
    expect(toggle.attributes('aria-label')).toBe('切换为浅色主题')

    await toggle.trigger('click')
    expect(mocks.applyTheme).toHaveBeenLastCalledWith('light', { persist: true })
    expect(toggle.attributes('aria-label')).toBe('切换为深色主题')
  })

  it('keeps the auth store usable after a successful login', async () => {
    const wrapper = mountLogin()
    await fillAndSubmit(wrapper)

    const auth = useAuthStore()
    expect(auth.isAuthenticated).toBe(true)
    expect(auth.firstAccessiblePath).toBe('/dashboard')
    expect(auth.displayName).toBe('谢雨峰')
  })
})