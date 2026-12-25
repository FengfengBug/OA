<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle, FileText, UploadCloud, X } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type { FileCategory } from '@/api/files'
import {
  FILE_CATEGORY_OPTIONS,
  FILE_LIMITS,
  FILE_ALLOWED_EXTENSIONS,
  fileExtensionLabel,
  formatFileSize,
  validateUploadFile,
} from './file-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    submitting?: boolean
    error?: string
  }>(),
  {
    submitting: false,
    error: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: { file: File; category: FileCategory; remark: string }]
}>()

const inputRef = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const localError = ref('')
const dragActive = ref(false)
const form = reactive<{ category: FileCategory; remark: string }>({
  category: 'GENERAL',
  remark: '',
})

const modalDescription = computed(
  () => `支持 pdf、doc、docx、xls、xlsx、ppt、pptx、txt、md、csv、png、jpg、webp、gif、zip，单个文件不超过 ${FILE_LIMITS.maxSizeMb} MB。`,
)

function resetForm() {
  selectedFile.value = null
  localError.value = ''
  dragActive.value = false
  form.category = 'GENERAL'
  form.remark = ''
  if (inputRef.value) inputRef.value.value = ''
}

watch(
  () => props.open,
  (open) => {
    if (open) resetForm()
  },
)

function clearLocalError() {
  if (localError.value) localError.value = ''
}

function chooseFile(file: File | null | undefined) {
  if (!file) return
  const issue = validateUploadFile(file)
  if (issue) {
    selectedFile.value = null
    localError.value = issue
    return
  }
  selectedFile.value = file
  localError.value = ''
}

function openPicker() {
  if (props.submitting) return
  inputRef.value?.click()
}

function handleInputChange(event: Event) {
  const input = event.target as HTMLInputElement
  chooseFile(input.files?.[0])
}

function handleDrop(event: DragEvent) {
  dragActive.value = false
  if (props.submitting) return
  const file = event.dataTransfer?.files?.[0]
  if (!file) {
    localError.value = '未检测到可上传的文件'
    return
  }
  chooseFile(file)
}

function clearSelection(event: MouseEvent) {
  event.stopPropagation()
  selectedFile.value = null
  localError.value = ''
  if (inputRef.value) inputRef.value.value = ''
}

function handleSubmit() {
  if (props.submitting) return
  const issue = validateUploadFile(selectedFile.value)
  if (issue) {
    localError.value = issue
    return
  }
  if (form.remark.trim().length > FILE_LIMITS.maxRemark) {
    localError.value = `备注不能超过 ${FILE_LIMITS.maxRemark} 个字符`
    return
  }
  emit('submit', {
    file: selectedFile.value as File,
    category: form.category,
    remark: form.remark.trim(),
  })
}
</script>

<template>
  <SpringModal
    :open="open"
    title="上传文件"
    :description="modalDescription"
    size="md"
    :close-on-overlay="!submitting"
    :close-on-esc="!submitting"
    @update:open="emit('update:open', $event)"
  >
    <form
      id="file-upload-form"
      class="file-upload-form"
      novalidate
      data-testid="file-upload-modal"
      @submit.prevent="handleSubmit"
    >
      <div
        v-if="error"
        class="file-upload-form__server-error"
        role="alert"
        data-testid="file-upload-error"
      >
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>

      <div class="file-upload-form__field">
        <span class="file-upload-form__label">
          上传文件 <span class="file-upload-form__required">*</span>
        </span>
        <div
          class="file-upload-dropzone"
          :class="{
            'is-dragging': dragActive,
            'has-file': Boolean(selectedFile),
            'is-disabled': submitting,
          }"
          role="button"
          tabindex="0"
          data-testid="file-upload-dropzone"
          @click="openPicker"
          @keydown.enter.prevent="openPicker"
          @keydown.space.prevent="openPicker"
          @dragenter.prevent="dragActive = true"
          @dragover.prevent="dragActive = true"
          @dragleave.prevent="dragActive = false"
          @drop.prevent="handleDrop"
        >
          <input
            ref="inputRef"
            class="file-upload-dropzone__input"
            type="file"
            :accept="FILE_ALLOWED_EXTENSIONS.map((ext) => `.${ext}`).join(',')"
            :disabled="submitting"
            data-testid="file-upload-input"
            @change="handleInputChange"
          />
          <template v-if="selectedFile">
            <span class="file-upload-dropzone__badge">{{ fileExtensionLabel({ extension: '', originalName: selectedFile.name }) }}</span>
            <div class="file-upload-dropzone__selected" data-testid="file-upload-selected">
              <FileText :size="18" :stroke-width="1.8" aria-hidden="true" />
              <span class="file-upload-dropzone__name">{{ selectedFile.name }}</span>
              <span class="file-upload-dropzone__size">{{ formatFileSize(selectedFile.size) }}</span>
              <button
                type="button"
                class="file-upload-dropzone__clear"
                aria-label="移除已选文件"
                :disabled="submitting"
                @click="clearSelection"
              >
                <X :size="15" :stroke-width="2" aria-hidden="true" />
              </button>
            </div>
            <span class="file-upload-dropzone__hint">点击或拖拽其他文件可替换当前选择</span>
          </template>
          <template v-else>
            <UploadCloud :size="26" :stroke-width="1.6" aria-hidden="true" />
            <span class="file-upload-dropzone__title">点击选择文件，或将文件拖拽到此处</span>
            <span class="file-upload-dropzone__hint">单个文件不超过 {{ FILE_LIMITS.maxSizeMb }} MB · 仅支持白名单扩展名</span>
          </template>
        </div>
        <span
          v-if="localError"
          class="file-upload-form__error"
          role="alert"
          data-testid="file-upload-local-error"
        >
          {{ localError }}
        </span>
      </div>

      <div class="file-upload-form__row">
        <div class="file-upload-form__field">
          <label for="file-upload-category">文件分类</label>
          <select
            id="file-upload-category"
            v-model="form.category"
            class="file-upload-form__input"
            :disabled="submitting"
            data-testid="file-upload-category"
          >
            <option v-for="item in FILE_CATEGORY_OPTIONS" :key="item.value" :value="item.value">
              {{ item.label }}（{{ item.value }}）
            </option>
          </select>
        </div>
        <div class="file-upload-form__field">
          <label for="file-upload-remark">备注（可选）</label>
          <input
            id="file-upload-remark"
            v-model="form.remark"
            class="file-upload-form__input"
            type="text"
            :maxlength="FILE_LIMITS.maxRemark"
            placeholder="例如：2026 年度合同扫描件"
            :disabled="submitting"
            data-testid="file-upload-remark"
            @input="clearLocalError"
          />
          <span class="file-upload-form__counter">{{ form.remark.length }} / {{ FILE_LIMITS.maxRemark }}</span>
        </div>
      </div>
    </form>

    <template #footer>
      <MagneticButton
        variant="ghost"
        :disabled="submitting"
        data-testid="file-upload-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        type="submit"
        form="file-upload-form"
        :loading="submitting"
        data-testid="file-upload-submit"
      >
        上传文件
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.file-upload-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.file-upload-form__server-error {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-3);
  border-radius: var(--radius-md);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: 1.5;
}

.file-upload-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
  flex: 1;
  min-width: 0;
}

.file-upload-form__row {
  display: flex;
  gap: var(--space-4);
}

.file-upload-form__label,
.file-upload-form__field label {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  color: var(--text-secondary);
}

.file-upload-form__required {
  color: var(--danger-ink);
}

.file-upload-form__input {
  width: 100%;
  padding: 0.55rem 0.75rem;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  outline: none;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.file-upload-form__input:focus {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--accent-blue-soft);
}

.file-upload-form__counter {
  align-self: flex-end;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
}

.file-upload-form__error {
  font-size: var(--font-size-sm);
  color: var(--danger-ink);
}

.file-upload-dropzone {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--space-2);
  min-height: 148px;
  padding: var(--space-4);
  border: 1.5px dashed var(--border-strong);
  border-radius: var(--radius-lg);
  background: var(--surface-control);
  color: var(--text-secondary);
  text-align: center;
  cursor: pointer;
  transition: border-color 0.18s ease, background 0.18s ease, transform 0.18s ease;
}

.file-upload-dropzone:hover,
.file-upload-dropzone:focus-visible,
.file-upload-dropzone.is-dragging {
  border-color: var(--accent-blue);
  background: var(--accent-blue-soft);
  outline: none;
}

.file-upload-dropzone.is-dragging {
  transform: scale(1.01);
}

.file-upload-dropzone.has-file {
  border-style: solid;
  border-color: var(--accent-blue);
  background: var(--accent-blue-soft);
}

.file-upload-dropzone.is-disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.file-upload-dropzone__input {
  position: absolute;
  width: 1px;
  height: 1px;
  overflow: hidden;
  opacity: 0;
  pointer-events: none;
}

.file-upload-dropzone__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 42px;
  height: 24px;
  padding: 0 var(--space-2);
  border-radius: var(--radius-pill);
  background: var(--accent-blue);
  color: var(--text-on-accent);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
}

.file-upload-dropzone__selected {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  max-width: 100%;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
}

.file-upload-dropzone__name {
  font-weight: var(--font-weight-semibold);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 240px;
}

.file-upload-dropzone__size {
  color: var(--text-tertiary);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.file-upload-dropzone__clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 50%;
  background: var(--surface-control);
  color: var(--text-secondary);
  cursor: pointer;
}

.file-upload-dropzone__title {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  color: var(--text-primary);
}

.file-upload-dropzone__hint {
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  line-height: 1.5;
}

@media (max-width: 520px) {
  .file-upload-form__row {
    flex-direction: column;
  }

  .file-upload-dropzone__name {
    max-width: 160px;
  }
}
</style>