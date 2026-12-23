package com.oa.boot.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.oa.boot.config.JwtProperties;

import org.springframework.stereotype.Service;

/**
 * 访问令牌（JWT）签发服务，使用 HS256（HMAC-SHA256）。
 *
 * <p>令牌声明：{@code iss} 签发者、{@code sub} 用户 ID、{@code jti} 唯一 ID、
 * {@code username} 登录账号、{@code roles} 角色编码列表、{@code token_type=access}。
 * 刷新令牌为 Redis 存储的不透明随机串，不在此服务签发。</p>
 */
@Service
public class JwtTokenService {

    public static final String CLAIM_USERNAME = "username";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_TOKEN_TYPE = "token_type";
    public static final String TOKEN_TYPE_ACCESS = "access";

    private final JwtProperties properties;
    private final SecretKey signingKey;

    public JwtTokenService(JwtProperties properties) {
        this.properties = properties;
        this.signingKey = new SecretKeySpec(
                properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    /**
     * 签发访问令牌。
     *
     * @param userId   用户 ID
     * @param username 登录账号
     * @param roles    启用角色编码列表
     * @return 访问令牌及元数据
     */
    public IssuedAccessToken createAccessToken(Long userId, String username, List<String> roles) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.accessTokenTtl());
        String jti = UUID.randomUUID().toString();

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(userId))
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .jwtID(jti)
                .claim(CLAIM_USERNAME, username)
                .claim(CLAIM_ROLES, roles == null ? List.of() : List.copyOf(roles))
                .claim(CLAIM_TOKEN_TYPE, TOKEN_TYPE_ACCESS)
                .build();
        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.HS256)
                .type(JOSEObjectType.JWT)
                .build();
        try {
            SignedJWT signedJwt = new SignedJWT(header, claims);
            signedJwt.sign(new MACSigner(signingKey));
            return new IssuedAccessToken(signedJwt.serialize(), jti, issuedAt, expiresAt,
                    properties.accessTokenTtl().toSeconds());
        } catch (JOSEException ex) {
            throw new IllegalStateException("签发访问令牌失败", ex);
        }
    }

    public SecretKey signingKey() {
        return signingKey;
    }

    public String issuer() {
        return properties.issuer();
    }

    public Duration accessTokenTtl() {
        return properties.accessTokenTtl();
    }

    public Duration refreshTokenTtl() {
        return properties.refreshTokenTtl();
    }

    /**
     * 已签发的访问令牌。
     */
    public record IssuedAccessToken(String token, String jti, Instant issuedAt, Instant expiresAt,
            long expiresInSeconds) {
    }
}