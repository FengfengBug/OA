package com.oa.collaboration.notice.dto;

import java.time.Instant;

/**
 * 标记单条公告已读结果。
 *
 * @param noticeId    公告ID
 * @param readAt      首次已读时间
 * @param alreadyRead 本次调用前是否已读（幂等）
 */
public record AnnouncementReadResult(Long noticeId, Instant readAt, boolean alreadyRead) {
}