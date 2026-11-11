import { Plus } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { policyService } from '@/services/policies/policyService'
import { FormModal } from '@/pages/users/FormModal'
import { contentFields, toContent } from './policyFields'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'

export default function PoliciesPage() {
  const [sp, setSp] = useSearchParams()
  const nav = useNavigate()
  const [creating, setCreating] = useState(false)
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => policyService.list({ q: sp.get('q') ?? '', status: sp.get('status') ?? '', page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = sp.has('q') || sp.has('status')
  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between"><h1 className="text-xl font-semibold">Moderation policies</h1>
        <button onClick={() => setCreating(true)} className="inline-flex items-center gap-1 rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground"><Plus className="size-4" />New policy</button></div>
      <p className="text-sm text-muted">Policy text only becomes active after a second person approves it. Reviewers see the active version when handling reports and appeals.</p>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search policies" placeholder="Search key or title…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-64`} />
        <select aria-label="Status" className={sel} value={sp.get('status') ?? ''} onChange={(e) => set('status', e.target.value)}>
          <option value="">Any status</option><option value="ACTIVE">Active</option><option value="DRAFT">Never approved</option><option value="PENDING">Awaiting approval</option><option value="ARCHIVED">Archived</option></select>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No policies" hint={filtered ? 'Try clearing filters.' : 'Create the first policy.'} /> : (<>
          <table className="w-full min-w-[760px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['Policy', 'Category', 'Severity', 'Recommended action', 'Status', 'In progress', 'Updated'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/policies/${r.id}`} className="font-medium text-primary hover:underline">{r.title}</Link><div className="text-xs text-muted">{r.policyKey}{r.activeRevision ? ` · v${r.activeRevision}` : ''}</div></td>
                <td className="px-3 py-2">{r.category}</td><td className="px-3 py-2">{label(r.severity)}</td><td className="px-3 py-2">{label(r.defaultAction)}</td>
                <td className="px-3 py-2"><StatusBadge value={r.status} /></td>
                <td className="px-3 py-2">{r.openRevisionStatus ? <StatusBadge value={r.openRevisionStatus} /> : <span className="text-muted">—</span>}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.updatedAt)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
      {creating && <FormModal title="New policy" description="Saved as a draft. It has no effect until submitted and approved by someone else." fields={contentFields(true)} confirmLabel="Create draft" onClose={() => setCreating(false)}
        onSubmit={async (v) => {
          try { const d = await policyService.create(String(v.key).trim(), toContent(v)); toast.success('Draft created'); refetch(); nav(`/policies/${d.id}`) } catch (e) { throw new Error(toApiError(e).message) }
        }} />}
    </div>
  )
}
