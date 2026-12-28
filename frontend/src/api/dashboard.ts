import { get } from '@/utils/request'
import type { DashboardSummary, DashboardV2Overview } from '@/types/api'

export const fetchDashboardSummary = () => get<DashboardSummary & Partial<DashboardV2Overview>>('/dashboard/summary')

export const fetchDashboardV2Overview = () =>
  get<DashboardV2Overview>('/dashboard/v2-overview', undefined, { silent: true })
