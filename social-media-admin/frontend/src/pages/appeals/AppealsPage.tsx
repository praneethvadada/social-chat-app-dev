import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { appealService } from '@/services/appeals/appealService'
import { APPEAL_STATUSES } from '@/types/appeals'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'

export default function AppealsPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => appealService.list({
    q: sp.get('q') ?? '', status: sp.get('status') ?? 'OPEN', mine: sp.get('mine') ?? '', unassigned: sp.get('unassigned') ?? '', escalated: sp.get('escalated') ?? '', page: Number(sp.get('page') ?? 0), size: 25,
  }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = ['q', 'status', 'mine', 'unassigned', 'escalated'].some((k) => sp.has(k))
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Appeals</h1>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search appeals" placeholder="Search appeal, user or action ID, or reason…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-72`} />
        <select aria-label="Status" className={sel} value={sp.get('status') ?? 'OPEN'} onChange={(e) => set('status', e.target.value)}>
          <option value="OPEN">Open</option><option value="">Any status</option>{APPEAL_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <label className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={sp.get('mine') === 'true'} onChange={(e) => set('mine', e.target.checked ? 'true' : '')} />Assigned to me</label>
        <label className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={sp.get('unassigned') === 'true'} onChange={(e) => set('unassigned', e.target.checked ? 'true' : '')} />Unassigned</label>
        <label className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={sp.get('escalated') === 'true'} onChange={(e) => set('escalated', e.target.checked ? 'true' : '')} />Escalated</label>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No appeals match" hint={filtered ? 'Try clearing filters.' : 'Nothing is waiting for review.'} /> : (<>
          <table className="w-full min-w-[820px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['Appeal', 'User', 'Appealed action', 'Reason', 'Status', 'Reviewer', 'Submitted'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/appeals/${r.id}`} className="font-medium text-primary hover:underline">#{r.id}</Link></td>
                <td className="px-3 py-2"><Link to={`/users/${r.userId}`} className="hover:underline">#{r.userId}</Link></td>
                <td className="px-3 py-2">{label(r.actionType)} <span className="text-muted">· #{r.actionId}</span></td>
                <td className="max-w-xs truncate px-3 py-2">{r.reason}</td>
                <td className="px-3 py-2"><StatusBadge value={r.status} />{r.outcome && r.outcome !== r.status && <span className="ml-1 text-xs text-muted">{label(r.outcome)}</span>}</td>
                <td className="px-3 py-2">{r.assignedName ?? <span className="text-muted">Unassigned</span>}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
