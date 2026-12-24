package com.oa.business.procurement.purchase.dto;

/**
 * 采购申请提交结果。
 *
 * @param idempotentReplay 是否命中相同操作人 + 相同 Idempotency-Key 的幂等重放
 * @param application      采购申请详情
 */
public record PurchaseSubmitResult(boolean idempotentReplay, PurchaseApplicationDetail application) {
}