<script setup lang="ts">
import { computed, useId } from 'vue'
import { CircleAlert, Plus, Trash2 } from '@lucide/vue'
import {
  EXPENSE_CATEGORY_OPTIONS,
  MAX_LINE_ITEMS,
  formatCurrency,
} from './application-forms'
import type { ExpenseItemDraft, PurchaseItemDraft } from './application-forms'

const props = withDefaults(
  defineProps<{
    kind: 'expense' | 'purchase'
    expenseItems?: ExpenseItemDraft[]
    purchaseItems?: PurchaseItemDraft[]
    rowErrors?: Array<Record<string, string>>
    rowAmounts?: number[]
    totalAmount: number
    totalError?: string
    countError?: string
    showErrors?: boolean
    disabled?: boolean
  }>(),
  {
    expenseItems: () => [],
    purchaseItems: () => [],
    rowErrors: () => [],
    rowAmounts: () => [],
    totalError: '',
    countError: '',
    showErrors: false,
    disabled: false,
  },
)

const emit = defineEmits<{
  'update:expenseItems': [value: ExpenseItemDraft[]]
  'update:purchaseItems': [value: PurchaseItemDraft[]]
  add: []
  remove: [index: number]
  'clear-errors': []
}>()

const idPrefix = useId()
const itemsCount = computed(() =>
  props.kind === 'expense' ? props.expenseItems.length : props.purchaseItems.length,
)
const canAdd = computed(() => !props.disabled && itemsCount.value < MAX_LINE_ITEMS)
const canRemove = computed(() => !props.disabled && itemsCount.value > 1)
const title = computed(() => (props.kind === 'expense' ? '费用明细' : '采购明细'))
const hint = computed(() =>
  props.kind === 'expense'
    ? '费用日期不得晚于今天；金额最多两位小数，单条不超过 ¥1,000,000.00。'
    : '数量与单价最多两位小数，行金额由「数量 × 单价」计算，单行不超过 ¥1,000,000.00。',
)

function controlId(index: number, field: string): string {
  return `${idPrefix}-${props.kind}-${index}-${field}`
}

function errorFor(index: number, field: string): string {
  if (!props.showErrors) return ''
  return props.rowErrors[index]?.[field] ?? ''
}

function updateExpense(index: number, patch: Partial<ExpenseItemDraft>) {
  const next = props.expenseItems.map((item, current) =>
    current === index ? { ...item, ...patch } : item,
  )
  emit('update:expenseItems', next)
  emit('clear-errors')
}

function updatePurchase(index: number, patch: Partial<PurchaseItemDraft>) {
  const next = props.purchaseItems.map((item, current) =>
    current === index ? { ...item, ...patch } : item,
  )
  emit('update:purchaseItems', next)
  emit('clear-errors')
}

function inputValue(event: Event): string {
  return (event.target as HTMLInputElement | HTMLSelectElement).value
}
</script>

<template>
  <div class="items-editor" data-testid="items-editor">
    <div class="items-summary">
      <div class="items-summary__title">
        <strong>{{ title }}</strong>
        <span class="count-pill" data-testid="items-count">{{ itemsCount }} / {{ MAX_LINE_ITEMS }} 条</span>
      </div>
      <div class="items-summary__total">
        <span>合计金额</span>
        <strong data-testid="items-total">{{ formatCurrency(totalAmount) }}</strong>
      </div>
    </div>
    <p class="items-hint">{{ hint }}</p>

    <div
      v-if="showErrors && (countError || totalError)"
      class="inline-alert is-error"
      role="alert"
      data-testid="items-total-error"
    >
      <CircleAlert :size="16" :stroke-width="1.9" aria-hidden="true" />
      <span>{{ countError || totalError }}</span>
    </div>

    <div class="items-list">
      <template v-if="kind === 'expense'">
        <article
          v-for="(item, index) in expenseItems"
          :key="item.uid"
          class="item-row"
          :data-testid="`item-row-${index}`"
        >
          <header class="item-row__head">
            <span class="item-row__number">明细 {{ index + 1 }}</span>
            <button
              type="button"
              class="item-remove"
              :disabled="!canRemove"
              :title="canRemove ? '删除该条明细' : '至少保留 1 条明细'"
              :data-testid="`btn-remove-item-${index}`"
              @click="emit('remove', index)"
            >
              <Trash2 :size="15" :stroke-width="1.8" aria-hidden="true" />
              删除
            </button>
          </header>
          <div class="item-row__grid item-row__grid--expense">
            <label class="item-field item-field--date" :for="controlId(index, 'expenseDate')">
              <span>费用发生日期 <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'expenseDate')"
                type="date"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'expenseDate')) }"
                :value="(item as ExpenseItemDraft).expenseDate"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'expenseDate'))"
                :data-testid="`item-${index}-expenseDate`"
                @input="updateExpense(index, { expenseDate: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'expenseDate')" class="item-error" role="alert">
                {{ errorFor(index, 'expenseDate') }}
              </small>
            </label>
            <label class="item-field item-field--category" :for="controlId(index, 'category')">
              <span>费用类别 <b aria-hidden="true">*</b></span>
              <select
                :id="controlId(index, 'category')"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'category')) }"
                :value="(item as ExpenseItemDraft).category"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'category'))"
                :data-testid="`item-${index}-category`"
                @change="updateExpense(index, { category: inputValue($event) })"
              >
                <option value="">请选择类别</option>
                <option
                  v-for="option in EXPENSE_CATEGORY_OPTIONS"
                  :key="String(option.value)"
                  :value="String(option.value)"
                >
                  {{ option.label }}
                </option>
              </select>
              <small v-if="errorFor(index, 'category')" class="item-error" role="alert">
                {{ errorFor(index, 'category') }}
              </small>
            </label>
            <label class="item-field item-field--desc" :for="controlId(index, 'description')">
              <span>费用说明 <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'description')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'description')) }"
                placeholder="例如：武汉至上海高铁往返"
                autocomplete="off"
                :value="(item as ExpenseItemDraft).description"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'description'))"
                :data-testid="`item-${index}-description`"
                @input="updateExpense(index, { description: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'description')" class="item-error" role="alert">
                {{ errorFor(index, 'description') }}
              </small>
            </label>
            <label class="item-field item-field--amount" :for="controlId(index, 'amount')">
              <span>金额（元） <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'amount')"
                type="text"
                inputmode="decimal"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'amount')) }"
                placeholder="0.00"
                autocomplete="off"
                :value="(item as ExpenseItemDraft).amount"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'amount'))"
                :data-testid="`item-${index}-amount`"
                @input="updateExpense(index, { amount: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'amount')" class="item-error" role="alert">
                {{ errorFor(index, 'amount') }}
              </small>
            </label>
            <label class="item-field item-field--remark" :for="controlId(index, 'remark')">
              <span>备注（可选）</span>
              <input
                :id="controlId(index, 'remark')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'remark')) }"
                placeholder="补充票据说明等"
                autocomplete="off"
                :value="(item as ExpenseItemDraft).remark"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'remark'))"
                :data-testid="`item-${index}-remark`"
                @input="updateExpense(index, { remark: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'remark')" class="item-error" role="alert">
                {{ errorFor(index, 'remark') }}
              </small>
            </label>
          </div>
        </article>
      </template>

      <template v-else>
        <article
          v-for="(item, index) in purchaseItems"
          :key="item.uid"
          class="item-row"
          :data-testid="`item-row-${index}`"
        >
          <header class="item-row__head">
            <span class="item-row__number">明细 {{ index + 1 }}</span>
            <span v-if="rowAmounts[index]" class="item-row__amount" :data-testid="`item-${index}-line-total`">
              小计 {{ formatCurrency(rowAmounts[index]) }}
            </span>
            <button
              type="button"
              class="item-remove"
              :disabled="!canRemove"
              :title="canRemove ? '删除该条明细' : '至少保留 1 条明细'"
              :data-testid="`btn-remove-item-${index}`"
              @click="emit('remove', index)"
            >
              <Trash2 :size="15" :stroke-width="1.8" aria-hidden="true" />
              删除
            </button>
          </header>
          <div class="item-row__grid item-row__grid--purchase">
            <label class="item-field item-field--name" :for="controlId(index, 'itemName')">
              <span>物品名称 <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'itemName')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'itemName')) }"
                placeholder="例如：高性能笔记本电脑"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).itemName"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'itemName'))"
                :data-testid="`item-${index}-itemName`"
                @input="updatePurchase(index, { itemName: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'itemName')" class="item-error" role="alert">
                {{ errorFor(index, 'itemName') }}
              </small>
            </label>
            <label class="item-field item-field--spec" :for="controlId(index, 'specification')">
              <span>规格型号（可选）</span>
              <input
                :id="controlId(index, 'specification')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'specification')) }"
                placeholder="例如：32G / 1TB"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).specification"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'specification'))"
                :data-testid="`item-${index}-specification`"
                @input="updatePurchase(index, { specification: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'specification')" class="item-error" role="alert">
                {{ errorFor(index, 'specification') }}
              </small>
            </label>
            <label class="item-field item-field--unit" :for="controlId(index, 'unit')">
              <span>计量单位 <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'unit')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'unit')) }"
                placeholder="台 / 套 / 箱"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).unit"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'unit'))"
                :data-testid="`item-${index}-unit`"
                @input="updatePurchase(index, { unit: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'unit')" class="item-error" role="alert">
                {{ errorFor(index, 'unit') }}
              </small>
            </label>
            <label class="item-field item-field--quantity" :for="controlId(index, 'quantity')">
              <span>数量 <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'quantity')"
                type="text"
                inputmode="decimal"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'quantity')) }"
                placeholder="1"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).quantity"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'quantity'))"
                :data-testid="`item-${index}-quantity`"
                @input="updatePurchase(index, { quantity: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'quantity')" class="item-error" role="alert">
                {{ errorFor(index, 'quantity') }}
              </small>
            </label>
            <label class="item-field item-field--price" :for="controlId(index, 'unitPrice')">
              <span>单价（元） <b aria-hidden="true">*</b></span>
              <input
                :id="controlId(index, 'unitPrice')"
                type="text"
                inputmode="decimal"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'unitPrice')) }"
                placeholder="0.00"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).unitPrice"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'unitPrice'))"
                :data-testid="`item-${index}-unitPrice`"
                @input="updatePurchase(index, { unitPrice: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'unitPrice')" class="item-error" role="alert">
                {{ errorFor(index, 'unitPrice') }}
              </small>
            </label>
            <label class="item-field item-field--remark" :for="controlId(index, 'remark')">
              <span>备注（可选）</span>
              <input
                :id="controlId(index, 'remark')"
                type="text"
                class="item-control"
                :class="{ 'has-error': Boolean(errorFor(index, 'remark')) }"
                placeholder="补充配置或用途说明"
                autocomplete="off"
                :value="(item as PurchaseItemDraft).remark"
                :disabled="disabled"
                :aria-invalid="Boolean(errorFor(index, 'remark'))"
                :data-testid="`item-${index}-remark`"
                @input="updatePurchase(index, { remark: inputValue($event) })"
              />
              <small v-if="errorFor(index, 'remark')" class="item-error" role="alert">
                {{ errorFor(index, 'remark') }}
              </small>
            </label>
          </div>
        </article>
      </template>
    </div>

    <button
      type="button"
      class="item-add"
      :disabled="!canAdd"
      data-testid="btn-add-item"
      @click="emit('add')"
    >
      <Plus :size="16" :stroke-width="1.9" aria-hidden="true" />
      添加一条{{ kind === 'expense' ? '费用' : '采购' }}明细
      <span v-if="itemsCount >= MAX_LINE_ITEMS">（已达 {{ MAX_LINE_ITEMS }} 条上限）</span>
    </button>

    <p class="items-footnote">
      金额由服务端根据明细重新计算并汇总，提交后不可直接修改明细金额。
    </p>
  </div>
</template>

<style scoped>
.items-editor {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.items-summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
}

.items-summary__title {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}

.items-summary__title strong {
  font-family: var(--font-display);
  font-size: var(--font-size-md);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.count-pill {
  padding: 3px 9px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: var(--surface-control);
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  font-variant-numeric: tabular-nums;
}

.items-summary__total {
  display: flex;
  align-items: baseline;
  gap: var(--space-2);
}

.items-summary__total span {
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
}

.items-summary__total strong {
  font-family: var(--font-display);
  font-size: var(--font-size-xl);
  font-weight: var(--font-weight-semibold);
  color: var(--accent-blue-ink);
  font-variant-numeric: tabular-nums;
}

.items-hint,
.items-footnote {
  margin: 0;
  color: var(--text-tertiary);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-relaxed);
}

.inline-alert {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: var(--space-3) var(--space-4);
  border: 1px solid var(--danger);
  border-radius: var(--radius-sm);
  background: var(--danger-soft);
  color: var(--danger-ink);
  font-size: var(--font-size-sm);
  line-height: var(--line-height-relaxed);
}

.inline-alert svg {
  flex: none;
  margin-top: 2px;
}

.items-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-4);
}

.item-row {
  padding: var(--space-4);
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-md);
  background: var(--surface-content);
  box-shadow: var(--shadow-xs);
}

.item-row__head {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  margin-bottom: var(--space-3);
}

.item-row__number {
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  color: var(--text-primary);
}

.item-row__amount {
  margin-left: auto;
  color: var(--accent-blue-ink);
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  font-variant-numeric: tabular-nums;
}

.item-remove {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  padding: 5px 10px;
  border: 1px solid var(--border-subtle);
  border-radius: var(--radius-pill);
  background: transparent;
  color: var(--text-tertiary);
  font-family: inherit;
  font-size: var(--font-size-xs);
  cursor: pointer;
  transition: var(--transition-colors);
}

.item-row__amount + .item-remove {
  margin-left: 0;
}

.item-remove:hover:not(:disabled) {
  border-color: var(--danger);
  background: var(--danger-soft);
  color: var(--danger-ink);
}

.item-remove:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.item-remove:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

.item-row__grid {
  display: grid;
  grid-template-columns: repeat(12, minmax(0, 1fr));
  gap: var(--space-3) var(--space-4);
}

.item-field {
  grid-column: span 12;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.item-field > span {
  font-size: var(--font-size-xs);
  font-weight: var(--font-weight-semibold);
  color: var(--text-secondary);
}

.item-field b {
  color: var(--danger-ink);
}

.item-control {
  width: 100%;
  box-sizing: border-box;
  padding: 9px 11px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-sm);
  background: var(--surface-control);
  color: var(--text-primary);
  font-family: inherit;
  font-size: var(--font-size-base);
  line-height: var(--line-height-normal);
  transition: var(--transition-colors);
}

.item-control::placeholder {
  color: var(--text-quaternary);
}

.item-control:hover:not(:disabled) {
  background: var(--surface-control-hover);
  border-color: var(--border-strong);
}

.item-control:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
  border-color: var(--border-accent);
}

.item-control.has-error {
  border-color: var(--danger);
}

.item-control:disabled {
  opacity: 0.56;
  cursor: not-allowed;
}

.item-error {
  color: var(--danger-ink);
  font-size: var(--font-size-xs);
  line-height: var(--line-height-normal);
}

.item-row__grid--expense .item-field--date {
  grid-column: span 3;
}

.item-row__grid--expense .item-field--category {
  grid-column: span 3;
}

.item-row__grid--expense .item-field--desc {
  grid-column: span 6;
}

.item-row__grid--expense .item-field--amount {
  grid-column: span 3;
}

.item-row__grid--expense .item-field--remark {
  grid-column: span 9;
}

.item-row__grid--purchase .item-field--name {
  grid-column: span 4;
}

.item-row__grid--purchase .item-field--spec {
  grid-column: span 4;
}

.item-row__grid--purchase .item-field--unit {
  grid-column: span 2;
}

.item-row__grid--purchase .item-field--quantity {
  grid-column: span 2;
}

.item-row__grid--purchase .item-field--price {
  grid-column: span 3;
}

.item-row__grid--purchase .item-field--remark {
  grid-column: span 9;
}

.item-add {
  appearance: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  padding: 12px 16px;
  border: 1px dashed var(--border-strong);
  border-radius: var(--radius-md);
  background: var(--bg-subtle);
  color: var(--text-secondary);
  font-family: inherit;
  font-size: var(--font-size-sm);
  font-weight: var(--font-weight-semibold);
  cursor: pointer;
  transition: var(--transition-colors);
}

.item-add:hover:not(:disabled) {
  border-color: var(--border-accent);
  background: var(--accent-blue-soft);
  color: var(--accent-blue-ink);
}

.item-add:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.item-add:focus-visible {
  outline: 2px solid var(--focus-ring);
  outline-offset: 2px;
}

@media (max-width: 720px) {
  .item-row__grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .item-row__grid--expense .item-field,
  .item-row__grid--purchase .item-field {
    grid-column: auto;
  }
}
</style>