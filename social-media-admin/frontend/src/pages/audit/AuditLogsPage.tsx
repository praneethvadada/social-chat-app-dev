import { useSearchParams } from 'react-router-dom'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { adminService } from '@/services/admins/adminService'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const KEYS = ['action', 'targetType', 'targetId', 'from', 'to']
const TARGETS = ['USER', 'POST', 'COMMENT', 'STORY', 'MESSAGE', 'GROUP', 'REPORT', 'APPEAL', 'POLICY', 'ADMIN', 'SETTING', 'MODERATION_ACTION', 'SEARCH']

export default function AuditLogsPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => adminService.audit({ ...Object.fromEntries(KEYS.map((k) => [k, sp.get(k) ?? ''])), page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = KEYS.some((k) => sp.has(k))
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Audit logs</h1>
      <p className="text-sm text-muted">An append-only record of every privileged action: who did what, to what, why, and from where. Entries cannot be edited or deleted, and never contain private message text.</p>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Action" placeholder="Exact action, e.g. USER_BANNED" defaultValue={sp.get('action') ?? ''} key={`a-${sp.get('action') ?? ''}`} className={`${sel} w-56`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('action', e.currentTarget.value.trim().toUpperCase()) }} onBlur={(e) => { if (e.currentTarget.value.trim().toUpperCase() !== (sp.get('action') ?? '')) set('action', e.currentTarget.value.trim().toUpperCase()) }} />
        <select aria-label="Target type" className={sel} value={sp.get('targetType') ?? ''} onChange={(e) => set('targetType', e.target.value)}><option value="">Any target</option>{TARGETS.map((t) => <option key={t} value={t}>{label(t)}</option>)}</select>
        <input aria-label="Target ID" placeholder="Target ID" defaultValue={sp.get('targetId') ?? ''} key={`t-${sp.get('targetId') ?? ''}`} className={`${sel} w-28`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('targetId', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('targetId') ?? '')) set('targetId', e.currentTarget.value.trim()) }} />
        <label className="flex items-center gap-1 text-sm text-muted">From<input type="date" aria-label="From date" className={sel} value={sp.get('from') ?? ''} onChange={(e) => set('from', e.target.value)} /></label>
        <label className="flex items-center gap-1 text-sm text-muted">To<input type="date" aria-label="To date" className={sel} value={sp.get('to') ?? ''} onChange={(e) => set('to', e.target.value)} /></label>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No audit entries match" hint={filtered ? 'Try clearing filters.' : undefined} /> : (<>
          <table className="w-full min-w-[980px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['When', 'Who', 'Action', 'Target', 'Change', 'Reason', 'From'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border align-top last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
                <td className="px-3 py-2">{r.adminName ?? <span className="text-muted">System</span>}{r.adminRole && <div className="text-xs text-muted">{label(r.adminRole)}</div>}</td>
                <td className="px-3 py-2 font-medium">{label(r.action)}</td>
                <td className="px-3 py-2 whitespace-nowrap">{r.targetType ? `${label(r.targetType)} ${r.targetId ?? ''}` : '—'}</td>
                <td className="max-w-xs px-3 py-2 break-words text-muted">{r.previousState || r.newState ? `${r.previousState ?? '—'} → ${r.newState ?? '—'}` : '—'}</td>
                <td className="max-w-xs px-3 py-2 break-words">{r.reason ?? '—'}</td>
                <td className="px-3 py-2 text-xs text-muted">{r.ipAddress ?? '—'}{r.requestId && <div title={r.requestId}>{r.requestId.slice(0, 8)}</div>}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
