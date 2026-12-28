<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ChevronsUpDown, LogOut, Moon, RotateCcw, ShieldCheck, Sun } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'
import { useSidebarStore } from '@/stores/sidebar'
import { useAiStore } from '@/stores/ai'
import { resetLookups } from '@/components/ai/lookups'
import { resetDynamicRoutes } from '@/router'

withDefaults(defineProps<{ collapsed?: boolean }>(), { collapsed: false })

const auth = useAuthStore()
const theme = useThemeStore()
const sidebar = useSidebarStore()
const ai = useAiStore()
const router = useRouter()

const open = ref(false)
const trigger = ref<HTMLButtonElement>()
const menu = ref<HTMLElement>()
const pos = ref({ left: 0, bottom: 0 })

const name = computed(() => auth.user?.displayName || auth.user?.username || '用户')
const initial = computed(() => name.value.slice(0, 1).toUpperCase())

function place() {
  const r = trigger.value?.getBoundingClientRect()
  if (!r) return
  pos.value = { left: Math.max(8, Math.min(r.left, window.innerWidth - 236)), bottom: window.innerHeight - r.top + 8 }
}
function close(restore = false) {
  open.value = false
  if (restore) trigger.value?.focus()
}
function onDoc(e: PointerEvent) {
  const t = e.target as Node
  if (!menu.value?.contains(t) && !trigger.value?.contains(t)) close()
}
watch(open, async (v) => {
  if (v) {
    place()
    document.addEventListener('pointerdown', onDoc)
    await nextTick()
    menu.value?.querySelector<HTMLElement>('[role="menuitem"]')?.focus()
  } else document.removeEventListener('pointerdown', onDoc)
})
onBeforeUnmount(() => document.removeEventListener('pointerdown', onDoc))

function onMenuKey(e: KeyboardEvent) {
  const items = Array.from(menu.value?.querySelectorAll<HTMLElement>('[role="menuitem"]') ?? [])
  const i = items.indexOf(document.activeElement as HTMLElement)
  if (e.key === 'Escape') { e.stopPropagation(); close(true) }
  else if (e.key === 'ArrowDown') { e.preventDefault(); items[(i + 1) % items.length]?.focus() }
  else if (e.key === 'ArrowUp') { e.preventDefault(); items[(i - 1 + items.length) % items.length]?.focus() }
  else if (e.key === 'Tab') close()
}

function openSecurity() { close(); sidebar.mobileOpen = false; sidebar.securityOpen = true }
async function logout() {
  close()
  sidebar.mobileOpen = false
  await auth.logout()
  ai.reset()
  resetLookups()
  resetDynamicRoutes()
  router.replace('/login')
}
</script>

<template>
  <button ref="trigger" type="button" class="um-trigger" :class="{ 'is-collapsed': collapsed }" aria-haspopup="menu" :aria-expanded="open" :aria-label="`个人菜单：${name}`" @click="open = !open">
    <span class="um-avatar">{{ initial }}</span>
    <span class="um-meta">
      <span class="um-name">{{ name }}</span>
      <span class="um-role">{{ auth.roleName }}</span>
    </span>
    <ChevronsUpDown :size="14" class="um-caret" />
  </button>
  <Teleport to="body">
    <Transition name="um-pop">
      <div v-if="open" ref="menu" class="um-menu" role="menu" :style="{ left: pos.left + 'px', bottom: pos.bottom + 'px' }" @keydown="onMenuKey">
        <div class="um-head">
          <div class="um-head-name">{{ name }}</div>
          <div class="um-head-sub">@{{ auth.user?.username }} · {{ auth.roleName }}</div>
        </div>
        <button type="button" role="menuitem" class="um-item" @click="openSecurity">
          <ShieldCheck :size="16" />安全设置
          <span class="um-tag" :class="{ on: auth.user?.totpEnabled }">{{ auth.user?.totpEnabled ? '2FA 已开' : '2FA 未开' }}</span>
        </button>
        <button type="button" role="menuitem" class="um-item" @click="theme.toggle()">
          <Sun v-if="theme.isDark" :size="16" /><Moon v-else :size="16" />{{ theme.isDark ? '切换浅色模式' : '切换深色模式' }}
        </button>
        <button v-if="sidebar.hasCustomOrder" type="button" role="menuitem" class="um-item" @click="sidebar.resetOrder(); close()">
          <RotateCcw :size="16" />重置菜单排序
        </button>
        <div class="um-sep" />
        <button type="button" role="menuitem" class="um-item is-danger" @click="logout"><LogOut :size="16" />退出登录</button>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.um-trigger { width: 100%; display: flex; align-items: center; gap: 10px; height: 48px; padding: 0 8px; border: 0; border-radius: 10px; background: transparent; color: #e2e8f0; cursor: pointer; text-align: left; overflow: hidden; transition: background-color .15s; }
.um-trigger:hover { background: rgba(148, 163, 184, .1); }
.um-avatar { flex: 0 0 32px; height: 32px; border-radius: 9px; display: inline-flex; align-items: center; justify-content: center; font-weight: 600; font-size: 14px; color: #fff; background: linear-gradient(135deg, #4f46e5, #7c3aed); }
.um-meta { flex: 1; min-width: 0; display: flex; flex-direction: column; transition: opacity .2s; }
.um-name { font-size: 13px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.um-role { font-size: 11px; color: #94a3b8; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.um-caret { color: #64748b; flex-shrink: 0; transition: opacity .2s; }
.is-collapsed .um-meta, .is-collapsed .um-caret { opacity: 0; }
.um-menu { position: fixed; z-index: 1500; width: 228px; padding: 6px; border-radius: 12px; background: #111827; border: 1px solid rgba(148, 163, 184, .16); box-shadow: 0 16px 40px rgba(0, 0, 0, .4); color: #e2e8f0; }
.um-head { padding: 8px 10px 10px; border-bottom: 1px solid rgba(148, 163, 184, .12); margin-bottom: 4px; }
.um-head-name { font-size: 14px; font-weight: 600; }
.um-head-sub { font-size: 12px; color: #94a3b8; margin-top: 2px; }
.um-item { width: 100%; display: flex; align-items: center; gap: 10px; height: 36px; padding: 0 10px; border: 0; border-radius: 8px; background: transparent; color: #cbd5e1; font-size: 13px; cursor: pointer; }
.um-item:hover, .um-item:focus-visible { background: rgba(99, 102, 241, .18); color: #fff; outline: none; }
.um-item.is-danger { color: #fca5a5; }
.um-tag { margin-left: auto; font-size: 10px; padding: 1px 6px; border-radius: 6px; background: rgba(148, 163, 184, .15); color: #94a3b8; }
.um-tag.on { background: rgba(16, 185, 129, .18); color: #6ee7b7; }
.um-sep { height: 1px; background: rgba(148, 163, 184, .12); margin: 4px 0; }
.um-pop-enter-active, .um-pop-leave-active { transition: opacity .16s, transform .16s var(--erp-ease); }
.um-pop-enter-from, .um-pop-leave-to { opacity: 0; transform: translateY(6px); }
</style>
