package com.oa.boot.dto.workflow;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 抄送流程请求。
 *
 * @param users   抄送接收人用户 ID 列表（1~20 个，重复 ID 自动去重；不能包含当前操作人自己）
 * @param comment 抄送说明（可选）
 */
public record SendCcRequest(
        @NotEmpty(message = "抄送用户不能为空")
        @Size(max = 20, message = "一次最多抄送 20 个用户")
        @Schema(description = "抄送接收人用户 ID 列表（sys_user.id，1~20 个）", example = "[9702, 9703]")
        List<@NotNull(message = "抄送用户 ID 不能为空")
             @Positive(message = "抄送用户 ID 必须为正整数") Long> users,

        @Size(max = 500, message = "抄送说明长度不能超过 500")
        @Schema(description = "抄送说明（可选）", example = "请知悉并协助跟进")
        String comment) {
}