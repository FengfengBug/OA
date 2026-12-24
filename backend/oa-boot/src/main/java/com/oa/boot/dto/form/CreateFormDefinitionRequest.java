package com.oa.boot.dto.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/**
 * 创建动态表单定义草稿版本请求。
 *
 * @param formKey     表单标识（小写字母开头，仅小写字母/数字/下划线/短横线，最长 64）
 * @param formName    表单名称（最长 128）
 * @param description 表单说明（可选，最长 500）
 * @param schema      表单定义 JSON（schemaVersion=1，结构与约束见 docs/DYNAMIC_FORM.md）
 */
@Schema(description = "创建动态表单定义草稿版本请求")
public record CreateFormDefinitionRequest(
        @Schema(description = "表单标识，同 formKey 每次创建自动递增版本号", example = "leave_application",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "表单标识不能为空")
        @Size(max = 64, message = "表单标识长度不能超过 64")
        @Pattern(regexp = "^[a-z][a-z0-9_-]*$",
                message = "表单标识必须以小写字母开头，仅包含小写字母、数字、下划线或短横线")
        String formKey,

        @Schema(description = "表单名称", example = "请假申请", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "表单名称不能为空")
        @Size(max = 128, message = "表单名称长度不能超过 128")
        String formName,

        @Schema(description = "表单说明", example = "员工请假申请，含条件可见字段与动态校验")
        @Size(max = 500, message = "表单说明长度不能超过 500")
        String description,

        @Schema(description = "表单定义 JSON（schemaVersion=1，最大 64KB）",
                requiredMode = Schema.RequiredMode.REQUIRED, type = "object")
        @NotNull(message = "表单定义 JSON 不能为空")
        JsonNode schema) {
}