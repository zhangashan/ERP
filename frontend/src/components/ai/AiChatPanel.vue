<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { SendHorizontal, Sparkles } from 'lucide-vue-next'
import { AI_MAX_CHARS, AI_MAX_ITEMS, useAiStore } from '@/stores/ai'
import { renderMarkdown } from '@/utils/markdown'
import AiConfirmCardGroup from './AiConfirmCardGroup.vue'

withDefaults(defineProps<{ compact?: boolean; placeholder?: string }>(), {
  compact: false,
  placeholder: '发送消息，例如：卖一台 A1 给李先生'
})

const ai = useAiStore()
const stream = ref<HTMLElement>()
const input = ref<HTMLTextAreaElement>()

const suggestions = ['查询当前库存预警商品', '帮我把产线的高跨成品组装 5 台', '帮我采购 100 个舵机', '新增一个零件商品']

const charCount = computed(() => ai.draft.length)
/** 项数按非空行统计 */
const itemCount = computed(() => ai.draft.split(/\r?\n/).filter((l) => l.trim()).length)
const overLimit = computed(() => charCount.value > AI_MAX_CHARS || itemCount.value > AI_MAX_ITEMS)
const canSend = computed(() => !!ai.draft.trim() && !overLimit.value && !ai.sending && !ai.messagesLoading)

const htmlCache = new Map<string, string>()
function html(id: number, content: string) {
  const key = `${id}:${content.length}`
  let v = htmlCache.get(key)
  if (v === undefined) { v = renderMarkdown(content); htmlCache.set(key, v) }
  return v
}

async function scrollBottom() {
  await nextTick()
  const el = stream.value
  if (el) el.scrollTop = el.scrollHeight
}
watch(() => [ai.messages.length, ai.sending, ai.currentId], scrollBottom)

function autosize() {
  const el = input.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = Math.min(el.scrollHeight, 180) + 'px'
}
watch(() => ai.draft, () => nextTick(autosize))

function send() { if (canSend.value) ai.send() }
function onKey(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); send() }
}
function useSuggestion(s: string) {
  ai.draft = s
  nextTick(() => input.value?.focus())
}
onMounted(scrollBottom)
defineExpose({ focus: () => input.value?.focus() })
</script>

<template>
  <div class="chat" :class="{ compact }">
    <div ref="stream" class="chat-stream erp-scroll" aria-live="polite">
      <div class="chat-inner">
        <div v-if="ai.messagesLoading" class="chat-loading">正在加载会话…</div>
        <div v-else-if="!ai.messages.length" class="chat-empty">
          <span class="chat-empty-icon"><Sparkles :size="24" /></span>
          <h3>有什么可以帮你？</h3>
          <p>查询库存、商品和单据会立即返回结果；采购、组装、销售等写入操作会先生成确认卡片。</p>
          <div class="chat-suggest">
            <button v-for="s in suggestions" :key="s" type="button" class="erp-btn" @click="useSuggestion(s)">{{ s }}</button>
          </div>
        </div>
        <template v-else>
          <div v-for="m in ai.messages" :key="m.id" class="msg" :class="m.role === 'USER' ? 'is-user' : 'is-ai'">
            <div v-if="m.role === 'USER'" class="bubble">{{ m.content }}</div>
            <template v-else>
              <span class="msg-avatar" aria-hidden="true"><Sparkles :size="15" /></span>
              <div class="msg-body">
                <!-- eslint-disable-next-line vue/no-v-html -->
                <div class="md" v-html="html(m.id, m.content)" />
                <AiConfirmCardGroup v-if="m.actionCards?.length" :message-id="m.id" :cards="m.actionCards" />
              </div>
            </template>
          </div>
          <div v-if="ai.sending" class="msg is-ai">
            <span class="msg-avatar" aria-hidden="true"><Sparkles :size="15" /></span>
            <div class="typing" aria-label="AI 正在思考"><i /><i /><i /></div>
          </div>
        </template>
      </div>
    </div>

    <div class="composer">
      <div class="chat-inner">
        <div class="composer-box" :class="{ invalid: overLimit }">
          <textarea ref="input" v-model="ai.draft" rows="1" :maxlength="AI_MAX_CHARS" :placeholder="placeholder" aria-label="输入消息" @keydown="onKey" />
          <button type="button" class="send" :disabled="!canSend" aria-label="发送" @click="send"><SendHorizontal :size="17" /></button>
        </div>
        <div class="composer-meta">
          <span>会话自动保存 · 写入需确认</span>
          <span :class="{ warn: overLimit }">{{ charCount.toLocaleString() }}/{{ AI_MAX_CHARS.toLocaleString() }} 字 · {{ itemCount }}/{{ AI_MAX_ITEMS }} 项</span>
        </div>
        <div v-if="compact" class="composer-tip">Enter 发送 · Shift+Enter 换行 · 查询立即执行，写入操作需二次确认</div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.chat { display: flex; flex-direction: column; height: 100%; min-height: 0; }
.chat-stream { flex: 1; min-height: 0; overflow-y: auto; padding: 20px 24px; }
.chat-inner { max-width: 860px; margin: 0 auto; width: 100%; }
.compact .chat-stream { padding: 14px; }
.chat-loading { text-align: center; color: var(--erp-text-3); font-size: 13px; padding: 40px 0; }
.chat-empty { text-align: center; padding: 48px 8px; }
.chat-empty-icon { display: inline-flex; width: 52px; height: 52px; border-radius: 16px; align-items: center; justify-content: center; color: #fff; background: linear-gradient(135deg, #6366f1, #7c3aed); box-shadow: 0 8px 24px rgba(99, 102, 241, .35); }
.chat-empty h3 { margin: 16px 0 6px; font-size: 18px; font-weight: 700; color: var(--erp-text); }
.chat-empty p { margin: 0 auto 20px; max-width: 440px; font-size: 13px; color: var(--erp-text-2); line-height: 1.6; }
.chat-suggest { display: flex; flex-wrap: wrap; justify-content: center; gap: 8px; }
.chat-suggest .erp-btn { font-size: 13px; white-space: normal; height: auto; min-height: 34px; padding: 6px 12px; }
.msg { display: flex; gap: 10px; margin-bottom: 18px; }
.msg.is-user { justify-content: flex-end; }
.bubble { max-width: 80%; padding: 10px 14px; border-radius: 14px 14px 4px 14px; background: linear-gradient(135deg, #6366f1, #7c3aed); color: #fff; font-size: 14px; line-height: 1.6; white-space: pre-wrap; overflow-wrap: anywhere; }
.msg-avatar { flex: 0 0 30px; height: 30px; border-radius: 9px; display: inline-flex; align-items: center; justify-content: center; color: var(--erp-primary); background: var(--erp-primary-soft); }
.msg-body { flex: 1; min-width: 0; padding-top: 4px; }
.typing { display: flex; gap: 4px; align-items: center; height: 30px; }
.typing i { width: 6px; height: 6px; border-radius: 50%; background: var(--erp-primary); animation: blink 1.2s infinite; }
.typing i:nth-child(2) { animation-delay: .2s; }
.typing i:nth-child(3) { animation-delay: .4s; }
@keyframes blink { 0%, 80%, 100% { opacity: .25; } 40% { opacity: 1; } }
.composer { flex-shrink: 0; padding: 10px 24px calc(14px + env(safe-area-inset-bottom)); }
.compact .composer { padding: 8px 14px calc(12px + env(safe-area-inset-bottom)); }
.composer-box { display: flex; align-items: flex-end; gap: 8px; padding: 8px 8px 8px 14px; border-radius: 14px; border: 1px solid var(--erp-border); background: var(--erp-surface); box-shadow: var(--erp-shadow); transition: border-color .15s, box-shadow .15s; }
.composer-box:focus-within { border-color: var(--erp-primary); box-shadow: 0 0 0 3px var(--erp-primary-soft); }
.composer-box.invalid { border-color: #ef4444; }
.composer-box textarea { flex: 1; min-width: 0; resize: none; border: 0; outline: none; background: transparent; color: var(--erp-text); font-size: 14px; line-height: 22px; padding: 7px 0; max-height: 180px; }
.send { flex: 0 0 36px; height: 36px; border: 0; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; color: #fff; background: linear-gradient(135deg, #6366f1, #7c3aed); cursor: pointer; }
.send:disabled { opacity: .4; cursor: not-allowed; }
.composer-meta { display: flex; justify-content: space-between; gap: 8px; flex-wrap: wrap; margin-top: 6px; font-size: 11px; color: var(--erp-text-3); }
.composer-meta .warn { color: #ef4444; }
.composer-tip { margin-top: 2px; font-size: 11px; color: var(--erp-text-3); }

.md { font-size: 14px; line-height: 1.7; color: var(--erp-text); overflow-wrap: anywhere; }
.md :deep(p) { margin: 0 0 8px; }
.md :deep(p:last-child) { margin-bottom: 0; }
.md :deep(ul), .md :deep(ol) { margin: 6px 0; padding-left: 20px; }
.md :deep(ul) { list-style: disc; }
.md :deep(ol) { list-style: decimal; }
.md :deep(h1), .md :deep(h2), .md :deep(h3), .md :deep(h4) { font-weight: 650; margin: 12px 0 6px; }
.md :deep(a) { color: var(--erp-primary); text-decoration: underline; }
.md :deep(code) { background: var(--erp-surface-2); padding: 1px 5px; border-radius: 5px; font-size: 12.5px; }
.md :deep(pre) { background: var(--erp-surface-2); padding: 10px 12px; border-radius: 10px; overflow-x: auto; margin: 8px 0; }
.md :deep(pre code) { background: none; padding: 0; }
.md :deep(blockquote) { margin: 8px 0; padding-left: 12px; border-left: 3px solid var(--erp-primary); color: var(--erp-text-2); }
.md :deep(table) { display: block; max-width: 100%; overflow-x: auto; border-collapse: collapse; margin: 10px 0; font-size: 13px; }
.md :deep(th), .md :deep(td) { border: 1px solid var(--erp-border); padding: 6px 10px; text-align: left; }
.md :deep(th) { background: var(--erp-surface-2); font-weight: 600; white-space: nowrap; }
.md :deep(img) { max-width: 100%; }
@media (max-width: 767.98px) {
  .chat-stream { padding: 14px 12px; }
  .composer { padding: 8px 12px calc(10px + env(safe-area-inset-bottom)); }
  .msg-avatar { display: none; }
  .composer-box textarea::placeholder { white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .chat-suggest .erp-btn { min-height: 44px; }
}
</style>
