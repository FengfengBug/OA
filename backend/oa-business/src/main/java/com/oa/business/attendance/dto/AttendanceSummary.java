package com.oa.business.attendance.dto;

import java.math.BigDecimal;

/**
 * 月度考勤汇总指标。
 *
 * @param requiredWorkdays     统计范围内单个员工应出勤工作日数（周一至周五，当月截至今日，过去月整月，未来月 0）
 * @param employeeCount        统计员工数（个人视图为 1）
 * @param totalExpectedDays    employeeCount × requiredWorkdays
 * @param recordDays           记录总条数（含 REST）
 * @param normalDays           状态为 NORMAL 的记录数
 * @param lateDays             状态为 LATE 的记录数
 * @param earlyLeaveDays       状态为 EARLY_LEAVE 的记录数
 * @param absentDays           状态为 ABSENT 的记录数
 * @param leaveDays            状态为 LEAVE 的记录数
 * @param businessTripDays     状态为 BUSINESS_TRIP 的记录数
 * @param fieldDays            状态为 FIELD 的记录数
 * @param restDays             状态为 REST 的记录数
 * @param presentDays          出勤天数 = NORMAL + LATE + EARLY_LEAVE + BUSINESS_TRIP + FIELD
 * @param missingDays          缺记录天数 = max(0, totalExpectedDays - 工作日非 REST 记录数)
 * @param lateOccurrences      迟到发生次数（lateMinutes > 0，含状态为 LATE 的记录）
 * @param earlyLeaveOccurrences 早退发生次数（earlyLeaveMinutes > 0）
 * @param workMinutes          工作时长合计（分钟）
 * @param attendanceRate       出勤率（%）= presentDays / totalExpectedDays × 100，保留 2 位小数，totalExpectedDays 为 0 时为 0.00
 */
public record AttendanceSummary(
        int requiredWorkdays,
        int employeeCount,
        long totalExpectedDays,
        int recordDays,
        int normalDays,
        int lateDays,
        int earlyLeaveDays,
        int absentDays,
        int leaveDays,
        int businessTripDays,
        int fieldDays,
        int restDays,
        int presentDays,
        int missingDays,
        int lateOccurrences,
        int earlyLeaveOccurrences,
        long workMinutes,
        BigDecimal attendanceRate) {
}