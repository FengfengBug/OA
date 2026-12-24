# 审批中心前端（Task6.1–6.3：待办卡片流/批量列表 + 单条审批抽屉 + 流程轨迹）

> 适用范围：审批中心页面（菜单组件键 `approvals/index`，路由路径由后端动态菜单下发，默认 `/approvals`）。
> 本阶段已实现待办展示、筛选分页、键盘导航、批量同意/驳回、单条审批抽屉（同意/驳回含退回节点、常用语胶囊、意见输入、转办/加签）与流程轨迹（SVG 玻璃胶囊节点图 + 审批流转时间线）。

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
- **流程轨迹**：单条审批抽屉正文顶部嵌入 `ApprovalFlowPanel`（无论当前是否可办理均展示），提供「节点图 / 时间线」双视图、折叠展开与独立重试。
- **权限与状态**：缺少 `workflow:task:todo` 时展示 403 权限提示；无 `workflow:task:approve` / `workflow:task:reject` 时隐藏/禁用批量按钮，表格复选框整体禁用并显示只读说明；缺少 `workflow:instance:diagram` 时流程轨迹仅展示授权提示且不发请求。加载骨架、空状态（含重置筛选）、错误重试齐全。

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

批量确认弹窗或审批抽屉打开时禁用上述快捷键；流程轨迹面板内「节点图 / 时间线」Tab 额外支持 `ArrowLeft` / `ArrowRight` 切换并移动焦点（不冒泡到列表快捷键）。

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

## 5. 审批抽屉（Task6.2，Task6.3 扩展流程轨迹）

### 5.1 入口、壳层与预算

- 入口：卡片流「办理」按钮（`card-handle-button`）与批量列表行「办理」按钮（`row-handle-button`），打开后记录当前活动索引并加载任务摘要（流程简称、任务名、流程名、业务标识、发起人、到达时间、标记、当前节点、流程实例 ID）。
- 壳层：Reka UI `Dialog`（`forceMount`）+ `motion-v` 弹簧滑入；桌面端右侧悬浮玻璃面板（`top/right/bottom: 12px`，宽 `min(560px, calc(100vw - 24px))`），`≤560px` 全屏贴边；面板内滚动区带 `data-lenis-prevent`，打开/关闭成对调用 `lockScroll` / `unlockScroll`，卸载时兜底解锁。
- 流程轨迹面板挂载在抽屉正文滚动区顶部（可办理态与只读态均展示），随抽屉正文整体滚动，不为面板新增独立滚动劫持。
- 可访问性：模式切换为 `role=tablist` + 方向键切换；关闭按钮、`Esc`、点击遮罩均可请求关闭，提交中全部拦截并禁用输入；隐藏态保留 `DialogTitle`/`DialogDescription` 避免 Reka 警告。
- 模糊层预算：抽屉 overlay 与 panel 各 1 个 `backdrop-filter`；Task6.3 节点图玻璃质感由 SVG 渐变/rim/高光实现，未新增 CSS `backdrop-filter`，实测当前同屏可见模糊元素 5 个（390px 下 4 个），维持 ≤8 预算。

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
- 无任何可执行模式时展示只读提示 `drawer-readonly`（「当前账号没有可用的审批办理权限，仅可查看任务信息」），仅保留关闭按钮，不渲染表单；流程轨迹面板仍按 `workflow:instance:diagram` 权限独立展示。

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

### 5.6 流程轨迹面板（Task6.3）

#### 权限与数据加载

- `ApprovalDrawer` 新增 `canViewFlow` prop（默认 `false`，保持最小权限与既有测试兼容）；`ApprovalCenterView` 用 `auth.hasPermission('workflow:instance:diagram')` 计算并传入，权限常量 `WORKFLOW_DIAGRAM_PERMISSION = 'workflow:instance:diagram'`。
- 无权限时不发任何请求，面板内展示 `flow-no-permission` 提示：「当前账号暂无流程轨迹查看权限（workflow:instance:diagram），请联系管理员授权。」且不渲染 Tab 与图/时间线。
- 有权限时并行请求 `GET /api/v1/workflow/instances/{processInstanceId}/diagram` 与 `/transitions`，两个资源各自维护 loading 骨架、错误提示与重试按钮；403 展示权限文案，404 优先展示后端 `message`，否则展示「流程实例或流程定义模型不存在」。
- 打开抽屉、切换流程实例、权限变化、关闭与卸载时通过 `AbortController` 中止在途请求并清空旧状态，避免跨实例串数据与竞态。
- 面板头部：`flow-status` 流程状态 pill（进行中 / 已完成 / 已撤回 / 已驳回）、`flow-meta` 拼接文案「流程名 · 已到达 X/Y 个节点 · v版本号」（末尾无多余空格）；折叠按钮仅控制面板正文显隐，不重复请求接口。
- Tab 为 `role=tablist` 的「节点图（N）/ 时间线（N）」，支持点击与 `ArrowLeft` / `ArrowRight` 切换并同步焦点；按钮均为 `type="button"`。

#### SVG 玻璃胶囊节点图（`WorkflowNodeGraph.vue`）

- 纯 SVG 自绘，不暴露 BPMN 工程图；胶囊节点固定宽 156、高 58，采用 SVG 线性渐变高光、rim 描边与 `color-mix()` 状态色，模拟玻璃质感而不新增 CSS `backdrop-filter`。
- 状态映射：`NOT_STARTED` 未开始 / 中性、`ACTIVE` 进行中 / 强调蓝、`COMPLETED` 已完成 / 绿色、`TERMINATED` 已终止 / 红色，未知状态降级为中性。
- 活动节点带脉冲环（`prefers-reduced-motion: reduce` 下禁用动画，仅保留静态描边）；SVG 内自绘事件（播放/结束）、网关（菱形/分支）、人员、任务等图标，节点含 `<title>` 提示（节点类型、状态、办理人、耗时、访问次数、离开原因）与 `aria-label`。
- 连线：Bezier 曲线；已流转 `TAKEN` 为实线强调色 + 实心箭头，未流转 `NOT_TAKEN` 为虚线弱化 + 空心箭头；`marker` 与渐变 id 基于 Vue `useId()` 保证页面多实例唯一；条件分支显示表达式（`conditionExpression` 原文，如 `days > 3`），默认分支显示「默认分支」，普通连线不额外标注。
- 布局：`layoutWorkflowGraph` 使用 Kahn 拓扑分层，同层节点按垂直方向居中排布；遇到环或回边时按剩余节点顺序兜底分层，确保不丢节点、不无限循环；节点顺序遵循后端模型顺序；空节点列表展示「暂无可展示的节点」空状态且不渲染 SVG。
- 横向滚动容器 `flow-graph__scroller` 带 `data-lenis-prevent`，不劫持抽屉正文滚动；容器窄于图宽时在首屏/图数据变化后自动把当前 `ACTIVE` 节点滚入可视区（已完整可见则不移动视口），并提示「左右滑动查看完整流程」。
- 图例展示 4 种节点状态；底部 `flow-graph-summary` 展示已到达/总节点进度与当前节点摘要（含办理人/活动任务数），已结束流程展示流程已结束与总耗时 `formatFlowDuration`。

#### 审批流转时间线（`WorkflowTimeline.vue`）

- 按后端升序记录（`occurredAt` 升序、记录 ID 升序）渲染，不重排；无记录展示空状态。
- 每条 `flow-timeline-item` 展示序号、动作图标与语义色调、动作标题（`START` 发起流程 / `APPROVE` 同意 / `REJECT` 驳回 / `WITHDRAW` 撤回 / `TRANSFER` 转办 / `ADD_SIGN` 加签 / `DELEGATE` 委派 / `URGE` 催办 / `CC` 抄送，未知动作降级为中性图标）、结果状态标签、发生时间、节点名（缺失用「节点 #nodeId」兜底）、操作人（`操作人 <operatorId>`）、`targetUserId` 的「目标用户」标签、驳回目标「退回至 <targetNodeName 或 targetNode>」、评论块与空评论文案兜底。
- 时间线动作色与节点图状态色共用语义令牌，暗色/浅色主题均通过 `color-mix()` 计算，不写死颜色值。

## 6. 视图模式与响应式

- 视图模式持久化到 `localStorage['oa.approvals.view-mode']`（`cards` 默认 / `list`），刷新后保持；读取到非法值时回退 `cards`。
- 桌面端卡片流为双列网格；≤390px 移动端自动折叠为单列，页面无横向溢出。
- 移动端批量列表不引起页面横向滚动，表格在内部容器横向滚动（带 `data-lenis-prevent`，Lenis 不劫持）。
- `≤560px` 审批抽屉切换为全屏贴边面板，实测 390px 下宽 390、无页面横向溢出；流程节点图在 330px 可视宽度内横向滚动（SVG 宽 1044），首屏自动定位当前活动节点。
- 同屏 `backdrop-filter` 预算：Task6.3 未新增 CSS 模糊层，实测当前抽屉打开时可见模糊元素 5（390px 下 4），峰值 ≤8。
- `prefers-reduced-motion: reduce` 下全局令牌降级（过渡时长降至 0.01ms），抽屉弹簧动画同时切换为即时切换（`duration: 0`），节点图活动脉冲环动画关闭。

## 7. 代码索引

| 文件 | 说明 |
|---|---|
| `frontend/src/views/ApprovalCenterView.vue` | 审批中心主页面：筛选、分页、模式切换、键盘、批量审批、单条审批抽屉接入与结果 Toast、`canViewFlow` 权限计算 |
| `frontend/src/components/approvals/ApprovalDrawer.vue` | 单条审批抽屉：四模式切换、常用语胶囊、意见与目标字段校验、权限/状态阻塞、提交中锁定；正文顶部挂载流程轨迹面板；桌面宽 560px |
| `frontend/src/components/approvals/ApprovalFlowPanel.vue` | 流程轨迹面板：权限门控、并行加载 diagram/transitions、独立骨架/错误重试、节点图/时间线 Tab、折叠、取消请求 |
| `frontend/src/components/approvals/WorkflowNodeGraph.vue` | 纯 SVG 玻璃胶囊节点图：胶囊节点、渐变高光/描边、脉冲环降级、自绘图标、Bézier 连线与条件/默认标签、横向滚动与活动节点自动定位、图例与摘要 |
| `frontend/src/components/approvals/WorkflowTimeline.vue` | 审批流转时间线：动作图标/色调、结果标签、操作人/退回节点/目标用户标签、评论块、空状态 |
| `frontend/src/components/approvals/approval-flow.ts` | 流程轨迹映射与纯函数：状态/动作/结果降级、耗时格式化、节点副标题/图标、连线标签、Kahn 拓扑布局 `layoutWorkflowGraph`、已到达节点统计、操作人/目标标签 |
| `frontend/src/components/approvals/approval-actions.ts` | 抽屉动作元数据、常用语、用户 ID/加签列表解析、长度与数量上限常量 |
| `frontend/src/components/approvals/ApprovalCardStream.vue` | 卡片流容器与活动索引聚焦滚动；「办理」按钮 |
| `frontend/src/components/approvals/ApprovalBatchTable.vue` | 批量列表表格；「办理」按钮 |
| `frontend/src/components/approvals/ApprovalDetails.vue` | 任务/流程元数据详情与复制任务 ID |
| `frontend/src/components/approvals/ApprovalPagination.vue` | 分页条 |
| `frontend/src/components/approvals/approval-presenter.ts` | `TodoTaskItem` → 卡片/表格展示模型转换 |
| `frontend/src/api/workflow.ts` | 待办/审批命令 API 封装 + 流程轨迹只读 API（`getWorkflowDiagramApi`、`getWorkflowTransitionsApi`，透传 `AbortSignal`）与完整类型 |
| `frontend/src/router/menuRegistry.ts` | `approvals/index` 路由组件映射 |
| `frontend/src/design-system/ApprovalCard.vue` | 基础审批卡（可选 `blur` prop，默认 `true`） |

## 8. 测试与验证口径

- 单元测试（Vitest 5.1.2 + Vue Test Utils 2.6.0 + happy-dom 21.0.4）：全量 11 个测试文件 **72/72 PASS**。
  - 新增 `approval-flow.spec.ts` 7 项（状态/动作/结果映射与未知降级、耗时格式化、标签截断、Kahn 分层布局与环/回边兜底、节点/时间线标签）；
  - 新增 `WorkflowNodeGraph.spec.ts` 4 项（节点/状态/图标/连线/条件与默认标签/摘要/图例、已结束流程与多活动节点、空节点降级、窄视口活动节点自动滚动）；
  - 新增 `WorkflowTimeline.spec.ts` 3 项（动作顺序与图标/色调、退回节点与目标用户/评论、空状态与未知动作降级）；
  - 新增 `ApprovalFlowPanel.spec.ts` 7 项（权限门控不发请求、并行加载与 skeleton、Tab 点击与方向键、折叠不重发请求、错误重试、403/404 文案、切换实例/关闭 abort 与清空）；
  - 更新 `ApprovalDrawer.spec.ts` 至 7 项（新增 `canViewFlow` 与流程面板插入、折叠按钮不触发提交）；
  - 更新 `ApprovalCenterView.spec.ts` 至 14 项（默认无权限不请求、有权限加载节点图/时间线并切换）。
- 类型检查与构建：`vue-tsc -b` 通过；`vite build` 通过（`ApprovalCenterView` 分包 JS 85.37 kB / gzip 26.32 kB，CSS 56.96 kB / gzip 7.79 kB）。
- 真实环境 E2E（真实后端 `oa-boot-0.1.0-SNAPSHOT.jar` + MySQL 8.4.13 + Redis 7.4.12 + Vite + Edge headless CDP，临时 16000 段 RBAC 与业务/Flowable 数据验证后全部清理）：**9/9 场景组 PASS（全部断言通过）**。覆盖：
  - 部门负责人浅色抽屉：5 节点/5 连线真实 `leaveFlow`，`start=COMPLETED`、`deptApprove=ACTIVE`、其余 `NOT_STARTED`，仅 `flowStartToDept=TAKEN`，条件分支标签 `days > 3` 与「默认分支」，meta「请假审批流程 · 已到达 2/5 个节点 · v1」，抽屉宽 560，图宽 1044 / 视口 490 且带 `data-lenis-prevent`，仅 2 个轨迹请求；
  - 折叠/展开不重复请求；`ArrowRight` 切换时间线并聚焦、`ArrowLeft` 返回节点图；初始时间线 1 条 `START`（提交请假申请 / 操作人 16001）；
  - 抽屉内同意后待办移除，后端校验网关与 `gmApprove=ACTIVE`、`flowNeedGm=TAKEN`；总经理暗色抽屉：`start/deptApprove/daysGateway=COMPLETED`、`gmApprove=ACTIVE`、`end=NOT_STARTED`，已流转实线 3 条，首屏自动滚动至活动节点（`scrollLeft>0` 且活动节点完整可见），时间线 2 条（`START`、`APPROVE` 含评论「同意，交接已确认」与操作人 16002）；
  - 总经理 UI 退回 `deptApprove` 后部门重开：`deptApprove=ACTIVE`、`gmApprove=TERMINATED`，时间线 3 条（`START → APPROVE → REJECT`），第 3 条含「退回至 部门负责人审批」与评论「请部门负责人补充交接说明」；
  - 只读账号（无 `workflow:instance:diagram`）：展示权限提示，不渲染 Tab/图，轨迹请求数 0；
  - 390px 移动端：抽屉全屏宽 390 无页面横向溢出，节点图视口 330 / 图宽 1044 可横向滚动（`scrollLeft` 147→714），当前活动节点自动滚入视口；`prefers-reduced-motion: reduce` 下脉冲环 `animation-name: none`；可见模糊元素 5（移动端 4，≤8）；全程 0 运行时异常、0 `console.error`。

## 9. 后续任务边界

- Task6.4：发起申请动态表单页；
- Task6.5：WebSocket/SSE 通知与 Dynamic Island 实时提醒。