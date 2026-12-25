package com.oa.collaboration.meeting.dto;

import java.time.LocalDateTime;

/**
 * 创建会议室预约命令（Task7.2）。
 */
public record MeetingBookingCommand(
        Long roomId,
        String title,
        String purpose,
        Integer attendeeCount,
        LocalDateTime startTime,
        LocalDateTime endTime) {
}