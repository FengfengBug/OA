// @vitest-environment happy-dom
import { nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api'
import { useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import ApplicationStartView from '@/views/ApplicationStartView.vue'

const mocks = vi.hoisted(() => ({
  submitApplicationApi: vi.fn(),
  createApplicationIdempotencyKey: vi.fn(),
  keySeq: 0,
}))

vi.mock('@/api', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api')>()
  return {
    ...actual,
    submitApplicationApi: mocks.submitApplicationApi,
    createApplicationIdempotencyKey: mocks.createApplicationIdempotencyKey,
  }
})

vi.mock('@/design-system', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/design-system')>()
  const { defineComponent, h } = await import('vue')
  const MagneticButton = defineComponent({
    name: 'MagneticButton',
    inheritAttrs: false,
    props: {
      disabled: Boolean,
      loading: Boolean,
      variant: { type: String, default: 'primary' },
      magnetic: { type: Boolean, default: true },
    },
    emits: ['click'],
    setup(props, { attrs, slots, emit }) {
      return () =>
        h(
          'button',
          {
            ...attrs,
            type: 'button',
            disabled: props.disabled || props.loading,
            onClick: (event: MouseEvent) => emit('click', event),
          },
          slots.default?.(),
        )
    },
  })
  return { ...actual, MagneticButton }
})

const wrappers: VueWrapper[] = []

function futureWorkday(daysAhead = 7): string {
  const date = new Date()
  date.setHours(12, 0, 0, 0)
  date.setDate(date.getDate() + daysAhead)
  while (date.getDay() === 0 || date.getDay() === 6) {
    date.setDate(date.getDate() + 1)
  }
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

const FUTURE_DATE = futureWorkday(7)

function mountView(permissions: string[]): VueWrapper {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.$patch({
    user: {
      id: 100,
      username: 'xieyufeng',
      realName: '谢雨峰',
      nickname: null,
      avatarUrl: null,
      deptId: 100,
      deptName: '人工智能学院',
      roles: ['STAFF'],
    },
    permissions,
  })
  const wrapper = mount(ApplicationStartView, { global: { plugins: [pinia] } })
  wrappers.push(wrapper)
  return wrapper
}

async function click(wrapper: VueWrapper, testId: string) {
  const target = wrapper.find(`[data-testid="${testId}"]`)
  expect(target.exists(), `缺少元素 ${testId}`).toBe(true)
  await target.trigger('click')
  await nextTick()
}

async function fillField(
  wrapper: VueWrapper,
  fieldKey: string,
  selector: string,
  value: string,
) {
  const input = wrapper.find(`[data-field="${fieldKey}"] ${selector}`)
  expect(input.exists(), `缺少字段 ${fieldKey} ${selector}`).toBe(true)
  await input.setValue(value)
}

beforeEach(() => {
  mocks.submitApplicationApi.mockReset()
  mocks.keySeq = 0
  mocks.createApplicationIdempotencyKey.mockImplementation(
    (type: string) => `test-apply-${type}-${++mocks.keySeq}`,
  )
  useToast().clear()
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()?.unmount()
  useToast().clear()
})

describe('ApplicationStartView 发起申请动态表单页', () => {
  it('按创建权限门控类型卡片，全部无权限时给出明确提示', async () => {
    const none = mountView([])
    expect(none.find('[data-testid="no-permission-alert"]').exists()).toBe(true)
    for (const type of ['leave', 'expense', 'purchase', 'seal']) {
      expect(none.find(`[data-testid="type-card-${type}"]`).attributes('disabled')).toBeDefined()
    }
    expect(none.find('[data-testid="btn-next"]').attributes('disabled')).toBeDefined()

    const partial = mountView(['business:expense:create'])
    expect(partial.find('[data-testid="no-permission-alert"]').exists()).toBe(false)
    expect(partial.find('[data-testid="type-card-expense"]').attributes('disabled')).toBeUndefined()
    expect(partial.find('[data-testid="type-card-leave"]').attributes('disabled')).toBeDefined()
    expect(partial.find('[data-testid="type-card-purchase"]').attributes('disabled')).toBeDefined()
    expect(partial.find('[data-testid="type-card-seal"]').attributes('disabled')).toBeDefined()
  })

  it('请假申请按步骤渐进披露字段，跨步骤条件生效并在核对后提交', async () => {
    mocks.submitApplicationApi.mockResolvedValue({
      idempotentReplay: false,
      application: {
        id: 11,
        applyNo: 'LV202612240001',
        status: 'RUNNING',
        totalDays: 1,
      },
    })
    const wrapper = mountView(['business:leave:create'])

    await click(wrapper, 'type-card-leave')
    expect(wrapper.find('[data-testid="selected-type-note"]').text()).toContain('请假申请')
    expect(wrapper.find('[data-testid="rail-fields"]').text()).toContain('已展示 8 / 8 个字段')
    expect(wrapper.find('[data-testid="rail-metric-value"]').text()).toBe('—')

    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="wizard-progress-text"]').text()).toContain('步骤 2 / 4')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('请假安排')
    expect(wrapper.find('[data-field="leaveType"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="reason"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="handoverRemark"]').exists()).toBe(false)

    // 当前步骤必填校验阻止推进
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="wizard-progress-text"]').text()).toContain('步骤 2 / 4')
    expect(wrapper.find('[data-field="startDate"] .df-field__error').text()).toBe('请填写开始日期')

    // 日期倒置触发跨字段自定义校验
    await fillField(wrapper, 'startDate', 'input', FUTURE_DATE)
    await fillField(wrapper, 'endDate', 'input', '2000-01-01')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-error"]').text()).toContain('结束日期不能早于开始日期')
    expect(wrapper.find('[data-testid="wizard-progress-text"]').text()).toContain('步骤 2 / 4')

    await fillField(wrapper, 'endDate', 'input', FUTURE_DATE)
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('情况说明')
    expect(wrapper.find('[data-testid="wizard-progress-text"]').text()).toContain('步骤 3 / 4')
    expect(wrapper.find('[data-testid="rail-metric-value"]').text()).toBe('1 天')
    expect(wrapper.find('[data-field="reason"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="handoverRemark"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="conditional-chip"]').text()).toContain('条件字段 1 项已展开')

    await fillField(wrapper, 'reason', 'textarea', '年度休假')
    await fillField(wrapper, 'contactPhone', 'input', '13800000000')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('确认提交')
    expect(wrapper.find('[data-testid="application-review"]').text()).toContain('工作交接说明')
    expect(wrapper.find('[data-testid="route-note"]').text()).toContain('1 个工作日')
    expect(wrapper.find('[data-testid="route-step-gm"]').exists()).toBe(false)

    // 返回修改请假类型为事假：交接说明应按条件收起且不再进入 payload
    await click(wrapper, 'review-edit-schedule')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('请假安排')
    await fillField(wrapper, 'leaveType', 'select', '3')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('情况说明')
    expect(wrapper.find('[data-field="handoverRemark"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="conditional-chip"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="rail-fields"]').text()).toContain('已展示 7 / 8 个字段')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="application-review"]').text()).not.toContain('工作交接说明')

    await click(wrapper, 'btn-submit')
    await flushPromises()

    expect(mocks.submitApplicationApi).toHaveBeenCalledTimes(1)
    expect(mocks.submitApplicationApi).toHaveBeenCalledWith(
      'leave',
      {
        leaveType: 'PERSONAL',
        startDate: FUTURE_DATE,
        endDate: FUTURE_DATE,
        startPeriod: 'AM',
        endPeriod: 'PM',
        reason: '年度休假',
        contactPhone: '13800000000',
      },
      'test-apply-leave-1',
    )
    expect(wrapper.find('[data-testid="submit-success"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="success-apply-no"]').text()).toBe('LV202612240001')
    expect(wrapper.find('[data-testid="success-status"]').text()).toBe('审批中')
    expect(wrapper.find('[data-testid="success-metric"]').text()).toBe('1 天')
    expect(wrapper.find('[data-testid="success-replay"]').text()).toBe('首次提交')

    await click(wrapper, 'btn-new-application')
    expect(wrapper.find('[data-testid="step-type"]').isVisible()).toBe(true)
    expect(wrapper.find('[data-testid="wizard-progress-text"]').text()).toContain('步骤 1 / 4')
  })

  it('报销申请分步录入明细、实时汇总并校验超过阈值追加财务会签', async () => {
    mocks.submitApplicationApi.mockResolvedValue({
      idempotentReplay: false,
      application: {
        id: 21,
        applyNo: 'EX202612240001',
        status: 'RUNNING',
        totalAmount: 200.5,
      },
    })
    const wrapper = mountView(['business:expense:create'])

    await click(wrapper, 'type-card-expense')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('报销信息')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-field="title"] .df-field__error').text()).toBe('请填写报销标题 / 事由')

    await fillField(wrapper, 'title', 'input', '上海客户拜访差旅报销')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('费用明细')
    expect(wrapper.find('[data-testid="items-step"]').text()).toContain('费用明细')

    // 明细为空时阻止进入核对
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-error"]').text()).toContain('请选择费用类别')
    expect(wrapper.find('[data-testid="item-0-category"]').attributes('aria-invalid')).toBe('true')
    expect(wrapper.find('[data-testid="items-editor"]').text()).toContain('请选择费用类别')

    await wrapper.find('[data-testid="item-0-category"]').setValue('TRAVEL')
    await wrapper.find('[data-testid="item-0-description"]').setValue('武汉至上海高铁')
    await wrapper.find('[data-testid="item-0-amount"]').setValue('6000')
    await nextTick()
    expect(wrapper.find('[data-testid="items-total"]').text()).toBe('¥6,000.00')
    expect(wrapper.find('[data-testid="route-step-finance"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="route-note"]').text()).toContain('财务会签')

    // 金额回落到 5000 及以下时财务会签节点自动收起
    await wrapper.find('[data-testid="item-0-amount"]').setValue('120.5')
    await nextTick()
    expect(wrapper.find('[data-testid="items-total"]').text()).toBe('¥120.50')
    expect(wrapper.find('[data-testid="route-step-finance"]').exists()).toBe(false)

    await click(wrapper, 'btn-add-item')
    expect(wrapper.find('[data-testid="items-count"]').text()).toContain('2 / 50 条')
    await wrapper.find('[data-testid="item-1-category"]').setValue('MEAL')
    await wrapper.find('[data-testid="item-1-description"]').setValue('客户工作餐')
    await wrapper.find('[data-testid="item-1-amount"]').setValue('80')
    await nextTick()
    expect(wrapper.find('[data-testid="items-total"]').text()).toBe('¥200.50')

    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('确认提交')
    expect(wrapper.find('[data-testid="application-review"]').text()).toContain('武汉至上海高铁')
    expect(wrapper.find('[data-testid="review-total"]').text()).toContain('¥200.50')

    await click(wrapper, 'btn-submit')
    await flushPromises()
    expect(mocks.submitApplicationApi).toHaveBeenCalledWith(
      'expense',
      {
        title: '上海客户拜访差旅报销',
        items: [
          { expenseDate: expect.any(String), category: 'TRAVEL', description: '武汉至上海高铁', amount: 120.5 },
          { expenseDate: expect.any(String), category: 'MEAL', description: '客户工作餐', amount: 80 },
        ],
      },
      'test-apply-expense-1',
    )
    expect(wrapper.find('[data-testid="success-metric"]').text()).toBe('¥200.50')
  })

  it('用印申请跨步骤条件披露合同字段，选择人事章后隐藏并省略可选字段', async () => {
    mocks.submitApplicationApi.mockResolvedValue({
      idempotentReplay: false,
      application: {
        id: 31,
        applyNo: 'SE202612240001',
        archiveNo: 'ARC-2026-031',
        status: 'RUNNING',
        contractAmount: 0,
      },
    })
    const wrapper = mountView(['business:seal:create'])

    await click(wrapper, 'type-card-seal')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('用印信息')
    await fillField(wrapper, 'title', 'input', '入职证明用印')
    await fillField(wrapper, 'documentName', 'input', '在职证明.pdf')
    await fillField(wrapper, 'useDate', 'input', FUTURE_DATE)
    await click(wrapper, 'btn-next')

    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('金额与补充')
    expect(wrapper.find('[data-field="contractAmount"]').exists()).toBe(true)
    expect(wrapper.find('[data-field="counterparty"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="conditional-chip"]').text()).toContain('条件字段 2 项已展开')

    // 返回上一步改为人事章，下一步只展示备注字段
    await click(wrapper, 'btn-prev')
    await fillField(wrapper, 'sealType', 'select', '4')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-field="contractAmount"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="counterparty"]').exists()).toBe(false)
    expect(wrapper.find('[data-field="remark"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="rail-fields"]').text()).toContain('已展示 6 / 8 个字段')

    await click(wrapper, 'btn-next')
    const reviewText = wrapper.find('[data-testid="application-review"]').text()
    expect(reviewText).toContain('人事章')
    expect(reviewText).not.toContain('涉及合同金额')
    expect(reviewText).toContain('用印份数')

    await click(wrapper, 'btn-submit')
    await flushPromises()
    expect(mocks.submitApplicationApi).toHaveBeenCalledWith(
      'seal',
      {
        title: '入职证明用印',
        sealType: 'HR',
        documentName: '在职证明.pdf',
        copies: 1,
        useDate: FUTURE_DATE,
      },
      'test-apply-seal-1',
    )
    expect(wrapper.find('[data-testid="success-apply-no"]').text()).toBe('SE202612240001')
    expect(wrapper.find('[data-testid="success-metric"]').text()).toBe('¥0.00')
  })

  it('提交失败保留核对页与幂等键，重试成功后展示结果', async () => {
    mocks.submitApplicationApi
      .mockRejectedValueOnce(new ApiError('审批服务暂不可用', 503, null))
      .mockResolvedValueOnce({
        idempotentReplay: false,
        application: {
          id: 41,
          applyNo: 'LV202612240002',
          status: 'RUNNING',
          totalDays: 1,
        },
      })
    const wrapper = mountView(['business:leave:create'])

    await click(wrapper, 'type-card-leave')
    await click(wrapper, 'btn-next')
    await fillField(wrapper, 'startDate', 'input', FUTURE_DATE)
    await fillField(wrapper, 'endDate', 'input', FUTURE_DATE)
    await click(wrapper, 'btn-next')
    await fillField(wrapper, 'reason', 'textarea', '家里有事')
    await click(wrapper, 'btn-next')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('确认提交')

    await click(wrapper, 'btn-submit')
    await flushPromises()
    expect(wrapper.find('[data-testid="submit-success"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="submit-error"]').text()).toContain('审批服务暂时不可用')
    expect(wrapper.find('[data-testid="step-heading"]').text()).toBe('确认提交')

    await click(wrapper, 'btn-submit')
    await flushPromises()
    expect(mocks.submitApplicationApi).toHaveBeenCalledTimes(2)
    const firstKey = mocks.submitApplicationApi.mock.calls[0]![2]
    const secondKey = mocks.submitApplicationApi.mock.calls[1]![2]
    expect(firstKey).toBe('test-apply-leave-1')
    expect(secondKey).toBe(firstKey)
    expect(wrapper.find('[data-testid="submit-success"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="success-apply-no"]').text()).toBe('LV202612240002')
  })
})