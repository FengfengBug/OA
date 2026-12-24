package com.oa.workflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.DiagramEdge;
import com.oa.workflow.dto.DiagramNode;
import com.oa.workflow.dto.TransitionRecord;
import com.oa.workflow.dto.WorkflowDiagram;
import com.oa.workflow.dto.WorkflowTransitions;
import com.oa.workflow.entity.BizApprovalRecord;

import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricActivityInstanceQuery;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.history.HistoricProcessInstanceQuery;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.runtime.ExecutionQuery;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流程图与流转记录服务单元测试：节点/连线状态推导、顺序流历史优先与相邻活动回退、撤回/终止判定与流转时间线解析。
 */
class WorkflowDiagramServiceTest {

    private static final String PID = "proc-1";
    private static final String DEF_ID = "diagramFlow:1:1001";
    private static final Instant BASE = Instant.parse("2026-12-24T06:00:00Z");

    private RepositoryService repositoryService;
    private HistoryService historyService;
    private RuntimeService runtimeService;
    private TaskService taskService;
    private WorkflowTrackingService trackingService;
    private WorkflowDiagramService service;

    @BeforeEach
    void setUp() {
        repositoryService = mock(RepositoryService.class);
        historyService = mock(HistoryService.class);
        runtimeService = mock(RuntimeService.class);
        taskService = mock(TaskService.class);
        trackingService = mock(WorkflowTrackingService.class);
        service = new WorkflowDiagramService(
                repositoryService, historyService, runtimeService, taskService, trackingService);
    }

    @Test
    void diagramBuildsNodesEdgesAndMarksActiveNodeForRunningProcess() {
        BpmnModel model = branchingModel();
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put(WorkflowConstants.VAR_FORM_KEY, "leaveForm");
        variables.put(WorkflowConstants.VAR_INITIATOR_NAME, "发起人");
        HistoricProcessInstance process = mockProcess(null, null, variables);
        stubProcessQuery(process);

        HistoricActivityInstance start = mockActivity("100", "start", "startEvent",
                BASE.toEpochMilli(), BASE.plusMillis(10).toEpochMilli(), null, null, 10L, 1);
        HistoricActivityInstance dept = mockActivity("101", "deptApprove", "userTask",
                BASE.plusMillis(10).toEpochMilli(), null, null, "9901", null, 2);
        stubActivities(start, dept);

        Task activeTask = mockTask("t-1", "deptApprove", "9901", null, BASE.plusMillis(10));
        stubActiveTasks(activeTask);
        Execution execution = mock(Execution.class);
        when(execution.getActivityId()).thenReturn("deptApprove");
        when(execution.isEnded()).thenReturn(false);
        stubExecutions(execution);

        WorkflowDiagram diagram = service.getDiagram("  " + PID + "  ");

        assertEquals(PID, diagram.processInstanceId());
        assertEquals(DEF_ID, diagram.processDefinitionId());
        assertEquals("diagramFlow", diagram.processDefinitionKey());
        assertEquals("IT 流转图流程", diagram.processDefinitionName());
        assertEquals(1, diagram.processDefinitionVersion());
        assertEquals("WD-1", diagram.businessKey());
        assertEquals("leaveForm", diagram.formKey());
        assertEquals("RUNNING", diagram.status());
        assertFalse(diagram.finished());
        assertNull(diagram.deleteReason());
        assertEquals("9900", diagram.initiatorId());
        assertEquals("发起人", diagram.initiatorName());
        assertEquals(BASE, diagram.startedAt());
        assertNull(diagram.endedAt());
        assertNull(diagram.durationInMillis());
        assertEquals(List.of("deptApprove"), diagram.activeNodeIds());

        assertEquals(5, diagram.nodes().size());
        DiagramNode startNode = node(diagram, "start");
        assertEquals("开始", startNode.name());
        assertEquals("START_EVENT", startNode.type());
        assertEquals("EVENT", startNode.category());
        assertEquals("COMPLETED", startNode.status());
        assertTrue(startNode.reached());
        assertEquals(1, startNode.visitCount());
        assertEquals(BASE, startNode.firstStartedAt());
        assertEquals(BASE.plusMillis(10), startNode.lastEndedAt());
        assertEquals(10L, startNode.durationInMillis());

        DiagramNode deptNode = node(diagram, "deptApprove");
        assertEquals("USER_TASK", deptNode.type());
        assertEquals("TASK", deptNode.category());
        assertEquals("ACTIVE", deptNode.status());
        assertTrue(deptNode.reached());
        assertEquals("9901", deptNode.assigneeId());
        assertEquals(List.of("t-1"), deptNode.activeTaskIds());
        assertNull(deptNode.lastEndedAt());

        DiagramNode gatewayNode = node(diagram, "amountGateway");
        assertEquals("EXCLUSIVE_GATEWAY", gatewayNode.type());
        assertEquals("GATEWAY", gatewayNode.category());
        assertEquals("NOT_STARTED", gatewayNode.status());
        assertFalse(gatewayNode.reached());
        assertEquals(0, gatewayNode.visitCount());
        assertNull(gatewayNode.assigneeId());
        assertEquals("NOT_STARTED", node(diagram, "gmApprove").status());
        assertEquals("NOT_STARTED", node(diagram, "end").status());

        assertEquals(5, diagram.edges().size());
        DiagramEdge flowStart = edge(diagram, "flowStart");
        assertEquals("start", flowStart.sourceRef());
        assertEquals("deptApprove", flowStart.targetRef());
        assertFalse(flowStart.defaultFlow());
        assertEquals("TAKEN", flowStart.status());
        assertEquals(1, flowStart.traversedCount());
        assertEquals(BASE.plusMillis(10), flowStart.lastTraversedAt());

        DiagramEdge flowToGm = edge(diagram, "flowToGm");
        assertEquals("${amount >= 1000}", flowToGm.conditionExpression());
        assertFalse(flowToGm.defaultFlow());
        assertEquals("NOT_TAKEN", flowToGm.status());
        assertEquals(0, flowToGm.traversedCount());
        assertNull(flowToGm.lastTraversedAt());

        DiagramEdge defaultFlow = edge(diagram, "flowEndDirect");
        assertTrue(defaultFlow.defaultFlow());
        assertEquals("NOT_TAKEN", defaultFlow.status());
        assertEquals("NOT_TAKEN", edge(diagram, "flowDeptToGw").status());
        assertEquals("NOT_TAKEN", edge(diagram, "flowGmToEnd").status());
    }

    @Test
    void diagramUsesSequenceFlowHistoryAndMarksTerminatedNodeForWithdrawnProcess() {
        BpmnModel model = branchingModel();
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);

        HistoricProcessInstance process = mockProcess(BASE.plusMillis(100), null, Map.of());
        stubProcessQuery(process);
        when(taskService.getProcessInstanceComments(PID, WorkflowConstants.COMMENT_WITHDRAW))
                .thenReturn(List.of(mock(Comment.class)));

        HistoricActivityInstance start = mockActivity("100", "start", "startEvent",
                BASE.toEpochMilli(), BASE.plusMillis(5).toEpochMilli(), null, null, 5L, 1);
        HistoricActivityInstance dept = mockActivity("101", "deptApprove", "userTask",
                BASE.plusMillis(5).toEpochMilli(), BASE.plusMillis(100).toEpochMilli(),
                "撤回流程", "9901", 95L, 2);
        HistoricActivityInstance flowStart = mockActivity("102", "flowStart", "sequenceFlow",
                BASE.toEpochMilli(), BASE.plusMillis(5).toEpochMilli(), null, null, 5L, 2);
        stubActivities(start, flowStart, dept);
        stubActiveTasks();
        stubExecutions();

        WorkflowDiagram diagram = service.getDiagram(PID);

        assertEquals("WITHDRAWN", diagram.status());
        assertTrue(diagram.finished());
        assertEquals(BASE.plusMillis(100), diagram.endedAt());
        assertEquals(100L, diagram.durationInMillis());
        assertEquals(List.of(), diagram.activeNodeIds());

        DiagramNode deptNode = node(diagram, "deptApprove");
        assertEquals("TERMINATED", deptNode.status());
        assertTrue(deptNode.reached());
        assertEquals(1, deptNode.visitCount());
        assertEquals("9901", deptNode.assigneeId());
        assertEquals("撤回流程", deptNode.deleteReason());
        assertTrue(deptNode.activeTaskIds().isEmpty());

        DiagramEdge flowStartEdge = edge(diagram, "flowStart");
        assertEquals("TAKEN", flowStartEdge.status());
        assertEquals(1, flowStartEdge.traversedCount());
        assertEquals(BASE.plusMillis(5), flowStartEdge.lastTraversedAt());
        // 历史已记录 sequenceFlow 时不再按相邻节点反推，其余连线保持未流转
        assertEquals("NOT_TAKEN", edge(diagram, "flowDeptToGw").status());
        assertEquals("NOT_TAKEN", edge(diagram, "flowEndDirect").status());
    }

    @Test
    void diagramFallsBackThroughGatewayAndMarksDefaultBranchForCompletedProcess() {
        BpmnModel model = branchingModel();
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);

        HistoricProcessInstance process = mockProcess(BASE.plusMillis(50), null, Map.of());
        stubProcessQuery(process);
        when(taskService.getProcessInstanceComments(PID, WorkflowConstants.COMMENT_WITHDRAW))
                .thenReturn(List.of());

        HistoricActivityInstance start = mockActivity("100", "start", "startEvent",
                BASE.toEpochMilli(), BASE.plusMillis(5).toEpochMilli(), null, null, 5L, 1);
        HistoricActivityInstance dept = mockActivity("101", "deptApprove", "userTask",
                BASE.plusMillis(5).toEpochMilli(), BASE.plusMillis(20).toEpochMilli(), null, "9901", 15L, 2);
        HistoricActivityInstance end = mockActivity("102", "end", "endEvent",
                BASE.plusMillis(40).toEpochMilli(), BASE.plusMillis(50).toEpochMilli(), null, null, 10L, 4);
        stubActivities(start, dept, end);
        stubActiveTasks();
        stubExecutions();

        WorkflowDiagram diagram = service.getDiagram(PID);

        assertEquals("COMPLETED", diagram.status());
        assertTrue(diagram.finished());
        assertEquals("COMPLETED", node(diagram, "start").status());
        assertEquals("COMPLETED", node(diagram, "deptApprove").status());
        assertEquals("NOT_STARTED", node(diagram, "amountGateway").status());
        assertEquals("NOT_STARTED", node(diagram, "gmApprove").status());
        assertEquals("COMPLETED", node(diagram, "end").status());
        assertEquals(List.of(), diagram.activeNodeIds());

        DiagramEdge flowStart = edge(diagram, "flowStart");
        assertEquals("TAKEN", flowStart.status());
        assertEquals(1, flowStart.traversedCount());
        assertEquals(BASE.plusMillis(5), flowStart.lastTraversedAt());

        DiagramEdge deptToGw = edge(diagram, "flowDeptToGw");
        assertEquals("TAKEN", deptToGw.status());
        assertEquals(1, deptToGw.traversedCount());
        assertEquals(BASE.plusMillis(40), deptToGw.lastTraversedAt());

        DiagramEdge defaultFlow = edge(diagram, "flowEndDirect");
        assertTrue(defaultFlow.defaultFlow());
        assertEquals("TAKEN", defaultFlow.status());
        assertEquals(1, defaultFlow.traversedCount());
        assertEquals(BASE.plusMillis(40), defaultFlow.lastTraversedAt());

        assertEquals("NOT_TAKEN", edge(diagram, "flowToGm").status());
        assertEquals("NOT_TAKEN", edge(diagram, "flowGmToEnd").status());
    }

    @Test
    void transitionsResolvesStartEventNodeNamesAndRejectTarget() {
        BpmnModel model = branchingModel();
        when(repositoryService.getBpmnModel(DEF_ID)).thenReturn(model);

        HistoricProcessInstance process = mockProcess(null, null, Map.of());
        stubProcessQuery(process);
        stubActiveTasks();
        stubExecutions();

        BizApprovalRecord start = record(11L, WorkflowConstants.ACTION_START, "RUNNING",
                null, null, null, 9900L, null, null, null, null, BASE);
        BizApprovalRecord approve = record(12L, WorkflowConstants.ACTION_APPROVE, "APPROVED",
                "t-1", "部门审批", "deptApprove", 9901L, null, null, "c-1", "部门同意",
                BASE.plusMillis(10));
        BizApprovalRecord reject = record(13L, WorkflowConstants.ACTION_REJECT, "REJECTED_TO_NODE",
                "t-2", "总经理审批", "gmApprove", 9903L, 9901L, "deptApprove", "c-2", "材料不足",
                BASE.plusMillis(20));
        when(trackingService.listApprovalRecords(PID)).thenReturn(List.of(start, approve, reject));
        when(trackingService.toInstantForQuery(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenAnswer(invocation -> ((LocalDateTime) invocation.getArgument(0))
                        .atZone(ZoneId.systemDefault()).toInstant());

        WorkflowTransitions transitions = service.getTransitions(PID);

        assertEquals(PID, transitions.processInstanceId());
        assertEquals("diagramFlow", transitions.processDefinitionKey());
        assertEquals("IT 流转图流程", transitions.processDefinitionName());
        assertEquals("WD-1", transitions.businessKey());
        assertEquals("RUNNING", transitions.status());
        assertFalse(transitions.finished());
        assertEquals(3, transitions.records().size());

        TransitionRecord first = transitions.records().get(0);
        assertEquals(1, first.sequence());
        assertEquals(11L, first.recordId());
        assertEquals("START", first.action());
        assertEquals("start", first.nodeId());
        assertEquals("开始", first.nodeName());
        assertEquals("9900", first.operatorId());
        assertNull(first.comment());

        TransitionRecord second = transitions.records().get(1);
        assertEquals(2, second.sequence());
        assertEquals("deptApprove", second.nodeId());
        assertEquals("部门审批", second.nodeName());
        assertEquals("9901", second.operatorId());
        assertEquals("c-1", second.commentId());
        assertEquals("部门同意", second.comment());
        assertNull(second.targetNode());

        TransitionRecord third = transitions.records().get(2);
        assertEquals(3, third.sequence());
        assertEquals("REJECT", third.action());
        assertEquals("REJECTED_TO_NODE", third.resultStatus());
        assertEquals("gmApprove", third.nodeId());
        assertEquals("总经理审批", third.nodeName());
        assertEquals("9903", third.operatorId());
        assertEquals("9901", third.targetUserId());
        assertEquals("deptApprove", third.targetNode());
        assertEquals("部门审批", third.targetNodeName());
        assertEquals("材料不足", third.comment());
        assertEquals(BASE.plusMillis(20), third.occurredAt());
    }

    @Test
    void transitionsFallsBackToTaskNameWhenModelUnavailable() {
        HistoricProcessInstance process = mockProcess(null, null, Map.of());
        stubProcessQuery(process);
        stubActiveTasks();
        stubExecutions();
        when(repositoryService.getBpmnModel(DEF_ID))
                .thenThrow(new FlowableObjectNotFoundException("missing model"));
        BizApprovalRecord approve = record(21L, WorkflowConstants.ACTION_APPROVE, "APPROVED",
                "t-1", "部门审批", "deptApprove", 9901L, null, "missingNode", null, "同意", BASE);
        when(trackingService.listApprovalRecords(PID)).thenReturn(List.of(approve));
        when(trackingService.toInstantForQuery(org.mockito.ArgumentMatchers.any(LocalDateTime.class)))
                .thenReturn(BASE);

        WorkflowTransitions transitions = service.getTransitions(PID);

        assertEquals(1, transitions.records().size());
        TransitionRecord record = transitions.records().get(0);
        assertEquals("deptApprove", record.nodeId());
        assertEquals("部门审批", record.nodeName());
        assertEquals("missingNode", record.targetNode());
        assertEquals("missingNode", record.targetNodeName());
        assertEquals(BASE, record.occurredAt());
    }

    @Test
    void rejectsUnknownProcessAndInvalidProcessInstanceId() {
        HistoricProcessInstanceQuery query = mock(HistoricProcessInstanceQuery.class);
        when(historyService.createHistoricProcessInstanceQuery()).thenReturn(query);
        when(query.processInstanceId(anyString())).thenReturn(query);
        when(query.includeProcessVariables()).thenReturn(query);
        when(query.singleResult()).thenReturn(null);

        BusinessException diagramNotFound = assertThrows(BusinessException.class,
                () -> service.getDiagram("missing"));
        assertEquals(ResultCode.NOT_FOUND, diagramNotFound.getResultCode());
        assertTrue(diagramNotFound.getMessage().contains("missing"));

        BusinessException transitionsNotFound = assertThrows(BusinessException.class,
                () -> service.getTransitions("missing"));
        assertEquals(ResultCode.NOT_FOUND, transitionsNotFound.getResultCode());

        BusinessException blank = assertThrows(BusinessException.class, () -> service.getDiagram("   "));
        assertEquals(ResultCode.BAD_REQUEST, blank.getResultCode());
        BusinessException tooLong = assertThrows(BusinessException.class,
                () -> service.getTransitions("x".repeat(129)));
        assertEquals(ResultCode.BAD_REQUEST, tooLong.getResultCode());
        assertNotNull(tooLong.getMessage());
    }

    // ------------------------------------------------------------------
    // 夹具辅助
    // ------------------------------------------------------------------

    private BpmnModel branchingModel() {
        Process process = new Process();
        StartEvent start = new StartEvent();
        start.setId("start");
        start.setName("开始");
        UserTask dept = new UserTask();
        dept.setId("deptApprove");
        dept.setName("部门审批");
        ExclusiveGateway gateway = new ExclusiveGateway();
        gateway.setId("amountGateway");
        gateway.setName("金额判断");
        gateway.setDefaultFlow("flowEndDirect");
        UserTask gm = new UserTask();
        gm.setId("gmApprove");
        gm.setName("总经理审批");
        EndEvent end = new EndEvent();
        end.setId("end");
        end.setName("结束");

        process.addFlowElement(start);
        process.addFlowElement(dept);
        process.addFlowElement(gateway);
        process.addFlowElement(gm);
        process.addFlowElement(end);

        process.addFlowElement(flow("flowStart", "start", "deptApprove", null));
        process.addFlowElement(flow("flowDeptToGw", "deptApprove", "amountGateway", null));
        process.addFlowElement(flow("flowToGm", "amountGateway", "gmApprove", "${amount >= 1000}"));
        process.addFlowElement(flow("flowEndDirect", "amountGateway", "end", null));
        process.addFlowElement(flow("flowGmToEnd", "gmApprove", "end", null));

        BpmnModel model = new BpmnModel();
        model.addProcess(process);
        return model;
    }

    private SequenceFlow flow(String id, String sourceRef, String targetRef, String condition) {
        SequenceFlow flow = new SequenceFlow(sourceRef, targetRef);
        flow.setId(id);
        flow.setConditionExpression(condition);
        return flow;
    }

    private HistoricProcessInstance mockProcess(Instant endedAt, String deleteReason, Map<String, Object> variables) {
        HistoricProcessInstance process = mock(HistoricProcessInstance.class);
        when(process.getId()).thenReturn(PID);
        when(process.getProcessDefinitionId()).thenReturn(DEF_ID);
        when(process.getProcessDefinitionKey()).thenReturn("diagramFlow");
        when(process.getProcessDefinitionName()).thenReturn("IT 流转图流程");
        when(process.getProcessDefinitionVersion()).thenReturn(1);
        when(process.getBusinessKey()).thenReturn("WD-1");
        when(process.getStartUserId()).thenReturn("9900");
        when(process.getStartTime()).thenReturn(Date.from(BASE));
        when(process.getEndTime()).thenReturn(endedAt == null ? null : Date.from(endedAt));
        when(process.getDeleteReason()).thenReturn(deleteReason);
        when(process.getProcessVariables()).thenReturn(variables);
        return process;
    }

    private void stubProcessQuery(HistoricProcessInstance process) {
        HistoricProcessInstanceQuery query = mock(HistoricProcessInstanceQuery.class);
        when(historyService.createHistoricProcessInstanceQuery()).thenReturn(query);
        when(query.processInstanceId(PID)).thenReturn(query);
        when(query.includeProcessVariables()).thenReturn(query);
        when(query.singleResult()).thenReturn(process);
    }

    private void stubActivities(HistoricActivityInstance... activities) {
        HistoricActivityInstanceQuery query = mock(HistoricActivityInstanceQuery.class);
        when(historyService.createHistoricActivityInstanceQuery()).thenReturn(query);
        when(query.processInstanceId(PID)).thenReturn(query);
        when(query.list()).thenReturn(List.of(activities));
    }

    private void stubActiveTasks(Task... tasks) {
        TaskQuery query = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.processInstanceId(PID)).thenReturn(query);
        when(query.list()).thenReturn(List.of(tasks));
    }

    private void stubExecutions(Execution... executions) {
        ExecutionQuery query = mock(ExecutionQuery.class);
        when(runtimeService.createExecutionQuery()).thenReturn(query);
        when(query.processInstanceId(PID)).thenReturn(query);
        when(query.list()).thenReturn(List.of(executions));
    }

    private HistoricActivityInstance mockActivity(
            String id,
            String activityId,
            String type,
            long startMillis,
            Long endMillis,
            String deleteReason,
            String assignee,
            Long duration,
            Integer transactionOrder) {
        HistoricActivityInstance activity = mock(HistoricActivityInstance.class);
        when(activity.getId()).thenReturn(id);
        when(activity.getActivityId()).thenReturn(activityId);
        when(activity.getActivityType()).thenReturn(type);
        when(activity.getStartTime()).thenReturn(new Date(startMillis));
        when(activity.getEndTime()).thenReturn(endMillis == null ? null : new Date(endMillis));
        when(activity.getDeleteReason()).thenReturn(deleteReason);
        when(activity.getAssignee()).thenReturn(assignee);
        when(activity.getDurationInMillis()).thenReturn(duration);
        when(activity.getTransactionOrder()).thenReturn(transactionOrder);
        return activity;
    }

    private Task mockTask(String id, String taskDefinitionKey, String assignee, String owner, Instant createTime) {
        Task task = mock(Task.class);
        when(task.getId()).thenReturn(id);
        when(task.getTaskDefinitionKey()).thenReturn(taskDefinitionKey);
        when(task.getAssignee()).thenReturn(assignee);
        when(task.getOwner()).thenReturn(owner);
        when(task.getCreateTime()).thenReturn(Date.from(createTime));
        return task;
    }

    private BizApprovalRecord record(
            Long id,
            String action,
            String resultStatus,
            String taskId,
            String taskName,
            String taskDefinitionKey,
            Long operatorId,
            Long targetUserId,
            String targetNode,
            String commentId,
            String commentText,
            Instant occurredAt) {
        BizApprovalRecord record = new BizApprovalRecord();
        record.setId(id);
        record.setAction(action);
        record.setResultStatus(resultStatus);
        record.setTaskId(taskId);
        record.setTaskName(taskName);
        record.setTaskDefinitionKey(taskDefinitionKey);
        record.setOperatorId(operatorId);
        record.setTargetUserId(targetUserId);
        record.setTargetNode(targetNode);
        record.setCommentId(commentId);
        record.setCommentText(commentText);
        record.setOccurredAt(LocalDateTime.ofInstant(occurredAt, ZoneId.systemDefault()));
        return record;
    }

    private DiagramNode node(WorkflowDiagram diagram, String nodeId) {
        return diagram.nodes().stream()
                .filter(item -> nodeId.equals(item.nodeId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("节点不存在: " + nodeId));
    }

    private DiagramEdge edge(WorkflowDiagram diagram, String edgeId) {
        return diagram.edges().stream()
                .filter(item -> edgeId.equals(item.edgeId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("连线不存在: " + edgeId));
    }
}