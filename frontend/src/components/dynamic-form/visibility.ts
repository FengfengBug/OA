import { isConditionGroup } from './types'
import type {
  FormConditionRule,
  FormFieldSchema,
  FormFieldValue,
  FormValues,
  FormVisibleWhen,
} from './types'

/** 空值语义：未填写字符串、空数组、null/undefined 视为空；数字 0 与 switch 布尔值不是空。 */
export function isEmptyFormValue(value: FormFieldValue | undefined | null): boolean {
  if (value === undefined || value === null) return true
  if (typeof value === 'string') return value.trim().length === 0
  if (Array.isArray(value)) return value.length === 0
  return false
}

function scalarEquals(left: unknown, right: unknown): boolean {
  if (typeof left === 'number' && typeof right === 'number') return left === right
  if (typeof left === 'string' && typeof right === 'string') return left === right
  if (typeof left === 'boolean' && typeof right === 'boolean') return left === right
  return false
}

/** 数字输入框在编辑期间以字符串存值，与数字条件值比较时按数值等价处理。 */
function conditionEquals(actual: unknown, expected: unknown): boolean {
  if (scalarEquals(actual, expected)) return true
  if (typeof expected === 'number' && typeof actual === 'string') {
    const text = actual.trim()
    if (text.length === 0) return false
    const parsed = Number(text)
    return Number.isFinite(parsed) && parsed === expected
  }
  return false
}

function compareOrdered(left: FormFieldValue | undefined, right: unknown): number | null {
  if (typeof right === 'number') {
    const leftNumber =
      typeof left === 'number'
        ? left
        : typeof left === 'string' && left.trim().length > 0
          ? Number(left)
          : Number.NaN
    if (!Number.isFinite(leftNumber) || !Number.isFinite(right)) return null
    return leftNumber === right ? 0 : leftNumber < right ? -1 : 1
  }
  if (typeof left === 'string' && typeof right === 'string') {
    if (left.length === 0 || right.length === 0) return null
    return left === right ? 0 : left < right ? -1 : 1
  }
  return null
}

function evaluateRule(rule: FormConditionRule, values: FormValues): boolean {
  const actual = values[rule.field]
  const empty = isEmptyFormValue(actual)
  const expected = rule.value

  switch (rule.operator) {
    case 'empty':
      return empty
    case 'notEmpty':
      return !empty
    case 'contains':
      if (Array.isArray(actual)) {
        return actual.some((item) => conditionEquals(item, expected))
      }
      if (typeof actual === 'string' && typeof expected === 'string') {
        return actual.includes(expected)
      }
      return false
    case 'in':
      return Array.isArray(expected) && expected.some((item) => conditionEquals(actual, item))
    case 'notIn':
      return Array.isArray(expected) && !expected.some((item) => conditionEquals(actual, item))
    case 'eq':
      return conditionEquals(actual, expected)
    case 'ne':
      return !conditionEquals(actual, expected)
    case 'gt': {
      const compared = compareOrdered(actual, expected)
      return compared !== null && compared > 0
    }
    case 'gte': {
      const compared = compareOrdered(actual, expected)
      return compared !== null && compared >= 0
    }
    case 'lt': {
      const compared = compareOrdered(actual, expected)
      return compared !== null && compared < 0
    }
    case 'lte': {
      const compared = compareOrdered(actual, expected)
      return compared !== null && compared <= 0
    }
    default:
      return false
  }
}

/** 求值单个字段的 visibleWhen；条件引用目标为空或类型不匹配时按 false 处理。 */
export function evaluateVisibleWhen(condition: FormVisibleWhen, values: FormValues): boolean {
  if (isConditionGroup(condition)) {
    if (condition.logic === 'all') {
      return condition.conditions.every((rule) => evaluateRule(rule, values))
    }
    return condition.conditions.some((rule) => evaluateRule(rule, values))
  }
  return evaluateRule(condition, values)
}

export function isFieldVisible(field: FormFieldSchema, values: FormValues): boolean {
  if (!field.visibleWhen) return true
  return evaluateVisibleWhen(field.visibleWhen, values)
}

export function getVisibleFields(
  fields: readonly FormFieldSchema[],
  values: FormValues,
): FormFieldSchema[] {
  return fields.filter((field) => isFieldVisible(field, values))
}