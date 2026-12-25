package com.oa.collaboration.notice.dto;

/**
 * 新建/编辑公告草稿命令（Task7.1）。
 */
public record AnnouncementCommand(
        String title,
        String category,
        String priority,
        Boolean pinned,
        String summary,
        String content) {
}