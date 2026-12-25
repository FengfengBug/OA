package com.oa.business.attendance.dto;

import java.util.List;

/**
 * 当前用户指定月份的考勤月视图。
 */
public record AttendanceMonthView(
        String month,
        Long userId,
        String userName,
        String deptName,
        AttendanceSummary summary,
        List<AttendanceRecordView> records,
        AttendanceRecordView todayRecord) {
}