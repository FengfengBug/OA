package com.oa.business.attendance.dto;

import java.math.BigDecimal;

/**
 * 年度内某自然月的年假使用天数（按申请起始日期所属月份归属，APPROVED 记 totalDays，
 * CLOSED 记 totalDays - cancelledDays，其余状态不计入已休）。
 */
public record AnnualLeaveMonthUsage(int month, BigDecimal days) {
}