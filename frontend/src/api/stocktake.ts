import { get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type StocktakeStatus = 'DRAFT' | 'AUDITED' | 'CANCELLED'

export interface StocktakeItemDetail {
  id?: number
  productId: number
  sku: string
  productName: string
  unit: string
  bookQty: Decimal
  actualQty: Decimal
  diffQty: Decimal
  lockedStock?: Decimal | null
}

export interface StocktakeOrder {
  id: number
  stocktakeNo: string
  warehouseId: number
  warehouseName: string
  status: StocktakeStatus
  itemCount?: number
  diffItemCount?: number
  surplusQty?: Decimal
  shortageQty?: Decimal
  remark?: string | null
  operatorName?: string | null
  auditedByName?: string | null
  auditedAt?: string | null
  createdAt: string
  items?: StocktakeItemDetail[]
}

export interface WarehouseStocktakeItem {
  productId: number
  sku: string
  productName?: string
  name?: string
  unit: string
  totalStock?: Decimal
  bookQty?: Decimal
  lockedStock?: Decimal
  availableStock?: Decimal
}

export interface StocktakeQuery extends PageQuery {
  stocktakeNo?: string
  warehouseId?: number | ''
  status?: StocktakeStatus | ''
  startDate?: string
  endDate?: string
}

export interface CreateStocktakePayload {
  warehouseId: number
  remark?: string
  items: Array<{
    productId: number
    actualQty: number
  }>
}

export function fetchStocktakes(params: StocktakeQuery) {
  const query: Record<string, unknown> = {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10
  }
  if (params.stocktakeNo?.trim()) query.stocktakeNo = params.stocktakeNo.trim()
  if (params.warehouseId !== '' && params.warehouseId != null) query.warehouseId = params.warehouseId
  if (params.status) query.status = params.status
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  return get<PageResult<StocktakeOrder>>('/stocktakes', query)
}

export function fetchStocktakeDetail(id: number) {
  return get<StocktakeOrder>(`/stocktakes/${id}`)
}

export function fetchWarehouseStocktakeItems(warehouseId: number) {
  return get<WarehouseStocktakeItem[]>('/stocktakes/warehouse-items', { warehouseId })
}

export function createStocktake(data: CreateStocktakePayload) {
  return post<StocktakeOrder>('/stocktakes', data)
}

export function auditStocktake(id: number) {
  return post<StocktakeOrder>(`/stocktakes/${id}/audit`)
}

export function cancelStocktake(id: number) {
  return post<StocktakeOrder>(`/stocktakes/${id}/cancel`)
}
