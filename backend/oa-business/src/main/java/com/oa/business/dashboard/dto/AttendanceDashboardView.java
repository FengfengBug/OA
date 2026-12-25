package com.oa.business.dashboard.dto;

import java.time.LocalDate;
import java.util.List;

import com.oa.business.attendance.dto.AttendanceSummary;

/**
 * 月度考勤看板视图（Task8.1）。
 *
 * <p>summary 复用现有考勤月度汇总口径；statusDistribution 固定按 8 种考勤状态输出（无记录为 0）；
 * daily 覆盖当月每一天（无记录的日期为 0）。</p>
 *
 * @param month              月份（yyyy-MM）
 * @param from               当月第一天
 * @param to                 当月最后一天
 * @param deptId             部门筛选（缺省不限制）
 * @param summary            月度考勤汇总
 * @param statusDistribution 状态分布（固定 8 种状态顺序）
 * @param daily              每日考勤统计（按日期升序，覆盖全月）
 */
public record AttendanceDashboardView(
        String month,
        LocalDate from,
        LocalDate to,
        Long deptId,
        AttendanceSummary summary,
        List<AttendanceStatusCount> statusDistribution,
        List<AttendanceDailyMetric> daily) {

    public AttendanceDashboardView {
        statusDistribution = statusDistribution == null ? List.of() : List.copyOf(statusDistribution);
        daily = daily == null ? List.of() : List.copyOf(daily);
    }
}