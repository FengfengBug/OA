<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { LogOut, RefreshCw, ShieldAlert } from '@lucide/vue'
import { MagneticButton } from '@/design-system'
import { resetDynamicRoutes, syncDynamicRoutes } from '@/router/dynamicRoutes'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const syncing = ref(false)
const message = ref('')

async function retry() {
  if (syncing.value) return
  syncing.value = true
  message.value = ''
  try {
    const ok = await auth.reloadContext()
    if (ok) {
      syncDynamicRoutes(router, auth.menus)
      if (auth.firstAccessiblePath !== '/forbidden') {
        await router.replace(auth.firstAccessiblePath)
        return
      }
      message.value = '当前账号仍未分配任何可访问菜单，请联系管理员配置角色菜单。'
    } else {
      await router.replace({ name: 'login' })
    }
  } finally {
    syncing.value = false
  }
}

async function logout() {
  if (syncing.value) return
  syncing.value = true
  try {
    await auth.logout()
    resetDynamicRoutes(router)
    await router.replace({ name: 'login' })
  } finally {
    syncing.value = false
  }
}
</script>

<template>
  <section class="forbidden-page">
    <div class="forbidden-card">
      <span class="forbidden-icon" aria-hidden="true">
        <ShieldAlert :size="26" :stroke-width="1.7" />
      </span>
      <span class="code">403</span>
      <h2>暂无可访问的菜单</h2>
      <p>
        当前账号尚未被授予任何可见菜单权限。请联系管理员在「角色管理」中分配菜单后点击重新同步，
        权限变更无需重新登录即可生效。
      </p>
      <p v-if="message" class="forbidden-message" role="status">{{ message }}</p>
      <div class="forbidden-actions">
        <MagneticButton :loading="syncing" :disabled="syncing" @click="retry">
          <RefreshCw :size="16" :stroke-width="1.8" aria-hidden="true" />
          重新同步权限
        </MagneticButton>
        <MagneticButton
          variant="secondary"
          :disabled="syncing"
          @click="logout"
        >
          <LogOut :size="16" :stroke-width="1.8" aria-hidden="true" />
          退出并切换账号
        </MagneticButton>
      </div>
    </div>
  </section>
</template>

<style scoped>
.forbidden-page {
  display: grid;
  place-items: center;
  min-height: 56vh;
}

.forbidden-card {
  width: min(540px, 100%);
  padding: var(--space-8);
  text-align: center;
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.forbidden-icon {
  width: 52px;
  height: 52px;
  margin: 0 auto var(--space-4);
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.code {
  display: block;
  font-family: var(--font-display);
  font-size: var(--font-size-4xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tighter);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.forbidden-card h2 {
  margin: var(--space-2) 0 var(--space-3);
  font-family: var(--font-display);
  font-size: 22px;
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.forbidden-card p {
  margin: 0 0 var(--space-5);
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.forbidden-message {
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--warning-soft);
  color: var(--warning-ink);
  font-size: var(--font-size-sm);
}

.forbidden-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--space-3);
}
</style>