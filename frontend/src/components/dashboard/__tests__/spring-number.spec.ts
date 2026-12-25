import { describe, expect, it } from 'vitest'
import {
  COUNTER_EPSILON,
  COUNTER_SPRING,
  createSpringCounterState,
  stepSpringCounter,
} from '@/components/dashboard/spring-number'

describe('spring-number · 弹簧物理积分', () => {
  it('从 0 平滑启动、略带弹性并自动收敛到目标值', () => {
    let state = createSpringCounterState(0, false)
    let maxValue = 0
    let settledFrame = -1

    for (let frame = 0; frame < 300; frame += 1) {
      state = stepSpringCounter(state, 100, 1 / 60, COUNTER_SPRING, COUNTER_EPSILON)
      expect(Number.isFinite(state.value)).toBe(true)
      expect(Number.isFinite(state.velocity)).toBe(true)
      maxValue = Math.max(maxValue, state.value)
      if (frame === 0) {
        // 第一帧不会机械跳到目标值
        expect(state.value).toBeGreaterThan(0)
        expect(state.value).toBeLessThan(100)
        expect(state.settled).toBe(false)
      }
      if (state.settled) {
        settledFrame = frame
        break
      }
    }

    expect(settledFrame).toBeGreaterThan(10)
    expect(settledFrame).toBeLessThan(180)
    expect(state.settled).toBe(true)
    expect(state.value).toBe(100)
    expect(state.velocity).toBe(0)
    expect(maxValue).toBeGreaterThanOrEqual(100)
    expect(maxValue).toBeLessThan(105)
  })

  it('使用子步进限制超大帧间隔，不产生发散或非有限值', () => {
    const state = stepSpringCounter(createSpringCounterState(0, false), 50, 5)
    expect(Number.isFinite(state.value)).toBe(true)
    expect(Number.isFinite(state.velocity)).toBe(true)
    expect(state.value).toBeGreaterThan(0)
    expect(state.value).toBeLessThan(50)
  })

  it('非法目标与非有限状态安全兜底', () => {
    const invalidTarget = stepSpringCounter(createSpringCounterState(10, false), Number.NaN, 1 / 60)
    expect(invalidTarget).toEqual({ value: 0, velocity: 0, settled: true })

    const malformed = stepSpringCounter(
      { value: Number.NaN, velocity: Number.POSITIVE_INFINITY, settled: false },
      20,
      1 / 60,
    )
    expect(Number.isFinite(malformed.value)).toBe(true)
    expect(Number.isFinite(malformed.velocity)).toBe(true)

    const alreadySettled = createSpringCounterState(12, true)
    expect(stepSpringCounter(alreadySettled, 12, 1 / 60)).toBe(alreadySettled)
  })

  it('接近目标时按 epsilon 吸附到目标并标记 settled', () => {
    const state = stepSpringCounter(
      { value: 99.998, velocity: 0.01, settled: false },
      100,
      1 / 60,
      COUNTER_SPRING,
      0.005,
    )
    expect(state.settled).toBe(true)
    expect(state.value).toBe(100)
  })
})