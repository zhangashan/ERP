import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { PAGE_BY_PATH, PAGE_MODULES, resolveView } from './modules'
import { DEFAULT_MENUS, firstAllowedPath, flattenPages } from './menu'

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    permission?: string
    public?: boolean
    requiresAi?: boolean
    component?: string
    fullBleed?: boolean
  }
}

const constantRoutes: RouteRecordRaw[] = [
  { path: '/login', name: 'Login', component: () => import('@/views/login/index.vue'), meta: { title: '登录', public: true } },
  {
    path: '/',
    name: 'Layout',
    component: () => import('@/layouts/AppLayout.vue'),
    children: [
      { path: '403', name: 'Forbidden', component: () => import('@/views/error/ErrorPage.vue'), props: { code: 403 }, meta: { title: '无权访问' } }
    ]
  }
]

export const router = createRouter({
  history: createWebHistory(),
  routes: constantRoutes,
  scrollBehavior: () => ({ top: 0 })
})

let removers: Array<() => void> = []
let dynamicReady = false

export function resetDynamicRoutes() {
  removers.forEach((r) => r())
  removers = []
  dynamicReady = false
}

/** 依据 RBAC 菜单树动态注册路由；契约中的 13 个页面全部登记，无权限的页面由守卫拦截到 403 */
export function setupDynamicRoutes() {
  const auth = useAuthStore()
  resetDynamicRoutes()
  const add = (route: RouteRecordRaw) => removers.push(router.addRoute('Layout', route))

  add({
    path: 'ai',
    name: 'Ai',
    component: () => import('@/views/ai/index.vue'),
    meta: { title: 'AI 助手', requiresAi: true, fullBleed: true }
  })

  const menuPages = new Map(flattenPages(auth.menus.length ? auth.menus : DEFAULT_MENUS).map((m) => [m.path!, m]))

  for (const mod of PAGE_MODULES) {
    const menu = menuPages.get(mod.path)
    add({
      path: mod.path.slice(1),
      name: mod.name,
      component: resolveView(mod.component),
      meta: { title: menu?.name || mod.title, permission: mod.permission, component: mod.component }
    })
  }

  for (const [path, menu] of menuPages) {
    if (PAGE_BY_PATH.has(path) || path === '/ai' || path === '/login') continue
    add({
      path: path.replace(/^\//, ''),
      name: `Menu${menu.id}`,
      component: resolveView(menu.component),
      meta: { title: menu.name, permission: menu.permission || undefined, component: menu.component || undefined }
    })
  }

  add({
    path: ':pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/error/ErrorPage.vue'),
    props: { code: 404 },
    meta: { title: '页面不存在' }
  })
  dynamicReady = true
}

export function homePath() {
  const auth = useAuthStore()
  return firstAllowedPath((c) => auth.hasPermission(c), auth.aiEnabled)
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (auth.isLoggedIn && auth.isTokenExpired()) {
    auth.clearSession()
    resetDynamicRoutes()
  }

  if (to.meta.public) {
    if (to.name === 'Login' && auth.isLoggedIn) return { path: '/' }
    return true
  }

  if (!auth.isLoggedIn) {
    if (dynamicReady) resetDynamicRoutes()
    return { path: '/login', query: to.fullPath !== '/' ? { redirect: to.fullPath } : {} }
  }

  if (!auth.loaded) {
    try {
      await auth.loadProfile()
    } catch {
      auth.clearSession()
      resetDynamicRoutes()
      return { path: '/login', query: to.fullPath !== '/' ? { redirect: to.fullPath } : {} }
    }
  }

  if (!dynamicReady) {
    setupDynamicRoutes()
    return { path: to.path, query: to.query, hash: to.hash, replace: true }
  }

  if (to.path === '/') return { path: homePath(), replace: true }
  if (to.meta.permission && !auth.hasPermission(to.meta.permission)) {
    const allowAiSettingsFallback = to.path === '/ai/settings' && auth.hasPermission('system:setting:view')
    if (!allowAiSettingsFallback) return { path: '/403', replace: true }
  }
  if (to.meta.requiresAi && !auth.aiEnabled) return { path: homePath(), replace: true }
  return true
})

router.afterEach((to) => {
  useSiteStore().setPageTitle(to.meta.title)
})

export default router

