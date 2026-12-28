<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  CheckCircle2,
  Crown,
  Mail,
  MapPin,
  Pencil,
  Phone,
  Plus,
  Power,
  RefreshCw,
  Trash2,
  User,
  Users
} from 'lucide-vue-next'
import {
  createCustomer,
  deleteCustomer,
  fetchCustomers,
  updateCustomer,
  type CustomerItem,
  type CustomerLevel,
  type CustomerPayload
} from '@/api/customer'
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
const list = ref<CustomerItem[]>([])
const total = ref(0)
const togglingId = ref<number | null>(null)

const query = reactive<{
  keyword: string
  level: CustomerLevel | ''
  status: number | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  level: '',
  status: '',
  page: 1,
  pageSize: 10
})

const LEVEL_MAP: Record<CustomerLevel, { label: string; tagType: 'warning' | 'primary' | 'info' }> = {
  VIP: { label: 'VIP 客户', tagType: 'warning' },
  WHOLESALE: { label: '批发客户', tagType: 'primary' },
  NORMAL: { label: '普通客户', tagType: 'info' }
}

const kpiCards = computed(() => {
  const vipOrWholesale = list.value.filter((c) => c.level === 'VIP' || c.level === 'WHOLESALE').length
  const activeCount = list.value.filter((c) => c.status === 1).length
  return [
    {
      key: 'total',
      label: '客户档案总数',
      value: String(total.value),
      hint: '当前筛选条件下客户数量',
      icon: Users,
      tone: 'indigo'
    },
    {
      key: 'vip',
      label: '本页 VIP / 批发客户',
      value: String(vipOrWholesale),
      hint: '重点合作与批量采购渠道客户',
      icon: Crown,
      tone: 'amber'
    },
    {
      key: 'active',
      label: '本页启用客户',
      value: String(activeCount),
      hint: '启用客户可直接用于销售单下拉选择',
      icon: CheckCircle2,
      tone: 'emerald'
    }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (query.level) {
    chips.push({ key: 'level', label: `等级：${LEVEL_MAP[query.level].label}` })
  }
  if (query.status !== '') {
    chips.push({ key: 'status', label: `状态：${query.status === 1 ? '启用' : '禁用'}` })
  }
  return chips
})

function removeChip(key: string) {
  if (key === 'level') query.level = ''
  else if (key === 'status') query.status = ''
  query.page = 1
  loadList()
}

function resetFilters() {
  query.keyword = ''
  query.level = ''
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
    const res = await fetchCustomers(query)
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
  level: CustomerLevel
  contactName: string
  phone: string
  email: string
  paymentTerms: string
  shippingAddress: string
  status: number
  remark: string
}>({
  code: '',
  name: '',
  level: 'NORMAL',
  contactName: '',
  phone: '',
  email: '',
  paymentTerms: '',
  shippingAddress: '',
  status: 1,
  remark: ''
})

const rules: FormRules = {
  code: [
    { required: true, message: '请输入客户编码（如 CUS-004）', trigger: 'blur' },
    { max: 40, message: '编码不能超过 40 个字符', trigger: 'blur' }
  ],
  name: [
    { required: true, message: '请输入客户名称', trigger: 'blur' },
    { max: 120, message: '名称不能超过 120 个字符', trigger: 'blur' }
  ],
  level: [{ required: true, message: '请选择客户等级', trigger: 'change' }],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }]
}

function openCreate() {
  editMode.value = 'create'
  editingId.value = null
  form.code = ''
  form.name = ''
  form.level = 'NORMAL'
  form.contactName = ''
  form.phone = ''
  form.email = ''
  form.paymentTerms = '款到发货'
  form.shippingAddress = ''
  form.status = 1
  form.remark = ''
  editOpen.value = true
}

function openEdit(row: CustomerItem) {
  editMode.value = 'edit'
  editingId.value = row.id
  form.code = row.code
  form.name = row.name
  form.level = row.level ?? 'NORMAL'
  form.contactName = row.contactName ?? ''
  form.phone = row.phone ?? ''
  form.email = row.email ?? ''
  form.paymentTerms = row.paymentTerms ?? ''
  form.shippingAddress = row.shippingAddress ?? ''
  form.status = row.status ?? 1
  form.remark = row.remark ?? ''
  editOpen.value = true
}

function buildPayload(): CustomerPayload {
  return {
    code: form.code.trim(),
    name: form.name.trim(),
    level: form.level,
    contactName: form.contactName.trim() || null,
    phone: form.phone.trim() || null,
    email: form.email.trim() || null,
    paymentTerms: form.paymentTerms.trim() || null,
    shippingAddress: form.shippingAddress.trim() || null,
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
      await createCustomer(payload)
      ElMessage.success('客户档案已新增')
    } else if (editingId.value != null) {
      await updateCustomer(editingId.value, payload)
      ElMessage.success('客户档案已更新')
    }
    editOpen.value = false
    await loadList()
  } finally {
    saving.value = false
  }
}

async function handleToggleStatus(row: CustomerItem) {
  const nextStatus = row.status === 1 ? 0 : 1
  const actionLabel = nextStatus === 1 ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(`确认${actionLabel}客户「${row.name}」吗？`, `${actionLabel}客户`, {
      confirmButtonText: `确认${actionLabel}`,
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  togglingId.value = row.id
  try {
    await updateCustomer(row.id, {
      code: row.code,
      name: row.name,
      level: row.level ?? 'NORMAL',
      contactName: row.contactName ?? null,
      phone: row.phone ?? null,
      email: row.email ?? null,
      shippingAddress: row.shippingAddress ?? null,
      paymentTerms: row.paymentTerms ?? null,
      status: nextStatus,
      remark: row.remark ?? null
    })
    ElMessage.success(`已${actionLabel}客户「${row.name}」`)
    await loadList()
  } finally {
    togglingId.value = null
  }
}

async function handleDelete(row: CustomerItem) {
  try {
    await ElMessageBox.confirm(
      `确认删除客户「${row.name}（${row.code}）」吗？若存在未取消销售单引用，系统将拒绝删除。`,
      '删除客户',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deleteCustomer(row.id)
    ElMessage.success('客户已删除')
    await loadList()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40910) {
      ElMessage.warning('该客户存在未取消销售单引用，禁止删除，建议改为禁用状态')
    }
  }
}

const bottomActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新增客户',
    icon: Plus,
    type: 'primary',
    permission: 'customer:add',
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
        placeholder="搜索编码 / 客户名称 / 联系人 / 电话"
        title="筛选客户"
        :chips="filterChips"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <el-select
            v-model="query.level"
            placeholder="客户等级"
            clearable
            :style="{ width: mobile ? '100%' : '150px' }"
          >
            <el-option label="VIP 客户" value="VIP" />
            <el-option label="批发客户" value="WHOLESALE" />
            <el-option label="普通客户" value="NORMAL" />
          </el-select>
          <el-select
            v-model="query.status"
            placeholder="档案状态"
            clearable
            :style="{ width: mobile ? '100%' : '140px' }"
          >
            <el-option label="启用" :value="1" />
            <el-option label="禁用" :value="0" />
          </el-select>
        </template>
        <template #extra>
          <button
            v-permission="'customer:add'"
            type="button"
            class="erp-btn erp-btn--primary"
            @click="openCreate"
          >
            <Plus :size="16" />
            <span>新增客户</span>
          </button>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        empty-text="暂无客户档案"
        @change="loadList"
      >
        <template #table="{ data }">
          <el-table :data="data" border stripe>
            <el-table-column prop="code" label="客户编码" width="125" fixed="left">
              <template #default="{ row }">
                <span class="mono-no">{{ row.code }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="name" label="客户名称" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <strong class="partner-name">{{ row.name }}</strong>
              </template>
            </el-table-column>
            <el-table-column label="客户等级" width="110" align="center">
              <template #default="{ row }">
                <el-tag :type="LEVEL_MAP[row.level as CustomerLevel]?.tagType ?? 'info'" size="small">
                  {{ LEVEL_MAP[row.level as CustomerLevel]?.label ?? row.level }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="联系人 / 电话" min-width="170">
              <template #default="{ row }">
                <div class="contact-cell">
                  <span>{{ row.contactName || '-' }}</span>
                  <span v-if="row.phone" class="text-muted">{{ row.phone }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="paymentTerms" label="结算方式" width="145" show-overflow-tooltip>
              <template #default="{ row }">{{ row.paymentTerms || '-' }}</template>
            </el-table-column>
            <el-table-column prop="shippingAddress" label="收货地址" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="text-muted">{{ row.shippingAddress || '-' }}</span>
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
                    v-permission="'customer:edit'"
                    type="button"
                    class="erp-btn erp-btn--ghost erp-btn--sm"
                    @click="openEdit(row)"
                  >
                    <Pencil :size="14" />
                    <span>编辑</span>
                  </button>
                  <button
                    v-permission="'customer:edit'"
                    type="button"
                    class="erp-btn erp-btn--ghost erp-btn--sm"
                    :disabled="togglingId === row.id"
                    @click="handleToggleStatus(row)"
                  >
                    <Power :size="14" />
                    <span>{{ row.status === 1 ? '禁用' : '启用' }}</span>
                  </button>
                  <button
                    v-permission="'customer:remove'"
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
            <div class="m-tags">
              <el-tag :type="LEVEL_MAP[row.level as CustomerLevel]?.tagType ?? 'info'" size="small">
                {{ LEVEL_MAP[row.level as CustomerLevel]?.label ?? row.level }}
              </el-tag>
              <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                {{ row.status === 1 ? '启用' : '禁用' }}
              </el-tag>
            </div>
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
            <div v-if="row.shippingAddress" class="m-info-item">
              <MapPin :size="14" />
              <span>{{ row.shippingAddress }}</span>
            </div>
            <div v-if="row.paymentTerms" class="m-terms">结算方式：{{ row.paymentTerms }}</div>
          </div>
          <div class="m-card-actions">
            <button
              v-permission="'customer:edit'"
              type="button"
              class="erp-btn erp-btn--ghost erp-tap"
              @click="openEdit(row)"
            >
              <Pencil :size="15" />
              <span>编辑</span>
            </button>
            <button
              v-permission="'customer:edit'"
              type="button"
              class="erp-btn erp-btn--ghost erp-tap"
              :disabled="togglingId === row.id"
              @click="handleToggleStatus(row)"
            >
              <Power :size="15" />
              <span>{{ row.status === 1 ? '禁用' : '启用' }}</span>
            </button>
            <button
              v-permission="'customer:remove'"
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
      :title="editMode === 'create' ? '新增客户档案' : '编辑客户档案'"
      width="640px"
      confirm-text="保存"
      :loading="saving"
      @confirm="handleSubmit"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid-2">
          <el-form-item label="客户编码" prop="code">
            <el-input v-model="form.code" placeholder="如 CUS-004" maxlength="40" />
          </el-form-item>
          <el-form-item label="客户名称" prop="name">
            <el-input v-model="form.name" placeholder="请输入客户全称" maxlength="120" />
          </el-form-item>
          <el-form-item label="客户等级" prop="level">
            <el-select v-model="form.level" class="w-full">
              <el-option label="普通客户" value="NORMAL" />
              <el-option label="VIP 客户" value="VIP" />
              <el-option label="批发客户" value="WHOLESALE" />
            </el-select>
          </el-form-item>
          <el-form-item label="结算方式 / 账期" prop="paymentTerms">
            <el-input v-model="form.paymentTerms" placeholder="如：月结30天、款到发货" maxlength="80" />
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
          <el-form-item label="档案状态" prop="status">
            <el-radio-group v-model="form.status">
              <el-radio :value="1">启用</el-radio>
              <el-radio :value="0">禁用</el-radio>
            </el-radio-group>
          </el-form-item>
        </div>

        <el-form-item label="默认收货地址" prop="shippingAddress">
          <el-input v-model="form.shippingAddress" placeholder="详细收货地址" maxlength="255" />
        </el-form-item>

        <el-form-item label="备注" prop="remark">
          <el-input
            v-model="form.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            show-word-limit
            placeholder="渠道属性、开票或物流偏好说明（选填）"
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
.kpi-icon--amber { background: rgba(245, 158, 11, .12); color: #d97706; }
.kpi-icon--emerald { background: rgba(16, 185, 129, .12); color: #10b981; }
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
.m-tags { display: flex; gap: 6px; flex-wrap: wrap; justify-content: flex-end; }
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
