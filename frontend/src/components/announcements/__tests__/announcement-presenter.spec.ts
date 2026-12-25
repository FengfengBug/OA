import { describe, expect, it } from 'vitest'
import type { AnnouncementDetail } from '@/api/announcements'
import {
  ANNOUNCEMENT_LIMITS,
  ANNOUNCEMENT_PERMISSIONS,
  announcementFormFromDetail,
  categoryLabel,
  emptyAnnouncementForm,
  formatAnnouncementDateTime,
  formatReadRate,
  priorityLabel,
  priorityTone,
  readRateWidth,
  statusLabel,
  statusTone,
  validateAnnouncementForm,
  validateWithdrawReason,
} from '@/components/announcements/announcement-presenter'

function makeDetail(overrides: Partial<AnnouncementDetail> = {}): AnnouncementDetail {
  return {
    id: 1,
    noticeNo: 'AN-20261225-ABCDEF12',
    title: '元旦放假通知',
    category: 'NOTICE',
    priority: 'IMPORTANT',
    pinned: true,
    summary: '放假安排',
    content: '1 月 1 日至 1 月 3 日放假。',
    status: 'DRAFT',
    publisherId: 100,
    publisherName: '谢雨峰',
    publishedAt: null,
    withdrawnAt: null,
    withdrawnBy: null,
    withdrawReason: null,
    createdAt: '2026-12-25T02:00:00Z',
    updatedAt: '2026-12-25T02:00:00Z',
    read: false,
    readAt: null,
    ...overrides,
  }
}

describe('announcement-presenter', () => {
  it('exposes all seven permission identifiers', () => {
    expect(ANNOUNCEMENT_PERMISSIONS).toEqual({
      list: 'collaboration:announcement:list',
      manage: 'collaboration:announcement:manage',
      create: 'collaboration:announcement:create',
      update: 'collaboration:announcement:update',
      publish: 'collaboration:announcement:publish',
      delete: 'collaboration:announcement:delete',
      stats: 'collaboration:announcement:stats',
    })
  })

  it('maps labels and tones with safe fallbacks', () => {
    expect(categoryLabel('NOTICE')).toBe('通知')
    expect(categoryLabel('POLICY')).toBe('制度')
    expect(categoryLabel('ACTIVITY')).toBe('活动')
    expect(categoryLabel('SYSTEM')).toBe('系统')
    expect(categoryLabel('UNKNOWN')).toBe('其他')
    expect(priorityLabel('NORMAL')).toBe('普通')
    expect(priorityLabel('IMPORTANT')).toBe('重要')
    expect(priorityLabel('URGENT')).toBe('紧急')
    expect(priorityLabel(null)).toBe('普通')
    expect(statusLabel('DRAFT')).toBe('草稿')
    expect(statusLabel('PUBLISHED')).toBe('已发布')
    expect(statusLabel('WITHDRAWN')).toBe('已下架')
    expect(priorityTone('URGENT')).toBe('urgent')
    expect(priorityTone('IMPORTANT')).toBe('important')
    expect(priorityTone('NORMAL')).toBe('normal')
    expect(statusTone('PUBLISHED')).toBe('published')
    expect(statusTone('WITHDRAWN')).toBe('withdrawn')
    expect(statusTone('DRAFT')).toBe('draft')
  })

  it('formats date time and read rate safely', () => {
    expect(formatAnnouncementDateTime(null)).toBe('—')
    expect(formatAnnouncementDateTime('not-a-date')).toBe('—')
    const formatted = formatAnnouncementDateTime('2026-12-25T04:05:00Z')
    expect(formatted).toMatch(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}$/)
    expect(formatReadRate(75)).toBe('75.00%')
    expect(formatReadRate('66.666')).toBe('66.67%')
    expect(formatReadRate(120)).toBe('100.00%')
    expect(formatReadRate(-5)).toBe('0.00%')
    expect(formatReadRate('abc')).toBe('0.00%')
    expect(readRateWidth(42.5)).toBe(42.5)
    expect(readRateWidth(150)).toBe(100)
    expect(readRateWidth(null)).toBe(0)
  })

  it('builds form state from empty and existing detail', () => {
    expect(emptyAnnouncementForm()).toEqual({
      title: '',
      category: 'NOTICE',
      priority: 'NORMAL',
      pinned: false,
      summary: '',
      content: '',
    })
    expect(announcementFormFromDetail(null)).toEqual(emptyAnnouncementForm())
    const form = announcementFormFromDetail(makeDetail({ summary: null }))
    expect(form).toMatchObject({
      title: '元旦放假通知',
      category: 'NOTICE',
      priority: 'IMPORTANT',
      pinned: true,
      summary: '',
      content: '1 月 1 日至 1 月 3 日放假。',
    })
  })

  it('validates create form and returns trimmed payload', () => {
    const empty = validateAnnouncementForm(emptyAnnouncementForm())
    expect(empty.valid).toBe(false)
    expect(empty.payload).toBeNull()
    expect(empty.errors.title).toBe('请填写公告标题')
    expect(empty.errors.content).toBe('请填写公告正文')

    const tooLong = validateAnnouncementForm({
      ...emptyAnnouncementForm(),
      title: '标'.repeat(ANNOUNCEMENT_LIMITS.title + 1),
      summary: '摘'.repeat(ANNOUNCEMENT_LIMITS.summary + 1),
      content: '文'.repeat(ANNOUNCEMENT_LIMITS.content + 1),
    })
    expect(tooLong.valid).toBe(false)
    expect(tooLong.errors.title).toContain('150')
    expect(tooLong.errors.summary).toContain('255')
    expect(tooLong.errors.content).toContain('20000')

    const valid = validateAnnouncementForm({
      title: '  元旦放假通知  ',
      category: 'POLICY',
      priority: 'URGENT',
      pinned: true,
      summary: '  放假三天  ',
      content: '  1 月 1 日至 1 月 3 日放假。  ',
    })
    expect(valid.valid).toBe(true)
    expect(valid.errors).toEqual({})
    expect(valid.payload).toEqual({
      title: '元旦放假通知',
      category: 'POLICY',
      priority: 'URGENT',
      pinned: true,
      summary: '放假三天',
      content: '1 月 1 日至 1 月 3 日放假。',
    })

    const noSummary = validateAnnouncementForm({
      ...emptyAnnouncementForm(),
      title: '仅正文',
      content: '正文内容',
    })
    expect(noSummary.valid).toBe(true)
    expect(noSummary.payload?.summary).toBeUndefined()
  })

  it('validates withdraw reason length', () => {
    expect(validateWithdrawReason('内容需要更新')).toBe('')
    expect(validateWithdrawReason('原'.repeat(ANNOUNCEMENT_LIMITS.withdrawReason))).toBe('')
    expect(validateWithdrawReason('原'.repeat(ANNOUNCEMENT_LIMITS.withdrawReason + 1))).toContain('200')
  })
})