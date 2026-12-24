package com.oa.business.callback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.oa.business.leave.config.LeaveProperties;
import com.oa.business.leave.entity.LeaveApplication;
import com.oa.business.leave.mapper.LeaveApplicationMapper;
import com.oa.business.leave.mapper.LeaveBalanceMapper;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 请假审批回调处理器单元测试：年假通过结算（冻结转已用）、驳回/撤回释放冻结、非年假不动余额、
 * 幂等忽略与余额异常回滚。
 */
class LeaveProcessCallbackHandlerTest {

    private static final long APPLICANT_ID = 11001L;
    private static final long APPROVER_ID = 11003L;
    private static final String BUSINESS_KEY = "LV-20261224-ABCDEF01";
    private static final String PID = "leave-pid-1";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-24T09:30:00Z");

    private LeaveApplicationMapper applicationMapper;
    private LeaveBalanceMapper balanceMapper;
    private LeaveProcessCallbackHandler handler;
    private LeaveApplication application;

    @BeforeEach
    void setUp() {
        applicationMapper = mock(LeaveApplicationMapper.class);
        balanceMapper = mock(LeaveBalanceMapper.class);
        LeaveProperties properties = new LeaveProperties(
                "leaveFlow", "leaveForm", "leave", "GM", new BigDecimal("5.0"), 60, 92);
        handler = new LeaveProcessCallbackHandler(applicationMapper, balanceMapper, properties);

        application = new LeaveApplication();
        application.setId(21L);
        application.setApplyNo(BUSINESS_KEY);
        application.setProcessInstanceId(PID);
        application.setApplicantId(APPLICANT_ID);
        application.setLeaveType("ANNUAL");
        application.setStartDate(LocalDate.of(2026, 12, 28));
        application.setTotalDays(new BigDecimal("3.0"));
        application.setStatus("RUNNING");
        when(applicationMapper.selectByApplyNoAndProcessInstanceId(BUSINESS_KEY, PID))
                .thenReturn(application);
    }

    @Test
    void supportsByBusinessTypeFormKeyOrProcessKeyAndOnlyTerminalStatuses() {
        assertTrue(handler.supports(event("COMPLETED", "leave", "leaveForm", "leaveFlow")));
        assertTrue(handler.supports(event("REJECTED", null, " leaveForm ", null)));
        assertTrue(handler.supports(event("WITHDRAWN", null, null, "leaveFlow")));
        assertFalse(handler.supports(event("APPROVED", "leave", "leaveForm", "leaveFlow")));
        assertFalse(handler.supports(event("RUNNING", "leave", "leaveForm", "leaveFlow")));
        assertFalse(handler.supports(eventWithKey("COMPLETED", " ")));
        assertFalse(handler.supports(null));
        assertFalse(handler.supports(event("COMPLETED", "expense", "expenseForm", "expenseFlow")));
    }

    @Test
    void approvalCompletedSettlesFrozenAnnualDaysIntoUsedDays() {
        when(applicationMapper.finishRunning(
                eq(21L), eq(PID), eq("APPROVED"), eq(APPROVER_ID), any(LocalDateTime.class)))
                .thenReturn(1);
        when(balanceMapper.settleFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID))
                .thenReturn(1);

        handler.handle(event("COMPLETED", "leave", "leaveForm", "leaveFlow"));

        LocalDateTime expectedNow = LocalDateTime.ofInstant(OCCURRED_AT, ZoneId.systemDefault());
        verify(applicationMapper).finishRunning(21L, PID, "APPROVED", APPROVER_ID, expectedNow);
        verify(balanceMapper).settleFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID);
        verify(balanceMapper, never()).releaseFrozenDays(anyLong(), anyInt(), any(), anyLong());
    }

    @Test
    void rejectedAndWithdrawnReleaseFrozenAnnualDaysAndKeepUsedDays() {
        for (String finalStatus : new String[] {"REJECTED", "WITHDRAWN"}) {
            LeaveApplicationMapper mapper = mock(LeaveApplicationMapper.class);
            LeaveBalanceMapper balances = mock(LeaveBalanceMapper.class);
            LeaveProperties properties = new LeaveProperties(
                    "leaveFlow", "leaveForm", "leave", "GM", new BigDecimal("5.0"), 60, 92);
            LeaveProcessCallbackHandler custom = new LeaveProcessCallbackHandler(mapper, balances, properties);
            when(mapper.selectByApplyNoAndProcessInstanceId(BUSINESS_KEY, PID)).thenReturn(application);
            String target = finalStatus;
            when(mapper.finishRunning(eq(21L), eq(PID), eq(target), eq(APPROVER_ID), any(LocalDateTime.class)))
                    .thenReturn(1);
            when(balances.releaseFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID))
                    .thenReturn(1);

            custom.handle(event(finalStatus, "leave", "leaveForm", "leaveFlow"));

            verify(mapper).finishRunning(eq(21L), eq(PID), eq(target), eq(APPROVER_ID), any(LocalDateTime.class));
            verify(balances).releaseFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID);
            verify(balances, never()).settleFrozenDays(anyLong(), anyInt(), any(), anyLong());
        }
    }

    @Test
    void nonAnnualLeaveOnlyUpdatesStatusWithoutTouchingBalance() {
        application.setLeaveType("SICK");
        when(applicationMapper.finishRunning(
                eq(21L), eq(PID), eq("APPROVED"), eq(APPROVER_ID), any(LocalDateTime.class)))
                .thenReturn(1);

        handler.handle(event("COMPLETED", "leave", "leaveForm", "leaveFlow"));

        verify(applicationMapper).finishRunning(21L, PID, "APPROVED", APPROVER_ID,
                LocalDateTime.ofInstant(OCCURRED_AT, ZoneId.systemDefault()));
        verifyNoInteractions(balanceMapper);
    }

    @Test
    void missingOrNonRunningApplicationIsIgnoredIdempotently() {
        when(applicationMapper.selectByApplyNoAndProcessInstanceId(BUSINESS_KEY, PID)).thenReturn(null);
        handler.handle(event("COMPLETED", "leave", "leaveForm", "leaveFlow"));
        verify(applicationMapper, never()).finishRunning(
                anyLong(), anyString(), anyString(), anyLong(), any(LocalDateTime.class));
        verifyNoInteractions(balanceMapper);

        application.setStatus("APPROVED");
        LeaveApplicationMapper mapper = mock(LeaveApplicationMapper.class);
        LeaveBalanceMapper balances = mock(LeaveBalanceMapper.class);
        LeaveProperties properties = new LeaveProperties(
                "leaveFlow", "leaveForm", "leave", "GM", new BigDecimal("5.0"), 60, 92);
        LeaveProcessCallbackHandler custom = new LeaveProcessCallbackHandler(mapper, balances, properties);
        when(mapper.selectByApplyNoAndProcessInstanceId(BUSINESS_KEY, PID)).thenReturn(application);
        custom.handle(event("REJECTED", "leave", "leaveForm", "leaveFlow"));
        verify(mapper, never()).finishRunning(
                anyLong(), anyString(), anyString(), anyLong(), any(LocalDateTime.class));
        verifyNoInteractions(balances);
    }

    @Test
    void conditionalStatusUpdateLosingRaceDoesNotTouchBalance() {
        when(applicationMapper.finishRunning(
                eq(21L), eq(PID), eq("APPROVED"), eq(APPROVER_ID), any(LocalDateTime.class)))
                .thenReturn(0);

        handler.handle(event("COMPLETED", "leave", "leaveForm", "leaveFlow"));

        verifyNoInteractions(balanceMapper);
    }

    @Test
    void abnormalBalanceThrowsConflictSoWorkflowCommandRollsBack() {
        when(applicationMapper.finishRunning(
                eq(21L), eq(PID), eq("APPROVED"), eq(APPROVER_ID), any(LocalDateTime.class)))
                .thenReturn(1);
        when(balanceMapper.settleFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID))
                .thenReturn(0);

        BusinessException settleError = assertThrows(BusinessException.class,
                () -> handler.handle(event("COMPLETED", "leave", "leaveForm", "leaveFlow")));
        assertEquals(ResultCode.CONFLICT, settleError.getResultCode());
        assertEquals("年假余额状态异常，无法结算审批通过的冻结天数", settleError.getMessage());

        LeaveProperties properties = new LeaveProperties(
                "leaveFlow", "leaveForm", "leave", "GM", new BigDecimal("5.0"), 60, 92);
        LeaveApplicationMapper mapper = mock(LeaveApplicationMapper.class);
        LeaveBalanceMapper balances = mock(LeaveBalanceMapper.class);
        LeaveProcessCallbackHandler rejectHandler = new LeaveProcessCallbackHandler(mapper, balances, properties);
        when(mapper.selectByApplyNoAndProcessInstanceId(BUSINESS_KEY, PID)).thenReturn(application);
        when(mapper.finishRunning(eq(21L), eq(PID), eq("REJECTED"), eq(APPROVER_ID), any(LocalDateTime.class)))
                .thenReturn(1);
        when(balances.releaseFrozenDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPROVER_ID))
                .thenReturn(0);

        BusinessException releaseError = assertThrows(BusinessException.class,
                () -> rejectHandler.handle(event("REJECTED", "leave", "leaveForm", "leaveFlow")));
        assertEquals(ResultCode.CONFLICT, releaseError.getResultCode());
        assertEquals("年假余额状态异常，无法释放驳回或撤回的冻结天数", releaseError.getMessage());
    }

    private static WorkflowProcessEndedEvent event(
            String finalStatus, String businessType, String formKey, String processKey) {
        return new WorkflowProcessEndedEvent(
                PID, "leaveFlow:1:1", processKey, BUSINESS_KEY, formKey, businessType,
                finalStatus, "APPROVE", APPROVER_ID, OCCURRED_AT);
    }

    private static WorkflowProcessEndedEvent eventWithKey(String finalStatus, String businessKey) {
        return new WorkflowProcessEndedEvent(
                PID, "leaveFlow:1:1", "leaveFlow", businessKey, "leaveForm", "leave",
                finalStatus, "APPROVE", APPROVER_ID, OCCURRED_AT);
    }
}