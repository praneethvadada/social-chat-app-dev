export interface AdminRow { id: number; username: string; name: string; email: string; role: string; status: string; lastLoginAt: string | null; createdAt: string }
/** Mirrors the seeded roles. The backend enforces the same rule: you can only manage and assign roles ranked below your own. */
export const ROLE_RANK: Record<string, number> = { SUPER_ADMIN: 100, ADMIN: 80, SENIOR_MODERATOR: 60, MODERATOR: 40, SUPPORT_AGENT: 20, READ_ONLY_AUDITOR: 10 }
export interface AuditRow {
  id: number; adminId: number | null; adminName: string | null; adminRole: string | null; action: string; targetType: string | null; targetId: string | null
  relatedReportId: number | null; previousState: string | null; newState: string | null; reason: string | null; ipAddress: string | null; requestId: string | null; createdAt: string
}
