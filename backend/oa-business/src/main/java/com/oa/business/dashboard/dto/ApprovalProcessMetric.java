package com.oa.business.dashboard.dto;

import java.math.BigDecimal;

/**
 * 单个流程定义的审批效率指标（字段口径同 {@link ApprovalMetricsSummary}）。
 *
 * @param processDefinitionKey       流程定义 key
 * @param totalInstances             流程实例总数
 * @param runningInstances           运行中实例数
 * @param approvedInstances          审批通过实例数
 * @param rejectedInstances          审批驳回实例数
 * @param withdrawnInstances         已撤回实例数
 * @param decidedInstances           已决实例数
 * @param approvalPassRate           通过率（%，2 位小数）
 * @param avgApprovalDurationSeconds 平均审批耗时（秒）
 * @param avgApprovalDurationHours   平均审批耗时（小时，2 位小数）
 */
public record ApprovalProcessMetric(
        String processDefinitionKey,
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