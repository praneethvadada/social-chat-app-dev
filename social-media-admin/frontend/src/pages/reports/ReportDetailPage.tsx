import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { PriorityBadge, StatusBadge } from '@/components/common/Badges'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { reportService } from '@/services/reports/reportService'
import { useAppSelector } from '@/store'
import { DECISIONS, PRIORITIES, type ReportDetail } from '@/types/reports'
import ChatEvidencePanel from '@/pages/chats/ChatEvidencePanel'
import { ActionDialog } from './ActionDialog'

type Action = 'assign' | 'priority' | 'status' | 'escalate' | 'resolve' | 'reject' | 'note' | null
const opts = (xs: readonly string[]) => xs.map((x) => ({ value: x, label: label(x) }))
const TERMINAL = ['RESOLVED', 'REJECTED', 'CLOSED']

export default function ReportDetailPage() {
  const id = Number(useParams().id)
  const { has } = usePermission()
  const me = useAppSelector((s) => s.auth.admin)
  const [action, setAction] = useState<Action>(null)
  const [note, setNote] = useState('')
  const { state, refetch } = useApiQuery(() => reportService.get(id), [id])
  const canManage = has('reports.manage')
  const assignees = useApiQuery(() => (canManage ? reportService.assignees() : Promise.resolve([])), [canManage])

  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try { await fn(); toast.success(ok); refetch() } catch (e) { const err = toApiError(e); if (err.status === 409) refetch(); throw err }
  }

  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const d: ReportDetail = state.data
  const r = d.report
  const closed = TERMINAL.includes(r.status)
  const assigneeName = assignees.state.status === 'success' ? assignees.state.data.find((a) => a.id === r.assignedModeratorId)?.name : undefined
  const mine = r.assignedModeratorId === me?.id
  const base = { version: r.version }
  const ev = d.evidence as { storyType?: string; mediaUrl?: string; expiresAt?: string; group?: { name?: string; description?: string; ownerId?: number }; members?: { userId: number; role: string }[]; content?: string; images?: string[]; targetExists?: boolean; postId?: number; username?: string; fullName?: string; bio?: string; visibility?: string; likes?: number; comments?: number }
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'

  return (
    <div className="space-y-4">
      <Link to="/reports" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All reports</Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">{r.reportNumber}</h1><PriorityBadge value={r.priority} /><StatusBadge value={r.status} />
        {r.reportsOnTarget > 1 && <span className="text-sm text-warning">{r.reportsOnTarget} reports on this {label(r.targetType).toLowerCase()}</span>}
      </div>

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Report</h2>
            <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm">
              <Dt k="Category" v={label(r.category)} /><Dt k="Reason" v={label(r.reason)} /><Dt k="Target" v={`${label(r.targetType)} #${r.targetId}`} />
              <Dt k="Severity" v={label(r.severity)} /><Dt k="Submitted" v={when(r.createdAt)} /><Dt k="Last updated" v={when(r.updatedAt)} />
              <Dt k="Assigned to" v={assigneeName ?? (r.assignedModeratorId ? `#${r.assignedModeratorId}` : 'Unassigned')} />
              <div className="col-span-2"><dt className="text-muted">Description</dt><dd className="whitespace-pre-wrap">{r.description || '—'}</dd></div>
              {r.resolutionDecision && <div className="col-span-2"><dt className="text-muted">Outcome</dt><dd>{label(r.resolutionDecision)} — {r.resolutionReason}</dd></div>}
            </dl>
          </Card>

          {r.targetType === 'MESSAGE' ? (
            <div className="space-y-3">
              {d.chat && (<Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Conversation</h2>
                <p>{label(d.chat.conversationType)} chat{d.chat.conversationName ? ` · ${d.chat.conversationName}` : ''} · message #{d.chat.messageId}{d.chat.recipientId ? ` · with user #${d.chat.recipientId}` : ''}</p>
                <p className="text-xs text-muted">Only identifiers are shown here. Message text is never part of the report list or details.</p></Card>)}
              <ChatEvidencePanel report={r} onChanged={refetch} />
            </div>
          ) : (
          <Card className="p-4">
            <div className="mb-2 flex items-baseline justify-between"><h2 className="text-sm font-medium text-muted">Evidence snapshot</h2><span className="text-xs text-muted">captured {when(d.evidenceCapturedAt)}</span></div>
            {ev.targetExists === false && <p className="text-sm text-warning">The reported content no longer existed when this report was imported.</p>}
            {ev.content && <blockquote className="whitespace-pre-wrap rounded-md bg-surface-muted p-3 text-sm">{ev.content}</blockquote>}
            {r.targetType === 'USER' && ev.username && <p className="text-sm"><b>@{ev.username}</b> {ev.fullName && `(${ev.fullName})`}{ev.bio && <span className="block text-muted">{ev.bio}</span>}</p>}
            {r.targetType === 'STORY' && <p className="mt-2 text-xs text-muted">{label(ev.storyType)} story{ev.expiresAt ? ` · expires ${when(ev.expiresAt)}` : ''}{ev.mediaUrl ? ` · media: ${ev.mediaUrl}` : ''}</p>}
            {r.targetType === 'GROUP' && ev.group && <div className="text-sm"><p><b>{ev.group.name}</b></p><p className="text-muted">{ev.group.description || 'No description'}</p><p className="mt-1 text-xs text-muted">{ev.members?.length ?? 0} member(s) at report time · group metadata only, no messages</p></div>}
            {r.targetType === 'COMMENT' && ev.postId && <p className="mt-2 text-xs text-muted">On post #{ev.postId}</p>}
            {r.targetType === 'POST' && <p className="mt-2 text-xs text-muted">{ev.visibility && `${label(ev.visibility)} · `}{ev.likes ?? 0} likes · {ev.comments ?? 0} comments{ev.images?.length ? ` · ${ev.images.length} media file(s): ${ev.images.join(', ')}` : ''}</p>}
            <p className="mt-2 text-xs text-muted">Snapshot of public content only. Private chat evidence is not part of this feed.</p>
          </Card>
          )}

          <div className="grid gap-4 sm:grid-cols-2">
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reporter</h2><p className="font-medium">{r.reporterUsername ?? `User #${r.reporterId}`}</p><p className="text-muted">ID {r.reporterId} · {d.reporterSubmitted} report(s) submitted</p></Card>
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reported user</h2><p className="font-medium">{r.reportedUsername ?? `User #${r.reportedUserId}`}</p><p className="text-muted">ID {r.reportedUserId} · {d.reportedReceived} report(s) received · {d.previousModerationActions} prior action(s)</p></Card>
          </div>

          {d.related.length > 0 && (
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Other reports on the same target</h2>
              <ul className="divide-y divide-border">{d.related.map((o) => (
                <li key={o.id} className="flex items-center justify-between py-1.5"><Link className="text-primary hover:underline" to={`/reports/${o.id}`}>{o.reportNumber}</Link><span className="text-muted">{o.reporterUsername ?? '—'} · {label(o.reason)}</span><StatusBadge value={o.status} /></li>))}
              </ul></Card>
          )}
        </div>

        <div className="space-y-4">
          {canManage && (
            <Card className="p-4">
              <h2 className="mb-2 text-sm font-medium text-muted">Actions</h2>
              {closed ? <p className="text-sm text-muted">This report is {label(r.status).toLowerCase()}; no further actions.</p> : (
                <div className="grid grid-cols-2 gap-2">
                  <button className={btn} onClick={() => setAction('assign')}>{r.assignedModeratorId ? 'Reassign' : mine ? 'Assigned' : 'Assign / claim'}</button>
                  <button className={btn} onClick={() => setAction('priority')}>Priority</button>
                  <button className={btn} onClick={() => setAction('status')}>Change status</button>
                  <button className={btn} onClick={() => setAction('escalate')}>Escalate</button>
                  <button className={`${btn} border-success/50 text-success`} onClick={() => setAction('resolve')}>Resolve</button>
                  <button className={`${btn} border-danger/50 text-danger`} onClick={() => setAction('reject')}>Reject</button>
                </div>
              )}
              <p className="mt-3 rounded-md bg-warning/10 p-2 text-xs text-warning">Recording a decision does not yet apply it to the user or content. Enforcement arrives with User/Content management.</p>
            </Card>
          )}

          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Internal notes &amp; history</h2>
            {canManage && !closed && (
              <form className="mb-3" onSubmit={async (e) => { e.preventDefault(); if (!note.trim()) return; try { await run(() => reportService.addNote(id, note.trim()), 'Note added'); setNote('') } catch (er) { toast.error((er as Error).message) } }}>
                <textarea value={note} onChange={(e) => setNote(e.target.value)} rows={2} placeholder="Add an internal note…" aria-label="Internal note" className="w-full rounded-md border border-border bg-background px-3 py-2 text-sm" />
                <button className="mt-1 rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground">Add note</button>
              </form>)}
            <ol className="space-y-3 text-sm">
              {[...d.events].reverse().map((e) => (
                <li key={e.id} className="border-l-2 border-border pl-3">
                  <div className="text-xs text-muted">{when(e.createdAt)} · {e.adminName ?? 'System'}</div>
                  <div><b>{label(e.type)}</b>{(e.from || e.to) && <span className="text-muted"> {e.from ?? '—'} → {e.to ?? '—'}</span>}</div>
                  {e.body && <div className="whitespace-pre-wrap text-muted">{e.body}</div>}
                </li>))}
              {d.events.length === 0 && <li className="text-muted">No activity yet.</li>}
            </ol>
          </Card>
        </div>
      </div>

      {action === 'assign' && (
        <ActionDialog title="Assign report" confirmLabel="Assign" choiceLabel="Moderator" onClose={() => setAction(null)}
          choices={assignees.state.status === 'success' ? assignees.state.data.map((a) => ({ value: String(a.id), label: `${a.name} (${label(a.role)})` })) : []}
          onSubmit={({ choice, reason }) => run(() => reportService.assign(id, { ...base, assigneeId: Number(choice), reason }), 'Report assigned')} />)}
      {action === 'priority' && (
        <ActionDialog title="Change priority" confirmLabel="Update" choiceLabel="Priority" choices={opts(PRIORITIES)} onClose={() => setAction(null)}
          onSubmit={({ choice, reason }) => run(() => reportService.setPriority(id, { ...base, priority: choice!, reason }), 'Priority updated')} />)}
      {action === 'status' && (
        <ActionDialog title="Change status" confirmLabel="Update" choiceLabel="New status" onClose={() => setAction(null)}
          choices={opts(['UNDER_REVIEW', 'INVESTIGATING', 'ACTION_REQUIRED'])}
          onSubmit={({ choice, reason }) => run(() => reportService.setStatus(id, { ...base, status: choice!, reason }), 'Status updated')} />)}
      {action === 'escalate' && (
        <ActionDialog title="Escalate report" confirmLabel="Escalate" onClose={() => setAction(null)}
          description="The report returns to the senior queue and is unassigned from you."
          onSubmit={({ reason }) => run(() => reportService.escalate(id, { ...base, reason }), 'Report escalated')} />)}
      {action === 'resolve' && (
        <ActionDialog title="Resolve report" confirmLabel="Resolve" destructive choiceLabel="Moderation decision" choices={opts(DECISIONS)} onClose={() => setAction(null)}
          description="This closes the investigation. If your role cannot record the chosen decision, escalate instead."
          onSubmit={({ choice, reason }) => run(() => reportService.resolve(id, { ...base, decision: choice!, reason }), 'Report resolved')} />)}
      {action === 'reject' && (
        <ActionDialog title="Reject report" confirmLabel="Reject report" destructive onClose={() => setAction(null)}
          description="Marks the report as unfounded. No action is taken against the reported user."
          onSubmit={({ reason }) => run(() => reportService.reject(id, { ...base, reason }), 'Report rejected')} />)}
    </div>
  )
}

const Dt = ({ k, v }: { k: string; v: string }) => (<div><dt className="text-muted">{k}</dt><dd>{v}</dd></div>)
