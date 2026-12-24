import { isValidFormDate, isValidFormDateTime, matchesFormPattern } from './schema'
import { getVisibleFields, isEmptyFormValue } from './visibility'
import type {
  FormFieldErrors,
  FormFieldSchema,
  FormFieldValue,
  FormOptionValue,
  FormSchema,
  FormValues,
} from './types'

function scalarEquals(left: unknown, right: unknown): boolean {
  if (typeof left === 'number' && typeof right === 'number') return left === right
  if (typeof left === 'string' && typeof right === 'string') return left === right
  if (typeof left === 'boolean' && typeof right === 'boolean') return left === right
  return false
}

function parseNumberValue(raw: FormFieldValue | undefined): number | null {
  if (typeof raw === 'number') return Number.isFinite(raw) ? raw : null
  if (typeof raw === 'string') {
    const text = raw.trim()
    if (text.length === 0) return null
    const parsed = Number(text)
    return Number.isFinite(parsed) ? parsed : null
  }
  return null
}

function requiredMessage(field: FormFieldSchema): string {
  if (field.type === 'switch') return `请开启${field.label}`
  if (field.type === 'select' || field.type === 'radio' || field.type === 'checkbox') {
    return `请选择${field.label}`
  }
  return `请填写${field.label}`
}

function optionMatches(field: FormFieldSchema, value: unknown): value is FormOptionValue {
  return (field.options ?? []).some((option) => scalarEquals(option.value, value))
}

/**
 * 校验单个字段的当前值；空值仅在 required 时报错。
 * validation.message 作为自定义格式/范围错误提示，必填提示仍按字段类型自动生成。
 */
export function validateFieldValue(field: FormFieldSchema, raw: FormFieldValue | undefined): string | undefined {
  const custom = field.validation?.message

  if (isEmptyFormValue(raw)) {
    if (!field.required) return undefined
    return requiredMessage(field)
  }

  switch (field.type) {
    case 'text':
    case 'textarea': {
      if (typeof raw !== 'string') return custom ?? '格式不正确'
      const { minLength, maxLength, pattern } = field.validation ?? {}
      if (minLength !== undefined && raw.length < minLength) {
        return custom ?? `至少输入 ${minLength} 个字符`
      }
      if (maxLength !== undefined && raw.length > maxLength) {
        return custom ?? `最多输入 ${maxLength} 个字符`
      }
      if (pattern !== undefined && !matchesFormPattern(pattern, raw)) {
        return custom ?? '格式不正确'
      }
      return undefined
    }
    case 'number': {
      const number = parseNumberValue(raw)
      if (number === null) return custom ?? '请输入合法数字'
      const { min, max } = field.validation ?? {}
      if (min !== undefined && number < min) return custom ?? `不能小于 ${min}`
      if (max !== undefined && number > max) return custom ?? `不能大于 ${max}`
      return undefined
    }
    case 'select':
    case 'radio': {
      if (!optionMatches(field, raw)) return custom ?? '请选择有效的选项'
      return undefined
    }
    case 'checkbox': {
      if (!Array.isArray(raw)) return custom ?? '选项格式不正确'
      const unique: FormOptionValue[] = []
      for (const item of raw) {
        if (!optionMatches(field, item)) return custom ?? '包含无效选项'
        if (!unique.some((selected) => scalarEquals(selected, item))) unique.push(item)
      }
      const { minSelected, maxSelected } = field.validation ?? {}
      if (minSelected !== undefined && unique.length < minSelected) {
        return custom ?? `至少选择 ${minSelected} 项`
      }
      if (maxSelected !== undefined && unique.length > maxSelected) {
        return custom ?? `最多选择 ${maxSelected} 项`
      }
      return undefined
    }
    case 'switch': {
      if (typeof raw !== 'boolean') return custom ?? '开关值不合法'
      // switch 的 required 语义：必须处于开启状态（如确认已备份数据）
      if (field.required && raw !== true) return requiredMessage(field)
      return undefined
    }
    case 'date': {
      if (typeof raw !== 'string' || !isValidFormDate(raw)) return custom ?? '请输入合法的日期'
      return undefined
    }
    case 'datetime': {
      if (typeof raw !== 'string' || !isValidFormDateTime(raw)) return custom ?? '请输入合法的日期时间'
      return undefined
    }
    default:
      return '不支持的字段类型'
  }
}

export function validateFields(fields: readonly FormFieldSchema[], values: FormValues): FormFieldErrors {
  const errors: FormFieldErrors = {}
  for (const field of fields) {
    const message = validateFieldValue(field, values[field.key])
    if (message) errors[field.key] = message
  }
  return errors
}

/** 校验当前可见字段，隐藏字段不参与必填与格式校验。 */
export function validateForm(schema: FormSchema, values: FormValues): FormFieldErrors {
  return validateFields(getVisibleFields(schema.fields, values), values)
}