import { computed, readonly, ref } from 'vue'

export const MOBILE_BREAKPOINT = 768

const width = ref(typeof window === 'undefined' ? 1280 : window.innerWidth)
const touch = ref(false)
let initialized = false

function init() {
  if (initialized || typeof window === 'undefined') return
  initialized = true
  const coarse = window.matchMedia('(hover: none), (pointer: coarse)')
  touch.value = coarse.matches
  coarse.addEventListener('change', (e) => (touch.value = e.matches))
  window.addEventListener('resize', () => (width.value = window.innerWidth), { passive: true })
}

export function useBreakpoint() {
  init()
  const isMobile = computed(() => width.value < MOBILE_BREAKPOINT)
  const isDesktop = computed(() => !isMobile.value)
  /** 移动端或触屏设备：hover 交互改为点击触发 */
  const clickOnly = computed(() => isMobile.value || touch.value)
  const hoverTrigger = computed<'click' | 'hover'>(() => (clickOnly.value ? 'click' : 'hover'))
  return { width: readonly(width), isMobile, isDesktop, clickOnly, hoverTrigger }
}
