<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import {
  CalendarRange,
  Clock,
  Flame,
  GitBranch,
  Kanban,
  ListTree,
  MessageSquare,
  Pencil,
  Plus,
  RefreshCw,
  Trash2,
  Zap
} from 'lucide-vue-next'
import {
  createPmpTask,
  createTaskDependency,
  createTimesheet,
  deletePmpTask,
  deleteTaskDependency,
  deleteTimesheet,
  fetchPmpProjects,
  fetchPmpTasks,
  fetchProjectCpm,
  fetchTimesheets,
  patchPmpTaskStatus,
  updatePmpTask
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
import TaskGanttChart from '@/components/pmp/TaskGanttChart.vue'
import PmpTaskDetailDrawer from './PmpTaskDetailDrawer.vue'
import { ApiError } from '@/utils/request'
import {
  DEP_TYPE_MAP,
  formatMoney,
  PRIORITY_MAP,
  TASK_STATUS_COLUMNS,
  TASK_STATUS_MAP,
  TASK_TYPE_MAP,
  toNum,
  type CpmNode,
  type CpmResult,
  type DepType,
  type PmpPriority,
  type PmpProject,
  type PmpTask,
  type PmpTaskDependency,
  type PmpTaskPayload,
  type PmpTaskStatus,
  type PmpTaskType,
  type PmpTimesheet,
  type PmpTimesheetPayload
} from '@/types/pmp'

type ViewMode = 'WBS' | 'KANBAN' | 'GANTT'

const route = useRoute()

const projects = ref<PmpProject[]>([])
const users = ref<SystemUser[]>([])
const projectId = ref<number | ''>('')
const viewMode = ref<ViewMode>('WBS')

const loading = ref(false)
const cpmLoading = ref(false)
const tasks = ref<PmpTask[]>([])
const dependencies = ref<PmpTaskDependency[]>([])
const cpmResult = ref<CpmResult | null>(null)

const query = reactive<{
  keyword: string
  status: PmpTaskStatus | ''
  priority: PmpPriority | ''
  assigneeId: number | ''
  onlyCritical: boolean
}>({
  keyword: '',
  status: '',
  priority: '',
  assigneeId: '',
  onlyCritical: false
})

const userNameMap = computed<Record<number, string>>(() => {
  const m: Record<number, string> = {}
  for (const u of users.value) m[u.id] = u.displayName || u.username
  return m
})

const cpmNodeMap = computed<Record<number, CpmNode>>(() => {
  const m: Record<number, CpmNode> = {}
  for (const n of cpmResult.value?.nodes ?? []) m[n.taskId] = n
  return m
})

function flattenTasks(nodes: PmpTask[], depth = 0, out: Array<PmpTask & { _depth: number }> = []): Array<PmpTask & { _depth: number }> {
  for (const t of nodes) {
    out.push({ ...t, _depth: depth })
    if (t.children?.length) flattenTasks(t.children, depth + 1, out)
  }
  return out
}

function filterTree(nodes: PmpTask[], kw: string): PmpTask[] {
  if (!kw) return nodes
  const lower = kw.toLowerCase()
  const out: PmpTask[] = []
  for (const node of nodes) {
    const children = node.children?.length ? filterTree(node.children, kw) : []
    const selfMatch =
      node.title.toLowerCase().includes(lower) || node.wbsCode.toLowerCase().includes(lower)
    if (selfMatch || children.length > 0) {
      out.push({ ...node, children })
    }
  }
  return out
}

const filteredTree = computed<PmpTask[]>(() => filterTree(tasks.value, query.keyword.trim()))
const flatAllTasks = computed(() => flattenTasks(tasks.value))
const flatFilteredTasks = computed(() => flattenTasks(filteredTree.value))

const taskById = computed<Record<number, PmpTask>>(() => {
  const m: Record<number, PmpTask> = {}
  for (const t of flatAllTasks.value) m[t.id] = t
  return m
})

const kanbanColumns = computed(() =>
  TASK_STATUS_COLUMNS.map((status) => ({
    status,
    meta: TASK_STATUS_MAP[status],
    items: flatFilteredTasks.value.filter((t) => t.status === status && t.taskType !== 'PHASE')
  }))
)

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (query.status) chips.push({ key: 'status', label: `状态：${TASK_STATUS_MAP[query.status].label}` })
  if (query.priority) chips.push({ key: 'priority', label: `优先级：${PRIORITY_MAP[query.priority].label}` })
  if (query.assigneeId) {
    chips.push({ key: 'assigneeId', label: `负责人：${userNameMap.value[query.assigneeId] || query.assigneeId}` })
  }
  if (query.onlyCritical) chips.push({ key: 'onlyCritical', label: '仅关键路径' })
  return chips
})

function clearChip(key: string) {
  if (key === 'status') query.status = ''
  if (key === 'priority') query.priority = ''
  if (key === 'assigneeId') query.assigneeId = ''
  if (key === 'onlyCritical') query.onlyCritical = false
  loadTasks()
}

function resetQuery() {
  query.keyword = ''
  query.status = ''
  query.priority = ''
  query.assigneeId = ''
  query.onlyCritical = false
  loadTasks()
}

function isTaskCritical(t: PmpTask): boolean {
  const node = cpmNodeMap.value[t.id]
  return node ? node.isCritical : Boolean(t.isCriticalPath)
}

function getTaskFloat(t: PmpTask): number | null {
  const node = cpmNodeMap.value[t.id]
  return node ? node.totalFloat : null
}

async function loadProjectsAndUsers() {
  const [pRes, uRes] = await Promise.allSettled([
    fetchPmpProjects({ page: 1, pageSize: 100 }),
    listUsers({ page: 1, pageSize: 100 })
  ])
  if (pRes.status === 'fulfilled') {
    projects.value = pRes.value?.list ?? []
    const qPid = Number(route.query.projectId)
    if (qPid && projects.value.some((p) => p.id === qPid)) {
      projectId.value = qPid
    } else if (projects.value.length > 0 && !projectId.value) {
      projectId.value = projects.value[0].id
    }
  }
  if (uRes.status === 'fulfilled') {
    users.value = uRes.value?.list ?? []
  }
}

async function loadTasks() {
  if (!projectId.value) {
    tasks.value = []
    dependencies.value = []
    return
  }
  loading.value = true
  try {
    const res = await fetchPmpTasks(projectId.value, {
      view: 'TREE',
      status: query.status,
      priority: query.priority,
      assigneeId: query.assigneeId,
      onlyCritical: query.onlyCritical || undefined
    })
    if (Array.isArray(res)) {
      tasks.value = res
      dependencies.value = []
    } else {
      tasks.value = res?.list ?? []
      dependencies.value = res?.dependencies ?? []
    }
  } finally {
    loading.value = false
  }
}

async function runCpmCalculation() {
  if (!projectId.value) return
  cpmLoading.value = true
  try {
    const res = await fetchProjectCpm(projectId.value, true)
    cpmResult.value = res
    ElMessage.success(
      `CPM 关键路径计算完成：项目总工期 ${res.projectDurationDays} 天，关键路径任务 ${res.criticalPathTaskIds.length} 项`
    )
    await loadTasks()
  } finally {
    cpmLoading.value = false
  }
}

watch(projectId, () => {
  cpmResult.value = null
  loadTasks()
})

// ============================================================================
// 敏捷看板 HTML5 原生拖拽 + 行内快改状态
// ============================================================================
const draggingTaskId = ref<number | null>(null)
const dragOverStatus = ref<PmpTaskStatus | null>(null)

function onDragStart(task: PmpTask, e: DragEvent) {
  draggingTaskId.value = task.id
  e.dataTransfer?.setData('text/plain', String(task.id))
  if (e.dataTransfer) e.dataTransfer.effectAllowed = 'move'
}

function onDragOver(status: PmpTaskStatus, e: DragEvent) {
  e.preventDefault()
  dragOverStatus.value = status
}

function onDragLeave(status: PmpTaskStatus) {
  if (dragOverStatus.value === status) dragOverStatus.value = null
}

async function handleStatusChange(task: PmpTask, nextStatus: PmpTaskStatus) {
  if (task.status === nextStatus) return
  const prevStatus = task.status
  task.status = nextStatus
  try {
    await patchPmpTaskStatus(task.id, {
      status: nextStatus,
      progressPct: nextStatus === 'DONE' ? 100 : undefined
    })
    ElMessage.success(`「${task.wbsCode}」已更新为${TASK_STATUS_MAP[nextStatus].label}`)
    await loadTasks()
  } catch {
    task.status = prevStatus
  }
}

async function onDrop(targetStatus: PmpTaskStatus, e: DragEvent) {
  e.preventDefault()
  dragOverStatus.value = null
  const rawId = e.dataTransfer?.getData('text/plain')
  const tid = draggingTaskId.value ?? (rawId ? Number(rawId) : null)
  draggingTaskId.value = null
  if (!tid) return
  const task = taskById.value[tid]
  if (!task) return
  await handleStatusChange(task, targetStatus)
}

// ============================================================================
// 新建 / 编辑任务
// ============================================================================
const taskFormVisible = ref(false)
const taskSaving = ref(false)
const editingTaskId = ref<number | null>(null)
const taskFormRef = ref<FormInstance>()

const taskForm = reactive<PmpTaskPayload>({
  parentId: null,
  wbsCode: '',
  title: '',
  description: '',
  taskType: 'TASK',
  status: 'TODO',
  priority: 'MEDIUM',
  assigneeId: null,
  plannedStart: '',
  plannedEnd: '',
  plannedHours: 8,
  plannedValuePv: 0,
  progressPct: 0,
  sortOrder: 0
})

const taskRules: FormRules = {
  wbsCode: [{ required: true, message: '请输入 WBS 编码', trigger: 'blur' }],
  title: [{ required: true, message: '请输入任务标题', trigger: 'blur' }]
}

function openCreateTask(parent?: PmpTask) {
  if (!projectId.value) {
    ElMessage.warning('请先选择一个项目')
    return
  }
  editingTaskId.value = null
  const childIndex = parent ? (parent.children?.length ?? 0) + 1 : tasks.value.length + 1
  Object.assign(taskForm, {
    parentId: parent ? parent.id : null,
    wbsCode: parent ? `${parent.wbsCode}.${childIndex}` : String(childIndex),
    title: '',
    description: '',
    taskType: 'TASK' as PmpTaskType,
    status: 'TODO' as PmpTaskStatus,
    priority: 'MEDIUM' as PmpPriority,
    assigneeId: users.value[0]?.id ?? null,
    plannedStart: new Date().toISOString().slice(0, 10),
    plannedEnd: new Date(Date.now() + 5 * 86400000).toISOString().slice(0, 10),
    plannedHours: 16,
    plannedValuePv: 5000,
    progressPct: 0,
    sortOrder: childIndex
  })
  taskFormVisible.value = true
}

const detailDrawerVisible = ref(false)
const detailTask = ref<PmpTask | null>(null)
function openTaskDetail(t: PmpTask) {
  detailTask.value = t
  detailDrawerVisible.value = true
}

function openEditTask(t: PmpTask) {
  editingTaskId.value = t.id
  Object.assign(taskForm, {
    parentId: t.parentId ?? null,
    wbsCode: t.wbsCode,
    title: t.title,
    description: t.description ?? '',
    taskType: t.taskType,
    status: t.status,
    priority: t.priority,
    assigneeId: t.assigneeId ?? null,
    plannedStart: t.plannedStart ?? '',
    plannedEnd: t.plannedEnd ?? '',
    plannedHours: toNum(t.plannedHours),
    plannedValuePv: toNum(t.plannedValuePv),
    progressPct: toNum(t.progressPct),
    sortOrder: t.sortOrder ?? 0
  })
  taskFormVisible.value = true
}

async function submitTask() {
  if (!projectId.value) return
  const valid = await taskFormRef.value?.validate().catch(() => false)
  if (!valid) return
  taskSaving.value = true
  try {
    const payload: PmpTaskPayload = {
      ...taskForm,
      plannedStart: taskForm.plannedStart || null,
      plannedEnd: taskForm.plannedEnd || null
    }
    if (editingTaskId.value) {
      await updatePmpTask(editingTaskId.value, payload)
      ElMessage.success('任务已更新')
    } else {
      await createPmpTask(projectId.value, payload)
      ElMessage.success('任务已创建')
    }
    taskFormVisible.value = false
    await loadTasks()
  } finally {
    taskSaving.value = false
  }
}

async function handleDeleteTask(t: PmpTask) {
  await ElMessageBox.confirm(`确定删除任务「${t.wbsCode} ${t.title}」？`, '删除确认', { type: 'warning' })
  try {
    await deletePmpTask(t.id, false)
    ElMessage.success('任务已删除')
    await loadTasks()
  } catch (err) {
    if (err instanceof ApiError && err.code === 40922) {
      await ElMessageBox.confirm(
        '该任务包含子任务，是否执行级联删除（一并删除全部子任务）？',
        '级联删除确认',
        { type: 'warning', confirmButtonText: '级联删除', cancelButtonText: '取消' }
      )
      await deletePmpTask(t.id, true)
      ElMessage.success('任务及子任务已删除')
      await loadTasks()
    }
  }
}

// ============================================================================
// 任务依赖配置（FS/SS/FF/SF）
// ============================================================================
const depVisible = ref(false)
const depSaving = ref(false)
const depTargetTask = ref<PmpTask | null>(null)
const depForm = reactive<{
  predecessorTaskId: number | null
  depType: DepType
  lagDays: number
}>({
  predecessorTaskId: null,
  depType: 'FS',
  lagDays: 0
})

const currentTaskDeps = computed(() => {
  if (!depTargetTask.value) return []
  return dependencies.value.filter(
    (d) => d.successorTaskId === depTargetTask.value!.id || d.predecessorTaskId === depTargetTask.value!.id
  )
})

function openDepDialog(t: PmpTask) {
  depTargetTask.value = t
  depForm.predecessorTaskId = null
  depForm.depType = 'FS'
  depForm.lagDays = 0
  depVisible.value = true
}

async function submitDependency() {
  if (!projectId.value || !depTargetTask.value || !depForm.predecessorTaskId) {
    ElMessage.warning('请选择前置任务')
    return
  }
  if (depForm.predecessorTaskId === depTargetTask.value.id) {
    ElMessage.warning('前置任务不能是自身')
    return
  }
  depSaving.value = true
  try {
    await createTaskDependency(projectId.value, {
      predecessorTaskId: depForm.predecessorTaskId,
      successorTaskId: depTargetTask.value.id,
      depType: depForm.depType,
      lagDays: depForm.lagDays
    })
    ElMessage.success('任务依赖已添加')
    depForm.predecessorTaskId = null
    await loadTasks()
  } finally {
    depSaving.value = false
  }
}

async function removeDependency(depId: number) {
  await deleteTaskDependency(depId)
  ElMessage.success('依赖关系已移除')
  await loadTasks()
}

// ============================================================================
// 工时填报与工时记录查看
// ============================================================================
const tsDialogVisible = ref(false)
const tsSaving = ref(false)
const tsTask = ref<PmpTask | null>(null)
const tsForm = reactive<PmpTimesheetPayload>({
  workDate: new Date().toISOString().slice(0, 10),
  hours: 4,
  hourlyRate: 150,
  note: ''
})

function openLogTime(t: PmpTask) {
  tsTask.value = t
  Object.assign(tsForm, {
    workDate: new Date().toISOString().slice(0, 10),
    hours: 4,
    hourlyRate: 150,
    note: ''
  })
  tsDialogVisible.value = true
}

async function submitTimesheet() {
  if (!tsTask.value) return
  if (tsForm.hours <= 0) {
    ElMessage.warning('工时必须大于 0')
    return
  }
  tsSaving.value = true
  try {
    await createTimesheet(tsTask.value.id, tsForm)
    ElMessage.success('工时填报成功')
    tsDialogVisible.value = false
    await loadTasks()
  } finally {
    tsSaving.value = false
  }
}

const tsListVisible = ref(false)
const tsListLoading = ref(false)
const tsList = ref<PmpTimesheet[]>([])
const tsTotal = ref(0)
const tsPage = ref(1)

async function openTimesheetLogs() {
  if (!projectId.value) return
  tsListVisible.value = true
  await loadTimesheetLogs()
}

async function loadTimesheetLogs() {
  if (!projectId.value) return
  tsListLoading.value = true
  try {
    const res = await fetchTimesheets(projectId.value, { page: tsPage.value, pageSize: 15 })
    tsList.value = res.list ?? []
    tsTotal.value = res.total ?? 0
  } finally {
    tsListLoading.value = false
  }
}

async function handleDeleteTimesheet(row: PmpTimesheet) {
  await ElMessageBox.confirm(`确定删除 ${row.workDate} 的 ${row.hours} 小时工时记录？`, '确认', { type: 'warning' })
  await deleteTimesheet(row.id)
  ElMessage.success('工时记录已删除')
  await Promise.all([loadTimesheetLogs(), loadTasks()])
}

const mobileActions = computed<ActionItem[]>(() => [
  {
    key: 'add',
    label: '新建任务',
    icon: Plus,
    type: 'primary',
    permission: 'pmp:task:add',
    onClick: () => openCreateTask()
  },
  {
    key: 'cpm',
    label: '计算关键路径',
    icon: Zap,
    loading: cpmLoading.value,
    onClick: runCpmCalculation
  },
  {
    key: 'ts',
    label: '工时台账',
    icon: Clock,
    onClick: openTimesheetLogs
  }
])

onMounted(async () => {
  await loadProjectsAndUsers()
  if (projectId.value) await loadTasks()
})
</script>

<template>
  <div class="space-y-4">
    <!-- 顶部标题与项目选择 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="flex items-center gap-2 text-lg font-semibold text-slate-900">
          <ListTree class="h-5 w-5 text-indigo-600" />
          任务与进度工作台（WBS / 看板 / 甘特图）
        </h2>
        <p class="mt-0.5 text-xs text-slate-500">
          三视图自由切换、5 列敏捷拖拽流转、CPM 关键路径法自动计算与工时填报
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <el-select
          v-model="projectId"
          filterable
          placeholder="选择项目"
          style="width: 240px"
        >
          <el-option
            v-for="p in projects"
            :key="p.id"
            :label="`${p.code} · ${p.name}`"
            :value="p.id"
          />
        </el-select>
        <div class="hidden items-center gap-2 sm:flex">
          <el-button :icon="Clock" @click="openTimesheetLogs">工时记录</el-button>
          <el-button type="warning" plain :icon="Zap" :loading="cpmLoading" @click="runCpmCalculation">
            计算 CPM 关键路径
          </el-button>
          <el-button v-permission="'pmp:task:add'" type="primary" :icon="Plus" @click="openCreateTask()">
            新建任务
          </el-button>
        </div>
      </div>
    </div>

    <!-- 三视图切换与 CPM 结果条 -->
    <div class="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3 py-2.5">
      <el-radio-group v-model="viewMode" size="default">
        <el-radio-button value="WBS">
          <span class="inline-flex items-center gap-1.5"><ListTree class="h-4 w-4" /> WBS 树形列表</span>
        </el-radio-button>
        <el-radio-button value="KANBAN">
          <span class="inline-flex items-center gap-1.5"><Kanban class="h-4 w-4" /> 敏捷看板</span>
        </el-radio-button>
        <el-radio-button value="GANTT">
          <span class="inline-flex items-center gap-1.5"><CalendarRange class="h-4 w-4" /> 交互甘特图</span>
        </el-radio-button>
      </el-radio-group>

      <div class="flex flex-wrap items-center gap-3">
        <div
          v-if="cpmResult"
          class="inline-flex items-center gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-1 text-xs text-rose-800"
        >
          <Flame class="h-4 w-4 text-rose-500" />
          <span>总工期 <b>{{ cpmResult.projectDurationDays }}</b> 天</span>
          <span>· 关键任务 <b>{{ cpmResult.criticalPathTaskIds.length }}</b> 项</span>
        </div>
        <el-checkbox v-model="query.onlyCritical" @change="loadTasks">仅看关键路径</el-checkbox>
        <el-button :icon="RefreshCw" circle size="small" @click="loadTasks" />
      </div>
    </div>

    <!-- 筛选栏 -->
    <MobileFilterBar
      v-model="query.keyword"
      placeholder="按 WBS 编码或任务标题筛选"
      :chips="filterChips"
      @search="loadTasks"
      @confirm="loadTasks"
      @reset="resetQuery"
      @remove-chip="clearChip"
    >
      <template #filters>
        <el-select v-model="query.status" clearable placeholder="任务状态" style="width: 130px">
          <el-option v-for="(meta, k) in TASK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
        </el-select>
        <el-select v-model="query.priority" clearable placeholder="优先级" style="width: 120px">
          <el-option v-for="(meta, k) in PRIORITY_MAP" :key="k" :label="meta.label" :value="k" />
        </el-select>
        <el-select v-model="query.assigneeId" clearable filterable placeholder="负责人" style="width: 140px">
          <el-option v-for="u in users" :key="u.id" :label="u.displayName || u.username" :value="u.id" />
        </el-select>
      </template>
    </MobileFilterBar>

    <!-- 视图 1：WBS 树形列表 -->
    <ResponsiveDataView
      v-if="viewMode === 'WBS'"
      :data="flatFilteredTasks"
      :loading="loading"
      :pagination="false"
    >
      <template #table>
        <el-table
          :data="filteredTree"
          row-key="id"
          border
          default-expand-all
          :tree-props="{ children: 'children' }"
        >
          <el-table-column prop="wbsCode" label="WBS" width="110" fixed="left">
            <template #default="{ row }">
              <span class="font-mono text-xs font-semibold text-slate-700">{{ row.wbsCode }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="title" label="任务名称" min-width="230">
            <template #default="{ row }">
              <div class="flex flex-wrap items-center gap-1.5">
                <el-tag :type="TASK_TYPE_MAP[row.taskType as PmpTaskType]?.tagType || 'info'" size="small" effect="plain">
                  {{ TASK_TYPE_MAP[row.taskType as PmpTaskType]?.label }}
                </el-tag>
                <span :class="row.taskType === 'PHASE' ? 'font-semibold text-slate-900' : 'text-slate-800'">
                  {{ row.title }}
                </span>
                <el-tag v-if="isTaskCritical(row)" type="danger" size="small" effect="dark">关键路径</el-tag>
                <span
                  v-if="getTaskFloat(row) !== null"
                  class="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-[11px] text-slate-600"
                >
                  Float: {{ getTaskFloat(row) }}d
                </span>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="128">
            <template #default="{ row }">
              <el-select
                :model-value="row.status"
                size="small"
                @change="(val: PmpTaskStatus) => handleStatusChange(row, val)"
              >
                <el-option v-for="(meta, k) in TASK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="优先级" width="84" align="center">
            <template #default="{ row }">
              <el-tag :type="PRIORITY_MAP[row.priority as PmpPriority]?.tagType || 'info'" size="small">
                {{ PRIORITY_MAP[row.priority as PmpPriority]?.label }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="负责人" width="100">
            <template #default="{ row }">
              <span class="text-xs">{{ row.assigneeName || (row.assigneeId ? userNameMap[row.assigneeId] : '-') }}</span>
            </template>
          </el-table-column>
          <el-table-column label="计划周期" width="175">
            <template #default="{ row }">
              <span class="text-xs text-slate-600">{{ row.plannedStart || '-' }} ~ {{ row.plannedEnd || '-' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="进度 / 工时" width="145">
            <template #default="{ row }">
              <el-progress :percentage="Math.min(100, Math.round(toNum(row.progressPct)))" :stroke-width="6" />
              <div class="mt-0.5 text-[11px] text-slate-500">
                工时 {{ toNum(row.actualHours) }} / {{ toNum(row.plannedHours) }} h · PV {{ formatMoney(row.plannedValuePv) }}
              </div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="230" fixed="right">
            <template #default="{ row }">
              <div class="flex flex-wrap items-center gap-1">
                <el-button v-permission="'pmp:task:add'" link type="primary" size="small" @click="openCreateTask(row)">
                  +子项
                </el-button>
                <el-button link type="info" size="small" :icon="MessageSquare" @click="openTaskDetail(row)">协作</el-button>
                <el-button v-permission="'pmp:task:log-time'" link type="success" size="small" :icon="Clock" @click="openLogTime(row)">
                  工时
                </el-button>
                <el-button v-permission="'pmp:task:edit'" link type="warning" size="small" :icon="GitBranch" @click="openDepDialog(row)">
                  依赖
                </el-button>
                <el-button v-permission="'pmp:task:edit'" link type="primary" size="small" :icon="Pencil" @click="openEditTask(row)">
                  编辑
                </el-button>
                <el-button v-permission="'pmp:task:remove'" link type="danger" size="small" :icon="Trash2" @click="handleDeleteTask(row)">
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <template #card="{ row }">
        <div
          class="space-y-2 rounded-xl border bg-white p-3.5 shadow-sm"
          :class="isTaskCritical(row) ? 'border-rose-300 ring-1 ring-rose-200' : 'border-slate-200'"
          :style="{ marginLeft: `${Math.min(row._depth, 3) * 12}px` }"
        >
          <div class="flex items-start justify-between gap-2">
            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-1.5">
                <span class="font-mono text-xs font-semibold text-indigo-600">{{ row.wbsCode }}</span>
                <el-tag v-if="isTaskCritical(row)" type="danger" size="small" effect="dark">关键路径</el-tag>
                <span v-if="getTaskFloat(row) !== null" class="text-[11px] text-slate-500">
                  Float {{ getTaskFloat(row) }}d
                </span>
              </div>
              <div class="mt-0.5 text-sm font-semibold text-slate-900">{{ row.title }}</div>
            </div>
            <el-tag :type="TASK_STATUS_MAP[row.status as PmpTaskStatus]?.tagType || 'info'" size="small">
              {{ TASK_STATUS_MAP[row.status as PmpTaskStatus]?.label }}
            </el-tag>
          </div>
          <div class="flex flex-wrap gap-2 text-xs text-slate-500">
            <span>{{ row.plannedStart || '-' }} ~ {{ row.plannedEnd || '-' }}</span>
            <span>工时 {{ toNum(row.actualHours) }}/{{ toNum(row.plannedHours) }}h</span>
          </div>
          <el-progress :percentage="Math.min(100, Math.round(toNum(row.progressPct)))" :stroke-width="6" />
          <div class="flex flex-wrap justify-end gap-1.5 border-t border-slate-100 pt-2">
            <el-button size="small" plain @click="openTaskDetail(row)">协作详情</el-button>
            <el-button v-permission="'pmp:task:log-time'" size="small" type="success" plain @click="openLogTime(row)">
              填报工时
            </el-button>
            <el-button v-permission="'pmp:task:edit'" size="small" @click="openDepDialog(row)">依赖</el-button>
            <el-button v-permission="'pmp:task:edit'" size="small" @click="openEditTask(row)">编辑</el-button>
            <el-button v-permission="'pmp:task:remove'" size="small" type="danger" plain @click="handleDeleteTask(row)">
              删除
            </el-button>
          </div>
        </div>
      </template>
    </ResponsiveDataView>

    <!-- 视图 2：5 列拖拽敏捷看板 -->
    <div v-else-if="viewMode === 'KANBAN'" v-loading="loading" class="grid grid-cols-1 gap-3 md:grid-cols-3 xl:grid-cols-5">
      <div
        v-for="col in kanbanColumns"
        :key="col.status"
        class="flex min-h-[380px] flex-col rounded-xl border bg-slate-50/80 p-2.5 transition"
        :class="dragOverStatus === col.status ? 'border-indigo-500 bg-indigo-50/50 ring-2 ring-indigo-200' : 'border-slate-200'"
        @dragover="onDragOver(col.status, $event)"
        @dragleave="onDragLeave(col.status)"
        @drop="onDrop(col.status, $event)"
      >
        <div class="mb-2.5 flex items-center justify-between px-1">
          <div class="flex items-center gap-1.5">
            <span class="h-2.5 w-2.5 rounded-full" :style="{ backgroundColor: col.meta.color }" />
            <span class="text-sm font-semibold text-slate-800">{{ col.meta.label }}</span>
          </div>
          <span class="rounded-full bg-white px-2 py-0.5 text-xs font-semibold text-slate-600 shadow-sm">
            {{ col.items.length }}
          </span>
        </div>

        <div class="flex-1 space-y-2.5">
          <div
            v-for="task in col.items"
            :key="task.id"
            draggable="true"
            class="erp-tap cursor-grab rounded-lg border bg-white p-3 shadow-sm transition hover:shadow active:cursor-grabbing"
            :class="isTaskCritical(task) ? 'border-rose-300 ring-1 ring-rose-200' : 'border-slate-200'"
            @dragstart="onDragStart(task, $event)"
          >
            <div class="flex items-center justify-between gap-1">
              <span class="font-mono text-[11px] font-semibold text-indigo-600">{{ task.wbsCode }}</span>
              <div class="flex items-center gap-1">
                <el-tag v-if="isTaskCritical(task)" type="danger" size="small" effect="dark">关键</el-tag>
                <el-tag :type="PRIORITY_MAP[task.priority]?.tagType || 'info'" size="small">
                  {{ PRIORITY_MAP[task.priority]?.label }}
                </el-tag>
              </div>
            </div>

            <div class="mt-1.5 cursor-pointer text-sm font-medium text-slate-900 hover:text-indigo-600" @click="openEditTask(task)">
              {{ task.title }}
            </div>

            <div class="mt-2 flex items-center justify-between text-[11px] text-slate-500">
              <span>{{ task.assigneeName || (task.assigneeId ? userNameMap[task.assigneeId] : '未指派') }}</span>
              <span>截止 {{ task.plannedEnd || '-' }}</span>
            </div>

            <el-progress class="mt-2" :percentage="Math.min(100, Math.round(toNum(task.progressPct)))" :stroke-width="5" />

            <div class="mt-2.5 flex items-center justify-between gap-1 border-t border-slate-100 pt-2">
              <el-select
                :model-value="task.status"
                size="small"
                style="width: 96px"
                @change="(val: PmpTaskStatus) => handleStatusChange(task, val)"
              >
                <el-option v-for="(meta, k) in TASK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
              </el-select>
              <el-button link type="info" size="small" :icon="MessageSquare" @click="openTaskDetail(task)">协作</el-button>
              <el-button v-permission="'pmp:task:log-time'" link type="success" size="small" :icon="Clock" @click="openLogTime(task)">
                {{ toNum(task.actualHours) }}h
              </el-button>
            </div>
          </div>

          <div v-if="!col.items.length" class="rounded-lg border border-dashed border-slate-300 py-8 text-center text-xs text-slate-400">
            拖拽任务卡片到此列
          </div>
        </div>
      </div>
    </div>

    <!-- 视图 3：交互式甘特图 -->
    <TaskGanttChart
      v-else
      v-loading="loading"
      :tasks="filteredTree"
      :dependencies="dependencies"
      :cpm-node-map="cpmNodeMap"
      @select-task="openEditTask"
    />

    <!-- 任务新建/编辑弹窗 -->
    <ResponsiveDialog
      v-model="taskFormVisible"
      :title="editingTaskId ? '编辑 WBS 任务' : '新建 WBS 任务'"
      width="660px"
      :loading="taskSaving"
      @confirm="submitTask"
    >
      <el-form ref="taskFormRef" :model="taskForm" :rules="taskRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="WBS 编码" prop="wbsCode">
            <el-input v-model="taskForm.wbsCode" placeholder="如 2.1.3" />
          </el-form-item>
          <el-form-item label="父任务（可选）">
            <el-select v-model="taskForm.parentId" clearable filterable placeholder="顶级阶段/任务" class="w-full">
              <el-option
                v-for="t in flatAllTasks"
                :key="t.id"
                :disabled="t.id === editingTaskId"
                :label="`${t.wbsCode} ${t.title}`"
                :value="t.id"
              />
            </el-select>
          </el-form-item>
          <el-form-item label="任务名称" prop="title" class="sm:col-span-2">
            <el-input v-model="taskForm.title" placeholder="请输入任务标题" />
          </el-form-item>
          <el-form-item label="任务类型">
            <el-select v-model="taskForm.taskType" class="w-full">
              <el-option v-for="(meta, k) in TASK_TYPE_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="taskForm.status" class="w-full">
              <el-option v-for="(meta, k) in TASK_STATUS_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="优先级">
            <el-select v-model="taskForm.priority" class="w-full">
              <el-option v-for="(meta, k) in PRIORITY_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="负责人">
            <el-select v-model="taskForm.assigneeId" clearable filterable class="w-full">
              <el-option v-for="u in users" :key="u.id" :label="u.displayName || u.username" :value="u.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="计划开始日期">
            <el-date-picker v-model="taskForm.plannedStart" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
          <el-form-item label="计划结束日期">
            <el-date-picker v-model="taskForm.plannedEnd" type="date" value-format="YYYY-MM-DD" class="!w-full" />
          </el-form-item>
          <el-form-item label="计划工时 (h)">
            <el-input-number v-model="taskForm.plannedHours" :min="0" :step="2" :precision="2" class="!w-full" />
          </el-form-item>
          <el-form-item label="工作包计划价值 PV (元)">
            <el-input-number v-model="taskForm.plannedValuePv" :min="0" :step="1000" :precision="2" class="!w-full" />
          </el-form-item>
        </div>
        <el-form-item label="完成进度 (%)">
          <el-slider v-model="taskForm.progressPct" :min="0" :max="100" show-input />
        </el-form-item>
        <el-form-item label="任务说明">
          <el-input v-model="taskForm.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 任务依赖配置弹窗 -->
    <ResponsiveDialog
      v-model="depVisible"
      :title="depTargetTask ? `依赖配置：${depTargetTask.wbsCode} ${depTargetTask.title}` : '依赖配置'"
      width="560px"
      confirm-text="添加前置依赖"
      :loading="depSaving"
      @confirm="submitDependency"
    >
      <div class="space-y-4">
        <el-form label-position="top">
          <el-form-item label="选择前置任务 (Predecessor)">
            <el-select v-model="depForm.predecessorTaskId" filterable placeholder="选择前置任务" class="w-full">
              <el-option
                v-for="t in flatAllTasks"
                :key="t.id"
                :disabled="t.id === depTargetTask?.id"
                :label="`${t.wbsCode} ${t.title}`"
                :value="t.id"
              />
            </el-select>
          </el-form-item>
          <div class="grid grid-cols-2 gap-3">
            <el-form-item label="依赖类型">
              <el-select v-model="depForm.depType" class="w-full">
                <el-option v-for="(label, k) in DEP_TYPE_MAP" :key="k" :label="label" :value="k" />
              </el-select>
            </el-form-item>
            <el-form-item label="提前(-)/滞后(+) 天数">
              <el-input-number v-model="depForm.lagDays" :step="1" class="!w-full" />
            </el-form-item>
          </div>
        </el-form>

        <div>
          <div class="mb-2 text-xs font-semibold text-slate-600">当前关联依赖（{{ currentTaskDeps.length }}）</div>
          <el-table :data="currentTaskDeps" border size="small">
            <el-table-column label="前置任务" min-width="140">
              <template #default="{ row }">
                {{ taskById[row.predecessorTaskId]?.wbsCode }} {{ taskById[row.predecessorTaskId]?.title || '#' + row.predecessorTaskId }}
              </template>
            </el-table-column>
            <el-table-column label="关系" width="90" align="center">
              <template #default="{ row }">{{ row.depType }} ({{ row.lagDays }}d)</template>
            </el-table-column>
            <el-table-column label="后置任务" min-width="140">
              <template #default="{ row }">
                {{ taskById[row.successorTaskId]?.wbsCode }} {{ taskById[row.successorTaskId]?.title || '#' + row.successorTaskId }}
              </template>
            </el-table-column>
            <el-table-column label="操作" width="70" align="center">
              <template #default="{ row }">
                <el-button link type="danger" size="small" @click="removeDependency(row.id)">移除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </div>
    </ResponsiveDialog>

    <!-- 工时填报弹窗 -->
    <ResponsiveDialog
      v-model="tsDialogVisible"
      :title="tsTask ? `填报工时：${tsTask.wbsCode} ${tsTask.title}` : '填报工时'"
      width="460px"
      confirm-text="提交工时"
      :loading="tsSaving"
      @confirm="submitTimesheet"
    >
      <el-form label-position="top">
        <el-form-item label="工作日期">
          <el-date-picker v-model="tsForm.workDate" type="date" value-format="YYYY-MM-DD" class="!w-full" />
        </el-form-item>
        <div class="grid grid-cols-2 gap-3">
          <el-form-item label="投入工时 (小时)">
            <el-input-number v-model="tsForm.hours" :min="0.5" :step="0.5" :precision="2" class="!w-full" />
          </el-form-item>
          <el-form-item label="时薪费率 (元/h)">
            <el-input-number v-model="tsForm.hourlyRate" :min="0" :step="20" :precision="2" class="!w-full" />
          </el-form-item>
        </div>
        <el-form-item label="工作内容备注">
          <el-input v-model="tsForm.note" type="textarea" :rows="2" placeholder="如：完成舵机零位校准" />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <!-- 项目工时日志弹窗 -->
    <ResponsiveDialog v-model="tsListVisible" title="项目工时台账" width="760px" :show-footer="false">
      <div v-loading="tsListLoading" class="space-y-3">
        <el-table :data="tsList" border stripe size="small">
          <el-table-column prop="workDate" label="日期" width="110" />
          <el-table-column label="任务" min-width="180">
            <template #default="{ row }">
              {{ row.taskWbsCode || taskById[row.taskId]?.wbsCode || '' }}
              {{ row.taskTitle || taskById[row.taskId]?.title || '#' + row.taskId }}
            </template>
          </el-table-column>
          <el-table-column label="人员" width="95">
            <template #default="{ row }">
              {{ row.userName || (row.userId ? userNameMap[row.userId] : '-') }}
            </template>
          </el-table-column>
          <el-table-column label="工时 / 费率" width="130" align="right">
            <template #default="{ row }">
              {{ toNum(row.hours) }}h × ¥{{ toNum(row.hourlyRate) }}
            </template>
          </el-table-column>
          <el-table-column prop="note" label="备注" min-width="140" />
          <el-table-column label="操作" width="70" align="center">
            <template #default="{ row }">
              <el-button v-permission="'pmp:task:log-time'" link type="danger" size="small" @click="handleDeleteTimesheet(row)">
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="flex justify-end">
          <el-pagination
            v-model:current-page="tsPage"
            :page-size="15"
            :total="tsTotal"
            layout="total, prev, pager, next"
            @current-change="loadTimesheetLogs"
          />
        </div>
      </div>
    </ResponsiveDialog>

    <MobileBottomActionBar :actions="mobileActions" :show-on-desktop="false" />
  
    <!-- 任务协作详情抽屉（评论/子任务Checklist/附件） -->
    <PmpTaskDetailDrawer v-model="detailDrawerVisible" :task="detailTask" />
  </div>
</template>
