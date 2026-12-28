import { get, post, put } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type PurchaseStatus = 'DRAFT' | 'INBOUND' | 'CANCELLED'

export interface SupplierOption {
  id: number
  code: string
  name: string
  paymentTerms?: string | null
}

export interface PurchaseOrder {
  id: number
  orderNo: string
  supplierId?: number | null
  supplier: string
  warehouseId: number
  warehouseName: string
  totalAmount: Decimal
  status: PurchaseStatus
  remark?: string | null
  itemCount?: number
  createdByName?: string | null
  inboundAt?: string | null
  cancelledAt?: string | null
  createdAt: string
}

export interface PurchaseOrderItem {
  id?: number
  productId: number
  sku: string
  productName: string
  unit: string
  quantity: Decimal
  unitPrice: Decimal
  subtotal: Decimal
}

export interface PurchaseOrderDetail extends PurchaseOrder {
  items: PurchaseOrderItem[]
}

export interface PurchaseListQuery extends PageQuery {
  orderNo?: string
  supplier?: string
  warehouseId?: number | ''
  status?: PurchaseStatus | ''
}

export interface PurchaseFormPayload {
  warehouseId: number
  supplierId?: number | null
  supplier: string
  remark?: string
  items: {
    productId: number
    quantity: number
    unitPrice: number
  }[]
}

export const fetchPurchases = (params: PurchaseListQuery) =>
  get<PageResult<PurchaseOrder>>('/purchases', params)

export const fetchPurchaseDetail = (id: number) =>
  get<PurchaseOrderDetail>(`/purchases/${id}`)

export const createPurchase = (data: PurchaseFormPayload) =>
  post<PurchaseOrderDetail>('/purchases', data)

export const updatePurchase = (id: number, data: PurchaseFormPayload) =>
  put<PurchaseOrderDetail>(`/purchases/${id}`, data)

export const inboundPurchase = (id: number) =>
  post<PurchaseOrder>(`/purchases/${id}/inbound`)

export const cancelPurchase = (id: number) =>
  post<PurchaseOrder>(`/purchases/${id}/cancel`)

/** V2: 启用状态供应商下拉选项（已登录即可调用） */
export const fetchSupplierOptions = () =>
  get<SupplierOption[]>('/suppliers/options', undefined, { silent: true })
