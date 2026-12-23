package com.oa.boot.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.LoginRequest;
import com.oa.boot.dto.auth.UserProfile;
import com.oa.boot.security.JwtTokenService;
import com.oa.boot.security.TokenStoreService;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.system.entity.SysDept;
import com.oa.system.entity.SysUser;
import com.oa.system.mapper.SysDeptMapper;
import com.oa.system.mapper.SysRoleMapper;
import com.oa.system.mapper.SysUserMapper;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 认证业务服务：登录校验、令牌签发与轮换、登出注销。
 */
@Service
public class AuthService {

    public static final String LOGIN_FAILED_MESSAGE = "用户名或密码错误";
    public static final String SESSION_INVALID_MESSAGE = "登录状态已失效，请重新登录";
    private static final int LAST_LOGIN_IP_MAX_LENGTH = 45;

    private final SysUserMapper userMapper;
    private final SysDeptMapper deptMapper;
    private final SysRoleMapper roleMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;
    private final TokenStoreService tokenStoreService;

    public AuthService(SysUserMapper userMapper, SysDeptMapper deptMapper, SysRoleMapper roleMapper,
            PasswordEncoder passwordEncoder, JwtTokenService jwtTokenService,
            TokenStoreService tokenStoreService) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.roleMapper = roleMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
        this.tokenStoreService = tokenStoreService;
    }

    /**
     * 账号密码登录。账号不存在、密码错误、用户被禁用或逻辑删除时返回同一提示，避免账号枚举。
     *
     * @param request  登录请求
     * @param remoteIp 客户端 IP
     * @return 令牌与用户资料
     */
    public AuthTokenResponse login(LoginRequest request, String remoteIp) {
        String username = request.username().trim();
        SysUser user = userMapper.selectOne(Wrappers.<SysUser>lambdaQuery()
                .eq(SysUser::getUsername, username)
                .eq(SysUser::getDeleted, 0)
                .last("LIMIT 1"));
        if (user == null
                || !Integer.valueOf(1).equals(user.getStatus())
                || user.getPassword() == null
                || !passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, LOGIN_FAILED_MESSAGE);
        }

        userMapper.update(null, Wrappers.<SysUser>lambdaUpdate()
                .eq(SysUser::getId, user.getId())
                .set(SysUser::getLastLoginAt, LocalDateTime.now())
                .set(SysUser::getLastLoginIp, truncateIp(remoteIp)));

        return issueTokens(user, loadRoleCodes(user.getId()));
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
        return issueTokens(user, loadRoleCodes(user.getId()));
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

        SysDept dept = user.getDeptId() == null ? null : deptMapper.selectById(user.getDeptId());
        String deptName = dept == null || Integer.valueOf(1).equals(dept.getDeleted())
                ? null
                : dept.getDeptName();
        UserProfile profile = new UserProfile(
                user.getId(),
                user.getUsername(),
                user.getRealName(),
                user.getNickname(),
                user.getAvatarUrl(),
                user.getDeptId(),
                deptName,
                safeRoles);
        return new AuthTokenResponse(
                "Bearer", accessToken.token(), refreshToken, accessToken.expiresInSeconds(), profile);
    }

    private List<String> loadRoleCodes(Long userId) {
        List<String> roleCodes = roleMapper.selectRoleCodesByUserId(userId);
        return roleCodes == null ? List.of() : roleCodes.stream()
                .filter(code -> code != null && !code.isBlank())
                .toList();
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