<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  AlertTriangle,
  CheckCircle2,
  ClipboardCheck,
  Download,
  Eye,
  FileText,
  Plus,
  RefreshCw,
  Trash2,
  XCircle
} from 'lucide-vue-next'
import { fetchWarehouseOptions } from '@/api/lookup'
import {
  auditStocktake,
  cancelStocktake,
  createStocktake,
  fetchStocktakeDetail,
  fetchStocktakes,
  fetchWarehouseStocktakeItems,
  type StocktakeOrder,
  type StocktakeStatus
} from '@/api/stocktake'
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
const list = ref<StocktakeOrder[]>([])
const total = ref(0)
const loading = ref(false)
const actionBusyId = ref<number | null>(null)

const filters = reactive<{
  stocktakeNo: string
  warehouseId: number | ''
  status: StocktakeStatus | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  stocktakeNo: '',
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

const STATUS_MAP: Record<StocktakeStatus, { label: string; tagType: 'info' | 'success' | 'danger' }> = {
  DRAFT: { label: '草稿待审', tagType: 'info' },
  AUDITED: { label: '已审核过账', tagType: 'success' },
  CANCELLED: { label: '已取消', tagType: 'danger' }
}

const kpiCards = computed(() => {
  const draftCount = list.value.filter((i) => i.status === 'DRAFT').length
  const auditedCount = list.value.filter((i) => i.status === 'AUDITED').length
  return [
    {
      key: 'total',
      label: '盘点单总数',
      value: String(total.value),
      hint: '当前筛选条件下盘点单数量',
      icon: ClipboardCheck,
      tone: 'indigo'
    },
    {
      key: 'draft',
      label: '本页待审核',
      value: String(draftCount),
      hint: '草稿态尚未调整账面库存',
      icon: FileText,
      tone: 'amber'
    },
    {
      key: 'audited',
      label: '本页已过账',
      value: String(auditedCount),
      hint: '盘盈/盘亏已自动写入 ADJUST 流水',
      icon: CheckCircle2,
      tone: 'emerald'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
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
  if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'status') filters.status = ''
  else if (key === 'date') {
    filters.startDate = ''
    filters.endDate = ''
  }
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.stocktakeNo = ''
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
    const res = await fetchStocktakes(filters)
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

// --- 新建盘点单 ---
interface StocktakeFormRow {
  uid: number
  productId: number | null
  sku: string
  productName: string
  unit: string
  bookQty: number
  lockedStock: number
  actualQty: number
}

let rowSeed = 1
const createOpen = ref(false)
const submitting = ref(false)
const loadingBook = ref(false)

const createForm = reactive<{
  warehouseId: number | null
  remark: string
  items: StocktakeFormRow[]
}>({
  warehouseId: null,
  remark: '',
  items: []
})

function openCreate() {
  createForm.warehouseId = warehouses.value[0]?.id ?? null
  createForm.remark = ''
  createForm.items = []
  createOpen.value = true
}

function onWarehouseChange() {
  createForm.items = []
}

async function handleLoadWarehouseItems() {
  if (!createForm.warehouseId) {
    ElMessage.warning('请先选择盘点仓库')
    return
  }
  loadingBook.value = true
  try {
    const items = await fetchWarehouseStocktakeItems(createForm.warehouseId)
    if (!items.length) {
      ElMessage.info('该仓库当前暂无在库商品，可手动添加商品行')
      createForm.items = []
      return
    }
    createForm.items = items.map((it) => {
      const book = toNumber(it.totalStock ?? it.bookQty)
      return {
        uid: rowSeed++,
        productId: it.productId,
        sku: it.sku,
        productName: it.productName ?? it.name ?? `商品 #${it.productId}`,
        unit: it.unit,
        bookQty: book,
        lockedStock: toNumber(it.lockedStock),
        actualQty: book
      }
    })
    ElMessage.success(`已载入 ${createForm.items.length} 条在库商品账面库存`)
  } finally {
    loadingBook.value = false
  }
}

function addManualRow() {
  createForm.items.push({
    uid: rowSeed++,
    productId: null,
    sku: '',
    productName: '',
    unit: '',
    bookQty: 0,
    lockedStock: 0,
    actualQty: 0
  })
}

function removeRow(uid: number) {
  createForm.items = createForm.items.filter((r) => r.uid !== uid)
}

function onSelectManualProduct(row: StocktakeFormRow, product: Product) {
  row.sku = product.sku
  row.productName = product.name
  row.unit = product.unit
}

function calcDiff(row: StocktakeFormRow): number {
  return Number((Number(row.actualQty || 0) - Number(row.bookQty || 0)).toFixed(3))
}

function formatDiff(diff: number): string {
  if (diff > 0) return `+${diff.toFixed(3)}`
  return diff.toFixed(3)
}

const diffStats = computed(() => {
  let surplusCount = 0
  let shortageCount = 0
  let belowLockedCount = 0
  for (const r of createForm.items) {
    if (r.productId == null) continue
    const d = calcDiff(r)
    if (d > 0) surplusCount++
    else if (d < 0) shortageCount++
    if (Number(r.actualQty || 0) < r.lockedStock) belowLockedCount++
  }
  return { surplusCount, shortageCount, belowLockedCount }
})

async function handleCreateSubmit() {
  if (!createForm.warehouseId) {
    ElMessage.warning('请选择盘点仓库')
    return
  }
  const validItems = createForm.items.filter((r) => r.productId != null)
  if (!validItems.length) {
    ElMessage.warning('请先一键载入账面库存或手动添加盘点商品')
    return
  }
  const seen = new Set<number>()
  for (const r of validItems) {
    if (seen.has(r.productId!)) {
      ElMessage.warning(`商品「${r.productName || r.productId}」重复，请检查明细`)
      return
    }
    seen.add(r.productId!)
    if (!Number.isFinite(r.actualQty) || r.actualQty < 0) {
      ElMessage.warning('实盘数量不能小于 0')
      return
    }
  }

  submitting.value = true
  try {
    await createStocktake({
      warehouseId: createForm.warehouseId,
      remark: createForm.remark.trim() || undefined,
      items: validItems.map((r) => ({
        productId: r.productId!,
        actualQty: Number(r.actualQty)
      }))
    })
    ElMessage.success('盘点草稿单已保存')
    createOpen.value = false
    filters.page = 1
    await loadList()
  } finally {
    submitting.value = false
  }
}

// --- 审核过账 / 取消 ---
async function handleAudit(row: StocktakeOrder) {
  try {
    await ElMessageBox.confirm(
      `确认审核过账盘点单「${row.stocktakeNo}」吗？过账后系统将按盘盈/盘亏差异自动调整「${row.warehouseName}」账面库存并写入 ADJUST 流水。`,
      '审核过账',
      { confirmButtonText: '确认过账', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  actionBusyId.value = row.id
  try {
    await auditStocktake(row.id)
    ElMessage.success('盘点单已审核过账，库存已调整')
    await loadList()
    if (detailOpen.value && detailData.value?.id === row.id) {
      await openDetail(row)
    }
  } finally {
    actionBusyId.value = null
  }
}

async function handleCancel(row: StocktakeOrder) {
  try {
    await ElMessageBox.confirm(`确认取消盘点单「${row.stocktakeNo}」吗？`, '取消盘点', {
      confirmButtonText: '确认取消',
      cancelButtonText: '返回',
      type: 'warning'
    })
  } catch {
    return
  }
  actionBusyId.value = row.id
  try {
    await cancelStocktake(row.id)
    ElMessage.success('盘点单已取消')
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
const detailData = ref<StocktakeOrder | null>(null)

async function openDetail(row: StocktakeOrder) {
  detailOpen.value = true
  detailLoading.value = true
  detailData.value = row
  try {
    detailData.value = await fetchStocktakeDetail(row.id)
  } finally {
    detailLoading.value = false
  }
}

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建盘点单',
    icon: Plus,
    type: 'primary',
    permission: 'stocktake:create',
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
  <div class="stocktake-page">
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
        v-model="filters.stocktakeNo"
        placeholder="搜索盘点单号（如 STK...）"
        title="筛选盘点单"
        :chips="filterChips"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <el-select
            v-model="filters.warehouseId"
            placeholder="盘点仓库"
            clearable
            :style="{ width: mobile ? '100%' : '160px' }"
          >
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
          <el-select
            v-model="filters.status"
            placeholder="单据状态"
            clearable
            :style="{ width: mobile ? '100%' : '150px' }"
          >
            <el-option label="草稿待审" value="DRAFT" />
            <el-option label="已审核过账" value="AUDITED" />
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
            v-permission="'stocktake:create'"
            type="button"
            class="erp-btn erp-btn--primary"
            @click="openCreate"
          >
            <Plus :size="16" />
            <span>新建盘点单</span>
          </button>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无库存盘点记录"
        @change="loadList"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe>
            <el-table-column prop="stocktakeNo" label="盘点单号" min-width="175" fixed="left">
              <template #default="{ row }">
                <span class="mono-no">{{ row.stocktakeNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="盘点仓库" min-width="130" />
            <el-table-column label="状态" width="115" align="center">
              <template #default="{ row }">
                <el-tag :type="STATUS_MAP[row.status as StocktakeStatus]?.tagType ?? 'info'" size="small">
                  {{ STATUS_MAP[row.status as StocktakeStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="盘点项 / 差异项" width="140" align="center">
              <template #default="{ row }">
                <span>{{ row.itemCount ?? '-' }}</span>
                <span v-if="row.diffItemCount != null" class="text-muted"> / </span>
                <span
                  v-if="row.diffItemCount != null"
                  :class="row.diffItemCount > 0 ? 'text-warn' : 'text-muted'"
                >
                  {{ row.diffItemCount }} 差异
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="operatorName" label="盘点人" width="105">
              <template #default="{ row }">{{ row.operatorName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="auditedAt" label="审核时间" width="165">
              <template #default="{ row }">{{ row.auditedAt || '-' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="165" />
            <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.remark || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="225" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <button type="button" class="erp-btn erp-btn--ghost erp-btn--sm" @click="openDetail(row)">
                    <Eye :size="14" />
                    <span>详情</span>
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="'stocktake:audit'"
                    type="button"
                    class="erp-btn erp-btn--primary erp-btn--sm"
                    :disabled="actionBusyId === row.id"
                    @click="handleAudit(row)"
                  >
                    <CheckCircle2 :size="14" />
                    <span>审核过账</span>
                  </button>
                  <button
                    v-if="row.status === 'DRAFT'"
                    v-permission="'stocktake:cancel'"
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
            <span class="mono-no">{{ row.stocktakeNo }}</span>
            <el-tag :type="STATUS_MAP[row.status as StocktakeStatus]?.tagType ?? 'info'" size="small">
              {{ STATUS_MAP[row.status as StocktakeStatus]?.label ?? row.status }}
            </el-tag>
          </div>
          <div class="m-meta-grid">
            <div><span class="m-label">仓库：</span>{{ row.warehouseName }}</div>
            <div><span class="m-label">盘点项：</span>{{ row.itemCount ?? '-' }} 项</div>
            <div><span class="m-label">盘点人：</span>{{ row.operatorName || '-' }}</div>
            <div><span class="m-label">创建：</span>{{ row.createdAt }}</div>
          </div>
          <div v-if="row.remark" class="m-remark">备注：{{ row.remark }}</div>
          <div class="m-card-actions">
            <button type="button" class="erp-btn erp-btn--ghost erp-tap" @click="openDetail(row)">
              <Eye :size="15" />
              <span>详情</span>
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="'stocktake:audit'"
              type="button"
              class="erp-btn erp-btn--primary erp-tap"
              :disabled="actionBusyId === row.id"
              @click="handleAudit(row)"
            >
              <CheckCircle2 :size="15" />
              <span>审核过账</span>
            </button>
            <button
              v-if="row.status === 'DRAFT'"
              v-permission="'stocktake:cancel'"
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

    <!-- 新建盘点单弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="新建库存盘点单"
      width="860px"
      confirm-text="保存盘点草稿"
      :loading="submitting"
      @confirm="handleCreateSubmit"
    >
      <el-form label-position="top">
        <div class="wh-bar">
          <el-form-item label="盘点仓库" required class="wh-select-item">
            <el-select
              v-model="createForm.warehouseId"
              placeholder="请选择要盘点的仓库"
              class="w-full"
              @change="onWarehouseChange"
            >
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <div class="wh-bar-btns">
            <button
              type="button"
              class="erp-btn erp-btn--primary erp-tap"
              :disabled="!createForm.warehouseId || loadingBook"
              @click="handleLoadWarehouseItems"
            >
              <Download :size="15" />
              <span>{{ loadingBook ? '载入中...' : '一键载入账面库存' }}</span>
            </button>
            <button type="button" class="erp-btn erp-btn--ghost erp-tap" @click="addManualRow">
              <Plus :size="15" />
              <span>手动加行</span>
            </button>
          </div>
        </div>

        <div v-if="diffStats.belowLockedCount > 0" class="warn-banner">
          <AlertTriangle :size="16" />
          <span>有 {{ diffStats.belowLockedCount }} 项商品实盘数量低于锁定库存，审核过账时将被系统拦截（40907）。</span>
        </div>

        <div class="items-section">
          <div class="items-head">
            <span class="items-title">盘点明细（自动计算 差异 = 实盘 - 账面）</span>
            <div class="diff-badges">
              <span class="badge-surplus">盘盈 {{ diffStats.surplusCount }} 项</span>
              <span class="badge-shortage">盘亏 {{ diffStats.shortageCount }} 项</span>
            </div>
          </div>

          <div v-if="!createForm.items.length" class="empty-box">
            请点击上方「一键载入账面库存」自动填充该仓在库商品，或点击「手动加行」添加盘点商品。
          </div>

          <div v-else class="items-list">
            <div
              v-for="(row, idx) in createForm.items"
              :key="row.uid"
              class="st-row"
              :class="{
                'is-surplus': calcDiff(row) > 0,
                'is-shortage': calcDiff(row) < 0,
                'is-invalid': row.productId != null && Number(row.actualQty || 0) < row.lockedStock
              }"
            >
              <div class="st-idx">{{ idx + 1 }}</div>
              <div class="st-prod">
                <template v-if="row.sku">
                  <div class="st-name">{{ row.productName }}</div>
                  <div class="st-sub">
                    <span>{{ row.sku }}</span>
                    <span>· 账面 {{ formatQty(row.bookQty) }} {{ row.unit }}</span>
                    <span v-if="row.lockedStock > 0" class="text-warn">· 锁定 {{ formatQty(row.lockedStock) }}</span>
                  </div>
                </template>
                <ProductSelect
                  v-else
                  v-model="row.productId"
                  placeholder="搜索商品名称或 SKU"
                  @select="(p) => onSelectManualProduct(row, p)"
                />
              </div>
              <div class="st-actual">
                <span class="st-field-label">实盘数量</span>
                <el-input-number
                  v-model="row.actualQty"
                  :min="0"
                  :precision="3"
                  :step="1"
                  controls-position="right"
                  class="w-full"
                />
              </div>
              <div class="st-diff">
                <span class="st-field-label">损溢差异</span>
                <strong
                  :class="
                    calcDiff(row) > 0 ? 'text-ok' : calcDiff(row) < 0 ? 'text-danger' : 'text-muted'
                  "
                >
                  {{ formatDiff(calcDiff(row)) }}
                </strong>
              </div>
              <button
                type="button"
                class="erp-btn erp-btn--ghost erp-btn--sm erp-tap"
                title="移除"
                @click="removeRow(row.uid)"
              >
                <Trash2 :size="15" />
              </button>
            </div>
          </div>
        </div>

        <el-form-item label="盘点备注">
          <el-input
            v-model="createForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="例如：2026年12月月末盘点（选填）"
          />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 盘点单详情弹窗 -->
    <ResponsiveDialog v-model="detailOpen" title="盘点单详情" width="780px" :show-footer="false">
      <div v-loading="detailLoading" class="detail-wrap">
        <template v-if="detailData">
          <div class="detail-meta">
            <div class="meta-item">
              <span class="meta-label">盘点单号</span>
              <span class="meta-val mono-no">{{ detailData.stocktakeNo }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">单据状态</span>
              <el-tag :type="STATUS_MAP[detailData.status]?.tagType ?? 'info'" size="small">
                {{ STATUS_MAP[detailData.status]?.label ?? detailData.status }}
              </el-tag>
            </div>
            <div class="meta-item">
              <span class="meta-label">盘点仓库</span>
              <span class="meta-val">{{ detailData.warehouseName }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">盘点人</span>
              <span class="meta-val">{{ detailData.operatorName || '-' }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">创建时间</span>
              <span class="meta-val">{{ detailData.createdAt }}</span>
            </div>
            <div class="meta-item">
              <span class="meta-label">审核时间</span>
              <span class="meta-val">{{ detailData.auditedAt || '-' }}</span>
            </div>
            <div class="meta-item meta-item--full">
              <span class="meta-label">备注</span>
              <span class="meta-val">{{ detailData.remark || '-' }}</span>
            </div>
          </div>

          <div class="detail-section-title">盘点明细与损溢差异</div>
          <el-table v-if="!isMobile" :data="detailData.items ?? []" border size="small">
            <el-table-column prop="sku" label="SKU" width="125" />
            <el-table-column prop="productName" label="商品名称" min-width="150" />
            <el-table-column prop="unit" label="单位" width="65" align="center" />
            <el-table-column label="账面库存" width="110" align="right">
              <template #default="{ row }">{{ formatQty(row.bookQty) }}</template>
            </el-table-column>
            <el-table-column label="实盘数量" width="110" align="right">
              <template #default="{ row }">{{ formatQty(row.actualQty) }}</template>
            </el-table-column>
            <el-table-column label="损溢差异" width="115" align="right">
              <template #default="{ row }">
                <strong
                  :class="
                    toNumber(row.diffQty) > 0
                      ? 'text-ok'
                      : toNumber(row.diffQty) < 0
                        ? 'text-danger'
                        : 'text-muted'
                  "
                >
                  {{ formatDiff(toNumber(row.diffQty)) }}
                </strong>
              </template>
            </el-table-column>
          </el-table>
          <div v-else class="detail-mobile-items">
            <div v-for="item in detailData.items ?? []" :key="item.productId" class="detail-m-item">
              <div class="detail-m-head">
                <strong>{{ item.productName }}</strong>
                <span class="text-muted">{{ item.sku }}</span>
              </div>
              <div class="detail-m-nums">
                <span>账面：{{ formatQty(item.bookQty) }}</span>
                <span>实盘：{{ formatQty(item.actualQty) }}</span>
                <strong
                  :class="
                    toNumber(item.diffQty) > 0
                      ? 'text-ok'
                      : toNumber(item.diffQty) < 0
                        ? 'text-danger'
                        : 'text-muted'
                  "
                >
                  差异：{{ formatDiff(toNumber(item.diffQty)) }}
                </strong>
              </div>
            </div>
          </div>

          <div v-if="detailData.status === 'DRAFT'" class="detail-actions">
            <button
              v-permission="'stocktake:audit'"
              type="button"
              class="erp-btn erp-btn--primary erp-tap"
              :disabled="actionBusyId === detailData.id"
              @click="handleAudit(detailData)"
            >
              <CheckCircle2 :size="16" />
              <span>审核过账</span>
            </button>
            <button
              v-permission="'stocktake:cancel'"
              type="button"
              class="erp-btn erp-btn--danger erp-tap"
              :disabled="actionBusyId === detailData.id"
              @click="handleCancel(detailData)"
            >
              <XCircle :size="16" />
              <span>取消盘点</span>
            </button>
          </div>
        </template>
      </div>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.stocktake-page { display: flex; flex-direction: column; gap: 16px; }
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
.text-muted { color: var(--erp-text-3); }
.text-ok { color: #10b981; }
.text-danger { color: #ef4444; }
.text-warn { color: #d97706; font-weight: 600; }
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

.wh-bar { display: flex; align-items: flex-end; gap: 12px; flex-wrap: wrap; margin-bottom: 12px; }
.wh-select-item { flex: 1; min-width: 220px; margin-bottom: 0; }
.wh-bar-btns { display: flex; gap: 8px; flex-wrap: wrap; }

.warn-banner {
  display: flex; align-items: center; gap: 8px; padding: 10px 12px; margin-bottom: 12px;
  border-radius: 10px; background: rgba(239, 68, 68, .08); color: #dc2626; font-size: 13px;
}

.items-section {
  display: flex; flex-direction: column; gap: 10px; padding: 12px; margin-bottom: 14px;
  border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.items-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.items-title { font-size: 14px; font-weight: 600; color: var(--erp-text); }
.diff-badges { display: flex; gap: 8px; font-size: 12px; font-weight: 600; }
.badge-surplus { padding: 2px 8px; border-radius: 999px; background: rgba(16, 185, 129, .12); color: #059669; }
.badge-shortage { padding: 2px 8px; border-radius: 999px; background: rgba(239, 68, 68, .12); color: #dc2626; }
.empty-box {
  padding: 22px 12px; text-align: center; font-size: 13px; color: var(--erp-text-3);
  border-radius: 10px; background: var(--erp-surface); border: 1px dashed var(--erp-border);
}
.items-list { display: flex; flex-direction: column; gap: 8px; max-height: 360px; overflow-y: auto; }
.st-row {
  display: grid; grid-template-columns: 28px minmax(0, 1fr) 150px 100px auto; gap: 10px; align-items: center;
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.st-row.is-surplus { border-color: rgba(16, 185, 129, .45); background: rgba(16, 185, 129, .04); }
.st-row.is-shortage { border-color: rgba(245, 158, 11, .45); background: rgba(245, 158, 11, .04); }
.st-row.is-invalid { border-color: rgba(239, 68, 68, .55); background: rgba(239, 68, 68, .06); }
.st-idx {
  width: 24px; height: 24px; border-radius: 999px; background: var(--erp-surface-2);
  display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; color: var(--erp-text-2);
}
.st-prod { min-width: 0; }
.st-name { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.st-sub { font-size: 12px; color: var(--erp-text-3); display: flex; gap: 6px; flex-wrap: wrap; margin-top: 2px; }
.st-actual, .st-diff { display: flex; flex-direction: column; gap: 2px; }
.st-diff { text-align: right; font-size: 13px; }
.st-field-label { font-size: 11px; color: var(--erp-text-3); }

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
.detail-m-head, .detail-m-nums { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.detail-actions { display: flex; gap: 10px; justify-content: flex-end; padding-top: 8px; border-top: 1px solid var(--erp-border); }

@media (max-width: 767px) {
  .kpi-grid, .detail-meta { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
  .wh-bar { flex-direction: column; align-items: stretch; }
  .wh-bar-btns { width: 100%; }
  .wh-bar-btns .erp-btn { flex: 1; }
  .st-row { grid-template-columns: 24px 1fr auto; }
  .st-actual { grid-column: 2 / 4; }
  .st-diff { grid-column: 2 / 4; text-align: left; flex-direction: row; justify-content: space-between; }
  .detail-actions .erp-btn { flex: 1; }
}
</style>
