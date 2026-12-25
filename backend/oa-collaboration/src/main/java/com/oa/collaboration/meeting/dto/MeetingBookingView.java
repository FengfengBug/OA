package com.oa.collaboration.meeting.dto;

import java.time.LocalDateTime;

/**
 * 会议室预约视图（Task7.2）：列表、详情、创建与取消响应共用。
 */
public record MeetingBookingView(
        Long id,
        String bookingNo,
        Long roomId,
        String roomName,
        String roomLocation,
        Integer roomCapacity,
        String title,
        String purpose,
        Integer attendeeCount,
        Long organizerId,
        String organizerName,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String status,
        LocalDateTime cancelledAt,
        Long cancelledBy,
        String cancelReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}