// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { reactive } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'
import type { MenuNode } from '@/api/types'
import type { SessionNotification } from '@/stores/notifications'

const mocks = vi.hoisted(() => ({
  resetDynamicRoutes: vi.fn(),
  applyTheme: vi.fn(),
  resolveTheme: vi.fn(() => 'light'),
  lockScroll: vi.fn(),
  unlockScroll: vi.fn(),
  pushToast: vi.fn(),
  loginApi: vi.fn(),
  logoutApi: vi.fn(),
  getMeApi: vi.fn(),
  getMyMenusApi: vi.fn(),
  mediaRefs: { mobile: null as unknown, compact: null as unknown },
  notificationStore: null as unknown,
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

vi.mock('@/router/dynamicRoutes', () => ({
  resetDynamicRoutes: mocks.resetDynamicRoutes,
}))

vi.mock('@vueuse/core', async () => {
  const { ref } = await import('vue')
  const mobile = ref(false)
  const compact = ref(false)
  mocks.mediaRefs.mobile = mobile
  mocks.mediaRefs.compact = compact
  return {
    useMediaQuery: (query: string) => (query.includes('760') ? mobile : compact),
  }
})

vi.mock('@/stores/notifications', () => ({
  MAX_SESSION_NOTIFICATIONS: 50,
  useNotificationStore: () => mocks.notificationStore,
}))

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')
  const GlassSurface = defineComponent({
    name: 'GlassSurface',
    inheritAttrs: false,
    props: {
      as: { type: String, default: 'div' },
      variant: { type: String, default: 'regular' },
      radius: { type: String, default: 'card' },
      glow: Boolean,
    },
    setup(props, { attrs, slots }) {
      return () =>
        h(
          props.as,
          { ...attrs, class: ['glass-surface', attrs.class] },
          slots.default?.(),
        )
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
      iconOnly: Boolean,
      magnetic: Boolean,
    },
    emits: ['click'],
    setup(props, { attrs, slots, emit }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: props.type,
            disabled: props.disabled || props.loading,
            onClick: (event: MouseEvent) => {
              if (!props.disabled && !props.loading) {
                emit('click', event)
              }
            },
          },
          slots.default?.(),
        )
    },
  })
  const ToastIsland = defineComponent({
    name: 'ToastIsland',
    setup() {
      return () => h('div', { 'data-toast-island-stub': 'true' })
    },
  })
  return {
    ...actual,
    GlassSurface,
    MagneticButton,
    ToastIsland,
    applyTheme: mocks.applyTheme,
    resolveTheme: mocks.resolveTheme,
    lockScroll: mocks.lockScroll,
    unlockScroll: mocks.unlockScroll,
    useToast: () => ({ push: mocks.pushToast, dismiss: vi.fn(), clear: vi.fn() }),
  }
})

vi.mock('../CommandPalette.vue', async () => {
  const { defineComponent, h } = await import('vue')
  return {
    default: defineComponent({
      name: 'CommandPalette',
      props: {
        open: Boolean,
        theme: { type: String, default: 'light' },
      },
      emits: ['update:open', 'toggle-theme', 'open-notifications', 'logout'],
      setup(props) {
        return () =>
          h('div', {
            class: 'command-palette-stub',
            'data-open': String(props.open),
            'data-theme': props.theme,
          })
      },
    }),
  }
})

import AppShell from '../AppShell.vue'
import { useAuthStore } from '@/stores/auth'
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

const Dummy = { template: '<div class="route-stub">route</div>' }

function makeRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/dashboard', name: 'menu-101', component: Dummy, meta: { title: '数据看板' } },
      { path: '/approvals', name: 'menu-102', component: Dummy, meta: { title: '流程审批' } },
      { path: '/login', name: 'login', component: Dummy, meta: { title: '登录', public: true } },
    ],
  })
}

interface NotificationMock {
  state: string
  lastError: string
  items: SessionNotification[]
  readonly unreadCount: number
  start: ReturnType<typeof vi.fn>
  stop: ReturnType<typeof vi.fn>
  setActionHandler: ReturnType<typeof vi.fn>
  markAllRead: ReturnType<typeof vi.fn>
  markRead: ReturnType<typeof vi.fn>
  reconnectNow: ReturnType<typeof vi.fn>
}

function makeNotificationStore(): NotificationMock {
  const raw: NotificationMock = {
    state: 'connected',
    lastError: '',
    items: [] as SessionNotification[],
    get unreadCount(): number {
      return this.items.filter((item) => !item.read).length
    },
    start: vi.fn(),
    stop: vi.fn(),
    setActionHandler: vi.fn(),
    markAllRead: vi.fn(),
    markRead: vi.fn(),
    reconnectNow: vi.fn(),
  }
  return reactive(raw) as NotificationMock
}

let router: Router
let notificationStore: NotificationMock
const wrappers: VueWrapper[] = []

async function setupApp(options: { session?: boolean; menus?: MenuNode[] } = {}) {
  const pinia = createPinia()
  setActivePinia(pinia)
  clearSession()
  if (options.session !== false) {
    setSession({ accessToken: 'access-1', refreshToken: 'refresh-1' })
  }
  const auth = useAuthStore()
  auth.user = USER
  auth.permissions = ['dashboard:metrics:view', 'approval:task:list']
  auth.menus = options.menus ?? MENUS
  router = makeRouter()
  await router.push('/dashboard')
  await router.isReady()
  const wrapper = mount(AppShell, {
    attachTo: document.body,
    global: { plugins: [pinia, router] },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return { wrapper, auth, pinia }
}

beforeEach(() => {
  vi.clearAllMocks()
  window.localStorage.clear()
  clearSession()
  ;(mocks.mediaRefs.mobile as { value: boolean }).value = false
  ;(mocks.mediaRefs.compact as { value: boolean }).value = false
  mocks.resolveTheme.mockReturnValue('light')
  mocks.logoutApi.mockResolvedValue(undefined)
  notificationStore = makeNotificationStore()
  mocks.notificationStore = notificationStore
})

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()?.unmount()
  }
  document.body.innerHTML = ''
})

describe('AppShell', () => {
  it('renders navigation, page heading and user identity, and manages notification stream lifecycle', async () => {
    const { wrapper } = await setupApp()

    expect(wrapper.find('h1').text()).toBe('数据看板')
    expect(wrapper.find('.brand').text()).toContain('OA 协同办公')
    expect(wrapper.find('.shell-nav').text()).toContain('工作台')
    const navLinks = wrapper.findAll('.nav-item')
    expect(navLinks.map((link) => link.attributes('href'))).toEqual(['/dashboard', '/approvals'])
    expect(navLinks[0]?.text()).toContain('数据看板')
    expect(wrapper.find('[data-testid="current-user-chip"]').text()).toBe('谢雨峰')
    expect(wrapper.find('.user-chip').text()).toContain('人工智能学院')

    expect(notificationStore.start).toHaveBeenCalledTimes(1)
    expect(notificationStore.setActionHandler).toHaveBeenCalledWith(expect.any(Function))

    wrapper.unmount()
    expect(notificationStore.stop).toHaveBeenCalledWith(true)
    expect(notificationStore.setActionHandler).toHaveBeenLastCalledWith(null)
  })

  it('shows an empty-menu hint and falls back to the default page title', async () => {
    const { wrapper } = await setupApp({ menus: [] })
    router.removeRoute('menu-101')
    router.addRoute({ path: '/dashboard', name: 'menu-101', component: Dummy })
    await router.replace('/dashboard')

    expect(wrapper.find('.nav-empty').text()).toContain('当前账号暂无可见菜单')
    expect(wrapper.find('h1').text()).toBe('工作台')
  })

  it('toggles the persisted color theme from the topbar button', async () => {
    const { wrapper } = await setupApp()
    const themeButton = wrapper.find('button[aria-label="切换为深色主题"]')
    expect(themeButton.exists()).toBe(true)

    await themeButton.trigger('click')

    expect(mocks.applyTheme).toHaveBeenCalledWith('dark', { persist: true })
    const next = wrapper.find('button[aria-label="切换为浅色主题"]')
    expect(next.exists()).toBe(true)
    const palette = wrapper.findComponent({ name: 'CommandPalette' })
    expect(palette.props('theme')).toBe('dark')
  })

  it('opens the command palette by button and Ctrl+K, and forwards palette events', async () => {
    const { wrapper } = await setupApp()
    const trigger = wrapper.find('.command-trigger')
    const palette = () => wrapper.findComponent({ name: 'CommandPalette' })

    expect(palette().props('open')).toBe(false)
    await trigger.trigger('click')
    expect(palette().props('open')).toBe(true)
    expect(trigger.attributes('aria-expanded')).toBe('true')

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, bubbles: true }))
    await wrapper.vm.$nextTick()
    expect(palette().props('open')).toBe(false)

    palette().vm.$emit('open-notifications')
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="notification-panel"]').exists()).toBe(true)
  })

  it('toggles the notification panel, shows connection status and retries when disconnected', async () => {
    notificationStore.state = 'reconnecting'
    notificationStore.lastError = '实时通知连接中断'
    const { wrapper } = await setupApp()
    const bell = wrapper.find('[data-testid="notification-btn"]')
    expect(bell.attributes('data-stream-state')).toBe('reconnecting')

    await bell.trigger('click')
    const panel = wrapper.find('[data-testid="notification-panel"]')
    expect(panel.exists()).toBe(true)
    expect(wrapper.find('[data-testid="notification-stream-status"]').text()).toBe('重连中')
    expect(wrapper.find('[data-testid="notification-connection-banner"]').text()).toContain(
      '实时通知连接中断',
    )
    expect(wrapper.find('[data-testid="notification-empty"]').exists()).toBe(true)

    await wrapper.find('[data-testid="notification-retry"]').trigger('click')
    expect(notificationStore.reconnectNow).toHaveBeenCalledTimes(1)

    await wrapper.find('[data-testid="notification-close"]').trigger('click')
    expect(wrapper.find('[data-testid="notification-panel"]').exists()).toBe(false)
  })

  it('moves focus into the notification dialog, closes on Escape and restores focus to the trigger', async () => {
    const { wrapper } = await setupApp()
    const bell = wrapper.find('[data-testid="notification-btn"]')

    await bell.trigger('click')
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()

    const panel = wrapper.find('[data-testid="notification-panel"]')
    expect(panel.exists()).toBe(true)
    expect(panel.attributes('tabindex')).toBe('-1')
    expect(panel.attributes('role')).toBe('dialog')
    expect(document.activeElement).toBe(panel.element)

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()

    expect(wrapper.find('[data-testid="notification-panel"]').exists()).toBe(false)
    expect(document.activeElement).toBe(bell.element)
  })

  it('announces route changes through a polite live region and provides a skip link to the main landmark', async () => {
    const { wrapper } = await setupApp()
    const announcer = wrapper.find('[data-testid="route-announcer"]')

    expect(announcer.attributes('role')).toBe('status')
    expect(announcer.attributes('aria-live')).toBe('polite')
    expect(announcer.attributes('aria-atomic')).toBe('true')
    expect(announcer.text()).toBe('')
    const skipLink = wrapper.find('.skip-link')
    expect(skipLink.attributes('href')).toBe('#main-content')
    expect(skipLink.text()).toBe('跳到主要内容')
    expect(wrapper.find('main#main-content').attributes('tabindex')).toBe('-1')

    await router.push('/approvals')
    await flushPromises()

    expect(wrapper.find('[data-testid="route-announcer"]').text()).toBe('已进入流程审批页面')
  })

  it('traps keyboard focus inside the mobile navigation drawer and restores focus on Escape', async () => {
    ;(mocks.mediaRefs.mobile as { value: boolean }).value = true
    const { wrapper } = await setupApp({ session: true })
    const toggle = wrapper.find('button[aria-controls="app-sidebar"]')

    await toggle.trigger('click')
    await flushPromises()

    const links = wrapper.findAll('#app-sidebar a.nav-item')
    expect(links.length).toBeGreaterThan(1)
    const lastLink = links[links.length - 1]!
    ;(lastLink.element as HTMLElement).focus()
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Tab', bubbles: true }))
    expect(document.activeElement).toBe(links[0]!.element)

    ;(links[0]!.element as HTMLElement).focus()
    window.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true }),
    )
    expect(document.activeElement).toBe(lastLink.element)

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await wrapper.vm.$nextTick()
    await wrapper.vm.$nextTick()
    expect(document.activeElement).toBe(toggle.element)
  })

  it('opens notification targets safely and rejects unauthorized or unsafe action URLs', async () => {
    notificationStore.items = [
      {
        id: 'n-1',
        type: 'TASK_CREATED',
        title: '新待办',
        description: '请审批差旅申请',
        tone: 'info',
        occurredAt: '2026-12-25T10:00:00+08:00',
        actionUrl: '/approvals',
        read: false,
      },
    ]
    const { wrapper } = await setupApp()
    expect(wrapper.find('[data-testid="notification-unread-badge"]').text()).toBe('1')

    await wrapper.find('[data-testid="notification-btn"]').trigger('click')
    await wrapper.find('[data-testid="notification-item-n-1"]').trigger('click')
    await flushPromises()

    expect(notificationStore.markRead).toHaveBeenCalledWith('n-1')
    expect(router.currentRoute.value.path).toBe('/approvals')
    expect(wrapper.find('[data-testid="notification-panel"]').exists()).toBe(false)

    const handler = notificationStore.setActionHandler.mock.calls[0]?.[0] as (url: string) => void
    expect(typeof handler).toBe('function')
    handler('//evil.example/phish')
    expect(mocks.pushToast).toHaveBeenCalledWith(
      expect.objectContaining({
        id: 'notification-target-unavailable',
        tone: 'warning',
      }),
    )
    handler('/secret-page')
    expect(mocks.pushToast).toHaveBeenCalledTimes(2)
    expect(router.currentRoute.value.path).toBe('/approvals')
  })

  it('logs out, clears dynamic routes and local session, then navigates to login', async () => {
    const { wrapper } = await setupApp()
    await wrapper.find('[data-testid="logout-btn"]').trigger('click')
    await flushPromises()

    expect(mocks.logoutApi).toHaveBeenCalledWith('refresh-1')
    expect(notificationStore.stop).toHaveBeenCalledWith(true)
    expect(mocks.resetDynamicRoutes).toHaveBeenCalledWith(router)
    expect(router.currentRoute.value.name).toBe('login')
    expect(window.localStorage.getItem('oa.auth.session')).toBeNull()
  })

  it('collapses the sidebar on desktop via the nav toggle', async () => {
    const { wrapper } = await setupApp()
    const toggle = wrapper.find('button[aria-controls="app-sidebar"]')
    expect(toggle.attributes('aria-label')).toBe('折叠侧边栏')
    expect(toggle.attributes('aria-expanded')).toBe('true')

    await toggle.trigger('click')

    expect(wrapper.find('.app-shell').classes()).toContain('is-collapsed')
    expect(toggle.attributes('aria-label')).toBe('展开侧边栏')
    expect(toggle.attributes('aria-expanded')).toBe('false')
    expect(wrapper.findAll('.nav-item').map((link) => link.attributes('aria-label'))).toEqual([
      '数据看板',
      '流程审批',
    ])
  })
})