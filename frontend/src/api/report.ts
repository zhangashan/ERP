import { downloadExcel, get } from '@/utils/request'
import type { Decimal } from '@/types/api'

export type GrossProfitDimension = 'PRODUCT' | 'CUSTOMER' | 'MONTH'
export type ReportExportType = 'INVENTORY_SUMMARY' | 'GROSS_PROFIT'

export interface InventorySummaryRow {
  productId: number
  sku: string
  name: string
  unit: string
  openingQty: Decimal
  inboundQty: Decimal
  outboundQty: Decimal
  closingQty: Decimal
}

export interface InventorySummaryQuery {
  month: string
  warehouseId?: number | ''
  categoryId?: number | ''
  keyword?: string
}

export interface GrossProfitSummary {
  salesAmount: Decimal
  estCostAmount: Decimal
  grossProfit: Decimal
  grossMarginPct: Decimal
}

export interface GrossProfitRow {
  productId?: number
  sku?: string
  name?: string
  customerName?: string
  month?: string
  label?: string
  salesQty?: Decimal
  orderCount?: number
  salesAmount: Decimal
  estCostAmount: Decimal
  grossProfit: Decimal
  grossMarginPct: Decimal
}

export interface GrossProfitTrendPoint {
  month: string
  salesAmount: Decimal
  estCostAmount: Decimal
  grossProfit: Decimal
}

export interface GrossProfitReport {
  summary: GrossProfitSummary
  list: GrossProfitRow[]
  trend: GrossProfitTrendPoint[]
}

export interface GrossProfitQuery {
  dimension: GrossProfitDimension
  startDate: string
  endDate: string
  warehouseId?: number | ''
}

export async function fetchInventorySummaryReport(params: InventorySummaryQuery): Promise<InventorySummaryRow[]> {
  const data = await get<InventorySummaryRow[] | { list: InventorySummaryRow[] }>('/reports/inventory-summary', params)
  return Array.isArray(data) ? data : (data?.list ?? [])
}

export const fetchGrossProfitReport = (params: GrossProfitQuery) =>
  get<GrossProfitReport>('/reports/gross-profit', params)

export const exportReportExcel = (
  params: Record<string, string | number | undefined>,
  fallbackName: string
) => downloadExcel('/reports/export', params, fallbackName)
