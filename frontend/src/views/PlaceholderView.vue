<script setup lang="ts">
import { RouterLink } from 'vue-router'

defineProps<{
  stage: string
  title: string
  description: string
}>()
</script>

<template>
  <section class="placeholder-page">
    <div class="placeholder-card">
      <span class="stage-tag">{{ stage }}</span>
      <h2>{{ title }}</h2>
      <p class="desc">{{ description }}</p>
      <p class="note">当前为模块占位页，模块功能将在对应任务中实现。</p>
      <RouterLink to="/dashboard" class="back-link">← 返回工作台</RouterLink>
    </div>
  </section>
</template>

<style scoped>
.placeholder-page {
  display: grid;
  place-items: center;
  min-height: 52vh;
}

.placeholder-card {
  width: min(560px, 100%);
  padding: var(--space-8);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
}

.stage-tag {
  display: inline-block;
  margin-bottom: 14px;
  padding: 5px 10px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.placeholder-card h2 {
  margin: 0 0 10px;
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.desc {
  margin: 0 0 var(--space-4);
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.note {
  margin: 0 0 22px;
  padding: var(--space-3) 14px;
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: 1.6;
}

.back-link {
  font-size: 13px;
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
}

.back-link:hover {
  text-decoration: underline;
}
</style>