package com.oa.boot.security;

import com.oa.boot.service.RbacQueryService;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * 访问令牌用户状态校验器：每次解码令牌后实时确认用户仍存在、未删除且已启用。
 *
 * <p>用户被停用或删除后，已签发的访问令牌在下一次请求即失效（401），无需等待令牌自然过期。</p>
 */
public class ActiveUserValidator implements OAuth2TokenValidator<Jwt> {

    private final RbacQueryService rbacQueryService;

    public ActiveUserValidator(RbacQueryService rbacQueryService) {
        this.rbacQueryService = rbacQueryService;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (token == null) {
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "访问令牌无效", null));
        }
        Long userId = parseUserId(token.getSubject());
        if (userId != null && rbacQueryService.isActiveUser(userId)) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "访问令牌对应的用户不存在或已停用", null));
    }

    private Long parseUserId(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}