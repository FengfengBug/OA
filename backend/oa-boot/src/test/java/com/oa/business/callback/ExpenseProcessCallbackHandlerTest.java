package com.oa.business.callback;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.oa.business.expense.config.ExpenseProperties;
import com.oa.business.expense.mapper.ExpenseApplicationMapper;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 报销审批回调处理器单元测试：终态映射、配置匹配与条件更新参数传递。
 */
class ExpenseProcessCallbackHandlerTest {

    private static final long APPROVER_ID = 12003L;
    private static final String BUSINESS_KEY = "EX-20261224-ABCDEF01";
    private static final String PID = "expense-pid-1";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-24T10:00:00Z");

    private ExpenseApplicationMapper mapper;
    private ExpenseProcessCallbackHandler handler;

    @BeforeEach
    void setUp() {
        mapper = mock(ExpenseApplicationMapper.class);
        ExpenseProperties properties = new ExpenseProperties(
                "expenseFlow", "expenseForm", "expense", "FINANCE",
                new BigDecimal("5000.00"), 50, 20, 10, 50);
        handler = new ExpenseProcessCallbackHandler(mapper, properties);
    }

    @Test
    void supportsMatchingBusinessIdentifiersAndTerminalEventsOnly() {
        assertTrue(handler.supports(event("COMPLETED", "expense", null, null)));
        assertTrue(handler.supports(event("REJECTED", null, "expenseForm", null)));
        assertTrue(handler.supports(event("WITHDRAWN", null, null, "expenseFlow")));
        assertFalse(handler.supports(event("APPROVED", "expense", "expenseForm", "expenseFlow")));
        assertFalse(handler.supports(event("COMPLETED", "leave", "leaveForm", "leaveFlow")));
        assertFalse(handler.supports(new WorkflowProcessEndedEvent(
                PID, "expenseFlow:1:1", "expenseFlow", " ", "expenseForm", "expense",
                "COMPLETED", "APPROVE", APPROVER_ID, OCCURRED_AT)));
        assertFalse(handler.supports(null));
    }

    @Test
    void handleMapsCompletedRejectedAndWithdrawnToBusinessStatuses() {
        handler.handle(event("COMPLETED", "expense", "expenseForm", "expenseFlow"));
        LocalDateTime expectedNow = LocalDateTime.ofInstant(OCCURRED_AT, ZoneId.systemDefault());
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "APPROVED", APPROVER_ID, expectedNow);

        handler.handle(event("REJECTED", "expense", "expenseForm", "expenseFlow"));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "REJECTED", APPROVER_ID, expectedNow);

        handler.handle(event("WITHDRAWN", null, "expenseForm", null));
        verify(mapper).finishRunning(BUSINESS_KEY, PID, "WITHDRAWN", APPROVER_ID, expectedNow);
    }

    @Test
    void nonTerminalEventDoesNotTouchMapperAndMissingOperatorFallsBackToNull() {
        handler.handle(event("APPROVED", "expense", "expenseForm", "expenseFlow"));
        verifyNoInteractions(mapper);

        WorkflowProcessEndedEvent noOperator = new WorkflowProcessEndedEvent(
                PID, "expenseFlow:1:1", "expenseFlow", BUSINESS_KEY, "expenseForm", "expense",
                "COMPLETED", "APPROVE", null, OCCURRED_AT);
        handler.handle(noOperator);
        verify(mapper).finishRunning(eq(BUSINESS_KEY), eq(PID), eq("APPROVED"), isNull(), any(LocalDateTime.class));
    }

    private static WorkflowProcessEndedEvent event(
            String finalStatus, String businessType, String formKey, String processKey) {
        return new WorkflowProcessEndedEvent(
                PID, "expenseFlow:1:1", processKey, BUSINESS_KEY, formKey, businessType,
                finalStatus, "APPROVE", APPROVER_ID, OCCURRED_AT);
    }
}