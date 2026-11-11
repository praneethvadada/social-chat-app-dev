import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { AdminRow, AuditRow } from '@/types/admins'

const clean = (f: Record<string, string | number | undefined>) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))

export const adminService = {
  list: (f: Record<string, string | number | undefined>) => api.get<Page<AdminRow>>('/administrators', { params: clean(f) }).then((r) => r.data),
  create: (b: { email: string; username: string; name: string; password: string; role: string; reason: string }) => api.post<AdminRow>('/administrators', b).then((r) => r.data),
  update: (id: number, b: { name?: string; role?: string; status?: string; reason: string }) => api.patch<AdminRow>(`/administrators/${id}`, b).then((r) => r.data),
  resetMfa: (id: number, reason: string) => api.post(`/administrators/${id}/reset-mfa`, { reason }).then((r) => r.data),
  audit: (f: Record<string, string | number | undefined>) => api.get<Page<AuditRow>>('/audit-logs', { params: clean(f) }).then((r) => r.data),
}
