package com.oa.business.attendance.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 年假申请摘要（用于个人年假明细）。
 */
public record AnnualLeaveApplicationItem(
        Long id,
        String applyNo,
        LocalDate startDate,
        LocalDate endDate,
        BigDecimal totalDays,
        BigDecimal cancelledDays,
        String status,
        LocalDateTime createdAt) {
}