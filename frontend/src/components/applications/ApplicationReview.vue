<script setup lang="ts">
import { Building2, FileText, Info, Pencil, ShieldCheck, UserRound } from '@lucide/vue'
import type { ReviewSection } from './application-forms'

withDefaults(
  defineProps<{
    sections: ReviewSection[]
    typeName: string
    applicantName: string
    applicantDept: string
    disabled?: boolean
  }>(),
  { disabled: false },
)

const emit = defineEmits<{
  edit: [stepIndex: number]
}>()
</script>

<template>
  <div class="review" data-testid="application-review">
    <div class="review-meta">
      <span class="review-meta__item">
        <UserRound :size="15" :stroke-width="1.8" aria-hidden="true" />
        {{ applicantName || '当前用户' }}
      </span>
      <span class="review-meta__item">
        <Building2 :size="15" :stroke-width="1.8" aria-hidden="true" />
        {{ applicantDept || '未归属部门' }}
      </span>
      <span class="review-meta__item">
        <FileText :size="15" :stroke-width="1.8" aria-hidden="true" />
        {{ typeName }}
      </span>
    </div>

    <section
      v-for="section in sections"
      :key="section.key"
      class="review-section"
      :data-testid="`review-section-${section.key}`"
    >
      <header class="review-section__head">
        <h4>{{ section.title }}</h4>
        <button
          type="button"
          class="review-edit"
          :disabled="disabled"
          :data-testid="`review-edit-${section.key}`"
          @click="emit('edit', section.stepIndex)"
        >
          <Pencil :size="14" :stroke-width="1.8" aria-hidden="true" />
          修改
        </button>
      </header>

      <dl v-if="section.rows?.length" class="review-rows">
        <div v-for="row in section.rows" :key="row.label" class="review-row">
          <dt>{{ row.label }}</dt>
          <dd>{{ row.value }}</dd>
        </div>
      </dl>

      <div v-if="section.items" class="review-items-wrap">
        <ul v-if="section.items.length" class="review-items">
          <li v-for="(item, index) in section.items" :key="`${section.key}-${index}`" class="review-item">
            <div class="review-item__body">
              <strong>{{ item.title }}</strong>
              <small v-if="item.caption">{{ item.caption }}</small>
            </div>
            <span class="review-item__value">{{ item.value }}</span>
          </li>
        </ul>
        <p v-else class="review-empty">暂无明细，请返回上一步添加。</p>
        <p v-if="section.footnote" class="review-footnote" data-testid="review-total">
          {{ section.footnote }}
        </p>
      </div>
    </section>

    <div class="review-notice">
      <ShieldCheck :size="17" :stroke-width="1.8" aria-hidden="true" />
      <div>
        <strong>提交即启动审批流程</strong>
        <p>
          审批人由服务端根据组织架构、天数与金额分支解析；请求会携带幂等键，网络重试不会产生重复申请。
        </p>
      </div>
    </div>

    <p class="review-tip">
      <Info :size="14" :stroke-width="1.8" aria-hidden="true" />
      点击任一模块右上角「修改」可返回对应步骤调整，已填写内容会完整保留。
    </p>
  </div>
</template>

<style scoped>
.review {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.review-meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-4);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
}

.review-meta__item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.review-meta__item svg {
  color: var(--text-tertiary);
}

.review-section {
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-content);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
}

.review-section__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  border-bottom: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.review-section__head h4 {
  margin: 0;
  font-family: var(--font-display);
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.review-edit {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--accent-blue-ink);
  font-family: inherit;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  cursor: pointer;
  transition: var(--transition-colors);
}

.review-edit:hover:not(:disabled) {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
}

.review-edit:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.review-edit:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.review-rows {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-5);
  margin: 0;
  padding: var(--space-2) var(--space-4) var(--space-4);
}

.review-row {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: var(--space-3) 0;
  border-bottom: 1px solid var(--border-subtle);
  min-width: 0;
}

.review-row dt {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.review-row dd {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  line-height: var(--line-height-relaxed);
  overflow-wrap: anywhere;
  white-space: pre-wrap;
}

.review-items-wrap {
  padding: var(--space-3) var(--space-4) var(--space-4);
}

.review-items {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.review-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--space-4);
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
}

.review-item__body {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}

.review-item__body strong {
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  overflow-wrap: anywhere;
}

.review-item__body small {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
  overflow-wrap: anywhere;
}

.review-item__value {
  flex: none;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.review-empty {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.review-footnote {
  margin: var(--space-3) 0 0;
  padding-top: var(--space-3);
  border-top: 1px dashed var(--border-default);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.review-notice {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--accent-blue-soft);
  color: var(--text-secondary);
}

.review-notice svg {
  flex: none;
  margin-top: 2px;
  color: var(--accent-blue-ink);
}

.review-notice strong {
  display: block;
  margin-bottom: 4px;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.review-notice p {
  margin: 0;
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.review-tip {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.review-tip svg {
  flex: none;
  margin-top: 2px;
}

@media (max-width: 560px) {
  .review-rows {
    grid-template-columns: minmax(0, 1fr);
  }

  .review-item {
    flex-direction: column;
    gap: 6px;
  }
}
</style>