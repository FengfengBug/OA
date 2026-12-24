# 审批中心前端（Task6.1–6.2：待办卡片流/批量列表 + 单条审批抽屉）

> 适用范围：审批中心页面（菜单组件键 `approvals/index`，路由路径由后端动态菜单下发，默认 `/approvals`）。
> 本阶段已实现待办展示、筛选分页、键盘导航、批量同意/驳回与单条审批抽屉（同意/驳回含退回节点、常用语胶囊、意见输入、转办/加签）；流程时间线留待 Task6.3。

## 1. 页面结构

- **Hero 概览区**：`GlassSurface` 玻璃容器，展示标题、口径说明与 4 项统计（待办总数 `total`、当前页条数、本页催办数、本页加签/委派数）。
- **筛选栏**：实色表面卡片（不使用玻璃，避免额外 `backdrop-filter`）。
  - 流程类型下拉：`processDefinitionKey`，变更立即生效并回到第 1 页。
  - 业务标识输入：`businessKey`，模糊匹配，输入防抖 320ms；Enter 立即应用。
  - 当前节点输入：`taskName`，同上。
  - 重置 / 刷新按钮；筛选栏会同步到 URL 查询参数，刷新后保持筛选条件。
- **视图切换**：复用 `FluidTabs`，仅作为「卡片流 / 批量列表」模式开关（隐藏内部空面板避免额外间距）。切换时回到第 1 页、清空选择/展开/活动索引，并按对应页大小重新加载。
- **卡片流**：每页 6 条，复用设计系统 `ApprovalCard`（`blur=false` 控制同屏模糊层数量）与 `ApprovalCardStream`、`ApprovalDetails`、`ApprovalPagination`；卡片操作区在「查看详情」后提供主按钮「办理」，触发单条审批抽屉。
- **批量列表**：每页 10 条，`ApprovalBatchTable` 为实色高对比表格；容器带 `data-lenis-prevent` 与 `max-height:min(64vh,620px)` 内部滚动，sticky 表头，支持整行展开 `ApprovalDetails`；操作列提供「办理」与「查看详情」。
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

在非输入控件聚焦、未打开弹窗与审批抽屉、非加载中且列表有数据时，`window` 级 `keydown` 生效（忽略 Meta/Ctrl/Alt 组合）：

| 按键 | 卡片流 | 批量列表 |
|---|---|---|
| `J` / `K` | 循环移动活动卡片，清空已展开详情 | 循环移动活动行 |
| `Enter` | 展开/收起当前活动卡片详情（焦点在按钮/链接/输入框时不拦截） | 展开/收起当前活动行详情 |
| `X` / `Space` | — | 切换当前活动行的选中状态 |
| `Esc` | 收起已展开详情 | 收起已展开详情 |

批量确认弹窗或审批抽屉打开时禁用上述快捷键。

## 4. 批量审批

- 入口：列表工具栏显示已选数量、全选/清除选择、批量同意、批量驳回、清除选择。
- 点击批量同意/驳回打开 `SpringModal` 确认弹窗：
  - 列出前 6 项所选任务（类型/任务名/流程名/业务标识/到达时间）与其余数量；
  - 可选审批意见（`textarea`，最多 1000 字），同时写入每条审批记录；
  - 驳回弹窗展示 danger 警示：不指定回退节点的驳回会终止流程实例且无法恢复；提示「若需退回中间节点修改，请改用单条审批抽屉中的『退回节点』」。
- 确认后**按所选顺序串行**调用既有单条接口：
  - `POST /api/v1/workflow/tasks/{taskId}/approve`，body `{ "comment": "..." }`（可省略）；
  - `POST /api/v1/workflow/tasks/{taskId}/reject`，不传 `targetNode` 即以驳回终止流程。
  - 每条请求由前端 `createTaskIdempotencyKey(action)` 生成唯一 `Idempotency-Key` 请求头，重试安全由后端幂等机制保证。
- 前端无批量事务接口：逐条捕获失败并收集 `{ taskId, businessKey, taskName, message }`，部分失败不回滚已成功项；完成后关闭弹窗、清空选择、展示结果横幅（全成功/部分失败/全失败，失败明细包含业务标识与原因）并推送对应语义 Toast，随后刷新待办列表。
- 批量操作不会自动跨页/跨筛选保留选择；分页、筛选、切换视图、刷新列表均清空已选项，避免误操作不可见任务。

## 5. 审批抽屉（Task6.2）

### 5.1 入口、壳层与预算

- 入口：卡片流「办理」按钮（`card-handle-button`）与批量列表行「办理」按钮（`row-handle-button`），打开后记录当前活动索引并加载任务摘要（流程简称、任务名、流程名、业务标识、发起人、到达时间、标记、当前节点、流程实例 ID）。
- 壳层：Reka UI `Dialog`（`forceMount`）+ `motion-v` 弹簧滑入；桌面端右侧悬浮玻璃面板（`top/right/bottom: 12px`，宽 `min(480px, calc(100vw - 24px))`），`≤560px` 全屏贴边；面板内滚动区带 `data-lenis-prevent`，打开/关闭成对调用 `lockScroll` / `unlockScroll`，卸载时兜底解锁。
- 可访问性：模式切换为 `role=tablist` + 方向键切换；关闭按钮、`Esc`、点击遮罩均可请求关闭，提交中全部拦截并禁用输入；隐藏态保留 `DialogTitle`/`DialogDescription` 避免 Reka 警告。
- 模糊层预算：抽屉 overlay 与 panel 各 1 个 `backdrop-filter`，叠加审批中心基础层后实测浅色打开 7、暗色打开 8（均 ≤8）。

### 5.2 模式、权限与状态阻塞

| 模式 | 所需权限 | 说明 | 常用语条数 |
|---|---|---|---|
| 同意 | `workflow:task:approve` | 推进流程至下一节点；委派中、加签中等状态展示对应说明 | 4 |
| 驳回 | `workflow:task:reject` | 终止流程或退回指定节点 | 4 |
| 转办 | `workflow:task:transfer` | 将任务永久交由目标用户办理，不推进流程 | 3 |
| 加签 | `workflow:task:add-sign` | 邀请其他用户共同审批，全部同意才推进 | 3 |

- 无权限的模式不渲染；默认选中「同意」，若不可用则选中首个可执行模式。
- 状态阻塞（tab 禁用并展示原因）：
  - `suspended=true`：阻塞全部办理模式；
  - `delegationState === 'PENDING'`：阻塞转办、加签；
  - `addSignTask=true`：阻塞转办（仅有加签待处理时提示“存在待处理加签”）。
- 无任何可执行模式时展示只读提示 `drawer-readonly`（「当前账号没有可用的审批办理权限，仅可查看任务信息」），仅保留关闭按钮，不渲染表单。

### 5.3 四种办理模式与校验

- **同意**：可选审批意见（≤1000 字）；提交 `POST /api/v1/workflow/tasks/{taskId}/approve`。
- **驳回**：
  - 单选框默认「终止流程」，警示区明确提示「驳回后流程实例将终止，且无法恢复；审批记录会保留本次驳回意见」；
  - 选择「退回节点」后填写 `targetNode`：必填、≤128 字符、不能等于当前任务 `taskDefinitionKey`（placeholder `如 deptLeaderApprove`），对应 BPMN 用户任务节点 id；提交 `POST /api/v1/workflow/tasks/{taskId}/reject`，终止流程时不传 `targetNode`，退回节点时写入 body。
- **转办**：输入目标用户 ID（正整数、不能等于当前办理人 `task.assigneeId`）；提示目标须为启用用户、转办不会推进流程；提交 `POST /api/v1/workflow/tasks/{taskId}/transfer`，body `{targetUser, comment?}`。
- **加签**：输入用户 ID 列表，支持空格、英文/中文逗号、分号、顿号分隔，自动去重并保留顺序；实时预览已识别人数、ID chips 与非法片段；校验非空、非法片段、最多 20 人、不能包含当前操作人自己（`currentUserId`）、不能包含当前办理人（`task.assigneeId`）；提交 `POST /api/v1/workflow/tasks/{taskId}/add-sign`，body `{users, comment?}`。
  - 后端 `pendingUserIds` 语义为「尚未同意的全部参与人（含原办理人）」。因此给任务加签 2 人后，任务卡片标签为「加签待 3 人」、成功 Toast 描述为「待共同同意 3 人」（原办理人 + 2 名加签人），标题仍为「已加签 2 人」。

### 5.4 常用语、意见、幂等与反馈

- 常用语胶囊：按当前模式展示 3–4 条（`drawer-phrase-chip`），点击填入意见输入框并标记激活态，再次点击同一句清空；输入框 `maxlength=1000`，实时计数 `X / 1000`，可继续编辑。
- 切换模式或重新打开抽屉会清空意见、驳回节点/转办/加签输入、本地校验错误与幂等签名。
- 校验错误与服务端错误统一展示在 `approval-drawer-error`（`role=alert`）；服务端错误保留抽屉打开并展示 `ApiError.message`，用户修改任意输入后触发 `clear-error`。
- 幂等键：`createTaskIdempotencyKey(action)` 生成 `web-task-${action}-${randomToken()}`（`action` 为 `approve`/`reject`/`transfer`/`add-sign`）；提交中禁止重复提交与关闭；同一 payload 重试沿用同一 `Idempotency-Key`，payload 变化或提交成功后重置。
- 成功反馈：关闭抽屉、清空任务与错误、推送 Toast 并 `await loadTodos()` 刷新列表：
  - 同意：`COMPLETED`/`processEnded` →「审批已通过，流程完成」；`SIGN_PENDING` →「已同意，等待加签参与人」；`DELEGATE_RESOLVED` →「已同意，退回原办理人确认」；其余 →「已同意，流程已推进」；
  - 驳回：带 `targetNode` →「已驳回至节点 {node}」；否则「已驳回，流程已终止」；
  - 转办：「已转办给用户 {assignee}」；
  - 加签：「已加签 {added} 人」，描述展示 `pendingUserIds` 人数。

### 5.5 请求映射

| 抽屉动作 | 接口 | 请求体 | 幂等头 |
|---|---|---|---|
| 同意 | `POST /api/v1/workflow/tasks/{taskId}/approve` | `{ comment? }` | `web-task-approve-...` |
| 驳回（终止） | `POST /api/v1/workflow/tasks/{taskId}/reject` | `{ comment? }` | `web-task-reject-...` |
| 驳回（退回节点） | `POST /api/v1/workflow/tasks/{taskId}/reject` | `{ comment?, targetNode }` | `web-task-reject-...` |
| 转办 | `POST /api/v1/workflow/tasks/{taskId}/transfer` | `{ targetUser, comment? }` | `web-task-transfer-...` |
| 加签 | `POST /api/v1/workflow/tasks/{taskId}/add-sign` | `{ users, comment? }` | `web-task-add-sign-...` |

## 6. 视图模式与响应式

- 视图模式持久化到 `localStorage['oa.approvals.view-mode']`（`cards` 默认 / `list`），刷新后保持；读取到非法值时回退 `cards`。
- 桌面端卡片流为双列网格；≤390px 移动端自动折叠为单列，页面无横向溢出。
- 移动端批量列表不引起页面横向滚动，表格在内部容器横向滚动（带 `data-lenis-prevent`，Lenis 不劫持）。
- `≤560px` 审批抽屉切换为全屏贴边面板，实测 390px 下宽 390、无页面横向溢出。
- 同屏 `backdrop-filter` 预算：卡片流基础层 5；打开抽屉浅色 7、暗色 8；批量弹窗/Toast 仍沿用既有预算，峰值 ≤8。
- `prefers-reduced-motion: reduce` 下全局令牌降级（过渡时长降至 0.01ms），抽屉弹簧动画同时切换为即时切换（`duration: 0`）。

## 7. 代码索引

| 文件 | 说明 |
|---|---|
| `frontend/src/views/ApprovalCenterView.vue` | 审批中心主页面：筛选、分页、模式切换、键盘、批量审批、单条审批抽屉接入与结果 Toast |
| `frontend/src/components/approvals/ApprovalDrawer.vue` | 单条审批抽屉：四模式切换、常用语胶囊、意见与目标字段校验、权限/状态阻塞、提交中锁定 |
| `frontend/src/components/approvals/approval-actions.ts` | 抽屉动作元数据、常用语、用户 ID/加签列表解析、长度与数量上限常量 |
| `frontend/src/components/approvals/ApprovalCardStream.vue` | 卡片流容器与活动索引聚焦滚动；新增 `handle` 事件与「办理」按钮 |
| `frontend/src/components/approvals/ApprovalBatchTable.vue` | 批量列表表格；新增「办理」按钮与 `handle` 事件 |
| `frontend/src/components/approvals/ApprovalDetails.vue` | 任务/流程元数据详情与复制任务 ID |
| `frontend/src/components/approvals/ApprovalPagination.vue` | 分页条 |
| `frontend/src/components/approvals/approval-presenter.ts` | `TodoTaskItem` → 卡片/表格展示模型转换 |
| `frontend/src/api/workflow.ts` | 待办查询与审批命令 API 封装（approve/reject/targetNode/transfer/add-sign + 幂等键） |
| `frontend/src/router/menuRegistry.ts` | `approvals/index` 路由组件映射 |
| `frontend/src/design-system/ApprovalCard.vue` | 基础审批卡（可选 `blur` prop，默认 `true`） |

## 8. 测试与验证口径

- 单元测试（Vitest 5.1.2 + Vue Test Utils 2.6.0 + happy-dom 21.0.4）：全量 7 个测试文件 **48/48 PASS**。
  - 新增 `approval-actions.spec.ts` 3 项（动作元数据/常用语、正整数解析、加签解析去重与非法片段）；
  - 新增 `ApprovalDrawer.spec.ts` 6 项（同意常用语/提交/切换重置、驳回终止与退回节点校验、转办校验与提交、加签预览/约束/去重、权限过滤与阻塞/只读、提交中阻断/错误展示/clear-error）；
  - 更新 `ApprovalCenterView.spec.ts` 至 12 项（新增卡片「办理」打开抽屉、同意 409 保留与同 payload 重试复用幂等键、reject targetNode/transfer/add-sign 参数映射与 Toast）；
  - 更新 `approval-presenter.spec.ts` 幂等键前缀断言（`web-task-${action}-`）。
- 类型检查与构建：`vue-tsc -b` 通过；`vite build` 通过（`ApprovalCenterView` 分包 JS 58.88 kB / gzip 18.33 kB）。
- 真实环境 E2E（真实后端 + MySQL/Redis + Vite + Edge headless CDP，临时数据验证后已清理）：**41/41 PASS**。覆盖 5 条真实请假待办下的同意（流程完成/业务单 APPROVED）、驳回终止（业务单 REJECTED）、转办（16002→16005，目标用户待办出现）、只读用户 16005 抽屉只读态、加签 2 人（输入重复自动去重、预览 2 人、后端 `pendingUserIds` 3 人、卡片标签「加签待 3 人」）、4 天请假同意后进入总经理节点并从总经理退回 `deptApprove`（必填/当前节点校验、任务重新生成、业务单保持 RUNNING）、浅色/暗色抽屉、390px 抽屉全屏无横向溢出、模糊层预算 7/8、reduced-motion 令牌降级、全程无控制台错误。

## 9. 后续任务边界

- Task6.3：流程时间线与 SVG 玻璃胶囊节点图；
- Task6.4：发起申请动态表单页；
- Task6.5：WebSocket/SSE 通知与 Dynamic Island 实时提醒。