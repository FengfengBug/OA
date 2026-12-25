package com.oa.business.attendance.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 考勤日记录视图。
 */
public record AttendanceRecordView(
        Long id,
        Long userId,
        String userName,
        Long deptId,
        String deptName,
        LocalDate attendanceDate,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        String status,
        String source,
        int lateMinutes,
        int earlyLeaveMinutes,
        int workMinutes,
        String remark,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}