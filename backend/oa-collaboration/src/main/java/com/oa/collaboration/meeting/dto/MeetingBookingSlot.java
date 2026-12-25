package com.oa.collaboration.meeting.dto;

import java.time.LocalDateTime;

/**
 * 会议室某日占用时段（Task7.2）：仅包含 BOOKED 状态预约，用于可用时段展示。
 */
public record MeetingBookingSlot(
        Long id,
        String bookingNo,
        String title,
        String organizerName,
        LocalDateTime startTime,
        LocalDateTime endTime) {
}