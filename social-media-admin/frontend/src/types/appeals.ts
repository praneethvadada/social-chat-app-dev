export const APPEAL_STATUSES = ['PENDING', 'UNDER_REVIEW', 'INFO_REQUESTED', 'ESCALATED', 'APPROVED', 'PARTIALLY_APPROVED', 'REJECTED'] as const

export interface AppealRow {
  id: number; userId: number; actionId: number; actionType: string; targetType: string; reason: string; status: string
  outcome: string | null; escalated: boolean | number; assignedTo: number | null; assignedName: string | null; createdAt: string; reviewedAt: string | null
}
export interface AppealAction {
  id: number; type: string; targetType: string; targetId: string; reason: string; status: string; issuedBy: number
  startAt: string; expiresAt: string | null; evidenceReference: string | null; relatedReportId: number | null; createdAt: string
}
export interface AppealEvent { id: number; type: string; adminName: string | null; fromStatus: string | null; toStatus: string | null; note: string | null; createdAt: string }
export interface AppealDetail {
  id: number; userId: number; reportId: number | null; actionId: number; reason: string; description: string | null; status: string; outcome: string | null
  escalated: boolean | number; assignedTo: number | null; assignedName: string | null; reviewedBy: number | null; decisionReason: string | null
  infoRequest: string | null; userResponse: string | null; newExpiresAt: string | null; version: number; createdAt: string; reviewedAt: string | null
  enforcement?: 'APPLIED' | 'PENDING_RETRY' | 'NOT_REQUIRED'
  notices?: import('@/components/common/NoticeStatus').NoticeRow[]
  action?: AppealAction; events: AppealEvent[]; otherAppeals: { id: number; status: string; outcome: string | null; createdAt: string }[]
}
