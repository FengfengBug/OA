import { apiRequest } from './http'
import type { AuthTokenResponse, CurrentUserResponse, MenuNode } from './types'

export function loginApi(username: string, password: string): Promise<AuthTokenResponse> {
  return apiRequest<AuthTokenResponse>('/auth/login', {
    method: 'POST',
    body: { username, password },
    auth: false,
    skipRefresh: true,
  })
}

export function logoutApi(refreshToken: string): Promise<void> {
  return apiRequest<void>('/auth/logout', {
    method: 'POST',
    body: { refreshToken },
    skipRefresh: true,
  })
}

export function getMeApi(): Promise<CurrentUserResponse> {
  return apiRequest<CurrentUserResponse>('/auth/me')
}

export function getMyMenusApi(): Promise<MenuNode[]> {
  return apiRequest<MenuNode[]>('/auth/menus')
}