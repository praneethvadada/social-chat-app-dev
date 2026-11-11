import { CheckCheck } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { contentService } from '@/services/content/contentService'
import { MODERATION_STATUSES, STORY_STATUSES, type ContentKind } from '@/types/content'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const cut = (s: string | null | undefined, n = 70) => (!s ? '' : s.length > n ? `${s.slice(0, n)}…` : s)

export default function ContentListPage({ kind }: { kind: ContentKind }) {
  const isPost = kind === 'posts'
  const isStory = kind === 'stories'
  const statuses = isStory ? STORY_STATUSES : MODERATION_STATUSES
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => contentService.list(kind, {
    q: sp.get('q') ?? '', moderationStatus: sp.get('moderationStatus') ?? '', reported: sp.get('reported') === 'true',
    visibility: sp.get('visibility') ?? '', mediaType: sp.get('mediaType') ?? '', sort: sp.get('sort') ?? 'createdAt', dir: 'desc', page: Number(sp.get('page') ?? 0), size: 25,
  }), [kind, key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = ['q', 'moderationStatus', 'reported', 'visibility', 'mediaType', 'storyType'].some((k) => sp.has(k))
  const heads = isPost
    ? ['Post', 'Author', 'Content', 'Media', 'Likes', 'Comments', 'Visibility', 'Reports', 'Status', 'Created']
    : isStory
      ? ['Story', 'Author', 'Caption', 'Type', 'Views', 'Reports', 'Status', 'Created', 'Expires']
      : ['Comment', 'Author', 'Text', 'On post', 'Parent', 'Replies', 'Reports', 'Status', 'Created']

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">{isPost ? 'Posts' : isStory ? 'Stories' : 'Comments'}</h1>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search" placeholder={isPost ? 'Search text, author, post or user ID…' : 'Search text, author, comment, post or user ID…'} defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-72`} />
        <select aria-label="Moderation status" className={sel} value={sp.get('moderationStatus') ?? ''} onChange={(e) => set('moderationStatus', e.target.value)}>
          <option value="">Any status</option>{statuses.map((s) => <option key={s} value={s}>{label(s)}</option>)}
        </select>
        {isPost && (<>
          <select aria-label="Media" className={sel} value={sp.get('mediaType') ?? ''} onChange={(e) => set('mediaType', e.target.value)}>
            <option value="">Any media</option><option value="IMAGE">With images</option><option value="NONE">Text only</option></select>
          <select aria-label="Visibility" className={sel} value={sp.get('visibility') ?? ''} onChange={(e) => set('visibility', e.target.value)}>
            <option value="">Any visibility</option><option value="PUBLIC">Public</option><option value="CLOSE_FRIENDS">Close friends</option></select>
        </>)}
        {isStory && (<select aria-label="Story type" className={sel} value={sp.get('storyType') ?? ''} onChange={(e) => set('storyType', e.target.value)}>
          <option value="">Any type</option><option value="TEXT">Text</option><option value="IMAGE">Image</option><option value="VIDEO">Video</option></select>)}
        <label className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={sp.get('reported') === 'true'} onChange={(e) => set('reported', e.target.checked ? 'true' : '')} />Reported only</label>
        <select aria-label="Sort" className={sel} value={sp.get('sort') ?? 'createdAt'} onChange={(e) => set('sort', e.target.value)}>
          <option value="createdAt">Sort: Newest</option><option value="reports">Sort: Most reported</option>{isPost && <option value="likes">Sort: Most liked</option>}
        </select>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>

      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title={`No ${kind} match`} hint={filtered ? 'Try clearing filters.' : undefined} /> : (<>
          <table className="w-full min-w-[900px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{heads.map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2 whitespace-nowrap"><Link to={`/${kind}/${r.id}`} className="font-medium text-primary hover:underline">#{r.id}</Link>
                  {r.reviewed && <CheckCheck aria-label="Reviewed" className="ml-1 inline size-3.5 text-success" />}</td>
                <td className="px-3 py-2"><Link to={`/users/${r.userId}`} className="hover:underline">{r.username ? `@${r.username}` : `#${r.userId}`}</Link></td>
                <td className="max-w-xs px-3 py-2">{cut(r.content) || <span className="text-muted">{isStory ? 'No caption' : 'No text'}</span>}</td>
                {isPost ? (<>
                  <td className="px-3 py-2">{r.mediaType === 'IMAGE' ? `${r.imageCount} image(s)` : '—'}</td><td className="px-3 py-2 tabular-nums">{r.likes}</td>
                  <td className="px-3 py-2 tabular-nums">{r.comments}</td><td className="px-3 py-2">{label(r.visibility)}</td>
                </>) : isStory ? (<>
                  <td className="px-3 py-2">{label(r.storyType)}{r.deletedByOwner && <span className="text-xs text-muted"> · deleted by owner</span>}</td><td className="px-3 py-2 tabular-nums">{r.viewCount}</td>
                </>) : (<>
                  <td className="px-3 py-2"><Link to={`/posts/${r.postId}`} className="text-primary hover:underline">#{r.postId}</Link>{r.postOwner && <span className="text-muted"> @{r.postOwner}</span>}</td>
                  <td className="px-3 py-2">{r.parentCommentId ? `#${r.parentCommentId}` : '—'}</td><td className="px-3 py-2 tabular-nums">{r.replyCount}</td>
                </>)}
                <td className="px-3 py-2 tabular-nums">{r.reportCount > 0 ? <span className="font-medium text-warning">{r.reportCount}</span> : 0}</td>
                <td className="px-3 py-2"><StatusBadge value={r.moderationStatus} /></td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
                {isStory && <td className="px-3 py-2 whitespace-nowrap text-muted">{r.expired ? <span className="text-warning">expired</span> : when(r.expiresAt)}</td>}
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
