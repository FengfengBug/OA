import type { FormSchema } from './types'

export interface FormSample {
  id: string
  name: string
  summary: string
  schema: FormSchema
}

const leaveSchema: FormSchema = {
  schemaVersion: 1,
  title: '员工请假申请',
  description: '双列条件表单：病假需填写证明说明并变为必填，超过 3 天需填写交接事项。',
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
      options: [
        { label: '年假', value: 'annual' },
        { label: '病假', value: 'sick' },
        { label: '事假', value: 'personal' },
      ],
      defaultValue: 'annual',
    },
    {
      key: 'days',
      label: '请假天数',
      type: 'number',
      required: true,
      span: 1,
      placeholder: '请输入天数',
      helpText: '可按 0.5 天提交，范围 0.5 ~ 30 天。',
      validation: { min: 0.5, max: 30 },
    },
    {
      key: 'startDate',
      label: '开始日期',
      type: 'date',
      required: true,
      span: 1,
    },
    {
      key: 'returnTime',
      label: '预计返岗时间',
      type: 'datetime',
      required: false,
      span: 1,
      visibleWhen: { field: 'days', operator: 'gt', value: 1 },
      helpText: '请假超过 1 天时出现。',
    },
    {
      key: 'leaveReason',
      label: '请假事由',
      type: 'textarea',
      required: true,
      span: 2,
      placeholder: '请简要说明请假原因',
      validation: { minLength: 5, maxLength: 300 },
    },
    {
      key: 'medicalNote',
      label: '病假证明说明',
      type: 'textarea',
      required: true,
      span: 2,
      placeholder: '请说明就诊医院、预约时间与证明提交方式',
      visibleWhen: { field: 'leaveType', operator: 'eq', value: 'sick' },
      helpText: '仅当请假类型为「病假」时显示，并自动参与必填校验。',
    },
    {
      key: 'handover',
      label: '工作交接事项',
      type: 'text',
      required: true,
      span: 2,
      placeholder: '请填写交接负责人和关键事项',
      validation: { minLength: 2, maxLength: 100 },
      visibleWhen: {
        logic: 'all',
        conditions: [
          { field: 'leaveType', operator: 'in', value: ['annual', 'sick'] },
          { field: 'days', operator: 'gte', value: 3 },
        ],
      },
      helpText: '年假或病假且请假天数 ≥ 3 天时显示。',
    },
    {
      key: 'urgent',
      label: '加急处理',
      type: 'switch',
      required: false,
      span: 1,
      defaultValue: false,
      visibleWhen: { field: 'days', operator: 'gt', value: 3 },
    },
    {
      key: 'notifyChannels',
      label: '通知方式',
      type: 'checkbox',
      required: true,
      span: 1,
      options: [
        { label: '站内消息', value: 'im' },
        { label: '邮件', value: 'email' },
      ],
      defaultValue: ['im'],
      validation: { minSelected: 1, maxSelected: 2 },
    },
    {
      key: 'contactMode',
      label: '审批结果通知偏好',
      type: 'radio',
      required: false,
      span: 2,
      options: [
        { label: '即时通知', value: 'instant' },
        { label: '仅审批完成时通知', value: 'final' },
      ],
      defaultValue: 'instant',
    },
  ],
}

const repairSchema: FormSchema = {
  schemaVersion: 1,
  title: '设备报修申请',
  description: '单列表单：包含正则校验、条件日期时间与必填开关。',
  columns: 1,
  submitLabel: '提交报修',
  fields: [
    {
      key: 'deviceType',
      label: '设备类型',
      type: 'select',
      required: true,
      span: 1,
      placeholder: '请选择设备类型',
      options: [
        { label: '笔记本电脑', value: 'laptop' },
        { label: '台式机', value: 'desktop' },
        { label: '打印机', value: 'printer' },
      ],
    },
    {
      key: 'issueLevel',
      label: '紧急程度',
      type: 'radio',
      required: true,
      span: 1,
      options: [
        { label: '一般', value: 'low' },
        { label: '较急', value: 'medium' },
        { label: '紧急', value: 'high' },
      ],
      defaultValue: 'low',
    },
    {
      key: 'phone',
      label: '联系电话',
      type: 'text',
      required: true,
      span: 1,
      placeholder: '11 位手机号',
      validation: { pattern: '^1[3-9]\\d{9}$', message: '请输入正确的 11 位手机号' },
    },
    {
      key: 'description',
      label: '故障描述',
      type: 'textarea',
      required: true,
      span: 1,
      placeholder: '请描述故障现象和复现步骤',
      validation: { minLength: 10, maxLength: 500 },
    },
    {
      key: 'damagedParts',
      label: '涉及损坏部件',
      type: 'checkbox',
      required: false,
      span: 1,
      options: [
        { label: '屏幕', value: 'screen' },
        { label: '键盘', value: 'keyboard' },
        { label: '电源/电池', value: 'power' },
        { label: '其他', value: 'other' },
      ],
    },
    {
      key: 'onSiteTime',
      label: '期望上门时间',
      type: 'datetime',
      required: true,
      span: 1,
      visibleWhen: { field: 'issueLevel', operator: 'eq', value: 'high' },
      helpText: '紧急工单需要填写期望上门时间。',
    },
    {
      key: 'accept',
      label: '确认已备份重要数据',
      type: 'switch',
      required: true,
      span: 1,
      defaultValue: false,
      helpText: '必填开关需要开启后才能提交。',
    },
  ],
}

export const FORM_SCHEMA_SAMPLES: FormSample[] = [
  {
    id: 'leave',
    name: '请假申请',
    summary: '双列 · 条件必填 · 多选/单选/开关/日期时间',
    schema: leaveSchema,
  },
  {
    id: 'repair',
    name: '设备报修',
    summary: '单列 · 正则校验 · 条件日期时间 · 必填开关',
    schema: repairSchema,
  },
]