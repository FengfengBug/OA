package com.oa.business.leave.dto;

/**
 * 提交请假申请结果。
 *
 * @param idempotentReplay 是否为同一幂等键的重放结果；true 时不会重复扣减余额或启动流程
 * @param application      请假申请详情
 */
public record LeaveSubmitResult(
        boolean idempotentReplay,
        LeaveApplicationDetail application) {
}