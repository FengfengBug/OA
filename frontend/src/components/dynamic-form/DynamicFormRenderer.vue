<script setup lang="ts">
import { computed, nextTick, reactive, ref, useId, watch } from 'vue'
import { isGroupControlType } from './types'
import type {
  FormFieldErrors,
  FormFieldSchema,
  FormFieldValue,
  FormOptionValue,
  FormSchema,
  FormValues,
} from './types'
import { collectVisiblePayload, createInitialValues, mergeExternalValues } from './values'
import { getVisibleFields } from './visibility'
import { validateFieldValue } from './validation'

const props = withDefaults(
  defineProps<{
    schema: FormSchema
    disabled?: boolean
    hideSubmit?: boolean
    submitText?: string
    showReset?: boolean
    /**
     * 渐进式步骤表单：仅渲染、校验指定 key 的当前可见字段；
     * 内部仍保留完整 schema 值，条件联动可跨步骤生效，getValues/change 返回完整可见 payload。
     */
    fieldKeys?: string[]
    hideHeader?: boolean
  }>(),
  {
    disabled: false,
    hideSubmit: false,
    showReset: false,
    hideHeader: false,
  },
)

const emit = defineEmits<{
  submit: [payload: FormValues]
  change: [payload: FormValues]
  invalid: [errors: FormFieldErrors]
  reset: []
}>()

const formRef = ref<HTMLFormElement | null>(null)
const idPrefix = useId()
const submitAttempted = ref(false)

const values = reactive<FormValues>(createInitialValues(props.schema))
const errors = reactive<FormFieldErrors>({})
const touched = reactive<Record<string, boolean>>({})

const allVisibleFields = computed(() => getVisibleFields(props.schema.fields, values))
const visibleFields = computed(() => {
  if (!props.fieldKeys) return allVisibleFields.value
  const allowed = new Set(props.fieldKeys)
  return allVisibleFields.value.filter((field) => allowed.has(field.key))
})
const hasHeader = computed(
  () => !props.hideHeader && Boolean(props.schema.title || props.schema.description),
)
const submitLabel = computed(() => props.submitText ?? props.schema.submitLabel)

watch(
  () => props.schema,
  () => {
    resetInternal()
  },
)

function clearRecord(record: Record<string, unknown>) {
  for (const key of Object.keys(record)) {
    delete record[key]
  }
}

function replaceValues(next: FormValues) {
  clearRecord(values)
  Object.assign(values, next)
}

function resetInternal() {
  replaceValues(createInitialValues(props.schema))
  clearRecord(errors)
  clearRecord(touched)
  submitAttempted.value = false
}

function fieldId(key: string): string {
  return `${idPrefix}-${key}`
}

function labelId(key: string): string {
  return `${idPrefix}-${key}-label`
}

function helpId(key: string): string {
  return `${idPrefix}-${key}-help`
}

function errorId(key: string): string {
  return `${idPrefix}-${key}-error`
}

function describedBy(field: FormFieldSchema): string | undefined {
  const ids: string[] = []
  if (field.helpText) ids.push(helpId(field.key))
  if (errors[field.key]) ids.push(errorId(field.key))
  return ids.length > 0 ? ids.join(' ') : undefined
}

function scalarEquals(left: unknown, right: unknown): boolean {
  if (typeof left === 'number' && typeof right === 'number') return left === right
  if (typeof left === 'string' && typeof right === 'string') return left === right
  return false
}

function updateFieldError(field: FormFieldSchema) {
  const message = validateFieldValue(field, values[field.key])
  if (message) {
    errors[field.key] = message
  } else {
    delete errors[field.key]
  }
}

function refreshErrorIfNeeded(field: FormFieldSchema) {
  if (submitAttempted.value || touched[field.key]) {
    updateFieldError(field)
  }
}

function emitChange() {
  emit('change', collectVisiblePayload(props.schema, values))
}

function setFieldValue(field: FormFieldSchema, value: FormFieldValue) {
  values[field.key] = value
  refreshErrorIfNeeded(field)
  emitChange()
}

function handleBlur(field: FormFieldSchema) {
  touched[field.key] = true
  updateFieldError(field)
}

function displayValue(field: FormFieldSchema): string {
  const raw = values[field.key]
  if (typeof raw === 'string' || typeof raw === 'number') return String(raw)
  return ''
}

function inputType(field: FormFieldSchema): string {
  switch (field.type) {
    case 'number':
      return 'number'
    case 'date':
      return 'date'
    case 'datetime':
      return 'datetime-local'
    default:
      return 'text'
  }
}

function placeholderFor(field: FormFieldSchema): string {
  if (field.placeholder) return field.placeholder
  if (field.type === 'select') return '请选择'
  return ''
}

function onTextInput(field: FormFieldSchema, event: Event) {
  const target = event.target as HTMLInputElement | HTMLTextAreaElement
  setFieldValue(field, target.value)
}

function selectIndex(field: FormFieldSchema): string {
  const current = values[field.key]
  const index = (field.options ?? []).findIndex((option) => scalarEquals(option.value, current))
  return index >= 0 ? String(index) : ''
}

function onSelectChange(field: FormFieldSchema, event: Event) {
  const target = event.target as HTMLSelectElement
  if (target.value === '') {
    setFieldValue(field, '')
    return
  }
  const option = (field.options ?? [])[Number(target.value)]
  if (option) setFieldValue(field, option.value)
}

function isSelected(field: FormFieldSchema, optionValue: FormOptionValue): boolean {
  return scalarEquals(values[field.key], optionValue)
}

function onChoiceChange(field: FormFieldSchema, optionValue: FormOptionValue) {
  setFieldValue(field, optionValue)
}

function isChecked(field: FormFieldSchema, optionValue: FormOptionValue): boolean {
  const current = values[field.key]
  return Array.isArray(current) && current.some((item) => scalarEquals(item, optionValue))
}

function onCheckboxToggle(field: FormFieldSchema, optionValue: FormOptionValue, checked: boolean) {
  const current = values[field.key]
  const list: FormOptionValue[] = Array.isArray(current) ? [...current] : []
  const existsIndex = list.findIndex((item) => scalarEquals(item, optionValue))
  if (checked && existsIndex < 0) {
    list.push(optionValue)
  } else if (!checked && existsIndex >= 0) {
    list.splice(existsIndex, 1)
  }
  setFieldValue(field, list)
}

function onCheckboxChange(field: FormFieldSchema, optionValue: FormOptionValue, event: Event) {
  const target = event.target as HTMLInputElement
  onCheckboxToggle(field, optionValue, target.checked)
}

function isSwitchOn(field: FormFieldSchema): boolean {
  return values[field.key] === true
}

function onSwitchChange(field: FormFieldSchema, event: Event) {
  const target = event.target as HTMLInputElement
  setFieldValue(field, target.checked)
}

function validateAll(showErrors: boolean): boolean {
  clearRecord(errors)
  if (showErrors) {
    for (const field of visibleFields.value) {
      touched[field.key] = true
    }
  }
  for (const field of visibleFields.value) {
    const message = validateFieldValue(field, values[field.key])
    if (message) errors[field.key] = message
  }
  if (showErrors) {
    const firstInvalid = visibleFields.value.find((field) => errors[field.key])
    if (firstInvalid) {
      void nextTick(() => {
        const container = formRef.value?.querySelector<HTMLElement>(`[data-field="${firstInvalid.key}"]`)
        const focusable = container?.querySelector<HTMLElement>(
          'input:not([type="hidden"]), select, textarea, button',
        )
        focusable?.focus()
      })
    }
  }
  return Object.keys(errors).length === 0
}

function handleSubmit() {
  submitAttempted.value = true
  const valid = validateAll(true)
  if (!valid) {
    emit('invalid', { ...errors })
    return
  }
  emit('submit', collectVisiblePayload(props.schema, values))
}

function reset() {
  resetInternal()
}

function handleResetClick() {
  reset()
  emit('reset')
  emitChange()
}

function validate(): boolean {
  submitAttempted.value = true
  return validateAll(true)
}

function getValues(): FormValues {
  return collectVisiblePayload(props.schema, values)
}

function setValues(input: Record<string, unknown>) {
  replaceValues(mergeExternalValues(props.schema, input))
  clearRecord(errors)
  clearRecord(touched)
  submitAttempted.value = false
  emitChange()
}

defineExpose({ validate, reset, getValues, setValues })
</script>

<template>
  <form
    ref="formRef"
    class="df"
    novalidate
    autocomplete="off"
    :aria-label="schema.title || '动态表单'"
    @submit.prevent="handleSubmit"
  >
    <header v-if="hasHeader" class="df__header">
      <h3 v-if="schema.title">{{ schema.title }}</h3>
      <p v-if="schema.description">{{ schema.description }}</p>
    </header>

    <div class="df__grid" :class="{ 'is-two-column': schema.columns === 2 }">
      <div
        v-for="field in visibleFields"
        :key="field.key"
        class="df-field"
        :class="{ 'has-error': Boolean(errors[field.key]) }"
        :data-field="field.key"
        :style="schema.columns === 2 ? { gridColumn: `span ${field.span}` } : undefined"
      >
        <label
          v-if="!isGroupControlType(field.type)"
          class="df-field__label"
          :for="fieldId(field.key)"
        >
          {{ field.label }}
          <span v-if="field.required" class="df-required" aria-hidden="true">*</span>
        </label>
        <span v-else class="df-field__label" :id="labelId(field.key)">
          {{ field.label }}
          <span v-if="field.required" class="df-required" aria-hidden="true">*</span>
        </span>

        <p v-if="field.helpText" :id="helpId(field.key)" class="df-field__help">
          {{ field.helpText }}
        </p>

        <!-- 单行输入 / 数字 / 日期 / 日期时间 -->
        <input
          v-if="field.type === 'text' || field.type === 'number' || field.type === 'date' || field.type === 'datetime'"
          :id="fieldId(field.key)"
          class="df-control"
          :type="inputType(field)"
          :value="displayValue(field)"
          :placeholder="placeholderFor(field)"
          :disabled="disabled"
          :inputmode="field.type === 'number' ? 'decimal' : undefined"
          :aria-invalid="Boolean(errors[field.key])"
          :aria-required="field.required"
          :aria-describedby="describedBy(field)"
          @input="onTextInput(field, $event)"
          @blur="handleBlur(field)"
        />

        <!-- 多行文本 -->
        <textarea
          v-else-if="field.type === 'textarea'"
          :id="fieldId(field.key)"
          class="df-control df-textarea"
          rows="4"
          :value="displayValue(field)"
          :placeholder="placeholderFor(field)"
          :disabled="disabled"
          :aria-invalid="Boolean(errors[field.key])"
          :aria-required="field.required"
          :aria-describedby="describedBy(field)"
          @input="onTextInput(field, $event)"
          @blur="handleBlur(field)"
        ></textarea>

        <!-- 下拉选择 -->
        <select
          v-else-if="field.type === 'select'"
          :id="fieldId(field.key)"
          class="df-control df-select"
          :value="selectIndex(field)"
          :disabled="disabled"
          :aria-invalid="Boolean(errors[field.key])"
          :aria-required="field.required"
          :aria-describedby="describedBy(field)"
          @change="onSelectChange(field, $event)"
          @blur="handleBlur(field)"
        >
          <option value="">{{ placeholderFor(field) }}</option>
          <option
            v-for="(option, index) in field.options ?? []"
            :key="index"
            :value="String(index)"
          >
            {{ option.label }}
          </option>
        </select>

        <!-- 单选组 -->
        <div
          v-else-if="field.type === 'radio'"
          class="df-choices"
          role="radiogroup"
          :aria-labelledby="labelId(field.key)"
          :aria-describedby="describedBy(field)"
        >
          <label v-for="(option, index) in field.options ?? []" :key="index" class="df-choice">
            <input
              :id="index === 0 ? fieldId(field.key) : undefined"
              type="radio"
              :name="fieldId(field.key)"
              :checked="isSelected(field, option.value)"
              :disabled="disabled"
              :aria-invalid="Boolean(errors[field.key])"
              @change="onChoiceChange(field, option.value)"
              @blur="handleBlur(field)"
            />
            <span>{{ option.label }}</span>
          </label>
        </div>

        <!-- 多选组 -->
        <div
          v-else-if="field.type === 'checkbox'"
          class="df-choices"
          role="group"
          :aria-labelledby="labelId(field.key)"
          :aria-describedby="describedBy(field)"
        >
          <label v-for="(option, index) in field.options ?? []" :key="index" class="df-choice">
            <input
              :id="index === 0 ? fieldId(field.key) : undefined"
              type="checkbox"
              :checked="isChecked(field, option.value)"
              :disabled="disabled"
              :aria-invalid="Boolean(errors[field.key])"
              @change="onCheckboxChange(field, option.value, $event)"
              @blur="handleBlur(field)"
            />
            <span>{{ option.label }}</span>
          </label>
        </div>

        <!-- 开关 -->
        <label v-else-if="field.type === 'switch'" class="df-switch">
          <input
            :id="fieldId(field.key)"
            class="df-switch__input"
            type="checkbox"
            role="switch"
            :checked="isSwitchOn(field)"
            :disabled="disabled"
            :aria-invalid="Boolean(errors[field.key])"
            :aria-describedby="describedBy(field)"
            @change="onSwitchChange(field, $event)"
            @blur="handleBlur(field)"
          />
          <span class="df-switch__track" aria-hidden="true">
            <span class="df-switch__thumb"></span>
          </span>
          <span class="df-switch__state">{{ isSwitchOn(field) ? '已开启' : '未开启' }}</span>
        </label>

        <p v-if="errors[field.key]" :id="errorId(field.key)" class="df-field__error" role="alert">
          {{ errors[field.key] }}
        </p>
      </div>
    </div>

    <footer v-if="!hideSubmit || showReset" class="df__footer">
      <button
        v-if="!hideSubmit"
        type="submit"
        class="df-submit"
        :disabled="disabled"
      >
        {{ submitLabel }}
      </button>
      <button
        v-if="showReset"
        type="button"
        class="df-reset"
        :disabled="disabled"
        @click="handleResetClick"
      >
        重置表单
      </button>
    </footer>
  </form>
</template>

<style scoped>
.df {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  color: var(--text-primary);
}

.df__header h3 {
  margin: 0 0 6px;
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.df__header p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.df__grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: var(--space-4) var(--space-5);
}

.df__grid.is-two-column {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}

.df-field {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.df-field__label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.df-required {
  color: var(--danger-ink);
  font-weight: var(--font-weight-bold);
}

.df-field__help {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.df-control {
  width: 100%;
  box-sizing: border-box;
  padding: 10px 12px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: inherit;
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  transition: var(--transition-colors);
}

.df-control::placeholder {
  color: var(--text-quaternary);
}

.df-control:hover:not(:disabled) {
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.df-control:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
  border-color: var(--border-accent);
}

.df-control[aria-invalid='true'] {
  border-color: var(--danger);
}

.df-control:disabled {
  opacity: 0.56;
  cursor: not-allowed;
}

.df-textarea {
  min-height: 96px;
  resize: vertical;
  line-height: var(--line-height-relaxed);
}

.df-select {
  appearance: auto;
  cursor: pointer;
}

.df-choices {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 16px;
  padding: 4px 0;
}

.df-choice {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  cursor: pointer;
}

.df-choice:has(input:checked) {
  color: var(--text-primary);
  font-weight: var(--font-weight-medium);
}

.df-choice input {
  width: 16px;
  height: 16px;
  margin: 0;
  accent-color: var(--accent-blue);
  cursor: pointer;
}

.df-choice input:disabled {
  cursor: not-allowed;
}

.df-switch {
  display: inline-flex;
  align-items: center;
  gap: 10px;
  width: fit-content;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  cursor: pointer;
  user-select: none;
}

.df-switch__input {
  position: absolute;
  width: 1px;
  height: 1px;
  margin: -1px;
  padding: 0;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
  opacity: 0;
}

.df-switch__track {
  display: inline-flex;
  align-items: center;
  width: 42px;
  height: 24px;
  padding: 2px;
  box-sizing: border-box;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  transition: var(--transition-colors);
}

.df-switch__thumb {
  width: 18px;
  height: 18px;
  border-radius: var(--radius-circle);
  background: var(--text-tertiary);
  box-shadow: var(--shadow-xs);
  transition:
    transform var(--duration-fast) var(--ease-spring),
    background-color var(--duration-fast) var(--ease-standard);
}

.df-switch__input:checked + .df-switch__track {
  background: var(--accent-blue);
  border-color: var(--accent-blue);
}

.df-switch__input:checked + .df-switch__track .df-switch__thumb {
  transform: translateX(18px);
  background: var(--text-on-accent);
}

.df-switch__input:focus-visible + .df-switch__track {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.df-switch__input:disabled + .df-switch__track {
  opacity: 0.56;
  cursor: not-allowed;
}

.df-field__error {
  margin: 0;
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.df__footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-3);
  padding-top: var(--space-4);
  border-top: 1px solid var(--border-subtle);
}

.df-submit,
.df-reset {
  appearance: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 10px 22px;
  border-radius: var(--radius-pill);
  font-family: inherit;
  font-size: var(--font-size-base);
  font-weight: var(--font-weight-semibold);
  cursor: pointer;
  transition: var(--transition-colors), var(--transition-transform);
}

.df-submit {
  border: 1px solid transparent;
  background: var(--accent-blue);
  color: var(--text-on-accent);
  box-shadow: var(--shadow-accent);
}

.df-submit:hover:not(:disabled) {
  background: var(--accent-blue-deep);
  transform: translateY(var(--hover-lift));
}

.df-submit:active:not(:disabled) {
  transform: scale(var(--press-scale));
}

.df-reset {
  border: 1px solid var(--border-default);
  background: var(--surface-control);
  color: var(--text-secondary);
}

.df-reset:hover:not(:disabled) {
  background: var(--surface-control-hover);
  color: var(--text-primary);
}

.df-submit:focus-visible,
.df-reset:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.df-submit:disabled,
.df-reset:disabled {
  opacity: 0.55;
  cursor: not-allowed;
  box-shadow: none;
  transform: none;
}

@media (max-width: 720px) {
  .df__grid.is-two-column {
    grid-template-columns: minmax(0, 1fr);
  }

  .df-field {
    grid-column: auto !important;
  }
}
</style>