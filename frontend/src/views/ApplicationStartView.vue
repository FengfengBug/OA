<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'
import type { Component } from 'vue'
import {
  CalendarDays,
  Check,
  ChevronLeft,
  ChevronRight,
  CircleAlert,
  CircleCheck,
  Info,
  LockKeyhole,
  Plus,
  ReceiptText,
  RotateCcw,
  Route,
  Send,
  ShoppingCart,
  Sparkles,
  Stamp,
} from '@lucide/vue'
import { ApiError, createApplicationIdempotencyKey, submitApplicationApi } from '@/api'
import type { ApplicationSubmitResponse, ApplicationType } from '@/api'
import {
  DynamicFormRenderer,
  collectVisiblePayload,
  createInitialValues,
  isFieldVisible,
  validateForm,
} from '@/components/dynamic-form'
import type { FormSchema, FormValues } from '@/components/dynamic-form'
import { GlassSurface, MagneticButton, useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import ApplicationItemsEditor from '@/components/applications/ApplicationItemsEditor.vue'
import ApplicationReview from '@/components/applications/ApplicationReview.vue'
import {
  APPLICATION_PERMISSIONS,
  APPLICATION_TYPES,
  APPLICATION_TYPE_DEFS,
  MAX_LINE_ITEMS,
  buildApplicationPayload,
  buildReviewSections,
  countVisibleSchemaFields,
  createExpenseItemDraft,
  createPurchaseItemDraft,
  formatCurrency,
  getApplicationMetric,
  previewApprovalRoute,
  todayLocalDate,
  validateExpenseItems,
  validateLeaveSchedule,
  validatePurchaseItems,
  validateSealDetails,
} from '@/components/applications/application-forms'
import type {
  ApplicationItemsState,
  ApplicationStepDefinition,
  ExpenseItemDraft,
  PurchaseItemDraft,
} from '@/components/applications/application-forms'

interface SubmitOutcome {
  type: ApplicationType
  result: ApplicationSubmitResponse
}

const BASE_STEPS: ApplicationStepDefinition[] = [
  {
    id: 'type',
    title: '选择类型',
    description: '选择要发起的业务申请类型，四类申请共享同一套分步动态表单引擎。',
    kind: 'type',
    fieldKeys: [],
  },
  {
    id: 'main',
    title: '填写信息',
    description: '',
    kind: 'schema',
    fieldKeys: [],
  },
  {
    id: 'detail',
    title: '补充明细',
    description: '',
    kind: 'items',
    fieldKeys: [],
  },
  {
    id: 'review',
    title: '确认提交',
    description: '',
    kind: 'review',
    fieldKeys: [],
  },
]

const EMPTY_SCHEMA: FormSchema = {
  schemaVersion: 1,
  title: '申请表单',
  columns: 2,
  submitLabel: '提交申请',
  fields: [],
}

const TYPE_ICONS: Record<ApplicationType, Component> = {
  leave: CalendarDays,
  expense: ReceiptText,
  purchase: ShoppingCart,
  seal: Stamp,
}

const STATUS_LABELS: Record<string, string> = {
  DRAFT: '草稿',
  RUNNING: '审批中',
  APPROVING: '审批中',
  APPROVED: '已通过',
  REJECTED: '已驳回',
  CANCELED: '已撤回',
  WITHDRAWN: '已撤回',
}

const auth = useAuthStore()
const toast = useToast()
const today = todayLocalDate()

const selectedType = ref<ApplicationType | null>(null)
const stepIndex = ref(0)
const maxStep = ref(0)
const formValues = ref<FormValues>({})
const rendererRef = ref<InstanceType<typeof DynamicFormRenderer> | null>(null)
const headingRef = ref<HTMLHeadingElement | null>(null)
const expenseItems = ref<ExpenseItemDraft[]>([createExpenseItemDraft(today)])
const purchaseItems = ref<PurchaseItemDraft[]>([createPurchaseItemDraft()])
const itemsAttempted = ref(false)
const stepError = ref('')
const submitError = ref('')
const submitting = ref(false)
const submittedResult = ref<SubmitOutcome | null>(null)
const idempotency = ref<{ signature: string; key: string } | null>(null)

const activeType = computed(() =>
  selectedType.value ? APPLICATION_TYPE_DEFS[selectedType.value] : null,
)
const steps = computed<ApplicationStepDefinition[]>(() =>
  activeType.value ? [BASE_STEPS[0]!, ...activeType.value.steps] : BASE_STEPS,
)
const currentStep = computed<ApplicationStepDefinition>(
  () => steps.value[stepIndex.value] ?? BASE_STEPS[0]!,
)
const rendererFieldKeys = computed(() =>
  currentStep.value.kind === 'schema' ? currentStep.value.fieldKeys : [],
)
const nextStepTitle = computed(() => steps.value[stepIndex.value + 1]?.title ?? '')
const progressPercent = computed(
  () => ((stepIndex.value + 1) / Math.max(steps.value.length, 1)) * 100,
)
const activeSchema = computed<FormSchema>(() => activeType.value?.schema ?? EMPTY_SCHEMA)

const applicantName = computed(
  () =>
    auth.displayName && auth.displayName !== '未登录'
      ? auth.displayName
      : auth.user?.realName?.trim() || auth.user?.username || '当前用户',
)
const applicantDept = computed(() => auth.user?.deptName?.trim() || '未归属部门')

const itemsState = computed<ApplicationItemsState>(() => ({
  expenseItems: expenseItems.value,
  purchaseItems: purchaseItems.value,
}))
const expenseValidation = computed(() => validateExpenseItems(expenseItems.value, today))
const purchaseValidation = computed(() => validatePurchaseItems(purchaseItems.value))
const currentItemsValidation = computed(() => {
  if (selectedType.value === 'expense') return expenseValidation.value
  if (selectedType.value === 'purchase') return purchaseValidation.value
  return null
})
const currentRowAmounts = computed(() =>
  selectedType.value === 'purchase' ? purchaseValidation.value.rowAmounts : [],
)

const visibleFieldCount = computed(() =>
  activeType.value ? countVisibleSchemaFields(activeType.value.schema, formValues.value) : 0,
)
const conditionalVisibleCount = computed(() => {
  const schema = activeType.value?.schema
  if (!schema) return 0
  return schema.fields.filter(
    (field) => field.visibleWhen && isFieldVisible(field, formValues.value),
  ).length
})
const metric = computed(() =>
  selectedType.value
    ? getApplicationMetric(selectedType.value, formValues.value, itemsState.value, today)
    : null,
)
const routePreview = computed(() =>
  selectedType.value
    ? previewApprovalRoute(selectedType.value, formValues.value, itemsState.value, today)
    : null,
)
const reviewSections = computed(() =>
  selectedType.value && activeType.value
    ? buildReviewSections(
        selectedType.value,
        activeType.value.schema,
        formValues.value,
        itemsState.value,
        today,
      )
    : [],
)

const canStartAny = computed(() =>
  APPLICATION_TYPES.some((definition) => auth.hasPermission(definition.permission)),
)

const successInfo = computed(() => {
  const outcome = submittedResult.value
  if (!outcome) return null
  const def = APPLICATION_TYPE_DEFS[outcome.type]
  const application = outcome.result.application
  let metricLabel = '申请指标'
  let metricValue = '—'
  if (outcome.type === 'leave') {
    metricLabel = '核定请假天数'
    metricValue = application.totalDays != null ? `${application.totalDays} 天` : '—'
  } else if (outcome.type === 'expense') {
    metricLabel = '报销合计金额'
    metricValue = formatCurrency(application.totalAmount)
  } else if (outcome.type === 'purchase') {
    metricLabel = '采购合计金额'
    metricValue = formatCurrency(application.totalAmount)
  } else {
    metricLabel = '合同金额'
    metricValue = formatCurrency(application.contractAmount)
  }
  return {
    def,
    applyNo: application.applyNo || '—',
    archiveNo: application.archiveNo || null,
    statusLabel: STATUS_LABELS[application.status] ?? application.status ?? '已提交',
    metricLabel,
    metricValue,
    idempotentReplay: outcome.result.idempotentReplay,
  }
})

function typeIcon(type: ApplicationType): Component {
  return TYPE_ICONS[type]
}

function canAccessType(type: ApplicationType): boolean {
  return auth.hasPermission(APPLICATION_PERMISSIONS[type])
}

function focusHeading() {
  nextTick(() => headingRef.value?.focus())
}

function clearTransientErrors() {
  if (stepError.value) stepError.value = ''
  if (submitError.value) submitError.value = ''
}

function selectType(type: ApplicationType) {
  if (submitting.value) return
  if (!canAccessType(type)) {
    toast.push({
      title: '暂无发起权限',
      description: `当前账号未分配 ${APPLICATION_PERMISSIONS[type]} 权限。`,
      tone: 'warning',
    })
    return
  }
  if (selectedType.value === type) return
  const def = APPLICATION_TYPE_DEFS[type]
  selectedType.value = type
  formValues.value = createInitialValues(def.schema)
  expenseItems.value = [createExpenseItemDraft(today)]
  purchaseItems.value = [createPurchaseItemDraft()]
  stepIndex.value = 0
  maxStep.value = 0
  itemsAttempted.value = false
  stepError.value = ''
  submitError.value = ''
  idempotency.value = null
}

function resetCurrentForm() {
  if (!selectedType.value || submitting.value) return
  const def = APPLICATION_TYPE_DEFS[selectedType.value]
  rendererRef.value?.reset()
  formValues.value = createInitialValues(def.schema)
  expenseItems.value = [createExpenseItemDraft(today)]
  purchaseItems.value = [createPurchaseItemDraft()]
  itemsAttempted.value = false
  stepError.value = ''
  submitError.value = ''
  idempotency.value = null
  stepIndex.value = 1
  maxStep.value = 1
  focusHeading()
  toast.push({ title: '已清空当前填写', tone: 'info' })
}

function handleValuesChange(payload: FormValues) {
  if (submittedResult.value) return
  formValues.value = collectVisiblePayload(activeSchema.value, payload)
  clearTransientErrors()
}

function handleExpenseItemsUpdate(next: ExpenseItemDraft[]) {
  expenseItems.value = next
  clearTransientErrors()
}

function handlePurchaseItemsUpdate(next: PurchaseItemDraft[]) {
  purchaseItems.value = next
  clearTransientErrors()
}

function handleAddItem() {
  if (submitting.value || !selectedType.value) return
  if (selectedType.value === 'expense') {
    if (expenseItems.value.length >= MAX_LINE_ITEMS) {
      toast.push({ title: `最多添加 ${MAX_LINE_ITEMS} 条费用明细`, tone: 'warning' })
      return
    }
    expenseItems.value = [...expenseItems.value, createExpenseItemDraft(today)]
  } else if (selectedType.value === 'purchase') {
    if (purchaseItems.value.length >= MAX_LINE_ITEMS) {
      toast.push({ title: `最多添加 ${MAX_LINE_ITEMS} 条采购明细`, tone: 'warning' })
      return
    }
    purchaseItems.value = [...purchaseItems.value, createPurchaseItemDraft()]
  }
  clearTransientErrors()
}

function handleRemoveItem(index: number) {
  if (submitting.value || !selectedType.value) return
  if (selectedType.value === 'expense') {
    if (expenseItems.value.length <= 1) return
    expenseItems.value = expenseItems.value.filter((_, current) => current !== index)
  } else if (selectedType.value === 'purchase') {
    if (purchaseItems.value.length <= 1) return
    purchaseItems.value = purchaseItems.value.filter((_, current) => current !== index)
  }
  clearTransientErrors()
}

function goToStep(index: number) {
  if (submitting.value) return
  if (index < 0 || index >= steps.value.length || index > maxStep.value) return
  stepIndex.value = index
  stepError.value = ''
  submitError.value = ''
  focusHeading()
}

function advanceStep() {
  const next = Math.min(stepIndex.value + 1, steps.value.length - 1)
  stepIndex.value = next
  maxStep.value = Math.max(maxStep.value, next)
  stepError.value = ''
  submitError.value = ''
  focusHeading()
}

function previousStep() {
  if (submitting.value || stepIndex.value === 0) return
  stepIndex.value -= 1
  stepError.value = ''
  submitError.value = ''
  focusHeading()
}

function schemaCustomErrors(type: ApplicationType, values: FormValues): string[] {
  if (type === 'leave') return validateLeaveSchedule(values)
  if (type === 'seal') return validateSealDetails(values, today)
  return []
}

function firstItemError(validation: { countError: string; totalError: string; rowErrors: Array<Record<string, string>> }): string {
  if (validation.countError) return validation.countError
  if (validation.totalError) return validation.totalError
  for (const rowErrors of validation.rowErrors) {
    const first = Object.values(rowErrors)[0]
    if (first) return first
  }
  return '请先修正明细中的错误'
}

function nextStep() {
  if (submitting.value) return
  if (stepIndex.value === 0) {
    if (!selectedType.value) {
      toast.push({ title: '请先选择申请类型', tone: 'warning' })
      return
    }
    if (!canAccessType(selectedType.value)) {
      toast.push({ title: '当前账号无权发起该类型申请', tone: 'warning' })
      return
    }
    advanceStep()
    return
  }

  const step = currentStep.value
  if (step.kind === 'schema') {
    const ok = rendererRef.value?.validate() ?? false
    if (!ok) {
      toast.push({ title: '请先修正当前步骤的必填项与格式错误', tone: 'warning' })
      return
    }
    formValues.value = rendererRef.value?.getValues() ?? formValues.value
    const customErrors = selectedType.value
      ? schemaCustomErrors(selectedType.value, formValues.value)
      : []
    if (customErrors.length > 0) {
      stepError.value = customErrors.join('；')
      toast.push({ title: '请先调整当前步骤的时间设置', description: customErrors[0], tone: 'warning' })
      return
    }
    advanceStep()
    return
  }

  if (step.kind === 'items') {
    itemsAttempted.value = true
    const validation = currentItemsValidation.value
    if (!validation) return
    if (!validation.valid) {
      stepError.value = firstItemError(validation)
      toast.push({ title: '请先完善明细信息', description: stepError.value, tone: 'warning' })
      return
    }
    stepError.value = ''
    advanceStep()
  }
}

function describeSubmitError(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 403) return '当前账号无权发起该类型申请，请确认已分配对应创建权限。'
    if (error.status === 409) return '相同申请正在提交或幂等请求处理中，请稍后重试。'
    if (error.status === 400 || error.status === 422) {
      return error.message || '申请信息校验未通过，请检查后重试。'
    }
    if (error.status >= 500) return '审批服务暂时不可用，申请尚未确认提交，请稍后重试。'
    return error.message || '提交失败，请稍后重试。'
  }
  if (error instanceof Error && error.message) return error.message
  return '网络异常，申请尚未确认提交，请稍后重试。'
}

async function submitApplication() {
  if (submitting.value || !selectedType.value || !activeType.value) return
  if (!canAccessType(selectedType.value)) {
    submitError.value = '当前账号无权发起该类型申请，请确认已分配对应创建权限。'
    toast.push({ title: '提交失败', description: submitError.value, tone: 'danger' })
    return
  }

  const type = selectedType.value
  const schema = activeType.value.schema
  const schemaErrors = validateForm(schema, formValues.value)
  const firstSchemaErrorKey = Object.keys(schemaErrors)[0]
  if (firstSchemaErrorKey) {
    const targetStepIndex = activeType.value.steps.findIndex(
      (step) => step.kind === 'schema' && step.fieldKeys.includes(firstSchemaErrorKey),
    )
    const viewStepIndex = targetStepIndex >= 0 ? targetStepIndex + 1 : 1
    stepIndex.value = viewStepIndex
    maxStep.value = Math.max(maxStep.value, viewStepIndex)
    stepError.value = schemaErrors[firstSchemaErrorKey] ?? '请完善当前步骤信息'
    toast.push({ title: '还有必填项未完成', description: stepError.value, tone: 'warning' })
    await nextTick()
    rendererRef.value?.validate()
    headingRef.value?.focus()
    return
  }

  const customErrors = schemaCustomErrors(type, formValues.value)
  if (customErrors.length > 0) {
    stepIndex.value = 1
    maxStep.value = Math.max(maxStep.value, 1)
    stepError.value = customErrors.join('；')
    toast.push({ title: '请先调整时间设置', description: customErrors[0], tone: 'warning' })
    focusHeading()
    return
  }

  if (type === 'expense' || type === 'purchase') {
    const validation = type === 'expense' ? expenseValidation.value : purchaseValidation.value
    if (!validation.valid) {
      itemsAttempted.value = true
      stepIndex.value = 2
      maxStep.value = Math.max(maxStep.value, 2)
      stepError.value = firstItemError(validation)
      toast.push({ title: '请先完善明细信息', description: stepError.value, tone: 'warning' })
      focusHeading()
      return
    }
  }

  const payload = buildApplicationPayload(type, formValues.value, itemsState.value, today)
  const signature = JSON.stringify({ type, payload })
  const key =
    idempotency.value?.signature === signature
      ? idempotency.value.key
      : createApplicationIdempotencyKey(type)
  idempotency.value = { signature, key }

  submitting.value = true
  stepError.value = ''
  submitError.value = ''
  try {
    const result = await submitApplicationApi(type, payload, key)
    submittedResult.value = { type, result }
    idempotency.value = null
    toast.push({
      title: '申请提交成功',
      description: result.idempotentReplay
        ? `幂等重放返回首次提交结果：${result.application.applyNo}`
        : `申请单号 ${result.application.applyNo}，审批流程已启动`,
      tone: 'success',
    })
  } catch (error) {
    submitError.value = describeSubmitError(error)
    toast.push({ title: '提交失败', description: submitError.value, tone: 'danger' })
  } finally {
    submitting.value = false
  }
}

function startNewApplication() {
  selectedType.value = null
  stepIndex.value = 0
  maxStep.value = 0
  formValues.value = {}
  expenseItems.value = [createExpenseItemDraft(today)]
  purchaseItems.value = [createPurchaseItemDraft()]
  itemsAttempted.value = false
  stepError.value = ''
  submitError.value = ''
  submitting.value = false
  submittedResult.value = null
  idempotency.value = null
  focusHeading()
}
</script>

<template>
  <div class="apply-page">
    <section class="apply-hero" aria-labelledby="apply-page-title">
      <div class="apply-hero__copy">
        <span class="eyebrow"><Sparkles :size="14" :stroke-width="1.8" aria-hidden="true" /> 发起申请 · 动态表单</span>
        <h2 id="apply-page-title">分步填写，每一步只关注当下需要的信息</h2>
        <p>
          四类业务申请共用同一套动态表单引擎：按步骤渐进披露字段与条件项，实时预览天数、金额与审批路径，确认后一次性提交并启动流程。
        </p>
      </div>
      <dl class="apply-hero__stats">
        <div>
          <dt>支持类型</dt>
          <dd>4 类</dd>
        </div>
        <div>
          <dt>填写步骤</dt>
          <dd>4 步</dd>
        </div>
        <div>
          <dt>提交保障</dt>
          <dd>幂等键</dd>
        </div>
      </dl>
    </section>

    <div v-if="!submittedResult" class="apply-layout">
      <main class="wizard-shell">
        <header class="wizard-top">
          <div class="wizard-top__meta">
            <span class="wizard-top__label">申请向导</span>
            <span class="wizard-top__progress" data-testid="wizard-progress-text">
              步骤 {{ stepIndex + 1 }} / {{ steps.length }}
            </span>
          </div>
          <ol class="stepper" aria-label="申请步骤">
            <li
              v-for="(step, index) in steps"
              :key="step.id"
              class="step-item"
              :class="{
                'is-active': index === stepIndex,
                'is-done': index < stepIndex,
                'is-reachable': index <= maxStep,
              }"
            >
              <button
                type="button"
                class="step-button"
                :disabled="index > maxStep || submitting"
                :aria-current="index === stepIndex ? 'step' : undefined"
                :data-testid="`step-${index}`"
                @click="goToStep(index)"
              >
                <span class="step-circle">
                  <Check
                    v-if="index < stepIndex || (index < maxStep && index !== stepIndex)"
                    :size="15"
                    :stroke-width="2.2"
                    aria-hidden="true"
                  />
                  <span v-else>{{ index + 1 }}</span>
                </span>
                <span class="step-title">{{ step.title }}</span>
              </button>
            </li>
          </ol>
          <div
            class="wizard-progress"
            role="progressbar"
            :aria-valuenow="stepIndex + 1"
            aria-valuemin="1"
            :aria-valuemax="steps.length"
            aria-label="填写进度"
          >
            <span :style="{ width: `${progressPercent}%` }"></span>
          </div>
        </header>

        <div class="wizard-body">
          <section v-show="stepIndex === 0" class="step-panel" data-testid="step-type">
            <header class="type-heading">
              <span class="step-kicker">第 1 步 / {{ steps.length }}</span>
              <h3>选择要发起的申请</h3>
              <p>先确定业务类型，后续步骤会加载对应动态字段、条件规则与审批路径。</p>
            </header>

            <div
              v-if="!canStartAny"
              class="inline-alert is-warning"
              role="alert"
              data-testid="no-permission-alert"
            >
              <CircleAlert :size="17" :stroke-width="1.9" aria-hidden="true" />
              <div>
                <strong>当前账号暂无可发起的申请类型</strong>
                <p>请联系管理员分配对应创建权限（如 business:leave:create）后再试。</p>
              </div>
            </div>

            <div class="type-grid" role="radiogroup" aria-label="申请类型">
              <button
                v-for="definition in APPLICATION_TYPES"
                :key="definition.type"
                type="button"
                role="radio"
                class="type-card"
                :class="{
                  'is-active': selectedType === definition.type,
                  'is-locked': !canAccessType(definition.type),
                }"
                :data-type="definition.type"
                :aria-checked="selectedType === definition.type"
                :disabled="!canAccessType(definition.type) || submitting"
                :data-testid="`type-card-${definition.type}`"
                @click="selectType(definition.type)"
              >
                <span class="type-card__icon">
                  <component :is="typeIcon(definition.type)" :size="22" :stroke-width="1.8" aria-hidden="true" />
                </span>
                <span class="type-card__body">
                  <span class="type-card__top">
                    <strong>{{ definition.name }}</strong>
                    <span
                      class="type-card__status"
                      :class="{ 'is-locked': !canAccessType(definition.type) }"
                    >
                      <LockKeyhole
                        v-if="!canAccessType(definition.type)"
                        :size="12"
                        :stroke-width="1.9"
                        aria-hidden="true"
                      />
                      {{ canAccessType(definition.type) ? '可发起' : '无权限' }}
                    </span>
                  </span>
                  <span class="type-card__desc">{{ definition.description }}</span>
                  <span class="type-card__route">
                    <Route :size="13" :stroke-width="1.8" aria-hidden="true" />
                    {{ definition.routeSummary }}
                  </span>
                  <span class="type-card__steps">
                    包含步骤：{{ definition.steps.map((item) => item.title).join(' → ') }}
                  </span>
                  <span class="type-card__perm">{{ definition.permission }}</span>
                </span>
                <span v-if="selectedType === definition.type" class="type-card__check" aria-hidden="true">
                  <Check :size="15" :stroke-width="2.2" />
                </span>
              </button>
            </div>

            <p v-if="selectedType" class="selected-note" data-testid="selected-type-note">
              <CircleCheck :size="16" :stroke-width="1.9" aria-hidden="true" />
              已选择「{{ activeType?.name }}」：{{ activeType?.routeSummary }}。点击「下一步」开始填写。
            </p>
            <p v-else class="selected-note is-muted">
              <Info :size="16" :stroke-width="1.8" aria-hidden="true" />
              请选择一种申请类型后继续。
            </p>
          </section>

          <template v-if="activeType">
            <div v-show="stepIndex !== 0" class="step-view">
            <header class="step-heading">
              <div class="step-heading__top">
                <span class="step-kicker">{{ activeType.name }} · 第 {{ stepIndex + 1 }} 步 / {{ steps.length }}</span>
                <span v-if="conditionalVisibleCount > 0" class="step-chip" data-testid="conditional-chip">
                  条件字段 {{ conditionalVisibleCount }} 项已展开
                </span>
              </div>
              <h3 ref="headingRef" tabindex="-1" data-testid="step-heading">{{ currentStep.title }}</h3>
              <p>{{ currentStep.description }}</p>
            </header>

            <div
              v-if="stepError"
              class="inline-alert is-error"
              role="alert"
              data-testid="step-error"
            >
              <CircleAlert :size="17" :stroke-width="1.9" aria-hidden="true" />
              <span>{{ stepError }}</span>
            </div>

            <div v-show="currentStep.kind === 'schema'" class="form-surface" data-testid="schema-step">
              <DynamicFormRenderer
                v-if="activeType"
                ref="rendererRef"
                :schema="activeType.schema"
                :field-keys="rendererFieldKeys"
                hide-header
                hide-submit
                :disabled="submitting"
                @change="handleValuesChange"
              />
            </div>

            <div v-if="currentStep.kind === 'items'" class="items-surface" data-testid="items-step">
              <ApplicationItemsEditor
                :kind="selectedType === 'expense' ? 'expense' : 'purchase'"
                :expense-items="expenseItems"
                :purchase-items="purchaseItems"
                :row-errors="currentItemsValidation?.rowErrors ?? []"
                :row-amounts="currentRowAmounts"
                :total-amount="currentItemsValidation?.totalAmount ?? 0"
                :total-error="currentItemsValidation?.totalError ?? ''"
                :count-error="currentItemsValidation?.countError ?? ''"
                :show-errors="itemsAttempted"
                :disabled="submitting"
                @update:expense-items="handleExpenseItemsUpdate"
                @update:purchase-items="handlePurchaseItemsUpdate"
                @add="handleAddItem"
                @remove="handleRemoveItem"
                @clear-errors="clearTransientErrors"
              />
            </div>

            <ApplicationReview
              v-if="currentStep.kind === 'review'"
              :sections="reviewSections"
              :type-name="activeType.name"
              :applicant-name="applicantName"
              :applicant-dept="applicantDept"
              :disabled="submitting"
              @edit="goToStep"
            />

            <div
              v-if="submitError"
              class="inline-alert is-error"
              role="alert"
              data-testid="submit-error"
            >
              <CircleAlert :size="17" :stroke-width="1.9" aria-hidden="true" />
              <div>
                <strong>提交未完成</strong>
                <p>{{ submitError }}</p>
              </div>
            </div>
            </div>
          </template>
        </div>

        <footer class="wizard-footer">
          <div class="wizard-footer__left">
            <MagneticButton
              v-if="stepIndex > 0"
              variant="secondary"
              :magnetic="false"
              :disabled="submitting"
              data-testid="btn-prev"
              @click="previousStep"
            >
              <ChevronLeft :size="16" :stroke-width="2" aria-hidden="true" />
              上一步
            </MagneticButton>
          </div>
          <p class="wizard-footer__hint">
            {{
              stepIndex === 0
                ? '先选择申请类型，再进入分步填写'
                : stepIndex === steps.length - 1
                  ? '提交后将创建申请并启动审批流程'
                  : '当前步骤校验通过后才能进入下一步'
            }}
          </p>
          <div class="wizard-footer__right">
            <MagneticButton
              v-if="stepIndex < steps.length - 1"
              :magnetic="false"
              :disabled="submitting || (stepIndex === 0 && !selectedType)"
              data-testid="btn-next"
              @click="nextStep"
            >
              {{ stepIndex === 0 ? '下一步：开始填写' : `下一步：${nextStepTitle}` }}
              <ChevronRight :size="16" :stroke-width="2" aria-hidden="true" />
            </MagneticButton>
            <MagneticButton
              v-else
              :magnetic="false"
              :loading="submitting"
              :disabled="submitting"
              data-testid="btn-submit"
              @click="submitApplication"
            >
              <Send :size="16" :stroke-width="1.9" aria-hidden="true" />
              {{ submitting ? '提交中…' : '确认提交申请' }}
            </MagneticButton>
          </div>
        </footer>
      </main>

      <aside class="apply-rail" aria-label="申请实时摘要">
        <GlassSurface variant="subtle" radius="card" padding="lg" class="rail-card">
          <header class="rail-head">
            <span class="rail-eyebrow">实时摘要</span>
            <h3>申请概览</h3>
          </header>

          <template v-if="activeType && selectedType">
            <div class="rail-type">
              <span class="rail-type__icon" :data-type="selectedType">
                <component :is="typeIcon(selectedType)" :size="20" :stroke-width="1.8" aria-hidden="true" />
              </span>
              <div>
                <strong>{{ activeType.name }}</strong>
                <small>{{ activeType.flowKey }} · {{ activeType.processName }}</small>
              </div>
            </div>

            <dl class="rail-facts">
              <div>
                <dt>申请人</dt>
                <dd data-testid="rail-applicant">{{ applicantName }}</dd>
              </div>
              <div>
                <dt>所属部门</dt>
                <dd>{{ applicantDept }}</dd>
              </div>
              <div>
                <dt>当前步骤</dt>
                <dd data-testid="rail-step">{{ stepIndex + 1 }} / {{ steps.length }} · {{ currentStep.title }}</dd>
              </div>
              <div>
                <dt>字段披露</dt>
                <dd data-testid="rail-fields">
                  已展示 {{ visibleFieldCount }} / {{ activeType.schema.fields.length }} 个字段
                </dd>
              </div>
            </dl>

            <div v-if="metric" class="rail-metric">
              <span>{{ metric.label }}</span>
              <strong data-testid="rail-metric-value">{{ metric.value }}</strong>
              <small data-testid="rail-metric-hint">{{ metric.hint }}</small>
            </div>

            <div v-if="routePreview" class="rail-route">
              <h4>审批路径预览</h4>
              <ol class="route-list" data-testid="route-steps">
                <li
                  v-for="(routeStep, index) in routePreview.steps"
                  :key="routeStep.key"
                  :class="{ 'is-conditional': routeStep.conditional }"
                  :data-testid="`route-step-${routeStep.key}`"
                >
                  <span class="route-dot" aria-hidden="true">{{ index + 1 }}</span>
                  <span class="route-label">{{ routeStep.label }}</span>
                  <span v-if="routeStep.conditional" class="route-tag">条件触发</span>
                </li>
              </ol>
              <p class="route-note" data-testid="route-note">{{ routePreview.note }}</p>
            </div>

            <button
              type="button"
              class="rail-reset"
              :disabled="submitting"
              data-testid="btn-reset-form"
              @click="resetCurrentForm"
            >
              <RotateCcw :size="14" :stroke-width="1.8" aria-hidden="true" />
              清空当前填写
            </button>
          </template>

          <template v-else>
            <p class="rail-empty">
              选择申请类型后，这里会实时显示申请人、字段披露数量、关键金额 / 天数与预计审批路径。
            </p>
            <ol class="rail-steps">
              <li>
                <span>1</span>
                <div>
                  <strong>选择类型</strong>
                  <small>四类业务申请共用分步表单引擎</small>
                </div>
              </li>
              <li>
                <span>2</span>
                <div>
                  <strong>渐进披露</strong>
                  <small>仅展示当前步骤字段，条件项按填写内容展开</small>
                </div>
              </li>
              <li>
                <span>3</span>
                <div>
                  <strong>核对提交</strong>
                  <small>确认汇总与审批路径后幂等提交</small>
                </div>
              </li>
            </ol>
            <div class="rail-perm-list">
              <span class="rail-perm-title">当前账号发起权限</span>
              <div
                v-for="definition in APPLICATION_TYPES"
                :key="definition.type"
                class="rail-perm"
                :class="{ 'is-ok': canAccessType(definition.type) }"
              >
                <component
                  :is="canAccessType(definition.type) ? Check : LockKeyhole"
                  :size="13"
                  :stroke-width="2"
                  aria-hidden="true"
                />
                <span>{{ definition.shortName }}</span>
                <small>{{ canAccessType(definition.type) ? '可发起' : '无权限' }}</small>
              </div>
            </div>
          </template>
        </GlassSurface>
      </aside>
    </div>

    <section v-else-if="successInfo" class="success-shell" data-testid="submit-success">
      <div class="success-card">
        <span class="success-icon" aria-hidden="true">
          <CircleCheck :size="34" :stroke-width="1.8" />
        </span>
        <span class="success-eyebrow">提交成功</span>
        <h2>申请已提交，审批流程已启动</h2>
        <p class="success-lead">
          {{ successInfo.def.name }}已受理，系统已生成申请单并启动「{{ successInfo.def.processName }}」。审批人将根据组织与金额 / 天数分支由服务端解析。
        </p>

        <div class="success-ticket">
          <div>
            <span>申请单号</span>
            <strong data-testid="success-apply-no">{{ successInfo.applyNo }}</strong>
          </div>
          <span class="status-pill" data-testid="success-status">{{ successInfo.statusLabel }}</span>
        </div>

        <dl class="success-grid">
          <div>
            <dt>申请类型</dt>
            <dd>{{ successInfo.def.name }}</dd>
          </div>
          <div>
            <dt>{{ successInfo.metricLabel }}</dt>
            <dd data-testid="success-metric">{{ successInfo.metricValue }}</dd>
          </div>
          <div>
            <dt>审批流程</dt>
            <dd>{{ successInfo.def.processName }} · {{ successInfo.def.flowKey }}</dd>
          </div>
          <div>
            <dt>提交方式</dt>
            <dd data-testid="success-replay">
              {{ successInfo.idempotentReplay ? '幂等重放（返回首次结果）' : '首次提交' }}
            </dd>
          </div>
          <div v-if="successInfo.archiveNo">
            <dt>归档编号</dt>
            <dd>{{ successInfo.archiveNo }}</dd>
          </div>
          <div v-if="routePreview" class="success-grid__wide">
            <dt>预计审批路径</dt>
            <dd>{{ routePreview.steps.map((item) => item.label).join(' → ') }}</dd>
          </div>
        </dl>

        <div class="success-actions">
          <MagneticButton :magnetic="false" data-testid="btn-new-application" @click="startNewApplication">
            <Plus :size="16" :stroke-width="2" aria-hidden="true" />
            继续发起新申请
          </MagneticButton>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.apply-page {
  display: flex;
  flex-direction: column;
  gap: var(--space-5);
  width: 100%;
  max-width: 1240px;
  margin: 0 auto;
  padding-bottom: var(--space-8);
}

.apply-hero {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--space-5);
  padding: var(--space-6);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xl);
  background:
    radial-gradient(circle at 92% 12%, var(--accent-blue-soft), transparent 46%),
    var(--surface-card);
  box-shadow: var(--shadow-sm);
}

.apply-hero__copy {
  max-width: 720px;
}

.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.apply-hero h2 {
  margin: var(--space-3) 0 var(--space-2);
  font-family: var(--font-display);
  font-size: clamp(24px, 3vw, 34px);
  font-weight: var(--font-weight-semibold);
  line-height: var(--line-height-tight);
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.apply-hero p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-base);
  line-height: var(--line-height-relaxed);
}

.apply-hero__stats {
  display: flex;
  gap: var(--space-4);
  margin: 0;
}

.apply-hero__stats div {
  min-width: 84px;
  padding-left: var(--space-3);
  border-left: 1px solid var(--border-subtle);
}

.apply-hero__stats dt {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.apply-hero__stats dd {
  margin: 3px 0 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.apply-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  align-items: start;
  gap: var(--space-5);
}

.wizard-shell {
  min-width: 0;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xl);
  background: var(--surface-card);
  box-shadow: var(--shadow-md);
  overflow: hidden;
}

.wizard-top {
  padding: var(--space-5) var(--space-6) var(--space-4);
  border-bottom: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.wizard-top__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
}

.wizard-top__label {
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.wizard-top__progress {
  padding: 4px 10px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.stepper {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  margin: 0;
  padding: 0;
  list-style: none;
  overflow-x: auto;
  scrollbar-width: none;
}

.stepper::-webkit-scrollbar {
  display: none;
}

.step-item {
  position: relative;
  flex: 1 1 0;
  min-width: 112px;
}

.step-item:not(:last-child)::after {
  content: '';
  position: absolute;
  top: 15px;
  left: calc(50% + 24px);
  right: calc(-50% + 24px);
  height: 1px;
  background: var(--border-default);
  transition: var(--transition-colors);
}

.step-item.is-done:not(:last-child)::after {
  background: var(--accent-blue);
}

.step-button {
  appearance: none;
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 4px 0;
  border: 0;
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: var(--font-size-sm);
  text-align: left;
  cursor: pointer;
  transition: var(--transition-colors);
}

.step-button:disabled {
  cursor: not-allowed;
}

.step-circle {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-circle);
  background: var(--surface-control);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
  transition: var(--transition-colors), var(--transition-transform);
}

.step-title {
  white-space: nowrap;
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
}

.step-item.is-reachable .step-button:not(:disabled) {
  color: var(--text-secondary);
}

.step-item.is-done .step-circle {
  border-color: var(--accent-blue);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.step-item.is-active .step-circle {
  border-color: var(--accent-blue);
  background: var(--accent-blue);
  color: var(--text-on-accent);
  box-shadow: var(--shadow-accent);
  transform: scale(1.04);
}

.step-item.is-active .step-title {
  color: var(--text-primary);
  font-weight: var(--font-weight-semibold);
}

.step-button:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
  border-radius: var(--radius-sm);
}

.wizard-progress {
  height: 3px;
  margin-top: var(--space-4);
  border-radius: var(--radius-pill);
  background: var(--bg-muted);
  overflow: hidden;
}

.wizard-progress span {
  display: block;
  height: 100%;
  border-radius: var(--radius-pill);
  background: var(--accent-blue);
  transition: width var(--duration-base) var(--ease-spring-soft);
}

.wizard-body {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
  padding: var(--space-6);
}

.step-panel,
.step-view,
.step-heading,
.form-surface,
.items-surface {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.type-heading h3,
.step-heading h3 {
  margin: var(--space-2) 0 var(--space-1);
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  letter-spacing: -0.01em;
  color: var(--text-primary);
}

.step-heading h3:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 3px;
  border-radius: var(--radius-xs);
}

.type-heading p,
.step-heading p {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.step-kicker {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.06em;
  text-transform: uppercase;
}

.step-heading__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.step-chip {
  padding: 3px 9px;
  border: 1px solid var(--border-accent);
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-4);
}

.type-card {
  appearance: none;
  position: relative;
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
  width: 100%;
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-lg);
  background: var(--surface-content);
  color: inherit;
  font-family: inherit;
  text-align: left;
  cursor: pointer;
  transition:
    var(--transition-colors),
    var(--transition-transform),
    box-shadow var(--duration-fast) var(--ease-standard);
}

.type-card:hover:not(:disabled) {
  border-color: var(--border-accent);
  background: var(--surface-control-hover);
  box-shadow: var(--shadow-sm);
  transform: translateY(var(--hover-lift));
}

.type-card:active:not(:disabled) {
  transform: scale(var(--press-scale));
}

.type-card.is-active {
  border-color: var(--accent-blue);
  background: var(--accent-blue-soft);
  box-shadow: var(--shadow-accent);
}

.type-card.is-locked {
  opacity: 0.58;
  cursor: not-allowed;
  box-shadow: none;
}

.type-card:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.type-card__icon {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: var(--radius-md);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.type-card[data-type='leave'] .type-card__icon {
  background: var(--success-soft);
  color: var(--success-ink);
}

.type-card[data-type='expense'] .type-card__icon {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.type-card[data-type='purchase'] .type-card__icon {
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.type-card[data-type='seal'] .type-card__icon {
  background: var(--bg-muted);
  color: var(--text-primary);
}

.type-card__body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.type-card__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-2);
}

.type-card__top strong {
  font-family: var(--font-display);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.type-card__status {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  background: var(--success-soft);
  color: var(--success-ink);
  font-size: 10px;
  font-weight: var(--font-weight-semibold);
  white-space: nowrap;
}

.type-card__status.is-locked {
  background: var(--bg-muted);
  color: var(--text-tertiary);
}

.type-card__desc {
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.type-card__route {
  display: inline-flex;
  align-items: flex-start;
  gap: 5px;
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.type-card__route svg {
  flex: none;
  margin-top: 2px;
  color: var(--text-tertiary);
}

.type-card__steps {
  color: var(--text-tertiary);
  font-size: 11px;
  line-height: var(--line-height-normal);
}

.type-card__perm {
  width: fit-content;
  margin-top: 2px;
  padding: 2px 6px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xs);
  background: var(--bg-subtle);
  color: var(--text-tertiary);
  font-family: var(--font-mono);
  font-size: 10px;
  overflow-wrap: anywhere;
}

.type-card__check {
  position: absolute;
  top: 12px;
  right: 12px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: var(--radius-circle);
  background: var(--accent-blue);
  color: var(--text-on-accent);
}

.type-card.is-active .type-card__top {
  padding-right: 26px;
}

.selected-note {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 0;
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.selected-note svg {
  flex: none;
  margin-top: 2px;
  color: var(--success-ink);
}

.selected-note.is-muted svg {
  color: var(--text-tertiary);
}

.inline-alert {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.inline-alert svg {
  flex: none;
  margin-top: 2px;
}

.inline-alert strong {
  display: block;
  margin-bottom: 2px;
}

.inline-alert p {
  margin: 0;
}

.inline-alert.is-error {
  border-color: var(--danger);
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.inline-alert.is-warning {
  border-color: var(--warning);
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.form-surface {
  min-width: 0;
}

.wizard-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-4) var(--space-6);
  border-top: 1px solid var(--border-subtle);
  background: var(--bg-subtle);
}

.wizard-footer__left,
.wizard-footer__right {
  display: flex;
  align-items: center;
  gap: var(--space-2);
}

.wizard-footer__hint {
  flex: 1 1 180px;
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  text-align: center;
}

.apply-rail {
  position: sticky;
  top: var(--space-5);
  min-width: 0;
}

.rail-card {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.rail-head h3 {
  margin: 3px 0 0;
  font-family: var(--font-display);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.rail-eyebrow {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.rail-type {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  padding: var(--space-3);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.rail-type__icon {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: var(--radius-sm);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.rail-type__icon[data-type='leave'] {
  background: var(--success-soft);
  color: var(--success-ink);
}

.rail-type__icon[data-type='expense'] {
  background: var(--warning-soft);
  color: var(--warning-ink);
}

.rail-type__icon[data-type='seal'] {
  background: var(--bg-muted);
  color: var(--text-primary);
}

.rail-type div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.rail-type strong {
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.rail-type small {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  overflow-wrap: anywhere;
}

.rail-facts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--space-3) var(--space-4);
  margin: 0;
}

.rail-facts div {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.rail-facts dt {
  color: var(--text-tertiary);
  font-size: 11px;
}

.rail-facts dd {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-medium);
  line-height: var(--line-height-normal);
  overflow-wrap: anywhere;
}

.rail-metric {
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-control);
}

.rail-metric span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.rail-metric strong {
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
  font-variant-numeric: tabular-nums;
}

.rail-metric small {
  color: var(--text-tertiary);
  font-size: 11px;
  line-height: var(--line-height-normal);
}

.rail-route h4 {
  margin: 0 0 var(--space-3);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.04em;
}

.route-list {
  display: flex;
  flex-direction: column;
  gap: 0;
  margin: 0;
  padding: 0;
  list-style: none;
}

.route-list li {
  position: relative;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 6px 0;
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.route-list li:not(:last-child)::before {
  content: '';
  position: absolute;
  top: 24px;
  left: 10px;
  bottom: -4px;
  width: 1px;
  background: var(--border-default);
}

.route-dot {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 21px;
  height: 21px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-circle);
  background: var(--surface-control);
  color: var(--text-tertiary);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

.route-list li.is-conditional .route-dot {
  border-color: var(--accent-blue);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.route-label {
  min-width: 0;
  overflow-wrap: anywhere;
}

.route-tag {
  margin-left: auto;
  padding: 2px 6px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: 10px;
  white-space: nowrap;
}

.route-note {
  margin: var(--space-2) 0 0;
  padding: var(--space-3);
  border-radius: var(--radius-sm);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.rail-reset {
  appearance: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  padding: 8px 12px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: var(--font-size-xs);
  cursor: pointer;
  transition: var(--transition-colors);
}

.rail-reset:hover:not(:disabled) {
  border-color: var(--border-default);
  background: var(--surface-hover);
  color: var(--text-primary);
}

.rail-reset:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.rail-reset:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.rail-empty {
  margin: 0;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.rail-steps {
  display: flex;
  flex-direction: column;
  gap: var(--space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.rail-steps li {
  display: flex;
  align-items: flex-start;
  gap: var(--space-3);
}

.rail-steps li > span {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: var(--radius-circle);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
  font-size: 11px;
  font-weight: var(--font-weight-semibold);
}

.rail-steps div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.rail-steps strong {
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
}

.rail-steps small {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.rail-perm-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: var(--space-3);
  border-top: 1px solid var(--border-subtle);
}

.rail-perm-title {
  margin-bottom: 2px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
}

.rail-perm {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.rail-perm small {
  margin-left: auto;
  font-size: 11px;
}

.rail-perm.is-ok {
  color: var(--text-secondary);
}

.rail-perm.is-ok svg {
  color: var(--success-ink);
}

.success-shell {
  display: flex;
  justify-content: center;
}

.success-card {
  width: min(760px, 100%);
  padding: var(--space-7);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-xl);
  background: var(--surface-card);
  box-shadow: var(--shadow-md);
  text-align: center;
}

.success-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 68px;
  height: 68px;
  margin-bottom: var(--space-3);
  border-radius: var(--radius-circle);
  background: var(--success-soft);
  color: var(--success-ink);
}

.success-eyebrow {
  display: block;
  color: var(--success-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.success-card h2 {
  margin: var(--space-2) 0 var(--space-3);
  font-family: var(--font-display);
  font-size: clamp(22px, 3vw, 30px);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.success-lead {
  max-width: 560px;
  margin: 0 auto;
  color: var(--text-secondary);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.success-ticket {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  margin: var(--space-6) 0 var(--space-4);
  padding: var(--space-4);
  border: 1px dashed var(--border-strong);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  text-align: left;
}

.success-ticket div {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.success-ticket span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.success-ticket strong {
  color: var(--text-primary);
  font-family: var(--font-mono);
  font-size: var(--font-size-lg);
  font-weight: var(--font-weight-semibold);
  overflow-wrap: anywhere;
}

.status-pill {
  padding: 4px 11px;
  border-radius: var(--radius-pill);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink) !important;
  font-size: var(--font-size-xs) !important;
  font-weight: var(--font-weight-semibold);
}

.success-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-5);
  margin: 0;
  padding: 0 var(--space-2);
  text-align: left;
}

.success-grid > div {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: var(--space-3) 0;
  border-bottom: 1px solid var(--border-subtle);
  min-width: 0;
}

.success-grid__wide {
  grid-column: 1 / -1;
}

.success-grid dt {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.success-grid dd {
  margin: 0;
  color: var(--text-primary);
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-medium);
  line-height: var(--line-height-relaxed);
  overflow-wrap: anywhere;
}

.success-actions {
  display: flex;
  justify-content: center;
  margin-top: var(--space-6);
}

@media (max-width: 1024px) {
  .apply-layout {
    grid-template-columns: minmax(0, 1fr);
  }

  .apply-rail {
    position: static;
  }
}

@media (max-width: 720px) {
  .apply-page {
    gap: var(--space-4);
  }

  .apply-hero {
    padding: var(--space-5);
  }

  .apply-hero__stats {
    width: 100%;
    justify-content: space-between;
  }

  .apply-hero__stats div {
    flex: 1;
    min-width: 0;
  }

  .wizard-top,
  .wizard-body,
  .wizard-footer {
    padding-left: var(--space-4);
    padding-right: var(--space-4);
  }

  .type-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .wizard-footer__hint {
    order: 3;
    flex-basis: 100%;
    text-align: left;
  }

  .wizard-footer__right {
    margin-left: auto;
  }

  .success-card {
    padding: var(--space-5);
  }

  .success-grid {
    grid-template-columns: minmax(0, 1fr);
    padding: 0;
  }
}

@media (max-width: 420px) {
  .apply-hero__stats {
    gap: var(--space-2);
  }

  .apply-hero__stats dt {
    font-size: 10px;
  }

  .apply-hero__stats dd {
    font-size: var(--font-size-md);
  }

  .wizard-footer {
    align-items: stretch;
  }

  .wizard-footer__left,
  .wizard-footer__right {
    flex: 1 1 auto;
  }

  .wizard-footer__right :deep(.magnetic-button) {
    width: 100%;
  }
}
</style>