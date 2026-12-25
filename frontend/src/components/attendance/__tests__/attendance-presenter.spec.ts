import { describe, expect, it } from 'vitest'
import type { AnnualLeaveApplicationItem, AttendanceRecord } from '@/api/attendance'
import {
  annualLeaveBarWidth,
  annualLeaveStatusLabel,
  annualLeaveStatusTone,
  applicationEffectiveDays,
  attendanceRateTone,
  attendanceSourceLabel,
  attendanceStatusLabel,
  attendanceStatusTone,
  currentMonthString,
  displayEmployeeName,
  emptyRecordForm,
  formatClock,
  formatDateLabel,
  formatDateTime,
  formatDays,
  formatMinutes,
  formatPercent,
  formatRate,
  formatRecordTimes,
  isAbortError,
  isValidDateString,
  isValidMonthString,
  maxMonthlyLeaveDays,
  monthLabel,
  recordFormFromRecord,
  shiftMonth,
  todayDateString,
  validateRecordForm,
} from '@/components/attendance/attendance-presenter'

function makeApplication(overrides: Partial<AnnualLeaveApplicationItem> = {}): AnnualLeaveApplicationItem {
  return {
    id: 1,
    applyNo: 'LV-IT-ATT-2026-001',
    startDate: '2026-03-02',
    endDate: '2026-03-02',
    totalDays: 2,
    cancelledDays: 0,
    status: 'APPROVED',
    createdAt: '2026-03-01T10:00:00',
    ...overrides,
  }
}

function makeRecord(overrides: Partial<AttendanceRecord> = {}): AttendanceRecord {
  return {
    id: 1,
    userId: 19401,
    userName: '考勤员工甲',
    deptId: 19400,
    deptName: '考勤研发部',
    attendanceDate: '2026-12-03',
    checkInTime: '2026-12-03T09:05:00',
    checkOutTime: '2026-12-03T18:30:00',
    status: 'LATE',
    source: 'MANUAL',
    lateMinutes: 5,
    earlyLeaveMinutes: 0,
    workMinutes: 565,
    remark: '交通拥堵',
    createdAt: '2026-12-03T19:00:00',
    updatedAt: '2026-12-03T19:00:00',
    ...overrides,
  }
}

describe('attendance-presenter 标签与格式化', () => {
  it('映射考勤状态、来源与年假状态标签', () => {
    expect(attendanceStatusLabel('NORMAL')).toBe('正常')
    expect(attendanceStatusLabel('LATE')).toBe('迟到')
    expect(attendanceStatusLabel('EARLY_LEAVE')).toBe('早退')
    expect(attendanceStatusLabel('ABSENT')).toBe('缺勤')
    expect(attendanceStatusLabel('LEAVE')).toBe('请假')
    expect(attendanceStatusLabel('BUSINESS_TRIP')).toBe('出差')
    expect(attendanceStatusLabel('FIELD')).toBe('外勤')
    expect(attendanceStatusLabel('REST')).toBe('休息')
    expect(attendanceStatusLabel('UNKNOWN')).toBe('未知')
    expect(attendanceStatusTone('LATE')).toBe('late')
    expect(attendanceStatusTone('NOPE')).toBe('unknown')
    expect(attendanceSourceLabel('CLOCK')).toBe('打卡')
    expect(attendanceSourceLabel('MANUAL')).toBe('补录')
    expect(attendanceSourceLabel(null)).toBe('未知')
    expect(annualLeaveStatusLabel('CLOSED')).toBe('已销假')
    expect(annualLeaveStatusLabel('UNKNOWN')).toBe('未知')
    expect(annualLeaveStatusTone('APPROVED')).toBe('approved')
    expect(annualLeaveStatusTone('RUNNING')).toBe('running')
    expect(annualLeaveStatusTone('REJECTED')).toBe('rejected')
    expect(annualLeaveStatusTone('WITHDRAWN')).toBe('withdrawn')
  })

  it('校验与换算月份', () => {
    expect(isValidMonthString('2026-12')).toBe(true)
    expect(isValidMonthString('2000-01')).toBe(true)
    expect(isValidMonthString('2026-13')).toBe(false)
    expect(isValidMonthString('1999-12')).toBe(false)
    expect(isValidMonthString('2026-1')).toBe(false)
    expect(isValidMonthString('bad')).toBe(false)
    expect(currentMonthString(new Date(2026, 11, 25))).toBe('2026-12')
    expect(currentMonthString(new Date(2026, 0, 5))).toBe('2026-01')
    expect(shiftMonth('2026-12', 1)).toBe('2027-01')
    expect(shiftMonth('2026-01', -1)).toBe('2025-12')
    expect(shiftMonth('2026-12', 0)).toBe('2026-12')
    expect(monthLabel('2026-12')).toBe('2026 年 12 月')
    expect(monthLabel('nope')).toBe('nope')
  })

  it('校验日期并生成日期文案', () => {
    expect(isValidDateString('2026-12-25')).toBe(true)
    expect(isValidDateString('2026-02-28')).toBe(true)
    expect(isValidDateString('2026-02-30')).toBe(false)
    expect(isValidDateString('2026-2-3')).toBe(false)
    expect(todayDateString(0, new Date(2026, 11, 25))).toBe('2026-12-25')
    expect(todayDateString(1, new Date(2026, 11, 31))).toBe('2027-01-01')
    expect(todayDateString(-1, new Date(2026, 0, 1))).toBe('2025-12-31')
    expect(formatDateLabel('2026-12-25')).toBe('2026-12-25 周五')
    expect(formatDateLabel('bad')).toBe('bad')
    expect(formatDateLabel(null)).toBe('—')
  })

  it('格式化时间与工时', () => {
    expect(formatDateTime('2026-12-25T09:05:33')).toBe('2026-12-25 09:05')
    expect(formatDateTime(null)).toBe('—')
    expect(formatClock('2026-12-25T18:30:00')).toBe('18:30')
    expect(formatClock(null)).toBe('—')
    expect(formatRecordTimes('2026-12-25T09:05:33', '2026-12-25T18:30:00')).toBe('09:05 – 18:30')
    expect(formatRecordTimes('2026-12-25T09:05:33', null)).toBe('09:05 – 未打卡')
    expect(formatRecordTimes(null, '2026-12-25T18:30:00')).toBe('未打卡 – 18:30')
    expect(formatRecordTimes(null, null)).toBe('—')
    expect(formatMinutes(0)).toBe('0 分钟')
    expect(formatMinutes(45)).toBe('45 分钟')
    expect(formatMinutes(60)).toBe('1 小时')
    expect(formatMinutes(90)).toBe('1 小时 30 分')
    expect(formatMinutes(565)).toBe('9 小时 25 分')
    expect(formatMinutes(-3)).toBe('0 分钟')
  })

  it('格式化天数、百分比与年假使用条', () => {
    expect(formatDays(2)).toBe('2.0 天')
    expect(formatDays('1.5')).toBe('1.5 天')
    expect(formatDays(null)).toBe('0.0 天')
    expect(formatPercent('88.89')).toBe('88.89%')
    expect(formatRate(3)).toBe('3.00')
    expect(maxMonthlyLeaveDays([])).toBe(1)
    expect(
      maxMonthlyLeaveDays([
        { month: 1, days: 0.5 },
        { month: 8, days: 1.5 },
      ]),
    ).toBe(1.5)
    expect(maxMonthlyLeaveDays([{ month: 1, days: 0 }])).toBe(1)
    expect(annualLeaveBarWidth(1.5, 2)).toBe('75%')
    expect(annualLeaveBarWidth(5, 2)).toBe('100%')
    expect(annualLeaveBarWidth(0, 2)).toBe('0%')
    expect(attendanceRateTone(95)).toBe('good')
    expect(attendanceRateTone(90)).toBe('good')
    expect(attendanceRateTone(70)).toBe('warn')
    expect(attendanceRateTone(69.99)).toBe('danger')
  })

  it('拼装员工名称并计算年假有效天数', () => {
    expect(
      displayEmployeeName({
        userId: 19401,
        username: 'emp_a',
        displayName: '考勤员工甲',
        deptId: 19400,
        deptName: '考勤研发部',
      }),
    ).toBe('考勤员工甲 · 考勤研发部')
    expect(
      displayEmployeeName({
        userId: 19401,
        username: 'emp_a',
        displayName: '考勤员工甲',
        deptId: 19400,
        deptName: '',
      }),
    ).toBe('考勤员工甲')
    expect(applicationEffectiveDays(makeApplication())).toBe(2)
    expect(applicationEffectiveDays(makeApplication({ status: 'CLOSED', totalDays: 2, cancelledDays: 0.5 }))).toBe(1.5)
    expect(applicationEffectiveDays(makeApplication({ status: 'CLOSED', totalDays: 1, cancelledDays: 2 }))).toBe(0)
    expect(applicationEffectiveDays(makeApplication({ status: 'RUNNING', totalDays: 1 }))).toBe(1)
  })

  it('识别取消请求错误', () => {
    expect(isAbortError(new DOMException('Aborted', 'AbortError'))).toBe(true)
    expect(isAbortError(new Error('boom'))).toBe(false)
  })
})

describe('attendance-presenter 补录 / 修正表单', () => {
  it('默认表单与记录回填', () => {
    expect(emptyRecordForm('', '2026-12-25')).toEqual({
      userId: '',
      attendanceDate: '2026-12-25',
      status: 'NORMAL',
      checkInTime: '',
      checkOutTime: '',
      remark: '',
    })
    const form = recordFormFromRecord(makeRecord())
    expect(form).toEqual({
      userId: '19401',
      attendanceDate: '2026-12-03',
      status: 'LATE',
      checkInTime: '09:05',
      checkOutTime: '18:30',
      remark: '交通拥堵',
    })
    const emptyTimes = recordFormFromRecord(makeRecord({ checkInTime: null, checkOutTime: null, status: 'ABSENT', remark: null }))
    expect(emptyTimes.checkInTime).toBe('')
    expect(emptyTimes.checkOutTime).toBe('')
    expect(emptyTimes.remark).toBe('')
  })

  it('通过校验并生成 ISO 本地时间载荷（兼容字符串与数字 userId）', () => {
    const fromString = validateRecordForm(
      {
        userId: ' 19500 ',
        attendanceDate: '2026-12-03',
        status: 'NORMAL',
        checkInTime: '09:00',
        checkOutTime: '18:00',
        remark: '  补录  ',
      },
      '2026-12-25',
    )
    expect(fromString.valid).toBe(true)
    expect(fromString.errors).toEqual({})
    expect(fromString.payload).toEqual({
      userId: 19500,
      attendanceDate: '2026-12-03',
      status: 'NORMAL',
      checkInTime: '2026-12-03T09:00:00',
      checkOutTime: '2026-12-03T18:00:00',
      remark: '补录',
    })

    const fromNumber = validateRecordForm(
      {
        userId: 19501,
        attendanceDate: '2026-12-25',
        status: 'ABSENT',
        checkInTime: '',
        checkOutTime: '',
        remark: '   ',
      },
      '2026-12-25',
    )
    expect(fromNumber.valid).toBe(true)
    expect(fromNumber.payload).toEqual({
      userId: 19501,
      attendanceDate: '2026-12-25',
      status: 'ABSENT',
      checkInTime: undefined,
      checkOutTime: undefined,
      remark: undefined,
    })
  })

  it('拒绝缺失或非法员工、未来日期与错误状态', () => {
    const missing = validateRecordForm(
      { userId: '', attendanceDate: '2026-12-03', status: 'ABSENT', checkInTime: '', checkOutTime: '', remark: '' },
      '2026-12-25',
    )
    expect(missing.valid).toBe(false)
    expect(missing.errors.userId).toBe('请选择员工')
    expect(missing.payload).toBeNull()

    const badId = validateRecordForm(
      { userId: 'abc', attendanceDate: '2026-12-03', status: 'ABSENT', checkInTime: '', checkOutTime: '', remark: '' },
      '2026-12-25',
    )
    expect(badId.errors.userId).toBe('请选择有效的员工')

    const future = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-12-26', status: 'ABSENT', checkInTime: '', checkOutTime: '', remark: '' },
      '2026-12-25',
    )
    expect(future.errors.attendanceDate).toBe('考勤日期不能晚于今天')

    const invalidDate = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-02-30', status: 'ABSENT', checkInTime: '', checkOutTime: '', remark: '' },
      '2026-12-25',
    )
    expect(invalidDate.errors.attendanceDate).toBe('请选择有效的考勤日期')

    const badStatus = validateRecordForm(
      {
        userId: '19500',
        attendanceDate: '2026-12-03',
        status: 'UNKNOWN' as never,
        checkInTime: '',
        checkOutTime: '',
        remark: '',
      },
      '2026-12-25',
    )
    expect(badStatus.errors.status).toBe('请选择考勤状态')
  })

  it('校验必填上班时间、时间格式、先后顺序与备注长度', () => {
    const noCheckIn = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-12-03', status: 'NORMAL', checkInTime: '', checkOutTime: '18:00', remark: '' },
      '2026-12-25',
    )
    expect(noCheckIn.errors.checkInTime).toBe('正常 / 迟到 / 早退状态必须填写上班时间')

    const badFormat = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-12-03', status: 'LATE', checkInTime: '9:00', checkOutTime: '25:00', remark: '' },
      '2026-12-25',
    )
    expect(badFormat.errors.checkInTime).toBe('上班时间格式应为 HH:mm')
    expect(badFormat.errors.checkOutTime).toBe('下班时间格式应为 HH:mm')

    const sameTime = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-12-03', status: 'NORMAL', checkInTime: '09:00', checkOutTime: '09:00', remark: '' },
      '2026-12-25',
    )
    expect(sameTime.errors.checkOutTime).toBe('下班时间必须晚于上班时间')

    const earlier = validateRecordForm(
      { userId: '19500', attendanceDate: '2026-12-03', status: 'NORMAL', checkInTime: '18:00', checkOutTime: '09:00', remark: '' },
      '2026-12-25',
    )
    expect(earlier.errors.checkOutTime).toBe('下班时间必须晚于上班时间')

    const longRemark = validateRecordForm(
      {
        userId: '19500',
        attendanceDate: '2026-12-03',
        status: 'ABSENT',
        checkInTime: '',
        checkOutTime: '',
        remark: '备'.repeat(201),
      },
      '2026-12-25',
    )
    expect(longRemark.errors.remark).toBe('备注不能超过 200 个字符')
  })
})