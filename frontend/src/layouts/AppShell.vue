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
  Search,
  Sun,
  Workflow,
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
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import { resetDynamicRoutes } from '@/router/dynamicRoutes'
import CommandPalette from './CommandPalette.vue'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const authStore = useAuthStore()
const { push: pushToast } = useToast()

const isMobile = useMediaQuery('(max-width: 760px)')
const isCompact = useMediaQuery('(max-width: 1024px)')
const mobileNavOpen = ref(false)
const commandOpen = ref(false)
const loggingOut = ref(false)
const theme = ref<ThemeMode>(resolveTheme())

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

function showNotificationPreview() {
  const canOpenApprovals = authStore.navItems.some((item) => item.to === '/approvals')
  pushToast({
    id: 'approval-preview',
    title: '待审批 · 差旅报销',
    description: '张伟提交的差旅报销 ¥6,800 已进入部门主管审批节点，等待你的处理。',
    tone: 'info',
    duration: 6000,
    ...(canOpenApprovals
      ? {
          actionLabel: '前往审批中心',
          onAction: () => {
            void router.push('/approvals')
          },
        }
      : {}),
  })
}

async function handleLogout() {
  if (loggingOut.value) return
  loggingOut.value = true
  commandOpen.value = false
  mobileNavOpen.value = false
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
  },
)

function handleWindowKeydown(event: KeyboardEvent) {
  if (event.key === 'Escape' && mobileNavOpen.value) {
    closeMobileNav(true)
    return
  }
  if ((event.metaKey || event.ctrlKey) && !event.altKey && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    commandOpen.value = !commandOpen.value
  }
}

onMounted(() => {
  window.addEventListener('keydown', handleWindowKeydown)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleWindowKeydown)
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
    <div class="app-shell__ambient" aria-hidden="true"></div>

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

          <MagneticButton
            variant="ghost"
            size="md"
            icon-only
            :magnetic="false"
            class="notification-btn"
            aria-label="预览通知胶囊"
            title="预览通知胶囊"
            @click="showNotificationPreview"
          >
            <Bell :size="18" :stroke-width="1.75" aria-hidden="true" />
            <span class="notification-dot" aria-hidden="true"></span>
          </MagneticButton>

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
      @preview-notification="showNotificationPreview"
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
  pointer-events: none;
  background:
    radial-gradient(58% 46% at 6% -6%, var(--env-aurora-1), transparent 70%),
    radial-gradient(46% 42% at 96% 2%, var(--env-aurora-3), transparent 68%),
    radial-gradient(52% 48% at 55% 108%, var(--env-aurora-2), transparent 70%);
  animation: shell-aurora-drift var(--duration-ambient) var(--ease-standard) infinite alternate;
}

.app-shell__ambient::after {
  content: '';
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(var(--env-grid-line) 1px, transparent 1px),
    linear-gradient(90deg, var(--env-grid-line) 1px, transparent 1px);
  background-size: 56px 56px;
  -webkit-mask-image: radial-gradient(ellipse 86% 72% at 50% 22%, var(--text-primary) 8%, transparent 78%);
  mask-image: radial-gradient(ellipse 86% 72% at 50% 22%, var(--text-primary) 8%, transparent 78%);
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

.notification-btn {
  position: relative;
}

.notification-dot {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  background: var(--accent-blue);
  box-shadow: 0 0 0 2px var(--glass-fallback-bg);
  pointer-events: none;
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
  .app-shell__ambient {
    animation: none;
  }

  .shell-sidebar,
  .nav-item,
  .command-trigger,
  .skip-link,
  .page-fade-enter-active,
  .page-fade-leave-active {
    transition: none;
  }

  .nav-item:hover,
  .command-trigger:active {
    transform: none;
  }
}
</style>