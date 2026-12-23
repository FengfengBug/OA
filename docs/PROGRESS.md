# 项目进度

- 当前阶段：Task1 项目基线与环境
- 当前子任务：Task1.2
- 状态：已完成待审批
- 最近更新：2026-12-23 18:50
- 仓库：https://github.com/FengfengBug/OA （分支 `main`，远程 `origin`）
- 技术基线（2026-12-23 经用户批准）：Java 25 LTS（Temurin 25.0.5.1+2）· Spring Boot 4.2.1 · MyBatis-Plus 3.5.19 · Flowable 8.0.0 · Knife4j 5.0.0 · Maven Wrapper 3.9.16
- 已完成子任务：
  - [x] Task1.1 环境审计与文档落盘
  - [x] Task1.2 创建后端 Maven 多模块骨架（Java 25 LTS + Spring Boot 4.2.1），健康检查 `/api/v1/health`
- 待执行子任务：
  - [ ] Task1.3 创建前端 Vue3 + Vite + TS + Pinia + Router 骨架，能启动并显示 App Shell 占位
  - （其余阶段见 `PROJECT_SPEC_AND_ROADMAP.md` 第 10 节）
- 验证记录：
  - Task1.1：文档/目录/环境审计完成；pnpm 9.15.9 已安装；网络可达（GitHub API 200、Maven Central 200、npmmirror PONG）
  - Task1.2：`.\mvnw.cmd -B clean package` → BUILD SUCCESS，7 个模块（oa-parent/oa-common/oa-system/oa-workflow/oa-business/oa-collaboration/oa-boot）全部 SUCCESS，EXIT_CODE=0
  - Task1.2：单元测试 `HealthControllerTest` → Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
  - Task1.2：`java -jar backend/oa-boot/target/oa-boot-0.1.0-SNAPSHOT.jar`（JDK 25）→ Spring Boot v4.2.1 启动成功，Tomcat 11.0.30，端口 8080，`Started OaApplication in 1.574 seconds`
  - Task1.2：`GET http://localhost:8080/api/v1/health` → HTTP 200，`{"status":"UP","service":"oa","timestamp":"2026-12-23T10:49:26.777999200Z"}`
  - Task1.2：验证后已停止进程，8080 端口已释放；构建产物 `target/` 已被 `.gitignore` 排除
  - 环境：Maven Wrapper 3.9.16（wrapper 3.3.4，`JAVA_HOME=D:\Tools\Java\jdk-25.0.5.1+2` 时 `mvnw -v` 显示 Java 25.0.5.1 / Eclipse Adoptium）；系统 Node v24.15.0、npm 11.12.1、pnpm 9.15.9、Git 2.50.1、MySQL 8.0.36 运行中；Docker 未安装
- 已知风险：
  - Spring Boot 4 生态较新（Jackson 3、模块化 starter 如 `spring-boot-starter-webmvc`、Spring Security 7、JUnit 6），后续编码须以 Boot 4 官方文档 + 实测为准，不能照搬 Boot 3 教程
  - Flowable 8.0.0（2026-02 发布）与 Spring Boot 4.2.1 的兼容性需在 Task4.1 实测；若冲突，经用户批准后按规则回退 Spring Boot 4.1.4
  - Docker 未安装且 WSL 无 Linux 发行版：按用户指示到 Task1.3 时再决定方案（Task1.4 的 Compose 验证前必须落定）
  - 本机 MySQL80 为已有实例，后续接入所需账号密码须由用户提供并写入未提交的 `.env`，禁止把真实密码提交到仓库
- 下一步等待：用户批准继续 Task1.3

---

## Task1.2 执行记录（2026-12-23 18:50）

### 技术版本（实测）

| 项目 | 版本 |
| --- | --- |
| JDK | Eclipse Temurin 25.0.5.1+2 LTS（`D:\Tools\Java\jdk-25.0.5.1+2`，即全局 `JAVA_HOME`） |
| Spring Boot | 4.2.1（`spring-boot-starter-parent`） |
| Maven | Apache Maven 3.9.16（项目内 Maven Wrapper 3.3.4，only-script 模式） |
| 内嵌容器 | Apache Tomcat 11.0.30（`spring-boot-starter-webmvc` 自带） |
| 单元测试 | JUnit 6（`spring-boot-starter-test`），1/1 通过 |

### 新增文件

- `backend/pom.xml`：父工程 `com.oa:oa-parent:0.1.0-SNAPSHOT`（packaging=pom），继承 `spring-boot-starter-parent:4.2.1`，`java.version=25`，统一管理内部模块版本
- `backend/mvnw`、`backend/mvnw.cmd`、`backend/.mvn/wrapper/maven-wrapper.properties`：Maven Wrapper（固定 Maven 3.9.16）
- 6 个模块 `pom.xml`：`oa-common`、`oa-system`、`oa-workflow`、`oa-business`、`oa-collaboration`、`oa-boot`
- 5 个业务/公共模块占位 `package-info.java`：`com.oa.common` / `com.oa.system` / `com.oa.workflow` / `com.oa.business` / `com.oa.collaboration`
- `backend/oa-boot/src/main/java/com/oa/OaApplication.java`：启动类（`@SpringBootApplication`，包 `com.oa`，自动扫描 `com.oa.*`）
- `backend/oa-boot/src/main/java/com/oa/boot/controller/HealthController.java`：`GET /api/v1/health`，返回 `HealthResponse(status, service, timestamp)`
- `backend/oa-boot/src/main/resources/application.yml`：`server.port=8080`、`spring.application.name=oa`
- `backend/oa-boot/src/test/java/com/oa/boot/controller/HealthControllerTest.java`：健康检查单元测试
- 删除 6 个模块目录下的占位 `.gitkeep`

### 模块依赖关系

```text
oa-boot
 ├─ oa-common
 ├─ oa-system        → oa-common
 ├─ oa-workflow      → oa-common
 ├─ oa-business      → oa-common, oa-workflow
 └─ oa-collaboration → oa-common
```

### 构建与验证命令（PowerShell，在 `D:\Project\Java\OA\backend` 下）

```powershell
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'   # 本会话已默认指向该目录，显式声明更稳妥
.\mvnw.cmd -v
.\mvnw.cmd -B clean package
& 'D:\Tools\Java\jdk-25.0.5.1+2\bin\java.exe' -jar .\oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar
Invoke-WebRequest -Uri 'http://localhost:8080/api/v1/health' -UseBasicParsing
```

### 构建输出摘要

```text
[INFO] Reactor Summary for oa-parent 0.1.0-SNAPSHOT:
[INFO] oa-parent .......................................... SUCCESS
[INFO] oa-common .......................................... SUCCESS
[INFO] oa-system .......................................... SUCCESS
[INFO] oa-workflow ........................................ SUCCESS
[INFO] oa-business ........................................ SUCCESS
[INFO] oa-collaboration ................................... SUCCESS
[INFO] oa-boot ............................................ SUCCESS
[INFO] BUILD SUCCESS
```

启动日志摘要：

```text
:: Spring Boot ::                (v4.2.1)
Starting OaApplication v0.1.0-SNAPSHOT using Java 25.0.5.1 ...
Tomcat initialized with port 8080 (http)
Starting Servlet engine: [Apache Tomcat/11.0.30]
Tomcat started on port 8080 (http) with context path '/'
Started OaApplication in 1.574 seconds (process running for 1.96)
```

健康检查响应：

```http
GET http://localhost:8080/api/v1/health
HTTP 200
{"status":"UP","service":"oa","timestamp":"2026-12-23T10:49:26.777999200Z"}
```

---

## 环境决策记录

### 2026-12-23 技术基线升级（最终，经用户批准）

- 用户决定采用 2026-12 主流基线，替换原总纲中 2023 年的版本：
  - Java 17 → **Java 25 LTS（Eclipse Temurin 25.0.5.1+2）**，直接使用全局 `JAVA_HOME=D:\Tools\Java\jdk-25.0.5.1+2`，不额外安装 JDK
  - Spring Boot 3.2.x → **4.2.1**（Spring Framework 7 / Spring Security 7 / Jackson 3 / JUnit 6）
  - MyBatis-Plus 3.5.x → **3.5.19**（`mybatis-plus-spring-boot4-starter`）
  - Flowable 7.0.x → **8.0.0**（Spring Boot 4 / Spring Framework 7 / Jackson 3）
  - Knife4j → **5.0.0**（`knife4j-openapi3-boot4-spring-boot-starter`）
  - Maven 3.9.9 → 项目内 **Maven Wrapper 3.9.16**
  - 前端版本下限：Node 24 LTS、pnpm 9+、Vue 3.5+、Vite 8+
- 原回退规则（Spring Boot 2.7.18 + Flowable 6.8.0）作废；新回退规则：若 Task4.1 实测 Flowable 8.0.0 与 Spring Boot 4.2.1 不兼容，经用户批准后回退 Spring Boot 4.1.4 并记录。
- 之前为旧基线临时安装的便携 Temurin 17（`D:\Tools\Java\jdk-17.0.21.1+2`）已按用户要求删除；`D:\Tools\Java` 现仅保留 `jdk-25.0.5.1+2`。
- 全局环境未改动：`JAVA_HOME` 仍为 `D:\Tools\Java\jdk-25.0.5.1+2`，PATH 的 `java` 仍为 JDK 21.0.5。

### 2026-12-23 Docker 方案

- 按用户指示：暂不处理，**到 Task1.3 时再决定**（Task1.4 的 Docker Compose 验证前必须落定安装 Docker Desktop 还是用本机 MySQL80 + 手动安装 Redis/MinIO）。

---

## Task1.1 环境审计记录

审计时间：2026-12-23 18:24（Asia/Shanghai）

| 项目 | 路线图要求 | 实际检测结果 | 结论 |
| --- | --- | --- | --- |
| 操作系统 | - | Windows 11 家庭版 中文版（10.0.26200） | 可用 |
| JDK | Java 25 LTS（Temurin 25） | `JAVA_HOME`：Eclipse Temurin 25.0.5.1+2（`D:\Tools\Java\jdk-25.0.5.1+2`）；PATH `java`：JDK 21.0.5（`C:\Program Files\Java\jdk-21`） | 可用（OA 使用 JDK 25） |
| Maven | 3.9.16（项目内 Wrapper） | 全局 Apache Maven 3.9.9（`E:\Maven\apache-maven-3.9.9`）；项目使用 Maven Wrapper 3.9.16（Task1.2 已生成） | 可用 |
| Node | 24 LTS | 系统默认 v24.15.0（nvm 管理，`C:\Program Files\nodejs` / `C:\nvm4w\nodejs`，nvm 位于 `D:\nvm`）；AI 会话内 PATH 首位另有运行环境自带 v22.23.2 | 可用 |
| npm | 随 Node | 11.12.1（系统 Node v24.15.0） | 可用 |
| pnpm | 9+ | 9.15.9（Task1.1 安装，`C:\Users\XieYufeng\AppData\Roaming\npm\pnpm.cmd`） | 可用 |
| Docker | Docker Desktop / Engine + Compose | `docker` 命令不存在，无 Docker 目录与服务；WSL CLI 存在但未安装任何 Linux 发行版 | ⚠ 缺失，暂缓至 Task1.3 再决定 |
| Git | - | git 2.50.1.windows.1（`F:\Git_\Git`），credential.helper=manager | 可用 |
| MySQL | 8.0 | 本机服务 `MySQL80` 运行中，8.0.36，监听 3306；客户端 `F:\MySQL\MySQL Server 8.0\bin\mysql.exe` | 可用（凭据待提供） |
| Redis | 7 | 本机未安装，无 6379 监听 | 计划由 Docker 提供（Task1.4） |
| MinIO | 最新 | 本机未安装，无 9000 监听 | 计划由 Docker 提供（Task1.4） |
| winget | 可选 | v1.30.320 | 可用 |
| 外网 | - | GitHub API 200 / Maven Central 200 / npmmirror PONG | 可用 |

## 工具安装/变更记录

| 工具 | 命令 | 版本 | 是否需管理员 |
| --- | --- | --- | --- |
| pnpm | `C:\Program Files\nodejs\npm.cmd install -g pnpm@9`（系统 Node v24.15.0 / npm 11.12.1） | 9.15.9 | 否 |
| Temurin JDK 17（临时） | Adoptium API 下载 zip 解压到 `D:\Tools\Java` | 17.0.21.1+2 | 否，**已按用户要求删除** |
| Maven Wrapper | `backend` 下 `mvn -B -N wrapper:wrapper "-Dmaven=3.9.16" "-Dtype=only-script"`（首次 `mvnw.cmd -v` 自动下载 Maven 3.9.16 至 `C:\Users\XieYufeng\.m2\wrapper\dists`） | Wrapper 3.3.4 / Maven 3.9.16 | 否 |

暂缓项：

- **Docker Desktop**：按用户指示到 Task1.3 时再决定（安装与启用 WSL2 集成需要管理员权限，可能要求重启电脑；备选方案为使用本机 MySQL80 + 手动安装 Redis/MinIO）。

## 当前目录结构（相对 `D:\Project\Java\OA`）

```text
OA/
├─ .gitattributes
├─ .gitignore
├─ AI_EXECUTION_PROMPT.md
├─ PROJECT_SPEC_AND_ROADMAP.md
├─ backend/
│  ├─ .mvn/wrapper/maven-wrapper.properties
│  ├─ mvnw
│  ├─ mvnw.cmd
│  ├─ pom.xml                                  # oa-parent（Spring Boot 4.2.1 / Java 25）
│  ├─ oa-common/   pom.xml + src/main/java/com/oa/common/package-info.java
│  ├─ oa-system/   pom.xml + src/main/java/com/oa/system/package-info.java
│  ├─ oa-workflow/ pom.xml + src/main/java/com/oa/workflow/package-info.java
│  ├─ oa-business/ pom.xml + src/main/java/com/oa/business/package-info.java
│  ├─ oa-collaboration/ pom.xml + src/main/java/com/oa/collaboration/package-info.java
│  └─ oa-boot/     pom.xml + OaApplication / HealthController / application.yml / HealthControllerTest
├─ frontend/
│  └─ src/         design-system / layouts / views / stores / api / router（占位 .gitkeep）
├─ docs/
│  └─ PROGRESS.md
├─ deploy/         （占位 .gitkeep）
└─ scripts/        （占位 .gitkeep）
```

## 文档变更记录

- `AI_EXECUTION_PROMPT.md`：新增第三节“Git 仓库与自动提交（必须遵守）”，后续章节顺延；执行流程、报告格式、开始动作同步补充提交与推送要求；技术栈更新为 Java 25 / Spring Boot 4.2.1 / MyBatis-Plus 3.5.19 / Flowable 8.0.0。
- `PROJECT_SPEC_AND_ROADMAP.md`：文档头部登记 GitHub 仓库；第 8 节新增第 13 条自动提交规则；第 9、10 节同步自动提交要求；第 4.1/4.2 节、第 8 节第 4 条、Task1.2、Task4.1、第 12 节升级为 2026-12 基线。

## 下一步

- 下一子任务：Task1.3 创建前端 Vue3 + Vite + TS + Pinia + Router 骨架（等待用户回复“批准继续 Task1.3”后才可执行；届时同时决定 Docker 方案）