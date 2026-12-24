package com.oa.business.leave.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 请假申请详情（含主子表信息、流程实例与销假信息）。
 */
public record LeaveApplicationDetail(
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
        String reason,
        String contactPhone,
        String handoverRemark,
        String status,
        String processDefinitionKey,
        String processInstanceId,
        LocalDate actualEndDate,
        String actualEndPeriod,
        BigDecimal cancelledDays,
        String cancelReason,
        Instant cancelledAt,
        Long cancelledBy,
        Long createdBy,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt,
        List<LeaveDetailItem> details) {
}