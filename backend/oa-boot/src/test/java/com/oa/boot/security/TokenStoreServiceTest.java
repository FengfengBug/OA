package com.oa.boot.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

/**
 * 刷新令牌与黑名单 Redis 存储单元测试。
 */
class TokenStoreServiceTest {

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private TokenStoreService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        service = new TokenStoreService(redisTemplate);
    }

    @Test
    void sha256HexMatchesKnownVector() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                TokenStoreService.sha256Hex("abc"));
    }

    @Test
    void issueRefreshTokenStoresDigestWithTtlNotRawToken() {
        Duration ttl = Duration.ofDays(7);

        String rawToken = service.issueRefreshToken(42L, ttl);

        assertTrue(rawToken.length() >= 43);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(valueOperations).set(keyCaptor.capture(), eq("42"), eq(ttl));
        String storedKey = keyCaptor.getValue();
        assertEquals(TokenStoreService.REFRESH_KEY_PREFIX + TokenStoreService.sha256Hex(rawToken), storedKey);
        assertFalse(storedKey.contains(rawToken));
    }

    @Test
    void consumeRefreshTokenUsesAtomicGetAndDelete() {
        String hash = TokenStoreService.sha256Hex("raw-refresh-token");
        when(valueOperations.getAndDelete(TokenStoreService.REFRESH_KEY_PREFIX + hash)).thenReturn("7");

        assertEquals(7L, service.consumeRefreshToken("raw-refresh-token"));
        assertEquals(null, service.consumeRefreshToken("unknown-token"));
        assertEquals(null, service.consumeRefreshToken(" "));
    }

    @Test
    void revokeRefreshTokenOnlyDeletesOwnToken() {
        String raw = "raw-refresh-token";
        String key = TokenStoreService.REFRESH_KEY_PREFIX + TokenStoreService.sha256Hex(raw);
        when(valueOperations.get(key)).thenReturn("7", "8");

        service.revokeRefreshToken(raw, 7L);
        verify(redisTemplate).delete(key);

        service.revokeRefreshToken(raw, 99L);
        service.revokeRefreshToken(null, 7L);
    }

    @Test
    void blacklistAccessTokenUsesRemainingTtlAndChecksKey() {
        Instant expiresAt = Instant.now().plusSeconds(120);

        service.blacklistAccessToken("jti-1", expiresAt);

        ArgumentCaptor<Duration> ttlCaptor = ArgumentCaptor.forClass(Duration.class);
        verify(valueOperations).set(eq(TokenStoreService.BLACKLIST_KEY_PREFIX + "jti-1"), eq("1"),
                ttlCaptor.capture());
        Duration ttl = ttlCaptor.getValue();
        assertTrue(ttl.toSeconds() > 0 && ttl.toSeconds() <= 120);

        when(redisTemplate.hasKey(TokenStoreService.BLACKLIST_KEY_PREFIX + "jti-1")).thenReturn(true);
        assertTrue(service.isAccessTokenBlacklisted("jti-1"));
        assertFalse(service.isAccessTokenBlacklisted("jti-unknown"));
    }
}