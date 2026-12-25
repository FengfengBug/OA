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
import java.util.concurrent.Callable;

import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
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
 * Task9.3 工作流并发审批、幂等与越权边界真实 HTTP 集成测试（默认不随单元测试执行）。
 *
 * <p>使用真实 MySQL/Redis/Flowable 与随机端口 Tomcat，通过 {@link ItConcurrencySupport} 让多个 HTTP 请求
 * 同时放行，覆盖：同任务并发同意（同/不同幂等键）、同意与驳回竞争、发起人撤回与审批竞争、
 * 同业务键并发启动（同/不同幂等键）、并行网关双分支同时同意、幂等键按操作人/动作/任务隔离、
 * 跨用户与跨命令不泄露首次结果。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowConcurrencyHttpIT {

    private static final long DEPT_ID = 9600L;
    private static final long ROLE_ADMIN_ID = 9600L;
    private static final long ROLE_BASIC_ID = 9601L;
    private static final long USER_STARTER_ID = 9600L;
    private static final long USER_APPROVER_ID = 9601L;
    private static final long USER_APPROVER2_ID = 9602L;
    private static final long USER_GM_ID = 9603L;
    private static final long USER_OUTSIDER_ID = 9604L;
    private static final long USER_BASIC_ID = 9605L;
    private static final String DEFAULT_UA = "OA-WC-IT/1.0";
    private static final String PROCESS_KEY = "oaWfItConcurrencyFlow";
    private static final String PARALLEL_KEY = "oaWfItConcurrencyParallelFlow";
    private static final String DEPLOYMENT_PREFIX = "OA-WC-IT-";
    private static final String BUSINESS_PREFIX = "WC-IT-";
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

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private String rawPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        rawPassword = "WcIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void concurrentApproveWithSameIdempotencyKeyExecutesOnceAndReplaysSafely() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        deployFlow(starter);
        String businessKey = BUSINESS_PREFIX + "SAME-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, PROCESS_KEY, businessKey, null,
                "deptApprover", "9601", "gmApprover", "9603");
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        String deptTaskId = data(started).path("activeTaskIds").get(0).asString();

        List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            calls.add(() -> approve(approver, deptTaskId, "并发同意", "wc-same-approve"));
        }
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        int executed = 0;
        int replayed = 0;
        JsonNode canonical = null;
        for (HttpResponse<String> response : responses) {
            assertThat(response.statusCode()).as(response.body()).isIn(200, 409);
            if (response.statusCode() == 409) {
                assertThat(json(response).path("code").asInt()).isEqualTo(40900);
                continue;
            }
            JsonNode body = data(response);
            assertThat(body.path("action").asString()).isEqualTo("APPROVE");
            assertThat(body.path("operatorId").asString()).isEqualTo("9601");
            assertThat(body.path("processInstanceId").asString()).isEqualTo(pid);
            assertThat(body.path("taskId").asString()).isEqualTo(deptTaskId);
            assertThat(body.path("processEnded").asBoolean()).isFalse();
            assertThat(body.path("activeTaskIds")).hasSize(1);
            assertThat(body.path("status").asString()).isEqualTo("APPROVED");
            if (body.path("idempotentReplay").asBoolean()) {
                replayed++;
            } else {
                executed++;
            }
            if (canonical == null) {
                canonical = body;
            } else {
                assertThat(body.path("activeTaskIds")).isEqualTo(canonical.path("activeTaskIds"));
                assertThat(body.path("status").asString()).isEqualTo(canonical.path("status").asString());
            }
        }
        assertThat(executed).as("同一幂等键并发同意只能真实执行一次").isEqualTo(1);
        assertThat(replayed).isEqualTo(responses.stream().filter(r -> r.statusCode() == 200).count() - 1);
        assertThat(canonical).isNotNull();
        String gmTaskId = canonical.path("activeTaskIds").get(0).asString();

        // 并发阶段被锁拒绝的调用，携带同一幂等键重试必须拿到首次结果
        HttpResponse<String> retry = approve(approver, deptTaskId, "并发同意", "wc-same-approve");
        assertThat(retry.statusCode()).as(retry.body()).isEqualTo(200);
        JsonNode retryData = data(retry);
        assertThat(retryData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(retryData.path("processInstanceId").asString()).isEqualTo(pid);
        assertThat(retryData.path("taskId").asString()).isEqualTo(deptTaskId);
        assertThat(retryData.path("activeTaskIds").get(0).asString()).isEqualTo(gmTaskId);

        assertThat(commentCount(pid, "approve")).isEqualTo(1);
        assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(1);
        List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(activeTasks).hasSize(1);
        assertThat(activeTasks.get(0).getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(activeTasks.get(0).getAssignee()).isEqualTo("9603");
        assertThat(activeTasks.get(0).getId()).isEqualTo(gmTaskId);
    }

    @Test
    void concurrentApproveWithDifferentKeysAllowsExactlyOneWinner() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        deployFlow(starter);
        String businessKey = BUSINESS_PREFIX + "DIFF-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, PROCESS_KEY, businessKey, null,
                "deptApprover", "9601", "gmApprover", "9603");
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        String deptTaskId = data(started).path("activeTaskIds").get(0).asString();

        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> approve(approver, deptTaskId, "并发同意A", "wc-diff-a"),
                () -> approve(approver, deptTaskId, "并发同意B", "wc-diff-b"));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        long okCount = responses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(okCount).isEqualTo(1);
        HttpResponse<String> winner = responses.stream()
                .filter(r -> r.statusCode() == 200).findFirst().orElseThrow();
        HttpResponse<String> loser = responses.stream()
                .filter(r -> r.statusCode() != 200).findFirst().orElseThrow();
        assertThat(loser.statusCode()).as(loser.body()).isEqualTo(409);
        assertThat(json(loser).path("code").asInt()).isEqualTo(40900);
        JsonNode winnerData = data(winner);
        assertThat(winnerData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(winnerData.path("processInstanceId").asString()).isEqualTo(pid);
        assertThat(winnerData.path("processEnded").asBoolean()).isFalse();

        assertThat(commentCount(pid, "approve")).isEqualTo(1);
        assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(1);
        List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(activeTasks).hasSize(1);
        assertThat(activeTasks.get(0).getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(activeTasks.get(0).getAssignee()).isEqualTo("9603");
    }

    @Test
    void concurrentApproveAndRejectOnSameTaskHasSingleConsistentOutcome() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        deployFlow(starter);
        String businessKey = BUSINESS_PREFIX + "RACE-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, PROCESS_KEY, businessKey, null,
                "deptApprover", "9601", "gmApprover", "9603");
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        String deptTaskId = data(started).path("activeTaskIds").get(0).asString();

        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> approve(approver, deptTaskId, "并发同意", "wc-race-approve"),
                () -> reject(approver, deptTaskId, "并发驳回", "wc-race-reject"));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);
        HttpResponse<String> approveResp = responses.get(0);
        HttpResponse<String> rejectResp = responses.get(1);

        long okCount = responses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(okCount).as("同意与驳回并发只能有一个成功: approve=%s reject=%s",
                approveResp.body(), rejectResp.body()).isEqualTo(1);
        if (approveResp.statusCode() == 200) {
            assertThat(rejectResp.statusCode()).as(rejectResp.body()).isEqualTo(409);
            assertThat(json(rejectResp).path("code").asInt()).isEqualTo(40900);
            assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isEqualTo(1);
            List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(pid).list();
            assertThat(activeTasks).hasSize(1);
            assertThat(activeTasks.get(0).getTaskDefinitionKey()).isEqualTo("gmApprove");
            assertThat(commentCount(pid, "approve")).isEqualTo(1);
            assertThat(commentCount(pid, "reject")).isZero();
            assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(1);
            assertThat(approvalRecordCount(businessKey, "REJECT")).isZero();
            assertThat(bindingStatus(businessKey)).isEqualTo("RUNNING");
        } else {
            assertThat(rejectResp.statusCode()).as(rejectResp.body()).isEqualTo(200);
            assertThat(approveResp.statusCode()).as(approveResp.body()).isEqualTo(409);
            assertThat(json(approveResp).path("code").asInt()).isEqualTo(40900);
            assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isZero();
            assertThat(taskService.createTaskQuery().processInstanceId(pid).count()).isZero();
            assertThat(commentCount(pid, "approve")).isZero();
            assertThat(commentCount(pid, "reject")).isEqualTo(1);
            assertThat(approvalRecordCount(businessKey, "APPROVE")).isZero();
            assertThat(approvalRecordCount(businessKey, "REJECT")).isEqualTo(1);
            assertThat(bindingStatus(businessKey)).isEqualTo("REJECTED");
        }
    }

    @Test
    void concurrentWithdrawAndApproveSerializeConsistently() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        deployFlow(starter);

        for (int round = 0; round < 3; round++) {
            String businessKey = BUSINESS_PREFIX + "WD-" + round + "-" + UUID.randomUUID();
            HttpResponse<String> started = start(starter, PROCESS_KEY, businessKey, null,
                    "deptApprover", "9601", "gmApprover", "9603");
            assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
            String pid = data(started).path("processInstanceId").asString();
            String deptTaskId = data(started).path("activeTaskIds").get(0).asString();

            String approveKey = "wc-wd-approve-" + round;
            String withdrawKey = "wc-wd-withdraw-" + round;
            List<Callable<HttpResponse<String>>> calls = List.of(
                    () -> withdraw(starter, pid, "并发撤回", withdrawKey),
                    () -> approve(approver, deptTaskId, "并发同意", approveKey));
            List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);
            HttpResponse<String> withdrawResp = responses.get(0);
            HttpResponse<String> approveResp = responses.get(1);

            assertThat(withdrawResp.statusCode()).as("round=%d withdraw=%s", round, withdrawResp.body())
                    .isIn(200, 409);
            assertThat(approveResp.statusCode()).as("round=%d approve=%s", round, approveResp.body())
                    .isIn(200, 409);
            boolean withdrawOk = withdrawResp.statusCode() == 200;
            boolean approveOk = approveResp.statusCode() == 200;
            assertThat(withdrawOk || approveOk)
                    .as("撤回与同意并发必须至少一个成功: withdraw=%s approve=%s",
                            withdrawResp.body(), approveResp.body())
                    .isTrue();
            if (!withdrawOk) {
                assertThat(json(withdrawResp).path("code").asInt()).isEqualTo(40900);
            }
            if (!approveOk) {
                assertThat(json(approveResp).path("code").asInt()).isEqualTo(40900);
            }

            long runtimeCount = runtimeService.createProcessInstanceQuery().processInstanceId(pid).count();
            long activeCount = taskService.createTaskQuery().processInstanceId(pid).count();
            assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(approveOk ? 1 : 0);
            assertThat(approvalRecordCount(businessKey, "WITHDRAW")).isEqualTo(withdrawOk ? 1 : 0);
            assertThat(commentCount(pid, "approve")).isEqualTo(approveOk ? 1 : 0);
            assertThat(commentCount(pid, "withdraw")).isEqualTo(withdrawOk ? 1 : 0);

            if (withdrawOk) {
                assertThat(runtimeCount).isZero();
                assertThat(activeCount).isZero();
                assertThat(bindingStatus(businessKey)).isEqualTo("WITHDRAWN");
            } else {
                // 撤回撞上正在提交的审批：审批已成功推进到总经理，流程仍运行且状态一致
                assertThat(approveOk).isTrue();
                assertThat(runtimeCount).isEqualTo(1);
                assertThat(activeCount).isEqualTo(1);
                Task active = taskService.createTaskQuery().processInstanceId(pid).singleResult();
                assertThat(active.getTaskDefinitionKey()).isEqualTo("gmApprove");
                assertThat(active.getAssignee()).isEqualTo("9603");
                assertThat(bindingStatus(businessKey)).isEqualTo("RUNNING");
            }
        }
    }

    @Test
    void concurrentStartSameBusinessKeyCreatesSingleRunningInstance() throws Exception {
        Session starter = login("it_wc_starter");
        deployFlow(starter);

        // 1) 不同幂等键并发启动同一业务单据：仅一个成功，其余 409，唯一实例
        String businessKeyA = BUSINESS_PREFIX + "START-A-" + UUID.randomUUID();
        List<Callable<HttpResponse<String>>> differentKeyCalls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String key = "wc-start-diff-" + i;
            differentKeyCalls.add(() -> start(starter, PROCESS_KEY, businessKeyA, key,
                    "deptApprover", "9601", "gmApprover", "9603"));
        }
        List<HttpResponse<String>> differentKeyResponses = ItConcurrencySupport.runAll(differentKeyCalls);
        long startedCount = differentKeyResponses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(startedCount).isEqualTo(1);
        HttpResponse<String> winner = differentKeyResponses.stream()
                .filter(r -> r.statusCode() == 200).findFirst().orElseThrow();
        assertThat(data(winner).path("idempotentReplay").asBoolean()).isFalse();
        JsonNode winnerData = data(winner);
        String pidA = winnerData.path("processInstanceId").asString();
        String deptTaskA = winnerData.path("activeTaskIds").get(0).asString();
        for (HttpResponse<String> response : differentKeyResponses) {
            if (response.statusCode() == 200) {
                continue;
            }
            assertThat(response.statusCode()).as(response.body()).isEqualTo(409);
            assertThat(json(response).path("code").asInt()).isEqualTo(40900);
            assertThat(json(response).path("message").asString()).isIn(
                    "操作正在处理中，请稍后重试",
                    "业务单据已存在运行中的流程实例: " + businessKeyA);
        }
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(businessKeyA).count())
                .isEqualTo(1);
        assertThat(bindingCount(businessKeyA)).isEqualTo(1);
        assertThat(variableSnapshotCount(businessKeyA, "deptApprover")).isEqualTo(1);

        // 场景 B 前把唯一实例撤回，避免其任务干扰后续计数
        HttpResponse<String> withdrawA = withdraw(starter, pidA, "清理场景A", "wc-start-withdraw-a");
        assertThat(withdrawA.statusCode()).as(withdrawA.body()).isEqualTo(200);
        assertThat(taskService.createTaskQuery().taskId(deptTaskA).count()).isZero();

        // 2) 同一幂等键并发启动同一业务单据：只启动一次，其余 409 或同结果重放
        String businessKeyB = BUSINESS_PREFIX + "START-B-" + UUID.randomUUID();
        List<Callable<HttpResponse<String>>> sameKeyCalls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            sameKeyCalls.add(() -> start(starter, PROCESS_KEY, businessKeyB, "wc-start-same",
                    "deptApprover", "9601", "gmApprover", "9603"));
        }
        List<HttpResponse<String>> sameKeyResponses = ItConcurrencySupport.runAll(sameKeyCalls);
        int executed = 0;
        String pidB = null;
        for (HttpResponse<String> response : sameKeyResponses) {
            assertThat(response.statusCode()).as(response.body()).isIn(200, 409);
            if (response.statusCode() == 409) {
                assertThat(json(response).path("code").asInt()).isEqualTo(40900);
                continue;
            }
            JsonNode body = data(response);
            if (body.path("idempotentReplay").asBoolean()) {
                assertThat(body.path("processInstanceId").asString()).isEqualTo(pidB);
            } else {
                executed++;
                pidB = body.path("processInstanceId").asString();
            }
        }
        assertThat(executed).isEqualTo(1);
        assertThat(pidB).isNotBlank();
        HttpResponse<String> retry = start(starter, PROCESS_KEY, businessKeyB, "wc-start-same",
                "deptApprover", "9601", "gmApprover", "9603");
        assertThat(retry.statusCode()).as(retry.body()).isEqualTo(200);
        assertThat(data(retry).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(retry).path("processInstanceId").asString()).isEqualTo(pidB);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(businessKeyB).count())
                .isEqualTo(1);
        assertThat(bindingCount(businessKeyB)).isEqualTo(1);
        assertThat(variableSnapshotCount(businessKeyB, "deptApprover")).isEqualTo(1);
    }

    @Test
    void parallelGatewayApprovalsFromTwoAssigneesBothSucceedAndAdvanceOnce() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        Session approver2 = login("it_wc_approver2");
        Session gm = login("it_wc_gm");
        HttpResponse<String> deployed = deploy(starter, PARALLEL_KEY, parallelBpmnXml());
        assertThat(deployed.statusCode()).as(deployed.body()).isEqualTo(200);

        String businessKey = BUSINESS_PREFIX + "PAR-" + UUID.randomUUID();
        HttpResponse<String> started = start(starter, PARALLEL_KEY, businessKey, null,
                "approverA", "9601", "approverB", "9602", "gmApprover", "9603");
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        assertThat(data(started).path("activeTaskIds").size()).isEqualTo(2);
        List<Task> tasks = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(tasks).hasSize(2);
        Task branchA = tasks.stream().filter(t -> "branchA".equals(t.getTaskDefinitionKey()))
                .findFirst().orElseThrow();
        Task branchB = tasks.stream().filter(t -> "branchB".equals(t.getTaskDefinitionKey()))
                .findFirst().orElseThrow();
        assertThat(branchA.getAssignee()).isEqualTo("9601");
        assertThat(branchB.getAssignee()).isEqualTo("9602");

        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> approve(approver, branchA.getId(), "并行A同意", "wc-par-a"),
                () -> approve(approver2, branchB.getId(), "并行B同意", "wc-par-b"));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);
        for (HttpResponse<String> response : responses) {
            assertThat(response.statusCode()).as("并行网关双分支应同时成功: %s", response.body()).isEqualTo(200);
            JsonNode body = data(response);
            assertThat(body.path("idempotentReplay").asBoolean()).isFalse();
            assertThat(body.path("processEnded").asBoolean()).isFalse();
            assertThat(body.path("processInstanceId").asString()).isEqualTo(pid);
        }

        assertThat(commentCount(pid, "approve")).isEqualTo(2);
        assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(2);
        List<Task> afterJoin = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(afterJoin).hasSize(1);
        Task gmTask = afterJoin.get(0);
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo("9603");
        assertThat(historyServiceTaskCount(pid, "gmApprove")).isEqualTo(1);

        HttpResponse<String> completed = approve(gm, gmTask.getId(), "总经理同意", "wc-par-gm");
        assertThat(completed.statusCode()).as(completed.body()).isEqualTo(200);
        assertThat(data(completed).path("processEnded").asBoolean()).isTrue();
        assertThat(data(completed).path("status").asString()).isEqualTo("COMPLETED");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isZero();
        assertThat(bindingStatus(businessKey)).isEqualTo("COMPLETED");
        assertThat(approvalRecordCount(businessKey, "APPROVE")).isEqualTo(3);
    }

    @Test
    void idempotencyKeysAreScopedByOperatorCommandAndTask() throws Exception {
        Session starter = login("it_wc_starter");
        Session approver = login("it_wc_approver");
        Session approver2 = login("it_wc_approver2");
        Session outsider = login("it_wc_outsider");
        deployFlow(starter);
        String businessKey = BUSINESS_PREFIX + "SCOPE-" + UUID.randomUUID();

        // 发起人用 wc-shared 启动成功
        HttpResponse<String> started = start(starter, PROCESS_KEY, businessKey, "wc-shared",
                "deptApprover", "9601", "gmApprover", "9603");
        assertThat(started.statusCode()).as(started.body()).isEqualTo(200);
        String pid = data(started).path("processInstanceId").asString();
        String deptTaskId = data(started).path("activeTaskIds").get(0).asString();

        // 其他有权限但不是办理人的用户，即使携带同一幂等键也不能拿到发起结果或执行审批
        HttpResponse<String> approver2Before = approve(approver2, deptTaskId, "越权尝试", "wc-shared");
        assertThat(approver2Before.statusCode()).isEqualTo(403);
        assertThat(json(approver2Before).path("code").asInt()).isEqualTo(40300);
        HttpResponse<String> starterApprove = approve(starter, deptTaskId, "发起人自批", "wc-shared");
        assertThat(starterApprove.statusCode()).isEqualTo(403);
        assertThat(json(starterApprove).path("code").asInt()).isEqualTo(40300);

        // 办理人复用同一字符串作为幂等键：按操作人+动作+任务隔离，不重放发起结果
        HttpResponse<String> approved = approve(approver, deptTaskId, "正常同意", "wc-shared");
        assertThat(approved.statusCode()).as(approved.body()).isEqualTo(200);
        JsonNode approvedData = data(approved);
        assertThat(approvedData.path("action").asString()).isEqualTo("APPROVE");
        assertThat(approvedData.path("taskId").asString()).isEqualTo(deptTaskId);
        assertThat(approvedData.path("processInstanceId").asString()).isEqualTo(pid);
        assertThat(approvedData.path("operatorId").asString()).isEqualTo("9601");
        assertThat(approvedData.path("idempotentReplay").asBoolean()).isFalse();

        // 相同幂等键在相同操作人+任务上重试：命中首次审批结果
        HttpResponse<String> replay = approve(approver, deptTaskId, "正常同意", "wc-shared");
        assertThat(replay.statusCode()).as(replay.body()).isEqualTo(200);
        assertThat(data(replay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(replay).path("taskId").asString()).isEqualTo(deptTaskId);

        // 其他用户携带已存在的幂等键重试：任务已流转，返回 409 且 data 为空，不会重放办理人的成功结果
        HttpResponse<String> approver2After = approve(approver2, deptTaskId, "越权重放", "wc-shared");
        assertThat(approver2After.statusCode()).as(approver2After.body()).isEqualTo(409);
        assertThat(json(approver2After).path("code").asInt()).isEqualTo(40900);
        assertThat(json(approver2After).path("data").isNull()).isTrue();

        // 相同操作人相同幂等键用于不同动作（驳回）：不能重放同意结果，已办理任务返回 409
        HttpResponse<String> rejectSameKey = reject(approver, deptTaskId, "跨动作驳回", "wc-shared");
        assertThat(rejectSameKey.statusCode()).as(rejectSameKey.body()).isEqualTo(409);
        assertThat(json(rejectSameKey).path("code").asInt()).isEqualTo(40900);
        assertThat(commentCount(pid, "approve")).isEqualTo(1);
        assertThat(commentCount(pid, "reject")).isZero();

        // 撤回幂等键同样按操作人隔离：仅发起人本人可撤回，其他用户同键被 403 拒绝
        HttpResponse<String> withdrawn = withdraw(starter, pid, "本人撤回", "wc-withdraw-scope");
        assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);
        assertThat(data(withdrawn).path("idempotentReplay").asBoolean()).isFalse();
        HttpResponse<String> outsiderWithdraw = withdraw(outsider, pid, "越权撤回", "wc-withdraw-scope");
        assertThat(outsiderWithdraw.statusCode()).isEqualTo(403);
        assertThat(json(outsiderWithdraw).path("code").asInt()).isEqualTo(40300);
        HttpResponse<String> starterReplay = withdraw(starter, pid, "本人撤回", "wc-withdraw-scope");
        assertThat(starterReplay.statusCode()).as(starterReplay.body()).isEqualTo(200);
        assertThat(data(starterReplay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(starterReplay).path("status").asString()).isEqualTo("WITHDRAWN");
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private int commentCount(String processInstanceId, String type) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_COMMENT WHERE PROC_INST_ID_ = ? AND TYPE_ = ?",
                Integer.class, processInstanceId, type);
    }

    private int approvalRecordCount(String businessKey, String action) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE business_key = ? AND action = ?",
                Integer.class, businessKey, action);
    }

    private String bindingStatus(String businessKey) {
        return jdbc.queryForObject(
                "SELECT process_status FROM wf_business_binding WHERE business_key = ?",
                String.class, businessKey);
    }

    private int bindingCount(String businessKey) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?",
                Integer.class, businessKey);
    }

    private int variableSnapshotCount(String businessKey, String variableKey) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_process_variable
                WHERE business_key = ? AND variable_key = ?
                """, Integer.class, businessKey, variableKey);
    }

    private int historyServiceTaskCount(String processInstanceId, String taskDefinitionKey) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM ACT_HI_TASKINST
                WHERE PROC_INST_ID_ = ? AND TASK_DEF_KEY_ = ?
                """, Integer.class, processInstanceId, taskDefinitionKey);
    }

    private HttpResponse<String> approve(Session session, String taskId, String comment, String idempotencyKey)
            throws Exception {
        return post(TASKS_PATH + "/" + taskId + "/approve", session.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", comment)), idempotencyKey);
    }

    private HttpResponse<String> reject(Session session, String taskId, String comment, String idempotencyKey)
            throws Exception {
        return post(TASKS_PATH + "/" + taskId + "/reject", session.accessToken(),
                jsonMapper.writeValueAsString(Map.of("comment", comment)), idempotencyKey);
    }

    private HttpResponse<String> withdraw(Session session, String processInstanceId, String reason,
            String idempotencyKey) throws Exception {
        return post(INSTANCES_PATH + "/" + processInstanceId + "/withdraw", session.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", reason)), idempotencyKey);
    }

    private HttpResponse<String> deployFlow(Session session) throws Exception {
        return deploy(session, PROCESS_KEY, bpmnXml());
    }

    private HttpResponse<String> deploy(Session session, String processKey, String xml) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of(
                "name", DEPLOYMENT_PREFIX + processKey + "-" + UUID.randomUUID(),
                "bpmnXml", xml));
        return post(DEFINITIONS_PATH + "/deploy", session.accessToken(), body, null);
    }

    private HttpResponse<String> start(Session session, String processKey, String businessKey,
            String idempotencyKey, String... pairs) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            variables.put(pairs[i], pairs[i + 1]);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processDefinitionKey", processKey);
        body.put("businessKey", businessKey);
        body.put("variables", variables);
        return post(INSTANCES_PATH, session.accessToken(),
                jsonMapper.writeValueAsString(body), idempotencyKey);
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT并发测试部门', 'IT_WC_DEPT_9600', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT并发流程管理员', 'IT_WC_ADMIN', 4, 0, 1, 0),
                (?, 'IT并发基础用户', 'IT_WC_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_wc_starter',   ?, 'IT并发发起人', ?, 1, 0),
                (?, 'it_wc_approver',  ?, 'IT并发审批人', ?, 1, 0),
                (?, 'it_wc_approver2', ?, 'IT并发复核人', ?, 1, 0),
                (?, 'it_wc_gm',        ?, 'IT并发总经理', ?, 1, 0),
                (?, 'it_wc_outsider',  ?, 'IT并发无关人', ?, 1, 0),
                (?, 'it_wc_basic',     ?, 'IT并发基础人', ?, 1, 0)
                """,
                USER_STARTER_ID, encodedPassword, DEPT_ID,
                USER_APPROVER_ID, encodedPassword, DEPT_ID,
                USER_APPROVER2_ID, encodedPassword, DEPT_ID,
                USER_GM_ID, encodedPassword, DEPT_ID,
                USER_OUTSIDER_ID, encodedPassword, DEPT_ID,
                USER_BASIC_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (9600, 0,    '并发测试目录', 'M', '/workflow-concurrency-test',           NULL,                         NULL,                             1, 1, 1, 0),
                (9601, 9600, '并发测试页',   'C', '/workflow-concurrency-test/execution', 'workflow/execution/index',   'workflow:execution:view',        1, 1, 1, 0),
                (9602, 9601, '查询流程定义', 'F', NULL, NULL, 'workflow:definition:list',       1, 1, 1, 0),
                (9603, 9601, '部署流程定义', 'F', NULL, NULL, 'workflow:definition:deploy',     2, 1, 1, 0),
                (9604, 9601, '启停流程定义', 'F', NULL, NULL, 'workflow:definition:update',     3, 1, 1, 0),
                (9605, 9601, '启动流程',     'F', NULL, NULL, 'workflow:instance:start',        4, 1, 1, 0),
                (9606, 9601, '撤回流程',     'F', NULL, NULL, 'workflow:instance:withdraw',     5, 1, 1, 0),
                (9607, 9601, '同意审批任务', 'F', NULL, NULL, 'workflow:task:approve',          6, 1, 1, 0),
                (9608, 9601, '驳回审批任务', 'F', NULL, NULL, 'workflow:task:reject',           7, 1, 1, 0),
                (9609, 9601, '催办审批任务', 'F', NULL, NULL, 'workflow:task:urge',             8, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """,
                USER_STARTER_ID, ROLE_ADMIN_ID,
                USER_APPROVER_ID, ROLE_ADMIN_ID,
                USER_APPROVER2_ID, ROLE_ADMIN_ID,
                USER_GM_ID, ROLE_ADMIN_ID,
                USER_OUTSIDER_ID, ROLE_ADMIN_ID,
                USER_BASIC_ID, ROLE_BASIC_ID);

        for (long menuId = 9600L; menuId <= 9609L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, 9600), (?, 9601)",
                ROLE_BASIC_ID, ROLE_BASIC_ID);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'WC-IT-%'");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE operator_id BETWEEN 9600 AND 9699 OR business_key LIKE 'WC-IT-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE initiator_id BETWEEN 9600 AND 9699 OR business_key LIKE 'WC-IT-%'
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9600 AND 9699 OR username LIKE 'it_wc_%' OR user_agent LIKE 'OA-WC-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9600 AND 9699 OR username LIKE 'it_wc_%' OR user_agent LIKE 'OA-WC-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9600 AND 9699");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
        Set<String> wfKeys = redis.keys("oa:wf:*");
        if (wfKeys != null && !wfKeys.isEmpty()) {
            redis.delete(wfKeys);
        }
    }

    private void assertNoResidue() {
        assertThat(repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").count()).isZero();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey(PROCESS_KEY).count()).isZero();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey(PARALLEL_KEY).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE ?",
                Integer.class, BUSINESS_PREFIX + "%")).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ LIKE ?",
                Integer.class, BUSINESS_PREFIX + "%")).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_TASK WHERE ASSIGNEE_ IN ('9600','9601','9602','9603','9604','9605')",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_COMMENT WHERE USER_ID_ IN ('9600','9601','9602','9603','9604','9605')",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_process_variable", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_approval_record", Integer.class)).isZero();
        Set<String> wfKeys = redis.keys("oa:wf:*");
        assertThat(wfKeys == null || wfKeys.isEmpty()).isTrue();
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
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

    private static String bpmnXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="%s" name="IT 并发审批流程" isExecutable="true">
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

    private static String parallelBpmnXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="%s" name="IT 并行网关审批流程" isExecutable="true">
                    <startEvent id="start" name="开始"/>
                    <sequenceFlow id="flowStart" sourceRef="start" targetRef="fork"/>
                    <parallelGateway id="fork" name="并行分支"/>
                    <sequenceFlow id="flowForkA" sourceRef="fork" targetRef="branchA"/>
                    <sequenceFlow id="flowForkB" sourceRef="fork" targetRef="branchB"/>
                    <userTask id="branchA" name="并行审批A" flowable:assignee="${approverA}"/>
                    <userTask id="branchB" name="并行审批B" flowable:assignee="${approverB}"/>
                    <sequenceFlow id="flowAToJoin" sourceRef="branchA" targetRef="join"/>
                    <sequenceFlow id="flowBToJoin" sourceRef="branchB" targetRef="join"/>
                    <parallelGateway id="join" name="并行汇聚"/>
                    <sequenceFlow id="flowJoinToGm" sourceRef="join" targetRef="gmApprove"/>
                    <userTask id="gmApprove" name="总经理审批" flowable:assignee="${gmApprover}"/>
                    <sequenceFlow id="flowEnd" sourceRef="gmApprove" targetRef="end"/>
                    <endEvent id="end" name="结束"/>
                  </process>
                </definitions>
                """.formatted(PARALLEL_KEY);
    }

    private record Session(String accessToken, String refreshToken) {
    }
}