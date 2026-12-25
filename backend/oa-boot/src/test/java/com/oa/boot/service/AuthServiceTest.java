package com.oa.boot.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.oa.boot.audit.LoginLogService;
import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.LoginRequest;
import com.oa.boot.dto.auth.UserProfile;
import com.oa.boot.security.JwtTokenService;
import com.oa.boot.security.TokenStoreService;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysUserMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 登录业务单元测试：校验登录日志成功/失败记录与令牌签发。
 */
class AuthServiceTest {

    private static final String IP = "203.0.113.9";
    private static final String USER_AGENT = "OA-Test/1.0";

    private SysUserMapper userMapper;
    private RbacQueryService rbacQueryService;
    private PasswordEncoder passwordEncoder;
    private JwtTokenService jwtTokenService;
    private TokenStoreService tokenStoreService;
    private LoginLogService loginLogService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), SysUser.class);
        userMapper = mock(SysUserMapper.class);
        rbacQueryService = mock(RbacQueryService.class);
        passwordEncoder = mock(PasswordEncoder.class);
        jwtTokenService = mock(JwtTokenService.class);
        tokenStoreService = mock(TokenStoreService.class);
        loginLogService = mock(LoginLogService.class);
        authService = new AuthService(userMapper, rbacQueryService, passwordEncoder,
                jwtTokenService, tokenStoreService, loginLogService);
    }

    @Test
    void loginSuccessUpdatesLastLoginIssuesTokensAndRecordsSuccessLog() {
        SysUser user = activeUser();
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(user);
        when(passwordEncoder.matches("correct-password", user.getPassword())).thenReturn(true);
        when(rbacQueryService.findRoleCodes(7L)).thenReturn(List.of("ADMIN"));
        when(jwtTokenService.createAccessToken(7L, "alice", List.of("ADMIN")))
                .thenReturn(new JwtTokenService.IssuedAccessToken("access-token", "jti-1",
                        Instant.now(), Instant.now().plusSeconds(1800), 1800));
        when(jwtTokenService.refreshTokenTtl()).thenReturn(Duration.ofDays(7));
        when(tokenStoreService.issueRefreshToken(7L, Duration.ofDays(7))).thenReturn("refresh-token");
        UserProfile profile = new UserProfile(7L, "alice", "爱丽丝", null, null, 2L, "研发部", List.of("ADMIN"));
        when(rbacQueryService.buildUserProfile(user, List.of("ADMIN"))).thenReturn(profile);

        AuthTokenResponse response = authService.login(
                new LoginRequest("alice", "correct-password"), IP, USER_AGENT);

        assertEquals("Bearer", response.tokenType());
        assertEquals("access-token", response.accessToken());
        assertEquals("refresh-token", response.refreshToken());
        assertEquals(1800L, response.expiresIn());
        assertEquals(profile, response.user());
        verify(userMapper).update(isNull(), any(Wrapper.class));
        verify(loginLogService).recordSuccess(7L, "alice", IP, USER_AGENT);
        verify(loginLogService, never()).recordFailure(any(), any(), any(), any(), any());
    }

    @Test
    void wrongPasswordRecordsFailureWithUserIdAndThrowsGenericMessage() {
        SysUser user = activeUser();
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(user);
        when(passwordEncoder.matches("wrong-password", user.getPassword())).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest(" alice ", "wrong-password"), IP, USER_AGENT));

        assertEquals(ResultCode.UNAUTHORIZED, ex.getResultCode());
        assertEquals(AuthService.LOGIN_FAILED_MESSAGE, ex.getMessage());
        verify(loginLogService).recordFailure(7L, "alice", IP, USER_AGENT, AuthService.LOGIN_FAILED_MESSAGE);
        verify(userMapper, never()).update(any(), any(Wrapper.class));
        verify(tokenStoreService, never()).issueRefreshToken(any(), any());
    }

    @Test
    void unknownUserRecordsFailureWithoutUserId() {
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("ghost", "any-password"), IP, USER_AGENT));

        assertEquals(ResultCode.UNAUTHORIZED, ex.getResultCode());
        assertEquals(AuthService.LOGIN_FAILED_MESSAGE, ex.getMessage());
        verify(loginLogService).recordFailure(null, "ghost", IP, USER_AGENT, AuthService.LOGIN_FAILED_MESSAGE);
        verify(passwordEncoder, never()).matches(any(), any());
    }

    @Test
    void disabledUserRecordsUnavailableReasonButReturnsGenericMessage() {
        SysUser user = activeUser();
        user.setStatus(0);
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(user);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.login(new LoginRequest("alice", "correct-password"), IP, USER_AGENT));

        assertEquals(ResultCode.UNAUTHORIZED, ex.getResultCode());
        assertEquals(AuthService.LOGIN_FAILED_MESSAGE, ex.getMessage());
        verify(loginLogService).recordFailure(7L, "alice", IP, USER_AGENT,
                AuthService.ACCOUNT_UNAVAILABLE_MESSAGE);
        verify(passwordEncoder, never()).matches(any(), any());
        verify(tokenStoreService, never()).issueRefreshToken(any(), any());
    }

    @Test
    void refreshRejectsBlankUnknownReplayedAndUnavailableUsers() {
        BusinessException blank = assertThrows(BusinessException.class, () -> authService.refresh("  "));
        assertEquals(ResultCode.UNAUTHORIZED, blank.getResultCode());
        assertEquals(AuthService.SESSION_INVALID_MESSAGE, blank.getMessage());

        when(tokenStoreService.consumeRefreshToken("replayed-token")).thenReturn(null);
        BusinessException replayed = assertThrows(BusinessException.class,
                () -> authService.refresh(" replayed-token "));
        assertEquals(ResultCode.UNAUTHORIZED, replayed.getResultCode());

        when(tokenStoreService.consumeRefreshToken("disabled-token")).thenReturn(7L);
        SysUser disabled = activeUser();
        disabled.setStatus(0);
        when(userMapper.selectById(7L)).thenReturn(disabled);
        BusinessException disabledEx = assertThrows(BusinessException.class,
                () -> authService.refresh("disabled-token"));
        assertEquals(ResultCode.UNAUTHORIZED, disabledEx.getResultCode());

        when(tokenStoreService.consumeRefreshToken("deleted-token")).thenReturn(8L);
        SysUser deleted = activeUser();
        deleted.setId(8L);
        deleted.setDeleted(1);
        when(userMapper.selectById(8L)).thenReturn(deleted);
        BusinessException deletedEx = assertThrows(BusinessException.class,
                () -> authService.refresh("deleted-token"));
        assertEquals(ResultCode.UNAUTHORIZED, deletedEx.getResultCode());

        verify(jwtTokenService, never()).createAccessToken(any(), any(), any());
        verify(tokenStoreService, never()).issueRefreshToken(any(), any());
    }

    @Test
    void refreshRotatesTokensForActiveUserWithLatestRoles() {
        SysUser user = activeUser();
        when(tokenStoreService.consumeRefreshToken("refresh-1")).thenReturn(7L);
        when(userMapper.selectById(7L)).thenReturn(user);
        when(rbacQueryService.findRoleCodes(7L)).thenReturn(List.of("ADMIN", "MANAGER"));
        when(jwtTokenService.createAccessToken(7L, "alice", List.of("ADMIN", "MANAGER")))
                .thenReturn(new JwtTokenService.IssuedAccessToken("access-2", "jti-2",
                        Instant.now(), Instant.now().plusSeconds(1800), 1800));
        when(jwtTokenService.refreshTokenTtl()).thenReturn(Duration.ofDays(7));
        when(tokenStoreService.issueRefreshToken(7L, Duration.ofDays(7))).thenReturn("refresh-2");
        UserProfile profile = new UserProfile(7L, "alice", "爱丽丝", null, null,
                2L, "研发部", List.of("ADMIN", "MANAGER"));
        when(rbacQueryService.buildUserProfile(user, List.of("ADMIN", "MANAGER"))).thenReturn(profile);

        AuthTokenResponse response = authService.refresh(" refresh-1 ");

        assertEquals("Bearer", response.tokenType());
        assertEquals("access-2", response.accessToken());
        assertEquals("refresh-2", response.refreshToken());
        assertEquals(1800L, response.expiresIn());
        assertEquals(profile, response.user());
        verify(tokenStoreService).consumeRefreshToken("refresh-1");
        verify(tokenStoreService).issueRefreshToken(7L, Duration.ofDays(7));
    }

    @Test
    void logoutNormalizesRefreshTokenAndDelegatesRevocation() {
        Instant expiresAt = Instant.parse("2026-12-25T12:30:00Z");

        authService.logout("jti-1", expiresAt, 7L, " refresh-1 ");
        authService.logout("jti-2", expiresAt, 7L, null);

        verify(tokenStoreService).revokeRefreshToken("refresh-1", 7L);
        verify(tokenStoreService).revokeRefreshToken(null, 7L);
        verify(tokenStoreService).blacklistAccessToken("jti-1", expiresAt);
        verify(tokenStoreService).blacklistAccessToken("jti-2", expiresAt);
    }

    private SysUser activeUser() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setUsername("alice");
        user.setPassword("$2a$10$stored-hash");
        user.setRealName("爱丽丝");
        user.setDeptId(2L);
        user.setStatus(1);
        user.setDeleted(0);
        return user;
    }
}