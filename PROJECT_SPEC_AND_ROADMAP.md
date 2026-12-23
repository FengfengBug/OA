# OA 工作流协同办公系统 — 项目说明与任务路线

> 本文件是项目的唯一总纲。任何 AI 或开发者进入项目后，必须先完整阅读本文件，再阅读 `docs/PROGRESS.md`，确认当前子任务后才能动手。
>
> 项目根目录：`D:\Project\Java\OA`
> 所有代码、文档、脚本、数据初始化文件、部署文件必须存放在该目录内，不得写到目录外。
> GitHub 仓库：`https://github.com/FengfengBug/OA.git`（默认分支 `main`）。**每完成一个子任务，必须自动提交并推送到该仓库**（见第 8 节第 13 条）。

---

## 1. 项目是什么

本项目是一个**企业级协同办公 OA 与工作流审批系统**，不是普通 CRUD 管理后台。

核心定位：

- 以 **Java + Spring Boot + MyBatis-Plus + Flowable** 为后端核心
- 以 **Vue 3 + TypeScript + Vite** 为前端
- 以 **Flowable 工作流引擎** 驱动请假、报销、采购/用印等多级审批
- 以 **Apple 式 Liquid Glass 设计语言** 打造有质感、有呼吸感、有物理动效、但不牺牲效率的管理系统
- 支持多角色协同：员工、部门主管、财务、总经理、系统管理员
- 最终必须能通过 Docker Compose + 本地命令成功运行，并完成完整演示闭环

一句话：

> 做一个“有工作流灵魂、有 Apple 质感、能真实跑通审批闭环”的 Java 全栈 OA 系统。

---

## 2. 要实现什么

### 2.1 必须实现的核心能力

1. **组织与权限**
   - 部门树、岗位、用户、角色、菜单、按钮权限
   - RBAC + 数据权限：本人 / 本部门 / 本部门及下级 / 全公司
   - JWT 登录、Spring Security 鉴权、动态路由
   - 登录日志、操作日志 AOP

2. **Flowable 工作流核心**
   - 流程定义部署、版本控制、启用/挂起
   - 流程启动、审批、驳回、撤回、转办、加签、催办、委派
   - 或签、会签、条件分支
   - 待办、已办、我发起的、抄送我的
   - 业务单据与流程实例通过 `businessKey` 关联
   - 流程流转记录与节点状态可视化

3. **典型业务单据**
   - 请假/调休：关联年假余额、考勤、销假
   - 费用报销：主子表、发票附件、金额汇总、打款状态
   - 采购/用印：金额阈值条件分支、多级会签、归档编号
   - 动态表单：表单定义 JSON + 前端动态渲染

4. **协同办公**
   - 公告通知 + 已读/未读统计
   - 会议室预约 + 时间冲突校验
   - 待办消息中心：站内信 + WebSocket/SSE 实时提醒
   - 文件上传：MinIO
   - Excel 导入导出：EasyExcel

5. **数据看板**
   - 流程平均耗时、审批通过率、部门报销排行、月度考勤统计
   - ECharts 玻璃主题图表

6. **Apple 式前端体验**
   - Liquid Glass 材质：局部悬浮玻璃，不是全屏糊玻璃
   - 环境层：低饱和极光/网格渐变，缓慢呼吸
   - Lenis 阻尼滚动，但表格/表单内部不劫持原生滚动
   - 弹簧物理动效：悬停、按压、弹窗、卡片变形
   - ⌘K 命令面板
   - Dynamic Island 风格通知胶囊
   - 流程节点用玻璃胶囊 SVG 渲染，拒绝丑陋 BPMN 工程图直接暴露
   - 暗色/浅色双主题，`prefers-reduced-motion` 降级

### 2.2 不做什么

- 不做微服务分布式集群，采用模块化单体
- 不追求十几个浅模块，优先把“请假 + 报销 + 工作流 + 权限 + 通知 + 看板”做深
- 不做全屏重毛玻璃导致可读性灾难
- 不让动效劫持表格、表单、下拉框的滚动与操作效率
- 不把 BPMN 设计器做成必须项，管理员用预置模板 + 节点配置即可；前端重点做只读流转图与审批体验

---

## 3. 设计主旨

### 3.1 核心哲学

**外围流动玻璃，核心内容克制清晰。**

不是“加毛玻璃”，而是建立空间与材质层次：

1. 环境层：低饱和动态极光、噪点 2%~3%，20~30 秒缓慢呼吸
2. 浮层：侧边栏、顶栏、卡片、抽屉、通知胶囊使用 Liquid Glass
3. 实体层：表格行、表单输入、正文区域保持高对比实色/半实色
4. 光与反馈层：1px 内高光、鼠标追踪柔光、按压回弹、状态变形

### 3.2 设计令牌

```css
:root {
  --bg-dark: #0A0A0C;
  --bg-dark-2: #111114;
  --bg-light: #F5F5F7;
  --accent-blue: #0A84FF;
  --accent-green: #30D158;
  --accent-amber: #FF9F0A;
  --accent-red: #FF453A;

  --glass-bg: linear-gradient(135deg, rgba(255,255,255,0.14), rgba(255,255,255,0.05));
  --glass-border: rgba(255,255,255,0.22);
  --glass-blur: blur(24px) saturate(180%);
  --glass-inner-highlight: inset 0 1px 0 rgba(255,255,255,0.35),
                            inset 0 -1px 0 rgba(255,255,255,0.06);
  --glass-shadow: 0 8px 32px rgba(0,0,0,0.18), 0 2px 6px rgba(0,0,0,0.12);
  --radius-card: 24px;
  --radius-pill: 999px;
}
```

### 3.3 动效规范

- 阻尼滚动：Lenis，`lerp: 0.08~0.1`，`wheelMultiplier: 0.9`
- 按钮按压：`scale 0.97`，spring `stiffness: 400, damping: 28`
- 卡片悬停：`translateY(-2px)` + 阴影扩散 + 鼠标追踪柔光
- 弹窗/抽屉：从触发点展开或 sheet 滑出，拒绝生硬 `confirm`
- 新审批通知：顶栏 Dynamic Island 胶囊展开
- 流程流转：节点间 Bézier 曲线，一粒光沿路径前进
- 数字统计：spring 计数，不是机械跳变
- 必须尊重 `prefers-reduced-motion`

### 3.4 效率底线

1. 表格、表单输入、正文必须有实色/高不透明底
2. 同一视口 `backdrop-filter` 元素不超过 5~8 个
3. 大面积背景不要实时 blur，用预渲染渐变
4. 表格、下拉、抽屉内部保持可控滚动，不被 Lenis 劫持
5. 键盘优先：⌘K、J/K 切待办、Enter 通过、Esc 关闭
6. 焦点环清晰，对比度达标
7. 统一封装 `<GlassSurface>`、`<MagneticButton>`、`<SpringModal>`、`<FluidTabs>`、`<ApprovalCard>`，禁止各页面各写一套玻璃

---

## 4. 技术栈

### 4.1 后端（必须使用 Java）

- **Java 25 LTS**（Eclipse Temurin 25.0.5.1+2，`JAVA_HOME=D:\Tools\Java\jdk-25.0.5.1+2`；2026-12-23 经用户批准升级基线）
- **Maven 3.9.16**（以项目内 Maven Wrapper 固定版本，不依赖全局 Maven）
- **Spring Boot 4.2.1**（Spring Framework 7 / Spring Security 7 / Jackson 3 / JUnit 6）
- **Spring Security + JWT**
- **MyBatis-Plus 3.5.19**（`mybatis-plus-spring-boot4-starter`）
- **MySQL 8.0**
- **Redis 7**
- **Flowable 8.0.0**（Spring Boot 4 / Spring Framework 7 / Jackson 3；若 Task4.1 验证与 Spring Boot 4.2.1 存在兼容问题，经用户批准后回退 Spring Boot 4.1.4，并记录决策）
- **Flyway** 数据库迁移
- **MinIO** 文件存储
- **WebSocket / SSE** 实时通知
- **Knife4j 5.0.0**（`knife4j-openapi3-boot4-spring-boot-starter`，OpenAPI 3 / springdoc 3.x）接口文档
- **EasyExcel** 导入导出（若与 Spring Boot 4 / JDK 25 不兼容，经确认后改用维护更活跃的 FastExcel）
- **Spring Scheduled / Quartz** 定时任务
- **RabbitMQ 可选**，非必需；未批准不引入

### 4.2 前端

- Node 24 LTS（已安装 v24.15.0）
- pnpm 9+（已安装 9.15.9）
- Vue 3.5+ + TypeScript + Vite 8+
- Pinia + Vue Router
- Tailwind CSS 或 UnoCSS
- motion-v（Vue 版 Framer Motion 风格）做布局动画/弹簧/共享元素
- GSAP 做复杂时间线、流程路径、背景极光
- Lenis 做阻尼滚动
- Reka UI / Radix Vue 无头组件 + 自研 Liquid Glass 皮肤
- ECharts 自定义玻璃主题
- Lucide / Iconoir 线性图标，线宽 1.5~1.75
- 字体：SF Pro 风格；中文 MiSans / HarmonyOS Sans / 苹方；数字 `tabular-nums`

### 4.3 部署

- Docker Compose：MySQL、Redis、MinIO、后端、前端
- 可选 Nginx 静态托管
- 必须提供 `.env.example`，禁止提交真实密钥

---

## 5. 架构与目录

采用**模块化单体**，不采用 Spring Cloud。

```text
D:\Project\Java\OA
├─ backend/
│  ├─ oa-common/          # 通用返回、异常、工具、常量、AOP
│  ├─ oa-system/          # 用户、部门、角色、菜单、日志
│  ├─ oa-workflow/        # Flowable 封装、流程定义、待办已办
│  ├─ oa-business/        # 请假、报销、采购/用印、动态表单
│  ├─ oa-collaboration/   # 公告、会议室、消息中心
│  └─ oa-boot/            # 启动模块、配置、聚合
├─ frontend/
│  ├─ src/
│  │  ├─ design-system/   # GlassSurface、MagneticButton 等
│  │  ├─ layouts/         # App Shell
│  │  ├─ views/
│  │  ├─ stores/
│  │  ├─ api/
│  │  └─ router/
├─ docs/
│  ├─ PROGRESS.md         # 当前任务进度，AI 必须维护
│  ├─ API.md
│  ├─ ER.md
│  └─ DEMO.md
├─ deploy/
│  ├─ docker-compose.yml
│  └─ .env.example
├─ scripts/
└─ PROJECT_SPEC_AND_ROADMAP.md
```

Java 包名统一：`com.oa.*`。Controller 不写业务 SQL；Service 层负责业务；Mapper 只做数据访问；DTO/VO/Entity 分离；全局异常处理；统一返回 `Result<T>`。

---

## 6. 核心数据模型（至少覆盖）

- `sys_user`、`sys_dept`、`sys_role`、`sys_menu`、`sys_user_role`、`sys_role_menu`
- `sys_login_log`、`sys_oper_log`
- `wf_form_definition`、`wf_business_binding`
- Flowable 自带 `ACT_*` 表
- `biz_leave_apply`、`biz_expense_apply`、`biz_expense_item`
- `biz_purchase_apply`、`biz_seal_apply`
- `biz_approval_record`（业务侧审批记录，便于查询）
- `cms_notice`、`cms_notice_read`
- `meeting_room`、`meeting_booking`
- `msg_message`
- `attendance_record`、`leave_balance`

表结构以 Flyway 迁移脚本为准，禁止手工改库不入脚本。

---

## 7. 工作流设计

- 流程定义通过 BPMN XML 部署，至少包含：
  1. 请假流程：天数 > 3 走总经理
  2. 报销流程：金额 > 5000 财务会签
  3. 采购/用印流程：多级审批 + 条件分支
- 统一 `WorkflowService` 封装：
  - `startProcess(businessKey, formKey, variables)`
  - `approve(taskId, comment)`
  - `reject(taskId, targetNode, comment)`
  - `withdraw(processInstanceId)`
  - `transfer(taskId, targetUser)`
  - `addSign(taskId, users)`
  - `urge(taskId)`
- 所有审批操作必须幂等校验 + 乐观锁/Redis 锁，防重复提交
- 业务表与流程实例通过 `businessKey` 关联
- 流程变量包含：发起人、部门、金额、天数、角色标识
- 审批回调监听器更新业务状态；事务边界清晰，必要时 `@TransactionalEventListener`
- 前端流程可视化用自研 SVG 玻璃胶囊节点图，后端提供节点状态 API

---

## 8. 开发守则

1. **一次只执行一个子任务**，完成后必须更新 `docs/PROGRESS.md` 并等待用户批准，禁止连续执行下一子任务。
2. 所有路径使用项目根目录相对路径，禁止写到 `D:\Project\Java\OA` 之外。
3. 代码必须可编译、可启动、可验证；不能只给伪代码。
4. 后端必须使用 Java 25 LTS + Spring Boot 4 + MyBatis-Plus；不得用 Node/Python 替代核心后端。
5. 数据库变更必须写 Flyway 脚本。
6. 接口统一 `/api/v1`，统一 `Result<T>`，统一异常码。
7. 前端必须复用设计系统组件，禁止页面私写玻璃样式。
8. 禁止提交密钥、真实密码、本地绝对路径到代码。
9. Git 提交信息：`feat|fix|docs|style|refactor|test|chore(scope): message`。
10. 每完成子任务，报告：修改文件、执行命令、验证结果、风险、下一子任务，等待“批准继续”。
11. 工具缺失可安装/升级，但必须记录版本与命令；涉及管理员权限时先向用户说明。
12. 最终必须提供一键启动方式与演示脚本，确保系统真实可运行。
13. **每完成一个子任务，必须自动提交并推送到 GitHub 远程仓库**：更新 `docs/PROGRESS.md` 后执行 `git add -A` → `git commit -m "<type>(<scope>): <message>"` → `git push origin main`，并在完成报告中写明提交哈希与提交信息；提交前排除密钥、真实密码、`.env`、构建产物（`target/`、`node_modules/`、`dist/`）与本地绝对路径配置；推送失败必须如实报告，不得跳过；未经用户批准不得 force push 或改写历史。

---

## 9. AI 协作协议

项目可能由多个 AI 接续完成。每个 AI 必须：

1. 先读 `PROJECT_SPEC_AND_ROADMAP.md`
2. 再读 `docs/PROGRESS.md`
3. 检查当前子任务状态
4. 只执行当前待办子任务
5. 完成后更新 `docs/PROGRESS.md`
6. 自动提交并推送到 GitHub：`git add -A` → `git commit` → `git push origin main`（见第 8 节第 13 条）
7. 输出固定格式报告（含提交哈希）并等待审批
8. 未获“批准继续”不得进入下一子任务

`docs/PROGRESS.md` 格式：

```markdown
# 项目进度

- 当前阶段：TaskX
- 当前子任务：TaskX.Y
- 状态：待执行 / 进行中 / 已完成待审批 / 已批准
- 最近更新：YYYY-MM-DD HH:mm
- 已完成子任务：
  - [x] Task1.1 ...
- 待执行子任务：
  - [ ] Task1.2 ...
- 验证记录：
- 已知风险：
- 下一步等待：用户批准继续 TaskX.Y
```

---

## 10. 任务路线

> 规则：AI 一次只能执行一个子任务；每个子任务完成后更新 `docs/PROGRESS.md` 并自动提交推送到 GitHub，等待用户回复“批准继续 TaskX.Y”后才能执行下一个。

### Task1 项目基线与环境
- **Task1.1** 环境审计与文档落盘：检查 Java/Maven/Node/pnpm/Docker；创建目录结构；确认本文件与 Prompt 存在；生成 `docs/PROGRESS.md`。
- **Task1.2** 创建后端 Maven 多模块骨架（Java 25 LTS + Spring Boot 4.2.1）：`oa-common/oa-system/oa-workflow/oa-business/oa-collaboration/oa-boot`，Spring Boot 启动成功，健康检查 `/api/v1/health`。
- **Task1.3** 创建前端 Vue3 + Vite + TS + Pinia + Router 骨架，能启动并显示 App Shell 占位。
- **Task1.4** 编写 `deploy/docker-compose.yml`：MySQL 8、Redis 7、MinIO；提供 `.env.example`；验证容器启动。
- **Task1.5** 接入 Flyway、MyBatis-Plus、Knife4j、统一返回与全局异常；提交基线验证报告。

### Task2 设计系统与 App Shell
- **Task2.1** 建立设计令牌：暗/亮主题、玻璃变量、圆角、字体、动效变量。
- **Task2.2** 实现基础组件：`GlassSurface`、`MagneticButton`、`SpringModal`、`FluidTabs`、`ToastIsland`、`ApprovalCard`。
- **Task2.3** 接入 Lenis 阻尼滚动与 `prefers-reduced-motion` 降级；确保表格/表单内部不劫持。
- **Task2.4** 实现 App Shell：悬浮玻璃侧边栏、顶栏、⌘K 命令面板、Dynamic Island 通知容器。
- **Task2.5** 创建设计系统展示页，验证视觉与交互，输出截图/录屏。

### Task3 认证与 RBAC
- **Task3.1** 设计并迁移用户、部门、角色、菜单、关联表。
- **Task3.2** 实现 JWT 登录、Spring Security 鉴权、刷新/登出。
- **Task3.3** 实现动态菜单/路由与按钮权限。
- **Task3.4** 实现数据权限拦截器：本人/本部门/本部门及下级/全公司。
- **Task3.5** 实现登录日志与操作日志 AOP；完成权限测试。

### Task4 Flowable 工作流核心
- **Task4.1** 集成 Flowable 8.0.0，初始化表，验证与 Spring Boot 4.2.1 的兼容性；如有问题按规则回退 Spring Boot 4.1.4 并记录。
- **Task4.2** 实现流程定义部署、版本、启用/挂起、列表查询。
- **Task4.3** 实现统一 `WorkflowService`：启动、同意、驳回、撤回、转办、加签、催办、委派。
- **Task4.4** 实现待办/已办/我发起/抄送 API 与分页。
- **Task4.5** 实现 `businessKey` 关联、流程变量、审批记录落库。
- **Task4.6** 提供流程节点状态与流转记录 API，供前端 SVG 图渲染。

### Task5 动态表单与业务单据
- **Task5.1** 实现 `form_definition` JSON 与前端动态表单渲染器。
- **Task5.2** 实现请假申请：主子表、年假余额扣减、销假、流程启动。
- **Task5.3** 实现报销申请：明细子表、发票 MinIO 上传、金额汇总、流程启动。
- **Task5.4** 实现采购/用印申请：金额阈值分支、多级会签。
- **Task5.5** 实现审批回调监听器，自动更新业务状态与余额。

### Task6 审批中心前端
- **Task6.1** 待办卡片流 + 批量列表模式切换。
- **Task6.2** 审批抽屉：同意/驳回、常用语胶囊、意见输入、转办/加签。
- **Task6.3** 流程时间线与 SVG 玻璃胶囊节点图。
- **Task6.4** 发起申请动态表单页，分步渐进披露。
- **Task6.5** WebSocket/SSE 通知 + Dynamic Island 实时提醒。

### Task7 协同办公模块
- **Task7.1** 公告通知与已读/未读统计。
- **Task7.2** 会议室预约与时间冲突校验。
- **Task7.3** 考勤与年假统计。
- **Task7.4** MinIO 文件中心与 EasyExcel 导入导出。

### Task8 数据看板与视觉打磨
- **Task8.1** 指标 API：平均审批耗时、通过率、部门报销排行、月度考勤。
- **Task8.2** ECharts 玻璃主题图表与看板页面。
- **Task8.3** 背景极光、噪点、模块变色、数字 spring 计数。
- **Task8.4** 微交互打磨与性能预算检查：玻璃元素数量、滚动、降级。

### Task9 测试与质量
- **Task9.1** 后端单元测试与集成测试：工作流、权限、业务回调。
- **Task9.2** 前端组件测试与 E2E smoke。
- **Task9.3** 越权、幂等、重复提交、并发审批测试。
- **Task9.4** 可访问性、键盘操作、reduced motion 检查。

### Task10 部署与演示
- **Task10.1** Docker Compose 一键启动后端、前端、MySQL、Redis、MinIO。
- **Task10.2** 初始化演示数据：部门、用户、角色、流程、单据。
- **Task10.3** 编写 `docs/DEMO.md` 演示脚本与录屏兜底。
- **Task10.4** 编写答辩文档：架构图、ER 图、流程图、亮点说明。

### Task11 最终验收
- **Task11.1** 全链路验收：登录→发起报销→主管审批→财务会签→驳回→修改→通过→通知→看板。
- **Task11.2** 性能、日志、异常、安全复查。
- **Task11.3** 交付清单确认，确保最终系统可成功运行。

---

## 11. 最终验收标准

必须能完成以下演示：

1. 启动 Docker Compose 与前后端
2. 登录不同角色
3. 员工提交 6800 元报销，上传发票，填写明细
4. 金额 > 5000 自动进入财务会签，部门主管先审
5. 主管转办/加签，财务驳回并填写意见
6. 员工修改重提，催办/撤回展示
7. 总经理通过，Dynamic Island 实时通知
8. 流程流转图高亮，业务单状态自动变为“已打款”
9. 数据看板展示报销趋势、部门排行、平均审批时长
10. 暗色/亮色主题、阻尼滚动、悬停/按压/弹窗动效正常，且表格操作不卡不窒息

---

## 12. 工具清单与安装升级

AI 在 Task1.1 检查并按需安装/升级：

- JDK 25 LTS（Temurin 25，已安装）
- Maven 3.9.16（项目内 Maven Wrapper）
- Node 24 LTS、pnpm 9+
- Docker Desktop / Docker Engine + Compose
- Git
- MySQL 客户端（可选）
- IDE 可选，不强制
- Windows 可用 winget/choco；安装需管理员权限时先说明

记录版本到 `docs/PROGRESS.md`。

---

## 13. 交付物

- 可运行后端 Java 工程
- 可运行前端工程
- `deploy/docker-compose.yml` + `.env.example`
- Flyway 迁移脚本
- 演示数据初始化脚本
- `docs/PROGRESS.md`、`docs/API.md`、`docs/ER.md`、`docs/DEMO.md`
- 演示录屏或截图兜底
- 最终验收报告