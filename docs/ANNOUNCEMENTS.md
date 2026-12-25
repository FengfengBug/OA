# OA 公告通知与已读/未读统计说明（Task7.1）

> 适用版本：Task7.1（2026-12-25），OpenAPI `v0.15.0`，Flyway `V9__init_announcement.sql`。
> 相关文档：`docs/API.md` §4.26 / §7.21、`docs/ER.md` §3.24–3.25、`docs/NOTIFICATIONS.md`、`docs/PROGRESS.md` Task7.1 执行记录。

## 1. 目标与范围

Task7.1 实现企业 OA 的**公告中心**：公告草稿、编辑、发布、下架、删除草稿，面向全体启用用户的公告阅读、已读/未读标记与一键已读，以及管理端的已读/未读统计与接收人明细；公告发布后复用 Task6.5 的 SSE 通道向在线用户发送 `ANNOUNCEMENT_PUBLISHED` 实时提醒。

明确不在本任务范围：

- 不实现持久化站内消息中心 `msg_message`、全量消息已读落库、邮件/短信渠道（留后续任务）。
- 不新增菜单/按钮权限种子数据（留 Task10.2）；本任务只定义 7 个按钮权限标识并在真实浏览器验收中使用临时 RBAC 种子。
- 不实现富文本/附件/图片公告，正文为纯文本（1–20000 字符）。

## 2. 数据模型（Flyway V9）

迁移脚本：`backend/oa-boot/src/main/resources/db/migration/V9__init_announcement.sql`。

### 2.1 `cms_notice` 公告主表

- 核心字段：`id`、`notice_no`（`AN-yyyyMMdd-8位大写十六进制`，唯一）、`title`（≤150）、`category`（`NOTICE/POLICY/ACTIVITY/SYSTEM`）、`priority`（`NORMAL/IMPORTANT/URGENT`）、`pinned`、`summary`（≤255，可空）、`content`（MEDIUMTEXT，1–20000）、`status`（`DRAFT/PUBLISHED/WITHDRAWN`）、`publisher_id/publisher_name`（创建时快照）、`published_at/withdrawn_at/withdrawn_by/withdraw_reason`、`deleted`（逻辑删除）、审计四列 `created_by/updated_by/created_at/updated_at`。
- 索引：`uk_cms_notice_no(notice_no)`；`idx_cms_notice_feed(status, deleted, pinned, published_at)`（阅读排序）；`idx_cms_notice_publisher(publisher_id, created_at)`；`idx_cms_notice_created(deleted, created_at)`。
- 约束：分类/优先级/置顶/状态/删除枚举、标题与正文字符长度、`status = 'DRAFT' OR published_at IS NOT NULL` 等 8 个 CHECK 约束。

### 2.2 `cms_notice_read` 已读回执表

- 字段：`id`、`notice_id`、`user_id`、`read_at`（DATETIME，秒精度）。
- 唯一键 `uk_cms_notice_read_notice_user(notice_id, user_id)` 保证单用户单公告只有一条首次已读回执；普通索引 `idx_cms_notice_read_user(user_id, read_at)`；外键 `fk_cms_notice_read_notice` 指向 `cms_notice(id)`，`ON DELETE CASCADE`。

## 3. 后端设计

### 3.1 模块与分层

- 领域模块 `oa-collaboration`（`com.oa.collaboration.notice`）：
  - `entity/Announcement`、`AnnouncementRead`
  - `dto/*`：`AnnouncementCommand`、`AnnouncementSummary`、`AnnouncementDetail`、`AnnouncementManageSummary`、`AnnouncementOverview`、`AnnouncementReadResult`、`AnnouncementReadAllResult`、`AnnouncementStats`、`AnnouncementRecipient`
  - `mapper/*` 与 `resources/mapper/notice/*.xml`：分页/排序/筛选、带状态条件原子更新、已读统计、接收人分页与概览聚合
  - `event/AnnouncementPublishedEvent`、`service/AnnouncementConstants`、`service/AnnouncementService`
- Web 适配 `oa-boot`：
  - `controller/AnnouncementController`：13 个接口、`@PreAuthorize` 按钮权限、`@OperationLog` 操作日志、Bean Validation
  - `dto/announcement/SaveAnnouncementRequest`、`WithdrawAnnouncementRequest`
  - `notification/AnnouncementNotificationListener`：把发布事件翻译为 `NotificationDraft` 并调用 `RealtimeNotificationHub.publish`

### 3.2 状态机与原子更新

```
DRAFT（草稿）──发布──▶ PUBLISHED（已发布）──下架──▶ WITHDRAWN（已下架）
   │  编辑/逻辑删除（仅草稿）
   └── 删除后 deleted=1，不再出现在任何列表/详情/统计中
```

- 仅草稿可编辑、发布、删除；仅已发布可下架；非草稿编辑/发布/删除、非已发布下架返回 `409/40900`。
- 更新 SQL 均带前置状态与 `deleted=0` 条件，影响 0 行时返回 `409/40900`，避免并发重复发布/下架。
- `publishDraft` 原子写入 `status=PUBLISHED`、`published_at`、`updated_by/updated_at`，并在同事务为发布人写已读回执（`insertIgnore`）。
- 下架原因可选：`null`/空白归一化为 `null`，最长 200 字符。

### 3.3 创建/编辑校验与公告编号

- 标题：trim 后 1–150 字符；分类必填且必须属于 `NOTICE/POLICY/ACTIVITY/SYSTEM`；优先级缺省 `NORMAL`，可选 `NORMAL/IMPORTANT/URGENT`；`pinned` 缺省 `false`；摘要可空，trim 后空串存 `null`；正文 trim 后 1–20000 字符。
- `noticeNo = "AN-" + BASIC_ISO_DATE(yyyyMMdd) + "-" + 8 位大写十六进制`，数据库唯一键兜底。
- 列表摘要缺省时由正文截取 120 个 Unicode 码点并加省略号展示（管理端）；阅读端 `summary` 可空，前端按展示逻辑兜底。

### 3.4 已读与统计口径

- 已读标记 `POST /{id}/read`：仅 `PUBLISHED` 可标记（草稿/下架返回 `409/40900`）；已存在回执直接返回首次 `readAt` 且 `alreadyRead=true`；并发唯一键冲突时回读已有回执返回幂等结果。
- 一键已读 `POST /read-all`：`insertIgnore` 为当前用户补齐所有已发布公告的回执，返回 `{markedCount, unreadCount: 0}`。
- 概览：已发布总数、当前用户已读数（不超过总数）、未读数 = 总数 − 已读数、未读紧急公告数。
- 接收人范围：**当前启用且未删除的 `sys_user`**（`status=1 AND deleted=0`）。`totalRecipients = countActiveUsers()`，`readCount = min(totalRecipients, 该公告回执数)`，`unreadCount = totalRecipients - readCount`，`readRate = round(readCount / totalRecipients × 100, 2)`（`BigDecimal`，分母为 0 时 `0.00`）。
- 时间精度：MySQL `DATETIME` 为秒精度，`AnnouncementService` 统一使用 `private static LocalDateTime now() { return LocalDateTime.now().withNano(0); }`，DTO 以 UTC `Instant` 输出，确保首次 `markRead` 返回值与后续查询、统计严格一致。
- 接收人明细：仅列当前启用且未删除用户；支持 `readStatus=ALL/READ/UNREAD` 与关键词（用户名/姓名/部门名）；未读优先、已读按 `read_at DESC`。

### 3.5 权限与操作日志

7 个按钮权限（无新增种子）：

| 权限标识 | 覆盖接口 |
|---|---|
| `collaboration:announcement:list` | 阅读列表、概览、详情（与 manage 二选一）、标记已读、一键已读 |
| `collaboration:announcement:manage` | 管理列表、草稿/下架详情（与 list 二选一） |
| `collaboration:announcement:create` | 新建公告草稿 |
| `collaboration:announcement:update` | 编辑公告草稿 |
| `collaboration:announcement:publish` | 发布公告、下架公告 |
| `collaboration:announcement:delete` | 删除公告草稿 |
| `collaboration:announcement:stats` | 已读/未读统计、接收人明细 |

- 写接口均标注 `@OperationLog(module = "公告管理")`：新建公告草稿 `CREATE`、编辑公告草稿 `UPDATE`、发布公告 `UPDATE`、下架公告 `UPDATE`、删除公告草稿 `DELETE`；读接口不写操作日志。
- 无权限返回 `403/40300` 且不写操作日志；未认证 `401/40100`；参数/路径校验失败 `400/40001`；公告不存在/已删除或普通读者访问非已发布详情 `404/40400`。
- 详情接口若用户同时具备 `list` 与 `manage` 可读取任意状态公告；普通读者仅可读取 `PUBLISHED`。

### 3.6 SSE 公告实时通知

- 发布事务提交后 `afterCommit` 发布 `AnnouncementPublishedEvent`（`noticeId`、`noticeNo`、`title`、`summary`、`contentPreview` 160 码点、`category`、`priority`、`operatorId`、`operatorName`、`recipientUserIds`、`publishedAt`）。
- `AnnouncementNotificationListener` 翻译为 `NotificationDraft`：
  - `type = ANNOUNCEMENT_PUBLISHED`
  - `title = "新公告 · " + 标题（压缩空白并截断 32 码点，超长加 …；空标题回退“系统公告”）`
  - `description = 发布人 + " 发布了公告：" + 摘要或正文预览（压缩空白、截断 100 码点）；无内容时回退“发布了公告，点击查看详情。”`
  - `tone`：`URGENT → danger`、`IMPORTANT → warning`、其余 `info`
  - `businessKey = noticeNo`，`processInstanceId/processDefinitionKey/taskId/taskName = null`
  - `actionLabel = 查看公告`，`actionUrl = /announcements`
- 接收人：全部启用用户去重并**排除发布操作人**；单个用户投递异常仅记 warn 日志，不影响其他用户；通知复用 Task6.5 `RealtimeNotificationHub`（单实例内存通道、无持久化、2 分钟/50 条回放）。
- 浏览器刷新/断开 SSE 时，`GlobalExceptionHandler` 显式处理 `AsyncRequestNotUsableException`（仅记 debug），不再尝试向已提交的 `text/event-stream` 响应写 JSON。

## 4. HTTP API 摘要

统一前缀 `/api/v1/announcements`，全部需要 Bearer；完整字段与错误口径见 `docs/API.md` §4.26。

| # | 方法与路径 | 权限 | 说明 |
|---|---|---|---|
| 1 | `GET /announcements` | `list` | 已发布公告分页（`page/size/category/priority/readStatus/keyword`），置顶优先、发布时间倒序、id 倒序 |
| 2 | `GET /announcements/overview` | `list` | 当前用户已发布/已读/未读/未读紧急数 |
| 3 | `GET /announcements/{id}` | `list` 或 `manage` | 详情（正文 + `read/readAt`）；非已发布对无 manage 用户 404 |
| 4 | `POST /announcements/{id}/read` | `list` | 幂等标记已读，返回 `{noticeId, readAt, alreadyRead}` |
| 5 | `POST /announcements/read-all` | `list` | 全部标为已读，返回 `{markedCount, unreadCount}` |
| 6 | `POST /announcements` | `create` | 新建草稿（操作日志） |
| 7 | `PUT /announcements/{id}` | `update` | 编辑草稿（仅 DRAFT） |
| 8 | `POST /announcements/{id}/publish` | `publish` | 发布草稿（自动发布人已读 + afterCommit SSE） |
| 9 | `POST /announcements/{id}/withdraw` | `publish` | 下架已发布（可选 `{reason}` ≤200） |
| 10 | `DELETE /announcements/{id}` | `delete` | 逻辑删除草稿 |
| 11 | `GET /announcements/manage` | `manage` | 管理端分页（全部未删除公告 + 每条接收统计） |
| 12 | `GET /announcements/{id}/stats` | `stats` | 公告统计（草稿 409，下架可查） |
| 13 | `GET /announcements/{id}/readers` | `stats` | 接收人明细分页（`page/size/readStatus/keyword`） |

## 5. 前端设计

### 5.1 路由与菜单映射

- `frontend/src/router/menuRegistry.ts`：`collaboration/index` 与 `announcements/index` 均映射 `@/views/AnnouncementCenterView.vue`（兼容协同办公目录落地页与独立公告菜单组件键）。
- `frontend/src/layouts/navigation.ts`：导入并注册 `Megaphone` 图标。
- SSE Toast 动作 `actionUrl=/announcements` 由通知中心路由跳转；组件通过当前账号动态路由/权限展示公告中心能力，无 `list` 也无管理权限时显示无权限空态。

### 5.2 API 与 presenter

- `frontend/src/api/announcements.ts`：完整 TypeScript 类型与 13 个 API 函数；`listAnnouncementsApi`/`listAnnouncementReadersApi` 对 `ALL` 与空串筛选省略参数；`withdrawAnnouncementApi(id, reason)` 无原因发送 `{}`、有原因发送 `{reason}`；所有 GET 支持 `AbortSignal`；`api/index.ts` 统一导出。
- `frontend/src/components/announcements/announcement-presenter.ts`：`ANNOUNCEMENT_PERMISSIONS`、分类/优先级/状态/已读筛选选项、label/tone 映射、DTO 时间格式化、已读率百分比与进度条宽度、编辑表单空值/详情回填、表单校验（trim 后标题 1–150、摘要 ≤255、正文 1–20000，返回规范化 payload）、下架原因校验（≤200）、请求取消判定。

### 5.3 组件与页面

- `AnnouncementPagination.vue`：通用玻璃分页（上一页/下一页/页码信息），支持 `disabled` 与 testid 前缀。
- `AnnouncementDetailModal.vue`：公告详情弹窗（正文保留换行、元信息、已读状态、关闭）。
- `AnnouncementEditorModal.vue`：新建/编辑共用表单弹窗（标题、分类、优先级、置顶、摘要、正文；本地校验错误提示、提交中锁定、取消/关闭）。
- `AnnouncementStatsModal.vue`：统计卡片（总数/已读/未读/已读率 + 进度条）与接收人筛选（`ALL/READ/UNREAD`）、关键词搜索（防抖/分页）、已读/未读状态标签、加载/错误重试。
- `AnnouncementCenterView.vue`：
  - 顶部 hero 概览：已发布、已读、未读、未读紧急。
  - 顶栏 `FluidTabs` 切换「全部公告 / 公告管理」（仅具备管理权限时显示管理页签）；工具栏含刷新、「全部标为已读」（仅 `list` 且未读 > 0 时显示）、「新建公告」（`manage + create`）。
  - 阅读端：已读筛选/关键词/分类/优先级、卡片列表（置顶/重要/紧急/已读标识）、分页、空态/骨架/错误重试；打开未读已发布公告自动 `markRead` 并刷新概览与列表；「全部标为已读」直接调用接口并显示结果 Toast，刷新概览与列表。
  - 管理端：状态/分类/优先级/关键词筛选、管理卡片（状态、接收人数/已读数/未读数/已读率、权限与状态动作：草稿可编辑/发布/删除，已发布可下架/查看统计，已下架可查看统计）；新建/编辑弹窗、发布/下架/删除确认弹窗（下架原因可选校验）。
  - 响应式：≥ 768px 桌面布局，≤ 640px 单列，390px 下工具栏/卡片/弹窗无横向溢出；暗色令牌 `data-theme=dark` 生效；`prefers-reduced-motion` 降级；模态与按钮复用设计系统（`SpringModal`、`MagneticButton`、`GlassSurface`、`FluidTabs`、`ToastIsland`）。
- `ToastIsland.vue` 回归修复：关闭/展开/动作处理按 `data-toast-id` 定位队列中的 toast，避免退出动画 DOM 仍保留时 `current` 为空或指向下一条导致异常/误操作。

### 5.4 SSE 公告提醒交互

- 通知中心（Task6.5 `stores/notifications.ts` + `AppShell.vue`）收到 `ANNOUNCEMENT_PUBLISHED` 后在 Dynamic Island Toast 显示「新公告 · 标题」、描述与「查看公告」动作按钮（8 秒自动消失）；点击动作跳转 `/announcements` 并清除该 Toast。
- 点击 Toast 动作后公告中心刷新列表即可看到新公告；未读状态与公告正文以 `GET /announcements`/详情接口为准，不依赖 Toast 是否在线。

## 6. 测试与验证

### 6.1 后端

- `AnnouncementServiceTest`（19 项）：校验/状态机/发布人已读/幂等已读/一键已读/概览/管理统计/接收人/时间精度/异常分支等。
- `AnnouncementNotificationListenerTest`（5 项）：通知类型/标题描述截断/tone 映射/接收人去重与排除操作人/投递异常隔离。
- `GlobalExceptionHandlerTest`（6 项，新增 1）：SSE 断连异常不再写 JSON。
- `AnnouncementHttpIT`（4 项）：真实 HTTP + MySQL/Redis 下的完整生命周期、权限/校验/审计/OpenAPI `v0.15.0`/V9 表结构契约及清理。
- 全量：`.\mvnw.cmd -B clean verify` → **274/274 PASS**；真实基础设施全量 `*IT`（14 类）→ **80/80 PASS**（`AnnouncementHttpIT` 4 + 既有 13 类 76）。

### 6.2 前端

- `frontend/src/api/__tests__/announcements.spec.ts`（4）：API 路径、参数省略、下架原因/取消信号。
- `frontend/src/components/announcements/__tests__/announcement-presenter.spec.ts`（6）：权限/枚举/时间/已读率/表单校验/回填。
- `frontend/src/components/announcements/__tests__/AnnouncementCenterView.spec.ts`（15）：阅读/管理双视图、自动已读、一键已读、筛选分页、新建/编辑/发布/下架/删除、统计弹窗、无权限/错误重试、SSE/路由集成等。
- 全量 `pnpm test`：19 文件 **132/132 PASS**；`pnpm type-check` 通过；`pnpm build` 通过。

### 6.3 真实浏览器 E2E（Edge headless CDP + Vite + 真实后端/MySQL/Redis/MinIO）

- 临时数据：19100–19199 段部门/角色/用户/菜单（经理 7 权限 + 目录/菜单、读者甲/读者乙仅 list），执行后全部清理。
- 结果：**60/60 断言 PASS、16 张截图、0 未捕获异常、0 `console.error`、0 浏览器错误日志、0 API 4xx-5xx**。
- 覆盖场景：
  1. 经理登录落地公告中心、空态、管理页签/新建按钮可见；
  2. 新建弹窗空提交本地校验；填写标题/分类/优先级/置顶/摘要/正文创建草稿，Toast、管理卡片草稿/置顶/重要标识；
  3. 编辑草稿回填与保存、发布确认弹窗、发布后状态/接收人 3/已读 1/已读率 33.33%、编辑按钮隐藏、下架/统计按钮显示；
  4. 统计弹窗 total=3/read=1/unread=2/rate=33.33%，接收人 3 行，UNREAD 筛选 2 行，关键词“验收读者甲”命中 1 行；
  5. 读者甲登录仅阅读视图（无管理页签/新建按钮），概览未读 1；打开未读详情自动已读、正文可见、概览 read=1/unread=0、全部已读按钮隐藏；
  6. 读者乙一键全部已读 Toast、unread=0、全部卡片已读；
  7. 经理 API 创建并发布紧急公告（校验 noticeNo 格式）；读者乙页面收到 SSE Toast（标题“新公告 · 紧急：系统维护通知”、含“查看公告”）；点击动作跳转 `/announcements` 且 Toast 消失，刷新后列表显示 2 张已发布公告卡片（紧急公告未读）；
  8. 经理填写下架原因下架公告并校验状态/操作按钮；创建临时草稿并删除；
  9. 读者全读后经理查看统计显示 100.00%；
  10. 390×844 暗色 `data-theme=dark` 下管理/阅读/统计弹窗/编辑弹窗无横向溢出并截图；离线/错误/异常审计全为 0。

### 6.4 常用命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
.\backend\mvnw.cmd -B clean verify
# 启动 deploy 下 MySQL/Redis/MinIO 并加载 deploy/.env 对应 OA_* 环境变量后：
.\backend\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
cd frontend
pnpm type-check
pnpm test
pnpm build
```

## 7. 已知限制与后续任务

- `msg_message` 持久化站内消息中心未实现；`ANNOUNCEMENT_PUBLISHED` 仅作实时提醒，离线用户从公告中心重新读取未读公告。
- 菜单与 7 个按钮权限种子留 Task10.2；真实部署需在角色中授予 `collaboration:announcement:*` 并配置公告中心菜单（组件键可为 `collaboration/index` 或 `announcements/index`）。
- 统计接收人分母为当前启用未删除用户实时口径：用户启停会改变历史公告的总接收人数、未读数和已读率；下架公告保留统计但不再进入阅读列表且不可再新增已读。
- 已读/发布时间为秒精度，若未来改为毫秒需迁移列类型并调整服务层 `withNano(0)` 与测试。
- SSE 通知中心为单实例 JVM 内存通道（回放 2 分钟/50 条），多实例部署需替换为 Redis Pub/Sub 或外部消息中间件。
- 集成测试 `AnnouncementHttpIT`（19000–19099 段临时权限/数据）与 E2E（19100–19199 段临时权限/数据）使用不同段，执行前需清理临时数据，避免 `sys_menu.permission` 唯一约束冲突。