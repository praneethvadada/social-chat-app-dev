import { BadgeCheck } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Pagination } from '@/components/common/Pagination'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { userService } from '@/services/users/userService'
import { USER_STATUSES } from '@/types/users'

const sel = 'rounded-md border border-border bg-background px-2 py-1.5 text-sm'
const n = (v: number | null) => (v === null ? '—' : v.toLocaleString())

export default function UsersPage() {
  const [sp, setSp] = useSearchParams()
  const key = sp.toString()
  const { state, refetch } = useApiQuery(() => userService.list({
    q: sp.get('q') ?? '', status: sp.get('status') ?? '', sort: sp.get('sort') ?? 'createdAt', dir: (sp.get('dir') as 'asc' | 'desc') ?? 'desc', page: Number(sp.get('page') ?? 0), size: 25,
  }), [key])
  const set = (k: string, v: string) => setSp((p) => { const x = new URLSearchParams(p); v ? x.set(k, v) : x.delete(k); if (k !== 'page') x.delete('page'); return x }, { replace: true })
  const filtered = sp.has('q') || sp.has('status')

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Users</h1>
      <Card className="flex flex-wrap items-center gap-2 p-3">
        <input aria-label="Search users" placeholder="Search username, name, email, phone or ID…" defaultValue={sp.get('q') ?? ''} key={`q-${sp.get('q') ?? ''}`}
          onKeyDown={(e) => { if (e.key === 'Enter') set('q', e.currentTarget.value.trim()) }} onBlur={(e) => { if (e.currentTarget.value.trim() !== (sp.get('q') ?? '')) set('q', e.currentTarget.value.trim()) }} className={`${sel} w-72`} />
        <select aria-label="Status" className={sel} value={sp.get('status') ?? ''} onChange={(e) => set('status', e.target.value)}>
          <option value="">All statuses</option>{USER_STATUSES.map((s) => <option key={s} value={s}>{label(s)}</option>)}
        </select>
        <select aria-label="Sort" className={sel} value={sp.get('sort') ?? 'createdAt'} onChange={(e) => set('sort', e.target.value)}>
          <option value="createdAt">Sort: Newest</option><option value="lastLogin">Sort: Last login</option><option value="username">Sort: Username</option>
        </select>
        {filtered && <button className="text-sm text-primary" onClick={() => setSp({}, { replace: true })}>Clear filters</button>}
      </Card>
      <Card className="overflow-x-auto">
        {state.status === 'loading' && <LoadingState />}
        {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
        {state.status === 'success' && (state.data.items.length === 0 ? <EmptyState title="No users match" hint={filtered ? 'Try clearing filters.' : undefined} /> : (<>
          <table className="w-full min-w-[960px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr>
              {['User', 'Email', 'Status', 'Followers', 'Posts', 'Reports', 'Violations', 'Last login', 'Registered'].map((h) => <th key={h} className="px-3 py-2 font-medium">{h}</th>)}</tr></thead>
            <tbody>{state.data.items.map((u) => (
              <tr key={u.id} className="border-b border-border last:border-0 hover:bg-surface-muted">
                <td className="px-3 py-2"><Link to={`/users/${u.id}`} className="font-medium text-primary hover:underline">@{u.username}</Link>
                  {u.verified && <BadgeCheck aria-label="Verified" className="ml-1 inline size-3.5 text-info" />}<div className="text-xs text-muted">{u.fullName ?? '—'} · #{u.id}</div></td>
                <td className="px-3 py-2">{u.email ?? '—'}</td>
                <td className="px-3 py-2 whitespace-nowrap"><StatusBadge value={u.status} />{u.loginLocked && <span className="ml-1 rounded bg-warning/15 px-1.5 py-0.5 text-xs text-warning" title="Locked after too many wrong passwords">Login locked</span>}</td>
                <td className="px-3 py-2 tabular-nums">{n(u.followers)}</td><td className="px-3 py-2 tabular-nums">{n(u.posts)}</td>
                <td className="px-3 py-2 tabular-nums">{u.reportsReceived > 0 ? <span className="font-medium text-warning">{u.reportsReceived}</span> : 0}</td>
                <td className="px-3 py-2 tabular-nums">{u.violations}</td>
                <td className="px-3 py-2 whitespace-nowrap text-muted">{when(u.lastLogin)}</td><td className="px-3 py-2 whitespace-nowrap text-muted">{when(u.createdAt)}</td>
              </tr>))}</tbody>
          </table>
          <Pagination page={state.data.page} totalPages={state.data.totalPages} totalItems={state.data.totalItems} onPage={(p) => set('page', String(p))} />
        </>))}
      </Card>
    </div>
  )
}
