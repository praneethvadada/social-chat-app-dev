import { cn } from '@/lib/utils'

export function StatCard({ label, value, tone }: { label: string; value: number | string; tone?: 'danger' | 'warning' | 'success' }) {
  return (
    <div className="rounded-xl border border-border bg-surface p-4">
      <p className="text-xs font-medium uppercase tracking-wide text-muted">{label}</p>
      <p className={cn('mt-1 text-2xl font-semibold tabular-nums', tone === 'danger' && 'text-danger', tone === 'warning' && 'text-warning', tone === 'success' && 'text-success')}>
        {typeof value === 'number' ? value.toLocaleString() : value}
      </p>
    </div>
  )
}
