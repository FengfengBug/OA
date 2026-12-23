# 数据权限设计与使用说明（Task3.4）

- 状态：已完成（2026-12-23）
- 范围：后端数据权限基础设施（`本人 / 本部门 / 本部门及下级 / 全公司`）
- 现状：无新增 HTTP 接口、无新增 Flyway 迁移（数据库结构保持 V2）、无种子数据
- 相关代码：`oa-common` 注解与上下文、`oa-system` 部门/角色查询、`oa-boot` 解析服务与 MyBatis-Plus 拦截处理器

## 1. 目标

在 RBAC 功能权限（菜单/按钮）之外，为业务数据查询与写操作提供统一、可复用、默认安全的数据范围过滤能力：

- `1 本人`：仅看到/操作本人创建的数据（`created_by = 当前用户ID`）。
- `2 本部门`：仅看到/操作所属部门的数据（`dept_id = 所属部门ID`）。
- `3 本部门及下级`：看到/操作所属部门及全部启用下级部门的数据（`dept_id IN (...)`）。
- `4 全公司`：不追加数据过滤条件。

## 2. 数据范围解析规则

解析入口为 `DataScopeService.currentScope()`（从 Spring Security `Jwt` 主体读取 `sub` 用户 ID）与 `resolveForUser(userId)`（显式用户 ID，便于内部复用与单元测试）。

### 2.1 多角色合并

- 每次查询实时读取 `sys_role`（通过 `sys_user_role` 关联），只统计 `r.deleted = 0 AND r.status = 1` 的角色。
- 任一启用角色为 `4 全公司` → 最终 `ALL`。
- 否则按 `3 本部门及下级 > 2 本部门 > 1 本人` 取最大范围。
- 没有启用角色、角色范围为空或非法值 → 按 `1 本人` 兜底（最小权限）。
- 未知用户、停用用户（`status != 1`）、逻辑删除用户（`deleted != 0`）或未认证 → 内部枚举 `NONE`，SQL 追加 `1 = 0`（无可见数据，fail-closed）。

### 2.2 部门有效性

- `DEPT` 与 `DEPT_AND_CHILD` 要求用户所属部门存在、`status = 1` 且 `deleted = 0`；否则返回 `NONE`（不降级为本人，避免停用部门继续可查）。
- `DEPT_AND_CHILD` 使用 `sys_dept.ancestors` 物化路径构造完整子树路径 `ancestors + "," + deptId`，通过 `SysDeptMapper.selectActiveSubtreeIds` 一次查询：
  ```sql
  SELECT id
  FROM sys_dept
  WHERE deleted = 0
    AND status = 1
    AND (id = #{deptId}
         OR ancestors = #{path}
         OR ancestors LIKE CONCAT(#{path}, ',%'))
  ORDER BY id ASC
  ```
- `ancestors` 必须是逗号分隔的数字 ID 序列（正则 `\d+(,\d+)*`），异常格式记录 warn 并按 `NONE` 处理，避免 `LIKE` 通配符注入。
- 结果始终包含用户自己的有效部门并去重；已停用、已逻辑删除的下级部门不进入可见部门集合。

### 2.3 实时性

- 角色 `data_scope` 修改、角色停用/启用、用户停用/删除、部门状态或部门树调整，均在下一次标注数据权限的查询立即生效（无快照、无缓存）。
- 代价是每次带数据权限的查询会额外执行用户、角色及（按需）部门子树查询；后续如出现性能问题，可在请求级做短期缓存或基于角色/部门版本号失效。

## 3. SQL 改写规则

`OaDataPermissionHandler` 实现 MyBatis-Plus 3.5.19 的 `MultiDataPermissionHandler`，由 `DataPermissionInterceptor` 在查询、更新、删除语句上调用：

| 生效范围 | 追加条件（示例） |
| --- | --- |
| `ALL` | 返回 `null`，不追加条件 |
| `SELF` | `<qualifier>.created_by = 9303` |
| `DEPT` | `<qualifier>.dept_id IN (9301)` |
| `DEPT_AND_CHILD` | `<qualifier>.dept_id IN (9301, 9302)` |
| `NONE` / 未认证 / 上下文缺失 | `1 = 0` |

- `<qualifier>` 优先使用表别名（如 `u.created_by`），没有别名时使用表名（如 `sys_user.created_by`）；保证多表关联不产生歧义。
- 原有 `WHERE` 条件由 MyBatis-Plus 自动以 `AND` 合并，并通过括号保护低优先级条件（如原有 `OR`）。
- `UPDATE` / `DELETE` 同样追加条件，防止越权修改/删除；`INSERT` 不追加过滤条件。
- `MybatisPlusConfig` 中 `DataPermissionInterceptor` 位于 `PaginationInnerInterceptor` 之前，分页 count 与列表查询均带数据权限条件。

## 4. 使用方式

### 4.1 标注 Mapper

数据权限是**显式启用（opt-in）**：只有标注 `@DataPermission` 的 Mapper 方法（或 Mapper 接口）才会被改写，登录、RBAC 菜单加载等系统查询不受影响。

```java
public interface LeaveApplyMapper extends BaseMapper<LeaveApply> {

    @DataPermission(table = "biz_leave_apply")
    @Select("""
            SELECT * FROM biz_leave_apply
            WHERE deleted = 0
            ORDER BY id DESC
            """)
    List<LeaveApply> selectScopedList();
}
```

- `table`：必填，需要过滤的物理表名；多表查询中只过滤该表。
- `deptColumn`：默认 `dept_id`，可覆盖为业务表的部门归属列名。
- `ownerColumn`：默认 `created_by`，可覆盖为业务表的归属人列名。
- 注解可放在 Mapper 接口上作为类级别默认规则，方法级别注解优先。
- 注解属性仅允许合法 SQL 标识符（`[A-Za-z_][A-Za-z0-9_]*`），非法配置在首次执行时报错并记录日志，避免 SQL 注入。

### 4.2 跳过数据权限

如后台定时任务、系统初始化等确需全量扫描，使用 MyBatis-Plus 原生忽略注解（同时保留 `@DataPermission` 或不标注均可）：

```java
@DataPermission(table = "sys_user")
@InterceptorIgnore(dataPermission = "true")
@Select("SELECT * FROM sys_user WHERE deleted = 0")
List<SysUser> selectAllForSystemJob();
```

### 4.3 业务表约定

- 需要数据权限的表应包含 `created_by`（归属人用户 ID）与 `dept_id`（归属部门 ID）字段；如使用其他列名，在 `@DataPermission` 中显式指定。
- 归属字段为 `NULL` 的记录在 `SELF`/`DEPT`/`DEPT_AND_CHILD` 下不可见；如业务需要“无归属视为公共数据”，应改用 `ALL` 角色或显式使用 `@InterceptorIgnore` 单独查询。
- 异步线程、定时任务、消息消费者不会自动继承 `SecurityContext`；未建立认证上下文时按 `NONE` 处理（返回空结果/影响 0 行），如需访问数据必须显式传递用户身份或使用 `@InterceptorIgnore(dataPermission = "true")`。
- 列表、详情、导出、修改、删除等所有需要数据隔离的 Mapper 语句都必须标注；漏标不会自动隔离（系统查询不能被误过滤）。

## 5. 代码索引

| 模块 | 文件 | 说明 |
| --- | --- | --- |
| `oa-common` | `com/oa/common/datascope/DataPermission.java` | 数据权限注解（表名、部门列、归属人列） |
| `oa-common` | `com/oa/common/datascope/DataScopeType.java` | 范围枚举 `SELF/DEPT/DEPT_AND_CHILD/ALL/NONE` |
| `oa-common` | `com/oa/common/datascope/DataScopeContext.java` | 解析结果 record（范围、用户、部门、可见部门集合） |
| `oa-system` | `com/oa/system/mapper/SysRoleMapper.java` | 新增 `selectDataScopesByUserId`（仅启用未删除角色） |
| `oa-system` | `com/oa/system/mapper/SysDeptMapper.java` | 新增 `selectActiveSubtreeIds`（启用未删除部门子树） |
| `oa-boot` | `com/oa/boot/datascope/DataScopeService.java` | 当前认证解析、多角色合并、部门子树解析、安全兜底 |
| `oa-boot` | `com/oa/boot/datascope/OaDataPermissionHandler.java` | `MultiDataPermissionHandler` 实现、注解解析缓存、JSqlParser 条件构造 |
| `oa-boot` | `com/oa/boot/config/MybatisPlusConfig.java` | 注册 `DataPermissionInterceptor`（分页拦截器之前） |
| `oa-boot` 测试 | `.../datascope/DataScopeServiceTest.java` | 解析规则、边界、认证上下文单元测试（10 个） |
| `oa-boot` 测试 | `.../datascope/OaDataPermissionHandlerTest.java` | 注解解析、表匹配、SQL 条件、fail-closed 单元测试（12 个） |
| `oa-boot` 测试 | `.../it/DataPermissionMysqlIT.java` + `it/mapper/DataScopeUserMapper.java` | 真实 MySQL + MyBatis-Plus 拦截器集成测试（12 个，测试源码不进入生产包） |

## 6. 验证摘要（2026-12-23）

### 6.1 单元测试与打包

- 命令：`backend` 目录执行 `.\mvnw.cmd -B clean package`
- 结果：7 模块 `BUILD SUCCESS`，单元测试 **43/43 通过**：
  - `oa-common` 5（`GlobalExceptionHandlerTest`）
  - `oa-boot` 38（原有 21 + `DataScopeServiceTest` 10 + `OaDataPermissionHandlerTest` 12）
- 产出可执行 `oa-boot-0.1.0-SNAPSHOT.jar`；无新增 Flyway 迁移，仍为 V2。

### 6.2 MySQL 集成测试

- 命令：启动 MySQL 容器后，设置 `OA_RUN_MYSQL_IT=true`、数据库与 JWT 环境变量，执行：
  `.\mvnw.cmd -B -pl oa-boot -am test -Dtest=DataPermissionMysqlIT -Dsurefire.failIfNoSpecifiedTests=false`
- 结果：Spring Boot 4.2.1 完整上下文启动成功（`Started DataPermissionMysqlIT`，验证无拦截器循环依赖），**12/12 PASS**：
  - 部门树：总部 → 研发中心 → 研发一组 → 研发一组A（三级），以及停用的研发二组、市场部 → 市场一组。
  - `ALL`（角色 4）看到全部 13 条测试用户。
  - `DEPT_AND_CHILD`（角色 3）看到本部门 + 启用下级及更深层下级共 10 条，排除停用部门与兄弟部门用户。
  - `DEPT`（角色 2）仅看到本部门；`SELF`（角色 1）仅看到 `created_by=本人` 的跨部门 3 条。
  - 多角色 `本人+本部门` 生效本部门、`本人+本部门及下级` 生效本部门及下级；无角色与停用全公司角色均按本人兜底。
  - 所属部门停用 → 0 条；未认证 → 0 条。
  - 带别名 SQL 保留原 `WHERE` 并追加限定条件；分页查询 `total=10`、每页 4 条（count 与记录都过滤）。
  - `UPDATE` 仅影响可见部门 8 条，不可见部门 0 条；`@InterceptorIgnore(dataPermission = "true")` 跳过过滤返回 13 条。
  - 测试类使用 `@Transactional`，测试结束 MySQL RBAC 六表行数均为 0。

### 6.3 HTTP 回归冒烟（拦截器启用后的真实 jar）

- 以 JDK 25 启动打包后的 `oa-boot` jar（MySQL 8.4.13 + Redis 7.4.12），临时写入冒烟账号/角色/菜单，执行 HTTP 脚本 **11/11 PASS**：
  - 健康检查 200；未认证 `/api/v1/baseline` 401 JSON；错误密码登录 401。
  - 登录成功返回令牌；`/auth/me` 返回用户、`IT_SMOKE_ADMIN` 角色与权限；`/auth/menus` 返回 1 个动态菜单。
  - 无 `system:menu:list` 访问 `/system/menus` 仍为 HTTP 403 `code=40300`；Bearer `/baseline` 200 且 `migrationVersion=2`。
  - `/v3/api-docs` 可访问且含 `/api/v1/auth/me`；登出 200；登出后原访问令牌立即 401。
- 清理：临时 SQL 数据全部删除（RBAC 六表 0 行）；Redis `oa:auth:*` 键 0 个；后端进程已停止；`docker compose down` 后 8080/5173/9222/3307/6379 均未监听；临时目录 `.tmp-task34` 已删除；命名卷保留。

## 7. 已知限制与后续约定

- 单条语句只支持一个 `@DataPermission` 规则（一个物理表）；如关联查询需要同时过滤多张业务表，应拆分查询或在应用层二次过滤，后续可扩展为多表规则。
- 注解解析基于 Mapper 接口方法（MyBatis MappedStatement ID 的最后一段为方法名）；纯 XML 且无对应 Java Mapper 方法的语句不会被识别，需要补充 Mapper 方法或后续引入 XML statement 注册表。
- 数据权限通过 MyBatis-Plus 拦截器作用于 SQL；直接使用 `JdbcTemplate`、原生 JDBC 或手写 SQL 绕过 Mapper 时不会自动生效。
- `SELF`/`DEPT` 过滤依赖业务表 `created_by`/`dept_id` 准确写入；业务单据创建时必须在服务层写入当前用户 ID 与所属部门 ID（Task5 系列实现时落实）。
- 全公司范围不追加部门过滤；已停用/已删除业务数据仍由业务查询自身的状态/逻辑删除条件控制。
- 当前未按请求缓存解析结果，每次带数据权限的 SQL 解析会产生额外数据库查询；如需优化应保证角色/部门变更的失效一致性。
- 本任务没有新增业务表、迁移脚本或种子数据；演示角色/用户仍由 Task10.2 初始化。