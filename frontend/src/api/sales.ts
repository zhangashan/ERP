import { downloadExcel, get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult, ProductType } from '@/types/api'

export type SalesStatus = 'UNPAID' | 'PAID' | 'SHIPPED' | 'CANCELLED'

export interface CustomerOption {
  id: number
  code: string
  name: string
  level?: string | null
  shippingAddress?: string | null
}

export interface SalesOrder {
  id: number
  orderNo: string
  customerId?: number | null
  customerName: string
  warehouseId: number
  warehouseName: string
  totalAmount: Decimal
  status: SalesStatus
  carrier?: string | null
  trackingNo?: string | null
  remark?: string | null
  paidAt?: string | null
  shippedAt?: string | null
  cancelledAt?: string | null
  createdAt: string
}

export interface SalesOrderItem {
  id: number
  productId: number
  sku: string
  productName: string
  productType?: ProductType
  unit: string
  quantity: Decimal
  unitPrice: Decimal
  subtotal: Decimal
  returnedQty?: Decimal
  returnableQty?: Decimal
}

export interface SalesOrderDetail extends SalesOrder {
  items: SalesOrderItem[]
}

export interface SalesListQuery extends PageQuery {
  keyword?: string
  sku?: string
  warehouseId?: number | ''
  status?: SalesStatus | ''
  startDate?: string
  endDate?: string
}

export interface SalesCreatePayload {
  warehouseId: number
  customerId?: number | null
  customerName: string
  remark?: string
  items: {
    productId: number
    quantity: number
    unitPrice: number
  }[]
}

export interface SalesShipPayload {
  carrier?: string
  trackingNo?: string
}

export const fetchSales = (params: SalesListQuery) =>
  get<PageResult<SalesOrder>>('/sales', params)

export const fetchSalesDetail = (id: number) =>
  get<SalesOrderDetail>(`/sales/${id}`)

export const createSales = (data: SalesCreatePayload) =>
  post<SalesOrderDetail>('/sales', data)

export const paySales = (id: number) =>
  post<SalesOrder>(`/sales/${id}/pay`)

export const shipSales = (id: number, data?: SalesShipPayload) =>
  post<SalesOrder>(`/sales/${id}/ship`, data)

export const cancelSales = (id: number) =>
  post<SalesOrder>(`/sales/${id}/cancel`)

export const exportSalesExcel = (params: Omit<SalesListQuery, 'page' | 'pageSize'>) =>
  downloadExcel('/sales/export', params, '销售订单.xlsx')

/** V2: 启用状态客户下拉选项（已登录即可调用） */
export const fetchCustomerOptions = () =>
  get<CustomerOption[]>('/customers/options', undefined, { silent: true })
