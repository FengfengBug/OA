package com.oa.boot.notification;

/**
 * SSE {@code heartbeat} 事件载荷。
 */
public record NotificationHeartbeatPayload(String time) {
}