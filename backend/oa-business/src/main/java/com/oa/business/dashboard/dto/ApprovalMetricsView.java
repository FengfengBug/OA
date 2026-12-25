package com.oa.business.dashboard.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 审批效率指标视图（Task8.1）。
 *
 * @param from      流程启动日期下界（含，缺省不限制）
 * @param to        流程启动日期上界（含，缺省不限制）
 * @param deptId    发起人部门筛选（缺省不限制）
 * @param summary   审批流程实例整体汇总
 * @param byProcess 按流程定义 key 拆分的指标，按实例总数倒序
 */
public record ApprovalMetricsView(
        LocalDate from,
        LocalDate to,
        Long deptId,
        ApprovalMetricsSummary summary,
        List<ApprovalProcessMetric> byProcess) {

    public ApprovalMetricsView {
        byProcess = byProcess == null ? List.of() : List.copyOf(byProcess);
    }
}