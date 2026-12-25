# 数据看板（Task8.1 指标 API + Task8.2 ECharts 玻璃主题页面 + Task8.3 环境层与数字 spring 计数 + Task8.4 微交互与性能预算）

> 实现日期：2026-12-25 · Flyway 保持 `V12__init_sys_file.sql`（无新增迁移）· OpenAPI `v0.19.0`
> 后端入口：`DashboardController`（`/api/v1/dashboard`，3 个只读接口）、`DashboardMetricsService`、`DashboardMetricsMapper`/XML（Task8.1）
> 前端入口：`DashboardView.vue`（路由 `/dashboard`、菜单组件 `dashboard/index`）、`EChartCanvas.vue`、`echarts-loader.ts`、`dashboard-charts.ts`、`dashboard-presenter.ts`、`SpringNumber.vue`、`spring-number.ts`、`api/dashboard.ts`（Task8.2/8.3/8.4，按需引入并异步加载 `echarts@6.1.0`）
> 相关文档：`docs/API.md` §4.30 / §7.25、`docs/ER.md` §4、`docs/PROGRESS.md` Task8.1 / Task8.2 / Task8.3 / Task8.4 执行记录
> 范围说明：Task8.1 交付后端聚合指标 API；Task8.2 交付 ECharts 玻璃主题看板页面并接入上述三接口；Task8.3 交付全局背景极光/噪点、看板模块变色与 KPI 数字 spring 计数；Task8.4 完成看板微交互打磨（KPI 鼠标追踪柔光、面板 glow、刷新图标旋转）与性能预算收口（ECharts 异步拆包、玻璃数量/动画/滚动/reduced-motion 实机审计）。

## 1. 范围与边界

本任务提供数据看板所需的只读聚合指标，全部权限统一为 `dashboard:metrics:view`，按当前用户数据范围（`ALL / SELF / DEPT / DEPT_AND_CHILD / NONE`）过滤，并支持可选 `deptId` 在可见范围内二次筛选：

- **审批效率**：流程实例状态计数、审批通过率、平均审批耗时（秒与小时），以及按流程定义 key 拆分。
- **部门报销排行**：部门维度的报销申请单量、状态拆分、申请总金额与已通过金额排行，含未截断的部门总数与全局总额。
- **月度考勤看板**：复用考勤月度汇总口径，补充固定 8 状态分布与当月每日统计（覆盖全月日期）。

不在范围：

- 不新建表/列、不新增 Flyway 迁移、不写入任何业务或审计数据（只读接口不记 `@OperationLog`）。
- 不修改审批流程、报销或考勤写入逻辑。
- Task8.1 本身不提供前端页面/图表/筛选器；不提供权限菜单种子（留 Task10.2）。Task8.2 已在前端单独交付看板页面（见本文第 9 节），Task8.3 已补齐环境层与数字 spring 计数（见第 10 节），Task8.4 已完成微交互与性能预算收口（见第 11 节）。

## 2. 数据来源与聚合方式

全部指标直接聚合既有表，数据范围过滤在 Mapper XML 的 SQL 中完成（不在 Java 内存中拉全量明细）：

| 指标 | 表 | 数据范围归属列 | 时间筛选字段 |
|---|---|---|---|
| 审批效率 | `wf_business_binding`（V4） | `SELF → initiator_id`；`DEPT/DEPT_AND_CHILD → initiator_dept_id IN (...)` | `started_at` |
| 部门报销排行 | `biz_expense_apply`（V7，仅 `deleted = 0`） | `SELF → applicant_id`；`DEPT/DEPT_AND_CHILD → dept_id IN (...)` | `created_at` |
| 月度考勤看板 | `attendance_record`（V11）+ `AttendanceService.monthlyStats` | `SELF → r.user_id`；`DEPT/DEPT_AND_CHILD → r.dept_id IN (...)` | `attendance_date`（当月区间 `[月初, 次月初)`） |

公共规则：

- 范围 `NONE` 或无可见数据（如部门范围 `deptIds` 为空）直接返回零值结果，不执行明细查询，避免泄露数据。
- `deptId` 若传入必须为正整数（Bean Validation `@Positive` + 服务层校验 `400/40000`），且与数据范围条件是 `AND` 关系。
- 日期参数 `from`/`to` 为 `yyyy-MM-dd`，按自然日闭区间处理（SQL 使用 `>= from 00:00:00 AND < to+1d 00:00:00`）；`from > to` 返回 `400/40000`；年份限制 2000–2100；缺省不限制。
- 统计结果基于业务快照列（如流程发起人部门快照、报销申请部门快照、考勤记录部门快照），不回溯组织调整后的历史归属。

## 3. 指标口径

### 3.1 审批效率 `GET /api/v1/dashboard/approval-metrics`

状态来自 `wf_business_binding.process_status`：`RUNNING / COMPLETED / REJECTED / WITHDRAWN`。

- `approvedInstances` = `COMPLETED`（审批全部通过/流程正常结束，含启动即自动结束的无任务流程）
- `rejectedInstances` = `REJECTED`（审批驳回终止）
- `withdrawnInstances` = `WITHDRAWN`（发起人撤回）
- `runningInstances` = `RUNNING`
- `decidedInstances` = `approvedInstances + rejectedInstances`
- `approvalPassRate` = `approvedInstances / decidedInstances × 100%`，四舍五入保留 2 位小数；`decidedInstances = 0` 时为 `0.00`。`RUNNING` 与 `WITHDRAWN` 不进入分母。
- `avgApprovalDurationSeconds`：仅统计 `decidedInstances` 中 `finished_at IS NOT NULL` 的实例，逐实例取 `GREATEST(TIMESTAMPDIFF(SECOND, started_at, finished_at), 0)` 求和后除以 `decidedInstances`，四舍五入到整数秒；`decidedInstances = 0` 时为 `0`。
- `avgApprovalDurationHours` = 同一耗时总和 ÷（`decidedInstances × 3600`），四舍五入保留 2 位小数；`decidedInstances = 0` 时为 `0.00`。
- 说明：耗时按自然时间（含周末/节假日）计算，精度为秒（表字段 `DATETIME` 秒级）；若历史数据 `finished_at < started_at` 按 0 处理。
- `byProcess`：按 `process_definition_key` 分组，字段口径与 `summary` 相同（`processDefinitionKey` + 同名字段）；按 `totalInstances DESC, processDefinitionKey ASC` 排序，无实例时为空数组。

### 3.2 部门报销排行 `GET /api/v1/dashboard/expense-ranking`

统计未删除（`deleted = 0`）的报销申请，按申请快照 `dept_id` 分组：

- `applyCount`：部门全部状态申请数；`approvedCount / runningCount / rejectedCount / withdrawnCount` 分别对应 `APPROVED / RUNNING / REJECTED / WITHDRAWN`。
- `totalAmount`：部门全部状态申请金额合计（`SUM(total_amount)`，含审批中/驳回/撤回）；`approvedAmount`：仅 `status = 'APPROVED'` 的金额合计。
- 排序：`totalAmount DESC, approvedAmount DESC, dept_id ASC`；`rank` 从 1 连续编号，先取前 `limit` 条（默认 10，范围 1–50，越界 `400`）。
- `deptName`：优先申请快照 `dept_name`（`NULLIF` 去空），缺失回退 `sys_dept.dept_name`，再缺失显示 `部门#<dept_id>`。
- `totalDepartments`、`grandTotalAmount`、`grandApprovedAmount` 为当前筛选范围内**未截断**的部门数、总金额与已通过金额（`limit` 只截断 `records` 数组）。
- 金额为 `DECIMAL(12,2)` 聚合，输出 2 位小数。

### 3.3 月度考勤看板 `GET /api/v1/dashboard/attendance-monthly`

- `month` 为 `yyyy-MM`（严格解析，缺省取 `dashboardClock` 当前月；年份 2000–2100；非法返回 `400/40000`）。
- `summary` 直接复用 `AttendanceService.monthlyStats(month, deptId, AttendanceScope)` 返回的 `AttendanceSummary`，口径与 Task7.3 保持一致：
  - `requiredWorkdays`：当月周一至周五工作日数（当月截至今日、过去月整月、未来月 0，不含法定节假日/调休）；
  - `employeeCount`：范围内启用且未删除的活跃员工数（`sys_user` + 启用未删除 `sys_dept`）；
  - `totalExpectedDays = employeeCount × requiredWorkdays`；
  - `presentDays = NORMAL + LATE + EARLY_LEAVE + BUSINESS_TRIP + FIELD`；
  - `missingDays = max(0, totalExpectedDays - 工作日非 REST 记录数)`；
  - `attendanceRate = presentDays / totalExpectedDays × 100%`，2 位小数，分母 0 为 `0.00`。
- `statusDistribution`：固定 8 项状态顺序，计数来自 `summary`（无记录为 0）：

  | status | label |
  |---|---|
  | `NORMAL` | 正常 |
  | `LATE` | 迟到 |
  | `EARLY_LEAVE` | 早退 |
  | `ABSENT` | 缺勤 |
  | `LEAVE` | 请假 |
  | `BUSINESS_TRIP` | 出差 |
  | `FIELD` | 外勤 |
  | `REST` | 休息 |

- `daily`：覆盖当月每一天（`from` 至 `to`，含无记录日期，无记录时各计数为 0），字段 `date, recordDays, normalDays, lateDays, earlyLeaveDays, absentDays, leaveDays, businessTripDays, fieldDays, restDays`；`recordDays` 含 `REST`；按日期升序。范围 `NONE` 时直接生成全 0 日序列，不查询明细。

## 4. 接口与权限

统一前缀 `/api/v1/dashboard`，Bearer 认证，权限 `dashboard:metrics:view`；只读，不写操作日志。

| 方法与路径 | 参数 | 返回 | 说明 |
|---|---|---|---|
| `GET /api/v1/dashboard/approval-metrics` | `from?`、`to?`（yyyy-MM-dd）、`deptId?`（正数） | `ApprovalMetricsView{from,to,deptId,summary,byProcess}` | 审批效率与按流程拆分 |
| `GET /api/v1/dashboard/expense-ranking` | `from?`、`to?`、`deptId?`、`limit?`（默认 10，1–50） | `ExpenseRankingView{from,to,deptId,limit,totalDepartments,grandTotalAmount,grandApprovedAmount,records}` | 部门报销排行（金额倒序） |
| `GET /api/v1/dashboard/attendance-monthly` | `month?`（yyyy-MM）、`deptId?` | `AttendanceDashboardView{month,from,to,deptId,summary,statusDistribution,daily}` | 月度考勤汇总 + 状态分布 + 每日统计 |

权限说明：

- `dashboard:metrics:view` 为新增按钮权限，本任务不写种子数据，真实部署需在 Task10.2 与看板菜单一起下发。
- 无权限返回 `403/40300`，未认证 `401/40100`；任何错误均不写操作日志。
- 数据范围由 `DataScopeService.currentScope()` 实时解析，数据范围与部门筛选共同作用；`NONE` 返回零值结构而不是报错。

## 5. 错误口径

| 场景 | HTTP / code | 消息示例 |
|---|---|---|
| 未认证 | `401 / 40100` | 未登录或登录已过期 |
| 缺少 `dashboard:metrics:view` | `403 / 40300` | 无权访问该资源 |
| `from > to` | `400 / 40000` | 开始日期不能晚于结束日期 |
| 日期年份超出 2000–2100 | `400 / 40000` | 日期超出允许范围 |
| `month` 非 `yyyy-MM` | `400 / 40000` | 月份格式应为 yyyy-MM |
| `month` 年份超出 2000–2100 | `400 / 40000` | 月份超出允许范围 |
| `limit` 不在 1–50 | `400 / 40001`（Bean Validation）或 `400 / 40000`（服务层） | 排行条数必须… |
| `deptId <= 0` | `400 / 40001`（Bean Validation）或 `400 / 40000`（服务层） | 部门 ID 必须大于 0 / 部门ID无效 |

## 6. 实现结构

- `backend/oa-business/src/main/java/com/oa/business/dashboard/config/DashboardConfiguration.java`：`dashboardClock` 可替换时钟。
- `dto/`：`DashboardScope`、`ApprovalMetricsView`、`ApprovalMetricsSummary`、`ApprovalProcessMetric`、`ExpenseRankingView`、`ExpenseDeptRankItem`、`AttendanceDashboardView`、`AttendanceStatusCount`、`AttendanceDailyMetric`。
- `mapper/`：`DashboardMetricsMapper` 与 4 个 SQL 聚合行类（`ApprovalSummaryRow`、`ApprovalProcessRow`、`ExpenseDeptRankRow`、`AttendanceDailyRow`）；XML 位于 `oa-business/src/main/resources/mapper/dashboard/DashboardMetricsMapper.xml`，包含 `bindingScope` / `expenseScope` / `attendanceScope` 三个数据范围 SQL 片段。
- `service/DashboardMetricsService.java`：参数校验、范围判定、通过率/耗时/金额换算、全月每日补零与 8 状态分布；月度汇总复用 `AttendanceService.monthlyStats`。
- `backend/oa-boot/src/main/java/com/oa/boot/controller/DashboardController.java`：3 个只读接口、`@PreAuthorize`、Bean Validation、`DataScopeService` 转换。
- `DashboardMetricsServiceTest`（8 项）与 `DashboardHttpIT`（4 项，临时 RBAC/业务数据段 `19800–19899`）。
- OpenAPI 版本升至 `v0.19.0`，同步更新既有 13 个 `*HttpIT` 的版本断言（含 `FileCenterHttpIT`）。

## 7. 验证与清理

- 单元测试：`.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，**332/332 PASS**（新增 8 项 `DashboardMetricsServiceTest`）。
- 真实集成测试：启动 `deploy/docker-compose.yml` 后运行全量 `*IT` → **18 类 95/95 PASS**（新增 `DashboardHttpIT` 4/4 + 既有 17 类 91/91）。
- `DashboardHttpIT` 覆盖：
  - 审批效率：`ALL / SELF / DEPT / DEPT_AND_CHILD`、日期范围、`deptId` 二次筛选、状态计数/通过率/平均耗时（秒与小时）及按流程拆分；401/403/400。
  - 部门报销排行：未截断总计与 `limit=1` 截断、日期范围、`deptId`、逻辑删除排除、多状态金额、四类数据范围、`limit`/日期/部门校验。
  - 月度考勤：月度汇总、8 状态分布、全月 31 天每日数据与补零、`deptId`、四类数据范围、缺省当前月、月份/部门校验。
  - OpenAPI `v0.19.0` 含 3 个路径、安全方案与 8 个 DTO schema。
- 测试结束后 `19800–19899` 段临时 RBAC/流程绑定/报销/考勤数据与日志清理为 0，Redis `oa:auth:*` 清空；`docker compose down`（保留命名卷）后 3307/6379/9000/9001/8080/5173 空闲。

## 8. 已知限制与后续衔接

- 平均审批耗时按 `wf_business_binding.started_at → finished_at` 自然秒计算，未扣除暂停/非工作时间，也不能拆分单个审批节点的耗时；如需节点级耗时可在后续版本基于 `biz_approval_record` 扩展。
- 日期筛选粒度为自然日，不支持时分秒区间；全量聚合不走缓存，看板页面 Task8.2 如需高频刷新可在前端做请求合并/防抖。
- 月度考勤 `requiredWorkdays` 仍按周一至周五估算，不含法定节假日与调休；`daily` 对未来日期也输出 0 值以便图表 X 轴连续。
- 部门报销排行以申请金额为主排序，同时给出已通过金额；不按打款状态（`payment_status`）过滤或统计。
- `dashboard:metrics:view` 与看板菜单/路由种子留待 Task10.2；Task8.2 前端图表应接入本节三个接口并按统一响应信封与 `code` 解析错误。

## 9. Task8.2 前端看板（2026-12-25 20:37）

### 9.1 范围与代码结构

Task8.2 交付 `/dashboard` 数据看板页，复用 Task8.1 三个只读指标接口，不新增后端接口、权限、表或迁移（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**）。

| 文件 | 职责 |
|---|---|
| `frontend/src/api/dashboard.ts` | 3 个看板请求函数与类型（`ApprovalMetricsQuery/View/Summary/ProcessMetric`、`ExpenseRankingQuery/View/DeptRankItem`、`AttendanceDashboardQuery/View/StatusCount/DailyMetric`）；查询参数跳过 `null/undefined/空白`，透传 `AbortSignal` |
| `frontend/src/api/index.ts` | 统一导出上述函数与类型 |
| `frontend/src/components/dashboard/dashboard-presenter.ts` | 日期预设（近 30 天/90 天/今年/全部）、日期校验、月份工具、近 6 个月滚动窗口、金额/百分比/耗时格式化、流程名称映射、错误判定（abort/403/状态码） |
| `frontend/src/components/dashboard/dashboard-charts.ts` | 纯函数图表配置构造器与 `resolveChartPalette()`（从 CSS 令牌读取颜色，无硬编码色值）；5 类图表 option 与 tooltip HTML 转义 |
| `frontend/src/components/dashboard/EChartCanvas.vue` | ECharts 通用容器：按需注册 `BarChart/LineChart/PieChart`、`Grid/Legend/Title/Tooltip` 组件与 `SVGRenderer`；`ResizeObserver` + window resize 自适应；卸载 `dispose()`；`role="img"` + `aria-label` |
| `frontend/src/views/DashboardView.vue` | 看板页面：筛选栏、4 张实色 KPI 卡、4 个 `GlassSurface` 面板、加载/错误/空态/无权限态、主题与 reduced-motion 响应 |
| `frontend/package.json` / `pnpm-lock.yaml` | 新增精确版本 `echarts@6.1.0`（按需 tree-shaking，不引入 `vue-echarts`） |

### 9.2 页面结构与数据流

- **筛选栏**：快捷预设「近 30 天 / 近 90 天 / 今年 / 全部」+ 自定义 `from/to` 日期输入 +「应用」；默认近 90 天（以浏览器本地日期计算）。前端校验 `yyyy-MM-dd`、年份 2000–2100 与 `from <= to`，非法时显示 `filter-error` 且不发请求。
- **4 张 KPI 卡**（实色 `--surface-card`，不用玻璃）：平均审批耗时（小时 + 已决单数/通过率）、审批通过率、报销申请总额（已通过金额 + 部门数）、月度出勤率（月份 + 已出勤/应出勤）。
- **审批效率面板**（`GlassSurface`）：状态环形图（通过/驳回/进行中/已撤回）+ 单列完整图例（数量与占比）+ 按流程拆分表（流程、实例数、通过率徽标、平均耗时）。
- **报销趋势面板**（`GlassSurface`）：按申请创建月份汇总近 6 个月，两条系列为「申请总额」「已通过金额」；结束月份取当前筛选 `to` 所在月，不新增后端接口。
- **部门报销排行面板**（`GlassSurface`）：横向双系列柱状图（申请总额/已通过金额）+ 排行明细表（前 10 个部门，展示申请/通过单量、申请总额、已通过金额、未截断总计）。
- **月度考勤看板面板**（`GlassSurface`）：4 项摘要（出勤率、已出勤/应出勤、记录天数、缺勤天数）+ 8 状态环形图与图例 + 每日堆叠柱状图（正常/异常/假勤外勤/休息分组，tooltip 展开 8 状态）；月份在面板内独立切换（上一月/下一月/月份输入/本月），只重载考勤接口。
- **报销趋势取数**：以 `appliedFilters.to` 所在月为终点取近 6 个月，并行调用 `GET /api/v1/dashboard/expense-ranking?from=月初&to=月末&limit=1`（6 个请求），读取未截断的 `grandTotalAmount/grandApprovedAmount`，按月份写入 `Map<month, amounts>` 缓存后组装折线数据；手动刷新时清空缓存重新请求。筛选应用只刷新审批/排行/趋势（不重复加载考勤）。
- **请求数量**：首次加载/手动刷新为 9 个请求（审批 1 + 排行 1 + 趋势 6 + 考勤 1）；仅修改日期筛选为 8 个（不含考勤）；切换考勤月份为 1 个（仅 `attendance-monthly`）。

### 9.3 权限、状态与竞态处理

- 权限标识 `dashboard:metrics:view`：无权限时不发起任何看板请求，直接显示 `dashboard-forbidden`（保留 App Shell 与侧栏）；接口返回 403 时置 `forbiddenByApi=true` 并 `abortAll()` 中止全部在途请求，切换到同一无权限态。
- 四个数据区各自维护 `loading / error / data`：首次加载展示骨架；错误显示原因与重试按钮（只重试当前区）；审批/趋势/排行/考勤各有独立空态（如 0 实例、0 报销、无记录）。
- 每个数据区使用独立 `AbortController`，通过 controller 身份判断避免旧请求覆盖 loading；新请求前 abort 同区旧请求。
- 应用新日期筛选时先清空审批/排行/趋势数据再请求；考勤切换月份时先清空考勤数据再请求；顶部「刷新数据」保留旧数据并用按钮 loading 表达刷新状态，同时清空趋势缓存。
- 工具函数 `isAbortError/isForbiddenError` 统一识别取消与 403；统一响应信封 `code/message/data` 错误消息经 `errorMessageOf` 展示。

### 9.4 主题、无障碍与降级

- **主题**：`MutationObserver` 监听 `html[data-theme]` 变更并递增 `themeVersion`；`resolveChartPalette()` 通过 `getComputedStyle` 读取 `--text-*`、`--surface-*`、`--border-*`、`--accent-*` 等令牌，主题切换后 5 张图表重新生成 option 并重绘。
- **动效降级**：监听 `matchMedia('(prefers-reduced-motion: reduce)')`，命中时传入 ECharts `animation=false`（含更新动画）；CSS 中关闭骨架 shimmer 与 KPI 悬浮位移。
- **自适应**：`ResizeObserver` + window resize 触发图表 `resize()`；桌面端 1440px 无横向溢出；390px 下 KPI 单列、筛选栏换行、图表面板纵向堆叠，5 张图表宽度均缩至 306px；排行明细表在容器内横向滚动（`data-lenis-prevent`）。
- **可访问性**：每个 `EChartCanvas` 输出 `role="img"` 与描述数据的 `aria-label`；图表 tooltip 内容全部 HTML 转义；筛选/月份错误使用 `role="alert"`；按钮保留 `aria-label`。
- **玻璃预算与颜色约束**：4 个数据面板使用 `GlassSurface`，叠加 App Shell 侧栏与顶栏，桌面端可见 `backdrop-filter` 元素实测 **6 个**（预算 5–8）；KPI 卡、筛选栏、图表井与表格使用 `--surface-card/--bg-subtle` 实色保证可读性。新文件经检查除 `tokens.css` 外无硬编码 hex/rgba 颜色。

### 9.5 前端测试与构建

- 新增 5 个测试文件共 **25 项**：
  - `src/api/__tests__/dashboard.spec.ts`（3：3 接口路径/参数、跳过空查询参数、`AbortSignal` 与响应解包）
  - `src/components/dashboard/__tests__/dashboard-presenter.spec.ts`（6：日期预设/校验/滚动月份/趋势组装/格式化/错误与流程名）
  - `src/components/dashboard/__tests__/dashboard-charts.spec.ts`（6：5 类图表 option 关键系列/系列色/数据与 8 状态考勤 tooltip；转义）
  - `src/components/dashboard/__tests__/EChartCanvas.spec.ts`（1：按需注册、SVG 渲染初始化、option 更新/清空、ResizeObserver 与 dispose）
  - `src/components/dashboard/__tests__/DashboardView.spec.ts`（9：无权限零请求、默认加载与 5 图表、日期校验与应用、全部预设、错误重试、空态、考勤月份切换/非法月份、403 降级、刷新清缓存）
- 全量前端测试：`pnpm test` → **31 个测试文件 221/221 PASS**（原基线 26 文件 196/196 + 新增 25）；`pnpm type-check` 通过；`pnpm build` 通过。
- 构建产物：`DashboardView-*.js` 约 **600.15 kB（gzip 202.51 kB）**、`DashboardView-*.css` 19.26 kB（gzip 3.26 kB）。因 ECharts 体积，Vite 输出单 chunk >500 kB 警告；未在 Task8.2 处理，记入 Task8.4 性能预算（评估路由内异步加载/拆包）。

### 9.6 真实浏览器 E2E（2026-12-25）

- 环境：JDK 25 运行 `oa-boot-0.1.0-SNAPSHOT.jar` + Docker MySQL 8.4.13/Redis 7.4.12/MinIO + Vite `127.0.0.1:5173` + Edge headless CDP（9333，1440×1000 与 390×844）。临时种子使用 **19900–19999** 段（5 部门、7 用户含管理员/无权限访客、3 菜单、2 角色、9 审批绑定、27 报销申请、65 条考勤记录），`e2e_dash_manager` 拥有 `dashboard:metrics:view`，`e2e_dash_noperm` 可进入 `/dashboard` 但未绑定按钮权限。
- **Edge headless CDP E2E：36/36 PASS**：
  - 登录管理员进入 `/dashboard`；首次加载 9 个看板 API 请求；KPI 显示 `2.64 小时 / 71.43% / ¥111,700.50 / 36.84%`；5 张 ECharts SVG 图表全部渲染（环形图 2、折线图 1、横向柱状图 1、每日堆叠柱状图 1）；审批图例 4 项标签完整无截断；流程拆分表与排行表内容正确；趋势范围 `2026-07 至 2026-12`；考勤 8 状态图例正确。
  - 悬浮趋势图出现 tooltip（`2026-11 报销金额 / 申请总额 ¥36,400.00 / 已通过金额 ¥33,400.00`）。
  - 桌面 1440px 无横向溢出；可见 `backdrop-filter` 元素 6 个；默认浅色主题切换到深色后，`html[data-theme]` 与图表文字填充色由 `#1d1d1f` 变为 `#f5f5f7`。
  - 日期校验：起止倒置显示错误且零请求；空区间（2025-01）审批/排行/趋势进入空态且考勤 KPI 保留；恢复近 90 天预设后数据重新加载；手动刷新产生 9 个请求；切换上一月考勤只发出 1 个 `attendance-monthly?month=2026-11` 请求并显示 5 条记录，月份输入切回 12 月再次只重载考勤。
  - `prefers-reduced-motion: reduce` 模拟生效且图表仍正常渲染；390px 下 KPI 单列、无横向溢出、5 张图表宽度 306px。
  - 无权限访客进入 `/dashboard` 显示 `dashboard-forbidden`，无 KPI/图表/刷新按钮，期间看板 API 请求 **0** 个。
  - 全程 pageErrors=0、consoleErrors=0、非 2xx API 响应=0。
- 视觉目检：桌面浅色/深色整页、空区间视图、390px 移动端整页与首屏、无权限访客页截图检查；目检发现审批效率图例在双列网格下被截断为「审…」，已将图例调整为单列并补充 E2E 无截断断言，复测通过。
- 清理：19900–19999 段 E2E 数据（RBAC、角色菜单、审批绑定、报销、考勤、日志）清理为 0，Redis `oa:auth:*` 清空；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后端口释放；删除 `.tmp-task82/` 临时目录。

### 9.7 已知限制与后续衔接

- 背景极光、噪点、模块变色、数字 spring 计数不在 Task8.2 范围，留 Task8.3；微交互打磨与性能预算留 Task8.4。
- ECharts 按需引入仍使 `DashboardView` 路由 chunk 超过 500 kB 警戒线；Task8.4 评估异步加载、图表模块拆分或调整 chunk 策略。
- 报销趋势为前端按月调用排行接口聚合（6 次请求/筛选或刷新），当前数据量下可接受；如后续需要更长区间或更低请求数，再评估由后端提供专用趋势聚合接口。
- 390px 下部门排行明细表采用容器内横向滚动，不强行压缩列宽以保证金额可读性。
- `dashboard:metrics:view` 与看板菜单/路由种子仍留 Task10.2 统一下发；E2E 临时种子不代表生产种子。

## 10. Task8.3 环境层与数字 spring 计数（2026-12-25 21:00）

### 10.1 范围与代码结构

Task8.3 只改前端，无后端/接口/权限/表/迁移改动（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**），不引入新依赖。交付内容：全局背景极光、噪点、看板模块变色、KPI 数字 spring 计数，并保持 `prefers-reduced-motion` 降级与原有看板功能。

| 文件 | 变更 | 职责 |
|---|---|---|
| `frontend/src/design-system/tokens.css` | 修改 | 新增 `:root` 动效令牌 `--env-noise-texture`：180×180 灰度内联 SVG 纹理（`feTurbulence type="fractalNoise" baseFrequency="0.9" numOctaves="2" stitchTiles="stitch"` + `feColorMatrix saturate=0`）；噪点强度继续由既有 `--env-noise-opacity` 控制（暗 0.025 / 亮 0.02） |
| `frontend/src/layouts/AppShell.vue` | 修改 | `.app-shell__ambient` 增加 `data-testid="app-ambient"`；新增第二层极光面纱 `.app-shell__aurora-veil`（三层 radial，`calc(var(--duration-ambient) * 1.2)` = 28.8s 错峰漂移）；原网格由 `::before` 承担（z-index 1，保留径向遮罩），新增 `::after` 噪点层（z-index 2，`--env-noise-texture` 180px 平铺、`opacity: var(--env-noise-opacity)`、`mix-blend-mode: soft-light`）；容器 `overflow: hidden`；reduced-motion 关闭主极光与面纱动画 |
| `frontend/src/views/LoginView.vue` | 修改 | 登录页 `.login-page__ambient` 增加 24s 极光漂移动画（`login-aurora-drift`）与 `overflow: hidden`；新增 `::before` 噪点层（同共享纹理与主题强度、soft-light）；保留 `::after` 网格；reduced-motion `animation: none` |
| `frontend/src/components/dashboard/spring-number.ts` | 新建 | 二阶弹簧-阻尼纯函数：`StepSpringCounter` 半隐式欧拉 + 0.004s 子步进，帧时长截断 ≤0.05s；`COUNTER_SPRING={stiffness:300,damping:28,mass:1}`、`COUNTER_EPSILON=0.005`；距离与速度同时落入阈值时吸附目标并 `settled=true`；非有限值安全回退 |
| `frontend/src/components/dashboard/SpringNumber.vue` | 新建 | rAF 驱动数字计数组件：props `target/format/formatKey/fallback/animated/min`；首次挂载或单位变化从 0 开始，同单位目标变化沿用当前值与速度继续弹簧；`target=null`/非有限显示 fallback；`animated=false` 立即吸附；根元素输出 `data-settled`、`data-animating` 与终值 `aria-label`（可见数字 `aria-hidden`），`font-variant-numeric: tabular-nums`；卸载取消 rAF |
| `frontend/src/components/dashboard/dashboard-presenter.ts` | 修改 | 新增 `ApprovalDurationCounter` 与 `resolveApprovalDurationCounter(hours, seconds)`，与 `formatApprovalDuration` 同阈值返回 `formatKey/target/format`（0→分钟 0；<60s→秒；<3600s→分钟；小时；天），供耗时 KPI 按单位平滑计数 |
| `frontend/src/views/DashboardView.vue` | 修改 | 4 张 KPI 值替换为 `SpringNumber` 并传入 `animated = !reducedMotion`；新增耗时计数解析；4 个 `GlassSurface` 面板增加 `dash-panel--approval/trend/ranking/attendance`；新增 KPI/面板双色 token、顶栏变色、光斑呼吸、面板交叉呼吸关键帧与 reduced-motion 关闭；eyebrow 更新为 `TASK 8.3 · LIQUID GLASS DATA DASHBOARD` |
| `frontend/src/components/dashboard/__tests__/spring-number.spec.ts`、`SpringNumber.spec.ts` | 新建 | 弹簧物理 4 项 + 组件 7 项（无目标 fallback、reduced-motion 吸附、逐帧非跳变并收敛、单位变化归零重计、同单位目标续接、动画中切降级、卸载取消帧） |
| `dashboard-presenter.spec.ts`、`DashboardView.spec.ts` | 修改 | 新增 `resolveApprovalDurationCounter` 阈值测试；看板单测 mock `prefers-reduced-motion` 使 KPI 终值稳定可断言，并断言 `spring-number` / `data-settled` / 4 个面板模块类 |

### 10.2 背景极光、网格与噪点

- **后台环境层**（固定铺底、`pointer-events: none`）：主层 3 个 radial 极光（24s `shell-aurora-drift`）+ 面纱层 3 个 radial 极光（28.8s `shell-aurora-veil`，偏移错峰）+ `::before` 网格（56px、径向遮罩）+ `::after` 噪点（软光叠加）。动画只驱动 `transform/opacity`，不使用实时 `blur` 或大面积滤镜，避免新增合成/重绘负担。
- **登录页环境层**：三层 radial 极光 24s `login-aurora-drift` + 网格 + `::before` 噪点；同样 `overflow: hidden` 防止漂移造成横向滚动条。
- **噪点规格**：共享 `--env-noise-texture`（灰度 `feTurbulence`）以 180px 平铺；暗色 `--env-noise-opacity: 0.025`（2.5%）、浅色 `0.02`（2%），满足 2%~3% 约束；`soft-light` 混合在双主题截图目检中保持背景干净、不脏不抢内容。
- **降级**：`@media (prefers-reduced-motion: reduce)` 下登录页、AppShell 两层极光均 `animation: none`，静态极光/网格/噪点仍保留；`tokens.css` 既有 reduced-motion 时长令牌（`--duration-ambient: 0s`）同步兜底。

### 10.3 模块变色

- **KPI 卡**：每张卡配置 `--kpi-accent → --kpi-accent-alt` 双色（蓝→青、绿→青、琥珀→红、紫→蓝）；顶部 2px 渐变条做 22s `background-position` 来回变色（`dash-accent-shift`）；右上角 148px 径向光斑以 24s `transform + opacity` 呼吸（`dash-module-breathe`），第 2–4 张卡使用 -6s/-12s/-18s 负延迟错峰；KPI 文本/图标通过相对定位 `z-index: 1` 保证在光斑之上。
- **四个玻璃面板**：`dash-panel--approval/trend/ranking/attendance` 各自配置 `--panel-accent/--panel-accent-alt` 与负延迟（0/-6/-12/-18s）；`::before` 与 `::after` 为两块 `inset: 0; z-index: 0; border-radius: inherit` 的低透明度 radial 渐变叠层，分别做 26s `opacity` 反向交叉呼吸（`dash-panel-glow-a/b`），实现模块色调缓慢过渡；`GlassSurface` 内容容器仍位于 `z-index: 1`，不遮挡图表/表格，不新增任何 `backdrop-filter`。
- **降级**：reduced-motion 下 KPI 顶栏/光斑与面板双色叠层全部 `animation: none`，仅保留静态色调。

### 10.4 数字 spring 计数

- **物理模型**：`stepSpringCounter` 使用半隐式欧拉积分二阶弹簧（`stiffness=300`、`damping=28`、`mass=1`），每帧时长限制 0–0.05s 并按 ≤4ms 子步进积分，保证不同刷新率下轨迹一致且不发散；略带欠阻尼（ζ≈0.81）呈现轻微回弹，收敛阈值 `epsilon=0.005` 且速度 ≤0.05 时吸附精确目标并置 `settled`。
- **组件行为**：`SpringNumber.vue` 仅用原生 `requestAnimationFrame`（不新增 GSAP 等依赖）；`data-settled`/`data-animating` 便于测试与 E2E 等待；可见数字通过 `min`（默认 0）钳制避免回弹阶段出现负值，根元素 `aria-label` 始终为终值格式化文本；`formatKey` 变化（如耗时单位切换）从 0 重新计数，同单位目标变化（筛选/刷新）从当前值与速度续接；`animated=false` 或 `target=null` 时直接展示终值/fallback；组件卸载清理未完成帧。
- **看板接入**：4 张 KPI 使用同一 `animated = !reducedMotion`：平均审批耗时通过 `resolveApprovalDurationCounter` 与既有 `formatApprovalDuration` 同阈值选单位并保留两位小数/整数分钟精度；通过率/出勤率接 `formatPercent`；报销总额接 `formatCurrency`。初始加载期间可见 `¥0.00 → 中间值 → ¥175,005.00` 的连续计数，筛选切换时可见中间值并最终精确吸附终值；`prefers-reduced-motion: reduce` 下目标更新即直接呈现终值。

### 10.5 前端测试与构建

- 新增/扩展测试后全量 `pnpm test`：**33 个测试文件 233/233 PASS**（原基线 31 文件 221 项 + Task8.3 新增/扩展 **12 项**：`spring-number.spec.ts` 4、`SpringNumber.spec.ts` 7、`dashboard-presenter.spec.ts` +1）。
- `pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过。
- 构建产物：`DashboardView-*.js` 约 **604.12 kB（gzip 203.73 kB）**、`DashboardView-*.css` 约 **22.14 kB**；因 ECharts 体积仍触发 Vite >500 kB chunk 警告，未在 Task8.3 处理，继续记入 Task8.4 性能预算。

### 10.6 真实浏览器 E2E（2026-12-25）

- 环境：JDK 25 运行既有 `oa-boot-0.1.0-SNAPSHOT.jar`（后端无改动）+ Docker MySQL 8.4.13/Redis 7.4.12/MinIO + Vite `127.0.0.1:5173` + Edge headless CDP（9333，**禁用扩展**避免 Tampermonkey 注入噪声；1440×1000 与 390×844）。
- 临时种子使用 **19900–19999** 段：5 部门、7 用户（`e2e_dash_manager` 管理员含 `dashboard:metrics:view`、`e2e_dash_noperm` 无按钮权限访客）、3 菜单（工作台/数据看板/按钮）、2 角色、9 条审批绑定（4 类流程）、27 条可见 + 1 条逻辑删除报销申请、85 条考勤记录（2026-12 60 条 + 2026-11 25 条）。默认近 90 天（2026-09-27~2026-12-25）看板实测 KPI：**2.64 小时 / 71.43% / ¥175,005.00 / 36.84%**。
- **Edge headless CDP E2E：63/63 PASS**（0 未捕获异常、0 console error、0 4xx/5xx 响应、0 网络加载失败）：
  - 登录页：深/浅主题切换；三层极光 24s 漂移；`::before` 噪点 SVG 纹理、深色 0.025 / 浅色 0.02、soft-light、180px 平铺；网格存在；`overflow: hidden`；reduced-motion 极光 `animation: none` 而静态噪点保留。
  - 真实 UI 登录后：初次加载捕捉到 KPI 计数中间态（显示值经历多个非终值中间状态后精确收敛，非直接跳到终值）；4 项终值与接口一致且 `text === aria-label`、`data-settled="true"`。
  - 背景层：`app-ambient` 3 层 radial + 24s `shell-aurora-drift`；`aurora-veil` 3 层 radial + 28.8s `shell-aurora-veil`；网格带径向遮罩；`::after` 噪点 0.025/soft-light/z-index 2；桌面可见 `backdrop-filter` 仍为 **6 个**（4 面板 + 侧栏 + 顶栏）。
  - 模块变色：4 张 KPI 双色 token 不同、顶栏 22s `dash-accent-shift`、光斑 24s `dash-module-breathe`；4 个面板模块专属类、双色渐变 token、26s `dash-panel-glow-a/b` 交叉呼吸、叠层 z-index 0 且内容 z-index 1。
  - 数字 spring：点击「近 30 天」后报销总额从 90 天终值出发，经多个中间值连续计数并精确吸附到 30 天新终值；切回 90 天后 4 项 KPI 恢复原终值并再次吸附。
  - 5 张 ECharts SVG 图表均正常渲染（5 个 `.echart-canvas` 均含 `<svg>`）。
  - 浅色主题：噪点 0.02、KPI 顶栏变色动画仍生效；390×844：`scrollWidth=390` 无横向溢出、KPI 单列、环境层仍铺底。
  - reduced-motion：AppShell 主极光/面纱、KPI 两伪元素、面板两伪元素 `animationName` 均为 `none`，静态噪点 0.025 保留；筛选切换时 `SpringNumber` 不经中间值直接吸附到 30 天新终值（`data-settled="true"` 且 `text === aria-label`），切回 90 天立即显示 `¥175,005.00`。
  - 无权限访客：重新加载注入访客会话后显示 `dashboard-forbidden`，期间 `/api/v1/dashboard/` 请求 **0** 个。
- 视觉目检：登录页深色、看板桌面深/浅主题、390px 移动端 screenshot 检查；极光/网格/噪点克制，KPI 卡片与 4 面板双色氛围光不遮挡文字与图表，深浅主题可读性正常。
- 清理：19900–19999 段 RBAC/角色菜单/审批绑定/报销/考勤/登录与操作日志全部清理为 **0**，Redis 测试库清空；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部释放；删除 `.tmp-task83/`。

### 10.7 已知限制与后续衔接

- KPI 卡微交互（悬停/按压等）与看板整体微交互打磨、玻璃元素数量/滚动/降级性能预算检查不在 Task8.3 范围，留 Task8.4；`DashboardView` 约 604 kB chunk 警告同样留 Task8.4 处理。
- 背景动画为 CSS 低频呼吸（22–28.8s），KPI 顶栏仅对 2px 伪元素做 `background-position` 动画（其余为 transform/opacity），面板双色叠层只做 opacity 交叉；若后续增加更多图层，应继续做性能预算评估，不做实时 blur 或高频重绘。
- 弹簧计数默认约 1.2s 收敛，大金额/百分比会经历中间值；E2E/截图需等待 `data-settled="true"` 再断言终值；`reduced-motion` 与不支持 rAF 的环境直接吸附终值。
- 噪点纹理通过 `tokens.css` 的 data URI 提供，增大约 1 KB CSS 体积；如后续压缩体积可评估构建期生成更小瓦片，但需保持 2%~3% 强度与灰度无彩噪点。
- E2E 使用的 19900–19999 段种子仅用于验证，已清理；`dashboard:metrics:view` 与看板菜单/路由生产种子仍留 Task10.2。

## 11. Task8.4 微交互打磨与性能预算收口（2026-12-25 21:54）

### 11.1 范围与代码变更

Task8.4 只改前端，无后端/接口/权限/表/迁移改动（Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**），不新增依赖。目标：打磨看板微交互，并对玻璃元素数量、滚动、动画、降级与 ECharts 拆包做性能预算收口。

| 文件 | 变更 | 职责 |
|---|---|---|
| `frontend/src/components/dashboard/echarts-loader.ts` | 新建 | `loadECharts()` 动态 `import('echarts/core')` / `echarts/charts` / `echarts/components` / `echarts/renderers`，首次加载注册 Bar/Line/Pie + Grid/Legend/Title/Tooltip + SVGRenderer，缓存 Promise；失败清空缓存允许下次重试；提供测试用 `resetEChartsLoader()` |
| `frontend/src/components/dashboard/EChartCanvas.vue` | 修改 | 改为 `onMounted` 后异步 `loadECharts()`，避免 ECharts 进入 `DashboardView` 路由 chunk；加载中 `data-chart-state="loading"`、`aria-busy="true"` 并显示“图表加载中…”占位；就绪 `"ready"`；失败 `"error"` 时显示“图表组件加载失败”、`重试`按钮（重新调用异步加载并重置状态）及刷新提示；加载期间 option 变化在就绪后应用最新值；加载完成前卸载或重复加载时通过 `disposed` 与 `loadToken` 防止竞态；就绪后正常 disconnect/dispose、移除 resize 监听 |
| `frontend/src/views/DashboardView.vue` | 修改 | 微交互：KPI 卡新增 `.kpi-card__spotlight` 鼠标追踪柔光（`--kpi-pointer-x/y`，触摸与 reduced-motion 不写入）；悬停图标上浮放大 + 背景增亮；4 个 `GlassSurface` 面板启用 `glow` 鼠标追踪柔光；刷新图标加载时 `.is-spinning` 旋转（0.9s linear，reduced-motion 关闭）。reduced-motion 新增 `.kpi-card`/spotlight/图标/刷新图标 `transition: none` 与 hover 位移归零，并覆盖 `.preset-chip`/`.field input` 过渡与预设按压缩放；eyebrow 更新为 `TASK 8.4 · LIQUID GLASS DATA DASHBOARD` |
| `frontend/src/design-system/GlassSurface.vue` | 修改 | `handlePointerMove` 在触摸设备或 `prefers-reduced-motion: reduce` 时跳过写入 `--pointer-x/y`；新增 `pointercancel` 清理坐标 |
| `frontend/src/components/dashboard/__tests__/EChartCanvas.spec.ts` | 修改 | 1 项扩为 5 项：异步加载后 SVG 初始化/更新/resize/清理；加载期间 option 变化应用最新值；加载失败降级文案与重试入口；失败后点击重试重新加载并完成初始化（含 loading 状态）；加载完成前卸载不初始化（mock `echarts-loader`） |
| `frontend/src/components/dashboard/__tests__/DashboardView.spec.ts` | 修改 | 9 项扩为 10 项：刷新按钮 loading 时图标 `is-spinning` 并在完成后移除；4 个 KPI spotlight/4 个面板 glow 存在；指针移动写入/离开清理坐标；reduced-motion 下不写入追踪坐标（GlassSurface 测试桩同步支持 `glow` 并渲染 `.glass-surface__glow`） |
| `docs/DASHBOARD.md`、`docs/PROGRESS.md` | 修改 | 记录 Task8.4 设计、性能预算实测与验证结果；`docs/API.md` 无接口变化未改 |

### 11.2 微交互打磨

- **KPI 卡**：鼠标移动时只在卡片元素上写入 `--kpi-pointer-x/y`（相对坐标），由 `.kpi-card__spotlight` 的 260px 径向柔光以 `opacity` 过渡显现（悬停目标 0.9）；`pointerleave`/`pointercancel` 清除坐标。保留既有悬停抬升 `translateY(-2px)`、顶部 2px 变色条和 24s 背景光斑；图标悬停上浮 1px + 放大 1.06。触摸（`pointerType === 'touch'`）与 reduced-motion 不追踪、不抬升。
- **玻璃面板**：4 个 `GlassSurface` 启用 `glow`，复用设计系统既有 `.glass-surface__glow` 径向柔光层（跟随 `--pointer-x/y` 更新，悬停/焦点可见），**不新增 backdrop-filter**；同时设计系统层统一在触摸与 reduced-motion 下跳过坐标写入，避免无意义的主线程指针计算。
- **刷新按钮**：加载期间“刷新数据”图标 `RefreshCw` 增加 `is-spinning`（0.9s 线性旋转），让已有 `MagneticButton` loading 状态有更明确的局部反馈；reduced-motion 下 `animation: none`。
- **降级与反馈**：ECharts 异步加载期间在图表容器内展示静态“图表加载中…”占位并标记 `aria-busy`；加载失败时容器切换为 `group` 角色提示“图表组件加载失败”，提供可聚焦的 `重试`按钮（再次调用 `loadECharts()`，加载中回到 loading，成功后初始化并应用最新 option），同时保留“多次失败请刷新页面”的提示。
- **可读性/焦点**：沿用全局 `:focus-visible` 焦点环与现有预设芯片/输入框 focus 样式；新交互只叠在视觉层，不改变按钮/表格/表单交互语义，图表 tooltip 仍由 ECharts 负责。

### 11.3 性能预算收口

| 预算项 | 目标 | 实测/处理 |
|---|---|---|
| `DashboardView` 路由 chunk | 消除 >500 kB 警告 | 拆分前 604.12 kB（gzip 203.73 kB）→ 拆分后 **46.48 kB（gzip 14.53 kB）**；ECharts 运行时改为图表挂载后异步加载 |
| ECharts 异步 chunk | 单 chunk ≤500 kB，不阻塞看板壳层 | `components` 258.32 kB、`charts` 257.88 kB、`parseGeoJson` 243.23 kB、`graphic` 148.48 kB、`customGraphicKeyframeAnimation` 143.82 kB、`renderers` 33.48 kB 等均 <500 kB；主入口 `index` 433.83 kB 未变；**构建无 chunk 体积警告** |
| Dashboard CSS | 可控增量 | 24.99 kB（gzip 4.17 kB），较 Task8.3 22.14 kB 增加约 2.85 kB（KPI 柔光、图标过渡、刷新旋转、图表加载/重试样式与降级规则） |
| 同视口玻璃/`backdrop-filter` 元素 | 5–8 个 | 1440px 桌面非 none 元素 **6 个**：侧边栏、顶栏、4 个玻璃面板；KPI 柔光与面板 glow 均不加 `backdrop-filter`；reduced-motion 下仍 6 个 |
| 运行中 CSS 动画 | 低频、小面积、伪元素优先 | 桌面初始稳定态运行中关键帧动画 **18 个**：AppShell 双层极光 2 + KPI 顶栏变色 4 + KPI 光斑 4 + 面板交叉呼吸 8；16 个模块动画全部落在 `::before`/`::after`，无布局属性动画；另可能短暂出现按钮 transition（非关键帧动画），预算上限按关键帧动画 ≤20 计 |
| DOM 规模 | 轻量 | 首屏稳定态 `document.querySelectorAll('*')` = **713** 个节点 |
| 页面滚动 | Lenis 平滑滚动可用 | 正常模式 `html[data-smooth-scroll="lenis"]`；1440px 滚轮 360 后 650ms `window.scrollY=318` |
| 内部滚动 | 不被 Lenis 劫持 | 390×844 排行明细表容器 `scrollWidth=357 > clientWidth=322`，横向滚轮后 `scrollLeft 0→35`，页面 `window.scrollY` 保持 `2549` 不变（`data-lenis-prevent` + 嵌套滚动兜底） |
| 移动端布局 | 390px 无横向溢出 | `scrollWidth=390`，KPI 单列，5 张 ECharts SVG 正常渲染 |
| reduced-motion 降级 | 动画/Lenis/ECharts/鼠标追踪全降级 | `html[data-smooth-scroll="native"]` 且无 `.lenis`；运行中关键帧动画 **0**；AppShell 主极光/面纱、KPI/面板伪元素 `animationName=none`；强制 `.is-spinning` 下刷新图标 `animationName=none`；全局降级使 spotlight/预设过渡时长 ≤0.01ms（`1e-05s`）；指针移动不写入追踪变量；30 天筛选切换时 `SpringNumber` 仅出现旧值 `¥16,200.00` / 占位 `—` / 新终值 `¥4,600.00`，无中间计数；ECharts 由既有 `animation=false/0` 配置无运行中动画，5 张图立即可用 |

### 11.4 前端测试与构建

- `pnpm test` → **33 个测试文件 238/238 PASS**（Task8.3 基线 33 文件 233 项 + Task8.4 新增 5 项：`EChartCanvas.spec.ts` 1→5、`DashboardView.spec.ts` 9→10）。
- `pnpm type-check`（`vue-tsc -b`）通过；`pnpm build` 通过（`✓ built in 5.62s`，无 >500 kB chunk 警告）。
- 产物核对：`DashboardView-*.js` 46.48 kB / gzip 14.53 kB；`DashboardView-*.css` 24.99 kB / gzip 4.17 kB；`index-*.js` 433.83 kB / gzip 148.83 kB。

### 11.5 真实浏览器 E2E（2026-12-25 21:54 重新执行）

- 环境：JDK 25 运行既有 `oa-boot-0.1.0-SNAPSHOT.jar`（后端无改动）+ Docker MySQL 8.4.13 / Redis 7.4.12 / MinIO + Vite `127.0.0.1:5173` + Edge headless CDP 9333（禁用扩展）；1440×1000 与 390×844。
- 临时种子 **19900–19999** 段：4 部门、5 用户（`e2e_dash_manager` 管理员含 `dashboard:metrics:view`，`e2e_dash_noperm` 无按钮权限但可进入看板路由）、2 角色、3 菜单（工作台 M / 数据看板 C / `dashboard:metrics:view` F）、9 条审批绑定（expenseFlow/leaveFlow/purchaseFlow/sealFlow 混合 COMPLETED/REJECTED/RUNNING/WITHDRAWN，其中 1 条 REJECTED 落在 30 天窗口外）、10 条报销申请（含 1 条逻辑删除；90 天总额 ¥16,200、30 天 ¥4,600）、26 条考勤记录（2026-12 22 条含 8 种状态 + 2026-11 4 条）。
- **Edge headless CDP E2E：39/39 PASS**，0 pageErrors、0 console.error、0 网络加载失败、0 非 2xx/3xx 响应：
  - 正常模式：Lenis 启用；eyebrow `TASK 8.4`；5 张 ECharts 均异步 `ready` 且含 SVG；4 个 KPI 终值 `1.55 小时 / 80.00% / ¥16,200.00 / 20.00%` 与 `aria-label` 一致；审批流程表 4 行、部门排行 `8,200 / 5,300 / 2,700`；`backdrop-filter` 6 个；KPI 4 个 spotlight / 面板 4 个 glow；运行中关键帧动画 18 个（AppShell 2 + 模块 16，模块全在伪元素）；DOM 713 节点。
  - 微交互：鼠标移到 KPI 卡片写入追踪坐标（如 `133px, 72.375px`），柔光 `opacity=0.9`、卡片 `transform=matrix(1, 0, 0, 1, 0, -2)`，移出后清空坐标且柔光归零；移到审批面板写入 `--pointer-x/y` 且 glow `opacity=1`。
  - 滚动：1440px 滚轮 360 后 650ms `window.scrollY=318`；390px 无横向溢出、KPI 单列、排行表容器 `scrollWidth=357 > clientWidth=322`，容器内横向滚动 `0→35` 且页面纵向 `2549` 不跳动。
  - reduced-motion：`native` 且无 Lenis；运行中关键帧动画 0；环境层与 KPI/面板伪元素 `none`；强制刷新图标 `is-spinning` 仍 `none`；spotlight/预设过渡降为 `1e-05s`；KPI 指针不写变量；30 天筛选时金额经旧值 `¥16,200.00` / 占位 `—` / 新终值 `¥4,600.00` 无中间值，筛选后 KPI 变为 `1.56 小时 / 100.00% / ¥4,600.00 / 20.00%`，5 张图立即可用。
  - 无权限访客：展示 `dashboard-forbidden`，0 图表，看板 API 请求 **0**。
- 视觉目检：桌面浅色/深色、390px 移动端与 reduced-motion 截图检查，KPI 柔光/面板 glow 克制、不遮挡指标与图表，浅深主题可读。
- 清理：19900–19999 段 RBAC/菜单/角色/用户/部门/审批绑定/报销/考勤/登录与操作日志清理复核均为 **0**，Redis `FLUSHDB`；停止后端/Vite/Edge，`docker compose down`（保留命名卷）后 8080/5173/9333/3307/6379/9000/9001 全部空闲；删除 `.tmp-task84/`。

### 11.6 已知限制与后续

- ECharts 改为异步加载后，看板首屏先渲染壳层/骨架，图表容器短暂显示“图表加载中…”占位并标记 `aria-busy`；图表库 chunk 加载失败时显示降级文案与 `重试`按钮（重新调用异步加载）；若浏览器缓存了失败的模块请求导致重试仍失败，提示刷新页面（成功路径下 Promise 缓存复用，不重复注册）。
- ECharts 运行时按内部模块拆为多个 <500 kB 异步 chunk，总量与同步打包时期相当，但不再阻塞看板路由 chunk，构建警告已消除；后续新增图表类型/组件仍应走按需注册。
- 桌面稳定态仍有 18 个低频 CSS 关键帧动画（22–28.8s），全部为 transform/opacity 或 2px 伪元素背景位移；按钮 transition 可能瞬时叠加，预算按关键帧动画 ≤20 计；若后续叠加背景/面板图层，应按本预算上限复核 `document.getAnimations()` 与玻璃数量，不做实时 blur 或高频重绘。
- `dashboard:metrics:view` 与看板菜单/路由生产种子仍待 Task10.2；E2E 临时种子不提交。
- `docs/API.md` 无后端接口/OpenAPI 版本变化（保持 `v0.19.0`），本轮未修改。