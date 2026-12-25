<script setup lang="ts">
import { AlertTriangle, FileText, Trash2 } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type { FileItem } from '@/api/files'
import { fileExtensionLabel, formatFileSize } from './file-presenter'

withDefaults(
  defineProps<{
    open: boolean
    file: FileItem | null
    deleting?: boolean
    error?: string
  }>(),
  {
    deleting: false,
    error: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  confirm: []
}>()
</script>

<template>
  <SpringModal
    :open="open"
    title="删除文件"
    description="删除后文件将从列表与对象存储中移除，且无法恢复。"
    size="sm"
    :close-on-overlay="!deleting"
    :close-on-esc="!deleting"
    @update:open="emit('update:open', $event)"
  >
    <div class="file-delete-modal" data-testid="file-delete-modal">
      <div
        v-if="error"
        class="file-delete-modal__error"
        role="alert"
        data-testid="file-delete-error"
      >
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>
      <div v-if="file" class="file-delete-modal__target">
        <span class="file-delete-modal__badge">{{ fileExtensionLabel(file) }}</span>
        <div class="file-delete-modal__meta">
          <strong class="file-delete-modal__name">{{ file.originalName }}</strong>
          <span>{{ formatFileSize(file.sizeBytes) }} · 上传人 {{ file.uploaderName }}</span>
        </div>
        <FileText :size="18" :stroke-width="1.8" aria-hidden="true" />
      </div>
      <p class="file-delete-modal__note">
        仅上传人本人或拥有文件中心管理权限（<code>collaboration:file:manage</code>）的用户可执行删除。
      </p>
    </div>

    <template #footer>
      <MagneticButton
        variant="ghost"
        :disabled="deleting"
        data-testid="file-delete-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        variant="danger"
        :loading="deleting"
        data-testid="file-delete-confirm"
        @click="emit('confirm')"
      >
        <Trash2 :size="15" :stroke-width="1.9" aria-hidden="true" />
        确认删除
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.file-delete-modal {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
}

.file-delete-modal__error {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  padding: var(--space-3);
  border: 1px solid color-mix(in srgb, var(--danger) 36%, transparent);
  border-radius: var(--radius-md);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: 1.5;
}

.file-delete-modal__target {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
  color: var(--text-tertiary);
}

.file-delete-modal__badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 42px;
  height: 24px;
  padding: 0 var(--space-2);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
}

.file-delete-modal__meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.file-delete-modal__name {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-delete-modal__note {
  margin: 0;
  font-size: var(--font-size-xs);
  line-height: 1.6;
  color: var(--text-tertiary);
}

.file-delete-modal__note code {
  font-family: var(--font-mono);
  font-size: 0.92em;
  color: var(--text-secondary);
}
</style>