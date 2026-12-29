<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Download,
  FileCheck2,
  Paperclip,
  Plus,
  RefreshCw,
  Search,
  Trash2,
  Upload
} from 'lucide-vue-next'
import {
  createCustomsDeclaration,
  createCustomsFromShipment,
  deleteCustomsAttachment,
  deleteCustomsDeclaration,
  downloadCustomsAttachment,
  fetchCustomsAttachments,
  fetchCustomsDeclarations,
  fetchCustomsDetail,
  fetchShipments,
  transitionCustomsStatus,
  updateCustomsDeclaration,
  uploadCustomsAttachment,
  type CustomsAttachment,
  type CustomsAttachmentType,
  type CustomsDeclaration,
  type CustomsDeclarationType,
  type CustomsStatus,
  type LogisticsShipment
} from '@/api/logistics'
import { fetchWarehouseOptions } from '@/api/lookup'
import { useAuthStore } from '@/stores/auth'
import type { WarehouseOption } from '@/types/api'
import { formatMoney, toNumber } from '@/utils/format'

const auth = useAuthStore()
const canEdit = computed(() => auth.hasPermission('logistics:customs:edit'))
const canDelete = computed(() => auth.hasPermission('logistics:customs:delete'))

const STATUS_META: Record<
  CustomsStatus,
  { label: string; tag: 'info' | 'warning' | 'primary' | 'success' | 'danger' }
> = {
  DRAFT: { label: '草稿', tag: 'info' },
  PENDING: { label: '已申报待审', tag: 'primary' },
  INSPECTING: { label: '海关查验中', tag: 'warning' },
  RELEASED: { label: '海关已放行', tag: 'success' },
  CLEARED: { label: '清关完成', tag: 'success' },
  EXCEPTION: { label: '清关异常', tag: 'danger' },
  CANCELLED: { label: '已取消', tag: 'info' }
}

const NEXT_STATUS_MAP: Record<CustomsStatus, { status: CustomsStatus; label: string }[]> = {
  DRAFT: [
    { status: 'PENDING', label: '提交申报' },
    { status: 'CANCELLED', label: '取消' }
  ],
  PENDING: [
    { status: 'INSPECTING', label: '转海关查验' },
    { status: 'RELEASED', label: '海关放行' },
    { status: 'CLEARED', label: '清关完成' },
    { status: 'EXCEPTION', label: '标记异常' },
    { status: 'CANCELLED', label: '取消' }
  ],
  INSPECTING: [
    { status: 'RELEASED', label: '查验放行' },
    { status: 'CLEARED', label: '清关完成' },
    { status: 'EXCEPTION', label: '标记异常' },
    { status: 'CANCELLED', label: '取消' }
  ],
  RELEASED: [
    { status: 'CLEARED', label: '清关完成' },
    { status: 'EXCEPTION', label: '标记异常' }
  ],
  EXCEPTION: [
    { status: 'PENDING', label: '重新申报' },
    { status: 'CANCELLED', label: '取消' }
  ],
  CLEARED: [],
  CANCELLED: []
}

const ATTACHMENT_TYPE_LABELS: Record<CustomsAttachmentType, string> = {
  PACKING_LIST: '装箱单',
  COMMERCIAL_INVOICE: '商业发票',
  BILL_OF_LADING: '提单 / 运单',
  CERTIFICATE_OF_ORIGIN: '原产地证',
  CUSTOMS_FORM: '报关单底单',
  OTHER: '其他单证'
}

const warehouses = ref<WarehouseOption[]>([])
const shipmentOptions = ref<LogisticsShipment[]>([])

const list = ref<CustomsDeclaration[]>([])
const total = ref(0)
const summary = ref<Record<string, number | string | null>>({})
const loading = ref(false)

const filters = reactive<{
  keyword: string
  hsCode: string
  declarationType: CustomsDeclarationType | ''
  status: CustomsStatus | ''
  warehouseId: number | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  keyword: '',
  hsCode: '',
  declarationType: '',
  status: '',
  warehouseId: '',
  startDate: '',
  endDate: '',
  page: 1,
  pageSize: 10
})

// ---------- 新建 / 编辑报关单 ----------
const formVisible = ref(false)
const formSaving = ref(false)
const editingId = ref<number | null>(null)

interface EditableCustomsItem {
  productId?: number | null
  sku: string
  productName: string
  hsCode: string
  declarationElements: string
  quantity: number
  unit: string
  unitPrice: number
  dutyRate: number
  originCountry: string
}

const form = reactive({
  shipmentId: null as number | null,
  declarationType: 'EXPORT' as CustomsDeclarationType,
  tradeMode: '一般贸易',
  customsPort: '',
  brokerName: '',
  incoterm: 'FOB',
  originCountry: 'CN',
  destinationCountry: '',
  currency: 'USD',
  vatAmount: 0,
  remark: '',
  items: [] as EditableCustomsItem[]
})

function emptyCustomsItem(): EditableCustomsItem {
  return {
    productId: null,
    sku: '',
    productName: '',
    hsCode: '',
    declarationElements: '',
    quantity: 1,
    unit: '件',
    unitPrice: 0,
    dutyRate: 0,
    originCountry: 'CN'
  }
}

const calcTotals = computed(() => {
  let declared = 0
  let duty = 0
  for (const it of form.items) {
    const val = (Number(it.quantity) || 0) * (Number(it.unitPrice) || 0)
    declared += val
    duty += val * (Number(it.dutyRate) || 0)
  }
  return { declared, duty }
})

async function loadShipmentsForPicker() {
  try {
    const res = await fetchShipments({ page: 1, pageSize: 100 })
    shipmentOptions.value = res.list.filter((s) => s.status !== 'CANCELLED')
  } catch {
    shipmentOptions.value = []
  }
}

async function openCreate() {
  editingId.value = null
  Object.assign(form, {
    shipmentId: null,
    declarationType: 'EXPORT',
    tradeMode: '一般贸易',
    customsPort: '',
    brokerName: '',
    incoterm: 'FOB',
    originCountry: 'CN',
    destinationCountry: '',
    currency: 'USD',
    vatAmount: 0,
    remark: '',
    items: [emptyCustomsItem()]
  })
  formVisible.value = true
  await loadShipmentsForPicker()
}

async function openEdit(row: CustomsDeclaration) {
  const detail = await fetchCustomsDetail(row.id)
  editingId.value = detail.id
  Object.assign(form, {
    shipmentId: detail.shipmentId,
    declarationType: detail.declarationType,
    tradeMode: detail.tradeMode || '一般贸易',
    customsPort: detail.customsPort ?? '',
    brokerName: detail.brokerName ?? '',
    incoterm: detail.incoterm ?? '',
    originCountry: detail.originCountry || 'CN',
    destinationCountry: detail.destinationCountry ?? '',
    currency: detail.currency || 'USD',
    vatAmount: toNumber(detail.vatAmount),
    remark: detail.remark ?? '',
    items:
      detail.items?.length > 0
        ? detail.items.map((it) => ({
            productId: it.productId ?? null,
            sku: it.sku ?? '',
            productName: it.productName,
            hsCode: it.hsCode,
            declarationElements: it.declarationElements ?? '',
            quantity: toNumber(it.quantity),
            unit: it.unit || '件',
            unitPrice: toNumber(it.unitPrice),
            dutyRate: toNumber(it.dutyRate),
            originCountry: it.originCountry || 'CN'
          }))
        : [emptyCustomsItem()]
  })
  formVisible.value = true
  await loadShipmentsForPicker()
}

async function quickGenerateFromShipment() {
  if (!form.shipmentId) {
    ElMessage.warning('请先选择关联物流发货单')
    return
  }
  formSaving.value = true
  try {
    const created = await createCustomsFromShipment({
      shipmentId: form.shipmentId,
      declarationType: form.declarationType,
      tradeMode: form.tradeMode,
      customsPort: form.customsPort || undefined,
      brokerName: form.brokerName || undefined,
      remark: form.remark || undefined
    })
    ElMessage.success(`已从发货单自动生成报关单 ${created.declarationNo}`)
    formVisible.value = false
    await loadList()
  } finally {
    formSaving.value = false
  }
}

async function submitForm() {
  if (!form.shipmentId) {
    ElMessage.warning('请选择关联物流发货单')
    return
  }
  const validItems = form.items.filter((it) => it.productName.trim() && it.hsCode.trim())
  if (validItems.length === 0) {
    ElMessage.warning('请至少填写一条包含商品名称与 HS 编码的报关明细')
    return
  }
  formSaving.value = true
  try {
    const payload = {
      shipmentId: form.shipmentId,
      declarationType: form.declarationType,
      tradeMode: form.tradeMode,
      customsPort: form.customsPort.trim() || null,
      brokerName: form.brokerName.trim() || null,
      incoterm: form.incoterm || null,
      originCountry: form.originCountry || 'CN',
      destinationCountry: form.destinationCountry.trim() || null,
      currency: form.currency || 'USD',
      vatAmount: form.vatAmount,
      remark: form.remark.trim() || null,
      items: validItems.map((it) => ({
        ...it,
        currency: form.currency || 'USD'
      }))
    }
    if (editingId.value) {
      await updateCustomsDeclaration(editingId.value, payload)
      ElMessage.success('报关单更新成功')
    } else {
      await createCustomsDeclaration(payload)
      ElMessage.success('报关单创建成功')
    }
    formVisible.value = false
    await loadList()
  } finally {
    formSaving.value = false
  }
}

// ---------- 清关状态流转 ----------
const statusVisible = ref(false)
const statusSaving = ref(false)
const statusRow = ref<CustomsDeclaration | null>(null)
const statusForm = reactive({
  status: '' as CustomsStatus | '',
  statusRemark: '',
  location: ''
})

function openStatusDialog(row: CustomsDeclaration, preselect?: CustomsStatus) {
  statusRow.value = row
  const options = NEXT_STATUS_MAP[row.status] ?? []
  statusForm.status = preselect ?? options[0]?.status ?? ''
  statusForm.statusRemark = ''
  statusForm.location = row.customsPort ?? ''
  statusVisible.value = true
}

async function submitStatus() {
  if (!statusRow.value || !statusForm.status) return
  statusSaving.value = true
  try {
    await transitionCustomsStatus(statusRow.value.id, {
      status: statusForm.status,
      statusRemark: statusForm.statusRemark.trim() || undefined,
      location: statusForm.location.trim() || undefined
    })
    ElMessage.success('清关状态已更新并联动运单轨迹')
    statusVisible.value = false
    await loadList()
  } finally {
    statusSaving.value = false
  }
}

// ---------- 附件管理抽屉 ----------
const attVisible = ref(false)
const attDeclaration = ref<CustomsDeclaration | null>(null)
const attachments = ref<CustomsAttachment[]>([])
const attLoading = ref(false)
const attUploading = ref(false)
const uploadFileType = ref<CustomsAttachmentType>('CUSTOMS_FORM')
const fileInputRef = ref<HTMLInputElement | null>(null)

async function openAttachments(row: CustomsDeclaration) {
  attDeclaration.value = row
  attVisible.value = true
  await reloadAttachments()
}

async function reloadAttachments() {
  if (!attDeclaration.value) return
  attLoading.value = true
  try {
    attachments.value = await fetchCustomsAttachments(attDeclaration.value.id)
  } finally {
    attLoading.value = false
  }
}

async function handleFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || !attDeclaration.value) return
  attUploading.value = true
  try {
    await uploadCustomsAttachment(attDeclaration.value.id, file, uploadFileType.value)
    ElMessage.success('报关单证上传成功')
    await reloadAttachments()
    await loadList()
  } finally {
    attUploading.value = false
    input.value = ''
  }
}

async function handleDeleteAttachment(att: CustomsAttachment) {
  await ElMessageBox.confirm(`确定删除附件「${att.fileName}」吗？`, '删除确认', { type: 'warning' })
  await deleteCustomsAttachment(att.id)
  ElMessage.success('附件已删除')
  await reloadAttachments()
  await loadList()
}

async function handleDelete(row: CustomsDeclaration) {
  await ElMessageBox.confirm(`确定删除报关单「${row.declarationNo}」吗？`, '删除确认', { type: 'warning' })
  await deleteCustomsDeclaration(row.id)
  ElMessage.success('报关单已删除')
  await loadList()
}

function formatBytes(size: number): string {
  if (size < 1024) return `${size} B`
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`
  return `${(size / 1024 / 1024).toFixed(2)} MB`
}

// ---------- 列表加载 ----------
async function loadList() {
  loading.value = true
  try {
    const res = await fetchCustomsDeclarations(filters)
    list.value = res.list
    total.value = res.total
    summary.value = res.summary ?? {}
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  filters.page = 1
  loadList()
}

function handleReset() {
  Object.assign(filters, {
    keyword: '',
    hsCode: '',
    declarationType: '',
    status: '',
    warehouseId: '',
    startDate: '',
    endDate: '',
    page: 1
  })
  loadList()
}

onMounted(async () => {
  warehouses.value = await fetchWarehouseOptions().catch(() => [])
  await loadList()
})
</script>

<template>
  <div class="p-4 sm:p-6 space-y-4">
    <!-- 顶部标题 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h1 class="text-xl font-bold text-slate-800 dark:text-slate-100 flex items-center gap-2">
          <FileCheck2 class="w-5 h-5 text-emerald-600" />
          报关与清关管理
        </h1>
        <p class="text-xs text-slate-500 mt-0.5">
          管理进出口报关单、HS 编码与规范申报要素、税费试算、清关状态流转及报关单/提单附件归档
        </p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="loadList">
          <RefreshCw class="w-4 h-4 mr-1" />
          刷新
        </el-button>
        <el-button v-if="canEdit" type="primary" @click="openCreate">
          <Plus class="w-4 h-4 mr-1" />
          新建报关单
        </el-button>
      </div>
    </div>

    <!-- KPI 统计 -->
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-3">
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">报关单总数</div>
        <div class="text-2xl font-bold text-slate-800 dark:text-slate-100 mt-1">{{ summary.totalCount ?? total }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">申报/查验中</div>
        <div class="text-2xl font-bold text-blue-600 mt-1">{{ summary.processingCount ?? 0 }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">清关异常</div>
        <div class="text-2xl font-bold text-rose-600 mt-1">{{ summary.exceptionCount ?? 0 }}</div>
      </div>
      <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
        <div class="text-xs text-slate-500">已结关完成</div>
        <div class="text-2xl font-bold text-emerald-600 mt-1">{{ summary.clearedCount ?? 0 }}</div>
      </div>
    </div>

    <!-- 筛选栏 -->
    <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
      <div class="flex flex-wrap items-center gap-2.5">
        <el-input
          v-model="filters.keyword"
          placeholder="报关单号 / 发货单号 / 口岸 / 报关行"
          clearable
          class="w-full sm:w-60"
          @keyup.enter="handleSearch"
        >
          <template #prefix><Search class="w-4 h-4 text-slate-400" /></template>
        </el-input>
        <el-input
          v-model="filters.hsCode"
          placeholder="按 HS 编码筛选"
          clearable
          class="w-40"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="filters.declarationType" placeholder="进出口" clearable class="w-28">
          <el-option label="出口报关" value="EXPORT" />
          <el-option label="进口清关" value="IMPORT" />
        </el-select>
        <el-select v-model="filters.status" placeholder="清关状态" clearable class="w-36">
          <el-option v-for="(meta, key) in STATUS_META" :key="key" :label="meta.label" :value="key" />
        </el-select>
        <el-select v-model="filters.warehouseId" placeholder="仓库" clearable class="w-36">
          <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
        </el-select>
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
      </div>
    </div>

    <!-- 列表表格 -->
    <div class="bg-white dark:bg-slate-900 rounded-xl border border-slate-200/80 dark:border-slate-800 p-4">
      <el-table v-loading="loading" :data="list" stripe class="w-full">
        <el-table-column label="报关单号 / 关联发货单" min-width="190">
          <template #default="{ row }">
            <div class="font-semibold text-slate-800 dark:text-slate-100">{{ row.declarationNo }}</div>
            <div class="text-xs text-slate-500">运单：{{ row.shipmentNo }}</div>
          </template>
        </el-table-column>

        <el-table-column label="类型 / 贸易方式" min-width="140">
          <template #default="{ row }">
            <el-tag size="small" :type="row.declarationType === 'EXPORT' ? 'primary' : 'warning'">
              {{ row.declarationType === 'EXPORT' ? '出口' : '进口' }}
            </el-tag>
            <div class="text-xs text-slate-500 mt-1">{{ row.tradeMode }}</div>
          </template>
        </el-table-column>

        <el-table-column label="口岸 / 报关行" min-width="165">
          <template #default="{ row }">
            <div class="text-sm truncate">{{ row.customsPort || '-' }}</div>
            <div class="text-xs text-slate-500 truncate">{{ row.brokerName || '-' }}</div>
          </template>
        </el-table-column>

        <el-table-column label="申报总价 / 税费" min-width="160">
          <template #default="{ row }">
            <div class="text-sm font-semibold">{{ row.currency }} {{ formatMoney(row.totalDeclaredValue) }}</div>
            <div class="text-xs text-slate-500">
              关税 {{ formatMoney(row.dutyAmount) }} / 增值税 {{ formatMoney(row.vatAmount) }}
            </div>
          </template>
        </el-table-column>

        <el-table-column label="清关状态" width="135">
          <template #default="{ row }">
            <el-tag :type="STATUS_META[row.status as CustomsStatus]?.tag ?? 'info'">
              {{ STATUS_META[row.status as CustomsStatus]?.label ?? row.status }}
            </el-tag>
            <div v-if="row.statusRemark" class="text-[11px] text-slate-400 truncate mt-0.5" :title="row.statusRemark">
              {{ row.statusRemark }}
            </div>
          </template>
        </el-table-column>

        <el-table-column label="单证附件" width="95">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openAttachments(row)">
              <Paperclip class="w-3.5 h-3.5 mr-0.5" />
              {{ row.attachmentCount ?? 0 }}
            </el-button>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <div class="flex flex-wrap items-center gap-1">
              <el-button
                v-if="canEdit && (row.status === 'DRAFT' || row.status === 'EXCEPTION')"
                link
                type="primary"
                size="small"
                @click="openEdit(row)"
              >
                编辑
              </el-button>
              <el-button
                v-if="canEdit && (NEXT_STATUS_MAP[row.status as CustomsStatus]?.length ?? 0) > 0"
                link
                type="warning"
                size="small"
                @click="openStatusDialog(row)"
              >
                清关流转
              </el-button>
              <el-button link type="primary" size="small" @click="openAttachments(row)">
                附件
              </el-button>
              <el-button
                v-if="canDelete && (row.status === 'DRAFT' || row.status === 'CANCELLED')"
                link
                type="danger"
                size="small"
                @click="handleDelete(row)"
              >
                <Trash2 class="w-3.5 h-3.5" />
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end mt-4">
        <el-pagination
          v-model:current-page="filters.page"
          v-model:page-size="filters.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="loadList"
          @size-change="handleSearch"
        />
      </div>
    </div>

    <!-- 新建/编辑报关单弹窗 -->
    <el-dialog
      v-model="formVisible"
      :title="editingId ? '编辑报关单' : '新建报关单'"
      width="920px"
      top="4vh"
      destroy-on-close
    >
      <div class="space-y-4 max-h-[72vh] overflow-y-auto pr-1">
        <el-form label-position="top">
          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <el-form-item label="关联物流发货单 *">
              <el-select v-model="form.shipmentId" :disabled="!!editingId" filterable placeholder="选择发货单" class="w-full">
                <el-option
                  v-for="s in shipmentOptions"
                  :key="s.id"
                  :label="`${s.shipmentNo} | ${s.customerName || '-'} | ${s.trackingNo || '无单号'}`"
                  :value="s.id"
                />
              </el-select>
            </el-form-item>
            <el-form-item label="报关类型">
              <el-select v-model="form.declarationType" class="w-full">
                <el-option label="出口报关 (EXPORT)" value="EXPORT" />
                <el-option label="进口清关 (IMPORT)" value="IMPORT" />
              </el-select>
            </el-form-item>
            <el-form-item label="贸易方式">
              <el-input v-model="form.tradeMode" placeholder="一般贸易 / 跨境电商B2B" />
            </el-form-item>

            <el-form-item label="报关口岸">
              <el-input v-model="form.customsPort" placeholder="如：深圳皇岗海关 / 机场海关" />
            </el-form-item>
            <el-form-item label="报关行 / 清关代理">
              <el-input v-model="form.brokerName" placeholder="报关行名称" />
            </el-form-item>
            <el-form-item label="币种 / 贸易术语">
              <div class="flex gap-1.5 w-full">
                <el-select v-model="form.currency" class="w-1/2">
                  <el-option label="USD" value="USD" />
                  <el-option label="CNY" value="CNY" />
                  <el-option label="EUR" value="EUR" />
                </el-select>
                <el-input v-model="form.incoterm" placeholder="FOB/CIF" class="w-1/2" />
              </div>
            </el-form-item>

            <el-form-item label="原产国">
              <el-input v-model="form.originCountry" placeholder="CN" />
            </el-form-item>
            <el-form-item label="目的国">
              <el-input v-model="form.destinationCountry" placeholder="United States" />
            </el-form-item>
            <el-form-item label="预计增值税额">
              <el-input-number v-model="form.vatAmount" :min="0" :precision="2" controls-position="right" class="!w-full" />
            </el-form-item>
          </div>

          <el-form-item label="备注">
            <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="随附单证或清关说明" />
          </el-form-item>
        </el-form>

        <!-- 报关商品与 HS 编码明细 -->
        <div class="border border-slate-200 dark:border-slate-800 rounded-lg p-3">
          <div class="flex flex-wrap items-center justify-between gap-2 mb-2">
            <div class="text-sm font-semibold">
              报关商品明细（申报总价：{{ form.currency }} {{ formatMoney(calcTotals.declared) }}，预计关税：{{ formatMoney(calcTotals.duty) }}）
            </div>
            <div class="flex items-center gap-2">
              <el-button
                v-if="!editingId && form.shipmentId"
                size="small"
                type="success"
                plain
                :loading="formSaving"
                @click="quickGenerateFromShipment"
              >
                直接按发货单明细一键生成
              </el-button>
              <el-button size="small" type="primary" plain @click="form.items.push(emptyCustomsItem())">
                + 添加商品行
              </el-button>
            </div>
          </div>

          <div class="overflow-x-auto">
            <table class="w-full text-xs border-collapse min-w-[820px]">
              <thead>
                <tr class="bg-slate-50 dark:bg-slate-800 text-slate-600 dark:text-slate-300">
                  <th class="p-1.5 text-left border w-36">商品名称 *</th>
                  <th class="p-1.5 text-left border w-28">HS 编码 *</th>
                  <th class="p-1.5 text-left border">规范申报要素</th>
                  <th class="p-1.5 text-right border w-20">数量</th>
                  <th class="p-1.5 text-right border w-24">单价</th>
                  <th class="p-1.5 text-right border w-20">税率(小数)</th>
                  <th class="p-1.5 text-center border w-12">删</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(it, idx) in form.items" :key="idx">
                  <td class="p-1 border">
                    <el-input v-model="it.productName" size="small" placeholder="商品名称" />
                  </td>
                  <td class="p-1 border">
                    <el-input v-model="it.hsCode" size="small" placeholder="10位HS编码" />
                  </td>
                  <td class="p-1 border">
                    <el-input v-model="it.declarationElements" size="small" placeholder="品牌|型号|材质|用途" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.quantity" size="small" :min="0.001" :precision="3" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.unitPrice" size="small" :min="0" :precision="2" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border">
                    <el-input-number v-model="it.dutyRate" size="small" :min="0" :max="5" :step="0.01" :precision="4" :controls="false" class="!w-full" />
                  </td>
                  <td class="p-1 border text-center">
                    <el-button link type="danger" size="small" :disabled="form.items.length <= 1" @click="form.items.splice(idx, 1)">
                      <Trash2 class="w-3.5 h-3.5" />
                    </el-button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>

      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="submitForm">保存报关单</el-button>
      </template>
    </el-dialog>

    <!-- 清关状态流转弹窗 -->
    <el-dialog v-model="statusVisible" title="清关状态流转" width="460px">
      <el-form label-position="top">
        <el-form-item label="目标清关状态">
          <el-select v-model="statusForm.status" class="w-full">
            <el-option
              v-for="opt in (statusRow ? NEXT_STATUS_MAP[statusRow.status] : [])"
              :key="opt.status"
              :label="opt.label"
              :value="opt.status"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="口岸 / 地点">
          <el-input v-model="statusForm.location" placeholder="如：深圳机场海关" />
        </el-form-item>
        <el-form-item label="清关/查验/异常备注">
          <el-input v-model="statusForm.statusRemark" type="textarea" :rows="3" placeholder="填写放行单号、查验原因或异常说明" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="statusVisible = false">取消</el-button>
        <el-button type="primary" :loading="statusSaving" @click="submitStatus">确认流转</el-button>
      </template>
    </el-dialog>

    <!-- 报关附件抽屉 -->
    <el-drawer v-model="attVisible" title="报关单证与附件管理" size="480px">
      <div v-if="attDeclaration" class="space-y-4">
        <div class="p-3 rounded-lg bg-slate-50 dark:bg-slate-800/60 text-xs">
          <div class="font-semibold text-sm">{{ attDeclaration.declarationNo }}</div>
          <div class="text-slate-500 mt-0.5">关联运单：{{ attDeclaration.shipmentNo }} ｜ 口岸：{{ attDeclaration.customsPort || '-' }}</div>
        </div>

        <div v-if="canEdit" class="p-3 rounded-lg border border-dashed border-slate-300 dark:border-slate-700 space-y-2">
          <div class="text-xs font-semibold">上传新附件（PDF / 图片 / Office，≤10MB）</div>
          <div class="flex items-center gap-2">
            <el-select v-model="uploadFileType" size="small" class="w-40">
              <el-option v-for="(label, key) in ATTACHMENT_TYPE_LABELS" :key="key" :label="label" :value="key" />
            </el-select>
            <input ref="fileInputRef" type="file" class="hidden" @change="handleFileChange" />
            <el-button size="small" type="primary" :loading="attUploading" @click="fileInputRef?.click()">
              <Upload class="w-3.5 h-3.5 mr-1" />
              选择文件上传
            </el-button>
          </div>
        </div>

        <div v-loading="attLoading" class="space-y-2">
          <div v-if="attachments.length === 0" class="text-center text-xs text-slate-400 py-8">
            暂无报关单证附件
          </div>
          <div
            v-for="att in attachments"
            :key="att.id"
            class="flex items-center justify-between p-2.5 rounded-lg border border-slate-200 dark:border-slate-800"
          >
            <div class="min-w-0 pr-2">
              <div class="text-xs font-medium truncate" :title="att.fileName">{{ att.fileName }}</div>
              <div class="text-[11px] text-slate-400 mt-0.5">
                <el-tag size="small" effect="plain">{{ ATTACHMENT_TYPE_LABELS[att.fileType] ?? att.fileType }}</el-tag>
                <span class="ml-1.5">{{ formatBytes(att.fileSize) }}</span>
              </div>
            </div>
            <div class="flex items-center gap-1 shrink-0">
              <el-button link type="primary" size="small" @click="downloadCustomsAttachment(att.id, att.fileName)">
                <Download class="w-3.5 h-3.5" />
              </el-button>
              <el-button v-if="canEdit" link type="danger" size="small" @click="handleDeleteAttachment(att)">
                <Trash2 class="w-3.5 h-3.5" />
              </el-button>
            </div>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>
