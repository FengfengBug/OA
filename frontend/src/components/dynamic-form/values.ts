import { isFieldVisible } from './visibility'
import type { FormFieldSchema, FormFieldValue, FormSchema, FormValues } from './types'

/** 字段初始值：应用 defaultValue 并复制数组，避免共享默认值引用。 */
export function getDefaultFieldValue(field: FormFieldSchema): FormFieldValue {
  const defaultValue = field.defaultValue
  if (field.type === 'checkbox') {
    return Array.isArray(defaultValue) ? [...defaultValue] : []
  }
  if (field.type === 'switch') {
    return typeof defaultValue === 'boolean' ? defaultValue : false
  }
  if (defaultValue !== undefined && !Array.isArray(defaultValue) && typeof defaultValue !== 'boolean') {
    return defaultValue
  }
  return ''
}

export function createInitialValues(schema: FormSchema): FormValues {
  const values: FormValues = {}
  for (const field of schema.fields) {
    values[field.key] = getDefaultFieldValue(field)
  }
  return values
}

/** 将运行时原始值转换为适合提交/预览的 JSON 值（number 转为数字，checkbox 复制数组）。 */
export function coerceFieldValue(field: FormFieldSchema, raw: FormFieldValue | undefined): FormFieldValue {
  if (field.type === 'number') {
    if (typeof raw === 'number') return raw
    if (typeof raw === 'string') {
      const text = raw.trim()
      if (text.length > 0) {
        const parsed = Number(text)
        if (Number.isFinite(parsed)) return parsed
      }
      return raw
    }
    return ''
  }
  if (field.type === 'checkbox') {
    return Array.isArray(raw) ? [...raw] : []
  }
  if (field.type === 'switch') {
    return raw === true
  }
  if (raw === undefined || raw === null) return ''
  if (Array.isArray(raw)) return [...raw]
  return raw
}

/** 仅收集当前可见字段的提交值，隐藏字段不会出现在 payload 中。 */
export function collectVisiblePayload(schema: FormSchema, values: FormValues): FormValues {
  const payload: FormValues = {}
  for (const field of schema.fields) {
    if (!isFieldVisible(field, values)) continue
    payload[field.key] = coerceFieldValue(field, values[field.key])
  }
  return payload
}

/** 将外部传入的值合并到默认值之上，仅接受 schema 中已声明的字段。 */
export function mergeExternalValues(schema: FormSchema, incoming: Record<string, unknown>): FormValues {
  const values = createInitialValues(schema)
  for (const field of schema.fields) {
    if (!Object.prototype.hasOwnProperty.call(incoming, field.key)) continue
    const raw = incoming[field.key]
    if (field.type === 'checkbox') {
      values[field.key] = Array.isArray(raw)
        ? raw.filter((item): item is string | number =>
            typeof item === 'string' || (typeof item === 'number' && Number.isFinite(item)),
          )
        : []
    } else if (field.type === 'switch') {
      values[field.key] = raw === true
    } else if (typeof raw === 'string' || typeof raw === 'number') {
      values[field.key] = raw
    }
  }
  return values
}