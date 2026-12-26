package com.oa.boot.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 令牌状态存储（Redis）。
 *
 * <ul>
 *   <li>刷新令牌：客户端持有 256 位随机不透明串；Redis 只保存其 SHA-256 摘要作为 key，值为用户 ID，带 TTL。</li>
 *   <li>访问令牌黑名单：登出时按 JWT {@code jti} 写入 Redis，TTL 为令牌剩余有效期。</li>
 * </ul>
 */
@Service
public class TokenStoreService {

    static final String REFRESH_KEY_PREFIX = "oa:auth:refresh:";
    static final String BLACKLIST_KEY_PREFIX = "oa:auth:blacklist:";

    private static final int REFRESH_TOKEN_BYTES = 32;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final StringRedisTemplate redisTemplate;

    private final Map<String, DesktopToken> desktopRefreshTokens = new ConcurrentHashMap<>();

    private final Map<String, Instant> desktopBlacklist = new ConcurrentHashMap<>();

    @Value("${oa.desktop.enabled:false}")
    private boolean desktopMode;

    public TokenStoreService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 生成并保存刷新令牌。
     *
     * @param userId 用户 ID
     * @param ttl    有效期
     * @return 返回给客户端的原始刷新令牌
     */
    public String issueRefreshToken(Long userId, Duration ttl) {
        byte[] randomBytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(randomBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        if (desktopMode) {
            desktopRefreshTokens.put(refreshKey(rawToken),
                    new DesktopToken(String.valueOf(userId), Instant.now().plus(ttl)));
            return rawToken;
        }
        redisTemplate.opsForValue().set(refreshKey(rawToken), String.valueOf(userId), ttl);
        return rawToken;
    }

    /**
     * 原子消费刷新令牌（GETDEL），用于一次性轮换。
     *
     * @param rawToken 原始刷新令牌
     * @return 关联的用户 ID；令牌不存在、已使用或格式异常时返回 {@code null}
     */
    public Long consumeRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return null;
        }
        if (desktopMode) {
            DesktopToken entry = desktopRefreshTokens.remove(refreshKey(rawToken));
            if (entry == null || entry.expiresAt().isBefore(Instant.now())) {
                return null;
            }
            try {
                return Long.valueOf(entry.value());
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        String value = redisTemplate.opsForValue().getAndDelete(refreshKey(rawToken));
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 撤销指定用户的刷新令牌；令牌不存在或不属于该用户时静默忽略。
     *
     * @param rawToken       原始刷新令牌
     * @param expectedUserId 当前登录用户 ID
     */
    public void revokeRefreshToken(String rawToken, Long expectedUserId) {
        if (rawToken == null || rawToken.isBlank() || expectedUserId == null) {
            return;
        }
        String key = refreshKey(rawToken);
        if (desktopMode) {
            DesktopToken entry = desktopRefreshTokens.get(key);
            if (entry != null && String.valueOf(expectedUserId).equals(entry.value())) {
                desktopRefreshTokens.remove(key);
            }
            return;
        }
        String value = redisTemplate.opsForValue().get(key);
        if (String.valueOf(expectedUserId).equals(value)) {
            redisTemplate.delete(key);
        }
    }

    /**
     * 将访问令牌加入黑名单直至其自然过期。
     *
     * @param jti       JWT ID
     * @param expiresAt 访问令牌过期时间
     */
    public void blacklistAccessToken(String jti, Instant expiresAt) {
        if (jti == null || jti.isBlank() || expiresAt == null) {
            return;
        }
        Duration remaining = Duration.between(Instant.now(), expiresAt);
        if (remaining.isZero() || remaining.isNegative()) {
            return;
        }
        if (desktopMode) {
            desktopBlacklist.put(blacklistKey(jti), expiresAt);
            return;
        }
        redisTemplate.opsForValue().set(blacklistKey(jti), "1", remaining);
    }

    /**
     * 判断访问令牌是否已被登出注销。
     *
     * @param jti JWT ID
     * @return 已注销返回 {@code true}
     */
    public boolean isAccessTokenBlacklisted(String jti) {
        if (jti == null || jti.isBlank()) {
            return false;
        }
        String key = blacklistKey(jti);
        if (desktopMode) {
            Instant expiresAt = desktopBlacklist.get(key);
            if (expiresAt == null) {
                return false;
            }
            if (expiresAt.isBefore(Instant.now())) {
                desktopBlacklist.remove(key);
                return false;
            }
            return true;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    private record DesktopToken(String value, Instant expiresAt) {
    }

    private String refreshKey(String rawToken) {
        return REFRESH_KEY_PREFIX + sha256Hex(rawToken);
    }

    private String blacklistKey(String jti) {
        return BLACKLIST_KEY_PREFIX + jti;
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", ex);
        }
    }
}