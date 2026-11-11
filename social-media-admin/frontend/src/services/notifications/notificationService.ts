import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { NotificationItem, NotificationPref } from '@/types/notifications'

export const notificationService = {
  list: (f: { unread?: boolean; page: number; size: number }) => api.get<Page<NotificationItem>>('/notifications', { params: f }).then((r) => r.data),
  unreadCount: () => api.get<{ count: number }>('/notifications/unread-count').then((r) => r.data.count),
  read: (id: number) => api.post(`/notifications/${id}/read`).then((r) => r.data),
  readAll: () => api.post<{ updated: number }>('/notifications/read-all').then((r) => r.data),
  prefs: () => api.get<NotificationPref[]>('/notifications/preferences').then((r) => r.data),
  setPref: (type: string, enabled: boolean) => api.put<NotificationPref[]>(`/notifications/preferences/${type}`, { enabled }).then((r) => r.data),
}
