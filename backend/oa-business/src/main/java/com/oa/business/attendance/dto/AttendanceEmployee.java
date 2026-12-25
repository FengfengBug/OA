package com.oa.business.attendance.dto;

/**
 * 考勤模块可见员工（用于管理员筛选与补录弹窗）。
 */
public record AttendanceEmployee(
        Long userId,
        String username,
        String displayName,
        Long deptId,
        String deptName) {
}