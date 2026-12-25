<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle } from '@lucide/vue'
import { MagneticButton, SpringModal } from '@/design-system'
import type {
  AttendanceEmployee,
  AttendanceRecord,
  SaveAttendanceRecordPayload,
} from '@/api/attendance'
import {
  ATTENDANCE_LIMITS,
  ATTENDANCE_STATUS_OPTIONS,
  displayEmployeeName,
  emptyRecordForm,
  recordFormFromRecord,
  validateRecordForm,
} from './attendance-presenter'
import type {
  AttendanceRecordFormErrors,
  AttendanceRecordFormField,
  AttendanceRecordFormState,
} from './attendance-presenter'

const props = withDefaults(
  defineProps<{
    open: boolean
    mode?: 'create' | 'edit'
    employees?: AttendanceEmployee[]
    initial?: AttendanceRecord | null
    submitting?: boolean
    error?: string
  }>(),
  {
    mode: 'create',
    employees: () => [],
    initial: null,
    submitting: false,
    error: '',
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  submit: [payload: SaveAttendanceRecordPayload]
}>()

const form = reactive<AttendanceRecordFormState>(emptyRecordForm())
const errors = ref<AttendanceRecordFormErrors>({})

const modalTitle = computed(() => (props.mode === 'edit' ? '修正考勤记录' : '补录考勤记录'))
const modalDescription = computed(() =>
  props.mode === 'edit'
    ? '按员工与考勤日期覆盖原记录（来源记为补录）；正常 / 迟到 / 早退必须填写上班时间。'
    : '为员工某个自然日补录考勤；同一员工同一天再次提交会覆盖原记录。',
)

function resetForm() {
  if (props.mode === 'edit' && props.initial) {
    Object.assign(form, recordFormFromRecord(props.initial))
  } else {
    const defaultUser =
      props.employees.length === 1 ? String(props.employees[0]!.userId) : ''
    Object.assign(form, emptyRecordForm(defaultUser))
  }
  errors.value = {}
}

watch(
  () => [props.open, props.mode, props.initial] as const,
  ([open]) => {
    if (open) resetForm()
  },
  { immediate: true },
)

function clearError(field: AttendanceRecordFormField) {
  if (errors.value[field]) {
    const next = { ...errors.value }
    delete next[field]
    errors.value = next
  }
}

function handleSubmit() {
  if (props.submitting) return
  const result = validateRecordForm(form)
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
      id="attendance-record-form"
      class="attendance-record-form"
      novalidate
      data-testid="attendance-record-modal"
      @submit.prevent="handleSubmit"
    >
      <div
        v-if="error"
        class="attendance-record-form__server-error"
        role="alert"
        data-testid="record-server-error"
      >
        <AlertTriangle :size="16" :stroke-width="1.8" aria-hidden="true" />
        <span>{{ error }}</span>
      </div>

      <div class="attendance-record-form__row">
        <div class="attendance-record-form__field">
          <label for="attendance-record-employee">
            员工 <span class="attendance-record-form__required">*</span>
          </label>
          <select
            id="attendance-record-employee"
            v-model="form.userId"
            class="attendance-record-form__input"
            :disabled="mode === 'edit'"
            data-testid="record-employee"
            :aria-invalid="Boolean(errors.userId)"
            @change="clearError('userId')"
          >
            <option value="">请选择员工</option>
            <option
              v-if="mode === 'edit' && initial && !employees.some((employee) => employee.userId === initial!.userId)"
              :value="String(initial.userId)"
            >
              {{ initial.userName }}{{ initial.deptName ? ` · ${initial.deptName}` : '' }}
            </option>
            <option v-for="employee in employees" :key="employee.userId" :value="String(employee.userId)">
              {{ displayEmployeeName(employee) }}
            </option>
          </select>
          <span
            v-if="errors.userId"
            class="attendance-record-form__error"
            role="alert"
            data-testid="record-error-userId"
          >
            {{ errors.userId }}
          </span>
          <span v-else-if="employees.length === 0" class="attendance-record-form__hint">
            当前数据范围内暂无可选员工
          </span>
        </div>

        <div class="attendance-record-form__field">
          <label for="attendance-record-date">
            考勤日期 <span class="attendance-record-form__required">*</span>
          </label>
          <input
            id="attendance-record-date"
            v-model="form.attendanceDate"
            class="attendance-record-form__input"
            type="date"
            :disabled="mode === 'edit'"
            data-testid="record-date"
            :aria-invalid="Boolean(errors.attendanceDate)"
            @input="clearError('attendanceDate')"
          />
          <span
            v-if="errors.attendanceDate"
            class="attendance-record-form__error"
            role="alert"
            data-testid="record-error-attendanceDate"
          >
            {{ errors.attendanceDate }}
          </span>
        </div>
      </div>

      <div class="attendance-record-form__field">
        <label for="attendance-record-status">
          考勤状态 <span class="attendance-record-form__required">*</span>
        </label>
        <select
          id="attendance-record-status"
          v-model="form.status"
          class="attendance-record-form__input"
          data-testid="record-status"
          :aria-invalid="Boolean(errors.status)"
          @change="clearError('status')"
        >
          <option v-for="item in ATTENDANCE_STATUS_OPTIONS" :key="item.value" :value="item.value">
            {{ item.label }}（{{ item.value }}）
          </option>
        </select>
        <span v-if="errors.status" class="attendance-record-form__error" role="alert">
          {{ errors.status }}
        </span>
      </div>

      <div class="attendance-record-form__row">
        <div class="attendance-record-form__field">
          <label for="attendance-record-checkin">上班时间</label>
          <input
            id="attendance-record-checkin"
            v-model="form.checkInTime"
            class="attendance-record-form__input"
            type="time"
            data-testid="record-check-in"
            :aria-invalid="Boolean(errors.checkInTime)"
            @input="clearError('checkInTime')"
          />
          <span
            v-if="errors.checkInTime"
            class="attendance-record-form__error"
            role="alert"
            data-testid="record-error-checkInTime"
          >
            {{ errors.checkInTime }}
          </span>
        </div>

        <div class="attendance-record-form__field">
          <label for="attendance-record-checkout">下班时间</label>
          <input
            id="attendance-record-checkout"
            v-model="form.checkOutTime"
            class="attendance-record-form__input"
            type="time"
            data-testid="record-check-out"
            :aria-invalid="Boolean(errors.checkOutTime)"
            @input="clearError('checkOutTime')"
          />
          <span
            v-if="errors.checkOutTime"
            class="attendance-record-form__error"
            role="alert"
            data-testid="record-error-checkOutTime"
          >
            {{ errors.checkOutTime }}
          </span>
        </div>
      </div>

      <div class="attendance-record-form__field">
        <label for="attendance-record-remark">备注</label>
        <textarea
          id="attendance-record-remark"
          v-model="form.remark"
          class="attendance-record-form__input attendance-record-form__textarea"
          rows="3"
          :maxlength="ATTENDANCE_LIMITS.remark"
          placeholder="可选，如交通拥堵、外出拜访等"
          data-testid="record-remark"
          :aria-invalid="Boolean(errors.remark)"
          @input="clearError('remark')"
        />
        <div class="attendance-record-form__meta">
          <span v-if="errors.remark" class="attendance-record-form__error" role="alert">
            {{ errors.remark }}
          </span>
          <span v-else />
          <span>{{ form.remark.trim().length }} / {{ ATTENDANCE_LIMITS.remark }}</span>
        </div>
      </div>
    </form>

    <template #footer>
      <MagneticButton
        variant="ghost"
        :disabled="submitting"
        data-testid="record-cancel"
        @click="emit('update:open', false)"
      >
        取消
      </MagneticButton>
      <MagneticButton
        type="submit"
        form="attendance-record-form"
        :loading="submitting"
        data-testid="record-submit"
      >
        {{ mode === 'edit' ? '保存修正' : '保存记录' }}
      </MagneticButton>
    </template>
  </SpringModal>
</template>

<style scoped>
.attendance-record-form {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.attendance-record-form__server-error {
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

.attendance-record-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--space-1);
  min-width: 0;
  flex: 1;
}

.attendance-record-form__field label {
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
}

.attendance-record-form__required {
  color: var(--danger);
}

.attendance-record-form__input {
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

.attendance-record-form__input:focus-visible {
  border-color: var(--accent-blue);
  box-shadow: 0 0 0 3px var(--focus-ring);
}

.attendance-record-form__input:disabled {
  opacity: 0.7;
  cursor: not-allowed;
}

.attendance-record-form__textarea {
  resize: vertical;
}

.attendance-record-form__row {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
}

.attendance-record-form__meta {
  display: flex;
  justify-content: space-between;
  gap: var(--space-2);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.attendance-record-form__error {
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
}

.attendance-record-form__hint {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

@media (max-width: 520px) {
  .attendance-record-form__row {
    grid-template-columns: 1fr;
  }
}
</style>