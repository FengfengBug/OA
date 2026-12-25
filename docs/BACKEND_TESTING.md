# 后端测试基线（Task9.1）

> 更新：2026-12-25 22:14 · 范围：工作流、权限、业务回调的后端单元测试与真实服务集成测试
> 本轮无生产代码、接口、数据库迁移改动：Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**。

## 1. 最新结果

| 层级 | 命令 | 结果 |
|---|---|---|
| 单元测试（无外部依赖） | `.\mvnw.cmd -B test` | **344/344 PASS**（`oa-common` 5 + `oa-boot` 339；本轮新增 **12** 项） |
| 集成测试（真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO） | `OA_RUN_MYSQL_IT=true .\mvnw.cmd -B -pl oa-boot -am test '-Dtest=*IT' '-Dsurefire.failIfNoSpecifiedTests=false'` | **18 个测试类 97/97 PASS**（本轮 `PermissionHttpIT` 10→12） |

- 全量集成测试覆盖 18 个 `*IT` 类：权限/数据权限、工作流定义/执行/查询/轨迹/图示/业务回调，以及请假、报销、采购用印、动态表单、公告、会议室、考勤、文件中心、数据看板。
- 测试运行环境：JDK 25（`D:\Tools\Java\jdk-25.0.5.1+2`）、MySQL/Redis/MinIO 由 `deploy/docker-compose.yml` 提供（宿主机 3307/6379/9000/9001），环境变量来自本地未提交的 `deploy/.env` 与随机 64 位 `OA_JWT_SECRET`。
- 验证后清理：MySQL 临时数据（ID ≥ 9000 的部门/用户/角色/菜单）、日志表、工作流追踪表、四类业务申请表、考勤/会议室/公告/文件/表单表、Flowable 运行/历史/部署表均为 **0**；Redis `DBSIZE=0`；`docker compose down` 停止并移除容器（保留命名卷）。

## 2. 本轮新增用例（+14）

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

### 3.1 工作流（单元 64 项 / 集成 28 项）

| 层级 | 测试类 | 数量 | 覆盖重点 |
|---|---|---|---|
| 单元 | `WorkflowServiceTest` | 27 | 启动变量/自然幂等/显式幂等键作用域、同意/驳回终止/退回节点、撤回、转办、委派退回、加签门槛、催办冷却与计数、抄送、任务归属校验、并发锁与乐观锁冲突、终态事件与通知、未认证；本轮补显式幂等键不跨任务重放 |
| 单元 | `WorkflowTrackingServiceTest` | 6 | 绑定落库/查询、变量快照、审批记录动作与默认文案、状态推进 |
| 单元 | `WorkflowDiagramServiceTest` | 6 | 节点状态/流转时间线、条件与默认分支、回退/结束/撤回节点状态、空时间线 |
| 单元 | `ProcessDefinitionServiceTest` | 20 | BPMN 部署/版本递增、挂起/启用、XXE/畸形 XML 拒绝、分页与权限 |
| 单元 | `FlowableMultiInstanceConfigTest` / `FlowableDatabaseConfigTest` | 2 / 3 | 会签多实例配置、Flowable 数据源/引擎配置 |
| 集成 | `WorkflowDefinitionHttpIT` | 7 | 流程定义部署/版本/挂起/启用、XML 安全、权限与操作日志、OpenAPI |
| 集成 | `WorkflowExecutionHttpIT` | 7 | 启动/同意/驳回/退回/撤回/转办/委派/加签/催办真实 Flowable 链路、幂等、权限与校验 |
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
- **并发审批/重复提交专项**：本轮覆盖幂等键作用域与既有锁/乐观锁单测；高并发真实请求下的并发审批、重复提交压测属于 **Task9.3** 范围，尚未在本任务展开。
- **覆盖工具**：当前通过用例矩阵与分支设计保障，未引入 JaCoCo 覆盖率门槛；后续如接入需同步父 POM 并固定版本。
- 业务回调失败自动重试与告警未实现；目前依赖审批命令事务回滚与客户端同幂等键重试（已由 `WorkflowBusinessCallbackHttpIT` 验证）。