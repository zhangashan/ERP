<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CheckCircle2, Eye, Pencil, Plus, Printer, Trash2, XCircle } from 'lucide-vue-next'
import {
  cancelPurchase,
  createPurchase,
  fetchPurchaseDetail,
  fetchPurchases,
  fetchSupplierOptions,
  inboundPurchase,
  updatePurchase,
  type PurchaseOrder,
  type PurchaseOrderDetail,
  type PurchaseStatus,
  type SupplierOption
} from '@/api/purchase'
import { fetchWarehouseOptions } from '@/api/lookup'
import ProductSelect from '@/components/ai/ProductSelect.vue'
import { productCache } from '@/components/ai/lookups'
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

interface PurchaseItemFormRow {
  uid: number
  productId: number | null
  fallbackLabel: string
  unit: string
  quantity: number
  unitPrice: number
}

interface AssemblyPurchasePrefill {
  warehouseId?: number
  supplier?: string
  remark?: string
  items?: {
    productId: number
    sku?: string
    productName?: string
    unit?: string
    quantity: number
    unitPrice?: number
  }[]
}

const PREFILL_KEY = 'erp_purchase_prefill'

const STATUS_META: Record<PurchaseStatus, { label: string; tag: 'warning' | 'success' | 'info' }> = {
  DRAFT: { label: '草稿', tag: 'warning' },
  INBOUND: { label: '已入库', tag: 'success' },
  CANCELLED: { label: '已取消', tag: 'info' }
}

const route = useRoute()
const router = useRouter()
const siteStore = useSiteStore()

const warehouses = ref<WarehouseOption[]>([])
const supplierOptions = ref<SupplierOption[]>([])
const list = ref<PurchaseOrder[]>([])
const total = ref(0)
const loading = ref(false)
const actionLoadingId = ref<number | null>(null)

const filters = reactive<{
  orderNo: string
  supplier: string
  warehouseId: number | ''
  status: PurchaseStatus | ''
  page: number
  pageSize: number
}>({
  orderNo: '',
  supplier: '',
  warehouseId: '',
  status: '',
  page: 1,
  pageSize: 10
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.supplier.trim()) chips.push({ key: 'supplier', label: `供应商：${filters.supplier.trim()}` })
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  if (filters.status) chips.push({ key: 'status', label: `状态：${STATUS_META[filters.status].label}` })
  return chips
})

function removeChip(key: string) {
  if (key === 'supplier') filters.supplier = ''
  else if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'status') filters.status = ''
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.orderNo = ''
  filters.supplier = ''
  filters.warehouseId = ''
  filters.status = ''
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
    const res = await fetchPurchases({
      orderNo: filters.orderNo.trim() || undefined,
      supplier: filters.supplier.trim() || undefined,
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      status: filters.status || undefined,
      page: filters.page,
      pageSize: filters.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } catch {
    // request.ts 已提示
  } finally {
    loading.value = false
  }
}

/* ---------------- 新建 / 编辑采购单 ---------------- */
let rowUid = 1
function createEmptyRow(): PurchaseItemFormRow {
  return { uid: rowUid++, productId: null, fallbackLabel: '', unit: '件', quantity: 1, unitPrice: 0 }
}

const formOpen = ref(false)
const formSubmitting = ref(false)
const editingId = ref<number | null>(null)
const form = reactive<{
  warehouseId: number | null
  supplierId: number | null
  supplier: string
  remark: string
  items: PurchaseItemFormRow[]
}>({
  warehouseId: null,
  supplierId: null,
  supplier: '',
  remark: '',
  items: [createEmptyRow()]
})

function matchSupplierByName(name?: string | null): number | null {
  const trimmed = name?.trim()
  if (!trimmed) return null
  const found = supplierOptions.value.find((s) => s.name === trimmed)
  return found ? found.id : null
}

function onSelectSupplierOption(id: number | null | undefined) {
  if (id == null) {
    form.supplierId = null
    return
  }
  const found = supplierOptions.value.find((s) => s.id === id)
  if (found) {
    form.supplierId = found.id
    form.supplier = found.name
  }
}

function onSupplierTextInput(val: string) {
  if (form.supplierId != null) {
    const found = supplierOptions.value.find((s) => s.id === form.supplierId)
    if (!found || found.name !== val.trim()) {
      form.supplierId = null
    }
  }
}

const formTotal = computed(() =>
  form.items.reduce((sum, r) => sum + toNumber(r.quantity) * toNumber(r.unitPrice), 0)
)

const canSubmitForm = computed(() => {
  if (!form.warehouseId || (!form.supplierId && !form.supplier.trim()) || !form.items.length) return false
  return form.items.every((r) => r.productId != null && toNumber(r.quantity) > 0 && toNumber(r.unitPrice) >= 0)
})

function openCreate(prefill?: AssemblyPurchasePrefill) {
  editingId.value = null
  form.warehouseId = prefill?.warehouseId ?? warehouses.value[0]?.id ?? null
  form.supplier = prefill?.supplier ?? ''
  form.supplierId = matchSupplierByName(prefill?.supplier)
  form.remark = prefill?.remark ?? ''
  if (prefill?.items?.length) {
    form.items = prefill.items.map((item) => {
      if (item.productName) {
        productCache.set(item.productId, {
          id: item.productId,
          sku: item.sku ?? '',
          name: item.productName,
          type: 'PART',
          unit: item.unit ?? '件',
          defaultPurchasePrice: item.unitPrice ?? 0
        })
      }
      return {
        uid: rowUid++,
        productId: item.productId,
        fallbackLabel: item.sku ? `${item.productName ?? ''}（${item.sku}）` : (item.productName ?? `商品 #${item.productId}`),
        unit: item.unit ?? '件',
        quantity: Math.max(0.001, Number(toNumber(item.quantity).toFixed(3))),
        unitPrice: Math.max(0, Number(toNumber(item.unitPrice).toFixed(2)))
      }
    })
  } else {
    form.items = [createEmptyRow()]
  }
  formOpen.value = true
}

async function openEdit(row: PurchaseOrder) {
  actionLoadingId.value = row.id
  try {
    const detailData = await fetchPurchaseDetail(row.id)
    editingId.value = detailData.id
    form.warehouseId = detailData.warehouseId
    form.supplier = detailData.supplier
    form.supplierId = detailData.supplierId ?? matchSupplierByName(detailData.supplier)
    form.remark = detailData.remark ?? ''
    form.items = (detailData.items ?? []).map((item) => {
      productCache.set(item.productId, {
        id: item.productId,
        sku: item.sku,
        name: item.productName,
        type: 'PART',
        unit: item.unit
      })
      return {
        uid: rowUid++,
        productId: item.productId,
        fallbackLabel: item.sku ? `${item.productName}（${item.sku}）` : item.productName,
        unit: item.unit || '件',
        quantity: toNumber(item.quantity),
        unitPrice: toNumber(item.unitPrice)
      }
    })
    if (!form.items.length) form.items = [createEmptyRow()]
    formOpen.value = true
  } catch {
    // 已提示
  } finally {
    actionLoadingId.value = null
  }
}

function addItemRow() {
  form.items.push(createEmptyRow())
}

function removeItemRow(index: number) {
  if (form.items.length <= 1) return
  form.items.splice(index, 1)
}

function onSelectProduct(row: PurchaseItemFormRow, product: Product) {
  row.unit = product.unit || '件'
  row.fallbackLabel = product.sku ? `${product.name}（${product.sku}）` : product.name
  if (!form.supplier.trim() && product.defaultSupplier) {
    form.supplier = product.defaultSupplier
    form.supplierId = matchSupplierByName(product.defaultSupplier)
  }
  if (toNumber(row.unitPrice) === 0 && product.defaultPurchasePrice != null) {
    row.unitPrice = toNumber(product.defaultPurchasePrice)
  }
}

async function submitForm() {
  if (!form.warehouseId) {
    ElMessage.warning('请选择入库仓库')
    return
  }
  if (!form.supplierId && !form.supplier.trim()) {
    ElMessage.warning('请选择供应商档案或填写供应商名称')
    return
  }
  if (!form.items.length || form.items.some((r) => !r.productId || toNumber(r.quantity) <= 0)) {
    ElMessage.warning('请完善采购商品明细与数量')
    return
  }
  formSubmitting.value = true
  try {
    const selectedSup = form.supplierId != null ? supplierOptions.value.find((s) => s.id === form.supplierId) : null
    const payload = {
      warehouseId: form.warehouseId,
      supplierId: form.supplierId ?? undefined,
      supplier: form.supplier.trim() || selectedSup?.name || '',
      remark: form.remark.trim() || undefined,
      items: form.items.map((r) => ({
        productId: r.productId as number,
        quantity: Number(toNumber(r.quantity).toFixed(3)),
        unitPrice: Number(toNumber(r.unitPrice).toFixed(2))
      }))
    }
    if (editingId.value != null) {
      await updatePurchase(editingId.value, payload)
      ElMessage.success('采购单草稿已更新')
    } else {
      await createPurchase(payload)
      ElMessage.success('采购单草稿已创建')
    }
    formOpen.value = false
    loadList()
  } catch {
    // 已提示
  } finally {
    formSubmitting.value = false
  }
}

/* ---------------- 确认入库 / 取消 / 详情 ---------------- */
async function handleInbound(row: PurchaseOrder) {
  try {
    await ElMessageBox.confirm(
      `确认将采购单「${row.orderNo}」入库至「${row.warehouseName}」吗？确认后将立即增加总库存并写入采购入库流水。`,
      '确认入库',
      { confirmButtonText: '确认入库', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  actionLoadingId.value = row.id
  try {
    await inboundPurchase(row.id)
    ElMessage.success(`采购单 ${row.orderNo} 已确认入库`)
    loadList()
  } catch {
    // 已提示
  } finally {
    actionLoadingId.value = null
  }
}

async function handleCancel(row: PurchaseOrder) {
  try {
    await ElMessageBox.confirm(
      `确定取消采购单草稿「${row.orderNo}」吗？取消后不可恢复。`,
      '取消采购单',
      { confirmButtonText: '确认取消', cancelButtonText: '返回', type: 'warning' }
    )
  } catch {
    return
  }
  actionLoadingId.value = row.id
  try {
    await cancelPurchase(row.id)
    ElMessage.success(`采购单 ${row.orderNo} 已取消`)
    loadList()
  } catch {
    // 已提示
  } finally {
    actionLoadingId.value = null
  }
}

const detailOpen = ref(false)
const detailLoading = ref(false)
const detail = ref<PurchaseOrderDetail | null>(null)

async function openDetail(row: PurchaseOrder) {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await fetchPurchaseDetail(row.id)
  } catch {
    detailOpen.value = false
  } finally {
    detailLoading.value = false
  }
}

/* ---------------- 标准打印预览 ---------------- */
const printOpen = ref(false)
const printLoading = ref(false)
const printOrder = ref<PurchaseOrderDetail | null>(null)
const printSheetRef = ref<HTMLElement | null>(null)

async function openPrint(row: PurchaseOrder | PurchaseOrderDetail) {
  printOpen.value = true
  if ('items' in row && Array.isArray(row.items)) {
    printOrder.value = row
    printLoading.value = false
    return
  }
  printLoading.value = true
  printOrder.value = null
  try {
    printOrder.value = await fetchPurchaseDetail(row.id)
  } catch {
    printOpen.value = false
  } finally {
    printLoading.value = false
  }
}

function handlePrint() {
  if (!printOrder.value) return
  printElement(printSheetRef.value, `采购订单-${printOrder.value.orderNo}`)
}

/* ---------------- 顶部 & 底部固定操作 ---------------- */
const topActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建采购单',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.PURCHASE_CREATE,
    onClick: () => openCreate()
  }
])

function consumePrefillIfAny() {
  const fromAssembly = route.query.from === 'assembly'
  const raw = sessionStorage.getItem(PREFILL_KEY)
  if (!fromAssembly && !raw) return
  let prefill: AssemblyPurchasePrefill | undefined
  if (raw) {
    try {
      prefill = JSON.parse(raw) as AssemblyPurchasePrefill
    } catch {
      prefill = undefined
    }
    sessionStorage.removeItem(PREFILL_KEY)
  } else {
    const wh = Number(route.query.warehouseId)
    prefill = {
      warehouseId: Number.isFinite(wh) && wh > 0 ? wh : undefined,
      supplier: typeof route.query.supplier === 'string' ? route.query.supplier : undefined,
      remark: typeof route.query.remark === 'string' ? route.query.remark : undefined
    }
  }
  if (prefill) openCreate(prefill)
  if (fromAssembly) {
    router.replace({ path: route.path })
  }
}

watch(
  () => route.query.from,
  (val) => {
    if (val === 'assembly') consumePrefillIfAny()
  }
)

onMounted(async () => {
  const [whRes, supRes] = await Promise.allSettled([
    fetchWarehouseOptions(),
    fetchSupplierOptions()
  ])
  warehouses.value = whRes.status === 'fulfilled' ? (whRes.value ?? []) : []
  supplierOptions.value = supRes.status === 'fulfilled' ? (supRes.value ?? []) : []
  await loadList()
  consumePrefillIfAny()
})
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">PROCUREMENT &amp; INBOUND</div>
        <h1 class="page-title">采购管理</h1>
        <p class="page-sub">采购单先建草稿，确认入库时才增加物理库存并写入 PURCHASE 流水；支持供应商档案与标准打印。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.orderNo"
        placeholder="搜索采购单号（如 PO...）"
        :chips="filterChips"
        title="筛选采购单"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">供应商</label>
            <el-input v-model="filters.supplier" placeholder="输入供应商名称" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">入库仓库</label>
            <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">状态</label>
            <el-select v-model="filters.status" placeholder="全部状态" clearable class="w-full">
              <el-option label="草稿" value="DRAFT" />
              <el-option label="已入库" value="INBOUND" />
              <el-option label="已取消" value="CANCELLED" />
            </el-select>
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无采购单数据"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">采购订单 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">共 {{ total }} 张采购单</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="orderNo" label="采购单号" min-width="175">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="supplier" label="供应商" min-width="150" show-overflow-tooltip />
            <el-table-column prop="warehouseName" label="仓库" min-width="100" />
            <el-table-column label="总金额" min-width="125" align="right">
              <template #default="{ row }">
                <span class="money-text">¥{{ formatMoney(row.totalAmount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="STATUS_META[row.status as PurchaseStatus]?.tag ?? 'info'" effect="light" round>
                  {{ STATUS_META[row.status as PurchaseStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" min-width="168" />
            <el-table-column label="操作" width="290" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="PERMISSIONS.PURCHASE_INBOUND"
                    type="button"
                    class="link-btn is-success"
                    :disabled="actionLoadingId === row.id"
                    @click="handleInbound(row)"
                  >
                    <CheckCircle2 :size="15" />确认入库
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="PERMISSIONS.PURCHASE_EDIT"
                    type="button"
                    class="link-btn"
                    :disabled="actionLoadingId === row.id"
                    @click="openEdit(row)"
                  >
                    <Pencil :size="15" />编辑
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="PERMISSIONS.PURCHASE_CANCEL"
                    type="button"
                    class="link-btn is-danger"
                    :disabled="actionLoadingId === row.id"
                    @click="handleCancel(row)"
                  >
                    <XCircle :size="15" />取消
                  </button>
                  <button type="button" class="link-btn" @click="openDetail(row)">
                    <Eye :size="15" />详情
                  </button>
                  <button type="button" class="link-btn" @click="openPrint(row)">
                    <Printer :size="15" />打印
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-text font-semibold">{{ row.orderNo }}</span>
            <el-tag :type="STATUS_META[row.status as PurchaseStatus]?.tag ?? 'info'" effect="light" size="small" round>
              {{ STATUS_META[row.status as PurchaseStatus]?.label ?? row.status }}
            </el-tag>
          </div>
          <div class="m-card-body">
            <div class="m-kv"><span>供应商</span><strong>{{ row.supplier }}</strong></div>
            <div class="m-kv"><span>仓库</span><strong>{{ row.warehouseName }}</strong></div>
            <div class="m-kv"><span>采购总额</span><strong class="money-text">¥{{ formatMoney(row.totalAmount) }}</strong></div>
            <div class="m-kv"><span>创建时间</span><span>{{ row.createdAt }}</span></div>
          </div>
          <div class="m-card-actions">
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="PERMISSIONS.PURCHASE_INBOUND"
              type="button"
              class="erp-btn erp-btn--primary"
              :disabled="actionLoadingId === row.id"
              @click="handleInbound(row)"
            >
              确认入库
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="PERMISSIONS.PURCHASE_EDIT"
              type="button"
              class="erp-btn"
              :disabled="actionLoadingId === row.id"
              @click="openEdit(row)"
            >
              编辑
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="PERMISSIONS.PURCHASE_CANCEL"
              type="button"
              class="erp-btn erp-btn--danger"
              :disabled="actionLoadingId === row.id"
              @click="handleCancel(row)"
            >
              取消
            </button>
            <button type="button" class="erp-btn" @click="openDetail(row)">详情</button>
            <button type="button" class="erp-btn" @click="openPrint(row)">
              <Printer :size="15" />打印
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- 新建 / 编辑采购单弹窗 -->
    <ResponsiveDialog
      v-model="formOpen"
      :title="editingId != null ? '编辑采购单草稿' : '新建采购单'"
      width="780px"
    >
      <div class="info-banner mb-4">
        新建采购单默认生成<strong>草稿</strong>，不立即变更库存；选择商品时若供应商与单价为空，将自动带出商品档案的常用供应商与采购单价。
      </div>

      <el-form label-position="top">
        <div class="form-grid-2">
          <el-form-item label="入库仓库" required>
            <el-select v-model="form.warehouseId" placeholder="请选择入库仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="选择供应商档案（可选）">
            <el-select
              v-model="form.supplierId"
              placeholder="从启用供应商档案选择"
              filterable
              clearable
              class="w-full"
              @change="onSelectSupplierOption"
            >
              <el-option
                v-for="s in supplierOptions"
                :key="s.id"
                :label="`${s.name}（${s.code}）`"
                :value="s.id"
              >
                <div class="opt-row">
                  <span>{{ s.name }}</span>
                  <span class="opt-sub">{{ s.code }}<template v-if="s.paymentTerms"> · {{ s.paymentTerms }}</template></span>
                </div>
              </el-option>
            </el-select>
          </el-form-item>
        </div>

        <div class="form-grid-2">
          <el-form-item label="供应商名称" required>
            <el-input
              v-model="form.supplier"
              placeholder="选择档案自动填充，也支持直接输入"
              maxlength="100"
              clearable
              @input="onSupplierTextInput"
            />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="form.remark" placeholder="选填，例如紧急补货批次号" maxlength="200" />
          </el-form-item>
        </div>

        <div class="items-section">
          <div class="items-head">
            <span class="items-title">采购商品明细（{{ form.items.length }} 行）</span>
            <button type="button" class="erp-btn" @click="addItemRow">
              <Plus :size="15" />添加商品行
            </button>
          </div>

          <div class="items-list">
            <div v-for="(row, idx) in form.items" :key="row.uid" class="item-row">
              <div class="item-col-product">
                <label class="item-mini-label">商品（SKU / 名称）</label>
                <ProductSelect
                  v-model="row.productId"
                  :fallback-label="row.fallbackLabel"
                  @select="(p) => onSelectProduct(row, p)"
                />
              </div>
              <div class="item-col-num">
                <label class="item-mini-label">数量（{{ row.unit }}）</label>
                <el-input-number v-model="row.quantity" :min="0.001" :precision="3" :step="1" controls-position="right" class="w-full" />
              </div>
              <div class="item-col-num">
                <label class="item-mini-label">单价（¥）</label>
                <el-input-number v-model="row.unitPrice" :min="0" :precision="2" :step="1" controls-position="right" class="w-full" />
              </div>
              <div class="item-col-sub">
                <label class="item-mini-label">小计</label>
                <div class="item-subtotal">¥{{ formatMoney(toNumber(row.quantity) * toNumber(row.unitPrice)) }}</div>
              </div>
              <div class="item-col-del">
                <button
                  type="button"
                  class="erp-icon-btn"
                  :disabled="form.items.length <= 1"
                  aria-label="删除行"
                  @click="removeItemRow(idx)"
                >
                  <Trash2 :size="16" />
                </button>
              </div>
            </div>
          </div>

          <div class="items-summary">
            <span>共 {{ form.items.length }} 项商品</span>
            <span>采购总额：<strong class="summary-total">¥{{ formatMoney(formTotal) }}</strong></span>
          </div>
        </div>
      </el-form>

      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">取消</button>
        <button
          type="button"
          class="erp-btn erp-btn--primary"
          :disabled="formSubmitting || !canSubmitForm"
          @click="submitForm"
        >
          {{ formSubmitting ? '保存中…' : editingId != null ? '保存草稿' : '创建采购单' }}
        </button>
      </template>
    </ResponsiveDialog>

    <!-- 采购单详情弹窗 -->
    <ResponsiveDialog v-model="detailOpen" title="采购单详情" width="680px">
      <div v-loading="detailLoading" class="detail-wrap">
        <template v-if="detail">
          <div class="detail-top">
            <div>
              <div class="mono-text text-base font-semibold">{{ detail.orderNo }}</div>
              <div class="text-xs text-[var(--erp-text-3)] mt-1">
                {{ detail.supplier }} · {{ detail.warehouseName }}
              </div>
            </div>
            <el-tag :type="STATUS_META[detail.status]?.tag ?? 'info'" effect="light" round>
              {{ STATUS_META[detail.status]?.label ?? detail.status }}
            </el-tag>
          </div>

          <div class="detail-meta-grid">
            <div class="meta-box">
              <span>创建时间</span>
              <strong>{{ detail.createdAt }}</strong>
            </div>
            <div class="meta-box">
              <span>商品种类</span>
              <strong>{{ detail.items?.length ?? detail.itemCount ?? 0 }} 种</strong>
            </div>
            <div class="meta-box">
              <span>采购总额</span>
              <strong class="money-text">¥{{ formatMoney(detail.totalAmount) }}</strong>
            </div>
            <div v-if="detail.inboundAt" class="meta-box">
              <span>入库时间</span>
              <strong>{{ detail.inboundAt }}</strong>
            </div>
          </div>

          <div v-if="detail.remark" class="detail-remark">
            <span>备注：</span>{{ detail.remark }}
          </div>

          <div class="detail-items">
            <div class="items-title mb-2">采购商品明细</div>
            <div v-for="(it, i) in detail.items" :key="it.id ?? i" class="detail-item-row">
              <div>
                <div class="font-medium">{{ it.productName }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ it.sku }}</div>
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
          <Printer :size="15" />打印预览
        </button>
      </template>
    </ResponsiveDialog>

    <!-- 采购单标准打印预览弹窗 -->
    <ResponsiveDialog v-model="printOpen" title="采购单打印预览" width="820px">
      <div v-loading="printLoading" class="print-preview-wrap">
        <div v-if="printOrder" ref="printSheetRef" class="print-sheet">
          <div class="print-header">
            <div class="print-company">{{ siteStore.settings.companyName || siteStore.settings.siteName }}</div>
            <h2 class="print-doc-title">采 购 订 单</h2>
          </div>

          <div class="print-meta">
            <div class="print-meta-item">
              <span class="print-meta-label">采购单号：</span>
              <span class="print-meta-val mono-text">{{ printOrder.orderNo }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">单据状态：</span>
              <span class="print-meta-val">{{ STATUS_META[printOrder.status]?.label ?? printOrder.status }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">供应商：</span>
              <span class="print-meta-val">{{ printOrder.supplier }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">入库仓库：</span>
              <span class="print-meta-val">{{ printOrder.warehouseName }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">制单日期：</span>
              <span class="print-meta-val">{{ printOrder.createdAt }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">入库日期：</span>
              <span class="print-meta-val">{{ printOrder.inboundAt || '尚未入库' }}</span>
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
            <div class="print-sign-item">制单人：{{ printOrder.createdByName || '' }}</div>
            <div class="print-sign-item">采购审核：</div>
            <div class="print-sign-item">仓库验收：</div>
            <div class="print-sign-item">日期：</div>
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

.filter-item { min-width: 150px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }

.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.money-text { font-variant-numeric: tabular-nums; font-weight: 600; }

.row-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 4px 6px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover:not(:disabled) { background: var(--erp-primary-soft); }
.link-btn.is-success { color: #10b981; }
.link-btn.is-success:hover:not(:disabled) { background: rgba(16, 185, 129, .12); }
.link-btn.is-danger { color: #ef4444; }
.link-btn.is-danger:hover:not(:disabled) { background: rgba(239, 68, 68, .12); }
.link-btn:disabled { opacity: .45; cursor: not-allowed; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--erp-border); }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 10px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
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
.items-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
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

.detail-wrap { min-height: 120px; display: flex; flex-direction: column; gap: 14px; }
.detail-top { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; }
.detail-meta-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
.meta-box {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 4px; font-size: 13px;
}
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
  .form-grid-2, .detail-meta-grid { grid-template-columns: 1fr; }
  .item-row { grid-template-columns: 1fr; }
  .item-col-del { justify-content: flex-end; }
}
</style>
