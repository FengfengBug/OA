# 项目进度

- 当前阶段：Task1 项目基线与环境
- 当前子任务：Task1.1
- 状态：已完成待审批
- 最近更新：2026-12-23 18:32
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
  - Temurin 17 便携版：`D:\Tools\Java\jdk-17.0.21.1+2\bin\java.exe -version` → openjdk 17.0.21.1（Temurin-17.0.21.1+2）
  - 命令级 `JAVA_HOME=D:\Tools\Java\jdk-17.0.21.1+2` 下 `mvn -v` → Java version 17.0.21.1, vendor: Eclipse Adoptium
  - 全局环境未被改动：新开 shell 的 `JAVA_HOME` 仍为 `D:\Tools\Java\jdk-25.0.5.1+2`，PATH 的 `java` 仍为 JDK 21.0.5
- 已知风险：
  - ~~未安装 JDK 17~~ → 已解决：便携 Temurin 17 已安装到 `D:\Tools\Java\jdk-17.0.21.1+2`，不改全局 `JAVA_HOME`；OA 项目命令级指定该 JDK（见文末“环境决策记录”）
  - 未安装 Docker 与 WSL Linux 发行版：按用户指示暂缓，到 Task1.3 时再决定方案（Task1.4 的 Docker Compose 验证前必须落定）
  - 本机 MySQL80 为已有实例，后续接入所需账号密码须由用户提供并写入未提交的 `.env`，禁止把真实密码提交到仓库
- 下一步等待：用户批准继续 Task1.2

---

## Task1.1 环境审计记录

审计时间：2026-12-23 18:24（Asia/Shanghai）

| 项目 | 路线图要求 | 实际检测结果 | 结论 |
| --- | --- | --- | --- |
| 操作系统 | - | Windows 11 家庭版 中文版（10.0.26200） | 可用 |
| JDK | Java 17 LTS（Temurin 17） | PATH `java`：JDK 21.0.5（`C:\Program Files\Java\jdk-21`）；`JAVA_HOME`：JDK 25.0.5.1（`D:\Tools\Java\jdk-25.0.5.1+2`）；审计时无 JDK 17 | 已补齐：便携 Temurin 17 安装于 `D:\Tools\Java\jdk-17.0.21.1+2`（不改全局环境，见决策记录） |
| Maven | 3.9+ | Apache Maven 3.9.9（`E:\Maven\apache-maven-3.9.9`），`MAVEN_HOME` 已配置；本地仓库 `E:\Maven\maven-repository` | 可用 |
| Node | 20+ | 系统默认 v24.15.0（nvm 管理，`C:\Program Files\nodejs` / `C:\nvm4w\nodejs`，nvm 位于 `D:\nvm`）；AI 会话内 PATH 首位另有运行环境自带 v22.23.2 | 可用 |
| npm | 随 Node | 11.12.1（系统 Node v24.15.0） | 可用 |
| pnpm | 9+ | 本次安装 9.15.9（`C:\Users\XieYufeng\AppData\Roaming\npm\pnpm.cmd`） | 已补齐 |
| Docker | Docker Desktop / Engine + Compose | `docker` 命令不存在，无 Docker 目录与服务；WSL CLI 存在但未安装任何 Linux 发行版 | ⚠ 缺失，暂缓至 Task1.3 再决定 |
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
| Temurin JDK 17 | `curl.exe -L --fail -o %TEMP%\temurin17-jdk-win-x64.zip "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"`，再 `Expand-Archive` 解压到 `D:\Tools\Java`（便携 zip，下载包已删除） | 17.0.21.1+2（Eclipse Adoptium Temurin，安装路径 `D:\Tools\Java\jdk-17.0.21.1+2`） | 否 |

暂缓项：

- **Docker Desktop**：按用户指示到 Task1.3 时再决定（安装与启用 WSL2 集成需要管理员权限，可能要求重启电脑；备选方案为使用本机 MySQL80 + 手动安装 Redis/MinIO）。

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

## 环境决策记录

### 2026-12-23 JDK 方案（用户授权“看着办”）

- **结论：OA 项目使用独立安装的 Eclipse Temurin 17.0.21.1+2，不改动全局 JAVA_HOME。**
- 全局环境保持原样：`JAVA_HOME` 仍为 `D:\Tools\Java\jdk-25.0.5.1+2`，PATH 的 `java` 仍为 JDK 21.0.5，不影响用户其他需要 JDK 25 的项目。
- OA 专用 JDK：`D:\Tools\Java\jdk-17.0.21.1+2`（Adoptium 官方 API 下载 zip 便携解压，无需管理员权限，未写入系统环境变量）。
- 使用方式：执行 OA 的 Maven 构建/运行命令时在**单条命令/当前进程**内指定：
  - PowerShell：`$env:JAVA_HOME = 'D:\Tools\Java\jdk-17.0.21.1+2'; $env:Path = "$env:JAVA_HOME\bin;$env:Path"; & 'E:\Maven\apache-maven-3.9.9\bin\mvn.cmd' ...`
  - IDE：在项目设置里单独选择该 JDK 作为 Project SDK，不使用全局 JAVA_HOME。
- 不直接用 JDK 25 开发 OA 的原因：
  1. 路线图第 4.1 节把后端基线定为 Java 17 LTS（Temurin 17）；Spring Boot 3.2.x 官方支持范围为 Java 17–21。
  2. JDK 25 虽更新，但超出 Spring Boot 3.2 官方支持范围，其配套的旧版 Lombok、ByteBuddy、ASM、Maven 插件在 JDK 25 上存在编译/字节码兼容风险，排查成本高且违背“可编译、可启动、可验证”的守则。
  3. 用户其他项目需要 JDK 25，因此 OA 不占用也不修改全局 JDK 25，用“项目级第 3 个 JDK”隔离最稳妥。

### 2026-12-23 Docker 方案

- 按用户指示：暂不处理，**到 Task1.3 时再决定**（Task1.4 的 Docker Compose 验证前必须落定安装 Docker Desktop 还是用本机 MySQL80 + 手动安装 Redis/MinIO）。

## 下一步

- 下一子任务：Task1.2（等待用户回复“批准继续 Task1.2”后才可执行）