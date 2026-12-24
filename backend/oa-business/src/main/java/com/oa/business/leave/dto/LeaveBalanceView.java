package com.oa.business.leave.dto;

import java.math.BigDecimal;

/**
 * 年假余额视图。
 *
 * @param userId       用户 ID
 * @param year         余额年度
 * @param totalDays    年度总额度
 * @param usedDays     已使用天数（审批通过后结算）
 * @param frozenDays   审批中冻结天数
 * @param availableDays 可用天数 = totalDays - usedDays - frozenDays
 * @param initialized  是否已存在余额记录；false 表示按默认年度额度计算（尚未发生年假申请）
 */
public record LeaveBalanceView(
        Long userId,
        int year,
        BigDecimal totalDays,
        BigDecimal usedDays,
        BigDecimal frozenDays,
        BigDecimal availableDays,
        boolean initialized) {
}