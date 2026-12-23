package com.oa.boot.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 登录请求。
 */
@Schema(description = "登录请求")
public record LoginRequest(
        @Schema(description = "登录账号", example = "admin")
        @NotBlank(message = "用户名不能为空")
        @Size(max = 64, message = "用户名长度不能超过 64")
        String username,

        @Schema(description = "登录密码")
        @NotBlank(message = "密码不能为空")
        @Size(max = 128, message = "密码长度不能超过 128")
        String password) {
}