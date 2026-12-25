# 考勤与年假统计（Task7.3）

> 实现日期：2026-12-25 · Flyway `V11__init_attendance_record.sql` · OpenAPI `v0.17.0`
> 后端入口：`AttendanceController`（`/api/v1/attendance`，9 个接口） · 前端入口：`AttendanceView.vue`（`/attendance`）
> 相关文档：`docs/API.md` §4.28 / §7.23、`docs/ER.md` §3.28、`docs/PROGRESS.md` Task7.3 执行记录

## 1. 范围与边界

本任务实现员工考勤打卡、管理员补录/修正考勤、月度考勤汇总，以及个人年假余额与全员年假统计：

- **员工打卡**：上班打卡、下班打卡，按标准上下班时间自动计算迟到/早退分钟数与工作时长。
- **考勤管理**：管理员在数据权限范围内分页查询考勤记录、查询员工选项、补录/修正考勤记录（按 `userId + attendanceDate` upsert）、查看月度汇总。
- **年假统计**：个人年度年假余额、12 个月使用分布、年假申请明细与状态计数；管理端在数据权限范围内查看全员年假汇总与员工分页。
- **不在范围**：考勤审批/请假联动自动生成考勤记录、排班表/节假日日历（应出勤工作日仅按周一至周五）、加班/调休、考勤机对接、导出与看板（看板在 Task8）。年假余额仍由 Task5.2 的 `leave_balance` 与请假流程维护，本任务只读。

## 2. 数据模型

Flyway **V11** `V11__init_attendance_record.sql` 新增 `attendance_record`（考勤日记录表）：

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `user_id` | BIGINT UNSIGNED | NOT NULL | 员工用户 ID（逻辑引用 `sys_user.id`） |
| `user_name` | VARCHAR(64) | NOT NULL | 保存时显示名快照（`COALESCE(NULLIF(real_name,''), username)`） |
| `dept_id` | BIGINT UNSIGNED | NOT NULL | 保存时部门快照（数据权限归属列） |
| `dept_name` | VARCHAR(100) | NULL | 保存时部门名称快照 |
| `attendance_date` | DATE | NOT NULL | 考勤日期 |
| `check_in_time` | DATETIME | NULL | 上班时间 |
| `check_out_time` | DATETIME | NULL | 下班时间 |
| `status` | VARCHAR(16) | NOT NULL | `NORMAL` / `LATE` / `EARLY_LEAVE` / `ABSENT` / `LEAVE` / `BUSINESS_TRIP` / `FIELD` / `REST` |
| `source` | VARCHAR(16) | NOT NULL DEFAULT `MANUAL` | `CLOCK` 员工打卡 / `MANUAL` 管理员补录或修正 |
| `late_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0 | 迟到分钟数（≤1440） |
| `early_leave_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0 | 早退分钟数（≤1440） |
| `work_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0 | 工作时长分钟（≤1440） |
| `remark` | VARCHAR(200) | NULL | 备注 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL`, `updated_by NULL` | 创建/更新人 |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建/更新时间 |

索引与约束：

- 唯一键 `uk_attendance_record_user_date(user_id, attendance_date)`：每个用户每个自然日最多一条记录（管理员补录走 upsert，保留原记录 ID）。
- 普通索引 `idx_attendance_record_date_status(attendance_date, status)`、`idx_attendance_record_dept_date(dept_id, attendance_date)`。
- CHECK：状态枚举、来源枚举、日期范围 `2000-01-01`–`2100-12-31`、上下班时间顺序、迟到/早退/工时 ≤1440。

考勤时间计算配置（`oa.attendance.*`，绑定 `AttendanceProperties`）：

| 配置项 | 默认 | 说明 |
|---|---|---|
| `oa.attendance.work-start` | `09:00` | 标准上班时间 |
| `oa.attendance.work-end` | `18:00` | 标准下班时间 |
| `oa.attendance.late-grace-minutes` | `0` | 迟到宽限分钟（0–240），晚于 `work-start + 宽限` 才算迟到 |
| `oa.attendance.early-leave-grace-minutes` | `0` | 早退宽限分钟（0–240），早于 `work-end - 宽限` 才算早退 |

年假未初始化默认额度沿用 `oa.leave.annual-default-days`（默认 `5.0` 天）。

## 3. 业务规则

### 3.1 打卡

- **上班打卡**：以服务器当前时间（秒精度，`Asia/Shanghai`）生成当天记录，来源 `CLOCK`；当天已有记录返回 `409/40900`「今日已打卡上班」（唯一键兜底并发重复打卡）。迟到分钟数 = `ceil(checkIn - (workStart + lateGrace))`，大于 0 时状态 `LATE`，否则 `NORMAL`。
- **下班打卡**：必须存在当天且已上班打卡的记录，否则 `409/40900`「请先完成上班打卡」；已打卡下班返回 `409/40900`「今日已打卡下班」。早退分钟数 = `ceil((workEnd - earlyGrace) - checkOut)`；状态优先级 `LATE > EARLY_LEAVE > NORMAL`；工作时长为上下班时间差向下取整分钟，上限 1440。
- 打卡只允许启用且未删除用户；所在部门停用的员工无法打卡（`requireActiveOperator` 校验启用用户及启用部门）。

### 3.2 管理员补录/修正

- 按 `(userId, attendanceDate)` upsert：已有打卡或补录记录均会被覆盖，记录 ID 不变，来源改为 `MANUAL`，备注/时间/状态/指标全部以本次请求为准；空备注存 `NULL`。
- 请求校验：
  - `userId` 必填正整数，目标员工必须启用且未删除、所属部门启用，否则 `404/40400`「员工不存在或已停用」；**目标员工必须位于当前操作人的数据权限范围内**，否则 `403/40300`「无权操作该员工的考勤记录」。
  - `attendanceDate` 必填，年份 2000–2100，不能晚于今天（`400/40000`）。
  - `status` 必填且为 8 种状态之一（忽略大小写、trim）。
  - `NORMAL` / `LATE` / `EARLY_LEAVE` 必须填写 `checkInTime`；其他状态可不填。
  - `checkInTime` / `checkOutTime` 若提供必须落在考勤日期当天；两者同时存在时下班必须晚于上班。
  - `remark` ≤200 字符。
- 迟到/早退/工时仍由上下班时间按 §3.1 口径计算落库（与服务端配置一致），`status` 使用管理员提交值（例如补录 `ABSENT`/`LEAVE`/`REST` 时不填时间、指标为 0）。

### 3.3 月度考勤汇总

- `requiredWorkdays`（单员工应出勤工作日）：统计范围内周一至周五天数；过去月份算整月，当月算至今天，未来月份为 0。
- `employeeCount`：数据范围内（可选 `deptId` 过滤）启用且未删除、所属部门启用的员工数；个人视图固定为 1。
- `totalExpectedDays = employeeCount × requiredWorkdays`。
- `presentDays = NORMAL + LATE + EARLY_LEAVE + BUSINESS_TRIP + FIELD`；`REST` 不计入出勤也不计入缺记录；`missingDays = max(0, totalExpectedDays - 工作日非 REST 记录数)`。
- `attendanceRate = presentDays / totalExpectedDays × 100`，四舍五入保留 2 位小数，分母为 0 时为 `0.00`。
- `lateOccurrences` 统计 `lateMinutes > 0` 的记录数，`earlyLeaveOccurrences` 统计 `earlyLeaveMinutes > 0` 的记录数；`workMinutes` 为范围内工时合计；`recordDays` 为记录总条数（含 REST）。

### 3.4 年假统计

- **个人年假**（`GET /annual-leave/me?year=`）：读取当前用户该年度 `leave_balance`；无记录时展示默认额度（`oa.leave.annual-default-days`）并标记 `initialized=false`，已用/冻结为 0。`availableDays = max(0, totalDays - usedDays - frozenDays)`，天数统一 1 位小数。
- 年假申请明细取 `biz_leave_apply` 中该年度（`start_date` 属于该年）的 **年假** 申请，按 `start_date DESC, id DESC`；状态计数包含 `APPROVED/RUNNING/REJECTED/WITHDRAWN/CLOSED`。
- **12 个月使用分布**固定返回 1–12 月（无数据月份为 `0.0`），按申请 **起始日期** 所属月份归属：`APPROVED` 记 `totalDays`；`CLOSED` 记 `totalDays - cancelledDays`（负数截为 0）；`RUNNING/REJECTED/WITHDRAWN` 不计入已休。
- **全员年假统计**（`GET /annual-leave/stats`）：员工范围 = 数据权限内启用且未删除、所属部门启用的用户（可按 `deptId`、`keyword` 过滤）；左连接当年 `leave_balance`，缺省额度取默认值并标记 `initialized=false`；汇总 `employeeCount/initializedCount/totalDays/usedDays/frozenDays/availableDays`，`utilizationRate = usedDays / totalDays × 100` 保留 2 位小数（分母 0 为 0.00）；员工分页按 `dept_id ASC, user_id ASC`，每行返回 `annualApplicationCount/runningCount/approvedCount/closedCount`。

## 4. 权限、数据范围与审计

| 权限标识 | 覆盖接口 |
|---|---|
| `business:attendance:list` | `GET /records/me`、`GET /annual-leave/me` |
| `business:attendance:clock` | `POST /clock-in`、`POST /clock-out` |
| `business:attendance:manage` | `GET /records`、`POST /records`、`GET /employees`、`GET /stats/monthly` |
| `business:attendance:annual:stats` | `GET /annual-leave/stats` |

- 管理端查询（记录分页、员工选项、月度汇总）及补录写入均按当前用户数据范围过滤：`ALL` 全公司、`SELF` 仅本人、`DEPT` 本部门、`DEPT_AND_CHILD` 本部门及下级、`NONE` 无数据；部门范围通过 `DataScopeService` 实时解析后在 SQL 中显式过滤（`recordScope` / `employeeScope`），不依赖 `@DataPermission` 拦截器。
- 越权：缺少按钮权限由 `@PreAuthorize` 返回 `403/40300` 且不写操作日志；补录目标员工超出数据范围同样返回 `403/40300`。
- 操作日志（模块「考勤管理」）：上班打卡（CREATE / 上班打卡）、下班打卡（UPDATE / 下班打卡）、补录/修正考勤（UPDATE / 补录考勤记录）；读接口不写日志。日志参数经切面脱敏截断。
- 未认证统一 `401/40100`；参数校验失败 `400/40001`（Bean Validation）或 `400/40000`（领域校验）。

## 5. 接口一览

前缀 `/api/v1/attendance`，完整字段/错误口径见 `docs/API.md` §4.28。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /records/me?month=yyyy-MM` | `list` | 本人月度考勤：记录列表（日期升序）、月度汇总、当天记录 `todayRecord`；`month` 缺省当月；非法月份 `400/40000` |
| `POST /clock-in` | `clock` | 上班打卡；重复 `409/40900` |
| `POST /clock-out` | `clock` | 下班打卡；未上班打卡/重复 `409/40900` |
| `GET /records` | `manage` | 分页：`month`（缺省当月）、`userId`、`deptId`、`status=ALL/合法状态`、`keyword`（≤64，姓名/用户名/备注）、`page`≥1、`size` 1–100；按 `attendance_date DESC, user_id ASC, id DESC` |
| `POST /records` | `manage` | 补录/修正：`{userId, attendanceDate, status, checkInTime?, checkOutTime?, remark?}`；upsert |
| `GET /employees?keyword=` | `manage` | 数据范围内启用员工选项（最多 200 条，按 `dept_id ASC, user_id ASC`） |
| `GET /stats/monthly?month=&deptId=` | `manage` | 月度汇总：`{month, requiredWorkdays, summary}` |
| `GET /annual-leave/me?year=` | `list` | 本人年度年假：余额、未初始化标记、状态计数、12 月使用分布、申请明细；`year` 缺省当年（2000–2100） |
| `GET /annual-leave/stats?year=&deptId=&keyword=&page=&size=` | `annual:stats` | 全员年假统计：`{year, summary, total, page, size, records[]}`；分页参数校验同上 |

## 6. 前端页面（`AttendanceView.vue`，路由 `/attendance`）

- 菜单组件白名单：`attendance/index`、`attendance-records/index` → `AttendanceView.vue`；导航图标 `Clock3`。页签按权限动态显示：
  - **我的考勤**：`business:attendance:list`；
  - **考勤管理**：`business:attendance:manage`；
  - **年假统计**：`business:attendance:list` 或 `business:attendance:annual:stats`。
  - 三者都无权限时显示「暂无可访问的考勤功能」空态且不发起考勤接口请求。
- **我的考勤**：今日打卡卡片（未打卡/已上班/已下班状态、上下班按钮仅在 `clock` 权限且满足条件时可点、非当前月份只读提示）、月份切换（切换前清空旧数据与防竞态 `AbortController`）、月度汇总卡、每日记录表。
- **考勤管理**：月份/部门/员工/状态/关键词筛选与重置、月度汇总卡、记录表（展示员工/部门/状态/上下班时间/迟到早退分钟/工时/来源/备注）、分页、补录/修正弹窗（`AttendanceRecordModal.vue`：员工下拉来自 `/employees`、日期不可晚于今天、状态与时间联动校验、编辑模式锁定员工与日期并回填、服务端错误横幅保留表单）、成功后刷新列表与月度汇总。
- **年假统计**：年份切换（±1 按钮与数字输入，越界回退）、个人年假余额 hero 卡 + 已用/冻结/可用 mini 卡 + 状态计数 chips（全部/已通过/审批中/已驳回/已撤回/已销假）、12 个月使用条、年假申请明细表；具备 `annual:stats` 时追加全员统计区（汇总卡、关键词筛选/重置、员工分页表）；仅 `annual:stats` 时隐藏个人余额但显示全员统计。
- 真实浏览器验证细节：`<input type="number">`/`select` 值统一以 `String(... ?? '').trim()` 处理；`FluidTabs` 在真实浏览器需真实鼠标事件切换（CDP 使用 `Input.dispatchMouseEvent`）；暗色/390px 响应式无横向溢出；所有异步请求带 `AbortController` 并在卸载时中止。

## 7. 验证口径

- 后端单元测试：`AttendanceServiceTest` **16/16**（打卡/迟到/早退/状态优先级/重复与并发、补录校验与数据范围拒绝、月视图、月度汇总工作日口径、记录分页、员工选项、个人年假余额与未初始化默认额度、全员年假统计、配置校验）；全量单测 **305/305 PASS**。
- 真实集成：`AttendanceHttpIT` **4/4**（含 V11 结构契约、OpenAPI `v0.17.0`、打卡全生命周期、补录/修正/权限/数据范围越权 `403`、筛选分页、月度汇总、年假个人与全员统计）；全量 `*IT` **88/88 PASS**。
- 前端：`pnpm type-check` 通过；`pnpm test` 23 个测试文件 **176/176 PASS**；`pnpm build` 通过（`AttendanceView` 分包 JS 54.38 kB / gzip 14.32 kB）。
- 真实浏览器 E2E：Edge headless CDP 经 Vite 代理 + 真实后端/MySQL/Redis/MinIO，**49/49 PASS**、0 未捕获异常/0 `console.error`/0 API 4xx-5xx；覆盖管理员三页签、上下班打卡、补录/修正、筛选重置、分页、个人与全员年假（2026/2025、关键词筛选、默认额度）、390×844 暗色无横向溢出、员工页签裁剪与打卡、无权限账号空态且零考勤请求。

## 8. 后续衔接与已知边界

- 4 个按钮权限与 `attendance/index`、`attendance-records/index` 菜单无种子数据，真实部署需在 Task10.2 初始化脚本中下发；前端菜单组件白名单已预留两种组件键。
- 月度统计的应出勤工作日只按周一至周五，不考虑法定节假日与调休；若后续引入节假日日历需扩展 `requiredWorkdays` 并同步单测与文档。
- 打卡/补录时间按服务端本地时区（`Asia/Shanghai`）解释并以无偏移 ISO 本地时间序列化；不做跨时区换算。
- 年假 12 个月分布按申请起始日期归属（非按天拆分到各月），`CLOSED` 扣减已销假天数；年假余额以 `leave_balance` 为准，本任务不修改余额。
- 补录不改变 `leave_balance` 或请假申请状态；考勤与请假审批目前未自动联动生成考勤记录。
- E2E 验证经验：复用同一 Edge `--user-data-dir` 可能导致本地开发服务器模块请求挂起（页面导航停在原路由、动态 import 无响应）；真实浏览器 E2E 前应清理/重建 Edge profile，并在每个账号登录前清空 `localStorage` 会话。