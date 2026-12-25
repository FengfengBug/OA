package com.oa.collaboration.notice.dto;

import java.time.Instant;

/**
 * 公告详情（Task7.1）：包含正文、发布/下架信息与当前用户已读状态。
 */
public record AnnouncementDetail(
        Long id,
        String noticeNo,
        String title,
        String category,
        String priority,
        boolean pinned,
        String summary,
        String content,
        String status,
        Long publisherId,
        String publisherName,
        Instant publishedAt,
        Instant withdrawnAt,
        Long withdrawnBy,
        String withdrawReason,
        Instant createdAt,
        Instant updatedAt,
        boolean read,
        Instant readAt) {
}