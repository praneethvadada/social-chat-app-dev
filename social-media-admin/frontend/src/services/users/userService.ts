import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { ActionResult, UserDetail, UserFilters, UserRow } from '@/types/users'

const clean = (f: UserFilters) => Object.fromEntries(Object.entries(f).filter(([, v]) => v !== undefined && v !== ''))
/** Idempotency-Key makes a double-click or retry create one action, not two. */
const withKey = (key: string) => ({ headers: { 'Idempotency-Key': key } })

export const userService = {
  list: (f: UserFilters) => api.get<Page<UserRow>>('/users', { params: clean(f) }).then((r) => r.data),
  get: (id: number) => api.get<UserDetail>(`/users/${id}`).then((r) => r.data),
  warn: (id: number, b: { reason: string; notificationMessage?: string }, key: string) => api.post<ActionResult>(`/users/${id}/warn`, b, withKey(key)).then((r) => r.data),
  suspend: (id: number, b: { reason: string; endAt: string; notificationMessage?: string; internalNotes?: string }, key: string) => api.post<ActionResult>(`/users/${id}/suspend`, b, withKey(key)).then((r) => r.data),
  ban: (id: number, b: { reason: string; evidenceReference: string; confirmUsername: string; internalNotes?: string }, key: string) => api.post<ActionResult>(`/users/${id}/ban`, b, withKey(key)).then((r) => r.data),
  restrict: (id: number, b: { reason: string; types: string[]; expiresAt?: string; notificationMessage?: string }, key: string) => api.post<ActionResult>(`/users/${id}/restrict`, b, withKey(key)).then((r) => r.data),
  restore: (id: number, b: { reason: string; actionIds?: number[] }) => api.post<ActionResult>(`/users/${id}/restore`, b).then((r) => r.data),
  revokeSessions: (id: number, reason: string) => api.post<{ sessionsRevoked: number }>(`/users/${id}/revoke-sessions`, { reason }).then((r) => r.data),
  unlockLogin: (id: number, reason?: string) => api.post<{ unlocked: boolean; wasLocked: boolean }>(`/users/${id}/unlock-login`, { reason }).then((r) => r.data),
  addNote: (id: number, note: string) => api.post(`/users/${id}/notes`, { note }).then((r) => r.data),
}
