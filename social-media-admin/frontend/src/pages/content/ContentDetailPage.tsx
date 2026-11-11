import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { StatusBadge } from '@/components/common/Badges'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { contentService } from '@/services/content/contentService'
import type { ContentKind } from '@/types/content'
import { FormModal, type Field } from '@/pages/users/FormModal'

type Op = 'hide' | 'remove' | 'restrict' | 'restore' | 'review' | null
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }
const NOTES: Field = { name: 'internalNotes', label: 'Internal notes', kind: 'textarea' }
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

export default function ContentDetailPage({ kind }: { kind: ContentKind }) {
  const isPost = kind === 'posts'
  const isStory = kind === 'stories'
  const id = Number(useParams().id)
  const { has } = usePermission()
  const [op, setOp] = useState<Op>(null)
  const { state, refetch } = useApiQuery(() => contentService.get(kind, id), [kind, id])
  const canAct = has(isPost ? 'posts.moderate' : isStory ? 'stories.moderate' : 'comments.moderate')

  const run = async (fn: () => Promise<{ enforcement?: string } | unknown>, ok: string) => {
    try {
      const r = (await fn()) as { enforcement?: string } | undefined
      if (r?.enforcement === 'PENDING_RETRY') toast.warning(`${ok}. It is queued and will be applied automatically.`); else toast.success(ok)
      refetch()
    } catch (e) { throw new Error(toApiError(e).message) }
  }

  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const c = state.data
  const st = c.moderationStatus
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'
  const noun = isPost ? 'post' : isStory ? 'story' : 'comment'

  return (
    <div className="space-y-4">
      <Link to={`/${kind}`} className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All {kind}</Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{label(noun)} #{c.id}</h1><StatusBadge value={st} />
        {c.review && <span className="text-xs text-success">Reviewed by {c.review.reviewedBy}</span>}
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4">
            <div className="mb-2 flex items-baseline justify-between text-sm"><h2 className="font-medium text-muted">Content</h2><span className="text-xs text-muted">{when(c.createdAt)}</span></div>
            <p className="whitespace-pre-wrap rounded-md bg-surface-muted p-3 text-sm">{c.content}</p>
            {isPost && c.images && c.images.length > 0 && (
              <div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-3">{c.images.map((u) => /^https?:/.test(u)
                ? <a key={u} href={u} target="_blank" rel="noreferrer noopener"><img src={u} alt="Post media" className="h-32 w-full rounded-md object-cover" /></a>
                : <div key={u} className="grid h-32 place-items-center rounded-md border border-dashed border-border p-2 text-center text-xs text-muted break-all">{u}</div>)}</div>)}
            {isStory && (c.mediaUrl || c.thumbnailUrl) && (/^https?:/.test(c.mediaUrl ?? c.thumbnailUrl ?? '')
              ? <a href={c.mediaUrl ?? c.thumbnailUrl ?? ''} target="_blank" rel="noreferrer noopener"><img src={c.thumbnailUrl ?? c.mediaUrl ?? ''} alt="Story media" className="mt-3 max-h-64 rounded-md object-contain" /></a>
              : <div className="mt-3 break-all rounded-md border border-dashed border-border p-2 text-xs text-muted">Media: {c.mediaUrl}</div>)}
            <p className="mt-2 text-xs text-muted">
              {isPost ? `${label(c.visibility)} · ${c.likes} likes · ${c.comments} comments · ${c.shares} shares`
                : isStory ? `${label(c.storyType)} story · ${c.viewCount} views · ${c.expired ? 'expired' : 'expires'} ${when(c.expiresAt)}${c.deletedByOwner ? ' · deleted by owner' : ''}`
                : <>On post <Link className="text-primary hover:underline" to={`/posts/${c.postId}`}>#{c.postId}</Link>{c.postOwner && ` by @${c.postOwner}`}{c.parentCommentId && ` · reply to #${c.parentCommentId}`}</>}
            </p>
            {kind === 'comments' && c.postContent && <p className="mt-2 border-l-2 border-border pl-3 text-xs text-muted">Parent post: {c.postContent}</p>}
          </Card>

          {kind === 'comments' && c.thread && c.thread.length > 1 && (
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Thread</h2>
              <ul className="space-y-2">{c.thread.map((t) => (
                <li key={t.id} className={`rounded-md border border-border p-2 ${t.id === c.id ? 'bg-primary/5' : ''} ${t.parentCommentId ? 'ml-6' : ''}`}>
                  <div className="flex justify-between text-xs text-muted"><span>@{t.username} · #{t.id}</span><StatusBadge value={t.moderationStatus} /></div><div className="whitespace-pre-wrap">{t.content}</div></li>))}</ul></Card>)}

          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reports on this {noun}</h2>
            {c.reports.length === 0 ? <p className="text-muted">None.</p> : <ul className="divide-y divide-border">{c.reports.map((r) => (
              <li key={r.id} className="flex items-center justify-between py-1.5"><Link className="text-primary hover:underline" to={`/reports/${r.id}`}>{r.reportNumber}</Link><span className="text-muted">{label(r.reason)}</span><StatusBadge value={r.status} /></li>))}</ul>}</Card>

          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Moderation history</h2>
            {c.history.length === 0 ? <p className="text-muted">No moderation actions.</p> : <ul className="space-y-2">{c.history.map((h) => (
              <li key={h.id} className="border-l-2 border-border pl-3"><div className="text-xs text-muted">{when(h.createdAt)}</div><div><b>{label(h.type.replace('CONTENT_', ''))}</b> <StatusBadge value={h.status} /></div><div className="text-muted">{h.reason}</div></li>))}</ul>}</Card>
        </div>

        <div className="space-y-4">
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Author</h2>
            <p className="font-medium">{c.username ? `@${c.username}` : `User #${c.userId}`}</p>
            <Link className="text-primary hover:underline" to={`/users/${c.userId}`}>Open user · restrict or suspend</Link></Card>
          {canAct && (
            <Card className="p-4">
              <h2 className="mb-2 text-sm font-medium text-muted">Actions</h2>
              <div className="grid grid-cols-2 gap-2">
                {!isStory && <button className={btn} disabled={!['VISIBLE', 'RESTRICTED'].includes(st)} onClick={() => setOp('hide')}>Hide</button>}
                {isPost && <button className={btn} disabled={st !== 'VISIBLE'} onClick={() => setOp('restrict')}>Restrict visibility</button>}
                <button className={`${btn} border-danger/50 text-danger`} disabled={st === 'REMOVED'} onClick={() => setOp('remove')}>Remove</button>
                <button className={btn} disabled={st === 'VISIBLE'} onClick={() => setOp('restore')}>Restore</button>
                <button className={btn} onClick={() => setOp('review')}>{c.review ? 'Re-mark reviewed' : 'Mark reviewed'}</button>
              </div>
              <p className="mt-3 rounded-md bg-surface-muted p-2 text-xs text-muted">Hidden and removed content disappears from every feed, profile and comment list in the app. A copy is preserved first, and nothing here deletes the original.</p>
            </Card>)}
        </div>
      </div>

      {op === 'hide' && <FormModal title={`Hide ${noun}`} confirmLabel="Hide" onClose={() => setOp(null)} description="Reversible. Hidden from everyone in the app." fields={[REASON, NOTES]}
        onSubmit={(v, k) => run(() => contentService.act(kind, id, 'hide', { reason: str(v.reason), internalNotes: str(v.internalNotes) || undefined }, k), `${label(noun)} hidden`)} />}
      {op === 'restrict' && <FormModal title="Restrict visibility" confirmLabel="Restrict" onClose={() => setOp(null)} description="Limits the post to the author's close friends. Restore puts the original visibility back." fields={[REASON, NOTES]}
        onSubmit={(v, k) => run(() => contentService.act(kind, id, 'restrict', { reason: str(v.reason), internalNotes: str(v.internalNotes) || undefined }, k), 'Visibility restricted')} />}
      {op === 'remove' && <FormModal title={`Remove ${noun}`} confirmLabel={`Remove ${noun}`} destructive onClose={() => setOp(null)} description="Removes it from the app. The content is preserved for investigation and can still be restored by a moderator." fields={[REASON, NOTES]}
        onSubmit={(v, k) => run(() => contentService.act(kind, id, 'remove', { reason: str(v.reason), internalNotes: str(v.internalNotes) || undefined }, k), `${label(noun)} removed`)} />}
      {op === 'restore' && <FormModal title={`Restore ${noun}`} confirmLabel="Restore" onClose={() => setOp(null)} fields={[REASON]}
        onSubmit={(v, k) => run(() => contentService.act(kind, id, 'restore', { reason: str(v.reason) }, k), `${label(noun)} restored`)} />}
      {op === 'review' && <FormModal title="Mark as reviewed" confirmLabel="Mark reviewed" onClose={() => setOp(null)} fields={[{ name: 'note', label: 'Note', kind: 'textarea' }]}
        onSubmit={(v) => run(() => contentService.review(kind, id, str(v.note) || undefined), 'Marked as reviewed')} />}
    </div>
  )
}
