<script setup lang="ts">
import { computed } from 'vue'
import { AlertTriangle, CalendarClock, Megaphone, Pin, UserRound } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type { AnnouncementDetail } from '@/api/announcements'
import {
  categoryLabel,
  formatAnnouncementDateTime,
  priorityLabel,
  priorityTone,
  statusLabel,
  statusTone,
} from './announcement-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    detail: AnnouncementDetail | null
    loading?: boolean
    error?: string
  }>(),
  { loading: false, error: '' },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const hasDetail = computed(() => props.detail !== null)
</script>

<template>
  <SpringModal
    :open="open"
    :title="detail?.title || '公告详情'"
    :description="detail ? `${detail.noticeNo} · ${detail.publisherName} 发布` : '正在读取公告内容'"
    size="lg"
    @update:open="emit('update:open', $event)"
  >
    <div class="announcement-detail" data-testid="announcement-detail">
      <div v-if="loading && !hasDetail" class="announcement-detail__state" role="status">
        正在加载公告详情…
      </div>
      <div v-else-if="error && !hasDetail" class="announcement-detail__error" role="alert">
        <AlertTriangle :size="18" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>
      <template v-else-if="detail">
        <div class="announcement-detail__meta">
          <span class="announcement-pill" :data-tone="priorityTone(detail.priority)">
            {{ priorityLabel(detail.priority) }}
          </span>
          <span class="announcement-pill" data-tone="neutral">
            {{ categoryLabel(detail.category) }}
          </span>
          <span class="announcement-pill" :data-tone="statusTone(detail.status)">
            {{ statusLabel(detail.status) }}
          </span>
          <span v-if="detail.pinned" class="announcement-pill" data-tone="pinned">
            <Pin :size="12" :stroke-width="1.9" aria-hidden="true" />
            置顶
          </span>
          <span
            class="announcement-pill"
            :data-tone="detail.read ? 'read' : 'unread'"
            data-testid="detail-read-state"
          >
            {{ detail.read ? '已读' : '未读' }}
          </span>
        </div>

        <dl class="announcement-detail__facts">
          <div>
            <dt><Megaphone :size="14" :stroke-width="1.75" aria-hidden="true" /> 公告编号</dt>
            <dd>{{ detail.noticeNo }}</dd>
          </div>
          <div>
            <dt><UserRound :size="14" :stroke-width="1.75" aria-hidden="true" /> 发布人</dt>
            <dd>{{ detail.publisherName }}</dd>
          </div>
          <div>
            <dt><CalendarClock :size="14" :stroke-width="1.75" aria-hidden="true" /> 发布时间</dt>
            <dd>{{ formatAnnouncementDateTime(detail.publishedAt || detail.createdAt) }}</dd>
          </div>
          <div v-if="detail.read && detail.readAt">
            <dt>已读时间</dt>
            <dd data-testid="detail-read-at">{{ formatAnnouncementDateTime(detail.readAt) }}</dd>
          </div>
        </dl>

        <section v-if="detail.summary" class="announcement-detail__summary">
          <span>摘要</span>
          <p>{{ detail.summary }}</p>
        </section>

        <section class="announcement-detail__content" aria-label="公告正文">
          <h4>公告正文</h4>
          <p data-testid="detail-content">{{ detail.content }}</p>
        </section>

        <div v-if="detail.status === 'WITHDRAWN'" class="announcement-detail__withdrawn" role="note">
          <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
          <div>
            <strong>该公告已于 {{ formatAnnouncementDateTime(detail.withdrawnAt) }} 下架</strong>
            <p v-if="detail.withdrawReason">下架原因：{{ detail.withdrawReason }}</p>
          </div>
        </div>

        <p v-if="error" class="announcement-detail__inline-error" role="alert">{{ error }}</p>
      </template>
    </div>

    <template #footer>
      <MagneticButton
        variant="secondary"
        size="sm"
        :magnetic="false"
        data-testid="detail-close"
        @click="emit('update:open', false)"
      >
        关闭
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.announcement-detail {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.announcement-detail__state,
.announcement-detail__error {
  padding: var(--space-6);
  border-radius: var(--radius-sm);
  background: var(--surface-content);
  border: 1px solid var(--border-subtle);
  color: var(--text-tertiary);
  text-align: center;
}

.announcement-detail__error {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  color: var(--accent-red);
}

.announcement-detail__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
}

.announcement-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 10px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  line-height: 1.4;
  white-space: nowrap;
}

.announcement-pill[data-tone='urgent'] {
  background: color-mix(in srgb, var(--accent-red) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-red) 36%, transparent);
  color: var(--accent-red);
}

.announcement-pill[data-tone='important'] {
  background: color-mix(in srgb, var(--accent-amber) 16%, transparent);
  border-color: color-mix(in srgb, var(--accent-amber) 38%, transparent);
  color: var(--accent-amber);
}

.announcement-pill[data-tone='published'],
.announcement-pill[data-tone='read'] {
  background: color-mix(in srgb, var(--accent-green) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-green) 34%, transparent);
  color: var(--accent-green);
}

.announcement-pill[data-tone='unread'] {
  background: color-mix(in srgb, var(--accent-blue) 16%, transparent);
  border-color: color-mix(in srgb, var(--accent-blue) 36%, transparent);
  color: var(--accent-blue-ink);
}

.announcement-pill[data-tone='draft'] {
  background: color-mix(in srgb, var(--accent-purple) 14%, transparent);
  border-color: color-mix(in srgb, var(--accent-purple) 34%, transparent);
  color: var(--accent-purple);
}

.announcement-pill[data-tone='withdrawn'] {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.announcement-detail__facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
  margin: 0;
  padding: var(--space-4);
  border-radius: var(--radius-sm);
  background: var(--surface-content);
  border: 1px solid var(--border-subtle);
}

.announcement-detail__facts div {
  min-width: 0;
}

.announcement-detail__facts dt {
  display: flex;
  align-items: center;
  gap: 5px;
  margin: 0 0 3px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.announcement-detail__facts dd {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  overflow-wrap: anywhere;
}

.announcement-detail__summary {
  padding: var(--space-3) var(--space-4);
  border-left: 3px solid var(--accent-blue);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
}

.announcement-detail__summary span {
  display: block;
  margin-bottom: 4px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
}

.announcement-detail__summary p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.announcement-detail__content h4 {
  margin: 0 0 var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-caps);
}

.announcement-detail__content p {
  margin: 0;
  padding: var(--space-4);
  border-radius: var(--radius-sm);
  background: var(--surface-content);
  border: 1px solid var(--border-subtle);
  color: var(--text-primary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.announcement-detail__withdrawn {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--accent-amber) 36%, transparent);
  background: color-mix(in srgb, var(--accent-amber) 10%, transparent);
  color: var(--accent-amber);
  font-size: var(--font-size-sm);
}

.announcement-detail__withdrawn strong {
  display: block;
  font-weight: var(--font-weight-semibold);
}

.announcement-detail__withdrawn p {
  margin: 4px 0 0;
  color: var(--text-secondary);
}

.announcement-detail__inline-error {
  margin: 0;
  color: var(--accent-red);
  font-size: var(--font-size-sm);
}

@media (max-width: 520px) {
  .announcement-detail__facts {
    grid-template-columns: 1fr;
  }
}
</style>