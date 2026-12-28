<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import * as echarts from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { BarChart3, Boxes, Download, Percent, RefreshCw, TrendingUp, Wallet } from 'lucide-vue-next'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { fetchWarehouseOptions } from '@/api/lookup'
import {
  exportReportExcel,
  fetchGrossProfitReport,
  fetchInventorySummaryReport,
  type GrossProfitDimension,
  type GrossProfitReport,
  type GrossProfitRow,
  type InventorySummaryRow
} from '@/api/report'
import type { WarehouseOption } from '@/types/api'
import { useThemeStore } from '@/stores/theme'
import { formatMoney, formatQty, toNumber } from '@/utils/format'

echarts.use([BarChart, LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])

type ReportTab = 'GROSS_PROFIT' | 'INVENTORY_SUMMARY'

const theme = useThemeStore()
const activeTab = ref<ReportTab>('GROSS_PROFIT')
const warehouses = ref<WarehouseOption[]>([])
const loading = ref(false)
const exporting = ref(false)

function currentMonthStr(): string {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

function defaultProfitRange(): [string, string] {
  const end = new Date()
  const start = new Date(end.getFullYear(), end.getMonth() - 5, 1)
  const fmt = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return [fmt(start), fmt(end)]
}

const profitDateRange = ref<[string, string]>(defaultProfitRange())
const profitFilters = reactive({
  keyword: '',
  dimension: 'PRODUCT' as GrossProfitDimension,
  warehouseId: '' as number | '',
  page: 1,
  pageSize: 10
})

const invFilters = reactive({
  keyword: '',
  month: currentMonthStr(),
  warehouseId: '' as number | '',
  page: 1,
  pageSize: 10
})

const profitReport = ref<GrossProfitReport>({
  summary: { salesAmount: 0, estCostAmount: 0, grossProfit: 0, grossMarginPct: 0 },
  list: [],
  trend: []
})
const invRows = ref<InventorySummaryRow[]>([])

const chartEl = ref<HTMLDivElement>()
let chart: echarts.ECharts | null = null
let ro: ResizeObserver | null = null

const DIMENSION_LABELS: Record<GrossProfitDimension, string> = {
  PRODUCT: '按商品维度',
  CUSTOMER: '按客户维度',
  MONTH: '按月份维度'
}

const warehouseMap = computed(() => new Map(warehouses.value.map((w) => [w.id, w.name])))

const filteredProfitList = computed<GrossProfitRow[]>(() => {
  const kw = profitFilters.keyword.trim().toLowerCase()
  const rows = profitReport.value.list ?? []
  if (!kw) return rows
  return rows.filter((r) => {
    const text = [r.name, r.sku, r.customerName, r.month, r.label].filter(Boolean).join(' ').toLowerCase()
    return text.includes(kw)
  })
})

const pagedProfitList = computed(() => {
  const start = (profitFilters.page - 1) * profitFilters.pageSize
  return filteredProfitList.value.slice(start, start + profitFilters.pageSize)
})

const pagedInvRows = computed(() => {
  const start = (invFilters.page - 1) * invFilters.pageSize
  return invRows.value.slice(start, start + invFilters.pageSize)
})

const invTotals = computed(() => {
  let opening = 0
  let inbound = 0
  let outbound = 0
  let closing = 0
  for (const r of invRows.value) {
    opening += toNumber(r.openingQty)
    inbound += toNumber(r.inboundQty)
    outbound += toNumber(r.outboundQty)
    closing += toNumber(r.closingQty)
  }
  return { count: invRows.value.length, opening, inbound, outbound, closing }
})

const profitCards = computed(() => {
  const s = profitReport.value.summary
  return [
    { key: 'sales', label: '期间销售额', value: `¥${formatMoney(s?.salesAmount)}`, hint: '所选时间段有效销售收入', icon: Wallet, tone: 'indigo' },
    { key: 'cost', label: '参考采购成本', value: `¥${formatMoney(s?.estCostAmount)}`, hint: '优先取默认采购价或 BOM 成本', icon: Boxes, tone: 'slate' },
    { key: 'profit', label: '估算毛利', value: `¥${formatMoney(s?.grossProfit)}`, hint: '销售额 − 参考采购成本', icon: TrendingUp, tone: 'emerald' },
    { key: 'margin', label: '综合毛利率', value: `${toNumber(s?.grossMarginPct).toFixed(2)}%`, hint: '估算毛利 ÷ 期间销售额', icon: Percent, tone: 'amber' }
  ]
})

const invCards = computed(() => [
  { key: 'count', label: '统计商品数', value: `${invTotals.value.count} 种`, hint: `统计月份：${invFilters.month}`, icon: Boxes, tone: 'indigo' },
  { key: 'opening', label: '期初总库存', value: formatQty(invTotals.value.opening), hint: '月初账面结存合计', icon: BarChart3, tone: 'slate' },
  { key: 'inOut', label: '本期入库 / 出库', value: `+${formatQty(invTotals.value.inbound)} / -${formatQty(invTotals.value.outbound)}`, hint: '基于库存流水精确汇总', icon: TrendingUp, tone: 'emerald' },
  { key: 'closing', label: '期末总库存', value: formatQty(invTotals.value.closing), hint: '期初 + 入库 − 出库', icon: Wallet, tone: 'amber' }
])

const profitChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (profitFilters.dimension !== 'PRODUCT') {
    chips.push({ key: 'dimension', label: `维度：${DIMENSION_LABELS[profitFilters.dimension]}` })
  }
  if (profitFilters.warehouseId !== '') {
    chips.push({ key: 'warehouseId', label: `仓库：${warehouseMap.value.get(Number(profitFilters.warehouseId)) ?? profitFilters.warehouseId}` })
  }
  if (profitDateRange.value?.length === 2) {
    chips.push({ key: 'dateRange', label: `区间：${profitDateRange.value[0]} ~ ${profitDateRange.value[1]}` })
  }
  return chips
})

const invChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (invFilters.month) {
    chips.push({ key: 'month', label: `月份：${invFilters.month}` })
  }
  if (invFilters.warehouseId !== '') {
    chips.push({ key: 'warehouseId', label: `仓库：${warehouseMap.value.get(Number(invFilters.warehouseId)) ?? invFilters.warehouseId}` })
  }
  return chips
})

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'export',
    label: '导出 Excel',
    icon: Download,
    type: 'primary',
    loading: exporting.value,
    permission: 'report:export',
    onClick: handleExport
  },
  {
    key: 'refresh',
    label: '刷新数据',
    icon: RefreshCw,
    onClick: loadCurrentTab
  }
])

function profitRowTitle(row: GrossProfitRow): string {
  if (profitFilters.dimension === 'CUSTOMER') return row.customerName || row.label || row.name || '-'
  if (profitFilters.dimension === 'MONTH') return row.month || row.label || '-'
  return row.name || row.label || '-'
}

function initChart() {
  if (!chartEl.value) return
  if (!chart) {
    chart = echarts.init(chartEl.value)
  }
  if (!ro) {
    ro = new ResizeObserver(() => {
      chart?.resize()
    })
    ro.observe(chartEl.value)
  }
}

function renderChart() {
  if (!chart) return
  const dark = theme.isDark
  const axis = dark ? '#94a3b8' : '#64748b'
  const split = dark ? 'rgba(148,163,184,.12)' : 'rgba(148,163,184,.18)'
  const tooltipStyle = {
    backgroundColor: dark ? '#1e293b' : '#ffffff',
    borderColor: dark ? '#334155' : '#e2e8f0',
    textStyle: { color: dark ? '#e2e8f0' : '#0f172a', fontSize: 12 }
  }

  if (activeTab.value === 'GROSS_PROFIT') {
    const trend = profitReport.value.trend ?? []
    const fallbackList = (profitReport.value.list ?? []).slice(0, 10)
    const useTrend = trend.length > 0
    const labels = useTrend
      ? trend.map((t) => t.month)
      : fallbackList.map((r) => profitRowTitle(r))
    const salesData = useTrend
      ? trend.map((t) => toNumber(t.salesAmount))
      : fallbackList.map((r) => toNumber(r.salesAmount))
    const costData = useTrend
      ? trend.map((t) => toNumber(t.estCostAmount))
      : fallbackList.map((r) => toNumber(r.estCostAmount))
    const profitData = useTrend
      ? trend.map((t) => toNumber(t.grossProfit))
      : fallbackList.map((r) => toNumber(r.grossProfit))

    chart.setOption(
      {
        animationDuration: 500,
        tooltip: { trigger: 'axis', ...tooltipStyle },
        legend: { top: 0, textStyle: { color: axis, fontSize: 12 } },
        grid: { left: 10, right: 16, top: 38, bottom: 12, containLabel: true },
        xAxis: {
          type: 'category',
          data: labels,
          axisLine: { lineStyle: { color: split } },
          axisTick: { show: false },
          axisLabel: { color: axis, rotate: labels.length > 6 ? 20 : 0 }
        },
        yAxis: {
          type: 'value',
          axisLabel: {
            color: axis,
            formatter: (n: number) => `¥${Math.abs(n) >= 10000 ? (n / 10000).toFixed(1) + 'w' : n}`
          },
          splitLine: { lineStyle: { color: split, type: 'dashed' } }
        },
        series: [
          {
            name: '销售额',
            type: 'bar',
            barMaxWidth: 26,
            itemStyle: { color: '#6366f1', borderRadius: [6, 6, 0, 0] },
            data: salesData
          },
          {
            name: '估算成本',
            type: 'bar',
            barMaxWidth: 26,
            itemStyle: { color: '#94a3b8', borderRadius: [6, 6, 0, 0] },
            data: costData
          },
          {
            name: '估算毛利',
            type: 'line',
            smooth: 0.3,
            symbol: 'circle',
            symbolSize: 7,
            lineStyle: { width: 3, color: '#10b981' },
            itemStyle: { color: '#10b981' },
            data: profitData
          }
        ]
      },
      true
    )
  } else {
    const topRows = [...invRows.value]
      .sort((a, b) => toNumber(b.inboundQty) + toNumber(b.outboundQty) - (toNumber(a.inboundQty) + toNumber(a.outboundQty)))
      .slice(0, 10)
    const labels = topRows.map((r) => (r.name.length > 10 ? r.name.slice(0, 10) + '…' : r.name))
    chart.setOption(
      {
        animationDuration: 500,
        tooltip: { trigger: 'axis', ...tooltipStyle },
        legend: { top: 0, textStyle: { color: axis, fontSize: 12 } },
        grid: { left: 10, right: 16, top: 38, bottom: 12, containLabel: true },
        xAxis: {
          type: 'category',
          data: labels,
          axisLine: { lineStyle: { color: split } },
          axisTick: { show: false },
          axisLabel: { color: axis, rotate: labels.length > 5 ? 20 : 0 }
        },
        yAxis: {
          type: 'value',
          axisLabel: { color: axis },
          splitLine: { lineStyle: { color: split, type: 'dashed' } }
        },
        series: [
          {
            name: '本期入库',
            type: 'bar',
            barMaxWidth: 22,
            itemStyle: { color: '#10b981', borderRadius: [6, 6, 0, 0] },
            data: topRows.map((r) => toNumber(r.inboundQty))
          },
          {
            name: '本期出库',
            type: 'bar',
            barMaxWidth: 22,
            itemStyle: { color: '#f59e0b', borderRadius: [6, 6, 0, 0] },
            data: topRows.map((r) => toNumber(r.outboundQty))
          },
          {
            name: '期末结存',
            type: 'line',
            smooth: 0.25,
            symbolSize: 7,
            lineStyle: { width: 3, color: '#6366f1' },
            itemStyle: { color: '#6366f1' },
            data: topRows.map((r) => toNumber(r.closingQty))
          }
        ]
      },
      true
    )
  }
}

async function loadGrossProfit() {
  loading.value = true
  try {
    const [startDate, endDate] = profitDateRange.value?.length === 2 ? profitDateRange.value : defaultProfitRange()
    const res = await fetchGrossProfitReport({
      dimension: profitFilters.dimension,
      startDate,
      endDate,
      warehouseId: profitFilters.warehouseId || undefined
    })
    profitReport.value = {
      summary: res?.summary ?? { salesAmount: 0, estCostAmount: 0, grossProfit: 0, grossMarginPct: 0 },
      list: res?.list ?? [],
      trend: res?.trend ?? []
    }
    profitFilters.page = 1
    await nextTick()
    initChart()
    renderChart()
  } finally {
    loading.value = false
  }
}

async function loadInventorySummary() {
  loading.value = true
  try {
    invRows.value = await fetchInventorySummaryReport({
      month: invFilters.month || currentMonthStr(),
      warehouseId: invFilters.warehouseId || undefined,
      keyword: invFilters.keyword.trim() || undefined
    })
    invFilters.page = 1
    await nextTick()
    initChart()
    renderChart()
  } finally {
    loading.value = false
  }
}

function loadCurrentTab() {
  if (activeTab.value === 'GROSS_PROFIT') return loadGrossProfit()
  return loadInventorySummary()
}

function resetProfitFilters() {
  profitFilters.keyword = ''
  profitFilters.dimension = 'PRODUCT'
  profitFilters.warehouseId = ''
  profitDateRange.value = defaultProfitRange()
  loadGrossProfit()
}

function removeProfitChip(key: string) {
  if (key === 'dimension') profitFilters.dimension = 'PRODUCT'
  else if (key === 'warehouseId') profitFilters.warehouseId = ''
  else if (key === 'dateRange') profitDateRange.value = defaultProfitRange()
  loadGrossProfit()
}

function resetInvFilters() {
  invFilters.keyword = ''
  invFilters.month = currentMonthStr()
  invFilters.warehouseId = ''
  loadInventorySummary()
}

function removeInvChip(key: string) {
  if (key === 'month') invFilters.month = currentMonthStr()
  else if (key === 'warehouseId') invFilters.warehouseId = ''
  loadInventorySummary()
}

async function handleExport() {
  exporting.value = true
  try {
    if (activeTab.value === 'GROSS_PROFIT') {
      const [startDate, endDate] = profitDateRange.value?.length === 2 ? profitDateRange.value : defaultProfitRange()
      await exportReportExcel(
        {
          reportType: 'GROSS_PROFIT',
          dimension: profitFilters.dimension,
          startDate,
          endDate,
          warehouseId: profitFilters.warehouseId || undefined
        },
        `销售毛利分析_${startDate}_${endDate}.xlsx`
      )
    } else {
      await exportReportExcel(
        {
          reportType: 'INVENTORY_SUMMARY',
          month: invFilters.month || currentMonthStr(),
          warehouseId: invFilters.warehouseId || undefined,
          keyword: invFilters.keyword.trim() || undefined
        },
        `进销存汇总月报_${invFilters.month || currentMonthStr()}.xlsx`
      )
    }
    ElMessage.success('报表导出成功')
  } finally {
    exporting.value = false
  }
}

watch(activeTab, () => {
  loadCurrentTab()
})

watch(() => theme.isDark, () => {
  renderChart()
})

onMounted(async () => {
  try {
    warehouses.value = await fetchWarehouseOptions()
  } catch {
    warehouses.value = []
  }
  await nextTick()
  initChart()
  loadCurrentTab()
})

onBeforeUnmount(() => {
  ro?.disconnect()
  ro = null
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">BUSINESS INTELLIGENCE</div>
        <h1 class="page-title">经营与毛利报表</h1>
        <p class="page-sub">涵盖销售毛利多维度分析与进销存汇总月报，支持 ECharts 趋势可视化及 Excel 导出。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <div class="tab-bar erp-card">
      <button
        type="button"
        class="tab-btn erp-tap"
        :class="{ 'is-active': activeTab === 'GROSS_PROFIT' }"
        @click="activeTab = 'GROSS_PROFIT'"
      >
        <TrendingUp :size="16" /> 销售毛利分析
      </button>
      <button
        type="button"
        class="tab-btn erp-tap"
        :class="{ 'is-active': activeTab === 'INVENTORY_SUMMARY' }"
        @click="activeTab = 'INVENTORY_SUMMARY'"
      >
        <BarChart3 :size="16" /> 进销存汇总月报
      </button>
    </div>

    <section class="kpi-grid">
      <div
        v-for="c in (activeTab === 'GROSS_PROFIT' ? profitCards : invCards)"
        :key="c.key"
        class="erp-card kpi-card"
        :class="`tone-${c.tone}`"
      >
        <div class="kpi-top">
          <span class="kpi-label">{{ c.label }}</span>
          <span class="kpi-icon"><component :is="c.icon" :size="18" /></span>
        </div>
        <div class="kpi-value">{{ c.value }}</div>
        <div class="kpi-hint">{{ c.hint }}</div>
      </div>
    </section>

    <section class="erp-card chart-section">
      <div class="chart-head">
        <div>
          <h2 class="chart-title">
            {{ activeTab === 'GROSS_PROFIT' ? '销售额 / 成本与毛利趋势图' : `${invFilters.month} 商品出入库与期末库存 Top 10` }}
          </h2>
          <p class="chart-sub">
            {{ activeTab === 'GROSS_PROFIT' ? '柱状展示销售额与估算成本，折线展示估算毛利走势' : '按当月出入库活跃度排序，展示入库、出库与期末结存对比' }}
          </p>
        </div>
      </div>
      <div ref="chartEl" class="chart-canvas" />
    </section>

    <section v-if="activeTab === 'GROSS_PROFIT'" class="erp-card page-section">
      <MobileFilterBar
        v-model="profitFilters.keyword"
        placeholder="在当前结果中搜索商品 / 客户 / 月份"
        :chips="profitChips"
        title="筛选毛利分析"
        @search="profitFilters.page = 1"
        @confirm="loadGrossProfit"
        @reset="resetProfitFilters"
        @remove-chip="removeProfitChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">统计维度</label>
            <el-select v-model="profitFilters.dimension" class="w-full" @change="loadGrossProfit">
              <el-option label="按商品分析" value="PRODUCT" />
              <el-option label="按客户分析" value="CUSTOMER" />
              <el-option label="按月份分析" value="MONTH" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">仓库</label>
            <el-select v-model="profitFilters.warehouseId" placeholder="全部仓库" clearable class="w-full" @change="loadGrossProfit">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
          <div class="filter-item filter-date" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">日期区间</label>
            <el-date-picker
              v-model="profitDateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              class="w-full"
              @change="loadGrossProfit"
            />
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="pagedProfitList"
        :loading="loading"
        :total="filteredProfitList.length"
        v-model:page="profitFilters.page"
        v-model:page-size="profitFilters.pageSize"
        empty-text="所选条件下暂无毛利分析数据"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">毛利明细（{{ DIMENSION_LABELS[profitFilters.dimension] }}）<strong>{{ filteredProfitList.length }}</strong></span>
            <span class="toolbar-hint">毛利率 = 估算毛利 ÷ 销售额 × 100%</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column :label="profitFilters.dimension === 'CUSTOMER' ? '客户' : profitFilters.dimension === 'MONTH' ? '月份' : '商品'" min-width="190">
              <template #default="{ row }">
                <div class="font-medium">{{ profitRowTitle(row) }}</div>
                <div v-if="row.sku" class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }}</div>
              </template>
            </el-table-column>
            <el-table-column v-if="profitFilters.dimension === 'PRODUCT'" label="销售数量" width="120" align="right">
              <template #default="{ row }"><span class="num-text">{{ formatQty(row.salesQty) }}</span></template>
            </el-table-column>
            <el-table-column label="销售额" min-width="125" align="right">
              <template #default="{ row }"><span class="num-text font-medium">¥{{ formatMoney(row.salesAmount) }}</span></template>
            </el-table-column>
            <el-table-column label="参考采购成本" min-width="130" align="right">
              <template #default="{ row }"><span class="num-text text-[var(--erp-text-2)]">¥{{ formatMoney(row.estCostAmount) }}</span></template>
            </el-table-column>
            <el-table-column label="估算毛利" min-width="125" align="right">
              <template #default="{ row }">
                <span class="num-text font-semibold" :class="toNumber(row.grossProfit) >= 0 ? 'text-emerald-600' : 'text-rose-600'">
                  ¥{{ formatMoney(row.grossProfit) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="毛利率" width="110" align="right">
              <template #default="{ row }">
                <el-tag :type="toNumber(row.grossMarginPct) >= 20 ? 'success' : toNumber(row.grossMarginPct) >= 0 ? 'warning' : 'danger'" effect="light" round>
                  {{ toNumber(row.grossMarginPct).toFixed(2) }}%
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="font-semibold">{{ profitRowTitle(row) }}</div>
              <div v-if="row.sku" class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }}</div>
            </div>
            <el-tag :type="toNumber(row.grossMarginPct) >= 20 ? 'success' : toNumber(row.grossMarginPct) >= 0 ? 'warning' : 'danger'" size="small" round>
              {{ toNumber(row.grossMarginPct).toFixed(2) }}%
            </el-tag>
          </div>
          <div class="m-trio">
            <div class="trio-box"><span>销售额</span><strong>¥{{ formatMoney(row.salesAmount) }}</strong></div>
            <div class="trio-box"><span>估算成本</span><strong>¥{{ formatMoney(row.estCostAmount) }}</strong></div>
            <div class="trio-box is-ok"><span>估算毛利</span><strong>¥{{ formatMoney(row.grossProfit) }}</strong></div>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <section v-else class="erp-card page-section">
      <MobileFilterBar
        v-model="invFilters.keyword"
        placeholder="搜索商品 SKU 或名称"
        :chips="invChips"
        title="筛选进销存月报"
        @search="loadInventorySummary"
        @confirm="loadInventorySummary"
        @reset="resetInvFilters"
        @remove-chip="removeInvChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">统计月份</label>
            <el-date-picker
              v-model="invFilters.month"
              type="month"
              value-format="YYYY-MM"
              placeholder="选择月份"
              class="w-full"
              @change="loadInventorySummary"
            />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">仓库</label>
            <el-select v-model="invFilters.warehouseId" placeholder="全部仓库" clearable class="w-full" @change="loadInventorySummary">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="pagedInvRows"
        :loading="loading"
        :total="invRows.length"
        v-model:page="invFilters.page"
        v-model:page-size="invFilters.pageSize"
        empty-text="该月份暂无进销存汇总数据"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">{{ invFilters.month }} 进销存汇总 <strong>{{ invRows.length }}</strong></span>
            <span class="toolbar-hint">期末库存 = 期初库存 + 本期入库 − 本期出库</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column label="商品" min-width="200">
              <template #default="{ row }">
                <div class="font-medium">{{ row.name }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }} · {{ row.unit }}</div>
              </template>
            </el-table-column>
            <el-table-column label="期初库存" min-width="115" align="right">
              <template #default="{ row }"><span class="num-text">{{ formatQty(row.openingQty) }}</span></template>
            </el-table-column>
            <el-table-column label="本期入库" min-width="115" align="right">
              <template #default="{ row }"><span class="num-text text-emerald-600">+{{ formatQty(row.inboundQty) }}</span></template>
            </el-table-column>
            <el-table-column label="本期出库" min-width="115" align="right">
              <template #default="{ row }"><span class="num-text text-amber-600">-{{ formatQty(row.outboundQty) }}</span></template>
            </el-table-column>
            <el-table-column label="期末库存" min-width="120" align="right">
              <template #default="{ row }"><span class="num-text font-semibold text-[var(--erp-primary)]">{{ formatQty(row.closingQty) }}</span></template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="font-semibold">{{ row.name }}</div>
              <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }} · {{ row.unit }}</div>
            </div>
            <el-tag type="primary" size="small" effect="light" round>期末 {{ formatQty(row.closingQty) }}</el-tag>
          </div>
          <div class="m-trio">
            <div class="trio-box"><span>期初</span><strong>{{ formatQty(row.openingQty) }}</strong></div>
            <div class="trio-box is-ok"><span>本期入库</span><strong>+{{ formatQty(row.inboundQty) }}</strong></div>
            <div class="trio-box is-warn"><span>本期出库</span><strong>-{{ formatQty(row.outboundQty) }}</strong></div>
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

.tab-bar { padding: 6px; display: inline-flex; gap: 6px; align-self: flex-start; flex-wrap: wrap; }
.tab-btn {
  display: inline-flex; align-items: center; gap: 6px; padding: 9px 16px; border: 0; border-radius: 10px;
  background: transparent; color: var(--erp-text-2); font-size: 14px; font-weight: 600; cursor: pointer;
  transition: all .15s ease;
}
.tab-btn:hover { background: var(--erp-surface-2); color: var(--erp-text); }
.tab-btn.is-active { background: var(--erp-primary); color: #fff; }

.kpi-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; }
.kpi-card { padding: 16px 18px; display: flex; flex-direction: column; gap: 6px; }
.kpi-top { display: flex; align-items: center; justify-content: space-between; }
.kpi-label { font-size: 13px; color: var(--erp-text-2); font-weight: 500; }
.kpi-icon { width: 34px; height: 34px; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; }
.tone-indigo .kpi-icon { background: rgba(99, 102, 241, .12); color: #6366f1; }
.tone-emerald .kpi-icon { background: rgba(16, 185, 129, .12); color: #10b981; }
.tone-amber .kpi-icon { background: rgba(245, 158, 11, .14); color: #f59e0b; }
.tone-slate .kpi-icon { background: rgba(100, 116, 139, .14); color: #64748b; }
.kpi-value { font-size: 22px; font-weight: 700; font-variant-numeric: tabular-nums; line-height: 1.2; word-break: break-word; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.chart-section { padding: 16px 18px; display: flex; flex-direction: column; gap: 10px; }
.chart-title { margin: 0; font-size: 16px; font-weight: 600; }
.chart-sub { margin: 4px 0 0; font-size: 12px; color: var(--erp-text-3); }
.chart-canvas { width: 100%; height: 320px; }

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

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 8px; }
.m-trio { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin-top: 10px; }
.trio-box {
  padding: 8px 10px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 2px;
}
.trio-box span { font-size: 11px; color: var(--erp-text-3); }
.trio-box strong { font-size: 13px; font-variant-numeric: tabular-nums; }
.trio-box.is-ok { background: rgba(16, 185, 129, .12); color: #059669; }
.trio-box.is-warn { background: rgba(245, 158, 11, .14); color: #d97706; }

@media (max-width: 1024px) {
  .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 767px) {
  .kpi-grid { grid-template-columns: 1fr; }
  .tab-bar { width: 100%; }
  .tab-btn { flex: 1; justify-content: center; }
  .chart-canvas { height: 260px; }
}
</style>
