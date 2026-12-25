package com.oa.collaboration.notice.event;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * 公告发布领域事件（Task7.1）：在发布事务提交后由 {@code oa-boot} 监听并推送 SSE 实时通知。
 *
 * @param noticeId          公告ID
 * @param noticeNo          公告编号
 * @param title             公告标题
 * @param summary           存储摘要（可空）
 * @param contentPreview    正文预览片段（已截断）
 * @param category          公告分类：NOTICE/POLICY/ACTIVITY/SYSTEM
 * @param priority          优先级：NORMAL/IMPORTANT/URGENT
 * @param operatorId        执行发布的操作人用户ID（实时通知跳过该用户）
 * @param operatorName      执行发布的操作人显示名
 * @param recipientUserIds  发布时启用且未删除的用户ID列表
 * @param publishedAt       发布时间
 */
public record AnnouncementPublishedEvent(
        Long noticeId,
        String noticeNo,
        String title,
        String summary,
        String contentPreview,
        String category,
        String priority,
        Long operatorId,
        String operatorName,
        List<Long> recipientUserIds,
        LocalDateTime publishedAt) {

    public AnnouncementPublishedEvent {
        recipientUserIds = recipientUserIds == null
                ? List.of()
                : recipientUserIds.stream().filter(Objects::nonNull).toList();
    }
}