// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { ApiError } from '@/api'
import ApprovalFlowPanel from '../ApprovalFlowPanel.vue'
import {
  makeLeaveDiagram,
  makeTransition,
  makeTransitions,
} from './fixtures'

const mocks = vi.hoisted(() => ({
  getWorkflowDiagramApi: vi.fn(),
  getWorkflowTransitionsApi: vi.fn(),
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
    getWorkflowDiagramApi: mocks.getWorkflowDiagramApi,
    getWorkflowTransitionsApi: mocks.getWorkflowTransitionsApi,
  }
})

const wrappers: VueWrapper[] = []

function mountPanel(
  props: Partial<{ processInstanceId: string; open: boolean; canView: boolean }> = {},
) {
  const wrapper = mount(ApprovalFlowPanel, {
    attachTo: document.body,
    props: {
      processInstanceId: 'pi-1',
      open: true,
      canView: true,
      ...props,
    },
  })
  wrappers.push(wrapper)
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  mocks.getWorkflowDiagramApi.mockResolvedValue(
    makeLeaveDiagram({ processInstanceId: 'pi-1' }),
  )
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
        occurredAt: '2026-12-24T02:05:00Z',
      }),
    ]),
  )
})

afterEach(() => {
  while (wrappers.length > 0) wrappers.pop()!.unmount()
  document.body.innerHTML = ''
})

describe('ApprovalFlowPanel', () => {
  it('无 workflow:instance:diagram 权限时不发请求，展示授权提示且可折叠展开', async () => {
    const wrapper = mountPanel({ canView: false })
    await flushPromises()
    expect(mocks.getWorkflowDiagramApi).not.toHaveBeenCalled()
    expect(mocks.getWorkflowTransitionsApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="flow-no-permission"]').text()).toContain(
      'workflow:instance:diagram',
    )
    expect(wrapper.find('[data-testid="flow-tab-graph"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-status"]').exists()).toBe(false)

    await wrapper.find('[data-testid="flow-panel-toggle"]').trigger('click')
    expect(wrapper.find('.flow-panel__body').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-panel-toggle"]').attributes('aria-expanded')).toBe('false')
    await wrapper.find('[data-testid="flow-panel-toggle"]').trigger('click')
    expect(wrapper.find('.flow-panel__body').exists()).toBe(true)
    expect(wrapper.find('[data-testid="flow-panel-toggle"]').attributes('aria-expanded')).toBe('true')
  })

  it('抽屉未打开或流程实例 ID 为空白时不请求接口', async () => {
    const wrapper = mountPanel({ open: false })
    await flushPromises()
    expect(mocks.getWorkflowDiagramApi).not.toHaveBeenCalled()
    expect(mocks.getWorkflowTransitionsApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="flow-graph-empty"]').exists()).toBe(true)

    await wrapper.setProps({ open: true, processInstanceId: '  ' })
    await flushPromises()
    expect(mocks.getWorkflowDiagramApi).not.toHaveBeenCalled()
    expect(mocks.getWorkflowTransitionsApi).not.toHaveBeenCalled()
    expect(wrapper.find('[data-testid="flow-status"]').exists()).toBe(false)
  })

  it('并行加载节点图与时间线，支持 Tab 切换、方向键聚焦与折叠', async () => {
    const wrapper = mountPanel()
    expect(mocks.getWorkflowDiagramApi).toHaveBeenCalledTimes(1)
    expect(mocks.getWorkflowTransitionsApi).toHaveBeenCalledTimes(1)
    expect(mocks.getWorkflowDiagramApi.mock.calls[0]![0]).toBe('pi-1')
    expect(mocks.getWorkflowTransitionsApi.mock.calls[0]![0]).toBe('pi-1')
    expect(mocks.getWorkflowDiagramApi.mock.calls[0]![1]).toBeInstanceOf(AbortSignal)
    expect(mocks.getWorkflowTransitionsApi.mock.calls[0]![1]).toBeInstanceOf(AbortSignal)
    await flushPromises()

    expect(wrapper.find('[data-testid="flow-status"]').text()).toBe('进行中')
    expect(wrapper.find('[data-testid="flow-meta"]').text()).toContain(
      '请假审批流程 · 已到达 2/5 个节点 · v12',
    )
    expect(wrapper.find('[data-testid="flow-tab-graph"]').attributes('aria-selected')).toBe('true')
    expect(wrapper.find('[data-testid="flow-tab-graph"]').text()).toContain('5')
    expect(wrapper.find('[data-testid="flow-tab-timeline"]').text()).toContain('2')
    expect(wrapper.findAll('[data-testid="flow-node"]')).toHaveLength(5)
    expect(wrapper.find('[data-testid="flow-timeline-pane"]').exists()).toBe(false)

    await wrapper.find('[data-testid="flow-tab-timeline"]').trigger('click')
    expect(wrapper.find('[data-testid="flow-timeline-pane"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="flow-graph-pane"]').exists()).toBe(false)
    expect(wrapper.findAll('[data-testid="flow-timeline-item"]')).toHaveLength(2)
    expect(wrapper.find('[data-testid="flow-timeline-pane"]').text()).toContain('部门负责人审批')
    expect(wrapper.find('[data-testid="flow-timeline-pane"]').text()).toContain('同意，资料齐全。')

    await wrapper.find('[data-testid="flow-tab-timeline"]').trigger('keydown', { key: 'ArrowLeft' })
    await flushPromises()
    expect(wrapper.find('[data-testid="flow-graph-pane"]').exists()).toBe(true)
    expect(wrapper.find('[data-testid="flow-tab-graph"]').attributes('aria-selected')).toBe('true')
    expect(document.activeElement).toBe(wrapper.find('[data-testid="flow-tab-graph"]').element)

    await wrapper.find('[data-testid="flow-panel-toggle"]').trigger('click')
    expect(wrapper.find('.flow-panel__body').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-panel-toggle"]').attributes('aria-expanded')).toBe('false')
  })

  it('节点图与时间线独立失败：403 错误提示权限并可单独重试恢复', async () => {
    mocks.getWorkflowTransitionsApi
      .mockRejectedValueOnce(new ApiError('无权访问', 403))
      .mockResolvedValueOnce(makeTransitions([makeTransition()]))
    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.findAll('[data-testid="flow-node"]')).toHaveLength(5)
    expect(wrapper.find('[data-testid="flow-status"]').text()).toBe('进行中')

    await wrapper.find('[data-testid="flow-tab-timeline"]').trigger('click')
    expect(wrapper.find('[data-testid="flow-timeline-error"]').text()).toContain(
      '缺少查看流程轨迹的权限（workflow:instance:diagram）',
    )
    expect(wrapper.find('[data-testid="flow-timeline-item"]').exists()).toBe(false)

    await wrapper.find('[data-testid="flow-timeline-retry"]').trigger('click')
    await flushPromises()
    expect(mocks.getWorkflowTransitionsApi).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="flow-timeline-error"]').exists()).toBe(false)
    expect(wrapper.findAll('[data-testid="flow-timeline-item"]')).toHaveLength(1)
  })

  it('404 模型缺失展示后端消息，时间线仍可加载，重试节点图后恢复', async () => {
    mocks.getWorkflowDiagramApi
      .mockRejectedValueOnce(new ApiError('', 404))
      .mockResolvedValueOnce(makeLeaveDiagram())
    const wrapper = mountPanel()
    await flushPromises()

    expect(wrapper.find('[data-testid="flow-graph-error"]').text()).toContain(
      '流程实例或流程定义模型不存在',
    )
    expect(wrapper.find('[data-testid="flow-status"]').text()).toBe('进行中')

    await wrapper.find('[data-testid="flow-tab-timeline"]').trigger('click')
    expect(wrapper.findAll('[data-testid="flow-timeline-item"]')).toHaveLength(2)

    await wrapper.find('[data-testid="flow-tab-graph"]').trigger('click')
    await wrapper.find('[data-testid="flow-graph-retry"]').trigger('click')
    await flushPromises()
    expect(mocks.getWorkflowDiagramApi).toHaveBeenCalledTimes(2)
    expect(wrapper.find('[data-testid="flow-graph-error"]').exists()).toBe(false)
    expect(wrapper.findAll('[data-testid="flow-node"]')).toHaveLength(5)
  })

  it('加载中展示骨架屏；切换流程实例时中止旧请求并重置 Tab 与折叠状态', async () => {
    let rejectFirst: (reason?: unknown) => void = () => undefined
    mocks.getWorkflowDiagramApi.mockImplementationOnce(
      (_id: string, signal?: AbortSignal) =>
        new Promise((_resolve, reject) => {
          rejectFirst = reject
          signal?.addEventListener('abort', () => {
            reject(Object.assign(new Error('aborted'), { name: 'AbortError' }))
          })
        }),
    )
    const wrapper = mountPanel()
    expect(wrapper.find('[data-testid="flow-graph-loading"]').exists()).toBe(true)
    await flushPromises()
    expect(wrapper.find('[data-testid="flow-graph-loading"]').exists()).toBe(true)
    const firstSignal = mocks.getWorkflowDiagramApi.mock.calls[0]![1] as AbortSignal
    expect(firstSignal.aborted).toBe(false)

    await wrapper.find('[data-testid="flow-tab-timeline"]').trigger('click')
    await wrapper.find('[data-testid="flow-panel-toggle"]').trigger('click')
    expect(wrapper.find('.flow-panel__body').exists()).toBe(false)

    mocks.getWorkflowDiagramApi.mockResolvedValueOnce(
      makeLeaveDiagram({ processInstanceId: 'pi-2' }),
    )
    mocks.getWorkflowTransitionsApi.mockResolvedValueOnce(
      makeTransitions([makeTransition()], { processInstanceId: 'pi-2' }),
    )
    await wrapper.setProps({ processInstanceId: 'pi-2' })
    expect(firstSignal.aborted).toBe(true)
    rejectFirst(new Error('late rejection should be ignored'))
    await flushPromises()

    expect(mocks.getWorkflowDiagramApi).toHaveBeenCalledTimes(2)
    expect(mocks.getWorkflowDiagramApi.mock.calls[1]![0]).toBe('pi-2')
    expect(wrapper.find('[data-testid="flow-graph-error"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-tab-graph"]').attributes('aria-selected')).toBe('true')
    expect(wrapper.find('[data-testid="flow-panel-toggle"]').attributes('aria-expanded')).toBe('true')
    expect(wrapper.findAll('[data-testid="flow-node"]')).toHaveLength(5)
  })

  it('抽屉关闭时中止未完成请求并清空已加载内容，再次打开重新请求', async () => {
    let rejectFirst: (reason?: unknown) => void = () => undefined
    mocks.getWorkflowDiagramApi.mockImplementationOnce(
      (_id: string, signal?: AbortSignal) =>
        new Promise((_resolve, reject) => {
          rejectFirst = reject
          signal?.addEventListener('abort', () => {
            reject(Object.assign(new Error('aborted'), { name: 'AbortError' }))
          })
        }),
    )
    const wrapper = mountPanel()
    const firstSignal = mocks.getWorkflowDiagramApi.mock.calls[0]![1] as AbortSignal
    await wrapper.setProps({ open: false })
    expect(firstSignal.aborted).toBe(true)
    rejectFirst(new Error('late rejection should be ignored'))
    await flushPromises()
    expect(wrapper.find('[data-testid="flow-status"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-graph-loading"]').exists()).toBe(false)
    expect(wrapper.find('[data-testid="flow-graph-empty"]').exists()).toBe(true)

    await wrapper.setProps({ open: true })
    await flushPromises()
    expect(mocks.getWorkflowDiagramApi).toHaveBeenCalledTimes(2)
    expect(mocks.getWorkflowTransitionsApi).toHaveBeenCalledTimes(2)
    expect(wrapper.findAll('[data-testid="flow-node"]')).toHaveLength(5)
  })
})