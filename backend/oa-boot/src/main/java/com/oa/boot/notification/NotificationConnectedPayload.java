package com.oa.boot.notification;

/**
 * SSE {@code connected} 事件载荷：告知客户端连接标识、心跳间隔与服务器时间。
 */
public record NotificationConnectedPayload(
        String connectionId,
        long userId,
        int heartbeatIntervalSeconds,
        String serverTime,
        int replayBufferSize) {
}