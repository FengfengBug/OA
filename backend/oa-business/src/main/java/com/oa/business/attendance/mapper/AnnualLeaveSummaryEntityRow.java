package com.oa.business.attendance.mapper;

import java.math.BigDecimal;

/**
 * 管理端年假统计汇总 SQL 结果。
 */
public class AnnualLeaveSummaryEntityRow {

    private Integer employeeCount;
    private Integer initializedCount;
    private BigDecimal totalDays;
    private BigDecimal usedDays;
    private BigDecimal frozenDays;
    private BigDecimal availableDays;

    public int employeeCount() {
        return employeeCount == null ? 0 : employeeCount;
    }

    public int initializedCount() {
        return initializedCount == null ? 0 : initializedCount;
    }

    public BigDecimal totalDays() {
        return totalDays == null ? BigDecimal.ZERO : totalDays;
    }

    public BigDecimal usedDays() {
        return usedDays == null ? BigDecimal.ZERO : usedDays;
    }

    public BigDecimal frozenDays() {
        return frozenDays == null ? BigDecimal.ZERO : frozenDays;
    }

    public BigDecimal availableDays() {
        return availableDays == null ? BigDecimal.ZERO : availableDays;
    }

    public void setEmployeeCount(Integer employeeCount) {
        this.employeeCount = employeeCount;
    }

    public void setInitializedCount(Integer initializedCount) {
        this.initializedCount = initializedCount;
    }

    public void setTotalDays(BigDecimal totalDays) {
        this.totalDays = totalDays;
    }

    public void setUsedDays(BigDecimal usedDays) {
        this.usedDays = usedDays;
    }

    public void setFrozenDays(BigDecimal frozenDays) {
        this.frozenDays = frozenDays;
    }

    public void setAvailableDays(BigDecimal availableDays) {
        this.availableDays = availableDays;
    }
}