package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.flowable.common.engine.api.FlowableException;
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
 * 流程定义管理真实 HTTP 集成测试（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 与 Redis 后设置 {@code OA_RUN_MYSQL_IT=true} 以及数据库/Redis/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=WorkflowDefinitionHttpIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。每个测试前清理 9600 段临时 RBAC 数据与
 * {@code OA-WD-IT-} 前缀部署，测试后级联删除测试部署、运行实例、历史记录、操作日志与 Redis 令牌键。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class WorkflowDefinitionHttpIT {

    private static final long DEPT_ID = 9600L;
    private static final long ROLE_ADMIN_ID = 9600L;
    private static final long ROLE_BASIC_ID = 9601L;
    private static final long USER_ADMIN_ID = 9600L;
    private static final long USER_BASIC_ID = 9601L;
    private static final String DEFAULT_UA = "OA-WD-IT/1.0";
    private static final String AUDIT_UA = "OA-WD-IT-AUDIT/1.0";
    private static final String BASE_PATH = "/api/v1/workflow/definitions";
    private static final String PROCESS_KEY = "oaWfItLeaveFlow";
    private static final String DEPLOYMENT_PREFIX = "OA-WD-IT-";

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
        rawPassword = "WfIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void deployListAndVersionsReturnVersionedDefinitions() throws Exception {
        Session admin = login("it_wf_admin");

        HttpResponse<String> v1 = deploy(admin, DEPLOYMENT_PREFIX + "请假流程-v1", bpmnXml(PROCESS_KEY, "IT 请假流程"));
        assertThat(v1.statusCode()).isEqualTo(200);
        JsonNode v1Data = json(v1).path("data");
        String deploymentIdV1 = v1Data.path("deploymentId").asString();
        assertThat(deploymentIdV1).isNotBlank();
        assertThat(v1Data.path("deploymentName").asString()).isEqualTo(DEPLOYMENT_PREFIX + "请假流程-v1");
        assertThat(Instant.parse(v1Data.path("deploymentTime").asString())).isNotNull();
        assertThat(v1Data.path("definitions").size()).isEqualTo(1);
        JsonNode first = v1Data.path("definitions").get(0);
        assertThat(first.path("id").asString()).isNotBlank();
        assertThat(first.path("key").asString()).isEqualTo(PROCESS_KEY);
        assertThat(first.path("name").asString()).isEqualTo("IT 请假流程");
        assertThat(first.path("version").asInt()).isEqualTo(1);
        assertThat(first.path("deploymentId").asString()).isEqualTo(deploymentIdV1);
        assertThat(first.path("deploymentName").asString()).isEqualTo(DEPLOYMENT_PREFIX + "请假流程-v1");
        assertThat(first.path("resourceName").asString()).endsWith(".bpmn20.xml");
        assertThat(first.path("suspended").asBoolean()).isFalse();
        assertThat(Instant.parse(first.path("deploymentTime").asString())).isNotNull();

        HttpResponse<String> v2 = deploy(admin, DEPLOYMENT_PREFIX + "请假流程-v2", bpmnXml(PROCESS_KEY, "IT 请假流程"));
        assertThat(v2.statusCode()).isEqualTo(200);
        JsonNode v2First = json(v2).path("data").path("definitions").get(0);
        String deploymentIdV2 = json(v2).path("data").path("deploymentId").asString();
        assertThat(deploymentIdV2).isNotBlank().isNotEqualTo(deploymentIdV1);
        assertThat(v2First.path("version").asInt()).isEqualTo(2);
        String definitionIdV2 = v2First.path("id").asString();

        HttpResponse<String> page = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&page=1&size=10",
                admin.accessToken(), null, null);
        assertThat(page.statusCode()).isEqualTo(200);
        JsonNode pageData = json(page).path("data");
        assertThat(pageData.path("total").asLong()).isEqualTo(2L);
        assertThat(pageData.path("page").asLong()).isEqualTo(1L);
        assertThat(pageData.path("size").asLong()).isEqualTo(10L);
        JsonNode records = pageData.path("records");
        assertThat(records.size()).isEqualTo(2);
        assertThat(records.get(0).path("version").asInt()).isEqualTo(2);
        assertThat(records.get(0).path("id").asString()).isEqualTo(definitionIdV2);
        assertThat(records.get(0).path("deploymentName").asString()).isEqualTo(DEPLOYMENT_PREFIX + "请假流程-v2");
        assertThat(records.get(1).path("version").asInt()).isEqualTo(1);
        assertThat(records.get(1).path("deploymentName").asString()).isEqualTo(DEPLOYMENT_PREFIX + "请假流程-v1");

        HttpResponse<String> byName = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&name=" + encode("请假"),
                admin.accessToken(), null, null);
        assertThat(json(byName).path("data").path("total").asLong()).isEqualTo(2L);

        HttpResponse<String> byNameMiss = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&name=" + encode("不存在"),
                admin.accessToken(), null, null);
        assertThat(json(byNameMiss).path("data").path("total").asLong()).isZero();
        assertThat(json(byNameMiss).path("data").path("records").size()).isZero();

        HttpResponse<String> activeOnly = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&status=ACTIVE",
                admin.accessToken(), null, null);
        assertThat(json(activeOnly).path("data").path("total").asLong()).isEqualTo(2L);

        HttpResponse<String> suspendedOnly = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&status=suspended",
                admin.accessToken(), null, null);
        assertThat(json(suspendedOnly).path("data").path("total").asLong()).isZero();

        HttpResponse<String> versions = request("GET", BASE_PATH + "/" + PROCESS_KEY + "/versions",
                admin.accessToken(), null, null);
        assertThat(versions.statusCode()).isEqualTo(200);
        JsonNode versionData = json(versions).path("data");
        assertThat(versionData.size()).isEqualTo(2);
        assertThat(versionData.get(0).path("version").asInt()).isEqualTo(2);
        assertThat(versionData.get(1).path("version").asInt()).isEqualTo(1);
        assertThat(versionData.get(1).path("deploymentName").asString())
                .isEqualTo(DEPLOYMENT_PREFIX + "请假流程-v1");

        HttpResponse<String> secondPage = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&page=2&size=1",
                admin.accessToken(), null, null);
        JsonNode secondPageData = json(secondPage).path("data");
        assertThat(secondPageData.path("total").asLong()).isEqualTo(2L);
        assertThat(secondPageData.path("page").asLong()).isEqualTo(2L);
        assertThat(secondPageData.path("size").asLong()).isEqualTo(1L);
        assertThat(secondPageData.path("records").size()).isEqualTo(1);
        assertThat(secondPageData.path("records").get(0).path("version").asInt()).isEqualTo(1);
    }

    @Test
    void suspendAndActivateAreIdempotentAndControlNewInstances() throws Exception {
        Session admin = login("it_wf_admin");
        HttpResponse<String> deployed = deploy(admin, DEPLOYMENT_PREFIX + "启停流程", bpmnXml(PROCESS_KEY, "IT 启停流程"));
        assertThat(deployed.statusCode()).isEqualTo(200);
        String definitionId = json(deployed).path("data").path("definitions").get(0).path("id").asString();

        ProcessInstance firstInstance = runtimeService.startProcessInstanceByKey(PROCESS_KEY, "WF-IT-FIRST");
        Task firstTask = taskService.createTaskQuery().processInstanceId(firstInstance.getId()).singleResult();
        assertThat(firstTask).isNotNull();
        assertThat(firstTask.getName()).isEqualTo("部门审批");

        HttpResponse<String> suspended = request("POST", BASE_PATH + "/" + definitionId + "/suspend",
                admin.accessToken(), null, null);
        assertThat(suspended.statusCode()).isEqualTo(200);
        assertThat(json(suspended).path("code").asInt()).isZero();
        assertThat(json(suspended).path("data").path("id").asString()).isEqualTo(definitionId);
        assertThat(json(suspended).path("data").path("suspended").asBoolean()).isTrue();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionId(definitionId)
                .singleResult().isSuspended()).isTrue();

        HttpResponse<String> suspendedAgain = request("POST", BASE_PATH + "/" + definitionId + "/suspend",
                admin.accessToken(), null, null);
        assertThat(suspendedAgain.statusCode()).isEqualTo(200);
        assertThat(json(suspendedAgain).path("data").path("suspended").asBoolean()).isTrue();

        HttpResponse<String> suspendedList = request("GET",
                BASE_PATH + "?key=" + encode(PROCESS_KEY) + "&status=SUSPENDED",
                admin.accessToken(), null, null);
        assertThat(json(suspendedList).path("data").path("total").asLong()).isEqualTo(1L);
        assertThat(json(suspendedList).path("data").path("records").get(0).path("suspended").asBoolean()).isTrue();

        assertThrows(FlowableException.class, () -> runtimeService.startProcessInstanceByKey(PROCESS_KEY, "WF-IT-BLOCKED"));

        // 已有实例不受流程定义挂起影响，仍可继续完成任务
        Task existingTask = taskService.createTaskQuery().processInstanceId(firstInstance.getId()).singleResult();
        assertThat(existingTask).isNotNull();
        taskService.complete(existingTask.getId());
        assertThat(taskService.createTaskQuery().processInstanceId(firstInstance.getId()).count()).isZero();
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(firstInstance.getId()).count()).isZero();

        HttpResponse<String> activated = request("POST", BASE_PATH + "/" + definitionId + "/activate",
                admin.accessToken(), null, null);
        assertThat(activated.statusCode()).isEqualTo(200);
        assertThat(json(activated).path("data").path("suspended").asBoolean()).isFalse();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionId(definitionId)
                .singleResult().isSuspended()).isFalse();

        HttpResponse<String> activatedAgain = request("POST", BASE_PATH + "/" + definitionId + "/activate",
                admin.accessToken(), null, null);
        assertThat(activatedAgain.statusCode()).isEqualTo(200);
        assertThat(json(activatedAgain).path("data").path("suspended").asBoolean()).isFalse();

        ProcessInstance secondInstance = runtimeService.startProcessInstanceByKey(PROCESS_KEY, "WF-IT-SECOND");
        Task secondTask = taskService.createTaskQuery().processInstanceId(secondInstance.getId()).singleResult();
        assertThat(secondTask).isNotNull();
        taskService.complete(secondTask.getId());
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(secondInstance.getId()).count())
                .isZero();
    }

    @Test
    void invalidDeploymentsAreRejectedWithoutResidue() throws Exception {
        Session admin = login("it_wf_admin");

        HttpResponse<String> malformed = deploy(admin, DEPLOYMENT_PREFIX + "坏XML", "<definitions><broken>");
        assertThat(malformed.statusCode()).isEqualTo(400);
        assertThat(json(malformed).path("code").asInt()).isEqualTo(40000);
        assertThat(json(malformed).path("message").asString())
                .isEqualTo("BPMN 部署失败：流程定义 XML 不合法或无法解析");
        assertNoResidue();

        String dtdXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <!DOCTYPE definitions [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="oaWfItXxe" name="&xxe;" isExecutable="true">
                    <startEvent id="start"/>
                    <endEvent id="end"/>
                  </process>
                </definitions>
                """;
        HttpResponse<String> dtd = deploy(admin, DEPLOYMENT_PREFIX + "XXE", dtdXml);
        assertThat(dtd.statusCode()).isEqualTo(400);
        assertThat(json(dtd).path("code").asInt()).isEqualTo(40000);
        assertThat(json(dtd).path("message").asString())
                .isEqualTo("BPMN 部署失败：流程定义 XML 不合法或无法解析");
        assertNoResidue();

        String emptyDefinitions = """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             targetNamespace="http://oa.local/workflow/it"/>
                """;
        HttpResponse<String> noProcess = deploy(admin, DEPLOYMENT_PREFIX + "无流程定义", emptyDefinitions);
        assertThat(noProcess.statusCode()).isEqualTo(400);
        assertThat(json(noProcess).path("code").asInt()).isEqualTo(40000);
        // Flowable 8 在部署校验阶段即拒绝不含可执行流程定义的 BPMN，统一映射为不合法的 BPMN 提示
        assertThat(json(noProcess).path("message").asString())
                .isEqualTo("BPMN 部署失败：流程定义 XML 不合法或无法解析");
        assertNoResidue();

        String blankNameBody = jsonMapper.writeValueAsString(Map.of("name", "  ", "bpmnXml", bpmnXml(PROCESS_KEY, "x")));
        HttpResponse<String> blankName = request("POST", BASE_PATH + "/deploy", admin.accessToken(),
                blankNameBody, null);
        assertThat(blankName.statusCode()).isEqualTo(400);
        assertThat(json(blankName).path("code").asInt()).isEqualTo(40001);
        assertThat(json(blankName).path("message").asString()).contains("部署名称不能为空");

        String blankXmlBody = jsonMapper.writeValueAsString(Map.of("name", DEPLOYMENT_PREFIX + "空XML", "bpmnXml", " "));
        HttpResponse<String> blankXml = request("POST", BASE_PATH + "/deploy", admin.accessToken(),
                blankXmlBody, null);
        assertThat(blankXml.statusCode()).isEqualTo(400);
        assertThat(json(blankXml).path("code").asInt()).isEqualTo(40001);
        assertThat(json(blankXml).path("message").asString()).contains("BPMN 内容不能为空");

        assertNoResidue();
    }

    @Test
    void notFoundValidationAndUnauthenticatedRequestsUseUnifiedCodes() throws Exception {
        Session admin = login("it_wf_admin");

        HttpResponse<String> missingKey = request("GET", BASE_PATH + "/missingFlow/versions",
                admin.accessToken(), null, null);
        assertThat(missingKey.statusCode()).isEqualTo(404);
        assertThat(json(missingKey).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missingKey).path("message").asString()).isEqualTo("流程定义不存在: missingFlow");

        HttpResponse<String> missingSuspend = request("POST", BASE_PATH + "/missing-definition-id/suspend",
                admin.accessToken(), null, null);
        assertThat(missingSuspend.statusCode()).isEqualTo(404);
        assertThat(json(missingSuspend).path("code").asInt()).isEqualTo(40400);
        assertThat(json(missingSuspend).path("message").asString())
                .isEqualTo("流程定义不存在: missing-definition-id");

        HttpResponse<String> missingActivate = request("POST", BASE_PATH + "/missing-definition-id/activate",
                admin.accessToken(), null, null);
        assertThat(missingActivate.statusCode()).isEqualTo(404);
        assertThat(json(missingActivate).path("code").asInt()).isEqualTo(40400);

        HttpResponse<String> invalidStatus = request("GET", BASE_PATH + "?status=PAUSED",
                admin.accessToken(), null, null);
        assertThat(invalidStatus.statusCode()).isEqualTo(400);
        assertThat(json(invalidStatus).path("code").asInt()).isEqualTo(40000);
        assertThat(json(invalidStatus).path("message").asString())
                .isEqualTo("流程定义状态只能为 ACTIVE 或 SUSPENDED");

        HttpResponse<String> tooLarge = request("GET", BASE_PATH + "?size=101",
                admin.accessToken(), null, null);
        assertThat(tooLarge.statusCode()).isEqualTo(400);
        assertThat(json(tooLarge).path("code").asInt()).isEqualTo(40001);

        HttpResponse<String> invalidPage = request("GET", BASE_PATH + "?page=0",
                admin.accessToken(), null, null);
        assertThat(invalidPage.statusCode()).isEqualTo(400);
        assertThat(json(invalidPage).path("code").asInt()).isEqualTo(40001);

        HttpResponse<String> overlongKey = request("GET", BASE_PATH + "?key=" + "k".repeat(65),
                admin.accessToken(), null, null);
        assertThat(overlongKey.statusCode()).isEqualTo(400);
        assertThat(json(overlongKey).path("code").asInt()).isEqualTo(40001);

        HttpResponse<String> unauthList = request("GET", BASE_PATH, null, null, null);
        assertThat(unauthList.statusCode()).isEqualTo(401);
        assertThat(json(unauthList).path("code").asInt()).isEqualTo(40100);

        HttpResponse<String> unauthDeploy = request("POST", BASE_PATH + "/deploy", null,
                jsonMapper.writeValueAsString(Map.of("name", "x", "bpmnXml", bpmnXml(PROCESS_KEY, "x"))), null);
        assertThat(unauthDeploy.statusCode()).isEqualTo(401);
        assertThat(json(unauthDeploy).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    void buttonPermissionsAreEnforcedForAllDefinitionEndpoints() throws Exception {
        Session basic = login("it_wf_basic");

        HttpResponse<String> listDenied = request("GET", BASE_PATH, basic.accessToken(), null, null);
        assertThat(listDenied.statusCode()).isEqualTo(403);
        assertThat(json(listDenied).path("code").asInt()).isEqualTo(40300);
        assertThat(json(listDenied).path("message").asString()).isEqualTo("无权访问该资源");

        HttpResponse<String> versionsDenied = request("GET", BASE_PATH + "/" + PROCESS_KEY + "/versions",
                basic.accessToken(), null, null);
        assertThat(versionsDenied.statusCode()).isEqualTo(403);
        assertThat(json(versionsDenied).path("code").asInt()).isEqualTo(40300);

        HttpResponse<String> deployDenied = deploy(basic, DEPLOYMENT_PREFIX + "无权限部署", bpmnXml(PROCESS_KEY, "x"));
        assertThat(deployDenied.statusCode()).isEqualTo(403);
        assertThat(json(deployDenied).path("code").asInt()).isEqualTo(40300);

        HttpResponse<String> suspendDenied = request("POST", BASE_PATH + "/any-id/suspend",
                basic.accessToken(), null, null);
        assertThat(suspendDenied.statusCode()).isEqualTo(403);
        assertThat(json(suspendDenied).path("code").asInt()).isEqualTo(40300);

        HttpResponse<String> activateDenied = request("POST", BASE_PATH + "/any-id/activate",
                basic.accessToken(), null, null);
        assertThat(activateDenied.statusCode()).isEqualTo(403);
        assertThat(json(activateDenied).path("code").asInt()).isEqualTo(40300);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?",
                Integer.class, USER_BASIC_ID)).isZero();
        assertNoResidue();

        Session admin = login("it_wf_admin");
        assertThat(request("GET", BASE_PATH, admin.accessToken(), null, null).statusCode()).isEqualTo(200);
        HttpResponse<String> me = request("GET", "/api/v1/auth/me", admin.accessToken(), null, null);
        List<String> adminPermissions = values(json(me).path("data").path("permissions"));
        assertThat(adminPermissions).contains(
                "workflow:definition:list", "workflow:definition:deploy", "workflow:definition:update");
    }

    @Test
    void writeOperationsAreAuditedWithoutStoringBpmnBody() throws Exception {
        Session admin = login("it_wf_admin", AUDIT_UA);

        String processName = "审计流程-" + UUID.randomUUID();
        HttpResponse<String> deployed = deploy(admin, DEPLOYMENT_PREFIX + "审计部署",
                bpmnXml(PROCESS_KEY, processName), AUDIT_UA);
        assertThat(deployed.statusCode()).isEqualTo(200);
        String definitionId = json(deployed).path("data").path("definitions").get(0).path("id").asString();

        Map<String, Object> deployLog = jdbc.queryForMap("""
                SELECT user_id, username, module, operation, oper_type, request_method, request_uri,
                       java_method, request_params, status, error_msg, ip, user_agent, oper_at
                FROM sys_oper_log
                WHERE module = '流程定义' AND operation = '部署流程定义'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(((Number) deployLog.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(deployLog.get("username")).isEqualTo("it_wf_admin");
        assertThat(deployLog.get("module")).isEqualTo("流程定义");
        assertThat(deployLog.get("operation")).isEqualTo("部署流程定义");
        assertThat(deployLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(deployLog.get("request_method")).isEqualTo("POST");
        assertThat(deployLog.get("request_uri")).isEqualTo(BASE_PATH + "/deploy");
        assertThat((String) deployLog.get("java_method")).contains("WorkflowDefinitionController#deploy");
        assertThat(deployLog.get("request_params")).isNull();
        assertThat(deployLog.get("status")).isEqualTo(1);
        assertThat(deployLog.get("error_msg")).isNull();
        assertThat(deployLog.get("ip")).isEqualTo("127.0.0.1");
        assertThat(deployLog.get("user_agent")).isEqualTo(AUDIT_UA);
        assertThat(deployLog.get("oper_at")).isNotNull();

        HttpResponse<String> suspended = request("POST", BASE_PATH + "/" + definitionId + "/suspend",
                admin.accessToken(), null, AUDIT_UA);
        assertThat(suspended.statusCode()).isEqualTo(200);
        Map<String, Object> suspendLog = jdbc.queryForMap("""
                SELECT operation, oper_type, request_method, request_uri, request_params, status
                FROM sys_oper_log
                WHERE module = '流程定义' AND operation = '挂起流程定义'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(suspendLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(suspendLog.get("request_method")).isEqualTo("POST");
        assertThat(suspendLog.get("request_uri")).isEqualTo(BASE_PATH + "/" + definitionId + "/suspend");
        assertThat(String.valueOf(suspendLog.get("request_params"))).contains(definitionId);
        assertThat(suspendLog.get("status")).isEqualTo(1);

        HttpResponse<String> activated = request("POST", BASE_PATH + "/" + definitionId + "/activate",
                admin.accessToken(), null, AUDIT_UA);
        assertThat(activated.statusCode()).isEqualTo(200);
        Map<String, Object> activateLog = jdbc.queryForMap("""
                SELECT operation, oper_type, request_method, request_uri, status
                FROM sys_oper_log
                WHERE module = '流程定义' AND operation = '启用流程定义'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(activateLog.get("oper_type")).isEqualTo("UPDATE");
        assertThat(activateLog.get("request_uri")).isEqualTo(BASE_PATH + "/" + definitionId + "/activate");
        assertThat(activateLog.get("status")).isEqualTo(1);

        HttpResponse<String> failed = deploy(admin, DEPLOYMENT_PREFIX + "审计失败部署", "<broken", AUDIT_UA);
        assertThat(failed.statusCode()).isEqualTo(400);
        Map<String, Object> failedLog = jdbc.queryForMap("""
                SELECT operation, oper_type, request_params, status, error_msg
                FROM sys_oper_log
                WHERE module = '流程定义' AND operation = '部署流程定义'
                ORDER BY id DESC LIMIT 1
                """);
        assertThat(failedLog.get("oper_type")).isEqualTo("CREATE");
        assertThat(failedLog.get("request_params")).isNull();
        assertThat(failedLog.get("status")).isEqualTo(0);
        assertThat(failedLog.get("error_msg")).isEqualTo("BPMN 部署失败：流程定义 XML 不合法或无法解析");

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE request_params LIKE '%bpmnXml%'", Integer.class)).isZero();
    }

    @Test
    void openApiDocumentListsWorkflowDefinitionEndpoints() throws Exception {
        HttpResponse<String> docs = request("GET", "/v3/api-docs", null, null, null);
        assertThat(docs.statusCode()).isEqualTo(200);
        JsonNode body = json(docs);
        assertThat(body.path("info").path("version").asString()).isEqualTo("v0.18.0");
        JsonNode paths = body.path("paths");
        assertThat(paths.has(BASE_PATH)).isTrue();
        assertThat(paths.has(BASE_PATH + "/deploy")).isTrue();
        assertThat(paths.has(BASE_PATH + "/{key}/versions")).isTrue();
        assertThat(paths.has(BASE_PATH + "/{definitionId}/suspend")).isTrue();
        assertThat(paths.has(BASE_PATH + "/{definitionId}/activate")).isTrue();
    }

    private void assertNoResidue() {
        assertThat(repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").count()).isZero();
        assertThat(repositoryService.createProcessDefinitionQuery().processDefinitionKey(PROCESS_KEY).count()).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_RE_PROCDEF WHERE KEY_ = ?", Integer.class, PROCESS_KEY)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM ACT_GE_BYTEARRAY WHERE DEPLOYMENT_ID_ IS NOT NULL", Integer.class)).isZero();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT流程部门', 'IT_WF_DEPT_9600', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT流程管理员', 'IT_WF_ADMIN', 4, 0, 1, 0),
                (?, 'IT流程基础用户', 'IT_WF_BASIC', 1, 0, 1, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_wf_admin', ?, 'IT流程管理员', ?, 1, 0),
                (?, 'it_wf_basic', ?, 'IT流程基础用户', ?, 1, 0)
                """, USER_ADMIN_ID, encodedPassword, DEPT_ID,
                USER_BASIC_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (9600, 0,    '流程测试目录', 'M', '/workflow-test',              NULL,                     NULL,                        1, 1, 1, 0),
                (9601, 9600, '流程定义页',   'C', '/workflow-test/definitions',  'workflow/definition/index', 'workflow:definition:view', 1, 1, 1, 0),
                (9602, 9601, '查询流程定义', 'F', NULL,                           NULL,                     'workflow:definition:list',   1, 1, 1, 0),
                (9603, 9601, '部署流程定义', 'F', NULL,                           NULL,                     'workflow:definition:deploy', 2, 1, 1, 0),
                (9604, 9601, '启停流程定义', 'F', NULL,                           NULL,                     'workflow:definition:update', 3, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?), (?, ?)
                """, USER_ADMIN_ID, ROLE_ADMIN_ID, USER_BASIC_ID, ROLE_BASIC_ID);

        jdbc.update("""
                INSERT INTO sys_role_menu (role_id, menu_id) VALUES
                (?, 9600), (?, 9601), (?, 9602), (?, 9603), (?, 9604),
                (?, 9600), (?, 9601)
                """, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID,
                ROLE_BASIC_ID, ROLE_BASIC_ID);
    }

    private void cleanUp() {
        for (Deployment deployment : repositoryService.createDeploymentQuery()
                .deploymentNameLike(DEPLOYMENT_PREFIX + "%").list()) {
            repositoryService.deleteDeployment(deployment.getId(), true);
        }
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 9600 AND 9699 OR username LIKE 'it_wf_%' OR user_agent LIKE 'OA-WD-IT%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 9600 AND 9699 OR username LIKE 'it_wf_%' OR user_agent LIKE 'OA-WD-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9600 AND 9699");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9600 AND 9699");
        Set<String> keys = redis.keys("oa:auth:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private Session login(String username) throws Exception {
        return login(username, DEFAULT_UA);
    }

    private Session login(String username, String userAgent) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, userAgent);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> deploy(Session session, String name, String xml) throws Exception {
        return deploy(session, name, xml, DEFAULT_UA);
    }

    private HttpResponse<String> deploy(Session session, String name, String xml, String userAgent) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("name", name, "bpmnXml", xml));
        return request("POST", BASE_PATH + "/deploy", session.accessToken(), body, userAgent);
    }

    private HttpResponse<String> request(String method, String path, String bearerToken,
            String body, String userAgent) throws Exception {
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

    private List<String> values(JsonNode array) {
        assertThat(array.isArray()).isTrue();
        List<String> values = new java.util.ArrayList<>();
        for (JsonNode item : array) {
            values.add(item.asString());
        }
        return values;
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String bpmnXml(String processKey, String processName) {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/workflow/it">
                  <process id="%s" name="%s" isExecutable="true">
                    <startEvent id="start" name="开始"/>
                    <sequenceFlow id="flowStart" sourceRef="start" targetRef="approveTask"/>
                    <userTask id="approveTask" name="部门审批" flowable:assignee="it_wf_approver"/>
                    <sequenceFlow id="flowEnd" sourceRef="approveTask" targetRef="end"/>
                    <endEvent id="end" name="结束"/>
                  </process>
                </definitions>
                """.formatted(processKey, processName);
    }

    private record Session(String accessToken, String refreshToken) {
    }
}