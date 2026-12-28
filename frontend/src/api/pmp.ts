import { del, get, patch, post, put } from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  CpmResult,
  EvmReport,
  ErpLinkType,
  PmpChangePayload,
  PmpChangeQuery,
  PmpChangeRequest,
  PmpChangeReviewPayload,
  PmpCostEntry,
  PmpCostPayload,
  PmpCostQuery,
  PmpDependencyPayload,
  PmpErpLink,
  PmpErpLinkListResult,
  PmpErpLinkPayload,
  PmpIssue,
  PmpIssuePayload,
  PmpIssueQuery,
  PmpLesson,
  PmpLessonPayload,
  PmpLessonQuery,
  PmpProject,
  PmpProjectDetail,
  PmpProjectPage,
  PmpProjectPayload,
  PmpProjectQuery,
  PmpRisk,
  PmpRiskPayload,
  PmpRiskQuery,
  PmpStakeholder,
  PmpStakeholderListResult,
  PmpStakeholderPayload,
  PmpTask,
  PmpTaskDependency,
  PmpTaskListResult,
  PmpTaskPayload,
  PmpTaskQuery,
  PmpTaskStatusPayload,
  PmpTimesheet,
  PmpTimesheetPayload,
  PmpTimesheetQuery,
  RiskMatrixResult
} from '@/types/pmp'

function cleanParams<T extends object>(params?: T): Record<string, unknown> {
  const out: Record<string, unknown> = {}
  if (!params) return out
  for (const [k, v] of Object.entries(params as Record<string, unknown>)) {
    if (v === undefined || v === null || v === '') continue
    out[k] = typeof v === 'string' ? v.trim() : v
  }
  return out
}

// ============================================================================
// 二、项目组合、立项、干系人与 ERP 联动（12 个接口）
// ============================================================================

export const fetchPmpProjects = (params?: PmpProjectQuery) =>
  get<PmpProjectPage>('/pmp/projects', cleanParams({ page: 1, pageSize: 10, ...params }))

export const fetchPmpProjectDetail = (id: number) =>
  get<PmpProjectDetail>(`/pmp/projects/${id}`)

export const createPmpProject = (data: PmpProjectPayload) =>
  post<PmpProject>('/pmp/projects', data)

export const updatePmpProject = (id: number, data: PmpProjectPayload) =>
  put<PmpProject>(`/pmp/projects/${id}`, data)

export const deletePmpProject = (id: number) =>
  del<void>(`/pmp/projects/${id}`)

export const fetchStakeholders = (projectId: number) =>
  get<PmpStakeholderListResult | PmpStakeholder[]>(`/pmp/projects/${projectId}/stakeholders`)

export const createStakeholder = (projectId: number, data: PmpStakeholderPayload) =>
  post<PmpStakeholder>(`/pmp/projects/${projectId}/stakeholders`, data)

export const updateStakeholder = (id: number, data: PmpStakeholderPayload) =>
  put<PmpStakeholder>(`/pmp/stakeholders/${id}`, data)

export const deleteStakeholder = (id: number) =>
  del<void>(`/pmp/stakeholders/${id}`)

export const fetchErpLinks = (projectId: number, linkType?: ErpLinkType | '') =>
  get<PmpErpLinkListResult | PmpErpLink[]>(
    `/pmp/projects/${projectId}/erp-links`,
    cleanParams({ linkType })
  )

export const createErpLink = (projectId: number, data: PmpErpLinkPayload) =>
  post<PmpErpLink>(`/pmp/projects/${projectId}/erp-links`, data)

export const deleteErpLink = (id: number) =>
  del<void>(`/pmp/erp-links/${id}`)

// ============================================================================
// 三、WBS 任务、敏捷看板、甘特图、CPM 关键路径与工时（11 个接口）
// ============================================================================

export const fetchPmpTasks = (projectId: number, params?: PmpTaskQuery) =>
  get<PmpTaskListResult | PmpTask[]>(`/pmp/projects/${projectId}/tasks`, cleanParams(params))

export const createPmpTask = (projectId: number, data: PmpTaskPayload) =>
  post<PmpTask>(`/pmp/projects/${projectId}/tasks`, data)

export const updatePmpTask = (id: number, data: PmpTaskPayload) =>
  put<PmpTask>(`/pmp/tasks/${id}`, data)

export const patchPmpTaskStatus = (id: number, data: PmpTaskStatusPayload) =>
  patch<PmpTask>(`/pmp/tasks/${id}/status`, data)

export const deletePmpTask = (id: number, cascade = false) =>
  del<void>(`/pmp/tasks/${id}`, { params: { cascade } })

export const createTaskDependency = (projectId: number, data: PmpDependencyPayload) =>
  post<PmpTaskDependency>(`/pmp/projects/${projectId}/dependencies`, data)

export const deleteTaskDependency = (id: number) =>
  del<void>(`/pmp/dependencies/${id}`)

export const fetchProjectCpm = (projectId: number, persist = true) =>
  get<CpmResult>(`/pmp/projects/${projectId}/cpm`, { persist })

export const fetchTimesheets = (projectId: number, params?: PmpTimesheetQuery) =>
  get<PageResult<PmpTimesheet>>(
    `/pmp/projects/${projectId}/timesheets`,
    cleanParams({ page: 1, pageSize: 20, ...params })
  )

export const createTimesheet = (taskId: number, data: PmpTimesheetPayload) =>
  post<PmpTimesheet>(`/pmp/tasks/${taskId}/timesheets`, data)

export const deleteTimesheet = (id: number) =>
  del<void>(`/pmp/timesheets/${id}`)

// ============================================================================
// 四、EVM 挣值管理与成本监控（5 个接口）
// ============================================================================

export const fetchProjectEvm = (projectId: number) =>
  get<EvmReport>(`/pmp/projects/${projectId}/evm`)

export const createEvmSnapshot = (projectId: number) =>
  post<void>(`/pmp/projects/${projectId}/evm/snapshot`)

export const fetchProjectCosts = (projectId: number, params?: PmpCostQuery) =>
  get<PageResult<PmpCostEntry>>(
    `/pmp/projects/${projectId}/costs`,
    cleanParams({ page: 1, pageSize: 10, ...params })
  )

export const createProjectCost = (projectId: number, data: PmpCostPayload) =>
  post<PmpCostEntry>(`/pmp/projects/${projectId}/costs`, data)

export const deleteProjectCost = (id: number) =>
  del<void>(`/pmp/costs/${id}`)

// ============================================================================
// 五、RAID 风险、问题与 CCB 变更控制（13 个接口）
// ============================================================================

export const fetchProjectRisks = (projectId: number, params?: PmpRiskQuery) =>
  get<PageResult<PmpRisk>>(
    `/pmp/projects/${projectId}/risks`,
    cleanParams({ page: 1, pageSize: 10, ...params })
  )

export const fetchRiskMatrix = (projectId: number) =>
  get<RiskMatrixResult>(`/pmp/projects/${projectId}/risks/matrix`)

export const createProjectRisk = (projectId: number, data: PmpRiskPayload) =>
  post<PmpRisk>(`/pmp/projects/${projectId}/risks`, data)

export const updateProjectRisk = (id: number, data: PmpRiskPayload) =>
  put<PmpRisk>(`/pmp/risks/${id}`, data)

export const deleteProjectRisk = (id: number) =>
  del<void>(`/pmp/risks/${id}`)

export const fetchProjectIssues = (projectId: number, params?: PmpIssueQuery) =>
  get<PageResult<PmpIssue>>(
    `/pmp/projects/${projectId}/issues`,
    cleanParams({ page: 1, pageSize: 10, ...params })
  )

export const createProjectIssue = (projectId: number, data: PmpIssuePayload) =>
  post<PmpIssue>(`/pmp/projects/${projectId}/issues`, data)

export const updateProjectIssue = (id: number, data: PmpIssuePayload) =>
  put<PmpIssue>(`/pmp/issues/${id}`, data)

export const deleteProjectIssue = (id: number) =>
  del<void>(`/pmp/issues/${id}`)

export const fetchChangeRequests = (projectId: number, params?: PmpChangeQuery) =>
  get<PageResult<PmpChangeRequest>>(
    `/pmp/projects/${projectId}/changes`,
    cleanParams({ page: 1, pageSize: 10, ...params })
  )

export const createChangeRequest = (projectId: number, data: PmpChangePayload) =>
  post<PmpChangeRequest>(`/pmp/projects/${projectId}/changes`, data)

export const updateChangeRequest = (id: number, data: PmpChangePayload) =>
  put<PmpChangeRequest>(`/pmp/changes/${id}`, data)

export const reviewChangeRequest = (id: number, data: PmpChangeReviewPayload) =>
  post<PmpChangeRequest>(`/pmp/changes/${id}/review`, data)

// ============================================================================
// 六、项目复盘与经验教训库（4 个接口）
// ============================================================================

export const fetchPmpLessons = (params?: PmpLessonQuery) =>
  get<PageResult<PmpLesson>>('/pmp/lessons', cleanParams({ page: 1, pageSize: 10, ...params }))

export const createPmpLesson = (data: PmpLessonPayload) =>
  post<PmpLesson>('/pmp/lessons', data)

export const updatePmpLesson = (id: number, data: PmpLessonPayload) =>
  put<PmpLesson>(`/pmp/lessons/${id}`, data)

export const deletePmpLesson = (id: number) =>
  del<void>(`/pmp/lessons/${id}`)
