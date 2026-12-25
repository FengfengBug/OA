package com.oa.boot.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Spring Security 过滤链异常输出单元测试：401/403 统一 JSON、UTF-8 编码与已提交响应保护。
 */
class SecurityErrorHandlerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final SecurityErrorHandler handler = new SecurityErrorHandler(jsonMapper);

    @AfterEach
    void clearSecurityContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void commenceWritesUnified401Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.commence(new MockHttpServletRequest(), response,
                new InsufficientAuthenticationException("missing bearer token"));

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        assertEquals(StandardCharsets.UTF_8.name(), response.getCharacterEncoding());
        JsonNode body = jsonMapper.readTree(response.getContentAsString());
        assertEquals(40100, body.path("code").asInt());
        assertEquals("未登录或登录已过期", body.path("message").asString());
    }

    @Test
    void handleWritesUnified403Json() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(new MockHttpServletRequest(), response, new AccessDeniedException("forbidden"));

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        JsonNode body = jsonMapper.readTree(response.getContentAsString());
        assertEquals(40300, body.path("code").asInt());
        assertEquals("无权访问该资源", body.path("message").asString());
    }

    @Test
    void committedResponseIsNotRewritten() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setStatus(200);
        response.setCommitted(true);

        handler.commence(new MockHttpServletRequest(), response,
                new InsufficientAuthenticationException("late"));

        assertEquals(200, response.getStatus());
        assertTrue(response.getContentAsString().isEmpty());
    }
}