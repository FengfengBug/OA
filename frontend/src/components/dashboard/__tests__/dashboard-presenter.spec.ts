// @vitest-environment happy-dom
import { describe, expect, it } from 'vitest'
import { ApiError } from '@/api/http'
import {
  attendanceStatusLabel,
  buildExpenseTrendPoints,
  currentMonthString,
  detectDateRangePreset,
  errorMessageOf,
  errorStatusOf,
  formatApprovalDuration,
  formatCompactCurrency,
  formatCurrency,
  formatInteger,
  formatPercent,
  isAbortError,
  isForbiddenError,
  isValidDateString,
  isValidMonthString,
  monthBounds,
  monthLabel,
  processLabel,
  processRateTone,
  recentMonths,
  resolveApprovalDurationCounter,
  resolveDateRangePreset,
  shiftMonth,
  validateDateRange,
} from '@/components/dashboard/dashboard-presenter'

const NOW = new Date(2026, 11, 25, 10, 30, 0)

describe('dashboard presenter · 日期与月份', () => {
  it('解析快捷日期范围并支持反向识别预设', () => {
    expect(resolveDateRangePreset('30d', NOW)).toEqual({
      from: '2026-11-26',
      to: '2026-12-25',
    })
    expect(resolveDateRangePreset('90d', NOW)).toEqual({
      from: '2026-09-27',
      to: '2026-12-25',
    })
    expect(resolveDateRangePreset('year', NOW)).toEqual({
      from: '2026-01-01',
      to: '2026-12-25',
    })
    expect(resolveDateRangePreset('all', NOW)).toEqual({ from: '', to: '' })

    expect(detectDateRangePreset('2026-11-26', '2026-12-25', NOW)).toBe('30d')
    expect(detectDateRangePreset('2026-09-27', '2026-12-25', NOW)).toBe('90d')
    expect(detectDateRangePreset('', '', NOW)).toBe('all')
    expect(detectDateRangePreset('2026-05-01', '2026-05-31', NOW)).toBe('custom')
  })

  it('校验日期范围格式、年份边界与先后顺序', () => {
    expect(isValidDateString('2026-12-25')).toBe(true)
    expect(isValidDateString('2024-02-29')).toBe(true)
    expect(isValidDateString('2025-02-29')).toBe(false)
    expect(isValidDateString('1999-12-31')).toBe(false)
    expect(isValidDateString('2026-13-01')).toBe(false)

    expect(validateDateRange('', '')).toBe('')
    expect(validateDateRange('2026-01-01', '2026-01-31')).toBe('')
    expect(validateDateRange('2026/01/01', '')).toBe('日期格式应为 yyyy-MM-dd')
    expect(validateDateRange('1999-01-01', '')).toBe('日期超出允许范围')
    expect(validateDateRange('2101-01-01', '')).toBe('日期超出允许范围')
    expect(validateDateRange('2026-02-30', '')).toBe('日期格式应为 yyyy-MM-dd')
    expect(validateDateRange('2026-03-01', '2026-02-28')).toBe(
      '开始日期不能晚于结束日期',
    )
  })

  it('计算月份边界、跨年切换与近 6 个月序列', () => {
    expect(currentMonthString(NOW)).toBe('2026-12')
    expect(shiftMonth('2026-01', -1)).toBe('2025-12')
    expect(shiftMonth('2026-12', 1)).toBe('2027-01')
    expect(shiftMonth('2000-01', -1)).toBe('')
    expect(shiftMonth('2100-12', 1)).toBe('')
    expect(isValidMonthString('2026-12')).toBe(true)
    expect(isValidMonthString('1999-12')).toBe(false)
    expect(isValidMonthString('2026-13')).toBe(false)

    expect(monthLabel('2026-12')).toBe('2026 年 12 月')
    expect(monthLabel('bad')).toBe('bad')
    expect(monthBounds('2024-02')).toEqual({ from: '2024-02-01', to: '2024-02-29' })
    expect(monthBounds('2026-12')).toEqual({ from: '2026-12-01', to: '2026-12-31' })

    expect(recentMonths('2026-02', 6)).toEqual([
      '2025-09',
      '2025-10',
      '2025-11',
      '2025-12',
      '2026-01',
      '2026-02',
    ])
    expect(recentMonths('2000-01', 6)).toEqual(['2000-01'])
  })
})

describe('dashboard presenter · 指标格式化', () => {
  it('格式化金额、百分比、数量与审批耗时', () => {
    expect(formatCurrency(12345.6)).toBe('¥12,345.60')
    expect(formatCurrency('')).toBe('¥0.00')
    expect(formatCompactCurrency(9999)).toBe('¥9,999')
    expect(formatCompactCurrency(12500)).toBe('¥1.3万')
    expect(formatCompactCurrency(125000)).toBe('¥12.5万')
    expect(formatCompactCurrency(1234567)).toBe('¥123万')
    expect(formatInteger(1234)).toBe('1,234')
    expect(formatPercent(88.888)).toBe('88.89%')

    expect(formatApprovalDuration(0, 0)).toBe('0 分钟')
    expect(formatApprovalDuration(0, 45)).toBe('45 秒')
    expect(formatApprovalDuration(0, 300)).toBe('5 分钟')
    expect(formatApprovalDuration(1.5, 5400)).toBe('1.50 小时')
    expect(formatApprovalDuration(30, 108000)).toBe('1.25 天')
  })

  it('为平均审批耗时 KPI 解析与格式化阈值一致的弹簧计数目标', () => {
    const zero = resolveApprovalDurationCounter(0, 0)
    expect(zero.formatKey).toBe('minutes')
    expect(zero.target).toBe(0)
    expect(zero.format(0)).toBe('0 分钟')

    const seconds = resolveApprovalDurationCounter(0, 45)
    expect(seconds.formatKey).toBe('seconds')
    expect(seconds.target).toBe(45)
    expect(seconds.format(45)).toBe('45 秒')

    const minutes = resolveApprovalDurationCounter(0, 300)
    expect(minutes.formatKey).toBe('minutes')
    expect(minutes.target).toBe(5)
    expect(minutes.format(5)).toBe('5 分钟')

    const hours = resolveApprovalDurationCounter(1.5, 5400)
    expect(hours.formatKey).toBe('hours')
    expect(hours.target).toBe(1.5)
    expect(hours.format(1.5)).toBe('1.50 小时')
    expect(hours.format(-0.4)).toBe('0.00 小时')

    // formatApprovalDuration 在 seconds >= 3600 且 hours < 24 时按小时展示
    const fallbackHours = resolveApprovalDurationCounter(0, 7200)
    expect(fallbackHours.formatKey).toBe('hours')
    expect(fallbackHours.target).toBe(2)
    expect(fallbackHours.format(2)).toBe('2.00 小时')

    const days = resolveApprovalDurationCounter(30, 108000)
    expect(days.formatKey).toBe('days')
    expect(days.target).toBe(1.25)
    expect(days.format(1.25)).toBe('1.25 天')

    const invalid = resolveApprovalDurationCounter('bad', 'bad')
    expect(invalid.formatKey).toBe('minutes')
    expect(invalid.target).toBe(0)
    expect(invalid.format(0)).toBe('0 分钟')
  })

  it('映射流程名称、通过率语气与考勤状态', () => {
    expect(processLabel('expenseFlow')).toBe('费用报销')
    expect(processLabel('leaveFlow')).toBe('请假申请')
    expect(processLabel('customFlow')).toBe('customFlow')
    expect(processLabel('')).toBe('未命名流程')

    expect(processRateTone(0, 0)).toBe('neutral')
    expect(processRateTone(4, 90)).toBe('good')
    expect(processRateTone(4, 60)).toBe('mid')
    expect(processRateTone(4, 20)).toBe('low')

    expect(attendanceStatusLabel('NORMAL')).toBe('正常')
    expect(attendanceStatusLabel('EARLY_LEAVE')).toBe('早退')
    expect(attendanceStatusLabel('UNKNOWN')).toBe('UNKNOWN')
    expect(attendanceStatusLabel(null)).toBe('未知')
  })

  it('将月度缓存组装为升序趋势点并识别请求错误类型', () => {
    const cache = new Map([
      ['2026-11', { totalAmount: 100, approvedAmount: 80 }],
      ['2026-12', { totalAmount: 250.5, approvedAmount: 0 }],
    ])
    expect(buildExpenseTrendPoints(['2026-10', '2026-11', '2026-12'], cache)).toEqual([
      { month: '2026-10', label: '10月', totalAmount: 0, approvedAmount: 0 },
      { month: '2026-11', label: '11月', totalAmount: 100, approvedAmount: 80 },
      { month: '2026-12', label: '12月', totalAmount: 250.5, approvedAmount: 0 },
    ])

    const forbidden = new ApiError('无权限', 403, 40300)
    expect(errorStatusOf(forbidden)).toBe(403)
    expect(isForbiddenError(forbidden)).toBe(true)
    expect(errorMessageOf(forbidden, '兜底')).toBe('无权限')
    expect(errorMessageOf(new Error('  '), '兜底')).toBe('兜底')
    expect(errorStatusOf(new Error('x'))).toBeNull()

    const abortError = new DOMException('aborted', 'AbortError')
    expect(isAbortError(abortError)).toBe(true)
    expect(isAbortError(new Error('aborted'))).toBe(false)
  })
})