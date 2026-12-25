export const REPORT_STATUSES = ['PENDING', 'ASSIGNED', 'UNDER_REVIEW', 'INVESTIGATING', 'ESCALATED', 'ACTION_REQUIRED', 'RESOLVED', 'REJECTED', 'CLOSED'] as const
export const PRIORITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'] as const
export const TARGET_TYPES = ['USER', 'POST', 'COMMENT', 'STORY', 'MESSAGE', 'GROUP'] as const
export const CATEGORIES = ['SPAM', 'HARASSMENT', 'HATE_SPEECH', 'SEXUAL_CONTENT', 'THREATS_VIOLENCE', 'FRAUD_SCAM', 'IMPERSONATION', 'CHILD_SAFETY', 'OTHER'] as const
export const DECISIONS = [
  'NO_VIOLATION_FOUND', 'WARNING_ISSUED', 'CONTENT_REMOVED', 'CONTENT_RESTRICTED', 'COMMENT_REMOVED', 'STORY_REMOVED',
  'USER_SUSPENDED', 'USER_BANNED', 'MESSAGING_RESTRICTED', 'MESSAGE_REMOVED', 'GROUP_RESTRICTED', 'GROUP_SUSPENDED', 'GROUP_DELETED',
] as const

export interface ReportRow {
  id: number; reportNumber: string; targetType: string; targetId: number
  reporterId: number; reporterUsername: string | null; reportedUserId: number; reportedUsername: string | null
  category: string; reason: string; description: string | null
  priority: string; severity: string; status: string
  assignedModeratorId: number | null; reportsOnTarget: number
  resolutionDecision: string | null; resolutionReason: string | null
  version: number; createdAt: string; updatedAt: string
}
export interface ReportEvent { id: number; adminName: string | null; type: string; from: string | null; to: string | null; body: string | null; createdAt: string }
export interface RelatedReport { id: number; reportNumber: string; reporterUsername: string | null; reason: string; status: string; createdAt: string }
export interface ReportDetail {
  report: ReportRow
  evidence: Record<string, unknown>
  evidenceCapturedAt: string | null
  events: ReportEvent[]
  related: RelatedReport[]
  reporterSubmitted: number; reportedReceived: number; previousModerationActions: number
  chat: ChatMeta | null
}
export interface ChatMeta { conversationId: number | null; conversationType: string; conversationName: string | null; messageId: number; senderId: number; recipientId: number | null }
export interface Assignee { id: number; name: string; role: string }

export interface ReportFilters {
  q?: string; targetType?: string; category?: string; priority?: string; status?: string
  assignedTo?: string; multipleOnly?: boolean; from?: string; to?: string
  sort?: string; dir?: 'asc' | 'desc'; page?: number; size?: number
}
