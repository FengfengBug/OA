import type { Directive, DirectiveBinding } from 'vue'
import { useAuthStore } from '@/stores/auth'

export type PermissionBindingValue = string | string[] | undefined

function applyPermission(el: HTMLElement, binding: DirectiveBinding<PermissionBindingValue>): void {
  const required = binding.value
  const auth = useAuthStore()
  const allowed =
    required === undefined || required === ''
      ? true
      : Array.isArray(required)
        ? auth.hasAnyPermission(required)
        : auth.hasPermission(required)

  el.hidden = !allowed
  if (allowed) {
    el.removeAttribute('aria-hidden')
    el.removeAttribute('data-permission-denied')
  } else {
    el.setAttribute('aria-hidden', 'true')
    el.setAttribute('data-permission-denied', 'true')
  }
}

/**
 * 按钮级权限指令：v-permission="'system:user:create'" 或 v-permission="['a', 'b']"（任一满足）。
 * 无权限时隐藏元素（hidden + aria-hidden），权限实时来自 /auth/me 的权限标识集合；
 * 后端接口仍须通过 @PreAuthorize("hasAuthority('...')") 独立校验，前端隐藏不能替代后端鉴权。
 */
export const permissionDirective: Directive<HTMLElement, PermissionBindingValue> = {
  mounted: applyPermission,
  updated: applyPermission,
}

/** 组合式权限判断，用于 :disabled、条件渲染等指令不便覆盖的场景。 */
export function usePermission() {
  const auth = useAuthStore()
  return {
    hasPermission: (permission: string) => auth.hasPermission(permission),
    hasAnyPermission: (permissions: string[]) => auth.hasAnyPermission(permissions),
    hasRole: (roleCode: string) => auth.hasRole(roleCode),
  }
}