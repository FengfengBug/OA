package com.oa.collaboration.notice.dto;

import java.time.Instant;

/**
 * 公告接收人已读状态条目（Task7.1）。
 */
public record AnnouncementRecipient(
        Long userId,
        String username,
        String realName,
        String deptName,
        boolean read,
        Instant readAt) {
}