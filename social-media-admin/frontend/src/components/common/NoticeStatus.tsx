import { Card } from '@/components/common/StateViews'
import { label, when } from '@/lib/format'

export interface NoticeRow { channel: string; event: string; status: string; attempts: number; lastError: string | null; createdAt: string; sentAt: string | null }

const TEXT: Record<string, { t: string; cls: string }> = {
  SENT: { t: 'Delivered', cls: 'text-success' }, PENDING: { t: 'Waiting to be sent (will retry)', cls: 'text-warning' }, SENDING: { t: 'Sending', cls: 'text-info' },
  SKIPPED: { t: 'Could not be sent', cls: 'text-muted' }, FAILED: { t: 'Gave up after several tries', cls: 'text-danger' },
}

/** Whether the person was actually told. Mail is "delivered" once handed to the mail server. */
export function NoticeStatus({ notices }: { notices: NoticeRow[] | undefined }) {
  if (!notices) return null
  return (
    <Card className="p-4 text-sm">
      <h2 className="mb-2 font-medium text-muted">Notice to the user</h2>
      {notices.length === 0 ? <p className="text-muted">No notice was sent for this.</p> : (
        <ul className="space-y-2">{notices.map((n, i) => { const s = TEXT[n.status] ?? TEXT.PENDING; return (
          <li key={i}><div className="flex justify-between gap-2"><span>{n.channel === 'EMAIL' ? 'Email' : 'In-app and push'} · {label(n.event)}</span><span className={s.cls}>{s.t}</span></div>
            <div className="text-xs text-muted">{n.sentAt ? `Sent ${when(n.sentAt)}` : `Queued ${when(n.createdAt)}`}{n.attempts > 1 ? ` · ${n.attempts} attempts` : ''}{n.status !== 'SENT' && n.lastError ? ` · ${n.lastError}` : ''}</div></li>) })}</ul>)}
    </Card>
  )
}
