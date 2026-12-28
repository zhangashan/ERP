<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { BookOpen, Eye, Pencil, Plus, RefreshCw, Tag, Trash2 } from 'lucide-vue-next'
import {
  createPmpLesson,
  deletePmpLesson,
  fetchPmpLessons,
  fetchPmpProjects,
  updatePmpLesson
} from '@/api/pmp'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import {
  LESSON_CATEGORY_MAP,
  PMP_PHASE_MAP,
  type LessonCategory,
  type PmpLesson,
  type PmpLessonPayload,
  type PmpPhase,
  type PmpProject
} from '@/types/pmp'

const loading = ref(false)
const list = ref<PmpLesson[]>([])
const total = ref(0)
const projects = ref<PmpProject[]>([])

const query = reactive<{
  keyword: string
  projectId: number | ''
  phase: PmpPhase | ''
  category: LessonCategory | ''
  tag: string
  page: number
  pageSize: number
}>({
  keyword: '',
  projectId: '',
  phase: '',
  category: '',
  tag: '',
  page: 1,
  pageSize: 10
})

const projectMap = computed<Record<number, PmpProject>>(() => {
  const m: Record<number, PmpProject> = {}
  for (const p of projects.value) m[p.id] = p
  return m
})

const hotTags = computed<string[]>(() => {
  const counts = new Map<string, number>()
  for (const item of list.value) {
    for (const t of splitTags(item.tags)) {
      counts.set(t, (counts.get(t) ?? 0) + 1)
    }
  }
  return [...counts.entries()]
    .sort((a, b) => b[1] - a[1])
    .slice(0, 10)
    .map(([t]) => t)
})

const kpiCards = computed(() => {
  const successCount = list.value.filter((i) => i.category === 'SUCCESS').length
  const failureCount = list.value.filter((i) => i.category === 'FAILURE').length
  const techProcess = list.value.filter((i) => i.category === 'PROCESS' || i.category === 'TECHNICAL').length
  return [
    { key: 'total', label: '经验库总条目', value: String(total.value), hint: '跨项目组织过程资产 (OPA)' },
    { key: 'success', label: '本页成功经验', value: String(successCount), hint: '可复制推广的最佳实践' },
    { key: 'failure', label: '本页教训改进', value: String(failureCount), hint: '避坑指南与风险预防' },
    { key: 'other', label: '本页流程/技术沉淀', value: String(techProcess), hint: '标准 SOP 与技术方案' }
  ]
})

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (query.projectId) {
    const p = projectMap.value[query.projectId]
    chips.push({ key: 'projectId', label: `项目：${p ? p.code : query.projectId}` })
  }
  if (query.phase) chips.push({ key: 'phase', label: `阶段：${PMP_PHASE_MAP[query.phase].label}` })
  if (query.category) chips.push({ key: 'category', label: `分类：${LESSON_CATEGORY_MAP[query.category].label}` })
  if (query.tag) chips.push({ key: 'tag', label: `标签：${query.tag}` })
  return chips
})

function splitTags(raw?: string | null): string[] {
  if (!raw) return []
  return raw
    .split(/[,，、;；]/)
    .map((s) => s.trim())
    .filter(Boolean)
}

function clearChip(key: string) {
  if (key === 'projectId') query.projectId = ''
  if (key === 'phase') query.phase = ''
  if (key === 'category') query.category = ''
  if (key === 'tag') query.tag = ''
  query.page = 1
  loadLessons()
}

function resetQuery() {
  query.keyword = ''
  query.projectId = ''
  query.phase = ''
  query.category = ''
  query.tag = ''
  query.page = 1
  loadLessons()
}

function toggleTagFilter(tag: string) {
  query.tag = query.tag === tag ? '' : tag
  query.page = 1
  loadLessons()
}

async function loadLessons() {
  loading.value = true
  try {
    const res = await fetchPmpLessons(query)
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

async function loadProjects() {
  const res = await fetchPmpProjects({ page: 1, pageSize: 100 })
  projects.value = res.list ?? []
}

// 详情查看
const detailVisible = ref(false)
const detailItem = ref<PmpLesson | null>(null)
function openDetail(row: PmpLesson) {
  detailItem.value = row
  detailVisible.value = true
}

// 新建/编辑
const formVisible = ref(false)
const formSaving = ref(false)
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const form = reactive<PmpLessonPayload>({
  projectId: 0,
  phase: 'CLOSING',
  category: 'SUCCESS',
  title: '',
  situation: '',
  recommendation: '',
  tags: ''
})

const formRules: FormRules = {
  projectId: [{ required: true, message: '请选择所属项目', trigger: 'change' }],
  category: [{ required: true, message: '请选择经验分类', trigger: 'change' }],
  title: [{ required: true, message: '请输入经验教训标题', trigger: 'blur' }]
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    projectId: query.projectId || projects.value[0]?.id || 0,
    phase: 'CLOSING' as PmpPhase,
    category: 'SUCCESS' as LessonCategory,
    title: '',
    situation: '',
    recommendation: '',
    tags: ''
  })
  formVisible.value = true
}

function openEdit(row: PmpLesson) {
  editingId.value = row.id
  Object.assign(form, {
    projectId: row.projectId,
    phase: row.phase,
    category: row.category,
    title: row.title,
    situation: row.situation ?? '',
    recommendation: row.recommendation ?? '',
    tags: row.tags ?? ''
  })
  formVisible.value = true
}

async function submitLesson() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  formSaving.value = true
  try {
    if (editingId.value) {
      await updatePmpLesson(editingId.value, form)
      ElMessage.success('经验教训已更新')
    } else {
      await createPmpLesson(form)
      ElMessage.success('经验教训已入库')
    }
    formVisible.value = false
    await loadLessons()
  } finally {
    formSaving.value = false
  }
}

async function handleDelete(row: PmpLesson) {
  await ElMessageBox.confirm(`确定删除经验教训「${row.title}」？`, '删除确认', { type: 'warning' })
  await deletePmpLesson(row.id)
  ElMessage.success('已删除')
  await loadLessons()
}

const mobileActions = computed<ActionItem[]>(() => [
  {
    key: 'create',
    label: '新增复盘',
    icon: Plus,
    type: 'primary',
    permission: 'pmp:lesson:add',
    onClick: openCreate
  },
  {
    key: 'refresh',
    label: '刷新',
    icon: RefreshCw,
    onClick: loadLessons
  }
])

onMounted(async () => {
  await loadProjects()
  await loadLessons()
})
</script>

<template>
  <div class="space-y-4">
    <div class="flex flex-wrap items-center justify-between gap-3">
      <div>
        <h2 class="flex items-center gap-2 text-lg font-semibold text-slate-900">
          <BookOpen class="h-5 w-5 text-indigo-600" />
          项目复盘与经验教训库
        </h2>
        <p class="mt-0.5 text-xs text-slate-500">
          PMP 收尾过程组与组织过程资产（OPA）沉淀：跨项目检索最佳实践与避坑改进建议
        </p>
      </div>
      <div class="hidden items-center gap-2 sm:flex">
        <el-button :icon="RefreshCw" @click="loadLessons">刷新</el-button>
        <el-button v-permission="'pmp:lesson:add'" type="primary" :icon="Plus" @click="openCreate">
          新增经验教训
        </el-button>
      </div>
    </div>

    <!-- KPI 统计 -->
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
      placeholder="全文搜索标题、情景背景或改进建议"
      :chips="filterChips"
      @search="() => { query.page = 1; loadLessons() }"
      @confirm="() => { query.page = 1; loadLessons() }"
      @reset="resetQuery"
      @remove-chip="clearChip"
    >
      <template #filters>
        <el-select v-model="query.projectId" clearable filterable placeholder="所属项目" style="width: 180px">
          <el-option v-for="p in projects" :key="p.id" :label="`${p.code} ${p.name}`" :value="p.id" />
        </el-select>
        <el-select v-model="query.category" clearable placeholder="经验分类" style="width: 130px">
          <el-option v-for="(meta, k) in LESSON_CATEGORY_MAP" :key="k" :label="meta.label" :value="k" />
        </el-select>
        <el-select v-model="query.phase" clearable placeholder="过程组阶段" style="width: 130px">
          <el-option v-for="(meta, k) in PMP_PHASE_MAP" :key="k" :label="meta.label" :value="k" />
        </el-select>
        <el-input v-model="query.tag" clearable placeholder="标签关键词" style="width: 130px" />
      </template>
    </MobileFilterBar>

    <!-- 热门标签快捷筛选 -->
    <div v-if="hotTags.length" class="flex flex-wrap items-center gap-1.5">
      <span class="inline-flex items-center gap-1 text-xs text-slate-500">
        <Tag class="h-3.5 w-3.5" /> 热门标签：
      </span>
      <button
        v-for="tag in hotTags"
        :key="tag"
        type="button"
        class="erp-tap rounded-full border px-2.5 py-1 text-xs transition"
        :class="
          query.tag === tag
            ? 'border-indigo-500 bg-indigo-50 font-semibold text-indigo-700'
            : 'border-slate-200 bg-white text-slate-600 hover:border-indigo-300'
        "
        @click="toggleTagFilter(tag)"
      >
        #{{ tag }}
      </button>
    </div>

    <!-- 列表视图 -->
    <ResponsiveDataView
      :data="list"
      :loading="loading"
      :total="total"
      v-model:page="query.page"
      v-model:page-size="query.pageSize"
      @change="loadLessons"
    >
      <template #table="{ data }">
        <el-table :data="data" border stripe row-key="id">
          <el-table-column label="分类" width="104" align="center">
            <template #default="{ row }">
              <el-tag :type="LESSON_CATEGORY_MAP[row.category as LessonCategory]?.tagType || 'info'" size="small">
                {{ LESSON_CATEGORY_MAP[row.category as LessonCategory]?.label || row.category }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="title" label="复盘标题与摘要" min-width="240">
            <template #default="{ row }">
              <div class="cursor-pointer font-medium text-slate-900 hover:text-indigo-600" @click="openDetail(row)">
                {{ row.title }}
              </div>
              <div class="mt-0.5 line-clamp-1 text-xs text-slate-500">
                {{ row.recommendation || row.situation || '-' }}
              </div>
            </template>
          </el-table-column>
          <el-table-column label="所属项目 / 阶段" width="190">
            <template #default="{ row }">
              <div class="truncate text-xs font-medium text-slate-700">
                {{ row.projectName || projectMap[row.projectId]?.name || `项目#${row.projectId}` }}
              </div>
              <el-tag class="mt-0.5" size="small" type="info">
                {{ PMP_PHASE_MAP[row.phase as PmpPhase]?.label || row.phase }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="标签" width="180">
            <template #default="{ row }">
              <div class="flex flex-wrap gap-1">
                <el-tag
                  v-for="t in splitTags(row.tags)"
                  :key="t"
                  size="small"
                  effect="plain"
                  class="cursor-pointer"
                  @click="toggleTagFilter(t)"
                >
                  {{ t }}
                </el-tag>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="记录人 / 时间" width="145">
            <template #default="{ row }">
              <div class="text-xs text-slate-700">{{ row.authorName || '-' }}</div>
              <div class="text-[11px] text-slate-400">{{ (row.createdAt || '').slice(0, 10) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="160" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" size="small" :icon="Eye" @click="openDetail(row)">详情</el-button>
              <el-button v-permission="'pmp:lesson:edit'" link type="primary" size="small" :icon="Pencil" @click="openEdit(row)">
                编辑
              </el-button>
              <el-button v-permission="'pmp:lesson:remove'" link type="danger" size="small" :icon="Trash2" @click="handleDelete(row)">
                删除
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <template #card="{ row }">
        <div class="space-y-2 rounded-xl border border-slate-200 bg-white p-3.5 shadow-sm">
          <div class="flex items-start justify-between gap-2">
            <div class="text-sm font-semibold text-slate-900" @click="openDetail(row)">{{ row.title }}</div>
            <el-tag :type="LESSON_CATEGORY_MAP[row.category as LessonCategory]?.tagType || 'info'" size="small">
              {{ LESSON_CATEGORY_MAP[row.category as LessonCategory]?.label || row.category }}
            </el-tag>
          </div>
          <div class="text-xs text-slate-500">
            {{ row.projectName || projectMap[row.projectId]?.name || `项目#${row.projectId}` }} ·
            {{ PMP_PHASE_MAP[row.phase as PmpPhase]?.label || row.phase }}
          </div>
          <p class="line-clamp-2 text-xs text-slate-600">{{ row.recommendation || row.situation }}</p>
          <div v-if="splitTags(row.tags).length" class="flex flex-wrap gap-1">
            <el-tag v-for="t in splitTags(row.tags)" :key="t" size="small" effect="plain">#{{ t }}</el-tag>
          </div>
          <div class="flex justify-end gap-1.5 border-t border-slate-100 pt-2">
            <el-button size="small" @click="openDetail(row)">查看全文</el-button>
            <el-button v-permission="'pmp:lesson:edit'" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button v-permission="'pmp:lesson:remove'" size="small" type="danger" plain @click="handleDelete(row)">
              删除
            </el-button>
          </div>
        </div>
      </template>
    </ResponsiveDataView>

    <!-- 详情弹窗 -->
    <ResponsiveDialog v-model="detailVisible" :title="detailItem?.title || '经验教训详情'" width="640px" :show-footer="false">
      <div v-if="detailItem" class="space-y-4 text-sm">
        <div class="flex flex-wrap items-center gap-2">
          <el-tag :type="LESSON_CATEGORY_MAP[detailItem.category]?.tagType || 'info'">
            {{ LESSON_CATEGORY_MAP[detailItem.category]?.label }}
          </el-tag>
          <el-tag type="info">{{ PMP_PHASE_MAP[detailItem.phase]?.label }}</el-tag>
          <span class="text-xs text-slate-500">
            项目：{{ detailItem.projectName || projectMap[detailItem.projectId]?.name }}
          </span>
        </div>
        <div class="rounded-lg border border-slate-200 bg-slate-50 p-3">
          <div class="mb-1 text-xs font-semibold text-slate-500">情景与问题描述 (Situation)</div>
          <div class="whitespace-pre-wrap leading-relaxed text-slate-800">{{ detailItem.situation || '未填写' }}</div>
        </div>
        <div class="rounded-lg border border-emerald-200 bg-emerald-50/60 p-3">
          <div class="mb-1 text-xs font-semibold text-emerald-700">改进建议与最佳实践 (Recommendation)</div>
          <div class="whitespace-pre-wrap leading-relaxed text-slate-800">{{ detailItem.recommendation || '未填写' }}</div>
        </div>
        <div v-if="splitTags(detailItem.tags).length" class="flex flex-wrap gap-1.5">
          <el-tag v-for="t in splitTags(detailItem.tags)" :key="t" size="small" effect="plain">#{{ t }}</el-tag>
        </div>
      </div>
    </ResponsiveDialog>

    <!-- 新增/编辑弹窗 -->
    <ResponsiveDialog
      v-model="formVisible"
      :title="editingId ? '编辑经验教训' : '新增经验教训'"
      width="620px"
      :loading="formSaving"
      @confirm="submitLesson"
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
          <el-form-item label="所属项目" prop="projectId">
            <el-select v-model="form.projectId" filterable class="w-full">
              <el-option v-for="p in projects" :key="p.id" :label="`${p.code} ${p.name}`" :value="p.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="经验分类" prop="category">
            <el-select v-model="form.category" class="w-full">
              <el-option v-for="(meta, k) in LESSON_CATEGORY_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="所属过程组">
            <el-select v-model="form.phase" class="w-full">
              <el-option v-for="(meta, k) in PMP_PHASE_MAP" :key="k" :label="meta.label" :value="k" />
            </el-select>
          </el-form-item>
          <el-form-item label="标签（逗号分隔）">
            <el-input v-model="form.tags" placeholder="如：BOM,供应链,老化测试" />
          </el-form-item>
        </div>
        <el-form-item label="标题" prop="title">
          <el-input v-model="form.title" placeholder="简明概括本次经验或教训" />
        </el-form-item>
        <el-form-item label="情景背景与原因分析">
          <el-input v-model="form.situation" type="textarea" :rows="3" placeholder="发生了什么、根本原因是什么..." />
        </el-form-item>
        <el-form-item label="可复用的改进建议 / 最佳实践">
          <el-input v-model="form.recommendation" type="textarea" :rows="3" placeholder="后续项目如何复用或规避..." />
        </el-form-item>
      </el-form>
    </ResponsiveDialog>

    <MobileBottomActionBar :actions="mobileActions" :show-on-desktop="false" />
  </div>
</template>
