package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 催办请求（请求体可省略）。
 *
 * @param message 催办说明（可选）
 */
public record UrgeTaskRequest(
        @Size(max = 500, message = "催办说明长度不能超过 500")
        @Schema(description = "催办说明（可选）", example = "请尽快处理，谢谢")
        String message) {
}