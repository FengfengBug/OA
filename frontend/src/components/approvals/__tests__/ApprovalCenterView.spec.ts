// @vitest-environment happy-dom
import { defineComponent, nextTick } from 'vue'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '@/api'
import { useToast } from '@/design-system'
import { useAuthStore } from '@/stores/auth'
import ApprovalCenterView from '@/views/ApprovalCenterView.vue'
import ApprovalDrawer from '@/components/approvals/ApprovalDrawer.vue'
import { APPROVAL_VIEW_MODE_KEY } from '@/components/approvals/approval-presenter'
import { makeLeaveDiagram, makeTodo, makeTransition, makeTransitions } from './fixtures'

const mocks = vi.hoisted(() => ({
  listTodoTasksApi: vi.fn(),
  approveWorkflowTaskApi: vi.fn(),
  rejectWorkflowTaskApi: vi.fn(),
  transferWorkflowTaskApi: vi.fn(),
  addSignWorkflowTaskApi: vi.fn(),
  getWorkflowDiagramApi: vi.fn(),
  getWorkflowTransitionsApi: vi.fn(),
  keySeq: 0,
}))

vi.mock('motion-v', () => ({
  motion: {
    div: {
      name: 'MotionDivStub',
      inheritAttrs: false,
      props: {
        initial: { type: null, default: undefined },
        animate: { type: null, default: undefined },
        transition: { type: null, default: undefined },
      },
      template: '<div v-bind="$attrs"><slot /></div>',
    },
  },
  useReducedMotion: () => ({ value: true }),
}))

vi.mock('@/api', () => {
  class MockApiError extends Error {
    readonly status: number
    readonly code: number | null
    constructor(message: string, status: number, code: number | null = null) {
      super(message)
      this.name = 'ApiError'
      this.status = status
      this.code = code
    }
  }
  return {
    ApiError: MockApiError,
    listTodoTasksApi: mocks.listTodoTasksApi,
    approveWorkflowTaskApi: mocks.approveWorkflowTaskApi,
    rejectWorkflowTaskApi: mocks.rejectWorkflowTaskApi,
    transferWorkflowTaskApi: mocks.transferWorkflowTaskApi,
    addSignWorkflowTaskApi: mocks.addSignWorkflowTaskApi,
    getWorkflowDiagramApi: mocks.getWorkflowDiagramApi,
    getWorkflowTransitionsApi: mocks.getWorkflowTransitionsApi,
    createTaskIdempotencyKey: (action: string) => `web-task-${action}-${++mocks.keySeq}`,
  }
})

const FluidTabsStub = defineComponent({
  name: 'FluidTabs',
  props: {
    items: { type: Array as () => Array<{ value: string; label: string; badge?: number }>, default: () => [] },
    modelValue: { type: String, default: '' },
  },
  emits: ['update:modelValue'],
  template: `
    <div class="fluid-tabs-stub" role="tablist">
      <button
        v-for="item in items"
        :key="item.value"
        type="button"
        role="tab"
        :aria-selected="item.value === modelValue"
        :data-testid="'view-tab-' + item.value"
        @click="$emit('update:modelValue', item.value)"
      >
        {{ item.label }}<span v-if="item.badge"> ({{ item.badge }})</span>
      </button>
    </div>
  `,
})

const SpringModalStub = defineComponent({
  name: 'SpringModal',
  props: {
    open: Boolean,
    title: { type: String, default: '' },
    description: { type: String, default: '' },
  },
  emits: ['update:open'],
  template: `
    <div v-if="open" class="modal-stub" role="dialog" :aria-label="title">
      <h3>{{ title }}</h3>
      <p>{{ description }}</p>
      <div class="modal-stub__body"><slot /></div>
      <div class="modal-stub__footer"><slot name="footer" /></div>
    </div>
  `,
})

const MagneticButtonStub = defineComponent({
  name: 'MagneticButton',
  inheritAttrs: false,
  props: {
    disabled: Boolean,
    loading: Boolean,
    type: { type: String, default: 'button' },
  },
  emits: ['click'],
  template:
    '<button v-bind="$attrs" :type="type" :disabled="disabled || loading" @click="$emit(\'click\', $event)"><slot /></button>',
})

const originalScrollIntoView = Element.prototype.scrollIntoView
const wrappers: VueWrapper[] = []
let pinia: ReturnType<typeof createPinia>

function defaultListImpl(query: {
  page?: number
  size?: number
} = {}) {
  const page = query.page ?? 1
  const size = query.size ?? 20
  return Promise.resolve({
    total: 12,
    page,
    size,
    records: Array.from({ length: Math.min(size, 12) }, (_, index) =>
      makeTodo({
        taskId: `t-${page}-${index + 1}`,
        businessKey: `LV-2026-${page}-${index + 1}`,
        urgeCount: index === 0 ? 1 : 0,
        taskName: index === 1 ? '财务复核' : '部门负责人审批',
      }),
    ),
  })
}

async function mountView(options: { permissions?: string[] } = {}) {
  if (options.permissions) {
    useAuthStore().permissions = options.permissions
  }
  const wrapper = mount(ApprovalCenterView, {
    attachTo: document.body,
    global: {
      plugins: [pinia],
      stubs: {
        FluidTabs: FluidTabsStub,
        SpringModal: SpringModalStub,
        MagneticButton: MagneticButtonStub,
      },
    },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

function pressKey(key: string, target: EventTarget = document.body) {
  target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }))
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.keySeq = 0
  window.localStorage.clear()
  useToast().clear()
  Element.prototype.scrollIntoView = vi.fn()
  pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.permissions = [
    'workflow:task:todo',
    'workflow:task:approve',
    'workflow:task:reject',
  ]
  mocks.listTodoTasksApi.mockImplementation(defaultListImpl)
  mocks.approveWorkflowTaskApi.mockResolvedValue({})
  mocks.rejectWorkflowTaskApi.mockResolvedValue({})
  mocks.transferWorkflowTaskApi.mockResolvedValue({})
  mocks.addSignWorkflowTaskApi.mockResolvedValue({})
  mocks.getWorkflowDiagramApi.mockResolvedValue(makeLeaveDiagram())
  mocks.getWorkflowTransitionsApi.mockResolvedValue(
    makeTransitions([
      makeTransition(),
      makeTransition({
        sequence: 2,
        recordId: 9002,
        action: 'APPROVE',
        resultStatus: 'APPROVED',
        nodeId: 'deptApprove',
        nodeName: '部门负责人审批',
        operatorId: '16002',
        comment: '同意，资料齐全。',
      }),
    ]),
  )
})

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()!.unmount()
  }
  document.body.innerHTML = ''
  Element.prototype.scrollIntoView = originalScrollIntoView
})

describe('ApprovalCenterView', () => {
  it('默认卡片流加载第 1 页 6 条，展示统计并支持展开/收起详情', async () => {
    const wrapper = await mountView()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(1)
    expect(mocks.listTodoTasksApi.mock.calls[0]![0]).toEqual(
      expect.objectContaining({ page: 1, size: 6 }),
    )
    expect(wrapper.find('[data-testid="stat-total"]').text()).toBe('12')
    expect(wrapper.find('[data-testid="stat-urged"]').text()).toBe('1')
    expect(wrapper.find('[data-testid="approval-card-stream"]').exists()).toBe(true)
    expect(wrapper.findAll('.card-stream__item')).toHaveLength(6)
    expect(wrapper.find('.card-stream__item.is-active').attributes('data-card-index')).toBe('0')
    expect(wrapper.find('.card-stream__item').text()).toContain('请假审批流程')
    expect(wrapper.find('.card-stream__item').text()).toContain('LV-2026-1-1')

    const toggle = wrapper.findAll('[data-testid="card-details-toggle"]')[0]!
    expect(toggle.text()).toContain('查看详情')
    await toggle.trigger('click')
    expect(wrapper.find('[data-testid="approval-details-t-1-1"]').exists()).toBe(true)
    expect(toggle.text()).toContain('收起详情')
    expect(toggle.attributes('aria-expanded')).toBe('true')

    await toggle.trigger('click')
    expect(wrapper.find('[data-testid="approval-details-t-1-1"]').exists()).toBe(false)
  })

  it('支持 J/K 移动焦点、Enter 展开/收起、Esc 收起详情，并在批量列表中用 X/Space 勾选', async () => {
    const wrapper = await mountView()

    pressKey('j')
    await nextTick()
    expect(wrapper.find('.card-stream__item.is-active').attributes('data-card-index')).toBe('1')

    pressKey('Enter')
    await nextTick()
    expect(wrapper.find('[data-testid="approval-details-t-1-2"]').exists()).toBe(true)

    pressKey('Escape')
    await nextTick()
    expect(wrapper.find('[data-testid="approval-details-t-1-2"]').exists()).toBe(false)

    pressKey('k')
    await nextTick()
    expect(wrapper.find('.card-stream__item.is-active').attributes('data-card-index')).toBe('0')

    await wrapper.find('[data-testid="view-tab-list"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="approval-batch-table"]').exists()).toBe(true)

    pressKey('j')
    await nextTick()
    const rows = wrapper.findAll('.batch-table__row')
    expect(rows[1]!.classes()).toContain('is-active')

    pressKey('x')
    await nextTick()
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('1')

    pressKey(' ')
    await nextTick()
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('0')
  })

  it('切换视图模式会持久化、按对应页大小请求并清空选择', async () => {
    const wrapper = await mountView()

    await wrapper.find('[data-testid="view-tab-list"]').trigger('click')
    await flushPromises()
    expect(window.localStorage.getItem(APPROVAL_VIEW_MODE_KEY)).toBe('list')
    expect(mocks.listTodoTasksApi.mock.calls[1]![0]).toEqual(
      expect.objectContaining({ page: 1, size: 10 }),
    )
    expect(wrapper.find('[data-testid="approval-batch-table"]').exists()).toBe(true)

    await wrapper.find('[data-testid="batch-row-check-t-1-1"]').setValue(true)
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('1')

    await wrapper.find('[data-testid="view-tab-cards"]').trigger('click')
    await flushPromises()
    expect(window.localStorage.getItem(APPROVAL_VIEW_MODE_KEY)).toBe('cards')
    expect(mocks.listTodoTasksApi.mock.calls[2]![0]).toEqual(
      expect.objectContaining({ page: 1, size: 6 }),
    )

    await wrapper.find('[data-testid="view-tab-list"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('0')
  })

  it('从本地存储恢复批量列表模式并按 size=10 请求', async () => {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, 'list')
    const wrapper = await mountView()
    expect(mocks.listTodoTasksApi.mock.calls[0]![0]).toEqual(
      expect.objectContaining({ page: 1, size: 10 }),
    )
    expect(wrapper.find('[data-testid="approval-batch-table"]').exists()).toBe(true)
    expect(wrapper.findAll('.batch-table__row')).toHaveLength(10)
  })

  it('筛选、输入防抖、分页与重置联动真实查询参数', async () => {
    const wrapper = await mountView()

    await wrapper.find('[data-testid="approval-filter-process"]').setValue('leaveFlow')
    await flushPromises()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(2)
    expect(mocks.listTodoTasksApi.mock.calls[1]![0]).toEqual(
      expect.objectContaining({ page: 1, size: 6, processDefinitionKey: 'leaveFlow' }),
    )

    const businessInput = wrapper.find('[data-testid="approval-filter-business-key"]')
    await businessInput.setValue('LV-9')
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(2)
    await new Promise((resolve) => setTimeout(resolve, 380))
    await flushPromises()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(3)
    expect(mocks.listTodoTasksApi.mock.calls[2]![0]).toEqual(
      expect.objectContaining({
        processDefinitionKey: 'leaveFlow',
        businessKey: 'LV-9',
      }),
    )

    // 防抖等待期间切换流程类型：取消旧计时器并立即带上最新关键词查询
    await businessInput.setValue('EXP-1')
    await wrapper.find('[data-testid="approval-filter-process"]').setValue('expenseFlow')
    await flushPromises()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(4)
    expect(mocks.listTodoTasksApi.mock.calls[3]![0]).toEqual(
      expect.objectContaining({
        processDefinitionKey: 'expenseFlow',
        businessKey: 'EXP-1',
        page: 1,
      }),
    )
    await new Promise((resolve) => setTimeout(resolve, 380))
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(4)

    await wrapper.find('[data-testid="pagination-next"]').trigger('click')
    await flushPromises()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(5)
    expect(mocks.listTodoTasksApi.mock.calls[4]![0]).toEqual(
      expect.objectContaining({ page: 2, size: 6 }),
    )
    expect(wrapper.find('[data-testid="pagination-info"]').text()).toContain('第 7–12 条')

    await wrapper.find('[data-testid="approval-filter-reset"]').trigger('click')
    await flushPromises()
    expect(mocks.listTodoTasksApi).toHaveBeenCalledTimes(6)
    expect(mocks.listTodoTasksApi.mock.calls[5]![0]).toEqual(
      expect.objectContaining({
        page: 1,
        processDefinitionKey: undefined,
        businessKey: undefined,
        taskName: undefined,
      }),
    )
    expect((businessInput.element as HTMLInputElement).value).toBe('')
  })

  it('403 错误展示权限提示，重试可恢复为空状态并可刷新', async () => {
    mocks.listTodoTasksApi.mockRejectedValueOnce(new ApiError('无权访问', 403))
    const wrapper = await mountView()
    expect(wrapper.text()).toContain('待办加载失败')
    expect(wrapper.text()).toContain('缺少查看待办的权限')
    expect(wrapper.find('[data-testid="approval-retry"]').exists()).toBe(true)

    mocks.listTodoTasksApi.mockResolvedValueOnce({
      total: 0,
      page: 1,
      size: 6,
      records: [],
    })
    await wrapper.find('[data-testid="approval-retry"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-testid="approval-empty"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('暂无待办任务')
  })

  it('批量列表串行同意：确认弹窗列出任务、携带幂等键与意见、结果横幅并清空选择', async () => {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, 'list')
    let resolveFirst: (value: unknown) => void = () => undefined
    mocks.approveWorkflowTaskApi
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveFirst = resolve
          }),
      )
      .mockResolvedValueOnce({})
    const wrapper = await mountView()
    await wrapper.find('[data-testid="batch-row-check-t-1-1"]').setValue(true)
    await wrapper.find('[data-testid="batch-row-check-t-1-2"]').setValue(true)
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('2')

    await wrapper.find('[data-testid="batch-approve-button"]').trigger('click')
    const dialog = wrapper.find('[role="dialog"]')
    expect(dialog.exists()).toBe(true)
    expect(dialog.text()).toContain('批量同意 2 项待办')
    expect(dialog.text()).toContain('LV-2026-1-1')
    expect(dialog.text()).toContain('LV-2026-1-2')
    expect(dialog.text()).toContain('每条请求独立幂等')

    await wrapper.find('[data-testid="batch-comment-input"]').setValue(' 资料齐全 ')
    await wrapper.find('[data-testid="batch-confirm"]').trigger('click')
    await flushPromises()

    // 串行执行：第一条未返回前，不应发出第二条请求
    expect(mocks.approveWorkflowTaskApi).toHaveBeenCalledTimes(1)
    resolveFirst({})
    await flushPromises()

    expect(mocks.approveWorkflowTaskApi).toHaveBeenCalledTimes(2)
    expect(mocks.approveWorkflowTaskApi.mock.calls[0]).toEqual([
      't-1-1',
      '资料齐全',
      'web-task-approve-1',
    ])
    expect(mocks.approveWorkflowTaskApi.mock.calls[1]).toEqual([
      't-1-2',
      '资料齐全',
      'web-task-approve-2',
    ])
    expect(mocks.rejectWorkflowTaskApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="batch-report"]').text()).toContain('成功 2 项')
    expect(wrapper.find('[data-testid="batch-selected-count"]').text()).toContain('0')
    expect(mocks.listTodoTasksApi.mock.calls.length).toBeGreaterThanOrEqual(2)
    expect(useToast().toasts.value.some((toast) => toast.tone === 'success')).toBe(true)
  })

  it('批量同意部分失败：继续处理其余任务并展示失败明细与 warning 通知', async () => {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, 'list')
    mocks.approveWorkflowTaskApi
      .mockResolvedValueOnce({})
      .mockRejectedValueOnce(new Error('任务已被其他审批人处理'))
    const wrapper = await mountView()
    await wrapper.find('[data-testid="batch-row-check-t-1-1"]').setValue(true)
    await wrapper.find('[data-testid="batch-row-check-t-1-2"]').setValue(true)
    await wrapper.find('[data-testid="batch-approve-button"]').trigger('click')
    await wrapper.find('[data-testid="batch-confirm"]').trigger('click')
    await flushPromises()

    expect(mocks.approveWorkflowTaskApi).toHaveBeenCalledTimes(2)
    const report = wrapper.find('[data-testid="batch-report"]')
    expect(report.text()).toContain('部分完成：成功 1 项，失败 1 项')
    expect(report.text()).toContain('任务已被其他审批人处理')
    expect(useToast().toasts.value.some((toast) => toast.tone === 'warning')).toBe(true)
  })

  it('批量驳回：弹窗强调终止流程且不可恢复，不传 targetNode 并串行调用驳回接口', async () => {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, 'list')
    const wrapper = await mountView()
    await wrapper.find('[data-testid="batch-row-check-t-1-1"]').setValue(true)

    await wrapper.find('[data-testid="batch-reject-button"]').trigger('click')
    const dialog = wrapper.find('[role="dialog"]')
    expect(dialog.text()).toContain('批量驳回 1 项待办')
    expect(dialog.text()).toContain('终止流程实例')
    expect(dialog.text()).toContain('且无法恢复')
    expect(dialog.text()).toContain('不指定回退节点')

    await wrapper.find('[data-testid="batch-confirm"]').trigger('click')
    await flushPromises()
    expect(mocks.rejectWorkflowTaskApi).toHaveBeenCalledTimes(1)
    expect(mocks.rejectWorkflowTaskApi.mock.calls[0]).toEqual([
      't-1-1',
      undefined,
      'web-task-reject-1',
    ])
    expect(mocks.approveWorkflowTaskApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="batch-report"]').text()).toContain('批量驳回完成')
  })

  it('缺少批量审批按钮权限时仅可查看：隐藏批量按钮、禁用选择框', async () => {
    window.localStorage.setItem(APPROVAL_VIEW_MODE_KEY, 'list')
    const wrapper = await mountView({ permissions: ['workflow:task:todo'] })
    expect(wrapper.find('[data-testid="batch-approve-button"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="batch-reject-button"]').exists()).toBe(false)
    expect(wrapper.text()).toContain('缺少批量审批按钮权限')
    const checkbox = wrapper.find('[data-testid="batch-row-check-t-1-1"]')
    expect((checkbox.element as HTMLInputElement).disabled).toBe(true)
  })

  it('点击卡片办理打开审批抽屉：同意提交携带幂等键与意见并关闭刷新，错误保留抽屉并展示原因', async () => {
    mocks.approveWorkflowTaskApi
      .mockResolvedValueOnce({
        action: 'approve',
        businessKey: 'LV-2026-1-1',
        status: 'APPROVED',
        processEnded: false,
      })
      .mockRejectedValueOnce(new ApiError('任务已被其他审批人处理', 409))
    const wrapper = await mountView()
    const cardHandle = wrapper.findAll('[data-testid="card-handle-button"]')[0]!
    await cardHandle.trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(ApprovalDrawer).props('open')).toBe(true)
    expect(wrapper.findComponent(ApprovalDrawer).props('task')).toMatchObject({
      taskId: 't-1-1',
      businessKey: 'LV-2026-1-1',
    })

    const drawer = wrapper.findComponent(ApprovalDrawer)
    drawer.vm.$emit('submit', {
      action: 'approve',
      taskId: 't-1-1',
      comment: '资料齐全，同意。',
    })
    await flushPromises()
    expect(mocks.approveWorkflowTaskApi).toHaveBeenCalledWith(
      't-1-1',
      '资料齐全，同意。',
      'web-task-approve-1',
    )
    expect(wrapper.findComponent(ApprovalDrawer).props('open')).toBe(false)
    expect(mocks.listTodoTasksApi.mock.calls.length).toBeGreaterThanOrEqual(2)
    expect(useToast().toasts.value.at(-1)).toMatchObject({
      title: '已同意，流程已推进',
      tone: 'success',
    })

    // 再次打开并模拟服务端 409：抽屉保持打开并展示错误，重试沿用相同幂等键
    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    drawer.vm.$emit('submit', { action: 'approve', taskId: 't-1-1' })
    await flushPromises()
    expect(mocks.approveWorkflowTaskApi).toHaveBeenLastCalledWith(
      't-1-1',
      undefined,
      'web-task-approve-2',
    )
    expect(wrapper.findComponent(ApprovalDrawer).props('open')).toBe(true)
    expect(wrapper.findComponent(ApprovalDrawer).props('error')).toBe('任务已被其他审批人处理')

    // 相同 payload 重试沿用同一幂等键
    drawer.vm.$emit('submit', { action: 'approve', taskId: 't-1-1' })
    await flushPromises()
    expect(mocks.approveWorkflowTaskApi).toHaveBeenLastCalledWith(
      't-1-1',
      undefined,
      'web-task-approve-2',
    )
  })

  it('抽屉支持驳回退回节点、转办与加签接口映射，并在成功后给出对应通知', async () => {
    const wrapper = await mountView({
      permissions: [
        'workflow:task:todo',
        'workflow:task:approve',
        'workflow:task:reject',
        'workflow:task:transfer',
        'workflow:task:add-sign',
      ],
    })
    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    const drawer = wrapper.findComponent(ApprovalDrawer)

    mocks.rejectWorkflowTaskApi.mockResolvedValueOnce({
      action: 'reject',
      businessKey: 'LV-2026-1-1',
      status: 'REJECTED_TO_NODE',
      targetNode: 'deptApprove',
    })
    drawer.vm.$emit('submit', {
      action: 'reject',
      taskId: 't-1-1',
      targetNode: 'deptApprove',
      comment: '请补充材料',
    })
    await flushPromises()
    expect(mocks.rejectWorkflowTaskApi).toHaveBeenCalledWith(
      't-1-1',
      '请补充材料',
      'web-task-reject-1',
      'deptApprove',
    )
    expect(useToast().toasts.value.at(-1)?.title).toBe('已驳回至节点 deptApprove')

    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    mocks.transferWorkflowTaskApi.mockResolvedValueOnce({
      action: 'transfer',
      businessKey: 'LV-2026-1-1',
      assignee: '16003',
    })
    drawer.vm.$emit('submit', {
      action: 'transfer',
      taskId: 't-1-1',
      targetUser: 16003,
      comment: '出差期间请代为处理',
    })
    await flushPromises()
    expect(mocks.transferWorkflowTaskApi).toHaveBeenCalledWith(
      't-1-1',
      16003,
      '出差期间请代为处理',
      'web-task-transfer-2',
    )
    expect(useToast().toasts.value.at(-1)?.title).toBe('已转办给用户 16003')

    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    mocks.addSignWorkflowTaskApi.mockResolvedValueOnce({
      action: 'add-sign',
      businessKey: 'LV-2026-1-1',
      pendingUserIds: ['16003', '16004'],
    })
    drawer.vm.$emit('submit', {
      action: 'add-sign',
      taskId: 't-1-1',
      users: [16003, 16004],
    })
    await flushPromises()
    expect(mocks.addSignWorkflowTaskApi).toHaveBeenCalledWith(
      't-1-1',
      [16003, 16004],
      undefined,
      'web-task-add-sign-3',
    )
    expect(useToast().toasts.value.at(-1)?.title).toBe('已加签 2 人')
    expect(useToast().toasts.value.at(-1)?.description).toContain('待共同同意 2 人')
  })

  it('默认账号无流程图权限时抽屉不请求流程轨迹，展示授权提示', async () => {
    const wrapper = await mountView()
    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    expect(wrapper.findComponent(ApprovalDrawer).props('canViewFlow')).toBe(false)
    expect(mocks.getWorkflowDiagramApi).not.toHaveBeenCalled()
    expect(mocks.getWorkflowTransitionsApi).not.toHaveBeenCalled()
    const notice = document.body.querySelector('[data-testid="flow-no-permission"]')
    expect(notice?.textContent).toContain('workflow:instance:diagram')
    expect(wrapper.findComponent(ApprovalDrawer).props('open')).toBe(true)
  })

  it('拥有 workflow:instance:diagram 权限时抽屉加载流程图与时间线并可切换', async () => {
    const wrapper = await mountView({
      permissions: [
        'workflow:task:todo',
        'workflow:task:approve',
        'workflow:task:reject',
        'workflow:instance:diagram',
      ],
    })
    await wrapper.findAll('[data-testid="card-handle-button"]')[0]!.trigger('click')
    await flushPromises()
    await flushPromises()

    expect(wrapper.findComponent(ApprovalDrawer).props('canViewFlow')).toBe(true)
    expect(mocks.getWorkflowDiagramApi).toHaveBeenCalledTimes(1)
    expect(mocks.getWorkflowTransitionsApi).toHaveBeenCalledTimes(1)
    expect(mocks.getWorkflowDiagramApi.mock.calls[0]![0]).toBe('pi-t-1-1')
    expect(mocks.getWorkflowTransitionsApi.mock.calls[0]![0]).toBe('pi-t-1-1')

    expect(document.body.querySelectorAll('[data-testid="flow-node"]')).toHaveLength(5)
    expect(document.body.querySelector('[data-testid="flow-status"]')?.textContent).toContain('进行中')
    const timelineTab = document.body.querySelector<HTMLButtonElement>('[data-testid="flow-tab-timeline"]')
    expect(timelineTab).toBeTruthy()
    timelineTab!.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
    await flushPromises()
    expect(document.body.querySelectorAll('[data-testid="flow-timeline-item"]')).toHaveLength(2)
    expect(document.body.querySelector('[data-testid="flow-timeline-pane"]')?.textContent).toContain(
      '同意，资料齐全。',
    )
    expect(document.body.querySelector('#approval-drawer-form')).toBeTruthy()
  })
})