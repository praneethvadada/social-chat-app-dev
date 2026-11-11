import { api } from '@/services/api/client'
import type { DashboardAnalytics, DashboardOverview } from '@/types/api'

export interface DateRangeParams { from?: string; to?: string }

export const dashboardService = {
  overview: () => api.get<DashboardOverview>('/dashboard/overview').then((r) => r.data),
  analytics: (p: DateRangeParams) => api.get<DashboardAnalytics>('/dashboard/analytics', { params: p }).then((r) => r.data),
}
