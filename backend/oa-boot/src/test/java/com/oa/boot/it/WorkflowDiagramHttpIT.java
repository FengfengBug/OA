package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.flowable.engine.RepositoryService;
import org.flowable.engine.TaskService;
import org.flowable.engine.repository.Deployment;
import org.flowable.task.api.Task;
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
 * 流程图节点状态与流转记录真实 HTTP 集成测试（Task4.6，默认不随单元测试执行）。
 *
 * <p>覆盖：运行中实例的节点状态（含活动任务/办理人）与连线状态；按条件分支与默认分支流转后节点完成状态、
 * 连线 TAKEN/NOT_TAKEN、跳过分支未到达节点；驳回到指定节点后的节点回退（访问次数累加、原节点 TERMINATED、
 * 新活动任务）；撤回/驳回终止后的流程状态与节点终止判定；流转记录时间线（START/APPROVE/REJECT/WITHDRAW，
 * BPMN 节点名称与驳回目标节点名称解析）；权限（workflow:instance:diagram）、401/403/404/400 校验、只读不写
 * 操作日志、无审批记录旧流程空时间线以及 OpenAPI v0.18.0。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowDiagramHttpIT {

    private static final long DEPT_ID = 9900L;
    private static final long ROLE_ADMIN_ID = 9900L;
    private static final long ROLE_BASIC_ID = 9901L;
    private static final long USER_STARTER_ID = 9900L;
    private static final long USER_APPROVER_ID = 9901L;
    private static final long USER_APPROVER2_ID = 9902L;
    private static final long USER_GM_ID = 9903L;
    private static final long USER_OUTSIDER_ID = 9904L;
    private static final long USER_BASIC_ID = 9905L;
    private static final long USER_DISABLED_ID = 9906L;
    private static final String DEFAULT_UA = "OA-WD-IT/1.0";
    private static final String PROCESS_KEY = "oaWfItDiagramFlow";
    private static final String PROCESS_NAME = "IT 流转图流程";
    private static final String DEPLOYMENT_PREFIX = "OA-WD-IT-";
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
    private TaskService taskService;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private String rawPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        rawPassword = "WdIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void diagramReturnsNodesEdgesAndUpdatesAcrossApproveFlow() throws Exception {
        Session starter = login("it_wd_starter");
        Session approver = login("it_wd_approver");
        Session gm = login("it_wd_gm");
        Session outsider = login("it_wd_outsider");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();
        String bk = "WD-FLOW-1-" + suffix;
        Started p = start(starter, bk, "leaveForm", "leave", 1500);

        // 运行中（部门审批活动）：节点/连线状态与 START 流转记录
        JsonNode diagram = data(get(diagramPath(p.processInstanceId()), starter.accessToken(), null));
        assertThat(diagram.path("processInstanceId").asString()).isEqualTo(p.processInstanceId());
        assertThat(diagram.path("processDefinitionId").asString()).isEqualTo(p.processDefinitionId());
        assertThat(diagram.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(diagram.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(diagram.path("processDefinitionVersion").asInt()).isEqualTo(1);
        assertThat(diagram.path("businessKey").asString()).isEqualTo(bk);
        assertThat(diagram.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(diagram.path("status").asString()).isEqualTo("RUNNING");
        assertThat(diagram.path("finished").asBoolean()).isFalse();
        assertThat(diagram.path("deleteReason").isNull()).isTrue();
        assertThat(diagram.path("initiatorId").asString()).isEqualTo("9900");
        assertThat(diagram.path("initiatorName").asString()).isEqualTo("IT图示发起人");
        assertThat(diagram.path("startedAt").asString()).isNotBlank();
        assertThat(diagram.path("endedAt").isNull()).isTrue();
        assertThat(diagram.path("durationInMillis").isNull()).isTrue();
        assertThat(strings(diagram.path("activeNodeIds"))).containsExactly("deptApprove");
        assertThat(diagram.path("nodes")).hasSize(5);
        assertThat(diagram.path("edges")).hasSize(5);

        JsonNode startNode = node(diagram, "start");
        assertThat(startNode.path("name").asString()).isEqualTo("开始");
        assertThat(startNode.path("type").asString()).isEqualTo("START_EVENT");
        assertThat(startNode.path("category").asString()).isEqualTo("EVENT");
        assertThat(startNode.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(startNode.path("reached").asBoolean()).isTrue();
        assertThat(startNode.path("visitCount").asInt()).isEqualTo(1);
        assertThat(startNode.path("firstStartedAt").asString()).isNotBlank();
        assertThat(startNode.path("lastStartedAt").asString()).isNotBlank();
        assertThat(startNode.path("lastEndedAt").asString()).isNotBlank();
        assertThat(startNode.path("durationInMillis").asLong()).isGreaterThanOrEqualTo(0L);

        JsonNode deptNode = node(diagram, "deptApprove");
        assertThat(deptNode.path("name").asString()).isEqualTo("部门审批");
        assertThat(deptNode.path("type").asString()).isEqualTo("USER_TASK");
        assertThat(deptNode.path("category").asString()).isEqualTo("TASK");
        assertThat(deptNode.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(deptNode.path("reached").asBoolean()).isTrue();
        assertThat(deptNode.path("visitCount").asInt()).isEqualTo(1);
        assertThat(deptNode.path("assigneeId").asString()).isEqualTo("9901");
        assertThat(strings(deptNode.path("activeTaskIds"))).containsExactly(p.taskId());
        assertThat(deptNode.path("lastEndedAt").isNull()).isTrue();
        assertThat(deptNode.path("deleteReason").isNull()).isTrue();

        JsonNode gatewayNode = node(diagram, "amountGateway");
        assertThat(gatewayNode.path("name").asString()).isEqualTo("金额判断");
        assertThat(gatewayNode.path("type").asString()).isEqualTo("EXCLUSIVE_GATEWAY");
        assertThat(gatewayNode.path("category").asString()).isEqualTo("GATEWAY");
        assertThat(gatewayNode.path("status").asString()).isEqualTo("NOT_STARTED");
        assertThat(gatewayNode.path("reached").asBoolean()).isFalse();
        assertThat(gatewayNode.path("visitCount").asInt()).isZero();
        assertThat(gatewayNode.path("assigneeId").isNull()).isTrue();
        assertThat(node(diagram, "gmApprove").path("status").asString()).isEqualTo("NOT_STARTED");
        assertThat(node(diagram, "end").path("type").asString()).isEqualTo("END_EVENT");
        assertThat(node(diagram, "end").path("status").asString()).isEqualTo("NOT_STARTED");

        JsonNode flowStart = edge(diagram, "flowStart");
        assertThat(flowStart.path("sourceRef").asString()).isEqualTo("start");
        assertThat(flowStart.path("targetRef").asString()).isEqualTo("deptApprove");
        assertThat(flowStart.path("defaultFlow").asBoolean()).isFalse();
        assertThat(flowStart.path("status").asString()).isEqualTo("TAKEN");
        assertThat(flowStart.path("traversedCount").asInt()).isEqualTo(1);
        assertThat(flowStart.path("lastTraversedAt").asString()).isNotBlank();
        assertThat(edge(diagram, "flowDeptToGw").path("status").asString()).isEqualTo("NOT_TAKEN");
        JsonNode flowToGm = edge(diagram, "flowToGm");
        assertThat(flowToGm.path("conditionExpression").asString()).contains("amount");
        assertThat(flowToGm.path("defaultFlow").asBoolean()).isFalse();
        assertThat(flowToGm.path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(flowToGm.path("traversedCount").asInt()).isZero();
        assertThat(flowToGm.path("lastTraversedAt").isNull()).isTrue();
        JsonNode flowEndDirect = edge(diagram, "flowEndDirect");
        assertThat(flowEndDirect.path("defaultFlow").asBoolean()).isTrue();
        assertThat(flowEndDirect.path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(edge(diagram, "flowGmToEnd").path("status").asString()).isEqualTo("NOT_TAKEN");

        JsonNode transitions = data(get(transitionsPath(p.processInstanceId()), starter.accessToken(), null));
        assertThat(transitions.path("processInstanceId").asString()).isEqualTo(p.processInstanceId());
        assertThat(transitions.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(transitions.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(transitions.path("businessKey").asString()).isEqualTo(bk);
        assertThat(transitions.path("status").asString()).isEqualTo("RUNNING");
        assertThat(transitions.path("finished").asBoolean()).isFalse();
        assertThat(transitions.path("records")).hasSize(1);
        JsonNode startRecord = transitions.path("records").get(0);
        assertThat(startRecord.path("sequence").asInt()).isEqualTo(1);
        assertThat(startRecord.path("recordId").asLong()).isPositive();
        assertThat(startRecord.path("action").asString()).isEqualTo("START");
        assertThat(startRecord.path("resultStatus").asString()).isEqualTo("RUNNING");
        assertThat(startRecord.path("nodeId").asString()).isEqualTo("start");
        assertThat(startRecord.path("nodeName").asString()).isEqualTo("开始");
        assertThat(startRecord.path("operatorId").asString()).isEqualTo("9900");
        assertThat(startRecord.path("targetUserId").isNull()).isTrue();
        assertThat(startRecord.path("targetNode").isNull()).isTrue();
        assertThat(startRecord.path("comment").isNull()).isTrue();
        assertThat(startRecord.path("occurredAt").asString()).isNotBlank();

        // 仅按按钮权限控制，不限制必须为发起人/参与人：无关管理员也可查询
        assertThat(get(diagramPath(p.processInstanceId()), outsider.accessToken(), null).statusCode()).isEqualTo(200);
        assertThat(get(transitionsPath(p.processInstanceId()), outsider.accessToken(), null).statusCode())
                .isEqualTo(200);

        // 部门同意 -> 经条件分支进入总经理审批
        HttpResponse<String> deptApprove = approve(approver, p.taskId(), "部门同意");
        assertThat(deptApprove.statusCode()).isEqualTo(200);
        String gmTaskId = activeTaskId(p.processInstanceId(), "gmApprove");
        JsonNode afterDept = data(get(diagramPath(p.processInstanceId()), starter.accessToken(), null));
        assertThat(afterDept.path("status").asString()).isEqualTo("RUNNING");
        assertThat(afterDept.path("finished").asBoolean()).isFalse();
        assertThat(strings(afterDept.path("activeNodeIds"))).containsExactly("gmApprove");

        JsonNode deptDone = node(afterDept, "deptApprove");
        assertThat(deptDone.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(deptDone.path("reached").asBoolean()).isTrue();
        assertThat(deptDone.path("visitCount").asInt()).isEqualTo(1);
        assertThat(deptDone.path("assigneeId").asString()).isEqualTo("9901");
        assertThat(deptDone.path("lastEndedAt").asString()).isNotBlank();
        assertThat(deptDone.path("durationInMillis").asLong()).isGreaterThanOrEqualTo(0L);
        assertThat(deptDone.path("activeTaskIds").size()).isZero();
        assertThat(node(afterDept, "amountGateway").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(afterDept, "amountGateway").path("visitCount").asInt()).isEqualTo(1);
        JsonNode gmNode = node(afterDept, "gmApprove");
        assertThat(gmNode.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(gmNode.path("visitCount").asInt()).isEqualTo(1);
        assertThat(gmNode.path("assigneeId").asString()).isEqualTo("9903");
        assertThat(strings(gmNode.path("activeTaskIds"))).containsExactly(gmTaskId);
        assertThat(node(afterDept, "end").path("status").asString()).isEqualTo("NOT_STARTED");

        assertThat(edge(afterDept, "flowStart").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(afterDept, "flowDeptToGw").path("status").asString()).isEqualTo("TAKEN");
        JsonNode takenCondition = edge(afterDept, "flowToGm");
        assertThat(takenCondition.path("status").asString()).isEqualTo("TAKEN");
        assertThat(takenCondition.path("traversedCount").asInt()).isEqualTo(1);
        assertThat(takenCondition.path("lastTraversedAt").asString()).isNotBlank();
        assertThat(edge(afterDept, "flowEndDirect").path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(edge(afterDept, "flowGmToEnd").path("status").asString()).isEqualTo("NOT_TAKEN");

        JsonNode transitionsAfterDept = data(get(transitionsPath(p.processInstanceId()),
                starter.accessToken(), null));
        assertThat(transitionsAfterDept.path("records")).hasSize(2);
        assertThat(transitionsAfterDept.path("records").get(0).path("sequence").asInt()).isEqualTo(1);
        JsonNode approveRecord = transitionsAfterDept.path("records").get(1);
        assertThat(approveRecord.path("sequence").asInt()).isEqualTo(2);
        assertThat(approveRecord.path("action").asString()).isEqualTo("APPROVE");
        assertThat(approveRecord.path("resultStatus").asString()).isEqualTo("APPROVED");
        assertThat(approveRecord.path("taskId").asString()).isEqualTo(p.taskId());
        assertThat(approveRecord.path("nodeId").asString()).isEqualTo("deptApprove");
        assertThat(approveRecord.path("nodeName").asString()).isEqualTo("部门审批");
        assertThat(approveRecord.path("operatorId").asString()).isEqualTo("9901");
        assertThat(approveRecord.path("comment").asString()).isEqualTo("部门同意");
        assertThat(approveRecord.path("commentId").asString()).isNotBlank();
        assertThat(approveRecord.path("occurredAt").asString()).isNotBlank();

        // 总经理同意 -> 流程完成
        assertThat(approve(gm, gmTaskId, "总经理同意").statusCode()).isEqualTo(200);
        JsonNode completed = data(get(diagramPath(p.processInstanceId()), starter.accessToken(), null));
        assertThat(completed.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(completed.path("finished").asBoolean()).isTrue();
        assertThat(completed.path("deleteReason").isNull()).isTrue();
        assertThat(completed.path("endedAt").asString()).isNotBlank();
        assertThat(completed.path("durationInMillis").asLong()).isGreaterThanOrEqualTo(0L);
        assertThat(completed.path("activeNodeIds").size()).isZero();
        assertThat(node(completed, "start").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(completed, "deptApprove").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(completed, "amountGateway").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(completed, "gmApprove").path("status").asString()).isEqualTo("COMPLETED");
        JsonNode endNode = node(completed, "end");
        assertThat(endNode.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(endNode.path("visitCount").asInt()).isEqualTo(1);
        assertThat(edge(completed, "flowGmToEnd").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(completed, "flowGmToEnd").path("traversedCount").asInt()).isEqualTo(1);
        assertThat(edge(completed, "flowEndDirect").path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(edge(completed, "flowToGm").path("status").asString()).isEqualTo("TAKEN");

        JsonNode finalTransitions = data(get(transitionsPath(p.processInstanceId()), starter.accessToken(), null));
        assertThat(finalTransitions.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(finalTransitions.path("finished").asBoolean()).isTrue();
        assertThat(finalTransitions.path("records")).hasSize(3);
        JsonNode gmRecord = finalTransitions.path("records").get(2);
        assertThat(gmRecord.path("sequence").asInt()).isEqualTo(3);
        assertThat(gmRecord.path("action").asString()).isEqualTo("APPROVE");
        assertThat(gmRecord.path("resultStatus").asString()).isEqualTo("COMPLETED");
        assertThat(gmRecord.path("taskId").asString()).isEqualTo(gmTaskId);
        assertThat(gmRecord.path("nodeId").asString()).isEqualTo("gmApprove");
        assertThat(gmRecord.path("nodeName").asString()).isEqualTo("总经理审批");
        assertThat(gmRecord.path("operatorId").asString()).isEqualTo("9903");
        assertThat(gmRecord.path("comment").asString()).isEqualTo("总经理同意");
    }

    @Test
    void diagramCoversDefaultBranchRejectBackWithdrawAndRejectTermination() throws Exception {
        Session starter = login("it_wd_starter");
        Session approver = login("it_wd_approver");
        Session gm = login("it_wd_gm");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();

        // P1 默认分支（金额 < 1000）：部门同意后直接结束，总经理节点从未到达
        String bk1 = "WD-DEFAULT-1-" + suffix;
        Started p1 = start(starter, bk1, "leaveForm", "leave", 500);
        assertThat(approve(approver, p1.taskId(), "金额较小同意").statusCode()).isEqualTo(200);
        assertThat(taskService.createTaskQuery().processInstanceId(p1.processInstanceId()).count()).isZero();
        JsonNode d1 = data(get(diagramPath(p1.processInstanceId()), starter.accessToken(), null));
        assertThat(d1.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(d1.path("finished").asBoolean()).isTrue();
        assertThat(d1.path("activeNodeIds").size()).isZero();
        assertThat(node(d1, "deptApprove").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(d1, "amountGateway").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(d1, "gmApprove").path("status").asString()).isEqualTo("NOT_STARTED");
        assertThat(node(d1, "gmApprove").path("reached").asBoolean()).isFalse();
        assertThat(node(d1, "end").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(edge(d1, "flowStart").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(d1, "flowDeptToGw").path("status").asString()).isEqualTo("TAKEN");
        JsonNode defaultTaken = edge(d1, "flowEndDirect");
        assertThat(defaultTaken.path("defaultFlow").asBoolean()).isTrue();
        assertThat(defaultTaken.path("status").asString()).isEqualTo("TAKEN");
        assertThat(defaultTaken.path("traversedCount").asInt()).isEqualTo(1);
        assertThat(edge(d1, "flowToGm").path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(edge(d1, "flowToGm").path("traversedCount").asInt()).isZero();
        assertThat(edge(d1, "flowGmToEnd").path("status").asString()).isEqualTo("NOT_TAKEN");
        JsonNode t1 = data(get(transitionsPath(p1.processInstanceId()), starter.accessToken(), null));
        assertThat(t1.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(t1.path("records")).hasSize(2);
        assertThat(t1.path("records").get(1).path("action").asString()).isEqualTo("APPROVE");
        assertThat(t1.path("records").get(1).path("resultStatus").asString()).isEqualTo("COMPLETED");
        assertThat(t1.path("records").get(1).path("nodeId").asString()).isEqualTo("deptApprove");
        assertThat(t1.path("records").get(1).path("nodeName").asString()).isEqualTo("部门审批");
        assertThat(t1.path("records").get(1).path("comment").asString()).isEqualTo("金额较小同意");

        // P2 驳回到指定节点 -> 再次撤回：节点访问次数累加、原节点终止、新活动任务
        String bk2 = "WD-BACK-1-" + suffix;
        Started p2 = start(starter, bk2, "leaveForm", "leave", 2000);
        assertThat(approve(approver, p2.taskId(), "部门同意").statusCode()).isEqualTo(200);
        String gmTask2 = activeTaskId(p2.processInstanceId(), "gmApprove");
        HttpResponse<String> rejectBack = post(TASKS_PATH + "/" + gmTask2 + "/reject", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "deptApprove", "comment", "材料不足")), null);
        assertThat(rejectBack.statusCode()).isEqualTo(200);

        JsonNode d2 = data(get(diagramPath(p2.processInstanceId()), starter.accessToken(), null));
        assertThat(d2.path("status").asString()).isEqualTo("RUNNING");
        assertThat(d2.path("finished").asBoolean()).isFalse();
        String newDeptTask = activeTaskId(p2.processInstanceId(), "deptApprove");
        assertThat(strings(d2.path("activeNodeIds"))).containsExactly("deptApprove");
        JsonNode deptAgain = node(d2, "deptApprove");
        assertThat(deptAgain.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(deptAgain.path("reached").asBoolean()).isTrue();
        assertThat(deptAgain.path("visitCount").asInt()).isEqualTo(2);
        assertThat(deptAgain.path("assigneeId").asString()).isEqualTo("9901");
        assertThat(strings(deptAgain.path("activeTaskIds"))).containsExactly(newDeptTask);
        assertThat(deptAgain.path("activeTaskIds").toString()).doesNotContain(p2.taskId());
        JsonNode gmTerminated = node(d2, "gmApprove");
        assertThat(gmTerminated.path("status").asString()).isEqualTo("TERMINATED");
        assertThat(gmTerminated.path("visitCount").asInt()).isEqualTo(1);
        assertThat(gmTerminated.path("deleteReason").asString()).isNotBlank();
        assertThat(edge(d2, "flowStart").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(d2, "flowDeptToGw").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(d2, "flowToGm").path("status").asString()).isEqualTo("TAKEN");
        assertThat(edge(d2, "flowToGm").path("traversedCount").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(edge(d2, "flowGmToEnd").path("status").asString()).isEqualTo("NOT_TAKEN");
        assertThat(edge(d2, "flowEndDirect").path("status").asString()).isEqualTo("NOT_TAKEN");

        JsonNode t2 = data(get(transitionsPath(p2.processInstanceId()), starter.accessToken(), null));
        assertThat(t2.path("records")).hasSize(3);
        JsonNode rejectRecord = t2.path("records").get(2);
        assertThat(rejectRecord.path("sequence").asInt()).isEqualTo(3);
        assertThat(rejectRecord.path("action").asString()).isEqualTo("REJECT");
        assertThat(rejectRecord.path("resultStatus").asString()).isEqualTo("REJECTED_TO_NODE");
        assertThat(rejectRecord.path("taskId").asString()).isEqualTo(gmTask2);
        assertThat(rejectRecord.path("nodeId").asString()).isEqualTo("gmApprove");
        assertThat(rejectRecord.path("nodeName").asString()).isEqualTo("总经理审批");
        assertThat(rejectRecord.path("operatorId").asString()).isEqualTo("9903");
        assertThat(rejectRecord.path("targetUserId").isNull()).isTrue();
        assertThat(rejectRecord.path("targetNode").asString()).isEqualTo("deptApprove");
        assertThat(rejectRecord.path("targetNodeName").asString()).isEqualTo("部门审批");
        assertThat(rejectRecord.path("comment").asString()).isEqualTo("材料不足");
        assertThat(rejectRecord.path("commentId").asString()).isNotBlank();

        HttpResponse<String> withdraw = post(INSTANCES_PATH + "/" + p2.processInstanceId() + "/withdraw",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", "不需要了")), null);
        assertThat(withdraw.statusCode()).isEqualTo(200);
        JsonNode withdrawn = data(get(diagramPath(p2.processInstanceId()), starter.accessToken(), null));
        assertThat(withdrawn.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(withdrawn.path("finished").asBoolean()).isTrue();
        assertThat(withdrawn.path("activeNodeIds").size()).isZero();
        JsonNode deptWithdrawn = node(withdrawn, "deptApprove");
        assertThat(deptWithdrawn.path("status").asString()).isEqualTo("TERMINATED");
        assertThat(deptWithdrawn.path("visitCount").asInt()).isEqualTo(2);
        assertThat(deptWithdrawn.path("activeTaskIds").size()).isZero();
        assertThat(node(withdrawn, "end").path("status").asString()).isEqualTo("NOT_STARTED");
        JsonNode t2After = data(get(transitionsPath(p2.processInstanceId()), starter.accessToken(), null));
        assertThat(t2After.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(t2After.path("finished").asBoolean()).isTrue();
        assertThat(t2After.path("records")).hasSize(4);
        JsonNode withdrawRecord = t2After.path("records").get(3);
        assertThat(withdrawRecord.path("sequence").asInt()).isEqualTo(4);
        assertThat(withdrawRecord.path("action").asString()).isEqualTo("WITHDRAW");
        assertThat(withdrawRecord.path("resultStatus").asString()).isEqualTo("WITHDRAWN");
        assertThat(withdrawRecord.path("nodeId").asString()).isEqualTo("deptApprove");
        assertThat(withdrawRecord.path("nodeName").asString()).isEqualTo("部门审批");
        assertThat(withdrawRecord.path("operatorId").asString()).isEqualTo("9900");
        assertThat(withdrawRecord.path("comment").asString()).isEqualTo("不需要了");

        // P3 驳回终止：流程 REJECTED，当前总经理节点 TERMINATED，结束节点未到达
        String bk3 = "WD-REJECT-1-" + suffix;
        Started p3 = start(starter, bk3, "leaveForm", "leave", 2000);
        assertThat(approve(approver, p3.taskId(), "部门同意").statusCode()).isEqualTo(200);
        String gmTask3 = activeTaskId(p3.processInstanceId(), "gmApprove");
        HttpResponse<String> rejectEnd = post(TASKS_PATH + "/" + gmTask3 + "/reject", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "不同意")), null);
        assertThat(rejectEnd.statusCode()).isEqualTo(200);

        JsonNode rejected = data(get(diagramPath(p3.processInstanceId()), starter.accessToken(), null));
        assertThat(rejected.path("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.path("finished").asBoolean()).isTrue();
        assertThat(rejected.path("deleteReason").asString()).contains("驳回");
        assertThat(rejected.path("activeNodeIds").size()).isZero();
        assertThat(node(rejected, "deptApprove").path("status").asString()).isEqualTo("COMPLETED");
        assertThat(node(rejected, "gmApprove").path("status").asString()).isEqualTo("TERMINATED");
        assertThat(node(rejected, "gmApprove").path("visitCount").asInt()).isEqualTo(1);
        assertThat(node(rejected, "end").path("status").asString()).isEqualTo("NOT_STARTED");
        assertThat(edge(rejected, "flowGmToEnd").path("status").asString()).isEqualTo("NOT_TAKEN");
        JsonNode t3 = data(get(transitionsPath(p3.processInstanceId()), starter.accessToken(), null));
        assertThat(t3.path("status").asString()).isEqualTo("REJECTED");
        assertThat(t3.path("records")).hasSize(3);
        JsonNode rejectEndRecord = t3.path("records").get(2);
        assertThat(rejectEndRecord.path("action").asString()).isEqualTo("REJECT");
        assertThat(rejectEndRecord.path("resultStatus").asString()).isEqualTo("REJECTED");
        assertThat(rejectEndRecord.path("nodeId").asString()).isEqualTo("gmApprove");
        assertThat(rejectEndRecord.path("nodeName").asString()).isEqualTo("总经理审批");
        assertThat(rejectEndRecord.path("operatorId").asString()).isEqualTo("9903");
        assertThat(rejectEndRecord.path("targetNode").isNull()).isTrue();
        assertThat(rejectEndRecord.path("targetNodeName").isNull()).isTrue();
        assertThat(rejectEndRecord.path("comment").asString()).isEqualTo("不同意");
    }

    @Test
    void diagramEndpointsHandlePermissionsValidationErrorsAndOpenApi() throws Exception {
        Session starter = login("it_wd_starter");
        Session basic = login("it_wd_basic");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String bk = "WD-AUTH-1-" + UUID.randomUUID();
        Started p = start(starter, bk, "leaveForm", "leave", 1500);
        String diagramPath = diagramPath(p.processInstanceId());
        String transitionsPath = transitionsPath(p.processInstanceId());

        // 权限：基础用户无 workflow:instance:diagram -> 403/40300；未认证 401/40100
        for (String path : List.of(diagramPath, transitionsPath)) {
            HttpResponse<String> forbidden = get(path, basic.accessToken(), null);
            assertThat(forbidden.statusCode()).isEqualTo(403);
            assertThat(json(forbidden).path("code").asInt()).isEqualTo(40300);
            HttpResponse<String> anonymous = request("GET", path, null, null, null);
            assertThat(anonymous.statusCode()).isEqualTo(401);
            assertThat(json(anonymous).path("code").asInt()).isEqualTo(40100);
        }

        // 404：流程实例不存在（两个接口一致）
        for (String path : List.of(
                INSTANCES_PATH + "/no-such-pid/diagram",
                INSTANCES_PATH + "/no-such-pid/transitions")) {
            HttpResponse<String> missing = get(path, starter.accessToken(), null);
            assertThat(missing.statusCode()).isEqualTo(404);
            assertThat(json(missing).path("code").asInt()).isEqualTo(40400);
            assertThat(json(missing).path("message").asString()).isEqualTo("流程实例不存在: no-such-pid");
        }

        // 400/40001：流程实例 ID 超过 128 字符
        for (String path : List.of(
                INSTANCES_PATH + "/" + "p".repeat(129) + "/diagram",
                INSTANCES_PATH + "/" + "p".repeat(129) + "/transitions")) {
            HttpResponse<String> tooLong = get(path, starter.accessToken(), null);
            assertThat(tooLong.statusCode()).isEqualTo(400);
            assertThat(json(tooLong).path("code").asInt()).isEqualTo(40001);
        }

        // 旧流程无审批记录时流转时间线为空列表，流程图仍可基于 Flowable 历史渲染
        jdbc.update("DELETE FROM biz_approval_record WHERE process_instance_id = ?", p.processInstanceId());
        JsonNode emptyTransitions = data(get(transitionsPath, starter.accessToken(), null));
        assertThat(emptyTransitions.path("processInstanceId").asString()).isEqualTo(p.processInstanceId());
        assertThat(emptyTransitions.path("status").asString()).isEqualTo("RUNNING");
        assertThat(emptyTransitions.path("records").size()).isZero();
        JsonNode stillDiagram = data(get(diagramPath, starter.accessToken(), null));
        assertThat(stillDiagram.path("status").asString()).isEqualTo("RUNNING");
        assertThat(strings(stillDiagram.path("activeNodeIds"))).containsExactly("deptApprove");

        // 只读查询不写操作日志
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE request_uri LIKE '%/diagram' OR request_uri LIKE '%/transitions'
                """, Integer.class)).isZero();

        // OpenAPI 版本与新路径
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.18.0");
        assertThat(body.path("paths").has(INSTANCES_PATH + "/{processInstanceId}/diagram")).isTrue();
        assertThat(body.path("paths").has(INSTANCES_PATH + "/{processInstanceId}/transitions")).isTrue();
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private String diagramPath(String processInstanceId) {
        return INSTANCES_PATH + "/" + enc(processInstanceId) + "/diagram";
    }

    private String transitionsPath(String processInstanceId) {
        return INSTANCES_PATH + "/" + enc(processInstanceId) + "/transitions";
    }

    private static List<String> strings(JsonNode array) {
        List<String> values = new java.util.ArrayList<>();
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                values.add(item.asString());
            }
        }
        return values;
    }

    private JsonNode node(JsonNode diagram, String nodeId) {
        for (JsonNode item : diagram.path("nodes")) {
            if (nodeId.equals(item.path("nodeId").asString())) {
                return item;
            }
        }
        throw new AssertionError("流程图缺少节点: " + nodeId);
    }

    private JsonNode edge(JsonNode diagram, String edgeId) {
        for (JsonNode item : diagram.path("edges")) {
            if (edgeId.equals(item.path("edgeId").asString())) {
                return item;
            }
        }
        throw new AssertionError("流程图缺少连线: " + edgeId);
    }

    private String activeTaskId(String processInstanceId, String taskDefinitionKey) {
        Task task = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .taskDefinitionKey(taskDefinitionKey)
                .singleResult();
        assertThat(task).as("流程实例 %s 的节点 %s 应存在活动任务", processInstanceId, taskDefinitionKey)
                .isNotNull();
        return task.getId();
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
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_RU_VARIABLE", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_RU_IDENTITYLINK", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_PROCINST", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_TASKINST", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_COMMENT", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_ACTINST", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_process_variable", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_approval_record", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 9900 AND 9999", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 9900 AND 9999", Integer.class))
                .isZero();
        Set<String> wfKeys = redis.keys("oa:wf:*");
        assertThat(wfKeys == null || wfKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT图示部门', 'IT_WD_DEPT_9900', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT图示管理员', 'IT_WD_ADMIN', 4, 0, 1, 0),
                (?, 'IT图示基础用户', 'IT_WD_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_wd_starter',   ?, 'IT图示发起人', ?, 1, 0),
                (?, 'it_wd_approver',  ?, 'IT图示审批人', ?, 1, 0),
                (?, 'it_wd_approver2', ?, 'IT图示复核人', ?, 1, 0),
                (?, 'it_wd_gm',        ?, 'IT图示总经理', ?, 1, 0),
                (?, 'it_wd_outsider',  ?, 'IT图示无关人', ?, 1, 0),
                (?, 'it_wd_basic',     ?, 'IT图示基础人', ?, 1, 0),
                (?, 'it_wd_disabled',  ?, 'IT图示停用人', ?, 0, 0)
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
                (9900, 0,    '流程图测试目录',   'M', '/workflow-diagram-test',         NULL,                        NULL,                             1, 1, 1, 0),
                (9901, 9900, '流程图页',         'C', '/workflow-diagram-test/index',   'workflow/diagram/index',    'workflow:diagram:view',          1, 1, 1, 0),
                (9902, 9901, '查询流程定义',     'F', NULL,                               NULL,                        'workflow:definition:list',       2, 1, 1, 0),
                (9903, 9901, '部署流程定义',     'F', NULL,                               NULL,                        'workflow:definition:deploy',     3, 1, 1, 0),
                (9904, 9901, '启停流程定义',     'F', NULL,                               NULL,                        'workflow:definition:update',     4, 1, 1, 0),
                (9905, 9901, '启动流程',         'F', NULL,                               NULL,                        'workflow:instance:start',        5, 1, 1, 0),
                (9906, 9901, '撤回流程',         'F', NULL,                               NULL,                        'workflow:instance:withdraw',     6, 1, 1, 0),
                (9907, 9901, '同意审批任务',     'F', NULL,                               NULL,                        'workflow:task:approve',          7, 1, 1, 0),
                (9908, 9901, '驳回审批任务',     'F', NULL,                               NULL,                        'workflow:task:reject',           8, 1, 1, 0),
                (9909, 9901, '转办审批任务',     'F', NULL,                               NULL,                        'workflow:task:transfer',         9, 1, 1, 0),
                (9910, 9901, '加签审批任务',     'F', NULL,                               NULL,                        'workflow:task:add-sign',        10, 1, 1, 0),
                (9911, 9901, '委派审批任务',     'F', NULL,                               NULL,                        'workflow:task:delegate',        11, 1, 1, 0),
                (9912, 9901, '催办审批任务',     'F', NULL,                               NULL,                        'workflow:task:urge',            12, 1, 1, 0),
                (9913, 9901, '我的待办',         'F', NULL,                               NULL,                        'workflow:task:todo',            13, 1, 1, 0),
                (9914, 9901, '我的已办',         'F', NULL,                               NULL,                        'workflow:task:done',            14, 1, 1, 0),
                (9915, 9901, '我发起的',         'F', NULL,                               NULL,                        'workflow:instance:started',     15, 1, 1, 0),
                (9916, 9901, '抄送流程',         'F', NULL,                               NULL,                        'workflow:instance:cc',          16, 1, 1, 0),
                (9917, 9901, '抄送我的',         'F', NULL,                               NULL,                        'workflow:instance:cc-list',     17, 1, 1, 0),
                (9918, 9901, '查询业务绑定',     'F', NULL,                               NULL,                        'workflow:binding:query',        18, 1, 1, 0),
                (9919, 9901, '查看流程图与流转', 'F', NULL,                               NULL,                        'workflow:instance:diagram',     19, 1, 1, 0)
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

        for (long menuId = 9900L; menuId <= 9919L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?), (?, ?)",
                ROLE_BASIC_ID, 9900L, ROLE_BASIC_ID, 9901L);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'WD-%'");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE operator_id BETWEEN 9900 AND 9999 OR business_key LIKE 'WD-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE initiator_id BETWEEN 9900 AND 9999 OR business_key LIKE 'WD-%'
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9900 AND 9999 OR username LIKE 'it_wd_%' OR user_agent LIKE 'OA-WD-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9900 AND 9999 OR username LIKE 'it_wd_%' OR user_agent LIKE 'OA-WD-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9900 AND 9999");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9900 AND 9999");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9900 AND 9999");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9900 AND 9999");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9900 AND 9999");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9900 AND 9999");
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
                "name", DEPLOYMENT_PREFIX + "图示测试流程-" + UUID.randomUUID(),
                "bpmnXml", bpmnXml()));
        return post(DEFINITIONS_PATH + "/deploy", session.accessToken(), body, null);
    }

    private Started start(Session session, String businessKey, String formKey, String businessType, int amount)
            throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("deptApprover", "9901");
        variables.put("gmApprover", "9903");
        variables.put("amount", amount);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processDefinitionKey", PROCESS_KEY);
        body.put("businessKey", businessKey);
        body.put("formKey", formKey);
        body.put("businessType", businessType);
        body.put("variables", variables);
        HttpResponse<String> response = post(INSTANCES_PATH, session.accessToken(),
                jsonMapper.writeValueAsString(body), null);
        assertThat(response.statusCode()).as("启动流程 %s", businessKey).isEqualTo(200);
        JsonNode data = data(response);
        return new Started(
                data.path("processInstanceId").asString(),
                data.path("activeTaskIds").get(0).asString(),
                data.path("processDefinitionId").asString(),
                businessKey);
    }

    private HttpResponse<String> approve(Session session, String taskId, String comment) throws Exception {
        String body = comment == null ? null : jsonMapper.writeValueAsString(Map.of("comment", comment));
        return post(TASKS_PATH + "/" + taskId + "/approve", session.accessToken(), body, null);
    }

    private HttpResponse<String> get(String path, String bearerToken, String query) throws Exception {
        String target = query == null || query.isBlank() ? path : path + "?" + query;
        return request("GET", target, bearerToken, null, null);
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

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String bpmnXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="%s" name="%s" isExecutable="true">
                    <startEvent id="start" name="开始"/>
                    <sequenceFlow id="flowStart" sourceRef="start" targetRef="deptApprove"/>
                    <userTask id="deptApprove" name="部门审批" flowable:assignee="${deptApprover}"/>
                    <sequenceFlow id="flowDeptToGw" sourceRef="deptApprove" targetRef="amountGateway"/>
                    <exclusiveGateway id="amountGateway" name="金额判断" default="flowEndDirect"/>
                    <sequenceFlow id="flowToGm" sourceRef="amountGateway" targetRef="gmApprove">
                      <conditionExpression xsi:type="tFormalExpression">${amount &gt;= 1000}</conditionExpression>
                    </sequenceFlow>
                    <userTask id="gmApprove" name="总经理审批" flowable:assignee="${gmApprover}"/>
                    <sequenceFlow id="flowGmToEnd" sourceRef="gmApprove" targetRef="end"/>
                    <sequenceFlow id="flowEndDirect" sourceRef="amountGateway" targetRef="end"/>
                    <endEvent id="end" name="结束"/>
                  </process>
                </definitions>
                """.formatted(PROCESS_KEY, PROCESS_NAME);
    }

    private record Session(String accessToken, String refreshToken) {
    }

    private record Started(String processInstanceId, String taskId, String processDefinitionId,
            String businessKey) {
    }
}