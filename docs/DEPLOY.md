# Docker Compose 部署指南（Task10.1）

> 适用范围：在 `D:\Project\Java\OA` 通过 Docker Compose **一键构建并启动** MySQL 8.4、Redis 7.4、MinIO、Spring Boot 后端与 Nginx 前端 5 个服务。
> 验证基线：2026-12-25，Docker Engine 29.10.2 / Docker Compose v5.8.1（Windows 11 + WSL2），全部 5 个容器 healthy，前后端与文档链路实测通过。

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

> 本阶段仅完成容器化与启动，**尚未初始化演示账号与业务数据**（Task10.2 负责）。后端启动时 Flyway 会自动执行 V1–V12 迁移并创建空表，前端可打开登录页，但登录需待 Task10.2 种子账号或手工初始化账号。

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

> `docker compose down` 不会删除命名卷 `mysql_data`、`redis_data`、`minio_data`；只有 `down -v` 才会删除数据。演示/验收如需干净环境，可在停容器后执行 `docker compose down -v`，下次启动会重新初始化数据库与迁移。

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
- 当前未包含演示账号/业务种子数据（Task10.2），因此登录页可访问但暂无可用演示账号；后端启动仅自动执行 Flyway 空表迁移。
- 后端 MinIO 对象下载由后端流式读取后返回（不返回预签名 URL），因此容器内地址 `http://minio:9000` 对宿主浏览器不可见也不影响业务文件下载。
- 前端构建使用 `pnpm-lock.yaml` 冻结锁文件；升级依赖后需同步更新锁文件并重建镜像。后端 Maven 依赖每次干净构建从网络拉取，构建耗时约 2 分钟；离线构建需预置本地 Maven 仓库或构建缓存。