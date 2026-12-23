package com.oa.boot.controller;

import java.util.List;

import com.oa.boot.dto.menu.MenuNode;
import com.oa.boot.service.RbacQueryService;
import com.oa.common.api.Result;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统菜单只读接口：受按钮级权限标识保护，同时用于验证方法级鉴权与 403 统一响应。
 */
@RestController
@RequestMapping("/api/v1/system/menus")
@Tag(name = "系统菜单", description = "系统菜单只读查询（受 system:menu:list 按钮权限保护）")
@SecurityRequirement(name = "bearerAuth")
public class SystemMenuController {

    private final RbacQueryService rbacQueryService;

    public SystemMenuController(RbacQueryService rbacQueryService) {
        this.rbacQueryService = rbacQueryService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:menu:list')")
    @OperationLog(module = "系统菜单", operation = "查询全部启用菜单树",
            type = OperationType.QUERY, saveParams = false)
    @Operation(summary = "查询全部启用菜单树",
            description = "需要按钮权限 system:menu:list；返回全部启用目录、菜单、按钮与隐藏节点，按 sort_order、id 排序")
    public Result<List<MenuNode>> listMenus() {
        return Result.ok(rbacQueryService.findAllMenuTree());
    }
}