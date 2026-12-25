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
 * 公告通知真实 HTTP 集成测试（Task7.1，默认不随单元测试执行）。
 *
 * <p>覆盖：草稿创建/编辑/发布/下架/删除生命周期；草稿对普通读者隐藏；发布人自动已读与按用户幂等已读/一键已读；
 * 列表置顶与筛选分页；接收人统计（启用用户口径、停用用户排除、已读率两位小数）与已读/未读明细筛选；
 * 权限 401/403、状态冲突 409、参数校验 400、404；操作日志成功/失败记录；OpenAPI v0.19.0 与 Flyway V9 表结构。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class AnnouncementHttpIT {

    private static final long DEPT_ID = 19000L;
    private static final long ROLE_MANAGER_ID = 19000L;
    private static final long ROLE_READER_ID = 19001L;
    private static final long USER_MANAGER_ID = 19000L;
    private static final long USER_READER_ID = 19001L;
    private static final long USER_COLLEAGUE_ID = 19002L;
    private static final long USER_NOPERM_ID = 19003L;
    private static final long USER_DISABLED_ID = 19004L;
    private static final String BASE = "/api/v1/announcements";
    private static final String MANAGER_UA = "OA-ANNOUNCE-IT/1.0";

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
        rawPassword = "AnnIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void draftLifecyclePublishReadStatsWithdrawAndDelete() throws Exception {
        Session manager = login("it_ann_manager");
        Session reader = login("it_ann_reader");
        Session colleague = login("it_ann_colleague");

        JsonNode me = data(request("GET", "/api/v1/auth/me", manager.accessToken(), null, MANAGER_UA));
        assertThat(values(me.path("permissions"))).containsExactlyInAnyOrder(
                "collaboration:announcement:list", "collaboration:announcement:manage",
                "collaboration:announcement:create", "collaboration:announcement:update",
                "collaboration:announcement:publish", "collaboration:announcement:delete",
                "collaboration:announcement:stats");
        JsonNode menus = data(request("GET", "/api/v1/auth/menus", manager.accessToken(), null, MANAGER_UA));
        JsonNode announcementMenu = findMenu(menus, "/announcements");
        assertThat(announcementMenu.path("name").asString()).isEqualTo("公告通知");
        assertThat(announcementMenu.path("component").asString()).isEqualTo("announcements/index");
        assertThat(announcementMenu.path("icon").asString()).isEqualTo("Megaphone");

        JsonNode readerMe = data(request("GET", "/api/v1/auth/me", reader.accessToken(), null, MANAGER_UA));
        assertThat(values(readerMe.path("permissions")))
                .containsExactly("collaboration:announcement:list");

        // 创建草稿：字段清洗、编号生成、发布人快照
        HttpResponse<String> createdResponse = create(manager, "  关于元旦放假安排的通知  ", "policy",
                "important", true, "  放假三天  ", "  请提前安排值班。\n注意安全。  ");
        assertThat(createdResponse.statusCode()).isEqualTo(200);
        JsonNode created = data(createdResponse);
        long noticeId = created.path("id").asLong();
        assertThat(noticeId).isPositive();
        assertThat(created.path("noticeNo").asString()).matches("^AN-\\d{8}-[0-9A-F]{8}$");
        assertThat(created.path("title").asString()).isEqualTo("关于元旦放假安排的通知");
        assertThat(created.path("category").asString()).isEqualTo("POLICY");
        assertThat(created.path("priority").asString()).isEqualTo("IMPORTANT");
        assertThat(created.path("pinned").asBoolean()).isTrue();
        assertThat(created.path("summary").asString()).isEqualTo("放假三天");
        assertThat(created.path("content").asString()).isEqualTo("请提前安排值班。\n注意安全。");
        assertThat(created.path("status").asString()).isEqualTo("DRAFT");
        assertThat(created.path("publisherId").asLong()).isEqualTo(USER_MANAGER_ID);
        assertThat(created.path("publisherName").asString()).isEqualTo("发布管理员");
        assertThat(created.path("publishedAt").isNull()).isTrue();
        assertThat(created.path("read").asBoolean()).isFalse();

        // 草稿对普通读者不可见；管理端可见并带统计
        assertThat(data(get(BASE, reader.accessToken())).path("total").asLong()).isZero();
        HttpResponse<String> readerDraftDetail = get(BASE + "/" + noticeId, reader.accessToken());
        assertThat(readerDraftDetail.statusCode()).isEqualTo(404);
        assertThat(json(readerDraftDetail).path("code").asInt()).isEqualTo(40400);
        assertThat(data(get(BASE + "/manage", manager.accessToken())).path("total").asLong()).isEqualTo(1);
        JsonNode manageDraft = data(get(BASE + "/manage", manager.accessToken())).path("records").get(0);
        assertThat(manageDraft.path("status").asString()).isEqualTo("DRAFT");
        assertThat(manageDraft.path("totalRecipients").asLong()).isEqualTo(4);
        assertThat(manageDraft.path("readCount").asLong()).isZero();
        assertThat(manageDraft.path("unreadCount").asLong()).isEqualTo(4);
        assertThat(manageDraft.path("readRate").asDouble()).isZero();
        assertThat(data(get(BASE + "/" + noticeId, manager.accessToken())).path("status").asString())
                .isEqualTo("DRAFT");

        // 编辑草稿
        HttpResponse<String> updatedResponse = request("PUT", BASE + "/" + noticeId, manager.accessToken(),
                draftBody("关于元旦放假安排的通知（更新）", "NOTICE", "urgent", false, null,
                        "更新后的正文：元旦放假三天。"), MANAGER_UA);
        assertThat(updatedResponse.statusCode()).isEqualTo(200);
        JsonNode updated = data(updatedResponse);
        assertThat(updated.path("title").asString()).isEqualTo("关于元旦放假安排的通知（更新）");
        assertThat(updated.path("category").asString()).isEqualTo("NOTICE");
        assertThat(updated.path("priority").asString()).isEqualTo("URGENT");
        assertThat(updated.path("pinned").asBoolean()).isFalse();
        assertThat(updated.path("summary").isNull()).isTrue();
        assertThat(updated.path("content").asString()).isEqualTo("更新后的正文：元旦放假三天。");

        // 发布：发布人自动已读，普通读者未读
        HttpResponse<String> publishResponse = request("POST", BASE + "/" + noticeId + "/publish",
                manager.accessToken(), null, MANAGER_UA);
        assertThat(publishResponse.statusCode()).isEqualTo(200);
        JsonNode published = data(publishResponse);
        assertThat(published.path("status").asString()).isEqualTo("PUBLISHED");
        assertThat(published.path("publishedAt").asString()).isNotBlank();
        assertThat(published.path("read").asBoolean()).isTrue();
        assertThat(published.path("readAt").asString()).isNotBlank();

        JsonNode readerFeed = data(get(BASE, reader.accessToken()));
        assertThat(readerFeed.path("total").asLong()).isEqualTo(1);
        JsonNode feedItem = readerFeed.path("records").get(0);
        assertThat(feedItem.path("id").asLong()).isEqualTo(noticeId);
        assertThat(feedItem.path("summary").asString()).isEqualTo("更新后的正文：元旦放假三天。");
        assertThat(feedItem.path("priority").asString()).isEqualTo("URGENT");
        assertThat(feedItem.path("read").asBoolean()).isFalse();
        assertThat(feedItem.path("readAt").isNull()).isTrue();
        JsonNode readerOverview = data(get(BASE + "/overview", reader.accessToken()));
        assertThat(readerOverview.path("publishedCount").asLong()).isEqualTo(1);
        assertThat(readerOverview.path("readCount").asLong()).isZero();
        assertThat(readerOverview.path("unreadCount").asLong()).isEqualTo(1);
        assertThat(readerOverview.path("urgentUnreadCount").asLong()).isEqualTo(1);
        JsonNode managerOverview = data(get(BASE + "/overview", manager.accessToken()));
        assertThat(managerOverview.path("publishedCount").asLong()).isEqualTo(1);
        assertThat(managerOverview.path("readCount").asLong()).isEqualTo(1);
        assertThat(managerOverview.path("unreadCount").asLong()).isZero();
        assertThat(managerOverview.path("urgentUnreadCount").asLong()).isZero();

        // 读者详情 + 幂等标记已读
        JsonNode readerDetailBefore = data(get(BASE + "/" + noticeId, reader.accessToken()));
        assertThat(readerDetailBefore.path("read").asBoolean()).isFalse();
        assertThat(readerDetailBefore.path("content").asString()).isEqualTo("更新后的正文：元旦放假三天。");
        HttpResponse<String> markFirst = request("POST", BASE + "/" + noticeId + "/read", reader.accessToken(), null, MANAGER_UA);
        assertThat(markFirst.statusCode()).isEqualTo(200);
        JsonNode markFirstData = data(markFirst);
        assertThat(markFirstData.path("alreadyRead").asBoolean()).isFalse();
        String firstReadAt = markFirstData.path("readAt").asString();
        assertThat(firstReadAt).isNotBlank();
        JsonNode markSecondData = data(request("POST", BASE + "/" + noticeId + "/read", reader.accessToken(), null, MANAGER_UA));
        assertThat(markSecondData.path("alreadyRead").asBoolean()).isTrue();
        assertThat(markSecondData.path("readAt").asString()).isEqualTo(firstReadAt);
        assertThat(data(get(BASE + "/" + noticeId, reader.accessToken())).path("read").asBoolean()).isTrue();
        assertThat(data(get(BASE, reader.accessToken(), "readStatus=READ")).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE, reader.accessToken(), "readStatus=UNREAD")).path("total").asLong()).isZero();
        JsonNode readerOverviewAfter = data(get(BASE + "/overview", reader.accessToken()));
        assertThat(readerOverviewAfter.path("readCount").asLong()).isEqualTo(1);
        assertThat(readerOverviewAfter.path("unreadCount").asLong()).isZero();
        assertThat(readerOverviewAfter.path("urgentUnreadCount").asLong()).isZero();

        // 同事一键已读（幂等）
        JsonNode colleagueOverview = data(get(BASE + "/overview", colleague.accessToken()));
        assertThat(colleagueOverview.path("unreadCount").asLong()).isEqualTo(1);
        HttpResponse<String> readAll = request("POST", BASE + "/read-all", colleague.accessToken(), null, MANAGER_UA);
        assertThat(readAll.statusCode()).isEqualTo(200);
        JsonNode readAllData = data(readAll);
        assertThat(readAllData.path("markedCount").asInt()).isEqualTo(1);
        assertThat(readAllData.path("unreadCount").asInt()).isZero();
        JsonNode readAllAgain = data(request("POST", BASE + "/read-all", colleague.accessToken(), null, MANAGER_UA));
        assertThat(readAllAgain.path("markedCount").asInt()).isZero();
        assertThat(readAllAgain.path("unreadCount").asInt()).isZero();

        // 统计：4 个启用用户（停用用户不计），已读 3，未读 1（无权限用户），已读率 75.00
        JsonNode stats = data(get(BASE + "/" + noticeId + "/stats", manager.accessToken()));
        assertThat(stats.path("noticeId").asLong()).isEqualTo(noticeId);
        assertThat(stats.path("status").asString()).isEqualTo("PUBLISHED");
        assertThat(stats.path("totalRecipients").asLong()).isEqualTo(4);
        assertThat(stats.path("readCount").asLong()).isEqualTo(3);
        assertThat(stats.path("unreadCount").asLong()).isEqualTo(1);
        assertThat(new BigDecimal(stats.path("readRate").asString())).isEqualByComparingTo("75.00");

        JsonNode allReaders = data(get(BASE + "/" + noticeId + "/readers", manager.accessToken()));
        assertThat(allReaders.path("total").asLong()).isEqualTo(4);
        JsonNode firstRecipient = allReaders.path("records").get(0);
        assertThat(firstRecipient.path("userId").asLong()).isEqualTo(USER_NOPERM_ID);
        assertThat(firstRecipient.path("read").asBoolean()).isFalse();
        assertThat(firstRecipient.path("deptName").asString()).isEqualTo("公告测试部");
        assertThat(allReaders.path("records").toString()).doesNotContain("it_ann_disabled");
        assertThat(data(get(BASE + "/" + noticeId + "/readers", manager.accessToken(), "readStatus=READ"))
                .path("total").asLong()).isEqualTo(3);
        assertThat(data(get(BASE + "/" + noticeId + "/readers", manager.accessToken(), "readStatus=UNREAD"))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE + "/" + noticeId + "/readers", manager.accessToken(),
                "keyword=" + enc("读者"))).path("total").asLong()).isEqualTo(2);
        assertThat(data(get(BASE + "/manage", manager.accessToken())).path("records").get(0)
                .path("readCount").asLong()).isEqualTo(3);

        // 状态冲突
        assertThat(request("PUT", BASE + "/" + noticeId, manager.accessToken(),
                draftBody("不可修改", "NOTICE", "NORMAL", false, null, "正文"), MANAGER_UA).statusCode())
                .isEqualTo(409);
        assertThat(request("DELETE", BASE + "/" + noticeId, manager.accessToken(), null, MANAGER_UA).statusCode())
                .isEqualTo(409);

        // 下架：读者不可见，统计保留
        HttpResponse<String> withdrawResponse = request("POST", BASE + "/" + noticeId + "/withdraw",
                manager.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", " 内容需要复核 ")), MANAGER_UA);
        assertThat(withdrawResponse.statusCode()).isEqualTo(200);
        JsonNode withdrawn = data(withdrawResponse);
        assertThat(withdrawn.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(withdrawn.path("withdrawReason").asString()).isEqualTo("内容需要复核");
        assertThat(withdrawn.path("withdrawnAt").asString()).isNotBlank();
        assertThat(withdrawn.path("withdrawnBy").asLong()).isEqualTo(USER_MANAGER_ID);
        assertThat(data(get(BASE, reader.accessToken())).path("total").asLong()).isZero();
        assertThat(data(get(BASE + "/overview", reader.accessToken())).path("publishedCount").asLong()).isZero();
        JsonNode statsAfterWithdraw = data(get(BASE + "/" + noticeId + "/stats", manager.accessToken()));
        assertThat(statsAfterWithdraw.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(statsAfterWithdraw.path("readCount").asLong()).isEqualTo(3);
        assertThat(data(get(BASE + "/" + noticeId + "/readers", manager.accessToken(), "readStatus=UNREAD"))
                .path("total").asLong()).isEqualTo(1);
        assertThat(request("POST", BASE + "/" + noticeId + "/publish", manager.accessToken(), null, MANAGER_UA)
                .statusCode()).isEqualTo(409);
        assertThat(request("DELETE", BASE + "/" + noticeId, manager.accessToken(), null, MANAGER_UA).statusCode())
                .isEqualTo(409);

        // 草稿删除
        long draft2Id = data(create(manager, "待删除草稿", "SYSTEM", "NORMAL", false, "摘要", "正文")).path("id").asLong();
        assertThat(request("DELETE", BASE + "/" + draft2Id, manager.accessToken(), null, MANAGER_UA).statusCode())
                .isEqualTo(200);
        assertThat(get(BASE + "/" + draft2Id, manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(data(get(BASE + "/manage", manager.accessToken())).path("total").asLong()).isEqualTo(1);

        // 操作日志：成功 6 条（2 新建 + 1 编辑 + 1 发布 + 1 下架 + 1 删除），失败请求也记录
        List<Map<String, Object>> successLogs = jdbc.queryForList("""
                SELECT operation, oper_type, status FROM sys_oper_log
                WHERE module = '公告管理' AND user_id = ? AND status = 1
                ORDER BY id ASC
                """, USER_MANAGER_ID);
        assertThat(successLogs).hasSize(6);
        assertThat(successLogs.stream().map(row -> row.get("operation")).toList())
                .containsExactly("新建公告草稿", "编辑公告草稿", "发布公告", "下架公告", "新建公告草稿", "删除公告草稿");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '公告管理' AND user_id = ? AND status = 0
                """, Integer.class, USER_MANAGER_ID)).isEqualTo(4);
    }

    @Test
    void feedOrderingFiltersPaginationAndValidation() throws Exception {
        Session manager = login("it_ann_manager");
        Session reader = login("it_ann_reader");

        long firstId = publish(manager, "普通公告 A", "NOTICE", "NORMAL", false, "普通通知", "正文 A");
        long secondId = publish(manager, "紧急公告 B", "NOTICE", "URGENT", false, "紧急通知", "正文 B");
        long thirdId = publish(manager, "置顶制度 C", "POLICY", "IMPORTANT", true, "制度摘要", "正文 C");

        JsonNode page1 = data(get(BASE, reader.accessToken(), "page=1&size=2"));
        assertThat(page1.path("total").asLong()).isEqualTo(3);
        assertThat(page1.path("page").asLong()).isEqualTo(1);
        assertThat(page1.path("size").asLong()).isEqualTo(2);
        assertThat(page1.path("records")).hasSize(2);
        assertThat(page1.path("records").get(0).path("id").asLong()).isEqualTo(thirdId);
        assertThat(page1.path("records").get(1).path("id").asLong()).isEqualTo(secondId);
        JsonNode page2 = data(get(BASE, reader.accessToken(), "page=2&size=2"));
        assertThat(page2.path("records")).hasSize(1);
        assertThat(page2.path("records").get(0).path("id").asLong()).isEqualTo(firstId);

        assertThat(data(get(BASE, reader.accessToken(), "category=POLICY")).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE, reader.accessToken(), "priority=URGENT")).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE, reader.accessToken(), "keyword=" + enc("紧急"))).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE, reader.accessToken(), "keyword=" + enc("正文 C"))).path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE, reader.accessToken(), "readStatus=UNREAD")).path("total").asLong()).isEqualTo(3);
        assertThat(data(get(BASE + "/manage", manager.accessToken(), "status=PUBLISHED&category=POLICY"))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BASE + "/manage", manager.accessToken(), "status=DRAFT")).path("total").asLong()).isZero();
        assertThat(data(get(BASE + "/manage", manager.accessToken(), "keyword=" + enc("发布管理员")))
                .path("total").asLong()).isEqualTo(3);

        // Bean/服务参数校验
        assertBadRequest(get(BASE, reader.accessToken(), "page=0"));
        assertBadRequest(get(BASE, reader.accessToken(), "size=101"));
        assertBadRequest(get(BASE, reader.accessToken(), "category=BAD"));
        assertBadRequest(get(BASE, reader.accessToken(), "priority=BAD"));
        assertBadRequest(get(BASE, reader.accessToken(), "readStatus=BAD"));
        assertBadRequest(get(BASE, reader.accessToken(), "keyword=" + enc("字".repeat(65))));
        assertBadRequest(get(BASE + "/manage", manager.accessToken(), "status=BAD"));
        assertBadRequest(get(BASE + "/" + firstId + "/readers", manager.accessToken(), "readStatus=BAD"));
        assertBadRequest(create(manager, " ", "NOTICE", "NORMAL", false, null, "正文"));
        assertBadRequest(create(manager, "标题", "BAD", "NORMAL", false, null, "正文"));
        assertBadRequest(create(manager, "标题", "NOTICE", "BAD", false, null, "正文"));
        assertBadRequest(create(manager, "标题", "NOTICE", "NORMAL", false, "摘".repeat(256), "正文"));
        assertBadRequest(create(manager, "标题", "NOTICE", "NORMAL", false, null, "文".repeat(20001)));
        assertBadRequest(request("POST", BASE + "/" + firstId + "/withdraw", manager.accessToken(),
                jsonMapper.writeValueAsString(Map.of("reason", "因".repeat(201))), MANAGER_UA));
    }

    @Test
    void permissionsNotFoundAndDraftConflicts() throws Exception {
        Session manager = login("it_ann_manager");
        Session reader = login("it_ann_reader");
        Session noPerm = login("it_ann_noperm");

        // 401
        HttpResponse<String> anonymous = get(BASE, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).path("code").asInt()).isEqualTo(40100);

        // 403：无按钮权限 / 无任何权限
        assertForbidden(get(BASE + "/manage", reader.accessToken()));
        assertForbidden(get(BASE + "/1/stats", reader.accessToken()));
        assertForbidden(get(BASE + "/1/readers", reader.accessToken()));
        assertForbidden(create(reader, "越权", "NOTICE", "NORMAL", false, null, "正文"));
        assertForbidden(request("PUT", BASE + "/1", reader.accessToken(),
                draftBody("越权", "NOTICE", "NORMAL", false, null, "正文"), MANAGER_UA));
        assertForbidden(request("POST", BASE + "/1/publish", reader.accessToken(), null, MANAGER_UA));
        assertForbidden(request("POST", BASE + "/1/withdraw", reader.accessToken(), null, MANAGER_UA));
        assertForbidden(request("DELETE", BASE + "/1", reader.accessToken(), null, MANAGER_UA));
        assertForbidden(get(BASE, noPerm.accessToken()));
        assertForbidden(get(BASE + "/overview", noPerm.accessToken()));

        // 404
        assertThat(get(BASE + "/999999", manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(get(BASE + "/999999/stats", manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(get(BASE + "/999999/readers", manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(request("POST", BASE + "/999999/read", reader.accessToken(), null, MANAGER_UA).statusCode())
                .isEqualTo(404);

        // 草稿：统计/读者明细 409，普通读者详情 404，标记已读 409
        long draftId = data(create(manager, "未发布草稿", "NOTICE", "NORMAL", false, null, "正文")).path("id").asLong();
        assertThat(get(BASE + "/" + draftId + "/stats", manager.accessToken()).statusCode()).isEqualTo(409);
        assertThat(get(BASE + "/" + draftId + "/readers", manager.accessToken()).statusCode()).isEqualTo(409);
        assertThat(get(BASE + "/" + draftId, reader.accessToken()).statusCode()).isEqualTo(404);
        assertThat(request("POST", BASE + "/" + draftId + "/read", reader.accessToken(), null, MANAGER_UA).statusCode())
                .isEqualTo(409);
        assertThat(get(BASE + "/" + draftId, manager.accessToken()).statusCode()).isEqualTo(200);
    }

    @Test
    void openApiAndFlywayContract() throws Exception {
        HttpResponse<String> docsResponse = get("/v3/api-docs", null);
        assertThat(docsResponse.statusCode()).isEqualTo(200);
        JsonNode docs = json(docsResponse);
        assertThat(docs.path("info").path("version").asString()).isEqualTo("v0.19.0");
        JsonNode paths = docs.path("paths");
        assertThat(paths.has("/api/v1/announcements")).isTrue();
        assertThat(paths.has("/api/v1/announcements/manage")).isTrue();
        assertThat(paths.has("/api/v1/announcements/overview")).isTrue();
        assertThat(paths.has("/api/v1/announcements/read-all")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}/read")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}/publish")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}/withdraw")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}/stats")).isTrue();
        assertThat(paths.has("/api/v1/announcements/{id}/readers")).isTrue();
        assertThat(paths.path("/api/v1/announcements").path("get").path("security")).isNotEmpty();
        assertThat(docs.path("components").path("schemas").has("SaveAnnouncementRequest")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name IN ('cms_notice', 'cms_notice_read')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '9' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'cms_notice_read'
                  AND index_name = 'uk_cms_notice_read_notice_user' AND non_unique = 0
                """, Integer.class)).isEqualTo(2);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private long publish(Session manager, String title, String category, String priority, boolean pinned,
            String summary, String content) throws Exception {
        JsonNode created = data(create(manager, title, category, priority, pinned, summary, content));
        long id = created.path("id").asLong();
        HttpResponse<String> published = request("POST", BASE + "/" + id + "/publish",
                manager.accessToken(), null, MANAGER_UA);
        assertThat(published.statusCode()).isEqualTo(200);
        return id;
    }

    private HttpResponse<String> create(Session session, String title, String category, String priority,
            boolean pinned, String summary, String content) throws Exception {
        return request("POST", BASE, session.accessToken(),
                draftBody(title, category, priority, pinned, summary, content), MANAGER_UA);
    }

    private String draftBody(String title, String category, String priority, boolean pinned,
            String summary, String content) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("category", category);
        body.put("priority", priority);
        body.put("pinned", pinned);
        if (summary != null) {
            body.put("summary", summary);
        }
        body.put("content", content);
        return jsonMapper.writeValueAsString(body);
    }

    private JsonNode findMenu(JsonNode nodes, String path) {
        for (JsonNode node : nodes) {
            if (path.equals(node.path("path").asString())) {
                return node;
            }
            JsonNode found = findMenu(node.path("children"), path);
            if (found != null) {
                return found;
            }
        }
        return null;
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
                "SELECT COUNT(*) FROM cms_notice WHERE publisher_id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM cms_notice_read WHERE user_id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 19000 AND 19099", Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', '公告测试部', 'IT_ANNOUNCE_DEPT_19000', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT公告管理员', 'IT_ANNOUNCE_MANAGER', 4, 0, 1, 0),
                (?, 'IT公告读者', 'IT_ANNOUNCE_READER', 1, 0, 1, 0)
                """, ROLE_MANAGER_ID, ROLE_READER_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_ann_manager', ?, '发布管理员', ?, 1, 0),
                (?, 'it_ann_reader', ?, '读者甲', ?, 1, 0),
                (?, 'it_ann_colleague', ?, '读者乙', ?, 1, 0),
                (?, 'it_ann_noperm', ?, '无权限用户', ?, 1, 0),
                (?, 'it_ann_disabled', ?, '停用用户', ?, 0, 0)
                """, USER_MANAGER_ID, encodedPassword, DEPT_ID,
                USER_READER_ID, encodedPassword, DEPT_ID,
                USER_COLLEAGUE_ID, encodedPassword, DEPT_ID,
                USER_NOPERM_ID, encodedPassword, DEPT_ID,
                USER_DISABLED_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission, icon,
                                      sort_order, visible, status, deleted) VALUES
                (19000, 0,     '协同测试目录', 'M', '/collab-test',  NULL,                NULL,                                   NULL,       1, 1, 1, 0),
                (19001, 19000, '公告通知',     'C', '/announcements','announcements/index','collaboration:announcement:list',  'Megaphone',1, 1, 1, 0),
                (19002, 19001, '公告管理列表', 'F', NULL,             NULL,                'collaboration:announcement:manage',   NULL,       2, 1, 1, 0),
                (19003, 19001, '新建公告',     'F', NULL,             NULL,                'collaboration:announcement:create',   NULL,       3, 1, 1, 0),
                (19004, 19001, '编辑公告',     'F', NULL,             NULL,                'collaboration:announcement:update',   NULL,       4, 1, 1, 0),
                (19005, 19001, '发布下架公告', 'F', NULL,             NULL,                'collaboration:announcement:publish',  NULL,       5, 1, 1, 0),
                (19006, 19001, '删除公告',     'F', NULL,             NULL,                'collaboration:announcement:delete',   NULL,       6, 1, 1, 0),
                (19007, 19001, '公告已读统计', 'F', NULL,             NULL,                'collaboration:announcement:stats',    NULL,       7, 1, 1, 0)
                """);

        jdbc.update("""
                INSERT INTO sys_user_role (user_id, role_id) VALUES
                (?, ?), (?, ?), (?, ?), (?, ?)
                """, USER_MANAGER_ID, ROLE_MANAGER_ID,
                USER_READER_ID, ROLE_READER_ID,
                USER_COLLEAGUE_ID, ROLE_READER_ID,
                USER_DISABLED_ID, ROLE_READER_ID);
        for (long menuId = 19000L; menuId <= 19007L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_MANAGER_ID, menuId);
        }
        for (long menuId : new long[] {19000L, 19001L}) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_READER_ID, menuId);
        }
    }

    private void cleanUp() {
        jdbc.update("""
                DELETE FROM cms_notice_read
                WHERE user_id BETWEEN 19000 AND 19099
                   OR notice_id IN (SELECT id FROM cms_notice WHERE publisher_id BETWEEN 19000 AND 19099
                                                             OR created_by BETWEEN 19000 AND 19099)
                """);
        jdbc.update("DELETE FROM cms_notice WHERE publisher_id BETWEEN 19000 AND 19099 OR created_by BETWEEN 19000 AND 19099");
        jdbc.update("""
                DELETE FROM sys_oper_log
                WHERE user_id BETWEEN 19000 AND 19099 OR module = '公告管理'
                """);
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 19000 AND 19099 OR username LIKE 'it_ann_%' OR user_agent LIKE 'OA-ANNOUNCE-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 19000 AND 19099");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 19000 AND 19099");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 19000 AND 19099");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 19000 AND 19099");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 19000 AND 19099");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 19000 AND 19099");
        Set<String> authKeys = redis.keys("oa:auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redis.delete(authKeys);
        }
    }

    private Session login(String username) throws Exception {
        String body = jsonMapper.writeValueAsString(Map.of("username", username, "password", rawPassword));
        HttpResponse<String> response = request("POST", "/api/v1/auth/login", null, body, MANAGER_UA);
        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode data = json(response).path("data");
        return new Session(data.path("accessToken").asString(), data.path("refreshToken").asString());
    }

    private HttpResponse<String> get(String path, String bearerToken) throws Exception {
        return get(path, bearerToken, null);
    }

    private HttpResponse<String> get(String path, String bearerToken, String query) throws Exception {
        String target = query == null || query.isBlank() ? path : path + "?" + query;
        return request("GET", target, bearerToken, null, null);
    }

    private HttpResponse<String> request(String method, String path, String bearerToken, String body,
            String userAgent) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("User-Agent", userAgent == null ? MANAGER_UA : userAgent);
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