import { describe, expect, it } from 'vitest'
import {
  APPLICATION_TYPE_DEFS,
  APPLICATION_TYPES,
  MAX_LINE_ITEMS,
  buildApplicationPayload,
  buildReviewSections,
  calculateLeaveWorkingDays,
  createExpenseItemDraft,
  createPurchaseItemDraft,
  formatCurrency,
  previewApprovalRoute,
  todayLocalDate,
  validateExpenseItems,
  validateLeaveSchedule,
  validatePurchaseItems,
  validateSealDetails,
} from '../application-forms'
import type { ApplicationItemsState } from '../application-forms'
import { validateAndNormalizeFormSchema } from '@/components/dynamic-form'
import { createApplicationIdempotencyKey } from '@/api/applications'

const TODAY = '2026-12-24'

function emptyItemsState(): ApplicationItemsState {
  return { expenseItems: [], purchaseItems: [] }
}

describe('application-forms 业务表单定义', () => {
  it('四类申请 schema 均通过规范化校验，步骤 fieldKeys 完整覆盖字段', () => {
    expect(APPLICATION_TYPES).toHaveLength(4)
    for (const definition of APPLICATION_TYPES) {
      const normalized = validateAndNormalizeFormSchema(definition.schema)
      expect(normalized.fields).toHaveLength(definition.schema.fields.length)
      expect(definition.steps).toHaveLength(3)
      expect(definition.steps[2]!.kind).toBe('review')
      const stepKeys = definition.steps.flatMap((step) => step.fieldKeys)
      expect(stepKeys.sort()).toEqual(definition.schema.fields.map((field) => field.key).sort())
    }
    expect(APPLICATION_TYPE_DEFS.leave.permission).toBe('business:leave:create')
    expect(APPLICATION_TYPE_DEFS.seal.schema.fields.find((field) => field.key === 'contractAmount')?.visibleWhen).toBeTruthy()
  })

  it('请假工作日估算与日期约束同后端口径一致', () => {
    expect(
      calculateLeaveWorkingDays({
        startDate: '2026-12-28',
        endDate: '2026-12-30',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toBe(3)
    expect(
      calculateLeaveWorkingDays({
        startDate: '2026-12-28',
        endDate: '2026-12-30',
        startPeriod: 'PM',
        endPeriod: 'AM',
      }),
    ).toBe(2)
    expect(
      calculateLeaveWorkingDays({
        startDate: '2026-12-28',
        endDate: '2026-12-28',
        startPeriod: 'PM',
        endPeriod: 'AM',
      }),
    ).toBe(0)
    expect(
      calculateLeaveWorkingDays({
        startDate: '2026-12-31',
        endDate: '2027-01-04',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toBeNull()

    expect(
      validateLeaveSchedule({
        startDate: '2026-12-30',
        endDate: '2026-12-28',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toContain('结束日期不能早于开始日期')
    expect(
      validateLeaveSchedule({
        startDate: '2026-12-31',
        endDate: '2027-01-04',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toContain('单次请假不得跨自然年')
    expect(
      validateLeaveSchedule({
        startDate: '2026-12-26',
        endDate: '2026-12-27',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toContain('所选日期内没有工作日，请调整请假日期')
    expect(
      validateLeaveSchedule({
        startDate: '2026-12-28',
        endDate: '2026-12-28',
        startPeriod: 'PM',
        endPeriod: 'AM',
      }),
    ).toContain('同一天请假时开始时段不能晚于结束时段')
    expect(
      validateLeaveSchedule({
        startDate: '2026-12-28',
        endDate: '2026-12-30',
        startPeriod: 'AM',
        endPeriod: 'PM',
      }),
    ).toEqual([])
  })

  it('用印日期校验拦截过去日期与非法年份', () => {
    expect(validateSealDetails({ useDate: '2026-12-23' }, TODAY)).toContain('用印日期不能早于提交当天')
    expect(validateSealDetails({ useDate: '2026-12-24' }, TODAY)).toEqual([])
    expect(validateSealDetails({ useDate: '2026-12-28' }, TODAY)).toEqual([])
    expect(validateSealDetails({ useDate: '1999-12-28' }, TODAY)).toContain(
      '用印日期年份必须在 2000~2100 之间',
    )
  })

  it('费用明细校验汇总金额、逐行报错并过滤脏行 payload', () => {
    const validItems = [
      { ...createExpenseItemDraft(TODAY), category: 'TRAVEL', description: '高铁票', amount: '0.1', remark: ' 已附票据 ' },
      { ...createExpenseItemDraft(TODAY), category: 'MEAL', description: '工作餐', amount: '0.2' },
    ]
    const valid = validateExpenseItems(validItems, TODAY)
    expect(valid.valid).toBe(true)
    expect(valid.totalAmount).toBe(0.3)
    expect(valid.payload).toEqual([
      { expenseDate: TODAY, category: 'TRAVEL', description: '高铁票', amount: 0.1, remark: '已附票据' },
      { expenseDate: TODAY, category: 'MEAL', description: '工作餐', amount: 0.2 },
    ])

    const invalidItems = [
      { ...createExpenseItemDraft(TODAY), expenseDate: '2026-12-25', category: 'BAD', description: '', amount: '0' },
      { ...createExpenseItemDraft(TODAY), category: 'TRAVEL', description: '超额', amount: '1000000.01' },
      { ...createExpenseItemDraft(TODAY), category: 'TRAVEL', description: '小数', amount: '12.345' },
    ]
    const invalid = validateExpenseItems(invalidItems, TODAY)
    expect(invalid.valid).toBe(false)
    expect(invalid.rowErrors[0]).toMatchObject({
      expenseDate: '费用发生日期不得晚于今天',
      category: '请选择有效的费用类别',
      description: '请填写费用说明',
      amount: '费用金额必须大于 0',
    })
    expect(invalid.rowErrors[1]!.amount).toBe('费用金额不能超过 ¥1,000,000.00')
    expect(invalid.rowErrors[2]!.amount).toBe('费用金额格式不正确（最多两位小数）')
    expect(invalid.payload).toEqual([])

    const tooMany = Array.from({ length: MAX_LINE_ITEMS + 1 }, () => createExpenseItemDraft(TODAY))
    expect(validateExpenseItems(tooMany, TODAY).countError).toBe('费用明细不能超过 50 条')
    expect(validateExpenseItems([], TODAY).countError).toBe('至少保留 1 条费用明细')

    const overTotal = Array.from({ length: 10 }, (_, index) => ({
      ...createExpenseItemDraft(TODAY),
      category: 'OTHER',
      description: `大额 ${index + 1}`,
      amount: '1000000',
    }))
    expect(validateExpenseItems(overTotal, TODAY).totalError).toBe('整单报销金额不能超过 ¥9,999,999.99')
  })

  it('采购明细校验数量单价、行金额、小数精度与整单上限', () => {
    const valid = validatePurchaseItems([
      {
        ...createPurchaseItemDraft(),
        itemName: ' 笔记本电脑 ',
        specification: ' 32G/1TB ',
        unit: ' 台 ',
        quantity: '2',
        unitPrice: '1999.50',
        remark: ' 研发用 ',
      },
    ])
    expect(valid.valid).toBe(true)
    expect(valid.totalAmount).toBe(3999)
    expect(valid.rowAmounts).toEqual([3999])
    expect(valid.payload).toEqual([
      {
        itemName: '笔记本电脑',
        specification: '32G/1TB',
        unit: '台',
        quantity: 2,
        unitPrice: 1999.5,
        remark: '研发用',
      },
    ])

    const precision = validatePurchaseItems([
      {
        ...createPurchaseItemDraft(),
        itemName: '精密件',
        unit: '件',
        quantity: '0.01',
        unitPrice: '0.01',
      },
    ])
    expect(precision.valid).toBe(false)
    expect(precision.rowErrors[0]!.unitPrice).toBe('数量 × 单价的结果最多保留两位小数')

    const tooLarge = validatePurchaseItems([
      {
        ...createPurchaseItemDraft(),
        itemName: '设备',
        unit: '台',
        quantity: '2',
        unitPrice: '600000',
      },
    ])
    expect(tooLarge.rowErrors[0]!.unitPrice).toBe('单行金额不能超过 ¥1,000,000.00')

    const invalid = validatePurchaseItems([
      {
        ...createPurchaseItemDraft(),
        itemName: '',
        unit: '',
        quantity: '0',
        unitPrice: '-1',
      },
    ])
    expect(invalid.rowErrors[0]).toMatchObject({
      itemName: '请填写物品名称',
      unit: '请填写计量单位',
      quantity: '采购数量必须大于 0',
      unitPrice: '采购单价格式不正确（最多两位小数）',
    })
    expect(validatePurchaseItems([]).countError).toBe('至少保留 1 条采购明细')
  })

  it('payload 构建会裁剪空白、省略空可选字段并保留有效数字类型', () => {
    const leavePayload = buildApplicationPayload(
      'leave',
      {
        leaveType: 'SICK',
        startDate: '2026-12-28',
        startPeriod: 'AM',
        endDate: '2026-12-29',
        endPeriod: 'PM',
        reason: '  复诊  ',
        contactPhone: ' 13800000000 ',
        handoverRemark: '  ',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(leavePayload).toEqual({
      leaveType: 'SICK',
      startDate: '2026-12-28',
      endDate: '2026-12-29',
      startPeriod: 'AM',
      endPeriod: 'PM',
      reason: '复诊',
      contactPhone: '13800000000',
    })

    const expenseState: ApplicationItemsState = {
      expenseItems: [
        {
          ...createExpenseItemDraft(TODAY),
          category: 'TRAVEL',
          description: '车票',
          amount: '88.8',
        },
      ],
      purchaseItems: [],
    }
    expect(buildApplicationPayload('expense', { title: ' 差旅 ', remark: '' }, expenseState, TODAY)).toEqual({
      title: '差旅',
      items: [{ expenseDate: TODAY, category: 'TRAVEL', description: '车票', amount: 88.8 }],
    })

    const purchaseState: ApplicationItemsState = {
      expenseItems: [],
      purchaseItems: [
        {
          ...createPurchaseItemDraft(),
          itemName: '显示器',
          unit: '台',
          quantity: '3',
          unitPrice: '1000',
        },
      ],
    }
    expect(
      buildApplicationPayload('purchase', { title: '采购显示器', remark: ' 季度预算 ' }, purchaseState, TODAY),
    ).toEqual({
      title: '采购显示器',
      remark: '季度预算',
      items: [{ itemName: '显示器', unit: '台', quantity: 3, unitPrice: 1000 }],
    })

    const sealPayload = buildApplicationPayload(
      'seal',
      {
        title: ' 合同用印 ',
        sealType: 'CONTRACT',
        documentName: '合同.pdf',
        copies: 2,
        useDate: '2026-12-28',
        contractAmount: '128000.5',
        counterparty: ' 某客户 ',
        remark: '',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(sealPayload).toEqual({
      title: '合同用印',
      sealType: 'CONTRACT',
      documentName: '合同.pdf',
      copies: 2,
      useDate: '2026-12-28',
      contractAmount: 128000.5,
      counterparty: '某客户',
    })
  })

  it('核对摘要按条件披露字段并展示费用与采购明细合计', () => {
    const leaveAnnual = buildReviewSections(
      'leave',
      APPLICATION_TYPE_DEFS.leave.schema,
      {
        leaveType: 'ANNUAL',
        startDate: '2026-12-28',
        startPeriod: 'AM',
        endDate: '2026-12-29',
        endPeriod: 'PM',
        reason: '休息',
        contactPhone: '',
        handoverRemark: '交接给张三',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(leaveAnnual[0]!.rows?.map((row) => row.label)).toContain('预计工作日')
    expect(leaveAnnual[1]!.rows?.map((row) => row.label)).toContain('工作交接说明')

    const leaveCompensatory = buildReviewSections(
      'leave',
      APPLICATION_TYPE_DEFS.leave.schema,
      {
        leaveType: 'COMPENSATORY',
        startDate: '2026-12-28',
        startPeriod: 'AM',
        endDate: '2026-12-29',
        endPeriod: 'PM',
        reason: '调休',
        contactPhone: '',
        handoverRemark: '不应展示',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(leaveCompensatory[1]!.rows?.map((row) => row.label)).not.toContain('工作交接说明')

    const expenseSections = buildReviewSections(
      'expense',
      APPLICATION_TYPE_DEFS.expense.schema,
      { title: '差旅报销', remark: '' },
      {
        expenseItems: [
          {
            ...createExpenseItemDraft(TODAY),
            category: 'TRAVEL',
            description: '高铁',
            amount: '520',
          },
        ],
        purchaseItems: [],
      },
      TODAY,
    )
    expect(expenseSections[1]!.footnote).toContain('¥520.00')
    expect(expenseSections[1]!.items?.[0]?.caption).toContain('差旅')

    const sealHr = buildReviewSections(
      'seal',
      APPLICATION_TYPE_DEFS.seal.schema,
      {
        title: '入职证明用印',
        sealType: 'HR',
        documentName: '证明.pdf',
        copies: 3,
        useDate: '2026-12-28',
        contractAmount: '50000',
        counterparty: '某公司',
        remark: '',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(sealHr[1]!.rows?.map((row) => row.label)).not.toContain('涉及合同金额')
    expect(sealHr[1]!.rows?.map((row) => row.label)).toContain('补充说明')

    const sealContract = buildReviewSections(
      'seal',
      APPLICATION_TYPE_DEFS.seal.schema,
      {
        title: '合同用印',
        sealType: 'CONTRACT',
        documentName: '合同.pdf',
        copies: 2,
        useDate: '2026-12-28',
        contractAmount: '80000',
        counterparty: '某公司',
        remark: '',
      },
      emptyItemsState(),
      TODAY,
    )
    expect(sealContract[1]!.rows?.map((row) => row.label)).toContain('涉及合同金额')
    expect(sealContract[1]!.rows?.find((row) => row.label === '涉及合同金额')?.value).toBe('¥80,000.00')
  })

  it('审批路径预览按天数/金额阈值动态追加审批节点', () => {
    const leaveShort = previewApprovalRoute(
      'leave',
      { startDate: '2026-12-28', endDate: '2026-12-29', startPeriod: 'AM', endPeriod: 'PM' },
      emptyItemsState(),
      TODAY,
    )
    expect(leaveShort.steps.map((step) => step.key)).toEqual(['submit', 'dept', 'end'])
    expect(leaveShort.note).toContain('2 个工作日')

    const leaveLong = previewApprovalRoute(
      'leave',
      { startDate: '2026-12-28', endDate: '2027-01-04', startPeriod: 'AM', endPeriod: 'PM' },
      emptyItemsState(),
      TODAY,
    )
    expect(leaveLong.steps.map((step) => step.key)).toEqual(['submit', 'dept', 'end'])

    const leaveFourDays = previewApprovalRoute(
      'leave',
      { startDate: '2026-12-28', endDate: '2026-12-31', startPeriod: 'AM', endPeriod: 'PM' },
      emptyItemsState(),
      TODAY,
    )
    expect(leaveFourDays.steps.map((step) => step.key)).toEqual(['submit', 'dept', 'gm', 'end'])
    expect(leaveFourDays.steps[2]?.conditional).toBe(true)

    const expenseHigh = previewApprovalRoute(
      'expense',
      {},
      {
        expenseItems: [
          {
            ...createExpenseItemDraft(TODAY),
            category: 'TRAVEL',
            description: '大额',
            amount: '5000.01',
          },
        ],
        purchaseItems: [],
      },
      TODAY,
    )
    expect(expenseHigh.steps.map((step) => step.key)).toEqual(['submit', 'dept', 'finance', 'end'])

    const purchaseHigh = previewApprovalRoute(
      'purchase',
      {},
      {
        expenseItems: [],
        purchaseItems: [
          {
            ...createPurchaseItemDraft(),
            itemName: '服务器',
            unit: '台',
            quantity: '1',
            unitPrice: '50000.01',
          },
        ],
      },
      TODAY,
    )
    expect(purchaseHigh.steps.map((step) => step.key)).toEqual([
      'submit',
      'dept',
      'finance',
      'gm',
      'end',
    ])
    expect(purchaseHigh.note).toContain('¥50,000.01')

    const sealHigh = previewApprovalRoute(
      'seal',
      { contractAmount: '80000', sealType: 'CONTRACT' },
      emptyItemsState(),
      TODAY,
    )
    expect(sealHigh.steps.map((step) => step.key)).toEqual(['submit', 'dept', 'finance', 'gm', 'end'])
    expect(sealHigh.note).toContain('¥80,000.00')
  })

  it('格式化金额与幂等键符合接口约束', () => {
    expect(formatCurrency(0)).toBe('¥0.00')
    expect(formatCurrency(1234567.8)).toBe('¥1,234,567.80')
    expect(todayLocalDate(new Date(2026, 0, 5))).toBe('2026-01-05')
    const key = createApplicationIdempotencyKey('purchase')
    expect(key).toMatch(/^web-apply-purchase-[A-Za-z0-9-]+$/)
    expect(key.length).toBeLessThanOrEqual(64)
    expect(createApplicationIdempotencyKey('seal')).not.toBe(createApplicationIdempotencyKey('seal'))
  })
})