<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ChevronRight, X } from 'lucide-vue-next'
import { useSidebarStore } from '@/stores/sidebar'
import { useSiteStore } from '@/stores/site'
import { containsPath, type NavItem } from '@/router/menu'
import MenuIcon from '@/components/layout/MenuIcon.vue'
import BrandLogo from '@/components/layout/BrandLogo.vue'
import UserMenu from '@/components/layout/UserMenu.vue'

const props = withDefaults(defineProps<{ modelValue?: boolean; items?: NavItem[] }>(), { modelValue: undefined, items: undefined })
const emit = defineEmits<{ 'update:modelValue': [value: boolean]; navigate: [path: string] }>()

const sidebar = useSidebarStore()
const site = useSiteStore()
const route = useRoute()
const router = useRouter()

const open = computed({
  get: () => props.modelValue ?? sidebar.mobileOpen,
  set: (v: boolean) => {
    if (props.modelValue === undefined) sidebar.mobileOpen = v
    emit('update:modelValue', v)
  }
})
const navItems = computed(() => props.items ?? sidebar.items)
const expanded = ref<string | null>(null)
const expandedSub = ref<string | null>(null)
const panel = ref<HTMLElement>()
let lastFocus: HTMLElement | null = null

const isActive = (i: NavItem) => !!i.path && route.path === i.path
const hasActiveDescendant = (i: NavItem) => i.children.some((c) => containsPath(c, route.path))

function close() { open.value = false }
function go(item: NavItem) {
  if (!item.path) return
  emit('navigate', item.path)
  if (item.path !== route.path) router.push(item.path)
  close()
}
function onTop(item: NavItem) {
  if (item.children.length) {
    const opening = expanded.value !== item.key
    expanded.value = opening ? item.key : null
    if (opening) {
      const activeSub = item.children.find((c) => c.children.length > 0 && containsPath(c, route.path))
      expandedSub.value = activeSub ? activeSub.key : null
    }
  } else go(item)
}
function onLevel2(child: NavItem) {
  if (child.children.length) expandedSub.value = expandedSub.value === child.key ? null : child.key
  else go(child)
}
function onKey(e: KeyboardEvent) {
  if (e.key === 'Escape') close()
}

watch(() => route.fullPath, () => { if (open.value) close() })
watch(open, async (v) => {
  if (v) {
    lastFocus = document.activeElement as HTMLElement | null
    const activeGroup = navItems.value.find((i) => containsPath(i, route.path))
    expanded.value = activeGroup?.key ?? navItems.value[0]?.key ?? null
    const activeSub = activeGroup?.children.find((c) => c.children.length > 0 && containsPath(c, route.path))
    expandedSub.value = activeSub?.key ?? null
    document.addEventListener('keydown', onKey)
    document.body.style.overflow = 'hidden'
    await nextTick()
    panel.value?.focus()
  } else {
    document.removeEventListener('keydown', onKey)
    document.body.style.overflow = ''
    lastFocus?.focus?.()
  }
})
onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="mds">
      <div v-if="open" class="mds-mask" @click.self="close">
        <aside ref="panel" class="mds" role="dialog" aria-modal="true" aria-label="导航菜单" tabindex="-1">
          <header class="mds-head">
            <BrandLogo :size="32" />
            <span class="mds-brand">{{ site.settings.siteShortName || site.settings.siteName }}</span>
            <button type="button" class="mds-close" aria-label="关闭菜单" @click="close"><X :size="20" /></button>
          </header>
          <nav class="mds-nav" role="navigation" aria-label="主导航">
            <slot :items="navItems" :close="close">
              <ul class="mds-ul">
                <li v-for="item in navItems" :key="item.key">
                  <button
                    type="button"
                    class="mds-item"
                    :class="{ 'is-active': isActive(item), 'is-parent': hasActiveDescendant(item) }"
                    :aria-current="isActive(item) ? 'page' : undefined"
                    :aria-expanded="item.children.length ? expanded === item.key : undefined"
                    @click="onTop(item)"
                  >
                    <MenuIcon :name="item.icon" />
                    <span class="mds-label">{{ item.title }}</span>
                    <ChevronRight v-if="item.children.length" :size="16" class="mds-arrow" :class="{ open: expanded === item.key }" />
                  </button>
                  <div v-if="item.children.length" class="mds-sub" :class="{ open: expanded === item.key }">
                    <div class="mds-sub-inner">
                      <template v-for="child in item.children" :key="child.key">
                        <button
                          type="button"
                          class="mds-item mds-child"
                          :class="{ 'is-active': isActive(child), 'is-parent': hasActiveDescendant(child) }"
                          :aria-current="isActive(child) ? 'page' : undefined"
                          :aria-expanded="child.children.length ? expandedSub === child.key : undefined"
                          @click="onLevel2(child)"
                        >
                          <MenuIcon :name="child.icon" :size="16" />
                          <span class="mds-label">{{ child.title }}</span>
                          <ChevronRight v-if="child.children.length" :size="15" class="mds-arrow" :class="{ open: expandedSub === child.key }" />
                        </button>
                        <div v-if="child.children.length" class="mds-sub" :class="{ open: expandedSub === child.key }">
                          <div class="mds-sub-inner">
                            <button
                              v-for="leaf in child.children"
                              :key="leaf.key"
                              type="button"
                              class="mds-item mds-leaf"
                              :class="{ 'is-active': isActive(leaf) }"
                              :aria-current="isActive(leaf) ? 'page' : undefined"
                              @click="go(leaf)"
                            >
                              <MenuIcon :name="leaf.icon" :size="15" />
                              <span class="mds-label">{{ leaf.title }}</span>
                            </button>
                          </div>
                        </div>
                      </template>
                    </div>
                  </div>
                </li>
              </ul>
            </slot>
          </nav>
          <footer class="mds-foot"><UserMenu :collapsed="false" /></footer>
        </aside>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.mds-mask { position: fixed; inset: 0; z-index: 1500; background: rgba(2, 6, 23, .55); backdrop-filter: blur(4px); }
.mds { width: min(84vw, 300px); height: 100dvh; display: flex; flex-direction: column; background: linear-gradient(180deg, #0f172a, #111827); color: #cbd5e1; outline: none; padding-top: env(safe-area-inset-top); padding-bottom: env(safe-area-inset-bottom); box-shadow: 12px 0 40px rgba(0, 0, 0, .4); }
.mds-head { display: flex; align-items: center; gap: 12px; padding: 10px 8px 10px 16px; }
.mds-brand { flex: 1; font-weight: 700; color: #f8fafc; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.mds-close { display: inline-flex; align-items: center; justify-content: center; border: 0; background: transparent; color: #94a3b8; border-radius: 10px; }
.mds-nav { flex: 1; overflow-y: auto; padding: 8px 10px; }
.mds-ul { list-style: none; margin: 0; padding: 0; }
.mds-item { width: 100%; min-height: 44px; display: flex; align-items: center; gap: 12px; padding: 0 12px; border: 0; border-radius: 10px; background: transparent; color: #cbd5e1; font-size: 15px; text-align: left; margin-bottom: 2px; }
.mds-item.is-parent { color: #e0e7ff; }
.mds-item.is-active { color: #fff; background: linear-gradient(90deg, rgba(99, 102, 241, .35), rgba(124, 58, 237, .18)); box-shadow: inset 3px 0 0 #818cf8; }
.mds-label { flex: 1; }
.mds-arrow { transition: transform .28s var(--erp-ease); }
.mds-arrow.open { transform: rotate(90deg); }
.mds-sub { display: grid; grid-template-rows: 0fr; transition: grid-template-rows .3s var(--erp-ease); }
.mds-sub.open { grid-template-rows: 1fr; }
.mds-sub-inner { min-height: 0; overflow: hidden; }
.mds-child { padding-left: 26px; font-size: 14px; min-height: 40px; }
.mds-leaf { padding-left: 44px; font-size: 13.5px; min-height: 38px; color: #94a3b8; }
.mds-foot { padding: 8px 10px; border-top: 1px solid rgba(148, 163, 184, .12); }
.mds-enter-active, .mds-leave-active { transition: opacity .25s; }
.mds-enter-active .mds, .mds-leave-active .mds { transition: transform .3s var(--erp-ease); }
.mds-enter-from, .mds-leave-to { opacity: 0; }
.mds-enter-from .mds, .mds-leave-to .mds { transform: translateX(-100%); }
</style>
