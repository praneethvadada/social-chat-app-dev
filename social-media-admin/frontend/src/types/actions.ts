export const ACTION_STATUSES = ['ACTIVE', 'EXPIRED', 'REVERSED'] as const
export const ACTION_TYPES = ['WARNING', 'SUSPENSION', 'BAN', 'POSTING_RESTRICTION', 'COMMENT_RESTRICTION', 'MESSAGING_RESTRICTION', 'GROUP_CREATION_RESTRICTION', 'ACCOUNT_RESTRICTION',
  'CONTENT_HIDE', 'CONTENT_REMOVE', 'CONTENT_RESTRICT', 'CONTENT_RESTORE', 'GROUP_RESTRICT', 'GROUP_SUSPEND', 'GROUP_RESTORE'] as const
export const ACTION_TARGETS = ['USER', 'POST', 'COMMENT', 'STORY', 'MESSAGE', 'GROUP'] as const

export interface ActionRow {
  id: number; targetType: string; targetId: string; userId: number | null; actionType: string; reason: string; status: string
  relatedReportId: number | null; reportNumber: string | null; issuedBy: number; issuedByName: string; startAt: string; expiresAt: string | null
  evidenceReference: string | null; notificationMessage: string | null; internalNotes: string | null; reversedBy: number | null; reversedByName: string | null
  reversedAt: string | null; reversalReason: string | null; createdAt: string
}
export interface ActionDetail extends ActionRow {
  appeals: { id: number; status: string; outcome: string | null; reason: string; createdAt: string; reviewedAt: string | null }[]
  related: { id: number; actionType: string; status: string; createdAt: string }[]
  notices?: import('@/components/common/NoticeStatus').NoticeRow[]
}
