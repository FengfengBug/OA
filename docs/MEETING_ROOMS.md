# 会议室预约与时间冲突校验（Task7.2）

- 完成日期：2026-12-25
- 状态：已完成待审批
- 范围：会议室资料维护（新建/编辑/启停/查询/可用时段）、会议室预约（创建/分页/详情/取消）、时间冲突校验与并发防超订、`/meetings` 前端页面（预约会议室 / 我的预约 / 管理三个页签）
- 不在范围：会议审批流、参会人邀请/通知、周期会议、持久化站内消息中心、菜单与按钮权限种子（留 Task10.2）

## 1. 数据模型与 Flyway V10

迁移脚本：`backend/oa-boot/src/main/resources/db/migration/V10__init_meeting_booking.sql`，新增两张 InnoDB + utf8mb4_0900_ai_ci 表。

### 1.1 `meeting_room` 会议室主表

| 列 | 类型 | 约束/说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT |
| `name` | VARCHAR(64) | NOT NULL，唯一键 `uk_meeting_room_name`，1–64 字符 |
| `location` | VARCHAR(128) | NOT NULL，1–128 字符（楼栋/楼层/房间号） |
| `capacity` | INT UNSIGNED | NOT NULL，CHECK 1–500 |
| `equipment` | VARCHAR(255) | NULL，设备说明（如电视、白板、视频会议） |
| `description` | VARCHAR(500) | NULL，补充说明 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `ENABLED`，CHECK `ENABLED/DISABLED` |
| `sort_order` | INT | NOT NULL DEFAULT 0，越小越靠前，服务层校验 -9999–9999 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL` / `updated_by NULL` |
| `created_at` / `updated_at` | DATETIME | NOT NULL，`updated_at` ON UPDATE |

索引：`idx_meeting_room_status(status, sort_order, id)`。会议室不物理删除，停用后保留历史预约；停用会议室不可新预约，已有预约仍可查询与取消。

### 1.2 `meeting_booking` 预约记录表

| 列 | 类型 | 约束/说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT |
| `booking_no` | VARCHAR(32) | NOT NULL，唯一键 `uk_meeting_booking_no`，格式 `MB-yyyyMMdd-8位大写十六进制` |
| `room_id` | BIGINT UNSIGNED | NOT NULL，外键 `fk_meeting_booking_room` → `meeting_room(id)` |
| `title` | VARCHAR(100) | NOT NULL，1–100 字符 |
| `purpose` | VARCHAR(500) | NULL，会议说明/用途 |
| `attendee_count` | INT UNSIGNED | NULL，CHECK 1–500，且不超过会议室容量 |
| `organizer_id` | BIGINT UNSIGNED | NOT NULL，预约人用户 ID |
| `organizer_name` | VARCHAR(64) | NOT NULL，创建时显示名快照（`real_name`，空则 `username`） |
| `start_time` | DATETIME | NOT NULL，预约开始时间（含） |
| `end_time` | DATETIME | NOT NULL，预约结束时间（不含），CHECK `end_time > start_time` |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `BOOKED`，CHECK `BOOKED/CANCELLED` |
| `cancelled_at` | DATETIME | NULL；CHECK `status='BOOKED' OR cancelled_at IS NOT NULL` |
| `cancelled_by` | BIGINT UNSIGNED | NULL，取消操作人 |
| `cancel_reason` | VARCHAR(200) | NULL，可选取消原因 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL` / `updated_by NULL` |
| `created_at` / `updated_at` | DATETIME | NOT NULL，`updated_at` ON UPDATE |

索引：`idx_meeting_booking_room_time(room_id, status, start_time, end_time)`、`idx_meeting_booking_organizer(organizer_id, start_time)`、`idx_meeting_booking_start(status, start_time)`。

## 2. 冲突与并发口径

- **冲突判定**：同一会议室、仅 `status='BOOKED'` 的预约按半开区间 `[start_time, end_time)` 判断；满足 `existing.start_time < newEnd AND existing.end_time > newStart` 即冲突，返回 `409/40900`，错误消息包含冲突时段（如 `该时间段与已有预约冲突（09:00-10:00），请选择其他时间`）。
- **相邻端点允许**：前一场结束时间等于后一场开始时间（如 09:00–10:00 与 10:00–11:00）不冲突。
- **取消释放时段**：已取消预约不占用时段；再次取消幂等返回当前预约。
- **并发防超订**：创建预约事务先对 `meeting_room` 行执行 `SELECT ... FOR UPDATE`（`selectRoomByIdForUpdate`），再执行带 `FOR UPDATE` 的冲突查询（`selectConflictingBooking`）。在 MySQL REPEATABLE READ 下，仅靠普通快照读无法阻止两个并发事务同时判定“无冲突”，双锁配合把同一会议室的创建串行化；`MeetingBookingMapper.xml` 中 `selectConflictingBooking` 末尾的 `FOR UPDATE` 为关键修复，不可删除。
- **不变量**：服务层校验通过后在同一事务插入预约；`booking_no` 唯一键冲突（极低概率随机重复）返回 `409/40900`「预约号生成冲突，请重试」。
- **时间精度**：服务端统一 `LocalDateTime.now().withNano(0)` / 入参 `withNano(0)`，与 MySQL `DATETIME` 秒精度一致。

## 3. 接口与权限

接口前缀 `/api/v1`，全部需要 Bearer 访问令牌。OpenAPI 版本升至 `v0.16.0`。6 个按钮权限（种子留 Task10.2）：

| 权限标识 | 用途 |
|---|---|
| `collaboration:meeting:room:list` | 查询可用会议室、会议室详情与指定日期占用时段 |
| `collaboration:meeting:room:manage` | 管理端查询全部会议室、新建/更新/启停会议室；也允许查询详情与占用时段 |
| `collaboration:meeting:booking:list` | 查询预约分页与详情（默认仅本人；查看他人需 `booking:manage`） |
| `collaboration:meeting:booking:manage` | `scope=ALL` 查看全部预约、查看/取消他人预约 |
| `collaboration:meeting:booking:create` | 创建会议室预约 |
| `collaboration:meeting:booking:cancel` | 取消本人预约（取消他人需另行具备 `booking:manage`） |

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/meeting-rooms` | `room:list` 或 `room:manage` | 启用会议室列表；`keyword`（≤64）匹配名称/位置/设备；按 `sort_order ASC, id ASC` | 否 |
| `GET /api/v1/meeting-rooms/manage` | `room:manage` | 全部会议室（含停用）列表；过滤与排序同上 | 否 |
| `GET /api/v1/meeting-rooms/{id}` | `room:list` 或 `room:manage` | 会议室详情；不存在 `404/40400` | 否 |
| `GET /api/v1/meeting-rooms/{id}/availability?date=yyyy-MM-dd` | `room:list` 或 `room:manage` | 指定自然日占用时段；只返回 `BOOKED`，条件 `start_time < 次日 00:00 AND end_time > 当日 00:00`，按开始时间升序；返回会议室快照与 `bookings[]` | 否 |
| `POST /api/v1/meeting-rooms` | `room:manage` | 新建会议室；状态缺省 `ENABLED`，排序缺省 0；名称重复 `409/40900`「会议室名称已存在」 | 是（会议室管理 / 新建会议室 / CREATE） |
| `PUT /api/v1/meeting-rooms/{id}` | `room:manage` | 更新会议室资料/排序/启停（快捷启用/停用复用）；`status` 为空保持原状态、`sortOrder` 为空保持原值；名称与其他会议室重复 `409/40900` | 是（会议室管理 / 更新会议室 / UPDATE） |
| `GET /api/v1/meeting-bookings` | `booking:list` | 分页查询；`page` 默认 1（≥1）、`size` 默认 10（1–100）、`scope=MINE`（缺省）或 `ALL`（需 `booking:manage`，否则 `403/40300`）、`roomId`、`status=ALL/BOOKED/CANCELLED`、`keyword`（≤64，匹配编号/主题/说明/预约人/会议室）、`date`（匹配 `start_time` 所在自然日）；按 `start_time DESC, id DESC` | 否 |
| `GET /api/v1/meeting-bookings/{id}` | `booking:list` | 预约详情；仅预约人本人或 `booking:manage` 可查看，否则 `403/40300`；不存在 `404/40400` | 否 |
| `POST /api/v1/meeting-bookings` | `booking:create` | 创建预约；请求体 `{roomId, title, purpose?, attendeeCount?, startTime, endTime}`；返回预约视图（含会议室名称/位置/容量与预约人快照） | 是（会议室预约 / 创建会议室预约 / CREATE） |
| `POST /api/v1/meeting-bookings/{id}/cancel` | `booking:cancel` | 取消预约；请求体可选 `{reason?}`（≤200）；仅本人或 `booking:manage`；已取消幂等返回；成功写入 `cancelledAt/cancelledBy/cancelReason` 并释放时段 | 是（会议室预约 / 取消会议室预约 / UPDATE） |

**请求字段约束（`SaveMeetingRoomRequest`）**

- `name` 必填（trim 后 1–64）；`location` 必填（1–128）；`capacity` 必填（1–500）；`equipment` 可选 ≤255；`description` 可选 ≤500；`status` 可选 `ENABLED/DISABLED`（忽略大小写，规范化大写）；`sortOrder` 可选 `-9999–9999`。空白可选字段存 `null`。

**创建预约业务校验（`MeetingBookingService`）**

- 操作人必须为启用且未删除用户（否则 `401/40100`）。
- `roomId` 正整数；`title` trim 后 1–100；`purpose` ≤500；`attendeeCount` 可选 1–500；`startTime/endTime` 必填且 `endTime > startTime`；开始时间必须晚于当前时间；单次时长（`Duration.between`）不超过 12 小时。
- 会议室不存在 `404/40400`；停用 `409/40900`「会议室已停用，暂不可预约」；参会人数超过当前容量 `400/40000`（消息含容量）；时段冲突 `409/40900`。
- 时区口径：请求与响应中的 `LocalDateTime` 均按服务器本地时间（Asia/Shanghai）解释，不携带偏移量。

**主要响应结构**

- `MeetingRoomView`：`id, name, location, capacity, equipment, description, status, sortOrder, createdAt, updatedAt`。
- `MeetingRoomAvailability`：`roomId, roomName, location, capacity, equipment, roomStatus, date, bookings[{id, bookingNo, title, organizerName, startTime, endTime}]`。
- `MeetingBookingView`：`id, bookingNo, roomId, roomName, roomLocation, roomCapacity, title, purpose, attendeeCount, organizerId, organizerName, startTime, endTime, status, cancelledAt, cancelledBy, cancelReason, createdAt, updatedAt`。

## 4. 后端实现索引

- 迁移：`backend/oa-boot/src/main/resources/db/migration/V10__init_meeting_booking.sql`
- 领域模块 `oa-collaboration`（`com.oa.collaboration.meeting`）：
  - `entity/MeetingRoom.java`、`MeetingBooking.java`
  - `dto/MeetingRoomCommand.java`、`MeetingRoomView.java`、`MeetingBookingSlot.java`、`MeetingRoomAvailability.java`、`MeetingBookingCommand.java`、`MeetingBookingView.java`
  - `mapper/MeetingRoomMapper.java`、`MeetingBookingMapper.java`、`MeetingUserRow.java`、`MeetingBookingRow.java`；XML `resources/mapper/meeting/MeetingRoomMapper.xml`、`MeetingBookingMapper.xml`
  - `service/MeetingConstants.java`、`MeetingRoomService.java`、`MeetingBookingService.java`
- 接口层 `oa-boot`：
  - `controller/MeetingRoomController.java`（6 接口）、`MeetingBookingController.java`（4 接口，含 `RbacQueryService.hasPermission` 判断 `booking:manage`）
  - `dto/meeting/SaveMeetingRoomRequest.java`、`CreateMeetingBookingRequest.java`、`CancelMeetingBookingRequest.java`
  - `config/OpenApiConfig.java`（`v0.16.0`）
- 测试：
  - `oa-boot/src/test/java/com/oa/collaboration/meeting/service/MeetingServiceTest.java`（15 项：房间校验/唯一名/更新/占用查询、预约时间与时长/容量/停用/冲突/相邻时段/取消幂等/权限/分页参数）
  - `oa-boot/src/test/java/com/oa/boot/it/MeetingRoomHttpIT.java`（4 项真实 HTTP IT：OpenAPI `v0.16.0` 与 V10 契约、房间 CRUD 与权限/日志、预约冲突/相邻/取消释放、列表权限与参数校验）

## 5. 前端实现

- 路由与导航：`router/menuRegistry.ts` 新增 `meetings/index`、`meeting-rooms/index` → `MeetingRoomView.vue`；`layouts/navigation.ts` 增加 `CalendarDays` 图标映射，动态菜单可落到 `/meetings`。
- API：`src/api/meetings.ts`（类型 + 10 个函数，`AbortSignal` 透传；空筛选与 `ALL` 省略；取消原因可选），由 `src/api/index.ts` 导出。
- 展示逻辑：`src/components/meetings/meeting-presenter.ts`（权限计算、状态文案与 tone、日期/时间格式化、预约冲突/权限/错误消息判定、表单校验与 payload 转换）。`capacity`、`sortOrder`、`attendeeCount` 接受 `string | number`，兼容 `<input type="number">` 的 Vue `v-model` 自动数字转换（真实浏览器回归修复，避免 `.trim is not a function`）。
- 组件：`MeetingPagination.vue`、`MeetingBookingModal.vue`（预约表单 + 当日占用列表 + 409 服务端错误横幅，提交失败保留表单）、`MeetingRoomModal.vue`（新建/编辑复用）。
- 页面：`src/views/MeetingRoomView.vue`，复用 `GlassSurface`、`MagneticButton`、`SpringModal`、`FluidTabs`、`useToast`：
  - **预约会议室**：启用会议室卡片（名称/位置/容量/设备）、关键字查询与重置、按日期查看占用，打开弹窗预约；409 冲突在弹窗内红色提示并保留输入；成功 Toast 并刷新占用。
  - **我的预约**：分页列表、状态筛选（全部/已预约/已取消）、关键字查询、详情弹窗、取消弹窗（可选原因，提交后刷新列表并提示「预约已取消」）。
  - **管理**（`room:manage`）：全部会议室管理（新建、编辑、快捷启用/停用）；（`booking:manage`）全部预约分页、状态筛选与取消他人预约。
  - 权限：任一会议室/预约权限才展示页签；仅菜单无功能权限显示「暂无可访问的会议室功能」空态；无权限不发起对应请求；加载骨架/失败重试/空态；390px 单列无横向溢出；暗色令牌；`prefers-reduced-motion` 降级由设计系统统一提供。
- 测试：
  - `src/components/meetings/__tests__/meeting-presenter.spec.ts`（11 项，含数字输入兼容回归）
  - `src/components/meetings/__tests__/MeetingRoomView.spec.ts`（9 项：预约与日期切换、409 冲突表单保留、加载失败重试、关键字重置、我的预约筛选/详情/取消/空态、管理端全部预约/取消与会议室新建编辑启停、仅会议室管理权限、无权限空态）

## 6. 验证结果（2026-12-25）

- 后端全量 `.\mvnw.cmd -B clean verify`：7 模块 BUILD SUCCESS，单元测试 **289/289 PASS**（原 274 + `MeetingServiceTest` 15），生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 后端真实 `*IT`（MySQL 8.4.13 + Redis 7.4.12 + MinIO）：15 个测试类 **84/84 PASS**（`MeetingRoomHttpIT` 4 + 既有 14 类 80）；10 个既有 `*HttpIT` 的 17 处 OpenAPI 版本断言由 `v0.15.0` 同步至 `v0.16.0`。
- 前端：`pnpm type-check` exit 0；`pnpm test` **21 个测试文件 152/152 PASS**（原 19 文件 132 + `MeetingRoomView.spec.ts` 9 + `meeting-presenter.spec.ts` 新增 1 + 新增 presenter 10 等，合计 +20）；`pnpm build` exit 0（`MeetingRoomView` 分包 JS 56.76 kB / gzip 14.59 kB）。
- 真实浏览器 E2E（`oa-boot` jar + JDK 25 + MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP，临时 19300–19399 段 RBAC/账号/会议室，13 张临时截图后删除）：**19/19 步骤 PASS**，pageErrors=0，唯一 consoleError 为预期 409 网络日志，无其他 API 4xx/5xx。覆盖：
  1. 预约人甲仅见「预约会议室/我的预约」，停用会议室 19312 不出现；
  2. 创建 09:00–10:00「晨会同步」成功并展示占用；
  3. 09:30–10:30 冲突请求返回 409，弹窗红色横幅可见且表单/标题保留；
  4. 改为 10:00–11:00 相邻时段成功；
  5. 「我的预约」2 条、筛选 CANCELLED 空态与重置；
  6. 详情查看与取消（原因「会议改期」）成功，状态与取消原因展示、按钮隐藏；
  7. 返回预约页，已取消时段释放、10:00–11:00 仍在；
  8. 切换日期刷新显示「当日暂无已占用时段」；
  9. 会议管理员 3 页签、全部预约筛选/重置、取消他人预约成功；
  10. 新建「竹影会议室」、编辑回填与改名改容量、快捷停用（预约页仅剩 2 间）、快捷启用（恢复 3 间）；
  11. 仅菜单无功能权限账号显示空态且无页签；
  12. 390×844 预约页与我的预约页 `scrollWidth=clientWidth=390` 无横向溢出；
  13. 暗色主题 body/card/text 令牌生效；
  14. 网络/运行时检查仅预期 409。
- 清理：临时服务与 Edge 停止，8080/5173/9333 空闲；MySQL 的 `meeting_booking`、`meeting_room`、19300–19399 段 RBAC/角色菜单/用户角色/菜单/用户/角色/部门、`sys_oper_log`（E2E 用户/会议室）、`sys_login_log` 临时账号全部删除并复核为 0；Redis `oa:auth:*` 28 键删除；`deploy` 下 `docker compose --env-file .env down` 完成（命名卷保留）；`.tmp-task72/`（脚本、SQL、Edge profile、13 张截图、日志）与 `meeting-it.log` 删除。

## 7. 已知限制与后续

- 菜单与 6 个按钮权限种子未初始化，留 Task10.2；真实部署需下发 `/meetings` 菜单（`component=meetings/index`）与对应按钮权限。
- 会议预约不触发审批流、不发送站内信/SSE 邀请；持久化消息中心 `msg_message` 仍不在范围。
- 时间按服务端本地时区解释，未做跨时区转换；不提供周期预约、候补、签到与会议室图片。
- 并发安全依赖 MySQL InnoDB 行锁；若未来改为无事务或非 MySQL 数据库，需要以唯一约束/分布式锁等方案重新保证同一会议室并发创建互斥。