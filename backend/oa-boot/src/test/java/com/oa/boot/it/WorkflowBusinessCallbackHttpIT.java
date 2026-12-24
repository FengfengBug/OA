package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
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

import org.flowable.common.engine.impl.identity.Authentication;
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
import tools.jackson.databind.ObjectMapper;

/**
 * Task5.5 审批回调监听器真实环境集成测试（MySQL + Redis + Flowable + HTTP）。
 *
 * <p>覆盖请假年假冻结结算/释放与销假恢复、请假非年假只改状态、报销/采购/用印审批终态状态更新、
 * 采购/用印通过归档时间写入、驳回/撤回终态、监听器异常整笔回滚后同幂等键可重试。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowBusinessCallbackHttpIT {

    private static final long DEPT_ID = 14001L;
    private static final long ROLE_ALL_ID = 14000L;
    private static final long ROLE_FINANCE_ID = 14001L;
    private static final long USER_EMP_ID = 14001L;
    private static final long USER_MGR_ID = 14002L;
    private static final long USER_FIN_1_ID = 14003L;
    private static final long USER_FIN_2_ID = 14004L;
    private static final long MENU_BASE = 14010L;
    private static final long MENU_END = 14023L;

    private static final String DEPLOYMENT_PREFIX = "OA-CB-IT-";
    private static final String UA = "OA-CALLBACK-IT/1.0";
    private static final String RAW_PASSWORD = "Callback@123456";

    private static final String LEAVE_PATH = "/api/v1/leave";
    private static final String EXPENSE_PATH = "/api/v1/expenses";
    private static final String PURCHASE_PATH = "/api/v1/purchases";
    private static final String SEAL_PATH = "/api/v1/seals";
    private static final String WORKFLOW_PATH = "/api/v1/workflow";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private StringRedisTemplate redis;

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper jsonMapper;

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private Map<Long, Session> sessions;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        seed();
        deployAll();
        sessions = Map.of(
                USER_EMP_ID, login("it_cb_emp"),
                USER_MGR_ID, login("it_cb_mgr"),
                USER_FIN_1_ID, login("it_cb_fin1"),
                USER_FIN_2_ID, login("it_cb_fin2"));
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void leaveApprovalSettlesAnnualBalanceAndCancelRestoresUsedDays() throws Exception {
        Session emp = sessions.get(USER_EMP_ID);
        Session mgr = sessions.get(USER_MGR_ID);

        JsonNode initial = balance(emp);
        assertThat(initial.path("totalDays").decimalValue()).isEqualByComparingTo("5.00");
        assertThat(initial.path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(initial.path("usedDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(initial.path("availableDays").decimalValue()).isEqualByComparingTo("5.00");

        JsonNode submitted = submitLeave(emp, "ANNUAL", "2026-12-28", "2026-12-29", "cb-lv-approve");
        long leaveId = submitted.path("id").asLong();
        String pid = submitted.path("processInstanceId").asString();
        assertThat(submitted.path("status").asString()).isEqualTo("RUNNING");
        assertThat(pid).isNotBlank();

        JsonNode frozenAfterSubmit = balance(emp);
        assertThat(frozenAfterSubmit.path("frozenDays").decimalValue()).isEqualByComparingTo("2.00");
        assertThat(frozenAfterSubmit.path("usedDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(frozenAfterSubmit.path("availableDays").decimalValue()).isEqualByComparingTo("3.00");

        Task deptTask = activeTask(pid, USER_MGR_ID);
        JsonNode approved = approveTask(deptTask, USER_MGR_ID, "cb-lv-approve-ok");
        assertThat(approved.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(approved.path("processEnded").asBoolean()).isTrue();
        assertThat(approved.path("action").asString()).isEqualTo("APPROVE");
        assertThat(taskService.createTaskQuery().processInstanceId(pid).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isZero();

        assertThat(data(get(LEAVE_PATH + "/applications/" + leaveId, emp.accessToken())).path("status").asString())
                .isEqualTo("APPROVED");
        assertThat(bindingStatus(pid)).isEqualTo("COMPLETED");
        JsonNode settled = balance(emp);
        assertThat(settled.path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(settled.path("usedDays").decimalValue()).isEqualByComparingTo("2.00");
        assertThat(settled.path("availableDays").decimalValue()).isEqualByComparingTo("3.00");

        Map<String, Object> cancelBody = Map.of(
                "actualEndDate", "2026-12-28",
                "actualEndPeriod", "PM",
                "reason", "回调测试提前返岗");
        HttpResponse<String> cancelled = post(
                LEAVE_PATH + "/applications/" + leaveId + "/cancel", emp.accessToken(), cancelBody, UA, "cb-lv-cancel");
        assertThat(cancelled.statusCode()).as(cancelled.body()).isEqualTo(200);
        JsonNode cancelData = data(cancelled);
        assertThat(cancelData.path("status").asString()).isEqualTo("CLOSED");
        assertThat(cancelData.path("cancelledDays").decimalValue().stripTrailingZeros())
                .isEqualByComparingTo("1");
        assertThat(cancelData.path("totalDays").decimalValue().stripTrailingZeros())
                .isEqualByComparingTo("2");

        JsonNode afterCancel = balance(emp);
        assertThat(afterCancel.path("usedDays").decimalValue()).isEqualByComparingTo("1.00");
        assertThat(afterCancel.path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(afterCancel.path("availableDays").decimalValue()).isEqualByComparingTo("4.00");

        // 再提交一份普通病假并审批通过：非年假类型仅更新状态，不影响年假余额
        JsonNode sick = submitLeave(emp, "SICK", "2026-12-30", "2026-12-30", "cb-lv-sick");
        String sickPid = sick.path("processInstanceId").asString();
        Task sickTask = activeTask(sickPid, USER_MGR_ID);
        approveTask(sickTask, USER_MGR_ID, "cb-lv-sick-ok");
        assertThat(data(get(LEAVE_PATH + "/applications/" + sick.path("id").asLong(), emp.accessToken()))
                .path("status").asString()).isEqualTo("APPROVED");
        assertThat(balance(emp).path("usedDays").decimalValue()).isEqualByComparingTo("1.00");
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
    }

    @Test
    void leaveRejectAndWithdrawReleaseFrozenAnnualBalance() throws Exception {
        Session emp = sessions.get(USER_EMP_ID);
        Session mgr = sessions.get(USER_MGR_ID);

        // 驳回终止：释放冻结天数
        JsonNode rejectedLeave = submitLeave(emp, "ANNUAL", "2026-12-28", "2026-12-29", "cb-lv-reject");
        String rejectedPid = rejectedLeave.path("processInstanceId").asString();
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("2.00");
        Task rejectTask = activeTask(rejectedPid, USER_MGR_ID);
        HttpResponse<String> rejected = post(
                WORKFLOW_PATH + "/tasks/" + rejectTask.getId() + "/reject",
                mgr.accessToken(), Map.of("comment", "回调测试驳回终止"), UA, "cb-lv-reject-no");
        assertThat(rejected.statusCode()).as(rejected.body()).isEqualTo(200);
        assertThat(data(rejected).path("status").asString()).isEqualTo("REJECTED");
        assertThat(data(rejected).path("processEnded").asBoolean()).isTrue();
        assertThat(data(get(LEAVE_PATH + "/applications/" + rejectedLeave.path("id").asLong(), emp.accessToken()))
                .path("status").asString()).isEqualTo("REJECTED");
        assertThat(bindingStatus(rejectedPid)).isEqualTo("REJECTED");
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(balance(emp).path("usedDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(balance(emp).path("availableDays").decimalValue()).isEqualByComparingTo("5.00");

        // 撤回：释放冻结天数
        JsonNode withdrawnLeave = submitLeave(emp, "ANNUAL", "2026-12-30", "2026-12-30", "cb-lv-withdraw");
        String withdrawnPid = withdrawnLeave.path("processInstanceId").asString();
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("1.00");
        HttpResponse<String> withdrawn = post(
                WORKFLOW_PATH + "/instances/" + withdrawnPid + "/withdraw",
                emp.accessToken(), Map.of("reason", "回调测试撤回"), UA, "cb-lv-withdraw-no");
        assertThat(withdrawn.statusCode()).as(withdrawn.body()).isEqualTo(200);
        assertThat(data(withdrawn).path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(data(withdrawn).path("processEnded").asBoolean()).isTrue();
        assertThat(data(get(LEAVE_PATH + "/applications/" + withdrawnLeave.path("id").asLong(), emp.accessToken()))
                .path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(bindingStatus(withdrawnPid)).isEqualTo("WITHDRAWN");
        assertThat(taskService.createTaskQuery().processInstanceId(withdrawnPid).count()).isZero();
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(balance(emp).path("usedDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(balance(emp).path("availableDays").decimalValue()).isEqualByComparingTo("5.00");
    }

    @Test
    void expensePurchaseAndSealApprovalsUpdateStatusAndArchive() throws Exception {
        Session emp = sessions.get(USER_EMP_ID);

        // 报销审批通过：状态 APPROVED，打款状态保持 UNPAID
        JsonNode expense = submitExpense(emp, "120.50", "cb-ex-approve");
        long expenseId = expense.path("id").asLong();
        String expensePid = expense.path("processInstanceId").asString();
        assertThat(approveAllActiveTasks(expensePid, "cb-ex-approve-ok")).isEqualTo(1);
        JsonNode expenseDetail = data(get(EXPENSE_PATH + "/applications/" + expenseId, emp.accessToken()));
        assertThat(expenseDetail.path("status").asString()).isEqualTo("APPROVED");
        assertThat(expenseDetail.path("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(expenseDetail.path("totalAmount").decimalValue()).isEqualByComparingTo("120.50");
        assertThat(data(get(EXPENSE_PATH + "/applications/" + expenseId, emp.accessToken())).path("status").asString())
                .isEqualTo("APPROVED");

        // 采购审批通过：状态 APPROVED 且写入归档时间
        JsonNode purchase = submitPurchase(emp, "1", "3000.00", "cb-po-approve");
        long purchaseId = purchase.path("id").asLong();
        String purchasePid = purchase.path("processInstanceId").asString();
        assertThat(purchase.path("archivedAt").isNull()).isTrue();
        // 采购低金额分支：部门负责人审批 + 两名财务并行会签全部通过后结束
        assertThat(approveAllActiveTasks(purchasePid, "cb-po-approve-ok")).isEqualTo(3);
        JsonNode purchaseDetail = data(get(PURCHASE_PATH + "/applications/" + purchaseId, emp.accessToken()));
        assertThat(purchaseDetail.path("status").asString()).isEqualTo("APPROVED");
        assertThat(purchaseDetail.path("archivedAt").isNull()).isFalse();
        assertThat(purchaseDetail.path("archivedAt").asString()).isNotBlank();
        assertThat(purchaseDetail.path("totalAmount").decimalValue()).isEqualByComparingTo("3000.00");

        // 用印审批通过：部门审批 + 两名财务并行会签全部通过后终态，写入归档时间
        JsonNode seal = submitSeal(emp, "2000.00", "cb-sl-approve");
        long sealId = seal.path("id").asLong();
        String sealPid = seal.path("processInstanceId").asString();
        assertThat(seal.path("archivedAt").isNull()).isTrue();
        assertThat(activeTasks(sealPid)).hasSize(1);
        assertThat(approveAllActiveTasks(sealPid, "cb-sl-approve-ok")).isEqualTo(3);
        JsonNode sealDetail = data(get(SEAL_PATH + "/applications/" + sealId, emp.accessToken()));
        assertThat(sealDetail.path("status").asString()).isEqualTo("APPROVED");
        assertThat(sealDetail.path("archivedAt").isNull()).isFalse();
        assertThat(sealDetail.path("archivedAt").asString()).isNotBlank();
        assertThat(sealDetail.path("contractAmount").decimalValue()).isEqualByComparingTo("2000.00");
        assertThat(taskService.createTaskQuery().processInstanceId(sealPid).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(sealPid).count()).isZero();
        assertThat(bindingStatus(sealPid)).isEqualTo("COMPLETED");
    }

    @Test
    void expensePurchaseAndSealRejectOrWithdrawSetTerminalStatusWithoutArchive() throws Exception {
        Session emp = sessions.get(USER_EMP_ID);
        Session mgr = sessions.get(USER_MGR_ID);

        // 报销驳回终止：REJECTED
        JsonNode expense = submitExpense(emp, "88.00", "cb-ex-reject");
        String expensePid = expense.path("processInstanceId").asString();
        Task expenseTask = activeTask(expensePid, USER_MGR_ID);
        HttpResponse<String> rejectedExpense = post(
                WORKFLOW_PATH + "/tasks/" + expenseTask.getId() + "/reject",
                mgr.accessToken(), Map.of("comment", "回调测试报销驳回"), UA, "cb-ex-reject-no");
        assertThat(rejectedExpense.statusCode()).as(rejectedExpense.body()).isEqualTo(200);
        JsonNode expenseDetail = data(get(EXPENSE_PATH + "/applications/" + expense.path("id").asLong(), emp.accessToken()));
        assertThat(expenseDetail.path("status").asString()).isEqualTo("REJECTED");
        assertThat(expenseDetail.path("paymentStatus").asString()).isEqualTo("UNPAID");

        // 采购撤回：WITHDRAWN 且不写归档时间
        JsonNode purchase = submitPurchase(emp, "1", "99.00", "cb-po-withdraw");
        String purchasePid = purchase.path("processInstanceId").asString();
        HttpResponse<String> withdrawnPurchase = post(
                WORKFLOW_PATH + "/instances/" + purchasePid + "/withdraw",
                emp.accessToken(), Map.of("reason", "回调测试采购撤回"), UA, "cb-po-withdraw-no");
        assertThat(withdrawnPurchase.statusCode()).as(withdrawnPurchase.body()).isEqualTo(200);
        JsonNode purchaseDetail = data(get(PURCHASE_PATH + "/applications/" + purchase.path("id").asLong(), emp.accessToken()));
        assertThat(purchaseDetail.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(purchaseDetail.path("archivedAt").isNull()).isTrue();

        // 用印驳回终止：REJECTED 且不写归档时间
        JsonNode seal = submitSeal(emp, "1500.00", "cb-sl-reject");
        String sealPid = seal.path("processInstanceId").asString();
        Task sealTask = activeTask(sealPid, USER_MGR_ID);
        HttpResponse<String> rejectedSeal = post(
                WORKFLOW_PATH + "/tasks/" + sealTask.getId() + "/reject",
                mgr.accessToken(), Map.of("comment", "回调测试用印驳回"), UA, "cb-sl-reject-no");
        assertThat(rejectedSeal.statusCode()).as(rejectedSeal.body()).isEqualTo(200);
        JsonNode sealDetail = data(get(SEAL_PATH + "/applications/" + seal.path("id").asLong(), emp.accessToken()));
        assertThat(sealDetail.path("status").asString()).isEqualTo("REJECTED");
        assertThat(sealDetail.path("archivedAt").isNull()).isTrue();
        assertThat(taskService.createTaskQuery().processInstanceId(sealPid).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(sealPid).count()).isZero();
    }

    @Test
    void callbackFailureRollsBackWorkflowAndAllowsRetryWithSameIdempotencyKey() throws Exception {
        Session emp = sessions.get(USER_EMP_ID);
        Session mgr = sessions.get(USER_MGR_ID);

        JsonNode submitted = submitLeave(emp, "ANNUAL", "2026-12-28", "2026-12-29", "cb-lv-rollback");
        long leaveId = submitted.path("id").asLong();
        String pid = submitted.path("processInstanceId").asString();
        Task deptTask = activeTask(pid, USER_MGR_ID);
        assertThat(balance(emp).path("frozenDays").decimalValue()).isEqualByComparingTo("2.00");

        // 制造余额异常：冻结天数被外部清零，条件扣减将更新 0 行并触发 409 冲突
        int tampered = jdbc.update(
                "UPDATE leave_balance SET frozen_days = 0 WHERE user_id = ? AND balance_year = 2026", USER_EMP_ID);
        assertThat(tampered).isEqualTo(1);

        HttpResponse<String> failed = post(
                WORKFLOW_PATH + "/tasks/" + deptTask.getId() + "/approve",
                mgr.accessToken(), Map.of("comment", "余额异常重试"), UA, "cb-lv-rollback-approve");
        assertThat(failed.statusCode()).as(failed.body()).isEqualTo(409);
        assertThat(json(failed).path("code").asInt()).isEqualTo(40900);
        assertThat(json(failed).path("message").asString())
                .isEqualTo("年假余额状态异常，无法结算审批通过的冻结天数");

        // 整个审批事务回滚：流程任务仍在、业务单仍 RUNNING、流程绑定仍 RUNNING
        List<Task> tasksAfterFailure = activeTasks(pid);
        assertThat(tasksAfterFailure).hasSize(1);
        assertThat(tasksAfterFailure.get(0).getId()).isEqualTo(deptTask.getId());
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(pid).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM biz_leave_apply WHERE id = ?", String.class, leaveId)).isEqualTo("RUNNING");
        assertThat(bindingStatus(pid)).isEqualTo("RUNNING");
        assertThat(jdbc.queryForObject(
                "SELECT frozen_days FROM leave_balance WHERE user_id = ? AND balance_year = 2026",
                BigDecimal.class, USER_EMP_ID)).isEqualByComparingTo("0.00");

        // 恢复余额后使用同一幂等键重试：失败请求未污染幂等结果，审批成功并完成结算
        jdbc.update("UPDATE leave_balance SET frozen_days = 2.00 WHERE user_id = ? AND balance_year = 2026",
                USER_EMP_ID);
        HttpResponse<String> retried = post(
                WORKFLOW_PATH + "/tasks/" + deptTask.getId() + "/approve",
                mgr.accessToken(), Map.of("comment", "余额异常重试"), UA, "cb-lv-rollback-approve");
        assertThat(retried.statusCode()).as(retried.body()).isEqualTo(200);
        JsonNode retriedData = data(retried);
        assertThat(retriedData.path("status").asString()).isEqualTo("COMPLETED");
        assertThat(retriedData.path("processEnded").asBoolean()).isTrue();
        assertThat(retriedData.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(data(get(LEAVE_PATH + "/applications/" + leaveId, emp.accessToken())).path("status").asString())
                .isEqualTo("APPROVED");
        assertThat(bindingStatus(pid)).isEqualTo("COMPLETED");
        JsonNode settled = balance(emp);
        assertThat(settled.path("frozenDays").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(settled.path("usedDays").decimalValue()).isEqualByComparingTo("2.00");
        assertThat(settled.path("availableDays").decimalValue()).isEqualByComparingTo("3.00");
    }

    // ------------------------------------------------------------------
    // 提交与流程辅助
    // ------------------------------------------------------------------

    private JsonNode submitLeave(Session emp, String leaveType, String startDate, String endDate, String key)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("leaveType", leaveType);
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        body.put("startPeriod", "AM");
        body.put("endPeriod", "PM");
        body.put("reason", "回调集成测试请假");
        body.put("contactPhone", "13800001401");
        HttpResponse<String> response = post(LEAVE_PATH + "/applications", emp.accessToken(), body, UA, key);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application");
    }

    private JsonNode submitExpense(Session emp, String amount, String key) throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("expenseDate", "2026-12-20");
        item.put("category", "TRAVEL");
        item.put("description", "回调集成测试差旅");
        item.put("amount", new BigDecimal(amount));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "回调集成测试报销");
        body.put("remark", "Task5.5 回调测试");
        body.put("items", List.of(item));
        HttpResponse<String> response = post(EXPENSE_PATH + "/applications", emp.accessToken(), body, UA, key);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application");
    }

    private JsonNode submitPurchase(Session emp, String quantity, String unitPrice, String key) throws Exception {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("itemName", "回调测试办公桌");
        item.put("specification", "1400x700mm");
        item.put("unit", "张");
        item.put("quantity", new BigDecimal(quantity));
        item.put("unitPrice", new BigDecimal(unitPrice));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "回调集成测试采购");
        body.put("remark", "Task5.5 回调测试");
        body.put("items", List.of(item));
        HttpResponse<String> response = post(PURCHASE_PATH + "/applications", emp.accessToken(), body, UA, key);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application");
    }

    private JsonNode submitSeal(Session emp, String contractAmount, String key) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", "回调集成测试用印");
        body.put("sealType", "CONTRACT");
        body.put("documentName", "回调测试合同.pdf");
        body.put("copies", 2);
        body.put("useDate", "2026-12-31");
        body.put("contractAmount", new BigDecimal(contractAmount));
        body.put("counterparty", "回调测试客户有限公司");
        body.put("remark", "Task5.5 回调测试");
        HttpResponse<String> response = post(SEAL_PATH + "/applications", emp.accessToken(), body, UA, key);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application");
    }

    private List<Task> activeTasks(String processInstanceId) {
        return taskService.createTaskQuery().processInstanceId(processInstanceId).orderByTaskCreateTime().asc().list();
    }

    private Task activeTask(String processInstanceId, long assigneeId) {
        Task task = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .taskAssignee(Long.toString(assigneeId))
                .singleResult();
        assertThat(task).as("流程实例 %s 应存在办理人 %s 的活动任务", processInstanceId, assigneeId).isNotNull();
        return task;
    }

    private JsonNode approveTask(Task task, long assigneeId, String idempotencyKey) throws Exception {
        HttpResponse<String> response = post(
                WORKFLOW_PATH + "/tasks/" + task.getId() + "/approve",
                sessions.get(assigneeId).accessToken(), Map.of("comment", "回调测试同意"), UA, idempotencyKey);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response);
    }

    private int approveAllActiveTasks(String processInstanceId, String keyPrefix) throws Exception {
        int approved = 0;
        while (true) {
            List<Task> tasks = activeTasks(processInstanceId);
            if (tasks.isEmpty()) {
                return approved;
            }
            assertThat(approved).as("流程 %s 活动任务数量超出预期", processInstanceId).isLessThan(8);
            Task task = tasks.get(0);
            assertThat(task.getAssignee()).as("任务 %s 应有明确办理人", task.getId()).isNotBlank();
            long assigneeId = Long.parseLong(task.getAssignee());
            Session session = sessions.get(assigneeId);
            assertThat(session).as("缺少办理人 %s 的登录会话", assigneeId).isNotNull();
            Authentication.setAuthenticatedUserId(Long.toString(assigneeId));
            try {
                approveTask(task, assigneeId, keyPrefix + "-" + approved);
            } finally {
                Authentication.setAuthenticatedUserId(null);
            }
            approved++;
        }
    }

    private JsonNode balance(Session emp) throws Exception {
        HttpResponse<String> response = get(LEAVE_PATH + "/balances/me?year=2026", emp.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response);
    }

    private String bindingStatus(String processInstanceId) {
        return jdbc.queryForObject(
                "SELECT process_status FROM wf_business_binding WHERE process_instance_id = ?",
                String.class, processInstanceId);
    }

    // ------------------------------------------------------------------
    // 种子与清理
    // ------------------------------------------------------------------

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, leader_user_id, sort_order, status, deleted) VALUES
                (?, 0, '0', 'IT回调测试部门', 'IT_CB_DEPT_14001', ?, 0, 1, 0)
                """, DEPT_ID, USER_MGR_ID);

        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT回调全功能角色', 'IT_CB_ROLE', 4, 0, 1, 0),
                (?, 'IT回调财务角色',   'FINANCE',    4, 1, 1, 0)
                """, ROLE_ALL_ID, ROLE_FINANCE_ID);

        String encodedPassword = passwordEncoder.encode(RAW_PASSWORD);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_cb_emp',  ?, '回调测试员工', ?, 1, 0),
                (?, 'it_cb_mgr',  ?, '回调测试经理', ?, 1, 0),
                (?, 'it_cb_fin1', ?, '回调测试财务甲', ?, 1, 0),
                (?, 'it_cb_fin2', ?, '回调测试财务乙', ?, 1, 0)
                """,
                USER_EMP_ID, encodedPassword, DEPT_ID,
                USER_MGR_ID, encodedPassword, DEPT_ID,
                USER_FIN_1_ID, encodedPassword, DEPT_ID,
                USER_FIN_2_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (14010, 0,     '回调测试目录', 'M', '/callback-test',       NULL,                 NULL,                          1, 1, 1, 0),
                (14011, 14010, '回调测试页',   'C', '/callback-test/index', 'callback/index',     'business:callback:view',      1, 1, 1, 0),
                (14012, 14011, '查询请假',     'F', NULL, NULL, 'business:leave:list',           2, 1, 1, 0),
                (14013, 14011, '提交请假',     'F', NULL, NULL, 'business:leave:create',         3, 1, 1, 0),
                (14014, 14011, '办理销假',     'F', NULL, NULL, 'business:leave:cancel',         4, 1, 1, 0),
                (14015, 14011, '查询报销',     'F', NULL, NULL, 'business:expense:list',         5, 1, 1, 0),
                (14016, 14011, '提交报销',     'F', NULL, NULL, 'business:expense:create',       6, 1, 1, 0),
                (14017, 14011, '查询采购',     'F', NULL, NULL, 'business:purchase:list',        7, 1, 1, 0),
                (14018, 14011, '提交采购',     'F', NULL, NULL, 'business:purchase:create',      8, 1, 1, 0),
                (14019, 14011, '查询用印',     'F', NULL, NULL, 'business:seal:list',            9, 1, 1, 0),
                (14020, 14011, '提交用印',     'F', NULL, NULL, 'business:seal:create',         10, 1, 1, 0),
                (14021, 14011, '同意审批任务', 'F', NULL, NULL, 'workflow:task:approve',        11, 1, 1, 0),
                (14022, 14011, '驳回审批任务', 'F', NULL, NULL, 'workflow:task:reject',         12, 1, 1, 0),
                (14023, 14011, '撤回流程实例', 'F', NULL, NULL, 'workflow:instance:withdraw',   13, 1, 1, 0)
                """);

        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?), (?, ?), (?, ?), (?, ?)",
                USER_EMP_ID, ROLE_ALL_ID,
                USER_MGR_ID, ROLE_ALL_ID,
                USER_FIN_1_ID, ROLE_ALL_ID,
                USER_FIN_2_ID, ROLE_ALL_ID);
        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?), (?, ?)",
                USER_FIN_1_ID, ROLE_FINANCE_ID,
                USER_FIN_2_ID, ROLE_FINANCE_ID);
        for (long menuId = MENU_BASE; menuId <= MENU_END; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ALL_ID, menuId);
        }
    }

    private void deployAll() {
        for (String key : List.of("leaveFlow", "expenseFlow", "purchaseFlow", "sealFlow")) {
            repositoryService.createDeployment()
                    .name(DEPLOYMENT_PREFIX + key)
                    .addClasspathResource("processes/" + key + ".bpmn20.xml")
                    .deploy();
        }
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("""
                DELETE FROM biz_leave_apply
                WHERE applicant_id BETWEEN 14000 AND 14099 OR created_by BETWEEN 14000 AND 14099
                """);
        jdbc.update("DELETE FROM leave_balance WHERE user_id BETWEEN 14000 AND 14099");
        jdbc.update("""
                DELETE FROM biz_expense_apply
                WHERE applicant_id BETWEEN 14000 AND 14099 OR created_by BETWEEN 14000 AND 14099
                """);
        jdbc.update("""
                DELETE FROM biz_purchase_apply
                WHERE applicant_id BETWEEN 14000 AND 14099 OR created_by BETWEEN 14000 AND 14099
                """);
        jdbc.update("""
                DELETE FROM biz_seal_apply
                WHERE applicant_id BETWEEN 14000 AND 14099 OR created_by BETWEEN 14000 AND 14099
                """);
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                   OR operator_id BETWEEN 14000 AND 14099
                """);
        jdbc.update("""
                DELETE FROM wf_process_variable
                WHERE business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                """);
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                   OR initiator_id BETWEEN 14000 AND 14099
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 14000 AND 14099 OR username LIKE 'it_cb_%' OR user_agent LIKE 'OA-CALLBACK-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 14000 AND 14099 OR username LIKE 'it_cb_%' OR user_agent LIKE 'OA-CALLBACK-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 14000 AND 14099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 14000 AND 14099 OR role_id BETWEEN 14000 AND 14099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 14000 AND 14099");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 14000 AND 14099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 14000 AND 14099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 14000 AND 14099");
        Set<String> keys = redis.keys("oa:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private void assertNoResidue() {
        assertThat(count("SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_role_menu WHERE role_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys_user_role WHERE user_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM sys_login_log
                WHERE user_id BETWEEN 14000 AND 14099 OR username LIKE 'it_cb_%' OR user_agent LIKE 'OA-CALLBACK-IT%'
                """)).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id BETWEEN 14000 AND 14099 OR username LIKE 'it_cb_%' OR user_agent LIKE 'OA-CALLBACK-IT%'
                """)).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM leave_balance WHERE user_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_expense_item WHERE apply_id IN (SELECT id FROM biz_expense_apply WHERE applicant_id BETWEEN 14000 AND 14099)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_purchase_apply WHERE applicant_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_purchase_item WHERE apply_id IN (SELECT id FROM biz_purchase_apply WHERE applicant_id BETWEEN 14000 AND 14099)")).isZero();
        assertThat(count("SELECT COUNT(*) FROM biz_seal_apply WHERE applicant_id BETWEEN 14000 AND 14099")).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM wf_business_binding
                WHERE initiator_id BETWEEN 14000 AND 14099
                   OR business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                """)).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM wf_process_variable
                WHERE business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                """)).isZero();
        assertThat(count("""
                SELECT COUNT(*) FROM biz_approval_record
                WHERE operator_id BETWEEN 14000 AND 14099
                   OR business_key LIKE 'LV-%' OR business_key LIKE 'EX-%'
                   OR business_key LIKE 'PO-%' OR business_key LIKE 'SL-%'
                """)).isZero();
        assertThat(count("SELECT COUNT(*) FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ LIKE 'LV-%' OR BUSINESS_KEY_ LIKE 'EX-%' OR BUSINESS_KEY_ LIKE 'PO-%' OR BUSINESS_KEY_ LIKE 'SL-%'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM ACT_RU_TASK RES WHERE EXISTS (SELECT 1 FROM ACT_RE_PROCDEF D WHERE D.ID_ = RES.PROC_DEF_ID_ AND D.KEY_ IN ('leaveFlow','expenseFlow','purchaseFlow','sealFlow') AND D.DEPLOYMENT_ID_ LIKE 'OA-CB-IT-%')")).isZero();
        assertThat(repositoryService.createDeploymentQuery().deploymentNameLike(DEPLOYMENT_PREFIX + "%").count()).isZero();
        Set<String> keys = redis.keys("oa:*");
        assertThat(keys == null ? List.of() : new ArrayList<>(keys)).isEmpty();
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    // ------------------------------------------------------------------
    // HTTP 基础
    // ------------------------------------------------------------------

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", RAW_PASSWORD));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, UA, null);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String bearerToken) throws Exception {
        return request("GET", path, bearerToken, null, UA, null);
    }

    private HttpResponse<String> post(
            String path, String bearerToken, Object body, String userAgent, String idempotencyKey) throws Exception {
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
                .header("User-Agent", userAgent == null ? UA : userAgent);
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
        try {
            return jsonMapper.readTree(response.body());
        } catch (Exception ex) {
            throw new IllegalStateException("响应不是合法 JSON: " + response.body(), ex);
        }
    }

    private JsonNode data(HttpResponse<String> response) {
        return json(response).path("data");
    }

    private record Session(String accessToken, String refreshToken) {
    }
}