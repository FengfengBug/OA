<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type { MeetingRoomView, SaveMeetingRoomPayload } from '@/api/meetings'
import {
  MEETING_LIMITS,
  ROOM_STATUS_OPTIONS,
  emptyRoomForm,
  roomFormFromView,
  validateRoomForm,
} from './meeting-presenter'
import type { RoomFormErrors, RoomFormField, RoomFormState } from './meeting-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    mode?: 'create' | 'edit'
    initial?: MeetingRoomView | null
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
  submit: [payload: SaveMeetingRoomPayload]
}>()

const form = reactive<RoomFormState>(emptyRoomForm())
const errors = ref<RoomFormErrors>({})

const modalTitle = computed(() => (props.mode === 'edit' ? '编辑会议室' : '新建会议室'))
const modalDescription = computed(() =>
  props.mode === 'edit'
    ? '修改会议室资料、排序值或启停状态；停用后不接受新预约，已有预约不受影响。'
    : '填写会议室名称、位置与容纳人数，创建后立即可用于预约。',
)

function resetForm() {
  Object.assign(form, props.mode === 'edit' ? roomFormFromView(props.initial) : emptyRoomForm())
  errors.value = {}
}

watch(
  () => [props.open, props.mode, props.initial] as const,
  ([open]) => {
    if (open) resetForm()
  },
  { immediate: true },
)

function clearError(field: RoomFormField) {
  if (errors.value[field]) {
    const next = { ...errors.value }
    delete next[field]
    errors.value = next
  }
}

function handleSubmit() {
  if (props.submitting) return
  const result = validateRoomForm(form)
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
    size="md"
    :close-on-overlay="!submitting"
    :close-on-esc="!submitting"
    @update:open="emit('update:open', $event)"
  >
    <form
      id="meeting-room-form"
      class="meeting-room-form"
      novalidate
      data-testid="meeting-room-modal"
      @submit.prevent="handleSubmit"
    >
      <div v-if="error" class="meeting-room-form__server-error" role="alert" data-testid="room-server-error">
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>

      <div class="meeting-room-form__field">
        <label for="meeting-room-name">
          会议室名称 <span class="meeting-room-form__required">*</span>
        </label>
        <input
          id="meeting-room-name"
          v-model="form.name"
          class="meeting-room-form__input"
          type="text"
          :maxlength="MEETING_LIMITS.roomName"
          placeholder="例如：云杉会议室"
          autocomplete="off"
          data-testid="room-name"
          :aria-invalid="Boolean(errors.name)"
          @input="clearError('name')"
        />
        <div class="meeting-room-form__meta">
          <span v-if="errors.name" class="meeting-room-form__error" role="alert" data-testid="room-error-name">
            {{ errors.name }}
          </span>
          <span v-else />
          <span>{{ form.name.trim().length }} / {{ MEETING_LIMITS.roomName }}</span>
        </div>
      </div>

      <div class="meeting-room-form__field">
        <label for="meeting-room-location">
          会议室位置 <span class="meeting-room-form__required">*</span>
        </label>
        <input
          id="meeting-room-location"
          v-model="form.location"
          class="meeting-room-form__input"
          type="text"
          :maxlength="MEETING_LIMITS.roomLocation"
          placeholder="例如：3F 东区 305"
          autocomplete="off"
          data-testid="room-location"
          :aria-invalid="Boolean(errors.location)"
          @input="clearError('location')"
        />
        <span v-if="errors.location" class="meeting-room-form__error" role="alert" data-testid="room-error-location">
          {{ errors.location }}
        </span>
      </div>

      <div class="meeting-room-form__row">
        <div class="meeting-room-form__field">
          <label for="meeting-room-capacity">
            容纳人数 <span class="meeting-room-form__required">*</span>
          </label>
          <input
            id="meeting-room-capacity"
            v-model="form.capacity"
            class="meeting-room-form__input"
            type="number"
            min="1"
            max="500"
            data-testid="room-capacity"
            :aria-invalid="Boolean(errors.capacity)"
            @input="clearError('capacity')"
          />
          <span v-if="errors.capacity" class="meeting-room-form__error" role="alert" data-testid="room-error-capacity">
            {{ errors.capacity }}
          </span>
        </div>

        <div class="meeting-room-form__field">
          <label for="meeting-room-sort">排序值</label>
          <input
            id="meeting-room-sort"
            v-model="form.sortOrder"
            class="meeting-room-form__input"
            type="number"
            min="-9999"
            max="9999"
            data-testid="room-sort"
            :aria-invalid="Boolean(errors.sortOrder)"
            @input="clearError('sortOrder')"
          />
          <span v-if="errors.sortOrder" class="meeting-room-form__error" role="alert" data-testid="room-error-sort">
            {{ errors.sortOrder }}
          </span>
        </div>
      </div>

      <div class="meeting-room-form__field">
        <label for="meeting-room-equipment">设备说明</label>
        <input
          id="meeting-room-equipment"
          v-model="form.equipment"
          class="meeting-room-form__input"
          type="text"
          :maxlength="MEETING_LIMITS.roomEquipment"
          placeholder="例如：4K 电视、白板、视频会议"
          autocomplete="off"
          data-testid="room-equipment"
          :aria-invalid="Boolean(errors.equipment)"
          @input="clearError('equipment')"
        />
        <span v-if="errors.equipment" class="meeting-room-form__error" role="alert">
          {{ errors.equipment }}
        </span>
      </div>

      <div class="meeting-room-form__field">
        <label for="meeting-room-status">会议室状态</label>
        <select
          id="meeting-room-status"
          v-model="form.status"
          class="meeting-room-form__input"
          data-testid="room-status"
          @change="clearError('status')"
        >
          <option v-for="item in ROOM_STATUS_OPTIONS" :key="item.value" :value="item.value">
            {{ item.label }}（{{ item.value }}）
          </option>
        </select>
        <span v-if="errors.status" class="meeting-room-form__error" role="alert">
          {{ errors.status }}
        </span>
      </div>

      <div class="meeting-room-form__field">
        <label for="meeting-room-description">补充说明</label>
        <textarea
          id="meeting-room-description"
          v-model="form.description"
          class="meeting-room-form__input meeting-room-form__textarea"
          rows="3"
          :maxlength="MEETING_LIMITS.roomDescription"
          placeholder="可选，填写使用须知或适用场景"
          data-testid="room-description"
          :aria-invalid="Boolean(errors.description)"
          @input="clearError('description')"
        />
        <div class="meeting-room-form__meta">
          <span v-if="errors.description" class="meeting-room-form__error" role="alert">
            {{ errors.description }}
          </span>
          <span v-else />
          <span>{{ form.description.trim().length }} / {{ MEETING_LIMITS.roomDescription }}</span>
        </div>
      </div>
    </form>

    <template #footer>
      <MagneticButton
        variant="ghost"
        :disabled="submitting"
        data-testid="room-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        type="submit"
        form="meeting-room-form"
        :loading="submitting"
        data-testid="room-submit"
      >
        {{ mode === 'edit' ? '保存修改' : '创建会议室' }}
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.meeting-room-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.meeting-room-form__server-error {
  display: flex;
  align-items: flex-start;
  gap: var(--space-2);
  margin: 0;
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  border: 1px solid color-mix(in srgb, var(--danger) 36%, transparent);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
}

.meeting-room-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
  flex: 1;
}

.meeting-room-form__field label {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.meeting-room-form__required {
  color: var(--danger);
}

.meeting-room-form__input {
  width: 100%;
  padding: var(--space-2) var(--space-3);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: var(--font-sans);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
  outline: none;
  transition: border-color 0.16s ease, box-shadow 0.16s ease;
}

.meeting-room-form__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.meeting-room-form__textarea {
  resize: vertical;
}

.meeting-room-form__row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
}

.meeting-room-form__meta {
  display: flex;
  justify-content: space-between;
  gap: var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.meeting-room-form__error {
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
}

@media (max-width: 520px) {
  .meeting-room-form__row {
    grid-template-columns: 1fr;
  }
}
</style>