import { del, get, post, put } from '@/utils/request'
import type { PageResult, WarehouseOption } from '@/types/api'

export interface WarehouseItem {
  id: number
  name: string
  address?: string | null
  inStockSkuCount?: number
  createdAt?: string
}

export interface WarehousePage extends PageResult<WarehouseItem> {
  summary?: {
    totalWarehouses: number
    pageInStockSkuCount: number
  }
}

export interface WarehouseQuery {
  keyword?: string
  page?: number
  pageSize?: number
}

export interface WarehousePayload {
  name: string
  address?: string | null
}

export const listWarehouses = (params: WarehouseQuery) =>
  get<WarehousePage>('/warehouses', {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10,
    ...(params.keyword?.trim() ? { keyword: params.keyword.trim() } : {})
  })

export const listWarehouseOptions = () => get<WarehouseOption[]>('/warehouses/options')

export const createWarehouse = (data: WarehousePayload) => post<WarehouseItem>('/warehouses', data)

export const updateWarehouse = (id: number, data: WarehousePayload) => put<WarehouseItem>(`/warehouses/${id}`, data)

export const deleteWarehouse = (id: number) => del<void>(`/warehouses/${id}`)
