export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  totalPages: number
}

export interface ApiErrorBody {
  error?: string
  message?: string
  requestId?: string
  fieldErrors?: Record<string, string>
}

export interface AdminProfile {
  id: number
  username: string
  name: string
  email: string
  role: import('@/constants/permissions').Role
  permissions: string[]
  profilePicture?: string | null
  mfaEnabled?: boolean
  /** The role requires two-factor and it is not set up yet: the backend only allows the security page until it is. */
  mfaSetupRequired?: boolean
}

export interface LoginResult {
  accessToken: string
  expiresInSeconds: number
  admin: AdminProfile
  /** Present when the account has MFA enabled and a second step is required. */
  mfaRequired?: boolean
  mfaChallengeToken?: string
}

export interface DashboardOverview {
  users: { total: number; active: number; suspended: number; banned: number }
  content: { posts: number; comments: number; stories: number; directConversations: number; groupConversations: number }
  reports: { total: number; pending: number; investigating: number; resolved: number; rejected: number; highPriority: number }
  appealsPending: number
}

export interface DailyPoint { date: string; reportsCreated: number; reportsResolved: number; actions: number; appeals: number }
export interface CountRow { key: string; count: number }
export interface DashboardAnalytics {
  from: string; to: string; days: number
  daily: DailyPoint[]
  reportsByReason: CountRow[]; reportsByTarget: CountRow[]; reportsByStatus: CountRow[]; actionsByType: CountRow[]
  kpi: {
    reportsReceived: number; reportsResolved: number; actionsTaken: number; appealsSubmitted: number; avgReportResolutionHours: number | null
    avgAppealResolutionHours: number | null; appealsDecided: number; appealUpholdRatePct: number | null
  }
  backlog: { openReports: number; highPriorityOpen: number; unassignedOpen: number; oldestOpenReportAt: string | null; openAppeals: number }
  workload?: { adminId: number; name: string; reportsResolved: number; actionsIssued: number; appealsDecided: number }[]
}
