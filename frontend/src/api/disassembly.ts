import { get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export interface DisassemblyItemDetail {
  id?: number
  partProductId: number
  sku: string
  partName?: string
  productName?: string
  name?: string
  unit: string
  qty: Decimal
}

export interface DisassemblyOrder {
  id: number
  orderNo: string
  warehouseId: number
  warehouseName: string
  finishedProductId: number
  finishedProductName?: string
  productName?: string
  finishedSku?: string
  sku?: string
  unit?: string
  qty: Decimal
  status: 'COMPLETED' | string
  remark?: string | null
  operatorName?: string | null
  createdAt: string
  items?: DisassemblyItemDetail[]
}

export interface DisassemblyPreviewPart {
  partProductId: number
  sku: string
  name?: string
  productName?: string
  unit: string
  bomQty: Decimal
  returnQty: Decimal
}

export interface DisassemblyPreviewResult {
  warehouseId?: number
  finishedProductId?: number
  finishedProductName?: string
  finishedSku?: string
  qty?: Decimal
  availableStock: Decimal
  sufficient?: boolean
  canDisassemble?: boolean
  parts: DisassemblyPreviewPart[]
}

export interface DisassemblyQuery extends PageQuery {
  orderNo?: string
  warehouseId?: number | ''
  finishedProductId?: number | ''
  startDate?: string
  endDate?: string
}

export interface CreateDisassemblyPayload {
  warehouseId: number
  finishedProductId: number
  qty: number
  remark?: string
}

export function fetchDisassemblyOrders(params: DisassemblyQuery) {
  const query: Record<string, unknown> = {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10
  }
  if (params.orderNo?.trim()) query.orderNo = params.orderNo.trim()
  if (params.warehouseId !== '' && params.warehouseId != null) query.warehouseId = params.warehouseId
  if (params.finishedProductId !== '' && params.finishedProductId != null) {
    query.finishedProductId = params.finishedProductId
  }
  if (params.startDate) query.startDate = params.startDate
  if (params.endDate) query.endDate = params.endDate
  return get<PageResult<DisassemblyOrder>>('/disassembly', query)
}

export function previewDisassembly(data: { warehouseId: number; finishedProductId: number; qty: number }) {
  return post<DisassemblyPreviewResult>('/disassembly/preview', data)
}

export function createDisassembly(data: CreateDisassemblyPayload) {
  return post<DisassemblyOrder>('/disassembly', data)
}
