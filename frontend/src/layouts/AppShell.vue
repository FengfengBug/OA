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
        <span>Task1.3 骨架占位</span>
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
    radial-gradient(1100px 520px at 12% -8%, rgba(10, 132, 255, 0.08), transparent 62%),
    #f5f5f7;
  color: #1d1d1f;
}

.skip-link {
  position: absolute;
  left: 16px;
  top: -48px;
  z-index: 100;
  padding: 8px 12px;
  border-radius: 10px;
  background: #1d1d1f;
  color: #fff;
  font-size: 13px;
  transition: top 0.16s ease;
}

.skip-link:focus {
  top: 12px;
}

.sidebar {
  position: sticky;
  top: 0;
  height: 100vh;
  width: 248px;
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 22px;
  padding: 22px 16px;
  background: #ffffff;
  border-right: 1px solid #e6e6eb;
  overflow: hidden;
  transition: width 0.22s ease, padding 0.22s ease;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 6px;
  min-height: 44px;
}

.brand-mark {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  flex: none;
  background: linear-gradient(135deg, #3aa0ff, #0a6cff);
  color: #ffffff;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.02em;
  box-shadow: 0 8px 18px rgba(10, 108, 255, 0.24);
}

.brand-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.25;
  white-space: nowrap;
}

.brand-text strong {
  font-size: 15px;
  font-weight: 650;
  letter-spacing: -0.01em;
}

.brand-text span {
  font-size: 10px;
  color: #86868b;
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
  gap: 12px;
  padding: 10px 12px;
  border-radius: 14px;
  color: #424245;
  transition: background-color 0.18s ease, color 0.18s ease;
}

.nav-item:hover {
  background: #f5f5f7;
  color: #1d1d1f;
}

.nav-item.router-link-active {
  background: #eef5ff;
  color: #0a6cff;
}

.nav-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.35;
  flex: none;
}

.nav-item.router-link-active .nav-dot {
  opacity: 1;
  box-shadow: 0 0 0 4px rgba(10, 132, 255, 0.12);
}

.nav-copy {
  display: flex;
  flex-direction: column;
  gap: 1px;
  white-space: nowrap;
}

.nav-label {
  font-size: 14px;
  font-weight: 600;
}

.nav-hint {
  font-size: 11px;
  color: #86868b;
}

.nav-item.router-link-active .nav-hint {
  color: rgba(10, 108, 255, 0.72);
}

.sidebar-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 12px 4px;
  border-top: 1px solid #f0f0f2;
  font-size: 12px;
  color: #86868b;
  white-space: nowrap;
}

.status-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: none;
  background: #30d158;
  box-shadow: 0 0 0 3px rgba(48, 209, 88, 0.16);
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
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 18px 28px;
  background: #f5f5f7;
  border-bottom: 1px solid #e6e6eb;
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
  border-radius: 12px;
  border: 1px solid #dedee3;
  background: #ffffff;
  display: grid;
  place-items: center;
  flex: none;
  transition: transform 0.15s ease, background-color 0.15s ease;
}

.collapse-btn:hover {
  background: #fafafa;
}

.collapse-btn:active {
  transform: scale(0.96);
}

.page-heading {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.crumb {
  font-size: 11px;
  color: #86868b;
  letter-spacing: 0.04em;
}

.page-heading h1 {
  margin: 0;
  font-size: 19px;
  font-weight: 650;
  letter-spacing: -0.01em;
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
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  color: #0a6cff;
  background: #eef5ff;
  border: 1px solid rgba(10, 132, 255, 0.16);
  white-space: nowrap;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 4px;
  border-radius: 999px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
  font-size: 13px;
  font-weight: 550;
  color: #424245;
  white-space: nowrap;
}

.avatar {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  background: #1d1d1f;
  color: #ffffff;
  font-size: 11px;
  font-weight: 600;
}

.content {
  flex: 1;
  width: 100%;
  max-width: 1320px;
  margin: 0 auto;
  padding: 28px;
  outline: none;
}

.is-collapsed .sidebar {
  width: 78px;
  padding-left: 12px;
  padding-right: 12px;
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
  padding: 12px 0;
}

.is-collapsed .sidebar-foot {
  justify-content: center;
  padding: 12px 0 4px;
}

.page-fade-enter-active,
.page-fade-leave-active {
  transition: opacity 0.16s ease, transform 0.16s ease;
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
    width: 78px;
    padding-left: 12px;
    padding-right: 12px;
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
    padding: 12px 0;
  }

  .sidebar-foot {
    justify-content: center;
    padding: 12px 0 4px;
  }
}

@media (max-width: 720px) {
  .topbar {
    padding: 14px 16px;
  }

  .content {
    padding: 18px 16px;
  }

  .shell-badge {
    display: none;
  }

  .user-chip {
    padding: 4px;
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