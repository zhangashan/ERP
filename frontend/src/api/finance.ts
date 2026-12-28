import { downloadExcel, get, post } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type FinanceBillType = 'RECEIVABLE' | 'PAYABLE'
export type FinanceBillStatus = 'UNPAID' | 'PARTIAL' | 'PAID'
export type PaymentMethod = 'BANK' | 'ALIPAY' | 'WECHAT' | 'CASH' | 'OTHER'

export interface FinanceBill {
  id: number
  billNo: string
  billType: FinanceBillType
  refOrderType: 'SALE' | 'PURCHASE' | string
  refOrderId: number
  refOrderNo: string
  counterpartyName: string
  totalAmount: Decimal
  paidAmount: Decimal
  unpaidAmount?: Decimal
  status: FinanceBillStatus
  dueDate?: string | null
  overdue?: boolean
  remark?: string | null
  createdAt: string
  updatedAt?: string
}

export interface FinanceSummary {
  totalAmount: Decimal
  paidAmount: Decimal
  unpaidAmount: Decimal
  overdueCount: number
}

export interface FinanceBillPage extends PageResult<FinanceBill> {
  summary?: FinanceSummary
}

export interface FinancePayment {
  id: number
  billId?: number
  amount: Decimal
  paymentMethod: PaymentMethod
  paidAt: string
  remark?: string | null
  operatorName?: string | null
  createdAt?: string
}

export interface FinanceBillDetail extends FinanceBill {
  payments: FinancePayment[]
}

export interface FinanceBillQuery extends PageQuery {
  billType: FinanceBillType
  status?: FinanceBillStatus | ''
  counterpartyName?: string
  refOrderNo?: string
  overdueOnly?: boolean
  startDate?: string
  endDate?: string
}

export interface CreateFinancePaymentPayload {
  amount: number
  paymentMethod: PaymentMethod
  paidAt: string
  remark?: string
}

export const PAYMENT_METHOD_OPTIONS: { value: PaymentMethod; label: string }[] = [
  { value: 'BANK', label: '银行转账' },
  { value: 'ALIPAY', label: '支付宝' },
  { value: 'WECHAT', label: '微信支付' },
  { value: 'CASH', label: '现金' },
  { value: 'OTHER', label: '其他方式' }
]

export const PAYMENT_METHOD_LABELS: Record<PaymentMethod, string> = {
  BANK: '银行转账',
  ALIPAY: '支付宝',
  WECHAT: '微信支付',
  CASH: '现金',
  OTHER: '其他方式'
}

export const BILL_STATUS_META: Record<FinanceBillStatus, { label: string; tag: 'danger' | 'warning' | 'success' }> = {
  UNPAID: { label: '未结清', tag: 'danger' },
  PARTIAL: { label: '部分核销', tag: 'warning' },
  PAID: { label: '已结清', tag: 'success' }
}

export const fetchFinanceBills = (params: FinanceBillQuery) =>
  get<FinanceBillPage>('/finance/bills', params)

export const fetchFinanceBillDetail = (id: number) =>
  get<FinanceBillDetail>(`/finance/bills/${id}`)

export const createFinancePayment = (id: number, data: CreateFinancePaymentPayload) =>
  post<FinanceBillDetail>(`/finance/bills/${id}/payments`, data)

export const exportFinanceBillsExcel = (
  params: Omit<FinanceBillQuery, 'page' | 'pageSize'>,
  fallbackName: string
) => downloadExcel('/finance/bills/export', params, fallbackName)
