package com.oa.boot.controller;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 健康检查接口，用于基线验证服务是否正常启动。
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final String applicationName;

    public HealthController(@Value("${spring.application.name:oa}") String applicationName) {
        this.applicationName = applicationName;
    }

    @GetMapping
    public HealthResponse health() {
        return new HealthResponse("UP", applicationName, Instant.now());
    }

    /**
     * 健康检查响应体。
     *
     * @param status    服务状态，正常为 UP
     * @param service   服务名称
     * @param timestamp 响应时间（UTC）
     */
    public record HealthResponse(String status, String service, Instant timestamp) {
    }
}