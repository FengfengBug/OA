package com.oa.business.attendance.config;

import java.time.LocalTime;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 考勤业务配置，绑定 {@code oa.attendance.*}。
 *
 * @param workStart           标准上班时间，默认 09:00
 * @param workEnd             标准下班时间，默认 18:00
 * @param lateGraceMinutes    迟到宽限分钟数，默认 0（上班打卡晚于 workStart + 宽限即迟到）
 * @param earlyLeaveGraceMinutes 早退宽限分钟数，默认 0（下班打卡早于 workEnd - 宽限即早退）
 */
@ConfigurationProperties(prefix = "oa.attendance")
public record AttendanceProperties(
        LocalTime workStart,
        LocalTime workEnd,
        Integer lateGraceMinutes,
        Integer earlyLeaveGraceMinutes) {

    public static final LocalTime DEFAULT_WORK_START = LocalTime.of(9, 0);
    public static final LocalTime DEFAULT_WORK_END = LocalTime.of(18, 0);
    public static final int DEFAULT_GRACE_MINUTES = 0;

    public AttendanceProperties {
        workStart = workStart == null ? DEFAULT_WORK_START : workStart;
        workEnd = workEnd == null ? DEFAULT_WORK_END : workEnd;
        if (!workEnd.isAfter(workStart)) {
            throw new IllegalArgumentException("oa.attendance.work-end 必须晚于 oa.attendance.work-start");
        }
        lateGraceMinutes = lateGraceMinutes == null ? DEFAULT_GRACE_MINUTES : lateGraceMinutes;
        earlyLeaveGraceMinutes = earlyLeaveGraceMinutes == null ? DEFAULT_GRACE_MINUTES : earlyLeaveGraceMinutes;
        if (lateGraceMinutes < 0 || lateGraceMinutes > 240) {
            throw new IllegalArgumentException("oa.attendance.late-grace-minutes 必须在 0~240 之间");
        }
        if (earlyLeaveGraceMinutes < 0 || earlyLeaveGraceMinutes > 240) {
            throw new IllegalArgumentException("oa.attendance.early-leave-grace-minutes 必须在 0~240 之间");
        }
        if (workStart.plusMinutes(lateGraceMinutes).isAfter(workEnd)) {
            throw new IllegalArgumentException("上班时间加迟到宽限不能晚于下班时间");
        }
        if (workEnd.minusMinutes(earlyLeaveGraceMinutes).isBefore(workStart)) {
            throw new IllegalArgumentException("下班时间减早退宽限不能早于上班时间");
        }
    }

    public static AttendanceProperties defaults() {
        return new AttendanceProperties(DEFAULT_WORK_START, DEFAULT_WORK_END, DEFAULT_GRACE_MINUTES, DEFAULT_GRACE_MINUTES);
    }
}