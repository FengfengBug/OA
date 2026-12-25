# 数据看板指标 API（Task8.1）

> 实现日期：2026-12-25 · Flyway 保持 `V12__init_sys_file.sql`（无新增迁移）· OpenAPI `v0.19.0`
> 后端入口：`DashboardController`（`/api/v1/dashboard`，3 个只读接口）、`DashboardMetricsService`、`DashboardMetricsMapper`/XML
> 相关文档：`docs/API.md` §4.30 / §7.25、`docs/ER.md` §4、`docs/PROGRESS.md` Task8.1 执行记录
> 范围说明：本任务仅交付后端聚合指标 API；ECharts 玻璃主题看板页面、背景动效与微交互在 Task8.2–Task8.4 实现，未提前开发。

## 1. 范围与边界

本任务提供数据看板所需的只读聚合指标，全部权限统一为 `dashboard:metrics:view`，按当前用户数据范围（`ALL / SELF / DEPT / DEPT_AND_CHILD / NONE`）过滤，并支持可选 `deptId` 在可见范围内二次筛选：

- **审批效率**：流程实例状态计数、审批通过率、平均审批耗时（秒与小时），以及按流程定义 key 拆分。
- **部门报销排行**：部门维度的报销申请单量、状态拆分、申请总金额与已通过金额排行，含未截断的部门总数与全局总额。
- **月度考勤看板**：复用考勤月度汇总口径，补充固定 8 状态分布与当月每日统计（覆盖全月日期）。

不在范围：

- 不新建表/列、不新增 Flyway 迁移、不写入任何业务或审计数据（只读接口不记 `@OperationLog`）。
- 不修改审批流程、报销或考勤写入逻辑。
- 不提供前端页面/图表/筛选器；不提供权限菜单种子（留 Task10.2）。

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