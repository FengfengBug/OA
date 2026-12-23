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
      <p class="note">当前为 Task1.3 前端骨架占位页，模块功能将在对应任务中实现。</p>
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
  padding: 32px;
  border-radius: 24px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.03);
}

.stage-tag {
  display: inline-block;
  margin-bottom: 14px;
  padding: 5px 10px;
  border-radius: 999px;
  background: #eef5ff;
  color: #0a6cff;
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.04em;
}

.placeholder-card h2 {
  margin: 0 0 10px;
  font-size: 26px;
  letter-spacing: -0.03em;
}

.desc {
  margin: 0 0 16px;
  color: #424245;
  font-size: 14px;
  line-height: 1.75;
}

.note {
  margin: 0 0 22px;
  padding: 12px 14px;
  border-radius: 12px;
  background: #f5f5f7;
  color: #6e6e73;
  font-size: 12px;
  line-height: 1.6;
}

.back-link {
  font-size: 13px;
  font-weight: 600;
  color: #0a6cff;
}

.back-link:hover {
  text-decoration: underline;
}
</style>