<script setup lang="ts">
import { ref, watch } from 'vue'
import { AlertTriangle, RefreshCw, Search, Users } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type {
  AnnouncementReadStatus,
  AnnouncementRecipient,
  AnnouncementStats,
  PageResult,
} from '@/api/announcements'
import AnnouncementPagination from './AnnouncementPagination.vue'
import {
  ANNOUNCEMENT_LIMITS,
  formatAnnouncementDateTime,
  formatReadRate,
  readRateWidth,
} from './announcement-presenter'

export interface AnnouncementStatsQuery {
  page: number
  size: number
  readStatus: AnnouncementReadStatus
  keyword: string
}

const props = withDefaults(
  defineProps<{
    open: boolean
    noticeNo?: string
    title?: string
    stats?: AnnouncementStats | null
    readers?: PageResult<AnnouncementRecipient> | null
    loading?: boolean
    readersLoading?: boolean
    error?: string
    filter?: { readStatus: AnnouncementReadStatus; keyword: string }
    page?: number
    pageSize?: number
  }>(),
  {
    noticeNo: '',
    title: '',
    stats: null,
    readers: null,
    loading: false,
    readersLoading: false,
    error: '',
    filter: () => ({ readStatus: 'ALL', keyword: '' }),
    page: 1,
    pageSize: 10,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  query: [query: AnnouncementStatsQuery]
}>()

const keywordInput = ref('')
const readStatus = ref<AnnouncementReadStatus>('ALL')

const READ_FILTERS: Array<{ value: AnnouncementReadStatus; label: string }> = [
  { value: 'ALL', label: '全部' },
  { value: 'READ', label: '已读' },
  { value: 'UNREAD', label: '未读' },
]

watch(
  () => [props.open, props.filter.readStatus, props.filter.keyword] as const,
  ([open, status, keyword]) => {
    if (!open) return
    readStatus.value = status
    keywordInput.value = keyword
  },
  { immediate: true },
)

function currentQuery(overrides: Partial<AnnouncementStatsQuery> = {}): AnnouncementStatsQuery {
  return {
    page: 1,
    size: props.pageSize,
    readStatus: readStatus.value,
    keyword: keywordInput.value.trim(),
    ...overrides,
  }
}

function selectStatus(value: AnnouncementReadStatus) {
  if (readStatus.value === value) return
  readStatus.value = value
  emit('query', currentQuery())
}

function submitSearch() {
  emit('query', currentQuery())
}

function clearSearch() {
  keywordInput.value = ''
  emit('query', currentQuery())
}

function handlePageChange(next: number) {
  emit('query', currentQuery({ page: next }))
}

function retry() {
  emit('query', currentQuery({ page: props.page }))
}
</script>

<template>
  <SpringModal
    :open="open"
    :title="title || '公告已读统计'"
    :description="noticeNo ? `公告编号 ${noticeNo} · 接收人按当前启用用户口径实时统计` : '接收人已读/未读统计'"
    size="lg"
    @update:open="emit('update:open', $event)"
  >
    <div class="announcement-stats" data-testid="announcement-stats">
      <div v-if="error" class="announcement-stats__error" role="alert">
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
        <MagneticButton variant="ghost" size="sm" :magnetic="false" data-testid="stats-retry" @click="retry">
          重试
        </MagneticButton>
      </div>

      <template v-if="stats">
        <div class="announcement-stats__summary" aria-label="已读概览">
          <div class="stats-tile">
            <span>接收人总数</span>
            <strong data-testid="stats-total">{{ stats.totalRecipients }}</strong>
          </div>
          <div class="stats-tile">
            <span>已读人数</span>
            <strong data-testid="stats-read">{{ stats.readCount }}</strong>
          </div>
          <div class="stats-tile">
            <span>未读人数</span>
            <strong data-testid="stats-unread">{{ stats.unreadCount }}</strong>
          </div>
          <div class="stats-tile">
            <span>已读率</span>
            <strong data-testid="stats-rate">{{ formatReadRate(stats.readRate) }}</strong>
          </div>
        </div>

        <div class="announcement-stats__progress" aria-hidden="true">
          <div
            class="announcement-stats__progress-bar"
            :style="{ width: `${readRateWidth(stats.readRate)}%` }"
          ></div>
        </div>
      </template>
      <div v-else-if="loading" class="announcement-stats__loading" role="status">
        正在加载统计数据…
      </div>

      <section class="announcement-stats__readers" aria-label="接收人明细">
        <div class="announcement-stats__toolbar">
          <div class="announcement-stats__filters" role="group" aria-label="按已读状态筛选">
            <button
              v-for="item in READ_FILTERS"
              :key="item.value"
              type="button"
              class="announcement-stats__chip"
              :class="{ 'is-active': readStatus === item.value }"
              :aria-pressed="readStatus === item.value"
              :data-testid="`stats-filter-${item.value}`"
              @click="selectStatus(item.value)"
            >
              {{ item.label }}
            </button>
          </div>

          <div class="announcement-stats__search">
            <Search :size="14" :stroke-width="1.75" aria-hidden="true" />
            <input
              v-model="keywordInput"
              type="search"
              :maxlength="ANNOUNCEMENT_LIMITS.keyword"
              placeholder="搜索姓名 / 用户名 / 部门"
              aria-label="搜索接收人"
              autocomplete="off"
              data-testid="stats-reader-keyword"
              @keydown.enter.prevent="submitSearch"
            />
            <button
              v-if="keywordInput"
              type="button"
              class="announcement-stats__clear"
              aria-label="清空搜索"
              @click="clearSearch"
            >
              ×
            </button>
            <MagneticButton
              variant="secondary"
              size="sm"
              :magnetic="false"
              data-testid="stats-reader-search"
              @click="submitSearch"
            >
              查询
            </MagneticButton>
          </div>
        </div>

        <div v-if="readersLoading" class="announcement-stats__loading" role="status">
          <RefreshCw :size="15" :stroke-width="1.8" aria-hidden="true" />
          正在加载接收人…
        </div>
        <div v-else-if="!readers || readers.records.length === 0" class="announcement-stats__empty">
          <Users :size="22" :stroke-width="1.6" aria-hidden="true" />
          <p>当前筛选条件下没有接收人记录</p>
        </div>
        <ul v-else class="reader-list">
          <li
            v-for="reader in readers.records"
            :key="reader.userId"
            class="reader-row"
            :data-testid="`reader-row-${reader.userId}`"
          >
            <div class="reader-row__person">
              <strong>{{ reader.realName || reader.username }}</strong>
              <span>@{{ reader.username }}<template v-if="reader.deptName"> · {{ reader.deptName }}</template></span>
            </div>
            <span
              class="reader-row__state"
              :class="reader.read ? 'is-read' : 'is-unread'"
            >
              {{ reader.read ? '已读' : '未读' }}
            </span>
            <span class="reader-row__time">
              {{ reader.read ? formatAnnouncementDateTime(reader.readAt) : '尚未查看' }}
            </span>
          </li>
        </ul>

        <AnnouncementPagination
          v-if="readers"
          :page="page"
          :total="readers.total"
          :size="pageSize"
          :disabled="readersLoading"
          aria-label="接收人分页"
          test-id-prefix="stats-pagination"
          @change="handlePageChange"
        />
      </section>
    </div>

    <template #footer>
      <MagneticButton
        variant="secondary"
        size="sm"
        :magnetic="false"
        data-testid="stats-close"
        @click="emit('update:open', false)"
      >
        关闭
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.announcement-stats {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.announcement-stats__error {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--space-2);
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--accent-red) 36%, transparent);
  background: color-mix(in srgb, var(--accent-red) 10%, transparent);
  color: var(--accent-red);
  font-size: var(--font-size-sm);
}

.announcement-stats__summary {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--space-3);
}

.stats-tile {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
  min-width: 0;
}

.stats-tile span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.stats-tile strong {
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.announcement-stats__progress {
  height: 8px;
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  overflow: hidden;
}

.announcement-stats__progress-bar {
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, var(--accent-blue), var(--accent-green));
  transition: width var(--duration-base) var(--ease-out);
}

.announcement-stats__readers {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  min-width: 0;
}

.announcement-stats__toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.announcement-stats__filters {
  display: inline-flex;
  gap: 4px;
  padding: 4px;
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  border: 1px solid var(--border-subtle);
}

.announcement-stats__chip {
  border: 0;
  border-radius: var(--radius-pill);
  padding: 5px 12px;
  background: transparent;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    color var(--duration-fast) var(--ease-standard);
}

.announcement-stats__chip.is-active {
  background: var(--surface-selected);
  color: var(--text-primary);
  box-shadow: var(--shadow-xs);
}

.announcement-stats__search {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1 1 240px;
  max-width: 360px;
  padding: 4px 4px 4px 10px;
  border-radius: var(--radius-pill);
  border: 1px solid var(--border-default);
  background: var(--surface-content);
  color: var(--text-tertiary);
}

.announcement-stats__search:focus-within {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.announcement-stats__search input {
  flex: 1;
  min-width: 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
}

.announcement-stats__search input::placeholder {
  color: var(--text-tertiary);
}

.announcement-stats__clear {
  width: 24px;
  height: 24px;
  flex: none;
  border: 0;
  border-radius: var(--radius-circle);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: 16px;
  line-height: 1;
}

.announcement-stats__loading,
.announcement-stats__empty {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  padding: var(--space-6) var(--space-4);
  border-radius: var(--radius-sm);
  border: 1px dashed var(--border-default);
  background: var(--surface-content);
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  text-align: center;
}

.announcement-stats__empty {
  flex-direction: column;
}

.announcement-stats__empty p {
  margin: 0;
}

.reader-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.reader-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto auto;
  align-items: center;
  gap: var(--space-3);
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--surface-content);
}

.reader-row__person {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.reader-row__person strong {
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.reader-row__person span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.reader-row__state {
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.reader-row__state.is-read {
  color: var(--accent-green);
  background: color-mix(in srgb, var(--accent-green) 14%, transparent);
}

.reader-row__state.is-unread {
  color: var(--accent-blue-ink);
  background: color-mix(in srgb, var(--accent-blue) 14%, transparent);
}

.reader-row__time {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

@media (max-width: 560px) {
  .announcement-stats__summary {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .announcement-stats__search {
    max-width: none;
  }

  .reader-row {
    grid-template-columns: minmax(0, 1fr) auto;
  }

  .reader-row__time {
    grid-column: 1 / -1;
  }
}
</style>