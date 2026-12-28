import { get, post } from '@/utils/request'
import type { LoginResult, MeResult, SiteSettings, TwoFactorSetup } from '@/types/api'

export const fetchPublicSettings = () => get<SiteSettings>('/settings/public', undefined, { silent: true })
export const loginApi = (username: string, password: string) => post<LoginResult>('/auth/login', { username, password })
export const verify2faApi = (tempToken: string, code: string) => post<LoginResult>('/auth/2fa/verify', { tempToken, code })
export const fetchMe = () => get<MeResult>('/auth/me')
export const logoutApi = () => post<null>('/auth/logout', undefined, { silent: true })
export const changePasswordApi = (oldPassword: string, newPassword: string) =>
  post<unknown>('/auth/change-password', { oldPassword, newPassword })
export const fetch2faStatus = () => get<{ totpEnabled: boolean }>('/auth/2fa/status')
export const setup2fa = () => post<TwoFactorSetup>('/auth/2fa/setup')
export const enable2fa = (code: string) => post<unknown>('/auth/2fa/enable', { code })
export const disable2fa = (code: string, password: string) => post<unknown>('/auth/2fa/disable', { code, password })
