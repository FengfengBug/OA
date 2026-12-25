/**
 * Task8.3 数字 spring 计数：二阶弹簧-阻尼积分器。
 * 使用半隐式欧拉 + 小步长子步进，保证不同刷新率下结果一致、不过冲失控。
 */
export interface SpringCounterConfig {
  stiffness: number
  damping: number
  mass: number
}

export interface SpringCounterState {
  value: number
  velocity: number
  settled: boolean
}

/** 统计数字专用弹簧：略带弹性、快速收敛，适合 KPI 金额/百分比/耗时计数。 */
export const COUNTER_SPRING: SpringCounterConfig = {
  stiffness: 300,
  damping: 28,
  mass: 1,
}

/** 默认收敛阈值（两位小数展示稳定所需的数值精度）。 */
export const COUNTER_EPSILON = 0.005

const MAX_FRAME_SECONDS = 0.05
const SUBSTEP_SECONDS = 0.004

export function createSpringCounterState(
  value = 0,
  settled = true,
): SpringCounterState {
  return {
    value: Number.isFinite(value) ? value : 0,
    velocity: 0,
    settled,
  }
}

export function stepSpringCounter(
  state: SpringCounterState,
  target: number,
  deltaSeconds: number,
  config: SpringCounterConfig = COUNTER_SPRING,
  epsilon: number = COUNTER_EPSILON,
): SpringCounterState {
  if (!Number.isFinite(target)) return createSpringCounterState(0, true)
  const safeEpsilon = Number.isFinite(epsilon) && epsilon > 0 ? epsilon : COUNTER_EPSILON
  if (state.settled && state.value === target) return state

  const dt = Number.isFinite(deltaSeconds)
    ? Math.min(MAX_FRAME_SECONDS, Math.max(0, deltaSeconds))
    : 0
  const mass = Number.isFinite(config.mass) && config.mass > 0 ? config.mass : 1
  const stiffness = Number.isFinite(config.stiffness) ? Math.max(0, config.stiffness) : 300
  const damping = Number.isFinite(config.damping) ? Math.max(0, config.damping) : 28
  const steps = Math.max(1, Math.ceil(dt / SUBSTEP_SECONDS))
  const h = dt / steps

  let value = Number.isFinite(state.value) ? state.value : 0
  let velocity = Number.isFinite(state.velocity) ? state.velocity : 0

  for (let index = 0; index < steps; index += 1) {
    const acceleration = (stiffness * (target - value) - damping * velocity) / mass
    velocity += acceleration * h
    value += velocity * h
  }

  if (!Number.isFinite(value) || !Number.isFinite(velocity)) {
    return createSpringCounterState(target, true)
  }

  const velocityTolerance = Math.max(0.05, safeEpsilon * 24)
  if (Math.abs(target - value) <= safeEpsilon && Math.abs(velocity) <= velocityTolerance) {
    return createSpringCounterState(target, true)
  }

  return { value, velocity, settled: false }
}