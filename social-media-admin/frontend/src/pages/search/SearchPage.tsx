import { TriangleAlert } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { StatusBadge } from '@/components/common/Badges'
import { Card, EmptyState, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { searchService } from '@/services/search/searchService'

export default function SearchPage() {
  const [sp] = useSearchParams()
  const q = (sp.get('q') ?? '').trim()
  const { state, refetch } = useApiQuery(() => (q.length < 2 && !/^\d+$/.test(q) ? Promise.reject(new Error('Type at least 2 characters to search.')) : searchService.search(q)), [q])
  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold">Search{q && <span className="font-normal text-muted"> · “{q}”</span>}</h1>
      <p className="text-sm text-muted">Searches the modules you have access to. Numbers match IDs (users, reports, actions, appeals, posts, comments, stories, groups); report numbers like RPT-000042 match exactly. Private message content is never searched.</p>
      {state.status === 'loading' && <LoadingState label="Searching…" />}
      {state.status === 'error' && <ErrorState error={state.error} onRetry={refetch} />}
      {state.status === 'success' && (state.data.totalHits === 0 && state.data.groups.every((g) => !g.error)
        ? <EmptyState title="No results" hint="Check the spelling, or try an ID or report number." />
        : <div className="space-y-4">{state.data.groups.filter((g) => g.total > 0 || g.error).map((g) => (
          <Card key={g.key} className="p-4">
            <div className="mb-2 flex items-baseline justify-between"><h2 className="text-sm font-medium">{g.label}</h2>{g.total > 0 && <span className="text-xs text-muted">{g.total > g.items.length ? `Showing ${g.items.length} of ${g.total}` : `${g.total} found`}</span>}</div>
            {g.error ? <p className="flex items-center gap-2 text-sm text-warning"><TriangleAlert className="size-4" />{g.error}. Results for {g.label.toLowerCase()} are missing, not empty.</p> : (
              <ul className="divide-y divide-border">{g.items.map((h) => (
                <li key={`${g.key}-${h.id}`} className="flex items-center justify-between gap-3 py-2 text-sm">
                  <div className="min-w-0"><Link to={h.link} className="font-medium text-primary hover:underline">{h.title}</Link>{h.subtitle && <p className="truncate text-muted">{h.subtitle}</p>}</div>
                  {h.status && h.status !== 'null' && <StatusBadge value={h.status} />}
                </li>))}</ul>)}
          </Card>))}</div>)}
    </div>
  )
}
