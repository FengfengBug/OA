<script setup lang="ts">
import { RouterLink } from 'vue-router'
</script>

<template>
  <section class="not-found">
    <div class="card">
      <span class="code">404</span>
      <h2>页面未找到</h2>
      <p>你访问的地址不存在，或该模块尚未启用。</p>
      <RouterLink to="/dashboard" class="back-link">返回工作台</RouterLink>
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
  padding: 32px;
  text-align: center;
  border-radius: 24px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
}

.code {
  display: inline-block;
  font-size: 44px;
  font-weight: 700;
  letter-spacing: -0.04em;
  color: #0a6cff;
  font-variant-numeric: tabular-nums;
}

.card h2 {
  margin: 8px 0 10px;
  font-size: 22px;
  letter-spacing: -0.02em;
}

.card p {
  margin: 0 0 20px;
  color: #6e6e73;
  font-size: 13px;
}

.back-link {
  display: inline-block;
  padding: 10px 16px;
  border-radius: 999px;
  background: #1d1d1f;
  color: #ffffff;
  font-size: 13px;
  font-weight: 600;
}
</style>