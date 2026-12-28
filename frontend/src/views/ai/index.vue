<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { History, Plus, X } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'
import { useBreakpoint } from '@/composables/useBreakpoint'
import AiChatPanel from '@/components/ai/AiChatPanel.vue'
import AiSessionList from '@/components/ai/AiSessionList.vue'

const ai = useAiStore()
const { isMobile } = useBreakpoint()
const historyOpen = ref(false)

function onKey(e: KeyboardEvent) { if (e.key === 'Escape') historyOpen.value = false }
watch(historyOpen, (v) => (v ? document.addEventListener('keydown', onKey) : document.removeEventListener('keydown', onKey)))
watch(isMobile, () => (historyOpen.value = false))
onMounted(() => ai.ensureLoaded())
onBeforeUnmount(() => document.removeEventListener('keydown', onKey))
</script>

<template>
  <div class="ai-page">
    <aside v-if="!isMobile" class="ai-side" aria-label="会话列表"><AiSessionList /></aside>
    <section class="ai-main">
      <header class="ai-head">
        <button v-if="isMobile" type="button" class="erp-icon-btn" aria-label="历史会话" :aria-expanded="historyOpen" @click="historyOpen = true"><History :size="18" /></button>
        <h1>{{ ai.title }}</h1>
        <button v-if="isMobile" type="button" class="erp-icon-btn" aria-label="新建对话" @click="ai.newSession()"><Plus :size="18" /></button>
      </header>
      <div class="ai-chat"><AiChatPanel /></div>
    </section>
    <Transition name="ai-hist">
      <div v-if="isMobile && historyOpen" class="ai-hist" role="dialog" aria-modal="true" aria-label="历史会话">
        <div class="ai-hist-head">
          <span>历史会话</span>
          <button type="button" class="erp-icon-btn" aria-label="关闭历史会话" @click="historyOpen = false"><X :size="18" /></button>
        </div>
        <div class="ai-hist-body"><AiSessionList @selected="historyOpen = false" /></div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.ai-page { position: relative; display: flex; height: 100%; min-height: 0; }
.ai-side { width: 272px; flex-shrink: 0; background: var(--erp-surface); border-right: 1px solid var(--erp-border); }
.ai-main { flex: 1; min-width: 0; display: flex; flex-direction: column; }
.ai-head { display: flex; align-items: center; gap: 6px; height: 48px; flex-shrink: 0; padding: 0 24px; border-bottom: 1px solid var(--erp-border); }
.ai-head h1 { flex: 1; min-width: 0; margin: 0; font-size: 14px; font-weight: 650; color: var(--erp-text); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.ai-chat { flex: 1; min-height: 0; }
.ai-hist { position: absolute; inset: 0; z-index: 20; display: flex; flex-direction: column; background: var(--erp-surface); }
.ai-hist-head { display: flex; justify-content: space-between; align-items: center; padding: 4px 8px 0 14px; font-weight: 650; }
.ai-hist-body { flex: 1; min-height: 0; }
.ai-hist-enter-active, .ai-hist-leave-active { transition: transform .28s var(--erp-ease); }
.ai-hist-enter-from, .ai-hist-leave-to { transform: translateX(-100%); }
@media (max-width: 767.98px) { .ai-head { padding: 0 8px; height: 52px; } }
</style>
