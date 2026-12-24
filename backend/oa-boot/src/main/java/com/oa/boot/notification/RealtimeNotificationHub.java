package com.oa.boot.notification;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import tools.jackson.databind.json.JsonMapper;

/**
 * 用户级实时通知中心（Task6.5）：维护 SSE 连接、每用户有界回放缓冲与心跳。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>不引入外部消息中间件，基于当前单体部署在 JVM 内按用户 ID 维护频道；多实例部署时可替换为
 *       Redis Pub/Sub 广播，本类接口保持收口。</li>
 *   <li>每个通知拥有全局递增序号 {@code ntf-<seq>}，同时作为 SSE 事件 id；客户端断线重连携带
 *       {@code Last-Event-ID} 时，按序号回放缓冲期内遗漏的通知，避免重复或丢失。</li>
 *   <li>单用户并发连接数有上限（默认 5），超出时淘汰最旧连接；心跳通过独立守护线程按配置间隔发送，
 *       心跳发送失败即清理死连接。</li>
 *   <li>通知只保留最近一段时间的会话级回放，不持久化；完整持久化消息中心由后续 Task7.1 提供。</li>
 * </ul>
 */
@Component
public class RealtimeNotificationHub {

    private static final Logger log = LoggerFactory.getLogger(RealtimeNotificationHub.class);

    private static final String EVENT_CONNECTED = "connected";
    private static final String EVENT_NOTIFICATION = "notification";
    private static final String EVENT_HEARTBEAT = "heartbeat";
    private static final String EVENT_ID_PREFIX = "ntf-";
    private static final MediaType JSON_UTF8 = new MediaType("application", "json", StandardCharsets.UTF_8);

    private final NotificationProperties properties;
    private final JsonMapper jsonMapper;
    private final AtomicLong sequence = new AtomicLong(0);
    private final Map<Long, UserChannel> channels = new ConcurrentHashMap<>();
    private final Map<String, ClientConnection> connectionsById = new ConcurrentHashMap<>();

    private ScheduledExecutorService heartbeatExecutor;

    public RealtimeNotificationHub(NotificationProperties properties, JsonMapper jsonMapper) {
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 为指定用户订阅实时通知流。
     *
     * @param userId      当前登录用户 ID
     * @param lastEventId 客户端上次收到的事件 id（可为空）
     */
    public SseEmitter subscribe(long userId, String lastEventId) {
        if (userId <= 0) {
            throw new IllegalArgumentException("实时通知订阅用户 ID 必须为正整数");
        }
        SseEmitter emitter = newEmitter();
        attach(userId, emitter, lastEventId);
        return emitter;
    }

    /**
     * 创建 SSE 发射器，便于测试替换。
     */
    protected SseEmitter newEmitter() {
        long timeout = Math.max(1_000L, properties.getSseTimeout().toMillis());
        return new SseEmitter(timeout);
    }

    SseEmitter attach(long userId, SseEmitter emitter, String lastEventId) {
        UserChannel channel = channels.computeIfAbsent(userId, key -> new UserChannel());
        ClientConnection connection = new ClientConnection(UUID.randomUUID().toString(), userId, emitter);
        int maxConnections = Math.max(1, properties.getMaxConnectionsPerUser());
        List<ClientConnection> evicted = new ArrayList<>();
        synchronized (channel) {
            while (channel.connections.size() >= maxConnections) {
                ClientConnection oldest = channel.connections.pollFirst();
                if (oldest == null) {
                    break;
                }
                oldest.active.set(false);
                connectionsById.remove(oldest.id);
                evicted.add(oldest);
            }
            channel.connections.addLast(connection);
        }
        connectionsById.put(connection.id, connection);

        emitter.onCompletion(() -> unregister(connection));
        emitter.onTimeout(() -> {
            unregister(connection);
            completeEmitter(emitter);
        });
        emitter.onError(exception -> unregister(connection));
        for (ClientConnection old : evicted) {
            completeEmitter(old.emitter);
        }

        int heartbeatSeconds = heartbeatIntervalSeconds();
        String connectedJson = writeJson(new NotificationConnectedPayload(
                connection.id,
                userId,
                heartbeatSeconds,
                Instant.now().toString(),
                replayBufferSize()));
        sendToConnection(connection, EVENT_CONNECTED, null, connectedJson);

        Long lastSeq = parseEventSeq(lastEventId);
        if (lastSeq != null) {
            Instant cutoff = Instant.now().minus(nonNegative(properties.getReplayTtl()));
            List<BufferedNotification> replay;
            synchronized (channel) {
                replay = channel.buffer.stream()
                        .filter(item -> item.seq > lastSeq && !item.createdAt.isBefore(cutoff))
                        .toList();
            }
            for (BufferedNotification item : replay) {
                sendToConnection(connection, item.eventName, item.eventId, item.json);
            }
        }
        return emitter;
    }

    /**
     * 向指定用户发布一条实时通知；无在线连接时仍写入回放缓冲，供短时间断线重连补发。
     */
    public RealtimeNotification publish(long userId, NotificationDraft draft) {
        if (userId <= 0 || draft == null) {
            return null;
        }
        long seq = sequence.incrementAndGet();
        String eventId = EVENT_ID_PREFIX + seq;
        Instant now = Instant.now();
        RealtimeNotification notification = new RealtimeNotification(
                eventId,
                draft.type(),
                draft.title() == null || draft.title().isBlank() ? "流程通知" : draft.title(),
                draft.description() == null ? "" : draft.description(),
                normalizeTone(draft.tone()),
                now.toString(),
                draft.processInstanceId(),
                draft.processDefinitionKey(),
                draft.businessKey(),
                draft.taskId(),
                draft.taskName(),
                draft.actionLabel(),
                draft.actionUrl());
        String json = writeJson(notification);
        BufferedNotification buffered = new BufferedNotification(seq, EVENT_NOTIFICATION, eventId, json, now);

        UserChannel channel = channels.computeIfAbsent(userId, key -> new UserChannel());
        List<ClientConnection> targets;
        synchronized (channel) {
            channel.buffer.addLast(buffered);
            int maxBuffer = replayBufferSize();
            while (channel.buffer.size() > maxBuffer) {
                channel.buffer.removeFirst();
            }
            trimExpired(channel.buffer, now);
            targets = new ArrayList<>(channel.connections);
        }
        for (ClientConnection connection : targets) {
            sendToConnection(connection, EVENT_NOTIFICATION, eventId, json);
        }
        return notification;
    }

    /**
     * 向所有在线连接发送一次心跳（可由定时任务或测试直接触发）。
     */
    void heartbeatNow() {
        if (connectionsById.isEmpty()) {
            return;
        }
        String json = writeJson(new NotificationHeartbeatPayload(Instant.now().toString()));
        for (ClientConnection connection : List.copyOf(connectionsById.values())) {
            sendToConnection(connection, EVENT_HEARTBEAT, null, json);
        }
        cleanupIdleChannels();
    }

    @PostConstruct
    void startHeartbeat() {
        Duration interval = nonNegative(properties.getHeartbeatInterval());
        long intervalMillis = Math.max(1_000L, interval.toMillis());
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "oa-notification-heartbeat");
            thread.setDaemon(true);
            return thread;
        };
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor(factory);
        heartbeatExecutor.scheduleWithFixedDelay(this::heartbeatSafely, intervalMillis, intervalMillis,
                TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stopHeartbeat() {
        if (heartbeatExecutor != null) {
            heartbeatExecutor.shutdownNow();
            heartbeatExecutor = null;
        }
    }

    private void heartbeatSafely() {
        try {
            heartbeatNow();
        } catch (RuntimeException ex) {
            log.warn("实时通知心跳发送失败: {}", ex.getMessage());
        }
    }

    private void cleanupIdleChannels() {
        channels.entrySet().removeIf(entry -> {
            UserChannel channel = entry.getValue();
            synchronized (channel) {
                return channel.connections.isEmpty() && channel.buffer.isEmpty();
            }
        });
    }

    /**
     * 实际向 SSE 连接发送事件；测试子类可重写以在不启动容器的情况下录制事件。
     */
    protected void dispatch(String connectionId, String eventName, String eventId, String json) {
        ClientConnection connection = connectionsById.get(connectionId);
        if (connection == null || !connection.active.get()) {
            return;
        }
        SseEmitter.SseEventBuilder builder = SseEmitter.event().name(eventName);
        if (eventId != null && !eventId.isBlank()) {
            builder.id(eventId);
        }
        builder.data(json, JSON_UTF8);
        try {
            connection.emitter.send(builder);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    protected void completeEmitter(SseEmitter emitter) {
        try {
            emitter.complete();
        } catch (RuntimeException ignored) {
            // 连接已关闭或超时，忽略重复完成
        }
    }

    private void sendToConnection(ClientConnection connection, String eventName, String eventId, String json) {
        if (connection == null || !connection.active.get()) {
            return;
        }
        synchronized (connection) {
            if (!connection.active.get()) {
                return;
            }
            try {
                dispatch(connection.id, eventName, eventId, json);
            } catch (RuntimeException ex) {
                log.debug("实时通知连接发送失败，移除连接: connectionId={}, reason={}",
                        connection.id, ex.getMessage());
                unregister(connection);
                completeEmitter(connection.emitter);
            }
        }
    }

    private void unregister(ClientConnection connection) {
        if (connection == null || !connection.active.compareAndSet(true, false)) {
            return;
        }
        connectionsById.remove(connection.id);
        UserChannel channel = channels.get(connection.userId);
        if (channel != null) {
            synchronized (channel) {
                channel.connections.remove(connection);
            }
        }
    }

    private void trimExpired(Deque<BufferedNotification> buffer, Instant now) {
        Instant cutoff = now.minus(nonNegative(properties.getReplayTtl()));
        while (!buffer.isEmpty() && buffer.peekFirst().createdAt.isBefore(cutoff)) {
            buffer.removeFirst();
        }
    }

    private int heartbeatIntervalSeconds() {
        Duration interval = nonNegative(properties.getHeartbeatInterval());
        return (int) Math.max(1L, interval.toSeconds());
    }

    private int replayBufferSize() {
        return Math.max(1, properties.getReplayBufferSize());
    }

    private Duration nonNegative(Duration value) {
        return value == null || value.isNegative() ? Duration.ZERO : value;
    }

    private String normalizeTone(String tone) {
        if (tone == null) {
            return "info";
        }
        return switch (tone) {
            case "success", "warning", "danger", "info" -> tone;
            default -> "info";
        };
    }

    private Long parseEventSeq(String eventId) {
        if (eventId == null || eventId.isBlank()) {
            return null;
        }
        String trimmed = eventId.trim();
        if (!trimmed.startsWith(EVENT_ID_PREFIX)) {
            return null;
        }
        try {
            long seq = Long.parseLong(trimmed.substring(EVENT_ID_PREFIX.length()));
            return seq >= 0 ? seq : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String writeJson(Object payload) {
        try {
            return jsonMapper.writeValueAsString(payload);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("实时通知序列化失败", ex);
        }
    }

    private static final class UserChannel {
        private final Deque<ClientConnection> connections = new ArrayDeque<>();
        private final Deque<BufferedNotification> buffer = new ArrayDeque<>();
    }

    private static final class ClientConnection {
        private final String id;
        private final long userId;
        private final SseEmitter emitter;
        private final AtomicBoolean active = new AtomicBoolean(true);

        private ClientConnection(String id, long userId, SseEmitter emitter) {
            this.id = id;
            this.userId = userId;
            this.emitter = emitter;
        }
    }

    private record BufferedNotification(long seq, String eventName, String eventId, String json, Instant createdAt) {
    }
}