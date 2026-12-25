// @vitest-environment happy-dom
import { beforeEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { permissionDirective, usePermission } from '../permission'
import { useAuthStore } from '@/stores/auth'

let pinia: ReturnType<typeof createPinia>

beforeEach(() => {
  pinia = createPinia()
  setActivePinia(pinia)
})

function mountWithDirective(value: string | string[] | undefined) {
  const Probe = defineComponent({
    directives: { permission: permissionDirective },
    props: { permission: { type: [String, Array], default: undefined } },
    template: '<button v-permission="permission">操作按钮</button>',
  })
  return mount(Probe, {
    props: { permission: value },
    global: { plugins: [pinia] },
  })
}

describe('permissionDirective', () => {
  it('hides elements and marks aria-hidden when a single permission is missing', () => {
    const auth = useAuthStore()
    auth.permissions = ['system:user:list']
    const wrapper = mountWithDirective('system:user:create')
    const button = wrapper.find('button')

    expect(button.element.hidden).toBe(true)
    expect(button.attributes('aria-hidden')).toBe('true')
    expect(button.attributes('data-permission-denied')).toBe('true')
  })

  it('shows elements when the permission exists and clears denied attributes', async () => {
    const auth = useAuthStore()
    auth.permissions = ['system:user:create']
    const wrapper = mountWithDirective('system:user:create')
    const button = wrapper.find('button')

    expect(button.element.hidden).toBe(false)
    expect(button.attributes('aria-hidden')).toBeUndefined()
    expect(button.attributes('data-permission-denied')).toBeUndefined()

    await wrapper.setProps({ permission: 'system:user:delete' })
    expect(button.element.hidden).toBe(true)
    expect(button.attributes('aria-hidden')).toBe('true')

    await wrapper.setProps({ permission: 'system:user:create' })
    expect(button.element.hidden).toBe(false)
    expect(button.attributes('aria-hidden')).toBeUndefined()
  })

  it('uses any-of semantics for array values and allows empty or missing permissions', async () => {
    const auth = useAuthStore()
    auth.permissions = ['analytics:export']
    const wrapper = mountWithDirective(['system:user:create', 'analytics:export'])
    const button = wrapper.find('button')

    expect(button.element.hidden).toBe(false)
    expect(button.attributes('data-permission-denied')).toBeUndefined()

    await wrapper.setProps({ permission: ['system:user:create', 'system:role:update'] })
    expect(button.element.hidden).toBe(true)

    await wrapper.setProps({ permission: '' })
    expect(button.element.hidden).toBe(false)

    await wrapper.setProps({ permission: undefined })
    expect(button.element.hidden).toBe(false)
  })

  it('re-evaluates when host component re-renders after permissions change', async () => {
    const auth = useAuthStore()
    auth.permissions = []
    const Probe = defineComponent({
      directives: { permission: permissionDirective },
      setup() {
        const version = ref(0)
        const bump = () => {
          version.value += 1
        }
        return { version, bump }
      },
      template:
        '<div><span data-testid="version">{{ version }}</span><button v-permission="\'approval:task:approve\'">审批</button></div>',
    })
    const wrapper = mount(Probe, { global: { plugins: [pinia] } })
    expect(wrapper.find('button').element.hidden).toBe(true)

    auth.permissions = ['approval:task:approve']
    await wrapper.vm.$nextTick()
    // 仅权限变化而宿主未重渲染时指令不会自动执行，符合 Vue 指令机制
    expect(wrapper.find('button').element.hidden).toBe(true)

    wrapper.vm.bump()
    await wrapper.vm.$nextTick()
    expect(wrapper.find('[data-testid="version"]').text()).toBe('1')
    expect(wrapper.find('button').element.hidden).toBe(false)
  })

  it('exposes composable permission helpers through usePermission', () => {
    const auth = useAuthStore()
    auth.permissions = ['approval:task:list', 'system:user:create']
    auth.user = {
      id: 1,
      username: 'tester',
      realName: '测试员',
      nickname: null,
      avatarUrl: null,
      deptId: 1,
      deptName: '测试部门',
      roles: ['ADMIN'],
    }
    const Probe = defineComponent({
      setup() {
        return usePermission()
      },
      template: `
        <div>
          <span data-testid="single">{{ hasPermission('approval:task:list') }}</span>
          <span data-testid="any">{{ hasAnyPermission(['x', 'system:user:create']) }}</span>
          <span data-testid="none">{{ hasAnyPermission(['x', 'y']) }}</span>
          <span data-testid="role">{{ hasRole('ADMIN') }}</span>
          <span data-testid="no-role">{{ hasRole('GUEST') }}</span>
        </div>
      `,
    })
    const wrapper = mount(Probe, { global: { plugins: [pinia] } })

    expect(wrapper.find('[data-testid="single"]').text()).toBe('true')
    expect(wrapper.find('[data-testid="any"]').text()).toBe('true')
    expect(wrapper.find('[data-testid="none"]').text()).toBe('false')
    expect(wrapper.find('[data-testid="role"]').text()).toBe('true')
    expect(wrapper.find('[data-testid="no-role"]').text()).toBe('false')
  })
})