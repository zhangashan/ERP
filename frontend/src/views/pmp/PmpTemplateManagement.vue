<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Eye, FolderPlus, Layers, Plus, RefreshCw, Trash2 } from 'lucide-vue-next'
import {
  applyPmpTemplate,
  createPmpTemplate,
  deletePmpTemplate,
  fetchPmpTemplateDetail,
  fetchPmpTemplates,
  updatePmpTemplate,
  type PmpProjectTemplate,
  type PmpTemplateTask
} from '@/api/pmpEnhancement'

const loading = ref(false)
const templates = ref<PmpProjectTemplate[]>([])
const filter = reactive({
  category: '',
  keyword: ''
})

// 预览 WBS 抽屉
const previewVisible = ref(false)
const previewTemplate = ref<PmpProjectTemplate | null>(null)

// 一键创建项目弹窗
const applyVisible = ref(false)
const applyTarget = ref<PmpProjectTemplate | null>(null)
const applying = ref(false)
const applyForm = reactive({
  projectName: '',
  projectCode: '',
  sponsorName: '',
  plannedStartDate: new Date().toISOString().slice(0, 10),
  budgetBac: 100000,
  charterSummary: ''
})

// 新建/编辑模板弹窗
const editVisible = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const tplForm = reactive({
  code: '',
  name: '',
  category: '新品研发',
  description: '',
  defaultDurationDays: 45,
  tasks: [] as PmpTemplateTask[]
})

const CATEGORIES = ['新品研发', '客户交付', '硬件量产', '通用项目']

async function loadTemplates() {
  loading.value = true
  try {
    templates.value = await fetchPmpTemplates({
      category: filter.category || undefined,
      keyword: filter.keyword || undefined
    })
  } finally {
    loading.value = false
  }
}

async function openPreview(tpl: PmpProjectTemplate) {
  previewTemplate.value = await fetchPmpTemplateDetail(tpl.id)
  previewVisible.value = true
}

function openApply(tpl: PmpProjectTemplate) {
  applyTarget.value = tpl
  applyForm.projectName = tpl.name.replace(/模板$/, '') + ' - ' + new Date().toISOString().slice(0, 10)
  applyForm.projectCode = ''
  applyForm.sponsorName = ''
  applyForm.plannedStartDate = new Date().toISOString().slice(0, 10)
  applyForm.budgetBac = 100000
  applyForm.charterSummary = ''
  applyVisible.value = true
}

async function handleApply() {
  if (!applyTarget.value) return
  if (!applyForm.projectName.trim()) return ElMessage.warning('请填写新项目名称')
  applying.value = true
  try {
    const res = await applyPmpTemplate(applyTarget.value.id, {
      projectName: applyForm.projectName.trim(),
      projectCode: applyForm.projectCode.trim() || undefined,
      sponsorName: applyForm.sponsorName.trim() || undefined,
      plannedStartDate: applyForm.plannedStartDate,
      budgetBac: Number(applyForm.budgetBac) || 0,
      charterSummary: applyForm.charterSummary.trim() || undefined
    })
    ElMessage.success('已按模板创建项目「' + res.project.name + '」，自动生成 ' + res.createdTaskCount + ' 个标准 WBS 节点！')
    applyVisible.value = false
  } finally {
    applying.value = false
  }
}

function openCreateTemplate() {
  editingId.value = null
  tplForm.code = ''
  tplForm.name = ''
  tplForm.category = '新品研发'
  tplForm.description = ''
  tplForm.defaultDurationDays = 45
  tplForm.tasks = [
    { parentWbsCode: '', wbsCode: '1', title: '启动与规划阶段', taskType: 'PHASE', priority: 'HIGH', offsetStartDays: 0, durationDays: 10, plannedHours: 0 },
    { parentWbsCode: '1', wbsCode: '1.1', title: '需求评审与方案确认', taskType: 'TASK', priority: 'HIGH', offsetStartDays: 0, durationDays: 5, plannedHours: 24 },
    { parentWbsCode: '1', wbsCode: '1.2', title: '立项评审里程碑', taskType: 'MILESTONE', priority: 'CRITICAL', offsetStartDays: 10, durationDays: 0, plannedHours: 0 }
  ]
  editVisible.value = true
}

async function openEditTemplate(tpl: PmpProjectTemplate) {
  const detail = await fetchPmpTemplateDetail(tpl.id)
  editingId.value = detail.id
  tplForm.code = detail.code
  tplForm.name = detail.name
  tplForm.category = detail.category
  tplForm.description = detail.description ?? ''
  tplForm.defaultDurationDays = detail.defaultDurationDays
  tplForm.tasks = (detail.tasks ?? []).map((t) => ({
    parentWbsCode: t.parentWbsCode ?? '',
    wbsCode: t.wbsCode,
    title: t.title,
    taskType: t.taskType,
    priority: t.priority,
    offsetStartDays: Number(t.offsetStartDays),
    durationDays: Number(t.durationDays),
    plannedHours: Number(t.plannedHours)
  }))
  editVisible.value = true
}

function addTaskRow() {
  const nextIdx = tplForm.tasks.length + 1
  tplForm.tasks.push({
    parentWbsCode: '',
    wbsCode: String(nextIdx),
    title: '',
    taskType: 'TASK',
    priority: 'MEDIUM',
    offsetStartDays: 0,
    durationDays: 5,
    plannedHours: 16
  })
}

function removeTaskRow(idx: number) {
  if (tplForm.tasks.length > 1) tplForm.tasks.splice(idx, 1)
}

async function saveTemplate() {
  if (!tplForm.name.trim()) return ElMessage.warning('请填写模板名称')
  const validTasks = tplForm.tasks.filter((t) => t.wbsCode.trim() && t.title.trim())
  if (validTasks.length === 0) return ElMessage.warning('请至少填写一条有效 WBS 节点')
  saving.value = true
  try {
    const payload = {
      code: tplForm.code.trim() || undefined,
      name: tplForm.name.trim(),
      category: tplForm.category,
      description: tplForm.description.trim() || undefined,
      defaultDurationDays: Number(tplForm.defaultDurationDays) || 30,
      tasks: validTasks.map((t, i) => ({
        ...t,
        parentWbsCode: t.parentWbsCode?.trim() || null,
        sortOrder: i + 1
      }))
    }
    if (editingId.value) {
      await updatePmpTemplate(editingId.value, payload)
      ElMessage.success('模板已更新')
    } else {
      await createPmpTemplate(payload)
      ElMessage.success('自定义模板已创建')
    }
    editVisible.value = false
    loadTemplates()
  } finally {
    saving.value = false
  }
}

async function handleDelete(tpl: PmpProjectTemplate) {
  await ElMessageBox.confirm('确认删除自定义模板「' + tpl.name + '」？', '删除确认', { type: 'warning' })
  await deletePmpTemplate(tpl.id)
  ElMessage.success('已删除')
  loadTemplates()
}

onMounted(loadTemplates)
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">PMP 项目模板库</h2>
        <p class="text-xs text-slate-500 mt-0.5">内置新品研发、客户交付、硬件量产标准模板并支持自定义，一键生成新项目的 WBS 任务树与里程碑</p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="loadTemplates"><RefreshCw class="w-4 h-4 mr-1" />刷新</el-button>
        <el-button type="primary" @click="openCreateTemplate"><Plus class="w-4 h-4 mr-1" />新建自定义模板</el-button>
      </div>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100 space-y-4">
      <div class="flex flex-wrap items-center gap-3">
        <el-select v-model="filter.category" placeholder="全部分类" clearable class="w-40" @change="loadTemplates">
          <el-option v-for="c in CATEGORIES" :key="c" :label="c" :value="c" />
        </el-select>
        <el-input v-model="filter.keyword" placeholder="搜索模板名称 / 编码" clearable class="w-60" @keyup.enter="loadTemplates" />
        <el-button type="primary" plain @click="loadTemplates">筛选</el-button>
      </div>

      <div v-loading="loading" class="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
        <div
          v-for="tpl in templates"
          :key="tpl.id"
          class="rounded-xl border border-slate-200 p-4 flex flex-col justify-between hover:shadow-md transition-shadow bg-white"
        >
          <div class="space-y-2">
            <div class="flex items-start justify-between gap-2">
              <div class="flex items-center gap-2">
                <Layers class="w-5 h-5 text-indigo-500 shrink-0" />
                <h3 class="font-semibold text-slate-800">{{ tpl.name }}</h3>
              </div>
              <el-tag :type="tpl.isBuiltin === 1 ? 'success' : 'info'" size="small">
                {{ tpl.isBuiltin === 1 ? '内置标准' : '自定义' }}
              </el-tag>
            </div>
            <div class="flex items-center gap-2 text-xs text-slate-500">
              <el-tag size="small" effect="plain">{{ tpl.category }}</el-tag>
              <span class="font-mono">{{ tpl.code }}</span>
            </div>
            <p class="text-xs text-slate-600 line-clamp-2 min-h-[32px]">{{ tpl.description || '标准项目 WBS 模板' }}</p>
            <div class="grid grid-cols-3 gap-2 rounded-lg bg-slate-50 p-2 text-center text-xs">
              <div>
                <div class="text-slate-400">周期</div>
                <div class="font-semibold text-slate-700">{{ tpl.defaultDurationDays }} 天</div>
              </div>
              <div>
                <div class="text-slate-400">WBS 节点</div>
                <div class="font-semibold text-slate-700">{{ tpl.taskCount || 0 }} 个</div>
              </div>
              <div>
                <div class="text-slate-400">里程碑</div>
                <div class="font-semibold text-indigo-600">{{ tpl.milestoneCount || 0 }} 个</div>
              </div>
            </div>
          </div>

          <div class="flex items-center justify-between pt-3 mt-3 border-t border-slate-100">
            <div class="flex items-center gap-1">
              <el-button link type="primary" size="small" @click="openPreview(tpl)">
                <Eye class="w-3.5 h-3.5 mr-0.5" />预览 WBS
              </el-button>
              <el-button link type="info" size="small" @click="openEditTemplate(tpl)">编辑</el-button>
              <el-button v-if="tpl.isBuiltin !== 1" link type="danger" size="small" @click="handleDelete(tpl)">删除</el-button>
            </div>
            <el-button type="primary" size="small" @click="openApply(tpl)">
              <FolderPlus class="w-3.5 h-3.5 mr-1" />一键创建项目
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 预览模板 WBS 抽屉 -->
    <el-drawer v-model="previewVisible" :title="'模板 WBS 结构预览：' + (previewTemplate?.name || '')" size="620px">
      <div v-if="previewTemplate" class="space-y-3">
        <p class="text-xs text-slate-500">{{ previewTemplate.description }}</p>
        <el-table :data="previewTemplate.tasks || []" border size="small">
          <el-table-column prop="wbsCode" label="WBS" width="80" />
          <el-table-column prop="title" label="节点标题" min-width="170" />
          <el-table-column label="类型" width="95" align="center">
            <template #default="{ row }">
              <el-tag :type="row.taskType === 'MILESTONE' ? 'warning' : row.taskType === 'PHASE' ? 'info' : 'primary'" size="small">
                {{ row.taskType === 'MILESTONE' ? '里程碑' : row.taskType === 'PHASE' ? '阶段' : '任务' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="偏移 / 工期" width="110" align="center">
            <template #default="{ row }">D+{{ row.offsetStartDays }} / {{ row.durationDays }}天</template>
          </el-table-column>
          <el-table-column label="计划工时" width="85" align="right">
            <template #default="{ row }">{{ Number(row.plannedHours) }}h</template>
          </el-table-column>
        </el-table>
      </div>
    </el-drawer>

    <!-- 一键按模板创建项目弹窗 -->
    <el-dialog v-model="applyVisible" :title="'基于模板创建项目：' + (applyTarget?.name || '')" width="560px" destroy-on-close>
      <el-form label-width="104px">
        <el-form-item label="新项目名称" required>
          <el-input v-model="applyForm.projectName" />
        </el-form-item>
        <el-form-item label="项目编码">
          <el-input v-model="applyForm.projectCode" placeholder="留空自动生成 PRJ..." />
        </el-form-item>
        <el-form-item label="计划开工日" required>
          <el-date-picker v-model="applyForm.plannedStartDate" type="date" value-format="YYYY-MM-DD" class="w-full" />
        </el-form-item>
        <el-form-item label="预算 BAC (¥)">
          <el-input-number v-model="applyForm.budgetBac" :min="0" :precision="2" class="w-full" />
        </el-form-item>
        <el-form-item label="项目发起人">
          <el-input v-model="applyForm.sponsorName" placeholder="选填" />
        </el-form-item>
        <el-form-item label="章程摘要">
          <el-input v-model="applyForm.charterSummary" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="applyVisible = false">取消</el-button>
        <el-button type="primary" :loading="applying" @click="handleApply">立即生成项目与 WBS</el-button>
      </template>
    </el-dialog>

    <!-- 新建/编辑模板弹窗 -->
    <el-dialog v-model="editVisible" :title="editingId ? '编辑项目模板' : '新建自定义项目模板'" width="920px" destroy-on-close>
      <el-form label-width="96px">
        <div class="grid grid-cols-1 md:grid-cols-3 gap-3">
          <el-form-item label="模板名称" required>
            <el-input v-model="tplForm.name" />
          </el-form-item>
          <el-form-item label="分类" required>
            <el-select v-model="tplForm.category" allow-create filterable class="w-full">
              <el-option v-for="c in CATEGORIES" :key="c" :label="c" :value="c" />
            </el-select>
          </el-form-item>
          <el-form-item label="默认周期(天)">
            <el-input-number v-model="tplForm.defaultDurationDays" :min="1" class="w-full" />
          </el-form-item>
        </div>
        <el-form-item label="模板说明">
          <el-input v-model="tplForm.description" />
        </el-form-item>

        <div class="flex items-center justify-between mb-2">
          <span class="text-sm font-medium text-slate-700">标准 WBS 任务树节点</span>
          <el-button size="small" type="primary" plain @click="addTaskRow"><Plus class="w-3.5 h-3.5 mr-1" />添加节点</el-button>
        </div>
        <el-table :data="tplForm.tasks" border size="small">
          <el-table-column label="父WBS" width="85">
            <template #default="{ row }"><el-input v-model="row.parentWbsCode" size="small" placeholder="根留空" /></template>
          </el-table-column>
          <el-table-column label="WBS码" width="85">
            <template #default="{ row }"><el-input v-model="row.wbsCode" size="small" /></template>
          </el-table-column>
          <el-table-column label="节点标题" min-width="170">
            <template #default="{ row }"><el-input v-model="row.title" size="small" /></template>
          </el-table-column>
          <el-table-column label="类型" width="115">
            <template #default="{ row }">
              <el-select v-model="row.taskType" size="small" class="w-full">
                <el-option label="阶段" value="PHASE" />
                <el-option label="任务" value="TASK" />
                <el-option label="里程碑" value="MILESTONE" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="偏移(天)" width="90">
            <template #default="{ row }"><el-input-number v-model="row.offsetStartDays" :min="0" size="small" controls-position="right" class="w-full" /></template>
          </el-table-column>
          <el-table-column label="工期(天)" width="90">
            <template #default="{ row }"><el-input-number v-model="row.durationDays" :min="0" size="small" controls-position="right" class="w-full" /></template>
          </el-table-column>
          <el-table-column label="工时(h)" width="90">
            <template #default="{ row }"><el-input-number v-model="row.plannedHours" :min="0" size="small" controls-position="right" class="w-full" /></template>
          </el-table-column>
          <el-table-column label="删" width="46" align="center">
            <template #default="{ $index }">
              <el-button link type="danger" @click="removeTaskRow($index)"><Trash2 class="w-3.5 h-3.5" /></el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveTemplate">保存模板</el-button>
      </template>
    </el-dialog>
  </div>
</template>
