package com.oa.collaboration.meeting.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.oa.collaboration.meeting.entity.MeetingRoom;

import org.apache.ibatis.annotations.Param;

/**
 * 会议室主表 Mapper（SQL 位于 {@code mapper/meeting/MeetingRoomMapper.xml}）。
 */
public interface MeetingRoomMapper extends BaseMapper<MeetingRoom> {

    List<MeetingRoom> selectRooms(@Param("status") String status, @Param("keyword") String keyword);

    MeetingRoom selectRoomById(@Param("id") Long id);

    /**
     * 行锁查询会议室：同一会议室的并发预约在此串行化，随后进行时间冲突检查。
     */
    MeetingRoom selectRoomByIdForUpdate(@Param("id") Long id);

    int countByName(@Param("name") String name, @Param("excludeId") Long excludeId);

    int updateRoom(MeetingRoom room);
}