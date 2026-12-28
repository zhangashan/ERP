<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import {
  AlertTriangle, ArrowRight, Boxes, ClipboardCheck, Flame, Percent, RefreshCw, ShoppingBag,
  ShoppingCart, TrendingUp, Wallet
} from 'lucide-vue-next'
import { fetchDashboardSummary, fetchDashboardV2Overview } from '@/api/dashboard'
import type { DashboardSummary, DashboardV2Overview, LowStockItem } from '@/types/api'
import { formatMoney, formatQty, formatTodayGreeting, toNumber } from '@/utils/format'
import { useThemeStore } from '@/stores/theme'
import { useAuthStore } from '@/stores/auth'

echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

const router = useRouter()
const theme = useThemeStore()
const auth = useAuthStore()

const summary = ref<(DashboardSummary & Partial<DashboardV2Overview>) | null>(null)
const v2 = ref<DashboardV2Overview | null>(null)
const loading = ref(false)
const failed = ref(false)
const chartEl = ref<HTMLDivElement>()
let chart: echarts.ECharts | null = null
let ro: ResizeObserver | null = null

const greeting = computed(() => formatTodayGreeting(summary.value?.todayDate))

const overview = computed<DashboardV2Overview>(() => ({
  monthSalesAmount: v2.value?.monthSalesAmount ?? summary.value?.monthSalesAmount,
  monthEstGrossProfit: v2.value?.monthEstGrossProfit ?? summary.value?.monthEstGrossProfit,
  monthGrossMarginPct: v2.value?.monthGrossMarginPct ?? summary.value?.monthGrossMarginPct,
  todoCounts: v2.value?.todoCounts ?? summary.value?.todoCounts,
  topSellingProducts: v2.value?.topSellingProducts ?? summary.value?.topSellingProducts ?? [],
  lowStockItems: v2.value?.lowStockItems ?? summary.value?.lowStockItems ?? []
}))

const cards = computed(() => {
  const s = summary.value
  const v = (x: unknown) => (s ? String(x ?? 0) : '--')
  return [
    { key: 'sales', label: '今日销售额', tag: 'TODAY', value: s ? formatMoney(s.todaySalesAmount) : '--', prefix: '¥', hint: '今日已付款及已发货订单金额', icon: Wallet, tone: 'indigo' },
    { key: 'orders', label: '今日新增订单', tag: 'ORDERS', value: v(s?.todayOrderCount), suffix: '单', hint: '今日创建的非取消订单', icon: ShoppingCart, tone: 'violet' },
    { key: 'low', label: '库存预警商品', tag: 'STOCK', value: v(s?.lowStockProductCount), suffix: '个', hint: `可用库存 ≤ ${toNumber(s?.lowStockThreshold ?? 50)} 件的商品`, icon: AlertTriangle, tone: 'amber' },
    { key: 'total', label: '总商品数', tag: 'TOTAL', value: v(s?.totalProductCount), suffix: '个', hint: '系统内商品档案总数', icon: Boxes, tone: 'slate' }
  ]
})

const monthMarginPct = computed(() => {
  if (overview.value.monthGrossMarginPct !== undefined && overview.value.monthGrossMarginPct !== null) {
    return toNumber(overview.value.monthGrossMarginPct)
  }
  const sales = toNumber(overview.value.monthSalesAmount)
  const profit = toNumber(overview.value.monthEstGrossProfit)
  return sales > 0 ? (profit / sales) * 100 : 0
})

const todoItems = computed(() => {
  const t = overview.value.todoCounts ?? {}
  return [
    { key: 'draftPurchases', label: '待入库采购草稿', count: Number(t.draftPurchases ?? 0), path: '/purchase', tone: 'indigo' },
    { key: 'pendingShipSales', label: '待发货销售单', count: Number(t.pendingShipSales ?? 0), path: '/sales', tone: 'violet' },
    { key: 'unpaidReceivables', label: '未结应收账单', count: Number(t.unpaidReceivables ?? 0), path: '/finance/receivables', tone: 'emerald' },
    { key: 'unpaidPayables', label: '未结应付账单', count: Number(t.unpaidPayables ?? 0), path: '/finance/payables', tone: 'amber' }
  ]
})

const topProducts = computed(() => {
  const list = (overview.value.topSellingProducts ?? []).slice(0, 5)
  const maxAmt = Math.max(...list.map((x) => toNumber(x.salesAmount)), 1)
  return list.map((item, idx) => ({
    ...item,
    rank: idx + 1,
    pct: Math.min(100, Math.max(6, Math.round((toNumber(item.salesAmount) / maxAmt) * 100)))
  }))
})

const lowStockList = computed(() => overview.value.lowStockItems ?? [])

function goReplenish(item: LowStockItem) {
  router.push({
    path: '/purchase',
    query: {
      action: 'create',
      productId: String(item.productId),
      warehouseId: String(item.warehouseId)
    }
  })
}

function renderChart() {
  if (!chart) return
  const dark = theme.isDark
  const trend = summary.value?.salesTrend ?? []
  const axis = dark ? '#64748b' : '#94a3b8'
  const split = dark ? 'rgba(148,163,184,.1)' : 'rgba(148,163,184,.18)'
  chart.setOption({
    animationDuration: 600,
    grid: { left: 8, right: 16, top: 24, bottom: 8, containLabel: true },
    tooltip: {
      trigger: 'axis',
      backgroundColor: dark ? '#1e293b' : '#fff',
      borderColor: dark ? '#334155' : '#e2e8f0',
      textStyle: { color: dark ? '#e2e8f0' : '#0f172a', fontSize: 12 },
      axisPointer: { type: 'line', lineStyle: { color: '#818cf8', type: 'dashed' } },
      formatter: (params: unknown) => {
        const p = (params as { dataIndex: number }[])[0]
        const point = trend[p.dataIndex]
        return `${point.date}<br/>销售额：¥${formatMoney(point.amount)}<br/>订单数：${point.orderCount ?? 0}`
      }
    },
    xAxis: {
      type: 'category', boundaryGap: false,
      data: trend.map((t) => t.date.slice(5).replace('-', '/')),
      axisLine: { lineStyle: { color: split } }, axisTick: { show: false }, axisLabel: { color: axis }
    },
    yAxis: {
      type: 'value', min: 0,
      axisLabel: { color: axis, formatter: (n: number) => `¥${n >= 10000 ? (n / 10000).toFixed(1) + 'w' : n}` },
      splitLine: { lineStyle: { color: split, type: 'dashed' } }
    },
    series: [{
      type: 'line', smooth: 0.35, symbol: 'circle', symbolSize: 7, showSymbol: true,
      data: trend.map((t) => toNumber(t.amount)),
      lineStyle: { width: 3, color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [{ offset: 0, color: '#6366f1' }, { offset: 1, color: '#8b5cf6' }]) },
      itemStyle: { color: '#6366f1', borderColor: dark ? '#111827' : '#fff', borderWidth: 2 },
      areaStyle: { color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [{ offset: 0, color: dark ? 'rgba(99,102,241,.38)' : 'rgba(99,102,241,.26)' }, { offset: 1, color: 'rgba(124,58,237,0)' }]) }
    }]
  }, true)
}

async function load() {
  loading.value = true
  failed.value = false
  try {
    const [sumRes, v2Res] = await Promise.allSettled([fetchDashboardSummary(), fetchDashboardV2Overview()])
    if (sumRes.status === 'fulfilled') summary.value = sumRes.value
    else failed.value = true
    if (v2Res.status === 'fulfilled') v2.value = v2Res.value
  } finally {
    loading.value = false
  }
}

watch(summary, renderChart)
watch(() => theme.isDark, renderChart)

onMounted(() => {
  if (chartEl.value) {
    chart = echarts.init(chartEl.value)
    ro = new ResizeObserver(() => chart?.resize())
    ro.observe(chartEl.value)
    renderChart()
  }
  load()
})
onBeforeUnmount(() => {
  ro?.disconnect()
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div class="dash">
    <header class="dash-head">
      <div>
        <div class="dash-eyebrow">BUSINESS OVERVIEW</div>
        <h1>经营概览</h1>
        <p>{{ greeting }}，{{ auth.user?.displayName || '欢迎回来' }}。这里汇总今天的销售、毛利、待办与库存预警情况。</p>
      </div>
      <button type="button" class="erp-btn" :disabled="loading" @click="load">
        <RefreshCw :size="16" :class="{ spin: loading }" />刷新数据
      </button>
    </header>

    <div v-if="failed && !summary" class="dash-error erp-card" role="alert">
      看板数据加载失败。<button type="button" class="erp-btn" @click="load">重试</button>
    </div>

    <section class="dash-cards" aria-label="核心指标">
      <article v-for="c in cards" :key="c.key" class="metric erp-card" :class="`tone-${c.tone}`">
        <div class="metric-top">
          <span class="metric-icon"><component :is="c.icon" :size="18" /></span>
          <span class="metric-tag">{{ c.tag }}</span>
        </div>
        <div class="metric-label">{{ c.label }}</div>
        <div class="metric-value">
          <small v-if="c.prefix">{{ c.prefix }}</small>{{ c.value }}<small v-if="c.suffix" class="suffix">{{ c.suffix }}</small>
        </div>
        <div class="metric-hint">{{ c.hint }}</div>
      </article>
    </section>

    <!-- V2 本月毛利 + 待办单据提醒 -->
    <section class="dash-v2-row" aria-label="本月经营与待办提醒">
      <article class="profit-card erp-card">
        <div class="panel-head">
          <div>
            <div class="dash-eyebrow muted">MONTHLY PROFITABILITY</div>
            <h2>本月销售额与估算毛利</h2>
          </div>
          <span class="margin-pill" :class="{ good: monthMarginPct >= 25, warn: monthMarginPct < 15 }">
            <Percent :size="13" />毛利率 {{ monthMarginPct.toFixed(2) }}%
          </span>
        </div>
        <div class="profit-grid">
          <div class="profit-item">
            <span class="profit-label"><TrendingUp :size="14" />本月销售额</span>
            <strong class="profit-val">¥{{ overview.monthSalesAmount !== undefined ? formatMoney(overview.monthSalesAmount) : '--' }}</strong>
          </div>
          <div class="profit-item">
            <span class="profit-label"><Wallet :size="14" />本月估算毛利</span>
            <strong class="profit-val is-green">¥{{ overview.monthEstGrossProfit !== undefined ? formatMoney(overview.monthEstGrossProfit) : '--' }}</strong>
          </div>
        </div>
      </article>

      <article class="todo-card erp-card">
        <div class="panel-head">
          <div>
            <div class="dash-eyebrow muted">ACTION REQUIRED</div>
            <h2>待办单据提醒</h2>
          </div>
          <ClipboardCheck :size="18" class="panel-icon" />
        </div>
        <div class="todo-grid">
          <button
            v-for="item in todoItems"
            :key="item.key"
            type="button"
            class="todo-item erp-tap"
            :class="`tone-${item.tone}`"
            @click="router.push(item.path)"
          >
            <span class="todo-num">{{ item.count }}</span>
            <span class="todo-label">{{ item.label }}</span>
            <ArrowRight :size="14" class="todo-arrow" />
          </button>
        </div>
      </article>
    </section>

    <section class="trend erp-card" aria-label="近 7 天销售趋势">
      <div class="trend-head">
        <div>
          <div class="dash-eyebrow muted">SALES TREND · 7 DAYS</div>
          <h2>近 7 天销售趋势</h2>
        </div>
        <div class="trend-total">
          <span>近 7 天合计</span>
          <strong>¥{{ summary ? formatMoney(summary.sevenDaysSalesTotal) : '--' }}</strong>
        </div>
      </div>
      <div ref="chartEl" class="trend-chart" role="img" aria-label="近 7 天销售趋势折线图" />
    </section>

    <!-- V2 热销 Top5 + 低库存明细一键补货 -->
    <section class="dash-bottom-grid" aria-label="热销排行与低库存明细">
      <article class="panel erp-card">
        <div class="panel-head">
          <div>
            <div class="dash-eyebrow muted">TOP SELLING · TOP 5</div>
            <h2>热销商品 Top 5</h2>
          </div>
          <Flame :size="18" class="panel-icon is-hot" />
        </div>
        <div v-if="!topProducts.length" class="panel-empty">暂无热销商品数据</div>
        <ul v-else class="top-list">
          <li v-for="p in topProducts" :key="p.productId" class="top-row">
            <div class="top-info">
              <span class="top-rank" :class="{ gold: p.rank <= 3 }">{{ p.rank }}</span>
              <div class="min-w-0 flex-1">
                <div class="top-name">{{ p.name }}</div>
                <div class="top-sku">{{ p.sku }} · 销量 {{ formatQty(p.salesQty) }}</div>
              </div>
              <strong class="top-amt">¥{{ formatMoney(p.salesAmount) }}</strong>
            </div>
            <div class="top-bar"><span class="top-bar-fill" :style="{ width: `${p.pct}%` }" /></div>
          </li>
        </ul>
      </article>

      <article class="panel erp-card">
        <div class="panel-head">
          <div>
            <div class="dash-eyebrow muted">LOW STOCK ALERTS</div>
            <h2>低库存明细</h2>
          </div>
          <span class="alert-badge" v-if="lowStockList.length">{{ lowStockList.length }} 项预警</span>
        </div>
        <div v-if="!lowStockList.length" class="panel-empty">当前所有仓库库存健康，无低库存预警</div>
        <div v-else class="low-list">
          <div v-for="item in lowStockList" :key="`${item.warehouseId}-${item.productId}`" class="low-row">
            <div class="min-w-0 flex-1">
              <div class="low-title">
                <span class="low-name">{{ item.name }}</span>
                <span class="low-wh">{{ item.warehouseName }}</span>
              </div>
              <div class="low-meta">
                <span>{{ item.sku }}</span>
                <span class="low-stock">可用 <strong>{{ formatQty(item.availableStock) }}</strong> / 阈值 {{ formatQty(item.threshold) }}</span>
              </div>
            </div>
            <button type="button" class="erp-btn erp-btn--primary low-btn" @click="goReplenish(item)">
              <ShoppingBag :size="14" />采购补货
            </button>
          </div>
        </div>
      </article>
    </section>
  </div>
</template>

<style scoped>
.dash { max-width: 1400px; margin: 0 auto; display: flex; flex-direction: column; gap: 20px; }
.dash-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
.dash-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.dash-eyebrow.muted { color: var(--erp-text-3); }
.dash-head h1 { margin: 6px 0; font-size: 28px; font-weight: 750; color: var(--erp-text); }
.dash-head p { margin: 0; font-size: 14px; color: var(--erp-text-2); }
.spin { animation: spin .8s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }
.dash-error { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 12px 16px; color: #ef4444; font-size: 14px; }
.dash-cards { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; }
.metric { position: relative; overflow: hidden; padding: 18px 20px; --tone: #6366f1; }
.metric::after { content: ''; position: absolute; right: -40px; bottom: -50px; width: 140px; height: 140px; border-radius: 50%; background: var(--tone); opacity: .07; }
.tone-violet { --tone: #7c3aed; }
.tone-amber { --tone: #f59e0b; }
.tone-slate { --tone: #64748b; }
.tone-emerald { --tone: #10b981; }
.metric-top { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.metric-icon { width: 36px; height: 36px; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; color: var(--tone); background: color-mix(in srgb, var(--tone) 12%, transparent); }
.metric-tag { font-size: 10px; letter-spacing: .12em; color: var(--erp-text-3); }
.metric-label { font-size: 13px; color: var(--erp-text-2); }
.metric-value { margin: 6px 0; font-size: 28px; font-weight: 700; color: var(--erp-text); font-variant-numeric: tabular-nums; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.metric-value small { font-size: 15px; font-weight: 500; color: var(--erp-text-2); margin-right: 3px; }
.metric-value small.suffix { margin: 0 0 0 4px; font-size: 13px; }
.metric-hint { font-size: 12px; color: var(--erp-text-3); }

.dash-v2-row { display: grid; grid-template-columns: 1fr 1.25fr; gap: 16px; }
.profit-card, .todo-card, .panel { padding: 20px 22px; }
.panel-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; margin-bottom: 16px; }
.panel-head h2, .trend h2 { margin: 4px 0 0; font-size: 17px; font-weight: 650; color: var(--erp-text); }
.panel-icon { color: var(--erp-primary); flex-shrink: 0; }
.panel-icon.is-hot { color: #f97316; }
.margin-pill { display: inline-flex; align-items: center; gap: 4px; font-size: 12px; font-weight: 700; padding: 4px 10px; border-radius: 999px; background: var(--erp-primary-soft); color: var(--erp-primary); }
.margin-pill.good { background: rgba(16, 185, 129, .14); color: #059669; }
.margin-pill.warn { background: rgba(245, 158, 11, .14); color: #d97706; }
.profit-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 14px; }
.profit-item { padding: 14px 16px; border-radius: 12px; background: var(--erp-surface-2); display: flex; flex-direction: column; gap: 6px; }
.profit-label { display: inline-flex; align-items: center; gap: 6px; font-size: 12px; color: var(--erp-text-2); }
.profit-val { font-size: 22px; font-weight: 750; color: var(--erp-text); font-variant-numeric: tabular-nums; }
.profit-val.is-green { color: #10b981; }

.todo-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; }
.todo-item {
  --tone: #6366f1;
  border: 1px solid var(--erp-border); border-radius: 12px; background: var(--erp-surface-2);
  padding: 12px 14px; display: flex; align-items: center; gap: 10px; cursor: pointer; text-align: left;
  transition: border-color .15s ease, transform .15s ease;
}
.todo-item:hover { border-color: var(--tone); transform: translateY(-1px); }
.todo-num { font-size: 20px; font-weight: 750; color: var(--tone); font-variant-numeric: tabular-nums; min-width: 28px; }
.todo-label { flex: 1; font-size: 13px; font-weight: 500; color: var(--erp-text); }
.todo-arrow { color: var(--erp-text-3); flex-shrink: 0; }

.trend { padding: 20px 22px; }
.trend-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; }
.trend-total { display: flex; flex-direction: column; align-items: flex-end; }
.trend-total span { font-size: 12px; color: var(--erp-text-3); }
.trend-total strong { font-size: 20px; color: var(--erp-primary); font-variant-numeric: tabular-nums; }
.trend-chart { width: 100%; height: 340px; margin-top: 8px; }

.dash-bottom-grid { display: grid; grid-template-columns: 1fr 1.15fr; gap: 16px; }
.panel-empty { padding: 28px 12px; text-align: center; font-size: 13px; color: var(--erp-text-3); }
.top-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
.top-row { display: flex; flex-direction: column; gap: 6px; }
.top-info { display: flex; align-items: center; gap: 10px; }
.top-rank { width: 22px; height: 22px; border-radius: 6px; background: var(--erp-surface-2); color: var(--erp-text-2); font-size: 12px; font-weight: 700; display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; }
.top-rank.gold { background: var(--erp-primary-soft); color: var(--erp-primary); }
.top-name { font-size: 13px; font-weight: 600; color: var(--erp-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.top-sku { font-size: 12px; color: var(--erp-text-3); }
.top-amt { font-size: 14px; font-weight: 700; color: var(--erp-text); font-variant-numeric: tabular-nums; flex-shrink: 0; }
.top-bar { height: 6px; border-radius: 999px; background: var(--erp-surface-2); overflow: hidden; }
.top-bar-fill { display: block; height: 100%; border-radius: 999px; background: linear-gradient(90deg, #6366f1, #8b5cf6); }

.alert-badge { font-size: 12px; font-weight: 600; color: #d97706; background: rgba(245, 158, 11, .14); padding: 3px 10px; border-radius: 999px; }
.low-list { display: flex; flex-direction: column; gap: 10px; max-height: 320px; overflow-y: auto; }
.low-row {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
  padding: 12px 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.low-title { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.low-name { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.low-wh { font-size: 11px; color: var(--erp-text-2); background: var(--erp-surface); padding: 1px 8px; border-radius: 999px; border: 1px solid var(--erp-border); }
.low-meta { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; font-size: 12px; color: var(--erp-text-3); margin-top: 4px; }
.low-stock strong { color: #ef4444; font-variant-numeric: tabular-nums; }
.low-btn { flex-shrink: 0; height: 34px; font-size: 12px; padding: 0 12px; }

@media (max-width: 1100px) {
  .dash-cards { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .dash-v2-row, .dash-bottom-grid { grid-template-columns: 1fr; }
}
@media (max-width: 767.98px) {
  .dash { gap: 14px; }
  .dash-head { flex-direction: column; align-items: stretch; }
  .dash-head h1 { font-size: 22px; }
  .dash-cards { gap: 10px; }
  .metric, .profit-card, .todo-card, .panel, .trend { padding: 14px; }
  .metric-value { font-size: 20px; }
  .metric-tag { display: none; }
  .profit-grid, .todo-grid { grid-template-columns: 1fr; }
  .trend-chart { height: 250px; }
  .low-row { flex-direction: column; align-items: stretch; }
  .low-btn { width: 100%; }
}
</style>
