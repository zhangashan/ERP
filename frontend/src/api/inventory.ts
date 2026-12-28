import { downloadExcel, get } from '@/utils/request'
import type { Decimal, PageQuery, PageResult, ProductType } from '@/types/api'

export interface InventoryItem {
  id: number
  warehouseId: number
  warehouseName: string
  productId: number
  sku: string
  productName: string
  productType: ProductType
  unit: string
  totalStock: Decimal
  lockedStock: Decimal
  availableStock: Decimal
  isLowStock: boolean
  updatedAt: string
}

export interface InventorySummary {
  matchedCount: number
  pageAvailableCount: number
  pageLowStockCount: number
  lowStockThreshold: Decimal
}

export interface InventoryPage extends PageResult<InventoryItem> {
  summary?: InventorySummary
}

export interface InventoryQuery extends PageQuery {
  warehouseId?: number | ''
  keyword?: string
}

export type InventoryBizType = 'PURCHASE' | 'ASSEMBLE' | 'DISASSEMBLE' | 'SALE' | 'RETURN' | 'TRANSFER'

export interface InventoryLogItem {
  id: number
  createdAt: string
  warehouseId: number
  warehouseName: string
  productId: number
  sku: string
  productName: string
  unit: string
  changeQty: Decimal
  beforeStock?: Decimal
  afterStock?: Decimal
  bizType: InventoryBizType
  refOrderNo?: string | null
  remark?: string | null
  operatorName?: string | null
}

export interface InventoryLogSummary {
  totalRecords: number
  pageInboundCount: number
  pageOutboundCount: number
}

export interface InventoryLogPage extends PageResult<InventoryLogItem> {
  summary?: InventoryLogSummary
}

export interface InventoryLogQuery extends PageQuery {
  warehouseId?: number | ''
  keyword?: string
  bizType?: InventoryBizType | ''
}

export const fetchInventory = (params: InventoryQuery) =>
  get<InventoryPage>('/inventory', params)

export const exportInventoryExcel = (params: Omit<InventoryQuery, 'page' | 'pageSize'>) =>
  downloadExcel('/inventory/export', params, '实时库存明细.xlsx')

export const fetchInventoryLogs = (params: InventoryLogQuery) =>
  get<InventoryLogPage>('/inventory/logs', params)
