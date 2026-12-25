<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { useMediaQuery } from '@vueuse/core'
import {
  Bell,
  LogOut,
  Menu,
  Moon,
  PanelLeftClose,
  PanelLeftOpen,
  RefreshCw,
  Search,
  Sun,
  Workflow,
  X,
} from '@lucide/vue'
import {
  GlassSurface,
  MagneticButton,
  ToastIsland,
  applyTheme,
  lockScroll,
  resolveTheme,
  unlockScroll,
  useToast,
} from '@/design-system'
import type { ThemeMode } from '@/design-system'
import { formatNotificationTime } from '@/api/notifications'
import type { SessionNotification } from '@/stores/notifications'
import { MAX_SESSION_NOTIFICATIONS, useNotificationStore } from '@/stores/notifications'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import { resetDynamicRoutes } from '@/router/dynamicRoutes'
import CommandPalette from './CommandPalette.vue'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const authStore = useAuthStore()
const notificationStore = useNotificationStore()
const { push: pushToast } = useToast()

const isMobile = useMediaQuery('(max-width: 760px)')
const isCompact = useMediaQuery('(max-width: 1024px)')
const mobileNavOpen = ref(false)
const commandOpen = ref(false)
const loggingOut = ref(false)
const theme = ref<ThemeMode>(resolveTheme())
const notificationPanelOpen = ref(false)
const notificationCenterRef = ref<HTMLElement | null>(null)
const notificationPanelRef = ref<HTMLElement | null>(null)
const routeAnnouncement = ref('')

const collapsedVisual = computed(
  () => !isMobile.value && (isCompact.value || appStore.sidebarCollapsed),
)
const showNavToggle = computed(() => isMobile.value || !isCompact.value)
const pageTitle = computed(() => (route.meta.title as string | undefined) ?? '工作台')
const shortcutLabel = computed(() =>
  /Mac|iPhone|iPad|iPod/i.test(navigator.platform || navigator.userAgent) ? '⌘K' : 'Ctrl K',
)

const navToggleLabel = computed(() => {
  if (isMobile.value) return mobileNavOpen.value ? '关闭导航菜单' : '打开导航菜单'
  return collapsedVisual.value ? '展开侧边栏' : '折叠侧边栏'
})
const navToggleExpanded = computed(() =>
  isMobile.value ? mobileNavOpen.value : !collapsedVisual.value,
)
const themeActionLabel = computed(() =>
  theme.value === 'dark' ? '切换为浅色主题' : '切换为深色主题',
)

let navScrollLocked = false

function releaseNavScrollLock() {
  if (!navScrollLocked) return
  unlockScroll()
  navScrollLocked = false
}

function toggleNav() {
  if (isMobile.value) {
    mobileNavOpen.value = !mobileNavOpen.value
    return
  }
  appStore.toggleSidebar()
}

function closeMobileNav(restoreFocus = false) {
  mobileNavOpen.value = false
  if (!restoreFocus) return
  void nextTick(() => {
    document.querySelector<HTMLElement>('[aria-controls="app-sidebar"]')?.focus({
      preventScroll: true,
    })
  })
}

function toggleTheme() {
  const next: ThemeMode = theme.value === 'dark' ? 'light' : 'dark'
  applyTheme(next, { persist: true })
  theme.value = next
}

const notificationStateLabel = computed(() => {
  switch (notificationStore.state) {
    case 'connected':
      return '实时连接'
    case 'connecting':
      return '连接中'
    case 'reconnecting':
      return '重连中'
    case 'closed':
      return '已断开'
    default:
      return '未连接'
  }
})

const notificationConnectionHint = computed(() => {
  switch (notificationStore.state) {
    case 'connecting':
      return '正在建立实时通知连接…'
    case 'reconnecting':
      return notificationStore.lastError || '实时通知连接中断，正在自动重连…'
    case 'closed':
      return notificationStore.lastError || '实时通知已断开'
    case 'idle':
      return '实时通知尚未启动'
    default:
      return ''
  }
})

const notificationBellLabel = computed(() =>
  notificationStore.unreadCount > 0
    ? `实时通知，${notificationStore.unreadCount} 条未读`
    : '实时通知',
)

function resolveNotificationTarget(url?: string | null): string | null {
  if (!url || !url.startsWith('/') || url.startsWith('//')) return null
  const path = url.split(/[?#]/)[0] || '/'
  return authStore.navItems.some((item) => item.to === path) ? url : null
}

function handleNotificationAction(url: string) {
  const target = resolveNotificationTarget(url)
  if (!target) {
    pushToast({
      id: 'notification-target-unavailable',
      title: '无法打开通知目标',
      description: '当前账号暂无该页面访问权限，通知已标记为已读。',
      tone: 'warning',
      duration: 5000,
    })
    return
  }
  notificationPanelOpen.value = false
  void router.push(target)
}

function openNotification(item: SessionNotification) {
  notificationStore.markRead(item.id)
  const target = resolveNotificationTarget(item.actionUrl)
  if (target) {
    notificationPanelOpen.value = false
    void router.push(target)
    return
  }
  if (item.actionUrl) {
    pushToast({
      id: 'notification-target-unavailable',
      title: '无法打开通知目标',
      description: '当前账号暂无该页面访问权限，通知已标记为已读。',
      tone: 'warning',
      duration: 5000,
    })
  }
}

function toggleNotificationPanel() {
  notificationPanelOpen.value = !notificationPanelOpen.value
}

function focusNotificationButton() {
  void nextTick(() => {
    document
      .querySelector<HTMLElement>('[data-testid="notification-btn"]')
      ?.focus({ preventScroll: true })
  })
}

function closeNotificationPanel(restoreFocus = true) {
  notificationPanelOpen.value = false
  if (restoreFocus) focusNotificationButton()
}

watch(notificationPanelOpen, async (open) => {
  if (!open) return
  await nextTick()
  if (!notificationPanelOpen.value) return
  notificationPanelRef.value?.focus({ preventScroll: true })
})

function openNotificationPanel() {
  commandOpen.value = false
  notificationPanelOpen.value = true
}

function handleDocumentPointerDown(event: PointerEvent) {
  if (!notificationPanelOpen.value) return
  const target = event.target as Node | null
  if (target && notificationCenterRef.value?.contains(target)) return
  notificationPanelOpen.value = false
}

async function handleLogout() {
  if (loggingOut.value) return
  loggingOut.value = true
  commandOpen.value = false
  mobileNavOpen.value = false
  notificationPanelOpen.value = false
  notificationStore.stop(true)
  try {
    await authStore.logout()
    resetDynamicRoutes(router)
    await router.replace({ name: 'login' })
  } finally {
    loggingOut.value = false
  }
}

watch([mobileNavOpen, isMobile], async ([open, mobile]) => {
  if (open && mobile) {
    if (!navScrollLocked) {
      lockScroll()
      navScrollLocked = true
    }
    await nextTick()
    if (!mobileNavOpen.value || !isMobile.value) return
    const target =
      document.querySelector<HTMLElement>('#app-sidebar .nav-item.router-link-active') ??
      document.querySelector<HTMLElement>('#app-sidebar .nav-item')
    target?.focus({ preventScroll: true })
  } else {
    releaseNavScrollLock()
  }
})

watch(isMobile, (mobile) => {
  if (!mobile) mobileNavOpen.value = false
})

watch(
  () => route.fullPath,
  () => {
    mobileNavOpen.value = false
    notificationPanelOpen.value = false
    routeAnnouncement.value = `已进入${pageTitle.value}页面`
  },
)

function trapMobileNavFocus(event: KeyboardEvent) {
  const sidebar = document.querySelector<HTMLElement>('#app-sidebar')
  if (!sidebar) return
  const focusables = Array.from(
    sidebar.querySelectorAll<HTMLElement>(
      'a[href], button:not([disabled]), [tabindex]:not([tabindex="-1"])',
    ),
  ).filter((element) => element.getAttribute('aria-hidden') !== 'true')
  if (focusables.length === 0) return
  const first = focusables[0]!
  const last = focusables[focusables.length - 1]!
  const active = document.activeElement
  if (event.shiftKey) {
    if (active === first || !sidebar.contains(active)) {
      event.preventDefault()
      last.focus({ preventScroll: true })
    }
    return
  }
  if (active === last || !sidebar.contains(active)) {
    event.preventDefault()
    first.focus({ preventScroll: true })
  }
}

function handleWindowKeydown(event: KeyboardEvent) {
  if (mobileNavOpen.value && event.key === 'Tab') {
    trapMobileNavFocus(event)
    return
  }
  if (event.key === 'Escape' && mobileNavOpen.value) {
    closeMobileNav(true)
    return
  }
  if (!commandOpen.value && event.key === 'Escape' && notificationPanelOpen.value) {
    closeNotificationPanel(true)
    return
  }
  if ((event.metaKey || event.ctrlKey) && !event.altKey && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    commandOpen.value = !commandOpen.value
  }
}

/**
 * 页面离开（刷新、地址栏跳转、进入往返缓存）时主动断开实时通知流。
 * 仅依赖组件卸载钩子时，浏览器可能把旧文档留在往返缓存中并继续占用连接，
 * 多次整页跳转后 HTTP/1.1 连接池（每域 6 个）会被未结束的流占满，后续接口请求被排队挂起。
 */
function handlePageHide() {
  notificationStore.stop(true)
}

function handlePageShow(event: PageTransitionEvent) {
  if (event.persisted) {
    notificationStore.start()
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleWindowKeydown)
  window.addEventListener('pagehide', handlePageHide)
  window.addEventListener('pageshow', handlePageShow)
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  notificationStore.setActionHandler(handleNotificationAction)
  notificationStore.start()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleWindowKeydown)
  window.removeEventListener('pagehide', handlePageHide)
  window.removeEventListener('pageshow', handlePageShow)
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  notificationStore.stop(true)
  notificationStore.setActionHandler(null)
  releaseNavScrollLock()
})
</script>

<template>
  <div
    class="app-shell"
    :class="{
      'is-collapsed': collapsedVisual,
      'is-mobile-nav-open': mobileNavOpen,
    }"
  >
    <a class="skip-link" href="#main-content">跳到主要内容</a>
    <div
      class="sr-only"
      role="status"
      aria-live="polite"
      aria-atomic="true"
      data-testid="route-announcer"
    >
      {{ routeAnnouncement }}
    </div>
    <div class="app-shell__ambient" aria-hidden="true" data-testid="app-ambient">
      <span class="app-shell__aurora-veil"></span>
    </div>

    <button
      v-if="mobileNavOpen"
      type="button"
      class="nav-scrim"
      tabindex="-1"
      aria-hidden="true"
      @click="closeMobileNav(true)"
    ></button>

    <GlassSurface
      as="aside"
      id="app-sidebar"
      class="shell-sidebar"
      variant="regular"
      radius="card"
      :glow="false"
      aria-label="主导航"
      :inert="isMobile && !mobileNavOpen ? true : undefined"
      :aria-hidden="isMobile && !mobileNavOpen ? 'true' : undefined"
    >
      <div class="brand">
        <span class="brand-mark" aria-hidden="true">
          <Workflow :size="20" :stroke-width="1.8" />
        </span>
        <div class="brand-text">
          <strong>OA 协同办公</strong>
          <span>Workflow Workspace</span>
        </div>
      </div>

      <nav class="shell-nav" aria-label="主导航" data-lenis-prevent>
        <template v-if="authStore.navGroups.length > 0">
          <div
            v-for="group in authStore.navGroups"
            :key="group.key"
            class="nav-group"
          >
            <span v-if="group.label" class="shell-nav__label">{{ group.label }}</span>
            <RouterLink
              v-for="item in group.items"
              :key="item.to"
              :to="item.to"
              class="nav-item"
              :title="collapsedVisual ? item.label : undefined"
              :aria-label="collapsedVisual ? item.label : undefined"
            >
              <span class="nav-item__icon" aria-hidden="true">
                <component :is="item.icon" :size="18" :stroke-width="1.75" />
              </span>
              <span class="nav-copy">
                <span class="nav-label">{{ item.label }}</span>
                <span class="nav-hint">{{ item.hint }}</span>
              </span>
            </RouterLink>
          </div>
        </template>
        <p v-else class="nav-empty">当前账号暂无可见菜单</p>
      </nav>

      <div class="sidebar-foot">
        <span class="status-dot" aria-hidden="true"></span>
        <div class="sidebar-foot__copy">
          <strong>系统运行正常</strong>
          <span>Task3.3 Dynamic RBAC</span>
        </div>
      </div>
    </GlassSurface>

    <div class="shell-workspace" :inert="isMobile && mobileNavOpen ? true : undefined">
      <GlassSurface
        as="header"
        class="shell-topbar"
        variant="regular"
        radius="card"
        :glow="false"
      >
        <div class="topbar-left">
          <MagneticButton
            v-if="showNavToggle"
            variant="ghost"
            size="md"
            icon-only
            :magnetic="false"
            :aria-label="navToggleLabel"
            :title="navToggleLabel"
            aria-controls="app-sidebar"
            :aria-expanded="navToggleExpanded"
            @click="toggleNav"
          >
            <Menu v-if="isMobile" :size="19" :stroke-width="1.75" aria-hidden="true" />
            <PanelLeftOpen
              v-else-if="collapsedVisual"
              :size="19"
              :stroke-width="1.75"
              aria-hidden="true"
            />
            <PanelLeftClose v-else :size="19" :stroke-width="1.75" aria-hidden="true" />
          </MagneticButton>

          <div class="page-heading">
            <span class="crumb">OA / {{ pageTitle }}</span>
            <h1>{{ pageTitle }}</h1>
          </div>
        </div>

        <div class="topbar-actions">
          <button
            type="button"
            class="command-trigger"
            :aria-label="`打开命令面板（${shortcutLabel}）`"
            :title="`搜索或跳转（${shortcutLabel}）`"
            aria-haspopup="dialog"
            :aria-expanded="commandOpen"
            @click="commandOpen = true"
          >
            <Search :size="17" :stroke-width="1.75" aria-hidden="true" />
            <span class="command-trigger__text">搜索或跳转…</span>
            <kbd class="command-trigger__kbd">{{ shortcutLabel }}</kbd>
          </button>

          <MagneticButton
            variant="ghost"
            size="md"
            icon-only
            :magnetic="false"
            :aria-label="themeActionLabel"
            :title="themeActionLabel"
            @click="toggleTheme"
          >
            <Sun v-if="theme === 'dark'" :size="18" :stroke-width="1.75" aria-hidden="true" />
            <Moon v-else :size="18" :stroke-width="1.75" aria-hidden="true" />
          </MagneticButton>

          <div ref="notificationCenterRef" class="notification-center">
            <MagneticButton
              variant="ghost"
              size="md"
              icon-only
              :magnetic="false"
              class="notification-btn"
              :class="{
                'is-active': notificationPanelOpen,
                'has-unread': notificationStore.unreadCount > 0,
              }"
              data-testid="notification-btn"
              :data-stream-state="notificationStore.state"
              :aria-label="notificationBellLabel"
              :title="notificationBellLabel"
              aria-haspopup="dialog"
              :aria-expanded="notificationPanelOpen"
              aria-controls="notification-panel"
              @click="toggleNotificationPanel"
            >
              <Bell :size="18" :stroke-width="1.75" aria-hidden="true" />
              <span
                v-if="notificationStore.unreadCount > 0"
                class="notification-badge"
                data-testid="notification-unread-badge"
              >
                {{ notificationStore.unreadCount > 99 ? '99+' : notificationStore.unreadCount }}
              </span>
            </MagneticButton>

            <Transition name="notification-panel">
              <section
                v-if="notificationPanelOpen"
                id="notification-panel"
                ref="notificationPanelRef"
                class="notification-panel"
                data-testid="notification-panel"
                role="dialog"
                aria-label="实时通知"
                tabindex="-1"
              >
                <header class="notification-panel__header">
                  <div class="notification-panel__heading">
                    <strong>实时通知</strong>
                    <span
                      class="notification-stream"
                      :class="`is-${notificationStore.state}`"
                      data-testid="notification-stream-status"
                    >
                      <span class="notification-stream__dot" aria-hidden="true"></span>
                      {{ notificationStateLabel }}
                    </span>
                  </div>
                  <div class="notification-panel__actions">
                    <button
                      v-if="notificationStore.unreadCount > 0"
                      type="button"
                      class="notification-panel__text-btn"
                      data-testid="notification-read-all"
                      @click="notificationStore.markAllRead()"
                    >
                      全部已读
                    </button>
                    <button
                      type="button"
                      class="notification-panel__icon-btn"
                      data-testid="notification-close"
                      aria-label="关闭实时通知"
                      @click="closeNotificationPanel(true)"
                    >
                      <X :size="16" :stroke-width="1.75" aria-hidden="true" />
                    </button>
                  </div>
                </header>

                <div
                  v-if="notificationStore.state !== 'connected'"
                  class="notification-panel__banner"
                  :class="`is-${notificationStore.state}`"
                  data-testid="notification-connection-banner"
                >
                  <span>{{ notificationConnectionHint }}</span>
                  <button
                    v-if="notificationStore.state === 'reconnecting'"
                    type="button"
                    class="notification-panel__retry"
                    data-testid="notification-retry"
                    @click="notificationStore.reconnectNow()"
                  >
                    <RefreshCw :size="13" :stroke-width="1.75" aria-hidden="true" />
                    立即重连
                  </button>
                </div>

                <div
                  v-if="notificationStore.items.length === 0"
                  class="notification-panel__empty"
                  data-testid="notification-empty"
                >
                  <Bell :size="20" :stroke-width="1.6" aria-hidden="true" />
                  <strong>暂无实时通知</strong>
                  <span>新的审批待办、催办与进度提醒会实时推送到这里。</span>
                </div>

                <ul v-else class="notification-list" data-testid="notification-list">
                  <li v-for="item in notificationStore.items" :key="item.id">
                    <button
                      type="button"
                      class="notification-item"
                      :class="{ 'is-unread': !item.read }"
                      :data-testid="`notification-item-${item.id}`"
                      @click="openNotification(item)"
                    >
                      <span
                        class="notification-item__dot"
                        :class="`is-${item.tone}`"
                        aria-hidden="true"
                      ></span>
                      <span class="notification-item__body">
                        <span class="notification-item__top">
                          <strong>{{ item.title }}</strong>
                          <time :datetime="item.occurredAt">
                            {{ formatNotificationTime(item.occurredAt) }}
                          </time>
                        </span>
                        <span class="notification-item__desc">{{ item.description }}</span>
                        <span v-if="item.actionLabel" class="notification-item__action">
                          {{ item.actionLabel }} →
                        </span>
                      </span>
                    </button>
                  </li>
                </ul>

                <footer class="notification-panel__foot">
                  SSE 实时推送 · 当前会话保留最近 {{ MAX_SESSION_NOTIFICATIONS }} 条
                </footer>
              </section>
            </Transition>
          </div>

          <div class="user-chip" :aria-label="`当前用户：${authStore.displayName}`">
            <span class="avatar" aria-hidden="true">{{ authStore.avatarText }}</span>
            <span class="user-meta">
              <strong data-testid="current-user-chip">{{ authStore.displayName }}</strong>
              <small>{{ authStore.userSubtitle || 'OA 用户' }}</small>
            </span>
          </div>

          <MagneticButton
            variant="ghost"
            size="md"
            icon-only
            :magnetic="false"
            class="logout-btn"
            data-testid="logout-btn"
            aria-label="退出登录"
            title="退出登录"
            :disabled="loggingOut"
            @click="handleLogout"
          >
            <LogOut :size="18" :stroke-width="1.75" aria-hidden="true" />
          </MagneticButton>
        </div>
      </GlassSurface>

      <main id="main-content" class="shell-content" tabindex="-1">
        <RouterView v-slot="{ Component }">
          <Transition name="page-fade" mode="out-in">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
    </div>

    <CommandPalette
      v-model:open="commandOpen"
      :theme="theme"
      @toggle-theme="toggleTheme"
      @open-notifications="openNotificationPanel"
      @logout="handleLogout"
    />
    <ToastIsland position="top-center" />
  </div>
</template>

<style scoped>
.app-shell {
  position: relative;
  min-height: 100vh;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: var(--space-4);
  padding: var(--space-4);
  overflow-x: clip;
  background-color: var(--bg-base);
  color: var(--text-primary);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    color var(--duration-base) var(--ease-standard);
}

.app-shell__ambient {
  position: fixed;
  inset: 0;
  z-index: 0;
  overflow: hidden;
  pointer-events: none;
  background:
    radial-gradient(58% 46% at 6% -6%, var(--env-aurora-1), transparent 70%),
    radial-gradient(46% 42% at 96% 2%, var(--env-aurora-3), transparent 68%),
    radial-gradient(52% 48% at 55% 108%, var(--env-aurora-2), transparent 70%);
  animation: shell-aurora-drift var(--duration-ambient) var(--ease-standard) infinite alternate;
}

.app-shell__aurora-veil {
  position: absolute;
  inset: -16%;
  z-index: 0;
  background:
    radial-gradient(34% 28% at 26% 30%, var(--env-aurora-1), transparent 68%),
    radial-gradient(30% 26% at 74% 42%, var(--env-aurora-3), transparent 66%),
    radial-gradient(42% 30% at 48% 76%, var(--env-aurora-2), transparent 70%);
  opacity: 0.7;
  transform-origin: center;
  animation: shell-aurora-veil calc(var(--duration-ambient) * 1.2) var(--ease-standard) infinite alternate;
}

.app-shell__ambient::before {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 1;
  background-image:
    linear-gradient(var(--env-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--env-grid-line) 1px, transparent 1px);
  background-size: 56px 56px;
  -webkit-mask-image: radial-gradient(ellipse 86% 72% at 50% 22%, var(--text-primary) 8%, transparent 78%);
  mask-image: radial-gradient(ellipse 86% 72% at 50% 22%, var(--text-primary) 8%, transparent 78%);
}

.app-shell__ambient::after {
  content: '';
  position: absolute;
  inset: 0;
  z-index: 2;
  background-image: var(--env-noise-texture);
  background-size: 180px 180px;
  opacity: var(--env-noise-opacity);
  mix-blend-mode: soft-light;
}

.skip-link {
  position: absolute;
  left: var(--space-4);
  top: -56px;
  z-index: var(--z-skip-link);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-inverse);
  color: var(--text-inverse);
  font-size: var(--font-size-sm);
  transition: top var(--duration-fast) var(--ease-standard);
}

.skip-link:focus {
  top: var(--space-4);
}

.shell-sidebar {
  position: sticky;
  top: var(--space-4);
  z-index: var(--z-sticky);
  width: var(--layout-sidebar-width);
  height: calc(100vh - 2 * var(--space-4));
  display: flex;
  flex-direction: column;
  padding: 18px 14px 14px;
  transition:
    width var(--duration-base) var(--ease-standard),
    padding var(--duration-base) var(--ease-standard),
    transform var(--duration-slow) var(--ease-spring-soft),
    opacity var(--duration-base) var(--ease-standard);
}

.shell-sidebar :deep(.glass-surface__content) {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-height: 0;
}

.brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-height: 44px;
  padding: 4px 6px 0;
}

.brand-mark {
  width: 40px;
  height: 40px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: linear-gradient(135deg, var(--accent-blue), var(--accent-blue-deep-2));
  color: var(--text-on-accent);
  box-shadow: var(--shadow-accent);
}

.brand-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.25;
  white-space: nowrap;
}

.brand-text strong {
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.brand-text span {
  font-size: 10px;
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.shell-nav {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-height: 0;
  padding-top: 22px;
  padding-right: 2px;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.nav-empty {
  margin: var(--space-4) 8px;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.shell-nav__label {
  padding: 0 10px 4px;
  font-size: 10px;
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
  text-transform: uppercase;
  color: var(--text-tertiary);
  white-space: nowrap;
}

.is-collapsed .nav-empty {
  display: none;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-spring-soft);
}

.nav-item:hover {
  background: var(--surface-hover);
  color: var(--text-primary);
  transform: translateX(2px);
}

.nav-item.is-active,
.nav-item.router-link-active {
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
  color: var(--accent-blue-ink);
}

.nav-item__icon {
  width: 32px;
  height: 32px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: inherit;
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.nav-item:hover .nav-item__icon {
  border-color: var(--border-default);
}

.nav-item.router-link-active .nav-item__icon {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft-hover);
}

.nav-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  min-width: 0;
  white-space: nowrap;
}

.nav-label {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
}

.nav-hint {
  font-size: 10px;
  letter-spacing: var(--letter-spacing-wide);
  text-transform: uppercase;
  color: var(--text-tertiary);
}

.nav-item.router-link-active .nav-hint {
  color: var(--accent-blue-ink);
  opacity: 0.78;
}

.sidebar-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 8px 4px;
  border-top: 1px solid var(--border-subtle);
  white-space: nowrap;
}

.status-dot {
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: var(--radius-circle);
  background: var(--success);
  box-shadow: 0 0 0 3px var(--success-soft);
}

.sidebar-foot__copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.3;
}

.sidebar-foot__copy strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.sidebar-foot__copy span {
  font-size: 10px;
  color: var(--text-tertiary);
}

.shell-workspace {
  position: relative;
  z-index: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.shell-topbar {
  position: sticky;
  top: var(--space-4);
  z-index: var(--z-header);
  min-height: var(--layout-topbar-height);
  padding: 10px 12px 10px 14px;
}

.shell-topbar :deep(.glass-surface__content) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  width: 100%;
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  min-width: 0;
}

.page-heading {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.crumb {
  font-size: var(--font-size-xs);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
  white-space: nowrap;
}

.page-heading h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-actions {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  flex: none;
}

.command-trigger {
  min-width: 236px;
  height: 40px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 8px 0 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-tertiary);
  box-shadow: var(--shadow-xs);
  transition:
    color var(--duration-fast) var(--ease-standard),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-spring);
}

.command-trigger:hover {
  color: var(--text-secondary);
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.command-trigger:active {
  transform: scale(var(--press-scale));
}

.command-trigger__text {
  flex: 1;
  min-width: 0;
  text-align: left;
  font-size: 13px;
  white-space: nowrap;
}

.command-trigger__kbd {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 7px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
}

.notification-center {
  position: relative;
  display: inline-flex;
}

.notification-btn {
  position: relative;
}

.notification-btn.is-active {
  color: var(--text-primary);
  background: var(--surface-selected);
}

.notification-badge {
  position: absolute;
  top: 1px;
  right: 1px;
  min-width: 17px;
  height: 17px;
  padding: 0 4px;
  display: grid;
  place-items: center;
  border-radius: var(--radius-pill);
  background: var(--danger);
  color: #fff;
  font-size: 10px;
  font-weight: var(--font-weight-semibold);
  line-height: 1;
  font-variant-numeric: tabular-nums;
  box-shadow: 0 0 0 2px var(--glass-fallback-bg);
  pointer-events: none;
}

.notification-panel {
  position: absolute;
  top: calc(100% + 12px);
  right: 0;
  z-index: var(--z-dropdown);
  width: min(392px, calc(100vw - 32px));
  max-height: min(72vh, 560px);
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-card);
  color: var(--text-primary);
  box-shadow: var(--shadow-lg);
}

.notification-panel__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: 14px 16px 12px;
  border-bottom: 1px solid var(--border-subtle);
}

.notification-panel__heading {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.notification-panel__heading strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.notification-stream {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 8px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: 11px;
  line-height: 1.5;
  white-space: nowrap;
}

.notification-stream__dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
}

.notification-stream.is-connected {
  color: var(--success-ink);
  background: var(--success-soft);
}

.notification-stream.is-connected .notification-stream__dot {
  background: var(--success);
}

.notification-stream.is-connecting,
.notification-stream.is-reconnecting {
  color: var(--warning-ink);
  background: var(--warning-soft);
}

.notification-stream.is-connecting .notification-stream__dot,
.notification-stream.is-reconnecting .notification-stream__dot {
  background: var(--warning);
  animation: notification-pulse 1.4s ease-in-out infinite;
}

.notification-stream.is-closed {
  color: var(--danger-ink);
  background: var(--danger-soft);
}

.notification-stream.is-closed .notification-stream__dot {
  background: var(--danger);
}

.notification-panel__actions {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: none;
}

.notification-panel__text-btn {
  border: 0;
  background: transparent;
  padding: 4px 8px;
  border-radius: var(--radius-sm);
  color: var(--accent-blue-ink);
  font-size: 12px;
  font-weight: var(--font-weight-medium);
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-standard);
}

.notification-panel__text-btn:hover {
  background: var(--accent-blue-soft);
}

.notification-panel__icon-btn {
  width: 28px;
  height: 28px;
  display: grid;
  place-items: center;
  border: 0;
  border-radius: var(--radius-sm);
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    color var(--duration-fast) var(--ease-standard);
}

.notification-panel__icon-btn:hover {
  background: var(--surface-hover);
  color: var(--text-primary);
}

.notification-panel__banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 8px 16px;
  border-bottom: 1px solid var(--border-subtle);
  background: var(--warning-soft);
  color: var(--warning-ink);
  font-size: 12px;
  line-height: 1.5;
}

.notification-panel__banner.is-closed {
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.notification-panel__banner.is-idle,
.notification-panel__banner.is-connecting {
  background: var(--bg-subtle);
  color: var(--text-secondary);
}

.notification-panel__retry {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex: none;
  padding: 4px 8px;
  border: 1px solid currentColor;
  border-radius: var(--radius-pill);
  background: transparent;
  color: inherit;
  font-size: 11px;
  font-weight: var(--font-weight-medium);
  cursor: pointer;
}

.notification-panel__retry:hover {
  background: var(--surface-hover);
}

.notification-panel__empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  padding: 30px 24px 28px;
  text-align: center;
  color: var(--text-secondary);
}

.notification-panel__empty svg {
  color: var(--text-tertiary);
}

.notification-panel__empty strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.notification-panel__empty span {
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-tertiary);
}

.notification-list {
  list-style: none;
  margin: 0;
  padding: 6px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-height: 0;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.notification-item {
  width: 100%;
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px;
  border: 0;
  border-radius: var(--radius-md);
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
  transition: background-color var(--duration-fast) var(--ease-standard);
}

.notification-item:hover {
  background: var(--surface-hover);
}

.notification-item.is-unread {
  background: var(--accent-blue-soft);
}

.notification-item:focus-visible {
  outline: 2px solid var(--accent-blue);
  outline-offset: -2px;
}

.notification-item__dot {
  flex: none;
  width: 8px;
  height: 8px;
  margin-top: 5px;
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
}

.notification-item__dot.is-info {
  background: var(--accent-blue);
}

.notification-item__dot.is-success {
  background: var(--success);
}

.notification-item__dot.is-warning {
  background: var(--warning);
}

.notification-item__dot.is-danger {
  background: var(--danger);
}

.notification-item__body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.notification-item__top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
}

.notification-item__top strong {
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  overflow-wrap: anywhere;
}

.notification-item__top time {
  flex: none;
  font-size: 11px;
  color: var(--text-tertiary);
  white-space: nowrap;
}

.notification-item__desc {
  font-size: 12px;
  line-height: 1.55;
  color: var(--text-secondary);
  overflow-wrap: anywhere;
}

.notification-item__action {
  font-size: 11px;
  font-weight: var(--font-weight-medium);
  color: var(--accent-blue-ink);
}

.notification-panel__foot {
  padding: 8px 16px 10px;
  border-top: 1px solid var(--border-subtle);
  font-size: 11px;
  color: var(--text-tertiary);
  text-align: center;
}

.notification-panel-enter-active,
.notification-panel-leave-active {
  transition:
    opacity var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-standard);
}

.notification-panel-enter-from,
.notification-panel-leave-to {
  opacity: 0;
  transform: translateY(-6px) scale(0.985);
}

@keyframes notification-pulse {
  0%,
  100% {
    opacity: 1;
  }

  50% {
    opacity: 0.35;
  }
}

.user-chip {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  height: 40px;
  padding: 4px 12px 4px 4px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  box-shadow: var(--shadow-xs);
}

.avatar {
  width: 30px;
  height: 30px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  background: linear-gradient(135deg, var(--accent-blue-deep), var(--accent-blue-deep-2));
  color: var(--text-on-accent);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.user-meta {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.2;
  white-space: nowrap;
}

.user-meta strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.user-meta small {
  font-size: 10px;
  color: var(--text-tertiary);
}

.shell-content {
  width: 100%;
  max-width: var(--layout-content-max-width);
  margin: 0 auto;
  padding: var(--space-2) var(--space-2) var(--space-10);
  outline: none;
}

.is-collapsed .shell-sidebar {
  width: var(--layout-sidebar-collapsed-width);
  padding-right: var(--space-3);
  padding-left: var(--space-3);
}

.is-collapsed .brand {
  justify-content: center;
  padding: 4px 0 0;
}

.is-collapsed .brand-text,
.is-collapsed .nav-copy,
.is-collapsed .shell-nav__label,
.is-collapsed .sidebar-foot__copy {
  display: none;
}

.is-collapsed .nav-item {
  justify-content: center;
  padding: 8px 0;
}

.is-collapsed .nav-item:hover {
  transform: none;
}

.is-collapsed .sidebar-foot {
  justify-content: center;
  padding: 14px 0 4px;
}

.nav-scrim {
  position: fixed;
  inset: 0;
  z-index: calc(var(--z-drawer) - 1);
  padding: 0;
  border: 0;
  background: var(--overlay-scrim);
  cursor: pointer;
}

.page-fade-enter-active,
.page-fade-leave-active {
  transition:
    opacity var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-standard);
}

.page-fade-enter-from {
  opacity: 0;
  transform: translateY(4px);
}

.page-fade-leave-to {
  opacity: 0;
}

@keyframes shell-aurora-drift {
  from {
    transform: scale(1) translate3d(0, 0, 0);
    opacity: 0.88;
  }

  to {
    transform: scale(1.05) translate3d(0, -1.2%, 0);
    opacity: 1;
  }
}

@keyframes shell-aurora-veil {
  from {
    transform: translate3d(-2%, -1%, 0) rotate(-4deg) scale(1);
    opacity: 0.55;
  }

  50% {
    opacity: 0.82;
  }

  to {
    transform: translate3d(2%, 1.5%, 0) rotate(3deg) scale(1.06);
    opacity: 0.65;
  }
}

@media (max-width: 760px) {
  .app-shell {
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
    padding: var(--space-3);
  }

  .shell-sidebar {
    position: fixed;
    top: var(--space-3);
    bottom: var(--space-3);
    left: var(--space-3);
    z-index: var(--z-drawer);
    width: min(280px, calc(100vw - 2 * var(--space-6)));
    height: auto;
    padding: 18px 14px 14px;
    opacity: 0;
    pointer-events: none;
    transform: translateX(calc(-100% - var(--space-6)));
  }

  .is-mobile-nav-open .shell-sidebar {
    opacity: 1;
    pointer-events: auto;
    transform: translateX(0);
  }

  .shell-topbar {
    top: var(--space-3);
    min-height: 60px;
    padding: 8px 10px;
  }

  .topbar-left {
    gap: var(--space-2);
  }

  .crumb {
    display: none;
  }

  .page-heading h1 {
    font-size: var(--font-size-lg);
  }

  .topbar-actions {
    gap: 6px;
  }

  .command-trigger {
    min-width: 0;
    width: 40px;
    justify-content: center;
    padding: 0;
  }

  .command-trigger__text,
  .command-trigger__kbd {
    display: none;
  }

  .user-chip {
    padding: 3px;
  }

  .user-meta {
    display: none;
  }

  .notification-panel {
    position: fixed;
    top: calc(env(safe-area-inset-top, 0px) + 84px);
    right: var(--space-3);
    left: var(--space-3);
    width: auto;
    max-height: min(68vh, 520px);
  }

  .notification-badge {
    top: 0;
    right: 0;
  }

  .shell-content {
    padding: var(--space-2) 0 var(--space-10);
  }
}

@media (max-width: 380px) {
  .user-chip {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .app-shell__ambient,
  .app-shell__aurora-veil {
    animation: none;
  }

  .shell-sidebar,
  .nav-item,
  .command-trigger,
  .skip-link,
  .page-fade-enter-active,
  .page-fade-leave-active,
  .notification-panel-enter-active,
  .notification-panel-leave-active {
    transition: none;
  }

  .nav-item:hover,
  .command-trigger:active {
    transform: none;
  }

  .notification-stream.is-connecting .notification-stream__dot,
  .notification-stream.is-reconnecting .notification-stream__dot {
    animation: none;
  }
}
</style>