import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import '@/styles/index.css'
import '@/styles/mobile.css'
import App from './App.vue'
import router, { resetDynamicRoutes } from './router'
import { vPermission } from './directives/permission'
import { setUnauthorizedHandler } from './utils/request'
import { useAuthStore } from './stores/auth'
import { useSiteStore } from './stores/site'
import { useThemeStore } from './stores/theme'
import { useAiStore } from './stores/ai'
import { resetLookups } from './components/ai/lookups'

const app = createApp(App)
app.use(createPinia())

useThemeStore().apply()
const site = useSiteStore()
site.applyDocument()
site.load()

setUnauthorizedHandler(() => {
  const current = router.currentRoute.value
  useAuthStore().clearSession()
  useAiStore().reset()
  resetLookups()
  resetDynamicRoutes()
  if (current.path !== '/login') router.replace({ path: '/login', query: { redirect: current.fullPath } })
})

app.directive('permission', vPermission)
app.use(ElementPlus)
app.use(router)
app.mount('#app')
