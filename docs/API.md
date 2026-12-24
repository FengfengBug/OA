# OA 认证、RBAC、数据权限、审计日志与工作流定义 API 文档（Task3.2–Task4.2）

- 更新日期：2026-12-24
- 覆盖内容：账号密码登录、令牌刷新/登出（Task3.2）；当前用户上下文、动态菜单树、按钮权限接口（Task3.3）；数据权限拦截器说明（Task3.4，无新增 HTTP 接口）；登录日志/操作日志 AOP 与日志分页查询接口（Task3.5）；流程定义部署、版本、启用/挂起与分页查询接口（Task4.2）
- 后端基线：Java 25 LTS · Spring Boot 4.2.1 · Spring Security 7.2.1 · Nimbus JOSE JWT 10.9.1 · Spring Data Redis 4.2.1 · MyBatis-Plus 3.5.19 · Flowable 8.0.0 · MySQL 8.4.13 · Redis 7.4.12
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
| `40300` | 403 | 已登录但无权访问（方法级鉴权失败时） |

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

`deploy/.env.example` 已补充 `OA_JWT_SECRET` 占位符。本地启动后端前需同时启动 `mysql` 与 `redis`：

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
cd D:\Project\Java\OA\deploy
docker compose up -d --wait --wait-timeout 180 mysql redis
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
- 语义：仅挂起指定定义版本（`suspendProcessInstances=false`），已有流程实例继续运行；挂起后该版本不允许新启动流程实例（Flowable 抛错，Task4.3 的统一 `WorkflowService` 再映射为业务错误）；其他版本互不影响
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
