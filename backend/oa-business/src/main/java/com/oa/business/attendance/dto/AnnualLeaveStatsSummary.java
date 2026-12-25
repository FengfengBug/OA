package com.oa.business.attendance.dto;

import java.math.BigDecimal;

/**
 * 管理端年假统计汇总。
 */
public record AnnualLeaveStatsSummary(
        int employeeCount,
        int initializedCount,
        BigDecimal totalDays,
        BigDecimal usedDays,
        BigDecimal frozenDays,
        BigDecimal availableDays,
        BigDecimal utilizationRate) {
}