package com.oa.business.procurement.purchase.service;

import java.util.List;
import java.util.Set;

/**
 * 采购申请常量。
 */
public final class PurchaseConstants {

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final List<String> STATUS_ORDER =
            List.of(STATUS_RUNNING, STATUS_APPROVED, STATUS_REJECTED, STATUS_WITHDRAWN);
    public static final Set<String> STATUSES = Set.copyOf(STATUS_ORDER);

    private PurchaseConstants() {
    }
}