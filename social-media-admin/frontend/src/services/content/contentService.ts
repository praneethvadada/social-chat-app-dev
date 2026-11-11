import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { ContentActionResult, ContentDetail, ContentFilters, ContentKind, ContentRow } from '@/types/content'

const clean = (f: ContentFilters) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== '' && v !== false))

export const contentService = {
  list: (kind: ContentKind, f: ContentFilters) => api.get<Page<ContentRow>>(`/${kind}`, { params: clean(f) }).then((r) => r.data),
  get: (kind: ContentKind, id: number) => api.get<ContentDetail>(`/${kind}/${id}`).then((r) => r.data),
  act: (kind: ContentKind, id: number, op: 'hide' | 'remove' | 'restrict' | 'restore', b: { reason: string; internalNotes?: string }, key: string) =>
    api.post<ContentActionResult>(`/${kind}/${id}/${op}`, b, { headers: { 'Idempotency-Key': key } }).then((r) => r.data),
  review: (kind: ContentKind, id: number, note?: string) => api.post(`/${kind}/${id}/review`, { note }).then((r) => r.data),
}
