package com.oa.workflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.WorkflowCcResult;
import com.oa.workflow.dto.WorkflowCommandResult;
import com.oa.workflow.entity.WorkflowBusinessBinding;
import com.oa.workflow.event.WorkflowNotificationEvent;
import com.oa.workflow.event.WorkflowNotificationType;
import com.oa.workflow.event.WorkflowProcessEndedEvent;
import com.oa.workflow.spi.WorkflowCommandGuard;
import com.oa.workflow.spi.WorkflowOperatorProvider;
import com.oa.workflow.spi.WorkflowUserDirectory;
import com.oa.workflow.spi.WorkflowUserProfile;

import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.history.HistoricProcessInstanceQuery;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.repository.ProcessDefinitionQuery;
import org.flowable.engine.runtime.ChangeActivityStateBuilder;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.runtime.ProcessInstanceQuery;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.flowable.task.api.history.HistoricTaskInstanceQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 统一 WorkflowService 单元测试：启动/同意/驳回/撤回/转办/加签/委派/催办，
 * 覆盖归属校验、幂等重放、并发锁、加签门槛、委派退回与异常映射（不依赖数据库/Redis）。
 */
class WorkflowServiceTest {

    private static final long STARTER_ID = 9700L;
    private static final long APPROVER_ID = 9701L;
    private static final long APPROVER2_ID = 9702L;
    private static final long GM_ID = 9703L;
    private static final long OUTSIDER_ID = 9704L;
    private static final String PID = "proc-1";
    private static final String DEF_ID = "leaveFlow:1:1";
    private static final String PROCESS_KEY = "leaveFlow";
    private static final String BUSINESS_KEY = "LEAVE-2026-001";
    private static final String TASK_ID = "task-1";

    private RepositoryService repositoryService;
    private RuntimeService runtimeService;
    private TaskService taskService;
    private HistoryService historyService;
    private WorkflowOperatorProvider operatorProvider;
    private WorkflowUserDirectory userDirectory;
    private WorkflowTrackingService trackingService;
    private ApplicationEventPublisher eventPublisher;
    private InMemoryCommandGuard guard;
    private WorkflowService service;

    private TaskQuery taskQuery;
    private HistoricProcessInstanceQuery historicProcessQuery;
    private HistoricTaskInstanceQuery historicTaskQuery;
    private ProcessInstanceQuery processQuery;

    @BeforeEach
    void setUp() {
        repositoryService = mock(RepositoryService.class);
        runtimeService = mock(RuntimeService.class);
        taskService = mock(TaskService.class);
        historyService = mock(HistoryService.class);
        operatorProvider = mock(WorkflowOperatorProvider.class);
        userDirectory = mock(WorkflowUserDirectory.class);
        trackingService = mock(WorkflowTrackingService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        guard = new InMemoryCommandGuard();
        service = new WorkflowService(repositoryService, runtimeService, taskService, historyService,
                operatorProvider, userDirectory, guard, trackingService, eventPublisher);

        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);
        when(taskService.createTaskQuery()).thenAnswer(invocation -> taskQuery);
        when(historyService.createHistoricProcessInstanceQuery()).thenAnswer(invocation -> historicProcessQuery);
        when(historyService.createHistoricTaskInstanceQuery()).thenAnswer(invocation -> historicTaskQuery);
        when(runtimeService.createProcessInstanceQuery()).thenAnswer(invocation -> processQuery);

        taskQuery = mock(TaskQuery.class, Answers.RETURNS_SELF);
        historicProcessQuery = mock(HistoricProcessInstanceQuery.class, Answers.RETURNS_SELF);
        historicTaskQuery = mock(HistoricTaskInstanceQuery.class, Answers.RETURNS_SELF);
        processQuery = mock(ProcessInstanceQuery.class, Answers.RETURNS_SELF);
    }

    @Test
    void startProcessWritesStandardVariablesAndReplaysIdempotently() {
        WorkflowUserProfile profile = new WorkflowUserProfile(STARTER_ID, "it_wf_starter", "发起人",
                9700L, List.of("IT_WF_EXEC", "DEPT_MANAGER"));
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(profile));

        ProcessDefinitionQuery definitionQuery = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(definitionQuery);
        ProcessDefinition definition = definition(0);
        when(definitionQuery.listPage(0, 1)).thenReturn(List.of(definition));

        ProcessInstance instance = mock(ProcessInstance.class);
        when(instance.getId()).thenReturn(PID);
        when(runtimeService.startProcessInstanceById(eq(DEF_ID), eq(BUSINESS_KEY), any())).thenReturn(instance);
        when(processQuery.count()).thenReturn(0L);
        when(processQuery.singleResult()).thenReturn(instance);
        Task initial = task("task-init", PID, "deptApprove", "9701");
        when(taskQuery.list()).thenReturn(List.of(initial));

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("days", 5);
        variables.put("amount", 6000);
        variables.put("deptApprover", "9701");
        variables.put("financeApprovers", List.of("9704", "9706"));

        WorkflowCommandResult result = service.startProcess(PROCESS_KEY, BUSINESS_KEY, "leaveForm", "leave", variables, null);

        assertEquals("START", result.action());
        assertEquals(PID, result.processInstanceId());
        assertEquals(DEF_ID, result.processDefinitionId());
        assertEquals(PROCESS_KEY, result.processDefinitionKey());
        assertEquals(BUSINESS_KEY, result.businessKey());
        assertEquals("RUNNING", result.status());
        assertEquals("9700", result.operatorId());
        assertFalse(result.processEnded());
        assertFalse(result.idempotentReplay());
        assertEquals(List.of("task-init"), result.activeTaskIds());
        assertNull(Authentication.getAuthenticatedUserId());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(runtimeService).startProcessInstanceById(eq(DEF_ID), eq(BUSINESS_KEY), varsCaptor.capture());
        Map<String, Object> written = varsCaptor.getValue();
        assertEquals("9700", written.get("initiatorUserId"));
        assertEquals("发起人", written.get("initiatorName"));
        assertEquals(9700L, written.get("initiatorDeptId"));
        assertEquals("IT_WF_EXEC,DEPT_MANAGER", written.get("initiatorRoles"));
        assertEquals("leaveForm", written.get("formKey"));
        assertEquals(BUSINESS_KEY, written.get("businessKey"));
        assertEquals(5, written.get("days"));
        assertEquals(6000, written.get("amount"));
        assertEquals("9701", written.get("deptApprover"));
        assertEquals(List.of("9704", "9706"), written.get("financeApprovers"));

        WorkflowCommandResult replay = service.startProcess(PROCESS_KEY, BUSINESS_KEY, "leaveForm", "leave", variables, null);
        assertTrue(replay.idempotentReplay());
        assertEquals(PID, replay.processInstanceId());
        assertEquals("RUNNING", replay.status());
        assertFalse(replay.processEnded());
        verify(runtimeService, times(1)).startProcessInstanceById(eq(DEF_ID), eq(BUSINESS_KEY), any());

        ArgumentCaptor<WorkflowTrackingService.StartBindingCommand> startCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.StartBindingCommand.class);
        verify(trackingService, times(1)).recordStart(startCaptor.capture());
        WorkflowTrackingService.StartBindingCommand tracking = startCaptor.getValue();
        assertEquals(BUSINESS_KEY, tracking.businessKey());
        assertEquals("leave", tracking.businessType());
        assertEquals("leaveForm", tracking.formKey());
        assertEquals(DEF_ID, tracking.processDefinitionId());
        assertEquals(PROCESS_KEY, tracking.processDefinitionKey());
        assertEquals(PID, tracking.processInstanceId());
        assertEquals("RUNNING", tracking.processStatus());
        assertEquals(STARTER_ID, tracking.initiatorId());
        assertEquals("发起人", tracking.initiatorName());
        assertEquals(9700L, tracking.initiatorDeptId());
        assertEquals("9700", tracking.variables().get("initiatorUserId"));
        assertEquals("leaveForm", tracking.variables().get("formKey"));
        assertEquals(5, tracking.variables().get("days"));
        assertEquals(6000, tracking.variables().get("amount"));
        assertEquals(List.of("9704", "9706"), tracking.variables().get("financeApprovers"));
        assertNull(tracking.finishedAt());
    }

    @Test
    void startProcessThreeArgOverloadResolvesProcessKeyFromExistingBinding() {
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(STARTER_ID, "starter", null, null, List.of())));
        com.oa.workflow.entity.WorkflowBusinessBinding binding =
                new com.oa.workflow.entity.WorkflowBusinessBinding();
        binding.setProcessDefinitionKey("boundLeaveFlow");
        when(trackingService.findLatestBindingByBusinessAndForm(BUSINESS_KEY, "leaveForm"))
                .thenReturn(Optional.of(binding));
        ProcessDefinitionQuery definitionQuery = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(definitionQuery);
        ProcessDefinition definition = definition(0);
        when(definitionQuery.listPage(0, 1)).thenReturn(List.of(definition));
        ProcessInstance instance = mock(ProcessInstance.class);
        when(instance.getId()).thenReturn(PID);
        when(runtimeService.startProcessInstanceById(eq(DEF_ID), eq(BUSINESS_KEY), any())).thenReturn(instance);
        when(processQuery.count()).thenReturn(0L);
        when(processQuery.singleResult()).thenReturn(null);
        when(taskQuery.list()).thenReturn(List.of());

        WorkflowCommandResult result = service.startProcess(BUSINESS_KEY, "leaveForm", Map.of("days", 1));

        assertEquals("COMPLETED", result.status());
        verify(definitionQuery).processDefinitionKey("boundLeaveFlow");
        ArgumentCaptor<WorkflowTrackingService.StartBindingCommand> startCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.StartBindingCommand.class);
        verify(trackingService).recordStart(startCaptor.capture());
        assertEquals("leaveForm", startCaptor.getValue().businessType());
        assertEquals("leaveForm", startCaptor.getValue().formKey());
    }

    @Test
    void startProcessThreeArgOverloadUsesFormKeyAsProcessKey() {
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(STARTER_ID, "starter", null, null, List.of())));
        ProcessDefinitionQuery definitionQuery = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(definitionQuery);
        ProcessDefinition definition = definition(0);
        when(definitionQuery.listPage(0, 1)).thenReturn(List.of(definition));
        ProcessInstance instance = mock(ProcessInstance.class);
        when(instance.getId()).thenReturn(PID);
        when(runtimeService.startProcessInstanceById(eq(DEF_ID), eq(BUSINESS_KEY), any())).thenReturn(instance);
        when(processQuery.count()).thenReturn(0L);
        when(processQuery.singleResult()).thenAnswer(invocation -> null);
        when(taskQuery.list()).thenReturn(List.of());

        WorkflowCommandResult result = service.startProcess(BUSINESS_KEY, PROCESS_KEY, Map.of("days", 1));

        assertEquals("COMPLETED", result.status());
        assertTrue(result.processEnded());
        assertTrue(result.activeTaskIds().isEmpty());
        verify(repositoryService.createProcessDefinitionQuery()).processDefinitionKey(PROCESS_KEY);
        WorkflowProcessEndedEvent event = capturePublishedEvent();
        assertEquals("COMPLETED", event.finalStatus());
        assertEquals("START", event.action());
        assertEquals(STARTER_ID, event.operatorId());
        assertEquals(PROCESS_KEY, event.processDefinitionKey());
    }

    @Test
    void startProcessRejectsDuplicateRunningBusinessKey() {
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(STARTER_ID, "starter", "发起人", 9700L, List.of())));
        when(processQuery.count()).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, Map.of(), null));
        assertEquals(ResultCode.CONFLICT, ex.getResultCode());
        assertEquals("业务单据已存在运行中的流程实例: " + BUSINESS_KEY, ex.getMessage());
        verify(repositoryService, never()).createProcessDefinitionQuery();
    }

    @Test
    void startProcessRejectsMissingAndSuspendedDefinitions() {
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(STARTER_ID, "starter", "发起人", 9700L, List.of())));
        when(processQuery.count()).thenReturn(0L);
        ProcessDefinitionQuery definitionQuery = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(definitionQuery);
        when(definitionQuery.listPage(0, 1)).thenReturn(List.of());

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.startProcess("missingFlow", BUSINESS_KEY, null, Map.of(), null));
        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
        assertEquals("流程定义不存在: missingFlow", missing.getMessage());

        ProcessDefinition suspended = definition(1);
        when(definitionQuery.listPage(0, 1)).thenReturn(List.of(suspended));
        BusinessException suspendedEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, Map.of(), null));
        assertEquals(ResultCode.CONFLICT, suspendedEx.getResultCode());
        assertEquals("流程定义已挂起，无法启动: " + PROCESS_KEY, suspendedEx.getMessage());
    }

    @Test
    void startProcessValidatesVariables() {
        when(userDirectory.findActiveUser(STARTER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(STARTER_ID, "starter", "发起人", 9700L, List.of())));

        Map<String, Object> reserved = new HashMap<>();
        reserved.put("initiatorUserId", "9999");
        BusinessException reservedEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, reserved, null));
        assertEquals(ResultCode.BAD_REQUEST, reservedEx.getResultCode());
        assertTrue(reservedEx.getMessage().contains("系统保留变量"));

        Map<String, Object> invalidKey = new HashMap<>();
        invalidKey.put("bad-key", "x");
        BusinessException keyEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, invalidKey, null));
        assertTrue(keyEx.getMessage().contains("流程变量名不合法"));

        Map<String, Object> nested = new HashMap<>();
        nested.put("extra", Map.of("a", 1));
        BusinessException typeEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, nested, null));
        assertTrue(typeEx.getMessage().contains("仅支持字符串、布尔值、数字或字符串列表"));

        Map<String, Object> emptyList = new HashMap<>();
        emptyList.put("approvers", List.of());
        BusinessException emptyEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, emptyList, null));
        assertTrue(emptyEx.getMessage().contains("列表不能为空"));

        Map<String, Object> nonStringList = new HashMap<>();
        nonStringList.put("approvers", List.of(1, 2));
        BusinessException elementEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, nonStringList, null));
        assertTrue(elementEx.getMessage().contains("列表元素必须为非空字符串"));

        Map<String, Object> blankElement = new HashMap<>();
        blankElement.put("approvers", List.of("9701", " "));
        BusinessException blankEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, blankElement, null));
        assertTrue(blankEx.getMessage().contains("列表元素必须为非空字符串"));

        Map<String, Object> commaElement = new HashMap<>();
        commaElement.put("approvers", List.of("9701,9702"));
        BusinessException commaEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, commaElement, null));
        assertTrue(commaEx.getMessage().contains("列表元素不能包含逗号或换行"));

        Map<String, Object> tooManyItems = new HashMap<>();
        tooManyItems.put("approvers", java.util.Collections.nCopies(
                WorkflowService.MAX_LIST_VARIABLE_ITEMS + 1, "9701"));
        BusinessException sizeEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, tooManyItems, null));
        assertTrue(sizeEx.getMessage().contains("列表元素数量不能超过"));

        Map<String, Object> tooLong = new HashMap<>();
        tooLong.put("reason", "x".repeat(WorkflowService.MAX_STRING_VARIABLE_LENGTH + 1));
        BusinessException lengthEx = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, tooLong, null));
        assertTrue(lengthEx.getMessage().contains("字符串长度不能超过"));

        BusinessException badRequestId = assertThrows(BusinessException.class,
                () -> service.startProcess(PROCESS_KEY, BUSINESS_KEY, null, Map.of(), "bad key!"));
        assertTrue(badRequestId.getMessage().contains("Idempotency-Key"));
        verifyNoInteractions(repositoryService, runtimeService);
    }

    @Test
    void approveCompletesTaskAndReplaysWithoutDuplicateCompletion() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        Task next = task("task-2", PID, "gmApprove", "9703");
        stubTaskQuery(current, next, List.of(next));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.approve(TASK_ID, "同意");

        assertEquals("APPROVE", result.action());
        assertEquals("APPROVED", result.status());
        assertEquals("9701", result.assignee());
        assertEquals("deptApprove", result.taskDefinitionKey());
        assertEquals(List.of("task-2"), result.activeTaskIds());
        assertFalse(result.processEnded());
        assertFalse(result.idempotentReplay());
        verify(taskService).addComment(TASK_ID, PID, "approve", "同意");
        verify(taskService).complete(TASK_ID);

        WorkflowCommandResult replay = service.approve(TASK_ID, "同意");
        assertTrue(replay.idempotentReplay());
        assertEquals("task-2", replay.activeTaskIds().getFirst());
        verify(taskService, times(1)).complete(TASK_ID);

        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> actionCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService, times(1)).recordAction(actionCaptor.capture());
        assertEquals("APPROVE", actionCaptor.getValue().action());
        assertEquals("APPROVED", actionCaptor.getValue().resultStatus());
        assertEquals("同意", actionCaptor.getValue().commentText());
        assertEquals(TASK_ID, actionCaptor.getValue().taskId());
        assertEquals("部门审批", actionCaptor.getValue().taskName());
        assertEquals(APPROVER_ID, actionCaptor.getValue().operatorId());
        assertEquals(PROCESS_KEY, actionCaptor.getValue().processDefinitionKey());
        assertEquals(BUSINESS_KEY, actionCaptor.getValue().businessKey());
        verify(trackingService, never()).updateProcessStatus(anyString(), anyString(), any());
        ArgumentCaptor<WorkflowNotificationEvent> notificationCaptor =
                ArgumentCaptor.forClass(WorkflowNotificationEvent.class);
        verify(eventPublisher, times(1)).publishEvent(notificationCaptor.capture());
        WorkflowNotificationEvent notification = notificationCaptor.getValue();
        assertEquals(WorkflowNotificationType.TASK_CREATED, notification.type());
        assertEquals(List.of(9703L), notification.recipientUserIds());
        assertEquals("task-2", notification.taskId());
        assertEquals(APPROVER_ID, notification.actorId());
        assertEquals(PROCESS_KEY, notification.processDefinitionKey());
        assertEquals(BUSINESS_KEY, notification.businessKey());
    }

    @Test
    void approveMarksProcessCompletedWhenNoRunningInstanceRemains() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "lastStep", "9701");
        stubTaskQuery(current, current, List.of());
        stubHistoricProcess(PID, "9700");
        stubBinding("leave", "leaveForm");
        when(processQuery.singleResult()).thenReturn(null);

        WorkflowCommandResult result = service.approve(TASK_ID, null);

        assertEquals("COMPLETED", result.status());
        assertTrue(result.processEnded());
        assertTrue(result.activeTaskIds().isEmpty());
        verify(taskService).addComment(TASK_ID, PID, "approve", "同意");
        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> actionCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService).recordAction(actionCaptor.capture());
        assertEquals("APPROVE", actionCaptor.getValue().action());
        assertEquals("COMPLETED", actionCaptor.getValue().resultStatus());
        assertEquals("同意", actionCaptor.getValue().commentText());
        verify(trackingService).updateProcessStatus(eq(PID), eq("COMPLETED"), any());

        WorkflowProcessEndedEvent event = capturePublishedEvent();
        assertEquals(PID, event.processInstanceId());
        assertEquals(DEF_ID, event.processDefinitionId());
        assertEquals(PROCESS_KEY, event.processDefinitionKey());
        assertEquals(BUSINESS_KEY, event.businessKey());
        assertEquals("leaveForm", event.formKey());
        assertEquals("leave", event.businessType());
        assertEquals("COMPLETED", event.finalStatus());
        assertEquals("APPROVE", event.action());
        assertEquals(APPROVER_ID, event.operatorId());
        assertTrue(event.occurredAt() != null);
    }

    @Test
    void explicitIdempotencyKeyIsScopedToTaskAndDoesNotReplayAcrossTasks() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task taskA = task("task-a", PID, "deptApprove", "9701");
        Task taskB = task("task-b", PID, "deptApprove", "9701");
        Task next = task("task-2", PID, "gmApprove", "9703");
        when(taskQuery.singleResult()).thenReturn(taskA, taskA, taskB, taskB);
        when(taskQuery.list()).thenReturn(List.of(next));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult first = service.approve("task-a", "同意", "shared-key");
        WorkflowCommandResult second = service.approve("task-b", "同意", "shared-key");

        assertFalse(first.idempotentReplay());
        assertFalse(second.idempotentReplay());
        assertEquals("task-a", first.taskId());
        assertEquals("task-b", second.taskId());
        verify(taskService).complete("task-a");
        verify(taskService).complete("task-b");
        verify(trackingService, times(2)).recordAction(any());
    }

    @Test
    void approveRejectsNonAssigneeMissingAndFinishedTasks() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER2_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.approve(TASK_ID, "越权"));
        assertEquals(ResultCode.FORBIDDEN, forbidden.getResultCode());
        assertEquals("无权处理该任务", forbidden.getMessage());
        verify(taskService, never()).complete(anyString());

        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(taskQuery.singleResult()).thenReturn(null);
        when(historicTaskQuery.singleResult()).thenReturn(null);
        BusinessException notFound = assertThrows(BusinessException.class,
                () -> service.approve("missing-task", "同意"));
        assertEquals(ResultCode.NOT_FOUND, notFound.getResultCode());
        assertEquals("任务不存在: missing-task", notFound.getMessage());

        HistoricTaskInstance historicTask = mock(HistoricTaskInstance.class);
        when(historicTaskQuery.singleResult()).thenReturn(historicTask);
        BusinessException finished = assertThrows(BusinessException.class,
                () -> service.approve("finished-task", "同意"));
        assertEquals(ResultCode.CONFLICT, finished.getResultCode());
        assertEquals("任务已处理，请勿重复提交", finished.getMessage());
    }

    @Test
    void lockContentionAndOptimisticLockingMapToConflictWithoutMutating() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));

        guard.failLocks = true;
        BusinessException busy = assertThrows(BusinessException.class,
                () -> service.approve(TASK_ID, "同意"));
        assertEquals(ResultCode.CONFLICT, busy.getResultCode());
        assertEquals("操作正在处理中，请稍后重试", busy.getMessage());
        verify(taskService, never()).complete(anyString());

        guard.failLocks = false;
        doThrow(new FlowableOptimisticLockingException("optimistic"))
                .when(taskService).complete(TASK_ID);
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.approve(TASK_ID, "同意"));
        assertEquals(ResultCode.CONFLICT, conflict.getResultCode());
        assertEquals("流程状态已被其他操作变更，请刷新后重试", conflict.getMessage());
    }

    @Test
    void approveByDelegateeResolvesTaskBackToOwner() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task delegated = task(TASK_ID, PID, "deptApprove", "9701");
        when(delegated.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(delegated.getOwner()).thenReturn("9700");
        Task resolved = task(TASK_ID, PID, "deptApprove", "9700");
        stubTaskQuery(delegated, resolved, List.of(resolved));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.approve(TASK_ID, "已核实");

        assertEquals("APPROVE", result.action());
        assertEquals("DELEGATE_RESOLVED", result.status());
        assertEquals("9700", result.assignee());
        assertEquals("9700", result.ownerId());
        assertFalse(result.processEnded());
        verify(taskService).resolveTask(TASK_ID);
        verify(taskService, never()).complete(anyString());
        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> actionCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService).recordAction(actionCaptor.capture());
        assertEquals("APPROVE", actionCaptor.getValue().action());
        assertEquals("DELEGATE_RESOLVED", actionCaptor.getValue().resultStatus());
        assertEquals("已核实", actionCaptor.getValue().commentText());
    }

    @Test
    void addSignParticipantsMustAllApproveBeforeTaskCompletes() {
        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9700");
        stubTaskQuery(current, current, List.of(current));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();
        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS))
                .thenReturn("9700,9701");
        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_APPROVED))
                .thenReturn("");

        WorkflowCommandResult first = service.approve(TASK_ID, "发起人同意");

        assertEquals("SIGN_PENDING", first.status());
        assertEquals(List.of("9701"), first.pendingUserIds());
        assertEquals(List.of(TASK_ID), first.activeTaskIds());
        assertFalse(first.processEnded());
        verify(taskService).setVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_APPROVED, "9700");
        verify(taskService, never()).complete(TASK_ID);

        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_APPROVED))
                .thenReturn("9700");
        WorkflowCommandResult second = service.approve(TASK_ID, "加签人同意");

        assertEquals("APPROVED", second.status());
        assertTrue(second.pendingUserIds().isEmpty());
        verify(taskService).complete(TASK_ID);
        verify(taskService).addComment(TASK_ID, PID, "approve", "发起人同意");
        verify(taskService).addComment(TASK_ID, PID, "approve", "加签人同意");
    }

    @Test
    void rejectToTargetNodeValidatesTargetAndChangesState() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "gmApprove", "9701");
        Task moved = task("task-new", PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(moved));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();
        BpmnModel model = mock(BpmnModel.class);
        when(model.getFlowElement("deptApprove")).thenReturn(new UserTask());
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);
        ChangeActivityStateBuilder builder = mock(ChangeActivityStateBuilder.class, Answers.RETURNS_SELF);
        when(runtimeService.createChangeActivityStateBuilder()).thenReturn(builder);

        WorkflowCommandResult result = service.reject(TASK_ID, "deptApprove", "请补充材料");

        assertEquals("REJECT", result.action());
        assertEquals("REJECTED_TO_NODE", result.status());
        assertEquals("gmApprove", result.taskDefinitionKey());
        assertEquals("deptApprove", result.targetNode());
        assertEquals(List.of("task-new"), result.activeTaskIds());
        assertFalse(result.processEnded());
        verify(builder).moveActivityIdTo("gmApprove", "deptApprove");
        verify(builder).changeState();
        verify(taskService).addComment(TASK_ID, PID, "reject", "请补充材料");

        WorkflowCommandResult replay = service.reject(TASK_ID, "deptApprove", "请补充材料");
        assertTrue(replay.idempotentReplay());
        verify(builder, times(1)).changeState();
        ArgumentCaptor<WorkflowNotificationEvent> notificationCaptor =
                ArgumentCaptor.forClass(WorkflowNotificationEvent.class);
        verify(eventPublisher, times(1)).publishEvent(notificationCaptor.capture());
        WorkflowNotificationEvent notification = notificationCaptor.getValue();
        assertEquals(WorkflowNotificationType.TASK_RETURNED, notification.type());
        assertEquals(List.of(9701L), notification.recipientUserIds());
        assertEquals("task-new", notification.taskId());
        assertEquals(APPROVER_ID, notification.actorId());
        assertEquals("部门审批", notification.taskName());
    }

    @Test
    void rejectRejectsInvalidOrCurrentTargetNode() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "gmApprove", "9701");
        stubTaskQuery(current, current, List.of(current));
        BpmnModel model = mock(BpmnModel.class);
        when(model.getFlowElement("notExist")).thenReturn(null);
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);

        BusinessException currentEx = assertThrows(BusinessException.class,
                () -> service.reject(TASK_ID, "gmApprove", "x"));
        assertEquals(ResultCode.BAD_REQUEST, currentEx.getResultCode());
        assertEquals("驳回目标节点不能是当前节点", currentEx.getMessage());

        BusinessException invalid = assertThrows(BusinessException.class,
                () -> service.reject(TASK_ID, "notExist", "x"));
        assertEquals(ResultCode.BAD_REQUEST, invalid.getResultCode());
        assertEquals("驳回目标节点不存在或不是用户任务: notExist", invalid.getMessage());
        verify(runtimeService, never()).createChangeActivityStateBuilder();
    }

    @Test
    void rejectWithoutTargetTerminatesProcessAndReplays() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "gmApprove", "9701");
        stubTaskQuery(current, current, List.of(current));
        stubHistoricProcess(PID, "9700");
        stubBinding("leave", "leaveForm");

        WorkflowCommandResult result = service.reject(TASK_ID, null, "不同意");

        assertEquals("REJECTED", result.status());
        assertTrue(result.processEnded());
        assertTrue(result.activeTaskIds().isEmpty());
        verify(taskService).addComment(TASK_ID, PID, "reject", "不同意");
        verify(runtimeService).deleteProcessInstance(PID, "驳回: 不同意");

        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> rejectCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService).recordAction(rejectCaptor.capture());
        assertEquals("REJECT", rejectCaptor.getValue().action());
        assertEquals("REJECTED", rejectCaptor.getValue().resultStatus());
        assertEquals("不同意", rejectCaptor.getValue().commentText());
        verify(trackingService).updateProcessStatus(eq(PID), eq("REJECTED"), any());
        WorkflowProcessEndedEvent rejectEvent = capturePublishedEvent();
        assertEquals("REJECTED", rejectEvent.finalStatus());
        assertEquals("REJECT", rejectEvent.action());
        assertEquals(APPROVER_ID, rejectEvent.operatorId());
        assertEquals("leaveFlow", rejectEvent.processDefinitionKey());

        WorkflowCommandResult replay = service.reject(TASK_ID, null, "不同意");
        assertTrue(replay.idempotentReplay());
        verify(runtimeService, times(1)).deleteProcessInstance(PID, "驳回: 不同意");
        verify(trackingService, times(1)).recordAction(any());
    }

    @Test
    void withdrawDeletesRunningInstanceForInitiatorAndReplays() {
        Task active = task(TASK_ID, PID, "deptApprove", "9701");
        ProcessInstance instance = runtimeInstance("9700");
        when(processQuery.singleResult()).thenReturn(instance);
        stubHistoricProcess(PID, "9700");
        stubBinding("leave", "leaveForm");
        when(taskQuery.list()).thenReturn(List.of(active));

        WorkflowCommandResult result = service.withdraw(PID, "填错了", null);

        assertEquals("WITHDRAW", result.action());
        assertEquals("WITHDRAWN", result.status());
        assertTrue(result.processEnded());
        assertTrue(result.activeTaskIds().isEmpty());
        assertEquals("填错了", result.comment());
        verify(taskService).addComment(TASK_ID, PID, "withdraw", "填错了");
        verify(runtimeService).deleteProcessInstance(PID, "填错了");
        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> withdrawCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService).recordAction(withdrawCaptor.capture());
        assertEquals("WITHDRAW", withdrawCaptor.getValue().action());
        assertEquals("WITHDRAWN", withdrawCaptor.getValue().resultStatus());
        assertEquals("填错了", withdrawCaptor.getValue().commentText());
        assertEquals(TASK_ID, withdrawCaptor.getValue().taskId());
        verify(trackingService).updateProcessStatus(eq(PID), eq("WITHDRAWN"), any());
        WorkflowProcessEndedEvent withdrawEvent = capturePublishedEvent();
        assertEquals("WITHDRAWN", withdrawEvent.finalStatus());
        assertEquals("WITHDRAW", withdrawEvent.action());
        assertEquals(STARTER_ID, withdrawEvent.operatorId());
        assertEquals(BUSINESS_KEY, withdrawEvent.businessKey());

        WorkflowCommandResult replay = service.withdraw(PID, "填错了", null);
        assertTrue(replay.idempotentReplay());
        verify(runtimeService, times(1)).deleteProcessInstance(PID, "填错了");
    }

    @Test
    void withdrawRejectsNonInitiatorAndEndedOrMissingInstances() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        ProcessInstance instance = runtimeInstance("9700");
        when(processQuery.singleResult()).thenReturn(instance);
        stubHistoricProcess(PID, "9700");

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.withdraw(PID));
        assertEquals(ResultCode.FORBIDDEN, forbidden.getResultCode());
        assertEquals("只有流程发起人可以撤回", forbidden.getMessage());
        verify(runtimeService, never()).deleteProcessInstance(anyString(), anyString());

        when(processQuery.singleResult()).thenReturn(null);
        HistoricProcessInstance ended = mock(HistoricProcessInstance.class);
        when(ended.getStartUserId()).thenReturn("9700");
        when(historicProcessQuery.singleResult()).thenReturn(ended);
        // 非发起人访问已结束流程仍先被发起人权限拒绝，不泄露流程状态或重放他人的撤回结果
        BusinessException endedForbidden = assertThrows(BusinessException.class,
                () -> service.withdraw(PID));
        assertEquals(ResultCode.FORBIDDEN, endedForbidden.getResultCode());
        assertEquals("只有流程发起人可以撤回", endedForbidden.getMessage());

        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.withdraw(PID));
        assertEquals(ResultCode.CONFLICT, conflict.getResultCode());
        assertEquals("流程实例已结束，无法撤回", conflict.getMessage());

        when(historicProcessQuery.singleResult()).thenReturn(null);
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.withdraw("missing-pid"));
        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
        assertEquals("流程实例不存在: missing-pid", missing.getMessage());
    }

    @Test
    void transferReassignsTaskAndValidatesTarget() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(userDirectory.findActiveUser(APPROVER2_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER2_ID, "approver2", "审批人2", 9700L, List.of())));
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        Task updated = task(TASK_ID, PID, "deptApprove", "9702");
        stubTaskQuery(current, updated, List.of(updated));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.transfer(TASK_ID, APPROVER2_ID, "出差代办", null);

        assertEquals("TRANSFER", result.action());
        assertEquals("TRANSFERRED", result.status());
        assertEquals("9702", result.assignee());
        assertEquals(List.of(TASK_ID), result.activeTaskIds());
        verify(taskService).setAssignee(TASK_ID, "9702");
        verify(taskService).addComment(TASK_ID, PID, "transfer", "出差代办");

        when(userDirectory.findActiveUser(9799L)).thenReturn(Optional.empty());
        BusinessException inactive = assertThrows(BusinessException.class,
                () -> service.transfer(TASK_ID, 9799L));
        assertEquals(ResultCode.BAD_REQUEST, inactive.getResultCode());
        assertEquals("转办目标用户不存在或已停用: 9799", inactive.getMessage());
    }

    @Test
    void transferRejectsSelfTargetAndPendingAddSignTask() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(userDirectory.findActiveUser(APPROVER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER_ID, "approver", "审批人", 9700L, List.of())));
        when(userDirectory.findActiveUser(APPROVER2_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER2_ID, "approver2", "审批人2", 9700L, List.of())));
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));

        BusinessException self = assertThrows(BusinessException.class,
                () -> service.transfer(TASK_ID, APPROVER_ID));
        assertEquals(ResultCode.BAD_REQUEST, self.getResultCode());
        assertEquals("目标用户不能是当前办理人", self.getMessage());

        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS))
                .thenReturn("9701,9702");
        BusinessException pending = assertThrows(BusinessException.class,
                () -> service.transfer(TASK_ID, APPROVER2_ID));
        assertEquals(ResultCode.CONFLICT, pending.getResultCode());
        assertEquals("存在待处理加签，不能转办", pending.getMessage());
        verify(taskService, never()).setAssignee(anyString(), anyString());
    }

    @Test
    void delegateAssignsOwnerAndTargetThenDelegateeResolveFlow() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(userDirectory.findActiveUser(GM_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(GM_ID, "gm", "总经理", 9700L, List.of())));
        when(userDirectory.findActiveUser(APPROVER2_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER2_ID, "approver2", "审批人2", 9700L, List.of())));
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        Task delegated = task(TASK_ID, PID, "deptApprove", "9703");
        when(delegated.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(delegated.getOwner()).thenReturn("9701");
        stubTaskQuery(current, delegated, List.of(delegated));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.delegate(TASK_ID, GM_ID, "请协助审核", null);

        assertEquals("DELEGATE", result.action());
        assertEquals("DELEGATED", result.status());
        assertEquals("9703", result.assignee());
        assertEquals("9701", result.ownerId());
        assertEquals(List.of(TASK_ID), result.activeTaskIds());
        verify(taskService).delegateTask(TASK_ID, "9703");
        verify(taskService).addComment(TASK_ID, PID, "delegate", "请协助审核");

        // 已委派任务不能再委派/转办/加签
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> service.delegate(TASK_ID, APPROVER2_ID));
        assertEquals(ResultCode.CONFLICT, conflict.getResultCode());
        assertTrue(conflict.getMessage().contains("委派处理中"));
    }

    @Test
    void addSignStoresParticipantsLinksAndRejectsDuplicates() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        when(userDirectory.findActiveUser(APPROVER2_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER2_ID, "approver2", "审批人2", 9700L, List.of())));
        when(userDirectory.findActiveUser(GM_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(GM_ID, "gm", "总经理", 9700L, List.of())));
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.addSign(TASK_ID, List.of(APPROVER2_ID, GM_ID), "请复核", null);

        assertEquals("ADD_SIGN", result.action());
        assertEquals("SIGN_PENDING", result.status());
        assertEquals("9701", result.assignee());
        assertEquals(List.of("9701", "9702", "9703"), result.pendingUserIds());
        assertEquals(List.of(TASK_ID), result.activeTaskIds());
        verify(taskService).setVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS,
                "9701,9702,9703");
        verify(taskService).setVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_APPROVED, "");
        verify(taskService).addUserIdentityLink(TASK_ID, "9702", WorkflowConstants.IDENTITY_LINK_ADD_SIGN);
        verify(taskService).addUserIdentityLink(TASK_ID, "9703", WorkflowConstants.IDENTITY_LINK_ADD_SIGN);
        verify(taskService).addComment(TASK_ID, PID, "add_sign", "请复核");

        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS))
                .thenReturn("9701,9702");
        BusinessException duplicate = assertThrows(BusinessException.class,
                () -> service.addSign(TASK_ID, List.of(APPROVER2_ID), "重复", "another-request"));
        assertEquals(ResultCode.BAD_REQUEST, duplicate.getResultCode());
        assertEquals("用户已在当前任务办理或加签列表中: 9702", duplicate.getMessage());

        BusinessException self = assertThrows(BusinessException.class,
                () -> service.addSign(TASK_ID, List.of(APPROVER_ID)));
        assertEquals(ResultCode.BAD_REQUEST, self.getResultCode());
        assertEquals("不能给自己加签", self.getMessage());
    }

    @Test
    void urgeIncrementsCounterForStarterAndReplaysWithinCooldown() {
        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();

        WorkflowCommandResult result = service.urge(TASK_ID, "请尽快处理", null);

        assertEquals("URGE", result.action());
        assertEquals("URGED", result.status());
        assertEquals(1, result.urgeCount());
        assertEquals("9701", result.assignee());
        verify(taskService).setVariableLocal(TASK_ID, WorkflowConstants.VAR_URGE_COUNT, 1);
        verify(taskService).addComment(TASK_ID, PID, "urge", "请尽快处理");

        WorkflowCommandResult replay = service.urge(TASK_ID, "请尽快处理", null);
        assertTrue(replay.idempotentReplay());
        assertEquals(1, replay.urgeCount());
        verify(taskService, times(1)).addComment(TASK_ID, PID, "urge", "请尽快处理");

        when(operatorProvider.currentUserId()).thenReturn(OUTSIDER_ID);
        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.urge(TASK_ID, "催一下", null));
        assertEquals(ResultCode.FORBIDDEN, forbidden.getResultCode());
        assertEquals("只有流程发起人或当前任务办理人可以催办", forbidden.getMessage());
    }

    @Test
    void urgeCountIncrementsFromExistingLocalVariable() {
        when(operatorProvider.currentUserId()).thenReturn(APPROVER_ID);
        Task current = task(TASK_ID, PID, "deptApprove", "9701");
        stubTaskQuery(current, current, List.of(current));
        stubHistoricProcess(PID, "9700");
        stubRunningProcess();
        when(taskService.getVariableLocal(TASK_ID, WorkflowConstants.VAR_URGE_COUNT)).thenReturn(2);

        WorkflowCommandResult result = service.urge(TASK_ID);

        assertEquals(3, result.urgeCount());
        verify(taskService).setVariableLocal(TASK_ID, WorkflowConstants.VAR_URGE_COUNT, 3);
        verify(taskService).addComment(TASK_ID, PID, "urge", "催办");
    }

    @Test
    void ccWritesRecipientCommentsAndReplaysIdempotently() {
        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);
        when(userDirectory.findActiveUser(APPROVER2_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(APPROVER2_ID, "approver2", "复核人", 9700L, List.of())));
        when(userDirectory.findActiveUser(GM_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(GM_ID, "gm", "总经理", 9700L, List.of())));
        ProcessInstance instance = runtimeInstance("9700");
        when(processQuery.singleResult()).thenReturn(instance);
        stubHistoricProcess(PID, "9700");
        when(taskQuery.list()).thenReturn(List.of());

        WorkflowCcResult result = service.cc(PID, List.of(APPROVER2_ID, APPROVER2_ID, GM_ID), "请知悉", "cc-req-1");

        assertEquals("CC", result.action());
        assertEquals(PID, result.processInstanceId());
        assertEquals(PROCESS_KEY, result.processDefinitionKey());
        assertEquals(BUSINESS_KEY, result.businessKey());
        assertEquals("9700", result.operatorId());
        assertEquals(List.of("9702", "9703"), result.ccUserIds());
        assertEquals(List.of("9702", "9703"), result.newlyCcUserIds());
        assertEquals("请知悉", result.comment());
        assertFalse(result.idempotentReplay());
        assertTrue(result.activeTaskIds().isEmpty());
        verify(taskService).addComment(null, PID, "cc:9702", "请知悉");
        verify(taskService).addComment(null, PID, "cc:9703", "请知悉");

        WorkflowCcResult replay = service.cc(PID, List.of(APPROVER2_ID, GM_ID), "请知悉", "cc-req-1");
        assertTrue(replay.idempotentReplay());
        assertEquals(List.of("9702", "9703"), replay.newlyCcUserIds());
        verify(taskService, times(1)).addComment(null, PID, "cc:9702", "请知悉");
        verify(taskService, times(1)).addComment(null, PID, "cc:9703", "请知悉");

        Comment cc9702 = mock(Comment.class);
        when(cc9702.getType()).thenReturn("cc:9702");
        Comment cc9703 = mock(Comment.class);
        when(cc9703.getType()).thenReturn("cc:9703");
        when(taskService.getProcessInstanceComments(PID)).thenReturn(List.of(cc9702, cc9703));
        WorkflowCcResult naturalNoop = service.cc(PID, List.of(APPROVER2_ID, GM_ID), "再次提醒", null);
        assertTrue(naturalNoop.idempotentReplay());
        assertTrue(naturalNoop.newlyCcUserIds().isEmpty());
        assertEquals("再次提醒", naturalNoop.comment());
        verify(taskService, times(2)).addComment(any(), anyString(), anyString(), anyString());
        ArgumentCaptor<WorkflowTrackingService.ApprovalActionCommand> ccCaptor =
                ArgumentCaptor.forClass(WorkflowTrackingService.ApprovalActionCommand.class);
        verify(trackingService, times(2)).recordAction(ccCaptor.capture());
        assertEquals("CC", ccCaptor.getAllValues().get(0).action());
        assertEquals(APPROVER2_ID, ccCaptor.getAllValues().get(0).targetUserId());
        assertEquals("请知悉", ccCaptor.getAllValues().get(0).commentText());
        assertEquals("CC", ccCaptor.getAllValues().get(1).action());
        assertEquals(GM_ID, ccCaptor.getAllValues().get(1).targetUserId());
    }

    @Test
    void ccRejectsInvalidUsersAndUnavailableProcess() {
        when(operatorProvider.currentUserId()).thenReturn(STARTER_ID);

        BusinessException self = assertThrows(BusinessException.class,
                () -> service.cc(PID, List.of(STARTER_ID), null, null));
        assertEquals(ResultCode.BAD_REQUEST, self.getResultCode());
        assertEquals("不能抄送给自己", self.getMessage());

        BusinessException empty = assertThrows(BusinessException.class,
                () -> service.cc(PID, List.of(), null, null));
        assertEquals(ResultCode.BAD_REQUEST, empty.getResultCode());
        assertEquals("抄送用户不能为空", empty.getMessage());

        when(userDirectory.findActiveUser(9706L)).thenReturn(Optional.empty());
        BusinessException disabled = assertThrows(BusinessException.class,
                () -> service.cc(PID, List.of(9706L), null, null));
        assertEquals(ResultCode.BAD_REQUEST, disabled.getResultCode());
        assertEquals("抄送用户不存在或已停用: 9706", disabled.getMessage());

        when(userDirectory.findActiveUser(OUTSIDER_ID)).thenReturn(Optional.of(
                new WorkflowUserProfile(OUTSIDER_ID, "outsider", "无关用户", 9700L, List.of())));
        when(processQuery.singleResult()).thenReturn(null);
        HistoricProcessInstance historic = mock(HistoricProcessInstance.class);
        when(historicProcessQuery.singleResult()).thenReturn(historic);
        BusinessException ended = assertThrows(BusinessException.class,
                () -> service.cc(PID, List.of(OUTSIDER_ID), null, null));
        assertEquals(ResultCode.CONFLICT, ended.getResultCode());
        assertEquals("流程实例已结束，无法抄送", ended.getMessage());

        when(historicProcessQuery.singleResult()).thenReturn(null);
        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.cc("no-such", List.of(OUTSIDER_ID), null, null));
        assertEquals(ResultCode.NOT_FOUND, missing.getResultCode());
        assertEquals("流程实例不存在: no-such", missing.getMessage());
    }

    @Test
    void nullOperatorIsRejectedAsUnauthorized() {
        when(operatorProvider.currentUserId()).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.approve(TASK_ID, "同意"));
        assertEquals(ResultCode.UNAUTHORIZED, ex.getResultCode());
        assertEquals("未获取到有效的当前登录用户", ex.getMessage());
        verifyNoInteractions(taskService);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private ProcessDefinition definition(int suspended) {
        ProcessDefinition definition = mock(ProcessDefinition.class);
        when(definition.getId()).thenReturn(DEF_ID);
        when(definition.getKey()).thenReturn(PROCESS_KEY);
        when(definition.isSuspended()).thenReturn(suspended == 1);
        return definition;
    }

    private Task task(String id, String pid, String definitionKey, String assignee) {
        Task task = mock(Task.class);
        when(task.getId()).thenReturn(id);
        when(task.getName()).thenReturn("部门审批");
        when(task.getProcessInstanceId()).thenReturn(pid);
        when(task.getTaskDefinitionKey()).thenReturn(definitionKey);
        when(task.getProcessDefinitionId()).thenReturn(DEF_ID);
        when(task.getAssignee()).thenReturn(assignee);
        return task;
    }

    private void stubTaskQuery(Task first, Task second, List<Task> activeTasks) {
        // 任务级命令先在任务锁内预取一次流程实例 ID，拿到实例锁后再取最新任务，随后业务动作/完成后才使用 second
        when(taskQuery.singleResult()).thenReturn(first, first, second);
        when(taskQuery.list()).thenReturn(activeTasks);
    }

    private void stubHistoricProcess(String pid, String startUserId) {
        HistoricProcessInstance historic = mock(HistoricProcessInstance.class);
        when(historic.getProcessDefinitionId()).thenReturn(DEF_ID);
        when(historic.getProcessDefinitionKey()).thenReturn(PROCESS_KEY);
        when(historic.getBusinessKey()).thenReturn(BUSINESS_KEY);
        when(historic.getStartUserId()).thenReturn(startUserId);
        when(historicProcessQuery.singleResult()).thenReturn(historic);
    }

    private ProcessInstance runtimeInstance(String startUserId) {
        ProcessInstance instance = mock(ProcessInstance.class);
        when(instance.getId()).thenReturn(PID);
        when(instance.getProcessDefinitionId()).thenReturn(DEF_ID);
        when(instance.getProcessDefinitionKey()).thenReturn(PROCESS_KEY);
        when(instance.getBusinessKey()).thenReturn(BUSINESS_KEY);
        when(instance.getStartUserId()).thenReturn(startUserId);
        return instance;
    }

    private void stubRunningProcess() {
        ProcessInstance instance = runtimeInstance("9700");
        when(processQuery.singleResult()).thenReturn(instance);
    }

    private void stubBinding(String businessType, String formKey) {
        WorkflowBusinessBinding binding = new WorkflowBusinessBinding();
        binding.setBusinessKey(BUSINESS_KEY);
        binding.setBusinessType(businessType);
        binding.setFormKey(formKey);
        binding.setProcessInstanceId(PID);
        when(trackingService.findBinding(BUSINESS_KEY, PID)).thenReturn(Optional.of(binding));
    }

    private WorkflowProcessEndedEvent capturePublishedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        Object published = captor.getValue();
        assertTrue(published instanceof WorkflowProcessEndedEvent);
        return (WorkflowProcessEndedEvent) published;
    }

    /**
     * 内存版命令守卫：单元测试不依赖 Redis，但完整模拟互斥锁与幂等哈希读写。
     */
    private static final class InMemoryCommandGuard implements WorkflowCommandGuard {

        private final Map<String, String> locks = new ConcurrentHashMap<>();
        private final Map<String, Map<String, String>> replays = new ConcurrentHashMap<>();
        private boolean failLocks;

        @Override
        public boolean tryLock(String lockKey, String token, Duration ttl) {
            if (failLocks) {
                return false;
            }
            return locks.putIfAbsent(lockKey, token) == null;
        }

        @Override
        public void unlock(String lockKey, String token) {
            locks.remove(lockKey, token);
        }

        @Override
        public Optional<Map<String, String>> findReplay(String idempotencyKey) {
            Map<String, String> fields = replays.get(idempotencyKey);
            return fields == null ? Optional.empty() : Optional.of(new LinkedHashMap<>(fields));
        }

        @Override
        public void saveReplay(String idempotencyKey, Map<String, String> fields, Duration ttl) {
            replays.put(idempotencyKey, new LinkedHashMap<>(fields));
        }
    }
}