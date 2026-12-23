package com.oa.boot.controller;

import java.time.LocalDate;

import com.oa.boot.dto.log.LoginLogItem;
import com.oa.boot.dto.log.OperLogItem;
import com.oa.boot.service.LogQueryService;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统日志只读接口：登录日志与操作日志分页查询，受 {@code system:log:list} 按钮权限保护。
 */
@RestController
@RequestMapping("/api/v1/system")
@Validated
@Tag(name = "系统日志", description = "登录日志与操作日志分页查询（受 system:log:list 权限保护）")
@SecurityRequirement(name = "bearerAuth")
public class SystemLogController {

    private final LogQueryService logQueryService;

    public SystemLogController(LogQueryService logQueryService) {
        this.logQueryService = logQueryService;
    }

    @GetMapping("/login-logs")
    @PreAuthorize("hasAuthority('system:log:list')")
    @Operation(summary = "分页查询登录日志",
            description = "需要按钮权限 system:log:list；支持按账号模糊、结果状态与日期区间过滤，按登录时间倒序")
    public Result<PageResult<LoginLogItem>> loginLogs(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "账号长度不能超过 64") String username,
            @RequestParam(required = false) @Min(value = 0, message = "登录结果只能为 0 或 1")
            @Max(value = 1, message = "登录结果只能为 0 或 1") Integer status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(logQueryService.pageLoginLogs(page, size, username, status, startDate, endDate));
    }

    @GetMapping("/oper-logs")
    @PreAuthorize("hasAuthority('system:log:list')")
    @Operation(summary = "分页查询操作日志",
            description = "需要按钮权限 system:log:list；支持按账号、模块、操作类型、结果状态与日期区间过滤，按操作时间倒序")
    public Result<PageResult<OperLogItem>> operLogs(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "账号长度不能超过 64") String username,
            @RequestParam(required = false) @Size(max = 64, message = "模块长度不能超过 64") String module,
            @RequestParam(required = false) @Size(max = 16, message = "操作类型长度不能超过 16") String operType,
            @RequestParam(required = false) @Min(value = 0, message = "操作结果只能为 0 或 1")
            @Max(value = 1, message = "操作结果只能为 0 或 1") Integer status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return Result.ok(logQueryService.pageOperLogs(page, size, username, module, operType, status,
                startDate, endDate));
    }
}