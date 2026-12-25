package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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
 * 数据看板聚合指标真实 HTTP 集成测试（Task8.1，默认不随单元测试执行）。
 *
 * <p>覆盖：审批效率（平均耗时、通过率、状态计数、按流程拆分、日期/部门筛选）、部门报销排行
 * （总金额/已通过金额/状态计数/limit 截断与未截断总计）、月度考勤（汇总、8 状态分布、全月每日统计、
 * 缺省月份）、数据范围（本人/本部门/本部门及下级/全公司）、401/403/400、OpenAPI v0.19.0。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class DashboardHttpIT {

    private static final long DEPT_A = 19800L;
    private static final long DEPT_A_CHILD = 19801L;
    private static final long DEPT_B = 19802L;
    private static final long ROLE_ALL = 19800L;
    private static final long ROLE_SELF = 19801L;
    private static final long ROLE_DEPT = 19802L;
    private static final long ROLE_DEPT_CHILD = 19803L;
    private static final long USER_MANAGER = 19800L;
    private static final long USER_EMP_A = 19801L;
    private static final long USER_DEPT_ONLY = 19802L;
    private static final long USER_DEPT_CHILD = 19803L;
    private static final long USER_EMP_CHILD = 19804L;
    private static final long USER_EMP_B = 19805L;
    private static final long USER_NOPERM = 19806L;
    private static final String BASE = "/api/v1/dashboard";
    private static final String UA = "OA-DASH-IT/1.0";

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

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private String rawPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        rawPassword = "DashIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void approvalMetricsScopeDateAndDepartmentFilters() throws Exception {
        Session manager = login("it_dash_manager");
        Session empA = login("it_dash_a");
        Session deptOnly = login("it_dash_dept");
        Session deptChild = login("it_dash_child");
        Session noPerm = login("it_dash_noperm");

        assertThat(get(BASE + "/approval-metrics", null).statusCode()).isEqualTo(401);
        assertForbidden(get(BASE + "/approval-metrics", noPerm.accessToken()));

        // 全公司：8 个实例，已决 6（通过 5 / 驳回 1），通过率 83.33%，平均 7200 秒 = 2.00 小时
        JsonNode all = okData(get(BASE + "/approval-metrics", manager.accessToken()));
        assertThat(all.path("from").isNull()).isTrue();
        assertThat(all.path("to").isNull()).isTrue();
        JsonNode allSummary = all.path("summary");
        assertThat(allSummary.path("totalInstances").asLong()).isEqualTo(8L);
        assertThat(allSummary.path("runningInstances").asLong()).isEqualTo(1L);
        assertThat(allSummary.path("approvedInstances").asLong()).isEqualTo(5L);
        assertThat(allSummary.path("rejectedInstances").asLong()).isEqualTo(1L);
        assertThat(allSummary.path("withdrawnInstances").asLong()).isEqualTo(1L);
        assertThat(allSummary.path("decidedInstances").asLong()).isEqualTo(6L);
        assertDecimal(allSummary, "approvalPassRate", "83.33");
        assertThat(allSummary.path("avgApprovalDurationSeconds").asLong()).isEqualTo(7200L);
        assertDecimal(allSummary, "avgApprovalDurationHours", "2.00");

        JsonNode byProcess = all.path("byProcess");
        assertThat(byProcess.size()).isEqualTo(3);
        assertThat(byProcess.get(0).path("processDefinitionKey").asString()).isEqualTo("expense_apply");
        assertThat(byProcess.get(0).path("totalInstances").asLong()).isEqualTo(5L);
        assertThat(byProcess.get(0).path("approvedInstances").asLong()).isEqualTo(4L);
        assertThat(byProcess.get(0).path("rejectedInstances").asLong()).isEqualTo(1L);
        assertThat(byProcess.get(0).path("decidedInstances").asLong()).isEqualTo(5L);
        assertDecimal(byProcess.get(0), "approvalPassRate", "80.00");
        assertThat(byProcess.get(0).path("avgApprovalDurationSeconds").asLong()).isEqualTo(7920L);
        assertDecimal(byProcess.get(0), "avgApprovalDurationHours", "2.20");
        assertThat(byProcess.get(1).path("processDefinitionKey").asString()).isEqualTo("leave_apply");
        assertThat(byProcess.get(1).path("totalInstances").asLong()).isEqualTo(2L);
        assertThat(byProcess.get(1).path("runningInstances").asLong()).isEqualTo(1L);
        assertDecimal(byProcess.get(1), "approvalPassRate", "100.00");
        assertThat(byProcess.get(1).path("avgApprovalDurationSeconds").asLong()).isEqualTo(3600L);
        assertDecimal(byProcess.get(1), "avgApprovalDurationHours", "1.00");
        assertThat(byProcess.get(2).path("processDefinitionKey").asString()).isEqualTo("purchase_apply");
        assertThat(byProcess.get(2).path("withdrawnInstances").asLong()).isEqualTo(1L);
        assertThat(byProcess.get(2).path("decidedInstances").asLong()).isZero();
        assertDecimal(byProcess.get(2), "approvalPassRate", "0.00");
        assertThat(byProcess.get(2).path("avgApprovalDurationSeconds").asLong()).isZero();
        assertDecimal(byProcess.get(2), "avgApprovalDurationHours", "0.00");

        // 2026-12 日期筛选排除 11 月实例：7 个实例，已决 5，通过 4，通过率 80.00%，平均 2.00 小时
        JsonNode dec = okData(get(BASE + "/approval-metrics?from=2026-12-01&to=2026-12-31",
                manager.accessToken()));
        assertThat(dec.path("from").asString()).isEqualTo("2026-12-01");
        assertThat(dec.path("to").asString()).isEqualTo("2026-12-31");
        JsonNode decSummary = dec.path("summary");
        assertThat(decSummary.path("totalInstances").asLong()).isEqualTo(7L);
        assertThat(decSummary.path("approvedInstances").asLong()).isEqualTo(4L);
        assertThat(decSummary.path("rejectedInstances").asLong()).isEqualTo(1L);
        assertThat(decSummary.path("decidedInstances").asLong()).isEqualTo(5L);
        assertDecimal(decSummary, "approvalPassRate", "80.00");
        assertThat(decSummary.path("avgApprovalDurationSeconds").asLong()).isEqualTo(7200L);
        assertDecimal(decSummary, "avgApprovalDurationHours", "2.00");
        JsonNode decExpense = dec.path("byProcess").get(0);
        assertThat(decExpense.path("processDefinitionKey").asString()).isEqualTo("expense_apply");
        assertThat(decExpense.path("totalInstances").asLong()).isEqualTo(4L);
        assertDecimal(decExpense, "approvalPassRate", "75.00");
        assertThat(decExpense.path("avgApprovalDurationSeconds").asLong()).isEqualTo(8100L);
        assertDecimal(decExpense, "avgApprovalDurationHours", "2.25");

        // 部门二次筛选：仅子部门 1 个已通过实例（3600 秒）
        JsonNode childDept = okData(get(BASE + "/approval-metrics?deptId=" + DEPT_A_CHILD,
                manager.accessToken()));
        assertThat(childDept.path("deptId").asLong()).isEqualTo(DEPT_A_CHILD);
        assertThat(childDept.path("summary").path("totalInstances").asLong()).isEqualTo(1L);
        assertThat(childDept.path("summary").path("approvedInstances").asLong()).isEqualTo(1L);
        assertDecimal(childDept.path("summary"), "approvalPassRate", "100.00");
        assertThat(childDept.path("summary").path("avgApprovalDurationSeconds").asLong()).isEqualTo(3600L);
        assertDecimal(childDept.path("summary"), "avgApprovalDurationHours", "1.00");
        assertThat(childDept.path("byProcess").size()).isEqualTo(1);

        // 本人：仅本人发起的 4 个实例（通过 2 / 驳回 1 / 撤回 1），通过率 66.67%，平均 2.33 小时
        JsonNode self = okData(get(BASE + "/approval-metrics", empA.accessToken()));
        assertThat(self.path("summary").path("totalInstances").asLong()).isEqualTo(4L);
        assertThat(self.path("summary").path("approvedInstances").asLong()).isEqualTo(2L);
        assertThat(self.path("summary").path("rejectedInstances").asLong()).isEqualTo(1L);
        assertThat(self.path("summary").path("withdrawnInstances").asLong()).isEqualTo(1L);
        assertThat(self.path("summary").path("decidedInstances").asLong()).isEqualTo(3L);
        assertDecimal(self.path("summary"), "approvalPassRate", "66.67");
        assertThat(self.path("summary").path("avgApprovalDurationSeconds").asLong()).isEqualTo(8400L);
        assertDecimal(self.path("summary"), "avgApprovalDurationHours", "2.33");

        // 本部门（A）：5 个实例（含管理员发起），不含子部门与 B
        JsonNode dept = okData(get(BASE + "/approval-metrics", deptOnly.accessToken()));
        assertThat(dept.path("summary").path("totalInstances").asLong()).isEqualTo(5L);
        assertThat(dept.path("summary").path("approvedInstances").asLong()).isEqualTo(3L);
        assertThat(dept.path("summary").path("withdrawnInstances").asLong()).isEqualTo(1L);
        assertThat(dept.path("summary").path("decidedInstances").asLong()).isEqualTo(4L);
        assertDecimal(dept.path("summary"), "approvalPassRate", "75.00");
        assertThat(dept.path("summary").path("avgApprovalDurationSeconds").asLong()).isEqualTo(8100L);
        assertDecimal(dept.path("summary"), "avgApprovalDurationHours", "2.25");

        // 本部门及下级（A + A_CHILD）：6 个实例，不含 B
        JsonNode deptAndChild = okData(get(BASE + "/approval-metrics", deptChild.accessToken()));
        assertThat(deptAndChild.path("summary").path("totalInstances").asLong()).isEqualTo(6L);
        assertThat(deptAndChild.path("summary").path("approvedInstances").asLong()).isEqualTo(4L);
        assertThat(deptAndChild.path("summary").path("rejectedInstances").asLong()).isEqualTo(1L);
        assertThat(deptAndChild.path("summary").path("withdrawnInstances").asLong()).isEqualTo(1L);
        assertThat(deptAndChild.path("summary").path("decidedInstances").asLong()).isEqualTo(5L);
        assertDecimal(deptAndChild.path("summary"), "approvalPassRate", "80.00");
        assertThat(deptAndChild.path("summary").path("avgApprovalDurationSeconds").asLong()).isEqualTo(7200L);
        assertDecimal(deptAndChild.path("summary"), "avgApprovalDurationHours", "2.00");

        // 校验：日期倒挂、部门 ID 非正、非法日期
        assertBadRequest(get(BASE + "/approval-metrics?from=2026-12-31&to=2026-12-01",
                manager.accessToken()));
        assertBadRequest(get(BASE + "/approval-metrics?deptId=0", manager.accessToken()));
        assertBadRequest(get(BASE + "/approval-metrics?from=2026-13-01", manager.accessToken()));
    }

    @Test
    void expenseRankingScopeDateLimitAndTotals() throws Exception {
        Session manager = login("it_dash_manager");
        Session empA = login("it_dash_a");
        Session deptOnly = login("it_dash_dept");
        Session deptChild = login("it_dash_child");
        Session empChild = login("it_dash_a_child");
        Session noPerm = login("it_dash_noperm");

        assertThat(get(BASE + "/expense-ranking", null).statusCode()).isEqualTo(401);
        assertForbidden(get(BASE + "/expense-ranking", noPerm.accessToken()));

        // 全公司全时段：3 个部门，总金额 7900.50 / 已通过 5200.50；排行 B > A > A_CHILD
        JsonNode all = okData(get(BASE + "/expense-ranking", manager.accessToken()));
        assertThat(all.path("limit").asInt()).isEqualTo(10);
        assertThat(all.path("totalDepartments").asInt()).isEqualTo(3);
        assertDecimal(all, "grandTotalAmount", "7900.50");
        assertDecimal(all, "grandApprovedAmount", "5200.50");
        JsonNode records = all.path("records");
        assertThat(records.size()).isEqualTo(3);
        assertRank(records.get(0), 1, DEPT_B, "看板市场部", 3, 1, 1, 1, 0,
                "3500.00", "2000.00");
        assertRank(records.get(1), 2, DEPT_A, "看板研发部", 5, 2, 1, 1, 1,
                "2900.50", "1700.50");
        assertRank(records.get(2), 3, DEPT_A_CHILD, "看板研发子部", 1, 1, 0, 0, 0,
                "1500.00", "1500.00");

        // 2026-12 日期筛选排除 11 月单据：总金额 7000.50 / 已通过 5200.50；B 2900.00 > A 2600.50 > A_CHILD 1500.00
        JsonNode dec = okData(get(BASE + "/expense-ranking?from=2026-12-01&to=2026-12-31",
                manager.accessToken()));
        assertThat(dec.path("totalDepartments").asInt()).isEqualTo(3);
        assertDecimal(dec, "grandTotalAmount", "7000.50");
        assertDecimal(dec, "grandApprovedAmount", "5200.50");
        JsonNode decRecords = dec.path("records");
        assertThat(decRecords.size()).isEqualTo(3);
        assertRank(decRecords.get(0), 1, DEPT_B, "看板市场部", 2, 1, 1, 0, 0,
                "2900.00", "2000.00");
        assertRank(decRecords.get(1), 2, DEPT_A, "看板研发部", 4, 2, 1, 1, 0,
                "2600.50", "1700.50");
        assertRank(decRecords.get(2), 3, DEPT_A_CHILD, "看板研发子部", 1, 1, 0, 0, 0,
                "1500.00", "1500.00");

        // limit 截断记录但保留未截断的部门数与总计
        JsonNode limited = okData(get(BASE + "/expense-ranking?limit=1", manager.accessToken()));
        assertThat(limited.path("limit").asInt()).isEqualTo(1);
        assertThat(limited.path("totalDepartments").asInt()).isEqualTo(3);
        assertDecimal(limited, "grandTotalAmount", "7900.50");
        assertDecimal(limited, "grandApprovedAmount", "5200.50");
        assertThat(limited.path("records").size()).isEqualTo(1);
        assertThat(limited.path("records").get(0).path("deptId").asLong()).isEqualTo(DEPT_B);

        // 部门筛选
        JsonNode childOnly = okData(get(BASE + "/expense-ranking?deptId=" + DEPT_A_CHILD,
                manager.accessToken()));
        assertThat(childOnly.path("totalDepartments").asInt()).isEqualTo(1);
        assertDecimal(childOnly, "grandTotalAmount", "1500.00");
        assertDecimal(childOnly, "grandApprovedAmount", "1500.00");
        assertThat(childOnly.path("records").get(0).path("deptId").asLong()).isEqualTo(DEPT_A_CHILD);

        // 本人：仅本人 4 张单据，总金额 2400.00 / 已通过 1200.00
        JsonNode self = okData(get(BASE + "/expense-ranking", empA.accessToken()));
        assertThat(self.path("totalDepartments").asInt()).isEqualTo(1);
        assertDecimal(self, "grandTotalAmount", "2400.00");
        assertDecimal(self, "grandApprovedAmount", "1200.00");
        assertRank(self.path("records").get(0), 1, DEPT_A, "看板研发部", 4, 1, 1, 1, 1,
                "2400.00", "1200.00");
        JsonNode selfDec = okData(get(BASE + "/expense-ranking?from=2026-12-01&to=2026-12-31",
                empA.accessToken()));
        assertDecimal(selfDec, "grandTotalAmount", "2100.00");
        assertDecimal(selfDec, "grandApprovedAmount", "1200.00");
        assertRank(selfDec.path("records").get(0), 1, DEPT_A, "看板研发部", 3, 1, 1, 1, 0,
                "2100.00", "1200.00");

        // 本部门（A）：全公司汇总与 SELF 区分，可见管理员 500.50 单据
        JsonNode dept = okData(get(BASE + "/expense-ranking", deptOnly.accessToken()));
        assertThat(dept.path("totalDepartments").asInt()).isEqualTo(1);
        assertDecimal(dept, "grandTotalAmount", "2900.50");
        assertDecimal(dept, "grandApprovedAmount", "1700.50");
        assertThat(dept.path("records").get(0).path("deptId").asLong()).isEqualTo(DEPT_A);

        // 本部门及下级（A + A_CHILD）：2 个部门，不含 B
        JsonNode deptAndChild = okData(get(BASE + "/expense-ranking", deptChild.accessToken()));
        assertThat(deptAndChild.path("totalDepartments").asInt()).isEqualTo(2);
        assertDecimal(deptAndChild, "grandTotalAmount", "4400.50");
        assertDecimal(deptAndChild, "grandApprovedAmount", "3200.50");
        assertThat(deptAndChild.path("records").get(0).path("deptId").asLong()).isEqualTo(DEPT_A);
        assertThat(deptAndChild.path("records").get(1).path("deptId").asLong()).isEqualTo(DEPT_A_CHILD);

        // 子部门本人：仅 1 条 1500.00
        JsonNode childSelf = okData(get(BASE + "/expense-ranking", empChild.accessToken()));
        assertThat(childSelf.path("totalDepartments").asInt()).isEqualTo(1);
        assertDecimal(childSelf, "grandTotalAmount", "1500.00");
        assertThat(childSelf.path("records").get(0).path("deptId").asLong()).isEqualTo(DEPT_A_CHILD);

        // 校验：limit 越界、日期倒挂、部门 ID 非正
        assertBadRequest(get(BASE + "/expense-ranking?limit=0", manager.accessToken()));
        assertBadRequest(get(BASE + "/expense-ranking?limit=51", manager.accessToken()));
        assertBadRequest(get(BASE + "/expense-ranking?from=2026-12-31&to=2026-12-01",
                manager.accessToken()));
        assertBadRequest(get(BASE + "/expense-ranking?deptId=0", manager.accessToken()));
    }

    @Test
    void attendanceMonthlySummaryDistributionAndDailyByScope() throws Exception {
        Session manager = login("it_dash_manager");
        Session empA = login("it_dash_a");
        Session deptChild = login("it_dash_child");
        Session noPerm = login("it_dash_noperm");

        assertThat(get(BASE + "/attendance-monthly?month=2026-12", null).statusCode()).isEqualTo(401);
        assertForbidden(get(BASE + "/attendance-monthly?month=2026-12", noPerm.accessToken()));

        // 全公司 2026-12：8 条记录，正常 3/迟到 1/缺勤 1/请假 1/出差 1/休息 1，出勤 5；7 名在职员工
        JsonNode all = okData(get(BASE + "/attendance-monthly?month=2026-12", manager.accessToken()));
        assertThat(all.path("month").asString()).isEqualTo("2026-12");
        assertThat(all.path("from").asString()).isEqualTo("2026-12-01");
        assertThat(all.path("to").asString()).isEqualTo("2026-12-31");
        JsonNode summary = all.path("summary");
        assertThat(summary.path("employeeCount").asInt()).isEqualTo(7);
        assertThat(summary.path("requiredWorkdays").asInt()).isPositive();
        assertThat(summary.path("totalExpectedDays").asLong())
                .isEqualTo((long) summary.path("requiredWorkdays").asInt() * 7L);
        assertThat(summary.path("recordDays").asInt()).isEqualTo(8);
        assertThat(summary.path("normalDays").asInt()).isEqualTo(3);
        assertThat(summary.path("lateDays").asInt()).isEqualTo(1);
        assertThat(summary.path("earlyLeaveDays").asInt()).isZero();
        assertThat(summary.path("absentDays").asInt()).isEqualTo(1);
        assertThat(summary.path("leaveDays").asInt()).isEqualTo(1);
        assertThat(summary.path("businessTripDays").asInt()).isEqualTo(1);
        assertThat(summary.path("fieldDays").asInt()).isZero();
        assertThat(summary.path("restDays").asInt()).isEqualTo(1);
        assertThat(summary.path("presentDays").asInt()).isEqualTo(5);

        JsonNode distribution = all.path("statusDistribution");
        assertThat(distribution.size()).isEqualTo(8);
        assertStatusCounts(distribution, 3L, 1L, 0L, 1L, 1L, 1L, 0L, 1L);
        assertThat(distribution.get(0).path("status").asString()).isEqualTo("NORMAL");
        assertThat(distribution.get(0).path("label").asString()).isEqualTo("正常");
        assertThat(distribution.get(7).path("status").asString()).isEqualTo("REST");
        assertThat(distribution.get(7).path("label").asString()).isEqualTo("休息");

        JsonNode daily = all.path("daily");
        assertThat(daily.size()).isEqualTo(31);
        assertThat(daily.get(0).path("date").asString()).isEqualTo("2026-12-01");
        assertThat(daily.get(0).path("recordDays").asLong()).isEqualTo(3L);
        assertThat(daily.get(0).path("normalDays").asLong()).isEqualTo(3L);
        assertThat(daily.get(1).path("date").asString()).isEqualTo("2026-12-02");
        assertThat(daily.get(1).path("recordDays").asLong()).isEqualTo(2L);
        assertThat(daily.get(1).path("lateDays").asLong()).isEqualTo(1L);
        assertThat(daily.get(1).path("absentDays").asLong()).isEqualTo(1L);
        assertThat(daily.get(2).path("leaveDays").asLong()).isEqualTo(1L);
        assertThat(daily.get(2).path("businessTripDays").asLong()).isEqualTo(1L);
        assertThat(daily.get(3).path("restDays").asLong()).isEqualTo(1L);
        assertThat(daily.get(4).path("recordDays").asLong()).isZero();
        assertThat(daily.get(30).path("date").asString()).isEqualTo("2026-12-31");

        // 部门二次筛选：仅子部门 1 名员工 2 条记录（正常 1、出差 1），出勤 2
        JsonNode childDept = okData(get(BASE + "/attendance-monthly?month=2026-12&deptId=" + DEPT_A_CHILD,
                manager.accessToken()));
        assertThat(childDept.path("deptId").asLong()).isEqualTo(DEPT_A_CHILD);
        assertThat(childDept.path("summary").path("employeeCount").asInt()).isEqualTo(1);
        assertThat(childDept.path("summary").path("recordDays").asInt()).isEqualTo(2);
        assertThat(childDept.path("summary").path("normalDays").asInt()).isEqualTo(1);
        assertThat(childDept.path("summary").path("businessTripDays").asInt()).isEqualTo(1);
        assertThat(childDept.path("summary").path("presentDays").asInt()).isEqualTo(2);
        JsonNode childDaily = childDept.path("daily");
        assertThat(childDaily.size()).isEqualTo(31);
        assertThat(childDaily.get(0).path("recordDays").asLong()).isEqualTo(1L);
        assertThat(childDaily.get(0).path("normalDays").asLong()).isEqualTo(1L);
        assertThat(childDaily.get(1).path("recordDays").asLong()).isZero();
        assertThat(childDaily.get(2).path("businessTripDays").asLong()).isEqualTo(1L);

        // 本人：仅 empA 的 4 条记录（正常 1/迟到 1/请假 1/休息 1），出勤 2
        JsonNode self = okData(get(BASE + "/attendance-monthly?month=2026-12", empA.accessToken()));
        assertThat(self.path("summary").path("employeeCount").asInt()).isEqualTo(1);
        assertThat(self.path("summary").path("recordDays").asInt()).isEqualTo(4);
        assertThat(self.path("summary").path("normalDays").asInt()).isEqualTo(1);
        assertThat(self.path("summary").path("lateDays").asInt()).isEqualTo(1);
        assertThat(self.path("summary").path("leaveDays").asInt()).isEqualTo(1);
        assertThat(self.path("summary").path("restDays").asInt()).isEqualTo(1);
        assertThat(self.path("summary").path("presentDays").asInt()).isEqualTo(2);
        assertStatusCounts(self.path("statusDistribution"), 1L, 1L, 0L, 0L, 1L, 0L, 0L, 1L);
        assertThat(self.path("daily").get(0).path("recordDays").asLong()).isEqualTo(1L);
        assertThat(self.path("daily").get(1).path("lateDays").asLong()).isEqualTo(1L);
        assertThat(self.path("daily").get(2).path("leaveDays").asLong()).isEqualTo(1L);
        assertThat(self.path("daily").get(3).path("restDays").asLong()).isEqualTo(1L);

        // 本部门及下级（A + A_CHILD）：6 名员工 6 条记录，出勤 4（正常 2 + 迟到 1 + 出差 1）
        JsonNode deptAndChild = okData(get(BASE + "/attendance-monthly?month=2026-12",
                deptChild.accessToken()));
        assertThat(deptAndChild.path("summary").path("employeeCount").asInt()).isEqualTo(6);
        assertThat(deptAndChild.path("summary").path("recordDays").asInt()).isEqualTo(6);
        assertThat(deptAndChild.path("summary").path("normalDays").asInt()).isEqualTo(2);
        assertThat(deptAndChild.path("summary").path("lateDays").asInt()).isEqualTo(1);
        assertThat(deptAndChild.path("summary").path("leaveDays").asInt()).isEqualTo(1);
        assertThat(deptAndChild.path("summary").path("businessTripDays").asInt()).isEqualTo(1);
        assertThat(deptAndChild.path("summary").path("restDays").asInt()).isEqualTo(1);
        assertThat(deptAndChild.path("summary").path("presentDays").asInt()).isEqualTo(4);

        // 缺省月份：使用服务器当前月，并覆盖当月每一天
        JsonNode current = okData(get(BASE + "/attendance-monthly", manager.accessToken()));
        YearMonth now = YearMonth.now();
        assertThat(current.path("month").asString()).isEqualTo(now.format(DateTimeFormatter.ofPattern("yyyy-MM")));
        assertThat(current.path("from").asString()).isEqualTo(now.atDay(1).toString());
        assertThat(current.path("to").asString()).isEqualTo(now.atEndOfMonth().toString());
        assertThat(current.path("daily").size()).isEqualTo(now.lengthOfMonth());
        assertThat(LocalDate.parse(current.path("daily").get(0).path("date").asString()))
                .isEqualTo(now.atDay(1));

        // 校验：月份非法、部门 ID 非正
        assertBadRequest(get(BASE + "/attendance-monthly?month=2026-13", manager.accessToken()));
        assertBadRequest(get(BASE + "/attendance-monthly?month=2026-12&deptId=0", manager.accessToken()));
    }

    @Test
    void openApiDocumentsDashboardEndpointsAndVersion() throws Exception {
        HttpResponse<String> response = get("/v3/api-docs", null);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode docs = json(response.body());
        assertThat(docs.path("info").path("version").asString()).isEqualTo("v0.19.0");
        JsonNode paths = docs.path("paths");
        assertThat(paths.has("/api/v1/dashboard/approval-metrics")).isTrue();
        assertThat(paths.has("/api/v1/dashboard/expense-ranking")).isTrue();
        assertThat(paths.has("/api/v1/dashboard/attendance-monthly")).isTrue();
        assertThat(paths.path("/api/v1/dashboard/approval-metrics").path("get").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/dashboard/expense-ranking").path("get").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/dashboard/attendance-monthly").path("get").path("security")).isNotEmpty();
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(schemas.has("ApprovalMetricsView")).isTrue();
        assertThat(schemas.has("ApprovalMetricsSummary")).isTrue();
        assertThat(schemas.has("ApprovalProcessMetric")).isTrue();
        assertThat(schemas.has("ExpenseRankingView")).isTrue();
        assertThat(schemas.has("ExpenseDeptRankItem")).isTrue();
        assertThat(schemas.has("AttendanceDashboardView")).isTrue();
        assertThat(schemas.has("AttendanceStatusCount")).isTrue();
        assertThat(schemas.has("AttendanceDailyMetric")).isTrue();
    }

    // ---------------------------------------------------------------------
    // 断言辅助
    // ---------------------------------------------------------------------

    private static void assertRank(
            JsonNode node, int rank, long deptId, String deptName, long applyCount,
            long approvedCount, long runningCount, long rejectedCount, long withdrawnCount,
            String totalAmount, String approvedAmount) {
        assertThat(node.path("rank").asInt()).isEqualTo(rank);
        assertThat(node.path("deptId").asLong()).isEqualTo(deptId);
        assertThat(node.path("deptName").asString()).isEqualTo(deptName);
        assertThat(node.path("applyCount").asLong()).isEqualTo(applyCount);
        assertThat(node.path("approvedCount").asLong()).isEqualTo(approvedCount);
        assertThat(node.path("runningCount").asLong()).isEqualTo(runningCount);
        assertThat(node.path("rejectedCount").asLong()).isEqualTo(rejectedCount);
        assertThat(node.path("withdrawnCount").asLong()).isEqualTo(withdrawnCount);
        assertDecimal(node, "totalAmount", totalAmount);
        assertDecimal(node, "approvedAmount", approvedAmount);
    }

    private static void assertStatusCounts(
            JsonNode distribution, long normal, long late, long earlyLeave, long absent,
            long leave, long businessTrip, long field, long rest) {
        long[] expected = {normal, late, earlyLeave, absent, leave, businessTrip, field, rest};
        assertThat(distribution.size()).isEqualTo(expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertThat(distribution.get(i).path("count").asLong()).isEqualTo(expected[i]);
        }
    }

    private static void assertDecimal(JsonNode node, String field, String expected) {
        assertThat(new BigDecimal(node.path(field).asString())).isEqualByComparingTo(expected);
    }

    private static void assertBadRequest(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(400);
    }

    private void assertForbidden(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(response.body()).path("code").asInt()).isEqualTo(40300);
    }

    private JsonNode okData(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json(response.body());
        assertThat(body.path("code").asInt()).isEqualTo(0);
        return body.path("data");
    }

    private JsonNode json(String body) {
        return jsonMapper.readTree(body);
    }

    // ---------------------------------------------------------------------
    // 数据清理、断言与种子
    // ---------------------------------------------------------------------

    private void cleanUp() {
        jdbc.update("DELETE FROM wf_business_binding WHERE initiator_id BETWEEN 19800 AND 19899 "
                + "OR business_key LIKE 'DASH-IT-%' OR process_instance_id LIKE 'it-dash-%'");
        jdbc.update("DELETE FROM biz_expense_apply WHERE dept_id BETWEEN 19800 AND 19899 "
                + "OR apply_no LIKE 'DASH-IT-%' OR created_by BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM attendance_record WHERE user_id BETWEEN 19800 AND 19899 "
                + "OR created_by BETWEEN 19800 AND 19899 OR dept_id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_oper_log WHERE user_id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_login_log WHERE user_id BETWEEN 19800 AND 19899 "
                + "OR username LIKE 'it_dash_%' OR user_agent LIKE 'OA-DASH-IT%'");
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 19800 AND 19899 OR menu_id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 19800 AND 19899 OR role_id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 19800 AND 19899");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 19800 AND 19899");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE initiator_id BETWEEN 19800 AND 19899 "
                        + "OR business_key LIKE 'DASH-IT-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE dept_id BETWEEN 19800 AND 19899 "
                        + "OR apply_no LIKE 'DASH-IT-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM attendance_record WHERE user_id BETWEEN 19800 AND 19899 "
                        + "OR created_by BETWEEN 19800 AND 19899", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 19800 AND 19899 "
                        + "OR username LIKE 'it_dash_%' OR user_agent LIKE 'OA-DASH-IT%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 19800 AND 19899", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 19800 AND 19899", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 19800 AND 19899", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 19800 AND 19899", Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted) VALUES
                (?, 0, '0', '看板研发部', 'IT_DASH_DEPT_A', 1, 1, 0),
                (?, ?, '0,19800', '看板研发子部', 'IT_DASH_DEPT_A_CHILD', 2, 1, 0),
                (?, 0, '0', '看板市场部', 'IT_DASH_DEPT_B', 3, 1, 0)
                """, DEPT_A, DEPT_A_CHILD, DEPT_A, DEPT_B);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT看板全公司', 'IT_DASH_ALL', 4, 0, 1, 0),
                (?, 'IT看板本人', 'IT_DASH_SELF', 1, 0, 1, 0),
                (?, 'IT看板本部门', 'IT_DASH_DEPT', 2, 0, 1, 0),
                (?, 'IT看板本部门及下级', 'IT_DASH_DEPT_CHILD', 3, 0, 1, 0)
                """, ROLE_ALL, ROLE_SELF, ROLE_DEPT, ROLE_DEPT_CHILD);

        String encoded = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_dash_manager', ?, '看板管理员', ?, 1, 0),
                (?, 'it_dash_a', ?, '看板员工甲', ?, 1, 0),
                (?, 'it_dash_dept', ?, '看板部门主管', ?, 1, 0),
                (?, 'it_dash_child', ?, '看板上级主管', ?, 1, 0),
                (?, 'it_dash_a_child', ?, '看板子部员工', ?, 1, 0),
                (?, 'it_dash_b', ?, '看板市场员工', ?, 1, 0),
                (?, 'it_dash_noperm', ?, '看板无权限', ?, 1, 0)
                """, USER_MANAGER, encoded, DEPT_A,
                USER_EMP_A, encoded, DEPT_A,
                USER_DEPT_ONLY, encoded, DEPT_A,
                USER_DEPT_CHILD, encoded, DEPT_A,
                USER_EMP_CHILD, encoded, DEPT_A_CHILD,
                USER_EMP_B, encoded, DEPT_B,
                USER_NOPERM, encoded, DEPT_A);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission, icon,
                                      sort_order, visible, status, deleted) VALUES
                (19800, 0,     '看板指标测试目录', 'M', '/dashboard-test', NULL, NULL, NULL, 1, 1, 1, 0),
                (19801, 19800, '看板指标查询', 'F', NULL, NULL, 'dashboard:metrics:view', NULL, 2, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """, USER_MANAGER, ROLE_ALL,
                USER_EMP_A, ROLE_SELF,
                USER_DEPT_ONLY, ROLE_DEPT,
                USER_DEPT_CHILD, ROLE_DEPT_CHILD,
                USER_EMP_CHILD, ROLE_SELF,
                USER_EMP_B, ROLE_SELF);

        for (long roleId : new long[] {ROLE_ALL, ROLE_SELF, ROLE_DEPT, ROLE_DEPT_CHILD}) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, 19800L);
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, 19801L);
        }

        // 审批流程绑定：跨 2026-11 / 2026-12，覆盖 COMPLETED / REJECTED / RUNNING / WITHDRAWN 与 3 类流程
        jdbc.update("""
                INSERT INTO wf_business_binding
                    (business_key, business_type, form_key, process_definition_id, process_definition_key,
                     process_instance_id, process_status, initiator_id, initiator_name, initiator_dept_id,
                     started_at, finished_at) VALUES
                ('DASH-IT-P1', 'expense', 'expense_apply', 'proc-expense:1', 'expense_apply',
                 'it-dash-pi-1', 'COMPLETED', ?, '看板员工甲', ?, '2026-12-01 09:00:00', '2026-12-01 11:00:00'),
                ('DASH-IT-P2', 'expense', 'expense_apply', 'proc-expense:1', 'expense_apply',
                 'it-dash-pi-2', 'REJECTED', ?, '看板员工甲', ?, '2026-12-02 09:00:00', '2026-12-02 12:00:00'),
                ('DASH-IT-P3', 'leave', 'leave_apply', 'proc-leave:1', 'leave_apply',
                 'it-dash-pi-3', 'COMPLETED', ?, '看板子部员工', ?, '2026-12-03 09:00:00', '2026-12-03 10:00:00'),
                ('DASH-IT-P4', 'expense', 'expense_apply', 'proc-expense:1', 'expense_apply',
                 'it-dash-pi-4', 'COMPLETED', ?, '看板市场员工', ?, '2026-12-04 09:00:00', '2026-12-04 11:00:00'),
                ('DASH-IT-P5', 'leave', 'leave_apply', 'proc-leave:1', 'leave_apply',
                 'it-dash-pi-5', 'RUNNING', ?, '看板市场员工', ?, '2026-12-05 09:00:00', NULL),
                ('DASH-IT-P6', 'purchase', 'purchase_apply', 'proc-purchase:1', 'purchase_apply',
                 'it-dash-pi-6', 'WITHDRAWN', ?, '看板员工甲', ?, '2026-12-06 09:00:00', '2026-12-06 09:30:00'),
                ('DASH-IT-P7', 'expense', 'expense_apply', 'proc-expense:1', 'expense_apply',
                 'it-dash-pi-7', 'COMPLETED', ?, '看板员工甲', ?, '2026-11-20 09:00:00', '2026-11-20 11:00:00'),
                ('DASH-IT-P8', 'expense', 'expense_apply', 'proc-expense:1', 'expense_apply',
                 'it-dash-pi-8', 'COMPLETED', ?, '看板管理员', ?, '2026-12-08 09:00:00', '2026-12-08 11:00:00')
                """, USER_EMP_A, DEPT_A,
                USER_EMP_A, DEPT_A,
                USER_EMP_CHILD, DEPT_A_CHILD,
                USER_EMP_B, DEPT_B,
                USER_EMP_B, DEPT_B,
                USER_EMP_A, DEPT_A,
                USER_EMP_A, DEPT_A,
                USER_MANAGER, DEPT_A);

        // 报销申请：含 11 月单据、逻辑删除单据与多状态；部门 A=2900.50，子部=1500.00，B=3500.00
        jdbc.update("""
                INSERT INTO biz_expense_apply
                    (apply_no, applicant_id, applicant_name, dept_id, dept_name, title, total_amount,
                     status, payment_status, process_definition_key, deleted, created_by, created_at, updated_at) VALUES
                ('DASH-IT-1', ?, '看板员工甲', ?, '看板研发部', '差旅报销', 1200.00,
                 'APPROVED', 'UNPAID', 'expense_apply', 0, ?, '2026-12-02 10:00:00', '2026-12-02 10:00:00'),
                ('DASH-IT-2', ?, '看板员工甲', ?, '看板研发部', '办公采购', 800.00,
                 'REJECTED', 'UNPAID', 'expense_apply', 0, ?, '2026-12-03 10:00:00', '2026-12-03 10:00:00'),
                ('DASH-IT-3', ?, '看板管理员', ?, '看板研发部', '会议餐费', 500.50,
                 'APPROVED', 'UNPAID', 'expense_apply', 0, ?, '2026-12-04 10:00:00', '2026-12-04 10:00:00'),
                ('DASH-IT-4', ?, '看板员工甲', ?, '看板研发部', '十一月交通', 300.00,
                 'WITHDRAWN', 'UNPAID', 'expense_apply', 0, ?, '2026-11-15 10:00:00', '2026-11-15 10:00:00'),
                ('DASH-IT-5', ?, '看板员工甲', ?, '看板研发部', '测试进行中', 100.00,
                 'RUNNING', 'UNPAID', 'expense_apply', 0, ?, '2026-12-05 10:00:00', '2026-12-05 10:00:00'),
                ('DASH-IT-6', ?, '看板子部员工', ?, '看板研发子部', '住宿报销', 1500.00,
                 'APPROVED', 'UNPAID', 'expense_apply', 0, ?, '2026-12-06 10:00:00', '2026-12-06 10:00:00'),
                ('DASH-IT-7', ?, '看板市场员工', ?, '看板市场部', '市场推广', 2000.00,
                 'APPROVED', 'UNPAID', 'expense_apply', 0, ?, '2026-12-07 10:00:00', '2026-12-07 10:00:00'),
                ('DASH-IT-8', ?, '看板市场员工', ?, '看板市场部', '客户招待', 900.00,
                 'RUNNING', 'UNPAID', 'expense_apply', 0, ?, '2026-12-08 10:00:00', '2026-12-08 10:00:00'),
                ('DASH-IT-9', ?, '看板市场员工', ?, '看板市场部', '十一月差旅', 600.00,
                 'REJECTED', 'UNPAID', 'expense_apply', 0, ?, '2026-11-20 10:00:00', '2026-11-20 10:00:00'),
                ('DASH-IT-10', ?, '看板市场员工', ?, '看板市场部', '已删除单据', 7777.00,
                 'APPROVED', 'UNPAID', 'expense_apply', 1, ?, '2026-12-09 10:00:00', '2026-12-09 10:00:00')
                """, USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_MANAGER, DEPT_A, USER_MANAGER,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_CHILD, DEPT_A_CHILD, USER_EMP_CHILD,
                USER_EMP_B, DEPT_B, USER_EMP_B,
                USER_EMP_B, DEPT_B, USER_EMP_B,
                USER_EMP_B, DEPT_B, USER_EMP_B,
                USER_EMP_B, DEPT_B, USER_EMP_B);

        // 12 月考勤：A 4 条（员工甲）、子部 2 条（子部员工）、B 2 条（市场员工），以及 1 条 11 月记录
        jdbc.update("""
                INSERT INTO attendance_record
                    (user_id, user_name, dept_id, dept_name, attendance_date, status, source,
                     late_minutes, early_leave_minutes, work_minutes, created_by) VALUES
                (?, '看板员工甲', ?, '看板研发部', '2026-12-01', 'NORMAL', 'MANUAL', 0, 0, 480, ?),
                (?, '看板员工甲', ?, '看板研发部', '2026-12-02', 'LATE', 'MANUAL', 10, 0, 470, ?),
                (?, '看板员工甲', ?, '看板研发部', '2026-12-03', 'LEAVE', 'MANUAL', 0, 0, 0, ?),
                (?, '看板员工甲', ?, '看板研发部', '2026-12-04', 'REST', 'MANUAL', 0, 0, 0, ?),
                (?, '看板员工甲', ?, '看板研发部', '2026-11-30', 'NORMAL', 'MANUAL', 0, 0, 480, ?),
                (?, '看板子部员工', ?, '看板研发子部', '2026-12-01', 'NORMAL', 'MANUAL', 0, 0, 480, ?),
                (?, '看板子部员工', ?, '看板研发子部', '2026-12-03', 'BUSINESS_TRIP', 'MANUAL', 0, 0, 0, ?),
                (?, '看板市场员工', ?, '看板市场部', '2026-12-01', 'NORMAL', 'MANUAL', 0, 0, 480, ?),
                (?, '看板市场员工', ?, '看板市场部', '2026-12-02', 'ABSENT', 'MANUAL', 0, 0, 0, ?)
                """, USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_CHILD, DEPT_A_CHILD, USER_EMP_CHILD,
                USER_EMP_CHILD, DEPT_A_CHILD, USER_EMP_CHILD,
                USER_EMP_B, DEPT_B, USER_EMP_B,
                USER_EMP_B, DEPT_B, USER_EMP_B);
    }

    // ---------------------------------------------------------------------
    // HTTP 辅助
    // ---------------------------------------------------------------------

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response.body()).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return request("GET", path, token, null);
    }

    private HttpResponse<String> request(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", UA);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            builder.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private record Session(String accessToken, String refreshToken) {
    }
}