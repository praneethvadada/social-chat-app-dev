import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { actionService } from '@/services/actions/actionService'
import { ACTION_STATUSES, ACTION_TARGETS, ACTION_TYPES } from '@/types/actions'
import { TargetLink } from './targetLink'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const KEYS = ['q', 'status', 'actionType', 'targetType', 'from', 'to']

export default function ActionsPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => actionService.list({ ...Object.fromEntries(KEYS.map((k) => [k, sp.get(k) ?? ''])), page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = KEYS.some((k) => sp.has(k))
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Moderation actions</h1>
      <p className="text-sm text-muted">Every action taken on users, content and groups. This is a read-only record; changes are made in the module that owns the target.</p>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search actions" placeholder="Search action, user, report or target ID, or reason…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-72`} />
        <select aria-label="Status" className={sel} value={sp.get('status') ?? ''} onChange={(e) => set('status', e.target.value)}><option value="">Any status</option>{ACTION_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <select aria-label="Action type" className={sel} value={sp.get('actionType') ?? ''} onChange={(e) => set('actionType', e.target.value)}><option value="">Any action</option>{ACTION_TYPES.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <select aria-label="Target" className={sel} value={sp.get('targetType') ?? ''} onChange={(e) => set('targetType', e.target.value)}><option value="">Any target</option>{ACTION_TARGETS.map((s) => <option key={s} value={s}>{label(s)}</option>)}</select>
        <label className="flex items-center gap-1 text-sm text-muted">From<input type="date" aria-label="From date" className={sel} value={sp.get('from') ?? ''} onChange={(e) => set('from', e.target.value)} /></label>
        <label className="flex items-center gap-1 text-sm text-muted">To<input type="date" aria-label="To date" className={sel} value={sp.get('to') ?? ''} onChange={(e) => set('to', e.target.value)} /></label>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No actions match" hint={filtered ? 'Try clearing filters.' : 'No moderation actions have been taken yet.'} /> : (<>
          <table className="w-full min-w-[900px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['Action', 'Type', 'Target', 'User', 'Reason', 'Status', 'Issued by', 'Created', 'Ends'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/moderation/${r.id}`} className="font-medium text-primary hover:underline">#{r.id}</Link></td>
                <td className="px-3 py-2">{label(r.actionType)}</td>
                <td className="px-3 py-2 whitespace-nowrap"><TargetLink type={r.targetType} id={r.targetId} /></td>
                <td className="px-3 py-2">{r.userId ? <Link to={`/users/${r.userId}`} className="hover:underline">#{r.userId}</Link> : '—'}</td>
                <td className="max-w-xs truncate px-3 py-2">{r.reason}</td>
                <td className="px-3 py-2"><StatusBadge value={r.status} /></td>
                <td className="px-3 py-2">{r.issuedByName}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{r.expiresAt ? when(r.expiresAt) : '—'}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
