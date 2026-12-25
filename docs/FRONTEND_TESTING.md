# 前端测试基线（Task9.2 / Task9.4）

> 更新：2026-12-25 23:35 · 范围：前端组件/状态/路由/权限指令测试、可访问性/键盘/reduced motion 专项与真实浏览器 E2E smoke
> 可访问性专项细节见 [`docs/ACCESSIBILITY.md`](./ACCESSIBILITY.md)；本轮仅改前端与测试/文档：Flyway 保持 **V12**，OpenAPI 保持 **v0.19.0**，`frontend/package.json` 依赖未增减。

## 1. 最新结果

| 层级 | 命令 | 结果 |
|---|---|---|
| 组件/单元测试（Vitest + happy-dom） | `cd frontend; pnpm test` | **45 个测试文件 328/328 PASS**（Task9.2 基线 44 文件 322 项 + Task9.4 新增 **1 文件 3 项** 及 AppShell **+3 项**，并补强登录/Toast/ApprovalCard 断言） |
| 类型检查 | `cd frontend; pnpm type-check` | `vue-tsc -b` 通过 |
| 生产构建 | `cd frontend; pnpm build` | `vue-tsc -b && vite build` 通过（`✓ built in 5.88s`，无 >500 kB chunk 告警） |
| E2E smoke（真实 Edge headless + CDP） | `pwsh -NoProfile -File scripts/e2e-smoke.ps1` | **14/14 步骤 PASS**（`durationMs=8596`，0 未捕获异常 / 0 console.error / 0 非预期失败请求） |
| 清理复核 | 启动 MySQL/Redis 查询后停止容器 | MySQL 固定测试 ID 相关 8 张表计数均为 **0**；Redis `DBSIZE=0`；8080/5173/9333 无监听；`docker compose down` 完成，命名卷保留 |

## 2. 本轮新增组件测试（11 个文件，+84 项）

| 测试文件 | 项数 | 覆盖重点 |
|---|---:|---|
| `src/design-system/__tests__/GlassSurface.spec.ts` | 5 | 默认与自定义标签/变体/圆角/内边距/交互/无模糊、glow 光层、指针坐标写入与离开/取消清理、触摸与 reduced-motion 跳过、禁用 glow 不追踪 |
| `src/design-system/__tests__/MagneticButton.spec.ts` | 6 | 默认与 type/size/variant/block/icon-only/loading 状态、pointermove 磁吸计算/回弹、触摸/reduced-motion/禁用/不可磁吸/零尺寸跳过、loading 重置位移 |
| `src/design-system/__tests__/ApprovalCard.spec.ts` | 5 | 审批摘要/加急/金额/标签渲染、批准/驳回事件与状态事件、已通过撤回与非待审批无按钮、自定义 actions 插槽/头像覆盖/隐藏页脚、可点击卡片外层不再使用 `role=button`（鼠标点击选中 + 原生“选择”按钮触发 `select`，点击内部按钮不误触发选择，静态卡片忽略） |
| `src/design-system/__tests__/FluidTabs.spec.ts` | 4 | 触发器/角标（含 0）/禁用/默认值/aria-label 渲染、受控 modelValue/stretch/size 尺寸、`update:modelValue` 转发（含数字字符串化）、具名面板插槽接收 item 元数据 |
| `src/design-system/__tests__/ToastIsland.spec.ts` | 4 | 首条通知展开详情/role=status/`aria-atomic`/`aria-controls` 与详情 id 一致/手动关闭、队列 +N 与 `aria-label`/下一条升级/危险通知 assertive、动作按钮执行并关闭、自动消失与悬停暂停/离开恢复 |
| `src/design-system/__tests__/token-contrast.spec.ts` | 3 | Task9.4 新增：直接读取 `tokens.css` 按 WCAG 公式计算，暗/亮 4 级文本与 4 个语义色在 7 种实色表面 ≥4.5:1、焦点环 ≥3:1、主按钮文字 ≥4.5:1 |
| `src/stores/__tests__/auth.spec.ts` | 10 | 未登录默认值、权限 trim 精确匹配/any-of/角色判断、并发 `ensureContext` 去重与导航派生状态、昵称/角色/无菜单回退、401 清会话与非 401 保留、登录成功、登录后上下文失败抛错并清会话、登出 API 失败仍清本地状态、外部会话同步 |
| `src/directives/__tests__/permission.spec.ts` | 5 | 单权限隐藏（hidden + aria-hidden + data-permission-denied）、权限满足移除标记、数组任一满足与空值放行、宿主重渲染后按最新权限重算、`usePermission` 组合式助手 |
| `src/router/__tests__/dynamicRoutes.spec.ts` | 6 | 嵌套目录动态注册与路由 meta、重复同步返回 false、菜单变化替换旧路由、非法/保留/重复/未知组件/非 C 菜单跳过、无前导斜杠路径规范化、`resetDynamicRoutes` 移除并可重新同步 |
| `src/router/__tests__/guard.spec.ts` | 15 | 未登录保护重定向与 `redirect` query（根路径不附带）、已认证根路径加载上下文跳首菜单、无菜单回退 forbidden、登录页已认证跳安全目标、9 组不安全/无效 redirect 回退、首次访问动态路由保留 query 重新解析、上下文失败回登录、未知路径进 404 不循环、登录页公开访问、已加载上下文短路 |
| `src/views/__tests__/LoginView.spec.ts` | 16 | 空表单本地校验与 `aria-invalid`/`aria-describedby`/角色 alert/聚焦首个缺失项、成功登录 trim 账号/同步动态路由/跳安全 redirect、9 组 redirect 回退、ApiError 文案与清空密码/焦点回密码框后重试、非 API 异常通用提示、提交中防重复提交与 loading、主题切换持久化、登录后 auth store 状态 |
| `src/layouts/__tests__/AppShell.spec.ts` | 11 | 侧栏菜单/顶栏标题/用户信息渲染与通知流生命周期（start/stop/setActionHandler）、空菜单提示与默认标题、主题切换与命令面板同步、按钮/Ctrl+K 打开命令面板与事件转发、通知面板连接状态/重试/空态/关闭、通知弹层焦点进入与 Escape 焦点归还、路由切换 `aria-live` 播报与跳转链接/主内容地标、移动端抽屉 Tab 焦点陷阱与 Escape 归还、通知项跳转与不安全/无权限 URL 拒绝并 warning toast、退出登录清动态路由/会话并跳登录、桌面侧栏折叠（含折叠后 `aria-label`） |

## 3. 测试发现并修复的生产缺陷

`frontend/src/router/index.ts` 的全局守卫在首次访问动态菜单路由时，注册动态路由后会返回 `{ path: to.fullPath, replace: true }` 触发重新解析。Vue Router 5 会把 `path` 中的 `?tab=todo` 截断，导致首次访问 `/approvals?tab=todo` 或未知路径 `/does-not-exist?from=smoke` 的查询参数丢失。

修复为显式保留路径、查询与 hash：`return { path: to.path, query: to.query, hash: to.hash, replace: true }`。`guard.spec.ts` 覆盖首次访问动态路由保留 `?tab=todo`，以及未知路径完整进入 404。该修复只影响前端路由守卫，不涉及后端接口或数据库。

## 4. E2E smoke

### 4.1 组成

| 文件 | 作用 |
|---|---|
| `frontend/e2e/smoke.mjs` | 零第三方依赖的 Node 22 smoke 脚本：原生 `fetch` + 原生 `WebSocket` 直连 Edge CDP，驱动真实页面完成登录/路由/交互/刷新/退出；异常时输出诊断 JSON 与临时截图并关闭浏览器 |
| `frontend/e2e/smoke-seed.sql` | 本地测试专用临时种子：部门/用户/角色（ID `19801`）、菜单（`19800`–`19803`，含 `/dashboard`、`/design-system` 与 `dashboard:metrics:view` 按钮权限），账号 `e2e_smoke_admin / DashE2e#2026`（固定 BCrypt 哈希，非生产种子） |
| `frontend/e2e/smoke-cleanup.sql` | 幂等清理固定测试 ID 与测试账号相关的角色菜单、用户角色、菜单、角色、登录/操作日志、用户、部门，可重复执行 |
| `scripts/e2e-smoke.ps1` | 一键编排：复用/启动 Docker Compose、等待三容器 healthy、灌种子、启动 JDK 25 后端 jar 与 Vite、运行 Edge headless smoke、清理数据库与本次新增 Redis 键、按需 `docker compose down` |

### 4.2 覆盖步骤（14/14 PASS）

1. 未登录访问 `/dashboard` 被守卫重定向 `/login?redirect=/dashboard`；登录页 `lang=zh-CN`、标题“登录 · OA 协同办公”、`main` 地标、标签关联与全部可见交互元素可访问名称。
2. 空账号/密码提交显示“请输入账号和密码”，`role=alert`/`aria-invalid`/`aria-describedby` 正确关联、焦点到账号框；真实 Tab 移动至密码框并验证 `:focus-visible` 可见焦点。
3. 错误密码提交返回统一提示“用户名或密码错误”，清空密码、关联错误并聚焦密码框。
4. 正确账号登录成功，动态路由/菜单注册完成；进入数据看板空数据态，顶栏用户/侧栏菜单正确；页面标题更新为“数据看板 · OA 协同办公”，跳转链接/路由播报/地标完整且交互元素均有可访问名称。
5. 键盘 Enter 激活跳转链接将焦点移入主内容；Enter 打开通知弹层后焦点进入 `role=dialog` 弹层，Escape 关闭并归还铃铛按钮焦点。
6. `Ctrl+K` 打开命令面板：combobox/listbox/`aria-activedescendant`/`aria-selected`/选项 `tabindex=-1` 与 `:focus-within` 可见焦点；空结果 `aria-expanded=false` 且无悬空 `aria-controls`、空态 `role=status`；Esc 关闭后焦点回 `.command-trigger`；重新打开输入“设计系统”回车跳转，页面标题更新为“设计系统 · OA 协同办公”且 `aria-live` 播报“已进入设计系统页面”；设计系统页交互元素都有可访问名称。
7. Toast 示例展示 `ToastIsland`：实时区域 `aria-live=polite`/`aria-atomic=true`，toggle 的 `aria-expanded`/`aria-controls` 与详情 id 一致，折叠/展开双向验证后关闭；切换主题后 `data-theme` 与 `localStorage['oa-theme']` 同步更新。
8. 整页刷新后仍停留在 `/design-system`，登录会话、动态路由、页面标题与主题偏好全部恢复。
9. FluidTabs 聚焦当前标签后按 `→` 切换到“已处理”，焦点与激活标签一致，`tab-panel-processed` 可见且标签区交互元素均有可访问名称。
10. 键盘 Enter 打开 `SpringModal`：`dialog`/`aria-modal`/标题“审批意见”/描述关联完整，焦点进入弹窗，连续 8 次 Tab 不逃逸，Escape 关闭后焦点归还触发按钮，退出过渡结束后继续后续步骤。
11. CDP 模拟 `prefers-reduced-motion: reduce`：`data-smooth-scroll=native`、无 `.lenis` 类、环境与激活标签面板 `animation-name:none`、运行中 >1ms 动画数为 0、`scroll-behavior:auto`、`--duration-fast=0.01ms`；恢复偏好后重新启用 Lenis。
12. 侧栏点击返回 `/dashboard`，标题与路由播报同步更新；退出登录回 `/login`，本地会话清理、主题偏好保留、标题恢复“登录 · OA 协同办公”。
13. 退出后再次整页访问 `/dashboard` 仍被守卫重定向登录并保留 `redirect`。
14. 全程无未捕获异常、无 `console.error`、无非预期的浏览器错误日志或失败响应（仅允许步骤 3 故意触发的登录 401）。

### 4.3 运行方式

```powershell
# 默认使用本机 Microsoft Edge、JDK 25、Docker Compose 与 deploy/.env；结束后自动清理并停止本次启动的容器
cd D:\Project\Java\OA
pwsh -NoProfile -File .\scripts\e2e-smoke.ps1

# 可选参数
pwsh -NoProfile -File .\scripts\e2e-smoke.ps1 -KeepInfra        # 保留本次启动的容器（仍清理测试数据与临时进程）
pwsh -NoProfile -File .\scripts\e2e-smoke.ps1 -EdgePath 'D:\Tools\Edge\Application\msedge.exe' -CdpPort 9333

# 仅手动运行浏览器部分（需自行准备好后端、前端与种子）
cd frontend
node e2e/smoke.mjs
```

脚本行为说明：

- 固定使用后端 `8080`、Vite `5173`（`strictPort`）与默认 CDP `9333`；运行前检查端口占用，被占用时直接报错，不终止用户已有进程。
- 若检测到已有 3 个 Compose 容器运行则复用；否则自行 `docker compose up -d` 并在结束时 `down`（不删除命名卷）。
- Redis 清理采用“测试前后键集合差集”，只删除 smoke 新增的令牌/黑名单键，不执行全库 `FLUSHDB`。
- 后端 jar 不存在时自动执行 `mvnw.cmd -q -DskipTests package`；可用 `-SkipBackendBuild` 禁止自动构建。
- smoke 脚本按环境变量可覆盖 `OA_E2E_BASE_URL`、`OA_E2E_USERNAME`、`OA_E2E_PASSWORD`、`OA_E2E_EDGE_PATH`、`OA_E2E_CDP_PORT`、`OA_E2E_HEADLESS=false`（调试时显示浏览器窗口）。

## 5. 已知限制与边界

- 未引入 Playwright/Cypress 等重型 E2E 框架，因而没有内置 trace/video/并行 sharding/CI 浏览器矩阵；当前以零依赖 Node + CDP 适配本机 Windows + Edge 环境。若后续进入 CI，可将 `smoke.mjs` 作为入口接入 Linux Chromium 或迁移到 Playwright。
- E2E smoke 覆盖登录/守卫/动态菜单/命令面板（含空态与键盘焦点归还）/Toast（含详情 aria 关联）/主题/刷新恢复/FluidTabs 方向键/SpringModal 焦点陷阱与焦点归还/通知弹层键盘/reduced motion/退出主链路；审批、业务表单、文件、考勤等页面已有各自任务的历史真实浏览器验证，可访问性专项细节与边界见 `docs/ACCESSIBILITY.md`。
- `smoke-seed.sql` 使用固定测试 ID 与固定测试密码哈希，仅用于本地测试库；生产种子（角色/菜单/看板权限等）仍归 Task10.2。
- 组件测试与对比度测试未配置覆盖率阈值门禁（与后端 Task9.1 一致）；`auth.spec.ts` 使用模块级会话缓存，因此通过 `setSession`/`clearSession` 验证同步而非直接重载 localStorage 初始恢复。
- 前端构建仍会提示 45 个并行 worker 的启动耗时；未开启 `isolate: false` 是为了保持各测试文件环境/模块隔离，避免共享 Pinia 或 DOM 状态导致偶发互相污染。
- 本轮未修改后端生产代码、接口文档、OpenAPI 版本、Flyway 迁移或依赖清单；Task9.3（后端越权/幂等/并发专项）已完成，Task10.1 尚未开始。