<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { AlertTriangle, Boxes, CheckCircle2, Download, FileText } from 'lucide-vue-next'
import {
  exportInventoryExcel,
  fetchInventory,
  type InventoryItem,
  type InventorySummary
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

const router = useRouter()
const warehouses = ref<WarehouseOption[]>([])
const list = ref<InventoryItem[]>([])
const total = ref(0)
const summary = ref<InventorySummary | null>(null)
const loading = ref(false)
const exporting = ref(false)

const filters = reactive<{
  warehouseId: number | ''
  keyword: string
  page: number
  pageSize: number
}>({
  warehouseId: '',
  keyword: '',
  page: 1,
  pageSize: 10
})

const threshold = computed(() => toNumber(summary.value?.lowStockThreshold ?? 50))

const kpiCards = computed(() => {
  const s = summary.value
  const pageAvail = s?.pageAvailableCount ?? list.value.filter((i) => toNumber(i.availableStock) > 0).length
  const pageLow = s?.pageLowStockCount ?? list.value.filter((i) => i.isLowStock || toNumber(i.availableStock) <= threshold.value).length
  return [
    {
      key: 'matched',
      label: '匹配库存记录',
      value: s?.matchedCount ?? total.value,
      hint: '当前筛选条件下库存记录总数',
      icon: Boxes,
      tone: 'indigo'
    },
    {
      key: 'available',
      label: '本页有可用',
      value: pageAvail,
      hint: '可用库存 > 0，可正常出库',
      icon: CheckCircle2,
      tone: 'emerald'
    },
    {
      key: 'low',
      label: '本页低库存',
      value: pageLow,
      hint: `可用库存 ≤ ${threshold.value} 件`,
      icon: AlertTriangle,
      tone: 'amber'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'warehouseId') filters.warehouseId = ''
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.warehouseId = ''
  filters.keyword = ''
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
    const res = await fetchInventory({
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      keyword: filters.keyword.trim() || undefined,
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

async function handleExport() {
  exporting.value = true
  try {
    await exportInventoryExcel({
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      keyword: filters.keyword.trim() || undefined
    })
    ElMessage.success('库存 Excel 已开始下载')
  } catch {
    // 已提示
  } finally {
    exporting.value = false
  }
}

function goLogs(row?: InventoryItem) {
  const query: Record<string, string> = {}
  if (row) {
    query.warehouseId = String(row.warehouseId)
    query.keyword = row.sku || row.productName
  } else {
    if (filters.warehouseId !== '') query.warehouseId = String(filters.warehouseId)
    if (filters.keyword.trim()) query.keyword = filters.keyword.trim()
  }
  router.push({ path: '/inventory/logs', query })
}

function rowClassName({ row }: { row: InventoryItem }) {
  return row.isLowStock || toNumber(row.availableStock) <= threshold.value ? 'is-low-stock-row' : ''
}

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'logs',
    label: '库存流水',
    icon: FileText,
    type: 'primary',
    permission: PERMISSIONS.INVENTORY_LOGS,
    onClick: () => goLogs()
  },
  {
    key: 'export',
    label: '导出 Excel',
    icon: Download,
    type: 'default',
    loading: exporting.value,
    permission: PERMISSIONS.INVENTORY_EXPORT,
    onClick: handleExport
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
        <div class="page-eyebrow">LIVE INVENTORY</div>
        <h1 class="page-title">库存看板</h1>
        <p class="page-sub">可用库存 = 总库存 − 锁定库存；低于预警阈值（≤ {{ threshold }}）自动高亮。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="2" />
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
        title="筛选库存"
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
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无库存记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">实时库存明细 <strong>{{ total }}</strong></span>
            <div class="toolbar-badges">
              <span class="hint-pill is-warn">低于阈值（可用 ≤ {{ threshold }}）高亮显示</span>
              <span class="hint-pill">可用库存 = 总库存 − 锁定库存</span>
            </div>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" :row-class-name="rowClassName" class="w-full">
            <el-table-column label="商品" min-width="220">
              <template #default="{ row }">
                <div class="prod-cell">
                  <div class="font-medium">{{ row.productName }}</div>
                  <div class="prod-sub">
                    <span class="mono-text">{{ row.sku }}</span>
                    <span>·</span>
                    <el-tag :type="row.productType === 'FINISHED' ? 'primary' : 'info'" size="small" effect="plain">
                      {{ row.productType === 'FINISHED' ? '成品' : '零件' }}
                    </el-tag>
                  </div>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库" min-width="100" />
            <el-table-column label="总库存" min-width="120" align="right">
              <template #default="{ row }">
                <span class="num-text">{{ formatQty(row.totalStock) }} {{ row.unit }}</span>
              </template>
            </el-table-column>
            <el-table-column label="锁定库存" min-width="120" align="right">
              <template #default="{ row }">
                <span class="num-text text-[var(--erp-text-2)]">{{ formatQty(row.lockedStock) }} {{ row.unit }}</span>
              </template>
            </el-table-column>
            <el-table-column label="可用库存" min-width="145" align="right">
              <template #default="{ row }">
                <span
                  class="avail-badge"
                  :class="row.isLowStock || toNumber(row.availableStock) <= threshold ? 'is-low' : 'is-ok'"
                >
                  {{ formatQty(row.availableStock) }} {{ row.unit }}
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="updatedAt" label="最后更新" min-width="165" />
            <el-table-column label="操作" width="105" fixed="right">
              <template #default="{ row }">
                <button
                  v-permission="PERMISSIONS.INVENTORY_LOGS"
                  type="button"
                  class="link-btn"
                  @click="goLogs(row)"
                >
                  <FileText :size="14" />流水
                </button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="font-semibold">{{ row.productName }}</div>
              <div class="prod-sub mt-0.5">
                <span class="mono-text">{{ row.sku }}</span>
                <span>·</span>
                <span>{{ row.productType === 'FINISHED' ? '成品' : '零件' }}</span>
                <span>·</span>
                <span>{{ row.warehouseName }}</span>
              </div>
            </div>
            <el-tag
              v-if="row.isLowStock || toNumber(row.availableStock) <= threshold"
              type="warning"
              size="small"
              round
            >
              低库存
            </el-tag>
          </div>

          <div class="stock-trio">
            <div class="trio-box">
              <span>总库存</span>
              <strong>{{ formatQty(row.totalStock) }}</strong>
            </div>
            <div class="trio-box">
              <span>锁定库存</span>
              <strong>{{ formatQty(row.lockedStock) }}</strong>
            </div>
            <div
              class="trio-box"
              :class="{ 'is-low': row.isLowStock || toNumber(row.availableStock) <= threshold }"
            >
              <span>可用（{{ row.unit }}）</span>
              <strong>{{ formatQty(row.availableStock) }}</strong>
            </div>
          </div>

          <div class="m-card-foot">
            <span class="text-xs text-[var(--erp-text-3)]">更新于 {{ row.updatedAt }}</span>
            <button
              v-permission="PERMISSIONS.INVENTORY_LOGS"
              type="button"
              class="erp-btn"
              @click="goLogs(row)"
            >
              <FileText :size="14" />查看流水
            </button>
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
.tone-amber .kpi-icon { background: rgba(245, 158, 11, .14); color: #f59e0b; }
.kpi-value { font-size: 28px; font-weight: 700; font-variant-numeric: tabular-nums; line-height: 1.15; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.filter-item { min-width: 160px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-badges { display: flex; flex-wrap: wrap; gap: 8px; }
.hint-pill { font-size: 12px; padding: 3px 10px; border-radius: 999px; background: var(--erp-surface-2); color: var(--erp-text-2); }
.hint-pill.is-warn { background: rgba(245, 158, 11, .14); color: #d97706; }

.prod-cell { display: flex; flex-direction: column; gap: 2px; }
.prod-sub { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--erp-text-3); flex-wrap: wrap; }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.num-text { font-variant-numeric: tabular-nums; }

.avail-badge { display: inline-block; padding: 2px 10px; border-radius: 999px; font-weight: 600; font-variant-numeric: tabular-nums; font-size: 13px; }
.avail-badge.is-ok { background: rgba(16, 185, 129, .12); color: #059669; }
.avail-badge.is-low { background: rgba(245, 158, 11, .18); color: #d97706; }

:deep(.el-table .is-low-stock-row > td.el-table__cell) {
  background: rgba(245, 158, 11, .07) !important;
}

.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 4px 8px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover { background: var(--erp-primary-soft); }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 8px; }
.stock-trio { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin: 12px 0; }
.trio-box {
  padding: 8px 10px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 2px;
}
.trio-box span { font-size: 11px; color: var(--erp-text-3); }
.trio-box strong { font-size: 15px; font-variant-numeric: tabular-nums; }
.trio-box.is-low { background: rgba(245, 158, 11, .16); color: #d97706; }
.m-card-foot { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-top: 10px; border-top: 1px solid var(--erp-border); }

@media (max-width: 767px) {
  .kpi-grid { grid-template-columns: 1fr; }
}
</style>
