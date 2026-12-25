package com.oa.collaboration.meeting.mapper;

import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.meeting.dto.MeetingBookingSlot;
import com.oa.collaboration.meeting.entity.MeetingBooking;

import org.apache.ibatis.annotations.Param;

/**
 * 会议室预约 Mapper（SQL 位于 {@code mapper/meeting/MeetingBookingMapper.xml}）。
 */
public interface MeetingBookingMapper extends BaseMapper<MeetingBooking> {

    MeetingUserRow selectActiveUser(@Param("userId") Long userId);

    MeetingBooking selectActiveById(@Param("id") Long id);

    /**
     * 查询与目标时间段重叠的首个有效预约（BOOKED；start_time &lt; newEnd AND end_time &gt; newStart）。
     */
    MeetingBooking selectConflictingBooking(
            @Param("roomId") Long roomId,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime);

    IPage<MeetingBookingRow> selectBookingPage(
            Page<MeetingBookingRow> page,
            @Param("organizerId") Long organizerId,
            @Param("roomId") Long roomId,
            @Param("status") String status,
            @Param("keyword") String keyword,
            @Param("dayStart") LocalDateTime dayStart,
            @Param("dayEnd") LocalDateTime dayEnd);

    MeetingBookingRow selectBookingRowById(@Param("id") Long id);

    List<MeetingBookingSlot> selectSlots(
            @Param("roomId") Long roomId,
            @Param("dayStart") LocalDateTime dayStart,
            @Param("dayEnd") LocalDateTime dayEnd);

    int cancelBooking(
            @Param("id") Long id,
            @Param("operatorId") Long operatorId,
            @Param("reason") String reason,
            @Param("now") LocalDateTime now);
}