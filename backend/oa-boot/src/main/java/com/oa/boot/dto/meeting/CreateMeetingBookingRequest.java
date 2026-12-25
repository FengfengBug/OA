package com.oa.boot.dto.meeting;

import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 创建会议室预约请求（Task7.2）。
 *
 * @param roomId        会议室 ID
 * @param title         会议主题（1–100 字符）
 * @param purpose       会议说明/用途（可选，≤500 字符）
 * @param attendeeCount 参会人数（可选，1–500 且不得超过会议室容量）
 * @param startTime     预约开始时间（含，ISO 本地时间，如 2026-12-26T09:00:00）
 * @param endTime       预约结束时间（不含，必须晚于开始时间，单次不超过 12 小时）
 */
@Schema(description = "创建会议室预约请求")
public record CreateMeetingBookingRequest(
        @Schema(description = "会议室 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "请选择会议室")
        @Positive(message = "会议室 ID 必须大于 0")
        Long roomId,

        @Schema(description = "会议主题（1–100 字符）", example = "产品周会", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "会议主题不能为空")
        @Size(max = 100, message = "会议主题长度不能超过 100")
        String title,

        @Schema(description = "会议说明/用途（可选，≤500 字符）", example = "评审 Q1 路线图与排期")
        @Size(max = 500, message = "会议说明长度不能超过 500")
        String purpose,

        @Schema(description = "参会人数（可选，不得超过会议室容量）", example = "8")
        @Min(value = 1, message = "参会人数必须在 1–500 之间")
        @Max(value = 500, message = "参会人数必须在 1–500 之间")
        Integer attendeeCount,

        @Schema(description = "预约开始时间（ISO 本地时间）", example = "2026-12-26T09:00:00",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "预约开始时间不能为空")
        LocalDateTime startTime,

        @Schema(description = "预约结束时间（ISO 本地时间，不含）", example = "2026-12-26T10:00:00",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "预约结束时间不能为空")
        LocalDateTime endTime) {
}