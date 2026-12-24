package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.task.Comment;
import org.flowable.identitylink.api.IdentityLink;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 工作流运行期执行接口真实 HTTP 集成测试（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 与 Redis 后设置 {@code OA_RUN_MYSQL_IT=true} 以及数据库/Redis/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=WorkflowExecutionHttpIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。每个测试前清理 9700 段临时 RBAC 数据、
 * {@code OA-WE-IT-} 前缀部署与 Redis {@code oa:auth:*}/{@code oa:wf:*} 键；测试后级联删除部署、
 * 运行实例、历史记录、评论与身份链接，并核验 Flowable 运行/历史表零残留。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowExecutionHttpIT {

    private static final long DEPT_ID = 9700L;
    private static final long ROLE_ADMIN_ID = 9700L;
    private static final long ROLE_BASIC_ID = 9701L;
    private static final long USER_STARTER_ID = 9700L;
    private static final long USER_APPROVER_ID = 9701L;
    private static final long USER_APPROVER2_ID = 9702L;
    private static final long USER_GM_ID = 9703L;
    private static final long USER_OUTSIDER_ID = 9704L;
    private static final long USER_BASIC_ID = 9705L;
    private static final long USER_DISABLED_ID = 9706L;
    private static final String DEFAULT_UA = "OA-WE-IT/1.0";
    private static final String PROCESS_KEY = "oaWfItExecFlow";
    private static final String DEPLOYMENT_PREFIX = "OA-WE-IT-";
    private static final String INSTANCES_PATH = "/api/v1/workflow/instances";
    private static final String TASKS_PATH = "/api/v1/workflow/tasks";
    private static final String DEFINITIONS_PATH = "/api/v1/workflow/definitions";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private HistoryService historyService;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private String rawPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        rawPassword = "WfIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void startApproveCompleteIdempotencyAndRestart() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session gm = login("it_we_gm");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        String businessKey = "WE-IT-START-" + UUID.randomUUID();
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("deptApprover", "9701");
        variables.put("gmApprover", "9703");
        variables.put("days", 3);
        variables.put("urgent", true);
        variables.put("amount", 128.5);
        String startBody = jsonMapper.writeValueAsString(startBody(businessKey, "leaveForm", variables));

        HttpResponse<String> started = post(INSTANCES_PATH, starter.accessToken(), startBody, "start-key-1");
        assertThat(started.statusCode()).isEqualTo(200);
        JsonNode startData = data(started);
        String pid = startData.path("processInstanceId").asString();
        assertThat(pid).isNotBlank();
        assertThat(startData.path("action").asString()).isEqualTo("START");
        assertThat(startData.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(startData.path("businessKey").asString()).isEqualTo(businessKey);
        assertThat(startData.path("operatorId").asString()).isEqualTo("9700");
        assertThat(startData.path("status").asString()).isEqualTo("RUNNING");
        assertThat(startData.path("taskId").isNull()).isTrue();
        assertThat(startData.path("processEnded").asBoolean()).isFalse();
        assertThat(startData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(startData.path("activeTaskIds").size()).isEqualTo(1);
        String deptTaskId = startData.path("activeTaskIds").get(0).asString();

        ProcessInstance runtime = runtimeService.createProcessInstanceQuery().processInstanceId(pid).singleResult();
        assertThat(runtime).isNotNull();
        assertThat(runtime.getBusinessKey()).isEqualTo(businessKey);
        assertThat(runtime.getStartUserId()).isEqualTo("9700");
        assertThat(runtimeService.getVariable(pid, "initiatorUserId")).isEqualTo("9700");
        assertThat(runtimeService.getVariable(pid, "initiatorName")).isEqualTo("IT执行发起人");
        assertThat(((Number) runtimeService.getVariable(pid, "initiatorDeptId")).longValue()).isEqualTo(DEPT_ID);
        assertThat(runtimeService.getVariable(pid, "initiatorRoles")).isEqualTo("IT_WE_ADMIN");
        assertThat(runtimeService.getVariable(pid, "businessKey")).isEqualTo(businessKey);
        assertThat(runtimeService.getVariable(pid, "formKey")).isEqualTo("leaveForm");
        assertThat(runtimeService.getVariable(pid, "days")).isEqualTo(3);
        assertThat(runtimeService.getVariable(pid, "urgent")).isEqualTo(true);
        assertThat(((Number) runtimeService.getVariable(pid, "amount")).doubleValue()).isEqualTo(128.5);

        Task deptTask = taskService.createTaskQuery().taskId(deptTaskId).singleResult();
        assertThat(deptTask).isNotNull();
        assertThat(deptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(deptTask.getAssignee()).isEqualTo("9701");

        // 同一幂等键重复提交：返回首次结果，不新建实例
        HttpResponse<String> startReplay = post(INSTANCES_PATH, starter.accessToken(), startBody, "start-key-1");
        assertThat(startReplay.statusCode()).isEqualTo(200);
        JsonNode replayData = data(startReplay);
        assertThat(replayData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(replayData.path("processInstanceId").asString()).isEqualTo(pid);
        assertThat(replayData.path("status").asString()).isEqualTo("RUNNING");
        assertThat(values(replayData.path("activeTaskIds"))).containsExactly(deptTaskId);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(businessKey).count())
                .isEqualTo(1);

        // 同业务单据新幂等键：运行中实例冲突
        HttpResponse<String> duplicateStart = post(INSTANCES_PATH, starter.accessToken(), startBody, "start-key-2");
        assertThat(duplicateStart.statusCode()).isEqualTo(409);
        assertThat(json(duplicateStart).path("code").asInt()).isEqualTo(40900);
        assertThat(json(duplicateStart).path("message").asString())
                .isEqualTo("业务单据已存在运行中的流程实例: " + businessKey);
        assertThat(historyService.createHistoricProcessInstanceQuery()
                .processInstanceBusinessKey(businessKey).count()).isEqualTo(1);

        // 非办理人越权审批
        HttpResponse<String> forbidden = post(TASKS_PATH + "/" + deptTaskId + "/approve",
                outsider.accessToken(), null, null);
        assertThat(forbidden.statusCode()).isEqualTo(403);
        assertThat(json(forbidden).path("code").asInt()).isEqualTo(40300);
        assertThat(json(forbidden).path("message").asString()).isEqualTo("无权处理该任务");

        // 办理人同意（空请求体，默认意见“同意”）
        HttpResponse<String> approved = post(TASKS_PATH + "/" + deptTaskId + "/approve",
                approver.accessToken(), null, "approve-dept-1");
        assertThat(approved.statusCode()).isEqualTo(200);
        JsonNode approvedData = data(approved);
        assertThat(approvedData.path("action").asString()).isEqualTo("APPROVE");
        assertThat(approvedData.path("status").asString()).isEqualTo("APPROVED");
        assertThat(approvedData.path("taskId").asString()).isEqualTo(deptTaskId);
        assertThat(approvedData.path("taskDefinitionKey").asString()).isEqualTo("deptApprove");
        assertThat(approvedData.path("operatorId").asString()).isEqualTo("9701");
        assertThat(approvedData.path("assignee").asString()).isEqualTo("9701");
        assertThat(approvedData.path("processEnded").asBoolean()).isFalse();
        assertThat(approvedData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(approvedData.path("activeTaskIds").size()).isEqualTo(1);
        String gmTaskId = approvedData.path("activeTaskIds").get(0).asString();
        assertThat(gmTaskId).isNotEqualTo(deptTaskId);
        Task gmTask = taskService.createTaskQuery().taskId(gmTaskId).singleResult();
        assertThat(gmTask).isNotNull();
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo("9703");

        // 同一幂等键重放：不重复写评论、不再推进
        HttpResponse<String> approveReplay = post(TASKS_PATH + "/" + deptTaskId + "/approve",
                approver.accessToken(), null, "approve-dept-1");
        assertThat(approveReplay.statusCode()).isEqualTo(200);
        assertThat(data(approveReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(approveReplay).path("status").asString()).isEqualTo("APPROVED");
        assertThat(values(data(approveReplay).path("activeTaskIds"))).containsExactly(gmTaskId);
        List<Comment> deptApproveComments = taskService.getTaskComments(deptTaskId, "approve");
        assertThat(deptApproveComments).hasSize(1);
        assertThat(deptApproveComments.get(0).getUserId()).isEqualTo("9701");
        assertThat(deptApproveComments.get(0).getFullMessage()).isEqualTo("同意");

        // 已处理任务用新幂等键重复提交：拒绝
        HttpResponse<String> repeatOldTask = post(TASKS_PATH + "/" + deptTaskId + "/approve",
                approver.accessToken(), null, "approve-dept-old-2");
        assertThat(repeatOldTask.statusCode()).isEqualTo(409);
        assertThat(json(repeatOldTask).path("code").asInt()).isEqualTo(40900);
        assertThat(json(repeatOldTask).path("message").asString()).isEqualTo("任务已处理，请勿重复提交");

        // 总经理终审：流程结束
        HttpResponse<String> completed = post(TASKS_PATH + "/" + gmTaskId + "/approve",
                gm.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "同意报销")), null);
        assertThat(completed.statusCode()).isEqualTo(200);
        JsonNode completedData = data(completed);
        assertThat(completedData.path("action").asString()).isEqualTo("APPROVE");
        assertThat(completedData.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(completedData.path("operatorId").asString()).isEqualTo("9703");
        assertThat(completedData.path("taskId").asString()).isEqualTo(gmTaskId);
        assertThat(completedData.path("comment").asString()).isEqualTo("同意报销");
        assertThat(completedData.path("processEnded").asBoolean()).isTrue();
        assertThat(completedData.path("activeTaskIds").size()).isZero();

        HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(pid).singleResult();
        assertThat(historic).isNotNull();
        assertThat(historic.getEndTime()).isNotNull();
        assertThat(historic.getDeleteReason()).isNull();
        assertThat(historic.getStartUserId()).isEqualTo("9700");
        assertThat(historyService.createHistoricTaskInstanceQuery().processInstanceId(pid).count()).isEqualTo(2);
        List<Comment> gmComments = taskService.getTaskComments(gmTaskId, "approve");
        assertThat(gmComments).hasSize(1);
        assertThat(gmComments.get(0).getUserId()).isEqualTo("9703");
        assertThat(gmComments.get(0).getFullMessage()).isEqualTo("同意报销");

        // 无幂等键的自然幂等重放
        HttpResponse<String> completedReplay = post(TASKS_PATH + "/" + gmTaskId + "/approve",
                gm.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "同意报销")), null);
        assertThat(completedReplay.statusCode()).isEqualTo(200);
        assertThat(data(completedReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(completedReplay).path("status").asString()).isEqualTo("COMPLETED");

        // 旧实例已结束：同一 businessKey 与原幂等键允许重新发起，生成新实例
        HttpResponse<String> restarted = post(INSTANCES_PATH, starter.accessToken(), startBody, "start-key-1");
        assertThat(restarted.statusCode()).isEqualTo(200);
        JsonNode restartedData = data(restarted);
        assertThat(restartedData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(restartedData.path("status").asString()).isEqualTo("RUNNING");
        assertThat(restartedData.path("processInstanceId").asString()).isNotBlank().isNotEqualTo(pid);
        assertThat(restartedData.path("activeTaskIds").size()).isEqualTo(1);
        assertThat(historyService.createHistoricProcessInstanceQuery()
                .processInstanceBusinessKey(businessKey).count()).isEqualTo(2);
    }

    @Test
    void rejectTerminatesOrMovesBackToTargetNode() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session gm = login("it_we_gm");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        // 流程 A：不指定目标节点，直接终止流程
        String businessKeyA = "WE-IT-REJ-A-" + UUID.randomUUID();
        HttpResponse<String> startedA = start(starter, businessKeyA, null, "deptApprover", "9701", "gmApprover", "9703");
        assertThat(startedA.statusCode()).isEqualTo(200);
        String pidA = data(startedA).path("processInstanceId").asString();
        String taskA = data(startedA).path("activeTaskIds").get(0).asString();

        HttpResponse<String> selfTarget = post(TASKS_PATH + "/" + taskA + "/reject", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "deptApprove", "comment", "x")), null);
        assertThat(selfTarget.statusCode()).isEqualTo(400);
        assertThat(json(selfTarget).path("code").asInt()).isEqualTo(40000);
        assertThat(json(selfTarget).path("message").asString()).isEqualTo("驳回目标节点不能是当前节点");

        HttpResponse<String> endTarget = post(TASKS_PATH + "/" + taskA + "/reject", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "end", "comment", "x")), null);
        assertThat(endTarget.statusCode()).isEqualTo(400);
        assertThat(json(endTarget).path("message").asString()).isEqualTo("驳回目标节点不存在或不是用户任务: end");

        HttpResponse<String> ghostTarget = post(TASKS_PATH + "/" + taskA + "/reject", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "ghostNode", "comment", "x")), null);
        assertThat(ghostTarget.statusCode()).isEqualTo(400);
        assertThat(json(ghostTarget).path("message").asString())
                .isEqualTo("驳回目标节点不存在或不是用户任务: ghostNode");

        HttpResponse<String> outsiderReject = post(TASKS_PATH + "/" + taskA + "/reject",
                outsider.accessToken(), null, null);
        assertThat(outsiderReject.statusCode()).isEqualTo(403);
        assertThat(json(outsiderReject).path("message").asString()).isEqualTo("无权处理该任务");

        HttpResponse<String> rejected = post(TASKS_PATH + "/" + taskA + "/reject", approver.accessToken(), null, null);
        assertThat(rejected.statusCode()).isEqualTo(200);
        JsonNode rejectedData = data(rejected);
        assertThat(rejectedData.path("action").asString()).isEqualTo("REJECT");
        assertThat(rejectedData.path("status").asString()).isEqualTo("REJECTED");
        assertThat(rejectedData.path("taskId").asString()).isEqualTo(taskA);
        assertThat(rejectedData.path("taskDefinitionKey").asString()).isEqualTo("deptApprove");
        assertThat(rejectedData.path("targetNode").isNull()).isTrue();
        assertThat(rejectedData.path("operatorId").asString()).isEqualTo("9701");
        assertThat(rejectedData.path("processEnded").asBoolean()).isTrue();
        assertThat(rejectedData.path("activeTaskIds").size()).isZero();
        assertThat(rejectedData.path("idempotentReplay").asBoolean()).isFalse();

        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pidA).count()).isZero();
        HistoricProcessInstance historicA = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(pidA).singleResult();
        assertThat(historicA).isNotNull();
        assertThat(historicA.getEndTime()).isNotNull();
        assertThat(historicA.getDeleteReason()).isEqualTo("驳回: 驳回");
        List<Comment> rejectComments = taskService.getTaskComments(taskA, "reject");
        assertThat(rejectComments).hasSize(1);
        assertThat(rejectComments.get(0).getUserId()).isEqualTo("9701");
        assertThat(rejectComments.get(0).getFullMessage()).isEqualTo("驳回");

        // 自然幂等重放
        HttpResponse<String> rejectedReplay = post(TASKS_PATH + "/" + taskA + "/reject",
                approver.accessToken(), null, null);
        assertThat(rejectedReplay.statusCode()).isEqualTo(200);
        assertThat(data(rejectedReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(rejectedReplay).path("status").asString()).isEqualTo("REJECTED");
        assertThat(taskService.getTaskComments(taskA, "reject")).hasSize(1);

        // 已因驳回终止的流程，发起人撤回返回冲突
        HttpResponse<String> withdrawEnded = post(INSTANCES_PATH + "/" + pidA + "/withdraw",
                starter.accessToken(), null, null);
        assertThat(withdrawEnded.statusCode()).isEqualTo(409);
        assertThat(json(withdrawEnded).path("code").asInt()).isEqualTo(40900);
        assertThat(json(withdrawEnded).path("message").asString()).isEqualTo("流程实例已结束，无法撤回");

        // 流程 B：驳回到前序用户任务节点
        String businessKeyB = "WE-IT-REJ-B-" + UUID.randomUUID();
        HttpResponse<String> startedB = start(starter, businessKeyB, null, "deptApprover", "9701", "gmApprover", "9703");
        String pidB = data(startedB).path("processInstanceId").asString();
        String deptTaskB = data(startedB).path("activeTaskIds").get(0).asString();
        HttpResponse<String> deptApprovedB = post(TASKS_PATH + "/" + deptTaskB + "/approve",
                approver.accessToken(), null, "rej-b-dept-1");
        assertThat(deptApprovedB.statusCode()).isEqualTo(200);
        String gmTaskB = data(deptApprovedB).path("activeTaskIds").get(0).asString();
        Task gmTask = taskService.createTaskQuery().taskId(gmTaskB).singleResult();
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");

        HttpResponse<String> rejectedToNode = post(TASKS_PATH + "/" + gmTaskB + "/reject", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "deptApprove", "comment", "资料不全")), null);
        assertThat(rejectedToNode.statusCode()).isEqualTo(200);
        JsonNode toNodeData = data(rejectedToNode);
        assertThat(toNodeData.path("action").asString()).isEqualTo("REJECT");
        assertThat(toNodeData.path("status").asString()).isEqualTo("REJECTED_TO_NODE");
        assertThat(toNodeData.path("taskId").asString()).isEqualTo(gmTaskB);
        assertThat(toNodeData.path("taskDefinitionKey").asString()).isEqualTo("gmApprove");
        assertThat(toNodeData.path("targetNode").asString()).isEqualTo("deptApprove");
        assertThat(toNodeData.path("operatorId").asString()).isEqualTo("9703");
        assertThat(toNodeData.path("comment").asString()).isEqualTo("资料不全");
        assertThat(toNodeData.path("processEnded").asBoolean()).isFalse();
        assertThat(toNodeData.path("activeTaskIds").size()).isEqualTo(1);
        String movedTaskId = toNodeData.path("activeTaskIds").get(0).asString();
        assertThat(movedTaskId).isNotEqualTo(deptTaskB).isNotEqualTo(gmTaskB);

        Task movedTask = taskService.createTaskQuery().taskId(movedTaskId).singleResult();
        assertThat(movedTask).isNotNull();
        assertThat(movedTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(movedTask.getAssignee()).isEqualTo("9701");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pidB).count()).isEqualTo(1);

        List<Comment> movedRejectComments = taskService.getTaskComments(gmTaskB, "reject");
        assertThat(movedRejectComments).hasSize(1);
        assertThat(movedRejectComments.get(0).getUserId()).isEqualTo("9703");
        assertThat(movedRejectComments.get(0).getFullMessage()).isEqualTo("资料不全");

        // 原总经理任务已被迁移结束：再用新幂等键提交返回任务已处理
        HttpResponse<String> oldGmTask = post(TASKS_PATH + "/" + gmTaskB + "/approve",
                gm.accessToken(), null, "after-move-old-gm");
        assertThat(oldGmTask.statusCode()).isEqualTo(409);
        assertThat(json(oldGmTask).path("message").asString()).isEqualTo("任务已处理，请勿重复提交");

        // 被退回后的部门任务可重新审批并再次推进到总经理节点
        HttpResponse<String> reApproved = post(TASKS_PATH + "/" + movedTaskId + "/approve",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "补充完毕")), "rej-b-dept-2");
        assertThat(reApproved.statusCode()).isEqualTo(200);
        assertThat(data(reApproved).path("status").asString()).isEqualTo("APPROVED");
        assertThat(data(reApproved).path("processEnded").asBoolean()).isFalse();
        assertThat(data(reApproved).path("activeTaskIds").size()).isEqualTo(1);
        String newGmTaskId = data(reApproved).path("activeTaskIds").get(0).asString();
        Task newGmTask = taskService.createTaskQuery().taskId(newGmTaskId).singleResult();
        assertThat(newGmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(newGmTask.getAssignee()).isEqualTo("9703");
    }

    @Test
    void withdrawEnforcesInitiatorAndIdempotency() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session gm = login("it_we_gm");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        HttpResponse<String> missing = post(INSTANCES_PATH + "/no-such-pid/withdraw", starter.accessToken(), null, null);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missing).path("message").asString()).isEqualTo("流程实例不存在: no-such-pid");

        String businessKey = "WE-IT-WD-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, businessKey, null, "deptApprover", "9701", "gmApprover", "9703");
        String pid = data(started).path("processInstanceId").asString();
        String taskId = data(started).path("activeTaskIds").get(0).asString();

        for (Session nonStarter : List.of(approver, outsider)) {
            HttpResponse<String> denied = post(INSTANCES_PATH + "/" + pid + "/withdraw",
                    nonStarter.accessToken(), null, null);
            assertThat(denied.statusCode()).isEqualTo(403);
            assertThat(json(denied).path("code").asInt()).isEqualTo(40300);
            assertThat(json(denied).path("message").asString()).isEqualTo("只有流程发起人可以撤回");
        }

        HttpResponse<String> withdrawn = post(INSTANCES_PATH + "/" + pid + "/withdraw", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", "信息填错")), null);
        assertThat(withdrawn.statusCode()).isEqualTo(200);
        JsonNode data = data(withdrawn);
        assertThat(data.path("action").asString()).isEqualTo("WITHDRAW");
        assertThat(data.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(data.path("processInstanceId").asString()).isEqualTo(pid);
        assertThat(data.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(data.path("businessKey").asString()).isEqualTo(businessKey);
        assertThat(data.path("operatorId").asString()).isEqualTo("9700");
        assertThat(data.path("comment").asString()).isEqualTo("信息填错");
        assertThat(data.path("processEnded").asBoolean()).isTrue();
        assertThat(data.path("activeTaskIds").size()).isZero();
        assertThat(data.path("idempotentReplay").asBoolean()).isFalse();

        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isZero();
        HistoricProcessInstance historic = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(pid).singleResult();
        assertThat(historic).isNotNull();
        assertThat(historic.getEndTime()).isNotNull();
        assertThat(historic.getDeleteReason()).isEqualTo("信息填错");
        List<Comment> withdrawComments = taskService.getTaskComments(taskId, "withdraw");
        assertThat(withdrawComments).hasSize(1);
        assertThat(withdrawComments.get(0).getUserId()).isEqualTo("9700");
        assertThat(withdrawComments.get(0).getFullMessage()).isEqualTo("信息填错");

        HttpResponse<String> replay = post(INSTANCES_PATH + "/" + pid + "/withdraw", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", "信息填错")), null);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(data(replay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(replay).path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(taskService.getTaskComments(taskId, "withdraw")).hasSize(1);

        // 正常流转结束的流程不允许撤回
        String businessKeyB = "WE-IT-WD-B-" + UUID.randomUUID();
        HttpResponse<String> startedB = start(starter, businessKeyB, null, "deptApprover", "9701", "gmApprover", "9703");
        String pidB = data(startedB).path("processInstanceId").asString();
        String deptTaskB = data(startedB).path("activeTaskIds").get(0).asString();
        HttpResponse<String> approvedB = post(TASKS_PATH + "/" + deptTaskB + "/approve",
                approver.accessToken(), null, "wd-b-dept-1");
        assertThat(approvedB.statusCode()).isEqualTo(200);
        String gmTaskB = data(approvedB).path("activeTaskIds").get(0).asString();
        HttpResponse<String> completedB = post(TASKS_PATH + "/" + gmTaskB + "/approve",
                gm.accessToken(), null, "wd-b-gm-1");
        assertThat(completedB.statusCode()).isEqualTo(200);
        assertThat(data(completedB).path("processEnded").asBoolean()).isTrue();

        HttpResponse<String> withdrawCompleted = post(INSTANCES_PATH + "/" + pidB + "/withdraw",
                starter.accessToken(), null, "wd-after-complete");
        assertThat(withdrawCompleted.statusCode()).isEqualTo(409);
        assertThat(json(withdrawCompleted).path("code").asInt()).isEqualTo(40900);
        assertThat(json(withdrawCompleted).path("message").asString()).isEqualTo("流程实例已结束，无法撤回");
    }

    @Test
    void transferAndDelegateEnforceOwnershipAndDelegationSemantics() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session approver2 = login("it_we_approver2");
        Session gm = login("it_we_gm");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        String businessKey = "WE-IT-DELEGATE-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, businessKey, null, "deptApprover", "9701", "gmApprover", "9703");
        String pid = data(started).path("processInstanceId").asString();
        String taskId = data(started).path("activeTaskIds").get(0).asString();

        HttpResponse<String> missingTarget = post(TASKS_PATH + "/" + taskId + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", 999999)), null);
        assertThat(missingTarget.statusCode()).isEqualTo(400);
        assertThat(json(missingTarget).path("code").asInt()).isEqualTo(40000);
        assertThat(json(missingTarget).path("message").asString()).isEqualTo("转办目标用户不存在或已停用: 999999");

        HttpResponse<String> disabledTarget = post(TASKS_PATH + "/" + taskId + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_DISABLED_ID)), null);
        assertThat(disabledTarget.statusCode()).isEqualTo(400);
        assertThat(json(disabledTarget).path("message").asString())
                .isEqualTo("转办目标用户不存在或已停用: " + USER_DISABLED_ID);

        HttpResponse<String> selfTransfer = post(TASKS_PATH + "/" + taskId + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER_ID)), null);
        assertThat(selfTransfer.statusCode()).isEqualTo(400);
        assertThat(json(selfTransfer).path("message").asString()).isEqualTo("目标用户不能是当前办理人");

        HttpResponse<String> outsiderTransfer = post(TASKS_PATH + "/" + taskId + "/transfer", outsider.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null);
        assertThat(outsiderTransfer.statusCode()).isEqualTo(403);
        assertThat(json(outsiderTransfer).path("message").asString()).isEqualTo("只有当前办理人可以转办");

        // 转办：9701 -> 9702
        HttpResponse<String> transferred = post(TASKS_PATH + "/" + taskId + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID, "comment", "请代办")), "tr-key-1");
        assertThat(transferred.statusCode()).isEqualTo(200);
        JsonNode transferData = data(transferred);
        assertThat(transferData.path("action").asString()).isEqualTo("TRANSFER");
        assertThat(transferData.path("status").asString()).isEqualTo("TRANSFERRED");
        assertThat(transferData.path("operatorId").asString()).isEqualTo("9701");
        assertThat(transferData.path("assignee").asString()).isEqualTo("9702");
        assertThat(transferData.path("taskId").asString()).isEqualTo(taskId);
        assertThat(transferData.path("processEnded").asBoolean()).isFalse();
        assertThat(values(transferData.path("activeTaskIds"))).containsExactly(taskId);
        assertThat(taskService.createTaskQuery().taskId(taskId).singleResult().getAssignee()).isEqualTo("9702");
        List<Comment> transferComments = taskService.getTaskComments(taskId, "transfer");
        assertThat(transferComments).hasSize(1);
        assertThat(transferComments.get(0).getUserId()).isEqualTo("9701");
        assertThat(transferComments.get(0).getFullMessage()).isEqualTo("请代办");

        HttpResponse<String> transferReplay = post(TASKS_PATH + "/" + taskId + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID, "comment", "请代办")), "tr-key-1");
        assertThat(transferReplay.statusCode()).isEqualTo(200);
        assertThat(data(transferReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(transferReplay).path("assignee").asString()).isEqualTo("9702");

        HttpResponse<String> oldAssigneeApprove = post(TASKS_PATH + "/" + taskId + "/approve",
                approver.accessToken(), null, null);
        assertThat(oldAssigneeApprove.statusCode()).isEqualTo(403);
        assertThat(json(oldAssigneeApprove).path("message").asString()).isEqualTo("无权处理该任务");

        // 委派：9702 -> 9703
        HttpResponse<String> delegated = post(TASKS_PATH + "/" + taskId + "/delegate", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_GM_ID, "comment", "请复核")), "dg-key-1");
        assertThat(delegated.statusCode()).isEqualTo(200);
        JsonNode delegateData = data(delegated);
        assertThat(delegateData.path("action").asString()).isEqualTo("DELEGATE");
        assertThat(delegateData.path("status").asString()).isEqualTo("DELEGATED");
        assertThat(delegateData.path("operatorId").asString()).isEqualTo("9702");
        assertThat(delegateData.path("assignee").asString()).isEqualTo("9703");
        assertThat(delegateData.path("ownerId").asString()).isEqualTo("9702");
        assertThat(delegateData.path("processEnded").asBoolean()).isFalse();
        assertThat(values(delegateData.path("activeTaskIds"))).containsExactly(taskId);

        Task delegatedTask = taskService.createTaskQuery().taskId(taskId).singleResult();
        assertThat(delegatedTask.getDelegationState()).isEqualTo(DelegationState.PENDING);
        assertThat(delegatedTask.getAssignee()).isEqualTo("9703");
        assertThat(delegatedTask.getOwner()).isEqualTo("9702");
        List<Comment> delegateComments = taskService.getTaskComments(taskId, "delegate");
        assertThat(delegateComments).hasSize(1);
        assertThat(delegateComments.get(0).getUserId()).isEqualTo("9702");
        assertThat(delegateComments.get(0).getFullMessage()).isEqualTo("请复核");

        // 委派期间原办理人不能同意；被委派人不能转办/加签/委托
        HttpResponse<String> ownerApproveDuringDelegation = post(TASKS_PATH + "/" + taskId + "/approve",
                approver2.accessToken(), null, null);
        assertThat(ownerApproveDuringDelegation.statusCode()).isEqualTo(403);
        assertThat(json(ownerApproveDuringDelegation).path("message").asString())
                .isEqualTo("任务已委派给其他用户，等待被委派人处理");

        HttpResponse<String> delegateeTransfer = post(TASKS_PATH + "/" + taskId + "/transfer", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER_ID)), null);
        assertThat(delegateeTransfer.statusCode()).isEqualTo(409);
        assertThat(json(delegateeTransfer).path("message").asString())
                .isEqualTo("任务处于委派处理中，需被委派人处理退回后再转办");

        HttpResponse<String> delegateeAddSign = post(TASKS_PATH + "/" + taskId + "/add-sign", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER_ID))), null);
        assertThat(delegateeAddSign.statusCode()).isEqualTo(409);
        assertThat(json(delegateeAddSign).path("message").asString())
                .isEqualTo("任务处于委派处理中，需被委派人处理退回后再加签");

        HttpResponse<String> delegateeDelegate = post(TASKS_PATH + "/" + taskId + "/delegate", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER_ID)), null);
        assertThat(delegateeDelegate.statusCode()).isEqualTo(409);
        assertThat(json(delegateeDelegate).path("message").asString())
                .isEqualTo("任务处于委派处理中，需被委派人处理退回后再委派");

        // 被委派人同意：退回原办理人确认
        HttpResponse<String> resolved = post(TASKS_PATH + "/" + taskId + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "复核完毕")), "dg-resolve-1");
        assertThat(resolved.statusCode()).isEqualTo(200);
        JsonNode resolvedData = data(resolved);
        assertThat(resolvedData.path("action").asString()).isEqualTo("APPROVE");
        assertThat(resolvedData.path("status").asString()).isEqualTo("DELEGATE_RESOLVED");
        assertThat(resolvedData.path("operatorId").asString()).isEqualTo("9703");
        assertThat(resolvedData.path("assignee").asString()).isEqualTo("9702");
        assertThat(resolvedData.path("ownerId").asString()).isEqualTo("9702");
        assertThat(resolvedData.path("comment").asString()).isEqualTo("复核完毕");
        assertThat(resolvedData.path("processEnded").asBoolean()).isFalse();
        assertThat(values(resolvedData.path("activeTaskIds"))).containsExactly(taskId);

        Task afterResolve = taskService.createTaskQuery().taskId(taskId).singleResult();
        assertThat(afterResolve).isNotNull();
        assertThat(afterResolve.getAssignee()).isEqualTo("9702");
        assertThat(afterResolve.getDelegationState()).isNotEqualTo(DelegationState.PENDING);
        assertThat(taskService.getTaskComments(taskId, "approve")).hasSize(1);

        // 原办理人确认同意，推进到总经理节点
        HttpResponse<String> ownerApproved = post(TASKS_PATH + "/" + taskId + "/approve", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "已复核")), "after-resolve-1");
        assertThat(ownerApproved.statusCode()).isEqualTo(200);
        JsonNode ownerApprovedData = data(ownerApproved);
        assertThat(ownerApprovedData.path("status").asString()).isEqualTo("APPROVED");
        assertThat(ownerApprovedData.path("processEnded").asBoolean()).isFalse();
        assertThat(ownerApprovedData.path("activeTaskIds").size()).isEqualTo(1);
        String gmTaskId = ownerApprovedData.path("activeTaskIds").get(0).asString();
        Task gmTask = taskService.createTaskQuery().taskId(gmTaskId).singleResult();
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo("9703");
        assertThat(taskService.getTaskComments(taskId, "approve")).hasSize(2);

        HttpResponse<String> completed = post(TASKS_PATH + "/" + gmTaskId + "/approve", gm.accessToken(), null, "final-1");
        assertThat(completed.statusCode()).isEqualTo(200);
        assertThat(data(completed).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(data(completed).path("processEnded").asBoolean()).isTrue();
    }

    @Test
    void addSignRequiresAllParticipantsAndAllowsParticipantReject() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session approver2 = login("it_we_approver2");
        Session gm = login("it_we_gm");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        // 流程 A：共同同意后推进
        String businessKeyA = "WE-IT-SIGN-A-" + UUID.randomUUID();
        HttpResponse<String> startedA = start(starter, businessKeyA, null, "deptApprover", "9701", "gmApprover", "9703");
        String pidA = data(startedA).path("processInstanceId").asString();
        String taskA = data(startedA).path("activeTaskIds").get(0).asString();

        HttpResponse<String> outsiderAddSign = post(TASKS_PATH + "/" + taskA + "/add-sign", outsider.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID))), null);
        assertThat(outsiderAddSign.statusCode()).isEqualTo(403);
        assertThat(json(outsiderAddSign).path("message").asString()).isEqualTo("只有当前办理人可以加签");

        HttpResponse<String> emptyUsers = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of())), null);
        assertThat(emptyUsers.statusCode()).isEqualTo(400);
        assertThat(json(emptyUsers).path("code").asInt()).isEqualTo(40001);
        assertThat(json(emptyUsers).path("message").asString()).contains("加签用户不能为空");

        HttpResponse<String> selfAddSign = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER_ID))), null);
        assertThat(selfAddSign.statusCode()).isEqualTo(400);
        assertThat(json(selfAddSign).path("code").asInt()).isEqualTo(40000);
        assertThat(json(selfAddSign).path("message").asString()).isEqualTo("不能给自己加签");

        HttpResponse<String> disabledAddSign = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_DISABLED_ID))), null);
        assertThat(disabledAddSign.statusCode()).isEqualTo(400);
        assertThat(json(disabledAddSign).path("message").asString())
                .isEqualTo("加签用户不存在或已停用: " + USER_DISABLED_ID);

        HttpResponse<String> added = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID, USER_GM_ID),
                        "comment", "共同复核")), "as-key-1");
        assertThat(added.statusCode()).isEqualTo(200);
        JsonNode addedData = data(added);
        assertThat(addedData.path("action").asString()).isEqualTo("ADD_SIGN");
        assertThat(addedData.path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(addedData.path("taskId").asString()).isEqualTo(taskA);
        assertThat(addedData.path("operatorId").asString()).isEqualTo("9701");
        assertThat(addedData.path("assignee").asString()).isEqualTo("9701");
        assertThat(addedData.path("processEnded").asBoolean()).isFalse();
        assertThat(values(addedData.path("activeTaskIds"))).containsExactly(taskA);
        assertThat(values(addedData.path("pendingUserIds"))).containsExactly("9701", "9702", "9703");
        assertThat(taskService.getVariableLocal(taskA, "wfAddSignParticipants")).isEqualTo("9701,9702,9703");
        Set<String> addSignLinkUsers = taskService.getIdentityLinksForTask(taskA).stream()
                .filter(link -> "addSign".equals(link.getType()))
                .map(IdentityLink::getUserId)
                .collect(java.util.stream.Collectors.toSet());
        assertThat(addSignLinkUsers).containsExactlyInAnyOrder("9702", "9703");
        List<Comment> addSignComments = taskService.getTaskComments(taskA, "add_sign");
        assertThat(addSignComments).hasSize(1);
        assertThat(addSignComments.get(0).getUserId()).isEqualTo("9701");
        assertThat(addSignComments.get(0).getFullMessage()).isEqualTo("共同复核");

        HttpResponse<String> addSignReplay = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID, USER_GM_ID),
                        "comment", "共同复核")), "as-key-1");
        assertThat(addSignReplay.statusCode()).isEqualTo(200);
        assertThat(data(addSignReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(addSignReplay).path("status").asString()).isEqualTo("SIGN_PENDING");

        HttpResponse<String> duplicateUser = post(TASKS_PATH + "/" + taskA + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID))), "as-dup-1");
        assertThat(duplicateUser.statusCode()).isEqualTo(400);
        assertThat(json(duplicateUser).path("message").asString())
                .isEqualTo("用户已在当前任务办理或加签列表中: 9702");

        HttpResponse<String> transferBlocked = post(TASKS_PATH + "/" + taskA + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null);
        assertThat(transferBlocked.statusCode()).isEqualTo(409);
        assertThat(json(transferBlocked).path("message").asString()).isEqualTo("存在待处理加签，不能转办");

        HttpResponse<String> delegateBlocked = post(TASKS_PATH + "/" + taskA + "/delegate", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null);
        assertThat(delegateBlocked.statusCode()).isEqualTo(409);
        assertThat(json(delegateBlocked).path("message").asString()).isEqualTo("存在待处理加签，不能委派");

        HttpResponse<String> outsiderApprove = post(TASKS_PATH + "/" + taskA + "/approve",
                outsider.accessToken(), null, null);
        assertThat(outsiderApprove.statusCode()).isEqualTo(403);
        assertThat(json(outsiderApprove).path("message").asString()).isEqualTo("无权处理该任务");

        HttpResponse<String> firstApprove = post(TASKS_PATH + "/" + taskA + "/approve", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "同意")), "as-ap1");
        assertThat(firstApprove.statusCode()).isEqualTo(200);
        JsonNode firstData = data(firstApprove);
        assertThat(firstData.path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(firstData.path("processEnded").asBoolean()).isFalse();
        assertThat(firstData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(values(firstData.path("activeTaskIds"))).containsExactly(taskA);
        assertThat(values(firstData.path("pendingUserIds"))).containsExactly("9702", "9703");
        assertThat(taskService.getVariableLocal(taskA, "wfAddSignApproved")).isEqualTo("9701");
        assertThat(taskService.createTaskQuery().taskId(taskA).count()).isEqualTo(1);
        assertThat(taskService.getTaskComments(taskA, "approve")).hasSize(1);

        // 已同意参与人换幂等键再次提交：仍返回 SIGN_PENDING 且不重复写评论
        HttpResponse<String> firstApproveAgain = post(TASKS_PATH + "/" + taskA + "/approve", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "同意")), "as-ap1-again");
        assertThat(firstApproveAgain.statusCode()).isEqualTo(200);
        JsonNode firstAgainData = data(firstApproveAgain);
        assertThat(firstAgainData.path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(firstAgainData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(values(firstAgainData.path("pendingUserIds"))).containsExactly("9702", "9703");
        assertThat(taskService.getTaskComments(taskA, "approve")).hasSize(1);

        HttpResponse<String> secondApprove = post(TASKS_PATH + "/" + taskA + "/approve", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "同意")), "as-ap2");
        assertThat(secondApprove.statusCode()).isEqualTo(200);
        assertThat(data(secondApprove).path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(values(data(secondApprove).path("pendingUserIds"))).containsExactly("9703");
        assertThat(taskService.getTaskComments(taskA, "approve")).hasSize(2);

        HttpResponse<String> lastApprove = post(TASKS_PATH + "/" + taskA + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "同意")), "as-ap3");
        assertThat(lastApprove.statusCode()).isEqualTo(200);
        JsonNode lastData = data(lastApprove);
        assertThat(lastData.path("action").asString()).isEqualTo("APPROVE");
        assertThat(lastData.path("status").asString()).isEqualTo("APPROVED");
        assertThat(lastData.path("taskId").asString()).isEqualTo(taskA);
        assertThat(lastData.path("processEnded").asBoolean()).isFalse();
        assertThat(lastData.path("activeTaskIds").size()).isEqualTo(1);
        String nextTaskId = lastData.path("activeTaskIds").get(0).asString();
        assertThat(nextTaskId).isNotEqualTo(taskA);
        Task nextTask = taskService.createTaskQuery().taskId(nextTaskId).singleResult();
        assertThat(nextTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(nextTask.getAssignee()).isEqualTo("9703");
        List<Comment> jointApproveComments = taskService.getTaskComments(taskA, "approve");
        assertThat(jointApproveComments).hasSize(3);
        assertThat(jointApproveComments.stream().map(Comment::getUserId).toList())
                .containsExactlyInAnyOrder("9701", "9702", "9703");

        HttpResponse<String> completed = post(TASKS_PATH + "/" + nextTaskId + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "终审同意")), "as-final-1");
        assertThat(completed.statusCode()).isEqualTo(200);
        assertThat(data(completed).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(data(completed).path("processEnded").asBoolean()).isTrue();

        // 流程 B：追加加签人，且加签参与人可直接驳回
        String businessKeyB = "WE-IT-SIGN-B-" + UUID.randomUUID();
        HttpResponse<String> startedB = start(starter, businessKeyB, null, "deptApprover", "9701", "gmApprover", "9703");
        String pidB = data(startedB).path("processInstanceId").asString();
        String taskB = data(startedB).path("activeTaskIds").get(0).asString();

        HttpResponse<String> addOne = post(TASKS_PATH + "/" + taskB + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID))), "as-b1");
        assertThat(addOne.statusCode()).isEqualTo(200);
        assertThat(values(data(addOne).path("pendingUserIds"))).containsExactly("9701", "9702");

        HttpResponse<String> addMore = post(TASKS_PATH + "/" + taskB + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_GM_ID))), "as-b2");
        assertThat(addMore.statusCode()).isEqualTo(200);
        assertThat(values(data(addMore).path("pendingUserIds"))).containsExactly("9701", "9702", "9703");
        assertThat(taskService.getVariableLocal(taskB, "wfAddSignParticipants")).isEqualTo("9701,9702,9703");

        HttpResponse<String> participantApprove = post(TASKS_PATH + "/" + taskB + "/approve", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "部分同意")), "as-b3");
        assertThat(participantApprove.statusCode()).isEqualTo(200);
        assertThat(data(participantApprove).path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(values(data(participantApprove).path("pendingUserIds"))).containsExactly("9701", "9703");

        HttpResponse<String> participantReject = post(TASKS_PATH + "/" + taskB + "/reject", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "加签驳回")), "as-b4");
        assertThat(participantReject.statusCode()).isEqualTo(200);
        JsonNode participantRejectData = data(participantReject);
        assertThat(participantRejectData.path("status").asString()).isEqualTo("REJECTED");
        assertThat(participantRejectData.path("processEnded").asBoolean()).isTrue();
        assertThat(participantRejectData.path("activeTaskIds").size()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pidB).count()).isZero();
        List<Comment> participantRejectComments = taskService.getTaskComments(taskB, "reject");
        assertThat(participantRejectComments).hasSize(1);
        assertThat(participantRejectComments.get(0).getUserId()).isEqualTo("9702");
        assertThat(participantRejectComments.get(0).getFullMessage()).isEqualTo("加签驳回");
    }

    @Test
    void urgeEnforcesParticipantsCooldownAndCounter() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session approver2 = login("it_we_approver2");
        Session outsider = login("it_we_outsider");
        deployFlow(starter);

        String businessKey = "WE-IT-URGE-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, businessKey, null, "deptApprover", "9701", "gmApprover", "9703");
        String pid = data(started).path("processInstanceId").asString();
        String taskId = data(started).path("activeTaskIds").get(0).asString();

        HttpResponse<String> forbidden = post(TASKS_PATH + "/" + taskId + "/urge", outsider.accessToken(), null, null);
        assertThat(forbidden.statusCode()).isEqualTo(403);
        assertThat(json(forbidden).path("code").asInt()).isEqualTo(40300);
        assertThat(json(forbidden).path("message").asString()).isEqualTo("只有流程发起人或当前任务办理人可以催办");

        HttpResponse<String> urgedByStarter = post(TASKS_PATH + "/" + taskId + "/urge", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("message", "请尽快审批")), null);
        assertThat(urgedByStarter.statusCode()).isEqualTo(200);
        JsonNode starterUrgeData = data(urgedByStarter);
        assertThat(starterUrgeData.path("action").asString()).isEqualTo("URGE");
        assertThat(starterUrgeData.path("status").asString()).isEqualTo("URGED");
        assertThat(starterUrgeData.path("taskId").asString()).isEqualTo(taskId);
        assertThat(starterUrgeData.path("operatorId").asString()).isEqualTo("9700");
        assertThat(starterUrgeData.path("assignee").asString()).isEqualTo("9701");
        assertThat(starterUrgeData.path("comment").asString()).isEqualTo("请尽快审批");
        assertThat(starterUrgeData.path("urgeCount").asInt()).isEqualTo(1);
        assertThat(starterUrgeData.path("processEnded").asBoolean()).isFalse();
        assertThat(starterUrgeData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(taskService.getVariableLocal(taskId, "wfUrgeCount")).isEqualTo(1);
        List<Comment> urgeComments = taskService.getTaskComments(taskId, "urge");
        assertThat(urgeComments).hasSize(1);
        assertThat(urgeComments.get(0).getUserId()).isEqualTo("9700");
        assertThat(urgeComments.get(0).getFullMessage()).isEqualTo("请尽快审批");

        // 60 秒冷却期内同操作人自然幂等重放：计数与评论不增加
        HttpResponse<String> starterReplay = post(TASKS_PATH + "/" + taskId + "/urge", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("message", "请尽快审批")), null);
        assertThat(starterReplay.statusCode()).isEqualTo(200);
        assertThat(data(starterReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(starterReplay).path("urgeCount").asInt()).isEqualTo(1);
        assertThat(taskService.getVariableLocal(taskId, "wfUrgeCount")).isEqualTo(1);
        assertThat(taskService.getTaskComments(taskId, "urge")).hasSize(1);

        Set<String> urgeKeys = redis.keys("oa:wf:idem:*urge*");
        assertThat(urgeKeys).isNotNull().isNotEmpty();
        for (String key : urgeKeys) {
            Long ttl = redis.getExpire(key);
            assertThat(ttl).as("催办幂等键 TTL %s", key).isNotNull().isBetween(1L, 60L);
        }

        HttpResponse<String> urgedByApprover = post(TASKS_PATH + "/" + taskId + "/urge",
                approver.accessToken(), null, null);
        assertThat(urgedByApprover.statusCode()).isEqualTo(200);
        JsonNode approverUrgeData = data(urgedByApprover);
        assertThat(approverUrgeData.path("status").asString()).isEqualTo("URGED");
        assertThat(approverUrgeData.path("operatorId").asString()).isEqualTo("9701");
        assertThat(approverUrgeData.path("urgeCount").asInt()).isEqualTo(2);
        assertThat(approverUrgeData.path("comment").isNull()).isTrue();
        assertThat(approverUrgeData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(taskService.getVariableLocal(taskId, "wfUrgeCount")).isEqualTo(2);
        List<Comment> allUrgeComments = taskService.getTaskComments(taskId, "urge");
        assertThat(allUrgeComments).hasSize(2);
        Comment approverUrgeComment = allUrgeComments.stream()
                .filter(comment -> "9701".equals(comment.getUserId())).findFirst().orElseThrow();
        assertThat(approverUrgeComment.getFullMessage()).isEqualTo("催办");

        HttpResponse<String> approverReplay = post(TASKS_PATH + "/" + taskId + "/urge",
                approver.accessToken(), null, null);
        assertThat(approverReplay.statusCode()).isEqualTo(200);
        assertThat(data(approverReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(approverReplay).path("urgeCount").asInt()).isEqualTo(2);
        assertThat(taskService.getVariableLocal(taskId, "wfUrgeCount")).isEqualTo(2);
        assertThat(taskService.getTaskComments(taskId, "urge")).hasSize(2);

        // 加签参与人也可以催办
        String businessKeyB = "WE-IT-URGE-B-" + UUID.randomUUID();
        HttpResponse<String> startedB = start(starter, businessKeyB, null, "deptApprover", "9701", "gmApprover", "9703");
        String pidB = data(startedB).path("processInstanceId").asString();
        String taskB = data(startedB).path("activeTaskIds").get(0).asString();
        HttpResponse<String> addSign = post(TASKS_PATH + "/" + taskB + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID))), "urge-b-add");
        assertThat(addSign.statusCode()).isEqualTo(200);

        HttpResponse<String> urgedByParticipant = post(TASKS_PATH + "/" + taskB + "/urge",
                approver2.accessToken(), jsonMapper.writeValueAsString(Map.of("message", "请尽快处理")), null);
        assertThat(urgedByParticipant.statusCode()).isEqualTo(200);
        assertThat(data(urgedByParticipant).path("status").asString()).isEqualTo("URGED");
        assertThat(data(urgedByParticipant).path("operatorId").asString()).isEqualTo("9702");
        assertThat(data(urgedByParticipant).path("urgeCount").asInt()).isEqualTo(1);
        assertThat(taskService.getVariableLocal(taskB, "wfUrgeCount")).isEqualTo(1);
        List<Comment> urgeBComments = taskService.getTaskComments(taskB, "urge");
        assertThat(urgeBComments).hasSize(1);
        assertThat(urgeBComments.get(0).getUserId()).isEqualTo("9702");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pidB).count()).isEqualTo(1);
        assertThat(pidB).isNotBlank();
    }

    @Test
    void permissionsValidationAuditAndOpenApi() throws Exception {
        Session starter = login("it_we_starter");
        Session approver = login("it_we_approver");
        Session basic = login("it_we_basic");
        HttpResponse<String> deployed = deployFlow(starter);
        assertThat(deployed.statusCode()).isEqualTo(200);
        String definitionId = data(deployed).path("definitions").get(0).path("id").asString();

        HttpResponse<String> me = request("GET", "/api/v1/auth/me", starter.accessToken(), null, null);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(values(json(me).path("data").path("permissions"))).contains(
                "workflow:instance:start", "workflow:instance:withdraw",
                "workflow:task:approve", "workflow:task:reject", "workflow:task:transfer",
                "workflow:task:add-sign", "workflow:task:delegate", "workflow:task:urge");

        // 基础用户无按钮权限：全部 8 个写接口 403 且不产生操作日志
        String validStart = jsonMapper.writeValueAsString(startBody("WE-IT-DENIED-" + UUID.randomUUID(),
                null, Map.of("deptApprover", "9701", "gmApprover", "9703")));
        List<String> deniedPaths = List.of(
                INSTANCES_PATH,
                INSTANCES_PATH + "/any-id/withdraw",
                TASKS_PATH + "/any-id/approve",
                TASKS_PATH + "/any-id/reject",
                TASKS_PATH + "/any-id/transfer",
                TASKS_PATH + "/any-id/add-sign",
                TASKS_PATH + "/any-id/delegate",
                TASKS_PATH + "/any-id/urge");
        List<String> deniedBodies = List.of(
                validStart,
                jsonMapper.writeValueAsString(Map.of("reason", "x")),
                jsonMapper.writeValueAsString(Map.of("comment", "x")),
                jsonMapper.writeValueAsString(Map.of("comment", "x")),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID))),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)),
                jsonMapper.writeValueAsString(Map.of("message", "x")));
        for (int i = 0; i < deniedPaths.size(); i++) {
            HttpResponse<String> denied = post(deniedPaths.get(i), basic.accessToken(), deniedBodies.get(i), null);
            assertThat(denied.statusCode()).as("基础用户访问 %s", deniedPaths.get(i)).isEqualTo(403);
            assertThat(json(denied).path("code").asInt()).isEqualTo(40300);
            assertThat(json(denied).path("message").asString()).isEqualTo("无权访问该资源");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?",
                Integer.class, USER_BASIC_ID)).isZero();

        // 未认证访问
        HttpResponse<String> unauth = request("POST", INSTANCES_PATH, null, validStart, null);
        assertThat(unauth.statusCode()).isEqualTo(401);
        assertThat(json(unauth).path("code").asInt()).isEqualTo(40100);

        // 参数校验：缺少流程定义 key
        HttpResponse<String> missingKey = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("businessKey", "WE-IT-VAL-1")), null);
        assertThat(missingKey.statusCode()).isEqualTo(400);
        assertThat(json(missingKey).path("code").asInt()).isEqualTo(40001);
        assertThat(json(missingKey).path("message").asString()).contains("流程定义 key 不能为空");

        // 非法幂等键
        HttpResponse<String> badIdempotency = post(INSTANCES_PATH, starter.accessToken(), validStart, "bad key!");
        assertThat(badIdempotency.statusCode()).isEqualTo(400);
        assertThat(json(badIdempotency).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badIdempotency).path("message").asString()).contains("幂等键");

        // 非法变量：保留变量 / null / 非标量
        Map<String, Object> reservedVars = new LinkedHashMap<>();
        reservedVars.put("initiatorUserId", "fake");
        reservedVars.put("deptApprover", "9701");
        reservedVars.put("gmApprover", "9703");
        HttpResponse<String> reserved = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(startBody("WE-IT-VAL-RESERVED-" + UUID.randomUUID(), null, reservedVars)), null);
        assertThat(reserved.statusCode()).isEqualTo(400);
        assertThat(json(reserved).path("message").asString()).isEqualTo("流程变量名 initiatorUserId 为系统保留变量");

        Map<String, Object> nullVars = new LinkedHashMap<>();
        nullVars.put("deptApprover", "9701");
        nullVars.put("gmApprover", "9703");
        nullVars.put("badNull", null);
        HttpResponse<String> nullValue = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(startBody("WE-IT-VAL-NULL-" + UUID.randomUUID(), null, nullVars)), null);
        assertThat(nullValue.statusCode()).isEqualTo(400);
        assertThat(json(nullValue).path("message").asString()).isEqualTo("流程变量 badNull 的值不能为空");

        Map<String, Object> unsupportedVars = new LinkedHashMap<>();
        unsupportedVars.put("deptApprover", "9701");
        unsupportedVars.put("gmApprover", "9703");
        unsupportedVars.put("badObject", Map.of("nested", "x"));
        HttpResponse<String> unsupportedValue = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(startBody("WE-IT-VAL-MAP-" + UUID.randomUUID(), null, unsupportedVars)), null);
        assertThat(unsupportedValue.statusCode()).isEqualTo(400);
        assertThat(json(unsupportedValue).path("message").asString())
                .isEqualTo("流程变量 badObject 仅支持字符串、布尔值、数字或字符串列表");

        // 不存在的流程定义
        Map<String, Object> unknownBody = new LinkedHashMap<>();
        unknownBody.put("processDefinitionKey", "noSuchFlow");
        unknownBody.put("businessKey", "WE-IT-UNKNOWN-" + UUID.randomUUID());
        HttpResponse<String> unknownDefinition = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(unknownBody), null);
        assertThat(unknownDefinition.statusCode()).isEqualTo(404);
        assertThat(json(unknownDefinition).path("code").asInt()).isEqualTo(40400);
        assertThat(json(unknownDefinition).path("message").asString()).isEqualTo("流程定义不存在: noSuchFlow");

        // 不存在的任务
        HttpResponse<String> missingTask = post(TASKS_PATH + "/no-such-task/approve",
                approver.accessToken(), null, null);
        assertThat(missingTask.statusCode()).isEqualTo(404);
        assertThat(json(missingTask).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missingTask).path("message").asString()).isEqualTo("任务不存在: no-such-task");

        // 正常启动 + 同意 + 撤回，核验操作日志
        String businessKey = "WE-IT-AUDIT-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, businessKey, null, "deptApprover", "9701", "gmApprover", "9703");
        assertThat(started.statusCode()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        String deptTaskId = data(started).path("activeTaskIds").get(0).asString();
        Map<String, Object> startLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri,
                       status, error_msg, ip, user_agent, oper_at
                FROM sys_oper_log
                WHERE module = '流程执行' AND operation = '启动流程'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) startLog.get("user_id")).longValue()).isEqualTo(USER_STARTER_ID);
        assertThat(startLog.get("username")).isEqualTo("it_we_starter");
        assertThat(startLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(startLog.get("request_method")).isEqualTo("POST");
        assertThat(startLog.get("request_uri")).isEqualTo(INSTANCES_PATH);
        assertThat(startLog.get("status")).isEqualTo(1);
        assertThat(startLog.get("error_msg")).isNull();
        assertThat(startLog.get("ip")).isEqualTo("127.0.0.1");
        assertThat(startLog.get("user_agent")).isEqualTo(DEFAULT_UA);
        assertThat(startLog.get("oper_at")).isNotNull();

        HttpResponse<String> approved = post(TASKS_PATH + "/" + deptTaskId + "/approve",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "同意")), null);
        assertThat(approved.statusCode()).isEqualTo(200);
        Map<String, Object> approveLog = jdbc.queryForMap("""
                SELECT user_id, operation, oper_type, request_uri, status
                FROM sys_oper_log
                WHERE module = '流程执行' AND operation = '同意审批任务'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) approveLog.get("user_id")).longValue()).isEqualTo(USER_APPROVER_ID);
        assertThat(approveLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(approveLog.get("request_uri")).isEqualTo(TASKS_PATH + "/" + deptTaskId + "/approve");
        assertThat(approveLog.get("status")).isEqualTo(1);

        HttpResponse<String> withdrawn = post(INSTANCES_PATH + "/" + pid + "/withdraw",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", "审计撤回")), null);
        assertThat(withdrawn.statusCode()).isEqualTo(200);
        Map<String, Object> withdrawLog = jdbc.queryForMap("""
                SELECT user_id, operation, oper_type, request_uri, status
                FROM sys_oper_log
                WHERE module = '流程执行' AND operation = '撤回流程'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) withdrawLog.get("user_id")).longValue()).isEqualTo(USER_STARTER_ID);
        assertThat(withdrawLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(withdrawLog.get("request_uri")).isEqualTo(INSTANCES_PATH + "/" + pid + "/withdraw");
        assertThat(withdrawLog.get("status")).isEqualTo(1);

        // 挂起流程定义后启动返回冲突
        HttpResponse<String> suspended = post(DEFINITIONS_PATH + "/" + definitionId + "/suspend",
                starter.accessToken(), null, null);
        assertThat(suspended.statusCode()).isEqualTo(200);
        Map<String, Object> suspendedBody = new LinkedHashMap<>();
        suspendedBody.put("processDefinitionKey", PROCESS_KEY);
        suspendedBody.put("businessKey", "WE-IT-SUSPENDED-" + UUID.randomUUID());
        suspendedBody.put("variables", Map.of("deptApprover", "9701", "gmApprover", "9703"));
        HttpResponse<String> startSuspended = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(suspendedBody), null);
        assertThat(startSuspended.statusCode()).isEqualTo(409);
        assertThat(json(startSuspended).path("code").asInt()).isEqualTo(40900);
        assertThat(json(startSuspended).path("message").asString())
                .isEqualTo("流程定义已挂起，无法启动: " + PROCESS_KEY);

        // OpenAPI 版本与路径
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.14.0");
        JsonNode paths = body.path("paths");
        assertThat(paths.has(INSTANCES_PATH)).isTrue();
        assertThat(paths.has(INSTANCES_PATH + "/{processInstanceId}/withdraw")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/approve")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/reject")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/transfer")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/add-sign")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/delegate")).isTrue();
        assertThat(paths.has(TASKS_PATH + "/{taskId}/urge")).isTrue();
    }

    private void assertNoResidue() {
        assertThat(repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").count()).isZero();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey(PROCESS_KEY).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RE_PROCDEF WHERE KEY_ = ?", Integer.class, PROCESS_KEY)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_GE_BYTEARRAY WHERE DEPLOYMENT_ID_ IS NOT NULL", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_RU_EXECUTION", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_RU_TASK", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_RU_IDENTITYLINK", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_PROCINST", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_TASKINST", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_COMMENT", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_process_variable", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_approval_record", Integer.class)).isZero();
        Set<String> wfKeys = redis.keys("oa:wf:*");
        assertThat(wfKeys == null || wfKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT执行部门', 'IT_WE_DEPT_9700', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT执行管理员', 'IT_WE_ADMIN', 4, 0, 1, 0),
                (?, 'IT执行基础用户', 'IT_WE_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_we_starter',   ?, 'IT执行发起人', ?, 1, 0),
                (?, 'it_we_approver',  ?, 'IT部门审批人', ?, 1, 0),
                (?, 'it_we_approver2', ?, 'IT复核审批人', ?, 1, 0),
                (?, 'it_we_gm',        ?, 'IT总经理',     ?, 1, 0),
                (?, 'it_we_outsider',  ?, 'IT无关用户',   ?, 1, 0),
                (?, 'it_we_basic',     ?, 'IT基础用户',   ?, 1, 0),
                (?, 'it_we_disabled',  ?, 'IT停用用户',   ?, 0, 0)
                """, USER_STARTER_ID, encodedPassword, DEPT_ID,
                USER_APPROVER_ID, encodedPassword, DEPT_ID,
                USER_APPROVER2_ID, encodedPassword, DEPT_ID,
                USER_GM_ID, encodedPassword, DEPT_ID,
                USER_OUTSIDER_ID, encodedPassword, DEPT_ID,
                USER_BASIC_ID, encodedPassword, DEPT_ID,
                USER_DISABLED_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (9700, 0,    '流程执行测试目录', 'M', '/workflow-exec-test',           NULL,                         NULL,                             1, 1, 1, 0),
                (9701, 9700, '流程执行页',       'C', '/workflow-exec-test/execution', 'workflow/execution/index',   'workflow:execution:view',        1, 1, 1, 0),
                (9702, 9701, '查询流程定义',     'F', NULL,                              NULL,                         'workflow:definition:list',       1, 1, 1, 0),
                (9703, 9701, '部署流程定义',     'F', NULL,                              NULL,                         'workflow:definition:deploy',     2, 1, 1, 0),
                (9704, 9701, '启停流程定义',     'F', NULL,                              NULL,                         'workflow:definition:update',     3, 1, 1, 0),
                (9705, 9701, '启动流程',         'F', NULL,                              NULL,                         'workflow:instance:start',        4, 1, 1, 0),
                (9706, 9701, '撤回流程',         'F', NULL,                              NULL,                         'workflow:instance:withdraw',     5, 1, 1, 0),
                (9707, 9701, '同意审批任务',     'F', NULL,                              NULL,                         'workflow:task:approve',          6, 1, 1, 0),
                (9708, 9701, '驳回审批任务',     'F', NULL,                              NULL,                         'workflow:task:reject',           7, 1, 1, 0),
                (9709, 9701, '转办审批任务',     'F', NULL,                              NULL,                         'workflow:task:transfer',         8, 1, 1, 0),
                (9710, 9701, '加签审批任务',     'F', NULL,                              NULL,                         'workflow:task:add-sign',         9, 1, 1, 0),
                (9711, 9701, '委派审批任务',     'F', NULL,                              NULL,                         'workflow:task:delegate',        10, 1, 1, 0),
                (9712, 9701, '催办审批任务',     'F', NULL,                              NULL,                         'workflow:task:urge',            11, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """, USER_STARTER_ID, ROLE_ADMIN_ID,
                USER_APPROVER_ID, ROLE_ADMIN_ID,
                USER_APPROVER2_ID, ROLE_ADMIN_ID,
                USER_GM_ID, ROLE_ADMIN_ID,
                USER_OUTSIDER_ID, ROLE_ADMIN_ID,
                USER_BASIC_ID, ROLE_BASIC_ID);

        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES "
                + "(?, 9700), (?, 9701), (?, 9702), (?, 9703), (?, 9704), (?, 9705), (?, 9706), "
                + "(?, 9707), (?, 9708), (?, 9709), (?, 9710), (?, 9711), (?, 9712), "
                + "(?, 9700), (?, 9701)",
                ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID,
                ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID,
                ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID,
                ROLE_BASIC_ID, ROLE_BASIC_ID);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'WE-IT-%'");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE operator_id BETWEEN 9700 AND 9799 OR business_key LIKE 'WE-IT-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE initiator_id BETWEEN 9700 AND 9799 OR business_key LIKE 'WE-IT-%'
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9700 AND 9799 OR username LIKE 'it_we_%' OR user_agent LIKE 'OA-WE-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9700 AND 9799 OR username LIKE 'it_we_%' OR user_agent LIKE 'OA-WE-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9700 AND 9799");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9700 AND 9799");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9700 AND 9799");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9700 AND 9799");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9700 AND 9799");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9700 AND 9799");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
        Set<String> wfKeys = redis.keys("oa:wf:*");
        if (wfKeys != null && !wfKeys.isEmpty()) {
            redis.delete(wfKeys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, DEFAULT_UA);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> deployFlow(Session session) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of(
                "name", DEPLOYMENT_PREFIX + "执行测试流程-" + UUID.randomUUID(),
                "bpmnXml", bpmnXml()));
        return post(DEFINITIONS_PATH + "/deploy", session.accessToken(), body, null);
    }

    private HttpResponse<String> start(Session session, String businessKey, String formKey, String... pairs)
            throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            variables.put(pairs[i], pairs[i + 1]);
        }
        return post(INSTANCES_PATH, session.accessToken(),
                jsonMapper.writeValueAsString(startBody(businessKey, formKey, variables)), null);
    }

    private static Map<String, Object> startBody(String businessKey, String formKey, Map<String, Object> variables) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processDefinitionKey", PROCESS_KEY);
        body.put("businessKey", businessKey);
        if (formKey != null) {
            body.put("formKey", formKey);
        }
        body.put("variables", variables);
        return body;
    }

    private HttpResponse<String> post(String path, String bearerToken, String body, String idempotencyKey)
            throws Exception {
        return request("POST", path, bearerToken, body, idempotencyKey);
    }

    private HttpResponse<String> request(String method, String path, String bearerToken, String body,
            String idempotencyKey) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", DEFAULT_UA);
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        if (idempotencyKey != null) {
            builder.header("Idempotency-Key", idempotencyKey);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json; charset=" + StandardCharsets.UTF_8.name());
            builder.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private JsonNode json(HttpResponse<String> response) {
        return jsonMapper.readTree(response.body());
    }

    private JsonNode data(HttpResponse<String> response) {
        return json(response).path("data");
    }

    private List<String> values(JsonNode array) {
        assertThat(array.isArray()).isTrue();
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asString());
        }
        return values;
    }

    private static String bpmnXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="%s" name="IT 执行流程" isExecutable="true">
                    <startEvent id="start" name="开始"/>
                    <sequenceFlow id="flowStart" sourceRef="start" targetRef="deptApprove"/>
                    <userTask id="deptApprove" name="部门审批" flowable:assignee="${deptApprover}"/>
                    <sequenceFlow id="flowDeptToGm" sourceRef="deptApprove" targetRef="gmApprove"/>
                    <userTask id="gmApprove" name="总经理审批" flowable:assignee="${gmApprover}"/>
                    <sequenceFlow id="flowEnd" sourceRef="gmApprove" targetRef="end"/>
                    <endEvent id="end" name="结束"/>
                  </process>
                </definitions>
                """.formatted(PROCESS_KEY);
    }

    private record Session(String accessToken, String refreshToken) {
    }
}