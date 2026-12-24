package com.oa.boot.dto.leave;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 办理销假请求（Task5.2）。
 *
 * @param actualEndDate   实际请假结束日期（须在请假开始/结束日期之间）
 * @param actualEndPeriod 实际结束时时段：AM/PM（默认 PM）；该时段及之前视为已请假，之后自动销假
 * @param reason          销假原因（可选）
 */
@Schema(description = "办理销假请求")
public record CancelLeaveApplicationRequest(
        @Schema(description = "实际请假结束日期（yyyy-MM-dd）", example = "2026-12-29",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "实际结束日期不能为空")
        LocalDate actualEndDate,

        @Schema(description = "实际结束时时段：AM 上午结束（下午销假）/ PM 全天结束，默认 PM", example = "AM")
        @Size(max = 8, message = "实际结束时时段长度不能超过 8")
        String actualEndPeriod,

        @Schema(description = "销假原因（可选）", example = "提前返岗")
        @Size(max = 500, message = "销假原因长度不能超过 500")
        String reason) {
}