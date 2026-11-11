import { api } from '@/services/api/client'
import type { Page } from '@/types/api'
import type { ChatEvidence, ReportedMessage } from '@/types/chats'

export const chatService = {
  reported: (params: Record<string, string | number | undefined>) =>
    api.get<Page<ReportedMessage>>('/chats/reported-messages', { params: Object.fromEntries(Object.entries(params).filter(([, v]) => v !== undefined && v !== '')) }).then((r) => r.data),
  /** The only route to message text. The access reason travels in a header, is mandatory, and is written to the audit log. */
  evidence: (reportId: number, accessReason: string) =>
    api.get<ChatEvidence>(`/chats/reports/${reportId}/evidence`, { headers: { 'X-Access-Reason': accessReason } }).then((r) => r.data),
  moderate: (op: 'remove' | 'restore', messageId: number, b: { reportId: number; reason: string }, key: string) =>
    api.post<{ actionId: number; enforcement: 'APPLIED' | 'PENDING_RETRY' }>(`/chats/messages/${messageId}/${op}`, b, { headers: { 'Idempotency-Key': key } }).then((r) => r.data),
}
