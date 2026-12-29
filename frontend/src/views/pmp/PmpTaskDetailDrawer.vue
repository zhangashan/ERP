<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { CheckSquare, ExternalLink, Link2, MessageSquare, Paperclip, Send, Trash2, Upload } from 'lucide-vue-next'
import {
  addTaskAttachmentLink,
  addTaskChecklist,
  addTaskComment,
  deleteTaskAttachment,
  downloadTaskAttachment,
  deleteTaskChecklist,
  deleteTaskComment,
  fetchTaskCollab,
  toggleTaskChecklist,
  uploadTaskAttachment,
  type PmpTaskCollabData
} from '@/api/pmpEnhancement'
import type { PmpTask } from '@/types/pmp'

const props = defineProps<{
  modelValue: boolean
  task: PmpTask | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
}>()

const loading = ref(false)
const collab = ref<PmpTaskCollabData | null>(null)
const activeTab = ref<'checklist' | 'comments' | 'attachments'>('checklist')

// 子任务表单
const newCheckTitle = ref('')
const checkBusy = ref(false)

// 评论表单
const newComment = ref('')
const commentBusy = ref(false)

// 附件链接表单
const linkName = ref('')
const linkUrl = ref('')
const attachBusy = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

async function loadCollab() {
  if (!props.task?.id) return
  loading.value = true
  try {
    collab.value = await fetchTaskCollab(props.task.id)
  } finally {
    loading.value = false
  }
}

watch(
  () => [props.modelValue, props.task?.id],
  ([open, tid]) => {
    if (open && tid) {
      loadCollab()
    }
  },
  { immediate: true }
)

async function handleAddCheck() {
  if (!props.task?.id || !newCheckTitle.value.trim()) return
  checkBusy.value = true
  try {
    collab.value = await addTaskChecklist(props.task.id, { title: newCheckTitle.value.trim() })
    newCheckTitle.value = ''
  } finally {
    checkBusy.value = false
  }
}

async function handleToggleCheck(id: number, done: boolean) {
  if (!props.task?.id) return
  collab.value = await toggleTaskChecklist(props.task.id, id, done)
}

async function handleDeleteCheck(id: number) {
  if (!props.task?.id) return
  collab.value = await deleteTaskChecklist(props.task.id, id)
}

async function handleAddComment() {
  if (!props.task?.id || !newComment.value.trim()) return
  commentBusy.value = true
  try {
    collab.value = await addTaskComment(props.task.id, { content: newComment.value.trim() })
    newComment.value = ''
    ElMessage.success('评论已发表')
  } finally {
    commentBusy.value = false
  }
}

async function handleDeleteComment(id: number) {
  if (!props.task?.id) return
  collab.value = await deleteTaskComment(props.task.id, id)
}

async function handleAddLink() {
  if (!props.task?.id) return
  if (!linkName.value.trim() || !linkUrl.value.trim()) {
    return ElMessage.warning('请填写文档标题和链接 URL')
  }
  attachBusy.value = true
  try {
    collab.value = await addTaskAttachmentLink(props.task.id, {
      fileName: linkName.value.trim(),
      fileUrl: linkUrl.value.trim()
    })
    linkName.value = ''
    linkUrl.value = ''
    ElMessage.success('已关联文档链接')
  } finally {
    attachBusy.value = false
  }
}

function triggerUpload() {
  fileInputRef.value?.click()
}

async function onFileSelected(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || !props.task?.id) return
  attachBusy.value = true
  try {
    collab.value = await uploadTaskAttachment(props.task.id, file)
    ElMessage.success('附件上传成功')
  } finally {
    attachBusy.value = false
    input.value = ''
  }
}

function isUploadedAttachment(att: { linkType?: string | null; fileUrl?: string | null }) {
  return att.linkType === 'UPLOAD' || (att.fileUrl || '').startsWith('/uploads/pmp/')
}

async function handleOpenAttachment(att: { id: number; fileName: string; linkType?: string | null; fileUrl?: string | null }) {
  if (!props.task?.id) return
  if (isUploadedAttachment(att)) {
    try {
      await downloadTaskAttachment(props.task.id, att.id, att.fileName)
    } catch (e) {
      ElMessage.error(e instanceof Error ? e.message : '附件下载失败')
    }
    return
  }
  const url = att.fileUrl || ''
  if (/^(https?:\/\/|\/)/i.test(url)) window.open(url, '_blank', 'noopener,noreferrer')
  else ElMessage.warning('链接地址无效')
}

async function handleDeleteAttachment(id: number) {
  if (!props.task?.id) return
  collab.value = await deleteTaskAttachment(props.task.id, id)
}

function formatSize(bytes: number): string {
  if (!bytes) return '外链文档'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / (1024 * 1024)).toFixed(2) + ' MB'
}
</script>

<template>
  <el-drawer
    :model-value="modelValue"
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
    size="540px"
    destroy-on-close
  >
    <template #header>
      <div v-if="task" class="space-y-1 pr-4">
        <div class="flex items-center gap-2">
          <el-tag size="small" effect="plain">{{ task.wbsCode }}</el-tag>
          <el-tag size="small" :type="task.status === 'DONE' ? 'success' : task.status === 'BLOCKED' ? 'danger' : 'primary'">
            {{ task.status }}
          </el-tag>
          <span class="text-xs text-slate-400">优先级：{{ task.priority }}</span>
        </div>
        <div class="text-base font-semibold text-slate-800">{{ task.title }}</div>
      </div>
    </template>

    <div v-if="task" v-loading="loading" class="space-y-4">
      <!-- 任务基础信息卡片 -->
      <div class="rounded-xl bg-slate-50 border border-slate-200 p-3 text-xs text-slate-600 grid grid-cols-2 gap-2">
        <div>负责人：<strong class="text-slate-800">{{ task.assigneeName || '未分配' }}</strong></div>
        <div>进度：<strong class="text-indigo-600">{{ Number(task.progressPct || 0) }}%</strong></div>
        <div>计划起止：{{ task.plannedStart || '-' }} ~ {{ task.plannedEnd || '-' }}</div>
        <div>工时：{{ Number(task.actualHours || 0) }}h / {{ Number(task.plannedHours || 0) }}h</div>
      </div>

      <el-tabs v-model="activeTab">
        <!-- 子任务清单 Checklist -->
        <el-tab-pane name="checklist">
          <template #label>
            <span class="inline-flex items-center gap-1">
              <CheckSquare class="w-4 h-4" />
              子任务清单 ({{ collab?.checklistSummary?.done || 0 }}/{{ collab?.checklistSummary?.total || 0 }})
            </span>
          </template>

          <div class="space-y-3">
            <div class="flex items-center gap-3">
              <el-progress
                :percentage="collab?.checklistSummary?.progressPct || 0"
                :stroke-width="10"
                class="flex-1"
                :status="(collab?.checklistSummary?.progressPct || 0) === 100 ? 'success' : undefined"
              />
            </div>

            <div class="flex gap-2">
              <el-input
                v-model="newCheckTitle"
                placeholder="输入子任务/验收检查项，回车添加"
                @keyup.enter="handleAddCheck"
              />
              <el-button type="primary" :loading="checkBusy" @click="handleAddCheck">添加</el-button>
            </div>

            <div v-if="(collab?.checklists || []).length === 0" class="text-center text-xs text-slate-400 py-6">
              暂无子任务检查项，可在上方快速添加
            </div>
            <div v-else class="space-y-2">
              <div
                v-for="item in collab?.checklists || []"
                :key="item.id"
                class="flex items-center justify-between gap-2 rounded-lg border border-slate-200 px-3 py-2 hover:bg-slate-50"
              >
                <el-checkbox
                  :model-value="item.isDone === 1"
                  @change="(val: any) => handleToggleCheck(item.id, Boolean(val))"
                >
                  <span :class="item.isDone === 1 ? 'line-through text-slate-400' : 'text-slate-700'">
                    {{ item.title }}
                  </span>
                </el-checkbox>
                <el-button link type="danger" size="small" @click="handleDeleteCheck(item.id)">
                  <Trash2 class="w-3.5 h-3.5" />
                </el-button>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- 任务评论 -->
        <el-tab-pane name="comments">
          <template #label>
            <span class="inline-flex items-center gap-1">
              <MessageSquare class="w-4 h-4" />
              协作评论 ({{ (collab?.comments || []).length }})
            </span>
          </template>

          <div class="space-y-3">
            <div class="space-y-2">
              <el-input
                v-model="newComment"
                type="textarea"
                :rows="3"
                placeholder="输入进展同步、阻塞说明或 @成员..."
              />
              <div class="flex justify-end">
                <el-button type="primary" size="small" :loading="commentBusy" @click="handleAddComment">
                  <Send class="w-3.5 h-3.5 mr-1" />发表评论
                </el-button>
              </div>
            </div>

            <div v-if="(collab?.comments || []).length === 0" class="text-center text-xs text-slate-400 py-6">
              暂无协作评论
            </div>
            <div v-else class="space-y-2.5 max-h-96 overflow-y-auto pr-1">
              <div
                v-for="c in collab?.comments || []"
                :key="c.id"
                class="rounded-lg border border-slate-200 bg-white p-3 space-y-1"
              >
                <div class="flex items-center justify-between text-xs">
                  <span class="font-semibold text-slate-700">{{ c.authorName }}</span>
                  <div class="flex items-center gap-2 text-slate-400">
                    <span>{{ c.createdAt }}</span>
                    <el-button link type="danger" size="small" @click="handleDeleteComment(c.id)">
                      <Trash2 class="w-3 h-3" />
                    </el-button>
                  </div>
                </div>
                <div class="text-sm text-slate-700 whitespace-pre-wrap">{{ c.content }}</div>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- 任务附件与文档关联 -->
        <el-tab-pane name="attachments">
          <template #label>
            <span class="inline-flex items-center gap-1">
              <Paperclip class="w-4 h-4" />
              附件与文档 ({{ (collab?.attachments || []).length }})
            </span>
          </template>

          <div class="space-y-3">
            <div class="rounded-lg border border-dashed border-slate-300 bg-slate-50/70 p-3 space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-xs font-medium text-slate-600">上传本地附件（≤10MB）</span>
                <input ref="fileInputRef" type="file" class="hidden" @change="onFileSelected" />
                <el-button size="small" type="primary" plain :loading="attachBusy" @click="triggerUpload">
                  <Upload class="w-3.5 h-3.5 mr-1" />选择文件上传
                </el-button>
              </div>
              <el-divider class="!my-2" />
              <div class="text-xs font-medium text-slate-600">或关联外部文档链接（飞书/语雀/PRD/设计稿）</div>
              <div class="grid grid-cols-1 gap-2">
                <el-input v-model="linkName" size="small" placeholder="文档标题（如：硬件接口规范 v1.2）" />
                <div class="flex gap-2">
                  <el-input v-model="linkUrl" size="small" placeholder="https://..." />
                  <el-button size="small" type="success" :loading="attachBusy" @click="handleAddLink">
                    <Link2 class="w-3.5 h-3.5 mr-1" />关联
                  </el-button>
                </div>
              </div>
            </div>

            <div v-if="(collab?.attachments || []).length === 0" class="text-center text-xs text-slate-400 py-5">
              暂无附件或关联文档
            </div>
            <div v-else class="space-y-2">
              <div
                v-for="att in collab?.attachments || []"
                :key="att.id"
                class="flex items-center justify-between gap-2 rounded-lg border border-slate-200 px-3 py-2"
              >
                <div class="min-w-0">
                  <a
                    href="#"
                    class="text-sm font-medium text-indigo-600 hover:underline inline-flex items-center gap-1 truncate max-w-xs"
                    @click.prevent="handleOpenAttachment(att)"
                  >
                    {{ att.fileName }}
                    <ExternalLink class="w-3.5 h-3.5 shrink-0" />
                  </a>
                  <div class="text-xs text-slate-400">
                    {{ formatSize(att.fileSize) }} · {{ att.uploaderName || '系统' }} · {{ att.createdAt }}
                  </div>
                </div>
                <el-button link type="danger" size="small" @click="handleDeleteAttachment(att.id)">
                  <Trash2 class="w-3.5 h-3.5" />
                </el-button>
              </div>
            </div>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </el-drawer>
</template>
