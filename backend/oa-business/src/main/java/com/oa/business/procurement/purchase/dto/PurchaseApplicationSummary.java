package com.oa.business.procurement.purchase.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 采购申请分页摘要视图。
 */
public record PurchaseApplicationSummary(
        Long id,
        String applyNo,
        String archiveNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String title,
        BigDecimal totalAmount,
        String status,
        String processInstanceId,
        Instant createdAt,
        Instant updatedAt) {
}