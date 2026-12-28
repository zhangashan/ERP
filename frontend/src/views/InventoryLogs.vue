<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDownLeft, ArrowLeft, ArrowUpRight, ScrollText } from 'lucide-vue-next'
import {
  fetchInventoryLogs,
  type InventoryBizType,
  type InventoryLogItem,
  type InventoryLogSummary
} from '@/api/inventory'
import { fetchWarehouseOptions } from '@/api/lookup'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import type { WarehouseOption } from '@/types/api'
import { formatQty, toNumber } from '@/utils/format'

const BIZ_TYPES: { value: InventoryBizType; label: string; tag: 'success' | 'primary' | 'warning' | 'danger' | 'info' }[] = [
  { value: 'PURCHASE', label: '采购入库', tag: 'success' },
  { value: 'ASSEMBLE', label: '组装', tag: 'primary' },
  { value: 'DISASSEMBLE', label: '拆卸', tag: 'warning' },
  { value: 'SALE', label: '销售出库', tag: 'danger' },
  { value: 'RETURN', label: '退货', tag: 'success' },
  { value: 'TRANSFER', label: '仓库调拨', tag: 'info' }
]

const BIZ_MAP = Object.fromEntries(BIZ_TYPES.map((b) => [b.value, b])) as Record<
  InventoryBizType,
  { value: InventoryBizType; label: string; tag: 'success' | 'primary' | 'warning' | 'danger' | 'info' }
>

const route = useRoute()
const router = useRouter()

const warehouses = ref<WarehouseOption[]>([])
const list = ref<InventoryLogItem[]>([])
const total = ref(0)
const summary = ref<InventoryLogSummary | null>(null)
const loading = ref(false)

const filters = reactive<{
  warehouseId: number | ''
  keyword: string
  bizType: InventoryBizType | ''
  page: number
  pageSize: number
}>({
  warehouseId: '',
  keyword: '',
  bizType: '',
  page: 1,
  pageSize: 20
})

const kpiCards = computed(() => {
  const s = summary.value
  const pageIn = s?.pageInboundCount ?? list.value.filter((i) => toNumber(i.changeQty) > 0).length
  const pageOut = s?.pageOutboundCount ?? list.value.filter((i) => toNumber(i.changeQty) < 0).length
  return [
    {
      key: 'total',
      label: '流水记录',
      value: s?.totalRecords ?? total.value,
      hint: '当前筛选条件下流水总数',
      icon: ScrollText,
      tone: 'indigo'
    },
    {
      key: 'in',
      label: '本页入库笔数',
      value: pageIn,
      hint: '正数库存变动笔数',
      icon: ArrowDownLeft,
      tone: 'emerald'
    },
    {
      key: 'out',
      label: '本页出库笔数',
      value: pageOut,
      hint: '负数库存变动笔数',
      icon: ArrowUpRight,
      tone: 'rose'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  if (filters.bizType) {
    chips.push({ key: 'bizType', label: `类型：${BIZ_MAP[filters.bizType]?.label ?? filters.bizType}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'bizType') filters.bizType = ''
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.warehouseId = ''
  filters.keyword = ''
  filters.bizType = ''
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
    const res = await fetchInventoryLogs({
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      keyword: filters.keyword.trim() || undefined,
      bizType: filters.bizType || undefined,
      page: filters.page,
      pageSize: filters.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
    summary.value = res.summary ?? null
  } catch {
    // 已提示
  } finally {
    loading.value = false
  }
}

function formatChange(qty: number | string, unit: string) {
  const n = toNumber(qty)
  const prefix = n > 0 ? '+' : ''
  return `${prefix}${formatQty(n)} ${unit || '件'}`
}

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'back',
    label: '返回库存看板',
    icon: ArrowLeft,
    type: 'default',
    permission: PERMISSIONS.INVENTORY_LIST,
    onClick: () => router.push('/inventory')
  }
])

onMounted(async () => {
  if (route.query.warehouseId) {
    const id = Number(route.query.warehouseId)
    if (Number.isFinite(id) && id > 0) filters.warehouseId = id
  }
  if (typeof route.query.keyword === 'string') {
    filters.keyword = route.query.keyword
  }
  if (typeof route.query.bizType === 'string' && route.query.bizType in BIZ_MAP) {
    filters.bizType = route.query.bizType as InventoryBizType
  }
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
        <div class="page-eyebrow">INVENTORY LEDGER</div>
        <h1 class="page-title">库存流水</h1>
        <p class="page-sub">流水只增不改，支持按仓库、商品和业务类型追溯每笔库存变动。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="kpi-grid">
      <div v-for="c in kpiCards" :key="c.key" class="erp-card kpi-card" :class="`tone-${c.tone}`">
        <div class="kpi-top">
          <span class="kpi-label">{{ c.label }}</span>
          <span class="kpi-icon"><component :is="c.icon" :size="18" /></span>
        </div>
        <div class="kpi-value">{{ c.value }}</div>
        <div class="kpi-hint">{{ c.hint }}</div>
      </div>
    </section>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.keyword"
        placeholder="搜索商品名称 / SKU"
        :chips="filterChips"
        title="筛选库存流水"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">仓库</label>
            <el-select v-model="filters.warehouseId" placeholder="全部仓库" clearable class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">业务类型</label>
            <el-select v-model="filters.bizType" placeholder="全部业务类型" clearable class="w-full">
              <el-option v-for="b in BIZ_TYPES" :key="b.value" :label="b.label" :value="b.value" />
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
        :page-sizes="[20, 50, 100]"
        empty-text="暂无库存流水记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">流水明细 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">只增不改 · 不可修改或删除</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="createdAt" label="变动时间" min-width="165" />
            <el-table-column label="商品" min-width="190">
              <template #default="{ row }">
                <div class="font-medium">{{ row.productName }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库" min-width="100" />
            <el-table-column label="变动数量" min-width="135" align="right">
              <template #default="{ row }">
                <span class="qty-pill" :class="toNumber(row.changeQty) >= 0 ? 'is-in' : 'is-out'">
                  {{ formatChange(row.changeQty, row.unit) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="业务类型" width="115" align="center">
              <template #default="{ row }">
                <el-tag :type="BIZ_MAP[row.bizType as InventoryBizType]?.tag ?? 'info'" effect="light" round>
                  {{ BIZ_MAP[row.bizType as InventoryBizType]?.label ?? row.bizType }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="关联单号与说明" min-width="230">
              <template #default="{ row }">
                <div v-if="row.refOrderNo" class="mono-text font-medium text-sm">{{ row.refOrderNo }}</div>
                <div class="text-xs text-[var(--erp-text-2)]">
                  {{ row.remark || '-' }}
                  <span v-if="row.operatorName" class="text-[var(--erp-text-3)]"> · {{ row.operatorName }}</span>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="font-semibold">{{ row.productName }}</div>
              <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }} · {{ row.warehouseName }}</div>
            </div>
            <span class="qty-pill" :class="toNumber(row.changeQty) >= 0 ? 'is-in' : 'is-out'">
              {{ formatChange(row.changeQty, row.unit) }}
            </span>
          </div>
          <div class="m-card-meta">
            <el-tag :type="BIZ_MAP[row.bizType as InventoryBizType]?.tag ?? 'info'" size="small" round>
              {{ BIZ_MAP[row.bizType as InventoryBizType]?.label ?? row.bizType }}
            </el-tag>
            <span v-if="row.refOrderNo" class="mono-text text-xs font-medium">{{ row.refOrderNo }}</span>
          </div>
          <div class="m-card-foot">
            <span class="text-xs text-[var(--erp-text-2)]">{{ row.remark || '无说明' }}</span>
            <span class="text-xs text-[var(--erp-text-3)]">{{ row.createdAt }}</span>
          </div>
        </template>
      </ResponsiveDataView>
    </section>
  </div>
</template>

<style scoped>
.erp-page { display: flex; flex-direction: column; gap: 16px; }
.page-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 4px 0 0; font-size: 24px; font-weight: 700; letter-spacing: -.02em; }
.page-sub { margin: 6px 0 0; font-size: 13px; color: var(--erp-text-2); }
.page-section { padding: 16px; display: flex; flex-direction: column; gap: 14px; }

.kpi-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.kpi-card { padding: 16px 18px; display: flex; flex-direction: column; gap: 6px; }
.kpi-top { display: flex; align-items: center; justify-content: space-between; }
.kpi-label { font-size: 13px; color: var(--erp-text-2); font-weight: 500; }
.kpi-icon { width: 34px; height: 34px; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; }
.tone-indigo .kpi-icon { background: rgba(99, 102, 241, .12); color: #6366f1; }
.tone-emerald .kpi-icon { background: rgba(16, 185, 129, .12); color: #10b981; }
.tone-rose .kpi-icon { background: rgba(244, 63, 94, .12); color: #f43f5e; }
.kpi-value { font-size: 28px; font-weight: 700; font-variant-numeric: tabular-nums; line-height: 1.15; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.filter-item { min-width: 155px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }

.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.qty-pill {
  display: inline-block; padding: 2px 10px; border-radius: 999px;
  font-weight: 700; font-size: 13px; font-variant-numeric: tabular-nums;
}
.qty-pill.is-in { background: rgba(16, 185, 129, .12); color: #059669; }
.qty-pill.is-out { background: rgba(244, 63, 94, .12); color: #e11d48; }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
.m-card-meta { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; margin: 10px 0; }
.m-card-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-top: 8px; border-top: 1px solid var(--erp-border); }

@media (max-width: 767px) {
  .kpi-grid { grid-template-columns: 1fr; }
}
</style>
