# 动态表单定义与前端渲染器（Task5.1）

- 更新日期：2026-12-24
- 状态：Task5.1 已完成待审批
- 范围：`wf_form_definition` 表单定义 JSON 的存储、版本管理、严格校验与 HTTP API；前端动态表单渲染引擎、`DynamicFormRenderer` 组件与动态表单实验室页面。不包含 Task5.2 的请假业务单据与流程启动。

## 1. 总体设计

动态表单由两部分组成：

1. **表单定义（后端）**：以不可变版本保存 JSON（`schemaVersion=1`）。同一 `formKey` 每次创建产生一个新的 `DRAFT` 版本，版本号从 1 递增（上限 9999）；发布版本时将同 `formKey` 原先 `PUBLISHED` 的版本归档为 `ARCHIVED`，目标版本置为 `PUBLISHED` 并写入 `published_at`；重复发布已发布版本幂等；已归档版本可重新发布作为回滚。表结构见 `docs/ER.md` §3.13，Flyway 脚本为 `V5__init_form_definition.sql`。
2. **表单渲染（前端）**：根据规范化 schema 动态渲染 9 种控件，支持单/双列 `span`、条件可见性、运行时校验、默认值、值转换与提交 payload 生成。渲染器只消费声明式 JSON，不执行任何脚本、表达式或任意 HTML；`pattern` 只作为正则用于值校验。

表单定义是全局资源，不做数据权限过滤；访问控制由按钮权限完成，权限种子留待 Task10.2。

## 2. 权限与接口

| 权限标识 | 用途 |
| --- | --- |
| `business:form:list` | 分页列表、详情查询、按 `formKey` 查询已发布版本（只读，不写 `sys_oper_log`） |
| `business:form:create` | 创建表单定义草稿版本（写操作日志：模块 `动态表单`，操作 `创建表单定义草稿`，类型 `CREATE`） |
| `business:form:publish` | 发布指定版本 / 回滚发布历史版本（写操作日志：模块 `动态表单`，操作 `发布表单定义`，类型 `UPDATE`） |

| 方法与路径 | 说明 |
| --- | --- |
| `POST /api/v1/forms/definitions` | 创建草稿版本；请求体 `formKey`、`formName`、`description`、`schema`；返回 `FormDefinitionDetail` |
| `GET /api/v1/forms/definitions` | 分页列表；query `page`（≥1，默认 1）、`size`（1–100，默认 20）、`formKey`（精确）、`formName`（模糊）、`status`（不区分大小写）；按 `formKey` 升序、`version` 倒序、`id` 倒序；返回 `PageResult<FormDefinitionSummary>` |
| `GET /api/v1/forms/definitions/{id}` | 查询指定版本详情（含完整规范化 `schema`） |
| `GET /api/v1/forms/definitions/published/{formKey}` | 查询当前 `PUBLISHED` 版本；未发布或不存在返回 `404/40400` |
| `POST /api/v1/forms/definitions/{id}/publish` | 发布指定版本；同 `formKey` 其他 `PUBLISHED` 版本自动归档为 `ARCHIVED` |

完整请求/响应字段与错误码见 `docs/API.md` §4.19。OpenAPI 版本为 `v0.10.0`。

## 3. 表单定义 JSON 契约（schemaVersion=1）

服务端 `FormSchemaValidator` 与前端 `src/components/dynamic-form/schema.ts` 使用同一套规则。服务端写入前严格校验并规范化，输出确定性的属性顺序：根为 `schemaVersion,title?,description?,columns,submitLabel,fields`；字段为 `key,label,type,required,span,placeholder?,helpText?,defaultValue?,options?,validation?,visibleWhen?`。

### 3.1 根对象

| 属性 | 约束 |
| --- | --- |
| `schemaVersion` | 必填，必须为整数 `1` |
| `title` | 可选，trim 后 ≤128 |
| `description` | 可选，trim 后 ≤500 |
| `columns` | 可选，`1` 或 `2`，默认 `1` |
| `submitLabel` | 可选，trim 后 1–32，默认 `提交` |
| `fields` | 必填，1–60 个字段 |

根对象与字段对象均**拒绝未知属性**；整体 JSON 序列化后不得超过 65536 字节；错误消息统一以 `表单定义不合法：` 开头。

### 3.2 字段对象

| 属性 | 约束 / 默认值 |
| --- | --- |
| `key` | 必填，`^[A-Za-z][A-Za-z0-9_]{0,63}$`，同一表单内唯一 |
| `label` | 必填，trim 后 1–64 |
| `type` | 必填，`text` / `textarea` / `number` / `select` / `radio` / `checkbox` / `switch` / `date` / `datetime` |
| `required` | 可选布尔，默认 `false` |
| `span` | 可选；单列（`columns=1`）只允许 `1`；双列默认为 `textarea` 取 `2`，其余取 `1`；显式 `2` 仅允许 `columns=2` |
| `placeholder` | 可选，仅 `text/textarea/number/select/date/datetime`，trim 后 1–128 |
| `helpText` | 可选，trim 后 1–256 |
| `defaultValue` | 可选，按字段类型与 `validation` 校验（见 §3.5） |
| `options` | 仅 `select/radio/checkbox` 必填，1–50 项；每项仅 `{label,value}`，`label` trim 后 1–64，`value` 为非空字符串（≤128 且非空白）或有限数字；重复值按类型 + 值判定（字符串 `"1"` 与数字 `1` 不同） |
| `validation` | 可选，按字段类型允许的键（见 §3.4） |
| `visibleWhen` | 可选，条件可见性规则（见 §4） |

### 3.3 字段类型语义

| 类型 | 前端控件语义 |
| --- | --- |
| `text` / `textarea` | 单行 / 多行文本；支持长度与正则校验 |
| `number` | 数值输入；提交 payload 转为 number，空值允许空字符串；支持 `min/max` |
| `select` / `radio` | 单选，选项值保持 schema 中的原始类型（字符串或数字） |
| `checkbox` | 多选，值为选中选项值数组；支持 `minSelected/maxSelected` |
| `switch` | 布尔开关；`required=true` 时语义为必须开启（值为 `true`） |
| `date` | `yyyy-MM-dd`，校验为合法日历日期 |
| `datetime` | `yyyy-MM-ddTHH:mm`，校验为合法日期时间 |

### 3.4 `validation` 允许键

| 类型 | 允许键与约束 |
| --- | --- |
| 所有类型 | `message`：trim 后 ≤200，用于该字段格式/范围校验失败时的自定义提示；必填提示仍由引擎按类型自动生成 |
| `text` / `textarea` | `minLength` / `maxLength`（整数 0–5000 且 `minLength ≤ maxLength`）、`pattern`（1–256 的合法 Java/JS 正则，校验时全匹配） |
| `number` | `min` / `max`（有限数字且 `min ≤ max`） |
| `checkbox` | `minSelected` / `maxSelected`（整数 0–50 且不超过选项数量，`minSelected ≤ maxSelected`） |
| 其他类型 | 仅允许 `message` |

### 3.5 `defaultValue` 校验

- `text/textarea`：字符串，长度与 `pattern` 全匹配校验；
- `number`：有限数字，满足 `min/max`；
- `select/radio`：必须精确匹配某个选项值（按类型 + 值）；
- `checkbox`：数组，每项匹配选项值，自动去重，并满足 `minSelected/maxSelected`；
- `switch`：布尔值；
- `date` / `datetime`：字符串且为合法日期/日期时间格式。

## 4. 条件可见性 `visibleWhen`

`visibleWhen` 支持两种形态：

1. 单条规则：`{ field, operator, value? }`
2. 单层条件组：`{ logic: "all" | "any", conditions: [rule, ...] }`，最多 8 条规则，不支持嵌套条件组

规则约束：

- `field` 必须是同表单中存在的其他字段（不能引用自身，不能引用不存在的字段）；
- 支持操作符：`eq`、`ne`、`gt`、`gte`、`lt`、`lte`、`in`、`notIn`、`contains`、`notEmpty`、`empty`；
- `gt/gte/lt/lte` 的目标字段类型仅允许 `number/date/datetime`；
- `contains` 的目标字段类型仅允许 `checkbox/text/textarea`；
- `notEmpty/empty` 仅允许非 `switch` 字段，且不允许携带 `value`；
- `eq/ne/in/notIn` 不允许以 `checkbox` 字段为目标；
- `in/notIn` 的 `value` 必须为非空数组，长度 1–20；
- `value` 类型必须与目标字段匹配：`switch` 仅布尔；`number` 仅有限数字；`select/radio` 仅目标选项值；`date/datetime` 合法格式字符串；`text/textarea` 字符串 ≤2000；
- 服务端与前端均检测字段依赖环，报错形如 `visibleWhen 字段依赖存在循环: a -> b -> a`。

运行时求值语义（前端 `visibility.ts`）：

- 空值语义：`undefined`、`null`、空字符串、空数组视为“空”；
- `empty/notEmpty` 按上述空值判断；
- `eq/ne/in/notIn` 对 `number` 字段支持“输入框字符串”与“数字条件值”的等价比较（例如 `"18"` 与 `18`）；
- 组规则 `all` 要求全部满足，`any` 要求任一满足；字段无 `visibleWhen` 或组件处于 `disabled` 时仍按当前值计算。

## 5. 前端动态表单引擎

目录：`frontend/src/components/dynamic-form/`

| 文件 | 职责 |
| --- | --- |
| `types.ts` | 表单 schema、字段、选项、校验、条件规则、运行时值类型定义 |
| `schema.ts` | 与后端对齐的严格校验/规范化器（未知属性白名单、类型与兼容性检查、条件组与循环依赖、64KB 上限），提供 `parseFormSchemaText` 供 JSON 文本解析 |
| `visibility.ts` | 11 个操作符与 `all/any` 条件求值、空值语义与数字等价比较 |
| `validation.ts` | 运行时字段校验：必填按类型自动提示、隐藏字段跳过、文本长度/全匹配正则、数字范围、日期时间合法性、checkbox 数量、自定义 `validation.message` 仅用于格式/范围错误 |
| `values.ts` | 初始值（数组默认值深复制）、外部值合并、提交 payload 数值转换与隐藏字段剔除 |
| `samples.ts` | 内置示例：“员工请假申请”（双列 10 字段，含条件字段）与“设备报修申请”（单列 7 字段） |
| `DynamicFormRenderer.vue` | 通用渲染组件：9 种控件、条件字段实时显示/隐藏、错误展示与 `aria`、提交校验失败聚焦首个错误字段、重置、暴露方法 |
| `index.ts` | 组件、类型与工具的统一导出 |

### 5.1 组件接口

- **Props**：`schema`（必填）、`disabled?`、`hideSubmit?`、`submitText?`、`showReset?`；
- **Emits**：`submit(payload)`、`change(values)`、`invalid(errors)`、`reset()`；
- **Expose**：`validate()`、`reset()`、`getValues()`、`setValues(values)`；
- **行为约定**：
  - 隐藏字段保留内存输入但不参与校验，也不进入提交 payload；
  - `schema` prop 变化时自动重置运行时状态（含错误与内部值）；
  - 提交时若校验失败，不触发 `submit`，发出 `invalid` 并聚焦第一个错误字段；
  - 外部调用 `setValues` 后，`getValues` 返回合并后的当前值（默认值 + 外部值 + 用户输入）；
  - 组件只使用设计令牌，不硬编码颜色。

### 5.2 HTTP 客户端

`frontend/src/api/forms.ts` 提供：

- `listFormDefinitionsApi(query)`、`getFormDefinitionApi(id)`、`getPublishedFormDefinitionApi(formKey)`、`createFormDefinitionDraftApi(request)`、`publishFormDefinitionApi(id)`；
- 类型：`FormDefinitionSummary`、`FormDefinitionDetail`、`FormDefinitionQuery`、`FormDefinitionStatus`、`PageResult`，经 `src/api/index.ts` 聚合导出。

### 5.3 动态表单实验室页面

`frontend/src/views/DynamicFormLabView.vue` 已在 `src/router/menuRegistry.ts` 登记为 `applications/index`，并新增别名 `forms/index`（真实菜单与权限种子留待 Task10.2）。页面能力：

- 内置示例切换（请假申请 / 设备报修申请）；
- JSON 编辑与严格校验（`parseFormSchemaText`），校验通过后实时渲染；
- 实时 payload 预览、提交结果与错误展示；
- 后端 API 面板：按 `business:form:list/create/publish` 权限显示“加载已发布 / 保存草稿 / 发布当前定义”，展示权限 chip、定义元数据与状态、成功/错误消息与 Toast；
- 编辑器与代码区域使用 `data-lenis-prevent`，不劫持内部滚动；无表单权限时仍可使用本地示例体验渲染器。

## 6. 测试与验证

### 6.1 后端

- `FormSchemaValidatorTest` **11/11**：覆盖根/字段白名单、选项值与重复、校验规则、默认值、条件规则与循环依赖、64KB 限制与规范化顺序。
- `FormDefinitionServiceTest` **8/8**：创建版本递增、分页过滤排序、详情/已发布查询、发布归档与幂等、回滚发布、错误分支、上限冲突。
- `FormDefinitionHttpIT` **4/4**：真实 MySQL 8.4.13 + Redis 7.4.12 + 随机端口嵌入式 Tomcat；覆盖草稿创建与版本递增、发布/归档/回滚、失败请求不落库与失败审计、401/403/404/400 错误契约与错误消息、OpenAPI `v0.10.0`、Flyway V5、JSON 列、唯一索引与 CHECK 约束；使用 10000 段临时 RBAC 数据，测试后清理 `wf_form_definition`、`sys_oper_log`、`sys_login_log`、RBAC 与 Redis `oa:auth:*`。
- 全量单元测试与打包：`.\mvnw.cmd -B clean package` → 7 模块 BUILD SUCCESS，**147/147 PASS**（`oa-common` 5 + `oa-boot` 142，含新增 19 项）。
- 全量集成测试（`*IT`，9 个测试类）→ **54/54 PASS**（`FormDefinitionHttpIT` 4 + 既有 8 类 50，全部回归通过）。

### 6.2 前端

- 新增 devDependencies：`vitest@5.1.2`、`@vue/test-utils@2.6.0`、`happy-dom@21.0.4`；`package.json` 增加 `"test": "vitest run"`。
- `pnpm test` → 2 个测试文件 **14/14 PASS**：`dynamic-form.spec.ts` 10 项（schema 校验/规范化、条件求值、运行时校验、值转换与合并）与 `DynamicFormRenderer.spec.ts` 4 项（渲染/条件显示隐藏/校验与提交/暴露方法）。
- `pnpm type-check` 通过，无类型错误。
- `pnpm build` 通过：Vite 8.4.5 新增 `DynamicFormLabView` 懒加载分包（JS 44.10 kB / gzip 14.39 kB，CSS 16.06 kB / gzip 2.78 kB）；`dist/` 已被 `.gitignore` 忽略。

### 6.3 验证命令

```powershell
Set-Location 'D:\Project\Java\OA\backend'
$env:JAVA_HOME = 'D:\Tools\Java\jdk-25.0.5.1+2'
.\mvnw.cmd -B clean package

Set-Location 'D:\Project\Java\OA\frontend'
pnpm test
pnpm type-check
pnpm build
```

真实 MySQL/Redis 集成测试通过 `deploy/.env` 注入 `OA_DB_*`、`OA_REDIS_*`、`OA_JWT_SECRET` 并设置 `OA_RUN_MYSQL_IT=true` 后运行 `*IT`；验证后已执行 `docker compose down` 并确认端口释放。

## 7. 边界与后续衔接

- 本任务不包含表单实例数据、请假/报销业务单据、流程启动与文件上传，这些属于 Task5.2 及后续子任务。
- 修改已发布表单必须创建新版本再发布，不原地修改历史版本；当前不提供删除接口。
- 新增字段类型、校验键或条件操作符时，必须同步修改后端 `FormSchemaValidator` 与前端 `schema.ts` / `visibility.ts` / `validation.ts`，并补充两端测试，保持契约一致。
- 新增表单定义管理页、发起申请页接入真实菜单时，在 `sys_menu` 中登记路径、`component` 白名单键（`applications/index` 或 `forms/index`）和按钮权限 `business:form:*`（Task10.2 种子）。