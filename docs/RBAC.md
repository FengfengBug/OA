# 动态菜单、路由与按钮权限设计（Task3.3）

- 更新日期：2026-12-23
- 关联任务：Task3.3（实现动态菜单/路由与按钮权限）
- 后端：Java 25 LTS · Spring Boot 4.2.1 · Spring Security 7.2.1 · MyBatis-Plus 3.5.19
- 前端：Vue 3.5.48 · Vue Router 5.7.6 · Pinia 4.1.1 · TypeScript 6.0.3

## 1. 权限模型与实时解析

权限数据链路：

```text
sys_user --sys_user_role--> sys_role (status=1, deleted=0)
        --sys_role_menu-->  sys_menu (status=1, deleted=0)
```

`sys_menu.menu_type` 约定：

| 类型 | 含义 | 是否进入 `/auth/menus` 路由树 | 是否提供 `permission` |
|---|---|---|---|
| `M` | 目录（侧栏分组） | 是（可见且至少有一个可见子菜单时保留） | 通常为 `NULL` |
| `C` | 菜单（页面路由） | 是（`visible=1` 且父目录可访问） | 可选，通常为页面访问权限标识 |
| `F` | 按钮（操作权限） | 否 | 是，全局唯一，如 `system:user:create` |

`RbacQueryService` 每次请求实时查库，不依赖访问令牌签发时的角色快照：

1. `SysRoleMapper.selectRoleCodesByUserId` 查询启用角色，按 `sort_order, id` 升序。
2. `SysMenuMapper.selectPermissionsByUserId` 查询经启用角色获授、`status=1 AND deleted=0` 的全部非空 `permission`（去重、字典序），形成权限集合。
3. `RbacQueryService.loadAuthorities` 合并 `ROLE_<roleCode>` 与原始权限标识，交给 Spring Security `JwtAuthenticationConverter`。
4. `SysMenuMapper.selectEnabledMenusByUserId` 查询启用菜单，服务层按 `menu_type/visible` 过滤并组装树；父节点不可访问或隐藏的孤儿节点会被丢弃，空目录会被裁剪。

因此：

- 收回按钮权限、停用/隐藏菜单、调整排序后，**已签发访问令牌的下一次请求立即生效**。
- 用户被停用或逻辑删除后，`ActiveUserValidator` 在令牌解码校验阶段直接拒绝，返回 401。
- JWT 中的 `roles` 声明仅保留作展示/排障，不再用于生成接口权限；实际权限每次从数据库读取。
- 权限标识为精确字符串匹配，不支持通配符；需要“全部权限”的角色必须被授予对应菜单/按钮或后续显式配置通配策略。

## 2. 后端接口

| 方法 | 路径 | 认证 / 权限 | 返回 |
|---|---|---|---|
| `GET` | `/api/v1/auth/me` | 登录 | `CurrentUserResponse { user, permissions }` |
| `GET` | `/api/v1/auth/menus` | 登录 | `List<MenuNode>`：可见目录+菜单树（不含按钮） |
| `GET` | `/api/v1/system/menus` | `@PreAuthorize("hasAuthority('system:menu:list')")` | `List<MenuNode>`：全部启用菜单树（含按钮与隐藏节点） |

`MenuNode` 字段：`id, parentId, name, type, path, component, redirect, permission, icon, sortOrder, visible, children`。

方法级鉴权失败由 `SecurityExceptionHandler`（`@Order(HIGHEST_PRECEDENCE)`）输出统一 403 JSON：

```json
{
  "code": 40300,
  "message": "无权访问该资源",
  "data": null,
  "timestamp": "2026-12-23T15:10:00Z"
}
```

新增受按钮权限保护的接口统一使用：

```java
@PreAuthorize("hasAuthority('模块:资源:动作')")
```

## 3. `sys_menu` 字段填写约定

| 字段 | 约定 |
|---|---|
| `path` | 站内绝对路径，如 `/dashboard`、`/system/access`；不能使用 `/login`、`/forbidden`、`/`（前端保留路径），前端会补全前导 `/` 并去重 |
| `component` | 只能填写前端组件白名单键（见下表），未登记的值会被前端忽略（不注册路由、不显示侧栏） |
| `icon` | Lucide 组件 PascalCase 名称，未命中时回退 `Circle` |
| `visible` | 仅影响 `/auth/menus` 路由树与侧栏；`visible=0` 的页面仍可凭 `path` 权限直接访问（如需禁止访问应设 `status=0`） |
| `status` | `0` 表示停用：不进入路由树，也不提供 `permission` |
| `sort_order` | 同级升序，前端按后端返回顺序渲染；同值按 `id` 升序 |

### 3.1 前端组件白名单（`src/router/menuRegistry.ts`）

| `component` | 页面 | 说明 |
|---|---|---|
| `dashboard/index` | `DashboardView.vue` | 工作台 |
| `approvals/index` | `PlaceholderView.vue` | 审批中心占位（Task6 替换） |
| `applications/index` | `PlaceholderView.vue` | 业务单据占位（Task5 替换） |
| `collaboration/index` | `PlaceholderView.vue` | 协同办公占位（Task7 替换） |
| `design-system/index` | `DesignSystemView.vue` | 设计系统展示页 |
| `system/access/index` | `SystemAccessView.vue` | 权限与动态菜单验证页（按钮权限演示） |

新增页面时，在 `menuRegistry.ts` 登记组件键；禁止把数据库返回值直接拼成动态 `import()` 路径。

### 3.2 前端图标白名单（`src/layouts/navigation.ts`）

`LayoutDashboard`、`ClipboardCheck`、`FileText`、`MessagesSquare`、`Palette`、`ShieldCheck`、`Settings`、`LayoutGrid`、`Users`、`FolderTree`、`KeyRound`、`ListTree`、`BookOpen`、`UserCog`、`Circle`。未登记名称回退 `Circle`，不会导致页面渲染失败。

## 4. 前端实现

### 4.1 API 层与会话

| 文件 | 职责 |
|---|---|
| `src/api/types.ts` | 统一响应、用户、令牌、菜单节点类型 |
| `src/api/session.ts` | 本地会话存储：`localStorage['oa.auth.session'] = { accessToken, refreshToken }`，订阅通知 |
| `src/api/http.ts` | 自动附带 Bearer；401 时单飞刷新（`/auth/refresh`）并重试一次；失败清理会话并抛出 `ApiError` |
| `src/api/auth.ts` | `loginApi / logoutApi / getMeApi / getMyMenusApi` |
| `src/api/system.ts` | `getSystemMenusApi`（受 `system:menu:list` 保护） |
| `src/stores/auth.ts` | Pinia 认证上下文：会话、用户、权限集合、菜单树、加载/登录/登出、`hasPermission` |
| `src/router/dynamicRoutes.ts` | 将 `/auth/menus` 菜单树转换为路由并挂到 `shell` 父路由，支持同步/重置 |
| `src/router/menuRegistry.ts` | 组件白名单、路径规范化与可导航菜单判断 |
| `src/layouts/navigation.ts` | 菜单树 → 侧栏分组（根 C 菜单归入无标题组，根 M 目录各成一组）与命令面板条目 |
| `src/directives/permission.ts` | 全局 `v-permission` 指令与 `usePermission` 组合式函数 |

### 4.2 路由守卫流程

静态路由仅保留：`/login`（公开）、`/`（AppShell 外壳）、`/forbidden`、`:pathMatch(.*)*`（404）。

非公开路由的 `beforeEach` 流程：

1. 无访问令牌 → 重定向 `/login?redirect=<原路径>`。
2. `auth.ensureContext()` 并发请求 `/auth/me` 与 `/auth/menus`；若访问令牌失效，`http.ts` 单飞刷新后重试；仍失败则清理会话并回登录页。
3. `syncDynamicRoutes(router, auth.menus)` 为每个可导航 C 菜单注册子路由，名称固定 `menu-<菜单ID>`，meta 包含 `title / menuId / icon / permission / fromMenu`。
4. 首次注册导致路由结构变化时，返回同一 `fullPath` 重新解析，确保刚注册的动态路由命中原地址而非 404。
5. `/` 首页跳转到第一个可访问菜单；没有任何可访问菜单时进入 `/forbidden`（提供“重新同步权限”与“退出并切换账号”）。

未授权菜单不会注册路由，直接访问其 URL 会落到 404 页面（提示地址不存在或未被授予菜单权限）；已授权菜单的页面刷新可直接恢复（会话持久化 + 守卫重新同步）。

退出登录（顶栏按钮或命令面板）调用 `/auth/logout`，无论接口成功或失败都会清理本地会话、调用 `resetDynamicRoutes` 移除全部动态路由，再跳转登录页。

### 4.3 按钮权限

```vue
<MagneticButton v-permission="'system:menu:list'" @click="loadSystemMenus">
  读取系统菜单
</MagneticButton>
<MagneticButton v-permission="['system:user:create', 'system:user:update']">
  任一权限满足即可显示
</MagneticButton>
```

- 指令在 `mounted` / `updated` 时根据 `auth.permissions` 设置 `el.hidden`、`aria-hidden="true"` 与 `data-permission-denied="true"`；权限集合变化后可逆恢复显示。
- 指令为空值（`undefined` / `''`）时视为不限制。
- 也可使用 `usePermission()` 的 `hasPermission / hasAnyPermission / hasRole` 处理 `:disabled` 或复杂条件渲染。
- **安全边界**：前端隐藏按钮只改善体验，不能替代后端鉴权；每个真实写接口必须使用 `@PreAuthorize("hasAuthority('...')")`。
- 演示页 `/system/access` 中：`system:menu:list` 按钮调用真实接口 `/api/v1/system/menus`；`system:user:create` 与 `system:user:delete` 为前端显隐演示按钮（真实用户管理接口将在后续任务接入同一权限标识）。

### 4.4 安全与已知限制

- 演示阶段访问令牌与刷新令牌保存在 `localStorage` 以支持刷新恢复；生产环境建议刷新令牌改用 `HttpOnly + Secure + SameSite` Cookie，访问令牌缩短寿命并配合 CSP 降低 XSS 风险。
- 前端单飞刷新期间并发 401 共用同一个刷新请求；刷新令牌轮换后旧值立即失效，因此不能多标签页同时使用同一刷新令牌（可后续增加 `BroadcastChannel` 同步或服务端宽限期）。
- 权限查询按请求访问数据库（用户状态 + 角色 + 权限/菜单），后续可在角色/菜单变更处引入短 TTL 缓存或版本号失效，当前任务优先保证实时性与正确性。
- 角色停用而非用户停用不会让已签发访问令牌返回 401，但该角色对应的 `ROLE_*` 与权限集合会在下一次请求立即消失，按钮/接口随即拒绝（403 或空菜单）。
- 数据权限（本人 / 本部门 / 本部门及下级 / 全公司）尚未实现，属于 Task3.4 范围；当前 `data_scope` 字段保持只读。

## 5. 验证摘要（2026-12-23）

- 单元测试 26/26：`oa-common` 5、`oa-boot` 21（新增 `RbacQueryServiceTest` 6、`ActiveUserValidatorTest` 2）。
- 后端 HTTP 集成 15/15：登录/刷新/登出回归、`/auth/me`、`/auth/menus`、`/system/menus` 200/403/401、动态权限收回/恢复、菜单停用/恢复、用户停用/恢复均即时生效。
- 浏览器端到端 13/13（Edge headless CDP）：未登录重定向、错误密码提示、管理员/基础账号动态侧栏与按钮显隐、真实接口 200/403、刷新恢复会话与动态路由、访问令牌失效单飞刷新、命令面板动态命令与退出登录、未授权地址 404、390px 登录页布局；无未捕获异常与控制台错误。
- 验证后已停止应用与 Vite、`docker compose down`、清理临时 RBAC 数据与 Redis `oa:auth:*` 键、删除 `.tmp-task33`；未新增 Flyway 迁移，数据库仍为 V2。