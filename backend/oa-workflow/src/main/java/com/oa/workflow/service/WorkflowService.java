package com.oa.workflow.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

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
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ChangeActivityStateBuilder;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.task.Comment;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 统一工作流运行期服务：启动、同意、驳回、撤回、转办、加签、催办、委派。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>所有命令先由 {@link WorkflowCommandGuard} 加短时互斥锁：任务级命令先拿任务锁，再按任务所属流程实例加实例锁
 *       （与撤回/抄送共用同一把实例锁，最多等待 {@value #INSTANCE_LOCK_WAIT_MILLIS}ms），拿到实例锁后重新读取最新任务，
 *       使同一流程实例内的审批、驳回、转办、加签、委派、催办、撤回与抄送串行执行，避免并行会签或撤回并发触发
 *       Flowable 乐观锁/数据库死锁；命令事务使用 READ_COMMITTED，保证等待锁后能读到前一个命令已提交的最新流程状态。
 *       成功结果在事务提交后写入幂等存储，重复请求直接重放首次结果。</li>
 *   <li>所有命令在事务内执行，Flowable 乐观锁异常与并发锁/死锁类数据库异常统一映射为 409 冲突，避免向客户端暴露 500。</li>
 *   <li>Flowable 线程级认证用户设置为当前 OA 用户 ID，使历史流程发起人、评论作者等归属正确。</li>
 *   <li>启动流程时写入标准变量：{@code initiatorUserId}、{@code initiatorName}、{@code initiatorDeptId}、
 *       {@code initiatorRoles}、{@code businessKey}、{@code formKey}（可选）；业务变量（金额、天数、角色标识等）
 *       由调用方通过 variables 传入，不允许覆盖系统保留变量。</li>
 *   <li>委派使用 Flowable 原生 {@code delegateTask}/{@code resolveTask} 语义：被委派人同意即退回原办理人确认，
 *       原办理人再同意才完成任务；被委派人也可直接驳回。</li>
 *   <li>加签采用任务级共同签人门槛：参与人列表与已同意列表保存在任务局部变量，加签人通过任务身份链接
 *       {@code addSign} 记录并作为任务参与人；只有全部参与人都同意后才完成 Flowable 任务。所有审批必须经
 *       {@link WorkflowService}，以触发该门槛。</li>
 *   <li>催办在 Flowable 评论中记录 {@code urge} 并累加任务局部变量 {@code wfUrgeCount}，同一操作人 60 秒内重复
 *       催办幂等重放；审批动作在事务提交后发布 {@code WorkflowNotificationEvent}（Task6.5），由 {@code oa-boot}
 *       SSE 通知监听器实时投递，持久化消息中心留给后续 Task7.1，本任务不引入消息表。</li>
 * </ul>
 */
@Service
public class WorkflowService {

    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_PROCESS_KEY_LENGTH = 64;
    public static final int MAX_BUSINESS_KEY_LENGTH = 128;
    public static final int MAX_BUSINESS_TYPE_LENGTH = 64;
    public static final int MAX_FORM_KEY_LENGTH = 128;
    public static final int MAX_COMMENT_LENGTH = 1000;
    public static final int MAX_MESSAGE_LENGTH = 500;
    public static final int MAX_REQUEST_ID_LENGTH = 64;
    public static final int MAX_VARIABLES = 50;
    public static final int MAX_VARIABLE_KEY_LENGTH = 64;
    public static final int MAX_STRING_VARIABLE_LENGTH = 2000;
    public static final int MAX_LIST_VARIABLE_ITEMS = 20;
    public static final int MAX_LIST_ITEM_LENGTH = 128;
    public static final int MAX_ADD_SIGN_USERS = 20;
    public static final int MAX_CC_USERS = 20;

    public static final Duration LOCK_TTL = Duration.ofSeconds(15);
    public static final Duration IDEMPOTENCY_TTL = Duration.ofMinutes(10);
    public static final Duration URGE_COOLDOWN = Duration.ofSeconds(60);
    private static final long INSTANCE_LOCK_WAIT_MILLIS = 2_000L;
    private static final long INSTANCE_LOCK_RETRY_MILLIS = 20L;

    private static final Logger log = LoggerFactory.getLogger(WorkflowService.class);

    private static final Pattern VARIABLE_NAME_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");
    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]+$");

    private static final Set<String> RESERVED_VARIABLES = Set.of(
            WorkflowConstants.VAR_INITIATOR_USER_ID,
            WorkflowConstants.VAR_INITIATOR_NAME,
            WorkflowConstants.VAR_INITIATOR_DEPT_ID,
            WorkflowConstants.VAR_INITIATOR_ROLES,
            WorkflowConstants.VAR_FORM_KEY,
            WorkflowConstants.VAR_BUSINESS_KEY,
            WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS,
            WorkflowConstants.VAR_ADD_SIGN_APPROVED,
            WorkflowConstants.VAR_URGE_COUNT);

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final WorkflowOperatorProvider operatorProvider;
    private final WorkflowUserDirectory userDirectory;
    private final WorkflowCommandGuard commandGuard;
    private final WorkflowTrackingService trackingService;
    private final ApplicationEventPublisher eventPublisher;

    public WorkflowService(
            RepositoryService repositoryService,
            RuntimeService runtimeService,
            TaskService taskService,
            HistoryService historyService,
            WorkflowOperatorProvider operatorProvider,
            WorkflowUserDirectory userDirectory,
            WorkflowCommandGuard commandGuard,
            WorkflowTrackingService trackingService,
            ApplicationEventPublisher eventPublisher) {
        this.repositoryService = repositoryService;
        this.runtimeService = runtimeService;
        this.taskService = taskService;
        this.historyService = historyService;
        this.operatorProvider = operatorProvider;
        this.userDirectory = userDirectory;
        this.commandGuard = commandGuard;
        this.trackingService = trackingService;
        this.eventPublisher = eventPublisher;
    }

    // ---------------------------------------------------------------------
    // 启动
    // ---------------------------------------------------------------------

    /**
     * 路线图约定的三参启动重载：{@code startProcess(businessKey, formKey, variables)}。
     *
     * <p>Task4.5 业务绑定表落地后，流程定义 key 与表单 key 分离解析：优先复用该业务单据
     * 最近一次同表单绑定记录的流程定义 key；首次发起且尚无绑定时（表单定义映射表在 Task5.1 落地前）
     * 回退把 {@code formKey} 作为流程定义 key，业务类型回退为流程定义 key。推荐使用显式传入
     * {@code processDefinitionKey} 的重载或 HTTP 接口。</p>
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult startProcess(String businessKey, String formKey, Map<String, Object> variables) {
        String safeBusinessKey = requireText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识 businessKey 不能为空", "业务标识 businessKey 长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);
        String safeFormKey = requireText(formKey, MAX_FORM_KEY_LENGTH,
                "formKey 不能为空", "formKey 长度不能超过 " + MAX_FORM_KEY_LENGTH);
        String processKey = trackingService.findLatestBindingByBusinessAndForm(safeBusinessKey, safeFormKey)
                .map(WorkflowBusinessBinding::getProcessDefinitionKey)
                .filter(key -> key != null && !key.isBlank())
                .orElse(safeFormKey);
        return startProcessInternal(processKey, safeBusinessKey, safeFormKey, null, variables, null);
    }

    /**
     * 启动流程实例（显式流程定义 key，业务类型默认回退 formKey 或流程定义 key）。
     *
     * @param processDefinitionKey 流程定义 key
     * @param businessKey          业务标识（必填，运行中唯一）
     * @param formKey              表单标识（可选，写入流程变量 formKey）
     * @param variables            业务变量（金额、天数、角色标识等，禁止覆盖系统保留变量）
     * @param requestId            调用方幂等键（可选，对应 HTTP 头 Idempotency-Key）
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult startProcess(String processDefinitionKey, String businessKey, String formKey,
            Map<String, Object> variables, String requestId) {
        return startProcessInternal(processDefinitionKey, businessKey, formKey, null, variables, requestId);
    }

    /**
     * 启动流程实例（显式流程定义 key 与业务类型）。
     *
     * @param processDefinitionKey 流程定义 key
     * @param businessKey          业务标识（必填，运行中唯一）
     * @param formKey              表单标识（可选，写入流程变量 formKey）
     * @param businessType         业务类型（可选，写入业务绑定；为空时回退 formKey 或流程定义 key）
     * @param variables            业务变量（金额、天数、角色标识等，禁止覆盖系统保留变量）
     * @param requestId            调用方幂等键（可选，对应 HTTP 头 Idempotency-Key）
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult startProcess(String processDefinitionKey, String businessKey, String formKey,
            String businessType, Map<String, Object> variables, String requestId) {
        return startProcessInternal(processDefinitionKey, businessKey, formKey, businessType, variables, requestId);
    }

    private WorkflowCommandResult startProcessInternal(String processDefinitionKey, String businessKey, String formKey,
            String businessType, Map<String, Object> variables, String requestId) {
        long operatorId = requireOperatorId();
        String operator = Long.toString(operatorId);
        String safeProcessKey = requireText(processDefinitionKey, MAX_PROCESS_KEY_LENGTH,
                "流程定义 key 不能为空", "流程定义 key 长度不能超过 " + MAX_PROCESS_KEY_LENGTH);
        String safeBusinessKey = requireText(businessKey, MAX_BUSINESS_KEY_LENGTH,
                "业务标识 businessKey 不能为空", "业务标识 businessKey 长度不能超过 " + MAX_BUSINESS_KEY_LENGTH);
        String safeFormKey = optionalText(formKey, MAX_FORM_KEY_LENGTH,
                "表单标识 formKey 长度不能超过 " + MAX_FORM_KEY_LENGTH);
        String safeBusinessType = optionalText(businessType, MAX_BUSINESS_TYPE_LENGTH,
                "业务类型 businessType 长度不能超过 " + MAX_BUSINESS_TYPE_LENGTH);
        String fallbackBusinessType = safeFormKey != null && safeFormKey.length() <= MAX_BUSINESS_TYPE_LENGTH
                ? safeFormKey : safeProcessKey;
        String effectiveBusinessType = safeBusinessType != null ? safeBusinessType : fallbackBusinessType;
        String safeRequestId = normalizeRequestId(requestId);
        Map<String, Object> callerVariables = validateVariables(variables);
        WorkflowUserProfile profile = userDirectory.findActiveUser(operatorId)
                .orElseThrow(() -> new BusinessException(ResultCode.UNAUTHORIZED, "当前用户不存在或已停用"));

        String lockKey = "start:" + safeBusinessKey;
        return executeLocked(lockKey, operator, ResultCode.BAD_REQUEST,
                "流程启动失败，请检查流程定义与流程变量", () -> {
                    String actionScope = "start:" + safeProcessKey + ":" + safeBusinessKey;
                    String idKey = idempotencyKey(actionScope, operator, "start", safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        WorkflowCommandResult stored = fromReplay(replay.get());
                        String replayPid = stored.processInstanceId();
                        if (replayPid != null && isProcessRunning(replayPid)) {
                            return replayStart(stored, activeTaskIds(replayPid));
                        }
                        // 上次启动的实例已结束：不重放旧结果，允许同一业务单据重新发起
                    }

                    if (runtimeService.createProcessInstanceQuery()
                            .processInstanceBusinessKey(safeBusinessKey).count() > 0) {
                        throw new BusinessException(ResultCode.CONFLICT,
                                "业务单据已存在运行中的流程实例: " + safeBusinessKey);
                    }
                    ProcessDefinition definition = findLatestDefinition(safeProcessKey);
                    if (definition == null) {
                        throw new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: " + safeProcessKey);
                    }
                    if (definition.isSuspended()) {
                        throw new BusinessException(ResultCode.CONFLICT,
                                "流程定义已挂起，无法启动: " + safeProcessKey);
                    }

                    Map<String, Object> vars = new LinkedHashMap<>(callerVariables);
                    vars.put(WorkflowConstants.VAR_INITIATOR_USER_ID, operator);
                    vars.put(WorkflowConstants.VAR_INITIATOR_NAME, displayName(profile));
                    if (profile.deptId() != null) {
                        vars.put(WorkflowConstants.VAR_INITIATOR_DEPT_ID, profile.deptId());
                    }
                    vars.put(WorkflowConstants.VAR_INITIATOR_ROLES, String.join(",", profile.roleCodes()));
                    vars.put(WorkflowConstants.VAR_BUSINESS_KEY, safeBusinessKey);
                    if (safeFormKey != null) {
                        vars.put(WorkflowConstants.VAR_FORM_KEY, safeFormKey);
                    }

                    ProcessInstance instance = runtimeService.startProcessInstanceById(
                            definition.getId(), safeBusinessKey, vars);
                    String pid = instance.getId();
                    Instant now = Instant.now();
                    boolean ended = !isProcessRunning(pid);
                    List<Task> activeTasks = ended ? List.of() : listActiveTasks(pid);
                    List<String> active = taskIds(activeTasks);
                    String status = ended ? WorkflowConstants.STATUS_COMPLETED : WorkflowConstants.STATUS_RUNNING;
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "START", pid, definition.getId(), definition.getKey(), safeBusinessKey,
                            null, null, null, operator, null, null,
                            status, null, active, List.of(),
                            ended, 0, false, now);
                    String initiatorName = displayName(profile);
                    ProcessMeta meta = new ProcessMeta(definition.getId(), definition.getKey(), safeBusinessKey);
                    trackingService.recordStart(new WorkflowTrackingService.StartBindingCommand(
                            safeBusinessKey, effectiveBusinessType, safeFormKey,
                            definition.getId(), definition.getKey(), pid, status,
                            operatorId, initiatorName, profile.deptId(), vars,
                            now, ended ? now : null));
                    if (ended) {
                        publishProcessEnded(meta, pid, WorkflowConstants.STATUS_COMPLETED, "START", operatorId, now);
                    } else {
                        publishTaskNotifications(pid, meta, activeTasks, operatorId, initiatorName,
                                WorkflowNotificationType.TASK_CREATED, now);
                    }
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 同意
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult approve(String taskId, String comment) {
        return approveInternal(taskId, comment, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult approve(String taskId, String comment, String requestId) {
        return approveInternal(taskId, comment, requestId);
    }

    private WorkflowCommandResult approveInternal(String taskId, String comment, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        String safeComment = optionalText(comment, MAX_COMMENT_LENGTH,
                "审批意见长度不能超过 " + MAX_COMMENT_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "审批操作失败，请刷新后重试", activeTask -> {
                    String idKey = idempotencyKey("approve:" + safeTaskId, operator, "approve", safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);

                    if (DelegationState.PENDING.equals(task.getDelegationState())) {
                        if (!operator.equals(task.getAssignee())) {
                            throw new BusinessException(ResultCode.FORBIDDEN, "任务已委派给其他用户，等待被委派人处理");
                        }
                        return resolveDelegatedTask(task, operator, safeComment, idKey);
                    }

                    List<String> participants = parseCsv(
                            taskService.getVariableLocal(safeTaskId, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS));
                    if (!participants.isEmpty()) {
                        return approveAddSignTask(task, operator, safeComment, participants, idKey);
                    }

                    if (task.getAssignee() == null || !operator.equals(task.getAssignee())) {
                        throw new BusinessException(ResultCode.FORBIDDEN, "无权处理该任务");
                    }
                    Instant now = Instant.now();
                    Comment flowableComment = taskService.addComment(safeTaskId, task.getProcessInstanceId(),
                            WorkflowConstants.COMMENT_APPROVE, defaultComment(safeComment, "同意"));
                    taskService.complete(safeTaskId);
                    return completeApprovedResult(task, operator, safeComment, commentId(flowableComment), idKey, now);
                });
    }

    private WorkflowCommandResult resolveDelegatedTask(Task task, String operator, String comment, String idKey) {
        String taskId = task.getId();
        String pid = task.getProcessInstanceId();
        String owner = task.getOwner();
        if (owner == null || owner.isBlank()) {
            throw new BusinessException(ResultCode.CONFLICT, "委派任务缺少原办理人，无法退回");
        }
        String effectiveComment = defaultComment(comment, "委派处理完成，退回原办理人确认");
        Instant now = Instant.now();
        Comment flowableComment = taskService.addComment(taskId, pid, WorkflowConstants.COMMENT_APPROVE,
                effectiveComment);
        taskService.resolveTask(taskId);
        Task resolved = findActiveTask(taskId);
        if (resolved == null) {
            throw new BusinessException(ResultCode.CONFLICT, "委派任务退回失败，请刷新后重试");
        }
        String assignee = resolved.getAssignee() == null ? owner : resolved.getAssignee();
        ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
        WorkflowCommandResult result = new WorkflowCommandResult(
                "APPROVE", pid, meta.processDefinitionId(), meta.processDefinitionKey(), meta.businessKey(),
                taskId, task.getTaskDefinitionKey(), null, operator, assignee, owner,
                "DELEGATE_RESOLVED", comment, activeTaskIds(pid), List.of(),
                false, 0, false, now);
        recordAction(meta, pid, taskId, task.getName(), task.getTaskDefinitionKey(),
                WorkflowConstants.ACTION_APPROVE, "DELEGATE_RESOLVED", operator, null, null,
                commentId(flowableComment), effectiveComment, now);
        Long actorId = parseOperatorId(operator);
        Long ownerId = parseLongSafely(owner);
        if (ownerId != null && !ownerId.equals(actorId)) {
            publishNotification(meta, pid, taskId, task.getName(), actorId, resolveDisplayName(operator),
                    List.of(ownerId), WorkflowNotificationType.TASK_DELEGATION_RETURNED,
                    effectiveComment, null, now);
        }
        saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
        return result;
    }

    private WorkflowCommandResult approveAddSignTask(Task task, String operator, String comment,
            List<String> participants, String idKey) {
        String taskId = task.getId();
        String pid = task.getProcessInstanceId();
        if (!participants.contains(operator)) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权处理该任务");
        }
        List<String> approved = parseCsv(
                taskService.getVariableLocal(taskId, WorkflowConstants.VAR_ADD_SIGN_APPROVED));
        if (approved.contains(operator)) {
            List<String> pending = pendingUsers(participants, approved);
            return buildSignPendingResult(task, operator, comment, pending, true, Instant.now());
        }

        Instant now = Instant.now();
        String effectiveComment = defaultComment(comment, "同意");
        Comment flowableComment = taskService.addComment(taskId, pid, WorkflowConstants.COMMENT_APPROVE,
                effectiveComment);
        List<String> updatedApproved = new ArrayList<>(approved);
        updatedApproved.add(operator);
        taskService.setVariableLocal(taskId, WorkflowConstants.VAR_ADD_SIGN_APPROVED, csv(updatedApproved));
        List<String> pending = pendingUsers(participants, updatedApproved);
        if (!pending.isEmpty()) {
            WorkflowCommandResult result = buildSignPendingResult(task, operator, comment, pending, false, now);
            ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
            recordAction(meta, pid, taskId, task.getName(), task.getTaskDefinitionKey(),
                    WorkflowConstants.ACTION_APPROVE, "SIGN_PENDING", operator, null, null,
                    commentId(flowableComment), effectiveComment, now);
            saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
            return result;
        }

        taskService.complete(taskId);
        return completeApprovedResult(task, operator, comment, commentId(flowableComment), idKey, now);
    }

    private WorkflowCommandResult buildSignPendingResult(Task task, String operator, String comment,
            List<String> pending, boolean replayFlag, Instant now) {
        String pid = task.getProcessInstanceId();
        ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
        return new WorkflowCommandResult(
                "APPROVE", pid, meta.processDefinitionId(), meta.processDefinitionKey(), meta.businessKey(),
                task.getId(), task.getTaskDefinitionKey(), null, operator, task.getAssignee(), task.getOwner(),
                "SIGN_PENDING", comment, activeTaskIds(pid), pending,
                false, 0, replayFlag, now);
    }

    private WorkflowCommandResult completeApprovedResult(Task task, String operator, String comment,
            String commentId, String idKey, Instant now) {
        String pid = task.getProcessInstanceId();
        ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
        boolean ended = !isProcessRunning(pid);
        List<Task> activeTasks = ended ? List.of() : listActiveTasks(pid);
        List<String> active = taskIds(activeTasks);
        String status = ended ? WorkflowConstants.STATUS_COMPLETED : "APPROVED";
        WorkflowCommandResult result = new WorkflowCommandResult(
                "APPROVE", pid, meta.processDefinitionId(), meta.processDefinitionKey(), meta.businessKey(),
                task.getId(), task.getTaskDefinitionKey(), null, operator, operator, null,
                status, comment, active, List.of(),
                ended, 0, false, now);
        recordAction(meta, pid, task.getId(), task.getName(), task.getTaskDefinitionKey(),
                WorkflowConstants.ACTION_APPROVE, status, operator, null, null,
                commentId, defaultComment(comment, "同意"), now);
        if (ended) {
            trackingService.updateProcessStatus(pid, WorkflowConstants.STATUS_COMPLETED, now);
            publishProcessEnded(meta, pid, WorkflowConstants.STATUS_COMPLETED, "APPROVE",
                    parseOperatorId(operator), now);
        } else {
            List<Task> createdTasks = tasksCreatedSince(activeTasks, now, task.getId());
            publishTaskNotifications(pid, meta, createdTasks, parseOperatorId(operator),
                    resolveDisplayName(operator), WorkflowNotificationType.TASK_CREATED, now);
        }
        saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
        return result;
    }

    // ---------------------------------------------------------------------
    // 驳回
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult reject(String taskId, String targetNode, String comment) {
        return rejectInternal(taskId, targetNode, comment, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult reject(String taskId, String targetNode, String comment, String requestId) {
        return rejectInternal(taskId, targetNode, comment, requestId);
    }

    private WorkflowCommandResult rejectInternal(String taskId, String targetNode, String comment, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        String safeTargetNode = optionalText(targetNode, MAX_ID_LENGTH,
                "驳回目标节点长度不能超过 " + MAX_ID_LENGTH);
        String safeComment = optionalText(comment, MAX_COMMENT_LENGTH,
                "驳回意见长度不能超过 " + MAX_COMMENT_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "驳回操作失败，请刷新后重试", activeTask -> {
                    String natural = safeTargetNode == null ? "-" : safeTargetNode;
                    String idKey = idempotencyKey("reject:" + safeTaskId, operator, natural, safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);
                    ensureCanAct(task, operator);

                    if (safeTargetNode != null && safeTargetNode.equals(task.getTaskDefinitionKey())) {
                        throw new BusinessException(ResultCode.BAD_REQUEST, "驳回目标节点不能是当前节点");
                    }
                    if (safeTargetNode != null) {
                        validateRejectTarget(task, safeTargetNode);
                    }

                    String pid = task.getProcessInstanceId();
                    ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
                    String flowableComment = defaultComment(safeComment, "驳回");
                    Instant now = Instant.now();
                    Comment rejectComment = taskService.addComment(safeTaskId, pid,
                            WorkflowConstants.COMMENT_REJECT, flowableComment);

                    if (safeTargetNode == null) {
                        runtimeService.deleteProcessInstance(pid, "驳回: " + flowableComment);
                        WorkflowCommandResult result = new WorkflowCommandResult(
                                "REJECT", pid, meta.processDefinitionId(), meta.processDefinitionKey(),
                                meta.businessKey(), safeTaskId, task.getTaskDefinitionKey(), null,
                                operator, operator, null, "REJECTED", safeComment,
                                List.of(), List.of(), true, 0, false, now);
                        recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                                WorkflowConstants.ACTION_REJECT, "REJECTED", operator, null, null,
                                commentId(rejectComment), flowableComment, now);
                        trackingService.updateProcessStatus(pid, WorkflowConstants.STATUS_REJECTED, now);
                        publishProcessEnded(meta, pid, WorkflowConstants.STATUS_REJECTED, "REJECT",
                                parseOperatorId(operator), now);
                        saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                        return result;
                    }

                    ChangeActivityStateBuilder builder = runtimeService.createChangeActivityStateBuilder()
                            .processInstanceId(pid)
                            .moveActivityIdTo(task.getTaskDefinitionKey(), safeTargetNode);
                    builder.changeState();
                    boolean ended = !isProcessRunning(pid);
                    List<Task> activeTasks = ended ? List.of() : listActiveTasks(pid);
                    List<String> active = taskIds(activeTasks);
                    String status = ended ? WorkflowConstants.STATUS_REJECTED : "REJECTED_TO_NODE";
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "REJECT", pid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), safeTaskId, task.getTaskDefinitionKey(), safeTargetNode,
                            operator, operator, null, status,
                            safeComment, active, List.of(), ended, 0, false, now);
                    recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                            WorkflowConstants.ACTION_REJECT, status, operator, null, safeTargetNode,
                            commentId(rejectComment), flowableComment, now);
                    if (ended) {
                        trackingService.updateProcessStatus(pid, WorkflowConstants.STATUS_REJECTED, now);
                        publishProcessEnded(meta, pid, WorkflowConstants.STATUS_REJECTED, "REJECT",
                                parseOperatorId(operator), now);
                    } else {
                        List<Task> returnedTasks = tasksCreatedSince(activeTasks, now, safeTaskId);
                        publishTaskNotifications(pid, meta, returnedTasks, parseOperatorId(operator),
                                resolveDisplayName(operator), WorkflowNotificationType.TASK_RETURNED, now);
                    }
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 撤回
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult withdraw(String processInstanceId) {
        return withdrawInternal(processInstanceId, null, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult withdraw(String processInstanceId, String reason, String requestId) {
        return withdrawInternal(processInstanceId, reason, requestId);
    }

    private WorkflowCommandResult withdrawInternal(String processInstanceId, String reason, String requestId) {
        String operator = requireOperator();
        String safePid = requireText(processInstanceId, MAX_ID_LENGTH,
                "流程实例 ID 不能为空", "流程实例 ID 长度不能超过 " + MAX_ID_LENGTH);
        String safeReason = optionalText(reason, MAX_MESSAGE_LENGTH,
                "撤回原因长度不能超过 " + MAX_MESSAGE_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeLocked("instance:" + safePid, operator, ResultCode.CONFLICT,
                "撤回流程失败，请刷新后重试", () -> {
                    String idKey = idempotencyKey("withdraw:" + safePid, operator, "withdraw", safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }

                    ProcessInstance instance = runtimeService.createProcessInstanceQuery()
                            .processInstanceId(safePid).singleResult();
                    HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                            .processInstanceId(safePid).singleResult();
                    if (instance == null && historic == null) {
                        throw new BusinessException(ResultCode.NOT_FOUND, "流程实例不存在: " + safePid);
                    }

                    // 先校验发起人权限再看流程是否已结束，避免非发起人通过状态差异探测流程/重放他人结果
                    String starter = instance == null ? null : instance.getStartUserId();
                    if ((starter == null || starter.isBlank()) && historic != null) {
                        starter = historic.getStartUserId();
                    }
                    if ((starter == null || starter.isBlank()) && instance != null) {
                        Object variable = runtimeService.getVariable(safePid, WorkflowConstants.VAR_INITIATOR_USER_ID);
                        starter = variable == null ? null : String.valueOf(variable);
                    }
                    if (!operator.equals(starter)) {
                        throw new BusinessException(ResultCode.FORBIDDEN, "只有流程发起人可以撤回");
                    }
                    if (instance == null) {
                        throw new BusinessException(ResultCode.CONFLICT, "流程实例已结束，无法撤回");
                    }

                    List<Task> activeTasks = listActiveTasks(safePid);
                    if (activeTasks.isEmpty()) {
                        throw new BusinessException(ResultCode.CONFLICT, "流程实例当前没有可撤回的任务");
                    }
                    Task firstTask = activeTasks.get(0);
                    String flowableReason = defaultComment(safeReason, "发起人撤回");
                    Instant now = Instant.now();
                    Comment withdrawComment = taskService.addComment(firstTask.getId(), safePid,
                            WorkflowConstants.COMMENT_WITHDRAW, flowableReason);
                    runtimeService.deleteProcessInstance(safePid, flowableReason);
                    ProcessMeta meta = loadProcessMeta(safePid, firstTask.getProcessDefinitionId());
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "WITHDRAW", safePid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), null, null, null, operator, null, null,
                            "WITHDRAWN", safeReason, List.of(), List.of(), true, 0, false, now);
                    recordAction(meta, safePid, firstTask.getId(), firstTask.getName(),
                            firstTask.getTaskDefinitionKey(), WorkflowConstants.ACTION_WITHDRAW, "WITHDRAWN",
                            operator, null, null, commentId(withdrawComment), flowableReason, now);
                    trackingService.updateProcessStatus(safePid, WorkflowConstants.STATUS_WITHDRAWN, now);
                    publishProcessEnded(meta, safePid, WorkflowConstants.STATUS_WITHDRAWN, "WITHDRAW",
                            parseOperatorId(operator), now);
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 转办
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult transfer(String taskId, Long targetUser) {
        return transferInternal(taskId, targetUser, null, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult transfer(String taskId, Long targetUser, String comment, String requestId) {
        return transferInternal(taskId, targetUser, comment, requestId);
    }

    private WorkflowCommandResult transferInternal(String taskId, Long targetUser, String comment, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        String target = requireActiveTargetUser(targetUser, "转办");
        String safeComment = optionalText(comment, MAX_COMMENT_LENGTH,
                "转办说明长度不能超过 " + MAX_COMMENT_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "转办操作失败，请刷新后重试", activeTask -> {
                    String idKey = idempotencyKey("transfer:" + safeTaskId, operator, target, safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);
                    ensureNotDelegated(task, "转办");
                    ensureCurrentAssignee(task, operator, "转办");
                    if (hasPendingAddSign(task)) {
                        throw new BusinessException(ResultCode.CONFLICT, "存在待处理加签，不能转办");
                    }
                    if (target.equals(task.getAssignee())) {
                        throw new BusinessException(ResultCode.BAD_REQUEST, "目标用户不能是当前办理人");
                    }

                    String pid = task.getProcessInstanceId();
                    String flowableComment = defaultComment(safeComment, "转办给用户 " + target);
                    Instant now = Instant.now();
                    Comment transferComment = taskService.addComment(safeTaskId, pid,
                            WorkflowConstants.COMMENT_TRANSFER, flowableComment);
                    taskService.setAssignee(safeTaskId, target);
                    Task updated = findActiveTask(safeTaskId);
                    if (updated == null || !target.equals(updated.getAssignee())) {
                        throw new BusinessException(ResultCode.CONFLICT, "转办未生效，请刷新后重试");
                    }
                    ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "TRANSFER", pid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), safeTaskId, task.getTaskDefinitionKey(), null,
                            operator, target, updated.getOwner(), "TRANSFERRED", safeComment,
                            activeTaskIds(pid), List.of(), false, 0, false, now);
                    recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                            WorkflowConstants.ACTION_TRANSFER, "TRANSFERRED", operator, target, null,
                            commentId(transferComment), flowableComment, now);
                    publishNotification(meta, pid, safeTaskId, task.getName(), parseOperatorId(operator),
                            resolveDisplayName(operator), List.of(Long.valueOf(target)),
                            WorkflowNotificationType.TASK_TRANSFERRED, safeComment, null, now);
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 加签
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult addSign(String taskId, List<Long> users) {
        return addSignInternal(taskId, users, null, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult addSign(String taskId, List<Long> users, String comment, String requestId) {
        return addSignInternal(taskId, users, comment, requestId);
    }

    private WorkflowCommandResult addSignInternal(String taskId, List<Long> users, String comment, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        List<String> newUsers = requireAddSignUsers(users, operator);
        String safeComment = optionalText(comment, MAX_COMMENT_LENGTH,
                "加签说明长度不能超过 " + MAX_COMMENT_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);
        List<String> sortedUsers = newUsers.stream().sorted().toList();

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "加签操作失败，请刷新后重试", activeTask -> {
                    String natural = String.join(",", sortedUsers);
                    String idKey = idempotencyKey("addSign:" + safeTaskId, operator, natural, safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);
                    ensureNotDelegated(task, "加签");
                    ensureCurrentAssignee(task, operator, "加签");

                    List<String> existingParticipants = parseCsv(taskService.getVariableLocal(safeTaskId,
                            WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS));
                    List<String> approved = parseCsv(taskService.getVariableLocal(safeTaskId,
                            WorkflowConstants.VAR_ADD_SIGN_APPROVED));
                    for (String user : newUsers) {
                        if (user.equals(task.getAssignee()) || existingParticipants.contains(user)) {
                            throw new BusinessException(ResultCode.BAD_REQUEST,
                                    "用户已在当前任务办理或加签列表中: " + user);
                        }
                    }

                    List<String> participants = new ArrayList<>();
                    if (existingParticipants.isEmpty()) {
                        participants.add(task.getAssignee());
                    } else {
                        participants.addAll(existingParticipants);
                    }
                    participants.addAll(newUsers);

                    String pid = task.getProcessInstanceId();
                    Instant now = Instant.now();
                    taskService.setVariableLocal(safeTaskId, WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS,
                            csv(participants));
                    taskService.setVariableLocal(safeTaskId, WorkflowConstants.VAR_ADD_SIGN_APPROVED,
                            csv(approved));
                    for (String user : newUsers) {
                        taskService.addUserIdentityLink(safeTaskId, user, WorkflowConstants.IDENTITY_LINK_ADD_SIGN);
                    }
                    String flowableComment = defaultComment(safeComment, "加签用户: " + String.join(",", newUsers));
                    Comment addSignComment = taskService.addComment(safeTaskId, pid,
                            WorkflowConstants.COMMENT_ADD_SIGN, flowableComment);

                    ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "ADD_SIGN", pid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), safeTaskId, task.getTaskDefinitionKey(), null,
                            operator, task.getAssignee(), task.getOwner(), "SIGN_PENDING", safeComment,
                            activeTaskIds(pid), pendingUsers(participants, approved),
                            false, 0, false, now);
                    for (String user : newUsers) {
                        recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                                WorkflowConstants.ACTION_ADD_SIGN, "SIGN_PENDING", operator, user, null,
                                commentId(addSignComment), flowableComment, now);
                    }
                    publishNotification(meta, pid, safeTaskId, task.getName(), parseOperatorId(operator),
                            resolveDisplayName(operator), parseRecipientIds(newUsers),
                            WorkflowNotificationType.TASK_ADDED_SIGN, safeComment, null, now);
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 委派
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult delegate(String taskId, Long targetUser) {
        return delegateInternal(taskId, targetUser, null, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult delegate(String taskId, Long targetUser, String comment, String requestId) {
        return delegateInternal(taskId, targetUser, comment, requestId);
    }

    private WorkflowCommandResult delegateInternal(String taskId, Long targetUser, String comment, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        String target = requireActiveTargetUser(targetUser, "委派");
        String safeComment = optionalText(comment, MAX_COMMENT_LENGTH,
                "委派说明长度不能超过 " + MAX_COMMENT_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "委派操作失败，请刷新后重试", activeTask -> {
                    String idKey = idempotencyKey("delegate:" + safeTaskId, operator, target, safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);
                    ensureNotDelegated(task, "委派");
                    ensureCurrentAssignee(task, operator, "委派");
                    if (hasPendingAddSign(task)) {
                        throw new BusinessException(ResultCode.CONFLICT, "存在待处理加签，不能委派");
                    }
                    if (target.equals(task.getAssignee())) {
                        throw new BusinessException(ResultCode.BAD_REQUEST, "目标用户不能是当前办理人");
                    }

                    String pid = task.getProcessInstanceId();
                    String flowableComment = defaultComment(safeComment, "委派给用户 " + target);
                    Instant now = Instant.now();
                    Comment delegateComment = taskService.addComment(safeTaskId, pid,
                            WorkflowConstants.COMMENT_DELEGATE, flowableComment);
                    taskService.delegateTask(safeTaskId, target);
                    Task updated = findActiveTask(safeTaskId);
                    if (updated == null || !DelegationState.PENDING.equals(updated.getDelegationState())
                            || !target.equals(updated.getAssignee())
                            || !operator.equals(updated.getOwner())) {
                        throw new BusinessException(ResultCode.CONFLICT, "委派未生效，请刷新后重试");
                    }
                    ProcessMeta meta = loadProcessMeta(pid, task.getProcessDefinitionId());
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "DELEGATE", pid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), safeTaskId, task.getTaskDefinitionKey(), null,
                            operator, target, updated.getOwner(), "DELEGATED", safeComment,
                            activeTaskIds(pid), List.of(), false, 0, false, now);
                    recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                            WorkflowConstants.ACTION_DELEGATE, "DELEGATED", operator, target, null,
                            commentId(delegateComment), flowableComment, now);
                    publishNotification(meta, pid, safeTaskId, task.getName(), parseOperatorId(operator),
                            resolveDisplayName(operator), List.of(Long.valueOf(target)),
                            WorkflowNotificationType.TASK_DELEGATED, safeComment, null, now);
                    saveReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 催办
    // ---------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult urge(String taskId) {
        return urgeInternal(taskId, null, null);
    }

    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCommandResult urge(String taskId, String message, String requestId) {
        return urgeInternal(taskId, message, requestId);
    }

    private WorkflowCommandResult urgeInternal(String taskId, String message, String requestId) {
        String operator = requireOperator();
        String safeTaskId = requireText(taskId, MAX_ID_LENGTH, "任务 ID 不能为空", "任务 ID 长度不能超过 " + MAX_ID_LENGTH);
        String safeMessage = optionalText(message, MAX_MESSAGE_LENGTH,
                "催办说明长度不能超过 " + MAX_MESSAGE_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);

        return executeTaskLocked(safeTaskId, operator, ResultCode.CONFLICT,
                "催办操作失败，请刷新后重试", activeTask -> {
                    String idKey = idempotencyKey("urge:" + safeTaskId, operator, "urge", safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromReplay(replay.get());
                    }
                    Task task = activeTask != null ? activeTask : requireActiveTask(safeTaskId);
                    ensureTaskActive(task);
                    String pid = task.getProcessInstanceId();
                    HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                            .processInstanceId(pid).singleResult();
                    ProcessInstance instance = runtimeService.createProcessInstanceQuery()
                            .processInstanceId(pid).singleResult();

                    String starter = historic == null ? null : historic.getStartUserId();
                    if (starter == null && instance != null) {
                        starter = instance.getStartUserId();
                    }
                    if (starter == null) {
                        Object variable = runtimeService.getVariable(pid, WorkflowConstants.VAR_INITIATOR_USER_ID);
                        starter = variable == null ? null : String.valueOf(variable);
                    }
                    List<String> participants = parseCsv(taskService.getVariableLocal(safeTaskId,
                            WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS));
                    boolean allowed = operator.equals(starter)
                            || operator.equals(task.getAssignee())
                            || participants.contains(operator);
                    if (!allowed) {
                        throw new BusinessException(ResultCode.FORBIDDEN, "只有流程发起人或当前任务办理人可以催办");
                    }

                    Object rawCount = taskService.getVariableLocal(safeTaskId, WorkflowConstants.VAR_URGE_COUNT);
                    int nextCount = rawCount instanceof Number number ? number.intValue() + 1 : 1;
                    Instant now = Instant.now();
                    taskService.setVariableLocal(safeTaskId, WorkflowConstants.VAR_URGE_COUNT, nextCount);
                    String flowableMessage = defaultComment(safeMessage, "催办");
                    Comment urgeComment = taskService.addComment(safeTaskId, pid,
                            WorkflowConstants.COMMENT_URGE, flowableMessage);

                    String definitionId = firstNonNull(
                            historic == null ? null : historic.getProcessDefinitionId(),
                            instance == null ? null : instance.getProcessDefinitionId());
                    if (definitionId == null) {
                        definitionId = task.getProcessDefinitionId();
                    }
                    String definitionKey = firstNonNull(
                            historic == null ? null : historic.getProcessDefinitionKey(),
                            instance == null ? null : instance.getProcessDefinitionKey());
                    String businessKey = firstNonNull(
                            historic == null ? null : historic.getBusinessKey(),
                            instance == null ? null : instance.getBusinessKey());
                    WorkflowCommandResult result = new WorkflowCommandResult(
                            "URGE", pid, definitionId, definitionKey, businessKey,
                            safeTaskId, task.getTaskDefinitionKey(), null, operator, task.getAssignee(),
                            task.getOwner(), "URGED", safeMessage, activeTaskIds(pid), List.of(),
                            false, nextCount, false, now);
                    ProcessMeta meta = new ProcessMeta(definitionId, definitionKey, businessKey);
                    recordAction(meta, pid, safeTaskId, task.getName(), task.getTaskDefinitionKey(),
                            WorkflowConstants.ACTION_URGE, "URGED", operator, null, null,
                            commentId(urgeComment), flowableMessage, now);
                    LinkedHashSet<Long> urgeRecipients = new LinkedHashSet<>();
                    Long assigneeId = parseLongSafely(task.getAssignee());
                    if (assigneeId != null) {
                        urgeRecipients.add(assigneeId);
                    }
                    if (!participants.isEmpty()) {
                        List<String> approved = parseCsv(taskService.getVariableLocal(safeTaskId,
                                WorkflowConstants.VAR_ADD_SIGN_APPROVED));
                        for (String pendingUser : pendingUsers(participants, approved)) {
                            Long pendingId = parseLongSafely(pendingUser);
                            if (pendingId != null) {
                                urgeRecipients.add(pendingId);
                            }
                        }
                    }
                    Long actorId = parseOperatorId(operator);
                    if (actorId != null) {
                        urgeRecipients.remove(actorId);
                    }
                    publishNotification(meta, pid, safeTaskId, task.getName(), actorId,
                            resolveDisplayName(operator), List.copyOf(urgeRecipients),
                            WorkflowNotificationType.TASK_URGED, safeMessage, nextCount, now);
                    saveReplayAfterCommit(idKey, result, URGE_COOLDOWN);
                    return result;
                });
    }

    // ---------------------------------------------------------------------
    // 抄送
    // ---------------------------------------------------------------------

    /**
     * 抄送运行中的流程实例给 1~20 名启用用户。
     *
     * <p>抄送记录采用 Flowable 评论持久化：每个接收人写入一条类型为 {@code cc:<接收人用户ID>}、
     * 作者为当前操作人的历史评论。相比运行期流程身份链接，历史评论在流程结束、撤回、驳回后仍保留，
     * 可直接支撑“抄送我的”查询；同一流程对同一接收人只写入一次，重复抄送返回幂等结果。</p>
     *
     * @param processInstanceId 流程实例 ID（必须处于运行中）
     * @param users             抄送接收人用户 ID 列表（1~20 个，自动去重，不能包含操作人自己）
     * @param comment           抄送说明（可选，未填写时写入“抄送”）
     * @param requestId         调用方幂等键（可选，对应 HTTP 头 Idempotency-Key）
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public WorkflowCcResult cc(String processInstanceId, List<Long> users, String comment, String requestId) {
        String operator = requireOperator();
        String safePid = requireText(processInstanceId, MAX_ID_LENGTH,
                "流程实例 ID 不能为空", "流程实例 ID 长度不能超过 " + MAX_ID_LENGTH);
        List<String> ccUsers = requireCcUsers(users, operator);
        String safeComment = optionalText(comment, MAX_MESSAGE_LENGTH,
                "抄送说明长度不能超过 " + MAX_MESSAGE_LENGTH);
        String safeRequestId = normalizeRequestId(requestId);
        List<String> sortedUsers = ccUsers.stream().sorted().toList();

        return executeLocked("instance:" + safePid, operator, ResultCode.CONFLICT,
                "抄送操作失败，请刷新后重试", () -> {
                    String natural = String.join(",", sortedUsers);
                    String idKey = idempotencyKey("cc:" + safePid, operator, natural, safeRequestId);
                    Optional<Map<String, String>> replay = commandGuard.findReplay(idKey);
                    if (replay.isPresent()) {
                        return fromCcReplay(replay.get());
                    }

                    ProcessInstance instance = runtimeService.createProcessInstanceQuery()
                            .processInstanceId(safePid).singleResult();
                    if (instance == null) {
                        HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                                .processInstanceId(safePid).singleResult();
                        if (historic == null) {
                            throw new BusinessException(ResultCode.NOT_FOUND, "流程实例不存在: " + safePid);
                        }
                        throw new BusinessException(ResultCode.CONFLICT, "流程实例已结束，无法抄送");
                    }

                    Set<String> alreadyCc = existingCcRecipients(safePid);
                    List<String> newly = new ArrayList<>();
                    for (String user : ccUsers) {
                        if (!alreadyCc.contains(user)) {
                            newly.add(user);
                        }
                    }
                    ProcessMeta meta = loadProcessMeta(safePid, instance.getProcessDefinitionId());
                    if (newly.isEmpty()) {
                        WorkflowCcResult noop = new WorkflowCcResult(
                                "CC", safePid, meta.processDefinitionId(), meta.processDefinitionKey(),
                                meta.businessKey(), operator, ccUsers, List.of(), activeTaskIds(safePid),
                                safeComment, Instant.now(), true);
                        return noop;
                    }

                    String flowableMessage = defaultComment(safeComment, "抄送");
                    Instant now = Instant.now();
                    for (String target : newly) {
                        Comment ccComment = taskService.addComment(null, safePid,
                                WorkflowConstants.COMMENT_CC_PREFIX + target, flowableMessage);
                        recordAction(meta, safePid, null, null, null,
                                WorkflowConstants.ACTION_CC, "CC", operator, target, null,
                                commentId(ccComment), flowableMessage, now);
                    }
                    WorkflowCcResult result = new WorkflowCcResult(
                            "CC", safePid, meta.processDefinitionId(), meta.processDefinitionKey(),
                            meta.businessKey(), operator, ccUsers, newly, activeTaskIds(safePid),
                            safeComment, now, false);
                    publishNotification(meta, safePid, null, null, parseOperatorId(operator),
                            resolveDisplayName(operator), parseRecipientIds(newly),
                            WorkflowNotificationType.PROCESS_CC, safeComment, null, now);
                    saveCcReplayAfterCommit(idKey, result, IDEMPOTENCY_TTL);
                    return result;
                });
    }

    private Set<String> existingCcRecipients(String processInstanceId) {
        List<Comment> comments = taskService.getProcessInstanceComments(processInstanceId);
        Set<String> recipients = new LinkedHashSet<>();
        if (comments == null) {
            return recipients;
        }
        for (Comment item : comments) {
            String type = item == null ? null : item.getType();
            if (type != null && type.startsWith(WorkflowConstants.COMMENT_CC_PREFIX)) {
                String recipient = type.substring(WorkflowConstants.COMMENT_CC_PREFIX.length());
                if (!recipient.isBlank()) {
                    recipients.add(recipient);
                }
            }
        }
        return recipients;
    }

    private List<String> requireCcUsers(List<Long> users, String operator) {
        if (users == null || users.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "抄送用户不能为空");
        }
        if (users.size() > MAX_CC_USERS) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "一次最多抄送 " + MAX_CC_USERS + " 个用户");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long user : users) {
            if (user == null || user <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "抄送用户 ID 必须为正整数");
            }
            uniqueIds.add(user);
        }
        List<String> result = new ArrayList<>(uniqueIds.size());
        for (Long userId : uniqueIds) {
            if (Long.toString(userId).equals(operator)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不能抄送给自己");
            }
            userDirectory.findActiveUser(userId)
                    .orElseThrow(() -> new BusinessException(ResultCode.BAD_REQUEST,
                            "抄送用户不存在或已停用: " + userId));
            result.add(Long.toString(userId));
        }
        return List.copyOf(result);
    }

    private void saveCcReplayAfterCommit(String idKey, WorkflowCcResult result, Duration ttl) {
        Map<String, String> fields = new LinkedHashMap<>();
        putReplay(fields, "action", result.action());
        putReplay(fields, "processInstanceId", result.processInstanceId());
        putReplay(fields, "processDefinitionId", result.processDefinitionId());
        putReplay(fields, "processDefinitionKey", result.processDefinitionKey());
        putReplay(fields, "businessKey", result.businessKey());
        putReplay(fields, "operatorId", result.operatorId());
        putReplay(fields, "ccUserIds", csv(result.ccUserIds()));
        putReplay(fields, "newlyCcUserIds", csv(result.newlyCcUserIds()));
        putReplay(fields, "activeTaskIds", csv(result.activeTaskIds()));
        putReplay(fields, "comment", result.comment());
        putReplay(fields, "operatedAt", result.operatedAt() == null ? "" : result.operatedAt().toString());
        afterCommit(() -> {
            try {
                commandGuard.saveReplay(idKey, fields, ttl);
            } catch (RuntimeException ex) {
                log.warn("保存抄送命令幂等结果失败: key={}, reason={}", idKey, ex.getMessage());
            }
        });
    }

    private WorkflowCcResult fromCcReplay(Map<String, String> fields) {
        return new WorkflowCcResult(
                emptyToNull(fields.get("action")),
                emptyToNull(fields.get("processInstanceId")),
                emptyToNull(fields.get("processDefinitionId")),
                emptyToNull(fields.get("processDefinitionKey")),
                emptyToNull(fields.get("businessKey")),
                emptyToNull(fields.get("operatorId")),
                parseCsv(fields.get("ccUserIds")),
                parseCsv(fields.get("newlyCcUserIds")),
                parseCsv(fields.get("activeTaskIds")),
                emptyToNull(fields.get("comment")),
                parseInstant(fields.get("operatedAt")),
                true);
    }

    // ---------------------------------------------------------------------
    // 公共校验与辅助
    // ---------------------------------------------------------------------

    private void recordAction(ProcessMeta meta, String processInstanceId, String taskId, String taskName,
            String taskDefinitionKey, String action, String resultStatus, String operator,
            String targetUserId, String targetNode, String commentId, String commentText, Instant occurredAt) {
        trackingService.recordAction(new WorkflowTrackingService.ApprovalActionCommand(
                processInstanceId, meta.processDefinitionId(), meta.processDefinitionKey(), meta.businessKey(),
                taskId, taskName, taskDefinitionKey, action, resultStatus,
                Long.parseLong(operator), parseUserId(targetUserId), targetNode,
                commentId, commentText, occurredAt));
    }

    private Long parseUserId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return Long.valueOf(value);
    }

    private String commentId(Comment comment) {
        return comment == null ? null : comment.getId();
    }

    private long requireOperatorId() {
        Long operatorId = operatorProvider.currentUserId();
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未获取到有效的当前登录用户");
        }
        return operatorId;
    }

    private String requireOperator() {
        return Long.toString(requireOperatorId());
    }

    private String requireActiveTargetUser(Long targetUser, String actionName) {
        if (targetUser == null || targetUser <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, actionName + "目标用户 ID 必须为正整数");
        }
        userDirectory.findActiveUser(targetUser)
                .orElseThrow(() -> new BusinessException(ResultCode.BAD_REQUEST,
                        actionName + "目标用户不存在或已停用: " + targetUser));
        return Long.toString(targetUser);
    }

    private List<String> requireAddSignUsers(List<Long> users, String operator) {
        if (users == null || users.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "加签用户不能为空");
        }
        if (users.size() > MAX_ADD_SIGN_USERS) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "一次最多加签 " + MAX_ADD_SIGN_USERS + " 个用户");
        }
        LinkedHashSet<Long> uniqueIds = new LinkedHashSet<>();
        for (Long user : users) {
            if (user == null || user <= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "加签用户 ID 必须为正整数");
            }
            uniqueIds.add(user);
        }
        List<String> result = new ArrayList<>(uniqueIds.size());
        for (Long userId : uniqueIds) {
            if (Long.toString(userId).equals(operator)) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "不能给自己加签");
            }
            userDirectory.findActiveUser(userId)
                    .orElseThrow(() -> new BusinessException(ResultCode.BAD_REQUEST,
                            "加签用户不存在或已停用: " + userId));
            result.add(Long.toString(userId));
        }
        return List.copyOf(result);
    }

    private Task requireActiveTask(String taskId) {
        Task task = findActiveTask(taskId);
        if (task != null) {
            return task;
        }
        HistoricTaskInstance historic = historyService.createHistoricTaskInstanceQuery()
                .taskId(taskId).singleResult();
        if (historic == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "任务不存在: " + taskId);
        }
        throw new BusinessException(ResultCode.CONFLICT, "任务已处理，请勿重复提交");
    }

    private Task findActiveTask(String taskId) {
        return taskService.createTaskQuery().taskId(taskId).singleResult();
    }

    private void ensureTaskActive(Task task) {
        if (task.isSuspended()) {
            throw new BusinessException(ResultCode.CONFLICT, "任务已挂起，无法处理");
        }
    }

    private void ensureCanAct(Task task, String operator) {
        if (DelegationState.PENDING.equals(task.getDelegationState())) {
            if (!operator.equals(task.getAssignee())) {
                throw new BusinessException(ResultCode.FORBIDDEN, "任务已委派给其他用户，等待被委派人处理");
            }
            return;
        }
        List<String> participants = parseCsv(taskService.getVariableLocal(task.getId(),
                WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS));
        if (!participants.isEmpty()) {
            if (!participants.contains(operator)) {
                throw new BusinessException(ResultCode.FORBIDDEN, "无权处理该任务");
            }
            return;
        }
        if (task.getAssignee() == null || !operator.equals(task.getAssignee())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "无权处理该任务");
        }
    }

    private void ensureNotDelegated(Task task, String actionName) {
        if (DelegationState.PENDING.equals(task.getDelegationState())) {
            throw new BusinessException(ResultCode.CONFLICT,
                    "任务处于委派处理中，需被委派人处理退回后再" + actionName);
        }
    }

    private void ensureCurrentAssignee(Task task, String operator, String actionName) {
        if (task.getAssignee() == null || !operator.equals(task.getAssignee())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "只有当前办理人可以" + actionName);
        }
    }

    private boolean hasPendingAddSign(Task task) {
        return !parseCsv(taskService.getVariableLocal(task.getId(),
                WorkflowConstants.VAR_ADD_SIGN_PARTICIPANTS)).isEmpty();
    }

    private void validateRejectTarget(Task task, String targetNode) {
        BpmnModel model = repositoryService.getBpmnModel(task.getProcessDefinitionId());
        FlowElement element = model == null ? null : model.getFlowElement(targetNode);
        if (!(element instanceof UserTask)) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "驳回目标节点不存在或不是用户任务: " + targetNode);
        }
    }

    private ProcessDefinition findLatestDefinition(String processKey) {
        List<ProcessDefinition> definitions = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processKey)
                .orderByProcessDefinitionVersion()
                .desc()
                .listPage(0, 1);
        if (definitions == null || definitions.isEmpty()) {
            return null;
        }
        return definitions.get(0);
    }

    private boolean isProcessRunning(String processInstanceId) {
        return runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult() != null;
    }

    private List<Task> listActiveTasks(String processInstanceId) {
        List<Task> tasks = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .orderByTaskCreateTime()
                .asc()
                .list();
        return tasks == null ? List.of() : tasks;
    }

    private List<String> activeTaskIds(String processInstanceId) {
        List<Task> tasks = listActiveTasks(processInstanceId);
        if (tasks.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>(tasks.size());
        for (Task task : tasks) {
            if (task != null && task.getId() != null) {
                ids.add(task.getId());
            }
        }
        return List.copyOf(ids);
    }

    /**
     * 发布流程终态事件（Task5.5）：在当前事务内同步通知业务审批回调监听器；
     * 同时为发起人安排事务提交后的实时结束提醒（Task6.5）。
     *
     * <p>事件携带业务绑定的 businessType/formKey，供业务模块按业务类型或表单标识分发；
     * 找不到绑定（例如仅直接操作 Flowable 的旧数据）时仍发布事件，业务监听器按流程定义 key 匹配且
     * 找不到对应业务单据时静默忽略。</p>
     */
    private void publishProcessEnded(ProcessMeta meta, String processInstanceId, String finalStatus,
            String action, Long operatorId, Instant occurredAt) {
        if (processInstanceId == null || meta == null || meta.businessKey() == null) {
            return;
        }
        Optional<WorkflowBusinessBinding> bindingResult =
                trackingService.findBinding(meta.businessKey(), processInstanceId);
        WorkflowBusinessBinding binding = bindingResult == null ? null : bindingResult.orElse(null);
        String formKey = binding == null ? null : binding.getFormKey();
        String businessType = binding == null ? null : binding.getBusinessType();
        eventPublisher.publishEvent(new WorkflowProcessEndedEvent(
                processInstanceId,
                meta.processDefinitionId(),
                meta.processDefinitionKey(),
                meta.businessKey(),
                formKey,
                businessType,
                finalStatus,
                action,
                operatorId,
                occurredAt));

        Long initiatorId = binding == null ? null : binding.getInitiatorId();
        if (initiatorId == null || initiatorId.equals(operatorId)) {
            return;
        }
        WorkflowNotificationType notificationType = switch (String.valueOf(finalStatus)) {
            case WorkflowConstants.STATUS_COMPLETED -> WorkflowNotificationType.PROCESS_COMPLETED;
            case WorkflowConstants.STATUS_REJECTED -> WorkflowNotificationType.PROCESS_REJECTED;
            case WorkflowConstants.STATUS_WITHDRAWN -> WorkflowNotificationType.PROCESS_WITHDRAWN;
            default -> null;
        };
        if (notificationType == null) {
            return;
        }
        String actorName = operatorId == null ? null : resolveDisplayName(Long.toString(operatorId));
        publishNotification(meta, processInstanceId, null, null, operatorId, actorName,
                List.of(initiatorId), notificationType, null, null, occurredAt);
    }

    /**
     * 为新建或退回产生的待办任务逐任务发布实时提醒，同一任务只通知当前办理人。
     */
    private void publishTaskNotifications(String processInstanceId, ProcessMeta meta, List<Task> tasks,
            Long actorId, String actorName, WorkflowNotificationType type, Instant occurredAt) {
        if (tasks == null || tasks.isEmpty()) {
            return;
        }
        for (Task task : tasks) {
            if (task == null || task.getId() == null) {
                continue;
            }
            Long recipientId = parseLongSafely(task.getAssignee());
            if (recipientId == null) {
                continue;
            }
            publishNotification(meta, processInstanceId, task.getId(), task.getName(), actorId, actorName,
                    List.of(recipientId), type, null, null, occurredAt);
        }
    }

    /**
     * 组装并发布事务提交后的实时通知事件；事务回滚时不推送。
     */
    private void publishNotification(ProcessMeta meta, String processInstanceId, String taskId, String taskName,
            Long actorId, String actorName, List<Long> recipients, WorkflowNotificationType type,
            String comment, Integer urgeCount, Instant occurredAt) {
        if (meta == null || type == null || recipients == null || recipients.isEmpty()) {
            return;
        }
        WorkflowNotificationEvent event = new WorkflowNotificationEvent(
                type, processInstanceId, meta.processDefinitionKey(), meta.businessKey(),
                taskId, taskName, actorId, actorName, recipients, comment, urgeCount, occurredAt);
        publishNotificationAfterCommit(event);
    }

    private void publishNotificationAfterCommit(WorkflowNotificationEvent event) {
        if (event == null || event.recipientUserIds().isEmpty()) {
            return;
        }
        afterCommit(() -> {
            try {
                eventPublisher.publishEvent(event);
            } catch (RuntimeException ex) {
                log.warn("发布实时通知事件失败: type={}, reason={}", event.type(), ex.getMessage());
            }
        });
    }

    /**
     * 过滤出本次动作提交后新产生的活动任务：排除已完成任务，并按创建时间不早于动作开始时间筛选，
     * 避免多实例会签场景下已存在的其他任务被重复提醒。
     */
    private List<Task> tasksCreatedSince(List<Task> activeTasks, Instant since, String excludedTaskId) {
        if (activeTasks == null || activeTasks.isEmpty() || since == null) {
            return List.of();
        }
        List<Task> created = new ArrayList<>();
        for (Task task : activeTasks) {
            if (task == null || task.getId() == null) {
                continue;
            }
            if (excludedTaskId != null && excludedTaskId.equals(task.getId())) {
                continue;
            }
            if (task.getCreateTime() != null && task.getCreateTime().toInstant().isBefore(since)) {
                continue;
            }
            created.add(task);
        }
        return created;
    }

    private List<String> taskIds(List<Task> tasks) {
        if (tasks == null || tasks.isEmpty()) {
            return List.of();
        }
        List<String> ids = new ArrayList<>(tasks.size());
        for (Task task : tasks) {
            if (task != null && task.getId() != null) {
                ids.add(task.getId());
            }
        }
        return List.copyOf(ids);
    }

    private List<Long> parseRecipientIds(Collection<String> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (String value : values) {
            Long id = parseLongSafely(value);
            if (id != null) {
                ids.add(id);
            }
        }
        return List.copyOf(ids);
    }

    private Long parseLongSafely(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(value.trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String resolveDisplayName(String operator) {
        Long userId = parseOperatorId(operator);
        if (userId == null || userId <= 0) {
            return operator;
        }
        Optional<WorkflowUserProfile> profile = userDirectory.findActiveUser(userId);
        if (profile == null || profile.isEmpty()) {
            return operator;
        }
        return displayName(profile.get());
    }

    private Long parseOperatorId(String operator) {
        if (operator == null || operator.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(operator.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private ProcessMeta loadProcessMeta(String processInstanceId, String fallbackDefinitionId) {
        HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (historic != null) {
            return new ProcessMeta(
                    firstNonNull(historic.getProcessDefinitionId(), fallbackDefinitionId),
                    historic.getProcessDefinitionKey(),
                    historic.getBusinessKey());
        }
        ProcessInstance runtime = runtimeService.createProcessInstanceQuery()
                .processInstanceId(processInstanceId).singleResult();
        if (runtime != null) {
            return new ProcessMeta(
                    firstNonNull(runtime.getProcessDefinitionId(), fallbackDefinitionId),
                    runtime.getProcessDefinitionKey(),
                    runtime.getBusinessKey());
        }
        return new ProcessMeta(fallbackDefinitionId, null, null);
    }

    private WorkflowCommandResult replayStart(WorkflowCommandResult stored, List<String> active) {
        return new WorkflowCommandResult(
                "START", stored.processInstanceId(), stored.processDefinitionId(),
                stored.processDefinitionKey(), stored.businessKey(), null, null, null,
                stored.operatorId(), null, null, "RUNNING", null, active, List.of(),
                false, 0, true, stored.operatedAt());
    }

    private Map<String, Object> validateVariables(Map<String, Object> variables) {
        if (variables == null || variables.isEmpty()) {
            return Map.of();
        }
        if (variables.size() > MAX_VARIABLES) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "流程变量数量不能超过 " + MAX_VARIABLES);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : variables.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isEmpty() || key.length() > MAX_VARIABLE_KEY_LENGTH
                    || !VARIABLE_NAME_PATTERN.matcher(key).matches()) {
                throw new BusinessException(ResultCode.BAD_REQUEST, "流程变量名不合法: " + key);
            }
            if (RESERVED_VARIABLES.contains(key)) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "流程变量名 " + key + " 为系统保留变量");
            }
            Object value = entry.getValue();
            validateVariableValue(key, value);
            result.put(key, value);
        }
        return result;
    }

    private void validateVariableValue(String key, Object value) {
        if (value == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "流程变量 " + key + " 的值不能为空");
        }
        if (value instanceof String text) {
            if (text.length() > MAX_STRING_VARIABLE_LENGTH) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "流程变量 " + key + " 的字符串长度不能超过 " + MAX_STRING_VARIABLE_LENGTH);
            }
            return;
        }
        if (value instanceof Boolean) {
            return;
        }
        if (value instanceof List<?> list) {
            validateListVariable(key, list);
            return;
        }
        if (value instanceof Float number && !Float.isFinite(number)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "流程变量 " + key + " 必须为有限数字");
        }
        if (value instanceof Double number && !Double.isFinite(number)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "流程变量 " + key + " 必须为有限数字");
        }
        if (value instanceof Number
                && (value instanceof Integer || value instanceof Long || value instanceof Short
                        || value instanceof Byte || value instanceof Float || value instanceof Double
                        || value instanceof BigInteger || value instanceof BigDecimal)) {
            return;
        }
        throw new BusinessException(ResultCode.BAD_REQUEST,
                "流程变量 " + key + " 仅支持字符串、布尔值、数字或字符串列表");
    }

    /**
     * 校验字符串列表变量（多实例会签的审批人集合等）：非空、元素均为非空字符串且不含逗号/换行，
     * 以便流程变量快照以逗号分隔文本持久化。
     */
    private void validateListVariable(String key, List<?> list) {
        if (list.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "流程变量 " + key + " 的列表不能为空");
        }
        if (list.size() > MAX_LIST_VARIABLE_ITEMS) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "流程变量 " + key + " 的列表元素数量不能超过 " + MAX_LIST_VARIABLE_ITEMS);
        }
        for (Object item : list) {
            if (!(item instanceof String text) || text.isBlank()) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "流程变量 " + key + " 的列表元素必须为非空字符串");
            }
            if (text.length() > MAX_LIST_ITEM_LENGTH) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "流程变量 " + key + " 的列表元素长度不能超过 " + MAX_LIST_ITEM_LENGTH);
            }
            if (text.indexOf(',') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                throw new BusinessException(ResultCode.BAD_REQUEST,
                        "流程变量 " + key + " 的列表元素不能包含逗号或换行");
            }
        }
    }

    private String normalizeRequestId(String requestId) {
        String trimmed = trimToNull(requestId);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.length() > MAX_REQUEST_ID_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "幂等键 Idempotency-Key 长度不能超过 " + MAX_REQUEST_ID_LENGTH);
        }
        if (!REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "幂等键 Idempotency-Key 只能包含字母、数字、点、下划线、冒号和短横线");
        }
        return trimmed;
    }

    private String idempotencyKey(String actionScope, String operator, String natural, String requestId) {
        if (requestId != null) {
            return "idem:" + actionScope + ":" + operator + ":req:" + requestId;
        }
        return "idem:" + actionScope + ":" + operator + ":nat:" + natural;
    }

    /**
     * 任务级命令的统一加锁入口：先获取任务互斥锁（同一任务的并发请求快速失败），再按任务所属流程实例获取实例互斥锁
     * （与撤回/抄送共用，允许短暂等待以串行化并行分支会签、同意/驳回/撤回之间的竞争）。
     */
    private <T> T executeTaskLocked(String taskId, String operator, ResultCode fallbackCode,
            String fallbackMessage, Function<Task, T> action) {
        return executeLocked("task:" + taskId, operator, fallbackCode, fallbackMessage, () -> {
            Task activeTask = findActiveTask(taskId);
            if (activeTask == null) {
                return action.apply(null);
            }
            String instanceId = activeTask.getProcessInstanceId();
            if (instanceId == null || instanceId.isBlank()) {
                return action.apply(activeTask);
            }
            return executeLocked("instance:" + instanceId, operator, fallbackCode, fallbackMessage,
                    // READ_COMMITTED 下等待实例锁后重新查询，确保拿到前一个并发命令提交后的最新任务状态
                    () -> action.apply(findActiveTask(taskId)));
        });
    }

    private <T> T executeLocked(String lockKey, String operator, ResultCode fallbackCode,
            String fallbackMessage, Supplier<T> action) {
        String token = UUID.randomUUID().toString();
        if (!tryAcquireLock(lockKey, token)) {
            throw new BusinessException(ResultCode.CONFLICT, "操作正在处理中，请稍后重试");
        }
        boolean deferUnlock = TransactionSynchronizationManager.isSynchronizationActive();
        if (deferUnlock) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    unlockQuietly(lockKey, token);
                }
            });
        }
        String previousUser = Authentication.getAuthenticatedUserId();
        Authentication.setAuthenticatedUserId(operator);
        try {
            return action.get();
        } catch (FlowableException ex) {
            throw translateFlowableException(ex, fallbackCode, fallbackMessage);
        } finally {
            Authentication.setAuthenticatedUserId(previousUser);
            if (!deferUnlock) {
                unlockQuietly(lockKey, token);
            }
        }
    }

    private boolean tryAcquireLock(String lockKey, String token) {
        if (commandGuard.tryLock(lockKey, token, LOCK_TTL)) {
            return true;
        }
        if (!lockKey.startsWith("instance:")) {
            return false;
        }
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(INSTANCE_LOCK_WAIT_MILLIS);
        while (true) {
            long remainingNanos = deadlineNanos - System.nanoTime();
            if (remainingNanos <= 0) {
                return false;
            }
            long sleepMillis = Math.min(INSTANCE_LOCK_RETRY_MILLIS,
                    Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos)));
            try {
                Thread.sleep(sleepMillis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
            if (commandGuard.tryLock(lockKey, token, LOCK_TTL)) {
                return true;
            }
        }
    }

    private RuntimeException translateFlowableException(FlowableException ex, ResultCode fallbackCode,
            String fallbackMessage) {
        if (hasCause(ex, SQLException.class)) {
            return ex;
        }
        if (ex instanceof FlowableOptimisticLockingException
                || hasCause(ex, FlowableOptimisticLockingException.class)) {
            log.warn("{}: 并发乐观锁冲突", fallbackMessage, ex);
            return new BusinessException(ResultCode.CONFLICT, "流程状态已被其他操作变更，请刷新后重试", ex);
        }
        String message = ex.getMessage();
        if (message != null && message.toLowerCase(Locale.ROOT).contains("suspended")) {
            return new BusinessException(ResultCode.CONFLICT, "流程或任务处于挂起状态，无法执行当前操作", ex);
        }
        log.warn("{}: {}", fallbackMessage, ex.getMessage());
        return new BusinessException(fallbackCode, fallbackMessage, ex);
    }

    private void unlockQuietly(String lockKey, String token) {
        try {
            commandGuard.unlock(lockKey, token);
        } catch (RuntimeException ex) {
            log.warn("释放流程命令锁失败: lockKey={}, reason={}", lockKey, ex.getMessage());
        }
    }

    private void saveReplayAfterCommit(String idKey, WorkflowCommandResult result, Duration ttl) {
        Map<String, String> fields = toReplayFields(result);
        afterCommit(() -> {
            try {
                commandGuard.saveReplay(idKey, fields, ttl);
            } catch (RuntimeException ex) {
                log.warn("保存流程命令幂等结果失败: key={}, reason={}", idKey, ex.getMessage());
            }
        });
    }

    private void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private Map<String, String> toReplayFields(WorkflowCommandResult result) {
        Map<String, String> fields = new LinkedHashMap<>();
        putReplay(fields, "action", result.action());
        putReplay(fields, "processInstanceId", result.processInstanceId());
        putReplay(fields, "processDefinitionId", result.processDefinitionId());
        putReplay(fields, "processDefinitionKey", result.processDefinitionKey());
        putReplay(fields, "businessKey", result.businessKey());
        putReplay(fields, "taskId", result.taskId());
        putReplay(fields, "taskDefinitionKey", result.taskDefinitionKey());
        putReplay(fields, "targetNode", result.targetNode());
        putReplay(fields, "operatorId", result.operatorId());
        putReplay(fields, "assignee", result.assignee());
        putReplay(fields, "ownerId", result.ownerId());
        putReplay(fields, "status", result.status());
        putReplay(fields, "comment", result.comment());
        putReplay(fields, "activeTaskIds", csv(result.activeTaskIds()));
        putReplay(fields, "pendingUserIds", csv(result.pendingUserIds()));
        fields.put("processEnded", Boolean.toString(result.processEnded()));
        fields.put("urgeCount", Integer.toString(result.urgeCount()));
        fields.put("operatedAt", result.operatedAt() == null ? "" : result.operatedAt().toString());
        return fields;
    }

    private WorkflowCommandResult fromReplay(Map<String, String> fields) {
        return new WorkflowCommandResult(
                emptyToNull(fields.get("action")),
                emptyToNull(fields.get("processInstanceId")),
                emptyToNull(fields.get("processDefinitionId")),
                emptyToNull(fields.get("processDefinitionKey")),
                emptyToNull(fields.get("businessKey")),
                emptyToNull(fields.get("taskId")),
                emptyToNull(fields.get("taskDefinitionKey")),
                emptyToNull(fields.get("targetNode")),
                emptyToNull(fields.get("operatorId")),
                emptyToNull(fields.get("assignee")),
                emptyToNull(fields.get("ownerId")),
                emptyToNull(fields.get("status")),
                emptyToNull(fields.get("comment")),
                parseCsv(fields.get("activeTaskIds")),
                parseCsv(fields.get("pendingUserIds")),
                Boolean.parseBoolean(fields.get("processEnded")),
                parseInt(fields.get("urgeCount")),
                true,
                parseInstant(fields.get("operatedAt")));
    }

    private void putReplay(Map<String, String> fields, String key, String value) {
        fields.put(key, value == null ? "" : value);
    }

    private int parseInt(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.trim());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private String displayName(WorkflowUserProfile profile) {
        if (profile.realName() != null && !profile.realName().isBlank()) {
            return profile.realName();
        }
        if (profile.username() != null && !profile.username().isBlank()) {
            return profile.username();
        }
        return String.valueOf(profile.id());
    }

    private List<String> pendingUsers(List<String> participants, List<String> approved) {
        return participants.stream().filter(user -> !approved.contains(user)).toList();
    }

    private String csv(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        return String.join(",", values);
    }

    private List<String> parseCsv(Object raw) {
        if (raw == null) {
            return List.of();
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (String part : text.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                values.add(trimmed);
            }
        }
        return List.copyOf(values);
    }

    private String requireText(String value, int maxLength, String blankMessage, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, blankMessage);
        }
        if (trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private String optionalText(String value, int maxLength, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed != null && trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private String defaultComment(String comment, String fallback) {
        return comment == null ? fallback : comment;
    }

    private String firstNonNull(String first, String second) {
        return first != null ? first : second;
    }

    private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 32) {
            if (type.isInstance(current)) {
                return true;
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return false;
    }

    private record ProcessMeta(String processDefinitionId, String processDefinitionKey, String businessKey) {
    }
}