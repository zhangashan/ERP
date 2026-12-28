<script setup lang="ts">
import { computed } from 'vue'
import { getRiskLevel, type RiskMatrixCell } from '@/types/pmp'

const props = defineProps<{
  cells: RiskMatrixCell[]
  selectedProbability?: number | ''
  selectedImpact?: number | ''
}>()

const emit = defineEmits<{
  (e: 'select-cell', payload: { probability: number | ''; impact: number | '' }): void
}>()

const PROBABILITIES = [5, 4, 3, 2, 1]
const IMPACTS = [1, 2, 3, 4, 5]

const PROB_LABELS: Record<number, string> = {
  5: '5 极高',
  4: '4 高',
  3: '3 中',
  2: '2 低',
  1: '1 极低'
}

const IMPACT_LABELS: Record<number, string> = {
  1: '1 极低',
  2: '2 低',
  3: '3 中',
  4: '4 高',
  5: '5 极高'
}

const cellMap = computed<Record<string, RiskMatrixCell>>(() => {
  const m: Record<string, RiskMatrixCell> = {}
  for (const c of props.cells) {
    m[`${c.probability}-${c.impact}`] = c
  }
  return m
})

function getCount(p: number, i: number): number {
  return cellMap.value[`${p}-${i}`]?.count ?? 0
}

function getCellClass(p: number, i: number): string {
  const score = p * i
  const level = getRiskLevel(score)
  const selected = props.selectedProbability === p && props.selectedImpact === i
  const base =
    level === 'HIGH'
      ? 'bg-rose-100 text-rose-900 border-rose-300 hover:bg-rose-200'
      : level === 'MEDIUM'
        ? 'bg-amber-100 text-amber-900 border-amber-300 hover:bg-amber-200'
        : 'bg-emerald-100 text-emerald-900 border-emerald-300 hover:bg-emerald-200'
  return selected ? `${base} ring-2 ring-indigo-600 ring-offset-1 font-bold` : base
}

function handleClick(p: number, i: number) {
  if (props.selectedProbability === p && props.selectedImpact === i) {
    emit('select-cell', { probability: '', impact: '' })
  } else {
    emit('select-cell', { probability: p, impact: i })
  }
}

const hasSelection = computed(
  () => props.selectedProbability !== '' && props.selectedProbability !== undefined && props.selectedImpact !== '' && props.selectedImpact !== undefined
)
</script>

<template>
  <div class="rounded-xl border border-slate-200 bg-white p-3 sm:p-4">
    <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
      <div>
        <h4 class="text-sm font-semibold text-slate-800">5×5 风险概率-影响热力矩阵</h4>
        <p class="text-xs text-slate-500">点击任意格子按坐标精准筛选风险，再次点击取消筛选</p>
      </div>
      <el-button
        v-if="hasSelection"
        size="small"
        text
        type="primary"
        @click="emit('select-cell', { probability: '', impact: '' })"
      >
        清除矩阵筛选 (P={{ selectedProbability }}, I={{ selectedImpact }})
      </el-button>
    </div>

    <div class="overflow-x-auto">
      <div class="min-w-[300px]">
        <div
          v-for="p in PROBABILITIES"
          :key="p"
          class="mb-1.5 grid grid-cols-[54px_repeat(5,minmax(44px,1fr))] items-center gap-1.5"
        >
          <div class="pr-1 text-right text-[11px] font-medium text-slate-600">
            {{ PROB_LABELS[p] }}
          </div>
          <button
            v-for="i in IMPACTS"
            :key="i"
            type="button"
            class="erp-tap relative flex h-12 flex-col items-center justify-center rounded-lg border text-xs transition"
            :class="getCellClass(p, i)"
            @click="handleClick(p, i)"
          >
            <span class="text-[11px] opacity-75">{{ p * i }}</span>
            <span
              v-if="getCount(p, i) > 0"
              class="mt-0.5 inline-flex min-w-[20px] items-center justify-center rounded-full bg-slate-900/85 px-1.5 text-[11px] font-bold text-white"
            >
              {{ getCount(p, i) }}
            </span>
          </button>
        </div>

        <!-- 横轴影响刻度 -->
        <div class="mt-2 grid grid-cols-[54px_repeat(5,minmax(44px,1fr))] gap-1.5 text-center text-[11px] font-medium text-slate-600">
          <div class="text-right text-[10px] text-slate-400">概率影响</div>
          <div v-for="i in IMPACTS" :key="i">{{ IMPACT_LABELS[i] }}</div>
        </div>
      </div>
    </div>

    <!-- 图例 -->
    <div class="mt-3 flex flex-wrap items-center gap-3 border-t border-slate-100 pt-2.5 text-[11px] text-slate-600">
      <span class="inline-flex items-center gap-1">
        <span class="h-3 w-3 rounded bg-rose-200 border border-rose-300" />高危 (≥15)
      </span>
      <span class="inline-flex items-center gap-1">
        <span class="h-3 w-3 rounded bg-amber-200 border border-amber-300" />中危 (6–14)
      </span>
      <span class="inline-flex items-center gap-1">
        <span class="h-3 w-3 rounded bg-emerald-200 border border-emerald-300" />低危 (1–5)
      </span>
    </div>
  </div>
</template>
