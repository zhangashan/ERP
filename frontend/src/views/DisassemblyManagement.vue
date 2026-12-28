<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  AlertTriangle,
  CheckCircle2,
  Eye,
  Plus,
  RefreshCw,
  Scissors,
  ShieldCheck
} from 'lucide-vue-next'
import {
  createDisassembly,
  fetchDisassemblyOrders,
  previewDisassembly,
  type DisassemblyOrder,
  type DisassemblyPreviewResult
} from '@/api/disassembly'
import { fetchWarehouseOptions } from '@/api/lookup'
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
import type { Product, WarehouseOption } from '@/types/api'
import { formatQty, toNumber } from '@/utils/format'

const { isMobile } = useBreakpoint()

const warehouses = ref<WarehouseOption[]>([])
const list = ref<DisassemblyOrder[]>([])
const total = ref(0)
const loading = ref(false)

const filters = reactive<{
  orderNo: string
  warehouseId: number | ''
  finishedProductId: number | null
  finishedProductLabel: string
  startDate: string
  endDate: string
  page: number
  pageSize: number
}>({
  orderNo: '',
  warehouseId: '',
  finishedProductId: null,
  finishedProductLabel: '',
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
  const pageCompleted = list.value.filter((i) => i.status === 'COMPLETED').length
  return [
    {
      key: 'total',
      label: '拆卸单总数',
      value: String(total.value),
      hint: '当前筛选条件下生产拆卸单数量',
      icon: Scissors,
      tone: 'indigo'
    },
    {
      key: 'completed',
      label: '本页已完成',
      value: String(pageCompleted),
      hint: '成品扣减与 BOM 零件回库已生效',
      icon: CheckCircle2,
      tone: 'emerald'
    },
    {
      key: 'acid',
      label: '事务保障',
      value: '原子执行',
      hint: '扣减成品、退回零件、写 DISASSEMBLE 流水同事务提交',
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
  if (filters.finishedProductId != null) {
    chips.push({ key: 'finishedProductId', label: `成品：${filters.finishedProductLabel || `#${filters.finishedProductId}`}` })
  }
  if (filters.startDate || filters.endDate) {
    chips.push({ key: 'date', label: `日期：${filters.startDate || '...'} ~ ${filters.endDate || '...'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'warehouseId') filters.warehouseId = ''
  else if (key === 'finishedProductId') {
    filters.finishedProductId = null
    filters.finishedProductLabel = ''
  } else if (key === 'date') {
    filters.startDate = ''
    filters.endDate = ''
  }
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.orderNo = ''
  filters.warehouseId = ''
  filters.finishedProductId = null
  filters.finishedProductLabel = ''
  filters.startDate = ''
  filters.endDate = ''
  filters.page = 1
  loadList()
}

function searchList() {
  filters.page = 1
  loadList()
}

function onFilterProductSelect(p: Product) {
  filters.finishedProductLabel = p.name
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchDisassemblyOrders({
      orderNo: filters.orderNo,
      warehouseId: filters.warehouseId,
      finishedProductId: filters.finishedProductId ?? '',
      startDate: filters.startDate,
      endDate: filters.endDate,
      page: filters.page,
      pageSize: filters.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

async function loadWarehouses() {
  try {
    warehouses.value = await fetchWarehouseOptions()
  } catch {
    warehouses.value = []
  }
}

// --- 新建拆卸单 & BOM 反向预览 ---
const createOpen = ref(false)
const submitting = ref(false)
const previewLoading = ref(false)
const previewData = ref<DisassemblyPreviewResult | null>(null)
const previewError = ref('')
let previewTimer: ReturnType<typeof setTimeout> | null = null
let previewSeq = 0

const form = reactive<{
  warehouseId: number | null
  finishedProductId: number | null
  finishedProductName: string
  finishedUnit: string
  qty: number
  remark: string
}>({
  warehouseId: null,
  finishedProductId: null,
  finishedProductName: '',
  finishedUnit: '',
  qty: 1,
  remark: ''
})

function openCreate() {
  form.warehouseId = warehouses.value[0]?.id ?? null
  form.finishedProductId = null
  form.finishedProductName = ''
  form.finishedUnit = ''
  form.qty = 1
  form.remark = ''
  previewData.value = null
  previewError.value = ''
  createOpen.value = true
}

function onSelectFinishedProduct(p: Product) {
  form.finishedProductName = p.name
  form.finishedUnit = p.unit
}

const isStockSufficient = computed(() => {
  if (!previewData.value) return false
  if (typeof previewData.value.sufficient === 'boolean') return previewData.value.sufficient
  if (typeof previewData.value.canDisassemble === 'boolean') return previewData.value.canDisassemble
  return toNumber(previewData.value.availableStock) >= Number(form.qty || 0)
})

const hasBomParts = computed(() => (previewData.value?.parts?.length ?? 0) > 0)

const canSubmit = computed(
  () =>
    !!form.warehouseId &&
    !!form.finishedProductId &&
    Number(form.qty) > 0 &&
    !previewLoading.value &&
    !!previewData.value &&
    hasBomParts.value &&
    isStockSufficient.value
)

function schedulePreview() {
  if (previewTimer) clearTimeout(previewTimer)
  previewError.value = ''
  if (!createOpen.value || !form.warehouseId || !form.finishedProductId || !form.qty || form.qty <= 0) {
    previewData.value = null
    return
  }
  previewTimer = setTimeout(async () => {
    const seq = ++previewSeq
    previewLoading.value = true
    try {
      const res = await previewDisassembly({
        warehouseId: form.warehouseId!,
        finishedProductId: form.finishedProductId!,
        qty: Number(form.qty)
      })
      if (seq === previewSeq) {
        previewData.value = res
      }
    } catch (err) {
      if (seq === previewSeq) {
        previewData.value = null
        previewError.value = err instanceof Error ? err.message : 'BOM 预览失败'
      }
    } finally {
      if (seq === previewSeq) previewLoading.value = false
    }
  }, 220)
}

watch(
  () => [createOpen.value, form.warehouseId, form.finishedProductId, form.qty],
  () => schedulePreview()
)

onBeforeUnmount(() => {
  if (previewTimer) clearTimeout(previewTimer)
})

async function handleSubmit() {
  if (!canSubmit.value) {
    ElMessage.warning('请确保成品库存充足且已配置 BOM 配方')
    return
  }
  submitting.value = true
  try {
    await createDisassembly({
      warehouseId: form.warehouseId!,
      finishedProductId: form.finishedProductId!,
      qty: Number(form.qty),
      remark: form.remark.trim() || undefined
    })
    ElMessage.success('生产拆卸已完成，零件已回库')
    createOpen.value = false
    filters.page = 1
    await loadList()
  } finally {
    submitting.value = false
  }
}

// --- 详情弹窗 ---
const detailOpen = ref(false)
const detailRow = ref<DisassemblyOrder | null>(null)

function openDetail(row: DisassemblyOrder) {
  detailRow.value = row
  detailOpen.value = true
}

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '执行拆卸',
    icon: Plus,
    type: 'primary',
    permission: 'disassemble:create',
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    loading: loading.value,
    onClick: loadList
  }
])

onMounted(async () => {
  await loadWarehouses()
  await loadList()
})
</script>

<template>
  <div class="disassembly-page">
    <div class="kpi-grid">
      <div v-for="card in kpiCards" :key="card.key" class="erp-card kpi-card">
        <div class="kpi-icon" :class="`kpi-icon--${card.tone}`">
          <component :is="card.icon" :size="20" />
        </div>
        <div class="kpi-body">
          <div class="kpi-label">{{ card.label }}</div>
          <div class="kpi-value">{{ card.value }}</div>
          <div class="kpi-hint">{{ card.hint }}</div>
        </div>
      </div>
    </div>

    <div class="erp-card panel">
      <MobileFilterBar
        v-model="filters.orderNo"
        placeholder="搜索拆卸单号（如 DSM...）"
        title="筛选生产拆卸单"
        :chips="filterChips"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <el-select
            v-model="filters.warehouseId"
            placeholder="仓库"
            clearable
            :style="{ width: mobile ? '100%' : '160px' }"
          >
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
          <div :style="{ width: mobile ? '100%' : '220px' }">
            <ProductSelect
              v-model="filters.finishedProductId"
              type="FINISHED"
              placeholder="筛选成品"
              :fallback-label="filters.finishedProductLabel"
              @select="onFilterProductSelect"
            />
          </div>
          <el-date-picker
            v-model="dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            :style="{ width: mobile ? '100%' : '240px' }"
          />
        </template>
        <template #extra>
          <button
            v-permission="'disassemble:create'"
            type="button"
            class="erp-btn erp-btn--primary"
            @click="openCreate"
          >
            <Plus :size="16" />
            <span>执行生产拆卸</span>
          </button>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无生产拆卸记录"
        @change="loadList"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe>
            <el-table-column prop="orderNo" label="拆卸单号" min-width="175" fixed="left">
              <template #default="{ row }">
                <span class="mono-no">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="warehouseName" label="仓库" width="130" />
            <el-table-column label="拆卸成品" min-width="200">
              <template #default="{ row }">
                <div class="prod-cell">
                  <strong>{{ row.finishedProductName || row.productName || '-' }}</strong>
                  <span v-if="row.finishedSku || row.sku" class="text-muted">
                    {{ row.finishedSku || row.sku }}
                  </span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="拆卸数量" width="120" align="right">
              <template #default="{ row }">
                <strong>{{ formatQty(row.qty) }}</strong>
                <span v-if="row.unit" class="text-muted"> {{ row.unit }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default>
                <el-tag type="success" size="small">已完成</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="operatorName" label="操作人" width="105">
              <template #default="{ row }">{{ row.operatorName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="拆卸时间" width="170" />
            <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.remark || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right" align="center">
              <template #default="{ row }">
                <button type="button" class="erp-btn erp-btn--ghost erp-btn--sm" @click="openDetail(row)">
                  <Eye :size="14" />
                  <span>详情</span>
                </button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <span class="mono-no">{{ row.orderNo }}</span>
            <el-tag type="success" size="small">已完成</el-tag>
          </div>
          <div class="m-prod">
            <strong>{{ row.finishedProductName || row.productName || '-' }}</strong>
            <span class="text-muted">{{ row.finishedSku || row.sku || '' }}</span>
          </div>
          <div class="m-meta-grid">
            <div><span class="m-label">仓库：</span>{{ row.warehouseName }}</div>
            <div><span class="m-label">数量：</span>{{ formatQty(row.qty) }} {{ row.unit || '' }}</div>
            <div><span class="m-label">操作人：</span>{{ row.operatorName || '-' }}</div>
            <div><span class="m-label">时间：</span>{{ row.createdAt }}</div>
          </div>
          <div v-if="row.remark" class="m-remark">备注：{{ row.remark }}</div>
          <div class="m-card-actions">
            <button type="button" class="erp-btn erp-btn--ghost erp-tap" @click="openDetail(row)">
              <Eye :size="15" />
              <span>查看详情</span>
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </div>

    <MobileBottomActionBar :actions="bottomActions" :show-on-desktop="false" />

    <!-- 执行生产拆卸弹窗 -->
    <ResponsiveDialog
      v-model="createOpen"
      title="执行生产拆卸（BOM 反向回库）"
      width="740px"
      confirm-text="确认执行拆卸"
      :loading="submitting"
      :confirm-disabled="!canSubmit"
      @confirm="handleSubmit"
    >
      <el-form label-position="top">
        <div class="form-grid-3">
          <el-form-item label="操作仓库" required>
            <el-select v-model="form.warehouseId" placeholder="选择仓库" class="w-full">
              <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="拆卸成品" required>
            <ProductSelect
              v-model="form.finishedProductId"
              type="FINISHED"
              placeholder="搜索成品名称或 SKU"
              @select="onSelectFinishedProduct"
            />
          </el-form-item>
          <el-form-item label="拆卸数量" required>
            <el-input-number
              v-model="form.qty"
              :min="0.001"
              :precision="3"
              :step="1"
              controls-position="right"
              class="w-full"
            />
          </el-form-item>
        </div>

        <div class="bom-panel" v-loading="previewLoading">
          <div class="bom-head">
            <span class="bom-title">BOM 反向展开预览（预计退回零件）</span>
            <div v-if="previewData" class="bom-head-right">
              <el-tag :type="isStockSufficient ? 'success' : 'danger'" size="small">
                成品可用库存：{{ formatQty(previewData.availableStock) }} {{ form.finishedUnit }}
                {{ isStockSufficient ? '（充足）' : '（不足）' }}
              </el-tag>
            </div>
          </div>

          <div v-if="previewError" class="bom-empty is-warn">
            <AlertTriangle :size="16" />
            <span>{{ previewError }}</span>
          </div>
          <div v-else-if="!form.warehouseId || !form.finishedProductId" class="bom-empty">
            请先选择仓库与待拆卸成品，系统将自动展开 BOM 预计回库零件清单。
          </div>
          <div v-else-if="previewData && !hasBomParts" class="bom-empty is-warn">
            <AlertTriangle :size="16" />
            <span>该成品尚未配置 BOM 配方，无法执行生产拆卸。</span>
          </div>
          <div v-else-if="previewData" class="bom-list">
            <div v-if="!isStockSufficient" class="warn-banner">
              <AlertTriangle :size="16" />
              <span>
                当前仓库成品可用库存（{{ formatQty(previewData.availableStock) }}）小于拆卸数量（{{ formatQty(form.qty) }}），无法执行拆卸。
              </span>
            </div>
            <div v-for="(part, idx) in previewData.parts" :key="part.partProductId" class="bom-row">
              <div class="bom-idx">{{ idx + 1 }}</div>
              <div class="bom-prod">
                <div class="bom-name">{{ part.name || part.productName }}</div>
                <div class="bom-sku">{{ part.sku }}</div>
              </div>
              <div class="bom-calc">
                <span class="text-muted">单件用量 {{ formatQty(part.bomQty) }} {{ part.unit }}</span>
              </div>
              <div class="bom-return">
                <strong>+{{ formatQty(part.returnQty) }} {{ part.unit }}</strong>
              </div>
            </div>
          </div>
        </div>

        <el-form-item label="备注">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="例如：拆解返工、回收核心零件（选填）"
          />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 拆卸单详情弹窗 -->
    <ResponsiveDialog v-model="detailOpen" title="生产拆卸单详情" width="680px" :show-footer="false">
      <div v-if="detailRow" class="detail-wrap">
        <div class="detail-meta">
          <div class="meta-item">
            <span class="meta-label">拆卸单号</span>
            <span class="meta-val mono-no">{{ detailRow.orderNo }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">单据状态</span>
            <el-tag type="success" size="small">已完成</el-tag>
          </div>
          <div class="meta-item">
            <span class="meta-label">仓库</span>
            <span class="meta-val">{{ detailRow.warehouseName }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">拆卸成品</span>
            <span class="meta-val">
              {{ detailRow.finishedProductName || detailRow.productName }}
              <span v-if="detailRow.finishedSku || detailRow.sku" class="text-muted">
                （{{ detailRow.finishedSku || detailRow.sku }}）
              </span>
            </span>
          </div>
          <div class="meta-item">
            <span class="meta-label">拆卸数量</span>
            <span class="meta-val">{{ formatQty(detailRow.qty) }} {{ detailRow.unit || '' }}</span>
          </div>
          <div class="meta-item">
            <span class="meta-label">操作人 / 时间</span>
            <span class="meta-val">{{ detailRow.operatorName || '-' }} · {{ detailRow.createdAt }}</span>
          </div>
          <div class="meta-item meta-item--full">
            <span class="meta-label">备注</span>
            <span class="meta-val">{{ detailRow.remark || '-' }}</span>
          </div>
        </div>

        <template v-if="detailRow.items?.length">
          <div class="detail-section-title">回库零件明细</div>
          <el-table v-if="!isMobile" :data="detailRow.items" border size="small">
            <el-table-column prop="sku" label="SKU" width="130" />
            <el-table-column label="零件名称" min-width="160">
              <template #default="{ row }">{{ row.partName || row.productName || row.name }}</template>
            </el-table-column>
            <el-table-column prop="unit" label="单位" width="70" align="center" />
            <el-table-column label="回库数量" width="120" align="right">
              <template #default="{ row }">
                <strong class="text-ok">+{{ formatQty(row.qty) }}</strong>
              </template>
            </el-table-column>
          </el-table>
          <div v-else class="detail-mobile-items">
            <div v-for="item in detailRow.items" :key="item.partProductId" class="detail-m-item">
              <div class="detail-m-head">
                <strong>{{ item.partName || item.productName || item.name }}</strong>
                <span class="text-muted">{{ item.sku }}</span>
              </div>
              <div class="detail-m-nums">
                <span class="text-muted">退回入库</span>
                <strong class="text-ok">+{{ formatQty(item.qty) }} {{ item.unit }}</strong>
              </div>
            </div>
          </div>
        </template>
      </div>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.disassembly-page { display: flex; flex-direction: column; gap: 16px; }
.kpi-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.kpi-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; }
.kpi-icon {
  width: 44px; height: 44px; border-radius: 12px; flex-shrink: 0;
  display: flex; align-items: center; justify-content: center;
}
.kpi-icon--indigo { background: rgba(99, 102, 241, .12); color: #6366f1; }
.kpi-icon--emerald { background: rgba(16, 185, 129, .12); color: #10b981; }
.kpi-icon--violet { background: rgba(124, 58, 237, .12); color: #7c3aed; }
.kpi-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.kpi-label { font-size: 12px; color: var(--erp-text-2); }
.kpi-value { font-size: 22px; font-weight: 700; color: var(--erp-text); line-height: 1.2; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 16px; }
.mono-no { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-weight: 600; color: var(--erp-text); }
.prod-cell { display: flex; flex-direction: column; gap: 2px; }
.text-muted { color: var(--erp-text-3); font-size: 12px; }
.text-ok { color: #10b981; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.m-prod { display: flex; align-items: center; justify-content: space-between; gap: 8px; margin-top: 8px; }
.m-meta-grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px 10px;
  margin-top: 8px; font-size: 13px; color: var(--erp-text);
}
.m-label { color: var(--erp-text-3); }
.m-remark { margin-top: 8px; font-size: 12px; color: var(--erp-text-2); }
.m-card-actions {
  display: flex; gap: 8px; margin-top: 12px; padding-top: 12px;
  border-top: 1px solid var(--erp-border);
}
.m-card-actions .erp-btn { flex: 1; }

.form-grid-3 { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.bom-panel {
  display: flex; flex-direction: column; gap: 10px; padding: 12px; margin-bottom: 14px;
  border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.bom-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.bom-title { font-size: 14px; font-weight: 600; color: var(--erp-text); }
.bom-head-right { display: flex; align-items: center; gap: 8px; }
.bom-empty {
  padding: 20px 12px; text-align: center; font-size: 13px; color: var(--erp-text-3);
  border-radius: 10px; background: var(--erp-surface); border: 1px dashed var(--erp-border);
  display: flex; align-items: center; justify-content: center; gap: 8px;
}
.bom-empty.is-warn { color: #d97706; border-color: rgba(245, 158, 11, .4); background: rgba(245, 158, 11, .06); }
.warn-banner {
  display: flex; align-items: center; gap: 8px; padding: 10px 12px;
  border-radius: 10px; background: rgba(239, 68, 68, .08); color: #dc2626; font-size: 13px;
}
.bom-list { display: flex; flex-direction: column; gap: 8px; }
.bom-row {
  display: grid; grid-template-columns: 28px minmax(0, 1fr) auto auto; gap: 10px; align-items: center;
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface); border: 1px solid var(--erp-border);
}
.bom-idx {
  width: 24px; height: 24px; border-radius: 999px; background: var(--erp-surface-2);
  display: flex; align-items: center; justify-content: center; font-size: 12px; font-weight: 600; color: var(--erp-text-2);
}
.bom-name { font-size: 13px; font-weight: 600; color: var(--erp-text); }
.bom-sku { font-size: 12px; color: var(--erp-text-3); }
.bom-return { color: #10b981; font-size: 13px; }

.detail-wrap { display: flex; flex-direction: column; gap: 16px; }
.detail-meta { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px 16px; }
.meta-item { display: flex; flex-direction: column; gap: 2px; }
.meta-item--full { grid-column: 1 / -1; }
.meta-label { font-size: 12px; color: var(--erp-text-3); }
.meta-val { font-size: 13px; color: var(--erp-text); font-weight: 500; }
.detail-section-title { font-size: 14px; font-weight: 600; color: var(--erp-text); }
.detail-mobile-items { display: flex; flex-direction: column; gap: 8px; }
.detail-m-item {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 4px; font-size: 13px;
}
.detail-m-head, .detail-m-nums { display: flex; align-items: center; justify-content: space-between; gap: 8px; }

@media (max-width: 767px) {
  .kpi-grid, .form-grid-3, .detail-meta { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
  .bom-row { grid-template-columns: 24px 1fr; }
  .bom-calc, .bom-return { grid-column: 2; }
}
</style>
