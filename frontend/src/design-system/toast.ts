import { ref } from 'vue'

export type ToastTone = 'info' | 'success' | 'warning' | 'danger'

export interface ToastInput {
  id?: string
  title: string
  description?: string
  tone?: ToastTone
  /** 毫秒；0 表示不自动消失，未传时使用 ToastIsland 的 defaultDuration */
  duration?: number
  actionLabel?: string
  onAction?: () => void
}

export interface ToastItem {
  id: string
  title: string
  description?: string
  tone: ToastTone
  duration?: number
  actionLabel?: string
  onAction?: () => void
}

const toasts = ref<ToastItem[]>([])
let sequence = 0

/**
 * 轻量全局通知队列（单例）。组件通过 ToastIsland 渲染，任意位置用 push 触发。
 */
export function useToast() {
  function push(input: ToastInput): string {
    const id = input.id ?? `oa-toast-${++sequence}`
    const item: ToastItem = {
      id,
      title: input.title,
      description: input.description,
      tone: input.tone ?? 'info',
      duration: input.duration,
      actionLabel: input.actionLabel,
      onAction: input.onAction,
    }

    const index = toasts.value.findIndex((toast) => toast.id === id)
    if (index >= 0) {
      const next = [...toasts.value]
      next.splice(index, 1, item)
      toasts.value = next
    } else {
      toasts.value = [...toasts.value, item]
    }

    return id
  }

  function dismiss(id: string) {
    toasts.value = toasts.value.filter((toast) => toast.id !== id)
  }

  function clear() {
    toasts.value = []
  }

  return {
    toasts,
    push,
    dismiss,
    clear,
  }
}