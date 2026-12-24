package com.oa.business.procurement.purchase.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 采购申请详情视图（主表 + 明细列表）。
 */
public record PurchaseApplicationDetail(
        Long id,
        String applyNo,
        String archiveNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String title,
        String remark,
        BigDecimal totalAmount,
        String status,
        String processDefinitionKey,
        String processInstanceId,
        Instant archivedAt,
        Long createdBy,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt,
        List<PurchaseItemView> items) {
}