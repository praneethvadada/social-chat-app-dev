import { api } from '@/services/api/client'
import type { SettingItem } from '@/types/notifications'

export const settingsService = {
  list: () => api.get<SettingItem[]>('/settings').then((r) => r.data),
  set: (key: string, value: number, reason: string) => api.put<SettingItem[]>(`/settings/${key}`, { value, reason }).then((r) => r.data),
}
