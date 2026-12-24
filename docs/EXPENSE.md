# 报销申请业务（Task5.3）

> 适用范围：`POST/GET /api/v1/expenses/**`（发票上传/下载/删除、报销申请提交、分页与详情）。
> 实现代码：`oa-business/.../expense/**`、`oa-boot/.../expense/**`、`oa-boot/.../storage/**`、`oa-boot/.../controller/ExpenseApplicationController.java`、`oa-boot/.../dto/expense/**`。
> 数据库迁移：`backend/oa-boot/src/main/resources/db/migration/V7__init_expense_application.sql`；流程模板：`backend/oa-boot/src/main/resources/processes/expenseFlow.bpmn20.xml`。
> OpenAPI：`v0.12.0`。

## 1. 总体设计

- **主表 + 明细子表 + 发票元数据**：`biz_expense_apply` 保存单号、申请人/部门快照、明细汇总金额、审批状态、打款状态（初始 `UNPAID`）、流程实例与幂等键；`biz_expense_item` 保存费用明细；`biz_expense_invoice` 保存已上传发票元数据（对象键、SHA-256、大小、服务端识别的内容类型）。发票二进制存 MinIO，不写数据库。
- **金额只信明细汇总**：提交接口不接收客户端总金额；`ExpenseAmountCalculator` 对每条明细规范化到两位小数并求和，拒绝空值、≤0、超两位小数、单条 > 1,000,000.00、整单 > 9,999,999.99。
- **发票两阶段绑定**：先调用上传接口拿到发票 ID（`applyId=null`，仅上传人可见/可删/可下载），再在提交报销时通过 `invoiceIds` 原子绑定；已绑定发票不可删除，下载权限跟随所属报销申请数据权限。
- **同事务启动流程**：主表 → 明细 → 发票原子绑定 → `WorkflowService.startProcess` 启动 `expenseFlow` → 回写流程实例 ID；任一步失败整体回滚，发票元数据回到未绑定状态，MinIO 文件保留可重试。
- **审批回调（Task5.5）**：`ExpenseProcessCallbackHandler` 在流程终态同事务条件更新 `biz_expense_apply.status`（`COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`），单据已非 `RUNNING` 或不存在时幂等忽略，详见 `docs/CALLBACK.md`。
- **打款与前端**：财务打款动作（`payment_status` 流转、`paid_at`/`paid_by` 写入）仍不在范围，审批通过后 `payment_status` 保持 `UNPAID`；本任务未改前端。

## 2. 数据模型（Flyway V7）

### 2.1 主表 `biz_expense_apply`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_no` | VARCHAR(32) UNIQUE | 报销单号 `EX-YYYYMMDD-<8位大写十六进制>`，同时作为流程 `businessKey` |
| `applicant_id` / `applicant_name` | BIGINT / VARCHAR(64) | 申请人 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT / VARCHAR(100) | 申请人部门 ID（数据权限归属列）与名称快照 |
| `title` / `remark` | VARCHAR(128) / VARCHAR(500) | 标题（必填）与备注（可选） |
| `total_amount` | DECIMAL(12,2) | 明细金额汇总（服务端计算） |
| `status` | VARCHAR(16) | `RUNNING` / `APPROVED` / `REJECTED` / `WITHDRAWN`，默认 `RUNNING` |
| `payment_status` | VARCHAR(16) | `UNPAID` / `PAID`，默认 `UNPAID`（本任务只初始化为 `UNPAID`） |
| `process_definition_key` / `process_instance_id` | VARCHAR(64) / VARCHAR(128) | 流程 key（默认 `expenseFlow`）与流程实例 ID |
| `request_id` | VARCHAR(64) NULL | 提交幂等键；唯一键 `(created_by, request_id)` |
| `paid_at` / `paid_by` | DATETIME / BIGINT NULL | 打款时间与操作人（后续打款任务写入） |
| `deleted` | TINYINT UNSIGNED | 逻辑删除位，默认 0 |
| `created_by` / `updated_by` | BIGINT | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 创建/更新时间 |

约束：`chk_biz_expense_apply_status`、`chk_biz_expense_apply_payment`、`chk_biz_expense_apply_amount (total_amount > 0 AND total_amount <= 9999999.99)`、`chk_biz_expense_apply_deleted`。索引：`uk_biz_expense_apply_no`、`uk_biz_expense_apply_requester_request`、申请人/部门/状态/打款状态/流程实例二级索引。

### 2.2 明细表 `biz_expense_item`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_id` | BIGINT UNSIGNED | 主表 ID，外键 `fk_biz_expense_item_apply` `ON DELETE CASCADE` |
| `sort_order` | INT UNSIGNED | 明细顺序（从 0 开始） |
| `expense_date` | DATE | 费用发生日期（2000–2100 且不得晚于提交当天） |
| `category` | VARCHAR(16) | `TRAVEL` / `TRANSPORT` / `HOTEL` / `MEAL` / `OFFICE` / `COMMUNICATION` / `OTHER` |
| `description` | VARCHAR(200) | 费用说明（必填） |
| `amount` | DECIMAL(12,2) | 费用金额（>0 且 ≤9,999,999.99） |
| `remark` | VARCHAR(200) NULL | 明细备注 |
| `created_at` | DATETIME | 创建时间 |

约束：`chk_biz_expense_item_category`、`chk_biz_expense_item_amount`；索引 `(apply_id, sort_order, id)`、`(expense_date)`。

### 2.3 发票元数据表 `biz_expense_invoice`

| 列 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT UNSIGNED PK | 主键 |
| `apply_id` | BIGINT UNSIGNED NULL | 绑定后的报销申请；上传后未提交时为 `NULL`；外键 `ON DELETE CASCADE` |
| `uploaded_by` | BIGINT UNSIGNED | 上传人用户 ID（逻辑引用） |
| `original_name` | VARCHAR(255) | 原始文件名（去除路径、trim、拒绝控制字符） |
| `object_key` | VARCHAR(500) UNIQUE | MinIO 对象键 `expense-invoices/yyyy/MM/<32位小写十六进制>.<pdf\|jpg\|png>` |
| `content_type` | VARCHAR(128) | 服务端按魔数识别：`application/pdf` / `image/jpeg` / `image/png` |
| `size_bytes` | BIGINT UNSIGNED | 字节数（>0） |
| `sha256` | CHAR(64) | 文件 SHA-256 小写十六进制 |
| `created_at` | DATETIME | 上传时间 |

约束：`fk_biz_expense_invoice_apply` `ON DELETE CASCADE`、`chk_biz_expense_invoice_size`、`chk_biz_expense_invoice_content_type`、`chk_biz_expense_invoice_sha256 (CHAR_LENGTH(sha256)=64)`；唯一键 `uk_biz_expense_invoice_object_key`，索引 `apply_id`、`(uploaded_by, created_at)`。

## 3. 发票上传/下载/删除

- **格式校验**：仅接受扩展名 `pdf` / `jpg` / `jpeg` / `png`，并按文件头魔数识别真实类型（PDF `%PDF-`、PNG 8 字节签名、JPEG `FF D8 FF`）；扩展名与内容不一致返回 `400/40000 发票文件内容与扩展名不匹配，仅支持真实的 PDF、JPG、PNG 文件`，扩展名不支持返回 `400/40000 发票文件仅支持 PDF、JPG、PNG 格式`。客户端声明的 `Content-Type` 被忽略。
- **大小与数量**：空文件 `400/40000 发票文件不能为空`；单张默认上限 10MB（`oa.expense.max-invoice-size-mb`，框架 multipart 单文件上限 12MB 留余量）→ `400/40000 发票文件大小不能超过 10MB`；单用户待提交（未绑定）发票默认最多 50 张 → `400/40000 待提交发票数量已达上限（50 张），请先提交或删除`。
- **MinIO 存储**：`ExpenseInvoiceStorage` SPI + `MinioExpenseInvoiceStorage` 适配（`io.minio:minio:9.0.4`，另显式引入 `com.squareup.okhttp3:okhttp-jvm:5.5.1`，因为 okhttp 5 的 `okhttp` 制品仅为 KMP 元数据，Maven 不解析 Gradle module 元数据）。客户端按需惰性创建，首次操作确保桶存在（默认 `oa-files`，IT 使用 `oa-it-test`）；未配置凭据/网络失败统一 `500/50000 发票存储服务暂不可用，请稍后重试`；应用启动不强制连通 MinIO。对象键随机生成，SQL 唯一键兜底；元数据插入失败补偿删除已上传对象。
- **删除**：仅上传人本人且 `apply_id IS NULL` 可删；先条件删除元数据（`DELETE ... WHERE id=? AND uploaded_by=? AND apply_id IS NULL`），再删除 MinIO 对象；已绑定返回 `409/40900 发票已关联报销申请，不能删除`；非本人/不存在统一 `404/40400 发票不存在: <id>`。
- **下载**：未绑定发票仅上传人可下载；已绑定发票通过 `ExpenseApplicationMapper.selectScopedById(applyId)` 按所属报销申请的数据权限校验；不可见统一 `404/40400 发票不存在: <id>`。响应直接输出字节流（非 `Result`），`Content-Type` 为服务端识别值，`Content-Disposition: attachment`（UTF-8 文件名），`Cache-Control: no-store`。

## 4. 提交规则与金额计算

- 标题必填、trim 后 ≤128；备注可选、trim 后 ≤500（空白存 `null`）。
- 明细至少 1 条、默认最多 50 条；每条日期非空、年份 2000–2100、不得晚于当天；类别 trim 并转大写后必须是七类之一；说明必填 ≤200；明细备注可选 ≤200。
- 金额：`setScale(2, UNNECESSARY)`（超过两位小数直接拒绝，不静默四舍五入）、必须 >0、单条 ≤`1000000.00`、整单汇总 ≤`9999999.99`；输出统一补足两位小数。
- 发票：`invoiceIds` 可选、数量上限 `oa.expense.max-invoices`（默认 20）、ID >0、禁止重复；校验存在、属于当前上传人（否则 `400/40000 发票不存在或无权使用: <id>`）、尚未绑定（否则 `409/40900 发票已关联其他报销申请: <id>`）；绑定使用单条原子 `UPDATE ... WHERE uploaded_by=? AND apply_id IS NULL AND id IN (...)`，影响行数不等于 ID 数量返回 `409/40900 发票已被其他报销申请使用或状态已变更，请刷新后重试`。
- 审批人：申请人必须是启用用户且所属部门启用；部门负责人取 `sys_dept.leader_user_id`（须启用且非申请人本人，否则 `400/40000`）；当 `totalAmount > oa.expense.finance-threshold-amount`（默认 `5000.00`）时需要财务审批人，取启用角色 `FINANCE`（`oa.expense.finance-role-code`）下 ID 最小的启用用户（须非申请人本人，否则 `400/40000`）。
- 落库顺序：先插入主表（并发同幂等键在唯一键失败 `409/40900 报销申请正在提交或幂等键冲突，请稍后重试`，避免产生明细/绑定/流程副作用）→ 插入明细 → 绑定发票 → 启动流程 → 回写 `process_instance_id`；`startProcess` 失败（定义未部署 404、挂起 409 等）整体回滚；流程意外立即结束返回 `409/40900 报销流程未产生审批任务，请检查流程定义配置`。

## 5. 流程模板与变量

`processes/expenseFlow.bpmn20.xml`（`expenseFlow`，不自动部署，需通过流程定义管理接口部署）：

```text
start → deptApprove（部门负责人审批，assignee=${deptApprover}）
      → amountGateway（排他网关，默认 flowSmallEnd）
          ├─ ${needFinance} → financeApprove（财务会签，assignee=${financeApprover}）→ end
          └─ 默认 → end
```

提交时流程变量：`amount`（BigDecimal 汇总金额）、`needFinance`（Boolean，按配置阈值计算，避免 BPMN 写死 5000 与配置漂移）、`title`、`itemCount`、`deptApprover`（字符串用户 ID）；`needFinance=true` 时增加 `financeApprover`。调用 `WorkflowService.startProcess("expenseFlow", applyNo, "expenseForm", "expense", variables, Idempotency-Key)`，自动写入标准变量与 `wf_business_binding`/`wf_process_variable`/`START` 审批记录。

> **注意**：当前 `financeApprove` 是**单人财务节点**（启用角色 `FINANCE` 下首个启用用户），不是多实例会签；真正的多级/多人会签留待后续任务。审批终态回调已由 Task5.5 实现：流程全部通过 → `APPROVED`，驳回终止 → `REJECTED`，撤回 → `WITHDRAWN`，打款状态保持 `UNPAID`；回调与工作流命令同事务，审批中（非终态）单据保持 `RUNNING`。

## 6. 提交幂等

- 可选请求头 `Idempotency-Key`：`^[A-Za-z0-9._:-]{1,64}$`，非法 `400/40000`。
- 先按 `(created_by, request_id)` 查询已成功申请，存在即返回 `ExpenseSubmitResult(idempotentReplay=true, 首次详情)`，不重复写库/绑定/启动流程，也不比较请求体差异。
- 失败请求不占用幂等键（事务回滚）；并发同键由唯一键兜底返回 `409/40900`。

## 7. 权限、数据权限与审计

| 接口 | 权限 | 日志（`module=报销管理`） |
|---|---|---|
| `POST /api/v1/expenses/applications` | `business:expense:create` | `operation=提交报销申请`，`type=CREATE` |
| `GET /api/v1/expenses/applications` | `business:expense:list` | 只读不写日志 |
| `GET /api/v1/expenses/applications/{id}` | `business:expense:list` | 只读不写日志 |
| `POST /api/v1/expenses/invoices`（multipart 字段 `file`） | `business:expense:create` | `operation=上传发票`，`type=CREATE` |
| `DELETE /api/v1/expenses/invoices/{id}` | `business:expense:create` | `operation=删除发票`，`type=DELETE` |
| `GET /api/v1/expenses/invoices/{id}/download` | `business:expense:list` | 只读不写日志 |

- 列表/详情 Mapper 标注 `@DataPermission(table = "biz_expense_apply")`，按 `created_by`/`dept_id` 应用 `SELF`/`DEPT`/`DEPT_AND_CHILD`/`ALL`；不可见详情统一 `404/40400 报销申请不存在: <id>`。
- 列表排序 `id DESC`；过滤 `status`、`paymentStatus`、`keyword`（单号/申请人姓名/标题模糊，≤64）；`page≥1`、`size 1–100`（默认 20）。
- 操作日志由 `@OperationLog` 切面写入，成功与失败均记录（`status=0` 带 `error_msg`）；`@PreAuthorize` 拒绝不进入切面不写日志。无权限/菜单种子数据留待 Task10.2。

## 8. 配置项

| 环境变量 | YAML 属性 | 默认值 | 说明 |
|---|---|---|---|
| `OA_MINIO_ENDPOINT` | `oa.storage.minio.endpoint` | `http://127.0.0.1:9000` | MinIO S3 API 地址，必须以 `http://`/`https://` 开头 |
| `OA_MINIO_ACCESS_KEY` | `oa.storage.minio.access-key` | 空（回退 `${MINIO_ROOT_USER:}`） | MinIO Access Key |
| `OA_MINIO_SECRET_KEY` | `oa.storage.minio.secret-key` | 空（回退 `${MINIO_ROOT_PASSWORD:}`） | MinIO Secret Key |
| `OA_MINIO_BUCKET` | `oa.storage.minio.bucket` | `oa-files` | 桶名，3–63 位小写字母/数字/点/短横线 |
| `OA_EXPENSE_PROCESS_KEY` | `oa.expense.process-definition-key` | `expenseFlow` | 流程定义 key |
| `OA_EXPENSE_FORM_KEY` | `oa.expense.form-key` | `expenseForm` | 表单标识 |
| `OA_EXPENSE_BUSINESS_TYPE` | `oa.expense.business-type` | `expense` | 业务类型 |
| `OA_EXPENSE_FINANCE_ROLE_CODE` | `oa.expense.finance-role-code` | `FINANCE` | 财务审批人角色编码 |
| `OA_EXPENSE_FINANCE_THRESHOLD` | `oa.expense.finance-threshold-amount` | `5000.00` | 财务会签阈值（严格大于） |
| — | `oa.expense.max-items` | `50` | 单次明细上限（1–50） |
| — | `oa.expense.max-invoices` | `20` | 单次关联发票上限（1–100；请求 DTO 容器上限 100，默认 20） |
| — | `oa.expense.max-invoice-size-mb` | `10` | 单张发票大小上限（1–10MB） |
| — | `oa.expense.max-pending-invoices` | `50` | 单用户未提交发票上限（1–500） |

另：`spring.servlet.multipart.max-file-size=12MB`、`max-request-size=16MB`；`GlobalExceptionHandler` 新增 multipart 三类异常处理：`MaxUploadSizeExceededException` → `400/40000 上传文件大小超过系统限制`、`MissingServletRequestPartException` → `400/40000 缺少必填文件字段: <name>`、`MultipartException` → `400/40000 文件上传请求格式错误`。

## 9. API 概览

- `POST /api/v1/expenses/applications` → `Result<ExpenseSubmitResult>`（`idempotentReplay` + `ExpenseApplicationDetail`：主表 + `items` + `invoices`）
- `GET /api/v1/expenses/applications` → `Result<PageResult<ExpenseApplicationSummary>>`
- `GET /api/v1/expenses/applications/{id}` → `Result<ExpenseApplicationDetail>`
- `POST /api/v1/expenses/invoices`（`multipart/form-data`，字段 `file`）→ `Result<ExpenseInvoiceView>`（`id/applyId/originalName/contentType/sizeBytes/sha256/createdAt`）
- `DELETE /api/v1/expenses/invoices/{id}` → `Result<Void>`
- `GET /api/v1/expenses/invoices/{id}/download` → 文件二进制流

字段明细与错误表见 `docs/API.md` §4.21。

## 10. 边界与后续衔接

- **审批回调（Task5.5，已实现）**：`ExpenseProcessCallbackHandler` 监听流程终态事件，按 `apply_no + process_instance_id + status='RUNNING'` 原子更新 `biz_expense_apply.status`（`COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`），重复事件/已终态单据幂等忽略；`payment_status` 保持 `UNPAID`（打款动作仍属后续任务）。审批/驳回/撤回需经 `WorkflowService` 接口执行以触发回调；`WorkflowBusinessCallbackHttpIT` 已覆盖报销通过、驳回与回滚语义，详见 `docs/CALLBACK.md`。
- **打款（后续任务）**：仅预留 `payment_status`（`UNPAID` 默认）、`paid_at`、`paid_by` 列，无打款接口/动作。
- **财务会签**：当前为单人节点（角色 `FINANCE` 首个启用用户）；真实多实例会签/多级财务审批需要扩展 `WorkflowService` 变量能力与 BPMN。
- **MinIO 可靠性**：应用启动不探测 MinIO；凭据缺失或服务不可用在实际上传/下载/删除时返回 `500/50000`。生产建议改用独立 MinIO 服务账号与最小权限桶策略，并补充对象孤儿巡检（当前仅在“元数据插入失败”时立即补偿删除；数据库提交阶段极端故障可能留下未引用对象）。
- **安全**：仅校验魔数与扩展名，不做病毒扫描/OCR 验真；如对外网开放上传，建议前置网关大小限制 + 杀毒扫描 + 内容安全策略。
- **前端**：本任务仅后端，未改前端；报销列表/详情/上传页面留待后续前端任务。

## 11. 测试与验证（2026-12-24）

### 11.1 单元测试（新增 27 项）

- `ExpenseAmountCalculatorTest`（6 项）：两位小数规范化、空/零/负/三位小数拒绝、单条上限、汇总、整单 9,999,999.99 上限、展示补零。
- `ExpenseInvoiceServiceTest`（10 项）：PDF/JPEG/PNG 魔数识别与客户端 `Content-Type` 忽略、对象键格式与 SHA-256、空文件/扩展名/魔数/文件名控制字符拒绝、超大小与待提交上限、存储失败不落库、插库失败补偿删对象、删除未绑定/已绑定/非本人/并发、下载本人/非本人/已绑定数据权限。
- `ExpenseApplicationServiceTest`（11 项）：小额提交汇总/绑定/部门流程变量；>5000 解析财务审批人与 `needFinance`；恰好 5000 不触发财务；幂等重放零副作用；标题/明细/日期/类别/金额/总上限校验；发票重复/数量/归属/已绑定/并发绑定；审批人缺失/本人冲突；唯一键冲突 409；流程立即结束 409 与流程启动异常传播且不回写实例；分页过滤/参数校验；详情 404/401。

### 11.2 真实环境集成测试（`ExpenseApplicationHttpIT`，6 项）

环境：MySQL 8.4.13 + Redis 7.4.12 + MinIO（`pgsty/minio:RELEASE.2026-08-04T00-00-00Z`），随机端口嵌入式 Tomcat，12000 段临时 RBAC（含 `FINANCE` 角色），部署前缀 `OA-EX-IT-`，MinIO 测试桶 `oa-it-test`。

1. `uploadInvoiceStoresRealMinioObjectValidatesAndDeletes`：真实 MinIO 写入/读取对象、PDF/PNG/JPEG 魔数与 contentType、非法/空/超 10MB 拒绝、跨用户 404、无权限 403、未认证 401、下载响应头与字节一致、删除后 `NoSuchKey`、上传/删除操作日志。
2. `submitSmallExpenseAggregatesBindsInvoicesAndStartsDeptTask`：两明细汇总 2000.50（忽略客户端伪造 `totalAmount`）、两发票绑定、流程绑定 `expenseFlow/expenseForm/expense/RUNNING`、变量快照、`deptApprove` 待办、幂等重放、已绑定发票复用 409、他人发票 400、非法日期/类别/三位小数/空明细拒绝、提交日志。
3. `submitLargeExpenseRoutesToFinanceTaskAndResolvesFinanceApprover`：5000.01 解析 `FINANCE` 角色用户并设置 `needFinance=true`，部门审批后进入 `financeApprove`，财务完成后结束；恰好 5000.00 部门审批后直接结束；停用财务用户后大额提交 `400/40000` 且不落库。
4. `workflowStartFailureRollsBackExpenseAndKeepsInvoiceReusable`：流程未部署提交返回 404，主表/明细/绑定全回滚、发票仍 `apply_id=NULL` 且 MinIO 对象仍在；部署后用同幂等键/同发票重试成功。
5. `dataPermissionFiltersExpenseQueriesAndInvoiceDownload`：`SELF/DEPT/DEPT_AND_CHILD/ALL` 列表与详情隔离、403/404、状态/打款状态/标题/单号/申请人姓名过滤、分页参数校验、已绑定发票按所属报销申请数据权限下载、已绑定不可删 409、未绑定仅上传人、只读零日志。
6. `openApiAndFlywayV7SchemaContractMatchTask53`：OpenAPI `v0.12.0` 5 个路径（6 个操作）、Flyway V7、三表/3 个唯一索引/2 个 CASCADE 外键/9 个 CHECK/关键列。

### 11.3 验证结果

- 全量单元测试：`.\mvnw.cmd -B test` → **190/190 PASS**（7 模块 BUILD SUCCESS；既有 163 项 + 新增 27 项）。
- 全量集成测试：`*IT`（11 个测试类）→ **65/65 PASS**（新增 `ExpenseApplicationHttpIT` 6 + 既有 10 类 59）；既有 7 个含 OpenAPI 断言的 IT 同步 `v0.12.0`。
- 清理：测试后 `biz_expense_apply`/`biz_expense_item`/`biz_expense_invoice`、`wf_business_binding`/`wf_process_variable`/`biz_approval_record`、Flowable 运行/历史表（`EX-%`）、`OA-EX-IT-` 部署、12000 段临时 RBAC、`sys_oper_log`/`sys_login_log`、Redis `oa:*`、MinIO `expense-invoices/` 对象均 0 残留；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均未监听，命名卷保留。