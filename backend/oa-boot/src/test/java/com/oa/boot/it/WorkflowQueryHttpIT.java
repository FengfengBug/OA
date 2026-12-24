package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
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
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.task.Comment;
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
 * 工作流查询与抄送接口真实 HTTP 集成测试（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 与 Redis 后设置 {@code OA_RUN_MYSQL_IT=true} 以及数据库/Redis/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=WorkflowQueryHttpIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。覆盖待办（含委派/转办/加签）、已办（含加签中间同意/委派退回）、
 * 我发起的（各终态）、抄送发送与持久化、分页与条件过滤、权限/参数校验、操作日志、OpenAPI 版本与残留清理。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowQueryHttpIT {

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
    private static final String DEFAULT_UA = "OA-WQ-IT/1.0";
    private static final String PROCESS_KEY = "oaWfItQueryFlow";
    private static final String PROCESS_NAME = "IT 查询流程";
    private static final String DEPLOYMENT_PREFIX = "OA-WQ-IT-";
    private static final String INSTANCES_PATH = "/api/v1/workflow/instances";
    private static final String TASKS_PATH = "/api/v1/workflow/tasks";
    private static final String DEFINITIONS_PATH = "/api/v1/workflow/definitions";
    private static final String TODO_PATH = TASKS_PATH + "/todo";
    private static final String DONE_PATH = TASKS_PATH + "/done";
    private static final String STARTED_PATH = INSTANCES_PATH + "/started";
    private static final String CC_LIST_PATH = INSTANCES_PATH + "/cc";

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
        rawPassword = "WqIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void todoCoversEligibilityPaginationFiltersAndIsolation() throws Exception {
        Session starter = login("it_wq_starter");
        Session approver = login("it_wq_approver");
        Session approver2 = login("it_wq_approver2");
        Session gm = login("it_wq_gm");
        Session outsider = login("it_wq_outsider");
        Session basic = login("it_wq_basic");
        deployFlow(starter);

        String suffix = UUID.randomUUID().toString();
        String bkA = "WQ-TODO-A-" + suffix;
        String bkB = "WQ-TODO-B-" + suffix;
        String bkC = "WQ-TODO-C-" + suffix;
        Started a = start(starter, bkA, "leaveForm");
        Started b = start(starter, bkB, "leaveForm");
        Started c = start(starter, bkC, "leaveForm");

        // 初始：三个流程均停在部门审批，办理人 9701 看到 3 条待办
        HttpResponse<String> todoResponse = get(TODO_PATH, approver.accessToken(), null);
        assertThat(todoResponse.statusCode()).isEqualTo(200);
        JsonNode todoData = data(todoResponse);
        assertThat(todoData.path("total").asLong()).isEqualTo(3);
        assertThat(todoData.path("page").asLong()).isEqualTo(1);
        assertThat(todoData.path("size").asLong()).isEqualTo(20);
        assertThat(todoData.path("records").size()).isEqualTo(3);

        JsonNode itemA = findByBusinessKey(todoData.path("records"), bkA);
        assertThat(itemA.path("taskId").asString()).isEqualTo(a.taskId());
        assertThat(itemA.path("taskName").asString()).isEqualTo("部门审批");
        assertThat(itemA.path("taskDefinitionKey").asString()).isEqualTo("deptApprove");
        assertThat(itemA.path("processInstanceId").asString()).isEqualTo(a.processInstanceId());
        assertThat(itemA.path("processDefinitionId").asString()).isEqualTo(a.processDefinitionId());
        assertThat(itemA.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(itemA.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(itemA.path("businessKey").asString()).isEqualTo(bkA);
        assertThat(itemA.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(itemA.path("initiatorId").asString()).isEqualTo("9700");
        assertThat(itemA.path("initiatorName").asString()).isEqualTo("IT查询发起人");
        assertThat(itemA.path("assigneeId").asString()).isEqualTo("9701");
        assertThat(itemA.path("ownerId").isNull()).isTrue();
        assertThat(itemA.path("delegationState").isNull()).isTrue();
        assertThat(itemA.path("addSignTask").asBoolean()).isFalse();
        assertThat(itemA.path("pendingUserIds").size()).isZero();
        assertThat(itemA.path("urgeCount").asInt()).isZero();
        assertThat(itemA.path("createdAt").asString()).isNotBlank();
        assertThat(itemA.path("dueDate").isNull()).isTrue();
        assertThat(itemA.path("suspended").asBoolean()).isFalse();

        // 分页：size=2 两页合计 3 条且不重复
        JsonNode page1 = data(get(TODO_PATH, approver.accessToken(), "page=1&size=2"));
        JsonNode page2 = data(get(TODO_PATH, approver.accessToken(), "page=2&size=2"));
        assertThat(page1.path("total").asLong()).isEqualTo(3);
        assertThat(page1.path("records").size()).isEqualTo(2);
        assertThat(page2.path("total").asLong()).isEqualTo(3);
        assertThat(page2.path("records").size()).isEqualTo(1);
        List<String> todoIds = new ArrayList<>();
        for (JsonNode row : page1.path("records")) {
            todoIds.add(row.path("taskId").asString());
        }
        for (JsonNode row : page2.path("records")) {
            todoIds.add(row.path("taskId").asString());
        }
        assertThat(todoIds).containsExactlyInAnyOrder(a.taskId(), b.taskId(), c.taskId());

        // 条件过滤：业务标识模糊、任务名称模糊、流程 key 精确
        JsonNode byBusiness = data(get(TODO_PATH, approver.accessToken(), "businessKey=" + enc("-A-" + suffix)));
        assertThat(byBusiness.path("total").asLong()).isEqualTo(1);
        assertThat(byBusiness.path("records").get(0).path("taskId").asString()).isEqualTo(a.taskId());
        JsonNode byTaskName = data(get(TODO_PATH, approver.accessToken(), "taskName=" + enc("部门")));
        assertThat(byTaskName.path("total").asLong()).isEqualTo(3);
        JsonNode byTaskNameMiss = data(get(TODO_PATH, approver.accessToken(), "taskName=" + enc("不存在的节点")));
        assertThat(byTaskNameMiss.path("total").asLong()).isZero();
        assertThat(byTaskNameMiss.path("records").size()).isZero();
        JsonNode byKey = data(get(TODO_PATH, approver.accessToken(), "processDefinitionKey=" + PROCESS_KEY));
        assertThat(byKey.path("total").asLong()).isEqualTo(3);
        JsonNode byWrongKey = data(get(TODO_PATH, approver.accessToken(), "processDefinitionKey=noSuchFlow"));
        assertThat(byWrongKey.path("total").asLong()).isZero();

        // 数据隔离与权限
        JsonNode outsiderTodo = data(get(TODO_PATH, outsider.accessToken(), null));
        assertThat(outsiderTodo.path("total").asLong()).isZero();
        assertThat(outsiderTodo.path("records").size()).isZero();
        HttpResponse<String> denied = get(TODO_PATH, basic.accessToken(), null);
        assertThat(denied.statusCode()).isEqualTo(403);
        assertThat(json(denied).path("code").asInt()).isEqualTo(40300);
        assertThat(json(denied).path("message").asString()).isEqualTo("无权访问该资源");
        assertThat(get(TODO_PATH, null, null).statusCode()).isEqualTo(401);

        // 转办 A 给 9702：9701 不再看到，9702 看到且为普通任务
        HttpResponse<String> transferred = post(TASKS_PATH + "/" + a.taskId() + "/transfer",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null);
        assertThat(transferred.statusCode()).isEqualTo(200);
        assertThat(data(get(TODO_PATH, approver.accessToken(), null)).path("total").asLong()).isEqualTo(2);
        JsonNode approver2AfterTransfer = data(get(TODO_PATH, approver2.accessToken(), null));
        assertThat(approver2AfterTransfer.path("total").asLong()).isEqualTo(1);
        JsonNode transferredItem = approver2AfterTransfer.path("records").get(0);
        assertThat(transferredItem.path("taskId").asString()).isEqualTo(a.taskId());
        assertThat(transferredItem.path("assigneeId").asString()).isEqualTo("9702");
        assertThat(transferredItem.path("delegationState").isNull()).isTrue();

        // 委派 B 给 9702：PENDING 期间仅被委派人可见，原办理人不可见
        HttpResponse<String> delegated = post(TASKS_PATH + "/" + b.taskId() + "/delegate",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null);
        assertThat(delegated.statusCode()).isEqualTo(200);
        assertThat(data(get(TODO_PATH, approver.accessToken(), null)).path("total").asLong()).isEqualTo(1);
        JsonNode approver2AfterDelegate = data(get(TODO_PATH, approver2.accessToken(), null));
        assertThat(approver2AfterDelegate.path("total").asLong()).isEqualTo(2);
        JsonNode delegatedItem = findByTaskId(approver2AfterDelegate.path("records"), b.taskId());
        assertThat(delegatedItem.path("assigneeId").asString()).isEqualTo("9702");
        assertThat(delegatedItem.path("ownerId").asString()).isEqualTo("9701");
        assertThat(delegatedItem.path("delegationState").asString()).isEqualTo("PENDING");
        assertThat(delegatedItem.path("addSignTask").asBoolean()).isFalse();

        // 被委派人同意退回原办理人：B 重新回到 9701 待办，从 9702 待办消失
        HttpResponse<String> resolved = post(TASKS_PATH + "/" + b.taskId() + "/approve",
                approver2.accessToken(), null, null);
        assertThat(resolved.statusCode()).isEqualTo(200);
        assertThat(data(resolved).path("status").asString()).isEqualTo("DELEGATE_RESOLVED");
        assertThat(data(get(TODO_PATH, approver2.accessToken(), null)).path("total").asLong()).isEqualTo(1);
        JsonNode approverAfterResolve = data(get(TODO_PATH, approver.accessToken(), null));
        assertThat(approverAfterResolve.path("total").asLong()).isEqualTo(2);
        JsonNode resolvedItem = findByTaskId(approverAfterResolve.path("records"), b.taskId());
        assertThat(resolvedItem.path("assigneeId").asString()).isEqualTo("9701");
        assertThat(resolvedItem.path("delegationState").isNull()).isTrue();

        // 加签 C：原办理人与加签人均可见，未同意列表包含全部未同意参与人（含原办理人 9701）
        HttpResponse<String> addedSign = post(TASKS_PATH + "/" + c.taskId() + "/add-sign",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9702, 9703))), null);
        assertThat(addedSign.statusCode()).isEqualTo(200);
        JsonNode approverDuringSign = data(get(TODO_PATH, approver.accessToken(), null));
        assertThat(approverDuringSign.path("total").asLong()).isEqualTo(2);
        JsonNode signItem = findByTaskId(approverDuringSign.path("records"), c.taskId());
        assertThat(signItem.path("addSignTask").asBoolean()).isTrue();
        assertThat(values(signItem.path("pendingUserIds"))).containsExactly("9701", "9702", "9703");
        JsonNode approver2DuringSign = data(get(TODO_PATH, approver2.accessToken(), null));
        assertThat(approver2DuringSign.path("total").asLong()).isEqualTo(2);
        assertThat(values(findByTaskId(approver2DuringSign.path("records"), c.taskId()).path("pendingUserIds")))
                .containsExactly("9701", "9702", "9703");
        JsonNode gmDuringSign = data(get(TODO_PATH, gm.accessToken(), null));
        assertThat(gmDuringSign.path("total").asLong()).isEqualTo(1);
        assertThat(findByTaskId(gmDuringSign.path("records"), c.taskId()).path("addSignTask").asBoolean()).isTrue();

        // 加签人 9702 同意后：不再出现在 9702 待办，其他参与人待办保留且未同意列表更新
        HttpResponse<String> signApproved = post(TASKS_PATH + "/" + c.taskId() + "/approve",
                approver2.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "加签同意")), null);
        assertThat(signApproved.statusCode()).isEqualTo(200);
        assertThat(data(signApproved).path("status").asString()).isEqualTo("SIGN_PENDING");
        assertThat(data(get(TODO_PATH, approver2.accessToken(), null)).path("total").asLong()).isEqualTo(1);
        JsonNode approverAfterSign = data(get(TODO_PATH, approver.accessToken(), null));
        assertThat(values(findByTaskId(approverAfterSign.path("records"), c.taskId()).path("pendingUserIds")))
                .containsExactly("9701", "9703");
        JsonNode gmAfterSign = data(get(TODO_PATH, gm.accessToken(), null));
        assertThat(gmAfterSign.path("total").asLong()).isEqualTo(1);
        assertThat(values(gmAfterSign.path("records").get(0).path("pendingUserIds"))).containsExactly("9701", "9703");

        // 9703 同意后加签全部完成，任务回到原办理人 9701 确认：9702/9703 从待办消失，9701 仍有 B、C
        HttpResponse<String> gmApproved = post(TASKS_PATH + "/" + c.taskId() + "/approve",
                gm.accessToken(), null, null);
        assertThat(gmApproved.statusCode()).isEqualTo(200);
        assertThat(data(gmApproved).path("processEnded").asBoolean()).isFalse();
        assertThat(data(get(TODO_PATH, gm.accessToken(), null)).path("total").asLong()).isZero();
        JsonNode approverFinal = data(get(TODO_PATH, approver.accessToken(), null));
        assertThat(approverFinal.path("total").asLong()).isEqualTo(2);
        JsonNode waitingOwner = findByTaskId(approverFinal.path("records"), c.taskId());
        assertThat(waitingOwner.path("addSignTask").asBoolean()).isTrue();
        assertThat(values(waitingOwner.path("pendingUserIds"))).containsExactly("9701");
        JsonNode approver2Final = data(get(TODO_PATH, approver2.accessToken(), null));
        assertThat(approver2Final.path("total").asLong()).isEqualTo(1);
        assertThat(approver2Final.path("records").get(0).path("taskId").asString()).isEqualTo(a.taskId());

        // 9701 确认 C：加签任务离开部门审批，进入总经理审批
        HttpResponse<String> ownerApprovedC = post(TASKS_PATH + "/" + c.taskId() + "/approve",
                approver.accessToken(), null, null);
        assertThat(ownerApprovedC.statusCode()).isEqualTo(200);
        assertThat(data(ownerApprovedC).path("status").asString()).isEqualTo("APPROVED");
        assertThat(data(get(TODO_PATH, approver.accessToken(), null)).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(TODO_PATH, gm.accessToken(), null)).path("total").asLong()).isEqualTo(1);

        // 9701 同意 B：B 离开部门审批进入总经理审批，9701 待办清零
        HttpResponse<String> bApproved = post(TASKS_PATH + "/" + b.taskId() + "/approve",
                approver.accessToken(), null, null);
        assertThat(bApproved.statusCode()).isEqualTo(200);
        assertThat(data(bApproved).path("status").asString()).isEqualTo("APPROVED");
        assertThat(data(bApproved).path("processEnded").asBoolean()).isFalse();
        assertThat(data(get(TODO_PATH, approver.accessToken(), null)).path("total").asLong()).isZero();
        assertThat(data(get(TODO_PATH, gm.accessToken(), null)).path("total").asLong()).isEqualTo(2);
    }

    @Test
    void doneCoversApproveRejectAddSignDelegateAndFilters() throws Exception {
        Session starter = login("it_wq_starter");
        Session approver = login("it_wq_approver");
        Session approver2 = login("it_wq_approver2");
        Session gm = login("it_wq_gm");
        Session outsider = login("it_wq_outsider");
        Session basic = login("it_wq_basic");
        deployFlow(starter);
        String suffix = UUID.randomUUID().toString();

        // P1：部门同意 -> 总经理同意（正常完成）
        String bk1 = "WQ-DONE-1-" + suffix;
        Started p1 = start(starter, bk1, "leaveForm");
        assertThat(post(TASKS_PATH + "/" + p1.taskId() + "/approve", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "P1部门同意")), null).statusCode()).isEqualTo(200);
        JsonNode p1AfterDept = data(get(TODO_PATH, gm.accessToken(), null));
        String p1GmTask = p1AfterDept.path("records").get(0).path("taskId").asString();
        assertThat(post(TASKS_PATH + "/" + p1GmTask + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "P1终审同意")), null).statusCode()).isEqualTo(200);

        // P2：部门驳回终止
        String bk2 = "WQ-DONE-2-" + suffix;
        Started p2 = start(starter, bk2, null);
        assertThat(post(TASKS_PATH + "/" + p2.taskId() + "/reject", approver.accessToken(), null, null)
                .statusCode()).isEqualTo(200);

        // P3：部门加签 9702、9703；两人依次同意后部门办理人同意完成
        String bk3 = "WQ-DONE-3-" + suffix;
        Started p3 = start(starter, bk3, null);
        assertThat(post(TASKS_PATH + "/" + p3.taskId() + "/add-sign", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(9702, 9703))), null).statusCode()).isEqualTo(200);
        assertThat(post(TASKS_PATH + "/" + p3.taskId() + "/approve", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "加签复核通过")), null).statusCode()).isEqualTo(200);
        assertThat(post(TASKS_PATH + "/" + p3.taskId() + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "加签终审通过")), null).statusCode()).isEqualTo(200);
        HttpResponse<String> p3Completed = post(TASKS_PATH + "/" + p3.taskId() + "/approve", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "加签后同意")), null);
        assertThat(p3Completed.statusCode()).isEqualTo(200);
        assertThat(data(p3Completed).path("status").asString()).isEqualTo("APPROVED");
        assertThat(data(p3Completed).path("processEnded").asBoolean()).isFalse();
        String p3GmTask = data(p3Completed).path("activeTaskIds").get(0).asString();
        HttpResponse<String> p3GmCompleted = post(TASKS_PATH + "/" + p3GmTask + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "加签流程终审同意")), null);
        assertThat(p3GmCompleted.statusCode()).isEqualTo(200);
        assertThat(data(p3GmCompleted).path("processEnded").asBoolean()).isTrue();

        // P4：部门委派 9702；9702 同意退回后由部门办理人确认完成
        String bk4 = "WQ-DONE-4-" + suffix;
        Started p4 = start(starter, bk4, null);
        assertThat(post(TASKS_PATH + "/" + p4.taskId() + "/delegate", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID)), null).statusCode()).isEqualTo(200);
        assertThat(post(TASKS_PATH + "/" + p4.taskId() + "/approve", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "委派处理完成")), null).statusCode()).isEqualTo(200);
        HttpResponse<String> p4Completed = post(TASKS_PATH + "/" + p4.taskId() + "/approve", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "委派确认通过")), null);
        assertThat(p4Completed.statusCode()).isEqualTo(200);
        assertThat(data(p4Completed).path("status").asString()).isEqualTo("APPROVED");
        assertThat(data(p4Completed).path("processEnded").asBoolean()).isFalse();
        String p4GmTask = data(p4Completed).path("activeTaskIds").get(0).asString();
        HttpResponse<String> p4GmCompleted = post(TASKS_PATH + "/" + p4GmTask + "/approve", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", "委派流程终审同意")), null);
        assertThat(p4GmCompleted.statusCode()).isEqualTo(200);
        assertThat(data(p4GmCompleted).path("processEnded").asBoolean()).isTrue();

        // 9701 已办：3 次同意 + 1 次驳回
        JsonNode approverDone = data(get(DONE_PATH, approver.accessToken(), null));
        assertThat(approverDone.path("total").asLong()).isEqualTo(4);
        assertThat(approverDone.path("records").size()).isEqualTo(4);
        JsonNode d1 = findByBusinessKey(approverDone.path("records"), bk1);
        assertThat(d1.path("action").asString()).isEqualTo("APPROVE");
        assertThat(d1.path("comment").asString()).isEqualTo("P1部门同意");
        assertThat(d1.path("taskId").asString()).isEqualTo(p1.taskId());
        assertThat(d1.path("taskName").asString()).isEqualTo("部门审批");
        assertThat(d1.path("taskDefinitionKey").asString()).isEqualTo("deptApprove");
        assertThat(d1.path("processInstanceId").asString()).isEqualTo(p1.processInstanceId());
        assertThat(d1.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(d1.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(d1.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(d1.path("initiatorId").asString()).isEqualTo("9700");
        assertThat(d1.path("initiatorName").asString()).isEqualTo("IT查询发起人");
        assertThat(d1.path("processStatus").asString()).isEqualTo("COMPLETED");
        assertThat(d1.path("processFinished").asBoolean()).isTrue();
        assertThat(d1.path("operatedAt").asString()).isNotBlank();
        assertThat(d1.path("commentId").asString()).isNotBlank();

        JsonNode d2 = findByBusinessKey(approverDone.path("records"), bk2);
        assertThat(d2.path("action").asString()).isEqualTo("REJECT");
        assertThat(d2.path("comment").asString()).isEqualTo("驳回");
        assertThat(d2.path("processStatus").asString()).isEqualTo("REJECTED");
        assertThat(d2.path("processFinished").asBoolean()).isTrue();
        JsonNode d3 = findByBusinessKey(approverDone.path("records"), bk3);
        assertThat(d3.path("action").asString()).isEqualTo("APPROVE");
        assertThat(d3.path("comment").asString()).isEqualTo("加签后同意");
        assertThat(d3.path("processStatus").asString()).isEqualTo("COMPLETED");
        JsonNode d4 = findByBusinessKey(approverDone.path("records"), bk4);
        assertThat(d4.path("action").asString()).isEqualTo("APPROVE");
        assertThat(d4.path("comment").asString()).isEqualTo("委派确认通过");
        assertThat(d4.path("processStatus").asString()).isEqualTo("COMPLETED");

        // 9702 已办：加签中间同意 + 委派处理退回都要计入
        JsonNode approver2Done = data(get(DONE_PATH, approver2.accessToken(), null));
        assertThat(approver2Done.path("total").asLong()).isEqualTo(2);
        JsonNode a2p3 = findByBusinessKey(approver2Done.path("records"), bk3);
        assertThat(a2p3.path("action").asString()).isEqualTo("APPROVE");
        assertThat(a2p3.path("comment").asString()).isEqualTo("加签复核通过");
        assertThat(a2p3.path("taskName").asString()).isEqualTo("部门审批");
        assertThat(a2p3.path("processStatus").asString()).isEqualTo("COMPLETED");
        JsonNode a2p4 = findByBusinessKey(approver2Done.path("records"), bk4);
        assertThat(a2p4.path("action").asString()).isEqualTo("APPROVE");
        assertThat(a2p4.path("comment").asString()).isEqualTo("委派处理完成");
        assertThat(a2p4.path("processStatus").asString()).isEqualTo("COMPLETED");

        // 9703 已办：P1 总经理审批 + P3 加签同意与后续总经理审批 + P4 总经理审批
        JsonNode gmDone = data(get(DONE_PATH, gm.accessToken(), null));
        assertThat(gmDone.path("total").asLong()).isEqualTo(4);
        JsonNode gmP1 = findByBusinessKeyAndComment(gmDone.path("records"), bk1, "P1终审同意");
        assertThat(gmP1.path("taskName").asString()).isEqualTo("总经理审批");
        assertThat(gmP1.path("processStatus").asString()).isEqualTo("COMPLETED");
        JsonNode gmP3Sign = findByBusinessKeyAndComment(gmDone.path("records"), bk3, "加签终审通过");
        assertThat(gmP3Sign.path("taskName").asString()).isEqualTo("部门审批");
        assertThat(gmP3Sign.path("processStatus").asString()).isEqualTo("COMPLETED");
        JsonNode gmP3Final = findByBusinessKeyAndComment(gmDone.path("records"), bk3, "加签流程终审同意");
        assertThat(gmP3Final.path("taskName").asString()).isEqualTo("总经理审批");
        JsonNode gmP4Final = findByBusinessKeyAndComment(gmDone.path("records"), bk4, "委派流程终审同意");
        assertThat(gmP4Final.path("taskName").asString()).isEqualTo("总经理审批");

        // 过滤、排序与分页
        JsonNode byReject = data(get(DONE_PATH, approver.accessToken(), "action=REJECT"));
        assertThat(byReject.path("total").asLong()).isEqualTo(1);
        assertThat(byReject.path("records").get(0).path("businessKey").asString()).isEqualTo(bk2);
        JsonNode byActionAndBusiness = data(get(DONE_PATH, approver.accessToken(),
                "action=approve&businessKey=" + enc("-3-" + suffix)));
        assertThat(byActionAndBusiness.path("total").asLong()).isEqualTo(1);
        assertThat(byActionAndBusiness.path("records").get(0).path("comment").asString()).isEqualTo("加签后同意");
        JsonNode byTaskName = data(get(DONE_PATH, approver.accessToken(), "taskName=" + enc("部门")));
        assertThat(byTaskName.path("total").asLong()).isEqualTo(4);
        JsonNode byTaskNameMiss = data(get(DONE_PATH, approver.accessToken(), "taskName=" + enc("总经理")));
        assertThat(byTaskNameMiss.path("total").asLong()).isZero();
        assertThat(data(get(DONE_PATH, approver.accessToken(), "processDefinitionKey=" + PROCESS_KEY))
                .path("total").asLong()).isEqualTo(4);
        assertThat(data(get(DONE_PATH, approver.accessToken(), "processDefinitionKey=noSuchFlow"))
                .path("total").asLong()).isZero();

        JsonNode donePage1 = data(get(DONE_PATH, approver.accessToken(), "page=1&size=2"));
        JsonNode donePage2 = data(get(DONE_PATH, approver.accessToken(), "page=2&size=2"));
        JsonNode donePage3 = data(get(DONE_PATH, approver.accessToken(), "page=3&size=2"));
        assertThat(donePage1.path("total").asLong()).isEqualTo(4);
        assertThat(donePage1.path("records").size()).isEqualTo(2);
        assertThat(donePage2.path("records").size()).isEqualTo(2);
        assertThat(donePage3.path("records").size()).isZero();
        List<String> doneCommentIds = new ArrayList<>();
        String previousTime = null;
        for (JsonNode page : List.of(donePage1, donePage2)) {
            for (JsonNode row : page.path("records")) {
                doneCommentIds.add(row.path("commentId").asString());
                String operatedAt = row.path("operatedAt").asString();
                if (previousTime != null) {
                    assertThat(operatedAt.compareTo(previousTime)).isLessThanOrEqualTo(0);
                }
                previousTime = operatedAt;
            }
        }
        assertThat(doneCommentIds).doesNotHaveDuplicates().hasSize(4);

        // 越权/无权限/非法动作
        assertThat(data(get(DONE_PATH, outsider.accessToken(), null)).path("total").asLong()).isZero();
        assertThat(get(DONE_PATH, basic.accessToken(), null).statusCode()).isEqualTo(403);
        HttpResponse<String> badAction = get(DONE_PATH, approver.accessToken(), "action=withdraw");
        assertThat(badAction.statusCode()).isEqualTo(400);
        assertThat(json(badAction).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badAction).path("message").asString()).isEqualTo("已办动作只能为 APPROVE 或 REJECT");
    }

    @Test
    void startedCoversStatusesActiveTasksFiltersAndPagination() throws Exception {
        Session starter = login("it_wq_starter");
        Session approver = login("it_wq_approver");
        Session gm = login("it_wq_gm");
        Session basic = login("it_wq_basic");
        deployFlow(starter);
        String suffix = UUID.randomUUID().toString();

        // P1 正常审批完成
        String bkCompleted = "WQ-STARTED-OK-" + suffix;
        Started completed = start(starter, bkCompleted, "leaveForm");
        assertThat(post(TASKS_PATH + "/" + completed.taskId() + "/approve", approver.accessToken(), null, null)
                .statusCode()).isEqualTo(200);
        HttpNodeHolder gmTask = activeTaskOf(starter, completed.processInstanceId());
        assertThat(post(TASKS_PATH + "/" + gmTask.taskId + "/approve", gm.accessToken(), null, null)
                .statusCode()).isEqualTo(200);

        // P2 运行中
        String bkRunning = "WQ-STARTED-RUN-" + suffix;
        Started running = start(starter, bkRunning, "leaveForm");

        // P3 发起人撤回
        String bkWithdrawn = "WQ-STARTED-WD-" + suffix;
        Started withdrawn = start(starter, bkWithdrawn, null);
        HttpResponse<String> withdrawResponse = post(INSTANCES_PATH + "/" + withdrawn.processInstanceId() + "/withdraw",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", "不需要了")), null);
        assertThat(withdrawResponse.statusCode()).isEqualTo(200);
        assertThat(data(withdrawResponse).path("status").asString()).isEqualTo("WITHDRAWN");

        // P4 部门驳回终止
        String bkRejected = "WQ-STARTED-REJ-" + suffix;
        Started rejected = start(starter, bkRejected, null);
        assertThat(post(TASKS_PATH + "/" + rejected.taskId() + "/reject", approver.accessToken(), null, null)
                .statusCode()).isEqualTo(200);

        JsonNode startedData = data(get(STARTED_PATH, starter.accessToken(), null));
        assertThat(startedData.path("total").asLong()).isEqualTo(4);
        assertThat(startedData.path("records").size()).isEqualTo(4);

        JsonNode completedItem = findByBusinessKey(startedData.path("records"), bkCompleted);
        assertThat(completedItem.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(completedItem.path("finished").asBoolean()).isTrue();
        assertThat(completedItem.path("deleteReason").isNull()).isTrue();
        assertThat(completedItem.path("endTime").asString()).isNotBlank();
        assertThat(completedItem.path("durationInMillis").asLong()).isGreaterThanOrEqualTo(0);
        assertThat(completedItem.path("activeTaskIds").size()).isZero();
        assertThat(completedItem.path("activeTaskNames").size()).isZero();

        JsonNode runningItem = findByBusinessKey(startedData.path("records"), bkRunning);
        assertThat(runningItem.path("status").asString()).isEqualTo("RUNNING");
        assertThat(runningItem.path("finished").asBoolean()).isFalse();
        assertThat(runningItem.path("deleteReason").isNull()).isTrue();
        assertThat(runningItem.path("endTime").isNull()).isTrue();
        assertThat(runningItem.path("durationInMillis").isNull()).isTrue();
        assertThat(values(runningItem.path("activeTaskIds"))).containsExactly(running.taskId());
        assertThat(values(runningItem.path("activeTaskNames"))).containsExactly("部门审批");

        JsonNode withdrawnItem = findByBusinessKey(startedData.path("records"), bkWithdrawn);
        assertThat(withdrawnItem.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(withdrawnItem.path("finished").asBoolean()).isTrue();
        assertThat(withdrawnItem.path("deleteReason").asString()).isEqualTo("不需要了");
        assertThat(withdrawnItem.path("activeTaskIds").size()).isZero();

        JsonNode rejectedItem = findByBusinessKey(startedData.path("records"), bkRejected);
        assertThat(rejectedItem.path("status").asString()).isEqualTo("REJECTED");
        assertThat(rejectedItem.path("finished").asBoolean()).isTrue();
        assertThat(rejectedItem.path("deleteReason").asString()).isEqualTo("驳回: 驳回");
        assertThat(rejectedItem.path("activeTaskIds").size()).isZero();

        // 公共字段
        assertThat(runningItem.path("processInstanceId").asString()).isEqualTo(running.processInstanceId());
        assertThat(runningItem.path("processDefinitionId").asString()).isEqualTo(running.processDefinitionId());
        assertThat(runningItem.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(runningItem.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(runningItem.path("processDefinitionVersion").asInt()).isEqualTo(1);
        assertThat(runningItem.path("businessKey").asString()).isEqualTo(bkRunning);
        assertThat(runningItem.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(runningItem.path("initiatorId").asString()).isEqualTo("9700");
        assertThat(runningItem.path("initiatorName").asString()).isEqualTo("IT查询发起人");
        assertThat(runningItem.path("startTime").asString()).isNotBlank();

        // finished 过滤
        JsonNode unfinished = data(get(STARTED_PATH, starter.accessToken(), "finished=false"));
        assertThat(unfinished.path("total").asLong()).isEqualTo(1);
        assertThat(unfinished.path("records").get(0).path("businessKey").asString()).isEqualTo(bkRunning);
        JsonNode finished = data(get(STARTED_PATH, starter.accessToken(), "finished=true"));
        assertThat(finished.path("total").asLong()).isEqualTo(3);
        assertThat(values(finished.path("records"), "businessKey"))
                .containsExactlyInAnyOrder(bkCompleted, bkWithdrawn, bkRejected);

        // 条件过滤与分页
        JsonNode byBusiness = data(get(STARTED_PATH, starter.accessToken(),
                "businessKey=" + enc("STARTED-RUN-" + suffix)));
        assertThat(byBusiness.path("total").asLong()).isEqualTo(1);
        assertThat(byBusiness.path("records").get(0).path("businessKey").asString()).isEqualTo(bkRunning);
        assertThat(data(get(STARTED_PATH, starter.accessToken(), "processDefinitionKey=" + PROCESS_KEY))
                .path("total").asLong()).isEqualTo(4);
        assertThat(data(get(STARTED_PATH, starter.accessToken(), "processDefinitionKey=noSuchFlow"))
                .path("total").asLong()).isZero();
        JsonNode page1 = data(get(STARTED_PATH, starter.accessToken(), "page=1&size=2"));
        JsonNode page2 = data(get(STARTED_PATH, starter.accessToken(), "page=2&size=2"));
        JsonNode page3 = data(get(STARTED_PATH, starter.accessToken(), "page=3&size=2"));
        assertThat(page1.path("total").asLong()).isEqualTo(4);
        assertThat(page1.path("records").size()).isEqualTo(2);
        assertThat(page2.path("records").size()).isEqualTo(2);
        assertThat(page3.path("records").size()).isZero();
        List<String> pids = new ArrayList<>();
        for (JsonNode page : List.of(page1, page2)) {
            for (JsonNode row : page.path("records")) {
                pids.add(row.path("processInstanceId").asString());
            }
        }
        assertThat(pids).doesNotHaveDuplicates().hasSize(4);

        // 数据隔离与权限
        assertThat(data(get(STARTED_PATH, approver.accessToken(), null)).path("total").asLong()).isZero();
        assertThat(get(STARTED_PATH, basic.accessToken(), null).statusCode()).isEqualTo(403);
        assertThat(get(STARTED_PATH, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void ccSendListPersistsAfterProcessEndAndFilters() throws Exception {
        Session starter = login("it_wq_starter");
        Session approver = login("it_wq_approver");
        Session approver2 = login("it_wq_approver2");
        Session gm = login("it_wq_gm");
        Session outsider = login("it_wq_outsider");
        Session basic = login("it_wq_basic");
        deployFlow(starter);
        String suffix = UUID.randomUUID().toString();

        String bk1 = "WQ-CC-1-" + suffix;
        Started p1 = start(starter, bk1, "leaveForm");

        // 首次抄送给 9702、9703
        String ccBody = jsonMapper.writeValueAsString(Map.of("users", List.of(9702, 9703), "comment", "请财务知悉"));
        HttpResponse<String> ccResponse = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), ccBody, "cc-key-1");
        assertThat(ccResponse.statusCode()).isEqualTo(200);
        JsonNode ccData = data(ccResponse);
        assertThat(ccData.path("action").asString()).isEqualTo("CC");
        assertThat(ccData.path("processInstanceId").asString()).isEqualTo(p1.processInstanceId());
        assertThat(ccData.path("processDefinitionId").asString()).isEqualTo(p1.processDefinitionId());
        assertThat(ccData.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(ccData.path("businessKey").asString()).isEqualTo(bk1);
        assertThat(ccData.path("operatorId").asString()).isEqualTo("9700");
        assertThat(values(ccData.path("ccUserIds"))).containsExactly("9702", "9703");
        assertThat(values(ccData.path("newlyCcUserIds"))).containsExactly("9702", "9703");
        assertThat(values(ccData.path("activeTaskIds"))).containsExactly(p1.taskId());
        assertThat(ccData.path("comment").asString()).isEqualTo("请财务知悉");
        assertThat(ccData.path("operatedAt").asString()).isNotBlank();
        assertThat(ccData.path("idempotentReplay").asBoolean()).isFalse();

        List<Comment> cc9702 = taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9702");
        assertThat(cc9702).hasSize(1);
        assertThat(cc9702.get(0).getUserId()).isEqualTo("9700");
        assertThat(cc9702.get(0).getFullMessage()).isEqualTo("请财务知悉");
        assertThat(cc9702.get(0).getProcessInstanceId()).isEqualTo(p1.processInstanceId());
        assertThat(cc9702.get(0).getTaskId()).isNull();
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9703")).hasSize(1);

        // 被抄送人 9702 列表可见
        JsonNode list9702 = data(get(CC_LIST_PATH, approver2.accessToken(), null));
        assertThat(list9702.path("total").asLong()).isEqualTo(1);
        JsonNode ccItem = list9702.path("records").get(0);
        assertThat(ccItem.path("processInstanceId").asString()).isEqualTo(p1.processInstanceId());
        assertThat(ccItem.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(ccItem.path("processDefinitionName").asString()).isEqualTo(PROCESS_NAME);
        assertThat(ccItem.path("processDefinitionVersion").asInt()).isEqualTo(1);
        assertThat(ccItem.path("businessKey").asString()).isEqualTo(bk1);
        assertThat(ccItem.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(ccItem.path("initiatorId").asString()).isEqualTo("9700");
        assertThat(ccItem.path("initiatorName").asString()).isEqualTo("IT查询发起人");
        assertThat(ccItem.path("status").asString()).isEqualTo("RUNNING");
        assertThat(ccItem.path("finished").asBoolean()).isFalse();
        assertThat(ccItem.path("deleteReason").isNull()).isTrue();
        assertThat(ccItem.path("startTime").asString()).isNotBlank();
        assertThat(ccItem.path("endTime").isNull()).isTrue();
        assertThat(ccItem.path("durationInMillis").isNull()).isTrue();
        assertThat(values(ccItem.path("activeTaskIds"))).containsExactly(p1.taskId());
        assertThat(values(ccItem.path("activeTaskNames"))).containsExactly("部门审批");
        assertThat(ccItem.path("ccFromId").asString()).isEqualTo("9700");
        assertThat(ccItem.path("ccMessage").asString()).isEqualTo("请财务知悉");
        assertThat(ccItem.path("ccAt").asString()).isNotBlank();

        // 相同幂等键重放：返回首次结果，不重复写评论
        HttpResponse<String> replay = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), ccBody, "cc-key-1");
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(data(replay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(values(data(replay).path("newlyCcUserIds"))).containsExactly("9702", "9703");
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9702")).hasSize(1);
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9703")).hasSize(1);

        // 新幂等键重复抄送同一批人：自然幂等，不重复写入
        HttpResponse<String> naturalReplay = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), ccBody, "cc-key-2");
        assertThat(naturalReplay.statusCode()).isEqualTo(200);
        assertThat(data(naturalReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(naturalReplay).path("newlyCcUserIds").size()).isZero();
        assertThat(values(data(naturalReplay).path("ccUserIds"))).containsExactly("9702", "9703");
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9702")).hasSize(1);

        // 追加抄送 9704：新增生效，之前已抄送人不重复
        HttpResponse<String> addOutsider = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9704, 9702))), "cc-key-3");
        assertThat(addOutsider.statusCode()).isEqualTo(200);
        assertThat(values(data(addOutsider).path("ccUserIds"))).containsExactly("9704", "9702");
        assertThat(values(data(addOutsider).path("newlyCcUserIds"))).containsExactly("9704");
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9702")).hasSize(1);
        assertThat(taskService.getProcessInstanceComments(p1.processInstanceId(), "cc:9704")).hasSize(1);
        assertThat(data(get(CC_LIST_PATH, outsider.accessToken(), null)).path("total").asLong()).isEqualTo(1);

        // 参数与业务校验
        HttpResponse<String> self = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9700))), null);
        assertThat(self.statusCode()).isEqualTo(400);
        assertThat(json(self).path("code").asInt()).isEqualTo(40000);
        assertThat(json(self).path("message").asString()).isEqualTo("不能抄送给自己");

        HttpResponse<String> disabled = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9706))), null);
        assertThat(disabled.statusCode()).isEqualTo(400);
        assertThat(json(disabled).path("message").asString()).isEqualTo("抄送用户不存在或已停用: 9706");

        HttpResponse<String> emptyUsers = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of())), null);
        assertThat(emptyUsers.statusCode()).isEqualTo(400);
        assertThat(json(emptyUsers).path("message").asString()).contains("抄送用户不能为空");

        HttpResponse<String> missing = post(INSTANCES_PATH + "/no-such-process/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9702))), null);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missing).path("message").asString()).isEqualTo("流程实例不存在: no-such-process");

        // 完成 P1 后：抄送记录对 9702 仍然可见，流程状态变为 COMPLETED
        HttpResponse<String> approverCompleted = post(TASKS_PATH + "/" + p1.taskId() + "/approve",
                approver.accessToken(), null, null);
        assertThat(approverCompleted.statusCode()).isEqualTo(200);
        String gmTaskId = data(approverCompleted).path("activeTaskIds").get(0).asString();
        assertThat(post(TASKS_PATH + "/" + gmTaskId + "/approve", gm.accessToken(), null, null).statusCode())
                .isEqualTo(200);
        JsonNode afterComplete = data(get(CC_LIST_PATH, approver2.accessToken(), null));
        assertThat(afterComplete.path("total").asLong()).isEqualTo(1);
        JsonNode completedCc = afterComplete.path("records").get(0);
        assertThat(completedCc.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(completedCc.path("finished").asBoolean()).isTrue();
        assertThat(completedCc.path("deleteReason").isNull()).isTrue();
        assertThat(completedCc.path("endTime").asString()).isNotBlank();
        assertThat(completedCc.path("durationInMillis").asLong()).isGreaterThanOrEqualTo(0);
        assertThat(completedCc.path("activeTaskIds").size()).isZero();
        assertThat(completedCc.path("activeTaskNames").size()).isZero();
        assertThat(completedCc.path("ccMessage").asString()).isEqualTo("请财务知悉");

        // 已结束流程不能再抄送
        HttpResponse<String> ended = post(INSTANCES_PATH + "/" + p1.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9704))), null);
        assertThat(ended.statusCode()).isEqualTo(409);
        assertThat(json(ended).path("code").asInt()).isEqualTo(40900);
        assertThat(json(ended).path("message").asString()).isEqualTo("流程实例已结束，无法抄送");

        // 第二个流程抄送给 9702（不填说明默认“抄送”），验证同一接收人列表排序/过滤/分页
        String bk2 = "WQ-CC-2-" + suffix;
        Started p2 = start(starter, bk2, null);
        HttpResponse<String> cc2 = post(INSTANCES_PATH + "/" + p2.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9702))), "cc-key-4");
        assertThat(cc2.statusCode()).isEqualTo(200);
        assertThat(data(cc2).path("comment").isNull()).isTrue();
        assertThat(values(data(cc2).path("newlyCcUserIds"))).containsExactly("9702");

        JsonNode twoItems = data(get(CC_LIST_PATH, approver2.accessToken(), null));
        assertThat(twoItems.path("total").asLong()).isEqualTo(2);
        JsonNode newest = twoItems.path("records").get(0);
        assertThat(newest.path("processInstanceId").asString()).isEqualTo(p2.processInstanceId());
        assertThat(newest.path("ccMessage").asString()).isEqualTo("抄送");
        assertThat(newest.path("status").asString()).isEqualTo("RUNNING");
        JsonNode older = twoItems.path("records").get(1);
        assertThat(older.path("processInstanceId").asString()).isEqualTo(p1.processInstanceId());

        JsonNode onlyUnfinished = data(get(CC_LIST_PATH, approver2.accessToken(), "finished=false"));
        assertThat(onlyUnfinished.path("total").asLong()).isEqualTo(1);
        assertThat(onlyUnfinished.path("records").get(0).path("processInstanceId").asString())
                .isEqualTo(p2.processInstanceId());
        JsonNode onlyFinished = data(get(CC_LIST_PATH, approver2.accessToken(), "finished=true"));
        assertThat(onlyFinished.path("total").asLong()).isEqualTo(1);
        assertThat(onlyFinished.path("records").get(0).path("processInstanceId").asString())
                .isEqualTo(p1.processInstanceId());
        JsonNode byBusiness = data(get(CC_LIST_PATH, approver2.accessToken(), "businessKey=" + enc("-2-" + suffix)));
        assertThat(byBusiness.path("total").asLong()).isEqualTo(1);
        assertThat(byBusiness.path("records").get(0).path("businessKey").asString()).isEqualTo(bk2);
        assertThat(data(get(CC_LIST_PATH, approver2.accessToken(), "processDefinitionKey=" + PROCESS_KEY))
                .path("total").asLong()).isEqualTo(2);
        assertThat(data(get(CC_LIST_PATH, approver2.accessToken(), "processDefinitionKey=noSuchFlow"))
                .path("total").asLong()).isZero();

        JsonNode ccPage1 = data(get(CC_LIST_PATH, approver2.accessToken(), "page=1&size=1"));
        JsonNode ccPage2 = data(get(CC_LIST_PATH, approver2.accessToken(), "page=2&size=1"));
        JsonNode ccPage3 = data(get(CC_LIST_PATH, approver2.accessToken(), "page=3&size=1"));
        assertThat(ccPage1.path("total").asLong()).isEqualTo(2);
        assertThat(ccPage1.path("records").size()).isEqualTo(1);
        assertThat(ccPage2.path("records").size()).isEqualTo(1);
        assertThat(ccPage3.path("records").size()).isZero();
        assertThat(ccPage1.path("records").get(0).path("processInstanceId").asString())
                .isEqualTo(p2.processInstanceId());
        assertThat(ccPage2.path("records").get(0).path("processInstanceId").asString())
                .isEqualTo(p1.processInstanceId());

        // 数据隔离与权限
        assertThat(data(get(CC_LIST_PATH, approver.accessToken(), null)).path("total").asLong()).isZero();
        assertThat(get(CC_LIST_PATH, basic.accessToken(), null).statusCode()).isEqualTo(403);
        assertThat(get(CC_LIST_PATH, null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void permissionsValidationAuditAndOpenApi() throws Exception {
        Session starter = login("it_wq_starter");
        Session basic = login("it_wq_basic");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);

        HttpResponse<String> me = request("GET", "/api/v1/auth/me", starter.accessToken(), null, null);
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(values(json(me).path("data").path("permissions"))).contains(
                "workflow:task:todo", "workflow:task:done", "workflow:instance:started",
                "workflow:instance:cc", "workflow:instance:cc-list");

        // 基础用户无查询/抄送权限：5 个接口全部 403 且不产生操作日志
        List<String> deniedPaths = List.of(TODO_PATH, DONE_PATH, STARTED_PATH, CC_LIST_PATH);
        for (String path : deniedPaths) {
            HttpResponse<String> denied = get(path, basic.accessToken(), null);
            assertThat(denied.statusCode()).as("基础用户访问 %s", path).isEqualTo(403);
            assertThat(json(denied).path("code").asInt()).isEqualTo(40300);
            assertThat(json(denied).path("message").asString()).isEqualTo("无权访问该资源");
        }
        HttpResponse<String> deniedCc = post(INSTANCES_PATH + "/any-id/cc", basic.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(9702))), null);
        assertThat(deniedCc.statusCode()).isEqualTo(403);
        assertThat(json(deniedCc).path("message").asString()).isEqualTo("无权访问该资源");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?",
                Integer.class, USER_BASIC_ID)).isZero();

        // 未认证
        assertThat(get(TODO_PATH, null, null).statusCode()).isEqualTo(401);
        assertThat(post(INSTANCES_PATH + "/any-id/cc", null,
                jsonMapper.writeValueAsString(Map.of("users", List.of(9702))), null).statusCode()).isEqualTo(401);

        // 参数校验
        HttpResponse<String> badPage = get(TODO_PATH, starter.accessToken(), "page=0");
        assertThat(badPage.statusCode()).isEqualTo(400);
        assertThat(json(badPage).path("message").asString()).contains("页码必须大于等于 1");
        HttpResponse<String> badSize = get(TODO_PATH, starter.accessToken(), "size=101");
        assertThat(badSize.statusCode()).isEqualTo(400);
        assertThat(json(badSize).path("message").asString()).contains("每页条数不能超过 100");
        HttpResponse<String> longKey = get(TODO_PATH, starter.accessToken(),
                "processDefinitionKey=" + "k".repeat(65));
        assertThat(longKey.statusCode()).isEqualTo(400);
        assertThat(json(longKey).path("message").asString()).contains("流程 key 长度不能超过 64");
        HttpResponse<String> badAction = get(DONE_PATH, starter.accessToken(), "action=withdraw");
        assertThat(badAction.statusCode()).isEqualTo(400);
        assertThat(json(badAction).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badAction).path("message").asString()).isEqualTo("已办动作只能为 APPROVE 或 REJECT");

        // 抄送写操作记录操作日志
        String businessKey = "WQ-AUDIT-" + UUID.randomUUID();
        Started started = start(starter, businessKey, null);
        HttpResponse<String> cc = post(INSTANCES_PATH + "/" + started.processInstanceId() + "/cc",
                starter.accessToken(), jsonMapper.writeValueAsString(Map.of("users", List.of(9702), "comment", "审计抄送")),
                null);
        assertThat(cc.statusCode()).isEqualTo(200);
        Map<String, Object> ccLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri,
                       status, error_msg, ip, user_agent
                FROM sys_oper_log
                WHERE module = '流程执行' AND operation = '抄送流程'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) ccLog.get("user_id")).longValue()).isEqualTo(USER_STARTER_ID);
        assertThat(ccLog.get("username")).isEqualTo("it_wq_starter");
        assertThat(ccLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(ccLog.get("request_method")).isEqualTo("POST");
        assertThat(ccLog.get("request_uri")).isEqualTo(INSTANCES_PATH + "/" + started.processInstanceId() + "/cc");
        assertThat(ccLog.get("status")).isEqualTo(1);
        assertThat(ccLog.get("error_msg")).isNull();
        assertThat(ccLog.get("ip")).isEqualTo("127.0.0.1");
        assertThat(ccLog.get("user_agent")).isEqualTo(DEFAULT_UA);

        // 查询接口不写操作日志
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_oper_log WHERE request_uri LIKE ?",
                Integer.class, TASKS_PATH + "/%")).isZero();

        // OpenAPI 版本与新增路径
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.13.0");
        JsonNode paths = body.path("paths");
        assertThat(paths.has(TODO_PATH)).isTrue();
        assertThat(paths.has(DONE_PATH)).isTrue();
        assertThat(paths.has(STARTED_PATH)).isTrue();
        assertThat(paths.has(CC_LIST_PATH)).isTrue();
        assertThat(paths.has(INSTANCES_PATH + "/{processInstanceId}/cc")).isTrue();
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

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
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_process_variable", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_approval_record", Integer.class)).isZero();
        Set<String> wfKeys = redis.keys("oa:wf:*");
        assertThat(wfKeys == null || wfKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT查询部门', 'IT_WQ_DEPT_9700', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT查询管理员', 'IT_WQ_ADMIN', 4, 0, 1, 0),
                (?, 'IT查询基础用户', 'IT_WQ_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_wq_starter',   ?, 'IT查询发起人', ?, 1, 0),
                (?, 'it_wq_approver',  ?, 'IT查询审批人', ?, 1, 0),
                (?, 'it_wq_approver2', ?, 'IT查询复核人', ?, 1, 0),
                (?, 'it_wq_gm',        ?, 'IT查询总经理', ?, 1, 0),
                (?, 'it_wq_outsider',  ?, 'IT查询无关人', ?, 1, 0),
                (?, 'it_wq_basic',     ?, 'IT查询基础人', ?, 1, 0),
                (?, 'it_wq_disabled',  ?, 'IT查询停用人', ?, 0, 0)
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
                (9700, 0,    '流程查询测试目录', 'M', '/workflow-query-test',         NULL,                        NULL,                             1, 1, 1, 0),
                (9701, 9700, '流程查询页',       'C', '/workflow-query-test/index',   'workflow/query/index',      'workflow:query:view',            1, 1, 1, 0),
                (9702, 9701, '查询流程定义',     'F', NULL,                           NULL,                        'workflow:definition:list',       1, 1, 1, 0),
                (9703, 9701, '部署流程定义',     'F', NULL,                           NULL,                        'workflow:definition:deploy',     2, 1, 1, 0),
                (9704, 9701, '启停流程定义',     'F', NULL,                           NULL,                        'workflow:definition:update',     3, 1, 1, 0),
                (9705, 9701, '启动流程',         'F', NULL,                           NULL,                        'workflow:instance:start',        4, 1, 1, 0),
                (9706, 9701, '撤回流程',         'F', NULL,                           NULL,                        'workflow:instance:withdraw',     5, 1, 1, 0),
                (9707, 9701, '同意审批任务',     'F', NULL,                           NULL,                        'workflow:task:approve',          6, 1, 1, 0),
                (9708, 9701, '驳回审批任务',     'F', NULL,                           NULL,                        'workflow:task:reject',           7, 1, 1, 0),
                (9709, 9701, '转办审批任务',     'F', NULL,                           NULL,                        'workflow:task:transfer',         8, 1, 1, 0),
                (9710, 9701, '加签审批任务',     'F', NULL,                           NULL,                        'workflow:task:add-sign',         9, 1, 1, 0),
                (9711, 9701, '委派审批任务',     'F', NULL,                           NULL,                        'workflow:task:delegate',        10, 1, 1, 0),
                (9712, 9701, '催办审批任务',     'F', NULL,                           NULL,                        'workflow:task:urge',            11, 1, 1, 0),
                (9713, 9701, '我的待办',         'F', NULL,                           NULL,                        'workflow:task:todo',            12, 1, 1, 0),
                (9714, 9701, '我的已办',         'F', NULL,                           NULL,                        'workflow:task:done',            13, 1, 1, 0),
                (9715, 9701, '我发起的',         'F', NULL,                           NULL,                        'workflow:instance:started',     14, 1, 1, 0),
                (9716, 9701, '抄送流程',         'F', NULL,                           NULL,                        'workflow:instance:cc',          15, 1, 1, 0),
                (9717, 9701, '抄送我的',         'F', NULL,                           NULL,                        'workflow:instance:cc-list',     16, 1, 1, 0)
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

        for (long menuId = 9700L; menuId <= 9717L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?), (?, ?)",
                ROLE_BASIC_ID, 9700L, ROLE_BASIC_ID, 9701L);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'WQ-%'");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE operator_id BETWEEN 9700 AND 9799 OR business_key LIKE 'WQ-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE initiator_id BETWEEN 9700 AND 9799 OR business_key LIKE 'WQ-%'
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9700 AND 9799 OR username LIKE 'it_wq_%' OR user_agent LIKE 'OA-WQ-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9700 AND 9799 OR username LIKE 'it_wq_%' OR user_agent LIKE 'OA-WQ-IT%'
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
                "name", DEPLOYMENT_PREFIX + "查询测试流程-" + UUID.randomUUID(),
                "bpmnXml", bpmnXml()));
        return post(DEFINITIONS_PATH + "/deploy", session.accessToken(), body, null);
    }

    private Started start(Session session, String businessKey, String formKey) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("deptApprover", "9701");
        variables.put("gmApprover", "9703");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processDefinitionKey", PROCESS_KEY);
        body.put("businessKey", businessKey);
        if (formKey != null) {
            body.put("formKey", formKey);
        }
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

    private HttpNodeHolder activeTaskOf(Session session, String processInstanceId) throws Exception {
        JsonNode started = data(get(STARTED_PATH, session.accessToken(), "finished=false"));
        for (JsonNode row : started.path("records")) {
            if (processInstanceId.equals(row.path("processInstanceId").asString())) {
                return new HttpNodeHolder(row.path("activeTaskIds").get(0).asString());
            }
        }
        throw new AssertionError("未找到运行中的流程实例: " + processInstanceId);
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

    private JsonNode findByBusinessKey(JsonNode records, String businessKey) {
        for (JsonNode row : records) {
            if (businessKey.equals(row.path("businessKey").asString())) {
                return row;
            }
        }
        throw new AssertionError("未找到 businessKey=" + businessKey + " 的记录");
    }

    private JsonNode findByBusinessKeyAndComment(JsonNode records, String businessKey, String comment) {
        for (JsonNode row : records) {
            if (businessKey.equals(row.path("businessKey").asString())
                    && comment.equals(row.path("comment").asString())) {
                return row;
            }
        }
        throw new AssertionError("未找到 businessKey=" + businessKey + "、comment=" + comment + " 的记录");
    }

    private JsonNode findByTaskId(JsonNode records, String taskId) {
        for (JsonNode row : records) {
            if (taskId.equals(row.path("taskId").asString())) {
                return row;
            }
        }
        throw new AssertionError("未找到 taskId=" + taskId + " 的记录");
    }

    private List<String> values(JsonNode array) {
        assertThat(array.isArray()).isTrue();
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asString());
        }
        return values;
    }

    private List<String> values(JsonNode records, String field) {
        List<String> values = new ArrayList<>();
        for (JsonNode row : records) {
            values.add(row.path(field).asString());
        }
        return values;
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
                    <sequenceFlow id="flowDeptToGm" sourceRef="deptApprove" targetRef="gmApprove"/>
                    <userTask id="gmApprove" name="总经理审批" flowable:assignee="${gmApprover}"/>
                    <sequenceFlow id="flowEnd" sourceRef="gmApprove" targetRef="end"/>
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

    private record HttpNodeHolder(String taskId) {
    }
}