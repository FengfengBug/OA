package com.oa.business.dashboard.dto;

import java.math.BigDecimal;

/**
 * 审批效率整体汇总。
 *
 * <p>口径：通过率 = COMPLETED / (COMPLETED + REJECTED) × 100%，不含 RUNNING 与 WITHDRAWN；
 * 平均审批耗时仅统计已形成结论的实例（COMPLETED + REJECTED），取流程启动至结束的自然秒数均值，
 * 无已决实例时为 0。耗时同时给出秒与小时（小时保留 2 位小数）。</p>
 *
 * @param totalInstances             流程实例总数（含运行中、已通过、已驳回、已撤回）
 * @param runningInstances           运行中实例数
 * @param approvedInstances          审批通过（COMPLETED）实例数
 * @param rejectedInstances          审批驳回（REJECTED）实例数
 * @param withdrawnInstances         发起人撤回（WITHDRAWN）实例数
 * @param decidedInstances           已决实例数 = approvedInstances + rejectedInstances
 * @param approvalPassRate           通过率（%，2 位小数）
 * @param avgApprovalDurationSeconds 平均审批耗时（秒，四舍五入整数）
 * @param avgApprovalDurationHours   平均审批耗时（小时，2 位小数）
 */
public record ApprovalMetricsSummary(
        long totalInstances,
        long runningInstances,
        long approvedInstances,
        long rejectedInstances,
        long withdrawnInstances,
        long decidedInstances,
        BigDecimal approvalPassRate,
        long avgApprovalDurationSeconds,
        BigDecimal avgApprovalDurationHours) {
}