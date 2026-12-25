package com.oa.business.dashboard.dto;

import java.math.BigDecimal;

/**
 * 部门报销排行条目。
 *
 * <p>统计范围为未删除（deleted = 0）的报销申请；总金额含所有状态，已通过金额仅统计 status = APPROVED。</p>
 *
 * @param rank           名次（从 1 开始）
 * @param deptId         部门 ID
 * @param deptName       部门名称（优先申请快照，缺失时回退部门档案或“部门#ID”）
 * @param applyCount     报销申请总数
 * @param approvedCount  已通过申请数
 * @param runningCount   审批中申请数
 * @param rejectedCount  已驳回申请数
 * @param withdrawnCount 已撤回申请数
 * @param totalAmount    申请总金额（元，保留 2 位小数）
 * @param approvedAmount 已通过金额（元，保留 2 位小数）
 */
public record ExpenseDeptRankItem(
        int rank,
        Long deptId,
        String deptName,
        long applyCount,
        long approvedCount,
        long runningCount,
        long rejectedCount,
        long withdrawnCount,
        BigDecimal totalAmount,
        BigDecimal approvedAmount) {
}