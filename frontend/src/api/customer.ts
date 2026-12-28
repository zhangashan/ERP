import { del, get, post, put } from '@/utils/request'
import type { PageQuery, PageResult } from '@/types/api'

export type CustomerLevel = 'NORMAL' | 'VIP' | 'WHOLESALE'

export interface CustomerItem {
  id: number
  code: string
  name: string
  level: CustomerLevel
  contactName?: string | null
  phone?: string | null
  email?: string | null
  shippingAddress?: string | null
  paymentTerms?: string | null
  status: number
  remark?: string | null
  createdAt?: string
  updatedAt?: string
}

export interface CustomerOption {
  id: number
  code: string
  name: string
  level: CustomerLevel
  shippingAddress?: string | null
}

export interface CustomerQuery extends PageQuery {
  keyword?: string
  level?: CustomerLevel | ''
  status?: number | ''
}

export interface CustomerPayload {
  code: string
  name: string
  level: CustomerLevel
  contactName?: string | null
  phone?: string | null
  email?: string | null
  shippingAddress?: string | null
  paymentTerms?: string | null
  status: number
  remark?: string | null
}

export function fetchCustomers(params: CustomerQuery) {
  const query: Record<string, unknown> = {
    page: params.page ?? 1,
    pageSize: params.pageSize ?? 10
  }
  if (params.keyword?.trim()) query.keyword = params.keyword.trim()
  if (params.level) query.level = params.level
  if (params.status !== '' && params.status != null) query.status = params.status
  return get<PageResult<CustomerItem>>('/customers', query)
}

export function fetchCustomerOptions() {
  return get<CustomerOption[]>('/customers/options')
}

export function createCustomer(data: CustomerPayload) {
  return post<CustomerItem>('/customers', data)
}

export function updateCustomer(id: number, data: CustomerPayload) {
  return put<CustomerItem>(`/customers/${id}`, data)
}

export function deleteCustomer(id: number) {
  return del<void>(`/customers/${id}`)
}
