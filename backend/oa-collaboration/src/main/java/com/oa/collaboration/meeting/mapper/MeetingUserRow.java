package com.oa.collaboration.meeting.mapper;

/**
 * 会议室模块使用的启用用户快照（来自 sys_user）。
 */
public class MeetingUserRow {

    private Long userId;

    private String username;

    private String realName;

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }
}