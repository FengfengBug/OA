/// <reference types="node" />
// @vitest-environment node
import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'

const css = readFileSync(new URL('../tokens.css', import.meta.url), 'utf8').replace(
  /\/\*[\s\S]*?\*\//g,
  '',
)

function findBlock(predicate: (selector: string) => boolean): string {
  const blocks = css.matchAll(/([^{}]+)\{([^{}]*)\}/g)
  for (const block of blocks) {
    const selector = block[1] ?? ''
    if (predicate(selector.trim())) return block[2] ?? ''
  }
  throw new Error('未找到匹配的令牌块')
}

function parseDeclarations(block: string): Record<string, string> {
  const declarations: Record<string, string> = {}
  for (const line of block.split(';')) {
    const match = line.match(/--([\w-]+)\s*:\s*([^\n]+)/)
    if (!match) continue
    declarations[match[1]!] = match[2]!.trim()
  }
  return declarations
}

const baseVars = parseDeclarations(findBlock((selector) => selector === ':root'))
const darkVars = {
  ...baseVars,
  ...parseDeclarations(findBlock((selector) => selector.includes("[data-theme='dark']"))),
}
const lightVars = {
  ...baseVars,
  ...parseDeclarations(
    findBlock(
      (selector) =>
        selector.includes("[data-theme='light']") && !selector.includes("[data-theme='dark']"),
    ),
  ),
}
const themes = { dark: darkVars, light: lightVars }
const solidSurfaces = [
  'bg-base',
  'bg-elevated',
  'surface-card',
  'surface-content',
  'surface-control',
  'bg-subtle',
  'bg-muted',
]

function resolveColor(vars: Record<string, string>, name: string, seen = new Set<string>()): string {
  if (seen.has(name)) throw new Error(`令牌循环引用：${name}`)
  seen.add(name)
  const raw = vars[name]
  if (!raw) throw new Error(`缺少令牌：--${name}`)
  const reference = raw.match(/^var\(--([\w-]+)\)$/)
  if (reference) return resolveColor(vars, reference[1]!, seen)
  const hex = raw.match(/#[0-9a-fA-F]{6}/)?.[0]
  if (!hex) throw new Error(`令牌 --${name} 不是可计算颜色：${raw}`)
  return hex
}

function luminance(hex: string): number {
  const channels = [0, 2, 4].map((index) => parseInt(hex.slice(1 + index, 3 + index), 16) / 255)
  const linear = channels.map((channel) =>
    channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4),
  )
  return 0.2126 * linear[0]! + 0.7152 * linear[1]! + 0.0722 * linear[2]!
}

function contrast(foreground: string, background: string): number {
  const high = Math.max(luminance(foreground), luminance(background))
  const low = Math.min(luminance(foreground), luminance(background))
  return (high + 0.05) / (low + 0.05)
}

describe('design token contrast (WCAG 2.1 AA)', () => {
  it('keeps primary/secondary/tertiary/quaternary text at 4.5:1 or above on every solid surface in both themes', () => {
    const textTokens = ['text-primary', 'text-secondary', 'text-tertiary', 'text-quaternary']
    for (const [themeName, vars] of Object.entries(themes)) {
      for (const surface of solidSurfaces) {
        for (const token of textTokens) {
          const ratio = contrast(
            resolveColor(vars, token),
            resolveColor(vars, surface),
          )
          expect(
            ratio,
            `${themeName}: --${token} on --${surface} = ${ratio.toFixed(2)}:1`,
          ).toBeGreaterThanOrEqual(4.5)
        }
      }
    }
  })

  it('keeps semantic ink tokens at 4.5:1 or above on every solid surface in both themes', () => {
    const semanticTokens = [
      'accent-blue-ink',
      'success-ink',
      'warning-ink',
      'danger-ink',
    ]
    for (const [themeName, vars] of Object.entries(themes)) {
      for (const surface of solidSurfaces) {
        for (const token of semanticTokens) {
          const ratio = contrast(
            resolveColor(vars, token),
            resolveColor(vars, surface),
          )
          expect(
            ratio,
            `${themeName}: --${token} on --${surface} = ${ratio.toFixed(2)}:1`,
          ).toBeGreaterThanOrEqual(4.5)
        }
      }
    }
  })

  it('keeps focus rings at 3:1 or above against surfaces and primary button labels at 4.5:1 or above', () => {
    for (const [themeName, vars] of Object.entries(themes)) {
      for (const surface of solidSurfaces) {
        const ratio = contrast(
          resolveColor(vars, 'focus-ring'),
          resolveColor(vars, surface),
        )
        expect(
          ratio,
          `${themeName}: --focus-ring on --${surface} = ${ratio.toFixed(2)}:1`,
        ).toBeGreaterThanOrEqual(3)
      }
    }
    for (const background of ['accent-blue-deep', 'accent-blue-deep-2']) {
      const ratio = contrast(
        resolveColor(darkVars, 'text-on-accent'),
        resolveColor(darkVars, background),
      )
      expect(
        ratio,
        `--text-on-accent on --${background} = ${ratio.toFixed(2)}:1`,
      ).toBeGreaterThanOrEqual(4.5)
    }
  })
})