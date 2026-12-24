# Flowable 8 工作流引擎集成、流程定义管理与运行期执行/查询/追踪/流程图（Task4.1–Task4.6）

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

**Task5.1**：Task4.1–Task4.6 已全部完成并提交；按路线图下一子任务进入 Task5 动态表单与业务单据（实现 `form_definition` JSON 与前端动态表单渲染器，具体以路线图与用户批准为准）。本轮已完成 Task4.6 流程图节点状态与流转记录 API，不提前执行 Task5.1，等待用户批准。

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

## 10. 工作流运行期统一服务实现（Task4.3）

### 10.1 模块划分与端口

- **领域服务（`oa-workflow`，不依赖 Web/Security/Redis）**：
  - `com.oa.workflow.service.WorkflowService`：启动、同意、驳回、撤回、转办、加签、委派、催办 8 类命令；`@Transactional(rollbackFor = Exception.class)`，统一参数校验、锁/幂等编排、Flowable 异常映射与统一响应 `WorkflowCommandResult`。
  - `WorkflowConstants`：评论类型（`approve`/`reject`/`withdraw`/`transfer`/`add_sign`/`delegate`/`urge`）、身份链接类型 `addSign`、标准变量名（`initiatorUserId`/`initiatorName`/`initiatorDeptId`/`initiatorRoles`/`businessKey`/`formKey`/`wfAddSignParticipants`/`wfAddSignApproved`/`wfUrgeCount`）。
  - SPI 端口：`WorkflowOperatorProvider`（当前操作人）、`WorkflowUserDirectory`/`WorkflowUserProfile`（启用用户与角色/部门画像）、`WorkflowCommandGuard`（互斥锁与幂等结果）。
- **适配与接口（`oa-boot`）**：
  - `SecurityContextWorkflowOperatorProvider`：从 `SecurityContextHolder` 的 JWT `sub` 解析正整数 `Long` 用户 ID，缺失/非法返回 `401/40100`。
  - `SystemWorkflowUserDirectory`：`SysUserMapper.selectById` 校验 `status=1 && deleted=0`，`SysRoleMapper.selectRoleCodesByUserId` 获取启用角色，仅返回 `WorkflowUserProfile(id, username, realName, deptId, roleCodes)`，不含密码。
  - `RedisWorkflowCommandGuard`：`oa:wf:lock:<lockKey>`（`SET NX` + 随机 token + TTL；Lua 比较 token 删除）与 `oa:wf:idem:<idempotencyKey>`（Redis Hash 保存首次响应字段并设置 TTL）。
  - `WorkflowExecutionController` + 8 个请求 DTO：暴露 8 个接口、Bean Validation、`@PreAuthorize` 按钮权限、`@OperationLog`、可选 `Idempotency-Key` 请求头；OpenAPI `v0.6.0`。无新增 Flyway 迁移，仍为 V1–V3，无种子数据。

### 10.2 锁、幂等与并发控制

- 锁粒度：启动 `start:<businessKey>`、任务命令 `task:<taskId>`、撤回 `instance:<processInstanceId>`；TTL 15 秒。无法获取锁返回 `409/40900` `操作正在处理中，请稍后重试`。处于 Spring 事务同步时，解锁注册在 `afterCompletion`（事务提交后才释放）；无事务直接释放。
- 幂等键：
  - 有 `Idempotency-Key`：`idem:<动作范围>:<操作人>:req:<key>`；
  - 无请求头：`idem:<动作范围>:<操作人>:nat:<自然键>`（同意 `approve`、撤回 `withdraw`、催办 `urge`、启动 `start`、驳回 `targetNode` 或 `-`、转办/委派目标用户、加签排序后的用户列表）。
  - 普通命令 TTL 10 分钟，催办冷却/幂等 TTL 60 秒；幂等结果在事务 `afterCommit` 写入（写入失败仅 warn，不影响已提交业务）。
- 命中幂等记录直接返回首次响应并置 `idempotentReplay=true`，不重复推进/写评论。启动重放仅当旧实例仍运行时返回旧结果；旧实例已结束则允许同 `businessKey` 重新发起，新请求 `idempotentReplay=false`。同 `businessKey` 存在其他运行中实例返回 `409/40900`。
- 所有 Flowable 调用在线程级 `Authentication.setAuthenticatedUserId(operatorId)` 下执行，`finally` 恢复原值；历史 `startUserId`、评论 `userId` 归属 OA 用户 ID 字符串（集成测试已实测）。
- Flowable 异常映射：cause 链含 `SQLException` 原样抛出（500）；`FlowableOptimisticLockingException`（含 cause 链）→ `409` `流程状态已被其他操作变更，请刷新后重试`；message 含 `suspended`（忽略大小写）→ `409` `流程或任务处于挂起状态，无法执行当前操作`；其他 `FlowableException` 按命令兜底（启动 400，其余任务命令 409）。
- 已知边界：加签共同签人门槛是服务层约束，只有经 `WorkflowService` 审批才生效；Redis 锁/幂等存储不可用时命令 fail-closed（500/50000），不降级裸跑。

### 10.3 八类动作语义

| 动作 | 核心语义 | 关键结果 |
|---|---|---|
| 启动 `startProcess` | 校验流程定义 key/businessKey/formKey/变量；检查同 `businessKey` 无运行实例；取最新定义版本（不存在 404、挂起 409）；写标准变量 + 业务变量后 `startProcessInstanceById(defId, businessKey, vars)` | `START` / `RUNNING` 或启动即结束 `COMPLETED`；三参重载 `startProcess(businessKey, formKey, vars)` 在 Task4.5 绑定表落地前将 `formKey` 同时作为流程定义 key 与变量 |
| 同意 `approve` | 普通任务仅 `assignee` 可完成；委派 `PENDING` 仅被委派人 `resolveTask` 退回原 owner；加签任务参与人逐人记录 `wfAddSignApproved`，全部同意才 `complete` | `APPROVED` / `COMPLETED` / `SIGN_PENDING` / `DELEGATE_RESOLVED` |
| 驳回 `reject` | 校验目标节点必须为当前定义中的 `UserTask` 且不能是当前节点；先写 `reject` 评论；无目标节点 `deleteProcessInstance`，有目标节点 `moveActivityIdTo(current, target).changeState()` | `REJECTED` / `REJECTED_TO_NODE` + `targetNode` |
| 撤回 `withdraw` | 仅流程发起人（`startUserId` → 历史 `startUserId` → 运行变量 `initiatorUserId`）；写 `withdraw` 评论后删除运行实例，保留历史与评论 | `WITHDRAWN` |
| 转办 `transfer` | 仅当前 `assignee`，目标用户必须启用且不是自己；委派中/待处理加签禁止；写 `transfer` 评论后 `setAssignee` 并复查生效 | `TRANSFERRED` |
| 加签 `addSign` | 仅当前 `assignee`，1~20 个启用用户（去重、非自己、不在当前办理/加签列表），委派中禁止，可追加；写任务局部变量 `wfAddSignParticipants`/`wfAddSignApproved`、身份链接 `addSign`、`add_sign` 评论 | `SIGN_PENDING` + `pendingUserIds` |
| 委派 `delegate` | 仅当前 `assignee`，目标启用且不是自己；委派中/待处理加签禁止；写 `delegate` 评论后 `delegateTask`，复查 `PENDING`/`assignee=target`/`owner=operator` | `DELEGATED`，`ownerId=原办理人` |
| 催办 `urge` | 发起人、当前办理人或加签参与人可催办；任务局部变量 `wfUrgeCount` 累加，写 `urge` 评论；同操作人 60 秒内幂等重放；本任务不做站内信/WebSocket 推送 | `URGED` + `urgeCount` |

### 10.4 加签与委派设计说明

- **委派**：采用 Flowable 原生 `delegateTask`/`resolveTask`。委派后被委派人成为 `assignee`、原办理人为 `owner`、`DelegationState.PENDING`；被委派人同意只退回原办理人确认（不完成任务），原办理人再同意才推进；被委派人也可直接驳回；委派期间不能转办、加签、再次委派。
- **加签**：BPMN 任务即使配置固定/表达式 `assignee`，经本服务审批时仍需检查任务局部变量 `wfAddSignParticipants`；参与人逐条写 `approve` 评论并更新 `wfAddSignApproved`，全部同意后由最后一个审批人调用 `taskService.complete`。`addSign` 身份链接与参与人变量一并持久化，Task4.4 查询待办/已办时须纳入 `addSign` 身份链接与参与人变量，否则加签人的待办不可见。
- **评论与历史**：8 类操作均写入 Flowable 评论（类型区分动作，`userId` 为 OA 用户 ID）；撤回/驳回终止保留 `ACT_HI_*` 与评论（集成测试已验证）。催办暂以评论 + 局部计数承载，后续通知任务可基于 `urge` 评论扩展推送。

### 10.5 接口、权限与审计

- 8 个接口及请求/响应/错误码见 `docs/API.md` §4.15；权限标识：`workflow:instance:start/withdraw`、`workflow:task:approve/reject/transfer/add-sign/delegate/urge`（种子留待 Task10.2）；无权限 403 不写操作日志；全部写接口记 `sys_oper_log`（模块 `流程执行`）。
- OpenAPI 升至 `v0.6.0`；既有认证、RBAC、日志、数据权限、流程定义接口契约不变。

### 10.6 测试与验证结果（2026-12-24）

- 单元测试：`WorkflowServiceTest` **23/23 PASS**；全量单元测试 **108/108 PASS**（`oa-common` 5；`oa-boot` 103）。
- 真实环境集成测试：`WorkflowExecutionHttpIT` **7/7 PASS**（真实 MySQL 8.4.13 + Redis 7.4.12 + 随机端口嵌入式 Tomcat，9700 段临时 RBAC 夹具、BPMN 流程 `oaWfItExecFlow` 两节点 `deptApprove -> gmApprove`）：
  1. 启动/同意/完成/幂等/重启：标准变量与业务变量写入、`startUserId` 与评论 `userId` 归属、同幂等键重放、同 `businessKey` 冲突、终审完成历史记录、无幂等键自然重放、旧实例结束后原幂等键重新发起；
  2. 驳回：非法目标（当前节点、非用户任务、不存在节点）400、无目标终止（历史删除原因、评论、自然重放、已结束撤回 409）、有目标退回前序用户任务且新任务可重新同意推进；
  3. 撤回：非发起人 403、不存在 404、成功写评论并保留历史、自然重放、正常完成后的实例撤回 409；
  4. 转办与委派：目标缺失/停用/自己 400、非办理人 403、转办生效与重放、委派 `PENDING`/owner/assignee、委派期间原办理人与被委派人限制、被委派人同意 `DELEGATE_RESOLVED` 退回原办理人确认后推进；
  5. 加签：非办理人 403、空列表/自己/停用用户/重复参与人校验、参与人变量与 `addSign` 身份链接、待处理加签阻止转办/委派、共同同意逐条评论与最后一人推进、已同意重复提交不重复评论、追加加签、参与人直接驳回；
  6. 催办：非允许人 403、发起人/办理人/加签参与人催办、局部计数累加、默认评论、60 秒自然幂等重放与 Redis TTL（1~60 秒）；
  7. 权限/校验/审计/OpenAPI：无按钮权限 8 接口全部 403 且不写操作日志、未认证 401、字段/业务校验 400、不存在流程定义/任务 404、挂起定义启动 409、启动/同意/撤回操作日志字段与操作日志记录、`/v3/api-docs` 为 `v0.6.0` 且包含全部 8 个路径。
- 回归与全量集成测试：**38/38 PASS**（`WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；`WorkflowDefinitionHttpIT` 的 OpenAPI 版本断言同步更新为 `v0.6.0`。
- 清理核验：`ACT_RE_PROCDEF`、`ACT_RU_EXECUTION`、`ACT_RU_TASK`、`ACT_RU_IDENTITYLINK`、`ACT_HI_PROCINST`、`ACT_HI_TASKINST`、`ACT_HI_COMMENT`、`ACT_GE_BYTEARRAY` 均为 0 行；9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行；Redis `oa:auth:*` 与 `oa:wf:*` 无残留。

### 10.7 已知边界与后续事项

- Task4.4 待办/已办/我发起/抄送查询与分页尚未实现；待办查询必须纳入当前 `assignee`、`addSign` 身份链接及加签参与人变量，并考虑委派 `PENDING` 时被委派人与原办理人的可见性。
- 催办暂无消息推送；驳回目标节点仅校验定义中的 `UserTask`，不校验流程可达性或业务权限；流程变量仅支持标量（字符串/布尔/有限数字），不支持数组/对象/日期类型；三参启动重载在 Task4.5 业务绑定表落地后应改为按流程定义 key + 表单 key 分离解析。
- 流程定义/运行期权限按钮种子数据仍留待 Task10.2；本轮不提前开发 Task4.4–4.6，等待用户批准继续。

## 11. 工作流运行期查询与抄送实现（Task4.4）

### 11.1 模块划分与接口

- **领域查询服务（`oa-workflow`，不依赖 Web/Security/Redis）**：`com.oa.workflow.service.WorkflowQueryService` 提供 4 个只读查询：`pageTodoTasks`（我的待办）、`pageDoneTasks`（我的已办）、`pageStartedProcesses`（我发起的）、`pageCcProcesses`（抄送我的）；响应 DTO 为 `TodoTaskItem`、`DoneTaskItem`、`StartedProcessItem`、`CcProcessItem`，全部返回 `PageResult<T>`。
- **抄送写命令（`oa-workflow`）**：`WorkflowService.cc(processInstanceId, users, comment, requestId)` 返回 `WorkflowCcResult`；`WorkflowConstants` 新增 `COMMENT_CC_PREFIX="cc:"`、`MAX_CC_USERS=20`。
- **接口层（`oa-boot`）**：`WorkflowQueryController` 暴露 `GET /api/v1/workflow/tasks/todo`、`/tasks/done`、`/instances/started`、`/instances/cc`，分别要求 `workflow:task:todo`、`workflow:task:done`、`workflow:instance:started`、`workflow:instance:cc-list`，只读不加 `@OperationLog`；`WorkflowExecutionController` 新增 `POST /api/v1/workflow/instances/{processInstanceId}/cc`（`workflow:instance:cc`，操作日志 `抄送流程`/`UPDATE`），请求 DTO `SendCcRequest`（`users` 1~20 个正整数、`comment` ≤500），支持可选 `Idempotency-Key`。
- **版本与迁移**：OpenAPI 升至 `v0.7.0`；无新增 Flyway 迁移（仍为 V1–V3），无种子数据；`WorkflowDefinitionHttpIT`、`WorkflowExecutionHttpIT` 的版本断言同步为 `v0.7.0`。接口契约见 `docs/API.md` §4.16。

### 11.2 查询口径与实现

- **我的待办**：使用 Flowable `NativeTaskQuery` 原生 SQL 查询 `ACT_RU_TASK`（别名 `T`）关联 `ACT_RE_PROCDEF`、`ACT_RU_EXECUTION`、`ACT_RU_IDENTITYLINK`、`ACT_RU_VARIABLE`：
  - 命中条件：`T.ASSIGNEE_ = 当前用户`，或存在 `addSign` 任务身份链接（`ACT_RU_IDENTITYLINK` 中 `TASK_ID_=T.ID_`、`TYPE_='addSign'`、`USER_ID_=当前用户`），或任务局部变量 `wfAddSignParticipants` 逗号列表包含当前用户（MySQL `FIND_IN_SET`）；同时排除 `wfAddSignApproved` 已包含当前用户的记录。
  - 委派 `PENDING` 期间 `assignee` 为被委派人、`owner` 为原办理人，因此仅被委派人待办可见；被委派人同意（`resolveTask`）后 `assignee` 回到原办理人，原办理人重新可见。
  - 过滤：`processDefinitionKey` 精确、`businessKey` 模糊（`LK.BUSINESS_KEY_`）、`taskName` 模糊；排序 `T.CREATE_TIME_ DESC, T.ID_ DESC`。
  - **实现注意**：Flowable 8 `NativeTaskQuery.count()` 直接执行传入 SQL 并按 long 映射结果，不能先把 `SELECT T.* ...` 交给 `.count()`（会因列 `ID_` 为 UUID 报 `NumberFormatException`）；必须分别构造 `SELECT COUNT(*) ...` 与 `SELECT T.* ... ORDER BY ...` 两个 `NativeTaskQuery`。
  - 分页后一次批量加载流程变量（`formKey`、`initiatorName`）、历史流程元数据与任务局部变量（`wfAddSignParticipants`/`wfAddSignApproved`/`wfUrgeCount`），映射 `TodoTaskItem`；`pendingUserIds` 为全部尚未同意的参与人（含原办理人）；`delegationState` 仅在 `DelegationState.PENDING` 时输出 `PENDING`（委派退回后 Flowable 可能保留 `RESOLVED`，统一归一为 `null`）；`suspended` 取任务挂起状态。
- **我的已办**：读取 `taskService.getCommentsByType("approve")` 与 `("reject")`，过滤 `userId=当前用户`，关联历史任务与历史流程（含流程变量）补全名称/业务标识/发起人，按 `processDefinitionKey` 精确、`businessKey`/`taskName` 模糊、`action`（忽略大小写，非法值 `400/40000`）过滤后按评论时间倒序、评论 ID 倒序内存分页。普通同意、加签中间同意与委派 `resolve` 退回均计入；转办/加签/委派/催办/撤回不计入。`processStatus` 为流程当前状态，`processFinished = endTime != null`。
- **我发起的**：`historyService.createHistoricProcessInstanceQuery().startedBy(当前用户)`，支持 key 精确、businessKey 模糊、`finished`（`true`→`finished()`，`false`→`unfinished()`），`includeProcessVariables()`，按启动时间倒序、实例 ID 倒序分页；批量加载未结束实例的活动任务（按任务创建时间升序）填充 `activeTaskIds`/`activeTaskNames`。
- **抄送我的**：读取 `taskService.getCommentsByType("cc:" + 当前用户)`，同一流程保留最新一条抄送，按抄送时间倒序；加载对应历史流程支持 key/businessKey/finished 过滤并内存分页，映射 `CcProcessItem`（`ccFromId`、`ccMessage`、`ccAt`）。
- **流程状态派生 `resolveProcessStatus`**：`endTime == null` → `RUNNING`；已结束且存在 `withdraw` 评论 → `WITHDRAWN`；`deleteReason` 以“驳回”开头 → `REJECTED`；其他非空 `deleteReason` → `WITHDRAWN`；否则 `COMPLETED`。同一次请求内按实例 ID 缓存状态查询结果。
- **用户隔离**：所有查询严格按 JWT 解析的当前用户 ID 过滤，不提供跨用户/管理员全局视角，也不经过 MyBatis `@DataPermission`；Flowable `ACT_*` 表不参与数据权限拦截。

### 11.3 抄送命令设计

- **校验**：`users` 1~20 个正整数、去重、不能包含当前操作人（`不能抄送给自己`）、每个用户须存在未删除且启用（`抄送用户不存在或已停用: <id>`）；说明 ≤500；仅运行中流程实例可抄送（不存在 404 `流程实例不存在: <pid>`；已结束 409 `流程实例已结束，无法抄送`）。
- **持久化**：为每个新接收人写入一条 Flowable 历史评论 `taskService.addComment(null, pid, "cc:" + userId, messageOr("抄送"))`，评论作者为当前操作人。不使用运行期身份链接，因为 Flowable 流程结束时会删除运行期身份链接并同步清理历史身份链接，无法支撑结束后查询。
- **幂等与并发**：复用 `executeLocked("instance:" + pid, ...)`（Redis 锁 `oa:wf:lock:*`，TTL 15 秒）；幂等键 `idempotencyKey("cc:" + pid, operator, 排序用户CSV, requestId)`，TTL 10 分钟，事务提交后写入/重放；已抄送过的接收人不重复写评论，全部已存在时返回 `newlyCcUserIds=[]`、`idempotentReplay=true`。
- **边界**：暂不支持撤回抄送、已读状态、抄送通知推送；仅运行中流程可抄送，已结束后只能查询。

### 11.4 测试与验证结果（2026-12-24）

- 单元测试：`WorkflowServiceTest` **25/25 PASS**（新增 `ccWritesRecipientCommentsAndReplaysIdempotently`、`ccRejectsInvalidUsersAndUnavailableProcess`）；全量 `.\mvnw.cmd -B test` → 7 模块 BUILD SUCCESS，**110/110 PASS**（`oa-common` 5；`oa-boot` 105）。
- 真实环境集成测试：`WorkflowQueryHttpIT` **5/5 PASS**（真实 MySQL 8.4.13 + Redis 7.4.12 + 随机端口嵌入式 Tomcat，9700 段临时 RBAC 18 个菜单节点含 5 个新权限，BPMN `oaWfItQueryFlow` 两节点流程）：
  1. 我的待办：委派 `PENDING` 仅被委派人可见、`resolve` 后回到原办理人；转办后新办理人可见；加签参与人待办、`pendingUserIds` 随同意递减且已同意者剔除；原办理人加签完成后仍需确认；流程 key/业务标识/任务名过滤与分页排序；不同用户严格隔离；
  2. 我的已办：普通同意、驳回、加签中间参与人同意、委派 `resolve` 退回均计入；转办/加签/委派/催办/撤回不计入；`action`、`taskName`、`businessKey` 过滤；分页与时间倒序；非法 `action` 400/40000；
  3. 我发起的：`COMPLETED`/`RUNNING`/`WITHDRAWN`/`REJECTED` 状态派生、运行中实例活动任务、`finished=true/false` 过滤、`processDefinitionKey`/`businessKey` 过滤分页；
  4. 抄送与抄送我的：写 `cc:<userId>` 评论并返回 `newlyCcUserIds`；抄送自己的校验、停用用户、空用户、用户不存在、超长说明、已结束流程 409；同幂等键重放与重复抄送自然幂等；追加新接收人；流程完成/撤回/驳回后抄送我的仍可查；同一流程多次抄送只保留最新；`finished`/key/businessKey 过滤与分页；
  5. 权限/校验/审计/OpenAPI：无按钮权限 4 个查询与抄送接口全部 403 且不写操作日志；未认证 401；分页/过滤参数校验 400/40001；只读查询不写 `sys_oper_log`；抄送操作日志字段（模块 `流程执行`、操作 `抄送流程`、类型 `UPDATE`）；`/v3/api-docs` 为 `v0.7.0` 且包含 5 个新路径；测试后 Flowable 运行/历史/评论/变量/身份链接表、9700 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行，Redis `oa:auth:*` 与 `oa:wf:*` 无残留。
- 全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）：**43/43 PASS**（`WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）。
- 清理核验：验证结束后 `docker compose down` 停止 MySQL/Redis 容器，3307/6379 端口释放；Flyway 仍为 V1–V3，无新增迁移。

### 11.5 已知边界与后续事项

- 待办原生 SQL 使用 MySQL `FIND_IN_SET` 与 Flowable 默认表名/列名，仅适配 MySQL 8.4；若未来切换数据库或修改 Flowable 表前缀需同步调整 SQL。
- 已办与抄送我的当前通过 `taskService.getCommentsByType` 读取评论后在应用层过滤/分页；评论量大时存在内存与延迟风险，Task4.5 审批记录表落库后应切换为 SQL 分页查询并保持相同语义。
- 流程结束状态按请求内缓存逐条查询 `withdraw` 评论（每页最多 100 条），后续可批量优化；用户撤回原因若以“驳回”开头且无评论的极端情况可能误判，正常经 `WorkflowService.withdraw` 均写 `withdraw` 评论不会触发。
- 待办口径仅适配 MySQL 且假设加签参与人/已同意变量为逗号分隔的字符串；加签共同签人门槛仍是服务层约束。
- 5 个新权限的菜单/按钮种子数据留待 Task10.2；前端待办/已办/我发起/抄送列表页面不在本轮范围。
- 本轮不提前开发 Task4.5–4.6，等待用户批准继续。

---

## 12. 业务绑定、流程变量快照与审批记录落库实现（Task4.5）

### 12.1 模块划分与数据表

- **Flyway V4**：`backend/oa-boot/src/main/resources/db/migration/V4__init_workflow_tracking.sql` 新增三张 OA 业务表（InnoDB + `utf8mb4_0900_ai_ci`，逻辑引用不建外键，避免业务单据删除或 Flowable 历史清理阻断追踪数据）：
  - `wf_business_binding`：业务单据绑定。每次成功启动流程写一条，保存 `business_key`、`business_type`、`form_key`、流程定义 ID/key、`process_instance_id`（唯一）、`process_status`（`RUNNING/COMPLETED/WITHDRAWN/REJECTED`）、发起人 ID/姓名/部门快照、`started_at/finished_at`；同一 `business_key` 可因重新发起有多条绑定，默认取最新（`id` 最大），历史按 `process_instance_id` 精确查询。
  - `wf_process_variable`：启动时全部流程变量快照（标准变量 + 调用方业务变量），`UNIQUE(process_instance_id, variable_key)`；`variable_type` 取 `STRING/BOOLEAN/NUMBER`，`value_text` 保存文本值（数值用十进制规范文本精确保存）。
  - `biz_approval_record`：追加式业务侧审批记录，覆盖 `START/APPROVE/REJECT/WITHDRAW/TRANSFER/ADD_SIGN/DELEGATE/URGE/CC` 全部动作，保存流程/任务快照、`result_status`、`operator_id`、`target_user_id`、`target_node`、Flowable `comment_id`、有效 `comment_text`（含默认文案）、`occurred_at DATETIME(3)`；索引 `(process_instance_id, occurred_at, id)`、`(operator_id, action, occurred_at, id)` 支持详情时间线与我的已办 SQL 分页。
- **领域服务（`oa-workflow`）**：`WorkflowTrackingService` 封装写入与查询：`recordStart`（绑定 + 变量快照 + `START` 记录）、`recordAction`（全部动作审批记录）、`updateProcessStatus`、`findLatestBindingByBusinessAndForm`、`findBinding`、`listVariables`、`pageDoneRecords`、`toInstantForQuery`；实体 `WorkflowBusinessBinding`、`WorkflowProcessVariable`、`BizApprovalRecord` 及对应 MyBatis-Plus Mapper；`oa-workflow/pom.xml` 新增 `mybatis-plus-spring-boot4-starter` 依赖（版本由父 pom 管理，`@MapperScan("com.oa.**.mapper")` 已覆盖新 Mapper）。
- **命令接入（`WorkflowService`）**：构造器注入 `WorkflowTrackingService`；启动在保存幂等结果前写绑定/变量/`START`；同意（普通/加签/委派退回）、驳回（终止/回退节点）、撤回、转办、加签、委派、催办、抄送均在原有评论/状态变更后写审批记录；流程进入终态（`COMPLETED`/`REJECTED`/`WITHDRAWN`）时同步更新绑定状态与 `finished_at`。所有追踪写入与 Flowable 命令在同一 Spring 事务内；幂等重放、失败命令不写记录。
- **查询接入**：`WorkflowQueryService.pageDoneTasks` 改为调用 `trackingService.pageDoneRecords`（`operator_id=当前用户 AND action IN ('APPROVE','REJECT')`，数据库分页，按 `occurred_at DESC, id DESC`），当前页再批量回查历史流程补全流程当前状态/名称/`formKey`/发起人，语义与 Task4.4 保持一致；新增 `getBusinessBinding(businessKey, processInstanceId)` 返回 `BusinessBindingDetail`。
- **接口与 DTO（`oa-boot`）**：`StartProcessRequest` 新增可选 `businessType`（`@Size(max=64)`），`WorkflowExecutionController.start` 调六参 `startProcess(...)`；`WorkflowQueryController` 新增 `GET /api/v1/workflow/business-bindings/{businessKey}`（`@PreAuthorize("hasAuthority('workflow:binding:query')")`，可选 `processInstanceId`，只读不加 `@OperationLog`）；新增 `BusinessBindingDetail`；OpenAPI 升至 `v0.8.0`，`WorkflowDefinitionHttpIT`/`WorkflowExecutionHttpIT`/`WorkflowQueryHttpIT` 版本断言同步为 `v0.8.0`。

### 12.2 关键语义与边界

- **变量编码**：字符串原样（≤2000 字符）；布尔 `true/false`；数字中 `BigDecimal/Integer/Long/Short/Byte/BigInteger` 用 `new BigDecimal(toString)`，`Double/Float` 先校验有限值，零归一为 `"0"`，其余 `stripTrailingZeros().toPlainString()`（如 `6000.50` → `"6000.5"`）；`null` 或不支持类型直接拒绝启动（`400/40000`）。读取时 `BOOLEAN` 还原布尔，`NUMBER` 匹配整数正则且可 `Long.parseLong` 时还原 `Long`，否则 `BigDecimal`，解析失败回退原文；`STRING` 原样；`variables` 按变量名升序返回不可变 `LinkedHashMap`。
- **businessType 回退**：显式 `businessType` → `formKey`（长度 ≤64）→ 流程定义 key；仅用于业务分类，不参与流程路由。
- **三参重载 `startProcess(businessKey, formKey, variables)`**：优先从 `wf_business_binding` 查询同 `businessKey + formKey` 最新绑定的流程定义 key 启动；无历史绑定时回退把 `formKey` 当流程 key（兼容旧行为）。HTTP 启动仍显式传 `processDefinitionKey`。
- **审批记录字段口径**：`comment_text` 保存有效文案（含默认“同意”/“驳回”/“抄送”/“发起人撤回”等），`comment_id` 保存 Flowable `addComment` 返回的评论 ID；`task_name` 截 255、`task_definition_key` 截 128；加签/抄送按目标用户逐人写一行（共用 `comment_id/comment_text`）；撤回记录首个活动任务的 `task_id/task_name/task_definition_key` 快照；驳回终止 `target_node=null`，驳回到节点写 `target_node`；`result_status` 见 `docs/API.md` §4.17 表。
- **状态流转**：`START` 时若流程直接结束（无用户任务）绑定 `COMPLETED` 并写 `finished_at`；普通同意结束/加签全部同意结束写 `COMPLETED`；驳回终止写 `REJECTED`；撤回写 `WITHDRAWN`；流程仍运行不写 `finished_at`。`updateProcessStatus` 找不到绑定记录时静默跳过（兼容历史流程实例）。
- **时间语义**：Java 侧使用 `Instant`，写入/查询按 `ZoneId.systemDefault()` 转 `LocalDateTime`（本机与 JDBC `serverTimezone=Asia/Shanghai` 一致，均为 +8）；`occurred_at` 保留毫秒。
- **事务与幂等**：追踪写入位于 `WorkflowService` 原有锁内事务，命令失败整体回滚；幂等重放直接返回首次结果，不进入记录逻辑；`WorkflowQueryService.pageDoneTasks` 仅以 `biz_approval_record` 为索引源，`commentId`/`taskName`/`taskDefinitionKey`/`comment` 来自记录快照，流程状态来自历史流程。
- **访问控制**：绑定详情仅由按钮权限 `workflow:binding:query` 控制，不限制仅发起人本人（业务追踪视角）；只读不写 `sys_oper_log`；`workflow:binding:query` 种子数据留待 Task10.2。

### 12.3 测试与验证结果（2026-12-24）

- 单元测试：新增 `WorkflowTrackingServiceTest` **6/6 PASS**（绑定/变量/START 写入；结束命令写 `finished_at/COMPLETED`；字段映射与长任务名截断；变量类型编解码；最新/历史绑定查询；非法变量值拒绝）；`WorkflowServiceTest` 26/26 PASS（构造注入 mock `WorkflowTrackingService`，覆盖启动绑定/变量写入、三参重载按绑定解析 key、同意普通/结束、委派退回、驳回终止、撤回、抄送各动作记录与状态更新，以及幂等重放仅记录一次）；全量 `.\mvnw.cmd -B test` / `clean package` → 7 模块 BUILD SUCCESS，**117/117 PASS**（`oa-common` 5；`oa-boot` 112）。
- 真实环境集成测试：`WorkflowTrackingHttpIT` **4/4 PASS**（MySQL 8.4.13 + Redis 7.4.12 + 随机端口 Tomcat，9800 段临时 RBAC 19 个菜单节点含新权限 `workflow:binding:query`，BPMN `oaWfItTrackFlow`）：
  1. 启动落库：显式 `businessType=leave`/`formKey=leaveForm`/多类型变量 → 绑定详情字段完整、变量 12 行（`days=3`、`amount=6000.5`、`urgent=true`、`reason=年假` 及 6 个标准变量）、`START` 记录字段正确；未传 `businessType/formKey` 回退流程 key、5 个标准变量；`businessType` 65 字符 `400/40001` 不落库；基础用户 403、未认证 401；
  2. 全动作与状态流转：同意到完成（`APPROVE/APPROVED`→`APPROVE/COMPLETED`、绑定 `COMPLETED`、`finished_at` 非空、幂等重放不重复写）；驳回终止（默认“驳回”、绑定 `REJECTED`）；转办→加签→加签人同意 `SIGN_PENDING`→办理人同意 `APPROVED`→催办→抄送 3 行（重复抄送不新增、部分新增仅 1 行）→撤回（绑定 `WITHDRAWN`），逐行校验动作/结果/操作人/目标用户/任务名/文案/`comment_id` 顺序与值；委派→`DELEGATE_RESOLVED`→`APPROVED`→总经理驳回回退 `REJECTED_TO_NODE`（`target_node=deptApprove`、绑定仍 `RUNNING`）；越权失败不写记录；
  3. 已办数据源：转办+抄送后办理人已办为 0（`biz_approval_record` 中其仅 `TRANSFER`/`CC`）；加签/被委派参与人同意计入；流程结束后已办流程状态更新为 `COMPLETED`；首页记录 `commentId` 在 `ACT_HI_COMMENT` 命中；已办总数与 SQL 统计一致；
  4. 绑定历史/错误/权限/OpenAPI：同一 `businessKey` 撤回后再次发起 → 默认返回最新 `RUNNING`、指定旧 `processInstanceId` 返回 `WITHDRAWN` 且 `finished=true`、数据库 2 条绑定 16 条变量；不存在 `404/40400` `业务绑定不存在: <key>`、实例不匹配 `404/40400` `业务绑定不存在: <key> / <pid>`、超长 key/pid `400/40001`、基础用户 `403/40300`、未认证 `401/40100`、有权限其他用户可查、绑定查询不写 `sys_oper_log`；`/v3/api-docs` 为 `v0.8.0` 且包含 `/api/v1/workflow/business-bindings/{businessKey}`；测试后三张追踪表与 Flowable/ACT 表、9800 段 RBAC、日志、Redis 均 0 残留。
- 全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）：**47/47 PASS**（`WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 自动应用 V4，既有执行/查询 IT 清理与残留断言已加入三张追踪表。
- 清理核验：验证结束后 `docker compose down` 停止 MySQL/Redis 容器，3307/6379 端口释放；三张新表与 ACT 表均无测试残留。

### 12.4 已知边界与后续事项

- `biz_approval_record` 为追加式记录，目前无独立清理/归档任务；测试与运维清理需按 `business_key` 或 `operator_id` 范围同时清理 `biz_approval_record`、`wf_process_variable`、`wf_business_binding`。
- 流程变量快照仅保存启动时点值；流程运行中由 Flowable 更新的变量不回流本表（本任务定位为启动快照）。后续如需运行期变量审计，可扩展事件监听写入。
- `wf_business_binding.process_status` 由 `WorkflowService` 命令路径更新；绕过 `WorkflowService` 直接在 Flowable 中结束实例不会同步状态（未来可增加 Flowable 全局事件监听补偿）。
- 我的已办现在依赖 `biz_approval_record`，Task4.5 之前已存在的历史评论不会回填到本表；生产若需迁移旧数据需一次性回填脚本（本项目尚无历史生产数据）。
- `workflow:binding:query` 权限种子与前端追踪页面不在本轮范围；本轮不提前开发 Task4.6 节点状态与流转记录 API，等待用户批准继续。

---

## 13. 流程图节点状态与流转记录实现（Task4.6）

### 13.1 模块划分与接口

- **领域服务（`oa-workflow`）**：新增 `WorkflowDiagramService`，注入 `RepositoryService`、`HistoryService`、`RuntimeService`、`TaskService` 与 `WorkflowTrackingService`；提供 `getDiagram(processInstanceId)` 与 `getTransitions(processInstanceId)` 两个只读方法。`WorkflowTrackingService` 新增 `listApprovalRecords(processInstanceId)`，按 `occurred_at ASC, id ASC` 读取 `biz_approval_record` 全部动作记录；不新增表、不新增 Flyway 迁移（仍为 V1–V4）。
- **DTO（`oa-workflow`）**：`WorkflowDiagram`（流程摘要 + `nodes` + `edges`）、`DiagramNode`、`DiagramEdge`、`WorkflowTransitions`（流程摘要 + `records`）、`TransitionRecord`，均为不可变 record 并在紧凑构造器兜底 null 列表为不可变空列表。
- **接口（`oa-boot`）**：`WorkflowQueryController` 新增 `GET /api/v1/workflow/instances/{processInstanceId}/diagram` 与 `GET /api/v1/workflow/instances/{processInstanceId}/transitions`，路径参数 `@Size(max=128)`，共用 `@PreAuthorize("hasAuthority('workflow:instance:diagram')")`，只读不加 `@OperationLog`；仅按按钮权限控制，不限制必须为发起人或参与人。OpenAPI 升至 `v0.9.0`，既有 4 个 HTTP IT 的版本断言同步更新；`workflow:instance:diagram` 菜单/按钮种子留待 Task10.2。

### 13.2 关键语义与边界

- **模型读取**：`repositoryService.getBpmnModel(processDefinitionId)` 读取主流程 `getMainProcess()`，按 `getFlowElements()` 顺序收集顶层 `FlowNode` 与 `SequenceFlow`（子流程内部不展开，`SUB_PROCESS` 作为单节点）。节点类型映射使用 Flowable 8 BPMN 模型类：`StartEvent/EndEvent/BoundaryEvent/IntermediateCatchEvent/ThrowEvent/UserTask/ServiceTask/ScriptTask/ManualTask/ReceiveTask/SendTask/BusinessRuleTask/CallActivity/SubProcess/ExclusiveGateway/ParallelGateway/InclusiveGateway/EventGateway/ComplexGateway`（Flowable 8 模型已更名为 `ThrowEvent` 与 `EventGateway`，不再使用旧版 `IntermediateThrowEvent`/`EventBasedGateway`）；分类按 `*_EVENT → EVENT`、`*_GATEWAY → GATEWAY`、其余任务类 `TASK`、未知 `FLOW_NODE → OTHER`。
- **节点状态**：活动任务（`taskService.createTaskQuery().processInstanceId(pid)` 按 `taskDefinitionKey`）与未结束执行实例（`runtimeService.createExecutionQuery().processInstanceId(pid)` 按 `activityId`）合并得到当前活动节点集合；`activeNodeIds` 按模型节点顺序输出并追加模型外活动节点。历史活动按 `startTime`、`transactionOrder`、ID（数值优先）升序；每节点以最新一次访问判定：活动优先 `ACTIVE`；无历史访问 `NOT_STARTED`；`endTime != null && deleteReason` 为空为 `COMPLETED`；存在 `deleteReason` 或未正常结束为 `TERMINATED`。`visitCount` 为历史访问次数（驳回到节点后再次进入会累加），`durationInMillis` 累加已完成访问耗时；`assigneeId` 取活动任务办理人，无活动任务回退最近历史 `assignee/completedBy`；`ownerId` 与 `activeTaskIds` 仅来自当前活动任务。
- **连线状态**：优先读取历史活动实例中 `activityType == "sequenceFlow"`（忽略大小写）按 `activityId` 精确累加 `traversedCount` 与最近流转时间；若历史级别未记录顺序流活动实例，则按相邻节点历史活动序列反推：存在直接顺序流直接标记，缺失中间网关记录时在 BPMN 顺序流图中 BFS 求最短有向路径并标记路径上的全部顺序流；同一节点连续访问（如循环）跳过；驳回到无 BPMN 连线的前序节点不会虚构连线。`defaultFlow` 读取网关 `defaultFlow` ID 集合，`conditionExpression` 输出原始表达式，`traversedCount > 0` 即 `TAKEN`。
- **流程状态与耗时**：`status` 派生口径与 `WorkflowQueryService` 一致（运行中 `RUNNING`；结束后有 `withdraw` 评论为 `WITHDRAWN`；`deleteReason` 以“驳回”开头为 `REJECTED`；其余 `COMPLETED`）；`finished = endTime != null`；运行中 `durationInMillis=null`，已结束优先取历史流程耗时，缺失或为 0 而时间差大于 0 时按起止时间补算。`formKey`/`initiatorName` 来自历史流程变量（查询时 `includeProcessVariables()`），`initiatorId` 优先 `startUserId` 再回退 `initiatorUserId` 变量。
- **流转记录**：读取 `biz_approval_record` 按 `occurred_at ASC, id ASC`；`START` 且 `task_definition_key` 为空时 `nodeId` 取主流程第一个 `StartEvent` 的 ID；`nodeName` 优先 BPMN 模型节点名，模型不可用或无名称时回退记录 `task_name` 再回退节点 ID；`targetNodeName` 按模型解析 `target_node`（模型不可用时回退 `target_node` 原值）；`operatorId/targetUserId` 输出字符串；`occurredAt` 通过 `WorkflowTrackingService.toInstantForQuery` 转为 UTC `Instant`；旧流程无审批记录时返回空 `records`，模型加载失败时流转记录接口降级使用任务名快照而不阻断，流程图接口模型缺失返回 `404/40400`。
- **错误与权限**：空白或超过 128 字符的 `processInstanceId` 返回 `400`（Bean Validation 为 `40001`，服务层为 `40000`）；流程实例不存在返回 `404/40400 流程实例不存在: <pid>`；无 `workflow:instance:diagram` 权限 `403/40300`，未认证 `401/40100`；只读不写 `sys_oper_log`。

### 13.3 测试与验证结果（2026-12-24）

- 单元测试：新增 `WorkflowDiagramServiceTest` **6/6 PASS**：运行中流程节点/连线状态与活动任务；历史 `sequenceFlow` 优先与撤回评论触发 `WITHDRAWN` + 节点 `TERMINATED`；无网关历史记录时按最短路径回退推导默认分支 `TAKEN`；流转记录 `START` 开始事件节点名、普通节点名与驳回目标节点名解析；模型缺失时流转记录回退任务名；未知实例 `404` 与空白/超长 ID `400`。全量 `.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，本次实测单元测试 **128/128 PASS**（`oa-common` 5 + `oa-boot` 123，含新增 6 项），生成可执行 `oa-boot-0.1.0-SNAPSHOT.jar`。
- 真实环境集成测试：`WorkflowDiagramHttpIT` **3/3 PASS**（MySQL 8.4.13 + Redis 7.4.12 + 随机端口 Tomcat，9900 段临时 RBAC 20 个菜单节点含 `workflow:instance:diagram`，BPMN `oaWfItDiagramFlow` 含排他网关条件分支与默认分支）：
  1. 流程图与条件分支全流程：初始 `deptApprove` 活动（办理人 `9901`、`activeTaskIds` 含任务 ID）、开始节点完成、网关/总经理/结束未到达、`flowStart` `TAKEN`、`flowEndDirect` 为默认分支且 `flowToGm` 带 `amount` 条件表达式；无关管理员可查两接口；部门同意后进入总经理节点（`deptApprove`/`amountGateway` `COMPLETED`、`gmApprove` `ACTIVE`、三条路径连线 `TAKEN` 且默认分支仍 `NOT_TAKEN`）；总经理同意后流程 `COMPLETED`、全部节点 `COMPLETED`、`flowGmToEnd` `TAKEN`；流转时间线依次为 `START`（开始/开始）、`APPROVE`（`deptApprove`/部门审批）、`APPROVE`（`gmApprove`/总经理审批），任务 ID、操作人、结果状态、文案与评论 ID 正确；
  2. 默认分支、驳回回退、撤回与驳回终止：金额 500 经默认分支直达结束（`gmApprove` `NOT_STARTED`、`flowToGm`/`flowGmToEnd` `NOT_TAKEN`、`flowEndDirect` `TAKEN`）；金额 2000 总经理驳回到 `deptApprove` 后部门节点 `ACTIVE` 且 `visitCount=2`、新活动任务、原总经理节点 `TERMINATED` 且 `deleteReason` 非空、时间线 `REJECT` 记录解析 `targetNodeName=部门审批`；随后撤回流程 `WITHDRAWN`、部门节点 `TERMINATED`、`WITHDRAW` 记录节点为部门审批；驳回终止流程 `REJECTED`、总经理节点 `TERMINATED`、结束节点未到达；
  3. 权限/错误/旧流程/OpenAPI：基础用户两接口 `403/40300`、未认证 `401/40100`、不存在 `404/40400`、129 字符 ID `400/40001`；删除审批记录后流转时间线返回空数组而流程图仍可渲染；两接口均不写 `sys_oper_log`；`/v3/api-docs` 为 `v0.9.0` 且包含两条新路径。
- 全量集成测试（`OA_RUN_MYSQL_IT=true`，`*IT`）：**50/50 PASS**（`WorkflowDiagramHttpIT` 3 + `WorkflowTrackingHttpIT` 4 + `WorkflowQueryHttpIT` 5 + `WorkflowExecutionHttpIT` 7 + `WorkflowDefinitionHttpIT` 7 + `DataPermissionMysqlIT` 12 + `PermissionHttpIT` 10 + `FlowableIntegrationIT` 2）；Flyway 保持 V1–V4，无新增迁移。
- 清理核验：`WorkflowDiagramHttpIT` 通过 `assertNoResidue` 校验 Flowable 运行/历史/活动/评论表、三张追踪表、9900 段临时 RBAC 与日志/Redis 均 0 残留；验证后 `docker compose down`，3307/6379/8080 均未监听。

### 13.4 已知边界与后续事项

- 流程图仅展开主流程顶层节点与顺序流；子流程、多实例、边界事件内部细节暂不展开（边界事件作为独立顶层节点或随模型元素出现时仅展示节点本身）。
- 历史顺序流未记录时的相邻活动反推依赖 BPMN 拓扑；若并行分支网关未被历史记录且两分支均通往同一后续节点，最短路径仅能标记其中一条，存在不确定性；Flowable 默认会记录网关活动实例，实测条件分支与默认分支均正确。后续如需严格还原并行/复杂分支可提高 Flowable 历史级别或扩展事件监听采集。
- 流程图接口每次查询当前实例全部历史活动实例与运行期任务/执行，适用于单实例详情页；暂未提供跨实例批量聚合或缓存。
- `workflow:instance:diagram` 权限种子与 Task6.3 前端流程时间线/SVG 玻璃胶囊节点图不在本轮范围；不提供图片/坐标布局数据（前端按 BPMN 拓扑或固定坐标自行排布，`nodes/edges` 已包含完整拓扑与状态）。
- 本轮不提前开发 Task5.1，等待用户批准继续。

## 14. 并行多实例会签与 LIST 变量支持（Task5.4）

### 14.1 `List<String>` 流程变量

- `WorkflowService.validateVariableValue` 在传入 `List<?>` 时校验：列表非空、最多 `MAX_LIST_VARIABLE_ITEMS=20` 项、每项必须为非空字符串、长度 ≤`MAX_LIST_ITEM_LENGTH=128`、不含英文逗号与 `\r`/`\n`；不支持的值类型错误文案更新为「仅支持字符串、布尔值、数字或字符串列表」。
- `WorkflowProcessVariable` 新增 `TYPE_LIST="LIST"`；`WorkflowTrackingService` 快照时将 `List<String>` 以英文逗号拼接写入 `wf_process_variable.value_text`，读取时还原为 `List<String>`；Flyway V8 重建 `chk_wf_process_variable_type` 允许 `LIST`。
- 用途：采购/用印流程的 `financeApprovers`（字符串用户 ID 列表）作为并行多实例集合；`WorkflowExecutionHttpIT` 中旧的「列表变量不支持」断言同步改为「Map 等不支持类型返回 400 + 新错误文案」。

### 14.2 财务会签并行多实例

- `processes/purchaseFlow.bpmn20.xml`、`processes/sealFlow.bpmn20.xml` 的 `financeCountersign` 用户任务声明：
  `multiInstanceLoopCharacteristics isSequential="false" flowable:collection="${financeApprovers}" flowable:elementVariable="financeApprover"`，`assignee="${financeApprover}"`，显式 `completionCondition` 为 `${nrOfCompletedInstances == nrOfInstances}`（全员同意才推进；任一实例驳回按 Flowable 语义终止并回退/结束）。
- 审批人集合由 `ProcurementApprovers.resolveFinanceCountersign` 生成：启用角色 `FINANCE` 下全部启用用户，剔除申请人、去重、按用户 ID 升序，最少 `min-countersign-users`（默认 2）、最多取前 `max-countersign-users`（默认 20）人。

### 14.3 并行多实例异步离开竞态与修复（关键）

- **现象**：`PurchaseSealApplicationHttpIT` 中两位财务会签人依次同意，第 2 人同意时返回 `409/40900 流程状态已被其他操作变更`（低额分支在完成会签后直接结束流程时必现；高额分支转总经理时先前未触发）。
- **根因**：Flowable 8 默认 `parallelMultiInstanceAsyncLeave=true`。非最后一位会签人同意时，引擎不直接同步完成多实例，而是投递 `parallel-multi-instance-complete` 异步作业，由异步执行器更新多实例计数与执行记录；下一次审批请求（下一位会签人同意）在异步作业尚未提交时读到旧执行版本，与异步作业并发更新冲突触发 `FlowableOptimisticLockingException`。通过临时开启 Flowable SQL DEBUG 日志确认异步作业与任务完成并发。
- **修复**：新增 `oa-workflow/.../config/FlowableMultiInstanceConfig.java`，注册 `EngineConfigurationConfigurer<SpringProcessEngineConfiguration>`（bean 名 `parallelMultiInstanceSyncLeaveConfigurer`），调用 `setParallelMultiInstanceAsyncLeave(false)`，使每个并行实例在审批事务内同步落库，会签推进不再依赖异步作业。
- **验证**：`FlowableMultiInstanceConfigTest` 2 项（Flowable 8 默认值为 `true`，应用 configurer 后为 `false` 且 bean 生效）；`PurchaseSealApplicationHttpIT` 连续两人会签 6/6 通过；全量 `*IT` 回归通过。
- **边界**：该配置对所有并行多实例生效（当前仅采购/用印财务会签使用）；若未来使用并行多实例并依赖异步离开提升吞吐，需要单独评估并回归会签顺序用例。

## 15. 流程终态事件与业务回调（Task5.5）

### 15.1 领域事件 `WorkflowProcessEndedEvent`

- 位置：`oa-workflow/src/main/java/com/oa/workflow/event/WorkflowProcessEndedEvent.java`；字段 `processInstanceId`、`processDefinitionId`、`processDefinitionKey`、`businessKey`、`formKey`、`businessType`、`finalStatus`（`COMPLETED`/`REJECTED`/`WITHDRAWN`）、`action`（`START`/`APPROVE`/`REJECT`/`WITHDRAW`）、`operatorId`、`occurredAt`。
- `WorkflowService` 构造注入 `ApplicationEventPublisher`；在 `startProcessInternal`（仅流程启动即结束）、`completeApprovedResult`（仅流程结束）、`rejectInternal`（驳回终止或退回后结束）、`withdrawInternal` 调用 `publishProcessEnded(...)`。非终态（同意后仍有后续任务、驳回至中间节点重新产生待办）不发布事件。
- 事件中的 `businessType`/`formKey` 优先读取 `WorkflowTrackingService.findBinding(businessKey, pid)` 的绑定快照；无绑定时仍发布事件且对应字段可为 `null`。`operatorId` 由字符串用户 ID 解析为 `Long`，无法解析/缺失时为 `null`。

### 15.2 监听器与事务边界

- `oa-business/.../callback/WorkflowBusinessCallbackListener` 使用 `@EventListener` + `@Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)`，同步接收事件并分发到首个 `supports(event)` 为真的 `BusinessProcessCallbackHandler`；无匹配处理器/空事件时静默忽略。
- 监听器必须加入 `WorkflowService` 命令已开启的 Spring 事务：Flowable 任务完成/删除运行实例、历史评论、`wf_business_binding` 状态更新、`biz_approval_record` 写入、业务单据状态与年假余额更新在同一物理事务内提交或回滚。处理器抛出异常（如年假余额条件更新 0 行抛 `BusinessException(CONFLICT, ...)`）会让审批接口返回 `409/40900` 并整笔回滚；失败不写入 Redis 幂等结果，修正后可用同一 `Idempotency-Key` 重试。
- 处理器匹配与状态映射：`AbstractBusinessProcessCallbackHandler` 校验 `businessKey`/`processInstanceId` 非空、`finalStatus` 可映射，并按 `businessType`/`formKey`/`processDefinitionKey` 任一忽略大小写匹配；`ProcessCallbackSupport` 将 `COMPLETED → APPROVED`、`REJECTED → REJECTED`、`WITHDRAWN → WITHDRAWN`。
- 业务处理器：`LeaveProcessCallbackHandler`（状态 + 年假余额结算/释放）、`ExpenseProcessCallbackHandler`（状态，`payment_status` 保持 `UNPAID`）、`PurchaseProcessCallbackHandler`/`SealProcessCallbackHandler`（状态 + 审批通过写 `archived_at`，驳回/撤回不归档）；均采用 `status='RUNNING' AND process_instance_id=?` 原子条件更新，更新 0 行幂等忽略。

### 15.3 验证记录（2026-12-24）

- 单元测试：`WorkflowBusinessCallbackListenerTest` 4 + `LeaveProcessCallbackHandlerTest` 7 + `ExpenseProcessCallbackHandlerTest` 3 + `PurchaseProcessCallbackHandlerTest` 3 + `SealProcessCallbackHandlerTest` 3 = 新增 20 项；`WorkflowServiceTest` 26 项补充终态事件捕获、驳回终止、撤回、非终态不发布与启动即结束事件断言；全量 `.\mvnw.cmd -B test` **239/239 PASS**。
- 真实环境集成测试：`WorkflowBusinessCallbackHttpIT` **5/5 PASS**（MySQL 8.4.13 + Redis 7.4.12 + Flowable 8 + HTTP）：年假审批通过结算 + 销假恢复 + 病假只改状态；年假驳回/撤回释放冻结；报销通过/驳回、采购部门+财务两人会签通过/撤回、用印部门+财务两人会签通过/驳回的状态与 `archivedAt`；余额异常 409 整笔回滚后同幂等键重试成功。
- 既有 IT 回归：`LeaveApplicationHttpIT` 长假最终状态断言与 `PurchaseSealApplicationHttpIT` 大额采购最终状态/归档时间断言已同步为 Task5.5 新行为（最终 `APPROVED`、`archived_at` 非空；非终态中间审批仍 `RUNNING`）；详细回调机制见 `docs/CALLBACK.md`。
