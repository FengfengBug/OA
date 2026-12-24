import { describe, expect, it } from 'vitest'
import { createTaskIdempotencyKey } from '@/api/workflow'
import {
  APPROVAL_PAGE_SIZES,
  APPROVAL_VIEW_MODE_KEY,
  PROCESS_FILTER_OPTIONS,
  describeTodoFlags,
  formatDateTime,
  formatDateTimeShort,
  parseViewMode,
  resolveInitiatorName,
  resolveProcessMeta,
  summarizeTodoStats,
  toApprovalCard,
} from '../approval-presenter'
import { makeTodo } from './fixtures'

describe('approval-presenter', () => {
  it('解析视图模式并在非法值下回退 cards', () => {
    expect(APPROVAL_VIEW_MODE_KEY).toBe('oa.approvals.view-mode')
    expect(parseViewMode('list')).toBe('list')
    expect(parseViewMode('cards')).toBe('cards')
    expect(parseViewMode(null)).toBe('cards')
    expect(parseViewMode('table')).toBe('cards')
    expect(APPROVAL_PAGE_SIZES).toEqual({ cards: 6, list: 10 })
    expect(PROCESS_FILTER_OPTIONS.map((item) => item.value)).toEqual([
      '',
      'leaveFlow',
      'expenseFlow',
      'purchaseFlow',
      'sealFlow',
    ])
  })

  it('解析流程元数据：优先使用后端名称并兼容未知流程', () => {
    expect(resolveProcessMeta(makeTodo())).toEqual({
      label: '请假审批流程',
      shortLabel: '请假',
    })
    expect(
      resolveProcessMeta(
        makeTodo({ processDefinitionKey: 'unknownFlow', processDefinitionName: '自定义流程' }),
      ),
    ).toEqual({ label: '自定义流程', shortLabel: '自定' })
    expect(
      resolveProcessMeta(
        makeTodo({ processDefinitionKey: 'customFlow', processDefinitionName: '' }),
      ),
    ).toEqual({ label: 'customFlow', shortLabel: '审批' })
  })

  it('解析发起人展示名并按顺序回退', () => {
    expect(resolveInitiatorName(makeTodo({ initiatorName: ' 李四 ' }))).toBe('李四')
    expect(resolveInitiatorName(makeTodo({ initiatorName: null, initiatorId: '42' }))).toBe(
      '用户 42',
    )
    expect(resolveInitiatorName(makeTodo({ initiatorName: null, initiatorId: null }))).toBe(
      '未知发起人',
    )
  })

  it('生成催办、加签、委派与挂起标记', () => {
    expect(describeTodoFlags(makeTodo())).toEqual([])
    expect(
      describeTodoFlags(
        makeTodo({
          urgeCount: 2,
          addSignTask: true,
          pendingUserIds: ['u1', 'u2'],
          delegationState: 'PENDING',
          suspended: true,
        }),
      ),
    ).toEqual(['催办 ×2', '加签待 2 人', '委派处理中', '流程已挂起'])
    expect(
      describeTodoFlags(makeTodo({ addSignTask: true, pendingUserIds: [] })),
    ).toEqual(['加签'])
  })

  it('汇总当前页统计，加签/委派计入协同任务但不重复计数同一条', () => {
    const stats = summarizeTodoStats([
      makeTodo({ taskId: 'a', urgeCount: 1 }),
      makeTodo({ taskId: 'b', addSignTask: true, pendingUserIds: ['u1', 'u2'] }),
      makeTodo({ taskId: 'c', delegationState: 'PENDING' }),
      makeTodo({ taskId: 'd', addSignTask: true, delegationState: 'PENDING', suspended: true }),
      makeTodo({ taskId: 'e' }),
    ])
    expect(stats).toEqual({
      pageCount: 5,
      urgedCount: 1,
      specialCount: 3,
      addSignCount: 2,
      delegatedCount: 2,
      suspendedCount: 1,
    })
  })

  it('映射为 ApprovalCard 属性并保留加签/催办标签', () => {
    const item = makeTodo({ taskId: 't1', businessKey: 'LV-001', urgeCount: 3 })
    const card = toApprovalCard(item)
    expect(card).toMatchObject({
      id: 'LV-001',
      title: '请假审批流程',
      applicant: '张三',
      type: '请假',
      summary: '当前节点「部门负责人审批」· 业务标识 LV-001',
      status: 'pending',
      priority: 'urgent',
      tags: ['催办 ×3'],
      avatarText: '张三',
      showActions: true,
      clickable: true,
      blur: false,
    })
    expect(card).not.toHaveProperty('amount')
    expect(toApprovalCard(makeTodo({ taskName: '', taskDefinitionKey: 'customKey' })).summary).toContain(
      '当前节点「customKey」',
    )
  })

  it('格式化时间并兼容空值与非法值', () => {
    expect(formatDateTime(null)).toBe('—')
    expect(formatDateTime('not-a-date')).toBe('—')
    expect(formatDateTimeShort(undefined)).toBe('—')
    expect(formatDateTime('2026-12-24T02:30:00Z')).toMatch(
      /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}$/,
    )
    expect(formatDateTime('2026-12-24T02:30:00Z', { seconds: true })).toMatch(
      /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/,
    )
    expect(formatDateTimeShort('2026-12-24T02:30:00Z')).toMatch(/^\d{2}-\d{2} \d{2}:\d{2}$/)
  })

  it('生成符合后端约束的幂等键且每次唯一', () => {
    const keys = new Set<string>()
    const actions = ['approve', 'reject', 'transfer', 'add-sign'] as const
    for (let i = 0; i < 40; i += 1) {
      const action = actions[i % actions.length]!
      const key = createTaskIdempotencyKey(action)
      expect(key.startsWith(`web-task-${action}-`)).toBe(true)
      expect(key.length).toBeLessThanOrEqual(64)
      expect(key).toMatch(/^[A-Za-z0-9._:-]+$/)
      keys.add(key)
    }
    expect(keys.size).toBe(40)
  })
})