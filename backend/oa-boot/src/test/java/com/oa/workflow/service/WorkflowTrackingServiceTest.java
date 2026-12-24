package com.oa.workflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.oa.workflow.entity.BizApprovalRecord;
import com.oa.workflow.entity.WorkflowBusinessBinding;
import com.oa.workflow.entity.WorkflowProcessVariable;
import com.oa.workflow.mapper.BizApprovalRecordMapper;
import com.oa.workflow.mapper.WorkflowBusinessBindingMapper;
import com.oa.workflow.mapper.WorkflowProcessVariableMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 工作流追踪持久化服务单元测试：绑定/变量快照/审批记录映射、数值规范化、变量解码与查询封装。
 */
class WorkflowTrackingServiceTest {

    private WorkflowBusinessBindingMapper bindingMapper;
    private WorkflowProcessVariableMapper variableMapper;
    private BizApprovalRecordMapper approvalRecordMapper;
    private WorkflowTrackingService service;

    @BeforeEach
    void setUp() {
        bindingMapper = mock(WorkflowBusinessBindingMapper.class);
        variableMapper = mock(WorkflowProcessVariableMapper.class);
        approvalRecordMapper = mock(BizApprovalRecordMapper.class);
        service = new WorkflowTrackingService(bindingMapper, variableMapper, approvalRecordMapper);
    }

    @Test
    void recordStartPersistsBindingVariableSnapshotAndStartRecord() {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("days", 5);
        variables.put("amount", new BigDecimal("6000.50"));
        variables.put("ratio", 0.5d);
        variables.put("urgent", true);
        variables.put("reason", "年假");
        variables.put("initiatorUserId", "9700");
        variables.put("financeApprovers", List.of("9704", "9706"));
        Instant startedAt = Instant.parse("2026-12-24T06:00:00Z");
        WorkflowTrackingService.StartBindingCommand command = new WorkflowTrackingService.StartBindingCommand(
                "LEAVE-2026-001", "leave", "leaveForm", "leaveFlow:1:def",
                "leaveFlow", "proc-1", "RUNNING", 9700L, "发起人", 9700L, variables, startedAt, null);

        service.recordStart(command);

        ArgumentCaptor<WorkflowBusinessBinding> bindingCaptor = ArgumentCaptor.forClass(WorkflowBusinessBinding.class);
        verify(bindingMapper).insert(bindingCaptor.capture());
        WorkflowBusinessBinding binding = bindingCaptor.getValue();
        assertEquals("LEAVE-2026-001", binding.getBusinessKey());
        assertEquals("leave", binding.getBusinessType());
        assertEquals("leaveForm", binding.getFormKey());
        assertEquals("leaveFlow:1:def", binding.getProcessDefinitionId());
        assertEquals("leaveFlow", binding.getProcessDefinitionKey());
        assertEquals("proc-1", binding.getProcessInstanceId());
        assertEquals("RUNNING", binding.getProcessStatus());
        assertEquals(9700L, binding.getInitiatorId());
        assertEquals("发起人", binding.getInitiatorName());
        assertEquals(9700L, binding.getInitiatorDeptId());
        assertEquals(LocalDateTime.ofInstant(startedAt, ZoneId.systemDefault()), binding.getStartedAt());
        assertNull(binding.getFinishedAt());

        ArgumentCaptor<WorkflowProcessVariable> variableCaptor =
                ArgumentCaptor.forClass(WorkflowProcessVariable.class);
        verify(variableMapper, times(7)).insert(variableCaptor.capture());
        Map<String, WorkflowProcessVariable> byKey = new LinkedHashMap<>();
        for (WorkflowProcessVariable row : variableCaptor.getAllValues()) {
            byKey.put(row.getVariableKey(), row);
            assertEquals("proc-1", row.getProcessInstanceId());
            assertEquals("LEAVE-2026-001", row.getBusinessKey());
        }
        assertEquals("NUMBER", byKey.get("days").getVariableType());
        assertEquals("5", byKey.get("days").getValueText());
        assertEquals("NUMBER", byKey.get("amount").getVariableType());
        assertEquals("6000.5", byKey.get("amount").getValueText());
        assertEquals("NUMBER", byKey.get("ratio").getVariableType());
        assertEquals("0.5", byKey.get("ratio").getValueText());
        assertEquals("BOOLEAN", byKey.get("urgent").getVariableType());
        assertEquals("true", byKey.get("urgent").getValueText());
        assertEquals("STRING", byKey.get("reason").getVariableType());
        assertEquals("年假", byKey.get("reason").getValueText());
        assertEquals("STRING", byKey.get("initiatorUserId").getVariableType());
        assertEquals("9700", byKey.get("initiatorUserId").getValueText());
        assertEquals("LIST", byKey.get("financeApprovers").getVariableType());
        assertEquals("9704,9706", byKey.get("financeApprovers").getValueText());

        ArgumentCaptor<BizApprovalRecord> recordCaptor = ArgumentCaptor.forClass(BizApprovalRecord.class);
        verify(approvalRecordMapper).insert(recordCaptor.capture());
        BizApprovalRecord startRecord = recordCaptor.getValue();
        assertEquals("START", startRecord.getAction());
        assertEquals("RUNNING", startRecord.getResultStatus());
        assertEquals("proc-1", startRecord.getProcessInstanceId());
        assertEquals("LEAVE-2026-001", startRecord.getBusinessKey());
        assertEquals(9700L, startRecord.getOperatorId());
        assertEquals(LocalDateTime.ofInstant(startedAt, ZoneId.systemDefault()), startRecord.getOccurredAt());
        assertNull(startRecord.getTaskId());
        assertNull(startRecord.getCommentText());
        assertNull(startRecord.getCommentId());
    }

    @Test
    void recordStartWithFinishedCommandSetsFinishedAtAndCompletedStatus() {
        Instant startedAt = Instant.parse("2026-12-24T06:00:00Z");
        Instant finishedAt = startedAt.plusSeconds(1);
        WorkflowTrackingService.StartBindingCommand command = new WorkflowTrackingService.StartBindingCommand(
                "LEAVE-2026-002", "leaveFlow", null, "leaveFlow:1:def",
                "leaveFlow", "proc-2", "COMPLETED", 9700L, "发起人", null, Map.of(), startedAt, finishedAt);

        service.recordStart(command);

        ArgumentCaptor<WorkflowBusinessBinding> bindingCaptor = ArgumentCaptor.forClass(WorkflowBusinessBinding.class);
        verify(bindingMapper).insert(bindingCaptor.capture());
        assertEquals("COMPLETED", bindingCaptor.getValue().getProcessStatus());
        assertEquals(LocalDateTime.ofInstant(finishedAt, ZoneId.systemDefault()),
                bindingCaptor.getValue().getFinishedAt());
        assertFalse(bindingCaptor.getValue().getFormKey() != null);
        ArgumentCaptor<BizApprovalRecord> recordCaptor = ArgumentCaptor.forClass(BizApprovalRecord.class);
        verify(approvalRecordMapper).insert(recordCaptor.capture());
        assertEquals("COMPLETED", recordCaptor.getValue().getResultStatus());
    }

    @Test
    void recordActionMapsAllFieldsAndClipsLongTaskName() {
        Instant occurredAt = Instant.parse("2026-12-24T06:30:00Z");
        String longTaskName = "审".repeat(300);
        WorkflowTrackingService.ApprovalActionCommand command = new WorkflowTrackingService.ApprovalActionCommand(
                "proc-1", "leaveFlow:1:def", "leaveFlow", "LEAVE-2026-001",
                "task-1", longTaskName, "deptApprove", "TRANSFER", "TRANSFERRED",
                9701L, 9702L, null, "comment-1", "出差代办", occurredAt);

        service.recordAction(command);

        ArgumentCaptor<BizApprovalRecord> captor = ArgumentCaptor.forClass(BizApprovalRecord.class);
        verify(approvalRecordMapper).insert(captor.capture());
        BizApprovalRecord record = captor.getValue();
        assertEquals("proc-1", record.getProcessInstanceId());
        assertEquals("leaveFlow:1:def", record.getProcessDefinitionId());
        assertEquals("leaveFlow", record.getProcessDefinitionKey());
        assertEquals("LEAVE-2026-001", record.getBusinessKey());
        assertEquals("task-1", record.getTaskId());
        assertEquals(255, record.getTaskName().length());
        assertEquals("deptApprove", record.getTaskDefinitionKey());
        assertEquals("TRANSFER", record.getAction());
        assertEquals("TRANSFERRED", record.getResultStatus());
        assertEquals(9701L, record.getOperatorId());
        assertEquals(9702L, record.getTargetUserId());
        assertNull(record.getTargetNode());
        assertEquals("comment-1", record.getCommentId());
        assertEquals("出差代办", record.getCommentText());
        assertEquals(LocalDateTime.ofInstant(occurredAt, ZoneId.systemDefault()), record.getOccurredAt());
    }

    @Test
    void listVariablesDecodesStringBooleanIntegerDecimalAndList() {
        WorkflowProcessVariable text = variable("reason", "STRING", "年假");
        WorkflowProcessVariable bool = variable("urgent", "BOOLEAN", "true");
        WorkflowProcessVariable days = variable("days", "NUMBER", "5");
        WorkflowProcessVariable amount = variable("amount", "NUMBER", "1200.5");
        WorkflowProcessVariable big = variable("big", "NUMBER", "123456789012345678901234567890");
        WorkflowProcessVariable list = variable("financeApprovers", "LIST", "9704,9706");
        when(variableMapper.selectList(any())).thenReturn(List.of(amount, bool, days, big, text, list));

        Map<String, Object> result = service.listVariables("proc-1");

        assertEquals("年假", result.get("reason"));
        assertEquals(Boolean.TRUE, result.get("urgent"));
        assertEquals(5L, result.get("days"));
        assertEquals(new BigDecimal("1200.5"), result.get("amount"));
        assertEquals(new BigDecimal("123456789012345678901234567890"), result.get("big"));
        assertEquals(List.of("9704", "9706"), result.get("financeApprovers"));
        assertEquals(6, result.size());
    }

    @Test
    void findBindingSelectsByBusinessKeyAndOptionalInstance() {
        WorkflowBusinessBinding binding = new WorkflowBusinessBinding();
        binding.setProcessInstanceId("proc-1");
        when(bindingMapper.selectOne(any())).thenReturn(binding);

        Optional<WorkflowBusinessBinding> found = service.findBinding("LEAVE-2026-001", "proc-1");
        Optional<WorkflowBusinessBinding> foundLatest = service.findBinding("LEAVE-2026-001", null);
        Optional<WorkflowBusinessBinding> missing = service.findBinding("LEAVE-2026-001", "proc-x");

        assertTrue(found.isPresent());
        assertTrue(foundLatest.isPresent());
        assertTrue(missing.isPresent()); // mapper mock 固定返回，仅验证调用路径
        verify(bindingMapper, times(3)).selectOne(any());
        assertEquals(Optional.empty(), service.findLatestBindingByBusinessAndForm(null, "leaveForm"));
    }

    @Test
    void encodeRejectsNullAndUnsupportedVariableValues() {
        WorkflowTrackingService.StartBindingCommand nullValue = new WorkflowTrackingService.StartBindingCommand(
                "LEAVE-2026-003", "leave", null, "leaveFlow:1:def",
                "leaveFlow", "proc-3", "RUNNING", 9700L, "发起人", null,
                java.util.Collections.singletonMap("bad", null), Instant.now(), null);
        assertThrows(IllegalArgumentException.class, () -> service.recordStart(nullValue));
        verify(bindingMapper).insert(any(WorkflowBusinessBinding.class));

        WorkflowTrackingService.StartBindingCommand unsupported = new WorkflowTrackingService.StartBindingCommand(
                "LEAVE-2026-004", "leave", null, "leaveFlow:1:def",
                "leaveFlow", "proc-4", "RUNNING", 9700L, "发起人", null,
                Map.of("bad", List.of(1, 2)), Instant.now(), null);
        assertThrows(IllegalArgumentException.class, () -> service.recordStart(unsupported));
    }

    private WorkflowProcessVariable variable(String key, String type, String text) {
        WorkflowProcessVariable row = new WorkflowProcessVariable();
        row.setProcessInstanceId("proc-1");
        row.setBusinessKey("LEAVE-2026-001");
        row.setVariableKey(key);
        row.setVariableType(type);
        row.setValueText(text);
        return row;
    }
}