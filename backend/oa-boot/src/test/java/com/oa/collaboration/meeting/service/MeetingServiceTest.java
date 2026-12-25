package com.oa.collaboration.meeting.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.collaboration.meeting.dto.MeetingBookingCommand;
import com.oa.collaboration.meeting.dto.MeetingBookingSlot;
import com.oa.collaboration.meeting.dto.MeetingBookingView;
import com.oa.collaboration.meeting.dto.MeetingRoomAvailability;
import com.oa.collaboration.meeting.dto.MeetingRoomCommand;
import com.oa.collaboration.meeting.dto.MeetingRoomView;
import com.oa.collaboration.meeting.entity.MeetingBooking;
import com.oa.collaboration.meeting.entity.MeetingRoom;
import com.oa.collaboration.meeting.mapper.MeetingBookingMapper;
import com.oa.collaboration.meeting.mapper.MeetingBookingRow;
import com.oa.collaboration.meeting.mapper.MeetingRoomMapper;
import com.oa.collaboration.meeting.mapper.MeetingUserRow;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 会议室资料、预约与时间冲突校验单元测试（Task7.2）。
 */
class MeetingServiceTest {

    private static final long OPERATOR_ID = 1L;
    private static final long OTHER_ID = 2L;
    private static final long ROOM_ID = 10L;
    private static final long BOOKING_ID = 100L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 25, 10, 0);

    private MeetingRoomMapper roomMapper;
    private MeetingBookingMapper bookingMapper;
    private MeetingRoomService roomService;
    private MeetingBookingService bookingService;

    @BeforeEach
    void setUp() {
        roomMapper = mock(MeetingRoomMapper.class);
        bookingMapper = mock(MeetingBookingMapper.class);
        roomService = new MeetingRoomService(roomMapper, bookingMapper);
        bookingService = new MeetingBookingService(bookingMapper, roomMapper);
    }

    // ---------------------------------------------------------------------
    // 会议室资料
    // ---------------------------------------------------------------------

    @Test
    void listsEnabledRoomsWithTrimmedKeyword() {
        MeetingRoom room = room(ROOM_ID, "ENABLED");
        room.setSortOrder(5);
        when(roomMapper.selectRooms("ENABLED", "云杉")).thenReturn(List.of(room));

        List<MeetingRoomView> rooms = roomService.listEnabledRooms("  云杉  ");

        assertThat(rooms).hasSize(1);
        assertThat(rooms.get(0).id()).isEqualTo(ROOM_ID);
        assertThat(rooms.get(0).name()).isEqualTo("云杉会议室");
        assertThat(rooms.get(0).sortOrder()).isEqualTo(5);
        verify(roomMapper).selectRooms("ENABLED", "云杉");
    }

    @Test
    void createsRoomWithNormalizedFieldsAndDefaults() {
        when(roomMapper.countByName("云杉会议室", null)).thenReturn(0);
        when(roomMapper.insert(any(MeetingRoom.class))).thenAnswer(invocation -> {
            MeetingRoom entity = invocation.getArgument(0);
            entity.setId(ROOM_ID);
            return 1;
        });
        when(roomMapper.selectRoomById(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));

        MeetingRoomView view = roomService.createRoom(new MeetingRoomCommand(
                "  云杉会议室  ", " 3F 东区 305 ", 12, "   ", "  适合评审  ", "", null), OPERATOR_ID);

        ArgumentCaptor<MeetingRoom> captor = ArgumentCaptor.forClass(MeetingRoom.class);
        verify(roomMapper).insert(captor.capture());
        MeetingRoom saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("云杉会议室");
        assertThat(saved.getLocation()).isEqualTo("3F 东区 305");
        assertThat(saved.getCapacity()).isEqualTo(12);
        assertThat(saved.getEquipment()).isNull();
        assertThat(saved.getDescription()).isEqualTo("适合评审");
        assertThat(saved.getStatus()).isEqualTo("ENABLED");
        assertThat(saved.getSortOrder()).isZero();
        assertThat(saved.getCreatedBy()).isEqualTo(OPERATOR_ID);
        assertThat(saved.getUpdatedBy()).isEqualTo(OPERATOR_ID);
        assertThat(saved.getCreatedAt()).isEqualTo(saved.getUpdatedAt());
        assertThat(saved.getCreatedAt().getNano()).isZero();
        assertThat(view.id()).isEqualTo(ROOM_ID);
    }

    @Test
    void rejectsDuplicateRoomNameAndInvalidRoomFields() {
        when(roomMapper.countByName("云杉会议室", null)).thenReturn(1);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "云杉会议室", "3F", 12, null, null, null, null), OPERATOR_ID), ResultCode.CONFLICT);
        verify(roomMapper, never()).insert(any(MeetingRoom.class));

        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                " ", "3F", 12, null, null, null, null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 0, null, null, null, null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 501, null, null, null, null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 10, "x".repeat(256), null, null, null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 10, null, "x".repeat(501), null, null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 10, null, null, "PAUSED", null), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 10, null, null, null, 10000), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(null, OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> roomService.createRoom(new MeetingRoomCommand(
                "室", "3F", 10, null, null, null, null), 0L), ResultCode.UNAUTHORIZED);
    }

    @Test
    void updatesRoomKeepingExistingStatusAndSortWhenOmitted() {
        MeetingRoom existing = room(ROOM_ID, "DISABLED");
        existing.setSortOrder(7);
        when(roomMapper.selectRoomById(ROOM_ID)).thenReturn(existing);
        when(roomMapper.countByName("新名称", ROOM_ID)).thenReturn(0);
        when(roomMapper.updateRoom(any(MeetingRoom.class))).thenReturn(1);

        MeetingRoomView view = roomService.updateRoom(ROOM_ID, new MeetingRoomCommand(
                " 新名称 ", "4F 401", 20, "白板", " 更新说明 ", null, null), OPERATOR_ID);

        ArgumentCaptor<MeetingRoom> captor = ArgumentCaptor.forClass(MeetingRoom.class);
        verify(roomMapper).updateRoom(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo("DISABLED");
        assertThat(captor.getValue().getSortOrder()).isEqualTo(7);
        assertThat(captor.getValue().getUpdatedBy()).isEqualTo(OPERATOR_ID);
        assertThat(view.name()).isEqualTo("新名称");
    }

    @Test
    void rejectsRoomUpdateConflictsAndMissingRoom() {
        MeetingRoom existing = room(ROOM_ID, "ENABLED");
        when(roomMapper.selectRoomById(ROOM_ID)).thenReturn(existing);
        when(roomMapper.countByName(any(), eq(ROOM_ID))).thenReturn(1);
        assertCode(() -> roomService.updateRoom(ROOM_ID,
                new MeetingRoomCommand("重名", "3F", 10, null, null, "ENABLED", 0), OPERATOR_ID), ResultCode.CONFLICT);

        when(roomMapper.countByName(any(), eq(ROOM_ID))).thenReturn(0);
        when(roomMapper.updateRoom(any(MeetingRoom.class))).thenReturn(0);
        assertCode(() -> roomService.updateRoom(ROOM_ID,
                new MeetingRoomCommand("新名", "3F", 10, null, null, "ENABLED", 0), OPERATOR_ID), ResultCode.CONFLICT);

        when(roomMapper.selectRoomById(999L)).thenReturn(null);
        assertCode(() -> roomService.getRoom(999L), ResultCode.NOT_FOUND);
        assertCode(() -> roomService.availability(999L, LocalDate.of(2026, 12, 26)), ResultCode.NOT_FOUND);
    }

    @Test
    void returnsAvailabilityForRequestedDateWithOnlyBookedSlots() {
        when(roomMapper.selectRoomById(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));
        when(bookingMapper.selectSlots(ROOM_ID,
                LocalDate.of(2026, 12, 26).atStartOfDay(),
                LocalDate.of(2026, 12, 27).atStartOfDay())).thenReturn(List.of(
                new MeetingBookingSlot(BOOKING_ID, "MB-20261226-00000001", "周会", "张三",
                        LocalDateTime.of(2026, 12, 26, 9, 0),
                        LocalDateTime.of(2026, 12, 26, 10, 0))));

        MeetingRoomAvailability availability = roomService.availability(ROOM_ID, LocalDate.of(2026, 12, 26));

        assertThat(availability.roomId()).isEqualTo(ROOM_ID);
        assertThat(availability.roomName()).isEqualTo("云杉会议室");
        assertThat(availability.roomStatus()).isEqualTo("ENABLED");
        assertThat(availability.date()).isEqualTo(LocalDate.of(2026, 12, 26));
        assertThat(availability.bookings()).hasSize(1);
        assertThat(availability.bookings().get(0).startTime()).isEqualTo(LocalDateTime.of(2026, 12, 26, 9, 0));
        assertCode(() -> roomService.availability(ROOM_ID, null), ResultCode.BAD_REQUEST);
    }

    // ---------------------------------------------------------------------
    // 会议室预约与时间冲突
    // ---------------------------------------------------------------------

    @Test
    void createsBookingAfterLockingRoomAndCheckingConflict() {
        LocalDateTime start = LocalDateTime.now().plusDays(5).withHour(9).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        when(bookingMapper.selectActiveUser(OPERATOR_ID)).thenReturn(user(OPERATOR_ID, "预约人甲"));
        when(roomMapper.selectRoomByIdForUpdate(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));
        when(bookingMapper.selectConflictingBooking(ROOM_ID, start, end)).thenReturn(null);
        when(bookingMapper.insert(any(MeetingBooking.class))).thenAnswer(invocation -> {
            MeetingBooking entity = invocation.getArgument(0);
            entity.setId(BOOKING_ID);
            return 1;
        });
        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(row(BOOKING_ID, OPERATOR_ID, "BOOKED"));

        MeetingBookingView view = bookingService.createBooking(new MeetingBookingCommand(
                ROOM_ID, "  产品周会  ", "  评审路线图  ", 8, start.withNano(123456), end), OPERATOR_ID);

        ArgumentCaptor<MeetingBooking> captor = ArgumentCaptor.forClass(MeetingBooking.class);
        verify(bookingMapper).insert(captor.capture());
        MeetingBooking saved = captor.getValue();
        assertThat(saved.getBookingNo()).matches("^MB-\\d{8}-[0-9A-F]{8}$");
        assertThat(saved.getRoomId()).isEqualTo(ROOM_ID);
        assertThat(saved.getTitle()).isEqualTo("产品周会");
        assertThat(saved.getPurpose()).isEqualTo("评审路线图");
        assertThat(saved.getAttendeeCount()).isEqualTo(8);
        assertThat(saved.getOrganizerId()).isEqualTo(OPERATOR_ID);
        assertThat(saved.getOrganizerName()).isEqualTo("预约人甲");
        assertThat(saved.getStartTime()).isEqualTo(start);
        assertThat(saved.getEndTime()).isEqualTo(end);
        assertThat(saved.getStatus()).isEqualTo("BOOKED");
        assertThat(saved.getCreatedBy()).isEqualTo(OPERATOR_ID);
        assertThat(saved.getCreatedAt().getNano()).isZero();
        assertThat(view.id()).isEqualTo(BOOKING_ID);
        verify(roomMapper).selectRoomByIdForUpdate(ROOM_ID);
    }

    @Test
    void rejectsOverlappingBookingWithConflictMessage() {
        LocalDateTime start = LocalDateTime.now().plusDays(5).withHour(9).withMinute(30).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        when(bookingMapper.selectActiveUser(OPERATOR_ID)).thenReturn(user(OPERATOR_ID, "预约人甲"));
        when(roomMapper.selectRoomByIdForUpdate(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));
        MeetingBooking conflict = new MeetingBooking();
        conflict.setStartTime(start.withHour(9).withMinute(0));
        conflict.setEndTime(start.withHour(10).withMinute(0));
        when(bookingMapper.selectConflictingBooking(ROOM_ID, start, end)).thenReturn(conflict);

        assertThatThrownBy(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "冲突会", null, null, start, end), OPERATOR_ID))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("09:00-10:00")
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(ResultCode.CONFLICT);
        verify(bookingMapper, never()).insert(any(MeetingBooking.class));
    }

    @Test
    void rejectsDisabledRoomMissingRoomAndCapacityOverflow() {
        LocalDateTime start = LocalDateTime.now().plusDays(5).withHour(9).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = start.plusHours(1);
        when(bookingMapper.selectActiveUser(OPERATOR_ID)).thenReturn(user(OPERATOR_ID, "预约人甲"));

        when(roomMapper.selectRoomByIdForUpdate(ROOM_ID)).thenReturn(room(ROOM_ID, "DISABLED"));
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, start, end), OPERATOR_ID), ResultCode.CONFLICT);

        when(roomMapper.selectRoomByIdForUpdate(404L)).thenReturn(null);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(404L, "会", null, null, start, end), OPERATOR_ID), ResultCode.NOT_FOUND);

        when(roomMapper.selectRoomByIdForUpdate(ROOM_ID)).thenReturn(room(ROOM_ID, "ENABLED"));
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, 13, start, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        verify(bookingMapper, never()).selectConflictingBooking(any(), any(), any());
        verify(bookingMapper, never()).insert(any(MeetingBooking.class));
    }

    @Test
    void rejectsInvalidBookingCommandFields() {
        when(bookingMapper.selectActiveUser(OPERATOR_ID)).thenReturn(user(OPERATOR_ID, "预约人甲"));
        LocalDateTime future = LocalDateTime.now().plusDays(3).withHour(9).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime end = future.plusHours(1);

        assertCode(() -> bookingService.createBooking(null, OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(null, "会", null, null, future, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, " ", null, null, future, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "题".repeat(101), null, null, future, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", "说".repeat(501), null, future, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, 0, future, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, null, end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, future, future), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, future, future.minusMinutes(1)), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, LocalDateTime.now().minusMinutes(1), end), OPERATOR_ID), ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null, future, future.plusHours(12).plusMinutes(1)), OPERATOR_ID), ResultCode.BAD_REQUEST);
        verify(bookingMapper, never()).insert(any(MeetingBooking.class));
    }

    @Test
    void rejectsInactiveOperator() {
        when(bookingMapper.selectActiveUser(OPERATOR_ID)).thenReturn(null);
        assertCode(() -> bookingService.createBooking(
                new MeetingBookingCommand(ROOM_ID, "会", null, null,
                        LocalDateTime.now().plusDays(1), LocalDateTime.now().plusDays(1).plusHours(1)), OPERATOR_ID),
                ResultCode.UNAUTHORIZED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void pagesMineBookingsAndRequiresManageForAllScope() {
        when(bookingMapper.selectBookingPage(any(Page.class), eq(OPERATOR_ID), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenAnswer(invocation -> {
                    Page<MeetingBookingRow> page = invocation.getArgument(0);
                    page.setTotal(1);
                    page.setRecords(List.of(row(BOOKING_ID, OPERATOR_ID, "BOOKED")));
                    return page;
                });

        PageResult<MeetingBookingView> mine = bookingService.pageBookings(
                1, 10, null, null, null, null, null, OPERATOR_ID, false);
        assertThat(mine.total()).isEqualTo(1);
        assertThat(mine.records()).hasSize(1);
        assertThat(mine.records().get(0).roomName()).isEqualTo("云杉会议室");

        assertCode(() -> bookingService.pageBookings(1, 10, "ALL", null, null, null, null, OPERATOR_ID, false),
                ResultCode.FORBIDDEN);

        when(bookingMapper.selectBookingPage(any(Page.class), isNull(), eq(ROOM_ID), eq("CANCELLED"), eq("周会"),
                eq(LocalDate.of(2026, 12, 26).atStartOfDay()), eq(LocalDate.of(2026, 12, 27).atStartOfDay())))
                .thenAnswer(invocation -> {
                    Page<MeetingBookingRow> page = invocation.getArgument(0);
                    page.setTotal(0);
                    page.setRecords(List.of());
                    return page;
                });
        PageResult<MeetingBookingView> all = bookingService.pageBookings(
                1, 10, "all", ROOM_ID, "cancelled", " 周会 ", LocalDate.of(2026, 12, 26), OPERATOR_ID, true);
        assertThat(all.total()).isZero();

        assertCode(() -> bookingService.pageBookings(0, 10, null, null, null, null, null, OPERATOR_ID, false),
                ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.pageBookings(1, 101, null, null, null, null, null, OPERATOR_ID, false),
                ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.pageBookings(1, 10, "OTHER", null, null, null, null, OPERATOR_ID, true),
                ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.pageBookings(1, 10, null, null, "DONE", null, null, OPERATOR_ID, false),
                ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.pageBookings(1, 10, null, null, null, "x".repeat(65), null, OPERATOR_ID, false),
                ResultCode.BAD_REQUEST);
        assertCode(() -> bookingService.pageBookings(1, 10, null, 0L, null, null, null, OPERATOR_ID, false),
                ResultCode.BAD_REQUEST);
    }

    @Test
    void enforcesBookingDetailVisibility() {
        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(row(BOOKING_ID, OPERATOR_ID, "BOOKED"));

        MeetingBookingView own = bookingService.detail(BOOKING_ID, OPERATOR_ID, false);
        assertThat(own.id()).isEqualTo(BOOKING_ID);
        assertThat(bookingService.detail(BOOKING_ID, OTHER_ID, true).id()).isEqualTo(BOOKING_ID);
        assertCode(() -> bookingService.detail(BOOKING_ID, OTHER_ID, false), ResultCode.FORBIDDEN);
        assertCode(() -> bookingService.detail(999L, OPERATOR_ID, true), ResultCode.NOT_FOUND);
    }

    @Test
    void cancelsOwnBookingAndIsIdempotentWhenAlreadyCancelled() {
        MeetingBookingRow booked = row(BOOKING_ID, OPERATOR_ID, "BOOKED");
        MeetingBookingRow cancelled = row(BOOKING_ID, OPERATOR_ID, "CANCELLED");
        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(booked, cancelled);
        when(bookingMapper.cancelBooking(eq(BOOKING_ID), eq(OPERATOR_ID), eq("会议改期"), any(LocalDateTime.class)))
                .thenReturn(1);

        MeetingBookingView view = bookingService.cancelBooking(BOOKING_ID, " 会议改期 ", OPERATOR_ID, false);

        assertThat(view.status()).isEqualTo("CANCELLED");
        ArgumentCaptor<LocalDateTime> nowCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(bookingMapper).cancelBooking(eq(BOOKING_ID), eq(OPERATOR_ID), eq("会议改期"), nowCaptor.capture());
        assertThat(nowCaptor.getValue().getNano()).isZero();

        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(cancelled);
        MeetingBookingView again = bookingService.cancelBooking(BOOKING_ID, "再次取消", OPERATOR_ID, false);
        assertThat(again.status()).isEqualTo("CANCELLED");
        verify(bookingMapper).cancelBooking(eq(BOOKING_ID), eq(OPERATOR_ID), eq("会议改期"), any(LocalDateTime.class));
    }

    @Test
    void cancelEnforcesOwnershipAndConflictFallback() {
        MeetingBookingRow bookedOther = row(BOOKING_ID, OTHER_ID, "BOOKED");
        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(bookedOther);
        assertCode(() -> bookingService.cancelBooking(BOOKING_ID, null, OPERATOR_ID, false), ResultCode.FORBIDDEN);
        assertCode(() -> bookingService.cancelBooking(BOOKING_ID, "x".repeat(201), OTHER_ID, false),
                ResultCode.BAD_REQUEST);

        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(bookedOther, row(BOOKING_ID, OTHER_ID, "BOOKED"));
        when(bookingMapper.cancelBooking(eq(BOOKING_ID), eq(OPERATOR_ID), isNull(), any(LocalDateTime.class)))
                .thenReturn(0);
        assertCode(() -> bookingService.cancelBooking(BOOKING_ID, null, OPERATOR_ID, true), ResultCode.CONFLICT);

        when(bookingMapper.selectBookingRowById(BOOKING_ID)).thenReturn(row(BOOKING_ID, OTHER_ID, "BOOKED"),
                row(BOOKING_ID, OTHER_ID, "CANCELLED"));
        assertThat(bookingService.cancelBooking(BOOKING_ID, null, OPERATOR_ID, true).status()).isEqualTo("CANCELLED");
        assertCode(() -> bookingService.cancelBooking(999L, null, OPERATOR_ID, true), ResultCode.NOT_FOUND);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private static MeetingRoom room(Long id, String status) {
        MeetingRoom room = new MeetingRoom();
        room.setId(id);
        room.setName("云杉会议室");
        room.setLocation("3F 东区 305");
        room.setCapacity(12);
        room.setEquipment("4K 电视、白板");
        room.setDescription("适合评审");
        room.setStatus(status);
        room.setSortOrder(0);
        room.setCreatedBy(OPERATOR_ID);
        room.setUpdatedBy(OPERATOR_ID);
        room.setCreatedAt(NOW);
        room.setUpdatedAt(NOW);
        return room;
    }

    private static MeetingUserRow user(Long id, String realName) {
        MeetingUserRow row = new MeetingUserRow();
        row.setUserId(id);
        row.setUsername("user" + id);
        row.setRealName(realName);
        return row;
    }

    private static MeetingBookingRow row(Long id, Long organizerId, String status) {
        MeetingBookingRow row = new MeetingBookingRow();
        row.setId(id);
        row.setBookingNo("MB-20261225-00000001");
        row.setRoomId(ROOM_ID);
        row.setRoomName("云杉会议室");
        row.setRoomLocation("3F 东区 305");
        row.setRoomCapacity(12);
        row.setTitle("产品周会");
        row.setPurpose("评审路线图");
        row.setAttendeeCount(8);
        row.setOrganizerId(organizerId);
        row.setOrganizerName("预约人甲");
        row.setStartTime(LocalDateTime.of(2026, 12, 30, 9, 0));
        row.setEndTime(LocalDateTime.of(2026, 12, 30, 10, 0));
        row.setStatus(status);
        if ("CANCELLED".equals(status)) {
            row.setCancelledAt(LocalDateTime.of(2026, 12, 25, 11, 0));
            row.setCancelledBy(organizerId);
            row.setCancelReason("会议改期");
        }
        row.setCreatedAt(NOW);
        row.setUpdatedAt(NOW);
        return row;
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable callable, ResultCode code) {
        assertThatThrownBy(callable)
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(code);
    }
}