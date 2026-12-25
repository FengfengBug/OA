package com.oa.boot.dto.announcement;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 下架公告请求（Task7.1）。
 *
 * @param reason 下架原因（可选，最多 200 字符）
 */
@Schema(description = "下架公告请求")
public record WithdrawAnnouncementRequest(
        @Schema(description = "下架原因（可选，最多 200 字符）", example = "内容需要更新，暂时下架")
        @Size(max = 200, message = "下架原因长度不能超过 200")
        String reason) {
}