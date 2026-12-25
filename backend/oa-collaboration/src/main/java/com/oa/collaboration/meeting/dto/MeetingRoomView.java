package com.oa.collaboration.meeting.dto;

import java.time.LocalDateTime;

/**
 * 会议室视图（Task7.2）：列表与详情共用。
 */
public record MeetingRoomView(
        Long id,
        String name,
        String location,
        Integer capacity,
        String equipment,
        String description,
        String status,
        Integer sortOrder,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}