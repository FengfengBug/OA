package com.oa.collaboration.notice.mapper;

/**
 * 当前用户在已发布公告维度上的概览投影。
 */
public class AnnouncementOverviewRow {

    private Long publishedCount;

    private Long readCount;

    private Long urgentUnreadCount;

    public Long getPublishedCount() {
        return publishedCount;
    }

    public void setPublishedCount(Long publishedCount) {
        this.publishedCount = publishedCount;
    }

    public Long getReadCount() {
        return readCount;
    }

    public void setReadCount(Long readCount) {
        this.readCount = readCount;
    }

    public Long getUrgentUnreadCount() {
        return urgentUnreadCount;
    }

    public void setUrgentUnreadCount(Long urgentUnreadCount) {
        this.urgentUnreadCount = urgentUnreadCount;
    }
}