package com.oa.boot.dto.attendance;

import java.time.LocalDate;
import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 管理员补录/修正考勤记录请求（Task7.3）。
 */
@Schema(description = "管理员补录/修正考勤记录请求")
public record SaveAttendanceRecordRequest(
        @Schema(description = "员工用户 ID", example = "3", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请选择员工")
        @Positive(message = "员工 ID 必须大于 0")
        Long userId,

        @Schema(description = "考勤日期（不能晚于今天）", example = "2026-12-03",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "考勤日期不能为空")
        LocalDate attendanceDate,

        @Schema(description = "考勤状态：NORMAL/LATE/EARLY_LEAVE/ABSENT/LEAVE/BUSINESS_TRIP/FIELD/REST",
                example = "LATE", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "考勤状态不能为空")
        @Size(max = 16, message = "考勤状态长度不能超过 16")
        String status,

        @Schema(description = "上班打卡时间（ISO 本地时间，须在考勤日期当天）", example = "2026-12-03T09:20:00")
        LocalDateTime checkInTime,

        @Schema(description = "下班打卡时间（ISO 本地时间，须在考勤日期当天且晚于上班时间）", example = "2026-12-03T18:05:00")
        LocalDateTime checkOutTime,

        @Schema(description = "备注（≤200 字符）", example = "交通拥堵")
        @Size(max = 200, message = "备注长度不能超过 200")
        String remark) {
}