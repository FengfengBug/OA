<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const authStore = useAuthStore()
</script>

<template>
  <section class="not-found">
    <div class="card">
      <span class="code">404</span>
      <h2>页面未找到</h2>
      <p>你访问的地址不存在，或当前账号未被授予该菜单权限。</p>
      <RouterLink :to="authStore.firstAccessiblePath" class="back-link">返回可访问页面</RouterLink>
    </div>
  </section>
</template>

<style scoped>
.not-found {
  display: grid;
  place-items: center;
  min-height: 52vh;
}

.card {
  width: min(480px, 100%);
  padding: var(--space-8);
  text-align: center;
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.code {
  display: inline-block;
  font-family: var(--font-display);
  font-size: var(--font-size-4xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tighter);
  color: var(--accent-blue-ink);
  font-variant-numeric: tabular-nums;
}

.card h2 {
  margin: var(--space-2) 0 10px;
  font-family: var(--font-display);
  font-size: 22px;
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.card p {
  margin: 0 0 var(--space-5);
  color: var(--text-tertiary);
  font-size: 13px;
}

.back-link {
  display: inline-block;
  padding: 10px var(--space-4);
  border-radius: var(--radius-pill);
  background: var(--surface-inverse);
  color: var(--text-inverse);
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
}
</style>