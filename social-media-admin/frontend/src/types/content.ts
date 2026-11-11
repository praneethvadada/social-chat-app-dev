export type ContentKind = 'posts' | 'comments' | 'stories'
export const MODERATION_STATUSES = ['VISIBLE', 'HIDDEN', 'REMOVED', 'RESTRICTED'] as const
export const STORY_STATUSES = ['VISIBLE', 'REMOVED'] as const

export interface ContentRow {
  id: number; userId: number; username: string | null; content: string | null; moderationStatus: string
  reportCount: number; createdAt: string; reviewed: boolean
  // posts
  postType?: string; visibility?: string; likes?: number; comments?: number; shares?: number; mediaType?: string; imageCount?: number
  // comments
  // stories
  storyType?: string; mediaUrl?: string | null; thumbnailUrl?: string | null; expiresAt?: string; expired?: boolean; viewCount?: number; deletedByOwner?: boolean
  postId?: number; postOwnerId?: number | null; postOwner?: string | null; parentCommentId?: number | null; replyCount?: number
}
export interface ContentDetail extends ContentRow {
  images?: string[]; postContent?: string | null
  thread?: ContentRow[]
  history: { id: number; type: string; reason: string; status: string; issuedBy: number; relatedReportId: number | null; createdAt: string }[]
  reports: { id: number; reportNumber: string; reason: string; status: string; createdAt: string }[]
  review: { reviewedBy: string; note: string | null; reviewedAt: string } | null
}
export interface ContentFilters {
  q?: string; moderationStatus?: string; reported?: boolean; visibility?: string; mediaType?: string
  sort?: string; dir?: 'asc' | 'desc'; page?: number; size?: number
}
export interface ContentActionResult { actionId: number; enforcement: 'APPLIED' | 'PENDING_RETRY' }
