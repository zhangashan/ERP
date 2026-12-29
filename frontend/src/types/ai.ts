import type { Decimal, ProductType } from './api'

export type AiSessionGroup = 'TODAY' | 'LAST_7_DAYS' | 'EARLIER'

export interface AiSession {
  id: number
  title: string
  group: AiSessionGroup
  lastMessageAt: string | null
  createdAt: string
}

export type AiActionType =
  | 'CREATE_PURCHASE'
  | 'EXECUTE_ASSEMBLY'
  | 'CREATE_PRODUCT'
  | 'CREATE_SALES'
  | 'CREATE_RETURN'
  | 'CREATE_PMP_TASK'

export type AiCardStatus = 'PENDING' | 'EXECUTED' | 'NEEDS_REVIEW' | 'CANCELLED'
export type AiInputType =
  | 'warehouse_select'
  | 'product_select'
  | 'part_select'
  | 'pmp_project_select'
  | 'user_select'
  | 'date'
  | 'text'
  | 'number'

export interface AiMissingField {
  field: string
  label: string
  inputType: AiInputType
  required: boolean
  hint?: string
}

export interface OrderItemPayload {
  productId?: number | null
  quantity?: Decimal | null
  unitPrice?: Decimal | null
  [key: string]: unknown
}

export interface BomItemPayload {
  partProductId?: number | null
  quantity?: Decimal | null
  [key: string]: unknown
}

export interface ReturnItemPayload {
  salesOrderItemId?: number | null
  quantity?: Decimal | null
  [key: string]: unknown
}

export interface CreatePurchasePayload { warehouseId?: number | null; supplier?: string | null; remark?: string; items?: OrderItemPayload[] }
export interface ExecuteAssemblyPayload { warehouseId?: number | null; finishedProductId?: number | null; quantity?: Decimal | null; remark?: string }
export interface CreateProductPayload { sku?: string; name?: string; type?: ProductType; unit?: string; defaultSupplier?: string; defaultPurchasePrice?: Decimal; bomItems?: BomItemPayload[] }
export interface CreateSalesPayload { warehouseId?: number | null; customerName?: string | null; remark?: string; items?: OrderItemPayload[] }
export interface CreateReturnPayload { salesOrderId?: number | null; remark?: string; items?: ReturnItemPayload[] }
export interface CreatePmpTaskPayload {
  projectId?: number | null
  parentId?: number | null
  wbsCode?: string | null
  title?: string | null
  taskType?: 'PHASE' | 'TASK' | 'MILESTONE' | null
  priority?: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL' | null
  assigneeId?: number | null
  plannedStart?: string | null
  plannedEnd?: string | null
  plannedHours?: Decimal | null
  plannedValuePv?: Decimal | null
}

export interface AiPayloadMap {
  CREATE_PURCHASE: CreatePurchasePayload
  EXECUTE_ASSEMBLY: ExecuteAssemblyPayload
  CREATE_PRODUCT: CreateProductPayload
  CREATE_SALES: CreateSalesPayload
  CREATE_RETURN: CreateReturnPayload
  CREATE_PMP_TASK: CreatePmpTaskPayload
}

export type AiPayload = Record<string, unknown>

export interface AiActionCard {
  id: number
  actionType: AiActionType
  title: string
  summary: string
  status: AiCardStatus
  payload: AiPayload
  missingFields: AiMissingField[]
  resultMessage: string | null
  resultRefNo: string | null
}

export interface AiMessage {
  id: number
  role: 'USER' | 'ASSISTANT'
  content: string
  createdAt: string
  actionCards?: AiActionCard[]
}

export interface AiChatResult {
  userMessage: AiMessage
  assistantMessage: AiMessage
}

export interface AiConfirmAllResult {
  total: number
  executed: number
  needsReview: number
  skipped: number
  cards: AiActionCard[]
}

export type AiProviderKey =
  | 'openai'
  | 'deepseek'
  | 'dashscope'
  | 'zhipu'
  | 'siliconflow'
  | 'moonshot'
  | 'openai_compatible'

export type AiProtocolType = 'chat_completions' | 'responses'

export interface AiProviderPreset {
  id: AiProviderKey | string
  label: string
  protocol: AiProtocolType
  baseUrl: string
  defaultModel: string
  models: string[]
  description: string
}

export interface AiApiProfile {
  id: number
  name: string
  provider: string
  protocol: AiProtocolType
  baseUrl: string
  apiKeyMasked: string
  apiKeyConfigured: boolean
  model: string
  temperature: number | null
  maxTokens: number | null
  topP: number | null
  timeoutMs: number
  systemPrompt: string
  isActive: boolean
  isEnabled: boolean
  remark: string
  createdAt?: string
  updatedAt?: string
}

export interface AiProfilesBundle {
  aiEnabled: boolean
  activeProfileId: number | null
  profiles: AiApiProfile[]
  presets: AiProviderPreset[]
}

export interface AiProfilePayload {
  name: string
  provider: string
  protocol: AiProtocolType
  baseUrl: string
  apiKey?: string
  clearApiKey?: boolean
  model: string
  temperature?: number | null
  maxTokens?: number | null
  topP?: number | null
  timeoutMs?: number
  systemPrompt?: string
  isActive?: boolean
  isEnabled?: boolean
  remark?: string
}

export interface AiProfileTestPayload {
  profileId?: number | null
  provider?: string
  protocol?: AiProtocolType
  baseUrl?: string
  apiKey?: string
  model?: string
  timeoutMs?: number
}

export interface AiProfileTestResult {
  ok: boolean
  latencyMs: number
  httpStatus: number | null
  model: string
  message: string
  replyPreview: string
}
