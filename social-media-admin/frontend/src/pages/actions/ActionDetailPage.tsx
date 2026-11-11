import { ArrowLeft } from 'lucide-react'
import { Link, useParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { NoticeStatus } from '@/components/common/NoticeStatus'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { actionService } from '@/services/actions/actionService'
import { TargetLink } from './targetLink'

export default function ActionDetailPage() {
  const id = Number(useParams().id)
  const { state, refetch } = useApiQuery(() => actionService.get(id), [id])
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const a = state.data
  const dt = (t: string, v: React.ReactNode) => <div><dt className="text-muted">{t}</dt><dd>{v}</dd></div>
  return (
    <div className="space-y-4">
      <Link to="/moderation" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All actions</Link>
      <div className="flex flex-wrap items-center gap-3"><h1 className="text-xl font-semibold">{label(a.actionType)}</h1><StatusBadge value={a.status} /><span className="text-sm text-muted">Action #{a.id}</span></div>
      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4 text-sm">
            <h2 className="mb-2 font-medium text-muted">Decision</h2>
            <p className="whitespace-pre-wrap">{a.reason}</p>
            <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 sm:grid-cols-3">
              {dt('Target', <TargetLink type={a.targetType} id={a.targetId} />)}
              {dt('Affected user', a.userId ? <Link className="text-primary hover:underline" to={`/users/${a.userId}`}>#{a.userId}</Link> : '—')}
              {dt('Issued by', a.issuedByName)}
              {dt('Created', when(a.createdAt))}
              {dt('Starts', when(a.startAt))}
              {dt('Ends', a.expiresAt ? when(a.expiresAt) : 'No end date')}
              {dt('Report', a.relatedReportId ? <Link className="text-primary hover:underline" to={`/reports/${a.relatedReportId}`}>{a.reportNumber ?? `#${a.relatedReportId}`}</Link> : '—')}
              {dt('Evidence reference', a.evidenceReference ?? '—')}
            </dl>
            {a.notificationMessage && <p className="mt-3 rounded-md bg-surface-muted p-2"><b>Message for the user:</b> {a.notificationMessage}</p>}
            {a.internalNotes && <p className="mt-2 rounded-md bg-surface-muted p-2"><b>Internal notes:</b> {a.internalNotes}</p>}
          </Card>
          {a.status === 'REVERSED' && (
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reversal</h2>
              <p>Reversed by <b>{a.reversedByName ?? 'unknown'}</b> on {when(a.reversedAt)}.</p>{a.reversalReason && <p className="mt-1 text-muted">{a.reversalReason}</p>}</Card>)}
        </div>
        <div className="space-y-4">
          <NoticeStatus notices={a.notices} />
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Appeals</h2>
            {a.appeals.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{a.appeals.map((p) => (<li key={p.id} className="flex items-center justify-between gap-2"><Link className="text-primary hover:underline" to={`/appeals/${p.id}`}>#{p.id}</Link><span className="truncate text-muted">{p.reason}</span><StatusBadge value={p.status} /></li>))}</ul>}</Card>
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Other actions on this target</h2>
            {a.related.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{a.related.map((r) => (<li key={r.id} className="flex items-center justify-between gap-2"><Link className="text-primary hover:underline" to={`/moderation/${r.id}`}>#{r.id} {label(r.actionType)}</Link><StatusBadge value={r.status} /></li>))}</ul>}</Card>
        </div>
      </div>
    </div>
  )
}
