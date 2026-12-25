package com.oa.boot.notification;

import java.util.LinkedHashSet;

import com.oa.collaboration.notice.event.AnnouncementPublishedEvent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 公告发布实时通知监听器（Task7.1）：把公告发布领域事件翻译为通知草稿并投递到 SSE Hub。
 *
 * <p>监听器不向调用方抛出异常，避免实时提醒故障影响已提交的公告发布事务；
 * 接收人按启用用户去重并排除发布操作人，公告详情持久化在 {@code cms_notice}，通知仅作实时提醒。</p>
 */
@Component
public class AnnouncementNotificationListener {

    public static final String NOTIFICATION_TYPE = "ANNOUNCEMENT_PUBLISHED";
    public static final String ANNOUNCEMENTS_PATH = "/announcements";

    private static final Logger log = LoggerFactory.getLogger(AnnouncementNotificationListener.class);
    private static final int TITLE_SNIPPET_LENGTH = 32;
    private static final int DESCRIPTION_SNIPPET_LENGTH = 100;

    private final RealtimeNotificationHub hub;

    public AnnouncementNotificationListener(RealtimeNotificationHub hub) {
        this.hub = hub;
    }

    @EventListener
    public void onAnnouncementPublished(AnnouncementPublishedEvent event) {
        if (event == null || event.recipientUserIds() == null || event.recipientUserIds().isEmpty()) {
            return;
        }
        NotificationDraft draft = toDraft(event);
        LinkedHashSet<Long> recipients = new LinkedHashSet<>();
        for (Long userId : event.recipientUserIds()) {
            if (userId == null || userId <= 0 || userId.equals(event.operatorId()) || !recipients.add(userId)) {
                continue;
            }
            try {
                hub.publish(userId, draft);
            } catch (RuntimeException ex) {
                log.warn("公告实时通知投递失败: userId={}, noticeId={}, reason={}",
                        userId, event.noticeId(), ex.getMessage());
            }
        }
    }

    NotificationDraft toDraft(AnnouncementPublishedEvent event) {
        if (event == null) {
            return null;
        }
        String rawTitle = nonBlankOr(event.title(), "系统公告");
        String actor = nonBlankOr(event.operatorName(), "系统");
        String body = nonBlankOr(event.summary(), event.contentPreview());
        String description = body.isEmpty()
                ? actor + " 发布了公告，点击查看详情。"
                : actor + " 发布了公告：" + preview(body, DESCRIPTION_SNIPPET_LENGTH);
        return new NotificationDraft(
                NOTIFICATION_TYPE,
                "新公告 · " + previewInline(rawTitle, TITLE_SNIPPET_LENGTH),
                description,
                toneOf(event.priority()),
                null,
                null,
                event.noticeNo(),
                null,
                null,
                "查看公告",
                ANNOUNCEMENTS_PATH);
    }

    private static String toneOf(String priority) {
        if ("URGENT".equalsIgnoreCase(priority)) {
            return "danger";
        }
        if ("IMPORTANT".equalsIgnoreCase(priority)) {
            return "warning";
        }
        return "info";
    }

    private static String preview(String raw, int maxCodePoints) {
        String collapsed = raw == null ? "" : raw.replaceAll("\\s+", " ").trim();
        return previewInline(collapsed, maxCodePoints);
    }

    private static String previewInline(String raw, int maxCodePoints) {
        if (raw == null) {
            return "";
        }
        String collapsed = raw.replaceAll("\\s+", " ").trim();
        int codePoints = collapsed.codePointCount(0, collapsed.length());
        if (codePoints <= maxCodePoints) {
            return collapsed;
        }
        int endIndex = collapsed.offsetByCodePoints(0, maxCodePoints);
        return collapsed.substring(0, endIndex) + "…";
    }

    private static String nonBlankOr(String value, String fallback) {
        String normalized = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return normalized.isEmpty() ? fallback : normalized;
    }
}