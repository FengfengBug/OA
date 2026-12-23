package com.oa.boot.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.LogoutRequest;
import com.oa.boot.dto.auth.RefreshRequest;
import com.oa.boot.dto.auth.UserProfile;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;
import com.oa.system.entity.SysOperLog;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/**
 * 操作日志 AOP 切面单元测试：注解解析、脱敏、成功/失败记录与异常隔离。
 */
class OperationLogAspectTest {

    private OperLogService operLogService;
    private OperationLogAspect aspect;
    private TestController controller;

    @BeforeEach
    void setUp() {
        operLogService = mock(OperLogService.class);
        aspect = new OperationLogAspect(operLogService, new OperationLogSanitizer(new JsonMapper()));
        controller = new TestController();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void successLogsMetadataUserAndMaskedParamsWhileIgnoringServletRequest() throws Throwable {
        setUpRequestAndAuthentication();
        ProceedingJoinPoint joinPoint = joinPoint("annotatedRefresh", "ok",
                new String[] {"request", "servletRequest"},
                new Object[] {new RefreshRequest("raw-refresh-token"), new MockHttpServletRequest()});

        Object result = aspect.around(joinPoint);

        assertEquals("ok", result);
        SysOperLog saved = captureRecord();
        assertEquals("认证管理", saved.getModule());
        assertEquals("刷新令牌", saved.getOperation());
        assertEquals("REFRESH", saved.getOperType());
        assertEquals(1, saved.getStatus());
        assertNull(saved.getErrorMsg());
        assertEquals(7L, saved.getUserId());
        assertEquals("alice", saved.getUsername());
        assertEquals("POST", saved.getRequestMethod());
        assertEquals("/api/v1/auth/refresh", saved.getRequestUri());
        assertEquals("203.0.113.10", saved.getIp());
        assertEquals("OA-IT/1.0", saved.getUserAgent());
        assertTrue(saved.getJavaMethod().endsWith("TestController#annotatedRefresh"));
        assertTrue(saved.getRequestParams().contains("\"refreshToken\":\"***\""));
        assertFalse(saved.getRequestParams().contains("raw-refresh-token"));
        assertFalse(saved.getRequestParams().contains("servletRequest"));
        assertTrue(saved.getCostMs() >= 0L);
        assertNotNull(saved.getOperAt());
    }

    @Test
    void failureLogsErrorAndRethrowsOriginalException() throws Throwable {
        setUpRequestAndAuthentication();
        BusinessException failure = new BusinessException(ResultCode.UNAUTHORIZED, "登录状态已失效，请重新登录");
        ProceedingJoinPoint joinPoint = joinPoint("annotatedRefresh", null,
                new String[] {"request"},
                new Object[] {new RefreshRequest("raw-refresh-token")});
        when(joinPoint.proceed()).thenThrow(failure);

        BusinessException thrown = assertThrows(BusinessException.class, () -> aspect.around(joinPoint));

        assertEquals(failure, thrown);
        SysOperLog saved = captureRecord();
        assertEquals(0, saved.getStatus());
        assertEquals("登录状态已失效，请重新登录", saved.getErrorMsg());
        assertTrue(saved.getRequestParams().contains("\"refreshToken\":\"***\""));
        assertFalse(saved.getRequestParams().contains("raw-refresh-token"));
    }

    @Test
    void nestedSensitiveFieldsAreMaskedRecursively() throws Throwable {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "leave");
        body.put("password", "p@ssw0rd");
        body.put("nested", Map.of("refresh_token", "raw-refresh", "amount", 6800));
        body.put("items", List.of(Map.of("accessToken", "raw-access", "note", "normal")));
        ProceedingJoinPoint joinPoint = joinPoint("create", "created", new String[] {"body"}, new Object[] {body});

        Object result = aspect.around(joinPoint);

        assertEquals("created", result);
        SysOperLog saved = captureRecord();
        assertEquals("CREATE", saved.getOperType());
        String params = saved.getRequestParams();
        assertTrue(params.contains("\"password\":\"***\""));
        assertTrue(params.contains("\"refresh_token\":\"***\""));
        assertTrue(params.contains("\"accessToken\":\"***\""));
        assertTrue(params.contains("\"amount\":6800"));
        assertTrue(params.contains("\"note\":\"normal\""));
        assertFalse(params.contains("p@ssw0rd"));
        assertFalse(params.contains("raw-refresh"));
        assertFalse(params.contains("raw-access"));
    }

    @Test
    void worksWithoutRequestContextOrAuthenticatedUser() throws Throwable {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        ProceedingJoinPoint joinPoint = joinPoint("annotatedRefresh", "ok",
                new String[] {"request"}, new Object[] {new RefreshRequest("raw-refresh-token")});

        assertEquals("ok", aspect.around(joinPoint));

        SysOperLog saved = captureRecord();
        assertNull(saved.getUserId());
        assertNull(saved.getUsername());
        assertNull(saved.getIp());
        assertNull(saved.getRequestMethod());
        assertEquals(1, saved.getStatus());
    }

    @Test
    void recorderExceptionDoesNotBreakBusinessResult() throws Throwable {
        setUpRequestAndAuthentication();
        doThrow(new RuntimeException("audit database down")).when(operLogService).record(any());
        ProceedingJoinPoint joinPoint = joinPoint("annotatedRefresh", "ok",
                new String[] {"request"}, new Object[] {new RefreshRequest("raw-refresh-token")});

        assertEquals("ok", aspect.around(joinPoint));
        verify(operLogService).record(any());
    }

    @Test
    void refreshResponseFillsActorWhenSecurityContextHasNoJwt() throws Throwable {
        SecurityContextHolder.clearContext();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(
                new MockHttpServletRequest("POST", "/api/v1/auth/refresh")));
        UserProfile profile = new UserProfile(9L, "bob", "鲍勃", null, null, 2L, "研发部", List.of("STAFF"));
        Result<AuthTokenResponse> result = Result.ok(
                new AuthTokenResponse("Bearer", "new-access", "new-refresh", 1800L, profile));
        ProceedingJoinPoint joinPoint = joinPoint("annotatedRefresh", result,
                new String[] {"request"}, new Object[] {new RefreshRequest("raw-refresh-token")});

        assertEquals(result, aspect.around(joinPoint));

        SysOperLog saved = captureRecord();
        assertEquals(9L, saved.getUserId());
        assertEquals("bob", saved.getUsername());
    }

    @Test
    void logoutParamsAreMasked() throws Throwable {
        setUpRequestAndAuthentication();
        ProceedingJoinPoint joinPoint = joinPoint("annotatedLogout", null,
                new String[] {"request"}, new Object[] {new LogoutRequest("raw-logout-refresh")});

        aspect.around(joinPoint);

        SysOperLog saved = captureRecord();
        assertEquals("LOGOUT", saved.getOperType());
        assertTrue(saved.getRequestParams().contains("\"refreshToken\":\"***\""));
        assertFalse(saved.getRequestParams().contains("raw-logout-refresh"));
    }

    private void setUpRequestAndAuthentication() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("User-Agent", "OA-IT/1.0");
        request.addHeader("X-Forwarded-For", "198.51.100.7");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("7")
                .claim("username", "alice")
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, List.of()));
    }

    private ProceedingJoinPoint joinPoint(String methodName, Object result,
            String[] parameterNames, Object[] args) throws Throwable {
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(TestController.class.getMethod(methodName, parametersOf(methodName)));
        when(signature.getParameterNames()).thenReturn(parameterNames);
        when(signature.getDeclaringType()).thenReturn(TestController.class);

        ProceedingJoinPoint joinPoint = mock(ProceedingJoinPoint.class);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(controller);
        when(joinPoint.getArgs()).thenReturn(args);
        if (result != null) {
            when(joinPoint.proceed()).thenReturn(result);
        }
        return joinPoint;
    }

    private Class<?>[] parametersOf(String methodName) {
        return switch (methodName) {
            case "annotatedRefresh" -> new Class<?>[] {RefreshRequest.class, HttpServletRequest.class};
            case "annotatedLogout" -> new Class<?>[] {LogoutRequest.class};
            case "create" -> new Class<?>[] {Map.class};
            default -> throw new IllegalArgumentException("未知测试方法: " + methodName);
        };
    }

    private SysOperLog captureRecord() {
        ArgumentCaptor<SysOperLog> captor = ArgumentCaptor.forClass(SysOperLog.class);
        verify(operLogService).record(captor.capture());
        return captor.getValue();
    }

    static class TestController {

        @OperationLog(module = "认证管理", operation = "刷新令牌", type = OperationType.REFRESH)
        public void annotatedRefresh(RefreshRequest request, HttpServletRequest servletRequest) {
        }

        @OperationLog(module = "认证管理", operation = "退出登录", type = OperationType.LOGOUT)
        public void annotatedLogout(LogoutRequest request) {
        }

        @OperationLog(module = "测试模块", operation = "新增", type = OperationType.CREATE)
        public void create(Map<String, Object> body) {
        }
    }
}