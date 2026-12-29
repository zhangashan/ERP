import { del, get, patch, post, put } from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  AiActionCard,
  AiApiProfile,
  AiChatResult,
  AiConfirmAllResult,
  AiMessage,
  AiPayload,
  AiProfilePayload,
  AiProfilesBundle,
  AiProfileTestPayload,
  AiProfileTestResult,
  AiProviderPreset,
  AiSession
} from '@/types/ai'

function asList<T>(data: T[] | PageResult<T> | null | undefined): T[] {
  if (!data) return []
  return Array.isArray(data) ? data : (data.list ?? [])
}

export const fetchAiSessions = async (keyword?: string) =>
  asList(await get<AiSession[] | PageResult<AiSession>>('/ai/sessions', { keyword: keyword || undefined }))

export const createAiSession = (title?: string) => post<AiSession>('/ai/sessions', title ? { title } : {})
export const renameAiSession = (sessionId: number, title: string) => patch<AiSession | null>(`/ai/sessions/${sessionId}`, { title })
export const deleteAiSession = (sessionId: number) => del<null>(`/ai/sessions/${sessionId}`)

export async function fetchAiMessages(sessionId: number): Promise<AiMessage[]> {
  const data = await get<AiMessage[] | PageResult<AiMessage> | { messages: AiMessage[] }>(`/ai/sessions/${sessionId}/messages`)
  if (data && !Array.isArray(data) && 'messages' in data) return data.messages ?? []
  return asList(data as AiMessage[] | PageResult<AiMessage>)
}

export const chatAi = (sessionId: number, content: string) =>
  post<AiChatResult>(`/ai/sessions/${sessionId}/chat`, { content }, { timeout: 120000 })

export const updateAiCard = (cardId: number, payload: AiPayload) =>
  patch<Partial<AiActionCard> | null>(`/ai/cards/${cardId}`, { payload })

export const confirmAiCard = (cardId: number, payload?: AiPayload) =>
  post<Partial<AiActionCard> | null>(`/ai/cards/${cardId}/confirm`, payload ? { payload } : {})

export const confirmAllAiCards = (messageId: number, cardOverrides?: Record<string, AiPayload>) =>
  post<AiConfirmAllResult>(`/ai/messages/${messageId}/confirm-all`, cardOverrides ? { cardOverrides } : {}, { timeout: 120000 })

export const cancelAiCard = (cardId: number) => post<Partial<AiActionCard> | null>(`/ai/cards/${cardId}/cancel`)

/* ---------- AI API 多配置方案管理 (/api/v1/ai/profiles) ---------- */

export const fetchAiProfiles = () => get<AiProfilesBundle>('/ai/profiles')
export const fetchAiPresets = () => get<AiProviderPreset[]>('/ai/profiles/presets')
export const createAiProfile = (data: AiProfilePayload) => post<AiApiProfile>('/ai/profiles', data)
export const updateAiProfile = (id: number, data: AiProfilePayload) => put<AiApiProfile>(`/ai/profiles/${id}`, data)
export const deleteAiProfile = (id: number) => del<null>(`/ai/profiles/${id}`)
export const activateAiProfile = (id: number) => post<AiApiProfile>(`/ai/profiles/${id}/activate`, {})
export const setAiAssistantEnabled = (aiEnabled: boolean) => put<{ aiEnabled: boolean }>('/ai/profiles/enabled', { aiEnabled })

export const testAiProfileById = (id: number) =>
  post<AiProfileTestResult>(`/ai/profiles/${id}/test`, {}, { timeout: 30000 })

export const testAiProfileConnection = (data: AiProfileTestPayload) =>
  post<AiProfileTestResult>('/ai/profiles/test', data, { timeout: 30000 })

export async function fetchAiProfileModels(data: { profileId?: number | null; baseUrl?: string; apiKey?: string; timeoutMs?: number }): Promise<string[]> {
  const res = await post<{ models?: string[] } | string[]>('/ai/profiles/models', data, { timeout: 30000 })
  if (Array.isArray(res)) return res
  return Array.isArray(res?.models) ? res.models : []
}
