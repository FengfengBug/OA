package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * 启动流程请求。
 *
 * @param processDefinitionKey 流程定义 key（必填）
 * @param businessKey          业务标识（必填，同一时刻仅允许一个运行中的流程实例）
 * @param formKey              表单标识（可选，写入流程变量 formKey）
 * @param businessType         业务类型（可选，例如 leave/expense；未填写时依次回退 formKey、流程定义 key）
 * @param variables            业务变量（金额、天数、角色标识等；禁止覆盖系统保留变量）
 */
public record StartProcessRequest(
        @NotBlank(message = "流程定义 key 不能为空")
        @Size(max = 64, message = "流程定义 key 长度不能超过 64")
        @Schema(description = "流程定义 key", example = "leaveFlow")
        String processDefinitionKey,

        @NotBlank(message = "业务标识 businessKey 不能为空")
        @Size(max = 128, message = "业务标识 businessKey 长度不能超过 128")
        @Schema(description = "业务标识，用于关联业务单据；同一时刻仅允许一个运行中的流程实例", example = "LEAVE-2026-001")
        String businessKey,

        @Size(max = 128, message = "表单标识 formKey 长度不能超过 128")
        @Schema(description = "表单标识（可选）", example = "leaveForm")
        String formKey,

        @Size(max = 64, message = "业务类型 businessType 长度不能超过 64")
        @Schema(description = "业务类型（可选，例如 leave/expense；未填写时依次回退 formKey、流程定义 key）", example = "leave")
        String businessType,

        @Schema(description = "业务流程变量（仅支持字符串、布尔值、数字；禁止覆盖 initiatorUserId 等系统保留变量）",
                example = "{\"days\": 5, \"amount\": 6000, \"deptApprover\": \"9701\", \"gmApprover\": \"9703\"}")
        Map<String, Object> variables) {
}