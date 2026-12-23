package com.oa.boot.dto.auth;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 当前登录用户资料（不含密码等敏感字段）。
 */
@Schema(description = "当前登录用户资料")
public record UserProfile(
        @Schema(description = "用户 ID") Long id,
        @Schema(description = "登录账号") String username,
        @Schema(description = "真实姓名") String realName,
        @Schema(description = "昵称") String nickname,
        @Schema(description = "头像地址") String avatarUrl,
        @Schema(description = "所属部门 ID") Long deptId,
        @Schema(description = "所属部门名称") String deptName,
        @Schema(description = "启用角色编码列表") List<String> roles) {
}