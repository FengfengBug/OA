package com.oa.boot.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 退出登录请求，需同时携带有效的访问令牌（Bearer）与对应的刷新令牌。
 */
@Schema(description = "退出登录请求")
public record LogoutRequest(
        @Schema(description = "当前会话的刷新令牌，用于撤销")
        @NotBlank(message = "刷新令牌不能为空")
        @Size(max = 512, message = "刷新令牌长度不能超过 512")
        String refreshToken) {
}