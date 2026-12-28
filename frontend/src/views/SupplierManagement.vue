<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Building2,
  CheckCircle2,
  Mail,
  MapPin,
  Pencil,
  Phone,
  Plus,
  Power,
  RefreshCw,
  ShieldAlert,
  Trash2,
  User
} from 'lucide-vue-next'
import {
  createSupplier,
  deleteSupplier,
  fetchSuppliers,
  updateSupplier,
  type SupplierItem,
  type SupplierPayload
} from '@/api/supplier'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { ApiError } from '@/utils/request'

const loading = ref(false)
const list = ref<SupplierItem[]>([])
const total = ref(0)
const togglingId = ref<number | null>(null)

const query = reactive<{
  keyword: string
  status: number | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  status: '',
  page: 1,
  pageSize: 10
})

const kpiCards = computed(() => {
  const activeCount = list.value.filter((s) => s.status === 1).length
  const disabledCount = list.value.filter((s) => s.status !== 1).length
  return [
    {
      key: 'total',
      label: '供应商档案总数',
      value: String(total.value),
      hint: '当前筛选条件下供应商数量',
      icon: Building2,
      tone: 'indigo'
    },
    {
      key: 'active',
      label: '本页启用 / 禁用',
      value: `${activeCount} / ${disabledCount}`,
      hint: '仅启用状态出现在采购单供应商下拉中',
      icon: CheckCircle2,
      tone: 'emerald'
    },
    {
      key: 'protect',
      label: '删除引用保护',
      value: '强校验',
      hint: '存在未取消采购单引用的供应商禁止删除',
      icon: ShieldAlert,
      tone: 'amber'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (query.status !== '') {
    chips.push({ key: 'status', label: `状态：${query.status === 1 ? '启用' : '禁用'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'status') query.status = ''
  query.page = 1
  loadList()
}

function resetFilters() {
  query.keyword = ''
  query.status = ''
  query.page = 1
  loadList()
}

function searchList() {
  query.page = 1
  loadList()
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchSuppliers(query)
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

// --- 新增 / 编辑弹窗 ---
const editOpen = ref(false)
const editMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const saving = ref(false)
const formRef = ref<FormInstance>()

const form = reactive<{
  code: string
  name: string
  contactName: string
  phone: string
  email: string
  paymentTerms: string
  address: string
  status: number
  remark: string
}>({
  code: '',
  name: '',
  contactName: '',
  phone: '',
  email: '',
  paymentTerms: '',
  address: '',
  status: 1,
  remark: ''
})

const rules: FormRules = {
  code: [
    { required: true, message: '请输入供应商编码（如 SUP-006）', trigger: 'blur' },
    { max: 40, message: '编码不能超过 40 个字符', trigger: 'blur' }
  ],
  name: [
    { required: true, message: '请输入供应商名称', trigger: 'blur' },
    { max: 120, message: '名称不能超过 120 个字符', trigger: 'blur' }
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}

function openCreate() {
  editMode.value = 'create'
  editingId.value = null
  form.code = ''
  form.name = ''
  form.contactName = ''
  form.phone = ''
  form.email = ''
  form.paymentTerms = '月结30天'
  form.address = ''
  form.status = 1
  form.remark = ''
  editOpen.value = true
}

function openEdit(row: SupplierItem) {
  editMode.value = 'edit'
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.contactName = row.contactName ?? ''
  form.phone = row.phone ?? ''
  form.email = row.email ?? ''
  form.paymentTerms = row.paymentTerms ?? ''
  form.address = row.address ?? ''
  form.status = row.status ?? 1
  form.remark = row.remark ?? ''
  editOpen.value = true
}

function buildPayload(): SupplierPayload {
  return {
    code: form.code.trim(),
    name: form.name.trim(),
    contactName: form.contactName.trim() || null,
    phone: form.phone.trim() || null,
    email: form.email.trim() || null,
    paymentTerms: form.paymentTerms.trim() || null,
    address: form.address.trim() || null,
    status: form.status,
    remark: form.remark.trim() || null
  }
}

async function handleSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = buildPayload()
    if (editMode.value === 'create') {
      await createSupplier(payload)
      ElMessage.success('供应商档案已新增')
    } else if (editingId.value != null) {
      await updateSupplier(editingId.value, payload)
      ElMessage.success('供应商档案已更新')
    }
    editOpen.value = false
    await loadList()
  } finally {
    saving.value = false
  }
}

async function handleToggleStatus(row: SupplierItem) {
  const nextStatus = row.status === 1 ? 0 : 1
  const actionLabel = nextStatus === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(`确认${actionLabel}供应商「${row.name}」吗？`, `${actionLabel}供应商`, {
      confirmButtonText: `确认${actionLabel}`,
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  togglingId.value = row.id
  try {
    await updateSupplier(row.id, {
      code: row.code,
      name: row.name,
      contactName: row.contactName ?? null,
      phone: row.phone ?? null,
      email: row.email ?? null,
      address: row.address ?? null,
      paymentTerms: row.paymentTerms ?? null,
      status: nextStatus,
      remark: row.remark ?? null
    })
    ElMessage.success(`已${actionLabel}供应商「${row.name}」`)
    await loadList()
  } finally {
    togglingId.value = null
  }
}

async function handleDelete(row: SupplierItem) {
  try {
    await ElMessageBox.confirm(
      `确认删除供应商「${row.name}（${row.code}）」吗？若存在未取消采购单引用，系统将拒绝删除。`,
      '删除供应商',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteSupplier(row.id)
    ElMessage.success('供应商已删除')
    await loadList()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40910) {
      ElMessage.warning('该供应商存在未取消采购单引用，禁止删除，建议改为禁用状态')
    }
  }
}

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增供应商',
    icon: Plus,
    type: 'primary',
    permission: 'supplier:add',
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

onMounted(() => {
  loadList()
})
</script>

<template>
  <div class="partner-page">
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
        v-model="query.keyword"
        placeholder="搜索编码 / 名称 / 联系人 / 电话"
        title="筛选供应商"
        :chips="filterChips"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <el-select
            v-model="query.status"
            placeholder="档案状态"
            clearable
            :style="{ width: mobile ? '100%' : '150px' }"
          >
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </template>
        <template #extra>
          <button
            v-permission="'supplier:add'"
            type="button"
            class="erp-btn erp-btn--primary"
            @click="openCreate"
          >
            <Plus :size="16" />
            <span>新增供应商</span>
          </button>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        empty-text="暂无供应商档案"
        @change="loadList"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe>
            <el-table-column prop="code" label="供应商编码" width="130" fixed="left">
              <template #default="{ row }">
                <span class="mono-no">{{ row.code }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="供应商名称" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <strong class="partner-name">{{ row.name }}</strong>
              </template>
            </el-table-column>
            <el-table-column label="联系人 / 电话" min-width="175">
              <template #default="{ row }">
                <div class="contact-cell">
                  <span>{{ row.contactName || '-' }}</span>
                  <span v-if="row.phone" class="text-muted">{{ row.phone }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="paymentTerms" label="结算方式 / 账期" width="150" show-overflow-tooltip>
              <template #default="{ row }">{{ row.paymentTerms || '-' }}</template>
            </el-table-column>
            <el-table-column prop="email" label="邮箱" min-width="170" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.email || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="address" label="联系地址" min-width="190" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.address || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="220" fixed="right">
              <template #default="{ row }">
                <div class="row-actions">
                  <button
                    v-permission="'supplier:edit'"
                    type="button"
                    class="erp-btn erp-btn--ghost erp-btn--sm"
                    @click="openEdit(row)"
                  >
                    <Pencil :size="14" />
                    <span>编辑</span>
                  </button>
                  <button
                    v-permission="'supplier:edit'"
                    type="button"
                    class="erp-btn erp-btn--ghost erp-btn--sm"
                    :disabled="togglingId === row.id"
                    @click="handleToggleStatus(row)"
                  >
                    <Power :size="14" />
                    <span>{{ row.status === 1 ? '禁用' : '启用' }}</span>
                  </button>
                  <button
                    v-permission="'supplier:remove'"
                    type="button"
                    class="erp-btn erp-btn--danger erp-btn--sm"
                    @click="handleDelete(row)"
                  >
                    <Trash2 :size="14" />
                    <span>删除</span>
                  </button>
                </div>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div>
              <div class="partner-name">{{ row.name }}</div>
              <div class="mono-no m-code">{{ row.code }}</div>
            </div>
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </div>
          <div class="m-info-list">
            <div v-if="row.contactName || row.phone" class="m-info-item">
              <User :size="14" />
              <span>{{ row.contactName || '-' }}</span>
              <template v-if="row.phone">
                <Phone :size="13" />
                <span>{{ row.phone }}</span>
              </template>
            </div>
            <div v-if="row.email" class="m-info-item">
              <Mail :size="14" />
              <span>{{ row.email }}</span>
            </div>
            <div v-if="row.address" class="m-info-item">
              <MapPin :size="14" />
              <span>{{ row.address }}</span>
            </div>
            <div v-if="row.paymentTerms" class="m-terms">结算方式：{{ row.paymentTerms }}</div>
          </div>
          <div class="m-card-actions">
            <button
              v-permission="'supplier:edit'"
              type="button"
              class="erp-btn erp-btn--ghost erp-tap"
              @click="openEdit(row)"
            >
              <Pencil :size="15" />
              <span>编辑</span>
            </button>
            <button
              v-permission="'supplier:edit'"
              type="button"
              class="erp-btn erp-btn--ghost erp-tap"
              :disabled="togglingId === row.id"
              @click="handleToggleStatus(row)"
            >
              <Power :size="15" />
              <span>{{ row.status === 1 ? '禁用' : '启用' }}</span>
            </button>
            <button
              v-permission="'supplier:remove'"
              type="button"
              class="erp-btn erp-btn--danger erp-tap"
              @click="handleDelete(row)"
            >
              <Trash2 :size="15" />
              <span>删除</span>
            </button>
          </div>
        </template>
      </ResponsiveDataView>
    </div>

    <MobileBottomActionBar :actions="bottomActions" :show-on-desktop="false" />

    <!-- 新增 / 编辑弹窗 -->
    <ResponsiveDialog
      v-model="editOpen"
      :title="editMode === 'create' ? '新增供应商档案' : '编辑供应商档案'"
      width="640px"
      confirm-text="保存"
      :loading="saving"
      @confirm="handleSubmit"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid-2">
          <el-form-item label="供应商编码" prop="code">
            <el-input v-model="form.code" placeholder="如 SUP-006" maxlength="40" />
          </el-form-item>
          <el-form-item label="供应商名称" prop="name">
            <el-input v-model="form.name" placeholder="请输入供应商全称" maxlength="120" />
          </el-form-item>
          <el-form-item label="联系人" prop="contactName">
            <el-input v-model="form.contactName" placeholder="联系人姓名" maxlength="60" />
          </el-form-item>
          <el-form-item label="联系电话" prop="phone">
            <el-input v-model="form.phone" placeholder="手机或座机号" maxlength="40" />
          </el-form-item>
          <el-form-item label="电子邮箱" prop="email">
            <el-input v-model="form.email" placeholder="name@company.com" maxlength="120" />
          </el-form-item>
          <el-form-item label="结算方式 / 账期" prop="paymentTerms">
            <el-input v-model="form.paymentTerms" placeholder="如：月结30天、款到发货" maxlength="80" />
          </el-form-item>
        </div>

        <el-form-item label="联系地址" prop="address">
          <el-input v-model="form.address" placeholder="详细办公或工厂地址" maxlength="255" />
        </el-form-item>

        <el-form-item label="档案状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="主营品类、开票或合作说明（选填）"
          />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.partner-page { display: flex; flex-direction: column; gap: 16px; }
.kpi-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 14px; }
.kpi-card { display: flex; align-items: center; gap: 14px; padding: 16px 18px; }
.kpi-icon {
  width: 44px; height: 44px; border-radius: 12px; flex-shrink: 0;
  display: flex; align-items: center; justify-content: center;
}
.kpi-icon--indigo { background: rgba(99, 102, 241, .12); color: #6366f1; }
.kpi-icon--emerald { background: rgba(16, 185, 129, .12); color: #10b981; }
.kpi-icon--amber { background: rgba(245, 158, 11, .12); color: #d97706; }
.kpi-body { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.kpi-label { font-size: 12px; color: var(--erp-text-2); }
.kpi-value { font-size: 22px; font-weight: 700; color: var(--erp-text); line-height: 1.2; }
.kpi-hint { font-size: 12px; color: var(--erp-text-3); }

.panel { padding: 18px; display: flex; flex-direction: column; gap: 16px; }
.mono-no { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-weight: 600; color: var(--erp-text-2); }
.partner-name { font-weight: 600; color: var(--erp-text); }
.contact-cell { display: flex; flex-direction: column; gap: 2px; }
.text-muted { color: var(--erp-text-3); font-size: 12px; }
.row-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }

.m-card-head { display: flex; align-items: flex-start; justify-content: space-between; gap: 10px; }
.m-code { font-size: 12px; margin-top: 2px; }
.m-info-list { display: flex; flex-direction: column; gap: 6px; margin-top: 10px; font-size: 13px; color: var(--erp-text-2); }
.m-info-item { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.m-info-item svg { color: var(--erp-text-3); flex-shrink: 0; }
.m-terms { font-size: 12px; color: var(--erp-text-3); }
.m-card-actions {
  display: flex; gap: 8px; margin-top: 12px; padding-top: 12px;
  border-top: 1px solid var(--erp-border);
}
.m-card-actions .erp-btn { flex: 1; }

.form-grid-2 { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; }

@media (max-width: 767px) {
  .kpi-grid, .form-grid-2 { grid-template-columns: 1fr; }
  .panel { padding: 14px; }
}
</style>
