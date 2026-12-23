package com.oa.boot.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 刷新访问令牌请求。
 */
@Schema(description = "刷新令牌请求")
public record RefreshRequest(
        @Schema(description = "刷新令牌（一次性使用，刷新后轮换）")
        @NotBlank(message = "刷新令牌不能为空")
        @Size(max = 512, message = "刷新令牌长度不能超过 512")
        String refreshToken) {
}