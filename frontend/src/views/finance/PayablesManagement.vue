<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { AlertTriangle, CheckCircle2, Clock, Download, Eye, PlusCircle, RefreshCw, Wallet } from 'lucide-vue-next'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import {
  BILL_STATUS_META,
  PAYMENT_METHOD_LABELS,
  PAYMENT_METHOD_OPTIONS,
  createFinancePayment,
  exportFinanceBillsExcel,
  fetchFinanceBillDetail,
  fetchFinanceBills,
  type FinanceBill,
  type FinanceBillDetail,
  type FinanceBillStatus,
  type FinanceSummary,
  type PaymentMethod
} from '@/api/finance'
import { formatMoney, toNumber } from '@/utils/format'

const BILL_TYPE = 'PAYABLE' as const

const loading = ref(false)
const exporting = ref(false)
const list = ref<FinanceBill[]>([])
const total = ref(0)
const summary = ref<FinanceSummary>({
  totalAmount: 0,
  paidAmount: 0,
  unpaidAmount: 0,
  overdueCount: 0
})
const dateRange = ref<[string, string] | null>(null)

const filters = reactive({
  counterpartyName: '',
  refOrderNo: '',
  status: '' as FinanceBillStatus | '',
  overdueOnly: false,
  page: 1,
  pageSize: 10
})

const payOpen = ref(false)
const paySubmitting = ref(false)
const payTarget = ref<FinanceBill | null>(null)
const payForm = reactive({
  amount: 0,
  paymentMethod: 'BANK' as PaymentMethod,
  paidAt: '',
  remark: ''
})

const detailOpen = ref(false)
const detailLoading = ref(false)
const currentDetail = ref<FinanceBillDetail | null>(null)

function nowDateTimeString(): string {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
}

function unpaidOf(bill: FinanceBill | null | undefined): number {
  if (!bill) return 0
  if (bill.unpaidAmount !== undefined && bill.unpaidAmount !== null) {
    return Math.max(0, toNumber(bill.unpaidAmount))
  }
  return Math.max(0, Number((toNumber(bill.totalAmount) - toNumber(bill.paidAmount)).toFixed(2)))
}

function isBillOverdue(bill: FinanceBill): boolean {
  if (bill.status === 'PAID') return false
  if (typeof bill.overdue === 'boolean') return bill.overdue
  if (!bill.dueDate) return false
  const today = new Date().toISOString().slice(0, 10)
  return bill.dueDate.slice(0, 10) < today
}

const kpiCards = computed(() => [
  {
    key: 'total',
    label: '总应付金额',
    value: `¥${formatMoney(summary.value.totalAmount)}`,
    hint: '当前筛选口径下账单总额',
    icon: Wallet,
    tone: 'indigo'
  },
  {
    key: 'paid',
    label: '已付金额',
    value: `¥${formatMoney(summary.value.paidAmount)}`,
    hint: '已核销登记的累计金额',
    icon: CheckCircle2,
    tone: 'emerald'
  },
  {
    key: 'unpaid',
    label: '未付余额',
    value: `¥${formatMoney(summary.value.unpaidAmount)}`,
    hint: '待继续核销的未结余额',
    icon: Clock,
    tone: 'amber'
  },
  {
    key: 'overdue',
    label: '逾期账单',
    value: `${summary.value.overdueCount ?? 0} 笔`,
    hint: filters.overdueOnly ? '当前仅看逾期账单（点击取消）' : '点击快速筛选逾期未结账单',
    icon: AlertTriangle,
    tone: 'rose'
  }
])

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.refOrderNo.trim()) {
    chips.push({ key: 'refOrderNo', label: `关联采购单：${filters.refOrderNo.trim()}` })
  }
  if (filters.status) {
    chips.push({ key: 'status', label: `状态：${BILL_STATUS_META[filters.status].label}` })
  }
  if (filters.overdueOnly) {
    chips.push({ key: 'overdueOnly', label: '仅看逾期账单' })
  }
  if (dateRange.value?.length === 2) {
    chips.push({ key: 'dateRange', label: `日期：${dateRange.value[0]} ~ ${dateRange.value[1]}` })
  }
  return chips
})

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'export',
    label: '导出对账单',
    icon: Download,
    type: 'primary',
    loading: exporting.value,
    permission: 'finance:ap:list',
    onClick: handleExport
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: loadList
  }
])

const payRemaining = computed(() => unpaidOf(payTarget.value))
const payAmountInvalid = computed(() => {
  const amt = toNumber(payForm.amount)
  return amt <= 0 || amt > payRemaining.value + 0.0001
})

function buildQueryParams() {
  return {
    billType: BILL_TYPE,
    status: filters.status || undefined,
    counterpartyName: filters.counterpartyName.trim() || undefined,
    refOrderNo: filters.refOrderNo.trim() || undefined,
    overdueOnly: filters.overdueOnly || undefined,
    startDate: dateRange.value?.[0] || undefined,
    endDate: dateRange.value?.[1] || undefined
  }
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchFinanceBills({
      ...buildQueryParams(),
      page: filters.page,
      pageSize: filters.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
    if (res.summary) {
      summary.value = res.summary
    } else {
      const totalAmt = list.value.reduce((s, b) => s + toNumber(b.totalAmount), 0)
      const paidAmt = list.value.reduce((s, b) => s + toNumber(b.paidAmount), 0)
      summary.value = {
        totalAmount: totalAmt,
        paidAmount: paidAmt,
        unpaidAmount: Math.max(0, totalAmt - paidAmt),
        overdueCount: list.value.filter(isBillOverdue).length
      }
    }
  } finally {
    loading.value = false
  }
}

function searchList() {
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.counterpartyName = ''
  filters.refOrderNo = ''
  filters.status = ''
  filters.overdueOnly = false
  dateRange.value = null
  filters.page = 1
  loadList()
}

function removeChip(key: string) {
  if (key === 'refOrderNo') filters.refOrderNo = ''
  else if (key === 'status') filters.status = ''
  else if (key === 'overdueOnly') filters.overdueOnly = false
  else if (key === 'dateRange') dateRange.value = null
  searchList()
}

function toggleOverdueFilter() {
  filters.overdueOnly = !filters.overdueOnly
  searchList()
}

async function handleExport() {
  exporting.value = true
  try {
    await exportFinanceBillsExcel(buildQueryParams(), '应付账款对账单.xlsx')
    ElMessage.success('对账单导出成功')
  } finally {
    exporting.value = false
  }
}

function openPayDialog(bill: FinanceBill) {
  payTarget.value = bill
  payForm.amount = unpaidOf(bill)
  payForm.paymentMethod = 'BANK'
  payForm.paidAt = nowDateTimeString()
  payForm.remark = ''
  payOpen.value = true
}

function fillFullRemaining() {
  payForm.amount = payRemaining.value
}

async function submitPayment() {
  if (!payTarget.value) return
  if (payAmountInvalid.value) {
    ElMessage.warning(`付款金额必须大于 0 且不超过剩余未结金额 ¥${formatMoney(payRemaining.value)}`)
    return
  }
  if (!payForm.paidAt) {
    ElMessage.warning('请选择付款时间')
    return
  }
  paySubmitting.value = true
  try {
    await createFinancePayment(payTarget.value.id, {
      amount: Number(toNumber(payForm.amount).toFixed(2)),
      paymentMethod: payForm.paymentMethod,
      paidAt: payForm.paidAt,
      remark: payForm.remark.trim() || undefined
    })
    ElMessage.success('付款登记成功')
    payOpen.value = false
    loadList()
  } finally {
    paySubmitting.value = false
  }
}

async function openDetail(bill: FinanceBill) {
  detailOpen.value = true
  detailLoading.value = true
  currentDetail.value = { ...bill, payments: [] }
  try {
    currentDetail.value = await fetchFinanceBillDetail(bill.id)
  } finally {
    detailLoading.value = false
  }
}

onMounted(loadList)
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">ACCOUNTS PAYABLE</div>
        <h1 class="page-title">应付账款与付款登记</h1>
        <p class="page-sub">采购单确认入库自动生成应付账款（采购退货自动冲减），支持分笔付款核销与供应商对账单 Excel 导出。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="kpi-grid">
      <div
        v-for="c in kpiCards"
        :key="c.key"
        class="erp-card kpi-card"
        :class="[`tone-${c.tone}`, c.key === 'overdue' ? 'is-clickable erp-tap' : '', c.key === 'overdue' && filters.overdueOnly ? 'is-active' : '']"
        @click="c.key === 'overdue' ? toggleOverdueFilter() : undefined"
      >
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
        v-model="filters.counterpartyName"
        placeholder="搜索供应商名称"
        :chips="filterChips"
        title="筛选应付账款与付款登记"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">关联采购单号</label>
            <el-input v-model="filters.refOrderNo" placeholder="关联采购单号" clearable @keyup.enter="searchList" />
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">核销状态</label>
            <el-select v-model="filters.status" placeholder="全部状态" clearable class="w-full">
              <el-option label="未结清" value="UNPAID" />
              <el-option label="部分核销" value="PARTIAL" />
              <el-option label="已结清" value="PAID" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">逾期筛选</label>
            <el-select v-model="filters.overdueOnly" class="w-full">
              <el-option label="全部账单" :value="false" />
              <el-option label="仅看逾期账单" :value="true" />
            </el-select>
          </div>
          <div class="filter-item filter-date" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">日期区间</label>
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
        empty-text="暂无账款记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">账单列表 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">支持分笔付款核销，金额不可超过剩余未结余额</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="billNo" label="账单号" min-width="170">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.billNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="refOrderNo" label="关联采购单" min-width="165">
              <template #default="{ row }">
                <span class="mono-text text-[var(--erp-text-2)]">{{ row.refOrderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="counterpartyName" label="供应商" min-width="140" show-overflow-tooltip />
            <el-table-column label="账单总额" min-width="115" align="right">
              <template #default="{ row }">
                <span class="num-text font-medium">¥{{ formatMoney(row.totalAmount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="已付金额" min-width="115" align="right">
              <template #default="{ row }">
                <span class="num-text text-emerald-600">¥{{ formatMoney(row.paidAmount) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="未付余额" min-width="115" align="right">
              <template #default="{ row }">
                <span class="num-text font-semibold" :class="unpaidOf(row) > 0 ? 'text-amber-600' : 'text-[var(--erp-text-3)]'">
                  ¥{{ formatMoney(unpaidOf(row)) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="到期日" width="125">
              <template #default="{ row }">
                <span :class="isBillOverdue(row) ? 'text-rose-600 font-semibold' : ''">
                  {{ row.dueDate ? row.dueDate.slice(0, 10) : '-' }}
                </span>
                <el-tag v-if="isBillOverdue(row)" type="danger" size="small" effect="plain" class="ml-1">逾期</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="BILL_STATUS_META[row.status as FinanceBillStatus]?.tag ?? 'info'" effect="light" round>
                  {{ BILL_STATUS_META[row.status as FinanceBillStatus]?.label ?? row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="175" fixed="right" align="center">
              <template #default="{ row }">
                <div class="action-group">
                  <button
                    v-if="row.status !== 'PAID'"
                    v-permission="'finance:ap:pay'"
                    type="button"
                    class="link-btn is-primary erp-tap"
                    @click="openPayDialog(row)"
                  >
                    <PlusCircle :size="14" /> 付款登记
                  </button>
                  <button type="button" class="link-btn erp-tap" @click="openDetail(row)">
                    <Eye :size="14" /> 明细
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="mono-text font-semibold">{{ row.billNo }}</div>
              <div class="text-xs text-[var(--erp-text-3)] mt-0.5">{{ row.counterpartyName }}</div>
            </div>
            <div class="flex items-center gap-1">
              <el-tag v-if="isBillOverdue(row)" type="danger" size="small" effect="plain">逾期</el-tag>
              <el-tag :type="BILL_STATUS_META[row.status as FinanceBillStatus]?.tag ?? 'info'" size="small" round>
                {{ BILL_STATUS_META[row.status as FinanceBillStatus]?.label ?? row.status }}
              </el-tag>
            </div>
          </div>

          <div class="amount-trio">
            <div class="trio-box">
              <span>账单总额</span>
              <strong>¥{{ formatMoney(row.totalAmount) }}</strong>
            </div>
            <div class="trio-box">
              <span>已付金额</span>
              <strong class="text-emerald-600">¥{{ formatMoney(row.paidAmount) }}</strong>
            </div>
            <div class="trio-box" :class="{ 'is-warn': unpaidOf(row) > 0 }">
              <span>未付余额</span>
              <strong>¥{{ formatMoney(unpaidOf(row)) }}</strong>
            </div>
          </div>

          <div class="m-card-meta">
            <span>关联采购单：<strong class="mono-text">{{ row.refOrderNo }}</strong></span>
            <span>到期日：<strong>{{ row.dueDate ? row.dueDate.slice(0, 10) : '-' }}</strong></span>
          </div>

          <div class="m-card-foot">
            <el-button
              v-if="row.status !== 'PAID'"
              v-permission="'finance:ap:pay'"
              type="primary"
              size="small"
              class="flex-1 erp-tap"
              @click="openPayDialog(row)"
            >
              <PlusCircle :size="14" class="mr-1" /> 付款登记
            </el-button>
            <el-button size="small" plain class="flex-1 erp-tap" @click="openDetail(row)">
              <Eye :size="14" class="mr-1" /> 付款明细
            </el-button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <ResponsiveDialog
      v-model="payOpen"
      title="付款登记"
      width="560px"
      confirm-text="确认登记付款"
      :loading="paySubmitting"
      :confirm-disabled="payAmountInvalid"
      @confirm="submitPayment"
    >
      <template v-if="payTarget">
        <div class="bill-summary-box">
          <div class="summary-row">
            <span>账单号</span>
            <strong class="mono-text">{{ payTarget.billNo }}</strong>
          </div>
          <div class="summary-row">
            <span>供应商 / 关联采购单</span>
            <strong>{{ payTarget.counterpartyName }} · {{ payTarget.refOrderNo }}</strong>
          </div>
          <div class="summary-row">
            <span>账单总额 / 已付金额</span>
            <strong class="num-text">¥{{ formatMoney(payTarget.totalAmount) }} / ¥{{ formatMoney(payTarget.paidAmount) }}</strong>
          </div>
          <div class="summary-row is-highlight">
            <span>剩余未结金额</span>
            <strong class="num-text">¥{{ formatMoney(payRemaining) }}</strong>
          </div>
        </div>

        <el-form label-position="top" class="mt-4">
          <el-form-item label="本次付款金额（元）" required>
            <div class="amount-input-row">
              <el-input-number
                v-model="payForm.amount"
                :min="0.01"
                :max="payRemaining"
                :precision="2"
                :step="100"
                controls-position="right"
                class="flex-1"
              />
              <el-button plain class="erp-tap" @click="fillFullRemaining">全额结清</el-button>
            </div>
            <div v-if="payAmountInvalid" class="text-xs text-rose-600 mt-1">
              付款金额须大于 0 且不超过剩余未结金额 ¥{{ formatMoney(payRemaining) }}
            </div>
          </el-form-item>

          <el-form-item label="支付方式" required>
            <el-select v-model="payForm.paymentMethod" class="w-full">
              <el-option v-for="opt in PAYMENT_METHOD_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
            </el-select>
          </el-form-item>

          <el-form-item label="付款时间" required>
            <el-date-picker
              v-model="payForm.paidAt"
              type="datetime"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="选择付款时间"
              class="w-full"
            />
          </el-form-item>

          <el-form-item label="备注 / 回单号">
            <el-input
              v-model="payForm.remark"
              type="textarea"
              :rows="2"
              placeholder="例如：公户转账回单号、分期说明等"
              maxlength="255"
              show-word-limit
            />
          </el-form-item>
        </el-form>
      </template>
    </ResponsiveDialog>

    <ResponsiveDialog
      v-model="detailOpen"
      :title="currentDetail ? `付款明细 · ${currentDetail.billNo}` : '付款明细'"
      width="680px"
      :show-footer="false"
    >
      <div v-if="detailLoading" class="loading-box">正在加载账单与付款流水...</div>
      <template v-else-if="currentDetail">
        <div class="detail-grid">
          <div class="detail-kv"><span>账单号</span><strong class="mono-text">{{ currentDetail.billNo }}</strong></div>
          <div class="detail-kv"><span>关联采购单</span><strong class="mono-text">{{ currentDetail.refOrderNo }}</strong></div>
          <div class="detail-kv"><span>供应商</span><strong>{{ currentDetail.counterpartyName }}</strong></div>
          <div class="detail-kv"><span>到期日</span><strong>{{ currentDetail.dueDate ? currentDetail.dueDate.slice(0, 10) : '-' }}</strong></div>
          <div class="detail-kv"><span>账单总额</span><strong class="num-text">¥{{ formatMoney(currentDetail.totalAmount) }}</strong></div>
          <div class="detail-kv"><span>已付金额 / 未付余额</span><strong class="num-text">¥{{ formatMoney(currentDetail.paidAmount) }} / ¥{{ formatMoney(unpaidOf(currentDetail)) }}</strong></div>
        </div>

        <div class="mt-4">
          <div class="text-sm font-semibold mb-2">分笔付款记录（{{ currentDetail.payments?.length ?? 0 }} 笔）</div>
          <el-empty v-if="!currentDetail.payments?.length" description="暂无付款登记记录" :image-size="60" />
          <div v-else class="payment-list">
            <div v-for="p in currentDetail.payments" :key="p.id" class="payment-item">
              <div class="payment-head">
                <strong class="num-text text-emerald-600 text-base">+ ¥{{ formatMoney(p.amount) }}</strong>
                <el-tag size="small" effect="plain">{{ PAYMENT_METHOD_LABELS[p.paymentMethod] ?? p.paymentMethod }}</el-tag>
              </div>
              <div class="payment-meta">
                <span>时间：{{ p.paidAt }}</span>
                <span>登记人：{{ p.operatorName || '-' }}</span>
              </div>
              <div v-if="p.remark" class="payment-remark">备注：{{ p.remark }}</div>
            </div>
          </div>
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

.kpi-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 14px; }
.kpi-card { padding: 16px 18px; display: flex; flex-direction: column; gap: 6px; transition: border-color .15s ease, transform .15s ease; }
.kpi-card.is-clickable { cursor: pointer; }
.kpi-card.is-clickable:hover { border-color: #f43f5e; }
.kpi-card.is-active { border-color: #f43f5e; box-shadow: 0 0 0 2px rgba(244, 63, 94, .16); }
.kpi-top { display: flex; align-items: center; justify-content: space-between; }
.kpi-label { font-size: 13px; color: var(--erp-text-2); font-weight: 500; }
.kpi-icon { width: 34px; height: 34px; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; }
.tone-indigo .kpi-icon { background: rgba(99, 102, 241, .12); color: #6366f1; }
.tone-emerald .kpi-icon { background: rgba(16, 185, 129, .12); color: #10b981; }
.tone-amber .kpi-icon { background: rgba(245, 158, 11, .14); color: #f59e0b; }
.tone-rose .kpi-icon { background: rgba(244, 63, 94, .12); color: #f43f5e; }
.kpi-value { font-size: 24px; font-weight: 700; font-variant-numeric: tabular-nums; line-height: 1.15; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.filter-item { min-width: 145px; }
.filter-date { min-width: 240px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.num-text { font-variant-numeric: tabular-nums; }

.action-group { display: inline-flex; align-items: center; gap: 6px; }
.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 6px 8px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-text-2); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover { background: var(--erp-surface-2); color: var(--erp-text); }
.link-btn.is-primary { color: var(--erp-primary); }
.link-btn.is-primary:hover { background: var(--erp-primary-soft); }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 8px; }
.amount-trio { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; margin: 12px 0; }
.trio-box {
  padding: 8px 10px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 2px;
}
.trio-box span { font-size: 11px; color: var(--erp-text-3); }
.trio-box strong { font-size: 14px; font-variant-numeric: tabular-nums; }
.trio-box.is-warn { background: rgba(245, 158, 11, .14); color: #d97706; }
.m-card-meta { display: flex; justify-content: space-between; flex-wrap: wrap; gap: 6px; font-size: 12px; color: var(--erp-text-2); padding-bottom: 10px; }
.m-card-foot { display: flex; gap: 8px; padding-top: 10px; border-top: 1px solid var(--erp-border); }

.bill-summary-box {
  padding: 12px 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  display: flex; flex-direction: column; gap: 8px; font-size: 13px;
}
.summary-row { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.summary-row span { color: var(--erp-text-2); }
.summary-row.is-highlight { padding-top: 8px; border-top: 1px dashed var(--erp-border); font-size: 15px; }
.summary-row.is-highlight strong { color: #d97706; font-size: 18px; }

.amount-input-row { display: flex; align-items: center; gap: 8px; width: 100%; }
.loading-box { padding: 24px; text-align: center; font-size: 13px; color: var(--erp-text-3); }

.detail-grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px;
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.detail-kv { display: flex; flex-direction: column; gap: 3px; font-size: 13px; }
.detail-kv span { font-size: 12px; color: var(--erp-text-3); }

.payment-list { display: flex; flex-direction: column; gap: 10px; }
.payment-item {
  padding: 12px 14px; border-radius: 10px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  display: flex; flex-direction: column; gap: 6px;
}
.payment-head { display: flex; align-items: center; justify-content: space-between; }
.payment-meta { display: flex; justify-content: space-between; flex-wrap: wrap; gap: 8px; font-size: 12px; color: var(--erp-text-2); }
.payment-remark { font-size: 12px; color: var(--erp-text-2); padding-top: 6px; border-top: 1px dashed var(--erp-border); }

@media (max-width: 1024px) {
  .kpi-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (max-width: 767px) {
  .kpi-grid { grid-template-columns: 1fr; }
  .detail-grid { grid-template-columns: 1fr; }
}
</style>
