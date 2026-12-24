# 审批回调（Workflow Business Callback）

本文档描述 Task5.5 落地的审批终态回调机制：流程实例进入终态时，由工作流领域事件驱动业务单据状态自动流转、年假余额结算/释放，以及采购/用印归档时间写入。

## 1. 目标与范围

- 解决 Task5.2–Task5.4 遗留的“审批完成后业务单据仍停留 `RUNNING`”问题：流程经 `WorkflowService` 同意/驳回/撤回/启动进入终态时，业务表状态、年假余额与归档时间在同一事务内自动更新。
- 覆盖四个已有业务单据：
  - 请假（`biz_leave_apply` / `leave_balance`）
  - 报销（`biz_expense_apply`）
  - 采购（`biz_purchase_apply`）
  - 用印（`biz_seal_apply`）
- 不新增 HTTP 接口、不新增 Flyway 迁移、不改变既有请求/响应字段；OpenAPI 保持 `v0.13.0`。
- 不处理中间态（例如审批通过但仍有后续节点、驳回至中间节点重新办理），这些情况不发布终态事件，业务单据保持 `RUNNING`。

## 2. 领域事件契约

类型：`com.oa.workflow.event.WorkflowProcessEndedEvent`（`oa-workflow` 模块，不可变 `record`）。

| 字段 | 类型 | 说明 |
|---|---|---|
| `processInstanceId` | string | Flowable 流程实例 ID |
| `processDefinitionId` | string | 流程定义 ID |
| `processDefinitionKey` | string | 流程定义 key（如 `leaveFlow`） |
| `businessKey` | string | 业务标识（请假/报销/采购/用印单号 `LV-/EX-/PO-/SL-`） |
| `formKey` | string | 表单 key（如 `leaveForm`），无绑定时可为 `null` |
| `businessType` | string | 业务类型（`leave`/`expense`/`purchase`/`seal`），取绑定快照，无绑定时可为 `null` |
| `finalStatus` | string | 流程终态：`COMPLETED`（全部通过）/`REJECTED`（驳回终止）/`WITHDRAWN`（发起人撤回） |
| `action` | string | 触发动作：`START`/`APPROVE`/`REJECT`/`WITHDRAW` |
| `operatorId` | Long | 本次操作人用户 ID（解析失败/缺失为 `null`） |
| `occurredAt` | Instant | 事件发生时间（UTC） |

### 2.1 发布时机

`WorkflowService` 注入 `ApplicationEventPublisher`，在以下命令路径**仅当流程进入终态**时调用 `publishProcessEnded(...)` 同步发布事件：

| 命令 | 终态条件 | `finalStatus` | `action` |
|---|---|---|---|
| 启动流程 `startProcessInternal` | 流程启动后立即结束（无活动任务/无运行实例） | `COMPLETED` | `START` |
| 同意任务 `completeApprovedResult` | 流程实例结束 | `COMPLETED` | `APPROVE` |
| 驳回任务 `rejectInternal` | 无目标节点且流程终止结束 | `REJECTED` | `REJECT` |
| 驳回任务 `rejectInternal` | 带目标节点退回后流程仍结束（极端定义） | `REJECTED` | `REJECT` |
| 撤回流程 `withdrawInternal` | 撤回删除运行实例后 | `WITHDRAWN` | `WITHDRAW` |

非终态（同意后仍有后续任务、驳回至中间节点重新产生待办）不发布事件。事件中的 `businessType`/`formKey` 优先取 `WorkflowTrackingService.findBinding(businessKey, processInstanceId)` 的绑定快照；无绑定记录时仍发布事件但字段可为 `null`，由处理器匹配逻辑兜底。

## 3. 监听器与事务边界

- 监听器：`oa-business` 模块 `com.oa.business.callback.WorkflowBusinessCallbackListener`。
- 注解：`@EventListener` + `@Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)`。
- `MANDATORY` 强制监听器必须运行在已存在的事务中：`WorkflowService` 的启动/同意/驳回/撤回命令本身处于 Spring 事务，监听器与其共享同一物理事务，并由 Flowable 命令、追踪表更新、业务状态/余额更新共同提交或共同回滚。
- 由于 Spring `@EventListener` 默认同步执行，处理器抛出的 `BusinessException` 会穿过 `ApplicationEventPublisher.publishEvent` 直接中断 `WorkflowService` 命令并触发整笔事务回滚：Flowable 任务完成/历史记录、`wf_business_binding`、`biz_approval_record`、业务单据、年假余额全部恢复；`saveReplayAfterCommit` 不会写入 Redis 幂等结果，失败请求也不占用 `Idempotency-Key`，修正后可用同一幂等键重试。
- 监听器遍历 `List<BusinessProcessCallbackHandler>`，命中首个 `supports(event)` 的处理器执行后立即返回；没有处理器匹配时仅记录 debug 日志并静默忽略（兼容通用工作流测试或未接入回调的流程）。
- 空事件安全忽略；处理器内部对“业务单据不存在”或“单据已非 `RUNNING`”按幂等忽略，不抛异常。

## 4. 处理器 SPI 与匹配规则

- 接口：`BusinessProcessCallbackHandler`（`boolean supports(WorkflowProcessEndedEvent event)` + `void handle(WorkflowProcessEndedEvent event)`）。
- 抽象基类：`AbstractBusinessProcessCallbackHandler`，构造时传入配置的 `expectedBusinessType`、`expectedFormKey`、`expectedProcessDefinitionKey`；每个业务处理器读取自己的 `XxxProperties`（`oa.leave.*` / `oa.expense.*` / `oa.purchase.*` / `oa.seal.*`）。
- `supports(event)` 条件：
  1. `event` 非空，`businessKey` 与 `processInstanceId` 非空白；
  2. `finalStatus` 能映射到受支持的业务状态（`COMPLETED/REJECTED/WITHDRAWN`）；
  3. `businessType`、`formKey`、`processDefinitionKey` 三者任一与处理器配置值忽略大小写且 trim 后相等。
- 公共工具 `ProcessCallbackSupport`：
  - 状态映射：`COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`，其他返回 `null`；
  - 时间：`occurredAt == null` 取当前时间，否则按系统默认时区 `ZoneId.systemDefault()` 转 `LocalDateTime`；
  - 操作人：`operatorId != null` 用事件操作人，否则请假回退申请人 ID / 其他业务为 `null`（仅写入 `updated_by`）。

## 5. 四个业务处理器矩阵

| 业务 | 处理器 | 匹配配置值（默认） | `APPROVED` | `REJECTED` / `WITHDRAWN` | 幂等保护 |
|---|---|---|---|---|---|
| 请假 | `LeaveProcessCallbackHandler` | `businessType=leave`<br>`formKey=leaveForm`<br>`processKey=leaveFlow` | 条件更新 `biz_leave_apply.status`；年假类型结算冻结：`used_days += days`、`frozen_days -= days` | 条件更新状态；年假类型释放冻结：`frozen_days -= days` | 按 `apply_no + process_instance_id` 查单据；非 `RUNNING` 忽略；`UPDATE ... WHERE status='RUNNING' ...` 更新 0 行忽略 |
| 报销 | `ExpenseProcessCallbackHandler` | `businessType=expense`<br>`formKey=expenseForm`<br>`processKey=expenseFlow` | 条件更新 `biz_expense_apply.status=APPROVED`，`payment_status` 保持 `UNPAID` | 条件更新状态，`payment_status` 保持 `UNPAID` | `UPDATE ... WHERE apply_no=? AND process_instance_id=? AND status='RUNNING'` 更新 0 行忽略 |
| 采购 | `PurchaseProcessCallbackHandler` | `businessType=purchase`<br>`formKey=purchaseForm`<br>`processKey=purchaseFlow` | 条件更新状态；`archived_at = now`（归档编号提交时已预留） | 条件更新状态；`archived_at` 保持 `NULL` | 同上条件更新，更新 0 行忽略 |
| 用印 | `SealProcessCallbackHandler` | `businessType=seal`<br>`formKey=sealForm`<br>`processKey=sealFlow` | 条件更新状态；`archived_at = now` | 条件更新状态；`archived_at` 保持 `NULL` | 同上条件更新，更新 0 行忽略 |

### 5.1 年假余额结算与释放

- 请假处理器仅在 `leaveType = ANNUAL` 时触碰 `leave_balance`，结算年度取申请 `start_date` 所在自然年。
- 审批通过：`settleFrozenDays(userId, year, days, operatorId)` 执行 `used_days = used_days + days, frozen_days = frozen_days - days`，条件包含 `frozen_days >= days` 且 `deleted = 0`；更新 0 行抛 `BusinessException(CONFLICT, "年假余额状态异常，无法结算审批通过的冻结天数")` → HTTP `409/40900`。
- 驳回/撤回：`releaseFrozenDays(userId, year, days, operatorId)` 执行 `frozen_days = frozen_days - days`，条件包含 `frozen_days >= days` 且 `deleted = 0`；更新 0 行抛 `BusinessException(CONFLICT, "年假余额状态异常，无法释放驳回或撤回的冻结天数")` → HTTP `409/40900`。
- 余额异常抛错会回滚整笔审批命令（包含同事务已完成的 `finishRunning` 状态更新、Flowable 任务完成与追踪表更新），不会出现“单据已通过但余额未结算”或“余额已扣但任务仍在”的半成功状态。
- 年假审批通过后单据 `APPROVED`，可继续走既有销假流程：`POST /api/v1/leave/applications/{id}/cancel` 将 `APPROVED → CLOSED` 并按取消天数执行 `used_days -= cancelledDays`；Task5.5 集成测试已验证“通过结算 2 天 → 销假 1 天 → 已用恢复 1 天、可用恢复 4 天”。

## 6. 幂等与并发

- 所有条件更新均要求业务表当前 `status='RUNNING'` 且 `deleted=0`（报销/采购/用印同时匹配 `apply_no` 与 `process_instance_id`），重复事件或重放命令不会二次扣减余额/覆盖终态。
- 同一流程命令在 `WorkflowService` 幂等锁与 Redis 幂等结果保护下执行；监听器异常时事务回滚且 `afterCommit` 的幂等结果不落 Redis，允许同一 `Idempotency-Key` 安全重试。
- 年假余额更新使用条件 SQL 原子扣减，不依赖先查后改，且与状态条件更新同事务。

## 7. 失败语义

| 场景 | 结果 |
|---|---|
| 监听器抛 `BusinessException(CONFLICT, ...)`（如余额异常） | 审批 HTTP 返回 `409/40900` + 对应消息；任务仍活动、单据仍 `RUNNING`、绑定仍 `RUNNING`、余额保持原值；修正余额后同幂等键重试成功 |
| 事件无匹配处理器（通用工作流流程） | 工作流命令正常提交，无业务副作用 |
| 业务单据不存在（例如通用测试用 `leaveForm` 但无 `biz_leave_apply`） | 处理器静默忽略，不阻断流程终态 |
| 业务单据已非 `RUNNING`（已终态/已销假等） | 条件更新 0 行，静默忽略 |
| 非年假类型 | 仅更新请假单状态，不读写 `leave_balance` |

## 8. 扩展新业务处理器

1. 在 `oa-business` 的对应业务包或 `com.oa.business.callback` 下新增类实现 `BusinessProcessCallbackHandler`（或继承 `AbstractBusinessProcessCallbackHandler`），使用本业务配置的 `businessType/formKey/processDefinitionKey` 构造父类。
2. 在 Mapper 中提供带 `status='RUNNING' AND process_instance_id=?` 条件的原子更新 SQL，避免先查后改的并发覆盖。
3. 在 `handle` 中先校验终态、再执行条件更新；需要联动余额/额度时与状态更新同事务（不要单独 `REQUIRES_NEW`），并在失败时抛出明确 `BusinessException` 以回滚整笔审批。
4. 补充单元测试（`supports`、状态映射、幂等、异常）与真实 HTTP 集成测试；如新增状态/字段需同步 `docs/ER.md` 与 `docs/API.md`。

## 9. 测试口径

- 单元测试（共 20 项，位于 `oa-boot/src/test/java/com/oa/business/callback/`）：
  - `WorkflowBusinessCallbackListenerTest`（4）：首个支持处理器分发、无处理器/空事件安全、`@EventListener` + `@Transactional(MANDATORY)` 注解反射校验与终态映射、`ProcessCallbackSupport` 状态映射与匹配；
  - `LeaveProcessCallbackHandlerTest`（7）：匹配与终态限制、审批通过结算、驳回/撤回释放、非年假只改状态、缺失/非 RUNNING 幂等、条件更新 0 行不动余额、余额异常 409 回滚；
  - `ExpenseProcessCallbackHandlerTest`（3）、`PurchaseProcessCallbackHandlerTest`（3）、`SealProcessCallbackHandlerTest`（3）：状态更新、归档时间仅通过写入、幂等忽略；
  - `WorkflowServiceTest`（26）：验证终态事件发布（同意完成、驳回终止、撤回、启动即结束）与非终态不发布。
- 真实环境集成测试：`WorkflowBusinessCallbackHttpIT`（5 项，MySQL 8.4.13 + Redis 7.4.12 + Flowable 8 + 随机端口 HTTP，14000 段临时 RBAC，部署前缀 `OA-CB-IT-`）：
  1. 年假提交冻结 → 部门审批通过 → `APPROVED` 且冻结结算为已用 → 销假恢复已用/可用 → 病假审批通过仅改状态不影响余额；
  2. 年假驳回终止与撤回分别释放冻结天数，绑定状态 `REJECTED`/`WITHDRAWN`；
  3. 报销审批通过 `APPROVED` 且 `paymentStatus=UNPAID`；采购部门审批+两名财务并行会签通过后 `APPROVED` 且 `archivedAt` 非空；用印部门审批+两名财务并行会签通过后 `APPROVED` 且 `archivedAt` 非空；
  4. 报销驳回终止 `REJECTED`；采购撤回 `WITHDRAWN` 且 `archivedAt` 为空；用印驳回终止 `REJECTED` 且 `archivedAt` 为空；
  5. 人为制造年假余额冻结异常 → 审批 HTTP `409/40900` 且任务/单据/绑定/余额整体回滚 → 恢复余额后使用同一 `Idempotency-Key` 重试成功并完成结算。

## 10. 代码索引

| 组件 | 路径 |
|---|---|
| 终态事件 | `backend/oa-workflow/src/main/java/com/oa/workflow/event/WorkflowProcessEndedEvent.java` |
| 事件发布 | `backend/oa-workflow/src/main/java/com/oa/workflow/service/WorkflowService.java`（`publishProcessEnded`、`parseOperatorId`） |
| 监听器 | `backend/oa-business/src/main/java/com/oa/business/callback/WorkflowBusinessCallbackListener.java` |
| 处理器 SPI / 基类 / 工具 | `backend/oa-business/src/main/java/com/oa/business/callback/BusinessProcessCallbackHandler.java`、`AbstractBusinessProcessCallbackHandler.java`、`ProcessCallbackSupport.java` |
| 请假处理器 | `backend/oa-business/src/main/java/com/oa/business/callback/LeaveProcessCallbackHandler.java` |
| 报销处理器 | `backend/oa-business/src/main/java/com/oa/business/callback/ExpenseProcessCallbackHandler.java` |
| 采购处理器 | `backend/oa-business/src/main/java/com/oa/business/callback/PurchaseProcessCallbackHandler.java` |
| 用印处理器 | `backend/oa-business/src/main/java/com/oa/business/callback/SealProcessCallbackHandler.java` |
| 条件更新 SQL | `LeaveApplicationMapper`、`LeaveBalanceMapper`、`ExpenseApplicationMapper`、`PurchaseApplicationMapper`、`SealApplicationMapper` |
| 单元测试 | `backend/oa-boot/src/test/java/com/oa/business/callback/*Test.java`、`WorkflowServiceTest.java` |
| 集成测试 | `backend/oa-boot/src/test/java/com/oa/boot/it/WorkflowBusinessCallbackHttpIT.java` |

相关文档：`docs/FLOWABLE.md`、`docs/LEAVE.md`、`docs/EXPENSE.md`、`docs/PROCUREMENT.md`、`docs/ER.md`、`docs/API.md`。