<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Boxes,
  Download,
  FileSpreadsheet,
  FolderTree,
  Image as ImageIcon,
  Layers,
  Package,
  Pencil,
  Plus,
  RefreshCw,
  Trash2,
  Upload,
  Wrench,
  X
} from 'lucide-vue-next'
import {
  createProduct,
  createProductCategory,
  deleteProduct,
  deleteProductCategory,
  downloadProductImportTemplate,
  exportProductsExcel,
  getProductBom,
  getProductCategoryTree,
  importProductsExcel,
  listProducts,
  saveProductBom,
  updateProduct,
  updateProductCategory,
  uploadProductImage,
  type ProductCategoryNode,
  type ProductImportResult,
  type ProductItem
} from '@/api/product'
import AuthImage from '@/components/common/AuthImage.vue'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import type { ProductType } from '@/types/api'
import { formatMoney, formatQty, toNumber } from '@/utils/format'

const UNIT_OPTIONS = ['件', '个', '套', '盒', '台', '米', '千克', '克', '卷', '根', '包', '箱']
const ALLOWED_IMAGE_TYPES = ['image/png', 'image/jpeg', 'image/gif', 'image/webp']
const MAX_IMAGE_SIZE = 2 * 1024 * 1024

const PERM_PRODUCT_CATEGORY = 'product:category'
const PERM_PRODUCT_IMPORT = 'product:import'
const PERM_PRODUCT_EXPORT = 'product:export'

const loading = ref(false)
const exporting = ref(false)
const list = ref<ProductItem[]>([])
const total = ref(0)
const summary = ref({ totalCount: 0, pagePartCount: 0, pageFinishedCount: 0 })

/* ---------------- 商品分类树 ---------------- */
interface FlatCategoryOption {
  id: number
  parentId: number | null
  name: string
  label: string
  depth: number
  sortOrder: number
  productCount: number
}

const categoryTree = ref<ProductCategoryNode[]>([])
const categoryLoading = ref(false)

function flattenCategories(nodes: ProductCategoryNode[], depth = 0): FlatCategoryOption[] {
  const out: FlatCategoryOption[] = []
  for (const node of nodes) {
    const prefix = depth > 0 ? `${'　'.repeat(depth - 1)}├─ ` : ''
    out.push({
      id: node.id,
      parentId: node.parentId ?? null,
      name: node.name,
      label: `${prefix}${node.name}`,
      depth,
      sortOrder: node.sortOrder ?? 0,
      productCount: node.productCount ?? 0
    })
    if (node.children?.length) {
      out.push(...flattenCategories(node.children, depth + 1))
    }
  }
  return out
}

const flatCategories = computed(() => flattenCategories(categoryTree.value))

async function loadCategories() {
  categoryLoading.value = true
  try {
    categoryTree.value = (await getProductCategoryTree()) ?? []
  } catch {
    categoryTree.value = []
  } finally {
    categoryLoading.value = false
  }
}

/* ---------------- 列表查询 ---------------- */
const query = reactive<{
  keyword: string
  type: ProductType | ''
  categoryId: number | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  type: '',
  categoryId: '',
  page: 1,
  pageSize: 10
})

const chips = computed<FilterChip[]>(() => {
  const out: FilterChip[] = []
  if (query.type) {
    out.push({ key: 'type', label: `类型：${query.type === 'PART' ? '零件' : '成品'}` })
  }
  if (query.categoryId !== '') {
    const cat = flatCategories.value.find((c) => c.id === query.categoryId)
    out.push({ key: 'categoryId', label: `分类：${cat?.name ?? query.categoryId}` })
  }
  return out
})

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增商品',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.PRODUCT_ADD,
    onClick: openCreate
  },
  {
    key: 'category',
    label: '分类管理',
    icon: FolderTree,
    permission: PERM_PRODUCT_CATEGORY,
    onClick: openCategoryDialog
  },
  {
    key: 'import',
    label: '批量导入',
    icon: FileSpreadsheet,
    permission: PERM_PRODUCT_IMPORT,
    onClick: openImportDialog
  },
  {
    key: 'export',
    label: '导出 Excel',
    icon: Download,
    loading: exporting.value,
    permission: PERM_PRODUCT_EXPORT,
    onClick: handleExport
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    loading: loading.value,
    onClick: load
  }
])

async function load() {
  loading.value = true
  try {
    const res = await listProducts({
      keyword: query.keyword,
      type: query.type,
      categoryId: query.categoryId,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
    if (res.summary) {
      summary.value = res.summary
    } else {
      const parts = list.value.filter((i) => i.type === 'PART').length
      const finished = list.value.filter((i) => i.type === 'FINISHED').length
      summary.value = { totalCount: total.value, pagePartCount: parts, pageFinishedCount: finished }
    }
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  load()
}

function reset() {
  query.keyword = ''
  query.type = ''
  query.categoryId = ''
  query.page = 1
  load()
}

function removeChip(key: string) {
  if (key === 'type') query.type = ''
  else if (key === 'categoryId') query.categoryId = ''
  reload()
}

async function handleExport() {
  exporting.value = true
  try {
    await exportProductsExcel({
      keyword: query.keyword,
      type: query.type,
      categoryId: query.categoryId
    })
    ElMessage.success('商品 Excel 已开始下载')
  } catch {
    // request.ts 已提示
  } finally {
    exporting.value = false
  }
}

// --- Add / Edit Product Dialog ---
const editOpen = ref(false)
const editMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const editingReferenced = ref(false)
const saving = ref(false)
const uploading = ref(false)
const formRef = ref<FormInstance>()
const fileInputRef = ref<HTMLInputElement>()
const previewOpen = ref(false)
const previewUrl = ref('')

const form = reactive<{
  sku: string
  name: string
  type: ProductType
  unit: string
  categoryId: number | null
  lowStockThreshold: number | undefined
  imageUrl: string
  defaultSupplier: string
  defaultPurchasePrice: number | undefined
}>({
  sku: '',
  name: '',
  type: 'PART',
  unit: '件',
  categoryId: null,
  lowStockThreshold: undefined,
  imageUrl: '',
  defaultSupplier: '',
  defaultPurchasePrice: undefined
})

const rules: FormRules = {
  sku: [
    { required: true, message: '请输入 SKU', trigger: 'blur' },
    { max: 64, message: 'SKU 长度不能超过 64 个字符', trigger: 'blur' }
  ],
  name: [
    { required: true, message: '请输入商品名称', trigger: 'blur' },
    { max: 128, message: '商品名称不能超过 128 个字符', trigger: 'blur' }
  ],
  type: [{ required: true, message: '请选择商品类型', trigger: 'change' }],
  unit: [{ required: true, message: '请选择或输入计量单位', trigger: 'change' }],
  defaultSupplier: [{ max: 100, message: '常用供应商不能超过 100 个字符', trigger: 'blur' }]
}

function openCreate() {
  editMode.value = 'create'
  editingId.value = null
  editingReferenced.value = false
  form.sku = ''
  form.name = ''
  form.type = 'PART'
  form.unit = '件'
  form.categoryId = null
  form.lowStockThreshold = undefined
  form.imageUrl = ''
  form.defaultSupplier = ''
  form.defaultPurchasePrice = undefined
  editOpen.value = true
}

function openEdit(row: ProductItem) {
  editMode.value = 'edit'
  editingId.value = row.id
  editingReferenced.value = Boolean(row.isReferenced)
  form.sku = row.sku
  form.name = row.name
  form.type = row.type
  form.unit = row.unit || '件'
  form.categoryId = row.categoryId ?? null
  form.lowStockThreshold =
    row.lowStockThreshold !== null && row.lowStockThreshold !== undefined && row.lowStockThreshold !== ''
      ? toNumber(row.lowStockThreshold)
      : undefined
  form.imageUrl = row.imageUrl ?? ''
  form.defaultSupplier = row.defaultSupplier ?? ''
  form.defaultPurchasePrice =
    row.defaultPurchasePrice !== null && row.defaultPurchasePrice !== undefined && row.defaultPurchasePrice !== ''
      ? toNumber(row.defaultPurchasePrice)
      : undefined
  editOpen.value = true
}

function triggerFilePick() {
  fileInputRef.value?.click()
}

async function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!ALLOWED_IMAGE_TYPES.includes(file.type)) {
    ElMessage.warning('仅支持 PNG / JPG / GIF / WEBP 格式图片')
    return
  }
  if (file.size > MAX_IMAGE_SIZE) {
    ElMessage.warning('产品图片大小不能超过 2MB')
    return
  }
  uploading.value = true
  try {
    const res = await uploadProductImage(file)
    form.imageUrl = res.url
    ElMessage.success('产品图上传成功')
  } finally {
    uploading.value = false
  }
}

function openPreview(url?: string | null) {
  if (!url) return
  previewUrl.value = url
  previewOpen.value = true
}

async function submitProduct() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const basePayload = {
      name: form.name.trim(),
      type: form.type,
      unit: form.unit.trim() || '件',
      categoryId: form.categoryId ?? null,
      lowStockThreshold: form.lowStockThreshold ?? null,
      imageUrl: form.imageUrl || null,
      defaultSupplier: form.defaultSupplier.trim() || null,
      defaultPurchasePrice: form.defaultPurchasePrice ?? null
    }
    if (editMode.value === 'create') {
      await createProduct({ sku: form.sku.trim(), ...basePayload })
      ElMessage.success('商品创建成功')
    } else if (editingId.value !== null) {
      await updateProduct(editingId.value, basePayload)
      ElMessage.success('商品修改成功')
    }
    editOpen.value = false
    load()
    loadCategories()
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: ProductItem) {
  try {
    await ElMessageBox.confirm(
      `确定要删除商品「${row.name}（${row.sku}）」吗？已被库存、BOM 或业务单据引用的商品无法删除。`,
      '删除商品',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteProduct(row.id)
    ElMessage.success('商品已删除')
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    load()
    loadCategories()
  } catch {
    // request.ts already displays server error reason (e.g. 40903 referenced)
  }
}

// --- Category Management Dialog ---
const catDialogOpen = ref(false)
const catSaving = ref(false)
const catEditingId = ref<number | null>(null)
const catForm = reactive<{
  parentId: number | null
  name: string
  sortOrder: number
}>({
  parentId: null,
  name: '',
  sortOrder: 0
})

function openCategoryDialog() {
  resetCatForm()
  catDialogOpen.value = true
  loadCategories()
}

function resetCatForm() {
  catEditingId.value = null
  catForm.parentId = null
  catForm.name = ''
  catForm.sortOrder = 0
}

function startEditCategory(cat: FlatCategoryOption) {
  catEditingId.value = cat.id
  catForm.parentId = cat.parentId
  catForm.name = cat.name
  catForm.sortOrder = cat.sortOrder
}

function startAddChildCategory(cat: FlatCategoryOption) {
  catEditingId.value = null
  catForm.parentId = cat.id
  catForm.name = ''
  catForm.sortOrder = 0
}

const availableParentCategories = computed(() =>
  flatCategories.value.filter((c) => c.id !== catEditingId.value)
)

async function submitCategory() {
  const name = catForm.name.trim()
  if (!name) {
    ElMessage.warning('请输入分类名称')
    return
  }
  catSaving.value = true
  try {
    const payload = {
      parentId: catForm.parentId ?? null,
      name,
      sortOrder: Number.isFinite(catForm.sortOrder) ? catForm.sortOrder : 0
    }
    if (catEditingId.value != null) {
      await updateProductCategory(catEditingId.value, payload)
      ElMessage.success('分类已更新')
    } else {
      await createProductCategory(payload)
      ElMessage.success('分类已新增')
    }
    resetCatForm()
    await loadCategories()
    load()
  } catch {
    // request.ts 已提示
  } finally {
    catSaving.value = false
  }
}

async function handleDeleteCategory(cat: FlatCategoryOption) {
  try {
    await ElMessageBox.confirm(
      `确定删除分类「${cat.name}」吗？存在子分类或已被商品引用的分类无法删除。`,
      '删除分类',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteProductCategory(cat.id)
    ElMessage.success('分类已删除')
    if (query.categoryId === cat.id) query.categoryId = ''
    if (catEditingId.value === cat.id) resetCatForm()
    await loadCategories()
    load()
  } catch {
    // request.ts 已提示（如 40910）
  }
}

// --- Excel Batch Import Dialog ---
const importOpen = ref(false)
const importing = ref(false)
const templateDownloading = ref(false)
const importFile = ref<File | null>(null)
const importInputRef = ref<HTMLInputElement>()
const importResult = ref<ProductImportResult | null>(null)

function openImportDialog() {
  importFile.value = null
  importResult.value = null
  importOpen.value = true
}

function triggerImportFilePick() {
  importInputRef.value?.click()
}

function handleImportFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  if (!/\.xlsx?$/i.test(file.name)) {
    ElMessage.warning('请选择 .xlsx 或 .xls 格式的 Excel 文件')
    return
  }
  importFile.value = file
  importResult.value = null
}

async function handleDownloadTemplate() {
  templateDownloading.value = true
  try {
    await downloadProductImportTemplate()
    ElMessage.success('导入模板已开始下载')
  } catch {
    // request.ts 已提示
  } finally {
    templateDownloading.value = false
  }
}

async function submitImport() {
  if (!importFile.value) {
    ElMessage.warning('请先选择待导入的 Excel 文件')
    return
  }
  importing.value = true
  importResult.value = null
  try {
    const res = await importProductsExcel(importFile.value)
    importResult.value = res
    if (res.failedCount === 0 && res.errors.length === 0) {
      ElMessage.success(`批量导入成功，共导入 ${res.successCount} 条商品`)
      load()
      loadCategories()
    } else {
      ElMessage.warning(res.message || `导入完成：成功 ${res.successCount} 条，失败 ${res.failedCount} 条`)
      if (res.successCount > 0) {
        load()
        loadCategories()
      }
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '导入失败，请检查文件格式')
  } finally {
    importing.value = false
  }
}

// --- BOM Configuration Dialog ---
interface BomDraftRow {
  uid: string
  partProductId: number | null
  quantity: number
}

const bomOpen = ref(false)
const bomLoading = ref(false)
const bomSaving = ref(false)
const bomProduct = ref<ProductItem | null>(null)
const partOptions = ref<ProductItem[]>([])
const bomRows = ref<BomDraftRow[]>([])

function uid() {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

async function openBom(row: ProductItem) {
  if (row.type !== 'FINISHED') return
  bomProduct.value = row
  bomRows.value = []
  bomOpen.value = true
  bomLoading.value = true
  try {
    const [bomRes, partsRes] = await Promise.all([
      getProductBom(row.id),
      listProducts({ type: 'PART', page: 1, pageSize: 200 })
    ])
    partOptions.value = partsRes.list ?? []
    bomRows.value = (bomRes.items ?? []).map((item) => ({
      uid: uid(),
      partProductId: item.partProductId,
      quantity: toNumber(item.quantity) || 1
    }))
  } finally {
    bomLoading.value = false
  }
}

function addBomRow() {
  bomRows.value.push({ uid: uid(), partProductId: null, quantity: 1 })
}

function removeBomRow(index: number) {
  bomRows.value.splice(index, 1)
}

function isPartSelected(partId: number, currentIndex: number) {
  return bomRows.value.some((r, idx) => idx !== currentIndex && r.partProductId === partId)
}

function partUnitOf(partId: number | null) {
  if (!partId) return ''
  return partOptions.value.find((p) => p.id === partId)?.unit ?? ''
}

const bomCanSave = computed(() => {
  if (!bomProduct.value || bomRows.value.length === 0) return false
  const seen = new Set<number>()
  for (const row of bomRows.value) {
    if (!row.partProductId || !Number.isFinite(row.quantity) || row.quantity <= 0) return false
    if (seen.has(row.partProductId)) return false
    seen.add(row.partProductId)
  }
  return true
})

async function submitBom() {
  if (!bomProduct.value) return
  if (bomRows.value.length === 0) {
    ElMessage.warning('请至少添加一个零件')
    return
  }
  const seen = new Set<number>()
  const payload: { partProductId: number; quantity: number }[] = []
  for (let i = 0; i < bomRows.value.length; i++) {
    const row = bomRows.value[i]
    if (!row.partProductId) {
      ElMessage.warning(`第 ${i + 1} 行请选择零件`)
      return
    }
    if (seen.has(row.partProductId)) {
      ElMessage.warning(`第 ${i + 1} 行存在重复零件，请合并用量`)
      return
    }
    if (!Number.isFinite(row.quantity) || row.quantity <= 0) {
      ElMessage.warning(`第 ${i + 1} 行用量必须大于 0`)
      return
    }
    seen.add(row.partProductId)
    payload.push({ partProductId: row.partProductId, quantity: Number(row.quantity.toFixed(3)) })
  }

  bomSaving.value = true
  try {
    await saveProductBom(bomProduct.value.id, payload)
    ElMessage.success('BOM 配置已保存')
    bomOpen.value = false
    load()
  } finally {
    bomSaving.value = false
  }
}

onMounted(() => {
  loadCategories()
  load()
})
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">PRODUCT MASTER</span>
        <div class="page-title-row">
          <h1 class="page-title">商品管理</h1>
          <span class="live-pill"><span class="live-dot" />数据实时同步</span>
        </div>
        <p class="page-sub">统一维护零件与成品档案、商品分类、单品安全库存预警及 BOM 用料，支持 Excel 批量导入导出。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section class="stat-grid" aria-label="商品概览">
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--indigo"><Boxes :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">筛选结果</span>
          <div class="stat-val">{{ summary.totalCount }} <small>个商品</small></div>
          <span class="stat-hint">当前筛选条件</span>
        </div>
      </div>
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--amber"><Wrench :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">本页零件</span>
          <div class="stat-val">{{ summary.pagePartCount }} <small>项</small></div>
          <span class="stat-hint">散件物料</span>
        </div>
      </div>
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--violet"><Layers :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">本页成品</span>
          <div class="stat-val">{{ summary.pageFinishedCount }} <small>项</small></div>
          <span class="stat-hint">BOM 成品</span>
        </div>
      </div>
    </section>

    <section class="panel erp-card">
      <MobileFilterBar
        v-model="query.keyword"
        placeholder="搜索商品名称或 SKU"
        :chips="chips"
        @search="reload"
        @confirm="reload"
        @reset="reset"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">商品类型</label>
            <el-select
              v-model="query.type"
              placeholder="全部类型"
              clearable
              :style="mobile ? 'width: 100%' : 'width: 150px'"
              @change="!mobile && reload()"
            >
              <el-option label="零件" value="PART" />
              <el-option label="成品" value="FINISHED" />
            </el-select>
          </div>
          <div class="filter-field">
            <label v-if="mobile" class="filter-label">商品分类</label>
            <el-select
              v-model="query.categoryId"
              placeholder="全部分类"
              clearable
              filterable
              :style="mobile ? 'width: 100%' : 'width: 180px'"
              @change="!mobile && reload()"
            >
              <el-option
                v-for="cat in flatCategories"
                :key="cat.id"
                :label="cat.label"
                :value="cat.id"
              />
            </el-select>
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="list"
        :loading="loading"
        :total="total"
        empty-text="暂无符合条件的商品"
        @change="load"
      >
        <template #table="{ data }">
          <el-table :data="data" style="width: 100%" row-key="id">
            <el-table-column label="商品" min-width="230">
              <template #default="{ row }">
                <div class="prod-cell">
                  <button
                    type="button"
                    class="prod-thumb erp-tap"
                    :disabled="!row.imageUrl"
                    :aria-label="row.imageUrl ? '预览产品图' : '默认图标'"
                    @click="openPreview(row.imageUrl)"
                  >
                    <AuthImage v-if="row.imageUrl" :src="row.imageUrl" :alt="row.name" />
                    <Package v-else :size="20" />
                  </button>
                  <div class="prod-meta">
                    <div class="prod-name">{{ row.name }}</div>
                    <div class="prod-sku">{{ row.sku }}</div>
                  </div>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="类型" width="88">
              <template #default="{ row }">
                <el-tag :type="row.type === 'FINISHED' ? 'primary' : 'info'" effect="light" round>
                  {{ row.type === 'FINISHED' ? '成品' : '零件' }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column label="分类" min-width="116" show-overflow-tooltip>
              <template #default="{ row }">
                <span v-if="row.categoryName" class="cat-badge">{{ row.categoryName }}</span>
                <span v-else class="text-muted">未分类</span>
              </template>
            </el-table-column>

            <el-table-column prop="unit" label="单位" width="70" />

            <el-table-column label="安全库存预警" width="128">
              <template #default="{ row }">
                <span v-if="row.lowStockThreshold != null && row.lowStockThreshold !== ''" class="threshold-val">
                  {{ formatQty(row.lowStockThreshold) }} {{ row.unit }}
                </span>
                <span v-else class="text-muted">全局默认</span>
              </template>
            </el-table-column>

            <el-table-column label="常用采购（供应商 / 单价）" min-width="180">
              <template #default="{ row }">
                <div class="purchase-meta">
                  <span :class="{ 'text-muted': !row.defaultSupplier }">
                    {{ row.defaultSupplier || '未设置供应商' }}
                  </span>
                  <span class="price-text" :class="{ 'text-muted': row.defaultPurchasePrice == null }">
                    {{ row.defaultPurchasePrice != null ? `¥${formatMoney(row.defaultPurchasePrice)}` : '未设置单价' }}
                  </span>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="BOM 配置" width="128">
              <template #default="{ row }">
                <button
                  v-if="row.type === 'FINISHED'"
                  v-permission="PERMISSIONS.PRODUCT_BOM"
                  type="button"
                  class="erp-btn bom-pill"
                  @click="openBom(row)"
                >
                  <Layers :size="14" />
                  {{ row.bomPartCount ?? 0 }} 个零件
                </button>
                <span v-else class="text-muted">—</span>
              </template>
            </el-table-column>

            <el-table-column label="创建时间" width="160">
              <template #default="{ row }">
                <span class="text-muted">{{ row.createdAt || '—' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="136" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button v-permission="PERMISSIONS.PRODUCT_EDIT" link type="primary" @click="openEdit(row)">
                    编辑
                  </el-button>
                  <el-button v-permission="PERMISSIONS.PRODUCT_REMOVE" link type="danger" @click="handleDelete(row)">
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div class="prod-cell">
              <button
                type="button"
                class="prod-thumb erp-tap"
                :disabled="!row.imageUrl"
                @click="openPreview(row.imageUrl)"
              >
                <AuthImage v-if="row.imageUrl" :src="row.imageUrl" :alt="row.name" />
                <Package v-else :size="20" />
              </button>
              <div class="prod-meta">
                <div class="prod-name">{{ row.name }}</div>
                <div class="prod-sku">{{ row.sku }} · {{ row.unit }}</div>
              </div>
            </div>
            <el-tag :type="row.type === 'FINISHED' ? 'primary' : 'info'" effect="light" round>
              {{ row.type === 'FINISHED' ? '成品' : '零件' }}
            </el-tag>
          </div>

          <div class="m-card-grid">
            <div class="m-kv">
              <span>商品分类</span>
              <strong>{{ row.categoryName || '未分类' }}</strong>
            </div>
            <div class="m-kv">
              <span>安全库存预警</span>
              <strong>
                {{
                  row.lowStockThreshold != null && row.lowStockThreshold !== ''
                    ? `${formatQty(row.lowStockThreshold)} ${row.unit}`
                    : '全局默认'
                }}
              </strong>
            </div>
            <div class="m-kv">
              <span>常用供应商</span>
              <strong>{{ row.defaultSupplier || '未设置' }}</strong>
            </div>
            <div class="m-kv">
              <span>参考采购单价</span>
              <strong>
                {{ row.defaultPurchasePrice != null ? `¥${formatMoney(row.defaultPurchasePrice)}` : '未设置' }}
              </strong>
            </div>
          </div>

          <div class="m-card-actions">
            <button
              v-if="row.type === 'FINISHED'"
              v-permission="PERMISSIONS.PRODUCT_BOM"
              type="button"
              class="erp-btn"
              @click="openBom(row)"
            >
              <Layers :size="15" />
              BOM（{{ row.bomPartCount ?? 0 }}）
            </button>
            <button
              v-permission="PERMISSIONS.PRODUCT_EDIT"
              type="button"
              class="erp-btn"
              @click="openEdit(row)"
            >
              <Pencil :size="15" />
              编辑
            </button>
            <button
              v-permission="PERMISSIONS.PRODUCT_REMOVE"
              type="button"
              class="erp-btn erp-btn--danger"
              @click="handleDelete(row)"
            >
              <Trash2 :size="15" />
              删除
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <!-- Create / Edit Product Dialog -->
    <ResponsiveDialog
      v-model="editOpen"
      :title="editMode === 'create' ? '新增商品' : '编辑商品'"
      width="580px"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="SKU（商品唯一编码）" prop="sku">
          <el-input
            v-model="form.sku"
            :disabled="editMode === 'edit'"
            placeholder="例如 PET-PART-001"
            maxlength="64"
          />
          <div v-if="editMode === 'edit'" class="field-hint">SKU 创建后不可修改</div>
        </el-form-item>

        <el-form-item label="商品名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入商品名称" maxlength="128" />
        </el-form-item>

        <div class="form-row-2">
          <el-form-item label="商品类型" prop="type">
            <el-select v-model="form.type" :disabled="editMode === 'edit' && editingReferenced" style="width: 100%">
              <el-option label="零件（PART）" value="PART" />
              <el-option label="成品（FINISHED）" value="FINISHED" />
            </el-select>
            <div v-if="editMode === 'edit' && editingReferenced" class="field-hint">
              已被业务单据、库存或 BOM 引用，类型不可修改
            </div>
          </el-form-item>

          <el-form-item label="商品分类">
            <el-select v-model="form.categoryId" placeholder="选择分类（可选）" clearable filterable style="width: 100%">
              <el-option
                v-for="cat in flatCategories"
                :key="cat.id"
                :label="cat.label"
                :value="cat.id"
              />
            </el-select>
          </el-form-item>
        </div>

        <div class="form-row-2">
          <el-form-item label="计量单位" prop="unit">
            <el-select v-model="form.unit" filterable allow-create default-first-option style="width: 100%">
              <el-option v-for="u in UNIT_OPTIONS" :key="u" :label="u" :value="u" />
            </el-select>
          </el-form-item>

          <el-form-item label="单品安全库存预警阈值（可选）">
            <el-input-number
              v-model="form.lowStockThreshold"
              :min="0"
              :precision="3"
              :controls="false"
              placeholder="留空则使用全局阈值"
              style="width: 100%"
            />
            <div class="field-hint">可用库存低于该值时高亮预警，留空回退系统参数</div>
          </el-form-item>
        </div>

        <el-form-item label="产品图片（≤2MB，支持 PNG/JPG/GIF/WEBP）">
          <div class="upload-row">
            <button
              type="button"
              class="upload-preview erp-tap"
              :disabled="!form.imageUrl"
              @click="openPreview(form.imageUrl)"
            >
              <AuthImage v-if="form.imageUrl" :src="form.imageUrl" alt="产品图" />
              <ImageIcon v-else :size="24" />
            </button>
            <div class="upload-controls">
              <input
                ref="fileInputRef"
                type="file"
                accept="image/png,image/jpeg,image/gif,image/webp"
                class="sr-only"
                @change="handleFileChange"
              />
              <div class="upload-btns">
                <button type="button" class="erp-btn" :disabled="uploading" @click="triggerFilePick">
                  <Upload :size="15" />
                  {{ uploading ? '上传中...' : form.imageUrl ? '更换图片' : '上传图片' }}
                </button>
                <button
                  v-if="form.imageUrl"
                  type="button"
                  class="erp-btn erp-btn--danger"
                  @click="form.imageUrl = ''"
                >
                  <X :size="15" />
                  移除
                </button>
              </div>
              <span class="field-hint">建议正方形清晰实物图，单张不超过 2MB</span>
            </div>
          </div>
        </el-form-item>

        <div class="form-row-2">
          <el-form-item label="常用供应商" prop="defaultSupplier">
            <el-input v-model="form.defaultSupplier" placeholder="新建采购单时自动带出" maxlength="100" />
          </el-form-item>

          <el-form-item label="参考采购单价（元）">
            <el-input-number
              v-model="form.defaultPurchasePrice"
              :min="0"
              :precision="2"
              :controls="false"
              placeholder="可选"
              style="width: 100%"
            />
          </el-form-item>
        </div>
      </el-form>

      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">取消</button>
        <button type="button" class="erp-btn erp-btn--primary" :disabled="saving" @click="submitProduct">
          {{ saving ? '保存中...' : '保存商品' }}
        </button>
      </template>
    </ResponsiveDialog>

    <!-- Category Management Dialog -->
    <ResponsiveDialog v-model="catDialogOpen" title="商品分类管理" width="660px">
      <div class="cat-form-box">
        <div class="cat-form-title">
          {{ catEditingId != null ? '编辑分类' : '新增分类' }}
        </div>
        <div class="cat-form-grid">
          <el-select v-model="catForm.parentId" placeholder="上级分类（留空为一级分类）" clearable filterable style="width: 100%">
            <el-option
              v-for="c in availableParentCategories"
              :key="c.id"
              :label="c.label"
              :value="c.id"
            />
          </el-select>
          <el-input v-model="catForm.name" placeholder="分类名称，如 机械结构件" maxlength="64" />
          <el-input-number v-model="catForm.sortOrder" :min="0" :max="9999" :controls="false" placeholder="排序值" style="width: 100%" />
        </div>
        <div class="cat-form-actions">
          <button v-if="catEditingId != null" type="button" class="erp-btn" @click="resetCatForm">取消编辑</button>
          <button type="button" class="erp-btn erp-btn--primary" :disabled="catSaving" @click="submitCategory">
            <Plus v-if="catEditingId == null" :size="15" />
            {{ catSaving ? '保存中...' : catEditingId != null ? '保存修改' : '添加分类' }}
          </button>
        </div>
      </div>

      <div v-loading="categoryLoading" class="cat-list">
        <div v-if="!flatCategories.length" class="bom-empty">
          <FolderTree :size="28" />
          <p>暂无商品分类，请在上方添加一级分类。</p>
        </div>
        <div v-for="cat in flatCategories" :key="cat.id" class="cat-row">
          <div class="cat-row-main">
            <span class="cat-row-name">{{ cat.label }}</span>
            <span class="cat-row-meta">排序 {{ cat.sortOrder }} · {{ cat.productCount }} 个商品</span>
          </div>
          <div class="cat-row-ops">
            <el-button link type="primary" @click="startAddChildCategory(cat)">加子类</el-button>
            <el-button link type="primary" @click="startEditCategory(cat)">编辑</el-button>
            <el-button link type="danger" @click="handleDeleteCategory(cat)">删除</el-button>
          </div>
        </div>
      </div>

      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
      </template>
    </ResponsiveDialog>

    <!-- Excel Batch Import Dialog -->
    <ResponsiveDialog v-model="importOpen" title="Excel 批量导入商品" width="620px">
      <div class="import-step">
        <div class="import-step-head">
          <span class="step-num">1</span>
          <div>
            <div class="step-title">下载标准导入模板</div>
            <div class="step-desc">包含 SKU、商品名称、类型（PART/FINISHED）、单位、分类名称、默认供应商、默认采购价、单品安全库存阈值。</div>
          </div>
        </div>
        <button type="button" class="erp-btn" :disabled="templateDownloading" @click="handleDownloadTemplate">
          <Download :size="15" />
          {{ templateDownloading ? '下载中...' : '下载导入模板 (.xlsx)' }}
        </button>
      </div>

      <div class="import-step">
        <div class="import-step-head">
          <span class="step-num">2</span>
          <div>
            <div class="step-title">上传填好的 Excel 文件</div>
            <div class="step-desc">整批事务校验，若存在 SKU 重复或字段非法，将返回具体错误行号与原因。</div>
          </div>
        </div>
        <input
          ref="importInputRef"
          type="file"
          accept=".xlsx,.xls,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet,application/vnd.ms-excel"
          class="sr-only"
          @change="handleImportFileChange"
        />
        <div class="import-file-row">
          <button type="button" class="erp-btn" @click="triggerImportFilePick">
            <Upload :size="15" />
            选择 Excel 文件
          </button>
          <span class="import-filename" :class="{ 'text-muted': !importFile }">
            {{ importFile ? importFile.name : '未选择文件' }}
          </span>
        </div>
      </div>

      <div v-if="importResult" class="import-result">
        <div class="import-summary">
          <div class="import-stat">
            <span>总行数</span>
            <strong>{{ importResult.totalRows }}</strong>
          </div>
          <div class="import-stat import-stat--ok">
            <span>成功</span>
            <strong>{{ importResult.successCount }}</strong>
          </div>
          <div class="import-stat import-stat--err">
            <span>失败</span>
            <strong>{{ importResult.failedCount }}</strong>
          </div>
        </div>
        <div v-if="importResult.message" class="import-err-msg">{{ importResult.message }}</div>
        <div v-if="importResult.errors.length" class="import-err-list">
          <div class="import-err-title">校验错误明细（{{ importResult.errors.length }} 条）</div>
          <el-table :data="importResult.errors" size="small" max-height="240" class="w-full">
            <el-table-column prop="row" label="行号" width="76" />
            <el-table-column prop="sku" label="SKU" width="140">
              <template #default="{ row }">{{ row.sku || '—' }}</template>
            </el-table-column>
            <el-table-column prop="reason" label="失败原因" min-width="200" />
          </el-table>
        </div>
      </div>

      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
        <button
          type="button"
          class="erp-btn erp-btn--primary"
          :disabled="importing || !importFile"
          @click="submitImport"
        >
          {{ importing ? '导入中...' : '开始导入' }}
        </button>
      </template>
    </ResponsiveDialog>

    <!-- BOM Configuration Dialog -->
    <ResponsiveDialog
      v-model="bomOpen"
      :title="bomProduct ? `配置 BOM — ${bomProduct.name}` : '配置 BOM'"
      width="680px"
    >
      <div v-if="bomProduct" class="bom-header">
        <div>
          <div class="bom-title">{{ bomProduct.name }}</div>
          <div class="bom-sku">SKU：{{ bomProduct.sku }} · 单位：{{ bomProduct.unit }}</div>
        </div>
        <span class="bom-badge">已配置 {{ bomRows.length }} 项零件</span>
      </div>

      <div v-loading="bomLoading" class="bom-body">
        <div v-if="!bomRows.length" class="bom-empty">
          <Layers :size="28" />
          <p>暂未配置 BOM 零件，点击下方按钮添加。</p>
          <button type="button" class="erp-btn erp-btn--primary" @click="addBomRow">
            <Plus :size="16" />
            添加零件
          </button>
        </div>

        <div v-else class="bom-list">
          <div v-for="(row, idx) in bomRows" :key="row.uid" class="bom-row">
            <div class="bom-row-part">
              <label class="bom-row-label">零件 #{{ idx + 1 }}</label>
              <el-select
                v-model="row.partProductId"
                filterable
                placeholder="选择零件（SKU / 名称）"
                style="width: 100%"
              >
                <el-option
                  v-for="part in partOptions"
                  :key="part.id"
                  :label="`${part.name}（${part.sku}）`"
                  :value="part.id"
                  :disabled="isPartSelected(part.id, idx)"
                />
              </el-select>
            </div>

            <div class="bom-row-qty">
              <label class="bom-row-label">
                单件用量{{ partUnitOf(row.partProductId) ? `（${partUnitOf(row.partProductId)}）` : '' }}
              </label>
              <el-input-number
                v-model="row.quantity"
                :min="0.001"
                :step="1"
                :precision="3"
                :controls="false"
                style="width: 100%"
              />
            </div>

            <button
              type="button"
              class="erp-btn erp-btn--danger bom-row-del"
              aria-label="删除零件行"
              @click="removeBomRow(idx)"
            >
              <Trash2 :size="16" />
            </button>
          </div>

          <button type="button" class="erp-btn bom-add-btn" @click="addBomRow">
            <Plus :size="16" />
            继续添加零件
          </button>
        </div>

        <div class="bom-tip">
          保存将整体替换当前成品的 BOM 配方，仅允许添加零件（PART）且不可重复；单件用量须大于 0。
        </div>
      </div>

      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">取消</button>
        <button
          type="button"
          class="erp-btn erp-btn--primary"
          :disabled="bomSaving || !bomCanSave"
          @click="submitBom"
        >
          {{ bomSaving ? '保存中...' : '保存 BOM' }}
        </button>
      </template>
    </ResponsiveDialog>

    <!-- Image Preview Dialog -->
    <ResponsiveDialog v-model="previewOpen" title="产品图片预览" width="520px">
      <div class="img-preview-box">
        <AuthImage :src="previewUrl" alt="产品大图" />
      </div>
      <template #footer="{ close }">
        <button type="button" class="erp-btn" @click="close">关闭</button>
      </template>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.page-wrap { display: flex; flex-direction: column; gap: 18px; }
.page-head { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 14px; }
.page-eyebrow {
  display: inline-block; font-size: 11px; font-weight: 700; letter-spacing: .12em;
  color: var(--erp-primary); margin-bottom: 4px;
}
.page-title-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.page-title { margin: 0; font-size: 24px; font-weight: 700; color: var(--erp-text); }
.page-sub { margin: 6px 0 0; font-size: 13.5px; color: var(--erp-text-2); }
.live-pill {
  display: inline-flex; align-items: center; gap: 6px; padding: 3px 10px; border-radius: 999px;
  background: var(--erp-success-soft); color: var(--erp-success); font-size: 12px; font-weight: 600;
}
.live-dot { width: 7px; height: 7px; border-radius: 50%; background: var(--erp-success); }

.stat-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; }
.stat-icon {
  width: 44px; height: 44px; border-radius: 12px; display: inline-flex;
  align-items: center; justify-content: center; flex-shrink: 0;
}
.stat-icon--indigo { background: var(--erp-primary-soft); color: var(--erp-primary); }
.stat-icon--amber { background: var(--erp-warning-soft); color: var(--erp-warning); }
.stat-icon--violet { background: rgba(139, 92, 246, .12); color: #7C3AED; }
.stat-body { min-width: 0; }
.stat-label { font-size: 12.5px; color: var(--erp-text-2); }
.stat-val { font-size: 24px; font-weight: 700; color: var(--erp-text); line-height: 1.25; }
.stat-val small { font-size: 13px; font-weight: 500; color: var(--erp-text-3); }
.stat-hint { font-size: 12px; color: var(--erp-text-3); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 14px; }
.filter-field { display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 600; color: var(--erp-text-2); }

.prod-cell { display: flex; align-items: center; gap: 12px; min-width: 0; }
.prod-thumb {
  width: 44px; height: 44px; border-radius: 10px; border: 1px solid var(--erp-border);
  background: var(--erp-surface-2); color: var(--erp-text-3); display: inline-flex;
  align-items: center; justify-content: center; overflow: hidden; padding: 0; flex-shrink: 0;
  cursor: pointer;
}
.prod-thumb:disabled { cursor: default; }
.prod-thumb img { width: 100%; height: 100%; object-fit: cover; }
.prod-meta { min-width: 0; }
.prod-name { font-weight: 600; color: var(--erp-text); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.prod-sku { font-size: 12px; color: var(--erp-text-3); font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }

.cat-badge {
  display: inline-block; padding: 2px 8px; border-radius: 6px; font-size: 12px; font-weight: 500;
  background: var(--erp-surface-2); color: var(--erp-text-2); border: 1px solid var(--erp-border);
}
.threshold-val { font-weight: 600; font-variant-numeric: tabular-nums; color: var(--erp-text); }

.purchase-meta { display: flex; flex-direction: column; gap: 2px; font-size: 13px; }
.price-text { font-weight: 600; font-variant-numeric: tabular-nums; }
.text-muted { color: var(--erp-text-3); font-size: 12.5px; }
.bom-pill { min-height: 36px; padding: 0 10px; font-size: 12.5px; }
.row-actions { display: flex; align-items: center; gap: 4px; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; margin-bottom: 12px; }
.m-card-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 10px; margin-bottom: 12px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-kv strong { font-size: 13.5px; color: var(--erp-text); font-weight: 600; word-break: break-all; }
.m-card-actions { display: flex; flex-wrap: wrap; gap: 8px; padding-top: 10px; border-top: 1px solid var(--erp-border); }
.m-card-actions .erp-btn { flex: 1 1 auto; }

.form-row-2 { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }
.field-hint { font-size: 12px; color: var(--erp-text-3); margin-top: 4px; line-height: 1.4; }
.upload-row { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; width: 100%; }
.upload-preview {
  width: 72px; height: 72px; border-radius: 12px; border: 1px dashed var(--erp-border);
  background: var(--erp-surface-2); color: var(--erp-text-3); display: inline-flex; align-items: center;
  justify-content: center; overflow: hidden; padding: 0; cursor: pointer; flex-shrink: 0;
}
.upload-preview:disabled { cursor: default; }
.upload-preview img { width: 100%; height: 100%; object-fit: cover; }
.upload-controls { display: flex; flex-direction: column; gap: 6px; flex: 1; min-width: 180px; }
.upload-btns { display: flex; gap: 8px; flex-wrap: wrap; }

/* Category dialog */
.cat-form-box {
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2);
  border: 1px solid var(--erp-border); margin-bottom: 14px;
}
.cat-form-title { font-size: 13.5px; font-weight: 600; color: var(--erp-text); margin-bottom: 10px; }
.cat-form-grid { display: grid; grid-template-columns: 1fr 1fr 110px; gap: 10px; }
.cat-form-actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 10px; }
.cat-list { display: flex; flex-direction: column; gap: 8px; max-height: 360px; overflow-y: auto; }
.cat-row {
  display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap;
  padding: 10px 12px; border-radius: 10px; border: 1px solid var(--erp-border); background: var(--erp-surface);
}
.cat-row-main { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.cat-row-name { font-weight: 600; color: var(--erp-text); font-size: 13.5px; }
.cat-row-meta { font-size: 12px; color: var(--erp-text-3); }
.cat-row-ops { display: flex; align-items: center; gap: 4px; }

/* Import dialog */
.import-step {
  padding: 14px; border-radius: 12px; border: 1px solid var(--erp-border);
  background: var(--erp-surface-2); margin-bottom: 12px;
  display: flex; flex-direction: column; gap: 10px;
}
.import-step-head { display: flex; align-items: flex-start; gap: 10px; }
.step-num {
  width: 24px; height: 24px; border-radius: 999px; background: var(--erp-primary); color: #fff;
  display: inline-flex; align-items: center; justify-content: center; font-size: 12.5px; font-weight: 700; flex-shrink: 0;
}
.step-title { font-weight: 600; font-size: 14px; color: var(--erp-text); }
.step-desc { font-size: 12.5px; color: var(--erp-text-2); margin-top: 2px; }
.import-file-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.import-filename { font-size: 13px; font-weight: 500; color: var(--erp-text); word-break: break-all; }
.import-result {
  padding: 14px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface);
  display: flex; flex-direction: column; gap: 10px;
}
.import-summary { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 10px; }
.import-stat {
  padding: 10px 12px; border-radius: 10px; background: var(--erp-surface-2);
  display: flex; flex-direction: column; gap: 2px;
}
.import-stat span { font-size: 12px; color: var(--erp-text-3); }
.import-stat strong { font-size: 20px; font-weight: 700; color: var(--erp-text); }
.import-stat--ok strong { color: var(--erp-success); }
.import-stat--err strong { color: var(--erp-danger); }
.import-err-msg { font-size: 13px; color: var(--erp-danger); font-weight: 500; }
.import-err-title { font-size: 13px; font-weight: 600; color: var(--erp-text); margin-bottom: 6px; }

.bom-header {
  display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px;
  padding: 12px 14px; border-radius: 12px; background: var(--erp-surface-2); margin-bottom: 14px;
}
.bom-title { font-weight: 600; color: var(--erp-text); }
.bom-sku { font-size: 12px; color: var(--erp-text-3); }
.bom-badge {
  font-size: 12px; font-weight: 600; padding: 4px 10px; border-radius: 999px;
  background: var(--erp-primary-soft); color: var(--erp-primary);
}
.bom-empty {
  display: flex; flex-direction: column; align-items: center; gap: 10px;
  padding: 36px 16px; color: var(--erp-text-3); border: 1px dashed var(--erp-border); border-radius: 12px;
}
.bom-empty p { margin: 0; font-size: 14px; }
.bom-list { display: flex; flex-direction: column; gap: 12px; }
.bom-row {
  display: grid; grid-template-columns: minmax(0, 1fr) 150px auto; gap: 10px; align-items: end;
  padding: 12px; border-radius: 12px; border: 1px solid var(--erp-border); background: var(--erp-surface);
}
.bom-row-label { display: block; font-size: 12px; color: var(--erp-text-2); margin-bottom: 4px; }
.bom-row-del { padding: 0 12px; }
.bom-add-btn { align-self: flex-start; }
.bom-tip { margin-top: 14px; font-size: 12px; color: var(--erp-text-3); }

.img-preview-box { display: flex; justify-content: center; align-items: center; }
.img-preview-box img { max-width: 100%; max-height: 65vh; border-radius: 12px; object-fit: contain; }

@media (max-width: 767px) {
  .stat-grid { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
  .form-row-2 { grid-template-columns: 1fr; }
  .cat-form-grid { grid-template-columns: 1fr; }
  .bom-row { grid-template-columns: 1fr; }
  .bom-row-del { width: 100%; }
}
</style>
