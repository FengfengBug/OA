package com.oa.business.leave.service;

import java.util.List;
import java.util.Set;

/**
 * 请假申请领域常量（Task5.2）。
 */
public final class LeaveConstants {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final String STATUS_CLOSED = "CLOSED";

    public static final List<String> LEAVE_TYPE_ORDER = List.of(
            "ANNUAL", "COMPENSATORY", "SICK", "PERSONAL", "MARRIAGE", "MATERNITY", "BEREAVEMENT");
    public static final Set<String> LEAVE_TYPES = Set.copyOf(LEAVE_TYPE_ORDER);

    public static final List<String> LEAVE_STATUS_ORDER = List.of(
            STATUS_RUNNING, STATUS_APPROVED, STATUS_REJECTED, STATUS_WITHDRAWN, STATUS_CLOSED);
    public static final Set<String> LEAVE_STATUSES = Set.copyOf(LEAVE_STATUS_ORDER);

    public static final String LEAVE_TYPE_ANNUAL = "ANNUAL";

    public static final String PERIOD_AM = "AM";
    public static final String PERIOD_PM = "PM";
    public static final String PERIOD_FULL = "FULL";
    public static final Set<String> REQUEST_PERIODS = Set.of(PERIOD_AM, PERIOD_PM);

    public static final String BALANCE_EXCEEDED_MESSAGE_PREFIX = "年假余额不足";

    private LeaveConstants() {
    }
}