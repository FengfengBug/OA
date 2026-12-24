import { describe, expect, it } from 'vitest'
import { FORM_SCHEMA_SAMPLES } from '../samples'
import { parseFormSchema, parseFormSchemaText, validateAndNormalizeFormSchema } from '../schema'
import { createInitialValues, collectVisiblePayload, mergeExternalValues } from '../values'
import { evaluateVisibleWhen, getVisibleFields, isFieldVisible } from '../visibility'
import { validateFieldValue, validateForm } from '../validation'
import type { FormFieldSchema, FormSchema, FormValues } from '../types'

function schemaError(input: unknown): string {
  try {
    validateAndNormalizeFormSchema(input)
    return ''
  } catch (error) {
    return error instanceof Error ? error.message : String(error)
  }
}

function sampleSchema(id: string): FormSchema {
  const sample = FORM_SCHEMA_SAMPLES.find((item) => item.id === id)
  if (!sample) throw new Error(`未找到示例: ${id}`)
  return sample.schema
}

function visibleKeys(schema: FormSchema, values: FormValues): string[] {
  return getVisibleFields(schema.fields, values).map((field) => field.key)
}

function fieldOf(schema: FormSchema, key: string): FormFieldSchema {
  const field = schema.fields.find((item) => item.key === key)
  if (!field) throw new Error(`未找到字段: ${key}`)
  return field
}

describe('动态表单 schema 校验与规范化', () => {
  it('补齐默认值、裁剪文本并保持规范化结构', () => {
    const schema = validateAndNormalizeFormSchema({
      columns: 2,
      fields: [
        { key: 'content', label: '内容', type: 'textarea' },
        {
          key: 'intro',
          label: '简介',
          type: 'text',
          required: true,
          placeholder: ' 请输入 ',
          validation: { minLength: 2, maxLength: 10 },
          defaultValue: '你好',
        },
        { key: 'count', label: '数量', type: 'number', defaultValue: 3, validation: { min: 1, max: 5 } },
        {
          key: 'tags',
          label: '标签',
          type: 'select',
          options: [
            { label: '一', value: 'one' },
            { label: '二', value: 2 },
          ],
          defaultValue: 2,
        },
        { key: 'flag', label: '开关', type: 'switch', defaultValue: true },
        { key: 'birth', label: '日期', type: 'date', defaultValue: '2026-02-28' },
        { key: 'meet', label: '时间', type: 'datetime', defaultValue: '2026-12-24T09:30' },
      ],
      schemaVersion: 1,
      title: ' 测试表单 ',
      description: '   ',
      submitLabel: ' 保存 ',
    })

    expect(schema).toMatchObject({
      schemaVersion: 1,
      title: '测试表单',
      columns: 2,
      submitLabel: '保存',
    })
    expect(schema.description).toBeUndefined()
    expect(schema.fields[0]).toEqual({
      key: 'content',
      label: '内容',
      type: 'textarea',
      required: false,
      span: 2,
    })
    expect(schema.fields[1]).toMatchObject({
      span: 1,
      required: true,
      placeholder: '请输入',
      validation: { minLength: 2, maxLength: 10 },
      defaultValue: '你好',
    })
    expect(schema.fields[2]).toMatchObject({ validation: { min: 1, max: 5 }, defaultValue: 3 })
    expect(schema.fields[3]).toMatchObject({ defaultValue: 2 })
    expect(schema.fields[4]).toMatchObject({ defaultValue: true })
    expect(schema.fields[5]).toMatchObject({ defaultValue: '2026-02-28' })
    expect(schema.fields[6]).toMatchObject({ defaultValue: '2026-12-24T09:30' })

    const single = validateAndNormalizeFormSchema({
      schemaVersion: 1,
      fields: [
        { key: 'a', label: 'A', type: 'textarea' },
        { key: 'b', label: 'B', type: 'text' },
      ],
    })
    expect(single.columns).toBe(1)
    expect(single.submitLabel).toBe('提交')
    expect(single.fields.map((field) => field.span)).toEqual([1, 1])
  })

  it('内置示例均可通过严格校验且已经是规范化结构', () => {
    for (const sample of FORM_SCHEMA_SAMPLES) {
      const result = parseFormSchema(sample.schema)
      expect(result.ok, sample.name).toBe(true)
      if (result.ok) {
        expect(result.schema).toEqual(sample.schema)
      }
    }
  })

  it('拒绝非法根节点、字段、选项、校验与默认值', () => {
    const cases: Array<[string, unknown, string]> = [
      ['根节点非对象', [], '根节点必须为 JSON 对象'],
      ['版本不支持', { schemaVersion: 2, fields: [{ key: 'a', label: 'A', type: 'text' }] }, 'schemaVersion 仅支持 1'],
      ['版本缺失', { fields: [{ key: 'a', label: 'A', type: 'text' }] }, 'schemaVersion 不能为空'],
      ['fields 为空', { schemaVersion: 1, fields: [] }, 'fields 数量必须在 1~60 之间'],
      [
        '未知根属性',
        { schemaVersion: 1, fields: [{ key: 'a', label: 'A', type: 'text' }], extra: 1 },
        '不支持的属性: extra',
      ],
      [
        '单列 span=2',
        { schemaVersion: 1, fields: [{ key: 'a', label: 'A', type: 'text', span: 2 }] },
        'span 在单列布局下只能为 1',
      ],
      [
        '字段 key 重复',
        {
          schemaVersion: 1,
          fields: [
            { key: 'a', label: 'A', type: 'text' },
            { key: 'a', label: 'B', type: 'text' },
          ],
        },
        '字段 key 重复: a',
      ],
      [
        '未知字段类型',
        { schemaVersion: 1, fields: [{ key: 'a', label: 'A', type: 'file' }] },
        'type 不支持: file',
      ],
      [
        'select 缺少 options',
        { schemaVersion: 1, fields: [{ key: 'a', label: 'A', type: 'select' }] },
        'options 不能为空',
      ],
      [
        'text 不允许 options',
        {
          schemaVersion: 1,
          fields: [{ key: 'a', label: 'A', type: 'text', options: [{ label: '甲', value: 'x' }] }],
        },
        'options 仅 select/radio/checkbox 支持',
      ],
      [
        '选项值重复',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'select',
              options: [
                { label: '甲', value: 1 },
                { label: '乙', value: 1.0 },
              ],
            },
          ],
        },
        '存在重复选项值',
      ],
      [
        '非法正则',
        {
          schemaVersion: 1,
          fields: [{ key: 'a', label: 'A', type: 'text', validation: { pattern: '[' } }],
        },
        '不是合法的正则表达式',
      ],
      [
        'minLength 大于 maxLength',
        {
          schemaVersion: 1,
          fields: [{ key: 'a', label: 'A', type: 'text', validation: { minLength: 5, maxLength: 3 } }],
        },
        'minLength 不能大于 maxLength',
      ],
      [
        'minSelected 超过选项数量',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'checkbox',
              options: [{ label: '甲', value: 'x' }],
              validation: { minSelected: 2 },
            },
          ],
        },
        'minSelected 不能超过选项数量 1',
      ],
      [
        '默认值不在选项范围',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'select',
              options: [{ label: '甲', value: 'x' }],
              defaultValue: 'y',
            },
          ],
        },
        '不在字段选项范围内: y',
      ],
      [
        '默认日期不合法',
        {
          schemaVersion: 1,
          fields: [{ key: 'a', label: 'A', type: 'date', defaultValue: '2026-02-30' }],
        },
        '必须为 yyyy-MM-dd 格式的合法日期',
      ],
      [
        '默认文本不匹配正则',
        {
          schemaVersion: 1,
          fields: [
            { key: 'a', label: 'A', type: 'text', validation: { pattern: '\\d+' }, defaultValue: 'abc' },
          ],
        },
        '不匹配 pattern 约束',
      ],
      [
        '条件依赖自身',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'text',
              visibleWhen: { field: 'a', operator: 'notEmpty' },
            },
          ],
        },
        '不能依赖字段自身: a',
      ],
      [
        '引用不存在字段',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'text',
              visibleWhen: { field: 'missing', operator: 'notEmpty' },
            },
          ],
        },
        '引用了不存在的字段: missing',
      ],
      [
        '条件组嵌套',
        {
          schemaVersion: 1,
          fields: [
            { key: 'a', label: 'A', type: 'text' },
            {
              key: 'b',
              label: 'B',
              type: 'text',
              visibleWhen: {
                logic: 'all',
                conditions: [{ logic: 'any', conditions: [{ field: 'a', operator: 'notEmpty' }] }],
              },
            },
          ],
        },
        '条件组仅支持单层规则，不支持嵌套',
      ],
      [
        '操作符与字段类型不兼容',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'select',
              options: [{ label: '甲', value: 'x' }],
            },
            {
              key: 'b',
              label: 'B',
              type: 'text',
              visibleWhen: { field: 'a', operator: 'gt', value: 1 },
            },
          ],
        },
        'operator gt 不适用于 select 字段 a',
      ],
      [
        '条件值与字段选项不匹配',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'select',
              options: [{ label: '甲', value: 'x' }],
            },
            {
              key: 'b',
              label: 'B',
              type: 'text',
              visibleWhen: { field: 'a', operator: 'eq', value: 'y' },
            },
          ],
        },
        '不在字段选项范围内: y',
      ],
      [
        'visibleWhen 循环依赖',
        {
          schemaVersion: 1,
          fields: [
            {
              key: 'a',
              label: 'A',
              type: 'switch',
              visibleWhen: { field: 'b', operator: 'eq', value: true },
            },
            {
              key: 'b',
              label: 'B',
              type: 'switch',
              visibleWhen: { field: 'a', operator: 'eq', value: true },
            },
          ],
        },
        '循环: a -> b -> a',
      ],
      [
        '超过 64KB',
        { schemaVersion: 1, fields: [{ key: 'a', label: 'x'.repeat(66000), type: 'text' }] },
        'JSON 大小不能超过 65536 字节',
      ],
    ]

    for (const [name, input, expected] of cases) {
      expect(schemaError(input), name).toContain(expected)
    }
    // key 格式非法应命中 key 规则，而不是其它错误
    expect(
      schemaError({
        schemaVersion: 1,
        fields: [{ key: '1abc', label: 'A', type: 'text' }],
      }),
    ).toContain('必须以字母开头')
  })

  it('parseFormSchemaText 报告语法错误与空内容', () => {
    const empty = parseFormSchemaText('   ')
    expect(empty.ok).toBe(false)
    if (!empty.ok) expect(empty.errors[0]).toBe('表单定义 JSON 不能为空')

    const syntax = parseFormSchemaText('{"schemaVersion":1,')
    expect(syntax.ok).toBe(false)
    if (!syntax.ok) expect(syntax.errors[0]).toContain('JSON 语法错误')

    const valid = parseFormSchemaText(
      JSON.stringify({
        schemaVersion: 1,
        fields: [{ key: 'name', label: '姓名', type: 'text' }],
      }),
    )
    expect(valid.ok).toBe(true)
  })
})

describe('visibleWhen 条件求值', () => {
  it('请假示例的默认值、条件切换与组合条件', () => {
    const schema = sampleSchema('leave')
    const values = createInitialValues(schema)

    expect(visibleKeys(schema, values)).toEqual([
      'leaveType',
      'days',
      'startDate',
      'leaveReason',
      'notifyChannels',
      'contactMode',
    ])

    values.leaveType = 'sick'
    values.days = '4'
    expect(visibleKeys(schema, values)).toEqual([
      'leaveType',
      'days',
      'startDate',
      'returnTime',
      'leaveReason',
      'medicalNote',
      'handover',
      'urgent',
      'notifyChannels',
      'contactMode',
    ])

    values.leaveType = 'personal'
    const personalKeys = visibleKeys(schema, values)
    expect(personalKeys).not.toContain('medicalNote')
    expect(personalKeys).not.toContain('handover')
    expect(personalKeys).toContain('urgent')
    expect(personalKeys).toContain('returnTime')

    values.days = '2'
    const twoDaysKeys = visibleKeys(schema, values)
    expect(twoDaysKeys).toContain('returnTime')
    expect(twoDaysKeys).not.toContain('urgent')
    expect(twoDaysKeys).not.toContain('handover')

    values.days = '1'
    expect(visibleKeys(schema, values)).not.toContain('returnTime')
  })

  it('直接求值运算符并验证边界条件', () => {
    const values = {
      kind: '' as string | number,
      tags: [] as string[],
      flag: false,
      email: '',
      date: '',
      score: '',
    }

    expect(
      evaluateVisibleWhen({ field: 'kind', operator: 'eq', value: 2 }, values),
    ).toBe(false)
    values.kind = 2
    expect(evaluateVisibleWhen({ field: 'kind', operator: 'eq', value: 2 }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'kind', operator: 'ne', value: 'a' }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'kind', operator: 'in', value: ['a', 2] }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'kind', operator: 'notIn', value: ['a'] }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'kind', operator: 'notIn', value: [2] }, values)).toBe(false)

    expect(evaluateVisibleWhen({ field: 'tags', operator: 'empty' }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'tags', operator: 'contains', value: 'x' }, values)).toBe(false)
    values.tags = ['x', 'y']
    expect(evaluateVisibleWhen({ field: 'tags', operator: 'contains', value: 'x' }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'tags', operator: 'empty' }, values)).toBe(false)
    expect(evaluateVisibleWhen({ field: 'tags', operator: 'notEmpty' }, values)).toBe(true)

    expect(evaluateVisibleWhen({ field: 'email', operator: 'contains', value: '@' }, values)).toBe(false)
    values.email = 'a@b.com'
    expect(evaluateVisibleWhen({ field: 'email', operator: 'contains', value: '@' }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'email', operator: 'notEmpty' }, values)).toBe(true)

    expect(evaluateVisibleWhen({ field: 'date', operator: 'gte', value: '2026-12-01' }, values)).toBe(false)
    values.date = '2026-12-24'
    expect(evaluateVisibleWhen({ field: 'date', operator: 'gte', value: '2026-12-01' }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'date', operator: 'lt', value: '2026-12-31' }, values)).toBe(true)

    // 数字字段在编辑期间可能是字符串，仍应与数字条件值比较
    values.score = '10'
    expect(evaluateVisibleWhen({ field: 'score', operator: 'lte', value: 10 }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'score', operator: 'gt', value: 10 }, values)).toBe(false)
    values.score = '12.5'
    expect(evaluateVisibleWhen({ field: 'score', operator: 'gt', value: 10 }, values)).toBe(true)
    values.score = ''
    expect(evaluateVisibleWhen({ field: 'score', operator: 'lte', value: 10 }, values)).toBe(false)

    expect(evaluateVisibleWhen({ field: 'flag', operator: 'eq', value: true }, values)).toBe(false)
    values.flag = true
    expect(evaluateVisibleWhen({ field: 'flag', operator: 'eq', value: true }, values)).toBe(true)
    expect(evaluateVisibleWhen({ field: 'flag', operator: 'ne', value: false }, values)).toBe(true)

    const anyGroup = {
      logic: 'any' as const,
      conditions: [
        { field: 'tags', operator: 'contains' as const, value: 'y' },
        { field: 'date', operator: 'empty' as const },
      ],
    }
    expect(evaluateVisibleWhen(anyGroup, values)).toBe(true)
    values.tags = ['x']
    expect(evaluateVisibleWhen(anyGroup, values)).toBe(false)
    values.tags = ['y']
    expect(evaluateVisibleWhen(anyGroup, values)).toBe(true)

    const field = fieldOf(schemaWithVisibility(), 'conditional')
    values.date = ''
    expect(isFieldVisible(field, values)).toBe(true)
    values.date = '2026-12-24'
    expect(isFieldVisible(field, values)).toBe(false)
  })
})

function schemaWithVisibility(): FormSchema {
  return validateAndNormalizeFormSchema({
    schemaVersion: 1,
    fields: [
      { key: 'date', label: '日期', type: 'date' },
      {
        key: 'conditional',
        label: '条件字段',
        type: 'text',
        visibleWhen: { field: 'date', operator: 'empty' },
      },
    ],
  })
}

describe('动态表单运行时校验与 payload', () => {
  it('隐藏字段不参与必填校验且不进入 payload', () => {
    const schema = sampleSchema('leave')
    const values = createInitialValues(schema)

    const initialErrors = validateForm(schema, values)
    expect(initialErrors.days).toBe('请填写请假天数')
    expect(initialErrors.startDate).toBe('请填写开始日期')
    expect(initialErrors.leaveReason).toBe('请填写请假事由')
    expect(initialErrors.medicalNote).toBeUndefined()
    expect(initialErrors.handover).toBeUndefined()
    expect(initialErrors.notifyChannels).toBeUndefined()

    values.days = '4'
    values.startDate = '2026-12-24'
    values.leaveReason = '家中有事需要回老家处理'
    const annualErrors = validateForm(schema, values)
    expect(annualErrors.days).toBeUndefined()
    expect(annualErrors.handover).toBe('请填写工作交接事项')
    expect(annualErrors.medicalNote).toBeUndefined()

    const annualPayload = collectVisiblePayload(schema, values)
    expect(annualPayload.days).toBe(4)
    expect(annualPayload).not.toHaveProperty('medicalNote')
    expect(annualPayload).toHaveProperty('returnTime', '')
    expect(annualPayload).toHaveProperty('urgent', false)
    expect(annualPayload).toEqual({
      leaveType: 'annual',
      days: 4,
      startDate: '2026-12-24',
      returnTime: '',
      leaveReason: '家中有事需要回老家处理',
      handover: '',
      urgent: false,
      notifyChannels: ['im'],
      contactMode: 'instant',
    })

    values.handover = '交接给张三'
    expect(validateForm(schema, values)).toEqual({})

    values.leaveType = 'sick'
    const sickErrors = validateForm(schema, values)
    expect(sickErrors.medicalNote).toBe('请填写病假证明说明')
    values.medicalNote = '已预约周三就诊'
    expect(validateForm(schema, values)).toEqual({})
    const sickPayload = collectVisiblePayload(schema, values)
    expect(sickPayload.medicalNote).toBe('已预约周三就诊')
    expect(sickPayload.handover).toBe('交接给张三')
  })

  it('校验必填、正则、数字范围、多选数量、日期时间与选项合法性', () => {
    const repair = sampleSchema('repair')
    const values = createInitialValues(repair)
    expect(validateForm(repair, values)).toMatchObject({
      deviceType: '请选择设备类型',
      phone: '请填写联系电话',
      description: '请填写故障描述',
      accept: '请开启确认已备份重要数据',
    })
    // 紧急程度默认 low，不显示 onSiteTime
    expect(validateForm(repair, values)).not.toHaveProperty('onSiteTime')

    values.deviceType = 'laptop'
    values.phone = '23800138000'
    values.description = '屏幕闪烁并伴随间歇性黑屏，重插电源线无效'
    values.accept = true
    values.issueLevel = 'high'
    values.onSiteTime = '2026-12-24T14:30'
    expect(validateForm(repair, values)).toEqual({
      phone: '请输入正确的 11 位手机号',
    })
    values.phone = '13800138000'
    expect(validateForm(repair, values)).toEqual({})

    values.onSiteTime = '2026-12-24T25:00'
    expect(validateForm(repair, values)).toEqual({
      onSiteTime: '请输入合法的日期时间',
    })
    values.onSiteTime = ''
    expect(validateForm(repair, values)).toEqual({
      onSiteTime: '请填写期望上门时间',
    })

    const leave = sampleSchema('leave')
    const leaveValues = createInitialValues(leave)
    leaveValues.leaveType = 'annual'
    leaveValues.startDate = '2026-02-30'
    leaveValues.leaveReason = '短'
    leaveValues.days = 'abc'
    leaveValues.notifyChannels = []
    const errors = validateForm(leave, leaveValues)
    expect(errors.startDate).toBe('请输入合法的日期')
    expect(errors.leaveReason).toBe('至少输入 5 个字符')
    expect(errors.days).toBe('请输入合法数字')
    expect(errors.notifyChannels).toBe('请选择通知方式')

    leaveValues.days = '0.1'
    leaveValues.notifyChannels = ['im', 'email']
    leaveValues.leaveReason = '这是一段符合长度要求的请假事由'
    leaveValues.startDate = '2026-12-24'
    expect(validateForm(leave, leaveValues)).toEqual({ days: '不能小于 0.5' })

    leaveValues.handover = '交接给张三'
    leaveValues.days = '31'
    expect(validateForm(leave, leaveValues)).toEqual({ days: '不能大于 30' })

    leaveValues.days = '2'
    leaveValues.leaveReason = 'x'.repeat(301)
    expect(validateForm(leave, leaveValues)).toEqual({ leaveReason: '最多输入 300 个字符' })
  })

  it('字段级校验覆盖非法选项、多选上限与必填开关', () => {
    const leave = sampleSchema('leave')
    const notifyField = fieldOf(leave, 'notifyChannels')
    expect(validateFieldValue(notifyField, ['im', 'email', 'invalid'])).toBe('包含无效选项')
    const customCheckbox: FormFieldSchema = {
      key: 'tags',
      label: '标签',
      type: 'checkbox',
      required: false,
      span: 1,
      options: [
        { label: '甲', value: 'a' },
        { label: '乙', value: 2 },
        { label: '丙', value: 'c' },
      ],
      validation: { maxSelected: 2, message: '最多选择两个标签' },
    }
    expect(validateFieldValue(customCheckbox, ['a', 2])).toBeUndefined()
    expect(validateFieldValue(customCheckbox, ['a', 2, 'c'])).toBe('最多选择两个标签')

    const radioField = fieldOf(leave, 'contactMode')
    expect(validateFieldValue(radioField, 'invalid')).toBe('请选择有效的选项')
    expect(validateFieldValue(radioField, 'instant')).toBeUndefined()

    const selectField = fieldOf(leave, 'leaveType')
    expect(validateFieldValue(selectField, 'sick')).toBeUndefined()
    expect(validateFieldValue(selectField, 'unknown')).toBe('请选择有效的选项')
    expect(validateFieldValue(selectField, '')).toBe('请选择请假类型')

    const switchField = fieldOf(sampleSchema('repair'), 'accept')
    expect(validateFieldValue(switchField, false)).toBe('请开启确认已备份重要数据')
    expect(validateFieldValue(switchField, true)).toBeUndefined()
    expect(validateFieldValue(switchField, 'yes' as never)).toBe('开关值不合法')

    const numberField: FormFieldSchema = {
      key: 'score',
      label: '分数',
      type: 'number',
      required: false,
      span: 1,
      validation: { min: 1, max: 10, message: '分数超出范围' },
    }
    expect(validateFieldValue(numberField, '')).toBeUndefined()
    expect(validateFieldValue(numberField, '5')).toBeUndefined()
    expect(validateFieldValue(numberField, '0')).toBe('分数超出范围')
    expect(validateFieldValue(numberField, 'NaN')).toBe('分数超出范围')

    const patternField: FormFieldSchema = {
      key: 'code',
      label: '编号',
      type: 'text',
      required: false,
      span: 1,
      validation: { pattern: '\\d{3}' },
    }
    expect(validateFieldValue(patternField, '123')).toBeUndefined()
    expect(validateFieldValue(patternField, '1234')).toBe('格式不正确')

    const datetimeField = fieldOf(sampleSchema('repair'), 'onSiteTime')
    expect(validateFieldValue(datetimeField, '2026-12-24T09:30')).toBeUndefined()
    expect(validateFieldValue(datetimeField, '2026-12-24T24:00')).toBe('请输入合法的日期时间')
    expect(validateFieldValue(datetimeField, '2026-02-29T09:30')).toBe('请输入合法的日期时间')
  })

  it('初始值复制默认数组，外部 setValues 只接受声明字段', () => {
    const schema = sampleSchema('leave')
    const initial = createInitialValues(schema)
    expect(initial.notifyChannels).toEqual(['im'])
    initial.notifyChannels = ['email']
    expect(schema.fields.find((field) => field.key === 'notifyChannels')?.defaultValue).toEqual(['im'])

    const merged = mergeExternalValues(schema, {
      leaveType: 'sick',
      days: '3',
      notifyChannels: ['email', 1, null],
      accept: true,
      unknownKey: 'ignored',
    })
    expect(merged.leaveType).toBe('sick')
    expect(merged.days).toBe('3')
    expect(merged.notifyChannels).toEqual(['email', 1])
    expect(merged).not.toHaveProperty('unknownKey')
    expect(merged).not.toHaveProperty('accept')
  })
})