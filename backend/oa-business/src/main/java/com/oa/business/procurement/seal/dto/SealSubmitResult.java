package com.oa.business.procurement.seal.dto;

/**
 * 用印申请提交结果。
 *
 * @param idempotentReplay 是否命中相同操作人 + 相同 Idempotency-Key 的幂等重放
 * @param application      用印申请详情
 */
public record SealSubmitResult(boolean idempotentReplay, SealApplicationDetail application) {
}