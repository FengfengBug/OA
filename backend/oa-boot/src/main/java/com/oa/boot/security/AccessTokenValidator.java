package com.oa.boot.security;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 访问令牌业务校验：令牌类型、用户主体格式及 Redis 登出黑名单。
 *
 * <p>时间戳与签发者校验由 {@code JwtValidators.createDefaultWithIssuer} 完成。</p>
 */
public class AccessTokenValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error INVALID_TOKEN =
            new OAuth2Error("invalid_token", "访问令牌无效或已注销", null);

    private final TokenStoreService tokenStoreService;

    public AccessTokenValidator(TokenStoreService tokenStoreService) {
        this.tokenStoreService = tokenStoreService;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (token == null || token.getSubject() == null || token.getSubject().isBlank()
                || token.getId() == null || token.getId().isBlank()
                || !JwtTokenService.TOKEN_TYPE_ACCESS.equals(
                        token.getClaimAsString(JwtTokenService.CLAIM_TOKEN_TYPE))) {
            return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
        }
        try {
            Long.parseLong(token.getSubject());
        } catch (NumberFormatException ex) {
            return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
        }
        if (tokenStoreService.isAccessTokenBlacklisted(token.getId())) {
            return OAuth2TokenValidatorResult.failure(INVALID_TOKEN);
        }
        return OAuth2TokenValidatorResult.success();
    }
}