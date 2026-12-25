package com.oa.collaboration.notice.dto;

import java.time.Instant;

/**
 * 公告列表摘要（Task7.1）：面向阅读列表，含当前用户已读状态。
 */
public record AnnouncementSummary(
        Long id,
        String noticeNo,
        String title,
        String summary,
        String category,
        String priority,
        boolean pinned,
        String status,
        String publisherName,
        Instant publishedAt,
        Instant createdAt,
        boolean read,
        Instant readAt) {
}