package com.oa.boot.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.oa.common.api.Result;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

/**
 * 控制器方法级鉴权异常转换单元测试：403/401 统一响应且不被兜底处理器吞掉。
 */
class SecurityExceptionHandlerTest {

    private final SecurityExceptionHandler handler = new SecurityExceptionHandler();

    @Test
    void accessDeniedMapsTo403UnifiedResult() {
        ResponseEntity<Result<Void>> response = handler.handleAccessDenied(new AccessDeniedException("denied"));

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertEquals(40300, response.getBody().code());
        assertEquals("无权访问该资源", response.getBody().message());
    }

    @Test
    void authenticationFailureMapsTo401UnifiedResult() {
        ResponseEntity<Result<Void>> response = handler.handleAuthentication(
                new BadCredentialsException("bad credentials"));

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals(40100, response.getBody().code());
        assertEquals("未登录或登录已过期", response.getBody().message());
    }
}