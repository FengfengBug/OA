package com.oa.boot.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.oa.boot.config.JwtProperties;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * 访问令牌签发与校验单元测试（不依赖数据库和 Redis）。
 */
class JwtTokenServiceTest {

    private static final String SECRET = "task-3.2-unit-test-secret-0123456789abcdef";
    private static final String OTHER_SECRET = "another-unit-test-secret-fedcba9876543210";

    @Test
    void propertiesApplyDefaultsAndRejectShortSecret() {
        JwtProperties defaults = new JwtProperties(" ", SECRET, null, null);
        assertEquals("oa", defaults.issuer());
        assertEquals(Duration.ofMinutes(30), defaults.accessTokenTtl());
        assertEquals(Duration.ofDays(7), defaults.refreshTokenTtl());

        assertThrows(IllegalArgumentException.class,
                () -> new JwtProperties("oa", "too-short", Duration.ofMinutes(30), Duration.ofDays(7)));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtProperties("oa", SECRET, Duration.ofDays(7), Duration.ofDays(7)));
    }

    @Test
    void createAccessTokenAndDecodeClaims() {
        JwtProperties properties = new JwtProperties("oa-test", SECRET,
                Duration.ofMinutes(15), Duration.ofDays(1));
        JwtTokenService service = new JwtTokenService(properties);

        JwtTokenService.IssuedAccessToken issued = service.createAccessToken(
                42L, "zhangsan", List.of("ADMIN", "DEPT_MANAGER"));

        assertEquals(900L, issued.expiresInSeconds());
        assertNotNull(issued.jti());
        assertEquals(3, issued.token().split("\\.").length);

        Jwt decoded = decoder(properties, SECRET).decode(issued.token());
        assertEquals("oa-test", decoded.getClaimAsString("iss"));
        assertEquals("42", decoded.getSubject());
        assertEquals(issued.jti(), decoded.getId());
        assertEquals("zhangsan", decoded.getClaimAsString(JwtTokenService.CLAIM_USERNAME));
        assertEquals(List.of("ADMIN", "DEPT_MANAGER"),
                decoded.getClaimAsStringList(JwtTokenService.CLAIM_ROLES));
        assertEquals(JwtTokenService.TOKEN_TYPE_ACCESS,
                decoded.getClaimAsString(JwtTokenService.CLAIM_TOKEN_TYPE));
        assertEquals(900L, Duration.between(decoded.getIssuedAt(), decoded.getExpiresAt()).toSeconds());
    }

    @Test
    void tokenRejectedWithDifferentKeyOrTamperedSignature() {
        JwtProperties properties = new JwtProperties("oa-test", SECRET,
                Duration.ofMinutes(30), Duration.ofDays(7));
        JwtTokenService service = new JwtTokenService(properties);
        String token = service.createAccessToken(1L, "admin", List.of("ADMIN")).token();

        NimbusJwtDecoder wrongKeyDecoder = decoder(properties, OTHER_SECRET);
        assertThrows(JwtException.class, () -> wrongKeyDecoder.decode(token));

        String[] parts = token.split("\\.");
        char firstChar = parts[2].charAt(0);
        parts[2] = (firstChar == 'A' ? 'B' : 'A') + parts[2].substring(1);
        String tampered = String.join(".", parts);
        assertThrows(JwtException.class, () -> decoder(properties, SECRET).decode(tampered));
    }

    @Test
    void tokenWithEmptyRolesDecodes() {
        JwtProperties properties = new JwtProperties("oa-test", SECRET,
                Duration.ofMinutes(30), Duration.ofDays(7));
        JwtTokenService service = new JwtTokenService(properties);
        String token = service.createAccessToken(1L, "admin", List.of()).token();
        Jwt decoded = decoder(properties, SECRET).decode(token);
        assertTrue(decoded.getClaimAsStringList(JwtTokenService.CLAIM_ROLES).isEmpty());
    }

    private NimbusJwtDecoder decoder(JwtProperties properties, String secret) {
        SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.issuer()));
        return decoder;
    }
}