package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;

import com.oa.boot.storage.MinioProperties;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.ListObjectsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.messages.Item;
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
 * 报销申请真实 HTTP 集成测试（Task5.3，默认不随单元测试执行）。
 *
 * <p>覆盖：真实 MinIO 发票上传/下载/删除与魔数/大小校验、主子表落库与金额汇总、发票原子绑定、
 * 幂等重放、流程启动（部门负责人审批 + 金额 &gt; 5000 财务会签分支）、流程启动失败整体回滚、
 * 数据权限（SELF/DEPT/DEPT_AND_CHILD/ALL）、权限与只读不写日志、操作日志、
 * OpenAPI v0.19.0 与 Flyway V7/表结构/唯一索引/FK CASCADE/CHECK 契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class ExpenseApplicationHttpIT {

    private static final long DEPT_ROOT_ID = 12000L;
    private static final long DEPT_RD_ID = 12001L;
    private static final long DEPT_MARKET_ID = 12002L;
    private static final long DEPT_RD_SUB_ID = 12003L;

    private static final long ROLE_ADMIN_ID = 12000L;
    private static final long ROLE_EMPLOYEE_ID = 12001L;
    private static final long ROLE_DEPT_MANAGER_ID = 12002L;
    private static final long ROLE_DEPT_CHILD_ID = 12003L;
    private static final long ROLE_FINANCE_ID = 12004L;
    private static final long ROLE_BASIC_ID = 12005L;

    private static final long USER_ADMIN_ID = 12000L;
    private static final long USER_A_ID = 12001L;
    private static final long USER_B_ID = 12002L;
    private static final long USER_MANAGER_ID = 12003L;
    private static final long USER_FINANCE_ID = 12004L;
    private static final long USER_C_ID = 12005L;
    private static final long USER_BASIC_ID = 12006L;
    private static final long USER_SUB_ID = 12007L;
    private static final long USER_CHILD_MGR_ID = 12008L;

    private static final String BASE_PATH = "/api/v1/expenses";
    private static final String DEFAULT_UA = "OA-EX-IT/1.0";
    private static final String AUDIT_UA = "OA-EX-IT/AUDIT";
    private static final String DEPLOYMENT_PREFIX = "OA-EX-IT-";
    private static final String OBJECT_PREFIX = "expense-invoices/";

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
    private MinioProperties minioProperties;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    private MinioClient minioClient;
    private String rawPassword;

    @BeforeEach
    void setUp() throws Exception {
        assertThat(minioProperties.configured())
                .as("集成测试需要配置 OA_MINIO_ACCESS_KEY / OA_MINIO_SECRET_KEY")
                .isTrue();
        minioClient = MinioClient.builder()
                .endpoint(minioProperties.endpoint())
                .credentials(minioProperties.accessKey(), minioProperties.secretKey())
                .build();
        ensureBucket();
        cleanUp();
        rawPassword = "ExpenseIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void uploadInvoiceStoresRealMinioObjectValidatesAndDeletes() throws Exception {
        Session a = login("it_ex_a");
        Session b = login("it_ex_b");
        Session basic = login("it_ex_basic");

        // 1) 合法 PDF：客户端声明 text/plain 不被信任，服务端按魔数识别为 application/pdf
        byte[] pdf = pdfBytes("invoice-1");
        HttpResponse<String> uploadedPdf = uploadInvoice(a, "it-invoice-1.pdf", "text/plain", pdf, AUDIT_UA);
        assertThat(uploadedPdf.statusCode()).as(uploadedPdf.body()).isEqualTo(200);
        JsonNode pdfView = data(uploadedPdf);
        long invoiceId = pdfView.path("id").asLong();
        assertThat(invoiceId).isPositive();
        assertThat(pdfView.path("applyId").isNull()).isTrue();
        assertThat(pdfView.path("originalName").asString()).isEqualTo("it-invoice-1.pdf");
        assertThat(pdfView.path("contentType").asString()).isEqualTo("application/pdf");
        assertThat(pdfView.path("sizeBytes").asLong()).isEqualTo(pdf.length);
        assertThat(pdfView.path("sha256").asString()).isEqualTo(sha256Hex(pdf));
        assertThat(pdfView.path("createdAt").asString()).isNotBlank();

        String objectKey = jdbc.queryForObject(
                "SELECT object_key FROM biz_expense_invoice WHERE id = ?", String.class, invoiceId);
        assertThat(objectKey).matches("^expense-invoices/\\d{4}/\\d{2}/[0-9a-f]{32}\\.pdf$");
        assertThat(minioClient.statObject(StatObjectArgs.builder()
                .bucket(minioProperties.bucket()).object(objectKey).build()).size()).isEqualTo(pdf.length);
        byte[] stored = minioClient.getObject(GetObjectArgs.builder()
                .bucket(minioProperties.bucket()).object(objectKey).build()).readAllBytes();
        assertThat(stored).isEqualTo(pdf);

        // 2) 合法 PNG/JPEG：扩展名与魔数匹配，服务端重识别 content-type
        byte[] png = pngBytes("receipt-png");
        HttpResponse<String> uploadedPng = uploadInvoice(a, "receipt.png", "application/pdf", png, AUDIT_UA);
        assertThat(uploadedPng.statusCode()).as(uploadedPng.body()).isEqualTo(200);
        long pngId = data(uploadedPng).path("id").asLong();
        assertThat(data(uploadedPng).path("contentType").asString()).isEqualTo("image/png");
        byte[] jpeg = jpegBytes("scan-jpeg");
        HttpResponse<String> uploadedJpeg = uploadInvoice(a, "scan.JPEG", "application/octet-stream", jpeg, AUDIT_UA);
        assertThat(uploadedJpeg.statusCode()).as(uploadedJpeg.body()).isEqualTo(200);
        long jpegId = data(uploadedJpeg).path("id").asLong();
        assertThat(data(uploadedJpeg).path("contentType").asString()).isEqualTo("image/jpeg");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_invoice WHERE uploaded_by = ?", Integer.class, USER_A_ID))
                .isEqualTo(3);

        // 3) 非法上传均不落库、不写 MinIO 对象
        HttpResponse<String> wrongMagic = uploadInvoice(a, "evil.pdf", "application/pdf", "not a pdf".getBytes(StandardCharsets.UTF_8), DEFAULT_UA);
        assertThat(wrongMagic.statusCode()).isEqualTo(400);
        assertThat(json(wrongMagic).path("code").asInt()).isEqualTo(40000);
        assertThat(json(wrongMagic).path("message").asString())
                .isEqualTo("发票文件内容与扩展名不匹配，仅支持真实的 PDF、JPG、PNG 文件");
        HttpResponse<String> wrongExt = uploadInvoice(a, "note.txt", "text/plain", pdf, DEFAULT_UA);
        assertThat(wrongExt.statusCode()).isEqualTo(400);
        assertThat(json(wrongExt).path("message").asString()).isEqualTo("发票文件仅支持 PDF、JPG、PNG 格式");
        HttpResponse<String> emptyFile = uploadInvoice(a, "empty.pdf", "application/pdf", new byte[0], DEFAULT_UA);
        assertThat(emptyFile.statusCode()).isEqualTo(400);
        assertThat(json(emptyFile).path("message").asString()).isEqualTo("发票文件不能为空");
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy("%PDF-".getBytes(StandardCharsets.US_ASCII), 0, oversized, 0, 5);
        HttpResponse<String> tooBig = uploadInvoice(a, "too-big.pdf", "application/pdf", oversized, DEFAULT_UA);
        assertThat(tooBig.statusCode()).isEqualTo(400);
        assertThat(json(tooBig).path("code").asInt()).isEqualTo(40000);
        assertThat(json(tooBig).path("message").asString()).isEqualTo("发票文件大小不能超过 10MB");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_invoice WHERE uploaded_by = ?", Integer.class, USER_A_ID))
                .isEqualTo(3);
        assertThat(minioObjectCount()).isEqualTo(3);

        // 4) 权限与归属：非上传人下载/删除统一 404；无权限 403；未登录 401
        HttpResponse<String> foreignDownload = download(b, invoiceId);
        assertThat(foreignDownload.statusCode()).isEqualTo(404);
        assertThat(json(foreignDownload).path("code").asInt()).isEqualTo(40400);
        assertThat(json(foreignDownload).path("message").asString()).isEqualTo("发票不存在: " + invoiceId);
        HttpResponse<String> foreignDelete = delete(b, BASE_PATH + "/invoices/" + invoiceId, AUDIT_UA);
        assertThat(foreignDelete.statusCode()).isEqualTo(404);
        assertThat(json(foreignDelete).path("code").asInt()).isEqualTo(40400);
        assertThat(json(foreignDelete).path("message").asString()).isEqualTo("发票不存在: " + invoiceId);
        assertThat(download(basic, invoiceId).statusCode()).isEqualTo(403);
        assertThat(uploadInvoice(basic, "x.pdf", "application/pdf", pdf, DEFAULT_UA).statusCode()).isEqualTo(403);
        assertThat(get(BASE_PATH + "/applications", null).statusCode()).isEqualTo(401);

        // 5) 上传人本人下载：直接返回文件字节与响应头
        HttpResponse<byte[]> ownDownload = downloadRaw(a, invoiceId);
        assertThat(ownDownload.statusCode()).isEqualTo(200);
        assertThat(ownDownload.headers().firstValue("Content-Type").orElse("")).isEqualTo("application/pdf");
        assertThat(ownDownload.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        String disposition = ownDownload.headers().firstValue("Content-Disposition").orElse("");
        assertThat(disposition).startsWith("attachment").contains("it-invoice-1.pdf");
        assertThat(ownDownload.body()).isEqualTo(pdf);

        // 6) 删除未绑定本人发票：元数据与 MinIO 对象一并删除
        HttpResponse<String> deleted = delete(a, BASE_PATH + "/invoices/" + invoiceId, AUDIT_UA);
        assertThat(deleted.statusCode()).as(deleted.body()).isEqualTo(200);
        assertThat(json(deleted).path("code").asInt()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_invoice WHERE id = ?", Integer.class, invoiceId)).isZero();
        assertThatThrownBy(() -> minioClient.statObject(StatObjectArgs.builder()
                .bucket(minioProperties.bucket()).object(objectKey).build()))
                .isInstanceOf(ErrorResponseException.class)
                .satisfies(ex -> assertThat(((ErrorResponseException) ex).errorResponse().code()).isEqualTo("NoSuchKey"));
        assertThat(download(a, invoiceId).statusCode()).isEqualTo(404);
        assertThat(json(delete(a, BASE_PATH + "/invoices/" + invoiceId, DEFAULT_UA)).path("code").asInt()).isEqualTo(40400);
        assertThat(minioObjectCount()).isEqualTo(2);

        // 7) 操作日志：上传发票成功 3 条 + 删除发票成功 1 条；失败上传也有失败日志
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND module = '报销管理' AND operation = '上传发票'
                  AND oper_type = 'CREATE' AND request_method = 'POST' AND status = 1
                """, Integer.class, USER_A_ID)).isEqualTo(3);
        Map<String, Object> deleteLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri, status, error_msg, user_agent
                FROM sys_oper_log WHERE operation = '删除发票' AND status = 1 ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) deleteLog.get("user_id")).longValue()).isEqualTo(USER_A_ID);
        assertThat(deleteLog.get("username")).isEqualTo("it_ex_a");
        assertThat(deleteLog.get("module")).isEqualTo("报销管理");
        assertThat(deleteLog.get("oper_type")).isEqualTo("DELETE");
        assertThat(deleteLog.get("request_method")).isEqualTo("DELETE");
        assertThat(deleteLog.get("request_uri")).isEqualTo(BASE_PATH + "/invoices/" + invoiceId);
        assertThat(deleteLog.get("error_msg")).isNull();
        assertThat(deleteLog.get("user_agent")).isEqualTo(AUDIT_UA);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '上传发票' AND status = 0
                """, Integer.class, USER_A_ID)).isEqualTo(4);
        // PNG/JPEG 对象在清理阶段由 tearDown 删除（保留在本用例内可被后续查询验证）
        assertThat(pngId).isPositive();
        assertThat(jpegId).isPositive();
    }

    @Test
    void submitSmallExpenseAggregatesBindsInvoicesAndStartsDeptTask() throws Exception {
        deployExpenseFlow();
        Session a = login("it_ex_a");
        Session b = login("it_ex_b");

        byte[] pdf = pdfBytes("submit-pdf");
        byte[] png = pngBytes("submit-png");
        long invoice1 = uploadPdf(a, "inv-1.pdf", pdf, "up-1");
        long invoice2 = uploadPng(a, "inv-2.png", png, "up-2");
        String futureDate = LocalDate.now().plusDays(1).toString();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", " 上海客户拜访差旅报销 ");
        body.put("remark", " 已附电子发票 ");
        // 故意传入错误总金额，服务端必须忽略并按明细汇总
        body.put("totalAmount", new BigDecimal("1.00"));
        body.put("items", List.of(
                item("2026-12-20", " travel ", " 高铁票 ", new BigDecimal("1200.50"), " 含往返 "),
                item("2026-12-21", "HOTEL", "两晚住宿", new BigDecimal("800.00"), null)));
        body.put("invoiceIds", List.of(invoice1, invoice2));

        HttpResponse<String> submitted = submit(a, body, "ex-small-1", AUDIT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        JsonNode submitData = data(submitted);
        assertThat(submitData.path("idempotentReplay").asBoolean()).isFalse();
        JsonNode application = submitData.path("application");
        long applicationId = application.path("id").asLong();
        String applyNo = application.path("applyNo").asString();
        String processInstanceId = application.path("processInstanceId").asString();
        assertThat(applicationId).isPositive();
        assertThat(applyNo).matches("^EX-\\d{8}-[0-9A-F]{8}$");
        assertThat(processInstanceId).isNotBlank();
        assertThat(application.path("title").asString()).isEqualTo("上海客户拜访差旅报销");
        assertThat(application.path("remark").asString()).isEqualTo("已附电子发票");
        assertThat(application.path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(application.path("applicantName").asString()).isEqualTo("IT报销员工A");
        assertThat(application.path("deptId").asLong()).isEqualTo(DEPT_RD_ID);
        assertThat(application.path("deptName").asString()).isEqualTo("IT研发部");
        assertThat(new BigDecimal(application.path("totalAmount").asString())).isEqualByComparingTo("2000.50");
        assertThat(application.path("status").asString()).isEqualTo("RUNNING");
        assertThat(application.path("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(application.path("processDefinitionKey").asString()).isEqualTo("expenseFlow");
        assertThat(application.path("paidAt").isNull()).isTrue();
        assertThat(application.path("paidBy").isNull()).isTrue();
        assertThat(application.path("items")).hasSize(2);
        JsonNode item0 = application.path("items").get(0);
        assertThat(item0.path("expenseDate").asString()).isEqualTo("2026-12-20");
        assertThat(item0.path("category").asString()).isEqualTo("TRAVEL");
        assertThat(item0.path("description").asString()).isEqualTo("高铁票");
        assertThat(new BigDecimal(item0.path("amount").asString())).isEqualByComparingTo("1200.50");
        assertThat(item0.path("remark").asString()).isEqualTo("含往返");
        JsonNode item1 = application.path("items").get(1);
        assertThat(item1.path("category").asString()).isEqualTo("HOTEL");
        assertThat(item1.path("description").asString()).isEqualTo("两晚住宿");
        assertThat(new BigDecimal(item1.path("amount").asString())).isEqualByComparingTo("800.00");
        assertThat(application.path("invoices")).hasSize(2);
        assertThat(application.path("invoices").get(0).path("id").asLong()).isEqualTo(invoice1);
        assertThat(application.path("invoices").get(0).path("applyId").asLong()).isEqualTo(applicationId);
        assertThat(application.path("invoices").get(1).path("id").asLong()).isEqualTo(invoice2);
        assertThat(application.path("invoices").get(1).path("applyId").asLong()).isEqualTo(applicationId);

        // 数据库主子表与发票绑定
        assertThat(jdbc.queryForObject(
                "SELECT total_amount FROM biz_expense_apply WHERE id = ?", BigDecimal.class, applicationId))
                .isEqualByComparingTo("2000.50");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_item WHERE apply_id = ? AND sort_order IN (0, 1)
                """, Integer.class, applicationId)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_invoice
                WHERE apply_id = ? AND uploaded_by = ? AND id IN (?, ?)
                """, Integer.class, applicationId, USER_A_ID, invoice1, invoice2)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_business_binding
                WHERE business_key = ? AND business_type = 'expense' AND form_key = 'expenseForm'
                  AND process_definition_key = 'expenseFlow' AND process_status = 'RUNNING'
                """, Integer.class, applyNo)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT variable_type FROM wf_process_variable WHERE business_key = ? AND variable_key = 'amount'
                """, String.class, applyNo)).isEqualTo("NUMBER");
        assertThat(new BigDecimal(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'amount'
                """, String.class, applyNo))).isEqualByComparingTo("2000.50");
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'needFinance'
                """, String.class, applyNo)).isEqualTo("false");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_process_variable
                WHERE business_key = ? AND variable_key = 'financeApprover'
                """, Integer.class, applyNo)).isZero();

        // Flowable 运行时：部门负责人任务，无财务任务
        ProcessInstance runtime = runtimeService.createProcessInstanceQuery()
                .processInstanceBusinessKey(applyNo).singleResult();
        assertThat(runtime).isNotNull();
        assertThat(runtime.getId()).isEqualTo(processInstanceId);
        assertThat(runtime.getStartUserId()).isEqualTo(Long.toString(USER_A_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "needFinance")).isEqualTo(Boolean.FALSE);
        assertThat(new BigDecimal(runtimeService.getVariable(processInstanceId, "amount").toString()))
                .isEqualByComparingTo("2000.50");
        assertThat(runtimeService.getVariable(processInstanceId, "deptApprover"))
                .isEqualTo(Long.toString(USER_MANAGER_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "formKey")).isEqualTo("expenseForm");
        List<Task> activeTasks = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        assertThat(activeTasks).hasSize(1);
        assertThat(activeTasks.get(0).getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(activeTasks.get(0).getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));

        // 相同 Idempotency-Key 重放：返回首次结果，不重复落库/绑定/启动流程
        HttpResponse<String> replayed = submit(a, body, "ex-small-1", AUDIT_UA);
        assertThat(replayed.statusCode()).as(replayed.body()).isEqualTo(200);
        JsonNode replayData = data(replayed);
        assertThat(replayData.path("idempotentReplay").asBoolean()).isTrue();
        assertThat(replayData.path("application").path("id").asLong()).isEqualTo(applicationId);
        assertThat(replayData.path("application").path("applyNo").asString()).isEqualTo(applyNo);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_item WHERE apply_id = ?", Integer.class, applicationId)).isEqualTo(2);
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(applyNo).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, applyNo)).isEqualTo(1);

        // 已绑定发票再次使用：409
        HttpResponse<String> reusedInvoice = submit(a, body, "ex-small-2", DEFAULT_UA);
        assertThat(reusedInvoice.statusCode()).isEqualTo(409);
        assertThat(json(reusedInvoice).path("code").asInt()).isEqualTo(40900);
        assertThat(json(reusedInvoice).path("message").asString())
                .isEqualTo("发票已关联其他报销申请: " + invoice1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);

        // 使用他人上传的未绑定发票：400（不泄露发票存在性之外的归属信息）
        long invoiceB = uploadPdf(b, "inv-b.pdf", pdfBytes("inv-b"), "up-b");
        Map<String, Object> foreignInvoiceBody = smallBody("使用他人发票", "2026-12-20", "TRAVEL", "测试", "100.00");
        foreignInvoiceBody.put("invoiceIds", List.of(invoiceB));
        HttpResponse<String> foreignInvoice = submit(a, foreignInvoiceBody, "ex-small-3", DEFAULT_UA);
        assertThat(foreignInvoice.statusCode()).isEqualTo(400);
        assertThat(json(foreignInvoice).path("code").asInt()).isEqualTo(40000);
        assertThat(json(foreignInvoice).path("message").asString()).isEqualTo("发票不存在或无权使用: " + invoiceB);

        // 非法日期/类别/金额/空明细：参数校验或领域校验拒绝且不落库
        HttpResponse<String> future = submit(a, smallBody("未来日期", futureDate, "TRAVEL", "测试", "100.00"),
                "ex-bad-1", DEFAULT_UA);
        assertThat(future.statusCode()).isEqualTo(400);
        assertThat(json(future).path("code").asInt()).isEqualTo(40000);
        assertThat(json(future).path("message").asString()).isEqualTo("费用发生日期不能晚于今天");
        HttpResponse<String> badCategory = submit(a, smallBody("非法类别", "2026-12-20", "FOOD", "测试", "100.00"),
                "ex-bad-2", DEFAULT_UA);
        assertThat(badCategory.statusCode()).isEqualTo(400);
        assertThat(json(badCategory).path("message").asString())
                .isEqualTo("费用类别只支持 TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER");
        HttpResponse<String> badScale = submit(a, smallBody("三位小数", "2026-12-20", "TRAVEL", "测试", "1.005"),
                "ex-bad-3", DEFAULT_UA);
        assertThat(badScale.statusCode()).isEqualTo(400);
        assertThat(json(badScale).path("code").asInt()).isEqualTo(40001);
        Map<String, Object> emptyItems = new LinkedHashMap<>();
        emptyItems.put("title", "空明细");
        emptyItems.put("items", List.of());
        HttpResponse<String> empty = submit(a, emptyItems, "ex-bad-4", DEFAULT_UA);
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(json(empty).path("code").asInt()).isEqualTo(40001);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isEqualTo(1);

        // 提交成功操作日志
        Map<String, Object> submitLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri, status, error_msg, user_agent
                FROM sys_oper_log WHERE user_id = ? AND operation = '提交报销申请' AND status = 1
                ORDER BY id DESC LIMIT 1
                """, USER_A_ID);
        assertThat(submitLog.get("module")).isEqualTo("报销管理");
        assertThat(submitLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(submitLog.get("request_method")).isEqualTo("POST");
        assertThat(submitLog.get("request_uri")).isEqualTo(BASE_PATH + "/applications");
        assertThat(submitLog.get("error_msg")).isNull();
        assertThat(submitLog.get("user_agent")).isEqualTo(AUDIT_UA);
    }

    @Test
    void submitLargeExpenseRoutesToFinanceTaskAndResolvesFinanceApprover() throws Exception {
        deployExpenseFlow();
        Session a = login("it_ex_a");

        Map<String, Object> largeBody = new LinkedHashMap<>();
        largeBody.put("title", "大额差旅报销");
        largeBody.put("items", List.of(
                item("2026-12-20", "TRAVEL", "机票", new BigDecimal("3000.00"), null),
                item("2026-12-21", "HOTEL", "住宿", new BigDecimal("2000.01"), null)));
        HttpResponse<String> submitted = submit(a, largeBody, "ex-large-1", AUDIT_UA);
        assertThat(submitted.statusCode()).as(submitted.body()).isEqualTo(200);
        JsonNode application = data(submitted).path("application");
        long applicationId = application.path("id").asLong();
        String applyNo = application.path("applyNo").asString();
        String processInstanceId = application.path("processInstanceId").asString();
        assertThat(new BigDecimal(application.path("totalAmount").asString())).isEqualByComparingTo("5000.01");
        assertThat(application.path("invoices")).isEmpty();

        assertThat(runtimeService.getVariable(processInstanceId, "needFinance")).isEqualTo(Boolean.TRUE);
        assertThat(runtimeService.getVariable(processInstanceId, "financeApprover"))
                .isEqualTo(Long.toString(USER_FINANCE_ID));
        assertThat(runtimeService.getVariable(processInstanceId, "deptApprover"))
                .isEqualTo(Long.toString(USER_MANAGER_ID));
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'financeApprover'
                """, String.class, applyNo)).isEqualTo(Long.toString(USER_FINANCE_ID));
        assertThat(jdbc.queryForObject("""
                SELECT value_text FROM wf_process_variable WHERE business_key = ? AND variable_key = 'needFinance'
                """, String.class, applyNo)).isEqualTo("true");

        Task deptTask = taskService.createTaskQuery().processInstanceId(processInstanceId).singleResult();
        assertThat(deptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        assertThat(deptTask.getAssignee()).isEqualTo(Long.toString(USER_MANAGER_ID));
        taskService.complete(deptTask.getId());

        List<Task> financeTasks = taskService.createTaskQuery().processInstanceId(processInstanceId).list();
        assertThat(financeTasks).hasSize(1);
        assertThat(financeTasks.get(0).getTaskDefinitionKey()).isEqualTo("financeApprove");
        assertThat(financeTasks.get(0).getAssignee()).isEqualTo(Long.toString(USER_FINANCE_ID));
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).count()).isEqualTo(1);
        taskService.complete(financeTasks.get(0).getId());
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ = ?", Integer.class, applyNo)).isZero();

        // 恰好 5000.00：不进入财务会签，部门负责人审批后直接结束
        Map<String, Object> edgeBody = smallBody("恰好五千元", "2026-12-20", "TRAVEL", "差旅合计", "5000.00");
        HttpResponse<String> edge = submit(a, edgeBody, "ex-edge-1", DEFAULT_UA);
        assertThat(edge.statusCode()).as(edge.body()).isEqualTo(200);
        String edgePid = data(edge).path("application").path("processInstanceId").asString();
        assertThat(runtimeService.getVariable(edgePid, "needFinance")).isEqualTo(Boolean.FALSE);
        Task edgeDeptTask = taskService.createTaskQuery().processInstanceId(edgePid).singleResult();
        assertThat(edgeDeptTask.getTaskDefinitionKey()).isEqualTo("deptApprove");
        taskService.complete(edgeDeptTask.getId());
        assertThat(taskService.createTaskQuery().processInstanceId(edgePid).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(edgePid).count()).isZero();

        // 无启用财务审批人：大额报销无法发起且不落库
        jdbc.update("UPDATE sys_user SET status = 0 WHERE id = ?", USER_FINANCE_ID);
        long applicationsBefore = jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Long.class, USER_A_ID);
        Map<String, Object> missingFinanceBody = new LinkedHashMap<>();
        missingFinanceBody.put("title", "无财务审批人");
        missingFinanceBody.put("items", List.of(item("2026-12-20", "TRAVEL", "机票", new BigDecimal("5001.00"), null)));
        HttpResponse<String> missingFinance = submit(a, missingFinanceBody, "ex-large-2", DEFAULT_UA);
        assertThat(missingFinance.statusCode()).isEqualTo(400);
        assertThat(json(missingFinance).path("code").asInt()).isEqualTo(40000);
        assertThat(json(missingFinance).path("message").asString())
                .isEqualTo("未找到有效的财务审批人（角色 FINANCE），5000.00 元以上报销无法发起流程");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Long.class, USER_A_ID))
                .isEqualTo(applicationsBefore);
        assertThat(applicationId).isPositive();
    }

    @Test
    void workflowStartFailureRollsBackExpenseAndKeepsInvoiceReusable() throws Exception {
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey("expenseFlow").count())
                .as("本用例开始时不应存在已部署的 expenseFlow").isZero();
        Session a = login("it_ex_a");
        byte[] pdf = pdfBytes("rollback-pdf");
        long invoiceId = uploadPdf(a, "rollback.pdf", pdf, "up-rollback");

        Map<String, Object> body = smallBody("流程未部署回滚", "2026-12-20", "TRAVEL", "测试", "100.00");
        body.put("invoiceIds", List.of(invoiceId));
        HttpResponse<String> failed = submit(a, body, "ex-rollback-1", AUDIT_UA);
        assertThat(failed.statusCode()).isEqualTo(404);
        assertThat(json(failed).path("code").asInt()).isEqualTo(40400);
        assertThat(json(failed).path("message").asString()).contains("流程定义");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Integer.class, USER_A_ID)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_item i LEFT JOIN biz_expense_apply a ON a.id = i.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_invoice WHERE id = ? AND apply_id IS NULL AND uploaded_by = ?
                """, Integer.class, invoiceId, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '提交报销申请' AND status = 0
                """, Integer.class, USER_A_ID)).isEqualTo(1);
        // 发票对象仍在 MinIO 中，未产生孤儿/丢失
        String objectKey = jdbc.queryForObject(
                "SELECT object_key FROM biz_expense_invoice WHERE id = ?", String.class, invoiceId);
        assertThat(minioClient.statObject(StatObjectArgs.builder()
                .bucket(minioProperties.bucket()).object(objectKey).build()).size()).isEqualTo(pdf.length);

        // 部署流程后用同一幂等键/同一发票重试：成功，失败请求未占用幂等键，发票可正常绑定
        deployExpenseFlow();
        HttpResponse<String> retried = submit(a, body, "ex-rollback-1", AUDIT_UA);
        assertThat(retried.statusCode()).as(retried.body()).isEqualTo(200);
        JsonNode application = data(retried).path("application");
        assertThat(application.path("idempotentReplay").asBoolean()).isFalse();
        assertThat(application.path("totalAmount").asDouble()).isEqualTo(100.0);
        assertThat(application.path("invoices")).hasSize(1);
        assertThat(application.path("invoices").get(0).path("id").asLong()).isEqualTo(invoiceId);
        assertThat(jdbc.queryForObject(
                "SELECT apply_id FROM biz_expense_invoice WHERE id = ?", Long.class, invoiceId))
                .isEqualTo(application.path("id").asLong());
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class,
                application.path("applyNo").asString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND operation = '提交报销申请' AND status = 1
                """, Integer.class, USER_A_ID)).isEqualTo(1);
    }

    @Test
    void dataPermissionFiltersExpenseQueriesAndInvoiceDownload() throws Exception {
        deployExpenseFlow();
        Session admin = login("it_ex_admin");
        Session a = login("it_ex_a");
        Session b = login("it_ex_b");
        Session manager = login("it_ex_mgr");
        Session childManager = login("it_ex_childmgr");
        Session c = login("it_ex_c");
        Session sub = login("it_ex_sub");
        Session basic = login("it_ex_basic");

        long appA1 = createSmall(a, "A差旅报销", "dp-a-1");
        long appA2 = createSmall(a, "A办公报销", "dp-a-2");
        long appB = createSmall(b, "B差旅报销", "dp-b-1");
        long appC = createSmall(c, "C市场报销", "dp-c-1");
        long appSub = createSmall(sub, "子部门差旅报销", "dp-sub-1");

        // SELF：仅本人
        JsonNode listA = data(get(BASE_PATH + "/applications?page=1&size=20", a.accessToken()));
        assertThat(listA.path("total").asLong()).isEqualTo(2);
        assertThat(ids(listA.path("records"))).containsExactly(appA2, appA1);
        assertThat(listA.path("records").get(0).path("applicantId").asLong()).isEqualTo(USER_A_ID);
        assertThat(listA.path("records").get(0).path("title").asString()).isEqualTo("A办公报销");
        assertThat(new BigDecimal(listA.path("records").get(0).path("totalAmount").asString()))
                .isEqualByComparingTo("100.00");
        assertThat(data(get(BASE_PATH + "/applications", b.accessToken())).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE_PATH + "/applications", c.accessToken())).path("total").asLong()).isEqualTo(1);

        // DEPT：本部门（A/B 同部门，不含 C 市场部、不含下级研发一组）
        JsonNode listMgr = data(get(BASE_PATH + "/applications?page=1&size=20", manager.accessToken()));
        assertThat(listMgr.path("total").asLong()).isEqualTo(3);
        assertThat(ids(listMgr.path("records"))).containsExactlyInAnyOrder(appA1, appA2, appB);

        // DEPT_AND_CHILD：本部门及下级（含研发一组 sub，不含 C）
        JsonNode listChild = data(get(BASE_PATH + "/applications?page=1&size=20", childManager.accessToken()));
        assertThat(listChild.path("total").asLong()).isEqualTo(4);
        assertThat(ids(listChild.path("records"))).containsExactlyInAnyOrder(appA1, appA2, appB, appSub);

        // ALL：全公司
        JsonNode listAdmin = data(get(BASE_PATH + "/applications?page=1&size=20", admin.accessToken()));
        assertThat(listAdmin.path("total").asLong()).isEqualTo(5);
        assertThat(ids(listAdmin.path("records"))).containsExactlyInAnyOrder(appA1, appA2, appB, appC, appSub);

        // 无列表权限：403；跨数据范围详情：统一 404
        HttpResponse<String> basicList = get(BASE_PATH + "/applications", basic.accessToken());
        assertThat(basicList.statusCode()).isEqualTo(403);
        assertThat(json(basicList).path("code").asInt()).isEqualTo(40300);
        assertThat(get(BASE_PATH + "/applications/" + appA1, basic.accessToken()).statusCode()).isEqualTo(403);
        HttpResponse<String> cDetailA = get(BASE_PATH + "/applications/" + appA1, c.accessToken());
        assertThat(cDetailA.statusCode()).isEqualTo(404);
        assertThat(json(cDetailA).path("code").asInt()).isEqualTo(40400);
        assertThat(json(cDetailA).path("message").asString()).isEqualTo("报销申请不存在: " + appA1);
        HttpResponse<String> mgrDetailSub = get(BASE_PATH + "/applications/" + appSub, manager.accessToken());
        assertThat(mgrDetailSub.statusCode()).isEqualTo(404);
        assertThat(get(BASE_PATH + "/applications/" + appA1, manager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(BASE_PATH + "/applications/" + appSub, childManager.accessToken()).statusCode()).isEqualTo(200);
        assertThat(get(BASE_PATH + "/applications/" + appC, manager.accessToken()).statusCode()).isEqualTo(404);

        // 列表过滤：状态 / 打款状态 / 关键字（标题、单号、申请人姓名）
        JsonNode filtered = data(get(BASE_PATH + "/applications?page=1&size=10&status=running&paymentStatus=unpaid&keyword="
                + enc("办公"), a.accessToken()));
        assertThat(filtered.path("total").asLong()).isEqualTo(1);
        assertThat(filtered.path("records").get(0).path("id").asLong()).isEqualTo(appA2);
        String applyNoA1 = jdbc.queryForObject(
                "SELECT apply_no FROM biz_expense_apply WHERE id = ?", String.class, appA1);
        JsonNode byNo = data(get(BASE_PATH + "/applications?keyword=" + enc(applyNoA1), a.accessToken()));
        assertThat(byNo.path("total").asLong()).isEqualTo(1);
        assertThat(byNo.path("records").get(0).path("id").asLong()).isEqualTo(appA1);
        JsonNode byName = data(get(BASE_PATH + "/applications?keyword=" + enc("IT报销员工A"), a.accessToken()));
        assertThat(byName.path("total").asLong()).isEqualTo(2);
        JsonNode approved = data(get(BASE_PATH + "/applications?status=APPROVED", a.accessToken()));
        assertThat(approved.path("total").asLong()).isZero();
        assertThat(approved.path("records")).isEmpty();
        assertThat(get(BASE_PATH + "/applications?status=DONE", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(BASE_PATH + "/applications?size=101", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(BASE_PATH + "/applications?page=0", a.accessToken()).statusCode()).isEqualTo(400);
        assertThat(get(BASE_PATH + "/applications/999999", admin.accessToken()).statusCode()).isEqualTo(404);
        assertThat(get(BASE_PATH + "/applications/abc", a.accessToken()).statusCode()).isEqualTo(400);

        // 已绑定发票下载遵循所属报销申请的数据权限：部门负责人可见，跨部门 404
        byte[] pdf = pdfBytes("scoped-invoice");
        long invoiceId = uploadPdf(a, "scoped.pdf", pdf, "up-scoped");
        Map<String, Object> withInvoice = smallBody("带发票的A申请", "2026-12-20", "TRAVEL", "测试", "88.00");
        withInvoice.put("invoiceIds", List.of(invoiceId));
        HttpResponse<String> withInvoiceSubmitted = submit(a, withInvoice, "dp-a-3", DEFAULT_UA);
        assertThat(withInvoiceSubmitted.statusCode()).as(withInvoiceSubmitted.body()).isEqualTo(200);
        long appWithInvoice = data(withInvoiceSubmitted).path("application").path("id").asLong();
        assertThat(downloadRaw(a, invoiceId).statusCode()).isEqualTo(200);
        assertThat(downloadRaw(manager, invoiceId).statusCode()).isEqualTo(200);
        assertThat(downloadRaw(childManager, invoiceId).statusCode()).isEqualTo(200);
        assertThat(downloadRaw(admin, invoiceId).statusCode()).isEqualTo(200);
        assertThat(downloadRaw(c, invoiceId).statusCode()).isEqualTo(404);
        assertThat(downloadRaw(b, invoiceId).statusCode()).isEqualTo(404);
        // 已绑定发票不能删除：上传人本人也返回 409
        HttpResponse<String> deleteBound = delete(a, BASE_PATH + "/invoices/" + invoiceId, DEFAULT_UA);
        assertThat(deleteBound.statusCode()).isEqualTo(409);
        assertThat(json(deleteBound).path("code").asInt()).isEqualTo(40900);
        assertThat(json(deleteBound).path("message").asString()).isEqualTo("发票已关联报销申请，不能删除");
        assertThat(downloadRaw(a, invoiceId).body()).isEqualTo(pdf);

        // 未绑定发票仅上传人可下载/删除
        long unboundId = uploadPdf(b, "unbound-b.pdf", pdfBytes("unbound-b"), "up-unbound-b");
        assertThat(downloadRaw(a, unboundId).statusCode()).isEqualTo(404);
        assertThat(delete(a, BASE_PATH + "/invoices/" + unboundId, DEFAULT_UA).statusCode()).isEqualTo(404);
        assertThat(delete(b, BASE_PATH + "/invoices/" + unboundId, DEFAULT_UA).statusCode()).isEqualTo(200);

        // 只读查询不写操作日志
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE user_id = ? AND request_uri LIKE '/api/v1/expenses/applications%' AND request_method = 'GET'
                """, Integer.class, USER_A_ID)).isZero();
        assertThat(appWithInvoice).isPositive();
    }

    @Test
    void concurrentExpenseSubmissionsUsingSameInvoiceAllowOnlyOneBinding() throws Exception {
        deployExpenseFlow();
        Session applicant = login("it_ex_a");
        long invoiceId = uploadPdf(applicant, "concurrent-invoice.pdf",
                pdfBytes("concurrent-invoice"), "concurrent-invoice-upload");

        Map<String, Object> first = smallBody("并发报销A", "2026-12-20", "TRAVEL", "并发差旅A", "100.00");
        first.put("invoiceIds", List.of(invoiceId));
        Map<String, Object> second = smallBody("并发报销B", "2026-12-20", "TRAVEL", "并发差旅B", "100.00");
        second.put("invoiceIds", List.of(invoiceId));
        List<Callable<HttpResponse<String>>> calls = List.of(
                () -> submit(applicant, first, "ex-conc-invoice-a", DEFAULT_UA),
                () -> submit(applicant, second, "ex-conc-invoice-b", DEFAULT_UA));
        List<HttpResponse<String>> responses = ItConcurrencySupport.runAll(calls);

        long okCount = responses.stream().filter(r -> r.statusCode() == 200).count();
        assertThat(okCount).as("同一发票并发绑定两张报销单只能成功一个").isEqualTo(1);
        HttpResponse<String> winner = responses.stream()
                .filter(r -> r.statusCode() == 200).findFirst().orElseThrow();
        JsonNode winnerData = data(winner);
        assertThat(winnerData.path("idempotentReplay").asBoolean()).isFalse();
        long winnerId = winnerData.path("application").path("id").asLong();
        String winnerApplyNo = winnerData.path("application").path("applyNo").asString();
        HttpResponse<String> loser = responses.stream()
                .filter(r -> r.statusCode() != 200).findFirst().orElseThrow();
        assertThat(loser.statusCode()).as(loser.body()).isEqualTo(409);
        assertThat(json(loser).path("code").asInt()).isEqualTo(40900);
        assertThat(json(loser).path("message").asString()).satisfiesAnyOf(
                message -> assertThat(message).isEqualTo("发票已被其他报销申请使用或状态已变更，请刷新后重试"),
                message -> assertThat(message).isEqualTo("发票已关联其他报销申请: " + invoiceId));

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id = ?", Integer.class, USER_A_ID))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT id FROM biz_expense_apply WHERE applicant_id = ?", Long.class, USER_A_ID))
                .isEqualTo(winnerId);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_item i
                JOIN biz_expense_apply a ON a.id = i.apply_id WHERE a.applicant_id = ?
                """, Integer.class, USER_A_ID)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_item i
                LEFT JOIN biz_expense_apply a ON a.id = i.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT apply_id FROM biz_expense_invoice WHERE id = ?", Long.class, invoiceId))
                .isEqualTo(winnerId);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key = ?", Integer.class, winnerApplyNo))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'EX-%'", Integer.class))
                .isEqualTo(1);
        assertThat(minioObjectCount()).isEqualTo(1);
    }

    @Test
    void openApiAndFlywayV7SchemaContractMatchTask53() throws Exception {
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
        assertThat(paths.has(BASE_PATH + "/invoices")).isTrue();
        assertThat(paths.path(BASE_PATH + "/invoices").has("post")).isTrue();
        assertThat(paths.has(BASE_PATH + "/invoices/{id}")).isTrue();
        assertThat(paths.path(BASE_PATH + "/invoices/{id}").has("delete")).isTrue();
        assertThat(paths.has(BASE_PATH + "/invoices/{id}/download")).isTrue();
        assertThat(paths.path(BASE_PATH + "/invoices/{id}/download").has("get")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '7' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('biz_expense_apply', 'biz_expense_item', 'biz_expense_invoice')
                """, Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_expense_apply'
                  AND INDEX_NAME = 'uk_biz_expense_apply_no' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_expense_apply'
                  AND INDEX_NAME = 'uk_biz_expense_apply_requester_request' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_expense_invoice'
                  AND INDEX_NAME = 'uk_biz_expense_invoice_object_key' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.REFERENTIAL_CONSTRAINTS
                WHERE CONSTRAINT_SCHEMA = DATABASE() AND DELETE_RULE = 'CASCADE'
                  AND CONSTRAINT_NAME IN ('fk_biz_expense_item_apply', 'fk_biz_expense_invoice_apply')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND CONSTRAINT_TYPE = 'CHECK'
                  AND CONSTRAINT_NAME IN (
                    'chk_biz_expense_apply_status', 'chk_biz_expense_apply_payment', 'chk_biz_expense_apply_amount',
                    'chk_biz_expense_apply_deleted', 'chk_biz_expense_item_category', 'chk_biz_expense_item_amount',
                    'chk_biz_expense_invoice_size', 'chk_biz_expense_invoice_content_type', 'chk_biz_expense_invoice_sha256')
                """, Integer.class)).isEqualTo(9);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_expense_apply'
                  AND COLUMN_NAME IN ('created_by', 'dept_id', 'apply_no', 'process_instance_id',
                                      'payment_status', 'total_amount', 'request_id')
                """, Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'biz_expense_invoice'
                  AND COLUMN_NAME IN ('apply_id', 'uploaded_by', 'object_key', 'sha256', 'content_type')
                """, Integer.class)).isEqualTo(5);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private Deployment deployExpenseFlow() {
        return repositoryService.createDeployment()
                .name(DEPLOYMENT_PREFIX + UUID.randomUUID())
                .addClasspathResource("processes/expenseFlow.bpmn20.xml")
                .deploy();
    }

    private long createSmall(Session session, String title, String idempotencyKey) throws Exception {
        Map<String, Object> body = smallBody(title, "2026-12-20", "TRAVEL", "日常费用", "100.00");
        HttpResponse<String> response = submit(session, body, idempotencyKey, DEFAULT_UA);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return data(response).path("application").path("id").asLong();
    }

    private Map<String, Object> smallBody(
            String title, String expenseDate, String category, String description, String amount) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("items", List.of(item(expenseDate, category, description, new BigDecimal(amount), null)));
        return body;
    }

    private Map<String, Object> item(
            String expenseDate, String category, String description, BigDecimal amount, String remark) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("expenseDate", expenseDate);
        item.put("category", category);
        item.put("description", description);
        item.put("amount", amount);
        if (remark != null) {
            item.put("remark", remark);
        }
        return item;
    }

    private HttpResponse<String> submit(
            Session session, Map<String, Object> body, String idempotencyKey, String userAgent) throws Exception {
        return request("POST", BASE_PATH + "/applications",
                session == null ? null : session.accessToken(),
                jsonMapper.writeValueAsString(body), userAgent, idempotencyKey);
    }

    private long uploadPdf(Session session, String filename, byte[] content, String marker) throws Exception {
        HttpResponse<String> response = uploadInvoice(session, filename, "application/pdf", content, DEFAULT_UA);
        assertThat(response.statusCode()).as(marker + ": " + response.body()).isEqualTo(200);
        return data(response).path("id").asLong();
    }

    private long uploadPng(Session session, String filename, byte[] content, String marker) throws Exception {
        HttpResponse<String> response = uploadInvoice(session, filename, "image/png", content, DEFAULT_UA);
        assertThat(response.statusCode()).as(marker + ": " + response.body()).isEqualTo(200);
        return data(response).path("id").asLong();
    }

    private HttpResponse<String> uploadInvoice(
            Session session, String filename, String clientContentType, byte[] content, String userAgent) throws Exception {
        String boundary = "----OAExpenseIT" + UUID.randomUUID().toString().replace("-", "");
        byte[] head = ("--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n"
                + "Content-Type: " + clientContentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(head);
        out.write(content);
        out.write(tail);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + BASE_PATH + "/invoices"))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("User-Agent", userAgent == null ? DEFAULT_UA : userAgent)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary);
        if (session != null) {
            builder.header("Authorization", "Bearer " + session.accessToken());
        }
        builder.POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<byte[]> downloadRaw(Session session, long invoiceId) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + BASE_PATH + "/invoices/" + invoiceId + "/download"))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", DEFAULT_UA)
                .GET();
        if (session != null) {
            builder.header("Authorization", "Bearer " + session.accessToken());
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<String> download(Session session, long invoiceId) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + BASE_PATH + "/invoices/" + invoiceId + "/download"))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", DEFAULT_UA)
                .GET();
        if (session != null) {
            builder.header("Authorization", "Bearer " + session.accessToken());
        }
        return httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private HttpResponse<String> delete(Session session, String path, String userAgent) throws Exception {
        return request("DELETE", path, session == null ? null : session.accessToken(), null, userAgent, null);
    }

    private void ensureBucket() throws Exception {
        String bucket = minioProperties.bucket();
        if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
    }

    private void cleanMinioObjects() {
        try {
            for (io.minio.Result<Item> result : minioClient.listObjects(ListObjectsArgs.builder()
                    .bucket(minioProperties.bucket()).prefix(OBJECT_PREFIX).recursive(true).build())) {
                Item item = result.get();
                minioClient.removeObject(RemoveObjectArgs.builder()
                        .bucket(minioProperties.bucket()).object(item.objectName()).build());
            }
        } catch (Exception ex) {
            throw new IllegalStateException("清理 MinIO 测试对象失败", ex);
        }
    }

    private int minioObjectCount() throws Exception {
        int count = 0;
        for (io.minio.Result<Item> result : minioClient.listObjects(ListObjectsArgs.builder()
                .bucket(minioProperties.bucket()).prefix(OBJECT_PREFIX).recursive(true).build())) {
            result.get();
            count++;
        }
        return count;
    }

    private byte[] pdfBytes(String marker) {
        return ("%PDF-1.7\n% OA IT invoice " + marker + " " + UUID.randomUUID() + "\n%%EOF\n")
                .getBytes(StandardCharsets.UTF_8);
    }

    private byte[] pngBytes(String marker) {
        byte[] header = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        byte[] payload = ("OA-PNG-" + marker + "-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[header.length + payload.length];
        System.arraycopy(header, 0, result, 0, header.length);
        System.arraycopy(payload, 0, result, header.length, payload.length);
        return result;
    }

    private byte[] jpegBytes(String marker) {
        byte[] payload = ("OA-JPEG-" + marker + "-" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[3 + payload.length];
        result[0] = (byte) 0xFF;
        result[1] = (byte) 0xD8;
        result[2] = (byte) 0xFF;
        System.arraycopy(payload, 0, result, 3, payload.length);
        return result;
    }

    private static String sha256Hex(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_apply WHERE applicant_id BETWEEN 12000 AND 12099 OR created_by BETWEEN 12000 AND 12099",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_item i
                LEFT JOIN biz_expense_apply a ON a.id = i.apply_id WHERE a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_expense_invoice WHERE uploaded_by BETWEEN 12000 AND 12099",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM biz_expense_invoice i
                LEFT JOIN biz_expense_apply a ON a.id = i.apply_id
                WHERE i.apply_id IS NOT NULL AND a.id IS NULL
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_business_binding WHERE business_key LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_process_variable WHERE business_key LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM biz_approval_record WHERE business_key LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RU_EXECUTION WHERE BUSINESS_KEY_ LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_HI_PROCINST WHERE BUSINESS_KEY_ LIKE 'EX-%'", Integer.class)).isZero();
        assertThat(repositoryService.createDeploymentQuery().deploymentNameLike(DEPLOYMENT_PREFIX + "%").count())
                .isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 12000 AND 12099 OR username LIKE 'it_ex_%' OR user_agent LIKE 'OA-EX-IT%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 12000 AND 12099 OR username LIKE 'it_ex_%' OR user_agent LIKE 'OA-EX-IT%'",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 12000 AND 12099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 12000 AND 12099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 12000 AND 12099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 12000 AND 12099", Integer.class)).isZero();
        Set<String> keys = redis.keys("oa:*");
        assertThat(keys == null || keys.isEmpty()).isTrue();
        try {
            assertThat(minioObjectCount()).isZero();
        } catch (Exception ex) {
            throw new AssertionError("检查 MinIO 测试桶残留失败", ex);
        }
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, leader_user_id, sort_order, status, deleted) VALUES
                (?, 0,     '0',             'IT报销根部门', 'IT_EX_DEPT_12000', ?,     0, 1, 0),
                (?, ?,     '0,12000',       'IT研发部',     'IT_EX_DEPT_12001', ?,     1, 1, 0),
                (?, ?,     '0,12000',       'IT市场部',     'IT_EX_DEPT_12002', ?,     2, 1, 0),
                (?, ?,     '0,12000,12001', 'IT研发一组',   'IT_EX_DEPT_12003', ?,     3, 1, 0)
                """,
                DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_ID, DEPT_ROOT_ID, USER_MANAGER_ID,
                DEPT_MARKET_ID, DEPT_ROOT_ID, USER_ADMIN_ID,
                DEPT_RD_SUB_ID, DEPT_RD_ID, USER_MANAGER_ID);

        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT报销管理员',   'IT_EX_ADMIN',      4, 0, 1, 0),
                (?, 'IT报销员工',     'IT_EX_EMPLOYEE',   1, 1, 1, 0),
                (?, 'IT部门负责人',   'IT_EX_DEPT_MGR',   2, 2, 1, 0),
                (?, 'IT上级部门负责人', 'IT_EX_DEPT_CHILD', 3, 3, 1, 0),
                (?, 'IT财务角色',     'FINANCE',          1, 4, 1, 0),
                (?, 'IT无报销权限',   'IT_EX_BASIC',      1, 5, 1, 0)
                """,
                ROLE_ADMIN_ID, ROLE_EMPLOYEE_ID, ROLE_DEPT_MANAGER_ID,
                ROLE_DEPT_CHILD_ID, ROLE_FINANCE_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_ex_admin',    ?, 'IT报销管理员',   ?, 1, 0),
                (?, 'it_ex_a',        ?, 'IT报销员工A',    ?, 1, 0),
                (?, 'it_ex_b',        ?, 'IT报销员工B',    ?, 1, 0),
                (?, 'it_ex_mgr',      ?, 'IT研发部负责人', ?, 1, 0),
                (?, 'it_ex_fin',      ?, 'IT财务审批人',   ?, 1, 0),
                (?, 'it_ex_c',        ?, 'IT市场部员工C',  ?, 1, 0),
                (?, 'it_ex_basic',    ?, 'IT无报销权限',   ?, 1, 0),
                (?, 'it_ex_sub',      ?, 'IT研发一组员工', ?, 1, 0),
                (?, 'it_ex_childmgr', ?, 'IT上级负责人',   ?, 1, 0)
                """,
                USER_ADMIN_ID, encodedPassword, DEPT_ROOT_ID,
                USER_A_ID, encodedPassword, DEPT_RD_ID,
                USER_B_ID, encodedPassword, DEPT_RD_ID,
                USER_MANAGER_ID, encodedPassword, DEPT_RD_ID,
                USER_FINANCE_ID, encodedPassword, DEPT_ROOT_ID,
                USER_C_ID, encodedPassword, DEPT_MARKET_ID,
                USER_BASIC_ID, encodedPassword, DEPT_RD_ID,
                USER_SUB_ID, encodedPassword, DEPT_RD_SUB_ID,
                USER_CHILD_MGR_ID, encodedPassword, DEPT_RD_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (12010, 0,     '报销测试目录', 'M', '/expense-test',       NULL,                  NULL,                       1, 1, 1, 0),
                (12011, 12010, '报销测试页',   'C', '/expense-test/index', 'expenses/index',      'business:expense:view',    1, 1, 1, 0),
                (12012, 12011, '查询报销',     'F', NULL,                   NULL,                  'business:expense:list',    2, 1, 1, 0),
                (12013, 12011, '提交报销',     'F', NULL,                   NULL,                  'business:expense:create',  3, 1, 1, 0),
                (12014, 12011, '同意审批任务', 'F', NULL,                   NULL,                  'workflow:task:approve',    4, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?), (?, ?)
                """,
                USER_ADMIN_ID, ROLE_ADMIN_ID,
                USER_A_ID, ROLE_EMPLOYEE_ID,
                USER_B_ID, ROLE_EMPLOYEE_ID,
                USER_MANAGER_ID, ROLE_DEPT_MANAGER_ID,
                USER_FINANCE_ID, ROLE_FINANCE_ID,
                USER_C_ID, ROLE_EMPLOYEE_ID,
                USER_BASIC_ID, ROLE_BASIC_ID,
                USER_SUB_ID, ROLE_EMPLOYEE_ID,
                USER_CHILD_MGR_ID, ROLE_DEPT_CHILD_ID);

        for (long menuId = 12010L; menuId <= 12014L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        for (long menuId : List.of(12010L, 12011L, 12012L, 12013L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_EMPLOYEE_ID, menuId);
        }
        for (long roleId : List.of(ROLE_DEPT_MANAGER_ID, ROLE_FINANCE_ID)) {
            for (long menuId : List.of(12010L, 12011L, 12012L, 12014L)) {
                jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, menuId);
            }
        }
        for (long menuId : List.of(12010L, 12011L, 12012L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_DEPT_CHILD_ID, menuId);
        }
        for (long menuId : List.of(12010L, 12011L)) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_BASIC_ID, menuId);
        }
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("DELETE FROM biz_expense_apply WHERE applicant_id BETWEEN 12000 AND 12099 OR created_by BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM biz_expense_invoice WHERE uploaded_by BETWEEN 12000 AND 12099");
        jdbc.update("""
                DELETE FROM biz_approval_record
                WHERE business_key LIKE 'EX-%' OR operator_id BETWEEN 12000 AND 12099
                """);
        jdbc.update("DELETE FROM wf_process_variable WHERE business_key LIKE 'EX-%'");
        jdbc.update("""
                DELETE FROM wf_business_binding
                WHERE business_key LIKE 'EX-%' OR initiator_id BETWEEN 12000 AND 12099
                """);
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 12000 AND 12099 OR username LIKE 'it_ex_%' OR user_agent LIKE 'OA-EX-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 12000 AND 12099 OR username LIKE 'it_ex_%' OR user_agent LIKE 'OA-EX-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 12000 AND 12099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 12000 AND 12099");
        Set<String> keys = redis.keys("oa:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
        cleanMinioObjects();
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

    private record Session(String accessToken, String refreshToken) {
    }
}