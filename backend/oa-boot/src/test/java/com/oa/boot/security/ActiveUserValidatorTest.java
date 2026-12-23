package com.oa.boot.security;

import com.oa.boot.service.RbacQueryService;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActiveUserValidatorTest {

    private static Jwt jwt(String subject) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .claim("sub", subject);
        return builder.build();
    }

    @Test
    void activeUserPassesValidation() {
        RbacQueryService service = mock(RbacQueryService.class);
        when(service.isActiveUser(7L)).thenReturn(true);
        ActiveUserValidator validator = new ActiveUserValidator(service);

        OAuth2TokenValidatorResult result = validator.validate(jwt("7"));

        assertThat(result.hasErrors()).isFalse();
    }

    @Test
    void disabledMissingOrUnknownUserFailsValidation() {
        RbacQueryService service = mock(RbacQueryService.class);
        when(service.isActiveUser(7L)).thenReturn(false);
        when(service.isActiveUser(8L)).thenReturn(false);
        ActiveUserValidator validator = new ActiveUserValidator(service);

        assertThat(validator.validate(jwt("7")).hasErrors()).isTrue();
        assertThat(validator.validate(jwt("8")).hasErrors()).isTrue();
        assertThat(validator.validate(jwt("not-a-number")).hasErrors()).isTrue();
        assertThat(validator.validate(jwt(null)).hasErrors()).isTrue();
    }
}