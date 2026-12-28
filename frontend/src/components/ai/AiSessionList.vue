<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessageBox } from 'element-plus'
import { Check, Pencil, Plus, Search, Trash2, X } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'
import type { AiSession } from '@/types/ai'

const emit = defineEmits<{ selected: [] }>()
const ai = useAiStore()
const editingId = ref<number | null>(null)
const editTitle = ref('')
const editInput = ref<HTMLInputElement[]>([])
let timer: ReturnType<typeof setTimeout> | undefined

watch(() => ai.keyword, () => {
  clearTimeout(timer)
  timer = setTimeout(() => ai.loadSessions(), 300)
})
onBeforeUnmount(() => clearTimeout(timer))

function select(s: AiSession) {
  if (editingId.value === s.id) return
  if (ai.currentId !== s.id) ai.openSession(s.id, s.title)
  emit('selected')
}
function create() { ai.newSession(); emit('selected') }

async function startEdit(s: AiSession) {
  editingId.value = s.id
  editTitle.value = s.title
  await nextTick()
  editInput.value[0]?.focus()
  editInput.value[0]?.select()
}
async function saveEdit(s: AiSession) {
  const t = editTitle.value.trim()
  editingId.value = null
  if (!t || t === s.title) return
  try { await ai.renameSession(s.id, t) } catch { /* 已提示 */ }
}
async function remove(s: AiSession) {
  try {
    await ElMessageBox.confirm(`确定删除会话「${s.title}」？消息与确认卡片将一并删除。`, '删除会话', { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' })
  } catch { return }
  try { await ai.removeSession(s.id) } catch { /* 已提示 */ }
}
</script>

<template>
  <div class="sl">
    <button type="button" class="erp-btn erp-btn--primary sl-new" @click="create"><Plus :size="16" />新建对话</button>
    <div class="sl-label">历史会话</div>
    <label class="sl-search">
      <Search :size="15" />
      <input v-model="ai.keyword" class="erp-input" type="search" placeholder="搜索历史会话" aria-label="搜索历史会话" />
    </label>
    <div v-loading="ai.sessionsLoading && !ai.sessions.length" class="sl-body erp-scroll">
      <section v-for="g in ai.groups" :key="g.key" class="sl-group">
        <h4>{{ g.label }}</h4>
        <ul>
          <li v-for="s in g.items" :key="s.id" class="sl-item" :class="{ active: ai.currentId === s.id }">
            <div v-if="editingId === s.id" class="sl-edit">
              <input ref="editInput" v-model="editTitle" class="erp-input" maxlength="60" aria-label="会话名称" @keydown.enter.prevent="saveEdit(s)" @keydown.esc.stop="editingId = null" />
              <button type="button" class="erp-icon-btn" aria-label="保存名称" @click="saveEdit(s)"><Check :size="15" /></button>
              <button type="button" class="erp-icon-btn" aria-label="取消重命名" @click="editingId = null"><X :size="15" /></button>
            </div>
            <template v-else>
              <button type="button" class="sl-title" :aria-current="ai.currentId === s.id ? 'true' : undefined" :title="s.title" @click="select(s)">{{ s.title || '未命名会话' }}</button>
              <div class="sl-ops hover-reveal">
                <button type="button" class="erp-icon-btn" :aria-label="`重命名 ${s.title}`" @click="startEdit(s)"><Pencil :size="14" /></button>
                <button type="button" class="erp-icon-btn" :aria-label="`删除 ${s.title}`" @click="remove(s)"><Trash2 :size="14" /></button>
              </div>
            </template>
          </li>
        </ul>
      </section>
      <p v-if="!ai.groups.length && !ai.sessionsLoading" class="sl-empty">{{ ai.keyword ? '没有匹配的会话' : '暂无历史会话' }}</p>
    </div>
    <p class="sl-foot">会话按账号保存，新建对话不会清除历史。</p>
  </div>
</template>

<style scoped>
.sl { display: flex; flex-direction: column; height: 100%; min-height: 0; padding: 14px 12px; gap: 10px; }
.sl-new { width: 100%; flex-shrink: 0; }
.sl-label { font-size: 13px; font-weight: 650; color: var(--erp-text); margin-top: 4px; }
.sl-search { position: relative; flex-shrink: 0; }
.sl-search svg { position: absolute; left: 11px; top: 50%; transform: translateY(-50%); color: var(--erp-text-3); pointer-events: none; }
.sl-search .erp-input { padding-left: 32px; height: 34px; font-size: 13px; }
.sl-body { flex: 1; min-height: 0; overflow-y: auto; }
.sl-group h4 { margin: 10px 6px 6px; font-size: 11px; font-weight: 600; color: var(--erp-text-3); }
.sl-group ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
.sl-item { display: flex; align-items: center; border-radius: 9px; transition: background-color .15s; }
.sl-item:hover { background: var(--erp-surface-2); }
.sl-item.active { background: var(--erp-primary-soft); }
.sl-title { flex: 1; min-width: 0; height: 36px; padding: 0 10px; border: 0; background: transparent; text-align: left; font-size: 13px; color: var(--erp-text-2); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; cursor: pointer; border-radius: 9px; }
.sl-item.active .sl-title { color: var(--erp-primary); font-weight: 600; }
.sl-ops { display: flex; opacity: 0; transition: opacity .15s; }
.sl-item:hover .sl-ops, .sl-item:focus-within .sl-ops, .sl-item.active .sl-ops { opacity: 1; }
.sl-ops .erp-icon-btn { width: 28px; height: 28px; }
.sl-edit { display: flex; align-items: center; width: 100%; gap: 2px; }
.sl-edit .erp-input { height: 32px; font-size: 13px; }
.sl-empty { text-align: center; font-size: 13px; color: var(--erp-text-3); padding: 24px 0; }
.sl-foot { margin: 0; font-size: 11px; color: var(--erp-text-3); }
@media (hover: none) { .sl-ops { opacity: 1; } }
</style>
