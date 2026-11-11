import { Bar, BarChart, CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Link } from 'react-router-dom'
import { EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { StatCard } from '@/components/common/StatCard'
import { useApiQuery } from '@/hooks/useApiQuery'
import { label, when } from '@/lib/format'
import { dashboardService } from '@/services/dashboard/dashboardService'
import type { CountRow } from '@/types/api'

const axis = { stroke: 'var(--muted)', fontSize: 11, tickLine: false } as const
const tip = { contentStyle: { background: 'var(--surface)', border: '1px solid var(--border)', borderRadius: 8, fontSize: 12, color: 'var(--foreground)' } }
const hours = (h: number | null) => (h === null ? '—' : h < 48 ? `${h} h` : `${(h / 24).toFixed(1)} d`)
const shortDate = (d: string) => d.slice(5)

function Panel({ title, children, hint }: { title: string; children: React.ReactNode; hint?: string }) {
  return <section className="rounded-xl border border-border bg-surface p-4"><h3 className="text-sm font-medium">{title}</h3>{hint && <p className="mb-2 text-xs text-muted">{hint}</p>}<div className="mt-2">{children}</div></section>
}

function Breakdown({ rows, color }: { rows: CountRow[]; color: string }) {
  if (rows.length === 0) return <p className="py-8 text-center text-sm text-muted">Nothing in this period.</p>
  const data = rows.map((r) => ({ name: label(r.key), count: r.count }))
  return (
    <div role="img" aria-label={data.map((d) => `${d.name}: ${d.count}`).join(', ')}>
      <ResponsiveContainer width="100%" height={Math.max(140, data.length * 32)}>
        <BarChart data={data} layout="vertical" margin={{ left: 8, right: 16 }}>
          <CartesianGrid horizontal={false} stroke="var(--border)" />
          <XAxis type="number" allowDecimals={false} {...axis} />
          <YAxis type="category" dataKey="name" width={130} {...axis} />
          <Tooltip {...tip} cursor={{ fill: 'var(--surface-muted)' }} />
          <Bar dataKey="count" fill={color} radius={[0, 4, 4, 0]} />
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}

export function AnalyticsSection({ range }: { range: { from: string; to: string } | null }) {
  const { state, refetch } = useApiQuery(() => (range ? dashboardService.analytics(range) : Promise.reject(new Error('Pick a date range.'))), [range?.from, range?.to])
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const a = state.data
  if (!a) return <EmptyState title="No data returned" />
  const k = a.kpi, b = a.backlog
  const quiet = a.daily.every((d) => d.reportsCreated + d.reportsResolved + d.actions + d.appeals === 0)
  return (
    <div className="space-y-6">
      <section>
        <h2 className="mb-2 text-sm font-medium text-muted">Waiting for someone now</h2>
        <div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-5">
          <StatCard label="Open reports" value={b.openReports} tone={b.openReports > 0 ? 'warning' : undefined} />
          <StatCard label="High priority open" value={b.highPriorityOpen} tone={b.highPriorityOpen > 0 ? 'danger' : undefined} />
          <StatCard label="Unassigned" value={b.unassignedOpen} />
          <StatCard label="Open appeals" value={b.openAppeals} tone={b.openAppeals > 0 ? 'warning' : undefined} />
          <StatCard label="Oldest open report" value={b.oldestOpenReportAt ? when(b.oldestOpenReportAt).split(',')[0] : 'None'} />
        </div>
      </section>
      <section>
        <h2 className="mb-2 text-sm font-medium text-muted">{a.from} to {a.to} ({a.days} day{a.days === 1 ? '' : 's'})</h2>
        <div className="grid grid-cols-2 gap-3 md:grid-cols-3 xl:grid-cols-5">
          <StatCard label="Reports received" value={k.reportsReceived} /><StatCard label="Reports resolved" value={k.reportsResolved} tone="success" />
          <StatCard label="Avg time to resolve" value={hours(k.avgReportResolutionHours)} /><StatCard label="Actions taken" value={k.actionsTaken} />
          <StatCard label="Appeals submitted" value={k.appealsSubmitted} />
          <StatCard label="Appeals decided" value={k.appealsDecided} /><StatCard label="Avg time to decide appeal" value={hours(k.avgAppealResolutionHours)} />
          <StatCard label="Appeals rejected" value={k.appealUpholdRatePct === null ? '—' : `${k.appealUpholdRatePct}%`} />
        </div>
      </section>
      {quiet ? <EmptyState title="No activity in this period" hint="Try a longer date range." /> : (<>
        <Panel title="Reports per day" hint="Received vs resolved">
          <div role="img" aria-label={`Daily reports received and resolved from ${a.from} to ${a.to}`}>
            <ResponsiveContainer width="100%" height={240}>
              <LineChart data={a.daily} margin={{ left: -16, right: 8 }}>
                <CartesianGrid stroke="var(--border)" vertical={false} />
                <XAxis dataKey="date" tickFormatter={shortDate} minTickGap={24} {...axis} /><YAxis allowDecimals={false} {...axis} />
                <Tooltip {...tip} /><Legend wrapperStyle={{ fontSize: 12 }} />
                <Line type="linear" dataKey="reportsCreated" name="Received" stroke="var(--primary)" strokeWidth={2} dot={false} />
                <Line type="linear" dataKey="reportsResolved" name="Resolved" stroke="var(--success)" strokeWidth={2} dot={false} />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </Panel>
        <div className="grid gap-4 lg:grid-cols-2">
          <Panel title="Moderation actions per day">
            <div role="img" aria-label="Daily moderation actions and appeals">
              <ResponsiveContainer width="100%" height={200}>
                <BarChart data={a.daily} margin={{ left: -16, right: 8 }}>
                  <CartesianGrid stroke="var(--border)" vertical={false} />
                  <XAxis dataKey="date" tickFormatter={shortDate} minTickGap={24} {...axis} /><YAxis allowDecimals={false} {...axis} />
                  <Tooltip {...tip} cursor={{ fill: 'var(--surface-muted)' }} /><Legend wrapperStyle={{ fontSize: 12 }} />
                  <Bar dataKey="actions" name="Actions" fill="var(--warning)" radius={[3, 3, 0, 0]} /><Bar dataKey="appeals" name="Appeals" fill="var(--info)" radius={[3, 3, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </Panel>
          <Panel title="Actions by type"><Breakdown rows={a.actionsByType} color="var(--warning)" /></Panel>
          <Panel title="Reports by reason" hint="Top 8"><Breakdown rows={a.reportsByReason} color="var(--primary)" /></Panel>
          <Panel title="Reports by target"><Breakdown rows={a.reportsByTarget} color="var(--info)" /></Panel>
        </div>
      </>)}
      {a.workload && a.workload.length > 0 && (
        <Panel title="Team output in this period" hint="Visible to senior reviewers only">
          <div className="overflow-x-auto"><table className="w-full min-w-[420px] text-left text-sm">
            <thead className="border-b border-border text-xs uppercase tracking-wide text-muted"><tr><th className="py-1.5 pr-3 font-medium">Reviewer</th><th className="px-3 font-medium">Reports resolved</th><th className="px-3 font-medium">Actions issued</th><th className="px-3 font-medium">Appeals decided</th></tr></thead>
            <tbody>{a.workload.map((w) => (<tr key={w.adminId} className="border-b border-border last:border-0"><td className="py-1.5 pr-3">{w.name}</td><td className="px-3 tabular-nums">{w.reportsResolved}</td><td className="px-3 tabular-nums">{w.actionsIssued}</td><td className="px-3 tabular-nums">{w.appealsDecided}</td></tr>))}</tbody>
          </table></div>
        </Panel>)}
      <p className="text-xs text-muted">Daily figures use UTC days. See <Link className="text-primary hover:underline" to="/reports">Reports</Link> and <Link className="text-primary hover:underline" to="/moderation">Moderation actions</Link> for the underlying records.</p>
    </div>
  )
}
