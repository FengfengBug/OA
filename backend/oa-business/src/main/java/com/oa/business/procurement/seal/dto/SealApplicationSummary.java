package com.oa.business.procurement.seal.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * 用印申请分页摘要视图。
 */
public record SealApplicationSummary(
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
        BigDecimal contractAmount,
        String status,
        String processInstanceId,
        Instant createdAt,
        Instant updatedAt) {
}