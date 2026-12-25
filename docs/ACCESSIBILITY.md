# 可访问性专项基线（Task9.4）

> 更新：2026-12-25 23:35 · 范围：登录页、App Shell、命令面板、通知弹层、Toast Island、FluidTabs、SpringModal、ApprovalCard、设计令牌对比度、键盘操作与 `prefers-reduced-motion`
> 目标：WCAG 2.1 AA（正文 4.5:1、非文本焦点指示 3:1、键盘可达且焦点可见、语义可被辅助技术理解）
> 本轮仅改前端与测试/文档：后端、接口签名、OpenAPI v0.19.0、Flyway V12、依赖清单均未变。

## 1. 最新结果

| 检查项 | 命令 / 方式 | 结果 |
|---|---|---|
| 前端单元/组件测试 | `cd frontend; pnpm test` | **45 个测试文件 328/328 PASS**（Task9.2 基线 44 文件 322 项；本轮新增 `token-contrast.spec.ts` 3 项 + `AppShell.spec.ts` 3 项，并补强登录/Toast/ApprovalCard 断言） |
| 类型检查 | `cd frontend; pnpm type-check` | `vue-tsc -b` 通过 |
| 生产构建 | `cd frontend; pnpm build` | 通过（`✓ built in 5.88s`），无 >500 kB chunk 告警 |
| 真实浏览器 E2E（Edge headless + CDP） | `pwsh -NoProfile -File scripts/e2e-smoke.ps1` | **14/14 步骤 PASS**（`durationMs=8596`；0 未捕获异常 / 0 console.error / 0 非预期失败请求） |
| E2E 数据清理 | 脚本清理后复核并 `docker compose down` | MySQL 固定 ID 相关 8 张表计数全 **0**，Redis `DBSIZE=0`，8080/5173/9333 无监听，容器/测试网络移除（命名卷保留） |

## 2. 审计方法

1. **静态审计**：检查语义地标/标题层级、图标按钮可访问名称、表单标签关联、`aria-*` 状态、嵌套交互控件、`outline: none` 的焦点补偿、`prefers-reduced-motion` 的 CSS/JS 双通道。
2. **组件测试（Vitest + happy-dom）**：登录错误关联与焦点、通知弹层/移动端抽屉焦点归还与陷阱、命令面板/弹层在 E2E 中验证、Toast 展开关联、ApprovalCard 不再嵌套交互控件、令牌对比度自动计算。
3. **真实浏览器（Edge headless + CDP）**：真实键盘事件（Enter / Tab / Shift+Tab / Escape / ArrowRight / Ctrl+K）、原生焦点移动与 `:focus-visible`、`dialog`/`combobox`/`listbox`/`tablist` ARIA 关系、`Emulation.setEmulatedMedia` 模拟 `prefers-reduced-motion: reduce` 并验证恢复。
4. **对比度计算**：`src/design-system/__tests__/token-contrast.spec.ts` 直接读取 `tokens.css`，解析暗/亮主题变量并按 WCAG 相对亮度公式断言。

## 3. 发现并修复的问题

| # | 问题（修复前） | 修复 | 验证证据 |
|---|---|---|---|
| 1 | **文本令牌对比度不足**：暗色 `text-quaternary #63636d` 在卡片上约 3.33:1；亮色 `text-quaternary #a1a1a6` 约 2.36:1、`text-tertiary #6e6e73` 在 `bg-subtle` 约 4.42:1；亮色 `success-ink #1c8c3b`、`warning-ink #b35c00`、`accent-blue-ink #0066d6` 在部分表面低于 4.5:1 | 调整令牌：暗色 `text-quaternary → #85858f`；亮色 `text-tertiary → #67676c`、`text-quaternary → #69696e`、`accent-blue-ink → #005fcc`、`success-ink → #14752f`、`warning-ink → #9a4f00` | `token-contrast.spec.ts` 3 项通过：暗/亮 4 级文本与 4 个语义色在 7 种实色表面均 ≥4.5:1；焦点环 ≥3:1；主按钮文字 ≥4.5:1 |
| 2 | **SPA 无页面标题更新与路由播报**：切换页面后 `document.title` 始终是静态“OA 协同办公”，读屏无法得知路由已变化 | `router/index.ts` 增加 `formatDocumentTitle` 与 `afterEach` 按 `to.meta.title` 更新 `document.title`；AppShell 增加 `role="status" aria-live="polite" aria-atomic="true"` 的路由播报区，路由切换播报“已进入{页面}页面” | E2E 断言登录/看板/设计系统标题与播报文本；`AppShell.spec.ts` 新增 1 项 |
| 3 | **通知弹层打开后焦点不进入、Esc/关闭后不归还** | 打开后 `nextTick` 聚焦弹层（`tabindex="-1"`）；Esc/关闭按钮调用 `closeNotificationPanel(true)` 归还焦点到铃铛按钮；路由切换/点击外部不强行抢焦点 | `AppShell.spec.ts` 新增焦点测试；E2E 真实 Enter 打开、焦点进入、Escape 归还 |
| 4 | **移动端抽屉 Tab 可逃逸到背景/浏览器边框** | `mobileNavOpen` 时监听 Tab/Shift+Tab，在 `#app-sidebar` 可聚焦元素首尾循环；Esc 仍归还汉堡按钮 | `AppShell.spec.ts` 新增移动抽屉焦点陷阱测试（正向/反向 Tab + Esc） |
| 5 | **侧栏折叠后导航链接无可访问名称**：文字 `display:none`，只剩 `aria-hidden` 图标，仅靠 `title` 兜底 | 折叠态 RouterLink 增加 `:aria-label="item.label"`（展开态保持自然文本） | `AppShell.spec.ts` 折叠用例断言 2 个链接 `aria-label` |
| 6 | **登录表单错误未与输入框程序关联，失败后焦点停留在按钮/页面** | 两个输入框在错误时设置 `aria-invalid="true"` 与 `aria-describedby="login-error"`；错误节点 `role="alert" id="login-error"`；空表单聚焦首个缺失项，接口失败清空密码后聚焦密码框 | `LoginView.spec.ts` 断言属性与 `document.activeElement`；E2E 空提交后验证属性 + Tab 移动 + `:focus-visible` 可见焦点，错误密码后焦点回密码框 |
| 7 | **命令面板语义/焦点缺口**：`aria-expanded` 恒为 `true`、空结果时 `aria-controls` 指向不存在的 listbox；输入框无可见焦点样式（`outline:none`）；选项按钮是可 Tab 停留点；Ctrl+K 从 body 打开后 Esc 焦点无法回到触发按钮 | 按结果动态设置 `aria-expanded` / `aria-controls`；补充 `aria-autocomplete="list"`；空态 `role="status"`；选项 `tabindex="-1"`；`.command-panel__search:focus-within` 增加底部 2px 焦点环与背景变化；增加 Home/End；关闭时无 opener 则回退聚焦 `.command-trigger` | E2E 断言 combobox/listbox/activedescendant/aria-selected、空态收起、Esc 归还 `.command-trigger`、focus-within box-shadow、Enter 跳转后标题与播报 |
| 8 | **SpringModal 无 DialogTrigger（受控模式）关闭后未显式归还焦点** | `SpringModal.vue` 在打开瞬间记录 `document.activeElement`（排除 body），关闭 `nextTick` 后若仍连接则 `focus({ preventScroll: true })` 归还；保留 Reka 焦点陷阱、标题/描述 `aria-labelledby/aria-describedby` 与滚动锁 | E2E：键盘 Enter 打开后焦点在弹窗内、连续 8 次 Tab 不逃逸、dialog/aria-modal/标题/描述断言、Esc 后焦点回触发按钮；`AppShell`/`Toast` 组件测试保持通过 |
| 9 | **Toast 详情区域无 id/`aria-controls`，实时播报节点未声明原子性** | `detailsId = toast-details-{id}`，toggle 绑定 `aria-controls`，详情绑定同 id；live 区域 `aria-atomic="true"`；队列计数增加 `aria-label="还有 N 条待展示通知"` | `ToastIsland.spec.ts` 断言 `aria-controls` 与 id 一致、`aria-atomic`；E2E 折叠/展开双向验证 |
| 10 | **ApprovalCard 嵌套交互控件**：可点击卡片外层 `role="button"` 且 `tabindex="0"`，内部又包含“批准/驳回/撤回”按钮，违反 ARIA button 不得包含交互后代 | 移除外层 `role/tabindex/keydown`，保留鼠标点击选中便利（忽略来自按钮/链接/表单控件的点击）；无自定义 `actions` 插槽且 `clickable` 时渲染原生 `<MagneticButton :aria-label="选择 {标题}">选择</MagneticButton>`；有自定义操作插槽的审批流卡片继续使用其既有“查看详情/处理”按钮完成键盘操作 | `ApprovalCard.spec.ts` 断言外层无 `role/tabindex`、点击外层与原生“选择”按钮均触发 `select`、点击“撤回”不误触发 `select`、静态卡片无选择按钮 |
| 11 | **reduced motion 缺少真实浏览器证据** | 保留既有 CSS `@media (prefers-reduced-motion: reduce)` + `base.css` 0.01ms 兜底 + `useReducedMotion` / `scroll.ts`：E2E 通过 CDP 模拟 reduce，随后恢复 no-preference | E2E 断言 `data-smooth-scroll=native`、无 `.lenis` 类、`.app-shell__ambient` 与激活标签面板 `animation-name: none`、运行中 >1ms 动画数为 0、`scroll-behavior: auto`、`--duration-fast=0.01ms`；恢复后 `data-smooth-scroll=lenis` |

## 4. 对比度基线（最终令牌）

`token-contrast.spec.ts` 每次测试自动重新计算；下表为各令牌在 `bg-base / bg-elevated / surface-card / surface-content / surface-control / bg-subtle / bg-muted` 七种实色表面上的**最低**对比度。

| 令牌 | 暗色最低对比度 | 亮色最低对比度 | AA 要求 |
|---|---:|---:|---:|
| `text-primary` | 15.74:1 | 13.91:1 | ≥ 4.5:1 |
| `text-secondary` | 8.52:1 | 8.28:1 | ≥ 4.5:1 |
| `text-tertiary` | 5.17:1 | 4.65:1 | ≥ 4.5:1 |
| `text-quaternary` | 4.60:1 | 4.51:1 | ≥ 4.5:1 |
| `accent-blue-ink` | 7.60:1 | 4.95:1 | ≥ 4.5:1 |
| `success-ink` | 9.93:1 | 4.80:1 | ≥ 4.5:1 |
| `warning-ink` | 9.41:1 | 4.97:1 | ≥ 4.5:1 |
| `danger-ink` | 5.95:1 | 4.58:1 | ≥ 4.5:1 |
| `focus-ring`（非文本） | 6.57:1 | 3.01:1 | ≥ 3:1 |
| 主按钮 `text-on-accent` on `accent-blue-deep/deep-2` | 4.56:1 / 5.54:1 | 同左（全局） | ≥ 4.5:1 |

> 半透明玻璃（`GlassSurface`）上的文本按最差底层实色表面估算；本轮测试的是令牌层，不覆盖渐变/图片背景上的所有装饰性文字。

## 5. 键盘操作清单（真实浏览器已验证）

| 场景 | 按键 | 行为 |
|---|---|---|
| 登录页 | Tab | 账号 → 密码 → 登录按钮顺序移动，`:focus-visible` 可见（E2E 已验证账号→密码） |
| 登录页校验 | Enter（按钮） | 空表单聚焦首个缺失项；接口失败清空密码并聚焦密码框 |
| 跳转链接 | Tab 聚焦 + Enter | 焦点进入 `main#main-content`（`tabindex="-1"`） |
| App Shell | Ctrl+K | 打开/关闭命令面板，输入框自动聚焦 |
| 命令面板 | ↑ / ↓ / Home / End | 移动 `aria-activedescendant` 活动项，选项不进入 Tab 序列 |
| 命令面板 | Enter | 执行当前活动命令并导航；Esc 关闭后焦点回 `.command-trigger` |
| 通知弹层 | Enter 打开 / Esc 关闭 | 焦点进入 `#notification-panel`，关闭后归还铃铛按钮 |
| 移动侧栏抽屉 | Tab / Shift+Tab / Esc | 焦点在 `#app-sidebar` 首尾循环；Esc 关闭归还汉堡按钮（组件测试验证） |
| FluidTabs | ← / → | 切换激活标签并同步移动焦点，面板 `role=tabpanel` 可访问（E2E 验证 →） |
| SpringModal | Tab / Shift+Tab / Esc | 焦点陷阱不逃逸；Esc 关闭归还触发按钮（E2E 连续 8 次 Tab 验证） |
| ApprovalCard | Tab / Enter / Space | 原生“选择/批准/驳回/撤回/查看详情”按钮可键盘触发；外层不再伪造 button 角色 |

## 6. 已知限制与后续建议

- **零新增依赖**：未引入 axe-core / Playwright a11y 扫描；当前为“静态检查 + 组件测试 + 真实浏览器关键流程”组合，不等同于全站 WCAG 逐条认证。
- **覆盖范围**：真实浏览器覆盖登录、看板、设计系统（命令面板/Toast/弹窗/Tabs/主题切换）；审批中心、业务表单、考勤/会议/文件等页面的既有键盘/语义只做静态审计，未纳入本轮 E2E smoke，建议 Task10/11 演示前补一次人工走查。
- **读屏人工验证**：未用 NVDA / VoiceOver 做人工朗读测试；ARIA 属性与 live region 通过 DOM/真实焦点断言验证。
- **标题层级**：AppShell 顶栏 `h1` 与部分视图内部 `h1` 并存（复制页面标题），不阻塞读屏但后续可统一为单一 `h1` + 视图 `h2`。
- **玻璃/渐变背景**：令牌对比度门禁针对实色表面；`GlassSurface`、渐变主按钮、图表 canvas 等以最差实色估算，新增渐变文字需单独复核。
- **移动端**：移动抽屉焦点陷阱由 happy-dom 组件测试验证；E2E 使用桌面视口，未做真实触摸/软键盘走查。
- **无 CI 门禁**：对比度测试与 E2E 均为本地命令，尚未接入远程 CI 流水线。