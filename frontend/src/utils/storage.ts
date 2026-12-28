function parseStored<T>(raw: string | null, fallback: T): T {
  if (raw === null) return fallback
  try {
    return JSON.parse(raw) as T
  } catch {
    return fallback
  }
}

export const STORAGE_KEYS = {
  token: 'smart-erp:token',
  tokenExpiresAt: 'smart-erp:token-expires-at',
  site: 'smart-erp:site',
  theme: 'smart-erp:theme',
  sidebarCollapsed: 'smart-erp:sidebar-collapsed',
  sidebarWidth: 'smart-erp:sidebar-width',
  menuOrder: 'smart-erp:menu-order',
  aiSession: 'smart-erp:ai-session'
} as const

/** Access Token 仅放 sessionStorage：同标签页刷新可保持，关闭标签页即销毁。 */
const SESSION_TOKEN_KEYS = new Set<string>([STORAGE_KEYS.token, STORAGE_KEYS.tokenExpiresAt])

function readTokenStorage<T>(key: string, fallback: T): T {
  try {
    const sessionRaw = sessionStorage.getItem(key)
    if (sessionRaw !== null) {
      try {
        localStorage.removeItem(key)
      } catch {
        /* storage unavailable */
      }
      return parseStored(sessionRaw, fallback)
    }
    // 一次性迁移旧版 localStorage 令牌，随后删除持久化副本
    const legacy = localStorage.getItem(key)
    if (legacy !== null) {
      try {
        sessionStorage.setItem(key, legacy)
      } catch {
        /* storage unavailable */
      }
      try {
        localStorage.removeItem(key)
      } catch {
        /* storage unavailable */
      }
      return parseStored(legacy, fallback)
    }
    return fallback
  } catch {
    return fallback
  }
}

export function readStorage<T>(key: string, fallback: T): T {
  if (SESSION_TOKEN_KEYS.has(key)) return readTokenStorage(key, fallback)
  try {
    return parseStored(localStorage.getItem(key), fallback)
  } catch {
    return fallback
  }
}

export function writeStorage(key: string, value: unknown) {
  const raw = JSON.stringify(value)
  if (SESSION_TOKEN_KEYS.has(key)) {
    try {
      sessionStorage.setItem(key, raw)
    } catch {
      /* storage unavailable */
    }
    try {
      localStorage.removeItem(key)
    } catch {
      /* storage unavailable */
    }
    return
  }
  try {
    localStorage.setItem(key, raw)
  } catch {
    /* storage unavailable */
  }
}

export function removeStorage(key: string) {
  try {
    localStorage.removeItem(key)
  } catch {
    /* storage unavailable */
  }
  if (SESSION_TOKEN_KEYS.has(key)) {
    try {
      sessionStorage.removeItem(key)
    } catch {
      /* storage unavailable */
    }
  }
}

/** 退出登录 / 401 时清除令牌、过期时间与 AI 会话缓存，同时扫掉两种存储中的旧键。 */
export function clearSensitiveStorage() {
  const keys = [STORAGE_KEYS.token, STORAGE_KEYS.tokenExpiresAt, STORAGE_KEYS.aiSession]
  for (const key of keys) {
    try {
      localStorage.removeItem(key)
    } catch {
      /* storage unavailable */
    }
    try {
      sessionStorage.removeItem(key)
    } catch {
      /* storage unavailable */
    }
  }
}
