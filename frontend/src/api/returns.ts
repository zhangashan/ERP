import { get, post } from '@/utils/request'
import type { Decimal, EligibleSale, PageQuery, PageResult } from '@/types/api'

export type ReturnStatus = 'PENDING' | 'COMPLETED'

export interface ReturnOrder {
  id: number
  orderNo: string
  salesOrderId: number
  salesOrderNo: string
  warehouseId: number
  warehouseName: string
  totalQty: Decimal
  itemCount: number
  status: ReturnStatus
  remark?: string | null
  createdAt: string
}

export interface ReturnListQuery extends PageQuery {
  orderNo?: string
  salesOrderNo?: string
  warehouseId?: number | ''
  status?: ReturnStatus | ''
}

export interface EligibleSaleRecord extends EligibleSale {
  warehouseId?: number
  warehouseName?: string
  shippedAt?: string
  createdAt?: string
}

export interface ReturnCreatePayload {
  salesOrderId: number
  remark?: string
  items: {
    salesOrderItemId: number
    quantity: number
  }[]
}

export const fetchReturns = (params: ReturnListQuery) =>
  get<PageResult<ReturnOrder>>('/returns', params)

export async function fetchEligibleReturnSales(keyword?: string): Promise<EligibleSaleRecord[]> {
  const data = await get<EligibleSaleRecord[] | PageResult<EligibleSaleRecord>>(
    '/returns/eligible-sales',
    keyword ? { keyword } : undefined
  )
  return Array.isArray(data) ? data : (data?.list ?? [])
}

export const createReturn = (data: ReturnCreatePayload) =>
  post<ReturnOrder>('/returns', data)
