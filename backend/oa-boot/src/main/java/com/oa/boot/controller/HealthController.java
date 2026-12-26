package com.oa.boot.controller;

import java.time.Instant;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.oa.common.api.Result;

/**
 * 健康检查接口，用于基线验证服务是否正常启动。
 */
@Tag(name = "系统健康检查", description = "服务存活状态检查")
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final String applicationName;

    @Value("${oa.desktop.enabled:false}")
    private boolean desktopMode;

    public HealthController(@Value("${spring.application.name:oa}") String applicationName) {
        this.applicationName = applicationName;
    }

    @Operation(summary = "健康检查", description = "返回服务状态、应用名、是否桌面单 JAR 模式与当前 UTC 时间")
    @GetMapping
    public Result<HealthResponse> health() {
        return Result.ok(new HealthResponse("UP", applicationName, Instant.now(), desktopMode));
    }

    /**
     * 健康检查响应体。
     *
     * @param status    服务状态，正常为 UP
     * @param service   服务名称
     * @param timestamp 响应时间（UTC）
     * @param desktop   是否桌面单 JAR 模式（桌面启动器据此识别已有桌面实例）
     */
    public record HealthResponse(String status, String service, Instant timestamp, boolean desktop) {
    }
}