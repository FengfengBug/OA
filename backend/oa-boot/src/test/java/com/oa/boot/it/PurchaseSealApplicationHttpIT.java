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
 * 采购/用印申请真实 HTTP 集成测试（Task5.4，默认不随单元测试执行）。
 *
 * <p>覆盖：采购主子表落库与「数量×单价」金额汇总、归档编号预分配、幂等重放、操作日志与参数校验；
 * 采购/用印流程真实 Flowable 多实例财务会签（全部同意才推进）、金额阈值分支（&gt;50000 追加总经理审批、
 * 恰好 50000 不追加）、HTTP 审批（部门负责人 → 财务会签 2 人 → 总经理）与年度边界；用印申请字段校验、
 * 流程失败整体回滚与同键重试；数据权限（SELF/DEPT/DEPT_AND_CHILD/ALL）与过滤分页；OpenAPI v0.19.0
 * 与 Flyway V8/表结构/唯一索引/FK CASCADE/CHECK/流程变量 LIST 类型契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class PurchaseSealApplicationHttpIT {

    private static final long DEPT_ROOT_ID = 13000L;
    private static final long DEPT_RD_ID = 13001L;
    private static final long DEPT_MARKET_ID = 13002L;
    private static final long DEPT_RD_SUB_ID = 13003L;

    private static final long ROLE_ADMIN_ID = 13000L;
    private static final long ROLE_EMPLOYEE_ID = 13001L;
    private static final long ROLE_DEPT_MANAGER_ID = 13002L;
    private static final long ROLE_DEPT_CHILD_ID = 13003L;
    private static final long ROLE_FINANCE_ID = 13004L;
    private static final long ROLE_GM_ID = 13005L;
    private static final long ROLE_BASIC_ID = 13006L;

    private static final long USER_ADMIN_ID = 13000L;
    private static final long USER_A_ID = 13001L;
    private static final long USER_B_ID = 13002L;
    private static final long USER_MANAGER_ID = 13003L;
    private static final long USER_FIN1_ID = 13004L;
    private static final long USER_FIN2_ID = 13005L;
    private static final long USER_GM_ID = 13006L;
    private static final long USER_C_ID = 13007L;
    private static final long USER_BASIC_ID = 13008L;
    private static final long USER_SUB_ID = 13009L;
    private static final long USER_CHILD_MGR_ID = 13010L;

    private static final String PURCHASE_PATH = "/api/v1/purchases";
    private static final String SEAL_PATH = "/api/v1/seals";
    private static final String DEFAULT_UA = "OA-PS-IT/1.0";
    private static final String AUDIT_UA = "OA-PS-IT/AUDIT";
    private static final String DEPLOYMENT_PREFIX = "OA-PS-IT-";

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
        rawPassword = "ProcurementIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void purchaseSubmitAggregatesItemsStartsDeptTaskAndReplaysIdempotently() throws Exception {
        deployFlow("processes/purchaseFlow.bpmn20.xml");
        Session a = login("it_ps_a");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", " 研发部新员工笔记本采购 ");
        body.put("remark", " 季度预算内 ");
        // 故意传入错误总金额，服务端必须忽略并按明细「数量×单价」汇总
        body.put("totalAmount", new BigDecimal("1.00"));
        body.put("items", List.of(
                purchaseItem(" 笔记本电脑 ", " 32G/1TB ", " 台 ",
                        new BigDecimal("2"), new BigDecimal("6800"), " 新员工配置 "),
                purchaseItem("扩展坞", null, "个",
                        new BigDecimal("3"), new BigDecimal("1000.50"), null)));

        HttpResponse<String> submitted = submitPurchase(a, body, "ps-p-1", AUDIT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        JsonNode submitData = data(submitted);
        assertThat(submitData.path("idempotentReplay").asBoolean()).isFalse();
        JsonNode application = submitData.path("application");
        long applicationId = application.path("id").asLong();
        String applyNo = application.path("applyNo").asString();
        String archiveNo = application.path("archiveNo").asString();
        String processInstanceId = application.path("processInstanceId").asString();
        assertThat(applicationId).isPositive();
        assertThat(applyNo).matches("^PO-\\d{8}-[0-9A-F]{8}$");
        assertThat(archiveNo).isEqualTo("ARC-" + applyNo).matches("^ARC-PO-\\d{8}-[0-9A-F]{8}$");
        assertThat(processInstanceId).isNotBlank();
        assertThat(application.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(application.path("applicantName").asString()).isEqualTo("IT采购员工A");
        assertThat(application.path("deptId").asLong()).isEqualTo(DEPT_RD_ID);
        assertThat(application.path("deptName").asString()).isEqualTo("IT研发部");
        assertThat(application.path("title").asString()).isEqualTo("研发部新员工笔记本采购");
        assertThat(application.path("remark").asString()).isEqualTo("季度预算内");
        assertThat(new BigDecimal(application.path("totalAmount").asString())).isEqualByComparingTo("16601.50");
        assertThat(application.path("status").asString()).isEqualTo("RUNNING");
        assertThat(application.path("processDefinitionKey").asString()).isEqualTo("purchaseFlow");
        assertThat(application.path("archivedAt").isNull()).isTrue();
        assertThat(application.path("items")).hasSize(2);
        JsonNode item0 = application.path("items").get(0);
        assertThat(item0.path("itemName").asString()).isEqualTo("笔记本电脑");
        assertThat(item0.path("specification").asString()).isEqualTo("32G/1TB");
        assertThat(item0.path("unit").asString()).isEqualTo("台");
        assertThat(new BigDecimal(item0.path("quantity").asString())).isEqualByComparingTo("2.00");
        assertThat(new BigDecimal(item0.path("unitPrice").asString())).isEqualByComparingTo("6800.00");
        assertThat(new BigDecimal(item0.path("amount").asString())).isEqualByComparingTo("13600.00");
        assertThat(item0.path("remark").asString()).isEqualTo("新员工配置");
        JsonNode item1 = application.path("items").get(1);
        assertThat(item1.path("itemName").asString()).isEqualTo("扩展坞");
        assertThat(item1.path("specification").isNull()).isTrue();
        assertThat(new BigDecimal(item1.path("amount").asString())).isEqualByComparingTo("3001.50");

        // 数据库主子表与归档编号
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT total_amount, archive_no, status, request_id, archived_at FROM biz_purchase_apply WHERE id = ?",
                applicationId);
        assertThat((BigDecimal) row.get("total_amount")).isEqualByComparingTo("16601.50");
        assertThat(row.get("archive_no")).isEqualTo(archiveNo);
        assertThat(row.get("status")).isEqualTo("RUNNING");
        assertThat(row.get("request_id")).isEqualTo("ps-p-1");
        assertThat(row.get("archived_at")).isNull();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_purchase_item WHERE apply_id = ? AND sort_order IN (0, 1)
                """, Integer.class, applicationId)).isEqualTo(2);

        // 工作流业务绑定与变量快照（含 LIST 类型财务会签审批人列表）
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_business_binding
                WHERE business_key = ? AND business_type = 'purchase' AND form_key = 'purchaseForm'
                  AND process_definition_key = 'purchaseFlow' AND process_status = 'RUNNING'
                """, Integer.class, applyNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT variable_type FROM wf_process_variable WHERE business_key = ? AND variable_key = 'financeApprovers'
                """, String.class, applyNo)).isEqualTo("LIST");
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'financeApprovers'
                """, String.class, applyNo)).isEqualTo(USER_FIN1_ID + "," + USER_FIN2_ID);
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'amount'
                """, String.class, applyNo)).satisfies(value ->
                assertThat(new BigDecimal(value)).isEqualByComparingTo("16601.50"));
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'highAmount'
                """, String.class, applyNo)).isEqualTo("false");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_process_variable WHERE business_key = ? AND variable_key = 'gmApprover'
                """, Integer.class, applyNo)).isZero();

        // Flowable 运行时：部门负责人任务，财务会签审批人列表作为集合变量
        ProcessInstance runtime = runtimeService.createProcessInstanceQuery()
                .processInstanceBusinessKey(applyNo).singleResult();
        assertThat(runtime).isNotNull();
        assertThat(runtime.getId()).isEqualTo(processInstanceId);
        assertThat(runtime.getStartUserId()).isEqualTo(Long.toString(USER_A_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "highAmount")).isEqualTo(Boolean.FALSE);
        assertThat(runtimeService.getVariable(processInstanceId, "deptApprover"))
                .isEqualTo(Long.toString(USER_MANAGER_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "formKey")).isEqualTo("purchaseForm");
        assertThat(asStringList(runtimeService.getVariable(processInstanceId, "financeApprovers")))
                .containsExactly(Long.toString(USER_FIN1_ID), Long.toString(USER_FIN2_ID));
        List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        assertThat(activeTasks).hasSize(1);
        assertThat(activeTasks.get(0).getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(activeTasks.get(0).getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));

        // 相同 Idempotency-Key 重放：返回首次结果，不重复落库/启动流程
        HttpResponse<String> replayed = submitPurchase(a, body, "ps-p-1", AUDIT_UA);
        assertThat(replayed.statusCode()).as(replayed.body()).isEqualTo(200);
        JsonNode replayData = data(replayed);
        assertThat(replayData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(replayData.path("application").path("id").asLong()).isEqualTo(applicationId);
        assertThat(replayData.path("application").path("applyNo").asString()).isEqualTo(applyNo);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_item WHERE apply_id = ?", Integer.class, applicationId)).isEqualTo(2);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(applyNo).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, applyNo)).isEqualTo(1);

        // 参数校验（Bean Validation）与幂等键领域校验：拒绝且不落库
        Map<String, Object> emptyItems = new LinkedHashMap<>();
        emptyItems.put("title", "空明细");
        emptyItems.put("items", List.of());
        HttpResponse<String> empty = submitPurchase(a, emptyItems, "ps-bad-1", DEFAULT_UA);
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(json(empty).path("code").asInt()).isEqualTo(40001);

        Map<String, Object> badScale = purchaseBody("三位小数数量", List.of(purchaseItem(
                "物品", null, "个", new BigDecimal("1.005"), new BigDecimal("10.00"), null)));
        HttpResponse<String> badScaleResp = submitPurchase(a, badScale, "ps-bad-2", DEFAULT_UA);
        assertThat(badScaleResp.statusCode()).isEqualTo(400);
        assertThat(json(badScaleResp).path("code").asInt()).isEqualTo(40001);

        Map<String, Object> blankTitle = purchaseBody(" ", List.of(purchaseItem(
                "物品", null, "个", BigDecimal.ONE, BigDecimal.TEN, null)));
        HttpResponse<String> blankTitleResp = submitPurchase(a, blankTitle, "ps-bad-3", DEFAULT_UA);
        assertThat(blankTitleResp.statusCode()).isEqualTo(400);
        assertThat(json(blankTitleResp).path("code").asInt()).isEqualTo(40001);

        HttpResponse<String> badKey = submitPurchase(a, body, "bad key!", DEFAULT_UA);
        assertThat(badKey.statusCode()).isEqualTo(400);
        assertThat(json(badKey).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badKey).path("message").asString())
                .isEqualTo("幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);

        // 提交成功操作日志
        Map<String, Object> submitLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri, status, error_msg, user_agent
                FROM sys_oper_log WHERE user_id = ? AND operation = '提交采购申请' AND status = 1
                ORDER BY id DESC LIMIT 1
                """, USER_A_ID);
        assertThat(submitLog.get("module")).isEqualTo("采购管理");
        assertThat(submitLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(submitLog.get("request_method")).isEqualTo("POST");
        assertThat(submitLog.get("request_uri")).isEqualTo(PURCHASE_PATH + "/applications");
        assertThat(submitLog.get("error_msg")).isNull();
        assertThat(submitLog.get("user_agent")).isEqualTo(AUDIT_UA);
    }

    @Test
    void purchaseHighAmountRunsUnanimousFinanceCountersignThenGmAndExactThresholdSkipsGm() throws Exception {
        deployFlow("processes/purchaseFlow.bpmn20.xml");
        Session a = login("it_ps_a");
        Session manager = login("it_ps_mgr");
        Session fin1 = login("it_ps_fin1");
        Session fin2 = login("it_ps_fin2");
        Session gm = login("it_ps_gm");

        // 1) 大额采购：50000.01 > 阈值，部门负责人 → 财务 2 人会签（全部同意）→ 总经理审批
        Map<String, Object> highBody = purchaseBody("大额服务器采购", List.of(purchaseItem(
                "服务器", "双路", "台", new BigDecimal("1"), new BigDecimal("50000.01"), null)));
        HttpResponse<String> highResp = submitPurchase(a, highBody, "ps-high-1", AUDIT_UA);
        assertThat(highResp.statusCode()).as(highResp.body()).isEqualTo(200);
        JsonNode highApp = data(highResp).path("application");
        String highNo = highApp.path("applyNo").asString();
        String highPid = highApp.path("processInstanceId").asString();
        assertThat(new BigDecimal(highApp.path("totalAmount").asString())).isEqualByComparingTo("50000.01");
        assertThat(runtimeService.getVariable(highPid, "highAmount")).isEqualTo(Boolean.TRUE);
        assertThat(runtimeService.getVariable(highPid, "gmApprover")).isEqualTo(Long.toString(USER_GM_ID));
        assertThat(asStringList(runtimeService.getVariable(highPid, "financeApprovers")))
                .containsExactly(Long.toString(USER_FIN1_ID), Long.toString(USER_FIN2_ID));
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'gmApprover'
                """, String.class, highNo)).isEqualTo(Long.toString(USER_GM_ID));

        Task highDeptTask = singleActiveTask(highPid, "deptApprove");
        assertThat(highDeptTask.getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));
        JsonNode afterDept = approveTask(manager, highDeptTask.getId(), "部门同意");
        assertThat(afterDept.path("processEnded").asBoolean()).isFalse();
        assertThat(afterDept.path("status").asString()).isEqualTo("APPROVED");
        assertThat(afterDept.path("activeTaskIds")).hasSize(2);

        List<Task> financeTasks = taskService.createTaskQuery().processInstanceId(highPid).list();
        assertThat(financeTasks).hasSize(2);
        assertThat(financeTasks).allSatisfy(task ->
                assertThat(task.getTaskDefinitionKey()).isEqualTo("financeCountersign"));
        Task fin1Task = financeTasks.stream()
                .filter(t -> Long.toString(USER_FIN1_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        Task fin2Task = financeTasks.stream()
                .filter(t -> Long.toString(USER_FIN2_ID).equals(t.getAssignee())).findFirst().orElseThrow();

        // 财务会签第一人同意：流程不推进，仍需第二人同意
        JsonNode afterFin1 = approveTask(fin1, fin1Task.getId(), "财务1同意");
        assertThat(afterFin1.path("processEnded").asBoolean()).isFalse();
        assertThat(afterFin1.path("activeTaskIds")).hasSize(1);
        assertThat(taskService.createTaskQuery().processInstanceId(highPid).list())
                .extracting(Task::getAssignee).containsExactly(Long.toString(USER_FIN2_ID));
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(highPid).count()).isEqualTo(1);

        // 财务会签第二人同意：会签全部完成，进入总经理审批
        JsonNode afterFin2 = approveTask(fin2, fin2Task.getId(), "财务2同意");
        assertThat(afterFin2.path("processEnded").asBoolean()).isFalse();
        assertThat(afterFin2.path("activeTaskIds")).hasSize(1);
        Task gmTask = singleActiveTask(highPid, "gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo(Long.toString(USER_GM_ID));

        JsonNode afterGm = approveTask(gm, gmTask.getId(), "总经理同意");
        assertThat(afterGm.path("processEnded").asBoolean()).isTrue();
        assertThat(afterGm.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(afterGm.path("activeTaskIds")).isEmpty();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(highPid).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT process_status FROM wf_business_binding WHERE business_key = ?", String.class, highNo))
                .isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject(
                "SELECT finished_at IS NOT NULL FROM wf_business_binding WHERE business_key = ?", Boolean.class, highNo))
                .isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE business_key = ? AND action = 'APPROVE'",
                Integer.class, highNo)).isEqualTo(4);
        assertThat(jdbc.queryForList("""
                SELECT operator_id FROM biz_approval_record
                WHERE business_key = ? AND action = 'APPROVE' ORDER BY id ASC
                """, Long.class, highNo))
                .containsExactly(USER_MANAGER_ID, USER_FIN1_ID, USER_FIN2_ID, USER_GM_ID);
        // Task5.5 审批终态回调：全部通过后采购单自动更新为 APPROVED 并写入归档时间
        assertThat(jdbc.queryForObject(
                "SELECT status FROM biz_purchase_apply WHERE apply_no = ?", String.class, highNo))
                .isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject(
                "SELECT archived_at FROM biz_purchase_apply WHERE apply_no = ?", Object.class, highNo)).isNotNull();

        // 2) 恰好 50000.00：不进入总经理审批，财务会签全部同意后直接结束
        Map<String, Object> edgeBody = purchaseBody("恰好五万采购", List.of(purchaseItem(
                "设备", null, "台", new BigDecimal("1"), new BigDecimal("50000.00"), null)));
        HttpResponse<String> edgeResp = submitPurchase(a, edgeBody, "ps-edge-1", DEFAULT_UA);
        assertThat(edgeResp.statusCode()).as(edgeResp.body()).isEqualTo(200);
        JsonNode edgeApp = data(edgeResp).path("application");
        String edgeNo = edgeApp.path("applyNo").asString();
        String edgePid = edgeApp.path("processInstanceId").asString();
        assertThat(runtimeService.getVariable(edgePid, "highAmount")).isEqualTo(Boolean.FALSE);
        assertThat(runtimeService.getVariable(edgePid, "gmApprover")).isNull();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_process_variable WHERE business_key = ? AND variable_key = 'gmApprover'
                """, Integer.class, edgeNo)).isZero();

        approveTask(manager, singleActiveTask(edgePid, "deptApprove").getId(), "部门同意");
        List<Task> edgeFinanceTasks = taskService.createTaskQuery().processInstanceId(edgePid).list();
        assertThat(edgeFinanceTasks).hasSize(2);
        Task edgeFin1 = edgeFinanceTasks.stream()
                .filter(t -> Long.toString(USER_FIN1_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        Task edgeFin2 = edgeFinanceTasks.stream()
                .filter(t -> Long.toString(USER_FIN2_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        JsonNode edgeAfterFin1 = approveTask(fin1, edgeFin1.getId(), "财务1同意");
        assertThat(edgeAfterFin1.path("processEnded").asBoolean()).isFalse();
        JsonNode edgeAfterFin2 = approveTask(fin2, edgeFin2.getId(), "财务2同意");
        assertThat(edgeAfterFin2.path("processEnded").asBoolean()).isTrue();
        assertThat(edgeAfterFin2.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(taskService.createTaskQuery().processInstanceId(edgePid).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(edgePid).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT process_status FROM wf_business_binding WHERE business_key = ?", String.class, edgeNo))
                .isEqualTo("COMPLETED");

        // 3) 财务有效审批人不足 2 人：拒绝发起且不落库
        jdbc.update("UPDATE sys_user SET status = 0 WHERE id = ?", USER_FIN2_ID);
        long before = jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Long.class, USER_A_ID);
        Map<String, Object> missingBody = purchaseBody("会签人数不足", List.of(purchaseItem(
                "显示器", null, "台", new BigDecimal("1"), new BigDecimal("100.00"), null)));
        HttpResponse<String> missing = submitPurchase(a, missingBody, "ps-missing-1", DEFAULT_UA);
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(json(missing).path("code").asInt()).isEqualTo(40000);
        assertThat(json(missing).path("message").asString())
                .isEqualTo("未找到足够的财务会签审批人（角色 FINANCE，至少需要 2 名有效用户且不含申请人）");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Long.class, USER_A_ID))
                .isEqualTo(before);
    }

    @Test
    void concurrentFinanceCountersignApprovalsAllSucceedAndAdvanceOnce() throws Exception {
        deployFlow("processes/purchaseFlow.bpmn20.xml");
        Session applicant = login("it_ps_a");
        Session manager = login("it_ps_mgr");
        Session fin1 = login("it_ps_fin1");
        Session fin2 = login("it_ps_fin2");
        Session gm = login("it_ps_gm");

        Map<String, Object> highBody = purchaseBody("并发会签大额采购", List.of(purchaseItem(
                "服务器", "双路", "台", new BigDecimal("1"), new BigDecimal("50000.01"), null)));
        HttpResponse<String> submitted = submitPurchase(applicant, highBody, "ps-conc-high-1", AUDIT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        JsonNode application = data(submitted).path("application");
        String applyNo = application.path("applyNo").asString();
        String pid = application.path("processInstanceId").asString();

        Task deptTask = singleActiveTask(pid, "deptApprove");
        JsonNode afterDept = approveTask(manager, deptTask.getId(), "部门同意");
        assertThat(afterDept.path("activeTaskIds")).hasSize(2);
        List<Task> financeTasks = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(financeTasks).hasSize(2);
        Task fin1Task = financeTasks.stream()
                .filter(t -> Long.toString(USER_FIN1_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        Task fin2Task = financeTasks.stream()
                .filter(t -> Long.toString(USER_FIN2_ID).equals(t.getAssignee())).findFirst().orElseThrow();

        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> request("POST", "/api/v1/workflow/tasks/" + fin1Task.getId() + "/approve",
                        fin1.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "财务1并发同意")),
                        DEFAULT_UA, "ps-conc-fin1"),
                () -> request("POST", "/api/v1/workflow/tasks/" + fin2Task.getId() + "/approve",
                        fin2.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", "财务2并发同意")),
                        DEFAULT_UA, "ps-conc-fin2"));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);
        for (HttpResponse<String> response : responses) {
            assertThat(response.statusCode()).as("财务会签并发同意应全部成功: %s", response.body()).isEqualTo(200);
            JsonNode body = data(response);
            assertThat(body.path("idempotentReplay").asBoolean()).isFalse();
            assertThat(body.path("processEnded").asBoolean()).isFalse();
            assertThat(body.path("processInstanceId").asString()).isEqualTo(pid);
        }

        List<Task> afterCountersign = taskService.createTaskQuery().processInstanceId(pid).list();
        assertThat(afterCountersign).hasSize(1);
        Task gmTask = afterCountersign.get(0);
        assertThat(gmTask.getTaskDefinitionKey()).isEqualTo("gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo(Long.toString(USER_GM_ID));
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_COMMENT WHERE PROC_INST_ID_ = ? AND TYPE_ = 'approve'",
                Integer.class, pid)).isEqualTo(3);
        assertThat(jdbc.queryForList("""
                SELECT operator_id FROM biz_approval_record
                WHERE business_key = ? AND action = 'APPROVE' ORDER BY id ASC
                """, Long.class, applyNo))
                .containsExactly(USER_MANAGER_ID, USER_FIN1_ID, USER_FIN2_ID);

        JsonNode afterGm = approveTask(gm, gmTask.getId(), "总经理同意");
        assertThat(afterGm.path("processEnded").asBoolean()).isTrue();
        assertThat(afterGm.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT process_status FROM wf_business_binding WHERE business_key = ?", String.class, applyNo))
                .isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject(
                "SELECT status FROM biz_purchase_apply WHERE apply_no = ?", String.class, applyNo))
                .isEqualTo("APPROVED");
        assertThat(jdbc.queryForObject(
                "SELECT archived_at FROM biz_purchase_apply WHERE apply_no = ?", Object.class, applyNo)).isNotNull();
    }

    @Test
    void sealSubmitStartsCountersignFlowWithThresholdBranchAndArchiveNo() throws Exception {
        deployFlow("processes/sealFlow.bpmn20.xml");
        Session a = login("it_ps_a");
        Session manager = login("it_ps_mgr");
        Session fin1 = login("it_ps_fin1");
        Session fin2 = login("it_ps_fin2");
        Session gm = login("it_ps_gm");

        String useDate = LocalDate.now().plusDays(2).toString();
        Map<String, Object> lowBody = new LinkedHashMap<>();
        lowBody.put("title", " 年度技术服务合同用印 ");
        lowBody.put("sealType", " contract ");
        lowBody.put("documentName", " 年度技术服务合同.pdf ");
        lowBody.put("copies", 2);
        lowBody.put("useDate", useDate);
        lowBody.put("contractAmount", new BigDecimal("10000.5"));
        lowBody.put("counterparty", " 上海某科技公司 ");
        lowBody.put("remark", " 一式两份 ");

        HttpResponse<String> submitted = submitSeal(a, lowBody, "ps-s-1", AUDIT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        JsonNode submitData = data(submitted);
        assertThat(submitData.path("idempotentReplay").asBoolean()).isFalse();
        JsonNode application = submitData.path("application");
        long applicationId = application.path("id").asLong();
        String applyNo = application.path("applyNo").asString();
        String archiveNo = application.path("archiveNo").asString();
        String processInstanceId = application.path("processInstanceId").asString();
        assertThat(applicationId).isPositive();
        assertThat(applyNo).matches("^SL-\\d{8}-[0-9A-F]{8}$");
        assertThat(archiveNo).isEqualTo("ARC-" + applyNo).matches("^ARC-SL-\\d{8}-[0-9A-F]{8}$");
        assertThat(processInstanceId).isNotBlank();
        assertThat(application.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(application.path("applicantName").asString()).isEqualTo("IT采购员工A");
        assertThat(application.path("deptId").asLong()).isEqualTo(DEPT_RD_ID);
        assertThat(application.path("deptName").asString()).isEqualTo("IT研发部");
        assertThat(application.path("title").asString()).isEqualTo("年度技术服务合同用印");
        assertThat(application.path("sealType").asString()).isEqualTo("CONTRACT");
        assertThat(application.path("documentName").asString()).isEqualTo("年度技术服务合同.pdf");
        assertThat(application.path("copies").asInt()).isEqualTo(2);
        assertThat(application.path("useDate").asString()).isEqualTo(useDate);
        assertThat(new BigDecimal(application.path("contractAmount").asString())).isEqualByComparingTo("10000.50");
        assertThat(application.path("counterparty").asString()).isEqualTo("上海某科技公司");
        assertThat(application.path("remark").asString()).isEqualTo("一式两份");
        assertThat(application.path("status").asString()).isEqualTo("RUNNING");
        assertThat(application.path("processDefinitionKey").asString()).isEqualTo("sealFlow");
        assertThat(application.path("archivedAt").isNull()).isTrue();

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE id = ? AND archive_no = ? AND contract_amount = 10000.50",
                Integer.class, applicationId, archiveNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_business_binding
                WHERE business_key = ? AND business_type = 'seal' AND form_key = 'sealForm'
                  AND process_definition_key = 'sealFlow' AND process_status = 'RUNNING'
                """, Integer.class, applyNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'financeApprovers'
                """, String.class, applyNo)).isEqualTo(USER_FIN1_ID + "," + USER_FIN2_ID);
        assertThat(jdbc.queryForObject("""
                SELECT variable_type FROM wf_process_variable WHERE business_key = ? AND variable_key = 'financeApprovers'
                """, String.class, applyNo)).isEqualTo("LIST");
        assertThat(runtimeService.getVariable(processInstanceId, "highAmount")).isEqualTo(Boolean.FALSE);
        assertThat(runtimeService.getVariable(processInstanceId, "gmApprover")).isNull();
        assertThat(runtimeService.getVariable(processInstanceId, "sealType")).isEqualTo("CONTRACT");
        assertThat(runtimeService.getVariable(processInstanceId, "documentName")).isEqualTo("年度技术服务合同.pdf");

        // 幂等重放
        HttpResponse<String> replay = submitSeal(a, lowBody, "ps-s-1", AUDIT_UA);
        assertThat(replay.statusCode()).as(replay.body()).isEqualTo(200);
        assertThat(data(replay).path("idempotentReplay").asBoolean()).isTrue();
        assertThat(data(replay).path("application").path("id").asLong()).isEqualTo(applicationId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);

        // 低额用印：部门负责人 → 财务会签 2 人 → 直接结束
        approveTask(manager, singleActiveTask(processInstanceId, "deptApprove").getId(), "部门同意");
        List<Task> lowFinance = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        assertThat(lowFinance).hasSize(2);
        Task lowFin1 = lowFinance.stream()
                .filter(t -> Long.toString(USER_FIN1_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        Task lowFin2 = lowFinance.stream()
                .filter(t -> Long.toString(USER_FIN2_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        assertThat(approveTask(fin1, lowFin1.getId(), "财务1同意").path("processEnded").asBoolean()).isFalse();
        JsonNode lowEnd = approveTask(fin2, lowFin2.getId(), "财务2同意");
        assertThat(lowEnd.path("processEnded").asBoolean()).isTrue();
        assertThat(lowEnd.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).count()).isZero();

        // 大额用印（50000.01）：部门负责人 → 财务会签 2 人 → 总经理审批
        Map<String, Object> highBody = new LinkedHashMap<>();
        highBody.put("title", "大额采购框架协议用印");
        highBody.put("sealType", "CONTRACT");
        highBody.put("documentName", "采购框架协议.pdf");
        highBody.put("copies", 3);
        highBody.put("useDate", useDate);
        highBody.put("contractAmount", new BigDecimal("50000.01"));
        highBody.put("counterparty", "供应商A");
        HttpResponse<String> highResp = submitSeal(a, highBody, "ps-s-2", AUDIT_UA);
        assertThat(highResp.statusCode()).as(highResp.body()).isEqualTo(200);
        JsonNode highApp = data(highResp).path("application");
        String highPid = highApp.path("processInstanceId").asString();
        assertThat(runtimeService.getVariable(highPid, "highAmount")).isEqualTo(Boolean.TRUE);
        assertThat(runtimeService.getVariable(highPid, "gmApprover")).isEqualTo(Long.toString(USER_GM_ID));

        approveTask(manager, singleActiveTask(highPid, "deptApprove").getId(), "部门同意");
        List<Task> highFinance = taskService.createTaskQuery().processInstanceId(highPid).list();
        assertThat(highFinance).hasSize(2);
        Task highFin1 = highFinance.stream()
                .filter(t -> Long.toString(USER_FIN1_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        Task highFin2 = highFinance.stream()
                .filter(t -> Long.toString(USER_FIN2_ID).equals(t.getAssignee())).findFirst().orElseThrow();
        approveTask(fin1, highFin1.getId(), "财务1同意");
        JsonNode afterHighFinance = approveTask(fin2, highFin2.getId(), "财务2同意");
        assertThat(afterHighFinance.path("processEnded").asBoolean()).isFalse();
        Task gmTask = singleActiveTask(highPid, "gmApprove");
        assertThat(gmTask.getAssignee()).isEqualTo(Long.toString(USER_GM_ID));
        JsonNode highEnd = approveTask(gm, gmTask.getId(), "总经理同意");
        assertThat(highEnd.path("processEnded").asBoolean()).isTrue();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(highPid).count()).isZero();

        // 非合同类用印：合同金额省略按 0.00，恰好 50000.00 也不触发总经理
        Map<String, Object> zeroBody = new LinkedHashMap<>();
        zeroBody.put("title", "在职证明用印");
        zeroBody.put("sealType", "hr");
        zeroBody.put("documentName", "在职证明.docx");
        zeroBody.put("copies", 1);
        zeroBody.put("useDate", useDate);
        HttpResponse<String> zeroResp = submitSeal(a, zeroBody, "ps-s-3", DEFAULT_UA);
        assertThat(zeroResp.statusCode()).as(zeroResp.body()).isEqualTo(200);
        JsonNode zeroApp = data(zeroResp).path("application");
        assertThat(new BigDecimal(zeroApp.path("contractAmount").asString())).isEqualByComparingTo("0.00");
        assertThat(zeroApp.path("counterparty").isNull()).isTrue();
        assertThat(zeroApp.path("remark").isNull()).isTrue();
        assertThat(runtimeService.getVariable(zeroApp.path("processInstanceId").asString(), "highAmount"))
                .isEqualTo(Boolean.FALSE);

        // 字段领域校验：用印日期早于今天 / 非法印章类型 → 40000；Bean Validation → 40001
        Map<String, Object> pastBody = new LinkedHashMap<>(zeroBody);
        pastBody.put("useDate", LocalDate.now().minusDays(1).toString());
        HttpResponse<String> pastResp = submitSeal(a, pastBody, "ps-s-bad-1", DEFAULT_UA);
        assertThat(pastResp.statusCode()).isEqualTo(400);
        assertThat(json(pastResp).path("code").asInt()).isEqualTo(40000);
        assertThat(json(pastResp).path("message").asString()).isEqualTo("用印日期不能早于今天");

        Map<String, Object> badTypeBody = new LinkedHashMap<>(zeroBody);
        badTypeBody.put("sealType", "STAMP");
        HttpResponse<String> badTypeResp = submitSeal(a, badTypeBody, "ps-s-bad-2", DEFAULT_UA);
        assertThat(badTypeResp.statusCode()).isEqualTo(400);
        assertThat(json(badTypeResp).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badTypeResp).path("message").asString())
                .isEqualTo("用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER");

        Map<String, Object> badCopies = new LinkedHashMap<>(zeroBody);
        badCopies.put("copies", 0);
        HttpResponse<String> badCopiesResp = submitSeal(a, badCopies, "ps-s-bad-3", DEFAULT_UA);
        assertThat(badCopiesResp.statusCode()).isEqualTo(400);
        assertThat(json(badCopiesResp).path("code").asInt()).isEqualTo(40001);

        Map<String, Object> badScale = new LinkedHashMap<>(zeroBody);
        badScale.put("contractAmount", new BigDecimal("100.005"));
        HttpResponse<String> badScaleResp = submitSeal(a, badScale, "ps-s-bad-4", DEFAULT_UA);
        assertThat(badScaleResp.statusCode()).isEqualTo(400);
        assertThat(json(badScaleResp).path("code").asInt()).isEqualTo(40001);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(3);

        Map<String, Object> log = jdbc.queryForMap("""
                SELECT module, operation, oper_type, request_method, request_uri, status, user_agent
                FROM sys_oper_log WHERE user_id = ? AND operation = '提交用印申请' AND status = 1
                ORDER BY id ASC LIMIT 1
                """, USER_A_ID);
        assertThat(log.get("module")).isEqualTo("用印管理");
        assertThat(log.get("oper_type")).isEqualTo("CREATE");
        assertThat(log.get("request_method")).isEqualTo("POST");
        assertThat(log.get("request_uri")).isEqualTo(SEAL_PATH + "/applications");
        assertThat(log.get("user_agent")).isEqualTo(AUDIT_UA);
    }

    @Test
    void workflowStartFailureRollsBackPurchaseAndSealThenSameKeyRetrySucceeds() throws Exception {
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey("purchaseFlow").count()).isZero();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey("sealFlow").count()).isZero();
        Session a = login("it_ps_a");

        Map<String, Object> purchaseBody = purchaseBody("流程未部署回滚", List.of(purchaseItem(
                "办公椅", null, "把", BigDecimal.ONE, new BigDecimal("100.00"), null)));
        HttpResponse<String> failedPurchase = submitPurchase(a, purchaseBody, "ps-rollback-p", AUDIT_UA);
        assertThat(failedPurchase.statusCode()).isEqualTo(404);
        assertThat(json(failedPurchase).path("code").asInt()).isEqualTo(40400);
        assertThat(json(failedPurchase).path("message").asString()).contains("流程定义");

        Map<String, Object> sealBody = new LinkedHashMap<>();
        sealBody.put("title", "流程未部署用印");
        sealBody.put("sealType", "OFFICIAL");
        sealBody.put("documentName", "文件.pdf");
        sealBody.put("copies", 1);
        sealBody.put("useDate", LocalDate.now().plusDays(1).toString());
        HttpResponse<String> failedSeal = submitSeal(a, sealBody, "ps-rollback-s", AUDIT_UA);
        assertThat(failedSeal.statusCode()).isEqualTo(404);
        assertThat(json(failedSeal).path("code").asInt()).isEqualTo(40400);
        assertThat(json(failedSeal).path("message").asString()).contains("流程定义");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_item WHERE apply_id NOT IN (SELECT id FROM biz_purchase_apply)",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'PO-%' OR BUSINESS_KEY_ LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation IN ('提交采购申请', '提交用印申请') AND status = 0
                """, Integer.class, USER_A_ID)).isEqualTo(2);

        // 部署流程后用同一幂等键重试：失败请求未占用幂等键，均成功且不重复
        deployFlow("processes/purchaseFlow.bpmn20.xml");
        deployFlow("processes/sealFlow.bpmn20.xml");
        HttpResponse<String> retriedPurchase = submitPurchase(a, purchaseBody, "ps-rollback-p", AUDIT_UA);
        assertThat(retriedPurchase.statusCode()).as(retriedPurchase.body()).isEqualTo(200);
        assertThat(data(retriedPurchase).path("idempotentReplay").asBoolean()).isFalse();
        assertThat(data(retriedPurchase).path("application").path("archiveNo").asString()).startsWith("ARC-PO-");
        HttpResponse<String> retriedSeal = submitSeal(a, sealBody, "ps-rollback-s", AUDIT_UA);
        assertThat(retriedSeal.statusCode()).as(retriedSeal.body()).isEqualTo(200);
        assertThat(data(retriedSeal).path("idempotentReplay").asBoolean()).isFalse();
        assertThat(data(retriedSeal).path("application").path("archiveNo").asString()).startsWith("ARC-SL-");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'PO-%'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'SL-%'", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation IN ('提交采购申请', '提交用印申请') AND status = 1
                """, Integer.class, USER_A_ID)).isEqualTo(2);
    }

    @Test
    void dataPermissionsAndPermissionsFilterPurchaseAndSealQueries() throws Exception {
        deployFlow("processes/purchaseFlow.bpmn20.xml");
        deployFlow("processes/sealFlow.bpmn20.xml");
        Session admin = login("it_ps_admin");
        Session a = login("it_ps_a");
        Session b = login("it_ps_b");
        Session manager = login("it_ps_mgr");
        Session childManager = login("it_ps_childmgr");
        Session c = login("it_ps_c");
        Session sub = login("it_ps_sub");
        Session basic = login("it_ps_basic");

        // 无创建权限：403，不落库
        HttpResponse<String> forbiddenPurchase = submitPurchase(basic, purchaseBody("无权限采购", List.of(
                purchaseItem("物品", null, "个", BigDecimal.ONE, BigDecimal.TEN, null))), "dp-forbid-p", DEFAULT_UA);
        assertThat(forbiddenPurchase.statusCode()).isEqualTo(403);
        assertThat(json(forbiddenPurchase).path("code").asInt()).isEqualTo(40300);
        Map<String, Object> basicSeal = new LinkedHashMap<>();
        basicSeal.put("title", "无权限用印");
        basicSeal.put("sealType", "OFFICIAL");
        basicSeal.put("documentName", "文件.pdf");
        basicSeal.put("copies", 1);
        basicSeal.put("useDate", LocalDate.now().plusDays(1).toString());
        HttpResponse<String> forbiddenSeal = submitSeal(basic, basicSeal, "dp-forbid-s", DEFAULT_UA);
        assertThat(forbiddenSeal.statusCode()).isEqualTo(403);
        assertThat(json(forbiddenSeal).path("code").asInt()).isEqualTo(40300);
        assertThat(get(PURCHASE_PATH + "/applications", null).statusCode()).isEqualTo(401);

        long pA1 = createPurchase(a, "A采购办公电脑", "dp-p-a1");
        long pA2 = createPurchase(a, "A采购办公椅", "dp-p-a2");
        long pB = createPurchase(b, "B采购显示器", "dp-p-b1");
        long pC = createPurchase(c, "C市场采购展台", "dp-p-c1");
        long pSub = createPurchase(sub, "子部门采购键盘", "dp-p-sub1");

        long sA1 = createSeal(a, "A合同用印", "CONTRACT", new BigDecimal("100.00"), "dp-s-a1");
        long sA2 = createSeal(a, "A证明用印", "OFFICIAL", null, "dp-s-a2");
        long sB = createSeal(b, "B合同用印", "CONTRACT", new BigDecimal("200.00"), "dp-s-b1");
        long sC = createSeal(c, "C市场合同用印", "CONTRACT", new BigDecimal("300.00"), "dp-s-c1");
        long sSub = createSeal(sub, "子部门证明用印", "HR", null, "dp-s-sub1");

        // ----- 采购：SELF / DEPT / DEPT_AND_CHILD / ALL -----
        JsonNode pListA = data(get(PURCHASE_PATH + "/applications?page=1&size=20", a.accessToken()));
        assertThat(pListA.path("total").asLong()).isEqualTo(2);
        assertThat(ids(pListA.path("records"))).containsExactly(pA2, pA1);
        JsonNode pFirst = pListA.path("records").get(0);
        assertThat(pFirst.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(pFirst.path("title").asString()).isEqualTo("A采购办公椅");
        assertThat(pFirst.path("archiveNo").asString()).startsWith("ARC-PO-");
        assertThat(new BigDecimal(pFirst.path("totalAmount").asString())).isEqualByComparingTo("100.00");
        assertThat(data(get(PURCHASE_PATH + "/applications", b.accessToken())).path("total").asLong()).isEqualTo(1);

        JsonNode pListMgr = data(get(PURCHASE_PATH + "/applications?page=1&size=20", manager.accessToken()));
        assertThat(pListMgr.path("total").asLong()).isEqualTo(3);
        assertThat(ids(pListMgr.path("records"))).containsExactlyInAnyOrder(pA1, pA2, pB);
        JsonNode pListChild = data(get(PURCHASE_PATH + "/applications?page=1&size=20", childManager.accessToken()));
        assertThat(pListChild.path("total").asLong()).isEqualTo(4);
        assertThat(ids(pListChild.path("records"))).containsExactlyInAnyOrder(pA1, pA2, pB, pSub);
        JsonNode pListAdmin = data(get(PURCHASE_PATH + "/applications?page=1&size=20", admin.accessToken()));
        assertThat(pListAdmin.path("total").asLong()).isEqualTo(5);
        assertThat(ids(pListAdmin.path("records"))).containsExactlyInAnyOrder(pA1, pA2, pB, pC, pSub);

        assertThat(get(PURCHASE_PATH + "/applications", basic.accessToken()).statusCode()).isEqualTo(403);
        HttpResponse<String> pCross = get(PURCHASE_PATH + "/applications/" + pA1, c.accessToken());
        assertThat(pCross.statusCode()).isEqualTo(404);
        assertThat(json(pCross).path("code").asInt()).isEqualTo(40400);
        assertThat(json(pCross).path("message").asString()).isEqualTo("采购申请不存在: " + pA1);
        assertThat(get(PURCHASE_PATH + "/applications/" + pSub, manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(get(PURCHASE_PATH + "/applications/" + pA1, manager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(PURCHASE_PATH + "/applications/" + pSub, childManager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(PURCHASE_PATH + "/applications/" + pA1, basic.accessToken()).statusCode()).isEqualTo(403);

        JsonNode pDetail = data(get(PURCHASE_PATH + "/applications/" + pA1, a.accessToken()));
        assertThat(pDetail.path("id").asLong()).isEqualTo(pA1);
        assertThat(pDetail.path("archiveNo").asString()).startsWith("ARC-PO-");
        assertThat(pDetail.path("items")).hasSize(1);
        assertThat(pDetail.path("items").get(0).path("itemName").asString()).isEqualTo("办公椅");

        // 采购过滤：标题/单号/归档编号/申请人姓名；状态；分页与非法参数
        assertThat(data(get(PURCHASE_PATH + "/applications?keyword=" + enc("办公"), a.accessToken()))
                .path("total").asLong()).isEqualTo(2);
        String pApplyNo = jdbc.queryForObject(
                "SELECT apply_no FROM biz_purchase_apply WHERE id = ?", String.class, pA1);
        String pArchiveNo = jdbc.queryForObject(
                "SELECT archive_no FROM biz_purchase_apply WHERE id = ?", String.class, pA1);
        assertThat(data(get(PURCHASE_PATH + "/applications?keyword=" + enc(pApplyNo), a.accessToken()))
                .path("records").get(0).path("id").asLong()).isEqualTo(pA1);
        assertThat(data(get(PURCHASE_PATH + "/applications?keyword=" + enc(pArchiveNo), a.accessToken()))
                .path("records").get(0).path("id").asLong()).isEqualTo(pA1);
        assertThat(data(get(PURCHASE_PATH + "/applications?keyword=" + enc("IT采购员工A"), a.accessToken()))
                .path("total").asLong()).isEqualTo(2);
        assertThat(data(get(PURCHASE_PATH + "/applications?status=running&keyword=" + enc("电脑"), a.accessToken()))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(PURCHASE_PATH + "/applications?status=APPROVED", a.accessToken()))
                .path("total").asLong()).isZero();
        HttpResponse<String> pBadStatus = get(PURCHASE_PATH + "/applications?status=DONE", a.accessToken());
        assertThat(pBadStatus.statusCode()).isEqualTo(400);
        assertThat(json(pBadStatus).path("code").asInt()).isEqualTo(40000);
        assertThat(get(PURCHASE_PATH + "/applications?size=101", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(PURCHASE_PATH + "/applications?page=0", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(PURCHASE_PATH + "/applications/abc", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(PURCHASE_PATH + "/applications/999999", admin.accessToken()).statusCode()).isEqualTo(404);

        // ----- 用印：SELF / DEPT / DEPT_AND_CHILD / ALL -----
        JsonNode sListA = data(get(SEAL_PATH + "/applications?page=1&size=20", a.accessToken()));
        assertThat(sListA.path("total").asLong()).isEqualTo(2);
        assertThat(ids(sListA.path("records"))).containsExactly(sA2, sA1);
        JsonNode sFirst = sListA.path("records").get(0);
        assertThat(sFirst.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(sFirst.path("title").asString()).isEqualTo("A证明用印");
        assertThat(sFirst.path("sealType").asString()).isEqualTo("OFFICIAL");
        assertThat(sFirst.path("archiveNo").asString()).startsWith("ARC-SL-");

        JsonNode sListMgr = data(get(SEAL_PATH + "/applications?page=1&size=20", manager.accessToken()));
        assertThat(sListMgr.path("total").asLong()).isEqualTo(3);
        assertThat(ids(sListMgr.path("records"))).containsExactlyInAnyOrder(sA1, sA2, sB);
        JsonNode sListChild = data(get(SEAL_PATH + "/applications?page=1&size=20", childManager.accessToken()));
        assertThat(sListChild.path("total").asLong()).isEqualTo(4);
        assertThat(ids(sListChild.path("records"))).containsExactlyInAnyOrder(sA1, sA2, sB, sSub);
        JsonNode sListAdmin = data(get(SEAL_PATH + "/applications?page=1&size=20", admin.accessToken()));
        assertThat(sListAdmin.path("total").asLong()).isEqualTo(5);
        assertThat(ids(sListAdmin.path("records"))).containsExactlyInAnyOrder(sA1, sA2, sB, sC, sSub);

        assertThat(get(SEAL_PATH + "/applications", basic.accessToken()).statusCode()).isEqualTo(403);
        HttpResponse<String> sCross = get(SEAL_PATH + "/applications/" + sA1, c.accessToken());
        assertThat(sCross.statusCode()).isEqualTo(404);
        assertThat(json(sCross).path("code").asInt()).isEqualTo(40400);
        assertThat(json(sCross).path("message").asString()).isEqualTo("用印申请不存在: " + sA1);
        assertThat(get(SEAL_PATH + "/applications/" + sSub, manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(get(SEAL_PATH + "/applications/" + sA1, manager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(SEAL_PATH + "/applications/" + sSub, childManager.accessToken()).statusCode()).isEqualTo(200);

        JsonNode sDetail = data(get(SEAL_PATH + "/applications/" + sA1, a.accessToken()));
        assertThat(sDetail.path("id").asLong()).isEqualTo(sA1);
        assertThat(sDetail.path("sealType").asString()).isEqualTo("CONTRACT");
        assertThat(sDetail.path("documentName").asString()).isEqualTo("行政合同.pdf");
        assertThat(sDetail.path("copies").asInt()).isEqualTo(2);
        assertThat(sDetail.path("useDate").asString()).isEqualTo(LocalDate.now().plusDays(1).toString());
        assertThat(new BigDecimal(sDetail.path("contractAmount").asString())).isEqualByComparingTo("100.00");
        assertThat(sDetail.path("archiveNo").asString()).startsWith("ARC-SL-");

        // 用印过滤：sealType / 状态 / 关键字（标题、单号、归档编号、申请人姓名）
        assertThat(data(get(SEAL_PATH + "/applications?sealType=contract", a.accessToken()))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(SEAL_PATH + "/applications?status=running&sealType=OFFICIAL&keyword=" + enc("证明"),
                a.accessToken())).path("total").asLong()).isEqualTo(1);
        String sApplyNo = jdbc.queryForObject(
                "SELECT apply_no FROM biz_seal_apply WHERE id = ?", String.class, sA1);
        assertThat(data(get(SEAL_PATH + "/applications?keyword=" + enc(sApplyNo), a.accessToken()))
                .path("records").get(0).path("id").asLong()).isEqualTo(sA1);
        assertThat(data(get(SEAL_PATH + "/applications?keyword=" + enc("IT采购员工A"), a.accessToken()))
                .path("total").asLong()).isEqualTo(2);
        HttpResponse<String> sBadType = get(SEAL_PATH + "/applications?sealType=STAMP", a.accessToken());
        assertThat(sBadType.statusCode()).isEqualTo(400);
        assertThat(json(sBadType).path("code").asInt()).isEqualTo(40000);
        assertThat(json(sBadType).path("message").asString())
                .isEqualTo("用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER");
        assertThat(get(SEAL_PATH + "/applications?status=DONE", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(SEAL_PATH + "/applications?size=101", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(SEAL_PATH + "/applications/999999", admin.accessToken()).statusCode()).isEqualTo(404);

        // 只读查询不写操作日志
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE (user_id BETWEEN 13000 AND 13099 OR username LIKE 'it_ps_%')
                  AND request_method = 'GET'
                  AND (request_uri LIKE '/api/v1/purchases%' OR request_uri LIKE '/api/v1/seals%')
                """, Integer.class)).isZero();
    }

    @Test
    void openApiAndFlywayV8SchemaContractMatchTask54() throws Exception {
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.19.0");
        JsonNode paths = body.path("paths");

        assertThat(paths.has(PURCHASE_PATH + "/applications")).isTrue();
        assertThat(paths.path(PURCHASE_PATH + "/applications").has("post")).isTrue();
        assertThat(paths.path(PURCHASE_PATH + "/applications").has("get")).isTrue();
        assertThat(paths.has(PURCHASE_PATH + "/applications/{id}")).isTrue();
        assertThat(paths.path(PURCHASE_PATH + "/applications/{id}").has("get")).isTrue();

        assertThat(paths.has(SEAL_PATH + "/applications")).isTrue();
        assertThat(paths.path(SEAL_PATH + "/applications").has("post")).isTrue();
        assertThat(paths.path(SEAL_PATH + "/applications").has("get")).isTrue();
        assertThat(paths.has(SEAL_PATH + "/applications/{id}")).isTrue();
        assertThat(paths.path(SEAL_PATH + "/applications/{id}").has("get")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '8' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('biz_purchase_apply', 'biz_purchase_item', 'biz_seal_apply')
                """, Integer.class)).isEqualTo(3);
        // 采购/用印三表唯一键（单列与复合）
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND NON_UNIQUE = 0
                  AND (
                    (TABLE_NAME = 'biz_purchase_apply' AND INDEX_NAME = 'uk_biz_purchase_apply_no' AND SEQ_IN_INDEX = 1)
                    OR (TABLE_NAME = 'biz_purchase_apply' AND INDEX_NAME = 'uk_biz_purchase_apply_archive_no' AND SEQ_IN_INDEX = 1)
                    OR (TABLE_NAME = 'biz_purchase_apply' AND INDEX_NAME = 'uk_biz_purchase_apply_requester_request'
                        AND COLUMN_NAME IN ('created_by', 'request_id'))
                    OR (TABLE_NAME = 'biz_seal_apply' AND INDEX_NAME = 'uk_biz_seal_apply_no' AND SEQ_IN_INDEX = 1)
                    OR (TABLE_NAME = 'biz_seal_apply' AND INDEX_NAME = 'uk_biz_seal_apply_archive_no' AND SEQ_IN_INDEX = 1)
                    OR (TABLE_NAME = 'biz_seal_apply' AND INDEX_NAME = 'uk_biz_seal_apply_requester_request'
                        AND COLUMN_NAME IN ('created_by', 'request_id'))
                  )
                """, Integer.class)).isEqualTo(8);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE() AND DELETE_RULE = 'CASCADE'
                  AND CONSTRAINT_NAME = 'fk_biz_purchase_item_apply'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND CONSTRAINT_TYPE = 'CHECK'
                  AND CONSTRAINT_NAME IN (
                    'chk_biz_purchase_apply_status', 'chk_biz_purchase_apply_amount',
                    'chk_biz_purchase_apply_deleted', 'chk_biz_purchase_item_quantity',
                    'chk_biz_purchase_item_unit_price', 'chk_biz_purchase_item_amount',
                    'chk_biz_seal_apply_type', 'chk_biz_seal_apply_copies',
                    'chk_biz_seal_apply_amount', 'chk_biz_seal_apply_status',
                    'chk_biz_seal_apply_deleted'
                  )
                """, Integer.class)).isEqualTo(11);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.CHECK_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE() AND CONSTRAINT_NAME = 'chk_wf_process_variable_type'
                  AND CHECK_CLAUSE LIKE '%LIST%'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_purchase_apply'
                  AND COLUMN_NAME IN ('archive_no', 'total_amount', 'created_by', 'dept_id',
                                      'process_instance_id', 'request_id')
                """, Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_purchase_item'
                  AND COLUMN_NAME IN ('apply_id', 'quantity', 'unit_price', 'amount')
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_seal_apply'
                  AND COLUMN_NAME IN ('archive_no', 'seal_type', 'copies', 'use_date',
                                      'contract_amount', 'created_by', 'dept_id', 'request_id')
                """, Integer.class)).isEqualTo(8);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private Deployment deployFlow(String resource) {
        return repositoryService.createDeployment()
                .name(DEPLOYMENT_PREFIX + UUID.randomUUID())
                .addClasspathResource(resource)
                .deploy();
    }

    private long createPurchase(Session session, String title, String idempotencyKey) throws Exception {
        Map<String, Object> body = purchaseBody(title, List.of(purchaseItem(
                "办公椅", null, "把", BigDecimal.ONE, new BigDecimal("100.00"), null)));
        HttpResponse<String> response = submitPurchase(session, body, idempotencyKey, DEFAULT_UA);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application").path("id").asLong();
    }

    private long createSeal(
            Session session, String title, String sealType, BigDecimal contractAmount, String idempotencyKey)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("sealType", sealType);
        body.put("documentName", "行政合同.pdf");
        body.put("copies", 2);
        body.put("useDate", LocalDate.now().plusDays(1).toString());
        if (contractAmount != null) {
            body.put("contractAmount", contractAmount);
        }
        HttpResponse<String> response = submitSeal(session, body, idempotencyKey, DEFAULT_UA);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application").path("id").asLong();
    }

    private Map<String, Object> purchaseBody(String title, List<Map<String, Object>> items) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("items", items);
        return body;
    }

    private Map<String, Object> purchaseItem(
            String itemName, String specification, String unit,
            BigDecimal quantity, BigDecimal unitPrice, String remark) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("itemName", itemName);
        if (specification != null) {
            item.put("specification", specification);
        }
        item.put("unit", unit);
        item.put("quantity", quantity);
        item.put("unitPrice", unitPrice);
        if (remark != null) {
            item.put("remark", remark);
        }
        return item;
    }

    private HttpResponse<String> submitPurchase(
            Session session, Map<String, Object> body, String idempotencyKey, String userAgent) throws Exception {
        return request("POST", PURCHASE_PATH + "/applications",
                session == null ? null : session.accessToken(),
                jsonMapper.writeValueAsString(body), userAgent, idempotencyKey);
    }

    private HttpResponse<String> submitSeal(
            Session session, Map<String, Object> body, String idempotencyKey, String userAgent) throws Exception {
        return request("POST", SEAL_PATH + "/applications",
                session == null ? null : session.accessToken(),
                jsonMapper.writeValueAsString(body), userAgent, idempotencyKey);
    }

    private Task singleActiveTask(String processInstanceId, String expectedDefinitionKey) {
        List<Task> tasks = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        assertThat(tasks).hasSize(1);
        assertThat(tasks.get(0).getTaskDefinitionKey()).isEqualTo(expectedDefinitionKey);
        return tasks.get(0);
    }

    private JsonNode approveTask(Session session, String taskId, String comment) throws Exception {
        HttpResponse<String> response = request("POST", "/api/v1/workflow/tasks/" + taskId + "/approve",
                session.accessToken(), jsonMapper.writeValueAsString(Map.of("comment", comment)), DEFAULT_UA, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response);
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, leader_user_id, sort_order, status, deleted) VALUES
                (?, 0,         '0',           'IT采购用印根部门', 'IT_PS_DEPT_13000', ?, 0, 1, 0),
                (?, ?,         '0,13000',     'IT研发部',         'IT_PS_DEPT_13001', ?, 1, 1, 0),
                (?, ?,         '0,13000',     'IT市场部',         'IT_PS_DEPT_13002', ?, 2, 1, 0),
                (?, ?,         '0,13000,13001', 'IT研发一组',     'IT_PS_DEPT_13003', ?, 3, 1, 0)
                """,
                DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_ID, DEPT_ROOT_ID, USER_MANAGER_ID,
                DEPT_MARKET_ID, DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_SUB_ID, DEPT_RD_ID, USER_MANAGER_ID);

        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT采购用印管理员',   'IT_PS_ADMIN',     4, 0, 1, 0),
                (?, 'IT采购用印员工',     'IT_PS_EMPLOYEE',  1, 1, 1, 0),
                (?, 'IT部门负责人',       'IT_PS_DEPT_MGR',  2, 2, 1, 0),
                (?, 'IT上级部门负责人',   'IT_PS_DEPT_CHILD', 3, 3, 1, 0),
                (?, 'IT财务会签角色',     'FINANCE',         1, 4, 1, 0),
                (?, 'IT总经理角色',       'GM',              1, 5, 1, 0),
                (?, 'IT无采购用印权限',   'IT_PS_BASIC',     1, 6, 1, 0)
                """,
                ROLE_ADMIN_ID, ROLE_EMPLOYEE_ID, ROLE_DEPT_MANAGER_ID,
                ROLE_DEPT_CHILD_ID, ROLE_FINANCE_ID, ROLE_GM_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_ps_admin',    ?, 'IT采购用印管理员', ?, 1, 0),
                (?, 'it_ps_a',        ?, 'IT采购员工A',      ?, 1, 0),
                (?, 'it_ps_b',        ?, 'IT采购员工B',      ?, 1, 0),
                (?, 'it_ps_mgr',      ?, 'IT研发部负责人',   ?, 1, 0),
                (?, 'it_ps_fin1',     ?, 'IT财务会签人1',    ?, 1, 0),
                (?, 'it_ps_fin2',     ?, 'IT财务会签人2',    ?, 1, 0),
                (?, 'it_ps_gm',       ?, 'IT总经理',         ?, 1, 0),
                (?, 'it_ps_c',        ?, 'IT市场部员工C',    ?, 1, 0),
                (?, 'it_ps_basic',    ?, 'IT无采购用印权限', ?, 1, 0),
                (?, 'it_ps_sub',      ?, 'IT研发一组员工',   ?, 1, 0),
                (?, 'it_ps_childmgr', ?, 'IT上级部门负责人', ?, 1, 0)
                """,
                USER_ADMIN_ID, encodedPassword, DEPT_ROOT_ID,
                USER_A_ID, encodedPassword, DEPT_RD_ID,
                USER_B_ID, encodedPassword, DEPT_RD_ID,
                USER_MANAGER_ID, encodedPassword, DEPT_RD_ID,
                USER_FIN1_ID, encodedPassword, DEPT_ROOT_ID,
                USER_FIN2_ID, encodedPassword, DEPT_ROOT_ID,
                USER_GM_ID, encodedPassword, DEPT_ROOT_ID,
                USER_C_ID, encodedPassword, DEPT_MARKET_ID,
                USER_BASIC_ID, encodedPassword, DEPT_RD_ID,
                USER_SUB_ID, encodedPassword, DEPT_RD_SUB_ID,
                USER_CHILD_MGR_ID, encodedPassword, DEPT_RD_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (13010, 0,     '采购测试目录', 'M', '/purchase-test',       NULL,             NULL,                        1, 1, 1, 0),
                (13011, 13010, '采购测试页',   'C', '/purchase-test/index', 'purchases/index', 'business:purchase:view',    1, 1, 1, 0),
                (13012, 13011, '查询采购',     'F', NULL,                   NULL,             'business:purchase:list',    2, 1, 1, 0),
                (13013, 13011, '提交采购',     'F', NULL,                   NULL,             'business:purchase:create',  3, 1, 1, 0),
                (13014, 0,     '用印测试目录', 'M', '/seal-test',           NULL,             NULL,                        2, 1, 1, 0),
                (13015, 13014, '用印测试页',   'C', '/seal-test/index',     'seals/index',    'business:seal:view',        1, 1, 1, 0),
                (13016, 13015, '查询用印',     'F', NULL,                   NULL,             'business:seal:list',        2, 1, 1, 0),
                (13017, 13015, '提交用印',     'F', NULL,                   NULL,             'business:seal:create',      3, 1, 1, 0),
                (13018, 13011, '同意审批任务', 'F', NULL,                   NULL,             'workflow:task:approve',     4, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """,
                USER_ADMIN_ID, ROLE_ADMIN_ID,
                USER_A_ID, ROLE_EMPLOYEE_ID,
                USER_B_ID, ROLE_EMPLOYEE_ID,
                USER_MANAGER_ID, ROLE_DEPT_MANAGER_ID,
                USER_FIN1_ID, ROLE_FINANCE_ID,
                USER_FIN2_ID, ROLE_FINANCE_ID,
                USER_GM_ID, ROLE_GM_ID,
                USER_C_ID, ROLE_EMPLOYEE_ID,
                USER_BASIC_ID, ROLE_BASIC_ID,
                USER_SUB_ID, ROLE_EMPLOYEE_ID,
                USER_CHILD_MGR_ID, ROLE_DEPT_CHILD_ID);

        for (long menuId = 13010L; menuId <= 13018L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        for (long menuId : List.of(13010L, 13011L, 13012L, 13013L, 13014L, 13015L, 13016L, 13017L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_EMPLOYEE_ID, menuId);
        }
        for (long roleId : List.of(ROLE_DEPT_MANAGER_ID, ROLE_FINANCE_ID, ROLE_GM_ID)) {
            for (long menuId : List.of(13010L, 13011L, 13012L, 13018L, 13014L, 13015L, 13016L)) {
                jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, menuId);
            }
        }
        for (long menuId : List.of(13010L, 13011L, 13012L, 13014L, 13015L, 13016L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_DEPT_CHILD_ID, menuId);
        }
        for (long menuId : List.of(13010L, 13011L, 13014L, 13015L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_BASIC_ID, menuId);
        }
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("""
                DELETE FROM biz_purchase_apply
                WHERE applicant_id BETWEEN 13000 AND 13099 OR created_by BETWEEN 13000 AND 13099
                """);
        jdbc.update("""
                DELETE FROM biz_seal_apply
                WHERE applicant_id BETWEEN 13000 AND 13099 OR created_by BETWEEN 13000 AND 13099
                """);
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%' OR operator_id BETWEEN 13000 AND 13099
                """);
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'");
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%' OR initiator_id BETWEEN 13000 AND 13099
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 13000 AND 13099 OR username LIKE 'it_ps_%' OR user_agent LIKE 'OA-PS-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 13000 AND 13099 OR username LIKE 'it_ps_%' OR user_agent LIKE 'OA-PS-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 13000 AND 13099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 13000 AND 13099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 13010 AND 13018");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 13000 AND 13099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 13000 AND 13099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 13000 AND 13099");
        Set<String> keys = redis.keys("oa:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id BETWEEN 13000 AND 13099 OR created_by BETWEEN 13000 AND 13099",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_purchase_item i
                LEFT JOIN biz_purchase_apply a ON a.id = i.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id BETWEEN 13000 AND 13099 OR created_by BETWEEN 13000 AND 13099",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'PO-%' OR BUSINESS_KEY_ LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ LIKE 'PO-%' OR BUSINESS_KEY_ LIKE 'SL-%'",
                Integer.class)).isZero();
        assertThat(repositoryService.createDeploymentQuery().deploymentNameLike(DEPLOYMENT_PREFIX + "%").count())
                .isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id BETWEEN 13000 AND 13099 OR username LIKE 'it_ps_%' OR user_agent LIKE 'OA-PS-IT%'
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_login_log
                WHERE user_id BETWEEN 13000 AND 13099 OR username LIKE 'it_ps_%' OR user_agent LIKE 'OA-PS-IT%'
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 13010 AND 13018", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 13000 AND 13099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 13000 AND 13099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 13000 AND 13099", Integer.class)).isZero();
        Set<String> keys = redis.keys("oa:*");
        assertThat(keys == null || keys.isEmpty()).isTrue();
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

    @SuppressWarnings("unchecked")
    private List<String> asStringList(Object value) {
        return (List<String>) value;
    }

    private record Session(String accessToken, String refreshToken) {
    }
}