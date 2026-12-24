# 请假申请业务（Task5.2）

- 更新日期：2026-12-24
- 状态：Task5.2 已完成；Task5.5 已接入审批终态回调（自动更新状态与结算/释放年假余额）
- 范围：请假申请主子表与逐工作日明细、年假余额冻结/恢复、销假、请假流程启动、分页/详情/余额查询与 HTTP API；Task5.5 通过 `WorkflowBusinessCallbackListener` + `LeaveProcessCallbackHandler` 在流程终态自动将请假单从 `RUNNING` 更新为 `APPROVED/REJECTED/WITHDRAWN` 并结算/释放年假余额（详见 `docs/CALLBACK.md`）。不包含 Task6.4 的前端发起申请页面。
- 相关文档：接口字段与错误码见 `docs/API.md` §4.20；表结构见 `docs/ER.md` §3.14–§3.16；流程引擎能力见 `docs/FLOWABLE.md`。

## 1. 总体设计

请假模块位于 `oa-business`（`com.oa.business.leave`），不依赖 Web/Security/MyBatis-Plus 数据权限上下文之外的框架细节：

1. **日期计算**：`LeaveDateCalculator` 是纯函数，负责把起止日期与时段展开为逐工作日明细（`FULL=1.0`、`AM/PM=0.5`），并在销假时按实际结束边界计算已使用天数与取消天数。
2. **业务编排**：`LeaveApplicationService` 负责参数校验、主子表落库、年假余额冻结/恢复、流程变量组装、调用 `WorkflowService.startProcess` 启动流程、幂等重放与销假状态校验；所有写操作在同一 Spring 事务内完成。
3. **端口适配**：`oa-business` 通过 SPI `LeaveEmployeeDirectory` 查询启用员工/部门/角色负责人，由 `oa-boot` 的 `SystemLeaveEmployeeDirectory` 基于 `sys_user`/`sys_dept`/`sys_role` 实现；不把安全上下文直接引入业务模块。
4. **流程模板**：内置 BPMN 模板 `backend/oa-boot/src/main/resources/processes/leaveFlow.bpmn20.xml`（流程 key `leaveFlow`），但 `flowable.check-process-definitions=false`，不会随应用启动自动部署；需通过流程定义管理接口 `POST /api/v1/workflow/definitions/deploy` 部署后使用。
5. **表结构**：Flyway `V6__init_leave_application.sql` 创建 `leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail` 三张表（详见 `docs/ER.md` §3.14–§3.16）。

## 2. 数据模型

### 2.1 主表 `biz_leave_apply`

- `apply_no` 为业务单号，格式 `LV-YYYYMMDD-<8位大写十六进制随机串>`，全局唯一，同时作为工作流 `businessKey`。
- `applicant_id/applicant_name/dept_id/dept_name` 在提交时快照申请人信息；`created_by` 与 `dept_id` 为数据权限归属列（`created_by = applicant_id`）。
- `leave_type`：`ANNUAL` 年假 / `COMPENSATORY` 调休 / `SICK` 病假 / `PERSONAL` 事假 / `MARRIAGE` 婚假 / `MATERNITY` 产假 / `BEREAVEMENT` 丧假。
- `start_date/end_date/start_period/end_period/total_days` 保存申请边界与汇总天数（步长 0.5，`0 < total_days <= 60`）；`start_period`/`end_period` 仅 `AM`/`PM`。
- `status`：`RUNNING` 审批中 / `APPROVED` 审批通过 / `REJECTED` 已驳回 / `WITHDRAWN` 已撤回 / `CLOSED` 已销假。
- `request_id` 为可选提交幂等键，唯一键 `(created_by, request_id)`；未传时为 `NULL`（MySQL 唯一索引允许多个 `NULL`）。
- 销假字段：`actual_end_date`、`actual_end_period`、`cancelled_days`、`cancel_reason`、`cancelled_at`、`cancelled_by`。
- `deleted` 为逻辑删除标记（当前无删除接口，新建恒为 0）。

### 2.2 明细表 `biz_leave_apply_detail`

- 按工作日逐行保存请假时段：`period` 取 `FULL`/`AM`/`PM`，`days` 与时段由 CHECK 约束绑定（`FULL=1.0`，`AM/PM=0.5`）。
- 唯一键 `(apply_id, leave_date, period)`；外键 `fk_biz_leave_apply_detail_apply` 引用主表 `id`，`ON DELETE CASCADE`。
- `remark` 预留为明细备注（当前提交路径不写入）。

### 2.3 年假余额表 `leave_balance`

- 唯一键 `(user_id, balance_year)`；`balance_year` 限制 2000–2100。
- `total_days` 年度总额度、`used_days` 已使用、`frozen_days` 审批中冻结；CHECK 约束保证三者非负且 `used_days + frozen_days <= total_days`。
- 首次发起年假申请时按配置 `oa.leave.annual-default-days`（默认 5.0 天）惰性初始化；其他类型请假不读写该表。

## 3. 工作日与时段规则

- 工作日定义为周一至周五，当前**未接入法定节假日与调休日历**；周末自动跳过，后续可在考勤模块扩展。若日期范围内没有工作日返回 `400/40000 请假日期范围内没有工作日`。
- 单日：
  - `AM → PM` 为 `FULL` 1.0 天；
  - `AM → AM` 为 `AM` 0.5 天；
  - `PM → PM` 为 `PM` 0.5 天；
  - `PM → AM` 返回 `400/40000 同一天请假开始时段不能晚于结束时段`。
- 多日：开始日 `startPeriod=AM` 记 `FULL`，`PM` 记 `PM`；结束日 `endPeriod=PM` 记 `FULL`，`AM` 记 `AM`；中间工作日均为 `FULL`。
- 边界校验（均为 `400/40000`）：
  - `startDate`/`endDate` 为空（Bean Validation `40001` 或领域校验）；
  - `startDate > endDate` → `请假开始日期不能晚于结束日期`；
  - 跨自然年 → `请假日期不能跨自然年，请按年度拆分申请`；
  - 年份不在 2000–2100 → `请假日期年份必须在 2000~2100 之间`；
  - 自然日跨度 > `oa.leave.max-calendar-span-days`（默认 92）→ `请假日期跨度不能超过 92 个自然日`；
  - 汇总天数 > `oa.leave.max-apply-days`（默认 60）→ `单次请假天数不能超过 60 天`；
  - `startPeriod`/`endPeriod` 非 `AM`/`PM` → `开始时段只支持 AM 或 PM` / `结束时段只支持 AM 或 PM`；为空时分别默认 `AM`/`PM`。

## 4. 年假余额状态机与并发语义

| 阶段 | 余额变化 | 负责代码 |
| --- | --- | --- |
| 提交年假申请 | `frozen_days += total_days`（原子条件 `total_days - used_days - frozen_days >= days`） | `LeaveApplicationService.submit` |
| 提交非年假申请 | 不读写 `leave_balance` | `LeaveApplicationService.submit` |
| 审批通过 | `LeaveProcessCallbackHandler` 同事务将请假单置 `APPROVED`；年假类型结算 `frozen_days -= days`、`used_days += days`（条件 `frozen_days >= days`） | `LeaveProcessCallbackHandler` / `LeaveBalanceMapper.settleFrozenDays` |
| 驳回/撤回 | `LeaveProcessCallbackHandler` 同事务将请假单置 `REJECTED`/`WITHDRAWN`；年假类型释放 `frozen_days -= days`（条件 `frozen_days >= days`） | `LeaveProcessCallbackHandler` / `LeaveBalanceMapper.releaseFrozenDays` |
| 销假 | 年假申请 `used_days -= cancelled_days`（原子条件 `used_days >= cancelled_days`） | `LeaveApplicationService.cancel` |

- 冻结采用单条原子 `UPDATE ... WHERE total_days - used_days - frozen_days >= #{days}`，并发提交不会超额冻结；影响行数为 0 时重新读取余额并返回 `400/40000 年假余额不足：当前可用 X 天，本次申请 Y 天`。
- 余额不足发生在主表与明细写入之后，异常使整个事务回滚，不会留下请假单、明细或部分冻结；测试也断言失败请求不占用幂等键。
- `GET /api/v1/leave/balances/me` 在余额记录不存在时按默认额度返回 `totalDays/availableDays=默认额度、usedDays/frozenDays=0、initialized=false`，**不落库**；首次提交年假时才会创建余额行。
- 年度归属按 `startDate.getYear()`；由于不允许跨自然年，`startDate` 与 `endDate` 年份必然一致。
- 余额恢复采用原子 `UPDATE ... WHERE used_days >= #{days}`；影响行数为 0 返回 `409/40900 年假余额状态异常，无法恢复销假天数` 并回滚。
- Task5.5 审批终态回调与销假互补：审批通过/驳回/撤回时年假余额条件更新影响 0 行分别返回 `409/40900 年假余额状态异常，无法结算审批通过的冻结天数` / `年假余额状态异常，无法释放驳回或撤回的冻结天数`，并回滚整笔审批命令（含 Flowable 任务、流程绑定与请假单状态）；详细事务边界见 `docs/CALLBACK.md`。非年假类型（病假/事假等）审批回调只更新单据状态，不读写 `leave_balance`。

## 5. 流程启动与 BPMN 模板

### 5.1 模板结构

`processes/leaveFlow.bpmn20.xml`：

```text
start(提交请假申请)
  → deptApprove(部门负责人审批, assignee=${deptApprover})
  → daysGateway(请假天数是否大于3天, default=flowShortEnd)
      ├─ ${days > 3} → gmApprove(总经理审批, assignee=${gmApprover}) → end
      └─ 默认分支 → end
```

- 短假（`totalDays <= 3`）：仅部门负责人审批；长假（`totalDays > 3`）：部门负责人审批后流转至总经理审批。
- 模板中的流程 key 为 `leaveFlow`，与 `oa.leave.process-definition-key` 默认值一致；若修改配置，需要部署同 key 的流程定义。
- 流程部署仍由 Task4.2 的流程定义管理负责；本任务未自动部署模板，测试在用例内通过部署接口/仓库服务部署。

### 5.2 启动变量与审批人解析

启动时传入 `WorkflowService.startProcess` 的上下文字段：
- 流程定义 key：`oa.leave.process-definition-key`（默认 `leaveFlow`）
- `businessKey`：请假单号 `applyNo`
- `formKey`：`oa.leave.form-key`（默认 `leaveForm`）
- `businessType`：`oa.leave.business-type`（默认 `leave`）
- `Idempotency-Key`：请求头中的提交幂等键（可选）

流程变量（均为 `WorkflowService` 允许的标量类型）：

| 变量 | 类型 | 说明 |
| --- | --- | --- |
| `leaveType` | string | 标准化的请假类型 |
| `days` | number | 申请总天数（如 `3.0`、`5.0`；追踪表 `value_text` 去尾零存 `3`/`5`） |
| `startDate` / `endDate` | string | `yyyy-MM-dd` |
| `startPeriod` / `endPeriod` | string | `AM`/`PM` |
| `deptApprover` | string | 部门负责人用户 ID 字符串 |
| `gmApprover` | string | 总经理用户 ID 字符串，仅 `days > 3` 时传入 |

审批人解析：
- **部门负责人**：申请人所属部门 `sys_dept.leader_user_id`，且该负责人必须是启用且未删除用户、所属部门启用且未删除；否则 `400/40000 所属部门未配置有效负责人，无法发起请假流程`。负责人等于申请人本人 → `400/40000 申请人不能同时作为部门审批人，请联系管理员配置部门负责人`。
- **总经理**：`days > 3` 时取启用角色 `oa.leave.gm-role-code`（默认 `GM`）下按 `sys_user.id ASC` 的第一个启用且未删除用户；缺失 → `400/40000 未找到有效的总经理审批人（角色 GM），3 天以上请假无法发起流程`；等于申请人本人 → `400/40000 申请人不能同时作为总经理审批人`。
- 申请人账号必须启用且所属部门启用；否则 `401/40100 当前用户不存在、已停用或所属部门不可用`。
- 流程启动在同一事务中；流程定义不存在、挂起或任何启动异常都会回滚主表、明细与年假冻结。流程若意外立即结束（未产生任何审批任务）返回 `409/40900 请假流程未产生审批任务，请检查流程定义配置` 并回滚。

## 6. 提交幂等

- 请求头 `Idempotency-Key` 可选；去掉首尾空白后须匹配 `^[A-Za-z0-9._:-]{1,64}$`，否则 `400/40000 幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线`。
- 幂等键按操作人隔离：`(created_by, request_id)` 唯一。重复提交同操作人相同键时，直接返回首次申请详情并置 `idempotentReplay=true`，不重复冻结年假、不重复启动流程、不重复写绑定。**重放时不比较本次请求体与首次请求体是否一致**，以首次结果为准。
- 失败请求不写入 `biz_leave_apply`，因此不占用幂等键，修复后可同键重试。
- 并发同键提交由唯一键兜底，后到请求返回 `409/40900 请假申请正在提交或幂等键冲突，请稍后重试`；主表插入在余额冻结之前，冲突不会留下余额冻结副作用。
- `WorkflowService.startProcess` 的幂等键直接复用 `Idempotency-Key`（无键时为 `null`），避免业务幂等与流程幂等分裂。

## 7. 销假

- 仅**申请人本人**可办理（非本人 `403/40300 仅申请人本人可办理销假`），且当前状态必须为 `APPROVED`：
  - `CLOSED` → `409/40900 请假申请已销假，不能重复办理`；
  - `RUNNING` → `409/40900 请假申请尚未审批通过，不能办理销假`；
  - `REJECTED`/`WITHDRAWN` → `409/40900 当前状态的请假申请不能办理销假`。
- 请求字段 `actualEndDate`（必填，须在 `startDate..endDate` 闭区间内）、`actualEndPeriod`（`AM`/`PM`，默认 `PM`）、`reason`（可选，≤500）。
- **实际结束边界含该时段**：该日期及之前视为已请假，之后自动取消。
  - 原明细为 `FULL` 时，`actualEndPeriod=AM` 仅计 0.5 天（下午取消），`PM` 计 1.0 天；
  - 原明细为 `AM` 时无论结束时段均计 0.5 天；原明细为 `PM` 时仅 `PM` 计 0.5 天、`AM` 不计；
  - 示例：周一至周三 3 天年假（3 条 `FULL`），实际结束周二 `AM` → 已使用 1.5 天，取消 1.5 天；实际结束周三 `AM` → 已使用 2.5 天，取消 0.5 天。
- `takenDays <= 0` → `400/40000 实际结束时间不能早于请假开始时间`；`cancelledDays <= 0` → `400/40000 实际结束时间需早于原请假结束时间，无可销假天数`；日期越界 → `400/40000 实际结束日期必须在请假开始日期与结束日期之间`。
- 状态更新使用原子 `UPDATE ... WHERE status='APPROVED' AND applicant_id=当前用户 AND deleted=0` 置 `CLOSED` 并写实际结束信息、取消天数、时间、办理人；影响行数为 0 → `409/40900 请假申请状态已变更，请刷新后重试`。
- 年假申请在同一事务内恢复 `used_days -= cancelledDays`；非年假不读写 `leave_balance`。
- 销假不修改原始明细表 `biz_leave_apply_detail`（保留原申请明细作为审计依据），取消天数与边界落在主表字段。

## 8. 权限、数据权限与审计

| 权限标识 | 覆盖接口 | 操作日志 |
| --- | --- | --- |
| `business:leave:list` | 分页、详情、我的年假余额 | 不写（只读） |
| `business:leave:create` | 提交请假申请 | `module=请假管理`, `operation=提交请假申请`, `type=CREATE` |
| `business:leave:cancel` | 办理销假 | `module=请假管理`, `operation=办理销假`, `type=UPDATE` |

- 数据权限：`LeaveApplicationMapper.selectScopedPage` / `selectScopedById` 标注 `@DataPermission(table = "biz_leave_apply")`。`SELF` 按 `created_by`、`DEPT` 按 `dept_id`、`DEPT_AND_CHILD` 按部门子树、`ALL` 不过滤；详情与销假先经数据权限范围查询，不可见或不存在统一 `404/40400 请假申请不存在: <id>`，不泄露单据是否存在。
- 提交幂等键查询 `selectByRequesterAndRequestId` 仅按 `created_by` + `request_id` 内部查询，不加数据权限注解；销假 `closeApproved` 原生 `UPDATE` 显式带 `applicant_id` 条件，并在服务层二次校验本人。
- 余额查询 `GET /balances/me` 只查当前登录用户；余额表不做数据权限过滤。
- 提交/销假失败（含 Bean Validation 与领域异常）由 `@OperationLog` 记录失败审计 `status=0` 与 `error_msg`；权限不足（`@PreAuthorize` 拒绝）不进入控制器切面，不写操作日志。
- 菜单/按钮种子数据留待 Task10.2；当前无内置权限初始化。

## 9. 配置项（`oa.leave.*`）

| 配置 | 环境变量 | 默认值 | 约束 |
| --- | --- | --- | --- |
| `process-definition-key` | `OA_LEAVE_PROCESS_KEY` | `leaveFlow` | ≤64 |
| `form-key` | `OA_LEAVE_FORM_KEY` | `leaveForm` | ≤128 |
| `business-type` | `OA_LEAVE_BUSINESS_TYPE` | `leave` | ≤64 |
| `gm-role-code` | `OA_LEAVE_GM_ROLE_CODE` | `GM` | 字母开头，仅字母/数字/下划线，≤64 |
| `annual-default-days` | `OA_LEAVE_ANNUAL_DEFAULT_DAYS` | `5.0` | 0–60，一位小数，且不大于 `max-apply-days` |
| `max-apply-days` | — | `60` | 1–60 |
| `max-calendar-span-days` | — | `92` | `max-apply-days`–366 |

`LeaveProperties` 在 Spring Boot 绑定配置时完成上述校验，非法配置启动 fail-fast。

## 10. API 概览

详细字段、校验与错误表见 `docs/API.md` §4.20；OpenAPI 版本 `v0.11.0`。

| 方法与路径 | 权限 | 说明 |
| --- | --- | --- |
| `POST /api/v1/leave/applications` | `business:leave:create` | 提交请假申请；可选 `Idempotency-Key`；返回 `LeaveSubmitResult(idempotentReplay, application)` |
| `GET /api/v1/leave/applications` | `business:leave:list` | 分页查询；`page/size/status/leaveType/keyword`；按 `id DESC`；返回 `PageResult<LeaveApplicationSummary>` |
| `GET /api/v1/leave/applications/{id}` | `business:leave:list` | 数据权限范围内详情（含 `details`）；不可见 `404/40400` |
| `POST /api/v1/leave/applications/{id}/cancel` | `business:leave:cancel` | 办理销假；返回 `LeaveApplicationDetail` |
| `GET /api/v1/leave/balances/me` | `business:leave:list` | 查询当前用户指定年度（`year` 默认当前年）年假余额 |

## 11. 边界与后续衔接

- **Task5.5（已实现）**：审批回调监听器负责在流程终态自动更新请假单状态与余额：同意 → `APPROVED`、`frozen_days → used_days`；驳回 → `REJECTED`、释放冻结；撤回 → `WITHDRAWN`、释放冻结。审批/驳回/撤回应通过 `WorkflowService`（`/api/v1/workflow/tasks/{taskId}/approve|reject`、`/api/v1/workflow/instances/{processInstanceId}/withdraw`）执行，回调与工作流命令同事务提交/回滚；`WorkflowBusinessCallbackHttpIT` 已覆盖通过结算、驳回/撤回释放、非年假只改状态及余额异常回滚重试，详见 `docs/CALLBACK.md`。
- **Task6.4（未实现）**：发起请假申请的前端页面、动态表单与列表/详情交互不在本任务范围；本任务未改动前端。
- **Task10.2（未实现）**：`business:leave:list/create/cancel` 的菜单/按钮种子与演示数据留待后续初始化。
- 法定节假日/调休日历未接入，当前仅按周一至周五计算工作日。
- 无请假单修改、删除接口；流程撤回由 Task4.3 工作流接口负责，其与请假单状态的联动已由 Task5.5 回调实现（撤回后单据 `WITHDRAWN` 并释放年假冻结）。
- 无跨年额度结转/调整接口；额度初始化后如需手工调整需后续管理端或运维脚本（当前无接口）。

## 12. 测试与验证

### 12.1 单元测试

- `LeaveDateCalculatorTest`（7 项）：单日 AM/PM/FULL、多日首尾时段截取、周末跳过、空工作日/倒置日期/同一天 PM→AM/跨年/跨度与天数上限、默认时段、销假边界与 FULL 拆分。
- `LeaveApplicationServiceTest`（14 项）：类型/事由/时段校验、年假冻结与余额不足、非年假不动余额、幂等重放与请求键格式、部门负责人/总经理解析与本人冲突、流程启动失败回滚、流程立即结束 409、分页/详情、销假本人/状态/边界/年假恢复/非年假不动余额/余额异常回滚等（Mockito 单元测试）。

### 12.2 真实环境集成测试

`LeaveApplicationHttpIT`（5 项，随机端口嵌入式 Tomcat + MySQL 8.4.13 + Redis 7.4.12，11000 段临时 RBAC）：

1. `submitAnnualLeaveDeductsBalanceStartsWithDeptTaskAndReplaysIdempotently`：余额初始 `initialized=false`；提交 3 天年假生成主子表（3 条 FULL 明细）、冻结 3 天、流程绑定 `leaveFlow/leaveForm/leave/RUNNING`、变量快照与 `deptApprove` 待办；同幂等键重放不重复冻结/启动；新键再次申请 3 天触发余额不足且不落库、写失败审计；病假不动余额；操作日志字段与只读零日志。
2. `workflowStartFailureRollsBackAndLongLeaveRoutesToGeneralManager`：未部署流程定义时 404 并回滚主表/明细/余额/绑定、写失败审计；重试同键成功；2 天病假部门审批后直接结束；5 天事假携带 `gmApprover`，部门审批后流转总经理审批并结束；验证 Task5.5 前请假单保持 `RUNNING`。
3. `listAndDetailApplyDataPermissionAndButtonPermissions`：`SELF`/`DEPT`/`DEPT_AND_CHILD`/`ALL` 四种数据范围列表与详情隔离、过滤分页排序、`401/40100`、`403/40300` 且不写日志、Bean Validation `40001` 与领域校验 `40000`、关键字/非法状态/不存在 404。
4. `cancelApprovedAnnualLeaveRestoresUsedDaysAndRejectsInvalidOperations`：模拟 `APPROVED` 且 `frozen→used`；非本人销假 403；实际结束等于原结束无可销天数 400；实际结束 `2026-12-29 AM` 取消 1.5 天并恢复 `used_days`；重复销假 409；`RUNNING` 销假 409；销假操作日志字段。
5. `openApiFlywayV6SchemaContractMatchTask52`：OpenAPI `v0.11.0` 含 5 个新路径与摘要；Flyway V6 三表、唯一键、外键 `ON DELETE CASCADE`、CHECK 约束、`deleted` 默认值等结构契约；全部测试数据零残留（含 Flowable 运行/历史表、追踪表、RBAC、日志、Redis）。

### 12.3 验证结果

- 后端 `.\mvnw.cmd -B clean package`：7 模块 BUILD SUCCESS，全量单元测试 **168/168 PASS**（`oa-common` 5 + `oa-boot` 163；其中新增 `LeaveDateCalculatorTest` 7 + `LeaveApplicationServiceTest` 14）。
- `LeaveApplicationHttpIT`：**5/5 PASS**。
- 全量 `*IT`（10 个测试类，`OA_RUN_MYSQL_IT=true`）：**59/59 PASS**（新增 5 + 既有 54）；Flyway 自动应用 V6；既有 6 个 HTTP IT 的 OpenAPI 断言已同步为 `v0.11.0`。
- 验证后资源清理：11000 段临时 RBAC、`biz_leave_apply`/`biz_leave_apply_detail`/`leave_balance`、三张工作流追踪表、Flowable 业务表、`sys_oper_log`/`sys_login_log` 均 0 行；Redis 无残留；`docker compose down` 后 3307/6379/8080/5173 未监听，命名卷保留。