package com.oa.business.attendance.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 当前用户年度年假统计。
 *
 * @param initialized 是否已有 leave_balance 记录；未初始化时展示默认额度并标记 false
 */
public record AnnualLeaveMineView(
        Long userId,
        String userName,
        String deptName,
        int year,
        BigDecimal totalDays,
        BigDecimal usedDays,
        BigDecimal frozenDays,
        BigDecimal availableDays,
        boolean initialized,
        int applicationCount,
        int approvedCount,
        int runningCount,
        int rejectedCount,
        int withdrawnCount,
        int closedCount,
        List<AnnualLeaveMonthUsage> monthlyUsage,
        List<AnnualLeaveApplicationItem> applications) {
}