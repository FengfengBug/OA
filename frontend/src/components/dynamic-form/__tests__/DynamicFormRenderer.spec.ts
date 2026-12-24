// @vitest-environment happy-dom
import { nextTick } from 'vue'
import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import DynamicFormRenderer from '../DynamicFormRenderer.vue'
import { FORM_SCHEMA_SAMPLES } from '../samples'
import { validateAndNormalizeFormSchema } from '../schema'
import type { FormFieldErrors, FormSchema, FormValues } from '../types'

interface RendererExpose {
  validate: () => boolean
  reset: () => void
  getValues: () => FormValues
  setValues: (input: Record<string, unknown>) => void
}

function sampleSchema(id: string): FormSchema {
  const sample = FORM_SCHEMA_SAMPLES.find((item) => item.id === id)
  if (!sample) throw new Error(`未找到示例: ${id}`)
  return sample.schema
}

function expose(wrapper: ReturnType<typeof mount>): RendererExpose {
  return wrapper.vm as unknown as RendererExpose
}

describe('DynamicFormRenderer', () => {
  it('根据 visibleWhen 动态显示字段并按条件联动校验与提交 payload', async () => {
    const schema = sampleSchema('leave')
    const wrapper = mount(DynamicFormRenderer, {
      props: { schema, showReset: true },
    })

    expect(wrapper.find('.df__header h3').text()).toBe('员工请假申请')
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="handover"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="urgent"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="returnTime"]').exists()).toBe(false)
    expect((wrapper.find('[data-field="leaveType"] select').element as HTMLSelectElement).value).toBe('0')

    // 切换为病假（选项索引 1）并填写 4 天：触发多个条件字段显示
    await wrapper.find('[data-field="leaveType"] select').setValue('1')
    await wrapper.find('[data-field="days"] input').setValue('4')
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="handover"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="urgent"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="returnTime"]').exists()).toBe(true)
    expect(wrapper.emitted('change')).toBeTruthy()

    // 直接提交：只校验当前可见字段，隐藏的未出现字段不产生错误
    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('submit')).toBeUndefined()
    expect(wrapper.emitted('invalid')).toHaveLength(1)
    const firstErrors = wrapper.emitted('invalid')![0]![0] as FormFieldErrors
    expect(firstErrors.startDate).toBe('请填写开始日期')
    expect(firstErrors.leaveReason).toBe('请填写请假事由')
    expect(firstErrors.medicalNote).toBe('请填写病假证明说明')
    expect(firstErrors.handover).toBe('请填写工作交接事项')
    expect(wrapper.find('[data-field="days"] .df-field__error').exists()).toBe(false)
    expect(wrapper.find('[data-field="startDate"] .df-field__error').text()).toBe('请填写开始日期')
    expect(wrapper.find('[data-field="medicalNote"] textarea').attributes('aria-invalid')).toBe('true')

    // 填写条件字段、开关、单选、多选
    await wrapper.find('[data-field="startDate"] input').setValue('2026-12-24')
    await wrapper.find('[data-field="leaveReason"] textarea').setValue('预约医院复诊，需要请假处理')
    await wrapper.find('[data-field="medicalNote"] textarea').setValue('已预约周三上午复诊并提交证明')
    await wrapper.find('[data-field="handover"] input').setValue('交接给李四并同步项目进度')
    await wrapper.find('[data-field="urgent"] input[role="switch"]').setValue(true)
    const notifyInputs = wrapper.findAll('[data-field="notifyChannels"] input[type="checkbox"]')
    expect(notifyInputs).toHaveLength(2)
    await notifyInputs[1]!.setValue(true)
    const contactRadios = wrapper.findAll('[data-field="contactMode"] input[type="radio"]')
    expect(contactRadios).toHaveLength(2)
    await contactRadios[1]!.setValue()

    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('invalid')).toHaveLength(1)
    expect(wrapper.emitted('submit')).toHaveLength(1)
    const payload = wrapper.emitted('submit')![0]![0] as FormValues
    expect(payload).toEqual({
      leaveType: 'sick',
      days: 4,
      startDate: '2026-12-24',
      returnTime: '',
      leaveReason: '预约医院复诊，需要请假处理',
      medicalNote: '已预约周三上午复诊并提交证明',
      handover: '交接给李四并同步项目进度',
      urgent: true,
      notifyChannels: ['im', 'email'],
      contactMode: 'final',
    })
  })

  it('隐藏字段保留输入但不进入提交 payload', async () => {
    const schema = sampleSchema('leave')
    const wrapper = mount(DynamicFormRenderer, { props: { schema } })

    // 年假 4 天：病假证明隐藏，工作交接显示
    await wrapper.find('[data-field="days"] input').setValue('4')
    await wrapper.find('[data-field="startDate"] input').setValue('2026-12-24')
    await wrapper.find('[data-field="leaveReason"] textarea').setValue('回家处理家庭事务并安排好工作')
    await wrapper.find('[data-field="handover"] input').setValue('交接给王五')
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(false)

    await wrapper.find('form').trigger('submit')
    expect(wrapper.emitted('submit')).toHaveLength(1)
    const annualPayload = wrapper.emitted('submit')![0]![0] as FormValues
    expect(annualPayload).not.toHaveProperty('medicalNote')
    expect(annualPayload).toMatchObject({
      leaveType: 'annual',
      days: 4,
      handover: '交接给王五',
      notifyChannels: ['im'],
      contactMode: 'instant',
    })

    // 病假出现并填写证明后切回年假：字段隐藏，payload 不包含该值
    await wrapper.find('[data-field="leaveType"] select').setValue('1')
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(true)
    await wrapper.find('[data-field="medicalNote"] textarea').setValue('医院证明待补交')
    await wrapper.find('[data-field="leaveType"] select').setValue('0')
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(false)
    expect(expose(wrapper).getValues()).not.toHaveProperty('medicalNote')

    await wrapper.find('form').trigger('submit')
    const secondPayload = wrapper.emitted('submit')![1]![0] as FormValues
    expect(secondPayload).not.toHaveProperty('medicalNote')
  })

  it('重置与 schema 切换会恢复初始值并清空错误状态', async () => {
    const leave = sampleSchema('leave')
    const repair = sampleSchema('repair')
    const wrapper = mount(DynamicFormRenderer, {
      props: { schema: leave, showReset: true },
    })

    await wrapper.find('[data-field="leaveType"] select').setValue('1')
    await wrapper.find('[data-field="days"] input').setValue('4')
    await wrapper.find('form').trigger('submit')
    expect(wrapper.find('[data-field="leaveType"] .df-field__error').exists()).toBe(false)
    expect(wrapper.find('[data-field="days"] .df-field__error').exists()).toBe(false)
    expect(expose(wrapper).validate()).toBe(false)

    await wrapper.find('.df-reset').trigger('click')
    expect(wrapper.emitted('reset')).toHaveLength(1)
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(false)
    expect((wrapper.find('[data-field="leaveType"] select').element as HTMLSelectElement).value).toBe('0')
    expect(wrapper.find('.df-field__error').exists()).toBe(false)
    expect(expose(wrapper).getValues()).toMatchObject({ leaveType: 'annual', notifyChannels: ['im'] })

    await wrapper.setProps({ schema: repair })
    expect(wrapper.find('.df__header h3').text()).toBe('设备报修申请')
    expect(wrapper.find('[data-field="onSiteTime"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="medicalNote"]').exists()).toBe(false)

    await wrapper.find('form').trigger('submit')
    expect(wrapper.find('[data-field="accept"] .df-field__error').text()).toBe('请开启确认已备份重要数据')

    // 紧急工单条件字段显示并变为必填
    const levelRadios = wrapper.findAll('[data-field="issueLevel"] input[type="radio"]')
    await levelRadios[2]!.setValue()
    expect(wrapper.find('[data-field="onSiteTime"]').exists()).toBe(true)
    await wrapper.find('form').trigger('submit')
    expect(wrapper.find('[data-field="onSiteTime"] .df-field__error').text()).toBe('请填写期望上门时间')

    const acceptSwitch = wrapper.find('[data-field="accept"] input[role="switch"]')
    await acceptSwitch.setValue(true)
    expect(wrapper.find('[data-field="accept"] .df-field__error').exists()).toBe(false)
  })

  it('setValues / getValues 支持外部写入并按类型提交，数字选项保持原始类型', async () => {
    const schema = validateAndNormalizeFormSchema({
      schemaVersion: 1,
      columns: 2,
      fields: [
        {
          key: 'level',
          label: '级别',
          type: 'select',
          options: [
            { label: '一级', value: 1 },
            { label: '二级', value: 2 },
          ],
          defaultValue: 1,
        },
        { key: 'score', label: '评分', type: 'number', validation: { min: 0, max: 100 } },
        { key: 'remark', label: '备注', type: 'textarea', span: 2 },
      ],
    })
    const wrapper = mount(DynamicFormRenderer, { props: { schema } })

    await wrapper.find('[data-field="level"] select').setValue('1')
    expect(expose(wrapper).getValues().level).toBe(2)
    expect(expose(wrapper).getValues()).toEqual({ level: 2, score: '', remark: '' })

    expose(wrapper).setValues({ level: 2, score: '88.5', remark: '符合预期', unknown: 'ignored' })
    await nextTick()
    expect((wrapper.find('[data-field="score"] input').element as HTMLInputElement).value).toBe('88.5')
    expect((wrapper.find('[data-field="remark"] textarea').element as HTMLTextAreaElement).value).toBe('符合预期')
    expect(expose(wrapper).getValues()).toEqual({ level: 2, score: 88.5, remark: '符合预期' })
    expect(wrapper.find('.df-field__error').exists()).toBe(false)
  })

  it('fieldKeys 渐进披露仅渲染并校验当前步骤字段，同时保留完整值与跨步骤条件联动', async () => {
    const schema = validateAndNormalizeFormSchema({
      schemaVersion: 1,
      title: '渐进步骤表单',
      columns: 1,
      fields: [
        {
          key: 'mode',
          label: '模式',
          type: 'select',
          required: true,
          options: [
            { label: '展开', value: 'show' },
            { label: '收起', value: 'hide' },
          ],
          defaultValue: 'show',
        },
        { key: 'title', label: '标题', type: 'text', required: true },
        {
          key: 'detail',
          label: '条件详情',
          type: 'text',
          required: true,
          visibleWhen: { field: 'mode', operator: 'eq', value: 'show' },
        },
      ],
    })
    const wrapper = mount(DynamicFormRenderer, {
      props: { schema, fieldKeys: ['mode'], hideHeader: true },
    })

    expect(wrapper.find('.df__header').exists()).toBe(false)
    expect(wrapper.find('[data-field="mode"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="title"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="detail"]').exists()).toBe(false)
    expect(expose(wrapper).validate()).toBe(true)

    // 切到第二步：跨步骤条件按第一步的 mode 值展开 detail
    await wrapper.setProps({ fieldKeys: ['title', 'detail'] })
    expect(wrapper.find('[data-field="mode"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="title"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="detail"]').exists()).toBe(true)

    expect(expose(wrapper).validate()).toBe(false)
    await nextTick()
    expect(wrapper.find('[data-field="title"] .df-field__error').text()).toBe('请填写标题')
    expect(wrapper.find('[data-field="detail"] .df-field__error').text()).toBe('请填写条件详情')

    await wrapper.find('[data-field="title"] input').setValue('跨步骤标题')
    await wrapper.find('[data-field="detail"] input').setValue('条件详情内容')
    expect(expose(wrapper).validate()).toBe(true)
    expect(expose(wrapper).getValues()).toEqual({
      mode: 'show',
      title: '跨步骤标题',
      detail: '条件详情内容',
    })

    // 回到第一步修改条件值：内部完整值保留，detail 隐藏后不再进入 payload
    await wrapper.setProps({ fieldKeys: ['mode'] })
    await wrapper.find('[data-field="mode"] select').setValue('1')
    expect(wrapper.find('[data-field="title"]').exists()).toBe(false)
    expect(expose(wrapper).getValues()).toEqual({ mode: 'hide', title: '跨步骤标题' })

    await wrapper.setProps({ fieldKeys: ['title', 'detail'] })
    expect(wrapper.find('[data-field="detail"]').exists()).toBe(false)
    expect((wrapper.find('[data-field="title"] input').element as HTMLInputElement).value).toBe(
      '跨步骤标题',
    )
    expect(expose(wrapper).validate()).toBe(true)
  })
})