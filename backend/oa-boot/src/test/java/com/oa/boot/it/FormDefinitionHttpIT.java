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
 * 动态表单定义真实 HTTP 集成测试（Task5.1，默认不随单元测试执行）。
 *
 * <p>覆盖：创建草稿版本自动递增与 JSON 规范化落库；分页列表过滤/排序/分页；详情与按 formKey 读取已发布版本；
 * 发布归档旧版本、重复发布幂等与归档版本回滚；操作日志与只读不写日志；schema 严格校验（未知属性、重复 key、
 * 循环依赖、非法默认值、非法正则、超大 JSON）及失败审计；参数校验与 404；401/403 权限隔离；
 * OpenAPI v0.12.0 与 Flyway V5/MySQL JSON 列/唯一索引契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class FormDefinitionHttpIT {

    private static final long DEPT_ID = 10000L;
    private static final long ROLE_ADMIN_ID = 10000L;
    private static final long ROLE_BASIC_ID = 10001L;
    private static final long USER_ADMIN_ID = 10000L;
    private static final long USER_BASIC_ID = 10001L;
    private static final String BASE_PATH = "/api/v1/forms/definitions";
    private static final String DEFAULT_UA = "OA-FORM-IT/1.0";
    private static final String AUDIT_UA = "OA-FORM-IT/AUDIT";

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
        rawPassword = "FormIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void createVersionsListDetailPublishArchiveAndRollback() throws Exception {
        Session admin = login("it_form_admin");
        JsonNode me = data(request("GET", "/api/v1/auth/me", admin.accessToken(), null, DEFAULT_UA));
        assertThat(values(me.path("permissions")))
                .contains("business:form:list", "business:form:create", "business:form:publish");

        HttpResponse<String> createdV1 = create(admin, "it_form_leave", " IT 请假申请 ", " IT 请假流程 ",
                schemaV1(), AUDIT_UA);
        assertThat(createdV1.statusCode()).isEqualTo(200);
        JsonNode v1 = data(createdV1);
        long v1Id = v1.path("id").asLong();
        assertThat(v1Id).isPositive();
        assertThat(v1.path("formKey").asString()).isEqualTo("it_form_leave");
        assertThat(v1.path("formName").asString()).isEqualTo("IT 请假申请");
        assertThat(v1.path("description").asString()).isEqualTo("IT 请假流程");
        assertThat(v1.path("version").asInt()).isEqualTo(1);
        assertThat(v1.path("status").asString()).isEqualTo("DRAFT");
        assertThat(v1.path("publishedAt").isNull()).isTrue();
        assertThat(v1.path("createdBy").asLong()).isEqualTo(USER_ADMIN_ID);
        assertThat(v1.path("updatedBy").asLong()).isEqualTo(USER_ADMIN_ID);
        assertThat(v1.path("fieldCount").asInt()).isEqualTo(7);
        assertThat(v1.path("createdAt").asString()).isNotBlank();
        assertThat(v1.path("updatedAt").asString()).isNotBlank();
        JsonNode schema = v1.path("schema");
        assertThat(schema.path("schemaVersion").asInt()).isEqualTo(1);
        assertThat(schema.path("title").asString()).isEqualTo("IT 请假表单");
        assertThat(schema.path("description").asString()).isEqualTo("IT 条件可见表单");
        assertThat(schema.path("columns").asInt()).isEqualTo(2);
        assertThat(schema.path("submitLabel").asString()).isEqualTo("提交申请");
        assertThat(schema.path("fields")).hasSize(7);
        JsonNode leaveType = field(schema, "leaveType");
        assertThat(leaveType.path("required").asBoolean()).isTrue();
        assertThat(leaveType.path("span").asInt()).isEqualTo(1);
        assertThat(leaveType.path("placeholder").asString()).isEqualTo("请选择");
        assertThat(leaveType.path("options")).hasSize(2);
        assertThat(leaveType.path("defaultValue").asString()).isEqualTo("annual");
        JsonNode days = field(schema, "days");
        assertThat(days.path("required").asBoolean()).isTrue();
        assertThat(days.path("validation").path("min").asDouble()).isEqualTo(0.5);
        assertThat(days.path("validation").path("max").asInt()).isEqualTo(30);
        JsonNode medicalNote = field(schema, "medicalNote");
        assertThat(medicalNote.path("span").asInt()).isEqualTo(2);
        assertThat(medicalNote.path("visibleWhen").path("field").asString()).isEqualTo("leaveType");
        assertThat(medicalNote.path("visibleWhen").path("operator").asString()).isEqualTo("eq");
        assertThat(medicalNote.path("visibleWhen").path("value").asString()).isEqualTo("sick");
        JsonNode handover = field(schema, "handover");
        assertThat(handover.path("visibleWhen").path("logic").asString()).isEqualTo("all");
        assertThat(handover.path("visibleWhen").path("conditions")).hasSize(2);
        JsonNode urgent = field(schema, "urgent");
        assertThat(urgent.path("visibleWhen").path("operator").asString()).isEqualTo("gt");
        assertThat(urgent.path("visibleWhen").path("value").asInt()).isEqualTo(3);
        assertThat(field(schema, "notifyChannels").path("defaultValue")).hasSize(1);

        JsonNode v2 = data(create(admin, "it_form_leave", "IT 请假申请 v2", "二版", schemaV2(), DEFAULT_UA));
        long v2Id = v2.path("id").asLong();
        assertThat(v2.path("version").asInt()).isEqualTo(2);
        assertThat(v2.path("status").asString()).isEqualTo("DRAFT");
        assertThat(v2.path("fieldCount").asInt()).isEqualTo(2);
        assertThat(v2.path("description").asString()).isEqualTo("二版");

        // 不同 formKey 独立从版本 1 开始
        JsonNode other = data(create(admin, "it_form_expense", "IT 报销申请", null, schemaSimple(), DEFAULT_UA));
        assertThat(other.path("version").asInt()).isEqualTo(1);

        // 列表：formKey 过滤、版本倒序、摘要不含 schema
        JsonNode pageByKey = data(get(BASE_PATH + "?formKey=it_form_leave", admin.accessToken(), null));
        assertThat(pageByKey.path("total").asLong()).isEqualTo(2);
        assertThat(pageByKey.path("page").asLong()).isEqualTo(1);
        assertThat(pageByKey.path("size").asLong()).isEqualTo(20);
        assertThat(pageByKey.path("records")).hasSize(2);
        assertThat(pageByKey.path("records").get(0).path("id").asLong()).isEqualTo(v2Id);
        assertThat(pageByKey.path("records").get(0).path("version").asInt()).isEqualTo(2);
        assertThat(pageByKey.path("records").get(0).path("fieldCount").asInt()).isEqualTo(2);
        assertThat(pageByKey.path("records").get(0).has("schema")).isFalse();
        assertThat(pageByKey.path("records").get(1).path("id").asLong()).isEqualTo(v1Id);
        assertThat(pageByKey.path("records").get(1).path("version").asInt()).isEqualTo(1);

        // 名称模糊 + 小写状态 + 分页
        JsonNode pageByName = data(get(BASE_PATH + "?formName=" + enc("请假") + "&status=draft&page=1&size=1",
                admin.accessToken(), null));
        assertThat(pageByName.path("total").asLong()).isEqualTo(2);
        assertThat(pageByName.path("page").asLong()).isEqualTo(1);
        assertThat(pageByName.path("size").asLong()).isEqualTo(1);
        assertThat(pageByName.path("records")).hasSize(1);
        assertThat(pageByName.path("records").get(0).path("version").asInt()).isEqualTo(2);
        assertThat(data(get(BASE_PATH + "?formKey=it_form_leave&status=published", admin.accessToken(), null))
                .path("total").asLong()).isZero();
        assertThat(data(get(BASE_PATH + "?page=2&size=1&formKey=it_form_leave", admin.accessToken(), null))
                .path("records").get(0).path("version").asInt()).isEqualTo(1);

        // 详情与未发布 404
        JsonNode detailV1 = data(get(BASE_PATH + "/" + v1Id, admin.accessToken(), null));
        assertThat(detailV1.path("version").asInt()).isEqualTo(1);
        assertThat(detailV1.path("schema").path("fields")).hasSize(7);
        HttpResponse<String> notPublished = get(BASE_PATH + "/published/it_form_leave", admin.accessToken(), null);
        assertThat(notPublished.statusCode()).isEqualTo(404);
        assertThat(json(notPublished).path("code").asInt()).isEqualTo(40400);
        assertThat(json(notPublished).path("message").asString()).isEqualTo("已发布的表单定义不存在: it_form_leave");

        // 发布 v2 -> 已发布 v2
        HttpResponse<String> publishV2 = post(BASE_PATH + "/" + v2Id + "/publish", admin.accessToken(), null, AUDIT_UA);
        assertThat(publishV2.statusCode()).isEqualTo(200);
        JsonNode publishedV2 = data(publishV2);
        assertThat(publishedV2.path("status").asString()).isEqualTo("PUBLISHED");
        assertThat(publishedV2.path("publishedAt").asString()).isNotBlank();
        assertThat(publishedV2.path("updatedBy").asLong()).isEqualTo(USER_ADMIN_ID);
        JsonNode current = data(get(BASE_PATH + "/published/it_form_leave", admin.accessToken(), null));
        assertThat(current.path("id").asLong()).isEqualTo(v2Id);
        assertThat(current.path("version").asInt()).isEqualTo(2);
        assertThat(data(get(BASE_PATH + "/" + v1Id, admin.accessToken(), null)).path("status").asString())
                .isEqualTo("DRAFT");

        // 发布 v1（回滚）-> v2 归档，v1 已发布
        HttpResponse<String> publishV1 = post(BASE_PATH + "/" + v1Id + "/publish", admin.accessToken(), null, AUDIT_UA);
        assertThat(publishV1.statusCode()).isEqualTo(200);
        assertThat(data(publishV1).path("status").asString()).isEqualTo("PUBLISHED");
        assertThat(data(publishV1).path("publishedAt").asString()).isNotBlank();
        assertThat(data(get(BASE_PATH + "/" + v2Id, admin.accessToken(), null)).path("status").asString())
                .isEqualTo("ARCHIVED");
        JsonNode rolledBack = data(get(BASE_PATH + "/published/it_form_leave", admin.accessToken(), null));
        assertThat(rolledBack.path("id").asLong()).isEqualTo(v1Id);
        assertThat(rolledBack.path("version").asInt()).isEqualTo(1);

        // 重复发布已发布版本幂等：publishedAt 不变
        String publishedAt = data(publishV1).path("publishedAt").asString();
        HttpResponse<String> republish = post(BASE_PATH + "/" + v1Id + "/publish", admin.accessToken(), null, AUDIT_UA);
        assertThat(republish.statusCode()).isEqualTo(200);
        assertThat(data(republish).path("status").asString()).isEqualTo("PUBLISHED");
        assertThat(data(republish).path("publishedAt").asString()).isEqualTo(publishedAt);

        // 已发布时新建草稿 v3 不影响当前发布版本
        JsonNode v3 = data(create(admin, "it_form_leave", "IT 请假申请 v3", null, schemaSimple(), DEFAULT_UA));
        assertThat(v3.path("version").asInt()).isEqualTo(3);
        assertThat(v3.path("status").asString()).isEqualTo("DRAFT");
        assertThat(data(get(BASE_PATH + "/published/it_form_leave", admin.accessToken(), null)).path("id").asLong())
                .isEqualTo(v1Id);
        JsonNode publishedList = data(get(BASE_PATH + "?formKey=it_form_leave&status=PUBLISHED",
                admin.accessToken(), null));
        assertThat(publishedList.path("total").asLong()).isEqualTo(1);
        assertThat(publishedList.path("records").get(0).path("id").asLong()).isEqualTo(v1Id);

        // MySQL JSON 列往返与状态唯一性
        assertThat(jdbc.queryForObject(
                "SELECT JSON_EXTRACT(schema_json, '$.columns') FROM wf_form_definition WHERE id = ?",
                Integer.class, v1Id)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT JSON_LENGTH(schema_json, '$.fields') FROM wf_form_definition WHERE id = ?",
                Integer.class, v1Id)).isEqualTo(7);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM wf_form_definition
                WHERE form_key = 'it_form_leave' AND status = 'PUBLISHED'
                """, Integer.class)).isEqualTo(1);

        // 写操作日志（4 次创建 + 3 次发布），读请求不写日志
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log WHERE request_uri LIKE '/api/v1/forms/definitions%'
                """, Integer.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE request_method = 'GET' AND request_uri LIKE '/api/v1/forms/definitions%'
                """, Integer.class)).isZero();
        Map<String, Object> createLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri,
                       request_params, status, error_msg, user_agent
                FROM sys_oper_log WHERE operation = '创建表单定义草稿' ORDER BY id ASC LIMIT 1
                """);
        assertThat(((Number) createLog.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(createLog.get("username")).isEqualTo("it_form_admin");
        assertThat(createLog.get("module")).isEqualTo("动态表单");
        assertThat(createLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(createLog.get("request_method")).isEqualTo("POST");
        assertThat(createLog.get("request_uri")).isEqualTo(BASE_PATH);
        assertThat(String.valueOf(createLog.get("request_params"))).contains("it_form_leave", "schema");
        assertThat(createLog.get("status")).isEqualTo(1);
        assertThat(createLog.get("error_msg")).isNull();
        assertThat(createLog.get("user_agent")).isEqualTo(AUDIT_UA);
        Map<String, Object> publishLog = jdbc.queryForMap("""
                SELECT user_id, operation, oper_type, request_method, request_uri, request_params, status, user_agent
                FROM sys_oper_log WHERE operation = '发布表单定义' ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) publishLog.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(publishLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(publishLog.get("request_method")).isEqualTo("POST");
        assertThat(publishLog.get("request_uri")).isEqualTo(BASE_PATH + "/" + v1Id + "/publish");
        assertThat(String.valueOf(publishLog.get("request_params"))).contains(String.valueOf(v1Id));
        assertThat(publishLog.get("status")).isEqualTo(1);
        assertThat(publishLog.get("user_agent")).isEqualTo(AUDIT_UA);
    }

    @Test
    void schemaValidationRejectsInvalidDefinitionsAndWritesFailureAudit() throws Exception {
        Session admin = login("it_form_admin");

        // Bean Validation 失败（400/40001）
        HttpResponse<String> missing = post(BASE_PATH, admin.accessToken(), "{}", DEFAULT_UA);
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(json(missing).path("code").asInt()).isEqualTo(40001);
        assertThat(json(missing).path("message").asString()).contains("formKey", "formName", "schema");

        HttpResponse<String> badKey = create(admin, "IT_FORM", "坏标识", null, schemaSimple(), DEFAULT_UA);
        assertThat(badKey.statusCode()).isEqualTo(400);
        assertThat(json(badKey).path("code").asInt()).isEqualTo(40001);
        assertThat(json(badKey).path("message").asString()).contains("表单标识必须");

        HttpResponse<String> longName = create(admin, "it_form_bad", "x".repeat(129), null, schemaSimple(), DEFAULT_UA);
        assertThat(longName.statusCode()).isEqualTo(400);
        assertThat(json(longName).path("code").asInt()).isEqualTo(40001);

        // 请求体无法解析（400/40000）
        HttpResponse<String> malformed = post(BASE_PATH, admin.accessToken(), "{\"formKey\":\"it_form_bad\"",
                DEFAULT_UA);
        assertThat(malformed.statusCode()).isEqualTo(400);
        assertThat(json(malformed).path("code").asInt()).isEqualTo(40000);
        assertThat(json(malformed).path("message").asString()).isEqualTo("请求体格式错误或无法解析");

        // schema 结构不合法（400/40000），均不落库
        assertSchemaRejected(admin, "{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}],\"extra\":1}",
                "不支持的属性: extra");
        assertSchemaRejected(admin, """
                {"schemaVersion":1,"fields":[
                  {"key":"a","label":"A","type":"text"},
                  {"key":"a","label":"B","type":"text"}
                ]}
                """, "字段 key 重复: a");
        assertSchemaRejected(admin, """
                {"schemaVersion":1,"fields":[
                  {"key":"a","label":"A","type":"switch",
                   "visibleWhen":{"field":"b","operator":"eq","value":true}},
                  {"key":"b","label":"B","type":"switch",
                   "visibleWhen":{"field":"a","operator":"eq","value":true}}
                ]}
                """, "循环: a -> b -> a");
        assertSchemaRejected(admin, """
                {"schemaVersion":1,"fields":[
                  {"key":"a","label":"A","type":"select","options":[{"label":"甲","value":"x"}],"defaultValue":"y"}
                ]}
                """, "不在字段选项范围内");
        assertSchemaRejected(admin, """
                {"schemaVersion":1,"fields":[
                  {"key":"a","label":"A","type":"text","validation":{"pattern":"["}}
                ]}
                """, "不是合法的正则表达式");

        Map<String, Object> big = new LinkedHashMap<>();
        big.put("schemaVersion", 1);
        List<Map<String, Object>> manyFields = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("key", "f" + i);
            field.put("label", "x".repeat(3000));
            field.put("type", "text");
            manyFields.add(field);
        }
        big.put("schemaVersion", 1);
        big.put("fields", manyFields);
        HttpResponse<String> oversized = create(admin, "it_form_bad", "超大表单", null, big, DEFAULT_UA);
        assertThat(oversized.statusCode()).isEqualTo(400);
        assertThat(json(oversized).path("code").asInt()).isEqualTo(40000);
        assertThat(json(oversized).path("message").asString()).contains("65536");

        // 失败创建不落库，且 6 次进入控制器的 schema 校验失败均写失败操作日志
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_form_definition", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE operation = '创建表单定义草稿' AND status = 0
                """, Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE operation = '创建表单定义草稿' AND status = 0 AND error_msg LIKE '%表单定义不合法%'
                """, Integer.class)).isEqualTo(6);
        Map<String, Object> failedLog = jdbc.queryForMap("""
                SELECT user_id, oper_type, request_uri, status, error_msg
                FROM sys_oper_log WHERE operation = '创建表单定义草稿' ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) failedLog.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(failedLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(failedLog.get("request_uri")).isEqualTo(BASE_PATH);
        assertThat(failedLog.get("status")).isEqualTo(0);
        assertThat((String) failedLog.get("error_msg")).contains("65536");

        // 404：详情与发布不存在
        HttpResponse<String> missingDetail = get(BASE_PATH + "/999999", admin.accessToken(), null);
        assertThat(missingDetail.statusCode()).isEqualTo(404);
        assertThat(json(missingDetail).path("message").asString()).isEqualTo("表单定义不存在: 999999");
        HttpResponse<String> missingPublish = post(BASE_PATH + "/999999/publish", admin.accessToken(), null,
                DEFAULT_UA);
        assertThat(missingPublish.statusCode()).isEqualTo(404);
        assertThat(json(missingPublish).path("code").asInt()).isEqualTo(40400);

        // 参数与路径校验
        HttpResponse<String> badStatus = get(BASE_PATH + "?status=UNKNOWN", admin.accessToken(), null);
        assertThat(badStatus.statusCode()).isEqualTo(400);
        assertThat(json(badStatus).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badStatus).path("message").asString()).contains("表单状态只支持");
        assertThat(get(BASE_PATH + "?page=0", admin.accessToken(), null).statusCode()).isEqualTo(400);
        assertThat(json(get(BASE_PATH + "?page=0", admin.accessToken(), null)).path("code").asInt()).isEqualTo(40001);
        assertThat(json(get(BASE_PATH + "?size=101", admin.accessToken(), null)).path("code").asInt()).isEqualTo(40001);
        assertThat(json(get(BASE_PATH + "?formKey=" + "k".repeat(65), admin.accessToken(), null))
                .path("code").asInt()).isEqualTo(40001);
        HttpResponse<String> badIdType = get(BASE_PATH + "/abc", admin.accessToken(), null);
        assertThat(badIdType.statusCode()).isEqualTo(400);
        assertThat(json(badIdType).path("code").asInt()).isEqualTo(40000);
        HttpResponse<String> zeroId = get(BASE_PATH + "/0", admin.accessToken(), null);
        assertThat(zeroId.statusCode()).isEqualTo(400);
        assertThat(json(zeroId).path("code").asInt()).isEqualTo(40001);
        HttpResponse<String> badPublishedKey = get(BASE_PATH + "/published/BadKey", admin.accessToken(), null);
        assertThat(badPublishedKey.statusCode()).isEqualTo(400);
        assertThat(json(badPublishedKey).path("code").asInt()).isEqualTo(40000);
        assertThat(json(badPublishedKey).path("message").asString()).contains("表单标识必须");
        assertThat(get(BASE_PATH + "/published/" + "k".repeat(65), admin.accessToken(), null).statusCode())
                .isEqualTo(400);
    }

    @Test
    void permissionsAndAuthenticationGuardAllFormEndpoints() throws Exception {
        HttpResponse<String> anonymousCreate = post(BASE_PATH, null, createBody("it_form_anon", "匿名", null,
                schemaSimple()), DEFAULT_UA);
        HttpResponse<String> anonymousList = get(BASE_PATH, null, null);
        HttpResponse<String> anonymousDetail = get(BASE_PATH + "/1", null, null);
        HttpResponse<String> anonymousPublished = get(BASE_PATH + "/published/it_form_leave", null, null);
        HttpResponse<String> anonymousPublish = post(BASE_PATH + "/1/publish", null, null, DEFAULT_UA);
        for (HttpResponse<String> response : List.of(
                anonymousCreate, anonymousList, anonymousDetail, anonymousPublished, anonymousPublish)) {
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(json(response).path("code").asInt()).isEqualTo(40100);
        }

        Session basic = login("it_form_basic");
        JsonNode permissions = data(request("GET", "/api/v1/auth/me", basic.accessToken(), null, DEFAULT_UA))
                .path("permissions");
        assertThat(values(permissions)).contains("business:form:view")
                .doesNotContain("business:form:list", "business:form:create", "business:form:publish");

        HttpResponse<String> basicCreate = create(basic, "it_form_bad", "无权限", null, schemaSimple(), DEFAULT_UA);
        HttpResponse<String> basicList = get(BASE_PATH, basic.accessToken(), null);
        HttpResponse<String> basicDetail = get(BASE_PATH + "/1", basic.accessToken(), null);
        HttpResponse<String> basicPublished = get(BASE_PATH + "/published/it_form_leave", basic.accessToken(), null);
        HttpResponse<String> basicPublish = post(BASE_PATH + "/1/publish", basic.accessToken(), null, DEFAULT_UA);
        for (HttpResponse<String> response : List.of(
                basicCreate, basicList, basicDetail, basicPublished, basicPublish)) {
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(json(response).path("code").asInt()).isEqualTo(40300);
        }
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?", Integer.class, USER_BASIC_ID)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM wf_form_definition", Integer.class)).isZero();

        // 管理员权限足够时可以创建、查询、发布
        Session admin = login("it_form_admin");
        JsonNode created = data(create(admin, "it_form_leave", "IT 请假申请", null, schemaSimple(), DEFAULT_UA));
        long id = created.path("id").asLong();
        assertThat(post(BASE_PATH + "/" + id + "/publish", admin.accessToken(), null, DEFAULT_UA).statusCode())
                .isEqualTo(200);
        assertThat(get(BASE_PATH + "/" + id, admin.accessToken(), null).statusCode()).isEqualTo(200);
        assertThat(get(BASE_PATH + "/published/it_form_leave", admin.accessToken(), null).statusCode()).isEqualTo(200);
    }

    @Test
    void openApiAndFlywayMigrationContractMatchTask51() throws Exception {
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.12.0");
        JsonNode paths = body.path("paths");
        assertThat(paths.has(BASE_PATH)).isTrue();
        assertThat(paths.has(BASE_PATH + "/{id}")).isTrue();
        assertThat(paths.has(BASE_PATH + "/{id}/publish")).isTrue();
        assertThat(paths.has(BASE_PATH + "/published/{formKey}")).isTrue();
        assertThat(paths.path(BASE_PATH).has("post")).isTrue();
        assertThat(paths.path(BASE_PATH).has("get")).isTrue();
        assertThat(paths.path(BASE_PATH + "/{id}").has("get")).isTrue();
        assertThat(paths.path(BASE_PATH + "/{id}/publish").has("post")).isTrue();
        assertThat(paths.path(BASE_PATH + "/published/{formKey}").has("get")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '5' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT DATA_TYPE FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wf_form_definition' AND COLUMN_NAME = 'schema_json'
                """, String.class)).isEqualToIgnoringCase("json");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wf_form_definition'
                  AND INDEX_NAME = 'uk_wf_form_definition_key_version' AND NON_UNIQUE = 0
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'wf_form_definition'
                  AND CONSTRAINT_TYPE = 'CHECK' AND CONSTRAINT_NAME = 'chk_wf_form_definition_status'
                """, Integer.class)).isEqualTo(1);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private void assertSchemaRejected(Session admin, String schemaJson, String expectedMessagePart) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("formKey", "it_form_bad");
        body.put("formName", "非法 schema");
        body.put("schema", jsonMapper.readTree(schemaJson));
        HttpResponse<String> response = post(BASE_PATH, admin.accessToken(),
                jsonMapper.writeValueAsString(body), DEFAULT_UA);
        assertThat(response.statusCode()).as(schemaJson).isEqualTo(400);
        JsonNode payload = json(response);
        assertThat(payload.path("code").asInt()).isEqualTo(40000);
        assertThat(payload.path("message").asString()).contains(expectedMessagePart);
    }

    private JsonNode field(JsonNode schema, String key) {
        for (JsonNode item : schema.path("fields")) {
            if (key.equals(item.path("key").asString())) {
                return item;
            }
        }
        throw new AssertionError("schema 缺少字段: " + key);
    }

    private Map<String, Object> schemaV1() {
        Map<String, Object> leaveType = Map.of(
                "key", "leaveType", "label", "请假类型", "type", "select", "required", true,
                "placeholder", "请选择",
                "options", List.of(
                        Map.of("label", "年假", "value", "annual"),
                        Map.of("label", "病假", "value", "sick")),
                "defaultValue", "annual");
        Map<String, Object> days = Map.of(
                "key", "days", "label", "请假天数", "type", "number", "required", true,
                "validation", Map.of("min", 0.5, "max", 30));
        Map<String, Object> startDate = Map.of(
                "key", "startDate", "label", "开始日期", "type", "date", "required", true);
        Map<String, Object> medicalNote = Map.of(
                "key", "medicalNote", "label", "病假证明说明", "type", "textarea", "span", 2,
                "placeholder", "请说明就诊安排",
                "visibleWhen", Map.of("field", "leaveType", "operator", "eq", "value", "sick"));
        Map<String, Object> urgent = Map.of(
                "key", "urgent", "label", "加急", "type", "switch", "defaultValue", false,
                "visibleWhen", Map.of("field", "days", "operator", "gt", "value", 3));
        Map<String, Object> handover = Map.of(
                "key", "handover", "label", "交接事项", "type", "text", "required", true,
                "validation", Map.of("minLength", 2, "maxLength", 100),
                "visibleWhen", Map.of("logic", "all", "conditions", List.of(
                        Map.of("field", "leaveType", "operator", "in", "value", List.of("annual", "sick")),
                        Map.of("field", "days", "operator", "gte", "value", 3))));
        Map<String, Object> notifyChannels = Map.of(
                "key", "notifyChannels", "label", "通知方式", "type", "checkbox",
                "options", List.of(
                        Map.of("label", "IM", "value", "im"),
                        Map.of("label", "邮件", "value", "email")),
                "defaultValue", List.of("im"),
                "validation", Map.of("minSelected", 1));

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("schemaVersion", 1);
        schema.put("title", " IT 请假表单 ");
        schema.put("description", " IT 条件可见表单 ");
        schema.put("columns", 2);
        schema.put("submitLabel", "提交申请");
        schema.put("fields", List.of(leaveType, days, startDate, medicalNote, urgent, handover, notifyChannels));
        return schema;
    }

    private Map<String, Object> schemaV2() {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("schemaVersion", 1);
        schema.put("title", "IT 请假申请表 v2");
        schema.put("fields", List.of(
                Map.of("key", "reason", "label", "请假事由", "type", "textarea", "required", true),
                Map.of("key", "days", "label", "请假天数", "type", "number",
                        "validation", Map.of("min", 1, "max", 15))));
        return schema;
    }

    private Map<String, Object> schemaSimple() {
        return Map.of(
                "schemaVersion", 1,
                "fields", List.of(Map.of("key", "subject", "label", "标题", "type", "text", "required", true,
                        "validation", Map.of("maxLength", 100))));
    }

    private String createBody(String formKey, String formName, String description, Object schema) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("formKey", formKey);
        body.put("formName", formName);
        if (description != null) {
            body.put("description", description);
        }
        body.put("schema", schema);
        return jsonMapper.writeValueAsString(body);
    }

    private HttpResponse<String> create(Session session, String formKey, String formName, String description,
            Object schema, String userAgent) throws Exception {
        return post(BASE_PATH, session.accessToken(), createBody(formKey, formName, description, schema), userAgent);
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM wf_form_definition WHERE form_key LIKE 'it_form_%'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 10000 AND 10099", Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT表单部门', 'IT_FORM_DEPT_10000', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT表单管理员', 'IT_FORM_ADMIN', 4, 0, 1, 0),
                (?, 'IT表单基础用户', 'IT_FORM_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_form_admin', ?, 'IT表单管理员', ?, 1, 0),
                (?, 'it_form_basic', ?, 'IT表单基础用户', ?, 1, 0)
                """, USER_ADMIN_ID, encodedPassword, DEPT_ID, USER_BASIC_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (10000, 0,     '表单测试目录', 'M', '/form-test',       NULL,           NULL,                     1, 1, 1, 0),
                (10001, 10000, '表单测试页',   'C', '/form-test/index', 'forms/index',  'business:form:view',     1, 1, 1, 0),
                (10002, 10001, '查询表单定义', 'F', NULL,               NULL,           'business:form:list',     2, 1, 1, 0),
                (10003, 10001, '创建表单草稿', 'F', NULL,               NULL,           'business:form:create',   3, 1, 1, 0),
                (10004, 10001, '发布表单定义', 'F', NULL,               NULL,           'business:form:publish',  4, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?), (?, ?)
                """, USER_ADMIN_ID, ROLE_ADMIN_ID, USER_BASIC_ID, ROLE_BASIC_ID);
        for (long menuId = 10000L; menuId <= 10004L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, menuId);
        }
        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?), (?, ?)",
                ROLE_BASIC_ID, 10000L, ROLE_BASIC_ID, 10001L);
    }

    private void cleanUp() {
        jdbc.update("DELETE FROM wf_form_definition WHERE form_key LIKE 'it_form_%' OR created_by BETWEEN 10000 AND 10099");
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 10000 AND 10099 OR username LIKE 'it_form_%' OR user_agent LIKE 'OA-FORM-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 10000 AND 10099 OR username LIKE 'it_form_%' OR user_agent LIKE 'OA-FORM-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 10000 AND 10099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 10000 AND 10099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 10000 AND 10099");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 10000 AND 10099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 10000 AND 10099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 10000 AND 10099");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, DEFAULT_UA);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String bearerToken, String query) throws Exception {
        String target = query == null || query.isBlank() ? path : path + "?" + query;
        return request("GET", target, bearerToken, null, null);
    }

    private HttpResponse<String> post(String path, String bearerToken, String body, String userAgent) throws Exception {
        return request("POST", path, bearerToken, body, userAgent);
    }

    private HttpResponse<String> request(String method, String path, String bearerToken, String body,
            String userAgent) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", userAgent == null ? DEFAULT_UA : userAgent);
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
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private record Session(String accessToken, String refreshToken) {
    }
}