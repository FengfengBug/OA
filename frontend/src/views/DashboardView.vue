<script setup lang="ts">
import { RouterLink } from 'vue-router'

const stackBadges = ['Vue 3.5', 'Vite 8', 'Pinia 4', 'Vue Router 5', 'TypeScript'] as const

const checklist = [
  'Vue 3.5 + TypeScript 严格模式，vue-tsc 类型检查通过',
  'Vite 8 开发服务器可启动，生产构建可输出 dist/',
  'Pinia 已挂载：点击顶栏 ☰ 可折叠侧边栏（store 驱动）',
  'Vue Router 5 已接通：App Shell 嵌套路由 + 模块占位页',
] as const

const entries = [
  { to: '/approvals', title: '审批中心', desc: '待办 / 已办 / 流程时间线', stage: 'Task6' },
  { to: '/applications', title: '业务单据', desc: '请假 / 报销 / 采购用印', stage: 'Task5' },
  { to: '/collaboration', title: '协同办公', desc: '公告 / 会议室 / 文件中心', stage: 'Task7' },
] as const
</script>

<template>
  <div class="page">
    <section class="hero">
      <div class="hero-copy">
        <p class="eyebrow">TASK 1.3 · FRONTEND SKELETON</p>
        <h2>前端骨架已就绪</h2>
        <p class="lead">
          Vue 3 + TypeScript + Vite + Pinia + Vue Router 已接通，App Shell
          占位完成。后续任务将在此之上叠加设计系统、认证、工作流与业务页面。
        </p>
      </div>
      <div class="pills" aria-label="前端技术栈">
        <span v-for="badge in stackBadges" :key="badge">{{ badge }}</span>
      </div>
    </section>

    <section class="stats" aria-label="工作台概览占位">
      <article class="stat-card">
        <span class="stat-label">待办审批</span>
        <div class="stat-value">—</div>
        <div class="stat-foot">接入 Flowable 后显示真实数据</div>
      </article>
      <article class="stat-card">
        <span class="stat-label">进行中流程</span>
        <div class="stat-value">—</div>
        <div class="stat-foot">Task4 工作流核心接入</div>
      </article>
      <article class="stat-card">
        <span class="stat-label">未读通知</span>
        <div class="stat-value">—</div>
        <div class="stat-foot">Task6 实时通知接入</div>
      </article>
    </section>

    <section class="grid">
      <article class="panel">
        <h3>骨架验证清单</h3>
        <ul class="checklist">
          <li v-for="item in checklist" :key="item">
            <span class="check-mark" aria-hidden="true">✓</span>
            <span>{{ item }}</span>
          </li>
        </ul>
      </article>

      <article class="panel">
        <h3>后续模块入口</h3>
        <div class="entry-list">
          <RouterLink v-for="entry in entries" :key="entry.to" :to="entry.to" class="entry">
            <span class="entry-copy">
              <strong>{{ entry.title }}</strong>
              <small>{{ entry.desc }}</small>
            </span>
            <span>{{ entry.stage }} →</span>
          </RouterLink>
        </div>
      </article>
    </section>
  </div>
</template>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.hero {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24px;
  flex-wrap: wrap;
  padding: 28px;
  border-radius: 24px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.03);
}

.hero-copy {
  min-width: 0;
  flex: 1 1 420px;
}

.eyebrow {
  margin: 0 0 10px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.12em;
  color: #0a6cff;
}

.hero h2 {
  margin: 0 0 10px;
  font-size: clamp(26px, 4vw, 34px);
  letter-spacing: -0.03em;
  line-height: 1.15;
}

.lead {
  margin: 0;
  max-width: 660px;
  color: #6e6e73;
  font-size: 14px;
  line-height: 1.75;
}

.pills {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-content: flex-start;
  max-width: 300px;
}

.pills span {
  padding: 6px 11px;
  border-radius: 999px;
  background: #f5f5f7;
  border: 1px solid #e6e6eb;
  font-size: 12px;
  font-weight: 550;
  color: #424245;
}

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 16px;
}

.stat-card {
  padding: 20px;
  border-radius: 20px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
}

.stat-label {
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: #86868b;
}

.stat-value {
  margin-top: 10px;
  font-size: 36px;
  font-weight: 700;
  letter-spacing: -0.04em;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.stat-foot {
  margin-top: 8px;
  font-size: 12px;
  color: #a1a1a6;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 16px;
}

.panel {
  padding: 22px;
  border-radius: 20px;
  background: #ffffff;
  border: 1px solid #e6e6eb;
}

.panel h3 {
  margin: 0 0 14px;
  font-size: 15px;
  letter-spacing: -0.01em;
}

.checklist {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.checklist li {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 13px;
  line-height: 1.55;
  color: #424245;
}

.check-mark {
  width: 18px;
  height: 18px;
  margin-top: 1px;
  border-radius: 50%;
  display: grid;
  place-items: center;
  flex: none;
  background: #e8f8ed;
  color: #1c9c44;
  font-size: 11px;
  font-weight: 700;
}

.entry-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.entry {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border-radius: 14px;
  background: #f5f5f7;
  transition: background-color 0.16s ease, transform 0.16s ease;
}

.entry:hover {
  background: #eef5ff;
  transform: translateY(-1px);
}

.entry-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.entry strong {
  font-size: 13px;
}

.entry small {
  font-size: 11px;
  color: #86868b;
}

.entry > span:last-child {
  font-size: 12px;
  font-weight: 600;
  color: #0a6cff;
  white-space: nowrap;
}

@media (max-width: 720px) {
  .hero {
    padding: 22px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .entry {
    transition: none;
  }
}
</style>