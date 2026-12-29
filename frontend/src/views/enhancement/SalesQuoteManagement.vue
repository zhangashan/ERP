<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowRightLeft, Plus, RefreshCw, Search, Trash2 } from 'lucide-vue-next'
import {
  convertSalesQuoteToOrder,
  createSalesQuote,
  deleteSalesQuote,
  fetchSalesQuoteDetail,
  fetchSalesQuotes,
  updateSalesQuote,
  updateSalesQuoteStatus,
  type SalesQuote,
  type SalesQuoteStatus
} from '@/api/enhancement'
import { fetchCustomerOptions, type CustomerOption } from '@/api/customer'
import { fetchProducts, fetchWarehouseOptions } from '@/api/lookup'
import type { Product, WarehouseOption } from '@/types/api'

interface FormLine {
  productId: number | null
  quantity: number
  unitPrice: number
  costPrice: number
}

const loading = ref(false)
const list = ref<SalesQuote[]>([])
const total = ref(0)
const query = reactive({
  page: 1,
  pageSize: 10,
  keyword: '',
  status: '',
  warehouseId: undefined as number | undefined
})

const warehouses = ref<WarehouseOption[]>([])
const customers = ref<CustomerOption[]>([])
const products = ref<Product[]>([])

const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)

const form = reactive({
  customerId: null as number | null,
  customerName: '',
  warehouseId: null as number | null,
  validUntil: new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10),
  remark: '',
  items: [] as FormLine[]
})

const STATUS_META: Record<SalesQuoteStatus, { label: string; type: 'info' | 'primary' | 'success' | 'warning' | 'danger' }> = {
  DRAFT: { label: '草稿', type: 'info' },
  SENT: { label: '已发送', type: 'primary' },
  ACCEPTED: { label: '已接受', type: 'success' },
  CONVERTED: { label: '已转单', type: 'warning' },
  EXPIRED: { label: '已过期', type: 'danger' }
}

const liveTotals = computed(() => {
  let amount = 0
  let cost = 0
  for (const row of form.items) {
    const qty = Number(row.quantity) || 0
    amount += qty * (Number(row.unitPrice) || 0)
    cost += qty * (Number(row.costPrice) || 0)
  }
  const profit = amount - cost
  const margin = amount > 0 ? (profit / amount) * 100 : 0
  return {
    amount: amount.toFixed(2),
    cost: cost.toFixed(2),
    profit: profit.toFixed(2),
    margin: margin.toFixed(2)
  }
})

async function loadOptions() {
  const [whs, custs, prods] = await Promise.all([
    fetchWarehouseOptions(),
    fetchCustomerOptions().catch(() => [] as CustomerOption[]),
    fetchProducts({ page: 1, pageSize: 200 })
  ])
  warehouses.value = whs
  customers.value = custs
  products.value = prods.list ?? []
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchSalesQuotes({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status || undefined,
      warehouseId: query.warehouseId
    })
    list.value = res.list
    total.value = res.total
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  loadList()
}

function openCreate() {
  editingId.value = null
  form.customerId = null
  form.customerName = ''
  form.warehouseId = warehouses.value[0]?.id ?? null
  form.validUntil = new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10)
  form.remark = ''
  form.items = [{ productId: null, quantity: 1, unitPrice: 0, costPrice: 0 }]
  dialogVisible.value = true
}

async function openEdit(row: SalesQuote) {
  const detail = await fetchSalesQuoteDetail(row.id)
  editingId.value = detail.id
  form.customerId = detail.customerId ?? null
  form.customerName = detail.customerName
  form.warehouseId = detail.warehouseId
  form.validUntil = detail.validUntil
  form.remark = detail.remark ?? ''
  form.items = (detail.items ?? []).map((it) => ({
    productId: it.productId,
    quantity: Number(it.quantity),
    unitPrice: Number(it.unitPrice),
    costPrice: Number(it.costPrice ?? 0)
  }))
  dialogVisible.value = true
}

function onCustomerChange(cid: number | null) {
  const found = customers.value.find((c) => c.id === cid)
  if (found) form.customerName = found.name
}

function onProductChange(row: FormLine, pid: number | null) {
  const p = products.value.find((x) => x.id === pid)
  if (p) {
    const cost = Number(p.defaultPurchasePrice ?? 0)
    row.costPrice = cost
    if (!row.unitPrice && cost > 0) {
      row.unitPrice = Number((cost * 1.25).toFixed(2))
    }
  }
}

function addLine() {
  form.items.push({ productId: null, quantity: 1, unitPrice: 0, costPrice: 0 })
}

function removeLine(idx: number) {
  if (form.items.length > 1) form.items.splice(idx, 1)
}

async function handleSave() {
  if (!form.warehouseId) return ElMessage.warning('请选择默认出库仓库')
  if (!form.customerName.trim() && !form.customerId) return ElMessage.warning('请选择或填写客户名称')
  const validItems = form.items.filter((i) => i.productId && i.quantity > 0)
  if (validItems.length === 0) return ElMessage.warning('请至少填写一条有效报价明细')

  saving.value = true
  try {
    const payload = {
      customerId: form.customerId,
      customerName: form.customerName.trim() || undefined,
      warehouseId: form.warehouseId,
      validUntil: form.validUntil,
      remark: form.remark.trim() || undefined,
      items: validItems.map((i) => ({
        productId: i.productId as number,
        quantity: Number(i.quantity),
        unitPrice: Number(i.unitPrice),
        costPrice: Number(i.costPrice)
      }))
    }
    if (editingId.value) {
      await updateSalesQuote(editingId.value, payload)
      ElMessage.success('报价单已更新')
    } else {
      await createSalesQuote(payload)
      ElMessage.success('报价单已创建')
    }
    dialogVisible.value = false
    loadList()
  } finally {
    saving.value = false
  }
}

async function handleStatus(row: SalesQuote, status: SalesQuoteStatus) {
  await updateSalesQuoteStatus(row.id, status)
  ElMessage.success('状态已更新为「' + STATUS_META[status].label + '」')
  loadList()
}

async function handleConvert(row: SalesQuote) {
  await ElMessageBox.confirm(
    '确认将报价单 ' + row.quoteNo + ' 一键转为正式销售单（sales_orders）？转单后报价单将锁定。',
    '报价转销售单',
    { type: 'warning' }
  )
  const res = await convertSalesQuoteToOrder(row.id)
  ElMessage.success('已成功转为正式销售单：' + (res.convertedOrderNo || res.salesOrder?.orderNo || ''))
  loadList()
}

async function handleDelete(row: SalesQuote) {
  await ElMessageBox.confirm('确认删除报价单 ' + row.quoteNo + '？', '删除确认', { type: 'warning' })
  await deleteSalesQuote(row.id)
  ElMessage.success('已删除')
  loadList()
}

onMounted(async () => {
  await loadOptions()
  await loadList()
})
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">销售报价单管理</h2>
        <p class="text-xs text-slate-500 mt-0.5">支持客户报价、成本与毛利率实时试算、状态流转及一键转正式销售单</p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="loadList">
          <RefreshCw class="w-4 h-4 mr-1" />刷新
        </el-button>
        <el-button type="primary" @click="openCreate">
          <Plus class="w-4 h-4 mr-1" />新建报价单
        </el-button>
      </div>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100 space-y-4">
      <div class="flex flex-wrap items-center gap-3">
        <el-input v-model="query.keyword" placeholder="搜索报价单号 / 客户名称" clearable class="w-60" @keyup.enter="handleSearch">
          <template #prefix><Search class="w-4 h-4 text-slate-400" /></template>
        </el-input>
        <el-select v-model="query.status" placeholder="全部状态" clearable class="w-36" @change="handleSearch">
          <el-option v-for="(m, k) in STATUS_META" :key="k" :label="m.label" :value="k" />
        </el-select>
        <el-select v-model="query.warehouseId" placeholder="全部仓库" clearable class="w-40" @change="handleSearch">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
        <el-button type="primary" plain @click="handleSearch">查询</el-button>
      </div>

      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="quoteNo" label="报价单号" width="165" />
        <el-table-column prop="customerName" label="客户名称" min-width="140" />
        <el-table-column prop="warehouseName" label="出库仓库" width="120" />
        <el-table-column prop="validUntil" label="有效期至" width="115" />
        <el-table-column label="报价总额" width="120" align="right">
          <template #default="{ row }">¥{{ Number(row.totalAmount).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="预估毛利 / 毛利率" width="165" align="right">
          <template #default="{ row }">
            <span :class="Number(row.grossProfit) >= 0 ? 'text-emerald-600 font-medium' : 'text-rose-600 font-medium'">
              ¥{{ Number(row.grossProfit).toFixed(2) }} ({{ Number(row.grossMarginPct).toFixed(1) }}%)
            </span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="STATUS_META[row.status as SalesQuoteStatus]?.type || 'info'" size="small">
              {{ STATUS_META[row.status as SalesQuoteStatus]?.label || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="convertedOrderNo" label="已转销售单号" width="155">
          <template #default="{ row }">
            <span v-if="row.convertedOrderNo" class="text-indigo-600 font-mono text-xs">{{ row.convertedOrderNo }}</span>
            <span v-else class="text-slate-400">-</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="270" fixed="right">
          <template #default="{ row }">
            <div class="flex flex-wrap items-center gap-1">
              <el-button v-if="row.status !== 'CONVERTED'" link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button v-if="row.status === 'DRAFT'" link type="primary" size="small" @click="handleStatus(row, 'SENT')">标记已发</el-button>
              <el-button v-if="row.status === 'SENT'" link type="success" size="small" @click="handleStatus(row, 'ACCEPTED')">客户接受</el-button>
              <el-button
                v-if="row.status !== 'CONVERTED' && row.status !== 'EXPIRED'"
                link
                type="warning"
                size="small"
                @click="handleConvert(row)"
              >
                <ArrowRightLeft class="w-3.5 h-3.5 mr-0.5" />转销售单
              </el-button>
              <el-button v-if="row.status !== 'CONVERTED'" link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="loadList"
        />
      </div>
    </div>

    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑销售报价单' : '新建销售报价单'" width="920px" destroy-on-close>
      <el-form label-width="96px" class="space-y-2">
        <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
          <el-form-item label="选择客户">
            <el-select v-model="form.customerId" filterable clearable placeholder="从客户档案选择（可选）" class="w-full" @change="onCustomerChange">
              <el-option v-for="c in customers" :key="c.id" :label="c.name + ' (' + c.code + ')'" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="客户名称" required>
            <el-input v-model="form.customerName" placeholder="客户名称" />
          </el-form-item>
          <el-form-item label="出库仓库" required>
            <el-select v-model="form.warehouseId" placeholder="选择默认出库仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="有效期至" required>
            <el-date-picker v-model="form.validUntil" type="date" value-format="YYYY-MM-DD" class="w-full" />
          </el-form-item>
        </div>

        <div class="mt-2">
          <div class="flex items-center justify-between mb-2">
            <span class="text-sm font-medium text-slate-700">报价明细与成本毛利试算</span>
            <el-button size="small" type="primary" plain @click="addLine">
              <Plus class="w-3.5 h-3.5 mr-1" />添加商品行
            </el-button>
          </div>
          <el-table :data="form.items" border size="small">
            <el-table-column label="商品" min-width="210">
              <template #default="{ row }">
                <el-select v-model="row.productId" filterable placeholder="选择商品" class="w-full" @change="(v: number) => onProductChange(row, v)">
                  <el-option v-for="p in products" :key="p.id" :label="p.sku + ' - ' + p.name" :value="p.id" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="数量" width="115">
              <template #default="{ row }">
                <el-input-number v-model="row.quantity" :min="0.001" :precision="2" controls-position="right" class="w-full" />
              </template>
            </el-table-column>
            <el-table-column label="报价单价" width="125">
              <template #default="{ row }">
                <el-input-number v-model="row.unitPrice" :min="0" :precision="2" controls-position="right" class="w-full" />
              </template>
            </el-table-column>
            <el-table-column label="参考成本" width="125">
              <template #default="{ row }">
                <el-input-number v-model="row.costPrice" :min="0" :precision="2" controls-position="right" class="w-full" />
              </template>
            </el-table-column>
            <el-table-column label="行毛利" width="105" align="right">
              <template #default="{ row }">
                <span :class="(row.unitPrice - row.costPrice) >= 0 ? 'text-emerald-600' : 'text-rose-600'">
                  ¥{{ ((Number(row.unitPrice) - Number(row.costPrice)) * Number(row.quantity || 0)).toFixed(2) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="删" width="52" align="center">
              <template #default="{ $index }">
                <el-button link type="danger" @click="removeLine($index)"><Trash2 class="w-4 h-4" /></el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div class="grid grid-cols-2 md:grid-cols-4 gap-3 rounded-lg bg-slate-50 p-3 text-sm mt-3">
          <div><span class="text-slate-500">报价总额：</span><strong class="text-slate-800">¥{{ liveTotals.amount }}</strong></div>
          <div><span class="text-slate-500">预估成本：</span><strong class="text-slate-700">¥{{ liveTotals.cost }}</strong></div>
          <div><span class="text-slate-500">预估毛利：</span><strong class="text-emerald-600">¥{{ liveTotals.profit }}</strong></div>
          <div><span class="text-slate-500">预估毛利率：</span><strong class="text-indigo-600">{{ liveTotals.margin }}%</strong></div>
        </div>

        <el-form-item label="备注" class="mt-3">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="交期、付款条款等说明" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存报价单</el-button>
      </template>
    </el-dialog>
  </div>
</template>
