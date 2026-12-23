export { default as GlassSurface } from './GlassSurface.vue'
export { default as MagneticButton } from './MagneticButton.vue'
export { default as SpringModal } from './SpringModal.vue'
export { default as FluidTabs } from './FluidTabs.vue'
export { default as ToastIsland } from './ToastIsland.vue'
export { default as ApprovalCard } from './ApprovalCard.vue'

export { springPresets } from './motion'
export type { SpringPresetName } from './motion'
export { getPointerOrigin } from './modal-origin'
export type { ModalOrigin } from './modal-origin'
export type { FluidTabItem } from './tabs'
export type { ApprovalCardProps, ApprovalPriority, ApprovalStatus } from './approval'
export { useToast } from './toast'
export type { ToastInput, ToastItem, ToastTone } from './toast'
export {
  SMOOTH_SCROLL_MEDIA_QUERY,
  SMOOTH_SCROLL_DEFAULTS,
  SCROLL_LOCK_CLASS,
  initSmoothScroll,
  disposeSmoothScroll,
  shouldPreventSmoothScroll,
  isReducedMotion,
  scrollTo,
  scrollToTop,
  lockScroll,
  unlockScroll,
  isScrollLocked,
  resizeSmoothScroll,
} from './scroll'
export type { SmoothScrollTargetOptions } from './scroll'
export { applyTheme, getSystemTheme, initTheme, isThemeMode, resolveTheme, THEME_STORAGE_KEY } from './theme'
export type { ThemeMode } from './theme'