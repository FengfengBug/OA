package com.oa.business.attendance.dto;

import java.util.List;

/**
 * 管理端年假统计视图：汇总 + 员工分页。
 */
public record AnnualLeaveStatsView(
        int year,
        AnnualLeaveStatsSummary summary,
        long total,
        long page,
        long size,
        List<AnnualLeaveStatRow> records) {
}