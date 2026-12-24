# Flowable 8 工作流引擎集成（Task4.1）

- 完成日期：2026-12-24
- 版本：Flowable **8.0.0**（`flowable-spring-boot-starter-process`）
- 技术基线：Java 25 LTS（Temurin 25.0.5.1+2）· Spring Boot 4.2.1（Spring Framework 7.1.1 / Spring Security 7.2.1 / Jackson 3.1.9）· MySQL 8.4.13（Connector/J 26.10.0）
- 关联文档：`docs/ER.md`、`docs/PROGRESS.md`

## 1. 目标与范围

Task4.1 只完成 **Flowable 引擎集成、表初始化与兼容性验证**：

- 在 `oa-workflow` 引入 Flowable 8.0.0 process starter（仅 BPMN 流程引擎，不引入 Flowable 自带 REST API 与完整 app/cmmn/dmn starter）。
- 应用启动时由 Flowable 自动创建/升级 `ACT_*` 引擎表，与 Flyway 管理的 `sys_*` 业务表共存。
- 验证 Flowable 8.0.0 在 Java 25 + Spring Boot 4.2.1 + MySQL 8.4.13 下可正常启动、建表、部署 BPMN、启动流程、完成用户任务、查询历史并级联清理。
- **不包含**流程定义部署/版本/挂起 API（Task4.2）、业务 `WorkflowService`（Task4.3）等业务代码。

## 2. 依赖与配置

### 2.1 依赖

- `backend/pom.xml` 新增属性 `<flowable.version>8.0.0</flowable.version>`。
- `backend/oa-workflow/pom.xml` 新增：

```xml
<dependency>
    <groupId>org.flowable</groupId>
    <artifactId>flowable-spring-boot-starter-process</artifactId>
    <version>${flowable.version}</version>
</dependency>
```

`oa-boot` 通过已有模块依赖传递获得 Flowable 自动配置与 `oa-workflow` 中的配置类。

### 2.2 `application.yml`

```yaml
flowable:
  database-schema-update: true
  async-executor-activate: true
  check-process-definitions: false
  history-level: audit
```

| 配置 | 取值 | 说明 |
| --- | --- | --- |
| `database-schema-update` | `true` | Flowable 在启动时自动创建/升级引擎表（不手工执行 DDL；升级由 Flowable 引擎版本管理） |
| `async-executor-activate` | `true` | 启用异步执行器，支持定时边界事件、异步任务等流程能力 |
| `check-process-definitions` | `false` | 关闭 `classpath*:/processes/` 自动扫描部署；流程定义统一由 Task4.2 的部署 API/服务管理 |
| `history-level` | `audit` | 审计级历史（记录流程实例、活动、任务、变量等，满足待办/已办/审批记录查询） |

## 3. 数据库 catalog 绑定（关键兼容修复）

### 3.1 现象与根因

首次在全新空库（与已有 Flowable 表所在的 `oa` 库同实例）启动时，Flowable 报错：

```text
Could not get property from table ACT_GE_PROPERTY
Table 'oa_task41_fresh.ACT_GE_PROPERTY' doesn't exist
upgrading flowable common schema from 6.1.2.0 to 8.0.0.0
```

根因：Flowable `isTablePresent()` 通过 JDBC `DatabaseMetaData.getTables(catalog, schema, "ACT_GE_PROPERTY", ...)` 判断元数据表是否存在；`flowable.database-catalog` 未配置时为 `null`。Boot 4.2.1 管理的 MySQL Connector/J 26.10.0 在 catalog 为空时会跨库匹配同名表，若同实例其他库已有 `ACT_GE_PROPERTY`，新库被误判为“旧版本 Flowable 表已存在”，随后执行升级脚本失败。

### 3.2 解决方案

新增 `backend/oa-workflow/src/main/java/com/oa/workflow/config/FlowableDatabaseConfig.java`：

- 注册 `EngineConfigurationConfigurer<SpringProcessEngineConfiguration>` 与 `EngineConfigurationConfigurer<SpringEventRegistryEngineConfiguration>`。
- 若未显式配置 `flowable.database-catalog`，从 `DataSource` 当前连接读取 `connection.getCatalog()` 并设置到引擎配置。
- 由流程引擎托管的 IDM 子引擎通过 `IdmEngineConfigurator` → `AbstractEngineConfigurator.initDbProperties` 继承 `databaseCatalog`。
- 显式配置了 `flowable.database-catalog` 时尊重显式值；连接失败 fail-fast 抛 `IllegalStateException`。
- 不改变 `spring.datasource.url` 与 MySQL 连接参数，任何数据库名均可自动适配。

### 3.3 效果

在空库 `oa_task41_fresh` 实测：Flowable 依次执行 `flowable.mysql.create.common.sql`、`...create.engine.sql`、`...create.history.sql`、`...create.identity.sql`、`...create.eventregistry.sql`，`ProcessEngine default created`，应用启动无 WARN/ERROR；创建 39 张 `ACT_*` 表，`schema.version` / `common.schema.version` / `eventregistry.schema.version` 均为 `8.0.0.0`。

## 4. 数据库表归属

| 归属 | 表 | 数量 | 管理方式 |
| --- | --- | --- | --- |
| OA 业务/审计表 | `sys_config`、RBAC 六表、`sys_login_log`、`sys_oper_log` | 9 | Flyway `V1`–`V3`（Task4.1 **未新增** Flyway 迁移，仍为 V3） |
| Flowable 引擎表 | `ACT_*` | 39 | Flowable 引擎 `database-schema-update=true` 自管 |

Flowable 8.0.0 标准 process starter 表分类（InnoDB，Flowable 官方 MySQL DDL 默认 `utf8mb3_bin` 排序规则）：

| 分类 | 数量 | 主要表 |
| --- | --- | --- |
| 通用 `ACT_GE_*` | 2 | `ACT_GE_PROPERTY`、`ACT_GE_BYTEARRAY` |
| 流程定义 `ACT_RE_*` / `ACT_PROCDEF_INFO` | 4 | `ACT_RE_DEPLOYMENT`、`ACT_RE_MODEL`、`ACT_RE_PROCDEF`、`ACT_PROCDEF_INFO` |
| 运行时 `ACT_RU_*` | 13 | `ACT_RU_EXECUTION`、`ACT_RU_TASK`、`ACT_RU_VARIABLE`、`ACT_RU_IDENTITYLINK`、`ACT_RU_JOB`、`ACT_RU_TIMER_JOB` 等 |
| 历史 `ACT_HI_*` | 10 | `ACT_HI_PROCINST`、`ACT_HI_TASKINST`、`ACT_HI_ACTINST`、`ACT_HI_VARINST`、`ACT_HI_IDENTITYLINK` 等 |
| 身份 `ACT_ID_*` | 9 | `ACT_ID_USER`、`ACT_ID_GROUP`、`ACT_ID_MEMBERSHIP`、`ACT_ID_INFO`、`ACT_ID_PROPERTY` 等 |
| 事件 `ACT_EVT_LOG` | 1 | `ACT_EVT_LOG` |

- `ACT_GE_PROPERTY`（7 行）与 `ACT_ID_PROPERTY`（1 行）保存引擎 schema 元数据（如 `schema.version=8.0.0.0`、`schema.history=create(8.0.0.0)`、`next.dbid`），属于引擎必需元数据，不属于业务数据。
- `ACT_ID_USER` 等身份表保持 0 行：Flowable 的 IDM 表**不**作为 OA 用户体系，OA 仍以 `sys_user` / `sys_role` 为准；流程发起人、审批人以字符串用户 ID 写入流程变量/任务办理人。
- 流程定义、运行实例、任务、历史记录、身份数据在测试清理后均为 0 行。

## 5. 引擎与安全边界

- 仅引入 `flowable-spring-boot-starter-process`，**未**引入 `flowable-spring-boot-starter-rest`，不暴露 `/process-api/**`；后续对外接口由 OA 自己的 `WorkflowController` / `WorkflowService` 提供并受 Spring Security + `@PreAuthorize` 保护。
- 自动配置仍创建 BPMN 流程引擎、IDM 引擎与 Event Registry 引擎（`ProcessEngine default created`），全部使用同一个 Spring `DataSource` / `PlatformTransactionManager`；无独立数据源、无独立连接池。
- Flowable 自动配置与现有 `SecurityConfig`、MyBatis-Plus、Flyway 并存：应用启动、认证/RBAC/数据权限/审计测试均无回归。

## 6. 验证记录（2026-12-24）

### 6.1 兼容性结论

| 项目 | Flowable 8.0.0 编译基线 | 本项目实测运行时 | 结果 |
| --- | --- | --- | --- |
| Spring Boot | 4.0.2 | 4.2.1 | 兼容 |
| Spring Framework | 7.0.3 | 7.1.1（Boot 4.2.1 BOM 覆盖） | 兼容 |
| Spring Security | 7.0.2 | 7.2.1 | 兼容 |
| Jackson | 3.0.1 / 2.20.1 | 3.1.9 | 兼容 |
| Java | 17+ | 25.0.5.1+2 | 兼容 |
| MySQL | 8.x | 8.4.13（Connector/J 26.10.0） | 兼容（需 §3 catalog 绑定） |

**未触发兼容性回退条件，继续使用 Spring Boot 4.2.1，不回退 4.1.4。**

### 6.2 自动化测试

- 单元测试：`FlowableDatabaseConfigTest` **3/3 PASS**（自动填充 catalog、显式 catalog 优先、SQL 异常 fail-fast）；全量单元测试 **65/65 PASS**（`oa-common` 5；`oa-boot` 60 = 原有 57 + 新增 3），7 模块 `BUILD SUCCESS`。
- 真实环境集成测试（`OA_RUN_MYSQL_IT=true`，MySQL 8.4.13 + Redis 7.4.12 + 随机端口嵌入式 Tomcat）：
  - `FlowableIntegrationIT` **2/2 PASS**：
    1. `engineStartsWithBoot42AndFlowableSchemaInitialized`：`ProcessEngine.VERSION=8.0.0.0`，`schema.version/common.schema.version=8.0.0.0`，`schema.history=create(8.0.0.0)`，`ACT_*` 表共 39 张，核心表存在，`ProcessEngineConfiguration.databaseCatalog == SELECT DATABASE()`，Flyway 历史 ≥3 且成功，`ACT_ID_USER=0`。
    2. `deployStartCompleteAndQueryHistory`：部署测试 BPMN（`userTask` 办理人 `it_flowable_approver`）→ 查询流程定义（key 匹配、version=1、未挂起）→ 以变量 `days=2`、`reason=年假` 启动 → 待办任务名称/办理人正确 → 完成任务 → 运行实例与待办清零 → 历史流程实例（businessKey、endTime、duration）、历史任务（taskDefinitionKey、assignee、endTime）、历史变量 `days=2` 与中文 `reason=年假` 正确 → 级联删除部署后历史清零。
  - 全量集成测试 **24/24 PASS**：`DataPermissionMysqlIT` 12/12（回归）、`PermissionHttpIT` 10/10（回归）、`FlowableIntegrationIT` 2/2。

### 6.3 打包 jar 与全新数据库实测

- `mvnw.cmd -B clean package` 生成 `backend/oa-boot/target/oa-boot-0.1.0-SNAPSHOT.jar`（7 模块 SUCCESS）。
- 已有库 `oa`（已有 Flowable 表）：二次启动 schema 校验通过，无迁移/重建；`/api/v1/health` 200。
- 全新空库 `oa_task41_fresh`（临时库，验证后已删除）：Flyway 自动应用 V1→V3（`Successfully applied 3 migrations`），Flowable 自动创建 39 张 `ACT_*` 表，`sys_*` 业务表 9 张，启动日志 WARN/ERROR 为 0，`GET /api/v1/health` 200、未认证 `/api/v1/baseline` 401。

### 6.4 清理结果

- `oa` 库：8 张业务/日志表（`sys_dept`/`sys_user`/`sys_role`/`sys_menu`/`sys_user_role`/`sys_role_menu`/`sys_login_log`/`sys_oper_log`）合计 0 行；`ACT_RE_DEPLOYMENT`/`ACT_RE_PROCDEF`/`ACT_RU_EXECUTION`/`ACT_RU_TASK`/`ACT_HI_PROCINST`/`ACT_HI_TASKINST`/`ACT_HI_ACTINST`/`ACT_HI_VARINST`/`ACT_ID_USER` 合计 0 行；仅引擎元数据 `ACT_GE_PROPERTY` + `ACT_ID_PROPERTY` 共 8 行为预期。
- 临时库 `oa_task41_fresh` 已 DROP；后端进程与 Docker 容器已停止；`.tmp-task41` 已删除。

## 7. 使用约定与已知风险

- Flowable `ACT_*` 表由引擎管理，Flyway 只管理 `sys_*` 表；不要手工修改 `ACT_*` 表结构，也不要将 Flowable DDL 抄入 Flyway 脚本，以免版本管理冲突。
- 新增 BPMN 资源不要直接放到 `classpath:/processes/` 依赖自动部署（已关闭 `check-process-definitions`）；Task4.2 起通过 `RepositoryService` API 部署并记录部署人/版本/启用状态。
- 多实例部署时建议开启 Flowable schema 更新锁（`flowable.use-lock-for-database-schema-update=true`）或确保先单实例升级；当前单实例开发环境默认关闭。
- `ACT_*` 表使用 Flowable 官方 `utf8mb3_bin` 排序规则，BPMN 名称/变量值以 3 字节内 Unicode 为主（中文正常）；避免在流程名称/办理人中写入 4 字节 emoji。
- 异步执行器已启用，会启动 Flowable 后台线程轮询 `ACT_RU_JOB`/`ACT_RU_TIMER_JOB`；集成测试结束后 Spring 上下文关闭会正常停机，测试代码必须级联删除部署避免残留 job。
- OA 身份认证不使用 Flowable IDM（`ACT_ID_USER=0`）；后续任务不要调用 `IdentityService` 做登录校验，用户/角色/部门统一读 `sys_*` 表，流程审批人通过用户 ID 字符串关联。
- Flowable 8.0.0 与 Boot 4.2.1 当前实测兼容；后续升级 Spring Boot/Flowable 前需重跑 `FlowableIntegrationIT` 与全新空库启动验证。
- 全新空库首次创建 Flowable 表在本机 Docker MySQL 上耗时约 13 秒（仅首次，二次启动 schema 校验很快）；生产初始化需预留启动等待时间。

## 8. 下一子任务

**Task4.2**：实现流程定义部署、版本、启用/挂起、列表查询（基于 `RepositoryService`，新增 OA 自己的流程定义管理 API、权限与审计日志，并补充测试与文档）。本轮不提前执行。