package com.oa.boot.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 认证业务服务：登录校验、令牌签发与轮换、登出注销。
 */
@Service
public class AuthService {

    public static final String LOGIN_FAILED_MESSAGE = "用户名或密码错误";
    public static final String ACCOUNT_UNAVAILABLE_MESSAGE = "账号已停用或不可用";
    public static final String SESSION_INVALID_MESSAGE = "登录状态已失效，请重新登录";
    private static final int LAST_LOGIN_IP_MAX_LENGTH = 45;

    private final SysUserMapper userMapper;
    private final RbacQueryService rbacQueryService;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final TokenStoreService tokenStoreService;
    private final LoginLogService loginLogService;

    public AuthService(SysUserMapper userMapper, RbacQueryService rbacQueryService,
            PasswordEncoder passwordEncoder, JwtTokenService jwtTokenService,
            TokenStoreService tokenStoreService, LoginLogService loginLogService) {
        this.userMapper = userMapper;
        this.rbacQueryService = rbacQueryService;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.tokenStoreService = tokenStoreService;
        this.loginLogService = loginLogService;
    }

    /**
     * 账号密码登录。账号不存在、密码错误、用户被禁用或逻辑删除时返回同一提示，避免账号枚举。
     * 每次登录尝试（成功或失败）都会写入登录日志；登录日志写入失败不影响登录结果。
     *
     * @param request   登录请求
     * @param remoteIp  客户端 IP
     * @param userAgent 客户端 User-Agent
     * @return 令牌与用户资料
     */
    public AuthTokenResponse login(LoginRequest request, String remoteIp, String userAgent) {
        String username = request.username().trim();
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, username)
                .eq(SysUser::getDeleted, 0)
                .last("LIMIT 1"));
        if (user == null) {
            loginLogService.recordFailure(null, username, remoteIp, userAgent, LOGIN_FAILED_MESSAGE);
            throw new BusinessException(ResultCode.UNAUTHORIZED, LOGIN_FAILED_MESSAGE);
        }
        if (!Integer.valueOf(1).equals(user.getStatus())) {
            loginLogService.recordFailure(user.getId(), username, remoteIp, userAgent,
                    ACCOUNT_UNAVAILABLE_MESSAGE);
            throw new BusinessException(ResultCode.UNAUTHORIZED, LOGIN_FAILED_MESSAGE);
        }
        if (user.getPassword() == null || !passwordEncoder.matches(request.password(), user.getPassword())) {
            loginLogService.recordFailure(user.getId(), username, remoteIp, userAgent, LOGIN_FAILED_MESSAGE);
            throw new BusinessException(ResultCode.UNAUTHORIZED, LOGIN_FAILED_MESSAGE);
        }

        userMapper.update(null, Wrappers.<SysUser>lambdaUpdate()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getLastLoginAt, LocalDateTime.now())
                .set(SysUser::getLastLoginIp, truncateIp(remoteIp)));

        AuthTokenResponse response = issueTokens(user, rbacQueryService.findRoleCodes(user.getId()));
        loginLogService.recordSuccess(user.getId(), user.getUsername(), remoteIp, userAgent);
        return response;
    }

    /**
     * 使用一次性刷新令牌换取新令牌对；旧刷新令牌被原子消费，重放将失败。
     *
     * @param refreshToken 原刷新令牌
     * @return 新令牌与最新用户资料
     */
    public AuthTokenResponse refresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, SESSION_INVALID_MESSAGE);
        }
        Long userId = tokenStoreService.consumeRefreshToken(refreshToken.trim());
        if (userId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, SESSION_INVALID_MESSAGE);
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null
                || !Integer.valueOf(0).equals(user.getDeleted())
                || !Integer.valueOf(1).equals(user.getStatus())) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, SESSION_INVALID_MESSAGE);
        }
        return issueTokens(user, rbacQueryService.findRoleCodes(user.getId()));
    }

    /**
     * 退出登录：撤销当前刷新令牌并将访问令牌加入黑名单。
     *
     * @param jti          当前访问令牌 ID
     * @param expiresAt    当前访问令牌过期时间
     * @param userId       当前用户 ID
     * @param refreshToken 当前刷新令牌
     */
    public void logout(String jti, Instant expiresAt, Long userId, String refreshToken) {
        tokenStoreService.revokeRefreshToken(refreshToken == null ? null : refreshToken.trim(), userId);
        tokenStoreService.blacklistAccessToken(jti, expiresAt);
    }

    private AuthTokenResponse issueTokens(SysUser user, List<String> roles) {
        List<String> safeRoles = roles == null ? List.of() : List.copyOf(roles);
        JwtTokenService.IssuedAccessToken accessToken = jwtTokenService.createAccessToken(
                user.getId(), user.getUsername(), safeRoles);
        String refreshToken = tokenStoreService.issueRefreshToken(
                user.getId(), jwtTokenService.refreshTokenTtl());

        UserProfile profile = rbacQueryService.buildUserProfile(user, safeRoles);
        return new AuthTokenResponse(
                "Bearer", accessToken.token(), refreshToken, accessToken.expiresInSeconds(), profile);
    }

    private String truncateIp(String remoteIp) {
        if (remoteIp == null || remoteIp.isBlank()) {
            return null;
        }
        return remoteIp.length() <= LAST_LOGIN_IP_MAX_LENGTH
                ? remoteIp
                : remoteIp.substring(0, LAST_LOGIN_IP_MAX_LENGTH);
    }
}