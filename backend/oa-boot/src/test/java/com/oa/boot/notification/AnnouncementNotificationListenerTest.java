package com.oa.boot.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import com.oa.collaboration.notice.event.AnnouncementPublishedEvent;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 公告发布实时通知监听器单元测试（Task7.1）：标题/摘要截断、语气映射、接收人去重与异常隔离。
 */
class AnnouncementNotificationListenerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    @Test
    void mapsAnnouncementEventToDraftWithToneAndSnippets() {
        AnnouncementNotificationListener listener = new AnnouncementNotificationListener(mock(RealtimeNotificationHub.class));

        NotificationDraft urgent = listener.toDraft(event("URGENT", "关于元旦放假安排的通知", null,
                "各部门请提前安排值班，确保假期期间电话畅通。".repeat(10), "张老师", List.of(1L, 2L)));
        assertNotNull(urgent);
        assertEquals("ANNOUNCEMENT_PUBLISHED", urgent.type());
        assertEquals("新公告 · 关于元旦放假安排的通知", urgent.title());
        assertEquals("danger", urgent.tone());
        assertEquals("查看公告", urgent.actionLabel());
        assertEquals("/announcements", urgent.actionUrl());
        assertEquals("AN-20261225-ABCDEF12", urgent.businessKey());
        assertTrue(urgent.description().startsWith("张老师 发布了公告："));
        assertTrue(urgent.description().endsWith("…"));
        assertTrue(urgent.description().codePointCount(0, urgent.description().length()) < 140);

        NotificationDraft important = listener.toDraft(event("IMPORTANT", "制度更新", "摘要内容", "正文",
                "李主任", List.of(2L)));
        assertEquals("warning", important.tone());
        assertTrue(important.description().contains("摘要内容"));
        assertFalse(important.description().contains("正文"));

        NotificationDraft normal = listener.toDraft(event("NORMAL", "活动通知", " ", "活动正文",
                null, List.of(2L)));
        assertEquals("info", normal.tone());
        assertTrue(normal.description().contains("活动正文"));
        assertTrue(normal.description().contains("系统 发布了公告"));
    }

    @Test
    void truncatesLongTitleAndFallsBackForBlankFields() {
        AnnouncementNotificationListener listener = new AnnouncementNotificationListener(mock(RealtimeNotificationHub.class));

        NotificationDraft longTitle = listener.toDraft(event("NORMAL", "标".repeat(80), null, "正文",
                "系统管理员", List.of(2L)));
        assertTrue(longTitle.title().startsWith("新公告 · "));
        assertTrue(longTitle.title().endsWith("…"));
        assertTrue(longTitle.title().codePointCount(0, longTitle.title().length()) <= 42);

        NotificationDraft blank = listener.toDraft(new AnnouncementPublishedEvent(
                1L, "AN-1", " ", null, "", null, null, 1L, " ", List.of(2L), NOW));
        assertEquals("新公告 · 系统公告", blank.title());
        assertEquals("info", blank.tone());
        assertEquals("系统 发布了公告，点击查看详情。", blank.description());
    }

    @Test
    void dispatchesToDeduplicatedRecipientsSkippingOperatorAndContinuesAfterFailure() {
        RealtimeNotificationHub hub = mock(RealtimeNotificationHub.class);
        when(hub.publish(eq(3L), any(NotificationDraft.class)))
                .thenThrow(new IllegalStateException("connection error"));
        AnnouncementNotificationListener listener = new AnnouncementNotificationListener(hub);
        AnnouncementPublishedEvent event = new AnnouncementPublishedEvent(
                10L, "AN-1", "公告标题", null, "正文", "NOTICE", "NORMAL",
                1L, "发布人", Arrays.asList(1L, 2L, 2L, 3L, 4L, null, 0L), NOW);

        listener.onAnnouncementPublished(event);

        verify(hub, never()).publish(eq(1L), any());
        verify(hub, times(1)).publish(eq(2L), any(NotificationDraft.class));
        verify(hub, times(1)).publish(eq(3L), any(NotificationDraft.class));
        verify(hub, times(1)).publish(eq(4L), any(NotificationDraft.class));
        ArgumentCaptor<NotificationDraft> captor = ArgumentCaptor.forClass(NotificationDraft.class);
        verify(hub, times(3)).publish(any(Long.class), captor.capture());
        captor.getAllValues().forEach(draft -> {
            assertEquals("ANNOUNCEMENT_PUBLISHED", draft.type());
            assertEquals("/announcements", draft.actionUrl());
        });
    }

    @Test
    void ignoresNullAndEmptyRecipients() {
        RealtimeNotificationHub hub = mock(RealtimeNotificationHub.class);
        AnnouncementNotificationListener listener = new AnnouncementNotificationListener(hub);

        listener.onAnnouncementPublished(null);
        listener.onAnnouncementPublished(new AnnouncementPublishedEvent(
                10L, "AN-1", "公告标题", null, "正文", "NOTICE", "NORMAL", 1L, "发布人", List.of(), NOW));

        verify(hub, never()).publish(any(Long.class), any(NotificationDraft.class));
    }

    @Test
    void returnsNullDraftForNullEvent() {
        AnnouncementNotificationListener listener = new AnnouncementNotificationListener(mock(RealtimeNotificationHub.class));
        assertNull(listener.toDraft(null));
    }

    private static AnnouncementPublishedEvent event(String priority, String title, String summary,
            String preview, String operatorName, List<Long> recipients) {
        return new AnnouncementPublishedEvent(
                10L, "AN-20261225-ABCDEF12", title, summary, preview, "NOTICE", priority,
                1L, operatorName, recipients, NOW);
    }
}