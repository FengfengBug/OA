export type ThemeMode = 'dark' | 'light'

/**
 * 本地持久化主题的 localStorage key；index.html 的首屏内联脚本使用同一 key。
 */
export const THEME_STORAGE_KEY = 'oa-theme'

export function isThemeMode(value: unknown): value is ThemeMode {
  return value === 'dark' || value === 'light'
}

export function getSystemTheme(): ThemeMode {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return 'dark'
  }
  return window.matchMedia('(prefers-color-scheme: light)').matches ? 'light' : 'dark'
}

export function resolveTheme(): ThemeMode {
  try {
    const stored = window.localStorage.getItem(THEME_STORAGE_KEY)
    return isThemeMode(stored) ? stored : getSystemTheme()
  } catch {
    return getSystemTheme()
  }
}

function syncThemeColorMeta(theme: ThemeMode): void {
  const meta = document.querySelector<HTMLMetaElement>('meta[name="theme-color"]')
  if (!meta) return
  const token = theme === 'dark' ? '--bg-dark' : '--bg-light'
  const value = window.getComputedStyle(document.documentElement).getPropertyValue(token).trim()
  if (value) meta.content = value
}

export function applyTheme(theme: ThemeMode, options: { persist?: boolean } = {}): void {
  const root = document.documentElement
  root.dataset.theme = theme
  root.style.colorScheme = theme
  syncThemeColorMeta(theme)

  if (options.persist) {
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, theme)
    } catch {
      // 隐私模式或禁用 localStorage 时仅影响持久化，不阻塞主题切换
    }
  }
}

export function initTheme(): ThemeMode {
  const theme = resolveTheme()
  applyTheme(theme)
  return theme
}