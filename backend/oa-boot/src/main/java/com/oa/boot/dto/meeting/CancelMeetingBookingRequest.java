package com.oa.boot.dto.meeting;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 取消会议室预约请求（Task7.2）。
 *
 * @param reason 取消原因（可选，≤200 字符）
 */
@Schema(description = "取消会议室预约请求")
public record CancelMeetingBookingRequest(
        @Schema(description = "取消原因（可选，≤200 字符）", example = "会议改期")
        @Size(max = 200, message = "取消原因长度不能超过 200")
        String reason) {
}