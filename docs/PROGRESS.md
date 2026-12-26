# 项目进度

- 当前阶段：Task10 部署与演示
- 当前子任务：Task10.2（含追加交付：桌面单 JAR 封装）
- 状态：已完成待审批
- 最近更新：2026-12-26 11:20
- 仓库：https://github.com/FengfengBug/OA （分支 `main`，远程 `origin`）
- 技术基线（2026-12-23 经用户批准）：Java 25 LTS（Temurin 25.0.5.1+2）· Spring Boot 4.2.1 · MyBatis-Plus 3.5.19 · Flowable 8.0.0 · Knife4j 5.0.0 · Maven Wrapper 3.9.16；前端 Vue 3.5.48 · Vite 8.4.5 · Pinia 4.1.1 · Vue Router 5.7.6 · TypeScript 6.0.3 · Lenis 1.3.32；基础设施 MySQL 8.4.13 · Redis 7.4.12 · MinIO（pgsty/minio `RELEASE.2026-08-04T00-00-00Z`）
- 已完成子任务：
  - [x] Task1.1 环境审计与文档落盘
  - [x] Task1.2 创建后端 Maven 多模块骨架（Java 25 LTS + Spring Boot 4.2.1），健康检查 `/api/v1/health`
  - [x] Task1.3 创建前端 Vue3 + Vite + TS + Pinia + Router 骨架，能启动并显示 App Shell 占位
  - [x] Task1.4 编写 `deploy/docker-compose.yml`（MySQL 8.4、Redis 7.4、MinIO）与 `.env.example`，验证容器启动与连通性
  - [x] Task1.5 接入 Flyway、MyBatis-Plus、Knife4j、统一返回与全局异常，提交 `docs/BASELINE_VERIFICATION.md` 基线验证报告
  - [x] Task2.1 建立设计令牌：暗/亮主题、玻璃变量、圆角、字体、动效变量（`src/design-system/tokens.css` + `theme.ts`，首屏无闪烁主题初始化）
  - [x] Task2.2 实现基础组件：`GlassSurface`、`MagneticButton`、`SpringModal`、`FluidTabs`、`ToastIsland`、`ApprovalCard`，统一从 `src/design-system/index.ts` 导出
  - [x] Task2.3 接入 Lenis 阻尼滚动（`lerp 0.09` / `wheelMultiplier 0.9`）与 `prefers-reduced-motion` 降级，表格/表单/弹窗正文内部滚动不被劫持
  - [x] Task2.4 实现 App Shell：悬浮玻璃侧边栏、悬浮玻璃顶栏、⌘K / Ctrl K 命令面板、Dynamic Island 通知容器、主题切换与移动端抽屉导航
  - [x] Task2.5 创建设计系统展示页 `/design-system`，集中演示令牌与六大基础组件，完成视觉/交互验证并输出 5 张截图与 1 段交互录屏
  - [x] Task3.1 设计并迁移用户、部门、角色、菜单及关联表（Flyway V2 六表 + `docs/ER.md`）
  - [x] Task3.2 实现 JWT 登录、Spring Security 鉴权、刷新/登出
  - [x] Task3.3 实现动态菜单/路由与按钮权限（实时 RBAC 查询、登录页/路由守卫/动态侧栏、v-permission、`/system/access` 验证页）
  - [x] Task3.4 实现数据权限拦截器（本人/本部门/本部门及下级/全公司；`@DataPermission` + MyBatis-Plus `DataPermissionInterceptor` + 真实 MySQL 集成验证）
  - [x] Task3.5 实现登录日志与操作日志 AOP；完成权限测试（Flyway V3 两表、登录日志链路、`@OperationLog` 切面与递归脱敏、日志分页查询 API、`PermissionHttpIT` 10/10 + `DataPermissionMysqlIT` 12/12）
  - [x] Task4.1 集成 Flowable 8.0.0，初始化 39 张 `ACT_*` 表，验证与 Spring Boot 4.2.1 + Java 25 + MySQL 8.4.13 兼容（无需回退 4.1.4；`FlowableDatabaseConfig` 修复同实例多库 catalog 误判；`FlowableIntegrationIT` 2/2、全量单测 65/65、全量集成 24/24、全新空库实测通过）
  - [x] Task4.2 实现流程定义管理：BPMN XML 部署（服务端资源名/事务回滚/安全 XML）、版本列表、启用/挂起（按定义版本、幂等、不影响已有实例）、分页列表（key/name/status 过滤与排序），新增 `WorkflowDefinitionController` 5 个接口与 3 个按钮权限（`workflow:definition:list/deploy/update`）、操作日志；无新增 Flyway 迁移；单测 85/85、全量集成 31/31
  - [x] Task4.3 实现统一 `WorkflowService`（启动、同意、驳回、撤回、转办、加签、催办、委派）：`oa-workflow` 领域服务 + SPI 端口 + `oa-boot` 适配（JWT 操作人、启用用户目录、Redis 锁/幂等）+ `WorkflowExecutionController` 8 个接口与 8 个按钮权限、操作日志；OpenAPI v0.6.0；无新增 Flyway 迁移；单测 108/108、全量集成 38/38
  - [x] Task4.4 实现工作流运行期查询与抄送：`WorkflowQueryService` + `WorkflowQueryController` 4 个分页查询（待办/已办/我发起/抄送我的，分页、条件过滤、当前用户数据隔离）+ `WorkflowExecutionController` 抄送接口 `POST /instances/{processInstanceId}/cc`（锁/幂等/评论持久化）；待办覆盖委派 `PENDING` 与加签参与人，已办覆盖加签中间同意与委派退回；OpenAPI v0.7.0；无新增 Flyway 迁移；单测 110/110、全量集成 43/43
  - [x] Task4.5 实现 `businessKey` 业务绑定、流程变量快照与审批记录落库：Flyway V4 三表（`wf_business_binding`、`wf_process_variable`、`biz_approval_record`）+ `WorkflowTrackingService` + 实体/Mapper；启动支持可选 `businessType` 并写入绑定/变量/`START` 记录；全部命令（同意/驳回/撤回/转办/加签/委派/催办/抄送）同事务写审批记录并流转绑定状态；我的已办切换为审批记录 SQL 分页；新增 `GET /api/v1/workflow/business-bindings/{businessKey}`（`workflow:binding:query`）；OpenAPI v0.8.0；单测 117/117、全量集成 47/47
  - [x] Task4.6 实现流程图节点状态与流转记录 API：新增 `WorkflowDiagramService` 与 5 个 DTO（`WorkflowDiagram/DiagramNode/DiagramEdge/WorkflowTransitions/TransitionRecord`），`WorkflowTrackingService.listApprovalRecords`；新增 `GET /api/v1/workflow/instances/{processInstanceId}/diagram`（节点 `NOT_STARTED/ACTIVE/COMPLETED/TERMINATED`、访问次数/办理人/耗时、连线 `TAKEN/NOT_TAKEN`/条件表达式/默认分支/流转次数）与 `GET /api/v1/workflow/instances/{processInstanceId}/transitions`（审批时间线与模型节点名解析），共用 `workflow:instance:diagram` 只读权限；OpenAPI v0.9.0；无新增 Flyway 迁移；单测 128/128（新增 `WorkflowDiagramServiceTest` 6 项）、全量集成 50/50（新增 `WorkflowDiagramHttpIT` 3 项）
  - [x] Task5.1 实现 `form_definition` JSON 与前端动态表单渲染器：Flyway V5 `wf_form_definition`（JSON 列、版本唯一键与状态 CHECK）+ `FormSchemaValidator` 严格校验/规范化 + `FormDefinitionService`（草稿版本递增、发布归档/幂等/回滚、已发布查询）+ `FormDefinitionController` 5 个接口与 `business:form:list/create/publish` 权限、操作日志；OpenAPI v0.10.0；前端动态表单引擎（9 种控件、条件可见性、运行时校验、payload 转换）+ `DynamicFormRenderer.vue` + `api/forms.ts` + `DynamicFormLabView.vue`（`applications/index`、`forms/index`）；单测 147/147（新增 19 项）、全量集成 54/54（新增 `FormDefinitionHttpIT` 4 项）、前端 Vitest 14/14、`type-check` 与 `build` 通过
  - [x] Task5.2 实现请假申请：Flyway V6 三表（`leave_balance` 年假余额、`biz_leave_apply` 主表、`biz_leave_apply_detail` 明细表）+ `LeaveDateCalculator` 工作日/时段/销假计算 + `LeaveApplicationService`（主子表落库、年假原子冻结/恢复、幂等重放、流程启动、销假）+ `LeaveApplicationController` 5 个接口与 `business:leave:list/create/cancel` 权限、数据权限、操作日志 + `leaveFlow` BPMN 模板（≤3 天部门负责人审批，>3 天增加总经理审批）；OpenAPI v0.11.0；单测 168/168（新增 21 项）、全量集成 59/59（新增 `LeaveApplicationHttpIT` 5 项）
  - [x] Task5.3 实现报销申请：Flyway V7 三表（`biz_expense_apply` 主表、`biz_expense_item` 明细子表、`biz_expense_invoice` 发票元数据）+ `ExpenseAmountCalculator` 金额规范化/汇总 + `ExpenseInvoiceService`（MinIO 上传/下载/删除、扩展名+魔数+大小+数量校验）+ `ExpenseApplicationService`（主子表落库、发票原子绑定、审批人解析、幂等重放、流程启动）+ `ExpenseApplicationController` 6 个操作（5 路径）与 `business:expense:list/create` 权限、数据权限、操作日志 + `expenseFlow` BPMN 模板（部门负责人审批，>5000 增加财务会签）；`MinioProperties`/`MinioExpenseInvoiceStorage`（`io.minio:minio:9.0.4` + `okhttp-jvm:5.5.1`）；OpenAPI v0.12.0；单测 190/190（新增 27 项）、全量集成 65/65（新增 `ExpenseApplicationHttpIT` 6 项，真实 MinIO）
  - [x] Task5.4 实现采购/用印申请：Flyway V8（`wf_process_variable` 类型 CHECK 扩展 `LIST`；`biz_purchase_apply` 采购主表、`biz_purchase_item` 采购明细、`biz_seal_apply` 用印表）+ `PurchaseApplicationService`/`SealApplicationService`（采购数量×单价行金额与汇总、用印六类印章与日期/份数校验、归档编号预留、审批人解析、幂等重放、流程启动）+ `PurchaseApplicationController`/`SealApplicationController` 各 3 个接口（6 路径）与 `business:purchase:list/create`、`business:seal:list/create` 权限、数据权限、操作日志 + `purchaseFlow`/`sealFlow` BPMN（部门负责人 → 财务并行多实例会签全员同意 → 金额严格大于 50000 追加总经理）+ `WorkflowService` 支持 `List<String>` 流程变量 + `FlowableMultiInstanceConfig` 关闭并行多实例异步离开修复会签并发乐观锁；OpenAPI v0.13.0；单测 219/219（新增 31 项）、全量集成 71/71（新增 `PurchaseSealApplicationHttpIT` 6 项）
  - [x] Task5.5 实现审批回调监听器：`WorkflowProcessEndedEvent` 终态事件 + `WorkflowService` 终态同步发布（启动即结束/审批全部通过/驳回终止/撤回，非终态不发布）+ `WorkflowBusinessCallbackListener`（`@EventListener` + `@Transactional(MANDATORY)` 同事务分发）+ 四个业务处理器与条件更新 SQL（请假状态与年假余额结算/释放、报销状态且打款保持 `UNPAID`、采购/用印状态与审批通过归档时间 `archived_at`）；监听器异常整笔审批回滚且失败不占用幂等键，同幂等键可重试；无新增接口/Flyway 迁移（OpenAPI 保持 v0.13.0）；单测 239/239（新增 20 项回调单测并扩展 `WorkflowServiceTest` 至 26 项）、真实 `WorkflowBusinessCallbackHttpIT` 5/5、全量 HTTP IT 62/62、全量集成 76/76
  - [x] Task6.1 实现审批中心前端待办卡片流 + 批量列表模式切换：`ApprovalCenterView.vue` + `ApprovalCardStream`/`ApprovalBatchTable`/`ApprovalDetails`/`ApprovalPagination`/`approval-presenter` + `api/workflow.ts`，`ApprovalCard` 新增 `blur` prop、`ApprovalBatchTable` 新增 `selectable` prop；支持流程类型/业务标识/当前节点筛选（320ms 防抖 + URL 同步 + `AbortController` 防竞态）、卡片流 6 条/页与批量列表 10 条/页分页、J/K/Enter/Esc/X/Space 键盘交互、批量同意/驳回确认弹窗（列出所选任务/意见/危险警示，按序串行调用单条 `approve`/`reject` 并逐条生成 `Idempotency-Key`，部分失败汇总业务标识与原因、结果横幅 + Toast、刷新列表）、视图模式持久化 `oa.approvals.view-mode`、403 只读态/空状态/骨架/错误重试与 390px 移动端适配；后端无改动，无新增接口/权限/迁移（OpenAPI 保持 v0.13.0，Flyway V1–V8）；前端 `type-check` 通过、Vitest **37/37 PASS**（新增 23 项）、`build` 通过，真实后端 + Edge headless CDP E2E **48/48 PASS**
  - [x] Task6.2 实现审批抽屉：新增 `ApprovalDrawer.vue`/`approval-actions.ts`，扩展 `api/workflow.ts`（`targetNode` 透传 + `transfer`/`add-sign` + 幂等键前缀 `web-task-${action}-`），卡片流/批量列表新增「办理」入口；支持同意/驳回（终止流程或退回指定节点）/转办/加签四模式、常用语胶囊（4/4/3/3 条）、意见输入（≤1000 字）、权限与 `suspended`/委派/加签状态阻塞、只读态、前端校验（退回节点、目标用户、加签去重/人数/不能含办理人或自己）、提交中锁定与同 payload 幂等重试、语义 Toast 与列表刷新、桌面悬浮玻璃/≤560px 全屏抽屉；后端无改动，无新增接口/权限/迁移（OpenAPI 保持 v0.13.0，Flyway V1–V8）；前端 `type-check` 通过、Vitest **48/48 PASS**（7 个测试文件）、`build` 通过，真实后端 + Edge headless CDP E2E **41/41 PASS**
  - [x] Task6.3 实现流程时间线与 SVG 玻璃胶囊节点图：扩展 `api/workflow.ts` 接入 `GET /workflow/instances/{id}/diagram|transitions`（`AbortSignal` 透传与完整类型）；新增 `approval-flow.ts`、`WorkflowNodeGraph.vue`、`WorkflowTimeline.vue`、`ApprovalFlowPanel.vue`，修改 `ApprovalDrawer.vue`（`canViewFlow` 默认 `false`、正文顶部嵌入轨迹面板、桌面宽 560px）与 `ApprovalCenterView.vue`（`workflow:instance:diagram` 权限计算）；SVG 玻璃胶囊节点、渐变高光/rim/状态色、活动节点脉冲（reduced-motion 降级）、自绘图标、Bézier 实线/虚线箭头、条件/默认分支标签、Kahn 拓扑布局与回边兜底、`data-lenis-prevent` 横向滚动与活动节点自动入视口、时间线动作/结果/退回节点/评论、平行加载骨架/错误重试/abort、无权限不发请求；后端无改动，无新增接口/权限/Flyway 迁移（OpenAPI 保持 v0.13.0，Flyway V1–V8）；前端 `type-check` 通过、Vitest **72/72 PASS**（11 个测试文件）、`build` 通过，真实后端 + Edge headless CDP E2E **9/9 场景组 PASS（全部断言通过）**
- [x] Task6.4 发起申请动态表单页，分步渐进披露：`ApplicationStartView.vue` + `api/applications.ts` + `application-forms.ts` + `ApplicationItemsEditor.vue` + `ApplicationReview.vue`；`DynamicFormRenderer.vue` 向后兼容新增 `fieldKeys`/`hideHeader`；统一四类申请四步向导（选择类型→主信息→明细/补充→确认提交），步骤级与条件级渐进披露（请假交接说明、用印合同金额/相对方），报销/采购明细 1–50 条实时合计，摘要栏实时指标与审批路径预览，`business:<type>:create` 权限门控、同签名幂等重试、核对页与成功结果页、390px/暗色主题适配；后端无改动，无新增接口/权限/迁移（OpenAPI 保持 v0.13.0，Flyway V1–V8）；前端 `vue-tsc -b --force` 通过、Vitest **87/87 PASS**（13 个测试文件，新增 15 项）、`vite build` 通过，真实后端 + MySQL/Redis + Edge headless CDP E2E **全部场景 PASS（0 控制台错误）**，4 类申请真实落库并启动审批流程
  - [x] Task6.5 WebSocket/SSE 通知 + Dynamic Island 实时提醒：后端新增 `WorkflowNotificationType`（11 类）与 `WorkflowNotificationEvent`，`WorkflowService` 在事务提交后 `afterCommit` 发布通知（幂等重放/noop 不重复、异常不影响已提交事务）；`oa-boot` 新增 `notification` 包（`NotificationProperties`/`NotificationDraft`/`RealtimeNotification`/`NotificationConnectedPayload`/`NotificationHeartbeatPayload`/`RealtimeNotificationHub`/`WorkflowNotificationListener`）与 `NotificationStreamController`，`SecurityConfig` 放行 `DispatcherType.ASYNC`，OpenAPI 升至 `v0.14.0`；`GET /api/v1/notifications/stream` 提供 Bearer SSE（`connected`/`notification`/`heartbeat`、`Last-Event-ID` 回放 2 分钟/50 条、心跳 20s、单用户最多 5 连接）；前端新增 `api/notifications.ts`（SSE 解析/时间格式）、`api/notificationStream.ts`（fetch 流 + Bearer + 401 单次刷新 + 心跳看门狗 + 指数退避 + `online` 恢复 + 立即重连）、`stores/notifications.ts`（会话最多 50 条、未读、Dynamic Island toast、动作跳转、注销清理并 `toast.clear()` 防串账号），`AppShell.vue` 增加铃铛/未读 badge/通知面板/连接横幅/全部已读/外部点击与 Esc，`CommandPalette.vue` 增加「打开实时通知」，`ToastIsland.vue` 增加 testid；后端全量单测 250/250（新增 11 项）、全量集成 76/76；前端 `vue-tsc -b --force`、Vitest 16 文件 107/107（新增 20 项）、`vite build` 通过；真实 SSE API 级 E2E 18/18、Edge 真浏览器主场景 14/14、断线重连专项 3/3（0 未捕获异常/0 console.error/0 API 4xx-5xx）
  - [x] Task7.1 公告通知与已读/未读统计：Flyway V9 新增 `cms_notice`/`cms_notice_read` 两表 + `oa-collaboration` 公告实体/Mapper/XML/DTO/事件/服务（19 项单测）+ `oa-boot` `AnnouncementController` 13 个接口与 7 个按钮权限 `collaboration:announcement:{list,manage,create,update,publish,delete,stats}`、写操作 `@OperationLog` 模块“公告管理” + `AnnouncementNotificationListener`（`ANNOUNCEMENT_PUBLISHED` 事务提交后 SSE 提醒，排除操作人、`actionUrl=/announcements`，5 项单测）；状态机 `DRAFT→PUBLISHED→WITHDRAWN`、草稿逻辑删除；发布/下架/阅读/已读标记（幂等）/一键已读/概览/管理列表/统计与接收人明细；`GlobalExceptionHandler` 补齐 SSE 断连 `AsyncRequestNotUsableException` 处理；前端新增 `api/announcements.ts`、`announcement-presenter.ts`、`AnnouncementPagination`/`DetailModal`/`EditorModal`/`StatsModal` 与 `AnnouncementCenterView.vue`（阅读端+管理端双视图、自动已读、一键已读、发布/下架/删除确认、已读统计筛选分页、SSE Toast 动作跳转、无权限/错误/骨架/390px 暗色响应式），`menuRegistry` 映射 `collaboration/index`、`announcements/index`，`ToastIsland` 修复退出动画重复点击空指针；OpenAPI 升至 `v0.15.0`；后端全量单测 **274/274**、全量 `*IT`（14 类）**80/80**；前端 `type-check`、Vitest 19 文件 **132/132**、`build` 通过；Edge 真实浏览器 E2E **60/60 断言**、16 张截图、0 异常/0 console.error/0 API 4xx-5xx
  - [x] Task7.2 会议室预约与时间冲突校验：Flyway V10 新增 `meeting_room`/`meeting_booking` 两表 + `oa-collaboration` 会议室/预约实体、DTO、Mapper/XML（含 `FOR UPDATE` 并发防超订修复）与服务（`MeetingServiceTest` 15 项）+ `oa-boot` `MeetingRoomController` 6 接口与 `MeetingBookingController` 4 接口，共 6 个 `collaboration:meeting:*` 按钮权限、写操作 `@OperationLog` 模块“会议室管理”/“会议室预约” + 前端 `api/meetings.ts`、`meeting-presenter.ts`、`MeetingPagination`/`MeetingBookingModal`/`MeetingRoomModal` 与 `MeetingRoomView.vue`（预约会议室/我的预约/管理三页签，冲突横幅保留表单、取消释放时段、会议室新建编辑启停、无权限空态、390px 与暗色适配）；修复 number 输入 `.trim()` 真实浏览器缺陷；OpenAPI 升至 `v0.16.0`；后端全量单测 **289/289**、全量 `*IT`（15 类）**84/84**、前端 21 文件 **152/152** 与 `type-check`/`build`；Edge 真实浏览器 E2E **19/19 步 PASS**；文档 `MEETING_ROOMS.md`、`API.md`、`ER.md` 同步
  - [x] Task7.3 考勤与年假统计：Flyway V11 新增 `attendance_record` 考勤日记录表（唯一键 `(user_id, attendance_date)`、日期状态/部门日期索引、7 个 CHECK） + `oa-business/attendance` 实体/Mapper/XML/DTO/配置/`AttendanceService`（打卡按 `oa.attendance.*` 计算迟到/早退/工时；管理员按用户+日期 upsert 补录/修正并新增目标员工数据范围校验防越权 `403/40300`；月度汇总工作日口径；个人年假余额/未初始化默认额度/12 月分布/申请明细；全员年假统计分页汇总） + `oa-boot` `AttendanceController` 9 接口与 4 个按钮权限 `business:attendance:{list,clock,manage,annual:stats}`、写操作 `@OperationLog` 模块“考勤管理” + 前端 `api/attendance.ts`、`attendance-presenter.ts`、`AttendancePagination`/`AttendanceRecordModal` 与 `AttendanceView.vue`（我的考勤/考勤管理/年假统计三权限页签，今日打卡、管理筛选分页、补录修正弹窗、个人年假余额+12 月使用条+申请明细、全员年假汇总与员工分页，无权限空态、390px 与暗色适配） + `menuRegistry` 映射 `attendance/index`、`attendance-records/index`、`navigation` 图标 `Clock3`；OpenAPI 升至 `v0.17.0`（11 个既有 `*HttpIT` 版本断言同步）；后端全量单测 **305/305**（`AttendanceServiceTest` 16）、全量 `*IT`（16 类）**88/88**（`AttendanceHttpIT` 4）、前端 23 文件 **176/176** 与 `type-check`/`build`；Edge 真实浏览器 E2E **49/49 PASS**（0 异常/0 console.error/0 API 4xx-5xx）；文档 `ATTENDANCE.md` 新建，`API.md`、`ER.md`、`PROGRESS.md` 同步
  - [x] Task7.4 文件中心与 EasyExcel 导入导出：Flyway V12 新增 `sys_file`（唯一键 `object_key`、上传人/部门/分类/时间索引、大小/分类/软删/SHA-256 长度 CHECK） + `oa-collaboration/file` 实体/Mapper/XML/DTO/配置/`FileCenterService`（文件名清洗、扩展名白名单、20 MB 上限、服务端对象键 `file-center/{yyyy}/{MM}/{uuid}.{ext}`、SHA-256、数据范围分页/下载/删除、上传人本人或 `file:manage` 删除） + `oa-boot` `MinioFileObjectStorage`（复用 `oa.storage.minio.*`/默认桶 `oa-files`）与 `FileCenterController` 4 接口、权限 `collaboration:file:{list,upload,download,delete,manage}`、写操作 `@OperationLog` 模块“文件中心” + `oa-business` `AttendanceExcelService`（EasyExcel 4.0.3：模板、导入预校验/正式 upsert、考勤记录导出、年假统计双 Sheet 导出，均按数据范围、上限 2000 导入行/5000 导出行）与 `AttendanceExcelController` 4 接口 + 前端 `api/files.ts`/`http.ts`（`apiUpload`/`apiDownload`）、`components/files/**`、`FileCenterView.vue`（文件中心/考勤 Excel 双页签、上传/删除弹窗、分页、Blob 下载、模板/预校验/正式导入/错误明细、两类导出、无权限空态与 390px 暗色）、`menuRegistry` 映射 `files/index`/`file-center/index`；修复 PDF 下载响应 `Content-Disposition` 导致浏览器 fetch 挂起（移除该头）与 `AppShell` SSE `pagehide` 释放连接；OpenAPI 升至 `v0.18.0`（12 个既有 `*HttpIT` 版本断言同步）；后端全量单测 **324/324**（`FileCenterServiceTest` 9、`AttendanceExcelServiceTest` 10）、全量 `*IT`（17 类）**91/91**（`FileCenterHttpIT` 3）、前端 26 文件 **196/196** 与 `type-check`/`build`；Edge 真实浏览器 E2E **61/61 PASS**、279 次 API 请求 0 异常/0 console.error/0 API 4xx-5xx；文档 `FILE_CENTER.md` 新建，`API.md`、`ER.md`、`PROGRESS.md` 同步
  - [x] Task8.1 数据看板指标 API：无新增表/Flyway 迁移（保持 V12）；`oa-business/dashboard` 新增 `DashboardConfiguration`（`dashboardClock`）、`DashboardScope`、9 个响应 DTO、`DashboardMetricsMapper`/XML（`bindingScope`/`expenseScope`/`attendanceScope` 三段数据范围 SQL）与 4 个聚合行、`DashboardMetricsService`（审批通过率 = COMPLETED/(COMPLETED+REJECTED)、已决实例平均审批耗时 TIMESTAMPDIFF 秒均值与小时 2 位小数、按流程拆分；部门报销排行按申请总金额倒序、未截断总计与 limit 截断；月度考勤复用 `AttendanceService.monthlyStats` + 固定 8 状态分布 + 全月每日补零） + `oa-boot` `DashboardController` 3 个只读接口（`/api/v1/dashboard/approval-metrics`、`expense-ranking`、`attendance-monthly`）与权限 `dashboard:metrics:view`（无种子，留 Task10.2） + 可选 `from/to/deptId/month/limit` 校验与四类数据范围过滤；OpenAPI 升至 `v0.19.0`（13 个既有 `*HttpIT` 版本断言同步，含 `FileCenterHttpIT`）；后端全量单测 **332/332**（新增 `DashboardMetricsServiceTest` 8）、全量 `*IT`（18 类）**95/95**（新增 `DashboardHttpIT` 4）；文档 `DASHBOARD.md` 新建，`API.md`、`ER.md`、`PROGRESS.md` 同步
  - [x] Task8.2 ECharts 玻璃主题图表与看板页面：安装精确版本 `echarts@6.1.0`（按需注册 Bar/Line/Pie + Grid/Legend/Title/Tooltip + SVGRenderer，不引入 vue-echarts）；新增 `api/dashboard.ts`、`components/dashboard/{dashboard-presenter.ts,dashboard-charts.ts,EChartCanvas.vue}`，整体重写/替换 `DashboardView.vue`（4 张实色 KPI + 4 个 GlassSurface 面板：审批效率环形图+图例+流程表、近 6 个月双系列报销趋势、横向双柱部门排行+明细、月度考勤 8 状态环形图+每日堆叠柱+独立月份切换）；接入 Task8.1 三接口（首次/刷新 9 请求、日期筛选 8 请求、考勤月份切换仅 1 请求、趋势按月调用排行 `limit=1` 读未截断总额）；日期预设/校验、手动刷新清缓存、分区骨架/错误重试/空态、`AbortController` 防竞态、`dashboard:metrics:view` 无权限零请求与 403 中止并切换无权限态、`MutationObserver` 暗亮主题重算配色、`prefers-reduced-motion` 降级、`ResizeObserver`/390px 自适应、桌面可见 `backdrop-filter` 6 个且在预算 5–8、新文件无硬编码色值；后端无改动（OpenAPI 保持 `v0.19.0`、Flyway V12）；前端 5 个新增测试文件 25 项，全量 **31 文件 221/221 PASS**、`type-check`、`build` 通过；Edge 真实浏览器 E2E **36/36 PASS**（0 异常/0 console.error/0 非 2xx API）；视觉目检修正审批图例截断为单列完整显示；文档 `DASHBOARD.md`、`API.md`、`PROGRESS.md` 同步
  - [x] Task8.3 背景极光、噪点、模块变色、数字 spring 计数：`tokens.css` 新增 180×180 灰度 SVG 噪点纹理 `--env-noise-texture`（强度复用 `--env-noise-opacity` 暗 0.025/亮 0.02）；`AppShell.vue` 双层极光（24s 主层 + 28.8s 面纱层 `calc(var(--duration-ambient) * 1.2)`）、`::before` 网格遮罩、`::after` 噪点（soft-light）、`data-testid="app-ambient"`；`LoginView.vue` 24s 极光漂移 + `::before` 噪点 + 保留网格；新增 `components/dashboard/spring-number.ts`（二阶弹簧 stiffness 300 / damping 28 / mass 1、半隐式欧拉 ≤4ms 子步进、dt≤0.05s、epsilon 0.005 吸附）与 `SpringNumber.vue`（rAF、fallback、`animated`、`formatKey` 归零/同单位续接、`data-settled`/`data-animating`、终值 `aria-label`、卸载取消帧）；`dashboard-presenter.ts` 新增 `resolveApprovalDurationCounter`；`DashboardView.vue` 4 张 KPI 改为 `SpringNumber`、4 个面板新增专属类与双色 token/26s 交叉呼吸、KPI 22s 顶栏变色 + 24s 光斑、eyebrow `TASK 8.3`、`prefers-reduced-motion` 关闭全部环境/模块动画且数字直接吸附；无后端/接口/迁移改动（OpenAPI 保持 `v0.19.0`、Flyway V12）；前端新增/扩展测试 12 项，全量 **33 文件 233/233 PASS**、`type-check`、`build` 通过（`DashboardView` chunk 604.12 kB / gzip 203.73 kB、CSS 22.14 kB，>500 kB 警告留 Task8.4）；Edge 真实浏览器 E2E **63/63 PASS**（0 异常/0 console.error/0 非 2xx API）；文档 `DASHBOARD.md`、`PROGRESS.md` 同步
  - [x] Task8.4 微交互打磨与性能预算检查：新增 `components/dashboard/echarts-loader.ts`（动态 import + 单次 `use` 注册 Bar/Line/Pie、Grid/Legend/Title/Tooltip、SVGRenderer，Promise 缓存/失败重置），`EChartCanvas.vue` 改为异步加载（`data-chart-state=loading/ready/error`，加载中显示“图表加载中…”占位与 `aria-busy`，失败显示降级文案、`重试`按钮与刷新提示，加载中 option 更新应用最新值，`loadToken`/`disposed` 防竞态）；`DashboardView.vue` KPI 卡新增 `.kpi-card__spotlight` 鼠标追踪柔光（`--kpi-pointer-x/y`，触摸与 reduced-motion 跳过）、悬停图标上浮放大 + 背景增亮、4 个 GlassSurface 面板启用 `glow` 鼠标追踪、刷新图标加载时 `.is-spinning` 旋转 0.9s、reduced-motion 关闭过渡/位移/动画并覆盖预设芯片/输入框/按压缩放；`GlassSurface.vue` 触摸与 reduced-motion 跳过指针坐标写入并处理 `pointercancel`；eyebrow `TASK 8.4`；无后端/接口/迁移改动（OpenAPI 保持 `v0.19.0`、Flyway V12）；前端测试 **238/238**（新增 5 项）、`type-check`、`build` 通过（`DashboardView` JS 46.48 kB / gzip 14.53 kB、CSS 24.99 kB / gzip 4.17 kB，无 >500 kB chunk 警告）；Edge 真实浏览器 E2E **39/39 PASS**（玻璃 6 个、关键帧动画 18 个且模块动画 16 个全在伪元素、DOM 713 节点、Lenis `scrollY=318`、390px 排行表容器内横滚 `0→35` 且页面纵向不动、reduced-motion 0 动画/原生滚动/数字仅旧值-占位-新终值且 30 天筛选后 `1.56 小时 / 100.00% / ¥4,600.00 / 20.00%`/图表立即可用、访客无权限 0 看板请求、0 异常/0 console.error/0 非 2xx）；文档 `DASHBOARD.md`、`PROGRESS.md` 同步（2026-12-25 21:54 重新执行并复测）
  - [x] Task9.1 后端单元测试与集成测试：工作流、权限、业务回调：无生产代码/接口/迁移改动（Flyway V12、OpenAPI v0.19.0）；新增/扩展 6 个单元测试类（+12 项：`RbacQueryServiceTest` 6→8、`AuthServiceTest` 4→7、`WorkflowServiceTest` 26→27 显式幂等键不跨任务重放、`WorkflowBusinessCallbackListenerTest` 4→5 异常传播回滚、新增 `SecurityErrorHandlerTest` 3 项与 `SecurityExceptionHandlerTest` 2 项），全量单元测试 **344/344 PASS**（`oa-common` 5 + `oa-boot` 339）；扩展 `PermissionHttpIT` 10→12（刷新令牌一次性/旧令牌重放 401/停用用户访问与刷新即时 401；停用角色/解绑角色后同一访问令牌立即 403、`/auth/me` 角色权限清空、恢复后 200）；真实 Docker MySQL/Redis/MinIO 全量 `*IT`（18 类）**97/97 PASS**（`PermissionHttpIT` 12、`DataPermissionMysqlIT` 12、`WorkflowBusinessCallbackHttpIT` 5、`WorkflowExecutionHttpIT` 7、`WorkflowQueryHttpIT` 5、`WorkflowTrackingHttpIT` 4、`WorkflowDefinitionHttpIT` 7、`WorkflowDiagramHttpIT` 3、`FlowableIntegrationIT` 2 等）；新增 `docs/BACKEND_TESTING.md` 测试矩阵；清理后 MySQL 临时数据/业务表/Flowable 表均为 0、Redis `DBSIZE=0`、`docker compose down` 容器移除（保留命名卷）
  - [x] Task9.2 前端组件测试与 E2E smoke：无依赖/后端/接口/迁移改动（Flyway V12、OpenAPI v0.19.0、`frontend/package.json` 依赖未变）；新增 11 个 Vitest 测试文件 +84 项（`GlassSurface` 5、`MagneticButton` 6、`ApprovalCard` 5、`FluidTabs` 4、`ToastIsland` 4、`auth` store 10、`v-permission` 指令 5、`dynamicRoutes` 6、路由守卫 15、`LoginView` 16、`AppShell` 8），补齐基础组件、认证状态、动态路由/守卫、按钮权限与登录/壳层核心交互；全量前端测试 **44 文件 322/322 PASS**（基线 33 文件 238 项），`pnpm type-check` 与 `pnpm build`（5.96s，无 >500 kB chunk 告警）通过；修复路由守卫首次命中动态路由时 `path: to.fullPath` 导致 query/hash 丢失（改为显式 `path/query/hash` 重新解析，守卫测试覆盖 `?tab=todo`）；新增零依赖 Edge CDP smoke（`frontend/e2e/smoke.mjs` + `smoke-seed.sql`/`smoke-cleanup.sql` + `scripts/e2e-smoke.ps1`），真实 MySQL/Redis/MinIO + JDK 25 后端 + Vite + Edge headless **10/10 步骤 PASS**（约 7.4s，0 未捕获异常/0 console.error/0 非预期失败请求），覆盖未登录守卫与 redirect、空/错/对登录、看板动态菜单空数据态、Ctrl+K 命令面板跳转设计系统、Toast/主题切换、刷新恢复、退出登录与退出后守卫；清理后 MySQL 固定测试数据 8 项计数均为 0、Redis `DBSIZE=0`、`docker compose down` 完成（保留命名卷）；新增 `docs/FRONTEND_TESTING.md` 测试矩阵
  - [x] Task9.3 越权访问、幂等与重复提交、并发安全专项测试：无接口签名/迁移/依赖改动（Flyway V12、OpenAPI v0.19.0）；新增 `ItConcurrencySupport` 线程闸门与真实并发 HTTP 集成测试 **+12 项**：`WorkflowConcurrencyHttpIT` 7 项（同任务同/不同幂等键并发同意、同意 vs 驳回、撤回 vs 同意 3 轮、同业务键并发启动同/不同幂等键、并行网关双分支同时同意、幂等键按操作人/动作/任务隔离与跨用户不重放）、`LeaveApplicationHttpIT` 3 项（不同键并发年假不超冻、同键并发重复提交只建一张申请且跨申请人隔离、并发销假只恢复一次余额）、`ExpenseApplicationHttpIT` 1 项（同一发票并发绑定两张报销仅成功一张且无孤儿明细）、`PurchaseSealApplicationHttpIT` 1 项（大额采购财务双人会签同时同意均成功且只推进一次）；`GlobalExceptionHandlerTest` +2 项（包装死锁/锁等待超时返回 409 而非 500）；全量单元 **352/352 PASS**（`oa-common` 8 + `oa-boot` 344）、全量 `*IT`（19 类）**109/109 PASS**（原 18 类 97 项全部通过）；修复 4 个生产问题：① 工作流任务命令改为先任务锁再**流程实例锁**（与撤回/抄送共用，最多等待 2000ms/20ms 重试，获锁后重读最新任务）且全部命令事务改为 `READ_COMMITTED`，消除同实例并行会签/撤回+审批并发导致的 MySQL 死锁 500、`ACT_FK_TASK_EXE` 外键 500 与乐观锁 409；② 撤回先校验发起人身份（非发起人 403）再判断流程已结束（409），避免泄露状态；③ `GlobalExceptionHandler` 将 MyBatis/Spring 包装的 SQLState 40xxx/MySQL 1213/1205 与并发异常映射为 409 `40900`「操作冲突，请稍后重试」；④ `LeaveBalanceMapper.selectByUserAndYearForUpdate` 当前读修正并发余额不足提示（2.0 天而非旧快照 0.0 天）；`docs/API.md` 补充 40900 与并发/幂等约定，`docs/BACKEND_TESTING.md` 增加第 6 节专项矩阵；清理后 27 张表计数全 0、Redis `DBSIZE=0`、MinIO 文件 0、`docker compose down` 容器/网络移除（命名卷保留）
  - [x] Task9.4 可访问性、键盘操作、reduced motion 专项检查：无后端/接口/迁移/依赖改动（Flyway V12、OpenAPI v0.19.0、`frontend/package.json` 依赖未变）；修复 10 类前端问题：① 暗/亮文本与语义令牌对比度不足 → 调整 `text-quaternary`（暗 #85858f / 亮 #69696e）、亮色 `text-tertiary #67676c`、`accent-blue-ink #005fcc`、`success-ink #14752f`、`warning-ink #9a4f00`，新增 `token-contrast.spec.ts` 3 项自动断言暗/亮 4 级文本与 4 个语义色在 7 种实色表面均 ≥4.5:1、焦点环 ≥3:1、主按钮文字 ≥4.5:1；② `router.afterEach` 按 `to.meta.title` 更新 `document.title`，AppShell 增加 `role=status aria-live=polite aria-atomic=true` 路由播报区；③ 通知弹层打开后 `nextTick` 聚焦 `tabindex=-1` 弹层，Esc/关闭按钮归还铃铛按钮焦点；④ 移动抽屉打开时 Tab/Shift+Tab 在 `#app-sidebar` 首尾循环，Esc 归还汉堡按钮；⑤ 侧栏折叠时导航链接补 `aria-label`；⑥ 登录错误增加 `aria-invalid`/`aria-describedby`/`role=alert` 并聚焦首个缺失项，接口失败清空密码后聚焦密码框；⑦ 命令面板按结果动态设 `aria-expanded`/`aria-controls`、`aria-autocomplete=list`、空态 `role=status`、选项 `tabindex=-1`、Home/End、`.command-panel__search:focus-within` 可见焦点环、无 opener 关闭时回退聚焦 `.command-trigger`；⑧ `SpringModal` 打开时记录 opener、关闭 `nextTick` 后归还触发按钮焦点；⑨ Toast 详情增加 `id`/`aria-controls`，实时区域 `aria-atomic=true`，队列计数补 `aria-label`；⑩ `ApprovalCard` 移除外层 `role=button/tabindex/keydown` 消除嵌套交互控件，保留鼠标点击选中（忽略来自内部按钮/链接/表单控件的点击），无自定义 `actions` 插槽且有 `clickable` 时渲染原生“选择”按钮并带 `aria-label`；测试：全量前端 **45 文件 328/328 PASS**（基线 44 文件 322 项，新增 `token-contrast.spec.ts` 3 项 + `AppShell.spec.ts` 3 项，并补强 LoginView/ToastIsland/ApprovalCard 断言），`pnpm type-check` 与 `pnpm build`（5.88s，无 >500 kB chunk 告警）通过；真实 Edge CDP E2E 扩展为 **14/14 步骤 PASS**（`durationMs=8596`）：登录错误关联/Tab 可见焦点、路由标题与播报、跳转链接、通知弹层 Enter/Escape 焦点、命令面板 combobox/listbox/空态/Esc 归还/回车跳转、Toast 详情 aria 关联与折叠、FluidTabs 方向键、SpringModal 连续 8 次 Tab 焦点陷阱/Esc 归还、`Emulation.setEmulatedMedia` reduced motion（`data-smooth-scroll=native`、无 Lenis、环境/激活标签 `animation-name:none`、无 >1ms 运行中动画、`scroll-behavior:auto`、`--duration-fast=0.01ms`）后恢复 Lenis、退出与守卫；清理后 MySQL 固定 ID 相关 8 表全 0、Redis `DBSIZE=0`、8080/5173/9333 空闲、容器/测试网络移除（命名卷保留）；新建 `docs/ACCESSIBILITY.md`，更新 `docs/FRONTEND_TESTING.md`
- [x] Task10.1 Docker Compose 一键启动后端、前端、MySQL、Redis、MinIO：新增后端/前端多阶段 Dockerfile（Temurin 25.0.5.1+2 JDK→JRE、Node 24.15.0-alpine→Nginx 1.29.3-alpine）与 `.dockerignore`、`frontend/nginx.conf`（同源 `/api/` 代理含 SSE 长连接与 26MB 上传、Knife4j/OpenAPI 代理、SPA 回退、缓存与安全头）、compose 追加 `backend`/`frontend` 并保留 mysql/redis/minio 健康依赖与命名卷、`deploy/.env.example` 补充端口/JWT/JVM/构建源，新建 `docs/DEPLOY.md` 与 `scripts/compose-smoke.ps1`；实测 5 服务全部 healthy、`COMPOSE_SMOKE_OK checks=14`、Edge 登录页渲染正常
- [x] Task10.2 初始化演示数据：部门、用户、角色、流程、单据：新增 `deploy/demo-seed.sql`（6 部门、11 用户、5 角色、70 菜单节点、263 条角色菜单授权，固定 ID 避开 19800–19899）、`scripts/demo-seed.ps1`（真实 HTTP API 生成 4 篇公告含 3 篇发布+1 篇草稿、3 间会议室、4 条预约含 1 条取消、4 个 MinIO 真实文件、209 条本月工作日考勤、15 张单据（请假 4/报销 5/采购 3/用印 3）及 20 次真实 Flowable 审批流转、4 个发布态动态表单、4 个流程定义）、`scripts/demo-reset.ps1`（`compose down -v` 清空 mysql/redis/minio 卷后启动 5 服务重建）、`scripts/demo-verify.ps1`（API + 数据库 39 项验收）、`scripts/demo-assets/` 4 个演示附件；11 个演示账号统一密码 `OaDemo@2026`（仅演示环境）；实测 `demo-seed.ps1 -Reset` 输出 `DEMO_SEED_OK`、`demo-verify.ps1` **39/39 PASS**（`DEMO_VERIFY_OK checks=39`）、真实 Edge headless 浏览器走查 **18/18 PASS**（0 未捕获异常/0 console.error/0 非预期 4xx/5xx）；5 个容器保持 healthy；未改后端/前端源码与镜像、未改 OpenAPI v0.19.0 / Flyway V12
- [x] Task10.2 追加交付：桌面单 JAR 版（双击运行、MySQL 存储、免 Docker Redis/MinIO/Nginx）：新增 `desktop` Spring profile（内存令牌/黑名单、内存工作流锁/幂等、本地附件目录 + JAR 内置 4 个演示附件回退、`@Profile("!desktop")` 隔离 MinIO 实现）、`SpaWebConfig` 与静态/SPA 安全放行、`OaDesktopLauncher` Swing 启动器（`--desktop` / `--desktop-auto`）、`DesktopConfig` / `DesktopDatabase` / `LocalFileObjectStorage` / `LocalExpenseInvoiceStorage`、`HealthController` 新增 `desktop` 字段、`pom.xml` 增加 `desktop-package` profile（`finalName=oa-desktop` + 打入 `frontend/dist`）、内置二进制安全的 `desktop/oa-full-demo.sql`（`mysqldump --hex-blob`）与 `desktop/storage/` 4 个演示附件；新增 `scripts/desktop/`（`启动OA系统.bat`、`launch-oa.ps1`、`使用说明.txt`、`oa-desktop.properties.example`）与 `scripts/package-desktop.ps1`（构建并生成 `release/OA-Desktop/` 与不含本机密码的 `release/OA-Desktop-通用版.zip`）；新增 `docs/DESKTOP.md`，更新 `docs/DEPLOY.md` 第 12 节与 `.gitignore` 忽略 `release/`；本机创建独立空库 `oa_desktop` 并由启动器首次自动导入（74 表/11 用户/4 文件）；验证：后端单测 **352/352**、临时空库自动模式 API/浏览器/本地存储/工作流内存锁全部通过、正式发布目录 GUI 启动（8088 被 Docker 前端占用自动切换 8089）、Edge 浏览器走查 **18/18 PASS**、4 内置附件下载 4/4、上传/下载/清理、refresh+logout 401、窗口关闭优雅停止
- 待执行子任务：
  - （Task10.2 与桌面单 JAR 追加交付已完成待审批；等待用户回复“批准继续 Task10.3”，不得提前开发后续任务；下一项为 Task10.3 `docs/DEMO.md` 演示脚本与录屏兜底；其余阶段见 `PROJECT_SPEC_AND_ROADMAP.md` 第 10 节）
- 验证记录：
  - Task1.1：文档/目录/环境审计完成；pnpm 9.15.9 已安装；网络可达（GitHub API 200、Maven Central 200、npmmirror PONG）
  - Task1.2：`.\mvnw.cmd -B clean package` → BUILD SUCCESS，7 个模块（oa-parent/oa-common/oa-system/oa-workflow/oa-business/oa-collaboration/oa-boot）全部 SUCCESS，EXIT_CODE=0
  - Task1.2：单元测试 `HealthControllerTest` → Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
  - Task1.2：`java -jar backend/oa-boot/target/oa-boot-0.1.0-SNAPSHOT.jar`（JDK 25）→ Spring Boot v4.2.1 启动成功，Tomcat 11.0.30，端口 8080，`Started OaApplication in 1.574 seconds`
  - Task1.2：`GET http://localhost:8080/api/v1/health` → HTTP 200，`{"status":"UP","service":"oa","timestamp":"2026-12-23T10:49:26.777999200Z"}`
  - Task1.2：验证后已停止进程，8080 端口已释放；构建产物 `target/` 已被 `.gitignore` 排除
  - Task1.3：`pnpm install` → 98 个包安装成功（vue 3.5.48 / pinia 4.1.1 / vue-router 5.7.6 / vite 8.4.5 / typescript 6.0.3 / vue-tsc 3.4.4 / @vitejs/plugin-vue 6.1.2）
  - Task1.3：`pnpm build`（`vue-tsc -b && vite build`）→ 类型检查通过，Vite 8.4.5 构建成功（43 modules transformed，258ms），产物输出到 `frontend/dist/`（已被 `.gitignore` 排除）
  - Task1.3：`pnpm dev` → `VITE v8.4.5 ready in 684 ms`，`GET http://127.0.0.1:5173/dashboard` → HTTP 200
  - Task1.3：Edge headless 渲染验证 → `/dashboard` 显示“前端骨架已就绪”“App Shell 占位”“Task1.3 骨架占位”；`/approvals`、`/applications`、`/collaboration` 均在 App Shell 内渲染对应标题；`/not-a-page` 显示“页面未找到”（App Shell 内 404）；验证后已停止 dev server，5173 端口已释放
  - Task1.4：`docker compose config --quiet` → exit 0（project `oa`；镜像 `mysql:8.4.13`、`redis:7.4.12-alpine`、`pgsty/minio:RELEASE.2026-08-04T00-00-00Z`）
  - Task1.4：`docker compose up -d --wait` → `oa-mysql`、`oa-redis`、`oa-minio` 三个容器全部 `Up (healthy)`，exit 0
  - Task1.4：MySQL 以宿主机 `127.0.0.1:3307` 使用 `oa` 用户登录 `oa` 库成功 → `VERSION()=8.4.13`，`character_set_server=utf8mb4`，`collation_server=utf8mb4_0900_ai_ci`；本机原有 MySQL80 仍在 3306 正常监听
  - Task1.4：Redis `redis-cli ping` → `PONG`；`CONFIG GET appendonly` → `yes`；未认证访问 → `NOAUTH Authentication required.`
  - Task1.4：MinIO `GET http://127.0.0.1:9000/minio/health/live` → HTTP 200；控制台 `http://127.0.0.1:9001/` → HTTP 200；容器内 `mc` 创建/列出/删除 `oa-verify` 桶成功（`MINIO_MC_OK`）
  - Task1.4：验证后执行 `docker compose down`，容器与 `oa_oa-net` 已移除，3307/6379/9000/9001 端口已释放；命名卷 `oa_mysql_data`、`oa_redis_data`、`oa_minio_data` 保留；本地 `deploy/.env` 已生成并被 `.gitignore` 忽略（未提交）
  - Task1.5：`.\mvnw.cmd -B clean test` → 7 模块 BUILD SUCCESS，单元测试 6/6 通过（oa-common `GlobalExceptionHandlerTest` 5/5；oa-boot `HealthControllerTest` 1/1）
  - Task1.5：`.\mvnw.cmd -B -DskipTests package` → BUILD SUCCESS，生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task1.5：Docker MySQL 8.4.13 启动后以 JDK 25 启动应用 → Flyway 12.11.0 自动迁移 `V1__init_baseline.sql`（`Successfully applied 1 migration to schema oa, now at version v1`），`flyway_schema_history` 1 条成功记录，`sys_config` 存在且初始化 `system.name`；二次启动日志 `Schema oa is up to date. No migration necessary.`
  - Task1.5：`GET /api/v1/health` → HTTP 200 `{"code":0,"message":"操作成功","data":{"status":"UP","service":"oa",...}}`；`GET /api/v1/baseline` → HTTP 200，`database=MySQL 8.4.13`、`migrationVersion=1`、`configCount=1`、`systemName=OA 工作流协同办公系统`（MyBatis-Plus 查询 `sys_config` 验证通过）
  - Task1.5：`GET /v3/api-docs` → HTTP 200，title=OA 工作流协同办公系统 API、version=v0.1.0、paths=`/api/v1/health, /api/v1/baseline`；`GET /doc.html` → HTTP 200 `text/html`（Knife4j 5 UI 可用）
  - Task1.5：全局异常运行时验证 → `GET /api/v1/not-exists` HTTP 404 `{"code":40400,"message":"请求的资源不存在",...}`；`POST /api/v1/health` HTTP 405 `{"code":40500,"message":"不支持的请求方法: POST",...}`
  - Task1.5：验证后已停止应用进程（8080 释放）并 `docker compose down`（3307/6379/9000/9001 释放）；命名卷保留，MySQL 数据卷保留已执行的 V1 迁移结果；报告见 `docs/BASELINE_VERIFICATION.md`
  - Task2.1：`pnpm build`（`vue-tsc -b && vite build`）→ 类型检查通过，Vite 8.4.5 构建成功（45 modules transformed，429ms）；产物 `index-*.css` 16.81 kB（gzip 4.11 kB）、`index-*.js` 108.27 kB（gzip 42.18 kB）
  - Task2.1：`src/design-system/tokens.css` 建立暗/亮双主题令牌（含总纲 §3.2 的 `--bg-dark`、`--bg-dark-2`、`--bg-light`、`--accent-blue/green/amber/red`、`--glass-bg`、`--glass-border`、`--glass-blur`、`--glass-inner-highlight`、`--glass-shadow`、`--radius-card`、`--radius-pill`），并补充字体、间距、布局、阴影、层级、动效时长/缓动/弹簧参数与 `prefers-reduced-motion` 令牌级降级
  - Task2.1：`index.html` 首屏内联脚本与 `src/design-system/theme.ts`（`initTheme`）实现无闪烁主题初始化：优先读取 `localStorage['oa-theme']`，否则跟随系统 `prefers-color-scheme`（浅色→light，其余→dark）
  - Task2.1：`src/styles/base.css`、`AppShell.vue`、`DashboardView.vue`、`PlaceholderView.vue`、`NotFoundView.vue` 全部改用令牌；`src` 下除 `tokens.css` 外已无硬编码十六进制颜色或 `rgba()`（grep 确认）
  - Task2.1：Edge headless（1440×900）验证双主题：默认浅色系统 → `<html lang="zh-CN" data-theme="light" style="color-scheme: light;">`，`/dashboard` 浅色布局、文字与卡片正常；`--force-dark-mode` → `data-theme="dark"`，`/dashboard` 与 `/approvals` 暗色渲染正常，`/not-exist` 浅色 404 正常；验证后已停止 dev server，5173 端口已释放，临时截图已清理
  - Task2.2：安装并锁定依赖 `motion-v@2.15.0`、`reka-ui@2.12.0`、`@lucide/vue@1.96.0`、`@vueuse/core@15.1.0`；发现 `lucide-vue-next@1.0.0` 已弃用，已移除并替换为 `@lucide/vue`
  - Task2.2：`pnpm build`（`vue-tsc -b && vite build`）通过；临时探针路由引用全部组件做生产构建验证（3381 modules transformed，2.38s），移除探针后最终构建 45 modules（229ms），产物与 Task2.1 基线一致，无新增包体泄漏
  - Task2.2：临时验证页 `DesignSystemProbeView.vue`（已删除，不提交）+ Edge headless CDP 实时交互测试 → **36/36 PASS**：GlassSurface 渲染（13 个实例）；MagneticButton 点击/禁用/loading/pointermove 磁吸/pointerleave 回弹；FluidTabs 初始态/点击切换/指示器测量/禁用忽略/方向键切换/恢复；SpringModal 从触发点 860,420 展开/焦点进入/遮罩状态/Esc 关闭/关闭按钮/遮罩点击关闭/关闭后 `aria-hidden`+`inert` 且不拦截底层点击；ToastIsland 推送/role/队列 +1/展开详情/操作并流转队列/关闭/自动消失；ApprovalCard 待审批+加急+金额渲染/点击选择/批准更新为已通过且不冒泡/撤回更新为已撤回
  - Task2.2：CDP 模拟 `prefers-reduced-motion: reduce` → **6/6 PASS**：磁吸关闭、Modal 立即打开/关闭、Toast 立即显示/关闭；light/dark 截图检查 GlassSurface、MagneticButton、FluidTabs、SpringModal、ToastIsland、ApprovalCard 正常；验证后已停止 dev server 与 Edge，5173/9333 端口已释放，临时探针页、路由与验证目录均已清理
  - Task2.3：安装并锁定 `lenis@1.3.32`（当前最新稳定版）；`pnpm build` 类型检查通过，Vite 8.4.5 构建成功（48 modules transformed，350ms）；产物 `index-*.css` 17.53 kB（gzip 4.34 kB）、`index-*.js` 135.03 kB（gzip 49.70 kB）
  - Task2.3：临时验证页 `ScrollProbeView.vue`（已删除，不提交）+ Edge headless CDP 真实滚轮事件测试 → **41/41 PASS**：Lenis 初始化（`data-smooth-scroll=lenis`、`.lenis`、`window.lenis.version=1.3.32`）；普通区域滚轮 `deltaY=360` 呈渐进阻尼（`y=0→53→166→275→324`，`wheelMultiplier=0.9`）；`scrollToTop` 即时回顶、`scrollTo('#probe-anchor')` 平滑锚点；可滚动表格、textarea、`[data-lenis-prevent]` 区域均不被 Lenis `preventDefault` 且内部原生滚动、页面保持不动；select 与 number input 也不被劫持（按浏览器原生行为滚动页面）；打开 `SpringModal` 后 `oa-scroll-locked` + `.lenis-stopped` 锁住背景、遮罩滚轮保持页面不动、弹窗正文原生滚动，关闭后锁与平滑滚动恢复；运行时切换 `prefers-reduced-motion: reduce` 直接销毁 Lenis（移除全部 `lenis*` class，原生滚轮立即生效），reduce 下弹窗锁背景与正文原生滚动仍生效，切回后重建 Lenis 并恢复阻尼；路由跳转 `/dashboard` 即时回顶、Lenis 保持、浏览器后退恢复离开前滚动位置（`expected=267 got=267`）
  - Task2.3：验证后已停止 Vite dev server（5173）与 Edge headless（9333），端口已释放；临时探针页、探针路由与验证目录均已删除并确认 `git diff` 还原路由
  - Task2.4：`pnpm build` 类型检查通过，Vite 8.4.5 构建成功（3385 modules transformed，1.99s）；产物 `index-*.css` 35.90 kB（gzip 7.15 kB）、`index-*.js` 371.27 kB（gzip 129.13 kB）；`DashboardView` 分包 CSS 4.57 kB / JS 2.89 kB
  - Task2.4：Edge headless CDP 实时交互验证 → **53/53 PASS**：悬浮玻璃侧边栏与顶栏（GlassSurface、圆角 24px、backdrop-filter、距视口 16px、顶栏左缘在侧栏右侧外）；桌面侧栏 248↔78 折叠/展开与 `aria-expanded`；顶栏/命令面板暗亮主题切换、`localStorage['oa-theme']` 持久化、刷新恢复、`meta[name="theme-color"]` 同步、`color-scheme` 同步；Ctrl+K 打开命令面板、输入聚焦、6 条命令、↑↓ 循环选中、关键词过滤“审批”唯一命中审批中心、Enter 跳转 `/approvals` 并解锁滚动、空状态、Esc 关闭并还原焦点到触发按钮、命令面板内主题切换/通知预览生效；Dynamic Island 顶栏铃铛与命令面板均可预览待审批通知（固定 id 替换不叠加队列）、role=status、操作跳转 `/approvals` 并自动关闭、关闭按钮生效；900px 紧凑视口自动 78px 侧栏且隐藏切换按钮；390px 移动端抽屉隐藏（inert + aria-hidden + opacity 0）、打开后锁滚动并聚焦当前导航、workspace inert、遮罩/Esc 关闭并归还焦点、点击导航跳转并自动关闭；`prefers-reduced-motion: reduce` 下环境动画 `none`、过渡降至 0.01ms、命令面板仍即时可用；`html { scrollbar-gutter: stable }` 生效、桌面/移动端无横向溢出
  - Task2.4：backdrop-filter 预算实测：仪表盘 2 个（侧栏+顶栏）、命令面板打开 4 个（+遮罩+面板）、通知胶囊显示 3 个（侧栏+顶栏+胶囊），峰值 4 ≤ 8；light/dark 桌面、暗色命令面板、Dynamic Island 通知、移动端抽屉截图目检正常；`src` 下除 `tokens.css` 外无硬编码十六进制颜色/rgba；验证后已停止 Vite 与 Edge，5173/9333 端口释放，临时验证目录已删除
  - Task2.5：`pnpm build` 类型检查通过，Vite 8.4.5 构建成功（3388 modules transformed，2.17s）；`index-*.css` 47.34 kB（gzip 8.58 kB）、`index-*.js` 399.16 kB（gzip 137.50 kB）、`DesignSystemView-*.css` 15.87 kB（gzip 2.53 kB）、`DesignSystemView-*.js` 23.14 kB（gzip 8.81 kB）
  - Task2.5：Edge headless CDP 实时验证 → **64/64 PASS**：`/design-system` 路由与侧栏 5 项导航激活态；10 个令牌色板与 6 项实时令牌值（`24px` / `blur(24px) saturate(180%)` / `0.97` / `220ms` / `400` / `28`）；暗/亮主题切换、`oa-theme` 持久化与 `theme-color` 同步；GlassSurface regular/strong/subtle 切换、模糊/圆角与鼠标追踪柔光；MagneticButton 点击计数、磁吸位移与回弹（<0.1px）、loading 900ms 自动恢复；FluidTabs 点击/禁用/方向键切换；SpringModal 触发点 origin、焦点进入、滚动锁、取消与提交；ToastIsland 信息/成功/警告/危险（assertive）/折叠/关闭/队列 +1/操作流转；ApprovalCard 点击选中、批准→撤回、重置、驳回；backdrop-filter 预算 base=5 / modal=7 / toast=6；命令面板 7 条命令且搜索“设计”唯一命中设计系统；reduced-motion 下原生滚动、环境动画 none、过渡 0.01ms 且通知可用；390px 移动端无横向溢出、抽屉 inert/焦点归还；无控制台/运行时错误
  - Task2.5：视觉验证截图 5 张（暗/亮整页、弹窗、审批卡+通知、390px 移动端）目检通过；录屏 551 帧原始 23.80s，编码为 24fps H.264 1440×900 MP4（25.33s，1.60 MB）；产物位于 `docs/showcase/task-2.5/`；临时验证脚本、Edge profile、视频依赖与抽取帧均已清理，5173/9333 端口释放
  - Task3.1：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 6/6 通过（oa-common 5 + oa-boot 1）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task3.1：MySQL 8.4.13 启动后运行应用 → Flyway 从 V1 增量迁移 V2：`Migrating schema oa to version "2 - init rbac"`、`Successfully applied 1 migration to schema oa, now at version v2 (execution time 00:00.421s)`；二次启动日志 `Schema oa is up to date. No migration necessary.`
  - Task3.1：`GET /api/v1/health` → HTTP 200；`GET /api/v1/baseline` → HTTP 200，`database=MySQL 8.4.13`、`migrationVersion=2`、`configCount=1`、`systemName=OA 工作流协同办公系统`；`flyway_schema_history` 两条成功记录（V1、V2）
  - Task3.1：RBAC 六表均为 InnoDB + utf8mb4_0900_ai_ci；库内约束统计为 6 PRIMARY KEY、5 业务 UNIQUE（dept_code、username、role_code、role_name、permission）、5 FOREIGN KEY（1 RESTRICT + 4 CASCADE）、11 CHECK；索引与 `docs/ER.md` 一致
  - Task3.1：事务内合法 DML 验证通过：创建两级部门（`ancestors=0,1`）、用户、角色（`data_scope=4`）、目录/菜单/按钮、两类关联表；联合查询返回 `menu_count=3`、`permissions=test:user:list,test:user:create`；部门子树查询返回总部+研发部；回滚后六表行数均为 0
  - Task3.1：外键与约束负向验证通过：删除角色级联清理 `sys_user_role`/`sys_role_menu` 且保留用户；重复 username 返回 1062；`data_scope=9` 返回 3819；`menu_type='X'` 返回 3819；部门下有用户时物理删除返回 1451；用户引用不存在部门返回 1452；所有负向测试后六表残留行数均为 0
  - Task3.1：验证后已停止应用（8080 释放）并 `docker compose down`（容器/网络移除，3307 释放，命名卷保留已应用的 V2）；临时日志目录 `.tmp-task31` 已删除
  - Task3.2：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，单元测试 **18/18 通过**（oa-common `GlobalExceptionHandlerTest` 5；oa-boot `HealthControllerTest` 1、`JwtTokenServiceTest` 4、`AccessTokenValidatorTest` 3、`TokenStoreServiceTest` 5，不依赖数据库/Redis）
  - Task3.2：`.\mvnw.cmd -B -pl oa-boot -am package -DskipTests` → BUILD SUCCESS，生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`（Spring Boot 4.2.1、Spring Security 7.2.1、Nimbus 10.9.1、Spring Data Redis 4.2.1、Jackson 3.1.9）
  - Task3.2：启动 MySQL 8.4.13 + Redis 7.4.12（`docker compose up -d --wait mysql redis`），以 JDK 25 启动应用 → `Started OaApplication in 5.256 seconds`，Tomcat 11.0.30 端口 8080，Flyway `Successfully validated 2 migrations`、`Schema oa is up to date. No migration necessary.`（无新增迁移，V2 未改）
  - Task3.2：持久化测试数据采用临时部门/用户/角色（`9001/9002`，用户密码为临时生成 BCrypt 哈希，临时 JWT 密钥为每次运行随机生成且只存在于临时环境变量），执行 `verify-auth.ps1` HTTP 集成验证 → **26/26 PASS**：健康检查公开 200；`/api/v1/baseline` 未登录/伪造令牌返回 401 统一 JSON；`/v3/api-docs` 含 `bearerAuth` 与认证接口；错误密码、不存在账号、停用账号均返回同一 401 `用户名或密码错误`；空密码 400/40001；正确登录返回 `tokenType=Bearer`、三段式 JWT（HS256）、刷新令牌≥43 字符、`expiresIn=1800`、用户资料正确且响应不含 `password`；JWT `iss=oa`、`sub=9001`、`username=task32_admin`、`roles=[TASK32_ADMIN]`（停用角色已过滤）、`token_type=access`、`jti` 非空、`exp-iat=1800`；Redis `oa:auth:refresh:<sha256>` 值为 `9001`、TTL>604000、无原始令牌键；携带 Bearer 访问 `/api/v1/baseline` 200（`migrationVersion=2`）；篡改签名 401；刷新成功且新令牌与旧不同，旧刷新重放 401，旧键删除新键存在；新访问令牌访问 baseline 200；未认证登出 401；登出缺刷新令牌 400/40001；登出成功 200 `已退出登录`；登出后原访问令牌 401、原刷新令牌 401；Redis 黑名单 `oa:auth:blacklist:<jti>` 存在且 TTL 为访问令牌剩余寿命（1600~1800 秒）
  - Task3.2：动态补充验证通过：登录后 MySQL `sys_user.last_login_at` 非空、`last_login_ip=127.0.0.1`；将用户 `status=0` 后其刷新令牌返回 401 `登录状态已失效，请重新登录`；将角色 `status=0` 后刷新返回 200 且 `roles=[]`，恢复角色 `status=1` 后刷新恢复 `roles=[TASK32_ADMIN]`（刷新实时加载启用角色）
  - Task3.2：验证后清理：停止 Java 进程，MySQL 临时部门/用户/角色/关联表行数均为 0，Redis `oa:auth:*` 键数量 0，`docker compose down` 后 8080/3307/6379 均未监听；临时目录 `.tmp-task32`（含临时 SQL/脚本/日志/密钥文件）已删除；命名卷 `oa_mysql_data` 等保留
  - Task3.3：`.\mvnw.cmd -B test` / `clean package` → 7 模块 BUILD SUCCESS，单元测试 **26/26 通过**（oa-common 5；oa-boot 21：HealthControllerTest 1、JwtTokenServiceTest 4、AccessTokenValidatorTest 3、TokenStoreServiceTest 5、ActiveUserValidatorTest 2、RbacQueryServiceTest 6；不依赖数据库/Redis）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task3.3：前端 `npm run type-check`（`vue-tsc -b`）与 `npm run build`（`vue-tsc -b && vite build`）通过；Vite 8.4.5 构建 3406 modules，新增 `LoginView`、`ForbiddenView`、`SystemAccessView` 路由分包
  - Task3.3：启动 MySQL 8.4.13 + Redis 7.4.12 与 JDK 25 后端（无新增 Flyway 迁移，V2 保持），临时写入部门/用户/角色/目录/菜单/按钮/关联（ID 段 9001/9100+，密码为临时 BCrypt 哈希，JWT 密钥每次随机生成且仅存临时环境变量），执行 `api-test.mjs` HTTP 集成验证 → **15/15 PASS**：健康检查 200；未认证访问 `/auth/me`、`/system/menus`、`/baseline` 统一 401 JSON；OpenAPI v0.3.0 含新增接口；错误密码 401；管理员登录及 `/auth/me` 返回 9 项权限（含 `system:menu:list`、`system:user:create`，不含 `system:user:delete`、`disabled:view`）；`/auth/menus` 返回 2 个目录/6 个菜单并排除按钮/隐藏/停用；`/system/menus` 管理员 200 返回 12 节点（含按钮与隐藏节点）；基础权限账号菜单裁剪为工作台+菜单与权限、权限集 3 项；其访问 `/system/menus` 返回 HTTP 403 `code=40300`（方法级 `@PreAuthorize` 拒绝经 `SecurityExceptionHandler` 输出，非 500）；同一访问令牌下收回/恢复按钮权限立即 403/200；停用/恢复菜单立即移除/恢复路由与权限；停用/恢复用户立即 401/200（`ActiveUserValidator`）；刷新轮换/旧刷新重放 401/登出黑名单/`/baseline` 回归全部通过
  - Task3.3：Edge headless CDP 浏览器端到端验证 → **13/13 PASS**：未登录访问 `/dashboard` 重定向 `/login?redirect=/dashboard`；错误密码展示后端提示且不写本地会话；管理员登录后动态侧栏 6 项/2 个目录分组（隐藏与停用菜单未出现）、顶栏真实用户“测试管理员/研发中心”；侧栏跳转动态路由 `/system/access`，按钮显隐正确（读取系统菜单/新增用户可见、删除用户隐藏），点击读取系统菜单得到 HTTP 200/根节点 2 个/共 12 节点；刷新 `/system/access` 恢复会话并重新注册动态路由；命令面板 6 个动态页面 + 3 个快捷操作（含退出登录），搜索“菜单”跳转正常；顶栏登出清空本地会话并重新拦截 `/dashboard`；基础权限账号仅渲染工作台+菜单与权限 2 项，直接访问 `/approvals` 落到 404（动态路由未注册），`/system/access` 仅删除用户演示按钮可见（读取系统菜单/新增用户隐藏），页面直接 fetch `/api/v1/system/menus` 返回 HTTP 403 `code=40300`；篡改本地 accessToken 后刷新页面，`/auth/me` 与 `/auth/menus` 并发 401 触发单飞刷新并轮换 refreshToken，恢复动态路由；命令面板“退出登录”完成登出；390×844 登录页无横向溢出；无未捕获异常与控制台错误
  - Task3.3：验证后清理：停止 Java/Vite/Edge 验证进程；MySQL RBAC 六表行数均为 0；Redis `oa:auth:*` 键数量 0；`docker compose down` 后 8080/5173/9222/3307/6379 均未监听；临时目录 `.tmp-task33`（SQL/脚本/截图/Edge profile/临时密钥文件）已删除；命名卷 `oa_mysql_data` 等保留
  - Task3.4：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **43/43 通过**（oa-common 5；oa-boot 38 = 原有 21 + `DataScopeServiceTest` 10 + `OaDataPermissionHandlerTest` 12）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`；`DataPermissionMysqlIT` 按命名规则默认不随单元测试运行；无新增 Flyway 迁移（仍为 V2），无种子数据
  - Task3.4：真实 MySQL 8.4.13 集成测试（`OA_RUN_MYSQL_IT=true`，`.\mvnw.cmd -B -pl oa-boot -am test -Dtest=DataPermissionMysqlIT -Dsurefire.failIfNoSpecifiedTests=false`）→ Spring Boot 4.2.1 完整上下文启动成功（`Started DataPermissionMysqlIT in 5.012 seconds`，确认无拦截器循环依赖），**12/12 PASS**：`ALL` 13 条；`DEPT_AND_CHILD` 10 条（本部门 + 启用下级研发一组 + 更深层研发一组A，排除停用研发二组、兄弟市场部/市场一组）；`DEPT` 仅本部门（研发中心 8、研发一组 1、市场部 1、研发一组A 1）；`SELF` 跨部门 `created_by=本人` 3 条；多角色 `本人+本部门` 生效本部门、`本人+本部门及下级` 生效下级；无角色与停用全公司角色按本人各 1 条；所属部门停用 0 条；未认证 0 条；带别名 SQL 保留原 WHERE 返回 10 条；分页 total=10 / 每页 4 条；`UPDATE` 仅更新本部门 8 条、不可见部门 0 条；`@InterceptorIgnore(dataPermission="true")` 返回 13 条；测试事务回滚后 RBAC 六表行数均为 0
  - Task3.4：真实打包 jar HTTP 回归冒烟（JDK 25 + MySQL 8.4.13 + Redis 7.4.12，临时冒烟账号/角色/菜单）→ **11/11 PASS**：健康检查 200；未认证 `/api/v1/baseline` 401 JSON；错误密码 401；登录成功返回令牌；`/auth/me` 返回用户/`IT_SMOKE_ADMIN`/`dashboard:view`；`/auth/menus` 返回 1 个动态菜单；无 `system:menu:list` 访问 `/system/menus` 仍为 HTTP 403 `code=40300`；Bearer `/baseline` 200 且 `migrationVersion=2`；`/v3/api-docs` 可访问含 `/api/v1/auth/me`；登出 200；登出后访问令牌立即 401
  - Task3.4：验证后清理：停止后端进程；删除临时 MySQL 数据（RBAC 六表 0 行）与 Redis `oa:auth:*` 键（0 个）；`docker compose down` 后 8080/5173/9222/3307/6379 均未监听；临时目录 `.tmp-task34` 已删除；命名卷保留
  - Task3.5：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **62/62 通过**（oa-common 5；oa-boot 57 = 原有 38 + `LoginLogServiceTest` 3、`OperLogServiceTest` 3、`OperationLogAspectTest` 7、`AuthServiceTest` 4、`LogQueryServiceTest` 2）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task3.5：启动 MySQL 8.4.13 + Redis 7.4.12 后执行 `PermissionHttpIT,DataPermissionMysqlIT`（`OA_RUN_MYSQL_IT=true`，真实 Spring Boot 4.2.1 上下文 + 嵌入式 Tomcat + MySQL + Redis）→ **22/22 PASS**（`DataPermissionMysqlIT` 12/12 回归 + `PermissionHttpIT` 10/10），Flyway 自动应用 `V3__init_audit_log.sql`（`flyway_schema_history` V1/V2/V3 均 success=1）
  - Task3.5：`PermissionHttpIT` 覆盖：健康检查公开/未认证 401；错误密码/未知账号/停用账号三类登录失败日志且不更新 `last_login`；登录成功写登录日志并更新 `last_login_at`；`/auth/me` 权限与 `/auth/menus` 动态菜单（排除隐藏/停用）；无按钮权限 403 且不写操作日志；授权查询系统菜单写操作日志元数据；刷新令牌成功/失败操作日志脱敏（成功从 `Result<AuthTokenResponse>` 补齐 `user_id/username`，失败匿名为空）；登出日志脱敏并注销访问/刷新令牌；日志查询接口过滤/分页/参数校验（`status=2`、`size=101` → 400 `code=40001`；`startDate>endDate` → 400 `code=40000`）；撤销 `system:menu:list`/`system:log:list` 后同一访问令牌立即 403、恢复后 200
  - Task3.5：打包 jar 冒烟（JDK 25 + MySQL/Redis）→ `GET /api/v1/health` 200 `status=UP`；未认证 `/api/v1/baseline` 401 `code=40100`；`/v3/api-docs` 200 `info.version=v0.4.0`，含 `/api/v1/system/login-logs` 与 `/api/v1/system/oper-logs`
  - Task3.5：验证后清理：MySQL 8 张表（RBAC 六表 + `sys_login_log` + `sys_oper_log`）行数均为 0，Redis `DBSIZE=0`；停止后端进程；`docker compose down` 后端口释放；临时目录 `.tmp-task35` 已删除；命名卷保留
  - Task4.1：兼容性实测 → Flowable 8.0.0（编译基线 Spring Boot 4.0.2 / Spring Framework 7.0.3 / Spring Security 7.0.2 / Jackson 3.0.1）在 Spring Boot 4.2.1（Spring Framework 7.1.1 / Security 7.2.1 / Jackson 3.1.9）+ Java 25.0.5.1 + MySQL 8.4.13（Connector/J 26.10.0）下正常启动、建表、运行流程引擎；**无需回退 Spring Boot 4.1.4**；仅引入 `flowable-spring-boot-starter-process:8.0.0`（无 Flowable REST starter，不暴露 `/process-api`）
  - Task4.1：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **65/65 PASS**（oa-common 5；oa-boot 60 = 原有 57 + `FlowableDatabaseConfigTest` 3：自动从 DataSource 读取 catalog、显式配置优先、SQL 异常 fail-fast）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task4.1：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试（`OA_RUN_MYSQL_IT=true`）→ **24/24 PASS**：`DataPermissionMysqlIT` 12/12 回归、`PermissionHttpIT` 10/10 回归、`FlowableIntegrationIT` 2/2 新增；无 Flyway V4，Flyway V1/V2/V3 保持成功
  - Task4.1：`FlowableIntegrationIT` 覆盖：`ProcessEngine.VERSION=8.0.0.0`、`schema.version/common.schema.version=8.0.0.0`、`schema.history=create(8.0.0.0)`、`ACT_*` 表 39 张、核心表存在、引擎 `databaseCatalog == SELECT DATABASE()`、`ACT_ID_USER=0`；测试 BPMN 部署→定义查询（key/version=1/未挂起）→启动（businessKey、`days=2`、`reason=年假`）→待办任务名称/办理人正确→完成任务→运行实例清零→历史流程/任务/变量（含中文）正确→级联删除部署后历史清零
  - Task4.1：全新空库实测（临时库 `oa_task41_fresh`，验证后已 DROP）→ Flyway 自动应用 V1→V3，Flowable 自动执行 common/engine/history/identity/eventregistry 建表脚本，创建 39 张 `ACT_*` 表与 9 张 `sys_*` 表，`schema.version/common.schema.version/eventregistry.schema.version=8.0.0.0`，启动日志 WARN/ERROR 为 0；`GET /api/v1/health` 200、未认证 `/api/v1/baseline` 401；首次建表约 13 秒
  - Task4.1：关键修复 `FlowableDatabaseConfig`：MySQL Connector/J 26.10.0 下 `flowable.database-catalog` 为空会跨库匹配 `ACT_GE_PROPERTY`，导致同实例其他库已有 Flowable 表时新库误判升级失败；配置类自动将当前连接 `catalog` 绑定到 Process 与 EventRegistry 引擎（IDM 子引擎通过 `IdmEngineConfigurator` 继承），显式 `flowable.database-catalog` 优先
  - Task4.1：验证后清理：`oa` 库 8 张业务/日志表合计 0 行；`ACT_RE_DEPLOYMENT/ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_ACTINST/ACT_HI_VARINST/ACT_ID_USER` 合计 0 行；仅 `ACT_GE_PROPERTY`（7 行）+ `ACT_ID_PROPERTY`（1 行）共 8 行引擎元数据为预期；Redis `DBSIZE=0`；停止后端进程与 `docker compose down` 后端口释放；`.tmp-task41` 已删除；命名卷保留
  - Task4.2：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **85/85 PASS**（`oa-common` 5；`oa-boot` 80 = 原 60 + `ProcessDefinitionServiceTest` 20：参数校验、部署映射与异常映射、SQL cause 透传、空流程定义清理兜底、分页/排序/过滤、版本列表、启停幂等/冲突）；生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task4.2：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试（`OA_RUN_MYSQL_IT=true`，随机端口嵌入式 Tomcat）→ **31/31 PASS**：`WorkflowDefinitionHttpIT` 7/7 + `DataPermissionMysqlIT` 12/12 回归 + `PermissionHttpIT` 10/10 回归 + `FlowableIntegrationIT` 2/2 回归；无新增 Flyway 迁移（仍为 V1–V3）
  - Task4.2：`WorkflowDefinitionHttpIT` 覆盖：BPMN v1/v2 版本递增与字段映射；列表 key 精确/name 模糊/status（ACTIVE、SUSPENDED、小写）过滤、key 升序+version 降序、第二页分页；版本列表倒序；挂起后已有实例可完成任务而新启动被 Flowable 拒绝、重复挂起/启用幂等、启用后恢复启动；畸形 XML/DOCTYPE XXE/无流程定义均 `400/40000` 且无部署/定义/字节资源残留；空名称/空 XML、size=101、page=0、超长 key 均 `400/40001`；未知 key/definitionId `404/40400`；非法 status `400/40000`；未认证 `401/40100`；无权限用户 5 个接口全部 `403/40300` 且不写操作日志；管理员 `/auth/me` 含 3 个权限标识；部署/挂起/启用操作日志且部署请求体不入 `request_params`、失败部署记录 `status=0/error_msg`；OpenAPI `v0.5.0` 含 5 个路径
  - Task4.2：验证后清理：`ACT_RE_DEPLOYMENT/ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_GE_BYTEARRAY` 均为 0 行；`sys_oper_log`/`sys_login_log` 0 行；9600 段临时 RBAC 数据 0 行；Redis `oa:auth:*` 键清理；停止 `mysql`/`redis` 容器后 3307/6379/8080 均未监听；命名卷保留
  - Task4.3：单元测试 `WorkflowServiceTest` **23/23 PASS**（修复测试辅助方法在 `thenReturn` 参数内创建 mock 导致的 `UnfinishedStubbingException` 后全绿）；全量 `.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，单元测试 **108/108 PASS**（`oa-common` 5；`oa-boot` 103 = 原 80 + `WorkflowServiceTest` 23）
  - Task4.3：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `WorkflowExecutionHttpIT` **7/7 PASS**（随机端口嵌入式 Tomcat，9700 段临时 RBAC、BPMN `oaWfItExecFlow` 两节点流程）：覆盖启动变量/幂等/重启、同意推进与终审、驳回终止与退回节点、撤回权限与重放、转办/委派（含 `resolveTask` 退回原办理人）、加签共同同意/追加/参与人驳回、催办冷却/TTL/计数、8 接口权限/校验/操作日志/OpenAPI `v0.6.0` 8 路径
  - Task4.3：全量集成测试（`OA_RUN_MYSQL_IT=true`，`WorkflowDefinitionHttpIT,DataPermissionMysqlIT,PermissionHttpIT,FlowableIntegrationIT,WorkflowExecutionHttpIT`）→ **38/38 PASS**（7 + 12 + 10 + 2 + 7）；`WorkflowDefinitionHttpIT` OpenAPI 版本断言同步更新为 `v0.6.0`；Flyway 仍为 V1–V3，无新增迁移
  - Task4.3：验证后清理：`ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_RU_IDENTITYLINK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT/ACT_GE_BYTEARRAY` 均为 0 行；9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；停止 `mysql`/`redis` 容器并核对端口释放
  - Task4.4：单元测试 `.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，单元测试 **110/110 PASS**（`oa-common` 5；`oa-boot` 105，其中 `WorkflowServiceTest` 25/25 = 原 23 + 抄送幂等/自然幂等/用户与流程校验 2 项）
  - Task4.4：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `WorkflowQueryHttpIT` **5/5 PASS**（随机端口嵌入式 Tomcat，9700 段临时 RBAC 18 个菜单节点含 5 个新权限，BPMN `oaWfItQueryFlow` 两节点流程）：待办（委派 `PENDING` 仅被委派人可见、resolve 退回原办理人、转办、加签未同意列表与已同意剔除、业务标识/任务名称/流程 key 过滤、分页、隔离）；已办（普通同意、驳回、加签中间参与人、委派退回、动作/任务名/业务标识过滤、分页排序）；我发起（COMPLETED/RUNNING/WITHDRAWN/REJECTED、当前活动任务、`finished` 过滤）；抄送（写评论 `cc:<userId>`、幂等重放与自然幂等、追加抄送、自抄/停用/空用户/不存在/已结束校验、流程结束后仍可查、同一流程去重、分页与过滤）；权限 403 不写日志、未认证 401、参数校验 400、抄送操作日志字段、OpenAPI `v0.7.0` 5 个新路径；三类历史/运行/评论/变量表与 `ACT_GE_BYTEARRAY`、9700 段 RBAC、日志、Redis 均 0 残留
  - Task4.4：全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）→ **43/43 PASS**（`WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT` OpenAPI 版本断言同步更新为 `v0.7.0`；Flyway 仍为 V1–V3，无新增迁移
  - Task4.4：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **110/110 PASS**（`oa-common` 5；`oa-boot` 105），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task4.4：验证后清理：`ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_RU_VARIABLE/ACT_RU_IDENTITYLINK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT/ACT_GE_BYTEARRAY` 均为 0 行；9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；停止 `mysql`/`redis` 容器并核对端口释放
  - Task4.5：单元测试 `.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，单元测试 **117/117 PASS**（`oa-common` 5；`oa-boot` 112 = 原 105 + `WorkflowTrackingServiceTest` 6 + `WorkflowServiceTest` 新增绑定解析 1；`WorkflowServiceTest` 26/26），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task4.5：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `WorkflowTrackingHttpIT` **4/4 PASS**（随机端口嵌入式 Tomcat，9800 段临时 RBAC 19 个菜单节点含 `workflow:binding:query`，BPMN `oaWfItTrackFlow`）：启动落库绑定/12 行变量快照（字符串/布尔/整数/小数 + 标准变量）/`START` 记录、`businessType` 回退与超长 400；全动作（同意/驳回/转办/加签/委派/催办/抄送/撤回）审批记录字段与默认文案、加签与抄送逐人写行、自然幂等与部分新增、绑定状态 `RUNNING/COMPLETED/REJECTED/WITHDRAWN` 与 `finished_at`、幂等重放和失败命令不重复写；已办由 `biz_approval_record` SQL 分页驱动并排除非审批动作、`commentId` 对应 `ACT_HI_COMMENT`；同一 `businessKey` 多次发起默认最新绑定与按 `processInstanceId` 查历史；404/400/401/403、只读不写日志、OpenAPI `v0.8.0` 新路径；三张追踪表与 ACT 表/RBAC/日志/Redis 均 0 残留
  - Task4.5：全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）→ **47/47 PASS**（`WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 自动应用 `V4__init_workflow_tracking.sql`；既有 `WorkflowDefinitionHttpIT`/`WorkflowExecutionHttpIT`/`WorkflowQueryHttpIT` OpenAPI 断言同步为 `v0.8.0`，执行/查询 IT 清理与残留断言加入三张追踪表
  - Task4.5：验证后清理：`ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_RU_VARIABLE/ACT_RU_IDENTITYLINK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT/ACT_GE_BYTEARRAY`、`wf_business_binding/wf_process_variable/biz_approval_record`、9700/9800 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；停止 `mysql`/`redis` 容器并核对端口释放
  - Task4.6：单元测试与打包 `.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，本次实测全量单元测试 **128/128 PASS**（`oa-common` 5 + `oa-boot` 123，含新增 `WorkflowDiagramServiceTest` 6/6），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task4.6：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `WorkflowDiagramHttpIT` **3/3 PASS**（随机端口嵌入式 Tomcat，9900 段临时 RBAC 20 个菜单节点含 `workflow:instance:diagram`，BPMN `oaWfItDiagramFlow` 含排他网关条件分支与默认分支）：初始活动节点/办理人/活动任务与 `flowStart` 已流转；部门同意经 `amount >= 1000` 条件分支到总经理节点（部门与网关完成、三条连线 `TAKEN`、默认分支未流转）；总经理同意流程完成且结束节点到达、流转时间线 `START/APPROVE/APPROVE` 节点名/操作人/文案正确；金额 500 默认分支直达结束且总经理节点未到达；总经理驳回到部门后部门节点 `ACTIVE` 且 `visitCount=2`、新活动任务、原总经理节点 `TERMINATED`、`REJECT` 记录 `targetNodeName=部门审批`；撤回后 `WITHDRAWN` 且部门节点 `TERMINATED`；驳回终止后 `REJECTED` 且总经理节点 `TERMINATED`；无关管理员可查、基础用户 `403/40300`、未认证 `401/40100`、不存在 `404/40400`、超长 ID `400/40001`、删除审批记录后空时间线、只读不写日志、OpenAPI `v0.9.0` 含两条新路径
  - Task4.6：全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）→ **50/50 PASS**（`WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；无新增 Flyway 迁移（仍为 V1–V4）；既有 4 个 HTTP IT OpenAPI 断言同步为 `v0.9.0`
  - Task4.6：验证后清理：Flowable 运行/历史/活动/评论表、三张追踪表、9900 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；`docker compose down` 后 3307/6379/8080 均未监听
  - Task5.1：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，本次全量单元测试 **147/147 PASS**（`oa-common` 5 + `oa-boot` 142 = 原 123 + 新增 `FormSchemaValidatorTest` 11 + `FormDefinitionServiceTest` 8），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task5.1：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `FormDefinitionHttpIT` **4/4 PASS**（随机端口嵌入式 Tomcat，10000 段临时 RBAC 含 `business:form:list/create/publish`）：草稿创建与 schema 规范化落库、同 key 版本递增、列表过滤/分页与 `version` 倒序；发布归档原 `PUBLISHED`、重复发布幂等、归档版本重新发布回滚、已发布查询与未发布 404；schema 不合法/超 64KB/未知属性/条件循环返回 `400/40000` 不落库且写失败审计 `status=0`；Bean Validation/畸形 JSON `400`；未认证 `401/40100`、无权限 `403/40300` 不写日志、详情/发布不存在 `404/40400`；创建/发布操作日志字段与读接口零日志；OpenAPI `v0.10.0` 含 5 个路径；Flyway V5、`schema_json` JSON 列、唯一索引与 CHECK 约束断言
  - Task5.1：全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）→ **54/54 PASS**（`FormDefinitionHttpIT` 4 + `WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 自动应用 V5；既有 5 个 HTTP IT 的 OpenAPI 断言同步为 `v0.10.0`
  - Task5.1：前端 `pnpm test` → 2 个文件 **14/14 PASS**（`dynamic-form.spec.ts` 10 项 + `DynamicFormRenderer.spec.ts` 4 项，Vitest 5.1.2 + `@vue/test-utils` 2.6.0 + `happy-dom` 21.0.4）；`pnpm type-check` 通过；`pnpm build` 通过（Vite 8.4.5，`DynamicFormLabView` 分包 JS 44.10 kB / gzip 14.39 kB，CSS 16.06 kB / gzip 2.78 kB）
  - Task5.1：验证后清理：MySQL 核对 `wf_form_definition`、10000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行，Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听；命名卷保留（V5 迁移记录与空表保留）
  - Task5.2：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，全量单元测试 **168/168 PASS**（`oa-common` 5 + `oa-boot` 163；新增 `LeaveDateCalculatorTest` 7 + `LeaveApplicationServiceTest` 14，原有 147 项全部回归），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task5.2：真实 MySQL 8.4.13 + Redis 7.4.12 集成测试 `LeaveApplicationHttpIT` **5/5 PASS**（随机端口嵌入式 Tomcat，11000 段临时 RBAC 含 `business:leave:list/create/cancel`，部署前缀 `OA-LV-IT-`）：年假余额初始 `initialized=false`；3 天年假提交生成 3 条 FULL 明细、原子冻结 3 天（可用 2/5）、绑定 `leaveFlow/leaveForm/leave/RUNNING` 与变量快照、`deptApprove` 待办；同幂等键重放不重复冻结/启动、新键余额不足 `400/40000` 不落库并写失败审计、病假不动余额、创建操作日志与只读零日志；流程定义未部署回滚主表/明细/余额/绑定并写失败审计、同键重试成功、2 天病假部门审批后结束、5 天事假带 `gmApprover` 经部门审批流转总经理并结束、Task5.5 前请假单保持 `RUNNING`；`SELF/DEPT/DEPT_AND_CHILD/ALL` 列表与详情隔离、过滤/分页/排序、`401/40100`、`403/40300` 不写日志、Bean Validation `40001` 与领域校验 `40000`、非法状态/关键字/不存在 404；模拟 `APPROVED` 且 `frozen→used` 后仅本人可销假、无可销天数 400、实际结束 `2026-12-29 AM` 取消 1.5 天并恢复 `used_days`、重复销假与 `RUNNING` 销假 `409/40900`、销假操作日志字段；OpenAPI `v0.11.0` 含 5 个路径；Flyway V6 三表/唯一键/外键 CASCADE/CHECK 结构断言
  - Task5.2：全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`，10 个测试类）→ **59/59 PASS**（`LeaveApplicationHttpIT` 5 + `FormDefinitionHttpIT` 4 + `WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；既有 6 个含 OpenAPI 断言的 HTTP IT 同步断言 `v0.11.0`；Flyway 自动应用 V6
  - Task5.2：验证后清理：MySQL 核对 `biz_leave_apply`/`biz_leave_apply_detail`/`leave_balance`、三张工作流追踪表、Flowable 运行/历史表、11000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听；命名卷保留（V6 迁移记录与空表保留）
  - Task5.3：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，全量单元测试 **190/190 PASS**（新增 `ExpenseAmountCalculatorTest` 6 + `ExpenseInvoiceServiceTest` 10 + `ExpenseApplicationServiceTest` 11 = 27 项；原有 163 项全部回归）
  - Task5.3：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 集成测试 `ExpenseApplicationHttpIT` **6/6 PASS**（随机端口嵌入式 Tomcat，12000 段临时 RBAC 含 `business:expense:list/create` 与 `FINANCE` 角色，部署前缀 `OA-EX-IT-`，MinIO 测试桶 `oa-it-test`）：真实 MinIO 发票上传/下载/删除与 PDF/PNG/JPEG 魔数识别、忽略客户端 `Content-Type`、空文件/非法扩展名/魔数不匹配/超 10MB 拒绝、跨用户 404、无权限 403、未认证 401、下载响应头与字节一致、删除后 `NoSuchKey`、上传/删除操作日志；小额两明细汇总 2000.50（忽略客户端伪造 `totalAmount`）绑定两发票、流程绑定 `expenseFlow/expenseForm/expense/RUNNING`、变量快照 `needFinance=false`、`deptApprove` 待办、同键幂等重放、已绑定发票复用 409、他人发票 400、非法日期/类别/三位小数/空明细 400、提交日志；5000.01 解析 `FINANCE` 角色审批人并 `needFinance=true` 经部门审批流转 `financeApprove`，恰好 5000.00 部门审批直接结束，停用财务用户后大额提交 400 不落库；流程未部署提交 404 整体回滚且发票 `apply_id=NULL`/对象保留可复用，部署后同键重试成功；`SELF/DEPT/DEPT_AND_CHILD/ALL` 列表/详情/已绑定发票下载隔离、状态/打款状态/标题/单号/姓名过滤、分页校验、已绑定不可删 409、未绑定仅上传人、只读零日志；OpenAPI `v0.12.0` 5 路径 6 操作与 Flyway V7 三表/唯一键/CASCADE 外键/CHECK 结构断言
  - Task5.3：全量集成测试（`*IT`，11 个测试类）→ **65/65 PASS**（`ExpenseApplicationHttpIT` 6 + `LeaveApplicationHttpIT` 5 + `FormDefinitionHttpIT` 4 + `WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；既有 7 个含 OpenAPI 断言的 HTTP IT 同步断言 `v0.12.0`；Flyway 自动应用 V7
  - Task5.3：验证后清理：MySQL 核对 `biz_expense_apply`/`biz_expense_item`/`biz_expense_invoice`、三张工作流追踪表、Flowable 运行/历史表（`EX-%`）、12000 段临时 RBAC、`OA-EX-IT-` 部署、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；MinIO `expense-invoices/` 对象 0 个（桶保留）；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均未监听；命名卷 `oa_mysql_data`/`oa_redis_data`/`oa_minio_data` 保留
  - Task5.4：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，全量单元测试 **219/219 PASS**（新增 `PurchaseAmountCalculatorTest` 6 + `PurchaseApplicationServiceTest` 12 + `SealApplicationServiceTest` 9 + `FlowableMultiInstanceConfigTest` 2，并补充 LIST 变量相关断言；原 190 项全部回归）
  - Task5.4：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 集成测试 `PurchaseSealApplicationHttpIT` **6/6 PASS**（随机端口嵌入式 Tomcat，13000 段临时 RBAC 含 `business:purchase:list/create`、`business:seal:list/create`、部门负责人、`FINANCE` 角色两名财务与 `GM` 角色，部署前缀 `OA-PS-IT-`）：采购两明细汇总/行金额/归档编号 `ARC-PO-`、LIST 变量快照、幂等重放、校验与操作日志；采购 50000.01 经部门审批后两名财务依次会签（全部同意才推进）→ 总经理 → 结束，恰好 50000.00 财务会签后直接结束，财务人数不足 400 不落库；用印低额/高额/空合同金额分支、归档编号 `ARC-SL-`、幂等、六类印章/日期/份数/金额校验；流程未部署 404 时采购主表/明细与用印主表整体回滚、部署后同键重试成功；`SELF/DEPT/DEPT_AND_CHILD/ALL` 列表/详情隔离、状态/类型/关键字过滤、403/401/404、只读零日志；OpenAPI `v0.13.0` 6 路径与 Flyway V8 三表/6 唯一键/8 唯一键列/1 CASCADE 外键/11 CHECK/`LIST` 约束断言
  - Task5.4：全量集成测试（`*IT`，12 个测试类）→ **71/71 PASS**（`PurchaseSealApplicationHttpIT` 6 + `ExpenseApplicationHttpIT` 6 + `LeaveApplicationHttpIT` 5 + `FormDefinitionHttpIT` 4 + `WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；`*HttpIT` 10 类 57/57；既有 8 个含 OpenAPI 断言的 HTTP IT 同步断言 `v0.13.0`；`WorkflowExecutionHttpIT` 旧列表变量拒绝断言同步改为 Map 不支持类型；Flyway 自动应用 V8
  - Task5.4：验证后清理：MySQL 核对 `biz_purchase_apply`/`biz_purchase_item`/`biz_seal_apply`、三张工作流追踪表、Flowable 运行/历史表（`PO-%`/`SL-%`）、13000 段临时 RBAC、`OA-PS-IT-` 部署、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均未监听；命名卷保留（V8 迁移记录与空表保留）
  - Task5.5：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，全量单元测试 **239/239 PASS**（原 219 项全部回归；新增 `WorkflowBusinessCallbackListenerTest` 4 + `LeaveProcessCallbackHandlerTest` 7 + `ExpenseProcessCallbackHandlerTest` 3 + `PurchaseProcessCallbackHandlerTest` 3 + `SealProcessCallbackHandlerTest` 3 = 20 项；`WorkflowServiceTest` 更新至 26 项，补充终态事件发布/驳回终止/撤回/非终态不发布/启动即结束断言）
  - Task5.5：真实 MySQL 8.4.13 + Redis 7.4.12 + Flowable 8 集成测试 `WorkflowBusinessCallbackHttpIT` **5/5 PASS**（随机端口嵌入式 Tomcat，14000 段临时 RBAC 含 `business:leave/expense/purchase/seal:list/create`、`business:leave:cancel`、`workflow:task:approve/reject`、`workflow:instance:withdraw`，部署前缀 `OA-CB-IT-`）：年假提交冻结 2 天 → 部门审批通过 → 单据 `APPROVED` 且冻结结算为已用 2 天、可用 3 天 → 销假 1 天恢复已用 1 天/可用 4 天 → 病假审批通过仅改状态不动余额；年假驳回终止/撤回释放冻结并回退可用 5 天、绑定状态 `REJECTED`/`WITHDRAWN`；报销审批通过 `APPROVED` 且 `paymentStatus=UNPAID`、采购部门+两名财务并行会签通过 `APPROVED` 且 `archivedAt` 非空、用印部门+两名财务并行会签通过 `APPROVED` 且 `archivedAt` 非空；报销驳回 `REJECTED`、采购撤回 `WITHDRAWN` 且 `archivedAt` 为空、用印驳回 `REJECTED` 且 `archivedAt` 为空；人为清零冻结天数制造余额异常 → 审批 HTTP `409/40900` `年假余额状态异常，无法结算审批通过的冻结天数`，任务/流程实例/单据 `RUNNING`/绑定 `RUNNING`/余额整体回滚 → 恢复余额后使用同一 `Idempotency-Key` 重试成功且 `idempotentReplay=false`、结算完成
  - Task5.5：全量集成回归（`*IT`，13 个测试类）→ **76/76 PASS**（新增 `WorkflowBusinessCallbackHttpIT` 5；`*HttpIT` 11 类 **62/62**；含 `DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；既有 `LeaveApplicationHttpIT` 长假最终状态断言改为 `APPROVED` 并新增中间部门审批后仍 `RUNNING`，`PurchaseSealApplicationHttpIT` 大额采购最终状态改为 `APPROVED` 且 `archivedAt` 非空；Flyway 仍为 V1–V8（无新增迁移），OpenAPI 保持 `v0.13.0`
  - Task5.5：验证后清理：MySQL 核对 `sys_user` 14000 段、`biz_leave_apply`/`leave_balance`/`biz_expense_apply`/`biz_purchase_apply`/`biz_seal_apply`、`wf_business_binding`/`wf_process_variable`/`biz_approval_record`、`ACT_RU_TASK`/`ACT_HI_PROCINST`/`ACT_RE_DEPLOYMENT`、`sys_oper_log`/`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均未监听；命名卷 `oa_mysql_data`/`oa_redis_data`/`oa_minio_data` 保留
  - Task6.1：`pnpm type-check`（`vue-tsc -b`）通过；`pnpm test` 5 个测试文件 **37/37 PASS**（新增 `approval-presenter.spec.ts` 8 + `ApprovalBatchTable.spec.ts` 5 + `ApprovalCenterView.spec.ts` 10 = 23 项，覆盖展示转换、表格选择/展开、筛选防抖、分页、键盘、批量同意/部分失败/批量驳回、403 只读权限与串行调用顺序断言：第一条未 resolve 前不发出第二条请求）；`pnpm build` 通过（Vite 8.4.5，`ApprovalCenterView` 分包 JS 36.12 kB / gzip 11.90 kB）
  - Task6.1：真实后端 + Vite + Edge headless CDP E2E **48/48 PASS**：Hero 标题与统计（待办总数 13、本页催办 1）、卡片流默认 6 条/页且首卡为报销流程/陈晨/催办 ×1、卡片关闭 backdrop blur；列表 10 条/页分页（第 1–10 条 · 共 13 条 → 第 11–13 条）、流程类型筛选 leaveFlow、业务标识输入防抖与 URL 查询参数、purchaseFlow 空状态与重置恢复 13；卡片/列表详情展开与 J/K/Enter/Esc/Space 键盘；批量同意 2 条（弹窗标题/列出所选业务标识/意见写入/成功报告/成功 Toast/选择清空/总数 13→11）；批量驳回 1 条（“终止流程实例”“无法恢复”“不指定回退节点”警示/确认/成功报告/列表移除/总数 11→10）；视图模式持久化与刷新恢复、cards 10 条分页 6+4；reduced-motion 令牌降级（`0.01ms`）；桌面与 390px 卡片/列表无页面横向溢出、移动端卡片单列、表格带 `data-lenis-prevent` 内部滚动；可见 `backdrop-filter` 元素数 5（≤8）；无运行时异常或控制台错误
  - Task6.1：环境插曲：`oa-boot` 旧 jar 缺少 Expense/Purchase/Seal 控制器导致 E2E 初次 `/expenses/applications` 404，已执行 `.\mvnw.cmd -B -DskipTests package` 重新打包（7 模块 BUILD SUCCESS，新 jar 含全部控制器；后端源码无改动）；首次灌入测试 RBAC 时 MySQL 连接默认 latin1 导致中文乱码，已用 `SET NAMES utf8mb4` 修正 RBAC 并清理重建测试数据
  - Task6.1：验证后清理：停止临时后端、Vite 与 Edge 进程；核对 15000 段 `sys_user`/`sys_role`/`sys_dept`/`sys_menu`、`sys_role_menu`/`sys_user_role`、`biz_leave_apply`/`biz_expense_apply`/`ACT_RU_TASK` 均为 0 行，`sys_oper_log`/`sys_login_log` 临时账号记录已删除，Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173/9333 均未监听，命名卷保留；临时目录 `.tmp-task61`（SQL/脚本/日志/截图/Edge profile）已删除
  - Task6.2：`vue-tsc -b` 通过；`vitest run` 7 个测试文件 **48/48 PASS**（新增 `approval-actions.spec.ts` 3 + `ApprovalDrawer.spec.ts` 6 = 9 项，`ApprovalCenterView.spec.ts` 10→12 项新增卡片办理打开抽屉/同意 409 保留与幂等重试/reject targetNode、transfer、add-sign 参数映射与 Toast，`approval-presenter.spec.ts` 幂等键前缀断言改为 `web-task-${action}-`）；`vite build` 通过（`ApprovalCenterView` 分包 JS 58.88 kB / gzip 18.33 kB）
  - Task6.2：真实后端（重新打包的 `oa-boot-0.1.0-SNAPSHOT.jar`，JDK 25）+ MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP E2E **41/41 PASS**：临时 16000 段 RBAC（5 账号：申请人/审批人/2 名加签同事/只读用户）、部署 `leaveFlow` 并提交 5 条真实请假待办；验证卡片「办理」打开抽屉、同意常用语/意见提交后流程完成且业务单 `APPROVED`、驳回终止警示与业务单 `REJECTED`、转办非法 ID 校验与转办给 16005 后目标待办出现/只读账号抽屉仅提示无办理权限且无表单、加签非法 ID 校验与输入 `16003, 16004 16003` 去重预览 2 人后 `pendingUserIds` 含原办理人共 3 人/卡片标签「加签待 3 人」/Toast「待共同同意 3 人」、4 天请假同意进入 `gmApprove` 后退回 `deptApprove`（空值/当前节点校验、成功 Toast「已驳回至节点 deptApprove」、业务单保持 `RUNNING`、部门待办重新生成）、浅色抽屉模糊层 7/暗色 8（≤8）、390px 抽屉贴边全屏且无横向溢出、reduced-motion `--duration-base=0.01ms`、全程无运行时异常或 console.error；10 张截图存档验证后随临时目录删除
  - Task6.2：环境/验证备注：临时清理脚本 `cleanup-business.sql` 因 `biz_leave_apply_detail` 外键需先 `SET FOREIGN_KEY_CHECKS=0`，且实际库无 `biz_seal_apply_item` 表（以 `SHOW TABLES` 为准移除）；重跑 E2E 前需停后端清理业务/Flowable 表并重启以避免 Flowable 缓存旧部署；`taskkill /pid <edge> /T /F` 用于回收 Edge 子进程；加签后端 `pendingUserIds` 含原办理人，E2E 断言按真实语义修正为 3 人
  - Task6.2：验证后清理：停止临时后端、Vite 与 Edge 进程；核对 16000 段 `sys_user`/`sys_role`/`sys_menu`/`sys_dept`/`sys_user_role`/`sys_role_menu`、`biz_leave_apply`/`ACT_RU_TASK`/`ACT_RE_DEPLOYMENT`、`sys_oper_log`/`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173/9333 均未监听，命名卷保留；临时目录 `.tmp-task62`（SQL/脚本/日志/截图/Edge profile）已删除
  - Task6.3：`vue-tsc -b` 通过；`vitest run` 11 个测试文件 **72/72 PASS**（新增 `approval-flow.spec.ts` 7、`WorkflowNodeGraph.spec.ts` 4、`WorkflowTimeline.spec.ts` 3、`ApprovalFlowPanel.spec.ts` 7；`ApprovalDrawer.spec.ts` 6→7 新增 `canViewFlow`/折叠不提交断言；`ApprovalCenterView.spec.ts` 12→14 新增无权限不请求/有权限加载并切换断言）；`vite build` 通过（`ApprovalCenterView` 分包 JS 85.37 kB / gzip 26.32 kB，CSS 56.96 kB / gzip 7.79 kB）
  - Task6.3：真实后端（`oa-boot-0.1.0-SNAPSHOT.jar`，JDK 25）+ MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP E2E → **9/9 场景组 PASS（全部断言通过）**：临时 16000 段 RBAC（5 账号：管理员/申请人/部门负责人/总经理/只读用户）、部署 `leaveFlow` 并提交 2 条真实请假（4 天走总经理分支 + 2 天转办给只读用户）；验证部门负责人浅色节点图初始态（5 节点/5 连线、`start=COMPLETED`/`deptApprove=ACTIVE`/其余 `NOT_STARTED`、仅 `flowStartToDept=TAKEN`、条件标签 `days > 3` 与「默认分支」、meta「请假审批流程 · 已到达 2/5 个节点 · v1」、抽屉宽 560、图宽 1044/视口 490、`data-lenis-prevent`、2 个轨迹请求）；折叠/展开不重发请求；`ArrowRight`/`ArrowLeft` 切换 Tab 并聚焦；初始时间线 1 条 `START`（提交请假申请/操作人 16001）；抽屉内同意后待办移除且后端节点推进为 `gmApprove=ACTIVE`；总经理暗色节点图 4/5（`start/deptApprove/daysGateway=COMPLETED`、`gmApprove=ACTIVE`、`end=NOT_STARTED`、3 条 `TAKEN` 连线、首屏自动滚动至活动节点完整可见、`scrollLeft>0`）、时间线 2 条（`START`、`APPROVE` 含「同意，交接已确认」/操作人 16002）；总经理 UI 退回 `deptApprove` 后部门重开（`deptApprove=ACTIVE`、`gmApprove=TERMINATED`、时间线 3 条 `START→APPROVE→REJECT` 含「退回至 部门负责人审批」与评论「请部门负责人补充交接说明」）；只读账号（无 `workflow:instance:diagram`）显示授权提示、不渲染 Tab/图、轨迹请求 0；390px 抽屉全屏宽 390 无页面横向溢出，节点图视口 330 可横向滚动（`scrollLeft` 147→714）且活动节点自动入视口；`prefers-reduced-motion: reduce` 脉冲环 `animation-name: none`；可见 `backdrop-filter` 元素 5（移动端 4，≤8）；全程 0 运行时异常/0 `console.error`
  - Task6.3：验证备注：发现总经理/移动端首屏活动节点落在横向视口外，追加「活动节点自动滚入可视区（已完整可见不滚动）」并补充 `WorkflowNodeGraph.spec.ts` 第 4 项，随后重置数据库并完整重跑 E2E 通过；清理 Flowable 数据时保留 `ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 元数据并清空 43 张非元数据表，重启后端 `/api/v1/health` 200 后再停止；Edge headless 需按 9333 端口对应 PID 执行 `taskkill /pid <pid> /T /F` 回收整棵进程树
  - Task6.3：验证后清理：停止临时后端、Vite 与 Edge；核对 16000 段 `sys_user`/`sys_role`/`sys_menu`/`sys_dept`/`sys_user_role`/`sys_role_menu`、`biz_leave_apply`/`biz_approval_record`/`leave_balance`/`wf_process_variable`/`wf_business_binding`、`ACT_RE_DEPLOYMENT`/`ACT_RU_TASK`/`ACT_HI_PROCINST`、`sys_oper_log`/`sys_login_log` 均为 0 行；Redis DBSIZE=0；`docker compose down` 后 3307/6379/8080/5173/9333 均未监听，命名卷保留；临时目录 `.tmp-task63`（SQL/脚本/日志/截图/Edge profile）已删除
  - Task6.4：`vue-tsc -b --force` 通过；`vitest run` 13 个测试文件 **87/87 PASS**（原 72 + 新增 15：`application-forms.spec.ts` 9、`ApplicationStartView.spec.ts` 5、`DynamicFormRenderer.spec.ts` 4→5 新增 `fieldKeys` 按步骤渲染校验/跨步骤条件下拉/隐藏字段不入 payload）；`vite build` 通过（`ApplicationStartView` 分包生成）
  - Task6.4：真实后端（`oa-boot-0.1.0-SNAPSHOT.jar`，JDK 25）+ MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP E2E 全部场景 PASS，0 运行时异常/0 `console.error`（临时 17000 段 RBAC/角色/菜单/2026 年假余额，部署 `leaveFlow`/`expenseFlow`/`purchaseFlow`/`sealFlow`）：无权限账号 `no-permission-alert` 且 4 张类型卡禁用；申请人「谢雨峰 / 人工智能学院」；请假事假 1 天（`LV-20261224-C3A08474`）、报销 2 条明细合计 ¥200.50（`EX-20261224-86A851EB`）、采购 2 台 × ¥1,999.50 = ¥3,999.00（`PO-20261224-3D3C179A`）、用印合同章切人事章后合同金额/相对方隐藏、备注保留、披露字段 6/8、核对无合同金额、提交合同金额 ¥0.00 并返回归档编号 `ARC-SL-20261224-CA1AF0C3`（`SL-20261224-CA1AF0C3`）；核对页请假审批路径显示 1 个工作日、核对页金额/天数一致；390px 首步/表单页横向溢出均为 0、表单控件宽 332px；暗色主题 `data-theme=dark` 生效
  - Task6.4：E2E 后数据库核对 4 类业务主表各 1 条且 `status=RUNNING`、`process_instance_id` 非空，`biz_expense_item=2`、`biz_purchase_item=1`，`ACT_RE_PROCDEF=4`、`ACT_RU_TASK=4`（流程定义含 `expenseFlow`/`leaveFlow`/`purchaseFlow`/`sealFlow` 各 v1，4 个初始任务均为 `deptApprove`）、`ACT_HI_PROCINST=4`；E2E 备注：Edge headless 首个 page target 可能被浏览器扩展页占用，需按 URL 选择 `http://127.0.0.1:5173` 的 target 并在导航后用 CDP `Emulation.setDeviceMetricsOverride` 固定 1440×1000 视口
  - Task6.4：验证后清理：停止临时后端、Vite 与 Edge；核对 17000 段 `sys_user`/`sys_role`/`sys_dept`/`sys_menu`/`sys_user_role`/`sys_role_menu` 与 `leave_balance`、`biz_leave_apply`/`biz_leave_apply_detail`、`biz_expense_apply`/`biz_expense_item`/`biz_expense_invoice`、`biz_purchase_apply`/`biz_purchase_item`、`biz_seal_apply`、`biz_approval_record`/`wf_process_variable`/`wf_business_binding`、`sys_oper_log`/`sys_login_log` 均为 0 行；Flowable 37 张非元数据表清空，`ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 元数据 8 行保留；清理后重启后端 `/api/v1/health` 200 再停止；Redis 清理 `oa:*` 14 键后 `DBSIZE=0`；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲，命名卷保留；临时目录 `.tmp-task64`（SQL/脚本/日志/截图/Edge profile）已删除
  - Task6.5：`.\mvnw.cmd clean verify` → 7 模块 BUILD SUCCESS，后端全量单元测试 **250/250 PASS**（Task6.4 基线 239 + 新增 `RealtimeNotificationHubTest` 6、`WorkflowNotificationListenerTest` 5；`WorkflowServiceTest` 26 项含通知事件捕获与事务提交后发布断言）；重新打包 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task6.5：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量集成测试（`*IT`，13 个测试类）→ **76/76 PASS**（`*HttpIT` 11 类 62/62、`DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；9 个 HTTP IT 的 15 处 OpenAPI 版本断言由 `v0.13.0` 同步至 `v0.14.0`；Flyway 保持 V1–V8 无新增迁移
  - Task6.5：真实环境 SSE API 级端到端 **18/18 PASS**：未登录 401；部署 `leaveFlow` 并建立 3 条 SSE 长连接（响应头 `text/event-stream`/`cache-control:no-cache`/`x-accel-buffering:no` 与 `connected` 载荷）；流程 A 新待办 `TASK_CREATED`、催办 `TASK_URGED`、抄送 `PROCESS_CC`、`Last-Event-ID:ntf-9` 回放 `ntf-10`、通过 `PROCESS_COMPLETED`；流程 B 驳回终止 `PROCESS_REJECTED`；流程 C 转办→转回→委派→委派退回→最终通过；流程 D 加签 `TASK_ADDED_SIGN`；真实心跳到达；连接关闭无异常
  - Task6.5：Edge headless（CDP 9333）真浏览器主场景 **14/14 PASS**：经 Vite 代理建立 SSE `connected`、空面板状态；新待办触发 Dynamic Island toast/未读 badge=1、toast 动作「前往审批中心」标已读并跳转 `/approvals`（显示审批单号）；通知面板已读项与动作提示；催办 toast/badge/警告色/累计次数/全部已读；抄送 toast 与点击面板条目跳转；⌘K 命令面板「打开实时通知」+ Esc 关闭；暗色面板实色 `rgb(20, 20, 24)`；390×844 无横向溢出且面板在视口内；登出前有未读+toast，切换账号后旧 Toast 与旧通知清空；0 未捕获异常/0 `console.error`/0 API 4xx-5xx
  - Task6.5：断线重连专项 **3/3 PASS**：停止后端后浏览器进入 `reconnecting` 并显示连接横幅与「立即重连」；使用新随机 JWT 密钥重启后端（旧 access token 失效、Redis 刷新令牌仍有效）后点击重试，`reconnect-after` 验证经 401 刷新令牌自动恢复 `connected`、横幅消失且新抄送通知实时到达面板与 Dynamic Island
  - Task6.5：前端 `vue-tsc -b --force` 通过；`vitest run` 16 个测试文件 **107/107 PASS**（原 87 + `api/__tests__/notifications.spec.ts` 9、`api/__tests__/notificationStream.spec.ts` 7、`stores/__tests__/notifications.spec.ts` 4；store 用例补充 `toast.clear()` 清空断言）；`vite build` 通过
  - Task6.5：验证后清理：停止临时后端、Vite 与 Edge（整树回收）；MySQL 18000–18999 段 RBAC、`biz_*`、`wf_process_variable`/`wf_business_binding`、Flowable 非元数据表清空，`ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 元数据 8 行保留，`sys_oper_log`/`sys_login_log` 0 行；Redis `DBSIZE=0`；`docker compose down` 后 3307/6379/9000/9001/8080/5173/9333 均空闲，命名卷保留；临时目录 `.tmp-task65`（SQL/脚本/日志/截图/Edge profile）已删除
  - Task7.1：后端 `.\mvnw.cmd clean verify` → BUILD SUCCESS（7 模块），全量单元测试 **274/274 PASS**（含 `AnnouncementServiceTest` 19、`AnnouncementNotificationListenerTest` 5、`GlobalExceptionHandlerTest` 6），生成 `oa-boot-0.1.0-SNAPSHOT.jar`；`AnnouncementHttpIT` 修复前唯一失败为 `markRead` 首次返回纳秒时间与 MySQL 秒精度不一致，统一服务层 `withNano(0)` 后 4/4 PASS
  - Task7.1：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（14 类）**80/80 PASS**（`AnnouncementHttpIT` 4 + 既有 13 类 76；9 个既有 HTTP IT 的 15 处 OpenAPI 版本断言同步 `v0.15.0`）；全量 IT 日志无 `AsyncRequestNotUsableException`/`未处理的系统异常`
  - Task7.1：前端 `pnpm type-check` 通过；`pnpm test` 19 个测试文件 **132/132 PASS**（新增 `api/__tests__/announcements.spec.ts` 4、`announcement-presenter.spec.ts` 6、`AnnouncementCenterView.spec.ts` 15 = 25 项）；`pnpm build` 通过（`AnnouncementCenterView` 懒加载 JS 52.32 KB、CSS 29.51 KB）
  - Task7.1：Edge headless CDP 真实浏览器 E2E **60/60 断言 PASS**、16 张截图、0 未捕获异常/0 `console.error`/0 浏览器错误日志/0 API 4xx-5xx：经理新建本地校验→草稿→编辑→发布→统计弹窗与接收人未读/关键词筛选；读者 1 阅读视图/打开未读自动已读/概览刷新；读者 2 一键全部已读；经理 API 发布紧急公告 → 读者 2 收到 `ANNOUNCEMENT_PUBLISHED` SSE Toast → 点击「查看公告」跳 `/announcements` 并刷新见 2 条已发布；经理填写原因下架、创建并删除临时草稿；读者全读后经理统计 100.00%；390×844 暗色主题下管理/阅读/统计弹窗/编辑弹窗无横向溢出
  - Task7.1：真实浏览器联调修复两项回归：`ToastIsland` 退出动画期间重复点击关闭导致 `dismiss(current.id)` 空引用（改为按事件所属 `data-toast-id` 查找 toast），后端 `GlobalExceptionHandler` 处理 SSE 客户端断开（避免向已提交 `text/event-stream` 再写 JSON 的 ERROR 噪声）
  - Task7.1：清理：临时后端/Vite/Edge 已停止；E2E 19100–19199 段 RBAC 与临时账号/公告/已读/操作日志/登录日志、后端 IT 19000–19099 段数据清理复核为 0；`docker compose down` 保留命名卷，3307/6379/9000/9001/8080/5173/9333 空闲；临时目录 `.tmp-task71/` 与 `announcement-it.log` 删除
  - Task7.2：后端 `.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **289/289 PASS**（新增 `MeetingServiceTest` 15 项），重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task7.2：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（15 类）**84/84 PASS**（新增 `MeetingRoomHttpIT` 4 项 + 既有 14 类 80 项；10 个既有 `*HttpIT` 的 17 处 OpenAPI 版本断言同步 `v0.16.0`）；`MeetingBookingMapper.xml#selectConflictingBooking` 追加 `FOR UPDATE` 防止 MySQL REPEATABLE READ 下并发重叠预约双成功
  - Task7.2：前端 `pnpm type-check` 通过；`pnpm test` 21 个测试文件 **152/152 PASS**（新增 `MeetingRoomView.spec.ts` 9 项、`meeting-presenter.spec.ts` 11 项含 number 输入兼容回归）；`pnpm build` 通过（`MeetingRoomView` 分包 JS 56.76 kB / gzip 14.59 kB）
  - Task7.2：真实浏览器 Edge headless CDP E2E（`oa-boot` jar + JDK 25 + MySQL/Redis/MinIO + Vite 5173，临时 19300–19399 段 RBAC/账号/会议室，13 张临时截图）**19/19 步骤 PASS**、pageErrors=0、唯一 consoleError 为预期 409 网络日志、无其他 API 4xx/5xx：预约 09:00–10:00 → 09:30–10:30 冲突 409 弹窗红色横幅保留表单 → 改 10:00–11:00 相邻成功 → 我的预约筛选/重置/详情/取消（原因「会议改期」）释放时段 → 日期切换刷新为空 → 管理员 3 页签/取消他人 → 新建/编辑「竹影会议室」/快捷停用启用 → 无功能权限空态 → 390×844 无横向溢出 → 暗色令牌生效
  - Task7.2：真实浏览器回归修复 `meeting-presenter.ts` 对 `capacity`/`sortOrder`/`attendeeCount` 兼容 `string | number` 并统一 `String(... ?? '').trim()`，解决 `<input type="number">` 的 Vue `v-model` 自动转 number 后 `.trim is not a function` 的 `TypeError`
  - Task7.2：清理：临时后端/Vite/Edge 已停止；MySQL `meeting_booking`/`meeting_room`、19300–19399 段 RBAC/关联、会议室操作日志与临时登录日志清理复核为 0；Redis `oa:auth:*` 28 键删除；`docker compose --env-file .env down` 保留命名卷，3307/6379/9000/9001/8080/5173/9333 空闲；`.tmp-task72/` 与 `meeting-it.log` 删除
  - Task7.3：后端 `.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **305/305 PASS**（新增 `AttendanceServiceTest` 16 项，含新增数据范围越权拒绝用例），重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task7.3：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（16 类）**88/88 PASS**（新增 `AttendanceHttpIT` 4 项 + 既有 15 类 84 项；11 个既有 `*HttpIT` 的 OpenAPI 版本断言同步 `v0.17.0`）；`AttendanceHttpIT` 新增部门范围账号越权补录 `403/40300` 断言通过
  - Task7.3：前端 `pnpm type-check` 通过；`pnpm test` 23 个测试文件 **176/176 PASS**（新增 `attendance-presenter.spec.ts` 11 项、`AttendanceView.spec.ts` 13 项，含 number 输入兼容与无权限零请求回归）；`pnpm build` 通过（`AttendanceView` 分包 JS 54.38 kB / gzip 14.32 kB）
  - Task7.3：真实浏览器 Edge headless CDP E2E（`oa-boot` jar + JDK 25 + MySQL/Redis/MinIO + Vite 5173，临时 19500–19599 段 RBAC/账号/考勤/年假与截图）**49/49 PASS**、pageErrors=0、consoleErrors=0、browserLogErrors=0、非 2xx/3xx API=0（考勤 API 真实请求 40 次）：管理员三页签/初始未打卡/上班打卡 15:48 迟到 Toast/下班打卡/管理记录与月度汇总/补录空表单校验/补录员工甲 2026-12-03 LATE 09:12–18:05/修正回填并锁定员工与日期/改为 NORMAL 09:00–18:00/补录员工乙 ABSENT/筛选与重置/个人年假 12.0 天与 12 条月度条/全员年假汇总（4 人、总额度 35.0、已用 6.5、冻结 1.0、可用 27.5、使用率 18.57%）/2025 年默认额度 5.0 与使用率 0.00%/关键词筛选员工甲 35.00%/390×844 暗色 mine、manage、modal、annual 无横向溢出且弹窗完整在视口内/员工仅两页签、打卡、个人年假 5.5 天与 3 月 2.0、8 月 1.5 及 4 条明细/无权限账号空态且零考勤请求；E2E 排障确认为复用 Edge profile 缓存导致动态 import 挂起，清理 profile 后通过（非产品缺陷）
  - Task7.3：清理：临时后端/Vite/Edge 已停止；MySQL 19500–19599 段 RBAC/账号/菜单/关联、`attendance_record`、`leave_balance`、`biz_leave_apply`（`LV-E2E-ATT-%`）、考勤操作日志与临时登录日志清理复核为 0；Redis `oa:auth:*` 清理；`docker compose --env-file .env down` 保留命名卷，3307/6379/9000/9001/8080/5173/9333 空闲；`.tmp-task73/`、`attendance-it.log`、`backend-verify-7.3.log` 删除
  - Task7.4：后端 `.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **324/324 PASS**（新增 `FileCenterServiceTest` 9 项、`AttendanceExcelServiceTest` 10 项），重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task7.4：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（17 类）**91/91 PASS**（新增 `FileCenterHttpIT` 3 项 + 既有 16 类 88 项；12 个既有 `*HttpIT` 的 OpenAPI 版本断言同步 `v0.18.0`）
  - Task7.4：前端 `pnpm type-check` 通过；`pnpm test` 26 个测试文件 **196/196 PASS**（新增 `files.spec.ts` 6 项、`file-presenter.spec.ts` 6 项、`FileCenterView.spec.ts` 8 项）；`pnpm build` 通过（`FileCenterView` 分包 JS 37.51 kB / gzip 11.82 kB）
  - Task7.4：真实浏览器 Edge headless CDP E2E（`oa-boot` jar + JDK 25 + MySQL/Redis/MinIO + Vite 5173，临时 19700–19799 段 RBAC/账号/文件数据）**61/61 PASS**、`API_CALLS=279`、pageErrors=0、consoleErrors=0、browserLogErrors=0、非 2xx/3xx API=0：管理员双页签/空态/拦截 `.exe`/上传 PDF/列表展示/下载 Blob 原名保存/计数；考勤模板/非法导入拦截/3 行预校验（2 成功 1 失败第 4 行非法状态）/正式导入 2 成功 1 失败不阻断/考勤记录导出/年假双 Sheet 导出；员工 SELF 隔离/本人删；部门主管 DEPT 可见 3 人文件、无 manage 不可删他人、上传后 3 文件；管理员 ALL 可见 3 文件、390px 暗色无横向溢出、删除后归零；无权限访客提示卡零请求；E2E 排障修复：文件下载移除 `Content-Disposition` 解决 PDF fetch 挂起；`AppShell` 增补 `pagehide`/`pageshow` 释放 SSE 连接解决多次整页跳转后同域连接占满导致列表挂起
  - Task7.4：清理：临时后端/Vite/Edge 已停止；MySQL 19700–19799 段 E2E RBAC/账号/菜单/关联、`sys_file`、`attendance_record`、文件/考勤操作日志与临时登录日志清理复核为 0；Redis `oa:auth:*` 清理；`docker compose --env-file .env down` 保留命名卷，3307/6379/9000/9001/8080/5173/9333 空闲；`.tmp-task74/` 删除
  - Task8.1：后端 `.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **332/332 PASS**（新增 `DashboardMetricsServiceTest` 8 项），重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`
  - Task8.1：真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（18 类）**95/95 PASS**（新增 `DashboardHttpIT` 4 项 + 既有 17 类 91 项；13 个既有 `*HttpIT` 的 OpenAPI 版本断言同步 `v0.19.0`，含 `FileCenterHttpIT`）；`DashboardHttpIT` 覆盖审批效率/部门报销排行/月度考勤四类数据范围（ALL/SELF/DEPT/DEPT_AND_CHILD）、日期/部门/limit 校验、401/403/400 与 OpenAPI `v0.19.0`
  - Task8.1：清理：MySQL 19800–19899 段 IT 临时 RBAC/流程绑定/报销/考勤/登录日志清理复核为 0；Redis `oa:auth:*` 清空；`docker compose --env-file .env down` 保留命名卷，3307/6379/9000/9001 空闲；临时日志文件删除
  - Task8.2：新增前端依赖 `echarts@6.1.0`（精确版本）；新增 5 个测试文件 25 项：`dashboard.spec.ts` 3、`dashboard-presenter.spec.ts` 6、`dashboard-charts.spec.ts` 6、`EChartCanvas.spec.ts` 1、`DashboardView.spec.ts` 9；`pnpm test` → **31 个测试文件 221/221 PASS**（原 26 文件 196 项 + 新增 25 项）
  - Task8.2：`pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过（4110 modules，`DashboardView-*.js` 约 600.15 kB / gzip 202.51 kB、`DashboardView-*.css` 19.26 kB / gzip 3.26 kB）；Vite 提示 DashboardView chunk >500 kB（留 Task8.4 性能预算）
  - Task8.2：真实后端 + Docker MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP E2E → **36/36 PASS**、0 pageErrors、0 consoleErrors、0 非 2xx API；临时种子 19900–19999 段（5 部门/7 用户/3 菜单/2 角色/9 审批绑定/27 报销/65 考勤），覆盖管理员登录看板 9 初始请求/4 KPI/5 张 SVG 图表/图例完整无截断/趋势 tooltip（2026-11 ¥36,400.00 与 ¥33,400.00）/桌面 6 个 backdrop-filter/浅→深主题图表换色/日期倒置校验零请求/空区间三空态/预设恢复/刷新 9 请求/考勤切换 1 请求且 11 月 5 条记录/`prefers-reduced-motion`/390px 零溢出且 KPI 单列与图表 306px/无权限访客 forbidden 且看板 API 0 请求；截图目检后修正审批图例截断并复测通过
  - Task8.2：清理：MySQL 19900–19999 段临时 RBAC/菜单/角色/关联/审批绑定/报销/考勤/日志（含 Redis `oa:auth:*`）清理为 0；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 释放；临时目录 `.tmp-task82` 删除
  - Task8.3：新增测试 `spring-number.spec.ts` 4 项（平滑启动/弹性收敛、超大 dt 子步进、非法值兜底、epsilon 吸附）、`SpringNumber.spec.ts` 7 项（null fallback、animated=false 吸附、逐帧中间态收敛、formatKey 归零重计、同单位续接、切降级取消帧、卸载取消帧）；扩展 `dashboard-presenter.spec.ts` `resolveApprovalDurationCounter` 7 项；`DashboardView.spec.ts` mock `prefers-reduced-motion` 并新增 `spring-number`/`data-settled`/4 面板专属类断言；`pnpm test` → **33 个测试文件 233/233 PASS**（原 31 文件 221 项 + 新增/扩展 12 项）
  - Task8.3：`pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过（`DashboardView-*.js` 约 604.12 kB / gzip 203.73 kB、`DashboardView-*.css` 约 22.14 kB；Vite >500 kB chunk 警告仍存在，留 Task8.4）
  - Task8.3：真实后端（JDK 25 既有 jar）+ Docker MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP（禁用扩展）E2E → **63/63 PASS**，0 未捕获异常、0 console error、0 非 2xx API、0 网络失败；临时种子 19900–19999 段（5 部门/7 用户/3 菜单/2 角色/9 审批绑定/28 报销单含 1 逻辑删除/85 考勤：2026-12 60 条 + 2026-11 25 条）；覆盖登录页与 AppShell 双层极光/网格/噪点（暗 0.025、亮 0.02、soft-light、180px、SVG）/reduced-motion；KPI spring 计数中间态并将 4 项终值吸附为 2.64 小时 / 71.43% / ¥175,005.00 / 36.84%（`text === aria-label`、`settled=true`）；4 张 KPI 双色 token、22s 顶栏变色、24s 光斑、4 面板专属类 + 26s 双伪元素交叉呼吸 + 内容层级；桌面非 none `backdrop-filter` 恰好 6 个；5 张 ECharts SVG 图表；点击 30 天筛选后计数续接并吸附新终值、切回 90 天恢复；浅色噪点 0.02；390×844 无横向溢出且 KPI 单列；reduced-motion 关闭环境/KPI/面板动画且筛选时数字直接吸附；无权限访客 forbidden 且看板 API 0 请求；截图目检登录深色、看板深/浅色、390px 移动端
  - Task8.3：清理：MySQL 19900–19999 段 RBAC/菜单/角色/关联/审批绑定/报销/考勤/登录与操作日志清理复核为 0，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部空闲；临时目录 `.tmp-task83` 删除
  - Task8.4（21:54 重新执行）：`EChartCanvas.spec.ts` 1→5 项（异步加载后 SVG 初始化/更新/resize/清理、加载期间 option 更新应用最新值、加载失败降级文案与重试入口、失败后点击重试重新加载并完成初始化、加载完成前卸载不初始化）；`DashboardView.spec.ts` 9→10 项（刷新中 `.is-spinning` 与完成后移除、4 KPI spotlight/4 面板 glow、指针坐标写入与离开清理、reduced-motion 跳过追踪）；`pnpm test` → **33 个测试文件 238/238 PASS**（Task8.3 基线 233 项 + 新增 5 项）
  - Task8.4（21:54 重新执行）：`pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过（`✓ built in 5.62s`）且无 >500 kB chunk 警告（`DashboardView-*.js` 46.48 kB / gzip 14.53 kB、`DashboardView-*.css` 24.99 kB / gzip 4.17 kB、`index-*.js` 433.83 kB / gzip 148.83 kB；ECharts 异步 chunk `components` 258.32、`charts` 257.88、`parseGeoJson` 243.23、`graphic` 148.48、`customGraphicKeyframeAnimation` 143.82、`renderers` 33.48 kB 等均 <500 kB）
  - Task8.4（21:54 重新执行）：真实后端（JDK 25 既有 jar）+ Docker MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP（禁用扩展，1440×1000 与 390×844）E2E → **39/39 PASS**，0 未捕获异常、0 console.error、0 网络失败、0 非 2xx 响应；临时种子 19900–19999 段（4 部门/5 用户/2 角色/3 菜单/9 审批绑定含 1 条驳回落在 30 天窗外/10 报销含 1 逻辑删除，90 天总额 ¥16,200、30 天 ¥4,600/26 考勤：2026-12 22 条含 8 状态 + 2026-11 4 条）；覆盖看板 5 张 ECharts 异步 ready、4 项 KPI 终值 1.55 小时 / 80.00% / ¥16,200.00 / 20.00% 与 `aria-label` 一致、审批流程 4 行、部门排行 8,200/5,300/2,700、桌面可见 `backdrop-filter` 6 个、运行中关键帧动画 18 个（模块 16 个全在伪元素）、DOM 713 节点、KPI/面板鼠标追踪柔光与坐标、Lenis 页面平滑滚动 `scrollY=318`、390px 无横向溢出/KPI 单列/排行表容器 `357>322` 容器内横向滚动 `0→35` 且页面纵向 `2549` 不动、reduced-motion 卸载 Lenis（native）/0 关键帧动画/环境层与伪元素 none/刷新图标不转/指针不追踪/过渡 ≤0.01ms/30 天筛选数字仅旧值-占位-新终值且结果 `1.56 小时 / 100.00% / ¥4,600.00 / 20.00%` 且 5 图立即可用、无权限访客 forbidden 且看板 API 0 请求；截图目检桌面浅/深、390px、reduced-motion 正常
  - Task8.4：清理：MySQL 19900–19999 段 RBAC/菜单/角色/用户/部门/审批绑定/报销/考勤/登录与操作日志清理复核均为 0，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部空闲；临时目录 `.tmp-task84` 删除
  - Task9.1：新增/扩展单元测试 6 类共 +12 项（`RbacQueryServiceTest` +2、`AuthServiceTest` +3、`WorkflowServiceTest` +1、`WorkflowBusinessCallbackListenerTest` +1、新增 `SecurityErrorHandlerTest` 3、`SecurityExceptionHandlerTest` 2）；定向运行相关 6 类 **52/52 PASS**（`WorkflowServiceTest` 27/27），随后全量 `.\mvnw.cmd -B test` → **344/344 PASS**（`oa-common` 5 + `oa-boot` 339），BUILD SUCCESS
  - Task9.1：`PermissionHttpIT` 10→12 项定向真实服务集成 → **12/12 PASS**；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（`OA_RUN_MYSQL_IT=true`，18 类）→ **97/97 PASS**（Announcement 4、Attendance 4、Dashboard 4、DataPermissionMysql 12、ExpenseApplication 6、FileCenter 3、FlowableIntegration 2、FormDefinition 4、LeaveApplication 5、MeetingRoom 4、Permission 12、PurchaseSealApplication 6、WorkflowBusinessCallback 5、WorkflowDefinition 7、WorkflowDiagram 3、WorkflowExecution 7、WorkflowQuery 5、WorkflowTracking 4），BUILD SUCCESS
  - Task9.1：清理核对 MySQL `sys_dept/sys_user/sys_role/sys_menu`（ID≥9000）、`sys_oper_log`/`sys_login_log`、`wf_business_binding`/`wf_process_variable`/`biz_approval_record`、`biz_leave_apply`/`biz_expense_apply`/`biz_purchase_apply`/`biz_seal_apply`、`attendance_record`/`meeting_booking`/`cms_notice`/`sys_file`/`wf_form_definition`、Flowable `ACT_RU_EXECUTION/ACT_RU_TASK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_RE_DEPLOYMENT` 均为 **0**；Redis `DBSIZE=0`；`docker compose down` 容器移除（保留命名卷）；基线日志删除、工作区仅含本次测试与文档改动
  - Task9.2：新增 11 个前端测试文件共 +84 项（设计系统 `GlassSurface` 5 / `MagneticButton` 6 / `ApprovalCard` 5 / `FluidTabs` 4 / `ToastIsland` 4，`auth` store 10，`permission` 指令 5，`dynamicRoutes` 6，路由守卫 15，`LoginView` 16，`AppShell` 8）；`pnpm type-check`（`vue-tsc -b`）通过；全量 `pnpm test` → **44 个测试文件 322/322 PASS**（基线 33 文件 238 项，0 失败/0 跳过，duration 27.65s）；`pnpm build` 通过（`✓ built in 5.96s`，无 >500 kB chunk 提示）
  - Task9.2：修复 `frontend/src/router/index.ts` 守卫首次命中动态路由 `return { path: to.fullPath, replace: true }` 丢失查询串/hash 的缺陷，改为 `{ path: to.path, query: to.query, hash: to.hash, replace: true }`；守卫测试验证首次访问 `/approvals?tab=todo` 保留 `tab=todo`、未知路径 `/does-not-exist?from=smoke` 完整进入 404 且不循环
  - Task9.2：`scripts/e2e-smoke.ps1`（真实 Docker MySQL/Redis/MinIO + JDK 25 既有后端 jar + Vite 5173 + Edge headless CDP）→ **10/10 步骤 PASS**（`SMOKE_OK steps=10 durationMs=7379`，0 未捕获异常、0 console.error、0 非预期失败请求）：未登录守卫与 `redirect`、空表单校验、错误密码统一提示并清空密码、正确登录进入看板空数据态与动态菜单、Ctrl+K 命令面板搜索“设计系统”回车跳转、Toast 展示关闭与主题切换持久化、刷新恢复会话/动态路由/主题、侧栏返回看板并退出登录、退出后访问 `/dashboard` 再次重定向登录、运行期诊断无异常
  - Task9.2：清理复核：MySQL `sys_dept`/`sys_user`/`sys_role`/`sys_menu`/`sys_user_role`/`sys_role_menu`/`sys_login_log`/`sys_oper_log` 的固定测试数据计数均为 **0**；Redis `DBSIZE=0`（脚本按测试前后键差集仅删本次新增 1 个令牌黑名单键，未执行全库 `FLUSHDB`）；`docker compose down` 完成（保留命名卷），8080/5173/9333 进程已停止，临时目录删除；后端代码、接口、OpenAPI（v0.19.0）、Flyway（V12）与依赖清单均未改动
  - Task9.3：`GlobalExceptionHandlerTest` 新增 2 项（包装 MySQL 死锁 SQLState 40001/1213、锁等待超时 1205 返回 HTTP 409 / code 40900「操作冲突，请稍后重试」且不泄露内部文本）；`WorkflowServiceTest` 适配任务锁预取+实例锁重读并覆盖撤回非发起人已结束 403 / 发起人已结束 409；全量 `.\mvnw.cmd -B test` → **352/352 PASS**（`oa-common` 8 + `oa-boot` 344，0 失败/0 跳过），BUILD SUCCESS
  - Task9.3：新增 `WorkflowConcurrencyHttpIT` 7/7 PASS（真实 RANDOM_PORT Tomcat + MySQL/Flowable + Redis 锁，class 用时 25.91s，0 失败/0 跳过）：同任务同幂等键 4 线程并发仅 1 次真实执行且重试 200 replay=true、同任务不同键恰好 1 个 200/1 个 409、同意 vs 驳回仅 1 个成功且记录一致、撤回 vs 同意 3 轮无 500 且终态/记录一致、同业务键 4 线程并发启动仅 1 个实例（同/不同键）、并行网关双分支同时同意均 200 且只推进一次、幂等键按操作人/动作/任务隔离（跨用户 403 / 已流转 409 空 data / 跨动作不重放）
  - Task9.3：业务并发定向 5/5 PASS（`LeaveApplicationHttpIT` 3、`ExpenseApplicationHttpIT` 1、`PurchaseSealApplicationHttpIT` 1）：年假 5 天并发两个 3 天申请仅 1 成功且拒绝文案准确提示可用 2.0 天、同键 4 线程重复提交仅 1 张申请且余额只冻结 3.0、其他员工复用同键创建自己的申请、已通过请假并发销假仅恢复 1 次 1.5 天、同一发票并发绑定仅 1 张报销且发票/明细/流程绑定一致、财务双人会签同时同意均 200 且顺序记录 3 条同意并流转到唯一总经理任务、总经理同意后 COMPLETED/APPROVED/归档时间写入
  - Task9.3：全量 `*IT`（`OA_RUN_MYSQL_IT=true`，真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO，19 类）→ **109/109 PASS**（0 失败/0 跳过），BUILD SUCCESS：Announcement 4、Attendance 4、Dashboard 4、DataPermissionMysql 12、ExpenseApplication 7、FileCenter 3、FlowableIntegration 2、FormDefinition 4、LeaveApplication 8、MeetingRoom 4、Permission 12、PurchaseSealApplication 7、WorkflowBusinessCallback 5、WorkflowConcurrency 7、WorkflowDefinition 7、WorkflowDiagram 3、WorkflowExecution 7、WorkflowQuery 5、WorkflowTracking 4
  - Task9.3：生产修复与验证：`WorkflowService` 任务命令统一 `executeTaskLocked`（任务锁 + 流程实例锁 2000ms 等待/20ms 重试 + 获锁后重读 `findActiveTask`）、18 个命令方法事务 `Isolation.READ_COMMITTED`、`withdrawInternal` 发起人鉴权提前；`GlobalExceptionHandler` 瞬态并发 SQL/Spring 异常转 409；`LeaveBalanceMapper.selectByUserAndYearForUpdate` 当前读修正提示；`docs/API.md` 补充 40900 与幂等约定，`docs/BACKEND_TESTING.md` 增第 6 节
  - Task9.3：清理复核：MySQL 27 张表（RBAC/日志/四类业务申请/审批记录/绑定/变量/余额/考勤/会议/公告/文件/表单 + Flowable 部署/运行/历史/意见）计数全为 **0**；Redis `DBSIZE=0`；MinIO `/data` 文件数 **0**；`docker compose down` 移除容器与 `oa_oa-net`（命名卷保留），3307/6379/9000/9001 端口空闲；临时日志 4 个删除；接口签名、OpenAPI（v0.19.0）、Flyway（V12）、依赖清单未变
  - Task9.4：全量前端 `pnpm test` → **45 文件 328/328 PASS**（基线 44 文件 322 项；新增 `token-contrast.spec.ts` 3 项、`AppShell.spec.ts` 3 项，并补强 LoginView/ToastIsland/ApprovalCard 断言），`pnpm type-check` 通过，`pnpm build`（`vue-tsc -b && vite build`）通过（`✓ built in 5.88s`，无 >500 kB chunk 告警）
  - Task9.4：令牌对比度单元测试：暗色 4 级文本最低 4.60:1、亮色最低 4.51:1；暗/亮全部语义色在 7 种实色表面最低 4.58:1；焦点环最低 3.01:1（≥3:1）；主按钮文字 4.56:1 / 5.54:1（≥4.5:1）
  - Task9.4：真实 Edge headless CDP E2E → **14/14 步骤 PASS**（`SMOKE_OK steps=14 durationMs=8596`，0 未捕获异常/0 console.error/0 非预期失败请求）：登录页 `lang/title/main/标签/可访问名称`、空表单 `role=alert`/`aria-invalid`/`aria-describedby`/聚焦账号/Tab 到密码并 `:focus-visible` 可见、错误密码关联错误并聚焦密码框、看板标题/地标/跳转链接/路由播报/可访问名称、跳转链接 Enter 焦点进主内容、通知弹层 Enter 打开聚焦 + Esc 归还、命令面板 combobox/listbox/activedescendant/aria-selected/选项 `tabindex=-1`/focus-within 焦点环/空态 role=status 且收起/ Esc 归还 `.command-trigger`/回车跳转后标题与路由播报/设计系统页可访问名称、Toast 实时区域与详情 aria 关联及折叠展开、主题持久化、刷新恢复、FluidTabs `→` 切换焦点同步、SpringModal dialog/aria-modal/标题描述/连续 8 次 Tab 不逃逸/Esc 归还/退出过渡收敛、`prefers-reduced-motion` 下原生滚动/无 Lenis/环境与标签 `animation-name:none`/无 >1ms 运行中动画/`scroll-behavior:auto`/`--duration-fast=0.01ms` 以及恢复后 Lenis 重新启用、侧栏返回标题与播报同步、退出标题恢复与主题保留、退出后守卫
  - Task9.4：清理复核：MySQL `sys_dept/sys_user/sys_role/sys_menu/sys_role_menu/sys_user_role/sys_login_log/sys_oper_log` 固定测试 ID 计数均为 **0**；Redis `DBSIZE=0`；8080/5173/9333 无监听；`docker compose down` 移除容器与测试网络（命名卷保留）；失败截图临时文件已删除；接口、OpenAPI（v0.19.0）、Flyway（V12）、依赖清单未变
  - Task10.1：`docker compose config -q` 通过；`docker compose build` 成功（后端 7 模块 Maven `BUILD SUCCESS`，含依赖下载约 126s；前端 `pnpm install --frozen-lockfile` + `pnpm build` 成功；镜像 `oa-backend:0.1.0`、`oa-frontend:0.1.0`；基础镜像精确版本 `eclipse-temurin:25.0.5.1_2-jdk-noble` / `25.0.5.1_2-jre-noble`、`node:24.15.0-alpine`、`nginx:1.29.3-alpine`）
  - Task10.1：`docker compose up -d` 后 5 服务全部 `running/healthy`（backend/frontend/minio/mysql/redis）；后端日志 `Started OaApplication in 7.88 seconds`，Flyway 连接 `jdbc:mysql://mysql:3306/oa`（MySQL 8.4）并完成迁移，无 ERROR/Exception；后端容器运行用户 `uid=999(oa)` 非 root；前端 Nginx 1.29.3
  - Task10.1：`pwsh -NoProfile -File scripts\compose-smoke.ps1` → **COMPOSE_SMOKE_OK checks=14**：5 容器 healthy；前端 `/` 200（len=1304）且 `X-Content-Type-Options=nosniff`、`X-Frame-Options=SAMEORIGIN`、`Referrer-Policy=strict-origin-when-cross-origin`、`Cache-Control=no-cache`；`/login` SPA 回退 200；`/healthz` 返回 `ok`；经 Nginx `/api/v1/health` 200 `code=0/data.status=UP`；直连后端 `/api/v1/health` 200 `UP`；`/v3/api-docs` 200（OpenAPI 3.1.0 JSON，len=154803）；`/doc.html` 200（Knife4j）；未认证 `/api/v1/auth/menus` 返回 HTTP 401 `code=40100`；静态资源 `/assets/index-*.js` 200 且 `Cache-Control: max-age=31536000`
  - Task10.1：真实浏览器 Edge headless 截图 `http://localhost:8088/login`，登录页（主题切换、账号/密码输入框、登录按钮、说明文字）正常渲染；验证后保留 5 个容器运行便于验收（8088/8080/3307/6379/9000/9001 暂被占用，停止执行 `cd deploy; docker compose down`，保留命名卷）
  - Task10.2：`pwsh -NoProfile -File scripts\demo-reset.ps1` → `DEMO_RESET_OK health=8088`（`docker compose down -v --remove-orphans` 清空 3 个命名卷后 `up -d --no-build --wait`，5 服务 healthy）；随后 `pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset` 退出码 0 → `DEMO_SEED_OK depts=6 users=11 roles=5 menus=70 workflowDefs=4 forms=4 announcements=4 rooms=3 bookings=4 attendance=209 files=4 leave=4 expense=5 purchase=3 seal=3 todos: manager_dev=3, manager_mkt=1, finance1=1, finance2=1, gm=2, dev1=0, dev2=0`
  - Task10.2：`pwsh -NoProfile -File scripts\demo-verify.ps1` → **DEMO_VERIFY_OK checks=39**（覆盖 11 账号登录与角色、权限点/菜单树、70 系统菜单节点与员工 403、数据库 6 表计数、4 流程定义、4 发布态表单、15 单据状态分布与采购/用印归档、员工数据范围、年假余额、待办分布、流程图节点边、看板三指标、公告概览/管理、会议室/预约、考勤月度/年假统计、文件下载与数据范围、登录/操作日志）
  - Task10.2：真实 Edge headless 浏览器走查 → **BROWSER_DEMO_OK checks=18**（0 未捕获异常/0 console.error/0 非预期 4xx/5xx）：dev1 登录进入工作台渲染审批/报销/考勤三面板（数据范围 9 个实例、报销总额 ¥12,202.50、月度出勤率 100%），公告中心已发布 3/未读 1 并展示 3 篇已发布公告，会议室预约 3 间且“我的预约”展示产品研发周会，考勤/文件中心/发起申请四类入口正常，访问 `/system/access` 被行级路由拦截；manager_dev 待办总数 3、gm 待办总数 2；hr_manager 公告管理展示草稿；admin 权限数 59、系统菜单查询成功显示 70 节点；截图保存于临时目录 `oa-demo-shots`（未纳入仓库）
  - Task10.2：重置方案早期尝试表级 TRUNCATE 破坏 Flowable `FLW_RU_BATCH` 元数据导致后端重启，已改为 `docker compose down -v` 删除 `mysql_data/redis_data/minio_data` 后 `up -d --no-build --wait` 重建并由 Flyway 重迁移 V1–V12，实测 5 服务全部 healthy；未重建/修改后端与前端镜像，OpenAPI v0.19.0 / Flyway V12 不变
  - Task10.2 追加（桌面单 JAR）：`.\mvnw.cmd -B -ntp test` → **352/352 PASS**（`oa-common` 8 + `oa-boot` 344，含 `HealthControllerTest`），BUILD SUCCESS；`pnpm build` 与 `mvnw -Pdesktop-package -DskipTests package` 成功生成 `oa-desktop.jar`（约 103 MB，含 `static/index.html`、`desktop/oa-full-demo.sql` 与 4 个内置附件）；`package-desktop.ps1` 输出 `DESKTOP_PACKAGE_OK`（`release/OA-Desktop/` + `release/OA-Desktop-通用版.zip`）
  - Task10.2 追加（桌面单 JAR）：临时空库 `oa_desktop_test` + `--desktop-auto` 实测：首次自动建表 74 张/11 用户/4 文件；11 个演示账号登录成功；4 个内置演示附件从 JAR classpath 回退下载 4/4；本地上传写入存储目录并可下载；refresh 轮换成功、旧 refresh 被拒、logout 后 access token 401；`manager_dev` 待办审批成功且同幂等键重放返回幂等结果；Edge headless 浏览器走查 **18/18 PASS**（0 异常/0 console.error/0 非预期 4xx/5xx）
  - Task10.2 追加（桌面单 JAR）：正式发布目录 `release/OA-Desktop/启动OA系统.bat`（Windows PowerShell 5.1 → `javaw.exe -Doa.desktop.app-dir=... -jar OA-Desktop.jar --desktop`）实测 GUI 预填 `127.0.0.1:3307 / oa_desktop / oa` 与密码；点击「启动 OA 系统」时 8088 被 Docker 前端占用，自动切换 **8089** 并首次自动导入独立库 `oa_desktop`（74 表/11 用户/4 文件）；`/api/v1/health` 返回 `"desktop":true`；Edge 浏览器走查（8089）**18/18 PASS**；附件下载 4/4、上传写入 `%APPDATA%\OA-Desktop\storage` 后可下载（测试记录/文件已清理）、refresh+logout 401 通过；窗口关闭触发「确认退出」后进程退出、8089 释放；修复配置路径发现（`-Doa.desktop.app-dir`）、桌面健康标识、Windows PowerShell 5.1 `java -version` stderr 处理与二进制安全 SQL 导出
  - 环境：Maven Wrapper 3.9.16（wrapper 3.3.4，`JAVA_HOME=D:\Tools\Java\jdk-25.0.5.1+2` 时 `mvnw -v` 显示 Java 25.0.5.1 / Eclipse Adoptium）；系统 Node v24.15.0、npm 11.12.1、pnpm 9.15.9、Git 2.50.1、MySQL 8.0.36 运行中；Docker Desktop 4.103.0 已按用户直接指令安装到 `D:\Tools\Docker`（WSL2 引擎实测可用，数据目录 `D:\Tools\DockerData`）
- 已知风险：
  - Spring Boot 4 生态较新（Jackson 3、模块化 starter 如 `spring-boot-starter-webmvc`、Spring Security 7、JUnit 6），后续编码须以 Boot 4 官方文档 + 实测为准，不能照搬 Boot 3 教程
  - Flowable 8.0.0 与 Spring Boot 4.2.1 + Java 25 + MySQL 8.4.13 已在 Task4.1 实测兼容（启动、建表、部署/启动/完成任务/历史查询/级联清理均通过），继续使用 Boot 4.2.1；后续升级 Spring Boot 或 Flowable 前必须重跑 `FlowableIntegrationIT` 与全新空库启动验证，Flowable 8 基于 Boot 4.0.2 编译，若未来出现 `NoSuchMethodError` 等二进制不兼容再评估升级 Flowable 或回退 Boot 4.1.4
  - 前端采用 2026-12 最新主版本（Vue Router 5.7.6 / Pinia 4.1.1 / Vite 8.4.5 / TypeScript 6.0.3），与旧教程 API 可能有差异，后续开发以官方文档 + 类型检查实测为准
  - 当前前端 App Shell 已为 Task2.4 的悬浮 Liquid Glass 外壳（`AppShell.vue` 仅布局，玻璃材质由 `GlassSurface` 统一提供）；业务占位页仍为实色表面卡片，后续页面禁止私写玻璃材质
  - Task2.1/2.4：主题默认跟随系统 `prefers-color-scheme`（仅启动时解析），手动切换已接入顶栏按钮与命令面板，调用 `applyTheme(theme, { persist: true })` 写入 `oa-theme` 并同步更新唯一的动态 `meta[name="theme-color"]`；未持久化时运行中不监听系统主题变化
  - Task2.1/2.4/2.5：`AppShell.vue` 已用 `GlassSurface` 重构为悬浮玻璃侧边栏 + 顶栏；Task2.5 设计系统展示页 `/design-system` 已上线并完成系统化视觉/交互验收与截图/录屏，后续业务页面继续复用展示页与组件库同一套令牌
  - Task2.2：`motion-v@2.15.0`、`reka-ui@2.12.0`、`@lucide/vue@1.96.0` 为当前较新版本并已精确/主版本锁定；后续升级需重新跑 Task2.2 的交互验证（Reka UI 的 Tabs 以 `mousedown` 激活标签、Dialog 支持 `forceMount`，勿照搬旧版 Radix Vue API）。`lucide-vue-next@1.0.0` 已弃用，统一使用 `@lucide/vue`
  - Task2.2/2.5：六个基础组件均已通过 `src/design-system/index.ts` 聚合导出；由于 SFC 样式副作用，`SpringModal`、`FluidTabs`、`ApprovalCard` 也会随 barrel 进入主包（当前 `index-*.js` 399.16 kB / gzip 137.50 kB）。后续若主包继续膨胀，可将业务页改为按组件路径直接导入或配置 manualChunks。组件内全部使用设计令牌（`src` 除 `tokens.css` 外无硬编码颜色/rgba），使用 `color-mix()` 做语义色混合
  - Task2.2/2.4：`ToastIsland` 全局单例队列已在 `AppShell.vue` 挂载一次（位于根节点末尾）；其他页面禁止再次挂载，否则同一通知会重复渲染。`SpringModal` 为保留退出动画使用 `forceMount`，关闭态通过 `inert` + `pointer-events: none` 阻断交互（已在 Edge 实测关闭后不拦截底层点击），不要移除这些关闭态约束
  - Task2.2/2.4/2.5：同一视口 `backdrop-filter` 预算实测：仪表盘 2、命令面板打开 4、通知胶囊 3；设计系统展示页 base=5（外壳 2 + 材质舞台 1 + ApprovalCard 2）、Modal 打开 7、Toast 显示 6、Modal+Toast 峰值 8；新增浮层必须复用 `GlassSurface` 并继续控制在 ≤8，展示页不要继续增加常驻玻璃元素，非浮层内容使用 `--surface-*` 实色
  - Task2.3：Lenis 1.3.32 进入主包后 JS 体积由 108.27 kB 增至 135.03 kB（gzip 42.18→49.70 kB），属于阻尼滚动的固定成本；`autoRaf: true` 由 Lenis 自行调度 rAF，后续勿再手写第二套 rAF 循环
  - Task2.3：页面级滚动由 Lenis 接管（`html[data-smooth-scroll="lenis"]`），业务新增的内部滚动区须带 `overflow: auto/scroll`（`allowNestedScroll` 自动识别）或显式 `data-lenis-prevent`；下拉、表格、表单控件、`contenteditable`、可滚动容器已由 `shouldPreventSmoothScroll` 兜底，但自定义滚轮/虚拟列表仍建议加 `data-lenis-prevent`
  - Task2.3：`SpringModal` 打开时已通过 `lockScroll` 锁定背景并给 `.spring-modal__body` 加 `data-lenis-prevent`；后续 Drawer 复用同一对 `lockScroll/unlockScroll`（支持嵌套计数），不要直接操作 `overflow`
  - Task2.3：路由 `scrollBehavior` 返回 `false` 并自行调用 `scrollTo/scrollToTop`；浏览器前进/后退恢复位置时须先 `resizeSmoothScroll()` 同步重算 Lenis 高度上限再定位（否则新页面 ResizeObserver 尚未触发会夹紧到 0），该顺序已实测有效，后续修改路由时保留
  - Task2.3/2.4：已在 `base.css` 统一 `html { scrollbar-gutter: stable; }`，Modal/Drawer 锁定滚动不再横向抖动；CDP 验证 computed `stable`，后续勿移除
  - Task2.4/2.5：App Shell 主包体积为 JS 399.16 kB（gzip 137.50 kB）/ CSS 47.34 kB（gzip 8.58 kB），3388 modules；`DesignSystemView` 路由分包 JS 23.14 kB（gzip 8.81 kB）/ CSS 15.87 kB（gzip 2.53 kB）。后续新增页面应继续按路由懒加载，避免把 ECharts 等重库直接引入主包
  - Task2.5：`ApprovalCard` 的 `showActions` 为可选 Boolean，原先直接 `defineProps` 会被 Vue 布尔转换规则把缺省值转成 `false`，导致省略 prop 时不渲染批准/驳回按钮；已改为 `withDefaults(..., { showActions: true })`，展示页与默认调用方现在默认显示操作按钮，显式传 `false` 仍可隐藏
  - Task2.5：展示页 `/design-system` 已加入 `navigation.ts`，命令面板因此在原有 6 条基础上增加“设计系统跳转”共 7 条；后续新增导航/路由仍需同步 `navigation.ts` 并回归命令面板条数与搜索
  - Task2.5：`docs/showcase/task-2.5/` 提交 5 张 PNG 与 1 段 H.264 MP4 录屏（约 3.37 MiB），录屏由 Edge CDP `Page.startScreencast` 采集 551 帧后编码，无音频；后续若改版展示页需同步重拍截图与录屏
  - Task3.1：Flyway `V2__init_rbac.sql` 只建 6 张 RBAC 表与约束，不含演示数据；Task3.2 登录联调/测试如需账号须使用 BCrypt（`PasswordEncoder`）写入哈希，禁止明文；完整部门/用户/角色/菜单种子留给 Task10.2
  - Task3.1：`sys_dept` / `sys_menu` 的 `parent_id=0` 为虚拟根，未建自引用外键；服务层必须维护 `ancestors`（不含自身的祖先路径，如 `0,1,3`）并防止把部门移动到自身或其后代下（移动部门需事务内同步更新全部后代 `ancestors`）
  - Task3.1：`sys_dept.leader_user_id`、各表 `created_by/updated_by` 为逻辑引用无外键；`sys_user.dept_id` 为 RESTRICT 外键，部门下有用户时不能物理删除（业务默认逻辑删除 `deleted=1`）
  - Task3.1：唯一键 `username`、`dept_code`、`role_code`、`role_name`、非空 `permission` 不受逻辑删除影响（逻辑删除后不可复用）；`sys_menu.permission` 为唯一键，多个 NULL 允许但目录/无权限菜单应保持 NULL，避免按钮权限标识重复
  - Task3.1：角色 `data_scope` 仅允许 1~4（数据库 CHECK 强制）；Task3.4 实现数据权限时按启用角色取并集（有 4 全公司直接放行，否则按 3 本部门及下级 > 2 本部门 > 1 本人 合并），并始终过滤 `deleted=0` 与启用状态；`sys_user_role`/`sys_role_menu` 仅在物理删除用户/角色/菜单时 CASCADE，逻辑删除不会自动清理关联
  - Task3.1：RBAC 表结构已应用到本机命名卷 `oa_mysql_data`（V2 已记录在 `flyway_schema_history`）；后续修改不得改 V2 脚本，必须新增 `V3__*.sql`
  - Task3.2：`OA_JWT_SECRET` 为必填环境变量，UTF-8 至少 32 字节；缺失或过短会在启动绑定 `JwtProperties` 时 fail-fast；`deploy/.env.example` 仅含占位符，禁止把真实密钥或本地 `.env` 提交到仓库。本地联调前需在 shell 设置 `OA_JWT_SECRET`/`OA_DB_*`/`OA_REDIS_*`（可后续将本机 `deploy/.env` 补充 `OA_JWT_SECRET` 便于复用）
  - Task3.2：访问令牌为无状态 HS256 JWT（默认 30 分钟），登出只把当前访问令牌 `jti` 写入 Redis 黑名单并撤销当前刷新令牌；刷新轮换前签发且未登出的旧访问令牌在自然过期前仍有效。若后续要求“退出后所有设备/全部历史访问令牌立即失效”，需增加按用户的令牌版本号或全量黑名单策略
  - Task3.2：刷新令牌采用一次性轮换（Redis `GETDEL`）；客户端必须保存最新 `refreshToken`，旧令牌重放返回 401；并发刷新同一令牌只有一个能成功。Redis 中只存刷新令牌的 SHA-256 摘要，不存原值；Redis 不可用时认证接口 fail-closed（不会跳过黑名单校验）
  - Task3.2/3.3：JWT 中的 `roles` 仍是签发时启用角色快照，仅作展示/排障；Task3.3 起接口 `ROLE_*` 与权限标识改为每次请求通过 `RbacQueryService` 实时查库生成，角色停用、按钮权限收回或菜单停用/隐藏在同一访问令牌的下一次请求立即生效。用户停用/逻辑删除由 `ActiveUserValidator` 在令牌校验阶段立即返回 401。代价是每个已认证请求增加数据库查询（用户状态、角色、菜单/权限），后续如成为瓶颈可在角色/菜单变更处引入短 TTL 缓存或版本号失效
  - Task3.2：`SecurityConfig` 白名单当前包含 `/api/v1/health`、`/api/v1/auth/login`、`/api/v1/auth/refresh`、OpenAPI/Knife4j 文档与 `/error`；`/api/v1/baseline` 等其余接口均需 Bearer 令牌；`/v3/api-docs`、`/doc.html` 目前为开发期公开，生产部署前应关闭或加访问控制
  - Task3.2：`JwtTokenService` 的 `iss` 默认值为普通字符串 `oa`（不是 URL）；Spring Security 的 `Jwt.getIssuer()` 会按 URL 解析并抛错，后续读取签发者请用 `getClaimAsString("iss")` 或配置合法 URL 格式 issuer
  - Task3.2（已由 Task3.3 扩展）：Task3.3 已新增 `GET /api/v1/auth/me`（当前用户资料 + 权限标识集合）、`GET /api/v1/auth/menus`（可见目录/菜单树）与 `GET /api/v1/system/menus`（受 `system:menu:list` 保护的只读菜单树），详见 `docs/API.md` 与 `docs/RBAC.md`
  - Task2.4/3.3：导航已改为后端动态菜单驱动，`src/layouts/navigation.ts` 不再硬编码 `shellNavItems`，仅保留图标映射、菜单树分组与扁平化工具；新增前端页面必须在 `src/router/menuRegistry.ts` 登记 `component` 白名单键（如 `system/access/index`）并在 `sys_menu` 配置路径，否则不会注册路由/显示侧栏。侧栏与命令面板均读取 `useAuthStore().navGroups/navItems`，动态路由名固定 `menu-<菜单ID>` 并挂在 `shell` 父路由下；全局 Ctrl/⌘+K 监听仍在 `AppShell.vue`
  - Task3.3：前端会话保存在 `localStorage['oa.auth.session']`（accessToken + refreshToken）以支持刷新恢复；生产环境建议将 refreshToken 改为 HttpOnly + Secure + SameSite Cookie，并配合 CSP 降低 XSS 风险。`http.ts` 401 单飞刷新在同一页面并发请求间共享，但多标签页共用同一刷新令牌时可能因一次性轮换互相失效，后续可增加 `BroadcastChannel` 同步或服务端宽限期
  - Task3.3：`SecurityExceptionHandler` 以 `@Order(HIGHEST_PRECEDENCE)` 单独处理控制器方法级 `AccessDeniedException`/`AuthenticationException`，避免被 `oa-common` 的兜底 `Exception` 处理器误转为 500；后续新增全局异常处理器时保持该优先级，并确保 `@PreAuthorize` 拒绝返回 HTTP 403 `code=40300`
  - Task3.3：`sys_menu.component` 仅为前端白名单键，禁止直接动态 `import()` 后端返回值；`sys_menu.icon` 未命中回退 `Circle`；隐藏菜单（`visible=0`）不进入路由树但权限集合仍包含其 `permission`，禁止访问应使用 `status=0`。权限标识精确匹配，不支持通配符；空目录/不可访问父节点下的孤立菜单会被服务层裁剪
  - Task3.3：`/system/access` 仅作按钮权限演示与验证页，其中 `system:user:create`/`system:user:delete` 触发前端 Toast；真实用户管理接口后续必须各自加 `@PreAuthorize("hasAuthority('...')")`。数据库无种子数据与新增迁移（仍为 V2），演示账号/菜单统一留待 Task10.2 初始化
  - Task2.4：响应式断点为 `<= 1024px` 自动收起为 78px 图标栏、`<= 760px` 切换为悬浮抽屉；移动端抽屉打开时对 `#app-sidebar` 移除 `inert/aria-hidden`、workspace 加 `inert`、锁滚动并聚焦当前导航，遮罩/Esc 关闭归还焦点到顶栏菜单按钮，后续修改布局样式时保留这套可访问性语义
  - Task2.4：顶栏铃铛与命令面板“预览通知胶囊”共用固定 id `approval-preview` 的预览通知（重复触发替换而非叠加队列），真实通知在 Task6.5 接入 WebSocket/SSE 时改用唯一 id，并继续复用 `ToastIsland` 与 `useToast`；主题切换的 `meta[name="theme-color"]` 已改为唯一动态 meta（首屏内联脚本 + `theme.ts` 同步），不要恢复 media 双 meta 写法
  - Docker Desktop 4.103.0 在本机（Windows 11 家庭版 10.0.26200）以 per-user 方式全新安装时，自动创建 WSL2 数据盘 VHDX 会报 `failed to create virtual disk: The filename, directory name, or volume label syntax is incorrect.`（已定位为 Docker 调用 `CreateVirtualDisk` 时路径异常）；已用临时 WSL 发行版生成的 1TB ext4 VHDX 预置为 `D:\Tools\DockerData\disk\docker_data.vhdx` 绕过创建步骤，实测引擎与 `hello-world` 正常。**不要删除该 VHDX**；若被删除且再次启动报同错，按本文件“Docker Desktop 安装记录”重建
  - Docker Desktop `AutoStart=false`（保持默认关闭），Task1.4 使用 Docker Compose 前需先启动 Docker Desktop；新终端需重新打开以加载用户 PATH 中的 `D:\Tools\Docker\resources\bin`
  - 本机 MySQL80 占用 3306，因此 Compose 中 MySQL 默认映射宿主机 `3307`；后续后端本地联调（Task1.5+）须使用 `127.0.0.1:3307` 或在 `deploy/.env` 中改 `MYSQL_PORT`
  - MinIO 官方社区版镜像自 2025-10 停止发布且 `minio/minio` 仓库已归档，Compose 采用持续维护的社区构建 `pgsty/minio` 并固定版本 `RELEASE.2026-08-04T00-00-00Z`（与 MinIO S3 API/环境变量兼容，镜像内含 `mc`/`curl`）；最终交付文档需说明镜像来源，如后续改用 MinIO AIStor 或 Chainguard 镜像只需替换 `image`
  - 本地 `deploy/.env` 存有 Task1.4 生成的随机开发密码（仅本机，`git status` 已被 `.gitignore` 忽略）；禁止提交。若 `.env` 丢失，可复制 `.env.example` 重新设置
  - 本机 MySQL80 为已有实例，后续接入所需账号密码须由用户提供并写入未提交的 `.env`，禁止把真实密码提交到仓库
  - 后端启动依赖数据库：`application.yml` 通过环境变量 `OA_DB_PASSWORD`（可选 `OA_DB_USERNAME` / `OA_DB_URL`）注入密码，仓库不含真实密码；本地联调前需启动 Docker Desktop 并 `docker compose up -d`，再从 `deploy/.env` 注入环境变量运行。`mvnw test` 的 6 个单元测试不依赖数据库，可在无容器时运行
  - Task1.5/Task3.2：Knife4j 文档 `/doc.html`、`/swagger-ui/**`、`/v3/api-docs/**` 已在 Task3.2 的 `SecurityConfig` 白名单中显式放行（开发期公开）；生产前应关闭或加访问控制
  - Flyway 迁移脚本统一放在 `backend/oa-boot/src/main/resources/db/migration/`，后续数据库变更必须新增 `V7__*.sql` 等脚本，禁止手工改库不入脚本；当前已迁移至 V6（`sys_config` + RBAC 六表 + 登录日志/操作日志两表 + 工作流追踪三表 + 动态表单定义一表 + 请假申请三表），结构说明见 `docs/ER.md`
  - 实际数据库为 MySQL 8.4.13 LTS（Task1.4 已记录），总纲旧文字写 MySQL 8.0；本任务 JDBC/Flyway 在 8.4.13 实测通过
- Task3.4：数据权限是显式 opt-in（只对标注 `@DataPermission` 的 Mapper 语句生效）；未标注的 Mapper、`JdbcTemplate`、原生 JDBC 不会自动隔离。Task5 业务单据（请假/报销/采购/用印）及后续所有需隔离的列表、详情、导出、修改、删除语句必须标注注解，并确保业务表包含 `created_by`/`dept_id`（或显式指定列名）；服务层创建单据时写入当前用户 ID 与部门 ID
  - Task3.4：单条语句只支持一个 `@DataPermission` 规则（一个物理表）；多表关联仅过滤目标表；纯 XML 且无对应 Java Mapper 方法的语句不会被识别，需要时拆分查询或扩展注册机制
  - Task3.4：未认证、异步线程、定时任务、消息消费者没有 `SecurityContext` 时按 `NONE`（SQL `1 = 0`）处理（fail-closed）；后台全量任务需显式传递用户身份或使用 `@InterceptorIgnore(dataPermission = "true")` 跳过
  - Task3.4：每个带数据权限的查询会额外查询用户、角色与（按需）部门子树，当前未做请求级缓存；角色 `data_scope`、部门状态/部门树变更下一次查询立即生效。后续如出现性能压力可在请求级缓存解析结果并配套版本失效
  - Task3.4：`ALL` 不追加部门过滤，已停用/已删除业务数据仍由业务查询自身的状态/逻辑删除条件控制；`SELF`/`DEPT` 依赖 `created_by`/`dept_id` 非空且准确，归属字段为 `NULL` 的记录在本人/部门范围下不可见；停用或删除所属部门的 `DEPT`/`DEPT_AND_CHILD` 用户按无可见数据处理，不降级为本人
  - Task3.4：`@DataPermission` 在 MappedStatement 首次执行时解析并缓存（`ConcurrentHashMap`），非法表名/列名（非 SQL 标识符）会 fail-fast 抛 `IllegalStateException`；新增或修改注解配置后需回归对应测试
  - Task3.5：操作日志 AOP 只记录显式标注 `@OperationLog` 的控制器方法（当前为刷新令牌、退出登录、系统菜单查询）；后续新增写接口需按规范标注，未标注接口不会自动审计
  - Task3.5：方法级 `@PreAuthorize` 在进入控制器方法前拒绝的 403 请求不会进入切面，因此不写 `sys_oper_log`；如需越权拒绝审计，应在安全拦截层补充独立事件
  - Task3.5：审计日志为只追加表，当前无归档/清理接口与保留期策略；日志写入同步 + `REQUIRES_NEW` 独立事务，会增加一次短数据库连接，高并发下后续可改为有界队列异步写入
  - Task3.5：客户端 IP 仅取 `remoteAddr`，不信任 `X-Forwarded-For`；部署反代后需配置可信转发头策略；请求参数脱敏规则为字段名（忽略大小写/下划线/连字符）包含 password/passwd/pwd/secret/token/authorization/credential/privatekey；超过 4000 字符截断后可能不是合法 JSON
  - Task3.5：`system:log:list` 菜单/按钮种子数据随 Task10.2 初始化；日志查询不参与数据权限过滤，仅由按钮权限保护
  - Task4.1：`ACT_*`（39 张）由 Flowable 引擎 `flowable.database-schema-update=true` 自管，Flyway 只管理 `sys_*`（当前 V1–V3，共 9 张）；禁止手工改 Flowable 表结构或把 Flowable DDL 抄入 Flyway 脚本；多实例生产部署建议开启 `flowable.use-lock-for-database-schema-update=true`
  - Task4.1：不要移除 `FlowableDatabaseConfig`；MySQL Connector/J 26.10.0 在 Flowable `database-catalog` 为空时会跨库查找 `ACT_GE_PROPERTY`，同实例其他库有 Flowable 表时导致新库误判为旧版 schema 并升级失败（实测报 `Table 'xxx.ACT_GE_PROPERTY' doesn't exist` 后尝试 6.1.2.0→8.0.0.0 升级）；配置类自动绑定当前 `connection.getCatalog()`，如显式设置 `flowable.database-catalog` 则优先使用显式值
  - Task4.1：`flowable.check-process-definitions=false` 已关闭 `classpath*:/processes/` 自动部署；BPMN 流程定义统一在 Task4.2 通过 `RepositoryService` 部署管理，不要依赖资源目录自动扫描；`async-executor-activate=true` 会启动 Flowable 后台作业线程（已实测正常启动/随上下文关闭）；历史级别 `audit`
  - Task4.1：仅引入 `flowable-spring-boot-starter-process`，未引入 Flowable REST starter，`/process-api/**` 不暴露；后续流程接口必须走 OA 的 Controller + Spring Security + `@PreAuthorize`。IDM 表（`ACT_ID_*`）不承载 OA 用户体系（`ACT_ID_USER=0`），用户/角色/部门仍以 `sys_*` 为准，办理人使用 `sys_user.id` 字符串，不要用 `IdentityService` 做登录/权限校验
  - Task4.1：Flowable 官方 MySQL DDL 的 `ACT_*` 表为 InnoDB + `utf8mb3_bin`（与 `sys_*` 的 `utf8mb4_0900_ai_ci` 不同），中文变量实测正常，但流程名称/办理人/变量避免 4 字节 emoji；`ACT_GE_PROPERTY`（7 行）+ `ACT_ID_PROPERTY`（1 行）为引擎 schema 元数据常驻行，不属于测试残留；全新空库首次建表在本机 Docker MySQL 约 13 秒，后续启动仅快速校验
  - Task4.1：Flowable 集成测试/手工验证后必须级联删除测试部署（`repositoryService.deleteDeployment(id, true)`）并确认运行/历史实例与任务清零；不要对 `ACT_*` 表执行 TRUNCATE（会破坏 `ACT_GE_PROPERTY` 元数据与 `next.dbid`）
  - Task4.2：Flowable 8 的 BPMN 解析异常 `org.flowable.bpmn.exceptions.XMLException` **不继承** `FlowableException`，`ProcessDefinitionService` 已同时捕获 `FlowableException | XMLException` 并映射为 `400/40000`；cause 链含 `SQLException` 时不吞为 400 而原样抛出（全局 500）；修改部署异常处理时保留此区分
  - Task4.2：Flowable 8 部署校验阶段即拒绝不含可执行 `process` 的 BPMN（抛 `FlowableException`），对外统一提示“BPMN 部署失败：流程定义 XML 不合法或无法解析”；服务内 `definitions.isEmpty()` 的 `deleteDeployment(id, true)` 兜底分支保留用于防御。部署方法已加 `@Transactional(rollbackFor = Exception.class)`，Flowable 命令参与同一事务，失败不遗留部署/定义/字节资源
  - Task4.2：`flowable.process.enable-safe-xml: true` 已显式配置（Flowable 默认值），`DOCTYPE`/XXE 载荷实测被拒绝并返回 400；不要关闭 BPMN schema/BPMN 校验绕过
  - Task4.2：流程定义管理接口需要 `workflow:definition:list`（列表/版本）、`workflow:definition:deploy`（部署）、`workflow:definition:update`（启停）；菜单/按钮种子留待 Task10.2，当前无种子数据。列表/版本只读不写操作日志，部署/启停写 `sys_oper_log`（部署 `saveParams=false` 不保存 BPMN 正文，启停保存 `definitionId`）；流程定义不做数据权限过滤
  - Task4.2：启停仅调用 `suspend/activateProcessDefinitionById(id, false, null)`，只作用于单个定义版本，不影响已有实例；同状态幂等，并发竞争后重查结果，未达目标状态返回 `409/40900`。Task4.3 `WorkflowService` 启动流程时必须捕获“定义已挂起”的 Flowable 异常并转换为明确业务错误
  - Task4.2：列表固定按流程 key 升序、版本号倒序（Flowable `ProcessDefinitionQuery` 不支持按部署时间排序）；部署名称/时间通过 `DeploymentQuery.deploymentIds` 批量查询避免 N+1；XML 请求体上限 512KB，无 zip/multipart/流程定义删除/BPMN 设计器接口
  - Task4.2：非法 BPMN 会先由 Flowable 内部 `ParsedDeploymentBuilder`/`CommandContext` 打印 ERROR 原始堆栈再抛异常，接口已统一 400；如生产关注日志噪声可按 logger 配置过滤，但不要吞异常映射
  - Task4.3：`WorkflowService` 位于 `oa-workflow` 且不依赖 Web/Security/Redis，通过 `WorkflowOperatorProvider`/`WorkflowUserDirectory`/`WorkflowCommandGuard` 三个 SPI 端口由 `oa-boot` 适配；不要为了省事把 `SecurityContextHolder` 或 `StringRedisTemplate` 直接引入 `oa-workflow`
  - Task4.3：Redis key 前缀统一 `oa:wf:`（锁 `oa:wf:lock:<lockKey>`、幂等 Hash `oa:wf:idem:<idempotencyKey>`）；锁 TTL 15 秒、普通幂等 10 分钟、催办 60 秒；Redis 不可用时命令 fail-closed 返回 `500/50000`，不降级裸跑。测试/运维清理时同时清理 `oa:wf:*` 与 `oa:auth:*`
  - Task4.3：幂等重放键按“操作人 + 动作范围 + 请求头或自然键”区分；同一操作人对同一任务重复同意/驳回/催办（无新 `Idempotency-Key`）会直接重放首次结果而不报“任务已处理”，这是有意行为；需要重复发起不同动作（如驳回后再次驳回不同意见）时必须使用新的 `Idempotency-Key` 或目标节点不同（自然键含目标节点）。启动重放仅在旧实例仍运行时重放，旧实例结束后同 `businessKey` 可用原幂等键重新发起
  - Task4.3：加签共同签人门槛是 **服务层约束**：仅当审批经 `WorkflowService`/`/api/v1/workflow/tasks/{taskId}/approve` 时检查 `wfAddSignParticipants`，直接在 Flowable 中 `complete` 不会触发；Task4.4 待办查询必须纳入 `addSign` 身份链接与加签参与人变量（并正确展示委派 `PENDING` 任务），否则加签人/被委派人的待办会遗漏
  - Task4.3：委派采用 Flowable 原生 `delegateTask`/`resolveTask`：被委派人同意返回 `DELEGATE_RESOLVED` 并退回原办理人，原办理人需再次同意才推进；委派期间任务不能转办/加签/再次委派，被委派人可直接驳回。不要改成同意即完成，否则会绕过原办理人确认语义
  - Task4.3：三参重载 `startProcess(businessKey, formKey, variables)` 在 Task4.5 业务绑定表落地前把 `formKey` 同时当流程定义 key 与表单变量；Task4.5 已改为优先按同 `businessKey + formKey` 的最新绑定解析流程定义 key（无历史绑定时回退 `formKey`），HTTP 接口仍显式传 `processDefinitionKey`
  - Task4.3：流程变量仅支持字符串（≤2000）/布尔/有限数字，禁止 null、数组、对象，最多 50 项，变量名 `^[A-Za-z_][A-Za-z0-9_]*$` 且 ≤64；系统保留变量（`initiatorUserId`/`initiatorName`/`initiatorDeptId`/`initiatorRoles`/`businessKey`/`formKey`/`wfAddSignParticipants`/`wfAddSignApproved`/`wfUrgeCount`）不可被调用方覆盖
  - Task4.3：驳回目标节点仅校验“当前定义中存在且为 `UserTask`、不是当前节点”，不校验流程可达性/业务权限；驳回使用 `ChangeActivityStateBuilder.moveActivityIdTo`，跨分支回退需在具体 BPMN 设计时自行保证语义。撤回/驳回终止会保留 `/` 历史和评论，已实测 `ACT_HI_COMMENT` 在删除运行实例后仍存在
  - Task4.3：催办目前只累加任务局部变量 `wfUrgeCount` 并写 `urge` 评论，不发送站内信/WebSocket 推送；后续通知任务基于 `urge` 评论扩展。`/api/v1/workflow/**` 全部走 OA Controller + `@PreAuthorize`，未暴露 Flowable REST；8 个按钮权限种子数据留待 Task10.2
  - Task4.3：`WorkflowDefinitionHttpIT` 的 OpenAPI 版本断言已从 `v0.5.0` 更新为 `v0.6.0`；后续新增接口继续递增 `OpenApiConfig` 版本并同步测试断言
  - Task4.4：待办查询使用 `NativeTaskQuery` 原生 SQL 直查 `ACT_RU_TASK`/`ACT_RU_IDENTITYLINK`/`ACT_RU_VARIABLE`/`ACT_RE_PROCDEF`/`ACT_RU_EXECUTION`，并用 MySQL `FIND_IN_SET` 判断加签参与人与已同意人变量；仅适配 MySQL 8.4，若未来更换数据库或 Flowable 表前缀需同步改 SQL。**Flowable 8 的 `NativeTaskQuery.count()` 直接执行传入 SQL 并映射为 long**，因此计数与列表必须分别构造 `SELECT COUNT(*) ...` 与 `SELECT T.* ... ORDER BY ...`，不要合并成同一条 SQL
  - Task4.4：待办纳入条件与 `WorkflowService` 一致：`assignee=当前用户`，或 `addSign` 身份链接/`wfAddSignParticipants` 命中，且未在 `wfAddSignApproved` 中同意；委派 `PENDING` 仅被委派人可见，`delegationState` 仅输出 `PENDING`（`RESOLVED` 等非处理中状态归一为 null）；加签 `pendingUserIds` 为全部尚未同意的参与人（含原办理人）；`suspended` 字段仅提示流程定义挂起，待办仍返回
  - Task4.4：已办当前基于 Flowable 评论（`approve`/`reject`，`userId=当前用户`）在应用层过滤与分页，覆盖加签中间参与人与委派 `resolve` 退回；转办/加签/委派/催办/撤回不计入已办。`taskService.getCommentsByType` 会按类型读取全部历史评论，数据量大时存在内存与延迟风险，Task4.5 审批记录表落库后应切换为 SQL 分页查询并保留相同语义
  - Task4.4：抄送记录采用 Flowable 历史评论持久化，每个接收人写一条类型 `cc:<接收人用户ID>`、作者为当前操作人的评论（未填说明写“抄送”）；不使用运行期流程身份链接，因为 Flowable 流程结束时删除运行期身份链接并同步清理历史身份链接，无法支撑结束后“抄送我的”查询。同一流程对同一接收人只写一次，重复抄送为自然幂等；仅运行中流程可抄送（已结束 `409/40900`）；暂不支持撤回抄送、已读状态与抄送通知推送
  - Task4.4：流程状态派生规则：`endTime=null` → `RUNNING`；存在 `withdraw` 评论 → `WITHDRAWN`；`deleteReason` 以“驳回”开头 → `REJECTED`；其他非空 `deleteReason` → `WITHDRAWN`；否则 `COMPLETED`。结束流程状态按请求内缓存逐条查询 `withdraw` 评论（每页最多 100 条），后续可批量优化；用户撤回原因若以“驳回”开头且无评论的极端情况可能误判，正常经 `WorkflowService.withdraw` 均写 `withdraw` 评论不会触发
  - Task4.4：查询接口只读、不加 `@OperationLog`；`workflow:task:todo`、`workflow:task:done`、`workflow:instance:started`、`workflow:instance:cc-list` 为查询权限，`workflow:instance:cc` 为抄送写权限；种子数据留待 Task10.2。所有查询严格按 JWT 当前用户 ID 过滤，不提供跨用户/管理员视角，也不走 `@DataPermission`（Flowable 表不参与 MyBatis 数据权限拦截）
  - Task4.4：OpenAPI 升至 `v0.7.0`，`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT` 与新增 `WorkflowQueryHttpIT` 的版本断言需保持一致；新增接口继续递增版本并同步断言
  - Task4.5：`WorkflowTrackingService` 的写入（绑定/变量/审批记录/状态更新）必须与 Flowable 命令处于同一 Spring 事务；不要给追踪写入单独开 `REQUIRES_NEW`，否则命令回滚会留下幽灵记录。幂等重放与失败命令不写记录，测试需覆盖
  - Task4.5：三张追踪表无外键（业务单据或 Flowable 历史清理不应阻断追踪数据）；清理测试/运维数据需按 `business_key` 或 `operator_id` 范围同时删除 `biz_approval_record` → `wf_process_variable` → `wf_business_binding`，`WorkflowExecutionHttpIT`/`WorkflowQueryHttpIT`/`WorkflowTrackingHttpIT` 的 `cleanUp` 与残留断言已同步纳入
  - Task4.5：`wf_process_variable` 仅保存启动时点变量快照，运行期由 Flowable 更新的变量不回流；数值编码 `Double/Float` 先校验有限值再 `BigDecimal` 规范化（零存 `"0"`，去尾零），读取时整数还原 `Long`、小数还原 `BigDecimal`，非法值拒绝启动（`400/40000`）
  - Task4.5：`biz_approval_record.comment_text` 保存有效文案（含默认“同意”/“驳回”/“抄送”/“发起人撤回”等），而非调用方原始入参（原始入参在响应 `comment` 中可能为 `null`）；加签/抄送按目标用户逐人写行共用评论 ID；已办查询只认 `action IN ('APPROVE','REJECT')` 且 `operator_id=当前用户`，Task4.5 之前的历史评论不会回填
  - Task4.5：`wf_business_binding.process_status` 由 `WorkflowService` 命令路径更新，绕过服务直接操作 Flowable 不会同步；同一 `businessKey` 重新发起会产生多条绑定，默认取 `id` 最大最新一条，需查历史必须传 `processInstanceId`；绑定详情仅按 `workflow:binding:query` 权限控制，不限制发起人本人，且只读不写 `sys_oper_log`
  - Task4.5：OpenAPI 升至 `v0.8.0`，`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT`、`WorkflowQueryHttpIT` 与新增 `WorkflowTrackingHttpIT` 已同步断言；新增接口继续递增版本并同步全部 IT 断言
  - Task4.5 等待：用户批准继续 Task4.6（不得提前开发 Task4.6 节点状态与流转记录 API）
  - Task4.6：流程图仅展开主流程顶层节点与顺序流，子流程内部/边界事件细节不展开；历史未记录 `sequenceFlow` 时按相邻活动反推（经网关取最短路径），并行分支同时汇入同一节点且网关活动未记录时存在路径判定局限；每实例查询全量历史活动与运行期任务，暂不做缓存/批量聚合
  - Task4.6：读取审批记录/历史流程的流程状态口径与 `WorkflowQueryService` 保持一致（`withdraw` 评论 → `WITHDRAWN`；`deleteReason` 以“驳回”开头 → `REJECTED`）；`workflow:instance:diagram` 权限种子与 Task6.3 前端 SVG 流程图不在本轮范围；OpenAPI 升至 `v0.9.0`，既有 4 个 HTTP IT 断言已同步
  - Task4.6 等待：用户批准继续 Task5.1（不得提前开发动态表单与业务单据）
  - Task5.1：表单定义为全局资源，不做数据权限过滤；访问控制仅靠 `business:form:list/create/publish`，权限与菜单种子留待 Task10.2；`FormDefinitionHttpIT` 使用 10000 段临时 RBAC 并已清理
  - Task5.1：表单定义版本行不可变，无删除与原地修改接口；同一 `formKey` 并发创建由 `(form_key, version)` 唯一键保护，冲突返回 `409/40900`；版本上限 9999；发布时旧 `PUBLISHED` 归档，重复发布幂等，已归档版本可重发回滚（当前不校验回滚目标与已发布版本的版本高低）
  - Task5.1：schema 校验规则在服务端 `FormSchemaValidator` 与前端 `schema.ts`/`visibility.ts`/`validation.ts` 双端实现，必须保持契约一致；只支持 `schemaVersion=1`，未知属性一律拒绝，整体 ≤64KB、最多 60 字段/50 选项、条件组仅单层最多 8 条；`pattern` 仅作正则校验、不执行脚本表达式或任意 HTML；后续扩展字段类型/校验键/操作符需同步改两端与测试
  - Task5.1：前端动态表单请求后端已发布版本使用 `GET /api/v1/forms/definitions/published/{formKey}`，按 `business:form:list` 控制；`DynamicFormRenderer.vue` 隐藏字段保留内存但不参与校验、不进 payload，必填 `switch` 语义为必须开启，`validation.message` 仅用于格式/范围错误；修改语义时同步 `dynamic-form.spec.ts` 与 `DynamicFormRenderer.spec.ts`
  - Task5.1：前端新增 Vitest 5.1.2 / `@vue/test-utils` 2.6.0 / `happy-dom` 21.0.4 为 devDependencies，`pnpm-lock.yaml` 已更新；实验室页面仅登记组件白名单 `applications/index` 与别名 `forms/index`，真实路由/侧栏仍需 Task10.2 配置 `sys_menu`（path/component/permission），当前无种子时可作为组件与 API 验证页
  - Task5.1 等待：用户批准继续 Task5.2（不得提前开发请假申请与业务流程）
  - Task5.2：Flyway V6 新增 `leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail` 三表；`apply_no`（`LV-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`，`created_by`/`dept_id` 为数据权限归属列；明细按工作日存 `FULL(1.0)`/`AM(0.5)`/`PM(0.5)`，`start_date..end_date` 不得跨自然年，工作日暂按周一至周五（未接法定节假日），单次上限 60 天、跨度上限 92 自然日
  - Task5.2：年假余额按 `(user_id, balance_year)` 唯一，提交年假时原子 `frozen_days += days`，首次按 `oa.leave.annual-default-days`（默认 5.0）惰性初始化；`GET /balances/me` 未初始化时返回 `initialized=false` 且不落库；销假仅本人且 `APPROVED` 可办理，原子 `closeApproved` 置 `CLOSED` 并按实际结束边界计算取消天数，年假原子 `used_days -= cancelledDays`；原始明细不修改
  - Task5.2：提交幂等键按 `(created_by, request_id)` 唯一，同键重放返回首次结果（`idempotentReplay=true`，不比较请求体差异）；失败请求不占用幂等键；并发同键由唯一键兜底 `409/40900`，主表先插入再冻结余额以避免冲突留下冻结副作用
  - Task5.2：流程模板 `processes/leaveFlow.bpmn20.xml`（`leaveFlow`）默认不自动部署（`flowable.check-process-definitions=false`），需通过流程定义管理接口部署；启动变量含 `leaveType/days/startDate/endDate/startPeriod/endPeriod/deptApprover`，`days > 3` 时增加 `gmApprover`；部门负责人取 `sys_dept.leader_user_id`，总经理取启用角色 `GM` 下按用户 ID 升序首个启用用户，均须启用且非申请人本人；流程启动与请假单/明细/余额同事务，失败整体回滚；流程意外立即结束返回 `409/40900`
  - Task5.2：**审批回调监听器属于 Task5.5**，本任务未实现；当前经 `WorkflowService` 审批只推进 Flowable 流程，不会把 `biz_leave_apply.status` 从 `RUNNING` 更新为 `APPROVED/REJECTED/WITHDRAWN`，也不会把年假 `frozen_days` 结算为 `used_days` 或释放；`LeaveApplicationHttpIT` 用 SQL 模拟 `APPROVED + frozen→used` 后验证销假。Task5.5 落地时必须保证回调与 `WorkflowService` 同事务/幂等，并覆盖提交冻结后的全部终态
  - Task5.2：请假权限 `business:leave:list`（分页/详情/余额，只读不写日志）、`business:leave:create`（提交，`module=请假管理`/`operation=提交请假申请`/`CREATE`）、`business:leave:cancel`（销假，`operation=办理销假`/`UPDATE`）；列表/详情 `@DataPermission(table="biz_leave_apply")`，不可见详情/销假统一 `404/40400`；`@PreAuthorize` 拒绝不进入控制器切面不写日志；权限与菜单种子留待 Task10.2
  - Task5.2：OpenAPI 升至 `v0.11.0`，既有 6 个含 OpenAPI 断言的 HTTP IT（`FormDefinitionHttpIT`、`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT`、`WorkflowQueryHttpIT`、`WorkflowDiagramHttpIT`、`WorkflowTrackingHttpIT`）已同步；后续新增接口继续递增版本并同步全部 IT 断言
  - Task5.2：本任务仅后端，未改前端；发起申请动态表单页属 Task6.4，请假前端列表/详情/销假交互也不在 Task5.2 范围；`oa.leave.*` 配置在 `application.yml`（流程 key/formKey/businessType/总经理角色/默认年假额度/天数与跨度上限）
  - Task5.2 等待：用户批准继续 Task5.3（不得提前开发 Task5.3 及后续子任务）
  - Task5.3：Flyway V7 新增 `biz_expense_apply`、`biz_expense_item`、`biz_expense_invoice` 三表；`apply_no`（`EX-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`，`created_by`/`dept_id` 为数据权限归属列；明细 1–50 条、七类费用类别、`expense_date` 2000–2100 且不晚于当天；单条服务层上限 `1000000.00`、整单汇总上限 `9999999.99`、超过两位小数直接拒绝，总金额由服务端按明细汇总（请求不接收 `totalAmount`）
  - Task5.3：发票先上传后绑定：`POST /api/v1/expenses/invoices`（multipart 字段 `file`，默认上限 10MB、单用户未绑定上限 50 张）仅接受扩展名 `pdf/jpg/jpeg/png` 且魔数匹配的真实文件，服务端忽略客户端 `Content-Type` 并重新识别；对象键 `expense-invoices/yyyy/MM/<32位小写十六进制>.<pdf|jpg|png>`，元数据存 `biz_expense_invoice`（`sha256` 小写、`object_key` 唯一）；提交时 `invoiceIds` 默认最多 20 张且原子 `UPDATE ... WHERE uploaded_by=? AND apply_id IS NULL AND id IN (...)` 绑定；已绑定不可删，下载按所属报销申请数据权限；仅上传人可删未绑定发票，先条件删元数据再删 MinIO 对象（删除失败抛异常回滚）；元数据插入失败补偿删除已上传对象
  - Task5.3：MinIO 适配 `MinioExpenseInvoiceStorage` 使用 `io.minio:minio:9.0.4` + 显式 `com.squareup.okhttp3:okhttp-jvm:5.5.1`（okhttp 5.5.1 的 `okhttp` 制品仅为 KMP 元数据，Maven 不解析 Gradle module 元数据，缺 `okhttp-jvm` 会编译报 `okhttp3.MediaType/HttpUrl` 缺失）；`MinioClient` 惰性创建、首次操作确保桶存在；未配置凭据或 MinIO 不可用返回 `500/50000`，应用启动不探测 MinIO；`application.yml` 增加 `spring.servlet.multipart` 12MB/16MB 与 `oa.storage.minio.*`/`oa.expense.*`，`GlobalExceptionHandler` 新增 multipart 三类异常 → `400/40000`
  - Task5.3：提交流程：插入主表/明细 → 原子绑定发票 → 同事务 `WorkflowService.startProcess("expenseFlow", applyNo, "expenseForm", "expense", variables, Idempotency-Key)` → 回写流程实例；流程模板 `processes/expenseFlow.bpmn20.xml` 默认不自动部署，需通过流程定义管理接口部署；审批人：部门负责人取 `sys_dept.leader_user_id`，`totalAmount > oa.expense.finance-threshold-amount`（默认 `5000.00`）时需财务审批人（启用角色 `FINANCE` 下 ID 最小启用用户），均须启用且非申请人本人；流程变量含 `amount`、`needFinance`（服务端按阈值计算，网关条件 `${needFinance}`）、`title`、`itemCount`、`deptApprover`，需财务时加 `financeApprover`；流程启动失败整体回滚，流程立即结束返回 `409/40900`
  - Task5.3：当前 `financeApprove` 为**单人财务节点**（非多实例会签）；`biz_expense_apply.status` 审批后不会自动更新、年假/状态回调留 Task5.5，`payment_status` 仅初始化为 `UNPAID`（预留 `paid_at`/`paid_by`），打款动作留后续任务；**审批回调监听器属于 Task5.5**，本任务未实现；`ExpenseApplicationHttpIT` 直接调用 `taskService.complete` 验证网关路由
  - Task5.3：提交幂等键按 `(created_by, request_id)` 唯一，同键重放返回首次结果（`idempotentReplay=true`，不比较请求体差异）；失败请求不占用幂等键；并发同键由唯一键兜底 `409/40900`；重复键冲突需先插主表以避免产生明细/绑定/流程副作用
  - Task5.3：报销权限 `business:expense:list`（分页/详情/发票下载，只读不写日志）、`business:expense:create`（提交/上传发票/删除发票；操作日志 `module=报销管理`，`提交报销申请`/`上传发票`/`删除发票`）；列表/详情 `@DataPermission(table="biz_expense_apply")`，不可见详情/发票统一 `404/40400`；`@PreAuthorize` 拒绝不进入切面不写日志；无种子数据，权限与菜单留 Task10.2
  - Task5.3：OpenAPI 升至 `v0.12.0`，既有 7 个含 OpenAPI 断言的 HTTP IT（`LeaveApplicationHttpIT`、`FormDefinitionHttpIT`、`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT`、`WorkflowQueryHttpIT`、`WorkflowDiagramHttpIT`、`WorkflowTrackingHttpIT`）已同步；后续新增接口继续递增版本并同步全部 IT 断言
  - Task5.3：本任务仅后端，未改前端；报销前端列表/详情/上传页面留待后续前端任务；MinIO 仅做扩展名+魔数校验，不做病毒扫描/OCR 验真，生产建议独立最小权限服务账号与对象孤儿巡检（当前仅元数据插入失败即时补偿删除）
  - Task5.3 等待：用户批准继续 Task5.4（不得提前开发 Task5.4 及后续子任务）
  - Task5.4：Flyway V8 新增 `biz_purchase_apply`、`biz_purchase_item`、`biz_seal_apply` 三表（6 个唯一键、1 个 `ON DELETE CASCADE` 外键、11 个表级 CHECK），并重建 `chk_wf_process_variable_type` 允许 `LIST`；`apply_no`（`PO-YYYYMMDD-<8位大写十六进制>` / `SL-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`，`archive_no`（`ARC-` + `apply_no`）在提交时预留且唯一，`archived_at` 留待 Task5.5 归档；`created_by`/`dept_id` 为数据权限归属列
  - Task5.4：采购金额只信明细：请求不接收行金额或总金额，`PurchaseAmountCalculator` 逐行按 `quantity × unitPrice` 精确两位计算（超过两位小数直接拒绝），单行 ≤`1000000.00`、整单 ≤`9999999.99`，明细 1–50 条；用印 `contractAmount` 可空按 `0.00`，范围 0–`9999999.99`，`useDate` 不得早于今天，`copies` 1–100，六类印章 `OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER`
  - Task5.4：采购/用印统一走「部门负责人 → 财务多实例会签全员同意 → 金额严格大于阈值（默认 `50000.00`）追加总经理」流程：`financeApprovers` 为启用角色 `FINANCE` 全部启用用户剔除申请人后按 ID 升序取前 `max-countersign-users`（默认 20），不足 `min-countersign-users`（默认 2）返回 `400` 不落库；部门负责人/总经理与申请人相同直接 `400`；`highAmount` 由服务端按配置阈值计算后写入流程变量
  - Task5.4：`WorkflowService` 新增 `List<String>` 变量支持（非空、最多 20 项、每项 ≤128 且不含逗号/换行），`WorkflowProcessVariable` 新增 `TYPE_LIST="LIST"`，`WorkflowTrackingService` 以英文逗号快照/还原；旧「列表变量不支持」断言已改为不支持类型（Map）断言
  - Task5.4：**Flowable 8 并行多实例异步离开竞态修复**：默认 `parallelMultiInstanceAsyncLeave=true` 会在非最后一位会签人同意时异步完成多实例，下一位会签人紧接审批触发 `FlowableOptimisticLockingException`（`409/40900 流程状态已被其他操作变更`）；新增 `FlowableMultiInstanceConfig` 调用 `setParallelMultiInstanceAsyncLeave(false)` 使每个实例同步落库，两份 BPMN 显式 `completionCondition=${nrOfCompletedInstances == nrOfInstances}`；`FlowableMultiInstanceConfigTest` 2 项与 `PurchaseSealApplicationHttpIT` 连续会签已验证
  - Task5.4：提交流程均同事务启动并回写 `process_instance_id`，流程未部署/启动失败整体回滚（采购主表/明细、用印主表），失败不占用 `Idempotency-Key`；幂等键按 `(created_by, request_id)` 唯一，重放返回 `idempotentReplay=true` 不重复启动流程；并发同键 `409/40900`
  - Task5.4：权限 `business:purchase:list/create` 与 `business:seal:list/create`；列表/详情 `@DataPermission(table="biz_purchase_apply"/"biz_seal_apply")`，不可见统一 `404/40400`；写操作 `@OperationLog`（模块 `采购管理`/`用印管理`），只读零日志；无种子数据，菜单权限留 Task10.2；**审批回调监听器仍属 Task5.5**，本任务未实现，审批后单据状态保持 `RUNNING`
  - Task5.4：OpenAPI 升至 `v0.13.0`，全部 8 个含 OpenAPI 断言的 HTTP IT 已同步；`WorkflowExecutionHttpIT` 的旧列表变量拒绝断言同步更新为新错误文案（Map 类型被拒绝）；后续新增接口继续递增版本并同步全部 IT 断言
  - Task5.4：本任务仅后端，未改前端；`purchaseFlow`/`sealFlow` 默认不自动部署，需经流程定义管理接口部署；采购/用印前端列表与详情页面留待后续前端任务
  - Task5.4 等待：用户批准继续 Task5.5（不得提前开发 Task5.5 及后续子任务）
  - Task5.5：回调采用 Spring 领域事件 + 同步 `@EventListener`，只在经 `WorkflowService`（启动/同意/驳回/撤回）进入终态时发布；绕过 `WorkflowService` 直接调用 `TaskService.complete/deleteProcessInstance` 不会触发事件，业务单据不会自动更新，运维/后续任务必须统一走服务或 HTTP 接口
  - Task5.5：`WorkflowBusinessCallbackListener` 强制 `Propagation.MANDATORY`，要求发布事件时必处于事务内；若后续新增事件发布路径不得移除事务或改为 `REQUIRES_NEW`，否则无法保证 Flowable 任务、绑定、业务状态与年假余额同提交/回滚
  - Task5.5：监听器同步执行且异常会回滚整笔审批，处理器内部耗时逻辑须保持短小；扩展新业务处理器时需沿用 `status='RUNNING' AND process_instance_id=?` 条件更新与明确 `BusinessException`，避免先查后改并发覆盖
  - Task5.5：事件匹配为 `businessType`/`formKey`/`processDefinitionKey` 任一忽略大小写命中，且首个 `supports` 处理器即返回；若配置多个业务共用相同 formKey/流程 key，需确保匹配优先级或调整配置避免误分发
  - Task5.5：年假余额异常（冻结天数不足/被外部改动）时审批返回 `409/40900` 并整体回滚，不产生"状态已通过但余额未结算"；生产若需人工调账必须先暂停相关审批或修复余额后重试；非年假类型只改状态不触余额
  - Task5.5：无新增 HTTP 接口、实体列或 Flyway 迁移，OpenAPI 保持 `v0.13.0`；只补充行为与文档；`archived_at` 仅审批通过写入，驳回/撤回保持空且不回收已预留的 `archive_no`
  - Task6.1：批量同意/驳回为前端按所选顺序串行调用既有单条 `approve`/`reject`，后端无批量事务接口；部分失败不会回滚已成功项，结果横幅/Toast 区分全成功/部分失败/全失败并在失败明细展示业务标识，用户需按失败项决定重试
  - Task6.1：批量选择仅作用于当前页/当前筛选结果，切换分页、筛选、视图模式或刷新列表都会清空选择，避免跨页误操作；Task6.2 接入单条审批抽屉后不得移除这一约束，除非改为服务端批量会话
  - Task6.1：卡片流页大小 6、批量列表页大小 10；业务标识/当前节点筛选防抖 320ms，流程类型立即生效，请求并发通过 `AbortController` + 请求序号丢弃过期响应；新增筛选字段时须复用同一防抖与序号封装
  - Task6.1：列表键盘处理仅在非输入控件聚焦、未打开弹窗、非加载中且当前视图有数据时生效，并忽略 Meta/Ctrl/Alt 组合；新增全局快捷键前需检查可编辑/可交互元素判定，避免与输入框、按钮、Tab 冲突
  - Task6.1：`ApprovalCard` 新增 `blur` prop 默认 `true`，审批中心卡片流显式 `blur=false` 控制同屏 `backdrop-filter` 实测 5 个（≤8）；后续新增页面/浮层不得在卡片上恢复常驻模糊，保持玻璃仅用于 Shell/Hero/Modal 等控制层
  - Task6.1：视图模式持久化键 `oa.approvals.view-mode`（`cards`/`list`，非法值回退 `cards`）；缺少 `workflow:task:approve` 与 `workflow:task:reject` 时 `ApprovalBatchTable` 的 `selectable=false` 禁用全部复选框并展示只读提示，新增审批类按钮权限时需同步该判断
  - Task6.1：后端无改动、无新增接口/权限标识/Flyway 迁移（OpenAPI 保持 `v0.13.0`，Flyway V1–V8）；`approvals/index` 菜单与相关权限种子仍未入库，留 Task10.2；单条审批抽屉、常用语胶囊、转办/加签与流程时间线留待 Task6.2/Task6.3
  - Task6.1 等待：用户批准继续 Task6.2（不得提前开发单条审批抽屉、流程时间线及后续任务）
  - Task6.2：转办/加签目标当前通过用户 ID 文本输入（后端暂无用户目录搜索接口）；前端校验正整数、非当前办理人、加签不能包含当前操作人自己/当前办理人且去重保序，用户存在性、启用状态、已有参与人/委派/加签阻塞等仍由后端兜底；后续接入用户选择器时保持请求字段 `targetUser: Long` / `users: Long[]` 不变
  - Task6.2：加签 `pendingUserIds` 为含原办理人在内的全部尚未同意参与人（后端待办查询语义）；列表标签「加签待 N 人」与成功 Toast「待共同同意 N 人」均展示全量待同意人数（实测加签 2 人后为 3 人），修改文案或标签时须保持与 `approval-presenter.ts` 口径一致
  - Task6.2：抽屉权限/状态阻塞：无权限模式不渲染，`suspended` 阻塞全部提交、`delegationState=PENDING` 阻塞转办/加签、`addSignTask` 阻塞转办，无可用模式仅展示只读提示；后端仍兜底校验，前端不得绕过该阻塞直接调用接口；抽屉打开时审批中心全局 J/K/Enter/Esc/X/Space 快捷键停用
  - Task6.2：抽屉打开后同屏可见 `backdrop-filter` 实测浅色 7、暗色 8（≤8）；Task6.3 若新增流程时间线玻璃节点图/浮层必须继续统计可见模糊层，保持峰值不超过 8
  - Task6.2：批量驳回保持不传 `targetNode` 即终止流程，退回指定节点仅在单条审批抽屉提供；批量选择不跨页/筛选保留等 Task6.1 约束未变
  - Task6.2：后端无改动、无新增接口/权限标识/Flyway 迁移（OpenAPI 保持 `v0.13.0`，Flyway V1–V8）；`approvals/index` 菜单与权限种子仍留 Task10.2；节点图/时间线已在 Task6.3 实现
  - Task6.3：流程节点图纯 SVG 自绘，不新增 CSS `backdrop-filter`（实测当前抽屉打开同屏可见模糊元素 5、390px 下 4，维持 ≤8 预算）；横向滚动容器带 `data-lenis-prevent`，活动节点自动滚动仅在存在 `ACTIVE` 且节点未完整可见时触发
  - Task6.3：流程轨迹严格受 `workflow:instance:diagram` 门控（无权限不发 diagram/transitions 请求并展示授权提示）；`ApprovalDrawer` 的 `canViewFlow` 默认 `false`，后续新增抽屉挂载点须显式传入 `auth.hasPermission(WORKFLOW_DIAGRAM_PERMISSION)` 的计算结果
  - Task6.3：`layoutWorkflowGraph` 采用 Kahn 拓扑分层并对环/回边按剩余节点顺序兜底，保证节点不丢失、不无限循环；若后续流程出现复杂并行/嵌套循环且需要精确环路布局，需扩展算法并同步单测
  - Task6.3：节点状态/连线状态时间线顺序完全以后端 §4.18 响应为准，前端不自行推导流程状态；后端无改动、无新增接口/权限标识/Flyway 迁移（OpenAPI 保持 `v0.13.0`，Flyway V1–V8）；`approvals/index` 菜单与权限种子仍留 Task10.2
  - Task6.3 等待：用户批准继续 Task6.4（不得提前开发发起申请动态表单页及后续任务）
  - Task6.4：`DynamicFormRenderer` 的 `fieldKeys` 只限定当前步骤的渲染与校验范围，内部仍保留完整 schema 值；`ApplicationStartView` 必须保持渲染器常驻（`v-show`），不得改为 `v-if` 卸载，否则返回步骤会丢失跨步骤输入与条件字段值
  - Task6.4：条件字段（请假 `handoverRemark`、用印 `contractAmount`/`counterparty`）隐藏时会由 `collectVisiblePayload` 与 `buildApplicationPayload` 双重过滤，不进入 payload/核对摘要；切换回可见类型时渲染器可能恢复此前内部保留的值，提交前仍会重新校验
  - Task6.4：前端工作日估算仅按周一至周五（不含法定节假日调休），与后端 `LeaveDateCalculator` 当前口径一致；最终请假天数、年假冻结与分支路由以后端为准
  - Task6.4：采购/用印审批路径预览按“至少 2 名有效财务用户会签”展示；实际会签人数与金额阈值由后端配置和启用财务用户解析决定，前端仅做提示性预览
  - Task6.4：同签名幂等重试仅覆盖相同 `{type,payload}` 的失败重试；若用户在失败后修改任一字段，会生成新幂等键并作为新请求提交，这是预期语义
  - Task6.4：后端无改动、无新增接口/权限标识/Flyway 迁移（OpenAPI 保持 `v0.13.0`，Flyway V1–V8）；`applications/index` 菜单与 `business:*:create` 权限种子仍留 Task10.2，真实页面依赖动态菜单下发该组件键
  - Task6.5：实时通知为单实例 JVM 内存通道（每用户回放最近 50 条/2 分钟、最多 5 条 SSE 连接、心跳 20s、连接 30m），不落库不持久化；服务重启/超过缓冲期后历史通知不补发，多实例部署需将 `RealtimeNotificationHub` 切换为 Redis Pub/Sub 或外部消息中间件；持久化站内消息中心（`msg_message`）不在 Task7.1 范围，留后续任务
  - Task6.5：`WorkflowService` 通知在事务提交后发布且异常仅记日志，确保不影响已提交审批；幂等重放和 noop 不重复发送。后续新增通知类型须继续走 `afterCommit` 并保持接收人去重/排除操作人规则
  - Task6.5：前端 SSE 使用 `fetch + ReadableStream`（EventSource 无法携带 Authorization），401 仅刷新令牌重试一次；登出/切账号必须 `stop(true)` 清空通知、`lastEventId` 与 `toast.clear()`，避免旧账号 Toast 残留串号
  - Task6.5：通知动作统一跳 `/approvals`，前端还会校验当前账号路由权限；无权限时标记已读并提示「无法打开通知目标」。工作流通知不持久化，刷新页面后面板清空属预期；公告通知由 `cms_notice` 持久化，刷新后从公告中心读取
  - Task6.5：后端无新增 Flyway 迁移（仍 V1–V8），OpenAPI 升至 `v0.14.0`；订阅接口只要求登录（任意启用用户），未新增菜单/按钮权限种子
  - Task6.5 后续：用户已批准并完成 Task7.1 公告通知与已读/未读统计；持久化站内消息中心（`msg_message`）留后续任务，不提前开发 Task7.2
- Task7.1：公告范围仅实现公告中心与已读统计（`cms_notice`/`cms_notice_read`），未实现持久化站内消息中心 `msg_message`；前端路由 `collaboration/index` 与 `announcements/index` 当前均映射公告中心，菜单/按钮权限种子仍留 Task10.2，真实部署需在种子中下发 `collaboration:announcement:*` 权限与菜单
- Task7.1：已读率接收人分母为“当前启用且未删除用户”实时口径：用户启停会即时改变历史公告的总接收人/未读/已读率；已读回执保留在 `cms_notice_read`，下架公告仍可查看统计但不再进入阅读列表与新增已读
- Task7.1：统计与已读写入时间统一秒精度（`LocalDateTime.now().withNano(0)`）以匹配 MySQL `DATETIME`，后续若改为毫秒精度需同步迁移列类型与测试；标记已读/一键已读对重复/并发请求幂等
- Task7.1：SSE 公告通知复用 Task6.5 单实例内存 Hub（无持久化/回放 2 分钟），服务重启后未在线用户不补发 Toast，但公告正文与未读状态可从公告中心重新获取；发布事务提交后发送，投递失败仅记日志
- Task7.1：`ToastIsland` 退出动画期间 DOM 仍保留旧节点，事件处理已改为基于 `data-toast-id` 查找当前队列 toast；后续修改 Toast 交互时不得恢复直接引用 `current.value`
- Task7.1：集成测试 `AnnouncementHttpIT` 使用 19000–19099 临时 RBAC/数据并在结束时清理；执行全量 IT 前需确保 E2E 临时 19100–19199 段 RBAC 已清理（权限标识唯一约束会导致 IT 种子重复），真实浏览器 E2E 使用独立临时 19100–19199 段数据并已清理
- Task7.1 等待：用户批准继续 Task7.2（不得提前开发后续任务）
- Task7.2：会议室与预约接口 6 个按钮权限（`collaboration:meeting:room:list`、`room:manage`、`booking:list`、`booking:manage`、`booking:create`、`booking:cancel`）无种子数据，菜单 `meetings/index` 与按钮权限留 Task10.2；前端 `meetings/index` 与 `meeting-rooms/index` 均映射 `MeetingRoomView.vue`
- Task7.2：时间冲突保护依赖 MySQL InnoDB 行锁：创建事务先对 `meeting_room` 行 `FOR UPDATE`，冲突查询 `selectConflictingBooking` 末尾 `FOR UPDATE` 不可删；若未来更换数据库或去除事务，需改用唯一约束/分布式锁重新保证并发安全
- Task7.2：预约时间按服务端本地时区（Asia/Shanghai）无偏移序列化，不做跨时区换算；不提供周期会议、参会人邀请/通知、会议审批流、会议室图片/签到/候补，持久化消息中心 `msg_message` 仍范围外
- Task7.2：停用会议室不取消已有预约，已有预约仍可查询/取消；停用后不可新预约。`MeetingRoomService.updateRoom` 状态更新未加前置状态条件（仅名称唯一键与唯一约束兜底），并发启停按最后写入生效，当前业务可接受
- Task7.2 等待：用户批准继续 Task7.3（不得提前开发后续任务）
- Task7.3：4 个考勤按钮权限（`business:attendance:list`、`clock`、`manage`、`annual:stats`）与 `attendance/index`、`attendance-records/index` 菜单无种子数据，真实部署需在 Task10.2 下发；前端白名单已同时映射两种组件键
- Task7.3：月度应出勤工作日仅按周一至周五估算（当月截至今日、过去月整月、未来月 0），不含法定节假日与调休；如后续引入节假日日历需同步扩展 `requiredWorkdays` 与单测/文档；年假 12 月使用分布按申请起始日期归属（非按天拆分），`CLOSED` 扣减已销假天数，余额以 `leave_balance` 为准且本任务不修改余额
- Task7.3：管理员补录/修正已校验目标员工数据范围（`canManageEmployee`，越权 `403/40300` 且不落库）；后续新增管理端写接口须继续按当前 `AttendanceScope` 校验目标归属，不能仅依赖前端员工下拉选项或读接口过滤
- Task7.3：打卡/补录时间按服务端时区（`Asia/Shanghai`）秒精度无偏移本地时间处理；配置项 `oa.attendance.{work-start,work-end,late-grace-minutes,early-leave-grace-minutes}` 默认 `09:00/18:00/0/0`（宽限 0–240），修改后需回归迟到/早退/工时单测；补录不改变 `leave_balance` 或请假申请状态
- Task7.3：真实浏览器 E2E 须清理/重建 Edge `--user-data-dir`（复用旧 profile 可能导致 Vite 模块动态 import 请求挂起、导航停在原路由且无控制台错误）；每个账号登录前清空 `localStorage` 会话，验证后删除临时 19500–19599 段数据
- Task7.3 等待：用户批准继续 Task7.4（不得提前开发后续任务）
- Task7.4：`collaboration:file:list/upload/download/delete/manage` 5 个按钮权限与 `files/index`、`file-center/index` 菜单无新增种子数据（`business:attendance:manage/annual:stats` 复用既有权限），真实部署需在 Task10.2 下发；前端白名单同时映射两个组件键
- Task7.4：文件中心为元数据软删除 + MinIO 对象尽力删除，不提供回收站/对象孤儿巡检；对象删除失败仅记 WARN 不回滚软删；对象键完全由服务端生成且 `FileView` 不暴露 `objectKey`
- Task7.4：文件下载接口不返回 `Content-Disposition`（仅真实 Content-Type + `Content-Length` + `X-Content-Type-Options: nosniff`），前端通过 `apiDownload` 读取 Blob 后按 `originalName` 保存；后续如增加直链下载/在线预览须使用独立短时令牌端点，不能将 Bearer 接口直接作为 `<a href>` 或恢复 PDF 的 `Content-Disposition`（浏览器 fetch 会挂起）
- Task7.4：`AppShell.vue` 在 `pagehide` 调用 `notificationStore.stop(true)`、`pageshow(persisted)` 重新 `start()`，释放整页跳转/往返缓存中的 SSE 连接；后续新增页面级长连接须同样处理页面离开生命周期，避免 HTTP/1.1 同域 6 连接耗尽导致接口排队
- Task7.4：考勤 Excel 单次导入上限 2000 数据行（≤10 MB、.xlsx/.xls 魔数+表头校验）、导出上限 5000 行；导入为逐行独立处理，失败行不阻断正确行，需要全量原子回滚的场景应先 `dryRun=true` 预校验；multipart 上限 22MB/26MB 需与 `oa.file.max-size-mb`（1–100）联动调整
- Task7.4 等待：用户批准继续 Task8.1（不得提前开发后续任务）
- Task8.1：`dashboard:metrics:view` 权限与数据看板菜单/路由无种子数据，真实部署需在 Task10.2 统一下发；前端看板接入留待 Task8.2
- Task8.1：平均审批耗时按 `wf_business_binding.started_at → finished_at` 自然秒（含周末/节假日、不扣暂停、不可拆分节点），精度为秒；后续如需节点级耗时可基于 `biz_approval_record` 扩展，不要改变现有字段语义
- Task8.1：通过率分母仅含 `COMPLETED + REJECTED`（排除 RUNNING/WITHDRAWN）；报销排行金额含所有状态且仅排除逻辑删除，`limit` 只截断 `records`，未截断总计字段需保持同步；考勤工作日仍按周一至周五估算且 `daily` 对未来日期输出 0
- Task8.1：日期筛选粒度为自然日，无时分秒参数；聚合查询实时聚合无缓存，Task8.2 看板如高频刷新需在前端做防抖/取消旧请求，避免重复压测数据库
- Task8.2：看板页面已接入三指标接口，并在无权限时不发请求、接口 403 时中止全部在途请求；`dashboard:metrics:view` 与看板菜单/路由种子仍留 Task10.2 统一下发（E2E `19900–19999` 临时种子不代表生产种子）
- Task8.2：报销趋势未新增后端接口，由前端以筛选结束月为终点近 6 个月并行调用 `expense-ranking?limit=1`（每次刷新/筛选 6 个请求）读取未截断 `grandTotalAmount/grandApprovedAmount` 缓存组装；如后续需要更长区间或更低请求数，再评估后端专用趋势聚合接口
- Task8.2：ECharts 按需引入仍使 `DashboardView` 路由 chunk 约 600.15 kB（gzip 202.51 kB），触发 Vite >500 kB 警告；Task8.4 性能预算需评估路由内异步加载/拆包或 chunk 策略，勿把警告当作已处理
- Task8.2：图表配色通过 `getComputedStyle` 读取 `tokens.css` 变量并经 `MutationObserver(html[data-theme])` 重算；tooltip 使用 `var(--shadow-lg)`/`var(--glass-blur)` 依赖全局令牌样式已加载；390px 下部门排行明细表在容器内横向滚动，不强行压缩金额列
- Task8.2 等待：用户批准继续 Task8.3（不得提前开发后续任务）
- Task8.3：环境层（AppShell 双层极光 + 网格 + 噪点、登录页极光 + 噪点）只使用 transform/opacity 低频动画、无实时 blur；噪点由共享 `--env-noise-texture` 180px 平铺 + `--env-noise-opacity`（暗 0.025/亮 0.02）soft-light 叠加；后续若继续叠加背景层，需在 Task8.4 性能预算中复核滚动/合成开销，保持克制
- Task8.3：模块变色仅作用于 KPI 顶栏 2px 伪元素（22s `background-position`）与光斑/面板双色叠层（24s/26s transform+opacity 交叉呼吸），不新增 `backdrop-filter`（桌面可见仍 6 个，5–8 预算内）；reduced-motion 下全部 `animation: none` 且仅保留静态色调
- Task8.3：`SpringNumber` 默认约 1.2s 收敛（stiffness 300 / damping 28 / mass 1）；金额/百分比/耗时按单位 `formatKey` 变化从 0 重计、同单位目标变化从当前值与速度续接；`min` 默认 0 防止回弹出现负值；无 rAF/`reduced-motion` 时直接吸附终值。后续 E2E/截图断言应等待 `data-settled="true"` 再校验终值
- Task8.3：`DashboardView` chunk 升至约 604.12 kB（gzip 203.73 kB），仍触发 Vite >500 kB 警告；微交互打磨与性能预算（含拆包/chunk 策略）留 Task8.4，不得视为已处理
- Task8.3：E2E 19900–19999 临时种子已清理，`dashboard:metrics:view` 与看板菜单/路由生产种子仍留 Task10.2；`docs/API.md` 无接口/版本变化（保持 OpenAPI v0.19.0），本轮不改
- Task8.3 等待：用户批准继续 Task8.4（不得提前开发后续任务）
- Task8.4：ECharts 改为图表挂载后异步加载（`echarts-loader.ts` + `EChartCanvas.vue`），看板首屏短暂显示“图表加载中…”占位并标记 `aria-busy`；加载失败显示降级文案与 `重试`按钮（重新调用加载），若浏览器缓存了失败模块导致重试仍失败则提示刷新；`DashboardView` chunk 已降至约 46.48 kB（gzip 14.53 kB），原 >500 kB 警告消除；约束：后续新增图表/组件仍须按需注册，不能把 ECharts 改回静态导入进路由 chunk
- Task8.4：微交互只增强视觉层（KPI 鼠标追踪柔光、图标微动、玻璃面板 `glow`、刷新图标旋转），不新增 `backdrop-filter`、不改变按钮/表格语义；GlassSurface 与 KPI 追踪均在触摸和 `prefers-reduced-motion` 下跳过坐标写入；后续加交互需保持桌面可见玻璃 6 个（预算 5–8）与运行中低频动画 ≤20 的实测基线
- Task8.4：ECharts 仍按内部模块拆为多个 <500 kB 异步 chunk（总量与既有相当，首次看板加载时并行拉取）；若后续继续减少请求数，可评估合并策略，但不得重新触发 >500 kB 警告
- Task8.4：E2E 临时种子已清理；`dashboard:metrics:view` 与看板菜单/路由生产种子仍留 Task10.2；`docs/API.md` 无接口/版本变化（保持 OpenAPI v0.19.0），本轮不改
- Task9.1：无状态 JWT 下用户停用/删除后已有访问令牌立即 401、刷新令牌也无法换新（已由 `PermissionHttpIT` 实测）；但若之后重新启用同一用户，未被登出且尚未过期的旧访问令牌会恢复有效，当前依赖 30 分钟 TTL 与登出黑名单控制；若需“停用即永久失效历史令牌”需新增按用户令牌版本号/全量撤销机制（本任务未擅自改表）
- Task9.1：业务回调依赖审批命令事务回滚 + 客户端同幂等键重试（`WorkflowBusinessCallbackHttpIT` 已验证），暂无自动重试/告警；高并发审批与并发幂等压测留 Task9.3
- Task9.1：后端测试未引入 JaCoCo 覆盖率门禁；测试矩阵与运行方式见 `docs/BACKEND_TESTING.md`，`*IT` 默认跳过、需 `OA_RUN_MYSQL_IT=true` 与真实 MySQL/Redis/MinIO 才执行
- Task9.2：E2E smoke 依赖本机 PowerShell 7、Docker、JDK 25、Node 22+ 与 Microsoft Edge（可用 `-EdgePath` / `OA_E2E_EDGE_PATH` 覆盖），固定使用 8080/5173/9333 并在运行前检测占用；未引入 Playwright/Cypress，无内置 trace/video/CI 浏览器矩阵，后续如接入 Linux CI 需适配或迁移
- Task9.2：`frontend/e2e/smoke-seed.sql` 使用固定测试 ID 19800–19899 与本地测试账号 `e2e_smoke_admin / DashE2e#2026`（固定 BCrypt 哈希），仅用于本地测试库；`smoke-cleanup.sql` 可重复执行；生产角色/菜单/看板权限种子仍留 Task10.2，不得把 smoke 种子当作生产种子
- Task9.2：前端组件测试未设置覆盖率阈值门禁；新增测试重点补基础组件、认证状态、动态路由/守卫、登录与 AppShell，`SystemAccessView` 与 `CommandPalette` 内部键盘细节分别由既有功能/真实 E2E（Ctrl+K 搜索回车跳转）覆盖，尚未做组件级逐项覆盖；a11y 专项留 Task9.4，越权/幂等/并发专项留 Task9.3
- Task9.3：同一流程实例内的审批、驳回、转办、加签、委派、催办、撤回与抄送共享实例锁串行执行（最多等待 2000ms，超时 409「操作正在处理中，请稍后重试」），不同流程实例仍完全并行；这是以单流程吞吐换一致性的取舍，未做高并发压测/性能基线
- Task9.3：任务级命令先抢任务锁（同任务并发未抢到快速 409），再等实例锁；同幂等键被锁拒绝后需客户端携带同一键重试才返回首次成功结果（10 分钟 TTL）；工作流实例锁依赖 Redis，Redis 不可用时返回 500「流程操作锁服务暂不可用」；后续接入压测需关注同实例热点请求排队耗时
- Task9.3：`WorkflowService` 18 个命令方法事务改为 `READ_COMMITTED`（拿到实例锁后重新读取最新任务，避免 MySQL REPEATABLE_READ 旧快照/旧 Task 导致外键失败或乐观锁冲突）；若后续在工作流命令中新增跨多次查询依赖同一快照的逻辑需复核隔离级别
- Task9.3：流程图与业务绑定列表按既有文档约定为权限点控制（持有 `workflow:instance:diagram` / 绑定查看权限即可查看对应流程），不属于流程参与人数据隔离；本轮未改权限模型，如需“仅参与人可见”需另立需求并同步前端/种子
- Task9.4：未引入 axe-core/Playwright 等第三方 a11y 扫描依赖；采用静态检查 + 组件测试 + 真实浏览器关键流程（登录/看板/设计系统）组合，审批中心、业务表单、考勤/会议/文件等页面未纳入本轮 E2E，不等同全站 WCAG 逐条认证
- Task9.4：对比度门禁针对实色表面上的文本/语义令牌；半透明玻璃、渐变主按钮、图表 canvas 等以最差实色估算，新增渐变/图片背景文字需单独复核；未用 NVDA/VoiceOver 做人工朗读测试
- Task9.4：移动抽屉 Tab 焦点陷阱由 happy-dom 组件测试验证（E2E 桌面视口）；标题层级存在 AppShell 顶栏 `h1` 与部分视图内部 `h1` 并存，不阻塞读屏但后续可统一为单一 `h1` + 视图 `h2`
- Task9.4：对比度与 E2E 均未接入远程 CI 门禁，需本地命令执行；`frontend/e2e/smoke.mjs` 现为 14 步，任何 UI 改动需同步维护 ARIA/键盘断言
- Task10.1：当前为单机演示部署，未配置 HTTPS/域名、容器资源 limits、日志轮转与集中监控；MySQL（3307）、Redis（6379）、MinIO（9000/9001）、后端（8080）映射到宿主机供调试，公网部署前需收敛暴露面（可删除对应 `ports`，仅保留前端 8088 入口）
- Task10.1：本地 `deploy/.env`（已 gitignore）已追加随机 48 字节 Base64 `OA_JWT_SECRET`（64 字符）与端口/桶配置；仓库仅保留 `.env.example` 占位符；其他环境首次部署必须自行生成 `OA_JWT_SECRET` 并复制 `.env.example`，否则 Compose 会以 `${VAR:?}` 报错阻止启动
- Task10.1：后端镜像基于 Ubuntu Noble JRE，健康检查依赖容器内 `bash` 的 `/dev/tcp`；若未来切换 distroless/alpine 无 bash 镜像需同步调整 healthcheck。前端构建依赖 pnpm 锁文件与 npm 源，干净构建需访问 Maven Central / npm 源（首次后端约 126s）
- Task10.1：当前数据库仅执行 Flyway V1–V12 建表，暂无演示账号与业务数据（登录页可打开但无法登录），种子数据由 Task10.2 负责；验证后 5 个容器保持运行，若需释放端口可执行 `cd deploy; docker compose down`（保留命名卷）（已由 Task10.2 解决：演示账号与业务数据已初始化，见下文）
- Task10.2：11 个演示账号统一密码为 `OaDemo@2026`（仅存 BCrypt 哈希），面向本机演示与验收；不得用于公网/生产环境，真实环境部署前应改密或停用演示账号
- Task10.2：`scripts/demo-reset.ps1` 与 `scripts/demo-seed.ps1 -Reset` 会执行 `docker compose down -v`，**删除** `mysql_data`、`redis_data`、`minio_data` 三个命名卷后重建并将演示数据恢复为初始状态；仅用于本地演示，生产或需保留数据的环境禁止执行
- Task10.2：演示单据、会议预约、公告与考勤日期按脚本执行当日动态生成（当前为 2026-12）；若间隔较长时间或跨月后到其他机器演示，建议先执行 `pwsh -NoProfile -File scripts\demo-reset.ps1` 再执行 `pwsh -NoProfile -File scripts\demo-seed.ps1`（或直接 `demo-seed.ps1 -Reset`）重新生成当月数据，并运行 `demo-verify.ps1` 复核；不加 `-Reset` 重跑会被脚本拒绝以防重复灌入
- Task10.2：表单中心演示定义 key 为下划线形式 `leave_form` / `expense_form` / `purchase_form` / `seal_form`（`formKey` 校验仅允许小写字母开头与小写/数字/下划线/短横线）；BPMN 模板与 `application.yml` 中既有 `form-key`（如 `leaveForm` 驼峰）未改动，二者存在命名差异但不影响流程运行；若后续要将动态表单定义与 BPMN 表单 key 绑定，需统一命名
- Task10.2：演示种子使用固定业务 ID（部门 101–106、用户 201–211、角色 301–305、菜单 1001–1011 页面目录 + 1101–1199 按钮）；后续新增测试种子不得复用这些 ID；`deploy/demo-seed.sql` 不含真实凭据，静态密码哈希仅对应公开演示密码
- Task10.2：未新增或修改后端/前端源码、OpenAPI 文档与 Flyway 迁移；后端运行镜像仍为 `oa-backend:0.1.0`（Task10.1 构建）；浏览器走查脚本与截图位于系统临时目录，未纳入仓库（Task10.3 将补演示脚本/录屏兜底）
- Task10.2 追加（桌面单 JAR）：桌面模式依赖外部 MySQL 8.x 与 Java 25 运行时；本机 `release/OA-Desktop/oa-desktop.properties` 预配置指向 Docker MySQL 的独立库 `oa_desktop`（127.0.0.1:3307，账号 `oa`），Docker 未运行时启动脚本会尝试拉起 Docker Desktop 与 `oa-mysql`；换机/改用本机 MySQL 时需在启动器窗口改填连接信息（目标库不存在且账号无建库权限时需管理员建库授权）
- Task10.2 追加（桌面单 JAR）：桌面模式为单机单用户设计，令牌刷新/黑名单、工作流锁与幂等缓存均在内存中，重启后登录态失效、幂等缓存清空；不适合多实例集群；`storage.dir` 等配置中的 Windows 路径在手工编辑 `.properties` 时须使用正斜杠 `/` 或双反斜杠（GUI 自动保存已正确转义）
- Task10.2 追加（桌面单 JAR）：`release/` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 含本机数据库密码/随机 JWT 密钥，已在 `.gitignore` 中排除，禁止提交、截图或外发；`desktop/oa-full-demo.sql` 必须保留 `--hex-blob` 导出方式，否则 Flowable 可序列化流程变量会损坏导致待办查询 500
- Task10.2 追加（桌面单 JAR）：桌面独立库 `oa_desktop` 与 Docker 演示库 `oa` 数据互不影响；Docker 版 `demo-seed.ps1 -Reset` 不会重置桌面库；桌面版与 Docker 版同时运行时，桌面上传的附件仅存当前 Windows 用户 `%APPDATA%\OA-Desktop\storage`，Docker 版无法读取
- Task10.2 等待：用户批准继续 Task10.3（不得提前开发后续任务）

---

## Task10.2 执行记录（2026-12-26 09:55）

### 当前执行子任务与状态

- 当前执行子任务：Task10.2 初始化演示数据：部门、用户、角色、流程、单据（用户回复“先清除应急数据，继续做10.2”）
- 状态：已完成待审批
- 起始提交：`355c48b`（Task10.1）
- 下一子任务：Task10.3 `docs/DEMO.md` 演示脚本与录屏兜底（等待用户回复“批准继续 Task10.3”，不得提前开发）

### 修改/新增文件

- 静态基础种子：
  - `deploy/demo-seed.sql`：6 个部门（101 星河科技有限公司根 + 102–106 总经办/产品研发部/市场运营部/财务部/人力资源与行政部，子部门 `ancestors='0,101'`）、11 个用户（201–211）、5 个角色（301–305：ADMIN/EMPLOYEE/DEPT_MANAGER/FINANCE/GM，对应 data_scope 4/1/3/4/4）、70 个菜单节点（11 个 M/C 页面与目录 + 59 个 F 按钮）、`sys_role_menu` 263 条授权；桌面端角色授权数：ADMIN 70、DEPT_MANAGER 57、EMPLOYEE 41、FINANCE 46、GM 49；全部页面组件键与 `frontend/src/router/menuRegistry.ts` 白名单核对
- 演示脚本与附件：
  - `scripts/demo-seed.ps1`：PowerShell 调用真实 HTTP API 生成动态演示数据，支持 `-Reset`（先重建干净数据卷再导入）、`-BaseUrl`（默认 `http://localhost:8088`）、`-Docker`、端口参数；若未加 `-Reset` 且 `sys_user` 非空会主动报错停止；内置 `Resolve-DockerCli`、`Wait-OaHealth`、`Invoke-OaSqlScalar`、`Invoke-OaRequest`、`Get-OaSession`、`Upload-OaFile`、`Get-OaTodoTask`、`Submit-OaApplication`、`Approve-OaTask`、`Reject-OaTask`、`Get-NextMonday`、`Get-PreviousWorkdays`
  - `scripts/demo-reset.ps1`：`docker compose down -v --remove-orphans` 删除三个命名卷后 `docker compose up -d --no-build --wait` 重建 5 个服务并轮询前后端健康接口，输出 `DEMO_RESET_OK health=8088`；脚本会警告将清空 `mysql_data/redis_data/minio_data`
  - `scripts/demo-verify.ps1`：39 项 API+数据库验收（账号/角色、权限点、菜单树、70 系统菜单与员工 403、数据库计数、流程/表单、单据状态与归档、数据权限、年假、待办、流程图、看板、公告、会议、考勤、文件、日志），输出 `DEMO_VERIFY_OK checks=39`
  - `scripts/demo-assets/`：`oa-demo-guide.md`、`attendance-leave-policy.md`、`travel-expense-categories.csv`、`weekly-report-template.md`，通过文件中心 multipart API 真实上传至 MinIO
- 文档：
  - `docs/DEPLOY.md`：标题与访问入口更新为 Task10.1/Task10.2，补充演示数据初始化章节、11 个演示账号表与统一演示密码、`demo-seed.ps1`/`demo-reset.ps1`/`demo-verify.ps1` 用法、重置警告与跨日期演示说明
  - `docs/PROGRESS.md`：更新当前状态、已完成列表、待执行列表、验证记录、已知风险、Task10.2 执行记录与下一步
- 未改动：后端/前端业务源码、Dockerfile、`docker-compose.yml`、OpenAPI（保持 v0.19.0）、Flyway 迁移（保持 V12）、依赖清单、`deploy/.env`（本地 gitignored，未提交）

### 执行命令

- 演示环境重建与初始化：`cd D:\Project\Java\OA; pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset`
- 独立重置验证：`pwsh -NoProfile -File scripts\demo-reset.ps1`
- 数据与接口验收：`pwsh -NoProfile -File scripts\demo-verify.ps1`
- 容器状态：`cd deploy; docker compose ps`
- 真实浏览器走查（临时脚本，不提交）：`$env:OA_DEMO_SHOT_DIR = 'C:\Users\XieYufeng\AppData\Local\Temp\oa-demo-shots'; node C:\Users\XieYufeng\AppData\Local\Temp\oa-demo-browser-check.mjs`
- 辅助：`Invoke-RestMethod` 调用登录/会议/看板接口核对数据；`docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4 "$MYSQL_DATABASE"'` 检查归档时间/表计数

### 演示账号（统一密码 `OaDemo@2026`，仅限本地演示）

| 账号 | 用户 ID | 姓名 | 部门 | 角色 | 演示用途 |
|---|---|---|---|---|---|
| `admin` | 201 | 系统管理员 | 总经办 | ADMIN | 全公司看板、系统管理 → 权限与菜单（70 菜单节点/59 权限标识） |
| `gm` | 206 | 赵启明 | 总经办 | GM | 总经理审批（待办 2 条：大额请假、大额采购） |
| `manager_dev` | 202 | 林晓峰 | 产品研发部 | DEPT_MANAGER | 研发部主管审批（待办 3 条） |
| `dev1` | 203 | 沈知行 | 产品研发部 | EMPLOYEE | 主演示员工（待办 0，看板/公告/会议/考勤/文件/申请） |
| `dev2` | 210 | 陆星野 | 产品研发部 | EMPLOYEE | 部门同事（请假/报销/采购单，待办 0） |
| `manager_mkt` | 204 | 周婉清 | 市场运营部 | DEPT_MANAGER | 市场部主管审批（待办 1 条） |
| `mkt1` | 209 | 顾南乔 | 市场运营部 | EMPLOYEE | 市场部员工（含被驳回单据） |
| `finance1` | 205 | 陈思远 | 财务部 | FINANCE | 财务审批/出纳会签（待办 1 条） |
| `finance2` | 208 | 许嘉宁 | 财务部 | FINANCE | 财务并行会签第二人（待办 1 条） |
| `hr_manager` | 207 | 孙雅婷 | 人力资源与行政部 | DEPT_MANAGER | 公告管理（含草稿）、会议室、考勤管理演示 |
| `hr1` | 211 | 苏念慈 | 人力资源与行政部 | EMPLOYEE | 人事行政员工 |

### 动态演示数据摘要（实测生成）

- 公告 4 篇（hr_manager 创建）：3 篇 PUBLISHED（新版 OA 上线通知-置顶/IMPORTANT、2027 元旦放假安排、员工考勤与年假管理办法修订说明）+ 1 篇 DRAFT（年度总结大会暨优秀员工评选活动预告）；已读记录使 dev1 概览为已发布 3/已读 2/未读 1。
- 会议室 3 间：云杉会议室（3F 东区 305，12 人）、青禾洽谈室（2F 西区 208，6 人）、星海多功能厅（5F 501，60 人）；会议预约 4 条：3 条 BOOKED（dev1 产品研发周会、manager_mkt 市场活动方案评审、dev2 前端架构升级评审）+ 1 条 CANCELLED（mkt1 品牌联名沟通会，取消原因“客户日程调整，改为下周沟通”）。
- 文件中心 4 个文件（真实 multipart 上传至 MinIO，均可下载 200 且字节数一致）：`oa-demo-guide.md`（GENERAL）、`attendance-leave-policy.md`（ATTENDANCE）、`travel-expense-categories.csv`（OTHER）、`weekly-report-template.md`（OTHER，dev1 上传）。
- 考勤 209 条：按执行日所在月份（2026-12）1 日至昨日共 19 个工作日 × 11 名员工补录；实测 normal=197、late=5、earlyLeave=3、leave=2、businessTrip=2，出勤率 99.04%（`requiredWorkdays=19`、`totalExpectedDays=209`）。
- 业务单据 15 张 + 20 次真实 Flowable 审批操作（平均审批耗时约 2 秒）：请假 4（1 APPROVED / 2 RUNNING / 1 REJECTED）、报销 5（2 APPROVED / 2 RUNNING / 1 REJECTED）、采购 3（1 APPROVED 已归档 / 2 RUNNING）、用印 3（1 APPROVED 已归档 / 2 RUNNING）；合计 APPROVED=5、RUNNING=8、REJECTED=2。
- 流程与表单：部署 `leaveFlow`、`expenseFlow`、`purchaseFlow`、`sealFlow` 4 个 BPMN 定义（均 v1）；发布 `leave_form`、`expense_form`、`purchase_form`、`seal_form` 4 个动态表单定义（均 v1 PUBLISHED）。
- 待办分布：manager_dev=3、manager_mkt=1、finance1=1、finance2=1、gm=2、dev1=0、dev2=0。
- 看板（admin 全公司视角）：审批实例 15（进行中 8/通过 5/驳回 2/已决 7），审批通过率 71.43%，均审批耗时 2 秒；报销总额 13,481.50（研发部 13,221.50 / 市场运营部 260.00），已通过 5,722.50；月度考勤 209 条、出勤率 99.04%。

### 验证结果摘要

- 重置与种子：`demo-reset.ps1` → `DEMO_RESET_OK health=8088`；`demo-seed.ps1 -Reset` 退出码 0 → `DEMO_SEED_OK depts=6 users=11 roles=5 menus=70 workflowDefs=4 forms=4 announcements=4 rooms=3 bookings=4 attendance=209 files=4 leave=4 expense=5 purchase=3 seal=3 todos: manager_dev=3, manager_mkt=1, finance1=1, finance2=1, gm=2, dev1=0, dev2=0`。
- 接口+数据库验收：`demo-verify.ps1` 退出码 0，**39/39 PASS**（`DEMO_VERIFY_OK checks=39`）。
- 真实浏览器：Edge headless（1440×1000）走查 **18/18 PASS**（`BROWSER_DEMO_OK checks=18`，0 未捕获异常/0 console.error/0 非预期 HTTP 4xx/5xx）；截图 10 张（登录后 dev1 工作台/公告/会议/考勤/文件/发起申请、manager_dev 审批、gm 审批、hr_manager 公告管理、admin 权限与菜单），人工目检渲染正常。
- 运行状态：5 个服务（mysql/redis/minio/backend/frontend）全部 healthy；当前数据库即演示种子生成后的状态；访问 http://localhost:8088 可直接用上表账号登录演示。
- 过程中修复：① 早期表级 TRUNCATE 清理破坏 Flowable `FLW_RU_BATCH` schema 版本元数据，改为 `down -v` 删除三数据卷后重建并由 Flyway 自动重新迁移 V1–V12；② 表单 key 大写被 `CreateFormDefinitionRequest` 拒绝，改为 `leave_form` 等下划线 key；③ 文件分类使用非法值 `POLICY/TEMPLATE` 被 400 拒绝，改为允许值 `GENERAL/ATTENDANCE/OTHER`；④ 采购/用印列表 DTO 无 `archivedAt` 字段，验收脚本改为查数据库 `archived_at IS NOT NULL`。

### 已知风险/待确认

- 统一演示密码 `OaDemo@2026` 仅适用于本机演示；公网/生产部署前必须改密或停用演示账号。
- `scripts/demo-reset.ps1` 与 `scripts/demo-seed.ps1 -Reset` 会删除三个命名卷并清空数据，禁止用于生产或需要保留数据的环境。
- 演示数据日期（考勤月份、会议预约、请假日期、公告时间）随执行日动态生成；跨月或到学校机房演示前建议重新执行 `demo-seed.ps1 -Reset` 生成当月数据并确认联网/离线演示方案（Task10.3 将补充演示脚本与录屏兜底）。
- 表单中心演示定义 key 为 `leave_form` 等下划线形式，与 BPMN 模板 `form-key`（`leaveForm` 等驼峰）存在命名差异但不影响流程运行；后续如要绑定需统一命名。
- 演示业务固定 ID 段为部门 101–106、用户 201–211、角色 301–305、菜单 1001–1199，后续测试种子不得复用。

---

## Task10.2 追加执行记录：桌面单 JAR 封装（2026-12-26 11:20）

### 当前执行子任务与状态

- 当前执行子任务：将 OA 打包封装成一份可桌面点击运行的 Java 程序，数据库使用 MySQL 连接存储（用户新需求，Task10.2 追加交付）
- 状态：已完成待审批
- 起始提交：`f108326`（Task10.2 演示数据）
- 下一子任务：Task10.3 `docs/DEMO.md` 演示脚本与录屏兜底（仍等待用户批准，不得提前开发）

### 新增/修改文件

- 后端桌面适配（`backend/oa-boot`）：
  - 新增 `src/main/java/com/oa/boot/desktop/OaDesktopLauncher.java`（Swing 启动器：配置输入/测试连接/启动 OA/打开浏览器/停止并退出；`--desktop-auto` 无界面模式；端口占用自动切换并区分桌面实例与 Docker 实例）
  - 新增 `desktop/DesktopConfig.java`（配置读写：`%APPDATA%\OA-Desktop\oa-desktop.properties`、JAR 同目录默认配置、随机 JWT 密钥；兼容 Spring Boot 4 嵌套 JAR URI）、`desktop/DesktopDatabase.java`（可建库、空库自动导入 `oa-full-demo.sql`、连接测试）、`desktop/storage/DesktopStorageSupport.java`、`LocalFileObjectStorage.java`、`LocalExpenseInvoiceStorage.java`
  - 修改 `OaApplication.java`（检测 `--desktop`/`--desktop-auto` 转交启动器）、`SecurityConfig.java`（放行非 API 静态/SPA 路径，`/api/**` 仍认证）、`SpaWebConfig.java`（新增，SPA 路由回退 `index.html`）、`TokenStoreService.java`（桌面模式内存令牌/黑名单）、`RedisWorkflowCommandGuard.java`（桌面模式内存锁与幂等缓存）、`MinioFileObjectStorage.java`/`MinioExpenseInvoiceStorage.java`（`@Profile("!desktop")`）、`HealthController.java`（响应新增 `desktop` 标志字段并更新测试）
  - 新增资源 `src/main/resources/desktop/oa-full-demo.sql`（以 `mysqldump --hex-blob` 导出的完整演示库结构+数据，二进制安全）与 `src/main/resources/desktop/storage/file-center/2026/12/` 4 个演示附件
  - 修改 `backend/oa-boot/pom.xml`：新增 `desktop-package` profile（`finalName=oa-desktop`，将 `frontend/dist` 打入 `static/`）
- 打包与启动脚本：
  - 新增 `scripts/package-desktop.ps1`（构建前端 + 桌面 JAR，组装 `release/OA-Desktop/`，读取 `deploy/.env` 生成本机配置，生成去除本机密码的 `release/OA-Desktop-通用版.zip`）
  - 新增 `scripts/desktop/启动OA系统.bat`、`scripts/desktop/launch-oa.ps1`（Java 25 定位、必要时自动拉起 Docker MySQL、启动 GUI）、`scripts/desktop/使用说明.txt`、`scripts/desktop/oa-desktop.properties.example`
  - `.gitignore`：新增忽略 `release/`
- 文档：新增 `docs/DESKTOP.md`；`docs/DEPLOY.md` 增补第 12 节桌面单 JAR 说明并更新标题；`docs/PROGRESS.md` 更新当前状态、已完成/待执行列表、验证记录、风险与本执行记录
- 本机环境：Docker MySQL 创建独立空库 `oa_desktop` 并授权给 `oa@%`；`release/OA-Desktop/oa-desktop.properties` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 含本机连接信息（未提交、不外发）

### 交付物与启动方式

- 发布目录：`D:\Project\Java\OA\release\OA-Desktop\`（`OA-Desktop.jar` ≈ 103 MB、`启动OA系统.bat`、`launch-oa.ps1`、`oa-desktop.properties`、`oa-desktop.properties.example`、`使用说明.txt`）
- 通用压缩包：`D:\Project\Java\OA\release\OA-Desktop-通用版.zip`
- 本机双击 `release\OA-Desktop\启动OA系统.bat` → 点击「启动 OA 系统」即可；默认访问 `http://localhost:8088`，被占用自动换端口（当前环境因 Docker 前端占 8088 → 自动使用 8089）
- 默认演示账号：`admin` / `dev1` 等，统一密码 `OaDemo@2026`

### 验证结果摘要

- 后端单元测试：`.\mvnw.cmd -B -ntp test` → **352/352 PASS**，BUILD SUCCESS。
- 临时空库自动模式（`oa_desktop_test` + `--desktop-auto`）：首次导入 74 表/11 用户/4 文件；11 账号登录、4 附件下载、本地上传/下载、refresh/logout 401、工作流内存锁审批与幂等重放全部通过；Edge 浏览器走查 **18/18 PASS**。
- 正式发布目录端到端：`启动OA系统.bat` → GUI 预填本机连接（127.0.0.1:3307 / oa_desktop / oa / 密码）→ 点击启动后 8088 被 Docker 前端占用自动切换 8089 → 自动导入 `oa_desktop`（74 表/11 用户/4 文件）→ `/api/v1/health` 返回 `"desktop":true` → Edge 走查（8089）**18/18 PASS**、4 附件下载 4/4、上传写入 `%APPDATA%\OA-Desktop\storage` 可下载（已清理测试记录/文件）、refresh+logout 401、窗口关闭确认后进程退出与 8089 释放全部通过。

### 已知风险/待确认

- 桌面版需要外部 MySQL 8.x 与 Java 25；本机预配置依赖 Docker MySQL 容器 `oa-mysql`（3307），启动脚本会尝试拉起 Docker Desktop/容器；换机或改用本机 MySQL 需在窗口改填连接信息。
- 桌面模式为单机单用户：令牌黑名单、工作流锁与幂等缓存在内存中，重启后失效/清空，不适合多实例集群。
- `release/` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 含本机数据库密码，不提交/不外发；`desktop/oa-full-demo.sql` 必须保持 `--hex-blob` 导出，否则 Flowable 序列化变量损坏。
- 桌面库 `oa_desktop` 与 Docker 演示库 `oa` 独立；桌面版上传附件仅保存在当前用户 `%APPDATA%\OA-Desktop\storage`，Docker 版不可见。

---

## Task10.1 执行记录（2026-12-25 23:48）

### 当前执行子任务与状态

- 当前执行子任务：Task10.1 Docker Compose 一键启动后端、前端、MySQL、Redis、MinIO（用户回复“继续 Task10.1”）
- 状态：已完成待审批
- 起始提交：`56b6ee3`（Task9.4）
- 下一子任务：Task10.2 初始化演示数据：部门、用户、角色、流程、单据（等待用户回复“批准继续 Task10.2”，不得提前开发）

### 修改/新增文件

- 容器编排与配置：
  - `deploy/docker-compose.yml`：保留 `mysql`/`redis`/`minio` 与命名卷、网络、健康检查，追加 `backend`（构建 `../backend`，镜像 `oa-backend:0.1.0`，注入 TZ/JAVA_OPTS/DB/Redis/MinIO/JWT 环境变量，`depends_on` 三个基础设施 healthy，bash `/dev/tcp` 健康检查，端口 `${BACKEND_PORT:-8080}:8080`）与 `frontend`（构建 `../frontend`，镜像 `oa-frontend:0.1.0`，端口 `${FRONTEND_PORT:-8088}:80`，`depends_on backend healthy`，`wget /healthz` 健康检查）；`OA_JWT_SECRET` 与密码使用 `${VAR:?}` 强校验
  - `deploy/.env.example`：补充 `FRONTEND_PORT=8088`、`BACKEND_PORT=8080`、`MINIO_BUCKET=oa-files`、`OA_JWT_SECRET` 占位说明、`BACKEND_JAVA_OPTS`、`NPM_REGISTRY` 与可选基础镜像覆盖项，保留既有密码占位符
  - `deploy/.env`（本地 gitignored，未提交）：追加随机 48 字节 Base64 `OA_JWT_SECRET`（64 字符）与 `OA_JWT_ISSUER/ACCESS_TTL/REFRESH_TTL`、`FRONTEND_PORT/BACKEND_PORT/MINIO_BUCKET`
- 后端容器化：
  - 新增 `backend/Dockerfile`：多阶段构建（`eclipse-temurin:25.0.5.1_2-jdk-noble` 用 Maven Wrapper 3.9.16 执行 `-DskipTests package` → `eclipse-temurin:25.0.5.1_2-jre-noble`），非 root 用户 `oa` 运行 `/app/app.jar`，支持 `JAVA_OPTS`，暴露 8080
  - 新增 `backend/.dockerignore`：排除 `**/target`、IDE、日志与临时文件
- 前端容器化：
  - 新增 `frontend/Dockerfile`：多阶段构建（`node:24.15.0-alpine` 安装 pnpm@9.15.9、`pnpm install --frozen-lockfile`、`pnpm build` → `nginx:1.29.3-alpine`），复制 `nginx.conf` 与 `dist`
  - 新增 `frontend/.dockerignore`：排除 `node_modules`、`dist`、`.vite`、`coverage`、`e2e` 等
  - 新增 `frontend/nginx.conf`：监听 80；`/api/` 同源代理 `http://backend:8080`（`proxy_buffering off`、`proxy_cache off`、`proxy_read_timeout/proxy_send_timeout 3600s`、透传 X-Forwarded-*、`client_max_body_size 26m`）；代理 `/doc.html`、`/v3/api-docs`、`/swagger-ui`、`/webjars`；`/healthz` 返回 `ok`；`/assets/` 一年缓存、`/index.html` 不缓存、其余 SPA `try_files` 回退；安全头与 gzip
- 文档与脚本：
  - 新增 `docs/DEPLOY.md`：架构图、访问入口、首次一键启动、环境变量表、Dockerfile/Nginx 说明、运维命令、冒烟脚本、实测结果、故障排查、已知边界
  - 新增 `scripts/compose-smoke.ps1`：14 项部署冒烟检查（5 容器 healthy、静态首页/安全头、SPA 回退、`/healthz`、同源与直连健康接口、`/v3/api-docs`、`/doc.html`、未认证 401）
  - 修改 `docs/PROGRESS.md`

### 执行命令

- 配置校验：`cd D:\Project\Java\OA\deploy; docker compose config -q`
- 镜像构建：`docker compose build`
- 启动与等待健康：`docker compose up -d` + 轮询 `docker compose ps --format json`
- 冒烟检查：`cd D:\Project\Java\OA; pwsh -NoProfile -File scripts\compose-smoke.ps1`
- 辅助实测：`Invoke-WebRequest` 探测入口/代理/文档/鉴权；Edge headless 截图 `http://localhost:8088/login`；`docker compose logs backend/frontend`；`docker compose exec backend id`；`docker compose exec frontend nginx -v`

### 验证结果摘要

- 构建：`docker compose build` 退出码 0；后端 7 模块 `BUILD SUCCESS`（约 126s）；前端 `pnpm build` 成功；基础镜像精确版本 `eclipse-temurin:25.0.5.1_2-jdk-noble`、`eclipse-temurin:25.0.5.1_2-jre-noble`、`node:24.15.0-alpine`、`nginx:1.29.3-alpine`。
- 运行：5 个服务 `backend/frontend/minio/mysql/redis` 全部 `running/healthy`；后端日志 `Started OaApplication in 7.88 seconds`，Flyway 连接 `jdbc:mysql://mysql:3306/oa`（MySQL 8.4）并完成迁移，无 ERROR/Exception；后端进程 `uid=999(oa)`；Nginx `1.29.3`。
- 自动化冒烟：**14/14 PASS，`COMPOSE_SMOKE_OK checks=14`**；含前端 `/`、安全头、`/login` SPA 回退、`/healthz`、同源 `/api/v1/health`（UP）、直连 `/api/v1/health`（UP）、`/v3/api-docs`（OpenAPI 3.1.0）、`/doc.html`（Knife4j）、未认证 `/api/v1/auth/menus` 返回 401 `code=40100`、静态资源缓存头。
- 浏览器：Edge headless 截图显示登录页完整渲染（OA 协同办公品牌区、RBAC/JWT 安全登录标识、账号/密码输入框、登录按钮、主题切换按钮）。
- 运行状态：验证后保留 5 个容器运行便于直接打开 http://localhost:8088 验收；停止并保留数据卷执行 `cd deploy; docker compose down`；当前 8088/8080/3307/6379/9000/9001 被容器占用。

### 已知风险/待确认

- 未配置 HTTPS/域名、容器资源限额、日志轮转与集中监控；适合本机单机演示，公网部署前需收敛端口暴露（仅保留前端入口）并补 TLS/网关。
- 本地 `deploy/.env` 已生成随机 JWT 密钥且未提交；其他环境首次启动必须复制 `.env.example` 生成 `OA_JWT_SECRET`（≥32 字节）并修改密码，否则 Compose 直接报错。
- 后端健康检查依赖运行镜像内 `bash` 的 `/dev/tcp`；未来若更换为无 bash 基础镜像需同步调整健康检查。
- 目前仅有 Flyway 表结构，无演示账号/业务种子，前端登录页可访问但无法登录；种子数据属 Task10.2，尚未开始。
- 干净构建后端需联网拉取 Maven 依赖（约 2 分钟）；前端依赖使用 `pnpm-lock.yaml` 锁定并默认走 npmmirror，可按 `.env` 的 `NPM_REGISTRY` 覆盖。

---

## Task9.4 执行记录（2026-12-25 23:35）

### 当前执行子任务与状态

- 当前执行子任务：Task9.4 可访问性、键盘操作、reduced motion 专项检查（用户回复“继续 Task9.4”）
- 状态：已完成待审批
- 起始提交：`7c3c079`（Task9.3）
- 下一子任务：Task10.1 Docker Compose 一键启动后端、前端、MySQL、Redis、MinIO（等待用户回复“批准继续 Task10.1”，不得提前开发）

### 修改/新增文件

- 生产/设计令牌修复（无接口、依赖、迁移改动，Flyway V12、OpenAPI v0.19.0）：
  - `frontend/src/design-system/tokens.css`：暗色 `--text-quaternary #63636d → #85858f`；亮色 `--text-tertiary #6e6e73 → #67676c`、`--text-quaternary #a1a1a6 → #69696e`、`--accent-blue-ink #0066d6 → #005fcc`、`--success-ink #1c8c3b → #14752f`、`--warning-ink #b35c00 → #9a4f00`
  - `frontend/src/router/index.ts`：新增 `formatDocumentTitle` 与 `router.afterEach` 按 `to.meta.title` 更新 `document.title`
  - `frontend/src/layouts/AppShell.vue`：新增路由播报 `role=status aria-live=polite aria-atomic=true`（`data-testid=route-announcer`）、通知弹层打开聚焦与 Esc/关闭按钮归还铃铛焦点、移动抽屉 Tab/Shift+Tab 循环焦点陷阱、折叠态导航 `aria-label`
  - `frontend/src/layouts/CommandPalette.vue`：动态 `aria-expanded`/`aria-controls`、`aria-autocomplete=list`、空态 `role=status`、选项 `tabindex=-1`、Home/End 键、`.command-panel__search:focus-within` 可见焦点环、关闭时回退聚焦 `.command-trigger`
  - `frontend/src/views/LoginView.vue`：错误关联 `aria-invalid`/`aria-describedby`/`role=alert`，空表单聚焦首个缺失项、接口失败清空密码并聚焦密码框
  - `frontend/src/design-system/SpringModal.vue`：打开记录触发元素、关闭 `nextTick` 后归还焦点
  - `frontend/src/design-system/ToastIsland.vue`：详情 `id` 与 toggle `aria-controls` 关联、实时区域 `aria-atomic=true`、队列计数 `aria-label`
  - `frontend/src/design-system/ApprovalCard.vue`：移除外层 `role=button/tabindex/keydown`，鼠标点击选中保留（忽略来自按钮/链接/表单控件的点击）；无自定义 `actions` 插槽且 `clickable` 时渲染原生“选择”按钮并带 `aria-label`
- 测试：
  - 新增 `frontend/src/design-system/__tests__/token-contrast.spec.ts`（3 项）
  - 修改 `frontend/src/layouts/__tests__/AppShell.spec.ts`（+3 项：通知弹层焦点/Esc 归还、路由播报与跳转链接、移动抽屉焦点陷阱；折叠用例补 `aria-label`）
  - 修改 `frontend/src/views/__tests__/LoginView.spec.ts`（补错误语义/焦点断言）
  - 修改 `frontend/src/design-system/__tests__/ApprovalCard.spec.ts`（改为断言无嵌套交互角色 + 原生选择按钮行为）
  - 修改 `frontend/src/design-system/__tests__/ToastIsland.spec.ts`（补 `aria-controls`/id/`aria-atomic`/队列 `aria-label` 断言）
  - 修改 `frontend/e2e/smoke.mjs`（10 步扩展为 14 步 a11y/键盘/reduced motion 检查）
- 文档：
  - 新增 `docs/ACCESSIBILITY.md`
  - 修改 `docs/FRONTEND_TESTING.md`、`docs/PROGRESS.md`

### 执行命令

- 单元测试与构建：`cd frontend; pnpm test`；`pnpm type-check`；`pnpm build`
- E2E：`cd D:\Project\Java\OA; pwsh -NoProfile -File scripts\e2e-smoke.ps1 -SkipBackendBuild -KeepInfra`（复用已启动基础设施），结束后复核 MySQL 8 表计数与 Redis `DBSIZE` 并 `docker compose down`

### 验证结果摘要

- 全量前端单元/组件：**45 个测试文件 328/328 PASS**（0 失败/0 跳过）；`pnpm type-check` 通过；`pnpm build` 通过（`✓ built in 5.88s`）。
- 真实浏览器 E2E：**14/14 PASS**（`durationMs=8596`，0 运行期异常/0 console.error/0 非预期失败请求），覆盖登录错误语义与焦点、标题/播报、跳转链接、通知弹层、命令面板、Toast、FluidTabs、SpringModal、reduced motion 与恢复、路由与退出守卫。
- 令牌对比度：暗/亮文本与语义色均 ≥4.5:1，焦点环 ≥3:1，主按钮文字 ≥4.5:1。
- 清理复核：MySQL 8 项固定测试计数全 0、Redis `DBSIZE=0`、E2E 端口空闲、容器与测试网络移除（命名卷保留）。

### 已知风险/待确认

- 未引入第三方 axe 引擎；审批/业务/考勤/会议/文件页面未纳入本轮 E2E a11y 走查，建议 Task10/11 前补人工走查。
- 未做 NVDA/VoiceOver 人工朗读验证；移动抽屉仅组件测试，未做真实触摸/软键盘测试。
- 玻璃/渐变背景文字对比度以最差实色估算；页面标题存在 AppShell 与视图双 `h1` 的层级改进空间。
- 对比度单测与 E2E 均未接入远程 CI 门禁。
- Task10.1 尚未开始。

---

## Task9.3 执行记录（2026-12-25 23:05）

### 当前执行子任务与状态

- 当前执行子任务：Task9.3 越权访问、幂等与重复提交、并发安全专项测试（用户回复“继续 Task9.3”）
- 状态：已完成待审批
- 起始提交：`9468925`（Task9.2）
- 下一子任务：Task9.4 可访问性（a11y）与无障碍专项（等待用户回复“批准继续 Task9.4”，不得提前开发）

### 修改/新增文件

- 生产代码修复（无接口签名/权限标识/依赖/迁移改动，Flyway V12、OpenAPI v0.19.0）：
  - `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`：新增 `executeTaskLocked`（任务锁 → 流程实例锁，与撤回/抄送共用实例锁；实例锁最多等待 2000ms、每 20ms 重试；拿到实例锁后以 `READ_COMMITTED` 重新 `findActiveTask` 读取最新任务）；18 个工作流命令方法事务改为 `Isolation.READ_COMMITTED`；`withdrawInternal` 先校验发起人身份（非发起人 403「只有流程发起人可以撤回」）再判断流程是否已结束（发起人 409）；更新 Javadoc 并发设计说明
  - `backend/oa-common/src/main/java/com/oa/common/exception/GlobalExceptionHandler.java`：`handleUnexpectedException` 识别异常链中的 SQLState `40xxx` / MySQL 1213 死锁 / 1205 锁等待超时与 Spring 并发异常类名，统一返回 409 / `40900`「操作冲突，请稍后重试」，不泄露内部异常文本
  - `backend/oa-business/src/main/java/com/oa/business/leave/mapper/LeaveBalanceMapper.java`：新增 `selectByUserAndYearForUpdate`（当前读 `FOR UPDATE`）
  - `backend/oa-business/src/main/java/com/oa/business/leave/service/LeaveApplicationService.java`：年假原子冻结失败后改用 `selectByUserAndYearForUpdate` 读取最新余额生成不足提示，修正并发场景提示“当前可用 0.0 天”而实际剩余 2.0 天的问题
- 新增测试：
  - `backend/oa-boot/src/test/java/com/oa/boot/it/ItConcurrencySupport.java`：并发测试辅助（`CountDownLatch` 线程就绪后同一时刻放行，30s 超时，异常透传）
  - `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowConcurrencyHttpIT.java`（新增 7 项，独立 ID 段 9600–9699 与 `WC-IT-*` 业务键，测试后清理并断言无残留）
- 扩展/适配测试：
  - `backend/oa-boot/src/test/java/com/oa/boot/it/LeaveApplicationHttpIT.java`（+3：并发年假不超冻、同键并发重复提交与跨申请人隔离、并发销假只恢复一次）
  - `backend/oa-boot/src/test/java/com/oa/boot/it/ExpenseApplicationHttpIT.java`（+1：同一发票并发绑定两张报销仅成功一张且无孤儿明细）
  - `backend/oa-boot/src/test/java/com/oa/boot/it/PurchaseSealApplicationHttpIT.java`（+1：大额采购财务双人会签同时同意均成功且只推进一次）
  - `backend/oa-common/src/test/java/com/oa/common/exception/GlobalExceptionHandlerTest.java`（+2：包装死锁、锁等待超时映射 409）
  - `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（适配预取+重读后 `stubTaskQuery` 返回序列；撤回单测覆盖非发起人已结束 403 / 发起人已结束 409；不新增计数）
  - `backend/oa-boot/src/test/java/com/oa/business/leave/service/LeaveApplicationServiceTest.java`（冻结失败提示路径 stub 改为 `selectByUserAndYearForUpdate`）
- 文档：
  - `docs/BACKEND_TESTING.md`（更新标题/最新结果/工作流矩阵，新增第 6 节 Task9.3 专项测试矩阵、4 个生产修复根因与证据、运行与结果、边界说明）
  - `docs/API.md`（更新日期，常见错误码表新增 `40900` 行，新增并发冲突与幂等约定说明；接口签名/OpenAPI 不变）
  - `docs/PROGRESS.md`（当前状态、已完成列表、验证记录、风险、Task9.3 执行记录、文档变更记录与下一步）

### 执行命令

```powershell
# 单元测试（全量）
cd D:\Project\Java\OA\backend
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
.\mvnw.cmd -B test

# 启动基础设施并等待 mysql/redis/minio healthy
cd D:\Project\Java\OA\deploy
& 'D:\Tools\Docker\resources\bin\docker.exe' compose --env-file .env up -d

# 注入 deploy/.env 的 MySQL/Redis/MinIO 变量 + 随机 OA_JWT_SECRET + OA_RUN_MYSQL_IT=true 后：
# 定向并发工作流（7 项）、业务并发（5 项）、全量集成测试（19 类）与最终清理复核
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowConcurrencyHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test "-Dtest=<Leave 3 个并发方法>,<Expense 发票并发>,<PurchaseSeal 会签并发>" '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
```

### 验证结果摘要

- 全量单元测试：**352/352 PASS**（`oa-common` 8 + `oa-boot` 344，0 失败/0 跳过），BUILD SUCCESS。
- 定向 `WorkflowConcurrencyHttpIT`：**7/7 PASS**（约 25.9s，含 Spring Boot 随机端口启动）；定向业务并发 5 项：**5/5 PASS**。
- 全量真实服务 `*IT`（19 个测试类）：**109/109 PASS**（Task9.1 原 18 类 97 项全部保持通过，新增 12 项）。
- 生产问题修复验证：同任务并发同键仅 1 次真实执行并可重放、不同键仅 1 个 200/1 个 409；同意 vs 驳回仅 1 个成功；撤回 vs 同意 3 轮无 500 且终态/记录一致；并行网关双分支同时同意均 200 且只推进一次；同业务键并发启动仅 1 个实例；同一发票并发绑定仅 1 张报销；年假并发不超冻且提示可用 2.0 天；并发销假只恢复一次；财务双人会签同时同意均成功并仅 1 个总经理任务；非发起人已结束流程撤回 403、已流转任务同键跨用户 409 且 `data=null` 不泄露结果。
- 清理复核：MySQL 27 张表计数全为 **0**；Redis `DBSIZE=0`；MinIO `/data` 文件数 **0**；`docker compose down` 移除容器与测试网络（命名卷保留），3307/6379/9000/9001 端口空闲；临时日志已删除。

### 已知风险/待确认

- 同一流程实例内命令串行化（实例锁等待上限 2000ms，超时 409）为一致性取舍；未做长时间高并发压测/性能基准，后续压测需评估同实例热点排队耗时。
- 工作流命令事务改为 `READ_COMMITTED`；后续若新增依赖单事务可重复读快照的逻辑需复核。
- 流程图/绑定查询沿用既有“权限点即可查看”设计，不做流程参与人隔离（非本轮新增缺陷，未改权限模型）。
- 多实例与实例锁依赖 Redis；Redis 不可用时锁服务返回 500「流程操作锁服务暂不可用」。
- Task9.4 可访问性专项尚未开始。

---

## Task9.2 执行记录（2026-12-25 22:40）

### 当前执行子任务与状态

- 当前执行子任务：Task9.2 前端组件测试与 E2E smoke（用户回复“继续 Task9.2”）
- 状态：已完成待审批
- 起始提交：`65ea542`（Task9.1）
- 下一子任务：Task9.3 越权访问、幂等与重复提交、并发安全专项测试（等待用户回复“批准继续 Task9.3”，不得提前开发）

### 新增/修改文件

- 数据库/后端/接口/依赖：无改动（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**，`frontend/package.json` 依赖未增减）
- `frontend/src/router/index.ts`（修改）：全局守卫在首次访问动态路由、注册后重新解析时，由 `{ path: to.fullPath, replace: true }` 改为 `{ path: to.path, query: to.query, hash: to.hash, replace: true }`，修复查询参数/hash 丢失
- 新增 11 个测试文件（共 84 项，首行 `// @vitest-environment happy-dom`）：
  - `frontend/src/design-system/__tests__/GlassSurface.spec.ts`（5）
  - `frontend/src/design-system/__tests__/MagneticButton.spec.ts`（6）
  - `frontend/src/design-system/__tests__/ApprovalCard.spec.ts`（5）
  - `frontend/src/design-system/__tests__/FluidTabs.spec.ts`（4）
  - `frontend/src/design-system/__tests__/ToastIsland.spec.ts`（4）
  - `frontend/src/stores/__tests__/auth.spec.ts`（10）
  - `frontend/src/directives/__tests__/permission.spec.ts`（5）
  - `frontend/src/router/__tests__/dynamicRoutes.spec.ts`（6）
  - `frontend/src/router/__tests__/guard.spec.ts`（15）
  - `frontend/src/views/__tests__/LoginView.spec.ts`（16）
  - `frontend/src/layouts/__tests__/AppShell.spec.ts`（8）
- `frontend/e2e/smoke.mjs`（新增）：零第三方依赖的 Node 22 + Edge headless CDP E2E smoke 脚本（原生 `fetch`/`WebSocket`，10 步断言、诊断日志、失败截图、临时 profile 清理）
- `frontend/e2e/smoke-seed.sql`（新增）：固定测试 ID 19800–19899 的本地临时种子（部门/用户/角色 19801、菜单 19800–19803、测试账号 `e2e_smoke_admin`）
- `frontend/e2e/smoke-cleanup.sql`（新增）：幂等清理固定测试 ID 与账号相关 8 张表数据
- `scripts/e2e-smoke.ps1`（新增）：一键编排（Compose 复用/启动、灌种子、JDK 25 后端 jar、Vite 5173、Edge CDP、清理 SQL 与 Redis 新增键、停止本次容器与进程）；修复脚本内 JDBC URL 字符串插值（`${database}?useUnicode`）
- `docs/FRONTEND_TESTING.md`（新增）：前端测试结果、11 个新测试文件矩阵、守卫缺陷修复、E2E smoke 组成/10 步/运行方式与限制
- `docs/PROGRESS.md`（更新）：当前状态、已完成列表、验证记录、风险、Task9.2 执行记录与下一步

### 执行命令

```powershell
# 前端类型检查、全量组件测试、生产构建
cd D:\Project\Java\OA\frontend
pnpm type-check
pnpm test
pnpm build

# 真实后端 + Docker 基础设施 + Edge headless E2E smoke（脚本自动启停与清理）
cd D:\Project\Java\OA
pwsh -NoProfile -File .\scripts\e2e-smoke.ps1
```

### 验证结果摘要

- 新增 11 个测试文件 84 项全部通过；全量 `pnpm test` → **44 个测试文件 322/322 PASS**（基线 33 文件 238 项 + 新增 84 项），0 失败/0 跳过。
- `pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过（`✓ built in 5.96s`），无 >500 kB chunk 告警。
- `scripts/e2e-smoke.ps1` → **10/10 步骤 PASS**（`SMOKE_OK steps=10 durationMs=7379`）；0 未捕获异常、0 `console.error`、0 非预期失败请求（仅允许故意错误登录 401）；覆盖未登录守卫与 redirect、空表单/错密码/正确登录、看板空数据态与动态菜单、Ctrl+K 命令面板搜索回车跳转、Toast 展示与关闭、主题切换持久化、刷新恢复会话/动态路由/主题、退出登录、退出后再次访问被守卫拦截。
- 清理复核：MySQL `sys_dept`/`sys_user`/`sys_role`/`sys_menu`/`sys_user_role`/`sys_role_menu`/`sys_login_log`/`sys_oper_log` 固定测试数据计数均为 **0**；Redis `DBSIZE=0`（脚本按测试前后键差集仅删除本次新增 1 个键，不执行全库 `FLUSHDB`）；`docker compose down` 完成（保留命名卷），8080/5173/9333 进程停止。
- 测试过程修复：测试自身断言/夹具 6 项问题；`guard.spec.ts` 因重型视图动态 import 并行超时，使用 `vi.hoisted` 轻量视图 stub 后守卫 15 项约 31–53ms；生产代码修复路由守卫动态路由重解析保留 `path/query/hash`。

### 已知风险/待确认

- 新增测试未纳入覆盖率门禁；E2E smoke 未纳入 CI 且依赖本机 Edge 与固定端口，详见 `docs/FRONTEND_TESTING.md` 第 5 节。
- E2E 使用固定本地测试账号与种子，非生产种子；生产种子留 Task10.2。
- 越权/幂等/并发专项 Task9.3 与可访问性专项 Task9.4 尚未开始。

---

## Task9.1 执行记录（2026-12-25 22:14）

### 当前执行子任务与状态

- 当前执行子任务：Task9.1 后端单元测试与集成测试：工作流、权限、业务回调（用户回复“继续 Task9.1”）
- 状态：已完成待审批
- 起始提交：`72c02d7`（Task8.4 重执行）
- 下一子任务：Task9.2 前端组件测试与 E2E smoke（等待用户回复“批准继续 Task9.2”，不得提前开发）

### 新增/修改文件

- 数据库/生产代码/依赖：无改动（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**）
- `backend/oa-boot/src/test/java/com/oa/boot/service/RbacQueryServiceTest.java`（修改，6→8）：`hasPermission` 精确权限/未认证/未认证主体断言；null 用户与 null Mapper 行安全返回空集合
- `backend/oa-boot/src/test/java/com/oa/boot/service/AuthServiceTest.java`（修改，4→7）：刷新令牌空白/已消费重放/停用/删除用户拒绝且不签发；有效用户刷新轮换与最新角色；登出刷新令牌 trim 与黑名单委托
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（修改，26→27）：同一显式 `Idempotency-Key` 操作不同任务不跨任务重放，各自完成并记录追踪
- `backend/oa-boot/src/test/java/com/oa/business/callback/WorkflowBusinessCallbackListenerTest.java`（修改，4→5）：处理器异常向上传播、后续处理器不再被查询/调用，保证审批事务回滚
- `backend/oa-boot/src/test/java/com/oa/boot/security/SecurityErrorHandlerTest.java`（新增，3）：过滤链 401/403 统一 JSON、UTF-8、已提交响应不覆盖
- `backend/oa-boot/src/test/java/com/oa/boot/security/SecurityExceptionHandlerTest.java`（新增，2）：`@PreAuthorize` 访问拒绝 403、认证异常 401 统一结果
- `backend/oa-boot/src/test/java/com/oa/boot/it/PermissionHttpIT.java`（修改，10→12）：刷新令牌一次性与旧令牌重放 401、停用用户已有访问/刷新令牌即时 401；停用角色/解绑角色即时 403、`/auth/me` 角色权限清空与恢复
- `docs/BACKEND_TESTING.md`（新增）：分层运行方式、最新结果、+14 新增用例清单、工作流/权限/业务回调测试矩阵与已知限制
- `docs/PROGRESS.md`（更新）：当前状态、已完成列表、验证记录、风险、Task9.1 执行记录与下一步

### 执行命令

```powershell
# 后端单元测试（全量）
cd D:\Project\Java\OA\backend
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
.\mvnw.cmd -B test

# 真实服务集成测试（Docker MySQL/Redis/MinIO 已 healthy，环境变量来自 deploy/.env，OA_JWT_SECRET 为随机 64 位）
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=PermissionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
```

### 验证结果摘要

- 定向新增/相关单元测试 6 类 **52/52 PASS**；全量单元测试 **344/344 PASS**（原 332 + 新增 12），7 个 Maven 模块 BUILD SUCCESS。
- `PermissionHttpIT` **12/12 PASS**（原 10 + 新增 2）。
- 全量 `*IT` 18 类 **97/97 PASS**（原 95 + 新增 2），0 失败/0 错误/0 跳过；覆盖工作流（定义 7、执行 7、查询 5、轨迹 4、图示 3、Flowable 2）、权限（Permission 12、DataPermissionMysql 12）、业务回调（WorkflowBusinessCallback 5）及其他业务模块 40 项。
- 测试矩阵：工作流单元 64 + 权限单元 56 + 回调单元 21（以及其余后端单测），全部含在 344/344 中；工作流集成 28 + 权限集成 24 + 业务回调集成 5，均含在 97/97 中。
- 清理：MySQL 临时段与全部业务/追踪/Flowable/日志表 0 残留，Redis `DBSIZE=0`，`docker compose down` 完成（EXIT=0，命名卷保留），临时日志删除。

### 已知风险/待确认

- 无状态 JWT 重新启用用户后旧访问令牌恢复有效（依赖短 TTL/登出黑名单），见风险区。
- 未引入 JaCoCo 覆盖率门禁；Task9.2 前端 E2E smoke、Task9.3 并发/越权/重复提交专项、Task9.4 可访问性专项尚未开始。

---

## Task8.4 重新执行记录（2026-12-25 21:54）

### 当前执行子任务与状态

- 当前执行子任务：Task8.4 微交互打磨与性能预算检查：玻璃元素数量、滚动、降级（用户回复“重新执行8.4”）
- 状态：已完成待审批
- 起始提交：`b67a296`（Task8.4 首版）；本次在其上完成重执行增量
- 下一子任务：Task9.1 后端单元测试与集成测试：工作流、权限、业务回调（等待用户回复“批准继续 Task9.1”，不得提前开发）

### 新增/修改文件（相对 b67a296）

- 数据库/后端/依赖：无改动（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**，前端无新增依赖）
- `frontend/src/components/dashboard/EChartCanvas.vue`（修改）：新增 `loadToken` 与 `cleanupChart()` 统一清理；加载中显示“图表加载中…”静态占位并写 `aria-busy="true"`；失败态 `role="group"`、`role="alert"` 降级区、“图表组件加载失败”、`重试`按钮（调用 `retryLoad()` 重新异步加载，加载中回到占位）与“若多次失败，请刷新页面重试。”提示；根元素 ready/loading 为 `img`、error 为 `group`；`onBeforeUnmount` 递增 token 防卸载/重载竞态
- `frontend/src/views/DashboardView.vue`（修改）：`@media (prefers-reduced-motion: reduce)` 补充 `.preset-chip, .field input { transition: none; }` 与 `.preset-chip:active { transform: none; }`
- `frontend/src/components/dashboard/__tests__/EChartCanvas.spec.ts`（修改）：4→5 项，补充加载占位/`aria-busy`、失败降级与重试入口断言，并新增“失败后点击重试重新加载成功”测试（含点击后先回 loading 的断言）
- `docs/DASHBOARD.md`、`docs/PROGRESS.md`（更新第 11 节/进度与重执行记录）

### 关键设计决策

- **失败可恢复**：图表 chunk 加载失败不必整页刷新，点击 `重试` 重新走 `echarts-loader` 并重置状态；加载中显示文本占位与 `aria-busy`，避免空白容器；用请求 token 确保卸载或重复重试时不会写入过期状态。
- **降级补齐**：reduced-motion 下除既有 KPI/面板/图标/刷新动画外，预设芯片与日期输入过渡禁用、按压缩放归零；全局 `base.css` 的 `transition-duration: 0.01ms !important` 会把计算过渡时长压到 `1e-05s`（非 0s），E2E 按 ≤0.001s 断言。
- **性能预算不变**：桌面可见 `backdrop-filter` 6 个（预算 5–8）；运行中关键帧动画 18 个（≤20 预算，另可能短暂出现按钮 transition）；DOM 713 节点；`DashboardView` JS 46.48 kB / CSS 24.99 kB；ECharts 异步 chunk 均 <500 kB，无构建警告。
- **E2E 脚本修正（非产品缺陷）**：等待顺序修正为“先等 5 图表 ready，再等 4 KPI `settled=true && text===aria-label`”；审批流程行改用 `[data-testid=approval-process-table] tbody tr`；关键帧动画仅统计 `animationName` 非空；种子将 1 条驳回审批放在 30 天窗口外，使 90 天/30 天指标可区分。

### 验证命令

```powershell
cd frontend
pnpm test
pnpm type-check
pnpm build
# 真实浏览器 E2E（临时脚本 .tmp-task84/e2e.mjs，依赖后端 jar、Docker 与 Vite 5173；已清理）
node ..\.tmp-task84\e2e.mjs
```

### 验证结果摘要

- 前端单元测试：`pnpm test` → **33 个测试文件 238/238 PASS**（首版 237 项 + 新增 1 项重试测试）。
- 类型与构建：`pnpm type-check` 通过；`pnpm build` 通过（`✓ built in 5.62s`，无 >500 kB 警告；`DashboardView-*.js` 46.48 kB / gzip 14.53 kB、`DashboardView-*.css` 24.99 kB / gzip 4.17 kB、`index-*.js` 433.83 kB / gzip 148.83 kB；ECharts 异步 chunk 最大 `components` 258.32 kB / `charts` 257.88 kB，均 <500 kB）。
- 真实浏览器 E2E：JDK 25 运行既有 `oa-boot` jar + Docker MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP 9333（1440×1000 与 390×844，禁用扩展）→ **39/39 PASS**，0 未捕获异常、0 console.error、0 网络失败、0 非 2xx 响应；覆盖：5 张 ECharts 异步 ready、4 项 KPI 终值 1.55 小时 / 80.00% / ¥16,200.00 / 20.00%、审批流程 4 行、部门排行 8,200/5,300/2,700、桌面 6 个 `backdrop-filter`、运行中关键帧动画 18 个且模块 16 个全在伪元素、DOM 713 节点、KPI spotlight/面板 glow 指针坐标与视觉反馈、Lenis 页面滚动 scrollY=318、390px 无横向溢出/KPI 单列/排行表容器 357>322 容器内横滚 0→35 且页面纵向 2549 不动、reduced-motion native 无 Lenis/0 关键帧动画/环境层与伪元素 none/刷新图标不转/指针不追踪/过渡 1e-05s/30 天筛选仅旧值-占位-新终值 ¥4,600.00 且 KPI 1.56 小时 / 100.00% / ¥4,600.00 / 20.00%/5 图立即可用、无权限访客 forbidden 且看板 API 0 请求。
- 视觉目检：桌面浅色/深色、390px 移动端、reduced-motion 截图检查；KPI 柔光与面板 glow 克制，文字/图表可读，移动端无溢出（浅色/移动端截图顶部有少量区域被 sticky 顶栏遮挡，非功能异常）。
- 清理：19900–19999 段 E2E 数据（RBAC/菜单/角色/用户/部门/审批绑定/报销/考勤/登录与操作日志）清理复核均为 0，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部空闲；删除 `.tmp-task84/`。

### 已知风险/待确认

- 图表加载失败后 `重试`可重新发起动态加载；若浏览器缓存了失败的模块请求导致重试仍失败，降级区会提示刷新页面；不做自动刷新或 chunk 哈希切换。
- 首版记录中的 237/237、42/42、712 节点、scrollY=315、横滚 0→11 等为首次执行数据，以本重执行记录与顶部状态为准。
- 桌面稳定态 18 个低频 CSS 关键帧动画仍在运行（22–28.8s），全部为 transform/opacity 或 2px 伪元素背景位移；后续叠加图层需复核 ≤20 预算与玻璃 6 个基线。
- `docs/API.md` 无接口/版本变化，保持 OpenAPI v0.19.0；看板生产菜单/权限种子仍待 Task10.2。

---

## Task8.4 执行记录（2026-12-25 21:35）

### 当前执行子任务与状态

- 当前执行子任务：Task8.4 微交互打磨与性能预算检查：玻璃元素数量、滚动、降级
- 状态：已完成待审批
- 下一子任务：Task9.1 后端单元测试与集成测试：工作流、权限、业务回调（等待用户回复“批准继续 Task9.1”，不得提前开发）

### 新增/修改文件

- 数据库：无新增/修改迁移（保持 Flyway **V12**）
- 后端：无改动（无新增接口/权限/种子；OpenAPI 保持 **v0.19.0**）
- 前端依赖：无新增依赖
- 看板组件：`frontend/src/components/dashboard/echarts-loader.ts`（新建：动态导入 ECharts 并注册 3 类图表/4 个组件/SVG 渲染器，Promise 缓存、失败重置）、`frontend/src/components/dashboard/EChartCanvas.vue`（修改：异步加载状态机 + 降级文案 + 卸载取消初始化）、`frontend/src/views/DashboardView.vue`（修改：KPI spotlight 鼠标追踪、图标悬停微动、4 个面板 `glow`、刷新图标旋转、reduced-motion 过渡/位移/动画关闭、eyebrow `TASK 8.4`）
- 设计系统：`frontend/src/design-system/GlassSurface.vue`（修改：触摸/reduced-motion 跳过指针追踪、新增 pointercancel 清理）
- 前端测试：`EChartCanvas.spec.ts`（1→4）、`DashboardView.spec.ts`（9→10）
- 文档：`docs/DASHBOARD.md`（标题/范围扩至 Task8.4 并新增第 11 节）、`docs/PROGRESS.md`

### 关键设计决策

- **ECharts 异步拆包**：`EChartCanvas.vue` 不再静态导入 `echarts/core` 等模块；`loadECharts()` 在首次 `onMounted` 时动态 import 全部所需模块并只调用一次 `use` 注册；加载失败时重置缓存便于后续重试；加载期间 option 变化在就绪后应用最新 option，卸载则取消初始化，避免竞态与泄漏。
- **微交互克制**：KPI 卡只写两个 CSS 变量驱动 `.kpi-card__spotlight` 径向柔光（260px，opacity 过渡至 0.9），不引入 JS 动画循环；图标悬停上浮 1px/放大 1.06；4 个 GlassSurface 复用设计系统既有 `glow`（不新增 backdrop-filter）；刷新图标仅 loading 时 0.9s 线性旋转；触摸与 reduced-motion 全部跳过追踪/位移/旋转。
- **性能预算基线**：桌面可见 `backdrop-filter` 元素 6 个（预算 5–8）；稳定态运行中 CSS 动画 18 个（≤20 预算），16 个模块动画全部位于伪元素；DOM 712 节点；`DashboardView` JS 45.93 kB、CSS 23.51 kB；ECharts 运行时拆为多个 <500 kB 异步 chunk；无 >500 kB 构建警告。
- **滚动与降级**：正常模式 Lenis 阻尼滚动，内部排行表 `data-lenis-prevent` 且横滚不带动页面；reduced-motion 下 `initSmoothScroll` 不创建 Lenis（`html[data-smooth-scroll="native"]`），环境层/KPI/面板/刷新图标动画全部 `none`，KPI/面板指针追踪跳过，`SpringNumber` 吸附终值，ECharts 既有 `animation=false/0` 配置无动画运行。

### 验证命令

```powershell
cd frontend
pnpm test
pnpm type-check
pnpm build
# 真实浏览器 E2E（验证时临时脚本 .tmp-task84/e2e.mjs，依赖后端 jar、Docker 与 Vite 5173；已清理）
node ..\.tmp-task84\e2e.mjs
```

### 验证结果摘要

- 前端单元测试：`pnpm test` → **33 个测试文件 237/237 PASS**（Task8.3 基线 233 项 + Task8.4 新增 4 项）。
- 类型与构建：`pnpm type-check` 通过；`pnpm build` 通过（`✓ built in 5.71s`，无 >500 kB chunk 警告；`DashboardView-*.js` 45.93 kB / gzip 14.34 kB、`DashboardView-*.css` 23.51 kB / gzip 4.03 kB；`index-*.js` 433.83 kB / gzip 148.83 kB；ECharts 异步 chunk 最大 `components` 258.32 kB / `charts` 257.88 kB，均 <500 kB）。
- 真实浏览器 E2E：JDK 25 运行既有 `oa-boot` jar + Docker MySQL/Redis/MinIO + Vite 5173 + Edge headless CDP 9333（1440×1000 与 390×844，禁用扩展）→ **42/42 PASS**，0 未捕获异常、0 console.error、0 网络失败、0 非 2xx 响应；覆盖：5 张 ECharts 异步 ready、4 项 KPI 终值 1.55 小时 / 80.00% / ¥16,200.00 / 20.00%、桌面 6 个 `backdrop-filter`、运行中 CSS 动画 18 个且模块 16 个全在伪元素、DOM 712 节点、KPI spotlight/面板 glow 指针坐标与视觉反馈、Lenis 页面滚动 scrollY=315、390px 无横向溢出/KPI 单列/排行表容器内横滚 0→11 且 windowY 保持 2549、reduced-motion native 无 Lenis/0 运行中动画/环境层与伪元素 none/刷新图标不转/指针不追踪/30 天筛选仅旧值-占位-新终值 ¥4,600.00 且 KPI 1.42 小时 / 100.00% / ¥4,600.00 / 20.00%/5 图立即可用、无权限访客 forbidden 且看板 API 0 请求。
- 视觉目检：桌面浅色/深色、390px 移动端、reduced-motion 截图检查；KPI 柔光与面板 glow 克制，文字/图表可读，移动端无溢出。
- 清理：19900–19999 段 E2E 数据（RBAC/菜单/角色/用户/部门/审批绑定/报销/考勤/登录与操作日志）清理复核均为 0，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后端口全部空闲；删除 `.tmp-task84/`。

### 已知风险/待确认

- ECharts 异步加载期间图表容器为 `data-chart-state="loading"`，弱网下会先显示面板骨架/空白容器；chunk 加载失败显示降级文案，需刷新页面重试（不做自动重试切换 chunk 哈希）。
- 桌面稳定态 18 个低频 CSS 动画仍在运行（22–28.8s），全部为 transform/opacity 或 2px 伪元素背景位移；若后续继续叠加背景/面板图层，需要复核 ≤20 动画与玻璃 6 个基线。
- 新微交互只在支持 hover/指针的桌面鼠标环境增强，触摸与 reduced-motion 直接跳过追踪与位移动画；无功能行为变化。
- `docs/API.md` 无接口/版本变化，保持 OpenAPI v0.19.0，本轮未改；看板生产菜单/权限种子仍待 Task10.2。

---

## Task8.3 执行记录（2026-12-25 21:05）

### 当前执行子任务与状态

- 当前执行子任务：Task8.3 背景极光、噪点、模块变色、数字 spring 计数
- 状态：已完成待审批
- 下一子任务：Task8.4 微交互打磨与性能预算检查（等待用户回复“批准继续 Task8.4”，不得提前开发）

### 新增/修改文件

- 数据库：无新增/修改迁移（保持 Flyway **V12**）
- 后端：无改动（无新增接口/权限/种子；OpenAPI 保持 **v0.19.0**）
- 前端依赖：无新增依赖（Spring 计数为原生 rAF 实现）
- 设计令牌：`frontend/src/design-system/tokens.css`（新增 `--env-noise-texture` 灰度 SVG 噪点纹理）
- 布局与登录页：`frontend/src/layouts/AppShell.vue`（`data-testid="app-ambient"`、第二层 `.app-shell__aurora-veil` 28.8s、网格 `::before`、噪点 `::after`、`overflow: hidden`、reduced-motion 关闭）、`frontend/src/views/LoginView.vue`（24s 极光漂移、`::before` 噪点、保留 `::after` 网格、reduced-motion）
- 看板组件：`frontend/src/components/dashboard/spring-number.ts`（新建：二阶弹簧纯函数/常量/`createSpringCounterState`/`stepSpringCounter`）、`SpringNumber.vue`（新建：rAF 数字计数组件）、`dashboard-presenter.ts`（新增 `ApprovalDurationCounter` 与 `resolveApprovalDurationCounter`）、`frontend/src/views/DashboardView.vue`（4 张 KPI 改为 `SpringNumber`、4 面板专属类 `dash-panel--approval/trend/ranking/attendance`、eyebrow `TASK 8.3`、模块双色 token/关键帧/reduced-motion 规则）
- 前端测试：`spring-number.spec.ts`（4）、`SpringNumber.spec.ts`（7）、`dashboard-presenter.spec.ts`（扩展至 7）、`DashboardView.spec.ts`（9，新增 reduced-motion mock 与类/状态断言）
- 文档：`docs/DASHBOARD.md`（标题/范围扩至 Task8.1+8.2+8.3）、`docs/PROGRESS.md`

### 关键设计决策

- **环境层克制**：AppShell 采用两层极光（24s 主层 + 28.8s 面纱层错峰）、`::before` 网格（径向遮罩）、`::after` 噪点（灰阶 `feTurbulence` 180px，暗 0.025/亮 0.02，soft-light）；动画只驱动 transform/opacity，不使用实时 blur；`overflow: hidden` 防止漂移出现横向滚动条；登录页同规格 24s 极光 + 噪点保留网格。
- **模块变色**：KPI 每卡 `--kpi-accent → --kpi-accent-alt` 双色（蓝→青、绿→青、琥珀→红、紫→蓝），顶部 2px 渐变条 22s `dash-accent-shift` + 右上光斑 24s `dash-module-breathe`，第 2–4 张卡 -6/-12/-18s 错峰；4 个面板各自双色 token 与负延迟，`::before`/`::after` 两块径向叠层 26s `dash-panel-glow-a/b` opacity 交叉呼吸，叠层 z-index 0、内容 z-index 1，不新增 `backdrop-filter`。
- **弹簧物理**：`stepSpringCounter` 半隐式欧拉，`COUNTER_SPRING={stiffness:300,damping:28,mass:1}`，每帧 dt 限 0–0.05s 并按 ≤4ms 子步进，距离与速度同时落入阈值（epsilon 0.005、速度 ≤0.05）时精确吸附目标并 `settled=true`；非有限值安全兜底。
- **SpringNumber 契约**：props `target/format/formatKey/fallback/animated/min`；`target=null` 显示 fallback；首次挂载或 `formatKey` 变化从 0 计数，同单位目标变化从当前值与速度续接；`animated=false` 立即吸附；输出 `data-settled`/`data-animating` 与终值 `aria-label`，可见文本 `aria-hidden` 且 `tabular-nums`；卸载取消 rAF；`min` 默认 0 防回弹负值。KPI 4 项中耗时走 `resolveApprovalDurationCounter`（与 `formatApprovalDuration` 同阈值/单位），其余走既有百分比/金额格式化。
- **无障碍与降级**：`prefers-reduced-motion: reduce` 下 AppShell 主/面纱极光、登录页极光、KPI 与面板伪元素全部 `animation: none`，静态极光/网格/噪点保留；`SpringNumber` 由 `animated = !reducedMotion` 控制，目标变化即直接呈现终值。

### 验证命令

```powershell
cd frontend
pnpm test
pnpm type-check
pnpm build
# 真实浏览器 E2E（验证时临时脚本 .tmp-task83/e2e.mjs，依赖后端 jar、Docker 与 Vite 5173；已清理）
node ..\.tmp-task83\e2e.mjs
```

### 验证结果摘要

- 前端单元测试：`pnpm test` → **33 个测试文件 233/233 PASS**（基线 31 文件 221 项 + Task8.3 新增/扩展 12 项）。
- 类型与构建：`pnpm type-check` 通过；`pnpm build` 通过（`DashboardView-*.js` 约 604.12 kB / gzip 203.73 kB、`DashboardView-*.css` 约 22.14 kB；>500 kB chunk 警告仍存在，记录为 Task8.4 待处理项）。
- 真实浏览器 E2E：JDK 25 运行既有 `oa-boot` jar + Docker MySQL 8.4.13/Redis 7.4.12/MinIO + Vite 5173 + Edge headless CDP 9333（1440×1000 与 390×844，禁用扩展）→ **63/63 PASS**，0 未捕获异常、0 console error、0 非 2xx API、0 网络失败；覆盖登录页与 AppShell 双层极光/网格/噪点（暗 0.025/亮 0.02、soft-light、180px）/reduced-motion，KPI 计数中间态与 4 项终值（2.64 小时 / 71.43% / ¥175,005.00 / 36.84%，`text === aria-label`、`settled=true`），KPI 双色 token/22s/24s 动画、4 面板专属类/26s 双伪元素/层级，桌面非 none `backdrop-filter` 6 个，5 张 ECharts SVG 图表，30 天筛选计数续接吸附新终值并恢复 90 天，浅色主题噪点 0.02，390px 无横向溢出且 KPI 单列，reduced-motion 关闭动画且数字直接吸附，无权限用户 forbidden 且看板 API 0 请求。
- 视觉目检：登录深色、看板桌面深/浅、390px 移动端截图检查；极光低饱和、模块色彩变化柔和、噪点不脏、文字/图表可读、玻璃数量仍 6 个。
- 清理：19900–19999 段 E2E 数据（RBAC/菜单/角色/关联/审批绑定/报销/考勤/登录与操作日志）清理复核为 0，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部空闲；删除 `.tmp-task83/`。

### 已知风险/待确认

- KPI 卡悬停/按压等微交互打磨与看板整体性能预算（含 `DashboardView` 604.12 kB chunk 警告）尚未处理，按路线图留 Task8.4。
- 弹簧默认约 1.2s 收敛，初始加载与筛选切换会显示中间值；自动化断言/截图需等待 `data-settled="true"`。
- 背景动画为低频 CSS 呼吸（22–28.8s），如后续继续叠加图层需在 Task8.4/后续专项复核合成与滚动性能，不做实时 blur 或高频重绘。
- E2E 临时种子已清理不提交；`dashboard:metrics:view` 与看板菜单/路由生产种子仍待 Task10.2。
- `docs/API.md` 无接口/版本变化，保持 OpenAPI v0.19.0，本轮未改。

---

## Task8.2 执行记录（2026-12-25 20:37）

### 当前执行子任务与状态

- 当前执行子任务：Task8.2 ECharts 玻璃主题图表与看板页面
- 状态：已完成待审批
- 下一子任务：Task8.3 背景极光、噪点、模块变色、数字 spring 计数（等待用户回复“批准继续 Task8.3”，不得提前开发）

### 新增/修改文件

- 数据库：无新增/修改迁移（保持 Flyway **V12**）
- 后端：无改动（无新增接口/权限/种子；OpenAPI 保持 **v0.19.0**）
- 前端依赖：`frontend/package.json`、`frontend/pnpm-lock.yaml`（新增精确版本 `echarts@6.1.0`）
- 前端源码：`frontend/src/api/dashboard.ts`（新建：3 接口类型/函数/AbortSignal）、`frontend/src/api/index.ts`（修改：导出看板 API 与类型）；`frontend/src/components/dashboard/dashboard-presenter.ts`（新建）、`dashboard-charts.ts`（新建：5 类图表 option 与令牌取色）、`EChartCanvas.vue`（新建：按需注册 + SVG renderer + ResizeObserver + dispose）；`frontend/src/views/DashboardView.vue`（整体替换 Task3.3 占位页）
- 前端测试：`frontend/src/api/__tests__/dashboard.spec.ts`（3）、`frontend/src/components/dashboard/__tests__/dashboard-presenter.spec.ts`（6）、`dashboard-charts.spec.ts`（6）、`EChartCanvas.spec.ts`（1）、`DashboardView.spec.ts`（9），共 25 项
- 文档：`docs/DASHBOARD.md`（扩展标题/范围，新增第 9 节 Task8.2 前端设计、状态、主题、测试、E2E、限制）；`docs/API.md`（标题/覆盖范围、新增 §4.30.1 前端接入、§6 代码索引、§7.26 验证口径）；`docs/PROGRESS.md`

### 关键设计决策

- **ECharts 按需引入**：固定 `echarts@6.1.0`，仅注册 `BarChart/LineChart/PieChart`、`GridComponent/LegendComponent/TitleComponent/TooltipComponent` 与 `SVGRenderer`，不引入 `vue-echarts`，减少依赖与可控性成本；SVG 渲染便于清晰缩放、`role="img"` 文本可访问性与主题换色验证。
- **报销趋势不扩后端**：复用 `expense-ranking` 的未截断总额字段（`limit=1` 即可拿到 `grandTotalAmount/grandApprovedAmount`），前端以筛选 `to` 所在月为终点取近 6 个月并行请求并以 `Map<month, amounts>` 缓存；手动刷新清缓存重新取数。
- **权限与状态**：`dashboard:metrics:view` 控制入口；无权限不发任何请求并显示 `dashboard-forbidden`；接口 403 置 `forbiddenByApi` 并 `abortAll()` 切换到同一无权限态；四区独立 `AbortController` + loading/error/empty/骨架 + 重试。
- **独立考勤月份**：考勤面板内上月/下月/月份输入/本月只重载 `attendance-monthly`；日期筛选只作用于审批、排行与趋势，不重复加载考勤。
- **主题与视觉预算**：图表颜色全部从 CSS 令牌解析，`MutationObserver` 监听 `html[data-theme]` 重新生成 option；`prefers-reduced-motion` 关闭 ECharts 动画、骨架 shimmer 与 KPI hover 位移；4 个数据面板使用 `GlassSurface`（叠加 AppShell 侧栏+顶栏实测 6 个 `backdrop-filter`，5–8 预算内），KPI/筛选栏/图表井保持实色可读；新文件无硬编码色值。
- **布局与可读性**：审批图例调整为单列完整显示（避免双列网格截断「审批通过」等标签）；390px 下 KPI 单列、筛选栏整体换行、图表面板堆叠、排行明细表在容器内横向滚动。

### 验证命令

```powershell
cd frontend
pnpm test
pnpm type-check
pnpm build
# 真实浏览器 E2E（验证时临时脚本 .tmp-task82/e2e.mjs，依赖已启动的后端 jar、Docker 与 Vite 5173）
node ..\.tmp-task82\e2e.mjs
```

### 验证结果摘要

- 前端单元测试：`pnpm test` → **31 个测试文件 221/221 PASS**（基线 26 文件 196 项 + 新增 5 文件 25 项）。
- 类型与构建：`pnpm type-check` 通过；`pnpm build` 通过（4110 modules；`DashboardView-*.js` 约 600.15 kB / gzip 202.51 kB、`DashboardView-*.css` 19.26 kB / gzip 3.26 kB；>500 kB chunk 警告记录为 Task8.4 待处理项）。
- 真实浏览器 E2E：JDK 25 运行 `oa-boot-0.1.0-SNAPSHOT.jar` + Docker MySQL 8.4.13/Redis 7.4.12/MinIO + Vite 5173 + Edge headless CDP 9333（临时 19900–19999 段种子）→ **36/36 PASS**，0 pageErrors、0 consoleErrors、0 非 2xx API；覆盖管理员初始 9 请求、KPI 实测（2.64 小时 / 71.43% / ¥111,700.50 / 36.84%）、5 张 SVG 图表、审批图例完整、趋势 tooltip、桌面 6 个 `backdrop-filter`、浅→深主题图表文字色切换、日期倒置校验零请求、空区间三空态、恢复 90 天预设、刷新 9 请求、考勤月份切换仅 1 请求（2026-11 共 5 条记录）、`prefers-reduced-motion`、390px 零横向溢出且 KPI 单列/图表 306px、无权限访客 forbidden 且看板 API 0 请求。
- 视觉目检：桌面浅/深整页、空区间、390px 整页/首屏、无权限页截图检查；发现审批图例在双列网格中被截断，改为单列完整显示并新增 E2E 无截断断言，复测通过。
- 清理：19900–19999 段 E2E 数据清理为 0，Redis `oa:auth:*` 清空；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后端口释放；删除 `.tmp-task82/`。

### 已知风险/待确认

- 背景极光/噪点/模块变色/数字 spring 计数尚未实现，按路线图留 Task8.3；微交互打磨与性能预算收口留 Task8.4。
- `DashboardView` chunk 约 600 kB（ECharts）触发 Vite 体积警告，Task8.4 需评估异步加载/拆包或 chunk 配置，不应视为已解决。
- 报销趋势由前端 6 次月度请求组装，当前可接受；若后续需要更长区间/更低请求数，考虑新增后端趋势聚合接口并保持本页口径一致。
- 390px 排行明细表横向滚动是刻意的可读性取舍；如需移动端卡片化明细可留待后续专项。
- `dashboard:metrics:view` 与看板菜单/路由种子仍待 Task10.2；E2E 临时种子不提交。

---

## Task8.1 执行记录（2026-12-25 20:02）

### 当前执行子任务与状态

- 当前执行子任务：Task8.1 指标 API：平均审批耗时、通过率、部门报销排行、月度考勤
- 状态：已完成待审批
- 下一子任务：Task8.2 ECharts 玻璃主题图表与看板页面（等待用户回复“批准继续 Task8.2”，不得提前开发）

### 新增/修改文件

- 数据库：无新增/修改迁移（保持 Flyway **V12**）
- 后端 `oa-business`（`com.oa.business.dashboard`）：`config/DashboardConfiguration.java`（`dashboardClock`）；`dto/DashboardScope.java`、`ApprovalMetricsView.java`、`ApprovalMetricsSummary.java`、`ApprovalProcessMetric.java`、`ExpenseRankingView.java`、`ExpenseDeptRankItem.java`、`AttendanceDashboardView.java`、`AttendanceStatusCount.java`、`AttendanceDailyMetric.java`；`mapper/DashboardMetricsMapper.java`、`ApprovalSummaryRow.java`、`ApprovalProcessRow.java`、`ExpenseDeptRankRow.java`、`AttendanceDailyRow.java`；`resources/mapper/dashboard/DashboardMetricsMapper.xml`；`service/DashboardMetricsService.java`
- 后端 `oa-boot`：`controller/DashboardController.java`（新建，3 接口）；`config/OpenApiConfig.java`（修改：`v0.19.0`）；13 个既有 `*HttpIT`（Announcement/Attendance/ExpenseApplication/FileCenter/FormDefinition/LeaveApplication/MeetingRoom/PurchaseSealApplication/WorkflowDefinition/WorkflowDiagram/WorkflowExecution/WorkflowQuery/WorkflowTracking）OpenAPI 版本断言同步 `v0.19.0`
- 后端测试：`oa-boot/src/test/java/com/oa/business/dashboard/service/DashboardMetricsServiceTest.java`（8）、`com/oa/boot/it/DashboardHttpIT.java`（4）
- 文档：`docs/DASHBOARD.md`（新建）；`docs/API.md`（标题/覆盖范围、新增 §4.30 与 §7.25、§6 代码索引）；`docs/ER.md`（Task8.1 衔接、Task10.2 权限补充、迁移与验证记录）；`docs/PROGRESS.md`
- 前端：无改动（Task8.1 仅后端指标 API；Task8.2 再接 ECharts 看板页面）

### 关键设计决策

- **统一权限与只读**：三接口统一 `dashboard:metrics:view`，全部只读、不写 `@OperationLog`；数据范围由 `DataScopeService` 实时解析，可选 `deptId` 只做二次收窄；`NONE`/空范围直接返回零值结构不查明细。
- **审批口径**：通过率 = `COMPLETED/(COMPLETED+REJECTED)`（排除 RUNNING/WITHDRAWN）；平均审批耗时只统计已决实例且 `finished_at IS NOT NULL`，SQL 用 `GREATEST(TIMESTAMPDIFF(SECOND, started_at, finished_at),0)` 求和后服务层统一换算整数秒（HALF_UP）与 2 位小时；按流程定义 key 拆分按实例总数倒序。
- **报销排行**：仅 `deleted=0`，按 `dept_id` 分组，`totalAmount` 含全状态、`approvedAmount` 仅 APPROVED；排序 `totalAmount DESC, approvedAmount DESC, dept_id ASC`；`limit` 1–50（默认 10）只截断 `records`，`totalDepartments/grandTotalAmount/grandApprovedAmount` 保持未截断；部门名优先申请快照并回退部门档案/`部门#ID`。
- **月度考勤**：直接复用 `AttendanceService.monthlyStats` 保持与 Task7.3 完全一致的汇总口径；补充固定 8 状态分布与按当月全日期补零的 `daily`；范围 `NONE` 不查明细；月份严格 `uuuu-MM` 且年份 2000–2100。
- **不改 schema**：全部基于 V4 `wf_business_binding`、V7 `biz_expense_apply`、V11 `attendance_record` 实时聚合，不新增表、列、迁移或种子数据。

### 对外接口

- `GET /api/v1/dashboard/approval-metrics`（`from?/to?/deptId?`）→ `ApprovalMetricsView`
- `GET /api/v1/dashboard/expense-ranking`（`from?/to?/deptId?/limit=10`）→ `ExpenseRankingView`
- `GET /api/v1/dashboard/attendance-monthly`（`month?/deptId?`）→ `AttendanceDashboardView`
- 权限 `dashboard:metrics:view`；OpenAPI `v0.19.0`；无新增迁移（V12）；完整口径与错误表见 `docs/DASHBOARD.md` 与 `docs/API.md` §4.30。

### 验证命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 后端全量单测 + 打包（先停止占用 jar 的本机进程）
cd backend; .\mvnw.cmd -B clean verify
# 后端真实全量集成（需 deploy 下 MySQL/Redis/MinIO 启动并加载 deploy/.env 环境变量）
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
```

### 验证结果摘要

- 后端：`clean verify` 7 模块 BUILD SUCCESS，全量单元测试 **332/332 PASS**（新增 `DashboardMetricsServiceTest` 8 项），生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境：MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（18 个测试类）**95/95 PASS**（新增 `DashboardHttpIT` 4 项 + 既有 17 类 91 项），覆盖审批效率/报销排行/月度考勤四类数据范围与 401/403/400 校验、OpenAPI `v0.19.0`。
- 前端：本任务无改动，未运行前端测试（保持 Task7.4 基线 26 文件 196/196 通过）。
- 清理：19800–19899 段 IT 临时 RBAC/绑定/报销/考勤/登录日志清理为 0，Redis `oa:auth:*` 清空；`docker compose down`（保留命名卷）后 3307/6379/9000/9001 空闲；临时日志删除。

### 已知风险/待确认

- `dashboard:metrics:view` 与看板菜单/路由无种子，真实部署需在 Task10.2 统一下发；Task8.2 前端需按该权限控制看板入口与请求。
- 审批平均耗时为流程级自然耗时（含非工作时间、不拆节点），通过率分母排除 RUNNING/WITHDRAWN；前端文案需按同一口径展示。
- 报销排行 `totalAmount` 含 RUNNING/REJECTED/WITHDRAWN，`approvedAmount` 仅 APPROVED；`grand*` 为未截断汇总，前端图表标题需注明。
- 考勤 `daily` 覆盖全月（含未来日期 0 值），工作日按周一至周五估算；如需真实节假日日历需另立任务统一扩展。
- 指标查询无缓存；Task8.2 看板多次刷新/筛选时需前端防抖与 `AbortController` 取消旧请求，避免重复聚合查询。

---

## Task7.4 执行记录（2026-12-25 19:42）

### 当前执行子任务与状态

- 当前执行子任务：Task7.4 文件中心（MinIO）与 EasyExcel 导入导出
- 状态：已完成待审批
- 下一子任务：Task8.1 指标 API：平均审批耗时、通过率、部门报销排行、月度考勤（等待用户回复“批准继续 Task8.1”，不得提前开发）

### 新增/修改文件

- 数据库：`backend/oa-boot/src/main/resources/db/migration/V12__init_sys_file.sql`（新建：`sys_file` 文件中心元数据表，唯一键、4 个查询索引与 4 个 CHECK 约束）
- 后端 `oa-collaboration`（`com.oa.collaboration.file`）：`config/FileConfiguration.java`、`FileProperties.java`；`dto/FileDownload.java`、`FileScope.java`、`FileUploadCommand.java`、`FileUserProfile.java`、`FileView.java`；`entity/SysFile.java`；`mapper/SysFileMapper.java` 与 `resources/mapper/file/SysFileMapper.xml`；`service/FileCenterService.java`、`FileObjectStorage.java`
- 后端 `oa-business`（`com.oa.business.attendance`）：`service/AttendanceExcelService.java`（新建）、`service/AttendanceService.java`（修改：抽出 `buildManualRecord`/`validateManualRecord`，新增 `exportRecords`/`exportAnnualLeaveStats` 与导出上限 5000）；`dto/AttendanceImportError.java`、`AttendanceImportResult.java`；`pom.xml` 引入 EasyExcel 4.0.3（根 `backend/pom.xml` 管理版本）
- 后端 `oa-boot`：`file/MinioFileObjectStorage.java`（新建）；`controller/FileCenterController.java`（新建，4 接口）、`controller/AttendanceExcelController.java`（新建，4 接口）；`application.yml`（修改：multipart 22MB/26MB、`oa.file.max-size-mb=20` 与白名单）；`config/OpenApiConfig.java`（修改：`v0.18.0`）；12 个既有 `*HttpIT`（Announcement/Attendance/ExpenseApplication/FormDefinition/LeaveApplication/MeetingRoom/PurchaseSealApplication/WorkflowDefinition/WorkflowDiagram/WorkflowExecution/WorkflowQuery/WorkflowTracking）版本断言同步 `v0.18.0`
- 后端测试：`oa-boot/src/test/java/com/oa/collaboration/file/service/FileCenterServiceTest.java`（9）、`com/oa/business/attendance/service/AttendanceExcelServiceTest.java`（10）、`com/oa/boot/it/FileCenterHttpIT.java`（3）
- 前端：`src/api/files.ts`（新建：类型 + 8 API 函数）、`src/api/http.ts`（新增 `apiUpload<T>` / `apiDownload(path)->Blob`）、`src/api/index.ts`（导出）；`src/components/files/file-presenter.ts`、`FileUploadModal.vue`、`FileDeleteModal.vue`、`FilePagination.vue`；`src/views/FileCenterView.vue`（新建：文件中心/考勤 Excel 双页签）；`src/router/menuRegistry.ts`（映射 `files/index`、`file-center/index`）；`src/layouts/navigation.ts`（`FileSpreadsheet`/`Files`/`FolderOpen` 图标）；`src/layouts/AppShell.vue`（`pagehide`/`pageshow` 释放 SSE 连接）；测试 `src/api/__tests__/files.spec.ts`（6）、`src/components/files/__tests__/file-presenter.spec.ts`（6）、`FileCenterView.spec.ts`（8）
- 文档：`docs/FILE_CENTER.md`（新建）；`docs/API.md`（标题/覆盖范围、新增 §4.29 与 §7.24、§6 代码索引）；`docs/ER.md`（基线加 V12、新增 §3.29、Task7.4 衔接与 Task10.2 权限、迁移与验证记录）；`docs/PROGRESS.md`

### 关键设计决策

- **文件中心**：MinIO 存内容、`sys_file` 存元数据；对象键服务端生成 `file-center/{yyyy}/{MM}/{uuid}.{ext}`，原始文件名清洗路径/控制字符；白名单 16 种扩展名、默认 20 MB（`oa.file.max-size-mb` 1–100）；上传写元数据失败尽力清理已传对象；`FileView` 不暴露对象键。
- **数据范围与删除**：列表/下载/删除按 `DataScopeService`（`ALL/SELF/DEPT/DEPT_AND_CHILD/NONE`）过滤；不可见与不存在统一 `404/40400`；删除仅上传人本人或 `collaboration:file:manage` 且数据范围可见；元数据软删 + MinIO 对象删除尽力而为。
- **下载协议修复**：浏览器 `fetch` 对携带 `Content-Disposition` 的 PDF 响应会转入下载流程并挂起（attachment/inline 均复现）；下载接口改为不返回该头、保留真实 Content-Type 与 nosniff，前端 Blob 后按 `originalName` 保存，兼顾真实用户体验与 API 二进制语义。
- **考勤 Excel**：EasyExcel 4.0.3 动态表头/行读写；导入逐行解析并复用 `AttendanceService.validateManualRecord`/`saveManualRecord` 保持与手工补录完全一致的数据范围/日期/时间/状态校验；失败行不阻断正确行，错误明细 ≤200 条；导出按列表/统计口径与数据范围，最多 5000 行。
- **权限与审计**：`collaboration:file:{list,upload,download,delete,manage}` 5 项 + 复用 `business:attendance:manage/annual:stats`；上传/删除记“文件中心”、导入/导出记“考勤管理”操作日志；无新增菜单/权限种子。
- **SSE 生命周期修复**：`AppShell.vue` 监听 `pagehide` 断开实时通知流、`pageshow(persisted)` 重连，避免整页跳转/往返缓存旧文档占满同域 6 个 HTTP/1.1 连接导致后续接口排队；修复后连续 4 次账号切换列表均正常加载。

### 对外接口

- 文件中心 4 个接口（`/api/v1/files`）与考勤 Excel 4 个接口（`/api/v1/attendance/excel`）及权限见 `docs/API.md` §4.29；OpenAPI `v0.18.0`；Flyway V12；完整设计见 `docs/FILE_CENTER.md`。

### 验证命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 后端全量单测 + 打包（先停止占用 jar 的本机进程）
cd backend; .\mvnw.cmd -B clean verify
# 后端真实全量集成（需 deploy 下 MySQL/Redis/MinIO 启动并加载 deploy/.env 环境变量，清理 E2E 临时权限种子后运行）
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 前端
cd ..\frontend; pnpm type-check; pnpm test; pnpm build
# 真实浏览器 E2E（临时脚本，最终已删除）
node .tmp-task74\e2e.mjs
```

### 验证结果摘要

- 后端：`clean verify` 7 模块 BUILD SUCCESS，全量单元测试 **324/324 PASS**（`FileCenterServiceTest` 9 + `AttendanceExcelServiceTest` 10），生成 `oa-boot-0.1.0-SNAPSHOT.jar`；真实全量 `*IT`（17 类）**91/91 PASS**（`FileCenterHttpIT` 3 + 既有 16 类 88）。
- 前端：`pnpm type-check` 通过；Vitest 26 个测试文件 **196/196 PASS**；`pnpm build` 通过（`FileCenterView` 分包 JS 37.51 kB / gzip 11.82 kB）。
- 真实环境 E2E：Edge headless CDP 经 Vite 代理 + 真实后端/MySQL/Redis/MinIO，**61/61 PASS**、`API_CALLS=279`、0 未捕获异常、0 `console.error`、0 浏览器错误日志、0 API 4xx/5xx，覆盖管理员/员工/部门主管/无权限四类账号与 390×844 暗色响应式。
- 清理：临时后端/Vite/Edge 已停止；19700–19799 段 E2E RBAC/账号/菜单/关联、`sys_file`、`attendance_record`、文件/考勤操作日志与临时登录日志清理复核为 0；Redis `oa:auth:*` 清理；`docker compose down` 后 3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留；`.tmp-task74/` 删除。

### 已知风险/待确认

- 5 个文件按钮权限与 2 个菜单组件键无种子，真实部署需在 Task10.2 下发；`business:attendance:manage/annual:stats` 复用 Task7.3 权限。
- 文件下载不返回 `Content-Disposition`，由前端按 `originalName` 保存；后续新增直链/预览须使用独立短时令牌端点。
- 文件中心对象删除为尽力而为，无回收站与孤儿对象巡检；如需强一致可后续补定时清理任务。
- 考勤 Excel 导入逐行独立处理、失败行不阻断正确行；需要整批原子回滚时应先预校验再导入。
- `AppShell` 已处理 `pagehide`/`pageshow` 释放 SSE；后续新增长连接功能需保持同样的页面离开清理逻辑。

---

## Task7.3 执行记录（2026-12-25 16:25）

### 当前执行子任务与状态

- 当前执行子任务：Task7.3 考勤与年假统计
- 状态：已完成待审批
- 下一子任务：Task7.4 文件上传下载与 EasyExcel 导入导出（等待用户回复“批准继续 Task7.4”，不得提前开发）

### 新增/修改文件

- 数据库：`backend/oa-boot/src/main/resources/db/migration/V11__init_attendance_record.sql`（新建：`attendance_record` 考勤日记录表，唯一键、查询索引与 CHECK 约束）
- 后端 `oa-business`（`com.oa.business.attendance`）：
  - `config/AttendanceConfiguration.java`、`AttendanceProperties.java`
  - `entity/AttendanceRecord.java`
  - `dto/`：`AnnualLeaveApplicationItem`、`AnnualLeaveMineView`、`AnnualLeaveMonthUsage`、`AnnualLeaveStatRow`、`AnnualLeaveStatsSummary`、`AnnualLeaveStatsView`、`AttendanceEmployee`、`AttendanceMonthlyStatsView`、`AttendanceMonthView`、`AttendanceRecordCommand`、`AttendanceRecordView`、`AttendanceScope`、`AttendanceSummary`
  - `mapper/`：`AttendanceRecordMapper.java`、`AttendanceEmployeeRow`、`AttendanceSummaryRow`、`AnnualLeaveApplicationRow`、`AnnualLeaveStatEntityRow`、`AnnualLeaveSummaryEntityRow`；`resources/mapper/attendance/AttendanceRecordMapper.xml`
  - `service/AttendanceService.java`（打卡、补录/修正含数据范围校验、月度汇总、个人/全员年假统计）
- 后端 `oa-boot`：
  - `controller/AttendanceController.java`（新建，9 接口）、`dto/attendance/SaveAttendanceRecordRequest.java`（新建）
  - `config/OpenApiConfig.java`（修改：`v0.17.0`）
  - 11 个既有 `*HttpIT`（Announcement/ExpenseApplication/FormDefinition/LeaveApplication/MeetingRoom/PurchaseSealApplication/WorkflowDefinition/WorkflowDiagram/WorkflowExecution/WorkflowQuery/WorkflowTracking）的 OpenAPI 版本断言同步 `v0.17.0`
- 后端测试：`oa-boot/src/test/java/com/oa/business/attendance/service/AttendanceServiceTest.java`（16）、`oa-boot/src/test/java/com/oa/boot/it/AttendanceHttpIT.java`（4）
- 前端：
  - `frontend/src/api/attendance.ts`（新建：类型 + 9 个 API 函数、`AbortSignal`、空筛选/`ALL` 省略）；`frontend/src/api/index.ts`（修改导出）
  - `frontend/src/components/attendance/attendance-presenter.ts`（新建：权限/限制/枚举/月份日期工具/格式化/年假条辅助/表单校验与 payload/错误判定；兼容 number 输入）
  - `AttendancePagination.vue`、`AttendanceRecordModal.vue`（新建）
  - `frontend/src/views/AttendanceView.vue`（新建：我的考勤/考勤管理/年假统计三权限页签）
  - `frontend/src/router/menuRegistry.ts`（修改：`attendance/index`、`attendance-records/index`）；`frontend/src/layouts/navigation.ts`（修改：`Clock3` 图标映射）
  - 测试：`frontend/src/components/attendance/__tests__/attendance-presenter.spec.ts`（11）、`AttendanceView.spec.ts`（13）
- 文档：`docs/ATTENDANCE.md`（新建）；`docs/API.md`（标题/覆盖范围、新增 §4.28 考勤与年假 API、§7.23 验证口径）；`docs/ER.md`（当前基线加 V11、新增 §3.28 `attendance_record`、Task7.3 衔接与 Task10.2 权限、迁移与验证记录）；`docs/PROGRESS.md`

### 关键设计决策

- **范围控制**：仅实现打卡、管理员补录/修正、月度考勤汇总、个人与全员年假统计；不做请假/年假自动联动考勤、排班/节假日日历、加班调休、导出与看板；4 个按钮权限与 2 个菜单组件键留 Task10.2 种子。
- **打卡计算**：`lateMinutes = ceil(checkIn - (workStart + lateGrace))`、`earlyLeaveMinutes = ceil((workEnd - earlyGrace) - checkOut)`、`workMinutes = floor(checkOut - checkIn)`，均上限 1440；下班状态优先级 `LATE > EARLY_LEAVE > NORMAL`；同日重复打卡 `409/40900`，唯一键兜底并发。
- **补录 upsert 与越权修复**：按 `(userId, attendanceDate)` upsert 保留原 ID 并刷新员工/部门快照、来源改为 `MANUAL`；`canManageEmployee(scope, targetUserId, targetDeptId)` 在写库前校验目标员工是否在操作人数据范围内（`ALL/SELF/DEPT/DEPT_AND_CHILD/NONE`），越权返回 `403/40300` 且不落库。
- **统计口径**：月度应出勤工作日仅按周一至周五（当月截至今日、过去月整月、未来月 0），`presentDays=NORMAL+LATE+EARLY_LEAVE+BUSINESS_TRIP+FIELD`，`REST` 不参与出勤/缺记录；年假余额只读 `leave_balance`（未初始化展示 `oa.leave.annual-default-days` 默认 5.0 并标 `initialized=false`），12 月分布按申请起始日期归属、`APPROVED` 记 `totalDays`、`CLOSED` 记 `totalDays - cancelledDays`。
- **权限与审计**：`list/clock/manage/annual:stats` 四权限；管理端查询/员工选项/月度汇总/全员年假及补录写入按 `DataScopeService` 实时范围过滤；写操作记“考勤管理”操作日志（CREATE/UPDATE），读接口不记日志。
- **前端体验**：权限驱动三页签（无权限空态且零考勤请求）、今日打卡卡、月份/年份切换（清空旧数据 + `AbortController` 防竞态）、管理筛选/重置/分页、补录/修正弹窗（编辑锁定员工与日期）、个人年假余额 + 12 月使用条 + 申请明细、全员年假汇总与员工分页；number 输入统一 `String(... ?? '').trim()` 防 `.trim is not a function`。
- **真实浏览器排障**：复用同一 Edge profile 时无权限账号点击侧栏后动态 import `AttendanceView.vue` 请求无响应（导航停在 `/dashboard`、无 console 错误）；新建 profile 后 49/49 全通过，判定为浏览器本地缓存/连接环境问题而非产品缺陷，E2E 前重建 profile 并清 `localStorage`。

### 对外接口

- 9 个 `/api/v1/attendance` 接口与 4 个权限详见 `docs/API.md` §4.28；OpenAPI `v0.17.0`；Flyway V11；完整设计见 `docs/ATTENDANCE.md`。

### 验证命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 后端全量单测 + 打包（先停止占用 jar 的本机进程）
cd backend; .\mvnw.cmd -B clean verify
# 后端真实全量集成（需 deploy 下 MySQL/Redis/MinIO 启动并加载 deploy/.env 环境变量，清理 E2E 临时权限种子后运行）
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 前端
cd ..\frontend; pnpm type-check; pnpm test; pnpm build
# 真实浏览器 E2E（临时脚本，最终已删除）
node .tmp-task73\cdp-e2e.mjs
```

### 验证结果摘要

- 后端：`clean verify` 7 模块 BUILD SUCCESS，全量单元测试 **305/305 PASS**（`AttendanceServiceTest` 16 项），生成 `oa-boot-0.1.0-SNAPSHOT.jar`；真实全量 `*IT`（16 类）**88/88 PASS**（`AttendanceHttpIT` 4 + 既有 15 类 84）。
- 前端：`vue-tsc -b` 通过；Vitest 23 个测试文件 **176/176 PASS**；`vite build` 通过（`AttendanceView` 分包 JS 54.38 kB / gzip 14.32 kB）。
- 真实环境 E2E：Edge headless CDP 经 Vite 代理 + 真实后端/MySQL/Redis/MinIO，**49/49 PASS**、0 未捕获异常、0 `console.error`、0 浏览器错误日志、0 API 4xx/5xx（考勤 API 真实请求 40 次），覆盖管理员/员工/无权限三账号与 390×844 暗色响应式。
- 清理：临时后端/Vite/Edge 已停止；19500–19599 段 E2E RBAC/账号/菜单/关联、`attendance_record`、`leave_balance`、`biz_leave_apply`（`LV-E2E-ATT-%`）、考勤操作日志与临时登录日志清理复核为 0；Redis `oa:auth:*` 清理；`docker compose down` 后 3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留；`.tmp-task73/`、`attendance-it.log`、`backend-verify-7.3.log` 删除。

### 已知风险/待确认

- 4 个按钮权限与 2 个菜单组件键无种子，真实部署需在 Task10.2 下发；月度应出勤工作日仅按周一至周五，不含节假日/调休；年假 12 月分布按申请起始日期归属且余额只读 `leave_balance`。
- 补录/修正已校验目标员工数据范围，越权 `403/40300` 不落库；后续新增管理写接口须保持同样校验。
- 打卡/补录按服务端 `Asia/Shanghai` 本地时间无偏移处理；补录不改变 `leave_balance` 或请假申请状态，考勤与请假审批未自动联动。

---

## Task7.2 执行记录（2026-12-25 15:10）

### 当前执行子任务与状态

- 当前执行子任务：Task7.2 会议室预约与时间冲突校验
- 状态：已完成待审批
- 下一子任务：Task7.3 考勤与年假统计（等待用户回复“批准继续 Task7.3”，不得提前开发）

### 新增/修改文件

- 数据库：`backend/oa-boot/src/main/resources/db/migration/V10__init_meeting_booking.sql`（新建）—— `meeting_room` 会议室主表 + `meeting_booking` 预约记录表，唯一键/外键/索引/CHECK 约束
- 后端 `oa-collaboration`（`com.oa.collaboration.meeting`）：
  - `entity/MeetingRoom.java`、`MeetingBooking.java`
  - `dto/MeetingRoomCommand.java`、`MeetingRoomView.java`、`MeetingBookingSlot.java`、`MeetingRoomAvailability.java`、`MeetingBookingCommand.java`、`MeetingBookingView.java`
  - `mapper/MeetingRoomMapper.java`、`MeetingBookingMapper.java`、`MeetingUserRow.java`、`MeetingBookingRow.java`；`resources/mapper/meeting/MeetingRoomMapper.xml`、`MeetingBookingMapper.xml`
  - `service/MeetingConstants.java`、`MeetingRoomService.java`、`MeetingBookingService.java`
- 后端 `oa-boot`：
  - `controller/MeetingRoomController.java`（新建，6 接口）、`MeetingBookingController.java`（新建，4 接口，`RbacQueryService.hasPermission` 判断 `booking:manage`）
  - `dto/meeting/SaveMeetingRoomRequest.java`、`CreateMeetingBookingRequest.java`、`CancelMeetingBookingRequest.java`（新建）
  - `config/OpenApiConfig.java`（修改：`v0.16.0`）
  - 10 个既有 `*HttpIT`（Announcement/ExpenseApplication/FormDefinition/LeaveApplication/PurchaseSealApplication/WorkflowDefinition/WorkflowDiagram/WorkflowExecution/WorkflowQuery/WorkflowTracking）的 17 处版本断言由 `v0.15.0` 同步至 `v0.16.0`
- 后端测试：`oa-boot/src/test/java/com/oa/collaboration/meeting/service/MeetingServiceTest.java`（15）、`oa-boot/src/test/java/com/oa/boot/it/MeetingRoomHttpIT.java`（4）
- 前端：
  - `frontend/src/api/meetings.ts`（新建：类型 + 10 个 API 函数、`AbortSignal`、空筛选/`ALL` 省略）；`frontend/src/api/index.ts`（修改导出）
  - `frontend/src/components/meetings/meeting-presenter.ts`（新建：权限/状态/时间/校验/payload/错误判定；兼容 number 输入）
  - `MeetingPagination.vue`、`MeetingBookingModal.vue`、`MeetingRoomModal.vue`（新建）
  - `frontend/src/views/MeetingRoomView.vue`（新建：预约会议室/我的预约/管理三页签）
  - `frontend/src/router/menuRegistry.ts`（修改：`meetings/index`、`meeting-rooms/index`）；`frontend/src/layouts/navigation.ts`（修改：`CalendarDays` 图标映射）
  - 测试：`frontend/src/components/meetings/__tests__/meeting-presenter.spec.ts`（11）、`MeetingRoomView.spec.ts`（9）
- 文档：`docs/MEETING_ROOMS.md`（新建）；`docs/API.md`（标题/覆盖范围/Task7.2 覆盖项、新增 §4.27 会议室 API 与 §7.22 验证口径）；`docs/ER.md`（当前基线加 V9/V10、新增 §3.26–§3.27、Task7.2 衔接与 Task10.2 权限、迁移与验证记录）；`docs/PROGRESS.md`

### 关键设计决策

- **范围控制**：仅实现会议室资料维护、预约与时间冲突校验；会议审批流、参会人通知、周期会议、持久化消息中心不在范围；6 个按钮权限与 `/meetings` 菜单种子留 Task10.2。
- **冲突语义**：同一会议室、仅 `BOOKED`、半开区间 `[start_time, end_time)`；`existing.start_time < newEnd AND existing.end_time > newStart` 即冲突；相邻端点允许；取消即释放；开始必须晚于当前时间，单次最长 12 小时，参会人数不得超会议室容量。
- **并发防超订**：创建事务先 `SELECT ... FROM meeting_room WHERE id=? FOR UPDATE`，冲突查询 `MeetingBookingMapper.xml#selectConflictingBooking` 末尾再 `FOR UPDATE`，将同一会议室并发创建串行化，避免 MySQL REPEATABLE READ 下两个事务同时读到无冲突而双写入。
- **状态与权限**：会议室不物理删除，`ENABLED/DISABLED` 启停控制可预约性；停用不影响已有预约。读接口受 `room:list`/`room:manage`、`booking:list` 门控；`scope=ALL`、查看/取消他人预约或取消非本人预约需 `booking:manage`；越权 `403/40300`。
- **写操作审计**：新建/更新会议室记“会议室管理”操作日志，创建/取消预约记“会议室预约”操作日志；读接口不记日志；`@PreAuthorize` 拒绝不进入切面。
- **前端体验**：预约页按日期加载当日占用；409 冲突在弹窗红色横幅展示并保留输入；我的预约支持筛选/详情/取消原因；管理端支持会议室新建/编辑/快捷启停与全部预约筛选/取消；无权限空态、骨架、错误重试、390px 与暗色令牌。
- **真实浏览器修复**：`meeting-presenter.ts` 兼容 `<input type="number">` 的 Vue `v-model` 数字转换，避免 `.trim is not a function` 的 `TypeError`。

### 对外接口

- 10 个 `/api/v1/meeting-rooms`、`/api/v1/meeting-bookings` 接口与 6 个权限详见 `docs/API.md` §4.27；OpenAPI `v0.16.0`；Flyway V10。

### 验证命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 后端全量单测 + 打包
.\backend\mvnw.cmd -B clean verify
# 后端真实全量集成（需 deploy 下 MySQL/Redis/MinIO 启动并加载 deploy/.env 环境变量）
.\backend\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 前端
cd frontend; pnpm type-check; pnpm test; pnpm build
# 真实浏览器 E2E（临时脚本，最终已删除）
node .tmp-task72\cdp-e2e.mjs
```

### 验证结果摘要

- 后端：`clean verify` 7 模块 BUILD SUCCESS，全量单元测试 **289/289 PASS**，生成 `oa-boot-0.1.0-SNAPSHOT.jar`；真实全量 `*IT`（15 类）**84/84 PASS**（`MeetingRoomHttpIT` 4 + 既有 14 类 80）。
- 前端：`vue-tsc -b` 通过；Vitest 21 个测试文件 **152/152 PASS**；`vite build` 通过（`MeetingRoomView` 分包 JS 56.76 kB / gzip 14.59 kB）。
- 真实环境 E2E：Edge headless CDP 经 Vite 代理 + 真实后端/MySQL/Redis/MinIO，**19/19 步骤 PASS**、13 张截图（已删）、0 未捕获异常、唯一 consoleError 为预期 409 网络日志、无其他 API 4xx/5xx。
- 清理：临时后端/Vite/Edge 已停止；19300–19399 段 RBAC、`meeting_booking`/`meeting_room`、E2E 操作/登录日志复核为 0；Redis 28 键删除；`docker compose down` 后 3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留；`.tmp-task72/` 与 `meeting-it.log` 删除。

### 已知风险/待确认

- 6 个会议室/预约按钮权限与 `/meetings` 菜单无种子，真实部署需在 Task10.2 下发；无审批流/通知/周期会议，时间按服务端本地时区解释。
- 并发安全依赖 MySQL 行锁（`meeting_room` 行锁 + 冲突查询 `FOR UPDATE`），不可删除；换库或去事务需重做并发方案。
- 停用会议室不取消已有预约；`updateRoom` 未加前置状态条件，并发启停按最后写入生效，当前业务可接受。

---
## Task7.1 执行记录（2026-12-25 13:20）

### 当前执行子任务与状态

- 当前执行子任务：Task7.1 公告通知与已读/未读统计
- 状态：已完成待审批
- 下一子任务：Task7.2（等待用户回复“批准继续 Task7.2”，不得提前开发）

### 新增/修改文件

- 数据库：`backend/oa-boot/src/main/resources/db/migration/V9__init_announcement.sql`（新建）—— `cms_notice` 公告主表 + `cms_notice_read` 已读回执表，唯一键/索引/外键/CHECK 约束
- 后端 `oa-collaboration`（修改 `pom.xml` 增加 `mybatis-plus-spring-boot4-starter`）：
  - `notice/entity/Announcement.java`、`AnnouncementRead.java`
  - `notice/dto/AnnouncementCommand.java`、`AnnouncementDetail.java`、`AnnouncementSummary.java`、`AnnouncementManageSummary.java`、`AnnouncementOverview.java`、`AnnouncementReadResult.java`、`AnnouncementReadAllResult.java`、`AnnouncementStats.java`、`AnnouncementRecipient.java`
  - `notice/mapper/AnnouncementMapper.java`、`AnnouncementReadMapper.java`、`AnnouncementRecipientMapper.java`、`AnnouncementReadCount.java`、`AnnouncementUserRow.java`、`AnnouncementRecipientRow.java`、`AnnouncementOverviewRow.java`；`resources/mapper/notice/AnnouncementMapper.xml`、`AnnouncementReadMapper.xml`、`AnnouncementRecipientMapper.xml`
  - `notice/event/AnnouncementPublishedEvent.java`、`notice/service/AnnouncementConstants.java`、`notice/service/AnnouncementService.java`
- 后端 `oa-boot`：
  - `controller/AnnouncementController.java`（新建，13 个接口、7 个 `@PreAuthorize` 权限、5 个写接口 `@OperationLog`）
  - `dto/announcement/SaveAnnouncementRequest.java`、`WithdrawAnnouncementRequest.java`（新建）
  - `notification/AnnouncementNotificationListener.java`（新建，`ANNOUNCEMENT_PUBLISHED` SSE 通知翻译与投递）
  - `config/OpenApiConfig.java`（版本 `v0.15.0`）
  - `oa-common/.../exception/GlobalExceptionHandler.java`（修改：新增 `AsyncRequestNotUsableException` 处理方法）
  - 9 个既有 HTTP IT（Expense/FormDefinition/Leave/PurchaseSeal/WorkflowDefinition/WorkflowDiagram/WorkflowExecution/WorkflowQuery/WorkflowTracking）的 15 处版本断言由 `v0.14.0` 同步至 `v0.15.0`
- 后端测试：`oa-boot/src/test/java/com/oa/collaboration/notice/service/AnnouncementServiceTest.java`（19）、`oa-boot/src/test/java/com/oa/boot/notification/AnnouncementNotificationListenerTest.java`（5）、`oa-boot/src/test/java/com/oa/boot/it/AnnouncementHttpIT.java`（4）、`oa-common/src/test/java/com/oa/common/exception/GlobalExceptionHandlerTest.java`（修改新增 1 项）
- 前端：
  - `frontend/src/api/announcements.ts`（新建：类型、13 个 API 函数、空筛选/`ALL` 省略、`AbortSignal`）
  - `frontend/src/components/announcements/announcement-presenter.ts`（新建：权限/枚举/tone/时间/已读率/表单校验与 payload）
  - `frontend/src/components/announcements/AnnouncementPagination.vue`、`AnnouncementDetailModal.vue`、`AnnouncementEditorModal.vue`、`AnnouncementStatsModal.vue`（新建）
  - `frontend/src/views/AnnouncementCenterView.vue`（新建：阅读端 + 管理端双视图）
  - `frontend/src/api/index.ts`（修改：导出公告 API/类型）；`frontend/src/router/menuRegistry.ts`（修改：`collaboration/index`、`announcements/index` → `AnnouncementCenterView.vue`）；`frontend/src/layouts/navigation.ts`（修改：加 `Megaphone` 图标映射）
  - `frontend/src/design-system/ToastIsland.vue`（修改：关闭/展开/动作事件按 `data-toast-id` 定位 toast，修复退出动画空引用）
  - 测试：`frontend/src/api/__tests__/announcements.spec.ts`（4）、`frontend/src/components/announcements/__tests__/announcement-presenter.spec.ts`（6）、`frontend/src/components/announcements/__tests__/AnnouncementCenterView.spec.ts`（15）
- 文档：`docs/ANNOUNCEMENTS.md`（新建）；`docs/API.md`（标题/覆盖范围/版本、新增 §4.26 公告 API、追加 §7.21 验证口径、修正持久化消息中心表述）；`docs/PROGRESS.md`；`docs/NOTIFICATIONS.md`（修正消息中心范围表述）；`docs/ER.md`（新增 V9 两表结构与迁移/验证记录）

### 关键设计决策

- **范围控制**：按用户批准只做公告通知与已读/未读统计（`cms_notice`/`cms_notice_read`），不实现持久化消息中心 `msg_message`、不新增菜单/按钮权限种子（留 Task10.2）；E2E 临时 RBAC 数据独立 19100–19199 段并清理。
- **状态机与并发**：`DRAFT → PUBLISHED → WITHDRAWN`；仅草稿可编辑/发布/逻辑删除，仅已发布可下架；所有状态更新带前置状态条件，影响行数为 0 返回 `409/40900`；下架原因可选、trim 后空串存 `null`。
- **已读口径**：接收人 = 启用且未删除用户；发布时自动写发布人已读回执；标记已读/一键已读使用唯一键 `(notice_id, user_id)` 幂等写入；时间统一 `withNano(0)` 匹配 MySQL `DATETIME`，`readRate` 使用 `BigDecimal` 四舍五入两位小数；草稿统计 409，下架保留统计。
- **SSE 复用**：公告发布事务提交后 `afterCommit` 发布领域事件，`AnnouncementNotificationListener` 投递给全部启用用户（去重、排除操作人），`ANNOUNCEMENT_PUBLISHED` 复用 Task6.5 单实例内存 `RealtimeNotificationHub`，标题截断 32 码点、描述摘要/正文预览 100 码点、`tone` 按优先级映射、`actionLabel=查看公告`、`actionUrl=/announcements`；通知仅作实时提醒，公告正文以 `cms_notice` 为准。
- **权限与审计**：7 个按钮权限精确拆分阅读/管理/新建/编辑/发布/删除/统计；`GET /{id}` 允许 `list` 或 `manage`；写接口记录“公告管理”模块操作日志，成功与失败均记且参数脱敏；读接口不写日志。
- **前端体验**：公告中心复用设计系统（`FluidTabs`、`SpringModal`、`MagneticButton`、`GlassSurface`、`ToastIsland`）；阅读端打开未读已发布公告自动 `markRead` 并刷新概览/列表；管理端按权限与状态展示动作；支持筛选、分页、空态/错误重试/骨架、最简无权限空态、390px 与暗色令牌、`prefers-reduced-motion`。
- **健壮性修复**：真实浏览器发现并修复 `ToastIsland` 退出动画期间重复点击空引用；后端 `GlobalExceptionHandler` 显式处理 SSE 断连 `AsyncRequestNotUsableException`（仅 debug 日志，不尝试写 JSON）。

### 对外接口

- 13 个 `/api/v1/announcements` 接口与 7 个权限标识详见 `docs/API.md` §4.26；OpenAPI `v0.15.0`；Flyway V9；SSE 新通知类型 `ANNOUNCEMENT_PUBLISHED`（复用 `GET /api/v1/notifications/stream`，`actionUrl=/announcements`）。

### 验证命令

```powershell
$env:JAVA_HOME='D:\Tools\Java\jdk-25.0.5.1+2'; $env:PATH="$env:JAVA_HOME\bin;$env:PATH"
# 后端全量单测 + 打包
.\backend\mvnw.cmd -B clean verify
# 后端全量真实集成（需 deploy 下 MySQL/Redis/MinIO 已启动并加载 deploy/.env 对应环境变量）
.\backend\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 前端
cd frontend; pnpm type-check; pnpm test; pnpm build
# 真实浏览器 E2E（临时脚本，最终已删除）
node .tmp-task71\e2e-cdp.mjs
```

### 验证结果摘要

- 后端：`clean verify` 7 模块 BUILD SUCCESS，全量单元测试 **274/274 PASS**，重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`；全量 `*IT`（14 类）**80/80 PASS**（`AnnouncementHttpIT` 4/4；既有 13 类 76/76：`*HttpIT` 12 类 66/66、`DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；全量 IT 日志无异步断连/未处理异常噪声。
- 前端：`vue-tsc -b` 通过；Vitest 19 文件 **132/132 PASS**（新增 25 项）；`vite build` 通过（公告中心懒加载 JS 52.32 KB、CSS 29.51 KB）。
- 真实环境 E2E：Edge headless CDP 经 Vite 代理 + 真实后端/MySQL/Redis/MinIO，**60/60 断言 PASS**、16 张截图、0 未捕获异常/0 `console.error`/0 浏览器错误日志/0 API 4xx-5xx；覆盖经理创建/校验/编辑/发布/统计筛选、读者自动已读/权限隐藏/一键已读、SSE 公告 Toast 与动作跳转、刷新见 2 条已发布、下架、删除草稿、统计 100.00%、390×844 暗色响应式与暗色下四项页面/弹窗无横向溢出。
- 清理：临时后端/Vite/Edge 已停止；E2E 数据与后端 IT 数据清理复核；容器执行 `docker compose down`（命名卷保留），端口空闲；临时目录与日志删除。

### 已知风险/待确认

- `msg_message` 持久化消息中心未实现（范围外，后续任务）；前端 `collaboration/index` 与 `announcements/index` 均映射公告中心，菜单/权限种子仍待 Task10.2；真实部署需下发 7 个公告权限与对应菜单。
- 接收人分母为实时启用用户口径（用户启停会改变历史公告的未读/已读率）；下架公告保留统计但不再进入阅读列表；SSE 为单实例内存通道，离线用户仅能通过公告中心查看。
- 集成测试需避免与 E2E 临时权限种子冲突（测试后已清理临时段）；后续若扩大并发已读压测，可补充更高并发下的唯一键竞争回归。

---

## Task6.5 执行记录（2026-12-24 23:05）

### 当前执行子任务与状态

- 当前执行子任务：Task6.5 WebSocket/SSE 通知 + Dynamic Island 实时提醒
- 状态：已完成待审批
- 下一子任务：Task7.1 公告通知与已读/未读统计（等待用户批准继续）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/event/WorkflowNotificationType.java`、`WorkflowNotificationEvent.java`（新建）：11 种实时通知类型与流程通知领域事件 record
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（修改）：构造注入 `ApplicationEventPublisher`，在命令事务提交后 `afterCommit` 发布通知事件（启动/同意新任务、驳回到节点、转办、加签、委派、委派退回、催办、抄送、流程通过/驳回/撤回）；幂等重放与 noop 不重复；异常仅记录日志不影响已提交事务；同步更新类 Javadoc
- `backend/oa-boot/src/main/java/com/oa/boot/notification/NotificationProperties.java`、`NotificationDraft.java`、`RealtimeNotification.java`、`NotificationConnectedPayload.java`、`NotificationHeartbeatPayload.java`、`RealtimeNotificationHub.java`、`WorkflowNotificationListener.java`（新建）：配置、通知草稿/载荷、用户级 SSE 连接与有界回放缓冲/心跳中心、工作流事件到中文通知的监听翻译器
- `backend/oa-boot/src/main/java/com/oa/boot/controller/NotificationStreamController.java`（新建）：`GET /api/v1/notifications/stream` SSE 订阅接口（Bearer 鉴权、`Last-Event-ID` 透传、`Cache-Control: no-cache`、`X-Accel-Buffering: no`）
- `backend/oa-boot/src/main/java/com/oa/boot/config/SecurityConfig.java`（修改）：放行 Servlet `DispatcherType.ASYNC` 异步分派
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本升至 `v0.14.0`
- `backend/oa-boot/src/test/java/com/oa/boot/notification/RealtimeNotificationHubTest.java`（新建，6 项）、`WorkflowNotificationListenerTest.java`（新建，5 项）；`backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（修改，26 项含通知事件断言）；9 个 HTTP IT 的 15 处 `v0.13.0 → v0.14.0` 版本断言同步
- `frontend/src/api/http.ts`（修改）：导出 `refreshAccessToken` 供 SSE 401 刷新复用
- `frontend/src/api/notifications.ts`（新建）：`RealtimeNotification`/连接与心跳载荷类型、`SseEventParser` 增量解析器、载荷解析/归一化与相对时间格式化
- `frontend/src/api/notificationStream.ts`（新建）：基于 `fetch + ReadableStream` 的 `NotificationStreamClient`（Bearer 头、401 单次刷新重试、`Last-Event-ID`、心跳看门狗、指数退避重连、`online` 恢复、`reconnectNow`）
- `frontend/src/stores/notifications.ts`（新建）：Pinia 通知中心（会话最多 50 条、未读计数、已读/全部已读、Dynamic Island Toast、动作跳转、登出/切账号 `reset()` 并 `toast.clear()`）
- `frontend/src/api/index.ts`（修改）：导出实时通知 API 与类型
- `frontend/src/layouts/AppShell.vue`（修改）：顶栏通知铃铛与未读 badge、通知面板（连接状态/横幅/立即重连/空态/列表/全部已读/关闭）、动作权限校验与路由跳转、外部点击/Esc 关闭、注销清理、响应式与暗色样式
- `frontend/src/layouts/CommandPalette.vue`（修改）：命令面板入口改为「打开实时通知」
- `frontend/src/design-system/ToastIsland.vue`（修改）：增加 `data-testid="toast-island"` 与 `:data-toast-id`
- `frontend/src/api/__tests__/notifications.spec.ts`（新建，9 项）、`notificationStream.spec.ts`（新建，7 项）、`frontend/src/stores/__tests__/notifications.spec.ts`（新建，4 项，含 `stop(true)` 清空 Toast 断言）
- 文档：`docs/NOTIFICATIONS.md`（新建）；`docs/API.md`（标题/覆盖范围/版本说明、新增 §4.25 实时通知 SSE、追加 §7.20 验证口径、催办说明同步）；`docs/PROGRESS.md`

### 关键设计决策

- **工作流解耦**：`oa-workflow` 只定义类型枚举与事件并发布，不依赖通知实现；`oa-boot` 监听并翻译为中文标题/描述/语气，保持模块依赖单向（boot → workflow）。
- **事务提交后发布**：通知事件在 `afterCommit` 发布，发布/监听异常仅记录日志，不改变审批事务结果；幂等重放与 noop 不重复发送，避免重试产生重复提醒。
- **SSE 而非 WebSocket**：通知为服务端单向推送、无客户端上行需求，选用原生 `text/event-stream` 降低网关/连接管理复杂度；控制器仅要求登录，不新增按钮权限。
- **带事件序号的内存回放**：全局递增 `ntf-<seq>` 作为 SSE 事件 id；每用户保留 50 条/2 分钟回放缓冲，`Last-Event-ID` 续传且无在线连接时也写入缓冲；单用户最多 5 条连接，心跳 20s 清理死连接，连接超时 30m。
- **fetch 流客户端**：原生 `EventSource` 无法携带 `Authorization`，故使用 `fetch + ReadableStream` + 自研 SSE 增量解析；401 刷新令牌重试一次、心跳看门狗 2.5 倍周期、指数退避（1s–15s + 抖动）、`online` 与手动「立即重连」。
- **会话级 UI**：当前会话保留最近 50 条通知；新通知同时进入 Dynamic Island Toast（8s）与面板；点击 Toast 动作或面板条目会标已读并按权限校验后跳转 `/approvals`；登出/切账号调用 `stop(true)` 清空列表、事件 ID 与 Toast 队列，防止跨账号残留。
- **范围控制**：不新增 Flyway 迁移；持久化站内消息中心/公告已读留 Task7.1；单实例内存方案在多实例部署时替换为 Redis Pub/Sub。

### 对外接口

- 新增 `GET /api/v1/notifications/stream`（`produces=text/event-stream`，Bearer access token，任意启用用户；不需要额外按钮权限）：
  - 响应头：`Content-Type: text/event-stream`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`；
  - 事件：`connected`（`connectionId/userId/heartbeatIntervalSeconds/serverTime/replayBufferSize`）、`notification`（`id=ntf-<seq>`，JSON 包含 `id/type/title/description/tone/occurredAt/processInstanceId/processDefinitionKey/businessKey/taskId/taskName/actionLabel/actionUrl`）、`heartbeat`（`{"time": ISO}`）；
  - 重连带 `Last-Event-ID: ntf-<seq>` 回放 2 分钟内序号更大的最近通知；
  - 未登录/令牌无效/账号停用返回 `401/40100` JSON。
- 通知类型：`TASK_CREATED`、`TASK_RETURNED`、`TASK_TRANSFERRED`、`TASK_ADDED_SIGN`、`TASK_DELEGATED`、`TASK_DELEGATION_RETURNED`、`TASK_URGED`、`PROCESS_CC`、`PROCESS_COMPLETED`、`PROCESS_REJECTED`、`PROCESS_WITHDRAWN`；`actionUrl` 统一 `/approvals`。
- 配置前缀 `oa.notification`：`sse-timeout=30m`、`heartbeat-interval=20s`、`replay-ttl=2m`、`max-connections-per-user=5`、`replay-buffer-size=50`。
- OpenAPI `v0.14.0`；无新增 Flyway 迁移（仍 V1–V8）；无新增业务权限标识/菜单种子。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd clean verify
# 启动 MySQL/Redis/MinIO 并注入 OA_RUN_MYSQL_IT=true、OA_DB_URL/OA_DB_USERNAME/OA_DB_PASSWORD、OA_REDIS_*、OA_JWT_SECRET、OA_MINIO_* 后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
cd ..\frontend
.\node_modules\.bin\vue-tsc.CMD -b --force
.\node_modules\.bin\vitest.CMD run
.\node_modules\.bin\vite.CMD build
# 真实 SSE API E2E：node .tmp-task65\api-e2e.mjs
# 真实 Edge headless E2E：node .tmp-task65\browser-e2e.mjs；断线重连：reconnect-panel.mjs / reconnect-after.mjs
```

### 验证结果摘要

- 后端：`.\mvnw.cmd clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **250/250 PASS**（新增 `RealtimeNotificationHubTest` 6 + `WorkflowNotificationListenerTest` 5 = 11 项；`WorkflowServiceTest` 26 项）；全量集成测试 `*IT` **76/76 PASS**（13 个测试类，含 `DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2、`*HttpIT` 62）；9 个 HTTP IT 的 15 处版本断言同步 `v0.14.0`；重新打包 `oa-boot-0.1.0-SNAPSHOT.jar` 成功
- SSE API 级真实端到端：**18/18 PASS**（未登录 401、`connected` 头与载荷、11 类工作流通知按流程 A–D 覆盖、`Last-Event-ID` 回放、真实心跳、连接关闭无异常）
- Edge 真浏览器：主场景 **14/14 PASS**（动态 Island Toast、未读 badge、标记已读并跳转审批中心、面板已读/动作提示、催办累计与全部已读、抄送跳转、⌘K/Esc、暗色面板实色、390×844 无横向溢出、登出/切账号清空旧 Toast 与通知、0 异常/0 console.error/0 API 4xx-5xx）；断线重连专项 **3/3 PASS**（`reconnecting` 与横幅/立即重连按钮、新随机 JWT 密钥重启后经 401 刷新恢复 `connected`、重连后新抄送实时到达）
- 前端：`vue-tsc -b --force` 通过；`vitest run` 16 文件 **107/107 PASS**（原 87 + 20 项新增）；`vite build` 通过
- 清理：临时后端/Vite/Edge 已停止；MySQL 18000–18999 段 RBAC 与业务/Flowable 临时数据清零、元数据保留 8 行；Redis `DBSIZE=0`；容器已停止且端口空闲；`.tmp-task65` 已删除

### 已知风险/待确认

- 单实例 JVM 内存通道，不持久化；重启/过期后不补发，多实例需替换为 Redis Pub/Sub；完整持久化消息中心（`msg_message`）不在 Task7.1 范围，留后续任务
- 通知在 `afterCommit` 发布，失败只记日志不影响主事务；后续新增通知类型需复用接收人去重/排除操作人规则
- 前端登出/切账号必须清理通知与 Toast 队列，避免跨账号残留；SSE 401 只刷新令牌一次，刷新失败需重新登录
- 通知动作跳转需通过当前账号路由权限校验；无权限时标已读并提示「无法打开通知目标」
- 未新增 Flyway 迁移/权限种子；菜单与按钮权限种子仍留 Task10.2

---

## Task6.4 执行记录（2026-12-24 22:17）

### 当前执行子任务与状态

- 当前执行子任务：Task6.4 发起申请动态表单页，分步渐进披露
- 状态：已完成待审批
- 下一子任务：Task6.5 WebSocket/SSE 通知 + Dynamic Island 实时提醒（等待用户批准继续）

### 新增/修改文件

- `frontend/src/api/applications.ts`（新建）：`ApplicationType`、四类创建 payload、明细/详情摘要/提交响应类型、`createApplicationIdempotencyKey`（`web-apply-<type>-<uuid>`，≤64）、`submitApplicationApi`（四类路径映射 `/leave|expenses|purchases|seals/applications`）
- `frontend/src/api/index.ts`（修改）：导出 applications 类型与函数
- `frontend/src/components/applications/application-forms.ts`（新建）：四类 schema、步骤定义（`APPLICATION_TYPE_DEFS`/`APPLICATION_TYPES`/`APPLICATION_PERMISSIONS`）、选项常量、`todayLocalDate`、`calculateLeaveWorkingDays`、`validateLeaveSchedule`、`validateSealDetails`、`formatCurrency`、`createExpenseItemDraft`/`createPurchaseItemDraft`、`validateExpenseItems`/`validatePurchaseItems`、`buildApplicationPayload`、`buildReviewSections`、`previewApprovalRoute`、`getApplicationMetric`、`countVisibleSchemaFields`、`getFieldDisplayValue`
- `frontend/src/components/applications/ApplicationItemsEditor.vue`（新建）：报销/采购明细编辑（行增删、1–50 条限制、逐行错误、实时合计、采购行小计与可访问性标签）
- `frontend/src/components/applications/ApplicationReview.vue`（新建）：核对摘要（申请人/部门/类型、分组摘要行与明细项、修改按钮、合计脚注）
- `frontend/src/views/ApplicationStartView.vue`（新建）：四步向导页、权限门控、类型卡片、进度条、单玻璃摘要栏与审批路径预览、动态表单/明细/核对/成功页、幂等提交与错误保留
- `frontend/src/components/dynamic-form/DynamicFormRenderer.vue`（修改）：向后兼容新增 `fieldKeys?: string[]`（按当前步骤渲染/校验、内部保留完整值）与 `hideHeader?: boolean`（默认行为不变）
- `frontend/src/router/menuRegistry.ts`（修改）：`applications/index` 懒加载映射到 `ApplicationStartView.vue`；`forms/index` 保持 `DynamicFormLabView.vue`
- 测试：新增 `application-forms.spec.ts` 9 项、`ApplicationStartView.spec.ts` 5 项；`DynamicFormRenderer.spec.ts` 4→5 项（`fieldKeys` 跨步骤条件与隐藏字段 payload）
- `docs/APPLICATION_START.md`（新建）、`docs/API.md`（追加 §7.19）、`docs/PROGRESS.md`（顶部状态/验证记录/风险与本节执行记录）；后端源码、接口、权限与 Flyway 均未改动

### 关键设计决策

- **统一四步向导**：四类申请共用 `选择类型 → 主信息 → 明细/补充 → 确认提交`；类型页映射到 `applications/index`，不破坏 `forms/index` 动态表单实验页。
- **双层渐进披露**：步骤级通过 `DynamicFormRenderer.fieldKeys` 限制当前步骤渲染/校验并保留内部完整值；条件级通过 `visibleWhen` 控制请假 `handoverRemark`（仅年假/病假/婚假/产假/丧假）与用印 `contractAmount`（公章/合同章/财务章/法人章）、`counterparty`（公章/合同章）；页面用 `v-show` 保持渲染器常驻，跨步骤/返回修改不丢值。
- **隐藏字段裁剪**：`collectVisiblePayload` 同步当前 `formValues`、`buildApplicationPayload` 再按可见性省略可选字段；核对摘要同样跳过隐藏字段，避免将人事章/其他章不需要的合同金额与相对方提交或展示。
- **明细编辑器**：报销/采购明细数组独立为 `ApplicationItemsEditor`；逐行校验与按分累加实时合计，采购逐行计算“数量 × 单价”并严格保留两位小数与单行/整单上限。
- **权限与摘要**：类型卡片受 `business:<type>:create` 门控，无权限禁用并显示告警/清单；桌面右侧仅一张 `GlassSurface` 实时摘要卡片（申请人、部门、步骤、披露字段数、关键指标、审批路径预览与条件触发标记），不增加常驻模糊层预算。
- **提交与幂等**：校验失败自动定位首个错误步骤；核对页可返回修改；以 `JSON.stringify({type,payload})` 作为签名，同签名失败重试复用同一幂等键，内容变化后换键；提交中锁定并展示 loading；失败保留输入与核对页，成功展示单号/状态/指标/流程/归档编号/幂等重放标记。
- **真实环境验证口径**：临时构造 17000 段 7 个账号（无权限、申请人、部门负责人、2 名财务、总经理、管理员）、角色/菜单与 2026 年假余额，部署四条 BPMN 后走真实前端登录与提交；E2E 结束后完整清理临时数据并重启后端确认健康。

### 对外接口（复用既有接口，无后端改动）

- `POST /api/v1/leave/applications`：请求体 `leaveType/startDate/endDate/startPeriod/endPeriod/reason` + 可选 `contactPhone/handoverRemark`，请求头 `Idempotency-Key`。
- `POST /api/v1/expenses/applications`：请求体 `title` + 可选 `remark` + `items[{expenseDate,category,description,amount,remark?}]`。
- `POST /api/v1/purchases/applications`：请求体 `title` + 可选 `remark` + `items[{itemName,specification?,unit,quantity,unitPrice,remark?}]`。
- `POST /api/v1/seals/applications`：请求体 `title/sealType/documentName/copies/useDate` + 可选 `contractAmount/counterparty/remark`。
- 四类接口均沿用后端既有权限（`business:<type>:create`）、幂等与审批启动逻辑；OpenAPI 保持 `v0.13.0`，无新增权限标识与 Flyway 迁移。

### 验证命令（PowerShell）

```powershell
cd D:\Project\Java\OA\frontend
.\node_modules\.bin\vue-tsc.CMD -b --force
.\node_modules\.bin\vitest.CMD run
.\node_modules\.bin\vite.CMD build
```

- E2E 使用真实 MySQL 8.4.13 + Redis 7.4.12 + `oa-boot-0.1.0-SNAPSHOT.jar` + Vite dev server + Edge headless CDP；临时 CDP Node 脚本、SQL、日志与截图位于 `.tmp-task64`，验证完成后已删除。

### 验证结果摘要

- 前端：`vue-tsc -b --force` 通过；Vitest 13 个测试文件 **87/87 PASS**；`vite build` 通过。
- 真实 E2E：**全部场景 PASS、0 运行时异常/0 `console.error`**。无权限账号告警 + 4 卡禁用；申请人首屏与摘要栏正确；请假事假 1 天（`LV-20261224-C3A08474`）、报销 2 明细 ¥200.50（`EX-20261224-86A851EB`）、采购 2 台 × ¥1,999.50 = ¥3,999.00（`PO-20261224-3D3C179A`）、用印合同章切人事章后合同字段隐藏/备注保留/6/8 字段/核对不含合同金额/成功 ¥0.00 + 归档编号（`ARC-SL-20261224-CA1AF0C3`，`SL-20261224-CA1AF0C3`）全部提交成功；390px 无横向溢出；暗色主题生效。
- 数据落库核对：4 类业务主表各 1 条 `RUNNING` 且 `process_instance_id` 非空，`biz_expense_item=2`、`biz_purchase_item=1`；`ACT_RE_PROCDEF=4`（四流程各 v1）、`ACT_RU_TASK=4`（均为 `deptApprove`）、`ACT_HI_PROCINST=4`。
- 清理：17000 段 RBAC 六表与 `leave_balance`、四类业务表/明细/发票、三张追踪表、日志表均为 0 行；Flowable 37 张非元数据表清空且保留元数据 8 行；重启后端 `/api/v1/health` 200 后停止；Redis `oa:*` 清理后 `DBSIZE=0`；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；`.tmp-task64` 已删除。

### 已知风险/待确认

- 前端工作日估算不含法定节假日调休，最终以服务端为准；采购/用印路径预览的财务会签按默认至少 2 名财务展示，实际人数由后端解析
- 条件字段隐藏后不进入 payload，但渲染器内部保留完整值依赖页面保持常驻（`v-show`）；后续重构若卸载渲染器需同步保留状态或重置条件值
- 后端无改动、无新增接口/权限标识/Flyway 迁移（OpenAPI `v0.13.0`，Flyway V1–V8）；页面菜单/权限种子仍留 Task10.2
- Task6.5 WebSocket/SSE 通知 + Dynamic Island 实时提醒未开发，等待用户批准继续

---

## Task6.3 执行记录（2026-12-24 21:43）

### 新增/修改文件

- `frontend/src/api/workflow.ts`、`frontend/src/api/index.ts`（修改）：新增 `WorkflowInstanceStatus`、`DiagramNodeStatus`、`DiagramNodeCategory`、`DiagramEdgeStatus`、`TransitionAction`、`DiagramNode`、`DiagramEdge`、`WorkflowDiagram`、`TransitionRecord`、`WorkflowTransitions` 类型；新增 `getWorkflowDiagramApi(processInstanceId, signal?)`、`getWorkflowTransitionsApi(processInstanceId, signal?)`，路径 `/workflow/instances/${encodeURIComponent(id)}/diagram|transitions`，透传 `AbortSignal`
- `frontend/src/components/approvals/approval-flow.ts`（新建）：权限常量 `WORKFLOW_DIAGRAM_PERMISSION`、状态/节点/动作/结果映射与降级、`formatFlowDuration`、`truncateFlowLabel`、节点副标题/图标/无障碍描述、连线文案解析、Kahn 拓扑分层 + 同层垂直居中 + 环/回边兜底 `layoutWorkflowGraph`、到达/活动节点统计、时间线操作人/目标标签
- `frontend/src/components/approvals/WorkflowNodeGraph.vue`（新建）：纯 SVG 玻璃胶囊节点图（156×58 胶囊、渐变高光/rim/`color-mix()` 状态色、活动脉冲环与 reduced-motion 降级、自绘事件/网关/人员/任务图标、Bézier 连线与实线/虚线箭头、条件/默认标签、`useId()` 生成 SVG defs/marker id、`data-lenis-prevent` 横向滚动与活动节点自动滚动、图例、活动摘要与已到达/总节点进度、`<title>`/`aria-label`、空态）
- `frontend/src/components/approvals/WorkflowTimeline.vue`（新建）：按后端升序渲染流转记录，动作图标/色调（9 种动作 + 未知降级）、结果标签、序号/节点名兜底、操作人、目标用户/退回节点标签、评论块、空状态
- `frontend/src/components/approvals/ApprovalFlowPanel.vue`（新建）：权限门控（无权限不发请求并展示 `workflow:instance:diagram` 授权提示）、并行加载 diagram/transitions、独立骨架/错误重试（403 权限文案、404 后端 message 或兜底）、节点图/时间线 Tab 点击与左右方向键切换聚焦、折叠不重发请求、切换实例/关闭/卸载 abort 并清空状态
- `frontend/src/components/approvals/ApprovalDrawer.vue`（修改）：新增 `canViewFlow` prop 默认 `false`，可办理表单与只读态正文顶部挂载 `ApprovalFlowPanel`，桌面宽由 480px 调整为 560px，`.approval-drawer__flow { flex:none }`
- `frontend/src/views/ApprovalCenterView.vue`（修改）：新增 `canViewFlow = computed(() => auth.hasPermission(WORKFLOW_DIAGRAM_PERMISSION))` 并传入 `ApprovalDrawer`
- `frontend/src/components/approvals/__tests__/fixtures.ts`（修改）：新增 `makeDiagramNode`/`makeDiagramEdge`/`makeLeaveDiagram`/`makeTransition`/`makeTransitions` 夹具（真实 5 节点 leaveFlow 结构）
- 测试：新增 `approval-flow.spec.ts` 7 项、`WorkflowNodeGraph.spec.ts` 4 项、`WorkflowTimeline.spec.ts` 3 项、`ApprovalFlowPanel.spec.ts` 7 项；修改 `ApprovalDrawer.spec.ts` 6→7 项、`ApprovalCenterView.spec.ts` 12→14 项
- `docs/APPROVAL_CENTER.md`（更新至 Task6.1–6.3，新增 §5.6 流程轨迹面板）、`docs/API.md`（§4.18 前端接入说明、§7.18 Task6.3 验证记录）、`docs/PROGRESS.md` 更新状态/验证/风险/执行记录；后端源码、接口、权限与 Flyway 均未改动

### 关键设计决策

- **范围控制**：只消费 Task4.6 已交付的只读流程图/流转记录接口，不新增后端接口/DTO/Flyway，不提前开发 Task6.4 动态表单页；不引入 BPMN 渲染库，不暴露 BPMN 工程图。
- **权限与竞态**：`ApprovalFlowPanel` 仅在 `canViewFlow=true` 时并行发起 2 个 GET；无权限不发请求并展示授权提示。`AbortController` 在打开状态、实例 ID、权限变化、关闭和卸载时中止在途请求并清空旧数据；两个资源各自维护骨架、错误与重试。
- **玻璃胶囊节点图**：纯 SVG 自绘，胶囊固定 156×58；玻璃质感由 SVG 线性渐变高光、rim 描边与 `color-mix()` 状态色模拟，不新增 CSS `backdrop-filter`。活动节点脉冲环在 `prefers-reduced-motion: reduce` 下关闭；`useId()` 保证 SVG 渐变/marker id 多实例唯一。
- **布局与连线**：Kahn 拓扑分层，同层节点垂直居中；环/回边按剩余节点顺序兜底；已流转实线+实心箭头、未流转虚线+空心箭头；条件分支显示 `conditionExpression` 原文，默认分支显示「默认分支」；空节点图降级空状态不渲染 SVG。
- **横向滚动与活动节点可见性**：滚动容器带 `data-lenis-prevent`；首屏/图数据变化后若存在 `ACTIVE` 节点且未完整位于视口内，则自动将其居中滚入视口（已完整可见时不移动视口），解决总经理节点/390px 首屏看不到当前办理节点的问题。
- **时间线口径**：严格按后端升序展示，不重排；动作/结果/节点名/操作人/目标用户/退回节点/评论完整映射，未知动作中性降级；操作人按 ID 展示（与后端返回字段一致，不额外请求用户目录）。
- **文档容器适配**：流程面板随抽屉正文滚动，不新增滚动劫持；折叠按钮仅切换正文显隐不重发请求；Tab 支持 `ArrowLeft`/`ArrowRight` 切换并移动焦点，与抽屉内审批模式 tablist 互不干扰。

### 对外接口（复用既有接口，无后端改动）

- `GET /api/v1/workflow/instances/{processInstanceId}/diagram`：流程节点与连线状态（`NOT_STARTED`/`ACTIVE`/`COMPLETED`/`TERMINATED`、`TAKEN`/`NOT_TAKEN`、条件/默认分支、办理人/耗时等）。
- `GET /api/v1/workflow/instances/{processInstanceId}/transitions`：审批流转记录（按 `occurredAt` 升序、ID 升序，含动作/结果/节点/目标节点/操作人/评论）。
- 两个接口均需 `workflow:instance:diagram` 权限，只读不写操作日志；OpenAPI 保持 `v0.13.0`，无新增权限标识、无新增 Flyway 迁移。

### 验证命令（PowerShell）

```powershell
cd D:\Project\Java\OA\frontend
.\node_modules\.bin\vue-tsc.CMD -b
.\node_modules\.bin\vitest.CMD run
.\node_modules\.bin\vite.CMD build
```

- E2E 使用真实 MySQL 8.4.13 + Redis 7.4.12 + `oa-boot-0.1.0-SNAPSHOT.jar` + Vite dev server + Edge headless CDP，临时 16000 段 RBAC、`leaveFlow` 部署与 2 条真实请假申请均在验证后清理；覆盖浅色/暗色、桌面/390px、只读无权限、同意/退回节点、折叠/展开、方向键 Tab、自动滚动与 reduced-motion。

### 验证结果摘要

- 前端类型检查与构建：`vue-tsc -b` 通过；Vitest 11 个测试文件 **72/72 PASS**；`vite build` 通过（`ApprovalCenterView` 分包 JS 85.37 kB / gzip 26.32 kB，CSS 56.96 kB / gzip 7.79 kB）。
- 真实环境 E2E：**9/9 场景组 PASS（全部断言通过）**（部门负责人浅色图/时间线、折叠不重发、方向键 Tab、同意推进至总经理、总经理暗色图/时间线/自动滚动、UI 退回 deptApprove、部门重开 3 条时间线、只读无权限 0 请求、390px 全屏与 reduced-motion、无控制台错误），覆盖见顶部“验证记录”。
- 清理：16000 段临时 RBAC、业务表、Flowable 非元数据运行/历史/部署表、日志表与 Redis 均为 0；清理后重启后端 `/api/v1/health` 200 再停止；后端/Vite/Edge 已停止；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；`.tmp-task63` 已删除。

### 已知风险/待确认

- 节点图对复杂并行/嵌套循环仅保证节点不丢、布局不循环，不追求环路美学最优；后续若引入复杂流程可按 `layoutWorkflowGraph` 扩展
- 流程轨迹无权限时不发请求，`ApprovalDrawer.canViewFlow` 默认 `false`，新增入口需显式传权限结果
- 活动节点自动滚动只针对单个 `ACTIVE` 节点（并行多活动节点时定位首个）；并行多活动节点依赖底部摘要列出全部活动节点
- 同屏可见模糊元素实测 5/4（≤8），节点图未新增 `backdrop-filter`
- Task6.4 发起申请动态表单页未开发，等待用户批准继续

---

## Task6.2 执行记录（2026-12-24 20:59）

### 新增/修改文件

- `frontend/src/components/approvals/ApprovalDrawer.vue`（新建）：右侧审批抽屉（Reka Dialog + motion-v 弹簧动画、桌面悬浮玻璃/≤560px 全屏、滚动锁定、四模式 tablist 与方向键、常用语胶囊、意见计数、驳回终止/退回节点、转办目标、加签用户解析预览、权限与状态阻塞、只读态、提交中锁定与错误提示）
- `frontend/src/components/approvals/approval-actions.ts`（新建）：`ApprovalAction` / `ApprovalActionPayload` / `ApprovalActionMeta`、`APPROVAL_ACTIONS`、`APPROVAL_ACTION_PHRASES`（同意 4 / 驳回 4 / 转办 3 / 加签 3）、`parsePositiveUserId`、`parseSignUserTokens`、`MAX_COMMENT_LENGTH`、`MAX_TARGET_NODE_LENGTH`、`MAX_ADD_SIGN_USERS`
- `frontend/src/views/ApprovalCenterView.vue`（修改）：新增转办/加签 API 导入与权限 computed、抽屉状态与任务签名、全局快捷键在抽屉打开时跳过、`describeDrawerSuccess` 语义 Toast、`submitApprovalAction` 同 payload 幂等键复用与失败保留抽屉、模板挂载 `ApprovalDrawer` 并绑定 `handle`
- `frontend/src/components/approvals/ApprovalCardStream.vue`（修改）：新增 `handle` emit 与主按钮「办理」（`card-handle-button`）
- `frontend/src/components/approvals/ApprovalBatchTable.vue`（修改）：新增「办理」按钮（`row-handle-button`）与 `handle` emit，操作列样式与列宽调整
- `frontend/src/api/workflow.ts`、`frontend/src/api/index.ts`（修改）：`TaskIdempotencyAction`；`createTaskIdempotencyKey(action)` 前缀改为 `web-task-${action}-`；`rejectWorkflowTaskApi` 第 4 可选参数透传 `targetNode`；新增 `transferWorkflowTaskApi`、`addSignWorkflowTaskApi` 并导出
- `frontend/src/components/approvals/__tests__/approval-actions.spec.ts`（新建 3 项）、`ApprovalDrawer.spec.ts`（新建 6 项，mock `motion-v` 避免 happy-dom 动画取消 AbortError）、`ApprovalCenterView.spec.ts`（10→12 项）、`approval-presenter.spec.ts`（幂等键断言更新）
- `docs/APPROVAL_CENTER.md`（重写扩展 Task6.2 抽屉章节）、`docs/API.md`（§4.16.1 Task6.2 前端接入说明、§7.17 验证与范围记录）、`docs/PROGRESS.md` 更新状态/验证/风险/执行记录；后端源码、接口、权限与 Flyway 均未改动

### 关键设计决策

- **范围控制**：仅在既有单条审批接口之上实现前端抽屉，不新增后端接口/DTO/Flyway，不提前开发 Task6.3 时间线。
- **模式与阻塞**：四种模式按按钮权限过滤；`suspended` 阻塞全部、`delegationState=PENDING` 阻塞转办/加签、`addSignTask` 阻塞转办；无可用模式展示只读提示且不渲染表单；默认优先同意，其次首个可执行模式。
- **驳回与转办校验**：驳回默认终止流程并展示不可恢复警示；退回节点必填、≤128、不能等于当前节点并透传 `targetNode`；转办目标必须为正整数且不能是当前办理人。
- **加签解析与口径**：支持空格/中英文逗号/分号/顿号分隔、去重保序、预览无效片段；最多 20 人且不能包含操作人自己或当前办理人；后端 `pendingUserIds` 含原办理人，成功 Toast 与列表标签展示全量待同意人数。
- **幂等与错误处理**：同一 payload 重试沿用同一 `web-task-${action}-` 幂等键，payload 变化或成功后重置；提交中禁用输入与关闭（Esc/遮罩/关闭按钮均拦截）；失败保留抽屉并显示服务端错误，修改输入触发 `clear-error`。
- **视觉与可访问性**：桌面右侧悬浮玻璃抽屉、≤560px 全屏；滚动锁定与 `data-lenis-prevent`；模式切换使用 `role=tablist` 与方向键；浅色/暗色与 reduced-motion 降级均已实测。

### 对外接口（复用既有接口，无后端改动）

- `GET /api/v1/workflow/tasks/todo`：读取待办与状态标记（`suspended`、`delegationState`、`addSignTask`、`pendingUserIds`、`assigneeId`）。
- `POST /api/v1/workflow/tasks/{taskId}/approve`：同意，body `{comment?}`。
- `POST /api/v1/workflow/tasks/{taskId}/reject`：驳回，body `{comment?, targetNode?}`；不传 `targetNode` 终止流程，传入即退回指定用户任务节点。
- `POST /api/v1/workflow/tasks/{taskId}/transfer`：转办，body `{targetUser, comment?}`。
- `POST /api/v1/workflow/tasks/{taskId}/add-sign`：加签，body `{users, comment?}`。
- 以上命令均带 `Idempotency-Key`；OpenAPI 保持 `v0.13.0`，无新增权限标识、无新增 Flyway 迁移。

### 验证命令（PowerShell）

```powershell
cd D:\Project\Java\OA\frontend
.\node_modules\.bin\vue-tsc.CMD -b
.\node_modules\.bin\vitest.CMD run
.\node_modules\.bin\vite.CMD build
```

- E2E 使用真实 MySQL 8.4.13 + Redis 7.4.12 + `oa-boot-0.1.0-SNAPSHOT.jar` + Vite dev server + Edge headless CDP，临时 16000 段 RBAC、`leaveFlow` 部署与 5 条请假待办均在验证后清理。

### 验证结果摘要

- 前端类型检查与构建：`vue-tsc -b` 通过；Vitest 7 个测试文件 **48/48 PASS**；`vite build` 通过（`ApprovalCenterView` 分包 JS 58.88 kB / gzip 18.33 kB）。
- 真实环境 E2E：**41/41 PASS**（同意/驳回终止/转办/只读抽屉/加签/退回节点、浅色/暗色/390px/模糊层预算/reduced-motion/无控制台错误），覆盖见顶部“验证记录”。
- 清理：16000 段临时 RBAC、业务表、Flowable 运行/历史/部署表、日志表与 Redis `oa:*` 均为 0；临时后端/Vite/Edge 已停止；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；`.tmp-task62` 已删除。

### 已知风险/待确认

- 转办/加签目标通过用户 ID 文本输入，后续接入用户选择器需保持请求结构与后端校验兜底
- 加签 `pendingUserIds` 含原办理人，标签/Toast 按全量待同意人数展示
- 抽屉打开时可见模糊层实测 7/8（≤8），Task6.3 节点图与浮层须继续控制预算
- 流程时间线与 SVG 玻璃胶囊节点图未实现，等待用户批准继续 Task6.3
- `approvals/index` 菜单与按钮权限种子仍留 Task10.2，本地验收依赖临时 RBAC 数据（已清理）

---

## Task6.1 执行记录（2026-12-24 20:38）

### 新增/修改文件

- `frontend/src/views/ApprovalCenterView.vue`（新建）：审批中心主页面（Hero 概览、实色筛选栏、视图模式切换、卡片/列表/分页、键盘、批量同意/驳回确认弹窗与串行执行、结果横幅、403/空/错误态）
- `frontend/src/components/approvals/ApprovalCardStream.vue`（新建）：卡片流容器，支持活动索引聚焦滚动与详情展开
- `frontend/src/components/approvals/ApprovalBatchTable.vue`（新建/修改）：高对比实色批量表格、sticky 表头、内部滚动 `data-lenis-prevent`、行展开详情、全选 indeterminate、新增可选 `selectable` 只读控制
- `frontend/src/components/approvals/ApprovalDetails.vue`（新建）：任务/流程元数据详情与复制任务 ID
- `frontend/src/components/approvals/ApprovalPagination.vue`（新建）：分页条（`第 X–Y 条 · 共 N 条` 与当前页/总页数）
- `frontend/src/components/approvals/approval-presenter.ts`（新建）：`TodoTaskItem` 到卡片/表格展示模型转换（流程类型短标签、状态/催办标记、日期格式化）
- `frontend/src/components/approvals/__tests__/fixtures.ts`、`approval-presenter.spec.ts`、`ApprovalBatchTable.spec.ts`、`ApprovalCenterView.spec.ts`（新建）：新增 23 项前端单元测试
- `frontend/src/api/workflow.ts`（新建）：待办分页查询、`approveWorkflowTaskApi`、`rejectWorkflowTaskApi`、流程部署与 `createTaskIdempotencyKey(action)` 封装
- `frontend/src/api/http.ts`、`index.ts`、`types.ts`、`forms.ts`（修改）：HTTP 支持自定义请求头（`Idempotency-Key`）、审批中心相关类型与 API 导出
- `frontend/src/design-system/ApprovalCard.vue`、`frontend/src/design-system/approval.ts`（修改）：`ApprovalCard` 新增可选 `blur` prop（默认 `true`），审批展示类型补充
- `frontend/src/router/menuRegistry.ts`（修改）：`approvals/index` 由 `PlaceholderView` 切换为 `ApprovalCenterView.vue` 懒加载
- `docs/APPROVAL_CENTER.md`（新建）：审批中心前端结构、筛选/分页/键盘/批量审批契约、响应式、测试口径与代码索引；`docs/API.md`（修改）：§4.16.1 增加 Task6.1 前端接入说明、§7.16 增加验证与范围记录（OpenAPI 保持 `v0.13.0`）；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录

### 关键设计决策

- **视图模式与页大小**：`FluidTabs` 仅作「卡片流 / 批量列表」模式开关；卡片流 6 条/页、批量列表 10 条/页；模式持久化 `localStorage['oa.approvals.view-mode']`，非法值回退 `cards`；切换模式回到第 1 页并清空选择/展开/活动索引。
- **筛选与竞态**：流程类型变更立即查询；业务标识/当前节点输入 320ms 防抖，Enter 立即应用；筛选同步 URL 查询参数，刷新可恢复；`AbortController` + 请求序号防止慢响应覆盖新结果；筛选变化清空选择/展开/旧批量报告；空页自动回退一页。
- **批量操作边界**：后端不新增批量接口、不引入跨任务事务；前端按所选顺序串行调用既有单条 `approve`/`reject`，每条独立生成 `Idempotency-Key`，逐条捕获失败并汇总 `{taskId,businessKey,taskName,message}`；弹窗列出所选任务（前 6 条 + 其余数量）、可选意见（≤1000 字），驳回场景显式展示“终止流程实例、且无法恢复、不指定回退节点”警示；完成后结果横幅区分全成功/部分失败/全失败并 Toast 提示、刷新列表。
- **权限与只读**：缺少 `workflow:task:todo` 展示 403 提示；缺少 `workflow:task:approve`/`workflow:task:reject` 时隐藏/禁用批量按钮且 `ApprovalBatchTable` 禁用全部复选框并提示只读；`ApprovalCard` 卡片流显式 `blur=false` 将同屏模糊层控制在 5（≤8）。
- **键盘与可访问性**：J/K 循环移动活动项、Enter 展开/收起、Esc 收起、列表 X/Space 切换选择；忽略输入控件/弹窗打开/加载中与修饰键；表格行 `aria-expanded`/`aria-controls` 关联，复选框 indeterminate 同步。
- **范围控制**：后端源码、接口、权限与 Flyway 均未改动；单条审批抽屉、常用语胶囊、转办/加签与流程时间线留待 Task6.2/Task6.3，未提前开发。

### 对外接口（复用既有接口，无后端改动）

- `GET /api/v1/workflow/tasks/todo`（权限 `workflow:task:todo`）：`page`、`size`、`processDefinitionKey`、`businessKey`、`taskName`，返回 `PageResult<TodoTaskItem>`；卡片流 `size=6`、批量列表 `size=10`。
- `POST /api/v1/workflow/tasks/{taskId}/approve`（权限 `workflow:task:approve`，body 可选 `{comment}`，请求头 `Idempotency-Key`）：批量同意按序逐条调用。
- `POST /api/v1/workflow/tasks/{taskId}/reject`（权限 `workflow:task:reject`，不传 `targetNode` 即终止流程，请求头 `Idempotency-Key`）：批量驳回按序逐条调用；部分失败不回滚成功项。
- `POST /api/v1/workflow/definitions/deploy`（仅 E2E 临时部署使用，非页面功能）；OpenAPI 保持 `v0.13.0`，无新增权限标识、无新增 Flyway 迁移。

### 验证命令（PowerShell）

```powershell
cd D:\Project\Java\OA\frontend
.\node_modules\.bin\vue-tsc.CMD -b
.\node_modules\.bin\vitest.CMD run
.\node_modules\.bin\vite.CMD build
```

- E2E 使用真实 MySQL 8.4.13 + Redis 7.4.12 + 重新打包的 `oa-boot-0.1.0-SNAPSHOT.jar` + Vite dev server + Edge headless CDP，临时账号/菜单/业务流程数据均位于 15000 段并在验证后清理。

### 验证结果摘要

- 前端类型检查与构建：`vue-tsc -b` 通过；Vitest **37/37 PASS**（5 个测试文件，新增 23 项）；`vite build` 通过（`ApprovalCenterView` 分包 JS 36.12 kB / gzip 11.90 kB）。
- 真实环境 E2E：**48/48 PASS**（卡片流/批量列表/筛选/分页/键盘/批量同意/批量驳回/只读态/移动端/主题与 reduced-motion/无控制台错误），覆盖见顶部“验证记录”。
- 清理：15000 段临时 RBAC、四业务/Flowable 表、临时日志记录与 Redis `oa:*` 均为 0；临时后端/Vite/Edge 已停止；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；`.tmp-task61` 已删除。

### 已知风险/待确认

- 批量审批无服务端事务，部分失败会保留已成功项，依赖结果横幅提示用户核对失败任务
- 批量选择不跨页/筛选保留；切换分页/筛选/模式/刷新均清空
- 卡片流关闭 `blur` 以控制模糊层预算；后续页面继续遵循玻璃仅用于控制层的约定
- 单条审批抽屉、常用语、转办/加签与流程时间线未实现，等待 Task6.2 批准
- `approvals/index` 菜单与按钮权限种子仍留 Task10.2，本地验收依赖临时 RBAC 数据（已清理）

---

## Task5.5 执行记录（2026-12-24 18:25）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/event/WorkflowProcessEndedEvent.java`（新建）：流程终态领域事件 record（`processInstanceId/processDefinitionId/processDefinitionKey/businessKey/formKey/businessType/finalStatus/action/operatorId/occurredAt`）
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（修改）：构造注入 `ApplicationEventPublisher`，新增 `publishProcessEnded` 与 `parseOperatorId`；在 `startProcessInternal`（仅流程启动即结束）、`completeApprovedResult`（仅流程结束）、`rejectInternal`（驳回终止/退回后结束）、`withdrawInternal` 同事务发布终态事件，非终态不发布
- `backend/oa-business/src/main/java/com/oa/business/callback/BusinessProcessCallbackHandler.java`、`ProcessCallbackSupport.java`、`AbstractBusinessProcessCallbackHandler.java`、`WorkflowBusinessCallbackListener.java`（新建）：处理器 SPI、终态映射/匹配/时间与操作人归一化工具、抽象基类、`@EventListener` + `@Transactional(propagation = MANDATORY, rollbackFor = Exception.class)` 同步分发监听器
- `backend/oa-business/src/main/java/com/oa/business/callback/LeaveProcessCallbackHandler.java`、`ExpenseProcessCallbackHandler.java`、`PurchaseProcessCallbackHandler.java`、`SealProcessCallbackHandler.java`（新建）：请假（状态 + 年假余额结算/释放）、报销（状态，打款保持 `UNPAID`）、采购/用印（状态 + 审批通过写 `archived_at`）处理器
- `backend/oa-business/src/main/java/com/oa/business/leave/mapper/LeaveApplicationMapper.java`（修改）：新增 `selectByApplyNoAndProcessInstanceId` 与条件更新 `finishRunning(id, processInstanceId, status, operatorId, now)`
- `backend/oa-business/src/main/java/com/oa/business/leave/mapper/LeaveBalanceMapper.java`（修改）：新增条件原子 SQL `settleFrozenDays`（`used_days += days, frozen_days -= days`）与 `releaseFrozenDays`（`frozen_days -= days`），均要求 `frozen_days >= days` 且 `deleted = 0`
- `backend/oa-business/src/main/java/com/oa/business/expense/mapper/ExpenseApplicationMapper.java`（修改）：新增条件更新 `finishRunning(applyNo, processInstanceId, status, operatorId, now)`（`status='RUNNING' AND deleted=0`）
- `backend/oa-business/src/main/java/com/oa/business/procurement/purchase/mapper/PurchaseApplicationMapper.java`、`seal/mapper/SealApplicationMapper.java`（修改）：新增条件更新 `finishRunning`，`archived_at = CASE WHEN #{status}='APPROVED' THEN #{now} ELSE archived_at END`
- `backend/oa-business/src/main/java/com/oa/business/leave/service/LeaveApplicationService.java`（修改）：类 Javadoc 补充 Task5.5 回调在同事务结算/释放年假冻结说明，指向 `docs/CALLBACK.md`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（修改）：构造注入 `ApplicationEventPublisher` mock，新增终态事件捕获/驳回终止/撤回/非终态不发布/启动即结束发布断言（26 项）
- `backend/oa-boot/src/test/java/com/oa/business/callback/WorkflowBusinessCallbackListenerTest.java`（新建，4 项）、`LeaveProcessCallbackHandlerTest.java`（7 项）、`ExpenseProcessCallbackHandlerTest.java`（3 项）、`PurchaseProcessCallbackHandlerTest.java`（3 项）、`SealProcessCallbackHandlerTest.java`（3 项）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowBusinessCallbackHttpIT.java`（新建，5 项）：真实 MySQL/Redis/Flowable/HTTP 回调集成测试（14000 段临时 RBAC、部署前缀 `OA-CB-IT-`、全量零残留断言）
- `backend/oa-boot/src/test/java/com/oa/boot/it/LeaveApplicationHttpIT.java`、`PurchaseSealApplicationHttpIT.java`（修改）：同步 Task5.5 行为——长假最终 `APPROVED`（中间部门审批仍 `RUNNING`）、大额采购最终 `APPROVED` 且 `archivedAt` 非空
- 文档：新建 `docs/CALLBACK.md`；更新 `docs/API.md`（§4.20–§4.23 范围与归档/回调说明、新增 §4.24 审批终态回调汇总）、`docs/ER.md`（状态自动流转与 `archived_at` 说明、Task5.5 实测）、`docs/LEAVE.md`、`docs/EXPENSE.md`、`docs/PROCUREMENT.md`、`docs/FLOWABLE.md`（新增 §15 终态事件与业务回调）、`docs/PROGRESS.md`

### 关键设计决策

- **事件驱动而非业务侵入**：`oa-workflow` 只定义并发布 `WorkflowProcessEndedEvent`，不依赖 `oa-business`；`oa-business` 监听事件并通过处理器 SPI 分发，保持模块单向依赖（boot → business → workflow）；`WorkflowService` 通过 `ApplicationEventPublisher` 解耦发布。
- **只在终态发布**：审批通过但仍有后续任务、驳回至中间节点等非终态不发布事件，业务单据保持 `RUNNING`；终态映射 `COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`。
- **强制同事务（MANDATORY）**：监听器以 `@Transactional(propagation = MANDATORY, rollbackFor = Exception.class)` 加入 `WorkflowService` 命令事务，处理器异常会回滚 Flowable 任务/历史、流程绑定、审批记录、业务状态与年假余额整笔操作；失败不写 `saveReplayAfterCommit` 幂等结果，修正后同一 `Idempotency-Key` 可重试。
- **按配置多键匹配**：`AbstractBusinessProcessCallbackHandler` 要求 `businessKey`/`processInstanceId` 非空且 `finalStatus` 支持，并按 `businessType`/`formKey`/`processDefinitionKey` 任一忽略大小写匹配；无处理器匹配（如通用工作流测试）静默忽略。
- **条件更新幂等**：五张业务 Mapper 新增 `finishRunning` 条件 SQL，只更新 `status='RUNNING' AND deleted=0` 的记录（报销/采购/用印同时匹配 `apply_no + process_instance_id`），更新 0 行自然忽略，重复事件/重放不产生二次副作用。
- **请假年假余额联动**：`LeaveProcessCallbackHandler` 先条件更新 `biz_leave_apply.status`，成功且 `leaveType=ANNUAL` 时按申请开始日期年度结算（通过 `settleFrozenDays`）或释放（驳回/撤回 `releaseFrozenDays`）；余额条件更新 0 行抛 `BusinessException(ResultCode.CONFLICT, ...)`（`409/40900`）回滚整笔审批；非年假只改状态。
- **报销/采购/用印**：报销审批终态更新 `status`，`payment_status` 保持 `UNPAID`（打款仍留后续任务）；采购/用印审批通过写 `archived_at = now`，驳回/撤回不写；`archive_no` 沿用提交时预留值，不重新生成。
- **范围控制**：无新增 HTTP 接口、无请求/响应 schema 变化、无新增 Flyway 迁移；OpenAPI 保持 `v0.13.0`；只后端实现，未改前端，未提前开发 Task6.1。

### 对外接口

- 无新增路径/DTO/权限标识；行为变化挂在既有工作流命令接口：
  - `POST /api/v1/workflow/tasks/{taskId}/approve`（流程全部通过后回调）
  - `POST /api/v1/workflow/tasks/{taskId}/reject`（不传 `targetNode` 驳回终止后回调；退回节点等非终态不回调）
  - `POST /api/v1/workflow/instances/{processInstanceId}/withdraw`（撤回后回调）
  - `POST /api/v1/workflow/instances`（仅流程启动即结束时回调）
- 回调结果：请假 → `APPROVED`（年假冻结转已用）/`REJECTED` 或 `WITHDRAWN`（释放冻结）；报销 → `APPROVED`/`REJECTED`/`WITHDRAWN`（`paymentStatus` 保持 `UNPAID`）；采购/用印 → `APPROVED`（写 `archivedAt`）/`REJECTED` 或 `WITHDRAWN`（`archivedAt` 为空）。
- 错误：余额条件更新失败 → `409/40900` `年假余额状态异常，无法结算审批通过的冻结天数` / `年假余额状态异常，无法释放驳回或撤回的冻结天数`，整笔回滚；OpenAPI `v0.13.0`（未变）；Flyway 仍 V1–V8（未新增）。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
# 启动 MySQL/Redis/MinIO（deploy/.env 提供 MYSQL_*、REDIS_*、MINIO_*，OA_RUN_MYSQL_IT=true）后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowBusinessCallbackHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 清理：docker compose --env-file .env down
```

### 验证结果摘要

- 后端单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，**239/239 PASS**（原 219 项全回归 + 新增 20 项回调单测；`WorkflowServiceTest` 26 项含终态事件断言）
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + Flowable 8 + 随机端口 HTTP）：`WorkflowBusinessCallbackHttpIT` **5/5 PASS**；`*HttpIT`（11 个测试类）**62/62 PASS**；全量 `*IT`（13 个测试类）**76/76 PASS**（含 `DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；`LeaveApplicationHttpIT`/`PurchaseSealApplicationHttpIT` 既有断言同步至 Task5.5 行为
- 清理：`sys_user` 14000 段、`biz_leave_apply`/`leave_balance`/`biz_expense_apply`/`biz_purchase_apply`/`biz_seal_apply`、`wf_business_binding`/`wf_process_variable`/`biz_approval_record`、`ACT_RU_TASK`/`ACT_HI_PROCINST`/`ACT_RE_DEPLOYMENT`、`sys_oper_log`/`sys_login_log` 均为 0 行；Redis `oa:*` 0 个；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均空闲，命名卷保留

### 已知风险/待确认

- 回调仅经 `WorkflowService` 发布，绕过服务直接操作 Flowable 不会同步业务状态
- 监听器强制要求已存在事务（`MANDATORY`），后续扩展发布路径不得破坏事务边界；同步执行且异常回滚整笔审批
- 处理器按 `businessType`/`formKey`/`processDefinitionKey` 任一匹配且首个命中即返回，多业务共用 key 时需注意配置优先级
- 年假余额异常返回 409 并回滚，不产生半成功状态；人工调账需修复余额后重试
- 报销打款动作仍为后续任务；采购/用印归档仅写 `archived_at`，无独立归档文件流程
- 仅后端与文档变更，无新增 HTTP/Flyway 迁移；前端页面留待后续任务

---

## Task5.4 执行记录（2026-12-24 17:40）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V8__init_purchase_and_seal_application.sql`（新建）：先重建 `chk_wf_process_variable_type` 允许 `LIST`；新建 `biz_purchase_apply`（采购主表）、`biz_purchase_item`（采购明细子表，`ON DELETE CASCADE`）、`biz_seal_apply`（用印申请表），共 6 个唯一键、1 个级联外键、11 个表级 CHECK
- `backend/oa-boot/src/main/resources/processes/purchaseFlow.bpmn20.xml`、`sealFlow.bpmn20.xml`（新建）：采购/用印审批模板（部门负责人 → 财务并行多实例会签全员同意 → `${highAmount}` 网关决定总经理审批或直接结束；默认不自动部署）
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（修改）：支持 `List<String>` 流程变量（`MAX_LIST_VARIABLE_ITEMS=20`、`MAX_LIST_ITEM_LENGTH=128`，元素非空且不含逗号/换行），错误文案更新
- `backend/oa-workflow/src/main/java/com/oa/workflow/entity/WorkflowProcessVariable.java`（修改）：新增 `TYPE_LIST="LIST"`
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowTrackingService.java`（修改）：`LIST` 变量快照/还原（英文逗号分隔）
- `backend/oa-workflow/src/main/java/com/oa/workflow/config/FlowableMultiInstanceConfig.java`（新建）：`EngineConfigurationConfigurer<SpringProcessEngineConfiguration>` 关闭 `parallelMultiInstanceAsyncLeave`，修复财务会签连续审批的乐观锁并发冲突
- `backend/oa-business/src/main/java/com/oa/business/procurement/config/PurchaseProperties.java`、`SealProperties.java`、`ProcurementConfiguration.java`（新建）：`oa.purchase.*` / `oa.seal.*` 配置绑定与启动校验
- `backend/oa-business/src/main/java/com/oa/business/procurement/spi/ProcurementEmployeeDirectory.java`、`ProcurementEmployeeProfile.java`（新建）：组织目录 SPI（启用员工/部门负责人/按角色查启用用户列表与首个启用用户）
- `backend/oa-business/src/main/java/com/oa/business/procurement/support/ProcurementSupport.java`、`ProcurementApprovers.java`（新建）：文本规范化/错误工具、部门负责人/财务多实例会签集合/总经理解析
- `backend/oa-business/src/main/java/com/oa/business/procurement/purchase/**`（新建）：`PurchaseConstants`、`PurchaseAmountCalculator`、`PurchaseApplicationService`、请求/视图 DTO（`PurchaseItemCommand`、`PurchaseApplyCommand`、`PurchaseItemView`、`PurchaseApplicationSummary`、`PurchaseApplicationDetail`、`PurchaseSubmitResult`）、实体 `PurchaseApplication`/`PurchaseItem`、Mapper 接口与 `resources/mapper/purchase/PurchaseApplicationMapper.xml`
- `backend/oa-business/src/main/java/com/oa/business/procurement/seal/**`（新建）：`SealConstants`、`SealAmountCalculator`、`SealApplicationService`、请求/视图 DTO（`SealApplyCommand`、`SealApplicationSummary`、`SealApplicationDetail`、`SealSubmitResult`）、实体 `SealApplication`、Mapper 接口与 `resources/mapper/seal/SealApplicationMapper.xml`
- `backend/oa-system/src/main/java/com/oa/system/mapper/SysRoleMapper.java`（修改）：新增 `selectActiveUserIdsByRoleCode`（按启用角色查询全部启用用户 ID）
- `backend/oa-boot/src/main/java/com/oa/boot/procurement/SystemProcurementEmployeeDirectory.java`（新建）：组织目录 SPI 系统实现
- `backend/oa-boot/src/main/java/com/oa/boot/dto/purchase/PurchaseItemRequest.java`、`CreatePurchaseApplicationRequest.java`、`dto/seal/CreateSealApplicationRequest.java`（新建）：请求 DTO 与 Bean Validation
- `backend/oa-boot/src/main/java/com/oa/boot/controller/PurchaseApplicationController.java`、`SealApplicationController.java`（新建）：`/api/v1/purchases/**` 与 `/api/v1/seals/**` 各 3 个操作（共 6 路径），按钮权限与操作日志
- `backend/oa-boot/src/main/resources/application.yml`（修改）：新增 `oa.purchase.*`、`oa.seal.*` 配置
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.12.0` → `v0.13.0`
- `backend/oa-boot/src/test/java/com/oa/business/procurement/service/PurchaseAmountCalculatorTest.java`（新建，6 项）、`PurchaseApplicationServiceTest.java`（新建，12 项）、`SealApplicationServiceTest.java`（新建，9 项）、`com/oa/workflow/config/FlowableMultiInstanceConfigTest.java`（新建，2 项）
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`、`WorkflowTrackingServiceTest.java`（修改）：补充 `List<String>` 变量校验、快照/还原断言
- `backend/oa-boot/src/test/java/com/oa/boot/it/PurchaseSealApplicationHttpIT.java`（新建，6 项，13000–13099 段临时 RBAC、部署前缀 `OA-PS-IT-`）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowExecutionHttpIT.java`（修改）：旧的「列表变量不支持」断言改为 Map 等不支持类型返回 `400/40000` + 新错误文案
- 8 个既有 HTTP IT（`ExpenseApplicationHttpIT`、`FormDefinitionHttpIT`、`LeaveApplicationHttpIT`、`WorkflowDiagramHttpIT`、`WorkflowTrackingHttpIT`、`WorkflowDefinitionHttpIT`、`WorkflowQueryHttpIT`、`WorkflowExecutionHttpIT`，修改）：OpenAPI 断言同步 `v0.13.0`
- `docs/PROCUREMENT.md`（新建）；`docs/API.md`（新增 §4.22、§4.23、§7.14 与配置/代码索引同步）、`docs/ER.md`（新增 §3.20–§3.23、§4/§5 同步）、`docs/FLOWABLE.md`（新增 §14）、`docs/PROGRESS.md`（修改）

### 关键设计决策

- **采购主子表 + 服务端金额**：`biz_purchase_apply` 存汇总金额、单号 `PO-yyyyMMdd-<8位大写hex>` 与归档编号 `ARC-PO-yyyyMMdd-<8位大写hex>`；`biz_purchase_item` 按顺序存明细（`sort_order`）。请求不接收行金额/总金额，`PurchaseAmountCalculator` 逐行按「数量 × 单价」精确两位计算并 `setScale(2, UNNECESSARY)`（超过两位小数直接拒绝），单行 ≤`1000000.00`、整单 ≤`9999999.99`。
- **用印单表**：`biz_seal_apply` 单号 `SL-yyyyMMdd-<8位大写hex>`、归档编号 `ARC-SL-yyyyMMdd-<8位大写hex>`；`sealType` trim 转大写限六类；`useDate` 2000–2100 且不早于今天；`copies` 1–100；`contractAmount` 可空按 `0.00`。
- **金额阈值统一分支**：采购按 `totalAmount`、用印按 `contractAmount` 与各自配置阈值（默认 `50000.00`）比较，严格大于才置 `highAmount=true` 并在流程变量追加 `gmApprover`；恰好等于阈值不进入总经理审批。
- **财务多实例会签**：`ProcurementApprovers.resolveFinanceCountersign` 取启用角色 `FINANCE` 下全部启用用户，剔除申请人、去重、按用户 ID 升序，最少 2 人、最多取前 20 人；BPMN `financeCountersign` 为并行多实例（`flowable:collection="${financeApprovers}"`、`flowable:elementVariable="financeApprover"`、`assignee="${financeApprover}"`、`completionCondition=${nrOfCompletedInstances == nrOfInstances}`），全部同意才推进。
- **归档编号预留**：`archive_no` 在提交时生成（`ARC-` + `apply_no`）并单独唯一键保护，`archived_at` 留空；后续 Task5.5 审批通过归档时写入时间，不需要再生成编号。
- **流程变量扩展 LIST**：为传递多实例审批人集合，`WorkflowService` 扩展 `List<String>` 变量（元素非空、≤20 项、每项 ≤128 且不含逗号/换行）；`WorkflowTrackingService` 以英文逗号拼接快照并还原；V8 同步扩展 `chk_wf_process_variable_type`。
- **Flowable 8 并行多实例同步离开**：实测发现默认 `parallelMultiInstanceAsyncLeave=true` 在非最后一位会签人同意时投递 `parallel-multi-instance-complete` 异步作业，下一位会签人紧接提交时触发 `FlowableOptimisticLockingException`（`409/40900`）；新增 `FlowableMultiInstanceConfig` 调用 `setParallelMultiInstanceAsyncLeave(false)`，使每个实例在审批事务内同步落库，并保留显式全员完成条件。
- **提交顺序与幂等**：采购「主表 → 明细 → 启动流程 → 回写实例」、用印「主表 → 启动流程 → 回写实例」在同一事务；`Idempotency-Key` 先查 `(created_by, request_id)` 已成功记录，重放返回首次详情且 `idempotentReplay=true`，失败不占用键，并发同键由唯一键兜底 `409/40900`；流程启动失败（未部署 404、挂起 409）整体回滚。
- **权限/数据权限/审计**：`business:purchase:list/create`、`business:seal:list/create`；列表/详情 `@DataPermission(table="biz_purchase_apply"/"biz_seal_apply")`；写操作 `@OperationLog`（`采购管理`/`用印管理`，`提交采购申请`/`提交用印申请`）；只读不写日志；无种子数据。
- **任务边界**：审批结果回调监听器（自动更新 `status`、写入 `archived_at`、年假/余额结算等）属于 Task5.5，本任务未实现；采购/用印前端页面不在本轮范围。

### 对外接口

- `POST /api/v1/purchases/applications`（`business:purchase:create`，可选 `Idempotency-Key`）→ `Result<PurchaseSubmitResult>`：提交采购申请（主子表 + 归档编号 + 多级会签流程）
- `GET /api/v1/purchases/applications`（`business:purchase:list`）→ `Result<PageResult<PurchaseApplicationSummary>>`：`page/size/status/keyword`，按 `id` 倒序，数据权限过滤
- `GET /api/v1/purchases/applications/{id}`（`business:purchase:list`）→ `Result<PurchaseApplicationDetail>`：含 `items`，不可见/不存在 `404/40400`
- `POST /api/v1/seals/applications`（`business:seal:create`，可选 `Idempotency-Key`）→ `Result<SealSubmitResult>`：提交用印申请
- `GET /api/v1/seals/applications`（`business:seal:list`）→ `Result<PageResult<SealApplicationSummary>>`：`page/size/status/sealType/keyword`，按 `id` 倒序，数据权限过滤
- `GET /api/v1/seals/applications/{id}`（`business:seal:list`）→ `Result<SealApplicationDetail>`：不可见/不存在 `404/40400`
- 错误：`400/40000` 领域校验（金额/日期/类型/份数/审批人不足或本人冲突/幂等键格式）、`400/40001` 参数校验、`401/40100`、`403/40300`、`404/40400`、`409/40900`（幂等键并发冲突、流程未产生审批任务）；OpenAPI `v0.13.0`；Flyway V8。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
# 启动 MySQL/Redis/MinIO（deploy/.env 提供 MYSQL_*、REDIS_*、MINIO_*，OA_RUN_MYSQL_IT=true）后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=PurchaseSealApplicationHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*HttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 清理：docker compose --env-file .env down
```

### 验证结果摘要

- 后端单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，**219/219 PASS**（新增 `PurchaseAmountCalculatorTest` 6、`PurchaseApplicationServiceTest` 12、`SealApplicationServiceTest` 9、`FlowableMultiInstanceConfigTest` 2，并补充 LIST 变量相关断言；既有测试全部回归）
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + MinIO）：`PurchaseSealApplicationHttpIT` **6/6 PASS**；`*HttpIT`（10 个测试类）**57/57 PASS**；全量 `*IT`（12 个测试类）**71/71 PASS**（含 `DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；Flyway 自动应用 V8，三表/唯一键/CASCADE 外键/CHECK 与 `LIST` 约束契约通过
- 清理：采购/用印三表、13000 段临时 RBAC、三张工作流追踪表、Flowable 运行/历史表（`PO-%`/`SL-%`）、`OA-PS-IT-` 部署、日志表均为 0 行；Redis `oa:*` 0 个；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均空闲，命名卷保留

### 已知风险/待确认

- Flowable 8 默认并行多实例异步离开在连续会签场景存在乐观锁并发冲突，已通过 `FlowableMultiInstanceConfig` 全局关闭 `parallelMultiInstanceAsyncLeave` 解决；若未来引入高吞吐并行多实例或调整该配置，必须重跑会签顺序用例与 `FlowableMultiInstanceConfigTest`
- `archive_no` 在提交时预留但 `archived_at` 本任务为空；审批结果回调监听器、状态自动更新与归档动作仍属 Task5.5，当前审批通过后单据保持 `RUNNING`
- 财务会签依赖启用角色 `FINANCE` 下至少 2 名有效用户且不含申请人；上限默认 20 人（按用户 ID 升序截断），超限不会报错但多余财务人员不参与会签，生产需按组织规模调整配置
- 审批人与申请人冲突（部门负责人/总经理）直接 `400` 拒绝；如企业存在“本人就是部门负责人”场景，需在组织配置中调整部门负责人或后续任务扩展自动上溯规则
- 采购明细单行上限 `1000000.00`、整单上限 `9999999.99`，表级 CHECK 与服务层一致；调整阈值/人数配置需同步 `application.yml` 与测试断言；前端页面留待后续任务

---

## Task5.3 执行记录（2026-12-24 17:01）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V7__init_expense_application.sql`（新建）：`biz_expense_apply` 报销主表、`biz_expense_item` 明细子表、`biz_expense_invoice` 发票元数据表（3 唯一键、2 个 `ON DELETE CASCADE` 外键、9 个 CHECK）
- `backend/oa-boot/src/main/resources/processes/expenseFlow.bpmn20.xml`（新建）：报销审批 BPMN 模板（`expenseFlow`：部门负责人审批 → 排他网关 `${needFinance}` → 财务会签/默认结束）
- `backend/pom.xml`、`backend/oa-boot/pom.xml`（修改）：新增 `io.minio:minio:9.0.4`、`com.squareup.okhttp3:okhttp-jvm:5.5.1`（dependencyManagement 与 `oa-boot` 显式依赖）
- `backend/oa-business/src/main/java/com/oa/business/expense/config/ExpenseProperties.java`、`ExpenseConfiguration.java`（新建）：`oa.expense.*` 配置绑定与校验
- `backend/oa-business/src/main/java/com/oa/business/expense/service/ExpenseConstants.java`、`ExpenseAmountCalculator.java`、`ExpenseInvoiceService.java`、`ExpenseApplicationService.java`（新建）：报销常量、金额规范化/汇总纯函数、发票服务、报销业务编排
- `backend/oa-business/src/main/java/com/oa/business/expense/spi/ExpenseEmployeeProfile.java`、`ExpenseEmployeeDirectory.java`、`ExpenseInvoiceStorage.java`（新建）：组织目录与对象存储 SPI
- `backend/oa-business/src/main/java/com/oa/business/expense/dto/`：`ExpenseItemCommand.java`、`ExpenseApplyCommand.java`、`ExpenseInvoiceUploadCommand.java`、`ExpenseItemView.java`、`ExpenseInvoiceView.java`、`ExpenseInvoiceDownload.java`、`ExpenseApplicationSummary.java`、`ExpenseApplicationDetail.java`、`ExpenseSubmitResult.java`（新建）
- `backend/oa-business/src/main/java/com/oa/business/expense/entity/ExpenseApplication.java`、`ExpenseItem.java`、`ExpenseInvoice.java`、`mapper/ExpenseApplicationMapper.java`、`ExpenseItemMapper.java`、`ExpenseInvoiceMapper.java`（新建）与 `backend/oa-business/src/main/resources/mapper/expense/ExpenseApplicationMapper.xml`（新建）：三表实体、`@DataPermission` 分页/详情、原子绑定/条件删、待提交计数
- `backend/oa-boot/src/main/java/com/oa/boot/storage/MinioProperties.java`、`MinioConfiguration.java`（新建）与 `backend/oa-boot/src/main/java/com/oa/boot/expense/MinioExpenseInvoiceStorage.java`、`SystemExpenseEmployeeDirectory.java`（新建）：MinIO 配置/惰性客户端适配与系统组织目录实现（部门负责人、`FINANCE` 首个启用用户）
- `backend/oa-boot/src/main/java/com/oa/boot/dto/expense/ExpenseItemRequest.java`、`CreateExpenseApplicationRequest.java`、`controller/ExpenseApplicationController.java`（新建）：`/api/v1/expenses/**` 6 个操作（5 路径）、Bean Validation（`List<@NotNull @Valid ExpenseItemRequest>` 避免 HV000271 警告）、按钮权限与操作日志
- `backend/oa-common/src/main/java/com/oa/common/exception/GlobalExceptionHandler.java`（修改）：新增 multipart 三类异常 → `400/40000`
- `backend/oa-boot/src/main/resources/application.yml`（修改）：`spring.servlet.multipart` 12MB/16MB、`oa.storage.minio.*`、`oa.expense.*`
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.11.0` → `v0.12.0`
- `backend/oa-boot/src/test/java/com/oa/business/expense/service/ExpenseAmountCalculatorTest.java`（新建，6 项）、`ExpenseInvoiceServiceTest.java`（新建，10 项）、`ExpenseApplicationServiceTest.java`（新建，11 项）
- `backend/oa-boot/src/test/java/com/oa/boot/it/ExpenseApplicationHttpIT.java`（新建，6 项，12000 段临时 RBAC、部署前缀 `OA-EX-IT-`、MinIO 测试桶 `oa-it-test`）
- `backend/oa-boot/src/test/java/com/oa/boot/it/LeaveApplicationHttpIT.java`、`FormDefinitionHttpIT.java`、`WorkflowDefinitionHttpIT.java`、`WorkflowExecutionHttpIT.java`、`WorkflowQueryHttpIT.java`、`WorkflowDiagramHttpIT.java`、`WorkflowTrackingHttpIT.java`（修改）：OpenAPI 断言同步 `v0.12.0`
- `docs/EXPENSE.md`（新建）；`docs/API.md`（新增 §4.21、§7.13，标题/配置/代码索引与 OpenAPI 版本同步）、`docs/ER.md`（新增 §3.17–§3.19、V7 基线与验证）、`docs/PROGRESS.md`（修改）

### 关键设计决策

- **主子表与发票分离**：`biz_expense_apply` 保存单号（`EX-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey`）、申请人/部门快照、汇总金额、状态与打款状态；`biz_expense_item` 按顺序存明细（`ON DELETE CASCADE`）；`biz_expense_invoice` 仅存 MinIO 对象元数据，上传时 `apply_id=NULL`，提交时原子绑定。
- **金额规则**：服务端按明细规范化两位小数并求和（`setScale(2, UNNECESSARY)`，超过两位小数直接拒绝，不静默舍入）；单条 ≤`1000000.00`、整单 ≤`9999999.99`、>0；请求体不接收客户端总金额。
- **发票校验与存储**：扩展名仅 `pdf/jpg/jpeg/png` 且魔数必须匹配（PDF `%PDF-`、PNG 8 字节签名、JPEG `FF D8 FF`），忽略客户端 `Content-Type`；默认单张 10MB、未绑定上限 50 张、单次关联默认 20 张；对象键随机 `expense-invoices/yyyy/MM/<32位小写hex>.<ext>`，`sha256` 小写；MinIO SDK `9.0.4` + 显式 `okhttp-jvm:5.5.1`；客户端惰性创建并首次确保桶存在；未配置凭据/不可用统一 `500/50000`。
- **提交顺序与幂等**：主表 → 明细 → 原子绑定发票（`UPDATE ... WHERE uploaded_by=? AND apply_id IS NULL AND id IN (...)`，影响行数不符 409）→ 同事务启动 `expenseFlow` → 回写实例 ID；任一步失败整体回滚且发票可复用；同幂等键重放返回首次结果（`idempotentReplay=true`，不比较请求体差异）；失败不占用幂等键；并发同键唯一键兜底 `409/40900`。
- **审批人解析与流程变量**：部门负责人取 `sys_dept.leader_user_id`；`totalAmount > oa.expense.finance-threshold-amount`（默认 `5000.00`）时需要财务，取启用角色 `FINANCE` 下 ID 最小启用用户；均须启用且非申请人本人。网关条件改为 `${needFinance}` 由服务端按阈值计算布尔变量，避免 BPMN 写死阈值与配置漂移；变量 `amount/title/itemCount/deptApprover`，需财务时加 `financeApprover`。
- **权限/数据权限/审计**：`business:expense:list`（分页/详情/发票下载，只读不写日志）、`business:expense:create`（提交/上传/删除，`@OperationLog` 模块 `报销管理`）；列表/详情 `@DataPermission(table="biz_expense_apply")`；已绑定发票下载按所属报销申请数据权限校验；未绑定发票仅上传人可见/可删；不可见统一 404；无种子数据。
- **任务边界**：`financeApprove` 当前为单人财务节点（非多实例会签）；审批回调监听器（自动更新 `status`/`payment_status`）属于 Task5.5，本任务未实现；打款动作留后续任务；前端未改。

### 对外接口

- `POST /api/v1/expenses/applications`（`business:expense:create`，可选 `Idempotency-Key`）→ `Result<ExpenseSubmitResult>`：提交报销申请（主子表 + 发票原子绑定 + 流程启动）
- `GET /api/v1/expenses/applications`（`business:expense:list`）→ `Result<PageResult<ExpenseApplicationSummary>>`：`page/size/status/paymentStatus/keyword`，按 `id` 倒序，数据权限过滤
- `GET /api/v1/expenses/applications/{id}`（`business:expense:list`）→ `Result<ExpenseApplicationDetail>`：含 `items`/`invoices`，不可见/不存在 `404/40400`
- `POST /api/v1/expenses/invoices`（`business:expense:create`，`multipart/form-data` 字段 `file`）→ `Result<ExpenseInvoiceView>`：上传发票（默认 10MB，未绑定上限 50 张）
- `DELETE /api/v1/expenses/invoices/{id}`（`business:expense:create`）→ `Result<Void>`：删除未绑定本人发票，已绑定 `409/40900`
- `GET /api/v1/expenses/invoices/{id}/download`（`business:expense:list`）→ 文件二进制流（`Content-Type` 服务端识别、`Content-Disposition: attachment`、`Cache-Control: no-store`）
- 错误：`400/40000` 领域校验（金额/日期/类别/审批人/发票文件/幂等键格式）、`400/40001` 参数校验、`401/40100`、`403/40300`、`404/40400`、`409/40900`、`500/50000`（MinIO 未配置/不可用）；OpenAPI `v0.12.0`；Flyway V7。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
# 启动 MySQL/Redis/MinIO（deploy/.env 提供 MYSQL_*、REDIS_*、MINIO_*，OA_RUN_MYSQL_IT=true）后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=ExpenseAmountCalculatorTest,ExpenseInvoiceServiceTest,ExpenseApplicationServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=ExpenseApplicationHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 清理：docker compose --env-file .env down
```

### 验证结果摘要

- 后端单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，**190/190 PASS**（新增 `ExpenseAmountCalculatorTest` 6/6、`ExpenseInvoiceServiceTest` 10/10、`ExpenseApplicationServiceTest` 11/11，既有 163 项全部回归）
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + MinIO）：`ExpenseApplicationHttpIT` **6/6 PASS**；全量 `*IT`（11 个测试类）**65/65 PASS**（新增 6 + 既有 10 类 59）；Flyway 自动应用 V7，三表/唯一键/CASCADE 外键/CHECK 契约通过
- 清理：三张报销表、12000 段临时 RBAC、三张工作流追踪表、Flowable 运行/历史表（`EX-%`）、`OA-EX-IT-` 部署、日志表均为 0 行；Redis `oa:*` 0 个；MinIO `expense-invoices/` 对象 0 个（桶保留）；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均空闲，命名卷保留

### 已知风险/待确认

- okhttp 5.5.1 在 Maven 下必须显式引入 `com.squareup.okhttp3:okhttp-jvm:5.5.1`，升级 okhttp/minio 时需复查依赖树与 `MinioClient` 兼容性
- 应用启动不探测 MinIO，凭据缺失或服务不可用时到实际发票操作才返回 `500/50000`；生产需配置独立最小权限凭据并补充对象孤儿巡检
- 发票仅做扩展名+魔数校验，不做病毒扫描/OCR 验真；`financeApprove` 当前为单人节点，非多实例会签；审批回调、状态自动更新与打款动作不在本任务范围（留 Task5.5/后续）
- `biz_expense_item.amount` 表级 CHECK 上限为 `9999999.99`，服务层单条上限为 `1000000.00`；如需调整单条业务上限需同步改服务校验与测试
- `ExpenseApplicationService` 中“申请人即财务审批人”校验须用 `financeApprover.equals(operatorId)`（`Long` 不能用 `==` 比较值），回归测试已覆盖

---

## Task5.2 执行记录（2026-12-24 16:33）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V6__init_leave_application.sql`（新建）：`leave_balance` 年假余额表、`biz_leave_apply` 请假申请主表、`biz_leave_apply_detail` 明细表（唯一键、外键 `ON DELETE CASCADE`、CHECK 约束）
- `backend/oa-boot/src/main/resources/processes/leaveFlow.bpmn20.xml`（新建）：请假审批 BPMN 模板（`leaveFlow`：部门负责人审批，`days > 3` 经排他网关流转总经理审批，默认分支结束）
- `backend/oa-business/src/main/java/com/oa/business/leave/config/LeaveProperties.java`、`LeaveConfiguration.java`（新建）：`oa.leave.*` 配置绑定与合法性校验
- `backend/oa-business/src/main/java/com/oa/business/leave/service/LeaveConstants.java`、`LeaveDateCalculator.java`、`LeaveApplicationService.java`（新建）：请假常量、纯函数工作日/时段展开与销假天数计算、请假业务编排（主子表、年假冻结/恢复、幂等、流程启动、销假、余额查询）
- `backend/oa-business/src/main/java/com/oa/business/leave/spi/LeaveEmployeeDirectory.java`、`LeaveEmployeeProfile.java`（新建）与 `backend/oa-boot/src/main/java/com/oa/boot/leave/SystemLeaveEmployeeDirectory.java`（新建）：组织目录 SPI 与 `sys_user`/`sys_dept`/`sys_role` 适配（启用员工/部门、部门负责人、启用角色 `GM` 首个启用用户）
- `backend/oa-business/src/main/java/com/oa/business/leave/dto/`：`LeaveApplyCommand.java`、`LeaveCancelCommand.java`、`LeaveDetailItem.java`、`LeaveApplicationSummary.java`、`LeaveApplicationDetail.java`、`LeaveBalanceView.java`、`LeaveSubmitResult.java`（新建）
- `backend/oa-business/src/main/java/com/oa/business/leave/entity/LeaveApplication.java`、`LeaveApplyDetail.java`、`LeaveBalance.java`（新建）
- `backend/oa-business/src/main/java/com/oa/business/leave/mapper/LeaveApplicationMapper.java`、`LeaveApplyDetailMapper.java`、`LeaveBalanceMapper.java`（新建）与 `backend/oa-business/src/main/resources/mapper/leave/LeaveApplicationMapper.xml`（新建）：`@DataPermission` 分页/详情、原子销假 SQL、余额原子冻结/恢复
- `backend/oa-boot/src/main/java/com/oa/boot/dto/leave/CreateLeaveApplicationRequest.java`、`CancelLeaveApplicationRequest.java` 与 `controller/LeaveApplicationController.java`（新建）：`/api/v1/leave/**` 5 个接口、Bean Validation、按钮权限与操作日志
- `backend/oa-system/src/main/java/com/oa/system/mapper/SysRoleMapper.java`（修改）：新增 `selectFirstActiveUserIdByRoleCode`（启用角色下按用户 ID 升序首个启用用户）
- `backend/oa-boot/src/main/resources/application.yml`（修改）：新增 `oa.leave.*` 配置块
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.10.0` → `v0.11.0`
- `backend/oa-boot/src/test/java/com/oa/business/leave/service/LeaveDateCalculatorTest.java`（新建，7 项）、`LeaveApplicationServiceTest.java`（新建，14 项）
- `backend/oa-boot/src/test/java/com/oa/boot/it/LeaveApplicationHttpIT.java`（新建，5 项，11000 段临时 RBAC、部署前缀 `OA-LV-IT-`）
- `backend/oa-boot/src/test/java/com/oa/boot/it/FormDefinitionHttpIT.java`、`WorkflowDefinitionHttpIT.java`、`WorkflowExecutionHttpIT.java`、`WorkflowQueryHttpIT.java`、`WorkflowDiagramHttpIT.java`、`WorkflowTrackingHttpIT.java`（修改）：OpenAPI 断言同步 `v0.11.0`
- `docs/LEAVE.md`（新建）；`docs/API.md`（新增 §4.20、§7.12，代码索引与 OpenAPI 版本同步）、`docs/ER.md`（新增 §3.14–§3.16、V6 基线与验证）、`docs/PROGRESS.md`（修改）

### 关键设计决策

- **主子表**：主表 `biz_leave_apply` 保存业务单号 `apply_no`（同时作为 `businessKey`）、申请人/部门快照、`created_by`/`dept_id` 数据权限归属列、状态与销假字段；明细表 `biz_leave_apply_detail` 按工作日存 `FULL=1.0`/`AM=0.5`/`PM=0.5`，唯一 `(apply_id, leave_date, period)`、外键 `ON DELETE CASCADE`。
- **年度余额**：`leave_balance` 按 `(user_id, balance_year)` 唯一；提交年假原子条件冻结 `frozen_days`（可用不足返回 `400/40000`），首次按默认额度 5.0 天惰性初始化；余额查询未初始化返回 `initialized=false` 不落库；销假恢复 `used_days`；DB CHECK 保证非负且 `used + frozen <= total`。
- **工作日与时段**：默认周一至周五为工作日（未接法定节假日/调休），多日首尾按 `startPeriod`/`endPeriod` 截取；倒置日期、同一天 `PM→AM`、跨自然年、无工作日、跨度 > 92 自然日、总天数 > 60 均 `400/40000`；默认开始 `AM`、结束 `PM`。
- **流程启动**：默认 `leaveFlow`/`leaveForm`/`leave`，模板 `processes/leaveFlow.bpmn20.xml` 不自动部署；部门负责人取 `sys_dept.leader_user_id`，`days > 3` 时总经理取启用角色 `GM` 下 ID 最小启用用户，须启用且非申请人本人；流程启动与请假单/明细/余额同事务，失败整体回滚；流程立即结束返回 `409/40900`。
- **幂等提交**：可选 `Idempotency-Key` 匹配 `^[A-Za-z0-9._:-]{1,64}$`，`(created_by, request_id)` 唯一；同键重放返回首次结果（`idempotentReplay=true`，不比较请求体差异）；失败请求不占用幂等键；并发同键返回 `409/40900`，主表插入先于余额冻结。
- **销假**：仅申请人本人且 `APPROVED` 可办理；实际结束边界含该时段，取消天数 = 总天数 - 已使用天数（可拆分 `FULL` 明细）；原子 `closeApproved` 置 `CLOSED` 并写实际结束信息/取消天数/原因/时间/办理人，年假同步恢复 `used_days`，原明细不变；其余状态 409、非本人 403、无可销天数/越界 400。
- **权限/数据权限/审计**：`business:leave:list`（分页/详情/余额）、`business:leave:create`（提交）、`business:leave:cancel`（销假）；`LeaveApplicationMapper.selectScopedPage/selectScopedById` 标注 `@DataPermission(table="biz_leave_apply")`，不可见详情/销假按 404；提交/销假 `@OperationLog`（模块 `请假管理`），读接口不写日志；无种子数据。
- **任务边界**：审批回调监听器（状态自动更新与冻结结算）留 Task5.5；前端发起页留 Task6.4；本任务未改前端。

### 对外接口

- `POST /api/v1/leave/applications`（`business:leave:create`，可选 `Idempotency-Key`）→ `Result<LeaveSubmitResult>`：提交请假申请（主子表 + 年假冻结 + 流程启动）
- `GET /api/v1/leave/applications`（`business:leave:list`）→ `Result<PageResult<LeaveApplicationSummary>>`：`page/size/status/leaveType/keyword`，按 `id` 倒序，数据权限过滤
- `GET /api/v1/leave/applications/{id}`（`business:leave:list`）→ `Result<LeaveApplicationDetail>`：数据权限范围内详情（含工作日明细），不可见/不存在 `404/40400`
- `POST /api/v1/leave/applications/{id}/cancel`（`business:leave:cancel`）→ `Result<LeaveApplicationDetail>`：办理销假
- `GET /api/v1/leave/balances/me`（`business:leave:list`）→ `Result<LeaveBalanceView>`：`year` 默认当前年，未初始化返回默认额度与 `initialized=false`
- 错误：`400/40000` 领域校验（日期/时段/类型/状态/余额不足/审批人缺失/销假边界/幂等键格式）、`400/40001` 参数校验、`401/40100`、`403/40300`、`404/40400`、`409/40900`；OpenAPI `v0.11.0`；Flyway V6。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 Docker MySQL/Redis 并加载 deploy/.env 与 OA_RUN_MYSQL_IT=true 后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=LeaveDateCalculatorTest,LeaveApplicationServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=LeaveApplicationHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 清理：docker compose down
```

### 验证结果摘要

- 后端单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**168/168 PASS**（`oa-common` 5 + `oa-boot` 163，含新增 `LeaveDateCalculatorTest` 7/7、`LeaveApplicationServiceTest` 14/14，原有 147 项全部回归），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
- 真实环境集成测试：`LeaveApplicationHttpIT` **5/5 PASS**；全量 `*IT` **59/59 PASS**（10 个测试类：新增 5 + 既有 9 类 54）；Flyway 自动应用 V6，三表/唯一键/外键 CASCADE/CHECK 契约通过
- 清理：MySQL `biz_leave_apply`/`biz_leave_apply_detail`/`leave_balance`、三张工作流追踪表、Flowable 运行/历史表、11000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:*` 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听，命名卷保留

### 已知风险/待确认

- 已按规则完成 Task5.2 并停止，不提前执行 Task5.3；等待用户回复“批准继续 Task5.3”。
- 审批回调监听器（Task5.5）未实现：当前审批通过/驳回/撤回不会自动更新 `biz_leave_apply.status` 或结算/释放年假余额，销假验证通过 SQL 模拟 `APPROVED + frozen→used`；Task5.5 必须补齐监听器并覆盖全部终态与幂等。
- 详细规则、错误消息与边界见 `docs/LEAVE.md` 与顶部“已知风险”。

---

## Task5.1 执行记录（2026-12-24 16:06）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V5__init_form_definition.sql`（新建）：`wf_form_definition`（JSON 列 `schema_json`、唯一键 `(form_key, version)`、状态索引、CHECK 约束、无外键）
- `backend/oa-business/src/main/java/com/oa/business/form/entity/FormDefinition.java`、`mapper/FormDefinitionMapper.java`、`service/FormConstants.java`、`dto/FormDefinitionSummary.java`、`dto/FormDefinitionDetail.java`（新建）
- `backend/oa-business/src/main/java/com/oa/business/form/service/FormSchemaValidator.java`、`FormDefinitionService.java`（新建）：schema 严格校验/规范化；草稿版本递增、分页、详情、已发布查询、发布归档/幂等/回滚
- `backend/oa-boot/src/main/java/com/oa/boot/dto/form/CreateFormDefinitionRequest.java`、`controller/FormDefinitionController.java`（新建）：`/api/v1/forms/definitions` 5 个接口、`business:form:list/create/publish` 权限与操作日志
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.9.0` → `v0.10.0`
- `backend/oa-boot/src/test/java/com/oa/business/form/service/FormSchemaValidatorTest.java`（11 项）、`FormDefinitionServiceTest.java`（8 项）（新建）
- `backend/oa-boot/src/test/java/com/oa/boot/it/FormDefinitionHttpIT.java`（新建，4 项，10000 段临时 RBAC）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java`、`WorkflowExecutionHttpIT.java`、`WorkflowDiagramHttpIT.java`、`WorkflowQueryHttpIT.java`、`WorkflowTrackingHttpIT.java`（修改）：OpenAPI 断言同步 `v0.10.0`
- 前端 `src/components/dynamic-form/{types,schema,visibility,validation,values,samples,index}.ts`、`DynamicFormRenderer.vue`、`__tests__/dynamic-form.spec.ts`（10 项）、`__tests__/DynamicFormRenderer.spec.ts`（4 项）（新建）
- 前端 `src/api/forms.ts`、`src/views/DynamicFormLabView.vue`（新建）；`src/api/index.ts`、`src/router/menuRegistry.ts`、`package.json`、`pnpm-lock.yaml`（修改：导出表单 API、登记 `applications/index` 与 `forms/index`、新增 `test` 脚本及 Vitest/@vue/test-utils/happy-dom devDependencies）
- `docs/DYNAMIC_FORM.md`（新建）；`docs/API.md`（新增 §4.19、§7.11，代码索引与 OpenAPI 版本同步）、`docs/ER.md`（新增 §3.13、V5 基线与验证）、`docs/PROGRESS.md`（修改）

### 关键设计决策

- **表与版本模型**：采用总纲表名 `wf_form_definition`，Flyway V5 独立迁移不改 V1–V4；每次创建产生不可变 `DRAFT` 新版本（`form_key` 内版本号递增，上限 9999）；发布时同 key 原 `PUBLISHED` 归档为 `ARCHIVED`、目标置 `PUBLISHED` 并记 `published_at`；重复发布幂等、已归档版本可重新发布回滚；并发创建冲突由唯一键兜底 `409/40900`。
- **Schema 严格校验与规范化**：根/字段未知属性白名单拒绝、固定属性顺序输出、补齐默认值；支持 9 种字段、选项类型/重复判定、按类型 `validation`/`defaultValue` 约束、单层条件组（最多 8 条）与 11 个操作符、目标类型兼容性、依赖环检测、整体 ≤65536 字节；不执行脚本/表达式或任意 HTML。
- **权限与审计**：表单定义为全局资源不做数据权限；读接口 `business:form:list` 不写日志；创建 `business:form:create`、发布 `business:form:publish` 标注 `@OperationLog`（模块 `动态表单`）；权限种子留待 Task10.2。
- **前端引擎**：`schema.ts` 与后端规则对齐；条件可见性、运行时校验、默认值/外部值合并与数值 payload 转换独立成模块；隐藏字段保留内存但不校验、不进入 payload；`DynamicFormRenderer` 暴露 `validate/reset/getValues/setValues`，支持 9 种控件与双列 `span`；仅消费声明式 JSON。
- **实验室页**：内置“员工请假申请/设备报修申请”示例，支持 JSON 编辑严格校验实时渲染、payload 预览与后端 API 面板（按权限控制加载已发布/保存草稿/发布）；`menuRegistry.ts` 以 `applications/index` 接入并登记别名 `forms/index`。

### 对外接口

- `POST /api/v1/forms/definitions`（`business:form:create`）→ `Result<FormDefinitionDetail>`：创建草稿版本
- `GET /api/v1/forms/definitions`（`business:form:list`）→ `Result<PageResult<FormDefinitionSummary>>`：`page/size/formKey/formName/status`，`formKey` 升序、`version` 倒序
- `GET /api/v1/forms/definitions/{id}`、`GET /api/v1/forms/definitions/published/{formKey}`（`business:form:list`）→ `Result<FormDefinitionDetail>`
- `POST /api/v1/forms/definitions/{id}/publish`（`business:form:publish`）→ `Result<FormDefinitionDetail>`：发布/回滚归档版本
- 错误：`400/40000 表单定义不合法：...`、`400/40000 表单状态只支持 DRAFT/PUBLISHED/ARCHIVED`、`400/40001` 参数校验、`401/40100`、`403/40300`、`404/40400`、`409/40900`；OpenAPI `v0.10.0`；Flyway V5。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 Docker MySQL/Redis 并加载 deploy/.env 与 OA_RUN_MYSQL_IT=true 后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=FormDefinitionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
cd D:\Project\Java\OA\frontend
pnpm test
pnpm type-check
pnpm build
# 清理：docker compose down
```

### 验证结果摘要

- 后端单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**147/147 PASS**（`oa-common` 5 + `oa-boot` 142，含新增 `FormSchemaValidatorTest` 11/11、`FormDefinitionServiceTest` 8/8），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
- 真实环境集成测试：`FormDefinitionHttpIT` **4/4 PASS**；全量 `*IT` **54/54 PASS**（9 个测试类：`FormDefinitionHttpIT` 4 + 既有 8 类 50）；Flyway 自动应用 V5，`schema_json` 为 MySQL JSON 列、唯一索引与 CHECK 生效
- 前端：`pnpm test` **14/14 PASS**（`dynamic-form.spec.ts` 10 + `DynamicFormRenderer.spec.ts` 4）；`pnpm type-check` 通过；`pnpm build` 通过（`DynamicFormLabView` 懒加载分包 JS 44.10 kB / gzip 14.39 kB，CSS 16.06 kB / gzip 2.78 kB）
- 清理：MySQL `wf_form_definition`、10000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:*` 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听，命名卷保留

### 已知风险/待确认

- 已按规则完成 Task5.1 并停止，不提前执行 Task5.2；等待用户回复“批准继续 Task5.2”。
- 双端 schema 规则须同步维护、表单不可变版本/回滚/无删除、全局资源权限边界、动态表单实验室菜单种子留待 Task10.2 等详见 `docs/DYNAMIC_FORM.md` §7 与顶部“已知风险”。

---

## Task4.6 执行记录（2026-12-24 15:18）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/dto/WorkflowDiagram.java`、`DiagramNode.java`、`DiagramEdge.java`、`WorkflowTransitions.java`、`TransitionRecord.java`（新建）：流程图摘要/节点/连线与流转记录摘要/时间线 DTO
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowDiagramService.java`（新建）：流程图节点/连线状态推导、流转时间线解析、节点名称与驳回目标节点模型解析、模型不可用降级与参数/404 校验
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowTrackingService.java`（修改）：新增 `listApprovalRecords(processInstanceId)` 按 `occurred_at ASC, id ASC` 读取全部审批记录
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowQueryController.java`（修改）：注入 `WorkflowDiagramService`，新增 `GET /api/v1/workflow/instances/{processInstanceId}/diagram` 与 `/transitions`（`workflow:instance:diagram`，只读不加 `@OperationLog`）
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.8.0` → `v0.9.0`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowDiagramServiceTest.java`（新建）：6 个单元测试
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDiagramHttpIT.java`（新建）：3 个真实 MySQL/Redis HTTP 集成测试（9900 段临时 RBAC 20 个菜单节点含 `workflow:instance:diagram`、部署前缀 `OA-WD-IT-`、BPMN `oaWfItDiagramFlow` 条件分支 + 默认分支）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java`、`WorkflowExecutionHttpIT.java`、`WorkflowQueryHttpIT.java`、`WorkflowTrackingHttpIT.java`（修改）：OpenAPI 版本断言同步 `v0.9.0`
- `docs/API.md`、`docs/FLOWABLE.md`、`docs/PROGRESS.md`（修改）：新增 §4.18 接口契约、§13 实现说明、验证与执行记录（无新增表，`docs/ER.md` 无需修订）

### 关键设计决策

- **不改数据库结构**：直接复用 Flowable 历史活动/任务/执行实例与 Task4.5 的 `biz_approval_record`；无 Flyway V5，种子权限留待 Task10.2。
- **节点状态推导**：运行期活动任务 `taskDefinitionKey` + 未结束执行 `activityId` 合并为 `ACTIVE`；历史活动排序 `startTime → transactionOrder → ID`；最新访问正常结束（`endTime` 非空且无 `deleteReason`）为 `COMPLETED`，否则 `TERMINATED`；访问次数用于驳回回退累加，耗时按已完成访问累加。
- **连线状态推导**：历史 `sequenceFlow` 活动优先；缺省按相邻节点历史活动反推，直接顺序流优先，缺网关记录时 BFS 最短路径；默认分支与条件表达式读取网关/顺序流模型属性；无 BPMN 连线的驳回回退不虚构边。
- **流转时间线**：`biz_approval_record` 全动作按时间/ID 升序；`START` 用主流程开始事件补节点 ID 与名称；节点名/驳回目标节点名优先 BPMN 模型，模型缺失时流转记录接口降级任务名快照不阻断。
- **权限与只读**：两接口共用 `workflow:instance:diagram`，仅权限控制不限制发起人/参与人，只读不写操作日志；流程图接口模型缺失返回 `404/40400`。

### 对外接口

- `GET /api/v1/workflow/instances/{processInstanceId}/diagram` → `Result<WorkflowDiagram>`：流程摘要 + `nodes`（`nodeId/name/type/category/status/reached/visitCount/assigneeId/ownerId/activeTaskIds/firstStartedAt/lastStartedAt/lastEndedAt/durationInMillis/deleteReason`）+ `edges`（`edgeId/sourceRef/targetRef/name/conditionExpression/defaultFlow/status/traversedCount/lastTraversedAt`）
- `GET /api/v1/workflow/instances/{processInstanceId}/transitions` → `Result<WorkflowTransitions>`：流程摘要 + `records`（`sequence/recordId/action/resultStatus/taskId/nodeId/nodeName/operatorId/targetUserId/targetNode/targetNodeName/comment/commentId/occurredAt`）
- 错误：`400/40001`（ID 空白/超 128）、`401/40100`、`403/40300`、`404/40400 流程实例不存在: <pid>`；OpenAPI `v0.9.0`；无新增 Flyway 迁移。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B -pl oa-boot -am '-Dtest=WorkflowDiagramServiceTest' '-Dsurefire.failIfNoSpecifiedTests=false' test
.\mvnw.cmd -B clean package
# 启动 Docker MySQL/Redis 容器，加载 deploy/.env 与随机 OA_JWT_SECRET 后：
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowDiagramHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
docker compose down
```

### 验证结果摘要

- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**128/128 PASS**（`oa-common` 5 + `oa-boot` 123，含新增 `WorkflowDiagramServiceTest` 6/6），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
- 真实环境集成测试：`WorkflowDiagramHttpIT` **3/3 PASS**；全量 `*IT` **50/50 PASS**（`WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 保持 V1–V4
- `WorkflowDiagramHttpIT` 验证：初始节点/活动任务/连线；条件分支 `amount >= 1000` 到总经理并完成全流程图；金额 500 默认分支直达结束；驳回到 `deptApprove` 后访问次数 2、原总经理节点 `TERMINATED`、`targetNodeName` 解析；撤回 `WITHDRAWN` 与驳回终止 `REJECTED`；流转时间线动作/节点/操作人/文案/评论 ID 顺序；权限 401/403、404/400、旧流程空时间线、只读不写操作日志、OpenAPI `v0.9.0`
- 清理：Flowable 运行/历史/活动/评论表、三张追踪表、9900 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:auth:*`/`oa:wf:*` 无残留；容器停止且 3307/6379/8080 未监听

### 已知风险/待确认

- 已按规则完成 Task4.6 并停止，不提前执行 Task5.1；等待用户回复“批准继续 Task5.1”。
- 主流程顶层展示、历史缺省顺序流反推局限性、单实例全量历史查询、模型缺失降级口径、权限种子与前端 SVG 页面留待后续等详见 `docs/FLOWABLE.md` §13.4 与 `docs/API.md` §4.18。

---

## Task4.5 执行记录（2026-12-24 14:56）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V4__init_workflow_tracking.sql`（新建）：Flyway V4，创建 `wf_business_binding`、`wf_process_variable`、`biz_approval_record` 三表、唯一键、二级索引与 CHECK 约束
- `backend/oa-workflow/pom.xml`（修改）：新增 `mybatis-plus-spring-boot4-starter` 依赖（版本由父 pom 管理）
- `backend/oa-workflow/src/main/java/com/oa/workflow/entity/WorkflowBusinessBinding.java`、`WorkflowProcessVariable.java`、`BizApprovalRecord.java`（新建）：三张追踪表实体
- `backend/oa-workflow/src/main/java/com/oa/workflow/mapper/WorkflowBusinessBindingMapper.java`、`WorkflowProcessVariableMapper.java`、`BizApprovalRecordMapper.java`（新建）：MyBatis-Plus Mapper
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowTrackingService.java`（新建）：绑定/变量快照/审批记录落库、状态更新、绑定查询、变量编解码、已办记录 SQL 分页
- `backend/oa-workflow/src/main/java/com/oa/workflow/dto/BusinessBindingDetail.java`（新建）：业务绑定详情 DTO
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowConstants.java`（修改）：新增动作常量（`START/APPROVE/REJECT/WITHDRAW/TRANSFER/ADD_SIGN/DELEGATE/URGE/CC`）与流程状态常量（`RUNNING/COMPLETED/WITHDRAWN/REJECTED`）
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（修改）：注入 `WorkflowTrackingService`；启动写绑定/变量/`START`；同意/驳回/撤回/转办/加签/委派/催办/抄送写审批记录并更新绑定终态；启动支持可选 `businessType`；三参重载按既有绑定解析流程 key
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowQueryService.java`（修改）：`pageDoneTasks` 切换为 `biz_approval_record` SQL 分页 + 历史流程补全；新增 `getBusinessBinding`
- `backend/oa-boot/src/main/java/com/oa/boot/dto/workflow/StartProcessRequest.java`（修改）：新增可选 `businessType`（`@Size(max=64)`）
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowExecutionController.java`（修改）：启动调用六参 `startProcess`
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowQueryController.java`（修改）：新增 `GET /api/v1/workflow/business-bindings/{businessKey}`（`workflow:binding:query`，只读不写操作日志）
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.7.0` → `v0.8.0`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（修改）：注入 mock `WorkflowTrackingService`，新增绑定解析测试并校验各命令记录/状态更新（共 26 项）
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowTrackingServiceTest.java`（新建）：6 个单元测试
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowTrackingHttpIT.java`（新建）：4 个真实 MySQL/Redis HTTP 集成测试（9800 段临时 RBAC、`OA-WT-IT-` 部署前缀、`oaWfItTrackFlow`）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowExecutionHttpIT.java`、`WorkflowQueryHttpIT.java`、`WorkflowDefinitionHttpIT.java`、`FlowableIntegrationIT.java`（修改）：既有清理/残留断言加入三张追踪表、OpenAPI 断言同步 `v0.8.0`、Flyway 注释更新
- `docs/API.md`、`docs/FLOWABLE.md`、`docs/ER.md`、`docs/PROGRESS.md`（修改）：新增 §4.17 接口契约、§12 实现说明、§3.10–3.12 表结构、验证与执行记录

### 关键设计决策

- **表结构**：三张表由 Flyway V4 管理、InnoDB + utf8mb4_0900_ai_ci、无外键；`wf_business_binding` 每次启动一行（`process_instance_id` 唯一，同一 `businessKey` 重发起新增历史，默认取 `id` 最大），`wf_process_variable` 每实例每变量一行（`UNIQUE`），`biz_approval_record` 全动作追加（`(process_instance_id, occurred_at, id)` 时间线索引与 `(operator_id, action, occurred_at, id)` 已办索引）。
- **事务一致性**：所有追踪写入复用 `WorkflowService` 既有事务，与 Flowable 评论/任务推进同提交同回滚；幂等重放直接返回首次结果不重复写；`recordStart` 在启动后记录 `RUNNING` 或直接 `COMPLETED`（无用户任务）及 `finished_at`；`updateProcessStatus` 只在流程进入终态时调用。
- **变量编码**：`STRING` 原文（≤2000）；`BOOLEAN` `true/false`；`NUMBER` 有限值 + `BigDecimal` 去尾零规范文本（`6000.50`→`6000.5`、零→`0`），读取时整数还原 `Long`、小数还原 `BigDecimal`，保证类型往返准确；`null`/不支持类型/超长拒绝启动。
- **业务类型与三参重载**：`businessType` 可选，回退顺序显式值 → `formKey`（≤64）→ 流程定义 key；三参 `startProcess(businessKey, formKey, variables)` 先查同 `businessKey + formKey` 最新绑定的流程 key，无历史时回退 `formKey`。
- **已办切换**：`WorkflowQueryService.pageDoneTasks` 改由 `WorkflowTrackingService.pageDoneRecords` 对 `biz_approval_record` 执行 `selectPage`（`operator_id=当前用户 AND action IN ('APPROVE','REJECT')`，`occurred_at DESC, id DESC`），仅对当前页批量回查历史流程补全状态/名称/`formKey`/发起人，消除全量评论扫描。
- **接口与权限**：新增 `GET /api/v1/workflow/business-bindings/{businessKey}`（可选 `processInstanceId`），`@PreAuthorize("hasAuthority('workflow:binding:query')")`，只读不写 `sys_oper_log`，仅权限控制不限制本人；`WorkflowQueryController` 新端点返回 `Result<BusinessBindingDetail>`。

### 对外接口

- `POST /api/v1/workflow/instances`：请求体新增可选 `businessType`（≤64）；响应契约不变；同事务写绑定/变量快照/`START` 记录
- `GET /api/v1/workflow/business-bindings/{businessKey}`（`workflow:binding:query`）：可选查询参数 `processInstanceId`；返回 `BusinessBindingDetail`（绑定信息 + 按类型还原的 `variables`）；错误 `400/40001`、`401/40100`、`403/40300`、`404/40400` `业务绑定不存在: <businessKey>` 或 `业务绑定不存在: <businessKey> / <processInstanceId>`
- 既有 9 个执行接口与 5 个查询/抄送接口响应契约不变；`/tasks/done` 数据源切换为审批记录表、语义保持一致；OpenAPI `v0.8.0`；Flyway `V4`。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 Docker Desktop 与 MySQL/Redis 容器，加载 deploy/.env 并随机生成 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowTrackingHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 核对 wf_*/biz_*/ACT_*/sys_*/Redis oa:wf:* 清理并停止容器
```

### 验证结果摘要

- 单元测试：**117/117 PASS**（`oa-common` 5；`oa-boot` 112 = 原 105 + `WorkflowTrackingServiceTest` 6 + `WorkflowServiceTest` 新增 1；`WorkflowServiceTest` 26/26、`WorkflowTrackingServiceTest` 6/6）
- 打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS（单元测试 117/117 PASS），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
- 真实环境集成测试：**47/47 PASS**（`WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 自动应用 V4
- `WorkflowTrackingHttpIT` 验证：启动绑定字段（`businessType=leave`/`formKey`/状态/发起人快照）、12 行变量快照类型与值、`START` 记录；未传 `businessType/formKey` 回退流程 key、超长 `400/40001` 不落库；普通同意至终审（`APPROVED`→`COMPLETED`、绑定 `COMPLETED`、`finished_at`、幂等重放不重复）；驳回终止（默认“驳回”、绑定 `REJECTED`）；转办→加签→加签人 `SIGN_PENDING`→办理人 `APPROVED`→催办→抄送 3 行（重复不新增、部分新增 1 行）→撤回 `WITHDRAWN` 的逐行动作/结果/操作人/目标/任务名/文案/评论 ID；委派 `DELEGATE_RESOLVED`→`APPROVED`→驳回回退 `REJECTED_TO_NODE`（绑定仍 `RUNNING`）；越权失败不写记录；已办由审批记录 SQL 分页驱动、排除非审批动作、总数与 SQL 一致、流程结束后状态更新、`commentId` 命中 `ACT_HI_COMMENT`；同一 `businessKey` 两次发起默认最新与按实例查历史（2 绑定/16 变量）；404/400/401/403、只读不写操作日志、OpenAPI `v0.8.0` 新路径
- 清理：三张追踪表、Flowable 运行/历史/评论/变量/身份链接表、9700/9800 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；验证后已停止 `mysql`/`redis` 容器

### 已知风险/待确认

- 已按规则完成 Task4.5 并停止，不提前执行 Task4.6；等待用户回复“批准继续 Task4.6”。
- 三张追踪表无外键与归档清理策略、变量快照仅启动时点、绕过 `WorkflowService` 直接操作 Flowable 不更新绑定状态、Task4.5 前历史评论不回填已办、`workflow:binding:query` 种子与前端追踪页面留待后续、OpenAPI `v0.8.0` 断言同步等详见 `docs/FLOWABLE.md` §12、`docs/API.md` §4.17、`docs/ER.md` §3.10–3.12 及本文件“已知风险”Task4.5 条目。

---

## Task4.4 执行记录（2026-12-24 14:05）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowQueryService.java`（新建）：运行期查询服务，实现我的待办（原生 SQL + 分页/过滤）、我的已办（评论推导 + 过滤/分页）、我发起的（历史流程查询 + 活动任务）、抄送我的（历史评论按流程去重 + 过滤/分页），统一状态派生与用户隔离
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（修改）：新增抄送命令 `cc(processInstanceId, users, comment, requestId)`，复用实例锁、幂等重放、启用用户校验与 Flowable 认证上下文，写 `cc:<userId>` 评论并保存首次响应
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowConstants.java`（修改）：新增 `COMMENT_CC_PREFIX = "cc:"`
- `backend/oa-workflow/src/main/java/com/oa/workflow/dto/TodoTaskItem.java`、`DoneTaskItem.java`、`StartedProcessItem.java`、`CcProcessItem.java`、`WorkflowCcResult.java`（新建）：待办/已办/我发起/抄送我的视图与抄送命令响应 DTO
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowQueryController.java`（新建）：4 个分页查询接口（`/api/v1/workflow/tasks/todo`、`/tasks/done`、`/instances/started`、`/instances/cc`），`@PreAuthorize` 按钮权限与分页/过滤参数校验
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowExecutionController.java`（修改）：新增 `POST /api/v1/workflow/instances/{processInstanceId}/cc`（`workflow:instance:cc`、`@OperationLog`、可选 `Idempotency-Key`）
- `backend/oa-boot/src/main/java/com/oa/boot/dto/workflow/SendCcRequest.java`（新建）：抄送请求 DTO（1~20 个用户、说明 ≤500）
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.6.0` → `v0.7.0`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（修改）：新增抄送幂等/自然幂等与非法用户/流程状态 2 个单元测试（共 25 个）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowQueryHttpIT.java`（新建）：5 个真实 MySQL/Redis HTTP 集成测试（9700 段临时 RBAC 18 个节点、5 个新权限、`OA-WQ-IT-` 部署前缀）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java`、`WorkflowExecutionHttpIT.java`（修改）：OpenAPI 版本断言 `v0.6.0` → `v0.7.0`
- `docs/API.md`、`docs/FLOWABLE.md`、`docs/PROGRESS.md`（修改）：查询与抄送接口契约、运行期查询设计和验证进度记录

### 关键设计决策

- **待办查询**：采用 Flowable `NativeTaskQuery` 对 `ACT_RU_TASK` 与 `ACT_RE_PROCDEF`/`ACT_RU_EXECUTION`/`ACT_RU_IDENTITYLINK`/`ACT_RU_VARIABLE` 做集合查询：`ASSIGNEE_=当前用户`，或 `addSign` 身份链接/`wfAddSignParticipants` 命中，且 `wfAddSignApproved` 未包含当前用户；计数与列表分别执行 `SELECT COUNT(*)` 和 `SELECT T.* ... ORDER BY CREATE_TIME_ DESC, ID_ DESC`，分页由数据库完成，避免全量内存过滤。列表页再一次性加载任务局部变量、流程变量与历史流程元数据，输出 `pendingUserIds`、`delegationState`、`urgeCount`、`formKey`、`initiatorName` 等字段。
- **已办查询**：读取 `approve`/`reject` 历史评论并按 `userId=当前用户` 过滤，批量加载历史任务与流程实例进行任务名/流程 key/业务标识过滤与分页；因此加签中间参与人的同意、委派 `resolve` 退回均计入已办，且处理结束后评论仍保留。动作过滤 `APPROVE`/`REJECT`（忽略大小写），排序按评论时间倒序、评论 ID 倒序稳定化，响应附带流程当前状态。
- **我发起的**：`HistoricProcessInstanceQuery.startedBy(当前用户)` 支持 `processDefinitionKey`、`businessKey` 模糊、`finished` 过滤，按启动时间倒序、实例 ID 倒序；当前活动任务按 `processInstanceIdIn` 批量加载并按任务创建时间升序输出。
- **抄送我的与抄送命令**：每个接收人写一条类型为 `cc:<接收人用户ID>` 的历史评论，`userId` 为操作人，正文为抄送说明（缺省“抄送”）；“抄送我的”按 `getCommentsByType("cc:<当前用户ID>")` 查询、同一流程保留最近一次抄送、按抄送时间倒序；流程结束、撤回、驳回后评论仍在，可继续查询。抄送命令仅允许运行中流程，接收人 1~20 个、启用、非本人，同一流程对同一接收人只写一次；`Idempotency-Key` 首次响应存 Redis（10 分钟），无新接收人时返回 `idempotentReplay=true`。
- **状态派生**：`RUNNING`（未结束）/`COMPLETED`（正常结束）/`WITHDRAWN`（存在 `withdraw` 评论或其他非驳回删除原因）/`REJECTED`（`deleteReason` 以“驳回”开头）；结束流程状态在单次请求内缓存，避免同一流程重复查询评论。
- **权限与审计**：查询按钮权限 `workflow:task:todo`、`workflow:task:done`、`workflow:instance:started`、`workflow:instance:cc-list`；抄送写权限 `workflow:instance:cc`，操作日志 `module=流程执行`、`operation=抄送流程`、`type=UPDATE`。查询严格限定 JWT 当前用户，不提供跨用户入口；只读接口不写操作日志。
- **数据库**：复用 Flowable `ACT_*` 表与历史评论，无 OA 扩展表，无新增 Flyway 迁移（仍为 V1–V3）；无种子数据（留 Task10.2）。

### 对外接口

- `GET /api/v1/workflow/tasks/todo`（`workflow:task:todo`）：参数 `page`（默认 1）、`size`（默认 20，1~100）、`processDefinitionKey`（精确，≤64）、`businessKey`（模糊，≤128）、`taskName`（模糊，≤128）；返回 `PageResult<TodoTaskItem>`
- `GET /api/v1/workflow/tasks/done`（`workflow:task:done`）：参数同上 + `action`（`APPROVE`/`REJECT`，忽略大小写）；返回 `PageResult<DoneTaskItem>`
- `GET /api/v1/workflow/instances/started`（`workflow:instance:started`）：参数 `page`、`size`、`processDefinitionKey`、`businessKey`、`finished`（布尔）；返回 `PageResult<StartedProcessItem>`
- `GET /api/v1/workflow/instances/cc`（`workflow:instance:cc-list`）：参数同“我发起的”；返回 `PageResult<CcProcessItem>`
- `POST /api/v1/workflow/instances/{processInstanceId}/cc`（`workflow:instance:cc`，`UPDATE` 操作日志）：请求体 `{"users":[9702,9703],"comment":"请知悉"}`，可选 `Idempotency-Key`；返回 `WorkflowCcResult`；OpenAPI `v0.7.0`；既有认证、RBAC、日志、数据权限、流程定义、运行期命令接口契约不变。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
# 启动 Docker Desktop 与 MySQL/Redis 容器，加载 deploy/.env 并随机生成 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowQueryHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B clean package
# 核对 ACT_*/sys_*/Redis oa:wf:* 清理并停止容器
```

### 验证结果摘要

- 单元测试：**110/110 PASS**（`oa-common` 5；`oa-boot` 105，其中 `WorkflowServiceTest` 25/25、`ProcessDefinitionServiceTest` 20/20 等）
- 打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS（单元测试 110/110 PASS），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`
- 真实环境集成测试：**43/43 PASS**（`WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）
- `WorkflowQueryHttpIT` 验证：待办初始 3 条与分页 2+1、字段完整；业务标识/任务名称/流程 key 过滤；数据隔离与 403/401；转办、委派 `PENDING` 仅被委派人可见、resolve 退回原办理人、加签参与人可见与已同意剔除、未同意列表含原办理人；已办普通同意/驳回/加签中间同意/委派退回、动作+任务名+业务标识+key 过滤、分页排序与非法动作；我发起四种状态与活动任务、成功/撤回/驳回删除原因、`finished`/业务标识/key 过滤与分页；抄送首次/幂等重放/自然幂等/追加、自抄/停用/空用户/不存在/结束校验、结束后持续可查、同流程去重、排序/过滤/分页；5 个权限与 `/auth/me`、基础用户 5 接口 403 不写日志、参数校验 400、抄送操作日志字段、查询不写日志、OpenAPI `v0.7.0` 与 5 个新路径
- 清理：`ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_RU_VARIABLE/ACT_RU_IDENTITYLINK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT/ACT_GE_BYTEARRAY`、9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；验证后已停止 `mysql`/`redis` 容器

### 已知风险/待确认

- 已按规则完成 Task4.4 并停止，不提前执行 Task4.5–4.6；等待用户回复“批准继续 Task4.5”。
- 待办原生 SQL 的 MySQL 方言限制、`NativeTaskQuery.count()` 独立 SQL 要求、已办评论全量扫描的内存/性能边界、抄送评论类型设计、结束状态逐条查询与派生规则边界、5 个新权限种子留待 Task10.2、OpenAPI `v0.7.0` 断言同步等详见 `docs/FLOWABLE.md` §11、`docs/API.md` §4.16 及本文件“已知风险”Task4.4 条目。

---

## Task4.3 执行记录（2026-12-24 13:17）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（新建）：统一工作流运行期服务，实现启动、同意、驳回、撤回、转办、加签、催办、委派 8 类命令
- `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowConstants.java`（新建）：评论类型、身份链接类型、标准流程变量与加签/催办局部变量常量
- `backend/oa-workflow/src/main/java/com/oa/workflow/dto/WorkflowCommandResult.java`（新建）：统一命令响应 DTO
- `backend/oa-workflow/src/main/java/com/oa/workflow/spi/WorkflowOperatorProvider.java`、`WorkflowUserDirectory.java`、`WorkflowUserProfile.java`、`WorkflowCommandGuard.java`（新建）：操作人、用户目录、命令锁/幂等 SPI 端口
- `backend/oa-boot/src/main/java/com/oa/boot/workflow/SecurityContextWorkflowOperatorProvider.java`（新建）：从 Spring Security JWT `sub` 解析当前 OA 用户 ID
- `backend/oa-boot/src/main/java/com/oa/boot/workflow/SystemWorkflowUserDirectory.java`（新建）：基于 `sys_user`/`sys_role` 校验启用用户并构造用户画像
- `backend/oa-boot/src/main/java/com/oa/boot/workflow/RedisWorkflowCommandGuard.java`（新建）：Redis 互斥锁（SET NX + token + Lua 解锁）与 Hash 幂等存储
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowExecutionController.java`（新建）：8 个运行期执行接口、按钮权限、操作日志、可选 `Idempotency-Key`
- `backend/oa-boot/src/main/java/com/oa/boot/dto/workflow/StartProcessRequest.java`、`ApproveTaskRequest.java`、`RejectTaskRequest.java`、`WithdrawProcessRequest.java`、`TransferTaskRequest.java`、`DelegateTaskRequest.java`、`AddSignRequest.java`、`UrgeTaskRequest.java`（新建）：8 个请求 DTO 与 Bean Validation
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.5.0` → `v0.6.0`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java`（新建）：23 个单元测试
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowExecutionHttpIT.java`（新建）：7 个真实 MySQL/Redis HTTP 集成测试（9700 段临时 RBAC 夹具）
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java`（修改）：OpenAPI 版本断言 `v0.5.0` → `v0.6.0`
- `docs/API.md`、`docs/FLOWABLE.md`、`docs/PROGRESS.md`（修改）：接口契约、运行期设计、验证与进度记录

### 关键设计决策

- **模块边界与端口**：`WorkflowService`、响应 DTO 与 SPI 端口放 `oa-workflow`（不引入 Web/Security/Redis）；JWT 操作人解析、系统用户目录、Redis 锁/幂等实现放 `oa-boot`；Controller/请求 DTO/权限/操作日志放 `oa-boot`，不暴露 Flowable REST。
- **互斥与幂等**：锁粒度 `start:<businessKey>` / `task:<taskId>` / `instance:<processInstanceId>`，TTL 15 秒；互斥锁在事务完成后释放；首次响应字段在 `afterCommit` 写入 Redis Hash（普通 TTL 10 分钟，催办 60 秒）；重复请求返回首次结果并置 `idempotentReplay=true`；启动重放仅旧实例仍运行时生效，旧实例结束允许同 `businessKey` 重新发起；Redis 不可用 fail-closed `500/50000`。
- **Flowable 身份与异常**：所有 Flowable 调用在线程级 `Authentication.setAuthenticatedUserId(操作人ID)` 下执行并恢复，历史 `startUserId` 与评论 `userId` 归属 OA 用户；`FlowableOptimisticLockingException`（含 cause 链）映射 `409`，suspended 异常映射 `409`，cause 含 `SQLException` 透传 500，其余按命令 fallback（启动 400、任务命令 409）。
- **变量与启动**：启动前校验流程定义 key/businessKey/formKey/变量（≤50 项、标量、字符串 ≤2000、禁止保留变量与 null/List/Map）；自动写入 `initiatorUserId/initiatorName/initiatorDeptId/initiatorRoles/businessKey/formKey` 后合并业务变量；同 `businessKey` 运行中实例冲突 409；定义不存在 404、挂起 409。
- **审批语义**：普通任务仅当前 `assignee` 可同意并 `complete`；委派 `PENDING` 仅被委派人同意并 `resolveTask` 退回原办理人确认（`DELEGATE_RESOLVED`），原办理人委派期间同意 403；加签任务由服务层共同签人门槛控制：参与人写 `wfAddSignParticipants`/`wfAddSignApproved` 与 `addSign` 身份链接，逐人写 `approve` 评论，全部同意后才 `complete`，已同意重复提交不重复写评论。
- **驳回语义**：`targetNode` 必须为当前定义中的 `UserTask` 且不能是当前节点；先写 `reject` 评论；无目标节点 `deleteProcessInstance` 终止并保留历史/评论；有目标节点 `ChangeActivityStateBuilder.moveActivityIdTo(...).changeState()` 退回前序节点，返回新活动任务列表。
- **撤回/转办/委派/催办**：撤回仅发起人，写 `withdraw` 评论后删除运行实例；转办/委派仅当前办理人，目标须启用且非自己，委派中或待处理加签禁止转办/委派；委派用原生 `delegateTask` 并复查 `PENDING`/assignee/owner；催办允许发起人/办理人/加签参与人，累加任务局部变量 `wfUrgeCount` 并写 `urge` 评论，60 秒内同操作人幂等重放，暂不做推送。
- **权限与审计**：8 个接口分别由 `workflow:instance:start/withdraw`、`workflow:task:approve/reject/transfer/add-sign/delegate/urge` 保护，全部标注 `@OperationLog(module="流程执行")`；种子数据留待 Task10.2。
- **数据库**：复用 Flowable `ACT_*` 表，无 OA 扩展表，无新增 Flyway 迁移（仍为 V1–V3）。

### 对外接口

- `POST /api/v1/workflow/instances`（`workflow:instance:start`，`CREATE` 操作日志）
- `POST /api/v1/workflow/instances/{processInstanceId}/withdraw`（`workflow:instance:withdraw`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/approve`（`workflow:task:approve`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/reject`（`workflow:task:reject`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/transfer`（`workflow:task:transfer`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/add-sign`（`workflow:task:add-sign`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/delegate`（`workflow:task:delegate`，`UPDATE`）
- `POST /api/v1/workflow/tasks/{taskId}/urge`（`workflow:task:urge`，`OTHER`）
- 全部写接口支持可选 `Idempotency-Key` 请求头；审批/驳回/撤回/催办请求体可省略；OpenAPI `v0.6.0`；既有认证、RBAC、日志、数据权限、流程定义接口契约不变。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
# 启动 Docker Desktop 与 MySQL/Redis 容器，加载 deploy/.env 并随机生成 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowExecutionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowDefinitionHttpIT,DataPermissionMysqlIT,PermissionHttpIT,FlowableIntegrationIT,WorkflowExecutionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 核对 ACT_*/sys_*/Redis oa:wf:* 清理并停止容器
```

### 验证结果摘要

- 单元测试：**108/108 PASS**（`oa-common` 5；`oa-boot` 103 = 原 80 + `WorkflowServiceTest` 23）；`WorkflowServiceTest` 23/23 通过
- 真实环境集成测试：**38/38 PASS**（`WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）
- `WorkflowExecutionHttpIT` 验证：启动标准变量/业务变量/幂等重放/同 businessKey 冲突/旧实例结束后重启；普通同意推进与终审完成；驳回终止（历史删除原因、评论、自然重放）与退回前序用户任务后重新办理；撤回仅发起人、评论保留、已结束/不存在错误；转办/委派（`PENDING`/owner/assignee、委派期间限制、`DELEGATE_RESOLVED` 退回原办理人再确认）；加签共同同意/追加/重复参与人校验/待处理阻止转办与委派/参与人驳回；催办权限/局部计数/60 秒重放与 TTL；8 接口权限 403 不写日志、未认证 401、校验 400、未知定义/任务 404、挂起定义启动 409、操作日志字段与 OpenAPI `v0.6.0` 8 路径
- 清理：`ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_RU_IDENTITYLINK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT/ACT_GE_BYTEARRAY`、9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留

### 已知风险/待确认

- 已按规则完成 Task4.3 并停止，不提前执行 Task4.4–4.6；等待用户回复“批准继续 Task4.4”。
- 其他边界（加签服务层门槛与 Task4.4 待办需纳入 `addSign` 身份链接/参与人变量、委派 `PENDING` 退回语义、三参启动重载在 Task4.5 需拆分 formKey 与流程 key、变量仅支持标量、驳回目标不校验可达性、催办无推送、Redis fail-closed、8 个权限种子待 Task10.2、OpenAPI 测试断言同步）见 `docs/FLOWABLE.md` §10 及本文件“已知风险”Task4.3 条目。

---

## Task4.2 执行记录（2026-12-24 12:40）

### 新增/修改文件

- `backend/oa-workflow/src/main/java/com/oa/workflow/service/ProcessDefinitionService.java`（新建）：流程定义部署（BPMN XML、事务回滚与清理兜底、`FlowableException | XMLException` 统一映射 400、SQL cause 透传）、分页列表（key/name/status 过滤、key 升序+version 降序、分页边界）、版本列表、挂起/启用幂等与并发冲突处理
- `backend/oa-workflow/src/main/java/com/oa/workflow/dto/ProcessDefinitionItem.java`、`ProcessDefinitionDeployResponse.java`（新建）：流程定义视图与部署结果 DTO
- `backend/oa-boot/src/main/java/com/oa/boot/dto/workflow/DeployProcessRequest.java`（新建）：部署请求校验（名称 ≤128、BPMN XML ≤512KB）
- `backend/oa-boot/src/main/java/com/oa/boot/controller/WorkflowDefinitionController.java`（新建）：5 个流程定义接口，按钮权限 `workflow:definition:list/deploy/update`，部署/启停操作日志
- `backend/oa-boot/src/main/resources/application.yml`（修改）：显式增加 `flowable.process.enable-safe-xml: true`
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.4.0` → `v0.5.0`
- `backend/oa-boot/src/test/java/com/oa/workflow/service/ProcessDefinitionServiceTest.java`（新建）：20 个单元测试
- `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java`（新建）：7 个真实 MySQL/Redis HTTP 集成测试（9600 段临时 RBAC 夹具）
- `docs/API.md`、`docs/FLOWABLE.md`、`docs/ER.md`、`docs/PROGRESS.md`（修改）：接口、模块设计、验证与进度记录

### 关键设计决策

- **模块归属**：流程定义服务与响应 DTO 放在 `oa-workflow`（不依赖 Web/Security），Controller/请求校验/权限/操作日志放在 `oa-boot`，保持工作流模块内聚且不暴露 Flowable REST。
- **部署事务与异常**：`deploy` 使用 `@Transactional(rollbackFor = Exception.class)` 让 Flowable 部署与业务事务共用连接；同时捕获 `FlowableException` 与 `org.flowable.bpmn.exceptions.XMLException`（后者不继承前者），统一返回 400 `BPMN 部署失败：流程定义 XML 不合法或无法解析`；cause 含 `SQLException` 时透传 500；无流程定义时 `deleteDeployment(id, true)` 兜底并抛业务异常。
- **资源命名与安全解析**：服务端生成 `process-<uuid>.bpmn20.xml`，不信任客户端文件名；显式开启 `flowable.process.enable-safe-xml: true`；使用 DOCTYPE/XXE 载荷集成测试验证拒绝并返回 400。
- **列表与版本**：`ProcessDefinitionQuery` 按 key 升序、version 降序；`count()` + offset 越界保护；`DeploymentQuery.deploymentIds` 批量获取部署名称/时间（无 N+1）；版本列表按 key 查询、版本号倒序，未知 key 404。
- **启停语义**：仅定义级 `suspend/activateProcessDefinitionById(id, false, null)`，已有实例继续运行、挂起后禁止新实例；同状态幂等；并发 `FlowableException` 后重查，目标达成则幂等返回，否则 409 `CONFLICT`。
- **权限与审计**：`workflow:definition:list`（列表/版本只读，不写操作日志）、`workflow:definition:deploy`（部署，`@OperationLog(CREATE, saveParams=false)` 不存 BPMN 正文）、`workflow:definition:update`（启停，`@OperationLog(UPDATE)` 记录 `definitionId`）；全局资源不做数据权限过滤；权限种子留待 Task10.2。
- **数据库**：复用 `ACT_RE_DEPLOYMENT`/`ACT_RE_PROCDEF`/`ACT_GE_BYTEARRAY`，无 OA 扩展表，无新增 Flyway 迁移（V1–V3 不变）。

### 对外接口

- `POST /api/v1/workflow/definitions/deploy`（`workflow:definition:deploy`，`CREATE` 操作日志）
- `GET /api/v1/workflow/definitions`（`workflow:definition:list`；`page/size/key/name/status`）
- `GET /api/v1/workflow/definitions/{key}/versions`（`workflow:definition:list`）
- `POST /api/v1/workflow/definitions/{definitionId}/suspend`（`workflow:definition:update`，`UPDATE` 操作日志）
- `POST /api/v1/workflow/definitions/{definitionId}/activate`（`workflow:definition:update`，`UPDATE` 操作日志）
- OpenAPI `v0.5.0`；既有认证、RBAC、日志、数据权限接口契约不变。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 Docker Desktop 与 MySQL/Redis 容器，加载 deploy/.env 并随机生成 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowDefinitionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=DataPermissionMysqlIT,PermissionHttpIT,FlowableIntegrationIT,WorkflowDefinitionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 核对 ACT_*/sys_* 数据清理并停止容器
```

### 验证结果摘要

- 单元测试：**85/85 PASS**（`oa-common` 5；`oa-boot` 80 = 原 60 + `ProcessDefinitionServiceTest` 20）；7 模块 `BUILD SUCCESS`，生成可执行 jar
- 真实环境集成测试：**31/31 PASS**（`WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）
- `WorkflowDefinitionHttpIT` 验证版本递增与过滤排序分页、版本列表、启停幂等与既有实例可继续流转、畸形/XXE/无流程定义 BPMN 拒绝且无残留、404/校验/未认证统一错误码、无权限 403 不写日志、操作日志字段与部署请求体不入日志、OpenAPI v0.5.0 路径齐全
- 清理：`ACT_RE_DEPLOYMENT/ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_GE_BYTEARRAY`、`sys_oper_log`、`sys_login_log`、9600 段临时 RBAC 数据均为 0 行；Redis 令牌键清理；容器停止后端口释放

### 已知风险/待确认

- 已按规则完成 Task4.2 并停止，不提前执行 Task4.3；等待用户回复“批准继续 Task4.3”。
- 其他边界（XMLException 单独捕获、SQL cause 透传、安全 XML、启停仅定义级、权限种子待 Task10.2、列表排序限制、非法 BPMN 的 Flowable 原始 ERROR 日志、无删除/zip/设计器接口）见 `docs/FLOWABLE.md` §9 及本文件“已知风险”Task4.2 条目。

---

## Task4.1 执行记录（2026-12-24 11:44）

### 新增/修改文件

- `backend/pom.xml`（修改）：新增 `<flowable.version>8.0.0</flowable.version>`
- `backend/oa-workflow/pom.xml`（修改）：新增 `org.flowable:flowable-spring-boot-starter-process:8.0.0`
- `backend/oa-boot/src/main/resources/application.yml`（修改）：新增 `flowable` 配置块（`database-schema-update: true`、`async-executor-activate: true`、`check-process-definitions: false`、`history-level: audit`）
- `backend/oa-workflow/src/main/java/com/oa/workflow/config/FlowableDatabaseConfig.java`（新建）：注册 Process/EventRegistry `EngineConfigurationConfigurer`，自动读取 JDBC 当前 `catalog` 修复多库 `ACT_GE_PROPERTY` 误判（显式配置优先、连接异常 fail-fast；IDM 子引擎继承 catalog）
- `backend/oa-boot/src/test/java/com/oa/workflow/config/FlowableDatabaseConfigTest.java`（新建）：3 个单元测试（自动填充 catalog、显式值优先、SQL 异常 fail-fast）
- `backend/oa-boot/src/test/java/com/oa/boot/it/FlowableIntegrationIT.java`（新建）：2 个真实 MySQL 集成测试（引擎/39 表/schema 版本/catalog 绑定；BPMN 部署→启动→完成任务→历史/中文变量→级联清理）
- `docs/FLOWABLE.md`（新建）：Flowable 8.0.0 集成设计、catalog 修复、表清单、兼容性矩阵、验证与风险
- `docs/ER.md`、`docs/API.md`、`docs/PROGRESS.md`（修改）：新增 §3.9 Flowable 引擎表、补 Task4.1 验证说明与进度记录

### 关键设计决策

- **仅 process starter**：选择 `flowable-spring-boot-starter-process` 而非完整 `flowable-spring-boot-starter` 或 REST starter，只启用 BPMN 流程引擎及其默认 IDM/EventRegistry 子引擎，不暴露 Flowable 自带 REST API，避免绕过 OA 的 Spring Security 与按钮权限。
- **引擎 schema 自管**：Flowable 官方 `flowable.mysql.create.*` 脚本由引擎在启动时自动执行/升级（39 张 `ACT_*` 表），Flyway 继续只管理 `sys_*`（V1–V3 共 9 张表），不新增 V4，避免两套 schema 版本管理互相覆盖。
- **关闭自动部署**：`flowable.check-process-definitions=false`，流程定义统一在 Task4.2 通过 `RepositoryService` API 管理，防止 classpath 资源被意外自动部署。
- **数据库 catalog 自动绑定（关键修复）**：全新空库首次测试暴露 Boot 4.2.1 管理的 MySQL Connector/J 26.10.0 与 Flowable `DatabaseMetaData.getTables(null, ...)` 跨库匹配问题：同实例 `oa` 库已有 `ACT_GE_PROPERTY` 时，空库 `oa_task41_fresh` 误判表已存在并尝试从 6.1.2.0 升级失败。`FlowableDatabaseConfig` 在未显式配置 `flowable.database-catalog` 时从当前 DataSource 连接读取 `connection.getCatalog()` 设置到 Process/EventRegistry 引擎配置，IDM 子引擎经 `IdmEngineConfigurator` 继承，彻底消除对数据库名的隐式依赖。
- **兼容性结论**：Flowable 8.0.0（编译基线 Boot 4.0.2 / Spring 7.0.3 / Security 7.0.2 / Jackson 3.0.1）在 Boot 4.2.1（Spring 7.1.1 / Security 7.2.1 / Jackson 3.1.9）+ Java 25 + MySQL 8.4.13 下实测通过，继续 Boot 4.2.1，不回退 4.1.4。

### 对外接口

- Task4.1 无新增/修改 HTTP 接口，OpenAPI 仍为 `v0.4.0`，`/api/v1/baseline` 的 `migrationVersion` 仍为 `3`；不暴露 Flowable REST API（无 `/process-api`）。
- 应用启动后数据库新增 39 张 Flowable `ACT_*` 引擎表（`schema.version=8.0.0.0`）。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 MySQL/Redis 容器并加载 deploy/.env、随机 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=DataPermissionMysqlIT,PermissionHttpIT,FlowableIntegrationIT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 全新空库验证：创建临时库 oa_task41_fresh -> 以该库启动打包 jar -> 检查 Flyway/ACT_* 表/health -> 停止并 DROP 临时库
# 清理临时目录、数据、进程与容器
```

### 验证结果摘要

- 兼容性：Flowable 8.0.0 + Spring Boot 4.2.1 + Java 25 + MySQL 8.4.13 实测兼容，无需回退 Boot 4.1.4
- 单元测试：**65/65 PASS**（`oa-common` 5；`oa-boot` 60 = 原有 57 + 新增 `FlowableDatabaseConfigTest` 3）；7 模块 `BUILD SUCCESS`
- 真实环境集成测试：**24/24 PASS**（`FlowableIntegrationIT` 2/2 + `PermissionHttpIT` 10/10 回归 + `DataPermissionMysqlIT` 12/12 回归）
- 已有库 `oa`：Flyway 仍为 V1–V3；Flowable 39 张 `ACT_*` 表、引擎元数据 8 行；测试清理后业务/运行/历史/身份业务数据均 0 行；二次启动 schema 校验正常
- 全新空库实测：Flyway V1–V3 + Flowable 39 张 `ACT_*` 表自动初始化成功，0 WARN/ERROR，`health` 200、未认证 `baseline` 401
- 清理：临时库 `oa_task41_fresh` 已 DROP；8 张业务/日志表与 Flowable 运行/历史/部署/身份数据 0 行；Redis 0 键；容器、进程、`.tmp-task41` 已清理

### 已知风险/待确认

- 已按规则完成 Task4.1 并停止，不提前执行 Task4.2；等待用户回复“批准继续 Task4.2”。
- 其他风险（catalog 绑定勿删、`ACT_*` 由引擎管理、自动部署关闭、异步执行器、IDM 不使用、utf8mb3_bin、首次建表耗时、多实例 schema 更新锁）见 `docs/FLOWABLE.md` 第 7 节及本文件“已知风险”Task4.1 条目。

---

## Task3.5 执行记录（2026-12-23 23:42）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V3__init_audit_log.sql`（新建）：创建 `sys_login_log`、`sys_oper_log` 两表、8 个二级索引与 3 个 CHECK 约束
- `backend/oa-common/src/main/java/com/oa/common/api/PageResult.java`（新建）：通用分页返回体 `{total, page, size, records}`
- `backend/oa-common/src/main/java/com/oa/common/log/OperationLog.java`、`OperationType.java`（新建）：操作日志注解与操作类型枚举
- `backend/oa-system/src/main/java/com/oa/system/entity/SysLoginLog.java`、`SysOperLog.java`、`mapper/SysLoginLogMapper.java`、`SysOperLogMapper.java`（新建）：审计日志实体与 MyBatis-Plus Mapper
- `backend/oa-boot/src/main/java/com/oa/boot/audit/AuditValues.java`、`ClientRequestInfo.java`、`AuditLogWriter.java`、`LoginLogService.java`、`OperLogService.java`、`OperationLogSanitizer.java`、`OperationLogAspect.java`（新建）：字段截断、请求信息解析（不信任 XFF）、`REQUIRES_NEW` 独立事务写入、登录/操作日志服务、递归脱敏与 AOP 切面
- `backend/oa-boot/src/main/java/com/oa/boot/dto/log/LoginLogItem.java`、`OperLogItem.java`、`service/LogQueryService.java`、`controller/SystemLogController.java`（新建）：日志分页查询接口
- `backend/oa-boot/src/main/java/com/oa/boot/controller/AuthController.java`（修改）：登录传递客户端 IP/UA；刷新、退出登录标注 `@OperationLog`
- `backend/oa-boot/src/main/java/com/oa/boot/service/AuthService.java`（修改）：`login(request, remoteIp, userAgent)` 在各结果分支写登录日志（失败原因仅内部记录，对外统一 `用户名或密码错误`）
- `backend/oa-boot/src/main/java/com/oa/boot/controller/SystemMenuController.java`（修改）：菜单查询标注 `@OperationLog(QUERY, saveParams=false)`
- `backend/oa-boot/pom.xml`（修改）：新增 `org.springframework.boot:spring-boot-starter-aspectj`
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：OpenAPI 版本 `v0.3.0` → `v0.4.0`
- `backend/oa-boot/src/test/java/com/oa/boot/audit/LoginLogServiceTest.java`、`OperLogServiceTest.java`、`OperationLogAspectTest.java`、`service/AuthServiceTest.java`、`service/LogQueryServiceTest.java`、`it/PermissionHttpIT.java`（新建）：19 个新增单元测试与 10 个真实 HTTP 集成测试
- `docs/AUDIT_LOG.md`（新建）：审计日志设计、脱敏规则、查询 API、验证与限制
- `docs/ER.md`、`docs/API.md`、`docs/PROGRESS.md`（修改）：V3 表结构、日志接口文档、验证与进度记录

### 关键设计决策

- **独立事务与失败隔离**：`AuditLogWriter` 使用 `@Transactional(propagation = REQUIRES_NEW)`，日志写入异常被业务服务捕获为 WARN，绝不改变登录/业务接口返回或异常语义
- **登录日志**：账号不存在不写 `user_id`；停用账号保留 `user_id`，内部原因 `账号已停用或不可用`；错误密码 `用户名或密码错误`；成功写 `登录成功`；登录接口不加操作日志注解，避免重复记录
- **操作日志切面**：`@Around` 环绕通知，支持方法级/类级注解；成功/异常均记录并原样抛出异常；`costMs` 为方法执行耗时；`OperationLogSanitizer` 跳过多类不可序列化/敏感参数并递归脱敏 `password/passwd/pwd/secret/token/authorization/credential/privatekey`，参数 JSON 截断 4000 字符
- **刷新令牌操作人补齐**：刷新请求通常不带访问令牌，切面在无 JWT 时从返回值 `Result.data()` 解包 `AuthTokenResponse.user()` 补齐 `userId/username`（成功有操作人，失败匿名）
- **日志查询**：仅提供只读分页 API，受 `system:log:list` 按钮权限保护，不做数据权限过滤；`status`/`page`/`size` 参数校验（`size` 1~100），日期区间起止校验（`startDate > endDate` 返回 400 `40000`），`operType` 自动转大写精确匹配
- **客户端信息**：`ClientRequestInfo` 取 `remoteAddr` 与 `User-Agent`，不信任 `X-Forwarded-For`

### 对外接口

- `GET /api/v1/system/login-logs`：登录日志分页查询（`system:log:list`）
- `GET /api/v1/system/oper-logs`：操作日志分页查询（`system:log:list`）
- OpenAPI 版本 `v0.4.0`；既有登录/刷新/登出响应契约不变，新增登录日志与操作日志审计副作用

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 MySQL/Redis 容器并加载 deploy/.env、随机 OA_JWT_SECRET 后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=DataPermissionMysqlIT,PermissionHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 启动打包 jar 冒烟：/api/v1/health、/api/v1/baseline 401、/v3/api-docs
# 清理临时目录、数据、进程与容器
```

### 验证结果摘要

- 单元测试：**62/62 PASS**（`oa-common` 5；`oa-boot` 57 = 原有 38 + 新增 19）；7 模块 `BUILD SUCCESS`
- 真实环境集成测试：**22/22 PASS**（`DataPermissionMysqlIT` 12/12 回归 + `PermissionHttpIT` 10/10）；Flyway V3 自动应用成功
- 打包 jar 冒烟：健康检查 200 `UP`；未认证 `/api/v1/baseline` 401 `code=40100`；`/v3/api-docs` 200 `version=v0.4.0` 且包含两个日志查询接口
- 清理：8 张表均 0 行、Redis `DBSIZE=0`；后端进程与容器停止；`.tmp-task35` 已删除；命名卷保留

### 已知风险/待确认

- 已按规则完成 Task3.5 并停止，不提前执行 Task4.1；等待用户回复“批准继续 Task4.1”。
- 审计日志限制（仅标注方法、方法级 403 不写操作日志、只追加无归档、同步写入额外一次 DB 连接、IP 不信任 XFF、脱敏字段名规则与 4000 字符截断）见 `docs/AUDIT_LOG.md` 第 8 节及本文件“已知风险”Task3.5 条目。

---

## Task3.4 执行记录（2026-12-23 23:15）

### 新增/修改文件

- `backend/oa-common/.../datascope/DataPermission.java`（新建）：`@DataPermission(table, deptColumn, ownerColumn)` 注解，显式标记需要数据权限的 Mapper 方法或接口（方法级优先于类级别）
- `backend/oa-common/.../datascope/DataScopeType.java`（新建）：`SELF(1) / DEPT(2) / DEPT_AND_CHILD(3) / ALL(4)` 及内部 `NONE(0)` 兜底枚举，`fromCode` 解析
- `backend/oa-common/.../datascope/DataScopeContext.java`（新建）：解析结果 record（scope、userId、deptId、deptIds）及工厂方法
- `backend/oa-system/.../mapper/SysRoleMapper.java`（修改）：新增 `selectDataScopesByUserId`，只查询启用且未删除角色，按 `sort_order,id` 排序
- `backend/oa-system/.../mapper/SysDeptMapper.java`（修改）：新增 `selectActiveSubtreeIds(deptId, path)`，按物化路径前缀查询启用且未删除的本部门及下级部门
- `backend/oa-boot/.../datascope/DataScopeService.java`（新建）：从 JWT 主体解析当前用户、多角色合并（4 全公司优先，否则 3>2>1）、无角色/非法值按本人兜底、停用/删除用户返回 `NONE`、所属部门有效性校验、`ancestors` 格式校验与子树查询、实时读取无缓存
- `backend/oa-boot/.../datascope/OaDataPermissionHandler.java`（新建）：实现 MyBatis-Plus `MultiDataPermissionHandler`；注解缓存解析、表名匹配、表别名/表名限定列、构造 `EqualsTo`/`InExpression`/`1 = 0`；通过 `ObjectProvider<DataScopeService>` 延迟获取依赖，避免 Mapper ↔ 拦截器启动期循环依赖
- `backend/oa-boot/.../config/MybatisPlusConfig.java`（修改）：`MybatisPlusInterceptor` 先注册 `DataPermissionInterceptor`，后注册 `PaginationInnerInterceptor`
- `backend/oa-boot/src/test/java/com/oa/boot/datascope/DataScopeServiceTest.java`（新建）：10 个单元测试（全公司优先、多角色合并、兜底本人、用户不可用、部门不可用、非法 ancestors、去重、JWT/匿名/非 JWT 上下文等）
- `backend/oa-boot/src/test/java/com/oa/boot/datascope/OaDataPermissionHandlerTest.java`（新建）：12 个单元测试（未标注/未知语句/表不匹配跳过、SELF/DEPT/DEPT_AND_CHILD/ALL/NONE 条件、别名限定、自定义列、类级别回退与方法级覆盖、非法注解 fail-fast、引用表名/别名归一化）
- `backend/oa-boot/src/test/java/com/oa/boot/it/DataPermissionMysqlIT.java`、`it/mapper/DataScopeUserMapper.java`（新建）：真实 MySQL 集成测试与测试 Mapper（`*IT` 默认不随单元测试运行，`OA_RUN_MYSQL_IT=true` 手动启用，测试事务自动回滚）
- `docs/DATA_PERMISSION.md`（新建）：数据权限设计、合并规则、SQL 改写、注解使用约定、代码索引、验证摘要与限制
- `docs/ER.md`（修改）：更新 `data_scope` 组合规则说明与 Task3.4 衔接说明为已实现
- `docs/API.md`（修改）：补充数据权限实现说明、代码索引与 Task3.4 验证摘要（无新增 HTTP 接口）
- `docs/PROGRESS.md`（修改）：更新当前任务状态、验证记录、风险与执行记录

### 关键设计决策

- **拦截器选型**：使用 MyBatis-Plus 3.5.19 内置 `DataPermissionInterceptor` + 自定义 `MultiDataPermissionHandler`，而不是在业务 Service 手拼 SQL 或 AOP 字符串替换；拦截器同时覆盖 SELECT / UPDATE / DELETE，原 WHERE 由 MyBatis-Plus 使用 `AND` 合并并保护 OR 优先级
- **显式启用（opt-in）**：通过自定义 `@DataPermission(table, deptColumn, ownerColumn)` 精准标注业务 Mapper 方法/接口；登录、`RbacQueryService`、`ActiveUserValidator` 等系统查询完全不注入条件，避免误伤认证链路；后台任务可用 MyBatis-Plus `@InterceptorIgnore(dataPermission = "true")` 跳过
- **多角色合并**：`DataScopeService` 实时查询启用角色；任一 `4` 直接 `ALL`，否则 `3 > 2 > 1`，无角色/非法值按 `SELF` 兜底；未认证/用户不可用/所属部门不可用返回 `NONE`
- **部门子树**：使用现有 `sys_dept.ancestors` 物化路径（`0,1,3`）生成 `ancestors + "," + deptId`，SQL 条件 `id = deptId OR ancestors = path OR ancestors LIKE CONCAT(path, ',%')` 覆盖本部门、直接下级与更深层下级，并强制 `deleted=0 AND status=1`；`ancestors` 先用 `\d+(,\d+)*` 校验，异常按无可见数据处理
- **SQL 条件**：`SELF` → `<qualifier>.created_by = userId`；`DEPT/DEPT_AND_CHILD` → `<qualifier>.dept_id IN (deptIds...)`；`ALL` → 不改写；`NONE`/缺失上下文 → `1 = 0`；有别名用别名，无别名用表名限定；所有 ID 来自服务端 Long 值并作为 JSqlParser 数值节点构造，无字符串拼接注入
- **拦截器顺序**：`DataPermissionInterceptor` 在 `PaginationInnerInterceptor` 之前，保证分页 count 与列表都带过滤
- **循环依赖规避**：`OaDataPermissionHandler` 注入 `ObjectProvider<DataScopeService>` 延迟解析；完整 `@SpringBootTest` 上下文实测启动成功
- **无数据库变更**：复用 `sys_role.data_scope`、`sys_dept.ancestors`、`sys_user.dept_id/created_by` 等现有字段，不新增迁移、不写入种子数据；未新增 HTTP 接口与前端改动

### 对外接口

- 无新增或变更 HTTP API；对外契约不变（OpenAPI 仍为 `v0.3.0`）
- 新增开发期能力：`@DataPermission(table = "物理表名", deptColumn = "dept_id", ownerColumn = "created_by")` + `OaDataPermissionHandler` / `DataScopeService`，使用说明见 `docs/DATA_PERMISSION.md`

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
# 启动 MySQL 容器并加载数据库环境变量/JWT 密钥后：
$env:OA_RUN_MYSQL_IT = 'true'
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=DataPermissionMysqlIT' '-Dsurefire.failIfNoSpecifiedTests=false'
# 启动 Redis 与打包后的 jar，写入临时冒烟数据后：
node .tmp-task34\smoke.mjs   # 11/11 PASS
# 清理临时数据、Redis oa:auth:*、进程、容器与 .tmp-task34
```

### 验证结果摘要

- 单元测试：**43/43 PASS**（`oa-common` 5；`oa-boot` 38 = 原有 21 + `DataScopeServiceTest` 10 + `OaDataPermissionHandlerTest` 12）；7 模块 `BUILD SUCCESS`
- 真实 MySQL 集成测试：**12/12 PASS**；覆盖 `ALL`、`DEPT_AND_CHILD`（含三级部门与停用部门过滤）、`DEPT`、`SELF`、多角色合并、无角色/停用角色、停用所属部门、未认证、表别名与原 WHERE、分页 total、UPDATE 行数限制、`@InterceptorIgnore` 跳过；测试事务回滚后 RBAC 六表 0 行
- HTTP 回归冒烟：**11/11 PASS**（健康检查、401、登录、`/auth/me`、`/auth/menus`、`/system/menus` 403、`/baseline` 200 `migrationVersion=2`、OpenAPI、登出、登出后 401）
- 清理：临时冒烟数据与 Redis 键归零；后端进程停止；`docker compose down` 后 8080/5173/9222/3307/6379 均未监听；`.tmp-task34` 已删除；命名卷保留；无新增迁移（V2）

### 已知风险/待确认

- 已按规则完成 Task3.4 并停止，不提前执行 Task3.5；等待用户回复“批准继续 Task3.5”。
- 全量限制与使用约定见 `docs/DATA_PERMISSION.md` 第 7 节及本文件“已知风险”Task3.4 条目（显式标注、单表规则、无安全上下文 fail-closed、实时查库成本、归属字段约定等）。

---

## Task3.3 执行记录（2026-12-23 23:02）

### 新增/修改文件

- `backend/oa-system/.../entity/SysMenu.java`（新建）：菜单实体（目录 M / 菜单 C / 按钮 F），普通 POJO 手写 getter/setter
- `backend/oa-system/.../mapper/SysMenuMapper.java`（新建）：`selectEnabledMenusByUserId`（按启用角色/启用菜单联查去重排序）、`selectAllEnabledMenus`、`selectPermissionsByUserId`（非空权限去重排序）
- `backend/oa-boot/.../dto/menu/MenuNode.java`（新建）：菜单树节点 record（id/parentId/name/type/path/component/redirect/permission/icon/sortOrder/visible/children）
- `backend/oa-boot/.../dto/auth/CurrentUserResponse.java`（新建）：当前用户上下文（user + permissions）
- `backend/oa-boot/.../service/RbacQueryService.java`（新建）：实时角色/权限/菜单树查询、当前用户上下文、`loadAuthorities`、`hasPermission`、空目录与孤立节点裁剪
- `backend/oa-boot/.../service/AuthService.java`（修改）：复用 `RbacQueryService.findRoleCodes/buildUserProfile`，移除重复角色/部门查询逻辑
- `backend/oa-boot/.../security/ActiveUserValidator.java`（新建）：JWT 解码校验阶段实时确认用户启用且未删除
- `backend/oa-boot/.../security/SecurityExceptionHandler.java`（新建）：控制器方法级 401/403 统一 JSON 响应（最高优先级）
- `backend/oa-boot/.../config/SecurityConfig.java`（修改）：`JwtDecoder` 追加 `ActiveUserValidator`；`JwtAuthenticationConverter` 改为调用 `RbacQueryService.loadAuthorities`
- `backend/oa-boot/.../controller/AuthController.java`（修改）：新增 `GET /api/v1/auth/me`、`GET /api/v1/auth/menus`
- `backend/oa-boot/.../controller/SystemMenuController.java`（新建）：`GET /api/v1/system/menus`（`@PreAuthorize("hasAuthority('system:menu:list')")`）
- `backend/oa-boot/.../config/OpenApiConfig.java`（修改）：文档版本 `v0.3.0`，补充方法级鉴权说明
- `backend/oa-boot/src/test/java/com/oa/boot/service/RbacQueryServiceTest.java`（新建）：菜单树裁剪/排序/按钮排除、完整菜单树、权限合并去重、当前用户上下文、停用/删除用户拒绝（6 个测试）
- `backend/oa-boot/src/test/java/com/oa/boot/security/ActiveUserValidatorTest.java`（新建）：活跃用户通过、停用/不存在/非法 sub 拒绝（2 个测试）
- `frontend/src/api/types.ts`、`session.ts`、`http.ts`、`auth.ts`、`system.ts`、`index.ts`（新建）：统一响应/菜单/用户类型、本地会话存储、Bearer 请求 + 401 单飞刷新、认证与系统菜单 API；删除 `frontend/src/api/.gitkeep`
- `frontend/src/stores/auth.ts`（新建）：认证上下文 Pinia store（会话/用户/权限/菜单/登录/登出/ensureContext/reloadContext/hasPermission）
- `frontend/src/router/menuRegistry.ts`（新建）：动态组件白名单、路径规范化、可导航判断
- `frontend/src/router/dynamicRoutes.ts`（新建）：菜单树 → 动态路由同步/重置
- `frontend/src/router/index.ts`（修改）：静态路由缩减为 `/login`、AppShell 外壳（home/forbidden/404）+ 路由守卫（登录态、上下文加载、动态路由注册、redirect 处理）
- `frontend/src/directives/permission.ts`（新建）：`v-permission` 全局指令与 `usePermission` 组合式函数
- `frontend/src/main.ts`（修改）：注册全局 `permission` 指令
- `frontend/src/layouts/navigation.ts`（修改）：移除硬编码 `shellNavItems`，改为图标注册表、菜单树→侧栏分组与扁平化工具
- `frontend/src/layouts/AppShell.vue`（修改）：动态侧栏分组、真实用户 chip、顶栏退出登录按钮、动态通知跳转逻辑、命令面板 logout 事件
- `frontend/src/layouts/CommandPalette.vue`（修改）：页面命令改为动态菜单，新增退出登录快捷操作
- `frontend/src/views/LoginView.vue`（新建）：Liquid Glass 登录页（账号/密码/错误提示/loading/主题切换）
- `frontend/src/views/ForbiddenView.vue`（新建）：无菜单权限提示、重新同步权限与退出登录
- `frontend/src/views/SystemAccessView.vue`（新建）：`/system/access` 权限演示页（身份/权限集合/动态菜单树/按钮权限演示/真实接口探测结果）
- `frontend/src/views/DashboardView.vue`、`NotFoundView.vue`（修改）：工作台文案与动态入口、404 返回可访问页面
- `docs/API.md`（修改）：补充 `/auth/me`、`/auth/menus`、`/system/menus`、验证链与鉴权说明、代码索引与 Task3.3 验证摘要
- `docs/RBAC.md`（新建）：动态菜单/路由/按钮权限设计、字段约定、白名单、前端流程、安全限制与验证摘要
- `docs/PROGRESS.md`（修改）：更新当前任务状态、验证记录、风险与执行记录

### 关键设计决策

- **权限实时化**：JWT 仍保存 `roles` 声明作展示/排障，但接口权限不再信任 JWT 快照；每次请求通过 `RbacQueryService` 查库生成 `ROLE_<roleCode>` 与 `permission` 权限标识，角色/按钮权限收回、菜单停用/隐藏立即生效（不等待 30 分钟令牌过期）；`ActiveUserValidator` 让用户停用/删除立即 401
- **动态菜单树**：`/auth/menus` 只返回可见目录/菜单并裁剪空目录与孤立节点，按 `sort_order,id` 排序；`/system/menus` 返回全部启用节点（含按钮/隐藏节点）受 `system:menu:list` 保护，用于验证方法级鉴权
- **按钮权限双层防线**：前端 `v-permission` 按 `/auth/me` 权限集合设置 `hidden`/`aria-hidden`/`data-permission-denied`（可逆），并提供 `usePermission`；后端统一 `@PreAuthorize("hasAuthority('...')")`，`SecurityExceptionHandler` 输出统一 HTTP 403 `code=40300` JSON（修复被兜底异常处理器转 500 的隐患）
- **前端动态路由**：静态路由只保留登录/外壳/403/404；守卫在认证后并发拉取 `/auth/me` + `/auth/menus`，将 C 菜单映射为组件白名单页面并 `addRoute('shell', ...)`；首次注册后重解析当前地址；无菜单账号进入 `/forbidden`；退出登录清理会话并移除动态路由
- **前端会话与刷新**：`localStorage['oa.auth.session']` 持久化令牌支持刷新恢复；`http.ts` 在 401 时对 `/auth/refresh` 做单飞刷新并重试一次，刷新令牌一次性轮换；登录/登出接口跳过自动刷新避免误用已消费的刷新令牌
- **组件/图标白名单**：`menuRegistry.ts` 登记 6 个组件键；`navigation.ts` 登记 Lucide 图标名；避免后端数据注入任意动态导入；侧栏与命令面板统一读取 `useAuthStore` 动态菜单；未授权路径不注册路由，直接访问显示 404
- **演示与验证范围**：新增 `/system/access` 权限验证页（真实调用 `GET /system/menus` + 两个演示按钮）；不新增数据库迁移（保持 V2），不写入种子数据（留给 Task10.2）；临时验证数据/脚本/截图全量清理

### 接口一览（Task3.3 新增）

| 方法 | 路径 | 认证 / 权限 | 说明 |
|---|---|---|---|
| GET | `/api/v1/auth/me` | Bearer 登录 | 当前用户资料 + 启用角色 + 权限标识集合 |
| GET | `/api/v1/auth/menus` | Bearer 登录 | 当前用户可见动态菜单树（目录 M + 菜单 C） |
| GET | `/api/v1/system/menus` | Bearer + `system:menu:list` | 全部启用菜单树（含按钮/隐藏节点），受 `@PreAuthorize` 保护 |

详细字段与示例见 `docs/API.md`，前后端约定见 `docs/RBAC.md`。

### 验证命令（PowerShell）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package
cd D:\Project\Java\OA\frontend
npm run type-check
npm run build
# 启动 MySQL/Redis 容器，注入 OA_DB_*/OA_REDIS_*/随机 OA_JWT_SECRET 后以 JDK 25 启动 jar
# 写入临时 RBAC 测试数据（9001/9100+）后：
node .tmp-task33\api-test.mjs      # 15/15 PASS
# 启动 Vite dev server 后：
node .tmp-task33\browser-test.mjs  # 13/13 PASS（Edge headless CDP）
# 验证后清理临时数据/Redis oa:auth:* 键，停止进程，docker compose down，删除 .tmp-task33
```

### 已知风险/待确认

- 已按用户要求完成后停止在 Task3.3，不提前执行 Task3.4（数据权限拦截器）；等待用户回复“批准继续 Task3.4”。
- 全量风险与后续约定见 `docs/RBAC.md` 第 4.4 节及本文件“已知风险”新增条目（localStorage 令牌、多标签页刷新、每请求 DB 查询、组件/图标白名单、隐藏菜单权限含义等）。

---

## Task3.2 执行记录（2026-12-23 22:32）

### 新增/修改文件

- `backend/oa-boot/pom.xml`（修改）：加入 `spring-boot-starter-security`、`spring-boot-starter-oauth2-resource-server`、`spring-boot-starter-data-redis`（仅 `oa-boot` 引入，业务模块保持干净）
- `backend/oa-system/src/main/java/com/oa/system/entity/SysUser.java`、`SysDept.java`、`SysRole.java`（新建）：RBAC 用户/部门/角色实体（普通 POJO、手写 getter/setter，遵循既有 `SysConfig` 风格）
- `backend/oa-system/src/main/java/com/oa/system/mapper/SysUserMapper.java`、`SysDeptMapper.java`、`SysRoleMapper.java`（新建）：MyBatis-Plus `BaseMapper`；`SysRoleMapper.selectRoleCodesByUserId` 使用 `@Select` 联查 `sys_role` + `sys_user_role`，过滤 `r.deleted=0 AND r.status=1` 并按 `sort_order, id` 排序
- `backend/oa-boot/src/main/java/com/oa/boot/config/JwtProperties.java`（新建）：`@ConfigurationProperties(prefix="oa.security.jwt")` record，校验密钥至少 32 字节、TTL 为正且刷新有效期大于访问有效期
- `backend/oa-boot/src/main/java/com/oa/boot/config/SecurityConfig.java`（新建）：`@EnableWebSecurity`、`@EnableMethodSecurity`、无状态 `SecurityFilterChain`、公开白名单、`JwtDecoder`（`NimbusJwtDecoder` HS256 + `DelegatingOAuth2TokenValidator`）、`JwtAuthenticationConverter`、`BCryptPasswordEncoder`、401/403 统一 JSON 处理
- `backend/oa-boot/src/main/java/com/oa/boot/security/JwtTokenService.java`（新建）：Nimbus `MACSigner` 签发 HS256 访问令牌，写入 `iss/sub/iat/exp/jti/username/roles/token_type=access`
- `backend/oa-boot/src/main/java/com/oa/boot/security/TokenStoreService.java`（新建）：刷新令牌 32 字节 `SecureRandom` + Base64URL 不透明串，Redis 只存 SHA-256 hex 摘要键；刷新用 `getAndDelete` 原子一次性消费；登出撤销刷新令牌并按 `jti` 写访问令牌黑名单（TTL=剩余寿命）
- `backend/oa-boot/src/main/java/com/oa/boot/security/AccessTokenValidator.java`（新建）：校验 `token_type=access`、`sub` 为数字、`jti` 非空且未在黑名单
- `backend/oa-boot/src/main/java/com/oa/boot/security/SecurityErrorHandler.java`（新建）：实现 `AuthenticationEntryPoint` 与 `AccessDeniedHandler`，用 Boot 注入的 `JsonMapper` 输出统一 `Result` JSON（401/403）
- `backend/oa-boot/src/main/java/com/oa/boot/service/AuthService.java`（新建）：登录（BCrypt 校验、统一失败提示、更新最后登录时间/IP、加载启用角色）、刷新（一次性消费后重查启用用户与最新角色）、登出
- `backend/oa-boot/src/main/java/com/oa/boot/controller/AuthController.java`（新建）：`POST /api/v1/auth/login`、`/refresh`、`/logout`
- `backend/oa-boot/src/main/java/com/oa/boot/dto/auth/LoginRequest.java`、`RefreshRequest.java`、`LogoutRequest.java`、`AuthTokenResponse.java`、`UserProfile.java`（新建）：带 Jakarta Validation 与 `@Schema` 文档注解的请求/响应 DTO
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`（修改）：注册 `bearerAuth` HTTP Bearer JWT 安全方案，版本升至 `v0.2.0`
- `backend/oa-boot/src/main/java/com/oa/boot/controller/BaselineController.java`（修改）：增加 `@SecurityRequirement(name="bearerAuth")`，接口改为需登录访问
- `backend/oa-boot/src/main/resources/application.yml`（修改）：增加 `spring.data.redis.*`（`OA_REDIS_HOST/PORT/PASSWORD`）与 `oa.security.jwt.*`（`OA_JWT_SECRET/ISSUER/ACCESS_TTL/REFRESH_TTL`）
- `deploy/.env.example`（修改）：新增后端 JWT 配置占位符（不含真实密钥）
- `backend/oa-boot/src/test/java/com/oa/boot/security/JwtTokenServiceTest.java`、`AccessTokenValidatorTest.java`、`TokenStoreServiceTest.java`（新建）：JWT 签发/验签/过期配置、黑名单与声明校验、Redis 摘要键/TTL/轮换/撤销单元测试（共 12 个）
- `docs/API.md`（新建）：认证接口、令牌设计、配置项、错误码、鉴权说明、代码索引与验证摘要
- `docs/PROGRESS.md`（修改）：记录 Task3.2 完成状态、验证结果、设计与风险

### 关键设计决策

- **技术选型**：沿用已批准基线 Java 25 LTS + Spring Boot 4.2.1 + Spring Security 7.2.1 + Spring Data Redis 4.2.1 + Nimbus JOSE JWT 10.9.1 + Jackson 3.1.9；不引入额外 JWT 第三方 starter，使用 Spring Security 自带 OAuth2 Resource Server + Nimbus 手工签发，减少兼容风险
- **令牌策略**：访问令牌 HS256 JWT（默认 30 分钟），刷新令牌 256 位随机不透明串（默认 7 天）；`roles` 声明写入启用角色编码，`JwtAuthenticationConverter` 转换为 `ROLE_<CODE>` 权限并开启 `@EnableMethodSecurity` 供 Task3.3+ 使用；`sub` 为用户 ID、`username` 为 principal 名
- **刷新轮换**：刷新令牌在 Redis 以 SHA-256 摘要为 key（`oa:auth:refresh:<hex>`），值为用户 ID；刷新用 `GETDEL` 原子消费，成功后重查用户状态/逻辑删除标记并重新加载启用角色，旧刷新令牌立即失效；Redis 不保存原始令牌
- **登出注销**：访问令牌黑名单 key `oa:auth:blacklist:<jti>`，TTL 为令牌剩余有效期；刷新令牌按摘要 key 核对归属当前用户后删除；登出接口要求同时携带有效访问令牌与刷新令牌，避免只清客户端缓存导致令牌仍可用
- **登录安全**：BCrypt 校验；账号不存在/密码错误/用户停用或逻辑删除统一返回 401 `用户名或密码错误`，避免账号枚举；仅登录成功更新 `last_login_at`、`last_login_ip`；响应 DTO 不包含密码哈希
- **访问控制**：无状态过滤链禁用 CSRF/formLogin/httpBasic/logout/Session；公开白名单仅健康检查、登录、刷新、OpenAPI/Knife4j 静态资源与 `/error`；原 `/api/v1/baseline` 改为需 Bearer 登录；过滤链 401/403 输出统一 `Result` JSON，不返回 HTML 登录页
- **配置与密钥**：`OA_JWT_SECRET` 至少 32 字节且无默认值，缺失/过短启动失败；`accessTokenTtl` 默认 30m、`refreshTokenTtl` 默认 7d；本地密钥通过环境变量注入，仓库仅保留 `.env.example` 占位符
- **数据库**：V2 无需变更、无新增迁移；测试用临时部门/用户/角色/关联记录与 BCrypt 哈希均为临时生成，验证后全部清理，不写演示种子数据（留给 Task10.2）
- **可观测/文档**：OpenAPI 增加全局 bearer 安全方案，`/api/v1/baseline` 与 `/logout` 标注 `@SecurityRequirement`；`docs/API.md` 给出接口示例、错误码、Redis key 与验证记录

### 接口一览

| 方法 | 路径 | 认证 | 说明 |
|---|---|---|---|
| POST | `/api/v1/auth/login` | 无 | 账号密码登录，返回 accessToken / refreshToken / 用户资料与启用角色 |
| POST | `/api/v1/auth/refresh` | 无（需 refreshToken） | 一次性刷新令牌轮换，返回新令牌对与最新用户资料 |
| POST | `/api/v1/auth/logout` | Bearer | 撤销当前刷新令牌并将当前访问令牌加入黑名单 |
| GET | `/api/v1/health` | 无 | 健康检查（公开） |
| GET | `/api/v1/baseline` | Bearer | 基线状态（由公开收紧为需登录） |

详细请求/响应示例见 `docs/API.md`。

### 验证命令（PowerShell）

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
cd D:\Project\Java\OA\deploy
docker compose up -d --wait --wait-timeout 180 mysql redis

$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B test
.\mvnw.cmd -B -pl oa-boot -am package -DskipTests

# 从 deploy/.env 读取 MYSQL_* / REDIS_* 注入 OA_DB_* / OA_REDIS_*，并设置 >=32 字节随机 OA_JWT_SECRET（不输出密钥）
java -jar oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar
# 使用临时 BCrypt 测试角色/用户执行 HTTP 集成验证（登录→访问→刷新→旧刷新重放→登出→黑名单检查）
# 验证后清理临时数据与 Redis oa:auth:* 键，停止应用，docker compose down，删除临时目录 .tmp-task32
```

### 验证结果摘要

```text
mvnw -B test：
  ✓ 7 模块 BUILD SUCCESS；单元测试 18/18 PASS
    oa-common: GlobalExceptionHandlerTest 5
    oa-boot:   HealthControllerTest 1
               JwtTokenServiceTest 4
               AccessTokenValidatorTest 3
               TokenStoreServiceTest 5

运行环境：
  Java 25.0.5.1 + Spring Boot 4.2.1 + Tomcat 11.0.30，端口 8080
  Started OaApplication in 5.256 seconds
  MySQL 8.4.13 + Redis 7.4.12 容器均 healthy
  Flyway：validated 2 migrations；Schema oa up to date (v2)，无新增迁移

集成验证（verify-auth.ps1，26/26 PASS）：
  ✓ GET /api/v1/health 无令牌 200
  ✓ GET /api/v1/baseline 无令牌 / 伪造令牌 401 统一 JSON（code=40100）
  ✓ GET /v3/api-docs 200，含 bearerAuth 与认证接口路径
  ✓ 错误密码 / 不存在账号 / 停用账号 -> 401 code=40100 "用户名或密码错误"
  ✓ 登录参数校验失败 -> 400 code=40001
  ✓ 登录成功：tokenType=Bearer、HS256 JWT 三段、refreshToken≥43、expiresIn=1800
  ✓ 用户资料正确（id=9001、deptName=总经办、roles=[TASK32_ADMIN]）且响应无 password 字段
  ✓ JWT 声明 iss=oa/sub=9001/username=task32_admin/roles=[TASK32_ADMIN]/token_type=access/jti 非空，exp-iat=1800
  ✓ Redis refresh key=SHA-256 摘要、GET=9001、TTL>604000；不存在以原始 refreshToken 为名的键
  ✓ Bearer 访问 /api/v1/baseline 200（migrationVersion=2）
  ✓ 篡改 JWT 签名 -> 401
  ✓ 刷新成功返回新令牌对（新旧均不同、角色正确）；旧刷新重放 401；旧 refresh key 删除、新 key 存在
  ✓ 新访问令牌访问 baseline 200
  ✓ 未认证登出 -> 401；登出缺 refreshToken -> 400/40001；登出成功 -> 200 "已退出登录"
  ✓ 登出后原 accessToken -> 401；原 refreshToken -> 401
  ✓ Redis blacklist key 存在，TTL 为访问令牌剩余寿命（1600~1800 秒）

动态补充验证：
  ✓ 登录后 sys_user.last_login_at 非空、last_login_ip=127.0.0.1
  ✓ 停用用户后刷新令牌 -> 401 "登录状态已失效，请重新登录"
  ✓ 停用角色后刷新 -> 200 roles=[]；恢复角色后刷新 -> 200 roles=[TASK32_ADMIN]

清理：
  ✓ MySQL sys_dept/sys_user/sys_role/sys_user_role/sys_role_menu 残留行数均为 0
  ✓ Redis oa:auth:* 键数量 0
  ✓ 后台 Java 进程已停止；docker compose down 后 8080/3307/6379 未监听
  ✓ 临时目录 .tmp-task32（脚本/日志/SQL/临时密钥）已删除；命名卷 oa_mysql_data 保留
```

---

## Task3.1 执行记录（2026-12-23 22:08）

### 新增/修改文件

- `backend/oa-boot/src/main/resources/db/migration/V2__init_rbac.sql`（新建）：Flyway V2 认证与 RBAC 表结构
  - `sys_dept`：部门树（`parent_id`、物化祖先路径 `ancestors`、编码唯一、负责人逻辑引用、排序、联系方式、状态/逻辑删除、审计字段）
  - `sys_user`：用户（账号唯一、`password` 哈希、真实姓名/昵称/岗位、`dept_id` 外键、联系方式、头像、状态、最后登录时间与 IP、逻辑删除、审计字段）
  - `sys_role`：角色（名称/编码唯一、`data_scope` 1~4、排序、状态/逻辑删除、审计字段）
  - `sys_menu`：菜单与按钮权限（`menu_type` M/C/F、路由 `path`、组件 `component`、重定向 `redirect`、唯一 `permission`、图标、排序、可见性、状态/逻辑删除、审计字段）
  - `sys_user_role`：用户-角色关联（复合主键 + `role_id` 索引 + 双向 CASCADE 外键）
  - `sys_role_menu`：角色-菜单关联（复合主键 + `menu_id` 索引 + 双向 CASCADE 外键）
- `docs/ER.md`（新建）：Mermaid ER 图、枚举与公共字段约定、六张表字段明细、索引/外键/约束清单、与 Task3.2~3.4/10.2 的衔接、迁移验证口径

### 关键设计决策

- 部门/菜单树使用 `parent_id = 0` 虚拟根，不建自引用外键；`ancestors` 保存不含自身的祖先路径（根 `0`，子部门 `0,1`），供 Task3.4 数据权限按前缀查询子树
- `sys_user.dept_id` 必填且外键 `ON DELETE RESTRICT`（部门下有用户时禁止物理删除）；业务日常走 `deleted=1` 逻辑删除
- 关联表使用复合主键防止重复授权；物理删除用户/角色/菜单时 CASCADE 清理关联，逻辑删除不自动清理，后续查询必须同时过滤启用状态与 `deleted=0`
- `sys_role.data_scope` 用数据库 CHECK 限制为 1~4：1 本人 / 2 本部门 / 3 本部门及下级 / 4 全公司；`sys_menu.menu_type` 限制为 M/C/F，`permission` 非空时唯一
- `password` 预留 `VARCHAR(255)` 以兼容 BCrypt/Argon2；`last_login_ip` 用 `VARCHAR(45)` 兼容 IPv6
- V2 只做结构迁移，不写演示数据；部门/用户/角色/菜单与授权数据留给 Task10.2 统一初始化

### 验证命令（PowerShell）

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
cd D:\Project\Java\OA\deploy
docker compose up -d --wait --wait-timeout 180 mysql

$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean package

# 从 deploy/.env 读取 MYSQL_* 注入 OA_DB_USERNAME / OA_DB_PASSWORD / OA_DB_URL（不输出密码）
java -jar oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar
# 访问 GET /api/v1/health 与 GET /api/v1/baseline；检查日志中 Flyway V2 迁移记录

# 通过 docker exec oa-mysql mysql 查询 information_schema 约束/索引，并执行事务内合法 DML、回滚、级联删除与 5 项负向约束测试
# 二次启动应用验证 Flyway 幂等；随后停止应用、docker compose down、删除临时日志目录 .tmp-task31
```

### 验证结果摘要

```text
mvnw -B clean package：
  ✓ 7 模块 BUILD SUCCESS；单元测试 6/6（oa-common 5 + oa-boot 1）；可执行 Jar 生成成功

Flyway（MySQL 8.4.13，V1 → V2 增量）：
  Migrating schema `oa` to version "2 - init rbac"
  Successfully applied 1 migration to schema `oa`, now at version v2 (execution time 00:00.421s)
  二次启动：Schema `oa` is up to date. No migration necessary.
  flyway_schema_history：V1 success=1、V2 success=1

接口验证：
  GET /api/v1/health   -> 200 code=0 status=UP service=oa
  GET /api/v1/baseline -> 200 code=0 database=MySQL 8.4.13 migrationVersion=2 configCount=1
                           systemName=OA 工作流协同办公系统

结构验证（RBAC 六表）：
  全部 InnoDB + utf8mb4_0900_ai_ci
  PRIMARY KEY 6、业务 UNIQUE 5（dept_code/username/role_code/role_name/permission）
  FOREIGN KEY 5（fk_sys_user_dept RESTRICT；user_role/role_menu 双向 CASCADE）
  CHECK 11（状态/删除/菜单类型/可见性/data_scope 1~4）

业务规则验证（事务内执行后全部 ROLLBACK，六表残留 0 行）：
  两级部门 ancestors=0,1；用户、角色 data_scope=4、目录/菜单/按钮、user_role、role_menu 联合查询
    -> menu_count=3，permissions=test:user:list,test:user:create
  部门子树查询 -> 测试总部、测试研发部
  删除角色 -> sys_user_role=0、sys_role_menu=0、sys_user 仍存在（CASCADE 生效）
  重复 username -> ERROR 1062（uk_sys_user_username）
  data_scope=9 -> ERROR 3819（chk_sys_role_data_scope）
  menu_type='X' -> ERROR 3819（chk_sys_menu_type）
  部门含用户时 DELETE sys_dept -> ERROR 1451（fk_sys_user_dept RESTRICT）
  用户引用不存在部门 -> ERROR 1452（fk_sys_user_dept）

清理：应用进程停止，8080 释放；docker compose down，3307 释放；命名卷 oa_mysql_data 保留 V2；.tmp-task31 已删除
```

---

## Task2.5 执行记录（2026-12-23 21:59）

### 新增/修改文件

- `frontend/src/views/DesignSystemView.vue`（新建）：`/design-system` 设计系统展示页
  - Hero：页面定位、暗/亮主题与玻璃预算说明，快捷入口“体验弹簧弹窗 / 推送 Island 通知”
  - 01 · 设计令牌：10 个品牌色与表面色板、字体/表格数字示例、6 项运行时读取的关键令牌实时值
  - 02 · 材质：GlassSurface 材质舞台，可切换 `regular / strong / subtle`，带鼠标追踪柔光与内高光
  - 03 · 动作：MagneticButton 五种语义、三种尺寸、禁用态、loading 演示与磁吸回弹计数
  - 04 · 标签：FluidTabs 4 个标签（含禁用“归档”），支持点击与方向键切换、面板内容演示
  - 05 · 反馈：SpringModal 审批弹窗（触发点 origin、滚动锁、文本域、提交后成功通知）；ToastIsland 四种语气、折叠、队列 +1、操作流转与清空
  - 06 · 审批：ApprovalCard 两张示例卡片（加急待审批 + 已通过），支持点击选中、批准/驳回/撤回与重置
  - 底部：Motion / Accessibility / Performance 三张约束卡片
- `frontend/src/router/index.ts`（修改）：新增懒加载路由 `/design-system`，`meta.title = '设计系统'`
- `frontend/src/layouts/navigation.ts`（修改）：侧栏与命令面板新增“设计系统 / Design System”导航项（`Palette` 图标与搜索关键词）
- `frontend/src/layouts/AppShell.vue`（修改）：侧栏底部状态文案更新为 `Task2.5 Design System`
- `frontend/src/views/DashboardView.vue`（修改）：更新 Task2.5 说明、能力清单与设计系统入口卡片
- `frontend/src/design-system/ApprovalCard.vue`（修改）：为 `showActions` 增加 `withDefaults` 默认 `true`，修复 Vue 可选 Boolean prop 缺省被转成 `false` 导致默认不显示操作按钮的问题
- `docs/showcase/task-2.5/`（新建）：5 张验证截图 + 1 段交互录屏（见下方“展示产物”）
- `docs/PROGRESS.md`（修改）：记录 Task2.5 完成状态、验证结果与风险

### 设计/交互约定

- 展示页常驻玻璃元素：材质舞台 1 + ApprovalCard 2，叠加上层 App Shell 2 共 5；Modal 打开 7，Toast 出现 6，Modal+Toast 峰值 8；不要继续在展示页增加常驻 GlassSurface
- 页面所有颜色、圆角、阴影、动效均来自 `tokens.css`，静态 grep 确认 `src` 下除 `tokens.css` 外无十六进制颜色/`rgba()`
- `ToastIsland` 仍只由 `AppShell.vue` 挂载一次，展示页只调用 `useToast()` 推送通知
- `ApprovalCard` 缺省 `showActions=true`，需要只读卡片时显式传 `:show-actions="false"`
- 命令面板命令数随 `navigation.ts` 自动更新：当前为 5 个页面 + 主题切换 + 通知预览 = 7 条

### 验证命令（PowerShell）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
cd D:\Project\Java\OA\frontend
pnpm build
# node D:\Project\Java\OA\.tmp-task25\verify-cdp.mjs   # 临时脚本：Vite 5173 + Edge headless 9333，64 项断言 + 5 张截图
# node D:\Project\Java\OA\.tmp-task25\record-cdp.mjs   # 临时脚本：Page.startScreencast 采集 551 帧
# ffmpeg -f concat -safe 0 -i frames.txt -vf "fps=24,scale=1440:900,format=yuv420p" -c:v libx264 -crf 22 -movflags +faststart out.mp4
```

### 验证结果摘要

```text
pnpm build（最终提交态）：
  ✓ 3388 modules transformed.  built in 2.17s
  dist/assets/index-*.css              47.34 kB（gzip 8.58 kB）
  dist/assets/index-*.js              399.16 kB（gzip 137.50 kB）
  dist/assets/DesignSystemView-*.css   15.87 kB（gzip 2.53 kB）
  dist/assets/DesignSystemView-*.js    23.14 kB（gzip 8.81 kB）

Edge headless + CDP：64 PASS / 0 FAIL，shots=5
  路由与导航：/design-system 标题正确；侧栏 5 项、设计系统激活；命令面板 7 条且搜索“设计”唯一命中
  令牌与主题：10 色板、6 项实时令牌值；暗/亮切换、oa-theme 持久化、theme-color/color-scheme 同步
  GlassSurface：regular/strong/subtle 切换；24px 圆角与 blur(24px) saturate(1.8)；鼠标追踪柔光进入/离开
  MagneticButton：主操作计数；磁吸位移与回弹 <0.1px；loading 900ms 自动恢复
  FluidTabs：初始待我审批；点击已处理切换且旧面板隐藏；禁用归档无效；ArrowLeft 返回待我审批
  SpringModal：role=dialog/aria-modal、触发点 origin、焦点进入、oa-scroll-locked、取消/提交与焦点归还
  ToastIsland：info/success/warning/danger(assertive)、折叠/展开、队列 +1、操作流转下一条、关闭与清空
  ApprovalCard：选中、批准→撤回、重置、驳回；操作后通知与状态同步
  backdrop-filter：base=5 / modal=7 / toast=6；峰值 8 以内
  降级与移动端：reduced-motion 原生滚动/动画 none/过渡 0.01ms；390px 无溢出、抽屉 inert 与焦点归还
  运行时：0 console error / 0 runtime exception；桌面无横向溢出
  录屏：551 帧，原始 23.80s，编码后 25.33s / 1440×900 / H.264 / 1.60 MB / 无音频
```

### 展示产物（`docs/showcase/task-2.5/`）

- `01-desktop-dark-full.png`（暗色整页，1425×2590）
- `02-desktop-light-full.png`（亮色整页，1425×2590）
- `03-modal-dark.png`（SpringModal 暗色，1440×1000）
- `04-approval-toast-dark.png`（ApprovalCard + Dynamic Island 通知，1440×1000）
- `05-mobile-dark.png`（390×844 移动端首屏）
- `06-design-system-recording.mp4`（交互录屏，25.33s，1440×900，H.264，1.60 MB）

---

## Task2.4 执行记录（2026-12-23 21:39）

### 新增/修改文件（`frontend/`）

- `src/layouts/AppShell.vue`（重构）：悬浮玻璃 App Shell
  - 侧边栏：`GlassSurface as="aside" radius="card"`，距视口 `var(--space-4)`，宽 248px / 折叠 78px，布局与动效令牌驱动；品牌 `Workflow` 图标、4 个路由导航（图标 + 中文标签 + 英文 hint，激活态蓝色玻璃描边）、底部系统状态卡
  - 顶栏：`GlassSurface as="header" radius="card"`，sticky 悬浮；左侧折叠/展开按钮（`aria-controls`/`aria-expanded`）、面包屑与页面标题；右侧命令面板触发按钮（显示自适应快捷键 `Ctrl K` / `⌘K`）、主题切换按钮（Sun/Moon）、通知预览按钮（铃铛红点）与用户胶囊
  - 环境层：固定低饱和极光（`--env-aurora-1/2/3`）+ 网格线（`--env-grid-line`）+ 24s 缓慢呼吸动画；`prefers-reduced-motion` 下 `animation: none`
  - 响应式：`>1024px` 桌面可折叠；`761~1024px` 自动收成 78px 图标栏且隐藏切换按钮；`<=760px` 侧边栏变悬浮抽屉，打开时加 `nav-scrim`、锁页面滚动、`workspace` 加 `inert`、移除侧栏 `inert/aria-hidden` 并聚焦当前导航，遮罩/Esc 关闭归还焦点；路由变化自动关闭
  - 主题：按钮与命令面板调用 `applyTheme(next, { persist: true })` 写入 `oa-theme`，同步按钮图标与 `aria-label`
  - 通知：顶栏铃铛与命令面板预览共用 `showNotificationPreview()`，向单例 `useToast()` 推送固定 id `approval-preview` 的待审批通知（重复触发替换而非叠加），操作按钮跳转 `/approvals`
  - 全局：`window` 监听 `Ctrl/⌘ + K` 切换命令面板；根节点末尾挂载唯一 `ToastIsland position="top-center"`；保留 `page-fade` 路由过渡与 skip link
- `src/layouts/CommandPalette.vue`（新建）：⌘K 命令面板
  - Reka UI `DialogRoot/Portal/Overlay/Content/Title/Description` + `motion-v` 弹簧展开 + `GlassSurface` 面板；`DialogTitle/Description` 使用 `.sr-only`
  - 命令：4 个页面跳转 + “切换为浅色/深色主题” + “预览通知胶囊”；按 label/description/keywords 实时过滤；空状态提示
  - 键盘：打开自动聚焦输入框；`ArrowUp/ArrowDown` 循环选择、`Enter` 执行、`Esc` / 点击外部关闭；关窗归还焦点到打开前元素；输入框 `role=combobox` + `aria-activedescendant`，列表 `role=listbox` / 选项 `role=option` / `aria-selected`
  - 打开时复用 `lockScroll/unlockScroll`；列表 `max-height: min(480px, 62vh)` 且 `data-lenis-prevent`，避免 Lenis 劫持列表滚动
- `src/layouts/navigation.ts`（新建）：侧边栏与命令面板共用导航定义（路由、标签、英文 hint、Lucide 图标、搜索关键词）
- `src/design-system/theme.ts`（修改）：新增 `syncThemeColorMeta(theme)`，`applyTheme` 时读取 `--bg-dark`/`--bg-light` 令牌值更新唯一的 `meta[name="theme-color"]`
- `frontend/index.html`（修改）：合并为唯一动态 `meta[name="theme-color"]`，首屏内联主题脚本同步写入 `content`
- `src/styles/base.css`（修改）：新增 `html { scrollbar-gutter: stable; }` 解决弹窗锁滚动横向位移；新增全局 `.sr-only`
- `src/design-system/index.ts`（修改）：补充导出 `applyTheme`、`getSystemTheme`、`initTheme`、`isThemeMode`、`resolveTheme`、`THEME_STORAGE_KEY` 与 `ThemeMode`
- `src/views/DashboardView.vue`（修改）：占位文案更新为 Task2.4 App Shell 状态与能力清单

### App Shell 设计约定

- 玻璃层预算：侧边栏 1 + 顶栏 1 = 仪表盘 2；命令面板打开时叠加遮罩 + 面板 = 4；通知胶囊出现时 3；峰值 4 ≤ 8。业务页面禁止私写 `backdrop-filter`，统一复用 `GlassSurface`
- 命令面板快捷键：macOS 显示 `⌘K`，Windows/Linux 显示 `Ctrl K`；两者均响应 `metaKey/ctrlKey + K`
- 主题切换：`oa-theme` 持久化，加载后首屏内联脚本与 `initTheme()` 恢复；`meta[name="theme-color"]` 与 `color-scheme` 同步
- Dynamic Island：`ToastIsland` 位于 `AppShell` 内且全应用只挂载一次，顶栏铃铛/命令面板为 Task2.4 的演示入口，真实推送在 Task6.5 接入
- 可访问性：skip link、激活链接 `aria-current="page"`、命令面板 dialog 语义与列表 combobox 语义、移动端抽屉 `inert` 隔离 + 焦点归还、`prefers-reduced-motion` 关闭环境动画

### 验证命令（PowerShell，在 `D:\Project\Java\OA\frontend` 下）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
pnpm build
# pnpm dev --host 127.0.0.1 --port 5173 --strictPort
# Edge headless（远程调试 9333 + Node 内置 WebSocket CDP）执行 53 项桌面/紧凑/移动端/reduced-motion 断言与截图
```

### 验证结果摘要

```text
pnpm build（最终提交态）：
  ✓ 3385 modules transformed.  built in 1.99s
  dist/assets/index-*.css 35.90 kB（gzip 7.15 kB）
  dist/assets/index-*.js  371.27 kB（gzip 129.13 kB）
  dist/assets/DashboardView-*.css 4.57 kB / *.js 2.89 kB

Edge headless + CDP：53 PASS / 0 FAIL
  结构与材质：侧栏 ASIDE + 顶栏 HEADER 均为 GlassSurface、24px 圆角、blur(24px) saturate(1.8)、距视口 16px
  侧栏：248↔78 折叠/展开、aria-expanded 与文案显隐同步；900px 自动收起且无切换按钮
  主题：切换、oa-theme 持久化、刷新恢复、meta theme-color 与 color-scheme 同步
  ⌘K/命令面板：Ctrl+K 打开并聚焦输入框、6 条命令全部可见、↑↓ 循环、关键词过滤、Enter 跳转 /approvals、空状态、Esc 关闭且归还焦点
  命令动作：命令面板内切换主题、预览通知胶囊均生效
  Dynamic Island：顶栏铃铛与命令面板预览、role=status、固定 id 替换不排队、操作跳转 /approvals 并自动关闭、关闭按钮生效
  移动端：390px 抽屉隐藏（inert/aria-hidden）、打开锁滚动并聚焦导航、workspace inert、遮罩/Esc 关闭归还焦点、导航后自动关闭
  reduced-motion：环境动画 none、过渡降至 0.01ms、命令面板即时可用
  预算与清理：backdrop-filter 峰值 4；无硬编码颜色/rgba（除 tokens.css）；无横向溢出；临时进程/端口/目录均清理
```

---

## Task2.3 执行记录（2026-12-23 21:18）

### 新增依赖（`frontend/package.json`）

| 依赖 | 版本 | 用途 |
| --- | --- | --- |
| `lenis` | 1.3.32（精确锁定） | 页面级阻尼平滑滚动；原生保留嵌套滚动容器与触摸惯性，不接管表格/表单内部滚动 |

### 新增/修改文件（`frontend/`）

- `src/design-system/scroll.ts`（新建）：平滑滚动唯一入口
  - `SMOOTH_SCROLL_DEFAULTS`：`lerp: 0.09`、`wheelMultiplier: 0.9`、`smoothWheel: true`、`syncTouch: false`、`autoRaf: true`、`allowNestedScroll: true`、`respectReducedMotion: true`、`stopInertiaOnNavigate: true`
  - `SMOOTH_SCROLL_MEDIA_QUERY = '(prefers-reduced-motion: reduce)'`、`SCROLL_LOCK_CLASS = 'oa-scroll-locked'`
  - `shouldPreventSmoothScroll(node)`：命中 `data-lenis-prevent*` 属性、`select`、`textarea`、`number/range/date/time/month/week/datetime-local` 输入框、`contenteditable` 或任意 `overflow: auto/scroll` 的可滚动容器时，交给浏览器原生滚动；配合 `allowNestedScroll: true` 双重兜底
  - `initSmoothScroll()`：初始化 Lenis，并监听系统 `prefers-reduced-motion` 的 `change` 事件动态切换；减少动态效果时**完全不创建 Lenis**，直接销毁并移除 `lenis*` class，`html[data-smooth-scroll="native"]`
  - `disposeSmoothScroll()`：移除媒体查询监听、销毁 Lenis、清零滚动锁（HMR 清理）
  - `scrollTo(target, options)`：支持数值 / `top` / `bottom` / CSS 选择器 / Element；Lenis 可用时走 `lenis.scrollTo`，reduce 模式或无 Lenis 时自动降级为原生即时滚动
  - `scrollToTop(immediate = true)`、`resizeSmoothScroll()`、`lockScroll()` / `unlockScroll()`（嵌套计数）、`isScrollLocked()`
- `src/design-system/SpringModal.vue`（修改）：`watch(() => props.open, ..., { immediate: true })` + `onBeforeUnmount` 调用 `lockScroll/unlockScroll`；`.spring-modal__body` 加 `data-lenis-prevent`，长弹窗正文原生滚动、背景锁定
- `src/main.ts`（修改）：导入 `lenis/dist/lenis.css` 与 `initSmoothScroll/disposeSmoothScroll`；`initTheme()` 后调用 `initSmoothScroll()`，并注册 `import.meta.hot.dispose` 清理
- `src/router/index.ts`（修改）：`scrollBehavior` 无 `savedPosition` 时 `scrollToTop(true)` 并返回 `false`；有数值 `savedPosition.top` 时先 `resizeSmoothScroll()` 再 `scrollTo(savedPosition.top, { immediate: true, force: true })` 返回 `false`（适配前进/后退恢复并避免旧页面惯性）
- `src/styles/base.css`（修改）：新增 `html.oa-scroll-locked { overflow: hidden; }` 与 `html[data-smooth-scroll='native'] { scroll-behavior: auto; }`
- `src/design-system/index.ts`（修改）：统一导出 smooth scroll 常量、函数与 `SmoothScrollTargetOptions` 类型
- 临时验证页 `src/views/ScrollProbeView.vue` 与 `/__scroll-probe` 路由仅用于本任务验证，**提交前已删除/还原**

### 滚动与降级约定

- 正常模式：`html[data-smooth-scroll="lenis"]` + Lenis 自调度 rAF；仅接管页面级滚轮，触摸设备保留原生惯性（`syncTouch: false`）
- 减少动态效果：不创建 Lenis，销毁并移除所有 `lenis*` class，原生即时滚动；运行时切换系统偏好会即时创建/销毁并保持滚动锁语义
- 内部滚动：表格滚动区、textarea、select、数字/日期 input、`contenteditable`、任意可滚动容器走原生滚动；`SpringModal` 正文显式 `data-lenis-prevent`
- 弹窗锁背景：`lockScroll/unlockScroll` 嵌套计数 + `html.oa-scroll-locked` + `lenis.stop()/start()`，关闭或卸载时成对释放
- 路由切换：进入新路由即时回顶；后退/前进恢复保存位置前先同步重算 Lenis 高度上限

### 验证命令（PowerShell，在 `D:\Project\Java\OA\frontend` 下）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
pnpm add lenis@1.3.32
pnpm build
# 临时探针：pnpm dev --host 127.0.0.1 --port 5173 --strictPort
# Edge headless（远程调试 9333 + Node 内置 WebSocket CDP）真实派发 mouseWheel 事件执行 41 项断言
```

### 验证结果摘要

```text
pnpm build（最终提交态）：
  ✓ 48 modules transformed.  built in 350ms
  dist/assets/index-*.css 17.53 kB（gzip 4.34 kB）
  dist/assets/index-*.js  135.03 kB（gzip 49.70 kB）

Edge headless + CDP 实时滚轮验证：41 PASS / 0 FAIL
  初始化：data-smooth-scroll=lenis、html.lenis、window.lenis.version=1.3.32
  页面滚轮：deltaY=360 → y=0→53→166→275→324（lerp 0.09 / wheelMultiplier 0.9 渐进阻尼，defaultPrevented=true）
  编程滚动：scrollToTop 即时 0；scrollTo('#probe-anchor') 平滑到达
  内部滚动：表格滚动区/textarea/[data-lenis-prevent] 均 prevented=false，内部滚动且页面 scrollY 不变；select/number input 不劫持（页面按原生行为滚动）
  弹窗：打开后 oa-scroll-locked=true、lenis-stopped、遮罩滚轮页面不动、正文原生滚动；关闭后全部释放并恢复平滑滚轮
  reduced-motion：动态切换销毁 Lenis 且移除 lenis* class，原生滚轮立即生效；弹窗锁与正文滚动仍可用；切回重建 Lenis
  路由：跳转 /dashboard 即时回顶、Lenis 持续、后退恢复离开前位置（expected=267 got=267）
清理：dev server 与 Edge 停止，5173/9333 端口释放；临时探针页、探针路由与临时验证目录已删除
```

---

## Task2.2 执行记录（2026-12-23 21:05）

### 新增依赖（`frontend/package.json`）

| 依赖 | 版本 | 用途 |
| --- | --- | --- |
| `motion-v` | 2.15.0（精确锁定） | Vue 3 弹簧动画：`motion`、`AnimatePresence`、`useMotionValue`、`useSpring`、`useReducedMotion` |
| `reka-ui` | 2.12.0（精确锁定） | 无障碍 Dialog / Tabs 语义、焦点陷阱、Roving Focus 与 Portal |
| `@lucide/vue` | ^1.96.0 | 线性图标；替代已弃用的 `lucide-vue-next@1.0.0` |
| `@vueuse/core` | ^15.1.0 | 工具集（Reka UI 依赖，显式声明锁定） |

### 新增/修改文件（`frontend/src/design-system/`）

- `tokens.css`（修改）：补充 `--accent-blue-deep-2: #0a5fe6`；暗/亮主题均新增 `--surface-selected`（暗 `#22222a` / 亮 `#ffffff`）与 `--glass-glow-color`（暗 `rgba(255,255,255,0.16)` / 亮 `rgba(10,132,255,0.1)`）
- `motion.ts`（新建）：`springPresets`（`press 400/28`、`modal 420/34/0.9`、`toast 480/30/0.8`、`tab 380/32`）与 `SpringPresetName`
- `modal-origin.ts`（新建）：`ModalOrigin`、`getPointerOrigin(event)` 取触发点视口坐标
- `tabs.ts`（新建）：`FluidTabItem` 类型（`value/label/icon/badge/disabled`）
- `approval.ts`（新建）：`ApprovalStatus`（`pending/approved/rejected/withdrawn`）、`ApprovalPriority`（`normal/urgent`）、`ApprovalCardProps`
- `toast.ts`（新建）：全局单例 `toasts` 与 `useToast()`（`push/dismiss/clear`）；`ToastTone`、`ToastInput`、`ToastItem`；同 id 替换、`duration: 0` 不自动消失、默认 id 自增
- `GlassSurface.vue`（新建）：Liquid Glass 统一外壳；`as/variant(regular|strong|subtle)/radius(sm~pill)/padding/blur/interactive/glow`；`--glass-fallback-bg` 降级底色、`--glass-inner-highlight` 内高光；`interactive` 悬停 `translateY(var(--hover-lift))` + 阴影扩散；`glow` 通过 pointermove 写入 `--pointer-x/--pointer-y` 实现鼠标追踪径向柔光；`prefers-reduced-motion` 取消过渡与位移
- `MagneticButton.vue`（新建）：`motion.button`；`variant(primary|secondary|ghost|danger|danger-ghost)`、`size(sm|md|lg)`、`loading/disabled/block/iconOnly/magnetic/strength`；`while-press` `scale 0.97` + `springPresets.press`；pointermove 弹簧磁吸（强度 ±strength，触屏与 reduced-motion 不启用）；pointerleave/blur/禁用时回弹归位；loading 显示 spinner 并 `aria-busy`
- `SpringModal.vue`（新建）：Reka `DialogRoot/Portal/Overlay/Content/Title/Description` + `motion`；`v-model:open`、`title/description/size(sm|md|lg)/origin/closeOnOverlay/closeOnEsc/showClose` 与 `footer` 插槽；从 `origin` 计算 `transform-origin` 弹簧展开；`forceMount` 保留退出动画，关闭态 `inert` + `aria-hidden` + overlay/panel `pointer-events: none`；支持 Esc / 遮罩 / 关闭按钮关闭；reduced-motion 时长归零
- `FluidTabs.vue`（新建）：Reka `TabsRoot/List/Trigger/Indicator/Content`；`v-model`、`items: FluidTabItem[]`、`defaultValue/ariaLabel/stretch/size(sm|md)`、动态具名插槽 `#panel-<value>`；`TabsIndicator` 读取 `--reka-tabs-indicator-size/thickness/position` 弹簧滑动；`unmountOnHide=false` 保留面板 DOM；支持方向键、禁用项跳过与 reduced-motion 降级
- `ToastIsland.vue`（新建）：`Teleport` + `AnimatePresence` + `GlassSurface`；`position(top-center|top-right)`、`defaultDuration`；从 `useToast` 单例读取队首，`+N` 队列徽标、悬停/焦点暂停计时、可点击展开/收起详情与操作按钮；tone 图标与 `role=status/alert`；条目退出后再进入下一条
- `ApprovalCard.vue`（新建）：审批卡片；`GlassSurface` 外壳；展示申请人头像/部门/时间、状态徽章（待审批/已通过/已驳回/已撤回）、加急标记、标题/单据类型/摘要/金额/标签/编号；`showActions` 时待审批默认显示驳回/批准按钮（`@click.stop` 防冒泡），支持 `actions` 插槽与已通过默认撤回；`clickable` 支持点击/Enter/Space 选择；事件 `action`、`update:status`、`select`
- `index.ts`（新建）：统一导出 6 个组件、`useToast`、`springPresets`、`getPointerOrigin` 与全部类型
- 临时验证页 `src/views/DesignSystemProbeView.vue` 与 `/__design-probe` 路由仅用于本任务验证，**提交前已删除/还原**

### 组件设计约定

- 所有颜色、圆角、阴影、缓动均引用 `tokens.css`，组件内无硬编码颜色/rgba（静态 grep 确认）；仅对语义色使用 `color-mix()` 生成描边/阴影
- 动效遵循总纲 §3.3：按钮按压 `scale 0.97` + spring `400/28`；弹窗从触发点展开；通知为顶部 Dynamic Island 胶囊展开；全部组件在 `prefers-reduced-motion` 下关闭位移/磁吸并将时长归零
- 交互语义交给 Reka UI，键盘可达：Modal 焦点陷阱与 Esc 关闭、Tabs 方向键 roving focus、Toast 操作/关闭按钮可聚焦、ApprovalCard 可点击模式支持 Enter/Space
- 本任务为纯前端组件库建设，不需要启动后端或 Docker

### 验证命令（PowerShell，在 `D:\Project\Java\OA\frontend` 下）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
pnpm add motion-v@2.15.0 reka-ui@2.12.0 @vueuse/core@latest
pnpm remove lucide-vue-next
pnpm add @lucide/vue@latest
pnpm build
# 临时探针：pnpm dev --host 127.0.0.1 --port 5173 --strictPort
# Edge headless（远程调试 9333 + Node 内置 WebSocket CDP）实时执行 36 项交互断言、6 项 reduced-motion 断言与 light/dark 截图
```

### 验证结果摘要

```text
pnpm build（探针路由存在时）：
  ✓ 3381 modules transformed.  built in 2.38s
  DesignSystemProbeView-*.css 23.55 kB | *.js 256.06 kB（含 motion-v / reka-ui / @lucide/vue）
pnpm build（最终提交态）：
  ✓ 45 modules transformed.  built in 229ms
  dist/assets/index-*.css 16.94 kB（gzip 4.14 kB）
  dist/assets/index-*.js  108.27 kB（gzip 42.17 kB）

Edge headless + CDP 实时交互探针：36 PASS / 0 FAIL
  GlassSurface：渲染 13 个实例，regular/strong/subtle/no-blur 样式生效
  MagneticButton：点击 +1；disabled/loading 拦截（aria-busy=true）；pointermove transform 生效；pointerleave 回弹至 transform:none
  FluidTabs：初始 active；点击切换到待办审批且面板内容同步；指示器测量 --reka-tabs-indicator-size；禁用项忽略；ArrowRight 切到已归档；可恢复
  SpringModal：从 (860,420) 展开并写入 transform-origin；焦点进入弹窗；遮罩 open；Esc/关闭按钮/遮罩点击均可关闭；关闭后 data-state=closed、aria-hidden=true、inert 且 elementFromPoint 命中底层按钮
  ToastIsland：推送显示、role=status、自动展开详情、+1 队列、操作触发并流转到“已批准并流转”、关闭清空、duration=50 自动消失
  ApprovalCard：待审批/加急/¥ 12,860 渲染；点击卡片 select +1；批准后状态“已通过”且不冒泡；撤回后“已撤回”

prefers-reduced-motion: reduce 模拟：6 PASS / 0 FAIL
  磁吸禁用；Modal 立即开/关；Toast 立即显示/关闭；探针 meta 显示 reduced-motion

light/dark 截图检查：GlassSurface、MagneticButton、FluidTabs、SpringModal、ToastIsland、ApprovalCard 双主题正常
清理：dev server 停止、Edge 退出、5173/9333 释放；临时探针页、路由与临时目录已删除；git diff 确认 router 已还原
```

---

## Task2.1 执行记录（2026-12-23 20:41）

### 新增/修改文件（`frontend/`）

- `src/design-system/tokens.css`（新建，删除 `.gitkeep`）：设计令牌单一来源
  - 基础色：`--bg-dark #0A0A0C`、`--bg-dark-2 #111114`、`--bg-light #F5F5F7`、`--accent-blue #0A84FF`、`--accent-green #30D158`、`--accent-amber #FF9F0A`、`--accent-red #FF453A`
  - 暗/亮主题：`--bg-base/-elevated/-subtle/-muted/-inset`、`--surface-card/-content/-control/-hover/-active/-inverse`、`--text-primary/-secondary/-tertiary/-quaternary/-inverse/-on-accent`、`--border-subtle/-default/-strong/-accent`、语义色 `--success/-warning/-danger` 及 `-ink/-soft`、`--focus-ring`、`--selection-bg`、`--overlay-scrim`
  - Liquid Glass：`--glass-bg`、`--glass-bg-strong/-subtle`、`--glass-border/-strong`、`--glass-blur: blur(24px) saturate(180%)`、`--glass-inner-highlight`、`--glass-shadow`、`--glass-shadow-float`、`--glass-fallback-bg`；`@supports not (backdrop-filter)` 时 `--glass-blur: none`
  - 圆角：`--radius-xs 8px` / `--radius-sm 12px` / `--radius-md 16px` / `--radius-lg 20px` / `--radius-card 24px` / `--radius-xl 32px` / `--radius-2xl 40px` / `--radius-pill 999px` / `--radius-circle 50%`
  - 字体：`--font-sans`、`--font-display`、`--font-mono`；`--font-size-xs~4xl`；`--line-height-none~relaxed`；`--font-weight-regular~bold`；`--letter-spacing-tighter~caps`
  - 动效：`--duration-instant~ambient`、`--ease-standard/out/in/spring/spring-soft`、弹簧参数 `--spring-stiffness 400` / `--spring-damping 28` / `--spring-mass 1`、`--press-scale 0.97`、`--hover-lift -2px`、`--motion-enter-y 6px`、常用 `--transition-*` 组合；`prefers-reduced-motion: reduce` 下缩短时长并取消位移/过渡
  - 辅助令牌：间距 `--space-0~16`、布局宽度/内容最大宽度、模糊 `--blur-sm~xl`、层级 `--z-base~skip-link`、阴影 `--shadow-xs~lg`、环境极光色 `--env-aurora-1~3` / `--env-grid-line` / `--env-noise-opacity`
- `src/design-system/theme.ts`（新建）：`ThemeMode`、`THEME_STORAGE_KEY = 'oa-theme'`、`isThemeMode`、`getSystemTheme`、`resolveTheme`、`applyTheme(theme, { persist })`、`initTheme`
- `index.html`：`<head>` 增加首屏主题初始化内联脚本（避免亮/暗闪烁），补充暗/亮双 `meta[name="theme-color"]`
- `src/main.ts`：先导入 `tokens.css` 再导入 `base.css`，挂载前调用 `initTheme()`
- `src/styles/base.css`：改为令牌驱动的最小重置（字体、背景、文字色、选区、焦点环、滚动条配色、reduced-motion 全局降级）
- `src/layouts/AppShell.vue`：沿用 Task1.3 占位结构，样式全部改用设计令牌（侧栏使用玻璃变量与降级底色、布局/圆角/阴影/层级/动效令牌、侧栏脚标更新为“Task2.1 设计令牌”）
- `src/views/DashboardView.vue`：占位文案更新为 Task2.1 设计令牌状态与接入清单，样式全部令牌化
- `src/views/PlaceholderView.vue`、`src/views/NotFoundView.vue`：占位页与 404 样式全部令牌化，去除硬编码颜色/圆角

### 主题与令牌设计说明

- 主题切换契约：`<html data-theme="dark|light">`；`:root` 兜底暗色，`:root[data-theme='light']` 覆盖亮色；同时设置 `color-scheme` 使原生控件/滚动条跟随主题
- `index.html` 内联脚本在 CSS/JS 加载前计算主题并写入 DOM，消除首屏主题闪烁；`theme.ts` 的 `initTheme()` 在应用启动时复用同一逻辑（`oa-theme` 本地存储优先，否则跟随系统）
- 明确效率底线：表格/表单/正文使用 `--surface-content/-control` 实色或高不透明底；玻璃仅用于悬浮层且同一视口限制数量；令牌文件头部已写入使用约定
- 本任务为纯前端任务，不需要启动后端或 Docker

### 验证命令（PowerShell，在 `D:\Project\Java\OA\frontend` 下）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
pnpm build
pnpm dev --host 127.0.0.1
# Edge headless（独立 profile）分别以默认浅色与 --force-dark-mode 访问 /dashboard、/approvals、/not-exist 截图验证
```

### 验证结果摘要

```text
pnpm build => vue-tsc -b && vite build 通过
vite v8.4.5 building client environment for production...
✓ 45 modules transformed.
dist/index.html                        1.33 kB │ gzip:  0.71 kB
dist/assets/index-*.css               16.81 kB │ gzip:  4.11 kB
dist/assets/index-*.js               108.27 kB │ gzip: 42.18 kB
✓ built in 429ms

Edge headless 1440×900：
  默认系统浅色 -> <html lang="zh-CN" data-theme="light" style="color-scheme: light;">，/dashboard 浅色正常
  --force-dark-mode -> <html lang="zh-CN" data-theme="dark" style="color-scheme: dark;">，/dashboard、/approvals 暗色正常
  /not-exist -> App Shell 内 404 浅色正常
  静态扫描：frontend/src 下除 design-system/tokens.css 外无硬编码 #hex / rgba()
  验证后停止 dev server，5173 端口已释放；临时验证目录已清理
```

---

## Task1.5 执行记录（2026-12-23 20:33）

### 接入依赖（实测版本）

| 组件 | 依赖 / 版本 |
| --- | --- |
| MyBatis-Plus | `mybatis-plus-spring-boot4-starter` 3.5.19（BOM 管理）+ `mybatis-plus-jsqlparser` 3.5.19（jsqlparser 5.4） |
| Flyway | `spring-boot-starter-flyway` + `flyway-mysql` 12.11.0（Spring Boot 4.2.1 BOM 管理） |
| MySQL 驱动 | `mysql-connector-j` 26.10.0（runtime） |
| Knife4j | `knife4j-openapi3-boot4-spring-boot-starter` 5.0.0（含 springdoc 3.3.0、swagger-core 3.0.0） |
| 参数校验 | `spring-boot-starter-validation`（Hibernate Validator 9.1.6.Final） |
| 公共模块依赖 | `spring-webmvc`、`jakarta.servlet-api`（provided）、`jakarta.validation-api`、`slf4j-api`、`spring-boot-starter-test`（test） |

### 新增/修改文件

- `backend/pom.xml`：新增 MyBatis-Plus BOM import 与 `knife4j.version=5.0.0`
- `backend/oa-common/pom.xml`：新增统一返回/全局异常所需依赖
- `backend/oa-system/pom.xml`：新增 `mybatis-plus-spring-boot4-starter`
- `backend/oa-boot/pom.xml`：新增 validation、flyway starter、flyway-mysql、mysql-connector-j、mybatis-plus-jsqlparser、knife4j boot4 starter
- `backend/oa-common/src/main/java/com/oa/common/api/Result.java`：统一返回体 `Result<T>`
- `backend/oa-common/src/main/java/com/oa/common/api/ResultCode.java`：业务状态码枚举（0 成功；5 位错误码映射 HTTP 状态）
- `backend/oa-common/src/main/java/com/oa/common/exception/BusinessException.java`：业务异常
- `backend/oa-common/src/main/java/com/oa/common/exception/GlobalExceptionHandler.java`：全局异常处理器
- `backend/oa-common/src/test/java/com/oa/common/exception/GlobalExceptionHandlerTest.java`：异常处理器单元测试（5 个用例）
- `backend/oa-system/src/main/java/com/oa/system/entity/SysConfig.java`：系统参数实体（映射 `sys_config`）
- `backend/oa-system/src/main/java/com/oa/system/mapper/SysConfigMapper.java`：MyBatis-Plus BaseMapper
- `backend/oa-boot/src/main/java/com/oa/boot/config/MybatisPlusConfig.java`：Mapper 扫描 + MySQL 分页拦截器
- `backend/oa-boot/src/main/java/com/oa/boot/config/OpenApiConfig.java`：OpenAPI 元信息配置
- `backend/oa-boot/src/main/java/com/oa/boot/controller/BaselineController.java`：`GET /api/v1/baseline` 基线验证接口
- `backend/oa-boot/src/main/java/com/oa/boot/controller/HealthController.java`：改为返回 `Result<HealthResponse>`，补充 OpenAPI 注解
- `backend/oa-boot/src/main/resources/application.yml`：数据源（默认 127.0.0.1:3307/oa，密码由 `OA_DB_PASSWORD` 注入）、Flyway、MyBatis-Plus、springdoc/Knife4j 配置
- `backend/oa-boot/src/main/resources/db/migration/V1__init_baseline.sql`：创建 `sys_config` 并初始化 `system.name`
- `backend/oa-boot/src/test/java/com/oa/boot/controller/HealthControllerTest.java`：适配统一 `Result` 返回
- `docs/BASELINE_VERIFICATION.md`：Task1.5 基线接入验证报告

### 验证结果摘要

```text
mvnw -B clean test  => 7 modules BUILD SUCCESS；tests 6/6（oa-common 5 + oa-boot 1）
mvnw -B -DskipTests package => BUILD SUCCESS

Flyway 首次启动：
  Migrating schema `oa` to version "1 - init baseline"
  Successfully applied 1 migration to schema `oa`, now at version v1 (00:00.067s)
Flyway 二次启动：
  Schema `oa` is up to date. No migration necessary.

GET /api/v1/health   -> 200 {"code":0,"message":"操作成功","data":{"status":"UP","service":"oa",...}}
GET /api/v1/baseline -> 200 {"code":0,"message":"操作成功","data":{"status":"UP","application":"oa","database":"MySQL 8.4.13","migrationVersion":"1","configCount":1,"systemName":"OA 工作流协同办公系统"}}
GET /v3/api-docs     -> 200 title=OA 工作流协同办公系统 API version=v0.1.0 paths=/api/v1/health, /api/v1/baseline
GET /doc.html        -> 200 Content-Type=text/html（Knife4j 5 UI）
GET /api/v1/not-exists -> 404 {"code":40400,"message":"请求的资源不存在","data":null,...}
POST /api/v1/health  -> 405 {"code":40500,"message":"不支持的请求方法: POST","data":null,...}

MySQL: flyway_schema_history 1 条成功记录（version=1, script=V1__init_baseline.sql, success=1）
MySQL tables: flyway_schema_history, sys_config
sys_config: id=1, system.name = OA 工作流协同办公系统
```

---

## Task1.4 执行记录（2026-12-23 20:13）

### 服务与镜像版本

| 服务 | 镜像 | 宿主机端口 | 说明 |
| --- | --- | --- | --- |
| MySQL | `mysql:8.4.13`（8.4 LTS，2026-12-22 发布） | `${MYSQL_PORT:-3307}` → 3306 | 避开本机 MySQL80 占用的 3306；`utf8mb4` / `utf8mb4_0900_ai_ci` |
| Redis | `redis:7.4.12-alpine`（7.4 最新补丁，2026-12-19） | `${REDIS_PORT:-6379}` → 6379 | `--appendonly yes` + 密码认证（`--requirepass`） |
| MinIO | `pgsty/minio:RELEASE.2026-08-04T00-00-00Z` | `${MINIO_API_PORT:-9000}` → 9000；`${MINIO_CONSOLE_PORT:-9001}` → 9001 | 官方社区镜像已停更（见已知风险），采用社区维护构建；控制台启用 |

### 新增/修改文件（`deploy/`）

- `deploy/docker-compose.yml`：Compose Spec（`name: oa`），定义 `mysql`、`redis`、`minio` 三个服务，共用 bridge 网络 `oa-net`，命名卷 `mysql_data` / `redis_data` / `minio_data`，全部配置健康检查与 `restart: unless-stopped`
- `deploy/.env.example`：环境变量模板（端口、库名、用户、密码占位符；不含任何真实密钥）
- 删除 `deploy/.gitkeep`
- 本地生成 `deploy/.env`（随机开发密码，已被 `.gitignore` 的 `.env` 规则忽略，未提交）

### Compose 设计要点

- 所有敏感变量用 `${VAR:?...}` 必填校验，未配置 `deploy/.env` 时明确报错，不在仓库中写默认密码
- MySQL：`MYSQL_ROOT_PASSWORD` / `MYSQL_PASSWORD` / `MYSQL_DATABASE` / `MYSQL_USER` 初始化，`command` 显式指定 `--character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci`
- Redis：`--appendonly yes` 开启 AOF 持久化；`REDISCLI_AUTH` 供容器内健康检查 `redis-cli ping` 使用；未认证连接返回 `NOAUTH`
- MinIO：`MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD`，启动命令 `server /data --console-address ":9001"`；健康检查 `curl -fsS http://127.0.0.1:9000/minio/health/live`
- 健康检查参数：MySQL `start_period: 30s`，Redis `10s`，MinIO `15s`，`interval: 10s` / `timeout: 5s`

### 执行/验证命令（PowerShell，在 `D:\Project\Java\OA\deploy` 下）

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
# 首次：复制模板并填写密码（本次已生成并使用随机开发密码）
# Copy-Item .env.example .env
docker compose config --quiet
docker compose up -d --wait --wait-timeout 240
docker compose ps
# MySQL 宿主机验证（密码从 .env 读取，不在此明文记录）
mysql --protocol=TCP -h 127.0.0.1 -P 3307 -u oa -p -D oa -e "SELECT VERSION(); SHOW TABLES;"
docker exec oa-redis redis-cli ping
docker exec oa-minio sh -c 'mc alias set local http://127.0.0.1:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" && mc mb local/oa-verify && mc rb local/oa-verify'
docker compose down
```

### 验证输出摘要

```text
NAME       IMAGE                                      STATUS                    PORTS
oa-minio   pgsty/minio:RELEASE.2026-08-04T00-00-00Z   Up (healthy)              0.0.0.0:9000-9001->9000-9001/tcp
oa-mysql   mysql:8.4.13                               Up (healthy)              0.0.0.0:3307->3306/tcp
oa-redis   redis:7.4.12-alpine                        Up (healthy)              0.0.0.0:6379->6379/tcp

MySQL: 8.4.13 | utf8mb4 | utf8mb4_0900_ai_ci | db=oa
Redis: PONG | appendonly=yes | 未认证 => NOAUTH Authentication required.
MinIO: /minio/health/live => HTTP 200 | console / => HTTP 200 | mc create/list/remove bucket => MINIO_MC_OK
验证后已 docker compose down：容器/网络已移除，端口 3307/6379/9000/9001 已释放；命名卷 oa_mysql_data / oa_redis_data / oa_minio_data 保留
```

---

## Task1.3 执行记录（2026-12-23 20:03）

### 技术版本（实测）

| 项目 | 版本 |
| --- | --- |
| Node | v24.15.0（`C:\Program Files\nodejs`） |
| 包管理 | pnpm 9.15.9（`packageManager` 已锁定） |
| Vue | 3.5.48 |
| Vue Router | 5.7.6（`createRouter` + `createWebHistory`） |
| Pinia | 4.1.1（`@vue/devtools-api` 8.2.1） |
| Vite | 8.4.5（`@vitejs/plugin-vue` 6.1.2） |
| TypeScript / 类型检查 | 6.0.3 / vue-tsc 3.4.4（与 create-vite vue-ts 模板一致；未用 TS 7） |

### 新增/修改文件（`frontend/`）

- `package.json`、`pnpm-lock.yaml`：依赖与脚本（`dev` / `build` / `preview` / `type-check`）
- `index.html`、`public/favicon.svg`：入口 HTML（中文标题“OA 协同办公”）与站点图标
- `vite.config.ts`：Vite + Vue 插件；`@` 别名指向 `src/`；开发端口 5173（`strictPort`）；`/api` 代理到 `http://localhost:8080`
- `tsconfig.json`、`tsconfig.app.json`、`tsconfig.node.json`：TypeScript 6 项目引用配置（严格模式、`@/*` 路径映射）
- `src/main.ts`：创建 Vue 应用，挂载 Pinia、Router 与 `styles/base.css`
- `src/App.vue`：根组件（`<RouterView />`）
- `src/styles/base.css`：Task1.3 最小重置与页面底色（完整设计令牌待 Task2.1）
- `src/stores/app.ts`：`useAppStore`（`sidebarCollapsed` + `toggleSidebar`，验证 Pinia 已挂载）
- `src/router/index.ts`：根路由挂载 `AppShell`，`/` 重定向 `/dashboard`；子路由 `/dashboard`、`/approvals`、`/applications`、`/collaboration` 及 404 兜底
- `src/layouts/AppShell.vue`：悬浮侧边栏 + 顶栏 + 主内容区占位（导航高亮、顶栏标题、侧边栏折叠、响应式与 `prefers-reduced-motion` 降级）
- `src/views/DashboardView.vue`：工作台占位页（骨架验证清单、3 个统计占位卡、后续模块入口）
- `src/views/PlaceholderView.vue`：审批中心 / 业务单据 / 协同办公共用占位页（路由 `props` 传入标题与说明）
- `src/views/NotFoundView.vue`：404 占位页
- 删除 `src/layouts`、`src/views`、`src/stores`、`src/router` 下的 `.gitkeep`；`src/api`、`src/design-system` 仍为空目录保留 `.gitkeep`

### 验证命令（PowerShell，在 `D:\Project\Java\OA\frontend` 下）

```powershell
$env:PATH = 'C:\Program Files\nodejs;C:\Users\XieYufeng\AppData\Roaming\npm;' + $env:PATH
pnpm install
pnpm build
pnpm dev
# 浏览器访问 http://localhost:5173/dashboard
```

### 验证输出摘要

```text
> oa-frontend@0.1.0 build D:\Project\Java\OA\frontend
> vue-tsc -b && vite build

vite v8.4.5 building client environment for production...
✓ 43 modules transformed.
dist/index.html                  0.58 kB │ gzip:  0.37 kB
dist/assets/index-*.js         107.80 kB │ gzip: 41.98 kB
✓ built in 258ms
```

开发服务器：

```text
VITE v8.4.5  ready in 684 ms
➜  Local:   http://127.0.0.1:5173/
```

浏览器（Edge headless）验证：

- `/dashboard`：显示“前端骨架已就绪”“App Shell 占位”“Task1.3 骨架占位”“骨架验证清单”等；截图确认侧边栏、顶栏、主内容区布局正常
- `/approvals` → 标题“审批中心”；`/applications` → 标题“业务单据”；`/collaboration` → 标题“协同办公”；三者均渲染在 App Shell 内
- `/not-a-page` → App Shell 内显示 404“页面未找到”
- 验证后已停止 Vite 进程，5173 端口已释放；`node_modules/`、`dist/`、`vite` 临时文件均未提交

---

## Task1.2 执行记录（2026-12-23 18:50）

### 技术版本（实测）

| 项目 | 版本 |
| --- | --- |
| JDK | Eclipse Temurin 25.0.5.1+2 LTS（`D:\Tools\Java\jdk-25.0.5.1+2`，即全局 `JAVA_HOME`） |
| Spring Boot | 4.2.1（`spring-boot-starter-parent`） |
| Maven | Apache Maven 3.9.16（项目内 Maven Wrapper 3.3.4，only-script 模式） |
| 内嵌容器 | Apache Tomcat 11.0.30（`spring-boot-starter-webmvc` 自带） |
| 单元测试 | JUnit 6（`spring-boot-starter-test`），1/1 通过 |

### 新增文件

- `backend/pom.xml`：父工程 `com.oa:oa-parent:0.1.0-SNAPSHOT`（packaging=pom），继承 `spring-boot-starter-parent:4.2.1`，`java.version=25`，统一管理内部模块版本
- `backend/mvnw`、`backend/mvnw.cmd`、`backend/.mvn/wrapper/maven-wrapper.properties`：Maven Wrapper（固定 Maven 3.9.16）
- 6 个模块 `pom.xml`：`oa-common`、`oa-system`、`oa-workflow`、`oa-business`、`oa-collaboration`、`oa-boot`
- 5 个业务/公共模块占位 `package-info.java`：`com.oa.common` / `com.oa.system` / `com.oa.workflow` / `com.oa.business` / `com.oa.collaboration`
- `backend/oa-boot/src/main/java/com/oa/OaApplication.java`：启动类（`@SpringBootApplication`，包 `com.oa`，自动扫描 `com.oa.*`）
- `backend/oa-boot/src/main/java/com/oa/boot/controller/HealthController.java`：`GET /api/v1/health`，返回 `HealthResponse(status, service, timestamp)`
- `backend/oa-boot/src/main/resources/application.yml`：`server.port=8080`、`spring.application.name=oa`
- `backend/oa-boot/src/test/java/com/oa/boot/controller/HealthControllerTest.java`：健康检查单元测试
- 删除 6 个模块目录下的占位 `.gitkeep`

### 模块依赖关系

```text
oa-boot
 ├─ oa-common
 ├─ oa-system        → oa-common
 ├─ oa-workflow      → oa-common
 ├─ oa-business      → oa-common, oa-workflow
 └─ oa-collaboration → oa-common
```

### 构建与验证命令（PowerShell，在 `D:\Project\Java\OA\backend` 下）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'   # 本会话已默认指向该目录，显式声明更稳妥
.\mvnw.cmd -v
.\mvnw.cmd -B clean package
& 'D:\Tools\Java\jdk-25.0.5.1+2\bin\java.exe' -jar .\oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar
Invoke-WebRequest -Uri 'http://localhost:8080/api/v1/health' -UseBasicParsing
```

### 构建输出摘要

```text
[INFO] Reactor Summary for oa-parent 0.1.0-SNAPSHOT:
[INFO] oa-parent .......................................... SUCCESS
[INFO] oa-common .......................................... SUCCESS
[INFO] oa-system .......................................... SUCCESS
[INFO] oa-workflow ........................................ SUCCESS
[INFO] oa-business ........................................ SUCCESS
[INFO] oa-collaboration ................................... SUCCESS
[INFO] oa-boot ............................................ SUCCESS
[INFO] BUILD SUCCESS
```

启动日志摘要：

```text
:: Spring Boot ::                (v4.2.1)
Starting OaApplication v0.1.0-SNAPSHOT using Java 25.0.5.1 ...
Tomcat initialized with port 8080 (http)
Starting Servlet engine: [Apache Tomcat/11.0.30]
Tomcat started on port 8080 (http) with context path '/'
Started OaApplication in 1.574 seconds (process running for 1.96)
```

健康检查响应：

```http
GET http://localhost:8080/api/v1/health
HTTP 200
{"status":"UP","service":"oa","timestamp":"2026-12-23T10:49:26.777999200Z"}
```

---

## 环境决策记录

### 2026-12-23 技术基线升级（最终，经用户批准）

- 用户决定采用 2026-12 主流基线，替换原总纲中 2023 年的版本：
  - Java 17 → **Java 25 LTS（Eclipse Temurin 25.0.5.1+2）**，直接使用全局 `JAVA_HOME=D:\Tools\Java\jdk-25.0.5.1+2`，不额外安装 JDK
  - Spring Boot 3.2.x → **4.2.1**（Spring Framework 7 / Spring Security 7 / Jackson 3 / JUnit 6）
  - MyBatis-Plus 3.5.x → **3.5.19**（`mybatis-plus-spring-boot4-starter`）
  - Flowable 7.0.x → **8.0.0**（Spring Boot 4 / Spring Framework 7 / Jackson 3）
  - Knife4j → **5.0.0**（`knife4j-openapi3-boot4-spring-boot-starter`）
  - Maven 3.9.9 → 项目内 **Maven Wrapper 3.9.16**
  - 前端版本下限：Node 24 LTS、pnpm 9+、Vue 3.5+、Vite 8+
- 原回退规则（Spring Boot 2.7.18 + Flowable 6.8.0）作废；新回退规则：若 Task4.1 实测 Flowable 8.0.0 与 Spring Boot 4.2.1 不兼容，经用户批准后回退 Spring Boot 4.1.4 并记录。
- 之前为旧基线临时安装的便携 Temurin 17（`D:\Tools\Java\jdk-17.0.21.1+2`）已按用户要求删除；`D:\Tools\Java` 现仅保留 `jdk-25.0.5.1+2`。
- 全局环境未改动：`JAVA_HOME` 仍为 `D:\Tools\Java\jdk-25.0.5.1+2`，PATH 的 `java` 仍为 JDK 21.0.5。

### 2026-12-23 Docker Desktop 安装记录（用户直接指令，已完成）

- 用户指令：“D:\Tools 选取最佳版本的 Docker 安装在这个目录下”。
- 选择版本：**Docker Desktop 4.103.0（build 249122，2026-12-15 最新稳定版）**，内置 Docker Engine 29.10.2、Docker Compose v5.8.1。
- 安装方式：per-user 模式（无需管理员），安装参数：`install --user --quiet --accept-license --backend=wsl-2 --installation-dir=D:\Tools\Docker --wsl-default-data-root=D:\Tools\DockerData`。
  - 安装目录：`D:\Tools\Docker`（`Docker Desktop.exe`、`resources\bin\docker.exe`、`docker-compose.exe` 等）。
  - 数据目录：`D:\Tools\DockerData`（WSL 主发行版 `main\ext4.vhdx` + 数据盘 `disk\docker_data.vhdx`）。Docker 安装器禁止数据目录位于安装目录内部，故单独放在 `D:\Tools\DockerData`。
  - 用户 PATH 已含 `D:\Tools\Docker\resources\bin`；桌面与开始菜单快捷方式已创建；安装包临时文件已清理。
  - WSL2 发行版：`docker-desktop`（V2，Stopped 时自动由 Docker Desktop 启动）；原临时 `oa-dataseed` 已注销删除。
- **本机兼容性问题与规避（重要）**：4.103.0 在本机全新安装后首次启动，自动创建 `docker_data.vhdx` 时失败并弹错：
  `starting engine: engine linux/wsl failed to start: starting WSL engine: creating distribution storage: creating vhdx: preparing VHDX: creating virtual disk: failed to create virtual disk: The filename, directory name, or volume label syntax is incorrect.`
  - 排查：VHDMP 事件日志显示传给 `CreateVirtualDisk` 的路径为 `?\D:\Tools\DockerData\disk\docker_data.vhdx`（异常）→ 状态 `0xC0000033`；且本机直接调用 `CreateVirtualDisk` 也不行，而 WSL 自己创建 VHDX 正常。
  - 规避：Docker 发现数据盘文件已存在会跳过创建。用临时 WSL 发行版（导入 Alpine minirootfs 3.25.1 到临时目录 → 清空根目录文件系统 → 生成 1TB ext4 VHDX）复制为 `D:\Tools\DockerData\disk\docker_data.vhdx`，随后注销临时发行版；启动 Docker Desktop 后引擎正常启动（约 36s）。
  - 注：不能直接复制 `main\ext4.vhdx` 当数据盘——VHDX 标识符相同会导致 `wsl-bootstrap` 报 `more than one sd* disk ... wwid ending by ...`；必须用新生成的 ext4 VHDX。
- 验证结果（2026-12-23 19:46–19:47）：
  - `docker version`：Client 29.10.2 / Server 29.10.2
  - `docker info`：OS=Docker Desktop，Driver=overlayfs，CPUs=16，Memory≈7.38 GiB（7923118080 B），DockerRootDir=/var/lib/docker；数据盘挂载 `/mnt/docker-desktop-disk`，容量 1006.9G，可用 954.2G
  - `docker compose version`：Docker Compose version v5.8.1
  - `docker run --rm hello-world`：成功拉取并运行，输出 `Hello from Docker!`，EXIT_CODE=0（7.7s）
  - 备注：调用 `docker` 前若当前 shell 未刷新 PATH 需使用绝对路径 `D:\Tools\Docker\resources\bin\docker.exe` 或把 `D:\Tools\Docker\resources\bin` 放到 PATH 前面（否则 `docker-credential-desktop` 找不到）；新开终端会自动生效。

---

## Task1.1 环境审计记录

审计时间：2026-12-23 18:24（Asia/Shanghai）

| 项目 | 路线图要求 | 实际检测结果 | 结论 |
| --- | --- | --- | --- |
| 操作系统 | - | Windows 11 家庭版 中文版（10.0.26200） | 可用 |
| JDK | Java 25 LTS（Temurin 25） | `JAVA_HOME`：Eclipse Temurin 25.0.5.1+2（`D:\Tools\Java\jdk-25.0.5.1+2`）；PATH `java`：JDK 21.0.5（`C:\Program Files\Java\jdk-21`） | 可用（OA 使用 JDK 25） |
| Maven | 3.9.16（项目内 Wrapper） | 全局 Apache Maven 3.9.9（`E:\Maven\apache-maven-3.9.9`）；项目使用 Maven Wrapper 3.9.16（Task1.2 已生成） | 可用 |
| Node | 24 LTS | 系统默认 v24.15.0（nvm 管理，`C:\Program Files\nodejs` / `C:\nvm4w\nodejs`，nvm 位于 `D:\nvm`）；AI 会话内 PATH 首位另有运行环境自带 v22.23.2 | 可用 |
| npm | 随 Node | 11.12.1（系统 Node v24.15.0） | 可用 |
| pnpm | 9+ | 9.15.9（Task1.1 安装，`C:\Users\XieYufeng\AppData\Roaming\npm\pnpm.cmd`） | 可用 |
| Docker | Docker Desktop / Engine + Compose | 审计时缺失；2026-12-23 晚已按用户直接指令安装 Docker Desktop 4.103.0 到 `D:\Tools\Docker`（数据目录 `D:\Tools\DockerData`），Engine 29.10.2 + Compose v5.8.1 实测可用 | 可用（见 Docker Desktop 安装记录） |
| Git | - | git 2.50.1.windows.1（`F:\Git_\Git`），credential.helper=manager | 可用 |
| MySQL | 8.0 | 本机服务 `MySQL80` 运行中，8.0.36，监听 3306；客户端 `F:\MySQL\MySQL Server 8.0\bin\mysql.exe` | 可用（凭据待提供） |
| Redis | 7 | 本机未安装，无 6379 监听 | 计划由 Docker 提供（Task1.4） |
| MinIO | 最新 | 本机未安装，无 9000 监听 | 计划由 Docker 提供（Task1.4） |
| winget | 可选 | v1.30.320 | 可用 |
| 外网 | - | GitHub API 200 / Maven Central 200 / npmmirror PONG | 可用 |

## 工具安装/变更记录

| 工具 | 命令 | 版本 | 是否需管理员 |
| --- | --- | --- | --- |
| pnpm | `C:\Program Files\nodejs\npm.cmd install -g pnpm@9`（系统 Node v24.15.0 / npm 11.12.1） | 9.15.9 | 否 |
| Temurin JDK 17（临时） | Adoptium API 下载 zip 解压到 `D:\Tools\Java` | 17.0.21.1+2 | 否，**已按用户要求删除** |
| Maven Wrapper | `backend` 下 `mvn -B -N wrapper:wrapper "-Dmaven=3.9.16" "-Dtype=only-script"`（首次 `mvnw.cmd -v` 自动下载 Maven 3.9.16 至 `C:\Users\XieYufeng\.m2\wrapper\dists`） | Wrapper 3.3.4 / Maven 3.9.16 | 否 |
| Docker Desktop | 官方安装包 `install --user --quiet --accept-license --backend=wsl-2 --installation-dir=D:\Tools\Docker --wsl-default-data-root=D:\Tools\DockerData`；首次启动前用临时 WSL 发行版预置 `D:\Tools\DockerData\disk\docker_data.vhdx`（1TB ext4） | 4.103.0（Engine 29.10.2 / Compose v5.8.1） | 否 |

暂缓项：

- 无。Docker Desktop 已安装并验证可用（`AutoStart=false`，Task1.4 前手动启动即可）。

## 当前目录结构（相对 `D:\Project\Java\OA`）

```text
OA/
├─ .gitattributes
├─ .gitignore
├─ AI_EXECUTION_PROMPT.md
├─ PROJECT_SPEC_AND_ROADMAP.md
├─ backend/
│  ├─ .mvn/wrapper/maven-wrapper.properties
│  ├─ mvnw
│  ├─ mvnw.cmd
│  ├─ pom.xml                                  # oa-parent（Spring Boot 4.2.1 / Java 25）
│  ├─ oa-common/   pom.xml + com/oa/common/{api/Result,api/ResultCode,exception/BusinessException,exception/GlobalExceptionHandler,package-info.java} + test GlobalExceptionHandlerTest
│  ├─ oa-system/   pom.xml + com/oa/system/{entity/SysConfig,mapper/SysConfigMapper,package-info.java}
│  ├─ oa-workflow/ pom.xml + src/main/java/com/oa/workflow/package-info.java
│  ├─ oa-business/ pom.xml + src/main/java/com/oa/business/package-info.java
│  ├─ oa-collaboration/ pom.xml + src/main/java/com/oa/collaboration/package-info.java
│  └─ oa-boot/     pom.xml + OaApplication / controller/{HealthController,BaselineController} / config/{MybatisPlusConfig,OpenApiConfig} / resources/{application.yml,db/migration/V1__init_baseline.sql} / HealthControllerTest
├─ frontend/
│  ├─ package.json / pnpm-lock.yaml / index.html / vite.config.ts
│  ├─ tsconfig.json / tsconfig.app.json / tsconfig.node.json
│  ├─ public/favicon.svg
│  └─ src/
│     ├─ main.ts / App.vue / styles/base.css
│     ├─ layouts/AppShell.vue                  # App Shell 占位
│     ├─ router/index.ts                       # Vue Router 5 嵌套路由
│     ├─ stores/app.ts                         # Pinia store（侧边栏折叠）
│     ├─ views/                                # DashboardView / PlaceholderView / NotFoundView
│     ├─ api/                                  # 占位 .gitkeep（后续接入）
│     └─ design-system/                        # Task2.1/2.2：tokens.css、theme.ts、motion.ts、modal-origin.ts、tabs.ts、approval.ts、toast.ts、index.ts + GlassSurface / MagneticButton / SpringModal / FluidTabs / ToastIsland / ApprovalCard
├─ docs/
│  ├─ PROGRESS.md
│  └─ BASELINE_VERIFICATION.md                # Task1.5 基线接入验证报告
├─ deploy/
│  ├─ docker-compose.yml                       # Task1.4：MySQL 8.4 / Redis 7.4 / MinIO
│  ├─ .env.example                             # 环境变量模板（密码占位符）
│  └─ .env                                     # 本地随机开发密码（.gitignore 忽略，未提交）
└─ scripts/        （占位 .gitkeep）
```

## 文档变更记录

- `AI_EXECUTION_PROMPT.md`：新增第三节“Git 仓库与自动提交（必须遵守）”，后续章节顺延；执行流程、报告格式、开始动作同步补充提交与推送要求；技术栈更新为 Java 25 / Spring Boot 4.2.1 / MyBatis-Plus 3.5.19 / Flowable 8.0.0。
- `PROJECT_SPEC_AND_ROADMAP.md`：文档头部登记 GitHub 仓库；第 8 节新增第 13 条自动提交规则；第 9、10 节同步自动提交要求；第 4.1/4.2 节、第 8 节第 4 条、Task1.2、Task4.1、第 12 节升级为 2026-12 基线。
- `docs/BASELINE_VERIFICATION.md`：Task1.5 新增基线接入验证报告（Flyway / MyBatis-Plus / Knife4j / 统一返回 / 全局异常）。
- Task5.3：新建 `docs/EXPENSE.md`；`docs/API.md` 更新至 `v0.12.0`（新增 §4.21 报销申请与发票、§7.13 验证口径、配置项与代码索引）；`docs/ER.md` 新增 §3.17–§3.19 三张报销表与 V7 验证；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录。
- Task5.4：新建 `docs/PROCUREMENT.md`；`docs/API.md` 更新至 `v0.13.0`（新增 §4.22 采购申请、§4.23 用印申请、§7.14 验证口径、配置项与代码索引）；`docs/ER.md` 新增 §3.20–§3.23 三张采购/用印表与 LIST 约束扩展、V8 验证；`docs/FLOWABLE.md` 新增 §14（LIST 变量与并行多实例同步离开修复）；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录。
- Task5.5：新建 `docs/CALLBACK.md`（终态事件契约、监听器 MANDATORY 事务边界、四个处理器矩阵、幂等/失败语义、扩展指南与测试口径）；`docs/API.md` 更新 §4.20–§4.23 回调/归档说明并新增 §4.24 审批终态回调汇总（OpenAPI 保持 `v0.13.0`）；`docs/ER.md` 更新状态自动流转、`archived_at` 与 Task5.5 实测；`docs/LEAVE.md`/`docs/EXPENSE.md`/`docs/PROCUREMENT.md` 更新年假余额状态机、报销状态与采购/用印归档；`docs/FLOWABLE.md` 新增 §15 流程终态事件与业务回调；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录。
- Task6.1：新建 `docs/APPROVAL_CENTER.md`（审批中心前端页面结构、筛选/分页/键盘/批量审批契约、权限与响应式、测试口径与代码索引）；`docs/API.md` 在 §4.16.1 增加 Task6.1 前端接入说明并新增 §7.16 验证与范围记录（OpenAPI 保持 `v0.13.0`）；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录。
- Task8.1：新建 `docs/DASHBOARD.md`；`docs/API.md` 更新至 `v0.19.0`（标题/覆盖范围、新增 §4.30 数据看板指标与 §7.25 验证口径、§6 代码索引）；`docs/ER.md` 增加 Task8.1 衔接、Task10.2 权限补充与实测记录（无新增表/迁移，保持 V12）；`docs/PROGRESS.md` 更新任务状态、验证记录、风险与执行记录。
- Task8.2：`docs/DASHBOARD.md` 扩展为 Task8.1 API + Task8.2 页面（新增第 9 节：前端结构、数据流、权限与状态、主题/无障碍/降级、玻璃预算、测试/E2E 与限制）；`docs/API.md` 标题/覆盖范围更新至 Task3.2–Task8.2，新增 §4.30.1 前端接入与 §7.26 Task8.2 验证口径、§6 代码索引；`docs/PROGRESS.md` 更新当前状态、已完成列表、验证记录、风险、Task8.2 执行记录与下一步。
- Task8.3：`docs/DASHBOARD.md` 标题/范围扩至 Task8.1+8.2+8.3，新增第 10 节（范围与代码结构、极光/噪点参数、模块变色、数字 spring、测试与构建、真实浏览器 E2E、已知限制与衔接）；`docs/PROGRESS.md` 更新当前状态、已完成/待执行列表、验证记录、风险、Task8.3 执行记录与下一步；`docs/API.md` 无接口/版本变化未改（保持 OpenAPI v0.19.0）。
- Task8.4（重新执行 21:54）：`EChartCanvas.vue` 增加加载占位/`aria-busy`、失败态 `重试`按钮与竞态清理；`DashboardView.vue` reduced-motion 补齐预设与日期输入过渡/按压缩放降级；`EChartCanvas.spec.ts` 扩至 5 项；`docs/DASHBOARD.md` 第 11 节与 `docs/PROGRESS.md` 更新为重执行实测（238/238、build 5.62s、E2E 39/39、DOM 713、关键帧动画 18、scrollY 318、移动端横滚 0→35、30 天 KPI 1.56 小时 / 100.00% / ¥4,600.00 / 20.00%）；`docs/API.md` 无接口/版本变化未改（保持 OpenAPI v0.19.0）。
- Task9.1：新建 `docs/BACKEND_TESTING.md`（分层命令、+14 新增用例、工作流/权限/业务回调测试矩阵、限制）；扩展 6 个单元测试类（+12）与 `PermissionHttpIT`（+2）；`docs/PROGRESS.md` 更新状态、验证记录、风险与执行记录；生产代码、接口、依赖与数据库迁移均无改动（`docs/API.md` 未改，保持 OpenAPI v0.19.0 / Flyway V12）。
- Task9.2：新建 `docs/FRONTEND_TESTING.md`（最新结果、11 个新增测试文件 84 项矩阵、路由守卫 query/hash 缺陷修复、E2E smoke 组成/10 步/运行方式/限制）；新增 11 个组件测试文件与 `frontend/e2e/{smoke.mjs,smoke-seed.sql,smoke-cleanup.sql}`、`scripts/e2e-smoke.ps1`；修改 `frontend/src/router/index.ts` 守卫重新解析保留 `path/query/hash`；`docs/PROGRESS.md` 更新状态、验证记录、风险与执行记录；后端代码、接口、依赖与数据库迁移均无改动（`docs/API.md` 未改，保持 OpenAPI v0.19.0 / Flyway V12）。
- Task9.3：`docs/BACKEND_TESTING.md` 更新标题/最新结果（单元 352/352、IT 19 类 109/109）与工作流矩阵，新增第 6 节（+14 项矩阵、4 个生产修复根因/修复/证据、运行结果、边界说明）；`docs/API.md` 补充 `40900` 并发冲突错误码与并发/幂等约定（接口签名、OpenAPI v0.19.0、Flyway V12 不变）；`docs/PROGRESS.md` 更新状态、验证记录、风险、Task9.3 执行记录与下一步。
- Task9.4：新建 `docs/ACCESSIBILITY.md`（审计方法、11 项问题修复表、暗/亮对比度基线、真实浏览器键盘清单、限制与建议）；`docs/FRONTEND_TESTING.md` 更新至 Task9.2/Task9.4 基线（328/328、build 5.88s、E2E 14/14 步骤与限制）；`docs/PROGRESS.md` 更新状态、验证记录、风险、Task9.4 执行记录与下一步；接口、OpenAPI v0.19.0、Flyway V12、依赖清单未变。
- Task10.1：新建 `docs/DEPLOY.md`（架构与入口、首次一键启动、环境变量、Dockerfile/Nginx 说明、运维命令、冒烟脚本、实测结果、故障排查、边界）；新增 `backend/Dockerfile`、`backend/.dockerignore`、`frontend/Dockerfile`、`frontend/.dockerignore`、`frontend/nginx.conf`、`scripts/compose-smoke.ps1`；更新 `deploy/docker-compose.yml`（追加 backend/frontend）与 `deploy/.env.example`；`docs/PROGRESS.md` 更新状态、验证记录、风险、Task10.1 执行记录与下一步；后端/前端业务源码、接口、OpenAPI v0.19.0、Flyway V12、依赖清单未变。
- Task10.2：新增 `deploy/demo-seed.sql`、`scripts/demo-seed.ps1`、`scripts/demo-reset.ps1`、`scripts/demo-verify.ps1`、`scripts/demo-assets/` 4 个演示附件；`docs/DEPLOY.md` 新增演示数据初始化章节与账号表、重置/验收脚本说明；`docs/PROGRESS.md` 更新状态、已完成/待执行列表、验证记录、风险、Task10.2 执行记录与下一步；后端/前端业务源码、接口、OpenAPI v0.19.0、Flyway V12、依赖清单未变。
- Task10.2 追加：新增桌面单 JAR 封装（`desktop` profile、`OaDesktopLauncher`、`DesktopConfig`/`DesktopDatabase`、本地附件存储、`SpaWebConfig`、`HealthController` 桌面标识、`pom.xml` `desktop-package` profile、内置 `desktop/oa-full-demo.sql` 与演示附件）；新增 `scripts/desktop/`、`scripts/package-desktop.ps1`、`docs/DESKTOP.md`，`docs/DEPLOY.md` 第 12 节与 `.gitignore` 同步；`release/` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 为本机发布/配置产物，不提交 Git。

## 下一步

- 下一子任务：Task10.3 `docs/DEMO.md` 演示脚本与录屏兜底（等待用户回复“批准继续 Task10.3”后才可执行；不得提前开发）。