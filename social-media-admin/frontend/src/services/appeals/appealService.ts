import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { AppealDetail, AppealRow } from '@/types/appeals'

const clean = (f: Record<string, string | number | undefined>) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))

export const appealService = {
  list: (f: Record<string, string | number | undefined>) => api.get<Page<AppealRow>>('/appeals', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<AppealDetail>(`/appeals/${id}`).then((r) => r.data),
  claim: (id: number, version: number) => api.post<AppealDetail>(`/appeals/${id}/claim`, { version }).then((r) => r.data),
  requestInfo: (id: number, version: number, reason: string) => api.post<AppealDetail>(`/appeals/${id}/request-info`, { version, reason }).then((r) => r.data),
  escalate: (id: number, version: number, reason: string) => api.post<AppealDetail>(`/appeals/${id}/escalate`, { version, reason }).then((r) => r.data),
  decide: (id: number, b: { version: number; decision: 'APPROVE' | 'REDUCE' | 'REJECT'; reason: string; newExpiresAt?: string }) =>
    api.post<AppealDetail>(`/appeals/${id}/decide`, b).then((r) => r.data),
}
