<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'
import { useAppStore } from '@/stores/app'

const route = useRoute()
const appStore = useAppStore()

const pageTitle = computed(() => (route.meta.title as string | undefined) ?? '工作台')

const navItems = [
  { to: '/dashboard', label: '工作台', hint: 'Dashboard' },
  { to: '/approvals', label: '审批中心', hint: 'Approvals' },
  { to: '/applications', label: '业务单据', hint: 'Business' },
  { to: '/collaboration', label: '协同办公', hint: 'Collaboration' },
] as const
</script>

<template>
  <div class="app-shell" :class="{ 'is-collapsed': appStore.sidebarCollapsed }">
    <a class="skip-link" href="#main-content">跳到主要内容</a>

    <aside id="app-sidebar" class="sidebar" aria-label="主导航">
      <div class="brand">
        <span class="brand-mark" aria-hidden="true">OA</span>
        <div class="brand-text">
          <strong>OA 协同办公</strong>
          <span>Workflow Workspace</span>
        </div>
      </div>

      <nav class="nav">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="nav-item"
          :title="item.label"
        >
          <span class="nav-dot" aria-hidden="true"></span>
          <span class="nav-copy">
            <span class="nav-label">{{ item.label }}</span>
            <span class="nav-hint">{{ item.hint }}</span>
          </span>
        </RouterLink>
      </nav>

      <div class="sidebar-foot">
        <span class="status-dot" aria-hidden="true"></span>
        <span>Task2.1 设计令牌</span>
      </div>
    </aside>

    <div class="workspace">
      <header class="topbar">
        <div class="topbar-left">
          <button
            type="button"
            class="collapse-btn"
            :aria-expanded="!appStore.sidebarCollapsed"
            aria-controls="app-sidebar"
            aria-label="切换侧边栏"
            @click="appStore.toggleSidebar()"
          >
            <span aria-hidden="true">☰</span>
          </button>
          <div class="page-heading">
            <span class="crumb">OA / {{ pageTitle }}</span>
            <h1>{{ pageTitle }}</h1>
          </div>
        </div>

        <div class="topbar-right">
          <span class="shell-badge">App Shell 占位</span>
          <span class="user-chip">
            <span class="avatar" aria-hidden="true">管</span>
            <span>管理员</span>
          </span>
        </div>
      </header>

      <main id="main-content" class="content" tabindex="-1">
        <RouterView v-slot="{ Component }">
          <Transition name="page-fade" mode="out-in">
            <component :is="Component" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  min-height: 100vh;
  display: flex;
  background:
    radial-gradient(1100px 520px at 12% -8%, var(--env-aurora-1), transparent 62%),
    var(--bg-base);
  color: var(--text-primary);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    color var(--duration-base) var(--ease-standard);
}

.skip-link {
  position: absolute;
  left: var(--space-4);
  top: -48px;
  z-index: var(--z-skip-link);
  padding: var(--space-2) var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--surface-inverse);
  color: var(--text-inverse);
  font-size: var(--font-size-sm);
  transition: top var(--duration-fast) var(--ease-standard);
}

.skip-link:focus {
  top: var(--space-3);
}

.sidebar {
  position: sticky;
  top: 0;
  z-index: var(--z-sticky);
  height: 100vh;
  width: var(--layout-sidebar-width);
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 22px;
  padding: 22px var(--space-4);
  background-color: var(--glass-fallback-bg);
  background-image: var(--glass-bg);
  border-right: 1px solid var(--border-subtle);
  box-shadow: var(--glass-shadow);
  backdrop-filter: var(--glass-blur);
  -webkit-backdrop-filter: var(--glass-blur);
  overflow: hidden;
  transition:
    width var(--duration-base) var(--ease-standard),
    padding var(--duration-base) var(--ease-standard),
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: 0 6px;
  min-height: 44px;
}

.brand-mark {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-sm);
  display: grid;
  place-items: center;
  flex: none;
  background: linear-gradient(135deg, var(--accent-blue), var(--accent-blue-deep));
  color: var(--text-on-accent);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-bold);
  letter-spacing: 0.02em;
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
  color: var(--text-tertiary);
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.nav {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: 10px var(--space-3);
  border-radius: var(--radius-md);
  color: var(--text-secondary);
  transition: var(--transition-colors);
}

.nav-item:hover {
  background: var(--surface-hover);
  color: var(--text-primary);
}

.nav-item.router-link-active {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.nav-dot {
  width: 8px;
  height: 8px;
  border-radius: var(--radius-circle);
  background: currentColor;
  opacity: 0.35;
  flex: none;
}

.nav-item.router-link-active .nav-dot {
  opacity: 1;
  box-shadow: 0 0 0 4px var(--accent-blue-soft);
}

.nav-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  white-space: nowrap;
}

.nav-label {
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
}

.nav-hint {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.nav-item.router-link-active .nav-hint {
  color: var(--accent-blue-ink);
  opacity: 0.78;
}

.sidebar-foot {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-3) var(--space-1);
  border-top: 1px solid var(--border-subtle);
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
  white-space: nowrap;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: var(--radius-circle);
  flex: none;
  background: var(--success);
  box-shadow: 0 0 0 3px var(--success-soft);
}

.workspace {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: var(--z-header);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
  padding: 18px var(--layout-content-padding);
  background: var(--bg-base);
  border-bottom: 1px solid var(--border-subtle);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.topbar-left {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.collapse-btn {
  width: 38px;
  height: 38px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-primary);
  box-shadow: var(--shadow-xs);
  display: grid;
  place-items: center;
  flex: none;
  transition:
    transform var(--duration-fast) var(--ease-spring),
    background-color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.collapse-btn:hover {
  background: var(--surface-control-hover);
}

.collapse-btn:active {
  transform: scale(var(--press-scale));
}

.page-heading {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.crumb {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  letter-spacing: var(--letter-spacing-wide);
}

.page-heading h1 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.topbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: none;
}

.shell-badge {
  padding: 6px 10px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
  background: var(--accent-blue-soft);
  border: 1px solid var(--border-accent);
  white-space: nowrap;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  padding: 4px 10px 4px 4px;
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  border: 1px solid var(--border-default);
  font-size: 13px;
  font-weight: var(--font-weight-medium);
  color: var(--text-secondary);
  white-space: nowrap;
}

.avatar {
  width: 26px;
  height: 26px;
  border-radius: var(--radius-circle);
  display: grid;
  place-items: center;
  background: var(--surface-inverse);
  color: var(--text-inverse);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.content {
  flex: 1;
  width: 100%;
  max-width: var(--layout-content-max-width);
  margin: 0 auto;
  padding: var(--layout-content-padding);
  outline: none;
}

.is-collapsed .sidebar {
  width: var(--layout-sidebar-collapsed-width);
  padding-left: var(--space-3);
  padding-right: var(--space-3);
}

.is-collapsed .brand {
  justify-content: center;
  padding: 0;
}

.is-collapsed .brand-text,
.is-collapsed .nav-copy,
.is-collapsed .sidebar-foot span:last-child {
  display: none;
}

.is-collapsed .nav-item {
  justify-content: center;
  padding: var(--space-3) 0;
}

.is-collapsed .sidebar-foot {
  justify-content: center;
  padding: var(--space-3) 0 var(--space-1);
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

@media (max-width: 900px) {
  .sidebar {
    width: var(--layout-sidebar-collapsed-width);
    padding-left: var(--space-3);
    padding-right: var(--space-3);
  }

  .brand {
    justify-content: center;
    padding: 0;
  }

  .brand-text,
  .nav-copy,
  .sidebar-foot span:last-child {
    display: none;
  }

  .nav-item {
    justify-content: center;
    padding: var(--space-3) 0;
  }

  .sidebar-foot {
    justify-content: center;
    padding: var(--space-3) 0 var(--space-1);
  }
}

@media (max-width: 720px) {
  .topbar {
    padding: 14px var(--layout-content-padding-compact);
  }

  .content {
    padding: 18px var(--layout-content-padding-compact);
  }

  .shell-badge {
    display: none;
  }

  .user-chip {
    padding: var(--space-1);
  }

  .user-chip span:last-child {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .sidebar,
  .nav-item,
  .collapse-btn,
  .skip-link,
  .page-fade-enter-active,
  .page-fade-leave-active {
    transition: none;
  }
}
</style>