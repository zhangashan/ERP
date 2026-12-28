<script setup lang="ts" generic="T extends Record<string, any>">
import { computed } from 'vue'
import { Inbox } from 'lucide-vue-next'
import { useBreakpoint } from '@/composables/useBreakpoint'

const props = withDefaults(
  defineProps<{
    data: T[]
    loading?: boolean
    rowKey?: string | ((row: T) => string | number)
    total?: number
    page?: number
    pageSize?: number
    pageSizes?: number[]
    pagination?: boolean
    emptyText?: string
  }>(),
  { loading: false, rowKey: 'id', total: 0, page: 1, pageSize: 10, pageSizes: () => [10, 20, 50, 100], pagination: true, emptyText: '暂无数据' }
)
const emit = defineEmits<{
  'update:page': [page: number]
  'update:pageSize': [size: number]
  change: [payload: { page: number; pageSize: number }]
}>()

defineSlots<{
  table(props: { data: T[]; loading: boolean }): unknown
  card(props: { row: T; index: number }): unknown
  empty?(): unknown
  toolbar?(): unknown
}>()

const { isMobile } = useBreakpoint()
const totalPages = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)))

function keyOf(row: T, index: number) {
  return typeof props.rowKey === 'function' ? props.rowKey(row) : (row[props.rowKey] ?? index)
}
function goPage(p: number) {
  emit('update:page', p)
  emit('change', { page: p, pageSize: props.pageSize })
}
function changeSize(s: number) {
  emit('update:pageSize', s)
  emit('update:page', 1)
  emit('change', { page: 1, pageSize: s })
}
</script>

<template>
  <div class="rdv">
    <slot name="toolbar" />
    <div v-if="isMobile" v-loading="loading" class="rdv-cards" role="list">
      <template v-if="data.length">
        <article v-for="(row, index) in data" :key="keyOf(row, index)" class="rdv-card erp-card" role="listitem">
          <slot name="card" :row="row" :index="index" />
        </article>
      </template>
      <div v-else-if="!loading" class="rdv-empty">
        <slot name="empty"><Inbox :size="32" /><span>{{ emptyText }}</span></slot>
      </div>
    </div>
    <div v-else v-loading="loading" class="rdv-table">
      <slot name="table" :data="data" :loading="loading" />
    </div>

    <div v-if="pagination && total > 0" class="rdv-pager">
      <template v-if="isMobile">
        <button type="button" class="erp-btn" :disabled="page <= 1" @click="goPage(page - 1)">上一页</button>
        <span class="rdv-pager-text">{{ page }} / {{ totalPages }} · 共 {{ total }} 条</span>
        <button type="button" class="erp-btn" :disabled="page >= totalPages" @click="goPage(page + 1)">下一页</button>
      </template>
      <el-pagination
        v-else
        background
        layout="total, sizes, prev, pager, next, jumper"
        :total="total"
        :current-page="page"
        :page-size="pageSize"
        :page-sizes="pageSizes"
        @current-change="goPage"
        @size-change="changeSize"
      />
    </div>
  </div>
</template>

<style scoped>
.rdv { min-width: 0; }
.rdv-cards { display: flex; flex-direction: column; gap: 12px; min-height: 120px; overflow-x: hidden; }
.rdv-card { padding: 14px; min-width: 0; overflow-wrap: anywhere; }
.rdv-card :deep(table) { max-width: 100%; }
.rdv-empty { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 40px 0; color: var(--erp-text-3); font-size: 14px; }
.rdv-pager { display: flex; justify-content: flex-end; align-items: center; margin-top: 14px; gap: 8px; }
.rdv-pager-text { flex: 1; text-align: center; font-size: 13px; color: var(--erp-text-2); }
</style>
