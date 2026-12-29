<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as echarts from 'echarts'
import { AlertTriangle, CheckCircle2, Flame, Play, Plus, RefreshCw, Trash2, Users } from 'lucide-vue-next'
import {
  assignTasksToSprint,
  completeSprint,
  createSprint,
  deleteSprint,
  fetchResourceWorkload,
  fetchSprintBoard,
  fetchSprintBurndown,
  removeTaskFromSprint,
  startSprint,
  updateMemberCapacity,
  updateSprintTaskPoints,
  type MemberWorkloadRow,
  type PmpSprint,
  type ResourceWorkloadResult,
  type SprintBoardResult,
  type SprintBurndownResult,
  type SprintTaskItem
} from '@/api/pmpEnhancement'
import { fetchPmpProjects } from '@/api/pmp'
import type { PmpProject } from '@/types/pmp'

const activeTab = ref<'workload' | 'sprint'>('workload')
const projects = ref<PmpProject[]>([])

// ============================================================================
// Tab 1: 成员资源负载与过载预警
// ============================================================================
const wlLoading = ref(false)
const wlData = ref<ResourceWorkloadResult | null>(null)
const wlQuery = reactive({
  startDate: new Date().toISOString().slice(0, 10),
  weeks: 6,
  projectId: undefined as number | undefined
})
const wlChartRef = ref<HTMLDivElement | null>(null)
let wlChart: echarts.ECharts | null = null

// 容量编辑弹窗
const capVisible = ref(false)
const capMember = ref<MemberWorkloadRow | null>(null)
const capHours = ref(40)
const capSaving = ref(false)

async function loadWorkload() {
  wlLoading.value = true
  try {
    wlData.value = await fetchResourceWorkload({
      startDate: wlQuery.startDate || undefined,
      weeks: wlQuery.weeks,
      projectId: wlQuery.projectId
    })
    await nextTick()
    renderWorkloadChart()
  } finally {
    wlLoading.value = false
  }
}

function renderWorkloadChart() {
  if (!wlChartRef.value || !wlData.value) return
  if (!wlChart) wlChart = echarts.init(wlChartRef.value)
  const members = wlData.value.members
  wlChart.setOption({
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    legend: { top: 0 },
    grid: { left: 50, right: 24, top: 32, bottom: 36 },
    xAxis: { type: 'category', data: members.map((m) => m.displayName) },
    yAxis: { type: 'value', name: '工时(h)' },
    series: [
      {
        name: '峰值周排期工时',
        type: 'bar',
        barWidth: 28,
        data: members.map((m) => ({
          value: Number(m.peakWeekHours),
          itemStyle: { color: m.overloaded ? '#ef4444' : '#3b82f6', borderRadius: [4, 4, 0, 0] }
        }))
      },
      {
        name: '每周工时上限',
        type: 'line',
        smooth: false,
        data: members.map((m) => Number(m.weeklyHoursLimit)),
        lineStyle: { type: 'dashed', color: '#f59e0b', width: 2 },
        itemStyle: { color: '#f59e0b' }
      }
    ]
  })
}

function heatCellClass(loadPct: number, overloaded: boolean): string {
  if (overloaded) return 'bg-rose-100 text-rose-700 font-bold border border-rose-300'
  if (loadPct >= 80) return 'bg-amber-100 text-amber-800 font-semibold'
  if (loadPct >= 40) return 'bg-emerald-50 text-emerald-700'
  if (loadPct > 0) return 'bg-sky-50 text-sky-700'
  return 'bg-slate-50 text-slate-400'
}

function openCapDialog(row: MemberWorkloadRow) {
  capMember.value = row
  capHours.value = Number(row.weeklyHoursLimit) || 40
  capVisible.value = true
}

async function saveCapacity() {
  if (!capMember.value) return
  capSaving.value = true
  try {
    await updateMemberCapacity(capMember.value.userId, Number(capHours.value))
    ElMessage.success('已更新 ' + capMember.value.displayName + ' 的每周工时上限')
    capVisible.value = false
    loadWorkload()
  } finally {
    capSaving.value = false
  }
}

// ============================================================================
// Tab 2: 敏捷迭代 (Sprint) 与待办池 (Backlog)
// ============================================================================
const sprintProjectId = ref<number | undefined>(undefined)
const sprintLoading = ref(false)
const board = ref<SprintBoardResult | null>(null)
const selectedBacklog = ref<SprintTaskItem[]>([])
const targetSprintId = ref<number | null>(null)

// 创建迭代弹窗
const sprintDialogVisible = ref(false)
const sprintSaving = ref(false)
const sprintForm = reactive({
  name: '',
  goal: '',
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10)
})

// 燃尽图弹窗
const burnVisible = ref(false)
const burnData = ref<SprintBurndownResult | null>(null)
const burnChartRef = ref<HTMLDivElement | null>(null)
let burnChart: echarts.ECharts | null = null

const SPRINT_STATUS_META: Record<string, { label: string; type: 'info' | 'primary' | 'success' }> = {
  PLANNING: { label: '规划中', type: 'info' },
  ACTIVE: { label: '进行中', type: 'primary' },
  COMPLETED: { label: '已完成', type: 'success' }
}

async function loadSprintBoard() {
  if (!sprintProjectId.value) return
  sprintLoading.value = true
  try {
    board.value = await fetchSprintBoard(sprintProjectId.value)
    if (!targetSprintId.value && board.value.sprints.length > 0) {
      const openSp = board.value.sprints.find((s) => s.status !== 'COMPLETED')
      targetSprintId.value = openSp ? openSp.id : board.value.sprints[0].id
    }
  } finally {
    sprintLoading.value = false
  }
}

function openCreateSprint() {
  if (!sprintProjectId.value) return ElMessage.warning('请先选择项目')
  const count = (board.value?.sprints.length ?? 0) + 1
  sprintForm.name = 'Sprint ' + count
  sprintForm.goal = ''
  sprintForm.startDate = new Date().toISOString().slice(0, 10)
  sprintForm.endDate = new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10)
  sprintDialogVisible.value = true
}

async function handleCreateSprint() {
  if (!sprintProjectId.value || !sprintForm.name.trim()) return ElMessage.warning('请填写迭代名称')
  sprintSaving.value = true
  try {
    await createSprint({
      projectId: sprintProjectId.value,
      name: sprintForm.name.trim(),
      goal: sprintForm.goal.trim() || undefined,
      startDate: sprintForm.startDate,
      endDate: sprintForm.endDate
    })
    ElMessage.success('迭代已创建')
    sprintDialogVisible.value = false
    loadSprintBoard()
  } finally {
    sprintSaving.value = false
  }
}

async function handleStartSprint(sp: PmpSprint) {
  await startSprint(sp.id)
  ElMessage.success('迭代「' + sp.name + '」已启动')
  loadSprintBoard()
}

async function handleCompleteSprint(sp: PmpSprint) {
  await ElMessageBox.confirm(
    '完成迭代「' + sp.name + '」后，未完成的任务将自动移回 Backlog 待办池。确认继续？',
    '完成迭代',
    { type: 'warning' }
  )
  await completeSprint(sp.id)
  ElMessage.success('迭代已完成')
  loadSprintBoard()
}

async function handleDeleteSprint(sp: PmpSprint) {
  await ElMessageBox.confirm('确认删除迭代「' + sp.name + '」？迭代内任务将回到 Backlog。', '删除确认', { type: 'warning' })
  await deleteSprint(sp.id)
  ElMessage.success('迭代已删除')
  loadSprintBoard()
}

async function handleMoveToSprint() {
  if (!targetSprintId.value) return ElMessage.warning('请先选择目标迭代')
  if (selectedBacklog.value.length === 0) return ElMessage.warning('请在待办池勾选任务')
  board.value = await assignTasksToSprint(
    targetSprintId.value,
    selectedBacklog.value.map((t) => t.taskId),
    3
  )
  selectedBacklog.value = []
  ElMessage.success('已移入目标迭代')
}

async function handleRemoveFromSprint(sprintId: number, taskId: number) {
  board.value = await removeTaskFromSprint(sprintId, taskId)
  ElMessage.success('已移回待办池')
}

async function handleUpdatePoints(sprintId: number, taskId: number, pts: number) {
  if (!pts || pts < 1) return
  board.value = await updateSprintTaskPoints(sprintId, taskId, pts)
}

async function openBurndown(sp: PmpSprint) {
  burnData.value = await fetchSprintBurndown(sp.id)
  burnVisible.value = true
  await nextTick()
  if (!burnChartRef.value || !burnData.value) return
  if (burnChart) burnChart.dispose()
  burnChart = echarts.init(burnChartRef.value)
  burnChart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { top: 0 },
    grid: { left: 46, right: 20, top: 32, bottom: 30 },
    xAxis: { type: 'category', data: burnData.value.dates },
    yAxis: { type: 'value', name: '剩余故事点' },
    series: [
      {
        name: '理想剩余曲线',
        type: 'line',
        data: burnData.value.ideal,
        lineStyle: { type: 'dashed', color: '#94a3b8' },
        itemStyle: { color: '#94a3b8' }
      },
      {
        name: '实际剩余故事点',
        type: 'line',
        smooth: false,
        data: burnData.value.actual,
        lineStyle: { color: '#4f46e5', width: 2.5 },
        itemStyle: { color: '#4f46e5' },
        areaStyle: { color: 'rgba(79,70,229,0.08)' }
      }
    ]
  })
}

watch(activeTab, async (v) => {
  if (v === 'workload') {
    await nextTick()
    wlChart?.resize()
    renderWorkloadChart()
  } else if (v === 'sprint' && sprintProjectId.value) {
    loadSprintBoard()
  }
})

onMounted(async () => {
  const projRes = await fetchPmpProjects({ page: 1, pageSize: 100 })
  projects.value = projRes.list ?? []
  if (projects.value.length > 0) {
    sprintProjectId.value = projects.value[0].id
  }
  await Promise.all([loadWorkload(), sprintProjectId.value ? loadSprintBoard() : Promise.resolve()])
})

onBeforeUnmount(() => {
  wlChart?.dispose()
  burnChart?.dispose()
})
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">成员资源负载与敏捷迭代规划</h2>
        <p class="text-xs text-slate-500 mt-0.5">按成员统计各周排期工时与过载热力预警，同时提供敏捷迭代(Sprint)、待办池(Backlog)与燃尽图管理</p>
      </div>
      <el-button @click="activeTab === 'workload' ? loadWorkload() : loadSprintBoard()">
        <RefreshCw class="w-4 h-4 mr-1" />刷新
      </el-button>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <el-tabs v-model="activeTab">
        <!-- Tab 1: 成员资源负载视图 -->
        <el-tab-pane name="workload">
          <template #label>
            <span class="inline-flex items-center gap-1.5"><Users class="w-4 h-4 text-indigo-500" />成员每周资源负载热力图</span>
          </template>

          <div class="flex flex-wrap items-center gap-3 mb-4">
            <el-date-picker v-model="wlQuery.startDate" type="date" value-format="YYYY-MM-DD" placeholder="起始周日期" class="w-40" @change="loadWorkload" />
            <el-select v-model="wlQuery.weeks" class="w-28" @change="loadWorkload">
              <el-option label="近 4 周" :value="4" />
              <el-option label="近 6 周" :value="6" />
              <el-option label="近 8 周" :value="8" />
            </el-select>
            <el-select v-model="wlQuery.projectId" placeholder="全部项目汇总" clearable class="w-52" @change="loadWorkload">
              <el-option v-for="p in projects" :key="p.id" :label="p.code + ' - ' + p.name" :value="p.id" />
            </el-select>
            <el-button type="primary" plain @click="loadWorkload">重新计算</el-button>
          </div>

          <div v-loading="wlLoading" class="space-y-4">
            <div class="grid grid-cols-2 md:grid-cols-4 gap-3">
              <div class="rounded-xl border border-slate-200 p-3 bg-slate-50/70">
                <div class="text-xs text-slate-500">统计成员数</div>
                <div class="text-xl font-bold text-slate-800 mt-1">{{ wlData?.summary.memberCount || 0 }} 人</div>
              </div>
              <div class="rounded-xl border border-rose-200 p-3 bg-rose-50/60">
                <div class="text-xs text-rose-600">过载预警成员</div>
                <div class="text-xl font-bold text-rose-700 mt-1">{{ wlData?.summary.overloadedMembers || 0 }} 人</div>
              </div>
              <div class="rounded-xl border border-amber-200 p-3 bg-amber-50/60">
                <div class="text-xs text-amber-700">超负荷周次单元格</div>
                <div class="text-xl font-bold text-amber-800 mt-1">{{ wlData?.summary.overloadedCells || 0 }} 次</div>
              </div>
              <div class="rounded-xl border border-indigo-200 p-3 bg-indigo-50/60">
                <div class="text-xs text-indigo-700">区间排期总工时</div>
                <div class="text-xl font-bold text-indigo-800 mt-1">{{ Number(wlData?.summary.totalScheduledHours || 0).toFixed(1) }} h</div>
              </div>
            </div>

            <div class="rounded-xl border border-slate-200 p-3">
              <div class="text-sm font-semibold text-slate-700 mb-2">成员峰值周工时 vs 标准上限对比</div>
              <div ref="wlChartRef" class="w-full h-56" />
            </div>

            <el-table :data="wlData?.members || []" border stripe row-key="userId">
              <el-table-column type="expand">
                <template #default="{ row }">
                  <div class="p-3 bg-slate-50">
                    <div class="text-xs font-semibold text-slate-600 mb-2">
                      {{ row.displayName }} 当前进行中/未完成任务（{{ row.tasks.length }} 项）
                    </div>
                    <el-table :data="row.tasks" size="small" border>
                      <el-table-column prop="projectName" label="所属项目" width="150" />
                      <el-table-column prop="wbsCode" label="WBS" width="75" />
                      <el-table-column prop="title" label="任务名称" min-width="180" />
                      <el-table-column label="计划周期" width="185">
                        <template #default="{ row: t }">{{ t.plannedStart || '-' }} ~ {{ t.plannedEnd || '-' }}</template>
                      </el-table-column>
                      <el-table-column label="计划工时" width="90" align="right">
                        <template #default="{ row: t }">{{ Number(t.plannedHours) }}h</template>
                      </el-table-column>
                      <el-table-column prop="status" label="状态" width="100" />
                    </el-table>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="成员" width="150" fixed="left">
                <template #default="{ row }">
                  <div class="flex items-center gap-1.5">
                    <span class="font-medium text-slate-800">{{ row.displayName }}</span>
                    <el-tag v-if="row.overloaded" type="danger" size="small">过载</el-tag>
                  </div>
                  <div class="text-[11px] text-slate-400">
                    上限 {{ Number(row.weeklyHoursLimit) }}h/周
                    <el-button link type="primary" size="small" class="!text-[11px] !p-0 ml-1" @click="openCapDialog(row)">调整</el-button>
                  </div>
                </template>
              </el-table-column>
              <el-table-column
                v-for="(col, idx) in wlData?.weekColumns || []"
                :key="col.key"
                :label="col.label"
                min-width="105"
                align="center"
              >
                <template #default="{ row }">
                  <div
                    v-if="row.weeks[idx]"
                    class="rounded-md py-1 px-1.5 text-xs"
                    :class="heatCellClass(Number(row.weeks[idx].loadPct), row.weeks[idx].overloaded)"
                  >
                    <div>{{ Number(row.weeks[idx].hours).toFixed(1) }}h</div>
                    <div class="text-[10px] opacity-80">{{ Number(row.weeks[idx].loadPct).toFixed(0) }}%</div>
                  </div>
                </template>
              </el-table-column>
              <el-table-column label="区间合计" width="95" align="right" fixed="right">
                <template #default="{ row }"><strong>{{ Number(row.totalHours).toFixed(1) }}h</strong></template>
              </el-table-column>
            </el-table>
          </div>
        </el-tab-pane>

        <!-- Tab 2: 敏捷迭代 Sprint & Backlog -->
        <el-tab-pane name="sprint">
          <template #label>
            <span class="inline-flex items-center gap-1.5"><Flame class="w-4 h-4 text-orange-500" />敏捷迭代 (Sprint) 与待办池 (Backlog)</span>
          </template>

          <div class="flex flex-wrap items-center justify-between gap-3 mb-4">
            <div class="flex items-center gap-2">
              <span class="text-sm text-slate-600">当前项目：</span>
              <el-select v-model="sprintProjectId" class="w-64" placeholder="选择项目" @change="loadSprintBoard">
                <el-option v-for="p in projects" :key="p.id" :label="p.code + ' - ' + p.name" :value="p.id" />
              </el-select>
            </div>
            <el-button type="primary" @click="openCreateSprint">
              <Plus class="w-4 h-4 mr-1" />新建迭代 (Sprint)
            </el-button>
          </div>

          <div v-loading="sprintLoading" class="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <!-- 左侧：待办池 Backlog -->
            <div class="lg:col-span-5 rounded-xl border border-slate-200 p-3 space-y-3 bg-slate-50/40">
              <div class="flex items-center justify-between">
                <h3 class="text-sm font-semibold text-slate-800">Backlog 待办池 ({{ board?.backlog.length || 0 }})</h3>
                <div class="flex items-center gap-1.5">
                  <el-select v-model="targetSprintId" size="small" placeholder="目标迭代" class="w-32">
                    <el-option
                      v-for="sp in (board?.sprints || []).filter((s) => s.status !== 'COMPLETED')"
                      :key="sp.id"
                      :label="sp.name"
                      :value="sp.id"
                    />
                  </el-select>
                  <el-button size="small" type="primary" :disabled="selectedBacklog.length === 0" @click="handleMoveToSprint">
                    移入迭代 ({{ selectedBacklog.length }})
                  </el-button>
                </div>
              </div>

              <el-table
                :data="board?.backlog || []"
                size="small"
                border
                max-height="520"
                @selection-change="(rows: SprintTaskItem[]) => (selectedBacklog = rows)"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="wbsCode" label="WBS" width="65" />
                <el-table-column prop="title" label="任务" min-width="140" />
                <el-table-column prop="assigneeName" label="负责人" width="85">
                  <template #default="{ row }">{{ row.assigneeName || '-' }}</template>
                </el-table-column>
                <el-table-column prop="status" label="状态" width="90" />
              </el-table>
            </div>

            <!-- 右侧：Sprint 列表与任务 -->
            <div class="lg:col-span-7 space-y-3">
              <div v-if="(board?.sprints || []).length === 0" class="rounded-xl border border-dashed border-slate-300 p-10 text-center text-sm text-slate-400">
                当前项目暂无迭代，点击右上角「新建迭代 (Sprint)」开始规划
              </div>
              <div
                v-for="sp in board?.sprints || []"
                :key="sp.id"
                class="rounded-xl border border-slate-200 p-3.5 bg-white space-y-2.5"
              >
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <div class="flex items-center gap-2">
                    <span class="font-semibold text-slate-800">{{ sp.name }}</span>
                    <el-tag :type="SPRINT_STATUS_META[sp.status]?.type || 'info'" size="small">
                      {{ SPRINT_STATUS_META[sp.status]?.label || sp.status }}
                    </el-tag>
                    <span class="text-xs text-slate-500">{{ sp.startDate }} ~ {{ sp.endDate }}</span>
                  </div>
                  <div class="flex items-center gap-1">
                    <el-button size="small" plain @click="openBurndown(sp)">燃尽图</el-button>
                    <el-button v-if="sp.status === 'PLANNING'" size="small" type="primary" @click="handleStartSprint(sp)">
                      <Play class="w-3.5 h-3.5 mr-0.5" />启动
                    </el-button>
                    <el-button v-if="sp.status === 'ACTIVE'" size="small" type="success" @click="handleCompleteSprint(sp)">
                      <CheckCircle2 class="w-3.5 h-3.5 mr-0.5" />完成
                    </el-button>
                    <el-button link type="danger" size="small" @click="handleDeleteSprint(sp)">
                      <Trash2 class="w-3.5 h-3.5" />
                    </el-button>
                  </div>
                </div>
                <div v-if="sp.goal" class="text-xs text-slate-500">目标：{{ sp.goal }}</div>
                <div class="flex items-center gap-4 text-xs text-slate-600">
                  <span>任务：{{ sp.doneCount }}/{{ sp.taskCount }}</span>
                  <span>故事点：<strong>{{ sp.donePoints }} / {{ sp.totalPoints }} SP</strong></span>
                </div>

                <el-table :data="sp.tasks" size="small" border>
                  <el-table-column prop="wbsCode" label="WBS" width="65" />
                  <el-table-column prop="title" label="任务标题" min-width="160" />
                  <el-table-column prop="assigneeName" label="负责人" width="85">
                    <template #default="{ row }">{{ row.assigneeName || '-' }}</template>
                  </el-table-column>
                  <el-table-column prop="status" label="状态" width="95" />
                  <el-table-column label="故事点(SP)" width="110" align="center">
                    <template #default="{ row }">
                      <el-input-number
                        :model-value="row.storyPoints || 3"
                        :min="1"
                        :max="100"
                        size="small"
                        controls-position="right"
                        class="w-full"
                        @change="(val: number | undefined) => val && handleUpdatePoints(sp.id, row.taskId, val)"
                      />
                    </template>
                  </el-table-column>
                  <el-table-column label="移出" width="65" align="center">
                    <template #default="{ row }">
                      <el-button v-if="sp.status !== 'COMPLETED'" link type="warning" size="small" @click="handleRemoveFromSprint(sp.id, row.taskId)">
                        退回
                      </el-button>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>

    <!-- 调整每周工时上限弹窗 -->
    <el-dialog v-model="capVisible" title="调整成员每周标准工时上限" width="400px">
      <div class="space-y-3">
        <div class="text-sm text-slate-600">成员：<strong>{{ capMember?.displayName }}</strong></div>
        <el-input-number v-model="capHours" :min="8" :max="80" :step="2" class="w-full" />
      </div>
      <template #footer>
        <el-button @click="capVisible = false">取消</el-button>
        <el-button type="primary" :loading="capSaving" @click="saveCapacity">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新建迭代弹窗 -->
    <el-dialog v-model="sprintDialogVisible" title="新建敏捷迭代 (Sprint)" width="480px" destroy-on-close>
      <el-form label-width="88px">
        <el-form-item label="迭代名称" required>
          <el-input v-model="sprintForm.name" placeholder="例如 Sprint 1" />
        </el-form-item>
        <el-form-item label="起止日期" required>
          <div class="grid grid-cols-2 gap-2 w-full">
            <el-date-picker v-model="sprintForm.startDate" type="date" value-format="YYYY-MM-DD" />
            <el-date-picker v-model="sprintForm.endDate" type="date" value-format="YYYY-MM-DD" />
          </div>
        </el-form-item>
        <el-form-item label="迭代目标">
          <el-input v-model="sprintForm.goal" type="textarea" :rows="2" placeholder="本迭代核心交付目标" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="sprintDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="sprintSaving" @click="handleCreateSprint">创建迭代</el-button>
      </template>
    </el-dialog>

    <!-- 迭代燃尽图弹窗 -->
    <el-dialog v-model="burnVisible" :title="'迭代燃尽图：' + (burnData?.sprintName || '')" width="680px">
      <div class="text-xs text-slate-500 mb-2">总规划故事点：<strong>{{ burnData?.totalPoints || 0 }} SP</strong></div>
      <div ref="burnChartRef" class="w-full h-72" />
    </el-dialog>
  </div>
</template>
