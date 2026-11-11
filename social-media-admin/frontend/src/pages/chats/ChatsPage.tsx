import { ShieldAlert } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { PriorityBadge, StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { chatService } from '@/services/chats/chatService'
import { REPORT_STATUSES } from '@/types/reports'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'

export default function ChatsPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => chatService.reported({ q: sp.get('q') ?? '', status: sp.get('status') ?? '', priority: sp.get('priority') ?? '', page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = ['q', 'status', 'priority'].some((k) => sp.has(k))

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Chat moderation</h1>
      <div className="flex gap-3 rounded-lg border border-info/40 bg-info/10 p-3 text-sm">
        <ShieldAlert className="mt-0.5 size-4 shrink-0 text-info" />
        <p>This list shows <b>reported</b> messages only, and never their text. There is no way to browse or search conversations. A reviewer opens a report&apos;s private evidence (a snapshot taken when the participant reported it) from the report page, with a stated reason; every access is audited.</p>
      </div>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search" placeholder="Search report #, usernames or IDs…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-64`} />
        <select aria-label="Status" className={sel} value={sp.get('status') ?? ''} onChange={(e) => set('status', e.target.value)}>
          <option value="">All statuses</option>{REPORT_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <select aria-label="Priority" className={sel} value={sp.get('priority') ?? ''} onChange={(e) => set('priority', e.target.value)}>
          <option value="">All priorities</option>{['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'].map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No reported messages" hint={filtered ? 'Try clearing filters.' : 'Reported chat messages will appear here.'} /> : (<>
          <table className="w-full min-w-[900px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>
              {['Report', 'Type', 'Conversation', 'Message', 'Sender', 'Reported by', 'Reason', 'Priority', 'Status', 'Reported'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map(({ report: r, chat: c }) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/reports/${r.id}`} className="font-medium text-primary hover:underline">{r.reportNumber}</Link></td>
                <td className="px-3 py-2">{label(c?.conversationType ?? 'DIRECT')}</td>
                <td className="px-3 py-2">{c?.conversationType === 'GROUP' ? `${c.conversationName ?? 'Group'} (#${c.conversationId})` : c?.recipientId ? `With user #${c.recipientId}` : '—'}</td>
                <td className="px-3 py-2">#{r.targetId}</td>
                <td className="px-3 py-2"><Link to={`/users/${r.reportedUserId}`} className="hover:underline">{r.reportedUsername ? `@${r.reportedUsername}` : `#${r.reportedUserId}`}</Link></td>
                <td className="px-3 py-2">{r.reporterUsername ? `@${r.reporterUsername}` : `#${r.reporterId}`}</td>
                <td className="px-3 py-2">{label(r.reason)}</td>
                <td className="px-3 py-2"><PriorityBadge value={r.priority} /></td><td className="px-3 py-2"><StatusBadge value={r.status} /></td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
