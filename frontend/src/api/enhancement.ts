import { del, get, patch, post, put } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

// ============================================================================
// 1. 销售报价单
// ============================================================================
export type SalesQuoteStatus = 'DRAFT' | 'SENT' | 'ACCEPTED' | 'CONVERTED' | 'EXPIRED'

export interface SalesQuoteItem {
  id?: number
  productId: number
  sku?: string
  productName?: string
  unit?: string
  quantity: number
  unitPrice: number
  costPrice?: number
  subtotal?: Decimal
  costSubtotal?: Decimal
  grossProfit?: Decimal
}

export interface SalesQuote {
  id: number
  quoteNo: string
  customerId?: number | null
  customerName: string
  warehouseId: number
  warehouseName?: string
  validUntil: string
  totalAmount: Decimal
  totalCost: Decimal
  grossProfit: Decimal
  grossMarginPct: Decimal
  status: SalesQuoteStatus
  convertedOrderId?: number | null
  convertedOrderNo?: string | null
  remark?: string | null
  createdAt: string
  items?: SalesQuoteItem[]
}

export interface SalesQuotePayload {
  customerId?: number | null
  customerName?: string
  warehouseId: number
  validUntil: string
  remark?: string
  items: Array<{
    productId: number
    quantity: number
    unitPrice: number
    costPrice?: number
  }>
}

export const fetchSalesQuotes = (params: PageQuery & { keyword?: string; status?: string; warehouseId?: number }) =>
  get<PageResult<SalesQuote>>('/enhancement/sales-quotes', params)

export const fetchSalesQuoteDetail = (id: number) =>
  get<SalesQuote>('/enhancement/sales-quotes/' + id)

export const createSalesQuote = (data: SalesQuotePayload) =>
  post<SalesQuote>('/enhancement/sales-quotes', data)

export const updateSalesQuote = (id: number, data: SalesQuotePayload) =>
  put<SalesQuote>('/enhancement/sales-quotes/' + id, data)

export const updateSalesQuoteStatus = (id: number, status: SalesQuoteStatus) =>
  patch<SalesQuote>('/enhancement/sales-quotes/' + id + '/status', { status })

export const convertSalesQuoteToOrder = (id: number) =>
  post<SalesQuote & { salesOrder?: { id: number; orderNo: string } }>('/enhancement/sales-quotes/' + id + '/convert')

export const deleteSalesQuote = (id: number) =>
  del<void>('/enhancement/sales-quotes/' + id)

// ============================================================================
// 2. 采购申请与库存预警补货
// ============================================================================
export type PurchaseRequestStatus = 'DRAFT' | 'PENDING_APPROVAL' | 'APPROVED' | 'REJECTED' | 'CONVERTED'

export interface LowStockAlertItem {
  warehouseId: number
  warehouseName: string
  productId: number
  sku: string
  productName: string
  unit: string
  defaultSupplier?: string | null
  defaultPurchasePrice: number
  totalStock: number
  lockedStock: number
  availableStock: number
  safetyStock: number
  deficitQty: number
  suggestedQty: number
  estimatedAmount: number
}

export interface PurchaseRequest {
  id: number
  requestNo: string
  warehouseId: number
  warehouseName?: string
  supplierId?: number | null
  supplierName?: string | null
  sourceType: 'MANUAL' | 'INVENTORY_ALERT'
  urgency: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'
  totalAmount: Decimal
  status: PurchaseRequestStatus
  convertedPoId?: number | null
  convertedPoNo?: string | null
  remark?: string | null
  createdAt: string
  items?: Array<{
    id: number
    productId: number
    sku: string
    productName: string
    unit: string
    currentStock: number
    safetyStock: number
    suggestedQty: number
    requestQty: number
    estimatedPrice: number
    subtotal: number
  }>
}

export interface PurchaseRequestPayload {
  warehouseId: number
  supplierId?: number | null
  supplierName?: string
  sourceType?: 'MANUAL' | 'INVENTORY_ALERT'
  urgency?: 'LOW' | 'NORMAL' | 'HIGH' | 'URGENT'
  remark?: string
  items: Array<{
    productId: number
    currentStock?: number
    safetyStock?: number
    suggestedQty?: number
    requestQty: number
    estimatedPrice?: number
  }>
}

export const fetchLowStockAlerts = (params?: { warehouseId?: number; keyword?: string }) =>
  get<LowStockAlertItem[]>('/enhancement/purchase-requests/low-stock-alerts', params)

export const fetchPurchaseRequests = (params: PageQuery & { keyword?: string; status?: string; warehouseId?: number }) =>
  get<PageResult<PurchaseRequest>>('/enhancement/purchase-requests', params)

export const fetchPurchaseRequestDetail = (id: number) =>
  get<PurchaseRequest>('/enhancement/purchase-requests/' + id)

export const createPurchaseRequest = (data: PurchaseRequestPayload) =>
  post<PurchaseRequest>('/enhancement/purchase-requests', data)

export const createDirectPoFromAlerts = (data: Omit<PurchaseRequestPayload, 'sourceType' | 'urgency'>) =>
  post<{ id: number; orderNo: string }>('/enhancement/purchase-requests/direct-po', data)

export const convertPurchaseRequestToPo = (id: number) =>
  post<PurchaseRequest & { purchaseOrder?: { id: number; orderNo: string } }>('/enhancement/purchase-requests/' + id + '/convert')

export const deletePurchaseRequest = (id: number) =>
  del<void>('/enhancement/purchase-requests/' + id)

// ============================================================================
// 3. 通用单据审批中心
// ============================================================================
export type ApprovalBizType =
  | 'PURCHASE_ORDER'
  | 'TRANSFER_ORDER'
  | 'SALES_QUOTE'
  | 'CUSTOMS_DECLARATION'
  | 'PURCHASE_REQUEST'

export type ApprovalStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'WITHDRAWN'

export interface ApprovalLogItem {
  id: number
  requestId: number
  action: 'SUBMIT' | 'APPROVE' | 'REJECT' | 'WITHDRAW'
  operatorId: number
  operatorName: string
  comment?: string | null
  createdAt: string
}

export interface ApprovalRequest {
  id: number
  approvalNo: string
  bizType: ApprovalBizType
  bizId?: number | null
  bizNo: string
  title: string
  amount: Decimal
  applicantId: number
  applicantName: string
  approverId?: number | null
  approverName?: string | null
  status: ApprovalStatus
  applyReason?: string | null
  reviewComment?: string | null
  reviewedAt?: string | null
  createdAt: string
  logs?: ApprovalLogItem[]
}

export interface ApprovalSubmitPayload {
  bizType: ApprovalBizType
  bizId?: number | null
  bizNo: string
  title: string
  amount?: number
  applyReason?: string
}

export const fetchApprovals = (
  params: PageQuery & { scope?: 'ALL' | 'PENDING' | 'MINE' | 'REVIEWED'; bizType?: string; status?: string; keyword?: string }
) => get<PageResult<ApprovalRequest> & { summary?: { pendingCount: number; approvedCount: number; rejectedCount: number } }>('/enhancement/approvals', params)

export const fetchApprovalDetail = (id: number) =>
  get<ApprovalRequest>('/enhancement/approvals/' + id)

export const submitApproval = (data: ApprovalSubmitPayload) =>
  post<ApprovalRequest>('/enhancement/approvals', data)

export const approveRequest = (id: number, comment?: string) =>
  post<ApprovalRequest>('/enhancement/approvals/' + id + '/approve', { comment })

export const rejectRequest = (id: number, comment: string) =>
  post<ApprovalRequest>('/enhancement/approvals/' + id + '/reject', { comment })

export const withdrawApproval = (id: number) =>
  post<ApprovalRequest>('/enhancement/approvals/' + id + '/withdraw')

// ============================================================================
// 4. 发票台账与应收/应付账龄分析
// ============================================================================
export type InvoiceType = 'OUTPUT' | 'INPUT'
export type InvoiceStatus = 'DRAFT' | 'ISSUED' | 'VOIDED'

export interface ErpInvoice {
  id: number
  invoiceNo: string
  invoiceType: InvoiceType
  billId?: number | null
  billNo?: string | null
  counterpartyName: string
  taxNo?: string | null
  amountExclTax: Decimal
  taxRate: Decimal
  taxAmount: Decimal
  totalAmount: Decimal
  issueDate: string
  status: InvoiceStatus
  remark?: string | null
  createdAt?: string
}

export interface InvoicePayload {
  invoiceNo: string
  invoiceType: InvoiceType
  billId?: number | null
  billNo?: string | null
  counterpartyName: string
  taxNo?: string | null
  totalAmount: number
  taxRate: number
  issueDate: string
  status?: InvoiceStatus
  remark?: string | null
}

export interface AgingBucket {
  label: string
  key: string
  amount: number
  ratio: number
}

export interface AgingCounterpartyRow {
  counterpartyName: string
  billCount: number
  bucket0_30: number
  bucket31_60: number
  bucket61_90: number
  bucket90Plus: number
  totalUnpaid: number
  invoicedAmount: number
}

export interface AgingAnalysisResult {
  billType: 'RECEIVABLE' | 'PAYABLE'
  totalUnpaid: number
  totalInvoiced: number
  billCount: number
  overdueOver60: number
  buckets: AgingBucket[]
  byCounterparty: AgingCounterpartyRow[]
  bills: Array<{
    id: number
    billNo: string
    refOrderNo: string
    counterpartyName: string
    totalAmount: number
    paidAmount: number
    unpaidAmount: number
    invoicedAmount: number
    dueDate?: string | null
    agingDays: number
    bucket: string
    status: string
  }>
}

export const fetchInvoices = (params: PageQuery & { invoiceType?: string; status?: string; keyword?: string }) =>
  get<PageResult<ErpInvoice> & { summary?: { outputTotal: number; inputTotal: number; taxTotal: number } }>(
    '/enhancement/invoices-aging/invoices',
    params
  )

export const fetchInvoiceBillOptions = (billType?: 'RECEIVABLE' | 'PAYABLE') =>
  get<Array<{ id: number; billNo: string; billType: string; refOrderNo: string; counterpartyName: string; totalAmount: number; paidAmount: number; status: string }>>(
    '/enhancement/invoices-aging/bill-options',
    billType ? { billType } : undefined
  )

export const createInvoice = (data: InvoicePayload) =>
  post<ErpInvoice>('/enhancement/invoices-aging/invoices', data)

export const updateInvoice = (id: number, data: InvoicePayload) =>
  put<ErpInvoice>('/enhancement/invoices-aging/invoices/' + id, data)

export const voidInvoice = (id: number) =>
  post<ErpInvoice>('/enhancement/invoices-aging/invoices/' + id + '/void')

export const deleteInvoice = (id: number) =>
  del<void>('/enhancement/invoices-aging/invoices/' + id)

export const fetchAgingAnalysis = (billType: 'RECEIVABLE' | 'PAYABLE') =>
  get<AgingAnalysisResult>('/enhancement/invoices-aging/aging', { billType })
