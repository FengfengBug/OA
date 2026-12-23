import Lenis from 'lenis'
import type { LenisOptions, ScrollToOptions as LenisScrollToOptions } from 'lenis'

export const SMOOTH_SCROLL_MEDIA_QUERY = '(prefers-reduced-motion: reduce)'
export const SCROLL_LOCK_CLASS = 'oa-scroll-locked'

/**
 * 总纲 §3.3：阻尼滚动 lerp 0.08~0.1、wheelMultiplier 0.9。
 * 其余约定：
 * - syncTouch=false：触摸设备保留原生惯性滚动，不接管手势
 * - allowNestedScroll=true：任何内部可滚动容器（表格、抽屉、代码块、Modal 正文等）
 *   自动走原生滚动，Lenis 不接管
 * - respectReducedMotion=true：双保险；正常情况下减少动态效果时根本不会创建 Lenis
 * - autoRaf=true：由 Lenis 自己调度 requestAnimationFrame，无需手动循环
 */
export const SMOOTH_SCROLL_DEFAULTS = {
  lerp: 0.09,
  wheelMultiplier: 0.9,
  smoothWheel: true,
  syncTouch: false,
  autoRaf: true,
  allowNestedScroll: true,
  respectReducedMotion: true,
  stopInertiaOnNavigate: true,
} satisfies LenisOptions

const WHEEL_SENSITIVE_INPUT_TYPES = new Set([
  'number',
  'range',
  'date',
  'time',
  'month',
  'week',
  'datetime-local',
])

const PREVENT_ATTRIBUTES = [
  'data-lenis-prevent',
  'data-lenis-prevent-wheel',
  'data-lenis-prevent-touch',
  'data-lenis-prevent-keyboard',
  'data-lenis-prevent-vertical',
  'data-lenis-prevent-horizontal',
] as const

let lenis: Lenis | null = null
let motionQuery: MediaQueryList | null = null
let motionChangeHandler: ((event: MediaQueryListEvent) => void) | null = null
let initialized = false
let lockCount = 0

function setScrollMode(mode: 'lenis' | 'native') {
  document.documentElement.dataset.smoothScroll = mode
}

function isElementScrollable(node: HTMLElement): boolean {
  const style = window.getComputedStyle(node)
  const overflowY = style.overflowY
  const overflowX = style.overflowX
  const scrollableY =
    /(auto|scroll|overlay)/.test(overflowY) && node.scrollHeight > node.clientHeight + 1
  const scrollableX =
    /(auto|scroll|overlay)/.test(overflowX) && node.scrollWidth > node.clientWidth + 1
  return scrollableX || scrollableY
}

/**
 * Lenis `prevent` 回调：返回 true 的节点（及其内部子树）不进行平滑接管，走浏览器原生滚动。
 * - 显式标记：`data-lenis-prevent` 等官方属性
 * - 表单控件：select / textarea / 对滚轮敏感的数字、日期类 input / contenteditable
 * - 任意内部可滚动容器：兜底 `allowNestedScroll: true`，覆盖表格滚动区、下拉列表、抽屉正文
 */
export function shouldPreventSmoothScroll(node: HTMLElement): boolean {
  if (PREVENT_ATTRIBUTES.some((attr) => node.hasAttribute(attr))) return true
  if (node instanceof HTMLSelectElement) return true
  if (node instanceof HTMLTextAreaElement) return true
  if (node instanceof HTMLInputElement && WHEEL_SENSITIVE_INPUT_TYPES.has(node.type)) return true
  if (node.isContentEditable) return true
  return isElementScrollable(node)
}

/** 当前系统是否要求减少动态效果 */
export function isReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
  if (motionQuery) return motionQuery.matches
  return window.matchMedia(SMOOTH_SCROLL_MEDIA_QUERY).matches
}

function createLenis() {
  if (lenis || typeof window === 'undefined') return
  if (isReducedMotion()) {
    setScrollMode('native')
    return
  }
  lenis = new Lenis({
    ...SMOOTH_SCROLL_DEFAULTS,
    prevent: shouldPreventSmoothScroll,
  })
  if (lockCount > 0) lenis.stop()
  setScrollMode('lenis')
}

function destroyLenis() {
  if (typeof document === 'undefined') return
  lenis?.destroy()
  lenis = null
  const root = document.documentElement
  for (const className of Array.from(root.classList)) {
    if (className === 'lenis' || className.startsWith('lenis-')) {
      root.classList.remove(className)
    }
  }
  setScrollMode('native')
}

function syncWithMotionPreference() {
  if (!initialized) return
  if (isReducedMotion()) {
    destroyLenis()
  } else {
    createLenis()
  }
}

/**
 * 在应用入口调用一次：初始化 Lenis，并监听系统 `prefers-reduced-motion` 动态切换。
 * - 未偏好减少动态效果：启用 Lenis（html[data-smooth-scroll="lenis"]）
 * - 偏好减少动态效果：完全不创建 Lenis，原生即时滚动（html[data-smooth-scroll="native"]）
 */
export function initSmoothScroll(): void {
  if (typeof window === 'undefined' || initialized) return
  initialized = true
  motionQuery = window.matchMedia(SMOOTH_SCROLL_MEDIA_QUERY)
  motionChangeHandler = () => syncWithMotionPreference()
  motionQuery.addEventListener('change', motionChangeHandler)
  syncWithMotionPreference()
}

/** 释放 Lenis 实例与媒体查询监听（应用卸载 / HMR 清理） */
export function disposeSmoothScroll(): void {
  if (typeof window === 'undefined') return
  if (motionQuery && motionChangeHandler) {
    motionQuery.removeEventListener('change', motionChangeHandler)
  }
  motionQuery = null
  motionChangeHandler = null
  initialized = false
  destroyLenis()
  lockCount = 0
  document.documentElement.classList.remove(SCROLL_LOCK_CLASS)
}

export interface SmoothScrollTargetOptions {
  offset?: number
  immediate?: boolean
  force?: boolean
  lock?: boolean
  duration?: number
  lerp?: number
  onStart?: (instance: Lenis) => void
  onComplete?: (instance: Lenis) => void
}

/**
 * 平滑滚动到指定位置 / 元素 / 选择器；减少动态效果或无 Lenis 时自动降级为原生即时滚动。
 */
export function scrollTo(
  target: number | string | Element,
  options: SmoothScrollTargetOptions = {},
): void {
  if (typeof window === 'undefined') return
  const { offset = 0 } = options

  if (lenis && !isReducedMotion()) {
    lenis.scrollTo(target, options as LenisScrollToOptions)
    return
  }

  let top: number | null = null
  if (typeof target === 'number') {
    top = target + offset
  } else if (typeof target === 'string') {
    if (target === 'top') {
      top = 0
    } else if (target === 'bottom') {
      top = document.documentElement.scrollHeight
    } else {
      let element: Element | null = null
      try {
        element = document.querySelector(target)
      } catch {
        element = null
      }
      if (element) {
        top = element.getBoundingClientRect().top + window.scrollY + offset
      }
    }
  } else {
    top = target.getBoundingClientRect().top + window.scrollY + offset
  }

  if (top === null) return
  window.scrollTo({ top, left: 0, behavior: 'auto' })
}

/** 回到页面顶部；路由切换默认调用（即时定位，不带阻尼，避免新页面从旧位置滑入） */
export function scrollToTop(immediate = true): void {
  if (typeof window === 'undefined') return
  if (lenis && !isReducedMotion()) {
    lenis.scrollTo(0, { immediate, force: true })
    return
  }
  window.scrollTo({ top: 0, left: 0, behavior: 'auto' })
}

/**
 * 锁定页面滚动（Modal / Drawer 打开时使用，支持嵌套计数）。
 * - 有 Lenis：停止 Lenis + 锁定 html 溢出
 * - 无 Lenis（减少动态效果）：仅锁定 html 溢出，原生滚动被禁止
 */
export function lockScroll(): void {
  if (typeof document === 'undefined') return
  lockCount += 1
  if (lockCount > 1) return
  document.documentElement.classList.add(SCROLL_LOCK_CLASS)
  lenis?.stop()
}

/** 释放一次滚动锁定；计数归零后恢复 Lenis 与 html 滚动 */
export function unlockScroll(): void {
  if (typeof document === 'undefined' || lockCount === 0) return
  lockCount -= 1
  if (lockCount > 0) return
  document.documentElement.classList.remove(SCROLL_LOCK_CLASS)
  if (lenis && !isReducedMotion()) {
    lenis.start()
  }
}

export function isScrollLocked(): boolean {
  return lockCount > 0
}

/** 强制重新测量页面高度（动态内容展开后可调用，通常 autoResize 已自动处理） */
export function resizeSmoothScroll(): void {
  lenis?.resize()
}