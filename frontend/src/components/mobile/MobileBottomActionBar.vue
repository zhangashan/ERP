<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watchEffect } from 'vue'
import { MoreHorizontal } from 'lucide-vue-next'
import { useBreakpoint } from '@/composables/useBreakpoint'
import { useAuthStore } from '@/stores/auth'
import BottomSheet from './BottomSheet.vue'
import type { ActionItem } from './types'

const props = withDefaults(
  defineProps<{
    actions: ActionItem[]
    /** 移动端直接展示的主操作数量，其余收入「更多」 */
    primaryCount?: number
    /** 桌面端是否以普通按钮组渲染 */
    showOnDesktop?: boolean
    moreTitle?: string
  }>(),
  { primaryCount: 2, showOnDesktop: true, moreTitle: '更多操作' }
)
const emit = defineEmits<{ action: [key: string, item: ActionItem] }>()

const { isMobile } = useBreakpoint()
const auth = useAuthStore()
const moreOpen = ref(false)

const visible = computed(() => props.actions.filter((a) => auth.hasPermission(a.permission)))
const primary = computed(() => visible.value.slice(0, props.primaryCount))
const more = computed(() => visible.value.slice(props.primaryCount))

function run(item: ActionItem) {
  if (item.disabled || item.loading) return
  moreOpen.value = false
  item.onClick?.()
  emit('action', item.key, item)
}

const btnClass = (a: ActionItem) => ['erp-btn', a.type === 'primary' && 'erp-btn--primary', a.type === 'danger' && 'erp-btn--danger']

let owned = false
watchEffect(() => {
  const active = isMobile.value && visible.value.length > 0
  if (active) {
    document.documentElement.style.setProperty('--erp-bottom-bar', '64px')
    owned = true
  } else if (owned) {
    document.documentElement.style.removeProperty('--erp-bottom-bar')
    owned = false
  }
})
onBeforeUnmount(() => owned && document.documentElement.style.removeProperty('--erp-bottom-bar'))
</script>

<template>
  <template v-if="visible.length">
    <template v-if="isMobile">
      <div class="mbab-spacer" aria-hidden="true" />
      <Teleport to="body">
        <div class="mbab" role="toolbar" aria-label="常用操作">
          <button v-if="more.length" type="button" class="erp-btn mbab-more" :aria-expanded="moreOpen" @click="moreOpen = true">
            <MoreHorizontal :size="18" />更多
          </button>
          <button v-for="a in primary" :key="a.key" type="button" :class="btnClass(a)" class="mbab-main" :disabled="a.disabled || a.loading" @click="run(a)">
            <component :is="a.icon" v-if="a.icon" :size="16" />{{ a.loading ? '处理中…' : a.label }}
          </button>
        </div>
      </Teleport>
      <BottomSheet v-model="moreOpen" :title="moreTitle">
        <div class="mbab-list">
          <button v-for="a in more" :key="a.key" type="button" class="mbab-item" :class="{ 'is-danger': a.type === 'danger' }" :disabled="a.disabled || a.loading" @click="run(a)">
            <component :is="a.icon" v-if="a.icon" :size="18" />{{ a.label }}
          </button>
        </div>
      </BottomSheet>
    </template>
    <div v-else-if="showOnDesktop" class="mbab-desktop">
      <button v-for="a in visible" :key="a.key" type="button" :class="btnClass(a)" :disabled="a.disabled || a.loading" @click="run(a)">
        <component :is="a.icon" v-if="a.icon" :size="16" />{{ a.loading ? '处理中…' : a.label }}
      </button>
    </div>
  </template>
</template>

<style scoped>
.mbab-spacer { height: calc(64px + env(safe-area-inset-bottom)); }
.mbab { position: fixed; left: 0; right: 0; bottom: 0; z-index: 900; display: flex; gap: 8px; padding: 10px 12px calc(10px + env(safe-area-inset-bottom)); background: var(--erp-surface); border-top: 1px solid var(--erp-border); box-shadow: 0 -6px 20px rgba(15, 23, 42, .06); }
.mbab-main { flex: 1; min-width: 0; }
.mbab-more { flex-shrink: 0; }
.mbab-list { display: flex; flex-direction: column; gap: 4px; }
.mbab-item { display: flex; align-items: center; gap: 10px; width: 100%; padding: 0 12px; border: 0; border-radius: 10px; background: var(--erp-surface-2); color: var(--erp-text); font-size: 15px; cursor: pointer; }
.mbab-item.is-danger { color: #ef4444; }
.mbab-item:disabled { opacity: .5; }
.mbab-desktop { display: flex; flex-wrap: wrap; gap: 8px; }
</style>
