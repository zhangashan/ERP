<script setup lang="ts">
import { computed, ref } from 'vue'
import { Flame, Milestone, Link2 } from 'lucide-vue-next'
import { AdaptiveTooltip } from '@/components/mobile'
import {
  TASK_STATUS_MAP,
  TASK_TYPE_MAP,
  toNum,
  type CpmNode,
  type PmpTask,
  type PmpTaskDependency
} from '@/types/pmp'

type ZoomMode = 'day' | 'week' | 'month'

interface FlatGanttRow {
  task: PmpTask
  depth: number
}

const props = defineProps<{
  tasks: PmpTask[]
  dependencies: PmpTaskDependency[]
  cpmNodeMap: Record<number, CpmNode>
}>()

const emit = defineEmits<{
  (e: 'select-task', task: PmpTask): void
}>()

const zoom = ref<ZoomMode>('week')

const dayWidth = computed(() => {
  if (zoom.value === 'day') return 32
  if (zoom.value === 'week') return 18
  return 8
})

function flattenTasks(nodes: PmpTask[], depth = 0, out: FlatGanttRow[] = []): FlatGanttRow[] {
  for (const t of nodes) {
    out.push({ task: t, depth })
    if (t.children?.length) flattenTasks(t.children, depth + 1, out)
  }
  return out
}

const flatRows = computed<FlatGanttRow[]>(() => flattenTasks(props.tasks))

const taskMap = computed<Record<number, PmpTask>>(() => {
  const m: Record<number, PmpTask> = {}
  for (const r of flatRows.value) m[r.task.id] = r.task
  return m
})

const predecessorsByTask = computed<Record<number, string[]>>(() => {
  const map: Record<number, string[]> = {}
  for (const dep of props.dependencies) {
    const pred = taskMap.value[dep.predecessorTaskId]
    const label = pred
      ? `${pred.wbsCode} ${pred.title} (${dep.depType}${dep.lagDays ? (dep.lagDays > 0 ? '+' + dep.lagDays : dep.lagDays) + 'd' : ''})`
      : `#${dep.predecessorTaskId} (${dep.depType})`
    if (!map[dep.successorTaskId]) map[dep.successorTaskId] = []
    map[dep.successorTaskId].push(label)
  }
  return map
})

function parseDate(str?: string | null): Date | null {
  if (!str) return null
  const d = new Date(str.slice(0, 10) + 'T00:00:00')
  return Number.isNaN(d.getTime()) ? null : d
}

function diffDays(a: Date, b: Date): number {
  return Math.round((b.getTime() - a.getTime()) / 86400000)
}

function addDays(d: Date, days: number): Date {
  const copy = new Date(d.getTime())
  copy.setDate(copy.getDate() + days)
  return copy
}

const today = new Date(new Date().toISOString().slice(0, 10) + 'T00:00:00')

const timelineBounds = computed(() => {
  let minD: Date | null = null
  let maxD: Date | null = null
  for (const { task } of flatRows.value) {
    const s = parseDate(task.plannedStart) ?? parseDate(task.actualStart)
    const e = parseDate(task.plannedEnd) ?? parseDate(task.actualEnd) ?? s
    if (s && (!minD || s < minD)) minD = s
    if (e && (!maxD || e > maxD)) maxD = e
  }
  if (!minD || !maxD) {
    minD = addDays(today, -7)
    maxD = addDays(today, 30)
  }
  const start = addDays(minD, -3)
  const end = addDays(maxD, 7)
  const totalDays = Math.max(14, diffDays(start, end) + 1)
  return { start, end, totalDays }
})

interface TimeTick {
  key: string
  label: string
  leftPx: number
  widthPx: number
}

const ticks = computed<TimeTick[]>(() => {
  const { start, totalDays } = timelineBounds.value
  const result: TimeTick[] = []
  const step = zoom.value === 'day' ? 1 : zoom.value === 'week' ? 7 : 30
  for (let i = 0; i < totalDays; i += step) {
    const d = addDays(start, i)
    const span = Math.min(step, totalDays - i)
    const mm = String(d.getMonth() + 1).padStart(2, '0')
    const dd = String(d.getDate()).padStart(2, '0')
    const label =
      zoom.value === 'month'
        ? `${d.getFullYear()}-${mm}`
        : `${mm}/${dd}`
    result.push({
      key: `${i}`,
      label,
      leftPx: i * dayWidth.value,
      widthPx: span * dayWidth.value
    })
  }
  return result
})

const totalWidthPx = computed(() => timelineBounds.value.totalDays * dayWidth.value)

const todayOffsetPx = computed(() => {
  const d = diffDays(timelineBounds.value.start, today)
  if (d < 0 || d > timelineBounds.value.totalDays) return null
  return d * dayWidth.value
})

function isOverdue(task: PmpTask): boolean {
  if (task.status === 'DONE') return false
  const end = parseDate(task.plannedEnd)
  return end !== null && end < today
}

function getBarStyle(task: PmpTask) {
  const { start } = timelineBounds.value
  const s = parseDate(task.plannedStart) ?? parseDate(task.actualStart) ?? today
  const e = parseDate(task.plannedEnd) ?? parseDate(task.actualEnd) ?? s
  const offset = Math.max(0, diffDays(start, s))
  const span = Math.max(1, diffDays(s, e) + 1)
  return {
    left: `${offset * dayWidth.value}px`,
    width: task.taskType === 'MILESTONE' ? '16px' : `${Math.max(20, span * dayWidth.value)}px`
  }
}

function isCritical(task: PmpTask): boolean {
  const node = props.cpmNodeMap[task.id]
  return node ? node.isCritical : Boolean(task.isCriticalPath)
}

function getFloat(task: PmpTask): number | null {
  const node = props.cpmNodeMap[task.id]
  return node ? node.totalFloat : null
}

function buildTooltip(task: PmpTask): string {
  const preds = predecessorsByTask.value[task.id]
  const fl = getFloat(task)
  const parts = [
    `${task.wbsCode} ${task.title}`,
    `状态：${TASK_STATUS_MAP[task.status]?.label || task.status} · 进度：${toNum(task.progressPct)}%`,
    `计划：${task.plannedStart || '-'} ~ ${task.plannedEnd || '-'}`
  ]
  if (isCritical(task)) parts.push('🔥 关键路径任务（总浮动时间 0 天）')
  else if (fl !== null) parts.push(`总浮动时间：${fl} 天`)
  if (preds?.length) parts.push(`前置依赖：${preds.join('；')}`)
  return parts.join(' ｜ ')
}
</script>

<template>
  <div class="rounded-xl border border-slate-200 bg-white">
    <!-- 顶部缩放与图例 -->
    <div class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 px-3 py-2.5 sm:px-4">
      <div class="flex flex-wrap items-center gap-3 text-xs text-slate-600">
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2.5 w-5 rounded bg-indigo-500" />普通任务
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-2.5 w-5 rounded bg-rose-500 ring-2 ring-rose-200" />关键路径 (CPM)
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="inline-block h-2.5 w-2.5 rotate-45 bg-amber-500" />里程碑
        </span>
        <span class="inline-flex items-center gap-1.5">
          <span class="h-3 w-0.5 bg-emerald-500" />今日基准线
        </span>
      </div>

      <el-radio-group v-model="zoom" size="small">
        <el-radio-button value="day">按天</el-radio-button>
        <el-radio-button value="week">按周</el-radio-button>
        <el-radio-button value="month">按月</el-radio-button>
      </el-radio-group>
    </div>

    <div v-if="!flatRows.length" class="py-12 text-center text-sm text-slate-400">
      当前筛选条件下暂无任务可展示甘特图
    </div>

    <div v-else class="flex overflow-x-auto">
      <!-- 左侧任务列 -->
      <div class="w-56 shrink-0 border-r border-slate-200 bg-slate-50/70 sm:w-72">
        <div class="flex h-10 items-center border-b border-slate-200 px-3 text-xs font-semibold text-slate-600">
          WBS / 任务名称
        </div>
        <div
          v-for="{ task, depth } in flatRows"
          :key="task.id"
          class="erp-tap flex h-11 cursor-pointer items-center justify-between gap-1.5 border-b border-slate-100 px-3 text-xs hover:bg-indigo-50/60"
          :style="{ paddingLeft: `${12 + depth * 14}px` }"
          @click="emit('select-task', task)"
        >
          <div class="flex min-w-0 items-center gap-1.5">
            <Flame v-if="isCritical(task)" class="h-3.5 w-3.5 shrink-0 text-rose-500" />
            <Milestone v-else-if="task.taskType === 'MILESTONE'" class="h-3.5 w-3.5 shrink-0 text-amber-500" />
            <span class="shrink-0 font-mono text-[11px] text-slate-400">{{ task.wbsCode }}</span>
            <span
              class="truncate"
              :class="[
                task.taskType === 'PHASE' ? 'font-semibold text-slate-800' : 'text-slate-700',
                isOverdue(task) ? 'text-rose-600' : ''
              ]"
            >
              {{ task.title }}
            </span>
          </div>
          <div class="flex shrink-0 items-center gap-1">
            <Link2
              v-if="predecessorsByTask[task.id]?.length"
              class="h-3 w-3 text-slate-400"
              :title="`前置依赖 ${predecessorsByTask[task.id].length} 项`"
            />
            <span
              v-if="getFloat(task) !== null"
              class="rounded px-1 py-0.5 font-mono text-[10px]"
              :class="isCritical(task) ? 'bg-rose-100 text-rose-700' : 'bg-slate-200 text-slate-600'"
            >
              F:{{ getFloat(task) }}d
            </span>
          </div>
        </div>
      </div>

      <!-- 右侧时间轴 -->
      <div class="relative flex-1 overflow-x-auto">
        <div class="relative" :style="{ width: `${totalWidthPx}px` }">
          <!-- 刻度表头 -->
          <div class="relative h-10 border-b border-slate-200 bg-slate-50/70">
            <div
              v-for="tick in ticks"
              :key="tick.key"
              class="absolute top-0 flex h-10 items-center border-r border-slate-200/70 px-1.5 text-[11px] font-medium text-slate-500"
              :style="{ left: `${tick.leftPx}px`, width: `${tick.widthPx}px` }"
            >
              <span class="truncate">{{ tick.label }}</span>
            </div>
          </div>

          <!-- 今日基准线 -->
          <div
            v-if="todayOffsetPx !== null"
            class="pointer-events-none absolute bottom-0 top-10 z-10 w-0.5 bg-emerald-500/80"
            :style="{ left: `${todayOffsetPx}px` }"
          />

          <!-- 任务条行 -->
          <div
            v-for="{ task } in flatRows"
            :key="task.id"
            class="relative flex h-11 items-center border-b border-slate-100 hover:bg-slate-50/80"
          >
            <AdaptiveTooltip :content="buildTooltip(task)">
              <div
                v-if="task.taskType === 'MILESTONE'"
                class="erp-tap absolute z-[2] h-4 w-4 rotate-45 cursor-pointer border-2 border-white shadow-sm transition hover:scale-110"
                :class="isCritical(task) ? 'bg-rose-500 ring-2 ring-rose-300' : 'bg-amber-500'"
                :style="{ left: getBarStyle(task).left }"
                @click="emit('select-task', task)"
              />
              <div
                v-else
                class="erp-tap absolute z-[2] flex h-6 cursor-pointer items-center overflow-hidden rounded-md border text-[11px] font-medium text-white shadow-sm transition hover:brightness-105"
                :class="[
                  isCritical(task)
                    ? 'border-rose-600 bg-rose-400/90 ring-2 ring-rose-200'
                    : isOverdue(task)
                      ? 'border-rose-500 bg-rose-300/90'
                      : task.taskType === 'PHASE'
                        ? 'border-indigo-700 bg-indigo-400/90'
                        : 'border-sky-600 bg-sky-400/90'
                ]"
                :style="getBarStyle(task)"
                @click="emit('select-task', task)"
              >
                <!-- 进度填充 -->
                <div
                  class="absolute inset-y-0 left-0 transition-all"
                  :class="
                    isCritical(task)
                      ? 'bg-rose-600'
                      : task.taskType === 'PHASE'
                        ? 'bg-indigo-600'
                        : 'bg-sky-600'
                  "
                  :style="{ width: `${Math.min(100, Math.max(0, toNum(task.progressPct)))}%` }"
                />
                <span class="relative z-[1] truncate px-1.5 drop-shadow-sm">
                  {{ toNum(task.progressPct) }}%
                </span>
              </div>
            </AdaptiveTooltip>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
