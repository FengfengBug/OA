package com.oa.boot.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 访问令牌业务校验单元测试。
 */
class AccessTokenValidatorTest {

    private final TokenStoreService tokenStoreService = mock(TokenStoreService.class);
    private final AccessTokenValidator validator = new AccessTokenValidator(tokenStoreService);

    @Test
    void acceptsValidActiveAccessToken() {
        Jwt jwt = token("7", "jti-1", JwtTokenService.TOKEN_TYPE_ACCESS);
        when(tokenStoreService.isAccessTokenBlacklisted("jti-1")).thenReturn(false);

        assertFalse(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsBlacklistedAccessToken() {
        Jwt jwt = token("7", "jti-2", JwtTokenService.TOKEN_TYPE_ACCESS);
        when(tokenStoreService.isAccessTokenBlacklisted("jti-2")).thenReturn(true);

        assertTrue(validator.validate(jwt).hasErrors());
    }

    @Test
    void rejectsRefreshTokenOrInvalidClaims() {
        Jwt refresh = token("7", "jti-3", "refresh");
        assertTrue(validator.validate(refresh).hasErrors());

        Jwt nonNumericSubject = token("not-a-number", "jti-4", JwtTokenService.TOKEN_TYPE_ACCESS);
        assertTrue(validator.validate(nonNumericSubject).hasErrors());

        Jwt missingJti = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("7")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim(JwtTokenService.CLAIM_TOKEN_TYPE, JwtTokenService.TOKEN_TYPE_ACCESS)
                .build();
        assertTrue(validator.validate(missingJti).hasErrors());
    }

    private Jwt token(String subject, String jti, String tokenType) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject(subject)
                .jti(jti)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(300))
                .claim(JwtTokenService.CLAIM_TOKEN_TYPE, tokenType)
                .build();
    }
}