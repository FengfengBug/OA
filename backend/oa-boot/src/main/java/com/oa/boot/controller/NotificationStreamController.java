package com.oa.boot.controller;

import com.oa.boot.notification.RealtimeNotificationHub;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 实时通知 SSE 接口（Task6.5）。
 *
 * <p>仅要求已登录，任意启用用户都可订阅自己的通知流；不写操作日志。响应为长连接
 * {@code text/event-stream}，事件类型包括 {@code connected}、{@code notification} 与
 * {@code heartbeat}。断线重连可携带 {@code Last-Event-ID} 回放缓冲期内遗漏的通知。</p>
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "实时通知", description = "当前用户 SSE 实时审批通知流")
@SecurityRequirement(name = "bearerAuth")
public class NotificationStreamController {

    private final RealtimeNotificationHub notificationHub;

    public NotificationStreamController(RealtimeNotificationHub notificationHub) {
        this.notificationHub = notificationHub;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "订阅实时通知流",
            description = "返回 text/event-stream 长连接；事件包括 connected（连接与心跳间隔）、"
                    + "notification（实时通知 JSON）与 heartbeat（心跳）。支持 Last-Event-ID 断线续传。")
    public SseEmitter stream(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventIdHeader,
            HttpServletResponse response) {
        long userId = currentUserId(jwt);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        return notificationHub.subscribe(userId, lastEventIdHeader);
    }

    private long currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        try {
            long userId = Long.parseLong(jwt.getSubject().trim());
            if (userId <= 0) {
                throw new NumberFormatException("non-positive");
            }
            return userId;
        } catch (NumberFormatException ex) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未获取到有效的当前登录用户");
        }
    }
}