package com.oa.business.expense.dto;

/**
 * 提交报销申请结果（Task5.3）。
 *
 * @param idempotentReplay 是否为相同 Idempotency-Key 的幂等重放
 * @param application      报销申请详情
 */
public record ExpenseSubmitResult(
        boolean idempotentReplay,
        ExpenseApplicationDetail application) {
}