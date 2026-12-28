<script setup lang="ts">
import { computed } from 'vue'
import { AdaptiveTooltip } from '@/components/mobile'
import { ENGAGEMENT_MAP, type PmpStakeholder } from '@/types/pmp'

export type QuadrantKey = 'manageClosely' | 'keepSatisfied' | 'keepInformed' | 'monitor'

interface QuadrantConfig {
  key: QuadrantKey
  title: string
  subtitle: string
  strategy: string
  power: 'HIGH' | 'LOW'
  interest: 'HIGH' | 'LOW'
  bgClass: string
  borderClass: string
  badgeClass: string
}

const props = defineProps<{
  stakeholders: PmpStakeholder[]
  selectedQuadrant?: QuadrantKey | null
}>()

const emit = defineEmits<{
  (e: 'select-quadrant', key: QuadrantKey | null): void
  (e: 'select-stakeholder', item: PmpStakeholder): void
}>()

const QUADRANTS: QuadrantConfig[] = [
  {
    key: 'keepSatisfied',
    title: '令其满意',
    subtitle: '高权力 · 低利益',
    strategy: '保持高层对齐与里程碑汇报，避免过度细节打扰',
    power: 'HIGH',
    interest: 'LOW',
    bgClass: 'bg-amber-50/80 hover:bg-amber-50',
    borderClass: 'border-amber-200',
    badgeClass: 'bg-amber-100 text-amber-800'
  },
  {
    key: 'manageClosely',
    title: '重点管理',
    subtitle: '高权力 · 高利益',
    strategy: '核心干系人：高频沟通、深度参与评审与变更决策',
    power: 'HIGH',
    interest: 'HIGH',
    bgClass: 'bg-rose-50/80 hover:bg-rose-50',
    borderClass: 'border-rose-200',
    badgeClass: 'bg-rose-100 text-rose-800'
  },
  {
    key: 'monitor',
    title: '监督',
    subtitle: '低权力 · 低利益',
    strategy: '最低沟通成本，定期群发项目简报即可',
    power: 'LOW',
    interest: 'LOW',
    bgClass: 'bg-slate-50/90 hover:bg-slate-100/80',
    borderClass: 'border-slate-200',
    badgeClass: 'bg-slate-200 text-slate-700'
  },
  {
    key: 'keepInformed',
    title: '随时告知',
    subtitle: '低权力 · 高利益',
    strategy: '及时同步进展、听取反馈，争取一线支持',
    power: 'LOW',
    interest: 'HIGH',
    bgClass: 'bg-sky-50/80 hover:bg-sky-50',
    borderClass: 'border-sky-200',
    badgeClass: 'bg-sky-100 text-sky-800'
  }
]

const grouped = computed<Record<QuadrantKey, PmpStakeholder[]>>(() => {
  const map: Record<QuadrantKey, PmpStakeholder[]> = {
    manageClosely: [],
    keepSatisfied: [],
    keepInformed: [],
    monitor: []
  }
  for (const s of props.stakeholders) {
    if (s.powerLevel === 'HIGH' && s.interestLevel === 'HIGH') map.manageClosely.push(s)
    else if (s.powerLevel === 'HIGH' && s.interestLevel === 'LOW') map.keepSatisfied.push(s)
    else if (s.powerLevel === 'LOW' && s.interestLevel === 'HIGH') map.keepInformed.push(s)
    else map.monitor.push(s)
  }
  return map
})

function toggleQuadrant(key: QuadrantKey) {
  emit('select-quadrant', props.selectedQuadrant === key ? null : key)
}
</script>

<template>
  <div class="rounded-xl border border-slate-200 bg-white p-3 sm:p-4">
    <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
      <div>
        <h4 class="text-sm font-semibold text-slate-800">干系人权力 / 利益四象限矩阵</h4>
        <p class="text-xs text-slate-500">点击象限筛选下方登记册，点击干系人徽章快速编辑</p>
      </div>
      <el-button
        v-if="selectedQuadrant"
        size="small"
        text
        type="primary"
        @click="emit('select-quadrant', null)"
      >
        清除象限筛选
      </el-button>
    </div>

    <div class="relative flex items-stretch gap-2">
      <!-- 纵轴标签 -->
      <div class="hidden w-6 shrink-0 flex-col items-center justify-between py-4 text-[11px] font-medium text-slate-500 sm:flex">
        <span>高权力</span>
        <span class="[writing-mode:vertical-rl] tracking-widest text-slate-400">权力 POWER</span>
        <span>低权力</span>
      </div>

      <!-- 2x2 网格 -->
      <div class="grid flex-1 grid-cols-1 gap-2.5 sm:grid-cols-2">
        <div
          v-for="q in QUADRANTS"
          :key="q.key"
          role="button"
          tabindex="0"
          class="erp-tap flex min-h-[136px] cursor-pointer flex-col justify-between rounded-lg border p-3 transition-all"
          :class="[
            q.bgClass,
            q.borderClass,
            selectedQuadrant === q.key ? 'ring-2 ring-indigo-500 ring-offset-1' : ''
          ]"
          @click="toggleQuadrant(q.key)"
          @keydown.enter.prevent="toggleQuadrant(q.key)"
        >
          <div>
            <div class="flex items-center justify-between gap-2">
              <div class="flex items-center gap-1.5">
                <span class="text-sm font-semibold text-slate-800">{{ q.title }}</span>
                <span class="text-[11px] text-slate-500">{{ q.subtitle }}</span>
              </div>
              <span class="rounded-full px-2 py-0.5 text-xs font-semibold" :class="q.badgeClass">
                {{ grouped[q.key].length }} 人
              </span>
            </div>
            <p class="mt-1 text-[11px] leading-relaxed text-slate-500">{{ q.strategy }}</p>
          </div>

          <div class="mt-2.5 flex flex-wrap gap-1.5">
            <template v-if="grouped[q.key].length">
              <AdaptiveTooltip
                v-for="s in grouped[q.key]"
                :key="s.id"
                :content="`${s.name}（${s.roleTitle || '干系人'} · ${ENGAGEMENT_MAP[s.engagementLevel]?.label || s.engagementLevel}）${s.communicationPlan ? '｜' + s.communicationPlan : ''}`"
              >
                <button
                  type="button"
                  class="erp-tap inline-flex items-center gap-1 rounded-full border border-white/80 bg-white/95 px-2.5 py-1 text-xs font-medium text-slate-700 shadow-sm transition hover:border-indigo-300 hover:text-indigo-700"
                  @click.stop="emit('select-stakeholder', s)"
                >
                  <span
                    class="h-1.5 w-1.5 rounded-full"
                    :class="{
                      'bg-emerald-500': s.engagementLevel === 'LEADING' || s.engagementLevel === 'SUPPORTIVE',
                      'bg-amber-500': s.engagementLevel === 'NEUTRAL',
                      'bg-rose-500': s.engagementLevel === 'RESISTANT',
                      'bg-slate-400': s.engagementLevel === 'UNAWARE'
                    }"
                  />
                  <span>{{ s.name }}</span>
                </button>
              </AdaptiveTooltip>
            </template>
            <span v-else class="text-xs italic text-slate-400">暂无干系人</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 横轴标签 -->
    <div class="mt-2 hidden items-center justify-between pl-8 text-[11px] font-medium text-slate-500 sm:flex">
      <span>低利益</span>
      <span class="tracking-widest text-slate-400">利益 INTEREST</span>
      <span>高利益</span>
    </div>
  </div>
</template>
