import { get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export interface AssemblyOrderItem {
  partProductId: number
  sku: string
  productName?: string
  name?: string
  unit: string
  bomUnitQty?: Decimal
  quantity: Decimal
}

export interface AssemblyOrder {
  id: number
  orderNo: string
  warehouseId: number
  warehouseName: string
  finishedProductId: number
  sku: string
  productName: string
  unit: string
  quantity: Decimal
  status: string
  remark?: string | null
  items?: AssemblyOrderItem[]
  createdAt: string
}

export interface AssemblySummary {
  totalCount: number
  pageCompletedCount: number
}

export interface AssemblyPage extends PageResult<AssemblyOrder> {
  summary?: AssemblySummary
}

export interface AssemblyQuery extends PageQuery {
  warehouseId?: number | ''
  productName?: string
  orderNo?: string
  startDate?: string
  endDate?: string
}

export interface AssemblyPreviewPart {
  partProductId: number
  sku: string
  name: string
  unit: string
  bomUnitQty: Decimal
  requiredQty: Decimal
  availableStock: Decimal
  shortageQty: Decimal
  sufficient: boolean
  defaultSupplier?: string | null
  defaultPurchasePrice?: Decimal | null
}

export interface AssemblyPreviewResult {
  warehouseId: number
  finishedProductId: number
  finishedSku: string
  finishedName: string
  quantity: Decimal
  canAssemble: boolean
  parts: AssemblyPreviewPart[]
}

export interface AssemblyPreviewPayload {
  warehouseId: number
  finishedProductId: number
  quantity: number
}

export interface AssemblyCreatePayload extends AssemblyPreviewPayload {
  remark?: string
}

export const fetchAssemblyOrders = (params: AssemblyQuery) =>
  get<AssemblyPage>('/assemble', params)

export const previewAssembly = (data: AssemblyPreviewPayload) =>
  post<AssemblyPreviewResult>('/assemble/preview', data)

export const createAssembly = (data: AssemblyCreatePayload) =>
  post<AssemblyOrder>('/assemble', data)
