# 发起申请动态表单页（Task6.4：分步渐进披露向导）

> 适用范围：发起申请页面（菜单组件键 `applications/index`，路由路径由后端动态菜单下发，默认 `/applications`）。
> 本阶段在不改造后端的前提下，为四类业务申请（请假/报销/采购/用印）提供统一四步向导：`选择类型 → 填写主信息 → 明细/补充 → 确认提交`，复用 Task5.1 动态表单引擎并对 `DynamicFormRenderer` 做向后兼容增强。

## 1. 页面结构与视觉

- **Hero 概览区**：沿用现有实色渐变/令牌表面，展示标题、口径说明与 3 项指标（支持类型 4 类、填写步骤 4 步、提交保障 幂等键）。
- **主栏向导卡片**：步骤进度条（`wizard-progress-text`、`step-0..3`）+ 当前步骤标题与描述 + 表单/明细/核对区域 + 底部操作栏（上一步、下一步/确认提交按钮与提示）。
- **右侧实时摘要栏**：仅一张 `GlassSurface` 玻璃卡片（`rail-card`，桌面 sticky，不新增第二张常驻玻璃），选中类型后实时展示：
  - 申请类型、流程 key 与流程名；
  - 申请人、所属部门（来自认证态，不再发请求）；
  - 当前步骤、字段披露数（`已展示 X / N 个字段`）；
  - 关键指标：请假预计工作日 / 报销费用合计 / 采购采购合计 / 用印合同金额与份数；
  - 审批路径预览（节点列表 + 条件触发节点标记 + 说明文字）；
  - 「清空当前填写」按钮（重置当前类型表单并回到第 2 步，保留类型选择）。
  - 未选类型时展示三步流程说明与当前账号四类发起权限清单。
- **成功结果页**：提交成功后就地替换向导区域，展示申请单号、审批状态、关键指标（请假天数/报销或采购合计/合同金额）、流程名、归档编号（如有）、幂等重放标记与预计审批路径，提供「继续发起新申请」按钮。
- **主题与响应式**：全部颜色/圆角/动效走既有设计令牌；桌面双栏（主栏 + 340px 摘要栏），窄屏单栏折叠摘要栏；390px 宽度下无页面横向溢出；暗色主题沿用同一套令牌。

## 2. 权限门控

| 申请类型 | 所需按钮权限 | 对应接口 |
|---|---|---|
| 请假 | `business:leave:create` | `POST /api/v1/leave/applications` |
| 报销 | `business:expense:create` | `POST /api/v1/expenses/applications` |
| 采购 | `business:purchase:create` | `POST /api/v1/purchases/applications` |
| 用印 | `business:seal:create` | `POST /api/v1/seals/applications` |

- 无权限的类型卡片保持可见但禁用，并标注「无权限」；点击卡片会给出权限提示 Toast。
- 四类全无权限时显示 `no-permission-alert` 告警，说明需联系管理员分配对应创建权限。
- 摘要栏权限清单逐项显示「可发起 / 无权限」；提交前再次校验权限，后端仍以 `@PreAuthorize` 兜底（403 映射为中文提示）。

## 3. 四步向导与渐进披露

统一步骤框架为 4 步，第 2–4 步按申请类型替换：

| 类型 | 步骤 1 | 步骤 2 | 步骤 3 | 步骤 4 |
|---|---|---|---|---|
| 请假 | 选择类型 | 请假安排（类型、起止日期/时段） | 情况说明（事由、电话、交接说明） | 确认提交 |
| 报销 | 选择类型 | 报销信息（标题、补充说明） | 费用明细（1–50 条） | 确认提交 |
| 采购 | 选择类型 | 采购信息（标题、补充说明） | 采购明细（1–50 条） | 确认提交 |
| 用印 | 选择类型 | 用印信息（标题、印章类型、文件、份数、日期） | 金额与补充（合同金额、相对方、备注） | 确认提交 |

渐进披露分两层：

1. **步骤级披露**：`DynamicFormRenderer` 新增可选 `fieldKeys?: string[]` 与 `hideHeader?: boolean`（默认行为不变）。页面只把当前步骤的 `fieldKeys` 传给渲染器，渲染器仅渲染/校验当前步骤字段，但内部仍保留完整表单值，因此跨步骤条件可见性和完整取值不受影响；页面用 `v-show` 保持渲染器常驻，返回上一步或进入核对页不丢失输入。
2. **条件级披露**（schema `visibleWhen`）：
   - 请假 `handoverRemark`（工作交接说明）：仅在 `leaveType ∈ {ANNUAL, SICK, MARRIAGE, MATERNITY, BEREAVEMENT}` 时展示；调休、事假隐藏。隐藏时前端 payload 省略该字段。
   - 用印 `contractAmount`（涉及合同金额）：仅在 `sealType ∈ {OFFICIAL, CONTRACT, FINANCE, LEGAL}` 时展示；`HR`、`OTHER` 隐藏。
   - 用印 `counterparty`（合同相对方）：仅在 `sealType ∈ {OFFICIAL, CONTRACT}` 时展示；其余类型隐藏。
   - 隐藏字段参与 `isFieldVisible` 计算并计入「已展示字段数」；页面通过 `collectVisiblePayload` 过滤后同步 `formValues`，构造 payload 时再次按可见性省略，避免把隐藏值提交给后端。
   - 若当前步骤存在已展开的条件字段，标题右侧展示「条件字段 N 项已展开」胶囊。

## 4. 字段口径与前端校验

### 4.1 请假

- 默认值：`leaveType=ANNUAL`、`startPeriod=AM`、`endPeriod=PM`。
- 自定义校验 `validateLeaveSchedule`：结束日期不得早于开始日期、不得跨自然年、跨度 ≤92 自然日、同一天 `PM → AM` 非法、至少包含一个工作日、单次 ≤60 工作日。
- 工作日估算与后端同口径：周一至周五，AM/PM 按 0.5 天折算，同一天 AM→PM 为 1 天；用于摘要指标、核对页与审批路径预览（最终以服务端为准）。
- 审批路径预览：≤3 天为「部门负责人审批」；>3 天追加「总经理审批（条件触发）」。

### 4.2 报销

- 第 2 步为标题（必填 ≤128）与补充说明（可选 ≤500）。
- 第 3 步 `ApplicationItemsEditor` 管理费用明细：费用日期（默认当天，不得晚于当天，年份 2000–2100）、类别（`TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER`）、说明（必填 ≤200）、金额（>0、最多两位小数、单条 ≤¥1,000,000.00）、备注（可选 ≤200）。
- 明细 1–50 条；无明细或超限显示计数错误；整单合计 ≤¥9,999,999.99；逐行提交后才展示行内错误并聚焦首个错误提示；金额按“分”整数累加格式化展示。
- 审批路径预览：合计 ≤5000 仅部门负责人；>5000 追加「财务会签（条件触发）」。

### 4.3 采购

- 第 2 步为标题与补充说明，规则同报销。
- 第 3 步明细：物品名称（必填 ≤128）、规格型号（可选 ≤128）、计量单位（必填 ≤16）、数量（>0、最多两位小数、≤99999.99）、单价（>0、最多两位小数、≤¥999,999.99）、备注（可选 ≤200）。
- 行金额 = 数量 × 单价（以分计算，结果最多保留两位小数；单行 ≤¥1,000,000.00）；整单 1–50 条、合计 ≤¥9,999,999.99；实时展示每行小计与整单合计。
- 审批路径预览固定包含「财务会签（全部同意）」（后端要求至少 2 名财务会签），合计 >50000 时追加「总经理审批（条件触发）」。

### 4.4 用印

- 默认值：`sealType=CONTRACT`、`copies=1`。
- 第 2 步：标题（必填 ≤128）、印章类型（公章/合同章/财务章/法人章/人事章/其他）、用印文件名称（必填 ≤128）、用印份数（1–100）、用印日期（不得早于提交当天，年份 2000–2100）。
- 第 3 步：按印章类型渐进展示合同金额（≥0、≤¥9,999,999.99，可空）与相对方（≤128，可空），补充说明 ≤500。
- 审批路径预览固定含「财务会签（全部同意）」与「部门负责人审批」，合同金额（空按 0）>50000 时追加「总经理审批（条件触发）」。

## 5. 核对、提交、幂等与结果

- **核对页** `ApplicationReview`：顶部展示申请人/部门/类型标签，按类型渲染分组摘要（请假：请假安排/情况说明；报销/采购：主信息/明细合计；用印：用印信息/金额与补充），每段提供「修改」按钮回到对应步骤；隐藏的条件字段不进入核对摘要。底部提示提交后启动对应审批流程。
- **提交链路**：核对页「确认提交申请」→ 再次全量校验（schema + 自定义校验 + 明细校验，定位首个错误步骤）→ `buildApplicationPayload` 组装严格对齐后端 §4.20–§4.23 的请求体 → `submitApplicationApi(type, payload, key)` 携带 `Idempotency-Key`。
- **幂等策略**：以 `JSON.stringify({ type, payload })` 作为签名；同一签名失败重试复用同一把键（`web-apply-<type>-<uuid>`，≤64 位，匹配合法字符集）；内容变化后生成新键；提交成功后清空幂等状态。提交中按钮 loading 且禁止重复提交。
- **错误处理**：`submitError` 区域（`role=alert`）与 Toast 同步展示；403 提示无权限、409 提示相同申请处理中、400/422 透传后端校验信息、5xx/网络错误提示尚未确认提交；失败后保留当前核对页与全部输入，可直接修改或重试。
- **成功页**：展示 `application.applyNo`、状态中文映射（`RUNNING` → 审批中）、关键指标（请假 `totalDays`；报销/采购 `totalAmount`；用印 `contractAmount`）、流程 key/名称、`archiveNo`（如有）与幂等重放标记（`idempotentReplay ? 幂等重放 : 首次提交`）。「继续发起新申请」清空向导并回到类型选择。

## 6. 组件与文件索引

| 文件 | 说明 |
|---|---|
| `frontend/src/api/applications.ts` | `ApplicationType`、四类创建 payload、明细/摘要/提交响应类型、`createApplicationIdempotencyKey`、`submitApplicationApi` |
| `frontend/src/api/index.ts` | 导出 applications API 类型与函数 |
| `frontend/src/components/applications/application-forms.ts` | 四类 schema、步骤定义、选项常量、工作日估算/日期校验、明细校验与 payload 构造、核对摘要、审批路径预览、摘要指标、字段计数 |
| `frontend/src/components/applications/ApplicationItemsEditor.vue` | 报销/采购明细编辑器（行增删、1–50 条限制、逐行错误、实时合计与采购行小计、可访问性标签） |
| `frontend/src/components/applications/ApplicationReview.vue` | 核对摘要（分组行/明细项、修改入口、合计脚注） |
| `frontend/src/views/ApplicationStartView.vue` | 四步向导页：权限门控、类型卡片、进度条、摘要栏、表单/明细/核对/成功页、幂等提交 |
| `frontend/src/components/dynamic-form/DynamicFormRenderer.vue` | 向后兼容新增 `fieldKeys`（按步骤渲染/校验、保留完整内部值）与 `hideHeader` |
| `frontend/src/router/menuRegistry.ts` | `applications/index` 懒加载映射到 `ApplicationStartView.vue`；`forms/index` 仍映射 `DynamicFormLabView.vue` |

## 7. 关键交互约定与测试标识

- 类型卡片：`type-card-leave|expense|purchase|seal`；无权限提示：`no-permission-alert`；步骤：`step-type`、`step-0..3`、`step-heading`、`step-error`、`wizard-progress-text`。
- 动态表单字段：`[data-field="<key>"] input|select|textarea`；条件提示：`conditional-chip`。
- 明细：`items-editor`、`items-count`、`items-total`、`items-total-error`、`btn-add-item`、`btn-remove-item-{i}`、`item-row-{i}`；报销字段 `item-{i}-expenseDate|category|description|amount|remark`；采购字段 `item-{i}-itemName|specification|unit|quantity|unitPrice|remark` 与 `item-{i}-line-total`。
- 摘要栏：`rail-applicant`、`rail-step`、`rail-fields`、`rail-metric-value`、`rail-metric-hint`、`route-steps`、`route-step-submit|dept|finance|gm|end`、`route-note`。
- 核对与结果：`application-review`、`review-section-{key}`、`review-edit-{key}`、`review-total`、`submit-error`、`submit-success`、`success-apply-no`、`success-status`、`success-metric`、`success-replay`。
- 按钮：`btn-next`、`btn-prev`、`btn-submit`、`btn-new-application`、`btn-reset-form`。

## 8. 验证口径

- 类型检查：`frontend` 下 `.\node_modules\.bin\vue-tsc.CMD -b --force` 通过。
- 单元/组件测试：`.\node_modules\.bin\vitest.CMD run` → 13 个测试文件 **87/87 PASS**，新增或扩展：
  - `application-forms.spec.ts` 9 项：schema/选项/工作日折算/请假与用印校验/报销与采购明细合计及错误/用印隐藏字段裁剪/审批路径/核对摘要/字段计数。
  - `DynamicFormRenderer.spec.ts` 新增 1 项：`fieldKeys` 按步骤渲染校验、跨步骤条件字段、隐藏字段不进 payload。
  - `ApplicationStartView.spec.ts` 5 项：无权限门控、请假完整流程与条件隐藏、报销明细增删与合计、用印跨步骤条件切换、提交失败保留输入且同签名重试复用幂等键。
- 生产构建：`.\node_modules\.bin\vite.CMD build` 通过。
- 真实 E2E（MySQL 8.4.13 + Redis 7.4.12 + `oa-boot` jar + Vite + Edge headless CDP，2026-12-24）：4 类申请均真实落库并启动流程（4 条业务主表 `RUNNING` 且 `process_instance_id` 非空；报销明细 2 条、采购明细 1 条；`ACT_RE_PROCDEF=4`、`ACT_RU_TASK=4` 且首节点均为 `deptApprove`、`ACT_HI_PROCINST=4`）；请假事假 1 天、报销 ¥200.50、采购 ¥3,999.00、用印合同章切换人事章后合同金额隐藏且提交为 ¥0.00；无权限账号 4 张类型卡禁用并显示告警；390px 页面无横向溢出且表单控件铺满；暗色主题生效；全程 0 运行时异常/console error。测试数据、容器、临时后台与 Edge 已在验证后清理。

## 9. 已知边界

- 前端工作日估算按周一至周五，不含法定节假日调休，最终天数与额度冻结/审批分支以服务端 `LeaveDateCalculator` 与业务服务为准。
- 采购/用印的财务会签预览按后端默认“至少 2 名有效财务用户”口径展示；实际会签人数由后端在提交时解析启用财务用户决定。
- `DynamicFormRenderer` 的 `fieldKeys` 只改变渲染与校验范围，不改变 schema 的可见性语义；跨步骤条件字段依赖渲染器常驻（`v-show`）与内部完整值，若未来改用 `v-if` 卸载渲染器需同步调整。
- 页面不负责发票上传、申请列表/详情与审批处理，相关能力分别属于后续任务与审批中心（Task6.1–6.3）。