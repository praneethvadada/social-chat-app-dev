export interface NotificationItem { id: number; type: string; title: string; body: string | null; link: string | null; createdAt: string; readAt: string | null }
export interface NotificationPref { type: string; enabled: boolean }
export interface SettingItem {
  key: string; label: string; description: string; unit: string; defaultValue: number; min: number; max: number; value: number
  updatedAt: string | null; updatedBy: string | null
}
