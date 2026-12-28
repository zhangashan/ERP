import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { fetchMe, loginApi, logoutApi, verify2faApi } from '@/api/auth'
import type { LoginResult, MenuNode, UserInfo, WarehouseOption } from '@/types/api'
import { SUPER_ADMIN_ROLE } from '@/constants/permissions'
import { clearSensitiveStorage, readStorage, STORAGE_KEYS, writeStorage } from '@/utils/storage'

export type PermissionInput = string | readonly string[]

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(readStorage<string>(STORAGE_KEYS.token, ''))
  const user = ref<UserInfo | null>(null)
  const permissions = ref<string[]>([])
  const menus = ref<MenuNode[]>([])
  const aiEnabled = ref(true)
  const loaded = ref(false)
  const tempToken = ref('')

  const isLoggedIn = computed(() => !!token.value)
  const roleCode = computed(() => user.value?.roleCode ?? '')
  const roleName = computed(() => user.value?.roleName ?? '')
  const isSuperAdmin = computed(() => roleCode.value === SUPER_ADMIN_ROLE)
  const allWarehouses = computed(() => user.value?.allWarehouses ?? isSuperAdmin.value)
  const warehouses = computed<WarehouseOption[]>(() => user.value?.warehouses ?? [])
  const warehouseIds = computed<number[]>(() =>
    user.value?.warehouses ? user.value.warehouses.map((w) => w.id) : (user.value?.warehouseIds ?? [])
  )

  /** 数组默认任一命中即放行；传 mode='all' 要求全部命中 */
  function hasPermission(code: PermissionInput | null | undefined, mode: 'any' | 'all' = 'any'): boolean {
    if (!code || (Array.isArray(code) && code.length === 0)) return true
    if (isSuperAdmin.value) return true
    const codes = typeof code === 'string' ? [code] : code
    return mode === 'all' ? codes.every((c) => permissions.value.includes(c)) : codes.some((c) => permissions.value.includes(c))
  }

  function setToken(value: string, expiresIn?: number) {
    token.value = value
    writeStorage(STORAGE_KEYS.token, value)
    if (expiresIn) writeStorage(STORAGE_KEYS.tokenExpiresAt, Date.now() + expiresIn * 1000)
  }

  async function acceptLogin(result: LoginResult) {
    if (!result.accessToken) throw new Error('登录响应缺少 accessToken')
    setToken(result.accessToken, result.expiresIn)
    user.value = result.user ?? null
    tempToken.value = ''
    try {
      await loadProfile()
    } catch (e) {
      clearSession()
      throw e
    }
  }

  /** 返回 true 表示需要进入 2FA 步骤 */
  async function login(username: string, password: string): Promise<boolean> {
    const result = await loginApi(username, password)
    if (result.requires2fa) {
      tempToken.value = result.tempToken ?? ''
      return true
    }
    await acceptLogin(result)
    return false
  }

  async function verify2fa(code: string) {
    if (!tempToken.value) throw new Error('验证已失效，请重新登录')
    await acceptLogin(await verify2faApi(tempToken.value, code))
  }

  function cancel2fa() {
    tempToken.value = ''
  }

  async function loadProfile() {
    const me = await fetchMe()
    user.value = me.user
    permissions.value = me.permissions ?? []
    menus.value = me.menus ?? []
    aiEnabled.value = me.aiEnabled !== false
    loaded.value = true
  }

  function setTotpEnabled(enabled: boolean) {
    if (user.value) user.value.totpEnabled = enabled
  }

  function clearSession() {
    token.value = ''
    user.value = null
    permissions.value = []
    menus.value = []
    aiEnabled.value = true
    loaded.value = false
    tempToken.value = ''
    clearSensitiveStorage()
  }

  async function logout() {
    try {
      if (token.value) await logoutApi()
    } catch {
      /* 本地清理优先 */
    } finally {
      clearSession()
    }
  }

  function isTokenExpired() {
    const exp = readStorage<number>(STORAGE_KEYS.tokenExpiresAt, 0)
    return !!exp && Date.now() >= exp
  }

  return {
    token, user, permissions, menus, aiEnabled, loaded, tempToken,
    isLoggedIn, roleCode, roleName, isSuperAdmin, allWarehouses, warehouses, warehouseIds,
    hasPermission, login, verify2fa, cancel2fa, loadProfile, setTotpEnabled, clearSession, logout, isTokenExpired
  }
})
