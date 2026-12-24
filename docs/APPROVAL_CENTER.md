# 审批中心前端（Task6.1：待办卡片流 + 批量列表）

> 适用范围：审批中心页面（菜单组件键 `approvals/index`，路由路径由后端动态菜单下发，默认 `/approvals`）。
> 本阶段仅实现待办展示、筛选分页、键盘导航与批量同意/驳回；单条审批抽屉与流程时间线留待 Task6.2/Task6.3。

## 1. 页面结构

- **Hero 概览区**：`GlassSurface` 玻璃容器，展示标题、口径说明与 4 项统计（待办总数 `total`、当前页条数、本页催办数、本页加签/委派数）。
- **筛选栏**：实色表面卡片（不使用玻璃，避免额外 `backdrop-filter`）。
  - 流程类型下拉：`processDefinitionKey`，变更立即生效并回到第 1 页。
  - 业务标识输入：`businessKey`，模糊匹配，输入防抖 320ms；Enter 立即应用。
  - 当前节点输入：`taskName`，同上。
  - 重置 / 刷新按钮；筛选栏会同步到 URL 查询参数，刷新后保持筛选条件。
- **视图切换**：复用 `FluidTabs`，仅作为「卡片流 / 批量列表」模式开关（隐藏内部空面板避免额外间距）。切换时回到第 1 页、清空选择/展开/活动索引，并按对应页大小重新加载。
- **卡片流**：每页 6 条，复用设计系统 `ApprovalCard`（`blur=false` 控制同屏模糊层数量）与 `ApprovalCardStream`、`ApprovalDetails`、`ApprovalPagination`。
- **批量列表**：每页 10 条，`ApprovalBatchTable` 为实色高对比表格；容器带 `data-lenis-prevent` 与 `max-height:min(64vh,620px)` 内部滚动，sticky 表头，支持整行展开 `ApprovalDetails`。
- **权限与状态**：缺少 `workflow:task:todo` 时展示 403 权限提示；无 `workflow:task:approve` / `workflow:task:reject` 时隐藏/禁用批量按钮，表格复选框整体禁用并显示只读说明。加载骨架、空状态（含重置筛选）、错误重试齐全。

## 2. 筛选、分页与竞态处理

- 查询接口：`GET /api/v1/workflow/tasks/todo`，参数 `page`、`size`、`processDefinitionKey`、`businessKey`、`taskName`。
- 排序与口径沿用后端（任务创建时间倒序、任务 ID 倒序；见 `docs/API.md` §4.16.1）。
- 业务标识/当前节点输入防抖 320ms；流程类型切换会清除待执行的防抖计时器并立即携带最新关键词请求。
- 所有列表请求使用 `AbortController` + 递增请求序号，避免慢响应覆盖新筛选结果；组件卸载时中止未完成请求。
- 筛选变化回到第 1 页，清空选择、展开项与旧批量报告。
- 若刷新/审批后当前页为空且 `page > 1`，自动回退一页重载。
- 分页条显示 `第 X–Y 条 · 共 N 条` 与 `当前页 / 总页数`。

## 3. 键盘交互

在非输入控件聚焦、未打开弹窗、非加载中且列表有数据时，`window` 级 `keydown` 生效（忽略 Meta/Ctrl/Alt 组合）：

| 按键 | 卡片流 | 批量列表 |
|---|---|---|
| `J` / `K` | 循环移动活动卡片，清空已展开详情 | 循环移动活动行 |
| `Enter` | 展开/收起当前活动卡片详情（焦点在按钮/链接/输入框时不拦截） | 展开/收起当前活动行详情 |
| `X` / `Space` | — | 切换当前活动行的选中状态 |
| `Esc` | 收起已展开详情 | 收起已展开详情 |

批量确认弹窗打开时禁用上述快捷键。

## 4. 批量审批

- 入口：列表工具栏显示已选数量、全选/清除选择、批量同意、批量驳回、清除选择。
- 点击批量同意/驳回打开 `SpringModal` 确认弹窗：
  - 列出前 6 项所选任务（类型/任务名/流程名/业务标识/到达时间）与其余数量；
  - 可选审批意见（`textarea`，最多 1000 字），同时写入每条审批记录；
  - 驳回弹窗展示 danger 警示：不指定回退节点的驳回会终止流程实例且无法恢复。
- 确认后**按所选顺序串行**调用既有单条接口：
  - `POST /api/v1/workflow/tasks/{taskId}/approve`，body `{ "comment": "..." }`（可省略）；
  - `POST /api/v1/workflow/tasks/{taskId}/reject`，不传 `targetNode` 即以驳回终止流程。
  - 每条请求由前端 `createTaskIdempotencyKey(action)` 生成唯一 `Idempotency-Key` 请求头，重试安全由后端幂等机制保证。
- 前端无批量事务接口：逐条捕获失败并收集 `{ taskId, businessKey, taskName, message }`，部分失败不回滚已成功项；完成后关闭弹窗、清空选择、展示结果横幅（全成功/部分失败/全失败，失败明细包含业务标识与原因）并推送对应语义 Toast，随后刷新待办列表。
- 批量操作不会自动跨页/跨筛选保留选择；分页、筛选、切换视图、刷新列表均清空已选项，避免误操作不可见任务。

## 5. 视图模式与响应式

- 视图模式持久化到 `localStorage['oa.approvals.view-mode']`（`cards` 默认 / `list`），刷新后保持；读取到非法值时回退 `cards`。
- 桌面端卡片流为双列网格；≤390px 移动端自动折叠为单列，页面无横向溢出。
- 移动端批量列表不引起页面横向滚动，表格在内部容器横向滚动（带 `data-lenis-prevent`，Lenis 不劫持）。
- 同屏 `backdrop-filter` 预算：卡片流通过 `ApprovalCard :blur="false"` 关闭卡片模糊，实测桌面/暗色/弹窗打开时可见模糊层均为 5（≤8）。
- `prefers-reduced-motion: reduce` 下沿用全局令牌降级（过渡时长降至 0.01ms）。

## 6. 代码索引

| 文件 | 说明 |
|---|---|
| `frontend/src/views/ApprovalCenterView.vue` | 审批中心主页面：筛选、分页、模式切换、键盘、批量审批与状态管理 |
| `frontend/src/components/approvals/ApprovalCardStream.vue` | 卡片流容器与活动索引聚焦滚动 |
| `frontend/src/components/approvals/ApprovalBatchTable.vue` | 批量列表表格（选择、展开详情、`selectable` 只读控制） |
| `frontend/src/components/approvals/ApprovalDetails.vue` | 任务/流程元数据详情与复制任务 ID |
| `frontend/src/components/approvals/ApprovalPagination.vue` | 分页条 |
| `frontend/src/components/approvals/approval-presenter.ts` | `TodoTaskItem` → 卡片/表格展示模型转换 |
| `frontend/src/api/workflow.ts` | 待办查询与审批命令 API 封装 |
| `frontend/src/router/menuRegistry.ts` | `approvals/index` 路由组件映射 |
| `frontend/src/design-system/ApprovalCard.vue` | 基础审批卡（新增可选 `blur` prop，默认 `true`） |

## 7. 测试与验证口径

- 单元测试（Vitest 5.1.2 + Vue Test Utils 2.6.0 + happy-dom 21.0.4）：`frontend/src/components/approvals/__tests__/` 下 3 个新测试文件共 23 项（presenter 8、ApprovalBatchTable 5、ApprovalCenterView 10），覆盖展示转换、表格选择/展开、防抖/分页/键盘/批量同意/部分失败/批量驳回/只读权限/串行调用。
- 全量前端单测：5 个测试文件 **37/37 PASS**；`pnpm type-check` 与 `pnpm build` 通过。
- 真实环境 E2E（后端 + Vite + Edge headless CDP，临时测试数据验证后已清理）：48/48 项通过，覆盖双主题、卡片/列表切换与持久化、筛选防抖与 URL 参数、分页、键盘、批量同意/部分失败/批量驳回警示、403 只读、390px 移动端、模糊层预算、reduced-motion、无控制台错误。

## 8. 后续任务边界

- Task6.2：单条审批抽屉（同意/驳回、常用语胶囊、意见输入、转办/加签）；
- Task6.3：流程时间线与 SVG 玻璃胶囊节点图；
- Task6.4：发起申请动态表单页；
- Task6.5：WebSocket/SSE 通知与 Dynamic Island 实时提醒。