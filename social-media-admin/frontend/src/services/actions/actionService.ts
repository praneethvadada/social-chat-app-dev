import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { ActionDetail, ActionRow } from '@/types/actions'

const clean = (f: Record<string, string | number | undefined>) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))

export const actionService = {
  list: (f: Record<string, string | number | undefined>) => api.get<Page<ActionRow>>('/moderation-actions', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<ActionDetail>(`/moderation-actions/${id}`).then((r) => r.data),
}
