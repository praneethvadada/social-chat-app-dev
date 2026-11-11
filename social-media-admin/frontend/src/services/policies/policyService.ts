import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { PolicyContent, PolicyDetail, PolicyRow } from '@/types/policies'

const clean = (f: Record<string, string | number | undefined>) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))
const post = <T = PolicyDetail>(id: number, op: string, body: object) => api.post<T>(`/policies/${id}/${op}`, body).then((r) => r.data)

export const policyService = {
  list: (f: Record<string, string | number | undefined>) => api.get<Page<PolicyRow>>('/policies', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<PolicyDetail>(`/policies/${id}`).then((r) => r.data),
  create: (key: string, content: PolicyContent) => api.post<PolicyDetail>('/policies', { key, content }).then((r) => r.data),
  newRevision: (id: number, content: PolicyContent) => post(id, 'revisions', content),
  editDraft: (id: number, version: number, content: PolicyContent) => api.put<PolicyDetail>(`/policies/${id}/draft`, { version, content }).then((r) => r.data),
  submit: (id: number, version: number) => post(id, 'submit', { version }),
  withdraw: (id: number, version: number) => post(id, 'withdraw', { version }),
  discard: (id: number, version: number) => post(id, 'discard', { version }),
  approve: (id: number, version: number, reason: string) => post(id, 'approve', { version, reason }),
  reject: (id: number, version: number, reason: string) => post(id, 'reject', { version, reason }),
  archive: (id: number, reason: string) => post(id, 'archive', { reason }),
}
