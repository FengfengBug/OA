package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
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
import org.flowable.engine.runtime.ProcessInstance;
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
 * 请假申请真实 HTTP 集成测试（Task5.2，默认不随单元测试执行）。
 *
 * <p>覆盖：主子表落库与工作日展开、年假冻结/余额不足、幂等重放、流程启动（部门审批 + 天数 > 3 走总经理）、
 * 流程启动失败整体回滚、数据权限（SELF/DEPT/DEPT_AND_CHILD/ALL）、权限与只读不写日志、
 * 销假（细分 FULL 明细、恢复年假 used_days、重复/越权/非法边界）与操作日志、
 * OpenAPI v0.19.0 与 Flyway V6/表结构/FK/CHECK 契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class LeaveApplicationHttpIT {

    private static final long DEPT_ROOT_ID = 11000L;
    private static final long DEPT_RD_ID = 11001L;
    private static final long DEPT_MARKET_ID = 11002L;
    private static final long DEPT_RD_SUB_ID = 11003L;

    private static final long ROLE_ADMIN_ID = 11000L;
    private static final long ROLE_EMPLOYEE_ID = 11001L;
    private static final long ROLE_DEPT_MANAGER_ID = 11002L;
    private static final long ROLE_DEPT_CHILD_ID = 11003L;
    private static final long ROLE_GM_ID = 11004L;
    private static final long ROLE_BASIC_ID = 11005L;

    private static final long USER_ADMIN_ID = 11000L;
    private static final long USER_A_ID = 11001L;
    private static final long USER_B_ID = 11002L;
    private static final long USER_MANAGER_ID = 11003L;
    private static final long USER_GM_ID = 11004L;
    private static final long USER_C_ID = 11005L;
    private static final long USER_BASIC_ID = 11006L;
    private static final long USER_SUB_ID = 11007L;
    private static final long USER_CHILD_MGR_ID = 11008L;

    private static final String BASE_PATH = "/api/v1/leave";
    private static final String DEFAULT_UA = "OA-LEAVE-IT/1.0";
    private static final String AUDIT_UA = "OA-LEAVE-IT/AUDIT";
    private static final String DEPLOYMENT_PREFIX = "OA-LV-IT-";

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
        rawPassword = "LeaveIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void submitAnnualLeaveDeductsBalanceStartsWithDeptTaskAndReplaysIdempotently() throws Exception {
        deployLeaveFlow();
        Session applicant = login("it_lv_a");

        JsonNode before = data(get(BASE_PATH + "/balances/me?year=2026", applicant.accessToken()));
        assertThat(before.path("userId").asLong()).isEqualTo(USER_A_ID);
        assertThat(before.path("year").asInt()).isEqualTo(2026);
        assertThat(before.path("totalDays").asDouble()).isEqualTo(5.0);
        assertThat(before.path("usedDays").asDouble()).isEqualTo(0.0);
        assertThat(before.path("frozenDays").asDouble()).isEqualTo(0.0);
        assertThat(before.path("availableDays").asDouble()).isEqualTo(5.0);
        assertThat(before.path("initialized").asBoolean()).isFalse();

        HttpResponse<String> submitted = submit(applicant, body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", " 家庭事务 ", "13800000000", "已交接"),
                "lv-annual-1", AUDIT_UA);
        assertThat(submitted.statusCode()).isEqualTo(200);
        JsonNode submitData = data(submitted);
        assertThat(submitData.path("idempotentReplay").asBoolean()).isFalse();
        JsonNode application = submitData.path("application");
        long applicationId = application.path("id").asLong();
        String applyNo = application.path("applyNo").asString();
        String processInstanceId = application.path("processInstanceId").asString();
        assertThat(applicationId).isPositive();
        assertThat(applyNo).matches("^LV-\\d{8}-[0-9A-F]{8}$");
        assertThat(processInstanceId).isNotBlank();
        assertThat(application.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(application.path("applicantName").asString()).isEqualTo("IT请假员工A");
        assertThat(application.path("deptId").asLong()).isEqualTo(DEPT_RD_ID);
        assertThat(application.path("deptName").asString()).isEqualTo("IT研发部");
        assertThat(application.path("leaveType").asString()).isEqualTo("ANNUAL");
        assertThat(application.path("startDate").asString()).isEqualTo("2026-12-28");
        assertThat(application.path("endDate").asString()).isEqualTo("2026-12-30");
        assertThat(application.path("startPeriod").asString()).isEqualTo("AM");
        assertThat(application.path("endPeriod").asString()).isEqualTo("PM");
        assertThat(application.path("totalDays").asDouble()).isEqualTo(3.0);
        assertThat(application.path("reason").asString()).isEqualTo("家庭事务");
        assertThat(application.path("contactPhone").asString()).isEqualTo("13800000000");
        assertThat(application.path("handoverRemark").asString()).isEqualTo("已交接");
        assertThat(application.path("status").asString()).isEqualTo("RUNNING");
        assertThat(application.path("processDefinitionKey").asString()).isEqualTo("leaveFlow");
        assertThat(application.path("cancelledDays").asDouble()).isEqualTo(0.0);
        assertThat(application.path("cancelledAt").isNull()).isTrue();
        assertThat(application.path("details")).hasSize(3);
        for (int i = 0; i < 3; i++) {
            JsonNode item = application.path("details").get(i);
            assertThat(item.path("leaveDate").asString()).isEqualTo("2026-12-" + (28 + i));
            assertThat(item.path("period").asString()).isEqualTo("FULL");
            assertThat(item.path("days").asDouble()).isEqualTo(1.0);
        }

        JsonNode after = data(get(BASE_PATH + "/balances/me?year=2026", applicant.accessToken()));
        assertThat(after.path("totalDays").asDouble()).isEqualTo(5.0);
        assertThat(after.path("usedDays").asDouble()).isEqualTo(0.0);
        assertThat(after.path("frozenDays").asDouble()).isEqualTo(3.0);
        assertThat(after.path("availableDays").asDouble()).isEqualTo(2.0);
        assertThat(after.path("initialized").asBoolean()).isTrue();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE id = ?", Integer.class, applicationId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply_detail WHERE apply_id = ?", Integer.class, applicationId))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("3.0");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_business_binding
                WHERE business_key = ? AND business_type = 'leave' AND form_key = 'leaveForm'
                  AND process_definition_key = 'leaveFlow' AND process_status = 'RUNNING'
                """, Integer.class, applyNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT variable_type FROM wf_process_variable
                WHERE business_key = ? AND variable_key = 'days'
                """, String.class, applyNo)).isEqualTo("NUMBER");
        assertThat(new BigDecimal(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable
                WHERE business_key = ? AND variable_key = 'days'
                """, String.class, applyNo))).isEqualByComparingTo("3.0");

        ProcessInstance runtime = runtimeService.createProcessInstanceQuery()
                .processInstanceBusinessKey(applyNo).singleResult();
        assertThat(runtime).isNotNull();
        assertThat(runtime.getId()).isEqualTo(processInstanceId);
        assertThat(runtime.getStartUserId()).isEqualTo(Long.toString(USER_A_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "leaveType")).isEqualTo("ANNUAL");
        assertThat(((Number) runtimeService.getVariable(processInstanceId, "days")).doubleValue()).isEqualTo(3.0);
        assertThat(runtimeService.getVariable(processInstanceId, "deptApprover"))
                .isEqualTo(Long.toString(USER_MANAGER_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "formKey")).isEqualTo("leaveForm");
        Task deptTask = taskService.createTaskQuery().processInstanceId(processInstanceId).singleResult();
        assertThat(deptTask).isNotNull();
        assertThat(deptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(deptTask.getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));

        // 相同 Idempotency-Key 重放：返回同一申请，不重复扣减或启动流程
        HttpResponse<String> replayed = submit(applicant, body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "家庭事务", "13800000000", "已交接"),
                "lv-annual-1", AUDIT_UA);
        assertThat(replayed.statusCode()).isEqualTo(200);
        JsonNode replayData = data(replayed);
        assertThat(replayData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(replayData.path("application").path("id").asLong()).isEqualTo(applicationId);
        assertThat(replayData.path("application").path("applyNo").asString()).isEqualTo(applyNo);
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("3.0");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(applyNo).count())
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, applyNo))
                .isEqualTo(1);

        // 新幂等键再次申请 3 天年假：剩余可用 2 天，余额不足且不落库
        HttpResponse<String> insufficient = submit(applicant, body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "再次申请", null, null),
                "lv-annual-2", AUDIT_UA);
        assertThat(insufficient.statusCode()).isEqualTo(400);
        JsonNode insufficientBody = json(insufficient);
        assertThat(insufficientBody.path("code").asInt()).isEqualTo(40000);
        assertThat(insufficientBody.path("message").asString())
                .isEqualTo("年假余额不足：当前可用 2.0 天，本次申请 3.0 天");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '提交请假申请' AND status = 0
                  AND error_msg LIKE '%年假余额不足%'
                """, Integer.class, USER_A_ID)).isEqualTo(1);

        // 非年假类型不占用年假余额
        HttpResponse<String> sick = submit(applicant, body(
                "SICK", "2026-12-31", "2026-12-31", "AM", "PM", "就诊", null, null),
                "lv-sick-1", AUDIT_UA);
        assertThat(sick.statusCode()).isEqualTo(200);
        JsonNode sickData = data(sick);
        assertThat(sickData.path("application").path("leaveType").asString()).isEqualTo("SICK");
        assertThat(sickData.path("application").path("totalDays").asDouble()).isEqualTo(1.0);
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("3.0");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(2);

        // 操作日志契约（仅创建申请写日志，读接口不写）
        Map<String, Object> createLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri,
                       request_params, status, error_msg, user_agent
                FROM sys_oper_log WHERE operation = '提交请假申请' AND status = 1 ORDER BY id ASC LIMIT 1
                """);
        assertThat(((Number) createLog.get("user_id")).longValue()).isEqualTo(USER_A_ID);
        assertThat(createLog.get("username")).isEqualTo("it_lv_a");
        assertThat(createLog.get("module")).isEqualTo("请假管理");
        assertThat(createLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(createLog.get("request_method")).isEqualTo("POST");
        assertThat(createLog.get("request_uri")).isEqualTo(BASE_PATH + "/applications");
        assertThat(createLog.get("status")).isEqualTo(1);
        assertThat(createLog.get("error_msg")).isNull();
        assertThat(createLog.get("user_agent")).isEqualTo(AUDIT_UA);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND request_method = 'GET' AND request_uri LIKE '/api/v1/leave%'
                """, Integer.class, USER_A_ID)).isZero();
    }

    @Test
    void workflowStartFailureRollsBackAndLongLeaveRoutesToGeneralManager() throws Exception {
        Session applicant = login("it_lv_a");
        Session manager = login("it_lv_mgr");
        Session gm = login("it_lv_gm");

        // 未部署流程定义：流程启动失败，请假单/明细/年假余额全部回滚
        HttpResponse<String> failed = submit(applicant, body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "流程未部署", null, null),
                "lv-rollback-1", DEFAULT_UA);
        assertThat(failed.statusCode()).isEqualTo(404);
        assertThat(json(failed).path("code").asInt()).isEqualTo(40400);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_leave_apply", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM biz_leave_apply_detail", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM leave_balance", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_business_binding", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '提交请假申请' AND status = 0
                """, Integer.class, USER_A_ID)).isEqualTo(1);

        deployLeaveFlow();

        // 同一幂等键重试成功（失败请求不占用幂等键）；2 天病假（≤3 天）仅需部门负责人审批
        HttpResponse<String> shortLeave = submit(applicant, body(
                "SICK", "2026-12-28", "2026-12-29", "AM", "PM", "短假就诊", null, null),
                "lv-rollback-1", DEFAULT_UA);
        assertThat(shortLeave.statusCode()).isEqualTo(200);
        String shortPid = data(shortLeave).path("application").path("processInstanceId").asString();
        Task shortDeptTask = taskService.createTaskQuery().processInstanceId(shortPid).singleResult();
        assertThat(shortDeptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(shortDeptTask.getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));

        HttpResponse<String> shortApproved = approveTask(manager, shortDeptTask.getId(), "lv-approve-short");
        assertThat(shortApproved.statusCode()).isEqualTo(200);
        assertThat(data(shortApproved).path("processEnded").asBoolean()).isTrue();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(shortPid).count()).isZero();

        // 5 天个人事假（>3 天）：部门负责人审批后流转至总经理角色对应用户
        HttpResponse<String> longLeave = submit(applicant, body(
                "PERSONAL", "2026-12-21", "2026-12-25", "AM", "PM", "长途出行", null, null),
                "lv-long-1", DEFAULT_UA);
        assertThat(longLeave.statusCode()).isEqualTo(200);
        JsonNode longApp = data(longLeave).path("application");
        assertThat(longApp.path("totalDays").asDouble()).isEqualTo(5.0);
        String longPid = longApp.path("processInstanceId").asString();
        assertThat(runtimeService.getVariable(longPid, "gmApprover")).isEqualTo(Long.toString(USER_GM_ID));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_process_variable
                WHERE process_instance_id = ? AND variable_key = 'gmApprover' AND value_text = ?
                """, Integer.class, longPid, Long.toString(USER_GM_ID))).isEqualTo(1);

        Task longDeptTask = taskService.createTaskQuery().processInstanceId(longPid).singleResult();
        assertThat(longDeptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        HttpResponse<String> deptApproved = approveTask(manager, longDeptTask.getId(), "lv-approve-long-1");
        assertThat(deptApproved.statusCode()).isEqualTo(200);
        assertThat(data(deptApproved).path("processEnded").asBoolean()).isFalse();
        // 非终态（仍有总经理审批任务）不触发回调，请假单保持 RUNNING
        assertThat(jdbc.queryForObject("SELECT status FROM biz_leave_apply WHERE id = ?", String.class,
                longApp.path("id").asLong())).isEqualTo("RUNNING");
        Task gmTask = taskService.createTaskQuery().processInstanceId(longPid).singleResult();
        assertThat(gmTask).isNotNull();
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo(Long.toString(USER_GM_ID));

        HttpResponse<String> gmApproved = approveTask(gm, gmTask.getId(), "lv-approve-long-2");
        assertThat(gmApproved.statusCode()).isEqualTo(200);
        assertThat(data(gmApproved).path("processEnded").asBoolean()).isTrue();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(longPid).count()).isZero();
        // Task5.5 审批终态回调：全部通过后业务单据自动更新为 APPROVED
        assertThat(jdbc.queryForObject("SELECT status FROM biz_leave_apply WHERE id = ?", String.class,
                longApp.path("id").asLong())).isEqualTo("APPROVED");
    }

    @Test
    void listAndDetailApplyDataPermissionAndButtonPermissions() throws Exception {
        deployLeaveFlow();
        Session admin = login("it_lv_admin");
        Session a = login("it_lv_a");
        Session b = login("it_lv_b");
        Session c = login("it_lv_c");
        Session sub = login("it_lv_sub");
        Session deptManager = login("it_lv_mgr");
        Session childManager = login("it_lv_childmgr");
        Session basic = login("it_lv_basic");

        JsonNode adminMe = data(get("/api/v1/auth/me", admin.accessToken()));
        assertThat(values(adminMe.path("permissions")))
                .contains("business:leave:list", "business:leave:create", "business:leave:cancel");
        JsonNode aMe = data(get("/api/v1/auth/me", a.accessToken()));
        assertThat(values(aMe.path("permissions")))
                .contains("business:leave:list", "business:leave:create", "business:leave:cancel")
                .doesNotContain("workflow:task:approve");
        JsonNode basicMe = data(get("/api/v1/auth/me", basic.accessToken()));
        assertThat(values(basicMe.path("permissions"))).doesNotContain(
                "business:leave:list", "business:leave:create", "business:leave:cancel");

        long aId = createSickLeave(a, "lv-list-a");
        long bId = createSickLeave(b, "lv-list-b");
        long subId = createSickLeave(sub, "lv-list-sub");
        long cId = createSickLeave(c, "lv-list-c");

        // SELF：A 只看到自己创建的 1 条；访问 B 的详情返回 404
        JsonNode aPage = data(get(BASE_PATH + "/applications?page=1&size=20", a.accessToken()));
        assertThat(aPage.path("total").asLong()).isEqualTo(1);
        assertThat(aPage.path("records").get(0).path("id").asLong()).isEqualTo(aId);
        assertThat(get(BASE_PATH + "/applications/" + bId, a.accessToken()).statusCode()).isEqualTo(404);
        assertThat(json(get(BASE_PATH + "/applications/" + bId, a.accessToken())).path("code").asInt())
                .isEqualTo(40400);

        // DEPT（本部门 RD）：部门负责人看到 A、B 共 2 条，不含下级 RD_SUB 与 MARKET
        JsonNode deptPage = data(get(BASE_PATH + "/applications?page=1&size=20", deptManager.accessToken()));
        assertThat(deptPage.path("total").asLong()).isEqualTo(2);
        assertThat(ids(deptPage.path("records"))).containsExactlyInAnyOrder(aId, bId);
        assertThat(get(BASE_PATH + "/applications/" + aId, deptManager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(BASE_PATH + "/applications/" + cId, deptManager.accessToken()).statusCode()).isEqualTo(404);

        // DEPT_AND_CHILD（本部门及下级）：RD + RD_SUB 共 3 条，不含 MARKET
        JsonNode childPage = data(get(BASE_PATH + "/applications?page=1&size=20", childManager.accessToken()));
        assertThat(childPage.path("total").asLong()).isEqualTo(3);
        assertThat(ids(childPage.path("records"))).containsExactlyInAnyOrder(aId, bId, subId);
        assertThat(ids(childPage.path("records"))).doesNotContain(cId);

        // ALL：管理员看到全部 4 条，并验证过滤/分页/排序
        JsonNode allPage = data(get(BASE_PATH + "/applications?page=1&size=3", admin.accessToken()));
        assertThat(allPage.path("total").asLong()).isEqualTo(4);
        assertThat(allPage.path("page").asLong()).isEqualTo(1);
        assertThat(allPage.path("size").asLong()).isEqualTo(3);
        assertThat(allPage.path("records")).hasSize(3);
        assertThat(allPage.path("records").get(0).path("id").asLong()).isEqualTo(cId);
        JsonNode secondPage = data(get(BASE_PATH + "/applications?page=2&size=3", admin.accessToken()));
        assertThat(secondPage.path("records")).hasSize(1);

        JsonNode statusFiltered = data(get(
                BASE_PATH + "/applications?status=running&leaveType=sick", admin.accessToken()));
        assertThat(statusFiltered.path("total").asLong()).isEqualTo(4);
        String aApplyNo = data(get(BASE_PATH + "/applications/" + aId, a.accessToken())).path("applyNo").asString();
        JsonNode keywordFiltered = data(get(
                BASE_PATH + "/applications?keyword=" + enc(aApplyNo), admin.accessToken()));
        assertThat(keywordFiltered.path("total").asLong()).isEqualTo(1);
        assertThat(keywordFiltered.path("records").get(0).path("id").asLong()).isEqualTo(aId);
        JsonNode applicantFiltered = data(get(
                BASE_PATH + "/applications?keyword=" + enc("员工B"), admin.accessToken()));
        assertThat(applicantFiltered.path("total").asLong()).isEqualTo(1);
        assertThat(applicantFiltered.path("records").get(0).path("id").asLong()).isEqualTo(bId);
        JsonNode emptyFiltered = data(get(
                BASE_PATH + "/applications?status=CLOSED", admin.accessToken()));
        assertThat(emptyFiltered.path("total").asLong()).isZero();

        HttpResponse<String> invalidStatus = get(BASE_PATH + "/applications?status=DELETED", admin.accessToken());
        assertThat(invalidStatus.statusCode()).isEqualTo(400);
        assertThat(json(invalidStatus).path("code").asInt()).isEqualTo(40000);
        assertThat(json(invalidStatus).path("message").asString())
                .isEqualTo("请假状态只支持 RUNNING/APPROVED/REJECTED/WITHDRAWN/CLOSED");
        assertThat(get(BASE_PATH + "/applications?page=0", admin.accessToken()).statusCode()).isEqualTo(400);

        // 权限不足：所有请假接口均 403 且不写操作日志
        HttpResponse<String> basicList = get(BASE_PATH + "/applications", basic.accessToken());
        HttpResponse<String> basicDetail = get(BASE_PATH + "/applications/" + aId, basic.accessToken());
        HttpResponse<String> basicBalance = get(BASE_PATH + "/balances/me", basic.accessToken());
        HttpResponse<String> basicCreate = submit(basic, body(
                "SICK", "2026-12-28", "2026-12-28", "AM", "PM", "无权限", null, null), "lv-basic-1", DEFAULT_UA);
        HttpResponse<String> basicCancel = post(BASE_PATH + "/applications/" + aId + "/cancel",
                basic.accessToken(), cancelBody("2026-12-28", "AM", null), DEFAULT_UA, null);
        for (HttpResponse<String> response : List.of(basicList, basicDetail, basicBalance, basicCreate, basicCancel)) {
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(json(response).path("code").asInt()).isEqualTo(40300);
        }
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?", Integer.class, USER_BASIC_ID)).isZero();

        // 未认证：401/40100
        HttpResponse<String> anonList = get(BASE_PATH + "/applications", null);
        HttpResponse<String> anonDetail = get(BASE_PATH + "/applications/" + aId, null);
        HttpResponse<String> anonBalance = get(BASE_PATH + "/balances/me", null);
        HttpResponse<String> anonCreate = submit(null, body(
                "SICK", "2026-12-28", "2026-12-28", "AM", "PM", "匿名", null, null), null, DEFAULT_UA);
        HttpResponse<String> anonCancel = post(BASE_PATH + "/applications/" + aId + "/cancel",
                null, cancelBody("2026-12-28", "AM", null), DEFAULT_UA, null);
        for (HttpResponse<String> response : List.of(anonList, anonDetail, anonBalance, anonCreate, anonCancel)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(json(response).path("code").asInt()).isEqualTo(40100);
        }

        // 参数校验：Bean Validation 40001 与领域校验 40000
        HttpResponse<String> blankReason = submit(a, body(
                "SICK", "2026-12-28", "2026-12-28", "AM", "PM", "   ", null, null), "lv-bad-1", DEFAULT_UA);
        assertThat(blankReason.statusCode()).isEqualTo(400);
        assertThat(json(blankReason).path("code").asInt()).isEqualTo(40001);
        HttpResponse<String> reversed = submit(a, body(
                "SICK", "2026-12-30", "2026-12-28", "AM", "PM", "倒置日期", null, null), "lv-bad-2", DEFAULT_UA);
        assertThat(reversed.statusCode()).isEqualTo(400);
        assertThat(json(reversed).path("code").asInt()).isEqualTo(40000);
        assertThat(json(reversed).path("message").asString()).isEqualTo("请假开始日期不能晚于结束日期");
        HttpResponse<String> unknownType = submit(a, body(
                "TRAVEL", "2026-12-28", "2026-12-28", "AM", "PM", "未知类型", null, null), "lv-bad-3", DEFAULT_UA);
        assertThat(unknownType.statusCode()).isEqualTo(400);
        assertThat(json(unknownType).path("message").asString()).contains("请假类型只支持");
        HttpResponse<String> badPeriod = submit(a, body(
                "SICK", "2026-12-28", "2026-12-28", "FULL", "PM", "非法时段", null, null), "lv-bad-4", DEFAULT_UA);
        assertThat(badPeriod.statusCode()).isEqualTo(400);
        assertThat(json(badPeriod).path("message").asString()).isEqualTo("开始时段只支持 AM 或 PM");
        HttpResponse<String> badDetailId = get(BASE_PATH + "/applications/abc", a.accessToken());
        assertThat(badDetailId.statusCode()).isEqualTo(400);
        assertThat(json(badDetailId).path("code").asInt()).isEqualTo(40000);
        HttpResponse<String> missingDetail = get(BASE_PATH + "/applications/999999", admin.accessToken());
        assertThat(missingDetail.statusCode()).isEqualTo(404);
        assertThat(json(missingDetail).path("message").asString()).isEqualTo("请假申请不存在: 999999");
        assertThat(get(BASE_PATH + "/balances/me?year=1999", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
    }

    @Test
    void cancelApprovedAnnualLeaveRestoresUsedDaysAndRejectsInvalidOperations() throws Exception {
        deployLeaveFlow();
        Session applicant = login("it_lv_a");
        Session admin = login("it_lv_admin");

        JsonNode created = data(submit(applicant, body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "年假出行", null, null),
                "lv-cancel-1", DEFAULT_UA)).path("application");
        long applicationId = created.path("id").asLong();
        assertThat(created.path("status").asString()).isEqualTo("RUNNING");

        // 模拟 Task5.5 审批通过回调已结算：状态 APPROVED，frozen 3.0 转入 used 3.0
        jdbc.update("UPDATE biz_leave_apply SET status = 'APPROVED' WHERE id = ?", applicationId);
        jdbc.update("""
                UPDATE leave_balance SET frozen_days = 0.0, used_days = 3.0
                WHERE user_id = ? AND balance_year = 2026
                """, USER_A_ID);

        // 非申请人即使有全部数据权限也不能办理销假
        HttpResponse<String> nonOwner = post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                admin.accessToken(), cancelBody("2026-12-29", "AM", "代销假"), AUDIT_UA, "lv-cancel-admin");
        assertThat(nonOwner.statusCode()).isEqualTo(403);
        assertThat(json(nonOwner).path("code").asInt()).isEqualTo(40300);
        assertThat(json(nonOwner).path("message").asString()).isEqualTo("仅申请人本人可办理销假");

        // 实际结束时间为原结束时间：没有可销假天数
        HttpResponse<String> noCancellation = post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                applicant.accessToken(), cancelBody("2026-12-30", "PM", "不提前"), DEFAULT_UA, null);
        assertThat(noCancellation.statusCode()).isEqualTo(400);
        assertThat(json(noCancellation).path("code").asInt()).isEqualTo(40000);
        assertThat(json(noCancellation).path("message").asString())
                .isEqualTo("实际结束时间需早于原请假结束时间，无可销假天数");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ? AND operation = '办理销假' AND status = 0",
                Integer.class, USER_A_ID)).isEqualTo(1);

        // 实际结束 2026-12-29 AM：29 日下午与 30 日取消，共 1.5 天
        HttpResponse<String> cancelled = post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                applicant.accessToken(), cancelBody("2026-12-29", "am", " 提前返岗 "), AUDIT_UA, "lv-cancel-ok");
        assertThat(cancelled.statusCode()).isEqualTo(200);
        JsonNode detail = data(cancelled);
        assertThat(detail.path("status").asString()).isEqualTo("CLOSED");
        assertThat(detail.path("actualEndDate").asString()).isEqualTo("2026-12-29");
        assertThat(detail.path("actualEndPeriod").asString()).isEqualTo("AM");
        assertThat(detail.path("cancelledDays").asDouble()).isEqualTo(1.5);
        assertThat(detail.path("cancelReason").asString()).isEqualTo("提前返岗");
        assertThat(detail.path("cancelledBy").asLong()).isEqualTo(USER_A_ID);
        assertThat(detail.path("cancelledAt").asString()).isNotBlank();
        assertThat(detail.path("details")).hasSize(3);

        JsonNode balance = data(get(BASE_PATH + "/balances/me?year=2026", applicant.accessToken()));
        assertThat(balance.path("totalDays").asDouble()).isEqualTo(5.0);
        assertThat(balance.path("usedDays").asDouble()).isEqualTo(1.5);
        assertThat(balance.path("frozenDays").asDouble()).isEqualTo(0.0);
        assertThat(balance.path("availableDays").asDouble()).isEqualTo(3.5);
        assertThat(balance.path("initialized").asBoolean()).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT used_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("1.5");

        // 重复销假 409，余额不变
        HttpResponse<String> repeated = post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                applicant.accessToken(), cancelBody("2026-12-29", "AM", "再次销假"), DEFAULT_UA, "lv-cancel-repeat");
        assertThat(repeated.statusCode()).isEqualTo(409);
        assertThat(json(repeated).path("code").asInt()).isEqualTo(40900);
        assertThat(json(repeated).path("message").asString()).isEqualTo("请假申请已销假，不能重复办理");
        assertThat(jdbc.queryForObject(
                "SELECT used_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("1.5");

        // 审批中的申请不能销假
        long runningId = createSickLeave(applicant, "lv-cancel-running");
        HttpResponse<String> runningCancel = post(BASE_PATH + "/applications/" + runningId + "/cancel",
                applicant.accessToken(), cancelBody("2026-12-28", "AM", "提前销假"), DEFAULT_UA, "lv-cancel-running-key");
        assertThat(runningCancel.statusCode()).isEqualTo(409);
        assertThat(json(runningCancel).path("code").asInt()).isEqualTo(40900);
        assertThat(json(runningCancel).path("message").asString()).isEqualTo("请假申请尚未审批通过，不能办理销假");

        // 成功销假操作日志
        Map<String, Object> cancelLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri, status, error_msg, user_agent
                FROM sys_oper_log WHERE operation = '办理销假' AND status = 1 ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) cancelLog.get("user_id")).longValue()).isEqualTo(USER_A_ID);
        assertThat(cancelLog.get("username")).isEqualTo("it_lv_a");
        assertThat(cancelLog.get("module")).isEqualTo("请假管理");
        assertThat(cancelLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(cancelLog.get("request_method")).isEqualTo("POST");
        assertThat(cancelLog.get("request_uri")).isEqualTo(BASE_PATH + "/applications/" + applicationId + "/cancel");
        assertThat(cancelLog.get("status")).isEqualTo(1);
        assertThat(cancelLog.get("error_msg")).isNull();
        assertThat(cancelLog.get("user_agent")).isEqualTo(AUDIT_UA);
    }

    @Test
    void concurrentAnnualLeaveSubmissionsNeverOverdrawBalanceWithDifferentKeys() throws Exception {
        deployLeaveFlow();
        Session applicant = login("it_lv_a");

        Map<String, Object> first = body(
                "ANNUAL", "2026-12-21", "2026-12-23", "AM", "PM", "并发年假A", null, null);
        Map<String, Object> second = body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "并发年假B", null, null);
        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> submit(applicant, first, "lv-conc-annual-a", DEFAULT_UA),
                () -> submit(applicant, second, "lv-conc-annual-b", DEFAULT_UA));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        long okCount = responses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(okCount).as("年假总额 5 天，两个并发 3 天申请只能成功一个").isEqualTo(1);
        HttpResponse<String> rejected = responses.stream()
                .filter(r -> r.statusCode() != 200).findFirst().orElseThrow();
        assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(400);
        assertThat(json(rejected).path("code").asInt()).isEqualTo(40000);
        assertThat(json(rejected).path("message").asString())
                .startsWith("年假余额不足：当前可用 2.0 天，本次申请 3.0 天");

        JsonNode balance = data(get(BASE_PATH + "/balances/me?year=2026", applicant.accessToken()));
        assertThat(balance.path("totalDays").asDouble()).isEqualTo(5.0);
        assertThat(balance.path("usedDays").asDouble()).isEqualTo(0.0);
        assertThat(balance.path("frozenDays").asDouble()).isEqualTo(3.0);
        assertThat(balance.path("availableDays").asDouble()).isEqualTo(2.0);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("3.0");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_leave_apply_detail d
                JOIN biz_leave_apply a ON a.id = d.apply_id
                WHERE a.applicant_id = ?
                """, Integer.class, USER_A_ID)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_leave_apply_detail d
                LEFT JOIN biz_leave_apply a ON a.id = d.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'LV-%'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'LV-%'", Integer.class)).isEqualTo(1);
    }

    @Test
    void concurrentDuplicateAnnualLeaveSubmissionWithSameKeyCreatesSingleApplication() throws Exception {
        deployLeaveFlow();
        Session applicant = login("it_lv_a");
        Session other = login("it_lv_b");
        Map<String, Object> requestBody = body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "重复提交年假", null, null);

        List<Callable<HttpResponse<String>>> calls = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            calls.add(() -> submit(applicant, requestBody, "lv-dup-same-key", DEFAULT_UA));
        }
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        int executed = 0;
        Long winnerId = null;
        for (HttpResponse<String> response : responses) {
            assertThat(response.statusCode()).as(response.body()).isIn(200, 409);
            if (response.statusCode() == 409) {
                assertThat(json(response).path("code").asInt()).isEqualTo(40900);
                assertThat(json(response).path("message").asString())
                        .isEqualTo("请假申请正在提交或幂等键冲突，请稍后重试");
                continue;
            }
            JsonNode submitData = data(response);
            long applicationId = submitData.path("application").path("id").asLong();
            if (winnerId == null) {
                winnerId = applicationId;
            } else {
                assertThat(applicationId).isEqualTo(winnerId);
            }
            if (!submitData.path("idempotentReplay").asBoolean()) {
                executed++;
            }
        }
        assertThat(executed).isEqualTo(1);
        assertThat(winnerId).isNotNull();

        // 携带同一幂等键重试：返回首次申请，不重复冻结余额、不重复启动流程
        HttpResponse<String> retry = submit(applicant, requestBody, "lv-dup-same-key", DEFAULT_UA);
        assertThat(retry.statusCode()).as(retry.body()).isEqualTo(200);
        assertThat(data(retry).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(retry).path("application").path("id").asLong()).isEqualTo(winnerId);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id = ?", Integer.class, USER_A_ID))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("3.0");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_leave_apply_detail d
                JOIN biz_leave_apply a ON a.id = d.apply_id WHERE a.applicant_id = ?
                """, Integer.class, USER_A_ID)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'LV-%'", Integer.class)).isEqualTo(1);

        // 幂等键按申请人隔离：另一员工使用相同字符串提交，必须创建自己的申请而非重放 A 的结果
        HttpResponse<String> otherSubmitted = submit(other, requestBody, "lv-dup-same-key", DEFAULT_UA);
        assertThat(otherSubmitted.statusCode()).as(otherSubmitted.body()).isEqualTo(200);
        JsonNode otherData = data(otherSubmitted);
        assertThat(otherData.path("idempotentReplay").asBoolean()).isFalse();
        long otherId = otherData.path("application").path("id").asLong();
        assertThat(otherId).isNotEqualTo(winnerId);
        assertThat(otherData.path("application").path("applicantId").asLong()).isEqualTo(USER_B_ID);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id IN (?, ?)",
                Integer.class, USER_A_ID, USER_B_ID)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'LV-%'", Integer.class)).isEqualTo(2);
    }

    @Test
    void concurrentCancelApprovedLeaveRestoresBalanceOnlyOnce() throws Exception {
        deployLeaveFlow();
        Session applicant = login("it_lv_a");
        Map<String, Object> requestBody = body(
                "ANNUAL", "2026-12-28", "2026-12-30", "AM", "PM", "并发销假年假", null, null);
        HttpResponse<String> submitted = submit(applicant, requestBody, "lv-conc-cancel-create", DEFAULT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        long applicationId = data(submitted).path("application").path("id").asLong();

        // 模拟审批通过结算完成：APPROVED，frozen 3.0 转入 used 3.0
        jdbc.update("UPDATE biz_leave_apply SET status = 'APPROVED' WHERE id = ?", applicationId);
        jdbc.update("""
                UPDATE leave_balance SET frozen_days = 0.0, used_days = 3.0
                WHERE user_id = ? AND balance_year = 2026
                """, USER_A_ID);

        Map<String, Object> cancelBody = cancelBody("2026-12-29", "AM", "并发销假");
        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                        applicant.accessToken(), cancelBody, DEFAULT_UA, "lv-conc-cancel-a"),
                () -> post(BASE_PATH + "/applications/" + applicationId + "/cancel",
                        applicant.accessToken(), cancelBody, DEFAULT_UA, "lv-conc-cancel-b"));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        long okCount = responses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(okCount).as("同一请假单并发销假只能成功一次").isEqualTo(1);
        HttpResponse<String> winner = responses.stream()
                .filter(r -> r.statusCode() == 200).findFirst().orElseThrow();
        assertThat(data(winner).path("status").asString()).isEqualTo("CLOSED");
        assertThat(data(winner).path("cancelledDays").asDouble()).isEqualTo(1.5);
        HttpResponse<String> loser = responses.stream()
                .filter(r -> r.statusCode() != 200).findFirst().orElseThrow();
        assertThat(loser.statusCode()).as(loser.body()).isEqualTo(409);
        assertThat(json(loser).path("code").asInt()).isEqualTo(40900);

        JsonNode balance = data(get(BASE_PATH + "/balances/me?year=2026", applicant.accessToken()));
        assertThat(balance.path("usedDays").asDouble()).isEqualTo(1.5);
        assertThat(balance.path("frozenDays").asDouble()).isEqualTo(0.0);
        assertThat(balance.path("availableDays").asDouble()).isEqualTo(3.5);
        assertThat(jdbc.queryForObject(
                "SELECT used_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_A_ID)).isEqualByComparingTo("1.5");
        assertThat(jdbc.queryForObject(
                "SELECT cancelled_days FROM biz_leave_apply WHERE id = ?", BigDecimal.class, applicationId))
                .isEqualByComparingTo("1.5");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '办理销假' AND status = 0
                """, Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '办理销假' AND status = 1
                """, Integer.class, USER_A_ID)).isEqualTo(1);
    }

    @Test
    void openApiAndFlywayV6SchemaContractMatchTask52() throws Exception {
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.19.0");
        JsonNode paths = body.path("paths");
        assertThat(paths.has(BASE_PATH + "/applications")).isTrue();
        assertThat(paths.path(BASE_PATH + "/applications").has("post")).isTrue();
        assertThat(paths.path(BASE_PATH + "/applications").has("get")).isTrue();
        assertThat(paths.has(BASE_PATH + "/applications/{id}")).isTrue();
        assertThat(paths.path(BASE_PATH + "/applications/{id}").has("get")).isTrue();
        assertThat(paths.has(BASE_PATH + "/applications/{id}/cancel")).isTrue();
        assertThat(paths.path(BASE_PATH + "/applications/{id}/cancel").has("post")).isTrue();
        assertThat(paths.has(BASE_PATH + "/balances/me")).isTrue();
        assertThat(paths.path(BASE_PATH + "/balances/me").has("get")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '6' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('leave_balance', 'biz_leave_apply', 'biz_leave_apply_detail')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_leave_apply'
                  AND INDEX_NAME = 'uk_biz_leave_apply_no' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_leave_apply'
                  AND INDEX_NAME = 'uk_biz_leave_apply_requester_request' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_leave_apply_detail'
                  AND CONSTRAINT_TYPE = 'FOREIGN KEY' AND CONSTRAINT_NAME = 'fk_biz_leave_apply_detail_apply'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'leave_balance'
                  AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'chk_leave_balance_days'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_leave_apply'
                  AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'chk_biz_leave_apply_status'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_leave_apply'
                  AND COLUMN_NAME IN ('created_by', 'dept_id', 'apply_no', 'process_instance_id')
                """, Integer.class)).isEqualTo(4);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private Deployment deployLeaveFlow() {
        return repositoryService.createDeployment()
                .name(DEPLOYMENT_PREFIX + UUID.randomUUID())
                .addClasspathResource("processes/leaveFlow.bpmn20.xml")
                .deploy();
    }

    private long createSickLeave(Session session, String idempotencyKey) throws Exception {
        HttpResponse<String> response = submit(session, body(
                "SICK", "2026-12-28", "2026-12-28", "AM", "PM", "测试病假", null, null),
                idempotencyKey, DEFAULT_UA);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application").path("id").asLong();
    }

    private HttpResponse<String> approveTask(Session session, String taskId, String idempotencyKey) throws Exception {
        return request("POST", "/api/v1/workflow/tasks/" + taskId + "/approve",
                session.accessToken(), null, DEFAULT_UA, idempotencyKey);
    }

    private Map<String, Object> body(
            String leaveType,
            String startDate,
            String endDate,
            String startPeriod,
            String endPeriod,
            String reason,
            String contactPhone,
            String handoverRemark) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("leaveType", leaveType);
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        if (startPeriod != null) {
            body.put("startPeriod", startPeriod);
        }
        if (endPeriod != null) {
            body.put("endPeriod", endPeriod);
        }
        body.put("reason", reason);
        if (contactPhone != null) {
            body.put("contactPhone", contactPhone);
        }
        if (handoverRemark != null) {
            body.put("handoverRemark", handoverRemark);
        }
        return body;
    }

    private Map<String, Object> cancelBody(String actualEndDate, String actualEndPeriod, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("actualEndDate", actualEndDate);
        if (actualEndPeriod != null) {
            body.put("actualEndPeriod", actualEndPeriod);
        }
        if (reason != null) {
            body.put("reason", reason);
        }
        return body;
    }

    private HttpResponse<String> submit(
            Session session, Map<String, Object> body, String idempotencyKey, String userAgent) throws Exception {
        return request("POST", BASE_PATH + "/applications",
                session == null ? null : session.accessToken(),
                jsonMapper.writeValueAsString(body), userAgent, idempotencyKey);
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id BETWEEN 11000 AND 11099", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_leave_apply_detail d
                LEFT JOIN biz_leave_apply a ON a.id = d.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM leave_balance WHERE user_id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'LV-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE business_key LIKE 'LV-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE business_key LIKE 'LV-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'LV-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ LIKE 'LV-%'", Integer.class)).isZero();
        assertThat(repositoryService.createDeploymentQuery().deploymentNameLike(DEPLOYMENT_PREFIX + "%").count())
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 11000 AND 11099", Integer.class)).isZero();
        Set<String> keys = redis.keys("oa:*");
        assertThat(keys == null || keys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, leader_user_id, sort_order, status, deleted) VALUES
                (?, 0,     '0',             'IT根部门',   'IT_LV_DEPT_11000', ?,     0, 1, 0),
                (?, ?,     '0,11000',       'IT研发部',   'IT_LV_DEPT_11001', ?,     1, 1, 0),
                (?, ?,     '0,11000',       'IT市场部',   'IT_LV_DEPT_11002', ?,     2, 1, 0),
                (?, ?,     '0,11000,11001', 'IT研发一组', 'IT_LV_DEPT_11003', ?,     3, 1, 0)
                """,
                DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_ID, DEPT_ROOT_ID, USER_MANAGER_ID,
                DEPT_MARKET_ID, DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_SUB_ID, DEPT_RD_ID, USER_MANAGER_ID);

        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT请假管理员',   'IT_LV_ADMIN',      4, 0, 1, 0),
                (?, 'IT请假员工',     'IT_LV_EMPLOYEE',   1, 1, 1, 0),
                (?, 'IT部门负责人',   'IT_LV_DEPT_MGR',   2, 2, 1, 0),
                (?, 'IT上级部门负责人', 'IT_LV_DEPT_CHILD', 3, 3, 1, 0),
                (?, 'IT总经理角色',   'GM',               1, 4, 1, 0),
                (?, 'IT无请假权限',   'IT_LV_BASIC',      1, 5, 1, 0)
                """,
                ROLE_ADMIN_ID, ROLE_EMPLOYEE_ID, ROLE_DEPT_MANAGER_ID,
                ROLE_DEPT_CHILD_ID, ROLE_GM_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_lv_admin',     ?, 'IT请假管理员',   ?, 1, 0),
                (?, 'it_lv_a',         ?, 'IT请假员工A',    ?, 1, 0),
                (?, 'it_lv_b',         ?, 'IT请假员工B',    ?, 1, 0),
                (?, 'it_lv_mgr',       ?, 'IT研发部负责人', ?, 1, 0),
                (?, 'it_lv_gm',        ?, 'IT总经理',       ?, 1, 0),
                (?, 'it_lv_c',         ?, 'IT市场部员工C',  ?, 1, 0),
                (?, 'it_lv_basic',     ?, 'IT无权限用户',   ?, 1, 0),
                (?, 'it_lv_sub',       ?, 'IT研发一组员工', ?, 1, 0),
                (?, 'it_lv_childmgr',  ?, 'IT上级负责人',   ?, 1, 0)
                """,
                USER_ADMIN_ID, encodedPassword, DEPT_ROOT_ID,
                USER_A_ID, encodedPassword, DEPT_RD_ID,
                USER_B_ID, encodedPassword, DEPT_RD_ID,
                USER_MANAGER_ID, encodedPassword, DEPT_RD_ID,
                USER_GM_ID, encodedPassword, DEPT_ROOT_ID,
                USER_C_ID, encodedPassword, DEPT_MARKET_ID,
                USER_BASIC_ID, encodedPassword, DEPT_RD_ID,
                USER_SUB_ID, encodedPassword, DEPT_RD_SUB_ID,
                USER_CHILD_MGR_ID, encodedPassword, DEPT_RD_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (11010, 0,     '请假测试目录', 'M', '/leave-test',       NULL,          NULL,                       1, 1, 1, 0),
                (11011, 11010, '请假测试页',   'C', '/leave-test/index', 'applications/index', 'business:leave:view', 1, 1, 1, 0),
                (11012, 11011, '查询请假',     'F', NULL, NULL, 'business:leave:list',    2, 1, 1, 0),
                (11013, 11011, '提交请假',     'F', NULL, NULL, 'business:leave:create',  3, 1, 1, 0),
                (11014, 11011, '办理销假',     'F', NULL, NULL, 'business:leave:cancel',  4, 1, 1, 0),
                (11015, 11011, '同意审批任务', 'F', NULL, NULL, 'workflow:task:approve',  5, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """,
                USER_ADMIN_ID, ROLE_ADMIN_ID,
                USER_A_ID, ROLE_EMPLOYEE_ID,
                USER_B_ID, ROLE_EMPLOYEE_ID,
                USER_MANAGER_ID, ROLE_DEPT_MANAGER_ID,
                USER_GM_ID, ROLE_GM_ID,
                USER_C_ID, ROLE_EMPLOYEE_ID,
                USER_BASIC_ID, ROLE_BASIC_ID,
                USER_SUB_ID, ROLE_EMPLOYEE_ID,
                USER_CHILD_MGR_ID, ROLE_DEPT_CHILD_ID);

        // 管理员：全部菜单与按钮
        for (long menuId = 11010L; menuId <= 11015L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        // 员工：页面 + 查询/提交/销假
        for (long menuId : List.of(11010L, 11011L, 11012L, 11013L, 11014L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_EMPLOYEE_ID, menuId);
        }
        // 部门负责人 / 总经理：查询 + 审批
        for (long roleId : List.of(ROLE_DEPT_MANAGER_ID, ROLE_GM_ID)) {
            for (long menuId : List.of(11010L, 11011L, 11012L, 11015L)) {
                jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, menuId);
            }
        }
        // 上级部门负责人：查询
        for (long menuId : List.of(11010L, 11011L, 11012L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_DEPT_CHILD_ID, menuId);
        }
        // 无权限角色：仅页面占位
        for (long menuId : List.of(11010L, 11011L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_BASIC_ID, menuId);
        }
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM biz_leave_apply WHERE applicant_id BETWEEN 11000 AND 11099 OR created_by BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM leave_balance WHERE user_id BETWEEN 11000 AND 11099");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE business_key LIKE 'LV-%' OR operator_id BETWEEN 11000 AND 11099
                """);
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'LV-%'");
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE business_key LIKE 'LV-%' OR initiator_id BETWEEN 11000 AND 11099
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 11000 AND 11099 OR username LIKE 'it_lv_%' OR user_agent LIKE 'OA-LEAVE-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 11000 AND 11099 OR username LIKE 'it_lv_%' OR user_agent LIKE 'OA-LEAVE-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 11000 AND 11099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 11000 AND 11099");
        Set<String> keys = redis.keys("oa:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, DEFAULT_UA, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String bearerToken) throws Exception {
        return request("GET", path, bearerToken, null, null, null);
    }

    private HttpResponse<String> post(
            String path,
            String bearerToken,
            Object body,
            String userAgent,
            String idempotencyKey) throws Exception {
        String payload = body == null
                ? null
                : body instanceof String text ? text : jsonMapper.writeValueAsString(body);
        return request("POST", path, bearerToken, payload, userAgent, idempotencyKey);
    }

    private HttpResponse<String> request(
            String method,
            String path,
            String bearerToken,
            String body,
            String userAgent,
            String idempotencyKey) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", userAgent == null ? DEFAULT_UA : userAgent);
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
        List<String> values = new ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asString());
        }
        return values;
    }

    private List<Long> ids(JsonNode array) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode item : array) {
            ids.add(item.path("id").asLong());
        }
        return ids;
    }

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private record Session(String accessToken, String refreshToken) {
    }
}