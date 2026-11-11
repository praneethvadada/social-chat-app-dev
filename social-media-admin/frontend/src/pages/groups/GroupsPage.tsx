import { ShieldAlert } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { groupService } from '@/services/groups/groupService'
import { GROUP_STATUSES } from '@/types/groups'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'

export default function GroupsPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => groupService.list({ q: sp.get('q') ?? '', moderationStatus: sp.get('moderationStatus') ?? '', sort: sp.get('sort') ?? 'createdAt', dir: 'desc', page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = sp.has('q') || sp.has('moderationStatus')
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Groups</h1>
      <div className="flex gap-3 rounded-lg border border-info/40 bg-info/10 p-3 text-sm"><ShieldAlert className="mt-0.5 size-4 shrink-0 text-info" />
        <p>Group information, owners, membership and counts only. Group conversations are never readable here; private messages are reachable solely through a specific message report&apos;s audited evidence.</p></div>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search groups" placeholder="Search name, description, group or owner ID…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-72`} />
        <select aria-label="Status" className={sel} value={sp.get('moderationStatus') ?? ''} onChange={(e) => set('moderationStatus', e.target.value)}>
          <option value="">Any status</option>{GROUP_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <select aria-label="Sort" className={sel} value={sp.get('sort') ?? 'createdAt'} onChange={(e) => set('sort', e.target.value)}>
          <option value="createdAt">Sort: Newest</option><option value="members">Sort: Most members</option><option value="messages">Sort: Most messages</option><option value="name">Sort: Name</option></select>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No groups match" hint={filtered ? 'Try clearing filters.' : undefined} /> : (<>
          <table className="w-full min-w-[820px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['Group', 'Owner', 'Members', 'Messages', 'Reports', 'Status', 'Created'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((g) => (
              <tr key={g.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/groups/${g.id}`} className="font-medium text-primary hover:underline">{g.name}</Link><div className="text-xs text-muted">#{g.id}{g.description ? ` · ${g.description.slice(0, 50)}` : ''}</div></td>
                <td className="px-3 py-2"><Link to={`/users/${g.ownerId}`} className="hover:underline">{g.ownerUsername ? `@${g.ownerUsername}` : `#${g.ownerId}`}</Link></td>
                <td className="px-3 py-2 tabular-nums">{g.memberCount}</td><td className="px-3 py-2 tabular-nums">{g.messageCount}</td>
                <td className="px-3 py-2 tabular-nums">{g.reportCount > 0 ? <span className="font-medium text-warning">{g.reportCount}</span> : 0}</td>
                <td className="px-3 py-2"><StatusBadge value={g.moderationStatus} /></td><td className="px-3 py-2 whitespace-nowrap text-muted">{when(g.createdAt)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
