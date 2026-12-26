# Docker Compose 部署与演示数据指南（Task10.1 / Task10.2）

> 适用范围：在 `D:\Project\Java\OA` 通过 Docker Compose **一键构建并启动** MySQL 8.4、Redis 7.4、MinIO、Spring Boot 后端与 Nginx 前端 5 个服务，并初始化演示账号与业务数据；文末第 12 节同时说明免 Docker/Redis/MinIO 的**桌面单 JAR 版**（双击运行、MySQL 存储）。
> 验证基线：2026-12-25（Task10.1 部署）、2026-12-26（Task10.2 演示数据）；Docker Engine 29.10.2 / Docker Compose v5.8.1（Windows 11 + WSL2），全部 5 个容器 healthy，前后端、文档链路与演示数据验收实测通过。

## 1. 架构与访问入口

```text
浏览器
  │  http://localhost:8088（FRONTEND_PORT）
  ▼
oa-frontend（nginx:1.29.3-alpine）
  ├─ 静态资源 / SPA 路由回退 → /usr/share/nginx/html（Vite 构建产物）
  ├─ /api/**                 → http://backend:8080（同源反向代理，含 SSE 实时通知流）
  └─ /doc.html、/v3/api-docs、/swagger-ui、/webjars → http://backend:8080（Knife4j/OpenAPI）
                                                                │
                                                                ▼
                                                     oa-backend（Spring Boot 4.2.1 / Java 25）:8080
                                                       ├─ mysql:3306  (MySQL 8.4.13)
                                                       ├─ redis:6379  (Redis 7.4.12)
                                                       └─ minio:9000  (pgsty/minio)
```

所有容器位于同一自定义 bridge 网络 `oa_oa-net`，后端通过服务名 `mysql`、`redis`、`minio` 访问基础设施，不依赖宿主机端口；前端通过服务名 `backend` 反向代理接口。

| 服务 | 容器名 | 镜像 / 构建 | 宿主机端口（默认，可在 `.env` 修改） | 健康检查 | 持久化卷 |
|---|---|---|---|---|---|
| `mysql` | `oa-mysql` | `mysql:8.4.13` | `${MYSQL_PORT:-3307} → 3306` | `mysqladmin ping`（使用业务账号） | `mysql_data` → `/var/lib/mysql` |
| `redis` | `oa-redis` | `redis:7.4.12-alpine` | `${REDIS_PORT:-6379} → 6379` | `redis-cli ping`（带认证） | `redis_data` → `/data`（AOF） |
| `minio` | `oa-minio` | `pgsty/minio:RELEASE.2026-08-04T00-00-00Z` | `${MINIO_API_PORT:-9000} → 9000`；`${MINIO_CONSOLE_PORT:-9001} → 9001` | `curl /minio/health/live` | `minio_data` → `/data` |
| `backend` | `oa-backend` | 由 `backend/Dockerfile` 构建，镜像 `oa-backend:0.1.0` | `${BACKEND_PORT:-8080} → 8080` | `bash /dev/tcp` 请求 `/api/v1/health` 并匹配 `UP` | 无（文件对象存 MinIO） |
| `frontend` | `oa-frontend` | 由 `frontend/Dockerfile` 构建，镜像 `oa-frontend:0.1.0`，运行时 `nginx:1.29.3-alpine` | `${FRONTEND_PORT:-8088} → 80` | `wget http://127.0.0.1/healthz` 匹配 `ok` | 无 |

启动依赖顺序：`mysql` / `redis` / `minio` 全部 healthy → `backend` 启动并 healthy → `frontend` 启动并 healthy。

## 2. 访问地址（默认配置）

| 入口 | 地址 | 说明 |
|---|---|---|
| 前端页面 | http://localhost:8088 | 登录页与全部业务页面（SPA history 路由回退） |
| 前端健康检查 | http://localhost:8088/healthz | 返回纯文本 `ok` |
| 前端同源 API | http://localhost:8088/api/v1/... | 由 Nginx 代理到后端，浏览器调用无 CORS |
| 后端直连 | http://localhost:8080 | 接口调试；健康检查 `GET /api/v1/health` |
| Knife4j 文档（同源） | http://localhost:8088/doc.html | 经前端代理，免额外开放端口；OpenAPI JSON 为 `/v3/api-docs` |
| Knife4j 文档（直连） | http://localhost:8080/doc.html | 仅本机调试 |
| MinIO 控制台 | http://localhost:9001 | 账号密码为 `.env` 中 `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD` |
| MySQL | `127.0.0.1:3307` | 本机已有 MySQL80 占用 3306，故默认映射 3307 |
| Redis | `127.0.0.1:6379` | 需密码（`.env` 中 `REDIS_PASSWORD`） |

> Task10.1 首次启动时仅执行 Flyway V1–V12 建表；Task10.2 已提供演示数据初始化脚本。**当前本地环境已初始化完成**，打开 http://localhost:8088 可直接用演示账号登录（统一演示密码 `OaDemo@2026`，完整账号表、数据清单与脚本说明见第 11 节）。若在另一台机器/全新数据卷首次部署，先完成第 3 节 `docker compose up -d --build`，再按第 11 节执行 `pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset`。

## 3. 首次一键启动

前置条件：Docker Desktop 已启动（本机安装位置 `D:\Tools\Docker`，CLI 位于 `D:\Tools\Docker\resources\bin\docker.exe`；若新终端未刷新 PATH，可使用绝对路径或先把该目录加入 `PATH`）。

```powershell
# 1) 进入 deploy 目录
cd D:\Project\Java\OA\deploy

# 2) 首次创建本地环境变量文件
Copy-Item .env.example .env

# 3) 编辑 .env：把 MySQL / Redis / MinIO 密码改成自己的强密码，并生成至少 32 字节的 OA_JWT_SECRET
#    推荐生成 JWT 密钥（复制输出到 OA_JWT_SECRET）：
[Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48))

# 4) 一键构建并启动 5 个服务
docker compose up -d --build

# 5) 查看状态，等待 5 个服务全部 healthy（首次构建约 2–3 分钟）
docker compose ps
```

启动完成后访问 http://localhost:8088 。首次启动会自动完成：

1. `mysql` 初始化 `MYSQL_DATABASE`（默认 `oa`）与业务账号；`redis` 开启 AOF 与密码认证；`minio` 启动 S3 API 与控制台。
2. `oa-backend` 容器内使用 Maven Wrapper 3.9.16 + Temurin JDK 25.0.5.1+2 重新打包多模块（跳过测试），运行时切换为 Temurin JRE 25.0.5.1+2，非 root 用户 `oa` 启动；按环境变量连接 `mysql:3306`、`redis:6379`、`minio:9000`，执行 Flyway 迁移并启动 Tomcat 8080。
3. `oa-frontend` 容器内使用 Node 24.15.0 + pnpm 9.15.9 执行 `pnpm build`（`vue-tsc -b && vite build`），运行时把 `dist/` 与 `nginx.conf` 打包进 Nginx 1.29.3 镜像。
4. 前端 Nginx 关闭 `/api/` 代理缓冲并设置 3600s 读写超时，适配通知 SSE 流（`/api/v1/notifications/stream`）与文件上传/下载；`client_max_body_size 26m` 与后端上传限制对齐。

## 4. 环境变量说明（`deploy/.env.example`）

> `deploy/.env` 已被 `.gitignore` 忽略，**禁止提交真实密码或密钥**。`.env.example` 只保留占位符。密码建议使用字母、数字、下划线，避免 `$` 触发 Compose 变量插值。

| 变量 | 默认/示例 | 必填 | 说明 |
|---|---|---|---|
| `FRONTEND_PORT` | `8088` | 否 | 前端访问端口（映射容器 80） |
| `BACKEND_PORT` | `8080` | 否 | 后端直连端口（映射容器 8080） |
| `MYSQL_PORT` | `3307` | 否 | 宿主机 MySQL 端口（避免与本机 3306 冲突） |
| `MYSQL_DATABASE` | `oa` | 否 | 数据库名 |
| `MYSQL_USER` | `oa` | 否 | 业务数据库账号 |
| `MYSQL_ROOT_PASSWORD` | 占位符 | 是 | MySQL root 密码 |
| `MYSQL_PASSWORD` | 占位符 | 是 | 业务账号密码（同时注入后端 `OA_DB_PASSWORD`） |
| `REDIS_PORT` | `6379` | 否 | Redis 宿主机端口 |
| `REDIS_PASSWORD` | 占位符 | 是 | Redis 密码（`requirepass` 与后端 `OA_REDIS_PASSWORD`） |
| `MINIO_API_PORT` | `9000` | 否 | MinIO S3 API 宿主机端口 |
| `MINIO_CONSOLE_PORT` | `9001` | 否 | MinIO 控制台宿主机端口 |
| `MINIO_ROOT_USER` | `oa-minio` | 是 | MinIO 访问 Key（同时注入后端 `OA_MINIO_ACCESS_KEY`） |
| `MINIO_ROOT_PASSWORD` | 占位符 | 是 | MinIO 密钥（同时注入后端 `OA_MINIO_SECRET_KEY`） |
| `MINIO_BUCKET` | `oa-files` | 否 | 文件中心与报销发票共用桶名（后端启动后首次写入自动建桶） |
| `OA_JWT_SECRET` | 占位符 | 是 | JWT HMAC 签名密钥，至少 32 字节随机字符串；无默认值，缺失时 Compose 直接报错阻止启动 |
| `OA_JWT_ISSUER` | `oa` | 否 | JWT 签发者 |
| `OA_JWT_ACCESS_TTL` | `30m` | 否 | 访问令牌有效期 |
| `OA_JWT_REFRESH_TTL` | `7d` | 否 | 刷新令牌有效期 |
| `BACKEND_JAVA_OPTS` | `-XX:MaxRAMPercentage=75 -Duser.timezone=Asia/Shanghai` | 否 | 后端容器 JVM 参数 |
| `NPM_REGISTRY` | `https://registry.npmmirror.com` | 否 | 前端镜像内 pnpm 源（海外网络可改为 `https://registry.npmjs.org`） |

可选镜像覆盖（默认已与本地基线版本对齐，通常无需设置）：`BACKEND_JDK_IMAGE`、`BACKEND_JRE_IMAGE`、`FRONTEND_NODE_IMAGE`、`FRONTEND_NGINX_IMAGE`。

后端容器内实际注入的连接配置（由 Compose 拼接，无需在 `.env` 手写）：

- `OA_DB_URL=jdbc:mysql://mysql:3306/<MYSQL_DATABASE>?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true&rewriteBatchedStatements=true`
- `OA_REDIS_HOST=redis`、`OA_REDIS_PORT=6379`
- `OA_MINIO_ENDPOINT=http://minio:9000`

## 5. 容器化实现说明

### 5.1 后端 `backend/Dockerfile`

- 多阶段构建：`eclipse-temurin:25.0.5.1_2-jdk-noble` 构建 → `eclipse-temurin:25.0.5.1_2-jre-noble` 运行。
- 构建阶段复制后端上下文（`.dockerignore` 排除 `**/target`、日志与 IDE 文件），`sed` 修正 `mvnw` 行尾后执行 `sh ./mvnw -B -ntp -DskipTests package`，产出 `oa-boot/target/oa-boot-0.1.0-SNAPSHOT.jar`。
- 运行阶段仅复制可执行 JAR 为 `/app/app.jar`，创建非 root 用户 `oa` 运行；通过 `JAVA_OPTS` 注入 JVM 参数并 `exec java $JAVA_OPTS -jar /app/app.jar`。
- 健康检查由 Compose 执行 `bash` 访问 `/dev/tcp/127.0.0.1/8080`，发送 `GET /api/v1/health` 并匹配 `UP`；启动宽限 60s，间隔 15s，最多 20 次。

### 5.2 前端 `frontend/Dockerfile` + `frontend/nginx.conf`

- 多阶段构建：`node:24.15.0-alpine` 构建 → `nginx:1.29.3-alpine` 运行。
- 构建阶段使用 `NPM_REGISTRY` 配置 npm/pnpm 源，安装 `pnpm@9.15.9`，`pnpm install --frozen-lockfile` 后执行 `pnpm build`。
- 运行时复制 `dist/` 到 `/usr/share/nginx/html`，复制 `nginx.conf` 到 `/etc/nginx/conf.d/default.conf`。
- Nginx 关键行为：
  - `/api/` 同源代理 `http://backend:8080`；`proxy_buffering off`、`proxy_cache off`、`proxy_read_timeout/proxy_send_timeout 3600s`，保证 SSE 与文件流不被缓冲截断；透传 `Host`、`X-Real-IP`、`X-Forwarded-For`、`X-Forwarded-Proto`。
  - `/doc.html`、`/v3/api-docs/**`、`/swagger-ui/**`、`/webjars/**` 代理到后端，浏览器可经前端同源地址查看 Knife4j。
  - `/assets/` 一年缓存（Vite 文件名含哈希）；`/index.html` 不缓存；`/healthz` 返回 `ok`；其余路径 `try_files $uri $uri/ /index.html` 回退 SPA。
  - 全局安全响应头：`X-Content-Type-Options: nosniff`、`X-Frame-Options: SAMEORIGIN`、`Referrer-Policy: strict-origin-when-cross-origin`；关闭 `server_tokens`；开启 gzip。
  - `client_max_body_size 26m` 对齐后端 `max-request-size: 26MB`（单文件上限 22MB）。

## 6. 常用运维命令

均在 `D:\Project\Java\OA\deploy` 下执行：

| 场景 | 命令 |
|---|---|
| 查看状态 | `docker compose ps` |
| 查看全部日志 | `docker compose logs -f --tail=100` |
| 查看某服务日志 | `docker compose logs -f backend` / `docker compose logs -f frontend` |
| 修改代码后重建应用 | `docker compose up -d --build backend frontend` |
| 仅重启某服务 | `docker compose restart backend` |
| 停止并移除容器（保留数据卷） | `docker compose down` |
| 停止并清空全部数据（谨慎，破坏性） | `docker compose down -v` |
| 单独重建前端（改 nginx 配置后） | `docker compose build --no-cache frontend; docker compose up -d frontend` |
| 冒烟检查 | 在仓库根执行 `pwsh -NoProfile -File scripts\compose-smoke.ps1` |
| 重新生成演示数据（清空全部卷，谨慎） | 在仓库根执行 `pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset`（内部调用 `demo-reset.ps1` 后重新灌入种子） |
| 仅重置演示环境不灌数据 | 在仓库根执行 `pwsh -NoProfile -File scripts\demo-reset.ps1` |
| 验证演示数据与接口 | 在仓库根执行 `pwsh -NoProfile -File scripts\demo-verify.ps1`（通过输出 `DEMO_VERIFY_OK checks=39`） |

> `docker compose down` 不会删除命名卷 `mysql_data`、`redis_data`、`minio_data`；只有 `down -v` 才会删除数据。`scripts/demo-reset.ps1` 与 `scripts/demo-seed.ps1 -Reset` 都会执行 `docker compose down -v` 删除这三个卷后重建，仅用于本地演示/验收，**禁止用于生产或需保留数据的环境**。演示/验收如需干净环境，可在停容器后执行 `docker compose down -v`，下次启动会重新初始化数据库与迁移。

## 7. 自动化冒烟脚本（`scripts/compose-smoke.ps1`）

脚本默认检查：

1. `docker compose ps` 中 5 个服务均为 `running/healthy`；
2. 前端 `/` 返回 200 且含 `<div id="app">` 与 `/assets/` 引用，安全检查头与 `Cache-Control: no-cache` 生效；
3. SPA 路由 `/login` 直接访问回退到 `index.html`；
4. `/healthz` 返回 `ok`；
5. 经前端同源代理的 `/api/v1/health` 返回 `code=0` 且 `data.status=UP`；
6. 直连后端 `/api/v1/health` 返回 `UP`；
7. 经前端代理的 `/v3/api-docs` 返回 OpenAPI JSON、`/doc.html` 返回 Knife4j 页面；
8. 未认证访问 `/api/v1/auth/menus` 返回 HTTP 401（验证代理与 Spring Security 鉴权链路）。

参数：`-Docker <路径>`、`-FrontendPort`（默认 8088）、`-BackendPort`（默认 8080）、`-SkipDockerStatus`（只测 HTTP，不检查容器）。全部通过输出 `COMPOSE_SMOKE_OK checks=<n>` 并退出码 0，否则 `COMPOSE_SMOKE_FAILED` 且退出码 1。

## 8. Task10.1 实测验证结果（2026-12-25）

- 环境：Docker Engine 29.10.2 / Compose v5.8.1；基础镜像精确版本 `eclipse-temurin:25.0.5.1_2-jdk-noble`、`eclipse-temurin:25.0.5.1_2-jre-noble`、`node:24.15.0-alpine`、`nginx:1.29.3-alpine`。
- 构建：`cd deploy; docker compose build` 成功；后端镜像 7 模块 Maven 构建 `BUILD SUCCESS`（约 126s，含依赖下载）；前端 `pnpm install --frozen-lockfile` + `pnpm build` 成功。镜像：`oa-backend:0.1.0`、`oa-frontend:0.1.0`。
- 启动：`docker compose up -d` 成功；5 个服务均为 `running/healthy`；后端日志 `Started OaApplication in 7.88 seconds`，Flyway 连接 `jdbc:mysql://mysql:3306/oa`（MySQL 8.4）并完成迁移，无 ERROR/Exception。
- 接口实测：
  - `GET http://localhost:8088/` → 200，`Cache-Control: no-cache`，`X-Content-Type-Options: nosniff`，`X-Frame-Options: SAMEORIGIN`，`Referrer-Policy: strict-origin-when-cross-origin`；
  - `GET http://localhost:8088/login` → 200（SPA 回退到 `index.html`）；
  - `GET http://localhost:8088/healthz` → 200 `ok`；
  - `GET http://localhost:8088/api/v1/health` → 200 `{"code":0,...,"data":{"status":"UP","service":"oa",...}}`；
  - `GET http://localhost:8080/api/v1/health` → 200 `UP`；
  - `GET http://localhost:8088/v3/api-docs` → 200（OpenAPI 3.1.0 JSON，约 136 KB）；
  - `GET http://localhost:8088/doc.html` → 200（Knife4j 页面）；
  - `GET http://localhost:8088/api/v1/auth/menus`（未带令牌）→ 401 `code=40100`；
  - 静态资源 `/assets/index-*.js` → 200，`Cache-Control: max-age=31536000`。
- 真实浏览器：Edge headless 截图 `http://localhost:8088/login`，登录页（含主题切换、账号/密码输入框、登录按钮）正常渲染。
- 脚本：`pwsh -NoProfile -File scripts\compose-smoke.ps1` 全量通过（见 `docs/PROGRESS.md` Task10.1 执行记录）。
- Task10.2 补充：演示数据初始化未修改/重建后端与前端镜像（仍为 `oa-backend:0.1.0` / `oa-frontend:0.1.0`），未改动接口、OpenAPI v0.19.0 与 Flyway V12；演示数据实测结果见第 11 节。

## 9. 故障排查

| 现象 | 原因与处理 |
|---|---|
| `OA_JWT_SECRET` / `MYSQL_PASSWORD` 等变量报错 `请在 deploy/.env 中设置...` | 未创建 `deploy/.env` 或缺少必填键。按第 3 节从 `.env.example` 复制并补全；Compose 对必填变量使用 `${VAR:?}` 校验，避免带默认弱密钥启动 |
| 3306 / 3307 / 6379 / 8080 / 8088 / 9000 / 9001 端口被占用 | 本机 MySQL80 占 3306，故默认用 3307；若仍冲突，在 `.env` 调整 `MYSQL_PORT` / `REDIS_PORT` / `BACKEND_PORT` / `FRONTEND_PORT` / `MINIO_API_PORT` / `MINIO_CONSOLE_PORT` 后重新 `docker compose up -d` |
| `docker compose up` 卡在等待 `healthy` | 查看 `docker compose logs mysql`（首次初始化需 20–30s）、`docker compose logs backend`（Flyway/数据源连接）、`docker compose logs minio`；确认 Docker Desktop 所在数据盘有足够空间 |
| `frontend` 502 / Bad Gateway | 多为 `backend` 未 healthy。后端启动宽限 60s；若失败查看后端日志（常见：`.env` 密码与卷中旧密码不一致、JWT 密钥不足 32 字节）。确认 `docker compose ps` 中 backend 为 healthy 后 `docker compose restart frontend` |
| 修改 `.env` 后密码不生效 | MySQL / Redis / MinIO 的初始化账号密码只在数据卷首次初始化时写入。演示环境可 `docker compose down -v` 清空卷重来；生产请用原密码或手工改密，不要随意 `-v` |
| 登录接口 500 或 JWT 报错 | 检查 `.env` 的 `OA_JWT_SECRET` 是否至少 32 字节且改动后已重启后端（`docker compose up -d backend`）；查看 `docker compose logs backend` |
| 前端 SSE 通知断流 | 确认请求走前端同源 `/api/`（Nginx 已关闭代理缓冲、3600s 读超时）；若使用其他反向代理（如公司网关），需同样关闭缓冲并允许长连接 |
| 首次构建慢或依赖下载失败 | 构建需访问 Maven Central 与 npm 源；可更换 `NPM_REGISTRY`、配置 Docker 网络代理后重试 `docker compose build`；重复构建会复用 Docker 层缓存 |
| 查看容器内配置/进入容器 | `docker compose exec backend sh`、`docker compose exec mysql mysql -uoa -p oa`（交互输入密码，避免明文写进命令历史） |

## 10. 已知边界（Task10.1 范围）

- 本方案面向本机/单机演示部署，未配置 HTTPS/TLS、域名、反向代理网关、容器资源上限、日志轮转与集中监控；公网部署前需补充。
- MySQL（3307）、Redis（6379）、MinIO S3 API（9000）与控制台（9001）、后端（8080）均映射到宿主机 localhost 供本机调试；如需最小暴露面，可删除 `docker-compose.yml` 中对应 `ports`，仅保留前端 `8088` 入口并经 Nginx 代理。
- 容器内后端默认以 `MaxRAMPercentage=75` 运行，未针对小内存主机设置硬性 `mem_limit`；生产需按主机资源设置容器 limits。
- 演示账号与业务种子数据由 Task10.2 提供（见第 11 节），统一演示密码 `OaDemo@2026` 仅限本地演示；真实环境部署前必须改密或停用演示账号，且不要对生产库执行演示重置脚本。
- 后端 MinIO 对象下载由后端流式读取后返回（不返回预签名 URL），因此容器内地址 `http://minio:9000` 对宿主浏览器不可见也不影响业务文件下载。
- 前端构建使用 `pnpm-lock.yaml` 冻结锁文件；升级依赖后需同步更新锁文件并重建镜像。后端 Maven 依赖每次干净构建从网络拉取，构建耗时约 2 分钟；离线构建需预置本地 Maven 仓库或构建缓存。

## 11. 演示数据初始化（Task10.2）

当前环境已完成演示数据初始化：6 个部门、11 个演示账号、5 个角色、70 个菜单节点、263 条角色菜单授权、4 个 Flowable 流程定义、4 个已发布动态表单、4 篇公告、3 间会议室、4 条会议预约、4 个 MinIO 文件、209 条考勤记录、15 张业务单据与真实审批流转记录。无需重建镜像，直接通过 HTTP API 灌入。

### 11.1 脚本与执行顺序

| 文件 | 作用 |
|---|---|
| `deploy/demo-seed.sql` | 静态 RBAC 基础种子：部门 101–106、用户 201–211、角色 301–305、菜单 70 节点、`sys_role_menu` 授权 263 条（固定 ID，避开测试段 19800–19899） |
| `scripts/demo-seed.ps1` | 调用真实 HTTP API 生成动态演示数据并执行审批流；支持 `-Reset`（先重建干净数据卷）、`-BaseUrl`（默认 `http://localhost:8088`）、`-Docker`、端口参数；不加 `-Reset` 且库中已有用户时会主动拒绝并提示 |
| `scripts/demo-reset.ps1` | `docker compose down -v --remove-orphans` 清空 `mysql_data/redis_data/minio_data` 三卷，再 `docker compose up -d --no-build --wait` 重建 5 服务并等待健康，输出 `DEMO_RESET_OK health=8088` |
| `scripts/demo-verify.ps1` | 39 项 API + 数据库验收：账号/角色、权限点、菜单树、系统菜单 70 节点与员工 403、数据计数、流程/表单、单据状态与归档、数据范围、年假、待办分布、流程图节点边、看板三指标、公告/会议/考勤/文件、登录与操作日志；输出 `DEMO_VERIFY_OK checks=39` |
| `scripts/demo-assets/` | 4 个真实上传到 MinIO 的演示附件：`oa-demo-guide.md`、`attendance-leave-policy.md`、`travel-expense-categories.csv`、`weekly-report-template.md` |

在仓库根目录 `D:\Project\Java\OA` 执行（需已启动 Docker Desktop，且 5 个容器可运行；`demo-reset.ps1` 默认自动查找 Docker CLI，也可用 `-Docker` 指定）：

```powershell
# 一键清空数据卷 + 重建 5 服务 + 灌入完整演示数据（约 40–60 秒，破坏性：清空全部本地演示数据）
pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset

# 验收：API + 数据库 39 项检查
pwsh -NoProfile -File scripts\demo-verify.ps1
```

成功时分别输出 `DEMO_SEED_OK ...` 与 `DEMO_VERIFY_OK checks=39`。如果仅需要清空演示环境而不灌数据，执行 `pwsh -NoProfile -File scripts\demo-reset.ps1`（会输出 `DEMO_RESET_OK health=8088`）。在全新机器首次部署时，应先按第 3 节 `docker compose up -d --build` 启动 5 个 healthy 服务，再执行 `pwsh -NoProfile -File scripts\demo-seed.ps1`（空库可直接灌入；或直接使用 `-Reset`）。

### 11.2 演示账号表

统一演示密码：`OaDemo@2026`（仅用于本地演示；数据库中仅保存 BCrypt 哈希）。

| 账号 | 姓名 | 部门 | 角色 | 演示用途 |
|---|---|---|---|---|
| `admin` | 系统管理员 | 总经办 | ADMIN | 全公司看板、系统管理 → 权限与菜单（70 节点 / 59 权限标识） |
| `gm` | 赵启明 | 总经办 | GM | 总经理审批（待办 2 条） |
| `manager_dev` | 林晓峰 | 产品研发部 | DEPT_MANAGER | 研发部主管审批（待办 3 条） |
| `dev1` | 沈知行 | 产品研发部 | EMPLOYEE | 主演示员工（待办 0；看板/公告/预约/考勤/文件/发起申请） |
| `dev2` | 陆星野 | 产品研发部 | EMPLOYEE | 研发部员工（含请假/报销/采购单） |
| `manager_mkt` | 周婉清 | 市场运营部 | DEPT_MANAGER | 市场部主管审批（待办 1 条） |
| `mkt1` | 顾南乔 | 市场运营部 | EMPLOYEE | 市场部员工（含被驳回请假/报销） |
| `finance1` | 陈思远 | 财务部 | FINANCE | 财务审批/出纳会签（待办 1 条） |
| `finance2` | 许嘉宁 | 财务部 | FINANCE | 财务并行会签第二人（待办 1 条） |
| `hr_manager` | 孙雅婷 | 人力资源与行政部 | DEPT_MANAGER | 公告管理（含草稿）、会议室与考勤管理 |
| `hr1` | 苏念慈 | 人力资源与行政部 | EMPLOYEE | 人事行政员工 |

### 11.3 演示数据清单

- **公告 4 篇**（hr_manager 创建）：3 篇已发布（新版 OA 上线通知-置顶/重要、2027 元旦放假安排、员工考勤与年假管理办法修订说明）+ 1 篇草稿（年度总结大会暨优秀员工评选活动预告）；dev1 已读 2、未读 1。
- **会议室 3 间、预约 4 条**：云杉会议室（3F 东区 305，12 人）、青禾洽谈室（2F 西区 208，6 人）、星海多功能厅（5F 501，60 人）；3 条已预约（dev1 产品研发周会、manager_mkt 市场活动方案评审、dev2 前端架构升级评审）+ 1 条已取消（mkt1 品牌联名沟通会）。
- **文件中心 4 个文件**：`oa-demo-guide.md`（GENERAL）、`attendance-leave-policy.md`（ATTENDANCE）、`travel-expense-categories.csv`（OTHER）、`weekly-report-template.md`（OTHER，dev1 上传），均真实上传到 MinIO 且可下载。
- **考勤 209 条**：执行日所在月份 1 日至昨日工作日 × 11 名员工补录；当前 2026-12 为 19 个工作日，正常 197、迟到 5、早退 3、请假 2、出差 2，出勤率 99.04%。
- **业务单据 15 张 + 20 次真实审批操作**：请假 4（1 通过 / 2 办理中 / 1 驳回）、报销 5（2 通过 / 2 办理中 / 1 驳回）、采购 3（1 通过已归档 / 2 办理中）、用印 3（1 通过已归档 / 2 办理中）；合计通过 5、办理中 8、驳回 2。
- **流程/表单**：部署 `leaveFlow`、`expenseFlow`、`purchaseFlow`、`sealFlow`（v1）；发布 `leave_form`、`expense_form`、`purchase_form`、`seal_form`（v1，已发布）。
- **待办分布**：manager_dev=3、manager_mkt=1、finance1=1、finance2=1、gm=2，dev1/dev2=0。
- **看板（admin 全公司）**：15 个流程实例、通过率 71.43%、平均审批耗时 2 秒；报销总额 13,481.50（研发部 13,221.50 / 市场运营部 260.00），已通过 5,722.50；月度考勤记录 209 条。

### 11.4 实测验证结果（2026-12-26）

- `pwsh -NoProfile -File scripts\demo-reset.ps1` → `DEMO_RESET_OK health=8088`，5 个服务全部 healthy。
- `pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset` → `DEMO_SEED_OK depts=6 users=11 roles=5 menus=70 workflowDefs=4 forms=4 announcements=4 rooms=3 bookings=4 attendance=209 files=4 leave=4 expense=5 purchase=3 seal=3 todos: manager_dev=3, manager_mkt=1, finance1=1, finance2=1, gm=2, dev1=0, dev2=0`。
- `pwsh -NoProfile -File scripts\demo-verify.ps1` → **39/39 PASS**（`DEMO_VERIFY_OK checks=39`）。
- 真实 Edge headless 浏览器走查（1440×1000）→ **18/18 PASS**（`BROWSER_DEMO_OK checks=18`，0 未捕获异常/0 console.error/0 非预期 HTTP 4xx/5xx）：dev1 工作台/公告/会议/考勤/文件/发起申请，manager_dev 待办 3，gm 待办 2，hr_manager 公告管理（含草稿），admin 权限 59 与系统菜单 70 节点；员工访问 `/system/access` 被行级路由拦截。
- 复位机制说明：早期表级 TRUNCATE 会破坏 Flowable `FLW_RU_BATCH` schema 元数据并导致后端重启；现已改为 `docker compose down -v` 删除三个数据卷后由 Flyway 自动重新迁移 V1–V12，稳定可重复。

### 11.5 注意事项与边界

- **重置是破坏性操作**：`demo-reset.ps1` / `demo-seed.ps1 -Reset` 会清空 MySQL、Redis、MinIO 三个命名卷；仅用于本地演示，生产或需保留数据的环境禁止执行。
- **日期随执行日生成**：考勤月份、会议预约日期、请假日期与公告时间基于脚本执行日动态计算（当前为 2026-12）。跨月或到其他机器演示前，建议重新执行 `pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset` 生成当月数据，再运行 `demo-verify.ps1`；不要不加 `-Reset` 重跑（会被拒绝）。
- **演示密码公开**：`OaDemo@2026` 仅限本机演示，禁止用于公网/生产；真实环境部署前改密或停用演示账号。
- **表单 key 命名**：表单中心演示定义使用 `leave_form` / `expense_form` / `purchase_form` / `seal_form`（满足小写开头、仅小写/数字/下划线/短横线校验）；BPMN 模板与 `application.yml` 中既有 `form-key`（如 `leaveForm`）未改动，不影响流程运行；后续如需绑定需统一命名。
- **固定 ID 段**：演示种子占用部门 101–106、用户 201–211、角色 301–305、菜单 1001–1199；后续测试种子避免复用。
- 演示数据脚本不需要重建后端/前端镜像；接口与 OpenAPI v0.19.0、Flyway V12 未变。

## 12. 桌面单 JAR 版（Task10.2 追加交付，2026-12-26）

如果希望**不启动 Docker 的 Redis/MinIO/Nginx、直接双击运行一个 Java 程序**并用 MySQL 存储数据，使用桌面单 JAR 版：

- 交付目录：`release/OA-Desktop/`（双击 `启动OA系统.bat`）；完整封装压缩包：`release/OA-Desktop-通用版.zip`（不含本机密码）。
- 本地预配置：`release/OA-Desktop/oa-desktop.properties`（已在 `.gitignore` 中忽略）指向 Docker MySQL 的独立库 `oa_desktop`（`127.0.0.1:3307`，账号 `oa`，密码从 `deploy/.env` 读取）；空库首次启动自动导入内置演示数据（`admin` / `dev1`，密码 `OaDemo@2026`）。
- 运行要求：Java 25 或更高（系统 PATH 默认 Java 21 无法运行；启动脚本优先使用 `JAVA_HOME` 或 `D:\Tools\Java\jdk-25.0.5.1+2`）以及可连接的 MySQL 8.x；启动脚本会在 3307 不可达时尝试拉起本机 Docker Desktop / `oa-mysql` 容器。
- 端口：默认 8088；若 8088 已被 Docker 版前端占用，桌面启动器会自动切换到 8089 等空闲端口并在窗口显示实际地址。
- 重新构建/打包：`pwsh -NoProfile -File scripts\package-desktop.ps1`。
- 详细架构、配置项、验证结果与边界见 `docs/DESKTOP.md`；面向使用者的快速说明见 `release/OA-Desktop/使用说明.txt`（模板位于 `scripts/desktop/使用说明.txt`）。
- 注意：`release/` 与 `%APPDATA%\OA-Desktop\oa-desktop.properties` 包含本机数据库密码，不提交 Git、不对外分享；桌面库 `oa_desktop` 与 Docker 版 `oa` 库相互独立。