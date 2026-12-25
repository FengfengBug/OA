<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle, CalendarDays, Clock3, MapPin, Users } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type {
  CreateMeetingBookingPayload,
  MeetingBookingSlot,
  MeetingRoomView,
} from '@/api/meetings'
import {
  MEETING_LIMITS,
  bookingFormFromRoom,
  formatClock,
  formatDateLabel,
  validateBookingForm,
} from './meeting-presenter'
import type { BookingFormErrors, BookingFormField, BookingFormState } from './meeting-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    room: MeetingRoomView | null
    initialDate?: string
    slots?: MeetingBookingSlot[]
    slotsLoading?: boolean
    submitting?: boolean
    error?: string
  }>(),
  {
    initialDate: '',
    slots: () => [],
    slotsLoading: false,
    submitting: false,
    error: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  'date-change': [date: string]
  submit: [payload: CreateMeetingBookingPayload]
}>()

const form = reactive<BookingFormState>(bookingFormFromRoom(0, ''))
const errors = ref<BookingFormErrors>({})

const modalDescription = computed(() =>
  props.room
    ? `${props.room.name} · ${props.room.location} · 可容纳 ${props.room.capacity} 人`
    : '选择会议室与时间段后提交预约，系统将校验时间冲突。',
)

function resetForm() {
  if (!props.room) {
    Object.assign(form, bookingFormFromRoom(0, props.initialDate))
  } else {
    Object.assign(form, bookingFormFromRoom(props.room.id, props.initialDate))
  }
  errors.value = {}
}

watch(
  () => [props.open, props.room?.id, props.initialDate] as const,
  ([open]) => {
    if (open) resetForm()
  },
  { immediate: true },
)

function clearError(field: BookingFormField) {
  if (errors.value[field]) {
    const next = { ...errors.value }
    delete next[field]
    errors.value = next
  }
}

function handleDateChange() {
  clearError('date')
  emit('date-change', form.date)
}

function handleSubmit() {
  if (props.submitting) return
  const result = validateBookingForm(form, props.room?.capacity ?? null)
  errors.value = result.errors
  if (!result.valid || !result.payload) return
  emit('submit', result.payload)
}
</script>

<template>
  <SpringModal
    :open="open"
    title="预约会议室"
    :description="modalDescription"
    size="md"
    :close-on-overlay="!submitting"
    :close-on-esc="!submitting"
    @update:open="emit('update:open', $event)"
  >
    <form
      id="meeting-booking-form"
      class="meeting-booking-form"
      novalidate
      data-testid="meeting-booking-modal"
      @submit.prevent="handleSubmit"
    >
      <div v-if="error" class="meeting-form__server-error" role="alert" data-testid="booking-server-error">
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>

      <div v-if="room" class="meeting-room-brief" data-testid="booking-room-brief">
        <div class="meeting-room-brief__title">{{ room.name }}</div>
        <div class="meeting-room-brief__meta">
          <span><MapPin :size="14" aria-hidden="true" />{{ room.location }}</span>
          <span><Users :size="14" aria-hidden="true" />{{ room.capacity }} 人</span>
          <span v-if="room.equipment"><Clock3 :size="14" aria-hidden="true" />{{ room.equipment }}</span>
        </div>
      </div>

      <div class="meeting-form__field">
        <label for="meeting-booking-date">
          预约日期 <span class="meeting-form__required">*</span>
        </label>
        <input
          id="meeting-booking-date"
          v-model="form.date"
          class="meeting-form__input"
          type="date"
          data-testid="booking-date"
          :aria-invalid="Boolean(errors.date)"
          @change="handleDateChange"
        />
        <span v-if="errors.date" class="meeting-form__error" role="alert" data-testid="booking-error-date">
          {{ errors.date }}
        </span>
      </div>

      <section class="meeting-booking-slots" aria-live="polite" data-testid="booking-slots">
        <header class="meeting-booking-slots__header">
          <CalendarDays :size="15" :stroke-width="1.8" aria-hidden="true" />
          <span>{{ formatDateLabel(form.date) }} 已占用时段</span>
        </header>
        <p v-if="slotsLoading" class="meeting-booking-slots__hint">正在查询当日占用…</p>
        <p v-else-if="slots.length === 0" class="meeting-booking-slots__hint">
          当日暂无已占用时段，可放心预约。
        </p>
        <ul v-else class="meeting-booking-slots__list">
          <li v-for="slot in slots" :key="slot.id" data-testid="booking-slot-item">
            <span class="meeting-booking-slots__time">{{ formatClock(slot.startTime) }} – {{ formatClock(slot.endTime) }}</span>
            <span class="meeting-booking-slots__title">{{ slot.title }}</span>
            <span class="meeting-booking-slots__owner">{{ slot.organizerName }}</span>
          </li>
        </ul>
      </section>

      <div class="meeting-form__field">
        <label for="meeting-booking-title">
          会议主题 <span class="meeting-form__required">*</span>
        </label>
        <input
          id="meeting-booking-title"
          v-model="form.title"
          class="meeting-form__input"
          type="text"
          :maxlength="MEETING_LIMITS.bookingTitle"
          placeholder="例如：产品方案评审会"
          autocomplete="off"
          data-testid="booking-title"
          :aria-invalid="Boolean(errors.title)"
          @input="clearError('title')"
        />
        <div class="meeting-form__meta">
          <span v-if="errors.title" class="meeting-form__error" role="alert" data-testid="booking-error-title">
            {{ errors.title }}
          </span>
          <span v-else />
          <span>{{ form.title.trim().length }} / {{ MEETING_LIMITS.bookingTitle }}</span>
        </div>
      </div>

      <div class="meeting-form__row">
        <div class="meeting-form__field">
          <label for="meeting-booking-start">
            开始时间 <span class="meeting-form__required">*</span>
          </label>
          <input
            id="meeting-booking-start"
            v-model="form.startTime"
            class="meeting-form__input"
            type="time"
            data-testid="booking-start"
            :aria-invalid="Boolean(errors.startTime)"
            @input="clearError('startTime')"
          />
          <span v-if="errors.startTime" class="meeting-form__error" role="alert" data-testid="booking-error-start">
            {{ errors.startTime }}
          </span>
        </div>
        <div class="meeting-form__field">
          <label for="meeting-booking-end">
            结束时间 <span class="meeting-form__required">*</span>
          </label>
          <input
            id="meeting-booking-end"
            v-model="form.endTime"
            class="meeting-form__input"
            type="time"
            data-testid="booking-end"
            :aria-invalid="Boolean(errors.endTime)"
            @input="clearError('endTime')"
          />
          <span v-if="errors.endTime" class="meeting-form__error" role="alert" data-testid="booking-error-end">
            {{ errors.endTime }}
          </span>
        </div>
      </div>

      <div class="meeting-form__field">
        <label for="meeting-booking-attendees">参会人数</label>
        <input
          id="meeting-booking-attendees"
          v-model="form.attendeeCount"
          class="meeting-form__input"
          type="number"
          min="1"
          :max="room?.capacity ?? MEETING_LIMITS.attendeeMax"
          placeholder="可选，不得超过会议室容量"
          data-testid="booking-attendees"
          :aria-invalid="Boolean(errors.attendeeCount)"
          @input="clearError('attendeeCount')"
        />
        <span v-if="errors.attendeeCount" class="meeting-form__error" role="alert" data-testid="booking-error-attendees">
          {{ errors.attendeeCount }}
        </span>
      </div>

      <div class="meeting-form__field">
        <label for="meeting-booking-purpose">会议说明</label>
        <textarea
          id="meeting-booking-purpose"
          v-model="form.purpose"
          class="meeting-form__input meeting-form__textarea"
          rows="3"
          :maxlength="MEETING_LIMITS.bookingPurpose"
          placeholder="可选，填写议程或注意事项"
          data-testid="booking-purpose"
          :aria-invalid="Boolean(errors.purpose)"
          @input="clearError('purpose')"
        />
        <div class="meeting-form__meta">
          <span v-if="errors.purpose" class="meeting-form__error" role="alert">
            {{ errors.purpose }}
          </span>
          <span v-else />
          <span>{{ form.purpose.trim().length }} / {{ MEETING_LIMITS.bookingPurpose }}</span>
        </div>
      </div>
    </form>

    <template #footer>
      <MagneticButton
        variant="ghost"
        :disabled="submitting"
        data-testid="booking-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        type="submit"
        form="meeting-booking-form"
        :loading="submitting"
        data-testid="booking-submit"
      >
        提交预约
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.meeting-booking-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.meeting-form__server-error {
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

.meeting-room-brief {
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.meeting-room-brief__title {
  color: var(--text-primary);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
}

.meeting-room-brief__meta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2) var(--space-4);
  margin-top: var(--space-2);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.meeting-room-brief__meta span {
  display: inline-flex;
  align-items: center;
  gap: var(--space-1);
}

.meeting-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
  flex: 1;
}

.meeting-form__field label {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.meeting-form__required {
  color: var(--danger);
}

.meeting-form__input {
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

.meeting-form__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.meeting-form__textarea {
  resize: vertical;
}

.meeting-form__row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
}

.meeting-form__meta {
  display: flex;
  justify-content: space-between;
  gap: var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.meeting-form__error {
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
}

.meeting-booking-slots {
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.meeting-booking-slots__header {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.meeting-booking-slots__hint {
  margin: var(--space-2) 0 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
}

.meeting-booking-slots__list {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  margin: var(--space-2) 0 0;
  padding: 0;
  list-style: none;
}

.meeting-booking-slots__list li {
  display: flex;
  align-items: baseline;
  gap: var(--space-2);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
}

.meeting-booking-slots__time {
  color: var(--accent-blue-ink);
  font-family: var(--font-mono);
  font-weight: var(--font-weight-medium);
  white-space: nowrap;
}

.meeting-booking-slots__title {
  color: var(--text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meeting-booking-slots__owner {
  margin-left: auto;
  color: var(--text-tertiary);
  white-space: nowrap;
}

@media (max-width: 520px) {
  .meeting-form__row {
    grid-template-columns: 1fr;
  }

  .meeting-booking-slots__owner {
    display: none;
  }
}
</style>