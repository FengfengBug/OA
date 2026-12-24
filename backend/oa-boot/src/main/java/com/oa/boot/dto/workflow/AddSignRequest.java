package com.oa.boot.dto.workflow;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 加签请求。
 *
 * @param users   加签用户 ID 列表（1~20 个，重复 ID 自动去重；不能包含当前办理人自己）
 * @param comment 加签说明（可选）
 */
public record AddSignRequest(
        @NotEmpty(message = "加签用户不能为空")
        @Size(max = 20, message = "一次最多加签 20 个用户")
        @Schema(description = "加签用户 ID 列表（sys_user.id，1~20 个）", example = "[9702, 9703]")
        List<@NotNull(message = "加签用户 ID 不能为空")
             @Positive(message = "加签用户 ID 必须为正整数") Long> users,

        @Size(max = 1000, message = "加签说明长度不能超过 1000")
        @Schema(description = "加签说明（可选）", example = "请财务同事共同复核")
        String comment) {
}