<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { AlertTriangle, Bell, CheckCheck, ClipboardList, Info, RefreshCw } from 'lucide-vue-next'
import BottomSheet from '@/components/mobile/BottomSheet.vue'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { useAuthStore } from '@/stores/auth'
import {
  fetchNotifications,
  fetchUnreadCount,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationItem,
  type NotificationType
} from '@/api/notification'

const router = useRouter()
const auth = useAuthStore()
const { isMobile } = useBreakpoint()

const open = ref(false)
const tab = ref<'all' | 'unread'>('all')
const loading = ref(false)
const markingAll = ref(false)
const unreadCount = ref(0)
const list = ref<NotificationItem[]>([])
const rootRef = ref<HTMLElement>()
let pollTimer: ReturnType<typeof setInterval> | null = null

const badgeText = computed(() => (unreadCount.value > 99 ? '99+' : String(unreadCount.value)))

function isItemRead(item: NotificationItem): boolean {
  return item.isRead === true || item.isRead === 1
}

function typeMeta(type: NotificationType) {
  switch (type) {
    case 'LOW_STOCK':
      return { label: '低库存预警', cls: 'amber', icon: AlertTriangle }
    case 'ORDER_TODO':
      return { label: '单据待办', cls: 'indigo', icon: ClipboardList }
    default:
      return { label: '系统通知', cls: 'slate', icon: Info }
  }
}

async function refreshUnreadCount() {
  if (!auth.isLoggedIn) return
  try {
    const res = await fetchUnreadCount()
    unreadCount.value = Number(res?.unreadCount ?? 0)
  } catch {
    /* 静默容错 */
  }
}

async function loadList() {
  if (!auth.isLoggedIn) return
  loading.value = true
  try {
    const res = await fetchNotifications({
      page: 1,
      pageSize: 30,
      onlyUnread: tab.value === 'unread' ? true : undefined
    })
    list.value = res?.list ?? []
    if (typeof res?.unreadCount === 'number') unreadCount.value = res.unreadCount
  } catch {
    list.value = []
  } finally {
    loading.value = false
  }
}

function toggleOpen() {
  open.value = !open.value
  if (open.value) loadList()
}

async function onItemClick(item: NotificationItem) {
  if (!isItemRead(item)) {
    item.isRead = true
    unreadCount.value = Math.max(0, unreadCount.value - 1)
    try {
      await markNotificationRead(item.id)
    } catch {
      /* 已本地更新 */
    }
    if (tab.value === 'unread') {
      list.value = list.value.filter((x) => x.id !== item.id)
    }
  }
  if (item.linkPath) {
    open.value = false
    router.push(item.linkPath).catch(() => undefined)
  }
}

async function onReadAll() {
  if (markingAll.value || unreadCount.value === 0) return
  markingAll.value = true
  try {
    await markAllNotificationsRead()
    unreadCount.value = 0
    list.value.forEach((x) => { x.isRead = true })
    if (tab.value === 'unread') list.value = []
    ElMessage.success('已全部标为已读')
  } catch {
    /* 已全局提示 */
  } finally {
    markingAll.value = false
  }
}

function onDocClick(e: MouseEvent) {
  if (!open.value || isMobile.value) return
  if (rootRef.value && !rootRef.value.contains(e.target as Node)) open.value = false
}

function startPolling() {
  stopPolling()
  if (!auth.isLoggedIn) return
  refreshUnreadCount()
  pollTimer = setInterval(refreshUnreadCount, 60000)
}

function stopPolling() {
  if (pollTimer) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

watch(tab, () => { if (open.value) loadList() })
watch(() => auth.isLoggedIn, (loggedIn) => {
  if (loggedIn) startPolling()
  else {
    stopPolling()
    unreadCount.value = 0
    list.value = []
    open.value = false
  }
}, { immediate: true })

onMounted(() => document.addEventListener('click', onDocClick))
onBeforeUnmount(() => {
  stopPolling()
  document.removeEventListener('click', onDocClick)
})
</script>

<template>
  <div ref="rootRef" class="nc">
    <button
      type="button"
      class="erp-icon-btn nc-trigger"
      :aria-label="unreadCount ? `站内消息通知，${unreadCount} 条未读` : '站内消息通知'"
      :aria-expanded="open"
      @click="toggleOpen"
    >
      <Bell :size="18" />
      <span v-if="unreadCount > 0" class="nc-badge">{{ badgeText }}</span>
    </button>

    <!-- 桌面端下拉面板 -->
    <Transition name="nc-pop">
      <div v-if="open && !isMobile" class="nc-panel erp-card" role="dialog" aria-label="站内消息通知中心">
        <header class="nc-head">
          <div class="nc-tabs" role="tablist">
            <button type="button" role="tab" :aria-selected="tab === 'all'" class="nc-tab" :class="{ active: tab === 'all' }" @click="tab = 'all'">全部</button>
            <button type="button" role="tab" :aria-selected="tab === 'unread'" class="nc-tab" :class="{ active: tab === 'unread' }" @click="tab = 'unread'">
              未读 <span v-if="unreadCount > 0" class="nc-tab-num">{{ badgeText }}</span>
            </button>
          </div>
          <div class="nc-head-ops">
            <button type="button" class="nc-op-btn" title="刷新" aria-label="刷新通知" :disabled="loading" @click="loadList">
              <RefreshCw :size="14" :class="{ spin: loading }" />
            </button>
            <button type="button" class="nc-op-btn" :disabled="unreadCount === 0 || markingAll" @click="onReadAll">
              <CheckCheck :size="14" />全部已读
            </button>
          </div>
        </header>

        <div v-loading="loading" class="nc-body erp-scroll">
          <div v-if="!loading && !list.length" class="nc-empty">
            <Bell :size="26" />
            <span>{{ tab === 'unread' ? '暂无未读消息' : '暂无站内通知' }}</span>
          </div>
          <button
            v-for="item in list"
            :key="item.id"
            type="button"
            class="nc-item"
            :class="{ unread: !isItemRead(item) }"
            @click="onItemClick(item)"
          >
            <span class="nc-icon" :class="`tone-${typeMeta(item.type).cls}`">
              <component :is="typeMeta(item.type).icon" :size="15" />
            </span>
            <span class="nc-content">
              <span class="nc-row-top">
                <span class="nc-title">{{ item.title }}</span>
                <span v-if="!isItemRead(item)" class="nc-dot" aria-label="未读" />
              </span>
              <span class="nc-desc">{{ item.content }}</span>
              <span class="nc-meta">
                <span>{{ typeMeta(item.type).label }}</span>
                <span>{{ item.createdAt }}</span>
              </span>
            </span>
          </button>
        </div>
      </div>
    </Transition>

    <!-- 移动端底部抽屉 -->
    <BottomSheet v-if="isMobile" v-model="open" title="站内消息通知" max-height="82dvh">
      <div class="nc-m-bar">
        <div class="nc-tabs" role="tablist">
          <button type="button" role="tab" :aria-selected="tab === 'all'" class="nc-tab" :class="{ active: tab === 'all' }" @click="tab = 'all'">全部</button>
          <button type="button" role="tab" :aria-selected="tab === 'unread'" class="nc-tab" :class="{ active: tab === 'unread' }" @click="tab = 'unread'">
            未读 <span v-if="unreadCount > 0" class="nc-tab-num">{{ badgeText }}</span>
          </button>
        </div>
        <button type="button" class="nc-op-btn" :disabled="unreadCount === 0 || markingAll" @click="onReadAll">
          <CheckCheck :size="14" />全部已读
        </button>
      </div>
      <div v-loading="loading" class="nc-body is-mobile">
        <div v-if="!loading && !list.length" class="nc-empty">
          <Bell :size="26" />
          <span>{{ tab === 'unread' ? '暂无未读消息' : '暂无站内通知' }}</span>
        </div>
        <button
          v-for="item in list"
          :key="item.id"
          type="button"
          class="nc-item erp-tap"
          :class="{ unread: !isItemRead(item) }"
          @click="onItemClick(item)"
        >
          <span class="nc-icon" :class="`tone-${typeMeta(item.type).cls}`">
            <component :is="typeMeta(item.type).icon" :size="15" />
          </span>
          <span class="nc-content">
            <span class="nc-row-top">
              <span class="nc-title">{{ item.title }}</span>
              <span v-if="!isItemRead(item)" class="nc-dot" />
            </span>
            <span class="nc-desc">{{ item.content }}</span>
            <span class="nc-meta">
              <span>{{ typeMeta(item.type).label }}</span>
              <span>{{ item.createdAt }}</span>
            </span>
          </span>
        </button>
      </div>
    </BottomSheet>
  </div>
</template>

<style scoped>
.nc { position: relative; }
.nc-trigger { position: relative; }
.nc-badge {
  position: absolute; top: 3px; right: 3px; min-width: 16px; height: 16px; padding: 0 4px;
  border-radius: 999px; background: #ef4444; color: #fff; font-size: 10px; font-weight: 700;
  line-height: 16px; text-align: center; box-shadow: 0 0 0 2px var(--erp-surface);
}
.nc-panel {
  position: absolute; top: calc(100% + 8px); right: 0; width: 380px; max-width: calc(100vw - 24px);
  z-index: 1200; overflow: hidden; box-shadow: 0 18px 42px rgba(15, 23, 42, .18);
}
.nc-head, .nc-m-bar {
  display: flex; align-items: center; justify-content: space-between; gap: 8px;
  padding: 10px 14px; border-bottom: 1px solid var(--erp-border);
}
.nc-m-bar { padding: 0 0 10px; }
.nc-tabs { display: flex; gap: 4px; background: var(--erp-surface-2); padding: 3px; border-radius: 8px; }
.nc-tab {
  border: 0; background: transparent; color: var(--erp-text-2); font-size: 12px; font-weight: 600;
  padding: 5px 10px; border-radius: 6px; cursor: pointer; display: inline-flex; align-items: center; gap: 5px;
}
.nc-tab.active { background: var(--erp-surface); color: var(--erp-primary); box-shadow: 0 1px 2px rgba(0, 0, 0, .06); }
.nc-tab-num { font-size: 10px; padding: 0 5px; border-radius: 999px; background: rgba(239, 68, 68, .14); color: #ef4444; }
.nc-head-ops { display: flex; align-items: center; gap: 6px; }
.nc-op-btn {
  display: inline-flex; align-items: center; gap: 4px; border: 0; background: transparent;
  color: var(--erp-text-2); font-size: 12px; padding: 4px 6px; border-radius: 6px; cursor: pointer;
}
.nc-op-btn:hover:not(:disabled) { background: var(--erp-surface-2); color: var(--erp-primary); }
.nc-op-btn:disabled { opacity: .45; cursor: not-allowed; }
.nc-body { max-height: 400px; overflow-y: auto; display: flex; flex-direction: column; }
.nc-body.is-mobile { max-height: none; }
.nc-empty {
  padding: 36px 16px; display: flex; flex-direction: column; align-items: center; gap: 8px;
  color: var(--erp-text-3); font-size: 13px;
}
.nc-item {
  width: 100%; border: 0; border-bottom: 1px solid var(--erp-border); background: transparent;
  padding: 12px 14px; display: flex; align-items: flex-start; gap: 10px; text-align: left; cursor: pointer;
  transition: background .15s ease;
}
.nc-item:last-child { border-bottom: 0; }
.nc-item:hover { background: var(--erp-surface-2); }
.nc-item.unread { background: color-mix(in srgb, var(--erp-primary) 5%, transparent); }
.nc-icon {
  flex-shrink: 0; width: 30px; height: 30px; border-radius: 8px;
  display: inline-flex; align-items: center; justify-content: center; margin-top: 2px;
}
.nc-icon.tone-amber { color: #d97706; background: rgba(245, 158, 11, .14); }
.nc-icon.tone-indigo { color: var(--erp-primary); background: var(--erp-primary-soft); }
.nc-icon.tone-slate { color: #64748b; background: rgba(100, 116, 139, .14); }
.nc-content { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; }
.nc-row-top { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.nc-title { font-size: 13px; font-weight: 600; color: var(--erp-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.nc-dot { flex-shrink: 0; width: 7px; height: 7px; border-radius: 50%; background: #ef4444; }
.nc-desc { font-size: 12px; color: var(--erp-text-2); line-height: 1.45; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.nc-meta { display: flex; justify-content: space-between; font-size: 11px; color: var(--erp-text-3); margin-top: 2px; }
.spin { animation: spin .8s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.nc-pop-enter-active, .nc-pop-leave-active { transition: opacity .15s ease, transform .15s ease; }
.nc-pop-enter-from, .nc-pop-leave-to { opacity: 0; transform: translateY(-6px); }
</style>
