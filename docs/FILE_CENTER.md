# 文件中心与考勤 Excel 导入导出（Task7.4）

> 实现日期：2026-12-25 · Flyway `V12__init_sys_file.sql` · OpenAPI `v0.18.0`
> 后端入口：`FileCenterController`（`/api/v1/files`，4 个接口）、`AttendanceExcelController`（`/api/v1/attendance/excel`，4 个接口）
> 前端入口：`FileCenterView.vue`（`/files`，文件中心 / 考勤 Excel 双页签）
> 相关文档：`docs/API.md` §4.29 / §7.24、`docs/ER.md` §3.29、`docs/PROGRESS.md` Task7.4 执行记录

## 1. 范围与边界

本任务提供企业通用文件中心与考勤 Excel 导入导出能力：

- **文件中心**：MinIO 存储文件内容、`sys_file` 保存元数据；支持 multipart 上传（扩展名白名单 + 单文件大小上限 + 服务端生成对象键）、按数据权限分页查询（关键字/分类筛选）、按 ID 下载、逻辑删除（仅上传人本人或具备 `collaboration:file:manage` 且数据范围可见）。
- **考勤 Excel**：基于 EasyExcel 4.0.3，提供考勤导入模板下载、导入预校验（`dryRun=true` 只校验不写库）与正式导入（按用户+日期 upsert，失败行不阻断正确行）、考勤记录导出（沿用列表筛选与数据范围）、全员年假统计导出（明细 + 汇总双 Sheet）。
- **不在范围**：文件在线预览/版本管理/目录树/分享链接/回收站、断点续传/分片上传、病毒扫描；审批单发票附件与既有业务附件仍走各自业务接口；考勤 Excel 导出不含考勤审批联动；看板统计在 Task8。

## 2. 数据模型

Flyway **V12** `V12__init_sys_file.sql` 新增 `sys_file`（文件中心元数据表），文件二进制存于 MinIO 默认桶 `oa-files`（`oa.storage.minio.bucket`）：

| 列名 | 类型 | 约束/默认 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK AUTO_INCREMENT | 主键 |
| `original_name` | VARCHAR(200) | NOT NULL | 原始文件名（服务端清洗路径与控制字符） |
| `extension` | VARCHAR(16) | NOT NULL | 小写扩展名（不含点） |
| `content_type` | VARCHAR(100) | NOT NULL | 服务端按扩展名解析的 MIME 类型 |
| `size_bytes` | BIGINT UNSIGNED | NOT NULL | 文件大小（字节） |
| `sha256` | CHAR(64) | NOT NULL | 内容 SHA-256 十六进制摘要 |
| `category` | VARCHAR(16) | NOT NULL DEFAULT `GENERAL` | `GENERAL` / `CONTRACT` / `INVOICE` / `ATTENDANCE` / `OTHER` |
| `object_key` | VARCHAR(255) | NOT NULL, UNIQUE | MinIO 对象键（`file-center/{yyyy}/{MM}/{uuid}.{ext}`） |
| `uploader_id` | BIGINT UNSIGNED | NOT NULL | 上传人用户 ID（数据权限归属人列） |
| `uploader_name` | VARCHAR(64) | NOT NULL | 上传人显示名快照 |
| `dept_id` | BIGINT UNSIGNED | NOT NULL | 上传人所属部门 ID（数据权限归属部门列） |
| `dept_name` | VARCHAR(100) | NULL | 上传人所属部门名称快照 |
| `remark` | VARCHAR(200) | NULL | 备注（空白存 `NULL`） |
| `deleted` | TINYINT | NOT NULL DEFAULT 0 | 逻辑删除：0 未删除 / 1 已删除 |
| `created_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP | 上传时间 |
| `updated_at` | DATETIME | NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE | 更新时间 |

索引与约束：

- 唯一键 `uk_sys_file_object_key(object_key)`；普通索引 `idx_sys_file_uploader(uploader_id)`、`idx_sys_file_dept(dept_id)`、`idx_sys_file_category(category)`、`idx_sys_file_created(created_at)`。
- CHECK：`size_bytes` 1–104857600（100 MB 硬上限）、`category` 五类枚举、`deleted` 0/1、`sha256` 长度 64。

配置（`application.yml`）：

| 配置项 | 默认 | 说明 |
|---|---|---|
| `oa.file.max-size-mb` | `20` | 单文件大小上限（MB），允许 1–100；`FileProperties` 启动校验 |
| `oa.file.allowed-extensions` | `pdf,doc,docx,xls,xlsx,ppt,pptx,txt,md,csv,png,jpg,jpeg,webp,gif,zip` | 扩展名白名单（大小写不敏感，不含点） |
| `spring.servlet.multipart.max-file-size` / `max-request-size` | `22MB` / `26MB` | 预留 multipart 协议开销，业务层再按 `oa.file.max-size-mb` 精确限制 |
| `oa.storage.minio.*` | 沿用既有 | endpoint / access-key / secret-key / bucket（默认 `oa-files`）；`MinioFileObjectStorage` 惰性创建客户端并确保桶存在 |

## 3. 业务规则

### 3.1 文件中心

- **上传**：`multipart/form-data` 字段 `file`（必填）、`category`（可空，默认 `GENERAL`，忽略大小写）、`remark`（可空，trim 后 ≤200）。要求上传人账号启用且所属部门启用。文件非空且 ≤ `oa.file.max-size-mb`；文件名经服务端清洗（去除路径部分与控制字符，拒绝空/`.`/`..`/超 200 字符）；扩展名必须在白名单内，否则 `400/40000`；`contentType` 与 `sha256` 由服务端生成；对象键由服务端生成 `file-center/{yyyy}/{MM}/{uuid}.{ext}`，绝不接受客户端指定，避免路径穿越；先写对象再写元数据，元数据写入失败时尽力删除已上传对象并返回 `500/50000`「保存文件元数据失败，请稍后重试」。
- **分页查询**：`page` 默认 1（≥1）、`size` 默认 10（1–100）；`keyword`（≤64，匹配原始文件名/上传人/备注）与 `category` 可选；按 `created_at DESC, id DESC`；返回 `PageResult<FileView>`，`FileView` 不含 `objectKey`（不暴露存储路径）。
- **下载**：仅数据范围内可见文件可下载；不可见与不存在统一返回 `404/40400`「文件不存在」。响应为二进制流，`Content-Type` 为文件真实类型、带 `Content-Length` 与 `X-Content-Type-Options: nosniff`，**不返回 `Content-Disposition`**：浏览器 `fetch` 对携带该头的 PDF 等二进制响应会转入下载流程并挂起请求，前端通过 `fetch` 读取 Blob 后按列表中的 `originalName` 触发保存。MinIO 对象缺失（`NoSuchKey`）映射 `404/40400`「文件内容不存在」，其他对象存储异常统一 `500/50000`「文件存储服务暂不可用，请稍后重试」。
- **删除**：仅上传人本人，或具备 `collaboration:file:manage` 且目标文件处于其数据范围内可删除；否则 `403/40300`「无权删除该文件」。不可见或不存在返回 `404/40400`。先软删元数据（`deleted=1, updated_at=now`），再尽力删除 MinIO 对象；对象删除失败只记 WARN，不阻断删除结果。
- **分类**：`GENERAL`（通用）、`CONTRACT`（合同）、`INVOICE`（发票）、`ATTENDANCE`（考勤）、`OTHER`（其他）；非法分类 `400/40000`。

### 3.2 考勤 Excel

- **导入模板**：`GET /api/v1/attendance/excel/template` 返回 `.xlsx`（`Content-Disposition: attachment`，中文文件名 `考勤导入模板.xlsx`）。Sheet1「导入模板」仅表头：`员工ID、考勤日期、考勤状态、上班时间、下班时间、备注`；Sheet2「填写说明」列出 8 条填写规则。
- **导入**：`POST /api/v1/attendance/excel/import?dryRun=false`，`multipart` 字段 `file`；仅 `.xlsx`/`.xls` 且 ≤10 MB，并校验文件魔数（xlsx 为 ZIP `PK`，xls 为 OLE2）；表头必须与模板完全一致（忽略前后空白，不允许额外非空列），否则 `400/40000`；忽略全空数据行；单次数据行 >2000 返回 `400/40000`；空文件/无数据行 `400/40000`；文件内同一 `(员工ID, 考勤日期)` 重复报错并计入失败行。
- **逐行校验/写入**：员工 ID 必须为正整数；日期支持 `yyyy-MM-dd`、`yyyy/M/d`、`yyyy.M.d`、`yyyy年M月d日`、Excel 日期序列号；考勤状态支持 8 种代码或中文别名（`NORMAL 正常 / LATE 迟到 / EARLY_LEAVE 早退 / ABSENT 旷工 / LEAVE 请假 / BUSINESS_TRIP 出差 / FIELD 外勤 / REST 休息`）；时间支持 `H:mm`、`HH:mm`、`H:mm:ss`、`HH:mm:ss` 或 Excel 时间序列号；备注 ≤200 字。`dryRun=true` 仅调用 `AttendanceService.validateManualRecord` 校验；`dryRun=false` 调用 `AttendanceService.saveManualRecord` 按 `(userId, attendanceDate)` upsert，数据范围、日期不晚于今天、上下班时间先后、状态必填时间、员工/部门启用状态均与手工补录完全一致。失败行不阻断其他正确行；错误明细按 Excel 实际行号（从 1 开始，表头为第 1 行）返回，最多 200 条，超出时 `errorsTruncated=true`。
- **考勤记录导出**：`GET /api/v1/attendance/excel/records/export`，筛选参数与考勤记录分页一致（`month` 缺省当前月、`userId`、`deptId`、`status`、`keyword`），按当前用户数据范围查询；排序同列表 `attendance_date DESC, user_id ASC, id DESC`；最多导出 5000 行，超出返回 `400/40000`；单 Sheet「考勤记录」，列：序号、员工ID、员工姓名、部门、考勤日期、考勤状态（中文）、上班时间、下班时间、迟到(分钟)、早退(分钟)、工作时长(分钟)、数据来源（打卡/手工补录）、备注；文件名 `考勤记录-yyyy-MM.xlsx`。
- **年假统计导出**：`GET /api/v1/attendance/excel/annual-leave/export`，参数 `year`（2000–2100，缺省当年）、`deptId`、`keyword`；按当前用户数据范围，最多 5000 行；Sheet1「年假统计」列：员工ID、用户名、姓名、部门、年度、总额度(天)、已休(天)、审批中冻结(天)、可用(天)、是否已初始化、年假申请数、审批中、已通过、已关闭；Sheet2「汇总」列指标/数值（统计年度、员工数、已初始化人数、年假总额度、已休、审批中冻结、可用、使用率）；文件名 `年假统计-{year}.xlsx`。
- **下载响应**：Excel 接口统一返回 `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`，带 `Content-Disposition: attachment` 与 `X-Content-Type-Options: nosniff`。

## 4. 权限、数据范围与审计

| 权限标识 | 覆盖接口 |
|---|---|
| `collaboration:file:list` | `GET /api/v1/files` |
| `collaboration:file:upload` | `POST /api/v1/files` |
| `collaboration:file:download` | `GET /api/v1/files/{id}/download` |
| `collaboration:file:delete` | `DELETE /api/v1/files/{id}` |
| `collaboration:file:manage` | 删除任意数据范围内他人文件的附加条件（不单独对应接口） |
| `business:attendance:manage` | 考勤导入模板、考勤 Excel 导入、考勤记录导出 |
| `business:attendance:annual:stats` | 全员年假统计导出 |

- 文件列表/下载/删除均按 `DataScopeService` 实时范围过滤：`ALL` 全部、`SELF` 仅上传人本人（`uploader_id = 当前用户`）、`DEPT`/`DEPT_AND_CHILD` 部门范围（`dept_id IN (...)`）、`NONE` 无可见数据；无条件时快速返回空分页或 `404/40400`。`SELF/DEPT` 无可见范围（如部门列表为空）不泄露数据。
- 考勤 Excel 导入/导出同样按当前用户数据范围执行：导入目标员工越权由 `AttendanceService` 抛 `403/40300` 并计入该行失败；导出查询范围与对应列表/统计接口一致。
- 越权：缺少按钮权限由 `@PreAuthorize` 返回 `403/40300` 且不写操作日志；删除他人文件但无 `manage`（或不在范围）返回 `403/40300`；不可见/不存在下载统一 `404/40400`。
- 操作日志：上传文件（CREATE / 文件中心）、删除文件（DELETE / 文件中心）、导入考勤Excel（IMPORT / 考勤管理）、导出考勤记录（EXPORT / 考勤管理）、导出年假统计（EXPORT / 考勤管理）；列表、下载、模板下载不写日志。日志参数经切面脱敏截断。
- 未认证统一 `401/40100`；参数校验失败 `400/40001`（Bean Validation）或 `400/40000`（领域校验）；存储异常 `500/50000`。

## 5. 接口一览

完整字段/错误口径见 `docs/API.md` §4.29。

| 方法与路径 | 权限 | 说明 |
|---|---|---|
| `GET /api/v1/files?page=&size=&keyword=&category=` | `file:list` | 分页查询数据范围内文件；返回 `PageResult<FileView>`，按 `createdAt DESC, id DESC` |
| `POST /api/v1/files` | `file:upload` | multipart 上传：`file` 必填、`category` 可空默认 `GENERAL`、`remark` 可空；返回 `FileView` |
| `GET /api/v1/files/{id}/download` | `file:download` | 下载可见文件二进制流（真实 Content-Type + nosniff，无 Content-Disposition） |
| `DELETE /api/v1/files/{id}` | `file:delete`（+ 可选 `file:manage`） | 软删元数据并尽力删对象；非上传人需 `file:manage` 且在范围内 |
| `GET /api/v1/attendance/excel/template` | `attendance:manage` | 下载考勤导入模板 `.xlsx`（双 Sheet） |
| `POST /api/v1/attendance/excel/import?dryRun=false` | `attendance:manage` | multipart `file` 导入；返回 `AttendanceImportResult{dryRun,totalRows,successCount,failureCount,errorsTruncated,errors[{rowNumber,message}]}` |
| `GET /api/v1/attendance/excel/records/export` | `attendance:manage` | 按列表筛选/数据范围导出考勤记录；上限 5000 行；`考勤记录-yyyy-MM.xlsx` |
| `GET /api/v1/attendance/excel/annual-leave/export?year=&deptId=&keyword=` | `attendance:annual:stats` | 导出全员年假统计（明细+汇总双 Sheet）；上限 5000 行；`年假统计-{year}.xlsx` |

## 6. 前端页面（`FileCenterView.vue`，路由 `/files`）

- 菜单组件白名单：`files/index`、`file-center/index` → `FileCenterView.vue`；导航图标 `Files`、`FolderOpen`、`FileSpreadsheet`。页签按权限动态显示：
  - **文件中心**：具备 `collaboration:file:list`（或上传/下载/删除任一权限时可进入页面，但列表需 `list`；无任何文件权限时隐藏页签）时展示；
  - **考勤 Excel**：具备 `business:attendance:manage` 或 `business:attendance:annual:stats` 时展示。
  - 两者都无权限时显示「暂无可访问的文件功能」空态且不发起任何文件/Excel 接口请求。
- **文件中心**：Hero 区展示说明与统计；列表工具条包含关键字/分类（全部/通用/合同/发票/考勤/其他）筛选、搜索/重置、刷新、上传按钮（`upload` 权限）；空列表不渲染表格；文件表格展示文件名、分类徽标、上传人/部门、大小、上传时间、备注、操作列（下载 `download`、删除：上传人本人且具备 `delete`，或具备 `delete` + `manage`）；`FilePagination` 分页（`size=10`）。
- **上传弹窗**（`FileUploadModal.vue`）：拖拽/选择文件，前端预校验扩展名白名单与单文件大小上限（与后端 `oa.file.*` 对齐），非法文件提示并禁止提交；分类下拉、备注输入（≤200）；提交中禁用、服务端错误横幅保留表单。
- **删除弹窗**（`FileDeleteModal.vue`）：二次确认，展示文件名与「元数据软删除 + 对象删除尽力而为」说明；确认后刷新列表，当前页删空自动回退上一页。
- **下载**：`apiDownload`（`fetch` + Bearer + 401 单飞刷新重试）读取 Blob；`file-presenter.ts#triggerBlobDownload` 通过临时 `<a download>` 按 `originalName` 保存；`URL.createObjectURL` 用完 `revokeObjectURL`。
- **考勤 Excel 页签**：
  - 导入卡片：下载模板按钮、文件选择（仅接受 `.xlsx/.xls`，前端拦截非 Excel）、文件信息、两个按钮「校验（不写入）」（`dryRun=true`）与「正式导入」（`dryRun=false`）；展示汇总（总行数/成功/失败/是否截断）与错误明细表（Excel 行号 + 原因）。
  - 考勤记录导出卡片：月份、状态、关键词筛选与导出按钮，下载 `考勤记录-yyyy-MM.xlsx`。
  - 年假统计导出卡片：年份（2000–2100）、关键词筛选与导出按钮，下载 `年假统计-{year}.xlsx`。
- **响应式与暗色**：390×844 暗色模式下无页面横向溢出，文件表格在容器内横向滚动；双页签、弹窗、错误提示均使用现有设计令牌与玻璃控制层。
- **实时通知连接生命周期修复（`AppShell.vue`）**：整页跳转/刷新/进入往返缓存时监听 `pagehide` 主动 `notificationStore.stop(true)` 断开 SSE，`pageshow(persisted)` 时重新 `start()`。仅依赖 `onBeforeUnmount` 时，浏览器往返缓存中的旧文档会继续占用 HTTP/1.1 连接，多次整页跳转后同域 6 连接上限耗尽，后续列表请求被排队挂起（本次 E2E 场景 5 曾复现并定位）。

## 7. 验证口径

- 后端单元测试：`FileCenterServiceTest` **9/9**（上传校验/清洗/白名单/大小/分类/备注、对象键格式与 SHA-256、存储失败清理、分页数据范围/空范围/筛选/分页参数、下载 404 语义、删除权限与软删/对象删除容错）；`AttendanceExcelServiceTest` **10/10**（模板双 Sheet、表头/魔数/大小/类型/空文件/重复行/行数上限、dry-run/正式导入、失败行不阻断、错误截断、记录导出与年假统计导出、5000 行上限）；全量单测 **324/324 PASS**。
- 真实集成：`FileCenterHttpIT` **3/3**（上传/列表筛选/下载二进制与头/删除/权限/数据范围/非法扩展名/大小超限/404 语义/审计日志/OpenAPI `v0.18.0` 与 V12 结构契约）；全量 `*IT`（17 个测试类，真实 MySQL 8.4.13 + Redis 7.4.12 + MinIO）**91/91 PASS**。
- 前端：`pnpm type-check` 通过；`pnpm test` 26 个测试文件 **196/196 PASS**（新增 `files.spec.ts` 6 项、`file-presenter.spec.ts` 6 项、`FileCenterView.spec.ts` 8 项）；`pnpm build` 通过（`FileCenterView` 分包 JS 37.51 kB / gzip 11.82 kB）。
- 真实浏览器 E2E（`oa-boot-0.1.0-SNAPSHOT.jar` + JDK 25 + MySQL 8.4.13 + Redis 7.4.12 + MinIO + Vite 5173 + Edge headless CDP，临时 19700–19799 段 RBAC/账号/文件数据）：**61/61 PASS**、`API_CALLS=279`、pageErrors=0、consoleErrors=0、browserLogErrors=0、4xx/5xx API=0。覆盖：管理员空态/上传弹窗/前端拦截 `.exe`/选择 PDF/上传成功列表展示/下载 Blob 按原名保存；考勤模板下载/非法导入拦截/3 行预校验（2 成功 1 失败定位第 4 行非法状态）/正式导入 2 成功 1 失败/考勤记录导出/年假统计双 Sheet 导出；员工 `SELF` 隔离与仅本人删除；部门主管 `DEPT` 可见同部门三人文件、无 `manage` 不可删他人、上传考勤资料；管理员 `ALL` 可见 3 文件、390px 暗色无横向溢出、删除后计数归零；无权限访客提示卡且零文件/Excel 请求。
- E2E 排障记录：首次在下载步骤超时，定位为浏览器 `fetch` 对携带 `Content-Disposition: attachment` 的 PDF 响应触发下载流程导致请求挂起 → 文件下载接口移除 `Content-Disposition`（保留真实 Content-Type + nosniff），`FileCenterHttpIT` 同步断言该头缺省；随后场景 5 管理员列表挂起，定位为多次整页跳转后往返缓存旧文档的 SSE 通知流占满同域 6 个 HTTP/1.1 连接 → `AppShell.vue` 增加 `pagehide`/`pageshow` 生命周期处理，复测通过。

## 8. 后续衔接与已知边界

- 7 个权限（`collaboration:file:list/upload/download/delete/manage`、`business:attendance:manage/annual:stats` 与既有权限复用）无新增种子数据；菜单键 `files/index`、`file-center/index` 已在前端白名单预留，真实部署需在 Task10.2 初始化脚本下发。
- 文件中心为元数据软删除 + 对象尽力删除，不提供回收站与对象孤儿巡检；对象删除失败保留日志待后续清理。
- 文件下载不返回 `Content-Disposition`，由前端按 `originalName` 保存；如后续增加直链下载/预览，需要单独的短时令牌或预览端点，不能直接把 Bearer 接口暴露为 `<a href>`。
- 考勤 Excel 单次导入上限 2000 行、导出上限 5000 行；导入失败行不阻断正确行，不适合要求全量原子回滚的场景（需要全量回滚可先 dry-run 预校验）。
- 文件大小与白名单由 `oa.file.*` 配置；multipart 上限 22MB/26MB 需与 `oa.file.max-size-mb`（≤100）联动调整。
- E2E 验证经验：Edge headless 多次整页跳转场景需关注 SSE 连接占用；本次已通过 `pagehide` 释放连接修复，后续新增长连接功能需同样处理页面离开生命周期。