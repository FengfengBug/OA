// @vitest-environment happy-dom
import { defineComponent, nextTick } from 'vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'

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
import type { TodoTaskItem } from '@/api/workflow'
import ApprovalDrawer from '../ApprovalDrawer.vue'
import { makeTodo } from './fixtures'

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

const wrappers: VueWrapper[] = []

function baseTask(overrides: Partial<TodoTaskItem> = {}): TodoTaskItem {
  return makeTodo({
    taskId: 't1',
    taskDefinitionKey: 'deptLeaderApprove',
    assigneeId: '2001',
    ...overrides,
  })
}

async function mountDrawer(
  props: {
    open?: boolean
    task?: TodoTaskItem | null
    canApprove?: boolean
    canReject?: boolean
    canTransfer?: boolean
    canAddSign?: boolean
    canViewFlow?: boolean
    submitting?: boolean
    error?: string
    currentUserId?: number | null
  } = {},
) {
  const wrapper = mount(ApprovalDrawer, {
    attachTo: document.body,
    props: {
      open: true,
      task: baseTask(),
      canApprove: true,
      canReject: true,
      canTransfer: true,
      canAddSign: true,
      currentUserId: 2001,
      ...props,
    },
    global: {
      stubs: { MagneticButton: MagneticButtonStub },
    },
  })
  wrappers.push(wrapper)
  await flushPromises()
  return wrapper
}

function root(): HTMLElement {
  const el = document.body.querySelector<HTMLElement>('[data-testid="approval-drawer"]')
  if (!el) throw new Error('drawer not found')
  return el
}

function q<T extends HTMLElement = HTMLElement>(testId: string): T {
  const el = root().querySelector<T>(`[data-testid="${testId}"]`)
  if (!el) throw new Error(`element not found: ${testId}`)
  return el
}

function qAll(testId: string): HTMLElement[] {
  return Array.from(root().querySelectorAll<HTMLElement>(`[data-testid="${testId}"]`))
}

async function settle() {
  await nextTick()
  await flushPromises()
}

async function click(el: Element) {
  el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
  await settle()
}

async function setInput(el: HTMLInputElement | HTMLTextAreaElement, value: string) {
  el.value = value
  el.dispatchEvent(new Event('input', { bubbles: true }))
  await settle()
}

async function selectRadio(el: HTMLInputElement) {
  el.checked = true
  el.dispatchEvent(new Event('change', { bubbles: true }))
  await settle()
}

async function submitForm(wrapper: VueWrapper) {
  const form = root().querySelector('form')
  if (!form) throw new Error('form not found')
  form.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }))
  await settle()
  return wrapper.emitted('submit') ?? []
}

afterEach(() => {
  while (wrappers.length > 0) {
    wrappers.pop()!.unmount()
  }
  document.body.innerHTML = ''
})

describe('ApprovalDrawer', () => {
  it('默认同意模式：展示摘要与常用语胶囊，点击填入/取消并提交意见，切换模式重置表单', async () => {
    const wrapper = await mountDrawer()
    const text = root().textContent ?? ''
    expect(text).toContain('部门负责人审批')
    expect(text).toContain('请假审批流程')
    expect(text).toContain('LV-2026-t1')
    expect(text).toContain('张三')
    expect(q('drawer-mode-approve').getAttribute('aria-selected')).toBe('true')
    expect(q('drawer-approve-panel').textContent).toContain('同意后流程将推进至下一节点')

    const phrases = qAll('drawer-phrase-chip')
    expect(phrases).toHaveLength(4)
    expect(phrases[0]!.textContent?.trim()).toBe('同意，资料齐全。')
    await click(phrases[0]!)
    const textarea = q<HTMLTextAreaElement>('drawer-comment-input')
    expect(textarea.value).toBe('同意，资料齐全。')
    expect(q('drawer-comment-count').textContent).toContain('8 / 1000')

    await click(phrases[0]!)
    expect(textarea.value).toBe('')

    await setInput(textarea, '  同意办理  ')
    const emitted = await submitForm(wrapper)
    expect(emitted.at(-1)).toEqual([{ action: 'approve', taskId: 't1', comment: '同意办理' }])

    await click(q('drawer-mode-reject'))
    expect(q('drawer-mode-reject').getAttribute('aria-selected')).toBe('true')
    expect(q('drawer-reject-panel').textContent).toContain('驳回方式')
    expect(q<HTMLTextAreaElement>('drawer-comment-input').value).toBe('')
    expect(qAll('drawer-phrase-chip')[0]!.textContent?.trim()).toBe('资料不全，请补充后重新提交。')
  })

  it('驳回模式：默认终止流程警示，退回节点校验必填与当前节点，并提交 targetNode', async () => {
    const wrapper = await mountDrawer()
    await click(q('drawer-mode-reject'))
    expect(q('drawer-reject-panel').textContent).toContain('终止流程')
    expect(q('reject-terminate-warning').textContent).toContain('无法恢复')

    let emitted = await submitForm(wrapper)
    expect(emitted.at(-1)).toEqual([{ action: 'reject', taskId: 't1' }])

    await selectRadio(q<HTMLInputElement>('reject-mode-return'))
    expect(root().querySelector('[data-testid="reject-terminate-warning"]')).toBeNull()
    expect(q('reject-target-node-input')).toBeTruthy()

    const before = (wrapper.emitted('submit') ?? []).length
    await submitForm(wrapper)
    expect((wrapper.emitted('submit') ?? []).length).toBe(before)
    expect(q('approval-drawer-error').textContent).toContain('请输入退回节点 ID')

    await setInput(q<HTMLInputElement>('reject-target-node-input'), 'deptLeaderApprove')
    await submitForm(wrapper)
    expect((wrapper.emitted('submit') ?? []).length).toBe(before)
    expect(q('approval-drawer-error').textContent).toContain('不能是当前节点')

    await setInput(q<HTMLInputElement>('reject-target-node-input'), ' deptApprove ')
    await click(qAll('drawer-phrase-chip')[0]!)
    emitted = await submitForm(wrapper)
    expect(emitted.at(-1)).toEqual([
      {
        action: 'reject',
        taskId: 't1',
        comment: '资料不全，请补充后重新提交。',
        targetNode: 'deptApprove',
      },
    ])
  })

  it('转办模式：校验正整数 ID 与当前办理人，提交目标用户与说明', async () => {
    const wrapper = await mountDrawer()
    await click(q('drawer-mode-transfer'))
    expect(q('drawer-transfer-panel').textContent).toContain('转办不会推进流程')

    const input = q<HTMLInputElement>('transfer-target-input')
    await setInput(input, 'abc')
    await submitForm(wrapper)
    expect(q('approval-drawer-error').textContent).toContain('有效的目标用户 ID')

    await setInput(input, '2001')
    await submitForm(wrapper)
    expect(q('approval-drawer-error').textContent).toContain('不能是当前办理人')

    await setInput(input, ' 16003 ')
    await setInput(q<HTMLTextAreaElement>('drawer-comment-input'), '请协助处理')
    const emitted = await submitForm(wrapper)
    expect(emitted.at(-1)).toEqual([
      { action: 'transfer', taskId: 't1', comment: '请协助处理', targetUser: 16003 },
    ])
  })

  it('加签模式：解析并预览多个用户、拒绝非法片段/自己/当前办理人，提交去重后的 ID 列表', async () => {
    const wrapper = await mountDrawer({ currentUserId: null })
    await click(q('drawer-mode-add-sign'))
    expect(q('drawer-add-sign-panel').textContent).toContain('全部参与人同意后任务才会推进')

    const input = q<HTMLInputElement>('add-sign-users-input')
    await setInput(input, '16003, 16004 16003')
    expect(q('add-sign-preview').textContent).toContain('已识别 2 人')
    expect(q('add-sign-preview').textContent).toContain('16004')

    await setInput(input, '16003, abc')
    await submitForm(wrapper)
    expect(q('approval-drawer-error').textContent).toContain('格式有误：abc')
    expect(q('add-sign-preview').textContent).toContain('无效：abc')

    await setInput(input, '2001')
    await submitForm(wrapper)
    expect(q('approval-drawer-error').textContent).toContain('加签用户不能包含当前办理人')

    await wrapper.setProps({ currentUserId: 2001 })
    await submitForm(wrapper)
    expect(q('approval-drawer-error').textContent).toContain('不能给自己加签')

    await setInput(input, '16003, 16004')
    const emitted = await submitForm(wrapper)
    expect(emitted.at(-1)).toEqual([
      { action: 'add-sign', taskId: 't1', users: [16003, 16004] },
    ])
  })

  it('权限过滤与阻塞态：仅展示有权限方式，委派/加签/挂起任务禁用相应操作或只读', async () => {
    const wrapper = await mountDrawer({
      canApprove: false,
      canTransfer: false,
      canAddSign: false,
    })
    expect(qAll('drawer-phrase-chip')).toHaveLength(4)
    expect(root().querySelector('[data-testid="drawer-mode-approve"]')).toBeNull()
    expect(root().querySelector('[data-testid="drawer-mode-transfer"]')).toBeNull()
    expect(q('drawer-mode-reject').getAttribute('aria-selected')).toBe('true')

    await wrapper.setProps({
      canApprove: true,
      canTransfer: true,
      canAddSign: true,
      task: baseTask({ delegationState: 'PENDING', addSignTask: true }),
    })
    await settle()
    expect((q<HTMLButtonElement>('drawer-mode-transfer').disabled)).toBe(true)
    expect((q<HTMLButtonElement>('drawer-mode-add-sign').disabled)).toBe(true)
    expect(q('drawer-mode-transfer').getAttribute('title')).toContain('委派任务处理中')
    const selectedBefore = root()
      .querySelector('[role="tab"][aria-selected="true"]')
      ?.getAttribute('data-testid')
    await click(q('drawer-mode-transfer'))
    expect(
      root()
        .querySelector('[role="tab"][aria-selected="true"]')
        ?.getAttribute('data-testid'),
    ).toBe(selectedBefore)

    await wrapper.setProps({ task: baseTask({ suspended: true }) })
    await settle()
    expect(q('drawer-readonly').textContent).toContain('流程定义已挂起')
    expect(root().querySelector('form')).toBeNull()

    await wrapper.setProps({ task: baseTask(), canApprove: false, canReject: false, canTransfer: false, canAddSign: false })
    await settle()
    expect(q('drawer-readonly').textContent).toContain('没有可用的审批办理权限')
  })

  it('提交中阻止关闭与重复提交，服务端错误展示并在编辑后通知清除', async () => {
    const wrapper = await mountDrawer({ submitting: true })
    expect((q<HTMLButtonElement>('drawer-submit').disabled)).toBe(true)
    await click(q('drawer-close'))
    await click(q('drawer-cancel'))
    expect(wrapper.emitted('update:open')).toBeUndefined()
    expect((await submitForm(wrapper)).length).toBe(0)

    await wrapper.setProps({ submitting: false, error: '任务已被处理，请刷新后重试' })
    await settle()
    expect(q('approval-drawer-error').textContent).toContain('任务已被处理')

    await click(qAll('drawer-phrase-chip')[0]!)
    expect(wrapper.emitted('clear-error')).toBeTruthy()
    expect(q('approval-drawer-error').textContent).toContain('任务已被处理')

    await click(q('drawer-cancel'))
    expect(wrapper.emitted('update:open')?.at(-1)).toEqual([false])
  })

  it('无流程轨迹权限时在表单内展示授权提示，折叠/展开按钮不会触发审批提交', async () => {
    const wrapper = await mountDrawer()
    expect(q('flow-no-permission').textContent).toContain('workflow:instance:diagram')
    expect(root().querySelectorAll('form')).toHaveLength(1)

    const toggle = q<HTMLButtonElement>('flow-panel-toggle')
    await click(toggle)
    expect(toggle.getAttribute('aria-expanded')).toBe('false')
    expect(root().querySelector('[data-testid="flow-no-permission"]')).toBeNull()
    expect(wrapper.emitted('submit')).toBeUndefined()
    expect(root().querySelector('form')).toBeTruthy()

    await click(toggle)
    expect(toggle.getAttribute('aria-expanded')).toBe('true')
    expect(q('flow-no-permission').textContent).toContain('流程轨迹查看权限')
  })
})