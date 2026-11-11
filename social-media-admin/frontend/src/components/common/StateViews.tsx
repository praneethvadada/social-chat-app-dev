import { AlertTriangle, Inbox, Loader2 } from 'lucide-react'
import type { ReactNode } from 'react'
import type { ApiError } from '@/services/api/client'

export const LoadingState = ({ label = 'Loading…' }: { label?: string }) => (
  <div role="status" className="flex items-center justify-center gap-2 py-16 text-muted"><Loader2 className="size-4 animate-spin" />{label}</div>
)
export const EmptyState = ({ title, hint }: { title: string; hint?: string }) => (
  <div className="flex flex-col items-center gap-1 py-16 text-center"><Inbox className="size-6 text-muted" /><p className="font-medium">{title}</p>{hint && <p className="text-sm text-muted">{hint}</p>}</div>
)
export const ErrorState = ({ error, onRetry }: { error: ApiError; onRetry?: () => void }) => (
  <div role="alert" className="flex flex-col items-center gap-2 py-16 text-center">
    <AlertTriangle className="size-6 text-danger" />
    <p className="font-medium">{error.message}</p>
    {error.status && <p className="text-xs text-muted">HTTP {error.status}{error.requestId ? ` · request ${error.requestId}` : ''}</p>}
    {onRetry && <button onClick={onRetry} className="mt-1 rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted">Retry</button>}
  </div>
)
export const Card = ({ children, className = '' }: { children: ReactNode; className?: string }) => (
  <section className={`rounded-xl border border-border bg-surface ${className}`}>{children}</section>
)
