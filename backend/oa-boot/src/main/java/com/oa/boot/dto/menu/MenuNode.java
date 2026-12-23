package com.oa.boot.dto.menu;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 菜单树节点。
 *
 * <p>用户路由菜单接口仅返回可见目录（M）与菜单（C），不含按钮（F）；
 * 系统菜单只读接口返回全部启用节点（含按钮与隐藏节点）。</p>
 */
@Schema(description = "菜单树节点")
public record MenuNode(
        @Schema(description = "菜单 ID") Long id,
        @Schema(description = "父菜单 ID，0 表示根") Long parentId,
        @Schema(description = "菜单名称") String name,
        @Schema(description = "类型：M 目录 / C 菜单 / F 按钮") String type,
        @Schema(description = "前端路由路径") String path,
        @Schema(description = "前端组件标识") String component,
        @Schema(description = "重定向路径") String redirect,
        @Schema(description = "权限标识") String permission,
        @Schema(description = "图标名称") String icon,
        @Schema(description = "排序值") Integer sortOrder,
        @Schema(description = "是否可见：1 显示 / 0 隐藏") Integer visible,
        @Schema(description = "子节点") List<MenuNode> children) {
}