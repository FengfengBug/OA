<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle, Pin, Save } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type { AnnouncementDetail, SaveAnnouncementPayload } from '@/api/announcements'
import {
  ANNOUNCEMENT_LIMITS,
  CATEGORY_OPTIONS,
  PRIORITY_OPTIONS,
  announcementFormFromDetail,
  emptyAnnouncementForm,
  validateAnnouncementForm,
} from './announcement-presenter'
import type {
  AnnouncementFormErrors,
  AnnouncementFormState,
} from './announcement-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    mode?: 'create' | 'edit'
    initial?: AnnouncementDetail | null
    submitting?: boolean
    error?: string
  }>(),
  {
    mode: 'create',
    initial: null,
    submitting: false,
    error: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: SaveAnnouncementPayload]
}>()

const form = reactive<AnnouncementFormState>(emptyAnnouncementForm())
const errors = ref<AnnouncementFormErrors>({})

const modalTitle = computed(() => (props.mode === 'edit' ? '编辑公告草稿' : '新建公告草稿'))
const modalDescription = computed(() =>
  props.mode === 'edit'
    ? '仅草稿可编辑；保存后仍保持草稿状态，发布后才会向启用用户推送实时通知。'
    : '新建后保存为草稿，确认内容无误后再发布；发布时将自动记录发布人已读并推送实时通知。',
)

function resetForm() {
  Object.assign(form, props.mode === 'edit' ? announcementFormFromDetail(props.initial) : emptyAnnouncementForm())
  errors.value = {}
}

watch(
  () => [props.open, props.mode, props.initial] as const,
  ([open]) => {
    if (open) resetForm()
  },
  { immediate: true },
)

function clearError(field: keyof AnnouncementFormState) {
  if (errors.value[field]) {
    const next = { ...errors.value }
    delete next[field]
    errors.value = next
  }
}

function handleSubmit() {
  if (props.submitting) return
  const result = validateAnnouncementForm(form)
  errors.value = result.errors
  if (!result.valid || !result.payload) return
  emit('submit', result.payload)
}
</script>

<template>
  <SpringModal
    :open="open"
    :title="modalTitle"
    :description="modalDescription"
    size="lg"
    :close-on-overlay="!submitting"
    :close-on-esc="!submitting"
    @update:open="emit('update:open', $event)"
  >
    <form
      id="announcement-editor-form"
      class="announcement-editor"
      novalidate
      data-testid="announcement-editor"
      @submit.prevent="handleSubmit"
    >
      <div v-if="error" class="announcement-editor__server-error" role="alert" data-testid="editor-server-error">
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>

      <div class="announcement-editor__field">
        <label for="announcement-title">
          公告标题 <span class="announcement-editor__required">*</span>
        </label>
        <input
          id="announcement-title"
          v-model="form.title"
          class="announcement-editor__input"
          type="text"
          :maxlength="ANNOUNCEMENT_LIMITS.title"
          placeholder="例如：关于元旦放假安排的通知"
          autocomplete="off"
          data-testid="editor-title"
          :aria-invalid="Boolean(errors.title)"
          @input="clearError('title')"
        />
        <div class="announcement-editor__meta">
          <span v-if="errors.title" class="announcement-editor__error" role="alert" data-testid="editor-error-title">
            {{ errors.title }}
          </span>
          <span v-else />
          <span>{{ form.title.trim().length }} / {{ ANNOUNCEMENT_LIMITS.title }}</span>
        </div>
      </div>

      <div class="announcement-editor__row">
        <div class="announcement-editor__field">
          <label for="announcement-category">公告分类</label>
          <select
            id="announcement-category"
            v-model="form.category"
            class="announcement-editor__input"
            data-testid="editor-category"
            @change="clearError('category')"
          >
            <option v-for="item in CATEGORY_OPTIONS" :key="item.value" :value="item.value">
              {{ item.label }}（{{ item.value }}）
            </option>
          </select>
          <span v-if="errors.category" class="announcement-editor__error" role="alert">
            {{ errors.category }}
          </span>
        </div>

        <div class="announcement-editor__field">
          <label for="announcement-priority">优先级</label>
          <select
            id="announcement-priority"
            v-model="form.priority"
            class="announcement-editor__input"
            data-testid="editor-priority"
            @change="clearError('priority')"
          >
            <option v-for="item in PRIORITY_OPTIONS" :key="item.value" :value="item.value">
              {{ item.label }}（{{ item.value }}）
            </option>
          </select>
          <span v-if="errors.priority" class="announcement-editor__error" role="alert">
            {{ errors.priority }}
          </span>
        </div>
      </div>

      <label class="announcement-editor__pin" for="announcement-pinned">
        <input
          id="announcement-pinned"
          v-model="form.pinned"
          type="checkbox"
          data-testid="editor-pinned"
        />
        <span class="announcement-editor__pin-mark" aria-hidden="true">
          <Pin :size="14" :stroke-width="1.9" />
        </span>
        <span>
          <strong>置顶展示</strong>
          <small>置顶公告会排在阅读列表最前面</small>
        </span>
      </label>

      <div class="announcement-editor__field">
        <label for="announcement-summary">公告摘要</label>
        <textarea
          id="announcement-summary"
          v-model="form.summary"
          class="announcement-editor__input announcement-editor__textarea"
          rows="2"
          :maxlength="ANNOUNCEMENT_LIMITS.summary"
          placeholder="可选，将用于卡片摘要与通知内容；留空时自动截取正文开头"
          data-testid="editor-summary"
          :aria-invalid="Boolean(errors.summary)"
          @input="clearError('summary')"
        />
        <div class="announcement-editor__meta">
          <span v-if="errors.summary" class="announcement-editor__error" role="alert" data-testid="editor-error-summary">
            {{ errors.summary }}
          </span>
          <span v-else />
          <span>{{ form.summary.trim().length }} / {{ ANNOUNCEMENT_LIMITS.summary }}</span>
        </div>
      </div>

      <div class="announcement-editor__field">
        <label for="announcement-content">
          公告正文 <span class="announcement-editor__required">*</span>
        </label>
        <textarea
          id="announcement-content"
          v-model="form.content"
          class="announcement-editor__input announcement-editor__textarea announcement-editor__textarea--content"
          rows="8"
          :maxlength="ANNOUNCEMENT_LIMITS.content"
          placeholder="请输入公告正文（纯文本，支持换行）"
          data-testid="editor-content"
          :aria-invalid="Boolean(errors.content)"
          @input="clearError('content')"
        />
        <div class="announcement-editor__meta">
          <span v-if="errors.content" class="announcement-editor__error" role="alert" data-testid="editor-error-content">
            {{ errors.content }}
          </span>
          <span v-else />
          <span>{{ form.content.trim().length }} / {{ ANNOUNCEMENT_LIMITS.content }}</span>
        </div>
      </div>
    </form>

    <template #footer>
      <MagneticButton
        variant="ghost"
        size="sm"
        :magnetic="false"
        :disabled="submitting"
        data-testid="editor-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        variant="primary"
        size="sm"
        :magnetic="false"
        :loading="submitting"
        data-testid="editor-submit"
        @click="handleSubmit"
      >
        <Save v-if="!submitting" :size="14" :stroke-width="1.8" aria-hidden="true" />
        {{ mode === 'edit' ? '保存修改' : '保存草稿' }}
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.announcement-editor {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  min-width: 0;
}

.announcement-editor__server-error {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--accent-red) 38%, transparent);
  background: color-mix(in srgb, var(--accent-red) 12%, transparent);
  color: var(--accent-red);
  font-size: var(--font-size-sm);
}

.announcement-editor__field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.announcement-editor__field label {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.announcement-editor__required {
  color: var(--accent-red);
}

.announcement-editor__input {
  width: 100%;
  min-width: 0;
  padding: 10px 12px;
  border-radius: var(--radius-xs);
  border: 1px solid var(--border-default);
  background: var(--surface-input, var(--surface-content));
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  outline: none;
  transition:
    border-color var(--duration-fast) var(--ease-standard),
    box-shadow var(--duration-fast) var(--ease-standard);
}

.announcement-editor__input::placeholder {
  color: var(--text-tertiary);
}

.announcement-editor__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.announcement-editor__input[aria-invalid='true'] {
  border-color: var(--accent-red);
}

.announcement-editor__textarea {
  resize: vertical;
  min-height: 64px;
}

.announcement-editor__textarea--content {
  min-height: 172px;
  line-height: var(--line-height-relaxed);
}

.announcement-editor__row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
}

.announcement-editor__meta {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: var(--space-3);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.announcement-editor__error {
  color: var(--accent-red);
  font-weight: var(--font-weight-medium);
}

.announcement-editor__pin {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3) var(--space-4);
  border-radius: var(--radius-sm);
  border: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
  cursor: pointer;
}

.announcement-editor__pin input {
  position: absolute;
  opacity: 0;
  pointer-events: none;
}

.announcement-editor__pin-mark {
  width: 28px;
  height: 28px;
  flex: none;
  display: grid;
  place-items: center;
  border-radius: var(--radius-circle);
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-tertiary);
  transition:
    background-color var(--duration-fast) var(--ease-standard),
    color var(--duration-fast) var(--ease-standard),
    border-color var(--duration-fast) var(--ease-standard);
}

.announcement-editor__pin input:checked + .announcement-editor__pin-mark {
  background: color-mix(in srgb, var(--accent-blue) 18%, transparent);
  border-color: color-mix(in srgb, var(--accent-blue) 46%, transparent);
  color: var(--accent-blue-ink);
}

.announcement-editor__pin input:focus-visible + .announcement-editor__pin-mark {
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.announcement-editor__pin strong {
  display: block;
  font-size: var(--font-size-sm);
  color: var(--text-primary);
}

.announcement-editor__pin small {
  display: block;
  margin-top: 2px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

@media (max-width: 520px) {
  .announcement-editor__row {
    grid-template-columns: 1fr;
  }
}
</style>