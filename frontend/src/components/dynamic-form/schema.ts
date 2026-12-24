import {
  FORM_FIELD_TYPES,
  FORM_OPTION_TYPES,
  isConditionGroup,
  isOptionType,
} from './types'
import type {
  FormConditionGroup,
  FormConditionRule,
  FormComparisonOperator,
  FormFieldSchema,
  FormFieldType,
  FormFieldValidation,
  FormOption,
  FormOptionValue,
  FormParseResult,
  FormSchema,
  FormVisibleWhen,
} from './types'

type JsonObject = Record<string, unknown>

export class FormSchemaValidationError extends Error {
  constructor(message: string) {
    super(`表单定义不合法：${message}`)
    this.name = 'FormSchemaValidationError'
  }
}

const ROOT_KEYS = ['schemaVersion', 'title', 'description', 'columns', 'submitLabel', 'fields'] as const
const FIELD_KEYS = [
  'key',
  'label',
  'type',
  'required',
  'span',
  'placeholder',
  'helpText',
  'defaultValue',
  'options',
  'validation',
  'visibleWhen',
] as const
const OPTION_KEYS = ['label', 'value'] as const
const RULE_KEYS = ['field', 'operator', 'value'] as const
const GROUP_KEYS = ['logic', 'conditions'] as const

const PLACEHOLDER_TYPES: readonly FormFieldType[] = [
  'text',
  'textarea',
  'number',
  'select',
  'date',
  'datetime',
]
const OPERATORS: readonly FormComparisonOperator[] = [
  'eq',
  'ne',
  'gt',
  'gte',
  'lt',
  'lte',
  'in',
  'notIn',
  'contains',
  'notEmpty',
  'empty',
]

const KEY_PATTERN = /^[A-Za-z][A-Za-z0-9_]{0,63}$/
const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/
const DATETIME_PATTERN = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/
const MAX_SCHEMA_BYTES = 64 * 1024
const MAX_FIELDS = 60
const MAX_OPTIONS = 50
const MAX_CONDITION_RULES = 8
const MAX_CONDITION_VALUE_ARRAY = 20
const MAX_TEXT_VALUE_LENGTH = 2000
const MAX_PATTERN_LENGTH = 256

interface FieldMeta {
  key: string
  type: FormFieldType
  optionValues: FormOptionValue[]
  validation?: FormFieldValidation
  defaultValue?: FormOptionValue | boolean | FormOptionValue[]
}

interface ParsedField {
  index: number
  key: string
  field: FormFieldSchema
  rawVisibleWhen: unknown
}

function fail(message: string): never {
  throw new FormSchemaValidationError(message)
}

function isPlainObject(value: unknown): value is JsonObject {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function hasOwn(object: JsonObject, key: string): boolean {
  return Object.prototype.hasOwnProperty.call(object, key)
}

function hasValue(object: JsonObject, key: string): boolean {
  return hasOwn(object, key) && object[key] !== undefined && object[key] !== null
}

function checkAllowedProperties(node: JsonObject, path: string, allowed: readonly string[]): void {
  for (const key of Object.keys(node)) {
    if (!allowed.includes(key)) {
      fail(`${path} 存在不支持的属性: ${key}`)
    }
  }
}

function requiredText(node: unknown, path: string, maxLength: number): string {
  if (node === undefined || node === null) fail(`${path} 不能为空`)
  if (typeof node !== 'string') fail(`${path} 必须为字符串`)
  const value = node.trim()
  if (value.length === 0) fail(`${path} 不能为空`)
  if (value.length > maxLength) fail(`${path} 长度不能超过 ${maxLength}`)
  return value
}

function optionalText(node: unknown, path: string, maxLength: number): string | undefined {
  if (node === undefined || node === null) return undefined
  if (typeof node !== 'string') fail(`${path} 必须为字符串`)
  const value = node.trim()
  if (value.length === 0) return undefined
  if (value.length > maxLength) fail(`${path} 长度不能超过 ${maxLength}`)
  return value
}

function optionalBoolean(node: unknown, path: string, defaultValue: boolean): boolean {
  if (node === undefined || node === null) return defaultValue
  if (typeof node !== 'boolean') fail(`${path} 必须为布尔值`)
  return node
}

function requireInt(node: unknown, path: string, min: number, max: number): number {
  if (typeof node !== 'number' || !Number.isInteger(node) || !Number.isSafeInteger(node)) {
    fail(`${path} 必须为整数`)
  }
  if (node < min || node > max) {
    if (min === max) fail(`${path} 仅支持 ${min}`)
    fail(`${path} 必须在 ${min}~${max} 之间`)
  }
  return node
}

function optionalInt(node: unknown, path: string, min: number, max: number): number | undefined {
  if (node === undefined || node === null) return undefined
  return requireInt(node, path, min, max)
}

function requireNumber(node: unknown, path: string): number {
  if (typeof node !== 'number' || !Number.isFinite(node)) {
    fail(`${path} 必须为数字`)
  }
  return node
}

function optionalNumber(node: unknown, path: string): number | undefined {
  if (node === undefined || node === null) return undefined
  return requireNumber(node, path)
}

function ensureSchemaSize(value: unknown): void {
  let text: string | undefined
  try {
    text = JSON.stringify(value)
  } catch {
    fail('JSON 无法序列化')
  }
  if (text === undefined) fail('JSON 无法序列化')
  if (new TextEncoder().encode(text).length > MAX_SCHEMA_BYTES) {
    fail(`JSON 大小不能超过 ${MAX_SCHEMA_BYTES} 字节`)
  }
}

function scalarKey(value: FormOptionValue): string {
  return typeof value === 'number' ? `N:${Object.is(value, -0) ? '0' : String(value)}` : `S:${value}`
}

function scalarEquals(left: unknown, right: unknown): boolean {
  if (typeof left === 'number' && typeof right === 'number') return left === right
  if (typeof left === 'string' && typeof right === 'string') return left === right
  if (typeof left === 'boolean' && typeof right === 'boolean') return left === right
  return false
}

function isLeapYear(year: number): boolean {
  return (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0
}

export function isValidFormDate(value: string): boolean {
  if (!DATE_PATTERN.test(value)) return false
  const year = Number(value.slice(0, 4))
  const month = Number(value.slice(5, 7))
  const day = Number(value.slice(8, 10))
  if (month < 1 || month > 12 || day < 1) return false
  const days = [31, isLeapYear(year) ? 29 : 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31]
  return day <= (days[month - 1] ?? 0)
}

export function isValidFormDateTime(value: string): boolean {
  if (!DATETIME_PATTERN.test(value)) return false
  if (!isValidFormDate(value.slice(0, 10))) return false
  const hour = Number(value.slice(11, 13))
  const minute = Number(value.slice(14, 16))
  return hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59
}

function compilePattern(pattern: string, path: string): RegExp {
  try {
    return new RegExp(pattern)
  } catch {
    fail(`${path} 不是合法的正则表达式`)
  }
}

export function matchesFormPattern(pattern: string, value: string): boolean {
  try {
    return new RegExp(`^(?:${pattern})$`).test(value)
  } catch {
    return false
  }
}

function validateOptionValue(value: unknown, path: string): FormOptionValue {
  if (value === undefined || value === null) fail(`${path} 不能为空`)
  if (typeof value === 'string') {
    if (value.trim().length === 0 || value.length > 128) {
      fail(`${path} 必须为非空字符串且长度不超过 128`)
    }
    return value
  }
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) fail(`${path} 必须为有限数字`)
    return value
  }
  fail(`${path} 必须为字符串或数字`)
}

function parseOptions(node: unknown, path: string): { options: FormOption[]; values: FormOptionValue[] } {
  if (node === undefined || node === null) fail(`${path} 不能为空`)
  if (!Array.isArray(node)) fail(`${path} 必须为数组`)
  if (node.length < 1 || node.length > MAX_OPTIONS) {
    fail(`${path} 选项数量必须在 1~${MAX_OPTIONS} 之间`)
  }
  const options: FormOption[] = []
  const values: FormOptionValue[] = []
  const seen = new Set<string>()
  node.forEach((item: unknown, index) => {
    const optionPath = `${path}[${index}]`
    if (!isPlainObject(item)) fail(`${optionPath} 必须为对象`)
    checkAllowedProperties(item, optionPath, OPTION_KEYS)
    const label = requiredText(item.label, `${optionPath}.label`, 64)
    const value = validateOptionValue(item.value, `${optionPath}.value`)
    const key = scalarKey(value)
    if (seen.has(key)) fail(`${path} 存在重复选项值: ${String(value)}`)
    seen.add(key)
    options.push({ label, value })
    values.push(value)
  })
  return { options, values }
}

function parseValidation(
  node: unknown,
  path: string,
  type: FormFieldType,
  optionCount: number,
): FormFieldValidation | undefined {
  if (node === undefined || node === null) return undefined
  if (!isPlainObject(node)) fail(`${path} 必须为对象`)

  const allowed: string[] = ['message']
  if (type === 'text' || type === 'textarea') allowed.push('minLength', 'maxLength', 'pattern')
  if (type === 'number') allowed.push('min', 'max')
  if (type === 'checkbox') allowed.push('minSelected', 'maxSelected')
  checkAllowedProperties(node, path, allowed)

  const out: FormFieldValidation = {}
  const message = optionalText(node.message, `${path}.message`, 200)

  if (type === 'text' || type === 'textarea') {
    const minLength = optionalInt(node.minLength, `${path}.minLength`, 0, 5000)
    const maxLength = optionalInt(node.maxLength, `${path}.maxLength`, 0, 5000)
    if (minLength !== undefined && maxLength !== undefined && minLength > maxLength) {
      fail(`${path} 的 minLength 不能大于 maxLength`)
    }
    let pattern: string | undefined
    if (hasValue(node, 'pattern')) {
      if (typeof node.pattern !== 'string') fail(`${path}.pattern 必须为字符串`)
      pattern = node.pattern
      if (pattern.length < 1 || pattern.length > MAX_PATTERN_LENGTH) {
        fail(`${path}.pattern 长度必须在 1~${MAX_PATTERN_LENGTH} 之间`)
      }
      compilePattern(pattern, `${path}.pattern`)
    }
    if (minLength !== undefined) out.minLength = minLength
    if (maxLength !== undefined) out.maxLength = maxLength
    if (pattern !== undefined) out.pattern = pattern
  } else if (type === 'number') {
    const min = optionalNumber(node.min, `${path}.min`)
    const max = optionalNumber(node.max, `${path}.max`)
    if (min !== undefined && max !== undefined && min > max) {
      fail(`${path} 的 min 不能大于 max`)
    }
    if (min !== undefined) out.min = min
    if (max !== undefined) out.max = max
  } else if (type === 'checkbox') {
    const minSelected = optionalInt(node.minSelected, `${path}.minSelected`, 0, MAX_OPTIONS)
    const maxSelected = optionalInt(node.maxSelected, `${path}.maxSelected`, 0, MAX_OPTIONS)
    if (minSelected !== undefined && maxSelected !== undefined && minSelected > maxSelected) {
      fail(`${path} 的 minSelected 不能大于 maxSelected`)
    }
    if (minSelected !== undefined && minSelected > optionCount) {
      fail(`${path} 的 minSelected 不能超过选项数量 ${optionCount}`)
    }
    if (maxSelected !== undefined && maxSelected > optionCount) {
      fail(`${path} 的 maxSelected 不能超过选项数量 ${optionCount}`)
    }
    if (minSelected !== undefined) out.minSelected = minSelected
    if (maxSelected !== undefined) out.maxSelected = maxSelected
  }

  if (message !== undefined) out.message = message
  return Object.keys(out).length > 0 ? out : undefined
}

function requireOptionMatch(value: unknown, path: string, optionValues: FormOptionValue[]): FormOptionValue {
  if (typeof value !== 'string' && typeof value !== 'number') {
    fail(`${path} 必须为选项值（字符串或数字）`)
  }
  if (!optionValues.some((option) => scalarEquals(value, option))) {
    fail(`${path} 不在字段选项范围内: ${String(value)}`)
  }
  return value
}

function validateDefaultValue(
  value: unknown,
  path: string,
  type: FormFieldType,
  optionValues: FormOptionValue[],
  validation: FormFieldValidation | undefined,
): FormOptionValue | boolean | FormOptionValue[] {
  switch (type) {
    case 'text':
    case 'textarea': {
      if (typeof value !== 'string') fail(`${path} 必须为字符串`)
      if (validation?.minLength !== undefined && value.length < validation.minLength) {
        fail(`${path} 长度不能小于 minLength=${validation.minLength}`)
      }
      if (validation?.maxLength !== undefined && value.length > validation.maxLength) {
        fail(`${path} 长度不能超过 maxLength=${validation.maxLength}`)
      }
      if (validation?.pattern !== undefined && !matchesFormPattern(validation.pattern, value)) {
        fail(`${path} 不匹配 pattern 约束`)
      }
      return value
    }
    case 'number': {
      const number = requireNumber(value, path)
      if (validation?.min !== undefined && number < validation.min) {
        fail(`${path} 不能小于 min=${validation.min}`)
      }
      if (validation?.max !== undefined && number > validation.max) {
        fail(`${path} 不能大于 max=${validation.max}`)
      }
      return number
    }
    case 'select':
    case 'radio':
      return requireOptionMatch(value, path, optionValues)
    case 'checkbox': {
      if (!Array.isArray(value)) fail(`${path} 必须为选项值数组`)
      const seen = new Set<string>()
      const normalized: FormOptionValue[] = []
      value.forEach((item: unknown, index) => {
        const matched = requireOptionMatch(item, `${path}[${index}]`, optionValues)
        const key = scalarKey(matched)
        if (seen.has(key)) fail(`${path} 存在重复选项值: ${String(matched)}`)
        seen.add(key)
        normalized.push(matched)
      })
      if (validation?.minSelected !== undefined && normalized.length < validation.minSelected) {
        fail(`${path} 选项数量不能少于 minSelected=${validation.minSelected}`)
      }
      if (validation?.maxSelected !== undefined && normalized.length > validation.maxSelected) {
        fail(`${path} 选项数量不能超过 maxSelected=${validation.maxSelected}`)
      }
      return normalized
    }
    case 'switch': {
      if (typeof value !== 'boolean') fail(`${path} 必须为布尔值`)
      return value
    }
    case 'date': {
      if (typeof value !== 'string' || !isValidFormDate(value)) {
        fail(`${path} 必须为 yyyy-MM-dd 格式的合法日期`)
      }
      return value
    }
    case 'datetime': {
      if (typeof value !== 'string' || !isValidFormDateTime(value)) {
        fail(`${path} 必须为 yyyy-MM-ddTHH:mm 格式的合法日期时间`)
      }
      return value
    }
    default:
      fail(`${path} 类型不支持`)
  }
}

function parseField(node: unknown, index: number, columns: 1 | 2, metas: Map<string, FieldMeta>): ParsedField {
  const path = `fields[${index}]`
  if (!isPlainObject(node)) fail(`${path} 必须为对象`)
  checkAllowedProperties(node, path, FIELD_KEYS)

  const key = requiredText(node.key, `${path}.key`, 64)
  if (!KEY_PATTERN.test(key)) fail(`${path}.key 必须以字母开头，仅包含字母、数字或下划线`)
  if (metas.has(key)) fail(`字段 key 重复: ${key}`)

  const label = requiredText(node.label, `${path}.label`, 64)
  const type = requiredText(node.type, `${path}.type`, 32)
  if (!(FORM_FIELD_TYPES as readonly string[]).includes(type)) {
    fail(`${path}.type 不支持: ${type}`)
  }
  const fieldType = type as FormFieldType
  const required = optionalBoolean(node.required, `${path}.required`, false)

  let span = columns === 1 ? 1 : fieldType === 'textarea' ? 2 : 1
  if (hasValue(node, 'span')) {
    span = requireInt(node.span, `${path}.span`, 1, 2)
    if (columns === 1 && span !== 1) fail(`${path}.span 在单列布局下只能为 1`)
  }

  let placeholder: string | undefined
  if (hasValue(node, 'placeholder')) {
    if (!PLACEHOLDER_TYPES.includes(fieldType)) {
      fail(`${path}.placeholder 仅 text/textarea/number/select/date/datetime 支持`)
    }
    placeholder = requiredText(node.placeholder, `${path}.placeholder`, 128)
  }
  const helpText = optionalText(node.helpText, `${path}.helpText`, 256)

  let options: FormOption[] | undefined
  let optionValues: FormOptionValue[] = []
  if (isOptionType(fieldType)) {
    const parsed = parseOptions(node.options, `${path}.options`)
    options = parsed.options
    optionValues = parsed.values
  } else if (hasValue(node, 'options')) {
    fail(`${path}.options 仅 select/radio/checkbox 支持`)
  }

  const validation = parseValidation(node.validation, `${path}.validation`, fieldType, optionValues.length)
  let defaultValue: FormOptionValue | boolean | FormOptionValue[] | undefined
  if (hasValue(node, 'defaultValue')) {
    defaultValue = validateDefaultValue(node.defaultValue, `${path}.defaultValue`, fieldType, optionValues, validation)
  }

  const field: FormFieldSchema = { key, label, type: fieldType, required, span }
  if (placeholder !== undefined) field.placeholder = placeholder
  if (helpText !== undefined) field.helpText = helpText
  if (defaultValue !== undefined) field.defaultValue = defaultValue
  if (options !== undefined) field.options = options
  if (validation !== undefined) field.validation = validation

  metas.set(key, { key, type: fieldType, optionValues, validation, defaultValue })
  return { index, key, field, rawVisibleWhen: node.visibleWhen }
}

function operatorAllowed(operator: FormComparisonOperator, target: FieldMeta): boolean {
  switch (operator) {
    case 'eq':
    case 'ne':
    case 'in':
    case 'notIn':
      return target.type !== 'checkbox'
    case 'gt':
    case 'gte':
    case 'lt':
    case 'lte':
      return target.type === 'number' || target.type === 'date' || target.type === 'datetime'
    case 'contains':
      return target.type === 'checkbox' || target.type === 'text' || target.type === 'textarea'
    case 'notEmpty':
    case 'empty':
      return target.type !== 'switch'
    default:
      return false
  }
}

function validateConditionValue(
  target: FieldMeta,
  value: unknown,
  path: string,
): FormOptionValue | boolean {
  if (value === undefined || value === null || typeof value === 'object') {
    fail(`${path} 必须为字符串、数字或布尔值`)
  }
  switch (target.type) {
    case 'switch':
      if (typeof value !== 'boolean') fail(`${path} 必须为布尔值（字段 ${target.key} 为 switch 类型）`)
      return value
    case 'number':
      return requireNumber(value, path)
    case 'select':
    case 'radio':
    case 'checkbox':
      return requireOptionMatch(value, path, target.optionValues)
    case 'date':
      if (typeof value !== 'string' || !isValidFormDate(value)) {
        fail(`${path} 必须为 yyyy-MM-dd 格式的合法日期`)
      }
      return value
    case 'datetime':
      if (typeof value !== 'string' || !isValidFormDateTime(value)) {
        fail(`${path} 必须为 yyyy-MM-ddTHH:mm 格式的合法日期时间`)
      }
      return value
    case 'text':
    case 'textarea':
      if (typeof value !== 'string') fail(`${path} 必须为字符串`)
      if (value.length > MAX_TEXT_VALUE_LENGTH) fail(`${path} 长度不能超过 ${MAX_TEXT_VALUE_LENGTH}`)
      return value
    default:
      fail(`${path} 字段类型不支持条件比较`)
  }
}

function parseConditionRule(
  node: JsonObject,
  path: string,
  ownerKey: string,
  metas: Map<string, FieldMeta>,
  dependencies: Set<string>,
): FormConditionRule {
  checkAllowedProperties(node, path, RULE_KEYS)
  const field = requiredText(node.field, `${path}.field`, 64)
  const target = metas.get(field)
  if (!target) fail(`${path}.field 引用了不存在的字段: ${field}`)
  if (field === ownerKey) fail(`${path}.field 不能依赖字段自身: ${ownerKey}`)

  const operatorText = requiredText(node.operator, `${path}.operator`, 16)
  if (!(OPERATORS as readonly string[]).includes(operatorText)) {
    fail(`${path}.operator 不支持: ${operatorText}`)
  }
  const operator = operatorText as FormComparisonOperator
  if (!operatorAllowed(operator, target)) {
    fail(`${path}.operator ${operator} 不适用于 ${target.type} 字段 ${target.key}`)
  }

  const rule: FormConditionRule = { field, operator }
  if (operator === 'empty' || operator === 'notEmpty') {
    if (hasValue(node, 'value')) fail(`${path} 操作符 ${operator} 不需要 value`)
  } else if (operator === 'in' || operator === 'notIn') {
    if (!Array.isArray(node.value)) fail(`${path}.value 在 ${operator} 下必须为数组`)
    if (node.value.length < 1 || node.value.length > MAX_CONDITION_VALUE_ARRAY) {
      fail(`${path}.value 数组长度必须在 1~${MAX_CONDITION_VALUE_ARRAY} 之间`)
    }
    rule.value = node.value.map((item: unknown, index) =>
      validateConditionValue(target, item, `${path}.value[${index}]`),
    )
  } else {
    if (node.value === undefined || node.value === null) fail(`${path}.value 不能为空`)
    rule.value = validateConditionValue(target, node.value, `${path}.value`)
  }
  dependencies.add(field)
  return rule
}

function parseVisibleWhen(
  node: unknown,
  path: string,
  ownerKey: string,
  metas: Map<string, FieldMeta>,
  dependencies: Set<string>,
): FormVisibleWhen {
  if (!isPlainObject(node)) fail(`${path} 必须为对象`)
  if (hasOwn(node, 'logic') || hasOwn(node, 'conditions')) {
    checkAllowedProperties(node, path, GROUP_KEYS)
    const logic = requiredText(node.logic, `${path}.logic`, 8)
    if (logic !== 'all' && logic !== 'any') fail(`${path}.logic 仅支持 all 或 any`)
    const conditionsNode = node.conditions
    if (conditionsNode === undefined || conditionsNode === null) fail(`${path}.conditions 不能为空`)
    if (!Array.isArray(conditionsNode)) fail(`${path}.conditions 必须为数组`)
    if (conditionsNode.length < 1 || conditionsNode.length > MAX_CONDITION_RULES) {
      fail(`${path}.conditions 数量必须在 1~${MAX_CONDITION_RULES} 之间`)
    }
    const conditions: FormConditionRule[] = conditionsNode.map((item: unknown, index) => {
      const childPath = `${path}.conditions[${index}]`
      if (!isPlainObject(item)) fail(`${childPath} 必须为对象`)
      if (hasOwn(item, 'logic') || hasOwn(item, 'conditions')) {
        fail(`${childPath} 条件组仅支持单层规则，不支持嵌套`)
      }
      return parseConditionRule(item, childPath, ownerKey, metas, dependencies)
    })
    const group: FormConditionGroup = { logic, conditions }
    return group
  }
  return parseConditionRule(node, path, ownerKey, metas, dependencies)
}

function detectDependencyCycles(graph: Map<string, Set<string>>): void {
  const state = new Map<string, number>()
  const stack: string[] = []
  const visit = (key: string): void => {
    const current = state.get(key) ?? 0
    if (current === 1) {
      const start = Math.max(stack.indexOf(key), 0)
      const cycle = [...stack.slice(start), key]
      fail(`visibleWhen 字段依赖存在循环: ${cycle.join(' -> ')}`)
    }
    if (current === 2) return
    state.set(key, 1)
    stack.push(key)
    for (const dependency of graph.get(key) ?? []) {
      if (graph.has(dependency)) visit(dependency)
    }
    stack.pop()
    state.set(key, 2)
  }
  for (const key of graph.keys()) visit(key)
}

/**
 * 严格校验并规范化表单 definition JSON，契约与后端 FormSchemaValidator 保持一致。
 * 校验失败抛出 FormSchemaValidationError。
 */
export function validateAndNormalizeFormSchema(input: unknown): FormSchema {
  if (!isPlainObject(input)) fail('根节点必须为 JSON 对象')
  ensureSchemaSize(input)
  checkAllowedProperties(input, 'schema', ROOT_KEYS)

  if (!hasValue(input, 'schemaVersion')) fail('schemaVersion 不能为空')
  const schemaVersion = requireInt(input.schemaVersion, 'schemaVersion', 1, 1)
  if (schemaVersion !== 1) fail('schemaVersion 仅支持 1')

  const title = optionalText(input.title, 'title', 128)
  const description = optionalText(input.description, 'description', 500)

  let columns: 1 | 2 = 1
  if (hasValue(input, 'columns')) {
    columns = requireInt(input.columns, 'columns', 1, 2) as 1 | 2
  }
  const submitLabel = hasValue(input, 'submitLabel') ? requiredText(input.submitLabel, 'submitLabel', 32) : '提交'

  const fieldsNode = input.fields
  if (fieldsNode === undefined || fieldsNode === null) fail('fields 不能为空')
  if (!Array.isArray(fieldsNode)) fail('fields 必须为数组')
  if (fieldsNode.length < 1 || fieldsNode.length > MAX_FIELDS) {
    fail(`fields 数量必须在 1~${MAX_FIELDS} 之间`)
  }

  const metas = new Map<string, FieldMeta>()
  const parsedFields: ParsedField[] = fieldsNode.map((item: unknown, index) =>
    parseField(item, index, columns, metas),
  )

  const graph = new Map<string, Set<string>>()
  for (const parsed of parsedFields) {
    const dependencies = new Set<string>()
    if (parsed.rawVisibleWhen !== undefined && parsed.rawVisibleWhen !== null) {
      parsed.field.visibleWhen = parseVisibleWhen(
        parsed.rawVisibleWhen,
        `fields[${parsed.index}].visibleWhen`,
        parsed.key,
        metas,
        dependencies,
      )
    }
    graph.set(parsed.key, dependencies)
  }
  detectDependencyCycles(graph)

  const schema: FormSchema = { schemaVersion: 1, columns, submitLabel, fields: parsedFields.map((item) => item.field) }
  if (title !== undefined) schema.title = title
  if (description !== undefined) schema.description = description
  // 保持与后端一致的规范化属性顺序：title、description 位于 schemaVersion 之后
  const ordered: FormSchema = {
    schemaVersion: 1,
    ...(title !== undefined ? { title } : {}),
    ...(description !== undefined ? { description } : {}),
    columns,
    submitLabel,
    fields: schema.fields,
  }
  ensureSchemaSize(ordered)
  return ordered
}

export function parseFormSchema(input: unknown): FormParseResult {
  try {
    return { ok: true, schema: validateAndNormalizeFormSchema(input) }
  } catch (error) {
    return {
      ok: false,
      errors: [error instanceof Error ? error.message : '表单定义 JSON 无法解析'],
    }
  }
}

export function parseFormSchemaText(text: string): FormParseResult {
  if (text.trim().length === 0) {
    return { ok: false, errors: ['表单定义 JSON 不能为空'] }
  }
  if (new TextEncoder().encode(text).length > MAX_SCHEMA_BYTES * 2) {
    return { ok: false, errors: [`表单定义 JSON 过大，无法解析`] }
  }
  let value: unknown
  try {
    value = JSON.parse(text) as unknown
  } catch (error) {
    return {
      ok: false,
      errors: [`JSON 语法错误：${error instanceof Error ? error.message : '无法解析'}`],
    }
  }
  return parseFormSchema(value)
}

export function getOptionValues(field: FormFieldSchema): FormOptionValue[] {
  return (field.options ?? []).map((option) => option.value)
}

export function fieldHasConditions(field: FormFieldSchema): boolean {
  if (!field.visibleWhen) return false
  if (isConditionGroup(field.visibleWhen)) return field.visibleWhen.conditions.length > 0
  return true
}

export function optionLabel(field: FormFieldSchema, value: FormOptionValue): string {
  const found = (field.options ?? []).find((option) => scalarEquals(option.value, value))
  return found ? found.label : String(value)
}

export { FORM_OPTION_TYPES }