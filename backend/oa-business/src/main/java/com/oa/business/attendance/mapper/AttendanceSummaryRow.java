package com.oa.business.attendance.mapper;

/**
 * 考勤月汇总 SQL 聚合行。
 */
public class AttendanceSummaryRow {

    private Integer recordDays;
    private Integer normalDays;
    private Integer lateDays;
    private Integer earlyLeaveDays;
    private Integer absentDays;
    private Integer leaveDays;
    private Integer businessTripDays;
    private Integer fieldDays;
    private Integer restDays;
    private Integer lateOccurrences;
    private Integer earlyLeaveOccurrences;
    private Long workMinutes;
    private Integer scheduledRecordedDays;

    public int recordDays() {
        return recordDays == null ? 0 : recordDays;
    }

    public int normalDays() {
        return normalDays == null ? 0 : normalDays;
    }

    public int lateDays() {
        return lateDays == null ? 0 : lateDays;
    }

    public int earlyLeaveDays() {
        return earlyLeaveDays == null ? 0 : earlyLeaveDays;
    }

    public int absentDays() {
        return absentDays == null ? 0 : absentDays;
    }

    public int leaveDays() {
        return leaveDays == null ? 0 : leaveDays;
    }

    public int businessTripDays() {
        return businessTripDays == null ? 0 : businessTripDays;
    }

    public int fieldDays() {
        return fieldDays == null ? 0 : fieldDays;
    }

    public int restDays() {
        return restDays == null ? 0 : restDays;
    }

    public int lateOccurrences() {
        return lateOccurrences == null ? 0 : lateOccurrences;
    }

    public int earlyLeaveOccurrences() {
        return earlyLeaveOccurrences == null ? 0 : earlyLeaveOccurrences;
    }

    public long workMinutes() {
        return workMinutes == null ? 0L : workMinutes;
    }

    public int scheduledRecordedDays() {
        return scheduledRecordedDays == null ? 0 : scheduledRecordedDays;
    }

    public void setRecordDays(Integer recordDays) {
        this.recordDays = recordDays;
    }

    public void setNormalDays(Integer normalDays) {
        this.normalDays = normalDays;
    }

    public void setLateDays(Integer lateDays) {
        this.lateDays = lateDays;
    }

    public void setEarlyLeaveDays(Integer earlyLeaveDays) {
        this.earlyLeaveDays = earlyLeaveDays;
    }

    public void setAbsentDays(Integer absentDays) {
        this.absentDays = absentDays;
    }

    public void setLeaveDays(Integer leaveDays) {
        this.leaveDays = leaveDays;
    }

    public void setBusinessTripDays(Integer businessTripDays) {
        this.businessTripDays = businessTripDays;
    }

    public void setFieldDays(Integer fieldDays) {
        this.fieldDays = fieldDays;
    }

    public void setRestDays(Integer restDays) {
        this.restDays = restDays;
    }

    public void setLateOccurrences(Integer lateOccurrences) {
        this.lateOccurrences = lateOccurrences;
    }

    public void setEarlyLeaveOccurrences(Integer earlyLeaveOccurrences) {
        this.earlyLeaveOccurrences = earlyLeaveOccurrences;
    }

    public void setWorkMinutes(Long workMinutes) {
        this.workMinutes = workMinutes;
    }

    public void setScheduledRecordedDays(Integer scheduledRecordedDays) {
        this.scheduledRecordedDays = scheduledRecordedDays;
    }
}