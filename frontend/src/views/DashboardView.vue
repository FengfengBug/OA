<script setup lang="ts">
import { RouterLink } from 'vue-router'

const stackBadges = ['Vue 3.5', 'Vite 8', 'Pinia 4', 'Vue Router 5', 'Lenis 1.3', 'Liquid Glass'] as const

const checklist = [
  'Task2.5：设计系统展示页已就绪，集中演示令牌与六大基础组件',
  'GlassSurface / MagneticButton / FluidTabs / SpringModal / ApprovalCard 可交互体验',
  'ToastIsland 由 App Shell 全局挂载，支持信息、成功、警告、危险与队列通知',
  '暗/亮主题可一键切换并持久化，滚动与动效继续尊重 reduced-motion',
] as const

const entries = [
  { to: '/design-system', title: '设计系统', desc: '令牌 / 六大组件 / 交互演示', stage: 'Task2.5' },
  { to: '/approvals', title: '审批中心', desc: '待办 / 已办 / 流程时间线', stage: 'Task6' },
  { to: '/applications', title: '业务单据', desc: '请假 / 报销 / 采购用印', stage: 'Task5' },
  { to: '/collaboration', title: '协同办公', desc: '公告 / 会议室 / 文件中心', stage: 'Task7' },
] as const
</script>

<template>
  <div class="page">
    <section class="hero">
      <div class="hero-copy">
        <p class="eyebrow">TASK 2.5 · DESIGN SYSTEM</p>
        <h2>设计系统展示页已就绪</h2>
        <p class="lead">
          设计令牌、六类基础组件与交互演示已汇总到「设计系统」页面；悬浮玻璃 App Shell、⌘K 命令面板与
          Dynamic Island 通知可继续联动体验，业务模块将在后续任务中逐一落位。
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
        <h3>App Shell 能力清单</h3>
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
  gap: var(--space-5);
}

.hero {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: var(--space-6);
  flex-wrap: wrap;
  padding: var(--space-7);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.hero-copy {
  min-width: 0;
  flex: 1 1 420px;
}

.eyebrow {
  margin: 0 0 10px;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-caps);
  color: var(--accent-blue-ink);
}

.hero h2 {
  margin: 0 0 10px;
  font-family: var(--font-display);
  font-size: clamp(26px, 4vw, var(--font-size-3xl));
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.lead {
  margin: 0;
  max-width: 660px;
  color: var(--text-tertiary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.pills {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  align-content: flex-start;
  max-width: 300px;
}

.pills span {
  padding: 6px 11px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  color: var(--text-secondary);
}

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--space-4);
}

.stat-card {
  padding: var(--space-5);
  border-radius: var(--radius-lg);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.stat-label {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.stat-value {
  margin-top: 10px;
  font-family: var(--font-display);
  font-size: var(--font-size-3xl);
  font-weight: var(--font-weight-bold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-none);
  font-variant-numeric: tabular-nums;
  color: var(--text-primary);
}

.stat-foot {
  margin-top: var(--space-2);
  font-size: var(--font-size-sm);
  color: var(--text-tertiary);
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: var(--space-4);
}

.panel {
  padding: 22px;
  border-radius: var(--radius-lg);
  background: var(--surface-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-xs);
  transition:
    background-color var(--duration-base) var(--ease-standard),
    border-color var(--duration-base) var(--ease-standard);
}

.panel h3 {
  margin: 0 0 14px;
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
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
  line-height: var(--line-height-normal);
  color: var(--text-secondary);
}

.check-mark {
  width: 18px;
  height: 18px;
  margin-top: 1px;
  border-radius: var(--radius-circle);
  display: grid;
  place-items: center;
  flex: none;
  background: var(--success-soft);
  color: var(--success-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-bold);
}

.entry-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.entry {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3) 14px;
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    transform var(--duration-fast) var(--ease-spring);
}

.entry:hover {
  background: var(--accent-blue-soft);
  transform: translateY(var(--hover-lift));
}

.entry-copy {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.entry strong {
  font-size: 13px;
  color: var(--text-primary);
}

.entry small {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.entry > span:last-child {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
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