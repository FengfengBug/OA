/**
 * 与 tokens.css 保持一致的弹簧预设。
 * CSS 变量无法直接传给 motion-v 的 transition 对象，故在此维护同一组数值。
 */
export const springPresets = {
  press: { type: 'spring', stiffness: 400, damping: 28, mass: 1 },
  modal: { type: 'spring', stiffness: 420, damping: 34, mass: 0.9 },
  toast: { type: 'spring', stiffness: 480, damping: 30, mass: 0.8 },
  tab: { type: 'spring', stiffness: 380, damping: 32, mass: 1 },
} as const

export type SpringPresetName = keyof typeof springPresets