# 项目进度

- 当前阶段：Task1 项目基线与环境
- 当前子任务：Task1.1
- 状态：已完成待审批
- 最近更新：2026-12-23 18:24
- 仓库：https://github.com/FengfengBug/OA （分支 `main`，远程 `origin`）
- 已完成子任务：
  - [x] Task1.1 环境审计与文档落盘
- 待执行子任务：
  - [ ] Task1.2 创建后端 Maven 多模块骨架：`oa-common/oa-system/oa-workflow/oa-business/oa-collaboration/oa-boot`，Spring Boot 启动成功，健康检查 `/api/v1/health`
  - （其余阶段见 `PROJECT_SPEC_AND_ROADMAP.md` 第 10 节）
- 验证记录：
  - `PROJECT_SPEC_AND_ROADMAP.md`、`AI_EXECUTION_PROMPT.md` 存在且已通读
  - 目录结构已创建（backend 6 个模块目录、frontend/src 6 个目录、docs、deploy、scripts）
  - `pnpm -v` → 9.15.9（本次安装后验证通过）
  - `java -version` → 21.0.5；`mvn -v` → Apache Maven 3.9.9；`node -v` → v24.15.0（系统默认）；`npm -v` → 11.12.1；`git --version` → 2.50.1.windows.1
  - `docker` → 未安装（命令不存在）；`wsl -l -v` → 无已安装的 Linux 发行版
  - MySQL80 服务运行中（8.0.36，端口 3306）；Redis / MinIO 本机未安装
  - 网络：GitHub API HTTP 200、Maven Central HTTP 200、npm registry（npmmirror）PONG
- 已知风险：
  - 未安装 JDK 17：当前 PATH 的 `java` 是 JDK 21.0.5，`JAVA_HOME` 指向 JDK 25.0.5.1；Task1.2 起需确认用 JDK 21（`--release 17`）还是先安装 Temurin 17
  - 未安装 Docker 与 WSL Linux 发行版：Task1.4 的 Docker Compose 验证前需安装 Docker Desktop（需要管理员权限，可能需重启），或改为使用本机 MySQL80 + 手动安装 Redis/MinIO
  - 本机 MySQL80 为已有实例，后续接入所需账号密码须由用户提供并写入未提交的 `.env`，禁止把真实密码提交到仓库
- 下一步等待：用户批准继续 Task1.2

---

## Task1.1 环境审计记录

审计时间：2026-12-23 18:24（Asia/Shanghai）

| 项目 | 路线图要求 | 实际检测结果 | 结论 |
| --- | --- | --- | --- |
| 操作系统 | - | Windows 11 家庭版 中文版（10.0.26200） | 可用 |
| JDK | Java 17 LTS（Temurin 17） | PATH `java`：JDK 21.0.5（`C:\Program Files\Java\jdk-21`）；`JAVA_HOME`：JDK 25.0.5.1（`D:\Tools\Java\jdk-25.0.5.1+2`）；无 JDK 17 | ⚠ 缺 JDK 17 |
| Maven | 3.9+ | Apache Maven 3.9.9（`E:\Maven\apache-maven-3.9.9`），`MAVEN_HOME` 已配置；本地仓库 `E:\Maven\maven-repository` | 可用 |
| Node | 20+ | 系统默认 v24.15.0（nvm 管理，`C:\Program Files\nodejs` / `C:\nvm4w\nodejs`，nvm 位于 `D:\nvm`）；AI 会话内 PATH 首位另有运行环境自带 v22.23.2 | 可用 |
| npm | 随 Node | 11.12.1（系统 Node v24.15.0） | 可用 |
| pnpm | 9+ | 本次安装 9.15.9（`C:\Users\XieYufeng\AppData\Roaming\npm\pnpm.cmd`） | 已补齐 |
| Docker | Docker Desktop / Engine + Compose | `docker` 命令不存在，无 Docker 目录与服务；WSL CLI 存在但未安装任何 Linux 发行版 | ⚠ 缺失 |
| Git | - | git 2.50.1.windows.1（`F:\Git_\Git`），credential.helper=manager | 可用 |
| MySQL | 8.0 | 本机服务 `MySQL80` 运行中，8.0.36，监听 3306；客户端 `F:\MySQL\MySQL Server 8.0\bin\mysql.exe` | 可用（凭据待提供） |
| Redis | 7 | 本机未安装，无 6379 监听 | 计划由 Docker 提供（Task1.4） |
| MinIO | 最新 | 本机未安装，无 9000 监听 | 计划由 Docker 提供（Task1.4） |
| winget | 可选 | v1.30.320 | 可用 |
| 外网 | - | GitHub API 200 / Maven Central 200 / npmmirror PONG | 可用 |

## 工具安装记录

| 工具 | 命令 | 版本 | 是否需管理员 |
| --- | --- | --- | --- |
| pnpm | `C:\Program Files\nodejs\npm.cmd install -g pnpm@9`（系统 Node v24.15.0 / npm 11.12.1） | 9.15.9 | 否 |

未安装项（需用户确认后再处理）：

- **Docker Desktop**：下载安装包体积大，安装与启用 WSL2 集成需要管理员权限，可能要求重启电脑。
- **Temurin JDK 17**：可用 `winget install EclipseAdoptium.Temurin.17.JDK`（可能弹 UAC），或下载 zip 解压到 `D:\Tools\Java` 并调整 `JAVA_HOME`。

## 已创建目录结构（相对 `D:\Project\Java\OA`）

```text
OA/
├─ .gitattributes
├─ .gitignore
├─ AI_EXECUTION_PROMPT.md
├─ PROJECT_SPEC_AND_ROADMAP.md
├─ backend/
│  ├─ oa-common/
│  ├─ oa-system/
│  ├─ oa-workflow/
│  ├─ oa-business/
│  ├─ oa-collaboration/
│  └─ oa-boot/
├─ frontend/
│  └─ src/
│     ├─ design-system/
│     ├─ layouts/
│     ├─ views/
│     ├─ stores/
│     ├─ api/
│     └─ router/
├─ docs/
│  └─ PROGRESS.md
├─ deploy/
└─ scripts/
```

> 空目录通过 `.gitkeep` 纳入版本控制；后续子任务在对应目录内填充真实内容。

## 本轮文档变更

- `AI_EXECUTION_PROMPT.md`：新增第三节“Git 仓库与自动提交（必须遵守）”，后续章节顺延；执行流程、报告格式、开始动作同步补充提交与推送要求。
- `PROJECT_SPEC_AND_ROADMAP.md`：文档头部登记 GitHub 仓库；第 8 节新增第 13 条自动提交规则；第 9 节 AI 协作协议与第 10 节任务路线规则同步补充。

## 下一步

- 下一子任务：Task1.2（等待用户回复“批准继续 Task1.2”后才可执行）