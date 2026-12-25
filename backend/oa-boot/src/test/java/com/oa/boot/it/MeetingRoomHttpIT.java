package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
 * 会议室预约与时间冲突校验真实 HTTP 集成测试（Task7.2，默认不随单元测试执行）。
 *
 * <p>覆盖：会议室新建/编辑/启停/唯一名；预约创建与各类重叠 409、相邻端点允许、不同会议室互不影响、停用不可约、
 * 容量与时间/时长校验；指定日期占用时段仅返回 BOOKED；取消释放时段、幂等取消、越权取消；列表 scope=MINE/ALL、
 * 筛选分页与排序；详情/取消可见性；401/403/404/400；操作日志成功失败；并发同室重叠创建恰好一成一败；
 * OpenAPI v0.16.0 与 Flyway V10 表结构契约。</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class MeetingRoomHttpIT {

    private static final long DEPT_ID = 19200L;
    private static final long ROLE_MANAGER_ID = 19200L;
    private static final long ROLE_BOOKER_ID = 19201L;
    private static final long USER_MANAGER_ID = 19200L;
    private static final long USER_BOOKER_A_ID = 19201L;
    private static final long USER_BOOKER_B_ID = 19202L;
    private static final long USER_NOPERM_ID = 19203L;
    private static final String ROOMS = "/api/v1/meeting-rooms";
    private static final String BOOKINGS = "/api/v1/meeting-bookings";
    private static final String UA = "OA-MEETING-IT/1.0";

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
        rawPassword = "MeetIt#" + UUID.randomUUID();
        seed();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
        assertNoResidue();
    }

    @Test
    void roomManagementPermissionsValidationAndLogs() throws Exception {
        Session manager = login("it_meet_manager");
        Session booker = login("it_meet_a");
        Session noPerm = login("it_meet_noperm");

        // 权限集合
        JsonNode managerMe = data(request("GET", "/api/v1/auth/me", manager.accessToken(), null, UA));
        assertThat(values(managerMe.path("permissions"))).containsExactlyInAnyOrder(
                "collaboration:meeting:room:list", "collaboration:meeting:room:manage",
                "collaboration:meeting:booking:list", "collaboration:meeting:booking:manage",
                "collaboration:meeting:booking:create", "collaboration:meeting:booking:cancel");
        JsonNode bookerMe = data(request("GET", "/api/v1/auth/me", booker.accessToken(), null, UA));
        assertThat(values(bookerMe.path("permissions"))).containsExactlyInAnyOrder(
                "collaboration:meeting:room:list", "collaboration:meeting:booking:list",
                "collaboration:meeting:booking:create", "collaboration:meeting:booking:cancel");

        // 401 / 403
        HttpResponse<String> anonymous = get(ROOMS, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).path("code").asInt()).isEqualTo(40100);
        assertForbidden(get(ROOMS, noPerm.accessToken()));
        assertForbidden(get(ROOMS + "/manage", booker.accessToken()));
        assertForbidden(createRoom(booker, "越权会议室", "3F", 10, null, "ENABLED", 0));
        assertForbidden(request("PUT", ROOMS + "/1", booker.accessToken(),
                roomBody("越权", "3F", 10, null, "ENABLED", 0), UA));

        // 新建：字段清洗、默认值
        HttpResponse<String> createdOne = createRoom(manager, "  云杉会议室  ", " 3F 东区 305 ",
                10, "  4K 电视、白板  ", null, null);
        assertThat(createdOne.statusCode()).isEqualTo(200);
        JsonNode room1 = data(createdOne);
        long room1Id = room1.path("id").asLong();
        assertThat(room1Id).isPositive();
        assertThat(room1.path("name").asString()).isEqualTo("云杉会议室");
        assertThat(room1.path("location").asString()).isEqualTo("3F 东区 305");
        assertThat(room1.path("capacity").asInt()).isEqualTo(10);
        assertThat(room1.path("equipment").asString()).isEqualTo("4K 电视、白板");
        assertThat(room1.path("description").isNull()).isTrue();
        assertThat(room1.path("status").asString()).isEqualTo("ENABLED");
        assertThat(room1.path("sortOrder").asInt()).isZero();
        assertThat(room1.path("createdAt").asString()).isNotBlank();

        long room2Id = data(createRoom(manager, "松风会议室", "2F 201", 4, "电视", "小型讨论室", "ENABLED", 5))
                .path("id").asLong();
        assertThat(room2Id).isNotEqualTo(room1Id);

        // 唯一名冲突、404
        HttpResponse<String> duplicateCreate = createRoom(manager, "  云杉会议室 ", "9F", 8, null, "ENABLED", 0);
        assertThat(duplicateCreate.statusCode()).isEqualTo(409);
        assertThat(json(duplicateCreate).path("code").asInt()).isEqualTo(40900);
        HttpResponse<String> duplicateUpdate = request("PUT", ROOMS + "/" + room2Id, manager.accessToken(),
                roomBody("云杉会议室", "2F 201", 4, "电视", "ENABLED", 5), UA);
        assertThat(duplicateUpdate.statusCode()).isEqualTo(409);
        assertThat(get(ROOMS + "/999999", manager.accessToken()).statusCode()).isEqualTo(404);
        assertThat(request("PUT", ROOMS + "/999999", manager.accessToken(),
                roomBody("不存在", "2F", 4, null, "ENABLED", 0), UA).statusCode()).isEqualTo(404);
        assertThat(get(ROOMS + "/999999/availability?date=" + LocalDate.now(), manager.accessToken()).statusCode())
                .isEqualTo(404);

        // 参数校验 400
        assertBadRequest(createRoom(manager, " ", "3F", 10, null, "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", " ", 10, null, "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 0, null, "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 501, null, "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 10, "设".repeat(256), "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 10, "说".repeat(501), "ENABLED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 10, null, "PAUSED", 0));
        assertBadRequest(createRoom(manager, "室", "3F", 10, null, "ENABLED", 10000));
        assertBadRequest(get(ROOMS, manager.accessToken(), "keyword=" + enc("字".repeat(65))));

        // 更新：可编辑资料与启停；缺省 status 保持原状态
        HttpResponse<String> disabledResponse = request("PUT", ROOMS + "/" + room2Id, manager.accessToken(),
                roomBody("松风会议室", "2F 205", 6, "电视、白板", "DISABLED", 3), UA);
        assertThat(disabledResponse.statusCode()).isEqualTo(200);
        JsonNode disabled = data(disabledResponse);
        assertThat(disabled.path("location").asString()).isEqualTo("2F 205");
        assertThat(disabled.path("capacity").asInt()).isEqualTo(6);
        assertThat(disabled.path("status").asString()).isEqualTo("DISABLED");
        assertThat(disabled.path("sortOrder").asInt()).isEqualTo(3);

        // 普通列表仅 ENABLED；管理端列表返回全部；关键字筛选
        JsonNode enabledRooms = data(get(ROOMS, booker.accessToken()));
        assertThat(enabledRooms).hasSize(1);
        assertThat(enabledRooms.get(0).path("id").asLong()).isEqualTo(room1Id);
        assertThat(enabledRooms.toString()).doesNotContain("松风会议室");
        JsonNode allRooms = data(get(ROOMS + "/manage", manager.accessToken()));
        assertThat(allRooms).hasSize(2);
        assertThat(data(get(ROOMS + "/manage", manager.accessToken(), "keyword=" + enc("松风"))).size()).isEqualTo(1);
        assertThat(data(get(ROOMS, booker.accessToken(), "keyword=" + enc("305"))).size()).isEqualTo(1);
        assertThat(data(get(ROOMS + "/" + room2Id, booker.accessToken())).path("status").asString()).isEqualTo("DISABLED");

        // 缺省 status/sortOrder 保留原值，可重新启用
        Map<String, Object> partial = new LinkedHashMap<>();
        partial.put("name", "松风会议室（新）");
        partial.put("location", "2F 206");
        partial.put("capacity", 8);
        HttpResponse<String> partialUpdate = request("PUT", ROOMS + "/" + room2Id, manager.accessToken(),
                jsonMapper.writeValueAsString(partial), UA);
        assertThat(partialUpdate.statusCode()).isEqualTo(200);
        JsonNode partialData = data(partialUpdate);
        assertThat(partialData.path("status").asString()).isEqualTo("DISABLED");
        assertThat(partialData.path("sortOrder").asInt()).isEqualTo(3);
        assertThat(partialData.path("equipment").isNull()).isTrue();

        HttpResponse<String> reEnabled = request("PUT", ROOMS + "/" + room2Id, manager.accessToken(),
                roomBody("松风会议室（新）", "2F 206", 8, "白板", "ENABLED", 3), UA);
        assertThat(reEnabled.statusCode()).isEqualTo(200);
        assertThat(data(reEnabled).path("status").asString()).isEqualTo("ENABLED");
        assertThat(data(get(ROOMS, booker.accessToken())).size()).isEqualTo(2);

        // 操作日志：成功 5 条（2 新建 + 3 更新：停用、缺省更新、重新启用）；失败请求也有记录
        List<Map<String, Object>> successLogs = jdbc.queryForList("""
                SELECT operation, oper_type, status FROM sys_oper_log
                WHERE module = '会议室管理' AND user_id = ? AND status = 1
                ORDER BY id ASC
                """, USER_MANAGER_ID);
        assertThat(successLogs).hasSize(5);
        assertThat(successLogs.stream().map(row -> row.get("operation")).toList())
                .containsExactly("新建会议室", "新建会议室", "更新会议室", "更新会议室", "更新会议室");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '会议室管理' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(2);
    }

    @Test
    void bookingConflictRulesAvailabilityCancelAndListQueries() throws Exception {
        Session manager = login("it_meet_manager");
        Session bookerA = login("it_meet_a");
        Session bookerB = login("it_meet_b");

        long room1Id = data(createRoom(manager, "云杉会议室", "3F 东区 305", 10, "4K 电视", null, "ENABLED", 0))
                .path("id").asLong();
        long room2Id = data(createRoom(manager, "松风会议室", "2F 201", 4, "电视", null, "ENABLED", 0))
                .path("id").asLong();
        long disabledRoomId = data(createRoom(manager, "停用会议室", "1F 101", 6, null, null, "DISABLED", 0))
                .path("id").asLong();

        LocalDate day = LocalDate.now().plusDays(10);
        LocalDate nextDay = day.plusDays(1);

        // 连续三场：08-09、09-10、10-11
        HttpResponse<String> b1Response = createBooking(bookerA, room1Id, "晨会", "同步进度", 6,
                day.atTime(8, 0), day.atTime(9, 0));
        assertThat(b1Response.statusCode()).isEqualTo(200);
        JsonNode b1 = data(b1Response);
        long b1Id = b1.path("id").asLong();
        assertThat(b1.path("bookingNo").asString()).matches("^MB-\\d{8}-[0-9A-F]{8}$");
        assertThat(b1.path("roomId").asLong()).isEqualTo(room1Id);
        assertThat(b1.path("roomName").asString()).isEqualTo("云杉会议室");
        assertThat(b1.path("roomLocation").asString()).isEqualTo("3F 东区 305");
        assertThat(b1.path("roomCapacity").asInt()).isEqualTo(10);
        assertThat(b1.path("organizerId").asLong()).isEqualTo(USER_BOOKER_A_ID);
        assertThat(b1.path("organizerName").asString()).isEqualTo("预约人甲");
        assertThat(b1.path("status").asString()).isEqualTo("BOOKED");
        assertThat(LocalDateTime.parse(b1.path("startTime").asString())).isEqualTo(day.atTime(8, 0));
        assertThat(LocalDateTime.parse(b1.path("endTime").asString())).isEqualTo(day.atTime(9, 0));
        assertThat(b1.path("cancelledAt").isNull()).isTrue();

        HttpResponse<String> b2Response = createBooking(bookerA, room1Id, "  产品评审  ", "  路线图评审  ", 8,
                day.atTime(9, 0), day.atTime(10, 0));
        assertThat(b2Response.statusCode()).isEqualTo(200);
        JsonNode b2 = data(b2Response);
        long b2Id = b2.path("id").asLong();
        assertThat(b2.path("title").asString()).isEqualTo("产品评审");
        assertThat(b2.path("purpose").asString()).isEqualTo("路线图评审");
        assertThat(b2.path("attendeeCount").asInt()).isEqualTo(8);

        long b3Id = data(createBooking(bookerA, room1Id, "技术分享", null, null,
                day.atTime(10, 0), day.atTime(11, 0))).path("id").asLong();

        // 重叠冲突 409：部分重叠 / 完全包含 / 内含于已有预约；错误码 40900 且提示最早被占用时段
        List<String> conflictClocks = List.of("09:00-10:00", "08:00-09:00", "09:00-10:00");
        LocalDateTime[][] conflictRanges = {
                {day.atTime(9, 30), day.atTime(10, 30)},
                {day.atTime(8, 30), day.atTime(11, 30)},
                {day.atTime(9, 15), day.atTime(9, 45)}};
        for (int i = 0; i < conflictRanges.length; i++) {
            HttpResponse<String> conflict = createBooking(bookerB, room1Id, "冲突会议", null, null,
                    conflictRanges[i][0], conflictRanges[i][1]);
            assertThat(conflict.statusCode()).isEqualTo(409);
            JsonNode conflictJson = json(conflict);
            assertThat(conflictJson.path("code").asInt()).isEqualTo(40900);
            assertThat(conflictJson.path("message").asString()).contains(conflictClocks.get(i));
        }

        // 相邻端点允许：[08,09)、[09,10)、[10,11) 首尾相接不冲突
        HttpResponse<String> adjacentBefore = createBooking(bookerA, room1Id, "复盘", null, 4,
                nextDay.atTime(9, 0), nextDay.atTime(10, 0));
        assertThat(adjacentBefore.statusCode()).isEqualTo(200);
        long b5Id = data(adjacentBefore).path("id").asLong();
        HttpResponse<String> adjacentAfter = createBooking(bookerA, room1Id, "培训", null, 4,
                nextDay.atTime(10, 0), nextDay.atTime(11, 0));
        assertThat(adjacentAfter.statusCode()).isEqualTo(200);
        long b6Id = data(adjacentAfter).path("id").asLong();
        // 次日 09-10 已被占用，08:30-09:30 与 10-11 仍应冲突/相邻验证
        assertThat(createBooking(bookerA, room1Id, "跨端点冲突", null, null,
                nextDay.atTime(8, 30), nextDay.atTime(9, 30)).statusCode()).isEqualTo(409);
        assertThat(createBooking(bookerA, room1Id, "紧邻下一场", null, null,
                nextDay.atTime(11, 0), nextDay.atTime(12, 0)).statusCode()).isEqualTo(200);

        // 不同会议室同一时段互不影响；停用会议室不可预约；超出容量 400
        HttpResponse<String> otherRoom = createBooking(bookerA, room2Id, "面试", null, 4,
                day.atTime(9, 0), day.atTime(10, 0));
        assertThat(otherRoom.statusCode()).isEqualTo(200);
        long b4Id = data(otherRoom).path("id").asLong();
        assertBadRequest(createBooking(bookerA, room2Id, "面试超员", null, 5,
                day.atTime(11, 0), day.atTime(12, 0)));
        HttpResponse<String> disabledBooking = createBooking(bookerA, disabledRoomId, "停用预约", null, null,
                day.atTime(14, 0), day.atTime(15, 0));
        assertThat(disabledBooking.statusCode()).isEqualTo(409);
        assertThat(json(disabledBooking).path("code").asInt()).isEqualTo(40900);

        // 创建参数校验 400
        assertBadRequest(createBooking(bookerA, room1Id, " ", null, null, day.atTime(15, 0), day.atTime(16, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "题".repeat(101), null, null,
                day.atTime(15, 0), day.atTime(16, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "会", "说".repeat(501), null,
                day.atTime(15, 0), day.atTime(16, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "会", null, 0, day.atTime(15, 0), day.atTime(16, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "会", null, null, day.atTime(15, 0), day.atTime(15, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "会", null, null, day.atTime(16, 0), day.atTime(15, 0)));
        assertBadRequest(createBooking(bookerA, room1Id, "会", null, null,
                LocalDateTime.now().minusHours(2), LocalDateTime.now().minusHours(1)));
        assertBadRequest(createBooking(bookerA, room1Id, "超长会议", null, null,
                day.atTime(15, 0), day.atTime(15, 0).plusHours(12).plusMinutes(1)));

        // 12 小时整允许（由 bookerB 在另一会议室创建）
        LocalDate longDay = day.plusDays(5);
        assertThat(createBooking(bookerB, room2Id, "全天会议", null, 4,
                longDay.atTime(8, 0), longDay.atTime(20, 0)).statusCode()).isEqualTo(200);

        // 可用时段：仅 BOOKED，按开始时间排序，含取消前后变化
        JsonNode availability = data(get(ROOMS + "/" + room1Id + "/availability?date=" + day, bookerA.accessToken()));
        assertThat(availability.path("roomId").asLong()).isEqualTo(room1Id);
        assertThat(availability.path("roomName").asString()).isEqualTo("云杉会议室");
        assertThat(availability.path("roomStatus").asString()).isEqualTo("ENABLED");
        assertThat(availability.path("date").asString()).isEqualTo(day.toString());
        assertThat(availability.path("bookings")).hasSize(3);
        assertThat(availability.path("bookings").get(0).path("id").asLong()).isEqualTo(b1Id);
        assertThat(availability.path("bookings").get(0).path("title").asString()).isEqualTo("晨会");
        assertThat(availability.path("bookings").get(0).path("organizerName").asString()).isEqualTo("预约人甲");
        assertThat(availability.path("bookings").get(1).path("id").asLong()).isEqualTo(b2Id);
        assertThat(availability.path("bookings").get(2).path("id").asLong()).isEqualTo(b3Id);
        assertThat(availability.path("bookings").toString()).doesNotContain("bookingNo\":null");
        assertThat(data(get(ROOMS + "/" + room2Id + "/availability?date=" + day, bookerA.accessToken()))
                .path("bookings").size()).isEqualTo(1);
        assertThat(data(get(ROOMS + "/" + disabledRoomId + "/availability?date=" + day, manager.accessToken()))
                .path("bookings").size()).isZero();
        assertBadRequest(get(ROOMS + "/" + room1Id + "/availability", bookerA.accessToken()));
        assertBadRequest(get(ROOMS + "/" + room1Id + "/availability?date=bad", bookerA.accessToken()));

        // 取消本人预约（原因去空格），幂等再次取消不改写原因/时间，释放时段可被重新预约
        HttpResponse<String> cancelResponse = request("POST", BOOKINGS + "/" + b2Id + "/cancel",
                bookerA.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", "  会议改期  ")), UA);
        assertThat(cancelResponse.statusCode()).isEqualTo(200);
        JsonNode cancelled = data(cancelResponse);
        assertThat(cancelled.path("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.path("cancelReason").asString()).isEqualTo("会议改期");
        assertThat(cancelled.path("cancelledBy").asLong()).isEqualTo(USER_BOOKER_A_ID);
        String cancelledAt = cancelled.path("cancelledAt").asString();
        assertThat(cancelledAt).isNotBlank();

        HttpResponse<String> cancelAgain = request("POST", BOOKINGS + "/" + b2Id + "/cancel",
                bookerA.accessToken(), jsonMapper.writeValueAsString(Map.of("reason", "再次取消")), UA);
        assertThat(cancelAgain.statusCode()).isEqualTo(200);
        JsonNode cancelAgainData = data(cancelAgain);
        assertThat(cancelAgainData.path("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelAgainData.path("cancelReason").asString()).isEqualTo("会议改期");
        assertThat(cancelAgainData.path("cancelledAt").asString()).isEqualTo(cancelledAt);

        JsonNode availabilityAfterCancel = data(get(ROOMS + "/" + room1Id + "/availability?date=" + day,
                bookerA.accessToken()));
        assertThat(availabilityAfterCancel.path("bookings")).hasSize(2);
        assertThat(availabilityAfterCancel.path("bookings").toString()).doesNotContain("产品评审");

        HttpResponse<String> rebookResponse = createBooking(bookerB, room1Id, "产品评审-补", null, 5,
                day.atTime(9, 0), day.atTime(10, 0));
        assertThat(rebookResponse.statusCode()).isEqualTo(200);
        JsonNode rebook = data(rebookResponse);
        long b7Id = rebook.path("id").asLong();
        assertThat(rebook.path("organizerId").asLong()).isEqualTo(USER_BOOKER_B_ID);
        assertThat(rebook.path("organizerName").asString()).isEqualTo("预约人乙");

        // 详情与取消可见性：本人或 booking:manage
        assertThat(data(get(BOOKINGS + "/" + b1Id, bookerA.accessToken())).path("id").asLong()).isEqualTo(b1Id);
        assertThat(data(get(BOOKINGS + "/" + b1Id, manager.accessToken())).path("id").asLong()).isEqualTo(b1Id);
        assertForbidden(get(BOOKINGS + "/" + b1Id, bookerB.accessToken()));
        assertThat(get(BOOKINGS + "/999999", manager.accessToken()).statusCode()).isEqualTo(404);
        // bookerB 取消他人预约 403；manager 取消任何预约 200（不传 body）
        HttpResponse<String> forbiddenCancel = request("POST", BOOKINGS + "/" + b1Id + "/cancel",
                bookerB.accessToken(), null, UA);
        assertForbidden(forbiddenCancel);
        HttpResponse<String> managerCancel = request("POST", BOOKINGS + "/" + b6Id + "/cancel",
                manager.accessToken(), null, UA);
        assertThat(managerCancel.statusCode()).isEqualTo(200);
        JsonNode managerCancelled = data(managerCancel);
        assertThat(managerCancelled.path("status").asString()).isEqualTo("CANCELLED");
        assertThat(managerCancelled.path("cancelledBy").asLong()).isEqualTo(USER_MANAGER_ID);
        assertThat(managerCancelled.path("cancelReason").isNull()).isTrue();
        // 取消后释放时段可重新预约（b6 已取消，nextDay 10-11 立即可约）
        HttpResponse<String> rebookFreed = createBooking(bookerA, room1Id, "培训二场", null, null,
                nextDay.atTime(10, 0), nextDay.atTime(11, 0));
        assertThat(rebookFreed.statusCode()).isEqualTo(200);
        long freedRebookId = data(rebookFreed).path("id").asLong();

        // 列表：默认 MINE、scope=ALL 需 manage、排序 start_time DESC, id DESC、分页、筛选
        JsonNode mine = data(get(BOOKINGS, bookerA.accessToken()));
        assertThat(mine.path("total").asLong()).isEqualTo(8);
        assertThat(mine.path("records").get(0).path("title").asString()).isEqualTo("紧邻下一场");
        assertThat(mine.path("records").get(1).path("id").asLong()).isEqualTo(freedRebookId);
        JsonNode page1 = data(get(BOOKINGS, bookerA.accessToken(), "page=1&size=2"));
        assertThat(page1.path("total").asLong()).isEqualTo(8);
        assertThat(page1.path("page").asLong()).isEqualTo(1);
        assertThat(page1.path("size").asLong()).isEqualTo(2);
        assertThat(page1.path("records")).hasSize(2);
        assertThat(page1.path("records").get(0).path("title").asString()).isEqualTo("紧邻下一场");
        assertThat(page1.path("records").get(1).path("id").asLong()).isEqualTo(freedRebookId);
        assertThat(page1.path("records").get(1).path("title").asString()).isEqualTo("培训二场");
        JsonNode page2 = data(get(BOOKINGS, bookerA.accessToken(), "page=2&size=2"));
        assertThat(page2.path("records").get(0).path("id").asLong()).isEqualTo(b6Id);
        assertThat(page2.path("records").get(1).path("id").asLong()).isEqualTo(b5Id);

        assertForbidden(get(BOOKINGS, bookerA.accessToken(), "scope=ALL"));
        assertThat(data(get(BOOKINGS, bookerB.accessToken())).path("total").asLong()).isEqualTo(2);

        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL")).path("total").asLong()).isEqualTo(10);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&roomId=" + room1Id)).path("total").asLong())
                .isEqualTo(8);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&status=CANCELLED")).path("total").asLong())
                .isEqualTo(2);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&status=BOOKED")).path("total").asLong())
                .isEqualTo(8);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&roomId=" + room1Id + "&status=CANCELLED"))
                .path("total").asLong()).isEqualTo(2);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&keyword=" + enc("评审"))).path("total").asLong())
                .isEqualTo(2);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&keyword=" + enc("预约人甲")))
                .path("total").asLong()).isEqualTo(8);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&keyword=" + enc("晨会")))
                .path("total").asLong()).isEqualTo(1);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&date=" + day)).path("total").asLong())
                .isEqualTo(5);
        assertThat(data(get(BOOKINGS, manager.accessToken(), "scope=ALL&date=" + nextDay)).path("total").asLong())
                .isEqualTo(4);

        // 列表参数校验 400
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "page=0"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "size=101"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "scope=OTHER"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "status=DONE"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "roomId=0"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "date=bad"));
        assertBadRequest(get(BOOKINGS, manager.accessToken(), "keyword=" + enc("字".repeat(65))));
        assertThat(get(BOOKINGS, null).statusCode()).isEqualTo(401);
        assertForbidden(get(BOOKINGS, login("it_meet_noperm").accessToken()));
        assertBadRequest(request("POST", BOOKINGS, bookerA.accessToken(),
                jsonMapper.writeValueAsString(Map.of("roomId", room1Id, "title", "缺时间", "startTime", "2026-12-30T09:00")), UA));

        // 操作日志：成功 10 次创建（A 8 + B 2）+ 3 次取消（b2 两次幂等调用、manager 取消 b6），失败亦有记录
        List<Map<String, Object>> successLogs = jdbc.queryForList("""
                SELECT module, operation FROM sys_oper_log
                WHERE module = '会议室预约' AND status = 1
                ORDER BY id ASC
                """);
        assertThat(successLogs.stream().filter(row -> "创建会议室预约".equals(row.get("operation"))).count())
                .isEqualTo(10);
        assertThat(successLogs.stream().filter(row -> "取消会议室预约".equals(row.get("operation"))).count())
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log WHERE module = '会议室预约' AND status = 0
                """, Integer.class)).isGreaterThanOrEqualTo(5);
    }

    @Test
    void concurrentOverlappingBookingsSerializeToOneWinner() throws Exception {
        Session manager = login("it_meet_manager");
        Session bookerA = login("it_meet_a");
        Session bookerB = login("it_meet_b");
        long roomId = data(createRoom(manager, "并发测试室", "5F 501", 12, null, null, "ENABLED", 0))
                .path("id").asLong();
        LocalDateTime start = LocalDate.now().plusDays(20).atTime(14, 0);
        LocalDateTime end = start.plusHours(1);

        String bodyA = bookingBody(roomId, "并发会议 A", null, 6, start, end);
        String bodyB = bookingBody(roomId, "并发会议 B", null, 6, start, end);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch fire = new CountDownLatch(1);
        try {
            Future<Integer> first = pool.submit(() -> {
                ready.countDown();
                fire.await(5, TimeUnit.SECONDS);
                return request("POST", BOOKINGS, bookerA.accessToken(), bodyA, UA).statusCode();
            });
            Future<Integer> second = pool.submit(() -> {
                ready.countDown();
                fire.await(5, TimeUnit.SECONDS);
                return request("POST", BOOKINGS, bookerB.accessToken(), bodyB, UA).statusCode();
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            fire.countDown();
            int statusA = first.get(30, TimeUnit.SECONDS);
            int statusB = second.get(30, TimeUnit.SECONDS);
            assertThat(List.of(statusA, statusB)).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM meeting_booking WHERE room_id = ? AND status = 'BOOKED'
                """, Integer.class, roomId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_oper_log
                WHERE module = '会议室预约' AND status = 0 AND request_method = 'POST'
                """, Integer.class)).isEqualTo(1);
    }

    @Test
    void openApiAndFlywayContract() throws Exception {
        HttpResponse<String> docsResponse = get("/v3/api-docs", null);
        assertThat(docsResponse.statusCode()).isEqualTo(200);
        JsonNode docs = json(docsResponse);
        assertThat(docs.path("info").path("version").asString()).isEqualTo("v0.16.0");
        JsonNode paths = docs.path("paths");
        assertThat(paths.has("/api/v1/meeting-rooms")).isTrue();
        assertThat(paths.has("/api/v1/meeting-rooms/manage")).isTrue();
        assertThat(paths.has("/api/v1/meeting-rooms/{id}")).isTrue();
        assertThat(paths.has("/api/v1/meeting-rooms/{id}/availability")).isTrue();
        assertThat(paths.has("/api/v1/meeting-bookings")).isTrue();
        assertThat(paths.has("/api/v1/meeting-bookings/{id}")).isTrue();
        assertThat(paths.has("/api/v1/meeting-bookings/{id}/cancel")).isTrue();
        assertThat(paths.path("/api/v1/meeting-rooms").path("get").path("security")).isNotEmpty();
        assertThat(paths.path("/api/v1/meeting-bookings").path("post").path("security")).isNotEmpty();
        JsonNode schemas = docs.path("components").path("schemas");
        assertThat(schemas.has("SaveMeetingRoomRequest")).isTrue();
        assertThat(schemas.has("CreateMeetingBookingRequest")).isTrue();
        assertThat(schemas.has("CancelMeetingBookingRequest")).isTrue();

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name IN ('meeting_room', 'meeting_booking')
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '10' AND success = 1
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'meeting_room'
                  AND index_name = 'uk_meeting_room_name' AND non_unique = 0
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = 'meeting_booking'
                  AND index_name = 'idx_meeting_booking_room_time'
                """, Integer.class)).isEqualTo(4);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND table_name = 'meeting_booking'
                  AND constraint_name = 'fk_meeting_booking_room' AND constraint_type = 'FOREIGN KEY'
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.table_constraints
                WHERE table_schema = DATABASE() AND table_name IN ('meeting_room', 'meeting_booking')
                  AND constraint_type = 'CHECK'
                """, Integer.class)).isGreaterThanOrEqualTo(7);
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private HttpResponse<String> createRoom(Session session, String name, String location, int capacity,
            String equipment, String status, Integer sortOrder) throws Exception {
        return createRoom(session, name, location, capacity, equipment, null, status, sortOrder);
    }

    private HttpResponse<String> createRoom(Session session, String name, String location, int capacity,
            String equipment, String description, String status, Integer sortOrder) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("location", location);
        body.put("capacity", capacity);
        if (equipment != null) {
            body.put("equipment", equipment);
        }
        if (description != null) {
            body.put("description", description);
        }
        if (status != null) {
            body.put("status", status);
        }
        if (sortOrder != null) {
            body.put("sortOrder", sortOrder);
        }
        return request("POST", ROOMS, session.accessToken(), jsonMapper.writeValueAsString(body), UA);
    }

    private String roomBody(String name, String location, int capacity, String equipment, String status, int sortOrder)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("location", location);
        body.put("capacity", capacity);
        body.put("equipment", equipment);
        body.put("status", status);
        body.put("sortOrder", sortOrder);
        return jsonMapper.writeValueAsString(body);
    }

    private HttpResponse<String> createBooking(Session session, long roomId, String title, String purpose,
            Integer attendeeCount, LocalDateTime start, LocalDateTime end) throws Exception {
        return request("POST", BOOKINGS, session.accessToken(),
                bookingBody(roomId, title, purpose, attendeeCount, start, end), UA);
    }

    private String bookingBody(long roomId, String title, String purpose, Integer attendeeCount,
            LocalDateTime start, LocalDateTime end) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roomId", roomId);
        body.put("title", title);
        if (purpose != null) {
            body.put("purpose", purpose);
        }
        if (attendeeCount != null) {
            body.put("attendeeCount", attendeeCount);
        }
        body.put("startTime", start.toString());
        body.put("endTime", end.toString());
        return jsonMapper.writeValueAsString(body);
    }

    private void assertBadRequest(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(400);
    }

    private void assertForbidden(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(json(response).path("code").asInt()).isEqualTo(40300);
    }

    private void assertNoResidue() {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM meeting_booking
                WHERE organizer_id BETWEEN 19200 AND 19299 OR created_by BETWEEN 19200 AND 19299
                   OR cancelled_by BETWEEN 19200 AND 19299
                   OR room_id IN (SELECT id FROM meeting_room WHERE created_by BETWEEN 19200 AND 19299)
                """, Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM meeting_room WHERE created_by BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_oper_log WHERE user_id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_login_log WHERE user_id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_role WHERE id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_dept WHERE id BETWEEN 19200 AND 19299", Integer.class)).isZero();
        Set<String> authKeys = redis.keys("oa:auth:*");
        assertThat(authKeys == null || authKeys.isEmpty()).isTrue();
    }

    private void seed() {
        jdbc.update("""
                INSERT INTO sys_dept (id, parent_id, ancestors, dept_name, dept_code, sort_order, status, deleted)
                VALUES (?, 0, '0', '会议室测试部', 'IT_MEETING_DEPT_19200', 0, 1, 0)
                """, DEPT_ID);
        jdbc.update("""
                INSERT INTO sys_role (id, role_name, role_code, data_scope, sort_order, status, deleted) VALUES
                (?, 'IT会议室管理员', 'IT_MEETING_MANAGER', 4, 0, 1, 0),
                (?, 'IT预约人', 'IT_MEETING_BOOKER', 1, 0, 1, 0)
                """, ROLE_MANAGER_ID, ROLE_BOOKER_ID);

        String encodedPassword = passwordEncoder.encode(rawPassword);
        jdbc.update("""
                INSERT INTO sys_user (id, username, password, real_name, dept_id, status, deleted) VALUES
                (?, 'it_meet_manager', ?, '会议管理员', ?, 1, 0),
                (?, 'it_meet_a', ?, '预约人甲', ?, 1, 0),
                (?, 'it_meet_b', ?, '预约人乙', ?, 1, 0),
                (?, 'it_meet_noperm', ?, '无权限用户', ?, 1, 0)
                """, USER_MANAGER_ID, encodedPassword, DEPT_ID,
                USER_BOOKER_A_ID, encodedPassword, DEPT_ID,
                USER_BOOKER_B_ID, encodedPassword, DEPT_ID,
                USER_NOPERM_ID, encodedPassword, DEPT_ID);

        jdbc.update("""
                INSERT INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, permission, icon,
                                      sort_order, visible, status, deleted) VALUES
                (19200, 0,     '协同测试目录', 'M', '/meeting-test', NULL, NULL, NULL, 1, 1, 1, 0),
                (19201, 19200, '会议室列表',   'F', NULL, NULL, 'collaboration:meeting:room:list', NULL, 2, 1, 1, 0),
                (19202, 19200, '会议室管理',   'F', NULL, NULL, 'collaboration:meeting:room:manage', NULL, 3, 1, 1, 0),
                (19203, 19200, '预约列表',     'F', NULL, NULL, 'collaboration:meeting:booking:list', NULL, 4, 1, 1, 0),
                (19204, 19200, '预约管理',     'F', NULL, NULL, 'collaboration:meeting:booking:manage', NULL, 5, 1, 1, 0),
                (19205, 19200, '创建预约',     'F', NULL, NULL, 'collaboration:meeting:booking:create', NULL, 6, 1, 1, 0),
                (19206, 19200, '取消预约',     'F', NULL, NULL, 'collaboration:meeting:booking:cancel', NULL, 7, 1, 1, 0)
                """);

        jdbc.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?), (?, ?), (?, ?)",
                USER_MANAGER_ID, ROLE_MANAGER_ID,
                USER_BOOKER_A_ID, ROLE_BOOKER_ID,
                USER_BOOKER_B_ID, ROLE_BOOKER_ID);
        for (long menuId = 19200L; menuId <= 19206L; menuId++) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_MANAGER_ID, menuId);
        }
        for (long menuId : new long[] {19200L, 19201L, 19203L, 19205L, 19206L}) {
            jdbc.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", ROLE_BOOKER_ID, menuId);
        }
    }

    private void cleanUp() {
        jdbc.update("""
                DELETE FROM meeting_booking
                WHERE organizer_id BETWEEN 19200 AND 19299 OR created_by BETWEEN 19200 AND 19299
                   OR cancelled_by BETWEEN 19200 AND 19299
                   OR room_id IN (SELECT id FROM meeting_room WHERE created_by BETWEEN 19200 AND 19299)
                """);
        jdbc.update("DELETE FROM meeting_room WHERE created_by BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_oper_log WHERE user_id BETWEEN 19200 AND 19299 OR module IN ('会议室管理', '会议室预约')");
        jdbc.update("""
                DELETE FROM sys_login_log
                WHERE user_id BETWEEN 19200 AND 19299 OR username LIKE 'it_meet_%' OR user_agent LIKE 'OA-MEETING-IT%'
                """);
        jdbc.update("DELETE FROM sys_role_menu WHERE role_id BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_user_role WHERE user_id BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_menu WHERE id BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_user WHERE id BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_role WHERE id BETWEEN 19200 AND 19299");
        jdbc.update("DELETE FROM sys_dept WHERE id BETWEEN 19200 AND 19299");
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
        return get(path, bearerToken, null);
    }

    private HttpResponse<String> get(String path, String bearerToken, String query) throws Exception {
        String target = query == null || query.isBlank() ? path : path + "?" + query;
        return request("GET", target, bearerToken, null, UA);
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
}