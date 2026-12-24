package com.oa.business.callback;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.oa.business.procurement.config.PurchaseProperties;
import com.oa.business.procurement.purchase.mapper.PurchaseApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 采购审批回调处理器单元测试：终态更新状态与审批通过归档时间（由 SQL 条件写入）。
 */
class PurchaseProcessCallbackHandlerTest {

    private static final long APPROVER_ID = 13003L;
    private static final String BUSINESS_KEY = "PO-20261224-ABCDEF01";
    private static final String PID = "purchase-pid-1";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-24T10:30:00Z");

    private PurchaseApplicationMapper mapper;
    private PurchaseProcessCallbackHandler handler;

    @BeforeEach
    void setUp() {
        mapper = mock(PurchaseApplicationMapper.class);
        PurchaseProperties properties = new PurchaseProperties(
                "purchaseFlow", "purchaseForm", "purchase", "FINANCE", "GM",
                new BigDecimal("50000.00"), 2, 20, 50);
        handler = new PurchaseProcessCallbackHandler(mapper, properties);
    }

    @Test
    void supportsPurchaseIdentifiersAndTerminalEventsOnly() {
        assertTrue(handler.supports(event("COMPLETED", "purchase", null, null)));
        assertTrue(handler.supports(event("REJECTED", null, "purchaseForm", null)));
        assertTrue(handler.supports(event("WITHDRAWN", null, null, "purchaseFlow")));
        assertFalse(handler.supports(event("APPROVED", "purchase", "purchaseForm", "purchaseFlow")));
        assertFalse(handler.supports(event("COMPLETED", "seal", "sealForm", "sealFlow")));
        assertFalse(handler.supports(null));
    }

    @Test
    void handlePassesTargetStatusAndEventTimeToConditionalUpdate() {
        handler.handle(event("COMPLETED", "purchase", "purchaseForm", "purchaseFlow"));
        LocalDateTime expectedNow = LocalDateTime.ofInstant(OCCURRED_AT, ZoneId.systemDefault());
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "APPROVED", APPROVER_ID, expectedNow);

        handler.handle(event("REJECTED", "purchase", "purchaseForm", "purchaseFlow"));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "REJECTED", APPROVER_ID, expectedNow);

        handler.handle(event("WITHDRAWN", "purchase", "purchaseForm", "purchaseFlow"));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "WITHDRAWN", APPROVER_ID, expectedNow);
    }

    @Test
    void nonTerminalEventIsIgnoredAndZeroRowUpdateIsHarmless() {
        handler.handle(event("RUNNING", "purchase", "purchaseForm", "purchaseFlow"));
        verifyNoInteractions(mapper);

        handler.handle(event("COMPLETED", "purchase", "purchaseForm", "purchaseFlow"));
        verify(mapper).finishRunning(
                eq(BUSINESS_KEY), eq(PID), eq("APPROVED"), eq(APPROVER_ID), any(LocalDateTime.class));

        WorkflowProcessEndedEvent unknownKey = new WorkflowProcessEndedEvent(
                "other-pid", "purchaseFlow:1:1", "purchaseFlow", "PO-OTHER", "purchaseForm", "purchase",
                "REJECTED", "REJECT", APPROVER_ID, OCCURRED_AT);
        assertTrue(handler.supports(unknownKey));
        handler.handle(unknownKey);
        verify(mapper).finishRunning(
                eq("PO-OTHER"), eq("other-pid"), eq("REJECTED"), eq(APPROVER_ID), any(LocalDateTime.class));
    }

    private static WorkflowProcessEndedEvent event(
            String finalStatus, String businessType, String formKey, String processKey) {
        return new WorkflowProcessEndedEvent(
                PID, "purchaseFlow:1:1", processKey, BUSINESS_KEY, formKey, businessType,
                finalStatus, "APPROVE", APPROVER_ID, OCCURRED_AT);
    }
}