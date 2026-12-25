package com.oa.business.dashboard.mapper;

/**
 * 审批流程绑定汇总 SQL 聚合行。
 */
public class ApprovalSummaryRow {

    private Long totalInstances;
    private Long runningInstances;
    private Long approvedInstances;
    private Long rejectedInstances;
    private Long withdrawnInstances;
    private Long sumDurationSeconds;

    public long totalInstances() {
        return totalInstances == null ? 0L : totalInstances;
    }

    public long runningInstances() {
        return runningInstances == null ? 0L : runningInstances;
    }

    public long approvedInstances() {
        return approvedInstances == null ? 0L : approvedInstances;
    }

    public long rejectedInstances() {
        return rejectedInstances == null ? 0L : rejectedInstances;
    }

    public long withdrawnInstances() {
        return withdrawnInstances == null ? 0L : withdrawnInstances;
    }

    public long sumDurationSeconds() {
        return sumDurationSeconds == null ? 0L : sumDurationSeconds;
    }

    public void setTotalInstances(Long totalInstances) {
        this.totalInstances = totalInstances;
    }

    public void setRunningInstances(Long runningInstances) {
        this.runningInstances = runningInstances;
    }

    public void setApprovedInstances(Long approvedInstances) {
        this.approvedInstances = approvedInstances;
    }

    public void setRejectedInstances(Long rejectedInstances) {
        this.rejectedInstances = rejectedInstances;
    }

    public void setWithdrawnInstances(Long withdrawnInstances) {
        this.withdrawnInstances = withdrawnInstances;
    }

    public void setSumDurationSeconds(Long sumDurationSeconds) {
        this.sumDurationSeconds = sumDurationSeconds;
    }
}