import { get } from '@/utils/request'
import type { PageQuery, PageResult } from '@/types/api'

export interface AuditLogItem {
  id: number
  userId?: number | null
  username: string
  module: string
  action: string
  targetId?: string | number | null
  summary: string
  requestMethod: string
  requestPath: string
  ipAddress?: string | null
  statusCode: number
  durationMs?: number | null
  requestParams?: string | null
  createdAt: string
}

export interface AuditLogQuery extends PageQuery {
  module?: string
  username?: string
  action?: string
  startDate?: string
  endDate?: string
}

export const fetchAuditLogs = (params: AuditLogQuery) =>
  get<PageResult<AuditLogItem>>('/system/audit-logs', params)
