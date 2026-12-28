<script setup lang="ts">
import { computed, ref } from 'vue'
import { Search, SlidersHorizontal, X } from 'lucide-vue-next'
import { useBreakpoint } from '@/composables/useBreakpoint'
import BottomSheet from './BottomSheet.vue'
import type { FilterChip } from './types'

const props = withDefaults(
  defineProps<{
    modelValue?: string
    placeholder?: string
    chips?: FilterChip[]
    title?: string
    showSearch?: boolean
    /** 桌面端是否展示内置「查询/重置」按钮 */
    showDesktopActions?: boolean
  }>(),
  { modelValue: '', placeholder: '搜索', chips: () => [], title: '筛选条件', showSearch: true, showDesktopActions: true }
)
const emit = defineEmits<{
  'update:modelValue': [value: string]
  search: [value: string]
  confirm: []
  reset: []
  'remove-chip': [key: string]
}>()

const { isMobile } = useBreakpoint()
const open = ref(false)
const count = computed(() => props.chips.length)
const keyword = computed({ get: () => props.modelValue, set: (v: string) => emit('update:modelValue', v) })

function confirm() {
  open.value = false
  emit('confirm')
}
</script>

<template>
  <div class="mfb">
    <template v-if="isMobile">
      <div class="mfb-row">
        <label v-if="showSearch" class="mfb-search">
          <Search :size="16" class="mfb-search-icon" />
          <input v-model="keyword" class="erp-input" type="search" enterkeyhint="search" :placeholder="placeholder" :aria-label="placeholder" @keydown.enter="emit('search', keyword)" />
        </label>
        <button v-if="$slots.filters" type="button" class="erp-btn mfb-filter-btn" :aria-expanded="open" @click="open = true">
          <SlidersHorizontal :size="16" />
          筛选
          <span v-if="count" class="mfb-badge">{{ count }}</span>
        </button>
      </div>
      <div v-if="chips.length" class="mfb-chips">
        <button v-for="chip in chips" :key="chip.key" type="button" class="mfb-chip" :aria-label="`移除筛选 ${chip.label}`" @click="emit('remove-chip', chip.key)">
          <span>{{ chip.label }}</span><X :size="14" />
        </button>
      </div>
      <BottomSheet v-model="open" :title="title">
        <div class="mfb-sheet-fields"><slot name="filters" :mobile="true" /></div>
        <template #footer>
          <button type="button" class="erp-btn" @click="emit('reset')">重置</button>
          <button type="button" class="erp-btn erp-btn--primary" @click="confirm">确定</button>
        </template>
      </BottomSheet>
    </template>

    <div v-else class="mfb-desktop">
      <label v-if="showSearch" class="mfb-search mfb-search--desktop">
        <Search :size="16" class="mfb-search-icon" />
        <input v-model="keyword" class="erp-input" :placeholder="placeholder" :aria-label="placeholder" @keydown.enter="emit('search', keyword)" />
      </label>
      <slot name="filters" :mobile="false" />
      <template v-if="showDesktopActions">
        <button type="button" class="erp-btn erp-btn--primary" @click="emit('confirm')">查询</button>
        <button type="button" class="erp-btn" @click="emit('reset')">重置</button>
      </template>
      <div v-if="$slots.extra" class="mfb-extra"><slot name="extra" /></div>
    </div>
  </div>
</template>

<style scoped>
.mfb { margin-bottom: 14px; }
.mfb-row { display: flex; gap: 8px; }
.mfb-search { position: relative; flex: 1; min-width: 0; display: block; }
.mfb-search .erp-input { padding-left: 36px; }
.mfb-search-icon { position: absolute; left: 12px; top: 50%; transform: translateY(-50%); color: var(--erp-text-3); pointer-events: none; }
.mfb-search--desktop { flex: 0 1 260px; }
.mfb-filter-btn { position: relative; flex-shrink: 0; }
.mfb-badge { min-width: 18px; height: 18px; padding: 0 5px; border-radius: 9px; background: var(--erp-primary); color: #fff; font-size: 11px; line-height: 18px; text-align: center; }
.mfb-chips { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 10px; }
.mfb-chip { display: inline-flex; align-items: center; gap: 6px; padding: 0 12px; border-radius: 22px; border: 1px solid transparent; background: var(--erp-primary-soft); color: var(--erp-primary); font-size: 13px; cursor: pointer; }
.mfb-desktop { display: flex; flex-wrap: wrap; align-items: center; gap: 10px; }
.mfb-extra { margin-left: auto; display: flex; gap: 8px; }
.mfb-sheet-fields { display: flex; flex-direction: column; gap: 14px; }
.mfb-sheet-fields :deep(.el-select), .mfb-sheet-fields :deep(.el-input), .mfb-sheet-fields :deep(.el-date-editor) { width: 100% !important; }
</style>
