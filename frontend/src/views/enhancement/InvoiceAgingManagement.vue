<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as echarts from 'echarts'
import { Plus, Receipt, RefreshCw, TrendingUp } from 'lucide-vue-next'
import {
  createInvoice,
  deleteInvoice,
  fetchAgingAnalysis,
  fetchInvoiceBillOptions,
  fetchInvoices,
  updateInvoice,
  voidInvoice,
  type AgingAnalysisResult,
  type ErpInvoice,
  type InvoiceStatus,
  type InvoiceType
} from '@/api/enhancement'

const activeTab = ref<'aging' | 'invoices'>('aging')

// 账龄分析 Tab
const agingType = ref<'RECEIVABLE' | 'PAYABLE'>('RECEIVABLE')
const agingLoading = ref(false)
const agingData = ref<AgingAnalysisResult | null>(null)
const chartRef = ref<HTMLDivElement | null>(null)
let chartInstance: echarts.ECharts | null = null

// 发票台账 Tab
const invLoading = ref(false)
const invList = ref<ErpInvoice[]>([])
const invTotal = ref(0)
const invSummary = ref({ outputTotal: 0, inputTotal: 0, taxTotal: 0 })
const invQuery = reactive({
  page: 1,
  pageSize: 10,
  invoiceType: '',
  status: '',
  keyword: ''
})

const billOptions = ref<Array<{ id: number; billNo: string; billType: string; counterpartyName: string; totalAmount: number }>>([])
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)

const form = reactive({
  invoiceNo: '',
  invoiceType: 'OUTPUT' as InvoiceType,
  billId: null as number | null,
  billNo: '',
  counterpartyName: '',
  taxNo: '',
  totalAmount: 0,
  taxRate: 13,
  issueDate: new Date().toISOString().slice(0, 10),
  status: 'ISSUED' as InvoiceStatus,
  remark: ''
})

const taxPreview = computed(() => {
  const total = Number(form.totalAmount) || 0
  const rate = Number(form.taxRate) || 0
  const excl = total / (1 + rate / 100)
  const tax = total - excl
  return { excl: excl.toFixed(2), tax: tax.toFixed(2) }
})

const INV_STATUS_META: Record<InvoiceStatus, { label: string; type: 'info' | 'success' | 'danger' }> = {
  DRAFT: { label: '草稿', type: 'info' },
  ISSUED: { label: '已开具', type: 'success' },
  VOIDED: { label: '已作废', type: 'danger' }
}

async function loadAging() {
  agingLoading.value = true
  try {
    agingData.value = await fetchAgingAnalysis(agingType.value)
    await nextTick()
    renderAgingChart()
  } finally {
    agingLoading.value = false
  }
}

function renderAgingChart() {
  if (!chartRef.value || !agingData.value) return
  if (!chartInstance) {
    chartInstance = echarts.init(chartRef.value)
  }
  const buckets = agingData.value.buckets
  chartInstance.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    grid: { left: 56, right: 24, top: 28, bottom: 32 },
    xAxis: { type: 'category', data: buckets.map((b) => b.label) },
    yAxis: { type: 'value', name: '未结金额(¥)' },
    series: [
      {
        name: agingType.value === 'RECEIVABLE' ? '应收未结金额' : '应付未结金额',
        type: 'bar',
        barWidth: 44,
        data: buckets.map((b, i) => ({
          value: Number(b.amount),
          itemStyle: {
            borderRadius: [6, 6, 0, 0],
            color: ['#10b981', '#3b82f6', '#f59e0b', '#ef4444'][i] || '#6366f1'
          }
        })),
        label: { show: true, position: 'top', formatter: '¥{c}' }
      }
    ]
  })
}

async function loadInvoices() {
  invLoading.value = true
  try {
    const res = await fetchInvoices({
      page: invQuery.page,
      pageSize: invQuery.pageSize,
      invoiceType: invQuery.invoiceType || undefined,
      status: invQuery.status || undefined,
      keyword: invQuery.keyword || undefined
    })
    invList.value = res.list
    invTotal.value = res.total
    if (res.summary) invSummary.value = res.summary
  } finally {
    invLoading.value = false
  }
}

async function openCreateInvoice() {
  editingId.value = null
  form.invoiceNo = 'INV' + new Date().toISOString().replace(/D/g, '').slice(0, 12)
  form.invoiceType = 'OUTPUT'
  form.billId = null
  form.billNo = ''
  form.counterpartyName = ''
  form.taxNo = ''
  form.totalAmount = 0
  form.taxRate = 13
  form.issueDate = new Date().toISOString().slice(0, 10)
  form.status = 'ISSUED'
  form.remark = ''
  billOptions.value = await fetchInvoiceBillOptions().catch(() => [])
  dialogVisible.value = true
}

async function openEditInvoice(row: ErpInvoice) {
  editingId.value = row.id
  form.invoiceNo = row.invoiceNo
  form.invoiceType = row.invoiceType
  form.billId = row.billId ?? null
  form.billNo = row.billNo ?? ''
  form.counterpartyName = row.counterpartyName
  form.taxNo = row.taxNo ?? ''
  form.totalAmount = Number(row.totalAmount)
  form.taxRate = Number(row.taxRate)
  form.issueDate = row.issueDate
  form.status = row.status
  form.remark = row.remark ?? ''
  billOptions.value = await fetchInvoiceBillOptions().catch(() => [])
  dialogVisible.value = true
}

function onBillChange(bid: number | null) {
  const b = billOptions.value.find((x) => x.id === bid)
  if (b) {
    form.billNo = b.billNo
    form.counterpartyName = b.counterpartyName
    form.invoiceType = b.billType === 'PAYABLE' ? 'INPUT' : 'OUTPUT'
    if (!form.totalAmount) form.totalAmount = Number(b.totalAmount)
  }
}

async function saveInvoice() {
  if (!form.invoiceNo.trim()) return ElMessage.warning('请填写发票号码')
  if (!form.counterpartyName.trim()) return ElMessage.warning('请填写往来单位')
  if (!(Number(form.totalAmount) > 0)) return ElMessage.warning('开票金额必须大于 0')
  saving.value = true
  try {
    const payload = {
      invoiceNo: form.invoiceNo.trim(),
      invoiceType: form.invoiceType,
      billId: form.billId,
      billNo: form.billNo || undefined,
      counterpartyName: form.counterpartyName.trim(),
      taxNo: form.taxNo.trim() || undefined,
      totalAmount: Number(form.totalAmount),
      taxRate: Number(form.taxRate),
      issueDate: form.issueDate,
      status: form.status,
      remark: form.remark.trim() || undefined
    }
    if (editingId.value) {
      await updateInvoice(editingId.value, payload)
      ElMessage.success('发票台账已更新')
    } else {
      await createInvoice(payload)
      ElMessage.success('发票已登记')
    }
    dialogVisible.value = false
    await Promise.all([loadInvoices(), loadAging()])
  } finally {
    saving.value = false
  }
}

async function handleVoid(row: ErpInvoice) {
  await ElMessageBox.confirm('确认作废发票 ' + row.invoiceNo + '？', '作废确认', { type: 'warning' })
  await voidInvoice(row.id)
  ElMessage.success('发票已作废')
  loadInvoices()
}

async function handleDelete(row: ErpInvoice) {
  await ElMessageBox.confirm('确认删除发票记录 ' + row.invoiceNo + '？', '删除确认', { type: 'warning' })
  await deleteInvoice(row.id)
  ElMessage.success('已删除')
  loadInvoices()
}

watch(activeTab, async (v) => {
  if (v === 'aging') {
    await nextTick()
    chartInstance?.resize()
    renderAgingChart()
  }
})

onMounted(async () => {
  await Promise.all([loadAging(), loadInvoices()])
})

onBeforeUnmount(() => {
  chartInstance?.dispose()
  chartInstance = null
})
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">发票台账与应收/应付账龄分析</h2>
        <p class="text-xs text-slate-500 mt-0.5">维护销项/进项发票并与应收应付账单关联，提供 0-30 / 31-60 / 61-90 / 90+ 天账龄汇总看板</p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="activeTab === 'aging' ? loadAging() : loadInvoices()">
          <RefreshCw class="w-4 h-4 mr-1" />刷新
        </el-button>
        <el-button type="primary" @click="openCreateInvoice">
          <Plus class="w-4 h-4 mr-1" />登记发票
        </el-button>
      </div>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <el-tabs v-model="activeTab">
        <!-- 账龄分析看板 -->
        <el-tab-pane name="aging">
          <template #label>
            <span class="inline-flex items-center gap-1.5"><TrendingUp class="w-4 h-4 text-indigo-500" />应收 / 应付账龄看板</span>
          </template>

          <div class="flex items-center justify-between mb-4">
            <el-radio-group v-model="agingType" @change="loadAging">
              <el-radio-button value="RECEIVABLE">应收账龄分析 (AR)</el-radio-button>
              <el-radio-button value="PAYABLE">应付账龄分析 (AP)</el-radio-button>
            </el-radio-group>
          </div>

          <div v-loading="agingLoading" class="space-y-4">
            <div class="grid grid-cols-2 md:grid-cols-4 gap-3">
              <div class="rounded-xl border border-slate-200 p-3.5 bg-slate-50/70">
                <div class="text-xs text-slate-500">未结清总额</div>
                <div class="text-xl font-bold text-slate-900 mt-1">¥{{ Number(agingData?.totalUnpaid || 0).toFixed(2) }}</div>
              </div>
              <div class="rounded-xl border border-rose-200 p-3.5 bg-rose-50/60">
                <div class="text-xs text-rose-600">超 60 天高风险账款</div>
                <div class="text-xl font-bold text-rose-700 mt-1">¥{{ Number(agingData?.overdueOver60 || 0).toFixed(2) }}</div>
              </div>
              <div class="rounded-xl border border-emerald-200 p-3.5 bg-emerald-50/60">
                <div class="text-xs text-emerald-700">关联已开票金额</div>
                <div class="text-xl font-bold text-emerald-800 mt-1">¥{{ Number(agingData?.totalInvoiced || 0).toFixed(2) }}</div>
              </div>
              <div class="rounded-xl border border-indigo-200 p-3.5 bg-indigo-50/60">
                <div class="text-xs text-indigo-700">未结账单笔数</div>
                <div class="text-xl font-bold text-indigo-800 mt-1">{{ agingData?.billCount || 0 }} 笔</div>
              </div>
            </div>

            <div class="grid grid-cols-1 lg:grid-cols-5 gap-4">
              <div class="lg:col-span-3 rounded-xl border border-slate-200 p-3">
                <div class="text-sm font-semibold text-slate-700 mb-2">账龄区间分布柱状图</div>
                <div ref="chartRef" class="w-full h-64" />
              </div>
              <div class="lg:col-span-2 rounded-xl border border-slate-200 p-3 space-y-3">
                <div class="text-sm font-semibold text-slate-700">各账龄区间占比</div>
                <div v-for="(b, idx) in agingData?.buckets || []" :key="b.key" class="space-y-1">
                  <div class="flex justify-between text-xs">
                    <span class="font-medium text-slate-700">{{ b.label }}</span>
                    <span class="text-slate-600">¥{{ Number(b.amount).toFixed(2) }} ({{ Number(b.ratio).toFixed(1) }}%)</span>
                  </div>
                  <el-progress
                    :percentage="Math.min(100, Number(b.ratio))"
                    :show-text="false"
                    :color="['#10b981', '#3b82f6', '#f59e0b', '#ef4444'][idx]"
                  />
                </div>
              </div>
            </div>

            <div>
              <h4 class="text-sm font-semibold text-slate-700 mb-2">按往来单位账龄汇总</h4>
              <el-table :data="agingData?.byCounterparty || []" border stripe size="small">
                <el-table-column prop="counterpartyName" label="客户 / 供应商" min-width="150" />
                <el-table-column prop="billCount" label="笔数" width="70" align="center" />
                <el-table-column label="0-30天" width="115" align="right">
                  <template #default="{ row }">¥{{ Number(row.bucket0_30).toFixed(2) }}</template>
                </el-table-column>
                <el-table-column label="31-60天" width="115" align="right">
                  <template #default="{ row }">¥{{ Number(row.bucket31_60).toFixed(2) }}</template>
                </el-table-column>
                <el-table-column label="61-90天" width="115" align="right">
                  <template #default="{ row }"><span class="text-amber-600">¥{{ Number(row.bucket61_90).toFixed(2) }}</span></template>
                </el-table-column>
                <el-table-column label="90天以上" width="120" align="right">
                  <template #default="{ row }"><span class="text-rose-600 font-semibold">¥{{ Number(row.bucket90Plus).toFixed(2) }}</span></template>
                </el-table-column>
                <el-table-column label="未结合计" width="125" align="right">
                  <template #default="{ row }"><strong>¥{{ Number(row.totalUnpaid).toFixed(2) }}</strong></template>
                </el-table-column>
                <el-table-column label="已开票额" width="120" align="right">
                  <template #default="{ row }">¥{{ Number(row.invoicedAmount).toFixed(2) }}</template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </el-tab-pane>

        <!-- 发票台账 Tab -->
        <el-tab-pane name="invoices">
          <template #label>
            <span class="inline-flex items-center gap-1.5"><Receipt class="w-4 h-4 text-emerald-600" />发票台账管理</span>
          </template>

          <div class="grid grid-cols-1 md:grid-cols-3 gap-3 mb-4">
            <div class="rounded-lg bg-slate-50 border border-slate-200 p-3 text-sm">
              销项已开票总额：<strong class="text-emerald-700">¥{{ Number(invSummary.outputTotal || 0).toFixed(2) }}</strong>
            </div>
            <div class="rounded-lg bg-slate-50 border border-slate-200 p-3 text-sm">
              进项已收票总额：<strong class="text-indigo-700">¥{{ Number(invSummary.inputTotal || 0).toFixed(2) }}</strong>
            </div>
            <div class="rounded-lg bg-slate-50 border border-slate-200 p-3 text-sm">
              有效发票税额合计：<strong class="text-slate-800">¥{{ Number(invSummary.taxTotal || 0).toFixed(2) }}</strong>
            </div>
          </div>

          <div class="flex flex-wrap items-center gap-2 mb-4">
            <el-input v-model="invQuery.keyword" placeholder="发票号 / 往来单位 / 账单号" clearable class="w-60" @keyup.enter="loadInvoices" />
            <el-select v-model="invQuery.invoiceType" placeholder="全部类型" clearable class="w-32" @change="loadInvoices">
              <el-option label="销项(应收)" value="OUTPUT" />
              <el-option label="进项(应付)" value="INPUT" />
            </el-select>
            <el-select v-model="invQuery.status" placeholder="全部状态" clearable class="w-32" @change="loadInvoices">
              <el-option label="草稿" value="DRAFT" />
              <el-option label="已开具" value="ISSUED" />
              <el-option label="已作废" value="VOIDED" />
            </el-select>
            <el-button type="primary" plain @click="loadInvoices">查询</el-button>
          </div>

          <el-table :data="invList" v-loading="invLoading" border stripe>
            <el-table-column prop="invoiceNo" label="发票号码" width="160" />
            <el-table-column label="类型" width="95" align="center">
              <template #default="{ row }">
                <el-tag :type="row.invoiceType === 'OUTPUT' ? 'success' : 'primary'" size="small">
                  {{ row.invoiceType === 'OUTPUT' ? '销项' : '进项' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="counterpartyName" label="往来单位" min-width="150" />
            <el-table-column prop="billNo" label="关联账单" width="145">
              <template #default="{ row }">{{ row.billNo || '-' }}</template>
            </el-table-column>
            <el-table-column label="税率" width="75" align="right">
              <template #default="{ row }">{{ Number(row.taxRate) }}%</template>
            </el-table-column>
            <el-table-column label="税额" width="105" align="right">
              <template #default="{ row }">¥{{ Number(row.taxAmount).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column label="价税合计" width="120" align="right">
              <template #default="{ row }"><strong>¥{{ Number(row.totalAmount).toFixed(2) }}</strong></template>
            </el-table-column>
            <el-table-column prop="issueDate" label="开票日期" width="115" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="INV_STATUS_META[row.status as InvoiceStatus]?.type || 'info'" size="small">
                  {{ INV_STATUS_META[row.status as InvoiceStatus]?.label || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="165" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openEditInvoice(row)">编辑</el-button>
                <el-button v-if="row.status !== 'VOIDED'" link type="warning" size="small" @click="handleVoid(row)">作废</el-button>
                <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="flex justify-end mt-4">
            <el-pagination
              v-model:current-page="invQuery.page"
              v-model:page-size="invQuery.pageSize"
              :total="invTotal"
              layout="total, prev, pager, next"
              @current-change="loadInvoices"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑发票台账' : '登记发票'" width="620px" destroy-on-close>
      <el-form label-width="96px">
        <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
          <el-form-item label="发票号码" required>
            <el-input v-model="form.invoiceNo" />
          </el-form-item>
          <el-form-item label="发票类型" required>
            <el-select v-model="form.invoiceType" class="w-full">
              <el-option label="销项发票(应收)" value="OUTPUT" />
              <el-option label="进项发票(应付)" value="INPUT" />
            </el-select>
          </el-form-item>
          <el-form-item label="关联账单">
            <el-select v-model="form.billId" filterable clearable placeholder="关联应收/应付账单" class="w-full" @change="onBillChange">
              <el-option
                v-for="b in billOptions"
                :key="b.id"
                :label="b.billNo + ' - ' + b.counterpartyName + ' (¥' + b.totalAmount + ')'"
                :value="b.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="往来单位" required>
            <el-input v-model="form.counterpartyName" />
          </el-form-item>
          <el-form-item label="开票金额" required>
            <el-input-number v-model="form.totalAmount" :min="0.01" :precision="2" class="w-full" />
          </el-form-item>
          <el-form-item label="税率(%)" required>
            <el-select v-model="form.taxRate" allow-create filterable class="w-full">
              <el-option label="13%" :value="13" />
              <el-option label="9%" :value="9" />
              <el-option label="6%" :value="6" />
              <el-option label="3%" :value="3" />
              <el-option label="0%" :value="0" />
            </el-select>
          </el-form-item>
          <el-form-item label="开票日期" required>
            <el-date-picker v-model="form.issueDate" type="date" value-format="YYYY-MM-DD" class="w-full" />
          </el-form-item>
          <el-form-item label="开票状态">
            <el-select v-model="form.status" class="w-full">
              <el-option label="已开具" value="ISSUED" />
              <el-option label="草稿" value="DRAFT" />
              <el-option label="已作废" value="VOIDED" />
            </el-select>
          </el-form-item>
        </div>
        <div class="rounded-lg bg-slate-50 p-2.5 text-xs text-slate-600 mb-3 flex gap-6">
          <span>不含税金额：<strong>¥{{ taxPreview.excl }}</strong></span>
          <span>税额：<strong>¥{{ taxPreview.tax }}</strong></span>
        </div>
        <el-form-item label="纳税人识别号">
          <el-input v-model="form.taxNo" placeholder="选填" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveInvoice">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>
