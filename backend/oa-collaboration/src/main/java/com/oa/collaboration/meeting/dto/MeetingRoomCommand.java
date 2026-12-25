package com.oa.collaboration.meeting.dto;

/**
 * 新建/更新会议室命令（Task7.2）。
 */
public record MeetingRoomCommand(
        String name,
        String location,
        Integer capacity,
        String equipment,
        String description,
        String status,
        Integer sortOrder) {
}