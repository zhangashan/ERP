import { del, get, patch, post } from '@/utils/request'
import type { PageResult } from '@/types/api'
import type { AiActionCard, AiChatResult, AiConfirmAllResult, AiMessage, AiPayload, AiSession } from '@/types/ai'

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
