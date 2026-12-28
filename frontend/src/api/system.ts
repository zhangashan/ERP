import { del, get, post, put, uploadFile } from '@/utils/request'
import type { MenuNode, PageResult, SiteSettings, WarehouseOption } from '@/types/api'

export type UserStatus = 'ACTIVE' | 'DISABLED'

export interface SystemUser {
  id: number
  username: string
  displayName: string
  status: UserStatus
  roleId?: number | null
  roleName?: string | null
  roleCode?: string | null
  warehouses?: WarehouseOption[]
  warehouseIds?: number[]
  twoFactorEnabled?: boolean
  isBuiltin?: boolean
  createdAt?: string
}

export interface UserQuery {
  username?: string
  displayName?: string
  roleId?: number | ''
  status?: UserStatus | ''
  page?: number
  pageSize?: number
}

export interface CreateUserPayload {
  username: string
  password: string
  displayName: string
  status: UserStatus
  roleId: number
  warehouseIds: number[]
}

export interface UpdateUserPayload {
  displayName: string
  status: UserStatus
}

export interface AssignUserPayload {
  roleId: number
  warehouseIds: number[]
}

export const listUsers = (params: UserQuery) =>
  get<PageResult<SystemUser>>('/system/users', {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10,
    ...(params.username?.trim() ? { username: params.username.trim() } : {}),
    ...(params.displayName?.trim() ? { displayName: params.displayName.trim() } : {}),
    ...(params.roleId !== '' && params.roleId !== undefined ? { roleId: params.roleId } : {}),
    ...(params.status ? { status: params.status } : {})
  })

export const createUser = (data: CreateUserPayload) => post<SystemUser>('/system/users', data)

export const updateUser = (id: number, data: UpdateUserPayload) => put<SystemUser>(`/system/users/${id}`, data)

export const assignUser = (id: number, data: AssignUserPayload) => put<void>(`/system/users/${id}/assign`, data)

export const resetUserPassword = (id: number, newPassword: string) =>
  post<void>(`/system/users/${id}/reset-password`, { newPassword })

export const disableUser2fa = (id: number) => post<void>(`/system/users/${id}/disable-2fa`)

export const deleteUser = (id: number) => del<void>(`/system/users/${id}`)

export interface SystemRole {
  id: number
  name: string
  code: string
  description?: string | null
  userCount?: number
  isBuiltin?: boolean
  createdAt?: string
}

export interface RoleQuery {
  name?: string
  code?: string
  page?: number
  pageSize?: number
}

export interface RolePayload {
  name: string
  code: string
  description?: string | null
}

export const listRoles = (params: RoleQuery) =>
  get<PageResult<SystemRole>>('/system/roles', {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10,
    ...(params.name?.trim() ? { name: params.name.trim() } : {}),
    ...(params.code?.trim() ? { code: params.code.trim() } : {})
  })

export const createRole = (data: RolePayload) => post<SystemRole>('/system/roles', data)

export const updateRole = (id: number, data: RolePayload) => put<SystemRole>(`/system/roles/${id}`, data)

export const deleteRole = (id: number) => del<void>(`/system/roles/${id}`)

export async function getRoleMenus(id: number): Promise<number[]> {
  const res = await get<{ menuIds?: number[] } | number[]>(`/system/roles/${id}/menus`)
  if (Array.isArray(res)) return res
  return Array.isArray(res?.menuIds) ? res.menuIds : []
}

export const saveRoleMenus = (id: number, menuIds: number[]) =>
  put<void>(`/system/roles/${id}/menus`, { menuIds })

export interface MenuPayload {
  parentId: number
  type: 1 | 2 | 3
  name: string
  path?: string | null
  component?: string | null
  permission?: string | null
  icon?: string | null
  sort: number
}

export async function listMenus(params?: { name?: string }): Promise<MenuNode[]> {
  const res = await get<MenuNode[] | { list?: MenuNode[] }>(
    '/system/menus',
    params?.name?.trim() ? { name: params.name.trim() } : undefined
  )
  return Array.isArray(res) ? res : (res?.list ?? [])
}

export const createMenu = (data: MenuPayload) => post<MenuNode>('/system/menus', data)

export const updateMenu = (id: number, data: MenuPayload) => put<MenuNode>(`/system/menus/${id}`, data)

export const deleteMenu = (id: number) => del<void>(`/system/menus/${id}`)

export type AiProtocol = 'chat_completions' | 'responses'
export type ApiKeySource = 'database' | 'env' | 'none'

export interface SiteSettingsForm {
  siteLogo: string
  siteFavicon: string
  siteName: string
  siteShortName: string
  companyName: string
  contactEmail: string
  siteDescription: string
  loginTitle: string
  loginFeatureTags: string[]
  loginDescription: string
  copyright: string
}

export interface AiSettingsInfo {
  aiEnabled: boolean
  aiProtocol: AiProtocol
  aiBaseUrl: string
  aiModel: string
  aiTimeoutMs: number
  apiKeyMasked?: string | null
  apiKeyConfigured?: boolean
  apiKeySource?: ApiKeySource
}

export interface AiSettingsPayload {
  aiEnabled: boolean
  aiProtocol: AiProtocol
  aiBaseUrl: string
  aiModel: string
  aiTimeoutMs: number
  apiKey?: string
  clearApiKey?: boolean
}

export interface SystemParamsSettings {
  inventoryWarningThreshold: number
}

export interface SystemSettingsBundle {
  site: Partial<SiteSettings>
  ai: Partial<AiSettingsInfo>
  params: Partial<SystemParamsSettings>
}

export const getSystemSettings = () => get<SystemSettingsBundle>('/system/settings')

export const saveSiteSettings = (data: SiteSettingsForm) => put<SiteSettings>('/system/settings/site', data)

export const saveAiSettings = (data: AiSettingsPayload) => put<AiSettingsInfo>('/system/settings/ai', data)

export async function fetchAiModels(data: { aiBaseUrl: string; apiKey?: string }): Promise<string[]> {
  const res = await post<{ models?: string[] } | string[]>('/system/settings/ai/models', data)
  if (Array.isArray(res)) return res
  return Array.isArray(res?.models) ? res.models : []
}

export const saveSystemParams = (data: SystemParamsSettings) =>
  put<SystemParamsSettings>('/system/settings/params', data)

export const uploadSiteImage = (file: File) => uploadFile(file, 'site')
