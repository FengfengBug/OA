package com.oa.collaboration.meeting.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.meeting.dto.MeetingBookingCommand;
import com.oa.collaboration.meeting.dto.MeetingBookingView;
import com.oa.collaboration.meeting.entity.MeetingBooking;
import com.oa.collaboration.meeting.entity.MeetingRoom;
import com.oa.collaboration.meeting.mapper.MeetingBookingMapper;
import com.oa.collaboration.meeting.mapper.MeetingBookingRow;
import com.oa.collaboration.meeting.mapper.MeetingRoomMapper;
import com.oa.collaboration.meeting.mapper.MeetingUserRow;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会议室预约与时间冲突校验服务（Task7.2）。
 *
 * <p>冲突规则：同一会议室、状态为 {@code BOOKED} 的预约按半开区间 {@code [start_time, end_time)} 判断，
 * 满足 {@code existing.start_time < newEnd AND existing.end_time > newStart} 即冲突；相邻端点（如 09:00–10:00
 * 与 10:00–11:00）不冲突。创建预约时先对 {@code meeting_room} 行执行 {@code SELECT ... FOR UPDATE}，
 * 将同一会议室的并发创建串行化，避免并发超订；已取消预约不占用时段。</p>
 */
@Service
public class MeetingBookingService {

    private static final DateTimeFormatter BOOKING_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");

    private final MeetingBookingMapper bookingMapper;

    private final MeetingRoomMapper roomMapper;

    public MeetingBookingService(MeetingBookingMapper bookingMapper, MeetingRoomMapper roomMapper) {
        this.bookingMapper = bookingMapper;
        this.roomMapper = roomMapper;
    }

    @Transactional
    public MeetingBookingView createBooking(MeetingBookingCommand command, Long operatorId) {
        MeetingUserRow operator = requireActiveOperator(operatorId);
        ValidatedBooking draft = validateBooking(command);
        LocalDateTime now = now();
        if (!draft.startTime().isAfter(now)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约开始时间必须晚于当前时间");
        }
        if (Duration.between(draft.startTime(), draft.endTime()).compareTo(Duration.ofHours(MeetingConstants.MAX_DURATION_HOURS)) > 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "单次预约时长不能超过 12 小时");
        }
        MeetingRoom room = roomMapper.selectRoomByIdForUpdate(draft.roomId());
        if (room == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "会议室不存在");
        }
        if (!MeetingConstants.ROOM_ENABLED.equals(room.getStatus())) {
            throw new BusinessException(ResultCode.CONFLICT, "会议室已停用，暂不可预约");
        }
        if (draft.attendeeCount() != null && draft.attendeeCount() > room.getCapacity()) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "参会人数不能超过会议室容量（" + room.getCapacity() + " 人）");
        }
        MeetingBooking conflicting = bookingMapper.selectConflictingBooking(
                draft.roomId(), draft.startTime(), draft.endTime());
        if (conflicting != null) {
            throw new BusinessException(ResultCode.CONFLICT,
                    "该时间段与已有预约冲突（" + formatClock(conflicting.getStartTime()) + "-"
                            + formatClock(conflicting.getEndTime()) + "），请选择其他时间");
        }

        MeetingBooking booking = new MeetingBooking();
        booking.setBookingNo(generateBookingNo(now));
        booking.setRoomId(draft.roomId());
        booking.setTitle(draft.title());
        booking.setPurpose(draft.purpose());
        booking.setAttendeeCount(draft.attendeeCount());
        booking.setOrganizerId(operator.getUserId());
        booking.setOrganizerName(operator.getRealName());
        booking.setStartTime(draft.startTime());
        booking.setEndTime(draft.endTime());
        booking.setStatus(MeetingConstants.BOOKING_BOOKED);
        booking.setCreatedBy(operatorId);
        booking.setUpdatedBy(operatorId);
        booking.setCreatedAt(now);
        booking.setUpdatedAt(now);
        try {
            bookingMapper.insert(booking);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "预约号生成冲突，请重试");
        }
        return requireBookingView(booking.getId());
    }

    @Transactional(readOnly = true)
    public PageResult<MeetingBookingView> pageBookings(int page, int size, String scope, Long roomId,
            String status, String keyword, LocalDate date, Long userId, boolean canManage) {
        int safePage = validatePage(page);
        int safeSize = validateSize(size);
        String scopeFilter = normalizeScope(scope);
        if (MeetingConstants.SCOPE_ALL.equals(scopeFilter) && !canManage) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看全部会议室预约");
        }
        Long organizerId = MeetingConstants.SCOPE_MINE.equals(scopeFilter) ? requireOperatorId(userId) : null;
        String statusFilter = normalizeBookingStatus(status);
        String keywordFilter = normalizeKeyword(keyword);
        if (roomId != null && roomId <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议室ID无效");
        }
        LocalDateTime dayStart = null;
        LocalDateTime dayEnd = null;
        if (date != null) {
            dayStart = date.atStartOfDay();
            dayEnd = dayStart.plusDays(1);
        }
        IPage<MeetingBookingRow> result = bookingMapper.selectBookingPage(
                new Page<>(safePage, safeSize), organizerId, roomId, statusFilter, keywordFilter, dayStart, dayEnd);
        List<MeetingBookingRow> rows = result.getRecords() == null ? List.of() : result.getRecords();
        List<MeetingBookingView> records = rows.stream().map(MeetingBookingService::toView).toList();
        return PageResult.of(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    @Transactional(readOnly = true)
    public MeetingBookingView detail(Long id, Long userId, boolean canManage) {
        MeetingBookingRow row = requireBookingRow(id);
        if (!row.getOrganizerId().equals(userId) && !canManage) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权查看该预约");
        }
        return toView(row);
    }

    @Transactional
    public MeetingBookingView cancelBooking(Long id, String reason, Long operatorId, boolean canManage) {
        requireOperatorId(operatorId);
        String normalizedReason = normalizeCancelReason(reason);
        MeetingBookingRow existing = requireBookingRow(id);
        if (!existing.getOrganizerId().equals(operatorId) && !canManage) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权取消该预约");
        }
        if (MeetingConstants.BOOKING_CANCELLED.equals(existing.getStatus())) {
            return toView(existing);
        }
        LocalDateTime now = now();
        int updated = bookingMapper.cancelBooking(id, operatorId, normalizedReason, now);
        if (updated == 0) {
            MeetingBookingRow latest = requireBookingRow(id);
            if (MeetingConstants.BOOKING_CANCELLED.equals(latest.getStatus())) {
                return toView(latest);
            }
            throw new BusinessException(ResultCode.CONFLICT, "预约状态已变更，请刷新后重试");
        }
        return requireBookingView(id);
    }

    private MeetingUserRow requireActiveOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        MeetingUserRow operator = bookingMapper.selectActiveUser(operatorId);
        if (operator == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "当前用户不存在或已停用");
        }
        return operator;
    }

    private Long requireOperatorId(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        return operatorId;
    }

    private MeetingBookingRow requireBookingRow(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ResultCode.NOT_FOUND, "预约不存在");
        }
        MeetingBookingRow row = bookingMapper.selectBookingRowById(id);
        if (row == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "预约不存在");
        }
        return row;
    }

    private MeetingBookingView requireBookingView(Long id) {
        return toView(requireBookingRow(id));
    }

    private ValidatedBooking validateBooking(MeetingBookingCommand command) {
        if (command == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约信息不能为空");
        }
        if (command.roomId() == null || command.roomId() <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择会议室");
        }
        String title = trimToNull(command.title());
        if (title == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议主题不能为空");
        }
        if (title.length() > MeetingConstants.MAX_BOOKING_TITLE_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议主题长度不能超过 100");
        }
        String purpose = trimToNull(command.purpose());
        if (purpose != null && purpose.length() > MeetingConstants.MAX_BOOKING_PURPOSE_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "会议说明长度不能超过 500");
        }
        Integer attendeeCount = command.attendeeCount();
        if (attendeeCount != null && (attendeeCount < 1 || attendeeCount > 500)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "参会人数必须在 1–500 之间");
        }
        if (command.startTime() == null || command.endTime() == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约开始时间和结束时间不能为空");
        }
        LocalDateTime start = command.startTime().withNano(0);
        LocalDateTime end = command.endTime().withNano(0);
        if (!end.isAfter(start)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约结束时间必须晚于开始时间");
        }
        return new ValidatedBooking(command.roomId(), title, purpose, attendeeCount, start, end);
    }

    private String normalizeScope(String scope) {
        String value = trimToNull(scope);
        if (value == null) {
            return MeetingConstants.SCOPE_MINE;
        }
        value = value.toUpperCase(Locale.ROOT);
        if (!MeetingConstants.SCOPE_MINE.equals(value) && !MeetingConstants.SCOPE_ALL.equals(value)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "查询范围必须为 MINE 或 ALL");
        }
        return value;
    }

    private String normalizeBookingStatus(String status) {
        String value = trimToNull(status);
        if (value == null || MeetingConstants.FILTER_ALL.equalsIgnoreCase(value)) {
            return null;
        }
        value = value.toUpperCase(Locale.ROOT);
        if (!MeetingConstants.BOOKING_STATUSES.contains(value)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "预约状态必须为 BOOKED 或 CANCELLED");
        }
        return value;
    }

    private String normalizeKeyword(String keyword) {
        String value = trimToNull(keyword);
        if (value != null && value.length() > MeetingConstants.MAX_KEYWORD_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "查询关键字长度不能超过 64");
        }
        return value;
    }

    private String normalizeCancelReason(String reason) {
        String value = trimToNull(reason);
        if (value != null && value.length() > MeetingConstants.MAX_CANCEL_REASON_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "取消原因长度不能超过 200");
        }
        return value;
    }

    private int validatePage(int page) {
        if (page < 1) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "页码必须大于等于 1");
        }
        return page;
    }

    private int validateSize(int size) {
        if (size < 1 || size > MeetingConstants.MAX_PAGE_SIZE) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "每页条数必须在 1–100 之间");
        }
        return size;
    }

    private static String generateBookingNo(LocalDateTime now) {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "MB-" + BOOKING_DATE.format(now) + "-" + random;
    }

    private static String formatClock(LocalDateTime time) {
        return time == null ? "" : CLOCK.format(time);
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

    private static MeetingBookingView toView(MeetingBookingRow row) {
        return new MeetingBookingView(
                row.getId(), row.getBookingNo(), row.getRoomId(), row.getRoomName(),
                row.getRoomLocation(), row.getRoomCapacity(), row.getTitle(), row.getPurpose(),
                row.getAttendeeCount(), row.getOrganizerId(), row.getOrganizerName(),
                row.getStartTime(), row.getEndTime(), row.getStatus(), row.getCancelledAt(),
                row.getCancelledBy(), row.getCancelReason(), row.getCreatedAt(), row.getUpdatedAt());
    }

    private record ValidatedBooking(
            Long roomId,
            String title,
            String purpose,
            Integer attendeeCount,
            LocalDateTime startTime,
            LocalDateTime endTime) {
    }
}