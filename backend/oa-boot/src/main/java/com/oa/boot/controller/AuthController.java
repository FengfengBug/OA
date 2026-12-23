package com.oa.boot.controller;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.oa.boot.audit.ClientRequestInfo;
import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.CurrentUserResponse;
import com.oa.boot.dto.auth.LoginRequest;
import com.oa.boot.dto.auth.LogoutRequest;
import com.oa.boot.dto.auth.RefreshRequest;
import com.oa.boot.dto.menu.MenuNode;
import com.oa.boot.service.AuthService;
import com.oa.boot.service.RbacQueryService;
import com.oa.common.api.Result;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：登录、刷新令牌、退出登录、当前用户上下文与动态菜单。
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "认证管理", description = "账号密码登录、刷新令牌轮换、退出登录注销、当前用户与动态菜单")
public class AuthController {

    private final AuthService authService;
    private final RbacQueryService rbacQueryService;

    public AuthController(AuthService authService, RbacQueryService rbacQueryService) {
        this.authService = authService;
        this.rbacQueryService = rbacQueryService;
    }

    @PostMapping("/login")
    @Operation(summary = "账号密码登录", description = "校验账号密码，返回访问令牌（JWT）与一次性刷新令牌")
    public Result<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest) {
        ClientRequestInfo requestInfo = ClientRequestInfo.from(servletRequest);
        return Result.ok(authService.login(request, requestInfo.ip(), requestInfo.userAgent()));
    }

    @PostMapping("/refresh")
    @OperationLog(module = "认证管理", operation = "刷新令牌", type = OperationType.REFRESH)
    @Operation(summary = "刷新令牌", description = "使用一次性刷新令牌换取新的访问令牌与刷新令牌，旧刷新令牌立即失效")
    public Result<AuthTokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return Result.ok(authService.refresh(request.refreshToken()));
    }

    @PostMapping("/logout")
    @OperationLog(module = "认证管理", operation = "退出登录", type = OperationType.LOGOUT)
    @Operation(summary = "退出登录", description = "需携带有效访问令牌；撤销刷新令牌并将当前访问令牌加入黑名单")
    @SecurityRequirement(name = "bearerAuth")
    public Result<Void> logout(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody LogoutRequest request) {
        Long userId = Long.valueOf(jwt.getSubject());
        authService.logout(jwt.getId(), jwt.getExpiresAt(), userId, request.refreshToken());
        return Result.ok(null, "已退出登录");
    }

    @GetMapping("/me")
    @Operation(summary = "当前登录用户上下文",
            description = "实时查询当前用户资料、启用角色与权限标识集合（角色/按钮权限变更立即生效）")
    @SecurityRequirement(name = "bearerAuth")
    public Result<CurrentUserResponse> me(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return Result.ok(rbacQueryService.loadCurrentUser(userId));
    }

    @GetMapping("/menus")
    @Operation(summary = "当前用户动态菜单树",
            description = "返回当前用户经启用角色获授的可见目录（M）与菜单（C）树；按钮（F）权限通过 /auth/me 下发")
    @SecurityRequirement(name = "bearerAuth")
    public Result<List<MenuNode>> menus(@AuthenticationPrincipal Jwt jwt) {
        Long userId = Long.valueOf(jwt.getSubject());
        return Result.ok(rbacQueryService.findUserMenuTree(userId));
    }
}