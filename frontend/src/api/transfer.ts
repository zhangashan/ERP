import { get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type TransferStatus = 'DRAFT' | 'COMPLETED' | 'CANCELLED'

export interface TransferItemDetail {
  id: number
  productId: number
  sku: string
  productName: string
  unit: string
  qty: Decimal
  availableStock?: Decimal | null
}

export interface TransferOrder {
  id: number
  transferNo: string
  fromWarehouseId: number
  fromWarehouseName: string
  toWarehouseId: number
  toWarehouseName: string
  status: TransferStatus
  itemCount?: number
  totalQty?: Decimal
  remark?: string | null
  operatorName?: string | null
  confirmedAt?: string | null
  createdAt: string
  items?: TransferItemDetail[]
}

export interface TransferQuery extends PageQuery {
  transferNo?: string
  fromWarehouseId?: number | ''
  toWarehouseId?: number | ''
  status?: TransferStatus | ''
  startDate?: string
  endDate?: string
}

export interface CreateTransferPayload {
  fromWarehouseId: number
  toWarehouseId: number
  remark?: string
  items: Array<{
    productId: number
    qty: number
  }>
}

export function fetchTransfers(params: TransferQuery) {
  const query: Record<string, unknown> = {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10
  }
  if (params.transferNo?.trim()) query.transferNo = params.transferNo.trim()
  if (params.fromWarehouseId !== '' && params.fromWarehouseId != null) query.fromWarehouseId = params.fromWarehouseId
  if (params.toWarehouseId !== '' && params.toWarehouseId != null) query.toWarehouseId = params.toWarehouseId
  if (params.status) query.status = params.status
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  return get<PageResult<TransferOrder>>('/transfers', query)
}

export function fetchTransferDetail(id: number) {
  return get<TransferOrder>(`/transfers/${id}`)
}

export function createTransfer(data: CreateTransferPayload) {
  return post<TransferOrder>('/transfers', data)
}

export function confirmTransfer(id: number) {
  return post<TransferOrder>(`/transfers/${id}/confirm`)
}

export function cancelTransfer(id: number) {
  return post<TransferOrder>(`/transfers/${id}/cancel`)
}
