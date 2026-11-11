import { RefreshCw } from 'lucide-react'
import { useMemo } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { PriorityBadge, StatusBadge } from '@/components/common/Badges'
import { EmptyState, ErrorState, LoadingState, Card } from '@/components/common/StateViews'
import { Pagination } from '@/components/common/Pagination'
import { useApiQuery } from '@/hooks/useApiQuery'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { reportService } from '@/services/reports/reportService'
import { CATEGORIES, PRIORITIES, REPORT_STATUSES, TARGET_TYPES, type ReportFilters } from '@/types/reports'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const SORTS = [['createdAt', 'Newest'], ['priority', 'Priority'], ['updatedAt', 'Last updated']] as const

export default function ReportsPage() {
  const [sp, setSp] = useSearchParams()
  const { has } = usePermission()
  const f: ReportFilters = useMemo(() => ({
    q: sp.get('q') ?? '', targetType: sp.get('targetType') ?? '', category: sp.get('category') ?? '', priority: sp.get('priority') ?? '',
    status: sp.get('status') ?? '', assignedTo: sp.get('assignedTo') ?? '', multipleOnly: sp.get('multipleOnly') === 'true',
    from: sp.get('from') ?? '', to: sp.get('to') ?? '', sort: sp.get('sort') ?? 'createdAt', dir: (sp.get('dir') as 'asc' | 'desc') ?? (sp.get('sort') === 'priority' ? 'asc' : 'desc'),
    page: Number(sp.get('page') ?? 0), size: 25,
  }), [sp])
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => reportService.list(f), [key])

  const set = (k: string, v: string) => setSp((p) => { const n = new URLSearchParams(p); v ? n.set(k, v) : n.delete(k); if (k !== 'page') n.delete('page'); return n }, { replace: true })
  const hasFilters = ['q', 'targetType', 'category', 'priority', 'status', 'assignedTo', 'multipleOnly', 'from', 'to'].some((k) => sp.has(k))
  const sync = async () => { try { const r = await reportService.sync(); toast.success(`${r.ingested} new report(s) imported`); refetch() } catch (e) { toast.error(toApiError(e).message) } }

  const Select = ({ k, all, opts }: { k: string; all: string; opts: readonly string[] }) => (
    <select aria-label={all} className={sel} value={sp.get(k) ?? ''} onChange={(e) => set(k, e.target.value)}>
      <option value="">{all}</option>{opts.map((o) => <option key={o} value={o}>{label(o)}</option>)}
    </select>
  )

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-xl font-semibold">Reports</h1>
        {has('reports.manage') && <button onClick={sync} className="inline-flex items-center gap-1.5 rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted"><RefreshCw className="size-3.5" />Import new reports</button>}
      </div>

      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search" placeholder="Search report #, username, user/target ID…" defaultValue={f.q} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }}
          className={`${sel} w-64`} />
        <Select k="targetType" all="All types" opts={TARGET_TYPES} />
        <Select k="category" all="All categories" opts={CATEGORIES} />
        <Select k="priority" all="All priorities" opts={PRIORITIES} />
        <Select k="status" all="All statuses" opts={REPORT_STATUSES} />
        <select aria-label="Assignee" className={sel} value={sp.get('assignedTo') ?? ''} onChange={(e) => set('assignedTo', e.target.value)}>
          <option value="">Any assignee</option><option value="unassigned">Unassigned</option>
        </select>
        <label className="flex items-center gap-1.5 text-sm"><input type="checkbox" checked={f.multipleOnly} onChange={(e) => set('multipleOnly', e.target.checked ? 'true' : '')} />Multiple reports on target</label>
        <input type="date" aria-label="From" className={sel} value={f.from} onChange={(e) => set('from', e.target.value)} />
        <input type="date" aria-label="To" className={sel} value={f.to} onChange={(e) => set('to', e.target.value)} />
        <select aria-label="Sort" className={sel} value={f.sort} onChange={(e) => { set('sort', e.target.value) }}>
          {SORTS.map(([v, l]) => <option key={v} value={v}>Sort: {l}</option>)}
        </select>
        {hasFilters && <button onClick={() => setSp({}, { replace: true })} className="text-sm text-primary">Clear filters</button>}
      </Card>

      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0
          ? <EmptyState title="No reports match" hint={hasFilters ? 'Try clearing some filters.' : 'New user reports will appear here.'} />
          : (<>
            <table className="w-full min-w-[900px] text-left text-sm">
              <thead className="border-b border-border text-xs uppercase tracking-wide text-muted">
                <tr>{['Report', 'Target', 'Reported user', 'Reported by', 'Category', 'Priority', 'Status', 'On target', 'Assigned', 'Filed'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr>
              </thead>
              <tbody>
                {state.data.items.map((r) => (
                  <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                    <td className="px-3 py-2"><Link to={`/reports/${r.id}`} className="font-medium text-primary hover:underline">{r.reportNumber}</Link></td>
                    <td className="px-3 py-2">{label(r.targetType)} #{r.targetId}</td>
                    <td className="px-3 py-2">{r.reportedUsername ?? `#${r.reportedUserId}`}</td>
                    <td className="px-3 py-2">{r.reporterUsername ?? `#${r.reporterId}`}</td>
                    <td className="px-3 py-2">{label(r.category)}</td>
                    <td className="px-3 py-2"><PriorityBadge value={r.priority} /></td>
                    <td className="px-3 py-2"><StatusBadge value={r.status} /></td>
                    <td className="px-3 py-2 tabular-nums">{r.reportsOnTarget > 1 ? <span className="font-medium text-warning">{r.reportsOnTarget}</span> : r.reportsOnTarget}</td>
                    <td className="px-3 py-2">{r.assignedModeratorId ? `#${r.assignedModeratorId}` : <span className="text-muted">Unassigned</span>}</td>
                    <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
          </>))}
      </Card>
    </div>
  )
}
