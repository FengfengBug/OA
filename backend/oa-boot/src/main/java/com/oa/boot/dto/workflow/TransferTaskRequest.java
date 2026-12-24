package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 转办审批任务请求。
 *
 * @param targetUser 目标办理人 OA 用户 ID（须为启用用户）
 * @param comment    转办说明（可选）
 */
public record TransferTaskRequest(
        @NotNull(message = "转办目标用户不能为空")
        @Positive(message = "转办目标用户 ID 必须为正整数")
        @Schema(description = "目标办理人用户 ID（sys_user.id）", example = "9702")
        Long targetUser,

        @Size(max = 1000, message = "转办说明长度不能超过 1000")
        @Schema(description = "转办说明（可选）", example = "出差期间由同事代为处理")
        String comment) {
}