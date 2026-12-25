package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.alibaba.excel.EasyExcel;
import com.oa.collaboration.file.service.FileObjectStorage;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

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
 * 文件中心与考勤 Excel 导入导出真实 HTTP 集成测试（Task7.4，默认不随单元测试执行）。
 *
 * <p>覆盖：文件上传/下载/删除生命周期与 MinIO 对象真实读写；数据范围（本人/本部门/本部门及下级/全公司）
 * 对文件列表、下载、删除与考勤导出的过滤；manage 删除他人文件与非 manage 403；权限 401/403/404/400；
 * Excel 模板下载、dry-run 预校验、正式导入（失败行不阻断、重复行报错、upsert 幂等）、考勤记录与年假统计导出解析；
 * 操作日志；OpenAPI v0.18.0 与 Flyway V12 结构契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class FileCenterHttpIT {

    private static final long DEPT_A = 19600L;
    private static final long DEPT_B = 19601L;
    private static final long DEPT_C = 19602L;
    private static final long ROLE_MANAGER = 19600L;
    private static final long ROLE_EMPLOYEE = 19601L;
    private static final long ROLE_DEPT_ONLY = 19602L;
    private static final long ROLE_DEPT_CHILD = 19603L;
    private static final long USER_MANAGER = 19600L;
    private static final long USER_EMP_A = 19601L;
    private static final long USER_EMP_B = 19602L;
    private static final long USER_DEPT_ONLY = 19603L;
    private static final long USER_DEPT_CHILD = 19604L;
    private static final long USER_OTHER = 19605L;
    private static final long USER_NOPERM = 19606L;
    private static final String BASE = "/api/v1/files";
    private static final String EXCEL_BASE = "/api/v1/attendance/excel";
    private static final String UA = "OA-FILE-IT/1.0";
    private static final List<String> IMPORT_HEADERS =
            List.of("员工ID", "考勤日期", "考勤状态", "上班时间", "下班时间", "备注");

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
    private FileObjectStorage fileObjectStorage;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private String rawPassword;

    @BeforeEach
    void setUp() {
        cleanUp();
        rawPassword = "FileIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void fileCenterLifecycleScopeAndPermissions() throws Exception {
        Session manager = login("it_file_manager");
        Session empA = login("it_file_a");
        Session empB = login("it_file_b");
        Session deptOnly = login("it_file_dept_only");
        Session deptChild = login("it_file_dept_child");
        Session noPerm = login("it_file_noperm");

        byte[] pdfBytes = "%PDF-1.4 file-center-it-content".getBytes(StandardCharsets.UTF_8);
        HttpResponse<byte[]> uploaded = upload(BASE, empA.accessToken(), "policy-2026.pdf", pdfBytes,
                Map.of("category", "contract", "remark", " 测试合同 "));
        assertThat(uploaded.statusCode()).isEqualTo(200);
        JsonNode created = data(bytesToString(uploaded.body()));
        long fileId = created.path("id").asLong();
        assertThat(fileId).isPositive();
        assertThat(created.path("originalName").asString()).isEqualTo("policy-2026.pdf");
        assertThat(created.path("extension").asString()).isEqualTo("pdf");
        assertThat(created.path("contentType").asString()).isEqualTo("application/pdf");
        assertThat(created.path("sizeBytes").asLong()).isEqualTo(pdfBytes.length);
        assertThat(created.path("category").asString()).isEqualTo("CONTRACT");
        assertThat(created.path("uploaderId").asLong()).isEqualTo(USER_EMP_A);
        assertThat(created.path("uploaderName").asString()).isEqualTo("文件员工甲");
        assertThat(created.path("deptId").asLong()).isEqualTo(DEPT_A);
        assertThat(created.path("deptName").asString()).isEqualTo("文件研发部");
        assertThat(created.path("remark").asString()).isEqualTo("测试合同");
        assertThat(created.path("createdAt").asString()).isNotBlank();
        assertThat(created.has("objectKey")).isFalse();
        assertThat(created.has("sha256")).isFalse();

        // 本人可见，跨部门不可见
        JsonNode ownList = data(get(BASE + "?size=10", empA.accessToken()).body());
        assertThat(ownList.path("total").asLong()).isEqualTo(1);
        assertThat(ownList.path("records").get(0).path("id").asLong()).isEqualTo(fileId);
        JsonNode otherList = data(get(BASE, empB.accessToken()).body());
        assertThat(otherList.path("total").asLong()).isZero();

        // 权限与参数校验
        assertThat(get(BASE, null).statusCode()).isEqualTo(401);
        assertForbidden(get(BASE, noPerm.accessToken()));
        assertForbiddenBytes(upload(BASE, noPerm.accessToken(), "a.pdf", new byte[] {1}, Map.of()));
        assertBadRequest(get(BASE + "?page=0", empA.accessToken()));
        assertBadRequest(get(BASE + "?size=101", empA.accessToken()));
        assertBadRequest(get(BASE + "?category=BAD", empA.accessToken()));
        assertBadRequest(get(BASE + "?keyword=" + enc("字".repeat(65)), empA.accessToken()));
        assertBadRequest(upload(BASE, empA.accessToken(), "malware.exe", new byte[] {1}, Map.of()));
        assertBadRequest(upload(BASE, empA.accessToken(), "empty.pdf", new byte[0], Map.of()));
        assertBadRequest(upload(BASE, empA.accessToken(), "a.pdf", new byte[] {1}, Map.of("category", "BAD")));
        assertBadRequest(upload(BASE, empA.accessToken(), "a.pdf", new byte[] {1},
                Map.of("remark", "备".repeat(201))));
        HttpResponse<byte[]> missingFile = uploadRaw(BASE, empA.accessToken(), null, null, Map.of("category", "GENERAL"));
        assertBadRequest(missingFile);

        // 下载本人文件：二进制一致 + nosniff；不返回 Content-Disposition（浏览器 fetch 对含该头的 PDF 响应会转入下载流程而挂起）
        HttpResponse<byte[]> download = download(fileId, empA.accessToken());
        assertThat(download.statusCode()).isEqualTo(200);
        assertThat(download.body()).isEqualTo(pdfBytes);
        assertThat(download.headers().firstValue("Content-Type").orElse("")).contains("application/pdf");
        assertThat(download.headers().firstValue("Content-Disposition")).isEmpty();
        assertThat(download.headers().firstValue("X-Content-Type-Options").orElse("")).isEqualTo("nosniff");
        assertThat(download(fileId, empB.accessToken()).statusCode()).isEqualTo(404);
        assertThat(download(fileId, null).statusCode()).isEqualTo(401);
        assertThat(download(fileId, noPerm.accessToken()).statusCode()).isEqualTo(403);
        assertThat(download(99999999L, empA.accessToken()).statusCode()).isEqualTo(404);
        assertBadRequest(download(0L, empA.accessToken()));

        // 非上传人且无 manage：跨部门不可见返回 404；本部门主管具备 manage 且在部门范围内允许删除
        assertThat(delete(fileId, empB.accessToken()).statusCode()).isEqualTo(404);
        HttpResponse<byte[]> deptManagedDelete = delete(fileId, deptOnly.accessToken());
        assertThat(deptManagedDelete.statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT deleted FROM sys_file WHERE id = ?", Integer.class, fileId)).isEqualTo(1);
        String objectKey = jdbc.queryForObject("SELECT object_key FROM sys_file WHERE id = ?", String.class, fileId);
        BusinessException missingObject = (BusinessException) catchThrowable(() -> fileObjectStorage.fetch(objectKey));
        assertThat(missingObject).isNotNull();
        assertThat(missingObject.getResultCode()).isEqualTo(ResultCode.NOT_FOUND);

        // 重新上传两个部门文件验证数据范围
        long fileA = data(bytesToString(upload(BASE, empA.accessToken(), "doc-a.txt",
                "hello-a".getBytes(StandardCharsets.UTF_8), Map.of()).body())).path("id").asLong();
        long fileB = data(bytesToString(upload(BASE, empB.accessToken(), "doc-b.txt",
                "hello-b".getBytes(StandardCharsets.UTF_8), Map.of()).body())).path("id").asLong();

        JsonNode deptOnlyList = data(get(BASE + "?size=10", deptOnly.accessToken()).body());
        assertThat(deptOnlyList.path("total").asLong()).isEqualTo(1);
        assertThat(deptOnlyList.path("records").get(0).path("id").asLong()).isEqualTo(fileA);
        JsonNode deptChildList = data(get(BASE + "?size=10", deptChild.accessToken()).body());
        assertThat(deptChildList.path("total").asLong()).isEqualTo(2);
        assertThat(deptChildList.path("records").toString()).doesNotContain("文件员工丙");
        JsonNode managerList = data(get(BASE + "?size=10", manager.accessToken()).body());
        assertThat(managerList.path("total").asLong()).isEqualTo(2);

        // 筛选：关键字（文件名/上传人/备注）与分类
        JsonNode keyword = data(get(BASE + "?keyword=" + enc("文件员工甲"), manager.accessToken()).body());
        assertThat(keyword.path("total").asLong()).isEqualTo(1);
        assertThat(keyword.path("records").get(0).path("id").asLong()).isEqualTo(fileA);
        JsonNode category = data(get(BASE + "?category=GENERAL", manager.accessToken()).body());
        assertThat(category.path("total").asLong()).isEqualTo(2);

        // 普通员工无 manage：删除自己的可以，删除同部门别人文件 403（需要可构造同 dept 的两个人）
        // 这里 empB 删除自己可成功；empA 删除自己可成功
        assertThat(delete(fileB, empB.accessToken()).statusCode()).isEqualTo(200);
        assertForbiddenBytes(delete(fileA, deptChild.accessToken()));
        assertThat(delete(fileA, manager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_file WHERE id IN (?, ?) AND deleted = 0",
                Integer.class, fileA, fileB)).isZero();

        // 操作日志
        List<Map<String, Object>> logs = jdbc.queryForList("""
                SELECT operation, oper_type, status FROM sys_oper_log
                WHERE module = '文件中心' AND user_id BETWEEN 19600 AND 19699 AND status = 1
                ORDER BY id ASC
                """);
        assertThat(logs.stream().map(row -> row.get("operation")).toList())
                .contains("上传文件", "删除文件");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '文件中心' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void excelTemplateDryRunImportExportsAndScope() throws Exception {
        Session manager = login("it_file_manager");
        Session empA = login("it_file_a");
        Session deptOnly = login("it_file_dept_only");
        Session noPerm = login("it_file_noperm");

        // 模板权限：普通员工与无权限账号 403；未登录 401
        assertThat(get(EXCEL_BASE + "/template", null).statusCode()).isEqualTo(401);
        assertForbiddenBytes(getBytes(EXCEL_BASE + "/template", empA.accessToken()));
        assertForbidden(get(EXCEL_BASE + "/template", noPerm.accessToken()));

        // 模板下载与表头解析
        HttpResponse<byte[]> template = getBytes(EXCEL_BASE + "/template", manager.accessToken());
        assertThat(template.statusCode()).isEqualTo(200);
        assertThat(template.headers().firstValue("Content-Type").orElse(""))
                .contains("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(template.headers().firstValue("Content-Disposition").orElse("")).contains("attachment");
        assertThat(template.body()[0]).isEqualTo((byte) 'P');
        List<Map<Integer, String>> templateHeader = readRows(template.body(), 0, 0);
        assertThat(templateHeader).hasSize(1);
        for (int i = 0; i < IMPORT_HEADERS.size(); i++) {
            assertThat(cell(templateHeader.get(0), i)).isEqualTo(IMPORT_HEADERS.get(i));
        }
        List<Map<Integer, String>> instructions = readRows(template.body(), 1, 0);
        assertThat(instructions.stream().map(row -> cell(row, 0)).toList())
                .anyMatch(line -> line.contains("填写说明"));

        // 空月导出仍有表头
        HttpResponse<byte[]> emptyExport = getBytes(EXCEL_BASE + "/records/export?month=2026-12", manager.accessToken());
        assertThat(emptyExport.statusCode()).isEqualTo(200);
        assertThat(readRows(emptyExport.body(), 0, 1)).isEmpty();
        assertThat(cell(readRows(emptyExport.body(), 0, 0).get(0), 0)).isEqualTo("序号");

        // 准备导入工作簿：3 行合法 + 4 行非法（重复键、员工不存在、未来日期、缺少上班时间）
        byte[] importWorkbook = writeImportWorkbook(List.of(
                List.of(String.valueOf(USER_EMP_A), "2026-12-01", "NORMAL", "09:00", "18:00", "导入正常"),
                List.of(String.valueOf(USER_EMP_A), "2026-12-02", "迟到", "09:15", "18:00", ""),
                List.of(String.valueOf(USER_EMP_A), "2026-12-01", "NORMAL", "09:00", "18:00", "重复键"),
                List.of(String.valueOf(USER_EMP_B), "2026-12-03", "LEAVE", "", "", "休假"),
                List.of("999999", "2026-12-04", "NORMAL", "09:00", "18:00", ""),
                List.of(String.valueOf(USER_EMP_A), "2099-01-01", "NORMAL", "09:00", "18:00", ""),
                List.of(String.valueOf(USER_EMP_A), "2026-12-04", "NORMAL", "", "18:00", "")));

        // 无权限账号导入/导出 403
        assertForbiddenBytes(upload(EXCEL_BASE + "/import", empA.accessToken(), "import.xlsx", importWorkbook, Map.of()));
        assertForbiddenBytes(getBytes(EXCEL_BASE + "/records/export?month=2026-12", empA.accessToken()));
        assertForbiddenBytes(getBytes(EXCEL_BASE + "/annual-leave/export?year=2026", empA.accessToken()));
        assertForbiddenBytes(getBytes(EXCEL_BASE + "/annual-leave/export?year=2026", noPerm.accessToken()));

        // dry-run 预校验：不落库
        HttpResponse<byte[]> dryResponse = upload(EXCEL_BASE + "/import?dryRun=true",
                manager.accessToken(), "import.xlsx", importWorkbook, Map.of());
        assertThat(dryResponse.statusCode()).isEqualTo(200);
        JsonNode dry = data(bytesToString(dryResponse.body()));
        assertThat(dry.path("dryRun").asBoolean()).isTrue();
        assertThat(dry.path("totalRows").asInt()).isEqualTo(7);
        assertThat(dry.path("successCount").asInt()).isEqualTo(3);
        assertThat(dry.path("failureCount").asInt()).isEqualTo(4);
        assertThat(dry.path("errorsTruncated").asBoolean()).isFalse();
        assertThat(dry.path("errors")).hasSize(4);
        assertThat(errorRows(dry)).containsExactly(4, 6, 7, 8);
        assertThat(dry.path("errors").get(0).path("message").asString()).contains("重复的员工ID与考勤日期");
        assertThat(dry.path("errors").get(1).path("message").asString()).contains("员工不存在或已停用");
        assertThat(dry.path("errors").get(2).path("message").asString()).contains("考勤日期不能晚于今天");
        assertThat(dry.path("errors").get(3).path("message").asString()).contains("必须填写上班时间");
        assertThat(countAttendance()).isZero();

        // 正式导入：成功 3 行，失败 4 行，校验/落库规则与手工补录一致
        HttpResponse<byte[]> formalResponse = upload(EXCEL_BASE + "/import",
                manager.accessToken(), "import.xlsx", importWorkbook, Map.of());
        assertThat(formalResponse.statusCode()).isEqualTo(200);
        JsonNode formal = data(bytesToString(formalResponse.body()));
        assertThat(formal.path("dryRun").asBoolean()).isFalse();
        assertThat(formal.path("successCount").asInt()).isEqualTo(3);
        assertThat(formal.path("failureCount").asInt()).isEqualTo(4);
        assertThat(countAttendance()).isEqualTo(3);

        Map<String, Object> lateRow = jdbc.queryForMap("""
                SELECT id, status, late_minutes, work_minutes, source, remark, created_by, check_in_time
                FROM attendance_record WHERE user_id = ? AND attendance_date = '2026-12-02'
                """, USER_EMP_A);
        assertThat(lateRow.get("status")).isEqualTo("LATE");
        assertThat(((Number) lateRow.get("late_minutes")).intValue()).isEqualTo(15);
        assertThat(((Number) lateRow.get("work_minutes")).intValue()).isEqualTo(525);
        assertThat(lateRow.get("source")).isEqualTo("MANUAL");
        assertThat(((Number) lateRow.get("created_by")).longValue()).isEqualTo(USER_MANAGER);

        // 再次导入合法行：upsert 幂等，记录数不变且 id 不变
        long lateIdBefore = ((Number) lateRow.get("id")).longValue();
        byte[] upsertWorkbook = writeImportWorkbook(List.of(
                List.of(String.valueOf(USER_EMP_A), "2026-12-02", "EARLY_LEAVE", "09:00", "17:30", "修正早退")));
        JsonNode upsert = data(bytesToString(upload(EXCEL_BASE + "/import",
                manager.accessToken(), "upsert.xlsx", upsertWorkbook, Map.of()).body()));
        assertThat(upsert.path("successCount").asInt()).isEqualTo(1);
        assertThat(countAttendance()).isEqualTo(3);
        Map<String, Object> updated = jdbc.queryForMap("""
                SELECT id, status, early_leave_minutes, remark FROM attendance_record
                WHERE user_id = ? AND attendance_date = '2026-12-02'
                """, USER_EMP_A);
        assertThat(((Number) updated.get("id")).longValue()).isEqualTo(lateIdBefore);
        assertThat(updated.get("status")).isEqualTo("EARLY_LEAVE");
        assertThat(((Number) updated.get("early_leave_minutes")).intValue()).isEqualTo(30);
        assertThat(updated.get("remark")).isEqualTo("修正早退");

        // 非法文件：扩展名/损坏文件/错误表头/空数据/表头数量
        assertBadRequest(upload(EXCEL_BASE + "/import", manager.accessToken(), "import.csv",
                importWorkbook, Map.of()));
        assertBadRequest(upload(EXCEL_BASE + "/import", manager.accessToken(), "broken.xlsx",
                "not-a-zip".getBytes(StandardCharsets.UTF_8), Map.of()));
        assertBadRequest(upload(EXCEL_BASE + "/import", manager.accessToken(), "wrong-header.xlsx",
                writeRawWorkbook(List.of("员工ID", "日期"), List.of(List.of("1", "2026-12-01"))), Map.of()));
        assertBadRequest(upload(EXCEL_BASE + "/import", manager.accessToken(), "empty.xlsx",
                writeRawWorkbook(IMPORT_HEADERS, List.of()), Map.of()));
        assertBadRequest(upload(EXCEL_BASE + "/import", manager.accessToken(), "no-file.xlsx", null, Map.of()));
        assertBadRequest(getBytes(EXCEL_BASE + "/records/export?month=2026-13", manager.accessToken()));
        assertBadRequest(getBytes(EXCEL_BASE + "/records/export?month=2026-12&keyword=" + enc("字".repeat(65)),
                manager.accessToken()));
        assertBadRequest(getBytes(EXCEL_BASE + "/annual-leave/export?year=1999", manager.accessToken()));

        // 考勤导出：全公司 3 行，包含中文状态/时间/来源
        HttpResponse<byte[]> exportAll = getBytes(EXCEL_BASE + "/records/export?month=2026-12", manager.accessToken());
        assertThat(exportAll.statusCode()).isEqualTo(200);
        List<Map<Integer, String>> exportRows = readRows(exportAll.body(), 0, 1);
        assertThat(exportRows).hasSize(3);
        assertThat(exportRows.stream().map(row -> cell(row, 2)).toList())
                .containsExactlyInAnyOrder("文件员工甲", "文件员工甲", "文件员工乙");
        assertThat(exportRows.stream().map(row -> cell(row, 5)).toList())
                .containsExactlyInAnyOrder("正常", "早退", "请假");
        Map<Integer, String> earlyRow = exportRows.stream()
                .filter(row -> cell(row, 4).equals("2026-12-02")).findFirst().orElseThrow();
        assertThat(cell(earlyRow, 1)).isEqualTo(String.valueOf(USER_EMP_A));
        assertThat(cell(earlyRow, 6)).isEqualTo("09:00");
        assertThat(cell(earlyRow, 7)).isEqualTo("17:30");
        assertThat(cell(earlyRow, 9)).isEqualTo("30");
        assertThat(cell(earlyRow, 11)).isEqualTo("手工补录");
        assertThat(cell(earlyRow, 12)).isEqualTo("修正早退");

        // 按状态/关键字/用户筛选导出
        byte[] exportLate = getBytes(EXCEL_BASE + "/records/export?month=2026-12&status=LATE",
                manager.accessToken()).body();
        assertThat(readRows(exportLate, 0, 1)).isEmpty();
        byte[] exportLeave = getBytes(EXCEL_BASE + "/records/export?month=2026-12&status=LEAVE",
                manager.accessToken()).body();
        assertThat(readRows(exportLeave, 0, 1)).hasSize(1);
        assertThat(cell(readRows(exportLeave, 0, 1).get(0), 2)).isEqualTo("文件员工乙");
        byte[] exportUser = getBytes(EXCEL_BASE + "/records/export?month=2026-12&userId=" + USER_EMP_B,
                manager.accessToken()).body();
        assertThat(readRows(exportUser, 0, 1)).hasSize(1);
        byte[] exportKeyword = getBytes(EXCEL_BASE + "/records/export?month=2026-12&keyword=" + enc("修正"),
                manager.accessToken()).body();
        assertThat(readRows(exportKeyword, 0, 1)).hasSize(1);

        // 数据范围：本部门主管仅导出本部门（2 行，不含子部门员工乙）
        HttpResponse<byte[]> deptOnlyExport = getBytes(EXCEL_BASE + "/records/export?month=2026-12",
                deptOnly.accessToken());
        assertThat(deptOnlyExport.statusCode()).isEqualTo(200);
        List<Map<Integer, String>> deptRows = readRows(deptOnlyExport.body(), 0, 1);
        assertThat(deptRows).hasSize(2);
        assertThat(deptRows.stream().map(row -> cell(row, 2)).toList()).containsOnly("文件员工甲");

        // 年假统计导出：全公司 7 人（种子 7 个启用用户）
        HttpResponse<byte[]> annualAll = getBytes(EXCEL_BASE + "/annual-leave/export?year=2026",
                manager.accessToken());
        assertThat(annualAll.statusCode()).isEqualTo(200);
        List<Map<Integer, String>> annualRows = readRows(annualAll.body(), 0, 1);
        assertThat(annualRows).hasSize(7);
        List<Map<Integer, String>> summaryRows = readRows(annualAll.body(), 1, 1);
        assertThat(summaryRows.stream().filter(row -> cell(row, 0).equals("员工数")).findFirst()
                .map(row -> cell(row, 1)).orElse("")).isEqualTo("7");
        assertThat(summaryRows.stream().filter(row -> cell(row, 0).equals("统计年度")).findFirst()
                .map(row -> cell(row, 1)).orElse("")).isEqualTo("2026");
        // 本部门主管仅导出本部门 5 人：manager、empA、dept_only、dept_child、noperm
        byte[] annualDept = getBytes(EXCEL_BASE + "/annual-leave/export?year=2026",
                deptOnly.accessToken()).body();
        List<Map<Integer, String>> annualDeptRows = readRows(annualDept, 0, 1);
        assertThat(annualDeptRows).hasSize(5);
        assertThat(annualDeptRows.stream().map(row -> cell(row, 2)).toList()).doesNotContain("文件员工乙");

        // 操作日志：导入（dry-run + 正式）与导出均记录
        List<String> operations = jdbc.queryForList("""
                SELECT operation FROM sys_oper_log
                WHERE module = '考勤管理' AND user_id = ? AND status = 1
                ORDER BY id ASC
                """, String.class, USER_MANAGER);
        assertThat(operations).contains("导入考勤Excel", "导出考勤记录", "导出年假统计");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '考勤管理' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(1);
    }

    @Test
    void openApiAndFlywayContract() throws Exception {
        HttpResponse<String> docsResponse = get("/v3/api-docs", null);
        assertThat(docsResponse.statusCode()).isEqualTo(200);
        JsonNode docs = json(docsResponse.body());
        assertThat(docs.path("info").path("version").asString()).isEqualTo("v0.18.0");
        JsonNode paths = docs.path("paths");
        assertThat(paths.has("/api/v1/files")).isTrue();
        assertThat(paths.has("/api/v1/files/{id}/download")).isTrue();
        assertThat(paths.has("/api/v1/files/{id}")).isTrue();
        assertThat(paths.has("/api/v1/attendance/excel/template")).isTrue();
        assertThat(paths.has("/api/v1/attendance/excel/import")).isTrue();
        assertThat(paths.has("/api/v1/attendance/excel/records/export")).isTrue();
        assertThat(paths.has("/api/v1/attendance/excel/annual-leave/export")).isTrue();
        assertThat(paths.path("/api/v1/files").path("get").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/files").path("post").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/attendance/excel/import").path("post").path("security")).isNotEmpty();
        assertThat(docs.path("components").path("schemas").has("FileView")).isTrue();
        assertThat(docs.path("components").path("schemas").has("AttendanceImportResult")).isTrue();
        assertThat(docs.path("components").path("schemas").has("AttendanceImportError")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'sys_file'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '12' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'sys_file'
                  AND index_name = 'uk_sys_file_object_key' AND non_unique = 0
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND table_name = 'sys_file'
                  AND constraint_type = 'CHECK'
                """, Integer.class)).isGreaterThanOrEqualTo(4);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private int countAttendance() {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM attendance_record WHERE user_id BETWEEN 19600 AND 19699", Integer.class);
    }

    private List<Integer> errorRows(JsonNode result) {
        List<Integer> rows = new ArrayList<>();
        for (JsonNode error : result.path("errors")) {
            rows.add(error.path("rowNumber").asInt());
        }
        return rows;
    }

    private void assertBadRequest(HttpResponse<?> response) {
        assertThat(response.statusCode()).isEqualTo(400);
    }

    private void assertForbidden(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(response.body()).path("code").asInt()).isEqualTo(40300);
    }

    private void assertForbiddenBytes(HttpResponse<byte[]> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(bytesToString(response.body())).path("code").asInt()).isEqualTo(40300);
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_file WHERE uploader_id BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM attendance_record WHERE user_id BETWEEN 19600 AND 19699 OR created_by BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 19600 AND 19699 OR module IN ('文件中心', '考勤管理')",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 19600 AND 19699 OR username LIKE 'it_file_%' OR user_agent LIKE 'OA-FILE-IT%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 19600 AND 19699",
                Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted) VALUES
                (?, 0, '0', '文件研发部', 'IT_FILE_DEPT_A', 1, 1, 0),
                (?, ?, '0,19600', '文件子部门', 'IT_FILE_DEPT_B', 2, 1, 0),
                (?, 0, '0', '文件其他部门', 'IT_FILE_DEPT_C', 3, 1, 0)
                """, DEPT_A, DEPT_B, DEPT_A, DEPT_C);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT文件管理员', 'IT_FILE_MANAGER', 4, 0, 1, 0),
                (?, 'IT文件员工', 'IT_FILE_EMPLOYEE', 1, 0, 1, 0),
                (?, 'IT文件本部门主管', 'IT_FILE_DEPT_ONLY', 2, 0, 1, 0),
                (?, 'IT文件上级主管', 'IT_FILE_DEPT_CHILD', 3, 0, 1, 0)
                """, ROLE_MANAGER, ROLE_EMPLOYEE, ROLE_DEPT_ONLY, ROLE_DEPT_CHILD);

        String encoded = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_file_manager', ?, '文件管理员', ?, 1, 0),
                (?, 'it_file_a', ?, '文件员工甲', ?, 1, 0),
                (?, 'it_file_b', ?, '文件员工乙', ?, 1, 0),
                (?, 'it_file_dept_only', ?, '文件部门主管', ?, 1, 0),
                (?, 'it_file_dept_child', ?, '文件上级主管', ?, 1, 0),
                (?, 'it_file_other', ?, '文件其他员工', ?, 1, 0),
                (?, 'it_file_noperm', ?, '文件无权限', ?, 1, 0)
                """, USER_MANAGER, encoded, DEPT_A,
                USER_EMP_A, encoded, DEPT_A,
                USER_EMP_B, encoded, DEPT_B,
                USER_DEPT_ONLY, encoded, DEPT_A,
                USER_DEPT_CHILD, encoded, DEPT_A,
                USER_OTHER, encoded, DEPT_C,
                USER_NOPERM, encoded, DEPT_A);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission, icon,
                                      sort_order, visible, status, deleted) VALUES
                (19600, 0,     '文件考勤测试目录', 'M', '/file-test', NULL, NULL, NULL, 1, 1, 1, 0),
                (19601, 19600, '文件查询', 'F', NULL, NULL, 'collaboration:file:list', NULL, 2, 1, 1, 0),
                (19602, 19600, '文件上传', 'F', NULL, NULL, 'collaboration:file:upload', NULL, 3, 1, 1, 0),
                (19603, 19600, '文件下载', 'F', NULL, NULL, 'collaboration:file:download', NULL, 4, 1, 1, 0),
                (19604, 19600, '文件删除', 'F', NULL, NULL, 'collaboration:file:delete', NULL, 5, 1, 1, 0),
                (19605, 19600, '文件管理', 'F', NULL, NULL, 'collaboration:file:manage', NULL, 6, 1, 1, 0),
                (19606, 19600, '考勤管理', 'F', NULL, NULL, 'business:attendance:manage', NULL, 7, 1, 1, 0),
                (19607, 19600, '年假统计', 'F', NULL, NULL, 'business:attendance:annual:stats', NULL, 8, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """, USER_MANAGER, ROLE_MANAGER,
                USER_EMP_A, ROLE_EMPLOYEE,
                USER_EMP_B, ROLE_EMPLOYEE,
                USER_DEPT_ONLY, ROLE_DEPT_ONLY,
                USER_DEPT_CHILD, ROLE_DEPT_CHILD);

        for (long menuId = 19600L; menuId <= 19607L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_MANAGER, menuId);
        }
        for (long menuId = 19600L; menuId <= 19604L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_EMPLOYEE, menuId);
        }
        for (long menuId = 19600L; menuId <= 19607L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_DEPT_ONLY, menuId);
        }
        for (long menuId : new long[] {19600L, 19601L, 19603L}) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_DEPT_CHILD, menuId);
        }

        jdbc.update("""
                INSERT INTO leave_balance
                    (user_id, balance_year, total_days, used_days, frozen_days, created_by, updated_by)
                VALUES
                    (?, 2026, 10.0, 3.5, 1.0, ?, ?)
                """, USER_EMP_A, USER_EMP_A, USER_EMP_A);
    }

    private void cleanUp() {
        jdbc.update("DELETE FROM sys_file WHERE uploader_id BETWEEN 19600 AND 19699");
        jdbc.update("""
                DELETE FROM attendance_record
                WHERE user_id BETWEEN 19600 AND 19699 OR created_by BETWEEN 19600 AND 19699
                """);
        jdbc.update("DELETE FROM leave_balance WHERE user_id BETWEEN 19600 AND 19699");
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 19600 AND 19699 OR module IN ('文件中心', '考勤管理')
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 19600 AND 19699 OR username LIKE 'it_file_%' OR user_agent LIKE 'OA-FILE-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 19600 AND 19699 OR menu_id BETWEEN 19600 AND 19699");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 19600 AND 19699 OR role_id BETWEEN 19600 AND 19699");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 19600 AND 19699");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 19600 AND 19699");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 19600 AND 19699");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 19600 AND 19699");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, UA);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response.body()).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<byte[]> upload(String path, String token, String filename, byte[] content,
            Map<String, String> fields) throws Exception {
        return uploadRaw(path, token, filename, content, fields);
    }

    private HttpResponse<byte[]> uploadRaw(String path, String token, String filename, byte[] content,
            Map<String, String> fields) throws Exception {
        String boundary = "----OAFileIt" + UUID.randomUUID();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            writeAscii(out, "--" + boundary + "\r\n");
            writeAscii(out, "Content-Disposition: form-data; name=\"" + entry.getKey() + "\"\r\n\r\n");
            out.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
            writeAscii(out, "\r\n");
        }
        if (filename != null && content != null) {
            writeAscii(out, "--" + boundary + "\r\n");
            writeAscii(out, "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n");
            writeAscii(out, "Content-Type: application/octet-stream\r\n\r\n");
            out.write(content);
            writeAscii(out, "\r\n");
        }
        writeAscii(out, "--" + boundary + "--\r\n");

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<byte[]> download(long id, String token) throws Exception {
        return getBytes(BASE + "/" + id + "/download", token);
    }

    private HttpResponse<byte[]> delete(long id, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + BASE + "/" + id))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", UA)
                .DELETE();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<byte[]> getBytes(String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "*/*")
                .header("User-Agent", UA)
                .GET();
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<String> get(String path, String token) throws Exception {
        return request("GET", path, token, null, UA);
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

    private JsonNode json(String body) {
        return jsonMapper.readTree(body);
    }

    private JsonNode data(String body) {
        return json(body).path("data");
    }

    private String bytesToString(byte[] body) {
        return new String(body, StandardCharsets.UTF_8);
    }

    private String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static void writeAscii(ByteArrayOutputStream out, String value) {
        out.writeBytes(value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] writeImportWorkbook(List<List<String>> dataRows) {
        return writeRawWorkbook(IMPORT_HEADERS, dataRows);
    }

    private static byte[] writeRawWorkbook(List<String> headers, List<List<String>> dataRows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out)
                .head(headers.stream().map(List::of).toList())
                .sheet("导入模板")
                .doWrite(new ArrayList<>(dataRows));
        return out.toByteArray();
    }

    private static List<Map<Integer, String>> readRows(byte[] bytes, int sheetIndex, int headRowNumber) {
        return EasyExcel.read(new ByteArrayInputStream(bytes))
                .sheet(sheetIndex)
                .headRowNumber(headRowNumber)
                .doReadSync();
    }

    private static String cell(Map<Integer, String> row, int index) {
        String value = row.get(index);
        return value == null ? "" : value;
    }

    private record Session(String accessToken, String refreshToken) {
    }
}