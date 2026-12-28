<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Boxes, MapPin, Pencil, Plus, RefreshCw, ShieldAlert, Trash2, Warehouse } from 'lucide-vue-next'
import {
  createWarehouse,
  deleteWarehouse,
  listWarehouses,
  updateWarehouse,
  type WarehouseItem
} from '@/api/warehouse'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { PERMISSIONS } from '@/constants/permissions'
import { ApiError } from '@/utils/request'

const loading = ref(false)
const list = ref<WarehouseItem[]>([])
const total = ref(0)
const summary = ref({ totalWarehouses: 0, pageInStockSkuCount: 0 })

const query = reactive({
  keyword: '',
  page: 1,
  pageSize: 10
})

const chips = computed<FilterChip[]>(() => {
  const out: FilterChip[] = []
  if (query.keyword.trim()) {
    out.push({ key: 'keyword', label: `关键词：${query.keyword.trim()}` })
  }
  return out
})

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增仓库',
    icon: Plus,
    type: 'primary',
    permission: PERMISSIONS.WAREHOUSE_ADD,
    onClick: openCreate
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
    const res = await listWarehouses({
      keyword: query.keyword,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
    if (res.summary) {
      summary.value = res.summary
    } else {
      summary.value = {
        totalWarehouses: total.value,
        pageInStockSkuCount: list.value.reduce((acc, w) => acc + Number(w.inStockSkuCount ?? 0), 0)
      }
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
  query.page = 1
  load()
}

function removeChip(key: string) {
  if (key === 'keyword') query.keyword = ''
  reload()
}

// --- Add / Edit Dialog ---
const editOpen = ref(false)
const editMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  name: '',
  address: ''
})

const rules: FormRules = {
  name: [
    { required: true, message: '请输入仓库名称', trigger: 'blur' },
    { max: 80, message: '仓库名称不能超过 80 个字符', trigger: 'blur' }
  ],
  address: [{ max: 255, message: '仓库地址不能超过 255 个字符', trigger: 'blur' }]
}

function openCreate() {
  editMode.value = 'create'
  editingId.value = null
  form.name = ''
  form.address = ''
  editOpen.value = true
}

function openEdit(row: WarehouseItem) {
  editMode.value = 'edit'
  editingId.value = row.id
  form.name = row.name
  form.address = row.address ?? ''
  editOpen.value = true
}

async function submitWarehouse() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      address: form.address.trim() || null
    }
    if (editMode.value === 'create') {
      await createWarehouse(payload)
      ElMessage.success('仓库创建成功')
    } else if (editingId.value !== null) {
      await updateWarehouse(editingId.value, payload)
      ElMessage.success('仓库修改成功')
    }
    editOpen.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function handleDelete(row: WarehouseItem) {
  const warnText =
    (row.inStockSkuCount ?? 0) > 0
      ? `仓库「${row.name}」当前存在 ${row.inStockSkuCount} 条在库品类记录，受删除保护限制。仍要尝试删除吗？`
      : `确定要删除仓库「${row.name}」吗？已被库存或历史单据引用的仓库将受到删除保护，不会被物理删除。`
  try {
    await ElMessageBox.confirm(warnText, '删除仓库', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }

  try {
    await deleteWarehouse(row.id)
    ElMessage.success('仓库已删除')
    if (list.value.length === 1 && query.page > 1) query.page -= 1
    load()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40903) {
      await ElMessageBox.alert(err.message || '该仓库已被库存或业务单据引用，受删除保护限制无法删除。', '删除保护提示', {
        type: 'warning',
        confirmButtonText: '知道了'
      })
    }
  }
}

onMounted(load)
</script>

<template>
  <div class="page-wrap">
    <header class="page-head">
      <div class="page-head-main">
        <span class="page-eyebrow">WAREHOUSE NETWORK</span>
        <h1 class="page-title">仓库管理</h1>
        <p class="page-sub">维护多仓节点与地址；每个仓库独立核算库存，调拨与发货以仓库为边界。</p>
      </div>
      <MobileBottomActionBar :actions="bottomActions" :primary-count="2" />
    </header>

    <section class="stat-grid" aria-label="仓库概览">
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--indigo"><Warehouse :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">仓库总数</span>
          <div class="stat-val">{{ summary.totalWarehouses }} <small>个节点</small></div>
          <span class="stat-hint">多仓独立核算</span>
        </div>
      </div>
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--violet"><Boxes :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">本页在库品类</span>
          <div class="stat-val">{{ summary.pageInStockSkuCount }} <small>条库存</small></div>
          <span class="stat-hint">当前页仓库在库 SKU 合计</span>
        </div>
      </div>
      <div class="stat-card erp-card">
        <div class="stat-icon stat-icon--amber"><ShieldAlert :size="20" /></div>
        <div class="stat-body">
          <span class="stat-label">删除保护</span>
          <div class="stat-val stat-val--sm">已开启</div>
          <span class="stat-hint">有库存或业务历史的仓库不会被物理删除</span>
        </div>
      </div>
    </section>

    <section class="panel erp-card">
      <MobileFilterBar
        v-model="query.keyword"
        placeholder="搜索仓库名称或地址"
        :chips="chips"
        @search="reload"
        @confirm="reload"
        @reset="reset"
        @remove-chip="removeChip"
      />

      <ResponsiveDataView
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="list"
        :loading="loading"
        :total="total"
        empty-text="暂无仓库记录"
        @change="load"
      >
        <template #table="{ data }">
          <el-table :data="data" style="width: 100%" row-key="id">
            <el-table-column label="仓库" min-width="180">
              <template #default="{ row }">
                <div class="wh-name-cell">
                  <Warehouse :size="16" class="wh-icon" />
                  <span class="wh-name">{{ row.name }}</span>
                </div>
              </template>
            </el-table-column>

            <el-table-column label="地址" min-width="240">
              <template #default="{ row }">
                <span :class="{ 'text-muted': !row.address }">{{ row.address || '未填写地址' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="在库品类" width="120" align="center">
              <template #default="{ row }">
                <el-tag :type="(row.inStockSkuCount ?? 0) > 0 ? 'primary' : 'info'" effect="light" round>
                  {{ row.inStockSkuCount ?? 0 }}
                </el-tag>
              </template>
            </el-table-column>

            <el-table-column label="创建时间" width="170">
              <template #default="{ row }">
                <span class="text-muted">{{ row.createdAt || '—' }}</span>
              </template>
            </el-table-column>

            <el-table-column label="操作" width="150" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <el-button v-permission="PERMISSIONS.WAREHOUSE_EDIT" link type="primary" @click="openEdit(row)">
                    编辑
                  </el-button>
                  <el-button v-permission="PERMISSIONS.WAREHOUSE_REMOVE" link type="danger" @click="handleDelete(row)">
                    删除
                  </el-button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div class="wh-name-cell">
              <Warehouse :size="18" class="wh-icon" />
              <span class="wh-name">{{ row.name }}</span>
            </div>
            <el-tag :type="(row.inStockSkuCount ?? 0) > 0 ? 'primary' : 'info'" effect="light" round>
              在库 {{ row.inStockSkuCount ?? 0 }}
            </el-tag>
          </div>

          <div class="m-addr">
            <MapPin :size="14" />
            <span>{{ row.address || '未填写地址' }}</span>
          </div>
          <div class="m-time">创建于 {{ row.createdAt || '—' }}</div>

          <div class="m-card-actions">
            <button v-permission="PERMISSIONS.WAREHOUSE_EDIT" type="button" class="erp-btn" @click="openEdit(row)">
              <Pencil :size="15" />编辑
            </button>
            <button
              v-permission="PERMISSIONS.WAREHOUSE_REMOVE"
              type="button"
              class="erp-btn erp-btn--danger"
              @click="handleDelete(row)"
            >
              <Trash2 :size="15" />删除
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <ResponsiveDialog
      v-model="editOpen"
      :title="editMode === 'create' ? '新增仓库' : '编辑仓库'"
      width="500px"
      :confirm-text="editMode === 'create' ? '创建仓库' : '保存修改'"
      :loading="saving"
      @confirm="submitWarehouse"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="仓库名称" prop="name">
          <el-input v-model="form.name" maxlength="80" placeholder="如 上海主仓" />
        </el-form-item>
        <el-form-item label="仓库地址（选填）" prop="address">
          <el-input v-model="form.address" type="textarea" :rows="3" maxlength="255" show-word-limit placeholder="请输入仓库详细地址" />
        </el-form-item>
      </el-form>

      <div class="protect-banner">
        <ShieldAlert :size="16" />
        <span>已被库存或单据引用的仓库受删除保护限制，无法被物理删除。</span>
      </div>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.page-wrap { display: flex; flex-direction: column; gap: 18px; }
.page-head { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 14px; }
.page-head-main { display: flex; flex-direction: column; gap: 4px; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 0; font-size: 22px; font-weight: 700; color: var(--erp-text); }
.page-sub { margin: 0; font-size: 13px; color: var(--erp-text-2); }

.stat-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.stat-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; }
.stat-icon {
  width: 44px; height: 44px; border-radius: 12px; display: flex; align-items: center; justify-content: center; flex-shrink: 0;
}
.stat-icon--indigo { background: rgba(99, 102, 241, .12); color: #6366f1; }
.stat-icon--violet { background: rgba(124, 58, 237, .12); color: #7c3aed; }
.stat-icon--amber { background: rgba(245, 158, 11, .12); color: #f59e0b; }
.stat-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.stat-label { font-size: 12px; color: var(--erp-text-2); }
.stat-val { font-size: 22px; font-weight: 700; color: var(--erp-text); line-height: 1.2; }
.stat-val--sm { font-size: 16px; }
.stat-val small { font-size: 12px; font-weight: 500; color: var(--erp-text-2); }
.stat-hint { font-size: 12px; color: var(--erp-text-3); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 16px; }
.wh-name-cell { display: flex; align-items: center; gap: 8px; }
.wh-icon { color: var(--erp-primary); flex-shrink: 0; }
.wh-name { font-weight: 600; color: var(--erp-text); }
.text-muted { color: var(--erp-text-3); }
.row-actions { display: flex; align-items: center; gap: 6px; }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.m-addr { display: flex; align-items: flex-start; gap: 6px; margin-top: 10px; font-size: 13px; color: var(--erp-text-2); }
.m-addr svg { margin-top: 2px; flex-shrink: 0; color: var(--erp-text-3); }
.m-time { margin-top: 6px; font-size: 12px; color: var(--erp-text-3); }
.m-card-actions { display: flex; gap: 8px; margin-top: 12px; padding-top: 12px; border-top: 1px solid var(--erp-border); }
.m-card-actions .erp-btn { flex: 1; }

.protect-banner {
  display: flex; align-items: flex-start; gap: 8px; padding: 10px 12px; border-radius: 10px;
  background: rgba(245, 158, 11, .1); color: #d97706; font-size: 12px; line-height: 1.5;
}
.protect-banner svg { flex-shrink: 0; margin-top: 2px; }

@media (max-width: 767px) {
  .stat-grid { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
}
</style>
