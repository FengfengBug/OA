package com.oa.collaboration.notice.mapper;

/**
 * 公告已读人数投影：按公告分组统计启用且未删除用户的已读回执数。
 */
public class AnnouncementReadCount {

    private Long noticeId;

    private Long readCount;

    public Long getNoticeId() {
        return noticeId;
    }

    public void setNoticeId(Long noticeId) {
        this.noticeId = noticeId;
    }

    public Long getReadCount() {
        return readCount;
    }

    public void setReadCount(Long readCount) {
        this.readCount = readCount;
    }
}