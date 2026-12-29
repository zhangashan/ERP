import { del, get, http, patch, post, put } from '@/utils/request'

// ============================================================================
// 1. PMP 任务协作详情（评论、Checklist 子任务、附件/文档关联）
// ============================================================================
export interface PmpTaskComment {
  id: number
  taskId: number
  parentId?: number | null
  authorId: number
  authorName: string
  content: string
  mentionsJson?: string | null
  createdAt: string
}

export interface PmpTaskChecklistItem {
  id: number
  taskId: number
  title: string
  isDone: number
  assigneeId?: number | null
  assigneeName?: string | null
  sortOrder: number
  createdAt: string
}

export interface PmpTaskAttachment {
  id: number
  taskId: number
  fileName: string
  fileUrl: string
  fileSize: number
  fileType?: string | null
  linkType: 'UPLOAD' | 'DOCUMENT_URL'
  uploaderId?: number | null
  uploaderName?: string | null
  createdAt: string
}

export interface PmpTaskCollabData {
  taskId: number
  projectId: number
  comments: PmpTaskComment[]
  checklists: PmpTaskChecklistItem[]
  checklistSummary: { done: number; total: number; progressPct: number }
  attachments: PmpTaskAttachment[]
}

export const fetchTaskCollab = (taskId: number) =>
  get<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab')

export const addTaskComment = (taskId: number, data: { content: string; parentId?: number | null; mentionsJson?: string }) =>
  post<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/comments', data)

export const deleteTaskComment = (taskId: number, commentId: number) =>
  del<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/comments/' + commentId)

export const addTaskChecklist = (taskId: number, data: { title: string; assigneeId?: number | null; sortOrder?: number }) =>
  post<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/checklists', data)

export const toggleTaskChecklist = (taskId: number, checklistId: number, done: boolean) =>
  patch<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/checklists/' + checklistId, { done })

export const deleteTaskChecklist = (taskId: number, checklistId: number) =>
  del<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/checklists/' + checklistId)

export const addTaskAttachmentLink = (taskId: number, data: { fileName: string; fileUrl: string; fileType?: string }) =>
  post<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/attachments/link', data)

export async function uploadTaskAttachment(taskId: number, file: File): Promise<PmpTaskCollabData> {
  const form = new FormData()
  form.append('file', file)
  const resp = await http.post('/pmp/tasks/' + taskId + '/collab/attachments/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
  return (resp.data?.data ?? resp.data) as PmpTaskCollabData
}

export const deleteTaskAttachment = (taskId: number, attachmentId: number) =>
  del<PmpTaskCollabData>('/pmp/tasks/' + taskId + '/collab/attachments/' + attachmentId)

// ============================================================================
// 2. PMP 项目模板库
// ============================================================================
export interface PmpTemplateTask {
  id?: number
  parentWbsCode?: string | null
  wbsCode: string
  title: string
  taskType: 'PHASE' | 'TASK' | 'MILESTONE'
  priority: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
  offsetStartDays: number
  durationDays: number
  plannedHours: number
  sortOrder?: number
}

export interface PmpProjectTemplate {
  id: number
  code: string
  name: string
  category: string
  description?: string | null
  defaultDurationDays: number
  isBuiltin: number
  taskCount?: number
  milestoneCount?: number
  totalPlannedHours?: number
  tasks?: PmpTemplateTask[]
  createdAt?: string
}

export interface PmpTemplatePayload {
  code?: string
  name: string
  category: string
  description?: string
  defaultDurationDays: number
  tasks: PmpTemplateTask[]
}

export interface ApplyTemplatePayload {
  projectName: string
  projectCode?: string
  customerId?: number | null
  pmUserId?: number | null
  sponsorName?: string
  plannedStartDate: string
  budgetBac?: number
  charterSummary?: string
}

export const fetchPmpTemplates = (params?: { category?: string; keyword?: string }) =>
  get<PmpProjectTemplate[]>('/pmp/templates', params)

export const fetchPmpTemplateDetail = (id: number) =>
  get<PmpProjectTemplate>('/pmp/templates/' + id)

export const createPmpTemplate = (data: PmpTemplatePayload) =>
  post<PmpProjectTemplate>('/pmp/templates', data)

export const updatePmpTemplate = (id: number, data: PmpTemplatePayload) =>
  put<PmpProjectTemplate>('/pmp/templates/' + id, data)

export const deletePmpTemplate = (id: number) =>
  del<void>('/pmp/templates/' + id)

export const applyPmpTemplate = (id: number, data: ApplyTemplatePayload) =>
  post<{ project: { id: number; code: string; name: string }; createdTaskCount: number; templateName: string }>(
    '/pmp/templates/' + id + '/apply',
    data
  )

// ============================================================================
// 3. PMP 成员资源负载与敏捷迭代 (Sprint / Backlog)
// ============================================================================
export interface WeekColumn {
  key: string
  label: string
  startDate: string
  endDate: string
}

export interface MemberWeekCell {
  weekKey: string
  hours: number
  loadPct: number
  overloaded: boolean
}

export interface MemberWorkloadRow {
  userId: number
  displayName: string
  username: string
  weeklyHoursLimit: number
  activeTaskCount: number
  totalHours: number
  peakWeekHours: number
  overloaded: boolean
  weeks: MemberWeekCell[]
  tasks: Array<{
    id: number
    projectId: number
    projectName: string
    wbsCode: string
    title: string
    status: string
    priority: string
    plannedStart?: string | null
    plannedEnd?: string | null
    plannedHours: number
    progressPct: number
  }>
}

export interface ResourceWorkloadResult {
  startDate: string
  endDate: string
  weekColumns: WeekColumn[]
  members: MemberWorkloadRow[]
  summary: {
    memberCount: number
    overloadedMembers: number
    overloadedCells: number
    totalScheduledHours: number
  }
}

export interface SprintTaskItem {
  linkId?: number
  sprintId?: number
  taskId: number
  storyPoints?: number
  wbsCode: string
  title: string
  taskType: string
  status: string
  priority: string
  assigneeId?: number | null
  assigneeName?: string | null
  plannedStart?: string | null
  plannedEnd?: string | null
  plannedHours: number
  progressPct: number
}

export interface PmpSprint {
  id: number
  projectId: number
  name: string
  goal?: string | null
  status: 'PLANNING' | 'ACTIVE' | 'COMPLETED'
  startDate: string
  endDate: string
  velocityPoints: number
  totalPoints: number
  donePoints: number
  taskCount: number
  doneCount: number
  tasks: SprintTaskItem[]
}

export interface SprintBoardResult {
  projectId: number
  sprints: PmpSprint[]
  backlog: SprintTaskItem[]
}

export interface SprintBurndownResult {
  sprintId: number
  sprintName: string
  totalPoints: number
  dates: string[]
  ideal: number[]
  actual: Array<number | null>
}

export const fetchResourceWorkload = (params?: { startDate?: string; weeks?: number; projectId?: number }) =>
  get<ResourceWorkloadResult>('/pmp/resources/workload', params)

export const updateMemberCapacity = (userId: number, weeklyHoursLimit: number) =>
  put<{ userId: number; weeklyHoursLimit: number }>('/pmp/resources/capacity/' + userId, { weeklyHoursLimit })

export const fetchSprintBoard = (projectId: number) =>
  get<SprintBoardResult>('/pmp/sprints/board', { projectId })

export const createSprint = (data: { projectId: number; name: string; goal?: string; startDate: string; endDate: string }) =>
  post<PmpSprint>('/pmp/sprints', data)

export const startSprint = (sprintId: number) =>
  post<PmpSprint>('/pmp/sprints/' + sprintId + '/start')

export const completeSprint = (sprintId: number) =>
  post<PmpSprint>('/pmp/sprints/' + sprintId + '/complete')

export const deleteSprint = (sprintId: number) =>
  del<void>('/pmp/sprints/' + sprintId)

export const assignTasksToSprint = (sprintId: number, taskIds: number[], defaultStoryPoints = 3) =>
  post<SprintBoardResult>('/pmp/sprints/' + sprintId + '/tasks', { taskIds, defaultStoryPoints })

export const removeTaskFromSprint = (sprintId: number, taskId: number) =>
  del<SprintBoardResult>('/pmp/sprints/' + sprintId + '/tasks/' + taskId)

export const updateSprintTaskPoints = (sprintId: number, taskId: number, storyPoints: number) =>
  patch<SprintBoardResult>('/pmp/sprints/' + sprintId + '/tasks/' + taskId + '/points', { storyPoints })

export const fetchSprintBurndown = (sprintId: number) =>
  get<SprintBurndownResult>('/pmp/sprints/' + sprintId + '/burndown')

/** 经鉴权接口下载任务上传附件（静态 /uploads/pmp 直链无法携带 Token 且非图片会被拦截） */
export async function downloadTaskAttachment(taskId: number, attachmentId: number, fallbackName = 'attachment') {
  const res = await http.request<Blob>({
    method: 'GET',
    url: '/pmp/tasks/' + taskId + '/collab/attachments/' + attachmentId + '/download',
    responseType: 'blob',
    timeout: 120000
  })
  const href = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = href
  a.download = fallbackName
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(href), 1000)
}
