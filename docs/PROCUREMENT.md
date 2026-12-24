# 采购申请与用印申请业务（Task5.4）

> 适用范围：`POST/GET /api/v1/purchases/**`（采购申请）、`POST/GET /api/v1/seals/**`（用印申请）。
> 实现代码：`oa-business/.../procurement/**`（`config`/`spi`/`support`/`purchase`/`seal`）、`oa-boot/.../procurement/SystemProcurementEmployeeDirectory.java`、`oa-boot/.../dto/purchase/**`、`oa-boot/.../dto/seal/**`、`oa-boot/.../controller/PurchaseApplicationController.java`、`SealApplicationController.java`、`oa-workflow/.../config/FlowableMultiInstanceConfig.java`。
> 数据库迁移：`backend/oa-boot/src/main/resources/db/migration/V8__init_purchase_and_seal_application.sql`；流程模板：`backend/oa-boot/src/main/resources/processes/purchaseFlow.bpmn20.xml`、`sealFlow.bpmn20.xml`。
> OpenAPI：`v0.13.0`。

## 1. 总体设计

- **采购主子表**：`biz_purchase_apply` 保存采购单号、归档编号、申请人/部门快照、汇总金额、审批状态、流程实例与幂等键；`biz_purchase_item` 按提交顺序保存明细（物品名称、规格型号、计量单位、数量、单价、行金额、备注），外键 `ON DELETE CASCADE`。
- **采购金额只信明细**：请求不接收行金额与总金额；`PurchaseAmountCalculator` 逐行按「数量 × 单价」计算并 `setScale(2, UNNECESSARY)` 规范化（超过两位小数直接拒绝，不静默舍入），行金额上限 `1000000.00`，整单上限 `9999999.99`，`totalAmount` 由服务端汇总。
- **用印单表**：`biz_seal_apply` 保存用印单号、归档编号、申请人/部门快照、印章类型（六类）、用印文件名称、份数、用印日期、合同金额（可空按 `0.00` 处理）、合同相对方、备注、状态、流程实例与幂等键。
- **统一金额阈值分支**：采购按 `totalAmount`、用印按 `contractAmount` 与配置阈值 `oa.purchase.high-amount-threshold` / `oa.seal.high-amount-threshold`（默认 `50000.00`）比较，**严格大于**才判定为大额，流程进入总经理审批；恰好等于阈值不进入。
- **财务多实例会签**：两个流程在部门负责人审批后都进入 `financeCountersign` 并行多实例用户任务，审批人集合来自启用角色 `FINANCE`（配置可改）下全部启用用户（剔除申请人、去重、按用户 ID 升序），至少 2 人、最多 20 人；`completionCondition` 显式为全部实例完成（全员同意）才流转到网关。
- **归档编号**：单号 `PO-yyyyMMdd-<8位大写hex>` / `SL-yyyyMMdd-<8位大写hex>` 作为流程 `businessKey`；归档编号 `ARC-PO-yyyyMMdd-<8位大写hex>` / `ARC-SL-yyyyMMdd-<8位大写hex>`（即 `ARC-` + 单号）在提交时生成并预留，数据库唯一键保护；`archived_at` 提交时留空，审批通过时由 Task5.5 回调写入当前时间，驳回/撤回保持 `NULL`。
- **同事务启动流程**：采购为「主表 → 明细 → `WorkflowService.startProcess` → 回写流程实例 ID」，用印为「主表 → 启动流程 → 回写流程实例 ID」；任一步失败整体回滚，失败请求不占用幂等键。
- **任务边界**：审批终态回调已由 Task5.5 实现：`PurchaseProcessCallbackHandler`/`SealProcessCallbackHandler` 同事务条件更新 `biz_purchase_apply.status`/`biz_seal_apply.status`（`COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`），仅审批通过写入 `archived_at`，详见 `docs/CALLBACK.md`；本任务未改前端。

## 2. 数据模型（Flyway V8）

### 2.0 流程变量类型扩展

`wf_process_variable.variable_type` 的 CHECK 约束 `chk_wf_process_variable_type` 从 `STRING/BOOLEAN/NUMBER` 扩展为 `STRING/BOOLEAN/NUMBER/LIST`。`LIST` 仅接受 `List<String>`（最多 20 项、每项非空、长度 ≤128、不含英文逗号与换行），快照落库时以英文逗号拼接、读取时还原为 `List<String>`；用于 `financeApprovers` 多实例审批人列表。

### 2.1 采购申请主表 `biz_purchase_apply`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_no` | VARCHAR(32) UNIQUE | 采购单号 `PO-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey` |
| `archive_no` | VARCHAR(40) UNIQUE | 归档编号 `ARC-PO-YYYYMMDD-<8位大写十六进制>`（提交时预留） |
| `applicant_id` / `applicant_name` | BIGINT / VARCHAR(64) | 申请人 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT / VARCHAR(100) | 申请人部门 ID（数据权限归属列）与名称快照 |
| `title` / `remark` | VARCHAR(128) / VARCHAR(500) | 采购标题（必填）与备注（可选） |
| `total_amount` | DECIMAL(12,2) | 明细数量×单价汇总金额（服务端计算） |
| `status` | VARCHAR(16) | `RUNNING` / `APPROVED` / `REJECTED` / `WITHDRAWN`，默认 `RUNNING` |
| `process_definition_key` / `process_instance_id` | VARCHAR(64) / VARCHAR(128) | 流程 key（默认 `purchaseFlow`）与流程实例 ID |
| `request_id` | VARCHAR(64) NULL | 提交幂等键；唯一键 `(created_by, request_id)` |
| `archived_at` | DATETIME NULL | 归档时间（提交为空；审批通过由 Task5.5 回调写入，驳回/撤回保持 `NULL`） |
| `deleted` | TINYINT UNSIGNED | 逻辑删除位，默认 0 |
| `created_by` / `updated_by` | BIGINT | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 创建/更新时间 |

约束：`chk_biz_purchase_apply_status`、`chk_biz_purchase_apply_amount (total_amount > 0 AND total_amount <= 9999999.99)`、`chk_biz_purchase_apply_deleted`。索引：`uk_biz_purchase_apply_no`、`uk_biz_purchase_apply_archive_no`、`uk_biz_purchase_apply_requester_request`、申请人/部门/状态/流程实例二级索引。

### 2.2 采购明细子表 `biz_purchase_item`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_id` | BIGINT UNSIGNED | 主表 ID，外键 `fk_biz_purchase_item_apply` `ON DELETE CASCADE` |
| `sort_order` | INT UNSIGNED | 明细顺序（从 0 开始） |
| `item_name` | VARCHAR(128) | 物品名称（必填） |
| `specification` | VARCHAR(128) NULL | 规格型号（可选） |
| `unit` | VARCHAR(16) | 计量单位（必填，如 台/套/箱） |
| `quantity` | DECIMAL(10,2) | 数量（>0，≤99999.99，最多两位小数） |
| `unit_price` | DECIMAL(12,2) | 单价（元，>0，≤999999.99，最多两位小数） |
| `amount` | DECIMAL(12,2) | 行金额 = 数量 × 单价，精确两位，≤1000000.00 |
| `remark` | VARCHAR(200) NULL | 明细备注 |
| `created_at` | DATETIME | 创建时间 |

约束：`fk_biz_purchase_item_apply`（`ON DELETE CASCADE`）、`chk_biz_purchase_item_quantity`、`chk_biz_purchase_item_unit_price`、`chk_biz_purchase_item_amount`；索引 `(apply_id, sort_order, id)`。

### 2.3 用印申请表 `biz_seal_apply`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_no` | VARCHAR(32) UNIQUE | 用印单号 `SL-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey` |
| `archive_no` | VARCHAR(40) UNIQUE | 归档编号 `ARC-SL-YYYYMMDD-<8位大写十六进制>`（提交时预留） |
| `applicant_id` / `applicant_name` | BIGINT / VARCHAR(64) | 申请人 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT / VARCHAR(100) | 申请人部门 ID（数据权限归属列）与名称快照 |
| `title` | VARCHAR(128) | 用印标题/事由（必填） |
| `seal_type` | VARCHAR(16) | `OFFICIAL` 公章 / `CONTRACT` 合同章 / `FINANCE` 财务章 / `LEGAL` 法人章 / `HR` 人事章 / `OTHER` 其他 |
| `document_name` | VARCHAR(128) | 用印文件名称（必填） |
| `copies` | INT UNSIGNED | 用印份数（1–100） |
| `use_date` | DATE | 用印日期（2000–2100 且不得早于提交当天） |
| `contract_amount` | DECIMAL(12,2) | 涉及合同/文件金额（可空按 `0.00`，0–9999999.99） |
| `counterparty` | VARCHAR(128) NULL | 合同相对方/文件接收方（可选） |
| `remark` | VARCHAR(500) NULL | 用印备注（可选） |
| `status` | VARCHAR(16) | `RUNNING` / `APPROVED` / `REJECTED` / `WITHDRAWN`，默认 `RUNNING` |
| `process_definition_key` / `process_instance_id` | VARCHAR(64) / VARCHAR(128) | 流程 key（默认 `sealFlow`）与流程实例 ID |
| `request_id` | VARCHAR(64) NULL | 提交幂等键；唯一键 `(created_by, request_id)` |
| `archived_at` | DATETIME NULL | 归档时间（提交为空；审批通过由 Task5.5 回调写入，驳回/撤回保持 `NULL`） |
| `deleted` | TINYINT UNSIGNED | 逻辑删除位，默认 0 |
| `created_by` / `updated_by` | BIGINT | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 创建/更新时间 |

约束：`chk_biz_seal_apply_type`、`chk_biz_seal_apply_copies (copies >= 1 AND copies <= 100)`、`chk_biz_seal_apply_amount (contract_amount >= 0 AND contract_amount <= 9999999.99)`、`chk_biz_seal_apply_status`、`chk_biz_seal_apply_deleted`。索引：`uk_biz_seal_apply_no`、`uk_biz_seal_apply_archive_no`、`uk_biz_seal_apply_requester_request`、申请人/部门/状态/流程实例二级索引。

## 3. 校验与金额规则

### 3.1 采购申请

- `title` 必填、trim 后 ≤128；`remark` 可选、trim 后 ≤500（空白存 `null`）。
- `items` 至少 1 条、最多 50 条（`oa.purchase.max-items`，Bean Validation 容器上限 50 同步）；明细元素不可为空。
- 每条明细：`itemName` 必填 trim ≤128；`specification` 可选 ≤128；`unit` 必填 trim ≤16；`remark` 可选 ≤200；`quantity` 必填 `>0` 且最多 2 位小数、上限 `99999.99`；`unitPrice` 必填 `>0` 且最多 2 位小数、上限 `999999.99`。
- 行金额 = `quantity × unitPrice`，`setScale(2, UNNECESSARY)`，必须 `>0` 且 `≤1000000.00`；整单 `totalAmount` 为各行之和，上限 `9999999.99`；所有金额输出补足两位小数。
- 审批人：申请人须为启用用户且所属部门可用；部门负责人取 `sys_dept.leader_user_id`（须启用且非申请人）；财务会签集合取启用角色 `FINANCE` 全部启用用户剔除申请人后按 ID 升序取前 `max-countersign-users`（默认 20），不足 `min-countersign-users`（默认 2）报错；`totalAmount > highAmountThreshold` 时再解析启用角色 `GM` 下 ID 最小的启用用户（须启用且非申请人）。
- 落库顺序：先插入主表（并发同幂等键唯一键冲突返回 `409/40900 采购申请正在提交或幂等键冲突，请稍后重试`，不产生明细或流程副作用）→ 插入明细 → 启动流程 → 回写 `process_instance_id`；启动失败（定义未部署 404、挂起 409 等）整体回滚；流程意外立即结束返回 `409/40900 采购流程未产生审批任务，请检查流程定义配置`。

### 3.2 用印申请

- `title` 必填 trim ≤128；`sealType` 必填，trim 后转大写必须是六类印章之一（非法返回 `400/40000 用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER`）；`documentName` 必填 trim ≤128；`copies` 必填 1–`oa.seal.max-copies`（默认 100）；`useDate` 必填，年份 2000–2100 且不得早于提交当天（`400/40000 用印日期不能早于今天`）；`contractAmount` 可选，空按 `0.00`，范围 `0.00–9999999.99`、最多两位小数；`counterparty` 可选 ≤128；`remark` 可选 ≤500。
- 审批人解析与采购一致：部门负责人 → 财务多实例会签集合（≥2 人）→ `contractAmount > highAmountThreshold` 时总经理。缺部门负责人、财务人数不足、总经理缺失或与申请人冲突均返回 `400/40000`（消息见 `docs/API.md` §4.23）。
- 落库顺序：插入主表（唯一键冲突 `409/40900 用印申请正在提交或幂等键冲突，请稍后重试`）→ 启动流程 → 回写流程实例 ID；启动失败整体回滚；流程意外结束返回 `409/40900 用印流程未产生审批任务，请检查流程定义配置`。

## 4. 流程模板与变量

### 4.1 `purchaseFlow` / `sealFlow`

两个 BPMN 模板结构一致（`processes/purchaseFlow.bpmn20.xml`、`processes/sealFlow.bpmn20.xml`，不自动部署，需经流程定义管理接口部署）：

```text
start → deptApprove（部门负责人审批，${deptApprover}）
      → financeCountersign（财务会签，并行多实例：collection=${financeApprovers}，elementVariable=${financeApprover}）
      → amountGateway（排他网关，默认 flowNormalEnd）
          ├─ ${highAmount} → gmApprove（总经理审批，${gmApprover}）→ end
          └─ 默认 → end
```

财务会签 `multiInstanceLoopCharacteristics`：`isSequential="false"`、`flowable:collection="${financeApprovers}"`、`flowable:elementVariable="financeApprover"`、`completionCondition` 为 `${nrOfCompletedInstances == nrOfInstances}`（全部会签人同意才推进；任一实例驳回/流程撤回按 Flowable 语义终止）。每位会签人各得一条待办任务，`assignee` 为 `financeApprover` 当前值。

### 4.2 流程变量

| 变量 | 类型 | 采购 | 用印 | 说明 |
|---|---|---|---|---|
| `amount` | BigDecimal（NUMBER） | `totalAmount` | `contractAmount` | 金额（两位小数） |
| `highAmount` | Boolean | 是 | 是 | 是否严格大于阈值 |
| `title` | String | 是 | 是 | 标题/事由 |
| `itemCount` | Integer（NUMBER） | 是 | — | 采购明细条数 |
| `sealType` / `documentName` / `copies` | String / String / Integer | — | 是 | 用印信息 |
| `deptApprover` | String | 是 | 是 | 部门负责人用户 ID |
| `financeApprovers` | List\<String\>（LIST） | 是 | 是 | 财务会签审批人用户 ID 列表 |
| `financeApproverCount` | Integer（NUMBER） | 是 | 是 | 会签人数 |
| `gmApprover` | String | 仅大额 | 仅大额 | 总经理用户 ID |

调用 `WorkflowService.startProcess(processKey, applyNo, formKey, businessType, variables, Idempotency-Key)`，同时写入 `wf_business_binding`、`wf_process_variable`（`financeApprovers` 以 LIST 类型保存）与 `START` 审批记录。

### 4.3 并行多实例同步离开（关键修复）

Flowable 8 默认 `parallelMultiInstanceAsyncLeave=true`：非最后一位会签人同意时会投递 `parallel-multi-instance-complete` 异步作业，由异步执行器更新多实例计数与执行记录；紧接着下一位会签人提交任务时读到旧执行版本，与异步作业并发更新冲突，抛出 `FlowableOptimisticLockingException`（映射为 `409/40900 流程状态已被其他操作变更`）。

修复：`oa-workflow/.../config/FlowableMultiInstanceConfig.java` 注册 `EngineConfigurationConfigurer<SpringProcessEngineConfiguration>`（bean 名 `parallelMultiInstanceSyncLeaveConfigurer`），调用 `setParallelMultiInstanceAsyncLeave(false)`，让每个并行实例在审批事务内同步落库；不改变异步执行器与其它能力。`FlowableMultiInstanceConfigTest`（2 项）验证 Flowable 8 默认值为 `true`、配置后为 `false` 且 configurer bean 生效。

## 5. 提交幂等与归档编号

- 可选请求头 `Idempotency-Key`：`^[A-Za-z0-9._:-]{1,64}$`，非法 `400/40000 幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线`。
- 先按 `(created_by, request_id)` 查询已成功申请，存在即返回 `PurchaseSubmitResult` / `SealSubmitResult`（`idempotentReplay=true`，首次详情），不重复写库/启动流程，也不比较请求体差异。
- 失败请求不占用幂等键（事务回滚）；并发同键由唯一键兜底 `409/40900`。
- 所有提交成功都在主表同一行写入 `apply_no` 与 `archive_no`（`ARC-` + 单号）；二者分别由唯一键 `uk_*_no`、`uk_*_archive_no` 保护。`archived_at` 提交时为空，审批终态回调（Task5.5）仅在 `APPROVED` 时写入当前时间，驳回/撤回保持 `NULL`；条件更新同时校验 `status='RUNNING'` 与 `process_instance_id`，重复事件幂等忽略。

## 6. 权限、数据权限与审计

| 接口 | 权限 | 日志 |
|---|---|---|
| `POST /api/v1/purchases/applications` | `business:purchase:create` | `module=采购管理`、`operation=提交采购申请`、`type=CREATE` |
| `GET /api/v1/purchases/applications` | `business:purchase:list` | 只读不写日志 |
| `GET /api/v1/purchases/applications/{id}` | `business:purchase:list` | 只读不写日志 |
| `POST /api/v1/seals/applications` | `business:seal:create` | `module=用印管理`、`operation=提交用印申请`、`type=CREATE` |
| `GET /api/v1/seals/applications` | `business:seal:list` | 只读不写日志 |
| `GET /api/v1/seals/applications/{id}` | `business:seal:list` | 只读不写日志 |

- 列表/详情 Mapper 标注 `@DataPermission(table = "biz_purchase_apply")` / `@DataPermission(table = "biz_seal_apply")`，按 `created_by`/`dept_id` 应用 `SELF`/`DEPT`/`DEPT_AND_CHILD`/`ALL`；不可见详情统一 `404/40400 采购申请不存在: <id>` / `用印申请不存在: <id>`。
- 列表排序 `id DESC`；采购过滤 `status`、`keyword`（单号/归档编号/申请人姓名/标题模糊，≤64）；用印过滤 `status`、`sealType`、`keyword`（单号/归档编号/申请人姓名/标题/文件名称模糊，≤64）；`page≥1`、`size 1–100`（默认 20）。
- 操作日志由 `@OperationLog` 切面写入，成功与失败均记录（`status=0` 带 `error_msg`）；`@PreAuthorize` 拒绝不进入切面不写日志。无权限/菜单种子数据留待 Task10.2。

## 7. 配置项

| 环境变量 | YAML 属性 | 默认值 | 说明 |
|---|---|---|---|
| `OA_PURCHASE_PROCESS_KEY` | `oa.purchase.process-definition-key` | `purchaseFlow` | 采购流程定义 key |
| `OA_PURCHASE_FORM_KEY` | `oa.purchase.form-key` | `purchaseForm` | 采购表单标识 |
| `OA_PURCHASE_BUSINESS_TYPE` | `oa.purchase.business-type` | `purchase` | 业务类型 |
| `OA_PURCHASE_FINANCE_ROLE_CODE` | `oa.purchase.finance-role-code` | `FINANCE` | 财务会签角色编码 |
| `OA_PURCHASE_GM_ROLE_CODE` | `oa.purchase.gm-role-code` | `GM` | 总经理角色编码 |
| `OA_PURCHASE_HIGH_AMOUNT_THRESHOLD` | `oa.purchase.high-amount-threshold` | `50000.00` | 大额采购阈值（严格大于，0–9999999.99，最多两位小数） |
| `OA_PURCHASE_MIN_COUNTERSIGN_USERS` / `OA_PURCHASE_MAX_COUNTERSIGN_USERS` | `oa.purchase.min-countersign-users` / `max-countersign-users` | `2` / `20` | 财务会签最少/最多有效审批人数（1–20，最小不能大于最大） |
| `OA_PURCHASE_MAX_ITEMS` | `oa.purchase.max-items` | `50` | 单次采购明细上限（1–50） |
| `OA_SEAL_PROCESS_KEY` | `oa.seal.process-definition-key` | `sealFlow` | 用印流程定义 key |
| `OA_SEAL_FORM_KEY` | `oa.seal.form-key` | `sealForm` | 用印表单标识 |
| `OA_SEAL_BUSINESS_TYPE` | `oa.seal.business-type` | `seal` | 业务类型 |
| `OA_SEAL_FINANCE_ROLE_CODE` | `oa.seal.finance-role-code` | `FINANCE` | 财务会签角色编码 |
| `OA_SEAL_GM_ROLE_CODE` | `oa.seal.gm-role-code` | `GM` | 总经理角色编码 |
| `OA_SEAL_HIGH_AMOUNT_THRESHOLD` | `oa.seal.high-amount-threshold` | `50000.00` | 大额用印阈值（严格大于合同金额） |
| `OA_SEAL_MIN_COUNTERSIGN_USERS` / `OA_SEAL_MAX_COUNTERSIGN_USERS` | `oa.seal.min-countersign-users` / `max-countersign-users` | `2` / `20` | 财务会签最少/最多有效审批人数 |
| `OA_SEAL_MAX_COPIES` | `oa.seal.max-copies` | `100` | 单次用印最多份数（1–100） |

配置绑定由 `PurchaseProperties` / `SealProperties` 及 `ProcurementConfiguration` 完成，启动时归一化并校验（角色编码 `^[A-Za-z][A-Za-z0-9_]{0,63}$`，流程 key / formKey / businessType 非空限长，阈值两位小数，人数与条数范围）。

## 8. API 概览

- `POST /api/v1/purchases/applications` → `Result<PurchaseSubmitResult>`（`idempotentReplay` + `PurchaseApplicationDetail`：主表 + `items`）
- `GET /api/v1/purchases/applications` → `Result<PageResult<PurchaseApplicationSummary>>`
- `GET /api/v1/purchases/applications/{id}` → `Result<PurchaseApplicationDetail>`
- `POST /api/v1/seals/applications` → `Result<SealSubmitResult>`（`idempotentReplay` + `SealApplicationDetail`）
- `GET /api/v1/seals/applications` → `Result<PageResult<SealApplicationSummary>>`
- `GET /api/v1/seals/applications/{id}` → `Result<SealApplicationDetail>`

字段明细、请求示例与错误表见 `docs/API.md` §4.22（采购）与 §4.23（用印）。

## 9. 边界与后续衔接

- **审批回调（Task5.5，已实现）**：`PurchaseProcessCallbackHandler`/`SealProcessCallbackHandler` 监听流程终态事件，按 `apply_no + process_instance_id + status='RUNNING'` 原子更新 `biz_purchase_apply.status`/`biz_seal_apply.status`（`COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`），`archived_at = CASE WHEN status='APPROVED' THEN now ELSE archived_at END`，归档编号沿用提交时预留值，驳回/撤回不写归档时间；审批须经 `WorkflowService` 接口执行以触发回调，回调与命令同事务、重复事件/已终态幂等忽略。`WorkflowBusinessCallbackHttpIT` 已验证部门审批+两名财务并行会签通过后 `APPROVED` 且 `archivedAt` 非空、驳回/撤回终态且 `archivedAt` 为空，详见 `docs/CALLBACK.md`。
- **财务会签人数**：默认 `FINANCE` 角色启用用户至少 2 人（不含申请人）；`max-countersign-users` 超出时按用户 ID 升序截断前 N 人，人员不足返回 `400/40000` 且不落库。停用/删除用户后只统计启用用户。
- **申请人即审批人**：部门负责人、总经理与申请人相同直接拒绝；财务角色中申请人本人会被自动剔除，剔除后不足最少人数同样拒绝。
- **多实例并发**：已通过 `setParallelMultiInstanceAsyncLeave(false)` 消除非最后一位会签人同意时的异步乐观锁冲突；若未来引入大量并行实例或自定义异步任务，需要回归 `FlowableMultiInstanceConfigTest` 与 `PurchaseSealApplicationHttpIT` 的会签顺序场景。
- **前端**：本任务仅后端，未改前端；采购/用印前端列表与详情页面留待后续前端任务。

## 10. 测试与验证（2026-12-24）

### 10.1 单元测试（新增 31 项）

- `PurchaseAmountCalculatorTest`（6 项）：数量/单价两位小数规范化、行金额计算与上限、整单汇总、空值/零/负/三位小数拒绝、展示补零。
- `PurchaseApplicationServiceTest`（12 项）：主子表汇总与流程变量、低额/阈值边界/大额总经理分支、财务多实例审批人解析与不足报错、部门负责人/本人冲突、幂等重放零副作用、参数校验、唯一键冲突、流程立即结束与流程启动异常、分页与详情。
- `SealApplicationServiceTest`（9 项）：用印字段与类型校验、用印日期规则、合同金额规范化与阈值分支、多实例会签审批人、幂等重放、流程启动失败回滚、分页与详情。
- `FlowableMultiInstanceConfigTest`（2 项）：Flowable 8 默认 `parallelMultiInstanceAsyncLeave=true`，configurer 后为 `false` 且 bean 生效。
- 修改 `WorkflowServiceTest`、`WorkflowTrackingServiceTest`：补充 `List<String>` 变量校验、快照与还原断言。

### 10.2 真实环境集成测试（`PurchaseSealApplicationHttpIT`，6 项）

环境：MySQL 8.4.13 + Redis 7.4.12 + MinIO（`pgsty/minio:RELEASE.2026-08-04T00-00-00Z`），随机端口嵌入式 Tomcat，13000–13099 段临时 RBAC（含 `FINANCE`、`GM` 角色及部门负责人），部署前缀 `OA-PS-IT-`。

1. `purchaseSubmitAggregatesItemsStartsDeptTaskAndReplaysIdempotently`：主子表写入、明细汇总金额与行金额、归档编号 `ARC-PO-` 预留、流程绑定与 LIST 变量快照、幂等重放、参数校验、操作日志。
2. `purchaseHighAmountRunsUnanimousFinanceCountersignThenGmAndExactThresholdSkipsGm`：50000.01 财务 2 人会签（依次同意，全部同意才推进）→ 总经理 → 结束；恰好 50000.00 会签后直接结束；财务人数不足 `400` 不落库；审批记录与绑定状态校验。
3. `sealSubmitStartsCountersignFlowWithThresholdBranchAndArchiveNo`：用印低额/高额/空合同金额分支、归档编号 `ARC-SL-`、幂等、类型/日期/份数/金额校验、操作日志。
4. `workflowStartFailureRollsBackPurchaseAndSealThenSameKeyRetrySucceeds`：流程未部署返回 404，采购主表/明细与用印主表整体回滚，部署后同幂等键重试成功。
5. `dataPermissionsAndPermissionsFilterPurchaseAndSealQueries`：`SELF`/`DEPT`/`DEPT_AND_CHILD`/`ALL` 列表与详情隔离、状态/类型/关键字过滤、分页校验、403/401/404、只读不写日志。
6. `openApiAndFlywayV8SchemaContractMatchTask54`：OpenAPI `v0.13.0` 6 路径、Flyway V8、3 表/唯一键列/1 个 CASCADE 外键/11 个表级 CHECK、`chk_wf_process_variable_type` 含 `LIST` 与关键列。

### 10.3 验证结果

- 全量单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，**219/219 PASS**。
- 真实环境集成测试：`PurchaseSealApplicationHttpIT` **6/6 PASS**；全量 `*HttpIT` 回归结果见 `docs/PROGRESS.md` 与 `docs/API.md` §7.14。