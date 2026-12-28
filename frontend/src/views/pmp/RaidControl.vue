<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  AlertTriangle,
  CheckCircle2,
  FileDiff,
  Pencil,
  Plus,
  RefreshCw,
  Send,
  ShieldAlert,
  Trash2
} from 'lucide-vue-next'
import {
  createChangeRequest,
  createProjectIssue,
  createProjectRisk,
  deleteProjectIssue,
  deleteProjectRisk,
  fetchChangeRequests,
  fetchPmpProjects,
  fetchPmpTasks,
  fetchProjectIssues,
  fetchProjectRisks,
  fetchRiskMatrix,
  reviewChangeRequest,
  updateChangeRequest,
  updateProjectIssue,
  updateProjectRisk
} from '@/api/pmp'
import { listUsers, type SystemUser } from '@/api/system'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import RiskHeatMatrix from '@/components/pmp/RiskHeatMatrix.vue'
import {
  CHANGE_STATUS_MAP,
  formatMoney,
  getRiskLevel,
  ISSUE_SEVERITY_MAP,
  ISSUE_STATUS_MAP,
  RISK_CATEGORY_MAP,
  RISK_STATUS_MAP,
  RISK_STRATEGY_MAP,
  toNum,
  type ChangeRequestStatus,
  type IssueSeverity,
  type IssueStatus,
  type PmpChangePayload,
  type PmpChangeRequest,
  type PmpChangeReviewPayload,
  type PmpIssue,
  type PmpIssuePayload,
  type PmpProject,
  type PmpRisk,
  type PmpRiskPayload,
  type PmpTask,
  type RiskCategory,
  type RiskMatrixCell,
  type RiskResponseStrategy,
  type RiskStatus
} from '@/types/pmp'

const route = useRoute()

const projects = ref<PmpProject[]>([])
const users = ref<SystemUser[]>([])
const projectTasks = ref<PmpTask[]>([])
const projectId = ref<number | ''>('')
const activeTab = ref<'risks' | 'issues' | 'changes'>('risks')

const userNameMap = computed<Record<number, string>>(() => {
  const m: Record<number, string> = {}
  for (const u of users.value) m[u.id] = u.displayName || u.username
  return m
})

function flattenTasks(nodes: PmpTask[], out: PmpTask[] = []): PmpTask[] {
  for (const t of nodes) {
    out.push(t)
    if (t.children?.length) flattenTasks(t.children, out)
  }
  return out
}

// ============================================================================
// Tab 1: 风险登记册 & 5x5 热力矩阵
// ============================================================================
const riskLoading = ref(false)
const risks = ref<PmpRisk[]>([])
const riskTotal = ref(0)
const matrixCells = ref<RiskMatrixCell[]>([])

const riskQuery = reactive<{
  keyword: string
  category: RiskCategory | ''
  status: RiskStatus | ''
  probability: number | ''
  impact: number | ''
  minScore: number | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  category: '',
  status: '',
  probability: '',
  impact: '',
  minScore: '',
  page: 1,
  pageSize: 10
})

const riskChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (riskQuery.category) chips.push({ key: 'category', label: `类别：${RISK_CATEGORY_MAP[riskQuery.category].label}` })
  if (riskQuery.status) chips.push({ key: 'status', label: `状态：${RISK_STATUS_MAP[riskQuery.status].label}` })
  if (riskQuery.probability !== '' && riskQuery.impact !== '') {
    chips.push({ key: 'matrix', label: `矩阵坐标：P${riskQuery.probability}×I${riskQuery.impact}` })
  }
  if (riskQuery.minScore !== '') chips.push({ key: 'minScore', label: `分值 ≥ ${riskQuery.minScore}` })
  return chips
})

function clearRiskChip(key: string) {
  if (key === 'category') riskQuery.category = ''
  if (key === 'status') riskQuery.status = ''
  if (key === 'matrix') {
    riskQuery.probability = ''
    riskQuery.impact = ''
  }
  if (key === 'minScore') riskQuery.minScore = ''
  riskQuery.page = 1
  loadRisks()
}

function resetRiskQuery() {
  riskQuery.keyword = ''
  riskQuery.category = ''
  riskQuery.status = ''
  riskQuery.probability = ''
  riskQuery.impact = ''
  riskQuery.minScore = ''
  riskQuery.page = 1
  loadRisks()
}

function onSelectMatrixCell(payload: { probability: number | ''; impact: number | '' }) {
  riskQuery.probability = payload.probability
  riskQuery.impact = payload.impact
  riskQuery.page = 1
  loadRisks()
}

const displayRisks = computed(() => {
  const kw = riskQuery.keyword.trim().toLowerCase()
  if (!kw) return risks.value
  return risks.value.filter(
    (r) => r.title.toLowerCase().includes(kw) || r.code.toLowerCase().includes(kw)
  )
})

async function loadRisks() {
  if (!projectId.value) return
  riskLoading.value = true
  try {
    const [listRes, matRes] = await Promise.all([
      fetchProjectRisks(projectId.value, {
        category: riskQuery.category,
        status: riskQuery.status,
        probability: riskQuery.probability,
        impact: riskQuery.impact,
        minScore: riskQuery.minScore,
        page: riskQuery.page,
        pageSize: riskQuery.pageSize
      }),
      fetchRiskMatrix(projectId.value)
    ])
    risks.value = listRes.list ?? []
    riskTotal.value = listRes.total ?? 0
    matrixCells.value = matRes?.cells ?? []
  } finally {
    riskLoading.value = false
  }
}

const riskDialogVisible = ref(false)
const riskSaving = ref(false)
const editingRiskId = ref<number | null>(null)
const riskFormRef = ref<FormInstance>()
const riskForm = reactive<PmpRiskPayload>({
  code: '',
  title: '',
  category: 'TECHNICAL',
  probability: 3,
  impact: 3,
  responseStrategy: 'MITIGATE',
  mitigationPlan: '',
  contingencyPlan: '',
  ownerId: null,
  status: 'OPEN'
})
const riskRules: FormRules = {
  code: [{ required: true, message: '请输入风险编号', trigger: 'blur' }],
  title: [{ required: true, message: '请输入风险标题', trigger: 'blur' }]
}

const previewRiskScore = computed(() => riskForm.probability * riskForm.impact)

function openCreateRisk() {
  if (!projectId.value) return
  editingRiskId.value = null
  Object.assign(riskForm, {
    code: `RSK-${String(riskTotal.value + 1).padStart(3, '0')}`,
    title: '',
    category: 'TECHNICAL' as RiskCategory,
    probability: 3,
    impact: 3,
    responseStrategy: 'MITIGATE' as RiskResponseStrategy,
    mitigationPlan: '',
    contingencyPlan: '',
    ownerId: users.value[0]?.id ?? null,
    status: 'OPEN' as RiskStatus
  })
  riskDialogVisible.value = true
}

function openEditRisk(r: PmpRisk) {
  editingRiskId.value = r.id
  Object.assign(riskForm, {
    code: r.code,
    title: r.title,
    category: r.category,
    probability: r.probability,
    impact: r.impact,
    responseStrategy: r.responseStrategy,
    mitigationPlan: r.mitigationPlan ?? '',
    contingencyPlan: r.contingencyPlan ?? '',
    ownerId: r.ownerId ?? null,
    status: r.status
  })
  riskDialogVisible.value = true
}

async function submitRisk() {
  if (!projectId.value) return
  const valid = await riskFormRef.value?.validate().catch(() => false)
  if (!valid) return
  riskSaving.value = true
  try {
    if (editingRiskId.value) {
      await updateProjectRisk(editingRiskId.value, riskForm)
      ElMessage.success('风险已更新')
    } else {
      await createProjectRisk(projectId.value, riskForm)
      ElMessage.success('风险已登记')
    }
    riskDialogVisible.value = false
    await loadRisks()
  } finally {
    riskSaving.value = false
  }
}

async function handleDeleteRisk(r: PmpRisk) {
  await ElMessageBox.confirm(`确定删除风险「${r.code} ${r.title}」？`, '确认', { type: 'warning' })
  await deleteProjectRisk(r.id)
  ElMessage.success('风险已删除')
  await loadRisks()
}

// ============================================================================
// Tab 2: 问题日志（Issue Log）
// ============================================================================
const issueLoading = ref(false)
const issues = ref<PmpIssue[]>([])
const issueTotal = ref(0)

const issueQuery = reactive<{
  keyword: string
  severity: IssueSeverity | ''
  status: IssueStatus | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  severity: '',
  status: '',
  page: 1,
  pageSize: 10
})

const issueChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (issueQuery.severity) chips.push({ key: 'severity', label: `严重度：${ISSUE_SEVERITY_MAP[issueQuery.severity].label}` })
  if (issueQuery.status) chips.push({ key: 'status', label: `状态：${ISSUE_STATUS_MAP[issueQuery.status].label}` })
  return chips
})

function clearIssueChip(key: string) {
  if (key === 'severity') issueQuery.severity = ''
  if (key === 'status') issueQuery.status = ''
  issueQuery.page = 1
  loadIssues()
}

function resetIssueQuery() {
  issueQuery.keyword = ''
  issueQuery.severity = ''
  issueQuery.status = ''
  issueQuery.page = 1
  loadIssues()
}

const displayIssues = computed(() => {
  const kw = issueQuery.keyword.trim().toLowerCase()
  if (!kw) return issues.value
  return issues.value.filter(
    (i) => i.title.toLowerCase().includes(kw) || i.code.toLowerCase().includes(kw)
  )
})

async function loadIssues() {
  if (!projectId.value) return
  issueLoading.value = true
  try {
    const res = await fetchProjectIssues(projectId.value, {
      severity: issueQuery.severity,
      status: issueQuery.status,
      page: issueQuery.page,
      pageSize: issueQuery.pageSize
    })
    issues.value = res.list ?? []
    issueTotal.value = res.total ?? 0
  } finally {
    issueLoading.value = false
  }
}

const issueDialogVisible = ref(false)
const issueSaving = ref(false)
const editingIssueId = ref<number | null>(null)
const issueFormRef = ref<FormInstance>()
const issueForm = reactive<PmpIssuePayload>({
  taskId: null,
  code: '',
  title: '',
  severity: 'MEDIUM',
  ownerId: null,
  dueDate: '',
  rootCause: '',
  resolution: '',
  status: 'OPEN'
})
const issueRules: FormRules = {
  code: [{ required: true, message: '请输入问题编号', trigger: 'blur' }],
  title: [{ required: true, message: '请输入问题标题', trigger: 'blur' }]
}

function openCreateIssue() {
  if (!projectId.value) return
  editingIssueId.value = null
  Object.assign(issueForm, {
    taskId: null,
    code: `ISS-${String(issueTotal.value + 1).padStart(3, '0')}`,
    title: '',
    severity: 'MEDIUM' as IssueSeverity,
    ownerId: users.value[0]?.id ?? null,
    dueDate: new Date(Date.now() + 3 * 86400000).toISOString().slice(0, 10),
    rootCause: '',
    resolution: '',
    status: 'OPEN' as IssueStatus
  })
  issueDialogVisible.value = true
}

function openEditIssue(i: PmpIssue) {
  editingIssueId.value = i.id
  Object.assign(issueForm, {
    taskId: i.taskId ?? null,
    code: i.code,
    title: i.title,
    severity: i.severity,
    ownerId: i.ownerId ?? null,
    dueDate: i.dueDate ?? '',
    rootCause: i.rootCause ?? '',
    resolution: i.resolution ?? '',
    status: i.status
  })
  issueDialogVisible.value = true
}

async function submitIssue() {
  if (!projectId.value) return
  const valid = await issueFormRef.value?.validate().catch(() => false)
  if (!valid) return
  issueSaving.value = true
  try {
    const payload: PmpIssuePayload = {
      ...issueForm,
      dueDate: issueForm.dueDate || null
    }
    if (editingIssueId.value) {
      await updateProjectIssue(editingIssueId.value, payload)
      ElMessage.success('问题日志已更新')
    } else {
      await createProjectIssue(projectId.value, payload)
      ElMessage.success('问题已登记')
    }
    issueDialogVisible.value = false
    await loadIssues()
  } finally {
    issueSaving.value = false
  }
}

async function handleDeleteIssue(i: PmpIssue) {
  await ElMessageBox.confirm(`确定删除问题「${i.code} ${i.title}」？`, '确认', { type: 'warning' })
  await deleteProjectIssue(i.id)
  ElMessage.success('问题已删除')
  await loadIssues()
}

// ============================================================================
// Tab 3: CCB 变更控制（Change Requests）
// ============================================================================
const changeLoading = ref(false)
const changes = ref<PmpChangeRequest[]>([])
const changeTotal = ref(0)

const changeQuery = reactive<{
  keyword: string
  status: ChangeRequestStatus | ''
  page: number
  pageSize: number
}>({
  keyword: '',
  status: '',
  page: 1,
  pageSize: 10
})

const changeChips = computed<FilterChip[]>(() =>
  changeQuery.status ? [{ key: 'status', label: `状态：${CHANGE_STATUS_MAP[changeQuery.status].label}` }] : []
)

function clearChangeChip() {
  changeQuery.status = ''
  changeQuery.page = 1
  loadChanges()
}

function resetChangeQuery() {
  changeQuery.keyword = ''
  changeQuery.status = ''
  changeQuery.page = 1
  loadChanges()
}

const displayChanges = computed(() => {
  const kw = changeQuery.keyword.trim().toLowerCase()
  if (!kw) return changes.value
  return changes.value.filter(
    (c) => c.title.toLowerCase().includes(kw) || c.crNo.toLowerCase().includes(kw)
  )
})

async function loadChanges() {
  if (!projectId.value) return
  changeLoading.value = true
  try {
    const res = await fetchChangeRequests(projectId.value, {
      status: changeQuery.status,
      page: changeQuery.page,
      pageSize: changeQuery.pageSize
    })
    changes.value = res.list ?? []
    changeTotal.value = res.total ?? 0
  } finally {
    changeLoading.value = false
  }
}

const changeDialogVisible = ref(false)
const changeSaving = ref(false)
const editingChangeId = ref<number | null>(null)
const changeFormRef = ref<FormInstance>()
const changeForm = reactive<PmpChangePayload>({
  title: '',
  reason: '',
  scopeImpact: '',
  scheduleImpactDays: 0,
  costImpactAmount: 0,
  submitNow: true
})
const changeRules: FormRules = {
  title: [{ required: true, message: '请输入变更标题', trigger: 'blur' }]
}

function openCreateChange() {
  if (!projectId.value) return
  editingChangeId.value = null
  Object.assign(changeForm, {
    title: '',
    reason: '',
    scopeImpact: '',
    scheduleImpactDays: 0,
    costImpactAmount: 0,
    submitNow: true
  })
  changeDialogVisible.value = true
}

function openEditChange(c: PmpChangeRequest) {
  editingChangeId.value = c.id
  Object.assign(changeForm, {
    title: c.title,
    reason: c.reason ?? '',
    scopeImpact: c.scopeImpact ?? '',
    scheduleImpactDays: c.scheduleImpactDays,
    costImpactAmount: toNum(c.costImpactAmount),
    submitNow: false
  })
  changeDialogVisible.value = true
}

async function submitChange() {
  if (!projectId.value) return
  const valid = await changeFormRef.value?.validate().catch(() => false)
  if (!valid) return
  changeSaving.value = true
  try {
    if (editingChangeId.value) {
      await updateChangeRequest(editingChangeId.value, {
        ...changeForm,
        status: changeForm.submitNow ? 'SUBMITTED' : 'DRAFT'
      })
      ElMessage.success(changeForm.submitNow ? '变更单已提交 CCB 审批' : '变更草稿已保存')
    } else {
      await createChangeRequest(projectId.value, changeForm)
      ElMessage.success(changeForm.submitNow ? '变更单已创建并提交审批' : '变更草稿已创建')
    }
    changeDialogVisible.value = false
    await loadChanges()
  } finally {
    changeSaving.value = false
  }
}

async function quickSubmitDraft(c: PmpChangeRequest) {
  await ElMessageBox.confirm(`确定将草稿变更单「${c.crNo} ${c.title}」提交至 CCB 审批？`, '提交确认', {
    type: 'info'
  })
  await updateChangeRequest(c.id, {
    title: c.title,
    reason: c.reason ?? '',
    scopeImpact: c.scopeImpact ?? '',
    scheduleImpactDays: c.scheduleImpactDays,
    costImpactAmount: toNum(c.costImpactAmount),
    status: 'SUBMITTED',
    submitNow: true
  })
  ElMessage.success('已提交 CCB 审批')
  await loadChanges()
}

// CCB 审批弹窗
const reviewDialogVisible = ref(false)
const reviewSaving = ref(false)
const reviewTarget = ref<PmpChangeRequest | null>(null)
const reviewForm = reactive<PmpChangeReviewPayload>({
  decision: 'APPROVED',
  approvalComment: '',
  applyCostToBac: true
})

function openReviewChange(c: PmpChangeRequest) {
  reviewTarget.value = c
  reviewForm.decision = 'APPROVED'
  reviewForm.approvalComment = ''
  reviewForm.applyCostToBac = toNum(c.costImpactAmount) !== 0
  reviewDialogVisible.value = true
}

async function submitReview() {
  if (!reviewTarget.value) return
  reviewSaving.value = true
  try {
    await reviewChangeRequest(reviewTarget.value.id, reviewForm)
    ElMessage.success(
      reviewForm.decision === 'APPROVED'
        ? reviewForm.applyCostToBac
          ? 'CCB 已批准，成本影响已同步追加至项目 BAC'
          : 'CCB 已批准变更'
        : 'CCB 已驳回该变更请求'
    )
    reviewDialogVisible.value = false
    await loadChanges()
  } finally {
    reviewSaving.value = false
  }
}

async function loadAllData() {
  if (!projectId.value) return
  await Promise.all([loadRisks(), loadIssues(), loadChanges(), loadTasksForSelect()])
}

async function loadTasksForSelect() {
  if (!projectId.value) return
  try {
    const res = await fetchPmpTasks(projectId.value, { view: 'FLAT' })
    projectTasks.value = flattenTasks(Array.isArray(res) ? res : (res?.list ?? []))
  } catch {
    projectTasks.value = []
  }
}

async function loadInit() {
  const [pRes, uRes] = await Promise.allSettled([
    fetchPmpProjects({ page: 1, pageSize: 100 }),
    listUsers({ page: 1, pageSize: 100 })
  ])
  if (pRes.status === 'fulfilled') {
    projects.value = pRes.value?.list ?? []
    const qPid = Number(route.query.projectId)
    if (qPid && projects.value.some((p) => p.id === qPid)) projectId.value = qPid
    else if (projects.value.length > 0 && !projectId.value) projectId.value = projects.value[0].id
  }
  if (uRes.status === 'fulfilled') users.value = uRes.value?.list ?? []
}

const mobileActions = computed<ActionItem[]>(() => {
  if (activeTab.value === 'risks') {
    return [
      { key: 'add-risk', label: '登记风险', icon: Plus, type: 'primary', permission: 'pmp:risk:manage', onClick: openCreateRisk },
      { key: 'refresh', label: '刷新', icon: RefreshCw, onClick: loadRisks }
    ]
  }
  if (activeTab.value === 'issues') {
    return [
      { key: 'add-issue', label: '登记问题', icon: Plus, type: 'primary', permission: 'pmp:issue:manage', onClick: openCreateIssue },
      { key: 'refresh', label: '刷新', icon: RefreshCw, onClick: loadIssues }
    ]
  }
  return [
    { key: 'add-change', label: '提交变更', icon: Plus, type: 'primary', permission: 'pmp:change:manage', onClick: openCreateChange },
    { key: 'refresh', label: '刷新', icon: RefreshCw, onClick: loadChanges }
  ]
})

watch(projectId, () => {
  riskQuery.page = 1
  issueQuery.page = 1
  changeQuery.page = 1
  loadAllData()
})

onMounted(async () => {
  await loadInit()
  if (projectId.value) await loadAllData()
})
</script>

<template>
  <div class="space-y-4">
    <!-- 顶部标题与项目选择 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="flex items-center gap-2 text-lg font-semibold text-slate-900">
          <ShieldAlert class="h-5 w-5 text-indigo-600" />
          风险、问题与 CCB 变更控制（RAID）
        </h2>
        <p class="mt-0.5 text-xs text-slate-500">
          5×5 风险热力矩阵交互筛选、问题根因闭环跟踪、CCB 变更请求审批与 BAC 基线联动
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <el-select v-model="projectId" filterable placeholder="选择项目" style="width: 240px">
          <el-option v-for="p in projects" :key="p.id" :label="`${p.code} · ${p.name}`" :value="p.id" />
        </el-select>
        <el-button class="hidden sm:inline-flex" :icon="RefreshCw" @click="loadAllData">刷新</el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" type="border-card" class="rounded-xl">
      <!-- ==================== Tab 1: 风险登记册 & 5x5 热力矩阵 ==================== -->
      <el-tab-pane name="risks">
        <template #label>
          <span class="inline-flex items-center gap-1.5">
            <AlertTriangle class="h-4 w-4 text-rose-500" /> 风险登记册 ({{ riskTotal }})
          </span>
        </template>

        <div class="space-y-4">
          <div class="grid grid-cols-1 gap-4 xl:grid-cols-12">
            <div class="xl:col-span-5">
              <RiskHeatMatrix
                :cells="matrixCells"
                :selected-probability="riskQuery.probability"
                :selected-impact="riskQuery.impact"
                @select-cell="onSelectMatrixCell"
              />
            </div>

            <div class="space-y-3 xl:col-span-7">
              <div class="flex items-center justify-between">
                <span class="text-sm font-semibold text-slate-800">风险台账列表</span>
                <el-button
                  v-permission="'pmp:risk:manage'"
                  class="hidden sm:inline-flex"
                  type="primary"
                  size="small"
                  :icon="Plus"
                  @click="openCreateRisk"
                >
                  登记新风险
                </el-button>
              </div>

              <MobileFilterBar
                v-model="riskQuery.keyword"
                placeholder="搜索风险编号或标题"
                :chips="riskChips"
                @search="loadRisks"
                @confirm="() => { riskQuery.page = 1; loadRisks() }"
                @reset="resetRiskQuery"
                @remove-chip="clearRiskChip"
              >
                <template #filters>
                  <el-select v-model="riskQuery.category" clearable placeholder="风险类别" style="width: 130px">
                    <el-option v-for="(meta, k) in RISK_CATEGORY_MAP" :key="k" :label="meta.label" :value="k" />
                  </el-select>
                  <el-select v-model="riskQuery.status" clearable placeholder="风险状态" style="width: 120px">
                    <el-option v-for="(meta, k) in RISK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
                  </el-select>
                  <el-select v-model="riskQuery.minScore" clearable placeholder="风险等级" style="width: 120px">
                    <el-option label="高危 (≥15)" :value="15" />
                    <el-option label="中高危 (≥6)" :value="6" />
                  </el-select>
                </template>
              </MobileFilterBar>

              <ResponsiveDataView
                :data="displayRisks"
                :loading="riskLoading"
                :total="riskTotal"
                v-model:page="riskQuery.page"
                v-model:page-size="riskQuery.pageSize"
                @change="loadRisks"
              >
                <template #table="{ data }">
                  <el-table :data="data" border stripe size="small" row-key="id">
                    <el-table-column prop="code" label="编号" width="90" />
                    <el-table-column prop="title" label="风险描述" min-width="180">
                      <template #default="{ row }">
                        <div class="font-medium text-slate-900">{{ row.title }}</div>
                        <div class="text-[11px] text-slate-500">
                          {{ RISK_CATEGORY_MAP[row.category as RiskCategory]?.label }} ·
                          应对：{{ RISK_STRATEGY_MAP[row.responseStrategy as RiskResponseStrategy]?.label }}
                        </div>
                      </template>
                    </el-table-column>
                    <el-table-column label="P×I 分值" width="95" align="center">
                      <template #default="{ row }">
                        <el-tag
                          size="small"
                          effect="dark"
                          :type="getRiskLevel(row.score) === 'HIGH' ? 'danger' : getRiskLevel(row.score) === 'MEDIUM' ? 'warning' : 'success'"
                        >
                          {{ row.probability }}×{{ row.impact }}={{ row.score }}
                        </el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column label="状态" width="88" align="center">
                      <template #default="{ row }">
                        <el-tag :type="RISK_STATUS_MAP[row.status as RiskStatus]?.tagType || 'info'" size="small">
                          {{ RISK_STATUS_MAP[row.status as RiskStatus]?.label }}
                        </el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column label="操作" width="110" align="center">
                      <template #default="{ row }">
                        <el-button v-permission="'pmp:risk:manage'" link type="primary" size="small" :icon="Pencil" @click="openEditRisk(row)">
                          编辑
                        </el-button>
                        <el-button v-permission="'pmp:risk:manage'" link type="danger" size="small" :icon="Trash2" @click="handleDeleteRisk(row)">
                          删除
                        </el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </template>

                <template #card="{ row }">
                  <div class="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
                    <div class="flex items-start justify-between gap-2">
                      <div>
                        <span class="font-mono text-xs text-slate-400">{{ row.code }}</span>
                        <div class="text-sm font-semibold text-slate-900">{{ row.title }}</div>
                      </div>
                      <el-tag
                        size="small"
                        effect="dark"
                        :type="getRiskLevel(row.score) === 'HIGH' ? 'danger' : getRiskLevel(row.score) === 'MEDIUM' ? 'warning' : 'success'"
                      >
                        分值 {{ row.score }}
                      </el-tag>
                    </div>
                    <div class="text-xs text-slate-500">
                      {{ RISK_CATEGORY_MAP[row.category as RiskCategory]?.label }} ·
                      {{ RISK_STRATEGY_MAP[row.responseStrategy as RiskResponseStrategy]?.label }} ·
                      {{ RISK_STATUS_MAP[row.status as RiskStatus]?.label }}
                    </div>
                    <div v-if="row.mitigationPlan" class="text-xs text-slate-600">减轻措施：{{ row.mitigationPlan }}</div>
                    <div class="flex justify-end gap-1.5 border-t border-slate-100 pt-2">
                      <el-button v-permission="'pmp:risk:manage'" size="small" @click="openEditRisk(row)">编辑</el-button>
                      <el-button v-permission="'pmp:risk:manage'" size="small" type="danger" plain @click="handleDeleteRisk(row)">
                        删除
                      </el-button>
                    </div>
                  </div>
                </template>
              </ResponsiveDataView>
            </div>
          </div>
        </div>
      </el-tab-pane>

      <!-- ==================== Tab 2: 问题日志 ==================== -->
      <el-tab-pane name="issues">
        <template #label>
          <span class="inline-flex items-center gap-1.5">
            <ShieldAlert class="h-4 w-4 text-amber-500" /> 问题日志 ({{ issueTotal }})
          </span>
        </template>

        <div class="space-y-3">
          <div class="flex justify-end">
            <el-button
              v-permission="'pmp:issue:manage'"
              class="hidden sm:inline-flex"
              type="primary"
              size="small"
              :icon="Plus"
              @click="openCreateIssue"
            >
              登记问题
            </el-button>
          </div>

          <MobileFilterBar
            v-model="issueQuery.keyword"
            placeholder="搜索问题编号或标题"
            :chips="issueChips"
            @search="loadIssues"
            @confirm="() => { issueQuery.page = 1; loadIssues() }"
            @reset="resetIssueQuery"
            @remove-chip="clearIssueChip"
          >
            <template #filters>
              <el-select v-model="issueQuery.severity" clearable placeholder="严重度" style="width: 120px">
                <el-option v-for="(meta, k) in ISSUE_SEVERITY_MAP" :key="k" :label="meta.label" :value="k" />
              </el-select>
              <el-select v-model="issueQuery.status" clearable placeholder="状态" style="width: 120px">
                <el-option v-for="(meta, k) in ISSUE_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
              </el-select>
            </template>
          </MobileFilterBar>

          <ResponsiveDataView
            :data="displayIssues"
            :loading="issueLoading"
            :total="issueTotal"
            v-model:page="issueQuery.page"
            v-model:page-size="issueQuery.pageSize"
            @change="loadIssues"
          >
            <template #table="{ data }">
              <el-table :data="data" border stripe row-key="id">
                <el-table-column prop="code" label="编号" width="100" />
                <el-table-column prop="title" label="问题标题与根因" min-width="220">
                  <template #default="{ row }">
                    <div class="font-medium text-slate-900">{{ row.title }}</div>
                    <div v-if="row.rootCause" class="text-xs text-slate-500">根因：{{ row.rootCause }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="严重度" width="90" align="center">
                  <template #default="{ row }">
                    <el-tag :type="ISSUE_SEVERITY_MAP[row.severity as IssueSeverity]?.tagType || 'info'" size="small" effect="dark">
                      {{ ISSUE_SEVERITY_MAP[row.severity as IssueSeverity]?.label }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="95" align="center">
                  <template #default="{ row }">
                    <el-tag :type="ISSUE_STATUS_MAP[row.status as IssueStatus]?.tagType || 'info'" size="small">
                      {{ ISSUE_STATUS_MAP[row.status as IssueStatus]?.label }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="负责人 / 截止日" width="150">
                  <template #default="{ row }">
                    <div class="text-xs">{{ row.ownerName || (row.ownerId ? userNameMap[row.ownerId] : '-') }}</div>
                    <div class="text-[11px] text-slate-400">截止：{{ row.dueDate || '-' }}</div>
                  </template>
                </el-table-column>
                <el-table-column prop="resolution" label="解决方案" min-width="170" />
                <el-table-column label="操作" width="120" fixed="right">
                  <template #default="{ row }">
                    <el-button v-permission="'pmp:issue:manage'" link type="primary" size="small" @click="openEditIssue(row)">
                      编辑
                    </el-button>
                    <el-button v-permission="'pmp:issue:manage'" link type="danger" size="small" @click="handleDeleteIssue(row)">
                      删除
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </template>

            <template #card="{ row }">
              <div class="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
                <div class="flex items-start justify-between gap-2">
                  <div>
                    <span class="font-mono text-xs text-slate-400">{{ row.code }}</span>
                    <div class="text-sm font-semibold text-slate-900">{{ row.title }}</div>
                  </div>
                  <el-tag :type="ISSUE_SEVERITY_MAP[row.severity as IssueSeverity]?.tagType || 'info'" size="small" effect="dark">
                    {{ ISSUE_SEVERITY_MAP[row.severity as IssueSeverity]?.label }}
                  </el-tag>
                </div>
                <div class="text-xs text-slate-500">
                  状态：{{ ISSUE_STATUS_MAP[row.status as IssueStatus]?.label }} · 截止：{{ row.dueDate || '-' }}
                </div>
                <div v-if="row.resolution" class="text-xs text-slate-600">方案：{{ row.resolution }}</div>
                <div class="flex justify-end gap-1.5 border-t border-slate-100 pt-2">
                  <el-button v-permission="'pmp:issue:manage'" size="small" @click="openEditIssue(row)">编辑</el-button>
                  <el-button v-permission="'pmp:issue:manage'" size="small" type="danger" plain @click="handleDeleteIssue(row)">
                    删除
                  </el-button>
                </div>
              </div>
            </template>
          </ResponsiveDataView>
        </div>
      </el-tab-pane>

      <!-- ==================== Tab 3: CCB 变更审批流 ==================== -->
      <el-tab-pane name="changes">
        <template #label>
          <span class="inline-flex items-center gap-1.5">
            <FileDiff class="h-4 w-4 text-indigo-500" /> CCB 变更控制 ({{ changeTotal }})
          </span>
        </template>

        <div class="space-y-3">
          <div class="flex justify-end">
            <el-button
              v-permission="'pmp:change:manage'"
              class="hidden sm:inline-flex"
              type="primary"
              size="small"
              :icon="Plus"
              @click="openCreateChange"
            >
              发起变更请求 (CR)
            </el-button>
          </div>

          <MobileFilterBar
            v-model="changeQuery.keyword"
            placeholder="搜索变更单号或标题"
            :chips="changeChips"
            @search="loadChanges"
            @confirm="() => { changeQuery.page = 1; loadChanges() }"
            @reset="resetChangeQuery"
            @remove-chip="clearChangeChip"
          >
            <template #filters>
              <el-select v-model="changeQuery.status" clearable placeholder="审批状态" style="width: 140px">
                <el-option v-for="(meta, k) in CHANGE_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
              </el-select>
            </template>
          </MobileFilterBar>

          <ResponsiveDataView
            :data="displayChanges"
            :loading="changeLoading"
            :total="changeTotal"
            v-model:page="changeQuery.page"
            v-model:page-size="changeQuery.pageSize"
            @change="loadChanges"
          >
            <template #table="{ data }">
              <el-table :data="data" border stripe row-key="id">
                <el-table-column prop="crNo" label="变更单号" width="150">
                  <template #default="{ row }">
                    <span class="font-mono text-xs font-semibold text-indigo-700">{{ row.crNo }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="title" label="变更标题与原因" min-width="210">
                  <template #default="{ row }">
                    <div class="font-medium text-slate-900">{{ row.title }}</div>
                    <div class="text-xs text-slate-500">{{ row.reason || '-' }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="进度 / 成本影响" width="165">
                  <template #default="{ row }">
                    <div class="text-xs">
                      工期：<b :class="row.scheduleImpactDays > 0 ? 'text-rose-600' : 'text-emerald-600'">
                        {{ row.scheduleImpactDays >= 0 ? '+' : '' }}{{ row.scheduleImpactDays }} 天
                      </b>
                    </div>
                    <div class="font-mono text-xs">
                      成本：<b :class="toNum(row.costImpactAmount) > 0 ? 'text-rose-600' : 'text-emerald-600'">
                        {{ toNum(row.costImpactAmount) >= 0 ? '+' : '' }}{{ formatMoney(row.costImpactAmount) }}
                      </b>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="95" align="center">
                  <template #default="{ row }">
                    <el-tag :type="CHANGE_STATUS_MAP[row.status as ChangeRequestStatus]?.tagType || 'info'" size="small">
                      {{ CHANGE_STATUS_MAP[row.status as ChangeRequestStatus]?.label }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="审批记录" min-width="160">
                  <template #default="{ row }">
                    <div v-if="row.approvalComment" class="text-xs text-slate-700">{{ row.approvalComment }}</div>
                    <div v-if="row.approvedAt" class="text-[11px] text-slate-400">
                      {{ row.approverName || '' }} · {{ row.approvedAt.slice(0, 16) }}
                    </div>
                    <span v-else class="text-xs text-slate-400">-</span>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="180" fixed="right">
                  <template #default="{ row }">
                    <div class="flex flex-wrap items-center gap-1">
                      <el-button
                        v-if="row.status === 'DRAFT'"
                        v-permission="'pmp:change:manage'"
                        link
                        type="primary"
                        size="small"
                        @click="openEditChange(row)"
                      >
                        编辑
                      </el-button>
                      <el-button
                        v-if="row.status === 'DRAFT'"
                        v-permission="'pmp:change:manage'"
                        link
                        type="warning"
                        size="small"
                        :icon="Send"
                        @click="quickSubmitDraft(row)"
                      >
                        提交
                      </el-button>
                      <el-button
                        v-if="row.status === 'SUBMITTED'"
                        v-permission="'pmp:change:approve'"
                        type="success"
                        size="small"
                        :icon="CheckCircle2"
                        @click="openReviewChange(row)"
                      >
                        CCB 审批
                      </el-button>
                    </div>
                  </template>
                </el-table-column>
              </el-table>
            </template>

            <template #card="{ row }">
              <div class="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
                <div class="flex items-start justify-between gap-2">
                  <div>
                    <div class="font-mono text-xs text-indigo-600">{{ row.crNo }}</div>
                    <div class="text-sm font-semibold text-slate-900">{{ row.title }}</div>
                  </div>
                  <el-tag :type="CHANGE_STATUS_MAP[row.status as ChangeRequestStatus]?.tagType || 'info'" size="small">
                    {{ CHANGE_STATUS_MAP[row.status as ChangeRequestStatus]?.label }}
                  </el-tag>
                </div>
                <div class="flex flex-wrap gap-3 text-xs text-slate-600">
                  <span>工期：{{ row.scheduleImpactDays >= 0 ? '+' : '' }}{{ row.scheduleImpactDays }} 天</span>
                  <span>成本：{{ formatMoney(row.costImpactAmount) }}</span>
                </div>
                <div v-if="row.approvalComment" class="rounded bg-slate-50 p-2 text-xs text-slate-600">
                  审批意见：{{ row.approvalComment }}
                </div>
                <div class="flex justify-end gap-1.5 border-t border-slate-100 pt-2">
                  <el-button v-if="row.status === 'DRAFT'" v-permission="'pmp:change:manage'" size="small" @click="openEditChange(row)">
                    编辑
                  </el-button>
                  <el-button
                    v-if="row.status === 'DRAFT'"
                    v-permission="'pmp:change:manage'"
                    size="small"
                    type="warning"
                    plain
                    @click="quickSubmitDraft(row)"
                  >
                    提交审批
                  </el-button>
                  <el-button
                    v-if="row.status === 'SUBMITTED'"
                    v-permission="'pmp:change:approve'"
                    size="small"
                    type="success"
                    @click="openReviewChange(row)"
                  >
                    CCB 审批
                  </el-button>
                </div>
              </div>
            </template>
          </ResponsiveDataView>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 风险弹窗 -->
    <ResponsiveDialog
      v-model="riskDialogVisible"
      :title="editingRiskId ? '编辑风险' : '登记新风险'"
      width="620px"
      :loading="riskSaving"
      @confirm="submitRisk"
    >
      <el-form ref="riskFormRef" :model="riskForm" :rules="riskRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="风险编号" prop="code">
            <el-input v-model="riskForm.code" placeholder="如 RSK-005" />
          </el-form-item>
          <el-form-item label="风险类别">
            <el-select v-model="riskForm.category" class="w-full">
              <el-option v-for="(meta, k) in RISK_CATEGORY_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="风险标题" prop="title" class="sm:col-span-2">
            <el-input v-model="riskForm.title" placeholder="简述风险事件" />
          </el-form-item>
          <el-form-item label="发生概率 (1–5)">
            <el-slider v-model="riskForm.probability" :min="1" :max="5" show-stops show-input />
          </el-form-item>
          <el-form-item label="影响程度 (1–5)">
            <el-slider v-model="riskForm.impact" :min="1" :max="5" show-stops show-input />
          </el-form-item>
        </div>

        <div class="mb-3 flex items-center gap-2 rounded-lg bg-slate-50 px-3 py-2 text-xs">
          <span>综合风险分值 (P×I)：</span>
          <el-tag
            effect="dark"
            :type="getRiskLevel(previewRiskScore) === 'HIGH' ? 'danger' : getRiskLevel(previewRiskScore) === 'MEDIUM' ? 'warning' : 'success'"
          >
            {{ previewRiskScore }}（{{ getRiskLevel(previewRiskScore) === 'HIGH' ? '高危' : getRiskLevel(previewRiskScore) === 'MEDIUM' ? '中危' : '低危' }}）
          </el-tag>
        </div>

        <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <el-form-item label="应对策略">
            <el-select v-model="riskForm.responseStrategy" class="w-full">
              <el-option v-for="(meta, k) in RISK_STRATEGY_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="riskForm.status" class="w-full">
              <el-option v-for="(meta, k) in RISK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="责任人">
            <el-select v-model="riskForm.ownerId" clearable filterable class="w-full">
              <el-option v-for="u in users" :key="u.id" :label="u.displayName || u.username" :value="u.id" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="减轻/预防计划 (Mitigation)">
          <el-input v-model="riskForm.mitigationPlan" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="应急预案 (Contingency)">
          <el-input v-model="riskForm.contingencyPlan" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 问题弹窗 -->
    <ResponsiveDialog
      v-model="issueDialogVisible"
      :title="editingIssueId ? '编辑问题日志' : '登记新问题'"
      width="600px"
      :loading="issueSaving"
      @confirm="submitIssue"
    >
      <el-form ref="issueFormRef" :model="issueForm" :rules="issueRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="问题编号" prop="code">
            <el-input v-model="issueForm.code" placeholder="如 ISS-003" />
          </el-form-item>
          <el-form-item label="严重度">
            <el-select v-model="issueForm.severity" class="w-full">
              <el-option v-for="(meta, k) in ISSUE_SEVERITY_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="问题标题" prop="title" class="sm:col-span-2">
            <el-input v-model="issueForm.title" />
          </el-form-item>
          <el-form-item label="关联任务（可选）">
            <el-select v-model="issueForm.taskId" clearable filterable class="w-full">
              <el-option v-for="t in projectTasks" :key="t.id" :label="`${t.wbsCode} ${t.title}`" :value="t.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="责任人">
            <el-select v-model="issueForm.ownerId" clearable filterable class="w-full">
              <el-option v-for="u in users" :key="u.id" :label="u.displayName || u.username" :value="u.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="issueForm.status" class="w-full">
              <el-option v-for="(meta, k) in ISSUE_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="计划解决日期">
            <el-date-picker v-model="issueForm.dueDate" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
        </div>
        <el-form-item label="根本原因 (Root Cause)">
          <el-input v-model="issueForm.rootCause" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="解决方案 (Resolution)">
          <el-input v-model="issueForm.resolution" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 变更请求新建/编辑弹窗 -->
    <ResponsiveDialog
      v-model="changeDialogVisible"
      :title="editingChangeId ? '编辑变更请求' : '发起 CCB 变更请求'"
      width="580px"
      :loading="changeSaving"
      @confirm="submitChange"
    >
      <el-form ref="changeFormRef" :model="changeForm" :rules="changeRules" label-position="top">
        <el-form-item label="变更标题" prop="title">
          <el-input v-model="changeForm.title" placeholder="如：增配机器人硅胶防护罩" />
        </el-form-item>
        <el-form-item label="变更原因">
          <el-input v-model="changeForm.reason" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="范围影响评估">
          <el-input v-model="changeForm.scopeImpact" type="textarea" :rows="2" />
        </el-form-item>
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="工期影响 (天，正数延期)">
            <el-input-number v-model="changeForm.scheduleImpactDays" :step="1" class="!w-full" />
          </el-form-item>
          <el-form-item label="成本影响 (元，正数追加预算)">
            <el-input-number v-model="changeForm.costImpactAmount" :step="1000" :precision="2" class="!w-full" />
          </el-form-item>
        </div>
        <el-form-item>
          <el-checkbox v-model="changeForm.submitNow">保存后立即提交至 CCB 审批（否则存为草稿）</el-checkbox>
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- CCB 审批弹窗 -->
    <ResponsiveDialog
      v-model="reviewDialogVisible"
      :title="reviewTarget ? `CCB 审批：${reviewTarget.crNo}` : 'CCB 变更审批'"
      width="520px"
      confirm-text="提交审批决议"
      :loading="reviewSaving"
      @confirm="submitReview"
    >
      <div v-if="reviewTarget" class="space-y-4">
        <div class="rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs space-y-1">
          <div class="text-sm font-semibold text-slate-900">{{ reviewTarget.title }}</div>
          <div class="text-slate-600">原因：{{ reviewTarget.reason || '-' }}</div>
          <div class="text-slate-600">范围影响：{{ reviewTarget.scopeImpact || '-' }}</div>
          <div class="flex gap-4 pt-1 font-medium">
            <span>工期影响：{{ reviewTarget.scheduleImpactDays >= 0 ? '+' : '' }}{{ reviewTarget.scheduleImpactDays }} 天</span>
            <span>成本影响：{{ formatMoney(reviewTarget.costImpactAmount) }}</span>
          </div>
        </div>

        <el-form label-position="top">
          <el-form-item label="审批决议">
            <el-radio-group v-model="reviewForm.decision">
              <el-radio-button value="APPROVED">批准通过 (APPROVED)</el-radio-button>
              <el-radio-button value="REJECTED">驳回拒绝 (REJECTED)</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item v-if="reviewForm.decision === 'APPROVED'">
            <el-checkbox v-model="reviewForm.applyCostToBac">
              将成本影响 ({{ formatMoney(reviewTarget.costImpactAmount) }}) 同步叠加至项目 BAC 预算基线
            </el-checkbox>
          </el-form-item>
          <el-form-item label="审批意见">
            <el-input v-model="reviewForm.approvalComment" type="textarea" :rows="3" placeholder="请输入 CCB 审批意见..." />
          </el-form-item>
        </el-form>
      </div>
    </ResponsiveDialog>

    <MobileBottomActionBar :actions="mobileActions" :show-on-desktop="false" />
  </div>
</template>
