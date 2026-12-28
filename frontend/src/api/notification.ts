import { get, post } from '@/utils/request'
import type { PageResult } from '@/types/api'

export type NotificationType = 'LOW_STOCK' | 'ORDER_TODO' | 'SYSTEM'

export interface NotificationItem {
  id: number
  userId?: number | null
  type: NotificationType
  title: string
  content: string
  linkPath?: string | null
  isRead: boolean | number
  createdAt: string
}

export interface NotificationListResult extends PageResult<NotificationItem> {
  unreadCount?: number
}

export const fetchNotifications = (params: {
  page?: number
  pageSize?: number
  onlyUnread?: boolean
  type?: NotificationType
}) => get<NotificationListResult>('/notifications', { page: 1, pageSize: 20, ...params }, { silent: true })

export const fetchUnreadCount = () =>
  get<{ unreadCount: number }>('/notifications/unread-count', undefined, { silent: true })

export const markNotificationRead = (id: number) =>
  post<unknown>(`/notifications/${id}/read`, undefined, { silent: true })

export const markAllNotificationsRead = () =>
  post<unknown>('/notifications/read-all')
