package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 同意审批任务请求（请求体可省略）。
 *
 * @param comment 审批意见（可选）
 */
public record ApproveTaskRequest(
        @Size(max = 1000, message = "审批意见长度不能超过 1000")
        @Schema(description = "审批意见（可选）", example = "同意")
        String comment) {
}