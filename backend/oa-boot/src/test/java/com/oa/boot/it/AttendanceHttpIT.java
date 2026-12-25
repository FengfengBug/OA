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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
 * 考勤与年假统计真实 HTTP 集成测试（Task7.3，默认不随单元测试执行）。
 *
 * <p>覆盖：打卡上/下班生命周期与重复打卡冲突；管理员补录/修正（upsert）及校验；数据范围（本人/本部门/本部门及下级/全公司）
 * 对考勤列表、员工选项、月度汇总与年假统计的过滤；月度汇总应出勤与出勤率；个人年假统计（已初始化/未初始化、月度归属与申请计数）；
 * 全员年假统计汇总与分页筛选；权限 401/403/404/400；操作日志；OpenAPI v0.19.0 与 Flyway V11 结构契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class AttendanceHttpIT {

    private static final long DEPT_A = 19400L;
    private static final long DEPT_B = 19401L;
    private static final long ROLE_MANAGER = 19400L;
    private static final long ROLE_EMPLOYEE = 19401L;
    private static final long ROLE_DEPT_ONLY = 19402L;
    private static final long ROLE_DEPT_CHILD = 19403L;
    private static final long USER_MANAGER = 19400L;
    private static final long USER_EMP_A = 19401L;
    private static final long USER_EMP_B = 19402L;
    private static final long USER_DEPT_ONLY = 19403L;
    private static final long USER_DEPT_CHILD = 19404L;
    private static final long USER_NOPERM = 19405L;
    private static final String BASE = "/api/v1/attendance";
    private static final String UA = "OA-ATTENDANCE-IT/1.0";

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
        rawPassword = "AttIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void clockInOutLifecycleAndSelfMonth() throws Exception {
        Session employee = login("it_att_a");
        Session employeeB = login("it_att_b");
        Session noPerm = login("it_att_noperm");

        JsonNode me = data(request("GET", "/api/v1/auth/me", employee.accessToken(), null, UA));
        assertThat(values(me.path("permissions"))).containsExactlyInAnyOrder(
                "business:attendance:list", "business:attendance:clock");

        // 初始月视图为空；未打卡不生成记录
        JsonNode initial = data(get(BASE + "/records/me?month=2026-12", employee.accessToken()));
        assertThat(initial.path("month").asString()).isEqualTo("2026-12");
        assertThat(initial.path("userId").asLong()).isEqualTo(USER_EMP_A);
        assertThat(initial.path("userName").asString()).isEqualTo("考勤员工甲");
        assertThat(initial.path("records")).isEmpty();
        assertThat(initial.path("todayRecord").isNull()).isTrue();
        assertThat(initial.path("summary").path("requiredWorkdays").asInt()).isEqualTo(19);
        assertThat(initial.path("summary").path("recordDays").asInt()).isZero();

        // 上班打卡（真实服务器当前时间，状态由当前时间决定）
        HttpResponse<String> inResponse = request("POST", BASE + "/clock-in", employee.accessToken(), null, UA);
        assertThat(inResponse.statusCode()).isEqualTo(200);
        JsonNode in = data(inResponse);
        long recordId = in.path("id").asLong();
        assertThat(recordId).isPositive();
        assertThat(in.path("userId").asLong()).isEqualTo(USER_EMP_A);
        assertThat(in.path("userName").asString()).isEqualTo("考勤员工甲");
        assertThat(in.path("deptId").asLong()).isEqualTo(DEPT_A);
        assertThat(in.path("deptName").asString()).isEqualTo("考勤研发部");
        assertThat(in.path("source").asString()).isEqualTo("CLOCK");
        assertThat(in.path("checkInTime").asString()).isNotBlank();
        assertThat(in.path("checkOutTime").isNull()).isTrue();
        assertThat(in.path("status").asString()).isIn("NORMAL", "LATE");
        assertThat(in.path("workMinutes").asInt()).isZero();

        HttpResponse<String> duplicateIn = request("POST", BASE + "/clock-in", employee.accessToken(), null, UA);
        assertThat(duplicateIn.statusCode()).isEqualTo(409);
        assertThat(json(duplicateIn).path("code").asInt()).isEqualTo(40900);
        assertThat(json(duplicateIn).path("message").asString()).contains("已打卡上班");

        // 未上班打卡不能下班打卡
        HttpResponse<String> noCheckIn = request("POST", BASE + "/clock-out", employeeB.accessToken(), null, UA);
        assertThat(noCheckIn.statusCode()).isEqualTo(409);
        assertThat(json(noCheckIn).path("message").asString()).contains("请先完成上班打卡");

        // 下班打卡
        HttpResponse<String> outResponse = request("POST", BASE + "/clock-out", employee.accessToken(), null, UA);
        assertThat(outResponse.statusCode()).isEqualTo(200);
        JsonNode out = data(outResponse);
        assertThat(out.path("id").asLong()).isEqualTo(recordId);
        assertThat(out.path("checkOutTime").asString()).isNotBlank();
        assertThat(out.path("status").asString()).isIn("NORMAL", "LATE", "EARLY_LEAVE");
        assertThat(out.path("workMinutes").asInt()).isGreaterThanOrEqualTo(0);
        assertThat(out.path("earlyLeaveMinutes").asInt()).isGreaterThanOrEqualTo(0);

        HttpResponse<String> duplicateOut = request("POST", BASE + "/clock-out", employee.accessToken(), null, UA);
        assertThat(duplicateOut.statusCode()).isEqualTo(409);
        assertThat(json(duplicateOut).path("message").asString()).contains("已打卡下班");

        // 月视图与当天记录
        JsonNode month = data(get(BASE + "/records/me?month=2026-12", employee.accessToken()));
        assertThat(month.path("records")).hasSize(1);
        assertThat(month.path("records").get(0).path("id").asLong()).isEqualTo(recordId);
        assertThat(month.path("todayRecord").path("id").asLong()).isEqualTo(recordId);
        JsonNode summary = month.path("summary");
        assertThat(summary.path("recordDays").asInt()).isEqualTo(1);
        assertThat(summary.path("presentDays").asInt()).isEqualTo(1);
        assertThat(summary.path("missingDays").asInt()).isEqualTo(18);
        assertThat(summary.path("employeeCount").asInt()).isEqualTo(1);
        assertThat(summary.path("totalExpectedDays").asLong()).isEqualTo(19);
        assertThat(new BigDecimal(summary.path("attendanceRate").asString()))
                .isEqualByComparingTo("5.26");

        // 403 / 400 / 401 与缺省月份
        assertForbidden(get(BASE + "/records/me", noPerm.accessToken()));
        assertForbidden(request("POST", BASE + "/clock-in", noPerm.accessToken(), null, UA));
        assertThat(get(BASE + "/records/me", null).statusCode()).isEqualTo(401);
        assertBadRequest(get(BASE + "/records/me?month=2026-13", employee.accessToken()));
        assertBadRequest(get(BASE + "/records/me?month=2026/12", employee.accessToken()));
        JsonNode defaultMonth = data(get(BASE + "/records/me", employee.accessToken()));
        assertThat(defaultMonth.path("month").asString()).isNotBlank();

        // 操作日志：成功上班/下班各 1 次；失败打卡也记录
        List<Map<String, Object>> logs = jdbc.queryForList("""
                SELECT operation, oper_type, status FROM sys_oper_log
                WHERE module = '考勤管理' AND user_id = ? AND status = 1
                ORDER BY id ASC
                """, USER_EMP_A);
        assertThat(logs.stream().map(row -> row.get("operation")).toList()).containsExactly("上班打卡", "下班打卡");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '考勤管理' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void adminManualRecordsScopeSummaryAndPermissions() throws Exception {
        Session manager = login("it_att_manager");
        Session deptOnly = login("it_att_dept_only");
        Session deptChild = login("it_att_dept_child");
        Session employee = login("it_att_a");
        Session noPerm = login("it_att_noperm");

        // 管理员补录：迟到 20 分钟、下班晚 5 分钟
        HttpResponse<String> created = saveRecord(manager, USER_EMP_A, "2026-12-03", "LATE",
                "2026-12-03T09:20:00", "2026-12-03T18:05:00", "  交通拥堵  ");
        assertThat(created.statusCode()).isEqualTo(200);
        JsonNode first = data(created);
        long firstId = first.path("id").asLong();
        assertThat(first.path("userId").asLong()).isEqualTo(USER_EMP_A);
        assertThat(first.path("status").asString()).isEqualTo("LATE");
        assertThat(first.path("source").asString()).isEqualTo("MANUAL");
        assertThat(first.path("lateMinutes").asInt()).isEqualTo(20);
        assertThat(first.path("earlyLeaveMinutes").asInt()).isZero();
        assertThat(first.path("workMinutes").asInt()).isEqualTo(525);
        assertThat(first.path("remark").asString()).isEqualTo("交通拥堵");
        assertThat(LocalDateTimeText.of(first.path("checkInTime").asString())).isEqualTo("2026-12-03T09:20:00");

        // 同用户同日期 upsert 修正为早退 30 分钟，记录 ID 不变
        HttpResponse<String> updated = saveRecord(manager, USER_EMP_A, "2026-12-03", "EARLY_LEAVE",
                "2026-12-03T09:00:00", "2026-12-03T17:30:00", " 补录修正 ");
        assertThat(updated.statusCode()).isEqualTo(200);
        JsonNode second = data(updated);
        assertThat(second.path("id").asLong()).isEqualTo(firstId);
        assertThat(second.path("status").asString()).isEqualTo("EARLY_LEAVE");
        assertThat(second.path("lateMinutes").asInt()).isZero();
        assertThat(second.path("earlyLeaveMinutes").asInt()).isEqualTo(30);
        assertThat(second.path("workMinutes").asInt()).isEqualTo(510);
        assertThat(second.path("remark").asString()).isEqualTo("补录修正");

        // 其他员工、主管、休息日、缺勤
        assertThat(saveRecord(manager, USER_EMP_B, "2026-12-04", "NORMAL",
                "2026-12-04T09:00:00", "2026-12-04T18:00:00", null).statusCode()).isEqualTo(200);
        assertThat(saveRecord(manager, USER_NOPERM, "2026-12-04", "LEAVE",
                null, null, "年假").statusCode()).isEqualTo(200);
        assertThat(saveRecord(manager, USER_MANAGER, "2026-12-05", "REST",
                null, null, null).statusCode()).isEqualTo(200);
        assertThat(saveRecord(manager, USER_EMP_A, "2026-12-07", "ABSENT",
                null, null, "未到岗").statusCode()).isEqualTo(200);

        // 请求校验 400 / 404
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-26", "NORMAL",
                "2026-12-26T09:00:00", null, null));
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-08", "NORMAL",
                null, null, null));
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-08", "NORMAL",
                "2026-12-09T09:00:00", null, null));
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-08", "LATE",
                "2026-12-08T09:30:00", "2026-12-08T09:20:00", null));
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-08", "SLEEP",
                "2026-12-08T09:00:00", null, null));
        assertBadRequest(saveRecord(manager, USER_EMP_A, "2026-12-08", "LEAVE",
                null, null, "备".repeat(201)));
        assertBadRequest(saveRecord(manager, 0L, "2026-12-08", "LEAVE", null, null, null));
        assertThat(saveRecord(manager, 999999L, "2026-12-08", "LEAVE", null, null, null).statusCode())
                .isEqualTo(404);
        assertForbidden(saveRecord(employee, USER_EMP_A, "2026-12-08", "LEAVE", null, null, null));
        assertForbidden(saveRecord(deptOnly, USER_EMP_B, "2026-12-08", "LEAVE", null, null, "越权补录"));
        assertForbidden(get(BASE + "/records", employee.accessToken()));
        assertForbidden(get(BASE + "/stats/monthly", employee.accessToken()));
        assertForbidden(get(BASE + "/employees", employee.accessToken()));
        assertForbidden(get(BASE + "/records", noPerm.accessToken()));
        assertThat(get(BASE + "/records", null).statusCode()).isEqualTo(401);

        // 列表：全公司 5 条，按日期倒序
        JsonNode all = data(get(BASE + "/records?month=2026-12&size=100", manager.accessToken()));
        assertThat(all.path("total").asLong()).isEqualTo(5);
        assertThat(all.path("records")).hasSize(5);
        assertThat(all.path("records").get(0).path("attendanceDate").asString()).isEqualTo("2026-12-07");
        assertThat(all.path("records").get(1).path("status").asString()).isEqualTo("REST");
        assertThat(all.path("records").get(1).path("attendanceDate").asString()).isEqualTo("2026-12-05");
        assertThat(all.path("records").get(4).path("status").asString()).isEqualTo("EARLY_LEAVE");

        // 数据范围：本部门只看 DEPT_A（manager、empA*2 = 3 条）；本部门及下级看全部 5 条
        JsonNode deptOnlyPage = data(get(BASE + "/records?month=2026-12&size=100", deptOnly.accessToken()));
        assertThat(deptOnlyPage.path("total").asLong()).isEqualTo(3);
        assertThat(deptOnlyPage.path("records").toString()).doesNotContain("考勤员工乙");
        assertThat(data(get(BASE + "/records?month=2026-12&deptId=" + DEPT_B, deptOnly.accessToken()))
                .path("total").asLong()).isZero();
        JsonNode deptChildPage = data(get(BASE + "/records?month=2026-12&size=100", deptChild.accessToken()));
        assertThat(deptChildPage.path("total").asLong()).isEqualTo(5);
        assertThat(deptChildPage.path("records").toString()).contains("考勤员工乙");

        // 列表筛选、排序与分页
        JsonNode byUser = data(get(BASE + "/records?month=2026-12&userId=" + USER_EMP_A, manager.accessToken()));
        assertThat(byUser.path("total").asLong()).isEqualTo(2);
        assertThat(byUser.path("records").get(0).path("attendanceDate").asString()).isEqualTo("2026-12-07");
        assertThat(byUser.path("records").get(1).path("attendanceDate").asString()).isEqualTo("2026-12-03");
        assertThat(data(get(BASE + "/records?month=2026-12&deptId=" + DEPT_B + "&size=100", manager.accessToken()))
                .path("total").asLong()).isEqualTo(2);
        assertThat(data(get(BASE + "/records?month=2026-12&status=ABSENT", manager.accessToken()))
                .path("records").get(0).path("userName").asString()).isEqualTo("考勤员工甲");
        assertThat(data(get(BASE + "/records?month=2026-12&status=ALL", manager.accessToken()))
                .path("total").asLong()).isEqualTo(5);
        assertThat(data(get(BASE + "/records?month=2026-12&keyword=" + enc("员工乙"), manager.accessToken()))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE + "/records?month=2026-12&keyword=" + enc("补录"), manager.accessToken()))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE + "/records?month=2026-12&page=2&size=2", manager.accessToken()))
                .path("records")).hasSize(2);
        assertBadRequest(get(BASE + "/records?month=2026-12&status=DONE", manager.accessToken()));
        assertBadRequest(get(BASE + "/records?month=2026-12&page=0", manager.accessToken()));
        assertBadRequest(get(BASE + "/records?month=2026-12&size=101", manager.accessToken()));
        assertBadRequest(get(BASE + "/records?month=2026-12&keyword=" + enc("字".repeat(65)), manager.accessToken()));
        assertBadRequest(get(BASE + "/records?month=bad", manager.accessToken()));

        // 月度汇总（全公司 6 名启用员工）：19 个工作日 × 6 = 114 应出勤
        JsonNode stats = data(get(BASE + "/stats/monthly?month=2026-12", manager.accessToken()));
        assertThat(stats.path("month").asString()).isEqualTo("2026-12");
        assertThat(stats.path("requiredWorkdays").asInt()).isEqualTo(19);
        JsonNode s = stats.path("summary");
        assertThat(s.path("employeeCount").asInt()).isEqualTo(6);
        assertThat(s.path("totalExpectedDays").asLong()).isEqualTo(114);
        assertThat(s.path("recordDays").asInt()).isEqualTo(5);
        assertThat(s.path("normalDays").asInt()).isEqualTo(1);
        assertThat(s.path("earlyLeaveDays").asInt()).isEqualTo(1);
        assertThat(s.path("absentDays").asInt()).isEqualTo(1);
        assertThat(s.path("leaveDays").asInt()).isEqualTo(1);
        assertThat(s.path("restDays").asInt()).isEqualTo(1);
        assertThat(s.path("presentDays").asInt()).isEqualTo(2);
        assertThat(s.path("missingDays").asInt()).isEqualTo(110);
        assertThat(s.path("earlyLeaveOccurrences").asInt()).isEqualTo(1);
        assertThat(new BigDecimal(s.path("attendanceRate").asString())).isEqualByComparingTo("1.75");

        // 月度汇总按数据范围：本部门（4 人，76 应出勤）；本部门及下级（6 人）
        JsonNode deptStats = data(get(BASE + "/stats/monthly?month=2026-12", deptOnly.accessToken()));
        assertThat(deptStats.path("summary").path("employeeCount").asInt()).isEqualTo(4);
        assertThat(deptStats.path("summary").path("totalExpectedDays").asLong()).isEqualTo(76);
        assertThat(deptStats.path("summary").path("recordDays").asInt()).isEqualTo(3);
        assertThat(deptStats.path("summary").path("missingDays").asInt()).isEqualTo(74);
        assertThat(new BigDecimal(deptStats.path("summary").path("attendanceRate").asString()))
                .isEqualByComparingTo("1.32");
        JsonNode childStats = data(get(BASE + "/stats/monthly?month=2026-12", deptChild.accessToken()));
        assertThat(childStats.path("summary").path("employeeCount").asInt()).isEqualTo(6);
        assertThat(childStats.path("summary").path("recordDays").asInt()).isEqualTo(5);
        JsonNode deptBStats = data(get(BASE + "/stats/monthly?month=2026-12&deptId=" + DEPT_B, manager.accessToken()));
        assertThat(deptBStats.path("summary").path("employeeCount").asInt()).isEqualTo(2);
        assertThat(deptBStats.path("summary").path("totalExpectedDays").asLong()).isEqualTo(38);
        assertThat(deptBStats.path("summary").path("recordDays").asInt()).isEqualTo(2);
        assertThat(deptBStats.path("summary").path("presentDays").asInt()).isEqualTo(1);
        assertThat(new BigDecimal(deptBStats.path("summary").path("attendanceRate").asString()))
                .isEqualByComparingTo("2.63");
        assertBadRequest(get(BASE + "/stats/monthly?month=2026-13", manager.accessToken()));
        assertBadRequest(get(BASE + "/stats/monthly?month=2026-12&deptId=0", manager.accessToken()));

        // 员工选项
        JsonNode employees = data(get(BASE + "/employees", manager.accessToken()));
        assertThat(employees).hasSize(6);
        JsonNode deptEmployees = data(get(BASE + "/employees", deptOnly.accessToken()));
        assertThat(deptEmployees).hasSize(4);
        assertThat(deptEmployees.toString()).doesNotContain("考勤员工乙");
        assertThat(data(get(BASE + "/employees?keyword=" + enc("员工乙"), manager.accessToken()))).hasSize(1);
        assertBadRequest(get(BASE + "/employees?keyword=" + enc("字".repeat(65)), manager.accessToken()));

        // 操作日志：成功 5 次补录（6 次 post 中有 1 次失败? 成功 5 次：first, update, empB, noperm, manager, absent = 6 成功）
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '考勤管理' AND operation = '补录考勤记录' AND status = 1
                """, Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '考勤管理' AND operation = '补录考勤记录' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void annualLeaveMineStatsAndScope() throws Exception {
        Session manager = login("it_att_manager");
        Session deptOnly = login("it_att_dept_only");
        Session deptChild = login("it_att_dept_child");
        Session empA = login("it_att_a");
        Session empB = login("it_att_b");
        Session noPerm = login("it_att_noperm");

        // 个人：已初始化 + APPROVED/CLOSED/RUNNING/REJECTED 组合
        HttpResponse<String> mineResponse = get(BASE + "/annual-leave/me?year=2026", empA.accessToken());
        assertThat(mineResponse.statusCode()).isEqualTo(200);
        JsonNode mine = data(mineResponse);
        assertThat(mine.path("year").asInt()).isEqualTo(2026);
        assertThat(mine.path("userName").asString()).isEqualTo("考勤员工甲");
        assertThat(mine.path("initialized").asBoolean()).isTrue();
        assertThat(decimal(mine, "totalDays")).isEqualByComparingTo("10.0");
        assertThat(decimal(mine, "usedDays")).isEqualByComparingTo("3.5");
        assertThat(decimal(mine, "frozenDays")).isEqualByComparingTo("1.0");
        assertThat(decimal(mine, "availableDays")).isEqualByComparingTo("5.5");
        assertThat(mine.path("applicationCount").asInt()).isEqualTo(4);
        assertThat(mine.path("approvedCount").asInt()).isEqualTo(1);
        assertThat(mine.path("runningCount").asInt()).isEqualTo(1);
        assertThat(mine.path("closedCount").asInt()).isEqualTo(1);
        assertThat(mine.path("rejectedCount").asInt()).isEqualTo(1);
        assertThat(mine.path("withdrawnCount").asInt()).isZero();
        assertThat(mine.path("monthlyUsage")).hasSize(12);
        assertThat(decimal(mine.path("monthlyUsage").get(2), "days")).isEqualByComparingTo("2.0");
        assertThat(decimal(mine.path("monthlyUsage").get(7), "days")).isEqualByComparingTo("1.5");
        assertThat(decimal(mine.path("monthlyUsage").get(0), "days")).isEqualByComparingTo("0.0");
        assertThat(mine.path("applications")).hasSize(4);
        assertThat(mine.path("applications").get(0).path("status").asString()).isEqualTo("REJECTED");
        assertThat(mine.path("applications").get(1).path("status").asString()).isEqualTo("CLOSED");
        assertThat(mine.path("applications").get(1).path("cancelledDays").asString()).isEqualTo("0.5");
        assertThat(mine.path("applications").get(3).path("status").asString()).isEqualTo("APPROVED");

        // 个人：未初始化展示默认 5.0 天
        JsonNode mineB = data(get(BASE + "/annual-leave/me", empB.accessToken()));
        assertThat(mineB.path("year").asInt()).isEqualTo(2026);
        assertThat(mineB.path("initialized").asBoolean()).isFalse();
        assertThat(decimal(mineB, "totalDays")).isEqualByComparingTo("5.0");
        assertThat(decimal(mineB, "availableDays")).isEqualByComparingTo("5.0");
        assertThat(mineB.path("applications")).isEmpty();
        assertBadRequest(get(BASE + "/annual-leave/me?year=1999", empA.accessToken()));
        assertBadRequest(get(BASE + "/annual-leave/me?year=2101", empA.accessToken()));
        assertForbidden(get(BASE + "/annual-leave/me", noPerm.accessToken()));
        assertThat(get(BASE + "/annual-leave/me", null).statusCode()).isEqualTo(401);

        // 全员统计：员工只有 list 权限不可访问
        assertForbidden(get(BASE + "/annual-leave/stats?year=2026", empA.accessToken()));
        assertForbidden(get(BASE + "/annual-leave/stats?year=2026", noPerm.accessToken()));
        assertThat(get(BASE + "/annual-leave/stats?year=2026", null).statusCode()).isEqualTo(401);

        // 全公司：6 人；默认额度 5.0；manager 15.0 + empA 10.0 + 其余 4 人默认 5.0 = 45.0
        HttpResponse<String> statsResponse = get(BASE + "/annual-leave/stats?year=2026&size=100", manager.accessToken());
        assertThat(statsResponse.statusCode()).isEqualTo(200);
        JsonNode stats = data(statsResponse);
        assertThat(stats.path("year").asInt()).isEqualTo(2026);
        assertThat(stats.path("total").asLong()).isEqualTo(6);
        JsonNode summary = stats.path("summary");
        assertThat(summary.path("employeeCount").asInt()).isEqualTo(6);
        assertThat(summary.path("initializedCount").asInt()).isEqualTo(2);
        assertThat(decimal(summary, "totalDays")).isEqualByComparingTo("45.0");
        assertThat(decimal(summary, "usedDays")).isEqualByComparingTo("6.5");
        assertThat(decimal(summary, "frozenDays")).isEqualByComparingTo("1.0");
        assertThat(decimal(summary, "availableDays")).isEqualByComparingTo("37.5");
        assertThat(decimal(summary, "utilizationRate")).isEqualByComparingTo("14.44");
        JsonNode rows = stats.path("records");
        assertThat(rows).hasSize(6);
        assertThat(rows.get(0).path("userId").asLong()).isEqualTo(USER_MANAGER);
        assertThat(rows.get(0).path("totalDays").asString()).isEqualTo("15.0");
        assertThat(rows.get(1).path("userId").asLong()).isEqualTo(USER_EMP_A);
        assertThat(rows.get(1).path("realName").asString()).isEqualTo("考勤员工甲");
        assertThat(rows.get(1).path("initialized").asBoolean()).isTrue();
        assertThat(rows.get(1).path("totalDays").asString()).isEqualTo("10.0");
        assertThat(rows.get(1).path("availableDays").asString()).isEqualTo("5.5");
        assertThat(rows.get(1).path("annualApplicationCount").asInt()).isEqualTo(4);
        assertThat(rows.get(1).path("runningCount").asInt()).isEqualTo(1);
        assertThat(rows.get(1).path("approvedCount").asInt()).isEqualTo(1);
        assertThat(rows.get(1).path("closedCount").asInt()).isEqualTo(1);
        assertThat(rows.get(2).path("userId").asLong()).isEqualTo(USER_DEPT_ONLY);
        assertThat(rows.get(2).path("initialized").asBoolean()).isFalse();
        assertThat(rows.get(2).path("totalDays").asString()).isEqualTo("5.0");
        assertThat(rows.get(3).path("userId").asLong()).isEqualTo(USER_DEPT_CHILD);
        assertThat(rows.get(4).path("userId").asLong()).isEqualTo(USER_EMP_B);
        assertThat(rows.get(5).path("userId").asLong()).isEqualTo(USER_NOPERM);

        // 数据范围：本部门（4 人，初始 2 人，总 35.0，已休 6.5，可用 27.5，使用率 18.57）
        JsonNode deptStats = data(get(BASE + "/annual-leave/stats?year=2026&size=100", deptOnly.accessToken()));
        assertThat(deptStats.path("total").asLong()).isEqualTo(4);
        assertThat(deptStats.path("summary").path("employeeCount").asInt()).isEqualTo(4);
        assertThat(deptStats.path("summary").path("initializedCount").asInt()).isEqualTo(2);
        assertThat(decimal(deptStats.path("summary"), "totalDays")).isEqualByComparingTo("35.0");
        assertThat(decimal(deptStats.path("summary"), "usedDays")).isEqualByComparingTo("6.5");
        assertThat(decimal(deptStats.path("summary"), "availableDays")).isEqualByComparingTo("27.5");
        assertThat(decimal(deptStats.path("summary"), "utilizationRate")).isEqualByComparingTo("18.57");
        assertThat(deptStats.path("records").toString()).doesNotContain("考勤员工乙");

        // 本部门及下级（6 人）与部门筛选、关键字筛选、分页
        JsonNode childStats = data(get(BASE + "/annual-leave/stats?year=2026&size=100", deptChild.accessToken()));
        assertThat(childStats.path("total").asLong()).isEqualTo(6);
        assertThat(childStats.path("summary").path("employeeCount").asInt()).isEqualTo(6);
        JsonNode deptBStats = data(get(BASE + "/annual-leave/stats?year=2026&deptId=" + DEPT_B, manager.accessToken()));
        assertThat(deptBStats.path("total").asLong()).isEqualTo(2);
        assertThat(deptBStats.path("summary").path("initializedCount").asInt()).isZero();
        assertThat(decimal(deptBStats.path("summary"), "totalDays")).isEqualByComparingTo("10.0");
        assertThat(decimal(deptBStats.path("summary"), "utilizationRate")).isEqualByComparingTo("0.00");
        JsonNode keyword = data(get(BASE + "/annual-leave/stats?year=2026&keyword=" + enc("员工甲"), manager.accessToken()));
        assertThat(keyword.path("total").asLong()).isEqualTo(1);
        assertThat(keyword.path("records").get(0).path("userId").asLong()).isEqualTo(USER_EMP_A);
        JsonNode page2 = data(get(BASE + "/annual-leave/stats?year=2026&page=2&size=2", manager.accessToken()));
        assertThat(page2.path("total").asLong()).isEqualTo(6);
        assertThat(page2.path("records")).hasSize(2);
        assertThat(page2.path("records").get(0).path("userId").asLong()).isEqualTo(USER_DEPT_ONLY);
        assertBadRequest(get(BASE + "/annual-leave/stats?year=1999", manager.accessToken()));
        assertBadRequest(get(BASE + "/annual-leave/stats?year=2026&page=0", manager.accessToken()));
        assertBadRequest(get(BASE + "/annual-leave/stats?year=2026&size=101", manager.accessToken()));
        assertBadRequest(get(BASE + "/annual-leave/stats?year=2026&keyword=" + enc("字".repeat(65)), manager.accessToken()));
    }

    @Test
    void openApiAndFlywayContract() throws Exception {
        HttpResponse<String> docsResponse = get("/v3/api-docs", null);
        assertThat(docsResponse.statusCode()).isEqualTo(200);
        JsonNode docs = json(docsResponse);
        assertThat(docs.path("info").path("version").asString()).isEqualTo("v0.19.0");
        JsonNode paths = docs.path("paths");
        assertThat(paths.has("/api/v1/attendance/records/me")).isTrue();
        assertThat(paths.has("/api/v1/attendance/clock-in")).isTrue();
        assertThat(paths.has("/api/v1/attendance/clock-out")).isTrue();
        assertThat(paths.has("/api/v1/attendance/records")).isTrue();
        assertThat(paths.has("/api/v1/attendance/employees")).isTrue();
        assertThat(paths.has("/api/v1/attendance/stats/monthly")).isTrue();
        assertThat(paths.has("/api/v1/attendance/annual-leave/me")).isTrue();
        assertThat(paths.has("/api/v1/attendance/annual-leave/stats")).isTrue();
        assertThat(paths.path("/api/v1/attendance/records/me").path("get").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/attendance/clock-in").path("post").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/attendance/annual-leave/stats").path("get").path("security")).isNotEmpty();
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(schemas.has("SaveAttendanceRecordRequest")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'attendance_record'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '11' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'attendance_record'
                  AND index_name = 'uk_attendance_record_user_date' AND non_unique = 0
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND table_name = 'attendance_record'
                  AND constraint_type = 'CHECK'
                """, Integer.class)).isGreaterThanOrEqualTo(7);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private HttpResponse<String> saveRecord(Session session, Long userId, String date, String status,
            String checkIn, String checkOut, String remark) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userId", userId);
        body.put("attendanceDate", date);
        body.put("status", status);
        if (checkIn != null) body.put("checkInTime", checkIn);
        if (checkOut != null) body.put("checkOutTime", checkOut);
        if (remark != null) body.put("remark", remark);
        return request("POST", BASE + "/records", session.accessToken(), jsonMapper.writeValueAsString(body), UA);
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        return new BigDecimal(node.path(field).asString());
    }

    private void assertBadRequest(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(400);
    }

    private void assertForbidden(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(response).path("code").asInt()).isEqualTo(40300);
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM attendance_record WHERE user_id BETWEEN 19400 AND 19499 OR created_by BETWEEN 19400 AND 19499",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_leave_apply WHERE applicant_id BETWEEN 19400 AND 19499 OR apply_no LIKE 'LV-IT-ATT-%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM leave_balance WHERE user_id BETWEEN 19400 AND 19499", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 19400 AND 19499 OR module = '考勤管理'", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 19400 AND 19499 OR username LIKE 'it_att_%' OR user_agent LIKE 'OA-ATTENDANCE-IT%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 19400 AND 19499", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 19400 AND 19499", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 19400 AND 19499", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 19400 AND 19499", Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted) VALUES
                (?, 0, '0', '考勤研发部', 'IT_ATT_DEPT_A', 1, 1, 0),
                (?, ?, '0,19400', '考勤子部门', 'IT_ATT_DEPT_B', 2, 1, 0)
                """, DEPT_A, DEPT_B, DEPT_A);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT考勤管理员', 'IT_ATT_MANAGER', 4, 0, 1, 0),
                (?, 'IT考勤员工', 'IT_ATT_EMPLOYEE', 1, 0, 1, 0),
                (?, 'IT考勤本部门主管', 'IT_ATT_DEPT_ONLY', 2, 0, 1, 0),
                (?, 'IT考勤上级主管', 'IT_ATT_DEPT_CHILD', 3, 0, 1, 0)
                """, ROLE_MANAGER, ROLE_EMPLOYEE, ROLE_DEPT_ONLY, ROLE_DEPT_CHILD);

        String encoded = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_att_manager', ?, '考勤管理员', ?, 1, 0),
                (?, 'it_att_a', ?, '考勤员工甲', ?, 1, 0),
                (?, 'it_att_b', ?, '考勤员工乙', ?, 1, 0),
                (?, 'it_att_dept_only', ?, '部门主管', ?, 1, 0),
                (?, 'it_att_dept_child', ?, '上级主管', ?, 1, 0),
                (?, 'it_att_noperm', ?, '无权限员工', ?, 1, 0)
                """, USER_MANAGER, encoded, DEPT_A,
                USER_EMP_A, encoded, DEPT_A,
                USER_EMP_B, encoded, DEPT_B,
                USER_DEPT_ONLY, encoded, DEPT_A,
                USER_DEPT_CHILD, encoded, DEPT_A,
                USER_NOPERM, encoded, DEPT_B);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission, icon,
                                      sort_order, visible, status, deleted) VALUES
                (19400, 0,     '考勤测试目录', 'M', '/attendance-test', NULL, NULL, NULL, 1, 1, 1, 0),
                (19401, 19400, '我的考勤',     'F', NULL, NULL, 'business:attendance:list', NULL, 2, 1, 1, 0),
                (19402, 19400, '考勤打卡',     'F', NULL, NULL, 'business:attendance:clock', NULL, 3, 1, 1, 0),
                (19403, 19400, '考勤管理',     'F', NULL, NULL, 'business:attendance:manage', NULL, 4, 1, 1, 0),
                (19404, 19400, '年假统计',     'F', NULL, NULL, 'business:attendance:annual:stats', NULL, 5, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """, USER_MANAGER, ROLE_MANAGER,
                USER_EMP_A, ROLE_EMPLOYEE,
                USER_EMP_B, ROLE_EMPLOYEE,
                USER_DEPT_ONLY, ROLE_DEPT_ONLY,
                USER_DEPT_CHILD, ROLE_DEPT_CHILD);

        for (long menuId = 19400L; menuId <= 19404L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_MANAGER, menuId);
        }
        for (long menuId : new long[] {19400L, 19401L, 19402L}) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_EMPLOYEE, menuId);
        }
        for (long roleId : new long[] {ROLE_DEPT_ONLY, ROLE_DEPT_CHILD}) {
            for (long menuId : new long[] {19400L, 19401L, 19402L, 19403L, 19404L}) {
                jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, menuId);
            }
        }

        // 年假余额：manager 15/3/0，empA 10/3.5/1；其余员工不初始化以验证默认额度展示
        jdbc.update("""
                INSERT INTO leave_balance
                    (user_id, balance_year, total_days, used_days, frozen_days, created_by, updated_by)
                VALUES
                    (?, 2026, 15.0, 3.0, 0.0, ?, ?),
                    (?, 2026, 10.0, 3.5, 1.0, ?, ?)
                """, USER_MANAGER, USER_MANAGER, USER_MANAGER, USER_EMP_A, USER_EMP_A, USER_EMP_A);

        // 年假申请：APPROVED 2.0（3 月）、RUNNING 1.0（7 月）、CLOSED 2.0 取消 0.5（8 月，有效 1.5）、REJECTED 1.0（9 月）
        jdbc.update("""
                INSERT INTO biz_leave_apply
                    (apply_no, applicant_id, applicant_name, dept_id, dept_name, leave_type, start_date, end_date,
                     start_period, end_period, total_days, cancelled_days, reason, status, process_definition_key,
                     deleted, created_by)
                VALUES
                    ('LV-IT-ATT-2026-001', ?, '考勤员工甲', ?, '考勤研发部', 'ANNUAL', '2026-03-02', '2026-03-03',
                     'AM', 'PM', 2.0, 0.0, '年假出行', 'APPROVED', 'leaveFlow', 0, ?),
                    ('LV-IT-ATT-2026-002', ?, '考勤员工甲', ?, '考勤研发部', 'ANNUAL', '2026-07-01', '2026-07-01',
                     'AM', 'PM', 1.0, 0.0, '年假休息', 'RUNNING', 'leaveFlow', 0, ?),
                    ('LV-IT-ATT-2026-003', ?, '考勤员工甲', ?, '考勤研发部', 'ANNUAL', '2026-08-03', '2026-08-04',
                     'AM', 'PM', 2.0, 0.5, '年假出行', 'CLOSED', 'leaveFlow', 0, ?),
                    ('LV-IT-ATT-2026-004', ?, '考勤员工甲', ?, '考勤研发部', 'ANNUAL', '2026-09-01', '2026-09-01',
                     'AM', 'PM', 1.0, 0.0, '年假休息', 'REJECTED', 'leaveFlow', 0, ?)
                """, USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A,
                USER_EMP_A, DEPT_A, USER_EMP_A);
    }

    private void cleanUp() {
        jdbc.update("""
                DELETE FROM attendance_record
                WHERE user_id BETWEEN 19400 AND 19499 OR created_by BETWEEN 19400 AND 19499
                """);
        jdbc.update("DELETE FROM biz_leave_apply WHERE applicant_id BETWEEN 19400 AND 19499 OR apply_no LIKE 'LV-IT-ATT-%'");
        jdbc.update("DELETE FROM leave_balance WHERE user_id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_oper_log WHERE user_id BETWEEN 19400 AND 19499 OR module = '考勤管理'");
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 19400 AND 19499 OR username LIKE 'it_att_%' OR user_agent LIKE 'OA-ATTENDANCE-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 19400 AND 19499 OR menu_id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 19400 AND 19499 OR role_id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 19400 AND 19499");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 19400 AND 19499");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, UA);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String bearerToken) throws Exception {
        return request("GET", path, bearerToken, null, UA);
    }

    private HttpResponse<String> request(String method, String path, String bearerToken, String body,
            String userAgent) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", userAgent == null ? UA : userAgent);
        if (bearerToken != null) {
            builder.header("Authorization", "Bearer " + bearerToken);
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

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private record Session(String accessToken, String refreshToken) {
    }

    private static final class LocalDateTimeText {
        static String of(String value) {
            return value == null ? "" : value.replace("T", "T").substring(0, Math.min(19, value.length()));
        }
    }
}