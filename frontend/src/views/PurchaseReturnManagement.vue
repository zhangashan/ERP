<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Eye, Info, Plus, RefreshCw, RotateCcw } from 'lucide-vue-next'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { fetchWarehouseOptions } from '@/api/lookup'
import { fetchPurchases, type PurchaseOrder } from '@/api/purchase'
import {
  createPurchaseReturn,
  fetchPurchaseReturns,
  fetchReturnablePurchase,
  type PurchaseReturnRecord,
  type ReturnablePurchaseDetail
} from '@/api/purchaseReturn'
import type { WarehouseOption } from '@/types/api'
import { formatMoney, formatQty, toNumber } from '@/utils/format'

interface ReturnLineForm {
  productId: number
  sku: string
  name: string
  unit: string
  inboundQty: number
  returnedQty: number
  remainingQty: number
  currentAvailableStock: number
  maxReturnable: number
  unitPrice: number
  qty: number
}

const loading = ref(false)
const list = ref<PurchaseReturnRecord[]>([])
const total = ref(0)
const warehouses = ref<WarehouseOption[]>([])
const dateRange = ref<[string, string] | null>(null)

const filters = reactive({
  returnNo: '',
  purchaseOrderNo: '',
  warehouseId: '' as number | '',
  supplierName: '',
  page: 1,
  pageSize: 10
})

const createOpen = ref(false)
const submitting = ref(false)
const eligibleLoading = ref(false)
const eligiblePurchases = ref<PurchaseOrder[]>([])
const selectedPurchaseId = ref<number | null>(null)
const returnableLoading = ref(false)
const returnableDetail = ref<ReturnablePurchaseDetail | null>(null)
const returnLines = ref<ReturnLineForm[]>([])
const remark = ref('')

const detailOpen = ref(false)
const currentDetail = ref<PurchaseReturnRecord | null>(null)

const warehouseMap = computed(() => new Map(warehouses.value.map((w) => [w.id, w.name])))

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.purchaseOrderNo.trim()) {
    chips.push({ key: 'purchaseOrderNo', label: `原采购单：${filters.purchaseOrderNo.trim()}` })
  }
  if (filters.warehouseId !== '') {
    chips.push({ key: 'warehouseId', label: `仓库：${warehouseMap.value.get(Number(filters.warehouseId)) ?? filters.warehouseId}` })
  }
  if (filters.supplierName.trim()) {
    chips.push({ key: 'supplierName', label: `供应商：${filters.supplierName.trim()}` })
  }
  if (dateRange.value?.length === 2) {
    chips.push({ key: 'dateRange', label: `日期：${dateRange.value[0]} ~ ${dateRange.value[1]}` })
  }
  return chips
})

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建采购退货',
    icon: Plus,
    type: 'primary',
    permission: 'purchase-return:create',
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: loadList
  }
])

const activeReturnItems = computed(() => returnLines.value.filter((l) => toNumber(l.qty) > 0))
const hasOverflow = computed(() =>
  returnLines.value.some((l) => toNumber(l.qty) > l.remainingQty || toNumber(l.qty) > l.currentAvailableStock)
)
const totalReturnQty = computed(() =>
  activeReturnItems.value.reduce((sum, l) => sum + toNumber(l.qty), 0)
)
const totalReturnAmount = computed(() =>
  activeReturnItems.value.reduce((sum, l) => sum + toNumber(l.qty) * l.unitPrice, 0)
)

function lineErrorText(line: ReturnLineForm): string {
  const q = toNumber(line.qty)
  if (q <= 0) return ''
  if (q > line.remainingQty) return `超出剩余可退 (${formatQty(line.remainingQty)})`
  if (q > line.currentAvailableStock) return `超出当前可用库存 (${formatQty(line.currentAvailableStock)})`
  return ''
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchPurchaseReturns({
      page: filters.page,
      pageSize: filters.pageSize,
      returnNo: filters.returnNo.trim() || undefined,
      purchaseOrderNo: filters.purchaseOrderNo.trim() || undefined,
      warehouseId: filters.warehouseId || undefined,
      supplierName: filters.supplierName.trim() || undefined,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

function searchList() {
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.returnNo = ''
  filters.purchaseOrderNo = ''
  filters.warehouseId = ''
  filters.supplierName = ''
  dateRange.value = null
  filters.page = 1
  loadList()
}

function removeChip(key: string) {
  if (key === 'purchaseOrderNo') filters.purchaseOrderNo = ''
  else if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'supplierName') filters.supplierName = ''
  else if (key === 'dateRange') dateRange.value = null
  searchList()
}

async function loadEligiblePurchases() {
  eligibleLoading.value = true
  try {
    const res = await fetchPurchases({ status: 'INBOUND', page: 1, pageSize: 100 })
    eligiblePurchases.value = res.list ?? []
  } catch {
    eligiblePurchases.value = []
  } finally {
    eligibleLoading.value = false
  }
}

function openCreate() {
  selectedPurchaseId.value = null
  returnableDetail.value = null
  returnLines.value = []
  remark.value = ''
  createOpen.value = true
  loadEligiblePurchases()
}

async function onSelectPurchase(id: number | null) {
  selectedPurchaseId.value = id
  returnableDetail.value = null
  returnLines.value = []
  if (!id) return
  returnableLoading.value = true
  try {
    const detail = await fetchReturnablePurchase(id)
    returnableDetail.value = detail
    returnLines.value = (detail.items ?? []).map((it) => {
      const remainingQty = toNumber(it.remainingQty)
      const currentAvailableStock = toNumber(it.currentAvailableStock)
      return {
        productId: it.productId,
        sku: it.sku,
        name: it.name,
        unit: it.unit || '件',
        inboundQty: toNumber(it.inboundQty),
        returnedQty: toNumber(it.returnedQty),
        remainingQty,
        currentAvailableStock,
        maxReturnable: Math.max(0, Math.min(remainingQty, currentAvailableStock)),
        unitPrice: toNumber(it.unitPrice),
        qty: 0
      }
    })
  } finally {
    returnableLoading.value = false
  }
}

function fillAllReturnable() {
  for (const line of returnLines.value) {
    line.qty = line.maxReturnable
  }
}

function clearReturnQty() {
  for (const line of returnLines.value) {
    line.qty = 0
  }
}

async function submitReturn() {
  if (!selectedPurchaseId.value) {
    ElMessage.warning('请先选择已入库的原采购单')
    return
  }
  if (!activeReturnItems.value.length) {
    ElMessage.warning('请至少填写一项大于 0 的退货数量')
    return
  }
  if (hasOverflow.value) {
    ElMessage.warning('退货数量不可超过剩余可退数量或当前可用库存')
    return
  }
  submitting.value = true
  try {
    const res = await createPurchaseReturn({
      purchaseOrderId: selectedPurchaseId.value,
      remark: remark.value.trim() || undefined,
      items: activeReturnItems.value.map((l) => ({
        productId: l.productId,
        qty: Number(toNumber(l.qty).toFixed(3))
      }))
    })
    ElMessage.success(`采购退货单 ${res?.returnNo || ''} 已创建并出库，对应应付账款已同步冲减`)
    createOpen.value = false
    loadList()
  } finally {
    submitting.value = false
  }
}

function openDetail(row: PurchaseReturnRecord) {
  currentDetail.value = row
  detailOpen.value = true
}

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
        <div class="page-eyebrow">PURCHASE RETURN</div>
        <h1 class="page-title">采购退货单</h1>
        <p class="page-sub">仅已入库（INBOUND）采购单支持退货，系统自动校验历史已退与当前可用库存，确认后扣减库存并冲减应付账款。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.returnNo"
        placeholder="搜索采购退货单号（如 PRET-...）"
        :chips="filterChips"
        title="筛选采购退货单"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">原采购单号</label>
            <el-input v-model="filters.purchaseOrderNo" placeholder="原采购单号" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">供应商名称</label>
            <el-input v-model="filters.supplierName" placeholder="供应商名称" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">退货仓库</label>
            <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item filter-date" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">退货日期区间</label>
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              class="w-full"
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
        empty-text="暂无采购退货单记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">采购退货记录 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">提交即扣减库存并写 PURCHASE_RETURN 流水</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="returnNo" label="退货单号" min-width="175">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.returnNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="purchaseOrderNo" label="原采购单号" min-width="170">
              <template #default="{ row }">
                <span class="mono-text text-[var(--erp-text-2)]">{{ row.purchaseOrderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="supplierName" label="供应商" min-width="140" show-overflow-tooltip />
            <el-table-column prop="warehouseName" label="退货仓库" min-width="105" />
            <el-table-column label="退货金额" min-width="125" align="right">
              <template #default="{ row }">
                <span class="num-text font-semibold text-rose-600">¥{{ formatMoney(row.totalAmount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="96" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 'COMPLETED' ? 'success' : 'warning'" effect="light" round>
                  {{ row.status === 'COMPLETED' ? '已完成' : '待处理' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="operatorName" label="操作人" width="100">
              <template #default="{ row }">{{ row.operatorName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="退货时间" min-width="165" />
            <el-table-column label="操作" width="96" fixed="right" align="center">
              <template #default="{ row }">
                <button type="button" class="link-btn erp-tap" @click="openDetail(row)">
                  <Eye :size="14" /> 详情
                </button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-text font-semibold">{{ row.returnNo }}</span>
            <el-tag :type="row.status === 'COMPLETED' ? 'success' : 'warning'" size="small" round>
              {{ row.status === 'COMPLETED' ? '已完成' : '待处理' }}
            </el-tag>
          </div>
          <div class="m-card-body">
            <div class="m-kv">
              <span>原采购单号</span>
              <strong class="mono-text">{{ row.purchaseOrderNo }}</strong>
            </div>
            <div class="m-kv">
              <span>退货金额</span>
              <strong class="num-text text-rose-600">¥{{ formatMoney(row.totalAmount) }}</strong>
            </div>
            <div class="m-kv">
              <span>供应商</span>
              <strong>{{ row.supplierName }}</strong>
            </div>
            <div class="m-kv">
              <span>退货仓库</span>
              <strong>{{ row.warehouseName }}</strong>
            </div>
            <div class="m-kv">
              <span>操作人</span>
              <strong>{{ row.operatorName || '-' }}</strong>
            </div>
            <div class="m-kv">
              <span>退货时间</span>
              <strong>{{ row.createdAt }}</strong>
            </div>
          </div>
          <div v-if="row.remark" class="m-card-remark">备注：{{ row.remark }}</div>
          <div class="m-card-foot">
            <el-button size="small" plain class="w-full erp-tap" @click="openDetail(row)">
              <Eye :size="14" class="mr-1" /> 查看退货详情
            </el-button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <ResponsiveDialog
      v-model="createOpen"
      title="新建采购退货单"
      width="780px"
      confirm-text="确认退货出库"
      :loading="submitting"
      :confirm-disabled="!selectedPurchaseId || !activeReturnItems.length || hasOverflow"
      @confirm="submitReturn"
    >
      <div class="info-banner">
        <RotateCcw :size="15" class="inline mr-1.5 align-[-2px]" />
        仅展示 <strong>已入库（INBOUND）</strong> 状态的采购单。本次退货数量不可超过「剩余可退」与「当前可用库存」中的较小值。
      </div>

      <el-form label-position="top" class="mt-4">
        <el-form-item label="第一步：选择已入库原采购单" required>
          <el-select
            :model-value="selectedPurchaseId ?? undefined"
            placeholder="请选择已入库采购单（支持按单号/供应商搜索）"
            filterable
            clearable
            :loading="eligibleLoading"
            class="w-full"
            @update:model-value="(v: number | string | undefined) => onSelectPurchase(v ? Number(v) : null)"
          >
            <el-option
              v-for="po in eligiblePurchases"
              :key="po.id"
              :label="`${po.orderNo} · ${po.supplier} · ${po.warehouseName} (¥${formatMoney(po.totalAmount)})`"
              :value="po.id"
            />
          </el-select>
          <div v-if="!eligibleLoading && !eligiblePurchases.length" class="empty-tip">
            <Info :size="14" /> 当前没有已入库的可退采购单
          </div>
        </el-form-item>

        <div v-if="returnableLoading" class="loading-box">正在加载可退明细与仓库实时可用库存...</div>

        <div v-else-if="selectedPurchaseId && returnableDetail" class="return-lines-box">
          <div class="lines-head">
            <div>
              <div class="lines-title">第二步：填写本次退货数量</div>
              <div class="lines-sub">
                供应商：<strong>{{ returnableDetail.supplierName }}</strong> · 仓库：<strong>{{ returnableDetail.warehouseName }}</strong>
              </div>
            </div>
            <div class="lines-tools">
              <el-button size="small" plain class="erp-tap" @click="fillAllReturnable">一键填满可退</el-button>
              <el-button size="small" plain class="erp-tap" @click="clearReturnQty">清零</el-button>
            </div>
          </div>

          <div class="lines-list">
            <div
              v-for="line in returnLines"
              :key="line.productId"
              class="line-row"
              :class="{ 'is-error': Boolean(lineErrorText(line)) }"
            >
              <div class="line-info">
                <div class="font-semibold">{{ line.name }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">
                  {{ line.sku }} · 单价 ¥{{ formatMoney(line.unitPrice) }} / {{ line.unit }}
                </div>
                <div v-if="lineErrorText(line)" class="text-xs text-rose-600 mt-1 font-medium">
                  {{ lineErrorText(line) }}
                </div>
              </div>

              <div class="line-stats">
                <div class="stat-pill">
                  <span>原入库</span>
                  <strong>{{ formatQty(line.inboundQty) }}</strong>
                </div>
                <div class="stat-pill">
                  <span>已退</span>
                  <strong>{{ formatQty(line.returnedQty) }}</strong>
                </div>
                <div class="stat-pill is-avail">
                  <span>剩余可退</span>
                  <strong>{{ formatQty(line.remainingQty) }}</strong>
                </div>
                <div class="stat-pill">
                  <span>当前可用</span>
                  <strong>{{ formatQty(line.currentAvailableStock) }}</strong>
                </div>
              </div>

              <div class="line-input">
                <label class="item-mini-label">本次退货</label>
                <el-input-number
                  v-model="line.qty"
                  :min="0"
                  :max="line.maxReturnable"
                  :precision="3"
                  :step="1"
                  :disabled="line.maxReturnable <= 0"
                  controls-position="right"
                  class="w-full"
                />
              </div>
            </div>
          </div>

          <div class="lines-summary">
            <span>本次共退 <strong>{{ activeReturnItems.length }}</strong> 项 · 数量 <strong class="num-text">{{ formatQty(totalReturnQty) }}</strong></span>
            <span>预计冲减应付 <strong class="summary-total">¥{{ formatMoney(totalReturnAmount) }}</strong></span>
          </div>
        </div>

        <el-form-item label="退货原因 / 备注" class="mt-4">
          <el-input
            v-model="remark"
            type="textarea"
            :rows="2"
            placeholder="例如：抽检发现上盖划痕退回供应商"
            maxlength="255"
            show-word-limit
          />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <ResponsiveDialog
      v-model="detailOpen"
      :title="currentDetail ? `采购退货详情 · ${currentDetail.returnNo}` : '采购退货详情'"
      width="680px"
      :show-footer="false"
    >
      <template v-if="currentDetail">
        <div class="detail-grid">
          <div class="detail-kv"><span>退货单号</span><strong class="mono-text">{{ currentDetail.returnNo }}</strong></div>
          <div class="detail-kv"><span>原采购单号</span><strong class="mono-text">{{ currentDetail.purchaseOrderNo }}</strong></div>
          <div class="detail-kv"><span>供应商</span><strong>{{ currentDetail.supplierName }}</strong></div>
          <div class="detail-kv"><span>退货仓库</span><strong>{{ currentDetail.warehouseName }}</strong></div>
          <div class="detail-kv"><span>退货金额</span><strong class="num-text text-rose-600">¥{{ formatMoney(currentDetail.totalAmount) }}</strong></div>
          <div class="detail-kv"><span>退货时间</span><strong>{{ currentDetail.createdAt }}</strong></div>
          <div class="detail-kv"><span>操作人</span><strong>{{ currentDetail.operatorName || '-' }}</strong></div>
          <div class="detail-kv"><span>备注</span><strong>{{ currentDetail.remark || '-' }}</strong></div>
        </div>

        <div v-if="currentDetail.items?.length" class="mt-4">
          <div class="text-sm font-semibold mb-2">退货商品明细</div>
          <el-table :data="currentDetail.items" stripe size="small" class="w-full">
            <el-table-column label="商品" min-width="160">
              <template #default="{ row }">
                <div class="font-medium">{{ row.productName || row.name || '-' }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku || '' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="退货数量" width="110" align="right">
              <template #default="{ row }"><span class="num-text">{{ formatQty(row.qty) }}</span></template>
            </el-table-column>
            <el-table-column label="单价" width="110" align="right">
              <template #default="{ row }"><span class="num-text">¥{{ formatMoney(row.unitPrice) }}</span></template>
            </el-table-column>
            <el-table-column label="小计" width="120" align="right">
              <template #default="{ row }"><span class="num-text font-semibold">¥{{ formatMoney(row.subtotal) }}</span></template>
            </el-table-column>
          </el-table>
        </div>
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
.filter-date { min-width: 240px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.num-text { font-variant-numeric: tabular-nums; }

.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 6px 10px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover { background: var(--erp-primary-soft); }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--erp-border); }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 10px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-card-remark { padding-top: 8px; border-top: 1px dashed var(--erp-border); font-size: 12px; color: var(--erp-text-2); }
.m-card-foot { padding-top: 10px; margin-top: 8px; border-top: 1px solid var(--erp-border); }

.info-banner {
  padding: 10px 14px; border-radius: 10px; font-size: 13px; line-height: 1.5;
  background: var(--erp-primary-soft); color: var(--erp-text); border: 1px solid rgba(99, 102, 241, .2);
}
.empty-tip { margin-top: 8px; display: flex; align-items: center; gap: 6px; font-size: 13px; color: var(--erp-text-3); }
.loading-box { padding: 24px; text-align: center; font-size: 13px; color: var(--erp-text-3); background: var(--erp-surface-2); border-radius: 10px; }

.return-lines-box {
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  display: flex; flex-direction: column; gap: 12px;
}
.lines-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.lines-title { font-size: 14px; font-weight: 600; }
.lines-sub { font-size: 12px; color: var(--erp-text-2); margin-top: 2px; }
.lines-tools { display: flex; gap: 8px; }
.lines-list { display: flex; flex-direction: column; gap: 8px; }
.line-row {
  display: grid; grid-template-columns: minmax(0, 1.2fr) auto 145px; gap: 12px; align-items: center;
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.line-row.is-error { border-color: #ef4444; background: rgba(239, 68, 68, .05); }
.line-stats { display: flex; gap: 6px; flex-wrap: wrap; }
.stat-pill {
  padding: 4px 8px; border-radius: 8px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; align-items: center; min-width: 60px;
}
.stat-pill span { font-size: 11px; color: var(--erp-text-3); }
.stat-pill strong { font-size: 13px; font-variant-numeric: tabular-nums; }
.stat-pill.is-avail { background: rgba(16, 185, 129, .12); color: #059669; }
.item-mini-label { display: block; font-size: 12px; color: var(--erp-text-3); margin-bottom: 4px; }
.lines-summary {
  display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px;
  padding-top: 10px; border-top: 1px dashed var(--erp-border); font-size: 14px;
}
.summary-total { font-size: 18px; color: #e11d48; margin-left: 6px; font-variant-numeric: tabular-nums; }

.detail-grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px;
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.detail-kv { display: flex; flex-direction: column; gap: 3px; font-size: 13px; }
.detail-kv span { font-size: 12px; color: var(--erp-text-3); }

@media (max-width: 767px) {
  .line-row { grid-template-columns: 1fr; }
  .detail-grid { grid-template-columns: 1fr; }
}
</style>
