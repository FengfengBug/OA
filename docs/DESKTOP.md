# OA 桌面单 JAR 版说明（Task10.2 追加交付）

> 目标：把 OA 协同办公系统封装为一份可双击启动的 Java 桌面程序（单个可执行 JAR，内嵌前端与 Spring Boot 后端），业务数据通过 MySQL 连接存储。桌面模式不依赖 Redis、MinIO、Nginx；除 MySQL 外无需 Docker 服务即可完整运行。
> 完成日期：2026-12-26

## 1. 交付物与目录

构建产物位于仓库根目录 `release/`（已在 `.gitignore` 中忽略，不提交二进制与本机密码）：

```text
release/
├─ OA-Desktop/
│  ├─ OA-Desktop.jar                # 单 JAR（前端静态资源 + 后端 + 模板 SQL + 演示附件，约 103 MB）
│  ├─ 启动OA系统.bat                 # 双击入口（调用 launch-oa.ps1）
│  ├─ launch-oa.ps1                 # 定位 Java 25、必要时启动本机 Docker MySQL、启动 GUI
│  ├─ oa-desktop.properties         # 本机连接预配置（含本机数据库密码，禁止提交/外发）
│  ├─ oa-desktop.properties.example # 通用配置模板（数据库密码占位）
│  └─ 使用说明.txt                   # 面向使用者的操作说明
└─ OA-Desktop-通用版.zip             # 通用版压缩包（不含本机数据库密码，模板为 example）
```

本机启动方式：双击 `release\OA-Desktop\启动OA系统.bat` → 在「OA 协同办公系统 · 桌面启动器」窗口点击「启动 OA 系统」→ 自动打开浏览器。
默认演示账号：`admin`（管理员）或 `dev1`（主演示员工）；统一演示密码：`OaDemo@2026`（仅本地演示）。

## 2. 运行架构与桌面 profile

- 单 JAR 内嵌：`BOOT-INF/classes/static/` 为 `frontend/dist` Vite 构建产物；`BOOT-INF/classes/desktop/oa-full-demo.sql` 为完整演示库导出（含 Flyway + Flowable 表结构/数据）；`BOOT-INF/classes/desktop/storage/` 内置 4 个演示附件。
- 启动器：`com.oa.boot.desktop.OaDesktopLauncher`（Swing 窗口，另支持 `--desktop-auto` 无界面自动模式用于自动化验证）。
- Spring profile：`desktop`（由启动器注入 `--spring.profiles.active=desktop --oa.desktop.enabled=true` 等参数）：
  - **令牌与刷新/黑名单**：`TokenStoreService` 在 `oa.desktop.enabled=true` 时使用内存实现，不连接 Redis；刷新令牌轮换、登出拉黑均生效，重启后需重新登录。
  - **工作流并发锁与幂等**：`RedisWorkflowCommandGuard` 在桌面模式下使用内存锁 + 幂等结果缓存，审批命令仍保持任务锁/实例锁/幂等语义；服务重启后幂等缓存清空。
  - **附件存储**：`LocalFileObjectStorage` 与 `LocalExpenseInvoiceStorage`（`@Profile("desktop")`）写入本地目录；默认 `%APPDATA%\OA-Desktop\storage`，下载缺失时回退读取 JAR 内置的 4 个演示附件；原 `MinioFileObjectStorage` / `MinioExpenseInvoiceStorage` 仅在 `!desktop` 启用。
  - **Web 与静态资源**：`SecurityConfig` 放行非 `/api/**` 的静态资源与 SPA 路由，`/api/**` 仍走 JWT 鉴权；`SpaWebConfig` 将 SPA 前端路由转发到 `index.html`，排除 `/api/**`、`/v3/**`、`/webjars/**`、`/swagger-ui/**`、`/doc.html`、`/assets/**`、`/error` 与带扩展名文件。
  - **健康标识**：`/api/v1/health` 响应新增 `desktop` 布尔字段（Docker/服务端为 `false`，桌面单 JAR 为 `true`），桌面启动器据此识别已运行的桌面实例，不会把 Docker 前端误判为桌面实例。
- 数据库：普通 MySQL 8.x 连接（JDBC），Hikari 最大连接 5 / 最小空闲 2；业务数据、Flowable 数据、账号权限等全部写入 MySQL。
- 本机预配置数据库：`release/oa-desktop.properties` 指向 `127.0.0.1:3307` 的 `oa_desktop` 库（`oa` 业务账号，密码读取 `deploy/.env` 自动生成），并在 Docker MySQL 中预先创建空库 `oa_desktop` 且授权给 `oa@%`。
- 配置与数据位置：首次点击启动后保存到 `%APPDATA%\OA-Desktop\oa-desktop.properties`（含数据库密码，文件权限按当前用户隔离）；本地上传附件在 `%APPDATA%\OA-Desktop\storage`；日志在 `%APPDATA%\OA-Desktop\logs\oa-desktop.log`。JAR 同目录的 `oa-desktop.properties` 作为初始默认值；启动脚本通过 `-Doa.desktop.app-dir` 指定目录（同时兼容 `java.class.path` 回退），避免 Spring Boot 4 嵌套 JAR URI 读不到同目录配置。

## 3. 启动器行为

- **Java 版本定位**（`launch-oa.ps1`）：必须 Java 25 或更高（项目按 Java 25 编译，系统默认 Java 21 无法运行）。依次检查 `%JAVA_HOME%\bin\java.exe`、应用目录 `runtime`、`D:\Tools\Java\jdk-25.0.5.1+2`、`D:\Tools\Java\jdk-25*` 等常见 JDK 目录与 PATH；找不到时弹出中文错误提示（不会静默失败）。
- **MySQL 自动拉起**：读取 `oa-desktop.properties` 与本机 `%APPDATA%` 配置中的 `db.host/db.port`；若为 `127.0.0.1:3307` 且端口未监听，尝试通过 `D:\Tools\Docker\resources\bin\docker.exe` 启动 Docker Desktop 与 `oa-mysql` 容器并等待端口就绪（最多约 2 分钟）。其它地址/端口不干预，直接在窗口内由用户填写并「测试连接」。
- **启动流程**：窗口「测试连接」调用 `DesktopDatabase.testConnection`（可自动建库并检查目标库是否为空）；「启动 OA 系统」依次执行校验 → 生成/补齐 48 字节随机 JWT 密钥 → 创建日志目录 → 准备数据库（空库且勾选自动导入时执行内置 `oa-full-demo.sql`）→ 保存配置 → 选择端口 → 启动内嵌 Spring Boot → 自动打开浏览器并弹窗提示演示账号。
- **端口选择**：优先配置中的 `server.port`（默认 8088）；`isDesktopOaHealthy(port)` 仅在端口上是桌面单 JAR 实例（`/api/v1/health` 返回 `"desktop":true`）时复用并直接打开浏览器；若被 Docker 前端或其它桌面占用（包括 Windows 上仅监听 IPv6 回环的情况），`findFreePort` 自动切换到下一个空闲端口（8089、8090…），状态栏与成功弹窗会显示实际地址。
- **停止**：窗口关闭或「停止并退出」会弹出确认并关闭 Spring 上下文后退出进程；服务启动/停止均已在真实 GUI 上验证。
- **无界面模式**：`java -Doa.desktop.config=<绝对路径> -jar OA-Desktop.jar --desktop --desktop-auto`（需 Java 25），用于自动化冒烟与运维；启动成功输出 `[OA桌面版] READY http://localhost:<端口>`。注意 `-Doa.desktop.config` 指向的 `.properties` 文件里 Windows 路径请用正斜杠 `/`（`Properties` 会把反斜杠当转义符）；图形界面自动保存的配置已正确转义。

## 4. 配置项（`oa-desktop.properties`）

| 键 | 说明 | 默认/本机值 |
|---|---|---|
| `db.host` | MySQL 主机 | `127.0.0.1` |
| `db.port` | MySQL 端口 | 本机 `3307`（模板默认 `3306`） |
| `db.name` | 数据库名（仅字母/数字/下划线） | `oa_desktop` |
| `db.username` | MySQL 用户名 | `oa` |
| `db.password` | MySQL 密码 | 本机由 `deploy/.env` 注入，不提交 |
| `server.port` | OA 访问端口（占用时自动递增） | `8088` |
| `auto.seed` | 空库首次启动自动导入内置演示数据 | `true` |
| `jwt.secret` | HS256 密钥（至少 32 字节；留空自动生成并保存） | 本机随机 48 字节 Base64 |
| `storage.dir` | 可选，本地上传附件目录 | 默认 `%APPDATA%\OA-Desktop\storage` |

换机/其它 MySQL：启动器窗口填写主机、端口、库名、用户名、密码后点击「测试连接」或直接点击「启动 OA 系统」。若目标库不存在且账号无建库权限，会提示先由管理员执行建库与授权语句（见 `使用说明.txt` 第三节）。

## 5. 构建与打包

在仓库根目录执行：

```powershell
# 一键构建前端 + 桌面单 JAR + 组装 release/OA-Desktop 与通用版 zip
pwsh -NoProfile -File scripts\package-desktop.ps1

# 仅重新组装（复用已有 frontend/dist 与 target/oa-desktop.jar）
pwsh -NoProfile -File scripts\package-desktop.ps1 -SkipFrontend -SkipBackend
```

实现细节：
- `frontend`：`pnpm build` 生成 `frontend/dist`。
- `backend`：`.\mvnw.cmd -B -ntp -Pdesktop-package -DskipTests package`；`desktop-package` profile 设置 `<finalName>oa-desktop</finalName>` 并把 `../../frontend/dist` 作为资源打入 `static/`，产物为 `backend/oa-boot/target/oa-desktop.jar`。
- `scripts/desktop/` 为启动脚本与说明模板；`scripts/package-desktop.ps1` 负责复制模板、为 Windows PowerShell 5.1 添加 UTF-8 BOM、从 `deploy/.env` 读取数据库连接生成**仅本机** `oa-desktop.properties`，并生成去除本机密码的 `release/OA-Desktop-通用版.zip`。
- 内置 `desktop/oa-full-demo.sql` 必须用 `mysqldump --hex-blob --single-transaction --routines --triggers --no-tablespaces --default-character-set=utf8mb4` 重新导出；普通文本导出会把 Flowable `serializable` 变量二进制损坏为 `EF BF BD`，导致待办查询 500（已修复并验证）。

## 6. 验证记录（2026-12-26）

- **后端单元测试**：`.\mvnw.cmd -B -ntp test` → **352/352 PASS**（`oa-common` 8 + `oa-boot` 344，含 `HealthControllerTest`），BUILD SUCCESS。
- **桌面无界面自动化（临时库 `oa_desktop_test`）**：
  - 空库首次导入→ 74 张表、11 个用户；`/api/v1/health` 返回 `desktop:true`。
  - 11 个演示账号全部登录成功；4 个内置演示附件从 JAR classpath 回退下载全部成功；本地上传写入 `storage` 后可下载；刷新令牌轮换成功且旧 refresh 被拒；登出后 access token 返回 401；`manager_dev` 待办审批成功且同 `Idempotency-Key` 重放返回幂等结果（内存锁/幂等有效）。
  - Edge headless 真实浏览器走查 → **18/18 PASS**（`BROWSER_DEMO_OK checks=18`，0 未捕获异常/0 console.error/0 非预期 4xx/5xx）。
- **正式发布目录端到端验证**：
  - 通过 `启动OA系统.bat` → Windows PowerShell 5.1 → `javaw.exe -Doa.desktop.app-dir=... -jar OA-Desktop.jar --desktop` 启动 GUI（JDK 25）。
  - GUI 预填 `127.0.0.1:3307 / oa_desktop / oa` 与密码；点击「启动 OA 系统」时因 8088 已被 Docker 前端占用，自动改用 **8089** 并自动导入 `oa_desktop`（74 表/11 用户/4 文件）；`/api/v1/health` 返回 `"desktop":true`。
  - Edge 浏览器走查（`http://127.0.0.1:8089`）→ **18/18 PASS**；4 个内置附件下载 4/4 成功；上传测试文件落到 `%APPDATA%\OA-Desktop\storage` 并可下载（测试文件/记录已清理）；refresh + logout 黑名单 401 通过。
  - GUI 关闭窗口触发确认退出后进程退出、8089 端口释放，验证可优雅停止。
  - 修复记录：① `oa-full-demo.sql` 二进制列改为 `--hex-blob` 导出；② Spring Boot 4 嵌套 JAR URI 导致 JAR 同目录配置不生效 → 启动脚本传入 `-Doa.desktop.app-dir` 并增强 `DesktopConfig` 多候选目录查找；③ 8088 被 Docker 前端占用时原逻辑误判“已有 OA 运行”并禁用启动 → 健康接口新增 `desktop` 标记，仅复用桌面实例，否则自动切换端口；④ Windows PowerShell 5.1 下 `java -version` stderr 被 `$ErrorActionPreference='Stop'` 当终止错误导致找不到 Java 25 → 改用 `cmd /c ... 2>&1` 读取版本。

## 7. 已知边界

- 仍需可用的 MySQL 8.x 与 Java 25 运行时；没有把 MySQL/JRE 打进 JAR。
- 本机预配置依赖 Docker MySQL 容器 `oa-mysql`（端口 3307）；启动脚本可尝试自动拉起 Docker Desktop / 容器。若改用本机 MySQL 服务，在启动器窗口改填端口/账号即可（如 3306）。
- 桌面模式为单机单用户场景：令牌黑名单/工作流锁/幂等缓存都在内存中，重启后登录态失效、幂等缓存清空；不适合作为多实例集群部署。
- `release/` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 含本机数据库密码，已排除在 Git 之外；不要提交、截图或外发。
- 桌面演示库 `oa_desktop` 与 Docker 版 OA 的 `oa` 库是两套数据；Docker 版演示数据重置（`demo-seed.ps1 -Reset`）不会影响 `oa_desktop`。
- 未启动未获批的 Task10.3（`docs/DEMO.md` 演示脚本与录屏兜底）。