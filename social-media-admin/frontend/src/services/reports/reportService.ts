import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { Assignee, ReportDetail, ReportEvent, ReportFilters, ReportRow } from '@/types/reports'

const clean = (f: ReportFilters) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== '' && v !== false))
interface Versioned { version: number; reason: string }

export const reportService = {
  list: (f: ReportFilters) => api.get<Page<ReportRow>>('/reports', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<ReportDetail>(`/reports/${id}`).then((r) => r.data),
  assignees: () => api.get<Assignee[]>('/reports/assignees').then((r) => r.data),
  sync: () => api.post<{ ingested: number }>('/reports/sync').then((r) => r.data),
  assign: (id: number, b: Versioned & { assigneeId: number }) => api.patch<ReportRow>(`/reports/${id}/assign`, b).then((r) => r.data),
  setPriority: (id: number, b: Versioned & { priority: string }) => api.patch<ReportRow>(`/reports/${id}/priority`, b).then((r) => r.data),
  setStatus: (id: number, b: Versioned & { status: string }) => api.patch<ReportRow>(`/reports/${id}/status`, b).then((r) => r.data),
  escalate: (id: number, b: Versioned) => api.post<ReportRow>(`/reports/${id}/escalate`, b).then((r) => r.data),
  resolve: (id: number, b: Versioned & { decision: string }) => api.post<ReportRow>(`/reports/${id}/resolve`, b).then((r) => r.data),
  reject: (id: number, b: Versioned) => api.post<ReportRow>(`/reports/${id}/reject`, b).then((r) => r.data),
  addNote: (id: number, note: string) => api.post<ReportEvent>(`/reports/${id}/notes`, { note }).then((r) => r.data),
}
