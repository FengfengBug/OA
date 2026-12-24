package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/**
 * 撤回流程请求（请求体可省略）。
 *
 * @param reason 撤回原因（可选）
 */
public record WithdrawProcessRequest(
        @Size(max = 500, message = "撤回原因长度不能超过 500")
        @Schema(description = "撤回原因（可选）", example = "填写有误，重新提交")
        String reason) {
}