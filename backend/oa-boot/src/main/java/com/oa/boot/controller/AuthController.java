package com.oa.boot.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.LoginRequest;
import com.oa.boot.dto.auth.LogoutRequest;
import com.oa.boot.dto.auth.RefreshRequest;
import com.oa.boot.service.AuthService;
import com.oa.common.api.Result;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：登录、刷新令牌、退出登录。
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "认证管理", description = "账号密码登录、刷新令牌轮换、退出登录注销")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "账号密码登录", description = "校验账号密码，返回访问令牌（JWT）与一次性刷新令牌")
    public Result<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest) {
        return Result.ok(authService.login(request, servletRequest.getRemoteAddr()));
    }

    @PostMapping("/refresh")
    @Operation(summary = "刷新令牌", description = "使用一次性刷新令牌换取新的访问令牌与刷新令牌，旧刷新令牌立即失效")
    public Result<AuthTokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return Result.ok(authService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    @Operation(summary = "退出登录", description = "需携带有效访问令牌；撤销刷新令牌并将当前访问令牌加入黑名单")
    @SecurityRequirement(name = "bearerAuth")
    public Result<Void> logout(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody LogoutRequest request) {
        Long userId = Long.valueOf(jwt.getSubject());
        authService.logout(jwt.getId(), jwt.getExpiresAt(), userId, request.refreshToken());
        return Result.ok(null, "已退出登录");
    }
}