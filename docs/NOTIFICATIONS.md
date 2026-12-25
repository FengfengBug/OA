# OA 实时通知（SSE + Dynamic Island）设计与使用说明（Task6.5）

> 适用版本：Task6.5（2026-12-24），OpenAPI `v0.14.0`；Task7.1 复用本通道新增公告发布通知 `ANNOUNCEMENT_PUBLISHED`（OpenAPI `v0.15.0`，详见 `docs/ANNOUNCEMENTS.md` 与 `docs/API.md` §4.26）。
> 相关文档：`docs/API.md` §4.25/§4.26、`docs/PROGRESS.md` Task6.5/Task7.1 执行记录、`docs/FLOWABLE.md`、`docs/ANNOUNCEMENTS.md`。

## 1. 目标与边界

Task6.5 为审批流程增加**会话级实时通知**：审批待办、驳回重办、转办、加签、委派、催办、抄送与流程终态等事件在工作流事务提交后推送到接收人的浏览器，通过 Dynamic Island 轻提示与顶栏通知面板即时提醒，并支持断线自动重连与短时消息回放。

边界：

- 当前为**单实例 JVM 内存通知中心**，不落库、不持久化；多实例部署可把 `RealtimeNotificationHub` 的发布/订阅替换为 Redis Pub/Sub，调用方接口保持不变。
- 本任务是**实时通道**：工作流通知不落库，只负责当次页面会话内展示与 2 分钟内存回放；Task7.1 已用 `cms_notice`/`cms_notice_read` 持久化公告正文与已读回执并复用本通道推送 `ANNOUNCEMENT_PUBLISHED`，但**持久化站内消息中心 `msg_message`、全量消息已读落库、邮件/短信等渠道不在 Task7.1 范围，留后续任务**。
- 通知仅对**当前登录用户本人**可见：订阅接口按 JWT `sub` 确定频道，不接收客户端传入的用户 ID。

## 2. 后端架构

```
WorkflowService（命令事务）
  └─ 事务提交后 afterCommit 发布 WorkflowNotificationEvent
       └─ WorkflowNotificationListener（@EventListener）
            └─ RealtimeNotificationHub.publish(userId, NotificationDraft)
                 ├─ 每用户有界回放缓冲（默认 50 条 / 2 分钟）
                 └─ 向该用户在线 SseEmitter 推送 notification 事件
```

### 2.1 领域事件与监听

- `WorkflowNotificationType`（oa-workflow）：11 种通知类型枚举。
- `WorkflowNotificationEvent`（oa-workflow）：携带通知类型、接收人、流程实例/定义 key、业务单号、任务 ID/名称、操作人显示名、流程名、业务单号、催办次数/评论摘要、发生时间等。
- `WorkflowService` 在命令事务提交后（`afterCommit`）发布事件；若事件发布或监听异常仅记录日志，不影响已经提交的审批事务。幂等重放、noop 命令不重复发送通知。
- `WorkflowNotificationListener`（oa-boot）将事件翻译成中文标题/描述/语气/动作文案，并调用通知中心按接收人逐一发布。
- 接收人规则：
  - 新任务、退回重办、转办、加签、委派、委派退回：发送给对应任务办理人/参与人/原办理人。
  - 催办：发送给当前办理人及待同意的加签参与人（去重，并排除操作人自己）。
  - 抄送：仅发送给本次新增的抄送接收人。
  - 流程通过/驳回/撤回：发送给流程发起人（排除操作人自己）。

### 2.2 通知类型映射

| 类型 | 标题 | 语气 | 说明 |
|---|---|---|---|
| `TASK_CREATED` | `新待办 · <流程名>` | `info` | 启动流程或审批推进产生新任务 |
| `TASK_RETURNED` | `驳回重办 · <流程名>` | `warning` | 驳回到指定节点产生新任务 |
| `TASK_TRANSFERRED` | `任务转办 · <流程名>` | `info` | 转办给目标用户 |
| `TASK_ADDED_SIGN` | `加签待办 · <流程名>` | `info` | 被加签参与人收到待办 |
| `TASK_DELEGATED` | `任务委派 · <流程名>` | `info` | 被委派人收到待办 |
| `TASK_DELEGATION_RETURNED` | `委派已处理 · <流程名>` | `warning` | 被委派人处理完退回原办理人 |
| `TASK_URGED` | `催办提醒 · <流程名>` | `warning` | 当前办理人收到催办 |
| `PROCESS_CC` | `流程抄送 · <流程名>` | `info` | 抄送接收人收到通知 |
| `PROCESS_COMPLETED` | `审批通过 · <流程名>` | `success` | 流程全部审批通过 |
| `PROCESS_REJECTED` | `申请被驳回 · <流程名>` | `warning` | 驳回终止流程 |
| `PROCESS_WITHDRAWN` | `申请已撤回 · <流程名>` | `info` | 发起人撤回流程 |

`actionUrl` 统一指向审批中心 `/approvals`；`actionLabel` 为「前往审批中心」或「查看审批中心」。流程名按流程定义 key 映射（如 `leaveFlow → 请假申请`、`expenseFlow → 报销申请`、`purchaseFlow → 采购申请`、`sealFlow → 用印申请`），未知 key 回退为流程定义 key 本身。

### 2.3 通知中心（`RealtimeNotificationHub`）

- 连接：`GET /api/v1/notifications/stream` 经 Spring Security Bearer 鉴权，控制器从 JWT `sub` 解析用户 ID 并创建 `SseEmitter`；`SecurityConfig` 放行 `DispatcherType.ASYNC`。
- 响应头：`Content-Type: text/event-stream`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`。
- 事件：
  - `connected`：`{connectionId,userId,heartbeatIntervalSeconds,serverTime,replayBufferSize}`；
  - `notification`：带事件 id `ntf-<全局递增序号>`，data 为通知 JSON；
  - `heartbeat`：`{time}`，默认 20 秒一次。
- 回放：每用户保留最近 50 条、2 分钟内通知；重连带 `Last-Event-ID: ntf-<seq>` 时补发序号更大且未过期的通知；缓冲写入不依赖是否有在线连接。
- 连接上限：单用户最多 5 条并发 SSE，超出时淘汰最旧连接；创建/超时/完成/错误回调均做清理；心跳发送失败清理死连接。
- 配置项（`oa.notification`）：

| 配置 | 默认值 | 说明 |
|---|---|---|
| `sse-timeout` | `30m` | 单条 SSE 连接最长存活时间 |
| `heartbeat-interval` | `20s` | 心跳发送周期 |
| `replay-ttl` | `2m` | 回放缓冲有效期 |
| `max-connections-per-user` | `5` | 单用户最大并发连接数 |
| `replay-buffer-size` | `50` | 单用户回放缓冲条数 |

## 3. 前端实现

### 3.1 SSE 客户端（`frontend/src/api/notificationStream.ts`）

浏览器原生 `EventSource` 不能带 `Authorization` 头，因此使用 `fetch + ReadableStream`：

- 请求头：`Accept: text/event-stream`、`Authorization: Bearer <accessToken>`、`Cache-Control: no-cache`，若有上次事件 ID 则带 `Last-Event-ID`。
- 解析：`SseEventParser`（`frontend/src/api/notifications.ts`）按空行切块，兼容 CRLF/LF/CR、多行 `data` 与分块边界。
- 401 处理：收到 401 时调用 `refreshAccessToken()` 刷新一次令牌并重连；刷新失败进入 `closed` 并提示重新登录。403 提示无权订阅。其他错误/断流进入 `reconnecting`。
- 心跳看门狗：收到任意流数据/事件重置计时器，超时阈值默认 `heartbeatIntervalSeconds × 2.5`；超时中止当前流并重连，错误提示「实时通知心跳超时，正在重连」。
- 重连退避：默认 1s 起步、指数增长、上限 15s，并带最多 25%（≤1s）随机抖动；浏览器 `online` 事件触发立即重连；支持面板「立即重连」手动触发。
- 状态机：`idle → connecting → connected → reconnecting → connected/closed`。

### 3.2 通知 Store（`frontend/src/stores/notifications.ts`）

- 当前会话保留最近 50 条通知（`MAX_SESSION_NOTIFICATIONS`），按通知 `id` 去重，新通知置顶并默认未读。
- `unreadCount` 为未读条数；支持单条已读、全部已读。
- 新通知同时进入 Dynamic Island Toast（`toast` 单例，8 秒展示，`tone` 对齐通知语气），带动作按钮时点击动作会标记该通知已读并跳转目标路由。
- 通知动作跳转前校验当前账号是否有目标页面权限；无权限时通知仍标记已读并提示「无法打开通知目标」。
- 登出或会话失效调用 `reset()`/`stop(true)` 时清空通知列表、未读数、`lastEventId`、连接状态，并调用 `toast.clear()` 清理旧账号遗留的 Dynamic Island Toast，避免跨账号串数据。

### 3.3 界面（`AppShell.vue`、`CommandPalette.vue`、`ToastIsland.vue`）

- 顶栏通知铃铛：显示未读 badge（超过 99 显示 `99+`），`aria-label` 含未读数；未连接时以状态点/状态文案体现连接状态。
- 通知面板：标题「实时通知」+ 连接状态（正在连接/已连接/重连中/已断开等）；非 `connected` 时展示提示横幅，`reconnecting` 时提供「立即重连」按钮。
- 空态文案：「暂无实时通知」；列表展示语气色点、标题、相对时间、描述与动作文案；点击条目标记已读并按 `actionUrl` 跳转并关闭面板；面板含「全部已读」与关闭按钮。
- 交互：点击面板外部或按 Esc 关闭面板；命令面板（⌘K）提供「打开实时通知」入口。
- 样式：沿用设计令牌与暗色/亮色主题；移动端 390px 宽度不出现横向溢出，面板限制在视口内。
- `ToastIsland` 根元素增加 `data-testid="toast-island"` 与 `:data-toast-id` 便于验收。

## 4. 安全与降级

- SSE 订阅需要有效 access token；无 token 或 token 失效返回 JSON 401，不建立流。
- 通知中心按用户 ID 隔离连接与回放缓冲，用户只能收到自己的通知。
- 通知文本均来自服务端结构化事件生成，前端按纯文本渲染，不拼接 HTML。
- 心跳、断线重连、回放均为尽力而为；服务重启后内存缓冲丢失，前端重连后仅能收到重启后的新通知。
- 当前单实例方案不支持跨实例推送；后续若水平扩展需将 `RealtimeNotificationHub` 切换为 Redis Pub/Sub 或外部消息代理。

## 5. 配置与调试

- 后端默认配置见 `application.yml` 的 `oa.notification`；可在部署环境通过 `OA_NOTIFICATION_*` 风格环境变量覆盖（Spring Boot 宽松绑定）。
- 本地联调：启动后端后，用浏览器登录，在 DevTools Network 中观察 `stream` 请求保持 `pending` 且类型为 `eventsource`；审批待办/催办/抄送操作后可在面板与 Dynamic Island 看到即时提醒。
- 前端 Vite 代理已支持流式响应，无需关闭缓冲；生产部署时反向代理需关闭对 `/api/v1/notifications/stream` 的响应缓冲（后端已设置 `X-Accel-Buffering: no`）。

## 6. 验证口径（Task6.5）

- 后端单测：`RealtimeNotificationHubTest` 6 项、`WorkflowNotificationListenerTest` 5 项、`WorkflowServiceTest` 26 项（含通知事件捕获与事务提交后发布断言）全部通过；后端全量单测 250/250。
- 真实环境集成：MySQL/Redis/Flowable HTTP 集成测试全量 76/76 通过；OpenAPI 版本断言同步至 `v0.14.0`。
- SSE API 级端到端：18/18 通过（未登录 401、`connected` 头与载荷、新待办/催办/抄送/审批通过/驳回/转办/委派/委派退回/加签通知、`Last-Event-ID` 回放、真实心跳、连接关闭无异常）。
- Edge 真浏览器验收：主场景 14/14，断线重连专项 3/3（后端停止进入 `reconnecting` 与横幅展示、后端重启后点击重连经 401 刷新令牌恢复、重连后新抄送实时到达）；0 未捕获异常、0 `console.error`、0 API 4xx/5xx。
- 前端检查：`vue-tsc -b --force` 通过；`vitest run` 16 文件 107/107 通过；`vite build` 成功。