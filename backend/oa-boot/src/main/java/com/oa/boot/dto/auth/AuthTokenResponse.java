package com.oa.boot.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 登录或刷新成功后的令牌响应。
 */
@Schema(description = "令牌响应")
public record AuthTokenResponse(
        @Schema(description = "令牌类型，固定为 Bearer", example = "Bearer") String tokenType,
        @Schema(description = "访问令牌（JWT，HS256）") String accessToken,
        @Schema(description = "刷新令牌（不透明随机串，一次性使用）") String refreshToken,
        @Schema(description = "访问令牌有效期（秒）", example = "1800") long expiresIn,
        @Schema(description = "当前登录用户资料") UserProfile user) {
}