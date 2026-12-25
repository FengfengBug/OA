package com.oa.collaboration.notice.dto;

/**
 * 一键全部标为已读结果。
 *
 * @param markedCount 本次新写入的已读回执数量
 * @param unreadCount 操作后的未读公告数量（已发布公告范围内为 0）
 */
public record AnnouncementReadAllResult(int markedCount, int unreadCount) {
}