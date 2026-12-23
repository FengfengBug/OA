# Task1.5 基线接入验证报告

- 验证日期：2026-12-23
- 对应任务：Task1.5 接入 Flyway、MyBatis-Plus、Knife4j、统一返回与全局异常
- 验证环境：Windows 11（10.0.26200）+ JDK 25.0.5.1（Temurin）+ Maven Wrapper 3.9.16 + Docker Compose MySQL 8.4.13
- 数据库：`127.0.0.1:3307` / 库 `oa` / 用户 `oa`（密码由本地未提交的 `deploy/.env` 通过环境变量注入）

## 1. 实际生效的版本（Maven 解析结果）

| 组件 | 版本 | 说明 |
| --- | --- | --- |
| Java | 25.0.5.1（Eclipse Temurin） | 编译 `release 25` |
| Spring Boot | 4.2.1 | Parent 管理整体依赖版本 |
| MyBatis-Plus | 3.5.19 | `mybatis-plus-spring-boot4-starter` + `mybatis-plus-jsqlparser`（分页插件） |
| jsqlparser | 5.4 | MyBatis-Plus 分页解析依赖 |
| Flyway | 12.11.0 | `spring-boot-starter-flyway` + `flyway-mysql` |
| MySQL Connector/J | 26.10.0 | Spring Boot 4.2.1 管理版本 |
| Knife4j | 5.0.0 | `knife4j-openapi3-boot4-spring-boot-starter` |
| springdoc-openapi | 3.3.0 | Knife4j 5.0.0 Boot 4 starter 传递引入 |
| swagger-core / annotations / models | 3.0.0 | springdoc 3.3.0 传递引入 |
| Hibernate Validator | 9.1.6.Final | `spring-boot-starter-validation` |
| MySQL Server | 8.4.13 | Docker Compose 容器 `oa-mysql` |

## 2. 接入内容

### 2.1 Flyway 数据库迁移

- 配置：`backend/oa-boot/src/main/resources/application.yml`
  - `spring.flyway.enabled=true`
  - `locations=classpath:db/migration`
  - `baseline-on-migrate=true`、`baseline-version=0`、`validate-on-migrate=true`、`encoding=UTF-8`
- 首个迁移脚本：`backend/oa-boot/src/main/resources/db/migration/V1__init_baseline.sql`
  - 创建 `sys_config`（系统参数配置表，含 `uk_sys_config_key` 唯一索引）
  - 初始化一条基线参数：`system.name = OA 工作流协同办公系统`
- 首次启动自动建表并写入 `flyway_schema_history`；二次启动校验通过且不重复执行迁移。

### 2.2 MyBatis-Plus

- 配置：`com.oa.boot.config.MybatisPlusConfig`
  - `@MapperScan("com.oa.**.mapper")` 扫描各模块 Mapper
  - 注册 `MybatisPlusInterceptor` 并添加 `PaginationInnerInterceptor(DbType.MYSQL)`
- 示例实体与 Mapper（`oa-system`）：
  - `com.oa.system.entity.SysConfig`（`@TableName("sys_config")`、`@TableId(type = IdType.AUTO)`）
  - `com.oa.system.mapper.SysConfigMapper extends BaseMapper<SysConfig>`
- `application.yml`：`map-underscore-to-camel-case=true`、`cache-enabled=false`、关闭启动 Banner、主键策略 `auto`。

### 2.3 Knife4j 接口文档

- 配置：`com.oa.boot.config.OpenApiConfig` 注册 `OpenAPI` 元信息（标题“OA 工作流协同办公系统 API”，版本 `v0.1.0`）。
- `application.yml`：开启 `springdoc.api-docs`（`/v3/api-docs`）与 `knife4j.enable=true`（中文界面）。
- 控制器已添加 `@Tag` / `@Operation` / `@Schema` 注解，文档可展示健康检查与基线验证接口。

### 2.4 统一返回与全局异常

- 统一返回：`com.oa.common.api.Result<T>`，结构为 `{code, message, data, timestamp}`；成功码为 `0`，默认消息“操作成功”。
- 状态码：`com.oa.common.api.ResultCode`，错误码为 5 位数字（前 3 位对应 HTTP 状态，后 2 位业务细分）：

| 状态码 | 含义 | HTTP 状态 |
| --- | --- | --- |
| 0 | 操作成功 | 200 |
| 40000 | 请求参数错误 | 400 |
| 40001 | 参数校验失败 | 400 |
| 40100 | 未登录或登录已过期 | 401 |
| 40300 | 无权访问该资源 | 403 |
| 40400 | 请求的资源不存在 | 404 |
| 40500 | 请求方法不支持 | 405 |
| 40900 | 资源状态冲突 | 409 |
| 41500 | 不支持的媒体类型 | 415 |
| 50000 | 系统内部错误（不暴露内部异常细节） | 500 |

- 业务异常：`com.oa.common.exception.BusinessException`（携带 `ResultCode`，可自定义消息）。
- 全局处理器：`com.oa.common.exception.GlobalExceptionHandler`（`@RestControllerAdvice`），统一处理：
  - `BusinessException`
  - `MethodArgumentNotValidException`、`BindException`、`HandlerMethodValidationException`、`ConstraintViolationException`（40001）
  - 缺少参数、参数类型不匹配、请求体不可解析（40000）
  - `NoResourceFoundException`（40400）、请求方法不支持（40500）、不支持的媒体类型（41500）
  - 其他未知异常记录 `ERROR` 日志并返回 50000 通用提示，不泄露堆栈或内部细节
- 健康检查 `GET /api/v1/health` 已改为返回 `Result<HealthResponse>`；新增基线检查接口 `GET /api/v1/baseline`，一次请求验证 Flyway 迁移记录与 MyBatis-Plus 查询。

## 3. 验证命令

### 3.1 编译与单元测试（不依赖数据库）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
cd D:\Project\Java\OA\backend
.\mvnw.cmd -B clean test
.\mvnw.cmd -B -DskipTests package
```

结果：

- 7 个模块 `BUILD SUCCESS`
- 单元测试 6 个全部通过：
  - `oa-common`：`GlobalExceptionHandlerTest` 5/5 通过（业务异常、未知异常隐藏细节、缺参 400、方法不支持 405、参数校验 40001）
  - `oa-boot`：`HealthControllerTest` 1/1 通过（健康检查包装为统一 `Result`）

### 3.2 启动依赖与服务

```powershell
$env:PATH = 'D:\Tools\Docker\resources\bin;' + $env:PATH
cd D:\Project\Java\OA\deploy
docker compose up -d --wait --wait-timeout 180

# 从本地 deploy/.env 读取数据库账号密码，仅注入当前进程环境变量（不写入仓库）
# $env:OA_DB_USERNAME / $env:OA_DB_PASSWORD 由本地脚本设置
java -Dfile.encoding=UTF-8 -jar D:\Project\Java\OA\backend\oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar
```

说明：`application.yml` 中数据源默认连接 `127.0.0.1:3307/oa`（用户默认 `oa`，密码通过 `OA_DB_PASSWORD` 注入，不在仓库保存真实密码）；可用 `OA_DB_URL` / `OA_DB_USERNAME` / `OA_DB_PASSWORD` 覆盖。

## 4. 验证结果

### 4.1 启动日志与 Flyway

```text
Database: jdbc:mysql://127.0.0.1:3307/oa?... (MySQL 8.4)
Migrating schema `oa` to version "1 - init baseline"
Successfully applied 1 migration to schema `oa`, now at version v1 (execution time 00:00.067s)
Tomcat started on port 8080 (http) with context path '/'
Started OaApplication in 3.702 seconds
```

二次启动（幂等验证）：

```text
Current version of schema `oa`: 1
Schema `oa` is up to date. No migration necessary.
Started OaApplication in 3.261 seconds
```

数据库检查：

```text
installed_rank  version  description    script                   success
1               1        init baseline  V1__init_baseline.sql    1

Tables_in_oa: flyway_schema_history, sys_config
sys_config: id=1, config_key=system.name, config_value=OA 工作流协同办公系统, config_name=系统名称
```

### 4.2 接口响应

`GET /api/v1/health` → HTTP 200：

```json
{"code":0,"message":"操作成功","data":{"status":"UP","service":"oa","timestamp":"2026-12-23T12:31:52.734678600Z"},"timestamp":"2026-12-23T12:31:52.734678600Z"}
```

`GET /api/v1/baseline` → HTTP 200（Flyway + MyBatis-Plus 联合验证）：

```json
{"code":0,"message":"操作成功","data":{"status":"UP","application":"oa","database":"MySQL 8.4.13","migrationVersion":"1","configCount":1,"systemName":"OA 工作流协同办公系统"},"timestamp":"2026-12-23T12:31:52.847308400Z"}
```

### 4.3 Knife4j / OpenAPI

- `GET /v3/api-docs` → HTTP 200，长度 1995；解析结果：
  - `info.title = OA 工作流协同办公系统 API`
  - `info.version = v0.1.0`
  - `paths = /api/v1/health, /api/v1/baseline`
- `GET /doc.html` → HTTP 200，`Content-Type: text/html`，长度 17426（Knife4j 5 UI 可用）。

### 4.4 全局异常处理（运行时）

- `GET /api/v1/not-exists` → HTTP 404：

```json
{"code":40400,"message":"请求的资源不存在","data":null,"timestamp":"2026-12-23T12:31:53.130578800Z"}
```

- `POST /api/v1/health` → HTTP 405：

```json
{"code":40500,"message":"不支持的请求方法: POST","data":null,"timestamp":"2026-12-23T12:31:53.141574700Z"}
```

### 4.5 清理

- 验证后已停止应用进程（8080 释放）并执行 `docker compose down`（3307/6379/9000/9001 释放）。
- 命名卷 `oa_mysql_data`、`oa_redis_data`、`oa_minio_data` 保留；MySQL 数据卷中已保留 V1 迁移结果，下次启动 Flyway 直接校验为已是最新版本。

## 5. 注意事项与后续

1. **接口文档鉴权**：Task1.5 尚未接入 Spring Security（Task3.2），当前 `/doc.html`、`/v3/api-docs` 可直接访问；Task3.2 接入安全框架时需规划放行或仅在开发环境开启。
2. **数据库凭据**：仓库内无真实密码；`.env` 被 `.gitignore` 忽略，`application.yml` 仅保留 `OA_DB_PASSWORD` 占位。本地启动前需先设置 `OA_DB_PASSWORD`（以及可选 `OA_DB_USERNAME` / `OA_DB_URL`）。
3. **MySQL 版本**：本机 Compose 实际使用 MySQL 8.4.13（8.4 LTS，Task1.4 已记录）；总纲旧文字仍写 MySQL 8.0，二者均兼容本任务 JDBC/Flyway 配置。
4. **分页插件**：`PaginationInnerInterceptor` 已注册，实际分页 SQL 将在后续列表接口中验证。
5. **迁移脚本位置**：后续数据库变更统一新增 `backend/oa-boot/src/main/resources/db/migration/V2__*.sql` 等脚本，禁止手工改库不入脚本。