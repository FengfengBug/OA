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
 * 工作流业务绑定、流程变量快照与审批记录真实 HTTP 集成测试（Task4.5，默认不随单元测试执行）。
 *
 * <p>覆盖：启动写入业务绑定 + 流程变量快照 + START 审批记录；标准/业务变量类型保真；businessType 回退与校验；
 * 同意/驳回/转办/加签/委派/催办/抄送/撤回与驳回回退节点的审批记录字段、默认文案与绑定状态流转；
 * 失败命令与幂等重放不重复写记录；已办查询由 {@code biz_approval_record} 驱动且排除非审批动作；
 * 同一业务标识多次发起的绑定历史与最新绑定查询；业务绑定查询权限/404/参数校验/操作日志与 OpenAPI v0.14.0。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowTrackingHttpIT {

    private static final long DEPT_ID = 9800L;
    private static final long ROLE_ADMIN_ID = 9800L;
    private static final long ROLE_BASIC_ID = 9801L;
    private static final long USER_STARTER_ID = 9800L;
    private static final long USER_APPROVER_ID = 9801L;
    private static final long USER_APPROVER2_ID = 9802L;
    private static final long USER_GM_ID = 9803L;
    private static final long USER_OUTSIDER_ID = 9804L;
    private static final long USER_BASIC_ID = 9805L;
    private static final long USER_DISABLED_ID = 9806L;
    private static final String DEFAULT_UA = "OA-WT-IT/1.0";
    private static final String PROCESS_KEY = "oaWfItTrackFlow";
    private static final String PROCESS_NAME = "IT 追踪流程";
    private static final String DEPLOYMENT_PREFIX = "OA-WT-IT-";
    private static final String INSTANCES_PATH = "/api/v1/workflow/instances";
    private static final String TASKS_PATH = "/api/v1/workflow/tasks";
    private static final String DEFINITIONS_PATH = "/api/v1/workflow/definitions";
    private static final String DONE_PATH = TASKS_PATH + "/done";
    private static final String BINDINGS_PATH = "/api/v1/workflow/business-bindings";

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
        rawPassword = "WtIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void startPersistsBindingVariableSnapshotAndStartRecord() throws Exception {
        Session starter = login("it_wt_starter");
        Session basic = login("it_wt_basic");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();

        // 1. 显式 businessType、formKey 与多类型业务变量
        String bk1 = "WT-START-1-" + suffix;
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("days", 3);
        variables.put("amount", 6000.5);
        variables.put("urgent", true);
        variables.put("reason", "年假");
        Started p1 = start(starter, bk1, "leaveForm", "leave", variables, null);
        assertThat(p1.taskId()).isNotBlank();

        HttpResponse<String> bindingResponse = get(BINDINGS_PATH + "/" + enc(bk1), starter.accessToken(), null);
        assertThat(bindingResponse.statusCode()).isEqualTo(200);
        JsonNode binding = data(bindingResponse);
        assertThat(binding.path("id").asLong()).isPositive();
        assertThat(binding.path("businessKey").asString()).isEqualTo(bk1);
        assertThat(binding.path("businessType").asString()).isEqualTo("leave");
        assertThat(binding.path("formKey").asString()).isEqualTo("leaveForm");
        assertThat(binding.path("processDefinitionKey").asString()).isEqualTo(PROCESS_KEY);
        assertThat(binding.path("processDefinitionId").asString()).isEqualTo(p1.processDefinitionId());
        assertThat(binding.path("processInstanceId").asString()).isEqualTo(p1.processInstanceId());
        assertThat(binding.path("processStatus").asString()).isEqualTo("RUNNING");
        assertThat(binding.path("finished").asBoolean()).isFalse();
        assertThat(binding.path("initiatorId").asString()).isEqualTo("9800");
        assertThat(binding.path("initiatorName").asString()).isEqualTo("IT追踪发起人");
        assertThat(binding.path("initiatorDeptId").asString()).isEqualTo("9800");
        assertThat(binding.path("startedAt").asString()).isNotBlank();
        assertThat(binding.path("finishedAt").isNull()).isTrue();

        JsonNode vars = binding.path("variables");
        assertThat(vars.path("days").isNumber()).isTrue();
        assertThat(vars.path("days").asInt()).isEqualTo(3);
        assertThat(vars.path("amount").isNumber()).isTrue();
        assertThat(vars.path("amount").asDouble()).isEqualTo(6000.5);
        assertThat(vars.path("urgent").isBoolean()).isTrue();
        assertThat(vars.path("urgent").asBoolean()).isTrue();
        assertThat(vars.path("reason").asString()).isEqualTo("年假");
        assertThat(vars.path("deptApprover").asString()).isEqualTo("9801");
        assertThat(vars.path("gmApprover").asString()).isEqualTo("9803");
        assertThat(vars.path("initiatorUserId").asString()).isEqualTo("9800");
        assertThat(vars.path("initiatorName").asString()).isEqualTo("IT追踪发起人");
        assertThat(vars.path("initiatorDeptId").asLong()).isEqualTo(9800L);
        assertThat(vars.path("initiatorRoles").asString()).contains("IT_WT_ADMIN");
        assertThat(vars.path("businessKey").asString()).isEqualTo(bk1);
        assertThat(vars.path("formKey").asString()).isEqualTo("leaveForm");

        // 数据库落库：绑定、变量快照（6 业务 + 6 标准 = 12 行）、START 记录
        Map<String, Object> bindingRow = jdbc.queryForMap("""
                SELECT id, business_key, business_type, form_key, process_definition_key, process_instance_id,
                       process_status, initiator_id, initiator_name, initiator_dept_id, finished_at
                FROM wf_business_binding WHERE business_key = ?
                """, bk1);
        assertThat(bindingRow.get("business_type")).isEqualTo("leave");
        assertThat(bindingRow.get("form_key")).isEqualTo("leaveForm");
        assertThat(bindingRow.get("process_definition_key")).isEqualTo(PROCESS_KEY);
        assertThat(bindingRow.get("process_instance_id")).isEqualTo(p1.processInstanceId());
        assertThat(bindingRow.get("process_status")).isEqualTo("RUNNING");
        assertThat(longOf(bindingRow, "initiator_id")).isEqualTo(9800L);
        assertThat(bindingRow.get("initiator_name")).isEqualTo("IT追踪发起人");
        assertThat(longOf(bindingRow, "initiator_dept_id")).isEqualTo(9800L);
        assertThat(bindingRow.get("finished_at")).isNull();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE process_instance_id = ?",
                Integer.class, p1.processInstanceId())).isEqualTo(12);
        assertThat(variableRow(p1.processInstanceId(), "days"))
                .containsEntry("variable_type", "NUMBER").containsEntry("value_text", "3");
        assertThat(variableRow(p1.processInstanceId(), "amount"))
                .containsEntry("variable_type", "NUMBER").containsEntry("value_text", "6000.5");
        assertThat(variableRow(p1.processInstanceId(), "urgent"))
                .containsEntry("variable_type", "BOOLEAN").containsEntry("value_text", "true");
        assertThat(variableRow(p1.processInstanceId(), "reason"))
                .containsEntry("variable_type", "STRING").containsEntry("value_text", "年假");
        assertThat(variableRow(p1.processInstanceId(), "initiatorUserId"))
                .containsEntry("variable_type", "STRING").containsEntry("value_text", "9800");
        assertThat(variableRow(p1.processInstanceId(), "businessKey"))
                .containsEntry("variable_type", "STRING").containsEntry("value_text", bk1);

        Map<String, Object> startRecord = jdbc.queryForMap("""
                SELECT process_instance_id, process_definition_key, business_key, task_id, action, result_status,
                       operator_id, target_user_id, comment_id, comment_text
                FROM biz_approval_record WHERE process_instance_id = ? ORDER BY id LIMIT 1
                """, p1.processInstanceId());
        assertThat(startRecord.get("action")).isEqualTo("START");
        assertThat(startRecord.get("result_status")).isEqualTo("RUNNING");
        assertThat(startRecord.get("process_definition_key")).isEqualTo(PROCESS_KEY);
        assertThat(startRecord.get("business_key")).isEqualTo(bk1);
        assertThat(startRecord.get("task_id")).isNull();
        assertThat(longOf(startRecord, "operator_id")).isEqualTo(9800L);
        assertThat(startRecord.get("target_user_id")).isNull();
        assertThat(startRecord.get("comment_id")).isNull();
        assertThat(startRecord.get("comment_text")).isNull();

        // 2. 未传 businessType 与 formKey：businessType 回退流程定义 key；仅标准变量
        String bk2 = "WT-START-2-" + suffix;
        Started p2 = start(starter, bk2, null, null, Map.of(), null);
        JsonNode binding2 = data(get(BINDINGS_PATH + "/" + enc(bk2), starter.accessToken(), null));
        assertThat(binding2.path("businessType").asString()).isEqualTo(PROCESS_KEY);
        assertThat(binding2.path("formKey").isNull()).isTrue();
        assertThat(binding2.path("variables").has("formKey")).isFalse();
        assertThat(binding2.path("variables").path("initiatorUserId").asString()).isEqualTo("9800");
        assertThat(binding2.path("variables").path("businessKey").asString()).isEqualTo(bk2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE process_instance_id = ?",
                Integer.class, p2.processInstanceId())).isEqualTo(7);

        // 3. businessType 超长：400/40001，不产生绑定
        String bkTooLong = "WT-START-3-" + suffix;
        Map<String, Object> badBody = new LinkedHashMap<>();
        badBody.put("processDefinitionKey", PROCESS_KEY);
        badBody.put("businessKey", bkTooLong);
        badBody.put("businessType", "b".repeat(65));
        badBody.put("variables", Map.of("deptApprover", "9801", "gmApprover", "9803"));
        HttpResponse<String> bad = post(INSTANCES_PATH, starter.accessToken(),
                jsonMapper.writeValueAsString(badBody), null);
        assertThat(bad.statusCode()).isEqualTo(400);
        assertThat(json(bad).path("code").asInt()).isEqualTo(40001);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, bkTooLong)).isZero();

        // 4. 无权限查询绑定：403/40300，未认证 401/40100
        assertThat(get(BINDINGS_PATH + "/" + enc(bk1), basic.accessToken(), null).statusCode()).isEqualTo(403);
        HttpResponse<String> anonymous = request("GET", BINDINGS_PATH + "/" + enc(bk1), null, null, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    void commandsPersistApprovalRecordsAndUpdateBindingStatus() throws Exception {
        Session starter = login("it_wt_starter");
        Session approver = login("it_wt_approver");
        Session approver2 = login("it_wt_approver2");
        Session gm = login("it_wt_gm");
        Session outsider = login("it_wt_outsider");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();

        // P1 正常完成：部门同意 -> 总经理同意；幂等重放不重复写记录
        String bk1 = "WT-CMD-1-" + suffix;
        Started p1 = start(starter, bk1, "leaveForm", "leave", Map.of(), null);
        HttpResponse<String> deptApprove = post(TASKS_PATH + "/" + p1.taskId() + "/approve",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "部门同意")), "wt-p1-dept");
        assertThat(deptApprove.statusCode()).isEqualTo(200);
        assertThat(data(deptApprove).path("status").asString()).isEqualTo("APPROVED");
        HttpResponse<String> deptReplay = post(TASKS_PATH + "/" + p1.taskId() + "/approve",
                approver.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "部门同意")), "wt-p1-dept");
        assertThat(deptReplay.statusCode()).isEqualTo(200);
        assertThat(data(deptReplay).path("idempotentReplay").asBoolean()).isTrue();
        String gmTask1 = activeTaskId(p1.processInstanceId(), "gmApprove");
        HttpResponse<String> gmApprove = approve(gm, gmTask1, "总经理同意", null);
        assertThat(gmApprove.statusCode()).isEqualTo(200);
        assertThat(data(gmApprove).path("status").asString()).isEqualTo("COMPLETED");

        assertThat(recordsOf(p1.processInstanceId())).extracting(row -> row.get("action"))
                .containsExactly("START", "APPROVE", "APPROVE");
        Map<String, Object> deptRecord = jdbc.queryForMap("""
                SELECT task_id, task_name, task_definition_key, action, result_status, operator_id,
                       target_user_id, target_node, comment_id, comment_text
                FROM biz_approval_record WHERE task_id = ? AND action = 'APPROVE'
                """, p1.taskId());
        assertThat(deptRecord.get("task_name")).isEqualTo("部门审批");
        assertThat(deptRecord.get("task_definition_key")).isEqualTo("deptApprove");
        assertThat(deptRecord.get("result_status")).isEqualTo("APPROVED");
        assertThat(longOf(deptRecord, "operator_id")).isEqualTo(9801L);
        assertThat(deptRecord.get("target_user_id")).isNull();
        assertThat(deptRecord.get("target_node")).isNull();
        assertThat(deptRecord.get("comment_id")).isNotNull();
        assertThat(deptRecord.get("comment_text")).isEqualTo("部门同意");
        Map<String, Object> gmRecord = jdbc.queryForMap("""
                SELECT task_name, result_status, operator_id, comment_id, comment_text
                FROM biz_approval_record WHERE task_id = ? AND action = 'APPROVE'
                """, gmTask1);
        assertThat(gmRecord.get("task_name")).isEqualTo("总经理审批");
        assertThat(gmRecord.get("result_status")).isEqualTo("COMPLETED");
        assertThat(longOf(gmRecord, "operator_id")).isEqualTo(9803L);
        assertThat(gmRecord.get("comment_id")).isNotNull();
        assertThat(gmRecord.get("comment_text")).isEqualTo("总经理同意");
        JsonNode binding1 = data(get(BINDINGS_PATH + "/" + enc(bk1), starter.accessToken(), null));
        assertThat(binding1.path("processStatus").asString()).isEqualTo("COMPLETED");
        assertThat(binding1.path("finished").asBoolean()).isTrue();
        assertThat(binding1.path("finishedAt").asString()).isNotBlank();
        assertThat(jdbc.queryForObject(
                "SELECT finished_at FROM wf_business_binding WHERE business_key = ?", Object.class, bk1)).isNotNull();

        // P2 驳回终止（无意见）：默认文案“驳回”，绑定 REJECTED 且写 finished_at
        String bk2 = "WT-CMD-2-" + suffix;
        Started p2 = start(starter, bk2, null, null, Map.of(), null);
        assertThat(post(TASKS_PATH + "/" + p2.taskId() + "/reject", approver.accessToken(), null, null)
                .statusCode()).isEqualTo(200);
        Map<String, Object> rejectRecord = jdbc.queryForMap("""
                SELECT action, result_status, operator_id, target_user_id, target_node, comment_id, comment_text
                FROM biz_approval_record WHERE task_id = ? AND action = 'REJECT'
                """, p2.taskId());
        assertThat(rejectRecord.get("result_status")).isEqualTo("REJECTED");
        assertThat(longOf(rejectRecord, "operator_id")).isEqualTo(9801L);
        assertThat(rejectRecord.get("target_user_id")).isNull();
        assertThat(rejectRecord.get("target_node")).isNull();
        assertThat(rejectRecord.get("comment_id")).isNotNull();
        assertThat(rejectRecord.get("comment_text")).isEqualTo("驳回");
        JsonNode binding2 = data(get(BINDINGS_PATH + "/" + enc(bk2), starter.accessToken(), null));
        assertThat(binding2.path("processStatus").asString()).isEqualTo("REJECTED");
        assertThat(binding2.path("finished").asBoolean()).isTrue();
        assertThat(binding2.path("finishedAt").asString()).isNotBlank();

        // P3 转办 -> 加签 -> 加签人同意 -> 办理人同意 -> 催办 -> 抄送（自然幂等） -> 撤回
        String bk3 = "WT-CMD-3-" + suffix;
        Started p3 = start(starter, bk3, null, "leave", Map.of(), null);
        assertThat(post(TASKS_PATH + "/" + p3.taskId() + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID, "comment", "出差代办")),
                null).statusCode()).isEqualTo(200);
        assertThat(post(TASKS_PATH + "/" + p3.taskId() + "/add-sign", approver2.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_GM_ID), "comment", "请复核")),
                null).statusCode()).isEqualTo(200);
        assertThat(approve(gm, p3.taskId(), "复核通过", null).statusCode()).isEqualTo(200);
        assertThat(approve(approver2, p3.taskId(), "复核完成", null).statusCode()).isEqualTo(200);
        String gmTask3 = activeTaskId(p3.processInstanceId(), "gmApprove");
        assertThat(post(TASKS_PATH + "/" + gmTask3 + "/urge", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("message", "请尽快")), null).statusCode()).isEqualTo(200);
        assertThat(post(INSTANCES_PATH + "/" + p3.processInstanceId() + "/cc", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID, USER_GM_ID),
                        "comment", "请知悉")), null).statusCode()).isEqualTo(200);
        // 重复抄送：自然幂等，不新增 CC 记录
        assertThat(post(INSTANCES_PATH + "/" + p3.processInstanceId() + "/cc", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_APPROVER2_ID, USER_GM_ID),
                        "comment", "再次知悉")), null).statusCode()).isEqualTo(200);
        // 部分新增接收人：仅 9804 新增 CC 记录
        assertThat(post(INSTANCES_PATH + "/" + p3.processInstanceId() + "/cc", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_GM_ID, USER_OUTSIDER_ID),
                        "comment", "补充知悉")), null).statusCode()).isEqualTo(200);
        assertThat(post(INSTANCES_PATH + "/" + p3.processInstanceId() + "/withdraw", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", "不需要了")), null).statusCode()).isEqualTo(200);

        List<Map<String, Object>> records3 = recordsOf(p3.processInstanceId());
        assertThat(records3).extracting(row -> row.get("action")).containsExactly(
                "START", "TRANSFER", "ADD_SIGN", "APPROVE", "APPROVE",
                "URGE", "CC", "CC", "CC", "WITHDRAW");
        assertThat(records3).extracting(row -> row.get("result_status")).containsExactly(
                "RUNNING", "TRANSFERRED", "SIGN_PENDING", "SIGN_PENDING", "APPROVED",
                "URGED", "CC", "CC", "CC", "WITHDRAWN");
        assertThat(records3).extracting(row -> ((Number) row.get("operator_id")).longValue()).containsExactly(
                9800L, 9801L, 9802L, 9803L, 9802L, 9800L, 9801L, 9801L, 9801L, 9800L);
        assertThat(longOf(records3.get(1), "target_user_id")).isEqualTo(9802L);
        assertThat(records3.get(1).get("task_name")).isEqualTo("部门审批");
        assertThat(records3.get(1).get("comment_text")).isEqualTo("出差代办");
        assertThat(records3.get(1).get("comment_id")).isNotNull();
        assertThat(longOf(records3.get(2), "target_user_id")).isEqualTo(9803L);
        assertThat(records3.get(2).get("comment_text")).isEqualTo("请复核");
        assertThat(records3.get(3).get("comment_text")).isEqualTo("复核通过");
        assertThat(records3.get(4).get("comment_text")).isEqualTo("复核完成");
        assertThat(records3.get(5).get("comment_text")).isEqualTo("请尽快");
        assertThat(longOf(records3.get(6), "target_user_id")).isEqualTo(9802L);
        assertThat(records3.get(6).get("comment_text")).isEqualTo("请知悉");
        assertThat(longOf(records3.get(7), "target_user_id")).isEqualTo(9803L);
        assertThat(records3.get(7).get("comment_text")).isEqualTo("请知悉");
        assertThat(longOf(records3.get(8), "target_user_id")).isEqualTo(9804L);
        assertThat(records3.get(8).get("comment_text")).isEqualTo("补充知悉");
        assertThat(records3.get(9).get("task_id")).isEqualTo(gmTask3);
        assertThat(records3.get(9).get("task_name")).isEqualTo("总经理审批");
        assertThat(records3.get(9).get("comment_text")).isEqualTo("不需要了");
        assertThat(records3.get(9).get("comment_id")).isNotNull();
        JsonNode binding3 = data(get(BINDINGS_PATH + "/" + enc(bk3), starter.accessToken(), null));
        assertThat(binding3.path("processStatus").asString()).isEqualTo("WITHDRAWN");
        assertThat(binding3.path("finished").asBoolean()).isTrue();
        assertThat(binding3.path("finishedAt").asString()).isNotBlank();

        // P4 委派 -> 被委派人退回 -> 办理人同意 -> 总经理驳回回退到部门节点（流程仍运行）
        String bk4 = "WT-CMD-4-" + suffix;
        Started p4 = start(starter, bk4, null, "leave", Map.of(), null);
        assertThat(post(TASKS_PATH + "/" + p4.taskId() + "/delegate", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID, "comment", "请协助审核")),
                null).statusCode()).isEqualTo(200);
        assertThat(approve(approver2, p4.taskId(), "已核实", null).statusCode()).isEqualTo(200);
        assertThat(approve(approver, p4.taskId(), "委派确认", null).statusCode()).isEqualTo(200);
        String gmTask4 = activeTaskId(p4.processInstanceId(), "gmApprove");
        assertThat(post(TASKS_PATH + "/" + gmTask4 + "/reject", gm.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetNode", "deptApprove", "comment", "材料不足")),
                null).statusCode()).isEqualTo(200);
        List<Map<String, Object>> records4 = recordsOf(p4.processInstanceId());
        assertThat(records4).extracting(row -> row.get("action")).containsExactly(
                "START", "DELEGATE", "APPROVE", "APPROVE", "REJECT");
        assertThat(longOf(records4.get(1), "target_user_id")).isEqualTo(9802L);
        assertThat(records4.get(1).get("comment_text")).isEqualTo("请协助审核");
        assertThat(records4.get(2).get("result_status")).isEqualTo("DELEGATE_RESOLVED");
        assertThat(longOf(records4.get(2), "operator_id")).isEqualTo(9802L);
        assertThat(records4.get(2).get("comment_text")).isEqualTo("已核实");
        assertThat(records4.get(3).get("result_status")).isEqualTo("APPROVED");
        assertThat(longOf(records4.get(3), "operator_id")).isEqualTo(9801L);
        assertThat(records4.get(4).get("result_status")).isEqualTo("REJECTED_TO_NODE");
        assertThat(records4.get(4).get("target_node")).isEqualTo("deptApprove");
        assertThat(records4.get(4).get("comment_text")).isEqualTo("材料不足");
        JsonNode binding4 = data(get(BINDINGS_PATH + "/" + enc(bk4), starter.accessToken(), null));
        assertThat(binding4.path("processStatus").asString()).isEqualTo("RUNNING");
        assertThat(binding4.path("finished").asBoolean()).isFalse();
        assertThat(binding4.path("finishedAt").isNull()).isTrue();

        // P5 失败命令不写审批记录：无关人同意驳回回退后的部门任务 -> 403
        String deptTask4 = activeTaskId(p4.processInstanceId(), "deptApprove");
        int beforeFail = recordsOf(p4.processInstanceId()).size();
        assertThat(approve(outsider, deptTask4, "越权同意", null).statusCode()).isEqualTo(403);
        assertThat(recordsOf(p4.processInstanceId())).hasSize(beforeFail);
    }

    @Test
    void doneQueryIsBackedByApprovalRecordTableAndExcludesNonApprovalActions() throws Exception {
        Session starter = login("it_wt_starter");
        Session approver = login("it_wt_approver");
        Session approver2 = login("it_wt_approver2");
        Session gm = login("it_wt_gm");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();
        String bk = "WT-DONE-1-" + suffix;
        Started started = start(starter, bk, "leaveForm", "leave", Map.of("days", 2), null);

        // 9801 转办给 9802（TRANSFER）+ 抄送（CC）：都不是已办动作
        assertThat(post(TASKS_PATH + "/" + started.taskId() + "/transfer", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("targetUser", USER_APPROVER2_ID, "comment", "转办处理")),
                null).statusCode()).isEqualTo(200);
        assertThat(post(INSTANCES_PATH + "/" + started.processInstanceId() + "/cc", approver.accessToken(),
                jsonMapper.writeValueAsString(Map.of("users", List.of(USER_GM_ID), "comment", "请知悉")),
                null).statusCode()).isEqualTo(200);

        assertThat(data(get(DONE_PATH, approver.accessToken(), null)).path("total").asLong()).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_approval_record
                WHERE operator_id = 9801 AND action IN ('APPROVE', 'REJECT')
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE operator_id = 9801",
                Integer.class)).isEqualTo(2);

        // 9802 同意（APPROVE，运行中）：9802 已办 1 条；9803 无已办
        assertThat(approve(approver2, started.taskId(), "转办同意", null).statusCode()).isEqualTo(200);
        assertThat(data(get(DONE_PATH, gm.accessToken(), null)).path("total").asLong()).isZero();
        JsonNode done9802 = data(get(DONE_PATH, approver2.accessToken(), null));
        assertThat(done9802.path("total").asLong()).isEqualTo(1);
        JsonNode row = done9802.path("records").get(0);
        assertThat(row.path("action").asString()).isEqualTo("APPROVE");
        assertThat(row.path("comment").asString()).isEqualTo("转办同意");
        assertThat(row.path("taskName").asString()).isEqualTo("部门审批");
        assertThat(row.path("processStatus").asString()).isEqualTo("RUNNING");
        assertThat(row.path("processFinished").asBoolean()).isFalse();
        assertThat(row.path("commentId").asString()).isNotBlank();
        assertThat(row.path("operatedAt").asString()).isNotBlank();
        String commentId = row.path("commentId").asString();
        // commentId 来自 Flowable 评论 ID
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ACT_HI_COMMENT WHERE ID_ = ?",
                Integer.class, commentId)).isEqualTo(1);

        // 9803 终审：流程完成；9802 已办的流程状态随历史流程更新为 COMPLETED
        String gmTask = activeTaskId(started.processInstanceId(), "gmApprove");
        assertThat(approve(gm, gmTask, "终审同意", null).statusCode()).isEqualTo(200);
        JsonNode done9802After = data(get(DONE_PATH, approver2.accessToken(), null));
        assertThat(done9802After.path("total").asLong()).isEqualTo(1);
        assertThat(done9802After.path("records").get(0).path("processStatus").asString()).isEqualTo("COMPLETED");
        assertThat(done9802After.path("records").get(0).path("processFinished").asBoolean()).isTrue();
        JsonNode done9803 = data(get(DONE_PATH, gm.accessToken(), null));
        assertThat(done9803.path("total").asLong()).isEqualTo(1);
        assertThat(done9803.path("records").get(0).path("comment").asString()).isEqualTo("终审同意");
        assertThat(done9803.path("records").get(0).path("processStatus").asString()).isEqualTo("COMPLETED");

        // 已办总数与审批记录表 SQL 统计一致
        assertThat(data(get(DONE_PATH, approver2.accessToken(), null)).path("total").asLong())
                .isEqualTo(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM biz_approval_record
                        WHERE operator_id = 9802 AND action IN ('APPROVE', 'REJECT')
                        """, Long.class));
        assertThat(data(get(DONE_PATH, approver.accessToken(), null)).path("total").asLong())
                .isEqualTo(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM biz_approval_record
                        WHERE operator_id = 9801 AND action IN ('APPROVE', 'REJECT')
                        """, Long.class));
    }

    @Test
    void bindingQueryHandlesLatestAttemptHistoryErrorsPermissionsAndOpenApi() throws Exception {
        Session starter = login("it_wt_starter");
        Session basic = login("it_wt_basic");
        Session approver = login("it_wt_approver");
        assertThat(deployFlow(starter).statusCode()).isEqualTo(200);
        String suffix = UUID.randomUUID().toString();

        // 同一 businessKey 两次发起：默认返回最新一次，可指定 processInstanceId 查历史
        String bk = "WT-HIST-1-" + suffix;
        Started first = start(starter, bk, "leaveForm", "leave", Map.of(), null);
        assertThat(post(INSTANCES_PATH + "/" + first.processInstanceId() + "/withdraw", starter.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", "第一次撤回")), null).statusCode()).isEqualTo(200);
        Started second = start(starter, bk, "leaveForm", "leave", Map.of(), null);

        JsonNode latest = data(get(BINDINGS_PATH + "/" + enc(bk), starter.accessToken(), null));
        assertThat(latest.path("processInstanceId").asString()).isEqualTo(second.processInstanceId());
        assertThat(latest.path("processStatus").asString()).isEqualTo("RUNNING");
        assertThat(latest.path("finished").asBoolean()).isFalse();

        JsonNode history = data(get(BINDINGS_PATH + "/" + enc(bk), starter.accessToken(),
                "processInstanceId=" + enc(first.processInstanceId())));
        assertThat(history.path("processInstanceId").asString()).isEqualTo(first.processInstanceId());
        assertThat(history.path("processStatus").asString()).isEqualTo("WITHDRAWN");
        assertThat(history.path("finished").asBoolean()).isTrue();
        assertThat(history.path("finishedAt").asString()).isNotBlank();
        assertThat(history.path("businessKey").asString()).isEqualTo(bk);
        assertThat(history.path("variables").path("businessKey").asString()).isEqualTo(bk);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, bk)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE business_key = ?", Integer.class, bk))
                .isEqualTo(16); // 两次发起各 8 个变量（2 业务 + 6 标准）

        // 404：业务标识不存在；指定流程实例不匹配
        String missingKey = "WT-NO-SUCH-" + suffix;
        HttpResponse<String> missing = get(BINDINGS_PATH + "/" + enc(missingKey), starter.accessToken(), null);
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missing).path("message").asString()).isEqualTo("业务绑定不存在: " + missingKey);

        HttpResponse<String> mismatch = get(BINDINGS_PATH + "/" + enc(bk), starter.accessToken(),
                "processInstanceId=no-such-pid");
        assertThat(mismatch.statusCode()).isEqualTo(404);
        assertThat(json(mismatch).path("message").asString())
                .isEqualTo("业务绑定不存在: " + bk + " / no-such-pid");

        // 400/40001：businessKey 超长、processInstanceId 超长
        HttpResponse<String> longKey = get(BINDINGS_PATH + "/" + "k".repeat(129), starter.accessToken(), null);
        assertThat(longKey.statusCode()).isEqualTo(400);
        assertThat(json(longKey).path("code").asInt()).isEqualTo(40001);
        HttpResponse<String> longPid = get(BINDINGS_PATH + "/" + enc(bk), starter.accessToken(),
                "processInstanceId=" + "p".repeat(129));
        assertThat(longPid.statusCode()).isEqualTo(400);
        assertThat(json(longPid).path("code").asInt()).isEqualTo(40001);

        // 权限：基础用户无 workflow:binding:query -> 403/40300；未认证 401/40100；有权限的其他用户可查（权限控制）
        HttpResponse<String> forbidden = get(BINDINGS_PATH + "/" + enc(bk), basic.accessToken(), null);
        assertThat(forbidden.statusCode()).isEqualTo(403);
        assertThat(json(forbidden).path("code").asInt()).isEqualTo(40300);
        HttpResponse<String> anonymous = request("GET", BINDINGS_PATH + "/" + enc(bk), null, null, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).path("code").asInt()).isEqualTo(40100);
        assertThat(get(BINDINGS_PATH + "/" + enc(bk), approver.accessToken(), null).statusCode()).isEqualTo(200);

        // 只读查询不写操作日志
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE request_uri LIKE ?",
                Integer.class, BINDINGS_PATH + "/%")).isZero();

        // OpenAPI 版本与新路径
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.14.0");
        assertThat(body.path("paths").has(BINDINGS_PATH + "/{businessKey}")).isTrue();
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private static long longOf(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).longValue();
    }

    private Map<String, Object> variableRow(String pid, String key) {
        return jdbc.queryForMap("""
                SELECT variable_type, value_text FROM wf_process_variable
                WHERE process_instance_id = ? AND variable_key = ?
                """, pid, key);
    }

    private List<Map<String, Object>> recordsOf(String processInstanceId) {
        return jdbc.queryForList("""
                SELECT * FROM biz_approval_record WHERE process_instance_id = ? ORDER BY id
                """, processInstanceId);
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
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_process_variable", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_approval_record", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 9800 AND 9899", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 9800 AND 9899", Integer.class))
                .isZero();
        Set<String> wfKeys = redis.keys("oa:wf:*");
        assertThat(wfKeys == null || wfKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT追踪部门', 'IT_WT_DEPT_9800', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT追踪管理员', 'IT_WT_ADMIN', 4, 0, 1, 0),
                (?, 'IT追踪基础用户', 'IT_WT_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_wt_starter',   ?, 'IT追踪发起人', ?, 1, 0),
                (?, 'it_wt_approver',  ?, 'IT追踪审批人', ?, 1, 0),
                (?, 'it_wt_approver2', ?, 'IT追踪复核人', ?, 1, 0),
                (?, 'it_wt_gm',        ?, 'IT追踪总经理', ?, 1, 0),
                (?, 'it_wt_outsider',  ?, 'IT追踪无关人', ?, 1, 0),
                (?, 'it_wt_basic',     ?, 'IT追踪基础人', ?, 1, 0),
                (?, 'it_wt_disabled',  ?, 'IT追踪停用人', ?, 0, 0)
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
                (9800, 0,    '流程追踪测试目录', 'M', '/workflow-tracking-test',         NULL,                        NULL,                             1, 1, 1, 0),
                (9801, 9800, '流程追踪页',       'C', '/workflow-tracking-test/index',   'workflow/tracking/index',   'workflow:tracking:view',         1, 1, 1, 0),
                (9802, 9801, '查询流程定义',     'F', NULL,                               NULL,                        'workflow:definition:list',       2, 1, 1, 0),
                (9803, 9801, '部署流程定义',     'F', NULL,                               NULL,                        'workflow:definition:deploy',     3, 1, 1, 0),
                (9804, 9801, '启停流程定义',     'F', NULL,                               NULL,                        'workflow:definition:update',     4, 1, 1, 0),
                (9805, 9801, '启动流程',         'F', NULL,                               NULL,                        'workflow:instance:start',        5, 1, 1, 0),
                (9806, 9801, '撤回流程',         'F', NULL,                               NULL,                        'workflow:instance:withdraw',     6, 1, 1, 0),
                (9807, 9801, '同意审批任务',     'F', NULL,                               NULL,                        'workflow:task:approve',          7, 1, 1, 0),
                (9808, 9801, '驳回审批任务',     'F', NULL,                               NULL,                        'workflow:task:reject',           8, 1, 1, 0),
                (9809, 9801, '转办审批任务',     'F', NULL,                               NULL,                        'workflow:task:transfer',         9, 1, 1, 0),
                (9810, 9801, '加签审批任务',     'F', NULL,                               NULL,                        'workflow:task:add-sign',        10, 1, 1, 0),
                (9811, 9801, '委派审批任务',     'F', NULL,                               NULL,                        'workflow:task:delegate',        11, 1, 1, 0),
                (9812, 9801, '催办审批任务',     'F', NULL,                               NULL,                        'workflow:task:urge',            12, 1, 1, 0),
                (9813, 9801, '我的待办',         'F', NULL,                               NULL,                        'workflow:task:todo',            13, 1, 1, 0),
                (9814, 9801, '我的已办',         'F', NULL,                               NULL,                        'workflow:task:done',            14, 1, 1, 0),
                (9815, 9801, '我发起的',         'F', NULL,                               NULL,                        'workflow:instance:started',     15, 1, 1, 0),
                (9816, 9801, '抄送流程',         'F', NULL,                               NULL,                        'workflow:instance:cc',          16, 1, 1, 0),
                (9817, 9801, '抄送我的',         'F', NULL,                               NULL,                        'workflow:instance:cc-list',     17, 1, 1, 0),
                (9818, 9801, '查询业务绑定',     'F', NULL,                               NULL,                        'workflow:binding:query',        18, 1, 1, 0)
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

        for (long menuId = 9800L; menuId <= 9818L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?), (?, ?)",
                ROLE_BASIC_ID, 9800L, ROLE_BASIC_ID, 9801L);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'WT-%'");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE operator_id BETWEEN 9800 AND 9899 OR business_key LIKE 'WT-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE initiator_id BETWEEN 9800 AND 9899 OR business_key LIKE 'WT-%'
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9800 AND 9899 OR username LIKE 'it_wt_%' OR user_agent LIKE 'OA-WT-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9800 AND 9899 OR username LIKE 'it_wt_%' OR user_agent LIKE 'OA-WT-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9800 AND 9899");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9800 AND 9899");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9800 AND 9899");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9800 AND 9899");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9800 AND 9899");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9800 AND 9899");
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
                "name", DEPLOYMENT_PREFIX + "追踪测试流程-" + UUID.randomUUID(),
                "bpmnXml", bpmnXml()));
        return post(DEFINITIONS_PATH + "/deploy", session.accessToken(), body, null);
    }

    private Started start(Session session, String businessKey, String formKey, String businessType,
            Map<String, Object> extraVariables, String idempotencyKey) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("deptApprover", "9801");
        variables.put("gmApprover", "9803");
        if (extraVariables != null) {
            variables.putAll(extraVariables);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("processDefinitionKey", PROCESS_KEY);
        body.put("businessKey", businessKey);
        if (formKey != null) {
            body.put("formKey", formKey);
        }
        if (businessType != null) {
            body.put("businessType", businessType);
        }
        body.put("variables", variables);
        HttpResponse<String> response = post(INSTANCES_PATH, session.accessToken(),
                jsonMapper.writeValueAsString(body), idempotencyKey);
        assertThat(response.statusCode()).as("启动流程 %s", businessKey).isEqualTo(200);
        JsonNode data = data(response);
        return new Started(
                data.path("processInstanceId").asString(),
                data.path("activeTaskIds").get(0).asString(),
                data.path("processDefinitionId").asString(),
                businessKey);
    }

    private HttpResponse<String> approve(Session session, String taskId, String comment, String idempotencyKey)
            throws Exception {
        String body = comment == null ? null : jsonMapper.writeValueAsString(Map.of("comment", comment));
        return post(TASKS_PATH + "/" + taskId + "/approve", session.accessToken(), body, idempotencyKey);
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
}