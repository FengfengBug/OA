# OA 认证与鉴权 API 文档（Task3.2）

- 更新日期：2026-12-23
- 后端基线：Java 25 LTS · Spring Boot 4.2.1 · Spring Security 7.2.1 · Nimbus JOSE JWT 10.9.1 · Spring Data Redis 4.2.1 · MySQL 8.4.13 · Redis 7.4.12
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
| `roles` | string[] | 启用角色编码列表；映射为 `ROLE_<roleCode>` 权限 |
| `token_type` | string | 固定 `access`，刷新/其他类型令牌不能用于访问接口 |

校验链：`NimbusJwtDecoder`（HS256 验签）+ `JwtValidators.createDefaultWithIssuer(issuer)`（时间戳与 `iss`）+ `AccessTokenValidator`（`token_type=access`、`sub` 为数字、`jti` 非空且不在 Redis 黑名单）。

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

注意：刷新令牌采用一次性轮换；客户端必须用响应中的新刷新令牌覆盖旧值，使用旧令牌重放必然失败。并发刷新同一令牌时只有一个请求会成功。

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
    "migrationVersion": "2",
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

## 5. 鉴权与密码实现说明

- 密码校验：`BCryptPasswordEncoder`（`PasswordEncoder` Bean）；数据库 `sys_user.password` 只存 BCrypt 哈希。
- 认证转换：`JwtAuthenticationConverter` 以 `username` 作为 principal 名，`roles` 声明加前缀 `ROLE_` 转 `GrantedAuthority`；后续 Task3.3 可用 `@PreAuthorize("hasRole('ADMIN')")` 或扩展权限声明。
- 方法级鉴权：`SecurityConfig` 已开启 `@EnableMethodSecurity`。
- 异常输出：`SecurityErrorHandler` 同时实现 `AuthenticationEntryPoint`（401）与 `AccessDeniedHandler`（403），使用 Spring Boot 注入的 `JsonMapper` 写 `Result`。
- 已认证但权限不足（如后续 `@PreAuthorize` 拒绝）返回 `403`、`code=40300`、`message=无权访问该资源`。
- 当 Redis 不可用时，需要访问刷新/黑名单校验的认证接口会失败（fail-closed），不会跳过黑名单校验。

## 6. 代码索引

| 位置 | 说明 |
|---|---|
| `oa-system/.../entity/SysUser.java`、`SysDept.java`、`SysRole.java` | RBAC 核心实体（普通 POJO，无 Lombok） |
| `oa-system/.../mapper/SysUserMapper.java`、`SysDeptMapper.java`、`SysRoleMapper.java` | MyBatis-Plus Mapper；`SysRoleMapper.selectRoleCodesByUserId` 联查启用角色 |
| `oa-boot/.../config/JwtProperties.java` | `oa.security.jwt` 配置绑定与启动校验 |
| `oa-boot/.../config/SecurityConfig.java` | 无状态过滤链、白名单、JWT 解码校验、`PasswordEncoder`、`JwtAuthenticationConverter` |
| `oa-boot/.../security/JwtTokenService.java` | Nimbus HS256 访问令牌签发 |
| `oa-boot/.../security/TokenStoreService.java` | 刷新令牌摘要存储/GETDEL 轮换/黑名单 |
| `oa-boot/.../security/AccessTokenValidator.java` | 访问令牌业务校验（类型、subject、黑名单） |
| `oa-boot/.../security/SecurityErrorHandler.java` | 401/403 统一 JSON 输出 |
| `oa-boot/.../service/AuthService.java` | 登录、刷新、登出业务逻辑与最后登录更新 |
| `oa-boot/.../controller/AuthController.java` | `/api/v1/auth/*` 三个接口 |
| `oa-boot/.../dto/auth/*.java` | 登录/刷新/登出请求与令牌、用户资料响应 DTO |
| `backend/oa-boot/src/test/java/com/oa/boot/security/*.java` | JWT、黑名单校验、Redis 令牌存储单元测试 |

## 7. Task3.2 验证口径（摘要）

- 单元测试：`.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，测试 18/18 通过（`oa-common` 5，`oa-boot` 13：`HealthControllerTest` 1、`JwtTokenServiceTest` 4、`AccessTokenValidatorTest` 3、`TokenStoreServiceTest` 5）。
- 真实环境：MySQL 8.4.13 + Redis 7.4.12 容器，应用以 Java 25 启动，Flyway V2 保持；临时测试用户/部门/角色写入后执行 HTTP 集成验证，全部用完删除。
- 集成验证 26/26 PASS：健康检查公开；`/api/v1/baseline` 未登录/伪造令牌均 401 JSON；OpenAPI 含 Bearer 方案；错误密码/不存在账号/停用账号统一 401；登录成功返回令牌与正确用户资料且不含密码；JWT 声明与 1800 秒有效期正确；Role 过滤停用角色；Redis 刷新令牌为摘要键且 TTL≈7 天；Bearer 访问 `/api/v1/baseline` 成功；篡改令牌 401；刷新轮换成功且旧刷新重放 401、旧键删除；登出需认证、缺刷新令牌 400；登出后访问令牌 401、刷新令牌 401；黑名单键 TTL 为剩余寿命。
- 补充动态验证：登录后 `last_login_at` 与 `last_login_ip=127.0.0.1` 写入；用户停用后刷新返回 401；角色停用后刷新返回空角色列表，恢复启用后刷新重新获得 `TASK32_ADMIN`。
- 清理结果：临时用户/部门/角色数据行数 0；Redis `oa:auth:*` 键数量 0；应用进程停止；`docker compose down` 后 8080/3307/6379 均未监听；临时目录 `.tmp-task32` 已删除；命名卷保留。