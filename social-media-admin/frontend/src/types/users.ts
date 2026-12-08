export const USER_STATUSES = ['ACTIVE', 'RESTRICTED', 'SUSPENDED', 'BANNED', 'DEACTIVATED'] as const
export const RESTRICTION_TYPES = [
  { value: 'POSTING', label: 'Posting' }, { value: 'COMMENTING', label: 'Commenting' }, { value: 'MESSAGING', label: 'Messaging' },
  { value: 'GROUP_CREATION', label: 'Group creation' }, { value: 'ACCOUNT', label: 'Whole account (read-only)' },
] as const

export interface UserRow {
  id: number; username: string; fullName: string | null; email: string | null; phoneNumber: string | null
  status: string; emailVerified: boolean; phoneVerified: boolean; twoFactorEnabled: boolean
  lastLogin: string | null; createdAt: string; lastActive: string | null
  loginLocked?: boolean; loginLockedUntil?: string | null; loginLockedSeconds?: number; failedLoginAttempts?: number
  followers: number | null; following: number | null; posts: number | null; verified: boolean | null
  warnings: number; violations: number; reportsReceived: number
}
export interface ModAction {
  id: number; type: string; reason: string; status: string; relatedReportId: number | null; issuedBy: number
  startAt: string; expiresAt: string | null; internalNotes: string | null; evidenceReference: string | null
  notificationMessage: string | null; reversalReason: string | null; createdAt: string
}
export interface UserSession { id: number; status: string; ipAddress: string | null; createdAt: string; lastActiveAt: string | null; platform: string | null; os: string | null; appVersion: string | null }
export interface UserDetail extends UserRow {
  restrictions: { type: string; expiresAt: string | null; actionId: number | null }[]
  sessions: UserSession[]; activeSessions: number
  actions: ModAction[]
  reportsReceivedList: { id: number; reportNumber: string; targetType: string; reason: string; status: string; createdAt: string }[]
  reportsSubmitted: number
  notes: { id: number; adminName: string; note: string; createdAt: string }[]
  appeals: { id: number; status: string; reason: string; createdAt: string }[]
}
export interface ActionResult { actionIds: number[]; enforcement: 'APPLIED' | 'PENDING_RETRY' | 'NOT_REQUIRED' }
export interface UserFilters { q?: string; status?: string; sort?: string; dir?: 'asc' | 'desc'; page?: number; size?: number }
