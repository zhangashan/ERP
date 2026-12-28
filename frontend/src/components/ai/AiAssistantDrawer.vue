<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { History, Maximize2, MessageSquareText, Plus, X } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'
import AiChatPanel from './AiChatPanel.vue'
import AiSessionList from './AiSessionList.vue'

const ai = useAiStore()
const router = useRouter()
const open = ref(false)
const showHistory = ref(false)
const fab = ref<HTMLButtonElement>()
const panel = ref<InstanceType<typeof AiChatPanel>>()

function onKey(e: KeyboardEvent) {
  if (e.key !== 'Escape' || e.defaultPrevented) return
  if (document.querySelector('.el-message-box, .el-select__popper[aria-hidden="false"]')) return
  if (showHistory.value) showHistory.value = false
  else open.value = false
}

watch(open, async (v) => {
  if (v) {
    document.addEventListener('keydown', onKey)
    await ai.ensureLoaded()
    await nextTick()
    panel.value?.focus()
  } else {
    document.removeEventListener('keydown', onKey)
    showHistory.value = false
    nextTick(() => fab.value?.focus())
  }
})
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))

function create() { ai.newSession(); showHistory.value = false; nextTick(() => panel.value?.focus()) }
function expand() { open.value = false; router.push('/ai') }
</script>

<template>
  <button v-show="!open" ref="fab" type="button" class="ai-fab" aria-label="打开 AI" title="打开 AI" :aria-expanded="open" @click="open = true">
    <MessageSquareText :size="22" />
    <span class="ai-fab-text">打开 AI</span>
  </button>

  <Teleport to="body">
    <Transition name="ai-drawer">
      <aside v-if="open" class="ai-drawer" role="dialog" aria-modal="false" aria-label="AI 助手">
        <header class="ai-drawer-head">
          <span class="ai-drawer-title" :title="ai.title">{{ ai.title }}</span>
          <button type="button" class="erp-icon-btn" :class="{ on: showHistory }" aria-label="历史会话" title="历史会话" :aria-pressed="showHistory" @click="showHistory = !showHistory"><History :size="18" /></button>
          <button type="button" class="erp-icon-btn" aria-label="新建对话" title="新建对话" @click="create"><Plus :size="18" /></button>
          <button type="button" class="erp-icon-btn" aria-label="全屏打开" title="全屏打开" @click="expand"><Maximize2 :size="16" /></button>
          <button type="button" class="erp-icon-btn" aria-label="关闭对话" title="关闭" @click="open = false"><X :size="18" /></button>
        </header>
        <div class="ai-drawer-body">
          <AiSessionList v-if="showHistory" @selected="showHistory = false" />
          <AiChatPanel v-show="!showHistory" ref="panel" compact placeholder="查库存，或直接说：帮我采购 100 个舵机" />
        </div>
      </aside>
    </Transition>
  </Teleport>
</template>

<style scoped>
.ai-fab { position: fixed; right: 24px; bottom: calc(24px + var(--erp-bottom-bar) + env(safe-area-inset-bottom)); z-index: 950; height: 52px; min-width: 52px; padding: 0 15px; display: inline-flex; align-items: center; justify-content: center; gap: 0; border: 0; border-radius: 16px; color: #fff; background: linear-gradient(135deg, #6366f1, #7c3aed); box-shadow: 0 10px 28px rgba(99, 102, 241, .45); cursor: pointer; transition: transform .2s var(--erp-ease), gap .2s, box-shadow .2s; }
.ai-fab-text { max-width: 0; overflow: hidden; white-space: nowrap; font-size: 14px; font-weight: 600; transition: max-width .25s var(--erp-ease); }
@media (hover: hover) and (min-width: 768px) {
  .ai-fab:hover, .ai-fab:focus-visible { gap: 8px; transform: translateY(-2px); }
  .ai-fab:hover .ai-fab-text, .ai-fab:focus-visible .ai-fab-text { max-width: 80px; }
}
.ai-drawer { position: fixed; top: 0; right: 0; bottom: 0; z-index: 1100; width: min(520px, 100vw); display: flex; flex-direction: column; background: var(--erp-bg); border-left: 1px solid var(--erp-border); box-shadow: -16px 0 48px rgba(15, 23, 42, .16); }
.ai-drawer-head { height: 56px; flex-shrink: 0; display: flex; align-items: center; gap: 2px; padding: 0 10px 0 16px; background: var(--erp-surface); border-bottom: 1px solid var(--erp-border); }
.ai-drawer-title { flex: 1; min-width: 0; font-weight: 650; font-size: 14px; color: var(--erp-text); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.erp-icon-btn.on { background: var(--erp-primary-soft); color: var(--erp-primary); }
.ai-drawer-body { flex: 1; min-height: 0; }
.ai-drawer-enter-active, .ai-drawer-leave-active { transition: transform .32s var(--erp-ease), opacity .25s; }
.ai-drawer-enter-from, .ai-drawer-leave-to { transform: translateX(100%); opacity: .6; }
@media (max-width: 767.98px) {
  .ai-drawer { width: 100vw; height: 100dvh; border-left: 0; padding-top: env(safe-area-inset-top); }
  .ai-fab { right: 16px; bottom: calc(16px + var(--erp-bottom-bar) + env(safe-area-inset-bottom)); }
}
</style>
