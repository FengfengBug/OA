# Flowable 8 工作流引擎集成与流程定义管理（Task4.1–Task4.2）

- 完成日期：2026-12-24
- 版本：Flowable **8.0.0**（`flowable-spring-boot-starter-process`）
- 技术基线：Java 25 LTS（Temurin 25.0.5.1+2）· Spring Boot 4.2.1（Spring Framework 7.1.1 / Spring Security 7.2.1 / Jackson 3.1.9）· MySQL 8.4.13（Connector/J 26.10.0）
- 关联文档：`docs/ER.md`、`docs/API.md`、`docs/PROGRESS.md`

## 1. 目标与范围

Task4.1 完成 **Flowable 引擎集成、表初始化与兼容性验证**；Task4.2 完成 **流程定义管理（部署、版本、启用/挂起、列表查询）**：

- 在 `oa-workflow` 引入 Flowable 8.0.0 process starter（仅 BPMN 流程引擎，不引入 Flowable 自带 REST API 与完整 app/cmmn/dmn starter）。
- 应用启动时由 Flowable 自动创建/升级 `ACT_*` 引擎表，与 Flyway 管理的 `sys_*` 业务表共存。
- 验证 Flowable 8.0.0 在 Java 25 + Spring Boot 4.2.1 + MySQL 8.4.13 下可正常启动、建表、部署 BPMN、启动流程、完成用户任务、查询历史并级联清理。
- Task4.2 新增 OA 自己的流程定义管理服务与 REST API（统一 `Result`、按钮权限、操作日志、安全 XML 解析），**不包含**统一 `WorkflowService`（Task4.3 启动/审批/驳回/撤回等运行期能力）。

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
  process:
    enable-safe-xml: true
```

| 配置 | 取值 | 说明 |
| --- | --- | --- |
| `database-schema-update` | `true` | Flowable 在启动时自动创建/升级引擎表（不手工执行 DDL；升级由 Flowable 引擎版本管理） |
| `async-executor-activate` | `true` | 启用异步执行器，支持定时边界事件、异步任务等流程能力 |
| `check-process-definitions` | `false` | 关闭 `classpath*:/processes/` 自动扫描部署；流程定义统一由 Task4.2 的部署 API/服务管理 |
| `history-level` | `audit` | 审计级历史（记录流程实例、活动、任务、变量等，满足待办/已办/审批记录查询） |
| `process.enable-safe-xml` | `true` | BPMN XML 解析开启安全模式（Flowable 默认值，Task4.2 显式声明）；拒绝 `DOCTYPE`/外部实体，防 XXE |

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

- 仅引入 `flowable-spring-boot-starter-process`，**未**引入 `flowable-spring-boot-starter-rest`，不暴露 `/process-api/**`；对外接口由 OA 自己的 `WorkflowDefinitionController`（Task4.2）与后续 `WorkflowController`/`WorkflowService`（Task4.3）提供，并受 Spring Security + `@PreAuthorize` 保护。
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

**Task4.3**：实现统一 `WorkflowService`（启动、同意、驳回、撤回、转办、加签、催办、委派），在 Task4.2 流程定义管理基础上封装运行期流程操作。本轮不提前执行。

## 9. 流程定义管理实现（Task4.2）

### 9.1 模块划分与对外接口

- 领域服务与响应 DTO 位于 `oa-workflow`：`com.oa.workflow.service.ProcessDefinitionService`、`com.oa.workflow.dto.ProcessDefinitionItem`、`ProcessDefinitionDeployResponse`。
- HTTP 契约、请求校验、按钮权限与操作日志位于 `oa-boot`：`com.oa.boot.controller.WorkflowDefinitionController`、`com.oa.boot.dto.workflow.DeployProcessRequest`；`oa-boot` 通过现有模块依赖调用 `oa-workflow` 服务。
- 新增 5 个接口（OpenAPI 升至 `v0.5.0`；无新增 Flyway 迁移，仍为 V1–V3）：
  - `POST /api/v1/workflow/definitions/deploy`（`workflow:definition:deploy`）
  - `GET /api/v1/workflow/definitions`（`workflow:definition:list`）
  - `GET /api/v1/workflow/definitions/{key}/versions`（`workflow:definition:list`）
  - `POST /api/v1/workflow/definitions/{definitionId}/suspend`（`workflow:definition:update`）
  - `POST /api/v1/workflow/definitions/{definitionId}/activate`（`workflow:definition:update`）
- 完整请求/响应字段与错误码见 `docs/API.md` §4.10–4.14。

### 9.2 关键设计决策

- **部署事务与清理**：`deploy` 标注 `@Transactional(rollbackFor = Exception.class)`，Flowable 部署命令与当前 Spring 事务共用同一 `PlatformTransactionManager`；解析/校验失败、无可执行流程定义或后续异常均回滚，不遗留 `ACT_RE_DEPLOYMENT`/`ACT_RE_PROCDEF`/`ACT_GE_BYTEARRAY`。服务同时保留“引擎返回 0 条流程定义时先 `deleteDeployment(id, true)` 再抛业务异常”的兜底清理。
- **BPMN 异常映射**：Flowable 8 的 BPMN 解析异常 `org.flowable.bpmn.exceptions.XMLException` **不继承** `FlowableException`，必须与 `FlowableException` 一并捕获，统一映射为 HTTP 400 / `code=40000` / `BPMN 部署失败：流程定义 XML 不合法或无法解析`；若异常 cause 链含 `SQLException` 则原样抛出，避免把数据库故障误报为 XML 参数错误（由全局处理器返回 500）。Flowable 8 在部署校验阶段即会拒绝不含可执行 `process` 的 BPMN（抛 `FlowableException`），因此该场景也返回上述统一 400 提示且无残留。
- **安全 XML 解析**：`flowable.process.enable-safe-xml: true`（Flowable 默认值，显式声明）；`WorkflowDefinitionHttpIT` 使用 `<!DOCTYPE ... <!ENTITY xxe SYSTEM ...>>` 载荷验证被拒绝并返回 400，无部署残留。不提供 `disableSchemaValidation/disableBpmnValidation` 绕过校验。
- **资源命名**：服务端生成 `process-<uuid>.bpmn20.xml`，不信任客户端文件名；请求体为 JSON（`name` + `bpmnXml`，XML 上限 512KB / 524288 字符），不使用 multipart/zip。
- **列表查询**：过滤条件 `key` 精确、`name` 模糊（`%name%`）、`status` 仅 `ACTIVE`/`SUSPENDED`（忽略大小写）；排序固定 `KEY_ ASC, VERSION_ DESC`（Flowable `ProcessDefinitionQuery` 不支持按部署时间排序，因此列表不按时间排序）。`count()` 后计算 offset，越界直接返回空记录不调用 `listPage`；每页部署名称/时间通过 `DeploymentQuery.deploymentIds(ids)` 一次批量取回（避免 N+1）。
- **版本列表**：`processDefinitionKey(key)` + `orderByProcessDefinitionVersion().desc()`；key 不存在返回 404 `流程定义不存在: <key>`。
- **启用/挂起语义**：调用 `suspendProcessDefinitionById(id, false, null)` / `activateProcessDefinitionById(id, false, null)`，仅作用于单个流程定义 ID（含版本），不挂起/激活已有流程实例；同状态幂等返回当前视图；并发导致引擎抛 `FlowableException` 时重查最新状态，若已达到目标状态则幂等返回，否则返回 `409/40900`。挂起后新启动流程实例会被 Flowable 拒绝，Task4.3 `WorkflowService` 启动流程时需捕获并映射为明确业务错误。
- **权限与审计**：流程定义为全局系统资源，不做数据权限过滤；三个按钮权限分别控制查询、部署、启停。部署/挂起/启用标注 `@OperationLog`（部署 `saveParams=false`，避免大体积 BPMN 入库/截断；启停保存路径参数 `definitionId`），成功与失败均写 `sys_oper_log`；列表/版本只读不写操作日志；`@PreAuthorize` 拒绝的 403 不进入切面。`workflow:definition:*` 权限标识的菜单/按钮种子数据留待 Task10.2，测试使用 9600 段临时夹具。
- **模块边界**：`oa-workflow` 只做 Flowable 封装与流程定义领域逻辑，不依赖 Web/Security；`oa-boot` 负责接口暴露、参数校验、权限和审计；不暴露 Flowable REST。

### 9.3 测试与验证结果（2026-12-24）

- 单元测试：`ProcessDefinitionServiceTest` **20/20 PASS**（参数校验、部署映射、`FlowableException`/`XMLException` 映射 400、SQL cause 透传、空流程定义清理兜底、分页/排序/过滤/越界、版本列表、挂起/启用幂等与并发冲突）；全量单元测试 **85/85 PASS**（`oa-common` 5 + `oa-boot` 80）。
- 真实环境集成测试：`WorkflowDefinitionHttpIT` **7/7 PASS**（真实 MySQL 8.4.13 + Redis 7.4.12 + 随机端口嵌入式 Tomcat，9600 段临时 RBAC 夹具）：
  1. 部署 v1/v2 版本递增、字段映射、key 精确/name 模糊/status 过滤、排序与第二页分页、版本列表倒序；
  2. 挂起后已有实例可继续完成任务、新实例启动被拒绝；重复挂起/启用幂等；启用后恢复启动；
  3. 畸形 XML、DOCTYPE/XXE、无流程定义 BPMN 均返回 `400/40000` 且无部署/定义/字节资源残留；空名称/空 XML 返回 `400/40001`；
  4. 未知 key/definitionId 返回 `404/40400`，非法 status 返回 `400/40000`，分页/字段校验返回 `400/40001`，未认证返回 `401/40100`；
  5. 基础用户无 3 个按钮权限时 5 个接口全部 `403/40300` 且不写操作日志；管理员 `/auth/me` 含全部 3 个权限标识；
  6. 部署成功/失败、挂起、启用均写操作日志且 `request_params` 不保存 BPMN 正文；部署日志 `CREATE`/请求 URI/Java 方法/用户/IP/UA 正确；失败部署 `status=0` 且 `error_msg` 为统一 400 提示；
  7. `/v3/api-docs` 为 `v0.5.0` 且包含全部 5 个工作流定义路径。
- 回归与全量集成测试：**31/31 PASS**（`WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- 清理核验：`ACT_RE_DEPLOYMENT`、`ACT_RE_PROCDEF`、`ACT_RU_EXECUTION`、`ACT_HI_PROCINST`、`ACT_HI_TASKINST`、`ACT_GE_BYTEARRAY`、`sys_oper_log`、`sys_login_log` 及 9600 段临时 RBAC 表均为 0 行；Redis `oa:auth:*` 键清理；无临时目录/进程残留。

### 9.4 已知边界与后续事项

- 不提供流程定义删除、BPMN 模型设计器或 zip 多资源部署；如后续开放删除，必须限制存在运行实例时拒绝级联删除并单独审计。
- Flowable 在解析非法 BPMN 时会先在 `ParsedDeploymentBuilder`/`CommandContext` 输出 ERROR 级原始堆栈再抛异常，接口已统一返回 400，但服务端日志会出现 Flowable 原始错误堆栈；生产环境如需降噪可对相应 logger 配置日志级别过滤，不要吞掉异常映射。
- 启停接口只管理流程定义版本；Task4.3 的统一 `WorkflowService` 需要处理挂起定义的启动拒绝、失败原因映射与运行实例权限/数据权限。
- 权限种子与前端页面未在 Task4.2 实现（按路线图分别属于 Task10.2 及后续前端任务）。