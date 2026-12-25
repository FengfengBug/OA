# OA 认证、RBAC、数据权限、审计日志、工作流、动态表单、业务申请、实时通知、公告、会议室预约、考勤年假统计、文件中心、数据看板指标 API 与看板前端接入文档（Task3.2–Task8.2）

- 更新日期：2026-12-25（Task9.3 补充 409 并发冲突与幂等约定说明，接口签名/权限标识/OpenAPI v0.19.0/Flyway V12 均未变）
- 覆盖内容：账号密码登录、令牌刷新/登出（Task3.2）；当前用户上下文、动态菜单树、按钮权限接口（Task3.3）；数据权限拦截器说明（Task3.4，无新增 HTTP 接口）；登录日志/操作日志 AOP 与日志分页查询接口（Task3.5）；流程定义部署、版本、启用/挂起与分页查询接口（Task4.2）；流程实例启动/撤回与审批任务同意、驳回、转办、加签、委派、催办接口（Task4.3）；我的待办/已办/我发起的/抄送我的 4 个分页查询接口与抄送流程接口（Task4.4）；业务绑定、流程变量与审批记录查询（Task4.5）；流程图节点状态与流转记录查询（Task4.6）；动态表单定义 JSON 版本管理与已发布表单查询（Task5.1）；请假申请提交/分页/详情/销假/我的年假余额与流程启动（Task5.2）；报销申请提交/分页/详情与发票 MinIO 上传/下载/删除（Task5.3）；采购申请提交/分页/详情（明细主子表、数量×单价汇总、财务多实例会签、金额阈值分支与归档编号）与用印申请提交/分页/详情（六类印章、合同金额阈值分支、财务多实例会签与归档编号）（Task5.4）；审批终态回调（Task5.5）；审批中心与发起申请前端（Task6.1–Task6.4）；SSE 实时通知订阅、断线回放与工作流通知事件（Task6.5）；公告通知草稿/发布/下架/删除、阅读列表/详情/已读标记/一键已读、管理列表、已读/未读统计与接收人明细（Task7.1）；会议室资料维护/启停/指定日期占用时段、会议室预约创建/冲突校验/分页/详情/取消（Task7.2）；员工上/下班打卡、考勤记录分页/补录修正/员工选项/月度汇总，个人年假与全员年假统计（Task7.3）；文件中心上传/分页/下载/删除（MinIO）与考勤 Excel 模板/导入（预校验/正式）/考勤记录导出/年假统计导出（EasyExcel）（Task7.4）；数据看板指标 API：审批效率（平均审批耗时、通过率、按流程拆分）、部门报销排行、月度考勤看板（Task8.1）；数据看板前端页面接入 ECharts 图表、筛选/刷新/月份切换、无权限与降级验证（Task8.2，无新增接口/权限/迁移，OpenAPI 保持 `v0.19.0`）
- 后端基线：Java 25 LTS · Spring Boot 4.2.1 · Spring Security 7.2.1 · Nimbus JOSE JWT 10.9.1 · Spring Data Redis 4.2.1 · MyBatis-Plus 3.5.19 · Flowable 8.0.0 · MinIO SDK 9.0.4（okhttp-jvm 5.5.1）· MySQL 8.4.13 · Redis 7.4.12 · MinIO（`pgsty/minio:RELEASE.2026-08-04T00-00-00Z`）
- 接口前缀：`/api/v1`
- 本地服务地址：`http://127.0.0.1:8080`

## 1. 通用约定

### 1.1 统一响应结构

所有接口返回统一 JSON：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {},
  "timestamp": "2026-12-23T14:30:17.068Z"
}
```

- `code`：业务状态码，`0` 成功；错误码前 3 位对应 HTTP 状态码（如 `40100` 未认证、`40001` 参数校验失败）。
- 错误响应同样由 Spring Security 过滤链或 `GlobalExceptionHandler` 输出 JSON，不会返回 HTML 登录页。
- 常见错误码：

| code | HTTP | 含义 |
|---|---|---|
| `0` | 200 | 成功 |
| `40000` | 400 | 请求参数错误 / 请求体无法解析 |
| `40001` | 400 | 参数校验失败 |
| `40100` | 401 | 未登录、令牌无效/过期/已注销、账号密码错误 |
| `40300` | 403 | 已登录但无权访问（方法级鉴权失败、非任务办理人/非流程发起人等业务归属校验失败时） |
| `40900` | 409 | 资源状态冲突或并发操作冲突（流程状态已被其他操作变更、操作正在处理中、任务已处理/已流转、重复提交、余额/发票/会议室占用冲突等，可按提示重试） |

- 并发冲突约定（Task9.3）：同一流程实例内的审批、驳回、转办、加签、委派、催办、撤回与抄送通过分布式锁串行处理；实例锁最多等待 2 秒，等待后重新读取最新任务，超时返回 `40900`「操作正在处理中，请稍后重试」。数据库死锁/锁等待超时等瞬态并发异常也统一返回 `409` / `40900`「操作冲突，请稍后重试」，不会返回 `500`。
- 幂等约定：工作流写接口支持 `Idempotency-Key` 请求头（仅字母、数字、点、下划线、冒号、短横线，最长 64），首次成功后缓存结果 10 分钟，重试直接重放首次响应（`data.idempotentReplay=true`）；隔离维度为“操作人 + 动作 + 任务/实例/业务对象”，同一字符串跨用户或跨动作不会重放他人/其他动作结果，任务已流转后其他用户复用同键返回 `40900` 且 `data=null`。请假/报销/采购/用印提交接口的 `Idempotency-Key` 按申请人/申请人隔离，同一键重试返回首次申请。

### 1.2 鉴权方式

- 受保护接口需携带请求头：

```http
Authorization: Bearer <accessToken>
```

- 访问令牌为 HS256 签名的 JWT；刷新令牌为 256 位随机不透明字符串。
- 默认无状态（`SessionCreationPolicy.STATELESS`），不创建服务端 HTTP Session，不使用默认表单登录、HTTP Basic、CSRF Token。

### 1.3 公开白名单

以下路径无需访问令牌：

```text
GET  /api/v1/health
POST /api/v1/auth/login
POST /api/v1/auth/refresh
GET  /v3/api-docs, /v3/api-docs/**
     /swagger-ui.html, /swagger-ui/**
     /doc.html, /webjars/**, /favicon.ico
     /error
OPTIONS /**
```

其余接口均需认证，包括原有的 `GET /api/v1/baseline`。开发期 OpenAPI/Knife4j 文档仍公开；上线前应收紧或加访问控制。

## 2. 配置项（环境变量）

`backend/oa-boot/src/main/resources/application.yml` 读取以下环境变量，仓库不保存真实密钥：

| 环境变量 | YAML 属性 | 默认值 | 说明 |
|---|---|---|---|
| `OA_JWT_SECRET` | `oa.security.jwt.secret` | 无（必填） | HS256 密钥，UTF-8 至少 32 字节；缺失或过短启动失败 |
| `OA_JWT_ISSUER` | `oa.security.jwt.issuer` | `oa` | JWT 签发者 `iss` |
| `OA_JWT_ACCESS_TTL` | `oa.security.jwt.access-token-ttl` | `30m` | 访问令牌有效期（`Duration` 格式） |
| `OA_JWT_REFRESH_TTL` | `oa.security.jwt.refresh-token-ttl` | `7d` | 刷新令牌有效期，必须大于访问令牌有效期 |
| `OA_REDIS_HOST` | `spring.data.redis.host` | `127.0.0.1` | Redis 主机 |
| `OA_REDIS_PORT` | `spring.data.redis.port` | `6379` | Redis 端口 |
| `OA_REDIS_PASSWORD` | `spring.data.redis.password` | 空 | Redis 密码，本地取自 `deploy/.env` 的 `REDIS_PASSWORD` |
| `OA_DB_URL` / `OA_DB_USERNAME` / `OA_DB_PASSWORD` | `spring.datasource.*` | 见 `application.yml` | MySQL 连接配置 |
| `OA_MINIO_ENDPOINT` | `oa.storage.minio.endpoint` | `http://127.0.0.1:9000` | MinIO S3 API 地址（Task5.3 发票存储） |
| `OA_MINIO_ACCESS_KEY` / `OA_MINIO_SECRET_KEY` | `oa.storage.minio.access-key` / `secret-key` | 空（可回退 `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD`） | MinIO 访问凭据；未配置时应用可启动，实际访问对象存储返回 `500/50000` |
| `OA_MINIO_BUCKET` | `oa.storage.minio.bucket` | `oa-files` | MinIO 桶名（3–63 位小写字母/数字/点/短横线） |
| `OA_EXPENSE_PROCESS_KEY` / `OA_EXPENSE_FORM_KEY` / `OA_EXPENSE_BUSINESS_TYPE` | `oa.expense.*` | `expenseFlow` / `expenseForm` / `expense` | 报销流程定义 key、表单标识、业务类型 |
| `OA_EXPENSE_FINANCE_ROLE_CODE` / `OA_EXPENSE_FINANCE_THRESHOLD` | `oa.expense.*` | `FINANCE` / `5000.00` | 财务审批人角色与财务会签金额阈值（严格大于） |
| `OA_PURCHASE_PROCESS_KEY` / `OA_PURCHASE_FORM_KEY` / `OA_PURCHASE_BUSINESS_TYPE` | `oa.purchase.*` | `purchaseFlow` / `purchaseForm` / `purchase` | Task5.4 采购流程定义 key、表单标识、业务类型 |
| `OA_PURCHASE_FINANCE_ROLE_CODE` / `OA_PURCHASE_GM_ROLE_CODE` / `OA_PURCHASE_HIGH_AMOUNT_THRESHOLD` | `oa.purchase.*` | `FINANCE` / `GM` / `50000.00` | 财务会签角色、总经理角色与大额采购阈值（严格大于） |
| `OA_PURCHASE_MIN_COUNTERSIGN_USERS` / `OA_PURCHASE_MAX_COUNTERSIGN_USERS` / `OA_PURCHASE_MAX_ITEMS` | `oa.purchase.*` | `2` / `20` / `50` | 财务会签最少/最多有效人数与单次明细上限 |
| `OA_SEAL_PROCESS_KEY` / `OA_SEAL_FORM_KEY` / `OA_SEAL_BUSINESS_TYPE` | `oa.seal.*` | `sealFlow` / `sealForm` / `seal` | Task5.4 用印流程定义 key、表单标识、业务类型 |
| `OA_SEAL_FINANCE_ROLE_CODE` / `OA_SEAL_GM_ROLE_CODE` / `OA_SEAL_HIGH_AMOUNT_THRESHOLD` | `oa.seal.*` | `FINANCE` / `GM` / `50000.00` | 财务会签角色、总经理角色与大额用印阈值（严格大于合同金额） |
| `OA_SEAL_MIN_COUNTERSIGN_USERS` / `OA_SEAL_MAX_COUNTERSIGN_USERS` / `OA_SEAL_MAX_COPIES` | `oa.seal.*` | `2` / `20` / `100` | 财务会签最少/最多有效人数与单次用印最多份数 |

`deploy/.env.example` 已补充 `OA_JWT_SECRET` 占位符。本地启动后端前需同时启动 `mysql`、`redis` 与 `minio`（Task5.3 起报销发票依赖 MinIO）：

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
cd D:\Project\Java\OA\deploy
docker compose up -d --wait --wait-timeout 180 mysql redis minio
```

## 3. 令牌设计

### 3.1 访问令牌（JWT，HS256）

Header：`{"alg":"HS256","typ":"JWT"}`。Payload 声明：

| 声明 | 类型 | 说明 |
|---|---|---|
| `iss` | string | 签发者，默认 `oa` |
| `sub` | string | 用户 ID（数字字符串） |
| `iat` | number | 签发时间（Unix 秒） |
| `exp` | number | 过期时间（Unix 秒），默认 `iat + 1800` |
| `jti` | string | 令牌唯一 ID（UUID） |
| `username` | string | 登录账号；也是 Spring Security `Authentication.getName()` 的 principal 名 |
| `roles` | string[] | 启用角色编码列表；仅保留作展示/排障，接口权限改为按请求实时查库生成 |
| `token_type` | string | 固定 `access`，刷新/其他类型令牌不能用于访问接口 |

校验链（Task3.3 扩展）：`NimbusJwtDecoder`（HS256 验签）+ `JwtValidators.createDefaultWithIssuer(issuer)`（时间戳与 `iss`）+ `AccessTokenValidator`（`token_type=access`、`sub` 为数字、`jti` 非空且不在 Redis 黑名单）+ `ActiveUserValidator`（实时确认 `sub` 对应用户存在、`status=1` 且 `deleted=0`，用户停用/删除后已签发访问令牌下一次请求即 401）。

认证后的 `JwtAuthenticationConverter` 不使用 JWT `roles` 声明，而是通过 `RbacQueryService.loadAuthorities(userId)` 实时查询数据库，生成 `ROLE_<roleCode>` 与菜单/按钮权限标识（`sys_menu.permission`）的 `GrantedAuthority` 集合。

### 3.2 刷新令牌（不透明随机串）

- 生成：`SecureRandom` 32 字节 → Base64URL 无 padding（43 字符）。
- 存储：Redis key 为 `oa:auth:refresh:<SHA-256(rawToken) 小写 hex>`，value 为用户 ID 字符串，TTL 为刷新令牌有效期（默认 7 天）。
- 轮换：刷新时通过 `GETDEL` 原子消费旧 key，成功后签发新访问令牌与新刷新令牌；旧刷新令牌立即失效，重放返回 `401`。
- Redis 中不保存原始刷新令牌，只保存不可逆摘要。
- 刷新时会重新查询数据库，确认用户未删除且启用，并重新加载启用角色（角色变更/停用会在下次刷新生效）。

### 3.3 登出注销

- 访问令牌黑名单：key `oa:auth:blacklist:<jti>`，value `1`，TTL 为访问令牌剩余有效期。
- 刷新令牌撤销：按当前刷新令牌的摘要 key 读取并核对归属当前用户后删除。
- 仅注销当前会话的访问令牌与刷新令牌；刷新轮换前签发的旧访问令牌在自然过期前仍有效（默认最长 30 分钟），这是无状态 JWT 的预期行为。

## 4. 接口明细

### 4.1 登录

`POST /api/v1/auth/login`

- 认证：无需令牌
- Content-Type：`application/json`

请求体：

```json
{
  "username": "zhangsan",
  "password": "your-password"
}
```

| 字段 | 必填 | 约束 | 说明 |
|---|---|---|---|
| `username` | 是 | 非空，≤64 字符（会去除首尾空白） | 登录账号 |
| `password` | 是 | 非空，≤128 字符 | 明文密码，仅通过 HTTPS/本地回环传输，数据库只存 BCrypt 哈希 |

成功响应 `200`：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "tokenType": "Bearer",
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "refreshToken": "bG9jYWwtZGV2LXJlZnJlc2gtdG9rZW4tZXhhbXBsZQ",
    "expiresIn": 1800,
    "user": {
      "id": 1,
      "username": "zhangsan",
      "realName": "张三",
      "nickname": "三三",
      "avatarUrl": null,
      "deptId": 2,
      "deptName": "研发部",
      "roles": ["ADMIN"]
    }
  },
  "timestamp": "2026-12-23T14:30:17.068Z"
}
```

- 响应不包含密码哈希。
- 成功登录会更新 `sys_user.last_login_at` 与 `sys_user.last_login_ip`（IP 取 `HttpServletRequest.getRemoteAddr()`，按 45 字符截断兼容 IPv6）。
- 每次登录尝试（成功/账号不存在/密码错误/账号停用）都会写入 `sys_login_log`（`status=1/0`，不记录密码）；日志写入失败不影响登录响应，详见 `docs/AUDIT_LOG.md`。
- `user.roles` 只包含 `sys_role.deleted = 0 AND status = 1` 的角色，按 `sort_order, id` 排序；停用/逻辑删除的角色不会签发。

失败响应：

| 场景 | HTTP | code | message |
|---|---|---|---|
| 账号不存在 / 密码错误 / 账号停用或已逻辑删除 | 401 | 40100 | `用户名或密码错误`（统一提示，防止账号枚举） |
| 缺少用户名或密码、空字段、超长 | 400 | 40001 | 字段校验明细（如 `password: 密码不能为空`） |
| 请求体不是合法 JSON | 400 | 40000 | `请求体格式错误或无法解析` |

### 4.2 刷新令牌

`POST /api/v1/auth/refresh`

- 认证：无需访问令牌；需要有效且未被使用的刷新令牌
- Content-Type：`application/json`

请求体：

```json
{
  "refreshToken": "<login 返回的 refreshToken>"
}
```

| 字段 | 必填 | 约束 | 说明 |
|---|---|---|---|
| `refreshToken` | 是 | 非空，≤512 字符 | 一次性刷新令牌 |

成功响应 `200`：`data` 结构与登录相同（`AuthTokenResponse`），返回新的 `accessToken`、新的 `refreshToken`、`expiresIn` 及最新 `user` 资料。

失败响应：

| 场景 | HTTP | code | message |
|---|---|---|---|
| 刷新令牌不存在 / 已使用 / 已登出撤销 / 过期 | 401 | 40100 | `登录状态已失效，请重新登录` |
| 刷新令牌对应用户已停用或逻辑删除 | 401 | 40100 | `登录状态已失效，请重新登录` |
| 缺少或空白 `refreshToken` | 400 | 40001 | `refreshToken: 刷新令牌不能为空` 等 |

注意：刷新令牌采用一次性轮换；客户端必须用响应中的新刷新令牌覆盖旧值，使用旧令牌重放必然失败。并发刷新同一令牌时只有一个请求会成功。该接口由操作日志切面记录 `oper_type=REFRESH`：成功日志从返回用户资料补齐 `user_id/username`，成功/失败日志中的 `refreshToken` 均脱敏为 `***`，失败且匿名时操作人为空。

### 4.3 退出登录

`POST /api/v1/auth/logout`

- 认证：必须携带有效 `Authorization: Bearer <accessToken>`
- Content-Type：`application/json`

请求体：

```json
{
  "refreshToken": "<当前会话的 refreshToken>"
}
```

| 字段 | 必填 | 约束 | 说明 |
|---|---|---|---|
| `refreshToken` | 是 | 非空，≤512 字符 | 当前会话刷新令牌；仅当归属当前用户时撤销 |

成功响应 `200`：

```json
{
  "code": 0,
  "message": "已退出登录",
  "data": null,
  "timestamp": "2026-12-23T14:31:00.000Z"
}
```

副作用：

- 当前访问令牌的 `jti` 写入 Redis 黑名单，之后访问任何受保护接口返回 `401`。
- 当前刷新令牌从 Redis 删除，之后刷新返回 `401`。
- 若 `refreshToken` 不属于当前用户或已失效，不报错（避免信息泄露），仍注销当前访问令牌。
- 该接口由操作日志切面记录 `oper_type=LOGOUT`，操作人取当前访问令牌主体，请求参数中的 `refreshToken` 脱敏为 `***`。

失败响应：

| 场景 | HTTP | code | message |
|---|---|---|---|
| 未携带访问令牌 / 令牌无效 / 已登出 / 已过期 | 401 | 40100 | `未登录或登录已过期`（过滤链统一 JSON） |
| 缺少或空白 `refreshToken` | 400 | 40001 | `refreshToken: 刷新令牌不能为空` 等 |

### 4.4 受保护接口示例：基线状态

`GET /api/v1/baseline`（已从公开接口收紧为需登录）

请求头：`Authorization: Bearer <accessToken>`

成功返回 `200`（示例字段）：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "status": "UP",
    "application": "oa",
    "database": "MySQL 8.4.13",
    "migrationVersion": "3",
    "configCount": 1,
    "systemName": "OA 工作流协同办公系统"
  }
}
```

未携带或携带无效令牌返回 `401` 统一 JSON：

```json
{
  "code": 40100,
  "message": "未登录或登录已过期",
  "data": null,
  "timestamp": "2026-12-23T14:30:17.068Z"
}
```

### 4.5 当前登录用户上下文

`GET /api/v1/auth/me`

- 认证：Bearer 访问令牌
- 实时返回当前用户资料（含启用角色）与权限标识集合（启用角色关联的启用菜单/按钮权限并集，去重后按字典序排序）

成功响应 `200`：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "user": {
      "id": 1,
      "username": "zhangsan",
      "realName": "张三",
      "nickname": "三三",
      "avatarUrl": null,
      "deptId": 2,
      "deptName": "研发部",
      "roles": ["ADMIN"]
    },
    "permissions": [
      "dashboard:view",
      "system:menu:list",
      "system:user:create"
    ]
  },
  "timestamp": "2026-12-23T15:10:00Z"
}
```

说明：`permissions` 包含可见目录/菜单/按钮上的所有非空 `permission`（`status=1 AND deleted=0` 且角色启用）；隐藏菜单（`visible=0`）的权限仍会下发，但不会出现在 `/auth/menus` 中。权限收回/恢复后同一访问令牌下一次调用立即反映。

### 4.6 当前用户动态菜单树

`GET /api/v1/auth/menus`

- 认证：Bearer 访问令牌
- 返回当前用户经启用角色获授的启用菜单，仅包含可见目录（M）与可见菜单（C）；不含按钮（F）、隐藏节点（`visible=0`）与停用节点（`status=0`）
- 按 `sort_order ASC, id ASC` 排序；父节点不可访问的孤儿节点与没有可见子菜单的空目录会被裁剪

成功响应 `200`（示例）：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": [
    {
      "id": 100,
      "parentId": 0,
      "name": "工作空间",
      "type": "M",
      "path": null,
      "component": null,
      "redirect": null,
      "permission": null,
      "icon": "LayoutGrid",
      "sortOrder": 10,
      "visible": 1,
      "children": [
        {
          "id": 101,
          "parentId": 100,
          "name": "工作台",
          "type": "C",
          "path": "/dashboard",
          "component": "dashboard/index",
          "redirect": null,
          "permission": "dashboard:view",
          "icon": "LayoutDashboard",
          "sortOrder": 10,
          "visible": 1,
          "children": []
        }
      ]
    }
  ],
  "timestamp": "2026-12-23T15:10:00Z"
}
```

前端将 `component` 映射到 `docs/RBAC.md` 的组件白名单后生成路由，`icon` 映射到 Lucide 图标；未登记组件会被忽略。按钮权限通过 `/auth/me` 的 `permissions` 下发，不进入路由树。

### 4.7 系统菜单只读查询（按钮权限保护示例）

`GET /api/v1/system/menus`

- 认证：Bearer 访问令牌
- 方法级权限：`@PreAuthorize("hasAuthority('system:menu:list')")`
- 返回全部启用菜单树（包含目录 M、菜单 C、按钮 F、隐藏节点 `visible=0`；不包含停用/逻辑删除节点），用于菜单管理与验证按钮级权限

成功响应 `200`：`data` 为 `MenuNode[]`（结构同 4.6，节点可能包含 `"type":"F"` 与 `"visible":0`）。

无权限响应 `403`（已登录但缺少 `system:menu:list`）：

```json
{
  "code": 40300,
  "message": "无权访问该资源",
  "data": null,
  "timestamp": "2026-12-23T15:10:00Z"
}
```

方法级鉴权异常由 `SecurityExceptionHandler`（`@Order(HIGHEST_PRECEDENCE)`）处理，避免被 `oa-common` 的兜底 `Exception` 处理器误转为 500。

该接口由操作日志切面记录 `oper_type=QUERY`（`module=系统菜单`、`operation=查询全部启用菜单树`、`saveParams=false`）；因方法级鉴权在进入控制器方法前已拒绝，缺少 `system:menu:list` 的 403 请求不会产生操作日志。

### 4.8 登录日志分页查询

`GET /api/v1/system/login-logs`

- 认证：Bearer 访问令牌
- 方法级权限：`@PreAuthorize("hasAuthority('system:log:list')")`
- 排序：`login_at DESC, id DESC`；日志查询不做数据权限过滤，由按钮权限控制
- 参数均通过 URL Query 传递：

| 参数 | 类型 | 默认 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | int | `1` | ≥1 | 页码（服务层再次保护） |
| `size` | int | `20` | 1~100 | 每页条数（服务层再次限制最大 100） |
| `username` | string | - | ≤64 | 账号模糊过滤 |
| `status` | int | - | 0 或 1 | 1 成功 / 0 失败 |
| `startDate` | `YYYY-MM-DD` | - | ISO 日期 | 起始日期（含当日 00:00:00） |
| `endDate` | `YYYY-MM-DD` | - | ISO 日期，且不早于 `startDate` | 结束日期（含当日，查询 `< 次日 00:00:00`） |

成功响应 `200`：

```json
{
  "code": 0,
  "message": "操作成功",
  "data": {
    "total": 1,
    "page": 1,
    "size": 20,
    "records": [
      {
        "id": 1,
        "userId": 100,
        "username": "zhangsan",
        "status": 1,
        "ip": "127.0.0.1",
        "userAgent": "Mozilla/5.0 ...",
        "message": "登录成功",
        "loginAt": "2026-12-23T15:30:00"
      }
    ]
  },
  "timestamp": "2026-12-23T15:31:00Z"
}
```

### 4.9 操作日志分页查询

`GET /api/v1/system/oper-logs`

- 认证：Bearer 访问令牌
- 方法级权限：`@PreAuthorize("hasAuthority('system:log:list')")`
- 排序：`oper_at DESC, id DESC`；仅只读查询，不提供修改/删除日志接口

| 参数 | 类型 | 默认 | 校验 | 说明 |
|---|---|---|---|---|
| `page` / `size` | int | `1` / `20` | 同 4.8 | 分页 |
| `username` | string | - | ≤64 | 操作人账号模糊过滤 |
| `module` | string | - | ≤64 | 业务模块模糊过滤 |
| `operType` | string | - | ≤16 | 操作类型精确过滤（大小写不敏感，服务层转大写；`LOGIN/LOGOUT/REFRESH/CREATE/UPDATE/DELETE/QUERY/EXPORT/IMPORT/OTHER`） |
| `status` | int | - | 0 或 1 | 1 成功 / 0 失败 |
| `startDate` / `endDate` | `YYYY-MM-DD` | - | ISO 日期，起 ≤ 止 | 操作日期闭区间 |

成功响应 `200`：`data` 为 `PageResult`，`records[]` 字段：

```json
{
  "id": 2,
  "userId": 100,
  "username": "zhangsan",
  "module": "认证管理",
  "operation": "退出登录",
  "operType": "LOGOUT",
  "requestMethod": "POST",
  "requestUri": "/api/v1/auth/logout",
  "javaMethod": "com.oa.boot.controller.AuthController#logout",
  "requestParams": "[{\"refreshToken\":\"***\"}]",
  "status": 1,
  "errorMsg": null,
  "costMs": 12,
  "ip": "127.0.0.1",
  "userAgent": "Mozilla/5.0 ...",
  "operAt": "2026-12-23T15:30:10"
}
```

错误响应：

| 场景 | HTTP | code | message |
|---|---|---|---|
| 未认证/令牌无效 | 401 | 40100 | `未登录或登录已过期` |
| 缺少 `system:log:list` 权限 | 403 | 40300 | `无权访问该资源` |
| `page<1`、`size` 超出 1~100、`status` 非 0/1、字段超长、日期格式非法 | 400 | 40001 | 参数校验明细 |
| `startDate` 晚于 `endDate` | 400 | 40000 | `开始日期不能晚于结束日期` |

### 4.10 流程定义部署

`POST /api/v1/workflow/definitions/deploy`

- 认证：Bearer 访问令牌
- 方法级权限：`@PreAuthorize("hasAuthority('workflow:definition:deploy')")`
- 操作日志：`module=流程定义`、`operation=部署流程定义`、`type=CREATE`、`saveParams=false`（不把 BPMN XML 写入 `sys_oper_log.request_params`）
- 请求体（JSON）：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `name` | string | 是 | 非空白，≤128 字符 | 部署名称（展示/检索用） |
| `bpmnXml` | string | 是 | 非空白，≤524288 字符（512KB） | BPMN 2.0 XML 文本，须包含至少一个可执行 `process` |

成功响应 `200`：`data` 为部署结果：

```json
{
  "deploymentId": "2501",
  "deploymentName": "请假审批流程 v1",
  "deploymentTime": "2026-12-24T04:00:00Z",
  "definitions": [
    {
      "id": "leave:1:2503",
      "key": "leave",
      "name": "请假审批流程",
      "version": 1,
      "deploymentId": "2501",
      "deploymentName": "请假审批流程 v1",
      "resourceName": "process-6f2f0b7a-8b9c-4d5e-9a1b-2c3d4e5f6a7b.bpmn20.xml",
      "description": null,
      "suspended": false,
      "deploymentTime": "2026-12-24T04:00:00Z"
    }
  ]
}
```

- 同一流程 key 再次部署成功时版本号自动 +1（首次为 1）；新 key 从版本 1 开始；一个 BPMN 文件包含多个 `process` 时 `definitions` 返回多条。
- 资源文件名由服务端生成（`process-<uuid>.bpmn20.xml`），不直接使用客户端文件名；BPMN 名称/变量以 3 字节内 Unicode 为主（避免 4 字节 emoji，见 `docs/FLOWABLE.md`）。
- BPMN XML 不合法、XML 被安全解析器拒绝（`flowable.process.enable-safe-xml=true`，如 `DOCTYPE`/XXE）或 Flowable 校验无可执行流程定义时返回 HTTP `400`、`code=40000`、`message=BPMN 部署失败：流程定义 XML 不合法或无法解析`，不遗留部署/流程定义/资源字节。
- 其他错误：字段校验失败 `400/40001`（`name: ...`、`bpmnXml: ...`）；未认证 `401/40100`；缺少权限 `403/40300`；请求体非合法 JSON `400/40000`。

### 4.11 流程定义分页列表

`GET /api/v1/workflow/definitions`

- 认证：Bearer 访问令牌
- 方法级权限：`@PreAuthorize("hasAuthority('workflow:definition:list')")`
- 只读查询，不写操作日志；流程定义为全局系统资源，不做数据权限过滤

| 参数 | 类型 | 默认 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | int | `1` | ≥1 | 页码（服务层兜底为 ≥1） |
| `size` | int | `20` | 1~100 | 每页条数（服务层兜底为 1~100，<1 取 20） |
| `key` | string | - | ≤64 | 流程定义 key 精确匹配（去首尾空白） |
| `name` | string | - | ≤128 | 流程定义名称模糊匹配（`%name%`） |
| `status` | string | - | ≤16，`ACTIVE`/`SUSPENDED`（忽略大小写） | 状态过滤：`ACTIVE` 启用、`SUSPENDED` 挂起 |

- 排序：流程 key 升序（`KEY_ ASC`）、同 key 版本号倒序（`VERSION_ DESC`）。
- 成功响应 `200`：`data` 为 `PageResult`（`total/page/size/records`），`records[]` 字段同 4.10 的 `definitions[]`；列表批量查询 `DeploymentQuery.deploymentIds` 拼接 `deploymentName`/`deploymentTime`，无逐条查询。
- 错误：`status` 非 `ACTIVE`/`SUSPENDED` → `400/40000` `流程定义状态只能为 ACTIVE 或 SUSPENDED`；分页/字段长度校验失败 → `400/40001`；未认证 `401/40100`；缺少权限 `403/40300`。

### 4.12 流程定义版本列表

`GET /api/v1/workflow/definitions/{key}/versions`

- 认证：Bearer 访问令牌；权限：`workflow:definition:list`
- 路径参数 `key`：流程定义 key，≤64 字符
- 成功响应 `200`：`data` 为 `ProcessDefinitionItem[]`，返回该 key 全部版本，按版本号倒序（最新版本在前）；字段同 4.10
- 错误：key 不存在 → HTTP `404`、`code=40400`、`message=流程定义不存在: <key>`；`key` 为空/超长 → `400/40001`；未认证 `401`；无权限 `403`

### 4.13 挂起流程定义

`POST /api/v1/workflow/definitions/{definitionId}/suspend`

- 认证：Bearer 访问令牌；权限：`workflow:definition:update`
- 路径参数 `definitionId`：流程定义 ID（含版本，如 `leave:1:2503`），≤128 字符
- 操作日志：`module=流程定义`、`operation=挂起流程定义`、`type=UPDATE`（记录路径参数 `definitionId`）
- 语义：仅挂起指定定义版本（`suspendProcessInstances=false`），已有流程实例继续运行；挂起后该版本不允许新启动流程实例（Task4.3 `WorkflowService` 启动前预检查并返回 `409/40900` `流程定义已挂起，无法启动: <key>`）；其他版本互不影响
- 幂等：定义已处于挂起状态时直接返回当前视图，不再调用引擎
- 成功响应 `200`：`data` 为更新后的 `ProcessDefinitionItem`（`suspended=true`）
- 错误：定义不存在 → `404/40400`；并发状态冲突/变更未生效 → `409/40900` `流程定义状态变更冲突，请刷新后重试`；未认证 `401`；无权限 `403`

### 4.14 启用流程定义

`POST /api/v1/workflow/definitions/{definitionId}/activate`

- 认证：Bearer 访问令牌；权限：`workflow:definition:update`
- 路径参数 `definitionId`：≤128 字符
- 操作日志：`module=流程定义`、`operation=启用流程定义`、`type=UPDATE`（记录 `definitionId`）
- 语义：仅启用指定定义版本；已启用时幂等返回当前视图（`suspended=false`）；启停状态按版本独立维护
- 错误同 4.13（定义不存在 `404/40400`、状态冲突 `409/40900`、参数校验 `400/40001`）

> 权限标识 `workflow:definition:list`、`workflow:definition:deploy`、`workflow:definition:update` 的菜单/按钮种子数据随 Task10.2 统一初始化；Task4.2 的集成测试使用 9600 段临时菜单与角色验证。

### 4.15 工作流运行期执行（Task4.3）

统一由 `oa-workflow` 的 `WorkflowService` 提供领域能力，`WorkflowExecutionController` 暴露 9 个写接口（Task4.4 新增抄送接口）；不暴露 Flowable REST。全部接口要求 Bearer 访问令牌，支持可选请求头 `Idempotency-Key`（1~64 位，仅允许字母、数字、点 `.`、下划线 `_`、冒号 `:`、短横线 `-`；非法返回 `400/40000`）。

| 方法与路径 | 按钮权限 | 操作日志（module=流程执行） | 请求体 |
|---|---|---|---|
| `POST /api/v1/workflow/instances` | `workflow:instance:start` | `启动流程` / `CREATE` | 必填 |
| `POST /api/v1/workflow/instances/{processInstanceId}/withdraw` | `workflow:instance:withdraw` | `撤回流程` / `UPDATE` | 可选 |
| `POST /api/v1/workflow/instances/{processInstanceId}/cc` | `workflow:instance:cc` | `抄送流程` / `UPDATE` | 必填 |
| `POST /api/v1/workflow/tasks/{taskId}/approve` | `workflow:task:approve` | `同意审批任务` / `UPDATE` | 可选 |
| `POST /api/v1/workflow/tasks/{taskId}/reject` | `workflow:task:reject` | `驳回审批任务` / `UPDATE` | 可选 |
| `POST /api/v1/workflow/tasks/{taskId}/transfer` | `workflow:task:transfer` | `转办审批任务` / `UPDATE` | 必填 |
| `POST /api/v1/workflow/tasks/{taskId}/add-sign` | `workflow:task:add-sign` | `加签审批任务` / `UPDATE` | 必填 |
| `POST /api/v1/workflow/tasks/{taskId}/delegate` | `workflow:task:delegate` | `委派审批任务` / `UPDATE` | 必填 |
| `POST /api/v1/workflow/tasks/{taskId}/urge` | `workflow:task:urge` | `催办审批任务` / `OTHER` | 可选 |

权限标识 `workflow:instance:start/withdraw/cc` 与 `workflow:task:approve/reject/transfer/add-sign/delegate/urge` 的菜单/按钮种子数据随 Task10.2 初始化；Task4.3/Task4.4/Task4.5 集成测试使用 9700/9800 段临时 RBAC 夹具。无按钮权限返回 `403/40300` 且不写操作日志；未认证返回 `401/40100`。

> **Task4.5 落库说明**：启动流程时在同一事务内额外写入 `wf_business_binding`（业务绑定，一条启动记录一条）、`wf_process_variable`（全部流程变量快照）与 `biz_approval_record` 的 `START` 记录；每一类运行期命令（同意/驳回/撤回/转办/加签/委派/催办/抄送）均写入对应 `biz_approval_record`，并在流程进入终态时更新绑定的 `process_status` / `finished_at`。审批记录与 Flowable 命令同事务，失败命令与幂等重放不重复写入。业务绑定查询见 §4.17。

**统一响应 `data`（`WorkflowCommandResult`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `action` | string | `START` / `APPROVE` / `REJECT` / `WITHDRAW` / `TRANSFER` / `ADD_SIGN` / `DELEGATE` / `URGE`（抄送接口单独返回 `WorkflowCcResult`，见 §4.16.5） |
| `processInstanceId` | string | 流程实例 ID |
| `processDefinitionId` / `processDefinitionKey` | string | 流程定义 ID / key |
| `businessKey` | string | 业务标识 |
| `taskId` / `taskDefinitionKey` | string | 本次命令针对的任务 ID / BPMN 节点 key（启动、撤回为 `null`） |
| `targetNode` | string | 驳回目标节点（仅带目标节点驳回有值） |
| `operatorId` | string | 本次操作人用户 ID（`sys_user.id` 字符串） |
| `assignee` / `ownerId` | string | 操作后任务办理人 / Flowable owner（委派场景为原办理人） |
| `status` | string | 见下方状态表 |
| `comment` | string | 本次填写的意见、原因或催办语（未填写为 `null`，Flowable 评论使用默认文案） |
| `activeTaskIds` | string[] | 操作后流程实例仍活动的任务 ID 列表（按任务创建时间升序） |
| `pendingUserIds` | string[] | 加签场景尚未同意的参与人列表 |
| `processEnded` | boolean | 操作后流程实例是否已结束 |
| `urgeCount` | int | 当前任务累计催办次数（非催办动作为 `0`） |
| `idempotentReplay` | boolean | 是否为幂等重放结果 |
| `operatedAt` | ISO-8601 | 首次执行完成时间（UTC） |

| 动作 | 可能 `status` | 含义 |
|---|---|---|
| 启动 | `RUNNING` / `COMPLETED` | 启动后仍有活动任务 / 启动即结束（如无用户任务） |
| 同意 | `APPROVED` / `COMPLETED` / `SIGN_PENDING` / `DELEGATE_RESOLVED` | 已推进到下一节点 / 流程结束 / 加签等待其他参与人 / 被委派人同意后退回原办理人 |
| 驳回 | `REJECTED` / `REJECTED_TO_NODE` | 未指定目标节点终止流程 / 驳回到目标用户任务节点 |
| 撤回 | `WITHDRAWN` | 发起人撤回并终止运行实例 |
| 转办 | `TRANSFERRED` | 办理人永久变更为目标用户 |
| 加签 | `SIGN_PENDING` | 已记录加签参与人，等待全部参与人同意 |
| 委派 | `DELEGATED` | 任务进入 Flowable `PENDING` 委派状态 |
| 催办 | `URGED` | 已记录催办评论并累加次数 |

**并发互斥与幂等**

- 互斥锁（Redis）：启动按 `start:<businessKey>`、任务命令按 `task:<taskId>`、撤回按 `instance:<processInstanceId>`；`SET NX` 随机 token + TTL 15 秒，释放用 Lua 比较 token 后删除，事务同步激活时在事务完成后释放。获取失败返回 `409/40900` `操作正在处理中，请稍后重试`。Redis 锁/幂等存储不可用返回 `500/50000`（锁 fail-closed）。
- 幂等键（Redis Hash，保存首次响应字段）：有 `Idempotency-Key` 时为 `idem:<动作范围>:<操作人>:req:<key>`；无请求头时为 `idem:<动作范围>:<操作人>:nat:<自然键>`。自然键：同意=`approve`、撤回=`withdraw`、催办=`urge`、启动=`start`、驳回=`目标节点或 -`、转办/委派=`目标用户`、加签=`排序后的用户列表`。普通命令 TTL 10 分钟；催办冷却/幂等 TTL 60 秒。
- 同一操作人、同一动作范围命中幂等记录时直接重放首次结果并置 `idempotentReplay=true`，不重复推进流程、不重复写评论；结果在事务提交后写入。启动重放仅当旧实例仍运行时返回旧结果；旧实例已结束后允许用同一 `businessKey` 重新发起（新实例 `idempotentReplay=false`）。
- 同一 `businessKey` 已存在运行中实例且不是本人有效启动重放时返回 `409/40900` `业务单据已存在运行中的流程实例: <businessKey>`。
- Flowable 乐观锁异常（`FlowableOptimisticLockingException` 或 cause 链包含）映射为 `409/40900` `流程状态已被其他操作变更，请刷新后重试`；挂起相关异常映射 `409/40900` `流程或任务处于挂起状态，无法执行当前操作`；cause 链含 `SQLException` 原样抛出（500）。
- 所有 Flowable 调用在线程级 `Authentication.setAuthenticatedUserId(操作人ID)` 下执行并在结束后恢复，保证历史流程 `startUserId` 与评论 `userId` 正确归属 OA 用户。

**流程变量规则（启动）**

- `variables` 为字符串键对象，最多 50 项；变量名须匹配 `^[A-Za-z_][A-Za-z0-9_]*$` 且 ≤64 字符；值仅支持字符串（≤2000 字符）、布尔值、有限数字（`Integer/Long/Short/Byte/BigInteger/BigDecimal/Float/Double`），禁止 `null`、数组、对象（`Map`/`List`）。
- 禁止业务变量覆盖系统保留名：`initiatorUserId`、`initiatorName`、`initiatorDeptId`、`initiatorRoles`、`formKey`、`businessKey`、`wfAddSignParticipants`、`wfAddSignApproved`、`wfUrgeCount`。
- 启动时服务端自动写入标准变量：`initiatorUserId`（当前用户 ID 字符串）、`initiatorName`（真实姓名，回退账号/ID）、`initiatorDeptId`（用户有部门时）、`initiatorRoles`（启用角色编码逗号拼接）、`businessKey`、`formKey`（有值时），再合并调用方业务变量（如审批人变量 `deptApprover`/`gmApprover`）。
- 服务层另有路线图三参重载 `startProcess(businessKey, formKey, variables)`：Task4.5 起优先按既有 `wf_business_binding` 中同 `businessKey + formKey` 最新绑定的流程定义 key 解析要启动的流程（历史未绑定时回退把 `formKey` 当流程 key）；HTTP 接口仍推荐显式 `processDefinitionKey`。
- **变量快照**：启动成功后将本次调用方业务变量与服务端标准变量（合并后全部变量）按变量名排序逐条写入 `wf_process_variable`：字符串 `STRING`；布尔 `BOOLEAN`（`true`/`false`）；数字 `NUMBER`（十进制规范文本，如 `6000.50` 存 `6000.5`，零存 `0`）；单个值超 2000 字符拒绝启动（`400/40000`）。查询绑定详情时按类型还原为字符串/布尔/数字（整数还原为整数 JSON number，小数还原为十进制数）。
- **业务类型 `businessType`**：启动请求可选显式传入（≤64），未传时依次回退 `formKey`（长度 ≤64 时）、流程定义 key，写入绑定记录用于业务分类；不参与流程路由。

#### 4.15.1 启动流程实例

`POST /api/v1/workflow/instances`，权限 `workflow:instance:start`，操作日志 `启动流程/CREATE`。

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `processDefinitionKey` | string | 是 | 非空白，≤64 | 流程定义 key，使用该 key 最新版本 |
| `businessKey` | string | 是 | 非空白，≤128 | 业务标识，同一时刻仅允许一个运行中实例 |
| `formKey` | string | 否 | ≤128 | 表单标识，写入变量 `formKey` |
| `businessType` | string | 否 | ≤64 | 业务类型（Task4.5 新增，可选）；未传时回退 `formKey`（≤64 时）或流程定义 key |
| `variables` | object | 否 | 见变量规则 | 业务变量（金额、天数、审批人变量等） |

请求示例：

```json
{
  "processDefinitionKey": "leaveFlow",
  "businessKey": "LEAVE-2026-001",
  "formKey": "leaveForm",
  "businessType": "leave",
  "variables": { "days": 3, "urgent": true, "deptApprover": "9701", "gmApprover": "9703" }
}
```

成功响应 `200`：`action=START`、`status=RUNNING`（无活动任务时为 `COMPLETED` 且 `processEnded=true`）、`taskId=null`、`activeTaskIds` 为启动后活动任务 ID。同时在同事务写入：`wf_business_binding` 一条（`process_status=RUNNING` 或 `COMPLETED`、`started_at`、已结束则同时写 `finished_at`）、`wf_process_variable` 全部变量快照、`biz_approval_record` 一条 `action=START`、`result_status=RUNNING/COMPLETED`、`operator_id=发起人` 的记录。

错误：字段校验 `400/40001`（含 `businessType` 超 64）；非法变量/保留变量/非法幂等键 `400/40000`（含变量值超 2000 字符）；流程定义不存在 `404/40400` `流程定义不存在: <key>`；定义挂起 `409/40900` `流程定义已挂起，无法启动: <key>`；同业务标识运行中实例 `409/40900`；Redis 不可用 `500/50000`。启动失败或幂等重放不写绑定/变量/审批记录。

#### 4.15.2 撤回流程实例

`POST /api/v1/workflow/instances/{processInstanceId}/withdraw`，权限 `workflow:instance:withdraw`，操作日志 `撤回流程/UPDATE`。

请求体可选：`{ "reason": "信息填错" }`（`reason` 可省略或空白，≤500 字符；默认 Flowable 删除原因/评论 `发起人撤回`）。

- 仅流程发起人可撤回（按 Flowable `startUserId`，回退历史发起人、运行时变量 `initiatorUserId`）；其他人返回 `403/40300` `只有流程发起人可以撤回`。
- 对首个活动任务写入 `withdraw` 类型评论（评论人为发起人），随后 `deleteProcessInstance` 删除运行实例并保留历史记录与评论。
- 成功响应 `200`：`action=WITHDRAW`、`status=WITHDRAWN`、`processEnded=true`、`activeTaskIds=[]`、`taskId=null`。
- 错误：实例不存在 `404/40400` `流程实例不存在: <id>`；已结束 `409/40900` `流程实例已结束，无法撤回`；实例无活动任务 `409/40900` `流程实例当前没有可撤回的任务`；自然幂等重放返回首次 `WITHDRAWN`。

#### 4.15.3 同意审批任务

`POST /api/v1/workflow/tasks/{taskId}/approve`，权限 `workflow:task:approve`，操作日志 `同意审批任务/UPDATE`。

请求体可选：`{ "comment": "同意" }`（≤1000 字符；未填写时 Flowable 评论默认 `同意`，响应 `comment=null`）。

- **普通任务**：仅当前办理人（`assignee`）可操作；写 `approve` 评论并 `complete` 任务。推进到下一节点时 `status=APPROVED`；流程结束 `status=COMPLETED`、`processEnded=true`、`activeTaskIds=[]`。
- **委派任务（Flowable `DelegationState.PENDING`）**：仅当前被委派人（`assignee`）可同意；写 `approve` 评论并 `resolveTask`，任务退回原办理人确认（不 `complete`），返回 `status=DELEGATE_RESOLVED`、`assignee/ownerId=原办理人`；原办理人在委派期间同意返回 `403` `任务已委派给其他用户，等待被委派人处理`。被委派人也可直接驳回。
- **加签任务（任务局部变量 `wfAddSignParticipants` 非空）**：参与人列表内任一用户可同意；每个参与人的同意分别写一条 `approve` 评论并记录到 `wfAddSignApproved`；尚有参与人未同意时返回 `status=SIGN_PENDING`、`pendingUserIds` 为未同意参与人、`activeTaskIds=[taskId]`，不完成任务；全部参与人同意后 `complete` 并返回 `APPROVED`/`COMPLETED`。已同意参与人在任务仍活动时用新幂等键重复提交不再写评论，返回 `SIGN_PENDING` 且 `idempotentReplay=true`。
- 错误：任务不存在 `404/40400` `任务不存在: <id>`；任务已处理且非幂等重放 `409/40900` `任务已处理，请勿重复提交`；无权处理 `403/40300` `无权处理该任务`；任务/流程挂起 `409/40900`。

#### 4.15.4 驳回审批任务

`POST /api/v1/workflow/tasks/{taskId}/reject`，权限 `workflow:task:reject`，操作日志 `驳回审批任务/UPDATE`。

请求体可选：`{ "targetNode": "deptApprove", "comment": "资料不全" }`（`targetNode` 可省略，≤128；`comment` ≤1000，默认评论 `驳回`）。

- 可操作人：普通任务为当前办理人；委派 `PENDING` 任务为被委派人；加签任务为任一参与人。无权限 `403/40300` `无权处理该任务`。
- `targetNode` 校验：等于当前任务节点 → `400/40000` `驳回目标节点不能是当前节点`；不是当前流程定义中的用户任务（`UserTask`）→ `400/40000` `驳回目标节点不存在或不是用户任务: <targetNode>`。
- 统一先写 `reject` 评论。未指定 `targetNode`：`deleteProcessInstance` 终止流程，返回 `status=REJECTED`、`processEnded=true`、`activeTaskIds=[]`，历史删除原因 `驳回: <comment>`。指定 `targetNode`：通过 `ChangeActivityStateBuilder.moveActivityIdTo(current, target).changeState()` 迁移到目标用户任务，返回 `status=REJECTED_TO_NODE`、`targetNode`、迁移后活动任务 `activeTaskIds`（节点分配按目标节点 BPMN 配置）；若意外结束则为 `REJECTED`。

#### 4.15.5 转办审批任务

`POST /api/v1/workflow/tasks/{taskId}/transfer`，权限 `workflow:task:transfer`，操作日志 `转办审批任务/UPDATE`。

请求体必填：`{ "targetUser": 9702, "comment": "请代办" }`（`targetUser` 正整数必填；`comment` 可选 ≤1000，默认评论 `转办给用户 <id>`）。

- 目标用户须存在、未删除且启用，否则 `400/40000` `转办目标用户不存在或已停用: <id>`；目标等于当前办理人 `400/40000` `目标用户不能是当前办理人`。
- 仅当前办理人可转办，否则 `403/40300` `只有当前办理人可以转办`；任务处于委派 `PENDING` 返回 `409/40900` `任务处于委派处理中，需被委派人处理退回后再转办`；存在待处理加签返回 `409/40900` `存在待处理加签，不能转办`。
- 写 `transfer` 评论后执行 `setAssignee`，复查办理人已生效；成功返回 `action=TRANSFER`、`status=TRANSFERRED`、`assignee=<目标用户ID>`、`activeTaskIds=[taskId]`。

#### 4.15.6 加签审批任务

`POST /api/v1/workflow/tasks/{taskId}/add-sign`，权限 `workflow:task:add-sign`，操作日志 `加签审批任务/UPDATE`。

请求体必填：`{ "users": [9702, 9703], "comment": "共同复核" }`（`users` 1~20 个正整数、自动去重；`comment` 可选 ≤1000，默认评论 `加签用户: <ids>`）。

- 仅当前办理人可加签，否则 `403/40300` `只有当前办理人可以加签`；委派 `PENDING` 中返回 `409/40900` `任务处于委派处理中，需被委派人处理退回后再加签`。
- 用户校验：空列表 `400/40001`；一次超过 20 个 `400/40001`（服务层亦校验并返回 `400/40000`）；含自己 → `400/40000` `不能给自己加签`；用户不存在/停用 → `400/40000` `加签用户不存在或已停用: <id>`；已在当前办理人或已有加签列表 → `400/40000` `用户已在当前任务办理或加签列表中: <id>`。允许在已有加签基础上追加新加签人。
- 任务局部变量 `wfAddSignParticipants` 保存逗号分隔的全体参与人（首次为当前办理人 + 新加签人，后续追加），`wfAddSignApproved` 保留已有已同意列表；为每个新用户写入 Flowable 任务身份链接 `addSign`；写 `add_sign` 评论。
- 成功返回 `action=ADD_SIGN`、`status=SIGN_PENDING`、`pendingUserIds=全部未同意参与人`、`activeTaskIds=[taskId]`。存在待处理加签时该任务不能转办或委派（`409`）。
- 约束：这是服务层共同签人门槛，只有通过 `WorkflowService` / 本接口审批才生效；直接在 Flowable 中完成任务不会触发加签门槛。Task4.4 待办查询已纳入 `addSign` 身份链接与 `wfAddSignParticipants` 参与人变量，并剔除已在 `wfAddSignApproved` 中同意的用户（见 §4.16.1）。

#### 4.15.7 委派审批任务

`POST /api/v1/workflow/tasks/{taskId}/delegate`，权限 `workflow:task:delegate`，操作日志 `委派审批任务/UPDATE`。

请求体必填：`{ "targetUser": 9703, "comment": "请复核" }`（`targetUser` 正整数必填；`comment` 可选 ≤1000，默认评论 `委派给用户 <id>`）。

- 目标用户须启用，否则 `400/40000` `委派目标用户不存在或已停用: <id>`；目标等于当前办理人 `400/40000` `目标用户不能是当前办理人`。
- 仅当前办理人可委派，否则 `403/40300` `只有当前办理人可以委派`；委派 `PENDING` 中 → `409` `任务处于委派处理中，需被委派人处理退回后再委派`；存在待处理加签 → `409/40900` `存在待处理加签，不能委派`。
- 写 `delegate` 评论并调用 `delegateTask`，任务进入 `DelegationState.PENDING`：`assignee=目标用户`、`owner=原办理人`。成功返回 `action=DELEGATE`、`status=DELEGATED`、`assignee=<目标用户>`、`ownerId=<原办理人>`、`activeTaskIds=[taskId]`。
- 后续：被委派人同意 → `DELEGATE_RESOLVED` 退回原办理人；被委派人驳回 → 直接按 4.15.4 处理；被委派期间不能转办/加签/再次委派。

#### 4.15.8 催办审批任务

`POST /api/v1/workflow/tasks/{taskId}/urge`，权限 `workflow:task:urge`，操作日志 `催办审批任务/OTHER`。

请求体可选：`{ "message": "请尽快审批" }`（≤500 字符；默认评论 `催办`）。

- 允许人：流程发起人、当前任务办理人、加签参与人；否则 `403/40300` `只有流程发起人或当前任务办理人可以催办`。
- 任务局部变量 `wfUrgeCount` 累加 1（兼容已有数值），写入 `urge` 类型 Flowable 评论。成功返回 `action=URGE`、`status=URGED`、`urgeCount=<累计次数>`、`assignee` 为当前办理人。
- 同一操作人 60 秒内重复催办命中幂等记录（自然键 `urge` 或相同 `Idempotency-Key`）直接重放首次结果并置 `idempotentReplay=true`，次数与评论不增加；幂等键 TTL 60 秒。
- Task4.3 不发送站内信；Task6.5 已接入 SSE 催办提醒（`TASK_URGED`，见 §4.25）；公告发布实时提醒由 Task7.1 接入（`ANNOUNCEMENT_PUBLISHED`，见 §4.26），持久化站内消息中心（`msg_message`）不在 Task7.1 范围、留后续任务。

**常见错误码汇总**

| 场景 | HTTP | code | message |
|---|---|---|---|
| 请求体/路径/字段 Bean Validation | 400 | 40001 | 参数校验明细（缺少流程定义 key、空加签列表、超长评论等） |
| 业务参数、非法变量/幂等键、目标节点非法、目标用户非法 | 400 | 40000 | 具体业务提示 |
| 未认证或令牌无效 | 401 | 40100 | `未登录或登录已过期` |
| 缺少按钮权限 | 403 | 40300 | `无权访问该资源`（`@PreAuthorize` 拦截） |
| 非任务办理人 / 非发起人 / 非允许催办人 | 403 | 40300 | 具体权限提示 |
| 流程定义、流程实例或任务不存在 | 404 | 40400 | `流程定义不存在: ...` / `流程实例不存在: ...` / `任务不存在: ...` |
| 运行中业务单据冲突、流程已结束、已处理、挂起、锁冲突、并发乐观锁 | 409 | 40900 | 具体冲突提示 |
| Redis 锁/幂等存储不可用、数据库异常 | 500 | 50000 | 服务暂不可用或系统内部错误 |

### 4.16 工作流运行期查询与抄送（Task4.4）

由 `oa-workflow` 的 `WorkflowQueryService` 提供只读查询（`WorkflowQueryController` 暴露 4 个分页查询接口），抄送写命令复用 `WorkflowService.cc`（`WorkflowExecutionController` 暴露）；不暴露 Flowable REST。Task4.4 时 OpenAPI 版本 `v0.7.0`；Task4.5 新增绑定查询后为 `v0.8.0`；Task4.6 新增流程图与流转记录查询后为 `v0.9.0`；Task5.1 新增表单定义接口后为 `v0.10.0`；Task5.2 新增请假申请接口后为 `v0.11.0`；Task5.3 新增报销申请与发票接口后为 `v0.12.0`；Task5.4 新增采购与用印申请接口后当前版本 `v0.13.0`（见 §4.17、§4.18、§4.19、§4.20、§4.21、§4.22、§4.23）；Task5.5 审批终态回调不新增接口，OpenAPI 保持 `v0.13.0`（见 §4.24）；Task6.5 新增实时通知 SSE 接口后当前版本 `v0.14.0`（见 §4.25）。

**接口总览**

| 方法与路径 | 按钮权限 | 操作日志 | 说明 |
|---|---|---|---|
| `GET /api/v1/workflow/tasks/todo` | `workflow:task:todo` | 不记录 | 分页查询我的待办 |
| `GET /api/v1/workflow/tasks/done` | `workflow:task:done` | 不记录 | 分页查询我的已办 |
| `GET /api/v1/workflow/instances/started` | `workflow:instance:started` | 不记录 | 分页查询我发起的流程 |
| `GET /api/v1/workflow/instances/cc` | `workflow:instance:cc-list` | 不记录 | 分页查询抄送我的流程 |
| `POST /api/v1/workflow/instances/{processInstanceId}/cc` | `workflow:instance:cc` | `抄送流程` / `UPDATE` | 抄送运行中流程给 1~20 名启用用户 |

- 全部接口要求 Bearer 访问令牌，未认证 `401/40100`；缺少对应按钮权限 `403/40300`；只读查询不写 `sys_oper_log`，抄送写操作写 `sys_oper_log`。
- 数据范围：**全部查询严格按 JWT 解析的当前用户 ID 过滤**（当前办理人/当前加签参与人、评论作者、流程发起人、抄送接收人），不提供跨用户或管理员全局视角，也不经过 MyBatis `@DataPermission`（Flowable `ACT_*` 表不参与数据权限拦截）。
- 通用分页参数：`page` 默认 `1`（`@Min(1)`）；`size` 默认 `20`（`@Min(1)`、`@Max(100)`）；服务层再次兜底页码 `<1` 取 1、条数 `<1` 取 20、`>100` 截断为 100。通用返回体 `PageResult<T>`：`{ "total": number, "page": number, "size": number, "records": T[] }`。
- 过滤参数：`processDefinitionKey` 精确匹配（≤64）；`businessKey` 模糊匹配（≤128）；`taskName` 模糊匹配（仅待办/已办，≤128）；`action` 仅已办（≤16，`APPROVE`/`REJECT`，忽略大小写）；`finished` 仅我发起/抄送我的（布尔，`true` 仅已结束、`false` 仅运行中）。
- 参数错误：Bean Validation 失败 `400/40001`；服务层业务校验（非法 `action` 等）`400/40000`。

**流程状态字段 `status`（已办/我发起/抄送我的）**

| 值 | 判定规则 |
|---|---|
| `RUNNING` | 流程尚未结束（历史实例 `endTime == null`）；运行中实例附带当前活动任务 |
| `COMPLETED` | 流程正常结束（`endTime != null`、无 `withdraw` 评论、`deleteReason == null`） |
| `WITHDRAWN` | 流程存在 `withdraw` 类型评论，或其他非“驳回”开头的删除原因（发起人撤回） |
| `REJECTED` | 流程删除原因以“驳回”开头（部门/审批人驳回终止，删除原因为 `驳回: <comment>`） |

`finished` 为 `endTime != null`（与 `status != RUNNING` 等价）；`deleteReason` 原样返回 Flowable 历史删除原因；`activeTaskIds`/`activeTaskNames` 为运行中实例当前活动任务（按任务创建时间升序，其余为空数组）。流程状态在同一次请求内缓存。

#### 4.16.1 我的待办

`GET /api/v1/workflow/tasks/todo`，权限 `workflow:task:todo`，按任务创建时间倒序、任务 ID 倒序。参数见 §4.16 通用参数（`processDefinitionKey`、`businessKey`、`taskName`）。

**待办口径（与运行期命令可办理规则一致）**

- 当前任务办理人：`assignee = 当前用户`，覆盖普通任务、被委派人（委派 `PENDING`）、加签中的原办理人。
- 加签参与人：存在 `addSign` 任务身份链接，或任务局部变量 `wfAddSignParticipants` 包含当前用户；且任务局部变量 `wfAddSignApproved` 尚未包含当前用户（已同意的加签人不再出现在待办）。
- 委派 `PENDING` 期间仅被委派人（`assignee`）可见，原办理人（`owner`）不可见；被委派人同意退回后任务回到原办理人待办。
- 实现采用 Flowable `NativeTaskQuery` 原生 SQL（MySQL 8.4 `FIND_IN_SET`）对 `ACT_RU_TASK`、`ACT_RE_PROCDEF`、`ACT_RU_EXECUTION`、`ACT_RU_IDENTITYLINK`、`ACT_RU_VARIABLE` 做集合查询，总数与分页准确；列表页再批量补充流程变量、历史流程元数据与任务局部变量，无逐条 N+1 查询。
- 流程定义挂起的任务仍返回并置 `suspended=true`（前端可禁用办理）；正常办理会由运行期接口返回 `409/40900`。

**响应 `records[]`（`TodoTaskItem`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `taskId` / `taskName` / `taskDefinitionKey` | string | 任务 ID / 名称 / BPMN 节点 key |
| `processInstanceId` / `processDefinitionId` | string | 流程实例 ID / 流程定义 ID |
| `processDefinitionKey` / `processDefinitionName` | string | 流程定义 key / 名称（名称为空时回退 key） |
| `businessKey` / `formKey` | string | 业务标识 / 表单标识（流程变量 `formKey`，可为 `null`） |
| `initiatorId` / `initiatorName` | string | 流程发起人用户 ID / 展示名（流程变量 `initiatorName`，可为 `null`） |
| `assigneeId` / `ownerId` | string | 当前办理人 / Flowable owner（委派时为原办理人，否则可为 `null`） |
| `delegationState` | string | 仅委派处理中为 `PENDING`，其他情况 `null`（`RESOLVED` 归一为 `null`） |
| `addSignTask` | boolean | 是否存在加签参与人变量（加签任务） |
| `pendingUserIds` | string[] | 加签任务尚未同意的全部参与人（含原办理人）；非加签任务为 `[]` |
| `urgeCount` | int | 任务局部变量 `wfUrgeCount` 累计催办次数（无则 0） |
| `createdAt` / `dueDate` | ISO-8601 | 任务创建时间 / 到期时间（UTC，`dueDate` 可为 `null`） |
| `suspended` | boolean | 任务是否因流程定义挂起而暂停 |

**Task6.1 前端接入说明**：审批中心 `/approvals` 的待办卡片流（每页 6 条）与批量列表（每页 10 条）共用本接口查询，`page`/`size`/`processDefinitionKey`/`businessKey`/`taskName` 由页面筛选状态生成并同步到 URL 查询参数；业务标识/当前节点输入 320ms 防抖，请求使用 `AbortController` 防竞态。批量同意/驳回复用既有单条 `approve`/`reject` 接口按所选顺序串行调用（每条独立 `Idempotency-Key`，驳回不传 `targetNode` 即终止流程），后端无批量事务接口，部分失败仅汇总失败项并刷新列表。权限 `workflow:task:todo` 缺失展示 403 提示，`workflow:task:approve`/`reject` 缺失时只读不可勾选。详见 `docs/APPROVAL_CENTER.md`。

**Task6.2 前端接入说明**：审批抽屉复用本接口的待办模型（`suspended`、`delegationState`、`addSignTask`、`pendingUserIds`、`assigneeId`）决定模式阻塞；沿用单条 `approve`/`reject`（`reject` 新增可选 `targetNode` 用于退回指定用户任务节点，不传即终止流程）并接入 `transfer`（`{targetUser, comment?}`）与 `add-sign`（`{users, comment?}`）。前端幂等键前缀为 `web-task-${action}-`（`approve`/`reject`/`transfer`/`add-sign`），同一 payload 重试复用同一键，payload 变化或成功后重置。`add-sign` 的 `pendingUserIds` 为含原办理人在内的全部未同意参与人，因此加签 2 人后列表标签显示「加签待 3 人」、成功 Toast 描述「待共同同意 3 人」；转办/加签目标当前通过用户 ID 文本输入，启用状态与业务限制仍由后端校验。详见 `docs/APPROVAL_CENTER.md` §5。

#### 4.16.2 我的已办

`GET /api/v1/workflow/tasks/done`，权限 `workflow:task:done`。参数：通用过滤参数 + `action`（`APPROVE`/`REJECT`，忽略大小写，非法返回 `400/40000` `已办动作只能为 APPROVE 或 REJECT`）；`taskName` 过滤历史任务名称。按审批评论时间倒序、评论 ID 倒序。

- 数据来源（Task4.5 起）：业务侧 `biz_approval_record` 表，SQL 条件 `operator_id = 当前用户 AND action IN ('APPROVE','REJECT')`，支持 `processDefinitionKey` 精确、`businessKey`/`taskName` 模糊、`action` 过滤，按 `occurred_at DESC, id DESC` 数据库分页（`PageResult` 的 `total` 为真实总数）；当前页再批量回查 Flowable 历史流程补全流程当前状态/名称/`formKey`/发起人。`commentId` 为 Flowable 评论 ID，`comment` 为审批记录中保存的有效文案（含默认“同意”/“驳回”）。
- 计入范围：普通任务的同意/驳回；加签参与人的每一次同意（包括最终完成任务前已同意但任务继续等待其他人的中间同意）；被委派人委派处理完成退回原办理人（`DELEGATE_RESOLVED`）。
- 不计入范围：转办、加签、委派、催办、撤回等非审批动作（`transfer`/`add_sign`/`delegate`/`urge`/`withdraw` 评论）。
- `processStatus` 为流程**当前**状态（运行中 `RUNNING` 或已结束的最终状态），`processFinished` 等价于已结束。

**响应 `records[]`（`DoneTaskItem`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `commentId` | string | Flowable 审批评论 ID |
| `taskId` / `taskName` / `taskDefinitionKey` | string | 任务 ID / 名称 / 节点 key（历史任务缺失时可为 `null`） |
| `processInstanceId` / `processDefinitionId` | string | 流程实例 ID / 流程定义 ID |
| `processDefinitionKey` / `processDefinitionName` | string | 流程定义 key / 名称（名称为空回退 key） |
| `businessKey` / `formKey` | string | 业务标识 / 表单标识（流程变量 `formKey`，可为 `null`） |
| `initiatorId` / `initiatorName` | string | 流程发起人用户 ID / 展示名 |
| `action` | string | `APPROVE`（同意，含加签同意/委派退回）或 `REJECT`（驳回） |
| `comment` | string | 审批意见评论正文 |
| `processStatus` / `processFinished` | string / boolean | 流程当前状态 / 是否已结束 |
| `operatedAt` | ISO-8601 | 审批操作时间（UTC） |

#### 4.16.3 我发起的

`GET /api/v1/workflow/instances/started`，权限 `workflow:instance:started`。参数：通用过滤参数 + `finished`（布尔）；按流程启动时间倒序、流程实例 ID 倒序。范围 `HistoricProcessInstanceQuery.startedBy(当前用户)`，包含运行中、已完成、已撤回、已驳回终止的全部实例。

**响应 `records[]`（`StartedProcessItem`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `processInstanceId` / `processDefinitionId` | string | 流程实例 ID / 流程定义 ID |
| `processDefinitionKey` / `processDefinitionName` / `processDefinitionVersion` | string / string / int | 流程定义 key / 名称（为空回退 key）/ 版本号 |
| `businessKey` / `formKey` | string | 业务标识 / 表单标识（可为 `null`） |
| `initiatorId` / `initiatorName` | string | 发起人用户 ID / 展示名 |
| `status` / `finished` | string / boolean | 流程状态（规则见 §4.16）/ 是否已结束 |
| `deleteReason` | string | 流程结束删除原因（撤回原因、`驳回: <意见>` 等；正常结束为 `null`） |
| `startTime` / `endTime` | ISO-8601 | 启动时间 / 结束时间（UTC，运行中 `endTime=null`） |
| `durationInMillis` | number | 流程耗时毫秒（运行中 `null`） |
| `activeTaskIds` / `activeTaskNames` | string[] | 当前活动任务 ID / 名称（按创建时间升序；已结束为 `[]`） |

#### 4.16.4 抄送我的

`GET /api/v1/workflow/instances/cc`，权限 `workflow:instance:cc-list`。参数：通用过滤参数 + `finished`（布尔）；按抄送时间倒序。数据来源为类型 `cc:<当前用户ID>` 的 Flowable 历史评论（见 §4.16.5），因此**流程审批完成、撤回或驳回终止后仍可查询**。同一流程多次抄送给同一用户只返回最近一次抄送记录。

**响应 `records[]`（`CcProcessItem`）**

- 流程字段与 `StartedProcessItem` 相同：`processInstanceId`、`processDefinitionId`、`processDefinitionKey`、`processDefinitionName`、`processDefinitionVersion`、`businessKey`、`formKey`、`initiatorId`、`initiatorName`、`status`、`finished`、`deleteReason`、`startTime`、`endTime`、`durationInMillis`、`activeTaskIds`、`activeTaskNames`。
- 抄送字段：`ccFromId`（抄送人用户 ID）、`ccMessage`（抄送说明，未填写时为 `抄送`）、`ccAt`（抄送时间，UTC ISO-8601）。

#### 4.16.5 抄送流程

`POST /api/v1/workflow/instances/{processInstanceId}/cc`，权限 `workflow:instance:cc`，操作日志 `module=流程执行` / `operation=抄送流程` / `type=UPDATE`，支持可选请求头 `Idempotency-Key`。

请求体（必填）：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `users` | number[] | 是 | 1~20 个正整数，自动去重 | 抄送接收人 `sys_user.id` 列表；不能包含当前操作人自己；每个用户须存在、未删除且启用 |
| `comment` | string | 否 | ≤500 | 抄送说明；未填写时评论正文写入 `抄送`，响应 `comment=null` |

```json
{ "users": [9702, 9703], "comment": "请财务知悉" }
```

- 仅**运行中**流程实例可抄送：实例不存在返回 `404/40400` `流程实例不存在: <processInstanceId>`；流程已结束（含撤回、驳回终止）返回 `409/40900` `流程实例已结束，无法抄送`。
- 抄送持久化：为每个新接收人写入一条 Flowable 历史评论，类型为 `cc:<接收人用户ID>`，评论作者 `userId=当前操作人`，正文为抄送说明；不使用运行期流程身份链接（Flowable 在流程结束时会清理运行期身份链接及对应历史链接，无法保证结束后可查）。
- 自然幂等：同一流程对同一接收人只写一次评论；再次抄送已抄送过的接收人（部分或全部）只新增未抄送过的接收人，若全部已抄送则 `newlyCcUserIds=[]`、`idempotentReplay=true`，不重复写评论。
- 请求幂等：相同 `Idempotency-Key`（10 分钟 TTL，存 Redis `oa:wf:idem:*`）重放首次响应并置 `idempotentReplay=true`；锁粒度为 `instance:<processInstanceId>`（TTL 15 秒），锁冲突 `409/40900`，Redis 不可用 fail-closed `500/50000`。
- 校验错误：空列表/超过 20 个/空用户 ID 等 Bean Validation `400/40001`；不能抄送给自己 `400/40000` `不能抄送给自己`；用户不存在或停用 `400/40000` `抄送用户不存在或已停用: <id>`；超长说明 `400/40000`。
- 权限/未认证：无权限 `403/40300` `无权访问该资源`；未认证 `401/40100`。
- 暂不支持撤回抄送、已读状态、抄送通知推送。

**响应 `data`（`WorkflowCcResult`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `action` | string | 固定 `CC` |
| `processInstanceId` / `processDefinitionId` / `processDefinitionKey` | string | 流程实例 ID / 流程定义 ID / 流程定义 key |
| `businessKey` | string | 业务标识 |
| `operatorId` | string | 抄送操作人用户 ID |
| `ccUserIds` | string[] | 本次请求的全部接收人（去重后顺序） |
| `newlyCcUserIds` | string[] | 本次新写入抄送记录的接收人（已抄送过的不重复） |
| `activeTaskIds` | string[] | 操作后流程仍活动的任务 ID 列表 |
| `comment` | string | 本次抄送说明（未填写为 `null`） |
| `operatedAt` | ISO-8601 | 操作完成时间（UTC；幂等重放为首次执行时间） |
| `idempotentReplay` | boolean | 是否命中请求幂等重放或全部接收人已抄送的自然幂等结果 |

**Task4.4 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| 查询分页/过滤参数校验失败（`page=0`、`size=101`、超长 key/businessKey/taskName/action） | 400 | 40001 | 参数校验明细 |
| 已办 `action` 非 `APPROVE`/`REJECT` | 400 | 40000 | `已办动作只能为 APPROVE 或 REJECT` |
| 抄送给自己 / 接收人不存在或停用 / 超长说明 | 400 | 40000 | 具体业务提示 |
| 抄送流程实例不存在 | 404 | 40400 | `流程实例不存在: <id>` |
| 抄送已结束流程实例、锁冲突、并发冲突 | 409 | 40900 | 具体冲突提示 |

### 4.17 工作流业务绑定、流程变量与审批记录（Task4.5）

由 `oa-workflow` 的 `WorkflowTrackingService` 负责落库与查询：启动流程写入业务绑定、流程变量快照与 `START` 审批记录；全部运行期命令（同意/驳回/撤回/转办/加签/委派/催办/抄送）按动作写入 `biz_approval_record` 并在流程进入终态时更新 `wf_business_binding.process_status/finished_at`（均与 Flowable 命令同事务）。Task4.5 时 OpenAPI 版本 `v0.8.0`（Task4.6 后为 `v0.9.0`，Task5.1 后为 `v0.10.0`，Task5.2 后为 `v0.11.0`，Task5.3 后为 `v0.12.0`，Task5.4 后当前版本 `v0.13.0`）；新增 Flyway `V4__init_workflow_tracking.sql`（三张表：`wf_business_binding`、`wf_process_variable`、`biz_approval_record`，详见 `docs/ER.md` §3.10–3.12 与 `docs/FLOWABLE.md` §12）。

**审批记录动作与结果状态**

| 动作 | `action` | `result_status` | `target_user_id` / `target_node` | `comment_text`（有效文案，含默认） |
|---|---|---|---|---|
| 启动 | `START` | `RUNNING` / `COMPLETED` | 无 | 无（`null`） |
| 普通同意 | `APPROVE` | `APPROVED` / `COMPLETED` | 无 | 填写意见，默认 `同意` |
| 委派退回 | `APPROVE` | `DELEGATE_RESOLVED` | 无 | 填写意见，默认 `委派处理完成，退回原办理人确认` |
| 加签同意（未全部完成） | `APPROVE` | `SIGN_PENDING` | 无 | 填写意见，默认 `同意` |
| 驳回终止 | `REJECT` | `REJECTED` | 无 | 填写意见，默认 `驳回` |
| 驳回到节点 | `REJECT` | `REJECTED_TO_NODE`（意外终止为 `REJECTED`） | `target_node=目标节点 key` | 填写意见，默认 `驳回` |
| 撤回 | `WITHDRAW` | `WITHDRAWN` | 无 | 撤回原因，默认 `发起人撤回`（`task_id/task_name` 为首个活动任务快照） |
| 转办 | `TRANSFER` | `TRANSFERRED` | `target_user_id=目标用户` | 填写说明，默认 `转办给用户 <id>` |
| 加签 | `ADD_SIGN` | `SIGN_PENDING` | 每个新加签用户一行 `target_user_id` | 填写说明，默认 `加签用户: <ids>` |
| 委派 | `DELEGATE` | `DELEGATED` | `target_user_id=目标用户` | 填写说明，默认 `委派给用户 <id>` |
| 催办 | `URGE` | `URGED` | 无 | 催办语，默认 `催办` |
| 抄送 | `CC` | `CC` | 每个新接收人一行 `target_user_id` | 抄送说明，默认 `抄送`（自然幂等/无新增接收人不写） |

- 所有写评论的命令都会记录 Flowable 返回的 `comment_id`；`task_name` 超过 255 截断、`task_definition_key` 超过 128 截断；`occurred_at` 精确到毫秒。
- 流程进入终态时更新绑定：同意至结束 `COMPLETED`；驳回终止/驳回意外结束 `REJECTED`；撤回 `WITHDRAWN`；同时写入 `finished_at`。驳回到节点、加签等待、委派退回等流程仍运行时保持 `RUNNING`。
- 失败命令（403/404/409/参数校验）与幂等重放不重复写审批记录；加签/抄送按目标用户逐人写行（同一请求共用评论 ID 与文案）。

#### 4.17.1 查询业务绑定详情

`GET /api/v1/workflow/business-bindings/{businessKey}`，权限 `workflow:binding:query`（只读，不写 `sys_oper_log`，不记录审计日志），需要 Bearer 访问令牌。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `businessKey` | path | 是 | 非空白，≤128 | 业务标识 |
| `processInstanceId` | query | 否 | ≤128 | 指定流程实例 ID 精确查询历史绑定；省略时返回该 `businessKey` 最新一条绑定（`id` 最大） |

- 同一 `businessKey` 可因撤回/驳回后重新发起而存在多条绑定；每次启动新增一条，默认只返回最新，传 `processInstanceId` 可查询历史实例绑定。
- 访问控制仅由按钮权限 `workflow:binding:query` 决定，不限制“仅发起人本人”（与“我的待办/已办/我发起”按当前用户隔离不同，绑定详情属于业务单据追踪视图）。

**响应 `data`（`BusinessBindingDetail`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 绑定记录主键 |
| `businessKey` | string | 业务标识 |
| `businessType` | string | 业务类型（显式传入，或回退 `formKey` / 流程定义 key） |
| `formKey` | string | 表单标识（可为 `null`） |
| `processDefinitionId` / `processDefinitionKey` | string | 流程定义 ID / key |
| `processInstanceId` | string | 流程实例 ID |
| `processStatus` | string | `RUNNING` / `COMPLETED` / `WITHDRAWN` / `REJECTED`（流程终态时更新） |
| `finished` | boolean | 是否已结束（`finishedAt != null`） |
| `initiatorId` / `initiatorName` / `initiatorDeptId` | string | 发起人用户 ID / 展示名 / 部门 ID（部门可为 `null`） |
| `startedAt` / `finishedAt` | ISO-8601 | 启动时间 / 结束时间（UTC，运行中 `finishedAt=null`） |
| `variables` | object | 启动时流程变量快照（按变量名排序）：`STRING` 还原字符串、`BOOLEAN` 还原布尔、`NUMBER` 整数还原整数、小数还原十进制数；包含标准变量与业务变量 |

**Task4.5 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| `businessKey` 超长或空白、`processInstanceId` 超长 | 400 | 40001 | 参数校验明细 |
| 启动 `businessType` 超长 / 变量值超 2000 字符 | 400 | 40001 / 40000 | 参数校验明细 / 业务提示 |
| 未认证 | 401 | 40100 | `未登录或登录已过期` |
| 无 `workflow:binding:query` 权限 | 403 | 40300 | `无权访问该资源` |
| 绑定不存在（或指定 `processInstanceId` 不匹配） | 404 | 40400 | `业务绑定不存在: <businessKey>` 或 `业务绑定不存在: <businessKey> / <processInstanceId>` |

### 4.18 流程图节点状态与流转记录（Task4.6）

由 `oa-workflow` 的 `WorkflowDiagramService` 提供只读查询（`WorkflowQueryController` 暴露 2 个 GET 接口），供前端自研 SVG 玻璃胶囊节点图与 Bézier 连线直接渲染：流程图数据来自 BPMN 主流程模型 + Flowable 历史活动实例 + 运行期活动任务/执行实例；流转记录来自 `biz_approval_record` 并按 BPMN 模型补全节点名称。不暴露 Flowable REST；无新增 Flyway 迁移；OpenAPI 版本 `v0.9.0`。两个接口共用按钮权限 `workflow:instance:diagram`，只读不写 `sys_oper_log`，仅限制权限、不限定必须为发起人或参与人；权限种子留待 Task10.2，Task4.6 集成测试使用 9900 段临时 RBAC。

#### 4.18.1 查询流程图数据

`GET /api/v1/workflow/instances/{processInstanceId}/diagram`，权限 `workflow:instance:diagram`，需要 Bearer 访问令牌。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `processInstanceId` | path | 是 | 非空白，≤128 | 流程实例 ID |

**响应 `data`（`WorkflowDiagram`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `processInstanceId` | string | 流程实例 ID |
| `processDefinitionId` / `processDefinitionKey` / `processDefinitionName` / `processDefinitionVersion` | string / int | 流程定义 ID/key/名称（为空回退 key）/版本号 |
| `businessKey` | string | 业务标识（可为 `null`） |
| `formKey` | string | 表单标识（流程变量 `formKey`，可为 `null`） |
| `status` | string | 流程状态：`RUNNING` / `COMPLETED` / `WITHDRAWN` / `REJECTED`（派生规则与 §4.16/§4.17 一致） |
| `finished` | boolean | 流程是否已结束（历史流程 `endTime != null`） |
| `deleteReason` | string | 流程结束原因（撤回/驳回原因，正常结束为 `null`） |
| `initiatorId` / `initiatorName` | string | 发起人用户 ID / 展示名（名称可为 `null`） |
| `startedAt` / `endedAt` | ISO-8601 | 流程启动 / 结束时间（UTC，运行中 `endedAt=null`） |
| `durationInMillis` | number | 流程耗时毫秒（运行中为 `null`） |
| `activeNodeIds` | string[] | 当前活动节点 ID 列表（按 BPMN 模型顺序；流程结束为空数组） |
| `nodes` | object[] | BPMN 主流程节点列表（按模型顺序），字段见下表 |
| `edges` | object[] | BPMN 主流程顺序流列表（按模型顺序），字段见下表 |

**`nodes[]`（`DiagramNode`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `nodeId` | string | BPMN 节点 ID |
| `name` | string | 节点名称（为空回退节点 ID） |
| `type` | string | 节点类型：`START_EVENT` / `END_EVENT` / `BOUNDARY_EVENT` / `INTERMEDIATE_CATCH_EVENT` / `INTERMEDIATE_THROW_EVENT` / `USER_TASK` / `SERVICE_TASK` / `SCRIPT_TASK` / `MANUAL_TASK` / `RECEIVE_TASK` / `SEND_TASK` / `BUSINESS_RULE_TASK` / `CALL_ACTIVITY` / `SUB_PROCESS` / `EXCLUSIVE_GATEWAY` / `PARALLEL_GATEWAY` / `INCLUSIVE_GATEWAY` / `EVENT_GATEWAY` / `COMPLEX_GATEWAY` / `FLOW_NODE` |
| `category` | string | 节点分类：事件 `EVENT`、任务 `TASK`、网关 `GATEWAY`、其他 `OTHER` |
| `status` | string | 节点状态：`NOT_STARTED` / `ACTIVE` / `COMPLETED` / `TERMINATED` |
| `reached` | boolean | 是否已到达（`status != NOT_STARTED`） |
| `visitCount` | int | 历史进入该节点的次数（驳回回退/循环会累加） |
| `assigneeId` | string | 当前活动任务办理人 ID；无活动任务时为最近一次历史办理人/完成人 ID（可为 `null`） |
| `ownerId` | string | 当前活动任务的委派原办理人 ID（无委派或非活动时为 `null`） |
| `activeTaskIds` | string[] | 该节点当前活动任务 ID 列表（按任务创建时间升序） |
| `firstStartedAt` / `lastStartedAt` | ISO-8601 | 首次 / 最近一次进入节点时间（UTC） |
| `lastEndedAt` | ISO-8601 | 最近一次离开节点时间（UTC；活动节点为 `null`） |
| `durationInMillis` | number | 已完成访问的累计耗时毫秒（不含仍在进行的访问） |
| `deleteReason` | string | 最近一次访问异常的删除原因（撤回/驳回终止/边界事件取消等，可为 `null`） |

**`edges[]`（`DiagramEdge`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `edgeId` / `sourceRef` / `targetRef` | string | 顺序流 ID、源节点 ID、目标节点 ID |
| `name` | string | 连线名称（可为 `null`） |
| `conditionExpression` | string | 条件表达式原文（条件分支，可为 `null`） |
| `defaultFlow` | boolean | 是否为源网关的默认分支（读取 `Gateway.defaultFlow`） |
| `status` | string | 连线状态：`TAKEN`（已流转）/ `NOT_TAKEN`（未流转） |
| `traversedCount` | int | 历史流转次数 |
| `lastTraversedAt` | ISO-8601 | 最近一次流转时间（UTC，未流转为 `null`） |

**节点与连线状态口径**

- `ACTIVE`：运行期存在该节点的活动任务（`taskDefinitionKey`）或未结束执行实例（`activityId`）；流程结束时 `activeNodeIds` 为空数组。
- 节点历史活动按 `startTime` 升序、`transactionOrder` 升序、ID 升序排列；`ACTIVE` 优先；无访问为 `NOT_STARTED`；非活动节点以最新一次历史访问判定：`endTime != null` 且 `deleteReason` 为空为 `COMPLETED`，存在 `deleteReason` 或访问未正常结束（撤回/驳回终止/回退离开）为 `TERMINATED`。
- 连线流转优先读取历史级别记录为 `sequenceFlow` 的活动实例计数；若历史未记录顺序流，则按相邻节点历史活动序列反推直接顺序流，缺失中间网关记录时在 BPMN 顺序流图中取最短有向路径（如 `deptApprove → amountGateway → end`），驳回回退到无 BPMN 连线的前序节点不会虚构连线。`traversedCount > 0` 即 `TAKEN`。
- 仅展开主流程顶层节点与顺序流；子流程内部节点不展开（`SUB_PROCESS` 作为单节点展示）。

#### 4.18.2 查询流程实例流转记录

`GET /api/v1/workflow/instances/{processInstanceId}/transitions`，权限 `workflow:instance:diagram`，需要 Bearer 访问令牌；路径参数 `processInstanceId` 非空白且 ≤128。

**响应 `data`（`WorkflowTransitions`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `processInstanceId` / `processDefinitionId` / `processDefinitionKey` / `processDefinitionName` | string | 流程实例与定义摘要 |
| `businessKey` | string | 业务标识（可为 `null`） |
| `status` / `finished` | string / boolean | 流程状态与是否结束（口径同 §4.18.1） |
| `records` | object[] | 流转记录时间线，按 `occurredAt` 升序、记录 ID 升序；无审批记录的旧流程返回空数组 |

**`records[]`（`TransitionRecord`）**

| 字段 | 类型 | 说明 |
|---|---|---|
| `sequence` | int | 时间线序号（从 1 开始） |
| `recordId` | number | 业务审批记录 ID（`biz_approval_record.id`） |
| `action` / `resultStatus` | string | 动作与结果状态（取值见 §4.17 表） |
| `taskId` | string | 关联任务 ID（可为 `null`） |
| `nodeId` / `nodeName` | string | 关联 BPMN 节点 ID / 名称；`START` 的 `nodeId` 取主流程开始事件 ID；模型名称优先，回退任务名称或节点 ID |
| `operatorId` / `targetUserId` | string | 操作人用户 ID / 目标用户 ID（转办、委派、加签、抄送等，可为 `null`） |
| `targetNode` / `targetNodeName` | string | 驳回到节点时的目标节点 ID / 模型名称（无目标节点时为 `null`） |
| `comment` / `commentId` | string | 有效意见或原因文案（含默认文案，可为 `null`）/ Flowable 评论 ID（可为 `null`） |
| `occurredAt` | ISO-8601 | 操作发生时间（UTC） |

**Task4.6 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| `processInstanceId` 超过 128 字符或空白 | 400 | 40001 | 参数校验明细 |
| 未认证 | 401 | 40100 | `未登录或登录已过期` |
| 无 `workflow:instance:diagram` 权限 | 403 | 40300 | `无权访问该资源` |
| 流程实例不存在 | 404 | 40400 | `流程实例不存在: <processInstanceId>` |

> 两个接口均为只读查询，不写 `sys_oper_log`；流程图接口在流程定义模型缺失时返回 `404/40400 流程定义模型不存在: <processDefinitionId>`；流转记录接口在模型不可用时降级使用审批记录中的任务名称快照，不阻断查询。

**Task6.3 前端接入说明**：审批抽屉流程轨迹面板 `ApprovalFlowPanel` 在具备 `workflow:instance:diagram` 权限时并行调用上述两个接口，分别维护骨架、错误与重试，并通过 `AbortController` 在切换实例/关闭/卸载时中止请求；无权限时不发请求并展示授权提示。节点图按 `nodes[].status` 渲染 `NOT_STARTED/ACTIVE/COMPLETED/TERMINATED` 玻璃胶囊与活动脉冲，按 `edges[].status` 区分 `TAKEN` 实线/`NOT_TAKEN` 虚线，并展示 `conditionExpression` 与 `defaultFlow` 标签；时间线严格按 `records[]` 升序展示动作、结果、节点名、操作人、`targetNodeName` 与评论。详见 `docs/APPROVAL_CENTER.md` §5.6。

### 4.19 动态表单定义（Task5.1）

由 `oa-business` 的 `FormDefinitionService` 与 `FormSchemaValidator` 提供表单定义 JSON 的校验、规范化、版本管理与查询，`FormDefinitionController` 暴露 5 个接口。存储表为 Flyway `V5__init_form_definition.sql` 创建的 `wf_form_definition`（MySQL `JSON` 列，详见 `docs/ER.md` §3.13 与 `docs/DYNAMIC_FORM.md`）。OpenAPI 版本 `v0.10.0`（Task5.2 后为 `v0.11.0`，Task5.3 后为 `v0.12.0`，Task5.4 后当前版本 `v0.13.0`）。

- 权限：查询类接口（列表/详情/已发布版本）需要 `business:form:list`；创建草稿需要 `business:form:create`；发布需要 `business:form:publish`。
- 审计：创建草稿写操作日志 `module=动态表单`、`operation=创建表单定义草稿`、`type=CREATE`；发布写 `operation=发布表单定义`、`type=UPDATE`；全部读接口不写 `sys_oper_log`。schema 校验失败时仍记录失败操作日志（`status=0`，`error_msg` 含 `表单定义不合法` 前缀）。
- 范围：表单定义为全局资源，不做数据权限过滤；无种子数据（权限与菜单留待 Task10.2），Task5.1 集成测试使用 10000 段临时 RBAC。

#### 4.19.1 创建表单定义草稿版本

`POST /api/v1/forms/definitions`，权限 `business:form:create`，需要 Bearer 访问令牌。

请求体 `CreateFormDefinitionRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `formKey` | string | 是 | `^[a-z][a-z0-9_-]*$`，≤64 | 表单标识；同一 `formKey` 每次创建版本号自动 +1 |
| `formName` | string | 是 | trim 后 1–128 | 表单名称 |
| `description` | string | 否 | trim 后 ≤500 | 表单说明；空白保存为 `null` |
| `schema` | object | 是 | 非 null；严格校验并规范化；序列化后 ≤65536 字节 | 表单定义 JSON（`schemaVersion=1`，详见 `docs/DYNAMIC_FORM.md` §3–§4） |

响应 `data` 为 `FormDefinitionDetail`（字段见 §4.19.3）。`schema` 会先经 `FormSchemaValidator` 校验并规范化（根/字段属性固定顺序、补齐默认值），再写入 `schema_json` JSON 列。

**创建行为**

- 新建 `DRAFT` 版本；`version` 为同 `formKey` 当前最大版本 + 1（从 1 开始，上限 9999）。
- `createdBy` / `updatedBy` 记录当前登录用户 ID；`publishedAt` 为 `null`。
- 并发创建同一版本由唯一键 `uk_wf_form_definition_key_version (form_key, version)` 保护，冲突返回 `409/40900 表单版本创建冲突，请重试`；版本超过 9999 返回 `409/40900 表单版本数量已达上限（9999）: <formKey>`。

#### 4.19.2 分页查询表单定义

`GET /api/v1/forms/definitions`，权限 `business:form:list`，需要 Bearer 访问令牌。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | query | 否 | ≥1，默认 1 | 页码 |
| `size` | query | 否 | 1–100，默认 20 | 每页条数 |
| `formKey` | query | 否 | ≤64 | 表单标识精确匹配（trim） |
| `formName` | query | 否 | ≤128 | 表单名称模糊匹配（trim） |
| `status` | query | 否 | ≤16 | `DRAFT` / `PUBLISHED` / `ARCHIVED`（不区分大小写，非法值 `400/40000`） |

排序：`formKey` 升序、`version` 倒序、`id` 倒序。返回 `PageResult<FormDefinitionSummary>`（`total`、`page`、`size`、`records`），摘要字段：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 表单定义 ID |
| `formKey` / `formName` / `description` | string | 标识 / 名称 / 说明（`description` 可为 `null`） |
| `version` | int | 版本号 |
| `status` | string | `DRAFT` / `PUBLISHED` / `ARCHIVED` |
| `fieldCount` | int | 字段数量（列表不含完整 `schema`） |
| `publishedAt` | ISO-8601 | 发布时间（未发布过为 `null`） |
| `createdBy` | number | 创建人用户 ID |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间（UTC） |

#### 4.19.3 查询表单定义详情

`GET /api/v1/forms/definitions/{id}`，权限 `business:form:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。返回 `FormDefinitionDetail`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 表单定义 ID |
| `formKey` / `formName` / `description` | string | 标识 / 名称 / 说明（`description` 可为 `null`） |
| `version` | int | 版本号 |
| `status` | string | `DRAFT` / `PUBLISHED` / `ARCHIVED` |
| `schema` | object | 规范化后的完整表单定义 JSON（`schemaVersion=1`） |
| `fieldCount` | int | 字段数量 |
| `publishedAt` | ISO-8601 | 发布时间（未发布过为 `null`） |
| `createdBy` / `updatedBy` | number | 创建人 / 最后更新人用户 ID（`updatedBy` 可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间（UTC） |

#### 4.19.4 按表单标识查询已发布版本

`GET /api/v1/forms/definitions/published/{formKey}`，权限 `business:form:list`，需要 Bearer 访问令牌；路径参数 `formKey` ≤64。返回当前 `status=PUBLISHED` 的 `FormDefinitionDetail`（同 `formKey` 至多一个已发布版本，按 `version` 倒序取第一条）。尚未发布或 `formKey` 不存在返回 `404/40400 已发布的表单定义不存在: <formKey>`。供前端动态表单渲染器按 `formKey` 加载当前生效的表单定义。

#### 4.19.5 发布表单定义版本

`POST /api/v1/forms/definitions/{id}/publish`，权限 `business:form:publish`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。无请求体。返回发布后的 `FormDefinitionDetail`。

**发布行为**

- 同一事务内：把同 `formKey` 下其他 `PUBLISHED` 版本置为 `ARCHIVED`（保留 `published_at`），目标版本置为 `PUBLISHED` 并写入 `published_at=当前时间`、`updatedBy=当前用户`。
- 目标版本已是 `PUBLISHED` 时直接返回当前详情（幂等，不更新时间与审计日志字段）。
- `ARCHIVED` 版本可重新发布，用于回滚到历史版本（原 `PUBLISHED` 版本被归档）。
- 状态流转全部由服务端维护，不提供直接修改 `status`、删除或原地修改 schema 的接口；修改表单须创建新版本再发布。

**Task5.1 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| 请求体缺字段 / 字段格式非法（如 `formKey` 大写、超长） | 400 | 40001 | Bean Validation 参数校验明细 |
| `schema` 不合法（未知属性、类型错误、条件规则非法、循环依赖、超过 64KB 等） | 400 | 40000 | `表单定义不合法：...` |
| `schema` 为 `null` | 400 | 40001 | `表单定义 JSON 不能为空`（Bean Validation） |
| 请求体 JSON 畸形 | 400 | 40000 | `请求体格式错误或无法解析` |
| 路径 `{id}` 非数字 | 400 | 40000 | `参数类型错误: id` |
| 路径 `{id}` ≤0 | 400 | 40001 | `表单定义 ID 必须大于 0` |
| 列表 `status` 非法（如 `DELETED`） | 400 | 40000 | `表单状态只支持 DRAFT/PUBLISHED/ARCHIVED` |
| 未认证 / 无按钮权限 | 401 / 403 | 40100 / 40300 | `未登录或登录已过期` / `无权访问该资源` |
| 详情或发布目标不存在 | 404 | 40400 | `表单定义不存在: <id>` |
| 已发布版本不存在 | 404 | 40400 | `已发布的表单定义不存在: <formKey>` |
| 版本号超过 9999 或并发创建冲突 | 409 | 40900 | `表单版本数量已达上限（9999）: <formKey>` / `表单版本创建冲突，请重试` |

### 4.20 请假申请（Task5.2）

由 `oa-business` 的 `LeaveApplicationService` 与纯函数 `LeaveDateCalculator` 提供请假申请主子表、工作日展开、年假余额冻结/恢复、销假与流程启动，`LeaveApplicationController` 暴露 5 个接口。存储表为 Flyway `V6__init_leave_application.sql` 创建的 `leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail`（详见 `docs/ER.md` §3.14–§3.16 与 `docs/LEAVE.md`）。OpenAPI 版本 `v0.11.0`。

- 权限：分页/详情/我的年假余额需要 `business:leave:list`（只读不写日志）；提交请假申请需要 `business:leave:create`；办理销假需要 `business:leave:cancel`。
- 审计：提交写操作日志 `module=请假管理`、`operation=提交请假申请`、`type=CREATE`；销假写 `operation=办理销假`、`type=UPDATE`；失败请求同样记录 `status=0` 与 `error_msg`，读接口不写 `sys_oper_log`。
- 数据权限：列表与详情经 `@DataPermission(table = "biz_leave_apply")` 按当前用户数据范围过滤（`SELF` 按 `created_by`、`DEPT` 按 `dept_id`、`DEPT_AND_CHILD` 按部门子树、`ALL` 全公司）；详情/销假不可见时统一按 `404/40400 请假申请不存在: <id>` 处理，不泄露单据存在性。余额查询只查当前登录用户。
- 范围：无种子数据（`business:leave:list/create/cancel` 的菜单/按钮留待 Task10.2）；审批终态回调已由 Task5.5 通过 `WorkflowBusinessCallbackListener` + `LeaveProcessCallbackHandler` 实现（流程全部通过/驳回终止/撤回时自动更新申请状态并结算/释放年假余额，详见 `docs/CALLBACK.md`），但不包含前端页面（Task6.4）。

#### 4.20.1 提交请假申请

`POST /api/v1/leave/applications`，权限 `business:leave:create`，需要 Bearer 访问令牌。可选请求头 `Idempotency-Key`（1–64 位字母、数字、`.`、`_`、`:`、`-`）。

请求体 `CreateLeaveApplicationRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `leaveType` | string | 是 | NotBlank，≤16；不区分大小写并按大写规范化 | `ANNUAL` / `COMPENSATORY` / `SICK` / `PERSONAL` / `MARRIAGE` / `MATERNITY` / `BEREAVEMENT` |
| `startDate` | date | 是 | 非 null（`yyyy-MM-dd`） | 请假开始日期 |
| `endDate` | date | 是 | 非 null（`yyyy-MM-dd`） | 请假结束日期，不得早于开始日期或跨自然年 |
| `startPeriod` | string | 否 | ≤8；为空默认 `AM` | `AM` / `PM` |
| `endPeriod` | string | 否 | ≤8；为空默认 `PM` | `AM` / `PM` |
| `reason` | string | 是 | NotBlank，trim 后 1–500 | 请假事由 |
| `contactPhone` | string | 否 | ≤32；空白保存为 `null` | 紧急联系电话 |
| `handoverRemark` | string | 否 | ≤500；空白保存为 `null` | 工作交接说明 |

返回 `Result<LeaveSubmitResult>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `idempotentReplay` | boolean | `true` 表示同一操作人相同 `Idempotency-Key` 重放，未重复冻结/启动流程 |
| `application` | object | `LeaveApplicationDetail`（见 §4.20.3） |

**提交行为**

- 按 `LeaveDateCalculator` 展开周一至周五逐工作日明细并汇总 `totalDays`（步长 0.5，单次上限 60 天、跨度上限 92 自然日）；周末跳过，当前未接入法定节假日。
- 生成唯一单号 `applyNo`（`LV-YYYYMMDD-<8位大写十六进制>`），同时作为工作流 `businessKey`；主表写入申请人/部门快照、`created_by`、`dept_id`，状态 `RUNNING`。
- 仅 `ANNUAL` 年假按 `startDate` 年份原子冻结 `leave_balance.frozen_days`；首次申请惰性创建余额（默认 5.0 天，可通过 `oa.leave.annual-default-days` 配置）。余额不足返回 `400/40000 年假余额不足：当前可用 X 天，本次申请 Y 天` 并回滚主表/明细。
- 审批人：部门负责人取 `sys_dept.leader_user_id`（须启用且非申请人本人）；`totalDays > 3` 时总经理取启用角色 `GM`（`oa.leave.gm-role-code`）下 ID 最小的启用用户（须非申请人本人）。缺失或冲突返回 `400/40000`。
- 同一事务调用 `WorkflowService.startProcess(leaveFlow, applyNo, leaveForm, leave, variables, Idempotency-Key)` 启动流程；变量含 `leaveType`、`days`、`startDate`、`endDate`、`startPeriod`、`endPeriod`、`deptApprover`，`days > 3` 时增加 `gmApprover`。流程启动失败（如定义未部署 404、挂起 409）回滚请假单/明细/余额；流程意外立即结束返回 `409/40900 请假流程未产生审批任务，请检查流程定义配置`。
- 相同操作人同一 `Idempotency-Key` 重复提交返回首次申请详情并标记 `idempotentReplay=true`（不比较请求体差异）；并发同键冲突返回 `409/40900 请假申请正在提交或幂等键冲突，请稍后重试`。

#### 4.20.2 分页查询请假申请

`GET /api/v1/leave/applications`，权限 `business:leave:list`，需要 Bearer 访问令牌；按当前用户数据权限范围过滤。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | query | 否 | ≥1，默认 1 | 页码 |
| `size` | query | 否 | 1–100，默认 20 | 每页条数 |
| `status` | query | 否 | ≤16；不区分大小写 | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`/`CLOSED`，非法值 `400/40000` |
| `leaveType` | query | 否 | ≤16；不区分大小写 | 请假类型，非法值 `400/40000` |
| `keyword` | query | 否 | trim 后 ≤64 | 单号或申请人姓名模糊匹配 |

排序：`id` 倒序。返回 `PageResult<LeaveApplicationSummary>`（`total`/`page`/`size`/`records`），摘要字段：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 请假申请 ID |
| `applyNo` | string | 请假单号（业务标识） |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 申请人部门 ID / 名称快照（`deptName` 可为 `null`） |
| `leaveType` | string | 请假类型 |
| `startDate` / `endDate` | date | 请假起止日期 |
| `startPeriod` / `endPeriod` | string | 起止时段 `AM`/`PM` |
| `totalDays` | number | 申请总天数 |
| `status` | string | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`/`CLOSED` |
| `processInstanceId` | string | 流程实例 ID（成功提交后有值） |
| `cancelledDays` | number | 销假取消天数（未销假为 `0.0`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |

#### 4.20.3 查询请假申请详情

`GET /api/v1/leave/applications/{id}`，权限 `business:leave:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。返回数据权限范围内（不存在或不可见均返回 `404/40400 请假申请不存在: <id>`）的 `LeaveApplicationDetail`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 主键 |
| `applyNo` | string | 请假单号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 部门 ID / 名称快照（`deptName` 可为 `null`） |
| `leaveType` | string | 请假类型 |
| `startDate` / `endDate` | date | 请假起止日期 |
| `startPeriod` / `endPeriod` | string | 起止时段 `AM`/`PM` |
| `totalDays` | number | 申请总天数 |
| `reason` | string | 请假事由 |
| `contactPhone` / `handoverRemark` | string | 可选联系信息（可为 `null`） |
| `status` | string | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`/`CLOSED` |
| `processDefinitionKey` | string | 流程定义 key（默认 `leaveFlow`） |
| `processInstanceId` | string | 流程实例 ID（可为 `null`，仅流程启动成功写入） |
| `actualEndDate` / `actualEndPeriod` | date / string | 销假实际结束日期与时段（未销假为 `null`） |
| `cancelledDays` | number | 销假取消天数（未销假为 `0.0`） |
| `cancelReason` / `cancelledAt` / `cancelledBy` | string / ISO-8601 / number | 销假原因、时间、办理人（未销假为 `null`） |
| `createdBy` / `updatedBy` | number | 创建人 / 最后更新人用户 ID（`updatedBy` 可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |
| `details` | array | 逐工作日明细 `LeaveDetailItem`：`leaveDate`（date）、`period`（`FULL`/`AM`/`PM`）、`days`（`FULL=1.0`，`AM/PM=0.5`）、`remark`（可为 `null`），按日期升序 |

#### 4.20.4 办理销假

`POST /api/v1/leave/applications/{id}/cancel`，权限 `business:leave:cancel`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。仅**申请人本人**且状态为 `APPROVED` 的申请可办理；返回销假后的 `LeaveApplicationDetail`（`status=CLOSED`）。

请求体 `CancelLeaveApplicationRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `actualEndDate` | date | 是 | 非 null；须在 `startDate..endDate` 闭区间内 | 实际请假结束日期 |
| `actualEndPeriod` | string | 否 | ≤8；为空默认 `PM` | 实际结束时时段：`AM` 上午结束（下午销假）/ `PM` 全天结束 |
| `reason` | string | 否 | ≤500；空白保存为 `null` | 销假原因 |

**销假计算与状态**

- 实际结束边界含该时段：该日期及之前视为已请假，其余按原明细计算 `cancelledDays = totalDays - takenDays`。原明细 `FULL` 在 `actualEndPeriod=AM` 时仅计 0.5 天，可拆分计算（例：周一至周三 3 天年假，周二 `AM` 结束 → 已用 1.5 天、取消 1.5 天）。
- 状态更新使用原子 `UPDATE ... WHERE status='APPROVED'` 置为 `CLOSED`，写 `actual_end_*`、`cancelled_days`、`cancel_reason`、`cancelled_at`、`cancelled_by`；原始明细表不变，保留原申请记录。
- 年假申请同事务原子恢复 `leave_balance.used_days -= cancelledDays`；非年假不读写余额。
- 非本人返回 `403/40300 仅申请人本人可办理销假`；`CLOSED` → `409/40900 请假申请已销假，不能重复办理`；`RUNNING` → `409/40900 请假申请尚未审批通过，不能办理销假`；`REJECTED`/`WITHDRAWN` → `409/40900 当前状态的请假申请不能办理销假`；无可销假天数或边界越界返回 `400/40000`。
- 审批终态回调（Task5.5）：经 `WorkflowService` 同意并全部通过后，`LeaveProcessCallbackHandler` 同事务把单据 `RUNNING → APPROVED`，年假类型将 `frozen_days` 转入 `used_days`；驳回终止/撤回分别置 `REJECTED`/`WITHDRAWN` 并释放冻结天数；非年假只改状态。余额条件更新 0 行时审批返回 `409/40900 年假余额状态异常，无法结算审批通过的冻结天数` / `年假余额状态异常，无法释放驳回或撤回的冻结天数`，整笔审批回滚。详见 `docs/CALLBACK.md`。

#### 4.20.5 查询我的年假余额

`GET /api/v1/leave/balances/me`，权限 `business:leave:list`，需要 Bearer 访问令牌。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `year` | query | 否 | 2000–2100，默认当前自然年 | 余额年度 |

返回 `LeaveBalanceView`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `userId` | number | 当前用户 ID |
| `year` | int | 余额年度 |
| `totalDays` | number | 年度总额度 |
| `usedDays` | number | 已使用天数（审批通过并结算后） |
| `frozenDays` | number | 审批中冻结天数 |
| `availableDays` | number | 可用天数 = `totalDays - usedDays - frozenDays` |
| `initialized` | boolean | 是否存在余额记录；`false` 表示按默认额度（默认 5.0 天）返回且未落库 |

**Task5.2 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| 请求体缺字段 / 超长 / 空白必填项 / 分页或年份越界 / 路径 ID ≤0 | 400 | 40001 | Bean Validation 参数校验明细 |
| 请求体 JSON 畸形或路径 ID 非数字 | 400 | 40000 | `请求体格式错误或无法解析` / `参数类型错误: id` |
| 请假类型/状态/时段非法 | 400 | 40000 | `请假类型只支持 ...` / `请假状态只支持 ...` / `开始时段只支持 AM 或 PM` |
| 日期倒置、跨年、跨度过大、无工作日、超过 60 天 | 400 | 40000 | 对应领域校验消息（见 `docs/LEAVE.md` §3） |
| 年假余额不足 | 400 | 40000 | `年假余额不足：当前可用 X 天，本次申请 Y 天` |
| 部门未配置有效负责人 / 申请人即部门负责人 / 无有效总经理审批人 | 400 | 40000 | 对应审批人解析消息（见 `docs/LEAVE.md` §5.2） |
| 幂等键格式非法 | 400 | 40000 | `幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线` |
| 销假边界越界、实际结束不早于原结束、无可销假天数 | 400 | 40000 | 对应销假校验消息（见 `docs/LEAVE.md` §7） |
| 未认证 / 当前用户失效 | 401 | 40100 | `未登录或登录已过期` 等 |
| 无按钮权限 / 非申请人办理销假 | 403 | 40300 | `无权访问该资源` / `仅申请人本人可办理销假` |
| 请假申请不存在或不在数据权限范围 | 404 | 40400 | `请假申请不存在: <id>` |
| 流程定义不存在（提交时） | 404 | 40400 | 流程服务返回的流程定义不存在消息 |
| 并发幂等键冲突 / 销假状态冲突 / 流程未产生审批任务 | 409 | 40900 | `请假申请正在提交或幂等键冲突，请稍后重试` / `请假申请已销假，不能重复办理` / `请假流程未产生审批任务，请检查流程定义配置` 等 |

### 4.21 报销申请与发票（Task5.3）

由 `oa-business` 的 `ExpenseApplicationService`、`ExpenseInvoiceService`、`ExpenseAmountCalculator` 提供报销申请主子表、明细金额汇总、发票 MinIO 上传/下载/删除、发票原子绑定与流程启动，`ExpenseApplicationController` 暴露 6 个操作（5 个路径）。存储表为 Flyway `V7__init_expense_application.sql` 创建的 `biz_expense_apply`、`biz_expense_item`、`biz_expense_invoice`（详见 `docs/ER.md` §3.17–§3.19 与 `docs/EXPENSE.md`）；发票文件存 MinIO（`ExpenseInvoiceStorage` SPI + `MinioExpenseInvoiceStorage`，SDK `io.minio:minio:9.0.4`）。OpenAPI 版本 `v0.12.0`。

- 权限：列表/详情/发票下载需要 `business:expense:list`（只读不写日志）；上传发票/删除发票/提交报销需要 `business:expense:create`。
- 审计（`module=报销管理`）：上传发票 `operation=上传发票`、`type=CREATE`；删除发票 `operation=删除发票`、`type=DELETE`；提交报销申请 `operation=提交报销申请`、`type=CREATE`；失败请求记录 `status=0` 与 `error_msg`，读接口不写审计。
- 数据权限：列表/详情经 `@DataPermission(table = "biz_expense_apply")` 按当前用户数据范围过滤；详情不可见或不存在统一 `404/40400 报销申请不存在: <id>`。发票访问：未绑定仅上传人可见/可删/可下载；已绑定发票下载按所属报销申请的数据权限校验，受限统一 `404/40400 发票不存在: <id>`。
- 范围：无种子数据（`business:expense:*` 菜单/按钮留待 Task10.2）；审批终态回调已由 Task5.5 实现（`ExpenseProcessCallbackHandler` 自动更新 `status` 为 `APPROVED`/`REJECTED`/`WITHDRAWN`，`payment_status` 保持 `UNPAID`，详见 `docs/CALLBACK.md`）；不包含打款动作（`payment_status` 仅初始化为 `UNPAID`，预留 `paid_at/paid_by`）与前端页面。

#### 4.21.1 提交报销申请

`POST /api/v1/expenses/applications`，权限 `business:expense:create`，需要 Bearer 访问令牌。可选请求头 `Idempotency-Key`（1–64 位字母、数字、`.`、`_`、`:`、`-`）。

请求体 `CreateExpenseApplicationRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `title` | string | 是 | NotBlank，≤128 | 报销标题/事由（trim 保存） |
| `remark` | string | 否 | ≤500；空白保存为 `null` | 报销备注 |
| `items` | array | 是 | 1–50 条；每条 `@Valid` | 费用明细，见下表；总金额由服务端按明细汇总，**请求不接收客户端总金额** |
| `invoiceIds` | number[] | 否 | ≤100（业务默认上限 20 张）；每个 ID >0 | 已上传发票 ID；需本人上传、未绑定、不可重复；提交时原子绑定 |

`items[]`（`ExpenseItemRequest`）：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `expenseDate` | date | 是 | 非 null（`yyyy-MM-dd`），年份 2000–2100，不得晚于当天 | 费用发生日期 |
| `category` | string | 是 | NotBlank，≤16；trim 后转大写 | `TRAVEL`/`TRANSPORT`/`HOTEL`/`MEAL`/`OFFICE`/`COMMUNICATION`/`OTHER` |
| `description` | string | 是 | NotBlank，trim 后 ≤200 | 费用说明 |
| `amount` | number | 是 | >0，最多 8 位整数、2 位小数；单条上限 `1000000.00` | 费用金额（元）；超过两位小数不静默舍入，直接拒绝 |
| `remark` | string | 否 | ≤200；空白保存为 `null` | 明细备注 |

返回 `Result<ExpenseSubmitResult>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `idempotentReplay` | boolean | `true` 表示同一操作人相同 `Idempotency-Key` 重放，未重复写库/绑定/启动流程 |
| `application` | object | `ExpenseApplicationDetail`（见 §4.21.3） |

**提交行为**

- 生成唯一单号 `applyNo`（`EX-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`；主表写入申请人/部门快照、`created_by`、`dept_id`，`status=RUNNING`、`payment_status=UNPAID`，`total_amount` 为明细汇总（整单上限 `9999999.99`）。
- 审批人：部门负责人取 `sys_dept.leader_user_id`（启用且非申请人本人）；`totalAmount > oa.expense.finance-threshold-amount`（默认 `5000.00`）时解析启用角色 `FINANCE` 下 ID 最小的启用用户（非申请人本人）。缺失或与申请人冲突返回 `400/40000`。
- 发票绑定：逐张校验存在、归属当前上传人、未绑定；使用单条原子 `UPDATE ... WHERE uploaded_by=? AND apply_id IS NULL AND id IN (...)`，影响行数不符返回 `409/40900 发票已被其他报销申请使用或状态已变更，请刷新后重试`。
- 同一事务调用 `WorkflowService.startProcess(expenseFlow, applyNo, expenseForm, expense, variables, Idempotency-Key)` 启动流程；变量含 `amount`、`needFinance`、`title`、`itemCount`、`deptApprover`，`needFinance=true` 时增加 `financeApprover`。流程模板 `processes/expenseFlow.bpmn20.xml`：`start → deptApprove（部门负责人审批）→ amountGateway →（${needFinance}）financeApprove（财务会签）→ end`，默认分支直接结束；流程定义不自动部署，缺失/挂起按流程服务错误返回（404/409），主表/明细/发票绑定整体回滚，发票文件保留在 MinIO 且仍为未绑定；流程意外立即结束返回 `409/40900 报销流程未产生审批任务，请检查流程定义配置`。
- 相同操作人同一 `Idempotency-Key` 重复提交返回首次详情并标记 `idempotentReplay=true`（不比较请求体差异）；并发同键由唯一键 `(created_by, request_id)` 兜底返回 `409/40900 报销申请正在提交或幂等键冲突，请稍后重试`；失败请求不占用幂等键。

#### 4.21.2 分页查询报销申请

`GET /api/v1/expenses/applications`，权限 `business:expense:list`，需要 Bearer 访问令牌；按当前用户数据权限范围过滤。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | query | 否 | ≥1，默认 1 | 页码（越界 `400/40001`） |
| `size` | query | 否 | 1–100，默认 20 | 每页条数 |
| `status` | query | 否 | ≤16；不区分大小写 | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`，非法值 `400/40000` |
| `paymentStatus` | query | 否 | ≤16；不区分大小写 | `UNPAID`/`PAID`，非法值 `400/40000` |
| `keyword` | query | 否 | trim 后 ≤64 | 单号/申请人姓名/标题模糊匹配 |

排序：`id` 倒序。返回 `PageResult<ExpenseApplicationSummary>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 报销申请 ID |
| `applyNo` | string | 报销单号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 申请人部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` | string | 报销标题/事由 |
| `totalAmount` | number | 明细汇总金额（两位小数） |
| `status` | string | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `paymentStatus` | string | `UNPAID`/`PAID` |
| `processInstanceId` | string | 流程实例 ID（可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |

#### 4.21.3 查询报销申请详情

`GET /api/v1/expenses/applications/{id}`，权限 `business:expense:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。返回数据权限范围内的 `ExpenseApplicationDetail`；不存在或不可见统一 `404/40400 报销申请不存在: <id>`。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `applyNo` | number / string | 主键 / 报销单号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` / `remark` | string | 标题 / 备注（`remark` 可为 `null`） |
| `totalAmount` | number | 明细汇总金额 |
| `status` / `paymentStatus` | string | 审批状态 / 打款状态 |
| `processDefinitionKey` / `processInstanceId` | string | 流程定义 key（默认 `expenseFlow`）/ 流程实例 ID（可为 `null`） |
| `paidAt` / `paidBy` | ISO-8601 / number | 打款时间与操作人（本任务为 `null`，后续打款任务写入） |
| `createdBy` / `updatedBy` | number | 创建人 / 最后更新人（`updatedBy` 可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |
| `items` | array | 费用明细 `ExpenseItemView`：`id`、`expenseDate`（date）、`category`、`description`、`amount`、`remark`，按 `sort_order` 升序 |
| `invoices` | array | 已绑定发票 `ExpenseInvoiceView`（见 §4.21.4），按 `id` 升序；不暴露 MinIO 对象键 |

#### 4.21.4 上传报销发票

`POST /api/v1/expenses/invoices`，权限 `business:expense:create`，需要 Bearer 访问令牌；`Content-Type: multipart/form-data`，文件字段名 `file`（必填）。

- 仅接受扩展名 `pdf`/`jpg`/`jpeg`/`png`，且文件魔数必须与扩展名一致的真实 PDF/JPEG/PNG；服务端忽略客户端 `Content-Type` 并重新识别。单张默认上限 10MB（`oa.expense.max-invoice-size-mb`，框架单文件上限 12MB）；空文件 `400/40000 发票文件不能为空`；扩展名不支持 `400/40000 发票文件仅支持 PDF、JPG、PNG 格式`；魔数不匹配 `400/40000 发票文件内容与扩展名不匹配，仅支持真实的 PDF、JPG、PNG 文件`；超限 `400/40000 发票文件大小不能超过 10MB`；超过框架限制 `400/40000 上传文件大小超过系统限制`；缺少文件字段 `400/40000 缺少必填文件字段: file`。
- 单用户未绑定发票默认最多 50 张（`oa.expense.max-pending-invoices`）→ `400/40000 待提交发票数量已达上限（50 张），请先提交或删除`。
- 文件名去除路径、trim、拒绝控制字符、≤255；对象键随机 `expense-invoices/yyyy/MM/<32位小写十六进制>.<pdf|jpg|png>`，写入 MinIO 默认桶 `oa-files`（`oa.storage.minio.bucket`），元数据写入 `biz_expense_invoice`（`apply_id=NULL`，`sha256` 为小写十六进制）；元数据插入失败补偿删除对象；MinIO 未配置凭据/不可用返回 `500/50000 发票存储服务暂不可用，请稍后重试`。

返回 `Result<ExpenseInvoiceView>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 发票 ID（提交报销时放入 `invoiceIds`） |
| `applyId` | number/null | 上传后未绑定固定为 `null`；绑定后详情返回所属报销申请 ID |
| `originalName` | string | 清洗后的原始文件名 |
| `contentType` | string | `application/pdf` / `image/jpeg` / `image/png` |
| `sizeBytes` | number | 文件字节数 |
| `sha256` | string | 文件 SHA-256（64 位小写十六进制） |
| `createdAt` | ISO-8601 | 上传时间 |

#### 4.21.5 删除未绑定发票

`DELETE /api/v1/expenses/invoices/{id}`，权限 `business:expense:create`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。仅上传人本人且尚未关联报销申请的发票可删除，同时删除元数据与 MinIO 对象，返回 `Result<Void>`。已绑定返回 `409/40900 发票已关联报销申请，不能删除`；非本人或不存在统一 `404/40400 发票不存在: <id>`。

#### 4.21.6 下载报销发票

`GET /api/v1/expenses/invoices/{id}/download`，权限 `business:expense:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。成功时**直接返回文件二进制流**（非 `Result`）：`Content-Type` 为服务端识别类型，`Content-Disposition: attachment`（UTF-8 文件名），`Cache-Control: no-store`。未绑定发票仅上传人可下载；已绑定发票须对所属报销申请具备数据权限；受限或不存在统一 `404/40400 发票不存在: <id>`；对象缺失 `404/40400 发票文件不存在`；对象存储不可用 `500/50000 发票存储服务暂不可用，请稍后重试`。

**Task5.3 常见错误补充**

| 场景 | HTTP | code | message |
|---|---|---|---|
| 请求体缺字段 / 空白必填 / 超长 / 明细条数或发票 ID 容器超限 / 金额三位小数 / 分页或日期非法 / 路径 ID ≤0 | 400 | 40001 | Bean Validation 参数校验明细 |
| 请求体 JSON 畸形或路径 ID 非数字 | 400 | 40000 | `请求体格式错误或无法解析` / `参数类型错误: id` |
| 日期早于 2000 或晚于 2100、晚于今天；类别非法；金额 ≤0 或超单条/整单上限 | 400 | 40000 | 对应领域校验消息（见 `docs/EXPENSE.md` §4） |
| 部门未配置有效负责人 / 申请人为部门负责人 / 无有效财务审批人 / 申请人为财务审批人 | 400 | 40000 | 对应审批人解析消息（见 `docs/EXPENSE.md` §4） |
| 发票 ID 重复 / 超过 20 张 / 非本人上传或不存在 | 400 | 40000 | `发票 ID 不能重复: <id>` / `发票数量不能超过 20 张` / `发票不存在或无权使用: <id>` |
| 发票文件扩展名不支持 / 魔数不匹配 / 空文件 / 超过 10MB / 待提交数量到达上限 / 缺 `file` 字段 / 超过框架上传限制 | 400 | 40000 | 见 §4.21.4 |
| 幂等键格式非法 | 400 | 40000 | `幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线` |
| 未认证 / 当前用户失效 | 401 | 40100 | `未登录或登录已过期` 等 |
| 无按钮权限 | 403 | 40300 | `无权访问该资源` |
| 报销申请不存在或不在数据权限范围 / 发票不存在或无权访问（含跨用户、跨数据范围） | 404 | 40400 | `报销申请不存在: <id>` / `发票不存在: <id>` / `发票文件不存在` |
| 发票已关联报销申请或并发绑定冲突 / 重复提交幂等键冲突 / 流程未产生审批任务 / 已绑定发票删除 | 409 | 40900 | 见 §4.21.1、§4.21.5 |
| MinIO 未配置凭据或访问失败 | 500 | 50000 | `发票存储服务暂不可用，请稍后重试` / `对象存储未配置访问凭据，请联系管理员` |

### 4.22 采购申请（Task5.4）

由 `oa-business` 的 `PurchaseApplicationService`、`PurchaseAmountCalculator`、`ProcurementApprovers`、`ProcurementSupport` 提供采购申请主子表、明细「数量 × 单价」金额计算与汇总、审批人解析、归档编号预留与流程启动，`PurchaseApplicationController` 暴露 3 个操作（3 个路径）。存储表为 Flyway `V8__init_purchase_and_seal_application.sql` 创建的 `biz_purchase_apply`、`biz_purchase_item`（详见 `docs/ER.md` §3.20–§3.21 与 `docs/PROCUREMENT.md`）；流程模板 `processes/purchaseFlow.bpmn20.xml`（不自动部署）。OpenAPI 版本 `v0.13.0`。

- 权限：列表/详情需要 `business:purchase:list`（只读不写日志）；提交需要 `business:purchase:create`。
- 审计（`module=采购管理`）：提交采购申请 `operation=提交采购申请`、`type=CREATE`；失败请求记录 `status=0` 与 `error_msg`，读接口不写审计。
- 数据权限：列表/详情经 `@DataPermission(table = "biz_purchase_apply")` 按当前用户数据范围过滤；详情不可见或不存在统一 `404/40400 采购申请不存在: <id>`。
- 范围：无种子数据（`business:purchase:*` 菜单/按钮留待 Task10.2）；审批终态回调已由 Task5.5 实现（`PurchaseProcessCallbackHandler` 自动更新 `status`，审批通过时写入 `archivedAt`，驳回/撤回保持 `archivedAt=null`，详见 `docs/CALLBACK.md`）；不包含前端页面。

#### 4.22.1 提交采购申请

`POST /api/v1/purchases/applications`，权限 `business:purchase:create`，需要 Bearer 访问令牌。可选请求头 `Idempotency-Key`（1–64 位字母、数字、`.`、`_`、`:`、`-`）。

请求体 `CreatePurchaseApplicationRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `title` | string | 是 | NotBlank，≤128 | 采购标题/事由（trim 保存） |
| `remark` | string | 否 | ≤500；空白保存为 `null` | 采购备注 |
| `items` | array | 是 | 1–50 条（容器上限 50，同步 `oa.purchase.max-items`）；每条 `@Valid` | 采购明细；行金额与总金额由服务端计算，**请求不接收行金额或总金额** |

`items[]`（`PurchaseItemRequest`）：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `itemName` | string | 是 | NotBlank，trim 后 ≤128 | 物品名称 |
| `specification` | string | 否 | ≤128；空白保存为 `null` | 规格型号 |
| `unit` | string | 是 | NotBlank，trim 后 ≤16 | 计量单位（如 台/套/箱） |
| `quantity` | number | 是 | `>0`，最多 5 位整数、2 位小数（上限 `99999.99`） | 数量；超过两位小数直接拒绝 |
| `unitPrice` | number | 是 | `>0`，最多 6 位整数、2 位小数（上限 `999999.99`） | 单价（元）；超过两位小数直接拒绝 |
| `remark` | string | 否 | ≤200；空白保存为 `null` | 明细备注 |

返回 `Result<PurchaseSubmitResult>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `idempotentReplay` | boolean | `true` 表示同一操作人相同 `Idempotency-Key` 重放，未重复写库/启动流程 |
| `application` | object | `PurchaseApplicationDetail`（见 §4.22.3） |

**提交行为**

- 生成采购单号 `applyNo`（`PO-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`，同时生成归档编号 `archiveNo`（`ARC-PO-YYYYMMDD-<8位大写十六进制>`，即 `ARC-` + 单号）并预留，均受唯一键保护；`archivedAt` 提交时为空，审批通过时由 Task5.5 回调写入当前时间（驳回/撤回保持为空）。
- 明细逐条计算行金额 `quantity × unitPrice`（`setScale(2, UNNECESSARY)`），行金额必须 `>0` 且 `≤1000000.00`；整单 `totalAmount` 为各行之和，上限 `9999999.99`；主表写入申请人/部门快照、`created_by`、`dept_id`，`status=RUNNING`。
- 审批人解析：申请人须为启用用户且所属部门可用；部门负责人取 `sys_dept.leader_user_id`（启用且非申请人本人）；财务会签集合取启用角色 `FINANCE` 下全部启用用户、剔除申请人、去重并按用户 ID 升序取前 `max-countersign-users`（默认 20）人，不足 `min-countersign-users`（默认 2）人报错；`totalAmount > oa.purchase.high-amount-threshold`（默认 `50000.00`）时再解析启用角色 `GM` 下 ID 最小的启用用户（非申请人本人）。缺失或冲突返回 `400/40000`。
- 同一事务先插入主表（并发同幂等键唯一键冲突 `409/40900 采购申请正在提交或幂等键冲突，请稍后重试`）→ 插入明细 → 调用 `WorkflowService.startProcess(purchaseFlow, applyNo, purchaseForm, purchase, variables, Idempotency-Key)` 启动流程 → 回写流程实例 ID；任一步失败整体回滚。流程变量含 `amount`、`highAmount`、`title`、`itemCount`、`deptApprover`、`financeApprovers`（字符串列表，`wf_process_variable` 以 `LIST` 类型保存）、`financeApproverCount`，`highAmount=true` 时增加 `gmApprover`。
- 流程模板 `processes/purchaseFlow.bpmn20.xml`：`start → deptApprove（部门负责人审批）→ financeCountersign（财务会签，并行多实例 collection=${financeApprovers}，elementVariable=financeApprover，全部同意才完成）→ amountGateway（默认 flowNormalEnd）→ ${highAmount} 时 gmApprove（总经理审批）→ end`。流程定义不自动部署，缺失/挂起按流程服务错误返回（404/409）并整体回滚；流程意外立即结束返回 `409/40900 采购流程未产生审批任务，请检查流程定义配置`。
- 相同操作人同一 `Idempotency-Key` 重复提交返回首次详情并标记 `idempotentReplay=true`（不比较请求体差异）；失败请求不占用幂等键。

#### 4.22.2 分页查询采购申请

`GET /api/v1/purchases/applications`，权限 `business:purchase:list`，需要 Bearer 访问令牌；按当前用户数据权限范围过滤。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | query | 否 | ≥1，默认 1 | 页码（越界 `400/40001`） |
| `size` | query | 否 | 1–100，默认 20 | 每页条数 |
| `status` | query | 否 | ≤16；不区分大小写 | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`，非法值 `400/40000` |
| `keyword` | query | 否 | trim 后 ≤64 | 单号/归档编号/申请人姓名/标题模糊匹配 |

排序：`id` 倒序。返回 `PageResult<PurchaseApplicationSummary>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 采购申请 ID |
| `applyNo` / `archiveNo` | string | 采购单号 / 归档编号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 申请人部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` | string | 采购标题/事由 |
| `totalAmount` | number | 明细汇总金额（两位小数） |
| `status` | string | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `processInstanceId` | string | 流程实例 ID（可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |

#### 4.22.3 查询采购申请详情

`GET /api/v1/purchases/applications/{id}`，权限 `business:purchase:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。返回数据权限范围内的 `PurchaseApplicationDetail`；不存在或不可见统一 `404/40400 采购申请不存在: <id>`。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `applyNo` / `archiveNo` | number / string | 主键 / 采购单号 / 归档编号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` / `remark` | string | 标题 / 备注（`remark` 可为 `null`） |
| `totalAmount` | number | 明细汇总金额 |
| `status` | string | 审批状态 |
| `processDefinitionKey` / `processInstanceId` | string | 流程定义 key（默认 `purchaseFlow`）/ 流程实例 ID（可为 `null`） |
| `archivedAt` | ISO-8601 | 归档时间（提交为 `null`；审批通过时由 Task5.5 回调写入，驳回/撤回保持 `null`） |
| `createdBy` / `updatedBy` | number | 创建人 / 最后更新人（`updatedBy` 可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |
| `items` | array | 采购明细 `PurchaseItemView`：`id`、`itemName`、`specification`、`unit`、`quantity`、`unitPrice`、`amount`、`remark`，按 `sort_order` 升序 |

#### 4.22.4 采购错误口径

| 场景 | HTTP | code | 消息 |
|---|---|---|---|
| 请求体缺字段 / 空白必填 / 超长 / 明细为空或超过 50 条 / 数量或单价格式非法 / 分页非法 | 400 | 40001 | Bean Validation 参数校验明细 |
| 请求体 JSON 畸形或路径 ID 非数字 / 路径 ID ≤0 | 400 | 40000 | `请求体格式错误或无法解析` / `参数类型错误: id` / `采购申请 ID 必须大于 0` |
| 标题/备注/明细字段超长、行金额超 `1000000.00`、总金额超 `9999999.99`、金额非有限数或非正 | 400 | 40000 | 对应领域校验消息（见 `docs/PROCUREMENT.md` §3.1） |
| 部门未配置有效负责人 / 申请人为部门负责人 / 财务会签人数不足 / 无有效总经理 / 申请人为总经理 | 400 | 40000 | `所属部门未配置有效负责人，无法发起采购流程` / `申请人不能同时作为部门审批人，请联系管理员配置部门负责人` / `未找到足够的财务会签审批人（角色 FINANCE，至少需要 2 名有效用户且不含申请人）` / `未找到有效的总经理审批人（角色 GM），大额采购申请无法发起流程` / `申请人不能同时作为总经理审批人` |
| 幂等键格式非法 | 400 | 40000 | `幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线` |
| 当前用户不存在/停用/部门不可用 | 401 | 40100 | `当前用户不存在、已停用或所属部门不可用` |
| 未认证 / 当前用户失效 | 401 | 40100 | `未登录或登录已过期` 等 |
| 无按钮权限 | 403 | 40300 | `无权访问该资源` |
| 采购申请不存在或不在数据权限范围 | 404 | 40400 | `采购申请不存在: <id>` |
| 重复提交幂等键冲突 / 流程未产生审批任务 | 409 | 40900 | `采购申请正在提交或幂等键冲突，请稍后重试` / `采购流程未产生审批任务，请检查流程定义配置` |

### 4.23 用印申请（Task5.4）

由 `oa-business` 的 `SealApplicationService`、`SealAmountCalculator` 及共用 `ProcurementApprovers` 提供用印申请提交（六类印章、合同金额阈值分支、财务多实例会签、归档编号预留、流程启动）与分页/详情查询，`SealApplicationController` 暴露 3 个操作（3 个路径）。存储表为 Flyway `V8__init_purchase_and_seal_application.sql` 创建的 `biz_seal_apply`（详见 `docs/ER.md` §3.22 与 `docs/PROCUREMENT.md`）；流程模板 `processes/sealFlow.bpmn20.xml`（不自动部署）。OpenAPI 版本 `v0.13.0`。

- 权限：列表/详情需要 `business:seal:list`（只读不写日志）；提交需要 `business:seal:create`。
- 审计（`module=用印管理`）：提交用印申请 `operation=提交用印申请`、`type=CREATE`；失败请求记录 `status=0` 与 `error_msg`，读接口不写审计。
- 数据权限：列表/详情经 `@DataPermission(table = "biz_seal_apply")` 按当前用户数据范围过滤；详情不可见或不存在统一 `404/40400 用印申请不存在: <id>`。
- 范围：无种子数据（`business:seal:*` 菜单/按钮留待 Task10.2）；审批终态回调已由 Task5.5 实现（`SealProcessCallbackHandler` 自动更新 `status`，审批通过时写入 `archivedAt`，驳回/撤回保持 `archivedAt=null`，详见 `docs/CALLBACK.md`）；不包含前端页面。

#### 4.23.1 提交用印申请

`POST /api/v1/seals/applications`，权限 `business:seal:create`，需要 Bearer 访问令牌。可选请求头 `Idempotency-Key`（1–64 位字母、数字、`.`、`_`、`:`、`-`）。

请求体 `CreateSealApplicationRequest`：

| 字段 | 类型 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `title` | string | 是 | NotBlank，≤128 | 用印标题/事由（trim 保存） |
| `sealType` | string | 是 | NotBlank，≤16；trim 后转大写 | `OFFICIAL` 公章 / `CONTRACT` 合同章 / `FINANCE` 财务章 / `LEGAL` 法人章 / `HR` 人事章 / `OTHER` 其他 |
| `documentName` | string | 是 | NotBlank，trim 后 ≤128 | 用印文件名称 |
| `copies` | number | 是 | 1–100（同步 `oa.seal.max-copies`） | 用印份数 |
| `useDate` | date | 是 | 非 null（`yyyy-MM-dd`），年份 2000–2100 且不得早于提交当天 | 用印日期 |
| `contractAmount` | number | 否 | ≥0，最多 7 位整数、2 位小数（上限 `9999999.99`）；空白按 `0.00` | 涉及合同/文件金额（元） |
| `counterparty` | string | 否 | ≤128；空白保存为 `null` | 合同相对方/文件接收方 |
| `remark` | string | 否 | ≤500；空白保存为 `null` | 用印备注 |

返回 `Result<SealSubmitResult>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `idempotentReplay` | boolean | `true` 表示同一操作人相同 `Idempotency-Key` 重放，未重复写库/启动流程 |
| `application` | object | `SealApplicationDetail`（见 §4.23.3） |

**提交行为**

- 生成用印单号 `applyNo`（`SL-YYYYMMDD-<8位大写十六进制>`）作为流程 `businessKey`，同时生成归档编号 `archiveNo`（`ARC-SL-YYYYMMDD-<8位大写十六进制>`，即 `ARC-` + 单号）并预留，均受唯一键保护；`archivedAt` 提交时为空，审批通过时由 Task5.5 回调写入当前时间（驳回/撤回保持为空）。
- 金额阈值：`highAmount = contractAmount > oa.seal.high-amount-threshold`（默认 `50000.00`，严格大于；空合同金额按 `0.00` 为低额）；主表写入申请人/部门快照、`created_by`、`dept_id`，`status=RUNNING`。
- 审批人解析：部门负责人取 `sys_dept.leader_user_id`（启用且非申请人本人）；财务会签集合取启用角色 `FINANCE` 下全部启用用户剔除申请人后按用户 ID 升序取前 `max-countersign-users`（默认 20）人，不足 `min-countersign-users`（默认 2）人报错；大额时再解析启用角色 `GM` 下 ID 最小的启用用户（非申请人本人）。缺失或冲突返回 `400/40000`。
- 同一事务插入主表（并发同幂等键唯一键冲突 `409/40900 用印申请正在提交或幂等键冲突，请稍后重试`）→ 调用 `WorkflowService.startProcess(sealFlow, applyNo, sealForm, seal, variables, Idempotency-Key)` 启动流程 → 回写流程实例 ID；任一步失败整体回滚。流程变量含 `amount`、`highAmount`、`title`、`sealType`、`documentName`、`copies`、`deptApprover`、`financeApprovers`（字符串列表，`wf_process_variable` 以 `LIST` 类型保存）、`financeApproverCount`，`highAmount=true` 时增加 `gmApprover`。
- 流程模板 `processes/sealFlow.bpmn20.xml`：`start → deptApprove → financeCountersign（并行多实例，collection=${financeApprovers}，全部同意才完成）→ amountGateway（默认 flowNormalEnd）→ ${highAmount} 时 gmApprove → end`。流程定义不自动部署，缺失/挂起按流程服务错误返回（404/409）并整体回滚；流程意外立即结束返回 `409/40900 用印流程未产生审批任务，请检查流程定义配置`。
- 相同操作人同一 `Idempotency-Key` 重复提交返回首次详情并标记 `idempotentReplay=true`（不比较请求体差异）；失败请求不占用幂等键。

#### 4.23.2 分页查询用印申请

`GET /api/v1/seals/applications`，权限 `business:seal:list`，需要 Bearer 访问令牌；按当前用户数据权限范围过滤。

| 参数 | 位置 | 必填 | 校验 | 说明 |
|---|---|---|---|---|
| `page` | query | 否 | ≥1，默认 1 | 页码（越界 `400/40001`） |
| `size` | query | 否 | 1–100，默认 20 | 每页条数 |
| `status` | query | 否 | ≤16；不区分大小写 | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`，非法值 `400/40000` |
| `sealType` | query | 否 | ≤16；不区分大小写 | 六类印章类型之一，非法值 `400/40000` |
| `keyword` | query | 否 | trim 后 ≤64 | 单号/归档编号/申请人姓名/标题/文件名称模糊匹配 |

排序：`id` 倒序。返回 `PageResult<SealApplicationSummary>`：

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | number | 用印申请 ID |
| `applyNo` / `archiveNo` | string | 用印单号 / 归档编号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 申请人部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` | string | 用印标题/事由 |
| `sealType` | string | 印章类型 |
| `documentName` | string | 用印文件名称 |
| `copies` | number | 用印份数 |
| `contractAmount` | number | 涉及合同/文件金额（两位小数） |
| `status` | string | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `processInstanceId` | string | 流程实例 ID（可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |

#### 4.23.3 查询用印申请详情

`GET /api/v1/seals/applications/{id}`，权限 `business:seal:list`，需要 Bearer 访问令牌；路径参数 `id` 必须大于 0。返回数据权限范围内的 `SealApplicationDetail`；不存在或不可见统一 `404/40400 用印申请不存在: <id>`。

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` / `applyNo` / `archiveNo` | number / string | 主键 / 用印单号 / 归档编号 |
| `applicantId` / `applicantName` | number / string | 申请人用户 ID / 姓名快照 |
| `deptId` / `deptName` | number / string | 部门 ID / 名称快照（`deptName` 可为 `null`） |
| `title` / `sealType` | string | 标题 / 印章类型 |
| `documentName` / `copies` | string / number | 用印文件名称 / 份数 |
| `useDate` | date | 用印日期（`yyyy-MM-dd`） |
| `contractAmount` | number | 涉及合同/文件金额（两位小数） |
| `counterparty` / `remark` | string | 合同相对方 / 备注（均可为 `null`） |
| `status` | string | 审批状态 |
| `processDefinitionKey` / `processInstanceId` | string | 流程定义 key（默认 `sealFlow`）/ 流程实例 ID（可为 `null`） |
| `archivedAt` | ISO-8601 | 归档时间（提交为 `null`；审批通过时由 Task5.5 回调写入，驳回/撤回保持 `null`） |
| `createdBy` / `updatedBy` | number | 创建人 / 最后更新人（`updatedBy` 可为 `null`） |
| `createdAt` / `updatedAt` | ISO-8601 | 创建 / 更新时间 |

#### 4.23.4 用印错误口径

| 场景 | HTTP | code | 消息 |
|---|---|---|---|
| 请求体缺字段 / 空白必填 / 超长 / 份数或金额格式非法 / 分页非法 | 400 | 40001 | Bean Validation 参数校验明细 |
| 请求体 JSON 畸形或路径 ID 非数字 / 路径 ID ≤0 | 400 | 40000 | `请求体格式错误或无法解析` / `参数类型错误: id` / `用印申请 ID 必须大于 0` |
| 用印类型非法 | 400 | 40000 | `用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER` |
| 用印日期早于今天 / 年份不在 2000–2100 | 400 | 40000 | `用印日期不能早于今天` / `用印日期年份必须在 2000~2100 之间` |
| 份数超过上限 / 合同金额为负或超过 `9999999.99` | 400 | 40000 | `用印份数必须在 1~100 之间` / 合同金额规范化校验消息 |
| 部门未配置有效负责人 / 申请人为部门负责人 / 财务会签人数不足 / 无有效总经理 / 申请人为总经理 | 400 | 40000 | `所属部门未配置有效负责人，无法发起用印流程` / `申请人不能同时作为部门审批人，请联系管理员配置部门负责人` / `未找到足够的财务会签审批人（角色 FINANCE，至少需要 2 名有效用户且不含申请人）` / `未找到有效的总经理审批人（角色 GM），大额用印申请无法发起流程` / `申请人不能同时作为总经理审批人` |
| 幂等键格式非法 | 400 | 40000 | `幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线` |
| 当前用户不存在/停用/部门不可用 | 401 | 40100 | `当前用户不存在、已停用或所属部门不可用` |
| 未认证 / 当前用户失效 | 401 | 40100 | `未登录或登录已过期` 等 |
| 无按钮权限 | 403 | 40300 | `无权访问该资源` |
| 用印申请不存在或不在数据权限范围 | 404 | 40400 | `用印申请不存在: <id>` |
| 重复提交幂等键冲突 / 流程未产生审批任务 | 409 | 40900 | `用印申请正在提交或幂等键冲突，请稍后重试` / `用印流程未产生审批任务，请检查流程定义配置` |

### 4.24 审批终态回调（Task5.5，无新增接口）

Task5.5 不新增 HTTP 接口与请求/响应字段，OpenAPI 保持 `v0.13.0`；回调由 `WorkflowService` 在流程进入终态时同步发布领域事件 `WorkflowProcessEndedEvent`，`WorkflowBusinessCallbackListener` 以 `@Transactional(propagation = MANDATORY)` 同事务分发到四个业务处理器：

| 流程终态 | 触发接口 | 请假 `biz_leave_apply` | 报销 `biz_expense_apply` | 采购 `biz_purchase_apply` | 用印 `biz_seal_apply` |
|---|---|---|---|---|---|
| `COMPLETED`（全部通过） | `POST /api/v1/workflow/tasks/{taskId}/approve` 后实例结束 | `APPROVED`；年假 `frozen_days → used_days` | `APPROVED`（`paymentStatus` 保持 `UNPAID`） | `APPROVED` 且写入 `archivedAt` | `APPROVED` 且写入 `archivedAt` |
| `REJECTED`（驳回终止） | `POST /api/v1/workflow/tasks/{taskId}/reject` 不传 `targetNode` | `REJECTED`；年假释放 `frozen_days` | `REJECTED` | `REJECTED`，`archivedAt` 为空 | `REJECTED`，`archivedAt` 为空 |
| `WITHDRAWN`（发起人撤回） | `POST /api/v1/workflow/instances/{processInstanceId}/withdraw` | `WITHDRAWN`；年假释放 `frozen_days` | `WITHDRAWN` | `WITHDRAWN`，`archivedAt` 为空 | `WITHDRAWN`，`archivedAt` 为空 |

- 审批通过/驳回后仍有后续任务、驳回至中间节点等**非终态**不发布事件，业务单据保持 `RUNNING`。
- 回调与工作流命令同事务：任一处理器抛出 `BusinessException`（例如年假余额异常 `409/40900 年假余额状态异常，无法结算审批通过的冻结天数` 或 `…无法释放驳回或撤回的冻结天数`）会回滚 Flowable 任务完成/历史、流程绑定、审批记录与业务状态/余额整笔更新；失败请求不占用 `Idempotency-Key`，修正后可用同一键重试。
- 处理器按 `businessType`/`formKey`/`processDefinitionKey` 任一匹配（忽略大小写），无匹配处理器或单据不存在/已非 `RUNNING` 时静默幂等忽略。
- 事件字段、处理器矩阵、幂等策略与测试口径详见 `docs/CALLBACK.md`。

### 4.25 实时通知 SSE（Task6.5）

`GET /api/v1/notifications/stream`，需要 Bearer 访问令牌（任意启用用户均可订阅，不需要额外按钮权限）；响应 `Content-Type: text/event-stream`，并设置 `Cache-Control: no-cache` 与 `X-Accel-Buffering: no`。服务端允许 Servlet `ASYNC` 异步分派，连接由 Spring MVC `SseEmitter` 维持（默认 30 分钟超时）。

**请求头**

| 请求头 | 必须 | 说明 |
|---|---|---|
| `Authorization` | 是 | `Bearer <accessToken>`；未认证或令牌失效返回统一 `401/40100` JSON |
| `Accept` | 建议 | `text/event-stream` |
| `Last-Event-ID` | 否 | 上次收到的通知事件 ID（格式 `ntf-<seq>`）；服务端从该用户在内存回放缓冲中补发序号更大的未过期通知 |

**SSE 事件类型**

| `event` | 事件 `id` | `data`（JSON） | 说明 |
|---|---|---|---|
| `connected` | 无 | `{connectionId,userId,heartbeatIntervalSeconds,serverTime,replayBufferSize}` | 连接建立后立即发送；`serverTime` 为 ISO-8601 字符串 |
| `notification` | `ntf-<seq>` | 实时通知对象（字段见下表） | 工作流通知；同一用户按全局递增序号标识 |
| `heartbeat` | 无 | `{time}` | 默认每 20 秒广播一次，供客户端心跳看门狗检测假死连接 |

**`notification` 载荷字段**

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | string | 事件 ID，如 `ntf-12` |
| `type` | string | 通知类型枚举（见下表） |
| `title` / `description` | string | 中文标题与描述（含流程名、当前任务、业务单号与操作人显示名） |
| `tone` | string | `info`/`success`/`warning`/`danger` |
| `occurredAt` | string | ISO-8601 发生时间（UTC） |
| `processInstanceId` / `processDefinitionKey` / `businessKey` | string/null | 关联流程实例、流程定义 key、业务单号 |
| `taskId` / `taskName` | string/null | 关联审批任务及节点名称（非任务类通知可为 `null`） |
| `actionLabel` / `actionUrl` | string/null | 通知动作文案与目标前端路由（当前统一为「前往审批中心 / 查看审批中心」与 `/approvals`） |

**工作流通知类型**

| `type` | 触发动作 | 接收人 | 标题 | `tone` |
|---|---|---|---|---|
| `TASK_CREATED` | 启动流程或审批推进产生新任务 | 新任务办理人 | `新待办 · <流程名>` | `info` |
| `TASK_RETURNED` | 驳回到指定节点后产生新任务 | 退回节点任务办理人 | `驳回重办 · <流程名>` | `warning` |
| `TASK_TRANSFERRED` | 转办成功 | 转办目标用户 | `任务转办 · <流程名>` | `info` |
| `TASK_ADDED_SIGN` | 加签成功 | 被加签参与人 | `加签待办 · <流程名>` | `info` |
| `TASK_DELEGATED` | 委派成功 | 被委派人 | `任务委派 · <流程名>` | `info` |
| `TASK_DELEGATION_RETURNED` | 被委派人处理完成退回原办理人 | 原办理人 | `委派已处理 · <流程名>` | `warning` |
| `TASK_URGED` | 催办成功 | 当前办理人及待同意加签参与人（去重并排除操作人） | `催办提醒 · <流程名>` | `warning` |
| `PROCESS_CC` | 抄送流程 | 本次新增的抄送接收人 | `流程抄送 · <流程名>` | `info` |
| `PROCESS_COMPLETED` | 流程全部审批通过 | 流程发起人（排除操作人） | `审批通过 · <流程名>` | `success` |
| `PROCESS_REJECTED` | 驳回终止流程 | 流程发起人（排除操作人） | `申请被驳回 · <流程名>` | `warning` |
| `PROCESS_WITHDRAWN` | 发起人撤回流程 | 流程发起人（排除操作人） | `申请已撤回 · <流程名>` | `info` |

**缓冲、限额与配置**

- 通知事件在工作流命令事务提交后发布（`afterCommit`），发布失败仅记录日志，不影响已提交业务；幂等重放不重复发通知。
- 每个用户保留有界回放缓冲：默认最多 50 条、有效期 2 分钟；无在线连接时仍写入缓冲，短时间断线重连可携带 `Last-Event-ID` 补发遗漏通知。
- 每个用户最多 5 条并发 SSE 连接，超出时淘汰最旧连接；心跳周期默认 20 秒，发送失败清理死连接。
- 配置前缀 `oa.notification`：`sse-timeout`（默认 `30m`）、`heartbeat-interval`（`20s`）、`replay-ttl`（`2m`）、`max-connections-per-user`（`5`）、`replay-buffer-size`（`50`）。
- 当前为单实例 JVM 内存通知中心，不持久化、不落库；多实例部署可替换为 Redis Pub/Sub。公告正文与已读回执由 Task7.1 的 `cms_notice`/`cms_notice_read` 持久化（见 §4.26），持久化站内消息中心（`msg_message`）留后续任务。
- 错误：未登录/令牌无效/账号停用返回 `401/40100` JSON；JWT `sub` 非正整数同样按未认证处理。

完整设计、前端断线重连与 Dynamic Island 交互说明见 `docs/NOTIFICATIONS.md`。

### 4.26 公告通知与已读/未读统计（Task7.1）

公告接口统一挂载在 `/api/v1/announcements`，全部需要 Bearer 访问令牌；OpenAPI 升至 `v0.15.0`。权限标识（7 个按钮权限，菜单与权限种子仍留 Task10.2）：

| 权限标识 | 用途 |
|---|---|
| `collaboration:announcement:list` | 阅读列表、概览、已发布详情、标记已读、一键全部已读 |
| `collaboration:announcement:manage` | 管理端公告列表、草稿/已下架详情 |
| `collaboration:announcement:create` | 新建公告草稿 |
| `collaboration:announcement:update` | 编辑公告草稿 |
| `collaboration:announcement:publish` | 发布公告、下架公告 |
| `collaboration:announcement:delete` | 删除公告草稿 |
| `collaboration:announcement:stats` | 已读/未读统计与接收人明细 |

**接口一览**

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/announcements` | `list` | 分页查询已发布公告；`page`（默认 1，≥1）、`size`（默认 10，1–100）、`category`（≤16）、`priority`（≤16）、`readStatus`（`ALL`/`READ`/`UNREAD`，缺省或 `ALL` 不过滤）、`keyword`（≤64，匹配编号/标题/摘要/正文）；置顶优先、`published_at DESC, id DESC`；每条含当前用户 `read/readAt` | 否 |
| `GET /api/v1/announcements/overview` | `list` | 当前用户概览：`publishedCount`、`readCount`、`unreadCount`、`urgentUnreadCount` | 否 |
| `GET /api/v1/announcements/{id}` | `list` 或 `manage` | 公告详情（含正文与 `read/readAt`）；`PUBLISHED` 对登录读者可见，`DRAFT`/`WITHDRAWN` 仅 `manage` 可见，否则返回 `404/40400` | 否 |
| `POST /api/v1/announcements/{id}/read` | `list` | 标记单条已读；仅 `PUBLISHED` 可标记（否则 `409/40900`）；幂等：已读返回首次 `readAt` 且 `alreadyRead=true`，新标记返回 `alreadyRead=false` | 否 |
| `POST /api/v1/announcements/read-all` | `list` | 为当前用户补齐全部已发布公告的已读回执；返回 `{markedCount, unreadCount: 0}` | 否 |
| `POST /api/v1/announcements` | `create` | 新建 `DRAFT` 公告；请求体 `{title, category, priority, pinned, summary, content}`；生成 `noticeNo=AN-yyyyMMdd-8位大写十六进制` | 是（公告管理 / 新建公告草稿 / CREATE） |
| `PUT /api/v1/announcements/{id}` | `update` | 编辑公告；仅 `DRAFT` 可编辑，非草稿返回 `409/40900`，不存在/已删除返回 `404/40400` | 是（公告管理 / 编辑公告草稿 / UPDATE） |
| `POST /api/v1/announcements/{id}/publish` | `publish` | 发布草稿；仅 `DRAFT` 可发布；写入 `publishedAt` 并为发布人自动写已读回执；事务提交后发送 SSE 公告提醒 | 是（公告管理 / 发布公告 / UPDATE） |
| `POST /api/v1/announcements/{id}/withdraw` | `publish` | 下架公告；仅 `PUBLISHED` 可下架；请求体可选 `{reason}`（≤200），空请求体或空串等价于无原因 | 是（公告管理 / 下架公告 / UPDATE） |
| `DELETE /api/v1/announcements/{id}` | `delete` | 逻辑删除草稿；仅 `DRAFT` 可删除，已发布/已下架返回 `409/40900` | 是（公告管理 / 删除公告草稿 / DELETE） |
| `GET /api/v1/announcements/manage` | `manage` | 管理端分页查询全部未删除公告；`page`/`size` 同阅读端，过滤 `status`（`DRAFT`/`PUBLISHED`/`WITHDRAWN`）、`category`、`priority`、`keyword`（编号/标题/摘要/发布人）；每条返回接收人总数/已读/未读/已读率 | 否 |
| `GET /api/v1/announcements/{id}/stats` | `stats` | 已读/未读统计；草稿 `409/40900`，已发布/已下架可查 | 否 |
| `GET /api/v1/announcements/{id}/readers` | `stats` | 接收人明细分页；`page`（默认 1）、`size`（默认 20，1–100）、`readStatus`（`ALL`/`READ`/`UNREAD`）、`keyword`（≤64，匹配用户名/姓名/部门名）；未读优先、已读时间倒序 | 否 |

**新建/编辑请求字段（`SaveAnnouncementRequest`）**

| 字段 | 类型 | 约束 |
|---|---|---|
| `title` | string | 必填，trim 后 1–150 字符 |
| `category` | string | 必填，`NOTICE` 通知 / `POLICY` 制度 / `ACTIVITY` 活动 / `SYSTEM` 系统 |
| `priority` | string | 可选，缺省 `NORMAL`；`NORMAL` 普通 / `IMPORTANT` 重要 / `URGENT` 紧急 |
| `pinned` | boolean | 可选，缺省 `false` |
| `summary` | string | 可选，≤255 字符；为空时存 `null`，列表展示时由正文截取 120 字兜底 |
| `content` | string | 必填，trim 后 1–20000 字符，纯文本 |

**状态与关键口径**

- 状态机：`DRAFT`（草稿）→ `PUBLISHED`（已发布）→ `WITHDRAWN`（已下架）；仅草稿可编辑/发布/删除，仅已发布可下架，均通过带状态条件的原子 SQL 更新，并发变更返回 `409/40900`。
- 接收人范围：当前启用且未删除的 `sys_user`；已读率 `readRate = round(readCount / totalRecipients × 100, 2)`（`BigDecimal`，两位小数，0–100；总人数为 0 时为 `0.00`）。接收人明细仅列当前启用用户，`read` 表示是否存在 `cms_notice_read` 记录。
- 已读记录以 `(notice_id, user_id)` 唯一，重复标记/并发标记幂等；数据库 `DATETIME` 为秒精度，服务层统一使用 `LocalDateTime.now().withNano(0)`，接口序列化为 UTC `Instant`（如 `2026-12-25T04:17:38Z`），确保首次标记返回值与后续查询一致。
- 发布公告触发 `ANNOUNCEMENT_PUBLISHED` SSE 通知（复用 §4.25 的 `GET /api/v1/notifications/stream`）：接收人为全部启用用户去重并排除发布操作人；`title=新公告 · <标题摘要>`（标题压缩空白并截断 32 个 Unicode 码点），`description=<发布人> 发布了公告：<摘要或正文预览 100 码点>`，`tone` 按优先级映射 `NORMAL→info`、`IMPORTANT→warning`、`URGENT→danger`，`businessKey=noticeNo`，`actionLabel=查看公告`，`actionUrl=/announcements`；事件在公告发布事务提交后 `afterCommit` 发布，投递异常仅记日志不影响已提交发布。
- 公共错误：未认证 `401/40100`；缺少对应权限 `403/40300` 且不写操作日志；路径 `id` 非正整数 `400/40001`；分页/筛选参数越界或超长 `400/40001`；公告不存在或已逻辑删除 `404/40400`。
- 数据表：Flyway **V9** `V9__init_announcement.sql`，新增 `cms_notice`（公告主表，含唯一键 `uk_cms_notice_no`、阅读排序索引、状态/分类/优先级/置顶/删除/长度/发布时间 CHECK 约束）与 `cms_notice_read`（已读回执表，`uk_cms_notice_read_notice_user`、`user_id` 索引、`ON DELETE CASCADE` 外键）。不创建持久化消息中心 `msg_message`。

完整设计、前端页面与验证口径见 `docs/ANNOUNCEMENTS.md`。


### 4.27 会议室与会议预约（Task7.2）

会议室与预约接口分别挂载在 `/api/v1/meeting-rooms`、`/api/v1/meeting-bookings`，全部需要 Bearer 访问令牌；OpenAPI 升至 `v0.16.0`。6 个按钮权限（菜单与权限种子仍留 Task10.2）：

| 权限标识 | 用途 |
|---|---|
| `collaboration:meeting:room:list` | 启用会议室列表、会议室详情、指定日期占用时段 |
| `collaboration:meeting:room:manage` | 管理端全部会议室列表、新建/编辑/启停会议室；亦可用于详情与占用时段 |
| `collaboration:meeting:booking:list` | 预约分页查询（默认仅本人）与预约详情（本人或管理权限） |
| `collaboration:meeting:booking:manage` | `scope=ALL` 查询全部预约、查看/取消他人预约 |
| `collaboration:meeting:booking:create` | 创建会议室预约 |
| `collaboration:meeting:booking:cancel` | 取消预约（本人；取消他人需另具 `booking:manage`） |

**接口一览**

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/meeting-rooms` | `room:list` 或 `room:manage` | 查询 `ENABLED` 会议室；`keyword`（≤64，匹配名称/位置/设备）；按 `sortOrder ASC, id ASC` | 否 |
| `GET /api/v1/meeting-rooms/manage` | `room:manage` | 查询全部会议室（含 `DISABLED`）；过滤与排序同上 | 否 |
| `GET /api/v1/meeting-rooms/{id}` | `room:list` 或 `room:manage` | 会议室详情；不存在 `404/40400` | 否 |
| `GET /api/v1/meeting-rooms/{id}/availability` | `room:list` 或 `room:manage` | 指定自然日占用时段；`date=yyyy-MM-dd` 必填；仅返回 `BOOKED` 且满足 `start_time < 次日00:00 AND end_time > 当日00:00` 的预约，按 `startTime ASC, id ASC`；返回会议室快照与 `bookings[]` | 否 |
| `POST /api/v1/meeting-rooms` | `room:manage` | 新建会议室；`status` 缺省 `ENABLED`、`sortOrder` 缺省 0；名称重复 `409/40900`「会议室名称已存在」 | 是（会议室管理 / 新建会议室 / CREATE） |
| `PUT /api/v1/meeting-rooms/{id}` | `room:manage` | 更新会议室资料、排序值与启停状态（快捷启用/停用复用）；`status` 为空保持原状态、`sortOrder` 为空保持原值；名称与其他会议室重复 `409/40900` | 是（会议室管理 / 更新会议室 / UPDATE） |
| `GET /api/v1/meeting-bookings` | `booking:list` | 分页查询；`page` 默认 1（≥1）、`size` 默认 10（1–100）、`scope` 缺省 `MINE`（仅本人）或 `ALL`（需 `booking:manage`，否则 `403/40300`）、`roomId`（正整数）、`status=ALL/BOOKED/CANCELLED`、`keyword`（≤64，匹配编号/主题/说明/预约人/会议室）、`date`（匹配预约开始时间所在自然日）；按 `startTime DESC, id DESC` | 否 |
| `GET /api/v1/meeting-bookings/{id}` | `booking:list` | 预约详情；仅预约人本人或 `booking:manage` 可查看，否则 `403/40300`；不存在 `404/40400` | 否 |
| `POST /api/v1/meeting-bookings` | `booking:create` | 创建预约；请求体 `{roomId, title, purpose, attendeeCount, startTime, endTime}`；成功返回预约视图 | 是（会议室预约 / 创建会议室预约 / CREATE） |
| `POST /api/v1/meeting-bookings/{id}/cancel` | `booking:cancel` | 取消预约；请求体可选 `{reason}`（≤200）；仅预约人本人或 `booking:manage`；已取消再次调用幂等返回当前预约；取消释放时段 | 是（会议室预约 / 取消会议室预约 / UPDATE） |

**新建/编辑会议室请求字段（`SaveMeetingRoomRequest`）**

| 字段 | 类型 | 约束 |
|---|---|---|
| `name` | string | 必填，trim 后 1–64 字符；全局唯一 |
| `location` | string | 必填，trim 后 1–128 字符 |
| `capacity` | integer | 必填，1–500 |
| `equipment` | string | 可选，≤255 字符；空白存 `null` |
| `description` | string | 可选，≤500 字符；空白存 `null` |
| `status` | string | 可选，`ENABLED` 可用 / `DISABLED` 停用（忽略大小写）；新建缺省 `ENABLED`，更新缺省保持原状态 |
| `sortOrder` | integer | 可选，-9999–9999，越小越靠前；新建缺省 0，更新缺省保持原值 |

**创建预约请求字段（`CreateMeetingBookingRequest`）**

| 字段 | 类型 | 约束 |
|---|---|---|
| `roomId` | integer | 必填，正整数；会议室不存在 `404/40400` |
| `title` | string | 必填，trim 后 1–100 字符 |
| `purpose` | string | 可选，≤500 字符；空白存 `null` |
| `attendeeCount` | integer | 可选，1–500 且不得超过会议室容量（超容量 `400/40000`，消息含容量） |
| `startTime` | string | 必填，ISO 本地时间 `yyyy-MM-ddTHH:mm:ss`；必须晚于当前服务器时间 |
| `endTime` | string | 必填，ISO 本地时间；必须晚于 `startTime`；单次预约时长不超过 12 小时 |

**冲突、状态与并发口径**

- **时间冲突**：同一会议室、仅 `BOOKED` 预约按半开区间 `[start_time, end_time)` 判断；`existing.start_time < newEnd AND existing.end_time > newStart` 即冲突，返回 `409/40900`，消息形如 `该时间段与已有预约冲突（09:00-10:00），请选择其他时间`；相邻端点（前一场结束=后一场开始）允许；`CANCELLED` 不占用时段。
- **并发防超订**：创建事务先 `SELECT ... FROM meeting_room WHERE id=? FOR UPDATE`，再执行同样带 `FOR UPDATE` 的冲突查询，将同一会议室并发创建串行化（MySQL REPEATABLE READ 下普通快照读存在双成功风险）；`MeetingBookingMapper.xml#selectConflictingBooking` 的 `FOR UPDATE` 不可删除。
- **状态与停用**：`meeting_room.status` 为 `ENABLED/DISABLED`，不物理删除；停用会议室不可新预约（`409/40900`「会议室已停用，暂不可预约」），已有预约仍可查询与取消；停用不修改已有预约。预约状态 `BOOKED → CANCELLED`，取消使用 `WHERE id=? AND status='BOOKED'` 条件更新，并发取消按幂等返回最新已取消记录；`reason` trim 后空串存 `null`。
- **编号与时间**：`bookingNo=MB-yyyyMMdd-8位大写十六进制`（唯一键兜底，极低概率冲突返回 `409/40900`「预约号生成冲突，请重试」）；`organizerName` 为创建时 `COALESCE(NULLIF(real_name,''), username)` 快照；服务端统一秒精度 `LocalDateTime.now().withNano(0)`；列表/详情的时间均按服务端本地时区（Asia/Shanghai）序列化为无偏移 ISO 本地时间。
- **响应结构**：`MeetingRoomView` 字段 `id,name,location,capacity,equipment,description,status,sortOrder,createdAt,updatedAt`；`MeetingRoomAvailability` 字段 `roomId,roomName,location,capacity,equipment,roomStatus,date,bookings[{id,bookingNo,title,organizerName,startTime,endTime}]`；`MeetingBookingView` 字段 `id,bookingNo,roomId,roomName,roomLocation,roomCapacity,title,purpose,attendeeCount,organizerId,organizerName,startTime,endTime,status,cancelledAt,cancelledBy,cancelReason,createdAt,updatedAt`。
- **公共错误**：未认证 `401/40100`；缺少对应权限 `403/40300` 且不写操作日志；路径 `id` 非正整数、分页/筛选参数越界或超长 `400/40001`；资源不存在 `404/40400`；名称/预约号/时段/停用冲突 `409/40900`；请求字段业务校验失败 `400/40000`。
- **数据表**：Flyway **V10** `V10__init_meeting_booking.sql`，新增 `meeting_room`（唯一键 `uk_meeting_room_name`、索引 `idx_meeting_room_status`、容量/状态/长度 CHECK）与 `meeting_booking`（唯一键 `uk_meeting_booking_no`、`room_id` 外键、时间/标题/人数/状态/取消一致性 CHECK、三个查询索引）。

完整设计、前端交互与验证口径见 `docs/MEETING_ROOMS.md`。

### 4.28 考勤与年假统计（Task7.3）

全部接口挂载在 `/api/v1/attendance`，需要 Bearer 访问令牌；OpenAPI 升至 `v0.17.0`。4 个按钮权限（菜单与权限种子留 Task10.2）：

| 权限标识 | 用途 |
|---|---|
| `business:attendance:list` | 本人月度考勤、本人年度年假统计 |
| `business:attendance:clock` | 上班打卡、下班打卡 |
| `business:attendance:manage` | 考勤记录分页、补录/修正、员工选项、月度汇总 |
| `business:attendance:annual:stats` | 全员年假统计分页与汇总 |

**接口一览**

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/attendance/records/me` | `list` | 本人月度考勤；`month=yyyy-MM` 缺省当月；返回 `AttendanceMonthView{month,userId,userName,deptName,summary,records[],todayRecord}`，`records` 按 `attendanceDate ASC, id ASC`（每日最多一条） | 否 |
| `POST /api/v1/attendance/clock-in` | `clock` | 以服务器当前时间（秒精度）生成当天记录；迟到阈值 `work-start + late-grace-minutes`；状态 `LATE`/`NORMAL`；当天已有记录 `409/40900`「今日已打卡上班」 | 是（考勤管理 / 上班打卡 / CREATE） |
| `POST /api/v1/attendance/clock-out` | `clock` | 必须已完成当天上班打卡；计算早退分钟、工时与状态（优先级 `LATE > EARLY_LEAVE > NORMAL`）；未打卡/重复打卡 `409/40900` | 是（考勤管理 / 下班打卡 / UPDATE） |
| `GET /api/v1/attendance/records` | `manage` | 分页查询；`month` 缺省当月、`userId`/`deptId` 正整数、`status=ALL/合法状态`、`keyword`（≤64，匹配姓名/用户名/备注）、`page` 默认 1、`size` 默认 10（1–100）；按 `attendance_date DESC, user_id ASC, id DESC`；按数据权限过滤 | 否 |
| `POST /api/v1/attendance/records` | `manage` | 补录/修正考勤；按 `userId + attendanceDate` upsert；目标员工必须启用且位于操作人数据范围内（越权 `403/40300`） | 是（考勤管理 / 补录考勤记录 / UPDATE） |
| `GET /api/v1/attendance/employees` | `manage` | 数据范围内可选员工（启用用户且部门启用，最多 200 条，`keyword`≤64，按 `dept_id ASC, user_id ASC`）；返回 `{userId,username,realName,deptId,deptName}` | 否 |
| `GET /api/v1/attendance/stats/monthly` | `manage` | 月度汇总；`month` 缺省当月、`deptId` 可选；返回 `{month,requiredWorkdays,summary}` | 否 |
| `GET /api/v1/attendance/annual-leave/me` | `list` | 本人年度年假；`year` 缺省当年（2000–2100）；返回余额（未初始化展示默认额度并标 `initialized=false`）、状态计数、12 月使用分布与年假申请摘要 | 否 |
| `GET /api/v1/attendance/annual-leave/stats` | `annual:stats` | 全员年假统计；`year`/`deptId`/`keyword`（≤64）/`page`/`size`；返回 `{year,summary{employeeCount,initializedCount,totalDays,usedDays,frozenDays,availableDays,utilizationRate},total,page,size,records[]}` | 否 |

**补录/修正请求字段（`SaveAttendanceRecordRequest`）**

| 字段 | 类型 | 约束 |
|---|---|---|
| `userId` | integer | 必填，正整数；员工不存在/停用 `404/40400`；超出当前操作人数据范围 `403/40300` |
| `attendanceDate` | string | 必填，`yyyy-MM-dd`；年份 2000–2100，不能晚于今天 |
| `status` | string | 必填，`NORMAL/LATE/EARLY_LEAVE/ABSENT/LEAVE/BUSINESS_TRIP/FIELD/REST`（忽略大小写） |
| `checkInTime` | string | 可选，ISO 本地时间 `yyyy-MM-ddTHH:mm:ss`；必须落在考勤日期当天；`NORMAL/LATE/EARLY_LEAVE` 必填 |
| `checkOutTime` | string | 可选，ISO 本地时间；必须落在考勤日期当天且晚于 `checkInTime` |
| `remark` | string | 可选，≤200 字符；空白存 `null` |

**计算与统计口径**

- **打卡计算**：`lateMinutes = ceil(checkIn - (workStart + lateGrace))` 大于 0 才记迟到；`earlyLeaveMinutes = ceil((workEnd - earlyGrace) - checkOut)` 大于 0 才记早退；`workMinutes = floor(checkOut - checkIn)`，三者均上限 1440。配置项 `oa.attendance.{work-start,work-end,late-grace-minutes,early-leave-grace-minutes}` 默认 `09:00`/`18:00`/`0`/`0`，宽限范围 0–240。
- **管理员补录**：覆盖已有记录（ID 不变）且 `source=MANUAL`，`userName/deptId/deptName` 刷新为最新快照；`status` 取提交值，迟到/早退/工时按提交时间重新计算；`NORMAL/LATE/EARLY_LEAVE` 必须有上班时间。
- **月度汇总 `AttendanceSummary`**：`requiredWorkdays` 为当月周一至周五天数（当月截至今日、过去月整月、未来月 0）；`totalExpectedDays = employeeCount × requiredWorkdays`；`presentDays = NORMAL+LATE+EARLY_LEAVE+BUSINESS_TRIP+FIELD`；`missingDays = max(0, totalExpectedDays - 工作日非 REST 记录数)`；`attendanceRate = presentDays / totalExpectedDays × 100` 两位小数（分母 0 为 `0.00`）；`recordDays` 含 REST，`lateOccurrences`/`earlyLeaveOccurrences` 按分钟数 >0 统计，`workMinutes` 为工时合计。
- **年假口径**：余额读取 `leave_balance`（未初始化时默认额度取 `oa.leave.annual-default-days`，默认 5.0）；`availableDays = max(0, totalDays - usedDays - frozenDays)`；12 个月使用按年假申请**起始日期**月份归属：`APPROVED` 记 `totalDays`，`CLOSED` 记 `totalDays - cancelledDays`（负数截 0），其余状态不计；状态计数含 `APPROVED/RUNNING/REJECTED/WITHDRAWN/CLOSED`；全员统计 `utilizationRate = usedDays / totalDays × 100` 两位小数；员工按 `dept_id ASC, user_id ASC` 排序分页。
- **数据权限**：管理端记录分页、员工选项、月度汇总、全员年假统计及补录写入均按 `DataScopeService` 实时范围（`ALL/SELF/DEPT/DEPT_AND_CHILD/NONE`）过滤；`DEPT/DEPT_AND_CHILD` 无可见部门时返回空集（写入 `403/40300`），无权限 `NONE` 不泄露数据。
- **公共错误**：未认证 `401/40100`；缺少权限或补录越权 `403/40300` 且不写操作日志；Bean Validation 参数失败 `400/40001`；领域校验/月份格式/状态非法 `400/40000`；员工不存在或停用 `404/40400`；重复打卡/未先上班打卡/重复下班 `409/40900`。
- **数据表**：Flyway **V11** `V11__init_attendance_record.sql`，新增 `attendance_record`（唯一键 `uk_attendance_record_user_date`、日期状态/部门日期索引、状态/来源/日期/时间顺序/分钟上限 CHECK）。

完整设计、前端交互与验证口径见 `docs/ATTENDANCE.md`。

### 4.29 文件中心与考勤 Excel 导入导出（Task7.4）

文件中心接口挂载在 `/api/v1/files`，考勤 Excel 接口挂载在 `/api/v1/attendance/excel`，均需要 Bearer 访问令牌；OpenAPI 升至 `v0.18.0`。权限（菜单与权限种子留 Task10.2）：

| 权限标识 | 用途 |
|---|---|
| `collaboration:file:list` | 文件分页查询 |
| `collaboration:file:upload` | 文件上传 |
| `collaboration:file:download` | 文件下载 |
| `collaboration:file:delete` | 文件删除（本人文件） |
| `collaboration:file:manage` | 删除数据范围内他人文件的附加条件（不单独对应接口） |
| `business:attendance:manage` | 考勤导入模板、考勤 Excel 导入（预校验/正式）、考勤记录导出 |
| `business:attendance:annual:stats` | 全员年假统计导出 |

**文件中心接口一览**

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/files` | `file:list` | `page` 默认 1（≥1）、`size` 默认 10（1–100）、`keyword`（≤64，文件名/上传人/备注）、`category`（`GENERAL/CONTRACT/INVOICE/ATTENDANCE/OTHER` 或空）；按 `created_at DESC, id DESC`；按数据权限过滤；返回 `PageResult<FileView>`，`FileView{id,originalName,extension,contentType,sizeBytes,category,uploaderId,uploaderName,deptId,deptName,remark,createdAt}` 不含对象键 | 否 |
| `POST /api/v1/files` | `file:upload` | `multipart/form-data`：`file` 必填、`category` 可空默认 `GENERAL`、`remark` 可空 ≤200；文件非空且 ≤ `oa.file.max-size-mb`（默认 20 MB，硬上限 100 MB），扩展名必须在 `oa.file.allowed-extensions` 白名单；服务端生成对象键 `file-center/{yyyy}/{MM}/{uuid}.{ext}` 与 SHA-256；返回 `FileView` | 是（文件中心 / 上传文件 / CREATE） |
| `GET /api/v1/files/{id}/download` | `file:download` | 仅数据范围内可见文件可下载，否则 `404/40400`；响应为二进制流，`Content-Type` 为真实类型、带 `Content-Length` 与 `X-Content-Type-Options: nosniff`，**不返回 `Content-Disposition`**（浏览器 fetch 对携带该头的 PDF 响应会挂起），前端按 `originalName` 保存；对象缺失映射 `404/40400`「文件内容不存在」，存储异常 `500/50000`「文件存储服务暂不可用，请稍后重试」 | 否 |
| `DELETE /api/v1/files/{id}` | `file:delete`（他人文件另需 `file:manage`） | 仅上传人本人，或具备 `file:manage` 且数据范围可见，否则 `403/40300`「无权删除该文件」；不可见/不存在 `404/40400`；元数据软删 `deleted=1`，MinIO 对象删除尽力而为 | 是（文件中心 / 删除文件 / DELETE） |

**考勤 Excel 接口一览**

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/attendance/excel/template` | `attendance:manage` | 返回 `考勤导入模板.xlsx`（Sheet1 表头：员工ID、考勤日期、考勤状态、上班时间、下班时间、备注；Sheet2 填写说明） | 否 |
| `POST /api/v1/attendance/excel/import` | `attendance:manage` | `multipart` 字段 `file`，查询参数 `dryRun` 默认 `false`；`true` 仅逐行校验不写库，`false` 按用户+日期 upsert；仅 `.xlsx/.xls` 且 ≤10 MB，校验魔数与表头；单次最多 2000 数据行，文件内重复 `(userId, date)`、表头不符、空文件、超行数返回 `400/40000`；失败行不阻断正确行；返回 `AttendanceImportResult{dryRun,totalRows,successCount,failureCount,errorsTruncated,errors[{rowNumber,message}]}`，错误最多 200 条（`rowNumber` 为 Excel 实际行号，表头第 1 行） | 是（考勤管理 / 导入考勤Excel / IMPORT） |
| `GET /api/v1/attendance/excel/records/export` | `attendance:manage` | 筛选参数同考勤记录分页：`month`（`yyyy-MM`，缺省当前月）、`userId`、`deptId`、`status`、`keyword`（≤64）；按数据范围查询，最多 5000 行（超出 `400/40000`）；单 Sheet「考勤记录」；文件名 `考勤记录-yyyy-MM.xlsx` | 是（考勤管理 / 导出考勤记录 / EXPORT） |
| `GET /api/v1/attendance/excel/annual-leave/export` | `annual:stats` | 参数 `year`（2000–2100，缺省当年）、`deptId`、`keyword`（≤64）；按数据范围，最多 5000 行；Sheet1「年假统计」员工明细、Sheet2「汇总」指标/数值；文件名 `年假统计-{year}.xlsx` | 是（考勤管理 / 导出年假统计 / EXPORT） |

**业务口径摘要**

- **文件存储**：内容写 MinIO 桶 `oa.storage.minio.bucket`（默认 `oa-files`）；`MinioFileObjectStorage` 惰性创建客户端并确保桶存在；元数据写入失败时尽力删除已上传对象并返回 `500/50000`。
- **文件名与类型**：文件名清洗去除路径与控制字符，拒绝空/`.`/`..`/超过 200 字符；小写扩展名白名单决定服务端 MIME；`oa.file.max-size-mb` 允许 1–100；分类五类枚举忽略大小写；备注 trim 后空白存 `null`、≤200。
- **数据权限**：文件列表/下载/删除按 `DataScopeService` 实时范围（`ALL/SELF/DEPT/DEPT_AND_CHILD/NONE`）过滤；`SELF` 按 `uploader_id = 当前用户`，`DEPT/DEPT_AND_CHILD` 按 `dept_id IN (...)`，无可视范围返回空分页或 `404/40400` 不泄露存在性。
- **Excel 导入解析**：日期支持 `yyyy-MM-dd`/`yyyy/M/d`/`yyyy.M.d`/`yyyy年M月d日`/Excel 序列号；时间支持 `H:mm`/`HH:mm`/`H:mm:ss`/`HH:mm:ss`/Excel 序列号；状态支持代码或中文别名（正常/迟到/早退/旷工/请假/出差/外勤/休息）；每行复用 `AttendanceService.validateManualRecord`（dry-run）或 `saveManualRecord`（正式），因此数据范围、日期不晚于今天、上下班时间先后、状态必填时间、员工/部门启用校验与手工补录一致；单行失败（`BusinessException`）计入错误明细，不阻断后续行。
- **Excel 导出**：考勤记录按列表口径（`attendance_date DESC, user_id ASC, id DESC`），年假统计按现有全员年假统计口径与 `dept_id ASC, user_id ASC`；导出均服务端动态表头写出，不解析客户端样式/公式；上限 5000 行，超出 `400/40000`。
- **公共错误**：未认证 `401/40100`；缺少权限/删除越权 `403/40300` 且不写操作日志；Bean Validation `400/40001`；领域校验/非法扩展名/大小超限/非法分类/非法 Excel `400/40000`；不可见或不存在/对象缺失 `404/40400`；存储或元数据保存异常 `500/50000`。
- **数据表**：Flyway **V12** `V12__init_sys_file.sql`，新增 `sys_file`（唯一键 `uk_sys_file_object_key`、上传人/部门/分类/时间索引、大小/分类/软删/SHA-256 长度 CHECK）。

完整设计、前端交互与验证口径见 `docs/FILE_CENTER.md`。

### 4.30 数据看板指标（Task8.1）

数据看板指标接口挂载在 `/api/v1/dashboard`，需要 Bearer 访问令牌；OpenAPI 升至 `v0.19.0`。统一权限 `dashboard:metrics:view`（新增按钮权限，菜单/权限种子留 Task10.2），全部为只读接口，不写操作日志。完整设计、口径与限制见 `docs/DASHBOARD.md`。

| 方法与路径 | 权限 | 说明 | 操作日志 |
|---|---|---|---|
| `GET /api/v1/dashboard/approval-metrics` | `dashboard:metrics:view` | 查询参数 `from`、`to`（`yyyy-MM-dd`，按流程启动 `started_at` 自然日闭区间，缺省不限）、`deptId`（可选正数，在数据范围内二次筛选）；按数据范围过滤 `wf_business_binding`（SELF 按 `initiator_id`，DEPT/DEPT_AND_CHILD 按 `initiator_dept_id IN (...)`）；返回 `ApprovalMetricsView{from,to,deptId,summary,byProcess}`；`summary` 含 `totalInstances/runningInstances/approvedInstances/rejectedInstances/withdrawnInstances/decidedInstances/approvalPassRate/avgApprovalDurationSeconds/avgApprovalDurationHours`；`byProcess` 按 `process_definition_key` 分组（实例总数倒序、key 升序），字段口径同 summary；通过率 = `COMPLETED/(COMPLETED+REJECTED)×100%`（2 位小数，分母 0 为 `0.00`，排除 RUNNING/WITHDRAWN）；平均审批耗时仅统计已决实例（COMPLETED+REJECTED），按 `TIMESTAMPDIFF(SECOND, started_at, finished_at)` 求和均值，`avgApprovalDurationSeconds` 四舍五入整数秒、`avgApprovalDurationHours` 2 位小数（分母 0 为 0/`0.00`） | 否 |
| `GET /api/v1/dashboard/expense-ranking` | `dashboard:metrics:view` | 查询参数 `from`、`to`（`yyyy-MM-dd`，按报销申请 `created_at` 自然日闭区间，缺省不限）、`deptId`（可选正数）、`limit`（默认 10，1–50）；按数据范围过滤未删除 `biz_expense_apply`（SELF 按 `applicant_id`，DEPT/DEPT_AND_CHILD 按 `dept_id IN (...)`）；按 `total_amount DESC, approved_amount DESC, dept_id ASC` 聚合部门排行；返回 `ExpenseRankingView{from,to,deptId,limit,totalDepartments,grandTotalAmount,grandApprovedAmount,records}`，`records` 为前 `limit` 条 `ExpenseDeptRankItem{rank,deptId,deptName,applyCount,approvedCount,runningCount,rejectedCount,withdrawnCount,totalAmount,approvedAmount}`；`totalDepartments/grandTotalAmount/grandApprovedAmount` 为未截断的部门总数、申请总金额与已通过（APPROVED）金额；部门名优先申请快照、回退 `sys_dept` 或 `部门#ID`；金额 2 位小数 | 否 |
| `GET /api/v1/dashboard/attendance-monthly` | `dashboard:metrics:view` | 查询参数 `month`（`yyyy-MM`，缺省当前月，年份 2000–2100，严格校验）、`deptId`（可选正数）；按数据范围过滤 `attendance_record`（SELF 按 `r.user_id`，DEPT/DEPT_AND_CHILD 按 `r.dept_id IN (...)`）；`summary` 复用考勤月度汇总口径（`AttendanceSummary`，与 §4.28 完全一致）；`statusDistribution` 固定 8 项 `{status,label,count}`，顺序 NORMAL 正常 / LATE 迟到 / EARLY_LEAVE 早退 / ABSENT 缺勤 / LEAVE 请假 / BUSINESS_TRIP 出差 / FIELD 外勤 / REST 休息；`daily` 按日期升序覆盖当月每一天 `{date,recordDays,normalDays,lateDays,earlyLeaveDays,absentDays,leaveDays,businessTripDays,fieldDays,restDays}`，无记录日期各计数为 0；返回 `AttendanceDashboardView{month,from,to,deptId,summary,statusDistribution,daily}` | 否 |

**业务口径与错误摘要**

- **数据范围**：三接口均按 `DataScopeService.currentScope()` 的 `ALL / SELF / DEPT / DEPT_AND_CHILD / NONE` 过滤；`NONE` 或无可见部门返回零值结构且不查询明细；`deptId` 与数据范围条件为 `AND` 关系。
- **日期/月份校验**：`from > to` → `400/40000`「开始日期不能晚于结束日期」；年份超出 2000–2100 → `400/40000`「日期超出允许范围」；`month` 非 `yyyy-MM` → `400/40000`「月份格式应为 yyyy-MM」、年份越界 → `400/40000`「月份超出允许范围」；`limit` 越界/`deptId` 非正 → `400/40001` 或 `400/40000`。
- **公共错误**：未认证 `401/40100`；缺少 `dashboard:metrics:view` `403/40300` 且不写操作日志。
- **数据表**：无新增表/列，**不新增 Flyway 迁移**（保持 V12），聚合来源为 `wf_business_binding`、`biz_expense_apply`、`attendance_record`。

完整设计、实现结构与验证口径见 `docs/DASHBOARD.md`。

**4.30.1 Task8.2 前端接入说明**

- 页面：`frontend/src/views/DashboardView.vue`（路由 `/dashboard`，菜单组件 `dashboard/index`），通过 `frontend/src/api/dashboard.ts` 调用 §4.30 三接口；无后端改动、无新增权限/菜单种子（留 Task10.2）、OpenAPI 保持 `v0.19.0`、Flyway 保持 V12。
- 调用方式：`GET /approval-metrics` 1 次（`from/to`）+ `GET /expense-ranking?limit=10` 1 次（`from/to`）+ `GET /attendance-monthly?month=yyyy-MM` 1 次；报销趋势另按筛选结束月向前 6 个月并行调用 `GET /expense-ranking?from=月初&to=月末&limit=1` 6 次，读取未截断 `grandTotalAmount/grandApprovedAmount` 在客户端组装双系列折线。
- 权限与错误：按钮权限 `dashboard:metrics:view`；无权限时不发任何看板请求并显示无权限态；任一请求返回 `403/40300` 时中止全部在途请求并切换无权限态；其他错误按区域展示原因与重试；400/401 遵循统一响应信封 `code/message`。
- 交互：日期筛选校验（`from <= to`、2000–2100）与预设（近 30 天/90 天/今年/全部）；手动刷新清空趋势缓存并重取 9 个请求；考勤月份独立切换（仅重载 `attendance-monthly`）；每区独立 loading/error/empty/骨架与 `AbortController`。
- 完整前端设计、视觉预算与 E2E 记录见 `docs/DASHBOARD.md` 第 9 节与 §7.26。

## 5. 鉴权与密码实现说明

- 密码校验：`BCryptPasswordEncoder`（`PasswordEncoder` Bean）；数据库 `sys_user.password` 只存 BCrypt 哈希。
- 认证转换：`JwtAuthenticationConverter` 以 `username` 作为 principal 名；权限集合由 `RbacQueryService.loadAuthorities` 实时查库生成（`ROLE_<roleCode>` + 权限标识），JWT 中的 `roles` 仅作展示/排障。
- 方法级鉴权：`SecurityConfig` 开启 `@EnableMethodSecurity`；接口使用 `@PreAuthorize("hasAuthority('模块:资源:动作')")` 精确匹配权限标识。
- 异常输出：`SecurityErrorHandler` 同时实现 `AuthenticationEntryPoint`（401）与 `AccessDeniedHandler`（403），使用 Spring Boot 注入的 `JsonMapper` 写 `Result`；控制器方法级 `AccessDeniedException` / `AuthenticationException` 由 `SecurityExceptionHandler` 输出统一 403/401 JSON。
- 已认证但权限不足返回 HTTP `403`、`code=40300`、`message=无权访问该资源`。
- 当 Redis 不可用时，需要访问刷新/黑名单校验的认证接口会失败（fail-closed），不会跳过黑名单校验。
- 前端集成、动态路由与 `v-permission` 约定详见 `docs/RBAC.md`。
- 数据权限（Task3.4）：本任务不新增 HTTP 接口；标注 `@DataPermission` 的 Mapper 查询/更新/删除语句由 MyBatis-Plus `DataPermissionInterceptor` 按当前认证用户实时追加 `created_by = ?`、`dept_id IN (...)` 或 `1 = 0` 条件，多角色按 `全公司 > 本部门及下级 > 本部门 > 本人` 合并；完整规则与使用方式见 `docs/DATA_PERMISSION.md`。
- 审计日志（Task3.5）：登录尝试写 `sys_login_log`；控制器方法标注 `@OperationLog` 时由 AOP 环绕切面写 `sys_oper_log`，成功/异常均记录且不影响业务，参数递归脱敏（敏感字段名替换 `***`）并截断；写入使用 `REQUIRES_NEW` 独立事务。日志查询仅需 `system:log:list` 权限，不做数据权限过滤；设计和限制见 `docs/AUDIT_LOG.md`。

## 6. 代码索引

| 位置 | 说明 |
|---|---|
| `oa-system/.../entity/SysUser.java`、`SysDept.java`、`SysRole.java`、`SysMenu.java` | RBAC 核心实体（普通 POJO，无 Lombok） |
| `oa-system/.../mapper/SysUserMapper.java`、`SysDeptMapper.java`、`SysRoleMapper.java`、`SysMenuMapper.java` | MyBatis-Plus Mapper；`SysRoleMapper.selectRoleCodesByUserId/selectDataScopesByUserId`、`SysDeptMapper.selectActiveSubtreeIds` 与 `SysMenuMapper.selectEnabledMenusByUserId/selectAllEnabledMenus/selectPermissionsByUserId` 联查启用角色/菜单/部门子树 |
| `oa-common/.../datascope/DataPermission.java`、`DataScopeType.java`、`DataScopeContext.java` | 数据权限注解、范围枚举与解析上下文 |
| `oa-boot/.../datascope/DataScopeService.java` | 当前认证用户数据权限实时解析与多角色合并 |
| `oa-boot/.../datascope/OaDataPermissionHandler.java` | MyBatis-Plus `MultiDataPermissionHandler` 实现，按注解与表名注入数据过滤条件 |
| `oa-boot/.../config/MybatisPlusConfig.java` | 注册 `DataPermissionInterceptor`（位于分页拦截器之前）与 `PaginationInnerInterceptor` |
| `oa-boot/.../config/JwtProperties.java` | `oa.security.jwt` 配置绑定与启动校验 |
| `oa-boot/.../config/SecurityConfig.java` | 无状态过滤链、白名单、JWT 解码校验（含 `ActiveUserValidator`）、实时权限转换、`PasswordEncoder` |
| `oa-boot/.../security/JwtTokenService.java` | Nimbus HS256 访问令牌签发 |
| `oa-boot/.../security/TokenStoreService.java` | 刷新令牌摘要存储/GETDEL 轮换/黑名单 |
| `oa-boot/.../security/AccessTokenValidator.java` | 访问令牌业务校验（类型、subject、黑名单） |
| `oa-boot/.../security/ActiveUserValidator.java` | 访问令牌用户状态实时校验（停用/删除立即 401） |
| `oa-boot/.../security/SecurityErrorHandler.java` | 过滤链 401/403 统一 JSON 输出 |
| `oa-boot/.../security/SecurityExceptionHandler.java` | 控制器方法级鉴权 401/403 统一 JSON 输出 |
| `oa-boot/.../service/AuthService.java` | 登录、刷新、登出业务逻辑与最后登录更新 |
| `oa-boot/.../service/RbacQueryService.java` | 实时角色/权限查询、菜单树组装、当前用户上下文 |
| `oa-boot/.../controller/AuthController.java` | `/api/v1/auth/login`、`/refresh`、`/logout`、`/me`、`/menus` |
| `oa-boot/.../controller/SystemMenuController.java` | `GET /api/v1/system/menus`（`system:menu:list`） |
| `oa-boot/.../controller/SystemLogController.java` | `GET /api/v1/system/login-logs`、`/oper-logs`（`system:log:list`） |
| `oa-boot/.../service/LogQueryService.java` | 登录日志/操作日志分页查询、日期范围校验与分页边界保护 |
| `oa-workflow/.../service/ProcessDefinitionService.java` | 流程定义部署（BPMN XML/事务回滚）、分页/版本查询、挂起/启用幂等状态机 |
| `oa-workflow/.../dto/ProcessDefinitionItem.java`、`ProcessDefinitionDeployResponse.java` | 流程定义视图与部署结果响应 DTO |
| `oa-boot/.../dto/workflow/DeployProcessRequest.java`、`controller/WorkflowDefinitionController.java` | `/api/v1/workflow/definitions/**` 接口、参数校验、按钮权限与操作日志注解 |
| `oa-workflow/.../service/WorkflowService.java`、`WorkflowConstants.java` | 统一工作流运行期服务：启动、同意、驳回、撤回、转办、加签、催办、委派、抄送；Redis 幂等/互斥封装调用、变量校验（Task5.4 起支持 `List<String>` 列表变量，最多 20 项、每项 ≤128 且不含逗号/换行）、Flowable 异常映射、评论/局部变量/身份链接写入；Task4.5 起启动与全部命令同事务调用 `WorkflowTrackingService` 写绑定/变量/审批记录；常量含 `COMMENT_CC_PREFIX="cc:"`、`MAX_CC_USERS=20`、`MAX_BUSINESS_TYPE_LENGTH=64`、`MAX_LIST_VARIABLE_ITEMS=20`、`MAX_LIST_ITEM_LENGTH=128`、动作/状态常量 |
| `oa-workflow/.../service/WorkflowTrackingService.java` | Task4.5 追踪落库服务：`recordStart`（绑定 + 变量快照 + `START` 记录）、`recordAction`（全部动作审批记录）、`updateProcessStatus`、`findLatestBindingByBusinessAndForm` / `findBinding`、`listVariables`（类型还原）、`listApprovalRecords`（按实例时间升序读取全部审批记录，Task4.6 新增）、`pageDoneRecords`（审批记录 SQL 分页）与时间换算 |
| `oa-workflow/.../entity/WorkflowBusinessBinding.java`、`WorkflowProcessVariable.java`、`BizApprovalRecord.java`、`mapper/WorkflowBusinessBindingMapper.java`、`WorkflowProcessVariableMapper.java`、`BizApprovalRecordMapper.java` | Task4.5 三张追踪表实体与 MyBatis-Plus Mapper |
| `oa-workflow/.../service/WorkflowDiagramService.java` | Task4.6 流程图与流转记录只读服务：读取 BPMN 主流程模型、历史活动实例与运行期任务/执行实例，构建 `WorkflowDiagram`（节点状态/访问次数/办理人/耗时与连线 `TAKEN/NOT_TAKEN`、条件表达式、默认分支）；`getTransitions` 读取审批记录并按模型解析节点/驳回目标名称；流程状态派生口径与查询服务一致 |
| `oa-workflow/.../service/WorkflowQueryService.java` | 工作流运行期只读查询：我的待办（`NativeTaskQuery` 原生 SQL + 加签/委派口径）、我的已办（Task4.5 起读取 `biz_approval_record` SQL 分页 + 历史流程补全）、我发起的（历史流程 + 活动任务）、抄送我的（`cc:` 评论去重）、业务绑定详情（`getBusinessBinding`）；统一流程状态派生 `resolveProcessStatus` 与请求内缓存 |
| `oa-workflow/.../dto/WorkflowCommandResult.java`、`BusinessBindingDetail.java` | 8 类 Flowable 运行期命令统一响应 DTO 与业务绑定详情 DTO |
| `oa-workflow/.../dto/WorkflowDiagram.java`、`DiagramNode.java`、`DiagramEdge.java`、`WorkflowTransitions.java`、`TransitionRecord.java` | Task4.6 流程图（摘要/节点/连线）与流转记录（摘要/时间线记录）响应 DTO |
| `oa-workflow/.../dto/TodoTaskItem.java`、`DoneTaskItem.java`、`StartedProcessItem.java`、`CcProcessItem.java`、`WorkflowCcResult.java` | 待办/已办/我发起/抄送我的分页记录 DTO 与抄送命令响应 DTO |
| `oa-workflow/.../spi/WorkflowOperatorProvider.java`、`WorkflowUserDirectory.java`、`WorkflowUserProfile.java`、`WorkflowCommandGuard.java` | 当前操作人、启用用户目录、命令互斥锁与幂等重放端口（`oa-workflow` 不依赖 Web/Security/Redis） |
| `oa-boot/.../workflow/SecurityContextWorkflowOperatorProvider.java`、`SystemWorkflowUserDirectory.java`、`RedisWorkflowCommandGuard.java` | 端口实现：从 JWT `sub` 解析用户 ID；基于 `sys_user`/`sys_role` 校验启用用户与画像；Redis 锁（`oa:wf:lock:*`，Lua 安全解锁）与幂等 Hash（`oa:wf:idem:*`） |
| `oa-boot/.../controller/WorkflowExecutionController.java`、`dto/workflow/StartProcessRequest.java`、`ApproveTaskRequest.java`、`RejectTaskRequest.java`、`WithdrawProcessRequest.java`、`TransferTaskRequest.java`、`DelegateTaskRequest.java`、`AddSignRequest.java`、`UrgeTaskRequest.java`、`SendCcRequest.java` | `/api/v1/workflow/instances/**` 与 `/api/v1/workflow/tasks/**` 9 个执行接口（含抄送）、请求校验、按钮权限、操作日志与可选 `Idempotency-Key` 请求头 |
| `oa-boot/.../controller/WorkflowQueryController.java` | `GET /api/v1/workflow/tasks/todo`、`/tasks/done`、`/instances/started`、`/instances/cc` 4 个分页查询接口、Task4.5 `GET /api/v1/workflow/business-bindings/{businessKey}` 与 Task4.6 `GET /api/v1/workflow/instances/{processInstanceId}/diagram`、`/transitions`；`@PreAuthorize` 按钮权限、参数 Bean Validation；只读不写操作日志 |
| `oa-boot/.../dto/workflow/StartProcessRequest.java` | 启动请求 DTO，Task4.5 新增可选 `businessType`（≤64） |
| `backend/oa-boot/src/main/resources/db/migration/V4__init_workflow_tracking.sql` | Flyway V4：`wf_business_binding`、`wf_process_variable`、`biz_approval_record` 三表、唯一键、索引与 CHECK 约束 |
| `oa-boot/src/test/java/com/oa/workflow/service/WorkflowServiceTest.java` | `WorkflowService` 单元测试（26 项：启动/变量/重载、同意普通/委派/加签、驳回终止/目标节点、撤回权限、转办、委派、加签、催办、抄送、幂等重放、锁冲突、乐观锁映射，Task4.5 起验证绑定/变量/审批记录写入与三参重载绑定解析） |
| `oa-boot/src/test/java/com/oa/workflow/service/WorkflowTrackingServiceTest.java` | `WorkflowTrackingService` 单元测试（6 项：绑定/变量/START 写入、结束命令、字段映射与截断、变量类型编解码、最新/历史绑定查询、非法变量值拒绝） |
| `oa-boot/src/test/java/com/oa/workflow/service/WorkflowDiagramServiceTest.java` | Task4.6 `WorkflowDiagramService` 单元测试（6 项：运行中节点/连线状态与活动任务；顺序流历史优先与撤回终止判定；经网关默认分支回退推导；流转时间线 START/节点名/驳回目标解析；模型不可用降级任务名；404/参数校验） |
| `oa-boot/src/test/java/com/oa/boot/it/WorkflowExecutionHttpIT.java` | 工作流执行真实 HTTP 集成测试（7 项：启动/同意/完成/幂等/重启；驳回终止与退回节点；撤回；转办/委派；加签共同同意/参与人驳回；催办冷却；权限/校验/审计/OpenAPI `v0.13.0`，含 Flowable 表与三张追踪表零残留校验） |
| `oa-boot/src/test/java/com/oa/boot/it/WorkflowQueryHttpIT.java` | 工作流查询与抄送真实 HTTP 集成测试（5 项：待办口径含加签/委派与过滤分页；已办含加签同意/委派退回/驳回；我发起的含 `finished` 与状态派生；抄送写入/抄送我的/自然与请求幂等/已结束拒绝；权限、参数校验、只读不写操作日志与 OpenAPI `v0.13.0`） |
| `oa-boot/src/test/java/com/oa/boot/it/WorkflowTrackingHttpIT.java` | Task4.5 追踪落库真实 HTTP 集成测试（4 项：启动绑定/变量快照/START 记录与 `businessType` 回退/超长；全动作审批记录、默认文案、绑定状态流转、幂等与失败不重复写；已办由 `biz_approval_record` 分页并排除非审批动作；多次发起绑定历史、404/400/401/403、只读不写日志与 OpenAPI `v0.13.0`） |
| `oa-boot/src/test/java/com/oa/boot/it/WorkflowDiagramHttpIT.java` | Task4.6 流程图与流转记录真实 HTTP 集成测试（3 项：运行中→条件分支→完成全流程节点/连线状态与时间线；默认分支、驳回回退、撤回与驳回终止；权限 401/403、404/400、旧流程空时间线、只读不写日志与 OpenAPI `v0.13.0`） |
| `oa-boot/src/test/java/com/oa/workflow/service/ProcessDefinitionServiceTest.java` | 流程定义服务单元测试（20 项：校验、分页过滤、部署映射/回滚兜底、版本、启停幂等/冲突） |
| `oa-boot/src/test/java/com/oa/boot/it/WorkflowDefinitionHttpIT.java` | 流程定义真实 HTTP 集成测试（7 项：版本/分页、启停与实例、非法/XXE/空定义拒绝、404/校验、权限、审计、OpenAPI） |
| `oa-common/.../log/OperationLog.java`、`OperationType.java` | 操作日志注解与操作类型枚举 |
| `oa-common/.../api/PageResult.java` | 通用分页返回体（`total/page/size/records`） |
| `oa-system/.../entity/SysLoginLog.java`、`SysOperLog.java`、`mapper/SysLoginLogMapper.java`、`SysOperLogMapper.java` | 审计日志实体与 Mapper |
| `oa-boot/.../audit/LoginLogService.java`、`OperLogService.java`、`AuditLogWriter.java` | 登录/操作日志记录、字段归一化、`REQUIRES_NEW` 独立事务与失败隔离 |
| `oa-boot/.../audit/OperationLogAspect.java`、`OperationLogSanitizer.java`、`AuditValues.java`、`ClientRequestInfo.java` | 操作日志 AOP 切面、递归脱敏/截断、字段截断与请求信息解析 |
| `oa-boot/src/main/resources/db/migration/V3__init_audit_log.sql` | Flyway V3：`sys_login_log`、`sys_oper_log` |
| `oa-boot/.../dto/auth/*.java`、`dto/menu/MenuNode.java`、`dto/log/LoginLogItem.java`、`OperLogItem.java` | 登录/刷新/登出/当前用户上下文、菜单节点与日志响应 DTO |
| `oa-boot/src/test/java/com/oa/boot/security/*.java` | JWT、黑名单校验、用户状态校验、Redis 令牌存储单元测试 |
| `oa-boot/src/test/java/com/oa/boot/service/RbacQueryServiceTest.java`、`AuthServiceTest.java`、`LogQueryServiceTest.java` | 菜单树/权限合并/当前用户上下文、登录日志、日志查询校验单元测试 |
| `oa-boot/src/test/java/com/oa/boot/audit/LoginLogServiceTest.java`、`OperLogServiceTest.java`、`OperationLogAspectTest.java` | 审计日志服务与 AOP 切面单元测试（3 + 3 + 7） |
| `oa-boot/src/test/java/com/oa/boot/it/PermissionHttpIT.java` | 权限、动态菜单、登录/操作日志与日志查询的真实 HTTP 集成测试（默认不执行，`OA_RUN_MYSQL_IT=true` 启用） |
| `oa-boot/src/test/java/com/oa/boot/datascope/DataScopeServiceTest.java`、`OaDataPermissionHandlerTest.java` | 数据权限解析与 SQL 改写单元测试（10 + 12） |
| `oa-boot/src/test/java/com/oa/boot/it/DataPermissionMysqlIT.java`、`it/mapper/DataScopeUserMapper.java` | 数据权限真实 MySQL 集成测试（默认不执行，`OA_RUN_MYSQL_IT=true` 启用） |
| 前端 `src/api/*`、`src/stores/auth.ts`、`src/router/*`、`src/directives/permission.ts`、`src/layouts/navigation.ts`、`src/views/LoginView.vue`、`ForbiddenView.vue`、`SystemAccessView.vue` | 登录会话、单飞刷新、动态路由、动态侧栏/命令面板、按钮权限指令与权限演示页 |
| `backend/oa-boot/src/main/resources/db/migration/V5__init_form_definition.sql` | Flyway V5：`wf_form_definition` 动态表单定义表（MySQL `JSON` 列 `schema_json`、`(form_key, version)` 唯一键、状态索引与 CHECK 约束） |
| `oa-business/.../form/entity/FormDefinition.java`、`mapper/FormDefinitionMapper.java`、`service/FormConstants.java` | Task5.1 表单定义实体、MyBatis-Plus Mapper 与状态/长度/版本上限常量 |
| `oa-business/.../form/service/FormSchemaValidator.java` | Task5.1 表单定义 JSON 严格校验与规范化（未知属性白名单、字段/选项/校验/默认值/条件可见性、循环依赖、64KB 上限、固定属性顺序） |
| `oa-business/.../form/service/FormDefinitionService.java` | Task5.1 表单定义版本服务：创建草稿（版本递增/并发冲突/上限）、分页查询、详情、已发布查询、发布归档与回滚、操作人校验 |
| `oa-business/.../form/dto/FormDefinitionSummary.java`、`FormDefinitionDetail.java` | 表单定义列表摘要（不含完整 schema）与详情（含规范化 schema）响应 DTO |
| `oa-boot/.../dto/form/CreateFormDefinitionRequest.java`、`controller/FormDefinitionController.java` | Task5.1 `/api/v1/forms/definitions/**` 5 个接口、请求校验、按钮权限（`business:form:list/create/publish`）与操作日志 |
| `oa-boot/src/test/java/com/oa/business/form/service/FormSchemaValidatorTest.java`、`FormDefinitionServiceTest.java` | Task5.1 表单定义单元测试（11 + 8 项：schema 白名单/规范化/条件/默认值/循环与 64KB；版本/分页/发布归档/幂等/回滚/错误分支） |
| `oa-boot/src/test/java/com/oa/boot/it/FormDefinitionHttpIT.java` | Task5.1 表单定义真实 HTTP 集成测试（4 项：草稿与版本递增、发布归档回滚、失败审计、401/403/404/400、OpenAPI `v0.13.0`、Flyway V5/JSON 列/唯一索引/CHECK，含 10000 段临时 RBAC 与全部测试数据清理） |
| `backend/oa-boot/src/main/resources/db/migration/V6__init_leave_application.sql` | Flyway V6：`leave_balance` 年假余额、`biz_leave_apply` 请假申请主表、`biz_leave_apply_detail` 明细表（唯一键、外键 CASCADE、CHECK 约束） |
| `backend/oa-boot/src/main/resources/processes/leaveFlow.bpmn20.xml` | Task5.2 请假流程 BPMN 模板（`leaveFlow`：部门负责人审批，`days > 3` 条件分支到总经理审批，否则直接结束；默认不自动部署） |
| `oa-business/.../leave/service/LeaveDateCalculator.java`、`LeaveConstants.java` | Task5.2 请假日期计算纯函数（工作日展开、时段截断、销假已用天数计算）与请假状态/类型/时段常量 |
| `oa-business/.../leave/service/LeaveApplicationService.java` | Task5.2 请假业务服务：提交（主子表/工作日展开/年假原子冻结/流程启动/幂等重放）、分页详情（数据权限）、销假（本人/APPROVED/边界计算/恢复年假）、我的年假余额（惰性默认额度） |
| `oa-business/.../leave/config/LeaveProperties.java`、`LeaveConfiguration.java` | Task5.2 `oa.leave.*` 配置绑定与合法性校验 |
| `oa-business/.../leave/spi/LeaveEmployeeDirectory.java`、`LeaveEmployeeProfile.java`、`oa-boot/.../leave/SystemLeaveEmployeeDirectory.java` | 请假组织目录端口与系统实现：启用员工/部门、`sys_dept.leader_user_id` 部门负责人、启用角色 `GM` 首个启用用户 |
| `oa-business/.../leave/entity/LeaveApplication.java`、`LeaveApplyDetail.java`、`LeaveBalance.java`、`mapper/LeaveApplicationMapper.java`、`LeaveApplyDetailMapper.java`、`LeaveBalanceMapper.java`、`resources/mapper/leave/LeaveApplicationMapper.xml` | Task5.2 请假三表实体、MyBatis-Plus Mapper（`@DataPermission` 分页/详情、原子销假 SQL、余额原子冻结/恢复）与 XML 查询 |
| `oa-business/.../leave/dto/LeaveApplyCommand.java`、`LeaveCancelCommand.java`、`LeaveDetailItem.java`、`LeaveApplicationSummary.java`、`LeaveApplicationDetail.java`、`LeaveBalanceView.java`、`LeaveSubmitResult.java` | 请假提交/销假命令与列表/详情/余额/提交结果 DTO |
| `oa-boot/.../dto/leave/CreateLeaveApplicationRequest.java`、`CancelLeaveApplicationRequest.java`、`controller/LeaveApplicationController.java` | Task5.2 `/api/v1/leave/**` 5 个接口、Bean Validation、按钮权限（`business:leave:list/create/cancel`）与操作日志 |
| `oa-system/.../mapper/SysRoleMapper.java` | 新增 `selectFirstActiveUserIdByRoleCode`：按启用角色编码查询首个启用用户 ID（用于总经理审批人解析） |
| `oa-boot/src/test/java/com/oa/business/leave/service/LeaveDateCalculatorTest.java`、`LeaveApplicationServiceTest.java` | Task5.2 请假单元测试（7 + 14 项：日期展开/销假边界与默认时段；业务校验/年假冻结/幂等/审批人/回滚/销假状态与余额恢复） |
| `oa-boot/src/test/java/com/oa/boot/it/LeaveApplicationHttpIT.java` | Task5.2 请假真实 HTTP 集成测试（5 项：提交年假冻结/重放/余额不足/审计；流程失败回滚与长假总经理分支；数据权限与权限/校验；销假恢复与状态冲突；OpenAPI `v0.13.0`/Flyway V6 结构契约，含 11000 段临时 RBAC 与全部测试数据清理） |
| `backend/oa-boot/src/main/resources/db/migration/V7__init_expense_application.sql` | Flyway V7：`biz_expense_apply` 报销申请主表、`biz_expense_item` 明细子表、`biz_expense_invoice` 发票元数据表（唯一键、外键 CASCADE、CHECK 约束） |
| `backend/oa-boot/src/main/resources/processes/expenseFlow.bpmn20.xml` | Task5.3 报销流程 BPMN 模板（`expenseFlow`：部门负责人审批，`${needFinance}` 条件分支到财务会签，否则直接结束；默认不自动部署） |
| `oa-business/.../expense/config/ExpenseProperties.java`、`ExpenseConfiguration.java`、`service/ExpenseConstants.java`、`ExpenseAmountCalculator.java` | Task5.3 `oa.expense.*` 配置绑定与校验、报销状态/打款/类别常量、明细金额规范化与汇总纯函数 |
| `oa-business/.../expense/service/ExpenseInvoiceService.java`、`ExpenseApplicationService.java` | Task5.3 发票上传/下载/删除/绑定服务（扩展名+魔数+大小+数量校验）与报销提交/分页/详情服务（明细汇总、审批人解析、幂等重放、流程启动、数据权限） |
| `oa-business/.../expense/spi/ExpenseEmployeeDirectory.java`、`ExpenseEmployeeProfile.java`、`ExpenseInvoiceStorage.java` | 报销组织目录与发票对象存储端口（`oa-business` 不依赖 MinIO SDK） |
| `oa-business/.../expense/entity/ExpenseApplication.java`、`ExpenseItem.java`、`ExpenseInvoice.java`、`mapper/ExpenseApplicationMapper.java`、`ExpenseItemMapper.java`、`ExpenseInvoiceMapper.java`、`resources/mapper/expense/ExpenseApplicationMapper.xml` | Task5.3 报销三表实体、MyBatis-Plus Mapper（`@DataPermission` 分页/详情、原子绑定/条件删、待提交计数）与 XML 查询 |
| `oa-business/.../expense/dto/*.java` | 报销提交/明细/发票上传命令、列表摘要、详情、明细/发票视图、发票下载与提交结果 DTO |
| `oa-boot/.../storage/MinioProperties.java`、`MinioConfiguration.java`、`expense/MinioExpenseInvoiceStorage.java`、`expense/SystemExpenseEmployeeDirectory.java` | Task5.3 MinIO 配置与惰性客户端适配（确保桶存在、store/fetch/delete、异常统一 50000）与系统组织目录实现（部门负责人、`FINANCE` 角色审批人） |
| `oa-boot/.../dto/expense/ExpenseItemRequest.java`、`CreateExpenseApplicationRequest.java`、`controller/ExpenseApplicationController.java` | Task5.3 `/api/v1/expenses/**` 6 个操作（5 路径）、Bean Validation、按钮权限（`business:expense:list/create`）与操作日志 |
| `oa-common/.../exception/GlobalExceptionHandler.java` | Task5.3 新增 multipart 异常映射：`MaxUploadSizeExceededException`、`MissingServletRequestPartException`、`MultipartException` → `400/40000` |
| `oa-boot/src/test/java/com/oa/business/expense/service/ExpenseAmountCalculatorTest.java`、`ExpenseInvoiceServiceTest.java`、`ExpenseApplicationServiceTest.java` | Task5.3 报销单元测试（6 + 10 + 11 项：金额规则、发票校验/补偿/删除/下载权限、报销提交/汇总/审批人/幂等/回滚/分页详情） |
| `oa-boot/src/test/java/com/oa/boot/it/ExpenseApplicationHttpIT.java` | Task5.3 报销真实 HTTP 集成测试（6 项：真实 MinIO 上传/下载/删除与审计；小额提交汇总绑定与幂等；大额财务分支与审批人；流程失败回滚与发票复用；数据权限与过滤分页；OpenAPI `v0.13.0`/Flyway V7 结构契约，含 12000 段临时 RBAC、MinIO 测试桶 `oa-it-test` 与全部测试数据清理） |
| `backend/oa-boot/src/main/resources/db/migration/V8__init_purchase_and_seal_application.sql` | Flyway V8：`wf_process_variable` 类型 CHECK 扩展 `LIST`；`biz_purchase_apply` 采购申请主表、`biz_purchase_item` 采购明细子表、`biz_seal_apply` 用印申请表（唯一键、1 个 CASCADE 外键、11 个表级 CHECK） |
| `backend/oa-boot/src/main/resources/processes/purchaseFlow.bpmn20.xml`、`sealFlow.bpmn20.xml` | Task5.4 采购/用印流程 BPMN 模板：部门负责人审批 → 财务会签并行多实例（`${financeApprovers}` 集合，全员同意）→ `${highAmount}` 分支到总经理审批或默认结束；默认不自动部署 |
| `oa-workflow/.../config/FlowableMultiInstanceConfig.java` | Task5.4 关闭并行多实例异步离开（`setParallelMultiInstanceAsyncLeave(false)`），消除非最后一位会签人连续同意时的乐观锁并发冲突 |
| `oa-business/.../procurement/config/PurchaseProperties.java`、`SealProperties.java`、`ProcurementConfiguration.java`、`spi/ProcurementEmployeeDirectory.java`、`ProcurementEmployeeProfile.java`、`support/ProcurementSupport.java`、`ProcurementApprovers.java` | Task5.4 `oa.purchase.*`/`oa.seal.*` 配置绑定与校验、组织目录 SPI、公共规范化工具与审批人解析（部门负责人/财务多实例会签集合/总经理） |
| `oa-business/.../procurement/purchase/**`、`oa-business/.../procurement/seal/**`、`oa-business/src/main/resources/mapper/purchase/PurchaseApplicationMapper.xml`、`mapper/seal/SealApplicationMapper.xml` | Task5.4 采购主子表与用印实体/Mapper/XML/DTO/服务：金额计算纯函数、主子表写入、归档编号预留、幂等重放、流程启动、数据权限分页与详情 |
| `oa-boot/.../procurement/SystemProcurementEmployeeDirectory.java`、`dto/purchase/CreatePurchaseApplicationRequest.java`、`PurchaseItemRequest.java`、`dto/seal/CreateSealApplicationRequest.java`、`controller/PurchaseApplicationController.java`、`SealApplicationController.java` | Task5.4 `/api/v1/purchases/**` 与 `/api/v1/seals/**` 6 个操作（6 路径）、Bean Validation、按钮权限（`business:purchase:list/create`、`business:seal:list/create`）与操作日志 |
| `oa-system/.../mapper/SysRoleMapper.java` | 新增 `selectActiveUserIdsByRoleCode`：按启用角色编码查询全部启用用户 ID（财务多实例会签审批人集合） |
| `oa-boot/src/test/java/com/oa/business/procurement/service/PurchaseAmountCalculatorTest.java`、`PurchaseApplicationServiceTest.java`、`SealApplicationServiceTest.java`、`com/oa/workflow/config/FlowableMultiInstanceConfigTest.java` | Task5.4 单元测试（6 + 12 + 9 + 2 项：金额/审批人/幂等/校验/流程分支、用印规则与阈值、并行多实例同步离开配置） |
| `oa-boot/src/test/java/com/oa/boot/it/PurchaseSealApplicationHttpIT.java` | Task5.4 采购/用印真实 HTTP 集成测试（6 项：采购主子表汇总与幂等、大额财务两人会签+总经理与恰好阈值跳过、用印低额/高额/空合同金额与归档编号、流程失败回滚与同键重试、数据权限与过滤分页、OpenAPI `v0.13.0`/Flyway V8 结构契约，含 13000 段临时 RBAC 与全部测试数据清理） |
| 前端 `src/components/dynamic-form/types.ts`、`schema.ts`、`visibility.ts`、`validation.ts`、`values.ts`、`samples.ts`、`DynamicFormRenderer.vue`、`index.ts` | Task5.1 前端动态表单引擎：9 种控件渲染、严格 schema 校验/规范化、11 种条件操作符、运行时校验、值转换与提交 payload、内置示例 |
| 前端 `src/components/dynamic-form/__tests__/dynamic-form.spec.ts`、`DynamicFormRenderer.spec.ts` | Task5.1 前端 Vitest 测试（10 + 4 项：引擎规则与组件渲染/条件显示/校验提交/暴露方法） |
| 前端 `src/api/forms.ts`、`src/views/DynamicFormLabView.vue`、`src/router/menuRegistry.ts` | Task5.1 表单定义 HTTP 客户端、动态表单实验室页面与 `applications/index` / `forms/index` 白名单登记 |
| `oa-collaboration/.../file/**`、`oa-boot/.../file/MinioFileObjectStorage.java`、`oa-boot/.../controller/FileCenterController.java`、`oa-business/.../attendance/service/AttendanceExcelService.java`、`oa-boot/.../controller/AttendanceExcelController.java` | Task7.4 文件中心（`sys_file` 元数据 + MinIO 对象存储 + 数据范围/删除权限/审计）与考勤 Excel 模板/导入/导出（EasyExcel 4.0.3） |
| 前端 `src/api/files.ts`、`src/components/files/**`、`src/views/FileCenterView.vue`、`src/layouts/AppShell.vue` | Task7.4 文件中心/考勤 Excel 双页签页面、上传/删除弹窗、分页与 Blob 下载封装；`AppShell` 增补 `pagehide`/`pageshow` 释放实时通知 SSE 连接 |
| `oa-business/.../dashboard/**`、`oa-business/src/main/resources/mapper/dashboard/DashboardMetricsMapper.xml`、`oa-boot/.../controller/DashboardController.java` | Task8.1 数据看板指标 API：`DashboardConfiguration`（`dashboardClock`）、`DashboardScope` 与 8 个响应 DTO、`DashboardMetricsMapper` + 4 个聚合行、`DashboardMetricsService`（通过率/平均耗时/部门排行/月度考勤看板）；Controller 3 个只读接口与 `dashboard:metrics:view` 权限 |
| `oa-boot/src/test/java/com/oa/business/dashboard/service/DashboardMetricsServiceTest.java`、`oa-boot/src/test/java/com/oa/boot/it/DashboardHttpIT.java` | Task8.1 指标单元测试（8 项：通过率/耗时换算/零已决/空范围/日期校验、排行截断与总计/limit 校验、月度每日补零/8 状态分布/缺省月份/范围隔离）与真实 HTTP 集成测试（4 项：审批效率/报销排行/月度考勤数据范围与校验 + OpenAPI `v0.19.0`，临时 `19800–19899` 段数据全清理） |
| `frontend/src/api/dashboard.ts`、`frontend/src/components/dashboard/{dashboard-presenter.ts,dashboard-charts.ts,EChartCanvas.vue}`、`frontend/src/views/DashboardView.vue`、`frontend/src/api/index.ts`、`frontend/package.json`、`frontend/pnpm-lock.yaml` | Task8.2 看板前端：3 指标 API 客户端（`AbortSignal`）、日期/趋势 presenter、5 类 ECharts 玻璃主题 option 构造器（令牌取色）、按需注册 SVG 图表容器、看板页面（筛选/刷新/独立考勤月份/4 KPI + 4 玻璃面板/状态与无权限/暗亮主题/reduced-motion/390px）；精确锁定 `echarts@6.1.0`；5 个新增测试文件 25 项 |

## 7. 验证口径（摘要）

### 7.1 Task3.2（回归保持）

- 单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS（Task3.3 时总测试 26/26 通过）。
- 真实环境：MySQL 8.4.13 + Redis 7.4.12 容器，应用以 Java 25 启动，Flyway V2 保持；临时测试用户/部门/角色写入后执行 HTTP 集成验证，全部用完删除。
- 集成验证 26/26 PASS（Task3.2 当时）：健康检查公开；`/api/v1/baseline` 未登录/伪造令牌均 401 JSON；OpenAPI 含 Bearer 方案；错误密码/不存在账号/停用账号统一 401；登录成功返回令牌与正确用户资料且不含密码；JWT 声明与 1800 秒有效期正确；Role 过滤停用角色；Redis 刷新令牌为摘要键且 TTL≈7 天；Bearer 访问 `/api/v1/baseline` 成功；篡改令牌 401；刷新轮换成功且旧刷新重放 401、旧键删除；登出需认证、缺刷新令牌 400；登出后访问令牌 401、刷新令牌 401；黑名单键 TTL 为剩余寿命。
- 补充动态验证：登录后 `last_login_at` 与 `last_login_ip=127.0.0.1` 写入；用户停用后刷新返回 401；角色停用后刷新返回空角色列表，恢复启用后刷新重新获得 `TASK32_ADMIN`。

### 7.2 Task3.3（动态菜单/路由与按钮权限）

- 单元测试：`.\mvnw.cmd -B test` → 26/26 通过（`oa-common` 5；`oa-boot` 21：`HealthControllerTest` 1、`JwtTokenServiceTest` 4、`AccessTokenValidatorTest` 3、`TokenStoreServiceTest` 5、`ActiveUserValidatorTest` 2、`RbacQueryServiceTest` 6）。
- 打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS；前端 `npm run build`（`vue-tsc -b && vite build`）通过。
- 后端 HTTP 集成 15/15 PASS（真实 MySQL/Redis，临时 RBAC 测试数据）：`/auth/me` 权限集合、`/auth/menus` 树（排除按钮/隐藏/停用/空目录）、`/system/menus` 管理员 200（12 节点含按钮与隐藏）、基础权限账号 403 `code=40300`（非 500）、同一 JWT 下收回/恢复按钮权限立即 403/200、停用/恢复菜单立即移除/恢复路由与权限、停用/恢复用户立即 401/200、刷新轮换/重放/登出黑名单回归、OpenAPI v0.3.0。
- 浏览器端到端 13/13 PASS（Edge headless CDP）：未登录重定向 `/login?redirect=/dashboard`、错误密码提示、管理员 6 个动态菜单/基础账号 2 个动态菜单、隐藏/停用菜单不出现、`/system/access` 按钮显隐与真实接口 200/403、刷新恢复会话与动态路由、访问令牌失效并发 401 单飞刷新并轮换令牌、命令面板动态命令（9/5 条）与退出登录、未授权地址 404、390×844 登录页无横向溢出；无未捕获异常与控制台错误。
- 清理结果：MySQL RBAC 六表行数均为 0；Redis `oa:auth:*` 键数量 0；应用、Vite 与 Edge 进程停止；`docker compose down` 后 8080/5173/9222/3307/6379 均未监听；临时目录 `.tmp-task33` 已删除；命名卷保留，仍为 V2 无新增迁移。

### 7.3 Task3.4（数据权限拦截器，无接口变更）

- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，43/43 通过（`oa-common` 5；`oa-boot` 38 = 原有 21 + `DataScopeServiceTest` 10 + `OaDataPermissionHandlerTest` 12）；无新增迁移，仍为 V2。
- 真实 MySQL 集成验证：`DataPermissionMysqlIT` **12/12 PASS**（`OA_RUN_MYSQL_IT=true` 手动运行）：覆盖全公司/本部门及下级（含多级下级、排除停用部门）/本部门/本人、多角色取最大范围、无角色与停用角色按本人兜底、停用部门无数据、未认证无数据、表别名与原有 WHERE、分页 count、UPDATE 行数限制、`@InterceptorIgnore(dataPermission="true")` 跳过；测试事务回滚后 RBAC 六表 0 行。
- HTTP 回归冒烟 **11/11 PASS**（真实打包 jar + MySQL/Redis）：健康检查、未认证 401、错误密码 401、登录、`/auth/me`、`/auth/menus`、`/system/menus` 403 `code=40300`、`/baseline` 200 `migrationVersion=2`（Task3.4 当时）、OpenAPI 检查、登出、登出后 401。
- 清理：临时冒烟数据与 Redis 键归零，后端进程/容器已停止，端口释放，临时目录 `.tmp-task34` 已删除；详细设计见 `docs/DATA_PERMISSION.md`。

### 7.4 Task3.5（登录日志、操作日志 AOP 与权限测试）

- 迁移：Flyway 升至 **V3**（新增 `V3__init_audit_log.sql`，创建 `sys_login_log`、`sys_oper_log` 共 2 表 8 个二级索引 3 个 CHECK 约束）；本机 `flyway_schema_history` V1/V2/V3 均成功，`GET /api/v1/baseline` 启动后 `migrationVersion=3`。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**62/62 PASS**（`oa-common` 5；`oa-boot` 57，含 Task3.5 新增 19：`LoginLogServiceTest` 3、`OperLogServiceTest` 3、`OperationLogAspectTest` 7、`AuthServiceTest` 4、`LogQueryServiceTest` 2）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：`PermissionHttpIT` **10/10 PASS**、`DataPermissionMysqlIT` 回归 **12/12 PASS**，合计 **22/22 PASS**。覆盖健康检查公开/未认证 401、错误密码/未知账号/停用账号登录失败日志且不改 `last_login`、成功登录日志与 `last_login` 更新、`/auth/me` 权限与 `/auth/menus` 动态菜单（排除隐藏/停用）、无按钮权限 403 且不写操作日志、授权菜单查询写操作日志元数据、刷新成功/失败日志脱敏（成功补齐操作人，失败匿名为空）、登出日志脱敏并注销访问/刷新令牌、日志查询分页/过滤/参数校验（`status=2`、`size=101`→400 `40001`；`startDate>endDate`→400 `40000`）、同一访问令牌撤销/恢复权限立即 403/200。
- 打包 jar 冒烟：Java 25 启动成功；`GET /api/v1/health` 200 `status=UP`；未认证 `GET /api/v1/baseline` 401 `code=40100`；`GET /v3/api-docs` 返回 `info.version=v0.4.0` 且包含 `/api/v1/system/login-logs` 与 `/api/v1/system/oper-logs`。
- 清理：测试后 8 张表（RBAC 六表 + 两张日志表）行数均为 0，Redis `DBSIZE=0`；临时目录、后端进程与 Docker 容器已停止。
### 7.5 Task4.1（Flowable 8.0.0 集成，无 HTTP 接口变更）

- 本任务不新增/修改任何 HTTP 接口与响应契约；OpenAPI 仍为 `v0.4.0`，`GET /api/v1/baseline` 的 `migrationVersion` 仍为 `3`（Flyway 仍为 V1–V3，无 V4）。
- 仅引入 `flowable-spring-boot-starter-process:8.0.0`，未引入 Flowable REST starter，不暴露 `/process-api/**`；所有流程接口将在 Task4.2 起通过 OA 自己的 `WorkflowController` 提供并纳入 Spring Security 与 `@PreAuthorize` 保护。
- 应用启动后由 Flowable 自动创建 39 张 `ACT_*` 引擎表（非 Flyway 管理）；`FlowableDatabaseConfig` 自动绑定当前 MySQL catalog，修复同实例多库时 `ACT_GE_PROPERTY` 跨库误判导致首次建表失败的问题。
- 单元测试 **65/65 PASS**（新增 `FlowableDatabaseConfigTest` 3 项）；真实环境集成测试 **24/24 PASS**（`FlowableIntegrationIT` 2 + `PermissionHttpIT` 10 + `DataPermissionMysqlIT` 12）；打包 jar 在已有库二次启动与全新空库首次启动均通过（全新库 0 WARN/ERROR，Flyway V1–V3 + 39 张 `ACT_*` 表自动就绪）。详见 `docs/FLOWABLE.md`。

### 7.6 Task4.2（流程定义部署、版本、启停与列表查询）

- OpenAPI 升至 `v0.5.0`，新增 5 个接口：`POST /api/v1/workflow/definitions/deploy`、`GET /api/v1/workflow/definitions`、`GET /api/v1/workflow/definitions/{key}/versions`、`POST /api/v1/workflow/definitions/{definitionId}/suspend`、`POST /api/v1/workflow/definitions/{definitionId}/activate`；新增权限标识 `workflow:definition:list` / `workflow:definition:deploy` / `workflow:definition:update`，无新增 Flyway 迁移（仍为 V1–V3），无种子数据。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**85/85 PASS**（`oa-common` 5；`oa-boot` 80 = 原 60 + `ProcessDefinitionServiceTest` 20）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：**31/31 PASS**（`WorkflowDefinitionHttpIT` 7/7 + `DataPermissionMysqlIT` 12/12 回归 + `PermissionHttpIT` 10/10 回归 + `FlowableIntegrationIT` 2/2 回归）。
- `WorkflowDefinitionHttpIT` 覆盖：部署 v1/v2 版本递增、列表按 key 升序/version 降序并分页、名称模糊与状态过滤、版本列表倒序；挂起/启用幂等、挂起后禁止新实例而既有实例可完成任务、启用后恢复启动；畸形 XML/DOCTYPE XXE/无流程定义均 `400/40000` 且无部署/定义/资源残留；空值与超长字段 `400/40001`；未知 key/definitionId `404/40400`；无权限全接口 `403/40300` 且不写操作日志；部署/挂起/启用写操作日志且部署请求体不入日志；OpenAPI v0.5.0 包含全部 5 个路径。
- 清理：测试后 `ACT_RE_DEPLOYMENT/ACT_RE_PROCDEF/ACT_RU_EXECUTION/ACT_HI_PROCINST/ACT_HI_TASKINST/ACT_GE_BYTEARRAY`、`sys_oper_log`、`sys_login_log` 均为 0 行，9600 段临时 RBAC 数据 0 行，Redis 令牌键已清理。详见 `docs/FLOWABLE.md` §9。

### 7.7 Task4.3（统一 `WorkflowService`：启动、同意、驳回、撤回、转办、加签、催办、委派）

- OpenAPI 升至 `v0.6.0`，新增 8 个接口（见 §4.15）：`POST /api/v1/workflow/instances`、`POST /api/v1/workflow/instances/{processInstanceId}/withdraw`、`POST /api/v1/workflow/tasks/{taskId}/approve`、`/reject`、`/transfer`、`/add-sign`、`/delegate`、`/urge`；新增权限标识 `workflow:instance:start/withdraw` 与 `workflow:task:approve/reject/transfer/add-sign/delegate/urge`；无新增 Flyway 迁移（仍为 V1–V3），无种子数据。
- 单元测试：`WorkflowServiceTest` **23/23 PASS**；全量单元测试 **108/108 PASS**（`oa-common` 5；`oa-boot` 103 = 原 80 + `WorkflowServiceTest` 23）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：`WorkflowExecutionHttpIT` **7/7 PASS**；全量集成测试 **38/38 PASS**（`WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- `WorkflowExecutionHttpIT` 覆盖：启动写入标准变量与业务变量、同幂等键重放不新建实例、同 `businessKey` 运行中冲突、旧实例结束后可用原幂等键重启；普通同意推进/终审结束、评论归属 `userId`、历史 `startUserId`、已处理任务冲突；驳回终止（默认评论、历史删除原因、评论归属）与驳回到前序用户任务后可重新办理；撤回仅发起人、评论保留、自然幂等重放、已结束/不存在错误；转办目标校验与永久改派、委派 `PENDING` 状态/owner/assignee、委派期间限制、被委派人同意退回原办理人再确认；加签写参与人变量与 `addSign` 身份链接、共同同意门槛、已同意重复提交不重复评论、追加加签、待处理加签阻止转办/委派、参与人可直接驳回；催办发起人/办理人/加签参与人权限、任务局部计数累加、60 秒幂等重放与 TTL、默认评论与评论归属；8 个接口无权限 403 不写日志、未认证 401、字段/业务校验 400、未知定义/任务 404、挂起定义启动 409、操作日志字段与 OpenAPI `v0.6.0` 8 个路径。
- 清理：`ACT_RE_PROCDEF`、`ACT_RU_EXECUTION`、`ACT_RU_TASK`、`ACT_RU_IDENTITYLINK`、`ACT_HI_PROCINST`、`ACT_HI_TASKINST`、`ACT_HI_COMMENT`、`ACT_GE_BYTEARRAY` 均为 0 行；9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留。详见 `docs/FLOWABLE.md` §10。

### 7.8 Task4.4（待办/已办/我发起/抄送我的查询与抄送接口）

- OpenAPI 升至 `v0.7.0`，新增 5 个接口（见 §4.16）：`GET /api/v1/workflow/tasks/todo`、`GET /api/v1/workflow/tasks/done`、`GET /api/v1/workflow/instances/started`、`GET /api/v1/workflow/instances/cc`、`POST /api/v1/workflow/instances/{processInstanceId}/cc`；新增权限标识 `workflow:task:todo`、`workflow:task:done`、`workflow:instance:started`、`workflow:instance:cc`、`workflow:instance:cc-list`；无新增 Flyway 迁移（仍为 V1–V3），无种子数据。
- 单元测试：`WorkflowServiceTest` **25/25 PASS**（新增抄送评论持久化/自然幂等/请求幂等重放、非法接收人与已结束流程拒绝 2 项）；全量单元测试 **110/110 PASS**（`oa-common` 5；`oa-boot` 105 = 原 103 + 2）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：`WorkflowQueryHttpIT` **5/5 PASS**；全量集成测试 **43/43 PASS**（`WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- `WorkflowQueryHttpIT` 覆盖：我的待办按当前办理人/加签参与人/被委派人返回并排除已同意加签人、原办理人在委派期间不可见；`processDefinitionKey` 精确、`businessKey`/`taskName` 模糊过滤与分页总数/排序；我的已办含普通同意、加签中间同意、委派退回、驳回并排除转办/加签/委派/催办等非审批动作，`action` 过滤与非法值 `400/40000`；我发起的含运行中/已完成/已撤回/已驳回状态派生与 `finished` 过滤；抄送写入 `cc:<userId>` 评论、抄送我的在流程结束/撤回/驳回后仍可查且同流程多次抄送只保留最新、重复抄送自然幂等与同 `Idempotency-Key` 重放、抄送自己/停用用户/已结束流程错误、抄送说明非空与默认文案；全部接口无权限 `403/40300`、未认证 `401/40100`、分页与过滤参数校验 `400/40001`、只读查询不写 `sys_oper_log`、抄送写操作日志字段、OpenAPI `v0.7.0` 含 5 个新路径。
- 清理：测试后 Flowable 运行/历史表与 `sys_oper_log`、`sys_login_log`、9700 段临时 RBAC 数据均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；Docker MySQL/Redis 容器 `docker compose down` 停止，3307/6379 端口释放。详见 `docs/FLOWABLE.md` §11。

### 7.9 Task4.5（业务绑定、流程变量快照与审批记录落库）

- OpenAPI 升至 `v0.8.0`，新增 1 个接口：`GET /api/v1/workflow/business-bindings/{businessKey}`（权限 `workflow:binding:query`，只读不写操作日志）；启动接口 `POST /api/v1/workflow/instances` 请求体新增可选 `businessType`（≤64）；新增 Flyway `V4__init_workflow_tracking.sql`（三张表）；无种子数据（留 Task10.2）。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**117/117 PASS**（`oa-common` 5；`oa-boot` 112 = 原 105 + `WorkflowTrackingServiceTest` 6 + `WorkflowServiceTest` 新增 1；`WorkflowServiceTest` 26/26）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：`WorkflowTrackingHttpIT` **4/4 PASS**；全量集成测试 **47/47 PASS**（`WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- `WorkflowTrackingHttpIT` 覆盖：启动落库绑定（`businessType=leave`、`formKey=leaveForm`、状态 `RUNNING`、发起人快照）、12 行变量快照（字符串/布尔/整数/小数与标准变量精确值）、`START` 审批记录；未传 `businessType`/`formKey` 回退流程 key 且仅标准变量；`businessType` 超长 `400/40001` 不落库；普通同意到终审完成（`APPROVE/APPROVED` → `APPROVE/COMPLETED`、绑定 `COMPLETED` + `finished_at`、幂等重放不重复记录）；驳回终止默认文案“驳回”与绑定 `REJECTED`；转办→加签→加签人同意 `SIGN_PENDING`→办理人同意 `APPROVED`→催办→抄送 3 行（重复抄送不新增、部分新增仅 1 行）→撤回 `WITHDRAWN` 的完整记录序列与字段；委派→被委派人 `DELEGATE_RESOLVED`→办理人 `APPROVED`→总经理驳回回退 `REJECTED_TO_NODE`（`target_node`、绑定仍 `RUNNING`）；无关人越权失败不写记录；已办查询由 `biz_approval_record` SQL 分页驱动（仅 `APPROVE`/`REJECT`，排除 `TRANSFER`/`CC` 等，总数与 SQL 一致，流程结束后状态更新为 `COMPLETED`，`commentId` 可在 `ACT_HI_COMMENT` 命中）；同一 `businessKey` 两次发起默认最新绑定、指定 `processInstanceId` 查历史、数据库 2 条绑定 16 条变量；不存在/实例不匹配 `404/40400`、超长参数 `400/40001`、基础用户 `403/40300`、未认证 `401/40100`、只读查询不写 `sys_oper_log`、OpenAPI `v0.8.0` 含新路径。
- 清理：测试后 Flowable 运行/历史/评论/变量/身份链接表、三张追踪表、9700/9800 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；Docker MySQL/Redis 容器 `docker compose down` 停止，3307/6379 端口释放。详见 `docs/FLOWABLE.md` §12、`docs/ER.md` §3.10–3.12。

### 7.10 Task4.6（流程图节点状态与流转记录）

- OpenAPI 升至 `v0.9.0`，新增 2 个只读接口：`GET /api/v1/workflow/instances/{processInstanceId}/diagram`、`GET /api/v1/workflow/instances/{processInstanceId}/transitions`，共用按钮权限 `workflow:instance:diagram`，不写 `sys_oper_log`；无新增 Flyway 迁移（仍为 V1–V4）；无种子数据（留 Task10.2）。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，本次全量单元测试 **128/128 PASS**（`oa-common` 5 + `oa-boot` 123，含新增 `WorkflowDiagramServiceTest` 6/6），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：`WorkflowDiagramHttpIT` **3/3 PASS**；全量集成测试 **50/50 PASS**（`WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- `WorkflowDiagramHttpIT` 覆盖：运行中流程节点/连线初始状态（开始节点 `COMPLETED`、部门节点 `ACTIVE` 且携带活动任务与办理人、网关/总经理/结束 `NOT_STARTED`、`flowStart` `TAKEN`，条件表达式与默认分支标记正确）；部门同意后经 `amount >= 1000` 条件分支到总经理节点（部门 `COMPLETED` 含耗时、网关 `COMPLETED`、总经理 `ACTIVE`、三条路径连线 `TAKEN`、默认分支 `NOT_TAKEN`）；总经理同意后流程 `COMPLETED` 且全部节点完成、结束节点到达；金额 500 默认分支直达结束且总经理节点保持 `NOT_STARTED`、`flowToGm`/`flowGmToEnd` 未流转；总经理驳回回退至部门节点（部门 `ACTIVE` 且 `visitCount=2`、新活动任务、原总经理节点 `TERMINATED`、`deleteReason` 非空）；撤回后流程 `WITHDRAWN`、部门节点 `TERMINATED`；驳回终止后流程 `REJECTED`、总经理节点 `TERMINATED`、结束节点未到达；流转时间线按序返回 `START/APPROVE/REJECT/WITHDRAW`，`START` 节点为开始事件“开始”，驳回记录解析 `targetNodeName=部门审批`，撤回记录节点为“部门审批”；无关管理员可查、基础用户 `403/40300`、未认证 `401/40100`、不存在 `404/40400`、超长 ID `400/40001`、删除审批记录后时间线返回空列表、只读不写操作日志、OpenAPI `v0.9.0` 包含两条新路径。
- 清理：测试后 Flowable 运行/历史/活动/评论表、三张追踪表、9900 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留；Docker MySQL/Redis 容器 `docker compose down` 停止，3307/6379/8080 端口均未监听。详见 `docs/FLOWABLE.md` §13。

### 7.11 Task5.1（动态表单定义与前端动态表单渲染器）

- Flyway 升至 **V5**（新增 `V5__init_form_definition.sql`，创建 `wf_form_definition` 表：MySQL `JSON` 列 `schema_json`、唯一键 `(form_key, version)`、状态索引、`status IN ('DRAFT','PUBLISHED','ARCHIVED')` CHECK 约束、InnoDB + utf8mb4_0900_ai_ci、无外键）；OpenAPI 升至 `v0.10.0`，新增 5 个接口（见 §4.19）：`POST /api/v1/forms/definitions`、`GET /api/v1/forms/definitions`、`GET /api/v1/forms/definitions/{id}`、`GET /api/v1/forms/definitions/published/{formKey}`、`POST /api/v1/forms/definitions/{id}/publish`；新增按钮权限 `business:form:list` / `business:form:create` / `business:form:publish`；无种子数据（留 Task10.2）。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**147/147 PASS**（`oa-common` 5 + `oa-boot` 142；其中新增 `FormSchemaValidatorTest` 11 + `FormDefinitionServiceTest` 8，原有 128 项全部回归），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：全量 `*IT`（9 个测试类）**54/54 PASS**：`FormDefinitionHttpIT` **4/4** 新增，既有 8 类 50/50 回归（`WorkflowDiagramHttpIT` 3、`WorkflowTrackingHttpIT` 4、`WorkflowQueryHttpIT` 5、`WorkflowExecutionHttpIT` 7、`WorkflowDefinitionHttpIT` 7、`DataPermissionMysqlIT` 12、`PermissionHttpIT` 10、`FlowableIntegrationIT` 2）；既有 5 个 HTTP IT 的 OpenAPI 断言由 `v0.9.0` 同步为 `v0.10.0`；Flyway 自动应用 V5。
- `FormDefinitionHttpIT` 覆盖：创建草稿（规范化 schema、版本从 1 递增、列表按 `version` 倒序）、重复表单名/同 key 多版本、发布当前版本并归档旧的 PUBLISHED、重复发布幂等、归档版本重新发布回滚、`published/{formKey}` 读取当前生效版本与未发布 404；schema 不合法（未知属性、选项重复、条件循环、超 64KB 等）返回 `400/40000` 且不落库、失败路径写操作日志 `status=0`；Bean Validation 与畸形 JSON `400`；列表过滤/分页/非法 `status`；详情与发布不存在 `404/40400`；未认证 `401/40100`、无权限 `403/40300` 且不写操作日志；管理员权限集合含 3 个权限标识；创建/发布操作日志字段与读接口零日志；OpenAPI `v0.10.0` 含 5 个路径；数据库断言 `schema_json` 为 JSON 类型、唯一索引与 CHECK 约束生效。
- 前端：新增动态表单引擎（schema 严格校验/规范化、11 种条件操作符、运行时校验、默认值与 payload 转换）、`DynamicFormRenderer.vue`、`api/forms.ts` 与 `DynamicFormLabView.vue`（登记 `applications/index`、别名 `forms/index`）；新增 devDependencies `vitest@5.1.2`、`@vue/test-utils@2.6.0`、`happy-dom@21.0.4` 与 `pnpm test` 脚本。`pnpm test` → **14/14 PASS**（`dynamic-form.spec.ts` 10 + `DynamicFormRenderer.spec.ts` 4）、`pnpm type-check` 通过、`pnpm build` 通过（`DynamicFormLabView` 懒加载分包 JS 44.10 kB / gzip 14.39 kB，CSS 16.06 kB / gzip 2.78 kB）。
- 清理：测试后 `wf_form_definition`、10000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听，命名卷保留（`wf_form_definition` 空表与 V5 迁移记录保留）。详见 `docs/DYNAMIC_FORM.md`、`docs/ER.md` §3.13。

### 7.12 Task5.2（请假申请：主子表、年假余额、销假与流程启动）

- Flyway 升至 **V6**（新增 `V6__init_leave_application.sql`，创建 `leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail` 三表：InnoDB + utf8mb4_0900_ai_ci、唯一键 `(user_id, balance_year)` / `apply_no` / `(created_by, request_id)` / `(apply_id, leave_date, period)`、明细外键 `ON DELETE CASCADE`、多组 CHECK 约束）；OpenAPI 升至 `v0.11.0`，新增 5 个接口（见 §4.20）：`POST /api/v1/leave/applications`、`GET /api/v1/leave/applications`、`GET /api/v1/leave/applications/{id}`、`POST /api/v1/leave/applications/{id}/cancel`、`GET /api/v1/leave/balances/me`；新增按钮权限 `business:leave:list` / `business:leave:create` / `business:leave:cancel`；新增 BPMN 模板 `processes/leaveFlow.bpmn20.xml`（不自动部署）；无种子数据（留 Task10.2）。
- 单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，全量单元测试 **168/168 PASS**（`oa-common` 5 + `oa-boot` 163；其中新增 `LeaveDateCalculatorTest` 7 + `LeaveApplicationServiceTest` 14，既有 147 项全部回归），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12，随机端口嵌入式 Tomcat）：全量 `*IT`（10 个测试类）**59/59 PASS**：`LeaveApplicationHttpIT` **5/5** 新增，既有 9 类 54/54 回归（`FormDefinitionHttpIT` 4、`WorkflowDiagramHttpIT` 3、`WorkflowTrackingHttpIT` 4、`WorkflowQueryHttpIT` 5、`WorkflowExecutionHttpIT` 7、`WorkflowDefinitionHttpIT` 7、`DataPermissionMysqlIT` 12、`PermissionHttpIT` 10、`FlowableIntegrationIT` 2）；既有 6 个含 OpenAPI 断言的 HTTP IT 同步断言 `v0.11.0`；Flyway 自动应用 V6。
- `LeaveApplicationHttpIT` 覆盖：年假余额初始 `initialized=false`；3 天年假提交生成 3 条 `FULL` 明细、原子冻结 3 天（可用 2/5）、流程绑定 `leaveFlow/leaveForm/leave/RUNNING`、变量快照与 `deptApprove` 待办；同键重放不重复冻结/启动、新键余额不足 `400/40000` 不落库并写失败审计、病假不动余额、创建操作日志字段与只读零日志；流程定义未部署时整单/明细/余额/绑定回滚并写失败审计、同键重试成功、2 天病假部门审批即结束、5 天事假带 `gmApprover` 经部门审批流转总经理并结束（Task5.5 前请假单保持 `RUNNING`）；`SELF/DEPT/DEPT_AND_CHILD/ALL` 数据权限列表与详情隔离、过滤/分页/排序、`401/40100`、`403/40300` 不写日志、Bean Validation `40001` 与领域校验 `40000`、非法状态/关键字/不存在 404；模拟 `APPROVED` 且 `frozen→used` 后仅本人可销假、无可销天数 400、实际结束 `2026-12-29 AM` 取消 1.5 天并恢复 `used_days`、重复销假与 `RUNNING` 销假 `409/40900`、销假操作日志字段；OpenAPI `v0.11.0` 5 个路径与 Flyway V6 表/唯一键/外键/CHECK 结构契约。
- 清理：测试后 11000 段临时 RBAC、`biz_leave_apply`/`biz_leave_apply_detail`/`leave_balance`、三张工作流追踪表、Flowable 运行/历史表、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173 均未监听，命名卷保留（V6 迁移记录与空表保留）。详见 `docs/LEAVE.md`、`docs/ER.md` §3.14–§3.16。

### 7.13 Task5.3（报销申请：明细子表、发票 MinIO 上传、金额汇总与流程启动）

- 依赖与基线：新增 `io.minio:minio:9.0.4` 与 `com.squareup.okhttp3:okhttp-jvm:5.5.1`（父 POM 统一管理版本）；因 okhttp 5.5.1 的 `okhttp` 制品仅为 KMP 元数据（编译期无 `okhttp3.MediaType/HttpUrl` 类），`oa-boot` 显式引入 `okhttp-jvm`；`application.yml` 新增 `spring.servlet.multipart`（12MB/16MB）、`oa.storage.minio.*` 与 `oa.expense.*`。
- Flyway 升至 **V7**（新增 `V7__init_expense_application.sql`，创建 `biz_expense_apply`、`biz_expense_item`、`biz_expense_invoice` 三表：InnoDB + utf8mb4_0900_ai_ci、3 个唯一键、2 个 `ON DELETE CASCADE` 外键、9 个 CHECK 约束）；OpenAPI 升至 `v0.12.0`，新增 6 个操作（5 个路径，见 §4.21）：`POST /api/v1/expenses/applications`、`GET /api/v1/expenses/applications`、`GET /api/v1/expenses/applications/{id}`、`POST /api/v1/expenses/invoices`、`DELETE /api/v1/expenses/invoices/{id}`、`GET /api/v1/expenses/invoices/{id}/download`；新增按钮权限 `business:expense:list` / `business:expense:create`；新增 BPMN 模板 `processes/expenseFlow.bpmn20.xml`（`${needFinance}` 网关，阈值 `5000.00`，不自动部署）；无种子数据（留 Task10.2）。
- 单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，全量 **190/190 PASS**（新增 `ExpenseAmountCalculatorTest` 6 + `ExpenseInvoiceServiceTest` 10 + `ExpenseApplicationServiceTest` 11 = 27 项；既有 163 项全部回归）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + MinIO `pgsty/minio:RELEASE.2026-08-04T00-00-00Z`，随机端口嵌入式 Tomcat）：全量 `*IT`（11 个测试类）**65/65 PASS**：`ExpenseApplicationHttpIT` **6/6** 新增，既有 10 类 59/59 回归（`LeaveApplicationHttpIT` 5、`FormDefinitionHttpIT` 4、`WorkflowDiagramHttpIT` 3、`WorkflowTrackingHttpIT` 4、`WorkflowQueryHttpIT` 5、`WorkflowExecutionHttpIT` 7、`WorkflowDefinitionHttpIT` 7、`DataPermissionMysqlIT` 12、`PermissionHttpIT` 10、`FlowableIntegrationIT` 2）；既有 7 个含 OpenAPI 断言的 HTTP IT 同步断言 `v0.12.0`；Flyway 自动应用 V7。
- `ExpenseApplicationHttpIT` 覆盖：真实 MinIO 桶 `oa-it-test` 上传/下载/删除对象（PDF/PNG/JPEG 魔数识别、忽略客户端类型、空文件/非法扩展名/魔数不匹配/超 10MB 拒绝、跨用户 404、无权限 403、未认证 401、响应头与字节一致、删除后 `NoSuchKey`、上传/删除操作日志）；小额两明细汇总 2000.50（忽略客户端伪造 `totalAmount`）绑定两发票、流程绑定 `expenseFlow/expenseForm/expense/RUNNING`、变量快照 `needFinance=false`、部门待办、同键幂等重放、已绑定复用 409、他人发票 400、非法日期/类别/三位小数/空明细 400、提交日志；5000.01 解析 `FINANCE` 角色审批人 `needFinance=true` 经部门审批流转 `financeApprove`，恰好 5000.00 部门审批直接结束，停用财务用户后大额提交 400 不落库；流程未部署提交 404 整体回滚且发票仍可复用，部署后同键重试成功；`SELF/DEPT/DEPT_AND_CHILD/ALL` 数据权限列表/详情/已绑定发票下载隔离、状态/打款状态/标题/单号/姓名过滤、分页校验、已绑定不可删 409、未绑定仅上传人、只读零日志；OpenAPI `v0.12.0` 5 路径 6 操作与 Flyway V7 表/唯一键/CASCADE 外键/CHECK 结构契约。
- 清理：测试后 `biz_expense_apply`/`biz_expense_item`/`biz_expense_invoice`、12000 段临时 RBAC、三张工作流追踪表、Flowable 运行/历史表（`EX-%`）、`OA-EX-IT-` 部署、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:*` 键 0 个；MinIO `expense-invoices/` 对象 0 个（保留桶）；`docker compose down` 后 3307/6379/9000/9001/8080/5173 均未监听，命名卷保留（V7 迁移记录与空表保留）。详见 `docs/EXPENSE.md`、`docs/ER.md` §3.17–§3.19。

### 7.15 Task5.5（审批终态回调，无新增接口）

- Flyway 仍为 **V1–V8**（无新增迁移）；OpenAPI 保持 `v0.13.0`（无新增路径/schema）；无新增权限标识与种子数据。
- 单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，全量 **239/239 PASS**（新增 `WorkflowBusinessCallbackListenerTest` 4、`LeaveProcessCallbackHandlerTest` 7、`ExpenseProcessCallbackHandlerTest` 3、`PurchaseProcessCallbackHandlerTest` 3、`SealProcessCallbackHandlerTest` 3 = 20 项；`WorkflowServiceTest` 26 项补充终态事件断言）。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + Flowable 8 + 随机端口 HTTP）：`WorkflowBusinessCallbackHttpIT` **5/5 PASS**，覆盖 §4.24 全部终态映射与年假余额异常回滚重试；全量 `*IT`（13 类）**76/76 PASS**，`*HttpIT`（11 类）**62/62 PASS**；既有 `LeaveApplicationHttpIT` 与 `PurchaseSealApplicationHttpIT` 的最终状态/归档时间断言已同步为 Task5.5 行为。
- 清理：测试后 14000 段临时 RBAC、四业务表、年假余额表、三张工作流追踪表、Flowable 运行/历史/部署表、`sys_oper_log`、`sys_login_log` 均 0 行；Redis `oa:*` 0 个；容器 `docker compose down`，3307/6379/9000/9001/8080/5173 空闲，命名卷保留。详见 `docs/CALLBACK.md`。

### 7.16 Task6.1（审批中心前端：待办卡片流 + 批量列表模式切换）

- 后端无改动：无新增/修改接口、DTO、权限标识或 Flyway 迁移；OpenAPI 保持 `v0.13.0`（仍为 V1–V8）。前端完全复用 §4.16.1 的 `GET /api/v1/workflow/tasks/todo`、§4.15 的 `POST /api/v1/workflow/tasks/{taskId}/approve` 与 `/reject`（请求头 `Idempotency-Key`）以及 `POST /api/v1/workflow/definitions/deploy`。
- 前端实现：新建 `ApprovalCenterView.vue`、`ApprovalCardStream.vue`、`ApprovalBatchTable.vue`、`ApprovalDetails.vue`、`ApprovalPagination.vue`、`approval-presenter.ts` 与 `api/workflow.ts`；`ApprovalCard` 新增 `blur` prop，`ApprovalBatchTable` 新增 `selectable` prop；`approvals/index` 路由由占位页切换为真实审批中心。功能覆盖卡片流/批量列表切换与 `localStorage['oa.approvals.view-mode']` 持久化、筛选防抖与 URL 同步、分页与空页回退、J/K/Enter/Esc/X/Space 键盘交互、批量同意/驳回确认弹窗与串行调用、部分失败结果横幅与 Toast、403 只读态、390px 移动端单列/表格内部滚动、模糊层预算控制。
- 前端验证：`pnpm type-check` 通过；`pnpm test` 5 个测试文件 **37/37 PASS**（新增 3 个测试文件 23 项）；`pnpm build` 通过（`ApprovalCenterView` 分包 JS 36.12 kB / gzip 11.90 kB）；真实后端 + Vite + Edge headless CDP E2E **48/48 PASS**（临时数据 15000 段 RBAC、业务/Flowable 表与 Redis `oa:*` 已清理，容器已 `docker compose down`，临时目录 `.tmp-task61` 已删除）。
- 详细设计与组件索引见 `docs/APPROVAL_CENTER.md`。

### 7.17 Task6.2（审批抽屉：同意/驳回、常用语胶囊、意见输入、转办/加签）

- 后端无改动：无新增/修改接口、DTO、权限标识或 Flyway 迁移；OpenAPI 保持 `v0.13.0`（仍为 V1–V8）。前端复用 §4.16.1 的 `GET /api/v1/workflow/tasks/todo`，以及 §4.15 的 `POST /api/v1/workflow/tasks/{taskId}/approve`、`/reject`（新增可选 `targetNode` 透传）、`/transfer`、`/add-sign`（请求头 `Idempotency-Key`）。
- 前端实现：新增 `ApprovalDrawer.vue`、`approval-actions.ts` 与对应测试；扩展 `api/workflow.ts`（`TaskIdempotencyAction`、`rejectWorkflowTaskApi` 第 4 参数 `targetNode`、`transferWorkflowTaskApi`、`addSignWorkflowTaskApi`、幂等键前缀改为 `web-task-${action}-`）；`ApprovalCardStream`、`ApprovalBatchTable` 新增「办理」按钮与 `handle` 事件；`ApprovalCenterView` 接入抽屉状态、API 调用、同 payload 幂等键复用、成功 Toast 与列表刷新。四模式均支持常用语胶囊（同意 4 / 驳回 4 / 转办 3 / 加签 3 条）、意见输入（≤1000 字）与本地校验；权限缺失模式不渲染，`suspended` 阻塞全部、`delegationState=PENDING` 阻塞转办/加签、`addSignTask` 阻塞转办，无可用模式展示只读态。
- 关键语义：驳回默认终止流程并展示不可恢复警示；选择退回节点时校验必填、≤128、非当前节点并写入 `targetNode`；转办校验正整数且非当前办理人；加签支持空格/中英文逗号/分号/顿号分隔、去重保序、最多 20 人、不能包含操作人自己或当前办理人，后端 `pendingUserIds` 含原办理人（加签 2 人后待共同同意 3 人、列表标签「加签待 3 人」）。
- 前端验证：`vue-tsc -b` 通过；`vitest run` 7 个测试文件 **48/48 PASS**（新增 `approval-actions.spec.ts` 3 项、`ApprovalDrawer.spec.ts` 6 项，`ApprovalCenterView.spec.ts` 10→12 项，更新 `approval-presenter.spec.ts` 幂等键断言）；`vite build` 通过（`ApprovalCenterView` 分包 JS 58.88 kB / gzip 18.33 kB）。
- 真实环境 E2E（`oa-boot` jar + MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP）：**41/41 PASS**（临时 16000 段 RBAC 与 5 条请假待办，验证后全部清理）——同意完成流程且业务单 `APPROVED`、驳回终止且业务单 `REJECTED`、转办给只读用户且目标待办出现/只读抽屉无表单、加签 2 人去重预览与后端 3 名未同意参与人、4 天请假同意进入 `gmApprove` 后退回 `deptApprove` 重新生成待办且业务单保持 `RUNNING`、浅色/暗色抽屉模糊层 7/8（≤8）、390px 抽屉全屏且无横向溢出、reduced-motion 令牌 `0.01ms`、无控制台错误。
- 清理：16000 段临时 RBAC、业务表、Flowable 运行/历史/部署表、日志表与 Redis `oa:*` 均为 0；临时后端/Vite/Edge 已停止；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；临时目录 `.tmp-task62` 已删除。详细设计与组件索引见 `docs/APPROVAL_CENTER.md`。

### 7.18 Task6.3（流程时间线与 SVG 玻璃胶囊节点图：前端接入 §4.18 只读查询）

- 后端无改动：无新增/修改接口、DTO、权限标识或 Flyway 迁移；OpenAPI 保持 `v0.13.0`（仍为 V1–V8），复用 §4.18 的 `GET /api/v1/workflow/instances/{processInstanceId}/diagram` 与 `/transitions`（权限 `workflow:instance:diagram`，只读不写操作日志）。
- 前端实现：扩展 `api/workflow.ts`/`api/index.ts`（`WorkflowDiagram`、`DiagramNode`、`DiagramEdge`、`WorkflowTransitions`、`TransitionRecord` 等类型与 `getWorkflowDiagramApi`、`getWorkflowTransitionsApi`，透传 `AbortSignal`）；新增 `approval-flow.ts`（状态/动作/结果映射与降级、耗时格式化、标签截断、节点/连线文案、Kahn 拓扑分层与环/回边兜底布局、已到达节点统计）；新增 `WorkflowNodeGraph.vue`（纯 SVG 玻璃胶囊节点图：156×58 胶囊、渐变高光/rim/`color-mix()` 状态色、活动脉冲环及 reduced-motion 降级、自绘图标、Bézier 实线/虚线箭头、条件/默认分支标签、横向滚动 `data-lenis-prevent`、活动节点自动滚入视口、图例、活动摘要与进度、`<title>`/`aria-label`、空态）；新增 `WorkflowTimeline.vue`（按升序渲染动作图标/色调、结果标签、节点名兜底、操作人/目标用户/退回节点标签、评论与空态）；新增 `ApprovalFlowPanel.vue`（`workflow:instance:diagram` 权限门控且无权限不发请求、并行加载与独立骨架/错误重试、403/404 文案、节点图/时间线 Tab 点击与左右方向键切换聚焦、折叠不重发请求、切换实例/关闭/卸载 abort）；修改 `ApprovalDrawer.vue`（`canViewFlow` prop 默认 `false`、正文顶部挂载轨迹面板、桌面宽由 480px 调整为 560px）与 `ApprovalCenterView.vue`（计算 `canViewFlow` 并传入）。
- 关键口径：流程轨迹不暴露 BPMN 工程图，全部使用 `var()`/`color-mix()`/`transparent` 令牌色，不硬编码颜色/圆角/动效时长；未新增 CSS `backdrop-filter`，Task6.3 实测同屏可见模糊元素 5（390px 下 4，≤8）；无权限用户显示 `workflow:instance:diagram` 授权提示且对 diagram/transitions 请求数为 0；非活动节点/未知动作/未知状态均做中性降级；时间线严格保持后端升序，不按前端重排。
- 前端验证：`vue-tsc -b` 通过；`vitest run` 11 个测试文件 **72/72 PASS**（新增 `approval-flow.spec.ts` 7、`WorkflowNodeGraph.spec.ts` 4、`WorkflowTimeline.spec.ts` 3、`ApprovalFlowPanel.spec.ts` 7；`ApprovalDrawer.spec.ts` 6→7、`ApprovalCenterView.spec.ts` 12→14）；`vite build` 通过（`ApprovalCenterView` 分包 JS 85.37 kB / gzip 26.32 kB，CSS 56.96 kB / gzip 7.79 kB）。
- 真实环境 E2E（`oa-boot` jar + MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP，临时 16000 段 RBAC、部署 `leaveFlow` 与 2 条请假申请）：**9/9 场景组 PASS（全部断言通过）**——部门负责人浅色节点图初始态（5 节点/5 连线、`start=COMPLETED`、`deptApprove=ACTIVE`、其余 `NOT_STARTED`、仅 `flowStartToDept=TAKEN`、条件标签 `days > 3` 与「默认分支」、meta 2/5 与 v1、抽屉宽 560、图宽 1044/视口 490、`data-lenis-prevent`、仅 2 个轨迹请求）；折叠/展开不重发请求；Tab 方向键切换聚焦；UI 同意后待办移除、总经理暗色节点图 4/5（`start/deptApprove/daysGateway=COMPLETED`、`gmApprove=ACTIVE`、`end=NOT_STARTED`，3 条连线 `TAKEN`，首屏自动滚动至活动节点完整可见，时间线 2 条含操作人 16002 与评论）；UI 退回 `deptApprove` 后部门重开（`deptApprove=ACTIVE`、`gmApprove=TERMINATED`，时间线 3 条 `START→APPROVE→REJECT` 含「退回至 部门负责人审批」与评论）；只读账号（无 `workflow:instance:diagram`）显示授权提示、无 Tab/图、轨迹请求 0；390px 抽屉全屏宽 390 无页面横向溢出，节点图视口 330 可横向滚动（`scrollLeft` 147→714）且活动节点自动入视口，`prefers-reduced-motion` 下脉冲动画 `none`，可见模糊元素 5/4（≤8），全程 0 运行时异常、0 `console.error`。
- 环境/清理备注：重跑 E2E 前若需重置 Flowable 状态，需停后端后删除旧部署缓存或清理 Flowable 运行/历史/部署数据；若 Flowable 元数据表缺失会导致启动重建表，恢复时清理非元数据表（保留 `ACT_GE_PROPERTY`/`ACT_ID_PROPERTY`）即可正常启动；Edge headless 需按 9333 端口对应 PID 执行 `taskkill /pid <pid> /T /F` 回收整棵进程树。验证后已清理 16000 段 RBAC 六表、`biz_leave_apply*`/`leave_balance`/`biz_approval_record`/`wf_process_variable`/`wf_business_binding`、Flowable 运行/历史/部署数据（43 张非元数据表）与 `sys_oper_log`/`sys_login_log`，重启后端 `/api/v1/health` 200 后再停止；Redis `oa:*`/DBSIZE 为 0；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；临时目录 `.tmp-task63` 已删除。详细设计与组件索引见 `docs/APPROVAL_CENTER.md` §5.6。

### 7.19 Task6.4（发起申请动态表单页：分步渐进披露，复用 §4.20–§4.23 提交接口）

- 后端无改动：无新增/修改接口、DTO、权限标识或 Flyway 迁移；OpenAPI 保持 `v0.13.0`（仍为 V1–V8），前端直接对接既有业务提交接口：`POST /api/v1/leave/applications`、`/api/v1/expenses/applications`、`/api/v1/purchases/applications`、`/api/v1/seals/applications`，请求头携带 `Idempotency-Key`。
- 前端实现：新增 `api/applications.ts` 并在 `api/index.ts` 导出（`ApplicationType`、四类 payload/明细/详情摘要/提交响应、`createApplicationIdempotencyKey`、`submitApplicationApi`）；新增 `components/applications/application-forms.ts`（四类 schema/步骤定义/选项/工作日估算与日期校验/明细校验与合计/payload 组装/核对摘要/审批路径预览/摘要指标/字段计数）、`ApplicationItemsEditor.vue`（报销/采购明细 1–50 条、逐行错误、实时合计与采购行小计）、`ApplicationReview.vue`（分组摘要与修改入口）；新增 `views/ApplicationStartView.vue` 并映射到 `applications/index`（`forms/index` 仍为 `DynamicFormLabView.vue`）；`DynamicFormRenderer.vue` 向后兼容新增 `fieldKeys?: string[]`（仅渲染/校验当前步骤字段但保留完整内部值）与 `hideHeader?: boolean`。
- 渐进披露口径：四步为「选择类型 → 填写主信息 → 明细/补充 → 确认提交」；请假 `handoverRemark` 仅在年假/病假/婚假/产假/丧假展示（调休/事假隐藏）；用印 `contractAmount` 仅在公章/合同章/财务章/法人章展示，`counterparty` 仅在公章/合同章展示（人事章/其他隐藏并从 payload 省略）；步骤级与条件级隐藏字段均不进前端 payload；隐藏条件字段不进入核对摘要。报销明细 1–50 条、单条 ≤¥1,000,000.00、合计 ≤¥9,999,999.99；采购行金额=数量×单价（最多两位小数、单行 ≤¥1,000,000.00、整单 ≤¥9,999,999.99）；用印份数 1–100、日期不早于当天、合同金额 0–¥9,999,999.99（空按 0）。
- 交互与幂等：类型卡片受 `business:<type>:create` 门控（无权限禁用并显示告警/权限清单）；右侧单张玻璃摘要卡片实时展示申请人/部门、步骤、字段披露数、关键指标与审批路径预览；核对页可返回修改；提交按 `JSON.stringify({type,payload})` 生成签名，失败重试沿用同一 `web-apply-<type>-<uuid>` 幂等键，内容变化后换新键；成功页展示申请单号、状态、天数/合计金额/合同金额、流程名、归档编号与幂等重放标记；失败保留输入与核对页。
- 前端验证：`vue-tsc -b --force` 通过；`vitest run` 13 个测试文件 **87/87 PASS**（新增 `application-forms.spec.ts` 9、`ApplicationStartView.spec.ts` 5，`DynamicFormRenderer.spec.ts` 4→5）；`vite build` 通过。
- 真实环境 E2E（MySQL 8.4.13 + Redis 7.4.12 + `oa-boot` jar + Vite + Edge headless CDP，临时 17000 段 RBAC、角色、菜单与 2026 年假余额，部署四条流程）：**全部场景 PASS、0 运行时异常/0 console.error**——`t64_noperm` 显示 `no-permission-alert` 且 4 张类型卡禁用；`t64_applicant` 显示申请人「谢雨峰」；请假（事假 1 天，`LV-20261224-C3A08474`）、报销（2 条明细 ¥200.50，`EX-20261224-86A851EB`）、采购（2 台 × ¥1,999.50 = ¥3,999.00，`PO-20261224-3D3C179A`）、用印（合同章切人事章后合同金额/相对方隐藏、备注保留、摘要 6/8 字段，`SL-20261224-CA1AF0C3`，合同金额 ¥0.00，归档编号 `ARC-SL-20261224-CA1AF0C3`）均展示「审批中/首次提交」；核对后数据库核对 4 条业务主表 `RUNNING` 且 `process_instance_id` 非空，报销明细 2 条、采购明细 1 条，`ACT_RE_PROCDEF=4`、`ACT_RU_TASK=4`（均为 `deptApprove`）、`ACT_HI_PROCINST=4`；390px 页面横向溢出差值 0 且表单控件宽 332px；暗色主题 `data-theme=dark` 生效。
- 清理：测试后 17000 段 RBAC 六表、`leave_balance`、四类业务主/明细/发票表、三张工作流追踪表、`sys_oper_log`/`sys_login_log` 均为 0 行；Flowable 非元数据表（37 张）清空且保留 `ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 元数据 8 行；重启后端 `GET /api/v1/health` 200 后再停止；Redis `oa:*` 键 0 个；`docker compose down` 后 3307/6379/8080/5173/9333 均空闲；临时目录 `.tmp-task64` 已删除。详细设计与组件索引见 `docs/APPLICATION_START.md`。

### 7.20 Task6.5（SSE 通知 + Dynamic Island 实时提醒）

- 后端接口：新增 `GET /api/v1/notifications/stream`（§4.25），OpenAPI 升至 `v0.14.0`，无新增 Flyway 迁移（仍 V1–V8）；`WorkflowService` 在事务提交后发布 11 类工作流通知事件，幂等重放/noop 不重复、异常仅记日志不影响已提交审批；`RealtimeNotificationHub` 提供每用户 SSE 连接、50 条/2 分钟回放缓冲、20 秒心跳、单用户最多 5 连接；`SecurityConfig` 放行 `DispatcherType.ASYNC`。
- 前端实现：新增 `api/notifications.ts`（SSE 增量解析/载荷解析/相对时间）、`api/notificationStream.ts`（fetch 流 + Bearer、401 单次刷新、`Last-Event-ID`、心跳看门狗、指数退避、`online` 恢复与立即重连）、`stores/notifications.ts`（当前会话最多 50 条、未读计数、Dynamic Island Toast、动作跳转、登出/切账号 `reset()` 并 `toast.clear()` 防串账号）；`AppShell.vue` 增加顶栏通知铃铛/未读 badge/通知面板/连接横幅/立即重连/全部已读/外部点击与 Esc；`CommandPalette.vue` 增加「打开实时通知」；`ToastIsland.vue` 增加 `data-testid` 与通知 ID 属性。
- 接口语义：事件 `connected`/`notification`/`heartbeat`；通知 ID 为 `ntf-<seq>`；`actionUrl` 统一 `/approvals`；订阅仅要求有效 Bearer，任意启用用户均可订阅本人通知；通知不持久化，服务重启或超过 2 分钟回放窗口后历史通知不补发，持久化消息中心（`msg_message`）不在 Task7.1 范围、留后续任务。
- 后端验证：`.\mvnw.cmd clean verify` → 7 模块 BUILD SUCCESS，单元测试 **250/250 PASS**（新增 `RealtimeNotificationHubTest` 6 + `WorkflowNotificationListenerTest` 5，`WorkflowServiceTest` 26 项）；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT` **76/76 PASS**（13 个测试类；9 个 HTTP IT 的 15 处版本断言同步 `v0.14.0`）；重新打包 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境验证：SSE API 级端到端 **18/18 PASS**（未登录 401、3 条长连接响应头与 `connected` 载荷、11 类通知场景、`Last-Event-ID` 回放、真实心跳、关闭无异常）；Edge headless CDP 真浏览器主场景 **14/14 PASS**（经 Vite 代理 `connected`、空态、新待办 Toast/未读 badge/标已读并跳转 `/approvals`、催办警告色与累计/全部已读、抄送跳转、命令面板「打开实时通知」+Esc、暗色面板实色、390×844 无横向溢出、登出/切账号旧 Toast 与通知清空、0 异常/0 `console.error`/0 API 4xx-5xx）；断线重连专项 **3/3 PASS**（停后端进入 `reconnecting` 与横幅/立即重连、新随机 JWT 密钥重启后经 401 刷新恢复 `connected`、重连后新抄送实时到达）。
- 前端验证：`vue-tsc -b --force` 通过；`vitest run` 16 个测试文件 **107/107 PASS**（原 87 + 新增 20 项）；`vite build` 通过。
- 清理：临时后端/Vite/Edge 已停止；MySQL 18000–18999 段 RBAC 临时数据、业务表、`wf_process_variable`/`wf_business_binding`、Flowable 非元数据表均清空，`ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 元数据 8 行保留，`sys_oper_log`/`sys_login_log` 0 行；Redis `DBSIZE=0`；`docker compose down` 后 3307/6379/9000/9001/8080/5173/9333 均空闲，命名卷保留；临时目录 `.tmp-task65` 已删除。详细设计与前端说明见 `docs/NOTIFICATIONS.md`。

### 7.21 Task7.1（公告通知与已读/未读统计）

- Flyway 升至 **V9**（`V9__init_announcement.sql`：`cms_notice` 公告主表 + `cms_notice_read` 已读回执表，InnoDB + utf8mb4_0900_ai_ci，唯一键 `notice_no` / `(notice_id, user_id)`、阅读排序/发布人/时间索引、已读外键 `ON DELETE CASCADE`、公告状态/分类/优先级/置顶/删除/长度/发布时间 CHECK 约束）；OpenAPI 升至 `v0.15.0`，新增 13 个接口（见 §4.26）与 7 个按钮权限 `collaboration:announcement:{list,manage,create,update,publish,delete,stats}`；不新增菜单/权限种子（留 Task10.2），不创建 `msg_message` 持久化消息中心表。
- 后端实现：新增 `oa-collaboration` 公告实体/Mapper/XML/DTO/事件/服务（`AnnouncementServiceTest` 19 项）、`oa-boot` 控制器（`AnnouncementController`、`SaveAnnouncementRequest`、`WithdrawAnnouncementRequest`）、`AnnouncementNotificationListener`（5 项单测）与 `AnnouncementPublishedEvent` 事务提交后 SSE 投递（`ANNOUNCEMENT_PUBLISHED`，`actionLabel=查看公告`，`actionUrl=/announcements`，排除发布操作人）；写操作均记 `@OperationLog` 模块“公告管理”（新建草稿/编辑草稿/发布公告/下架公告/删除公告草稿），读接口不记日志；草稿/已下架详情与统计受权限与状态保护；所有服务端写入时间统一秒精度，保证已读回执首次返回值与后续查询一致。
- 后端验证：`.\mvnw.cmd clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **274/274 PASS**（含新增 `AnnouncementServiceTest` 19、`AnnouncementNotificationListenerTest` 5、`GlobalExceptionHandlerTest` 6（新增 1 项异步断连用例）），重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（14 个测试类）**80/80 PASS**（`AnnouncementHttpIT` 4 + 既有 13 类 76/76：`*HttpIT` 12 类 66/66、`DataPermissionMysqlIT` 12、`FlowableIntegrationIT` 2）；9 个既有 HTTP IT 的 15 处 OpenAPI 版本断言由 `v0.14.0` 同步至 `v0.15.0`。
- `AnnouncementHttpIT` 覆盖：OpenAPI `v0.15.0` 与 Flyway V9 结构契约；草稿创建/编辑/发布/下架/删除全生命周期、`noticeNo` 格式、发布人自动已读、阅读列表置顶优先/已读筛选/关键词/分页、详情对普通读者隐藏草稿与已下架、标记已读幂等与时间一致、一键已读、概览统计、管理列表与统计口径（接收人=启用未删用户、已读率两位小数）、接收人筛选/关键词/分页、状态冲突 `409/40900`、无权限 `403/40300` 不写日志、未认证 `401/40100`、参数校验 `400/40001`、操作日志字段、发布后 SSE 通知事件与接收人解析。
- 前端实现：新增 `api/announcements.ts`（完整类型 + 13 个 API 函数、`ALL`/空筛选省略、下架原因可选、`AbortSignal` 透传）、`components/announcements/announcement-presenter.ts`（权限/枚举/文案/tone/时间/已读率/表单验证与 payload/错误判定）、`AnnouncementPagination.vue`、`AnnouncementDetailModal.vue`、`AnnouncementEditorModal.vue`、`AnnouncementStatsModal.vue`、`views/AnnouncementCenterView.vue`（阅读端公告中心 + 管理端双视图：概览卡、已读筛选/分页、打开未读自动已读、一键全部已读、新建/编辑/发布/下架/删除确认、已读统计与接收人筛选分页、SSE 公告 Toast 动作跳转 `/announcements`、无权限空态、错误重试、骨架、390px 响应式与暗色令牌、`prefers-reduced-motion`）；`api/index.ts` 导出公告 API/类型；`router/menuRegistry.ts` 将 `collaboration/index` 与 `announcements/index` 映射至公告中心；`layouts/navigation.ts` 增加 `Megaphone` 图标映射。
- 前端回归修复（真实浏览器发现）：`ToastIsland.vue` 关闭/展开/动作按钮改为按事件所属的 `data-toast-id` 查找 toast，避免退出动画期间再次点击或队列切换时 `current` 为空/已指向下一条导致 `TypeError` 或误关闭新通知；`GlobalExceptionHandler` 新增 `AsyncRequestNotUsableException` 处理器并记 debug 日志，避免浏览器刷新/离开页面断开 SSE 后尝试向 `text/event-stream` 响应写 JSON 产生 ERROR 噪声。
- 前端验证：`pnpm type-check`（`vue-tsc -b`）通过；`pnpm test` 19 个测试文件 **132/132 PASS**（原 107 + `api/__tests__/announcements.spec.ts` 4 + `announcement-presenter.spec.ts` 6 + `AnnouncementCenterView.spec.ts` 15 = 25 项）；`pnpm build` 通过（`AnnouncementCenterView` 懒加载分包 JS 52.32 KB、CSS 29.51 KB）。
- 真实环境 E2E（`oa-boot-0.1.0-SNAPSHOT.jar` + JDK 25 + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite + Edge headless CDP，临时 19100–19199 段 RBAC 与 3 个账号、16 张截图）：**60/60 断言 PASS、0 未捕获异常、0 `console.error`、0 浏览器错误日志、0 API 4xx/5xx**。覆盖经理登录落地公告中心、空态、新建弹窗本地校验、创建草稿、管理列表草稿状态/置顶/重要、编辑回填与保存、发布确认/接收人 3/已读 1/已读率 33.33%、统计弹窗总数/已读/未读/已读率与接收人筛选（未读 2 行、关键词命中 1 人）、读者 1 仅阅读视图与打开未读自动已读/概览刷新、读者 2 一键已读、经理 API 创建并发布紧急公告触发读者 2 实时 SSE Toast（标题/「新公告」/「查看公告」）、点击 Toast 跳转 `/announcements` 并刷新可见 2 条已发布公告（紧急未读）、经理下架填写原因与状态/动作校验、经理创建并删除临时草稿、读者全部已读后经理端统计更新为 100.00%、390×844 暗色主题 `data-theme=dark` 下管理/阅读/统计弹窗/编辑弹窗无横向溢出且截图通过、桌面与移动端真实点击均验证面板可见性。
- 清理：临时后端/Vite/Edge 已停止；19100–19199 段 E2E RBAC、`cms_notice`/`cms_notice_read`、`sys_oper_log` 模块“公告管理”、`sys_login_log` 临时账号、19000–19099 后端 IT 数据均已清理；最终执行 `docker compose down`（保留命名卷），确认 3307/6379/9000/9001/8080/5173/9333 端口空闲；删除 `.tmp-task71/`、`announcement-it.log` 等临时文件。完整设计与前端说明见 `docs/ANNOUNCEMENTS.md`。

### 7.22 Task7.2（会议室预约与时间冲突校验）

- Flyway 升至 **V10**（`V10__init_meeting_booking.sql`：`meeting_room` 会议室主表 + `meeting_booking` 预约记录表，InnoDB + utf8mb4_0900_ai_ci；唯一键 `uk_meeting_room_name`/`uk_meeting_booking_no`，`room_id` 外键 `fk_meeting_booking_room`，容量/状态/长度/时间/参会人数/取消一致性 CHECK，`idx_meeting_room_status` 与 3 个预约查询索引）；OpenAPI 升至 `v0.16.0`，新增 10 个接口（§4.27）与 6 个按钮权限 `collaboration:meeting:{room:list,room:manage,booking:list,booking:manage,booking:create,booking:cancel}`；不新增菜单/权限种子（留 Task10.2）。
- 后端实现：`oa-collaboration` 新增 `meeting` 包（实体/DTO/Mapper/XML/`MeetingConstants`/`MeetingRoomService`/`MeetingBookingService`）；`oa-boot` 新增 `MeetingRoomController`（6 接口）、`MeetingBookingController`（4 接口）与 3 个请求 DTO；写操作记 `@OperationLog` 模块“会议室管理”/“会议室预约”，读接口不记日志；10 个既有 `*HttpIT` 的 17 处版本断言同步至 `v0.16.0`。
- 关键并发修复：`MeetingBookingMapper.xml#selectConflictingBooking` 末尾追加 `FOR UPDATE`，配合创建事务中的 `selectRoomByIdForUpdate` 会议室行锁，在 MySQL REPEATABLE READ 下阻止两个并发事务同时判定无冲突后双写入；相邻端点允许、已取消不占用、停用不可新预约、单次最长 12 小时。
- 后端验证：`.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **289/289 PASS**（新增 `MeetingServiceTest` 15）；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（15 个测试类）**84/84 PASS**（新增 `MeetingRoomHttpIT` 4/4，既有 14 类 80/80）；重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- `MeetingRoomHttpIT` 覆盖：OpenAPI `v0.16.0` 与 Flyway V10 结构契约；会议室新建/列表/管理端/详情/更新与停用/启用/重复名称 `409/40900`/权限 `403/40300` 不写日志/参数校验 `400/40001`；预约创建编号格式与预约人快照、时间重叠 `409/40900`、相邻端点允许、取消与释放时段、重复取消幂等、停用会议室不可预约、参会人数超容量、超过 12 小时、开始时间早于当前、`scope=MINE/ALL` 隔离与 `booking:manage` 校验、关键词/状态/日期筛选分页、他人详情与取消越权 `403/40300`、操作日志字段。
- 前端实现：新增 `api/meetings.ts`（类型 + 10 个 API 函数、`AbortSignal`、空筛选/`ALL` 省略）、`components/meetings/meeting-presenter.ts`（权限/枚举/格式化/校验/payload/错误判定）、`MeetingPagination.vue`、`MeetingBookingModal.vue`、`MeetingRoomModal.vue`、`views/MeetingRoomView.vue`（预约会议室 / 我的预约 / 管理三页签；关键字查询重置、按日期刷新占用、冲突错误横幅保留表单、详情与取消原因、管理端全部会议室新建/编辑/快捷启停与全部预约筛选/取消；无权限空态、骨架、失败重试、390px 无横向溢出、暗色令牌）；`api/index.ts` 导出会议 API；`router/menuRegistry.ts` 映射 `meetings/index`、`meeting-rooms/index`；`layouts/navigation.ts` 增加 `CalendarDays` 图标。
- 真实浏览器回归修复：`meeting-presenter.ts` 中 `RoomFormState.capacity`、`RoomFormState.sortOrder`、`BookingFormState.attendeeCount` 改为 `string | number` 并在校验时 `String(... ?? '').trim()`，修复 `<input type="number">` 的 Vue `v-model` 自动转 number 后调用 `.trim()` 抛出 `TypeError` 的真实缺陷；`meeting-presenter.spec.ts` 增加对应回归用例。
- 前端验证：`pnpm type-check` 通过；`pnpm test` 21 个测试文件 **152/152 PASS**（新增 `MeetingRoomView.spec.ts` 9 项、`meeting-presenter.spec.ts` 11 项含数字兼容回归）；`pnpm build` 通过（`MeetingRoomView` 分包 JS 56.76 kB / gzip 14.59 kB）。
- 真实环境 E2E（`oa-boot-0.1.0-SNAPSHOT.jar` + JDK 25 + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite 5173 + Edge headless CDP，临时 19300–19399 段 RBAC/账号/会议室与 13 张临时截图后删除）：**19/19 步骤 PASS**、pageErrors=0、唯一 consoleError 为预期 409 网络日志、无其他 API 4xx/5xx。覆盖预约人甲创建 09:00–10:00、09:30–10:30 冲突返回 409 且弹窗红色横幅可见并保留标题/表单、改 10:00–11:00 相邻时段成功、我的预约筛选/重置/详情/取消（原因「会议改期」）与取消后释放时段、日期切换刷新占用为空、会议管理员 3 页签/全部预约筛选/取消他人、新建/编辑「竹影会议室」并快捷停用/启用、仅菜单无功能权限账号空态且无页签、390×844 无横向溢出、暗色主题令牌生效。
- 清理：临时后端/Vite/Edge 已停止；19300–19399 段 RBAC（用户/角色/菜单/部门及关联）、`meeting_booking`、`meeting_room`、`sys_oper_log`（E2E 用户/会议室）、`sys_login_log` 临时账号均清理为 0；Redis `oa:auth:*` 28 键删除；`docker compose --env-file .env down`（命名卷保留）后 3307/6379/9000/9001/8080/5173/9333 空闲；删除 `.tmp-task72/`、`meeting-it.log`。完整设计与前端说明见 `docs/MEETING_ROOMS.md`。

### 7.23 Task7.3（考勤与年假统计）

- Flyway 升至 **V11**（`V11__init_attendance_record.sql`：`attendance_record` 考勤日记录表，InnoDB + utf8mb4_0900_ai_ci；唯一键 `uk_attendance_record_user_date(user_id, attendance_date)`、索引 `idx_attendance_record_date_status`/`idx_attendance_record_dept_date`、状态/来源/日期/时间顺序/迟到早退工时上限 CHECK）；OpenAPI 升至 `v0.17.0`，新增 9 个接口（§4.28）与 4 个按钮权限 `business:attendance:{list,clock,manage,annual:stats}`；不新增菜单/权限种子（留 Task10.2）。
- 后端实现：`oa-business` 新增 `attendance` 包（`AttendanceConfiguration`/`AttendanceProperties`、实体/Mapper/XML/DTO/`AttendanceService`）；`oa-boot` 新增 `AttendanceController`（9 接口）与 `SaveAttendanceRecordRequest`；11 个既有 `*HttpIT` 的 OpenAPI 版本断言由 `v0.16.0` 同步至 `v0.17.0`；写操作记 `@OperationLog` 模块“考勤管理”（上班打卡 CREATE、下班打卡 UPDATE、补录考勤记录 UPDATE），读接口不记日志。
- 关键安全修复：管理端补录/修正新增目标员工数据范围校验 `canManageEmployee(scope, targetUserId, targetDeptId)`，按 `ALL/SELF/DEPT/DEPT_AND_CHILD/NONE` 判定，越权返回 `403/40300` 且不落库；`AttendanceServiceTest` 新增 `saveManualRecordRejectsTargetOutsideDataScope`（16 项），`AttendanceHttpIT` 新增部门范围账号越权补录他人 `403` 断言。
- 后端验证：`.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **305/305 PASS**（新增 `AttendanceServiceTest` 16 项）；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（16 个测试类）**88/88 PASS**（`AttendanceHttpIT` 4/4 + 既有 15 类 84/84）；重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- `AttendanceHttpIT` 覆盖：OpenAPI `v0.17.0` 与 Flyway V11 结构契约；员工上班打卡（迟到/正常）、重复打卡 `409/40900`、下班打卡（早退/工时/状态优先级）、未上班打卡 `409`、本人月视图与月份校验；管理员补录（迟到/早退/工时/备注 trim）、同用户日期 upsert 保留 ID 与覆盖为 MANUAL、无时间状态（请假/休息/缺勤）、未来日期/缺上班时间/跨日/下班早于上班/非法状态/超长备注 `400`、员工不存在 `404`、无权限 `403`、**数据范围越权补录 `403`**；记录分页筛选/排序/分页/非法参数；员工选项数据范围；月度汇总（要求工作日、出勤率、缺记录、人员数）；个人年假（已初始化/未初始化默认额度、状态计数、12 月分布、申请明细）与全员年假统计（汇总/筛选/分页/数据范围/年份校验）。
- 前端实现：新增 `api/attendance.ts`（完整类型 + 9 个 API 函数、`AbortSignal`、空筛选/`ALL` 省略）、`components/attendance/attendance-presenter.ts`（权限/限额/枚举/月份日期工具/格式化/年假条宽度/表单校验与 payload/错误判定）、`AttendancePagination.vue`、`AttendanceRecordModal.vue`、`views/AttendanceView.vue`（我的考勤 / 考勤管理 / 年假统计三权限页签；今日打卡卡、月份切换、管理筛选/重置/分页/补录修正、个人年假余额+12 月使用条+申请明细、全员年假汇总与员工分页；无权限空态、390px 与暗色令牌、`AbortController` 防竞态）；`api/index.ts` 导出考勤 API；`router/menuRegistry.ts` 映射 `attendance/index`、`attendance-records/index`；`layouts/navigation.ts` 增加 `Clock3` 图标。
- 前端验证：`pnpm type-check` 通过；`pnpm test` 23 个测试文件 **176/176 PASS**（新增 `attendance-presenter.spec.ts` 11 项、`AttendanceView.spec.ts` 13 项）；`pnpm build` 通过（`AttendanceView` 分包 JS 54.38 kB / gzip 14.32 kB）。
- 真实环境 E2E（`oa-boot-0.1.0-SNAPSHOT.jar` + JDK 25 + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite 5173 + Edge headless CDP，临时 19500–19599 段 RBAC/账号/考勤/年假与截图后删除）：**49/49 PASS**、pageErrors=0、consoleErrors=0、browserLogErrors=0、非 2xx/3xx API=0（考勤 API 真实请求 40 次）。覆盖管理员三页签/初始未打卡/上班打卡 15:48 迟到 Toast/下班打卡/管理记录与月度汇总/补录空表单校验/补录员工甲 2026-12-03 LATE 09:12–18:05/修正回填并锁定员工日期/改为 NORMAL 09:00–18:00 备注/补录员工乙 ABSENT/筛选与重置/个人年假 12.0 天与 12 条月度条/全员年假汇总（4 人、总额度 35.0、已用 6.5、冻结 1.0、可用 27.5、使用率 18.57%）/2025 年默认额度 5.0 与使用率 0.00%/关键词筛选员工甲 35.00%/390×844 暗色 mine、manage、modal、annual 无横向溢出且弹窗完整在视口内/员工仅两页签、打卡、个人年假 5.5 天与 3 月 2.0、8 月 1.5 及 4 条明细/无权限账号空态且零考勤请求。
- E2E 排障记录：复用同一 Edge `--user-data-dir` 曾导致无权限账号页面动态 import `AttendanceView.vue` 的请求无响应（路由停留在 `/dashboard`、无控制台错误）；清理 Edge profile 后复测通过，确认为浏览器本地缓存/连接环境问题而非产品缺陷；E2E 脚本已改为每次运行前重建 profile，并在登录前清空 `localStorage`。
- 清理：临时后端/Vite/Edge 已停止；19500–19599 段 E2E RBAC/账号/菜单/关联、`attendance_record`、`leave_balance`、`biz_leave_apply`（`LV-E2E-ATT-%`）、考勤操作日志与临时登录日志清理为 0；Redis `oa:auth:*` 清理；`docker compose --env-file .env down`（命名卷保留）后 3307/6379/9000/9001/8080/5173/9333 空闲；删除 `.tmp-task73/`、`attendance-it.log`、`backend-verify-7.3.log`。完整设计与前端说明见 `docs/ATTENDANCE.md`。

### 7.24 Task7.4（文件中心与考勤 Excel 导入导出）

- Flyway 升至 **V12**（`V12__init_sys_file.sql`：`sys_file` 文件中心元数据表，InnoDB + utf8mb4_0900_ai_ci；唯一键 `uk_sys_file_object_key`、上传人/部门/分类/时间索引、大小/分类/软删/SHA-256 长度 CHECK）；OpenAPI 升至 `v0.18.0`，新增 8 个接口（§4.29：文件中心 4 + 考勤 Excel 4）与权限 `collaboration:file:{list,upload,download,delete,manage}`（`business:attendance:manage/annual:stats` 复用既有）；不新增菜单/权限种子（留 Task10.2）。
- 后端实现：`oa-collaboration` 新增 `file` 包（`FileConfiguration`/`FileProperties`、`SysFile`、`SysFileMapper`/XML、`FileScope`/`FileUploadCommand`/`FileDownload`/`FileView`/`FileUserProfile`、`FileCenterService`、`FileObjectStorage` 接口）；`oa-boot` 新增 `MinioFileObjectStorage`（复用 `oa.storage.minio.*` 与默认桶 `oa-files`，惰性建客户端/确保桶，`NoSuchKey` → 404、其他异常 → 50000）、`FileCenterController`（4 接口，上传/删除记“文件中心”操作日志）；`oa-business` 新增 `AttendanceExcelService` 与 `AttendanceImportResult/AttendanceImportError`（EasyExcel 4.0.3，`backend/pom.xml` 与 `oa-business/pom.xml` 引入依赖），`AttendanceService` 抽出 `validateManualRecord`/`buildManualRecord`/`exportRecords`/`exportAnnualLeaveStats` 并新增导出上限 5000；`AttendanceExcelController`（4 接口：模板/导入/记录导出/年假导出，均按数据范围，导入/导出记“考勤管理”日志）；`application.yml` multipart 上限调至 22MB/26MB、新增 `oa.file.max-size-mb=20` 与白名单；12 个既有 `*HttpIT` 的 OpenAPI 版本断言同步 `v0.18.0`。
- 关键缺陷修复（真实浏览器 E2E 发现）：
  1. **PDF/二进制下载挂起**：浏览器 `fetch` 对携带 `Content-Disposition: attachment`（即使改为 `inline`）的 PDF 响应会进入下载流程，请求永不 resolve；`FileCenterController#download` 改为不返回 `Content-Disposition`（保留真实 Content-Type + `Content-Length` + `X-Content-Type-Options: nosniff`），前端通过 `apiDownload` 取 Blob 后按文件列表 `originalName` 触发保存；`FileCenterHttpIT` 同步断言响应无 `Content-Disposition`。
  2. **SSE 连接占满导致列表请求排队**：多次整页登录/跳转后，Edge 往返缓存中的旧文档未释放 `/api/v1/notifications/stream` 长连接，同域 6 个 HTTP/1.1 连接被占满，下一次 `GET /api/v1/files` 挂起超时；`AppShell.vue` 增加 `pagehide` 主动 `notificationStore.stop(true)`、`pageshow(persisted)` 重新 `start()`，复测连续 4 次登录切换全部正常加载。
- `FileCenterServiceTest` **9/9** + `AttendanceExcelServiceTest` **10/10**：覆盖文件上传校验/文件名清洗/白名单/大小/分类/备注/对象键与 SHA-256/元数据失败清理对象、分页数据范围与空范围、下载不可见统一 404、删除本人/manage 权限与对象删除容错；Excel 模板双 Sheet、文件类型/魔数/表头/空文件/重复行/2000 行上限、dry-run 不写库、正式导入 upsert、失败行不阻断、错误明细截断 200、记录导出（5000 行上限）、年假统计导出双 Sheet 与 5000 行上限。
- 后端验证：`.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **324/324 PASS**（新增 19 项）；真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO 全量 `*IT`（17 个测试类）**91/91 PASS**（新增 `FileCenterHttpIT` 3/3，覆盖上传→列表筛选→下载二进制/头→删除全流程、SELF/DEPT/ALL 数据范围隔离、无 manage 删他人 403、非法扩展名/大小超限 400、不可见下载 404、审计日志、OpenAPI `v0.18.0` 与 V12 结构契约）；重新生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 前端实现：`api/files.ts`（8 个 API 函数 + 完整类型）、`api/http.ts` 新增 `apiUpload<T>`/`apiDownload(path)->Blob`（Bearer + 401 单飞刷新重试，下载失败解析统一错误信封）并从 `api/index.ts` 导出；`components/files/file-presenter.ts`（权限常量/扩展名白名单/分类/大小/时间格式化/Blob 下载/导入结果摘要）、`FileUploadModal.vue`、`FileDeleteModal.vue`、`FilePagination.vue`；`views/FileCenterView.vue`（文件中心/考勤 Excel 双页签，文件列表筛选/重置/分页/上传/下载/删除弹窗；模板下载、导入文件选择与前端拦截、dry-run 校验/正式导入、结果与错误明细表、考勤记录导出与年假统计导出卡片；无权限空态、390px 暗色、`AbortController` 防竞态）；`router/menuRegistry.ts` 映射 `files/index`、`file-center/index`；`layouts/navigation.ts` 增补 `FileSpreadsheet`/`Files`/`FolderOpen` 图标；`AppShell.vue` 增补 `pagehide`/`pageshow` SSE 生命周期处理。
- 前端验证：`pnpm type-check` 通过；`pnpm test` 26 个测试文件 **196/196 PASS**（新增 `files.spec.ts` 6 项、`file-presenter.spec.ts` 6 项、`FileCenterView.spec.ts` 8 项）；`pnpm build` 通过（`FileCenterView` 分包 JS 37.51 kB / gzip 11.82 kB）。
- 真实环境 E2E（`oa-boot-0.1.0-SNAPSHOT.jar` + JDK 25 + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite 5173 + Edge headless CDP，临时 19700–19799 段 RBAC/账号/文件数据）：**61/61 PASS**、`API_CALLS=279`、pageErrors=0、consoleErrors=0、browserLogErrors=0、4xx/5xx API=0；覆盖管理员双页签/空态/上传弹窗/拦截 `.exe`/选择 PDF 上传/列表展示分类上传人备注徽标/下载 Blob 原名保存/计数更新；考勤模板下载、非 Excel 拦截、3 行预校验（2 成功 1 失败定位第 4 行非法状态）、正式导入 2 成功 1 失败不阻断、考勤记录导出、年假统计双 Sheet 导出；员工 `SELF` 隔离与本人删除/下载；部门主管 `DEPT` 可见同部门 2 文件、无 `manage` 不可删、上传考勤资料后 3 文件；管理员 `ALL` 可见 3 文件、390×844 暗色无页面横向溢出且表格容器内滚动、删除全部后计数归零空态；无权限访客提示卡且零文件/Excel 请求。
- 清理：临时后端/Vite/Edge 已停止；19700–19799 段 E2E RBAC/账号/菜单/关联、`sys_file`、`attendance_record`、考勤/文件操作日志与临时登录日志、Redis `oa:auth:*` 与 MinIO `file-center/` 临时对象清理；`docker compose --env-file .env down`（命名卷保留）后 3307/6379/9000/9001/8080/5173/9333 空闲；删除 `.tmp-task74/`。完整设计与前端说明见 `docs/FILE_CENTER.md`。

### 7.25 Task8.1（数据看板指标 API）

- 无新增 Flyway 迁移（保持 **V12**）；OpenAPI 升至 `v0.19.0`（13 个既有 `*HttpIT` 版本断言同步，含 `FileCenterHttpIT`），新增 3 个只读接口（§4.30）与权限 `dashboard:metrics:view`；不新增菜单/权限种子（留 Task10.2），不写操作日志。
- 后端实现：`oa-business` 新增 `dashboard` 包（`DashboardConfiguration`/`dashboardClock`、`DashboardScope`、9 个 DTO、Mapper 与聚合行、`DashboardMetricsService`、`DashboardMetricsMapper.xml`）；`oa-boot` 新增 `DashboardController`。审批效率聚合 `wf_business_binding`（通过率与已决实例平均耗时、按流程拆分），报销排行聚合未删除 `biz_expense_apply`（部门总金额/已通过金额/状态计数/未截断总计与 `limit` 截断），月度考勤复用 `AttendanceService.monthlyStats` 并补充固定 8 状态分布与全月每日补零；三接口均按 `DataScopeService` 数据范围过滤并支持可选 `deptId`。
- 单元测试：`DashboardMetricsServiceTest` **8/8 PASS**（通过率/耗时换算、零已决、`NONE` 范围零查询、日期/部门/limit 校验、排行截断与未截断总计、全月 28/31 天补零与 8 状态顺序、缺省月份与月份校验）；`.\mvnw.cmd -B clean verify` → 7 模块 BUILD SUCCESS，全量单元测试 **332/332 PASS**（新增 8 项），生成 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境集成测试（MySQL 8.4.13 + Redis 7.4.12 + MinIO）：`DashboardHttpIT` **4/4 PASS**，全量 `*IT`（18 个测试类）**95/95 PASS**（新增 4 + 既有 17 类 91）。覆盖 401/403/400、`ALL/SELF/DEPT/DEPT_AND_CHILD` 数据范围、日期与部门二次筛选、`limit` 截断、逻辑删除与撤回/运行中口径、缺省当前月、OpenAPI `v0.19.0` 与 8 个 DTO schema。
- 清理：`DashboardHttpIT` 临时 `19800–19899` 段 RBAC/流程绑定/报销/考勤与登录日志全部清理并断言 0 残留，Redis `oa:auth:*` 清空；`docker compose --env-file .env down`（命名卷保留）后 3307/6379/9000/9001 空闲。完整设计与口径见 `docs/DASHBOARD.md`。

### 7.26 Task8.2（ECharts 玻璃主题看板页面）

- 后端无改动：无新增接口、权限、表或 Flyway 迁移（保持 V12），OpenAPI 保持 `v0.19.0`；前端新增 `echarts@6.1.0`（按需注册 Bar/Line/Pie + Grid/Legend/Title/Tooltip + SVGRenderer），不引入 `vue-echarts`。
- 前端页面：`DashboardView.vue` 替换 Task3.3 占位页，接入 §4.30 三接口；4 张实色 KPI 卡 + 4 个 `GlassSurface` 面板（审批效率/报销趋势/部门报销排行/月度考勤），日期预设与校验、独立考勤月份切换、刷新清趋势缓存、分区骨架/错误重试/空态、`AbortController` 防竞态、无权限零请求、403 中止全部请求并切换无权限态、暗亮主题 `MutationObserver` 重算图表配色、`prefers-reduced-motion` 关闭图表与骨架动画、`ResizeObserver` 自适应、390px 单列无页面横向溢出；桌面可见 `backdrop-filter` 实测 6 个；新文件无硬编码色值。
- 前端测试：新增 `dashboard.spec.ts`（3）、`dashboard-presenter.spec.ts`（6）、`dashboard-charts.spec.ts`（6）、`EChartCanvas.spec.ts`（1）、`DashboardView.spec.ts`（9）共 25 项；`pnpm test` 全量 **31 个文件 221/221 PASS**（基线 196 + 25）；`pnpm type-check` 通过；`pnpm build` 通过（`DashboardView` 路由 chunk 约 600.15 kB / gzip 202.51 kB，>500 kB 警告留 Task8.4 性能预算）。
- 真实浏览器 E2E（JDK 25 打包 jar + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite 5173 + Edge headless CDP，临时 `19900–19999` 段种子）：**36/36 PASS**，0 pageErrors、0 consoleErrors、0 非 2xx API；覆盖管理员登录看板真实数据/5 张 SVG 图表/趋势 tooltip/主题切换图表换色/日期校验/空态/预设恢复/刷新 9 请求/考勤月份切换仅 1 请求/reduced-motion/390px 响应式/无权限访客（`dashboard-forbidden` 且看板 API 0 请求）；截图目检发现审批图例截断并已改为单列完整显示，复测通过。
- 清理：临时 `19900–19999` 段 RBAC/流程绑定/报销/考勤/日志全部清理为 0，Redis `oa:auth:*` 清空；停止后端/Vite/Edge 并 `docker compose --env-file .env down`（保留命名卷）后端口释放；删除 `.tmp-task82/`。完整前端结构、交互与验证细节见 `docs/DASHBOARD.md` 第 9 节。
