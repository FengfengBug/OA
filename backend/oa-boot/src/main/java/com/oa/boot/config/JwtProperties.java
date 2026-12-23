package com.oa.boot.config;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 安全配置，绑定 {@code oa.security.jwt.*}。
 *
 * @param issuer         签发者（iss），默认 {@code oa}
 * @param secret         HMAC-SHA256 密钥，必须至少 32 字节；由环境变量 {@code OA_JWT_SECRET} 注入，禁止写死在仓库
 * @param accessTokenTtl 访问令牌有效期，默认 30 分钟
 * @param refreshTokenTtl 刷新令牌有效期，默认 7 天
 */
@ConfigurationProperties(prefix = "oa.security.jwt")
public record JwtProperties(
        String issuer,
        String secret,
        Duration accessTokenTtl,
        Duration refreshTokenTtl) {

    public static final String DEFAULT_ISSUER = "oa";
    public static final Duration DEFAULT_ACCESS_TOKEN_TTL = Duration.ofMinutes(30);
    public static final Duration DEFAULT_REFRESH_TOKEN_TTL = Duration.ofDays(7);
    public static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        issuer = issuer == null || issuer.isBlank() ? DEFAULT_ISSUER : issuer.trim();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException(
                    "JWT 密钥 oa.security.jwt.secret（环境变量 OA_JWT_SECRET）必须至少 " + MIN_SECRET_BYTES + " 字节");
        }
        accessTokenTtl = accessTokenTtl == null ? DEFAULT_ACCESS_TOKEN_TTL : accessTokenTtl;
        refreshTokenTtl = refreshTokenTtl == null ? DEFAULT_REFRESH_TOKEN_TTL : refreshTokenTtl;
        if (accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalArgumentException("accessTokenTtl 必须大于 0");
        }
        if (refreshTokenTtl.isZero() || refreshTokenTtl.isNegative()) {
            throw new IllegalArgumentException("refreshTokenTtl 必须大于 0");
        }
        if (refreshTokenTtl.compareTo(accessTokenTtl) <= 0) {
            throw new IllegalArgumentException("refreshTokenTtl 必须大于 accessTokenTtl");
        }
    }
}