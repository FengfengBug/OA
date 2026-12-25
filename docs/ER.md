# 数据库设计（ER）

> 当前基线：Flyway `V1__init_baseline.sql`（`sys_config`）+ `V2__init_rbac.sql`（认证与 RBAC 六表）+ `V3__init_audit_log.sql`（登录日志与操作日志两表）共 9 张 `sys_*` 表 + `V4__init_workflow_tracking.sql`（`wf_business_binding`、`wf_process_variable`、`biz_approval_record` 3 张工作流追踪表）+ `V5__init_form_definition.sql`（`wf_form_definition` 动态表单定义表）+ `V6__init_leave_application.sql`（`leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail` 3 张请假业务表）+ `V7__init_expense_application.sql`（`biz_expense_apply`、`biz_expense_item`、`biz_expense_invoice` 3 张报销业务表）+ `V8__init_purchase_and_seal_application.sql`（`wf_process_variable` 类型约束扩展 `LIST`；`biz_purchase_apply`、`biz_purchase_item`、`biz_seal_apply` 3 张采购/用印业务表）+ `V9__init_announcement.sql`（`cms_notice`、`cms_notice_read` 2 张公告表）+ `V10__init_meeting_booking.sql`（`meeting_room`、`meeting_booking` 2 张会议室与预约表）+ `V11__init_attendance_record.sql`（`attendance_record` 考勤日记录表）+ `V12__init_sys_file.sql`（`sys_file` 文件中心元数据表）；Flowable 8.0.0 引擎表 `ACT_*`（39 张）由 Flowable 在启动时自动创建/升级，不由 Flyway 管理（详见 §3.9 与 `docs/FLOWABLE.md`）。
> 迁移脚本位于 `backend/oa-boot/src/main/resources/db/migration/`，OA 业务表结构以迁移脚本为准，禁止手工改库不入脚本；Flowable 引擎表由引擎 schema 版本（`ACT_GE_PROPERTY.schema.version=8.0.0.0`）管理。

## 1. RBAC 实体关系

```mermaid
erDiagram
    sys_dept ||--o{ sys_dept : "parent_id (0=根)"
    sys_dept ||--o{ sys_user : "dept_id (RESTRICT)"
    sys_dept }o--o| sys_user : "leader_user_id (逻辑引用)"
    sys_user ||--o{ sys_user_role : "user_id (CASCADE)"
    sys_role ||--o{ sys_user_role : "role_id (CASCADE)"
    sys_role ||--o{ sys_role_menu : "role_id (CASCADE)"
    sys_menu ||--o{ sys_role_menu : "menu_id (CASCADE)"
    sys_menu ||--o{ sys_menu : "parent_id (0=根)"
```

关系说明：

- **部门树**：`sys_dept.parent_id = 0` 表示根部门；`ancestors` 保存从根到父节点的 ID 路径（不含自身，逗号分隔）。
  - 根部门示例：`parent_id = 0`、`ancestors = '0'`
  - 二级部门（父 ID 为 1）：`parent_id = 1`、`ancestors = '0,1'`
  - 三级部门（父 ID 为 3）：`parent_id = 3`、`ancestors = '0,1,3'`
  - 查询某部门 `D` 的全部下级：`ancestors = CONCAT((SELECT ancestors FROM sys_dept WHERE id = D), ',', D) OR ancestors LIKE CONCAT((SELECT ancestors FROM sys_dept WHERE id = D), ',', D, ',%')`；更推荐先读取 `D` 的 `ancestors`，拼出 `D` 的完整路径后按前缀匹配走 `idx_sys_dept_ancestors` 索引。
- **用户与部门**：`sys_user.dept_id` 必填，物理删除部门时若仍有用户则被 `fk_sys_user_dept` 的 `ON DELETE RESTRICT` 拦截；日常删除走 `deleted = 1` 逻辑删除。
- **部门负责人**：`sys_dept.leader_user_id` 逻辑引用 `sys_user.id`，不建外键以避免部门与用户互相引用的循环依赖；供流程审批中定位“部门主管”使用。
- **用户与角色**：多对多，通过 `sys_user_role` 关联；关联表复合主键防重复授权，物理删除用户或角色时级联删除关联。
- **角色与菜单**：多对多，通过 `sys_role_menu` 关联；物理删除角色或菜单时级联删除关联。
- **菜单树**：`sys_menu.parent_id = 0` 表示根菜单，同样不建自引用外键，由服务层保证父子关系合法。

## 2. 枚举与公共字段约定

| 字段 | 取值 | 语义 |
| --- | --- | --- |
| `status` | `1` / `0` | 1 启用，0 停用；登录、鉴权、菜单加载均只使用启用记录 |
| `deleted` | `0` / `1` | 0 正常，1 已逻辑删除；业务查询默认过滤 `deleted = 0` |
| `sys_role.data_scope` | `1` / `2` / `3` / `4` | 1 本人，2 本部门，3 本部门及下级，4 全公司 |
| `sys_role.sort_order` / `sys_dept.sort_order` / `sys_menu.sort_order` | INT | 同级升序排序，值越小越靠前 |
| `sys_menu.menu_type` | `M` / `C` / `F` | M 目录，C 菜单（页面），F 按钮/操作权限 |
| `sys_menu.visible` | `1` / `0` | 1 在导航显示，0 隐藏（但仍可被路由/权限引用） |
| `sys_login_log.status` / `sys_oper_log.status` | `1` / `0` | 审计结果：1 成功，0 失败（与 RBAC 的启用状态语义不同） |
| `sys_oper_log.oper_type` | `LOGIN` / `LOGOUT` / `REFRESH` / `CREATE` / `UPDATE` / `DELETE` / `QUERY` / `EXPORT` / `IMPORT` / `OTHER` | 操作类型，与 Java 枚举 `OperationType` 一致 |
| `sys_login_log.user_id` / `sys_oper_log.user_id` | BIGINT UNSIGNED | 操作人/登录用户 ID，逻辑引用 `sys_user.id`，不建外键以保留历史审计；登录账号不存在时为空 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | 操作人用户 ID，逻辑引用 `sys_user.id`，不建外键以保留历史审计 |
| `created_at` / `updated_at` | DATETIME | 数据库自动维护；`updated_at` 带 `ON UPDATE CURRENT_TIMESTAMP` |

其他约定：

- 所有表统一 `InnoDB`、`utf8mb4`、`utf8mb4_0900_ai_ci`，与 `sys_config` 一致。
- 唯一键（`username`、`dept_code`、`role_code`、`role_name`、非空 `permission`）不区分大小写，逻辑删除后编码/账号不复用，避免历史日志歧义。
- 校验约束下沉到数据库：状态/删除/可见性只能为 0 或 1，`data_scope` 只能为 1~4，`menu_type` 只能为 `M/C/F`；MySQL 8.4 会实际执行 `CHECK` 约束。
- Flyway `V2__init_rbac.sql`、`V3__init_audit_log.sql` 只建表与约束，不写入演示数据；部门、用户、角色、菜单及授权数据由 Task10.2 初始化脚本统一写入。
- 审计日志只追加不更新/不逻辑删除：`sys_login_log` 记录每次登录成功/失败，`sys_oper_log` 记录标注 `@OperationLog` 的控制器调用；请求参数落库前已脱敏并截断。

## 3. 表结构明细

### 3.1 `sys_dept` 部门表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `parent_id` | BIGINT UNSIGNED | 否 | `0` | 父部门 ID，0 为根 |
| `ancestors` | VARCHAR(500) | 否 | `'0'` | 祖先路径（不含自身），物化路径用于子树/数据权限查询 |
| `dept_name` | VARCHAR(100) | 否 | - | 部门名称 |
| `dept_code` | VARCHAR(64) | 否 | - | 部门编码，唯一键 `uk_sys_dept_code` |
| `leader_user_id` | BIGINT UNSIGNED | 是 | NULL | 部门负责人用户 ID（逻辑引用） |
| `sort_order` | INT | 否 | `0` | 同级排序 |
| `phone` | VARCHAR(32) | 是 | NULL | 联系电话 |
| `email` | VARCHAR(128) | 是 | NULL | 邮箱 |
| `status` | TINYINT UNSIGNED | 否 | `1` | 1 启用 / 0 停用 |
| `deleted` | TINYINT UNSIGNED | 否 | `0` | 逻辑删除 |
| `remark` | VARCHAR(500) | 是 | NULL | 备注 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 / 更新人 |
| `created_at` / `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建 / 更新时间 |

索引：`PRIMARY KEY (id)`、`UNIQUE uk_sys_dept_code (dept_code)`、`idx_sys_dept_parent_id`、`idx_sys_dept_ancestors (ancestors(191))`、`idx_sys_dept_leader_user_id`。  
约束：`chk_sys_dept_status`、`chk_sys_dept_deleted`。

### 3.2 `sys_user` 用户表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `username` | VARCHAR(64) | 否 | - | 登录账号，唯一键 `uk_sys_user_username` |
| `password` | VARCHAR(255) | 否 | - | 密码哈希（BCrypt/Argon2），禁止明文 |
| `real_name` | VARCHAR(64) | 否 | - | 真实姓名 |
| `nickname` | VARCHAR(64) | 是 | NULL | 显示昵称 |
| `job_title` | VARCHAR(64) | 是 | NULL | 岗位/职位名称 |
| `dept_id` | BIGINT UNSIGNED | 否 | - | 所属部门 ID |
| `email` | VARCHAR(128) | 是 | NULL | 邮箱 |
| `phone` | VARCHAR(32) | 是 | NULL | 手机号 |
| `avatar_url` | VARCHAR(500) | 是 | NULL | 头像地址 |
| `status` | TINYINT UNSIGNED | 否 | `1` | 1 启用 / 0 停用 |
| `last_login_at` | DATETIME | 是 | NULL | 最后登录时间 |
| `last_login_ip` | VARCHAR(45) | 是 | NULL | 最后登录 IP（兼容 IPv6 最大长度） |
| `deleted` | TINYINT UNSIGNED | 否 | `0` | 逻辑删除 |
| `remark` | VARCHAR(500) | 是 | NULL | 备注 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 / 更新人 |
| `created_at` / `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建 / 更新时间 |

索引：`PRIMARY KEY (id)`、`UNIQUE uk_sys_user_username`、`idx_sys_user_dept_id`、`idx_sys_user_status_deleted (status, deleted)`。  
外键：`fk_sys_user_dept (dept_id) → sys_dept(id)`，`ON DELETE RESTRICT ON UPDATE RESTRICT`。  
约束：`chk_sys_user_status`、`chk_sys_user_deleted`。

### 3.3 `sys_role` 角色表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `role_name` | VARCHAR(64) | 否 | - | 角色名称，唯一键 `uk_sys_role_name` |
| `role_code` | VARCHAR(64) | 否 | - | 角色编码，唯一键 `uk_sys_role_code` |
| `data_scope` | TINYINT UNSIGNED | 否 | `1` | 1 本人 / 2 本部门 / 3 本部门及下级 / 4 全公司 |
| `sort_order` | INT | 否 | `0` | 排序值 |
| `status` | TINYINT UNSIGNED | 否 | `1` | 1 启用 / 0 停用 |
| `deleted` | TINYINT UNSIGNED | 否 | `0` | 逻辑删除 |
| `remark` | VARCHAR(500) | 是 | NULL | 备注 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 / 更新人 |
| `created_at` / `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建 / 更新时间 |

索引：`PRIMARY KEY (id)`、`UNIQUE uk_sys_role_name`、`UNIQUE uk_sys_role_code`、`idx_sys_role_status_deleted (status, deleted)`。  
约束：`chk_sys_role_data_scope (1~4)`、`chk_sys_role_status`、`chk_sys_role_deleted`。

数据权限组合规则（Task3.4 已实现，详见 `docs/DATA_PERMISSION.md`）：一个用户拥有多个启用角色时，取各角色 `data_scope` 的并集；若存在 `4 全公司` 则直接放行全部数据，否则按 `3 > 2 > 1` 取最大范围生成查询条件。没有启用角色或非法值按 `1 本人` 兜底；用户停用/删除、未认证或所属部门停用/删除时按无可见数据（`1 = 0`）处理；部门范围与部门子树查询只包含 `status = 1 AND deleted = 0` 的部门。

### 3.4 `sys_menu` 菜单表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `parent_id` | BIGINT UNSIGNED | 否 | `0` | 父菜单 ID，0 为根 |
| `menu_name` | VARCHAR(64) | 否 | - | 菜单/权限名称 |
| `menu_type` | CHAR(1) | 否 | - | `M` 目录 / `C` 菜单 / `F` 按钮 |
| `path` | VARCHAR(200) | 是 | NULL | 路由路径（M/C） |
| `component` | VARCHAR(200) | 是 | NULL | 前端组件路径（C） |
| `redirect` | VARCHAR(200) | 是 | NULL | 重定向路径（M） |
| `permission` | VARCHAR(128) | 是 | NULL | 权限标识（非空时唯一），如 `system:user:list` |
| `icon` | VARCHAR(64) | 是 | NULL | 图标名称 |
| `sort_order` | INT | 否 | `0` | 排序值 |
| `visible` | TINYINT UNSIGNED | 否 | `1` | 1 显示 / 0 隐藏 |
| `status` | TINYINT UNSIGNED | 否 | `1` | 1 启用 / 0 停用 |
| `deleted` | TINYINT UNSIGNED | 否 | `0` | 逻辑删除 |
| `remark` | VARCHAR(500) | 是 | NULL | 备注 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | 是 | NULL | 创建人 / 更新人 |
| `created_at` / `updated_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 创建 / 更新时间 |

索引：`PRIMARY KEY (id)`、`UNIQUE uk_sys_menu_permission (permission)`、`idx_sys_menu_parent_id`、`idx_sys_menu_type_status (menu_type, status)`。  
约束：`chk_sys_menu_type`、`chk_sys_menu_visible`、`chk_sys_menu_status`、`chk_sys_menu_deleted`。

权限标识约定：`模块:资源:动作`，小写英文；目录 `M` 通常不设 `permission`，菜单 `C` 可设列表权限（如 `system:user:list`），按钮 `F` 必须设具体动作权限（如 `system:user:create`、`system:user:delete`）。

### 3.5 `sys_user_role` 用户-角色关联表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `user_id` | BIGINT UNSIGNED | 否 | - | 用户 ID |
| `role_id` | BIGINT UNSIGNED | 否 | - | 角色 ID |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 授权时间 |

索引：`PRIMARY KEY (user_id, role_id)`（兼作按用户查询的索引）、`idx_sys_user_role_role_id`。  
外键：`user_id → sys_user(id)` 与 `role_id → sys_role(id)`，均 `ON DELETE CASCADE ON UPDATE RESTRICT`。

### 3.6 `sys_role_menu` 角色-菜单关联表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `role_id` | BIGINT UNSIGNED | 否 | - | 角色 ID |
| `menu_id` | BIGINT UNSIGNED | 否 | - | 菜单 ID |
| `created_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 授权时间 |

索引：`PRIMARY KEY (role_id, menu_id)`（兼作按角色查询的索引）、`idx_sys_role_menu_menu_id`。  
外键：`role_id → sys_role(id)` 与 `menu_id → sys_menu(id)`，均 `ON DELETE CASCADE ON UPDATE RESTRICT`。

### 3.7 `sys_login_log` 登录日志表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `user_id` | BIGINT UNSIGNED | 是 | NULL | 用户 ID（逻辑引用，账号不存在时为空） |
| `username` | VARCHAR(64) | 否 | - | 登录账号（失败时记录输入账号） |
| `status` | TINYINT UNSIGNED | 否 | - | 登录结果：1 成功 / 0 失败 |
| `ip` | VARCHAR(45) | 是 | NULL | 客户端 IP（兼容 IPv6） |
| `user_agent` | VARCHAR(500) | 是 | NULL | 客户端 User-Agent |
| `message` | VARCHAR(500) | 是 | NULL | 结果说明（失败为通用原因，不记录密码） |
| `login_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 登录时间 |

索引：`PRIMARY KEY (id)`、`idx_sys_login_log_user_id`、`idx_sys_login_log_username`、`idx_sys_login_log_login_at`、`idx_sys_login_log_status`。
约束：`chk_sys_login_log_status`（`status IN (0,1)`）。不建外键，保证用户/账号删除后仍保留历史登录记录。

### 3.8 `sys_oper_log` 操作日志表

| 字段 | 类型 | 空 | 默认 | 说明 |
| --- | --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | 否 | AUTO_INCREMENT | 主键 |
| `user_id` | BIGINT UNSIGNED | 是 | NULL | 操作人用户 ID（逻辑引用） |
| `username` | VARCHAR(64) | 是 | NULL | 操作人登录账号 |
| `module` | VARCHAR(64) | 否 | - | 业务模块 |
| `operation` | VARCHAR(128) | 否 | - | 操作名称 |
| `oper_type` | VARCHAR(16) | 否 | - | 操作类型 |
| `request_method` | VARCHAR(10) | 是 | NULL | HTTP 方法 |
| `request_uri` | VARCHAR(500) | 是 | NULL | 请求路径 |
| `java_method` | VARCHAR(255) | 否 | - | 切点方法（全限定类名#方法名） |
| `request_params` | TEXT | 是 | NULL | 脱敏并截断（≤4000 字符）后的请求参数 JSON |
| `status` | TINYINT UNSIGNED | 否 | `1` | 操作结果：1 成功 / 0 失败 |
| `error_msg` | VARCHAR(1000) | 是 | NULL | 失败异常信息 |
| `cost_ms` | BIGINT UNSIGNED | 否 | `0` | 耗时（毫秒） |
| `ip` | VARCHAR(45) | 是 | NULL | 客户端 IP |
| `user_agent` | VARCHAR(500) | 是 | NULL | 客户端 User-Agent |
| `oper_at` | DATETIME | 否 | CURRENT_TIMESTAMP | 操作时间 |

索引：`PRIMARY KEY (id)`、`idx_sys_oper_log_user_id`、`idx_sys_oper_log_oper_at`、`idx_sys_oper_log_type_status (oper_type, status)`、`idx_sys_oper_log_module`。
约束：`chk_sys_oper_log_status`（`status IN (0,1)`）、`chk_sys_oper_log_type`（`oper_type` 只能为约定枚举值）。

### 3.9 Flowable 引擎表（`ACT_*`，引擎自管）

Task4.1 集成 Flowable 8.0.0（`flowable-spring-boot-starter-process`），应用以 `flowable.database-schema-update=true` 启动时由引擎自动创建 39 张 `ACT_*` 表（InnoDB，Flowable 官方 MySQL DDL 默认 `utf8mb3_bin` 排序规则）：

| 分类 | 数量 | 代表表 | 用途 |
| --- | --- | --- | --- |
| `ACT_GE_*` | 2 | `ACT_GE_PROPERTY`、`ACT_GE_BYTEARRAY` | 引擎属性/schema 元数据、部署资源与附件字节 |
| `ACT_RE_*` + `ACT_PROCDEF_INFO` | 4 | `ACT_RE_DEPLOYMENT`、`ACT_RE_PROCDEF`、`ACT_RE_MODEL`、`ACT_PROCDEF_INFO` | 流程部署、流程定义、模型 |
| `ACT_RU_*` | 13 | `ACT_RU_EXECUTION`、`ACT_RU_TASK`、`ACT_RU_VARIABLE`、`ACT_RU_IDENTITYLINK`、`ACT_RU_JOB`、`ACT_RU_TIMER_JOB`、`ACT_RU_EVENT_SUBSCR` 等 | 运行时执行实例、待办任务、变量、办理人关联、作业/定时器 |
| `ACT_HI_*` | 10 | `ACT_HI_PROCINST`、`ACT_HI_TASKINST`、`ACT_HI_ACTINST`、`ACT_HI_VARINST`、`ACT_HI_IDENTITYLINK`、`ACT_HI_COMMENT` 等 | 历史流程/任务/节点/变量/审批意见 |
| `ACT_ID_*` | 9 | `ACT_ID_USER`、`ACT_ID_GROUP`、`ACT_ID_MEMBERSHIP`、`ACT_ID_PROPERTY` 等 | Flowable 自带 IDM（OA 不使用，`ACT_ID_USER` 保持 0 行） |
| `ACT_EVT_LOG` | 1 | `ACT_EVT_LOG` | 事件注册/外部事件日志 |

- 引擎元数据：`ACT_GE_PROPERTY`（7 行，含 `common.schema.version`、`schema.version`、`schema.history`、`eventregistry.schema.version`、`next.dbid`）与 `ACT_ID_PROPERTY`（1 行 `schema.version`）为 Flowable 必需元数据，非业务数据；其他 `ACT_*` 表在清理后 0 行。
- OA 用户/角色/部门仍以 `sys_user`、`sys_role`、`sys_dept` 为准；流程办理人/发起人使用 `sys_user.id` 字符串写入 Flowable，不依赖 `ACT_ID_*` 身份数据。
- 不引入 Flowable REST starter，不暴露 `/process-api/**`；流程定义管理接口由 OA 自己的 `WorkflowDefinitionController` / `ProcessDefinitionService` 提供（Task4.2 完成），后续运行期接口继续由 `WorkflowController`/`WorkflowService` 提供（Task4.3 起）。
- `FlowableDatabaseConfig` 启动时从 JDBC 连接自动绑定 `databaseCatalog` 到当前库，避免 MySQL Connector/J 26.10.0 在 catalog 为空时跨库匹配 `ACT_GE_PROPERTY` 导致新库误判升级失败；详见 `docs/FLOWABLE.md` §3。

### 3.10 `wf_business_binding` 工作流业务绑定表（Task4.5）

每次成功启动流程写入一条绑定记录（同一 `business_key` 因撤回/驳回后重新发起可有多条历史，默认取 `id` 最大即最新一条）。业务标识、用户、部门均为逻辑引用，不建外键。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `business_key` | VARCHAR(128) | NOT NULL | 业务单据编号/业务主键 |
| `business_type` | VARCHAR(64) | NOT NULL | 业务类型（未显式传入时回退 `form_key` 或流程定义 key） |
| `form_key` | VARCHAR(128) | NULL | 表单标识 |
| `process_definition_id` | VARCHAR(128) | NOT NULL | Flowable 流程定义 ID |
| `process_definition_key` | VARCHAR(64) | NOT NULL | 流程定义 key |
| `process_instance_id` | VARCHAR(128) | NOT NULL, UNIQUE `uk_wf_business_binding_process_instance` | 流程实例 ID |
| `process_status` | VARCHAR(16) | NOT NULL DEFAULT `'RUNNING'` | 流程状态：`RUNNING` / `COMPLETED` / `WITHDRAWN` / `REJECTED`（CHECK 约束） |
| `initiator_id` | BIGINT UNSIGNED | NOT NULL | 发起人用户 ID |
| `initiator_name` | VARCHAR(64) | NULL | 发起人展示名快照 |
| `initiator_dept_id` | BIGINT UNSIGNED | NULL | 发起人部门 ID 快照 |
| `started_at` | DATETIME | NOT NULL | 流程启动时间 |
| `finished_at` | DATETIME | NULL | 流程结束时间（运行中为空） |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建 / 更新时间 |

二级索引：`(business_key, id)`、`(business_key, form_key, id)`、`(process_status)`、`(initiator_id)`。

### 3.11 `wf_process_variable` 流程变量快照表（Task4.5）

启动流程时全部流程变量（服务端标准变量 + 调用方业务变量）的业务侧快照，每个实例每个变量一行。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `process_instance_id` | VARCHAR(128) | NOT NULL | 流程实例 ID（逻辑引用绑定表） |
| `business_key` | VARCHAR(128) | NOT NULL | 业务标识（冗余，便于按业务单据查询） |
| `variable_key` | VARCHAR(64) | NOT NULL | 变量名 |
| `variable_type` | VARCHAR(16) | NOT NULL | `STRING` / `BOOLEAN` / `NUMBER`（CHECK 约束） |
| `value_text` | VARCHAR(2000) | NOT NULL | 文本值（数值为十进制规范文本，布尔为 `true`/`false`） |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |

唯一键：`(process_instance_id, variable_key)`；二级索引：`(business_key, variable_key)`。

### 3.12 `biz_approval_record` 业务侧审批记录表（Task4.5）

覆盖全部运行期命令的追加式审批记录，与 Flowable 命令同事务写入；加签/抄送按目标用户逐人写一行。没有任何外键，流程/任务/用户均为逻辑引用或快照。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键（审批记录 ID） |
| `process_instance_id` | VARCHAR(128) | NOT NULL | 流程实例 ID |
| `process_definition_id` / `process_definition_key` | VARCHAR(128) / VARCHAR(64) | NULL | 流程定义 ID / key 快照 |
| `business_key` | VARCHAR(128) | NULL | 业务标识快照 |
| `task_id` / `task_name` / `task_definition_key` | VARCHAR(128) / VARCHAR(255) / VARCHAR(128) | NULL | 任务 ID / 名称 / 节点 key 快照（长值截断；发起/撤回/抄送等按语义可空） |
| `action` | VARCHAR(16) | NOT NULL | `START` / `APPROVE` / `REJECT` / `WITHDRAW` / `TRANSFER` / `ADD_SIGN` / `DELEGATE` / `URGE` / `CC`（CHECK 约束） |
| `result_status` | VARCHAR(32) | NULL | 执行结果状态（`RUNNING`/`APPROVED`/`COMPLETED`/`SIGN_PENDING`/`DELEGATE_RESOLVED`/`REJECTED`/`REJECTED_TO_NODE`/`WITHDRAWN`/`TRANSFERRED`/`DELEGATED`/`URGED`/`CC` 等） |
| `operator_id` | BIGINT UNSIGNED | NOT NULL | 操作人用户 ID |
| `target_user_id` | BIGINT UNSIGNED | NULL | 目标用户 ID（转办/委派目标、加签参与人、抄送接收人） |
| `target_node` | VARCHAR(128) | NULL | 驳回目标节点 key（仅回退到指定节点时有值） |
| `comment_id` | VARCHAR(128) | NULL | Flowable 评论 ID |
| `comment_text` | VARCHAR(1000) | NULL | 有效意见/原因/说明文本快照（含默认文案） |
| `occurred_at` | DATETIME(3) | NOT NULL | 操作发生时间（毫秒精度） |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |

二级索引：`(process_instance_id, occurred_at, id)`（流程时间线）、`(operator_id, action, occurred_at, id)`（我的已办 SQL 分页）、`(business_key)`、`(task_id)`。

### 3.13 `wf_form_definition` 动态表单定义表（Task5.1）

表单定义的不可变版本表。同一 `form_key` 每次创建草稿写入新行并递增 `version`；同一时刻至多一个 `PUBLISHED` 版本（由 `FormDefinitionService` 在事务内维护），发布新版本时旧 `PUBLISHED` 自动归档为 `ARCHIVED`，已归档版本可重新发布用于回滚。不提供原地更新 schema 或删除接口，历史版本全部保留用于追溯。`created_by`/`updated_by` 为逻辑引用 `sys_user.id`，不建外键；表单定义为全局资源，不做数据权限过滤。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `form_key` | VARCHAR(64) | NOT NULL | 表单标识（小写字母开头，仅小写字母/数字/下划线/短横线，同 key 多版本） |
| `form_name` | VARCHAR(128) | NOT NULL | 表单名称 |
| `description` | VARCHAR(500) | NULL | 表单说明 |
| `version` | INT UNSIGNED | NOT NULL | 版本号（同 `form_key` 从 1 递增，服务层上限 9999） |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'DRAFT'` | 状态：`DRAFT` 草稿 / `PUBLISHED` 当前发布 / `ARCHIVED` 已归档（CHECK 约束） |
| `schema_json` | JSON | NOT NULL | 表单定义 JSON（`schemaVersion=1`，服务端严格校验并规范化属性顺序，≤64KB，不存可执行脚本或任意 HTML） |
| `published_at` | DATETIME | NULL | 发布时间（`PUBLISHED` 或曾发布后归档的版本有值，未发布为 NULL） |
| `created_by` | BIGINT UNSIGNED | NOT NULL | 创建人用户 ID（逻辑引用） |
| `updated_by` | BIGINT UNSIGNED | NULL | 最后更新人用户 ID（逻辑引用） |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |
| `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 更新时间 |

唯一键：`uk_wf_form_definition_key_version (form_key, version)`。二级索引：`idx_wf_form_definition_key_status (form_key, status)`、`idx_wf_form_definition_status (status)`。约束：`chk_wf_form_definition_status CHECK (status IN ('DRAFT','PUBLISHED','ARCHIVED'))`。

### 3.14 `leave_balance` 年假余额表（Task5.2）

按用户 + 自然年记录年假额度与使用情况。用户首次提交年假申请时按 `oa.leave.annual-default-days`（默认 5.0 天）惰性创建；提交年假原子增加 `frozen_days`，审批通过时由 Task5.5 `LeaveProcessCallbackHandler` 在同事务内将冻结转为 `used_days`（条件 `frozen_days >= days`），驳回/撤回释放冻结，销假时原子减少 `used_days`；余额条件更新 0 行时抛 409 并回滚整笔审批。`user_id`/`created_by`/`updated_by` 为逻辑引用 `sys_user.id`，不建外键。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `user_id` | BIGINT UNSIGNED | NOT NULL | 用户 ID（逻辑引用） |
| `balance_year` | SMALLINT UNSIGNED | NOT NULL | 余额年度（2000–2100） |
| `total_days` | DECIMAL(6,1) | NOT NULL DEFAULT 0.0 | 年度年假总额度（天） |
| `used_days` | DECIMAL(6,1) | NOT NULL DEFAULT 0.0 | 已使用天数（审批通过后结算） |
| `frozen_days` | DECIMAL(6,1) | NOT NULL DEFAULT 0.0 | 审批中冻结天数 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | NULL | 创建人 / 最后更新人用户 ID |
| `created_at` / `updated_at` | DATETIME | 默认当前时间 / ON UPDATE | 创建 / 更新时间 |

唯一键：`uk_leave_balance_user_year (user_id, balance_year)`。二级索引：`idx_leave_balance_year (balance_year)`。约束：`chk_leave_balance_year CHECK (balance_year BETWEEN 2000 AND 2100)`、`chk_leave_balance_days CHECK (total_days >= 0 AND used_days >= 0 AND frozen_days >= 0 AND used_days + frozen_days <= total_days)`。

### 3.15 `biz_leave_apply` 请假申请主表（Task5.2）

请假申请主表，保存申请边界、汇总天数、状态、流程实例与销假信息。`apply_no` 同时作为工作流 `businessKey`；`created_by` 与 `dept_id` 为数据权限归属列（`created_by = applicant_id`）；`applicant_name`/`dept_name` 为提交时快照。不建外键以避免与流程/RBAC 表相互约束；销假不删除或修改原始明细行。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_no` | VARCHAR(32) | NOT NULL | 请假单号（`LV-YYYYMMDD-<8位十六进制>`，`businessKey`） |
| `applicant_id` / `applicant_name` | BIGINT UNSIGNED / VARCHAR(64) | NOT NULL | 申请人用户 ID / 提交时姓名快照 |
| `dept_id` / `dept_name` | BIGINT UNSIGNED / VARCHAR(100) | NOT NULL / NULL | 申请人部门 ID（数据权限归属列）/ 名称快照 |
| `leave_type` | VARCHAR(16) | NOT NULL | `ANNUAL`/`COMPENSATORY`/`SICK`/`PERSONAL`/`MARRIAGE`/`MATERNITY`/`BEREAVEMENT` |
| `start_date` / `end_date` | DATE | NOT NULL | 请假起止日期 |
| `start_period` / `end_period` | VARCHAR(8) | NOT NULL DEFAULT `'AM'` / `'PM'` | 起止时段 `AM`/`PM` |
| `total_days` | DECIMAL(6,1) | NOT NULL | 申请总天数（由明细汇总，步长 0.5） |
| `reason` | VARCHAR(500) | NOT NULL | 请假事由 |
| `contact_phone` / `handover_remark` | VARCHAR(32) / VARCHAR(500) | NULL | 紧急联系电话 / 工作交接说明 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'RUNNING'` | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN`/`CLOSED` |
| `process_definition_key` | VARCHAR(64) | NOT NULL | 流程定义 key（默认 `leaveFlow`） |
| `process_instance_id` | VARCHAR(128) | NULL | 流程实例 ID（流程启动成功后写入） |
| `request_id` | VARCHAR(64) | NULL | 提交幂等键（同创建人唯一） |
| `actual_end_date` / `actual_end_period` | DATE / VARCHAR(8) | NULL | 销假实际结束日期 / 时段 `AM`/`PM` |
| `cancelled_days` | DECIMAL(6,1) | NOT NULL DEFAULT 0.0 | 销假取消天数 |
| `cancel_reason` / `cancelled_at` / `cancelled_by` | VARCHAR(500) / DATETIME / BIGINT UNSIGNED | NULL | 销假原因 / 时间 / 办理人 ID |
| `deleted` | TINYINT UNSIGNED | NOT NULL DEFAULT 0 | 逻辑删除：0 正常 / 1 已删除 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | NOT NULL / NULL | 创建人（数据权限归属人列）/ 最后更新人用户 ID |
| `created_at` / `updated_at` | DATETIME | 默认当前时间 / ON UPDATE | 创建 / 更新时间 |

唯一键：`uk_biz_leave_apply_no (apply_no)`、`uk_biz_leave_apply_requester_request (created_by, request_id)`。二级索引：`idx_biz_leave_apply_applicant (applicant_id, created_at)`、`idx_biz_leave_apply_dept (dept_id, created_at)`、`idx_biz_leave_apply_status (status)`、`idx_biz_leave_apply_process (process_instance_id)`。约束：`chk_biz_leave_apply_type`（请假类型枚举）、`chk_biz_leave_apply_period`（起止时段 `AM`/`PM`）、`chk_biz_leave_apply_status`（状态枚举）、`chk_biz_leave_apply_dates`（`start_date <= end_date`）、`chk_biz_leave_apply_days`（`0 < total_days <= 60`）、`chk_biz_leave_apply_cancelled`（`0 <= cancelled_days <= total_days`）、`chk_biz_leave_apply_actual_period`（实际结束时时段为 `AM`/`PM` 或 NULL）、`chk_biz_leave_apply_deleted`（`deleted IN (0,1)`）。

### 3.16 `biz_leave_apply_detail` 请假申请明细表（Task5.2）

按工作日逐行保存请假时段，与主表一对多；外键 `fk_biz_leave_apply_detail_apply` 引用 `biz_leave_apply(id)`，`ON DELETE CASCADE`。同一申请同一日期同一时段唯一。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_id` | BIGINT UNSIGNED | NOT NULL, FK → `biz_leave_apply.id` | 请假申请主表 ID |
| `leave_date` | DATE | NOT NULL | 请假日期（工作日） |
| `period` | VARCHAR(8) | NOT NULL | `FULL` 全天 / `AM` 上午 / `PM` 下午 |
| `days` | DECIMAL(4,1) | NOT NULL | `FULL=1.0`，`AM/PM=0.5` |
| `remark` | VARCHAR(200) | NULL | 明细备注（预留） |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |

唯一键：`uk_biz_leave_apply_detail_slot (apply_id, leave_date, period)`。二级索引：`idx_biz_leave_apply_detail_date (leave_date)`。约束：`chk_biz_leave_apply_detail_period CHECK (period IN ('FULL','AM','PM'))`、`chk_biz_leave_apply_detail_days CHECK ((period = 'FULL' AND days = 1.0) OR (period IN ('AM','PM') AND days = 0.5))`。

### 3.17 `biz_expense_apply` 报销申请主表（Task5.3）

一次报销申请一条主记录；`apply_no` 同时作为 Flowable 流程 `businessKey`。`total_amount` 服务端按明细求和（不接收客户端总金额）；`created_by`、`dept_id` 为数据权限归属列（§4 数据权限拦截器依赖）；`request_id` 支持 `Idempotency-Key` 幂等。`status` 由提交初始化为 `RUNNING`，流程终态由 Task5.5 回调同事务条件更新为 `APPROVED`/`REJECTED`/`WITHDRAWN`（已非 `RUNNING` 时幂等忽略）；`payment_status` 初始化为 `UNPAID`，审批回调不改打款状态，打款动作写入 `paid_at`/`paid_by` 留待后续任务。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_no` | VARCHAR(32) | NOT NULL, UNIQUE | 报销单号 `EX-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey` |
| `applicant_id` / `applicant_name` | BIGINT UNSIGNED / VARCHAR(64) | NOT NULL | 申请人用户 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT UNSIGNED / VARCHAR(100) | NOT NULL / NULL | 申请人部门 ID（数据权限归属部门列）与名称快照 |
| `title` / `remark` | VARCHAR(128) / VARCHAR(500) | NOT NULL / NULL | 报销标题/事由（必填）与备注 |
| `total_amount` | DECIMAL(12,2) | NOT NULL | 明细汇总金额（元）；`> 0` 且 `<= 9999999.99` |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'RUNNING'` | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `payment_status` | VARCHAR(16) | NOT NULL DEFAULT `'UNPAID'` | `UNPAID` 未打款 / `PAID` 已打款 |
| `process_definition_key` | VARCHAR(64) | NOT NULL | 流程定义 key（默认 `expenseFlow`） |
| `process_instance_id` | VARCHAR(128) | NULL | 流程实例 ID（流程启动成功后写入） |
| `request_id` | VARCHAR(64) | NULL | 提交幂等键（同创建人唯一） |
| `paid_at` / `paid_by` | DATETIME / BIGINT UNSIGNED | NULL | 打款时间 / 打款操作人用户 ID（预留） |
| `deleted` | TINYINT UNSIGNED | NOT NULL DEFAULT 0 | 逻辑删除：0 未删除 / 1 已删除 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | NOT NULL / NULL | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 默认当前时间 / ON UPDATE | 创建 / 更新时间 |

唯一键：`uk_biz_expense_apply_no (apply_no)`、`uk_biz_expense_apply_requester_request (created_by, request_id)`。二级索引：`idx_biz_expense_apply_applicant (applicant_id, created_at)`、`idx_biz_expense_apply_dept (dept_id, created_at)`、`idx_biz_expense_apply_status (status)`、`idx_biz_expense_apply_payment (payment_status)`、`idx_biz_expense_apply_process (process_instance_id)`。约束：`chk_biz_expense_apply_status`、`chk_biz_expense_apply_payment`、`chk_biz_expense_apply_amount CHECK (total_amount > 0 AND total_amount <= 9999999.99)`、`chk_biz_expense_apply_deleted CHECK (deleted IN (0,1))`。

### 3.18 `biz_expense_item` 报销明细子表（Task5.3）

按提交顺序逐行保存费用明细，与主表一对多；外键 `fk_biz_expense_item_apply` 引用 `biz_expense_apply(id)`，`ON DELETE CASCADE`。金额由服务端按两位小数规范化并汇总；单条服务层上限 `1000000.00`，表级 CHECK 上限 `9999999.99`（与主表汇总上限一致）。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_id` | BIGINT UNSIGNED | NOT NULL, FK → `biz_expense_apply.id` | 所属报销申请主表 ID（CASCADE） |
| `sort_order` | INT UNSIGNED | NOT NULL DEFAULT 0 | 明细顺序（从 0 开始） |
| `expense_date` | DATE | NOT NULL | 费用发生日期（服务层校验 2000–2100 且不晚于当天） |
| `category` | VARCHAR(16) | NOT NULL | `TRAVEL`/`TRANSPORT`/`HOTEL`/`MEAL`/`OFFICE`/`COMMUNICATION`/`OTHER` |
| `description` | VARCHAR(200) | NOT NULL | 费用说明 |
| `amount` | DECIMAL(12,2) | NOT NULL | 费用金额（元） |
| `remark` | VARCHAR(200) | NULL | 明细备注 |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |

索引：`idx_biz_expense_item_apply (apply_id, sort_order, id)`、`idx_biz_expense_item_date (expense_date)`。约束：`fk_biz_expense_item_apply`（`ON DELETE CASCADE`）、`chk_biz_expense_item_category`（类别枚举）、`chk_biz_expense_item_amount CHECK (amount > 0 AND amount <= 9999999.99)`。

### 3.19 `biz_expense_invoice` 报销发票元数据表（Task5.3）

仅保存发票元数据，二进制内容存 MinIO（对象键 `expense-invoices/yyyy/MM/<32位小写十六进制>.<pdf|jpg|png>`）；上传时 `apply_id = NULL`（仅上传人可见/可删），提交报销时原子绑定到主表；已绑定发票不可删除，下载按所属报销申请数据权限校验。`content_type` 为服务端按魔数识别（忽略客户端声明），`sha256` 为文件摘要小写十六进制。外键 `fk_biz_expense_invoice_apply` 引用 `biz_expense_apply(id)`，`ON DELETE CASCADE`。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_id` | BIGINT UNSIGNED | NULL, FK → `biz_expense_apply.id` | 绑定后的报销申请 ID；未提交时 `NULL`（CASCADE） |
| `uploaded_by` | BIGINT UNSIGNED | NOT NULL | 上传人用户 ID（逻辑引用） |
| `original_name` | VARCHAR(255) | NOT NULL | 原始文件名（去除路径/trim/拒绝控制字符） |
| `object_key` | VARCHAR(500) | NOT NULL, UNIQUE | MinIO 对象键 |
| `content_type` | VARCHAR(128) | NOT NULL | `application/pdf` / `image/jpeg` / `image/png` |
| `size_bytes` | BIGINT UNSIGNED | NOT NULL | 文件字节数（>0） |
| `sha256` | CHAR(64) | NOT NULL | 文件 SHA-256 小写十六进制（长度 64） |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 上传时间 |

唯一键：`uk_biz_expense_invoice_object_key (object_key)`。索引：`idx_biz_expense_invoice_apply (apply_id)`、`idx_biz_expense_invoice_uploader (uploaded_by, created_at)`。约束：`fk_biz_expense_invoice_apply`（`ON DELETE CASCADE`）、`chk_biz_expense_invoice_size CHECK (size_bytes > 0)`、`chk_biz_expense_invoice_content_type`（三种 MIME）、`chk_biz_expense_invoice_sha256 CHECK (CHAR_LENGTH(sha256) = 64)`。

### 3.20 `biz_purchase_apply` 采购申请主表（Task5.4）

一次采购申请一条主记录；`apply_no` 同时作为 Flowable 流程 `businessKey`。`archive_no` 为提交时预留的归档编号（`ARC-` + `apply_no`），与 `apply_no` 一起受唯一键保护；`archived_at` 提交时为空，流程终态由 Task5.5 回调同事务条件更新：审批通过（`COMPLETED → APPROVED`）写入当前时间，驳回/撤回保持 `NULL`，重复事件幂等忽略。`total_amount` 由服务端按明细「数量 × 单价」逐行计算并汇总（不接收客户端金额）；`created_by`、`dept_id` 为数据权限归属列；`request_id` 支持 `Idempotency-Key` 幂等。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_no` | VARCHAR(32) | NOT NULL, UNIQUE | 采购单号 `PO-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey` |
| `archive_no` | VARCHAR(40) | NOT NULL, UNIQUE | 归档编号 `ARC-PO-YYYYMMDD-<8位大写十六进制>`（提交时预留） |
| `applicant_id` / `applicant_name` | BIGINT UNSIGNED / VARCHAR(64) | NOT NULL | 申请人用户 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT UNSIGNED / VARCHAR(100) | NOT NULL / NULL | 申请人部门 ID（数据权限归属部门列）与名称快照 |
| `title` / `remark` | VARCHAR(128) / VARCHAR(500) | NOT NULL / NULL | 采购标题/事由（必填）与备注 |
| `total_amount` | DECIMAL(12,2) | NOT NULL | 明细数量×单价汇总金额（元）；`> 0` 且 `<= 9999999.99` |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'RUNNING'` | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `process_definition_key` | VARCHAR(64) | NOT NULL | 流程定义 key（默认 `purchaseFlow`） |
| `process_instance_id` | VARCHAR(128) | NULL | 流程实例 ID（流程启动成功后写入） |
| `request_id` | VARCHAR(64) | NULL | 提交幂等键（同创建人唯一） |
| `archived_at` | DATETIME | NULL | 归档时间（提交为空；审批通过由 Task5.5 回调写入，驳回/撤回保持 `NULL`） |
| `deleted` | TINYINT UNSIGNED | NOT NULL DEFAULT 0 | 逻辑删除：0 未删除 / 1 已删除 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | NOT NULL / NULL | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 默认当前时间 / ON UPDATE | 创建 / 更新时间 |

唯一键：`uk_biz_purchase_apply_no (apply_no)`、`uk_biz_purchase_apply_archive_no (archive_no)`、`uk_biz_purchase_apply_requester_request (created_by, request_id)`。二级索引：`idx_biz_purchase_apply_applicant (applicant_id, created_at)`、`idx_biz_purchase_apply_dept (dept_id, created_at)`、`idx_biz_purchase_apply_status (status)`、`idx_biz_purchase_apply_process (process_instance_id)`。约束：`chk_biz_purchase_apply_status`、`chk_biz_purchase_apply_amount CHECK (total_amount > 0 AND total_amount <= 9999999.99)`、`chk_biz_purchase_apply_deleted CHECK (deleted IN (0,1))`。

### 3.21 `biz_purchase_item` 采购明细子表（Task5.4）

按提交顺序逐行保存采购明细，与主表一对多；外键 `fk_biz_purchase_item_apply` 引用 `biz_purchase_apply(id)`，`ON DELETE CASCADE`。行金额由服务端按 `quantity × unit_price` 精确两位计算（不超过两位小数直接拒绝，不静默舍入），单行上限 `1000000.00`，主表汇总上限 `9999999.99`。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_id` | BIGINT UNSIGNED | NOT NULL, FK → `biz_purchase_apply.id` | 所属采购申请主表 ID（CASCADE） |
| `sort_order` | INT UNSIGNED | NOT NULL DEFAULT 0 | 明细顺序（从 0 开始） |
| `item_name` | VARCHAR(128) | NOT NULL | 物品名称 |
| `specification` | VARCHAR(128) | NULL | 规格型号（可选） |
| `unit` | VARCHAR(16) | NOT NULL | 计量单位（如 台/套/箱） |
| `quantity` | DECIMAL(10,2) | NOT NULL | 数量（`> 0` 且 `<= 99999.99`） |
| `unit_price` | DECIMAL(12,2) | NOT NULL | 单价（元，`> 0` 且 `<= 999999.99`） |
| `amount` | DECIMAL(12,2) | NOT NULL | 行金额 = 数量 × 单价（`> 0` 且 `<= 1000000.00`） |
| `remark` | VARCHAR(200) | NULL | 明细备注 |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 创建时间 |

索引：`idx_biz_purchase_item_apply (apply_id, sort_order, id)`。约束：`fk_biz_purchase_item_apply`（`ON DELETE CASCADE`）、`chk_biz_purchase_item_quantity`、`chk_biz_purchase_item_unit_price`、`chk_biz_purchase_item_amount`。

### 3.22 `biz_seal_apply` 用印申请表（Task5.4）

一次用印申请一条主记录；`apply_no` 同时作为 Flowable 流程 `businessKey`。`archive_no` 为提交时预留的归档编号（`ARC-` + `apply_no`），`archived_at` 提交时为空，流程终态由 Task5.5 回调同事务条件更新：审批通过写入当前时间，驳回/撤回保持 `NULL`。`contract_amount` 可空按 `0.00` 处理，严格大于阈值（默认 `50000.00`）时流程追加总经理审批；`created_by`、`dept_id` 为数据权限归属列；`request_id` 支持 `Idempotency-Key` 幂等。

| 字段 | 类型 | 约束/默认 | 说明 |
| --- | --- | --- | --- |
| `id` | BIGINT UNSIGNED | PK, AUTO_INCREMENT | 主键 |
| `apply_no` | VARCHAR(32) | NOT NULL, UNIQUE | 用印单号 `SL-YYYYMMDD-<8位大写十六进制>`，流程 `businessKey` |
| `archive_no` | VARCHAR(40) | NOT NULL, UNIQUE | 归档编号 `ARC-SL-YYYYMMDD-<8位大写十六进制>`（提交时预留） |
| `applicant_id` / `applicant_name` | BIGINT UNSIGNED / VARCHAR(64) | NOT NULL | 申请人用户 ID 与姓名快照 |
| `dept_id` / `dept_name` | BIGINT UNSIGNED / VARCHAR(100) | NOT NULL / NULL | 申请人部门 ID（数据权限归属部门列）与名称快照 |
| `title` | VARCHAR(128) | NOT NULL | 用印标题/事由 |
| `seal_type` | VARCHAR(16) | NOT NULL | `OFFICIAL`/`CONTRACT`/`FINANCE`/`LEGAL`/`HR`/`OTHER` |
| `document_name` | VARCHAR(128) | NOT NULL | 用印文件名称 |
| `copies` | INT UNSIGNED | NOT NULL | 用印份数（1–100） |
| `use_date` | DATE | NOT NULL | 用印日期（服务层校验 2000–2100 且不早于提交当天） |
| `contract_amount` | DECIMAL(12,2) | NOT NULL DEFAULT `0.00` | 涉及合同/文件金额（元，0–9999999.99） |
| `counterparty` | VARCHAR(128) | NULL | 合同相对方/文件接收方（可选） |
| `remark` | VARCHAR(500) | NULL | 用印备注（可选） |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `'RUNNING'` | `RUNNING`/`APPROVED`/`REJECTED`/`WITHDRAWN` |
| `process_definition_key` | VARCHAR(64) | NOT NULL | 流程定义 key（默认 `sealFlow`） |
| `process_instance_id` | VARCHAR(128) | NULL | 流程实例 ID（流程启动成功后写入） |
| `request_id` | VARCHAR(64) | NULL | 提交幂等键（同创建人唯一） |
| `archived_at` | DATETIME | NULL | 归档时间（提交为空；审批通过由 Task5.5 回调写入，驳回/撤回保持 `NULL`） |
| `deleted` | TINYINT UNSIGNED | NOT NULL DEFAULT 0 | 逻辑删除：0 未删除 / 1 已删除 |
| `created_by` / `updated_by` | BIGINT UNSIGNED | NOT NULL / NULL | 创建人（数据权限归属人列）/ 最后更新人 |
| `created_at` / `updated_at` | DATETIME | 默认当前时间 / ON UPDATE | 创建 / 更新时间 |

唯一键：`uk_biz_seal_apply_no (apply_no)`、`uk_biz_seal_apply_archive_no (archive_no)`、`uk_biz_seal_apply_requester_request (created_by, request_id)`。二级索引：`idx_biz_seal_apply_applicant (applicant_id, created_at)`、`idx_biz_seal_apply_dept (dept_id, created_at)`、`idx_biz_seal_apply_status (status)`、`idx_biz_seal_apply_process (process_instance_id)`。约束：`chk_biz_seal_apply_type`（六类印章）、`chk_biz_seal_apply_copies CHECK (copies >= 1 AND copies <= 100)`、`chk_biz_seal_apply_amount CHECK (contract_amount >= 0 AND contract_amount <= 9999999.99)`、`chk_biz_seal_apply_status`、`chk_biz_seal_apply_deleted`。

### 3.23 `wf_process_variable` 类型约束扩展（Task5.4）

V8 重建 `chk_wf_process_variable_type`：允许值由 `STRING/BOOLEAN/NUMBER` 扩展为 `STRING/BOOLEAN/NUMBER/LIST`。`LIST` 用于字符串列表变量（如财务多实例会签审批人 `financeApprovers`），`value_text` 以英文逗号分隔保存（元素不允许含逗号或换行），读取时还原为 `List<String>`；原表结构与其他约束不变。

### 3.24 `cms_notice` 公告主表（Task7.1）

V9 新增，用于公告草稿、发布、下架与阅读列表展示；逻辑删除通过 `deleted=1` 保留历史。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `notice_no` | VARCHAR(32) | NOT NULL, UNIQUE `uk_cms_notice_no` | 公告编号：`AN-yyyyMMdd-8位大写十六进制` |
| `title` | VARCHAR(150) | NOT NULL, CHECK 1–150 字符 | 标题 |
| `category` | VARCHAR(16) | NOT NULL, CHECK `NOTICE/POLICY/ACTIVITY/SYSTEM` | 分类：通知/制度/活动/系统 |
| `priority` | VARCHAR(16) | NOT NULL DEFAULT `NORMAL`, CHECK `NORMAL/IMPORTANT/URGENT` | 优先级：普通/重要/紧急 |
| `pinned` | TINYINT UNSIGNED | NOT NULL DEFAULT 0, CHECK 0/1 | 是否置顶 |
| `summary` | VARCHAR(255) | NULL | 摘要（可选，空值存 NULL，列表用正文 120 码点兜底） |
| `content` | MEDIUMTEXT | NOT NULL, CHECK 1–20000 字符 | 纯文本正文 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `DRAFT`, CHECK `DRAFT/PUBLISHED/WITHDRAWN` | 状态机：草稿→已发布→已下架 |
| `publisher_id` / `publisher_name` | BIGINT UNSIGNED / VARCHAR(64) | NOT NULL | 发布人 ID 与创建时显示名快照 |
| `published_at` / `withdrawn_at` | DATETIME | NULL, CHECK `status='DRAFT' OR published_at IS NOT NULL` | 发布时间/下架时间（秒精度） |
| `withdrawn_by` / `withdraw_reason` | BIGINT UNSIGNED / VARCHAR(200) | NULL | 下架操作人/可选原因 |
| `deleted` | TINYINT UNSIGNED | NOT NULL DEFAULT 0, CHECK 0/1 | 逻辑删除（仅草稿可删） |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL`, `updated_by NULL` | 创建/更新人 |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建/更新时间 |

索引：`idx_cms_notice_feed(status, deleted, pinned, published_at)` 支撑阅读排序；`idx_cms_notice_publisher(publisher_id, created_at)`；`idx_cms_notice_created(deleted, created_at)`。

### 3.25 `cms_notice_read` 公告已读回执表（Task7.1）

V9 新增，一条 `(notice_id, user_id)` 唯一回执对应一个用户对一条公告的首次已读；重复标记/一键已读幂等。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `notice_id` | BIGINT UNSIGNED | NOT NULL, FK → `cms_notice(id)` ON DELETE CASCADE | 公告 ID |
| `user_id` | BIGINT UNSIGNED | NOT NULL | 已读用户 ID（`sys_user.id`） |
| `read_at` | DATETIME | NOT NULL | 首次已读时间（秒精度） |

索引/约束：唯一键 `uk_cms_notice_read_notice_user(notice_id, user_id)`；普通索引 `idx_cms_notice_read_user(user_id, read_at)`；外键 `fk_cms_notice_read_notice`。统计口径：接收人 = 当前启用且未删除 `sys_user`，`readRate = round(readCount / totalRecipients × 100, 2)`；不持久化 `msg_message` 消息中心。

### 3.26 `meeting_room` 会议室主表（Task7.2）

V10 新增，保存会议室资料与启停状态；不物理删除，停用用 `DISABLED` 表示。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `name` | VARCHAR(64) | NOT NULL, UNIQUE `uk_meeting_room_name`, CHECK 1–64 字符 | 会议室名称（全局唯一） |
| `location` | VARCHAR(128) | NOT NULL, CHECK 1–128 字符 | 位置（楼栋/楼层/房间号） |
| `capacity` | INT UNSIGNED | NOT NULL, CHECK 1–500 | 容纳人数 |
| `equipment` | VARCHAR(255) | NULL | 设备说明（电视、白板、视频会议等） |
| `description` | VARCHAR(500) | NULL | 补充说明 |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `ENABLED`, CHECK `ENABLED/DISABLED` | 可用 / 停用（停用不可新预约，不影响已有预约） |
| `sort_order` | INT | NOT NULL DEFAULT 0 | 排序值（越小越靠前；服务层校验 -9999–9999） |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL`, `updated_by NULL` | 创建/更新人 |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建/更新时间 |

索引：`idx_meeting_room_status(status, sort_order, id)` 支撑启用会议室列表排序与管理端筛选。

### 3.27 `meeting_booking` 会议室预约记录表（Task7.2）

V10 新增；同一会议室、状态 `BOOKED` 的预约按半开区间 `[start_time, end_time)` 由服务层校验不重叠，并通过对 `meeting_room` 行和冲突查询加 `FOR UPDATE` 串行化并发创建。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `booking_no` | VARCHAR(32) | NOT NULL, UNIQUE `uk_meeting_booking_no` | 预约编号 `MB-yyyyMMdd-8位大写十六进制` |
| `room_id` | BIGINT UNSIGNED | NOT NULL, FK `fk_meeting_booking_room` → `meeting_room(id)` | 会议室 ID |
| `title` | VARCHAR(100) | NOT NULL, CHECK 1–100 字符 | 会议主题 |
| `purpose` | VARCHAR(500) | NULL | 会议说明/用途 |
| `attendee_count` | INT UNSIGNED | NULL, CHECK 1–500 | 参会人数（可选，另由服务层校验不超过会议室容量） |
| `organizer_id` | BIGINT UNSIGNED | NOT NULL | 预约人用户 ID |
| `organizer_name` | VARCHAR(64) | NOT NULL | 预约人显示名快照（`COALESCE(NULLIF(real_name,''), username)`） |
| `start_time` | DATETIME | NOT NULL | 预约开始时间（含） |
| `end_time` | DATETIME | NOT NULL, CHECK `end_time > start_time` | 预约结束时间（不含） |
| `status` | VARCHAR(16) | NOT NULL DEFAULT `BOOKED`, CHECK `BOOKED/CANCELLED` | 已预约 / 已取消 |
| `cancelled_at` | DATETIME | NULL；CHECK `status='BOOKED' OR cancelled_at IS NOT NULL` | 取消时间 |
| `cancelled_by` | BIGINT UNSIGNED | NULL | 取消操作人用户 ID |
| `cancel_reason` | VARCHAR(200) | NULL | 取消原因（可选） |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL`, `updated_by NULL` | 创建/更新人 |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建/更新时间 |

索引：`idx_meeting_booking_room_time(room_id, status, start_time, end_time)`（冲突/占用查询）、`idx_meeting_booking_organizer(organizer_id, start_time)`（我的预约）、`idx_meeting_booking_start(status, start_time)`（分页筛选）。冲突口径：`existing.start_time < newEnd AND existing.end_time > newStart`，相邻端点允许，已取消不占用。

### 3.28 `attendance_record` 考勤日记录表（Task7.3）

V11 新增，每个用户每个自然日最多一条记录；员工打卡（`source=CLOCK`）由服务端按配置计算迟到/早退/工时，管理员补录/修正（`source=MANUAL`）按 `(user_id, attendance_date)` upsert 并刷新员工/部门快照。年度工时与出勤率查询直接聚合本表，不在数据库生成汇总表。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `user_id` | BIGINT UNSIGNED | NOT NULL | 员工用户 ID（逻辑引用 `sys_user.id`） |
| `user_name` | VARCHAR(64) | NOT NULL | 保存时显示名快照（`COALESCE(NULLIF(real_name,''), username)`） |
| `dept_id` | BIGINT UNSIGNED | NOT NULL | 保存时部门快照（数据权限归属列） |
| `dept_name` | VARCHAR(100) | NULL | 保存时部门名称快照 |
| `attendance_date` | DATE | NOT NULL, CHECK `BETWEEN '2000-01-01' AND '2100-12-31'` | 考勤日期 |
| `check_in_time` | DATETIME | NULL | 上班时间（秒精度） |
| `check_out_time` | DATETIME | NULL | 下班时间（秒精度）；CHECK 下班不早于上班 |
| `status` | VARCHAR(16) | NOT NULL, CHECK 8 种枚举 | `NORMAL` / `LATE` / `EARLY_LEAVE` / `ABSENT` / `LEAVE` / `BUSINESS_TRIP` / `FIELD` / `REST` |
| `source` | VARCHAR(16) | NOT NULL DEFAULT `MANUAL`, CHECK `CLOCK/MANUAL` | 员工打卡 / 管理员补录或修正 |
| `late_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0, CHECK ≤1440 | 迟到分钟数（`ceil` 计算） |
| `early_leave_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0, CHECK ≤1440 | 早退分钟数（`ceil` 计算） |
| `work_minutes` | INT UNSIGNED | NOT NULL DEFAULT 0, CHECK ≤1440 | 工作时长分钟（向下取整） |
| `remark` | VARCHAR(200) | NULL | 备注（服务层限制 ≤200 字符，空白存 NULL） |
| `created_by` / `updated_by` | BIGINT UNSIGNED | `created_by NOT NULL`, `updated_by NULL` | 创建/更新人 |
| `created_at` / `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP（`updated_at` ON UPDATE） | 创建/更新时间 |

索引：唯一键 `uk_attendance_record_user_date(user_id, attendance_date)`（防止同日重复记录并支撑 upsert）、`idx_attendance_record_date_status(attendance_date, status)`（月度汇总/状态过滤）、`idx_attendance_record_dept_date(dept_id, attendance_date)`（部门数据范围与月度过滤）。

### 3.29 `sys_file` 文件中心元数据表（Task7.4）

V12 新增，保存文件中心上传文件的元数据与 MinIO 对象键；二进制内容存于 MinIO 桶 `oa.storage.minio.bucket`（默认 `oa-files`），对象键由服务端生成 `file-center/{yyyy}/{MM}/{uuid}.{ext}`；列表、下载、删除按数据权限过滤，删除为元数据软删 + 对象尽力删除。

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `original_name` | VARCHAR(200) | NOT NULL | 原始文件名（服务端清洗路径与控制字符，≤200 字符） |
| `extension` | VARCHAR(16) | NOT NULL | 小写扩展名（不含点，白名单校验） |
| `content_type` | VARCHAR(100) | NOT NULL | 服务端按扩展名解析的 MIME 类型 |
| `size_bytes` | BIGINT UNSIGNED | NOT NULL | 文件大小（字节） |
| `sha256` | CHAR(64) | NOT NULL, CHECK 长度 64 | 内容 SHA-256 十六进制摘要 |
| `category` | VARCHAR(16) | NOT NULL DEFAULT `GENERAL`, CHECK 5 类枚举 | `GENERAL` / `CONTRACT` / `INVOICE` / `ATTENDANCE` / `OTHER` |
| `object_key` | VARCHAR(255) | NOT NULL, UNIQUE | MinIO 对象键（`file-center/{yyyy}/{MM}/{uuid}.{ext}`） |
| `uploader_id` | BIGINT UNSIGNED | NOT NULL | 上传人用户 ID（数据权限归属人列，逻辑引用 `sys_user.id`） |
| `uploader_name` | VARCHAR(64) | NOT NULL | 上传人显示名快照 |
| `dept_id` | BIGINT UNSIGNED | NOT NULL | 上传人所属部门 ID（数据权限归属部门列，保存时快照） |
| `dept_name` | VARCHAR(100) | NULL | 上传人所属部门名称快照 |
| `remark` | VARCHAR(200) | NULL | 备注（服务层限制 ≤200 字符，空白存 NULL） |
| `deleted` | TINYINT | NOT NULL DEFAULT 0, CHECK 0/1 | 逻辑删除：0 未删除 / 1 已删除 |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 上传时间 |
| `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP | 更新时间 |

索引与约束：唯一键 `uk_sys_file_object_key(object_key)`；普通索引 `idx_sys_file_uploader(uploader_id)`、`idx_sys_file_dept(dept_id)`、`idx_sys_file_category(category)`、`idx_sys_file_created(created_at)`；CHECK `size_bytes` 1–104857600（100 MB 硬上限）、分类枚举、软删 0/1、`sha256` 长度 64。无外键（用户/部门采用逻辑引用 + 保存时快照）。

## 4. 与后续子任务的衔接

- **Task3.2 登录与鉴权**：按 `username` 查询 `sys_user`（`deleted = 0 AND status = 1`），校验 `password` 哈希；通过 `sys_user_role` + `sys_role` 装载启用角色与数据权限范围，登录成功更新 `last_login_at`、`last_login_ip`。
- **Task3.3 动态菜单/按钮权限**：用户 → 启用角色 → `sys_role_menu` → `sys_menu`（`status = 1 AND deleted = 0`），按 `menu_type` 区分目录/菜单/按钮，按 `visible` 决定导航显示，按 `permission` 生成按钮权限集合。
- **Task3.4 数据权限（已完成）**：`DataScopeService` 依据启用角色的 `data_scope` 实时解析最终范围，`OaDataPermissionHandler` 通过 MyBatis-Plus `DataPermissionInterceptor` 为标注 `@DataPermission` 的 Mapper 语句注入 `created_by = ?` / `dept_id IN (...)` / `1 = 0` 条件；`DEPT_AND_CHILD` 使用 `sys_dept.ancestors` 物化路径查询启用且未删除的部门子树。使用约定与验证见 `docs/DATA_PERMISSION.md`，无新增表结构与迁移脚本。
- **Task3.5 登录日志与操作日志（已完成）**：`AuthService` 在登录成功/失败路径写入 `sys_login_log`；`@OperationLog` AOP 切面在标注的控制器方法（刷新令牌、退出登录、系统菜单查询）执行后写入 `sys_oper_log`，成功与异常均记录且请求参数递归脱敏；`GET /api/v1/system/login-logs`、`GET /api/v1/system/oper-logs` 提供分页查询并受 `system:log:list` 按钮权限保护。详见 `docs/AUDIT_LOG.md`。
- **Task4.1 Flowable 引擎集成（已完成）**：`oa-workflow` 引入 `flowable-spring-boot-starter-process:8.0.0`，启用引擎自管 schema 与异步执行器，关闭 classpath 自动部署；新增 `FlowableDatabaseConfig` 自动绑定当前数据库 catalog；`FlowableIntegrationIT` 验证 BPMN 部署/启动/完成任务/历史查询与级联清理。Flowable 新增 39 张 `ACT_*` 表，Flyway 仍为 V1–V3（无 V4），详见 `docs/FLOWABLE.md`。
- **Task4.2 流程定义管理（已完成）**：基于 Flowable `RepositoryService` 实现流程定义部署（BPMN XML，服务端生成 `process-<uuid>.bpmn20.xml`）、版本列表、启用/挂起与分页查询；部署/定义/资源字节直接复用 `ACT_RE_DEPLOYMENT`、`ACT_RE_PROCDEF`、`ACT_GE_BYTEARRAY`，**未新增 OA 扩展表与 Flyway 迁移（仍为 V1–V3）**；非法 BPMN/XXE 返回 400 且回滚不残留，启用/挂起仅作用于定义版本不影响已有实例。接口与权限见 `docs/API.md` §4.10–4.14，实现细节见 `docs/FLOWABLE.md` §9。
- **Task4.3 运行期执行（已完成）**：`WorkflowService` 统一启动/同意/驳回/撤回/转办/加签/委派/催办/抄送命令；Task4.5 起启动与全部命令同事务写入 §3.10–3.12 三张追踪表，流程终态同步更新绑定状态与 `finished_at`；“我的已办”查询切换为 `biz_approval_record` SQL 分页。
- **Task5.1 动态表单定义（已完成）**：新增 §3.13 `wf_form_definition` 表与 `FormDefinitionService`/`FormSchemaValidator`/`FormDefinitionController` 5 个接口；同一 `form_key` 不可变多版本、`DRAFT → PUBLISHED → ARCHIVED` 状态流转与回滚发布；权限 `business:form:list/create/publish`，写操作记 `@OperationLog`，无数据权限与种子数据。前端动态表单渲染器按 `formKey` 读取 `GET /api/v1/forms/definitions/published/{formKey}` 的 `schema` 渲染。详见 `docs/DYNAMIC_FORM.md`。
- **Task5.2 请假申请（已完成）**：新增 §3.14–§3.16 三张表与 `LeaveDateCalculator`/`LeaveApplicationService`/`LeaveApplicationController` 5 个接口；提交按工作日展开明细写入主子表，年假原子冻结余额并同事务启动 `leaveFlow` 流程（>3 天经部门负责人后流转总经理），`Idempotency-Key` 重放不重复冻结/启动；销假仅本人且 `APPROVED` 可办理，年假原子恢复 `used_days`；列表/详情经 `@DataPermission(table="biz_leave_apply")` 按 `created_by`/`dept_id` 过滤；权限 `business:leave:list/create/cancel`，写操作记 `@OperationLog`，无种子数据。审批回调与年假余额冻结→已用结算/驳回撤回释放已由 Task5.5 实现（`docs/CALLBACK.md`）；前端发起页留待 Task6.4。详见 `docs/LEAVE.md`。
- **Task5.3 报销申请（已完成）**：新增 §3.17–§3.19 三张表与 `ExpenseAmountCalculator`/`ExpenseInvoiceService`/`ExpenseApplicationService`/`ExpenseApplicationController` 6 个操作（5 个路径）；提交按明细服务端汇总金额写入主子表，先上传发票元数据（MinIO 存对象）再在提交时原子绑定并同事务启动 `expenseFlow` 流程（>5000 经部门负责人后流转财务，否则部门审批后直接结束），`Idempotency-Key` 重放不重复写库/绑定/启动；列表/详情经 `@DataPermission(table="biz_expense_apply")` 按 `created_by`/`dept_id` 过滤，已绑定发票下载按所属报销申请数据权限校验；权限 `business:expense:list/create`，写操作记 `@OperationLog`，无种子数据。审批回调已由 Task5.5 实现（流程终态自动更新 `status`，`payment_status` 保持 `UNPAID`）；`payment_status` 打款流转与前端报销页留待后续任务。详见 `docs/EXPENSE.md`。
- **Task5.4 采购/用印申请（已完成）**：新增 §3.20–§3.22 三张表与 §3.23 `wf_process_variable` 类型扩展；`PurchaseApplicationService`/`SealApplicationService`/`PurchaseApplicationController`/`SealApplicationController` 各 3 个接口（共 6 路径）；采购按明细「数量 × 单价」计算行金额并汇总写入主子表，用印写入单表；两者均预留归档编号 `archive_no`（`ARC-` + 单号），提交同事务启动 `purchaseFlow`/`sealFlow`（部门负责人 → 财务并行多实例会签全员同意 → `${highAmount}` 决定是否总经理审批，阈值默认 `50000.00` 严格大于），`Idempotency-Key` 重放不重复写库/启动；列表/详情经 `@DataPermission(table="biz_purchase_apply"/"biz_seal_apply")` 过滤；权限 `business:purchase:list/create`、`business:seal:list/create`，写操作记 `@OperationLog`，无种子数据。审批回调、状态自动更新与审批通过时 `archived_at` 归档写入已由 Task5.5 实现（驳回/撤回不归档），前端页面留待后续任务。详见 `docs/PROCUREMENT.md` 与 `docs/CALLBACK.md`。
- **Task7.1 公告通知（已完成）**：新增 §3.24–§3.25 `cms_notice`/`cms_notice_read` 两表与 V9 迁移；`AnnouncementService` 实现公告草稿→发布→下架/逻辑删除状态机、发布人自动已读、幂等标记已读/一键已读、概览、管理列表、已读/未读统计与接收人分页；`AnnouncementController` 提供 13 个接口与 7 个 `collaboration:announcement:*` 权限，写操作记“公告管理”操作日志；发布后 `afterCommit` 经 Task6.5 SSE 通道推送 `ANNOUNCEMENT_PUBLISHED`（排除发布人）。不创建 `msg_message`，菜单/权限种子留 Task10.2。详见 `docs/ANNOUNCEMENTS.md` 与 `docs/API.md` §4.26。
- **Task7.2 会议室预约（已完成）**：新增 §3.26–§3.27 `meeting_room`/`meeting_booking` 两表与 V10 迁移；`MeetingRoomService` 维护启用/停用会议室、唯一名称与指定日期占用时段，`MeetingBookingService` 实现预约创建（开始晚于当前、单次≤12 小时、参会人数≤容量、停用不可预约）、半开区间冲突校验（重叠 `409/40900`、相邻端点允许）、分页/详情（本人或 `collaboration:meeting:booking:manage`）与取消（本人或管理权限，取消释放时段、重复取消幂等）；`MeetingRoomController` 6 接口与 `MeetingBookingController` 4 接口，共 6 个 `collaboration:meeting:*` 权限，写操作记“会议室管理”/“会议室预约”操作日志；创建事务对会议室行加 `FOR UPDATE` 且冲突查询带 `FOR UPDATE`，防止并发双成功。无审批流/SSE 集成，菜单与权限种子留 Task10.2。详见 `docs/MEETING_ROOMS.md` 与 `docs/API.md` §4.27。
- **Task7.3 考勤与年假统计（已完成）**：新增 §3.28 `attendance_record` 表与 V11 迁移；`AttendanceService` 实现员工打卡（按 `oa.attendance.*` 配置计算迟到/早退/工时，`CLOCK` 来源）、管理员按 `(user_id, attendance_date)` upsert 补录/修正（`MANUAL` 来源，目标员工必须位于操作人数据权限范围内，越权 `403/40300`）、数据范围过滤的分页查询/员工选项/月度考勤汇总，以及个人年假（`leave_balance` 未初始化取默认额度）与全员年假统计（只读 `leave_balance`/`biz_leave_apply`，不修改年假余额）；`AttendanceController` 9 个接口与 `business:attendance:list/clock/manage/annual:stats` 4 个权限，写操作记“考勤管理”操作日志；无新表关联外键（用户/部门为逻辑引用+快照），菜单与权限种子留 Task10.2。详见 `docs/ATTENDANCE.md` 与 `docs/API.md` §4.28。
- **Task7.4 文件中心与考勤 Excel（已完成）**：新增 §3.29 `sys_file` 表与 V12 迁移；`FileCenterService` 实现上传（文件名清洗/扩展名白名单/大小上限/服务端对象键与 SHA-256/元数据失败清理对象）、数据范围分页、下载与删除（本人或 `collaboration:file:manage`），`MinioFileObjectStorage` 复用 `oa.storage.minio.*`（默认桶 `oa-files`）；`AttendanceExcelService` 基于 EasyExcel 4.0.3 实现考勤模板、导入预校验/正式 upsert（复用 `AttendanceService` 校验）与考勤记录/年假统计导出（上限 5000 行）；`FileCenterController` 4 接口 + `AttendanceExcelController` 4 接口，权限 `collaboration:file:{list,upload,download,delete,manage}` 与既有 `business:attendance:manage/annual:stats`，写操作分别记“文件中心”/“考勤管理”操作日志；无新表关联外键，菜单与权限种子留 Task10.2。详见 `docs/FILE_CENTER.md` 与 `docs/API.md` §4.29。
- **Task8.1 数据看板指标 API（已完成）**：**无新增表/列与 Flyway 迁移（保持 V12）**；`DashboardMetricsService`/`DashboardMetricsMapper.xml` 只读聚合既有表：审批效率读取 §3.10 `wf_business_binding`（按 `started_at` 日期筛选，`COMPLETED/(COMPLETED+REJECTED)` 计算通过率，已决实例 `TIMESTAMPDIFF(SECOND, started_at, finished_at)` 计算平均耗时并按 `process_definition_key` 拆分）；部门报销排行读取 §3.17 `biz_expense_apply`（`deleted=0`，按 `dept_id` 聚合总数/各状态计数/总金额/已通过金额）；月度考勤看板复用 §3.28 `attendance_record` 与 `AttendanceService.monthlyStats` 并补充 8 状态分布与全月每日补零。`DashboardController` 3 个只读接口与权限 `dashboard:metrics:view`；不写操作日志、无种子数据。详见 `docs/DASHBOARD.md` 与 `docs/API.md` §4.30。
- **Task10.2 演示数据**：初始化部门树（含 `ancestors` 与 `leader_user_id`）、五个角色（对应员工/部门主管/财务/总经理/系统管理员）、演示用户（密码仅为 BCrypt 哈希）、菜单与按钮权限（含 `system:log:list`、流程管理相关按钮权限、`business:form:list/create/publish`、`business:leave:list/create/cancel`、`business:expense:list/create`、`business:purchase:list/create`、`business:seal:list/create`、`collaboration:announcement:list/manage/create/update/publish/delete/stats`、`collaboration:meeting:room:list/room:manage/booking:list/booking:manage/booking:create/booking:cancel`、`business:attendance:list/clock/manage/annual:stats`、`collaboration:file:list/upload/download/delete/manage`、`dashboard:metrics:view` 及公告中心、会议室预约、考勤与年假、文件中心、数据看板菜单）及两张关联表授权记录。

## 5. 迁移与验证

- 迁移脚本：`backend/oa-boot/src/main/resources/db/migration/V2__init_rbac.sql`、`V3__init_audit_log.sql`、`V4__init_workflow_tracking.sql`、`V5__init_form_definition.sql`、`V6__init_leave_application.sql`、`V7__init_expense_application.sql`、`V8__init_purchase_and_seal_application.sql`、`V9__init_announcement.sql`、`V10__init_meeting_booking.sql`、`V11__init_attendance_record.sql`、`V12__init_sys_file.sql`
- 依赖前置：`V1__init_baseline.sql`（`sys_config`）
- 2026-12-23 在 MySQL 8.4.13 实测：Flyway 从 V1 增量迁移至 V3（`Migrating schema oa to version "3 - init audit log"`），`flyway_schema_history` 显示 V1/V2/V3 均 `success=1`；应用启动与 `GET /api/v1/baseline` 正常。
- 结构验证：V2 六表与 V3 两表均为 InnoDB + utf8mb4_0900_ai_ci；V3 两表含 2 个主键、8 个二级索引与 3 个 CHECK 约束（登录结果、操作结果、操作类型枚举）。
- 数据验证：`PermissionHttpIT` 真实 HTTP 测试实际写入登录成功/失败与操作成功/失败记录，字段均符合设计；测试清理后 RBAC 六表与两张日志表行数全部为 0。
- 2026-12-24 Flowable 8.0.0 实测（Task4.1）：已有库 `oa` 保持 Flyway V1–V3（9 张 `sys_*` 表），新增 39 张 `ACT_*` 表；`ACT_GE_PROPERTY`/`ACT_ID_PROPERTY` 共 8 行引擎元数据，`schema.version=common.schema.version=eventregistry.schema.version=8.0.0.0`；流程定义/运行实例/任务/历史/身份业务数据清理后均为 0 行。全新空库 `oa_task41_fresh` 实测 Flyway V1–V3 与 Flowable 39 张 `ACT_*` 表可在同一次启动中自动完成初始化且无 WARN/ERROR（临时库已删除）。
- 2026-12-24 Flowable 流程定义管理实测（Task4.2）：复用既有 `ACT_RE_DEPLOYMENT`/`ACT_RE_PROCDEF`/`ACT_GE_BYTEARRAY`，无新增表与 Flyway 迁移（仍为 V1–V3）；`WorkflowDefinitionHttpIT` 7/7 验证部署/版本/启停/权限/审计/非法 BPMN 回滚，测试后部署、流程定义、运行/历史、资源字节与 9600 段临时 RBAC 数据均为 0 行。
- 2026-12-24 工作流追踪落库实测（Task4.5）：Flyway 增量应用 `V4__init_workflow_tracking.sql`，新增 `wf_business_binding`、`wf_process_variable`、`biz_approval_record` 三表（InnoDB + utf8mb4_0900_ai_ci）；`WorkflowTrackingHttpIT` 4/4 与全量 `*IT` 47/47 验证三表写入、状态流转、变量类型往返、已办分页与权限/错误契约，测试后三表与 Flowable 业务表、9800 段临时 RBAC、日志均为 0 行，Redis `oa:auth:*`/`oa:wf:*` 无残留。
- 2026-12-24 动态表单定义实测（Task5.1）：Flyway 增量应用 `V5__init_form_definition.sql`，新增 `wf_form_definition` 表（InnoDB + utf8mb4_0900_ai_ci、`schema_json` JSON 列、唯一键 `(form_key, version)`、状态索引与 CHECK 约束、无外键）；`FormDefinitionHttpIT` 4/4 与全量 `*IT` 54/54 验证草稿版本递增、发布归档/幂等/回滚、已发布查询、JSON 规范化落库与错误/权限/审计契约，测试后 `wf_form_definition`、10000 段临时 RBAC、`sys_oper_log`、`sys_login_log` 均为 0 行，Redis 无残留，容器已 `docker compose down`。
- 2026-12-24 请假申请实测（Task5.2）：Flyway 增量应用 `V6__init_leave_application.sql`，新增 `leave_balance`、`biz_leave_apply`、`biz_leave_apply_detail` 三张表（InnoDB + utf8mb4_0900_ai_ci、唯一键、明细外键 `ON DELETE CASCADE`、多组 CHECK 约束）；`LeaveApplicationHttpIT` 5/5 与全量 `*IT` 59/59 验证主子表写入、年假冻结/恢复、幂等重放、流程启动回滚与长假分支、数据权限与销假状态机，测试后三表、11000 段临时 RBAC、工作流追踪/Flowable 业务表与日志均为 0 行，Redis 无残留，容器已 `docker compose down`。
- 2026-12-24 报销申请实测（Task5.3）：Flyway 增量应用 `V7__init_expense_application.sql`，新增 `biz_expense_apply`、`biz_expense_item`、`biz_expense_invoice` 三张表（InnoDB + utf8mb4_0900_ai_ci、3 个唯一键、2 个 `ON DELETE CASCADE` 外键、9 个 CHECK 约束）；`ExpenseApplicationHttpIT` 6/6 与全量 `*IT`（11 个测试类）65/65 验证主子表写入与金额汇总、真实 MinIO 发票上传/下载/删除、发票原子绑定、幂等重放、流程启动回滚与大额财务分支、数据权限与分页详情；测试后三表、12000 段临时 RBAC、工作流追踪/Flowable 业务表与日志均为 0 行，Redis `oa:*` 无残留，MinIO `expense-invoices/` 对象 0 个（桶保留），容器已 `docker compose down`（3307/6379/9000/9001/8080/5173 均空闲，命名卷保留）。
- 2026-12-24 采购/用印申请实测（Task5.4）：Flyway 增量应用 `V8__init_purchase_and_seal_application.sql`，新增 `biz_purchase_apply`、`biz_purchase_item`、`biz_seal_apply` 三张表（InnoDB + utf8mb4_0900_ai_ci、6 个唯一键共 8 个唯一键列、1 个 `ON DELETE CASCADE` 外键、11 个表级 CHECK 约束），并将 `chk_wf_process_variable_type` 扩展包含 `LIST`；`PurchaseSealApplicationHttpIT` 6/6 与全量 `*HttpIT`（10 个测试类）57/57 验证采购主子表与金额汇总、用印低/高额分支与空合同金额、财务两人并行会签全员同意、阈值边界（50000.01 进总经理、恰好 50000.00 跳过）、流程启动失败整体回滚与同键重试、数据权限与过滤分页；测试后三表、13000 段临时 RBAC、工作流追踪/Flowable 业务表与日志均为 0 行，Redis `oa:*` 无残留，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173 均空闲，命名卷保留）。
- 2026-12-24 审批终态回调实测（Task5.5）：无新增表/列与 Flyway 迁移（仍 V1–V8），状态与归档时间沿用既有列由回调同事务更新；`WorkflowBusinessCallbackHttpIT` 5/5 与全量 `*IT`（13 类）76/76 验证请假终态状态与年假 `frozen_days ↔ used_days` 结算/释放/销假恢复、报销终态且 `payment_status` 保持 `UNPAID`、采购/用印终态与审批通过写 `archived_at`（驳回/撤回为空）、年假余额异常 409 整笔回滚且同幂等键重试成功；测试后业务表、14000 段临时 RBAC、追踪表、Flowable 运行/历史/部署表与日志表均为 0 行，Redis `oa:*` 0 个，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173 均空闲，命名卷保留）。
- 2026-12-25 公告通知实测（Task7.1）：Flyway 增量应用 `V9__init_announcement.sql`，新增 `cms_notice`、`cms_notice_read` 两表（InnoDB + utf8mb4_0900_ai_ci，2 个唯一键、1 个 `ON DELETE CASCADE` 外键、8 个表级 CHECK 约束）；`AnnouncementHttpIT` 4/4 与全量 `*IT`（14 类）80/80 验证公告生命周期、发布人自动已读、读者隔离、幂等已读/一键已读、统计口径与接收人分页、状态冲突/权限/审计/OpenAPI `v0.15.0` 及 V9 结构契约；测试后 `cms_notice`/`cms_notice_read`、19000–19099/19100–19199 临时段 RBAC、公告操作日志与临时登录日志均清理复核为 0，Redis 无残留，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留）。
- 2026-12-25 会议室预约实测（Task7.2）：Flyway 增量应用 `V10__init_meeting_booking.sql`，新增 `meeting_room`、`meeting_booking` 两表（InnoDB + utf8mb4_0900_ai_ci，2 个唯一键、1 个外键、9 个 CHECK 约束）；`MeetingRoomHttpIT` 4/4 与全量 `*IT`（15 类）84/84 验证会议室 CRUD/启停/唯一名、占用时段、预约编号与预约人快照、时段重叠 `409/40900`、相邻端点允许、取消释放与幂等、停用不可预约、容量/时长/开始时间校验、`scope=MINE/ALL` 隔离、权限/审计/OpenAPI `v0.16.0` 及 V10 结构契约；测试后 `meeting_room`/`meeting_booking`、19000–19399 临时段 RBAC、会议室操作日志与临时登录日志均清理复核为 0，Redis 无残留，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留）。
- 2026-12-25 考勤与年假统计实测（Task7.3）：Flyway 增量应用 `V11__init_attendance_record.sql`，新增 `attendance_record` 表（InnoDB + utf8mb4_0900_ai_ci，1 个唯一键、2 个查询索引、7 个 CHECK 约束，无外键，用户/部门采用逻辑引用+保存时快照）；`AttendanceHttpIT` 4/4 与全量 `*IT`（16 类）88/88 验证打卡上下班与迟到/早退/工时口径、管理员 upsert 补录/修正、数据范围查询与越权补录 `403/40300`、月度汇总工作日口径、个人/全员年假统计与未初始化默认额度、权限/审计/OpenAPI `v0.17.0` 及 V11 结构契约；测试后 `attendance_record`、19400–19499 临时段 RBAC、操作/登录日志均清理复核为 0，Redis 无残留；E2E 临时 19500–19599 段数据另清，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留）。
- 2026-12-25 文件中心与考勤 Excel 实测（Task7.4）：Flyway 增量应用 `V12__init_sys_file.sql`，新增 `sys_file` 表（InnoDB + utf8mb4_0900_ai_ci，1 个唯一键 `uk_sys_file_object_key`、4 个查询索引、4 个 CHECK 约束，无外键，上传人/部门采用逻辑引用+保存时快照）；`FileCenterHttpIT` 3/3 与全量 `*IT`（17 类）91/91 验证真实 MinIO 上传/列表筛选/下载二进制与响应头/删除、SELF/DEPT/ALL 数据范围隔离、无 manage 删他人 403、非法扩展名/大小超限 400、不可见下载 404、审计日志、OpenAPI `v0.18.0` 及 V12 结构契约；测试后 `sys_file`、19700–19799 E2E 临时 RBAC/账号/文件与 18xxx IT 临时数据、操作/登录日志均清理复核为 0，Redis `oa:auth:*` 无残留，MinIO `file-center/` 对象清理；E2E 临时后端/Vite/Edge 已停止，容器已 `docker compose down`（3307/6379/9000/9001/8080/5173/9333 空闲，命名卷保留）。
- 2026-12-25 数据看板指标实测（Task8.1）：无新增表/列与 Flyway 迁移（保持 V12）；`DashboardHttpIT` 4/4 与全量 `*IT`（18 个测试类）95/95 验证审批效率（通过率/平均耗时/按流程拆分）、部门报销排行（金额排序/limit 截断与未截断总计/逻辑删除排除）、月度考勤看板（汇总复用/8 状态分布/全月每日补零/缺省当前月）及四类数据范围与 401/403/400、OpenAPI `v0.19.0`；测试后 `19800–19899` 段临时 RBAC/流程绑定/报销/考勤/登录日志均清理复核为 0，Redis `oa:auth:*` 无残留，容器已 `docker compose down`（3307/6379/9000/9001 空闲，命名卷保留）。
