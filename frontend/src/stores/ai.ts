import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import * as api from '@/api/ai'
import type { AiActionCard, AiMessage, AiPayload, AiSession, AiSessionGroup } from '@/types/ai'
import { parseDate } from '@/utils/format'
import { readStorage, removeStorage, STORAGE_KEYS, writeStorage } from '@/utils/storage'

export const AI_MAX_CHARS = 30000
export const AI_MAX_ITEMS = 100

const GROUP_LABELS: Record<AiSessionGroup, string> = { TODAY: '今天', LAST_7_DAYS: '最近 7 天', EARLIER: '更早' }

function groupOf(s: AiSession): AiSessionGroup {
  if (s.group && s.group in GROUP_LABELS) return s.group
  const d = parseDate(s.lastMessageAt || s.createdAt)
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  const day = new Date(d.getFullYear(), d.getMonth(), d.getDate())
  const diff = Math.round((today.getTime() - day.getTime()) / 86400000)
  return diff <= 0 ? 'TODAY' : diff < 7 ? 'LAST_7_DAYS' : 'EARLIER'
}

export const useAiStore = defineStore('ai', () => {
  const sessions = ref<AiSession[]>([])
  const keyword = ref('')
  const currentId = ref<number | null>(null)
  const currentTitle = ref('')
  const messages = ref<AiMessage[]>([])
  const sessionsLoading = ref(false)
  const messagesLoading = ref(false)
  const sending = ref(false)
  const draft = ref('')
  const initialized = ref(false)
  let msgSeq = 0
  let sessSeq = 0

  const groups = computed(() =>
    (['TODAY', 'LAST_7_DAYS', 'EARLIER'] as AiSessionGroup[])
      .map((g) => ({ key: g, label: GROUP_LABELS[g], items: sessions.value.filter((s) => groupOf(s) === g) }))
      .filter((g) => g.items.length)
  )

  const title = computed(() => sessions.value.find((s) => s.id === currentId.value)?.title || currentTitle.value || '新对话')

  async function loadSessions() {
    const seq = ++sessSeq
    sessionsLoading.value = true
    try {
      const list = await api.fetchAiSessions(keyword.value.trim())
      if (seq === sessSeq) sessions.value = list
    } catch { /* 已提示 */ } finally {
      if (seq === sessSeq) sessionsLoading.value = false
    }
  }

  async function openSession(id: number, fallbackTitle = '') {
    currentId.value = id
    currentTitle.value = sessions.value.find((s) => s.id === id)?.title ?? fallbackTitle
    writeStorage(STORAGE_KEYS.aiSession, id)
    const seq = ++msgSeq
    messagesLoading.value = true
    messages.value = []
    try {
      const list = await api.fetchAiMessages(id)
      if (seq === msgSeq) messages.value = list
    } catch { /* 已提示 */ } finally {
      if (seq === msgSeq) messagesLoading.value = false
    }
  }

  async function refreshMessages() {
    const id = currentId.value
    if (id == null) return
    try {
      const list = await api.fetchAiMessages(id)
      if (currentId.value === id) messages.value = list
    } catch { /* 已提示 */ }
  }

  /** 首次进入时复用最近会话 */
  async function ensureLoaded() {
    if (initialized.value) return
    initialized.value = true
    await loadSessions()
    if (currentId.value != null) return
    const saved = readStorage<number | null>(STORAGE_KEYS.aiSession, null)
    const target = sessions.value.find((s) => s.id === saved) ?? sessions.value[0]
    if (target) await openSession(target.id, target.title)
  }

  function newSession() {
    msgSeq++
    currentId.value = null
    currentTitle.value = ''
    messages.value = []
    messagesLoading.value = false
    draft.value = ''
    removeStorage(STORAGE_KEYS.aiSession)
  }

  async function renameSession(id: number, next: string) {
    const t = next.trim()
    if (!t) return
    await api.renameAiSession(id, t)
    const s = sessions.value.find((x) => x.id === id)
    if (s) s.title = t
    if (currentId.value === id) currentTitle.value = t
  }

  async function removeSession(id: number) {
    await api.deleteAiSession(id)
    sessions.value = sessions.value.filter((s) => s.id !== id)
    if (currentId.value === id) {
      newSession()
      const next = sessions.value[0]
      if (next) await openSession(next.id, next.title)
    }
  }

  async function send(text = draft.value) {
    const content = text.trim()
    if (!content || sending.value || content.length > AI_MAX_CHARS) return
    sending.value = true
    const tempId = -Date.now()
    try {
      if (currentId.value == null) {
        const autoTitle = content.replace(/\s+/g, ' ').slice(0, 30)
        const created = await api.createAiSession(autoTitle)
        let id = created?.id
        if (id == null) {
          await loadSessions()
          id = sessions.value[0]?.id
        }
        if (id == null) throw new Error('创建会话失败')
        currentId.value = id
        currentTitle.value = created?.title ?? autoTitle
        writeStorage(STORAGE_KEYS.aiSession, id)
      }
      const id = currentId.value
      draft.value = ''
      messages.value.push({ id: tempId, role: 'USER', content, createdAt: '' })
      const res = await api.chatAi(id, content)
      if (currentId.value === id) {
        messages.value = messages.value.filter((m) => m.id !== tempId)
        if (res?.userMessage && res?.assistantMessage) messages.value.push(res.userMessage, res.assistantMessage)
        else await refreshMessages()
      }
      loadSessions()
    } catch {
      messages.value = messages.value.filter((m) => m.id !== tempId)
      if (!draft.value) draft.value = content
    } finally {
      sending.value = false
    }
  }

  function mergeCard(messageId: number, cardId: number, patchData: Partial<AiActionCard>) {
    const msg = messages.value.find((m) => m.id === messageId)
    const card = msg?.actionCards?.find((c) => c.id === cardId)
    if (card) Object.assign(card, patchData, { id: cardId })
  }

  async function saveCard(messageId: number, cardId: number, payload: AiPayload) {
    const res = await api.updateAiCard(cardId, payload)
    mergeCard(messageId, cardId, { payload, ...(res ?? {}) })
  }

  async function confirmCard(messageId: number, cardId: number, payload: AiPayload) {
    const res = await api.confirmAiCard(cardId, payload)
    if (res?.status) mergeCard(messageId, cardId, res)
    else await refreshMessages()
  }

  async function confirmAll(messageId: number, overrides: Record<string, AiPayload>) {
    const res = await api.confirmAllAiCards(messageId, overrides)
    if (res?.cards?.length) res.cards.forEach((c) => mergeCard(messageId, c.id, c))
    else await refreshMessages()
    return res
  }

  async function cancelCard(messageId: number, cardId: number) {
    const res = await api.cancelAiCard(cardId)
    mergeCard(messageId, cardId, { status: 'CANCELLED', ...(res ?? {}) })
  }

  function reset() {
    msgSeq++
    sessSeq++
    sessions.value = []
    keyword.value = ''
    currentId.value = null
    currentTitle.value = ''
    messages.value = []
    draft.value = ''
    sending.value = false
    initialized.value = false
  }

  return {
    sessions, keyword, currentId, messages, sessionsLoading, messagesLoading, sending, draft, groups, title,
    loadSessions, openSession, refreshMessages, ensureLoaded, newSession, renameSession, removeSession, send,
    saveCard, confirmCard, confirmAll, cancelCard, reset
  }
})
