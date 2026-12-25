package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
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
 * 权限、登录日志与操作日志真实 HTTP 集成测试（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 与 Redis 后设置 {@code OA_RUN_MYSQL_IT=true} 以及数据库/Redis/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=PermissionHttpIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。每个测试前重建 9500 段临时 RBAC 数据，测试后清理
 * 临时数据与 Redis 令牌键，不修改 V2/V3 表结构与种子数据。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class PermissionHttpIT {

    private static final long DEPT_ID = 9500L;
    private static final long ROLE_ADMIN_ID = 9500L;
    private static final long ROLE_BASIC_ID = 9501L;
    private static final long ROLE_DISABLED_ID = 9502L;
    private static final long USER_ADMIN_ID = 9500L;
    private static final long USER_BASIC_ID = 9501L;
    private static final long USER_DISABLED_ID = 9502L;
    private static final String DEFAULT_UA = "OA-Permission-IT/1.0";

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
        rawPassword = "ItLog#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    void publicHealthAndUnauthenticatedRequestsReturnUnifiedResponses() throws Exception {
        HttpResponse<String> health = request("GET", "/api/v1/health", null, null, null);
        assertThat(health.statusCode()).isEqualTo(200);
        assertThat(json(health).path("code").asInt()).isZero();

        HttpResponse<String> baseline = request("GET", "/api/v1/baseline", null, null, null);
        assertThat(baseline.statusCode()).isEqualTo(401);
        assertThat(json(baseline).path("code").asInt()).isEqualTo(40100);
        assertThat(json(baseline).path("message").asString()).isEqualTo("未登录或登录已过期");

        HttpResponse<String> logout = request("POST", "/api/v1/auth/logout", null,
                "{\"refreshToken\":\"not-used\"}", null);
        assertThat(logout.statusCode()).isEqualTo(401);
        assertThat(json(logout).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    void loginFailuresAreRecordedWithUserWhenKnownAndGenericMessage() throws Exception {
        String agent = "OA-IT-Fail/1.0";
        HttpResponse<String> wrongPassword = request("POST", "/api/v1/auth/login", null,
                loginBody("it_log_admin", "wrong-password"), agent);
        assertThat(wrongPassword.statusCode()).isEqualTo(401);
        assertThat(json(wrongPassword).path("code").asInt()).isEqualTo(40100);
        assertThat(json(wrongPassword).path("message").asString()).isEqualTo("用户名或密码错误");

        HttpResponse<String> unknown = request("POST", "/api/v1/auth/login", null,
                loginBody("it_log_unknown", "any-password"), agent);
        assertThat(unknown.statusCode()).isEqualTo(401);
        assertThat(json(unknown).path("message").asString()).isEqualTo("用户名或密码错误");

        HttpResponse<String> disabled = request("POST", "/api/v1/auth/login", null,
                loginBody("it_log_disabled", rawPassword), agent);
        assertThat(disabled.statusCode()).isEqualTo(401);
        assertThat(json(disabled).path("message").asString()).isEqualTo("用户名或密码错误");

        List<Map<String, Object>> wrongRows = jdbc.queryForList(
                "SELECT user_id, username, status, ip, user_agent, message FROM sys_login_log "
                        + "WHERE username = 'it_log_admin' ORDER BY id DESC");
        assertThat(wrongRows).hasSize(1);
        Map<String, Object> wrong = wrongRows.getFirst();
        assertThat(((Number) wrong.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(wrong.get("status")).isEqualTo(0);
        assertThat(wrong.get("ip")).isEqualTo("127.0.0.1");
        assertThat(wrong.get("user_agent")).isEqualTo(agent);
        assertThat(wrong.get("message")).isEqualTo("用户名或密码错误");

        Map<String, Object> unknownRow = jdbc.queryForMap(
                "SELECT user_id, username, status, message FROM sys_login_log WHERE username = 'it_log_unknown'");
        assertThat(unknownRow.get("user_id")).isNull();
        assertThat(unknownRow.get("status")).isEqualTo(0);
        assertThat(unknownRow.get("message")).isEqualTo("用户名或密码错误");

        Map<String, Object> disabledRow = jdbc.queryForMap(
                "SELECT user_id, username, status, message FROM sys_login_log WHERE username = 'it_log_disabled'");
        assertThat(((Number) disabledRow.get("user_id")).longValue()).isEqualTo(USER_DISABLED_ID);
        assertThat(disabledRow.get("status")).isEqualTo(0);
        assertThat(disabledRow.get("message")).isEqualTo("账号已停用或不可用");

        assertThat(jdbc.queryForObject(
                "SELECT last_login_at FROM sys_user WHERE id = ?", Object.class, USER_ADMIN_ID)).isNull();
    }

    @Test
    void successfulLoginWritesLoginLogAndUpdatesLastLogin() throws Exception {
        String agent = "OA-IT-Login/2.0";
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null,
                loginBody("it_log_admin", rawPassword), agent);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json(response);
        assertThat(body.path("code").asInt()).isZero();
        assertThat(body.path("data").path("tokenType").asString()).isEqualTo("Bearer");
        assertThat(body.path("data").path("accessToken").asString()).isNotBlank();
        assertThat(body.path("data").path("refreshToken").asString()).isNotBlank();
        assertThat(body.path("data").path("user").path("username").asString()).isEqualTo("it_log_admin");

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT user_id, username, status, ip, user_agent, message FROM sys_login_log "
                        + "WHERE username = 'it_log_admin' ORDER BY id DESC LIMIT 1");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(row.get("status")).isEqualTo(1);
        assertThat(row.get("ip")).isEqualTo("127.0.0.1");
        assertThat(row.get("user_agent")).isEqualTo(agent);
        assertThat(row.get("message")).isEqualTo("登录成功");

        Map<String, Object> userRow = jdbc.queryForMap(
                "SELECT last_login_at, last_login_ip FROM sys_user WHERE id = ?", USER_ADMIN_ID);
        assertThat(userRow.get("last_login_at")).isNotNull();
        assertThat(userRow.get("last_login_ip")).isEqualTo("127.0.0.1");
    }

    @Test
    void currentUserAndDynamicMenusReflectEnabledRolesMenusAndPermissions() throws Exception {
        Session session = login("it_log_admin");

        HttpResponse<String> me = request("GET", "/api/v1/auth/me", session.accessToken(), null, null);
        assertThat(me.statusCode()).isEqualTo(200);
        JsonNode meData = json(me).path("data");
        assertThat(values(meData.path("user").path("roles"))).containsExactly("IT_LOG_ADMIN");
        assertThat(values(meData.path("permissions")))
                .contains("log:test:view", "system:menu:list", "system:log:list", "hidden:view")
                .doesNotContain("disabled:view");

        HttpResponse<String> menus = request("GET", "/api/v1/auth/menus", session.accessToken(), null, null);
        assertThat(menus.statusCode()).isEqualTo(200);
        JsonNode roots = json(menus).path("data");
        assertThat(roots.size()).isEqualTo(1);
        assertThat(roots.get(0).path("name").asString()).isEqualTo("日志测试目录");
        JsonNode children = roots.get(0).path("children");
        assertThat(children.size()).isEqualTo(1);
        assertThat(children.get(0).path("path").asString()).isEqualTo("/log-test/page");
        assertThat(menus.body()).doesNotContain("隐藏测试页", "停用测试页", "disabled:view");
    }

    @Test
    void missingButtonPermissionReturns403AndDoesNotCreateOperationLog() throws Exception {
        Session session = login("it_log_basic");

        HttpResponse<String> menus = request("GET", "/api/v1/system/menus", session.accessToken(), null, null);
        assertThat(menus.statusCode()).isEqualTo(403);
        assertThat(json(menus).path("code").asInt()).isEqualTo(40300);
        assertThat(json(menus).path("message").asString()).isEqualTo("无权访问该资源");

        HttpResponse<String> loginLogs = request("GET", "/api/v1/system/login-logs",
                session.accessToken(), null, null);
        assertThat(loginLogs.statusCode()).isEqualTo(403);
        assertThat(json(loginLogs).path("code").asInt()).isEqualTo(40300);

        HttpResponse<String> operLogs = request("GET", "/api/v1/system/oper-logs",
                session.accessToken(), null, null);
        assertThat(operLogs.statusCode()).isEqualTo(403);
        assertThat(json(operLogs).path("code").asInt()).isEqualTo(40300);

        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id = ?", Integer.class, USER_BASIC_ID)).isZero();
    }

    @Test
    void authorizedMenuRequestWritesOperationLogWithMetadata() throws Exception {
        String agent = "OA-IT-Menu/1.0";
        Session session = login("it_log_admin", agent);

        HttpResponse<String> menus = request("GET", "/api/v1/system/menus",
                session.accessToken(), null, agent);
        assertThat(menus.statusCode()).isEqualTo(200);
        assertThat(json(menus).path("code").asInt()).isZero();
        assertThat(json(menus).path("data").size()).isGreaterThanOrEqualTo(1);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT user_id, username, module, operation, oper_type, request_method, request_uri, "
                        + "java_method, request_params, status, error_msg, cost_ms, ip, user_agent, oper_at "
                        + "FROM sys_oper_log WHERE username = 'it_log_admin' AND oper_type = 'QUERY' "
                        + "ORDER BY id DESC LIMIT 1");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(row.get("module")).isEqualTo("系统菜单");
        assertThat(row.get("operation")).isEqualTo("查询全部启用菜单树");
        assertThat(row.get("request_method")).isEqualTo("GET");
        assertThat(row.get("request_uri")).isEqualTo("/api/v1/system/menus");
        assertThat((String) row.get("java_method")).contains("SystemMenuController#listMenus");
        assertThat(row.get("request_params")).isNull();
        assertThat(row.get("status")).isEqualTo(1);
        assertThat(row.get("error_msg")).isNull();
        assertThat(((Number) row.get("cost_ms")).longValue()).isGreaterThanOrEqualTo(0L);
        assertThat(row.get("ip")).isEqualTo("127.0.0.1");
        assertThat(row.get("user_agent")).isEqualTo(agent);
        assertThat(row.get("oper_at")).isNotNull();
    }

    @Test
    void refreshSuccessAndFailureAreOperationLoggedWithMaskedToken() throws Exception {
        Session first = login("it_log_admin");
        HttpResponse<String> refreshed = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + first.refreshToken() + "\"}", null);
        assertThat(refreshed.statusCode()).isEqualTo(200);
        JsonNode refreshedData = json(refreshed).path("data");
        assertThat(refreshedData.path("refreshToken").asString()).isNotBlank()
                .isNotEqualTo(first.refreshToken());

        Map<String, Object> successRow = jdbc.queryForMap(
                "SELECT user_id, username, module, operation, request_params, status, error_msg "
                        + "FROM sys_oper_log WHERE oper_type = 'REFRESH' ORDER BY id DESC LIMIT 1");
        assertThat(((Number) successRow.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(successRow.get("username")).isEqualTo("it_log_admin");
        assertThat(successRow.get("module")).isEqualTo("认证管理");
        assertThat(successRow.get("operation")).isEqualTo("刷新令牌");
        assertThat((String) successRow.get("request_params")).contains("\"refreshToken\":\"***\"")
                .doesNotContain(first.refreshToken());
        assertThat(successRow.get("status")).isEqualTo(1);
        assertThat(successRow.get("error_msg")).isNull();

        String invalidToken = "raw-invalid-refresh-token-xyz";
        HttpResponse<String> invalid = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + invalidToken + "\"}", null);
        assertThat(invalid.statusCode()).isEqualTo(401);
        assertThat(json(invalid).path("message").asString()).isEqualTo("登录状态已失效，请重新登录");

        Map<String, Object> failureRow = jdbc.queryForMap(
                "SELECT user_id, username, module, operation, request_params, status, error_msg "
                        + "FROM sys_oper_log WHERE oper_type = 'REFRESH' ORDER BY id DESC LIMIT 1");
        assertThat(failureRow.get("user_id")).isNull();
        assertThat(failureRow.get("username")).isNull();
        assertThat(failureRow.get("status")).isEqualTo(0);
        assertThat(failureRow.get("error_msg")).isEqualTo("登录状态已失效，请重新登录");
        assertThat((String) failureRow.get("request_params")).contains("\"refreshToken\":\"***\"")
                .doesNotContain(invalidToken);
    }

    @Test
    void logoutWritesOperationLogMasksTokenAndRevokesSession() throws Exception {
        Session session = login("it_log_admin");

        HttpResponse<String> logout = request("POST", "/api/v1/auth/logout", session.accessToken(),
                "{\"refreshToken\":\"" + session.refreshToken() + "\"}", null);
        assertThat(logout.statusCode()).isEqualTo(200);
        assertThat(json(logout).path("code").asInt()).isZero();
        assertThat(json(logout).path("message").asString()).isEqualTo("已退出登录");

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT user_id, username, module, operation, oper_type, request_method, request_uri, "
                        + "request_params, status, error_msg FROM sys_oper_log "
                        + "WHERE oper_type = 'LOGOUT' ORDER BY id DESC LIMIT 1");
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(USER_ADMIN_ID);
        assertThat(row.get("username")).isEqualTo("it_log_admin");
        assertThat(row.get("module")).isEqualTo("认证管理");
        assertThat(row.get("operation")).isEqualTo("退出登录");
        assertThat(row.get("request_method")).isEqualTo("POST");
        assertThat(row.get("request_uri")).isEqualTo("/api/v1/auth/logout");
        assertThat(row.get("status")).isEqualTo(1);
        assertThat(row.get("error_msg")).isNull();
        assertThat((String) row.get("request_params")).contains("\"refreshToken\":\"***\"")
                .doesNotContain(session.refreshToken());

        HttpResponse<String> meAfterLogout = request("GET", "/api/v1/auth/me",
                session.accessToken(), null, null);
        assertThat(meAfterLogout.statusCode()).isEqualTo(401);
        assertThat(json(meAfterLogout).path("code").asInt()).isEqualTo(40100);

        HttpResponse<String> refreshAfterLogout = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + session.refreshToken() + "\"}", null);
        assertThat(refreshAfterLogout.statusCode()).isEqualTo(401);
    }

    @Test
    void logQueryApisRequirePermissionAndSupportFiltersAndValidation() throws Exception {
        Session admin = login("it_log_admin");
        request("POST", "/api/v1/auth/login", null, loginBody("it_log_admin", "wrong-password"), null);
        request("GET", "/api/v1/system/menus", admin.accessToken(), null, null);
        request("POST", "/api/v1/auth/refresh", null, "{\"refreshToken\":\"bad-token\"}", null);

        HttpResponse<String> failedLogins = request("GET",
                "/api/v1/system/login-logs?username=it_log_admin&status=0&page=1&size=10",
                admin.accessToken(), null, null);
        assertThat(failedLogins.statusCode()).isEqualTo(200);
        JsonNode loginData = json(failedLogins).path("data");
        assertThat(loginData.path("page").asLong()).isEqualTo(1L);
        assertThat(loginData.path("size").asLong()).isEqualTo(10L);
        assertThat(loginData.path("total").asLong()).isGreaterThanOrEqualTo(1L);
        JsonNode records = loginData.path("records");
        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("username").asString()).isEqualTo("it_log_admin");
        assertThat(records.get(0).path("status").asInt()).isZero();
        assertThat(records.get(0).has("password")).isFalse();
        assertThat(failedLogins.body()).doesNotContain("wrong-password");

        HttpResponse<String> operLogs = request("GET",
                "/api/v1/system/oper-logs?operType=refresh&status=0&page=1&size=5",
                admin.accessToken(), null, null);
        assertThat(operLogs.statusCode()).isEqualTo(200);
        JsonNode operData = json(operLogs).path("data");
        assertThat(operData.path("size").asLong()).isEqualTo(5L);
        assertThat(operData.path("total").asLong()).isGreaterThanOrEqualTo(1L);
        JsonNode operRecords = operData.path("records");
        assertThat(operRecords.get(0).path("operType").asString()).isEqualTo("REFRESH");
        assertThat(operRecords.get(0).path("status").asInt()).isZero();
        assertThat(operRecords.get(0).path("errorMsg").asString()).isEqualTo("登录状态已失效，请重新登录");
        assertThat(operRecords.get(0).path("requestParams").asString()).contains("\"refreshToken\":\"***\"")
                .doesNotContain("bad-token");

        HttpResponse<String> menuLogs = request("GET",
                "/api/v1/system/oper-logs?username=it_log_admin&operType=QUERY&status=1",
                admin.accessToken(), null, null);
        assertThat(menuLogs.statusCode()).isEqualTo(200);
        JsonNode menuRecords = json(menuLogs).path("data").path("records");
        assertThat(menuRecords.size()).isEqualTo(1);
        assertThat(menuRecords.get(0).path("module").asString()).isEqualTo("系统菜单");

        HttpResponse<String> invalidRange = request("GET",
                "/api/v1/system/login-logs?startDate=2026-12-24&endDate=2026-12-23",
                admin.accessToken(), null, null);
        assertThat(invalidRange.statusCode()).isEqualTo(400);
        assertThat(json(invalidRange).path("code").asInt()).isEqualTo(40000);
        assertThat(json(invalidRange).path("message").asString()).isEqualTo("开始日期不能晚于结束日期");

        HttpResponse<String> invalidStatus = request("GET",
                "/api/v1/system/login-logs?status=2", admin.accessToken(), null, null);
        assertThat(invalidStatus.statusCode()).isEqualTo(400);
        assertThat(json(invalidStatus).path("code").asInt()).isEqualTo(40001);

        HttpResponse<String> tooLarge = request("GET",
                "/api/v1/system/oper-logs?size=101", admin.accessToken(), null, null);
        assertThat(tooLarge.statusCode()).isEqualTo(400);
        assertThat(json(tooLarge).path("code").asInt()).isEqualTo(40001);
    }

    @Test
    void revokingButtonPermissionTakesEffectImmediatelyForSameAccessToken() throws Exception {
        Session admin = login("it_log_admin");
        assertThat(request("GET", "/api/v1/system/menus", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);
        assertThat(request("GET", "/api/v1/system/login-logs", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);

        jdbc.update("DELETE FROM sys_role_menu WHERE role_id = ? AND menu_id = ?", ROLE_ADMIN_ID, 9502L);
        HttpResponse<String> menusDenied = request("GET", "/api/v1/system/menus",
                admin.accessToken(), null, null);
        assertThat(menusDenied.statusCode()).isEqualTo(403);
        assertThat(json(menusDenied).path("code").asInt()).isEqualTo(40300);

        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, 9502L);
        assertThat(request("GET", "/api/v1/system/menus", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);

        jdbc.update("DELETE FROM sys_role_menu WHERE role_id = ? AND menu_id = ?", ROLE_ADMIN_ID, 9503L);
        HttpResponse<String> logsDenied = request("GET", "/api/v1/system/login-logs",
                admin.accessToken(), null, null);
        assertThat(logsDenied.statusCode()).isEqualTo(403);
        assertThat(json(logsDenied).path("code").asInt()).isEqualTo(40300);

        jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_ADMIN_ID, 9503L);
        assertThat(request("GET", "/api/v1/system/login-logs", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);
    }

    @Test
    void refreshTokenIsSingleUseAndDisabledUserLosesExistingTokensImmediately() throws Exception {
        Session first = login("it_log_admin");
        HttpResponse<String> rotated = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + first.refreshToken() + "\"}", null);
        assertThat(rotated.statusCode()).isEqualTo(200);
        JsonNode rotatedData = json(rotated).path("data");
        String rotatedAccess = rotatedData.path("accessToken").asString();
        String rotatedRefresh = rotatedData.path("refreshToken").asString();
        assertThat(rotatedAccess).isNotBlank().isNotEqualTo(first.accessToken());
        assertThat(rotatedRefresh).isNotBlank().isNotEqualTo(first.refreshToken());

        HttpResponse<String> replay = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + first.refreshToken() + "\"}", null);
        assertThat(replay.statusCode()).isEqualTo(401);
        assertThat(json(replay).path("code").asInt()).isEqualTo(40100);

        jdbc.update("UPDATE sys_user SET status = 0 WHERE id = ?", USER_ADMIN_ID);

        HttpResponse<String> accessAfterDisable = request("GET", "/api/v1/auth/me",
                rotatedAccess, null, null);
        assertThat(accessAfterDisable.statusCode()).isEqualTo(401);
        assertThat(json(accessAfterDisable).path("code").asInt()).isEqualTo(40100);

        HttpResponse<String> refreshAfterDisable = request("POST", "/api/v1/auth/refresh", null,
                "{\"refreshToken\":\"" + rotatedRefresh + "\"}", null);
        assertThat(refreshAfterDisable.statusCode()).isEqualTo(401);
        assertThat(json(refreshAfterDisable).path("code").asInt()).isEqualTo(40100);
    }

    @Test
    void disablingRoleOrRemovingRoleLinkRevokesPermissionsImmediately() throws Exception {
        Session admin = login("it_log_admin");
        assertThat(request("GET", "/api/v1/system/menus", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);
        JsonNode meBefore = json(request("GET", "/api/v1/auth/me", admin.accessToken(), null, null))
                .path("data");
        assertThat(values(meBefore.path("user").path("roles"))).containsExactly("IT_LOG_ADMIN");
        assertThat(values(meBefore.path("permissions"))).contains("system:menu:list", "system:log:list");

        jdbc.update("UPDATE sys_role SET status = 0 WHERE id = ?", ROLE_ADMIN_ID);

        HttpResponse<String> deniedByDisabledRole = request("GET", "/api/v1/system/menus",
                admin.accessToken(), null, null);
        assertThat(deniedByDisabledRole.statusCode()).isEqualTo(403);
        assertThat(json(deniedByDisabledRole).path("code").asInt()).isEqualTo(40300);
        JsonNode meAfterDisable = json(request("GET", "/api/v1/auth/me", admin.accessToken(), null, null))
                .path("data");
        assertThat(values(meAfterDisable.path("user").path("roles"))).isEmpty();
        assertThat(values(meAfterDisable.path("permissions"))).isEmpty();

        jdbc.update("UPDATE sys_role SET status = 1 WHERE id = ?", ROLE_ADMIN_ID);
        assertThat(request("GET", "/api/v1/system/menus", admin.accessToken(), null, null).statusCode())
                .isEqualTo(200);

        jdbc.update("DELETE FROM sys_user_role WHERE user_id = ? AND role_id = ?",
                USER_ADMIN_ID, ROLE_ADMIN_ID);

        HttpResponse<String> deniedByUnlinkedRole = request("GET", "/api/v1/system/menus",
                admin.accessToken(), null, null);
        assertThat(deniedByUnlinkedRole.statusCode()).isEqualTo(403);
        assertThat(json(deniedByUnlinkedRole).path("code").asInt()).isEqualTo(40300);
        JsonNode meAfterUnlink = json(request("GET", "/api/v1/auth/me", admin.accessToken(), null, null))
                .path("data");
        assertThat(values(meAfterUnlink.path("user").path("roles"))).isEmpty();
        assertThat(values(meAfterUnlink.path("permissions"))).isEmpty();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', 'IT日志部门', 'IT_LOG_DEPT_9500', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT日志管理员', 'IT_LOG_ADMIN', 4, 0, 1, 0),
                (?, 'IT日志基础用户', 'IT_LOG_BASIC', 1, 0, 1, 0),
                (?, 'IT日志停用角色', 'IT_LOG_DISABLED', 1, 0, 0, 0)
                """, ROLE_ADMIN_ID, ROLE_BASIC_ID, ROLE_DISABLED_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_log_admin', ?, 'IT日志管理员', ?, 1, 0),
                (?, 'it_log_basic', ?, 'IT日志基础用户', ?, 1, 0),
                (?, 'it_log_disabled', ?, 'IT日志停用用户', ?, 0, 0)
                """, USER_ADMIN_ID, encodedPassword, DEPT_ID,
                USER_BASIC_ID, encodedPassword, DEPT_ID,
                USER_DISABLED_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission,
                                      sort_order, visible, status, deleted) VALUES
                (9500, 0,    '日志测试目录', 'M', '/log-test',       NULL,               NULL,            1, 1, 1, 0),
                (9501, 9500, '日志测试页',   'C', '/log-test/page',  'dashboard/index',  'log:test:view', 1, 1, 1, 0),
                (9502, 9501, '查询菜单权限', 'F', NULL,              NULL,               'system:menu:list', 1, 1, 1, 0),
                (9503, 9501, '查询日志权限', 'F', NULL,              NULL,               'system:log:list',  2, 1, 1, 0),
                (9504, 9500, '隐藏测试页',   'C', '/hidden',         'dashboard/index',  'hidden:view',   3, 0, 1, 0),
                (9505, 9500, '停用测试页',   'C', '/disabled',       'dashboard/index',  'disabled:view', 4, 1, 0, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?)
                """, USER_ADMIN_ID, ROLE_ADMIN_ID,
                USER_BASIC_ID, ROLE_BASIC_ID,
                USER_DISABLED_ID, ROLE_DISABLED_ID);

        jdbc.update("""
                INSERT INTO sys_role_menu (role_id, menu_id) VALUES
                (?, 9500), (?, 9501), (?, 9502), (?, 9503), (?, 9504), (?, 9505),
                (?, 9500), (?, 9501)
                """, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID, ROLE_ADMIN_ID,
                ROLE_BASIC_ID, ROLE_BASIC_ID);
    }

    private void cleanUp() {
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id >= 9500 OR username LIKE 'it_log_%'
                   OR user_agent LIKE 'OA-Permission-IT%' OR user_agent LIKE 'OA-IT-%'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id >= 9500 OR username LIKE 'it_log_%'
                   OR user_agent LIKE 'OA-Permission-IT%' OR user_agent LIKE 'OA-IT-%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 9500 AND 9599");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 9500 AND 9599");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 9500 AND 9599");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 9500 AND 9599");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 9500 AND 9599");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 9500 AND 9599");
        Set<String> keys = redis.keys("oa:auth:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private Session login(String username) throws Exception {
        return login(username, DEFAULT_UA);
    }

    private Session login(String username, String userAgent) throws Exception {
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null,
                loginBody(username, rawPassword), userAgent);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private String loginBody(String username, String password) {
        return "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
    }

    private HttpResponse<String> request(String method, String path, String bearerToken,
            String body, String userAgent) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15))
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

    private record Session(String accessToken, String refreshToken) {
    }
}