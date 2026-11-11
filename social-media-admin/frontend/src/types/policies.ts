export const POLICY_ACTIONS = ['NONE', 'WARN', 'RESTRICT', 'SUSPEND', 'REMOVE_CONTENT', 'BAN'] as const
export const POLICY_SEVERITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const

export interface PolicyRow {
  id: number; policyKey: string; status: string; title: string; category: string; activeRevision: number | null
  severity: string | null; defaultAction: string | null; updatedAt: string; openRevisionStatus: string | null
}
export interface PolicyRevision {
  id: number; revisionNo: number; title: string; category: string; summary: string; body: string; defaultAction: string; severity: string
  status: string; changeNote: string | null; createdBy: number; createdByName: string; submittedAt: string | null; decidedByName: string | null
  decisionReason: string | null; decidedAt: string | null; createdAt: string; version: number
}
export interface PolicyDetail { id: number; policyKey: string; status: string; activeRevisionId: number | null; createdAt: string; updatedAt: string; revisions: PolicyRevision[] }
export interface PolicyContent { title: string; category: string; summary: string; body: string; defaultAction: string; severity: string; changeNote?: string }
