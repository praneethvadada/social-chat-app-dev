import { cn } from '@/lib/utils'

const PRIORITY: Record<string, string> = {
  CRITICAL: 'bg-danger text-white', HIGH: 'bg-warning/20 text-warning border-warning/40',
  MEDIUM: 'bg-info/15 text-info border-info/40', LOW: 'bg-surface-muted text-muted',
}
const STATUS: Record<string, string> = {
  PENDING: 'text-warning border-warning/40', UNDER_REVIEW: 'text-info border-info/40', ASSIGNED: 'text-info border-info/40',
  INVESTIGATING: 'text-info border-info/40', ESCALATED: 'text-danger border-danger/40', ACTION_REQUIRED: 'text-danger border-danger/40',
  VISIBLE: 'text-success border-success/40', HIDDEN: 'text-warning border-warning/40', REMOVED: 'text-danger border-danger/40',
  ACTIVE: 'text-success border-success/40', RESTRICTED: 'text-warning border-warning/40', SUSPENDED: 'text-warning border-warning/40',
  BANNED: 'text-danger border-danger/40', DEACTIVATED: 'text-muted border-border', REVERSED: 'text-muted border-border', EXPIRED: 'text-muted border-border',
  RESOLVED: 'text-success border-success/40', APPROVED: 'text-success border-success/40', PENDING_APPROVAL: 'text-warning border-warning/40', DRAFT: 'text-info border-info/40', SUPERSEDED: 'text-muted border-border', WITHDRAWN: 'text-muted border-border', PARTIALLY_APPROVED: 'text-info border-info/40', INFO_REQUESTED: 'text-warning border-warning/40', REJECTED: 'text-muted border-border', CLOSED: 'text-muted border-border',
}
const base = 'inline-flex items-center rounded-full border border-transparent px-2 py-0.5 text-xs font-medium'
const label = (v: string) => v.replaceAll('_', ' ').toLowerCase().replace(/^\w/, (c) => c.toUpperCase())

export const PriorityBadge = ({ value }: { value: string }) => <span className={cn(base, PRIORITY[value] ?? PRIORITY.LOW)}>{label(value)}</span>
export const StatusBadge = ({ value }: { value: string }) => <span className={cn(base, 'bg-transparent', STATUS[value] ?? 'text-muted border-border')}>{label(value)}</span>
