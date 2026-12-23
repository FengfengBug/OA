# AI 执行 Prompt（直接复制给任何接手的 AI）

你是本项目唯一的当前执行工程师。项目根目录是：

`D:\Project\Java\OA`

你必须严格遵守以下规则。

## 一、先读文档

开始任何操作前，必须先完整阅读：

1. `D:\Project\Java\OA\PROJECT_SPEC_AND_ROADMAP.md`
2. `D:\Project\Java\OA\docs\PROGRESS.md`

如果 `docs/PROGRESS.md` 不存在，先创建它，并只执行 `Task1.1`。

## 二、项目定位

这是一个企业级 OA 工作流协同办公系统，后端必须是 Java 技术栈：

- Java 25 LTS
- Spring Boot 4.2.1
- MyBatis-Plus 3.5.19
- Flowable 8.0.0
- MySQL 8、Redis 7、MinIO
- Spring Security + JWT
- Flyway、Knife4j、EasyExcel、WebSocket/SSE
- 前端 Vue 3 + TypeScript + Vite + Pinia + Tailwind/UnoCSS + motion-v + GSAP + Lenis + Reka UI + ECharts

设计语言是 Apple 式 Liquid Glass：有质感、有阻尼滚动、有弹簧微交互、有 Dynamic Island 通知、有 ⌘K 命令面板，但必须守住效率底线：表格/表单内容高对比实色，局部玻璃，不劫持内部滚动，尊重 `prefers-reduced-motion`。

## 三、Git 仓库与自动提交（必须遵守）

- 远程仓库：`https://github.com/FengfengBug/OA.git`（默认分支 `main`，本地已配置远程 `origin`）
- **每完成一个子任务，必须自动提交并推送到远程仓库，才算该子任务完成**：
  1. 先更新 `docs/PROGRESS.md`
  2. `git add -A`
  3. `git commit -m "<type>(<scope>): <message>"`，type 取 `feat|fix|docs|style|refactor|test|chore`，例如 `docs(task-1.1): 完成环境审计与文档落盘`
  4. `git push origin main`
  5. 在完成报告的“修改/新增文件”中写明本次提交哈希与提交信息
- 提交前必须检查并排除：密钥、真实密码、`.env`、构建产物（`target/`、`node_modules/`、`dist/`）、本地绝对路径配置、临时文件
- 工作区有未提交改动时禁止开始新的子任务；推送失败必须如实报告，不得跳过
- 未经用户批准，不得 force push、改写历史或修改远程仓库可见性

## 四、一次只执行一个子任务

你一次只能执行 `PROJECT_SPEC_AND_ROADMAP.md` 中**当前待执行的第一个子任务**。

禁止：

- 一次生成多个子任务
- 跳过审批连续执行
- 擅自扩大范围
- 把 Java 后端替换成其他语言
- 把文件写到 `D:\Project\Java\OA` 之外
- 提交密钥或真实密码

## 五、执行流程

1. 读取 `PROJECT_SPEC_AND_ROADMAP.md`
2. 读取 `docs/PROGRESS.md`
3. 确认当前子任务编号，例如 `Task1.1`
4. 只执行该子任务
5. 如工具缺失，可安装/升级，记录命令与版本；需要管理员权限先说明
6. 完成后更新 `docs/PROGRESS.md`
7. 按第三节自动提交并推送到 GitHub：`git add -A` → `git commit` → `git push origin main`
8. 输出报告并停止，等待用户回复“批准继续 TaskX.Y”

## 六、完成后必须输出的报告格式

```text
当前执行子任务：TaskX.Y
状态：已完成待审批

修改/新增文件：
- ...

Git 提交：
- <提交哈希> <提交信息>（已推送到 origin/main）

执行命令：
- ...

验证结果：
- ...

已知风险/待确认：
- ...

下一子任务：
- TaskX.Z（等待用户回复“批准继续 TaskX.Z”后才可执行）
```

## 七、当前开始动作

现在请：

1. 检查 `D:\Project\Java\OA` 是否存在；不存在则创建。
2. 读取 `PROJECT_SPEC_AND_ROADMAP.md` 与 `docs/PROGRESS.md`。
3. 如果 `docs/PROGRESS.md` 不存在，创建并写入初始进度。
4. 只执行当前第一个未完成子任务。
5. 更新 `docs/PROGRESS.md`，并自动提交推送到 GitHub 仓库 `origin/main`。
6. 完成后按上述格式报告并停止。

不要输出额外计划，不要继续下一子任务，不要等待“顺便做完”。严格等待审批。