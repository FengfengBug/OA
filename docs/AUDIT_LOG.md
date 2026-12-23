# 登录日志与操作日志（Task3.5）

- 完成日期：2026-12-23
- 数据库迁移：`backend/oa-boot/src/main/resources/db/migration/V3__init_audit_log.sql`
- 对外接口：`GET /api/v1/system/login-logs`、`GET /api/v1/system/oper-logs`（按钮权限 `system:log:list`）
- 关联文档：`docs/ER.md`、`docs/API.md`、`docs/RBAC.md`

## 1. 目标与设计原则

1. **登录日志**：每次账号密码登录尝试（成功/失败/停用账号/不存在账号）都写入 `sys_login_log`，用于安全审计与异常登录排查；不记录密码明文。
2. **操作日志 AOP**：通过自定义 `@OperationLog` 注解 + Spring AOP 切面，对显式标注的控制器方法记录操作人、请求元数据、脱敏参数、结果状态、错误信息与耗时，写入 `sys_oper_log`。
3. **不影响业务**：日志写入采用独立事务（`Propagation.REQUIRES_NEW`），异常被隔离并记录 WARN 日志，不改变原接口返回或异常语义。
4. **敏感信息脱敏**：密码、刷新令牌、访问令牌、密钥等敏感字段在序列化后递归替换为 `***`；超长字段按数据库列宽安全截断。
5. **可查询**：提供只读分页查询接口，由按钮权限 `system:log:list` 保护；当前不写入种子数据，演示菜单/权限在 Task10.2 初始化。

## 2. 数据表

### 2.1 `sys_login_log`

| 字段 | 说明 |
| --- | --- |
| `id` | 主键，自增 |
| `user_id` | 用户 ID（逻辑引用，账号不存在时为空；停用账号保留 ID） |
| `username` | 登录账号（超过 64 字符截断） |
| `status` | `1` 成功 / `0` 失败 |
| `ip` | 客户端 IP（`remoteAddr`，兼容 IPv6，最大 45） |
| `user_agent` | 客户端 User-Agent（最大 500） |
| `message` | 结果说明（成功 `登录成功`；失败为内部原因，最大 500） |
| `login_at` | 登录时间 |

索引：`idx_sys_login_log_user_id`、`idx_sys_login_log_username`、`idx_sys_login_log_login_at`、`idx_sys_login_log_status`；约束 `chk_sys_login_log_status`。

### 2.2 `sys_oper_log`

| 字段 | 说明 |
| --- | --- |
| `id` | 主键，自增 |
| `user_id` / `username` | 操作人（已认证 JWT 主体；刷新令牌成功时从返回用户资料补齐） |
| `module` / `operation` | 注解声明的业务模块与操作名称 |
| `oper_type` | `OperationType` 枚举：`LOGIN/LOGOUT/REFRESH/CREATE/UPDATE/DELETE/QUERY/EXPORT/IMPORT/OTHER` |
| `request_method` / `request_uri` | HTTP 方法与请求路径 |
| `java_method` | 切点方法（`全限定类名#方法名`） |
| `request_params` | 脱敏并截断后的参数 JSON（最大 4000 字符；`saveParams=false` 时为空） |
| `status` | `1` 成功 / `0` 失败 |
| `error_msg` | 失败异常信息（最大 1000） |
| `cost_ms` | 方法执行耗时（毫秒，≥0） |
| `ip` / `user_agent` | 客户端 IP 与 User-Agent |
| `oper_at` | 操作时间 |

索引：`idx_sys_oper_log_user_id`、`idx_sys_oper_log_oper_at`、`idx_sys_oper_log_type_status`、`idx_sys_oper_log_module`；约束 `chk_sys_oper_log_status`、`chk_sys_oper_log_type`。

## 3. 登录日志链路

- `AuthController#login` 从 `HttpServletRequest` 读取 `remoteAddr` 与 `User-Agent`（`ClientRequestInfo`），传给 `AuthService#login(request, remoteIp, userAgent)`。
- `AuthService` 判断顺序与日志原因：
  - 账号不存在/已逻辑删除：`user_id=null`，内部原因 `用户名或密码错误`，对外统一 401。
  - 账号停用：`user_id=用户ID`，内部原因 `账号已停用或不可用`，对外仍统一 401 `用户名或密码错误`（防账号枚举）。
  - 密码不匹配：`user_id=用户ID`，内部原因 `用户名或密码错误`，对外 401。
  - 成功：更新 `last_login_at`/`last_login_ip`、签发令牌后写入 `status=1`、`message=登录成功`。
- `LoginLogService` 统一截断字段并调用 `AuditLogWriter.insertLoginLog`（`REQUIRES_NEW`）；写入异常被捕获为 WARN，不影响登录。
- 刷新令牌、退出登录不写入登录日志，而是通过操作日志审计（`REFRESH` / `LOGOUT`）。

## 4. 操作日志 AOP 链路

### 4.1 注解

```java
@OperationLog(module = "认证管理", operation = "退出登录", type = OperationType.LOGOUT)
```

| 属性 | 说明 | 默认值 |
| --- | --- | --- |
| `module` | 业务模块，最大 64 | 必填 |
| `operation` | 操作名称，最大 128 | 必填 |
| `type` | `OperationType`，落库为 `oper_type` | `OTHER` |
| `saveParams` | 是否记录脱敏后的请求参数 | `true` |

支持方法级与类级（方法级优先）；当前标注位置：

- `AuthController#refresh`：`认证管理 / 刷新令牌 / REFRESH`，参数 `refreshToken` 脱敏为 `***`。
- `AuthController#logout`：`认证管理 / 退出登录 / LOGOUT`，参数 `refreshToken` 脱敏为 `***`。
- `SystemMenuController#listMenus`：`系统菜单 / 查询全部启用菜单树 / QUERY`，`saveParams=false`。

后续业务写接口应在 Controller 方法上按同样方式标注（如 `CREATE/UPDATE/DELETE/EXPORT/IMPORT`）。

### 4.2 切面执行流程

`OperationLogAspect` 使用 `@Around("@annotation(com.oa.common.log.OperationLog) || @within(com.oa.common.log.OperationLog)")`：

1. 解析方法级/类级 `@OperationLog`（兼容 CGLIB 代理）。
2. 记录开始时间并执行 `joinPoint.proceed()`。
3. 成功：`status=1`、`errorMsg=null`；异常：`status=0`、`errorMsg` 为异常消息（空则异常类名），并原样抛出。
4. `finally` 中组装日志并调用 `OperLogService#record`；该调用与外层 `try/catch` 双重隔离异常，日志失败不影响业务返回。
5. 不异步写入：当前实现同步落库（独立短事务），避免异步线程丢失安全上下文与测试不确定性；高并发场景后续可替换为有界队列异步写入。

### 4.3 操作人解析

- 已认证请求：从 `SecurityContextHolder` 的 `JwtAuthenticationToken` 主体 `Jwt` 取 `sub` 作为 `user_id`、`username` claim 作为 `username`。
- 刷新令牌接口通常不携带访问令牌（未认证）：成功时从返回体 `Result<AuthTokenResponse>.user` 补齐 `user_id` 与 `username`；刷新失败保持为空。
- 匿名/无安全上下文：操作人字段为空，不报错。

### 4.4 请求参数脱敏与截断

`OperationLogSanitizer`：

- 跳过不可序列化或敏感参数类型：`ServletRequest`/`ServletResponse`、`HttpSession`、`Principal`/`Authentication`/`Jwt`、`Errors`/`BindingResult`、`MultipartFile`、流/Reader/Writer。
- 其余参数序列化为 JSON，并递归遍历对象/数组：字段名转小写并去掉 `_`/`-` 后包含 `password`、`passwd`、`pwd`、`secret`、`token`、`authorization`、`credential`、`privatekey` 任一关键字时，值替换为 `***`。
- 序列化异常时该参数记为 `[不可序列化]`；最终 JSON 超过 4000 字符安全截断（末尾 `...`）。
- 确保密码、`refreshToken`、`accessToken` 等不会出现在 `sys_oper_log` 中。

### 4.5 字段归一化

`AuditValues` 统一按列宽截断（超长保留 `...`），`OperLogService` 兜底默认值：

- `module` 空 → `未分类`；`operation` 空 → `未知操作`；`javaMethod` 空 → `unknown`。
- 非法/空 `operType` → `OTHER`；`status` 仅 `0` 保留失败，其余归一为 `1`。
- `costMs < 0` 或空 → `0`；`errorMsg`/`userAgent` 等空白 → `null`；`operAt` 空 → 当前时间。

## 5. 日志查询 API

前缀 `/api/v1/system`，均需 `Authorization: Bearer <accessToken>` 且拥有按钮权限 `system:log:list`；权限实时查库，收回后同一访问令牌下一次请求立即 403。

### 5.1 `GET /api/v1/system/login-logs`

| 参数 | 类型 | 默认 | 约束 | 说明 |
| --- | --- | --- | --- | --- |
| `page` | int | `1` | ≥1 | 页码 |
| `size` | int | `20` | 1~100 | 每页条数（服务层再次限制最大 100） |
| `username` | string | - | ≤64 | 账号模糊过滤 |
| `status` | int | - | 0/1 | 登录结果 |
| `startDate` / `endDate` | `YYYY-MM-DD` | - | 起 ≤ 止 | 登录日期闭区间（按天边界） |

### 5.2 `GET /api/v1/system/oper-logs`

参数在登录日志基础上增加：`module`（≤64，模糊）、`operType`（≤16，大小写不敏感，精确）；`startDate`/`endDate` 过滤 `oper_at`。响应 `data` 为 `PageResult`：`{total, page, size, records[]}`，按时间倒序、ID 倒序。非法页码/条数/状态/日期范围返回 400 统一 `Result`。

## 6. 代码索引

| 位置 | 说明 |
| --- | --- |
| `oa-common/.../log/OperationLog.java`、`OperationType.java` | 操作日志注解与类型枚举 |
| `oa-common/.../api/PageResult.java` | 通用分页返回体 |
| `oa-system/.../entity/SysLoginLog.java`、`SysOperLog.java` | 登录日志/操作日志实体 |
| `oa-system/.../mapper/SysLoginLogMapper.java`、`SysOperLogMapper.java` | MyBatis-Plus Mapper |
| `oa-boot/.../audit/AuditValues.java` | 字段长度与安全截断 |
| `oa-boot/.../audit/ClientRequestInfo.java` | 请求方法/URI/IP/User-Agent 解析（不信任 XFF） |
| `oa-boot/.../audit/AuditLogWriter.java` | `REQUIRES_NEW` 独立事务写入器 |
| `oa-boot/.../audit/LoginLogService.java` | 登录成功/失败日志记录与失败隔离 |
| `oa-boot/.../audit/OperLogService.java` | 操作日志字段归一化、截断与失败隔离 |
| `oa-boot/.../audit/OperationLogSanitizer.java` | 参数序列化、跳过敏感类型、递归脱敏、截断 |
| `oa-boot/.../audit/OperationLogAspect.java` | 操作日志 AOP 切面 |
| `oa-boot/.../service/AuthService.java` | 登录校验与登录日志写入 |
| `oa-boot/.../controller/AuthController.java`、`SystemMenuController.java` | 登录日志传参、操作日志注解位置 |
| `oa-boot/.../service/LogQueryService.java`、`controller/SystemLogController.java`、`dto/log/*.java` | 日志分页查询与响应 DTO |
| `oa-boot/src/main/resources/db/migration/V3__init_audit_log.sql` | Flyway V3 建表脚本 |
| `oa-boot/src/test/java/com/oa/boot/audit/*Test.java` | 日志服务与切面单元测试 |
| `oa-boot/src/test/java/com/oa/boot/service/AuthServiceTest.java`、`LogQueryServiceTest.java` | 登录日志与查询参数单元测试 |
| `oa-boot/src/test/java/com/oa/boot/it/PermissionHttpIT.java` | 真实 MySQL/Redis 的权限、RBAC、日志与查询集成测试 |

## 7. 验证摘要（2026-12-23）

- `.\mvnw.cmd -B clean package`：7 模块 BUILD SUCCESS，单元测试 **62/62 PASS**（`oa-common` 5；`oa-boot` 57，其中 Task3.5 新增 19：`LoginLogServiceTest` 3、`OperationLogAspectTest` 7、`OperLogServiceTest` 3、`AuthServiceTest` 4、`LogQueryServiceTest` 2）。
- `PermissionHttpIT`（真实 MySQL 8.4.13 + Redis 7.4.12 + 随机端口 Tomcat）：**10/10 PASS**，覆盖健康检查/未认证 401、错误密码/不存在账号/停用账号登录日志、成功登录日志与最后登录更新、`/auth/me` 权限与动态菜单、无按钮权限 403 且不产生操作日志、菜单查询操作日志元数据、刷新令牌成功/失败日志与脱敏、登出日志与令牌吊销、日志查询分页/过滤/参数校验、同令牌权限收回立即 403 与恢复 200。
- `DataPermissionMysqlIT` 回归：**12/12 PASS**（V3 迁移后数据权限功能保持）。
- 打包 jar 冒烟：Java 25 启动成功，`GET /api/v1/health` 200、未认证 `/api/v1/baseline` 401 `code=40100`、`/v3/api-docs` 返回 `info.version=v0.4.0` 且包含 `/api/v1/system/login-logs` 与 `/api/v1/system/oper-logs`。
- 清理：测试后 RBAC 六表与 `sys_login_log`/`sys_oper_log` 行数均为 0；Redis `oa:auth:*` 键 0；`flyway_schema_history` V1/V2/V3 均成功；临时数据目录已删除。

## 8. 已知限制与后续扩展

- 操作日志切面只拦截标注 `@OperationLog` 的控制器方法；未标注的业务接口不会自动记录，后续新增写接口需按规范标注。
- `@PreAuthorize` 在方法安全拦截器阶段拒绝的请求不会进入控制器切面，因此“越权被拒”请求当前不写入 `sys_oper_log`（响应统一 403，登录日志不受影响）；如需安全拒绝审计，可在过滤链/方法安全处理器层追加独立审计事件。
- 审计日志为只追加表，当前未实现归档、清理或分区策略；长期运行需规划保留周期。
- 日志写入为同步 + `REQUIRES_NEW` 独立事务（多一次短连接），高并发下可能成为额外开销；后续可改为有界队列/异步落库并保留失败降级。
- 客户端 IP 取 Servlet `remoteAddr`，不信任 `X-Forwarded-For`；部署在反向代理后需配置可信 forward-headers 策略。
- 请求参数超过 4000 字符截断后可能不是完整合法 JSON，仅用于审计展示，不应作为机器解析输入。
- `system:log:list` 菜单/按钮种子数据在 Task10.2 初始化；未授权用户访问日志查询返回 403 `code=40300`。