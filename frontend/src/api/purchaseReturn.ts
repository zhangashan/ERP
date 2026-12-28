import { get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type PurchaseReturnStatus = 'COMPLETED' | 'PENDING'

export interface PurchaseReturnItemDetail {
  id?: number
  productId: number
  sku?: string
  productName?: string
  name?: string
  unit?: string
  qty: Decimal
  unitPrice: Decimal
  subtotal: Decimal
}

export interface PurchaseReturnRecord {
  id: number
  returnNo: string
  purchaseOrderId: number
  purchaseOrderNo: string
  warehouseId: number
  warehouseName: string
  supplierName: string
  totalAmount: Decimal
  itemCount?: number
  totalQty?: Decimal
  status: PurchaseReturnStatus
  remark?: string | null
  operatorName?: string | null
  createdAt: string
  items?: PurchaseReturnItemDetail[]
}

export interface PurchaseReturnQuery extends PageQuery {
  returnNo?: string
  purchaseOrderNo?: string
  warehouseId?: number | ''
  supplierName?: string
  startDate?: string
  endDate?: string
}

export interface ReturnablePurchaseItem {
  productId: number
  sku: string
  name: string
  unit?: string
  inboundQty: Decimal
  returnedQty: Decimal
  remainingQty: Decimal
  unitPrice: Decimal
  currentAvailableStock: Decimal
}

export interface ReturnablePurchaseDetail {
  purchaseOrderId?: number
  id?: number
  purchaseOrderNo?: string
  orderNo?: string
  warehouseId: number
  warehouseName: string
  supplierName: string
  totalAmount?: Decimal
  items: ReturnablePurchaseItem[]
}

export interface CreatePurchaseReturnPayload {
  purchaseOrderId: number
  remark?: string
  items: { productId: number; qty: number }[]
}

export const fetchPurchaseReturns = (params: PurchaseReturnQuery) =>
  get<PageResult<PurchaseReturnRecord>>('/purchase-returns', params)

export const fetchReturnablePurchase = (purchaseOrderId: number) =>
  get<ReturnablePurchaseDetail>(`/purchase-returns/returnable/${purchaseOrderId}`)

export const createPurchaseReturn = (data: CreatePurchaseReturnPayload) =>
  post<PurchaseReturnRecord>('/purchase-returns', data)
