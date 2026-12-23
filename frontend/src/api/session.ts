/**
 * 登录会话存储：仅保存访问令牌与刷新令牌。
 *
 * 说明：演示项目将令牌持久化到 localStorage 以支持刷新后恢复登录态；
 * 生产环境建议将刷新令牌改为 HttpOnly + Secure + SameSite Cookie，降低 XSS 窃取风险。
 */

export interface AuthSession {
  accessToken: string
  refreshToken: string
}

type SessionListener = (session: AuthSession | null) => void

const STORAGE_KEY = 'oa.auth.session'
const listeners = new Set<SessionListener>()
let cached: AuthSession | null | undefined

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function readSession(): AuthSession | null {
  if (typeof window === 'undefined') return null
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed: unknown = JSON.parse(raw)
    if (
      isRecord(parsed) &&
      typeof parsed.accessToken === 'string' &&
      parsed.accessToken.length > 0 &&
      typeof parsed.refreshToken === 'string' &&
      parsed.refreshToken.length > 0
    ) {
      return { accessToken: parsed.accessToken, refreshToken: parsed.refreshToken }
    }
  } catch {
    // 本地存储不可用或内容损坏时按未登录处理
  }
  try {
    window.localStorage.removeItem(STORAGE_KEY)
  } catch {
    // 忽略清理异常
  }
  return null
}

function notify(session: AuthSession | null) {
  for (const listener of listeners) {
    listener(session)
  }
}

export function getSession(): AuthSession | null {
  if (cached === undefined) {
    cached = readSession()
  }
  return cached
}

export function setSession(session: AuthSession): void {
  cached = { accessToken: session.accessToken, refreshToken: session.refreshToken }
  if (typeof window !== 'undefined') {
    try {
      window.localStorage.setItem(STORAGE_KEY, JSON.stringify(cached))
    } catch {
      // 存储失败时仍保留内存会话
    }
  }
  notify(cached)
}

export function clearSession(): void {
  const changed = cached !== null
  cached = null
  if (typeof window !== 'undefined') {
    try {
      window.localStorage.removeItem(STORAGE_KEY)
    } catch {
      // 忽略清理异常
    }
  }
  if (changed) {
    notify(null)
  }
}

export function subscribeSession(listener: SessionListener): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}