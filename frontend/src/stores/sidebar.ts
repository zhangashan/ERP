import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { readStorage, removeStorage, STORAGE_KEYS, writeStorage } from '@/utils/storage'
import { buildNavItems, type NavItem } from '@/router/menu'
import { useAuthStore } from './auth'

export const SIDEBAR_MIN = 200
export const SIDEBAR_MAX = 360
export const SIDEBAR_DEFAULT = 248
export const SIDEBAR_COLLAPSED = 68

const clamp = (w: number) => Math.min(SIDEBAR_MAX, Math.max(SIDEBAR_MIN, Math.round(w)))

export const useSidebarStore = defineStore('sidebar', () => {
  const auth = useAuthStore()
  const collapsed = ref(readStorage<boolean>(STORAGE_KEYS.sidebarCollapsed, false))
  const width = ref(clamp(readStorage<number>(STORAGE_KEYS.sidebarWidth, SIDEBAR_DEFAULT)))
  const resizing = ref(false)
  const order = ref<string[]>(readStorage<string[]>(STORAGE_KEYS.menuOrder, []))
  const mobileOpen = ref(false)
  const securityOpen = ref(false)

  const currentWidth = computed(() => (collapsed.value ? SIDEBAR_COLLAPSED : width.value))

  const baseItems = computed(() => buildNavItems(auth.menus, (c) => auth.hasPermission(c), auth.aiEnabled))

  const validSavedOrder = computed<string[]>(() => {
    if (!Array.isArray(order.value) || !order.value.length) return []
    const currentKeys = new Set(baseItems.value.map((i) => i.key))
    // 兼容旧版平铺 localStorage 排序缓存：若与当前三大类 key 无交集，则自动忽略旧缓存，保证 AI 排第一
    const matched = order.value.filter((k) => currentKeys.has(k))
    return matched.length ? matched : []
  })

  const items = computed<NavItem[]>(() => {
    const saved = validSavedOrder.value
    if (!saved.length) return baseItems.value
    const rank = new Map(saved.map((k, i) => [k, i]))
    return baseItems.value
      .map((item, i) => ({ item, r: rank.get(item.key) ?? saved.length + i }))
      .sort((a, b) => a.r - b.r)
      .map((x) => x.item)
  })

  const hasCustomOrder = computed(() => validSavedOrder.value.length > 0)

  function setCollapsed(v: boolean) {
    collapsed.value = v
    writeStorage(STORAGE_KEYS.sidebarCollapsed, v)
  }
  const toggleCollapsed = () => setCollapsed(!collapsed.value)

  function setWidth(w: number, persist = false) {
    width.value = clamp(w)
    if (persist) writeStorage(STORAGE_KEYS.sidebarWidth, width.value)
  }

  function setOrder(keys: string[]) {
    order.value = keys
    writeStorage(STORAGE_KEYS.menuOrder, keys)
  }

  function resetOrder() {
    order.value = []
    removeStorage(STORAGE_KEYS.menuOrder)
  }

  return { collapsed, width, resizing, mobileOpen, securityOpen, currentWidth, items, hasCustomOrder, setCollapsed, toggleCollapsed, setWidth, setOrder, resetOrder }
})
