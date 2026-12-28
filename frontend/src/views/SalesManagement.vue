<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowRight, CreditCard, Download, Eye, Plus, Printer, Trash2, Truck, XCircle } from 'lucide-vue-next'
import {
  cancelSales,
  createSales,
  exportSalesExcel,
  fetchCustomerOptions,
  fetchSales,
  fetchSalesDetail,
  paySales,
  shipSales,
  type CustomerOption,
  type SalesOrder,
  type SalesOrderDetail,
  type SalesStatus
} from '@/api/sales'
import { fetchWarehouseOptions } from '@/api/lookup'
import ProductSelect from '@/components/ai/ProductSelect.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import { useSiteStore } from '@/stores/site'
import type { Product, WarehouseOption } from '@/types/api'
import { formatMoney, formatQty, toNumber } from '@/utils/format'
import { printElement } from '@/utils/print'

interface SalesItemFormRow {
  uid: number
  productId: number | null
  fallbackLabel: string
  unit: string
  quantity: number
  unitPrice: number
}

const STATUS_META: Record<SalesStatus, { label: string; tag: 'warning' | 'primary' | 'success' | 'info' }> = {
  UNPAID: { label: '待付款', tag: 'warning' },
  PAID: { label: '待发货', tag: 'primary' },
  SHIPPED: { label: '已发货', tag: 'success' },
  CANCELLED: { label: '已取消', tag: 'info' }
}

const CARRIER_PRESETS = ['顺丰速运', '京东物流', '中通快递', '圆通速递', '德邦快递', '自提 / 专车']

const siteStore = useSiteStore()
const warehouses = ref<WarehouseOption[]>([])
const customerOptions = ref<CustomerOption[]>([])
const list = ref<SalesOrder[]>([])
const total = ref(0)
const loading = ref(false)
const exporting = ref(false)
const actionLoadingId = ref<number | null>(null)

const filters = reactive<{
  keyword: string
  sku: string
  warehouseId: number | ''
  status: SalesStatus | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  keyword: '',
  sku: '',
  warehouseId: '',
  status: '',
  startDate: '',
  endDate: '',
  page: 1,
  pageSize: 10
})

const dateRange = computed<[string, string] | null>({
  get: (): [string, string] | null =>
    filters.startDate && filters.endDate ? [filters.startDate, filters.endDate] : null,
  set: (val: [string, string] | null) => {
    filters.startDate = val?.[0] ?? ''
    filters.endDate = val?.[1] ?? ''
  }
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.sku.trim()) chips.push({ key: 'sku', label: `SKU：${filters.sku.trim()}` })
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  if (filters.status) chips.push({ key: 'status', label: `状态：${STATUS_META[filters.status].label}` })
  if (filters.startDate || filters.endDate) {
    chips.push({ key: 'date', label: `日期：${filters.startDate || '...'} ~ ${filters.endDate || '...'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'sku') filters.sku = ''
  else if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'status') filters.status = ''
  else if (key === 'date') {
    filters.startDate = ''
    filters.endDate = ''
  }
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.keyword = ''
  filters.sku = ''
  filters.warehouseId = ''
  filters.status = ''
  filters.startDate = ''
  filters.endDate = ''
  filters.page = 1
  loadList()
}

function searchList() {
  filters.page = 1
  loadList()
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchSales({
      keyword: filters.keyword.trim() || undefined,
      sku: filters.sku.trim() || undefined,
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      status: filters.status || undefined,
      startDate: filters.startDate || undefined,
      endDate: filters.endDate || undefined,
      page: filters.page,
      pageSize: filters.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } catch {
    // 已提示
  } finally {
    loading.value = false
  }
}

async function handleExport() {
  exporting.value = true
  try {
    await exportSalesExcel({
      keyword: filters.keyword.trim() || undefined,
      sku: filters.sku.trim() || undefined,
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      status: filters.status || undefined,
      startDate: filters.startDate || undefined,
      endDate: filters.endDate || undefined
    })
    ElMessage.success('销售单 Excel 已开始下载')
  } catch {
    // 已提示
  } finally {
    exporting.value = false
  }
}

/* ---------------- 状态流转：付款 / 发货（含物流） / 取消 ---------------- */
async function handlePay(row: SalesOrder) {
  try {
    await ElMessageBox.confirm(
      `确认销售单「${row.orderNo}」已收款吗？确认后将锁定「${row.warehouseName}」对应商品库存（总库存不变，锁定库存增加）。`,
      '确认付款',
      { confirmButtonText: '确认付款并锁库', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  actionLoadingId.value = row.id
  try {
    await paySales(row.id)
    ElMessage.success(`销售单 ${row.orderNo} 已确认付款并锁定库存`)
    loadList()
  } catch {
    // 已提示
  } finally {
    actionLoadingId.value = null
  }
}

const shipOpen = ref(false)
const shipSubmitting = ref(false)
const shipTarget = ref<SalesOrder | null>(null)
const shipForm = reactive<{ carrier: string; trackingNo: string }>({
  carrier: '',
  trackingNo: ''
})

function openShipDialog(row: SalesOrder) {
  shipTarget.value = row
  shipForm.carrier = row.carrier ?? ''
  shipForm.trackingNo = row.trackingNo ?? ''
  shipOpen.value = true
}

async function submitShip() {
  if (!shipTarget.value) return
  const target = shipTarget.value
  shipSubmitting.value = true
  actionLoadingId.value = target.id
  try {
    const carrier = shipForm.carrier.trim()
    const trackingNo = shipForm.trackingNo.trim()
    await shipSales(target.id, {
      ...(carrier ? { carrier } : {}),
      ...(trackingNo ? { trackingNo } : {})
    })
    ElMessage.success(`销售单 ${target.orderNo} 已发货出库`)
    shipOpen.value = false
    loadList()
  } catch {
    // 已提示
  } finally {
    shipSubmitting.value = false
    actionLoadingId.value = null
  }
}

async function handleCancel(row: SalesOrder) {
  const hint =
    row.status === 'PAID'
      ? `该单已付款锁库，取消后将自动释放锁定库存。确定取消「${row.orderNo}」吗？`
      : `确定取消待付款销售单「${row.orderNo}」吗？`
  try {
    await ElMessageBox.confirm(hint, '取消销售单', {
      confirmButtonText: '确认取消',
      cancelButtonText: '返回',
      type: 'warning'
    })
  } catch {
    return
  }
  actionLoadingId.value = row.id
  try {
    await cancelSales(row.id)
    ElMessage.success(`销售单 ${row.orderNo} 已取消`)
    loadList()
  } catch {
    // 已提示
  } finally {
    actionLoadingId.value = null
  }
}

/* ---------------- 新建销售单 ---------------- */
let rowUid = 1
function createEmptyRow(): SalesItemFormRow {
  return { uid: rowUid++, productId: null, fallbackLabel: '', unit: '件', quantity: 1, unitPrice: 0 }
}

const createOpen = ref(false)
const submitting = ref(false)
const form = reactive<{
  warehouseId: number | null
  customerId: number | null
  customerName: string
  remark: string
  items: SalesItemFormRow[]
}>({
  warehouseId: null,
  customerId: null,
  customerName: '',
  remark: '',
  items: [createEmptyRow()]
})

function onSelectCustomerOption(id: number | null | undefined) {
  if (id == null) {
    form.customerId = null
    return
  }
  const found = customerOptions.value.find((c) => c.id === id)
  if (found) {
    form.customerId = found.id
    form.customerName = found.name
  }
}

function onCustomerTextInput(val: string) {
  if (form.customerId != null) {
    const found = customerOptions.value.find((c) => c.id === form.customerId)
    if (!found || found.name !== val.trim()) {
      form.customerId = null
    }
  }
}

const formTotal = computed(() =>
  form.items.reduce((sum, r) => sum + toNumber(r.quantity) * toNumber(r.unitPrice), 0)
)

const canSubmitForm = computed(() => {
  if (!form.warehouseId || (!form.customerId && !form.customerName.trim()) || !form.items.length) return false
  return form.items.every((r) => r.productId != null && toNumber(r.quantity) > 0 && toNumber(r.unitPrice) >= 0)
})

function openCreate() {
  form.warehouseId = warehouses.value[0]?.id ?? null
  form.customerId = null
  form.customerName = ''
  form.remark = ''
  form.items = [createEmptyRow()]
  createOpen.value = true
}

function addItemRow() {
  form.items.push(createEmptyRow())
}

function removeItemRow(index: number) {
  if (form.items.length <= 1) return
  form.items.splice(index, 1)
}

function onSelectProduct(row: SalesItemFormRow, product: Product) {
  row.unit = product.unit || '件'
  row.fallbackLabel = product.sku ? `${product.name}（${product.sku}）` : product.name
}

async function submitCreate() {
  if (!form.warehouseId) {
    ElMessage.warning('请选择发货仓库')
    return
  }
  if (!form.customerId && !form.customerName.trim()) {
    ElMessage.warning('请选择客户档案或填写客户名称')
    return
  }
  if (!form.items.length || form.items.some((r) => !r.productId || toNumber(r.quantity) <= 0)) {
    ElMessage.warning('请完善销售商品明细与数量')
    return
  }
  submitting.value = true
  try {
    const selectedCus = form.customerId != null ? customerOptions.value.find((c) => c.id === form.customerId) : null
    const order = await createSales({
      warehouseId: form.warehouseId,
      customerId: form.customerId ?? undefined,
      customerName: form.customerName.trim() || selectedCus?.name || '',
      remark: form.remark.trim() || undefined,
      items: form.items.map((r) => ({
        productId: r.productId as number,
        quantity: Number(toNumber(r.quantity).toFixed(3)),
        unitPrice: Number(toNumber(r.unitPrice).toFixed(2))
      }))
    })
    ElMessage.success(`销售单 ${order.orderNo} 已创建（待付款）`)
    createOpen.value = false
    loadList()
  } catch {
    // 已提示
  } finally {
    submitting.value = false
  }
}

/* ---------------- 销售单详情 ---------------- */
const detailOpen = ref(false)
const detailLoading = ref(false)
const detail = ref<SalesOrderDetail | null>(null)

async function openDetail(row: SalesOrder) {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await fetchSalesDetail(row.id)
  } catch {
    detailOpen.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 销售发货单标准打印预览 ---------------- */
const printOpen = ref(false)
const printLoading = ref(false)
const printOrder = ref<SalesOrderDetail | null>(null)
const printSheetRef = ref<HTMLElement | null>(null)

async function openPrint(row: SalesOrder | SalesOrderDetail) {
  printOpen.value = true
  if ('items' in row && Array.isArray(row.items)) {
    printOrder.value = row
    printLoading.value = false
    return
  }
  printLoading.value = true
  printOrder.value = null
  try {
    printOrder.value = await fetchSalesDetail(row.id)
  } catch {
    printOpen.value = false
  } finally {
    printLoading.value = false
  }
}

function handlePrint() {
  if (!printOrder.value) return
  printElement(printSheetRef.value, `销售发货单-${printOrder.value.orderNo}`)
}

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建销售单',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.SALES_CREATE,
    onClick: openCreate
  },
  {
    key: 'export',
    label: '导出 Excel',
    icon: Download,
    loading: exporting.value,
    permission: PERMISSIONS.SALES_EXPORT,
    onClick: handleExport
  }
])

onMounted(async () => {
  const [whRes, cusRes] = await Promise.allSettled([
    fetchWarehouseOptions(),
    fetchCustomerOptions()
  ])
  warehouses.value = whRes.status === 'fulfilled' ? (whRes.value ?? []) : []
  customerOptions.value = cusRes.status === 'fulfilled' ? (cusRes.value ?? []) : []
  loadList()
})
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">SALES &amp; FULFILLMENT</div>
        <h1 class="page-title">销售管理</h1>
        <p class="page-sub">支付即锁定、发货即扣减；支持客户档案、发货物流单号登记与销售发货单标准打印。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="2" />
    </header>

    <!-- 状态流转条 -->
    <section class="erp-card flow-bar" aria-label="销售单状态流转说明">
      <div class="flow-step is-unpaid">
        <span class="flow-code">UNPAID</span>
        <div>
          <div class="flow-name">待付款</div>
          <div class="flow-desc">仅保存单据 · 不锁库存</div>
        </div>
      </div>
      <ArrowRight :size="16" class="flow-arrow" />
      <div class="flow-step is-paid">
        <span class="flow-code">PAID</span>
        <div>
          <div class="flow-name">支付锁定</div>
          <div class="flow-desc">锁定库存 · total 不变</div>
        </div>
      </div>
      <ArrowRight :size="16" class="flow-arrow" />
      <div class="flow-step is-shipped">
        <span class="flow-code">SHIPPED</span>
        <div>
          <div class="flow-name">发货扣减</div>
          <div class="flow-desc">扣减总库存与锁定 · 登记物流</div>
        </div>
      </div>
    </section>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.keyword"
        placeholder="搜索商品名称 / 客户名称"
        :chips="filterChips"
        title="筛选销售单"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">SKU 搜索</label>
            <el-input v-model="filters.sku" placeholder="输入 SKU" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">发货仓库</label>
            <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">订单状态</label>
            <el-select v-model="filters.status" placeholder="全部状态" clearable class="w-full">
              <el-option label="待付款" value="UNPAID" />
              <el-option label="待发货" value="PAID" />
              <el-option label="已发货" value="SHIPPED" />
              <el-option label="已取消" value="CANCELLED" />
            </el-select>
          </div>
          <template v-if="mobile">
            <div class="filter-item is-mobile">
              <label class="filter-label">创建开始日期</label>
              <input v-model="filters.startDate" type="date" class="erp-input" />
            </div>
            <div class="filter-item is-mobile">
              <label class="filter-label">创建结束日期</label>
              <input v-model="filters.endDate" type="date" class="erp-input" />
            </div>
          </template>
          <div v-else class="filter-item-date">
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              clearable
            />
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无销售订单数据"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">销售订单 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">共 {{ total }} 笔销售单</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="orderNo" label="销售单号" min-width="170">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="customerName" label="客户" min-width="135" show-overflow-tooltip />
            <el-table-column prop="warehouseName" label="仓库" min-width="96" />
            <el-table-column label="金额" min-width="116" align="right">
              <template #default="{ row }">
                <span class="money-text">¥{{ formatMoney(row.totalAmount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="94" align="center">
              <template #default="{ row }">
                <el-tag :type="STATUS_META[row.status as SalesStatus]?.tag ?? 'info'" effect="light" round>
                  {{ STATUS_META[row.status as SalesStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="物流信息" min-width="168" show-overflow-tooltip>
              <template #default="{ row }">
                <div v-if="row.carrier || row.trackingNo" class="logistics-cell">
                  <span class="logistics-carrier">{{ row.carrier || '物流' }}</span>
                  <span v-if="row.trackingNo" class="mono-text logistics-no">{{ row.trackingNo }}</span>
                </div>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" min-width="158" />
            <el-table-column label="操作" width="275" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <button
                    v-permission="PERMISSIONS.SALES_LIST"
                    type="button"
                    class="link-btn"
                    @click="openDetail(row)"
                  >
                    <Eye :size="14" />详情
                  </button>
                  <button
                    v-permission="PERMISSIONS.SALES_LIST"
                    type="button"
                    class="link-btn"
                    @click="openPrint(row)"
                  >
                    <Printer :size="14" />打印
                  </button>
                  <button
                    v-if="row.status === 'UNPAID'"
                    v-permission="PERMISSIONS.SALES_PAY"
                    type="button"
                    class="link-btn is-primary"
                    :disabled="actionLoadingId === row.id"
                    @click="handlePay(row)"
                  >
                    <CreditCard :size="14" />确认付款
                  </button>
                  <button
                    v-if="row.status === 'PAID'"
                    v-permission="PERMISSIONS.SALES_SHIP"
                    type="button"
                    class="link-btn is-success"
                    :disabled="actionLoadingId === row.id"
                    @click="openShipDialog(row)"
                  >
                    <Truck :size="14" />确认发货
                  </button>
                  <button
                    v-if="row.status === 'UNPAID' || row.status === 'PAID'"
                    v-permission="PERMISSIONS.SALES_CANCEL"
                    type="button"
                    class="link-btn is-danger"
                    :disabled="actionLoadingId === row.id"
                    @click="handleCancel(row)"
                  >
                    <XCircle :size="14" />取消
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-text font-semibold">{{ row.orderNo }}</span>
            <el-tag :type="STATUS_META[row.status as SalesStatus]?.tag ?? 'info'" size="small" round>
              {{ STATUS_META[row.status as SalesStatus]?.label ?? row.status }}
            </el-tag>
          </div>
          <div class="m-card-body">
            <div class="m-kv"><span>客户名称</span><strong>{{ row.customerName }}</strong></div>
            <div class="m-kv"><span>发货仓库</span><strong>{{ row.warehouseName }}</strong></div>
            <div class="m-kv"><span>订单金额</span><strong class="money-text">¥{{ formatMoney(row.totalAmount) }}</strong></div>
            <div class="m-kv"><span>创建时间</span><span>{{ row.createdAt }}</span></div>
            <div v-if="row.carrier || row.trackingNo" class="m-kv m-kv--full">
              <span>物流信息</span>
              <strong>{{ [row.carrier, row.trackingNo].filter(Boolean).join(' · ') }}</strong>
            </div>
          </div>
          <div class="m-card-actions">
            <button
              v-permission="PERMISSIONS.SALES_LIST"
              type="button"
              class="erp-btn flex-1"
              @click="openDetail(row)"
            >
              <Eye :size="15" />详情
            </button>
            <button
              v-permission="PERMISSIONS.SALES_LIST"
              type="button"
              class="erp-btn"
              @click="openPrint(row)"
            >
              <Printer :size="15" />打印
            </button>
            <button
              v-if="row.status === 'UNPAID'"
              v-permission="PERMISSIONS.SALES_PAY"
              type="button"
              class="erp-btn erp-btn--primary flex-1"
              :disabled="actionLoadingId === row.id"
              @click="handlePay(row)"
            >
              <CreditCard :size="15" />确认付款
            </button>
            <button
              v-if="row.status === 'PAID'"
              v-permission="PERMISSIONS.SALES_SHIP"
              type="button"
              class="erp-btn erp-btn--primary flex-1"
              :disabled="actionLoadingId === row.id"
              @click="openShipDialog(row)"
            >
              <Truck :size="15" />确认发货
            </button>
            <button
              v-if="row.status === 'UNPAID' || row.status === 'PAID'"
              v-permission="PERMISSIONS.SALES_CANCEL"
              type="button"
              class="erp-btn erp-btn--danger"
              :disabled="actionLoadingId === row.id"
              @click="handleCancel(row)"
            >
              <XCircle :size="15" />取消
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- 新建销售单弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="新建销售单"
      width="820px"
      confirm-text="创建销售单"
      :loading="submitting"
      :confirm-disabled="!canSubmitForm"
      @confirm="submitCreate"
    >
      <div class="info-banner">
        新建订单只保存单据，不锁定库存；客户支付后才进入待发货状态并锁定库存。
      </div>

      <el-form label-position="top" class="mt-3">
        <div class="form-grid-2">
          <el-form-item label="发货仓库" required>
            <el-select v-model="form.warehouseId" placeholder="请选择发货仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="选择客户档案（可选）">
            <el-select
              v-model="form.customerId"
              placeholder="从启用客户档案选择"
              filterable
              clearable
              class="w-full"
              @change="onSelectCustomerOption"
            >
              <el-option
                v-for="c in customerOptions"
                :key="c.id"
                :label="`${c.name}（${c.code}）`"
                :value="c.id"
              >
                <div class="opt-row">
                  <span>{{ c.name }}</span>
                  <span class="opt-sub">{{ c.code }}<template v-if="c.level"> · {{ c.level }}</template></span>
                </div>
              </el-option>
            </el-select>
          </el-form-item>
        </div>

        <div class="form-grid-2">
          <el-form-item label="客户名称" required>
            <el-input
              v-model="form.customerName"
              placeholder="选择档案自动填充，也支持直接输入"
              maxlength="100"
              clearable
              @input="onCustomerTextInput"
            />
          </el-form-item>
          <el-form-item label="备注（选填）">
            <el-input v-model="form.remark" placeholder="填写订单备注" maxlength="255" show-word-limit />
          </el-form-item>
        </div>

        <div class="items-section">
          <div class="items-head">
            <div>
              <span class="items-title">商品明细</span>
              <span class="text-xs text-[var(--erp-text-3)] ml-2">可添加成品或零件；发货只扣对应商品库存</span>
            </div>
            <button type="button" class="erp-btn" @click="addItemRow">
              <Plus :size="15" />添加商品
            </button>
          </div>

          <div class="items-list">
            <div v-for="(item, idx) in form.items" :key="item.uid" class="item-row">
              <div>
                <label class="item-mini-label">商品（名称 / SKU）</label>
                <ProductSelect
                  v-model="item.productId"
                  :fallback-label="item.fallbackLabel"
                  placeholder="搜索商品名称或 SKU"
                  @select="(p) => onSelectProduct(item, p)"
                />
              </div>
              <div>
                <label class="item-mini-label">数量（{{ item.unit }}）</label>
                <el-input-number
                  v-model="item.quantity"
                  :min="0.001"
                  :precision="3"
                  :step="1"
                  controls-position="right"
                  class="w-full"
                />
              </div>
              <div>
                <label class="item-mini-label">单价（元）</label>
                <el-input-number
                  v-model="item.unitPrice"
                  :min="0"
                  :precision="2"
                  :step="1"
                  controls-position="right"
                  class="w-full"
                />
              </div>
              <div>
                <label class="item-mini-label">小计</label>
                <div class="item-subtotal">¥{{ formatMoney(toNumber(item.quantity) * toNumber(item.unitPrice)) }}</div>
              </div>
              <div class="item-col-del">
                <button
                  type="button"
                  class="erp-icon-btn erp-tap"
                  :disabled="form.items.length <= 1"
                  aria-label="删除明细"
                  @click="removeItemRow(idx)"
                >
                  <Trash2 :size="16" />
                </button>
              </div>
            </div>
          </div>

          <div class="items-summary">
            <span>商品 <strong>{{ form.items.length }}</strong> 项</span>
            <span>订单合计 <strong class="summary-total">¥{{ formatMoney(formTotal) }}</strong></span>
          </div>
        </div>
      </el-form>
    </ResponsiveDialog>

    <!-- 确认发货并填写物流信息弹窗 -->
    <ResponsiveDialog
      v-model="shipOpen"
      title="确认发货"
      width="520px"
      confirm-text="确认发货出库"
      :loading="shipSubmitting"
      @confirm="submitShip"
    >
      <div v-if="shipTarget" class="ship-summary">
        <div class="mono-text font-semibold">{{ shipTarget.orderNo }}</div>
        <div class="text-xs text-[var(--erp-text-2)] mt-1">
          客户：{{ shipTarget.customerName }} · 发货仓：{{ shipTarget.warehouseName }} · 金额 ¥{{ formatMoney(shipTarget.totalAmount) }}
        </div>
        <div class="text-xs text-[var(--erp-text-3)] mt-1">
          确认后将同步扣减总库存与锁定库存并写入 SALE 流水（不展开 BOM）。
        </div>
      </div>

      <el-form label-position="top" class="mt-3">
        <el-form-item label="快递 / 物流公司（可选）">
          <el-input v-model="shipForm.carrier" placeholder="例如 顺丰速运" maxlength="64" clearable />
          <div class="carrier-chips">
            <button
              v-for="c in CARRIER_PRESETS"
              :key="c"
              type="button"
              class="carrier-chip"
              :class="{ 'is-active': shipForm.carrier === c }"
              @click="shipForm.carrier = c"
            >
              {{ c }}
            </button>
          </div>
        </el-form-item>

        <el-form-item label="物流单号（可选）">
          <el-input v-model="shipForm.trackingNo" placeholder="例如 SF1029384756001" maxlength="64" clearable />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 销售单详情弹窗 -->
    <ResponsiveDialog v-model="detailOpen" title="销售单详情" width="740px" :show-footer="true">
      <div v-loading="detailLoading" class="detail-wrap">
        <template v-if="detail">
          <div class="detail-top">
            <div>
              <div class="mono-text text-base font-semibold">{{ detail.orderNo }}</div>
              <div class="text-sm text-[var(--erp-text-2)] mt-1">
                {{ detail.customerName }} · {{ detail.warehouseName }}
              </div>
            </div>
            <el-tag :type="STATUS_META[detail.status]?.tag ?? 'info'" round>
              {{ STATUS_META[detail.status]?.label ?? detail.status }}
            </el-tag>
          </div>

          <div class="detail-meta-grid">
            <div class="meta-box"><span>创建时间</span><strong>{{ detail.createdAt }}</strong></div>
            <div class="meta-box"><span>订单总额</span><strong class="money-text">¥{{ formatMoney(detail.totalAmount) }}</strong></div>
            <div v-if="detail.paidAt" class="meta-box"><span>付款时间</span><strong>{{ detail.paidAt }}</strong></div>
            <div v-if="detail.shippedAt" class="meta-box"><span>发货时间</span><strong>{{ detail.shippedAt }}</strong></div>
            <div v-if="detail.carrier || detail.trackingNo" class="meta-box meta-box--full">
              <span>物流信息</span>
              <strong>
                {{ detail.carrier || '物流' }}
                <span v-if="detail.trackingNo" class="mono-text ml-2">{{ detail.trackingNo }}</span>
              </strong>
            </div>
          </div>

          <div v-if="detail.remark" class="detail-remark">
            <span>备注：</span>{{ detail.remark }}
          </div>

          <div class="detail-items">
            <div class="items-title mb-2">商品明细（{{ detail.items?.length ?? 0 }} 项）</div>
            <div v-for="it in detail.items" :key="it.id" class="detail-item-row">
              <div>
                <div class="font-medium">{{ it.productName }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">
                  {{ it.sku }}
                  <span v-if="it.productType"> · {{ it.productType === 'FINISHED' ? '成品' : '零件' }}</span>
                </div>
                <div v-if="detail.status === 'SHIPPED' && it.returnedQty != null" class="text-xs text-[var(--erp-text-2)] mt-0.5">
                  已退 {{ formatQty(it.returnedQty) }} / 可退 {{ formatQty(it.returnableQty) }} {{ it.unit }}
                </div>
              </div>
              <div class="text-right">
                <div class="text-xs text-[var(--erp-text-2)]">
                  ¥{{ formatMoney(it.unitPrice) }} × {{ formatQty(it.quantity) }} {{ it.unit }}
                </div>
                <div class="font-semibold money-text">¥{{ formatMoney(it.subtotal) }}</div>
              </div>
            </div>
          </div>
        </template>
      </div>
      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
        <button v-if="detail" type="button" class="erp-btn erp-btn--primary" @click="openPrint(detail)">
          <Printer :size="15" />打印发货单
        </button>
      </template>
    </ResponsiveDialog>

    <!-- 销售发货单标准打印预览弹窗 -->
    <ResponsiveDialog v-model="printOpen" title="销售发货单打印预览" width="820px">
      <div v-loading="printLoading" class="print-preview-wrap">
        <div v-if="printOrder" ref="printSheetRef" class="print-sheet">
          <div class="print-header">
            <div class="print-company">{{ siteStore.settings.companyName || siteStore.settings.siteName }}</div>
            <h2 class="print-doc-title">销 售 发 货 单</h2>
          </div>

          <div class="print-meta">
            <div class="print-meta-item">
              <span class="print-meta-label">销售单号：</span>
              <span class="print-meta-val mono-text">{{ printOrder.orderNo }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">订单状态：</span>
              <span class="print-meta-val">{{ STATUS_META[printOrder.status]?.label ?? printOrder.status }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">客户名称：</span>
              <span class="print-meta-val">{{ printOrder.customerName }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">发货仓库：</span>
              <span class="print-meta-val">{{ printOrder.warehouseName }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">下单时间：</span>
              <span class="print-meta-val">{{ printOrder.createdAt }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">发货时间：</span>
              <span class="print-meta-val">{{ printOrder.shippedAt || '待发货' }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">快递公司：</span>
              <span class="print-meta-val">{{ printOrder.carrier || '—' }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">物流单号：</span>
              <span class="print-meta-val mono-text">{{ printOrder.trackingNo || '—' }}</span>
            </div>
          </div>

          <table class="print-table">
            <thead>
              <tr>
                <th class="center" style="width: 48px">序号</th>
                <th style="width: 140px">SKU</th>
                <th>商品名称</th>
                <th class="center" style="width: 60px">单位</th>
                <th class="num" style="width: 90px">数量</th>
                <th class="num" style="width: 100px">单价 (¥)</th>
                <th class="num" style="width: 110px">小计 (¥)</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(it, idx) in printOrder.items" :key="it.id ?? idx">
                <td class="center">{{ idx + 1 }}</td>
                <td class="mono-text">{{ it.sku }}</td>
                <td>{{ it.productName }}</td>
                <td class="center">{{ it.unit }}</td>
                <td class="num">{{ formatQty(it.quantity) }}</td>
                <td class="num">{{ formatMoney(it.unitPrice) }}</td>
                <td class="num">{{ formatMoney(it.subtotal) }}</td>
              </tr>
              <tr class="print-total-row">
                <td colspan="4" class="center">合 计</td>
                <td class="num">
                  {{ formatQty(printOrder.items.reduce((s, i) => s + toNumber(i.quantity), 0)) }}
                </td>
                <td />
                <td class="num">¥{{ formatMoney(printOrder.totalAmount) }}</td>
              </tr>
            </tbody>
          </table>

          <div v-if="printOrder.remark" class="print-remark">
            <strong>备注：</strong>{{ printOrder.remark }}
          </div>

          <div class="print-signs">
            <div class="print-sign-item">制单人：</div>
            <div class="print-sign-item">仓管发货：</div>
            <div class="print-sign-item">客户签收：</div>
            <div class="print-sign-item">签收日期：</div>
          </div>
          <div class="print-footer-note">
            <span>{{ siteStore.settings.siteName }}</span>
            <span>打印时间：{{ new Date().toLocaleString('zh-CN') }}</span>
          </div>
        </div>
      </div>
      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
        <button
          type="button"
          class="erp-btn erp-btn--primary"
          :disabled="printLoading || !printOrder"
          @click="handlePrint"
        >
          <Printer :size="15" />打印 / 另存 PDF
        </button>
      </template>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.erp-page { display: flex; flex-direction: column; gap: 16px; }
.page-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 4px 0 0; font-size: 24px; font-weight: 700; letter-spacing: -.02em; }
.page-sub { margin: 6px 0 0; font-size: 13px; color: var(--erp-text-2); }
.page-section { padding: 16px; display: flex; flex-direction: column; gap: 14px; }

.flow-bar {
  padding: 14px 16px; display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap;
}
.flow-step { display: flex; align-items: center; gap: 10px; flex: 1; min-width: 190px; }
.flow-code {
  padding: 4px 10px; border-radius: 8px; font-size: 11px; font-weight: 700;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace; letter-spacing: .04em;
}
.is-unpaid .flow-code { background: rgba(245, 158, 11, .15); color: #d97706; }
.is-paid .flow-code { background: rgba(99, 102, 241, .14); color: #6366f1; }
.is-shipped .flow-code { background: rgba(16, 185, 129, .14); color: #059669; }
.flow-name { font-size: 13px; font-weight: 600; }
.flow-desc { font-size: 12px; color: var(--erp-text-3); }
.flow-arrow { color: var(--erp-text-3); flex-shrink: 0; }

.filter-item { min-width: 140px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }
.filter-item-date { min-width: 240px; }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.money-text { font-variant-numeric: tabular-nums; font-weight: 600; }
.text-muted { color: var(--erp-text-3); font-size: 12.5px; }

.logistics-cell { display: flex; flex-direction: column; gap: 2px; font-size: 12.5px; line-height: 1.35; }
.logistics-carrier { font-weight: 600; color: var(--erp-text); }
.logistics-no { font-size: 11.5px; color: var(--erp-text-2); }

.row-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 4px 6px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover:not(:disabled) { background: var(--erp-primary-soft); }
.link-btn.is-primary { color: #6366f1; }
.link-btn.is-success { color: #10b981; }
.link-btn.is-success:hover:not(:disabled) { background: rgba(16, 185, 129, .12); }
.link-btn.is-danger { color: #ef4444; }
.link-btn.is-danger:hover:not(:disabled) { background: rgba(239, 68, 68, .12); }
.link-btn:disabled { opacity: .45; cursor: not-allowed; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--erp-border); }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 10px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
.m-kv--full { grid-column: 1 / -1; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 10px; border-top: 1px solid var(--erp-border); }

.info-banner {
  padding: 10px 14px; border-radius: 10px; font-size: 13px; line-height: 1.5;
  background: var(--erp-primary-soft); color: var(--erp-text); border: 1px solid rgba(99, 102, 241, .2);
}
.form-grid-2 { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.opt-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.opt-sub { font-size: 12px; color: var(--erp-text-3); }

.items-section { margin-top: 8px; border: 1px solid var(--erp-border); border-radius: 12px; padding: 14px; background: var(--erp-surface-2); }
.items-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; margin-bottom: 12px; }
.items-title { font-size: 14px; font-weight: 600; }
.items-list { display: flex; flex-direction: column; gap: 10px; }
.item-row {
  display: grid; grid-template-columns: minmax(220px, 2fr) 130px 130px 110px 40px; gap: 10px; align-items: end;
  padding: 10px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.item-mini-label { display: block; font-size: 12px; color: var(--erp-text-3); margin-bottom: 4px; }
.item-subtotal { height: 36px; display: flex; align-items: center; font-weight: 600; font-variant-numeric: tabular-nums; }
.item-col-del { display: flex; justify-content: center; }
.items-summary {
  display: flex; align-items: center; justify-content: space-between; margin-top: 12px;
  padding-top: 10px; border-top: 1px dashed var(--erp-border); font-size: 14px;
}
.summary-total { font-size: 18px; color: var(--erp-primary); margin-left: 6px; font-variant-numeric: tabular-nums; }

/* Ship Dialog */
.ship-summary {
  padding: 12px 14px; border-radius: 10px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.carrier-chips { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 8px; }
.carrier-chip {
  min-height: 36px; padding: 4px 10px; border-radius: 999px; border: 1px solid var(--erp-border);
  background: var(--erp-surface); color: var(--erp-text-2); font-size: 12.5px; cursor: pointer;
}
.carrier-chip.is-active {
  border-color: var(--erp-primary); background: var(--erp-primary-soft); color: var(--erp-primary); font-weight: 600;
}

.detail-wrap { min-height: 120px; display: flex; flex-direction: column; gap: 14px; }
.detail-top { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.detail-meta-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.meta-box {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 4px; font-size: 13px;
}
.meta-box--full { grid-column: 1 / -1; }
.meta-box span { font-size: 12px; color: var(--erp-text-3); }
.detail-remark { padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2); font-size: 13px; color: var(--erp-text-2); }
.detail-remark span { color: var(--erp-text-3); }
.detail-items { display: flex; flex-direction: column; gap: 8px; }
.detail-item-row {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 10px 12px; border-radius: 10px; border: 1px solid var(--erp-border);
}

/* Print Preview Sheet */
.print-preview-wrap { min-height: 220px; overflow-x: auto; }
.print-sheet {
  background: #fff; color: #0f172a; padding: 24px; border: 1px solid var(--erp-border); border-radius: 10px;
  min-width: 600px;
}
.print-header { text-align: center; padding-bottom: 12px; margin-bottom: 14px; border-bottom: 2px solid #0f172a; }
.print-company { font-size: 13px; color: #475569; margin-bottom: 4px; }
.print-doc-title { margin: 0; font-size: 20px; font-weight: 700; letter-spacing: 2px; }
.print-meta { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 20px; margin-bottom: 14px; font-size: 13px; }
.print-meta-item { display: flex; gap: 6px; }
.print-meta-label { color: #475569; white-space: nowrap; }
.print-meta-val { font-weight: 600; color: #0f172a; word-break: break-all; }
.print-table { width: 100%; border-collapse: collapse; margin-bottom: 14px; font-size: 12.5px; }
.print-table th, .print-table td { border: 1px solid #cbd5e1; padding: 7px 9px; text-align: left; }
.print-table th { background: #f1f5f9; font-weight: 600; color: #1e293b; }
.print-table th.num, .print-table td.num { text-align: right; font-variant-numeric: tabular-nums; }
.print-table th.center, .print-table td.center { text-align: center; }
.print-total-row td { font-weight: 700; background: #f8fafc; }
.print-remark { margin-bottom: 16px; padding: 8px 10px; border: 1px dashed #cbd5e1; border-radius: 6px; font-size: 12.5px; color: #334155; }
.print-signs { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; margin-top: 24px; font-size: 12.5px; }
.print-sign-item { border-bottom: 1px solid #94a3b8; padding-bottom: 20px; color: #334155; }
.print-footer-note { margin-top: 12px; font-size: 11px; color: #64748b; display: flex; justify-content: space-between; }

@media print {
  .print-sheet { border: 0; padding: 0; min-width: 0; }
}

@media (max-width: 767px) {
  .flow-arrow { display: none; }
  .form-grid-2, .detail-meta-grid { grid-template-columns: 1fr; }
  .item-row { grid-template-columns: 1fr; }
  .item-col-del { justify-content: flex-end; }
}
</style>
