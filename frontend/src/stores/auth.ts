import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { ApiError, getMeApi, getMyMenusApi, loginApi, logoutApi } from '@/api'
import { clearSession, getSession, setSession, subscribeSession } from '@/api/session'
import type { AuthSession } from '@/api/session'
import type { MenuNode, UserProfile } from '@/api/types'
import { buildNavGroups, flattenNavItems } from '@/layouts/navigation'

export const useAuthStore = defineStore('auth', () => {
  const session = ref<AuthSession | null>(getSession())
  const user = ref<UserProfile | null>(null)
  const permissions = ref<string[]>([])
  const menus = ref<MenuNode[]>([])
  const loaded = ref(false)

  let loadingPromise: Promise<boolean> | null = null

  subscribeSession((next) => {
    session.value = next
    if (!next) {
      user.value = null
      permissions.value = []
      menus.value = []
      loaded.value = false
    }
  })

  const isAuthenticated = computed(() => Boolean(session.value?.accessToken))
  const navGroups = computed(() => buildNavGroups(menus.value))
  const navItems = computed(() => flattenNavItems(menus.value))
  const firstAccessiblePath = computed(() => navItems.value[0]?.to ?? '/forbidden')
  const displayName = computed(
    () => user.value?.realName?.trim() || user.value?.nickname?.trim() || user.value?.username || '未登录',
  )
  const userSubtitle = computed(() => {
    const current = user.value
    if (!current) return ''
    return current.deptName?.trim() || current.roles.join(' · ') || current.username
  })
  const avatarText = computed(() => displayName.value.slice(0, 1).toUpperCase())

  function hasPermission(permission: string): boolean {
    const required = permission.trim()
    return required.length > 0 && permissions.value.includes(required)
  }

  function hasAnyPermission(required: string[]): boolean {
    return required.some((permission) => hasPermission(permission))
  }

  function hasRole(roleCode: string): boolean {
    return Boolean(roleCode) && (user.value?.roles ?? []).includes(roleCode)
  }

  async function ensureContext(): Promise<boolean> {
    if (loaded.value && user.value) return true
    if (!session.value?.accessToken) return false
    if (loadingPromise) return loadingPromise

    loadingPromise = (async () => {
      try {
        const [me, menuTree] = await Promise.all([getMeApi(), getMyMenusApi()])
        user.value = me.user
        permissions.value = [...me.permissions]
        menus.value = menuTree
        loaded.value = true
        return true
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) {
          clearSession()
        }
        loaded.value = false
        return false
      } finally {
        loadingPromise = null
      }
    })()
    return loadingPromise
  }

  async function reloadContext(): Promise<boolean> {
    loaded.value = false
    return ensureContext()
  }

  async function login(username: string, password: string): Promise<void> {
    const result = await loginApi(username.trim(), password)
    setSession({ accessToken: result.accessToken, refreshToken: result.refreshToken })
    user.value = result.user
    loaded.value = false
    const ok = await ensureContext()
    if (!ok) {
      clearSession()
      throw new ApiError('登录成功但加载权限上下文失败，请稍后重试', 500, null)
    }
  }

  async function logout(): Promise<void> {
    const current = session.value
    try {
      if (current?.refreshToken) {
        await logoutApi(current.refreshToken)
      }
    } catch {
      // 访问令牌过期或网络异常时仍清理本地会话，避免卡在已登录界面
    } finally {
      clearSession()
      loaded.value = false
    }
  }

  return {
    session,
    user,
    permissions,
    menus,
    loaded,
    isAuthenticated,
    navGroups,
    navItems,
    firstAccessiblePath,
    displayName,
    userSubtitle,
    avatarText,
    hasPermission,
    hasAnyPermission,
    hasRole,
    ensureContext,
    reloadContext,
    login,
    logout,
  }
})