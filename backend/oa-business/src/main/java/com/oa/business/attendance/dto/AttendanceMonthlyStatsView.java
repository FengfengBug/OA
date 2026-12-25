package com.oa.business.attendance.dto;

/**
 * 管理端月度考勤汇总视图。
 */
public record AttendanceMonthlyStatsView(
        String month,
        int requiredWorkdays,
        AttendanceSummary summary) {
}