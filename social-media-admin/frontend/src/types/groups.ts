export const GROUP_STATUSES = ['ACTIVE', 'RESTRICTED', 'SUSPENDED'] as const
export interface GroupRow {
  id: number; name: string; description: string | null; photoUrl: string | null; ownerId: number; ownerUsername: string | null
  memberCount: number; messageCount: number; reportCount: number; moderationStatus: string; createdAt: string
}
export interface GroupDetail extends GroupRow {
  members: { userId: number; username: string | null; role: string; joinedAt: string }[]
  bannedMembers: { userId: number; username: string | null; reason: string | null; createdAt: string; expiresAt: string | null }[]
  joinRequestCount: number; activeInviteLinks: number
  permissions: { send: string; editInfo: string; addMembers: string; pin: string; approveNewMembers: boolean }
  history: { id: number; type: string; reason: string; status: string; issuedBy: number; createdAt: string }[]
  reports: { id: number; reportNumber: string; reason: string; status: string; createdAt: string }[]
  messageReports: { id: number; reportNumber: string; reason: string; status: string }[]
}
