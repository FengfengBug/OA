package com.oa.business.expense.service;

import java.util.List;
import java.util.Set;

/**
 * 报销业务常量（Task5.3）。
 */
public final class ExpenseConstants {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final List<String> STATUS_ORDER =
            List.of(STATUS_RUNNING, STATUS_APPROVED, STATUS_REJECTED, STATUS_WITHDRAWN);
    public static final Set<String> STATUSES = Set.copyOf(STATUS_ORDER);

    public static final String PAYMENT_UNPAID = "UNPAID";
    public static final String PAYMENT_PAID = "PAID";
    public static final List<String> PAYMENT_STATUS_ORDER = List.of(PAYMENT_UNPAID, PAYMENT_PAID);
    public static final Set<String> PAYMENT_STATUSES = Set.copyOf(PAYMENT_STATUS_ORDER);

    public static final String CATEGORY_TRAVEL = "TRAVEL";
    public static final String CATEGORY_TRANSPORT = "TRANSPORT";
    public static final String CATEGORY_HOTEL = "HOTEL";
    public static final String CATEGORY_MEAL = "MEAL";
    public static final String CATEGORY_OFFICE = "OFFICE";
    public static final String CATEGORY_COMMUNICATION = "COMMUNICATION";
    public static final String CATEGORY_OTHER = "OTHER";
    public static final List<String> CATEGORY_ORDER = List.of(
            CATEGORY_TRAVEL, CATEGORY_TRANSPORT, CATEGORY_HOTEL, CATEGORY_MEAL,
            CATEGORY_OFFICE, CATEGORY_COMMUNICATION, CATEGORY_OTHER);
    public static final Set<String> CATEGORIES = Set.copyOf(CATEGORY_ORDER);

    private ExpenseConstants() {
    }
}