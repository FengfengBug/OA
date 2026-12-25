package com.oa.collaboration.meeting.service;

import java.util.Set;

/**
 * 会议室预约模块常量（Task7.2）。
 */
public final class MeetingConstants {

    public static final String ROOM_ENABLED = "ENABLED";
    public static final String ROOM_DISABLED = "DISABLED";
    public static final Set<String> ROOM_STATUSES = Set.of(ROOM_ENABLED, ROOM_DISABLED);

    public static final String BOOKING_BOOKED = "BOOKED";
    public static final String BOOKING_CANCELLED = "CANCELLED";
    public static final Set<String> BOOKING_STATUSES = Set.of(BOOKING_BOOKED, BOOKING_CANCELLED);

    public static final String SCOPE_MINE = "MINE";
    public static final String SCOPE_ALL = "ALL";
    public static final String FILTER_ALL = "ALL";

    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_DURATION_HOURS = 12;
    public static final int MAX_ROOM_NAME_LENGTH = 64;
    public static final int MAX_ROOM_LOCATION_LENGTH = 128;
    public static final int MAX_ROOM_EQUIPMENT_LENGTH = 255;
    public static final int MAX_ROOM_DESCRIPTION_LENGTH = 500;
    public static final int MAX_BOOKING_TITLE_LENGTH = 100;
    public static final int MAX_BOOKING_PURPOSE_LENGTH = 500;
    public static final int MAX_CANCEL_REASON_LENGTH = 200;
    public static final int MAX_KEYWORD_LENGTH = 64;
    public static final int MAX_SORT_ORDER = 9999;

    private MeetingConstants() {
    }
}