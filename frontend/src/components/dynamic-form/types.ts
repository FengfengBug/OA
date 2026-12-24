/**
 * 动态表单定义（schemaVersion=1）与运行时值类型。
 * 与后端 FormSchemaValidator 的规范化结构一一对应。
 */

export const FORM_FIELD_TYPES = [
  'text',
  'textarea',
  'number',
  'select',
  'radio',
  'checkbox',
  'switch',
  'date',
  'datetime',
] as const

export type FormFieldType = (typeof FORM_FIELD_TYPES)[number]

export const FORM_OPTION_TYPES: readonly FormFieldType[] = ['select', 'radio', 'checkbox']

export type FormOptionValue = string | number
export type FormPrimitiveValue = string | number | boolean
export type FormFieldValue = FormPrimitiveValue | FormOptionValue[]
export type FormConditionValue = FormOptionValue | boolean

export type FormValues = Record<string, FormFieldValue>
export type FormFieldErrors = Record<string, string>

export interface FormOption {
  label: string
  value: FormOptionValue
}

export type FormComparisonOperator =
  | 'eq'
  | 'ne'
  | 'gt'
  | 'gte'
  | 'lt'
  | 'lte'
  | 'in'
  | 'notIn'
  | 'contains'
  | 'notEmpty'
  | 'empty'

export interface FormConditionRule {
  field: string
  operator: FormComparisonOperator
  value?: FormConditionValue | FormConditionValue[]
}

export interface FormConditionGroup {
  logic: 'all' | 'any'
  conditions: FormConditionRule[]
}

export type FormVisibleWhen = FormConditionRule | FormConditionGroup

export interface FormFieldValidation {
  minLength?: number
  maxLength?: number
  pattern?: string
  min?: number
  max?: number
  minSelected?: number
  maxSelected?: number
  message?: string
}

export interface FormFieldSchema {
  key: string
  label: string
  type: FormFieldType
  required: boolean
  span: number
  placeholder?: string
  helpText?: string
  defaultValue?: FormConditionValue | FormOptionValue[]
  options?: FormOption[]
  validation?: FormFieldValidation
  visibleWhen?: FormVisibleWhen
}

export interface FormSchema {
  schemaVersion: 1
  title?: string
  description?: string
  columns: 1 | 2
  submitLabel: string
  fields: FormFieldSchema[]
}

export interface FormParseSuccess {
  ok: true
  schema: FormSchema
}

export interface FormParseFailure {
  ok: false
  errors: string[]
}

export type FormParseResult = FormParseSuccess | FormParseFailure

export function isConditionGroup(condition: FormVisibleWhen): condition is FormConditionGroup {
  return 'logic' in condition && Array.isArray(condition.conditions)
}

export function isOptionType(type: FormFieldType): boolean {
  return type === 'select' || type === 'radio' || type === 'checkbox'
}

export function isGroupControlType(type: FormFieldType): boolean {
  return type === 'radio' || type === 'checkbox' || type === 'switch'
}