import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { GroupDetail, GroupRow } from '@/types/groups'

const clean = (f: Record<string, string | number | undefined>) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))

export const groupService = {
  list: (f: Record<string, string | number | undefined>) => api.get<Page<GroupRow>>('/groups', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<GroupDetail>(`/groups/${id}`).then((r) => r.data),
  act: (id: number, op: 'restrict' | 'suspend' | 'restore', b: { reason: string; internalNotes?: string }, key: string) =>
    api.post<{ actionId: number; enforcement: 'APPLIED' | 'PENDING_RETRY' }>(`/groups/${id}/${op}`, b, { headers: { 'Idempotency-Key': key } }).then((r) => r.data),
}
