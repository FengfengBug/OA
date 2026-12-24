package com.oa.boot.notification;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 实时通知（SSE）配置项（Task6.5）。
 *
 * <p>默认值兼顾单机演示与小型部署：单用户最多 5 条并发流、最近 50 条通知回放 2 分钟、
 * 20 秒心跳一次、连接最长保持 30 分钟（到期后前端自动重连并携带 Last-Event-ID 续传）。</p>
 */
@Component
@ConfigurationProperties(prefix = "oa.notification")
public class NotificationProperties {

    /** 单条 SSE 连接超时时间 */
    private Duration sseTimeout = Duration.ofMinutes(30);

    /** 心跳发送间隔 */
    private Duration heartbeatInterval = Duration.ofSeconds(20);

    /** 断线回放缓冲有效期 */
    private Duration replayTtl = Duration.ofMinutes(2);

    /** 单用户最大并发连接数，超出时淘汰最旧连接 */
    private int maxConnectionsPerUser = 5;

    /** 单用户回放缓冲最大条数 */
    private int replayBufferSize = 50;

    public Duration getSseTimeout() {
        return sseTimeout;
    }

    public void setSseTimeout(Duration sseTimeout) {
        this.sseTimeout = sseTimeout;
    }

    public Duration getHeartbeatInterval() {
        return heartbeatInterval;
    }

    public void setHeartbeatInterval(Duration heartbeatInterval) {
        this.heartbeatInterval = heartbeatInterval;
    }

    public Duration getReplayTtl() {
        return replayTtl;
    }

    public void setReplayTtl(Duration replayTtl) {
        this.replayTtl = replayTtl;
    }

    public int getMaxConnectionsPerUser() {
        return maxConnectionsPerUser;
    }

    public void setMaxConnectionsPerUser(int maxConnectionsPerUser) {
        this.maxConnectionsPerUser = maxConnectionsPerUser;
    }

    public int getReplayBufferSize() {
        return replayBufferSize;
    }

    public void setReplayBufferSize(int replayBufferSize) {
        this.replayBufferSize = replayBufferSize;
    }
}