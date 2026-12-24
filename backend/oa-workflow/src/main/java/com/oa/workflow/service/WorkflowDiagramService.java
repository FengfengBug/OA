package com.oa.workflow.service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.DiagramEdge;
import com.oa.workflow.dto.DiagramNode;
import com.oa.workflow.dto.TransitionRecord;
import com.oa.workflow.dto.WorkflowDiagram;
import com.oa.workflow.dto.WorkflowTransitions;
import com.oa.workflow.entity.BizApprovalRecord;

import org.flowable.bpmn.model.BoundaryEvent;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.BusinessRuleTask;
import org.flowable.bpmn.model.CallActivity;
import org.flowable.bpmn.model.ComplexGateway;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.EventGateway;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.Gateway;
import org.flowable.bpmn.model.InclusiveGateway;
import org.flowable.bpmn.model.IntermediateCatchEvent;
import org.flowable.bpmn.model.ManualTask;
import org.flowable.bpmn.model.ParallelGateway;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.ReceiveTask;
import org.flowable.bpmn.model.ScriptTask;
import org.flowable.bpmn.model.SendTask;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.SubProcess;
import org.flowable.bpmn.model.ThrowEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.runtime.Execution;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.Task;
import org.springframework.stereotype.Service;

/**
 * 工作流流程图与流转记录查询服务（Task4.6）：
 *
 * <ul>
 *   <li><b>流程图视图（diagram）</b>：读取 BPMN 主流程模型生成节点与顺序流骨架，结合 Flowable 历史活动实例与运行期
 *       活动任务/执行实例计算每个节点状态（NOT_STARTED / ACTIVE / COMPLETED / TERMINATED）与每条连线状态
 *       （TAKEN / NOT_TAKEN），供前端自研 SVG 玻璃胶囊节点图与 Bézier 连线直接渲染。历史活动按开始时间、
 *       事务顺序、活动实例 ID 升序排列，每节点以最新一次访问判定当前状态；访问次数用于循环/驳回回退计数。
 *       顺序流遍历优先采用历史中 {@code sequenceFlow} 活动实例；若历史级别未记录顺序流，则依据相邻节点活动序列
 *       （含经过网关的最短路径）反推顺序流并计数。</li>
 *   <li><b>流转记录（transitions）</b>：读取 {@code biz_approval_record} 中该流程实例的全部审批/操作记录，按发生
 *       时间与记录 ID 升序输出时间线；节点名称与驳回目标节点名称优先按 BPMN 模型解析，START 节点回退到流程的
 *       开始事件节点。</li>
 *   <li><b>查询口径</b>：流程状态（RUNNING / COMPLETED / WITHDRAWN / REJECTED）与
 *       {@link WorkflowQueryService} 保持一致；两个只读接口仅要求按钮权限 {@code workflow:instance:diagram}，
 *       不限制必须为发起人或参与人。</li>
 * </ul>
 */
@Service
public class WorkflowDiagramService {

    public static final int MAX_ID_LENGTH = 128;

    public static final String NODE_STATUS_NOT_STARTED = "NOT_STARTED";
    public static final String NODE_STATUS_ACTIVE = "ACTIVE";
    public static final String NODE_STATUS_COMPLETED = "COMPLETED";
    public static final String NODE_STATUS_TERMINATED = "TERMINATED";

    public static final String EDGE_STATUS_TAKEN = "TAKEN";
    public static final String EDGE_STATUS_NOT_TAKEN = "NOT_TAKEN";

    public static final String CATEGORY_EVENT = "EVENT";
    public static final String CATEGORY_TASK = "TASK";
    public static final String CATEGORY_GATEWAY = "GATEWAY";
    public static final String CATEGORY_OTHER = "OTHER";

    private static final String ACTIVITY_TYPE_SEQUENCE_FLOW = "sequenceFlow";
    private static final String STATUS_RUNNING = "RUNNING";
    private static final String STATUS_COMPLETED = "COMPLETED";
    private static final String STATUS_WITHDRAWN = "WITHDRAWN";
    private static final String STATUS_REJECTED = "REJECTED";

    private static final Comparator<HistoricActivityInstance> ACTIVITY_ORDER = (left, right) -> {
        int compared = compareDates(left.getStartTime(), right.getStartTime());
        if (compared != 0) {
            return compared;
        }
        compared = compareNullableIntegers(left.getTransactionOrder(), right.getTransactionOrder());
        if (compared != 0) {
            return compared;
        }
        return compareIds(left.getId(), right.getId());
    };

    private static final Comparator<Task> TASK_ORDER = (left, right) -> {
        int compared = compareDates(left.getCreateTime(), right.getCreateTime());
        if (compared != 0) {
            return compared;
        }
        String leftId = left.getId() == null ? "" : left.getId();
        String rightId = right.getId() == null ? "" : right.getId();
        return leftId.compareTo(rightId);
    };

    private final RepositoryService repositoryService;
    private final HistoryService historyService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final WorkflowTrackingService trackingService;

    public WorkflowDiagramService(
            RepositoryService repositoryService,
            HistoryService historyService,
            RuntimeService runtimeService,
            TaskService taskService,
            WorkflowTrackingService trackingService) {
        this.repositoryService = repositoryService;
        this.historyService = historyService;
        this.runtimeService = runtimeService;
        this.taskService = taskService;
        this.trackingService = trackingService;
    }

    // ---------------------------------------------------------------------
    // 流程图（节点状态 + 连线状态）
    // ---------------------------------------------------------------------

    /**
     * 查询流程实例的流程图数据：流程摘要、BPMN 主流程节点状态与连线流转状态。
     *
     * @param processInstanceId 流程实例 ID（非空且长度不超过 128）
     * @return 流程图视图；流程实例不存在时抛出 404 业务异常
     */
    public WorkflowDiagram getDiagram(String processInstanceId) {
        String pid = requireId(processInstanceId, "流程实例 ID");
        HistoricProcessInstance process = loadProcess(pid);
        BpmnModel model = loadModel(process, true);
        Process mainProcess = model.getMainProcess();
        if (mainProcess == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "流程定义模型不存在: " + process.getProcessDefinitionId());
        }

        List<FlowNode> flowNodes = new ArrayList<>();
        List<SequenceFlow> sequenceFlows = new ArrayList<>();
        Collection<FlowElement> elements = mainProcess.getFlowElements();
        if (elements != null) {
            for (FlowElement element : elements) {
                if (element instanceof SequenceFlow sequenceFlow) {
                    sequenceFlows.add(sequenceFlow);
                } else if (element instanceof FlowNode flowNode) {
                    flowNodes.add(flowNode);
                }
            }
        }

        List<HistoricActivityInstance> activities = safeList(
                historyService.createHistoricActivityInstanceQuery()
                        .processInstanceId(pid)
                        .list());
        List<HistoricActivityInstance> nodeActivities = new ArrayList<>();
        List<HistoricActivityInstance> flowActivities = new ArrayList<>();
        for (HistoricActivityInstance activity : activities) {
            if (activity == null) {
                continue;
            }
            if (isSequenceFlowActivity(activity)) {
                flowActivities.add(activity);
            } else {
                nodeActivities.add(activity);
            }
        }
        nodeActivities.sort(ACTIVITY_ORDER);
        flowActivities.sort(ACTIVITY_ORDER);

        List<Task> activeTasks = safeList(
                taskService.createTaskQuery().processInstanceId(pid).list());
        activeTasks = new ArrayList<>(activeTasks);
        activeTasks.sort(TASK_ORDER);
        List<Execution> executions = safeList(
                runtimeService.createExecutionQuery().processInstanceId(pid).list());

        Map<String, List<HistoricActivityInstance>> visitsByNode = new LinkedHashMap<>();
        for (HistoricActivityInstance activity : nodeActivities) {
            String activityId = nonBlank(activity.getActivityId());
            if (activityId != null) {
                visitsByNode.computeIfAbsent(activityId, key -> new ArrayList<>()).add(activity);
            }
        }
        Map<String, List<Task>> activeTasksByNode = new LinkedHashMap<>();
        for (Task task : activeTasks) {
            String taskKey = nonBlank(task.getTaskDefinitionKey());
            if (taskKey != null) {
                activeTasksByNode.computeIfAbsent(taskKey, key -> new ArrayList<>()).add(task);
            }
        }
        Map<String, List<Task>> activeTasksByNodeView = activeTasksByNode;
        Set<String> activeNodeIdSet = new LinkedHashSet<>();
        activeNodeIdSet.addAll(activeTasksByNode.keySet());
        for (Execution execution : executions) {
            if (execution == null || execution.isEnded()) {
                continue;
            }
            String activityId = nonBlank(execution.getActivityId());
            if (activityId != null) {
                activeNodeIdSet.add(activityId);
            }
        }

        List<String> activeNodeIds = new ArrayList<>();
        Set<String> orderedActive = new LinkedHashSet<>();
        for (FlowNode flowNode : flowNodes) {
            String nodeId = nonBlank(flowNode.getId());
            if (nodeId != null && activeNodeIdSet.contains(nodeId)) {
                orderedActive.add(nodeId);
            }
        }
        orderedActive.addAll(activeNodeIdSet);
        activeNodeIds.addAll(orderedActive);

        Map<String, Object> variables = process.getProcessVariables() == null
                ? Map.of() : process.getProcessVariables();

        List<DiagramNode> nodes = new ArrayList<>(flowNodes.size());
        for (FlowNode flowNode : flowNodes) {
            String nodeId = nonBlank(flowNode.getId());
            if (nodeId == null) {
                continue;
            }
            String type = nodeType(flowNode);
            List<HistoricActivityInstance> visits = visitsByNode.getOrDefault(nodeId, List.of());
            List<Task> nodeActiveTasks = activeTasksByNodeView.getOrDefault(nodeId, List.of());
            boolean active = activeNodeIdSet.contains(nodeId);
            int visitCount = visits.size();
            boolean reached = active || visitCount > 0;
            HistoricActivityInstance latest = visits.isEmpty() ? null : visits.get(visits.size() - 1);
            String status = resolveNodeStatus(active, visits, latest);

            String assigneeId = null;
            String ownerId = null;
            List<String> activeTaskIds = new ArrayList<>();
            for (Task task : nodeActiveTasks) {
                if (task.getId() != null) {
                    activeTaskIds.add(task.getId());
                }
                if (assigneeId == null) {
                    assigneeId = nonBlank(task.getAssignee());
                }
                if (ownerId == null) {
                    ownerId = nonBlank(task.getOwner());
                }
            }
            if (assigneeId == null && latest != null) {
                assigneeId = firstNonBlank(latest.getAssignee(), latest.getCompletedBy());
            }

            Instant firstStartedAt = null;
            Instant lastStartedAt = null;
            Instant lastEndedAt = null;
            long durationInMillis = 0L;
            for (HistoricActivityInstance visit : visits) {
                Instant startedAt = toInstant(visit.getStartTime());
                if (startedAt != null) {
                    if (firstStartedAt == null) {
                        firstStartedAt = startedAt;
                    }
                    lastStartedAt = startedAt;
                }
                Long visitDuration = visit.getDurationInMillis();
                if (visitDuration == null && visit.getStartTime() != null && visit.getEndTime() != null) {
                    visitDuration = visit.getEndTime().getTime() - visit.getStartTime().getTime();
                }
                if (visitDuration != null && visitDuration > 0) {
                    durationInMillis += visitDuration;
                }
            }
            if (latest != null) {
                lastEndedAt = toInstant(latest.getEndTime());
            }
            String deleteReason = latest == null ? null : nonBlank(latest.getDeleteReason());

            nodes.add(new DiagramNode(
                    nodeId,
                    firstNonBlank(flowNode.getName(), nodeId),
                    type,
                    nodeCategory(type),
                    status,
                    reached,
                    visitCount,
                    assigneeId,
                    ownerId,
                    activeTaskIds,
                    firstStartedAt,
                    lastStartedAt,
                    lastEndedAt,
                    durationInMillis,
                    deleteReason));
        }

        Map<String, List<SequenceFlow>> outgoing = new HashMap<>();
        for (SequenceFlow sequenceFlow : sequenceFlows) {
            String sourceRef = nonBlank(sequenceFlow.getSourceRef());
            if (sourceRef != null) {
                outgoing.computeIfAbsent(sourceRef, key -> new ArrayList<>()).add(sequenceFlow);
            }
        }
        Set<String> defaultFlowIds = new HashSet<>();
        for (FlowNode flowNode : flowNodes) {
            if (flowNode instanceof Gateway gateway) {
                String defaultFlow = nonBlank(gateway.getDefaultFlow());
                if (defaultFlow != null) {
                    defaultFlowIds.add(defaultFlow);
                }
            }
        }

        Map<SequenceFlow, Integer> flowIndex = new IdentityHashMap<>();
        Map<String, Integer> flowIndexById = new HashMap<>();
        int[] traverseCounts = new int[sequenceFlows.size()];
        Instant[] lastTraversedAt = new Instant[sequenceFlows.size()];
        for (int index = 0; index < sequenceFlows.size(); index++) {
            SequenceFlow sequenceFlow = sequenceFlows.get(index);
            flowIndex.put(sequenceFlow, index);
            String edgeId = nonBlank(sequenceFlow.getId());
            if (edgeId != null) {
                flowIndexById.put(edgeId, index);
            }
        }

        if (!flowActivities.isEmpty()) {
            for (HistoricActivityInstance flowActivity : flowActivities) {
                String activityId = nonBlank(flowActivity.getActivityId());
                Integer index = activityId == null ? null : flowIndexById.get(activityId);
                if (index == null) {
                    continue;
                }
                traverseCounts[index]++;
                Instant occurredAt = toInstant(flowActivity.getEndTime() != null
                        ? flowActivity.getEndTime() : flowActivity.getStartTime());
                updateLastTime(lastTraversedAt, index, occurredAt);
            }
        } else {
            for (int index = 1; index < nodeActivities.size(); index++) {
                HistoricActivityInstance previous = nodeActivities.get(index - 1);
                HistoricActivityInstance current = nodeActivities.get(index);
                String previousId = nonBlank(previous.getActivityId());
                String currentId = nonBlank(current.getActivityId());
                if (previousId == null || currentId == null || previousId.equals(currentId)) {
                    continue;
                }
                Instant occurredAt = toInstant(current.getStartTime() != null
                        ? current.getStartTime() : previous.getEndTime());
                SequenceFlow direct = findDirectFlow(outgoing.get(previousId), currentId);
                if (direct != null) {
                    markFlow(direct, flowIndex, occurredAt, traverseCounts, lastTraversedAt);
                } else {
                    List<SequenceFlow> path = shortestFlowPath(previousId, currentId, outgoing);
                    for (SequenceFlow sequenceFlow : path) {
                        markFlow(sequenceFlow, flowIndex, occurredAt, traverseCounts, lastTraversedAt);
                    }
                }
            }
        }

        List<DiagramEdge> edges = new ArrayList<>(sequenceFlows.size());
        for (int index = 0; index < sequenceFlows.size(); index++) {
            SequenceFlow sequenceFlow = sequenceFlows.get(index);
            String edgeId = sequenceFlow.getId();
            String conditionExpression = nonBlank(sequenceFlow.getConditionExpression());
            boolean defaultFlow = edgeId != null && defaultFlowIds.contains(edgeId);
            edges.add(new DiagramEdge(
                    edgeId,
                    sequenceFlow.getSourceRef(),
                    sequenceFlow.getTargetRef(),
                    nonBlank(sequenceFlow.getName()),
                    conditionExpression,
                    defaultFlow,
                    traverseCounts[index] > 0 ? EDGE_STATUS_TAKEN : EDGE_STATUS_NOT_TAKEN,
                    traverseCounts[index],
                    lastTraversedAt[index]));
        }

        boolean finished = process.getEndTime() != null;
        Long durationInMillis = null;
        if (finished) {
            durationInMillis = process.getDurationInMillis();
            if (process.getStartTime() != null && process.getEndTime() != null) {
                long computed = process.getEndTime().getTime() - process.getStartTime().getTime();
                if (durationInMillis == null || (durationInMillis == 0L && computed > 0)) {
                    durationInMillis = computed;
                }
            }
        }
        String initiatorId = firstNonBlank(process.getStartUserId(),
                asString(variables.get(WorkflowConstants.VAR_INITIATOR_USER_ID)));
        String initiatorName = asString(variables.get(WorkflowConstants.VAR_INITIATOR_NAME));
        String businessKey = firstNonBlank(process.getBusinessKey(),
                asString(variables.get(WorkflowConstants.VAR_BUSINESS_KEY)));
        String formKey = nonBlank(asString(variables.get(WorkflowConstants.VAR_FORM_KEY)));

        return new WorkflowDiagram(
                pid,
                process.getProcessDefinitionId(),
                process.getProcessDefinitionKey(),
                firstNonBlank(process.getProcessDefinitionName(), process.getProcessDefinitionKey()),
                process.getProcessDefinitionVersion(),
                businessKey,
                formKey,
                resolveProcessStatus(process),
                finished,
                nonBlank(process.getDeleteReason()),
                initiatorId,
                initiatorName,
                toInstant(process.getStartTime()),
                toInstant(process.getEndTime()),
                durationInMillis,
                activeNodeIds,
                nodes,
                edges);
    }

    // ---------------------------------------------------------------------
    // 流转记录（时间线）
    // ---------------------------------------------------------------------

    /**
     * 查询流程实例的流转记录时间线（按发生时间升序、记录 ID 升序）。
     *
     * @param processInstanceId 流程实例 ID（非空且长度不超过 128）
     * @return 流程摘要 + 审批/流转记录列表；流程实例不存在时抛出 404 业务异常
     */
    public WorkflowTransitions getTransitions(String processInstanceId) {
        String pid = requireId(processInstanceId, "流程实例 ID");
        HistoricProcessInstance process = loadProcess(pid);
        BpmnModel model = loadModel(process, false);

        Map<String, String> nodeNames = new HashMap<>();
        String startEventId = null;
        if (model != null && model.getMainProcess() != null) {
            Collection<FlowElement> elements = model.getMainProcess().getFlowElements();
            if (elements != null) {
                for (FlowElement element : elements) {
                    if (element instanceof FlowNode flowNode) {
                        String nodeId = nonBlank(flowNode.getId());
                        if (nodeId != null) {
                            nodeNames.putIfAbsent(nodeId, firstNonBlank(flowNode.getName(), nodeId));
                        }
                        if (startEventId == null && element instanceof StartEvent) {
                            startEventId = nodeId;
                        }
                    }
                }
            }
        }

        List<BizApprovalRecord> rows = safeList(trackingService.listApprovalRecords(pid));
        List<TransitionRecord> records = new ArrayList<>(rows.size());
        int sequence = 1;
        for (BizApprovalRecord row : rows) {
            if (row == null) {
                continue;
            }
            String nodeId = nonBlank(row.getTaskDefinitionKey());
            if (nodeId == null && WorkflowConstants.ACTION_START.equals(row.getAction())) {
                nodeId = startEventId;
            }
            String nodeName;
            if (nodeId != null) {
                nodeName = nodeNames.get(nodeId);
                if (nodeName == null) {
                    nodeName = firstNonBlank(row.getTaskName(), nodeId);
                }
            } else {
                nodeName = nonBlank(row.getTaskName());
            }
            String targetNode = nonBlank(row.getTargetNode());
            String targetNodeName = targetNode == null ? null : nodeNames.getOrDefault(targetNode, targetNode);
            records.add(new TransitionRecord(
                    sequence++,
                    row.getId() == null ? 0L : row.getId(),
                    row.getAction(),
                    row.getResultStatus(),
                    row.getTaskId(),
                    nodeId,
                    nodeName,
                    row.getOperatorId() == null ? null : String.valueOf(row.getOperatorId()),
                    row.getTargetUserId() == null ? null : String.valueOf(row.getTargetUserId()),
                    targetNode,
                    targetNodeName,
                    nonBlank(row.getCommentText()),
                    row.getCommentId(),
                    trackingService.toInstantForQuery(row.getOccurredAt())));
        }

        return new WorkflowTransitions(
                pid,
                process.getProcessDefinitionId(),
                process.getProcessDefinitionKey(),
                firstNonBlank(process.getProcessDefinitionName(), process.getProcessDefinitionKey()),
                process.getBusinessKey(),
                resolveProcessStatus(process),
                process.getEndTime() != null,
                records);
    }

    // ---------------------------------------------------------------------
    // 内部辅助
    // ---------------------------------------------------------------------

    private String requireId(String value, String label) {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, label + "不能为空");
        }
        if (trimmed.length() > MAX_ID_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, label + "长度不能超过 " + MAX_ID_LENGTH);
        }
        return trimmed;
    }

    private HistoricProcessInstance loadProcess(String processInstanceId) {
        HistoricProcessInstance process = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .includeProcessVariables()
                .singleResult();
        if (process == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "流程实例不存在: " + processInstanceId);
        }
        return process;
    }

    private BpmnModel loadModel(HistoricProcessInstance process, boolean required) {
        BpmnModel model;
        try {
            model = repositoryService.getBpmnModel(process.getProcessDefinitionId());
        } catch (FlowableObjectNotFoundException ex) {
            if (required) {
                throw new BusinessException(ResultCode.NOT_FOUND,
                        "流程定义模型不存在: " + process.getProcessDefinitionId());
            }
            return null;
        }
        if (model == null && required) {
            throw new BusinessException(ResultCode.NOT_FOUND,
                    "流程定义模型不存在: " + process.getProcessDefinitionId());
        }
        return model;
    }

    private String resolveProcessStatus(HistoricProcessInstance process) {
        if (process.getEndTime() == null) {
            return STATUS_RUNNING;
        }
        if (process.getId() != null) {
            List<Comment> withdrawals = taskService.getProcessInstanceComments(
                    process.getId(), WorkflowConstants.COMMENT_WITHDRAW);
            if (withdrawals != null && !withdrawals.isEmpty()) {
                return STATUS_WITHDRAWN;
            }
        }
        String reason = process.getDeleteReason();
        if (reason != null && reason.startsWith("驳回")) {
            return STATUS_REJECTED;
        }
        if (reason != null) {
            return STATUS_WITHDRAWN;
        }
        return STATUS_COMPLETED;
    }

    private String resolveNodeStatus(boolean active, List<HistoricActivityInstance> visits,
            HistoricActivityInstance latest) {
        if (active) {
            return NODE_STATUS_ACTIVE;
        }
        if (visits.isEmpty() || latest == null) {
            return NODE_STATUS_NOT_STARTED;
        }
        if (latest.getEndTime() != null && isBlank(latest.getDeleteReason())) {
            return NODE_STATUS_COMPLETED;
        }
        return NODE_STATUS_TERMINATED;
    }

    private boolean isSequenceFlowActivity(HistoricActivityInstance activity) {
        String type = activity.getActivityType();
        return type != null && ACTIVITY_TYPE_SEQUENCE_FLOW.equalsIgnoreCase(type);
    }

    private SequenceFlow findDirectFlow(List<SequenceFlow> outgoing, String targetRef) {
        if (outgoing == null) {
            return null;
        }
        for (SequenceFlow sequenceFlow : outgoing) {
            if (targetRef.equals(sequenceFlow.getTargetRef())) {
                return sequenceFlow;
            }
        }
        return null;
    }

    /**
     * 在 BPMN 顺序流图中寻找 from 到 to 的最短有向路径（用于历史未记录中间网关节点时反推经过的连线）。
     */
    private List<SequenceFlow> shortestFlowPath(
            String from, String to, Map<String, List<SequenceFlow>> outgoing) {
        Deque<String> queue = new ArrayDeque<>();
        Map<String, SequenceFlow> parentFlow = new HashMap<>();
        Map<String, String> parentNode = new HashMap<>();
        Set<String> visited = new HashSet<>();
        queue.add(from);
        visited.add(from);
        while (!queue.isEmpty()) {
            String current = queue.poll();
            List<SequenceFlow> flows = outgoing.get(current);
            if (flows == null) {
                continue;
            }
            for (SequenceFlow flow : flows) {
                String target = nonBlank(flow.getTargetRef());
                if (target == null || visited.contains(target)) {
                    continue;
                }
                visited.add(target);
                parentNode.put(target, current);
                parentFlow.put(target, flow);
                if (target.equals(to)) {
                    List<SequenceFlow> path = new ArrayList<>();
                    String cursor = to;
                    while (!cursor.equals(from)) {
                        SequenceFlow step = parentFlow.get(cursor);
                        if (step == null) {
                            return List.of();
                        }
                        path.add(0, step);
                        cursor = parentNode.get(cursor);
                        if (cursor == null) {
                            return List.of();
                        }
                    }
                    return path;
                }
                queue.add(target);
            }
        }
        return List.of();
    }

    private void markFlow(
            SequenceFlow sequenceFlow,
            Map<SequenceFlow, Integer> flowIndex,
            Instant occurredAt,
            int[] traverseCounts,
            Instant[] lastTraversedAt) {
        Integer index = flowIndex.get(sequenceFlow);
        if (index == null) {
            return;
        }
        traverseCounts[index]++;
        updateLastTime(lastTraversedAt, index, occurredAt);
    }

    private void updateLastTime(Instant[] lastTraversedAt, int index, Instant occurredAt) {
        if (occurredAt == null) {
            return;
        }
        if (lastTraversedAt[index] == null || occurredAt.isAfter(lastTraversedAt[index])) {
            lastTraversedAt[index] = occurredAt;
        }
    }

    private String nodeType(FlowNode node) {
        if (node instanceof StartEvent) {
            return "START_EVENT";
        }
        if (node instanceof EndEvent) {
            return "END_EVENT";
        }
        if (node instanceof BoundaryEvent) {
            return "BOUNDARY_EVENT";
        }
        if (node instanceof IntermediateCatchEvent) {
            return "INTERMEDIATE_CATCH_EVENT";
        }
        if (node instanceof ThrowEvent) {
            return "INTERMEDIATE_THROW_EVENT";
        }
        if (node instanceof UserTask) {
            return "USER_TASK";
        }
        if (node instanceof ServiceTask) {
            return "SERVICE_TASK";
        }
        if (node instanceof ScriptTask) {
            return "SCRIPT_TASK";
        }
        if (node instanceof ManualTask) {
            return "MANUAL_TASK";
        }
        if (node instanceof ReceiveTask) {
            return "RECEIVE_TASK";
        }
        if (node instanceof SendTask) {
            return "SEND_TASK";
        }
        if (node instanceof BusinessRuleTask) {
            return "BUSINESS_RULE_TASK";
        }
        if (node instanceof CallActivity) {
            return "CALL_ACTIVITY";
        }
        if (node instanceof SubProcess) {
            return "SUB_PROCESS";
        }
        if (node instanceof ExclusiveGateway) {
            return "EXCLUSIVE_GATEWAY";
        }
        if (node instanceof ParallelGateway) {
            return "PARALLEL_GATEWAY";
        }
        if (node instanceof InclusiveGateway) {
            return "INCLUSIVE_GATEWAY";
        }
        if (node instanceof EventGateway) {
            return "EVENT_GATEWAY";
        }
        if (node instanceof ComplexGateway) {
            return "COMPLEX_GATEWAY";
        }
        return "FLOW_NODE";
    }

    private String nodeCategory(String type) {
        if (type.endsWith("_EVENT")) {
            return CATEGORY_EVENT;
        }
        if (type.endsWith("_GATEWAY")) {
            return CATEGORY_GATEWAY;
        }
        if ("FLOW_NODE".equals(type)) {
            return CATEGORY_OTHER;
        }
        return CATEGORY_TASK;
    }

    private Instant toInstant(Date date) {
        return date == null ? null : date.toInstant();
    }

    private <T> List<T> safeList(List<T> list) {
        return list == null ? List.of() : list;
    }

    private String nonBlank(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean isBlank(String value) {
        return nonBlank(value) == null;
    }

    private String firstNonBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                String candidate = nonBlank(value);
                if (candidate != null) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static int compareDates(Date left, Date right) {
        if (left != null && right != null) {
            return left.compareTo(right);
        }
        if (left != null) {
            return -1;
        }
        return right != null ? 1 : 0;
    }

    private static int compareNullableIntegers(Integer left, Integer right) {
        if (left != null && right != null) {
            return Integer.compare(left, right);
        }
        if (left != null) {
            return -1;
        }
        return right != null ? 1 : 0;
    }

    private static int compareIds(String left, String right) {
        String safeLeft = left == null ? "" : left;
        String safeRight = right == null ? "" : right;
        try {
            return Long.compare(Long.parseLong(safeLeft), Long.parseLong(safeRight));
        } catch (NumberFormatException ex) {
            return safeLeft.compareTo(safeRight);
        }
    }
}