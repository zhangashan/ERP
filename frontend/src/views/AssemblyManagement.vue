<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { AlertTriangle, CheckCircle2, Layers, Plus, Printer, ShieldCheck, ShoppingCart } from 'lucide-vue-next'
import {
  createAssembly,
  fetchAssemblyOrders,
  previewAssembly,
  type AssemblyOrder,
  type AssemblyPreviewResult,
  type AssemblySummary
} from '@/api/assembly'
import { fetchWarehouseOptions } from '@/api/lookup'
import { getProductBom } from '@/api/product'
import { useSiteStore } from '@/stores/site'
import { printElement } from '@/utils/print'
import ProductSelect from '@/components/ai/ProductSelect.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  useBreakpoint,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import type { Product, WarehouseOption } from '@/types/api'
import { formatQty, toNumber } from '@/utils/format'

const PREFILL_KEY = 'erp_purchase_prefill'

const router = useRouter()
const { isMobile } = useBreakpoint()

const warehouses = ref<WarehouseOption[]>([])
const list = ref<AssemblyOrder[]>([])
const total = ref(0)
const summary = ref<AssemblySummary | null>(null)
const loading = ref(false)

const filters = reactive<{
  orderNo: string
  productName: string
  warehouseId: number | ''
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  orderNo: '',
  productName: '',
  warehouseId: '',
  startDate: '',
  endDate: '',
  page: 1,
  pageSize: 10
})

const dateRange = computed<[string, string] | null>({
  get: (): [string, string] | null =>
    filters.startDate && filters.endDate ? [filters.startDate, filters.endDate] : null,
  set: (val: [string, string] | null) => {
    filters.startDate = val?.[0] ?? ''
    filters.endDate = val?.[1] ?? ''
  }
})

const kpiCards = computed(() => {
  const s = summary.value
  const pageCompleted = s?.pageCompletedCount ?? list.value.filter((i) => i.status === 'COMPLETED').length
  return [
    {
      key: 'total',
      label: '组装单总数',
      value: String(s?.totalCount ?? total.value),
      hint: '当前筛选条件下组装单数量',
      icon: Layers,
      tone: 'indigo'
    },
    {
      key: 'completed',
      label: '本页已完成',
      value: String(pageCompleted),
      hint: '零件扣减与成品入库已生效',
      icon: CheckCircle2,
      tone: 'emerald'
    },
    {
      key: 'acid',
      label: '事务保障',
      value: '原子执行',
      hint: '扣料、入库、流水、单据同一事务提交',
      icon: ShieldCheck,
      tone: 'violet'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.warehouseId !== '') {
    const wh = warehouses.value.find((w) => w.id === filters.warehouseId)
    chips.push({ key: 'warehouseId', label: `仓库：${wh?.name ?? filters.warehouseId}` })
  }
  if (filters.productName.trim()) {
    chips.push({ key: 'productName', label: `成品：${filters.productName.trim()}` })
  }
  if (filters.startDate || filters.endDate) {
    chips.push({ key: 'date', label: `日期：${filters.startDate || '...'} ~ ${filters.endDate || '...'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'productName') filters.productName = ''
  else if (key === 'date') {
    filters.startDate = ''
    filters.endDate = ''
  }
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.orderNo = ''
  filters.productName = ''
  filters.warehouseId = ''
  filters.startDate = ''
  filters.endDate = ''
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
    const res = await fetchAssemblyOrders({
      orderNo: filters.orderNo.trim() || undefined,
      productName: filters.productName.trim() || undefined,
      warehouseId: filters.warehouseId === '' ? undefined : filters.warehouseId,
      startDate: filters.startDate || undefined,
      endDate: filters.endDate || undefined,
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

/* ---------------- 新建组装单 + 实时 BOM 预览 ---------------- */
const createOpen = ref(false)
const submitting = ref(false)
const previewLoading = ref(false)
const preview = ref<AssemblyPreviewResult | null>(null)
const selectedProductUnit = ref('件')
let previewTimer: ReturnType<typeof setTimeout> | null = null
let previewSeq = 0

const form = reactive<{
  warehouseId: number | null
  finishedProductId: number | null
  quantity: number
  remark: string
}>({
  warehouseId: null,
  finishedProductId: null,
  quantity: 1,
  remark: ''
})

const shortageParts = computed(() =>
  (preview.value?.parts ?? []).filter((p) => !p.sufficient || toNumber(p.shortageQty) > 0)
)

const canSubmit = computed(() => {
  if (!form.warehouseId || !form.finishedProductId || toNumber(form.quantity) <= 0) return false
  if (previewLoading.value || !preview.value) return false
  return preview.value.canAssemble && preview.value.parts.length > 0
})

function openCreate() {
  form.warehouseId = warehouses.value[0]?.id ?? null
  form.finishedProductId = null
  form.quantity = 1
  form.remark = ''
  selectedProductUnit.value = '件'
  preview.value = null
  createOpen.value = true
}

function onSelectFinished(product: Product) {
  selectedProductUnit.value = product.unit || '件'
}

async function runPreview() {
  if (!createOpen.value || !form.warehouseId || !form.finishedProductId || toNumber(form.quantity) <= 0) {
    preview.value = null
    return
  }
  const my = ++previewSeq
  previewLoading.value = true
  try {
    const res = await previewAssembly({
      warehouseId: form.warehouseId,
      finishedProductId: form.finishedProductId,
      quantity: Number(toNumber(form.quantity).toFixed(3))
    })
    if (my === previewSeq) preview.value = res
  } catch {
    if (my === previewSeq) preview.value = null
  } finally {
    if (my === previewSeq) previewLoading.value = false
  }
}

watch(
  () => [createOpen.value, form.warehouseId, form.finishedProductId, form.quantity] as const,
  () => {
    if (previewTimer) clearTimeout(previewTimer)
    if (!createOpen.value || !form.warehouseId || !form.finishedProductId || toNumber(form.quantity) <= 0) {
      preview.value = null
      return
    }
    previewTimer = setTimeout(runPreview, 220)
  }
)

onBeforeUnmount(() => {
  if (previewTimer) clearTimeout(previewTimer)
})

function generatePurchaseDraft() {
  if (!preview.value || !shortageParts.value.length) return
  const firstSupplier = shortageParts.value.find((p) => p.defaultSupplier)?.defaultSupplier ?? ''
  const prefill = {
    warehouseId: preview.value.warehouseId,
    supplier: firstSupplier,
    remark: `由新建组装单生成（${preview.value.finishedName} ×${formatQty(preview.value.quantity)}）`,
    items: shortageParts.value.map((p) => ({
      productId: p.partProductId,
      sku: p.sku,
      productName: p.name,
      unit: p.unit,
      quantity: toNumber(p.shortageQty) > 0 ? toNumber(p.shortageQty) : toNumber(p.requiredQty),
      unitPrice: toNumber(p.defaultPurchasePrice)
    }))
  }
  sessionStorage.setItem(PREFILL_KEY, JSON.stringify(prefill))
  createOpen.value = false
  router.push({ path: '/purchase', query: { from: 'assembly' } })
}

async function submitAssembly() {
  if (!canSubmit.value || !form.warehouseId || !form.finishedProductId) return
  submitting.value = true
  try {
    const order = await createAssembly({
      warehouseId: form.warehouseId,
      finishedProductId: form.finishedProductId,
      quantity: Number(toNumber(form.quantity).toFixed(3)),
      remark: form.remark.trim() || undefined
    })
    ElMessage.success(`组装完成，单号 ${order.orderNo}`)
    createOpen.value = false
    loadList()
  } catch {
    // 已提示
  } finally {
    submitting.value = false
  }
}

const siteStore = useSiteStore()

/* ---------------- 生产组装单标准打印预览 ---------------- */
interface PrintBomPart {
  sku: string
  name: string
  unit: string
  bomUnitQty: number | null
  consumedQty: number
}

const printOpen = ref(false)
const printLoading = ref(false)
const printOrder = ref<AssemblyOrder | null>(null)
const printParts = ref<PrintBomPart[]>([])
const printSheetRef = ref<HTMLElement | null>(null)

async function openPrint(row: AssemblyOrder) {
  printOrder.value = row
  printParts.value = []
  printOpen.value = true
  const orderQty = toNumber(row.quantity)
  if (row.items?.length) {
    printParts.value = row.items.map((it) => ({
      sku: it.sku,
      name: it.productName || it.name || '',
      unit: it.unit || '件',
      bomUnitQty: it.bomUnitQty != null ? toNumber(it.bomUnitQty) : orderQty > 0 ? Number((toNumber(it.quantity) / orderQty).toFixed(3)) : null,
      consumedQty: toNumber(it.quantity)
    }))
    return
  }
  printLoading.value = true
  try {
    const bom = await getProductBom(row.finishedProductId)
    printParts.value = (bom.items ?? []).map((it) => {
      const unitQty = toNumber(it.quantity)
      return {
        sku: it.sku,
        name: it.name,
        unit: it.unit || '件',
        bomUnitQty: unitQty,
        consumedQty: Number((unitQty * orderQty).toFixed(3))
      }
    })
  } catch {
    printParts.value = []
  } finally {
    printLoading.value = false
  }
}

function handlePrint() {
  if (!printOrder.value) return
  printElement(printSheetRef.value, `生产组装单-${printOrder.value.orderNo}`)
}

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新建组装单',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.ASSEMBLE_CREATE,
    onClick: openCreate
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
        <div class="page-eyebrow">ASSEMBLY &amp; PRODUCTION</div>
        <h1 class="page-title">生产组装</h1>
        <p class="page-sub">按 BOM 自动展开零件消耗，原子完成扣料、成品入库与库存流水。</p>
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
        v-model="filters.orderNo"
        placeholder="搜索组装单号（如 ASM...）"
        :chips="filterChips"
        title="筛选组装单"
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
            <label v-if="mobile" class="filter-label">成品名称</label>
            <el-input v-model="filters.productName" placeholder="搜索成品名称" clearable @keyup.enter="searchList" />
          </div>
          <template v-if="mobile">
            <div class="filter-item is-mobile">
              <label class="filter-label">开始日期</label>
              <input v-model="filters.startDate" type="date" class="erp-input" />
            </div>
            <div class="filter-item is-mobile">
              <label class="filter-label">结束日期</label>
              <input v-model="filters.endDate" type="date" class="erp-input" />
            </div>
          </template>
          <div v-else class="filter-item-date">
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              clearable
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
        empty-text="暂无生产组装记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">组装单列表 <strong>{{ total }}</strong></span>
            <span class="toolbar-hint">执行即扣减零件库存并增加成品库存</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="orderNo" label="组装单号" min-width="175">
              <template #default="{ row }">
                <span class="mono-text font-medium">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库" min-width="100" />
            <el-table-column label="成品" min-width="200">
              <template #default="{ row }">
                <div class="font-medium">{{ row.productName }}</div>
                <div class="text-xs text-[var(--erp-text-3)] mono-text">{{ row.sku }}</div>
              </template>
            </el-table-column>
            <el-table-column label="组装数量" min-width="120" align="right">
              <template #default="{ row }">
                <span class="num-text font-semibold">{{ formatQty(row.quantity) }} {{ row.unit || '件' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="createdAt" label="组装时间" min-width="165" />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag type="success" effect="light" round>
                  {{ row.status === 'COMPLETED' ? '已完成' : row.status }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-[var(--erp-text-2)]">{{ row.remark || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="96" fixed="right">
              <template #default="{ row }">
                <button type="button" class="link-btn" @click="openPrint(row)">
                  <Printer :size="14" />打印
                </button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-text font-semibold">{{ row.orderNo }}</span>
            <el-tag type="success" size="small" round>
              {{ row.status === 'COMPLETED' ? '已完成' : row.status }}
            </el-tag>
          </div>
          <div class="m-card-body">
            <div class="m-kv">
              <span>组装成品</span>
              <strong>{{ row.productName }}</strong>
              <span class="mono-text text-xs">{{ row.sku }}</span>
            </div>
            <div class="m-kv">
              <span>组装数量</span>
              <strong class="num-text text-[var(--erp-primary)]">{{ formatQty(row.quantity) }} {{ row.unit || '件' }}</strong>
            </div>
            <div class="m-kv"><span>仓库</span><strong>{{ row.warehouseName }}</strong></div>
            <div class="m-kv"><span>组装时间</span><span>{{ row.createdAt }}</span></div>
          </div>
          <div v-if="row.remark" class="m-card-remark">备注：{{ row.remark }}</div>
          <div class="m-card-actions">
            <button type="button" class="erp-btn flex-1" @click="openPrint(row)">
              <Printer :size="15" />打印组装单
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- 新建组装单弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="执行生产组装"
      width="780px"
      confirm-text="执行组装"
      :loading="submitting"
      :confirm-disabled="!canSubmit"
      @confirm="submitAssembly"
    >
      <div class="info-banner">
        提交后会立即扣减零件库存、增加成品库存，并写入组装单和库存流水（同一事务提交）。
      </div>

      <el-form label-position="top" class="mt-3">
        <div class="form-grid-3">
          <el-form-item label="组装仓库" required>
            <el-select v-model="form.warehouseId" placeholder="请选择组装仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="组装成品" required>
            <ProductSelect
              v-model="form.finishedProductId"
              type="FINISHED"
              placeholder="搜索成品名称或 SKU"
              @select="onSelectFinished"
            />
          </el-form-item>
          <el-form-item :label="`组装数量（${selectedProductUnit}）`" required>
            <el-input-number
              v-model="form.quantity"
              :min="0.001"
              :precision="3"
              :step="1"
              controls-position="right"
              class="w-full"
            />
          </el-form-item>
        </div>

        <el-form-item label="备注（选填）">
          <el-input v-model="form.remark" placeholder="填写生产批次或说明" maxlength="255" show-word-limit />
        </el-form-item>
      </el-form>

      <!-- BOM 实时预览区 -->
      <div v-loading="previewLoading" class="bom-preview">
        <div class="bom-head">
          <div>
            <div class="bom-title">本次将消耗的零件</div>
            <div v-if="preview" class="text-xs text-[var(--erp-text-2)] mt-0.5">
              {{ preview.finishedName }}（{{ preview.finishedSku }}）× {{ formatQty(preview.quantity) }}
            </div>
          </div>
          <div class="bom-head-right">
            <template v-if="preview && preview.parts.length">
              <el-tag :type="preview.canAssemble ? 'success' : 'danger'" effect="light" round>
                {{ preview.canAssemble ? '库存充足' : `缺料 ${shortageParts.length} 项` }}
              </el-tag>
              <button
                v-if="!preview.canAssemble && shortageParts.length"
                v-permission="PERMISSIONS.PURCHASE_CREATE"
                type="button"
                class="erp-btn erp-btn--primary"
                @click="generatePurchaseDraft"
              >
                <ShoppingCart :size="15" />生成采购单
              </button>
            </template>
          </div>
        </div>

        <div v-if="!form.finishedProductId" class="bom-empty">
          请选择「组装仓库」与「组装成品」，系统将自动按 BOM 展开所需零件并校验可用库存。
        </div>

        <div v-else-if="preview && !preview.parts.length" class="bom-empty is-warn">
          <AlertTriangle :size="18" />
          <span>该成品尚未配置 BOM 零件清单，请先在「商品管理」中为其配置 BOM。</span>
        </div>

        <div v-else-if="preview" class="bom-list">
          <div
            v-for="(part, idx) in preview.parts"
            :key="part.partProductId"
            class="bom-row"
            :class="{ 'is-shortage': !part.sufficient }"
          >
            <div class="bom-idx">{{ idx + 1 }}</div>
            <div class="bom-part-info">
              <div class="font-medium">{{ part.name }}</div>
              <div class="text-xs text-[var(--erp-text-3)]">
                <span class="mono-text">{{ part.sku }}</span>
                <span> · 可用 {{ formatQty(part.availableStock) }} {{ part.unit }}</span>
              </div>
            </div>
            <div class="bom-calc">
              <div class="text-xs text-[var(--erp-text-3)]">
                {{ formatQty(part.bomUnitQty) }} × {{ formatQty(preview.quantity) }}
              </div>
              <div class="font-semibold num-text">
                需 {{ formatQty(part.requiredQty) }} {{ part.unit }}
              </div>
            </div>
            <div class="bom-status">
              <el-tag v-if="part.sufficient" type="success" size="small" effect="plain" round>充足</el-tag>
              <el-tag v-else type="danger" size="small" effect="dark" round>
                缺 {{ formatQty(part.shortageQty) }} {{ part.unit }}
              </el-tag>
            </div>
          </div>
        </div>

        <div class="bom-foot">
          所需数量按 BOM 用量向上取整至 3 位小数，可用库存 = 总库存 − 锁定库存。
        </div>
      </div>

      <template #footer="{ close }">
        <div class="dialog-footer-wrap" :class="{ 'is-mobile': isMobile }">
          <span v-if="!isMobile" class="text-xs text-[var(--erp-text-3)]">扣料、入库、流水、单据在同一事务提交</span>
          <div class="dialog-footer-btns">
            <button type="button" class="erp-btn" @click="close">取消</button>
            <button
              type="button"
              class="erp-btn erp-btn--primary"
              :disabled="submitting || !canSubmit"
              @click="submitAssembly"
            >
              {{ submitting ? '执行中…' : '执行组装' }}
            </button>
          </div>
        </div>
      </template>
    </ResponsiveDialog>

    <!-- 生产组装单标准打印预览弹窗 -->
    <ResponsiveDialog v-model="printOpen" title="生产组装单打印预览" width="820px">
      <div v-loading="printLoading" class="print-preview-wrap">
        <div v-if="printOrder" ref="printSheetRef" class="print-sheet">
          <div class="print-header">
            <div class="print-company">{{ siteStore.settings.companyName || siteStore.settings.siteName }}</div>
            <h2 class="print-doc-title">生 产 组 装 单</h2>
          </div>

          <div class="print-meta">
            <div class="print-meta-item">
              <span class="print-meta-label">组装单号：</span>
              <span class="print-meta-val mono-text">{{ printOrder.orderNo }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">单据状态：</span>
              <span class="print-meta-val">{{ printOrder.status === 'COMPLETED' ? '已完成' : printOrder.status }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">生产仓库：</span>
              <span class="print-meta-val">{{ printOrder.warehouseName }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">组装时间：</span>
              <span class="print-meta-val">{{ printOrder.createdAt }}</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">成品名称：</span>
              <span class="print-meta-val">{{ printOrder.productName }}（{{ printOrder.sku }}）</span>
            </div>
            <div class="print-meta-item">
              <span class="print-meta-label">组装数量：</span>
              <span class="print-meta-val">{{ formatQty(printOrder.quantity) }} {{ printOrder.unit || '件' }}</span>
            </div>
          </div>

          <table class="print-table">
            <thead>
              <tr>
                <th class="center" style="width: 48px">序号</th>
                <th style="width: 150px">零件 SKU</th>
                <th>零件名称</th>
                <th class="center" style="width: 64px">单位</th>
                <th class="num" style="width: 110px">单件 BOM 用量</th>
                <th class="num" style="width: 120px">本次消耗数量</th>
              </tr>
            </thead>
            <tbody>
              <tr v-if="!printParts.length">
                <td colspan="6" class="center">暂无 BOM 零件消耗明细</td>
              </tr>
              <tr v-for="(part, idx) in printParts" :key="part.sku + idx">
                <td class="center">{{ idx + 1 }}</td>
                <td class="mono-text">{{ part.sku }}</td>
                <td>{{ part.name }}</td>
                <td class="center">{{ part.unit }}</td>
                <td class="num">{{ part.bomUnitQty != null ? formatQty(part.bomUnitQty) : '—' }}</td>
                <td class="num">{{ formatQty(part.consumedQty) }}</td>
              </tr>
            </tbody>
          </table>

          <div v-if="printOrder.remark" class="print-remark">
            <strong>备注：</strong>{{ printOrder.remark }}
          </div>

          <div class="print-signs">
            <div class="print-sign-item">生产班组：</div>
            <div class="print-sign-item">领料签字：</div>
            <div class="print-sign-item">仓管/质检：</div>
            <div class="print-sign-item">日期：</div>
          </div>
          <div class="print-footer-note">
            <span>{{ siteStore.settings.siteName }}</span>
            <span>打印时间：{{ new Date().toLocaleString('zh-CN') }}</span>
          </div>
        </div>
      </div>
      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
        <button
          type="button"
          class="erp-btn erp-btn--primary"
          :disabled="printLoading || !printOrder"
          @click="handlePrint"
        >
          <Printer :size="15" />打印 / 另存 PDF
        </button>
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

.kpi-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.kpi-card { padding: 16px 18px; display: flex; flex-direction: column; gap: 6px; }
.kpi-top { display: flex; align-items: center; justify-content: space-between; }
.kpi-label { font-size: 13px; color: var(--erp-text-2); font-weight: 500; }
.kpi-icon { width: 34px; height: 34px; border-radius: 10px; display: inline-flex; align-items: center; justify-content: center; }
.tone-indigo .kpi-icon { background: rgba(99, 102, 241, .12); color: #6366f1; }
.tone-emerald .kpi-icon { background: rgba(16, 185, 129, .12); color: #10b981; }
.tone-violet .kpi-icon { background: rgba(124, 58, 237, .12); color: #7c3aed; }
.kpi-value { font-size: 26px; font-weight: 700; font-variant-numeric: tabular-nums; line-height: 1.2; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.filter-item { min-width: 150px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }
.filter-item-date { min-width: 240px; }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }
.num-text { font-variant-numeric: tabular-nums; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 10px; border-bottom: 1px solid var(--erp-border); }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 10px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-card-remark { padding-top: 8px; border-top: 1px dashed var(--erp-border); font-size: 12px; color: var(--erp-text-2); }

.info-banner {
  padding: 10px 14px; border-radius: 10px; font-size: 13px; line-height: 1.5;
  background: var(--erp-primary-soft); color: var(--erp-text); border: 1px solid rgba(99, 102, 241, .2);
}
.form-grid-3 { display: grid; grid-template-columns: 1fr 1.5fr 1fr; gap: 12px; }

.bom-preview {
  margin-top: 6px; padding: 14px; border-radius: 12px;
  background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  display: flex; flex-direction: column; gap: 12px;
}
.bom-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.bom-title { font-size: 14px; font-weight: 600; }
.bom-head-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.bom-empty {
  padding: 20px 12px; text-align: center; font-size: 13px; color: var(--erp-text-3);
  border-radius: 10px; background: var(--erp-surface); border: 1px dashed var(--erp-border);
  display: flex; align-items: center; justify-content: center; gap: 8px;
}
.bom-empty.is-warn { color: #d97706; border-color: rgba(245, 158, 11, .4); background: rgba(245, 158, 11, .06); }
.bom-list { display: flex; flex-direction: column; gap: 8px; }
.bom-row {
  display: grid; grid-template-columns: 28px minmax(0, 1fr) auto auto; gap: 10px; align-items: center;
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.bom-row.is-shortage { border-color: rgba(239, 68, 68, .45); background: rgba(239, 68, 68, .05); }
.bom-idx {
  width: 24px; height: 24px; border-radius: 999px; background: var(--erp-surface-2);
  display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; color: var(--erp-text-2);
}
.bom-calc { text-align: right; }
.bom-foot { font-size: 12px; color: var(--erp-text-3); }

.dialog-footer-wrap { width: 100%; display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.dialog-footer-wrap.is-mobile { justify-content: stretch; }
.dialog-footer-btns { display: flex; gap: 10px; }
.dialog-footer-wrap.is-mobile .dialog-footer-btns { width: 100%; }
.dialog-footer-wrap.is-mobile .dialog-footer-btns .erp-btn { flex: 1; }

.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 4px 6px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover { background: var(--erp-primary-soft); }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 10px; margin-top: 10px; border-top: 1px solid var(--erp-border); }

.print-preview-wrap { min-height: 220px; overflow-x: auto; }
.print-sheet {
  background: #fff; color: #0f172a; padding: 24px; border: 1px solid var(--erp-border); border-radius: 10px;
  min-width: 600px;
}
.print-header { text-align: center; padding-bottom: 12px; margin-bottom: 14px; border-bottom: 2px solid #0f172a; }
.print-company { font-size: 13px; color: #475569; margin-bottom: 4px; }
.print-doc-title { margin: 0; font-size: 20px; font-weight: 700; letter-spacing: 2px; }
.print-meta { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 20px; margin-bottom: 14px; font-size: 13px; }
.print-meta-item { display: flex; gap: 6px; }
.print-meta-label { color: #475569; white-space: nowrap; }
.print-meta-val { font-weight: 600; color: #0f172a; word-break: break-all; }
.print-table { width: 100%; border-collapse: collapse; margin-bottom: 14px; font-size: 12.5px; }
.print-table th, .print-table td { border: 1px solid #cbd5e1; padding: 7px 9px; text-align: left; }
.print-table th { background: #f1f5f9; font-weight: 600; color: #1e293b; }
.print-table th.num, .print-table td.num { text-align: right; font-variant-numeric: tabular-nums; }
.print-table th.center, .print-table td.center { text-align: center; }
.print-remark { margin-bottom: 16px; padding: 8px 10px; border: 1px dashed #cbd5e1; border-radius: 6px; font-size: 12.5px; color: #334155; }
.print-signs { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 16px; margin-top: 24px; font-size: 12.5px; }
.print-sign-item { border-bottom: 1px solid #94a3b8; padding-bottom: 20px; color: #334155; }
.print-footer-note { margin-top: 12px; font-size: 11px; color: #64748b; display: flex; justify-content: space-between; }

@media print {
  .print-sheet { border: 0; padding: 0; min-width: 0; }
}

@media (max-width: 767px) {
  .kpi-grid, .form-grid-3 { grid-template-columns: 1fr; }
  .bom-row { grid-template-columns: 24px 1fr; }
  .bom-calc { text-align: left; grid-column: 2; }
  .bom-status { grid-column: 2; }
}
</style>

