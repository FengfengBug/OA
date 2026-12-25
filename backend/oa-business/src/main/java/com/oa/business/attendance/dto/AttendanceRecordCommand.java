package com.oa.business.attendance.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 管理员补录/修正考勤记录命令。
 */
public record AttendanceRecordCommand(
        Long userId,
        LocalDate attendanceDate,
        String status,
        LocalDateTime checkInTime,
        LocalDateTime checkOutTime,
        String remark) {
}