<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  Briefcase,
  Eye,
  FolderKanban,
  Link2,
  Pencil,
  Plus,
  RefreshCw,
  ShieldAlert,
  Trash2,
  TrendingUp,
  UserPlus,
  Users
} from 'lucide-vue-next'
import {
  createErpLink,
  createPmpProject,
  createStakeholder,
  deleteErpLink,
  deletePmpProject,
  deleteStakeholder,
  fetchErpLinks,
  fetchPmpProjectDetail,
  fetchPmpProjects,
  fetchStakeholders,
  updatePmpProject,
  updateStakeholder
} from '@/api/pmp'
import { fetchCustomerOptions, type CustomerOption } from '@/api/customer'
import { listUsers, type SystemUser } from '@/api/system'
import { fetchPurchases, type PurchaseOrder } from '@/api/purchase'
import { fetchAssemblyOrders, type AssemblyOrder } from '@/api/assembly'
import { fetchSales, type SalesOrder } from '@/api/sales'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import StakeholderMatrix, { type QuadrantKey } from '@/components/pmp/StakeholderMatrix.vue'
import {
  ENGAGEMENT_MAP,
  ERP_LINK_TYPE_MAP,
  formatMoney,
  PMP_HEALTH_MAP,
  PMP_PHASE_MAP,
  toNum,
  type EngagementLevel,
  type ErpLinkType,
  type PmpErpLink,
  type PmpHealth,
  type PmpPhase,
  type PmpProject,
  type PmpProjectDetail,
  type PmpProjectPayload,
  type PmpProjectSummary,
  type PmpStakeholder,
  type PmpStakeholderPayload,
  type PowerInterestLevel
} from '@/types/pmp'

const router = useRouter()

// 列表与汇总
const loading = ref(false)
const list = ref<PmpProject[]>([])
const total = ref(0)
const summary = ref<PmpProjectSummary | null>(null)

const query = reactive<{
  keyword: string
  phase: PmpPhase | ''
  health: PmpHealth | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  phase: '',
  health: '',
  page: 1,
  pageSize: 10
})

// 下拉基础数据
const customers = ref<CustomerOption[]>([])
const users = ref<SystemUser[]>([])

const customerNameMap = computed<Record<number, string>>(() => {
  const m: Record<number, string> = {}
  for (const c of customers.value) m[c.id] = c.name
  return m
})

const userNameMap = computed<Record<number, string>>(() => {
  const m: Record<number, string> = {}
  for (const u of users.value) m[u.id] = u.displayName || u.username
  return m
})

const kpiCards = computed(() => {
  const s = summary.value
  const totalProjects = s?.totalProjects ?? total.value
  const executing = s?.executingCount ?? list.value.filter((p) => p.phase === 'EXECUTING').length
  const green = s?.greenCount ?? list.value.filter((p) => p.health === 'GREEN').length
  const yellow = s?.yellowCount ?? list.value.filter((p) => p.health === 'YELLOW').length
  const red = s?.redCount ?? list.value.filter((p) => p.health === 'RED').length
  const totalBac =
    s?.totalBudgetBac ?? list.value.reduce((acc, p) => acc + toNum(p.budgetBac), 0)
  return [
    { key: 'total', label: '项目组合总数', value: String(totalProjects), hint: `执行中 ${executing} 个`, tone: 'indigo' },
    { key: 'green', label: '健康绿灯', value: String(green), hint: '进度与成本可控', tone: 'emerald' },
    { key: 'warn', label: '黄灯 / 红灯预警', value: `${yellow} / ${red}`, hint: '需重点纠偏关注', tone: 'amber' },
    { key: 'bac', label: '总完工预算 (BAC)', value: formatMoney(totalBac), hint: '组合预算基线总额', tone: 'sky' }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (query.phase) chips.push({ key: 'phase', label: `阶段：${PMP_PHASE_MAP[query.phase].label}` })
  if (query.health) chips.push({ key: 'health', label: `健康：${PMP_HEALTH_MAP[query.health].label}` })
  return chips
})

function clearChip(key: string) {
  if (key === 'phase') query.phase = ''
  if (key === 'health') query.health = ''
  query.page = 1
  loadProjects()
}

function resetQuery() {
  query.keyword = ''
  query.phase = ''
  query.health = ''
  query.page = 1
  loadProjects()
}

async function loadProjects() {
  loading.value = true
  try {
    const res = await fetchPmpProjects(query)
    list.value = res.list ?? []
    total.value = res.total ?? 0
    summary.value = res.summary ?? null
  } finally {
    loading.value = false
  }
}

async function loadLookups() {
  const [cRes, uRes] = await Promise.allSettled([
    fetchCustomerOptions(),
    listUsers({ page: 1, pageSize: 100 })
  ])
  if (cRes.status === 'fulfilled') customers.value = cRes.value ?? []
  if (uRes.status === 'fulfilled') users.value = uRes.value?.list ?? []
}

// ============================================================================
// 新建 / 编辑项目
// ============================================================================
const formVisible = ref(false)
const formSaving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const form = reactive<PmpProjectPayload>({
  code: '',
  name: '',
  customerId: null,
  pmUserId: null,
  sponsorName: '',
  charterSummary: '',
  scopeStatement: '',
  phase: 'INITIATING',
  health: 'GREEN',
  plannedStartDate: '',
  plannedEndDate: '',
  actualStartDate: '',
  actualEndDate: '',
  budgetBac: 100000,
  progressPct: 0
})

const formRules: FormRules = {
  code: [{ required: true, message: '请输入项目编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入项目名称', trigger: 'blur' }],
  phase: [{ required: true, message: '请选择过程组阶段', trigger: 'change' }],
  health: [{ required: true, message: '请选择健康状态', trigger: 'change' }]
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    code: `PRJ-${new Date().getFullYear()}-${String(Math.floor(Math.random() * 900 + 100))}`,
    name: '',
    customerId: null,
    pmUserId: users.value[0]?.id ?? null,
    sponsorName: '',
    charterSummary: '',
    scopeStatement: '',
    phase: 'INITIATING' as PmpPhase,
    health: 'GREEN' as PmpHealth,
    plannedStartDate: new Date().toISOString().slice(0, 10),
    plannedEndDate: '',
    actualStartDate: '',
    actualEndDate: '',
    budgetBac: 100000,
    progressPct: 0
  })
  formVisible.value = true
}

function openEdit(row: PmpProject) {
  editingId.value = row.id
  Object.assign(form, {
    code: row.code,
    name: row.name,
    customerId: row.customerId ?? null,
    pmUserId: row.pmUserId ?? null,
    sponsorName: row.sponsorName ?? '',
    charterSummary: row.charterSummary ?? '',
    scopeStatement: row.scopeStatement ?? '',
    phase: row.phase,
    health: row.health,
    plannedStartDate: row.plannedStartDate ?? '',
    plannedEndDate: row.plannedEndDate ?? '',
    actualStartDate: row.actualStartDate ?? '',
    actualEndDate: row.actualEndDate ?? '',
    budgetBac: toNum(row.budgetBac),
    progressPct: toNum(row.progressPct)
  })
  formVisible.value = true
}

async function submitProject() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  formSaving.value = true
  try {
    const payload: PmpProjectPayload = {
      ...form,
      plannedStartDate: form.plannedStartDate || null,
      plannedEndDate: form.plannedEndDate || null,
      actualStartDate: form.actualStartDate || null,
      actualEndDate: form.actualEndDate || null
    }
    if (editingId.value) {
      await updatePmpProject(editingId.value, payload)
      ElMessage.success('项目已更新')
    } else {
      await createPmpProject(payload)
      ElMessage.success('项目立项成功')
    }
    formVisible.value = false
    await loadProjects()
  } finally {
    formSaving.value = false
  }
}

async function handleDelete(row: PmpProject) {
  await ElMessageBox.confirm(
    `确定删除项目「${row.code} ${row.name}」？其关联的任务、干系人、风险等数据将一并清理。`,
    '删除确认',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  )
  await deletePmpProject(row.id)
  ElMessage.success('项目已删除')
  await loadProjects()
}

// ============================================================================
// 项目详情（章程 + 干系人四象限 + ERP 单据联动）
// ============================================================================
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailTab = ref<'charter' | 'stakeholders' | 'erp'>('charter')
const activeProject = ref<PmpProjectDetail | null>(null)

const stakeholders = ref<PmpStakeholder[]>([])
const selectedQuadrant = ref<QuadrantKey | null>(null)

const erpLinks = ref<PmpErpLink[]>([])
const erpLinkFilter = ref<ErpLinkType | ''>('')
const inboundPurchaseTotal = ref(0)

const filteredStakeholders = computed(() => {
  if (!selectedQuadrant.value) return stakeholders.value
  return stakeholders.value.filter((s) => {
    if (selectedQuadrant.value === 'manageClosely') return s.powerLevel === 'HIGH' && s.interestLevel === 'HIGH'
    if (selectedQuadrant.value === 'keepSatisfied') return s.powerLevel === 'HIGH' && s.interestLevel === 'LOW'
    if (selectedQuadrant.value === 'keepInformed') return s.powerLevel === 'LOW' && s.interestLevel === 'HIGH'
    return s.powerLevel === 'LOW' && s.interestLevel === 'LOW'
  })
})

async function openDetail(row: PmpProject, tab: 'charter' | 'stakeholders' | 'erp' = 'charter') {
  detailTab.value = tab
  detailVisible.value = true
  detailLoading.value = true
  selectedQuadrant.value = null
  erpLinkFilter.value = ''
  try {
    const [detailRes, shRes, linkRes] = await Promise.all([
      fetchPmpProjectDetail(row.id),
      fetchStakeholders(row.id),
      fetchErpLinks(row.id)
    ])
    activeProject.value = detailRes
    stakeholders.value = Array.isArray(shRes) ? shRes : (shRes?.list ?? [])
    if (Array.isArray(linkRes)) {
      erpLinks.value = linkRes
      inboundPurchaseTotal.value = 0
    } else {
      erpLinks.value = linkRes?.list ?? []
      inboundPurchaseTotal.value = toNum(linkRes?.inboundPurchaseTotal)
    }
  } finally {
    detailLoading.value = false
  }
}

async function reloadStakeholders() {
  if (!activeProject.value) return
  const res = await fetchStakeholders(activeProject.value.id)
  stakeholders.value = Array.isArray(res) ? res : (res?.list ?? [])
}

async function reloadErpLinks() {
  if (!activeProject.value) return
  const res = await fetchErpLinks(activeProject.value.id, erpLinkFilter.value)
  if (Array.isArray(res)) {
    erpLinks.value = res
    inboundPurchaseTotal.value = 0
  } else {
    erpLinks.value = res?.list ?? []
    inboundPurchaseTotal.value = toNum(res?.inboundPurchaseTotal)
  }
}

// 干系人弹窗
const shVisible = ref(false)
const shSaving = ref(false)
const editingShId = ref<number | null>(null)
const shFormRef = ref<FormInstance>()
const shForm = reactive<PmpStakeholderPayload>({
  name: '',
  roleTitle: '',
  organization: '',
  powerLevel: 'HIGH',
  interestLevel: 'HIGH',
  engagementLevel: 'SUPPORTIVE',
  communicationPlan: '',
  contactInfo: ''
})

const shRules: FormRules = {
  name: [{ required: true, message: '请输入干系人姓名', trigger: 'blur' }]
}

function openCreateStakeholder() {
  editingShId.value = null
  Object.assign(shForm, {
    name: '',
    roleTitle: '',
    organization: '',
    powerLevel: 'HIGH' as PowerInterestLevel,
    interestLevel: 'HIGH' as PowerInterestLevel,
    engagementLevel: 'SUPPORTIVE' as EngagementLevel,
    communicationPlan: '',
    contactInfo: ''
  })
  shVisible.value = true
}

function openEditStakeholder(s: PmpStakeholder) {
  editingShId.value = s.id
  Object.assign(shForm, {
    name: s.name,
    roleTitle: s.roleTitle ?? '',
    organization: s.organization ?? '',
    powerLevel: s.powerLevel,
    interestLevel: s.interestLevel,
    engagementLevel: s.engagementLevel,
    communicationPlan: s.communicationPlan ?? '',
    contactInfo: s.contactInfo ?? ''
  })
  shVisible.value = true
}

async function submitStakeholder() {
  if (!activeProject.value) return
  const valid = await shFormRef.value?.validate().catch(() => false)
  if (!valid) return
  shSaving.value = true
  try {
    if (editingShId.value) {
      await updateStakeholder(editingShId.value, shForm)
      ElMessage.success('干系人已更新')
    } else {
      await createStakeholder(activeProject.value.id, shForm)
      ElMessage.success('干系人已添加')
    }
    shVisible.value = false
    await reloadStakeholders()
  } finally {
    shSaving.value = false
  }
}

async function handleDeleteStakeholder(s: PmpStakeholder) {
  await ElMessageBox.confirm(`确定移除干系人「${s.name}」？`, '确认', { type: 'warning' })
  await deleteStakeholder(s.id)
  ElMessage.success('已移除干系人')
  await reloadStakeholders()
}

// ERP 单据关联弹窗
const linkVisible = ref(false)
const linkSaving = ref(false)
const linkOrdersLoading = ref(false)
const linkForm = reactive<{
  linkType: ErpLinkType
  refOrderId: number | null
  remark: string
}>({
  linkType: 'PURCHASE',
  refOrderId: null,
  remark: ''
})

interface OrderOption {
  id: number
  label: string
}
const orderOptions = ref<OrderOption[]>([])

async function loadOrderOptions(type: ErpLinkType) {
  linkOrdersLoading.value = true
  orderOptions.value = []
  linkForm.refOrderId = null
  try {
    if (type === 'PURCHASE') {
      const r = await fetchPurchases({ page: 1, pageSize: 50 })
      orderOptions.value = (r.list ?? []).map((o: PurchaseOrder) => ({
        id: o.id,
        label: `${o.orderNo} · ${o.supplier} · ${formatMoney(o.totalAmount)} (${o.status})`
      }))
    } else if (type === 'ASSEMBLY') {
      const r = await fetchAssemblyOrders({ page: 1, pageSize: 50 })
      orderOptions.value = (r.list ?? []).map((o: AssemblyOrder) => ({
        id: o.id,
        label: `${o.orderNo} · ${o.productName} × ${o.quantity} (${o.status})`
      }))
    } else {
      const r = await fetchSales({ page: 1, pageSize: 50 })
      orderOptions.value = (r.list ?? []).map((o: SalesOrder) => ({
        id: o.id,
        label: `${o.orderNo} · ${o.customerName} · ${formatMoney(o.totalAmount)} (${o.status})`
      }))
    }
  } catch {
    orderOptions.value = []
  } finally {
    linkOrdersLoading.value = false
  }
}

function openCreateLink() {
  linkForm.linkType = 'PURCHASE'
  linkForm.refOrderId = null
  linkForm.remark = ''
  linkVisible.value = true
  loadOrderOptions('PURCHASE')
}

async function submitErpLink() {
  if (!activeProject.value || !linkForm.refOrderId) {
    ElMessage.warning('请选择要关联的 ERP 单据')
    return
  }
  linkSaving.value = true
  try {
    await createErpLink(activeProject.value.id, {
      linkType: linkForm.linkType,
      refOrderId: linkForm.refOrderId,
      remark: linkForm.remark || null
    })
    ElMessage.success('ERP 单据关联成功')
    linkVisible.value = false
    await reloadErpLinks()
  } finally {
    linkSaving.value = false
  }
}

async function handleDeleteLink(item: PmpErpLink) {
  await ElMessageBox.confirm(`确定解除关联单据「${item.refOrderNo}」？`, '确认', { type: 'warning' })
  await deleteErpLink(item.id)
  ElMessage.success('已解除关联')
  await reloadErpLinks()
}

const mobileActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '立项新建',
    icon: Plus,
    type: 'primary',
    permission: 'pmp:project:add',
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: loadProjects
  }
])

onMounted(() => {
  loadLookups()
  loadProjects()
})
</script>

<template>
  <div class="space-y-4">
    <!-- 顶部标题 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="flex items-center gap-2 text-lg font-semibold text-slate-900">
          <Briefcase class="h-5 w-5 text-indigo-600" />
          项目组合与立项管理
        </h2>
        <p class="mt-0.5 text-xs text-slate-500">
          PMP 启动与整合管理：立项章程、干系人权力/利益四象限、ERP 采购/组装/销售单据联动
        </p>
      </div>
      <div class="hidden items-center gap-2 sm:flex">
        <el-button :icon="RefreshCw" @click="loadProjects">刷新</el-button>
        <el-button v-permission="'pmp:project:add'" type="primary" :icon="Plus" @click="openCreate">
          立项新建项目
        </el-button>
      </div>
    </div>

    <!-- KPI 组合卡 -->
    <div class="grid grid-cols-2 gap-3 lg:grid-cols-4">
      <div
        v-for="card in kpiCards"
        :key="card.key"
        class="rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm"
      >
        <div class="text-xs font-medium text-slate-500">{{ card.label }}</div>
        <div class="mt-1.5 text-xl font-bold text-slate-900">{{ card.value }}</div>
        <div class="mt-1 text-[11px] text-slate-400">{{ card.hint }}</div>
      </div>
    </div>

    <!-- 筛选栏 -->
    <MobileFilterBar
      v-model="query.keyword"
      placeholder="搜索项目编码或名称"
      :chips="filterChips"
      @search="() => { query.page = 1; loadProjects() }"
      @confirm="() => { query.page = 1; loadProjects() }"
      @reset="resetQuery"
      @remove-chip="clearChip"
    >
      <template #filters>
        <el-select v-model="query.phase" clearable placeholder="过程组阶段" style="width: 150px">
          <el-option
            v-for="(meta, key) in PMP_PHASE_MAP"
            :key="key"
            :label="meta.label"
            :value="key"
          />
        </el-select>
        <el-select v-model="query.health" clearable placeholder="健康状态" style="width: 150px">
          <el-option
            v-for="(meta, key) in PMP_HEALTH_MAP"
            :key="key"
            :label="meta.label"
            :value="key"
          />
        </el-select>
      </template>
    </MobileFilterBar>

    <!-- 数据列表 -->
    <ResponsiveDataView
      :data="list"
      :loading="loading"
      :total="total"
      v-model:page="query.page"
      v-model:page-size="query.pageSize"
      @change="loadProjects"
    >
      <template #table="{ data }">
        <el-table :data="data" border stripe row-key="id">
          <el-table-column prop="code" label="项目编码" width="136" fixed="left">
            <template #default="{ row }">
              <span class="font-mono text-xs font-semibold text-indigo-700">{{ row.code }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="name" label="项目名称" min-width="200">
            <template #default="{ row }">
              <div class="font-medium text-slate-900">{{ row.name }}</div>
              <div class="text-xs text-slate-400">
                客户：{{ row.customerName || (row.customerId ? customerNameMap[row.customerId] : '内部项目') }}
                · PM：{{ row.pmUserName || (row.pmUserId ? userNameMap[row.pmUserId] : '-') }}
              </div>
            </template>
          </el-table-column>
          <el-table-column label="过程组" width="96" align="center">
            <template #default="{ row }">
              <el-tag :type="PMP_PHASE_MAP[row.phase as PmpPhase]?.tagType || 'info'" size="small">
                {{ PMP_PHASE_MAP[row.phase as PmpPhase]?.label || row.phase }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="健康灯" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="PMP_HEALTH_MAP[row.health as PmpHealth]?.tagType || 'info'" size="small" effect="dark">
                {{ PMP_HEALTH_MAP[row.health as PmpHealth]?.label || row.health }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="完工预算 (BAC)" width="132" align="right">
            <template #default="{ row }">
              <span class="font-mono font-medium">{{ formatMoney(row.budgetBac) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="整体进度" width="140">
            <template #default="{ row }">
              <el-progress :percentage="Math.min(100, Math.round(toNum(row.progressPct)))" :stroke-width="8" />
            </template>
          </el-table-column>
          <el-table-column label="计划周期" width="185">
            <template #default="{ row }">
              <span class="text-xs text-slate-600">
                {{ row.plannedStartDate || '-' }} ~ {{ row.plannedEndDate || '-' }}
              </span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="270" fixed="right">
            <template #default="{ row }">
              <div class="flex flex-wrap items-center gap-1">
                <el-button size="small" link type="primary" :icon="Eye" @click="openDetail(row, 'charter')">
                  详情
                </el-button>
                <el-button size="small" link type="primary" :icon="Users" @click="openDetail(row, 'stakeholders')">
                  干系人
                </el-button>
                <el-button
                  size="small"
                  link
                  type="success"
                  :icon="FolderKanban"
                  @click="router.push({ path: '/pmp/tasks', query: { projectId: String(row.id) } })"
                >
                  任务
                </el-button>
                <el-button
                  size="small"
                  link
                  type="warning"
                  :icon="TrendingUp"
                  @click="router.push({ path: '/pmp/evm', query: { projectId: String(row.id) } })"
                >
                  EVM
                </el-button>
                <el-button
                  v-permission="'pmp:project:edit'"
                  size="small"
                  link
                  type="primary"
                  :icon="Pencil"
                  @click="openEdit(row)"
                >
                  编辑
                </el-button>
                <el-button
                  v-permission="'pmp:project:remove'"
                  size="small"
                  link
                  type="danger"
                  :icon="Trash2"
                  @click="handleDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <template #card="{ row }">
        <div class="space-y-2.5 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
          <div class="flex items-start justify-between gap-2">
            <div>
              <div class="font-mono text-xs font-semibold text-indigo-600">{{ row.code }}</div>
              <div class="mt-0.5 text-sm font-semibold text-slate-900">{{ row.name }}</div>
            </div>
            <el-tag :type="PMP_HEALTH_MAP[row.health as PmpHealth]?.tagType || 'info'" size="small" effect="dark">
              {{ PMP_HEALTH_MAP[row.health as PmpHealth]?.label || row.health }}
            </el-tag>
          </div>
          <div class="flex flex-wrap items-center gap-2 text-xs text-slate-500">
            <el-tag :type="PMP_PHASE_MAP[row.phase as PmpPhase]?.tagType || 'info'" size="small">
              {{ PMP_PHASE_MAP[row.phase as PmpPhase]?.label || row.phase }}
            </el-tag>
            <span>BAC：{{ formatMoney(row.budgetBac) }}</span>
            <span>周期：{{ row.plannedStartDate || '-' }} ~ {{ row.plannedEndDate || '-' }}</span>
          </div>
          <el-progress :percentage="Math.min(100, Math.round(toNum(row.progressPct)))" :stroke-width="8" />
          <div class="flex flex-wrap items-center justify-end gap-1.5 border-t border-slate-100 pt-2">
            <el-button size="small" @click="openDetail(row, 'charter')">章程/详情</el-button>
            <el-button size="small" @click="openDetail(row, 'stakeholders')">四象限</el-button>
            <el-button
              size="small"
              type="primary"
              plain
              @click="router.push({ path: '/pmp/tasks', query: { projectId: String(row.id) } })"
            >
              任务
            </el-button>
            <el-button v-permission="'pmp:project:edit'" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button v-permission="'pmp:project:remove'" size="small" type="danger" plain @click="handleDelete(row)">
              删除
            </el-button>
          </div>
        </div>
      </template>
    </ResponsiveDataView>

    <!-- 新建/编辑项目弹窗 -->
    <ResponsiveDialog
      v-model="formVisible"
      :title="editingId ? '编辑项目与章程' : '立项新建项目'"
      width="680px"
      :loading="formSaving"
      @confirm="submitProject"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="项目编码" prop="code">
            <el-input v-model="form.code" placeholder="如 PRJ-2026-003" />
          </el-form-item>
          <el-form-item label="项目名称" prop="name">
            <el-input v-model="form.name" placeholder="请输入项目名称" />
          </el-form-item>
          <el-form-item label="关联客户（可选）">
            <el-select v-model="form.customerId" clearable filterable placeholder="选择客户" class="w-full">
              <el-option v-for="c in customers" :key="c.id" :label="`${c.code} · ${c.name}`" :value="c.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="项目经理 (PM)">
            <el-select v-model="form.pmUserId" clearable filterable placeholder="选择项目经理" class="w-full">
              <el-option v-for="u in users" :key="u.id" :label="u.displayName || u.username" :value="u.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="项目发起人 (Sponsor)">
            <el-input v-model="form.sponsorName" placeholder="如 曹雨生" />
          </el-form-item>
          <el-form-item label="完工预算 BAC (元)">
            <el-input-number v-model="form.budgetBac" :min="0" :step="5000" :precision="2" class="!w-full" />
          </el-form-item>
          <el-form-item label="过程组阶段" prop="phase">
            <el-select v-model="form.phase" class="w-full">
              <el-option v-for="(meta, key) in PMP_PHASE_MAP" :key="key" :label="meta.label" :value="key" />
            </el-select>
          </el-form-item>
          <el-form-item label="健康灯" prop="health">
            <el-select v-model="form.health" class="w-full">
              <el-option v-for="(meta, key) in PMP_HEALTH_MAP" :key="key" :label="meta.label" :value="key" />
            </el-select>
          </el-form-item>
          <el-form-item label="计划开始日期">
            <el-date-picker v-model="form.plannedStartDate" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
          <el-form-item label="计划结束日期">
            <el-date-picker v-model="form.plannedEndDate" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
        </div>
        <el-form-item label="立项章程摘要 (Project Charter)">
          <el-input v-model="form.charterSummary" type="textarea" :rows="2" placeholder="商业论证、项目目标、成功标准..." />
        </el-form-item>
        <el-form-item label="范围说明书 (Scope Statement)">
          <el-input v-model="form.scopeStatement" type="textarea" :rows="3" placeholder="可交付成果、范围边界与验收标准..." />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 项目详情弹窗（章程 / 干系人四象限 / ERP联动） -->
    <ResponsiveDialog
      v-model="detailVisible"
      :title="activeProject ? `${activeProject.code} · ${activeProject.name}` : '项目详情'"
      width="920px"
      :show-footer="false"
    >
      <div v-loading="detailLoading">
        <el-tabs v-model="detailTab">
          <!-- Tab 1: 立项章程与 EVM 摘要 -->
          <el-tab-pane label="立项章程与概览" name="charter">
            <div v-if="activeProject" class="space-y-4">
              <div class="grid grid-cols-2 gap-3 sm:grid-cols-4">
                <div class="rounded-lg border border-slate-200 bg-slate-50 p-3">
                  <div class="text-xs text-slate-500">完工预算 (BAC)</div>
                  <div class="mt-1 font-mono text-base font-bold text-slate-900">
                    {{ formatMoney(activeProject.budgetBac) }}
                  </div>
                </div>
                <div class="rounded-lg border border-slate-200 bg-slate-50 p-3">
                  <div class="text-xs text-slate-500">整体进度</div>
                  <div class="mt-1 text-base font-bold text-indigo-600">
                    {{ toNum(activeProject.progressPct) }}%
                  </div>
                </div>
                <div class="rounded-lg border border-slate-200 bg-slate-50 p-3">
                  <div class="text-xs text-slate-500">实时 SPI</div>
                  <div
                    class="mt-1 font-mono text-base font-bold"
                    :class="toNum(activeProject.evmSummary?.spi, 1) >= 1 ? 'text-emerald-600' : 'text-rose-600'"
                  >
                    {{ toNum(activeProject.evmSummary?.spi, 1).toFixed(2) }}
                  </div>
                </div>
                <div class="rounded-lg border border-slate-200 bg-slate-50 p-3">
                  <div class="text-xs text-slate-500">实时 CPI</div>
                  <div
                    class="mt-1 font-mono text-base font-bold"
                    :class="toNum(activeProject.evmSummary?.cpi, 1) >= 1 ? 'text-emerald-600' : 'text-rose-600'"
                  >
                    {{ toNum(activeProject.evmSummary?.cpi, 1).toFixed(2) }}
                  </div>
                </div>
              </div>

              <el-descriptions :column="2" border size="small">
                <el-descriptions-item label="发起人">{{ activeProject.sponsorName || '-' }}</el-descriptions-item>
                <el-descriptions-item label="项目经理">
                  {{ activeProject.pmUserName || (activeProject.pmUserId ? userNameMap[activeProject.pmUserId] : '-') }}
                </el-descriptions-item>
                <el-descriptions-item label="计划日期">
                  {{ activeProject.plannedStartDate || '-' }} ~ {{ activeProject.plannedEndDate || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="实际日期">
                  {{ activeProject.actualStartDate || '-' }} ~ {{ activeProject.actualEndDate || '-' }}
                </el-descriptions-item>
                <el-descriptions-item label="立项章程" :span="2">
                  <div class="whitespace-pre-wrap text-slate-700">{{ activeProject.charterSummary || '未填写' }}</div>
                </el-descriptions-item>
                <el-descriptions-item label="范围说明书" :span="2">
                  <div class="whitespace-pre-wrap text-slate-700">{{ activeProject.scopeStatement || '未填写' }}</div>
                </el-descriptions-item>
              </el-descriptions>

              <div class="flex flex-wrap gap-2">
                <el-button
                  size="small"
                  type="primary"
                  plain
                  :icon="FolderKanban"
                  @click="router.push({ path: '/pmp/tasks', query: { projectId: String(activeProject.id) } })"
                >
                  前往任务与甘特图
                </el-button>
                <el-button
                  size="small"
                  type="warning"
                  plain
                  :icon="TrendingUp"
                  @click="router.push({ path: '/pmp/evm', query: { projectId: String(activeProject.id) } })"
                >
                  前往 EVM 挣值监控
                </el-button>
                <el-button
                  size="small"
                  type="danger"
                  plain
                  :icon="ShieldAlert"
                  @click="router.push({ path: '/pmp/raid', query: { projectId: String(activeProject.id) } })"
                >
                  前往 RAID 风险与变更
                </el-button>
              </div>
            </div>
          </el-tab-pane>

          <!-- Tab 2: 干系人登记册 + 四象限矩阵 -->
          <el-tab-pane :label="`干系人矩阵 (${stakeholders.length})`" name="stakeholders">
            <div class="space-y-4">
              <div class="flex justify-end">
                <el-button
                  v-permission="'pmp:project:edit'"
                  size="small"
                  type="primary"
                  :icon="UserPlus"
                  @click="openCreateStakeholder"
                >
                  新增干系人
                </el-button>
              </div>

              <StakeholderMatrix
                :stakeholders="stakeholders"
                :selected-quadrant="selectedQuadrant"
                @select-quadrant="(k) => (selectedQuadrant = k)"
                @select-stakeholder="openEditStakeholder"
              />

              <el-table :data="filteredStakeholders" border stripe size="small">
                <el-table-column prop="name" label="姓名" width="110" />
                <el-table-column prop="roleTitle" label="角色/头衔" width="120" />
                <el-table-column prop="organization" label="组织/部门" width="130" />
                <el-table-column label="权力 / 利益" width="110" align="center">
                  <template #default="{ row }">
                    <span>{{ row.powerLevel === 'HIGH' ? '高权' : '低权' }} / {{ row.interestLevel === 'HIGH' ? '高利' : '低利' }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="参与度" width="90" align="center">
                  <template #default="{ row }">
                    <el-tag :type="ENGAGEMENT_MAP[row.engagementLevel as EngagementLevel]?.tagType || 'info'" size="small">
                      {{ ENGAGEMENT_MAP[row.engagementLevel as EngagementLevel]?.label || row.engagementLevel }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="communicationPlan" label="沟通策略" min-width="140" />
                <el-table-column label="操作" width="110" align="center">
                  <template #default="{ row }">
                    <el-button v-permission="'pmp:project:edit'" link type="primary" size="small" @click="openEditStakeholder(row)">
                      编辑
                    </el-button>
                    <el-button v-permission="'pmp:project:edit'" link type="danger" size="small" @click="handleDeleteStakeholder(row)">
                      删除
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>

          <!-- Tab 3: ERP 单据联动 -->
          <el-tab-pane :label="`ERP 单据联动 (${erpLinks.length})`" name="erp">
            <div class="space-y-3">
              <div class="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-amber-200 bg-amber-50/70 px-3 py-2.5 text-xs">
                <div class="text-amber-900">
                  已入库采购单自动汇总计入项目实际成本 (AC)：
                  <span class="font-mono text-sm font-bold">{{ formatMoney(inboundPurchaseTotal) }}</span>
                </div>
                <div class="flex items-center gap-2">
                  <el-select
                    v-model="erpLinkFilter"
                    clearable
                    size="small"
                    placeholder="按单据类型"
                    style="width: 120px"
                    @change="reloadErpLinks"
                  >
                    <el-option v-for="(meta, k) in ERP_LINK_TYPE_MAP" :key="k" :label="meta.label" :value="k" />
                  </el-select>
                  <el-button
                    v-permission="'pmp:project:edit'"
                    size="small"
                    type="primary"
                    :icon="Link2"
                    @click="openCreateLink"
                  >
                    关联 ERP 单据
                  </el-button>
                </div>
              </div>

              <el-table :data="erpLinks" border stripe size="small">
                <el-table-column label="类型" width="90" align="center">
                  <template #default="{ row }">
                    <el-tag :type="ERP_LINK_TYPE_MAP[row.linkType as ErpLinkType]?.tagType || 'info'" size="small">
                      {{ ERP_LINK_TYPE_MAP[row.linkType as ErpLinkType]?.label || row.linkType }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="refOrderNo" label="关联单号" width="160" />
                <el-table-column label="实时状态" width="100" align="center">
                  <template #default="{ row }">
                    <el-tag size="small" type="info">{{ row.liveStatus || '-' }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="关联/实时金额" width="140" align="right">
                  <template #default="{ row }">
                    <span class="font-mono">{{ formatMoney(row.liveAmount ?? row.amount) }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="140" />
                <el-table-column label="操作" width="80" align="center">
                  <template #default="{ row }">
                    <el-button v-permission="'pmp:project:edit'" link type="danger" size="small" @click="handleDeleteLink(row)">
                      解绑
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-tab-pane>
        </el-tabs>
      </div>
    </ResponsiveDialog>

    <!-- 干系人新建/编辑弹窗 -->
    <ResponsiveDialog
      v-model="shVisible"
      :title="editingShId ? '编辑干系人' : '新增干系人'"
      width="540px"
      :loading="shSaving"
      @confirm="submitStakeholder"
    >
      <el-form ref="shFormRef" :model="shForm" :rules="shRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="姓名" prop="name">
            <el-input v-model="shForm.name" placeholder="干系人姓名" />
          </el-form-item>
          <el-form-item label="角色/头衔">
            <el-input v-model="shForm.roleTitle" placeholder="如 客户负责人 / 采购经理" />
          </el-form-item>
          <el-form-item label="所属组织">
            <el-input v-model="shForm.organization" placeholder="公司或部门" />
          </el-form-item>
          <el-form-item label="联系方式">
            <el-input v-model="shForm.contactInfo" placeholder="手机号/邮箱" />
          </el-form-item>
          <el-form-item label="权力等级 (Power)">
            <el-radio-group v-model="shForm.powerLevel">
              <el-radio-button value="HIGH">高权力</el-radio-button>
              <el-radio-button value="LOW">低权力</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="利益等级 (Interest)">
            <el-radio-group v-model="shForm.interestLevel">
              <el-radio-button value="HIGH">高利益</el-radio-button>
              <el-radio-button value="LOW">低利益</el-radio-button>
            </el-radio-group>
          </el-form-item>
        </div>
        <el-form-item label="当前参与度">
          <el-select v-model="shForm.engagementLevel" class="w-full">
            <el-option v-for="(meta, k) in ENGAGEMENT_MAP" :key="k" :label="meta.label" :value="k" />
          </el-select>
        </el-form-item>
        <el-form-item label="沟通计划与策略">
          <el-input v-model="shForm.communicationPlan" type="textarea" :rows="2" placeholder="如：每周五发送进度周报、里程碑当面评审" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 关联 ERP 单据弹窗 -->
    <ResponsiveDialog
      v-model="linkVisible"
      title="关联 ERP 业务单据"
      width="520px"
      :loading="linkSaving"
      @confirm="submitErpLink"
    >
      <el-form label-position="top">
        <el-form-item label="单据类型">
          <el-radio-group v-model="linkForm.linkType" @change="() => loadOrderOptions(linkForm.linkType)">
            <el-radio-button value="PURCHASE">采购单</el-radio-button>
            <el-radio-button value="ASSEMBLY">组装单</el-radio-button>
            <el-radio-button value="SALE">销售单</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="选择 ERP 单据">
          <el-select
            v-model="linkForm.refOrderId"
            filterable
            :loading="linkOrdersLoading"
            placeholder="请选择要绑定的单据"
            class="w-full"
          >
            <el-option v-for="o in orderOptions" :key="o.id" :label="o.label" :value="o.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联备注">
          <el-input v-model="linkForm.remark" placeholder="如：二批舵机补货采购单" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <MobileBottomActionBar :actions="mobileActions" :show-on-desktop="false" />
  </div>
</template>
