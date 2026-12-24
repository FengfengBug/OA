package com.oa.workflow.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.BusinessBindingDetail;
import com.oa.workflow.dto.CcProcessItem;
import com.oa.workflow.dto.DoneTaskItem;
import com.oa.workflow.dto.StartedProcessItem;
import com.oa.workflow.dto.TodoTaskItem;
import com.oa.workflow.entity.BizApprovalRecord;
import com.oa.workflow.entity.WorkflowBusinessBinding;
import com.oa.workflow.spi.WorkflowOperatorProvider;

import org.flowable.engine.HistoryService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.history.HistoricProcessInstanceQuery;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.NativeTaskQuery;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.springframework.stereotype.Service;

/**
 * 工作流运行期查询服务：我的待办、已办、我发起的、抄送我的（均支持分页与条件过滤）。
 *
 * <p>查询口径与 {@link WorkflowService} 保持一致：</p>
 * <ul>
 *   <li><b>待办</b>：当前任务办理人（普通、委派处理中、加签中的原办理人），以及加签参与人（身份链接
 *       {@code addSign} 或任务局部变量 {@code wfAddSignParticipants} 命中）且尚未在
 *       {@code wfAddSignApproved} 中同意的人；委派 {@code PENDING} 时仅被委派人可见。待办使用 Flowable
 *       {@link NativeTaskQuery} 对任务表与身份链接/变量表做集合查询，保证总数与分页准确，不引入全量内存过滤。</li>
 *   <li><b>已办</b>：读取业务侧审批记录 {@code biz_approval_record} 中 {@code action IN ('APPROVE','REJECT')}
 *       且 {@code operator_id = 当前用户} 的记录，直接 SQL 过滤与分页（按操作时间倒序、记录 ID 倒序）；
 *       加签中间参与人的同意、委派处理完成的退回均在落库时记为 APPROVE，因此都能计入已办。
 *       转办、加签、委派、催办、撤回、抄送不计入已办。</li>
 *   <li><b>我发起的</b>：Flowable 历史流程实例 {@code startedBy} 当前用户，自动关联当前活动任务与结束状态。</li>
 *   <li><b>抄送我的</b>：读取类型为 {@code cc:<当前用户ID>} 的历史评论（每个流程仅保留最近一次抄送），
 *       流程结束、撤回或驳回后仍可查询。</li>
 *   <li><b>业务绑定</b>：按 businessKey 查询 {@code wf_business_binding}（默认最新一次发起，可指定流程实例），
 *       并附带 {@code wf_process_variable} 中的启动流程变量快照。</li>
 * </ul>
 */
@Service
public class WorkflowQueryService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_PROCESS_KEY_LENGTH = 64;
    public static final int MAX_BUSINESS_KEY_LENGTH = 128;
    public static final int MAX_TASK_NAME_LENGTH = 128;
    public static final int MAX_ACTION_LENGTH = 16;

    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";
    public static final String STATUS_REJECTED = "REJECTED";

    private static final int IN_CHUNK_SIZE = 500;

    private final TaskService taskService;
    private final HistoryService historyService;
    private final WorkflowOperatorProvider operatorProvider;
    private final WorkflowTrackingService trackingService;

    public WorkflowQueryService(
            TaskService taskService,
            HistoryService historyService,
            WorkflowOperatorProvider operatorProvider,
            WorkflowTrackingService trackingService) {
        this.taskService = taskService;
        this.historyService = historyService;
        this.operatorProvider = operatorProvider;
        this.trackingService = trackingService;
    }

    // ---------------------------------------------------------------------
    // 我的待办
    // ---------------------------------------------------------------------

    /**
     * 分页查询当前用户的待办任务，按任务创建时间倒序、任务 ID 倒序排列。
     *
     * @param page                 页码（从 1 开始，服务层兜底为不小于 1）
     * @param size                 每页条数（1..100，小于 1 时取默认 20）
     * @param processDefinitionKey 流程定义 key，精确匹配（可选）
     * @param businessKey          业务标识，模糊匹配（可选）
     * @param taskName             任务名称，模糊匹配（可选）
     */
    public PageResult<TodoTaskItem> pageTodoTasks(int page, int size, String processDefinitionKey,
            String businessKey, String taskName) {
        String operator = currentOperator();
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeKey = optionalText(processDefinitionKey, MAX_PROCESS_KEY_LENGTH,
                "流程 key 长度不能超过 " + MAX_PROCESS_KEY_LENGTH);
        String safeBusinessKey = optionalText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);
        String safeTaskName = optionalText(taskName, MAX_TASK_NAME_LENGTH,
                "任务名称长度不能超过 " + MAX_TASK_NAME_LENGTH);

        StringBuilder fromWhere = new StringBuilder("""
                FROM ACT_RU_TASK T
                JOIN ACT_RE_PROCDEF D ON D.ID_ = T.PROC_DEF_ID_
                WHERE (
                    T.ASSIGNEE_ = #{userId}
                    OR EXISTS (SELECT 1 FROM ACT_RU_IDENTITYLINK L
                               WHERE L.TASK_ID_ = T.ID_ AND L.TYPE_ = #{addSignType} AND L.USER_ID_ = #{userId})
                    OR EXISTS (SELECT 1 FROM ACT_RU_VARIABLE P
                               WHERE P.TASK_ID_ = T.ID_ AND P.NAME_ = #{participantsVar}
                                 AND FIND_IN_SET(#{userId}, P.TEXT_) > 0)
                )
                AND NOT EXISTS (
                    SELECT 1 FROM ACT_RU_VARIABLE A
                    WHERE A.TASK_ID_ = T.ID_ AND A.NAME_ = #{approvedVar}
                      AND FIND_IN_SET(#{userId}, A.TEXT_) > 0
                )
                """);
        if (safeKey != null) {
            fromWhere.append(" AND D.KEY_ = #{processDefinitionKey}");
        }
        if (safeBusinessKey != null) {
            fromWhere.append(" AND EXISTS (SELECT 1 FROM ACT_RU_EXECUTION E"
                    + " WHERE E.ID_ = T.PROC_INST_ID_ AND E.BUSINESS_KEY_ LIKE #{businessKeyPattern})");
        }
        if (safeTaskName != null) {
            fromWhere.append(" AND T.NAME_ LIKE #{taskNamePattern}");
        }

        // Flowable 的 NativeTaskQuery.count() 直接执行传入 SQL 并映射为 long，因此计数与列表必须使用各自的 SQL。
        String businessKeyPattern = safeBusinessKey == null ? null : "%" + safeBusinessKey + "%";
        String taskNamePattern = safeTaskName == null ? null : "%" + safeTaskName + "%";
        NativeTaskQuery countQuery = buildTodoQuery("SELECT COUNT(*) " + fromWhere,
                operator, safeKey, businessKeyPattern, taskNamePattern);
        long total = countQuery.count();
        long offset = (safePage - 1) * safeSize;
        if (total <= 0 || offset >= total || offset > Integer.MAX_VALUE) {
            return PageResult.of(total, safePage, safeSize, List.of());
        }
        NativeTaskQuery listQuery = buildTodoQuery(
                "SELECT T.* " + fromWhere + " ORDER BY T.CREATE_TIME_ DESC, T.ID_ DESC",
                operator, safeKey, businessKeyPattern, taskNamePattern);
        List<Task> rows = listQuery.listPage((int) offset, (int) safeSize);
        return PageResult.of(total, safePage, safeSize, toTodoItems(rows));
    }

    private NativeTaskQuery buildTodoQuery(String sql, String operator, String processDefinitionKey,
            String businessKeyPattern, String taskNamePattern) {
        NativeTaskQuery query = taskService.createNativeTaskQuery()
                .sql(sql)
                .parameter("userId", operator)
                .parameter("addSignType", WorkflowConstants.IDENTITY_LINK_ADD_SIGN)
                .parameter("participantsVar", WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS)
                .parameter("approvedVar", WorkflowConstants.VAR_ADD_SIGN_APPROVED);
        if (processDefinitionKey != null) {
            query.parameter("processDefinitionKey", processDefinitionKey);
        }
        if (businessKeyPattern != null) {
            query.parameter("businessKeyPattern", businessKeyPattern);
        }
        if (taskNamePattern != null) {
            query.parameter("taskNamePattern", taskNamePattern);
        }
        return query;
    }

    private List<TodoTaskItem> toTodoItems(List<Task> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Set<String> pids = new LinkedHashSet<>();
        Set<String> taskIds = new LinkedHashSet<>();
        for (Task row : rows) {
            if (row == null) {
                continue;
            }
            if (row.getProcessInstanceId() != null) {
                pids.add(row.getProcessInstanceId());
            }
            if (row.getId() != null) {
                taskIds.add(row.getId());
            }
        }
        Map<String, HistoricProcessInstance> processes = loadHistoricProcesses(pids, true);
        Map<String, Task> enriched = loadTasksWithVariables(taskIds);
        List<TodoTaskItem> items = new ArrayList<>(rows.size());
        for (Task row : rows) {
            if (row == null) {
                continue;
            }
            Task task = enriched.getOrDefault(row.getId(), row);
            HistoricProcessInstance process = processes.get(row.getProcessInstanceId());
            Map<String, Object> localVars = safeMap(task.getTaskLocalVariables());
            Map<String, Object> processVars = process == null ? Map.of() : safeMap(process.getProcessVariables());
            List<String> participants = parseCsv(localVars.get(WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS));
            List<String> approved = parseCsv(localVars.get(WorkflowConstants.VAR_ADD_SIGN_APPROVED));
            List<String> pending = participants.stream().filter(user -> !approved.contains(user)).toList();
            String definitionId = firstNonBlank(
                    process == null ? null : process.getProcessDefinitionId(), task.getProcessDefinitionId());
            String definitionKey = process == null ? null : process.getProcessDefinitionKey();
            String definitionName = process == null ? null
                    : firstNonBlank(process.getProcessDefinitionName(), definitionKey);
            DelegationState delegationState = task.getDelegationState();
            items.add(new TodoTaskItem(
                    task.getId(),
                    task.getName(),
                    task.getTaskDefinitionKey(),
                    task.getProcessInstanceId(),
                    definitionId,
                    definitionKey,
                    definitionName,
                    process == null ? null : process.getBusinessKey(),
                    asString(processVars.get(WorkflowConstants.VAR_FORM_KEY)),
                    firstNonBlank(process == null ? null : process.getStartUserId(),
                            asString(processVars.get(WorkflowConstants.VAR_INITIATOR_USER_ID))),
                    asString(processVars.get(WorkflowConstants.VAR_INITIATOR_NAME)),
                    task.getAssignee(),
                    task.getOwner(),
                    delegationState == DelegationState.PENDING ? DelegationState.PENDING.name() : null,
                    !participants.isEmpty(),
                    pending,
                    asInt(localVars.get(WorkflowConstants.VAR_URGE_COUNT)),
                    toInstant(task.getCreateTime()),
                    toInstant(task.getDueDate()),
                    task.isSuspended()));
        }
        return List.copyOf(items);
    }

    // ---------------------------------------------------------------------
    // 我的已办
    // ---------------------------------------------------------------------

    /**
     * 分页查询当前用户的已办审批记录，按操作时间倒序、评论 ID 倒序排列。
     *
     * @param page                 页码（从 1 开始）
     * @param size                 每页条数（1..100）
     * @param processDefinitionKey 流程定义 key，精确匹配（可选）
     * @param businessKey          业务标识，模糊匹配（可选）
     * @param taskName             任务名称，模糊匹配（可选）
     * @param action               动作过滤：APPROVE / REJECT（忽略大小写，可选）
     */
    public PageResult<DoneTaskItem> pageDoneTasks(int page, int size, String processDefinitionKey,
            String businessKey, String taskName, String action) {
        String operator = currentOperator();
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeKey = optionalText(processDefinitionKey, MAX_PROCESS_KEY_LENGTH,
                "流程 key 长度不能超过 " + MAX_PROCESS_KEY_LENGTH);
        String safeBusinessKey = optionalText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);
        String safeTaskName = optionalText(taskName, MAX_TASK_NAME_LENGTH,
                "任务名称长度不能超过 " + MAX_TASK_NAME_LENGTH);
        List<String> actions = parseDoneActions(action);
        PageResult<BizApprovalRecord> pageResult = trackingService.pageDoneRecords(
                Long.parseLong(operator), (int) safePage, (int) safeSize,
                safeKey, safeBusinessKey, safeTaskName, actions);
        if (pageResult.total() <= 0 || pageResult.records().isEmpty()) {
            return PageResult.of(pageResult.total(), safePage, safeSize, List.of());
        }

        Set<String> pids = new LinkedHashSet<>();
        for (BizApprovalRecord record : pageResult.records()) {
            if (record.getProcessInstanceId() != null) {
                pids.add(record.getProcessInstanceId());
            }
        }
        Map<String, HistoricProcessInstance> processes = loadHistoricProcesses(pids, true);

        Map<String, String> statusCache = new HashMap<>();
        List<DoneTaskItem> items = new ArrayList<>(pageResult.records().size());
        for (BizApprovalRecord record : pageResult.records()) {
            HistoricProcessInstance process = processes.get(record.getProcessInstanceId());
            Map<String, Object> processVars = process == null ? Map.of() : safeMap(process.getProcessVariables());
            boolean processFinished = process != null && process.getEndTime() != null;
            String definitionId = process == null ? record.getProcessDefinitionId() : process.getProcessDefinitionId();
            String definitionKey = process == null ? record.getProcessDefinitionKey() : process.getProcessDefinitionKey();
            items.add(new DoneTaskItem(
                    record.getCommentId(),
                    record.getTaskId(),
                    record.getTaskName(),
                    record.getTaskDefinitionKey(),
                    record.getProcessInstanceId(),
                    definitionId,
                    definitionKey,
                    process == null ? definitionKey
                            : firstNonBlank(process.getProcessDefinitionName(), definitionKey),
                    process == null ? record.getBusinessKey() : process.getBusinessKey(),
                    asString(processVars.get(WorkflowConstants.VAR_FORM_KEY)),
                    process == null ? null
                            : firstNonBlank(process.getStartUserId(),
                                    asString(processVars.get(WorkflowConstants.VAR_INITIATOR_USER_ID))),
                    asString(processVars.get(WorkflowConstants.VAR_INITIATOR_NAME)),
                    record.getAction(),
                    record.getCommentText(),
                    process == null ? null : resolveProcessStatus(process, statusCache),
                    processFinished,
                    trackingService.toInstantForQuery(record.getOccurredAt())));
        }
        return PageResult.of(pageResult.total(), safePage, safeSize, items);
    }

    private List<String> parseDoneActions(String action) {
        String normalized = optionalText(action, MAX_ACTION_LENGTH,
                "已办动作长度不能超过 " + MAX_ACTION_LENGTH);
        if (normalized == null) {
            return List.of(WorkflowConstants.ACTION_APPROVE, WorkflowConstants.ACTION_REJECT);
        }
        return switch (normalized.toUpperCase(Locale.ROOT)) {
            case "APPROVE" -> List.of(WorkflowConstants.ACTION_APPROVE);
            case "REJECT" -> List.of(WorkflowConstants.ACTION_REJECT);
            default -> throw new BusinessException(ResultCode.BAD_REQUEST,
                    "已办动作只能为 APPROVE 或 REJECT");
        };
    }

    // ---------------------------------------------------------------------
    // 业务绑定
    // ---------------------------------------------------------------------

    /**
     * 按业务标识查询流程绑定详情（默认最新一次发起，可通过 processInstanceId 指定历史流程实例），
     * 附带启动时流程变量快照。
     *
     * @param businessKey       业务标识（必填）
     * @param processInstanceId 流程实例 ID（可选，精确指定某次发起）
     */
    public BusinessBindingDetail getBusinessBinding(String businessKey, String processInstanceId) {
        currentOperator();
        String safeBusinessKey = requireText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识 businessKey 不能为空", "业务标识长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);
        String safePid = optionalText(processInstanceId, WorkflowService.MAX_ID_LENGTH,
                "流程实例 ID 长度不能超过 " + WorkflowService.MAX_ID_LENGTH);
        WorkflowBusinessBinding binding = trackingService.findBinding(safeBusinessKey, safePid)
                .orElseThrow(() -> new BusinessException(ResultCode.NOT_FOUND,
                        "业务绑定不存在: " + safeBusinessKey
                                + (safePid == null ? "" : " / " + safePid)));
        Map<String, Object> variables = trackingService.listVariables(binding.getProcessInstanceId());
        return new BusinessBindingDetail(
                binding.getId(),
                binding.getBusinessKey(),
                binding.getBusinessType(),
                binding.getFormKey(),
                binding.getProcessDefinitionId(),
                binding.getProcessDefinitionKey(),
                binding.getProcessInstanceId(),
                binding.getProcessStatus(),
                binding.getFinishedAt() != null,
                binding.getInitiatorId() == null ? null : Long.toString(binding.getInitiatorId()),
                binding.getInitiatorName(),
                binding.getInitiatorDeptId() == null ? null : Long.toString(binding.getInitiatorDeptId()),
                trackingService.toInstantForQuery(binding.getStartedAt()),
                trackingService.toInstantForQuery(binding.getFinishedAt()),
                variables);
    }

    // ---------------------------------------------------------------------
    // 我发起的
    // ---------------------------------------------------------------------

    /**
     * 分页查询当前用户发起的流程实例，按启动时间倒序、流程实例 ID 倒序排列。
     *
     * @param page                 页码（从 1 开始）
     * @param size                 每页条数（1..100）
     * @param processDefinitionKey 流程定义 key，精确匹配（可选）
     * @param businessKey          业务标识，模糊匹配（可选）
     * @param finished             是否已结束过滤（true 仅已结束，false 仅运行中，null 不过滤）
     */
    public PageResult<StartedProcessItem> pageStartedProcesses(int page, int size, String processDefinitionKey,
            String businessKey, Boolean finished) {
        String operator = currentOperator();
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeKey = optionalText(processDefinitionKey, MAX_PROCESS_KEY_LENGTH,
                "流程 key 长度不能超过 " + MAX_PROCESS_KEY_LENGTH);
        String safeBusinessKey = optionalText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);

        HistoricProcessInstanceQuery query = historyService.createHistoricProcessInstanceQuery()
                .startedBy(operator);
        if (safeKey != null) {
            query.processDefinitionKey(safeKey);
        }
        if (safeBusinessKey != null) {
            query.processInstanceBusinessKeyLike("%" + safeBusinessKey + "%");
        }
        if (Boolean.TRUE.equals(finished)) {
            query.finished();
        } else if (Boolean.FALSE.equals(finished)) {
            query.unfinished();
        }
        query.orderByProcessInstanceStartTime().desc().orderByProcessInstanceId().desc();

        long total = query.count();
        long offset = (safePage - 1) * safeSize;
        if (total <= 0 || offset >= total || offset > Integer.MAX_VALUE) {
            return PageResult.of(total, safePage, safeSize, List.of());
        }
        List<HistoricProcessInstance> rows = query.includeProcessVariables()
                .listPage((int) offset, (int) safeSize);
        if (rows == null || rows.isEmpty()) {
            return PageResult.of(total, safePage, safeSize, List.of());
        }

        Map<String, ActiveTaskSummary> activeTasks = loadActiveTasksByProcess(unfinishedIds(rows));
        Map<String, String> statusCache = new HashMap<>();
        List<StartedProcessItem> items = new ArrayList<>(rows.size());
        for (HistoricProcessInstance process : rows) {
            Map<String, Object> processVars = safeMap(process.getProcessVariables());
            ActiveTaskSummary active = activeTasks.getOrDefault(process.getId(), ActiveTaskSummary.EMPTY);
            items.add(new StartedProcessItem(
                    process.getId(),
                    process.getProcessDefinitionId(),
                    process.getProcessDefinitionKey(),
                    firstNonBlank(process.getProcessDefinitionName(), process.getProcessDefinitionKey()),
                    process.getProcessDefinitionVersion(),
                    process.getBusinessKey(),
                    asString(processVars.get(WorkflowConstants.VAR_FORM_KEY)),
                    firstNonBlank(process.getStartUserId(),
                            asString(processVars.get(WorkflowConstants.VAR_INITIATOR_USER_ID))),
                    asString(processVars.get(WorkflowConstants.VAR_INITIATOR_NAME)),
                    resolveProcessStatus(process, statusCache),
                    process.getEndTime() != null,
                    process.getDeleteReason(),
                    toInstant(process.getStartTime()),
                    toInstant(process.getEndTime()),
                    process.getDurationInMillis(),
                    active.taskIds(),
                    active.taskNames()));
        }
        return PageResult.of(total, safePage, safeSize, items);
    }

    // ---------------------------------------------------------------------
    // 抄送我的
    // ---------------------------------------------------------------------

    /**
     * 分页查询抄送给当前用户的流程实例，按抄送时间倒序排列；同一流程多次抄送只保留最近一次。
     *
     * @param page                 页码（从 1 开始）
     * @param size                 每页条数（1..100）
     * @param processDefinitionKey 流程定义 key，精确匹配（可选）
     * @param businessKey          业务标识，模糊匹配（可选）
     * @param finished             是否已结束过滤（true 仅已结束，false 仅运行中，null 不过滤）
     */
    public PageResult<CcProcessItem> pageCcProcesses(int page, int size, String processDefinitionKey,
            String businessKey, Boolean finished) {
        String operator = currentOperator();
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        String safeKey = optionalText(processDefinitionKey, MAX_PROCESS_KEY_LENGTH,
                "流程 key 长度不能超过 " + MAX_PROCESS_KEY_LENGTH);
        String safeBusinessKey = optionalText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);

        List<Comment> ccComments = taskService.getCommentsByType(WorkflowConstants.COMMENT_CC_PREFIX + operator);
        if (ccComments == null || ccComments.isEmpty()) {
            return PageResult.of(0L, safePage, safeSize, List.of());
        }
        Map<String, Comment> latestByProcess = new LinkedHashMap<>();
        for (Comment comment : ccComments) {
            if (comment == null || comment.getProcessInstanceId() == null) {
                continue;
            }
            Comment existing = latestByProcess.get(comment.getProcessInstanceId());
            if (existing == null || compareCommentDesc(comment, existing) < 0) {
                latestByProcess.put(comment.getProcessInstanceId(), comment);
            }
        }
        List<Comment> sorted = new ArrayList<>(latestByProcess.values());
        sorted.sort((left, right) -> compareCommentDesc(left, right));

        Map<String, HistoricProcessInstance> processes = loadHistoricProcesses(latestByProcess.keySet(), true);
        List<Comment> filtered = new ArrayList<>();
        for (Comment comment : sorted) {
            HistoricProcessInstance process = processes.get(comment.getProcessInstanceId());
            if (process == null) {
                continue;
            }
            if (safeKey != null && !safeKey.equals(process.getProcessDefinitionKey())) {
                continue;
            }
            if (safeBusinessKey != null && !containsIgnoreCase(process.getBusinessKey(), safeBusinessKey)) {
                continue;
            }
            if (finished != null && finished != (process.getEndTime() != null)) {
                continue;
            }
            filtered.add(comment);
        }

        long total = filtered.size();
        long offset = (safePage - 1) * safeSize;
        if (total <= 0 || offset >= total) {
            return PageResult.of(total, safePage, safeSize, List.of());
        }
        int fromIndex = (int) Math.min(offset, Integer.MAX_VALUE);
        int toIndex = (int) Math.min(offset + safeSize, total);
        List<Comment> pageRows = filtered.subList(fromIndex, toIndex);

        Set<String> unfinishedPids = new LinkedHashSet<>();
        for (Comment comment : pageRows) {
            HistoricProcessInstance process = processes.get(comment.getProcessInstanceId());
            if (process != null && process.getEndTime() == null) {
                unfinishedPids.add(process.getId());
            }
        }
        Map<String, ActiveTaskSummary> activeTasks = loadActiveTasksByProcess(unfinishedPids);
        Map<String, String> statusCache = new HashMap<>();
        List<CcProcessItem> items = new ArrayList<>(pageRows.size());
        for (Comment comment : pageRows) {
            HistoricProcessInstance process = processes.get(comment.getProcessInstanceId());
            if (process == null) {
                continue;
            }
            Map<String, Object> processVars = safeMap(process.getProcessVariables());
            ActiveTaskSummary active = activeTasks.getOrDefault(process.getId(), ActiveTaskSummary.EMPTY);
            items.add(new CcProcessItem(
                    process.getId(),
                    process.getProcessDefinitionId(),
                    process.getProcessDefinitionKey(),
                    firstNonBlank(process.getProcessDefinitionName(), process.getProcessDefinitionKey()),
                    process.getProcessDefinitionVersion(),
                    process.getBusinessKey(),
                    asString(processVars.get(WorkflowConstants.VAR_FORM_KEY)),
                    firstNonBlank(process.getStartUserId(),
                            asString(processVars.get(WorkflowConstants.VAR_INITIATOR_USER_ID))),
                    asString(processVars.get(WorkflowConstants.VAR_INITIATOR_NAME)),
                    resolveProcessStatus(process, statusCache),
                    process.getEndTime() != null,
                    process.getDeleteReason(),
                    toInstant(process.getStartTime()),
                    toInstant(process.getEndTime()),
                    process.getDurationInMillis(),
                    active.taskIds(),
                    active.taskNames(),
                    comment.getUserId(),
                    comment.getFullMessage(),
                    toInstant(comment.getTime())));
        }
        return PageResult.of(total, safePage, safeSize, items);
    }

    // ---------------------------------------------------------------------
    // 查询辅助
    // ---------------------------------------------------------------------

    private String currentOperator() {
        Long operatorId = operatorProvider.currentUserId();
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未获取到有效的当前登录用户");
        }
        return Long.toString(operatorId);
    }

    private Map<String, Task> loadTasksWithVariables(Collection<String> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Map.of();
        }
        List<Task> rows = taskService.createTaskQuery()
                .taskIds(taskIds)
                .includeTaskLocalVariables()
                .includeProcessVariables()
                .includeIdentityLinks()
                .list();
        Map<String, Task> result = new LinkedHashMap<>();
        if (rows != null) {
            for (Task row : rows) {
                if (row != null && row.getId() != null) {
                    result.putIfAbsent(row.getId(), row);
                }
            }
        }
        return result;
    }

    private Map<String, HistoricProcessInstance> loadHistoricProcesses(Collection<String> pids,
            boolean includeVariables) {
        Map<String, HistoricProcessInstance> result = new LinkedHashMap<>();
        if (pids == null || pids.isEmpty()) {
            return result;
        }
        for (List<String> chunk : partition(pids)) {
            HistoricProcessInstanceQuery query = historyService.createHistoricProcessInstanceQuery()
                    .processInstanceIds(new LinkedHashSet<>(chunk));
            if (includeVariables) {
                query.includeProcessVariables();
            }
            List<HistoricProcessInstance> rows = query.list();
            if (rows == null) {
                continue;
            }
            for (HistoricProcessInstance row : rows) {
                if (row != null && row.getId() != null) {
                    result.putIfAbsent(row.getId(), row);
                }
            }
        }
        return result;
    }

    private Map<String, ActiveTaskSummary> loadActiveTasksByProcess(Collection<String> processInstanceIds) {
        Map<String, ActiveTaskSummary> result = new LinkedHashMap<>();
        if (processInstanceIds == null || processInstanceIds.isEmpty()) {
            return result;
        }
        List<String> pids = new ArrayList<>(processInstanceIds);
        for (List<String> chunk : partition(pids)) {
            TaskQuery query = taskService.createTaskQuery();
            if (chunk.size() == 1) {
                query.processInstanceId(chunk.get(0));
            } else {
                query.processInstanceIdIn(chunk);
            }
            query.orderByTaskCreateTime().asc().orderByTaskId().asc();
            List<Task> rows = query.list();
            if (rows == null) {
                continue;
            }
            Map<String, List<Task>> grouped = new LinkedHashMap<>();
            for (Task row : rows) {
                if (row == null || row.getProcessInstanceId() == null) {
                    continue;
                }
                grouped.computeIfAbsent(row.getProcessInstanceId(), key -> new ArrayList<>()).add(row);
            }
            for (Map.Entry<String, List<Task>> entry : grouped.entrySet()) {
                List<String> ids = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (Task task : entry.getValue()) {
                    ids.add(task.getId());
                    names.add(task.getName());
                }
                result.put(entry.getKey(), new ActiveTaskSummary(List.copyOf(ids), List.copyOf(names)));
            }
        }
        return result;
    }

    private Set<String> unfinishedIds(List<HistoricProcessInstance> rows) {
        Set<String> pids = new LinkedHashSet<>();
        if (rows == null) {
            return pids;
        }
        for (HistoricProcessInstance row : rows) {
            if (row != null && row.getId() != null && row.getEndTime() == null) {
                pids.add(row.getId());
            }
        }
        return pids;
    }

    private String resolveProcessStatus(HistoricProcessInstance process, Map<String, String> cache) {
        if (process.getEndTime() == null) {
            return STATUS_RUNNING;
        }
        String pid = process.getId();
        if (pid != null) {
            String cached = cache.get(pid);
            if (cached != null) {
                return cached;
            }
        }
        String status = computeFinishedStatus(process);
        if (pid != null) {
            cache.put(pid, status);
        }
        return status;
    }

    private String computeFinishedStatus(HistoricProcessInstance process) {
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

    private List<List<String>> partition(Collection<String> values) {
        List<String> list = new ArrayList<>(new LinkedHashSet<>(values));
        List<List<String>> chunks = new ArrayList<>();
        for (int index = 0; index < list.size(); index += IN_CHUNK_SIZE) {
            chunks.add(list.subList(index, Math.min(index + IN_CHUNK_SIZE, list.size())));
        }
        return chunks;
    }

    private int compareCommentDesc(Comment left, Comment right) {
        Date leftTime = left.getTime();
        Date rightTime = right.getTime();
        if (leftTime != null && rightTime != null) {
            int compared = rightTime.compareTo(leftTime);
            if (compared != 0) {
                return compared;
            }
        } else if (leftTime != null) {
            return -1;
        } else if (rightTime != null) {
            return 1;
        }
        String leftId = left.getId() == null ? "" : left.getId();
        String rightId = right.getId() == null ? "" : right.getId();
        return rightId.compareTo(leftId);
    }

    private Map<String, Object> safeMap(Map<String, Object> map) {
        return map == null ? Map.of() : map;
    }

    private List<String> parseCsv(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof Collection<?> collection) {
            List<String> values = new ArrayList<>();
            for (Object item : collection) {
                if (item != null && !item.toString().isBlank()) {
                    values.add(item.toString().trim());
                }
            }
            return List.copyOf(values);
        }
        String text = raw.toString().trim();
        if (text.isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (String part : text.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                values.add(trimmed);
            }
        }
        return List.copyOf(values);
    }

    private String asString(Object raw) {
        return raw == null ? null : raw.toString();
    }

    private int asInt(Object raw) {
        if (raw instanceof Number number) {
            return number.intValue();
        }
        if (raw == null) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.toString().trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private Instant toInstant(Date date) {
        return date == null ? null : date.toInstant();
    }

    private boolean containsIgnoreCase(String text, String part) {
        if (text == null) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT));
    }

    private String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first;
        }
        return second != null && !second.isBlank() ? second : null;
    }

    private String requireText(String value, int maxLength, String blankMessage, String tooLongMessage) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, blankMessage);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private String optionalText(String value, int maxLength, String tooLongMessage) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private long normalizePage(int page) {
        return page < 1 ? 1L : page;
    }

    private long normalizeSize(int size) {
        if (size < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private record ActiveTaskSummary(List<String> taskIds, List<String> taskNames) {
        private static final ActiveTaskSummary EMPTY = new ActiveTaskSummary(List.of(), List.of());
    }
}