package com.oa.business.leave.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 请假申请列表摘要（不含请假明细与事由）。
 */
public record LeaveApplicationSummary(
        Long id,
        String applyNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String leaveType,
        LocalDate startDate,
        LocalDate endDate,
        String startPeriod,
        String endPeriod,
        BigDecimal totalDays,
        String status,
        String processInstanceId,
        BigDecimal cancelledDays,
        Instant createdAt,
        Instant updatedAt) {
}