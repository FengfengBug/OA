package com.oa.business.callback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;

import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.junit.jupiter.api.Test;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审批回调监听器单元测试：终态映射、处理器分发与事务传播边界（MANDATORY）。
 */
class WorkflowBusinessCallbackListenerTest {

    @Test
    void dispatchesToFirstSupportingHandlerOnly() {
        BusinessProcessCallbackHandler leave = mock(BusinessProcessCallbackHandler.class);
        BusinessProcessCallbackHandler expense = mock(BusinessProcessCallbackHandler.class);
        WorkflowBusinessCallbackListener listener = new WorkflowBusinessCallbackListener(List.of(leave, expense));
        WorkflowProcessEndedEvent event = event("COMPLETED");

        when(leave.supports(event)).thenReturn(false);
        when(expense.supports(event)).thenReturn(true);

        listener.onProcessEnded(event);

        verify(leave, never()).handle(any());
        verify(expense).handle(event);
    }

    @Test
    void ignoresEventWhenNoHandlerSupportsItOrEventIsNull() {
        BusinessProcessCallbackHandler leave = mock(BusinessProcessCallbackHandler.class);
        WorkflowBusinessCallbackListener listener = new WorkflowBusinessCallbackListener(List.of(leave));
        WorkflowProcessEndedEvent event = event("COMPLETED");
        when(leave.supports(event)).thenReturn(false);

        listener.onProcessEnded(event);
        listener.onProcessEnded(null);
        new WorkflowBusinessCallbackListener(null).onProcessEnded(event);

        verify(leave, never()).handle(any());
    }

    @Test
    void listenerRunsInsideExistingTransactionAndListensToSpringEvent() throws Exception {
        Method method = WorkflowBusinessCallbackListener.class
                .getMethod("onProcessEnded", WorkflowProcessEndedEvent.class);
        assertNotNull(method.getAnnotation(EventListener.class));
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertNotNull(transactional);
        assertEquals(Propagation.MANDATORY, transactional.propagation());

        WorkflowBusinessCallbackListener listener = new WorkflowBusinessCallbackListener(List.of());
        BusinessProcessCallbackHandler ignored = mock(BusinessProcessCallbackHandler.class);
        when(ignored.supports(any())).thenReturn(false);
        new WorkflowBusinessCallbackListener(List.of(ignored)).onProcessEnded(event("WITHDRAWN"));
        listener.onProcessEnded(event("REJECTED"));
        verify(ignored, never()).handle(any());
    }

    @Test
    void handlerFailurePropagatesSoWorkflowTransactionRollsBack() {
        BusinessProcessCallbackHandler failing = mock(BusinessProcessCallbackHandler.class);
        BusinessProcessCallbackHandler next = mock(BusinessProcessCallbackHandler.class);
        WorkflowProcessEndedEvent event = event("COMPLETED");
        when(failing.supports(event)).thenReturn(true);
        doThrow(new IllegalStateException("balance update failed")).when(failing).handle(event);
        WorkflowBusinessCallbackListener listener =
                new WorkflowBusinessCallbackListener(List.of(failing, next));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> listener.onProcessEnded(event));

        assertEquals("balance update failed", ex.getMessage());
        verify(failing).handle(event);
        verify(next, never()).supports(any());
        verify(next, never()).handle(any());
    }

    @Test
    void terminalStatusMappingOnlyAcceptsCompletedRejectedWithdrawn() {
        assertEquals("APPROVED", ProcessCallbackSupport.resolveTargetStatus("completed"));
        assertEquals("REJECTED", ProcessCallbackSupport.resolveTargetStatus("REJECTED"));
        assertEquals("WITHDRAWN", ProcessCallbackSupport.resolveTargetStatus(" withdrawn "));
        assertNull(ProcessCallbackSupport.resolveTargetStatus("RUNNING"));
        assertNull(ProcessCallbackSupport.resolveTargetStatus("APPROVED"));
        assertNull(ProcessCallbackSupport.resolveTargetStatus(null));

        assertTrue(ProcessCallbackSupport.isSupportedTargetStatus("APPROVED"));
        assertTrue(ProcessCallbackSupport.isSupportedTargetStatus("REJECTED"));
        assertTrue(ProcessCallbackSupport.isSupportedTargetStatus("WITHDRAWN"));
        assertFalse(ProcessCallbackSupport.isSupportedTargetStatus("CLOSED"));
        assertTrue(ProcessCallbackSupport.matches("leave", " LEAVE "));
        assertFalse(ProcessCallbackSupport.matches(null, "leave"));
    }

    private static WorkflowProcessEndedEvent event(String finalStatus) {
        return new WorkflowProcessEndedEvent(
                "pid-1", "leaveFlow:1:1", "leaveFlow", "LV-20261224-00000001",
                "leaveForm", "leave", finalStatus, "APPROVE", 11003L, Instant.parse("2026-12-24T08:00:00Z"));
    }
}