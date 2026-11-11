import type { ChatMeta, ReportRow } from './reports'

export interface ReportedMessage { report: ReportRow; chat: (ChatMeta & Record<string, unknown>) | null }
export interface ChatEvidence {
  reportId: number
  removedByModeration: boolean
  message: { id: number; senderId: number; content: string; mediaUrl: string; mediaType: string; mediaName: string; createdAt: string }
  context: { id: number; senderId: number; content: string; mediaType: string | null; createdAt: string }[]
  conversation: { id?: number; type: string; name?: string | null; description?: string | null; createdBy?: number | null }
  members: { userId: number; role: string }[]
}
