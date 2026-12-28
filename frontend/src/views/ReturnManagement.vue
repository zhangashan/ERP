<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { AlertCircle, Plus, RotateCcw } from 'lucide-vue-next'
import {
  createReturn,
  fetchEligibleReturnSales,
  fetchReturns,
  type EligibleSaleRecord,
  type ReturnOrder,
  type ReturnStatus
} from '@/api/returns'
import { fetchWarehouseOptions } from '@/api/lookup'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import type { EligibleSaleItem, WarehouseOption } from '@/types/api'
import { formatQty, toNumber } from '@/utils/format'

interface ReturnLineState {
  salesOrderItemId: number
  productId: number
  sku: string
  productName: string
  shippedQty: number
  returnedQty: number
  returnableQty: number
  quantity: number
}

const STATUS_META: Record<ReturnStatus, { label: string; tag: 'warning' | 'success' }> = {
  PENDING: { label: '待处理', tag: 'warning' },
  COMPLETED: { label: '已完成', tag: 'success' }
}

const warehouses = ref<WarehouseOption[]>([])
const list = ref<ReturnOrder[]>([])
const total = ref(0)
const loading = ref(false)

const filters = reactive<{
  orderNo: string
  salesOrderNo: string
  warehouseId: number | ''
  status: ReturnStatus | ''
  page: number
  pageSize: number
}>({
  orderNo: '',
  salesOrderNo: '',
  warehouseId: '',
  status: '',
  page: 1,
  pageSize: 10
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.salesOrderNo.trim()) {
    chips.push({ key: 'salesOrderNo', label: `原销售单：${filters.salesOrderNo.trim()}` })
  }
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  if (filters.status) {
    chips.push({ key: 'status', label: `状态：${STATUS_META[filters.status].label}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'salesOrderNo') filters.salesOrderNo = ''
  else if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'status') filters.status = ''
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.orderNo = ''
  filters.salesOrderNo = ''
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
    const res = await fetchReturns({
      orderNo: filters.orderNo.trim() || undefined,
      salesOrderNo: filters.salesOrderNo.trim() || undefined,
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      status: filters.status || undefined,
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

/* ---------------- 新建退货单（第一步选已发货原单 -> 第二步校验可退明细） ---------------- */
const createOpen = ref(false)
const submitting = ref(false)
const eligibleLoading = ref(false)
const eligibleSales = ref<EligibleSaleRecord[]>([])
const selectedSaleId = ref<number | null>(null)
const returnLines = ref<ReturnLineState[]>([])
const remark = ref('')

function saleIdOf(s: EligibleSaleRecord): number {
  return (s.id ?? s.salesOrderId ?? 0) as number
}

function saleOrderNoOf(s: EligibleSaleRecord): string {
  return s.orderNo ?? s.salesOrderNo ?? `#${saleIdOf(s)}`
}

const selectedSale = computed(
  () => eligibleSales.value.find((s) => saleIdOf(s) === selectedSaleId.value) ?? null
)

const activeReturnItems = computed(() =>
  returnLines.value.filter((l) => toNumber(l.quantity) > 0)
)

const totalReturnQty = computed(() =>
  activeReturnItems.value.reduce((sum, l) => sum + toNumber(l.quantity), 0)
)

const hasOverflow = computed(() =>
  returnLines.value.some((l) => toNumber(l.quantity) > l.returnableQty)
)

const canSubmit = computed(
  () =>
    selectedSaleId.value != null &&
    activeReturnItems.value.length > 0 &&
    !hasOverflow.value
)

async function loadEligibleSales(keyword?: string) {
  eligibleLoading.value = true
  try {
    eligibleSales.value = await fetchEligibleReturnSales(keyword?.trim() || undefined)
  } catch {
    eligibleSales.value = []
  } finally {
    eligibleLoading.value = false
  }
}

function openCreate() {
  selectedSaleId.value = null
  returnLines.value = []
  remark.value = ''
  createOpen.value = true
  loadEligibleSales()
}

function onSelectSale(id: number | null) {
  selectedSaleId.value = id
  const sale = eligibleSales.value.find((s) => saleIdOf(s) === id)
  if (!sale?.items?.length) {
    returnLines.value = []
    return
  }
  returnLines.value = sale.items.map((it: EligibleSaleItem) => ({
    salesOrderItemId: it.salesOrderItemId,
    productId: it.productId,
    sku: it.sku,
    productName: it.productName,
    shippedQty: toNumber(it.shippedQty),
    returnedQty: toNumber(it.returnedQty),
    returnableQty: toNumber(it.returnableQty),
    quantity: 0
  }))
}

function fillAllReturnable() {
  for (const line of returnLines.value) {
    line.quantity = line.returnableQty
  }
}

function clearReturnQty() {
  for (const line of returnLines.value) {
    line.quantity = 0
  }
}

async function submitReturn() {
  if (!selectedSaleId.value) {
    ElMessage.warning('请先选择已发货的原销售单')
    return
  }
  if (!activeReturnItems.value.length) {
    ElMessage.warning('请至少填写一项大于 0 的退货数量')
    return
  }
  if (hasOverflow.value) {
    ElMessage.warning('退货数量不可超过剩余可退数量')
    return
  }
  submitting.value = true
  try {
    const res = await createReturn({
      salesOrderId: selectedSaleId.value,
      remark: remark.value.trim() || undefined,
      items: activeReturnItems.value.map((l) => ({
        salesOrderItemId: l.salesOrderItemId,
        quantity: Number(toNumber(l.quantity).toFixed(3))
      }))
    })
    ElMessage.success(`退货入库已完成，单号 ${res.orderNo}`)
    createOpen.value = false
    loadList()
  } catch {
    // 已提示
  } finally {
    submitting.value = false
  }
}

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建退货单',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.RETURN_CREATE,
    onClick: openCreate
  }
])

onMounted(async () => {
  try {
    warehouses.value = await fetchWarehouseOptions()
  } catch {
    warehouses.value = []
  }
  loadList()
})
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">REVERSE LOGISTICS</div>
        <h1 class="page-title">退货管理</h1>
        <p class="page-sub">仅已发货销售单可退货，后端按历史退货累计校验，严禁超退。退货入库不展开 BOM。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.orderNo"
        placeholder="搜索退货单号（如 RET-...）"
        :chips="filterChips"
        title="筛选退货单"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">原销售单号</label>
            <el-input v-model="filters.salesOrderNo" placeholder="搜索原销售单号" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">退回仓库</label>
            <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">状态</label>
            <el-select v-model="filters.status" placeholder="全部状态" clearable class="w-full">
              <el-option label="待处理" value="PENDING" />
              <el-option label="已完成" value="COMPLETED" />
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
        empty-text="暂无退货单记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">退货记录 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">退货单提交即完成入库并写 RETURN 流水</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="orderNo" label="退货单号" min-width="175">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="salesOrderNo" label="原销售单号" min-width="175">
              <template #default="{ row }">
                <span class="mono-text text-[var(--erp-text-2)]">{{ row.salesOrderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库" min-width="100" />
            <el-table-column label="商品数 / 退货总量" min-width="155" align="right">
              <template #default="{ row }">
                <span class="num-text font-medium">{{ row.itemCount }} 项 · {{ formatQty(row.totalQty) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="STATUS_META[row.status as ReturnStatus]?.tag ?? 'info'" effect="light" round>
                  {{ STATUS_META[row.status as ReturnStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="退货时间" min-width="165" />
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-[var(--erp-text-2)]">{{ row.remark || '-' }}</span>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-text font-semibold">{{ row.orderNo }}</span>
            <el-tag :type="STATUS_META[row.status as ReturnStatus]?.tag ?? 'info'" size="small" round>
              {{ STATUS_META[row.status as ReturnStatus]?.label ?? row.status }}
            </el-tag>
          </div>
          <div class="m-card-body">
            <div class="m-kv"><span>原销售单</span><strong class="mono-text">{{ row.salesOrderNo }}</strong></div>
            <div class="m-kv"><span>退回仓库</span><strong>{{ row.warehouseName }}</strong></div>
            <div class="m-kv"><span>退货数量</span><strong class="num-text">{{ row.itemCount }} 项 · {{ formatQty(row.totalQty) }}</strong></div>
            <div class="m-kv"><span>退货时间</span><span>{{ row.createdAt }}</span></div>
          </div>
          <div v-if="row.remark" class="m-card-remark">备注：{{ row.remark }}</div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- 新建销售退货弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="新建销售退货"
      width="780px"
      confirm-text="确认退货并入库"
      :loading="submitting"
      :confirm-disabled="!canSubmit"
      @confirm="submitReturn"
    >
      <div class="info-banner">
        退货会直接完成入库：增加总库存（total_stock）、写入 RETURN 正向流水；不修改原销售单状态，不展开 BOM。
      </div>

      <el-form label-position="top" class="mt-3">
        <el-form-item label="第一步 · 选择已发货原销售单" required>
          <el-select
            :model-value="selectedSaleId ?? undefined"
            filterable
            remote
            reserve-keyword
            clearable
            :remote-method="loadEligibleSales"
            :loading="eligibleLoading"
            placeholder="搜索原销售单号或客户名称"
            class="w-full"
            @change="(v: number | undefined) => onSelectSale(v ?? null)"
          >
            <el-option
              v-for="s in eligibleSales"
              :key="saleIdOf(s)"
              :value="saleIdOf(s)"
              :label="`${saleOrderNoOf(s)} · ${s.customerName || '客户'}${s.warehouseName ? ' · ' + s.warehouseName : ''}`"
            />
          </el-select>
          <div v-if="!eligibleLoading && !eligibleSales.length" class="empty-sale-tip">
            <AlertCircle :size="15" />
            <span>当前没有可退货的已发货销售单</span>
          </div>
        </el-form-item>

        <!-- 第二步：可退明细 -->
        <div v-if="selectedSale" class="return-lines-box">
          <div class="lines-head">
            <div>
              <div class="lines-title">第二步 · 填写本次退货数量</div>
              <div class="text-xs text-[var(--erp-text-3)] mt-0.5">
                原单 {{ saleOrderNoOf(selectedSale) }} · {{ selectedSale.customerName || '' }}
              </div>
            </div>
            <div class="lines-tools">
              <button type="button" class="erp-btn" @click="fillAllReturnable">
                <RotateCcw :size="14" />全部按可退数
              </button>
              <button type="button" class="erp-btn" @click="clearReturnQty">清零</button>
            </div>
          </div>

          <div class="lines-list">
            <div
              v-for="line in returnLines"
              :key="line.salesOrderItemId"
              class="line-row"
              :class="{ 'is-error': toNumber(line.quantity) > line.returnableQty }"
            >
              <div class="line-prod">
                <div class="font-medium">{{ line.productName }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ line.sku }}</div>
              </div>
              <div class="line-stats">
                <div class="stat-pill"><span>已发</span><strong>{{ formatQty(line.shippedQty) }}</strong></div>
                <div class="stat-pill"><span>已退</span><strong>{{ formatQty(line.returnedQty) }}</strong></div>
                <div class="stat-pill is-avail"><span>可退</span><strong>{{ formatQty(line.returnableQty) }}</strong></div>
              </div>
              <div class="line-input">
                <label class="item-mini-label">本次退货</label>
                <el-input-number
                  v-model="line.quantity"
                  :min="0"
                  :max="line.returnableQty"
                  :precision="3"
                  :step="1"
                  :disabled="line.returnableQty <= 0"
                  controls-position="right"
                  class="w-full"
                />
              </div>
            </div>
          </div>

          <div class="lines-summary">
            <span>本次退货商品 <strong>{{ activeReturnItems.length }}</strong> 项</span>
            <span>退货总量 <strong class="summary-total">{{ formatQty(totalReturnQty) }}</strong></span>
          </div>
        </div>

        <el-form-item label="退货备注（选填）" class="mt-3">
          <el-input v-model="remark" placeholder="例如：客户外包装破损退回" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>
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

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.num-text { font-variant-numeric: tabular-nums; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--erp-border); }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 10px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-card-remark { padding-top: 8px; border-top: 1px dashed var(--erp-border); font-size: 12px; color: var(--erp-text-2); }

.info-banner {
  padding: 10px 14px; border-radius: 10px; font-size: 13px; line-height: 1.5;
  background: var(--erp-primary-soft); color: var(--erp-text); border: 1px solid rgba(99, 102, 241, .2);
}
.empty-sale-tip {
  margin-top: 8px; display: flex; align-items: center; gap: 6px;
  font-size: 13px; color: var(--erp-text-3);
}

.return-lines-box {
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  display: flex; flex-direction: column; gap: 12px;
}
.lines-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.lines-title { font-size: 14px; font-weight: 600; }
.lines-tools { display: flex; gap: 8px; }
.lines-list { display: flex; flex-direction: column; gap: 8px; }
.line-row {
  display: grid; grid-template-columns: minmax(0, 1.3fr) auto 145px; gap: 12px; align-items: center;
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.line-row.is-error { border-color: #ef4444; background: rgba(239, 68, 68, .05); }
.line-stats { display: flex; gap: 8px; flex-wrap: wrap; }
.stat-pill {
  padding: 4px 8px; border-radius: 8px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; align-items: center; min-width: 62px;
}
.stat-pill span { font-size: 11px; color: var(--erp-text-3); }
.stat-pill strong { font-size: 13px; font-variant-numeric: tabular-nums; }
.stat-pill.is-avail { background: rgba(16, 185, 129, .12); color: #059669; }
.item-mini-label { display: block; font-size: 12px; color: var(--erp-text-3); margin-bottom: 4px; }
.lines-summary {
  display: flex; align-items: center; justify-content: space-between;
  padding-top: 10px; border-top: 1px dashed var(--erp-border); font-size: 14px;
}
.summary-total { font-size: 18px; color: var(--erp-primary); margin-left: 6px; font-variant-numeric: tabular-nums; }

@media (max-width: 767px) {
  .line-row { grid-template-columns: 1fr; }
}
</style>
