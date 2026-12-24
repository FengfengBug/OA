/** 后端统一响应与 RBAC 相关数据结构。 */

export interface Result<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export interface UserProfile {
  id: number
  username: string
  realName: string
  nickname: string | null
  avatarUrl: string | null
  deptId: number | null
  deptName: string | null
  roles: string[]
}

export interface AuthTokenResponse {
  tokenType: string
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserProfile
}

export interface CurrentUserResponse {
  user: UserProfile
  permissions: string[]
}

export type MenuType = 'M' | 'C' | 'F'

export interface MenuNode {
  id: number
  parentId: number
  name: string
  type: MenuType
  path: string | null
  component: string | null
  redirect: string | null
  permission: string | null
  icon: string | null
  sortOrder: number
  visible: number
  children: MenuNode[]
}