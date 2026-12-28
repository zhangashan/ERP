import { del, get, post, put } from '@/utils/request'
import type { PageQuery, PageResult } from '@/types/api'

export interface SupplierItem {
  id: number
  code: string
  name: string
  contactName?: string | null
  phone?: string | null
  email?: string | null
  address?: string | null
  paymentTerms?: string | null
  status: number
  remark?: string | null
  createdAt?: string
  updatedAt?: string
}

export interface SupplierOption {
  id: number
  code: string
  name: string
  paymentTerms?: string | null
}

export interface SupplierQuery extends PageQuery {
  keyword?: string
  status?: number | ''
}

export interface SupplierPayload {
  code: string
  name: string
  contactName?: string | null
  phone?: string | null
  email?: string | null
  address?: string | null
  paymentTerms?: string | null
  status: number
  remark?: string | null
}

export function fetchSuppliers(params: SupplierQuery) {
  const query: Record<string, unknown> = {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10
  }
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  if (params.status !== '' && params.status != null) query.status = params.status
  return get<PageResult<SupplierItem>>('/suppliers', query)
}

export function fetchSupplierOptions() {
  return get<SupplierOption[]>('/suppliers/options')
}

export function createSupplier(data: SupplierPayload) {
  return post<SupplierItem>('/suppliers', data)
}

export function updateSupplier(id: number, data: SupplierPayload) {
  return put<SupplierItem>(`/suppliers/${id}`, data)
}

export function deleteSupplier(id: number) {
  return del<void>(`/suppliers/${id}`)
}
