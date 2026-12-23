package com.oa.boot.dto.auth;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 当前登录用户上下文：基础资料与权限标识集合。
 */
@Schema(description = "当前登录用户上下文")
public record CurrentUserResponse(
        @Schema(description = "用户资料（含启用角色编码）") UserProfile user,
        @Schema(description = "权限标识列表（角色菜单/按钮权限并集）") List<String> permissions) {
}