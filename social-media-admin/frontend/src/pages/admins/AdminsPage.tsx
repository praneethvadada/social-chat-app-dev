import { Plus } from 'lucide-react'
import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { toast } from 'sonner'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { adminService } from '@/services/admins/adminService'
import { useAppSelector } from '@/store'
import { ROLE_RANK, type AdminRow } from '@/types/admins'
import { FormModal, type Field } from '@/pages/users/FormModal'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

export default function AdminsPage() {
  const me = useAppSelector((s) => s.auth.admin)
  const myRank = ROLE_RANK[me?.role ?? ''] ?? 0
  const assignable = Object.entries(ROLE_RANK).filter(([, r]) => r < myRank).sort((a, b) => b[1] - a[1]).map(([n]) => ({ value: n, label: label(n) }))
  const [sp, setSp] = useSearchParams()
  const [modal, setModal] = useState<{ kind: 'create' } | { kind: 'edit' | 'toggle' | 'mfa'; row: AdminRow } | null>(null)
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => adminService.list({ q: sp.get('q') ?? '', page: Number(sp.get('page') ?? 0), size: 25 }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const run = async (fn: () => Promise<unknown>, ok: string) => { try { await fn(); toast.success(ok); refetch() } catch (e) { throw new Error(toApiError(e).message) } }
  const manageable = (r: AdminRow) => r.id !== me?.id && (ROLE_RANK[r.role] ?? 100) < myRank

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between"><h1 className="text-xl font-semibold">Administrators</h1>
        <button onClick={() => setModal({ kind: 'create' })} className="inline-flex items-center gap-1 rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground"><Plus className="size-4" />New administrator</button></div>
      <p className="text-sm text-muted">You can only create or change administrators ranked below you, and only assign roles below your own. Accounts are deactivated, never deleted, so the audit history stays intact. Every change is audited.</p>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search administrators" placeholder="Search name, username or email…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-64`} />
        {sp.has('q') && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No administrators match" /> : (<>
          <table className="w-full min-w-[820px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>{['Name', 'Username', 'Email', 'Role', 'Status', 'Last sign-in', 'Created', ''].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((r) => (
              <tr key={r.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2 font-medium">{r.name}{r.id === me?.id && <span className="ml-1 text-xs text-muted">(you)</span>}</td>
                <td className="px-3 py-2">{r.username}</td><td className="px-3 py-2">{r.email}</td><td className="px-3 py-2">{label(r.role)}</td>
                <td className="px-3 py-2"><StatusBadge value={r.status} /></td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{r.lastLoginAt ? when(r.lastLoginAt) : 'Never'}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(r.createdAt)}</td>
                <td className="px-3 py-2 whitespace-nowrap text-right">{manageable(r) && (<>
                  <button className="mr-2 text-primary hover:underline" onClick={() => setModal({ kind: 'edit', row: r })}>Edit</button>
                  <button className="mr-2 text-muted hover:underline" onClick={() => setModal({ kind: 'mfa', row: r })}>Reset 2FA</button>
                  <button className={r.status === 'ACTIVE' ? 'text-danger hover:underline' : 'text-success hover:underline'} onClick={() => setModal({ kind: 'toggle', row: r })}>{r.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'}</button></>)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
      {modal?.kind === 'create' && <FormModal title="New administrator" description="They sign in with these details. Share the password through a secure channel and ask them to keep it private."
        fields={[{ name: 'name', label: 'Full name', kind: 'text', required: true }, { name: 'username', label: 'Username (letters, digits, . _ -)', kind: 'text', required: true, min: 3 }, { name: 'email', label: 'Email', kind: 'text', required: true },
          { name: 'password', label: 'Password (12 or more characters)', kind: 'password', required: true, min: 12 }, { name: 'role', label: 'Role', kind: 'select', options: assignable }, REASON]}
        confirmLabel="Create administrator" onClose={() => setModal(null)}
        onSubmit={(v) => run(() => adminService.create({ name: str(v.name).trim(), username: str(v.username).trim(), email: str(v.email).trim(), password: str(v.password), role: str(v.role), reason: str(v.reason) }), 'Administrator created')} />}
      {modal?.kind === 'edit' && <FormModal title={`Edit ${modal.row.name}`} initial={{ name: modal.row.name, role: modal.row.role }}
        fields={[{ name: 'name', label: 'Full name', kind: 'text', required: true }, { name: 'role', label: 'Role', kind: 'select', options: assignable }, REASON]}
        confirmLabel="Save changes" onClose={() => setModal(null)}
        onSubmit={(v) => run(() => adminService.update(modal.row.id, { name: str(v.name).trim(), role: str(v.role), reason: str(v.reason) }), 'Administrator updated')} />}
      {modal?.kind === 'mfa' && <FormModal title={`Reset two-factor for ${modal.row.name}`} description="Use this when they have lost their phone and their recovery codes. Two-factor is switched off, every session of theirs ends, and they must set it up again (or are made to, if your role policy requires it)."
        fields={[REASON]} confirmLabel="Reset two-factor" destructive onClose={() => setModal(null)}
        onSubmit={(v) => run(() => adminService.resetMfa(modal.row.id, str(v.reason)), 'Two-factor reset')} />}
      {modal?.kind === 'toggle' && <FormModal title={modal.row.status === 'ACTIVE' ? `Deactivate ${modal.row.name}` : `Reactivate ${modal.row.name}`}
        description={modal.row.status === 'ACTIVE' ? 'They are signed out everywhere immediately and cannot sign in again until reactivated.' : 'They can sign in again with their existing password.'}
        fields={[REASON]} confirmLabel={modal.row.status === 'ACTIVE' ? 'Deactivate' : 'Reactivate'} destructive={modal.row.status === 'ACTIVE'} onClose={() => setModal(null)}
        onSubmit={(v) => run(() => adminService.update(modal.row.id, { status: modal.row.status === 'ACTIVE' ? 'DEACTIVATED' : 'ACTIVE', reason: str(v.reason) }), 'Administrator updated')} />}
    </div>
  )
}
