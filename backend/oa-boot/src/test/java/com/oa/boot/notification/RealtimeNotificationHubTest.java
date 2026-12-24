package com.oa.boot.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 实时通知 Hub 单元测试：连接管理、发布推送、断线回放、容量淘汰、心跳与死连接清理。
 */
class RealtimeNotificationHubTest {

    private final JsonMapper jsonMapper = new JsonMapper();

    @Test
    void publishSendsConnectedAndNotificationEventsToAllConnections() {
        NotificationProperties properties = new NotificationProperties();
        properties.setHeartbeatInterval(Duration.ofSeconds(5));
        RecordingHub hub = new RecordingHub(properties);
        SseEmitter first = new SseEmitter(60_000L);
        SseEmitter second = new SseEmitter(60_000L);

        hub.attach(7L, first, null);
        hub.attach(7L, second, null);

        List<Sent> connected = hub.eventsOfType("connected");
        assertEquals(2, connected.size());
        for (Sent sent : connected) {
            JsonNode payload = jsonMapper.readTree(sent.json());
            assertEquals(7L, payload.path("userId").asLong());
            assertEquals(5, payload.path("heartbeatIntervalSeconds").asInt());
            assertEquals(50, payload.path("replayBufferSize").asInt());
            assertFalse(payload.path("connectionId").asString().isBlank());
            assertNotNull(Instant.parse(payload.path("serverTime").asString()));
        }

        RealtimeNotification notification = hub.publish(7L, new NotificationDraft(
                "TASK_CREATED", "新待办 · 请假申请", "周儒垚 将「部门审批」分配给你（单号 LV-1），请及时处理。",
                "warning", "pid-1", "leaveFlow", "LV-1", "task-1", "部门审批", "前往审批中心", "/approvals"));

        assertNotNull(notification);
        assertTrue(notification.id().startsWith("ntf-"));
        assertEquals("warning", notification.tone());
        assertNotNull(Instant.parse(notification.occurredAt()));
        assertTrue(hub.completedEmitters.isEmpty());

        List<Sent> notifications = hub.eventsOfType("notification");
        assertEquals(2, notifications.size());
        for (Sent sent : notifications) {
            assertEquals(notification.id(), sent.eventId());
            JsonNode payload = jsonMapper.readTree(sent.json());
            assertEquals(notification.id(), payload.path("id").asString());
            assertEquals("TASK_CREATED", payload.path("type").asString());
            assertEquals("新待办 · 请假申请", payload.path("title").asString());
            assertTrue(payload.path("description").asString().contains("部门审批"));
            assertEquals("warning", payload.path("tone").asString());
            assertEquals("leaveFlow", payload.path("processDefinitionKey").asString());
            assertEquals("LV-1", payload.path("businessKey").asString());
            assertEquals("task-1", payload.path("taskId").asString());
            assertEquals("/approvals", payload.path("actionUrl").asString());
        }
        assertTrue(notifications.stream().map(Sent::eventId).distinct().count() == 1);
        assertTrue(notification.id().equals("ntf-1") || notification.id().compareTo("ntf-0") > 0);
    }

    @Test
    void replaysMissedNotificationsAfterLastEventIdWithBoundedBuffer() {
        NotificationProperties properties = new NotificationProperties();
        properties.setReplayBufferSize(2);
        RecordingHub hub = new RecordingHub(properties);
        hub.attach(8L, new SseEmitter(60_000L), null);

        RealtimeNotification first = hub.publish(8L, draft("第一条"));
        hub.publish(8L, draft("第二条"));
        RealtimeNotification third = hub.publish(8L, draft("第三条"));

        SseEmitter reconnected = new SseEmitter(60_000L);
        hub.attach(8L, reconnected, first.id());

        List<Sent> connected = hub.eventsOfType("connected");
        assertEquals(2, connected.size());
        String reconnectedId = jsonMapper.readTree(connected.get(1).json()).path("connectionId").asString();

        List<Sent> replayed = hub.eventsFor(reconnectedId, "notification");
        assertEquals(2, replayed.size());
        assertEquals(2, replayed.stream().map(Sent::eventId).distinct().count());
        List<String> titles = new ArrayList<>();
        for (Sent sent : replayed) {
            titles.add(jsonMapper.readTree(sent.json()).path("title").asString());
        }
        assertTrue(titles.contains("第二条"));
        assertTrue(titles.contains("第三条"));
        assertTrue(replayed.stream().anyMatch(sent -> sent.eventId().equals(third.id())));
        assertFalse(titles.contains("第一条"));
    }

    @Test
    void replaysNothingWhenBufferExpiredOrLastEventIdMalformed() {
        NotificationProperties properties = new NotificationProperties();
        properties.setReplayTtl(Duration.ZERO);
        RecordingHub hub = new RecordingHub(properties);
        RealtimeNotification notification = hub.publish(11L, draft("过期通知"));
        assertNotNull(notification);

        SseEmitter expired = new SseEmitter(60_000L);
        hub.attach(11L, expired, "ntf-0");
        assertEquals(1, hub.eventsOfType("connected").size());
        assertTrue(hub.eventsOfType("notification").isEmpty());

        properties.setReplayTtl(Duration.ofMinutes(2));
        RecordingHub hub2 = new RecordingHub(properties);
        RealtimeNotification fresh = hub2.publish(12L, draft("未过期"));
        hub2.attach(12L, new SseEmitter(60_000L), "bad-id");
        assertEquals(1, hub2.eventsOfType("connected").size());
        assertTrue(hub2.eventsOfType("notification").isEmpty());

        hub2.attach(12L, new SseEmitter(60_000L), "ntf-0");
        List<Sent> replayed = hub2.eventsOfType("notification");
        assertEquals(1, replayed.size());
        assertEquals(fresh.id(), replayed.getFirst().eventId());
    }

    @Test
    void evictsOldestConnectionWhenPerUserLimitExceeded() {
        NotificationProperties properties = new NotificationProperties();
        properties.setMaxConnectionsPerUser(2);
        RecordingHub hub = new RecordingHub(properties);
        SseEmitter first = new SseEmitter(60_000L);
        SseEmitter second = new SseEmitter(60_000L);
        SseEmitter third = new SseEmitter(60_000L);

        hub.attach(9L, first, null);
        hub.attach(9L, second, null);
        hub.attach(9L, third, null);

        assertEquals(List.of(first), hub.completedEmitters);
        List<Sent> connected = hub.eventsOfType("connected");
        String firstId = jsonMapper.readTree(connected.get(0).json()).path("connectionId").asString();
        String secondId = jsonMapper.readTree(connected.get(1).json()).path("connectionId").asString();
        String thirdId = jsonMapper.readTree(connected.get(2).json()).path("connectionId").asString();

        hub.publish(9L, draft("仅在线连接收到"));
        List<Sent> notifications = hub.eventsOfType("notification");
        assertEquals(2, notifications.size());
        assertTrue(hub.eventsFor(firstId, "notification").isEmpty());
        assertEquals(1, hub.eventsFor(secondId, "notification").size());
        assertEquals(1, hub.eventsFor(thirdId, "notification").size());
    }

    @Test
    void heartbeatBroadcastsAndRemovesFailingConnections() {
        NotificationProperties properties = new NotificationProperties();
        RecordingHub hub = new RecordingHub(properties);
        SseEmitter alive = new SseEmitter(60_000L);
        SseEmitter broken = new SseEmitter(60_000L);
        hub.attach(15L, alive, null);
        hub.attach(15L, broken, null);
        List<Sent> connected = hub.eventsOfType("connected");
        String brokenConnectionId = jsonMapper.readTree(connected.get(1).json()).path("connectionId").asString();
        String aliveConnectionId = jsonMapper.readTree(connected.get(0).json()).path("connectionId").asString();
        hub.failingConnectionIds.add(brokenConnectionId);

        hub.heartbeatNow();

        List<Sent> beats = hub.eventsOfType("heartbeat");
        assertEquals(1, beats.size());
        assertEquals(aliveConnectionId, beats.getFirst().connectionId());
        assertNotNull(Instant.parse(jsonMapper.readTree(beats.getFirst().json()).path("time").asString()));
        assertEquals(List.of(broken), hub.completedEmitters);

        hub.heartbeatNow();
        assertEquals(2, hub.eventsOfType("heartbeat").size());
        assertTrue(hub.eventsFor(brokenConnectionId, "heartbeat").isEmpty());
    }

    @Test
    void buffersWhenOfflineAndNormalizesDraftAndInvalidInput() {
        NotificationProperties properties = new NotificationProperties();
        RecordingHub hub = new RecordingHub(properties);

        assertNull(hub.publish(0L, draft("无效用户")));
        assertNull(hub.publish(5L, null));

        RealtimeNotification buffered = hub.publish(5L, new NotificationDraft(
                "PROCESS_COMPLETED", " ", "", "severe", null, "expenseFlow", "EX-1",
                null, null, null, null));
        assertNotNull(buffered);
        assertEquals("流程通知", buffered.title());
        assertEquals("", buffered.description());
        assertEquals("info", buffered.tone());

        hub.attach(5L, new SseEmitter(60_000L), "ntf-0");
        List<Sent> notifications = hub.eventsOfType("notification");
        assertEquals(1, notifications.size());
        assertEquals(buffered.id(), notifications.getFirst().eventId());
    }

    private NotificationDraft draft(String title) {
        return new NotificationDraft(
                "TASK_CREATED", title, "描述：" + title, "info",
                "pid-1", "leaveFlow", "LV-1", "task-1", "部门审批", "前往审批中心", "/approvals");
    }

    private record Sent(String connectionId, String eventName, String eventId, String json) {
    }

    private static final class RecordingHub extends RealtimeNotificationHub {
        private final List<Sent> sent = new CopyOnWriteArrayList<>();
        private final List<SseEmitter> completedEmitters = new CopyOnWriteArrayList<>();
        private final Set<String> failingConnectionIds = ConcurrentHashMap.newKeySet();

        private RecordingHub(NotificationProperties properties) {
            super(properties, new JsonMapper());
        }

        @Override
        protected void dispatch(String connectionId, String eventName, String eventId, String json) {
            if (failingConnectionIds.contains(connectionId)) {
                throw new IllegalStateException("模拟连接已断开");
            }
            sent.add(new Sent(connectionId, eventName, eventId, json));
        }

        @Override
        protected void completeEmitter(SseEmitter emitter) {
            completedEmitters.add(emitter);
        }

        private List<Sent> eventsOfType(String eventName) {
            return sent.stream().filter(item -> eventName.equals(item.eventName())).toList();
        }

        private List<Sent> eventsFor(String connectionId, String eventName) {
            return sent.stream()
                    .filter(item -> connectionId.equals(item.connectionId()) && eventName.equals(item.eventName()))
                    .toList();
        }
    }
}