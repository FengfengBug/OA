import { describe, expect, it } from 'vitest'
import {
  APPROVAL_ACTIONS,
  APPROVAL_ACTION_PHRASES,
  parsePositiveUserId,
  parseSignUserTokens,
} from '../approval-actions'

describe('approval-actions', () => {
  it('四种办理方式均有权限标识、说明与常用语', () => {
    expect(APPROVAL_ACTIONS.map((item) => item.value)).toEqual([
      'approve',
      'reject',
      'transfer',
      'add-sign',
    ])
    expect(APPROVAL_ACTIONS.map((item) => item.permission)).toEqual([
      'workflow:task:approve',
      'workflow:task:reject',
      'workflow:task:transfer',
      'workflow:task:add-sign',
    ])
    for (const meta of APPROVAL_ACTIONS) {
      expect(meta.label.length).toBeGreaterThan(0)
      expect(APPROVAL_ACTION_PHRASES[meta.value].length).toBeGreaterThanOrEqual(3)
    }
    expect(APPROVAL_ACTION_PHRASES.approve).toContain('同意，资料齐全。')
    expect(APPROVAL_ACTION_PHRASES.reject).toContain('资料不全，请补充后重新提交。')
  })

  it('解析正整数用户 ID 并拒绝非法值', () => {
    expect(parsePositiveUserId('16003')).toBe(16003)
    expect(parsePositiveUserId(' 42 ')).toBe(42)
    expect(parsePositiveUserId('0')).toBeNull()
    expect(parsePositiveUserId('-12')).toBeNull()
    expect(parsePositiveUserId('01')).toBeNull()
    expect(parsePositiveUserId('12.5')).toBeNull()
    expect(parsePositiveUserId('abc')).toBeNull()
    expect(parsePositiveUserId('')).toBeNull()
    expect(parsePositiveUserId('999999999999999999999')).toBeNull()
  })

  it('解析加签用户输入：支持多种分隔符、去重保序并收集非法片段', () => {
    expect(parseSignUserTokens('16003, 16004 16003；16005、abc -1 0')).toEqual({
      ids: [16003, 16004, 16005],
      invalidTokens: ['abc', '-1', '0'],
    })
    expect(parseSignUserTokens('  ')).toEqual({ ids: [], invalidTokens: [] })
    expect(parseSignUserTokens('7,7,8')).toEqual({ ids: [7, 8], invalidTokens: [] })
  })
})