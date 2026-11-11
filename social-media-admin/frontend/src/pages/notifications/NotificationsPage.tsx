import { Link, useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { notificationService } from '@/services/notifications/notificationService'

const changed = () => window.dispatchEvent(new Event('notifications-changed'))

export default function NotificationsPage() {
  const [sp, setSp] = useSearchParams()
  const unread = sp.get('unread') === 'true'
  const page = Number(sp.get('page') ?? 0)
  const { state, refetch } = useApiQuery(() => notificationService.list({ unread, page, size: 25 }), [unread, page])
  const { state: prefState, refetch: refetchPrefs } = useApiQuery(() => notificationService.prefs(), [])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const fail = (e: unknown) => toast.error(toApiError(e).message)
  const markAll = () => notificationService.readAll().then((r) => { toast.success(`${r.updated} marked as read`); refetch(); changed() }).catch(fail)
  const markOne = (id: number) => notificationService.read(id).then(() => { refetch(); changed() }).catch(fail)
  const toggle = (type: string, enabled: boolean) => notificationService.setPref(type, enabled).then(() => refetchPrefs()).catch(fail)

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2"><h1 className="text-xl font-semibold">Notifications</h1>
        <div className="flex items-center gap-3 text-sm">
          <label className="flex items-center gap-1.5"><input type="checkbox" checked={unread} onChange={(e) => set('unread', e.target.checked ? 'true' : '')} />Unread only</label>
          <button className="rounded-md border border-border px-3 py-1.5 hover:bg-surface-muted" onClick={markAll}>Mark all as read</button></div></div>
      <div className="grid gap-4 lg:grid-cols-3">
        <Card className="lg:col-span-2">
          {state.status === 'loading' && <LoadingState />}
          {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
          {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title={unread ? 'Nothing unread' : 'No notifications yet'} hint="Assignments, escalations, appeals and policy approvals show up here." /> : (<>
            <ul className="divide-y divide-border">{state.data.items.map((n) => (
              <li key={n.id} className={`flex items-start gap-3 p-3 text-sm ${n.readAt ? '' : 'bg-primary/5'}`}>
                <span className={`mt-1.5 size-2 shrink-0 rounded-full ${n.readAt ? 'bg-transparent' : 'bg-primary'}`} aria-label={n.readAt ? 'Read' : 'Unread'} />
                <div className="min-w-0 flex-1">
                  {n.link ? <Link to={n.link} onClick={() => !n.readAt && markOne(n.id)} className="font-medium text-primary hover:underline">{n.title}</Link> : <span className="font-medium">{n.title}</span>}
                  {n.body && <p className="text-muted">{n.body}</p>}
                  <p className="text-xs text-muted">{label(n.type)} · {when(n.createdAt)}</p></div>
                {!n.readAt && <button className="shrink-0 text-xs text-muted hover:text-foreground" onClick={() => markOne(n.id)}>Mark read</button>}
              </li>))}</ul>
            <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
          </>))}
        </Card>
        <Card className="h-fit p-4 text-sm">
          <h2 className="mb-2 font-medium text-muted">What to notify me about</h2>
          {prefState.status === 'success' ? <ul className="space-y-2">{prefState.data.map((p) => (
            <li key={p.type}><label className="flex items-center justify-between gap-2">{label(p.type)}<input type="checkbox" checked={p.enabled} onChange={(e) => toggle(p.type, e.target.checked)} aria-label={label(p.type)} /></label></li>))}</ul> : <LoadingState />}
          <p className="mt-3 text-xs text-muted">Only affects your own account. Read notifications are removed automatically after the retention period in Settings.</p>
        </Card>
      </div>
    </div>
  )
}
