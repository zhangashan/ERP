<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Menu, Moon, Sun } from 'lucide-vue-next'
import AppSidebar from '@/components/layout/AppSidebar.vue'
import NotificationCenter from '@/components/layout/NotificationCenter.vue'
import MobileDrawerSidebar from '@/components/mobile/MobileDrawerSidebar.vue'
import SecuritySettingsDialog from '@/components/auth/SecuritySettingsDialog.vue'
import AiAssistantDrawer from '@/components/ai/AiAssistantDrawer.vue'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { useSidebarStore } from '@/stores/sidebar'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const sidebar = useSidebarStore()
const site = useSiteStore()
const theme = useThemeStore()
const auth = useAuthStore()
const { isMobile } = useBreakpoint()

const group = computed(() => sidebar.items.find((i) => i.children.some((c) => c.path === route.path))?.title)
const showAi = computed(() => auth.aiEnabled && route.path !== '/ai' && route.path !== '/login')

watch(isMobile, (m) => { if (!m) sidebar.mobileOpen = false })
</script>

<template>
  <div class="layout">
    <a href="#main-content" class="skip-link">跳到主要内容</a>
    <AppSidebar v-if="!isMobile" />
    <MobileDrawerSidebar v-else />

    <div class="layout-main">
      <header class="topbar">
        <button v-if="isMobile" type="button" class="erp-icon-btn" aria-label="打开导航菜单" :aria-expanded="sidebar.mobileOpen" @click="sidebar.mobileOpen = true">
          <Menu :size="20" />
        </button>
        <nav class="crumbs" aria-label="面包屑">
          <span v-if="!isMobile" class="crumb-muted">{{ site.settings.siteShortName }}</span>
          <template v-if="group && !isMobile"><span class="crumb-sep">/</span><span class="crumb-muted">{{ group }}</span></template>
          <span v-if="!isMobile" class="crumb-sep">/</span>
          <span class="crumb-current" aria-current="page">{{ route.meta.title }}</span>
        </nav>
        <div class="topbar-actions">
          <span v-if="!isMobile" class="scope-pill">
            {{ auth.allWarehouses ? '全部仓库' : auth.warehouses.map((w) => w.name).join('、') || '未分配仓库' }}
          </span>
          <NotificationCenter />
          <button type="button" class="erp-icon-btn" :aria-label="theme.isDark ? '切换浅色模式' : '切换深色模式'" @click="theme.toggle()">
            <Sun v-if="theme.isDark" :size="18" /><Moon v-else :size="18" />
          </button>
        </div>
      </header>
      <main id="main-content" class="content erp-scroll" :class="{ 'is-bleed': route.meta.fullBleed }" tabindex="-1">
        <RouterView v-slot="{ Component, route: r }">
          <Transition name="page" mode="out-in">
            <component :is="Component" :key="r.path" />
          </Transition>
        </RouterView>
      </main>
    </div>

    <AiAssistantDrawer v-if="showAi" />
    <SecuritySettingsDialog v-model="sidebar.securityOpen" />
  </div>
</template>

<style scoped>
.layout { display: flex; height: 100vh; height: 100dvh; overflow: hidden; background: var(--erp-bg); }
.skip-link { position: fixed; left: 12px; top: -60px; z-index: 3000; padding: 8px 12px; border-radius: 8px; background: #6366f1; color: #fff; }
.skip-link:focus { top: 12px; }
.layout-main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.topbar { height: 56px; flex-shrink: 0; display: flex; align-items: center; gap: 8px; padding: 0 24px; border-bottom: 1px solid var(--erp-border); background: var(--erp-surface); }
.crumbs { display: flex; align-items: center; gap: 8px; font-size: 13px; min-width: 0; }
.crumb-muted, .crumb-sep { color: var(--erp-text-3); }
.crumb-current { color: var(--erp-text); font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.topbar-actions { margin-left: auto; display: flex; align-items: center; gap: 10px; }
.scope-pill { font-size: 12px; color: var(--erp-text-2); background: var(--erp-surface-2); padding: 4px 10px; border-radius: 999px; max-width: 260px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.content { flex: 1; min-height: 0; overflow-y: auto; overflow-x: hidden; padding: 24px 28px 88px; outline: none; }
.content.is-bleed { padding: 0; overflow: hidden; }
.page-enter-active, .page-leave-active { transition: opacity .16s ease, transform .16s ease; }
.page-enter-from { opacity: 0; transform: translateY(4px); }
.page-leave-to { opacity: 0; }
@media (max-width: 767.98px) {
  .topbar { padding: 0 8px; }
  .content { padding: 14px 12px 88px; }
}
</style>
