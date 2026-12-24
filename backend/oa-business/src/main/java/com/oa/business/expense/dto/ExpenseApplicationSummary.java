package com.oa.business.expense.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 报销申请分页摘要（Task5.3）。
 */
public record ExpenseApplicationSummary(
        Long id,
        String applyNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String title,
        BigDecimal totalAmount,
        String status,
        String paymentStatus,
        String processInstanceId,
        Instant createdAt,
        Instant updatedAt) {
}