package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 委派审批任务请求。
 *
 * @param targetUser 被委派人 OA 用户 ID（须为启用用户）
 * @param comment    委派说明（可选）
 */
public record DelegateTaskRequest(
        @NotNull(message = "委派目标用户不能为空")
        @Positive(message = "委派目标用户 ID 必须为正整数")
        @Schema(description = "被委派人用户 ID（sys_user.id）", example = "9703")
        Long targetUser,

        @Size(max = 1000, message = "委派说明长度不能超过 1000")
        @Schema(description = "委派说明（可选）", example = "请代为审核后退回确认")
        String comment) {
}