import { clearSession, getSession, setSession } from './session'
import type { AuthTokenResponse, Result } from './types'

const API_BASE = '/api/v1'

export class ApiError extends Error {
  readonly status: number
  readonly code: number | null

  constructor(message: string, status: number, code: number | null = null) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  /** 是否附带访问令牌，默认 true */
  auth?: boolean
  /** 跳过 401 自动刷新（登录、刷新、登出等认证接口使用） */
  skipRefresh?: boolean
  /** 额外请求头（如 Idempotency-Key），不得覆盖 Authorization/Accept/Content-Type */
  headers?: Record<string, string>
  signal?: AbortSignal
}

let refreshPromise: Promise<string | null> | null = null

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value)
}

async function parseEnvelope<T>(response: Response): Promise<Result<T>> {
  let payload: unknown
  try {
    payload = await response.json()
  } catch {
    throw new ApiError(
      response.status === 401
        ? '未登录或登录已过期'
        : response.status === 403
          ? '没有访问该资源的权限'
          : `服务响应格式异常（HTTP ${response.status}）`,
      response.status,
      null,
    )
  }
  if (
    isRecord(payload) &&
    typeof payload.code === 'number' &&
    typeof payload.message === 'string' &&
    'data' in payload
  ) {
    return payload as unknown as Result<T>
  }
  throw new ApiError(`服务响应格式异常（HTTP ${response.status}）`, response.status, null)
}

export async function refreshAccessToken(): Promise<string | null> {
  if (refreshPromise) return refreshPromise
  refreshPromise = (async () => {
    const session = getSession()
    if (!session?.refreshToken) {
      clearSession()
      return null
    }
    try {
      const response = await fetch(`${API_BASE}/auth/refresh`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({ refreshToken: session.refreshToken }),
      })
      if (!response.ok) {
        clearSession()
        return null
      }
      const envelope = await parseEnvelope<AuthTokenResponse>(response)
      if (
        envelope.code !== 0 ||
        !envelope.data?.accessToken ||
        !envelope.data?.refreshToken
      ) {
        clearSession()
        return null
      }
      setSession({
        accessToken: envelope.data.accessToken,
        refreshToken: envelope.data.refreshToken,
      })
      return envelope.data.accessToken
    } catch {
      clearSession()
      return null
    }
  })().finally(() => {
    refreshPromise = null
  })
  return refreshPromise
}

async function performFetch(path: string, options: RequestOptions): Promise<Response> {
  const headers = new Headers({ Accept: 'application/json' })
  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }
  if (options.auth !== false) {
    const token = getSession()?.accessToken
    if (token) {
      headers.set('Authorization', `Bearer ${token}`)
    }
  }
  for (const [name, value] of Object.entries(options.headers ?? {})) {
    const reserved = name.toLowerCase()
    if (reserved === 'authorization' || reserved === 'accept' || reserved === 'content-type') {
      continue
    }
    headers.set(name, value)
  }
  try {
    return await fetch(`${API_BASE}${path}`, {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw error
    }
    throw new ApiError('无法连接服务器，请确认后端服务已启动', 0, null)
  }
}

/**
 * 调用后端统一响应接口：自动附带 Bearer 令牌，访问令牌过期时单飞刷新并重试一次。
 */
export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const auth = options.auth !== false
  const canRefresh =
    auth &&
    !options.skipRefresh &&
    !path.startsWith('/auth/login') &&
    !path.startsWith('/auth/refresh')

  let response = await performFetch(path, options)

  if (response.status === 401 && canRefresh) {
    const nextToken = await refreshAccessToken()
    if (nextToken) {
      response = await performFetch(path, options)
    }
  }

  const envelope = await parseEnvelope<T>(response)
  if (!response.ok || envelope.code !== 0) {
    if (response.status === 401 && auth && !options.skipRefresh) {
      clearSession()
    }
    throw new ApiError(
      envelope.message || `请求失败（HTTP ${response.status}）`,
      response.status,
      envelope.code,
    )
  }
  return envelope.data
}