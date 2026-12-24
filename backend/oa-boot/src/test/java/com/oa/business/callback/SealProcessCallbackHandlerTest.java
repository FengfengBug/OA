package com.oa.business.callback;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.oa.business.procurement.config.SealProperties;
import com.oa.business.procurement.seal.mapper.SealApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 用印审批回调处理器单元测试：终态更新状态与审批通过归档时间（由 SQL 条件写入）。
 */
class SealProcessCallbackHandlerTest {

    private static final long APPROVER_ID = 13004L;
    private static final String BUSINESS_KEY = "SL-20261224-ABCDEF01";
    private static final String PID = "seal-pid-1";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-24T11:00:00Z");

    private SealApplicationMapper mapper;
    private SealProcessCallbackHandler handler;

    @BeforeEach
    void setUp() {
        mapper = mock(SealApplicationMapper.class);
        SealProperties properties = new SealProperties(
                "sealFlow", "sealForm", "seal", "FINANCE", "GM",
                new BigDecimal("50000.00"), 2, 20, 100);
        handler = new SealProcessCallbackHandler(mapper, properties);
    }

    @Test
    void supportsSealIdentifiersAndTerminalEventsOnly() {
        assertTrue(handler.supports(event("COMPLETED", "seal", null, null)));
        assertTrue(handler.supports(event("REJECTED", null, "sealForm", null)));
        assertTrue(handler.supports(event("WITHDRAWN", null, null, "sealFlow")));
        assertFalse(handler.supports(event("APPROVED", "seal", "sealForm", "sealFlow")));
        assertFalse(handler.supports(event("COMPLETED", "purchase", "purchaseForm", "purchaseFlow")));
        assertFalse(handler.supports(null));
    }

    @Test
    void handlePassesTargetStatusAndEventTimeToConditionalUpdate() {
        handler.handle(event("COMPLETED", "seal", "sealForm", "sealFlow"));
        LocalDateTime expectedNow = LocalDateTime.ofInstant(OCCURRED_AT, ZoneId.systemDefault());
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "APPROVED", APPROVER_ID, expectedNow);

        handler.handle(event("REJECTED", "seal", "sealForm", "sealFlow"));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "REJECTED", APPROVER_ID, expectedNow);

        handler.handle(event("WITHDRAWN", "seal", "sealForm", "sealFlow"));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "WITHDRAWN", APPROVER_ID, expectedNow);
    }

    @Test
    void nonTerminalEventIsIgnoredAndNullOccurredAtUsesCurrentTime() {
        handler.handle(event("APPROVED", "seal", "sealForm", "sealFlow"));
        verifyNoInteractions(mapper);

        WorkflowProcessEndedEvent noTime = new WorkflowProcessEndedEvent(
                PID, "sealFlow:1:1", "sealFlow", BUSINESS_KEY, "sealForm", "seal",
                "COMPLETED", "APPROVE", null, null);
        handler.handle(noTime);
        verify(mapper).finishRunning(
                eq(BUSINESS_KEY), eq(PID), eq("APPROVED"), isNull(), any(LocalDateTime.class));
    }

    private static WorkflowProcessEndedEvent event(
            String finalStatus, String businessType, String formKey, String processKey) {
        return new WorkflowProcessEndedEvent(
                PID, "sealFlow:1:1", processKey, BUSINESS_KEY, formKey, businessType,
                finalStatus, "APPROVE", APPROVER_ID, OCCURRED_AT);
    }
}