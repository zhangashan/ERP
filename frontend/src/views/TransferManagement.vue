<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  AlertTriangle,
  ArrowRight,
  ArrowRightLeft,
  CheckCircle2,
  Eye,
  FileText,
  Plus,
  RefreshCw,
  Trash2,
  XCircle
} from 'lucide-vue-next'
import { fetchInventory } from '@/api/inventory'
import { fetchWarehouseOptions } from '@/api/lookup'
import {
  cancelTransfer,
  confirmTransfer,
  createTransfer,
  fetchTransferDetail,
  fetchTransfers,
  type TransferOrder,
  type TransferStatus
} from '@/api/transfer'
import ProductSelect from '@/components/ai/ProductSelect.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  useBreakpoint,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import type { Product, WarehouseOption } from '@/types/api'
import { formatQty, toNumber } from '@/utils/format'

const { isMobile } = useBreakpoint()

const warehouses = ref<WarehouseOption[]>([])
const list = ref<TransferOrder[]>([])
const total = ref(0)
const loading = ref(false)
const actionBusyId = ref<number | null>(null)

const filters = reactive<{
  transferNo: string
  fromWarehouseId: number | ''
  toWarehouseId: number | ''
  status: TransferStatus | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  transferNo: '',
  fromWarehouseId: '',
  toWarehouseId: '',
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

const STATUS_MAP: Record<TransferStatus, { label: string; tagType: 'info' | 'success' | 'danger' }> = {
  DRAFT: { label: '草稿', tagType: 'info' },
  COMPLETED: { label: '已调拨', tagType: 'success' },
  CANCELLED: { label: '已取消', tagType: 'danger' }
}

const kpiCards = computed(() => {
  const draftCount = list.value.filter((i) => i.status === 'DRAFT').length
  const completedCount = list.value.filter((i) => i.status === 'COMPLETED').length
  return [
    {
      key: 'total',
      label: '调拨单总数',
      value: String(total.value),
      hint: '当前筛选条件下调拨单数量',
      icon: ArrowRightLeft,
      tone: 'indigo'
    },
    {
      key: 'draft',
      label: '本页待确认草稿',
      value: String(draftCount),
      hint: '草稿状态不扣减源仓库存',
      icon: FileText,
      tone: 'amber'
    },
    {
      key: 'completed',
      label: '本页已调拨',
      value: String(completedCount),
      hint: '双仓行锁原子扣减与入库生效',
      icon: CheckCircle2,
      tone: 'emerald'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.fromWarehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.fromWarehouseId)
    chips.push({ key: 'fromWarehouseId', label: `调出仓：${wh?.name ?? filters.fromWarehouseId}` })
  }
  if (filters.toWarehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.toWarehouseId)
    chips.push({ key: 'toWarehouseId', label: `调入仓：${wh?.name ?? filters.toWarehouseId}` })
  }
  if (filters.status) {
    chips.push({ key: 'status', label: `状态：${STATUS_MAP[filters.status].label}` })
  }
  if (filters.startDate || filters.endDate) {
    chips.push({ key: 'date', label: `日期：${filters.startDate || '...'} ~ ${filters.endDate || '...'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'fromWarehouseId') filters.fromWarehouseId = ''
  else if (key === 'toWarehouseId') filters.toWarehouseId = ''
  else if (key === 'status') filters.status = ''
  else if (key === 'date') {
    filters.startDate = ''
    filters.endDate = ''
  }
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.transferNo = ''
  filters.fromWarehouseId = ''
  filters.toWarehouseId = ''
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
    const res = await fetchTransfers(filters)
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

async function loadWarehouses() {
  try {
    warehouses.value = await fetchWarehouseOptions()
  } catch {
    warehouses.value = []
  }
}

// --- 新建调拨单 ---
interface TransferFormRow {
  uid: number
  productId: number | null
  productName: string
  sku: string
  unit: string
  qty: number
}

let rowSeed = 1
const createOpen = ref(false)
const submitting = ref(false)
const stockMapLoading = ref(false)
const sourceStockMap = ref<Map<number, number>>(new Map())

const createForm = reactive<{
  fromWarehouseId: number | null
  toWarehouseId: number | null
  remark: string
  items: TransferFormRow[]
}>({
  fromWarehouseId: null,
  toWarehouseId: null,
  remark: '',
  items: []
})

function makeEmptyRow(): TransferFormRow {
  return {
    uid: rowSeed++,
    productId: null,
    productName: '',
    sku: '',
    unit: '',
    qty: 1
  }
}

function openCreate() {
  createForm.fromWarehouseId = warehouses.value[0]?.id ?? null
  createForm.toWarehouseId = warehouses.value[1]?.id ?? null
  createForm.remark = ''
  createForm.items = [makeEmptyRow()]
  createOpen.value = true
}

function addItemRow() {
  createForm.items.push(makeEmptyRow())
}

function removeItemRow(uid: number) {
  if (createForm.items.length <= 1) {
    ElMessage.warning('至少保留一条商品明细')
    return
  }
  createForm.items = createForm.items.filter((r) => r.uid !== uid)
}

function onSelectProduct(row: TransferFormRow, product: Product) {
  row.productName = product.name
  row.sku = product.sku
  row.unit = product.unit
}

async function loadSourceWarehouseStock(warehouseId: number | null) {
  sourceStockMap.value = new Map()
  if (!warehouseId) return
  stockMapLoading.value = true
  try {
    const res = await fetchInventory({ warehouseId, page: 1, pageSize: 500 })
    const map = new Map<number, number>()
    for (const item of res.list ?? []) {
      map.set(item.productId, toNumber(item.availableStock))
    }
    sourceStockMap.value = map
  } catch {
    sourceStockMap.value = new Map()
  } finally {
    stockMapLoading.value = false
  }
}

watch(
  () => createForm.fromWarehouseId,
  (val) => {
    if (createOpen.value) {
      loadSourceWarehouseStock(val)
    }
  }
)

const isSameWarehouse = computed(
  () =>
    createForm.fromWarehouseId != null &&
    createForm.toWarehouseId != null &&
    createForm.fromWarehouseId === createForm.toWarehouseId
)

function getAvailableStock(productId: number | null): number | null {
  if (productId == null || !createForm.fromWarehouseId) return null
  return sourceStockMap.value.get(productId) ?? 0
}

function isRowInsufficient(row: TransferFormRow): boolean {
  const avail = getAvailableStock(row.productId)
  if (avail === null) return false
  return Number(row.qty || 0) > avail
}

const totalDraftQty = computed(() =>
  createForm.items.reduce((sum, r) => sum + (r.productId ? Number(r.qty || 0) : 0), 0)
)

async function handleCreateSubmit() {
  if (!createForm.fromWarehouseId) {
    ElMessage.warning('请选择调出仓库')
    return
  }
  if (!createForm.toWarehouseId) {
    ElMessage.warning('请选择调入仓库')
    return
  }
  if (isSameWarehouse.value) {
    ElMessage.warning('调出仓库与调入仓库不能相同')
    return
  }
  const validItems = createForm.items.filter((r) => r.productId != null)
  if (!validItems.length) {
    ElMessage.warning('请至少选择一条调拨商品明细')
    return
  }
  const seen = new Set<number>()
  for (const r of validItems) {
    if (seen.has(r.productId!)) {
      ElMessage.warning(`商品「${r.productName || r.productId}」重复，请合并数量`)
      return
    }
    seen.add(r.productId!)
    if (!Number.isFinite(r.qty) || r.qty <= 0) {
      ElMessage.warning('调拨数量必须大于 0')
      return
    }
  }

  submitting.value = true
  try {
    await createTransfer({
      fromWarehouseId: createForm.fromWarehouseId,
      toWarehouseId: createForm.toWarehouseId,
      remark: createForm.remark.trim() || undefined,
      items: validItems.map((r) => ({
        productId: r.productId!,
        qty: Number(r.qty)
      }))
    })
    ElMessage.success('调拨草稿单已创建')
    createOpen.value = false
    filters.page = 1
    await loadList()
  } finally {
    submitting.value = false
  }
}

// --- 确认调拨 / 取消 ---
async function handleConfirm(row: TransferOrder) {
  try {
    await ElMessageBox.confirm(
      `确认执行调拨单「${row.transferNo}」吗？确认后将扣减「${row.fromWarehouseName}」库存并同步增加「${row.toWarehouseName}」库存。`,
      '确认调拨',
      { confirmButtonText: '确认调拨', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  actionBusyId.value = row.id
  try {
    await confirmTransfer(row.id)
    ElMessage.success('调拨已确认生效')
    await loadList()
    if (detailOpen.value && detailData.value?.id === row.id) {
      await openDetail(row)
    }
  } finally {
    actionBusyId.value = null
  }
}

async function handleCancel(row: TransferOrder) {
  try {
    await ElMessageBox.confirm(`确认取消调拨单「${row.transferNo}」吗？取消后将无法恢复。`, '取消调拨', {
      confirmButtonText: '确认取消',
      cancelButtonText: '返回',
      type: 'warning'
    })
  } catch {
    return
  }
  actionBusyId.value = row.id
  try {
    await cancelTransfer(row.id)
    ElMessage.success('调拨单已取消')
    await loadList()
    if (detailOpen.value && detailData.value?.id === row.id) {
      await openDetail(row)
    }
  } finally {
    actionBusyId.value = null
  }
}

// --- 详情弹窗 ---
const detailOpen = ref(false)
const detailLoading = ref(false)
const detailData = ref<TransferOrder | null>(null)

async function openDetail(row: TransferOrder) {
  detailOpen.value = true
  detailLoading.value = true
  detailData.value = row
  try {
    detailData.value = await fetchTransferDetail(row.id)
  } finally {
    detailLoading.value = false
  }
}

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建调拨单',
    icon: Plus,
    type: 'primary',
    permission: 'transfer:create',
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    loading: loading.value,
    onClick: loadList
  }
])

onMounted(async () => {
  await loadWarehouses()
  await loadList()
})
</script>

<template>
  <div class="transfer-page">
    <div class="kpi-grid">
      <div v-for="card in kpiCards" :key="card.key" class="erp-card kpi-card">
        <div class="kpi-icon" :class="`kpi-icon--${card.tone}`">
          <component :is="card.icon" :size="20" />
        </div>
        <div class="kpi-body">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-hint">{{ card.hint }}</div>
        </div>
      </div>
    </div>

    <div class="erp-card panel">
      <MobileFilterBar
        v-model="filters.transferNo"
        placeholder="搜索调拨单号（如 TRF...）"
        title="筛选调拨单"
        :chips="filterChips"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <el-select
            v-model="filters.fromWarehouseId"
            placeholder="调出仓库"
            clearable
            :style="{ width: mobile ? '100%' : '160px' }"
          >
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
          <el-select
            v-model="filters.toWarehouseId"
            placeholder="调入仓库"
            clearable
            :style="{ width: mobile ? '100%' : '160px' }"
          >
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
          <el-select
            v-model="filters.status"
            placeholder="单据状态"
            clearable
            :style="{ width: mobile ? '100%' : '140px' }"
          >
            <el-option label="草稿" value="DRAFT" />
            <el-option label="已调拨" value="COMPLETED" />
            <el-option label="已取消" value="CANCELLED" />
          </el-select>
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            :style="{ width: mobile ? '100%' : '240px' }"
          />
        </template>
        <template #extra>
          <button
            v-permission="'transfer:create'"
            type="button"
            class="erp-btn erp-btn--primary"
            @click="openCreate"
          >
            <Plus :size="16" />
            <span>新建调拨单</span>
          </button>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无仓库调拨记录"
        @change="loadList"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe>
            <el-table-column prop="transferNo" label="调拨单号" min-width="175" fixed="left">
              <template #default="{ row }">
                <span class="mono-no">{{ row.transferNo }}</span>
              </template>
            </el-table-column>
            <el-table-column label="调拨路径" min-width="220">
              <template #default="{ row }">
                <div class="route-cell">
                  <span class="wh-tag">{{ row.fromWarehouseName }}</span>
                  <ArrowRight :size="14" class="route-arrow" />
                  <span class="wh-tag wh-tag--to">{{ row.toWarehouseName }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="STATUS_MAP[row.status as TransferStatus]?.tagType ?? 'info'" size="small">
                  {{ STATUS_MAP[row.status as TransferStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="明细项 / 总数" width="150" align="right">
              <template #default="{ row }">
                <span>{{ row.itemCount ?? '-' }} 项</span>
                <span v-if="row.totalQty != null" class="text-muted"> / {{ formatQty(row.totalQty) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="operatorName" label="操作人" width="110">
              <template #default="{ row }">{{ row.operatorName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="170" />
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.remark || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="210" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <button type="button" class="erp-btn erp-btn--ghost erp-btn--sm" @click="openDetail(row)">
                    <Eye :size="14" />
                    <span>详情</span>
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="'transfer:confirm'"
                    type="button"
                    class="erp-btn erp-btn--primary erp-btn--sm"
                    :disabled="actionBusyId === row.id"
                    @click="handleConfirm(row)"
                  >
                    <CheckCircle2 :size="14" />
                    <span>确认</span>
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="'transfer:cancel'"
                    type="button"
                    class="erp-btn erp-btn--danger erp-btn--sm"
                    :disabled="actionBusyId === row.id"
                    @click="handleCancel(row)"
                  >
                    <XCircle :size="14" />
                    <span>取消</span>
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-no">{{ row.transferNo }}</span>
            <el-tag :type="STATUS_MAP[row.status as TransferStatus]?.tagType ?? 'info'" size="small">
              {{ STATUS_MAP[row.status as TransferStatus]?.label ?? row.status }}
            </el-tag>
          </div>
          <div class="m-route">
            <span class="wh-tag">{{ row.fromWarehouseName }}</span>
            <ArrowRight :size="14" class="route-arrow" />
            <span class="wh-tag wh-tag--to">{{ row.toWarehouseName }}</span>
          </div>
          <div class="m-meta-grid">
            <div><span class="m-label">商品项数：</span>{{ row.itemCount ?? '-' }} 项</div>
            <div><span class="m-label">调拨总数：</span>{{ row.totalQty != null ? formatQty(row.totalQty) : '-' }}</div>
            <div><span class="m-label">操作人：</span>{{ row.operatorName || '-' }}</div>
            <div><span class="m-label">时间：</span>{{ row.createdAt }}</div>
          </div>
          <div v-if="row.remark" class="m-remark">备注：{{ row.remark }}</div>
          <div class="m-card-actions">
            <button type="button" class="erp-btn erp-btn--ghost erp-tap" @click="openDetail(row)">
              <Eye :size="15" />
              <span>详情</span>
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="'transfer:confirm'"
              type="button"
              class="erp-btn erp-btn--primary erp-tap"
              :disabled="actionBusyId === row.id"
              @click="handleConfirm(row)"
            >
              <CheckCircle2 :size="15" />
              <span>确认调拨</span>
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="'transfer:cancel'"
              type="button"
              class="erp-btn erp-btn--danger erp-tap"
              :disabled="actionBusyId === row.id"
              @click="handleCancel(row)"
            >
              <XCircle :size="15" />
              <span>取消</span>
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </div>

    <MobileBottomActionBar :actions="bottomActions" :show-on-desktop="false" />

    <!-- 新建调拨单弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="新建仓库调拨单"
      width="760px"
      confirm-text="保存草稿"
      :loading="submitting"
      :confirm-disabled="isSameWarehouse"
      @confirm="handleCreateSubmit"
    >
      <el-form label-position="top">
        <div class="form-grid-2">
          <el-form-item label="调出仓库（源仓）" required>
            <el-select v-model="createForm.fromWarehouseId" placeholder="请选择调出仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="调入仓库（目标仓）" required>
            <el-select v-model="createForm.toWarehouseId" placeholder="请选择调入仓库" class="w-full">
              <el-option
                v-for="w in warehouses"
                :key="w.id"
                :label="w.name"
                :value="w.id"
                :disabled="w.id === createForm.fromWarehouseId"
              />
            </el-select>
          </el-form-item>
        </div>

        <div v-if="isSameWarehouse" class="warn-banner">
          <AlertTriangle :size="16" />
          <span>调出仓库与调入仓库不能相同，请重新选择。</span>
        </div>

        <div class="items-section">
          <div class="items-head">
            <span class="items-title">
              调拨商品明细
              <small v-if="stockMapLoading" class="text-muted">（正在加载源仓可用库存...）</small>
            </span>
            <button type="button" class="erp-btn erp-btn--ghost erp-btn--sm erp-tap" @click="addItemRow">
              <Plus :size="14" />
              <span>添加商品</span>
            </button>
          </div>

          <div class="items-list">
            <div
              v-for="(row, idx) in createForm.items"
              :key="row.uid"
              class="item-row"
              :class="{ 'is-warn': isRowInsufficient(row) }"
            >
              <div class="item-idx">{{ idx + 1 }}</div>
              <div class="item-prod">
                <ProductSelect
                  v-model="row.productId"
                  placeholder="搜索商品名称或 SKU"
                  @select="(p) => onSelectProduct(row, p)"
                />
                <div v-if="row.productId" class="item-stock-hint">
                  <span>源仓可用库存：</span>
                  <strong :class="isRowInsufficient(row) ? 'text-danger' : 'text-ok'">
                    {{ formatQty(getAvailableStock(row.productId)) }} {{ row.unit }}
                  </strong>
                  <span v-if="isRowInsufficient(row)" class="text-danger">（超过可用库存，确认调拨时将被拦截）</span>
                </div>
              </div>
              <div class="item-qty">
                <el-input-number
                  v-model="row.qty"
                  :min="0.001"
                  :precision="3"
                  :step="1"
                  controls-position="right"
                  class="w-full"
                />
              </div>
              <button
                type="button"
                class="erp-btn erp-btn--ghost erp-btn--sm item-del erp-tap"
                title="移除"
                @click="removeItemRow(row.uid)"
              >
                <Trash2 :size="15" />
              </button>
            </div>
          </div>

          <div class="items-summary">
            <span>共 {{ createForm.items.filter((r) => r.productId).length }} 项商品</span>
            <span>合计调拨数量：<strong>{{ formatQty(totalDraftQty) }}</strong></span>
          </div>
        </div>

        <el-form-item label="备注">
          <el-input
            v-model="createForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="填写调拨原因或交接说明（选填）"
          />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 详情弹窗 -->
    <ResponsiveDialog v-model="detailOpen" title="调拨单详情" width="700px" :show-footer="false">
      <div v-loading="detailLoading" class="detail-wrap">
        <template v-if="detailData">
          <div class="detail-meta">
            <div class="meta-item">
              <span class="meta-label">调拨单号</span>
              <span class="meta-val mono-no">{{ detailData.transferNo }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">单据状态</span>
              <el-tag :type="STATUS_MAP[detailData.status]?.tagType ?? 'info'" size="small">
                {{ STATUS_MAP[detailData.status]?.label ?? detailData.status }}
              </el-tag>
            </div>
            <div class="meta-item">
              <span class="meta-label">调出仓库</span>
              <span class="meta-val">{{ detailData.fromWarehouseName }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">调入仓库</span>
              <span class="meta-val">{{ detailData.toWarehouseName }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">操作人</span>
              <span class="meta-val">{{ detailData.operatorName || '-' }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">创建时间</span>
              <span class="meta-val">{{ detailData.createdAt }}</span>
            </div>
            <div v-if="detailData.confirmedAt" class="meta-item">
              <span class="meta-label">确认时间</span>
              <span class="meta-val">{{ detailData.confirmedAt }}</span>
            </div>
            <div class="meta-item meta-item--full">
              <span class="meta-label">备注</span>
              <span class="meta-val">{{ detailData.remark || '-' }}</span>
            </div>
          </div>

          <div class="detail-section-title">调拨商品明细</div>
          <el-table v-if="!isMobile" :data="detailData.items ?? []" border size="small">
            <el-table-column prop="sku" label="SKU" width="130" />
            <el-table-column prop="productName" label="商品名称" min-width="160" />
            <el-table-column prop="unit" label="单位" width="70" align="center" />
            <el-table-column label="调拨数量" width="120" align="right">
              <template #default="{ row }">{{ formatQty(row.qty) }}</template>
            </el-table-column>
            <el-table-column v-if="detailData.status === 'DRAFT'" label="源仓可用库存" width="130" align="right">
              <template #default="{ row }">
                {{ row.availableStock != null ? formatQty(row.availableStock) : '-' }}
              </template>
            </el-table-column>
          </el-table>
          <div v-else class="detail-mobile-items">
            <div v-for="item in detailData.items ?? []" :key="item.id" class="detail-m-item">
              <div class="detail-m-head">
                <strong>{{ item.productName }}</strong>
                <span class="text-muted">{{ item.sku }}</span>
              </div>
              <div class="detail-m-nums">
                <span>调拨：<strong>{{ formatQty(item.qty) }} {{ item.unit }}</strong></span>
                <span v-if="detailData.status === 'DRAFT' && item.availableStock != null" class="text-muted">
                  源仓可用：{{ formatQty(item.availableStock) }}
                </span>
              </div>
            </div>
          </div>

          <div v-if="detailData.status === 'DRAFT'" class="detail-actions">
            <button
              v-permission="'transfer:confirm'"
              type="button"
              class="erp-btn erp-btn--primary erp-tap"
              :disabled="actionBusyId === detailData.id"
              @click="handleConfirm(detailData)"
            >
              <CheckCircle2 :size="16" />
              <span>确认调拨</span>
            </button>
            <button
              v-permission="'transfer:cancel'"
              type="button"
              class="erp-btn erp-btn--danger erp-tap"
              :disabled="actionBusyId === detailData.id"
              @click="handleCancel(detailData)"
            >
              <XCircle :size="16" />
              <span>取消调拨</span>
            </button>
          </div>
        </template>
      </div>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.transfer-page { display: flex; flex-direction: column; gap: 16px; }
.kpi-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.kpi-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; }
.kpi-icon {
  width: 44px; height: 44px; border-radius: 12px; flex-shrink: 0;
  display: flex; align-items: center; justify-content: center;
}
.kpi-icon--indigo { background: rgba(99, 102, 241, .12); color: #6366f1; }
.kpi-icon--amber { background: rgba(245, 158, 11, .12); color: #d97706; }
.kpi-icon--emerald { background: rgba(16, 185, 129, .12); color: #10b981; }
.kpi-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.kpi-label { font-size: 12px; color: var(--erp-text-2); }
.kpi-value { font-size: 22px; font-weight: 700; color: var(--erp-text); line-height: 1.2; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 16px; }
.mono-no { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-weight: 600; color: var(--erp-text); }
.route-cell, .m-route { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.m-route { margin-top: 8px; }
.wh-tag {
  font-size: 12px; padding: 2px 8px; border-radius: 6px;
  background: var(--erp-surface-2); color: var(--erp-text); font-weight: 500;
}
.wh-tag--to { background: rgba(99, 102, 241, .1); color: #4f46e5; }
.route-arrow { color: var(--erp-text-3); flex-shrink: 0; }
.text-muted { color: var(--erp-text-3); }
.text-danger { color: #ef4444; }
.text-ok { color: #10b981; }
.row-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.m-meta-grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 10px;
  margin-top: 10px; font-size: 13px; color: var(--erp-text);
}
.m-label { color: var(--erp-text-3); }
.m-remark { margin-top: 8px; font-size: 12px; color: var(--erp-text-2); }
.m-card-actions {
  display: flex; gap: 8px; margin-top: 12px; padding-top: 12px;
  border-top: 1px solid var(--erp-border);
}
.m-card-actions .erp-btn { flex: 1; }

.form-grid-2 { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.warn-banner {
  display: flex; align-items: center; gap: 8px; padding: 10px 12px; margin-bottom: 14px;
  border-radius: 10px; background: rgba(239, 68, 68, .08); color: #dc2626; font-size: 13px;
}
.items-section {
  display: flex; flex-direction: column; gap: 10px; padding: 12px; margin-bottom: 14px;
  border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.items-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.items-title { font-size: 14px; font-weight: 600; color: var(--erp-text); }
.items-list { display: flex; flex-direction: column; gap: 10px; }
.item-row {
  display: grid; grid-template-columns: 28px minmax(0, 1fr) 140px auto; gap: 10px; align-items: start;
  padding: 10px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.item-row.is-warn { border-color: rgba(239, 68, 68, .45); background: rgba(239, 68, 68, .04); }
.item-idx {
  width: 24px; height: 24px; margin-top: 4px; border-radius: 999px; background: var(--erp-surface-2);
  display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; color: var(--erp-text-2);
}
.item-prod { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.item-stock-hint { font-size: 12px; color: var(--erp-text-2); }
.items-summary {
  display: flex; align-items: center; justify-content: space-between; font-size: 13px;
  color: var(--erp-text-2); padding-top: 6px; border-top: 1px dashed var(--erp-border);
}

.detail-wrap { display: flex; flex-direction: column; gap: 16px; }
.detail-meta { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px 16px; }
.meta-item { display: flex; flex-direction: column; gap: 2px; }
.meta-item--full { grid-column: 1 / -1; }
.meta-label { font-size: 12px; color: var(--erp-text-3); }
.meta-val { font-size: 13px; color: var(--erp-text); font-weight: 500; }
.detail-section-title { font-size: 14px; font-weight: 600; color: var(--erp-text); }
.detail-mobile-items { display: flex; flex-direction: column; gap: 8px; }
.detail-m-item {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 4px; font-size: 13px;
}
.detail-m-head, .detail-m-nums { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.detail-actions { display: flex; gap: 10px; justify-content: flex-end; padding-top: 8px; border-top: 1px solid var(--erp-border); }

@media (max-width: 767px) {
  .kpi-grid, .form-grid-2, .detail-meta { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
  .item-row { grid-template-columns: 24px 1fr auto; }
  .item-qty { grid-column: 2 / 4; }
  .detail-actions .erp-btn { flex: 1; }
}
</style>
