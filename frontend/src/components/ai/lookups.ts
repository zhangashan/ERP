import { reactive, ref } from 'vue'
import { fetchEligibleSales, fetchProducts, fetchWarehouseOptions } from '@/api/lookup'
import { get } from '@/utils/request'
import type { EligibleSale, PageResult, Product, ProductType, WarehouseOption } from '@/types/api'

export interface PmpProjectLookup {
  id: number
  code: string
  name: string
}

export interface UserLookup {
  id: number
  username?: string
  displayName: string
}

export const warehouseOptions = ref<WarehouseOption[]>([])
export const productCache = reactive(new Map<number, Product>())
export const eligibleSales = ref<EligibleSale[]>([])
export const pmpProjectOptions = ref<PmpProjectLookup[]>([])
export const userOptions = ref<UserLookup[]>([])

let whPromise: Promise<void> | null = null
export function loadWarehouses() {
  whPromise ??= fetchWarehouseOptions()
    .then((list) => { warehouseOptions.value = list ?? [] })
    .catch(() => { whPromise = null })
  return whPromise
}

let pmpProjPromise: Promise<void> | null = null
export function loadPmpProjects() {
  pmpProjPromise ??= get<PageResult<PmpProjectLookup> | PmpProjectLookup[]>('/pmp/projects', { page: 1, pageSize: 100 }, { silent: true })
    .then((res) => { pmpProjectOptions.value = Array.isArray(res) ? res : (res?.list ?? []) })
    .catch(() => { pmpProjPromise = null })
  return pmpProjPromise
}

let userPromise: Promise<void> | null = null
export function loadUserOptions() {
  userPromise ??= get<PageResult<UserLookup> | UserLookup[]>('/system/users', { page: 1, pageSize: 100 }, { silent: true })
    .then((res) => { userOptions.value = Array.isArray(res) ? res : (res?.list ?? []) })
    .catch(() => { userPromise = null })
  return userPromise
}

export async function searchProducts(keyword: string, type?: ProductType): Promise<Product[]> {
  const page = await fetchProducts({ keyword: keyword || undefined, type, pageSize: 30 })
  const list = page?.list ?? []
  list.forEach((p) => productCache.set(p.id, p))
  return list
}

export async function loadEligibleSales(keyword = '') {
  try { eligibleSales.value = await fetchEligibleSales(keyword || undefined) } catch { /* 已提示 */ }
  return eligibleSales.value
}

export const saleId = (s: EligibleSale) => (s.salesOrderId ?? s.id) as number
export const saleLabel = (s: EligibleSale) => [s.salesOrderNo ?? s.orderNo ?? `#${saleId(s)}`, s.customerName].filter(Boolean).join(' · ')

export function resetLookups() {
  whPromise = null
  pmpProjPromise = null
  userPromise = null
  warehouseOptions.value = []
  pmpProjectOptions.value = []
  userOptions.value = []
  productCache.clear()
  eligibleSales.value = []
}
