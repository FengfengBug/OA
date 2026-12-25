package com.oa.business.dashboard.dto;

import java.time.LocalDate;

/**
 * 单日考勤统计条目（覆盖当月每一天，无记录日期各计数为 0）。
 *
 * @param date             考勤日期
 * @param recordDays       记录条数（含 REST）
 * @param normalDays       NORMAL 记录数
 * @param lateDays         LATE 记录数
 * @param earlyLeaveDays   EARLY_LEAVE 记录数
 * @param absentDays       ABSENT 记录数
 * @param leaveDays        LEAVE 记录数
 * @param businessTripDays BUSINESS_TRIP 记录数
 * @param fieldDays        FIELD 记录数
 * @param restDays         REST 记录数
 */
public record AttendanceDailyMetric(
        LocalDate date,
        long recordDays,
        long normalDays,
        long lateDays,
        long earlyLeaveDays,
        long absentDays,
        long leaveDays,
        long businessTripDays,
        long fieldDays,
        long restDays) {
}