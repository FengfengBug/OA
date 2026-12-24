import { getVisibleFields, isFieldVisible } from '@/components/dynamic-form'
import type {
  FormFieldSchema,
  FormFieldValue,
  FormOption,
  FormSchema,
  FormValues,
} from '@/components/dynamic-form'
import type {
  ApplicationPayload,
  ApplicationType,
  CreateExpenseApplicationPayload,
  CreateLeaveApplicationPayload,
  CreatePurchaseApplicationPayload,
  CreateSealApplicationPayload,
  ExpenseItemPayload,
  PurchaseItemPayload,
} from '@/api/applications'

export const MAX_LINE_ITEMS = 50

export const APPLICATION_PERMISSIONS: Record<ApplicationType, string> = {
  leave: 'business:leave:create',
  expense: 'business:expense:create',
  purchase: 'business:purchase:create',
  seal: 'business:seal:create',
}

export const LEAVE_TYPE_OPTIONS: FormOption[] = [
  { label: '年假', value: 'ANNUAL' },
  { label: '调休', value: 'COMPENSATORY' },
  { label: '病假', value: 'SICK' },
  { label: '事假', value: 'PERSONAL' },
  { label: '婚假', value: 'MARRIAGE' },
  { label: '产假', value: 'MATERNITY' },
  { label: '丧假', value: 'BEREAVEMENT' },
]

export const LEAVE_PERIOD_OPTIONS: FormOption[] = [
  { label: '上午', value: 'AM' },
  { label: '下午', value: 'PM' },
]

export const EXPENSE_CATEGORY_OPTIONS: FormOption[] = [
  { label: '差旅', value: 'TRAVEL' },
  { label: '交通', value: 'TRANSPORT' },
  { label: '住宿', value: 'HOTEL' },
  { label: '餐饮', value: 'MEAL' },
  { label: '办公', value: 'OFFICE' },
  { label: '通讯', value: 'COMMUNICATION' },
  { label: '其他', value: 'OTHER' },
]

export const SEAL_TYPE_OPTIONS: FormOption[] = [
  { label: '公章', value: 'OFFICIAL' },
  { label: '合同章', value: 'CONTRACT' },
  { label: '财务章', value: 'FINANCE' },
  { label: '法人章', value: 'LEGAL' },
  { label: '人事章', value: 'HR' },
  { label: '其他', value: 'OTHER' },
]

const CONTRACT_SEAL_TYPES = ['OFFICIAL', 'CONTRACT', 'FINANCE', 'LEGAL']
const COUNTERPARTY_SEAL_TYPES = ['OFFICIAL', 'CONTRACT']
const HANDOVER_LEAVE_TYPES = ['ANNUAL', 'SICK', 'MARRIAGE', 'MATERNITY', 'BEREAVEMENT']

const leaveSchema: FormSchema = {
  schemaVersion: 1,
  title: '请假申请',
  description: '按工作日与时段计算请假天数，年假提交时自动冻结对应额度。',
  columns: 2,
  submitLabel: '提交请假申请',
  fields: [
    {
      key: 'leaveType',
      label: '请假类型',
      type: 'select',
      required: true,
      span: 1,
      placeholder: '请选择请假类型',
      options: LEAVE_TYPE_OPTIONS,
      defaultValue: 'ANNUAL',
    },
    {
      key: 'startDate',
      label: '开始日期',
      type: 'date',
      required: true,
      span: 1,
    },
    {
      key: 'startPeriod',
      label: '开始时段',
      type: 'select',
      required: true,
      span: 1,
      options: LEAVE_PERIOD_OPTIONS,
      defaultValue: 'AM',
    },
    {
      key: 'endDate',
      label: '结束日期',
      type: 'date',
      required: true,
      span: 1,
    },
    {
      key: 'endPeriod',
      label: '结束时段',
      type: 'select',
      required: true,
      span: 1,
      options: LEAVE_PERIOD_OPTIONS,
      defaultValue: 'PM',
    },
    {
      key: 'reason',
      label: '请假事由',
      type: 'textarea',
      required: true,
      span: 2,
      placeholder: '请简要说明请假原因',
      validation: { maxLength: 500 },
    },
    {
      key: 'contactPhone',
      label: '紧急联系电话',
      type: 'text',
      required: false,
      span: 1,
      placeholder: '可选，便于审批期间紧急联系',
      validation: { maxLength: 32 },
    },
    {
      key: 'handoverRemark',
      label: '工作交接说明',
      type: 'textarea',
      required: false,
      span: 2,
      placeholder: '请说明工作交接负责人与关键事项',
      helpText: '年假、病假、婚假、产假、丧假可补充工作交接安排。',
      validation: { maxLength: 500 },
      visibleWhen: { field: 'leaveType', operator: 'in', value: HANDOVER_LEAVE_TYPES },
    },
  ],
}

const expenseSchema: FormSchema = {
  schemaVersion: 1,
  title: '报销申请',
  description: '填写报销标题与补充说明，下一步逐条录入费用明细并自动汇总。',
  columns: 2,
  submitLabel: '提交报销申请',
  fields: [
    {
      key: 'title',
      label: '报销标题 / 事由',
      type: 'text',
      required: true,
      span: 2,
      placeholder: '例如：上海客户拜访差旅报销',
      validation: { maxLength: 128 },
    },
    {
      key: 'remark',
      label: '补充说明',
      type: 'textarea',
      required: false,
      span: 2,
      placeholder: '可选，补充报销背景或附件说明',
      validation: { maxLength: 500 },
    },
  ],
}

const purchaseSchema: FormSchema = {
  schemaVersion: 1,
  title: '采购申请',
  description: '填写采购标题与补充说明，下一步逐条录入采购明细并计算金额。',
  columns: 2,
  submitLabel: '提交采购申请',
  fields: [
    {
      key: 'title',
      label: '采购标题 / 事由',
      type: 'text',
      required: true,
      span: 2,
      placeholder: '例如：研发部新员工笔记本电脑采购',
      validation: { maxLength: 128 },
    },
    {
      key: 'remark',
      label: '补充说明',
      type: 'textarea',
      required: false,
      span: 2,
      placeholder: '可选，补充预算来源或采购背景',
      validation: { maxLength: 500 },
    },
  ],
}

const sealSchema: FormSchema = {
  schemaVersion: 1,
  title: '用印申请',
  description: '选择印章类型并登记用印文件、份数与日期，合同信息按类型渐进披露。',
  columns: 2,
  submitLabel: '提交用印申请',
  fields: [
    {
      key: 'title',
      label: '用印标题 / 事由',
      type: 'text',
      required: true,
      span: 2,
      placeholder: '例如：年度技术服务合同用印',
      validation: { maxLength: 128 },
    },
    {
      key: 'sealType',
      label: '印章类型',
      type: 'select',
      required: true,
      span: 1,
      options: SEAL_TYPE_OPTIONS,
      defaultValue: 'CONTRACT',
    },
    {
      key: 'documentName',
      label: '用印文件名称',
      type: 'text',
      required: true,
      span: 1,
      placeholder: '例如：年度技术服务合同.pdf',
      validation: { maxLength: 128 },
    },
    {
      key: 'copies',
      label: '用印份数',
      type: 'number',
      required: true,
      span: 1,
      defaultValue: 1,
      helpText: '支持 1~100 份。',
      validation: { min: 1, max: 100 },
    },
    {
      key: 'useDate',
      label: '用印日期',
      type: 'date',
      required: true,
      span: 1,
      helpText: '不得早于提交当天。',
    },
    {
      key: 'contractAmount',
      label: '涉及合同金额（元）',
      type: 'number',
      required: false,
      span: 1,
      placeholder: '0.00',
      helpText: '超过 50000 元将追加总经理审批。',
      validation: { min: 0, max: 9999999.99 },
      visibleWhen: { field: 'sealType', operator: 'in', value: CONTRACT_SEAL_TYPES },
    },
    {
      key: 'counterparty',
      label: '合同相对方 / 文件接收方',
      type: 'text',
      required: false,
      span: 1,
      placeholder: '可选',
      validation: { maxLength: 128 },
      visibleWhen: { field: 'sealType', operator: 'in', value: COUNTERPARTY_SEAL_TYPES },
    },
    {
      key: 'remark',
      label: '补充说明',
      type: 'textarea',
      required: false,
      span: 2,
      placeholder: '可选，补充用印背景或份数说明',
      validation: { maxLength: 500 },
    },
  ],
}

export type ApplicationStepKind = 'type' | 'schema' | 'items' | 'review'

export interface ApplicationStepDefinition {
  id: string
  title: string
  description: string
  kind: ApplicationStepKind
  fieldKeys: string[]
}

export interface ApplicationTypeDefinition {
  type: ApplicationType
  name: string
  shortName: string
  description: string
  permission: string
  flowKey: string
  processName: string
  routeSummary: string
  schema: FormSchema
  steps: ApplicationStepDefinition[]
}

export const APPLICATION_TYPE_DEFS: Record<ApplicationType, ApplicationTypeDefinition> = {
  leave: {
    type: 'leave',
    name: '请假申请',
    shortName: '请假',
    description: '年假、病假、事假等 7 类请假，按工作日与时段折算天数，年假自动冻结额度。',
    permission: APPLICATION_PERMISSIONS.leave,
    flowKey: 'leaveFlow',
    processName: '请假审批流程',
    routeSummary: '部门负责人审批 · 超过 3 天追加总经理',
    schema: leaveSchema,
    steps: [
      {
        id: 'schedule',
        title: '请假安排',
        description: '先确认请假类型与起止时间，日期和时段决定工作日折算与审批分支。',
        kind: 'schema',
        fieldKeys: ['leaveType', 'startDate', 'startPeriod', 'endDate', 'endPeriod'],
      },
      {
        id: 'detail',
        title: '情况说明',
        description: '说明请假事由与紧急联系方式；工作交接说明会随请假类型渐进展示。',
        kind: 'schema',
        fieldKeys: ['reason', 'contactPhone', 'handoverRemark'],
      },
      {
        id: 'review',
        title: '确认提交',
        description: '核对申请信息与预计审批路径，确认无误后提交并启动请假审批流程。',
        kind: 'review',
        fieldKeys: [],
      },
    ],
  },
  expense: {
    type: 'expense',
    name: '报销申请',
    shortName: '报销',
    description: '逐条录入费用明细并自动汇总金额；超过 5000 元追加财务会签。',
    permission: APPLICATION_PERMISSIONS.expense,
    flowKey: 'expenseFlow',
    processName: '报销审批流程',
    routeSummary: '部门负责人审批 · 超过 5000 元追加财务会签',
    schema: expenseSchema,
    steps: [
      {
        id: 'main',
        title: '报销信息',
        description: '填写报销标题与补充说明，下一步再录入费用明细。',
        kind: 'schema',
        fieldKeys: ['title', 'remark'],
      },
      {
        id: 'items',
        title: '费用明细',
        description: '逐条录入费用日期、类别、说明与金额，系统实时汇总整单金额。',
        kind: 'items',
        fieldKeys: [],
      },
      {
        id: 'review',
        title: '确认提交',
        description: '核对报销信息、费用明细与合计金额后提交审批。',
        kind: 'review',
        fieldKeys: [],
      },
    ],
  },
  purchase: {
    type: 'purchase',
    name: '采购申请',
    shortName: '采购',
    description: '按物品明细填写数量与单价，自动计算行金额与整单合计。',
    permission: APPLICATION_PERMISSIONS.purchase,
    flowKey: 'purchaseFlow',
    processName: '采购审批流程',
    routeSummary: '部门负责人 → 财务会签 · 超过 50000 元追加总经理',
    schema: purchaseSchema,
    steps: [
      {
        id: 'main',
        title: '采购信息',
        description: '填写采购标题与补充说明，下一步再录入采购物品明细。',
        kind: 'schema',
        fieldKeys: ['title', 'remark'],
      },
      {
        id: 'items',
        title: '采购明细',
        description: '逐项填写物品名称、单位、数量与单价，系统自动计算行金额与整单合计。',
        kind: 'items',
        fieldKeys: [],
      },
      {
        id: 'review',
        title: '确认提交',
        description: '核对采购信息、物品明细与合计金额后提交审批。',
        kind: 'review',
        fieldKeys: [],
      },
    ],
  },
  seal: {
    type: 'seal',
    name: '用印申请',
    shortName: '用印',
    description: '登记六类印章使用事项，合同金额与相对方按印章类型按需展示。',
    permission: APPLICATION_PERMISSIONS.seal,
    flowKey: 'sealFlow',
    processName: '用印审批流程',
    routeSummary: '部门负责人 → 财务会签 · 超过 50000 元追加总经理',
    schema: sealSchema,
    steps: [
      {
        id: 'main',
        title: '用印信息',
        description: '选择印章类型并填写用印文件、份数及用印日期。',
        kind: 'schema',
        fieldKeys: ['title', 'sealType', 'documentName', 'copies', 'useDate'],
      },
      {
        id: 'detail',
        title: '金额与补充',
        description: '合同金额与相对方会随印章类型按需出现，其余补充信息在此一并说明。',
        kind: 'schema',
        fieldKeys: ['contractAmount', 'counterparty', 'remark'],
      },
      {
        id: 'review',
        title: '确认提交',
        description: '核对用印信息、金额与审批路径后提交审批。',
        kind: 'review',
        fieldKeys: [],
      },
    ],
  },
}

export const APPLICATION_TYPES: ApplicationTypeDefinition[] = [
  APPLICATION_TYPE_DEFS.leave,
  APPLICATION_TYPE_DEFS.expense,
  APPLICATION_TYPE_DEFS.purchase,
  APPLICATION_TYPE_DEFS.seal,
]

export function getApplicationTypeDef(type: ApplicationType): ApplicationTypeDefinition {
  return APPLICATION_TYPE_DEFS[type]
}

export function labelForOptions(options: readonly FormOption[] | undefined, value: unknown): string {
  if (!options || options.length === 0) return value === undefined || value === null ? '' : String(value)
  const matched = options.find((option) => option.value === value)
  return matched?.label ?? (value === undefined || value === null ? '' : String(value))
}

function isBlank(value: unknown): boolean {
  return value === undefined || value === null || (typeof value === 'string' && value.trim() === '')
}

export function getFieldDisplayValue(field: FormFieldSchema, value: FormFieldValue | undefined): string {
  if (isBlank(value) || (Array.isArray(value) && value.length === 0)) return '—'
  if (field.type === 'switch') return value === true ? '已开启' : '未开启'
  if (field.type === 'checkbox' && Array.isArray(value)) {
    return value.map((item) => labelForOptions(field.options, item)).join('、') || '—'
  }
  if (field.options) return labelForOptions(field.options, value) || '—'
  return String(value)
}

export function todayLocalDate(now = new Date()): string {
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

function isValidYmd(value: unknown): value is string {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false
  const [year, month, day] = value.split('-').map(Number)
  if (!year || !month || !day) return false
  const date = new Date(Date.UTC(year, month - 1, day))
  return (
    date.getUTCFullYear() === year &&
    date.getUTCMonth() === month - 1 &&
    date.getUTCDate() === day
  )
}

function parseUtcDay(value: string): number {
  const [year, month, day] = value.split('-').map(Number)
  return Date.UTC(year!, month! - 1, day!)
}

function isWeekday(utcMs: number): boolean {
  const day = new Date(utcMs).getUTCDay()
  return day >= 1 && day <= 5
}

export interface LeaveScheduleInput {
  startDate?: unknown
  endDate?: unknown
  startPeriod?: unknown
  endPeriod?: unknown
}

/** 与后端 LeaveDateCalculator 同口径的前端工作日估算（周一至周五，支持半天）。 */
export function calculateLeaveWorkingDays(values: LeaveScheduleInput): number | null {
  if (!isValidYmd(values.startDate) || !isValidYmd(values.endDate)) return null
  if (values.startDate.slice(0, 4) !== values.endDate.slice(0, 4)) return null
  const startMs = parseUtcDay(values.startDate)
  const endMs = parseUtcDay(values.endDate)
  if (endMs < startMs) return null
  const startPeriod = values.startPeriod === 'PM' ? 'PM' : 'AM'
  const endPeriod = values.endPeriod === 'AM' ? 'AM' : 'PM'
  let total = 0
  for (let cursor = startMs; cursor <= endMs; cursor += 86_400_000) {
    if (!isWeekday(cursor)) continue
    let weight = 1
    if (cursor === startMs && startPeriod === 'PM') weight -= 0.5
    if (cursor === endMs && endPeriod === 'AM') weight -= 0.5
    total += Math.max(0, weight)
  }
  return Number(total.toFixed(2))
}

export function validateLeaveSchedule(values: LeaveScheduleInput): string[] {
  if (!isValidYmd(values.startDate) || !isValidYmd(values.endDate)) return []
  const errors: string[] = []
  const startMs = parseUtcDay(values.startDate)
  const endMs = parseUtcDay(values.endDate)
  if (endMs < startMs) errors.push('结束日期不能早于开始日期')
  if (values.startDate.slice(0, 4) !== values.endDate.slice(0, 4)) {
    errors.push('单次请假不得跨自然年')
  }
  const spanDays = Math.floor((endMs - startMs) / 86_400_000) + 1
  if (spanDays > 92) errors.push('单次请假跨度不能超过 92 个自然日')
  if (
    values.startDate === values.endDate &&
    values.startPeriod === 'PM' &&
    values.endPeriod === 'AM'
  ) {
    errors.push('同一天请假时开始时段不能晚于结束时段')
  } else if (errors.length === 0) {
    const days = calculateLeaveWorkingDays(values)
    if (days === 0) errors.push('所选日期内没有工作日，请调整请假日期')
    if (days !== null && days > 60) errors.push('单次请假天数不能超过 60 天')
  }
  return errors
}

export function validateSealDetails(values: FormValues, today = todayLocalDate()): string[] {
  const errors: string[] = []
  const useDate = values.useDate
  if (typeof useDate === 'string' && isValidYmd(useDate)) {
    const year = Number(useDate.slice(0, 4))
    if (year < 2000 || year > 2100) {
      errors.push('用印日期年份必须在 2000~2100 之间')
    } else if (useDate < today) {
      errors.push('用印日期不能早于提交当天')
    }
  }
  return errors
}

let uidSequence = 0
function nextUid(prefix: string): string {
  uidSequence += 1
  return `${prefix}-${uidSequence}`
}

export interface ExpenseItemDraft {
  uid: string
  expenseDate: string
  category: string
  description: string
  amount: string
  remark: string
}

export interface PurchaseItemDraft {
  uid: string
  itemName: string
  specification: string
  unit: string
  quantity: string
  unitPrice: string
  remark: string
}

export interface ApplicationItemsState {
  expenseItems: ExpenseItemDraft[]
  purchaseItems: PurchaseItemDraft[]
}

export function createExpenseItemDraft(today = todayLocalDate()): ExpenseItemDraft {
  return {
    uid: nextUid('expense'),
    expenseDate: today,
    category: '',
    description: '',
    amount: '',
    remark: '',
  }
}

export function createPurchaseItemDraft(): PurchaseItemDraft {
  return {
    uid: nextUid('purchase'),
    itemName: '',
    specification: '',
    unit: '',
    quantity: '1',
    unitPrice: '',
    remark: '',
  }
}

interface DecimalParseOk {
  ok: true
  cents: number
  value: number
}

interface DecimalParseFail {
  ok: false
  message: string
}

type DecimalParseResult = DecimalParseOk | DecimalParseFail

interface DecimalRule {
  maxIntegerDigits: number
  maxCents: number
  allowZero?: boolean
  requiredMessage: string
  formatMessage: string
  positiveMessage: string
  maxMessage: string
  integerDigitsMessage: string
}

function parseDecimalInput(raw: string, rule: DecimalRule): DecimalParseResult {
  const text = raw.trim()
  if (text.length === 0) return { ok: false, message: rule.requiredMessage }
  if (!/^\d+(\.\d+)?$/.test(text)) return { ok: false, message: rule.formatMessage }
  const [integerPart = '', fractionPart = ''] = text.split('.')
  if (fractionPart.length > 2) return { ok: false, message: rule.formatMessage }
  if (integerPart.length > rule.maxIntegerDigits) {
    return { ok: false, message: rule.integerDigitsMessage }
  }
  const cents = Number(integerPart) * 100 + Number((fractionPart || '').padEnd(2, '0'))
  if (!Number.isSafeInteger(cents)) return { ok: false, message: rule.formatMessage }
  if (!rule.allowZero && cents <= 0) return { ok: false, message: rule.positiveMessage }
  if (cents > rule.maxCents) return { ok: false, message: rule.maxMessage }
  return { ok: true, cents, value: cents / 100 }
}

export function formatCurrency(amount: number | null | undefined): string {
  const value = typeof amount === 'number' && Number.isFinite(amount) ? amount : 0
  return `¥${value.toFixed(2).replace(/\B(?=(\d{3})+(?!\d))/g, ',')}`
}

export interface ExpenseItemsValidation {
  valid: boolean
  rowErrors: Array<Record<string, string>>
  totalAmount: number
  totalError: string
  countError: string
  payload: ExpenseItemPayload[]
}

export function validateExpenseItems(
  items: readonly ExpenseItemDraft[],
  today = todayLocalDate(),
): ExpenseItemsValidation {
  const rowErrors: Array<Record<string, string>> = items.map(() => ({}))
  const payload: ExpenseItemPayload[] = []
  let countError = ''
  if (items.length === 0) countError = '至少保留 1 条费用明细'
  else if (items.length > MAX_LINE_ITEMS) countError = `费用明细不能超过 ${MAX_LINE_ITEMS} 条`
  let totalCents = 0
  const categoryValues = EXPENSE_CATEGORY_OPTIONS.map((option) => String(option.value))

  items.forEach((item, index) => {
    const errors = rowErrors[index]!
    let amountCents = 0
    let amountValue = 0

    if (isBlank(item.expenseDate)) {
      errors.expenseDate = '请选择费用发生日期'
    } else if (!isValidYmd(item.expenseDate)) {
      errors.expenseDate = '请输入合法的日期'
    } else {
      const year = Number(item.expenseDate.slice(0, 4))
      if (year < 2000 || year > 2100) errors.expenseDate = '费用发生日期年份必须在 2000~2100 之间'
      else if (item.expenseDate > today) errors.expenseDate = '费用发生日期不得晚于今天'
    }

    if (isBlank(item.category)) errors.category = '请选择费用类别'
    else if (!categoryValues.includes(item.category)) errors.category = '请选择有效的费用类别'

    const description = item.description.trim()
    if (!description) errors.description = '请填写费用说明'
    else if (description.length > 200) errors.description = '费用说明不能超过 200 个字符'

    const amountParsed = parseDecimalInput(item.amount, {
      maxIntegerDigits: 8,
      maxCents: 100_000_000,
      requiredMessage: '请输入费用金额',
      formatMessage: '费用金额格式不正确（最多两位小数）',
      positiveMessage: '费用金额必须大于 0',
      maxMessage: '费用金额不能超过 ¥1,000,000.00',
      integerDigitsMessage: '费用金额整数位不能超过 8 位',
    })
    if (!amountParsed.ok) errors.amount = amountParsed.message
    else {
      amountCents = amountParsed.cents
      amountValue = amountParsed.value
      totalCents += amountCents
    }

    const remark = item.remark.trim()
    if (remark.length > 200) errors.remark = '明细备注不能超过 200 个字符'

    if (Object.keys(errors).length === 0) {
      const row: ExpenseItemPayload = {
        expenseDate: item.expenseDate,
        category: item.category,
        description,
        amount: amountValue,
      }
      if (remark) row.remark = remark
      payload.push(row)
    }
  })

  let totalError = ''
  if (totalCents > 999_999_999) totalError = '整单报销金额不能超过 ¥9,999,999.99'
  const valid =
    !countError && !totalError && rowErrors.every((errors) => Object.keys(errors).length === 0)

  return {
    valid,
    rowErrors,
    totalAmount: totalCents / 100,
    totalError,
    countError,
    payload,
  }
}

export interface PurchaseItemsValidation {
  valid: boolean
  rowErrors: Array<Record<string, string>>
  rowAmounts: number[]
  totalAmount: number
  totalError: string
  countError: string
  payload: PurchaseItemPayload[]
}

export function validatePurchaseItems(
  items: readonly PurchaseItemDraft[],
): PurchaseItemsValidation {
  const rowErrors: Array<Record<string, string>> = items.map(() => ({}))
  const rowAmounts: number[] = items.map(() => 0)
  const payload: PurchaseItemPayload[] = []
  let countError = ''
  if (items.length === 0) countError = '至少保留 1 条采购明细'
  else if (items.length > MAX_LINE_ITEMS) countError = `采购明细不能超过 ${MAX_LINE_ITEMS} 条`
  let totalCents = 0

  items.forEach((item, index) => {
    const errors = rowErrors[index]!
    const itemName = item.itemName.trim()
    const specification = item.specification.trim()
    const unit = item.unit.trim()
    const remark = item.remark.trim()

    if (!itemName) errors.itemName = '请填写物品名称'
    else if (itemName.length > 128) errors.itemName = '物品名称不能超过 128 个字符'
    if (specification.length > 128) errors.specification = '规格型号不能超过 128 个字符'
    if (!unit) errors.unit = '请填写计量单位'
    else if (unit.length > 16) errors.unit = '计量单位不能超过 16 个字符'

    const quantityParsed = parseDecimalInput(item.quantity, {
      maxIntegerDigits: 5,
      maxCents: 9_999_999,
      requiredMessage: '请输入采购数量',
      formatMessage: '采购数量格式不正确（最多两位小数）',
      positiveMessage: '采购数量必须大于 0',
      maxMessage: '采购数量不能超过 99999.99',
      integerDigitsMessage: '采购数量整数位不能超过 5 位',
    })
    if (!quantityParsed.ok) errors.quantity = quantityParsed.message

    const unitPriceParsed = parseDecimalInput(item.unitPrice, {
      maxIntegerDigits: 6,
      maxCents: 99_999_999,
      requiredMessage: '请输入采购单价',
      formatMessage: '采购单价格式不正确（最多两位小数）',
      positiveMessage: '采购单价必须大于 0',
      maxMessage: '采购单价不能超过 ¥999,999.99',
      integerDigitsMessage: '采购单价整数位不能超过 6 位',
    })
    if (!unitPriceParsed.ok) errors.unitPrice = unitPriceParsed.message

    if (quantityParsed.ok && unitPriceParsed.ok) {
      const product = quantityParsed.cents * unitPriceParsed.cents
      if (product % 100 !== 0) {
        errors.unitPrice = '数量 × 单价的结果最多保留两位小数'
      } else {
        const lineCents = product / 100
        if (lineCents > 100_000_000) {
          errors.unitPrice = '单行金额不能超过 ¥1,000,000.00'
        } else {
          rowAmounts[index] = lineCents / 100
          totalCents += lineCents
        }
      }
    }

    if (remark.length > 200) errors.remark = '明细备注不能超过 200 个字符'

    if (Object.keys(errors).length === 0) {
      const row: PurchaseItemPayload = {
        itemName,
        unit,
        quantity: quantityParsed.ok ? quantityParsed.value : 0,
        unitPrice: unitPriceParsed.ok ? unitPriceParsed.value : 0,
      }
      if (specification) row.specification = specification
      if (remark) row.remark = remark
      payload.push(row)
    }
  })

  let totalError = ''
  if (totalCents > 999_999_999) totalError = '整单采购金额不能超过 ¥9,999,999.99'
  const valid =
    !countError && !totalError && rowErrors.every((errors) => Object.keys(errors).length === 0)

  return {
    valid,
    rowErrors,
    rowAmounts,
    totalAmount: totalCents / 100,
    totalError,
    countError,
    payload,
  }
}

export function buildApplicationPayload(
  type: ApplicationType,
  values: FormValues,
  state: ApplicationItemsState,
  today = todayLocalDate(),
): ApplicationPayload {
  switch (type) {
    case 'leave': {
      const payload: CreateLeaveApplicationPayload = {
        leaveType: String(values.leaveType ?? 'ANNUAL'),
        startDate: String(values.startDate ?? ''),
        endDate: String(values.endDate ?? ''),
        startPeriod: String(values.startPeriod ?? 'AM'),
        endPeriod: String(values.endPeriod ?? 'PM'),
        reason: String(values.reason ?? '').trim(),
      }
      const contactPhone = String(values.contactPhone ?? '').trim()
      if (contactPhone) payload.contactPhone = contactPhone
      const handoverRemark = String(values.handoverRemark ?? '').trim()
      if (handoverRemark) payload.handoverRemark = handoverRemark
      return payload
    }
    case 'expense': {
      const title = String(values.title ?? '').trim()
      const remark = String(values.remark ?? '').trim()
      const payload: CreateExpenseApplicationPayload = {
        title,
        items: validateExpenseItems(state.expenseItems, today).payload,
      }
      if (remark) payload.remark = remark
      return payload
    }
    case 'purchase': {
      const title = String(values.title ?? '').trim()
      const remark = String(values.remark ?? '').trim()
      const payload: CreatePurchaseApplicationPayload = {
        title,
        items: validatePurchaseItems(state.purchaseItems).payload,
      }
      if (remark) payload.remark = remark
      return payload
    }
    case 'seal': {
      const payload: CreateSealApplicationPayload = {
        title: String(values.title ?? '').trim(),
        sealType: String(values.sealType ?? 'CONTRACT'),
        documentName: String(values.documentName ?? '').trim(),
        copies: Number(values.copies ?? 1),
        useDate: String(values.useDate ?? ''),
      }
      const rawAmount = values.contractAmount
      if (!isBlank(rawAmount)) {
        const parsed = typeof rawAmount === 'number' ? rawAmount : Number(String(rawAmount).trim())
        if (Number.isFinite(parsed) && parsed >= 0) payload.contractAmount = parsed
      }
      const counterparty = String(values.counterparty ?? '').trim()
      if (counterparty) payload.counterparty = counterparty
      const remark = String(values.remark ?? '').trim()
      if (remark) payload.remark = remark
      return payload
    }
  }
}

function findField(schema: FormSchema, key: string): FormFieldSchema | undefined {
  return schema.fields.find((field) => field.key === key)
}

function fieldRow(
  schema: FormSchema,
  values: FormValues,
  key: string,
  label?: string,
  formatter?: (value: string) => string,
): ReviewRow {
  const field = findField(schema, key)
  if (!field) return { label: label ?? key, value: '—' }
  const display = getFieldDisplayValue(field, values[key])
  return { label: label ?? field.label, value: formatter ? formatter(display) : display }
}

export interface ReviewRow {
  label: string
  value: string
}

export interface ReviewItem {
  title: string
  caption?: string
  value: string
}

export interface ReviewSection {
  key: string
  title: string
  stepIndex: number
  rows?: ReviewRow[]
  items?: ReviewItem[]
  footnote?: string
}

export function buildReviewSections(
  type: ApplicationType,
  schema: FormSchema,
  values: FormValues,
  state: ApplicationItemsState,
  today = todayLocalDate(),
): ReviewSection[] {
  if (type === 'leave') {
    const days = calculateLeaveWorkingDays(values)
    const handoverField = findField(schema, 'handoverRemark')
    const scheduleRows: ReviewRow[] = [
      fieldRow(schema, values, 'leaveType'),
      {
        label: '开始时间',
        value: `${String(values.startDate || '—')} ${labelForOptions(LEAVE_PERIOD_OPTIONS, values.startPeriod)}`,
      },
      {
        label: '结束时间',
        value: `${String(values.endDate || '—')} ${labelForOptions(LEAVE_PERIOD_OPTIONS, values.endPeriod)}`,
      },
      { label: '预计工作日', value: days === null ? '—' : `${days} 天` },
    ]
    const detailRows: ReviewRow[] = [
      fieldRow(schema, values, 'reason'),
      fieldRow(schema, values, 'contactPhone'),
    ]
    if (handoverField && isFieldVisible(handoverField, values)) {
      detailRows.push(fieldRow(schema, values, 'handoverRemark'))
    }
    return [
      { key: 'schedule', title: '请假安排', stepIndex: 1, rows: scheduleRows },
      { key: 'detail', title: '情况说明', stepIndex: 2, rows: detailRows },
    ]
  }

  if (type === 'expense') {
    const validation = validateExpenseItems(state.expenseItems, today)
    return [
      {
        key: 'main',
        title: '报销信息',
        stepIndex: 1,
        rows: [fieldRow(schema, values, 'title'), fieldRow(schema, values, 'remark')],
      },
      {
        key: 'items',
        title: '费用明细',
        stepIndex: 2,
        items: state.expenseItems.map((item, index) => {
          const amount = Number(item.amount)
          const parsed = Number.isFinite(amount) && item.amount.trim() !== '' ? amount : null
          return {
            title: `${index + 1}. ${item.description.trim() || '未填写费用说明'}`,
            caption: `${item.expenseDate || '未选日期'} · ${labelForOptions(EXPENSE_CATEGORY_OPTIONS, item.category) || '未选类别'}${item.remark.trim() ? ` · ${item.remark.trim()}` : ''}`,
            value: parsed === null ? '待完善' : formatCurrency(parsed),
          }
        }),
        footnote: `合计 ${formatCurrency(validation.totalAmount)}（最终以服务端按明细汇总为准）`,
      },
    ]
  }

  if (type === 'purchase') {
    const validation = validatePurchaseItems(state.purchaseItems)
    return [
      {
        key: 'main',
        title: '采购信息',
        stepIndex: 1,
        rows: [fieldRow(schema, values, 'title'), fieldRow(schema, values, 'remark')],
      },
      {
        key: 'items',
        title: '采购明细',
        stepIndex: 2,
        items: state.purchaseItems.map((item, index) => ({
          title: `${index + 1}. ${item.itemName.trim() || '未填写物品名称'}`,
          caption: `${item.quantity || '—'} ${item.unit.trim() || '单位'} × ${item.unitPrice || '—'} 元${item.specification.trim() ? ` · ${item.specification.trim()}` : ''}`,
          value: validation.rowAmounts[index] ? formatCurrency(validation.rowAmounts[index]) : '待完善',
        })),
        footnote: `合计 ${formatCurrency(validation.totalAmount)}（最终以服务端按明细汇总为准）`,
      },
    ]
  }

  const detailRows: ReviewRow[] = []
  const amountField = findField(schema, 'contractAmount')
  const counterpartyField = findField(schema, 'counterparty')
  if (amountField && isFieldVisible(amountField, values)) {
    const rawAmount = values.contractAmount
    if (isBlank(rawAmount)) {
      detailRows.push({ label: '涉及合同金额', value: '未填写（按 ¥0.00 处理）' })
    } else {
      const parsed = Number(String(rawAmount).trim())
      detailRows.push({
        label: '涉及合同金额',
        value: Number.isFinite(parsed) ? formatCurrency(parsed) : String(rawAmount),
      })
    }
  }
  if (counterpartyField && isFieldVisible(counterpartyField, values)) {
    detailRows.push(fieldRow(schema, values, 'counterparty'))
  }
  detailRows.push(fieldRow(schema, values, 'remark'))

  return [
    {
      key: 'main',
      title: '用印信息',
      stepIndex: 1,
      rows: [
        fieldRow(schema, values, 'title'),
        fieldRow(schema, values, 'sealType'),
        fieldRow(schema, values, 'documentName'),
        fieldRow(schema, values, 'copies', '用印份数', (value) => (value === '—' ? value : `${value} 份`)),
        fieldRow(schema, values, 'useDate'),
      ],
    },
    {
      key: 'detail',
      title: '金额与补充',
      stepIndex: 2,
      rows: detailRows,
    },
  ]
}

export interface ApprovalRouteStep {
  key: string
  label: string
  conditional?: boolean
}

export interface ApprovalRoutePreview {
  steps: ApprovalRouteStep[]
  note: string
}

export function previewApprovalRoute(
  type: ApplicationType,
  values: FormValues,
  state: ApplicationItemsState,
  today = todayLocalDate(),
): ApprovalRoutePreview {
  if (type === 'leave') {
    const days = calculateLeaveWorkingDays(values)
    const needGm = days !== null && days > 3
    const steps: ApprovalRouteStep[] = [
      { key: 'submit', label: '提交申请' },
      { key: 'dept', label: '部门负责人审批' },
    ]
    if (needGm) steps.push({ key: 'gm', label: '总经理审批', conditional: true })
    steps.push({ key: 'end', label: '流程结束' })
    return {
      steps,
      note:
        days === null
          ? '填写起止日期与时段后判断是否追加总经理审批（超过 3 天）。'
          : `预计 ${days} 个工作日，${needGm ? '超过 3 天，将追加总经理审批' : '3 天及以内，由部门负责人审批后完成'}。`,
    }
  }

  if (type === 'expense') {
    const { totalAmount } = validateExpenseItems(state.expenseItems, today)
    const needFinance = totalAmount > 5000
    const steps: ApprovalRouteStep[] = [
      { key: 'submit', label: '提交申请' },
      { key: 'dept', label: '部门负责人审批' },
    ]
    if (needFinance) steps.push({ key: 'finance', label: '财务会签', conditional: true })
    steps.push({ key: 'end', label: '流程结束' })
    return {
      steps,
      note: `当前合计 ${formatCurrency(totalAmount)}，${needFinance ? '超过 5000 元将追加财务会签' : '5000 元及以下仅需部门负责人审批'}。`,
    }
  }

  if (type === 'purchase') {
    const { totalAmount } = validatePurchaseItems(state.purchaseItems)
    const needGm = totalAmount > 50000
    const steps: ApprovalRouteStep[] = [
      { key: 'submit', label: '提交申请' },
      { key: 'dept', label: '部门负责人审批' },
      { key: 'finance', label: '财务会签（全部同意）' },
    ]
    if (needGm) steps.push({ key: 'gm', label: '总经理审批', conditional: true })
    steps.push({ key: 'end', label: '流程结束' })
    return {
      steps,
      note: `当前合计 ${formatCurrency(totalAmount)}，${needGm ? '超过 50000 元将追加总经理审批' : '50000 元及以下经财务会签后完成'}。`,
    }
  }

  const rawAmount = values.contractAmount
  let contractAmount = 0
  if (!isBlank(rawAmount)) {
    const parsed = typeof rawAmount === 'number' ? rawAmount : Number(String(rawAmount).trim())
    if (Number.isFinite(parsed) && parsed >= 0) contractAmount = parsed
  }
  const needGm = contractAmount > 50000
  const steps: ApprovalRouteStep[] = [
    { key: 'submit', label: '提交申请' },
    { key: 'dept', label: '部门负责人审批' },
    { key: 'finance', label: '财务会签（全部同意）' },
  ]
  if (needGm) steps.push({ key: 'gm', label: '总经理审批', conditional: true })
  steps.push({ key: 'end', label: '流程结束' })
  return {
    steps,
    note: `当前合同金额 ${formatCurrency(contractAmount)}，${needGm ? '超过 50000 元将追加总经理审批' : '50000 元及以下经财务会签后完成'}。`,
  }
}

export interface ApplicationMetric {
  label: string
  value: string
  hint: string
}

export function getApplicationMetric(
  type: ApplicationType,
  values: FormValues,
  state: ApplicationItemsState,
  today = todayLocalDate(),
): ApplicationMetric {
  if (type === 'leave') {
    const days = calculateLeaveWorkingDays(values)
    return {
      label: '预计工作日',
      value: days === null ? '—' : `${days} 天`,
      hint: days === null ? '填写起止日期与时段后计算' : '按周一至周五工作日折算，最终以服务端为准',
    }
  }
  if (type === 'expense') {
    const { totalAmount } = validateExpenseItems(state.expenseItems, today)
    return {
      label: '费用合计',
      value: formatCurrency(totalAmount),
      hint: `${state.expenseItems.length} 条费用明细`,
    }
  }
  if (type === 'purchase') {
    const { totalAmount } = validatePurchaseItems(state.purchaseItems)
    return {
      label: '采购合计',
      value: formatCurrency(totalAmount),
      hint: `${state.purchaseItems.length} 条采购明细`,
    }
  }
  const rawAmount = values.contractAmount
  let contractAmount = 0
  if (!isBlank(rawAmount)) {
    const parsed = typeof rawAmount === 'number' ? rawAmount : Number(String(rawAmount).trim())
    if (Number.isFinite(parsed) && parsed >= 0) contractAmount = parsed
  }
  return {
    label: '合同金额',
    value: formatCurrency(contractAmount),
    hint: `${labelForOptions(SEAL_TYPE_OPTIONS, values.sealType) || '合同章'} · ${String(values.copies ?? 1)} 份`,
  }
}

export function countVisibleSchemaFields(schema: FormSchema, values: FormValues): number {
  return getVisibleFields(schema.fields, values).length
}