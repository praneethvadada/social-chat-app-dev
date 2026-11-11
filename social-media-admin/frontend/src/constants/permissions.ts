/** Roles and permission keys. The backend is the source of truth; these only drive UI visibility. */
export const ROLES = ['SUPER_ADMIN', 'ADMIN', 'SENIOR_MODERATOR', 'MODERATOR', 'SUPPORT_AGENT', 'READ_ONLY_AUDITOR'] as const
export type Role = (typeof ROLES)[number]

export const PERMISSIONS = {
  DASHBOARD_VIEW: 'dashboard.view',
  REPORTS_VIEW: 'reports.view',
  REPORTS_MANAGE: 'reports.manage',
  USERS_VIEW: 'users.view',
  USERS_PII_VIEW: 'users.pii.view',
  USERS_ENFORCE: 'users.enforce',
  POSTS_MODERATE: 'posts.moderate',
  COMMENTS_MODERATE: 'comments.moderate',
  CHAT_EVIDENCE_VIEW: 'chats.evidence.view',
  GROUPS_MODERATE: 'groups.moderate',
  STORIES_MODERATE: 'stories.moderate',
  APPEALS_REVIEW: 'appeals.review',
  POLICIES_MANAGE: 'policies.manage',
  POLICIES_APPROVE: 'policies.approve',
  ADMINS_MANAGE: 'admins.manage',
  AUDIT_VIEW: 'audit.view',
  SETTINGS_MANAGE: 'settings.manage',
} as const
export type Permission = (typeof PERMISSIONS)[keyof typeof PERMISSIONS]
