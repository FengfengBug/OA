package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 流程定义部署请求。
 *
 * @param name    部署名称（展示用，最长 128 字符）
 * @param bpmnXml BPMN 2.0 XML 文本（最长 512KB，须包含至少一个可执行流程定义）
 */
@Schema(description = "流程定义部署请求")
public record DeployProcessRequest(
        @Schema(description = "部署名称", example = "请假审批流程 v1", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "部署名称不能为空")
        @Size(max = 128, message = "部署名称长度不能超过 128")
        String name,

        @Schema(description = "BPMN 2.0 XML 文本，最大 512KB", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "BPMN 内容不能为空")
        @Size(max = 524288, message = "BPMN 内容长度不能超过 512KB")
        String bpmnXml) {
}