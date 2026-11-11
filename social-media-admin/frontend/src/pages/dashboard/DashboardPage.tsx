import { useMemo, useState } from 'react'
import { EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { StatCard } from '@/components/common/StatCard'
import { useApiQuery } from '@/hooks/useApiQuery'
import { dashboardService } from '@/services/dashboard/dashboardService'
import { AnalyticsSection } from './AnalyticsSection'

const PRESETS = [{ k: '1', l: 'Today' }, { k: '7', l: 'Last 7 days' }, { k: '30', l: 'Last 30 days' }, { k: '90', l: 'Last 90 days' }, { k: 'custom', l: 'Custom' }] as const
const iso = (d: Date) => d.toISOString().slice(0, 10)

export default function DashboardPage() {
  const [preset, setPreset] = useState<string>('30')
  const [custom, setCustom] = useState({ from: '', to: '' })
  const range = useMemo(() => {
    if (preset === 'custom') return custom.from && custom.to ? custom : null
    const to = new Date(); const from = new Date(); from.setDate(to.getDate() - (Number(preset) - 1))
    return { from: iso(from), to: iso(to) }
  }, [preset, custom])

  const { state, refetch } = useApiQuery(() => dashboardService.overview(), [])

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold">Dashboard</h1>
        <div className="flex flex-wrap items-center gap-2">
          {PRESETS.map((p) => (
            <button key={p.k} onClick={() => setPreset(p.k)} aria-pressed={preset === p.k}
              className={`rounded-md border px-3 py-1.5 text-sm ${preset === p.k ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted hover:bg-surface-muted'}`}>{p.l}</button>
          ))}
          {preset === 'custom' && (<>
            <input type="date" aria-label="From" value={custom.from} onChange={(e) => setCustom({ ...custom, from: e.target.value })} className="rounded-md border border-border bg-background px-2 py-1 text-sm" />
            <input type="date" aria-label="To" value={custom.to} onChange={(e) => setCustom({ ...custom, to: e.target.value })} className="rounded-md border border-border bg-background px-2 py-1 text-sm" />
          </>)}
        </div>
      </div>

      <AnalyticsSection range={range} />

      <h2 className="border-t border-border pt-4 text-base font-semibold">Current totals <span className="text-sm font-normal text-muted">(all time, not affected by the date range)</span></h2>
      {state.status === 'loading' && <LoadingState />}
      {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
      {state.status === 'success' && (() => {
        const d = state.data
        if (!d) return <EmptyState title="No data returned" />
        return (
          <div className="space-y-6">
            <Group title="Users"><StatCard label="Registered" value={d.users.total} /><StatCard label="Active" value={d.users.active} tone="success" /><StatCard label="Suspended" value={d.users.suspended} tone="warning" /><StatCard label="Banned" value={d.users.banned} tone="danger" /></Group>
            <Group title="Content"><StatCard label="Posts" value={d.content.posts} /><StatCard label="Comments" value={d.content.comments} /><StatCard label="Stories" value={d.content.stories} /><StatCard label="Direct chats" value={d.content.directConversations} /><StatCard label="Group chats" value={d.content.groupConversations} /></Group>
            <Group title="Moderation"><StatCard label="Total reports" value={d.reports.total} /><StatCard label="Pending" value={d.reports.pending} tone="warning" /><StatCard label="Investigating" value={d.reports.investigating} /><StatCard label="Resolved" value={d.reports.resolved} tone="success" /><StatCard label="Rejected" value={d.reports.rejected} /><StatCard label="High priority" value={d.reports.highPriority} tone="danger" /><StatCard label="Appeals pending" value={d.appealsPending} tone="warning" /></Group>
          </div>
        )
      })()}
    </div>
  )
}

const Group = ({ title, children }: { title: string; children: React.ReactNode }) => (
  <section><h2 className="mb-2 text-sm font-medium text-muted">{title}</h2><div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-5">{children}</div></section>
)
