import { del, get, http, post, put } from '@/utils/request'
import type { Decimal, PageQuery, PageResult } from '@/types/api'

export type ShipmentType = 'DOMESTIC' | 'INTERNATIONAL'
export type TransportMode = 'SEA' | 'AIR' | 'EXPRESS' | 'RAIL' | 'TRUCK'
export type ShipmentStatus =
  | 'DRAFT'
  | 'BOOKED'
  | 'PICKED_UP'
  | 'IN_TRANSIT'
  | 'CUSTOMS_HOLD'
  | 'CLEARED'
  | 'DELIVERED'
  | 'CANCELLED'

export type InventoryDeductionSource = 'NONE' | 'SALES_ORDER_EXISTING' | 'LOGISTICS_SYNCED'

export type CustomsDeclarationType = 'EXPORT' | 'IMPORT'
export type CustomsStatus =
  | 'DRAFT'
  | 'PENDING'
  | 'INSPECTING'
  | 'RELEASED'
  | 'CLEARED'
  | 'EXCEPTION'
  | 'CANCELLED'

export type CustomsAttachmentType =
  | 'PACKING_LIST'
  | 'COMMERCIAL_INVOICE'
  | 'BILL_OF_LADING'
  | 'CERTIFICATE_OF_ORIGIN'
  | 'CUSTOMS_FORM'
  | 'OTHER'

export interface IncotermOption {
  code: string
  zhName: string
  enName: string
  transportMode: string
  riskTransfer: string
  costResponsibility: string
}

export interface EligibleSalesOrder {
  id: number
  orderNo: string
  customerId?: number | null
  customerName: string
  warehouseId: number
  warehouseName: string
  totalAmount: Decimal
  status: 'PAID' | 'SHIPPED'
  carrier?: string | null
  trackingNo?: string | null
  paidAt?: string | null
  shippedAt?: string | null
  createdAt: string
  existingShipmentId?: number | null
  existingShipmentNo?: string | null
  inventoryAlreadyDeducted: boolean
  canCreateShipment: boolean
  syncHint: string
}

export interface ShipmentItem {
  id?: number
  shipmentId?: number
  salesOrderItemId?: number | null
  productId?: number | null
  sku?: string | null
  productName: string
  productNameEn?: string | null
  hsCode?: string | null
  quantity: Decimal
  unit?: string | null
  unitPrice?: Decimal
  totalAmount?: Decimal
  currency?: string | null
  cartonNo?: string | null
  packageCount?: number
  unitWeightKg?: Decimal
  grossWeightKg?: Decimal
  netWeightKg?: Decimal
  volumeCbm?: Decimal
  originCountry?: string | null
}

export interface TrackingEvent {
  id: number
  shipmentId: number
  trackingNo?: string | null
  eventTime: string
  location?: string | null
  statusCode: string
  description: string
  source: 'MANUAL' | 'CARRIER_API' | 'SYSTEM'
  operator?: string | null
  createdAt?: string
}

export interface CustomsSummaryItem {
  id: number
  declarationNo: string
  declarationType: CustomsDeclarationType
  customsPort?: string | null
  status: CustomsStatus
  totalDeclaredValue: Decimal
  currency: string
  submittedAt?: string | null
  clearedAt?: string | null
}

export interface LogisticsShipment {
  id: number
  shipmentNo: string
  salesOrderId?: number | null
  salesOrderNo?: string | null
  salesOrderStatus?: string | null
  warehouseId: number
  warehouseName?: string
  customerId?: number | null
  customerName?: string | null
  shipmentType: ShipmentType
  transportMode: TransportMode
  incoterm?: string | null
  originPort?: string | null
  destinationPort?: string | null
  destinationCountry?: string | null
  carrierName?: string | null
  trackingNo?: string | null
  containerNo?: string | null
  vesselFlightNo?: string | null
  consigneeName?: string | null
  consigneePhone?: string | null
  consigneeAddress?: string | null
  totalPackages: number
  grossWeightKg: Decimal
  netWeightKg: Decimal
  volumeCbm: Decimal
  freightCost: Decimal
  insuranceCost: Decimal
  currency: string
  status: ShipmentStatus
  inventoryDeductionSource: InventoryDeductionSource
  inventorySyncedAt?: string | null
  etd?: string | null
  atd?: string | null
  eta?: string | null
  ata?: string | null
  remark?: string | null
  customsCount?: number
  createdAt: string
  updatedAt?: string
}

export interface LogisticsShipmentDetail extends LogisticsShipment {
  items: ShipmentItem[]
  trackingEvents: TrackingEvent[]
  customsDeclarations: CustomsSummaryItem[]
  inventorySyncNotice?: string
}

export interface ShipmentListQuery extends PageQuery {
  keyword?: string
  status?: ShipmentStatus | ''
  shipmentType?: ShipmentType | ''
  transportMode?: TransportMode | ''
  warehouseId?: number | ''
  startDate?: string
  endDate?: string
}

export interface ShipmentSavePayload {
  salesOrderId?: number | null
  warehouseId: number
  customerId?: number | null
  customerName?: string | null
  shipmentType: ShipmentType
  transportMode: TransportMode
  incoterm?: string | null
  originPort?: string | null
  destinationPort?: string | null
  destinationCountry?: string | null
  carrierName?: string | null
  trackingNo?: string | null
  containerNo?: string | null
  vesselFlightNo?: string | null
  consigneeName?: string | null
  consigneePhone?: string | null
  consigneeAddress?: string | null
  totalPackages?: number
  grossWeightKg?: number
  netWeightKg?: number
  volumeCbm?: number
  freightCost?: number
  insuranceCost?: number
  currency?: string
  etd?: string | null
  eta?: string | null
  remark?: string | null
  autoShipSalesOrder?: boolean
  items: ShipmentItem[]
}

export interface ShipmentPrintDocument {
  docType: 'PACKING_LIST' | 'COMMERCIAL_INVOICE'
  docNo: string
  issueDate: string
  seller: {
    companyName: string
    companyNameEn: string
    address: string
    phone: string
  }
  shipment: LogisticsShipmentDetail
  items: ShipmentItem[]
  totals: {
    totalQuantity: Decimal
    totalPackages: number
    totalGrossWeightKg: Decimal
    totalNetWeightKg: Decimal
    totalVolumeCbm: Decimal
    goodsAmount: Decimal
    freightCost: Decimal
    insuranceCost: Decimal
    grandTotal: Decimal
  }
}

export interface CustomsItem {
  id?: number
  declarationId?: number
  productId?: number | null
  sku?: string | null
  productName: string
  hsCode: string
  declarationElements?: string | null
  quantity: Decimal
  unit?: string | null
  unitPrice: Decimal
  declaredValue?: Decimal
  currency?: string | null
  dutyRate?: Decimal
  dutyAmount?: Decimal
  originCountry?: string | null
}

export interface CustomsAttachment {
  id: number
  declarationId: number
  fileName: string
  fileType: CustomsAttachmentType
  fileSize: number
  mimeType?: string | null
  uploadedBy?: number | null
  downloadUrl: string
  createdAt: string
}

export interface CustomsDeclaration {
  id: number
  declarationNo: string
  shipmentId: number
  shipmentNo: string
  warehouseId: number
  warehouseName?: string
  declarationType: CustomsDeclarationType
  tradeMode: string
  customsPort?: string | null
  brokerName?: string | null
  incoterm?: string | null
  originCountry: string
  destinationCountry?: string | null
  currency: string
  totalDeclaredValue: Decimal
  dutyAmount: Decimal
  vatAmount: Decimal
  status: CustomsStatus
  statusRemark?: string | null
  attachmentUrl?: string | null
  attachmentName?: string | null
  attachmentCount?: number
  trackingNo?: string | null
  customerName?: string | null
  shipmentStatus?: ShipmentStatus | null
  submittedAt?: string | null
  clearedAt?: string | null
  remark?: string | null
  createdAt: string
  updatedAt?: string
}

export interface CustomsDeclarationDetail extends CustomsDeclaration {
  items: CustomsItem[]
  attachments: CustomsAttachment[]
}

export interface CustomsListQuery extends PageQuery {
  keyword?: string
  hsCode?: string
  declarationType?: CustomsDeclarationType | ''
  status?: CustomsStatus | ''
  warehouseId?: number | ''
  startDate?: string
  endDate?: string
}

export interface CustomsSavePayload {
  shipmentId: number
  declarationType: CustomsDeclarationType
  tradeMode: string
  customsPort?: string | null
  brokerName?: string | null
  incoterm?: string | null
  originCountry?: string | null
  destinationCountry?: string | null
  currency?: string
  vatAmount?: number
  remark?: string | null
  items: CustomsItem[]
}

export interface PageResultWithSummary<T> extends PageResult<T> {
  summary?: Record<string, number | string | null>
}

// ---------- 物流发货单 & 轨迹 API ----------

export const fetchIncoterms = () =>
  get<IncotermOption[]>('/logistics/incoterms', undefined, { silent: true })

export const fetchEligibleSalesForLogistics = (params?: { keyword?: string; warehouseId?: number }) =>
  get<EligibleSalesOrder[]>('/logistics/eligible-sales', params)

export const fetchShipments = (params: ShipmentListQuery) =>
  get<PageResultWithSummary<LogisticsShipment>>('/logistics/shipments', params)

export const fetchShipmentDetail = (id: number) =>
  get<LogisticsShipmentDetail>(`/logistics/shipments/${id}`)

export const createShipment = (data: ShipmentSavePayload) =>
  post<LogisticsShipmentDetail>('/logistics/shipments', data)

export const updateShipment = (id: number, data: ShipmentSavePayload) =>
  put<LogisticsShipmentDetail>(`/logistics/shipments/${id}`, data)

export const deleteShipment = (id: number) =>
  del<void>(`/logistics/shipments/${id}`)

export const transitionShipmentStatus = (
  id: number,
  data: { status: ShipmentStatus; location?: string; remark?: string }
) => post<LogisticsShipmentDetail>(`/logistics/shipments/${id}/status`, data)

export const fetchShipmentPrintDocument = (
  id: number,
  docType: 'PACKING_LIST' | 'COMMERCIAL_INVOICE'
) => get<ShipmentPrintDocument>(`/logistics/shipments/${id}/print-document`, { docType })

export const addShipmentTracking = (
  shipmentId: number,
  data: {
    eventTime?: string | null
    location?: string
    statusCode: string
    description: string
    syncShipmentStatus?: boolean
  }
) => post<TrackingEvent>(`/logistics/shipments/${shipmentId}/tracking`, data)

export const deleteShipmentTracking = (eventId: number) =>
  del<void>(`/logistics/tracking/${eventId}`)

// ---------- 报关与清关 API ----------

export const fetchCustomsDeclarations = (params: CustomsListQuery) =>
  get<PageResultWithSummary<CustomsDeclaration>>('/logistics/customs', params)

export const fetchCustomsDetail = (id: number) =>
  get<CustomsDeclarationDetail>(`/logistics/customs/${id}`)

export const createCustomsDeclaration = (data: CustomsSavePayload) =>
  post<CustomsDeclarationDetail>('/logistics/customs', data)

export const createCustomsFromShipment = (data: {
  shipmentId: number
  declarationType?: CustomsDeclarationType
  tradeMode?: string
  customsPort?: string
  brokerName?: string
  remark?: string
}) => post<CustomsDeclarationDetail>('/logistics/customs/from-shipment', data)

export const updateCustomsDeclaration = (id: number, data: CustomsSavePayload) =>
  put<CustomsDeclarationDetail>(`/logistics/customs/${id}`, data)

export const deleteCustomsDeclaration = (id: number) =>
  del<void>(`/logistics/customs/${id}`)

export const transitionCustomsStatus = (
  id: number,
  data: { status: CustomsStatus; statusRemark?: string; location?: string }
) => post<CustomsDeclarationDetail>(`/logistics/customs/${id}/status`, data)

export const fetchCustomsAttachments = (declarationId: number) =>
  get<CustomsAttachment[]>(`/logistics/customs/${declarationId}/attachments`)

export const uploadCustomsAttachment = (
  declarationId: number,
  file: File,
  fileType: CustomsAttachmentType = 'OTHER'
) => {
  const form = new FormData()
  form.append('file', file)
  form.append('fileType', fileType)
  return post<CustomsAttachment>(`/logistics/customs/${declarationId}/attachments`, form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export async function downloadCustomsAttachment(attachmentId: number, fallbackName = 'attachment') {
  const res = await http.request<Blob>({
    method: 'GET',
    url: `/logistics/customs/attachments/${attachmentId}/download`,
    responseType: 'blob',
    timeout: 120000
  })
  const href = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = href
  a.download = fallbackName
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(href), 1000)
}

export const deleteCustomsAttachment = (attachmentId: number) =>
  del<void>(`/logistics/customs/attachments/${attachmentId}`)
