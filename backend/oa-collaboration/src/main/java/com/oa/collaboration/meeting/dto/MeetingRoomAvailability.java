package com.oa.collaboration.meeting.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 会议室指定日期的占用情况（Task7.2）。
 */
public record MeetingRoomAvailability(
        Long roomId,
        String roomName,
        String location,
        Integer capacity,
        String equipment,
        String roomStatus,
        LocalDate date,
        List<MeetingBookingSlot> bookings) {
}