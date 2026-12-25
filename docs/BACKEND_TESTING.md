# 后端测试基线（Task9.1 / Task9.3）

> 更新：2026-12-25 23:05 · 范围：工作流、权限、业务回调、并发/幂等/越权专项的后端单元测试与真实服务集成测试
> Task9.1/Task9.2 无生产代码改动；Task9.3 修复并发审批/撤回/余额提示问题（无接口签名或数据库迁移改动）：Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**。

## 1. 最新结果

| 层级 | 命令 | 结果 |
|---|---|---|
| 单元测试（无外部依赖） | `.\mvnw.cmd -B test` | **352/352 PASS**（`oa-common` 8 + `oa-boot` 344；Task9.3 新增公共异常处理 2 项，其余为 Task9.1 基线） |
| 集成测试（真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO） | `OA_RUN_MYSQL_IT=true .\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'` | **19 个测试类 109/109 PASS**（Task9.3 新增 **12** 项：`WorkflowConcurrencyHttpIT` 7 + `LeaveApplicationHttpIT` 3 + `ExpenseApplicationHttpIT` 1 + `PurchaseSealApplicationHttpIT` 1；Task9.1 原 18 类 97 项全部保持通过） |

- 全量集成测试覆盖 19 个 `*IT` 类：权限/数据权限、工作流定义/执行/查询/轨迹/图示/业务回调/并发幂等越权，以及请假、报销、采购用印、动态表单、公告、会议室、考勤、文件中心、数据看板。
- 测试运行环境：JDK 25（`D:\Tools\Java\jdk-25.0.5.1+2`）、MySQL/Redis/MinIO 由 `deploy/docker-compose.yml` 提供（宿主机 3307/6379/9000/9001），环境变量来自本地未提交的 `deploy/.env` 与随机 64 位 `OA_JWT_SECRET`。
- 验证后清理（Task9.3 全量 IT 结束后复核）：MySQL `sys_dept/sys_user/sys_role/sys_menu/sys_user_role/sys_role_menu/sys_login_log/sys_oper_log`、`biz_leave_apply/biz_expense_apply/biz_purchase_apply/biz_seal_apply/biz_approval_record`、`wf_business_binding/wf_process_variable/leave_balance/attendance_record/meeting_booking/cms_notice/sys_file/wf_form_definition`、Flowable `ACT_RE_DEPLOYMENT/ACT_RU_EXECUTION/ACT_RU_TASK/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_HI_COMMENT` 共 27 张表计数均为 **0**；Redis `DBSIZE=0`；MinIO `/data` 文件数 **0**；`docker compose down` 停止并移除容器与测试网络（保留命名卷），3307/6379/9000/9001 端口空闲。

## 2. Task9.1 新增用例（+14）

### 单元测试（+12）

| 测试类 | 新增用例 | 验证点 |
|---|---|---|
| `RbacQueryServiceTest`（6→8） | `hasPermissionRequiresAuthenticatedExactAuthority` | `hasPermission` 对 null/空白权限拒绝；未认证上下文拒绝；只有精确权限标识通过，前缀不同或大小写不同均拒绝；`isAuthenticated=false` 的主体拒绝 |
| `RbacQueryServiceTest` | `nullUserIdsAndNullMapperRowsReturnEmptyCollections` | null 用户 ID 返回空角色/权限/菜单；Mapper 返回 null 时角色、权限、菜单树与全量菜单树均安全退化空集合 |
| `AuthServiceTest`（4→7） | `refreshRejectsBlankUnknownReplayedAndUnavailableUsers` | 空白刷新令牌、Redis 已消费（重放）令牌、停用用户、逻辑删除用户均返回 401，且不签发访问/刷新令牌 |
| `AuthServiceTest` | `refreshRotatesTokensForActiveUserWithLatestRoles` | 有效用户刷新成功：消费旧刷新令牌并按最新角色签发新令牌对与用户资料 |
| `AuthServiceTest` | `logoutNormalizesRefreshTokenAndDelegatesRevocation` | 登出时刷新令牌 trim 后撤销、访问令牌 `jti`/过期时间写入黑名单；null 刷新令牌安全透传 |
| `WorkflowServiceTest`（26→27） | `explicitIdempotencyKeyIsScopedToTaskAndDoesNotReplayAcrossTasks` | 同一操作人使用相同 `Idempotency-Key` 操作不同任务时不跨任务重放，两个任务各自完成并记录追踪 |
| `WorkflowBusinessCallbackListenerTest`（4→5） | `handlerFailurePropagatesSoWorkflowTransactionRollsBack` | 回调处理器抛异常时向上传播且不再调用后续处理器，保证审批命令事务整体回滚 |
| `SecurityErrorHandlerTest`（新增 3） | `commenceWritesUnified401Json` / `handleWritesUnified403Json` / `committedResponseIsNotRewritten` | 过滤链 401/403 统一 JSON（`40100`/`40300`）、UTF-8 编码；响应已提交时不重复写入 |
| `SecurityExceptionHandlerTest`（新增 2） | `accessDeniedMapsTo403UnifiedResult` / `authenticationFailureMapsTo401UnifiedResult` | 方法级 `@PreAuthorize` 拒绝返回 403 统一结果；认证异常返回 401 统一结果 |

### 集成测试（+2，`PermissionHttpIT` 10→12）

| 新增用例 | 验证点 |
|---|---|
| `refreshTokenIsSingleUseAndDisabledUserLosesExistingTokensImmediately` | 刷新令牌轮换后旧令牌重放返回 401；停用用户后其未过期访问令牌下一次请求立即 401，刷新令牌也无法换新令牌 |
| `disablingRoleOrRemovingRoleLinkRevokesPermissionsImmediately` | 停用角色后同一访问令牌立即 403 且 `/auth/me` 角色/权限清空，重新启用角色恢复 200；删除用户-角色关联后同样立即 403 且角色/权限清空 |

## 3. 测试矩阵

### 3.1 工作流（单元 64 项 / 集成 35 项）

| 层级 | 测试类 | 数量 | 覆盖重点 |
|---|---|---|---|
| 单元 | `WorkflowServiceTest` | 27 | 启动变量/自然幂等/显式幂等键作用域、同意/驳回终止/退回节点、撤回、转办、委派退回、加签门槛、催办冷却与计数、抄送、任务归属校验、并发锁与乐观锁冲突、终态事件与通知、未认证；本轮补显式幂等键不跨任务重放 |
| 单元 | `WorkflowTrackingServiceTest` | 6 | 绑定落库/查询、变量快照、审批记录动作与默认文案、状态推进 |
| 单元 | `WorkflowDiagramServiceTest` | 6 | 节点状态/流转时间线、条件与默认分支、回退/结束/撤回节点状态、空时间线 |
| 单元 | `ProcessDefinitionServiceTest` | 20 | BPMN 部署/版本递增、挂起/启用、XXE/畸形 XML 拒绝、分页与权限 |
| 单元 | `FlowableMultiInstanceConfigTest` / `FlowableDatabaseConfigTest` | 2 / 3 | 会签多实例配置、Flowable 数据源/引擎配置 |
| 集成 | `WorkflowDefinitionHttpIT` | 7 | 流程定义部署/版本/挂起/启用、XML 安全、权限与操作日志、OpenAPI |
| 集成 | `WorkflowExecutionHttpIT` | 7 | 启动/同意/驳回/退回/撤回/转办/委派/加签/催办真实 Flowable 链路、幂等、权限与校验 |
| 集成 | `WorkflowConcurrencyHttpIT`（Task9.3） | 7 | 真实并发 HTTP：同任务同/不同幂等键并发同意、同意/驳回竞争、撤回/同意竞争、同业务键并发启动（同/不同键）、并行网关双分支同时同意、幂等键按操作人/动作/任务隔离与跨用户不泄露结果 |
| 集成 | `WorkflowQueryHttpIT` | 5 | 待办/已办/我发起/抄送、委派与加签可见性、过滤分页、隔离与权限 |
| 集成 | `WorkflowTrackingHttpIT` | 4 | 绑定/变量快照/审批记录全动作/已办分页/幂等重放/查询权限 |
| 集成 | `WorkflowDiagramHttpIT` | 3 | 条件与默认分支、退回节点重访、撤回/驳回节点终止、权限 |
| 集成 | `FlowableIntegrationIT` | 2 | Flowable 引擎与真实数据库/事务集成 |

### 3.2 权限（单元 56 项 / 集成 24 项）

| 层级 | 测试类 | 数量 | 覆盖重点 |
|---|---|---|---|
| 单元 | `RbacQueryServiceTest` | 8 | 动态菜单树/全量菜单树/裁剪空目录、角色权限合并去重、当前用户资料、停用/删除/缺失用户拒绝、`hasPermission` 精确鉴权、空输入退化 |
| 单元 | `AuthServiceTest` | 7 | 登录成功/失败审计（已知/未知/停用用户）、通用错误文案、刷新令牌空白/重放/停用/删除与成功轮换、登出撤销 |
| 单元 | `AccessTokenValidatorTest` / `ActiveUserValidatorTest` / `JwtTokenServiceTest` / `TokenStoreServiceTest` | 3 / 2 / 4 / 5 | 访问令牌类型/主体/黑名单、实时用户状态、HS256 签发与过期、刷新令牌一次性消费与 Redis 摘要存储 |
| 单元 | `SecurityErrorHandlerTest` / `SecurityExceptionHandlerTest` | 3 / 2 | 过滤链 401/403 统一 JSON、已提交响应保护、方法级鉴权异常统一转换 |
| 单元 | `DataScopeServiceTest` / `OaDataPermissionHandlerTest` | 10 / 12 | 本人/本部门/本部门及下级/全公司范围解析、角色并集与优先级、MyBatis-Plus 数据权限 SQL 拼接 |
| 集成 | `PermissionHttpIT` | 12 | 登录/刷新/登出真实 Redis + MySQL、登录日志与操作日志、动态菜单权限、按钮权限即时收回、角色停用/解绑即时失效、用户停用即时 401、刷新令牌一次性轮换 |
| 集成 | `DataPermissionMysqlIT` | 12 | 真实 MySQL 上四类数据范围 SQL 过滤、跨部门隔离与管理员全量可见 |

### 3.3 业务回调（单元 21 项 / 集成 5 项）

| 层级 | 测试类 | 数量 | 覆盖重点 |
|---|---|---|---|
| 单元 | `WorkflowBusinessCallbackListenerTest` | 5 | 仅分发首个支持处理器、未匹配/空事件忽略、`@EventListener` + `MANDATORY` 事务传播、终态映射（COMPLETED/REJECTED/WITHDRAWN）、处理器异常传播阻断后续并回滚 |
| 单元 | `LeaveProcessCallbackHandlerTest` | 7 | 按业务类型/表单/流程 key 匹配、仅终态处理；通过结算冻结年假为已用；驳回/撤回释放冻结保留已用；非年假仅更新状态；缺失/非 RUNNING 幂等忽略；条件更新竞态不碰余额；异常余额冲突触发回滚 |
| 单元 | `ExpenseProcessCallbackHandlerTest` | 3 | 终态映射更新报销单状态、非终态不触碰、操作人为空兜底 |
| 单元 | `PurchaseProcessCallbackHandlerTest` | 3 | 采购终态状态更新与归档字段透传、零行更新幂等 |
| 单元 | `SealProcessCallbackHandlerTest` | 3 | 用印终态状态更新、事件时间为空使用当前时间、非终态忽略 |
| 集成 | `WorkflowBusinessCallbackHttpIT` | 5 | 请假审批完成/销假、驳回/撤回释放年假、报销/采购/用印完成更新状态与归档、驳回/撤回终态无归档、回调失败整体回滚且同幂等键可重试成功 |

## 4. 运行方式

```powershell
# 1) 单元测试（不依赖 Docker）
cd D:\Project\Java\OA\backend
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
.\mvnw.cmd -B test

# 2) 集成测试：先启动基础设施
cd D:\Project\Java\OA\deploy
& 'D:\Tools\Docker\resources\bin\docker.exe' compose --env-file .env up -d
# 等待 mysql/redis/minio 均为 healthy

# 3) 从 deploy/.env 注入 OA_DB_*、OA_REDIS_*、OA_MINIO_*，生成随机 OA_JWT_SECRET（≥32 字节），并设置 OA_RUN_MYSQL_IT=true 后执行
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'

# 4) 结束后停止容器（保留命名卷）
cd D:\Project\Java\OA\deploy
& 'D:\Tools\Docker\resources\bin\docker.exe' compose --env-file .env down
```

- `*IT` 类默认被 `@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")` 跳过，不会影响无容器环境下的 `mvnw test`。
- 集成测试每个类在固定 ID 段（9500–15999）内创建临时 RBAC/业务数据，`@AfterEach` 清理自身数据与 Redis 令牌键；禁止把 `deploy/.env` 或真实密码写入仓库。

## 5. 已知限制与后续建议

- **无状态 JWT 的用户停用语义**：停用/删除用户后，已有访问令牌在下一次请求即被 `ActiveUserValidator` 拒绝（已由真实 HTTP IT 验证）；但若之后重新启用该用户，尚未自然过期且未被登出的旧访问令牌会恢复可用。当前依赖短 TTL（默认 30 分钟）与登出黑名单；如需“停用即永久失效旧令牌”，需增加按用户令牌版本号或全量撤销机制（留待后续安全加固评估，不在 Task9.1 擅自改表）。
- **并发审批/重复提交专项**：Task9.3 已补齐真实并发 HTTP 专项测试与生产修复（同一流程实例内串行加锁、`READ_COMMITTED` 重读、并发冲突统一 409、撤回先鉴权、年假余额提示当前读），详见第 6 节；现有用例为功能级并发一致性验证，不包含长时间高并发压测/性能基准。
- **覆盖工具**：当前通过用例矩阵与分支设计保障，未引入 JaCoCo 覆盖率门槛；后续如接入需同步父 POM 并固定版本。
- 业务回调失败自动重试与告警未实现；目前依赖审批命令事务回滚与客户端同幂等键重试（已由 `WorkflowBusinessCallbackHttpIT` 验证）。

## 6. Task9.3 并发、幂等与越权专项（2026-12-25）

### 6.1 新增/增强测试（+14 项：单元 +2 / 集成 +12）

| 测试类 | 项数 | 验证点 |
|---|---:|---|
| `WorkflowConcurrencyHttpIT.concurrentApproveWithSameIdempotencyKeyExecutesOnceAndReplaysSafely` | 1 | 4 个线程同任务同幂等键并发同意：仅 1 次真实执行（其余 409 或同结果重放）；重试返回 200 `idempotentReplay=true`；`ACT_HI_COMMENT`/`biz_approval_record` 各 1 条、仅 1 个总经理任务 |
| `WorkflowConcurrencyHttpIT.concurrentApproveWithDifferentKeysAllowsExactlyOneWinner` | 1 | 同任务不同幂等键并发同意：恰好 1 个 200、1 个 409（40900），只产生 1 条审批记录并只推进到下一节点一次 |
| `WorkflowConcurrencyHttpIT.concurrentApproveAndRejectOnSameTaskHasSingleConsistentOutcome` | 1 | 同任务并发同意 vs 驳回：只有一个成功，赢得方可留任下一节点或驳回终止，历史意见/审批记录/绑定状态与赢得动作一致，不会同时留下同意与驳回 |
| `WorkflowConcurrencyHttpIT.concurrentWithdrawAndApproveSerializeConsistently` | 1 | 3 轮并发“发起人撤回 vs 办理人同意”：无 500；结果为撤回成功（终态 WITHDRAWN，审批/撤回记录按成功次数各至多 1 条）或同意成功推进至总经理（RUNNING，仅 1 条同意记录），不会出现半完成或状态错乱 |
| `WorkflowConcurrencyHttpIT.concurrentStartSameBusinessKeyCreatesSingleRunningInstance` | 1 | 同业务键 4 线程并发启动：不同幂等键恰好 1 个 200、其余 409 且仅 1 个运行实例/绑定/变量快照；同幂等键仅 1 次真实启动，其余 409 或同结果重放，重试返回首次实例 |
| `WorkflowConcurrencyHttpIT.parallelGatewayApprovalsFromTwoAssigneesBothSucceedAndAdvanceOnce` | 1 | 并行网关双分支两个不同办理人同时同意：两个请求都 200，各记 1 条意见/审批记录，汇聚后只生成 1 个总经理任务，再同意后流程完成且绑定 COMPLETED |
| `WorkflowConcurrencyHttpIT.idempotencyKeysAreScopedByOperatorCommandAndTask` | 1 | 同一 `Idempotency-Key` 跨操作人/动作/任务不串结果：发起人的启动键不重放给办理人（办理人正常非重放审批）；非办理人/发起人自批即使复用该键均 403；已流转后其他用户同键仅得 409 空 data；同一办理人同键用于驳回得 409 不重放同意；非发起人撤回复用发起人键仍 403，发起人重试重放 WITHDRAWN |
| `LeaveApplicationHttpIT.concurrentAnnualLeaveSubmissionsNeverOverdrawBalanceWithDifferentKeys` | 1 | 年假总额 5 天、两个不同幂等键 3 天申请并发：只能成功 1 个，另一个 400「年假余额不足：当前可用 2.0 天，本次申请 3.0 天」；余额冻结 3.0/可用 2.0、只有 1 张申请与 3 条明细、无孤儿明细、仅 1 个流程实例与绑定 |
| `LeaveApplicationHttpIT.concurrentDuplicateAnnualLeaveSubmissionWithSameKeyCreatesSingleApplication` | 1 | 4 线程同申请人同幂等键提交：仅 1 次真实创建（其余 409 或同申请重放），重试重放同一申请；余额只冻结 3.0、只生成 3 条明细与 1 个运行实例；另一员工复用相同字符串键创建自己的申请（`applicantId` 不同、非重放），体现按申请人隔离 |
| `LeaveApplicationHttpIT.concurrentCancelApprovedLeaveRestoresBalanceOnlyOnce` | 1 | 已通过请假单两线程并发销假：仅 1 次成功销假 1.5 天（另一 409），已用从 3.0 恢复为 1.5、冻结保持 0、可用 3.5，仅 1 条成功操作日志，无重复恢复 |
| `ExpenseApplicationHttpIT.concurrentExpenseSubmissionsUsingSameInvoiceAllowOnlyOneBinding` | 1 | 同一发票被两张报销单并发绑定：只能成功 1 张（另一 409，文案为已关联或原子绑定失败），只有 1 张申请/明细及 1 条流程绑定，发票 `apply_id` 指向胜出申请，MinIO 对象仅 1 个且无孤儿明细 |
| `PurchaseSealApplicationHttpIT.concurrentFinanceCountersignApprovalsAllSucceedAndAdvanceOnce` | 1 | 大额采购财务双人会签同时同意：两个请求都 200，3 条同意记录（部门+财务1+财务2）按预期顺序落库，只产生 1 个总经理任务并继续运行，总经理同意后 COMPLETED 且采购单 APPROVED 并写归档时间 |
| `GlobalExceptionHandlerTest.wrappedDatabaseDeadlockMapsToConflictWithoutLeakingInternalDetails` | 1 | 包装后的 MySQL 死锁（SQLState 40001 / 1213）不再返回 500，统一 409 `40900`「操作冲突，请稍后重试」且不泄露内部异常文本 |
| `GlobalExceptionHandlerTest.lockWaitTimeoutMapsToConflict` | 1 | 包装后的 MySQL 锁等待超时（error code 1205）统一 409 `40900` 且 data 为空 |

> `WorkflowServiceTest` 同步适配任务锁内预取+实例锁后重读（`stubTaskQuery` 多返回一次当前任务）并在 `withdrawRejectsNonInitiatorAndEndedOrMissingInstances` 覆盖“非发起人访问已结束流程 403、发起人 409”两分支；不新增用例计数。

### 6.2 本轮发现并修复的生产问题

| 问题（实测现象） | 根因 | 修复 | 回归证据 |
|---|---|---|---|
| 同流程并发操作出现 500：`MySQLTransactionRollbackException: Deadlock`、`ACT_FK_TASK_EXE` 外键失败或 `FlowableOptimisticLockingException`（并行会签/撤回+审批/同意+驳回并发时触发） | 任务命令仅按 `task:<taskId>` 加锁，撤回/抄送按 `instance:<pid>` 加锁，同实例不同任务或任务/撤回互不互斥；且等待事务在 MySQL 默认 REPEATABLE_READ 下沿用旧快照/旧 Task 对象 | `WorkflowService` 任务级命令统一走 `executeTaskLocked`：先任务锁（快速互斥），再按任务所属流程实例加实例锁（与撤回/抄送共用，最多等待 2000ms、20ms 重试）；拿到实例锁后重新 `findActiveTask` 读取最新任务；18 个命令方法事务改为 `READ_COMMITTED` | `WorkflowConcurrencyHttpIT` 7/7 PASS：同键并发只执行一次、并行网关双分支均 200 且只推进一次、撤回/审批一致、无 500；全量 IT 109/109 |
| 非发起人携带同一幂等键撤回已结束流程返回 409「流程实例已结束」，暴露流程状态 | 撤回先判断实例是否结束，后校验发起人 | `withdrawInternal` 调整顺序：实例与历史均缺失才 404，随后先按实例/历史发起人校验 `只有流程发起人可以撤回`（403），最后才判断已结束（409） | `WorkflowConcurrencyHttpIT` 跨用户撤回 403；`WorkflowServiceTest` 与既有 IT 全部通过 |
| 并发死锁/锁等待超时以 50000 返回 | `GlobalExceptionHandler` 只捕获 Spring 异常或未知异常，MyBatis 包装的 `SQLException`（40001/1213/1205）落入 500 | `handleUnexpectedException` 遍历异常链识别 SQLState `40xxx`、MySQL 1213/1205 与 Spring 并发异常类名，返回 409 `40900`「操作冲突，请稍后重试」；不依赖 `oa-common` 新增 Spring DAO 依赖 | `GlobalExceptionHandlerTest` 2 项新增；`oa-common` 8/8，全量单元 352/352 |
| 年假并发不足时提示“当前可用 0.0 天”，实际剩余 2.0 天 | 原子冻结失败后用普通 SELECT 读余额，REPEATABLE_READ 旧快照读不到并发事务刚提交的余额行，按 0 兜底 | `LeaveBalanceMapper.selectByUserAndYearForUpdate`（当前读 `FOR UPDATE`）在冻结失败提示路径读取最新已提交余额；`LeaveApplicationServiceTest` 同步 stub | `LeaveApplicationHttpIT` 并发余额不足断言 2.0 天通过；全量 IT 109/109 |

### 6.3 运行与结果

- 定向并发测试：`.\mvnw.cmd -B -pl oa-boot -am test '-Dtest=WorkflowConcurrencyHttpIT' '-Dsurefire.failIfNoSpecifiedTests=false'` → **7/7 PASS**（约 25.9s，真实 Tomcat + Redis 锁 + MySQL/Flowable）。
- 业务并发定向：`-Dtest=LeaveApplicationHttpIT#<3个并发方法>,ExpenseApplicationHttpIT#<发票并发>,PurchaseSealApplicationHttpIT#<会签并发>` → **5/5 PASS**。
- 全量单元：`.\mvnw.cmd -B test` → **352/352 PASS**（0 失败/0 跳过；`oa-common` 8 + `oa-boot` 344）。
- 全量集成：`-Dtest=*IT` → **19 个测试类 109/109 PASS**（0 失败/0 跳过，约 2 分钟）。
- 并发测试机制：`ItConcurrencySupport`（`oa-boot/src/test/java/com/oa/boot/it/ItConcurrencySupport.java`）为每个请求创建线程，`CountDownLatch` 全部就绪后同一时刻放行，30s 超时保护，确保为真实同时竞争而非顺序调用。
- 清理复核：27 张表计数全 0、Redis `DBSIZE=0`、MinIO 文件 0、容器/网络移除（命名卷保留）、3307/6379/9000/9001 端口空闲；临时日志已删除。

### 6.4 边界与说明

- 同一流程实例内的审批、驳回、转办、加签、委派、催办、撤回、抄送现在串行执行（实例锁最多等 2s，超时返回 409「操作正在处理中，请稍后重试」）；这是以单流程吞吐换取一致性的明确取舍，不同流程实例之间仍完全并行。并行网关双分支同时审批会串行落库且都成功，而不是一个 409。
- 同一任务不同幂等键同时提交时，未抢到任务锁的请求快速返回 409；同幂等键被锁拒绝后携带同一键重试会重放首次成功结果（10 分钟 TTL）。同一 `Idempotency-Key` 的隔离维度是“操作人 + 动作 + 任务/实例/业务对象”，不可跨用户复用或窃取结果。
- 业务侧幂等与并发：请假同键并发产生 409（唯一键冲突兜底）或重放，重试同键即可拿回同一申请；年假/发票采用数据库原子条件更新防超卖，不依赖 Redis 锁；报销/采购/用印/请假原有顺序幂等重放用例保持不变。
- 权限与数据隔离沿用既有设计：`WorkflowQueryHttpIT`、`WorkflowTrackingHttpIT`、`WorkflowExecutionHttpIT`、`DataPermissionMysqlIT` 及四类业务 IT 的 403/数据范围断言全部保持通过；流程图/业务绑定列表按既有文档为“拥有对应查看权限即可访问”，不属于流程参与人隔离范围（Task4.6 明确约定）。
- 本轮未引入压测工具、未改变接口签名/权限标识/OpenAPI 版本（v0.19.0）/Flyway 迁移（V12）/依赖清单；`docs/API.md` 已补充 40900 并发冲突与幂等约定说明。