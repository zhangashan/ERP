<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { Eye, RefreshCw, ShieldCheck } from 'lucide-vue-next'
import {
  MobileBottomActionBar,
  MobileFilterBar,
  ResponsiveDataView,
  ResponsiveDialog,
  type ActionItem,
  type FilterChip
} from '@/components/mobile'
import { fetchAuditLogs, type AuditLogItem } from '@/api/auditLog'

const MODULE_OPTIONS = [
  'AUTH',
  'PURCHASE',
  'PURCHASE_RETURN',
  'SALES',
  'RETURN',
  'INVENTORY',
  'TRANSFER',
  'STOCKTAKE',
  'ASSEMBLE',
  'DISASSEMBLE',
  'FINANCE',
  'PRODUCT',
  'SUPPLIER',
  'CUSTOMER',
  'WAREHOUSE',
  'SYSTEM'
]

const ACTION_OPTIONS = ['LOGIN', 'LOGOUT', 'CREATE', 'UPDATE', 'DELETE', 'CONFIRM', 'CANCEL', 'AUDIT', 'PAY', 'SHIP', 'INBOUND', 'EXPORT', 'IMPORT']

const loading = ref(false)
const list = ref<AuditLogItem[]>([])
const total = ref(0)
const dateRange = ref<[string, string] | null>(null)

const filters = reactive({
  username: '',
  module: '',
  action: '',
  page: 1,
  pageSize: 15
})

const detailOpen = ref(false)
const currentLog = ref<AuditLogItem | null>(null)

const filterChips = computed<FilterChip[]>(() => {
  const chips: FilterChip[] = []
  if (filters.module.trim()) chips.push({ key: 'module', label: `模块：${filters.module.trim()}` })
  if (filters.action.trim()) chips.push({ key: 'action', label: `动作：${filters.action.trim()}` })
  if (dateRange.value?.length === 2) {
    chips.push({ key: 'dateRange', label: `时间：${dateRange.value[0]} ~ ${dateRange.value[1]}` })
  }
  return chips
})

const topActions = computed<ActionItem[]>(() => [
  {
    key: 'refresh',
    label: '刷新日志',
    icon: RefreshCw,
    type: 'primary',
    permission: 'system:audit:list',
    onClick: loadList
  }
])

function statusTagType(code: number): 'success' | 'warning' | 'danger' | 'info' {
  if (code >= 200 && code < 300) return 'success'
  if (code >= 400 && code < 500) return 'warning'
  if (code >= 500) return 'danger'
  return 'info'
}

function methodTagType(method: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  const m = (method || '').toUpperCase()
  if (m === 'POST') return 'primary'
  if (m === 'PUT' || m === 'PATCH') return 'warning'
  if (m === 'DELETE') return 'danger'
  if (m === 'GET') return 'success'
  return 'info'
}

function formatJsonText(raw?: string | null): string {
  if (!raw) return ''
  try {
    return JSON.stringify(JSON.parse(raw), null, 2)
  } catch {
    return raw
  }
}

async function loadList() {
  loading.value = true
  try {
    const res = await fetchAuditLogs({
      page: filters.page,
      pageSize: filters.pageSize,
      username: filters.username.trim() || undefined,
      module: filters.module.trim() || undefined,
      action: filters.action.trim() || undefined,
      startDate: dateRange.value?.[0] || undefined,
      endDate: dateRange.value?.[1] || undefined
    })
    list.value = res.list ?? []
    total.value = res.total ?? 0
  } finally {
    loading.value = false
  }
}

function searchList() {
  filters.page = 1
  loadList()
}

function resetFilters() {
  filters.username = ''
  filters.module = ''
  filters.action = ''
  dateRange.value = null
  filters.page = 1
  loadList()
}

function removeChip(key: string) {
  if (key === 'module') filters.module = ''
  else if (key === 'action') filters.action = ''
  else if (key === 'dateRange') dateRange.value = null
  searchList()
}

function openDetail(row: AuditLogItem) {
  currentLog.value = row
  detailOpen.value = true
}

onMounted(loadList)
</script>

<template>
  <div class="erp-page">
    <header class="page-head">
      <div>
        <div class="page-eyebrow">SECURITY AUDIT</div>
        <h1 class="page-title">操作审计日志</h1>
        <p class="page-sub">系统只读留痕记录登录登出、单据过账、财务核销与权限设置等关键写操作，点击任意记录查看完整详情。</p>
      </div>
      <MobileBottomActionBar :actions="topActions" :primary-count="1" />
    </header>

    <section class="erp-card page-section">
      <MobileFilterBar
        v-model="filters.username"
        placeholder="搜索操作人用户名（如 admin）"
        :chips="filterChips"
        title="筛选审计日志"
        @search="searchList"
        @confirm="searchList"
        @reset="resetFilters"
        @remove-chip="removeChip"
      >
        <template #filters="{ mobile }">
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">业务模块</label>
            <el-select v-model="filters.module" placeholder="全部模块" filterable allow-create clearable class="w-full">
              <el-option v-for="m in MODULE_OPTIONS" :key="m" :label="m" :value="m" />
            </el-select>
          </div>
          <div class="filter-item" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">操作动作</label>
            <el-select v-model="filters.action" placeholder="全部动作" filterable allow-create clearable class="w-full">
              <el-option v-for="a in ACTION_OPTIONS" :key="a" :label="a" :value="a" />
            </el-select>
          </div>
          <div class="filter-item filter-date" :class="{ 'is-mobile': mobile }">
            <label v-if="mobile" class="filter-label">操作日期区间</label>
            <el-date-picker
              v-model="dateRange"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              class="w-full"
            />
          </div>
        </template>
      </MobileFilterBar>

      <ResponsiveDataView
        :data="list"
        :loading="loading"
        :total="total"
        v-model:page="filters.page"
        v-model:page-size="filters.pageSize"
        empty-text="暂无审计日志记录"
        @change="loadList"
      >
        <template #toolbar>
          <div class="table-toolbar">
            <span class="toolbar-title">
              <ShieldCheck :size="16" class="inline mr-1 text-indigo-500 align-[-3px]" />
              审计记录 <strong>{{ total }}</strong>
            </span>
            <span class="toolbar-hint">只增不改 · 点击「详情」查看完整请求与变更摘要</span>
          </div>
        </template>

        <template #table="{ data }">
          <el-table :data="data" stripe class="w-full">
            <el-table-column prop="createdAt" label="操作时间" width="170">
              <template #default="{ row }">
                <span class="mono-text text-xs">{{ row.createdAt }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="username" label="操作人" width="115">
              <template #default="{ row }">
                <span class="font-medium">{{ row.username || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="module" label="模块" width="130">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.module }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="action" label="动作" width="105">
              <template #default="{ row }">
                <el-tag size="small" type="info" effect="light">{{ row.action }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="summary" label="变更摘要" min-width="210" show-overflow-tooltip />
            <el-table-column label="请求接口" min-width="200">
              <template #default="{ row }">
                <div class="req-cell">
                  <el-tag :type="methodTagType(row.requestMethod)" size="small" effect="plain">{{ row.requestMethod }}</el-tag>
                  <span class="mono-text text-xs truncate">{{ row.requestPath }}</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="82" align="center">
              <template #default="{ row }">
                <el-tag :type="statusTagType(row.statusCode)" size="small" round>{{ row.statusCode }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="ipAddress" label="来源 IP" width="130">
              <template #default="{ row }">
                <span class="mono-text text-xs text-[var(--erp-text-2)]">{{ row.ipAddress || '-' }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right" align="center">
              <template #default="{ row }">
                <button type="button" class="link-btn erp-tap" @click="openDetail(row)">
                  <Eye :size="14" /> 详情
                </button>
              </template>
            </el-table-column>
          </el-table>
        </template>

        <template #card="{ row }">
          <div class="m-card-head">
            <div class="flex items-center gap-1.5 flex-wrap">
              <el-tag size="small" effect="plain">{{ row.module }}</el-tag>
              <el-tag size="small" type="info" effect="light">{{ row.action }}</el-tag>
            </div>
            <el-tag :type="statusTagType(row.statusCode)" size="small" round>{{ row.statusCode }}</el-tag>
          </div>
          <div class="m-summary">{{ row.summary || '-' }}</div>
          <div class="m-card-body">
            <div class="m-kv"><span>操作人</span><strong>{{ row.username || '-' }}</strong></div>
            <div class="m-kv"><span>来源 IP</span><strong class="mono-text">{{ row.ipAddress || '-' }}</strong></div>
            <div class="m-kv"><span>请求接口</span><strong class="mono-text text-xs">{{ row.requestMethod }} {{ row.requestPath }}</strong></div>
            <div class="m-kv"><span>操作时间</span><strong class="mono-text text-xs">{{ row.createdAt }}</strong></div>
          </div>
          <div class="m-card-foot">
            <el-button size="small" plain class="w-full erp-tap" @click="openDetail(row)">
              <Eye :size="14" class="mr-1" /> 查看审计详情
            </el-button>
          </div>
        </template>
      </ResponsiveDataView>
    </section>

    <ResponsiveDialog
      v-model="detailOpen"
      :title="currentLog ? `审计日志详情 #${currentLog.id}` : '审计日志详情'"
      width="680px"
      :show-footer="false"
    >
      <template v-if="currentLog">
        <div class="detail-grid">
          <div class="detail-kv"><span>日志 ID</span><strong class="mono-text">#{{ currentLog.id }}</strong></div>
          <div class="detail-kv"><span>操作时间</span><strong class="mono-text">{{ currentLog.createdAt }}</strong></div>
          <div class="detail-kv"><span>操作人</span><strong>{{ currentLog.username }} (ID: {{ currentLog.userId ?? '-' }})</strong></div>
          <div class="detail-kv"><span>来源 IP</span><strong class="mono-text">{{ currentLog.ipAddress || '-' }}</strong></div>
          <div class="detail-kv"><span>业务模块 / 动作</span><strong>{{ currentLog.module }} · {{ currentLog.action }}</strong></div>
          <div class="detail-kv"><span>目标对象 ID</span><strong class="mono-text">{{ currentLog.targetId ?? '-' }}</strong></div>
          <div class="detail-kv">
            <span>HTTP 状态码</span>
            <div>
              <el-tag :type="statusTagType(currentLog.statusCode)" size="small" round>{{ currentLog.statusCode }}</el-tag>
              <span v-if="currentLog.durationMs !== undefined && currentLog.durationMs !== null" class="ml-2 text-xs text-[var(--erp-text-3)]">
                耗时 {{ currentLog.durationMs }} ms
              </span>
            </div>
          </div>
          <div class="detail-kv">
            <span>请求接口</span>
            <strong class="mono-text break-all">{{ currentLog.requestMethod }} {{ currentLog.requestPath }}</strong>
          </div>
        </div>

        <div class="detail-block mt-4">
          <div class="block-label">变更摘要</div>
          <div class="block-text">{{ currentLog.summary || '-' }}</div>
        </div>

        <div v-if="currentLog.requestParams" class="detail-block mt-4">
          <div class="block-label">请求参数快照</div>
          <pre class="code-box">{{ formatJsonText(currentLog.requestParams) }}</pre>
        </div>
      </template>
    </ResponsiveDialog>
  </div>
</template>

<style scoped>
.erp-page { display: flex; flex-direction: column; gap: 16px; }
.page-head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
.page-eyebrow { font-size: 11px; font-weight: 700; letter-spacing: .12em; color: var(--erp-primary); }
.page-title { margin: 4px 0 0; font-size: 24px; font-weight: 700; letter-spacing: -.02em; }
.page-sub { margin: 6px 0 0; font-size: 13px; color: var(--erp-text-2); }
.page-section { padding: 16px; display: flex; flex-direction: column; gap: 14px; }

.filter-item { min-width: 150px; }
.filter-date { min-width: 240px; }
.filter-item.is-mobile { width: 100%; display: flex; flex-direction: column; gap: 6px; }
.filter-label { font-size: 13px; font-weight: 500; color: var(--erp-text-2); }

.table-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 10px; flex-wrap: wrap; }
.toolbar-title { font-size: 15px; font-weight: 600; }
.toolbar-title strong { color: var(--erp-primary); margin-left: 4px; }
.toolbar-hint { font-size: 12px; color: var(--erp-text-3); }
.mono-text { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; }

.req-cell { display: flex; align-items: center; gap: 6px; min-width: 0; }
.link-btn {
  display: inline-flex; align-items: center; gap: 4px; padding: 6px 10px; border: 0; border-radius: 6px;
  background: transparent; color: var(--erp-primary); font-size: 13px; font-weight: 500; cursor: pointer;
}
.link-btn:hover { background: var(--erp-primary-soft); }

.m-card-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding-bottom: 8px; border-bottom: 1px solid var(--erp-border); }
.m-summary { padding: 10px 0 4px; font-size: 14px; font-weight: 500; line-height: 1.45; }
.m-card-body { display: grid; grid-template-columns: 1fr 1fr; gap: 8px 12px; padding: 8px 0; font-size: 13px; }
.m-kv { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.m-kv span { font-size: 12px; color: var(--erp-text-3); }
.m-kv strong { word-break: break-all; }
.m-card-foot { padding-top: 10px; border-top: 1px solid var(--erp-border); }

.detail-grid {
  display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px;
  padding: 14px; border-radius: 12px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
}
.detail-kv { display: flex; flex-direction: column; gap: 3px; font-size: 13px; }
.detail-kv span { font-size: 12px; color: var(--erp-text-3); }

.detail-block { display: flex; flex-direction: column; gap: 6px; }
.block-label { font-size: 13px; font-weight: 600; color: var(--erp-text-2); }
.block-text {
  padding: 12px 14px; border-radius: 10px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  font-size: 13px; line-height: 1.55; word-break: break-word;
}
.code-box {
  margin: 0; padding: 12px 14px; border-radius: 10px; background: var(--erp-surface-2); border: 1px solid var(--erp-border);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 12px; line-height: 1.5;
  max-height: 260px; overflow: auto; white-space: pre-wrap; word-break: break-all;
}

@media (max-width: 767px) {
  .detail-grid { grid-template-columns: 1fr; }
}
</style>
