package com.oa.business.dashboard.mapper;

import java.time.LocalDate;

/**
 * 单日考勤 SQL 聚合行。
 */
public class AttendanceDailyRow {

    private LocalDate attendanceDate;
    private Long recordDays;
    private Long normalDays;
    private Long lateDays;
    private Long earlyLeaveDays;
    private Long absentDays;
    private Long leaveDays;
    private Long businessTripDays;
    private Long fieldDays;
    private Long restDays;

    public LocalDate attendanceDate() {
        return attendanceDate;
    }

    public long recordDays() {
        return recordDays == null ? 0L : recordDays;
    }

    public long normalDays() {
        return normalDays == null ? 0L : normalDays;
    }

    public long lateDays() {
        return lateDays == null ? 0L : lateDays;
    }

    public long earlyLeaveDays() {
        return earlyLeaveDays == null ? 0L : earlyLeaveDays;
    }

    public long absentDays() {
        return absentDays == null ? 0L : absentDays;
    }

    public long leaveDays() {
        return leaveDays == null ? 0L : leaveDays;
    }

    public long businessTripDays() {
        return businessTripDays == null ? 0L : businessTripDays;
    }

    public long fieldDays() {
        return fieldDays == null ? 0L : fieldDays;
    }

    public long restDays() {
        return restDays == null ? 0L : restDays;
    }

    public void setAttendanceDate(LocalDate attendanceDate) {
        this.attendanceDate = attendanceDate;
    }

    public void setRecordDays(Long recordDays) {
        this.recordDays = recordDays;
    }

    public void setNormalDays(Long normalDays) {
        this.normalDays = normalDays;
    }

    public void setLateDays(Long lateDays) {
        this.lateDays = lateDays;
    }

    public void setEarlyLeaveDays(Long earlyLeaveDays) {
        this.earlyLeaveDays = earlyLeaveDays;
    }

    public void setAbsentDays(Long absentDays) {
        this.absentDays = absentDays;
    }

    public void setLeaveDays(Long leaveDays) {
        this.leaveDays = leaveDays;
    }

    public void setBusinessTripDays(Long businessTripDays) {
        this.businessTripDays = businessTripDays;
    }

    public void setFieldDays(Long fieldDays) {
        this.fieldDays = fieldDays;
    }

    public void setRestDays(Long restDays) {
        this.restDays = restDays;
    }
}