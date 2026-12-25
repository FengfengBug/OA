package com.oa.collaboration.notice.dto;

/**
 * 当前用户公告概览（Task7.1）：已发布公告总数、已读/未读与未读紧急公告数。
 */
public record AnnouncementOverview(
        long publishedCount,
        long readCount,
        long unreadCount,
        long urgentUnreadCount) {
}