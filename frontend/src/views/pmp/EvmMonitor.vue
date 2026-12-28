<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import * as echarts from 'echarts'
import { Camera, Plus, RefreshCw, Trash2, TrendingUp } from 'lucide-vue-next'
import {
  createEvmSnapshot,
  createProjectCost,
  deleteProjectCost,
  fetchPmpProjects,
  fetchPmpTasks,
  fetchProjectCosts,
  fetchProjectEvm
} from '@/api/pmp'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import {
  COST_TYPE_MAP,
  formatMoney,
  toNum,
  type CostType,
  type EvmReport,
  type PmpCostEntry,
  type PmpCostPayload,
  type PmpProject,
  type PmpTask
} from '@/types/pmp'

const route = useRoute()

const projects = ref<PmpProject[]>([])
const projectId = ref<number | ''>('')
const projectTasks = ref<PmpTask[]>([])

const evmLoading = ref(false)
const snapshotLoading = ref(false)
const evm = ref<EvmReport | null>(null)

const costLoading = ref(false)
const costList = ref<PmpCostEntry[]>([])
const costTotal = ref(0)

const costQuery = reactive<{
  keyword: string
  costType: CostType | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  keyword: '',
  costType: '',
  startDate: '',
  endDate: '',
  page: 1,
  pageSize: 10
})

// ECharts 实例与容器
const sCurveEl = ref<HTMLDivElement | null>(null)
const pieEl = ref<HTMLDivElement | null>(null)
let sCurveChart: echarts.ECharts | null = null
let pieChart: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

function flattenTasks(nodes: PmpTask[], out: PmpTask[] = []): PmpTask[] {
  for (const t of nodes) {
    out.push(t)
    if (t.children?.length) flattenTasks(t.children, out)
  }
  return out
}

function getIndexTone(val: number): 'green' | 'yellow' | 'red' {
  if (val >= 1) return 'green'
  if (val >= 0.9) return 'yellow'
  return 'red'
}

const TONE_CLASSES: Record<'green' | 'yellow' | 'red' | 'neutral', { border: string; value: string; badge: string; label: string }> = {
  green: {
    border: 'border-emerald-200 bg-emerald-50/40',
    value: 'text-emerald-700',
    badge: 'bg-emerald-100 text-emerald-800',
    label: '健康'
  },
  yellow: {
    border: 'border-amber-200 bg-amber-50/40',
    value: 'text-amber-700',
    badge: 'bg-amber-100 text-amber-800',
    label: '预警'
  },
  red: {
    border: 'border-rose-200 bg-rose-50/40',
    value: 'text-rose-700',
    badge: 'bg-rose-100 text-rose-800',
    label: '告警'
  },
  neutral: {
    border: 'border-slate-200 bg-white',
    value: 'text-slate-900',
    badge: 'bg-slate-100 text-slate-600',
    label: '基准'
  }
}

const evmCards = computed(() => {
  const r = evm.value
  const bac = toNum(r?.bac)
  const pv = toNum(r?.pv)
  const ev = toNum(r?.ev)
  const ac = toNum(r?.ac)
  const sv = toNum(r?.sv)
  const cv = toNum(r?.cv)
  const spi = toNum(r?.spi, 1)
  const cpi = toNum(r?.cpi, 1)
  const eac = toNum(r?.eac)
  const etc = toNum(r?.etc)
  const vac = toNum(r?.vac)

  return [
    {
      key: 'bac',
      code: 'BAC',
      label: '完工预算',
      value: formatMoney(bac),
      sub: '项目批准总预算基线',
      tone: 'neutral' as const
    },
    {
      key: 'pv',
      code: 'PV',
      label: '计划价值',
      value: formatMoney(pv),
      sub: '截止今日应完成工作价值',
      tone: 'neutral' as const
    },
    {
      key: 'ev',
      code: 'EV',
      label: '挣值',
      value: formatMoney(ev),
      sub: `实际已完成工作价值 (${bac > 0 ? ((ev / bac) * 100).toFixed(1) : '0.0'}%)`,
      tone: ev >= pv ? ('green' as const) : ('yellow' as const)
    },
    {
      key: 'ac',
      code: 'AC',
      label: '实际成本',
      value: formatMoney(ac),
      sub: '人力工时 + 成本台账 + 采购入库',
      tone: ac <= ev ? ('green' as const) : ('red' as const)
    },
    {
      key: 'spi',
      code: 'SPI',
      label: '进度绩效指数',
      value: spi.toFixed(2),
      sub: `SV 进度偏差：${sv >= 0 ? '+' : ''}${formatMoney(sv)}`,
      tone: getIndexTone(spi)
    },
    {
      key: 'cpi',
      code: 'CPI',
      label: '成本绩效指数',
      value: cpi.toFixed(2),
      sub: `CV 成本偏差：${cv >= 0 ? '+' : ''}${formatMoney(cv)}`,
      tone: getIndexTone(cpi)
    },
    {
      key: 'eac',
      code: 'EAC',
      label: '完工估算',
      value: formatMoney(eac),
      sub: `ETC 完工尚需：${formatMoney(etc)}`,
      tone: eac <= bac ? ('green' as const) : eac <= bac * 1.1 ? ('yellow' as const) : ('red' as const)
    },
    {
      key: 'vac',
      code: 'VAC',
      label: '完工偏差',
      value: `${vac >= 0 ? '+' : ''}${formatMoney(vac)}`,
      sub: vac >= 0 ? '预计结余预算' : '预计超支风险',
      tone: vac >= 0 ? ('green' as const) : ('red' as const)
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (costQuery.costType) chips.push({ key: 'costType', label: `类型：${COST_TYPE_MAP[costQuery.costType].label}` })
  if (costQuery.startDate) chips.push({ key: 'startDate', label: `起始：${costQuery.startDate}` })
  if (costQuery.endDate) chips.push({ key: 'endDate', label: `截止：${costQuery.endDate}` })
  return chips
})

function clearChip(key: string) {
  if (key === 'costType') costQuery.costType = ''
  if (key === 'startDate') costQuery.startDate = ''
  if (key === 'endDate') costQuery.endDate = ''
  costQuery.page = 1
  loadCosts()
}

function resetCostQuery() {
  costQuery.keyword = ''
  costQuery.costType = ''
  costQuery.startDate = ''
  costQuery.endDate = ''
  costQuery.page = 1
  loadCosts()
}

const displayCostList = computed(() => {
  const kw = costQuery.keyword.trim().toLowerCase()
  if (!kw) return costList.value
  return costList.value.filter(
    (c) =>
      (c.description || '').toLowerCase().includes(kw) ||
      (c.refOrderNo || '').toLowerCase().includes(kw)
  )
})

function renderCharts() {
  const r = evm.value
  if (sCurveEl.value) {
    if (!sCurveChart) sCurveChart = echarts.init(sCurveEl.value)
    const points = r?.sCurve ?? []
    const dates = points.map((p) => p.snapshotDate)
    const pvArr = points.map((p) => toNum(p.pv))
    const evArr = points.map((p) => toNum(p.ev))
    const acArr = points.map((p) => toNum(p.ac))
    const bacVal = toNum(r?.bac)

    sCurveChart.setOption({
      tooltip: { trigger: 'axis' },
      legend: { bottom: 0, data: ['PV 计划价值', 'EV 挣值', 'AC 实际成本'] },
      grid: { top: 24, left: 60, right: 24, bottom: 42 },
      xAxis: { type: 'category', data: dates, boundaryGap: false },
      yAxis: {
        type: 'value',
        axisLabel: {
          formatter: (v: number) => (v >= 10000 ? `${(v / 10000).toFixed(1)}w` : String(v))
        }
      },
      series: [
        {
          name: 'PV 计划价值',
          type: 'line',
          smooth: true,
          data: pvArr,
          itemStyle: { color: '#3b82f6' },
          lineStyle: { width: 2.5, type: 'dashed' },
          markLine:
            bacVal > 0
              ? {
                  silent: true,
                  symbol: 'none',
                  label: { formatter: `BAC ${formatMoney(bacVal)}`, position: 'insideEndTop' },
                  lineStyle: { color: '#94a3b8', type: 'dotted' },
                  data: [{ yAxis: bacVal }]
                }
              : undefined
        },
        {
          name: 'EV 挣值',
          type: 'line',
          smooth: true,
          data: evArr,
          itemStyle: { color: '#10b981' },
          lineStyle: { width: 3 },
          areaStyle: { color: 'rgba(16,185,129,0.08)' }
        },
        {
          name: 'AC 实际成本',
          type: 'line',
          smooth: true,
          data: acArr,
          itemStyle: { color: '#ef4444' },
          lineStyle: { width: 2.5 }
        }
      ]
    })
  }

  if (pieEl.value) {
    if (!pieChart) pieChart = echarts.init(pieEl.value)
    const breakdown = (r?.costBreakdown ?? []).map((item) => ({
      name: COST_TYPE_MAP[item.costType]?.label || item.costType,
      value: toNum(item.amount),
      itemStyle: { color: COST_TYPE_MAP[item.costType]?.color }
    }))

    pieChart.setOption({
      tooltip: {
        trigger: 'item',
        formatter: '{b}: ¥{c} ({d}%)'
      },
      legend: { bottom: 0 },
      series: [
        {
          name: '成本构成',
          type: 'pie',
          radius: ['45%', '72%'],
          center: ['50%', '44%'],
          itemStyle: { borderRadius: 6, borderColor: '#fff', borderWidth: 2 },
          label: { show: false },
          data: breakdown.length ? breakdown : [{ name: '暂无成本', value: 0 }]
        }
      ]
    })
  }
}

async function loadProjects() {
  const res = await fetchPmpProjects({ page: 1, pageSize: 100 })
  projects.value = res.list ?? []
  const qPid = Number(route.query.projectId)
  if (qPid && projects.value.some((p) => p.id === qPid)) {
    projectId.value = qPid
  } else if (projects.value.length > 0 && !projectId.value) {
    projectId.value = projects.value[0].id
  }
}

async function loadEvm() {
  if (!projectId.value) return
  evmLoading.value = true
  try {
    evm.value = await fetchProjectEvm(projectId.value)
    await nextTick()
    renderCharts()
  } finally {
    evmLoading.value = false
  }
}

async function loadCosts() {
  if (!projectId.value) return
  costLoading.value = true
  try {
    const res = await fetchProjectCosts(projectId.value, {
      costType: costQuery.costType,
      startDate: costQuery.startDate,
      endDate: costQuery.endDate,
      page: costQuery.page,
      pageSize: costQuery.pageSize
    })
    costList.value = res.list ?? []
    costTotal.value = res.total ?? 0
  } finally {
    costLoading.value = false
  }
}

async function loadTasksForSelect() {
  if (!projectId.value) return
  try {
    const res = await fetchPmpTasks(projectId.value, { view: 'FLAT' })
    const raw = Array.isArray(res) ? res : (res?.list ?? [])
    projectTasks.value = flattenTasks(raw)
  } catch {
    projectTasks.value = []
  }
}

async function refreshAll() {
  await Promise.all([loadEvm(), loadCosts(), loadTasksForSelect()])
}

async function handleCreateSnapshot() {
  if (!projectId.value) return
  snapshotLoading.value = true
  try {
    await createEvmSnapshot(projectId.value)
    ElMessage.success('今日 EVM 趋势快照已留存')
    await loadEvm()
  } finally {
    snapshotLoading.value = false
  }
}

// 成本录入弹窗
const costFormVisible = ref(false)
const costSaving = ref(false)
const costFormRef = ref<FormInstance>()
const costForm = reactive<PmpCostPayload>({
  taskId: null,
  costType: 'OUTSOURCE',
  amount: 0,
  incurredDate: new Date().toISOString().slice(0, 10),
  refOrderNo: '',
  description: ''
})

const costRules: FormRules = {
  costType: [{ required: true, message: '请选择成本类型', trigger: 'change' }],
  incurredDate: [{ required: true, message: '请选择发生日期', trigger: 'change' }]
}

function openCreateCost() {
  if (!projectId.value) {
    ElMessage.warning('请先选择项目')
    return
  }
  Object.assign(costForm, {
    taskId: null,
    costType: 'OUTSOURCE' as CostType,
    amount: 1000,
    incurredDate: new Date().toISOString().slice(0, 10),
    refOrderNo: '',
    description: ''
  })
  costFormVisible.value = true
}

async function submitCost() {
  if (!projectId.value) return
  const valid = await costFormRef.value?.validate().catch(() => false)
  if (!valid) return
  if (costForm.amount <= 0) {
    ElMessage.warning('成本金额必须大于 0')
    return
  }
  costSaving.value = true
  try {
    await createProjectCost(projectId.value, {
      ...costForm,
      refOrderNo: costForm.refOrderNo || null,
      description: costForm.description || null
    })
    ElMessage.success('成本记录已录入，EVM 已重算')
    costFormVisible.value = false
    await Promise.all([loadEvm(), loadCosts()])
  } finally {
    costSaving.value = false
  }
}

async function handleDeleteCost(row: PmpCostEntry) {
  await ElMessageBox.confirm(`确定删除 ${row.incurredDate} 的 ${formatMoney(row.amount)} 成本记录？`, '确认', {
    type: 'warning'
  })
  await deleteProjectCost(row.id)
  ElMessage.success('成本记录已删除')
  await Promise.all([loadEvm(), loadCosts()])
}

const mobileActions = computed<ActionItem[]>(() => [
  {
    key: 'add-cost',
    label: '录入成本',
    icon: Plus,
    type: 'primary',
    permission: 'pmp:evm:cost-add',
    onClick: openCreateCost
  },
  {
    key: 'snapshot',
    label: '留存快照',
    icon: Camera,
    permission: 'pmp:evm:cost-add',
    loading: snapshotLoading.value,
    onClick: handleCreateSnapshot
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: refreshAll
  }
])

watch(projectId, () => {
  costQuery.page = 1
  refreshAll()
})

onMounted(async () => {
  await loadProjects()
  if (projectId.value) await refreshAll()

  resizeObserver = new ResizeObserver(() => {
    sCurveChart?.resize()
    pieChart?.resize()
  })
  if (sCurveEl.value) resizeObserver.observe(sCurveEl.value)
  if (pieEl.value) resizeObserver.observe(pieEl.value)
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  sCurveChart?.dispose()
  sCurveChart = null
  pieChart?.dispose()
  pieChart = null
})
</script>

<template>
  <div class="space-y-4">
    <!-- 顶部栏 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="flex items-center gap-2 text-lg font-semibold text-slate-900">
          <TrendingUp class="h-5 w-5 text-indigo-600" />
          挣值管理（EVM）与项目成本监控
        </h2>
        <p class="mt-0.5 text-xs text-slate-500">
          PMP 监控过程组：实时计算 PV/EV/AC/SPI/CPI/EAC/ETC/VAC，可视化挣值 S 曲线与成本构成
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <el-select v-model="projectId" filterable placeholder="选择项目" style="width: 240px">
          <el-option v-for="p in projects" :key="p.id" :label="`${p.code} · ${p.name}`" :value="p.id" />
        </el-select>
        <div class="hidden items-center gap-2 sm:flex">
          <el-button :icon="RefreshCw" @click="refreshAll">刷新</el-button>
          <el-button
            v-permission="'pmp:evm:cost-add'"
            :icon="Camera"
            :loading="snapshotLoading"
            @click="handleCreateSnapshot"
          >
            留存今日快照
          </el-button>
          <el-button v-permission="'pmp:evm:cost-add'" type="primary" :icon="Plus" @click="openCreateCost">
            录入成本
          </el-button>
        </div>
      </div>
    </div>

    <!-- 8 张 EVM 核心指标卡 -->
    <div v-loading="evmLoading" class="grid grid-cols-2 gap-3 lg:grid-cols-4">
      <div
        v-for="card in evmCards"
        :key="card.key"
        class="rounded-xl border p-3.5 shadow-sm transition"
        :class="TONE_CLASSES[card.tone].border"
      >
        <div class="flex items-center justify-between gap-2">
          <span class="text-xs font-medium text-slate-600">{{ card.label }} ({{ card.code }})</span>
          <span class="rounded-full px-2 py-0.5 text-[10px] font-semibold" :class="TONE_CLASSES[card.tone].badge">
            {{ TONE_CLASSES[card.tone].label }}
          </span>
        </div>
        <div class="mt-1.5 font-mono text-xl font-bold" :class="TONE_CLASSES[card.tone].value">
          {{ card.value }}
        </div>
        <div class="mt-1 text-[11px] text-slate-500">{{ card.sub }}</div>
      </div>
    </div>

    <!-- ECharts S 曲线 + 成本构成环形图 -->
    <div class="grid grid-cols-1 gap-4 xl:grid-cols-3">
      <div class="rounded-xl border border-slate-200 bg-white p-4 shadow-sm xl:col-span-2">
        <div class="mb-2 flex items-center justify-between">
          <div>
            <h3 class="text-sm font-semibold text-slate-800">PV / EV / AC 挣值趋势 S 曲线</h3>
            <p class="text-xs text-slate-400">对比计划价值、挣值与实际成本曲线，直观洞察进度与成本偏差</p>
          </div>
        </div>
        <div ref="sCurveEl" class="h-72 w-full sm:h-80" />
      </div>

      <div class="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
        <div class="mb-2">
          <h3 class="text-sm font-semibold text-slate-800">项目实际成本构成</h3>
          <p class="text-xs text-slate-400">人力工时 / 物料采购 / 外包 / 其他费用占比</p>
        </div>
        <div ref="pieEl" class="h-72 w-full sm:h-80" />
      </div>
    </div>

    <!-- 成本台账筛选与表格 -->
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <h3 class="text-sm font-semibold text-slate-800">项目成本明细台账</h3>
      </div>

      <MobileFilterBar
        v-model="costQuery.keyword"
        placeholder="搜索费用说明或关联单号"
        :chips="filterChips"
        @search="loadCosts"
        @confirm="() => { costQuery.page = 1; loadCosts() }"
        @reset="resetCostQuery"
        @remove-chip="clearChip"
      >
        <template #filters>
          <el-select v-model="costQuery.costType" clearable placeholder="成本类型" style="width: 140px">
            <el-option v-for="(meta, k) in COST_TYPE_MAP" :key="k" :label="meta.label" :value="k" />
          </el-select>
          <el-date-picker
            v-model="costQuery.startDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="开始日期"
            style="width: 145px"
          />
          <el-date-picker
            v-model="costQuery.endDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="结束日期"
            style="width: 145px"
          />
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="displayCostList"
        :loading="costLoading"
        :total="costTotal"
        v-model:page="costQuery.page"
        v-model:page-size="costQuery.pageSize"
        @change="loadCosts"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe row-key="id">
            <el-table-column prop="incurredDate" label="发生日期" width="115" />
            <el-table-column label="成本类型" width="110" align="center">
              <template #default="{ row }">
                <el-tag :type="COST_TYPE_MAP[row.costType as CostType]?.tagType || 'info'" size="small">
                  {{ COST_TYPE_MAP[row.costType as CostType]?.label || row.costType }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="金额" width="135" align="right">
              <template #default="{ row }">
                <span class="font-mono font-semibold text-slate-900">{{ formatMoney(row.amount) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="refOrderNo" label="关联单号 / 凭证" width="155" />
            <el-table-column prop="description" label="费用说明" min-width="200" />
            <el-table-column prop="operatorName" label="登记人" width="100" />
            <el-table-column label="操作" width="80" align="center" fixed="right">
              <template #default="{ row }">
                <el-button
                  v-permission="'pmp:evm:cost-add'"
                  link
                  type="danger"
                  size="small"
                  :icon="Trash2"
                  @click="handleDeleteCost(row)"
                >
                  删除
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
            <div class="flex items-center justify-between gap-2">
              <el-tag :type="COST_TYPE_MAP[row.costType as CostType]?.tagType || 'info'" size="small">
                {{ COST_TYPE_MAP[row.costType as CostType]?.label }}
              </el-tag>
              <span class="font-mono text-base font-bold text-slate-900">{{ formatMoney(row.amount) }}</span>
            </div>
            <div class="text-xs text-slate-700">{{ row.description || '无说明' }}</div>
            <div class="flex items-center justify-between text-[11px] text-slate-400">
              <span>{{ row.incurredDate }} · {{ row.refOrderNo || '无单号' }}</span>
              <el-button
                v-permission="'pmp:evm:cost-add'"
                link
                type="danger"
                size="small"
                @click="handleDeleteCost(row)"
              >
                删除
              </el-button>
            </div>
          </div>
        </template>
      </ResponsiveDataView>
    </div>

    <!-- 录入成本弹窗 -->
    <ResponsiveDialog
      v-model="costFormVisible"
      title="录入项目成本"
      width="520px"
      confirm-text="保存成本"
      :loading="costSaving"
      @confirm="submitCost"
    >
      <el-form ref="costFormRef" :model="costForm" :rules="costRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="成本类型" prop="costType">
            <el-select v-model="costForm.costType" class="w-full">
              <el-option v-for="(meta, k) in COST_TYPE_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="发生日期" prop="incurredDate">
            <el-date-picker v-model="costForm.incurredDate" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
          <el-form-item label="成本金额 (元)">
            <el-input-number v-model="costForm.amount" :min="0.01" :step="500" :precision="2" class="!w-full" />
          </el-form-item>
          <el-form-item label="关联单号 / 发票号（可选）">
            <el-input v-model="costForm.refOrderNo" placeholder="如 PO-202612-001" />
          </el-form-item>
        </div>
        <el-form-item label="关联 WBS 任务（可选）">
          <el-select v-model="costForm.taskId" clearable filterable placeholder="不关联具体任务" class="w-full">
            <el-option v-for="t in projectTasks" :key="t.id" :label="`${t.wbsCode} ${t.title}`" :value="t.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="费用说明">
          <el-input v-model="costForm.description" type="textarea" :rows="2" placeholder="如：第三方老化测试费" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <MobileBottomActionBar :actions="mobileActions" :show-on-desktop="false" />
  </div>
</template>
