package com.oa.collaboration.meeting.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.oa.collaboration.meeting.dto.MeetingBookingSlot;
import com.oa.collaboration.meeting.dto.MeetingRoomAvailability;
import com.oa.collaboration.meeting.dto.MeetingRoomCommand;
import com.oa.collaboration.meeting.dto.MeetingRoomView;
import com.oa.collaboration.meeting.entity.MeetingRoom;
import com.oa.collaboration.meeting.mapper.MeetingBookingMapper;
import com.oa.collaboration.meeting.mapper.MeetingRoomMapper;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会议室资料与可用时段服务（Task7.2）。
 *
 * <p>会议室不物理删除，通过 {@code ENABLED}/{@code DISABLED} 控制是否可预约；停用不影响已有预约记录。</p>
 */
@Service
public class MeetingRoomService {

    private final MeetingRoomMapper roomMapper;

    private final MeetingBookingMapper bookingMapper;

    public MeetingRoomService(MeetingRoomMapper roomMapper, MeetingBookingMapper bookingMapper) {
        this.roomMapper = roomMapper;
        this.bookingMapper = bookingMapper;
    }

    @Transactional(readOnly = true)
    public List<MeetingRoomView> listEnabledRooms(String keyword) {
        return roomMapper.selectRooms(MeetingConstants.ROOM_ENABLED, normalizeKeyword(keyword)).stream()
                .map(MeetingRoomService::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MeetingRoomView> listAllRooms(String keyword) {
        return roomMapper.selectRooms(null, normalizeKeyword(keyword)).stream()
                .map(MeetingRoomService::toView)
                .toList();
    }

    @Transactional(readOnly = true)
    public MeetingRoomView getRoom(Long id) {
        return toView(requireRoom(id));
    }

    @Transactional
    public MeetingRoomView createRoom(MeetingRoomCommand command, Long operatorId) {
        requireOperatorId(operatorId);
        ValidatedRoom draft = validateRoom(command, MeetingConstants.ROOM_ENABLED, 0);
        if (roomMapper.countByName(draft.name(), null) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "会议室名称已存在");
        }
        LocalDateTime now = now();
        MeetingRoom room = new MeetingRoom();
        room.setName(draft.name());
        room.setLocation(draft.location());
        room.setCapacity(draft.capacity());
        room.setEquipment(draft.equipment());
        room.setDescription(draft.description());
        room.setStatus(draft.status());
        room.setSortOrder(draft.sortOrder());
        room.setCreatedBy(operatorId);
        room.setUpdatedBy(operatorId);
        room.setCreatedAt(now);
        room.setUpdatedAt(now);
        try {
            roomMapper.insert(room);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "会议室名称已存在");
        }
        return toView(requireRoom(room.getId()));
    }

    @Transactional
    public MeetingRoomView updateRoom(Long id, MeetingRoomCommand command, Long operatorId) {
        requireOperatorId(operatorId);
        MeetingRoom existing = requireRoom(id);
        ValidatedRoom draft = validateRoom(command, existing.getStatus(),
                existing.getSortOrder() == null ? 0 : existing.getSortOrder());
        if (roomMapper.countByName(draft.name(), id) > 0) {
            throw new BusinessException(ResultCode.CONFLICT, "会议室名称已存在");
        }
        LocalDateTime now = now();
        existing.setName(draft.name());
        existing.setLocation(draft.location());
        existing.setCapacity(draft.capacity());
        existing.setEquipment(draft.equipment());
        existing.setDescription(draft.description());
        existing.setStatus(draft.status());
        existing.setSortOrder(draft.sortOrder());
        existing.setUpdatedBy(operatorId);
        existing.setUpdatedAt(now);
        try {
            int updated = roomMapper.updateRoom(existing);
            if (updated == 0) {
                throw new BusinessException(ResultCode.CONFLICT, "会议室状态已变更，请刷新后重试");
            }
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "会议室名称已存在");
        }
        return toView(requireRoom(id));
    }

    @Transactional(readOnly = true)
    public MeetingRoomAvailability availability(Long roomId, LocalDate date) {
        MeetingRoom room = requireRoom(roomId);
        if (date == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "查询日期不能为空");
        }
        LocalDateTime dayStart = date.atStartOfDay();
        LocalDateTime dayEnd = dayStart.plusDays(1);
        List<MeetingBookingSlot> slots = bookingMapper.selectSlots(roomId, dayStart, dayEnd);
        return new MeetingRoomAvailability(
                room.getId(), room.getName(), room.getLocation(), room.getCapacity(),
                room.getEquipment(), room.getStatus(), date, slots == null ? List.of() : slots);
    }

    private MeetingRoom requireRoom(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会议室不存在");
        }
        MeetingRoom room = roomMapper.selectRoomById(id);
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会议室不存在");
        }
        return room;
    }

    private ValidatedRoom validateRoom(MeetingRoomCommand command, String fallbackStatus, int fallbackSortOrder) {
        if (command == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室信息不能为空");
        }
        String name = trimToNull(command.name());
        if (name == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室名称不能为空");
        }
        if (name.length() > MeetingConstants.MAX_ROOM_NAME_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室名称长度不能超过 64");
        }
        String location = trimToNull(command.location());
        if (location == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室位置不能为空");
        }
        if (location.length() > MeetingConstants.MAX_ROOM_LOCATION_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室位置长度不能超过 128");
        }
        Integer capacity = command.capacity();
        if (capacity == null || capacity < 1 || capacity > 500) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室容量必须在 1–500 之间");
        }
        String equipment = trimToNull(command.equipment());
        if (equipment != null && equipment.length() > MeetingConstants.MAX_ROOM_EQUIPMENT_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "设备说明长度不能超过 255");
        }
        String description = trimToNull(command.description());
        if (description != null && description.length() > MeetingConstants.MAX_ROOM_DESCRIPTION_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室说明长度不能超过 500");
        }
        String status = trimToNull(command.status());
        if (status == null || status.isEmpty()) {
            status = fallbackStatus;
        } else {
            status = status.toUpperCase(java.util.Locale.ROOT);
        }
        if (!MeetingConstants.ROOM_STATUSES.contains(status)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室状态必须为 ENABLED 或 DISABLED");
        }
        int sortOrder = command.sortOrder() == null ? fallbackSortOrder : command.sortOrder();
        if (sortOrder < -MeetingConstants.MAX_SORT_ORDER || sortOrder > MeetingConstants.MAX_SORT_ORDER) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "排序值必须在 -9999–9999 之间");
        }
        return new ValidatedRoom(name, location, capacity, equipment, description, status, sortOrder);
    }

    private String normalizeKeyword(String keyword) {
        String value = trimToNull(keyword);
        if (value != null && value.length() > MeetingConstants.MAX_KEYWORD_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "查询关键字长度不能超过 64");
        }
        return value;
    }

    private void requireOperatorId(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
    }

    private static MeetingRoomView toView(MeetingRoom room) {
        return new MeetingRoomView(
                room.getId(), room.getName(), room.getLocation(), room.getCapacity(),
                room.getEquipment(), room.getDescription(), room.getStatus(),
                room.getSortOrder() == null ? 0 : room.getSortOrder(),
                room.getCreatedAt(), room.getUpdatedAt());
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().withNano(0);
    }

    private record ValidatedRoom(
            String name,
            String location,
            Integer capacity,
            String equipment,
            String description,
            String status,
            int sortOrder) {
    }
}