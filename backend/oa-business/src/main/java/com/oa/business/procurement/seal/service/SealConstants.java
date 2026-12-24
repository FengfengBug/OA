package com.oa.business.procurement.seal.service;

import java.util.List;
import java.util.Set;

/**
 * 用印申请常量。
 */
public final class SealConstants {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final List<String> STATUS_ORDER =
            List.of(STATUS_RUNNING, STATUS_APPROVED, STATUS_REJECTED, STATUS_WITHDRAWN);
    public static final Set<String> STATUSES = Set.copyOf(STATUS_ORDER);

    public static final String TYPE_OFFICIAL = "OFFICIAL";
    public static final String TYPE_CONTRACT = "CONTRACT";
    public static final String TYPE_FINANCE = "FINANCE";
    public static final String TYPE_LEGAL = "LEGAL";
    public static final String TYPE_HR = "HR";
    public static final String TYPE_OTHER = "OTHER";
    public static final List<String> SEAL_TYPE_ORDER =
            List.of(TYPE_OFFICIAL, TYPE_CONTRACT, TYPE_FINANCE, TYPE_LEGAL, TYPE_HR, TYPE_OTHER);
    public static final Set<String> SEAL_TYPES = Set.copyOf(SEAL_TYPE_ORDER);

    private SealConstants() {
    }
}