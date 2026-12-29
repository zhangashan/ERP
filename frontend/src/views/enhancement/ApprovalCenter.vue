<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CheckCircle2, Clock, History, Plus, RefreshCw, XCircle } from 'lucide-vue-next'
import {
  approveRequest,
  fetchApprovalDetail,
  fetchApprovals,
  rejectRequest,
  submitApproval,
  withdrawApproval,
  type ApprovalBizType,
  type ApprovalRequest,
  type ApprovalStatus
} from '@/api/enhancement'

const loading = ref(false)
const list = ref<ApprovalRequest[]>([])
const total = ref(0)
const summary = ref({ pendingCount: 0, approvedCount: 0, rejectedCount: 0 })

const query = reactive({
  page: 1,
  pageSize: 10,
  scope: 'PENDING' as 'ALL' | 'PENDING' | 'MINE' | 'REVIEWED',
  bizType: '',
  keyword: ''
})

const BIZ_TYPE_LABELS: Record<ApprovalBizType, string> = {
  PURCHASE_ORDER: '采购单',
  TRANSFER_ORDER: '调拨单',
  SALES_QUOTE: '销售报价单',
  CUSTOMS_DECLARATION: '报关单',
  PURCHASE_REQUEST: '采购申请单'
}

const STATUS_META: Record<ApprovalStatus, { label: string; type: 'warning' | 'success' | 'danger' | 'info' }> = {
  PENDING: { label: '待审批', type: 'warning' },
  APPROVED: { label: '已通过', type: 'success' },
  REJECTED: { label: '已驳回', type: 'danger' },
  WITHDRAWN: { label: '已撤回', type: 'info' }
}

const LOG_ACTION_LABELS: Record<string, string> = {
  SUBMIT: '发起审批',
  APPROVE: '审批通过',
  REJECT: '审批驳回',
  WITHDRAW: '撤回申请'
}

// 发起审批弹窗
const submitVisible = ref(false)
const submitting = ref(false)
const submitForm = reactive({
  bizType: 'PURCHASE_ORDER' as ApprovalBizType,
  bizNo: '',
  title: '',
  amount: 0,
  applyReason: ''
})

// 审核弹窗
const reviewVisible = ref(false)
const reviewMode = ref<'APPROVE' | 'REJECT'>('APPROVE')
const reviewingRow = ref<ApprovalRequest | null>(null)
const reviewComment = ref('')
const reviewing = ref(false)

// 审批轨迹抽屉
const drawerVisible = ref(false)
const activeDetail = ref<ApprovalRequest | null>(null)

async function loadList() {
  loading.value = true
  try {
    const res = await fetchApprovals({
      page: query.page,
      pageSize: query.pageSize,
      scope: query.scope,
      bizType: query.bizType || undefined,
      keyword: query.keyword || undefined
    })
    list.value = res.list
    total.value = res.total
    if (res.summary) summary.value = res.summary
  } finally {
    loading.value = false
  }
}

function handleScopeChange() {
  query.page = 1
  loadList()
}

function openSubmitDialog() {
  submitForm.bizType = 'PURCHASE_ORDER'
  submitForm.bizNo = ''
  submitForm.title = ''
  submitForm.amount = 0
  submitForm.applyReason = ''
  submitVisible.value = true
}

async function handleSubmit() {
  if (!submitForm.bizNo.trim()) return ElMessage.warning('请填写关联单据号')
  if (!submitForm.title.trim()) return ElMessage.warning('请填写审批标题')
  submitting.value = true
  try {
    await submitApproval({
      bizType: submitForm.bizType,
      bizNo: submitForm.bizNo.trim(),
      title: submitForm.title.trim(),
      amount: Number(submitForm.amount) || 0,
      applyReason: submitForm.applyReason.trim() || undefined
    })
    ElMessage.success('审批申请已提交')
    submitVisible.value = false
    loadList()
  } finally {
    submitting.value = false
  }
}

function openReview(row: ApprovalRequest, mode: 'APPROVE' | 'REJECT') {
  reviewingRow.value = row
  reviewMode.value = mode
  reviewComment.value = mode === 'APPROVE' ? '同意执行' : ''
  reviewVisible.value = true
}

async function confirmReview() {
  if (!reviewingRow.value) return
  if (reviewMode.value === 'REJECT' && !reviewComment.value.trim()) {
    return ElMessage.warning('驳回审批必须填写审批意见')
  }
  reviewing.value = true
  try {
    if (reviewMode.value === 'APPROVE') {
      await approveRequest(reviewingRow.value.id, reviewComment.value.trim())
      ElMessage.success('审批已通过')
    } else {
      await rejectRequest(reviewingRow.value.id, reviewComment.value.trim())
      ElMessage.success('审批已驳回')
    }
    reviewVisible.value = false
    loadList()
  } finally {
    reviewing.value = false
  }
}

async function handleWithdraw(row: ApprovalRequest) {
  await ElMessageBox.confirm('确认撤回审批单 ' + row.approvalNo + '？', '撤回确认', { type: 'warning' })
  await withdrawApproval(row.id)
  ElMessage.success('已撤回')
  loadList()
}

async function openHistory(row: ApprovalRequest) {
  activeDetail.value = await fetchApprovalDetail(row.id)
  drawerVisible.value = true
}

onMounted(loadList)
</script>

<template>
  <div class="space-y-4 p-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-xl bg-white p-4 shadow-sm border border-slate-100">
      <div>
        <h2 class="text-lg font-semibold text-slate-800">通用单据审批中心</h2>
        <p class="text-xs text-slate-500 mt-0.5">统一承接采购单、调拨单、销售报价单、报关单与采购申请的发起、审批意见与历史留痕</p>
      </div>
      <div class="flex items-center gap-2">
        <el-button @click="loadList"><RefreshCw class="w-4 h-4 mr-1" />刷新</el-button>
        <el-button type="primary" @click="openSubmitDialog"><Plus class="w-4 h-4 mr-1" />发起审批</el-button>
      </div>
    </div>

    <div class="grid grid-cols-1 md:grid-cols-3 gap-4">
      <div class="rounded-xl bg-amber-50/70 border border-amber-200/70 p-4 flex items-center justify-between">
        <div>
          <div class="text-xs text-amber-700">待审批单据</div>
          <div class="text-2xl font-bold text-amber-900 mt-1">{{ summary.pendingCount }}</div>
        </div>
        <Clock class="w-8 h-8 text-amber-500" />
      </div>
      <div class="rounded-xl bg-emerald-50/70 border border-emerald-200/70 p-4 flex items-center justify-between">
        <div>
          <div class="text-xs text-emerald-700">累计已通过</div>
          <div class="text-2xl font-bold text-emerald-900 mt-1">{{ summary.approvedCount }}</div>
        </div>
        <CheckCircle2 class="w-8 h-8 text-emerald-500" />
      </div>
      <div class="rounded-xl bg-rose-50/70 border border-rose-200/70 p-4 flex items-center justify-between">
        <div>
          <div class="text-xs text-rose-700">累计已驳回</div>
          <div class="text-2xl font-bold text-rose-900 mt-1">{{ summary.rejectedCount }}</div>
        </div>
        <XCircle class="w-8 h-8 text-rose-500" />
      </div>
    </div>

    <div class="rounded-xl bg-white p-4 shadow-sm border border-slate-100 space-y-4">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <el-radio-group v-model="query.scope" @change="handleScopeChange">
          <el-radio-button value="PENDING">待我审核</el-radio-button>
          <el-radio-button value="MINE">我发起的</el-radio-button>
          <el-radio-button value="REVIEWED">已处理</el-radio-button>
          <el-radio-button value="ALL">全部记录</el-radio-button>
        </el-radio-group>

        <div class="flex flex-wrap items-center gap-2">
          <el-select v-model="query.bizType" placeholder="全部单据类型" clearable class="w-40" @change="handleScopeChange">
            <el-option v-for="(label, k) in BIZ_TYPE_LABELS" :key="k" :label="label" :value="k" />
          </el-select>
          <el-input v-model="query.keyword" placeholder="单号 / 标题 / 申请人" clearable class="w-56" @keyup.enter="handleScopeChange" />
          <el-button type="primary" plain @click="handleScopeChange">查询</el-button>
        </div>
      </div>

      <el-table :data="list" v-loading="loading" border stripe>
        <el-table-column prop="approvalNo" label="审批单号" width="165" />
        <el-table-column label="单据类型" width="115">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ BIZ_TYPE_LABELS[row.bizType as ApprovalBizType] || row.bizType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="bizNo" label="业务单号" width="150" />
        <el-table-column prop="title" label="审批事项" min-width="180" />
        <el-table-column label="涉及金额" width="120" align="right">
          <template #default="{ row }">¥{{ Number(row.amount || 0).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="applicantName" label="申请人" width="100" />
        <el-table-column label="状态" width="95" align="center">
          <template #default="{ row }">
            <el-tag :type="STATUS_META[row.status as ApprovalStatus]?.type || 'info'" size="small">
              {{ STATUS_META[row.status as ApprovalStatus]?.label || row.status }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="approverName" label="审核人" width="100">
          <template #default="{ row }">{{ row.approverName || '-' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="235" fixed="right">
          <template #default="{ row }">
            <div class="flex items-center gap-1">
              <el-button v-if="row.status === 'PENDING'" link type="success" size="small" @click="openReview(row, 'APPROVE')">通过</el-button>
              <el-button v-if="row.status === 'PENDING'" link type="danger" size="small" @click="openReview(row, 'REJECT')">驳回</el-button>
              <el-button v-if="row.status === 'PENDING'" link type="warning" size="small" @click="handleWithdraw(row)">撤回</el-button>
              <el-button link type="primary" size="small" @click="openHistory(row)">
                <History class="w-3.5 h-3.5 mr-0.5" />轨迹
              </el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div class="flex justify-end">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="loadList"
        />
      </div>
    </div>

    <!-- 发起审批弹窗 -->
    <el-dialog v-model="submitVisible" title="发起单据审批申请" width="540px" destroy-on-close>
      <el-form label-width="96px">
        <el-form-item label="单据类型" required>
          <el-select v-model="submitForm.bizType" class="w-full">
            <el-option v-for="(label, k) in BIZ_TYPE_LABELS" :key="k" :label="label" :value="k" />
          </el-select>
        </el-form-item>
        <el-form-item label="业务单号" required>
          <el-input v-model="submitForm.bizNo" placeholder="例如 PO20261229001 / TR... / SQ... / CD..." />
        </el-form-item>
        <el-form-item label="审批标题" required>
          <el-input v-model="submitForm.title" placeholder="简述审批事项与关键内容" />
        </el-form-item>
        <el-form-item label="涉及金额">
          <el-input-number v-model="submitForm.amount" :min="0" :precision="2" class="w-full" />
        </el-form-item>
        <el-form-item label="申请说明">
          <el-input v-model="submitForm.applyReason" type="textarea" :rows="3" placeholder="填写业务背景、紧急程度或特殊条款" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="submitVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">提交审批</el-button>
      </template>
    </el-dialog>

    <!-- 审核意见弹窗 -->
    <el-dialog v-model="reviewVisible" :title="reviewMode === 'APPROVE' ? '审批通过确认' : '审批驳回确认'" width="460px">
      <p class="text-sm text-slate-600 mb-3">
        审批单：<strong>{{ reviewingRow?.approvalNo }}</strong>（{{ reviewingRow?.title }}）
      </p>
      <el-input
        v-model="reviewComment"
        type="textarea"
        :rows="3"
        :placeholder="reviewMode === 'APPROVE' ? '填写审批意见（选填）' : '请填写驳回原因（必填）'"
      />
      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button :type="reviewMode === 'APPROVE' ? 'success' : 'danger'" :loading="reviewing" @click="confirmReview">
          {{ reviewMode === 'APPROVE' ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 审批历史抽屉 -->
    <el-drawer v-model="drawerVisible" title="审批详情与历史轨迹" size="460px">
      <div v-if="activeDetail" class="space-y-4">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="审批单号">{{ activeDetail.approvalNo }}</el-descriptions-item>
          <el-descriptions-item label="业务类型">{{ BIZ_TYPE_LABELS[activeDetail.bizType] }}</el-descriptions-item>
          <el-descriptions-item label="业务单号">{{ activeDetail.bizNo }}</el-descriptions-item>
          <el-descriptions-item label="审批事项">{{ activeDetail.title }}</el-descriptions-item>
          <el-descriptions-item label="涉及金额">¥{{ Number(activeDetail.amount || 0).toFixed(2) }}</el-descriptions-item>
          <el-descriptions-item label="申请人">{{ activeDetail.applicantName }}</el-descriptions-item>
          <el-descriptions-item label="申请说明">{{ activeDetail.applyReason || '-' }}</el-descriptions-item>
          <el-descriptions-item label="当前状态">
            <el-tag :type="STATUS_META[activeDetail.status]?.type" size="small">
              {{ STATUS_META[activeDetail.status]?.label }}
            </el-tag>
          </el-descriptions-item>
        </el-descriptions>

        <div>
          <h4 class="text-sm font-semibold text-slate-700 mb-3">审批历史记录</h4>
          <el-timeline>
            <el-timeline-item
              v-for="log in activeDetail.logs || []"
              :key="log.id"
              :timestamp="log.createdAt"
              :type="log.action === 'APPROVE' ? 'success' : log.action === 'REJECT' ? 'danger' : 'primary'"
            >
              <div class="font-medium text-slate-800">{{ LOG_ACTION_LABELS[log.action] || log.action }} · {{ log.operatorName }}</div>
              <div v-if="log.comment" class="text-xs text-slate-500 mt-0.5">{{ log.comment }}</div>
            </el-timeline-item>
          </el-timeline>
        </div>
      </div>
    </el-drawer>
  </div>
</template>
