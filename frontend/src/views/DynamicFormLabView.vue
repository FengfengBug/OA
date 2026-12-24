<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  CircleAlert,
  CircleCheck,
  ClipboardList,
  Layers3,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldCheck,
  Sparkles,
} from '@lucide/vue'
import {
  ApiError,
  createFormDefinitionDraftApi,
  getPublishedFormDefinitionApi,
  publishFormDefinitionApi,
} from '@/api'
import type {
  CreateFormDefinitionPayload,
  FormDefinitionDetail,
  FormDefinitionStatus,
} from '@/api'
import {
  DynamicFormRenderer,
  FORM_SCHEMA_SAMPLES,
  collectVisiblePayload,
  createInitialValues,
  fieldHasConditions,
  getVisibleFields,
  parseFormSchema,
  parseFormSchemaText,
} from '@/components/dynamic-form'
import type {
  FormFieldErrors,
  FormSample,
  FormSchema,
  FormValues,
} from '@/components/dynamic-form'
import { MagneticButton, useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'

const initialSample = FORM_SCHEMA_SAMPLES[0]!
const auth = useAuthStore()
const { push: pushToast } = useToast()

const activeSampleId = ref(initialSample.id)
const jsonText = ref(JSON.stringify(initialSample.schema, null, 2))
const parseErrors = ref<string[]>([])
const activeSchema = ref<FormSchema>(initialSample.schema)
const sourceLabel = ref(`内置示例 · ${initialSample.name}`)
const payloadPreview = ref<FormValues>(
  collectVisiblePayload(initialSample.schema, createInitialValues(initialSample.schema)),
)
const submitResult = ref<FormValues | null>(null)
const invalidErrors = ref<FormFieldErrors | null>(null)

const definitionKeyInput = ref('leave_apply')
const definitionNameInput = ref('员工请假申请')
const activeDefinition = ref<FormDefinitionDetail | null>(null)
const loadingPublished = ref(false)
const savingDraft = ref(false)
const publishing = ref(false)
const backendMessage = ref('')
const backendError = ref('')

const activeSample = computed(() => FORM_SCHEMA_SAMPLES.find((item) => item.id === activeSampleId.value) ?? null)

const totalFieldCount = computed(() => activeSchema.value.fields.length)
const conditionalFieldCount = computed(
  () => activeSchema.value.fields.filter((field) => fieldHasConditions(field)).length,
)
const visibleFieldCount = computed(
  () => getVisibleFields(activeSchema.value.fields, payloadPreview.value).length,
)
const jsonByteSize = computed(() => new TextEncoder().encode(jsonText.value).length)

const payloadPreviewJson = computed(() => JSON.stringify(payloadPreview.value, null, 2))
const submitResultJson = computed(() =>
  submitResult.value ? JSON.stringify(submitResult.value, null, 2) : '',
)

const statusLabels: Record<FormDefinitionStatus, string> = {
  DRAFT: '草稿',
  PUBLISHED: '已发布',
  ARCHIVED: '已归档',
}

const permissionRows = computed(() => [
  { code: 'business:form:list', label: '读取列表 / 详情 / 已发布' },
  { code: 'business:form:create', label: '创建定义草稿' },
  { code: 'business:form:publish', label: '发布定义版本' },
])

function describeError(error: unknown): string {
  if (error instanceof ApiError) {
    return error.status > 0 ? `${error.message}（HTTP ${error.status}）` : error.message
  }
  return error instanceof Error ? error.message : '操作失败，请稍后重试'
}

function formatTime(value: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString('zh-CN', { hour12: false })
}

function applySchema(schema: FormSchema, source: string) {
  activeSchema.value = schema
  sourceLabel.value = source
  parseErrors.value = []
  payloadPreview.value = collectVisiblePayload(schema, createInitialValues(schema))
  submitResult.value = null
  invalidErrors.value = null
}

function selectSample(sample: FormSample) {
  activeSampleId.value = sample.id
  jsonText.value = JSON.stringify(sample.schema, null, 2)
  applySchema(sample.schema, `内置示例 · ${sample.name}`)
}

function resetToCurrentSample() {
  const fallback = activeSample.value ?? initialSample
  selectSample(fallback)
  pushToast({
    id: 'task51-sample-reset',
    title: '已恢复内置示例',
    description: `${fallback.name} · ${fallback.summary}`,
    tone: 'info',
    duration: 3200,
  })
}

function applyJson() {
  const result = parseFormSchemaText(jsonText.value)
  if (!result.ok) {
    parseErrors.value = result.errors
    pushToast({
      id: 'task51-json-invalid',
      title: 'JSON 定义校验未通过',
      description: result.errors[0] ?? '请检查表单定义内容',
      tone: 'danger',
      duration: 4600,
    })
    return
  }
  activeSampleId.value = ''
  jsonText.value = JSON.stringify(result.schema, null, 2)
  applySchema(result.schema, 'JSON 编辑器 · 规范化结果')
  pushToast({
    id: 'task51-json-applied',
    title: '表单定义校验通过',
    description: `已渲染 ${result.schema.fields.length} 个字段 · ${result.schema.columns === 2 ? '双列' : '单列'}布局`,
    tone: 'success',
    duration: 3600,
  })
}

async function loadPublished() {
  const formKey = definitionKeyInput.value.trim()
  if (!formKey) {
    backendError.value = '请输入要加载的 formKey'
    pushToast({
      id: 'task51-load-empty-key',
      title: 'formKey 不能为空',
      description: '例如 leave_apply',
      tone: 'warning',
      duration: 3000,
    })
    return
  }
  if (loadingPublished.value) return
  loadingPublished.value = true
  backendError.value = ''
  backendMessage.value = ''
  try {
    const detail = await getPublishedFormDefinitionApi(formKey)
    const parsed = parseFormSchema(detail.schema)
    if (!parsed.ok) {
      throw new Error(`后端返回的 schema 无法通过前端校验：${parsed.errors.join('；')}`)
    }
    activeDefinition.value = detail
    activeSampleId.value = ''
    definitionKeyInput.value = detail.formKey
    definitionNameInput.value = detail.formName
    jsonText.value = JSON.stringify(parsed.schema, null, 2)
    applySchema(parsed.schema, `后端已发布 · ${detail.formKey} v${detail.version}`)
    backendMessage.value = `已加载已发布版本 v${detail.version} · ${detail.fieldCount} 个字段 · 发布时间 ${formatTime(detail.publishedAt)}`
    pushToast({
      id: 'task51-published-loaded',
      title: '已加载后端已发布表单',
      description: `${detail.formKey} · v${detail.version} · ${detail.fieldCount} 个字段`,
      tone: 'success',
      duration: 4200,
    })
  } catch (error) {
    backendError.value = describeError(error)
    pushToast({
      id: 'task51-published-error',
      title: '加载已发布表单失败',
      description: backendError.value,
      tone: 'danger',
      duration: 4600,
    })
  } finally {
    loadingPublished.value = false
  }
}

async function saveDraft() {
  const formKey = definitionKeyInput.value.trim()
  const formName = definitionNameInput.value.trim()
  if (!formKey || !formName) {
    backendError.value = 'formKey 与表单名称不能为空'
    pushToast({
      id: 'task51-draft-empty',
      title: '请填写 formKey 与表单名称',
      description: 'formKey 需以小写字母开头，仅包含小写字母、数字、下划线或连字符。',
      tone: 'warning',
      duration: 3600,
    })
    return
  }
  const parsed = parseFormSchemaText(jsonText.value)
  if (!parsed.ok) {
    parseErrors.value = parsed.errors
    backendError.value = parsed.errors[0] ?? '表单定义 JSON 不合法'
    pushToast({
      id: 'task51-draft-invalid-json',
      title: '请先修正 JSON 定义',
      description: backendError.value,
      tone: 'danger',
      duration: 4200,
    })
    return
  }
  if (savingDraft.value) return
  savingDraft.value = true
  backendError.value = ''
  backendMessage.value = ''
  try {
    const payload: CreateFormDefinitionPayload = { formKey, formName, schema: parsed.schema }
    if (parsed.schema.description) payload.description = parsed.schema.description
    const detail = await createFormDefinitionDraftApi(payload)
    activeDefinition.value = detail
    const normalized = parseFormSchema(detail.schema)
    if (normalized.ok) {
      jsonText.value = JSON.stringify(normalized.schema, null, 2)
      applySchema(normalized.schema, `后端草稿 · ${detail.formKey} v${detail.version}`)
      activeSampleId.value = ''
    }
    backendMessage.value = `草稿已保存：ID ${detail.id} · ${detail.formKey} v${detail.version}（${statusLabels[detail.status]}）`
    pushToast({
      id: 'task51-draft-saved',
      title: '表单定义草稿已创建',
      description: `ID ${detail.id} · v${detail.version} · ${detail.fieldCount} 个字段`,
      tone: 'success',
      duration: 4200,
    })
  } catch (error) {
    backendError.value = describeError(error)
    pushToast({
      id: 'task51-draft-error',
      title: '保存草稿失败',
      description: backendError.value,
      tone: 'danger',
      duration: 4600,
    })
  } finally {
    savingDraft.value = false
  }
}

async function publishCurrent() {
  const current = activeDefinition.value
  if (!current) {
    backendError.value = '请先保存草稿或加载已发布表单，获取定义 ID 后再发布'
    pushToast({
      id: 'task51-publish-no-id',
      title: '当前没有可发布的定义',
      description: '先点击「保存草稿」，再执行发布。',
      tone: 'warning',
      duration: 3600,
    })
    return
  }
  if (publishing.value) return
  publishing.value = true
  backendError.value = ''
  backendMessage.value = ''
  try {
    const detail = await publishFormDefinitionApi(current.id)
    activeDefinition.value = detail
    backendMessage.value = `已发布：ID ${detail.id} · ${detail.formKey} v${detail.version} · 发布时间 ${formatTime(detail.publishedAt)}`
    pushToast({
      id: 'task51-publish-success',
      title: '表单定义已发布',
      description: `${detail.formKey} v${detail.version} 现为当前发布版本`,
      tone: 'success',
      duration: 4200,
    })
  } catch (error) {
    backendError.value = describeError(error)
    pushToast({
      id: 'task51-publish-error',
      title: '发布表单定义失败',
      description: backendError.value,
      tone: 'danger',
      duration: 4600,
    })
  } finally {
    publishing.value = false
  }
}

function handleFormChange(payload: FormValues) {
  payloadPreview.value = payload
  submitResult.value = null
  invalidErrors.value = null
}

function handleFormSubmit(payload: FormValues) {
  payloadPreview.value = payload
  submitResult.value = payload
  invalidErrors.value = null
  pushToast({
    id: 'task51-form-submit',
    title: '动态表单提交校验通过',
    description: `payload 包含 ${Object.keys(payload).length} 个当前可见字段`,
    tone: 'success',
    duration: 4200,
  })
}

function handleFormInvalid(errors: FormFieldErrors) {
  const count = Object.keys(errors).length
  submitResult.value = null
  invalidErrors.value = errors
  pushToast({
    id: 'task51-form-invalid',
    title: '动态表单校验未通过',
    description: `共 ${count} 个可见字段需要修正`,
    tone: 'warning',
    duration: 3600,
  })
}

function handleFormReset() {
  payloadPreview.value = collectVisiblePayload(
    activeSchema.value,
    createInitialValues(activeSchema.value),
  )
  submitResult.value = null
  invalidErrors.value = null
}
</script>

<template>
  <div class="lab-page">
    <section class="lab-hero">
      <div class="lab-hero__copy">
        <span class="eyebrow">
          <Layers3 :size="15" :stroke-width="1.9" aria-hidden="true" />
          Task5.1 · 动态表单定义与前端渲染器
        </span>
        <h2>一份 JSON 定义，实时渲染可条件联动、可校验的动态表单</h2>
        <p>
          后端 <code>/api/v1/forms/definitions</code> 以严格 schema 校验与不可变版本管理保存
          <code>form_definition</code>；前端渲染器按定义动态渲染 9 种控件、11 种可见性操作符与必填/范围/正则校验，
          隐藏字段自动跳过校验且不进入提交 payload。
        </p>
        <div class="source-line">
          <span>当前来源</span>
          <strong data-testid="active-schema-source">{{ sourceLabel }}</strong>
        </div>
      </div>
      <div class="lab-hero__stats" aria-label="当前表单定义统计">
        <div class="stat">
          <span>字段总数</span>
          <strong data-testid="stat-total-fields">{{ totalFieldCount }}</strong>
        </div>
        <div class="stat">
          <span>条件字段</span>
          <strong data-testid="stat-conditional-fields">{{ conditionalFieldCount }}</strong>
        </div>
        <div class="stat">
          <span>当前可见</span>
          <strong data-testid="stat-visible-fields">{{ visibleFieldCount }}</strong>
        </div>
      </div>
    </section>

    <div class="lab-grid">
      <div class="lab-column">
        <section class="panel">
          <header class="panel__head">
            <span class="panel__icon" aria-hidden="true">
              <Sparkles :size="18" :stroke-width="1.8" />
            </span>
            <div>
              <h3>表单定义 JSON</h3>
              <p>选择内置示例或直接编辑 JSON，点击「校验并渲染」后由前端规范化并刷新右侧表单。</p>
            </div>
          </header>

          <div class="sample-tabs" role="tablist" aria-label="内置表单示例">
            <button
              v-for="sample in FORM_SCHEMA_SAMPLES"
              :key="sample.id"
              type="button"
              role="tab"
              class="sample-tab"
              :class="{ 'is-active': activeSampleId === sample.id }"
              :aria-selected="activeSampleId === sample.id"
              :data-testid="`sample-${sample.id}`"
              @click="selectSample(sample)"
            >
              <strong>{{ sample.name }}</strong>
              <small>{{ sample.summary }}</small>
            </button>
          </div>

          <textarea
            v-model="jsonText"
            class="json-editor"
            spellcheck="false"
            autocomplete="off"
            aria-label="表单定义 JSON 编辑器"
            data-testid="schema-json-editor"
            data-lenis-prevent
          ></textarea>

          <div class="editor-toolbar">
            <span class="byte-count" :class="{ 'is-over': jsonByteSize > 65536 }">
              {{ jsonByteSize }} / 65536 字节
            </span>
            <div class="editor-actions">
              <MagneticButton
                data-testid="btn-apply-json"
                :magnetic="false"
                @click="applyJson"
              >
                <Send :size="16" :stroke-width="1.8" aria-hidden="true" />
                校验并渲染
              </MagneticButton>
              <MagneticButton
                variant="secondary"
                :magnetic="false"
                data-testid="btn-reset-sample"
                @click="resetToCurrentSample"
              >
                <RotateCcw :size="16" :stroke-width="1.8" aria-hidden="true" />
                恢复当前示例
              </MagneticButton>
            </div>
          </div>

          <div v-if="parseErrors.length > 0" class="inline-alert is-error" role="alert" data-testid="schema-parse-errors">
            <CircleAlert :size="16" :stroke-width="1.9" aria-hidden="true" />
            <ul>
              <li v-for="(message, index) in parseErrors" :key="index">{{ message }}</li>
            </ul>
          </div>
        </section>

        <section class="panel">
          <header class="panel__head">
            <span class="panel__icon" aria-hidden="true">
              <ShieldCheck :size="18" :stroke-width="1.8" />
            </span>
            <div>
              <h3>后端表单定义 API</h3>
              <p>保存草稿、发布版本与读取已发布定义均调用真实后端接口，并受权限标识保护。</p>
            </div>
          </header>

          <div class="permission-strip" aria-label="当前账号表单权限">
            <span class="permission-strip__label">权限</span>
            <span
              v-for="row in permissionRows"
              :key="row.code"
              class="perm-chip"
              :class="{ 'is-granted': auth.hasPermission(row.code) }"
              :title="row.label"
            >
              {{ auth.hasPermission(row.code) ? '已授权' : '未授权' }} · {{ row.code }}
            </span>
          </div>

          <div class="backend-form">
            <label class="backend-field">
              <span>formKey</span>
              <input
                v-model="definitionKeyInput"
                class="text-input"
                type="text"
                placeholder="例如 leave_apply"
                autocomplete="off"
                data-testid="input-form-key"
              />
            </label>
            <label class="backend-field">
              <span>表单名称</span>
              <input
                v-model="definitionNameInput"
                class="text-input"
                type="text"
                placeholder="例如 员工请假申请"
                autocomplete="off"
                data-testid="input-form-name"
              />
            </label>
          </div>

          <div class="backend-actions">
            <MagneticButton
              v-permission="'business:form:list'"
              variant="secondary"
              :magnetic="false"
              :loading="loadingPublished"
              :disabled="loadingPublished"
              data-testid="btn-load-published"
              @click="loadPublished"
            >
              <RefreshCw :size="16" :stroke-width="1.8" aria-hidden="true" />
              加载已发布
            </MagneticButton>
            <MagneticButton
              v-permission="'business:form:create'"
              variant="secondary"
              :magnetic="false"
              :loading="savingDraft"
              :disabled="savingDraft"
              data-testid="btn-save-draft"
              @click="saveDraft"
            >
              <ClipboardList :size="16" :stroke-width="1.8" aria-hidden="true" />
              保存草稿
            </MagneticButton>
            <MagneticButton
              v-permission="'business:form:publish'"
              :magnetic="false"
              :loading="publishing"
              :disabled="publishing || !activeDefinition"
              data-testid="btn-publish-definition"
              @click="publishCurrent"
            >
              <CircleCheck :size="16" :stroke-width="1.8" aria-hidden="true" />
              发布当前定义
            </MagneticButton>
          </div>

          <p v-if="!auth.hasAnyPermission(['business:form:list', 'business:form:create', 'business:form:publish'])" class="backend-note">
            当前账号没有表单定义管理权限，仍可使用上方内置示例与 JSON 编辑器体验动态表单渲染器。
          </p>

          <div v-if="backendError" class="inline-alert is-error" role="alert" data-testid="backend-error">
            <CircleAlert :size="16" :stroke-width="1.9" aria-hidden="true" />
            <span>{{ backendError }}</span>
          </div>
          <p v-else-if="backendMessage" class="inline-alert is-success" role="status" data-testid="backend-message">
            <CircleCheck :size="16" :stroke-width="1.9" aria-hidden="true" />
            <span>{{ backendMessage }}</span>
          </p>

          <dl v-if="activeDefinition" class="definition-meta" data-testid="definition-meta">
            <div>
              <dt>定义 ID</dt>
              <dd>{{ activeDefinition.id }}</dd>
            </div>
            <div>
              <dt>formKey</dt>
              <dd>{{ activeDefinition.formKey }}</dd>
            </div>
            <div>
              <dt>版本</dt>
              <dd>v{{ activeDefinition.version }}</dd>
            </div>
            <div>
              <dt>状态</dt>
              <dd>
                <span class="status-pill" :class="`is-${activeDefinition.status.toLowerCase()}`">
                  {{ statusLabels[activeDefinition.status] }} · {{ activeDefinition.status }}
                </span>
              </dd>
            </div>
            <div>
              <dt>字段数</dt>
              <dd>{{ activeDefinition.fieldCount }}</dd>
            </div>
            <div>
              <dt>发布时间</dt>
              <dd>{{ formatTime(activeDefinition.publishedAt) }}</dd>
            </div>
          </dl>
          <p v-else class="backend-note">
            尚未关联后端定义：保存草稿后将获得定义 ID，再点击「发布当前定义」；已有已发布表单时可输入
            <code>formKey</code> 直接加载。
          </p>
        </section>
      </div>

      <div class="lab-column">
        <section class="panel panel--renderer">
          <header class="panel__head">
            <span class="panel__icon" aria-hidden="true">
              <Layers3 :size="18" :stroke-width="1.8" />
            </span>
            <div>
              <h3>实时渲染预览</h3>
              <p>
                由 <code>DynamicFormRenderer</code> 根据规范化 schema 渲染；修改字段值会实时更新条件可见性与
                payload 预览。
              </p>
            </div>
          </header>

          <div class="renderer-surface">
            <DynamicFormRenderer
              :schema="activeSchema"
              show-reset
              @change="handleFormChange"
              @submit="handleFormSubmit"
              @invalid="handleFormInvalid"
              @reset="handleFormReset"
            />
          </div>
        </section>

        <section class="panel">
          <header class="panel__head">
            <span class="panel__icon" aria-hidden="true">
              <Send :size="18" :stroke-width="1.8" />
            </span>
            <div>
              <h3>提交 payload 预览</h3>
              <p>仅包含当前可见字段；隐藏字段即使保留过输入也不会进入提交结果。</p>
            </div>
          </header>

          <pre class="code-block" data-lenis-prevent data-testid="payload-preview">{{ payloadPreviewJson }}</pre>

          <div v-if="submitResult" class="inline-alert is-success" role="status" data-testid="submit-success">
            <CircleCheck :size="16" :stroke-width="1.9" aria-hidden="true" />
            <div>
              <strong>校验通过，已生成提交 payload</strong>
              <pre class="code-block code-block--compact">{{ submitResultJson }}</pre>
            </div>
          </div>
          <div v-else-if="invalidErrors" class="inline-alert is-error" role="alert" data-testid="submit-invalid">
            <CircleAlert :size="16" :stroke-width="1.9" aria-hidden="true" />
            <div>
              <strong>校验未通过，请修正以下字段：</strong>
              <ul>
                <li v-for="(message, key) in invalidErrors" :key="key">
                  <code>{{ key }}</code>：{{ message }}
                </li>
              </ul>
            </div>
          </div>
          <p v-else class="backend-note">
            填写上方表单并点击提交按钮，可在此查看校验结果与最终 payload；条件字段会随输入即时显示或隐藏。
          </p>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.lab-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
}

.lab-hero {
  display: flex;
  justify-content: space-between;
  gap: var(--space-6);
  padding: var(--space-7) var(--space-8);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  box-shadow: var(--shadow-xs);
}

.lab-hero__copy {
  min-width: 0;
  max-width: 780px;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border: 1px solid var(--border-accent);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
}

.lab-hero h2 {
  margin: var(--space-4) 0 var(--space-3);
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tighter);
  line-height: var(--line-height-tight);
  color: var(--text-primary);
}

.lab-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.lab-hero code,
.panel code {
  padding: 1px 6px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
}

.source-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: var(--space-4);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.source-line strong {
  padding: 4px 10px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-weight: var(--font-weight-semibold);
}

.lab-hero__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(86px, 1fr));
  gap: var(--space-3);
  flex: none;
  align-self: center;
}

.stat {
  min-width: 92px;
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  text-align: center;
}

.stat span {
  display: block;
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
  letter-spacing: var(--letter-spacing-wide);
}

.stat strong {
  display: block;
  margin-top: 6px;
  font-family: var(--font-display);
  font-size: var(--font-size-2xl);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
  font-variant-numeric: tabular-nums;
}

.lab-grid {
  display: grid;
  grid-template-columns: minmax(0, 0.95fr) minmax(0, 1.05fr);
  gap: var(--space-5);
  align-items: start;
}

.lab-column {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  min-width: 0;
}

.panel {
  min-width: 0;
  padding: var(--space-6);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-card);
  background: var(--surface-card);
  box-shadow: var(--shadow-xs);
}

.panel__head {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  margin-bottom: var(--space-5);
}

.panel__icon {
  width: 38px;
  height: 38px;
  flex: none;
  display: grid;
  place-items: center;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--accent-blue-ink);
}

.panel__head h3 {
  margin: 0 0 4px;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-tight);
  color: var(--text-primary);
}

.panel__head p {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-normal);
}

.sample-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: var(--space-4);
}

.sample-tab {
  appearance: none;
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 3px;
  padding: 9px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  transition: var(--transition-colors);
}

.sample-tab:hover {
  background: var(--surface-control-hover);
  border-color: var(--border-default);
}

.sample-tab.is-active {
  background: var(--accent-blue-soft);
  border-color: var(--border-accent);
  color: var(--accent-blue-ink);
}

.sample-tab strong {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.sample-tab small {
  font-size: 10px;
  color: var(--text-tertiary);
  line-height: 1.4;
}

.sample-tab.is-active small {
  color: var(--accent-blue-ink);
}

.sample-tab:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.json-editor {
  display: block;
  width: 100%;
  min-height: 420px;
  box-sizing: border-box;
  padding: var(--space-4);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--bg-inset);
  color: var(--text-primary);
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1.65;
  resize: vertical;
  tab-size: 2;
  transition: var(--transition-colors);
}

.json-editor:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
  border-color: var(--border-accent);
}

.editor-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-top: var(--space-4);
}

.byte-count {
  font-family: var(--font-mono);
  font-size: var(--font-size-xs);
  color: var(--text-tertiary);
}

.byte-count.is-over {
  color: var(--danger-ink);
  font-weight: var(--font-weight-semibold);
}

.editor-actions,
.backend-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
}

.editor-actions {
  margin-left: auto;
}

.inline-alert {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: var(--space-4);
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.inline-alert.is-error {
  border-color: var(--danger);
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.inline-alert.is-success {
  border-color: var(--success);
  background: var(--success-soft);
  color: var(--success-ink);
}

.inline-alert svg {
  flex: none;
  margin-top: 2px;
}

.inline-alert span,
.inline-alert p {
  margin: 0;
  color: inherit;
}

.inline-alert ul {
  margin: 0;
  padding-left: 18px;
}

.inline-alert strong {
  display: block;
  margin-bottom: 4px;
  font-weight: var(--font-weight-semibold);
}

.permission-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: var(--space-4);
}

.permission-strip__label {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.perm-chip {
  padding: 3px 8px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: 10px;
  line-height: 1.5;
}

.perm-chip.is-granted {
  border-color: transparent;
  background: var(--success-soft);
  color: var(--success-ink);
}

.backend-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.backend-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.text-input {
  width: 100%;
  box-sizing: border-box;
  padding: 9px 11px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: inherit;
  font-size: var(--font-size-base);
  transition: var(--transition-colors);
}

.text-input::placeholder {
  color: var(--text-quaternary);
}

.text-input:hover {
  background: var(--surface-control-hover);
}

.text-input:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
  border-color: var(--border-accent);
}

.backend-note {
  margin: var(--space-4) 0 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.definition-meta {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--space-3);
  margin: var(--space-5) 0 0;
}

.definition-meta > div {
  min-width: 0;
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
}

.definition-meta dt {
  margin-bottom: 4px;
  font-size: 10px;
  letter-spacing: var(--letter-spacing-wide);
  color: var(--text-tertiary);
}

.definition-meta dd {
  margin: 0;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  color: var(--text-primary);
  word-break: break-word;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: var(--font-weight-semibold);
  line-height: 1.5;
}

.status-pill.is-draft {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.status-pill.is-published {
  background: var(--success-soft);
  color: var(--success-ink);
}

.status-pill.is-archived {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.renderer-surface {
  padding: var(--space-5);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-content);
}

.code-block {
  margin: 0;
  max-height: 280px;
  overflow: auto;
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-sm);
  background: var(--bg-inset);
  color: var(--text-secondary);
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
}

.code-block--compact {
  margin-top: 8px;
  max-height: 200px;
  background: var(--surface-content);
}

@media (max-width: 1120px) {
  .lab-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .lab-hero {
    flex-direction: column;
  }

  .lab-hero__stats {
    align-self: stretch;
  }
}

@media (max-width: 680px) {
  .lab-hero {
    padding: var(--space-5);
  }

  .panel {
    padding: var(--space-5);
  }

  .backend-form,
  .definition-meta {
    grid-template-columns: minmax(0, 1fr);
  }

  .renderer-surface {
    padding: var(--space-4);
  }
}
</style>