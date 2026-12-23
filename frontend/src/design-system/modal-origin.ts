export interface ModalOrigin {
  x: number
  y: number
}

/**
 * 取触发事件的视口坐标，供 SpringModal 计算从触发点展开的 transform-origin。
 */
export function getPointerOrigin(event: MouseEvent | PointerEvent): ModalOrigin {
  return { x: event.clientX, y: event.clientY }
}