package com.oa.business.procurement.seal.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 用印申请详情视图。
 */
public record SealApplicationDetail(
        Long id,
        String applyNo,
        String archiveNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String title,
        String sealType,
        String documentName,
        Integer copies,
        LocalDate useDate,
        BigDecimal contractAmount,
        String counterparty,
        String remark,
        String status,
        String processDefinitionKey,
        String processInstanceId,
        Instant archivedAt,
        Long createdBy,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt) {
}