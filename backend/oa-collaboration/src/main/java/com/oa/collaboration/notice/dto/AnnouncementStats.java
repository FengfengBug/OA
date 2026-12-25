package com.oa.collaboration.notice.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * 公告已读/未读统计（Task7.1）。
 *
 * <p>统计口径：接收人 = 当前启用且未删除的 {@code sys_user} 用户；readRate 为已读百分比（0–100，两位小数）。</p>
 */
public record AnnouncementStats(
        Long noticeId,
        String noticeNo,
        String title,
        String status,
        String publisherName,
        Instant publishedAt,
        Instant withdrawnAt,
        long totalRecipients,
        long readCount,
        long unreadCount,
        BigDecimal readRate) {
}