package com.oa.collaboration.notice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 公告管理列表条目（Task7.1）：含整体已读/未读统计。
 */
public record AnnouncementManageSummary(
        Long id,
        String noticeNo,
        String title,
        String summary,
        String category,
        String priority,
        boolean pinned,
        String status,
        Long publisherId,
        String publisherName,
        Instant publishedAt,
        Instant withdrawnAt,
        Instant createdAt,
        Instant updatedAt,
        long totalRecipients,
        long readCount,
        long unreadCount,
        BigDecimal readRate) {
}