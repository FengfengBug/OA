package com.oa.business.expense.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * 报销申请详情（含主表、费用明细、发票元数据与流程/打款信息，Task5.3）。
 */
public record ExpenseApplicationDetail(
        Long id,
        String applyNo,
        Long applicantId,
        String applicantName,
        Long deptId,
        String deptName,
        String title,
        String remark,
        BigDecimal totalAmount,
        String status,
        String paymentStatus,
        String processDefinitionKey,
        String processInstanceId,
        Instant paidAt,
        Long paidBy,
        Long createdBy,
        Long updatedBy,
        Instant createdAt,
        Instant updatedAt,
        List<ExpenseItemView> items,
        List<ExpenseInvoiceView> invoices) {
}