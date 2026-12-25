package com.oa.business.attendance.dto;

import java.math.BigDecimal;

/**
 * 管理端年假统计行（按员工）。
 */
public record AnnualLeaveStatRow(
        Long userId,
        String username,
        String realName,
        Long deptId,
        String deptName,
        int year,
        BigDecimal totalDays,
        BigDecimal usedDays,
        BigDecimal frozenDays,
        BigDecimal availableDays,
        boolean initialized,
        int annualApplicationCount,
        int runningCount,
        int approvedCount,
        int closedCount) {
}