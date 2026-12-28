import { get } from '@/utils/request'
import type { BomResult, EligibleSale, PageResult, ProductPage, ProductType, WarehouseOption } from '@/types/api'

export const fetchWarehouseOptions = () => get<WarehouseOption[]>('/warehouses/options')

export const fetchProducts = (params: { keyword?: string; type?: ProductType; page?: number; pageSize?: number }) =>
  get<ProductPage>('/products', { page: 1, pageSize: 20, ...params })

export const fetchProductBom = (id: number) => get<BomResult>(`/products/${id}/bom`)

export async function fetchEligibleSales(keyword?: string): Promise<EligibleSale[]> {
  const data = await get<EligibleSale[] | PageResult<EligibleSale>>('/returns/eligible-sales', { keyword })
  return Array.isArray(data) ? data : (data?.list ?? [])
}
