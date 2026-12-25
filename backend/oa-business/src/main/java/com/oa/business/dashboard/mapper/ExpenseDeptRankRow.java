package com.oa.business.dashboard.mapper;

import java.math.BigDecimal;

/**
 * 部门报销排行 SQL 聚合行。
 */
public class ExpenseDeptRankRow {

    private Long deptId;
    private String deptName;
    private Long applyCount;
    private Long approvedCount;
    private Long runningCount;
    private Long rejectedCount;
    private Long withdrawnCount;
    private BigDecimal totalAmount;
    private BigDecimal approvedAmount;

    public long deptId() {
        return deptId == null ? 0L : deptId;
    }

    public String deptName() {
        return deptName == null || deptName.isBlank() ? "部门#" + deptId() : deptName;
    }

    public long applyCount() {
        return applyCount == null ? 0L : applyCount;
    }

    public long approvedCount() {
        return approvedCount == null ? 0L : approvedCount;
    }

    public long runningCount() {
        return runningCount == null ? 0L : runningCount;
    }

    public long rejectedCount() {
        return rejectedCount == null ? 0L : rejectedCount;
    }

    public long withdrawnCount() {
        return withdrawnCount == null ? 0L : withdrawnCount;
    }

    public BigDecimal totalAmount() {
        return totalAmount == null ? BigDecimal.ZERO : totalAmount;
    }

    public BigDecimal approvedAmount() {
        return approvedAmount == null ? BigDecimal.ZERO : approvedAmount;
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
    }

    public void setDeptName(String deptName) {
        this.deptName = deptName;
    }

    public void setApplyCount(Long applyCount) {
        this.applyCount = applyCount;
    }

    public void setApprovedCount(Long approvedCount) {
        this.approvedCount = approvedCount;
    }

    public void setRunningCount(Long runningCount) {
        this.runningCount = runningCount;
    }

    public void setRejectedCount(Long rejectedCount) {
        this.rejectedCount = rejectedCount;
    }

    public void setWithdrawnCount(Long withdrawnCount) {
        this.withdrawnCount = withdrawnCount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public void setApprovedAmount(BigDecimal approvedAmount) {
        this.approvedAmount = approvedAmount;
    }
}