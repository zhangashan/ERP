<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { AlertTriangle, ArrowRightLeft, RefreshCw, ShoppingCart } from 'lucide-vue-next'
import {
  convertPurchaseRequestToPo,
  createDirectPoFromAlerts,
  createPurchaseRequest,
  deletePurchaseRequest,
  fetchLowStockAlerts,
  fetchPurchaseRequests,
  type LowStockAlertItem,
  type PurchaseRequest,
  type PurchaseRequestStatus
} from '@/api/enhancement'
import { fetchSupplierOptions, type SupplierOption } from '@/api/supplier'
import { fetchWarehouseOptions } from '@/api/lookup'
import type { WarehouseOption } from '@/types/api'

const activeTab = ref<'alerts' | 'requests'>('alerts')
const warehouses = ref<WarehouseOption[]>([])
const suppliers = ref<SupplierOption[]>([])

// 低库存预警 Tab
const alertLoading = ref(false)
const alertList = ref<Array<LowStockAlertItem & { editQty: number }>>([])
const selectedAlerts = ref<Array<LowStockAlertItem & { editQty: number }>>([])
const alertFilter = reactive({
  warehouseId: undefined as number | undefined,
  keyword: ''
})
const chosenSupplierId = ref<number | null>(null)
const actionBusy = ref(false)

// 采购申请单 Tab
const prLoading = ref(false)
const prList = ref<PurchaseRequest[]>([])
const prTotal = ref(0)
const prQuery = reactive({
  page: 1,
  pageSize: 10,
  keyword: '',
  status: '',
  warehouseId: undefined as number | undefined
})

const PR_STATUS_META: Record<PurchaseRequestStatus, { label: string; type: 'info' | 'warning' | 'success' | 'danger' | 'primary' }> = {
  DRAFT: { label: '草稿', type: 'info' },
  PENDING_APPROVAL: { label: '审批中', type: 'warning' },
  APPROVED: { label: '已通过', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  CONVERTED: { label: '已转采购单', type: 'primary' }
}

async function loadOptions() {
  const [whs, sups] = await Promise.all([
    fetchWarehouseOptions(),
    fetchSupplierOptions().catch(() => [] as SupplierOption[])
  ])
  warehouses.value = whs
  suppliers.value = sups
}

async function loadAlerts() {
  alertLoading.value = true
  try {
    const rows = await fetchLowStockAlerts({
      warehouseId: alertFilter.warehouseId,
      keyword: alertFilter.keyword || undefined
    })
    alertList.value = rows.map((r) => ({ ...r, editQty: Number(r.suggestedQty) || 1 }))
  } finally {
    alertLoading.value = false
  }
}

async function loadRequests() {
  prLoading.value = true
  try {
    const res = await fetchPurchaseRequests({
      page: prQuery.page,
      pageSize: prQuery.pageSize,
      keyword: prQuery.keyword || undefined,
      status: prQuery.status || undefined,
      warehouseId: prQuery.warehouseId
    })
    prList.value = res.list
    prTotal.value = res.total
  } finally {
    prLoading.value = false
  }
}

function validateSelectionSameWarehouse(): number | null {
  if (selectedAlerts.value.length === 0) {
    ElMessage.warning('请先勾选需要补货的预警商品')
    return null
  }
  const whIds = new Set(selectedAlerts.value.map((x) => x.warehouseId))
  if (whIds.size > 1) {
    ElMessage.warning('一次补货请勾选同一仓库下的预警商品（可先按仓库筛选）')
    return null
  }
  return selectedAlerts.value[0].warehouseId
}

async function handleGeneratePr() {
  const whId = validateSelectionSameWarehouse()
  if (!whId) return
  const sup = suppliers.value.find((s) => s.id === chosenSupplierId.value)
  actionBusy.value = true
  try {
    const pr = await createPurchaseRequest({
      warehouseId: whId,
      supplierId: sup?.id ?? null,
      supplierName: sup?.name ?? selectedAlerts.value[0].defaultSupplier ?? undefined,
      sourceType: 'INVENTORY_ALERT',
      urgency: 'HIGH',
      remark: '低库存预警自动汇总补货申请',
      items: selectedAlerts.value.map((x) => ({
        productId: x.productId,
        currentStock: x.availableStock,
        safetyStock: x.safetyStock,
        suggestedQty: x.suggestedQty,
        requestQty: Number(x.editQty) || Number(x.suggestedQty),
        estimatedPrice: Number(x.defaultPurchasePrice) || 0
      }))
    })
    ElMessage.success('已生成采购申请单：' + pr.requestNo)
    activeTab.value = 'requests'
    await loadRequests()
  } finally {
    actionBusy.value = false
  }
}

async function handleDirectPo() {
  const whId = validateSelectionSameWarehouse()
  if (!whId) return
  await ElMessageBox.confirm(
    '确认将已勾选的 ' + selectedAlerts.value.length + ' 项低库存商品直接转为采购草稿单（purchase_orders）？',
    '一键生成采购草稿',
    { type: 'warning' }
  )
  const sup = suppliers.value.find((s) => s.id === chosenSupplierId.value)
  actionBusy.value = true
  try {
    const po = await createDirectPoFromAlerts({
      warehouseId: whId,
      supplierId: sup?.id ?? null,
      supplierName: sup?.name ?? selectedAlerts.value[0].defaultSupplier ?? '待确认供应商',
      remark: '低库存预警一键补货生成',
      items: selectedAlerts.value.map((x) => ({
        productId: x.productId,
        requestQty: Number(x.editQty) || Number(x.suggestedQty),
        estimatedPrice: Number(x.defaultPurchasePrice) || 0
      }))
    })
    ElMessage.success('已直接生成采购草稿单：' + po.orderNo)
    await loadAlerts()
  } finally {
    actionBusy.value = false
  }
}

async function handleConvertPr(row: PurchaseRequest) {
  await ElMessageBox.confirm('确认将采购申请 ' + row.requestNo + ' 转为正式采购草稿单？', '转采购单', { type: 'warning' })
  const res = await convertPurchaseRequestToPo(row.id)
  ElMessage.success('已生成采购单：' + (res.convertedPoNo || res.purchaseOrder?.orderNo || ''))
  loadRequests()
}

async function handleDeletePr(row: PurchaseRequest) {
  await ElMessageBox.confirm('确认删除采购申请 ' + row.requestNo + '？', '删除确认', { type: 'warning' })
  await deletePurchaseRequest(row.id)
  ElMessage.success('已删除')
  loadRequests()
}

onMounted(async () => {
  await loadOptions()
  await Promise.all([loadAlerts(), loadRequests()])
})
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">采购申请与库存预警一键补货</h2>
        <p class="text-xs text-slate-500 mt-0.5">自动汇总低于安全阈值的商品与建议补货量，支持一键生成采购申请单或直接转为采购草稿单</p>
      </div>
      <el-button @click="activeTab === 'alerts' ? loadAlerts() : loadRequests()">
        <RefreshCw class="w-4 h-4 mr-1" />刷新数据
      </el-button>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <el-tabs v-model="activeTab">
        <el-tab-pane name="alerts">
          <template #label>
            <span class="inline-flex items-center gap-1.5">
              <AlertTriangle class="w-4 h-4 text-amber-500" />
              库存预警补货建议 ({{ alertList.length }})
            </span>
          </template>

          <div class="flex flex-wrap items-center justify-between gap-3 mb-4">
            <div class="flex flex-wrap items-center gap-2">
              <el-select v-model="alertFilter.warehouseId" placeholder="按仓库筛选" clearable class="w-40" @change="loadAlerts">
                <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
              </el-select>
              <el-input v-model="alertFilter.keyword" placeholder="SKU / 商品名 / 默认供应商" clearable class="w-56" @keyup.enter="loadAlerts" />
              <el-button type="primary" plain @click="loadAlerts">筛选</el-button>
            </div>
            <div class="flex flex-wrap items-center gap-2">
              <el-select v-model="chosenSupplierId" placeholder="指定补货供应商（可选）" clearable filterable class="w-52">
                <el-option v-for="s in suppliers" :key="s.id" :label="s.name" :value="s.id" />
              </el-select>
              <el-button type="primary" :loading="actionBusy" :disabled="selectedAlerts.length === 0" @click="handleGeneratePr">
                生成采购申请 ({{ selectedAlerts.length }})
              </el-button>
              <el-button type="success" :loading="actionBusy" :disabled="selectedAlerts.length === 0" @click="handleDirectPo">
                <ShoppingCart class="w-4 h-4 mr-1" />直接转采购草稿
              </el-button>
            </div>
          </div>

          <el-table :data="alertList" v-loading="alertLoading" border stripe @selection-change="(rows: any[]) => (selectedAlerts = rows)">
            <el-table-column type="selection" width="46" />
            <el-table-column prop="warehouseName" label="仓库" width="120" />
            <el-table-column prop="sku" label="SKU" width="130" />
            <el-table-column prop="productName" label="商品名称" min-width="150" />
            <el-table-column label="可用库存" width="105" align="right">
              <template #default="{ row }">
                <span class="text-rose-600 font-semibold">{{ Number(row.availableStock) }} {{ row.unit }}</span>
              </template>
            </el-table-column>
            <el-table-column label="安全阈值" width="100" align="right">
              <template #default="{ row }">{{ Number(row.safetyStock) }}</template>
            </el-table-column>
            <el-table-column label="缺口" width="90" align="right">
              <template #default="{ row }">
                <el-tag type="danger" size="small">-{{ Number(row.deficitQty) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="本次补货数量" width="140">
              <template #default="{ row }">
                <el-input-number v-model="row.editQty" :min="1" :precision="0" size="small" controls-position="right" class="w-full" />
              </template>
            </el-table-column>
            <el-table-column label="参考进价" width="105" align="right">
              <template #default="{ row }">¥{{ Number(row.defaultPurchasePrice).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column prop="defaultSupplier" label="默认供应商" width="130">
              <template #default="{ row }">{{ row.defaultSupplier || '-' }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane name="requests" label="采购申请单台账">
          <div class="flex flex-wrap items-center gap-3 mb-4">
            <el-input v-model="prQuery.keyword" placeholder="搜索申请单号 / 供应商" clearable class="w-56" @keyup.enter="loadRequests" />
            <el-select v-model="prQuery.status" placeholder="全部状态" clearable class="w-36" @change="loadRequests">
              <el-option v-for="(m, k) in PR_STATUS_META" :key="k" :label="m.label" :value="k" />
            </el-select>
            <el-button type="primary" plain @click="loadRequests">查询</el-button>
          </div>

          <el-table :data="prList" v-loading="prLoading" border stripe>
            <el-table-column prop="requestNo" label="申请单号" width="165" />
            <el-table-column prop="warehouseName" label="目标仓库" width="120" />
            <el-table-column prop="supplierName" label="建议供应商" min-width="140">
              <template #default="{ row }">{{ row.supplierName || '-' }}</template>
            </el-table-column>
            <el-table-column label="来源" width="110">
              <template #default="{ row }">
                <el-tag :type="row.sourceType === 'INVENTORY_ALERT' ? 'warning' : 'info'" size="small">
                  {{ row.sourceType === 'INVENTORY_ALERT' ? '库存预警' : '手工创建' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="预计总额" width="120" align="right">
              <template #default="{ row }">¥{{ Number(row.totalAmount).toFixed(2) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="105" align="center">
              <template #default="{ row }">
                <el-tag :type="PR_STATUS_META[row.status as PurchaseRequestStatus]?.type || 'info'" size="small">
                  {{ PR_STATUS_META[row.status as PurchaseRequestStatus]?.label || row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="convertedPoNo" label="已转采购单号" width="155">
              <template #default="{ row }">
                <span v-if="row.convertedPoNo" class="text-indigo-600 font-mono text-xs">{{ row.convertedPoNo }}</span>
                <span v-else class="text-slate-400">-</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="180" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.status !== 'CONVERTED' && row.status !== 'REJECTED'" link type="primary" size="small" @click="handleConvertPr(row)">
                  <ArrowRightLeft class="w-3.5 h-3.5 mr-0.5" />转采购单
                </el-button>
                <el-button v-if="row.status !== 'CONVERTED'" link type="danger" size="small" @click="handleDeletePr(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>

          <div class="flex justify-end mt-4">
            <el-pagination
              v-model:current-page="prQuery.page"
              v-model:page-size="prQuery.pageSize"
              :total="prTotal"
              layout="total, prev, pager, next"
              @current-change="loadRequests"
            />
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>
