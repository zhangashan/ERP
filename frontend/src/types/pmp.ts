import type { Decimal, PageQuery, PageResult } from './api'

// ============================================================================
// 枚举与字典常量（1:1 对齐 api-contract-pmp.md & V5/V6 SQL）
// ============================================================================

export type PmpPhase =
  | 'INITIATING'
  | 'PLANNING'
  | 'EXECUTING'
  | 'MONITORING'
  | 'CLOSING'
  | 'CLOSED'
  | 'ON_HOLD'

export type PmpHealth = 'GREEN' | 'YELLOW' | 'RED'

export type PowerInterestLevel = 'HIGH' | 'LOW'

export type EngagementLevel = 'UNAWARE' | 'RESISTANT' | 'NEUTRAL' | 'SUPPORTIVE' | 'LEADING'

export type ErpLinkType = 'PURCHASE' | 'ASSEMBLY' | 'SALE'

export type PmpTaskType = 'PHASE' | 'TASK' | 'MILESTONE'

export type PmpTaskStatus = 'TODO' | 'IN_PROGRESS' | 'REVIEW' | 'DONE' | 'BLOCKED'

export type PmpPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'

export type DepType = 'FS' | 'SS' | 'FF' | 'SF'

export type CostType = 'LABOR' | 'MATERIAL' | 'OUTSOURCE' | 'OTHER'

export type RiskCategory =
  | 'TECHNICAL'
  | 'SCHEDULE'
  | 'COST'
  | 'SUPPLY_CHAIN'
  | 'RESOURCE'
  | 'EXTERNAL'

export type RiskResponseStrategy = 'AVOID' | 'TRANSFER' | 'MITIGATE' | 'ACCEPT'

export type RiskStatus = 'OPEN' | 'MITIGATING' | 'CLOSED' | 'OCCURRED'

export type RiskLevel = 'HIGH' | 'MEDIUM' | 'LOW'

export type IssueSeverity = 'LOW' | 'MEDIUM' | 'HIGH' | 'BLOCKER'

export type IssueStatus = 'OPEN' | 'IN_PROGRESS' | 'RESOLVED' | 'CLOSED'

export type ChangeRequestStatus = 'DRAFT' | 'SUBMITTED' | 'APPROVED' | 'REJECTED'

export type LessonCategory = 'SUCCESS' | 'FAILURE' | 'PROCESS' | 'TECHNICAL'

export type ElTagType = 'primary' | 'success' | 'warning' | 'danger' | 'info'

export interface EnumMeta {
  label: string
  tagType: ElTagType
  color?: string
}

export const PMP_PHASE_MAP: Record<PmpPhase, EnumMeta> = {
  INITIATING: { label: '启动', tagType: 'info', color: '#64748b' },
  PLANNING: { label: '规划', tagType: 'primary', color: '#3b82f6' },
  EXECUTING: { label: '执行', tagType: 'warning', color: '#f59e0b' },
  MONITORING: { label: '监控', tagType: 'primary', color: '#6366f1' },
  CLOSING: { label: '收尾', tagType: 'success', color: '#10b981' },
  CLOSED: { label: '已结项', tagType: 'success', color: '#059669' },
  ON_HOLD: { label: '暂停', tagType: 'danger', color: '#ef4444' }
}

export const PMP_HEALTH_MAP: Record<PmpHealth, EnumMeta> = {
  GREEN: { label: '健康（绿灯）', tagType: 'success', color: '#10b981' },
  YELLOW: { label: '预警（黄灯）', tagType: 'warning', color: '#f59e0b' },
  RED: { label: '失控（红灯）', tagType: 'danger', color: '#ef4444' }
}

export const ENGAGEMENT_MAP: Record<EngagementLevel, EnumMeta> = {
  UNAWARE: { label: '不知晓', tagType: 'info' },
  RESISTANT: { label: '抵制', tagType: 'danger' },
  NEUTRAL: { label: '中立', tagType: 'warning' },
  SUPPORTIVE: { label: '支持', tagType: 'primary' },
  LEADING: { label: '领导', tagType: 'success' }
}

export const ERP_LINK_TYPE_MAP: Record<ErpLinkType, EnumMeta> = {
  PURCHASE: { label: '采购单', tagType: 'warning', color: '#f59e0b' },
  ASSEMBLY: { label: '组装单', tagType: 'primary', color: '#6366f1' },
  SALE: { label: '销售单', tagType: 'success', color: '#10b981' }
}

export const TASK_TYPE_MAP: Record<PmpTaskType, EnumMeta> = {
  PHASE: { label: '阶段', tagType: 'primary', color: '#4f46e5' },
  TASK: { label: '任务', tagType: 'info', color: '#0ea5e9' },
  MILESTONE: { label: '里程碑', tagType: 'warning', color: '#f59e0b' }
}

export const TASK_STATUS_MAP: Record<PmpTaskStatus, EnumMeta> = {
  TODO: { label: '待办', tagType: 'info', color: '#64748b' },
  IN_PROGRESS: { label: '进行中', tagType: 'primary', color: '#3b82f6' },
  REVIEW: { label: '评审中', tagType: 'warning', color: '#8b5cf6' },
  DONE: { label: '已完成', tagType: 'success', color: '#10b981' },
  BLOCKED: { label: '已阻塞', tagType: 'danger', color: '#ef4444' }
}

export const TASK_STATUS_COLUMNS: PmpTaskStatus[] = [
  'TODO',
  'IN_PROGRESS',
  'REVIEW',
  'DONE',
  'BLOCKED'
]

export const PRIORITY_MAP: Record<PmpPriority, EnumMeta> = {
  LOW: { label: '低', tagType: 'info', color: '#94a3b8' },
  MEDIUM: { label: '中', tagType: 'primary', color: '#3b82f6' },
  HIGH: { label: '高', tagType: 'warning', color: '#f59e0b' },
  CRITICAL: { label: '紧急', tagType: 'danger', color: '#ef4444' }
}

export const DEP_TYPE_MAP: Record<DepType, string> = {
  FS: 'FS（完成-开始）',
  SS: 'SS（开始-开始）',
  FF: 'FF（完成-完成）',
  SF: 'SF（开始-完成）'
}

export const COST_TYPE_MAP: Record<CostType, EnumMeta> = {
  LABOR: { label: '人力成本', tagType: 'primary', color: '#4f46e5' },
  MATERIAL: { label: '物料采购', tagType: 'warning', color: '#f59e0b' },
  OUTSOURCE: { label: '外包服务', tagType: 'info', color: '#0ea5e9' },
  OTHER: { label: '其他费用', tagType: 'success', color: '#10b981' }
}

export const RISK_CATEGORY_MAP: Record<RiskCategory, EnumMeta> = {
  TECHNICAL: { label: '技术风险', tagType: 'primary' },
  SCHEDULE: { label: '进度风险', tagType: 'warning' },
  COST: { label: '成本风险', tagType: 'danger' },
  SUPPLY_CHAIN: { label: '供应链风险', tagType: 'warning' },
  RESOURCE: { label: '资源风险', tagType: 'info' },
  EXTERNAL: { label: '外部环境', tagType: 'info' }
}

export const RISK_STRATEGY_MAP: Record<RiskResponseStrategy, EnumMeta> = {
  AVOID: { label: '规避', tagType: 'danger' },
  TRANSFER: { label: '转移', tagType: 'warning' },
  MITIGATE: { label: '减轻', tagType: 'primary' },
  ACCEPT: { label: '接受', tagType: 'info' }
}

export const RISK_STATUS_MAP: Record<RiskStatus, EnumMeta> = {
  OPEN: { label: '开放', tagType: 'danger' },
  MITIGATING: { label: '应对中', tagType: 'warning' },
  CLOSED: { label: '已关闭', tagType: 'success' },
  OCCURRED: { label: '已发生', tagType: 'danger' }
}

export const ISSUE_SEVERITY_MAP: Record<IssueSeverity, EnumMeta> = {
  LOW: { label: '低', tagType: 'info' },
  MEDIUM: { label: '中', tagType: 'primary' },
  HIGH: { label: '高', tagType: 'warning' },
  BLOCKER: { label: '阻塞', tagType: 'danger' }
}

export const ISSUE_STATUS_MAP: Record<IssueStatus, EnumMeta> = {
  OPEN: { label: '待处理', tagType: 'danger' },
  IN_PROGRESS: { label: '处理中', tagType: 'primary' },
  RESOLVED: { label: '已解决', tagType: 'success' },
  CLOSED: { label: '已关闭', tagType: 'info' }
}

export const CHANGE_STATUS_MAP: Record<ChangeRequestStatus, EnumMeta> = {
  DRAFT: { label: '草稿', tagType: 'info' },
  SUBMITTED: { label: '待审批', tagType: 'warning' },
  APPROVED: { label: '已批准', tagType: 'success' },
  REJECTED: { label: '已驳回', tagType: 'danger' }
}

export const LESSON_CATEGORY_MAP: Record<LessonCategory, EnumMeta> = {
  SUCCESS: { label: '成功经验', tagType: 'success', color: '#10b981' },
  FAILURE: { label: '教训改进', tagType: 'danger', color: '#ef4444' },
  PROCESS: { label: '流程优化', tagType: 'primary', color: '#4f46e5' },
  TECHNICAL: { label: '技术沉淀', tagType: 'warning', color: '#f59e0b' }
}

// ============================================================================
// 1. 项目组合、立项章程、干系人与 ERP 联动
// ============================================================================

export interface PmpProject {
  id: number
  code: string
  name: string
  customerId?: number | null
  customerName?: string | null
  pmUserId?: number | null
  pmUserName?: string | null
  sponsorName?: string | null
  charterSummary?: string | null
  scopeStatement?: string | null
  phase: PmpPhase
  health: PmpHealth
  plannedStartDate?: string | null
  plannedEndDate?: string | null
  actualStartDate?: string | null
  actualEndDate?: string | null
  budgetBac: Decimal
  progressPct: Decimal
  stakeholderCount?: number
  createdAt?: string
  updatedAt?: string
}

export interface PmpProjectSummary {
  totalProjects: number
  executingCount: number
  greenCount: number
  yellowCount: number
  redCount: number
  totalBudgetBac: Decimal
}

export interface PmpProjectPage extends PageResult<PmpProject> {
  summary?: PmpProjectSummary
}

export interface PmpProjectEvmBrief {
  pv: Decimal
  ev: Decimal
  ac: Decimal
  spi: Decimal
  cpi: Decimal
  bac?: Decimal
}

export interface PmpProjectDetail extends PmpProject {
  stakeholderCount?: number
  evmSummary?: PmpProjectEvmBrief
  erpLinkSummary?: {
    totalCount?: number
    purchaseCount?: number
    assemblyCount?: number
    saleCount?: number
    inboundPurchaseTotal?: Decimal
  }
}

export interface PmpProjectQuery extends PageQuery {
  keyword?: string
  phase?: PmpPhase | ''
  health?: PmpHealth | ''
  pmUserId?: number | ''
  customerId?: number | ''
}

export interface PmpProjectPayload {
  code: string
  name: string
  customerId?: number | null
  pmUserId?: number | null
  sponsorName?: string | null
  charterSummary?: string | null
  scopeStatement?: string | null
  phase: PmpPhase
  health: PmpHealth
  plannedStartDate?: string | null
  plannedEndDate?: string | null
  actualStartDate?: string | null
  actualEndDate?: string | null
  budgetBac: number
  progressPct?: number
}

export interface PmpStakeholder {
  id: number
  projectId: number
  name: string
  roleTitle?: string | null
  organization?: string | null
  powerLevel: PowerInterestLevel
  interestLevel: PowerInterestLevel
  engagementLevel: EngagementLevel
  communicationPlan?: string | null
  contactInfo?: string | null
  createdAt?: string
}

export interface StakeholderQuadrantCounts {
  manageClosely: number
  keepSatisfied: number
  keepInformed: number
  monitor: number
}

export interface PmpStakeholderListResult {
  list: PmpStakeholder[]
  quadrants?: StakeholderQuadrantCounts
}

export interface PmpStakeholderPayload {
  name: string
  roleTitle?: string | null
  organization?: string | null
  powerLevel: PowerInterestLevel
  interestLevel: PowerInterestLevel
  engagementLevel: EngagementLevel
  communicationPlan?: string | null
  contactInfo?: string | null
}

export interface PmpErpLink {
  id: number
  projectId: number
  linkType: ErpLinkType
  refOrderId: number
  refOrderNo: string
  amount: Decimal
  liveStatus?: string | null
  liveAmount?: Decimal | null
  remark?: string | null
  createdAt?: string
}

export interface PmpErpLinkListResult {
  list: PmpErpLink[]
  inboundPurchaseTotal?: Decimal
}

export interface PmpErpLinkPayload {
  linkType: ErpLinkType
  refOrderId: number
  remark?: string | null
}

// ============================================================================
// 2. WBS 任务、敏捷看板、甘特图、CPM 关键路径与工时
// ============================================================================

export interface PmpTask {
  id: number
  projectId: number
  parentId?: number | null
  wbsCode: string
  title: string
  description?: string | null
  taskType: PmpTaskType
  status: PmpTaskStatus
  priority: PmpPriority
  assigneeId?: number | null
  assigneeName?: string | null
  plannedStart?: string | null
  plannedEnd?: string | null
  actualStart?: string | null
  actualEnd?: string | null
  plannedHours: Decimal
  actualHours: Decimal
  plannedValuePv: Decimal
  progressPct: Decimal
  isCriticalPath: boolean
  sortOrder?: number
  children?: PmpTask[]
}

export interface PmpTaskDependency {
  id: number
  projectId?: number
  predecessorTaskId: number
  successorTaskId: number
  depType: DepType
  lagDays: number
}

export interface PmpTaskListResult {
  list: PmpTask[]
  dependencies: PmpTaskDependency[]
}

export interface PmpTaskQuery {
  view?: 'TREE' | 'FLAT' | 'KANBAN'
  status?: PmpTaskStatus | ''
  assigneeId?: number | ''
  priority?: PmpPriority | ''
  onlyCritical?: boolean
}

export interface PmpTaskPayload {
  parentId?: number | null
  wbsCode: string
  title: string
  description?: string | null
  taskType: PmpTaskType
  status: PmpTaskStatus
  priority: PmpPriority
  assigneeId?: number | null
  plannedStart?: string | null
  plannedEnd?: string | null
  actualStart?: string | null
  actualEnd?: string | null
  plannedHours: number
  plannedValuePv: number
  progressPct: number
  sortOrder?: number
}

export interface PmpTaskStatusPayload {
  status: PmpTaskStatus
  progressPct?: number
  sortOrder?: number
}

export interface PmpDependencyPayload {
  predecessorTaskId: number
  successorTaskId: number
  depType: DepType
  lagDays: number
}

export interface CpmNode {
  taskId: number
  wbsCode: string
  title: string
  durationDays: number
  es: number
  ef: number
  ls: number
  lf: number
  totalFloat: number
  isCritical: boolean
}

export interface CpmResult {
  projectId: number
  projectDurationDays: number
  criticalPathTaskIds: number[]
  nodes: CpmNode[]
}

export interface PmpTimesheet {
  id: number
  projectId: number
  taskId: number
  taskTitle?: string | null
  taskWbsCode?: string | null
  userId?: number | null
  userName?: string | null
  workDate: string
  hours: Decimal
  hourlyRate: Decimal
  note?: string | null
  createdAt?: string
}

export interface PmpTimesheetQuery extends PageQuery {
  taskId?: number | ''
  userId?: number | ''
  startDate?: string
  endDate?: string
}

export interface PmpTimesheetPayload {
  workDate: string
  hours: number
  hourlyRate: number
  note?: string | null
}

// ============================================================================
// 3. EVM 挣值管理与成本监控
// ============================================================================

export interface EvmCostBreakdownItem {
  costType: CostType
  amount: Decimal
}

export interface EvmSCurvePoint {
  snapshotDate: string
  pv: Decimal
  ev: Decimal
  ac: Decimal
  bac: Decimal
}

export interface EvmReport {
  bac: Decimal
  pv: Decimal
  ev: Decimal
  ac: Decimal
  sv: Decimal
  cv: Decimal
  spi: Decimal
  cpi: Decimal
  eac: Decimal
  etc: Decimal
  vac: Decimal
  costBreakdown: EvmCostBreakdownItem[]
  sCurve: EvmSCurvePoint[]
}

export interface PmpCostEntry {
  id: number
  projectId: number
  taskId?: number | null
  taskTitle?: string | null
  costType: CostType
  amount: Decimal
  incurredDate: string
  refOrderNo?: string | null
  description?: string | null
  operatorId?: number | null
  operatorName?: string | null
  createdAt?: string
}

export interface PmpCostQuery extends PageQuery {
  costType?: CostType | ''
  startDate?: string
  endDate?: string
}

export interface PmpCostPayload {
  taskId?: number | null
  costType: CostType
  amount: number
  incurredDate: string
  refOrderNo?: string | null
  description?: string | null
}

// ============================================================================
// 4. RAID 风险、问题与 CCB 变更控制
// ============================================================================

export interface PmpRisk {
  id: number
  projectId: number
  code: string
  title: string
  category: RiskCategory
  probability: number
  impact: number
  score: number
  responseStrategy: RiskResponseStrategy
  mitigationPlan?: string | null
  contingencyPlan?: string | null
  ownerId?: number | null
  ownerName?: string | null
  status: RiskStatus
  createdAt?: string
}

export interface PmpRiskQuery extends PageQuery {
  category?: RiskCategory | ''
  status?: RiskStatus | ''
  probability?: number | ''
  impact?: number | ''
  minScore?: number | ''
}

export interface PmpRiskPayload {
  code: string
  title: string
  category: RiskCategory
  probability: number
  impact: number
  responseStrategy: RiskResponseStrategy
  mitigationPlan?: string | null
  contingencyPlan?: string | null
  ownerId?: number | null
  status?: RiskStatus
}

export interface RiskMatrixCell {
  probability: number
  impact: number
  score: number
  count: number
  level: RiskLevel
}

export interface RiskMatrixResult {
  cells: RiskMatrixCell[]
}

export interface PmpIssue {
  id: number
  projectId: number
  taskId?: number | null
  taskTitle?: string | null
  code: string
  title: string
  severity: IssueSeverity
  ownerId?: number | null
  ownerName?: string | null
  dueDate?: string | null
  rootCause?: string | null
  resolution?: string | null
  status: IssueStatus
  createdAt?: string
}

export interface PmpIssueQuery extends PageQuery {
  severity?: IssueSeverity | ''
  status?: IssueStatus | ''
  ownerId?: number | ''
}

export interface PmpIssuePayload {
  taskId?: number | null
  code: string
  title: string
  severity: IssueSeverity
  ownerId?: number | null
  dueDate?: string | null
  rootCause?: string | null
  resolution?: string | null
  status?: IssueStatus
}

export interface PmpChangeRequest {
  id: number
  projectId: number
  crNo: string
  title: string
  reason?: string | null
  scopeImpact?: string | null
  scheduleImpactDays: number
  costImpactAmount: Decimal
  status: ChangeRequestStatus
  requesterId?: number | null
  requesterName?: string | null
  approverId?: number | null
  approverName?: string | null
  approvalComment?: string | null
  approvedAt?: string | null
  createdAt?: string
}

export interface PmpChangeQuery extends PageQuery {
  status?: ChangeRequestStatus | ''
}

export interface PmpChangePayload {
  title: string
  reason?: string | null
  scopeImpact?: string | null
  scheduleImpactDays: number
  costImpactAmount: number
  submitNow?: boolean
  status?: ChangeRequestStatus
}

export interface PmpChangeReviewPayload {
  decision: 'APPROVED' | 'REJECTED'
  approvalComment?: string
  applyCostToBac: boolean
}

// ============================================================================
// 5. 项目复盘与经验教训库
// ============================================================================

export interface PmpLesson {
  id: number
  projectId: number
  projectCode?: string | null
  projectName?: string | null
  phase: PmpPhase
  category: LessonCategory
  title: string
  situation?: string | null
  recommendation?: string | null
  tags?: string | null
  authorId?: number | null
  authorName?: string | null
  createdAt?: string
}

export interface PmpLessonQuery extends PageQuery {
  projectId?: number | ''
  phase?: PmpPhase | ''
  category?: LessonCategory | ''
  tag?: string
  keyword?: string
}

export interface PmpLessonPayload {
  projectId: number
  phase: PmpPhase
  category: LessonCategory
  title: string
  situation?: string | null
  recommendation?: string | null
  tags?: string | null
}

// ============================================================================
// 工具函数
// ============================================================================

export function toNum(v: Decimal | null | undefined, fallback = 0): number {
  if (v === null || v === undefined || v === '') return fallback
  const n = typeof v === 'number' ? v : Number(v)
  return Number.isFinite(n) ? n : fallback
}

export function formatMoney(v: Decimal | null | undefined): string {
  const n = toNum(v, 0)
  return '¥' + n.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

export function getRiskLevel(score: number): RiskLevel {
  if (score >= 15) return 'HIGH'
  if (score >= 6) return 'MEDIUM'
  return 'LOW'
}
