<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  FileText,
  MapPin,
  Package,
  Plus,
  Printer,
  RefreshCw,
  Search,
  ShieldCheck,
  Trash2,
  Truck
} from 'lucide-vue-next'
import {
  addShipmentTracking,
  createCustomsFromShipment,
  createShipment,
  deleteShipment,
  deleteShipmentTracking,
  fetchEligibleSalesForLogistics,
  fetchIncoterms,
  fetchShipmentDetail,
  fetchShipmentPrintDocument,
  fetchShipments,
  transitionShipmentStatus,
  updateShipment,
  type EligibleSalesOrder,
  type IncotermOption,
  type InventoryDeductionSource,
  type LogisticsShipment,
  type LogisticsShipmentDetail,
  type ShipmentItem,
  type ShipmentPrintDocument,
  type ShipmentStatus,
  type ShipmentType,
  type TransportMode
} from '@/api/logistics'
import { fetchWarehouseOptions } from '@/api/lookup'
import { fetchSalesDetail } from '@/api/sales'
import { useAuthStore } from '@/stores/auth'
import type { WarehouseOption } from '@/types/api'
import { formatMoney, formatQty, toNumber } from '@/utils/format'
import { escapeHtml, printElement } from '@/utils/print'

const auth = useAuthStore()
const canEdit = computed(() => auth.hasPermission('logistics:shipment:edit'))
const canDelete = computed(() => auth.hasPermission('logistics:shipment:delete'))
const canCreateCustoms = computed(() => auth.hasPermission('logistics:customs:edit'))

const STATUS_META: Record<
  ShipmentStatus,
  { label: string; tag: 'info' | 'warning' | 'primary' | 'success' | 'danger' }
> = {
  DRAFT: { label: '草稿', tag: 'info' },
  BOOKED: { label: '已订舱', tag: 'primary' },
  PICKED_UP: { label: '已揽收', tag: 'primary' },
  IN_TRANSIT: { label: '运输中', tag: 'warning' },
  CUSTOMS_HOLD: { label: '海关查验/扣留', tag: 'danger' },
  CLEARED: { label: '已清关', tag: 'success' },
  DELIVERED: { label: '已签收', tag: 'success' },
  CANCELLED: { label: '已取消', tag: 'info' }
}

const NEXT_STATUS_MAP: Record<ShipmentStatus, ShipmentStatus[]> = {
  DRAFT: ['BOOKED', 'PICKED_UP', 'IN_TRANSIT', 'CANCELLED'],
  BOOKED: ['PICKED_UP', 'IN_TRANSIT', 'CANCELLED'],
  PICKED_UP: ['IN_TRANSIT', 'CUSTOMS_HOLD', 'CLEARED', 'DELIVERED', 'CANCELLED'],
  IN_TRANSIT: ['CUSTOMS_HOLD', 'CLEARED', 'DELIVERED'],
  CUSTOMS_HOLD: ['IN_TRANSIT', 'CLEARED', 'DELIVERED'],
  CLEARED: ['IN_TRANSIT', 'DELIVERED'],
  DELIVERED: [],
  CANCELLED: []
}

const MODE_LABELS: Record<TransportMode, string> = {
  SEA: '海运',
  AIR: '空运',
  EXPRESS: '国际快递',
  RAIL: '铁路/中欧班列',
  TRUCK: '陆运/卡航'
}

const INVENTORY_SYNC_META: Record<
  InventoryDeductionSource,
  { label: string; tag: 'info' | 'success' | 'warning' }
> = {
  NONE: { label: '未触发扣减', tag: 'info' },
  SALES_ORDER_EXISTING: { label: '销售单原已扣减', tag: 'success' },
  LOGISTICS_SYNCED: { label: '物流已联动扣减', tag: 'warning' }
}

const warehouses = ref<WarehouseOption[]>([])
const incoterms = ref<IncotermOption[]>([])
const eligibleSales = ref<EligibleSalesOrder[]>([])

const list = ref<LogisticsShipment[]>([])
const total = ref(0)
const summary = ref<Record<string, number | string | null>>({})
const loading = ref(false)

const filters = reactive<{
  keyword: string
  status: ShipmentStatus | ''
  shipmentType: ShipmentType | ''
  transportMode: TransportMode | ''
  warehouseId: number | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  keyword: '',
  status: '',
  shipmentType: '',
  transportMode: '',
  warehouseId: '',
  startDate: '',
  endDate: '',
  page: 1,
  pageSize: 10
})

const dateRange = computed<[string, string] | null>({
  get: (): [string, string] | null => (filters.startDate && filters.endDate ? [filters.startDate, filters.endDate] : null),
  set: (v) => {
    filters.startDate = v?.[0] ?? ''
    filters.endDate = v?.[1] ?? ''
  }
})

// ---------- 新建 / 编辑弹窗 ----------
const formVisible = ref(false)
const formSaving = ref(false)
const editingId = ref<number | null>(null)
const selectedSalesOrder = ref<EligibleSalesOrder | null>(null)

interface EditableItem {
  salesOrderItemId?: number | null
  productId?: number | null
  sku: string
  productName: string
  productNameEn: string
  hsCode: string
  quantity: number
  unit: string
  unitPrice: number
  cartonNo: string
  packageCount: number
  unitWeightKg: number
  grossWeightKg: number
  netWeightKg: number
  volumeCbm: number
  originCountry: string
}

const form = reactive({
  salesOrderId: null as number | null,
  warehouseId: null as number | null,
  customerId: null as number | null,
  customerName: '',
  shipmentType: 'INTERNATIONAL' as ShipmentType,
  transportMode: 'SEA' as TransportMode,
  incoterm: 'FOB',
  originPort: '',
  destinationPort: '',
  destinationCountry: '',
  carrierName: '',
  trackingNo: '',
  containerNo: '',
  vesselFlightNo: '',
  consigneeName: '',
  consigneePhone: '',
  consigneeAddress: '',
  freightCost: 0,
  insuranceCost: 0,
  currency: 'USD',
  etd: '',
  eta: '',
  remark: '',
  autoShipSalesOrder: false,
  items: [] as EditableItem[]
})

const currentIncotermInfo = computed(() =>
  incoterms.value.find((i) => i.code === form.incoterm) ?? null
)

function createEmptyItem(idx: number): EditableItem {
  return {
    salesOrderItemId: null,
    productId: null,
    sku: '',
    productName: '',
    productNameEn: '',
    hsCode: '',
    quantity: 1,
    unit: '件',
    unitPrice: 0,
    cartonNo: `CTN-${String(idx).padStart(3, '0')}`,
    packageCount: 1,
    unitWeightKg: 0,
    grossWeightKg: 0,
    netWeightKg: 0,
    volumeCbm: 0,
    originCountry: 'CN'
  }
}

function resetForm() {
  editingId.value = null
  selectedSalesOrder.value = null
  Object.assign(form, {
    salesOrderId: null,
    warehouseId: warehouses.value[0]?.id ?? null,
    customerId: null,
    customerName: '',
    shipmentType: 'INTERNATIONAL',
    transportMode: 'SEA',
    incoterm: 'FOB',
    originPort: '',
    destinationPort: '',
    destinationCountry: '',
    carrierName: '',
    trackingNo: '',
    containerNo: '',
    vesselFlightNo: '',
    consigneeName: '',
    consigneePhone: '',
    consigneeAddress: '',
    freightCost: 0,
    insuranceCost: 0,
    currency: 'USD',
    etd: '',
    eta: '',
    remark: '',
    autoShipSalesOrder: false,
    items: [createEmptyItem(1)]
  })
}

async function openCreate() {
  resetForm()
  formVisible.value = true
  try {
    eligibleSales.value = await fetchEligibleSalesForLogistics()
  } catch {
    eligibleSales.value = []
  }
}

async function handleSelectSalesOrder(salesId: number | null) {
  if (!salesId) {
    selectedSalesOrder.value = null
    return
  }
  const found = eligibleSales.value.find((s) => s.id === salesId) ?? null
  selectedSalesOrder.value = found
  if (!found) return
  form.warehouseId = found.warehouseId
  form.customerId = found.customerId ?? null
  form.customerName = found.customerName
  form.consigneeName = form.consigneeName || found.customerName
  form.carrierName = form.carrierName || found.carrier || ''
  form.trackingNo = form.trackingNo || found.trackingNo || ''
  form.autoShipSalesOrder = false

  try {
    const detail = await fetchSalesDetail(salesId)
    form.items = (detail.items || []).map((it, idx) => ({
      salesOrderItemId: it.id,
      productId: it.productId,
      sku: it.sku ?? '',
      productName: it.productName,
      productNameEn: '',
      hsCode: '',
      quantity: toNumber(it.quantity),
      unit: it.unit || '件',
      unitPrice: toNumber(it.unitPrice),
      cartonNo: `CTN-${String(idx + 1).padStart(3, '0')}`,
      packageCount: 1,
      unitWeightKg: 0,
      grossWeightKg: 0,
      netWeightKg: 0,
      volumeCbm: 0,
      originCountry: 'CN'
    }))
  } catch {
    // 忽略销售明细拉取失败，允许手动维护
  }
}

async function openEdit(row: LogisticsShipment) {
  try {
    const detail = await fetchShipmentDetail(row.id)
    resetForm()
    editingId.value = detail.id
    Object.assign(form, {
      salesOrderId: detail.salesOrderId ?? null,
      warehouseId: detail.warehouseId,
      customerId: detail.customerId ?? null,
      customerName: detail.customerName ?? '',
      shipmentType: detail.shipmentType,
      transportMode: detail.transportMode,
      incoterm: detail.incoterm ?? '',
      originPort: detail.originPort ?? '',
      destinationPort: detail.destinationPort ?? '',
      destinationCountry: detail.destinationCountry ?? '',
      carrierName: detail.carrierName ?? '',
      trackingNo: detail.trackingNo ?? '',
      containerNo: detail.containerNo ?? '',
      vesselFlightNo: detail.vesselFlightNo ?? '',
      consigneeName: detail.consigneeName ?? '',
      consigneePhone: detail.consigneePhone ?? '',
      consigneeAddress: detail.consigneeAddress ?? '',
      freightCost: toNumber(detail.freightCost),
      insuranceCost: toNumber(detail.insuranceCost),
      currency: detail.currency || 'USD',
      etd: detail.etd ?? '',
      eta: detail.eta ?? '',
      remark: detail.remark ?? '',
      autoShipSalesOrder: false,
      items:
        detail.items?.length > 0
          ? detail.items.map((it, idx) => ({
              salesOrderItemId: it.salesOrderItemId ?? null,
              productId: it.productId ?? null,
              sku: it.sku ?? '',
              productName: it.productName,
              productNameEn: it.productNameEn ?? '',
              hsCode: it.hsCode ?? '',
              quantity: toNumber(it.quantity),
              unit: it.unit || '件',
              unitPrice: toNumber(it.unitPrice),
              cartonNo: it.cartonNo || `CTN-${String(idx + 1).padStart(3, '0')}`,
              packageCount: it.packageCount ?? 1,
              unitWeightKg: toNumber(it.unitWeightKg),
              grossWeightKg: toNumber(it.grossWeightKg),
              netWeightKg: toNumber(it.netWeightKg),
              volumeCbm: toNumber(it.volumeCbm),
              originCountry: it.originCountry || 'CN'
            }))
          : [createEmptyItem(1)]
    })
    formVisible.value = true
  } catch {
    // 全局拦截器已提示
  }
}

async function submitForm() {
  if (!form.warehouseId) {
    ElMessage.warning('请选择发货仓库')
    return
  }
  const validItems = form.items.filter((it) => it.productName.trim() !== '')
  if (validItems.length === 0) {
    ElMessage.warning('请至少填写一条发货/装箱商品明细')
    return
  }
  formSaving.value = true
  try {
    const payload = {
      salesOrderId: form.salesOrderId,
      warehouseId: form.warehouseId,
      customerId: form.customerId,
      customerName: form.customerName.trim() || null,
      shipmentType: form.shipmentType,
      transportMode: form.transportMode,
      incoterm: form.incoterm || null,
      originPort: form.originPort.trim() || null,
      destinationPort: form.destinationPort.trim() || null,
      destinationCountry: form.destinationCountry.trim() || null,
      carrierName: form.carrierName.trim() || null,
      trackingNo: form.trackingNo.trim() || null,
      containerNo: form.containerNo.trim() || null,
      vesselFlightNo: form.vesselFlightNo.trim() || null,
      consigneeName: form.consigneeName.trim() || null,
      consigneePhone: form.consigneePhone.trim() || null,
      consigneeAddress: form.consigneeAddress.trim() || null,
      freightCost: form.freightCost,
      insuranceCost: form.insuranceCost,
      currency: form.currency || 'USD',
      etd: form.etd || null,
      eta: form.eta || null,
      remark: form.remark.trim() || null,
      autoShipSalesOrder: form.autoShipSalesOrder,
      items: validItems.map((it) => ({
        ...it,
        currency: form.currency || 'USD'
      }))
    }
    if (editingId.value) {
      await updateShipment(editingId.value, payload)
      ElMessage.success('发货单更新成功')
    } else {
      await createShipment(payload)
      ElMessage.success('发货单创建成功')
    }
    formVisible.value = false
    await loadList()
  } finally {
    formSaving.value = false
  }
}

// ---------- 状态流转弹窗 ----------
const statusVisible = ref(false)
const statusSaving = ref(false)
const statusTargetRow = ref<LogisticsShipment | null>(null)
const statusForm = reactive({
  status: '' as ShipmentStatus | '',
  location: '',
  remark: ''
})

const availableNextStatuses = computed(() =>
  statusTargetRow.value ? NEXT_STATUS_MAP[statusTargetRow.value.status] ?? [] : []
)

function openStatusDialog(row: LogisticsShipment) {
  statusTargetRow.value = row
  const next = NEXT_STATUS_MAP[row.status] ?? []
  statusForm.status = next[0] ?? ''
  statusForm.location = row.originPort ?? ''
  statusForm.remark = ''
  statusVisible.value = true
}

async function submitStatus() {
  if (!statusTargetRow.value || !statusForm.status) return
  statusSaving.value = true
  try {
    await transitionShipmentStatus(statusTargetRow.value.id, {
      status: statusForm.status,
      location: statusForm.location.trim() || undefined,
      remark: statusForm.remark.trim() || undefined
    })
    ElMessage.success('运单状态已更新')
    statusVisible.value = false
    await loadList()
  } finally {
    statusSaving.value = false
  }
}

// ---------- 物流轨迹时间轴抽屉 ----------
const trackingVisible = ref(false)
const trackingDetail = ref<LogisticsShipmentDetail | null>(null)
const trackingSaving = ref(false)
const trackingForm = reactive({
  location: '',
  statusCode: 'IN_TRANSIT',
  description: '',
  syncShipmentStatus: false
})

async function openTracking(row: LogisticsShipment) {
  trackingVisible.value = true
  trackingDetail.value = await fetchShipmentDetail(row.id)
  trackingForm.location = row.destinationPort || row.originPort || ''
  trackingForm.statusCode = row.status === 'DRAFT' ? 'PICKED_UP' : 'IN_TRANSIT'
  trackingForm.description = ''
  trackingForm.syncShipmentStatus = false
}

async function submitTracking() {
  if (!trackingDetail.value) return
  if (!trackingForm.description.trim()) {
    ElMessage.warning('请填写轨迹描述')
    return
  }
  trackingSaving.value = true
  try {
    await addShipmentTracking(trackingDetail.value.id, {
      location: trackingForm.location.trim() || undefined,
      statusCode: trackingForm.statusCode,
      description: trackingForm.description.trim(),
      syncShipmentStatus: trackingForm.syncShipmentStatus
    })
    ElMessage.success('物流轨迹节点已添加')
    trackingForm.description = ''
    trackingDetail.value = await fetchShipmentDetail(trackingDetail.value.id)
    await loadList()
  } finally {
    trackingSaving.value = false
  }
}

async function removeTracking(eventId: number) {
  if (!trackingDetail.value) return
  await ElMessageBox.confirm('确定删除该条手动轨迹记录吗？', '删除确认', { type: 'warning' })
  await deleteShipmentTracking(eventId)
  ElMessage.success('已删除轨迹节点')
  trackingDetail.value = await fetchShipmentDetail(trackingDetail.value.id)
}

// ---------- 一键生成报关单 ----------
async function handleCreateCustoms(row: LogisticsShipment) {
  await ElMessageBox.confirm(
    `确认根据发货单「${row.shipmentNo}」一键生成草稿报关单吗？将自动带出商品明细与 HS 编码。`,
    '一键报关',
    { type: 'info' }
  )
  const decl = await createCustomsFromShipment({
    shipmentId: row.id,
    declarationType: 'EXPORT',
    tradeMode: '一般贸易'
  })
  ElMessage.success(`报关单 ${decl.declarationNo} 已生成，请前往「报关与清关」完善申报要素与附件`)
  await loadList()
}

// ---------- 删除 ----------
async function handleDelete(row: LogisticsShipment) {
  await ElMessageBox.confirm(`确定删除发货单「${row.shipmentNo}」吗？`, '删除确认', { type: 'warning' })
  await deleteShipment(row.id)
  ElMessage.success('发货单已删除')
  await loadList()
}

// ---------- A4 装箱单 & 商业发票打印 ----------
const printVisible = ref(false)
const printLoading = ref(false)
const printDocType = ref<'PACKING_LIST' | 'COMMERCIAL_INVOICE'>('PACKING_LIST')
const printShipmentId = ref<number | null>(null)
const printData = ref<ShipmentPrintDocument | null>(null)
const printSheetRef = ref<HTMLElement | null>(null)

async function openPrintDialog(row: LogisticsShipment, docType: 'PACKING_LIST' | 'COMMERCIAL_INVOICE') {
  printShipmentId.value = row.id
  printDocType.value = docType
  printVisible.value = true
  await loadPrintData()
}

async function loadPrintData() {
  if (!printShipmentId.value) return
  printLoading.value = true
  try {
    printData.value = await fetchShipmentPrintDocument(printShipmentId.value, printDocType.value)
  } finally {
    printLoading.value = false
  }
}

function buildSafePrintHtml(doc: ShipmentPrintDocument): string {
  const isInvoice = doc.docType === 'COMMERCIAL_INVOICE'
  const titleZh = isInvoice ? '商业发票' : '装箱单'
  const titleEn = isInvoice ? 'COMMERCIAL INVOICE' : 'PACKING LIST'
  const s = doc.shipment
  const ccy = escapeHtml(s.currency || 'USD')

  const rowsHtml = (doc.items || [])
    .map((it, idx) => {
      if (isInvoice) {
        return `<tr>
          <td class="center">${idx + 1}</td>
          <td>${escapeHtml(it.hsCode || '-')}</td>
          <td><div>${escapeHtml(it.productName)}</div><div style="color:#64748b;font-size:11px;">${escapeHtml(it.productNameEn || it.sku || '')}</div></td>
          <td class="center">${escapeHtml(it.originCountry || 'CN')}</td>
          <td class="num">${escapeHtml(formatQty(it.quantity))} ${escapeHtml(it.unit || '')}</td>
          <td class="num">${ccy} ${escapeHtml(formatMoney(it.unitPrice))}</td>
          <td class="num">${ccy} ${escapeHtml(formatMoney(it.totalAmount))}</td>
        </tr>`
      }
      return `<tr>
        <td class="center">${idx + 1}</td>
        <td>${escapeHtml(it.cartonNo || '-')}</td>
        <td><div>${escapeHtml(it.productName)}</div><div style="color:#64748b;font-size:11px;">${escapeHtml(it.productNameEn || it.sku || '')}</div></td>
        <td>${escapeHtml(it.hsCode || '-')}</td>
        <td class="num">${escapeHtml(formatQty(it.quantity))} ${escapeHtml(it.unit || '')}</td>
        <td class="center">${escapeHtml(it.packageCount ?? 0)}</td>
        <td class="num">${escapeHtml(toNumber(it.netWeightKg).toFixed(3))}</td>
        <td class="num">${escapeHtml(toNumber(it.grossWeightKg).toFixed(3))}</td>
        <td class="num">${escapeHtml(toNumber(it.volumeCbm).toFixed(4))}</td>
      </tr>`
    })
    .join('')

  const tableHead = isInvoice
    ? `<tr>
        <th class="center" style="width:40px;">#</th>
        <th>HS Code</th>
        <th>Description of Goods / 商品描述</th>
        <th class="center">Origin</th>
        <th class="num">Qty / 数量</th>
        <th class="num">Unit Price / 单价</th>
        <th class="num">Amount / 金额</th>
      </tr>`
    : `<tr>
        <th class="center" style="width:36px;">#</th>
        <th>Carton No. / 箱号</th>
        <th>Description / 商品名称</th>
        <th>HS Code</th>
        <th class="num">Qty / 数量</th>
        <th class="center">Pkgs / 件数</th>
        <th class="num">N.W.(kg)</th>
        <th class="num">G.W.(kg)</th>
        <th class="num">Vol(CBM)</th>
      </tr>`

  const totalRow = isInvoice
    ? `<tr class="print-total-row">
        <td colspan="4">TOTAL / 合计</td>
        <td class="num">${escapeHtml(formatQty(doc.totals.totalQuantity))}</td>
        <td class="num">Goods</td>
        <td class="num">${ccy} ${escapeHtml(formatMoney(doc.totals.goodsAmount))}</td>
      </tr>
      <tr>
        <td colspan="6" class="num">Freight / 运费 (${ccy})</td>
        <td class="num">${ccy} ${escapeHtml(formatMoney(doc.totals.freightCost))}</td>
      </tr>
      <tr>
        <td colspan="6" class="num">Insurance / 保费 (${ccy})</td>
        <td class="num">${ccy} ${escapeHtml(formatMoney(doc.totals.insuranceCost))}</td>
      </tr>
      <tr class="print-total-row">
        <td colspan="6" class="num">GRAND TOTAL / 发票总计 (${escapeHtml(s.incoterm || '-')})</td>
        <td class="num">${ccy} ${escapeHtml(formatMoney(doc.totals.grandTotal))}</td>
      </tr>`
    : `<tr class="print-total-row">
        <td colspan="4">TOTAL / 装箱合计</td>
        <td class="num">${escapeHtml(formatQty(doc.totals.totalQuantity))}</td>
        <td class="center">${escapeHtml(doc.totals.totalPackages)}</td>
        <td class="num">${escapeHtml(toNumber(doc.totals.totalNetWeightKg).toFixed(3))}</td>
        <td class="num">${escapeHtml(toNumber(doc.totals.totalGrossWeightKg).toFixed(3))}</td>
        <td class="num">${escapeHtml(toNumber(doc.totals.totalVolumeCbm).toFixed(4))}</td>
      </tr>`

  return `
    <div class="print-sheet">
      <div class="print-header">
        <div class="print-company">${escapeHtml(doc.seller.companyName)} · ${escapeHtml(doc.seller.companyNameEn)}</div>
        <h1 class="print-doc-title">${titleEn} / ${titleZh}</h1>
        <div style="font-size:11.5px;color:#64748b;margin-top:4px;">${escapeHtml(doc.seller.address)} | Tel: ${escapeHtml(doc.seller.phone)}</div>
      </div>

      <div class="print-meta">
        <div class="print-meta-item"><span class="print-meta-label">单据编号 / Doc No.:</span><span class="print-meta-val">${escapeHtml(doc.docNo)}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">签发日期 / Date:</span><span class="print-meta-val">${escapeHtml(doc.issueDate)}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">发货单号 / Shipment No.:</span><span class="print-meta-val">${escapeHtml(s.shipmentNo)}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">关联销售单 / Sales Order:</span><span class="print-meta-val">${escapeHtml(s.salesOrderNo || '-')}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">贸易术语 / Incoterm:</span><span class="print-meta-val">${escapeHtml(s.incoterm || '-')}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">承运商与单号 / Carrier &amp; B/L:</span><span class="print-meta-val">${escapeHtml(s.carrierName || '-')} / ${escapeHtml(s.trackingNo || '-')}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">起运港 / Port of Loading:</span><span class="print-meta-val">${escapeHtml(s.originPort || '-')}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">目的港 / Port of Discharge:</span><span class="print-meta-val">${escapeHtml(s.destinationPort || '-')} (${escapeHtml(s.destinationCountry || '-')})</span></div>
        <div class="print-meta-item"><span class="print-meta-label">收货人 / Consignee:</span><span class="print-meta-val">${escapeHtml(s.consigneeName || s.customerName || '-')} ${escapeHtml(s.consigneePhone || '')}</span></div>
        <div class="print-meta-item"><span class="print-meta-label">船名航次 / Vessel &amp; Container:</span><span class="print-meta-val">${escapeHtml(s.vesselFlightNo || '-')} / ${escapeHtml(s.containerNo || '-')}</span></div>
      </div>

      <div class="print-remark"><strong>收货地址 / Consignee Address：</strong>${escapeHtml(s.consigneeAddress || '-')}</div>

      <table class="print-table">
        <thead>${tableHead}</thead>
        <tbody>${rowsHtml}${totalRow}</tbody>
      </table>

      <div class="print-remark"><strong>备注 / Remarks：</strong>${escapeHtml(s.remark || 'We hereby certify that the goods are of Chinese origin and all details above are true and correct.')}</div>

      <div class="print-signs">
        <div class="print-sign-item">制单人 / Prepared By</div>
        <div class="print-sign-item">复核人 / Checked By</div>
        <div class="print-sign-item">仓库交接 / Warehouse</div>
        <div class="print-sign-item">卖方签章 / Authorized Stamp</div>
      </div>
      <div class="print-footer-note">
        <span>Smart ERP Logistics &amp; Customs</span>
        <span>Printed on ${escapeHtml(doc.issueDate)}</span>
      </div>
    </div>
  `
}

const safePrintHtml = computed(() => (printData.value ? buildSafePrintHtml(printData.value) : ''))

function triggerPrint() {
  const title =
    printDocType.value === 'COMMERCIAL_INVOICE'
      ? `商业发票-${printData.value?.docNo ?? ''}`
      : `装箱单-${printData.value?.docNo ?? ''}`
  printElement(printSheetRef.value, title)
}

// ---------- 数据加载 ----------
async function loadList() {
  loading.value = true
  try {
    const res = await fetchShipments(filters)
    list.value = res.list
    total.value = res.total
    summary.value = res.summary ?? {}
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  filters.page = 1
  loadList()
}

function handleReset() {
  Object.assign(filters, {
    keyword: '',
    status: '',
    shipmentType: '',
    transportMode: '',
    warehouseId: '',
    startDate: '',
    endDate: '',
    page: 1
  })
  loadList()
}

onMounted(async () => {
  const [whs, terms] = await Promise.all([
    fetchWarehouseOptions().catch(() => [] as WarehouseOption[]),
    fetchIncoterms().catch(() => [] as IncotermOption[])
  ])
  warehouses.value = whs
  incoterms.value = terms
  await loadList()
})
</script>

<template>
  <div class="p-4 sm:p-6 space-y-4">
    <!-- 顶部标题与操作 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h1 class="text-xl font-bold text-slate-800 dark:text-slate-100 flex items-center gap-2">
          <Truck class="w-5 h-5 text-blue-600" />
          发货与运单管理
        </h1>
        <p class="text-xs text-slate-500 mt-0.5">
          管理国际/国内物流发货单、贸易术语（Incoterms 2020）、装箱明细、物流轨迹与 A4 装箱单/商业发票打印
        </p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="loadList">
          <RefreshCw class="w-4 h-4 mr-1" />
          刷新
        </el-button>
        <el-button v-if="canEdit" type="primary" @click="openCreate">
          <Plus class="w-4 h-4 mr-1" />
          新建发货单
        </el-button>
      </div>
    </div>

    <!-- 汇总 KPI -->
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-3">
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">发货单总数</div>
        <div class="text-2xl font-bold text-slate-800 dark:text-slate-100 mt-1">{{ summary.totalCount ?? total }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">在途运输中</div>
        <div class="text-2xl font-bold text-amber-600 mt-1">{{ summary.inTransitCount ?? 0 }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">海关查验/扣留</div>
        <div class="text-2xl font-bold text-rose-600 mt-1">{{ summary.customsHoldCount ?? 0 }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">已签收完成</div>
        <div class="text-2xl font-bold text-emerald-600 mt-1">{{ summary.deliveredCount ?? 0 }}</div>
      </div>
    </div>

    <!-- 筛选栏 -->
    <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
      <div class="flex flex-wrap items-center gap-2.5">
        <el-input
          v-model="filters.keyword"
          placeholder="发货单号 / 销售单号 / 运单号 / 客户 / 承运商"
          clearable
          class="w-full sm:w-64"
          @keyup.enter="handleSearch"
        >
          <template #prefix><Search class="w-4 h-4 text-slate-400" /></template>
        </el-input>
        <el-select v-model="filters.warehouseId" placeholder="发货仓库" clearable class="w-36">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
        <el-select v-model="filters.shipmentType" placeholder="国内/国际" clearable class="w-28">
          <el-option label="国际物流" value="INTERNATIONAL" />
          <el-option label="国内物流" value="DOMESTIC" />
        </el-select>
        <el-select v-model="filters.transportMode" placeholder="运输方式" clearable class="w-32">
          <el-option v-for="(label, key) in MODE_LABELS" :key="key" :label="label" :value="key" />
        </el-select>
        <el-select v-model="filters.status" placeholder="运单状态" clearable class="w-36">
          <el-option v-for="(meta, key) in STATUS_META" :key="key" :label="meta.label" :value="key" />
        </el-select>
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          class="!w-56"
        />
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>
    </div>

    <!-- 列表表格 -->
    <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
      <el-table v-loading="loading" :data="list" stripe class="w-full">
        <el-table-column label="发货单号 / 销售单" min-width="190">
          <template #default="{ row }">
            <div class="font-semibold text-slate-800 dark:text-slate-100">{{ row.shipmentNo }}</div>
            <div v-if="row.salesOrderNo" class="text-xs text-slate-500 flex items-center gap-1 mt-0.5">
              <span>SO: {{ row.salesOrderNo }}</span>
              <el-tag
                size="small"
                :type="INVENTORY_SYNC_META[row.inventoryDeductionSource as InventoryDeductionSource]?.tag ?? 'info'"
              >
                {{ INVENTORY_SYNC_META[row.inventoryDeductionSource as InventoryDeductionSource]?.label ?? row.inventoryDeductionSource }}
              </el-tag>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="客户 / 仓库" min-width="150">
          <template #default="{ row }">
            <div class="text-sm text-slate-800 dark:text-slate-100 truncate">{{ row.customerName || '-' }}</div>
            <div class="text-xs text-slate-500">{{ row.warehouseName || '-' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="方式 / 术语 / 航线" min-width="190">
          <template #default="{ row }">
            <div class="flex items-center gap-1.5">
              <el-tag size="small" effect="plain">{{ row.shipmentType === 'INTERNATIONAL' ? '国际' : '国内' }}</el-tag>
              <span class="text-xs font-medium">{{ MODE_LABELS[row.transportMode as TransportMode] ?? row.transportMode }}</span>
              <el-tag v-if="row.incoterm" size="small" type="warning">{{ row.incoterm }}</el-tag>
            </div>
            <div class="text-xs text-slate-500 mt-1 truncate">
              {{ row.originPort || '-' }} → {{ row.destinationPort || '-' }}
            </div>
          </template>
        </el-table-column>

        <el-table-column label="承运商 / 运单号" min-width="160">
          <template #default="{ row }">
            <div class="text-sm">{{ row.carrierName || '-' }}</div>
            <div class="text-xs text-slate-500 font-mono">{{ row.trackingNo || '-' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="装箱汇总" min-width="135">
          <template #default="{ row }">
            <div class="text-xs">{{ row.totalPackages }} 箱 / {{ toNumber(row.grossWeightKg).toFixed(2) }} kg</div>
            <div class="text-xs text-slate-500">{{ toNumber(row.volumeCbm).toFixed(3) }} CBM</div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="STATUS_META[row.status as ShipmentStatus]?.tag ?? 'info'">
              {{ STATUS_META[row.status as ShipmentStatus]?.label ?? row.status }}
            </el-tag>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="290" fixed="right">
          <template #default="{ row }">
            <div class="flex flex-wrap items-center gap-1">
              <el-button link type="primary" size="small" @click="openTracking(row)">
                <MapPin class="w-3.5 h-3.5 mr-0.5" />轨迹
              </el-button>
              <el-button link type="primary" size="small" @click="openPrintDialog(row, 'PACKING_LIST')">
                <Printer class="w-3.5 h-3.5 mr-0.5" />装箱单
              </el-button>
              <el-button link type="primary" size="small" @click="openPrintDialog(row, 'COMMERCIAL_INVOICE')">
                <FileText class="w-3.5 h-3.5 mr-0.5" />发票
              </el-button>
              <el-button
                v-if="canEdit && row.status !== 'DELIVERED' && row.status !== 'CANCELLED'"
                link
                type="primary"
                size="small"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="canEdit && (NEXT_STATUS_MAP[row.status as ShipmentStatus]?.length ?? 0) > 0"
                link
                type="warning"
                size="small"
                @click="openStatusDialog(row)"
              >
                流转
              </el-button>
              <el-button
                v-if="canCreateCustoms && row.status !== 'CANCELLED'"
                link
                type="success"
                size="small"
                @click="handleCreateCustoms(row)"
              >
                一键报关
              </el-button>
              <el-button
                v-if="canDelete && (row.status === 'DRAFT' || row.status === 'CANCELLED')"
                link
                type="danger"
                size="small"
                @click="handleDelete(row)"
              >
                <Trash2 class="w-3.5 h-3.5" />
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          v-model:current-page="filters.page"
          v-model:page-size="filters.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="loadList"
          @size-change="handleSearch"
        />
      </div>
    </div>

    <!-- 新建/编辑发货单弹窗 -->
    <el-dialog
      v-model="formVisible"
      :title="editingId ? '编辑物流发货单' : '新建物流发货单'"
      width="920px"
      top="4vh"
      destroy-on-close
    >
      <div class="space-y-4 max-h-[72vh] overflow-y-auto pr-1">
        <!-- 从销售单导入（仅新建时展示） -->
        <div v-if="!editingId" class="p-3 rounded-lg bg-blue-50/70 dark:bg-blue-950/30 border border-blue-200/80 dark:border-blue-900">
          <div class="text-xs font-semibold text-blue-700 dark:text-blue-300 flex items-center gap-1.5 mb-2">
            <ShieldCheck class="w-4 h-4" />
            安全衔接销售单（防重复扣库存 / 防重复生成应收账单）
          </div>
          <div class="flex flex-wrap items-center gap-3">
            <el-select
              v-model="form.salesOrderId"
              placeholder="可选：从已付款(PAID)或已发货(SHIPPED)销售单导入"
              clearable
              filterable
              class="w-full sm:w-96"
              @change="handleSelectSalesOrder"
            >
              <el-option
                v-for="so in eligibleSales"
                :key="so.id"
                :label="`${so.orderNo} | ${so.customerName} | ${so.status === 'SHIPPED' ? '已发货' : '已付款待发'}${so.canCreateShipment ? '' : ' (已建运单)'}`"
                :value="so.id"
                :disabled="!so.canCreateShipment"
              />
            </el-select>
            <el-checkbox
              v-if="selectedSalesOrder && selectedSalesOrder.status === 'PAID'"
              v-model="form.autoShipSalesOrder"
            >
              创建时同步触发销售单发货（唯一一次实扣锁定库存）
            </el-checkbox>
          </div>
          <div v-if="selectedSalesOrder" class="text-xs text-slate-600 dark:text-slate-300 mt-2">
            {{ selectedSalesOrder.syncHint }}
          </div>
        </div>

        <el-form label-position="top" size="default">
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <el-form-item label="发货仓库 *">
              <el-select v-model="form.warehouseId" :disabled="!!form.salesOrderId" class="w-full">
                <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
              </el-select>
            </el-form-item>
            <el-form-item label="国内 / 国际类型">
              <el-select v-model="form.shipmentType" class="w-full">
                <el-option label="国际物流" value="INTERNATIONAL" />
                <el-option label="国内物流" value="DOMESTIC" />
              </el-select>
            </el-form-item>
            <el-form-item label="运输方式">
              <el-select v-model="form.transportMode" class="w-full">
                <el-option v-for="(label, key) in MODE_LABELS" :key="key" :label="label" :value="key" />
              </el-select>
            </el-form-item>

            <el-form-item label="国际贸易术语 (Incoterms 2020)">
              <el-select v-model="form.incoterm" clearable placeholder="选择贸易术语" class="w-full">
                <el-option
                  v-for="t in incoterms"
                  :key="t.code"
                  :label="`${t.code} - ${t.zhName}`"
                  :value="t.code"
                />
              </el-select>
              <div v-if="currentIncotermInfo" class="text-[11px] text-slate-500 mt-1 leading-tight">
                {{ currentIncotermInfo.costResponsibility }}
              </div>
            </el-form-item>
            <el-form-item label="客户名称">
              <el-input v-model="form.customerName" placeholder="客户名称" />
            </el-form-item>
            <el-form-item label="币种">
              <el-select v-model="form.currency" class="w-full">
                <el-option label="USD" value="USD" />
                <el-option label="CNY" value="CNY" />
                <el-option label="EUR" value="EUR" />
                <el-option label="GBP" value="GBP" />
              </el-select>
            </el-form-item>

            <el-form-item label="起运港 / 始发地">
              <el-input v-model="form.originPort" placeholder="如：深圳盐田港 / SZX" />
            </el-form-item>
            <el-form-item label="目的港 / 目的地">
              <el-input v-model="form.destinationPort" placeholder="如：洛杉矶港 / LAX" />
            </el-form-item>
            <el-form-item label="目的国 / 地区">
              <el-input v-model="form.destinationCountry" placeholder="如：United States" />
            </el-form-item>

            <el-form-item label="承运商">
              <el-input v-model="form.carrierName" placeholder="如：DHL / Maersk / 顺丰国际" />
            </el-form-item>
            <el-form-item label="运单号 / 提单号 (B/L)">
              <el-input v-model="form.trackingNo" placeholder="承运单号或提单号" />
            </el-form-item>
            <el-form-item label="集装箱号 / 船名航次">
              <div class="flex gap-1.5 w-full">
                <el-input v-model="form.containerNo" placeholder="集装箱号" />
                <el-input v-model="form.vesselFlightNo" placeholder="船名/航班" />
              </div>
            </el-form-item>

            <el-form-item label="收货人姓名">
              <el-input v-model="form.consigneeName" placeholder="收货人" />
            </el-form-item>
            <el-form-item label="收货人电话">
              <el-input v-model="form.consigneePhone" placeholder="联系电话" />
            </el-form-item>
            <el-form-item label="运费 / 保费">
              <div class="flex gap-1.5 w-full">
                <el-input-number v-model="form.freightCost" :min="0" :precision="2" controls-position="right" placeholder="运费" class="w-1/2" />
                <el-input-number v-model="form.insuranceCost" :min="0" :precision="2" controls-position="right" placeholder="保费" class="w-1/2" />
              </div>
            </el-form-item>
          </div>

          <el-form-item label="收货人详细地址">
            <el-input v-model="form.consigneeAddress" placeholder="收货地址（将用于 A4 装箱单与商业发票打印）" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="物流/唛头/特别说明" />
          </el-form-item>
        </el-form>

        <!-- 装箱与商品明细 -->
        <div class="border border-slate-200 dark:border-slate-800 rounded-lg p-3">
          <div class="flex items-center justify-between mb-2">
            <div class="text-sm font-semibold flex items-center gap-1.5">
              <Package class="w-4 h-4 text-blue-600" />
              发货与装箱明细（用于装箱单/商业发票与一键报关）
            </div>
            <el-button size="small" type="primary" plain @click="form.items.push(createEmptyItem(form.items.length + 1))">
              + 添加商品行
            </el-button>
          </div>
          <div class="overflow-x-auto">
            <table class="w-full text-xs border-collapse min-w-[820px]">
              <thead>
                <tr class="bg-slate-50 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                  <th class="p-1.5 text-left border">SKU / 品名(中/英)</th>
                  <th class="p-1.5 text-left border w-28">HS 编码</th>
                  <th class="p-1.5 text-left border w-24">箱号</th>
                  <th class="p-1.5 text-right border w-20">数量</th>
                  <th class="p-1.5 text-right border w-24">申报单价</th>
                  <th class="p-1.5 text-right border w-16">箱数</th>
                  <th class="p-1.5 text-right border w-20">毛重kg</th>
                  <th class="p-1.5 text-right border w-20">净重kg</th>
                  <th class="p-1.5 text-right border w-20">体积CBM</th>
                  <th class="p-1.5 text-center border w-12">删</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(it, idx) in form.items" :key="idx">
                  <td class="p-1 border space-y-1">
                    <el-input v-model="it.productName" size="small" placeholder="商品中文名 *" />
                    <div class="flex gap-1">
                      <el-input v-model="it.sku" size="small" placeholder="SKU" />
                      <el-input v-model="it.productNameEn" size="small" placeholder="英文名(发票)" />
                    </div>
                  </td>
                  <td class="p-1 border">
                    <el-input v-model="it.hsCode" size="small" placeholder="如 9503008900" />
                  </td>
                  <td class="p-1 border">
                    <el-input v-model="it.cartonNo" size="small" placeholder="CTN-001" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.quantity" size="small" :min="0.001" :precision="3" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.unitPrice" size="small" :min="0" :precision="2" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.packageCount" size="small" :min="0" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.grossWeightKg" size="small" :min="0" :precision="3" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.netWeightKg" size="small" :min="0" :precision="3" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.volumeCbm" size="small" :min="0" :precision="4" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border text-center">
                    <el-button link type="danger" size="small" :disabled="form.items.length <= 1" @click="form.items.splice(idx, 1)">
                      <Trash2 class="w-3.5 h-3.5" />
                    </el-button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="submitForm">保存发货单</el-button>
      </template>
    </el-dialog>

    <!-- 运单状态流转弹窗 -->
    <el-dialog v-model="statusVisible" title="运单状态流转" width="460px">
      <el-form label-position="top">
        <el-form-item label="目标状态">
          <el-select v-model="statusForm.status" class="w-full">
            <el-option
              v-for="st in availableNextStatuses"
              :key="st"
              :label="STATUS_META[st]?.label ?? st"
              :value="st"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="当前地点（可选，自动写入轨迹）">
          <el-input v-model="statusForm.location" placeholder="如：深圳盐田港 / 洛杉矶海关" />
        </el-form-item>
        <el-form-item label="流转备注">
          <el-input v-model="statusForm.remark" type="textarea" :rows="2" placeholder="可选备注" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="statusVisible = false">取消</el-button>
        <el-button type="primary" :loading="statusSaving" @click="submitStatus">确认流转</el-button>
      </template>
    </el-dialog>

    <!-- 物流轨迹时间轴抽屉 -->
    <el-drawer v-model="trackingVisible" title="物流轨迹跟踪" size="500px">
      <div v-if="trackingDetail" class="space-y-4">
        <div class="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/60 text-xs space-y-1">
          <div class="flex justify-between">
            <span class="font-semibold text-sm">{{ trackingDetail.shipmentNo }}</span>
            <el-tag size="small" :type="STATUS_META[trackingDetail.status]?.tag ?? 'info'">
              {{ STATUS_META[trackingDetail.status]?.label ?? trackingDetail.status }}
            </el-tag>
          </div>
          <div>承运商：{{ trackingDetail.carrierName || '-' }} ｜ 运单号：{{ trackingDetail.trackingNo || '-' }}</div>
          <div>航线：{{ trackingDetail.originPort || '-' }} → {{ trackingDetail.destinationPort || '-' }}</div>
          <div v-if="trackingDetail.inventorySyncNotice" class="text-blue-600 dark:text-blue-400">
            {{ trackingDetail.inventorySyncNotice }}
          </div>
        </div>

        <!-- 新增轨迹节点 -->
        <div v-if="canEdit" class="p-3 rounded-lg border border-slate-200 dark:border-slate-700 space-y-2">
          <div class="text-xs font-semibold text-slate-700 dark:text-slate-200">新增轨迹节点</div>
          <div class="grid grid-cols-2 gap-2">
            <el-input v-model="trackingForm.location" size="small" placeholder="节点地点" />
            <el-select v-model="trackingForm.statusCode" size="small">
              <el-option v-for="(meta, key) in STATUS_META" :key="key" :label="meta.label" :value="key" />
            </el-select>
          </div>
          <el-input v-model="trackingForm.description" size="small" type="textarea" :rows="2" placeholder="轨迹描述（如：货物已装船开航）" />
          <div class="flex items-center justify-between">
            <el-checkbox v-model="trackingForm.syncShipmentStatus" size="small">同步更新运单状态</el-checkbox>
            <el-button size="small" type="primary" :loading="trackingSaving" @click="submitTracking">添加节点</el-button>
          </div>
        </div>

        <!-- 时间轴 -->
        <el-timeline>
          <el-timeline-item
            v-for="ev in trackingDetail.trackingEvents"
            :key="ev.id"
            :timestamp="ev.eventTime"
            placement="top"
            :type="ev.source === 'SYSTEM' ? 'primary' : 'success'"
          >
            <div class="flex items-start justify-between gap-2">
              <div class="text-xs space-y-0.5">
                <div class="font-semibold text-slate-800 dark:text-slate-100">
                  {{ ev.location || '未标注地点' }}
                  <el-tag size="small" effect="plain" class="ml-1">{{ ev.statusCode }}</el-tag>
                </div>
                <div class="text-slate-600 dark:text-slate-300">{{ ev.description }}</div>
                <div class="text-[11px] text-slate-400">操作人：{{ ev.operator || '-' }} · {{ ev.source }}</div>
              </div>
              <el-button
                v-if="canEdit && ev.source !== 'SYSTEM'"
                link
                type="danger"
                size="small"
                @click="removeTracking(ev.id)"
              >
                <Trash2 class="w-3.5 h-3.5" />
              </el-button>
            </div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-drawer>

    <!-- A4 装箱单 & 商业发票打印预览弹窗 -->
    <el-dialog v-model="printVisible" title="单据 A4 打印预览" width="880px" top="3vh">
      <div class="flex items-center justify-between mb-3">
        <el-radio-group v-model="printDocType" size="small" @change="loadPrintData">
          <el-radio-button value="PACKING_LIST">装箱单 Packing List</el-radio-button>
          <el-radio-button value="COMMERCIAL_INVOICE">商业发票 Commercial Invoice</el-radio-button>
        </el-radio-group>
        <el-button type="primary" :disabled="!printData" @click="triggerPrint">
          <Printer class="w-4 h-4 mr-1" />
          打印 A4 单据
        </el-button>
      </div>
      <div
        v-loading="printLoading"
        class="border border-slate-200 rounded-lg p-6 bg-white text-slate-900 max-h-[70vh] overflow-y-auto"
      >
        <div ref="printSheetRef" v-html="safePrintHtml" />
      </div>
    </el-dialog>
  </div>
</template>
