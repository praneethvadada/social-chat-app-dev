import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { StatusBadge } from '@/components/common/Badges'
import { NoticeStatus } from '@/components/common/NoticeStatus'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { appealService } from '@/services/appeals/appealService'
import { FormModal, type Field } from '@/pages/users/FormModal'

type Op = 'info' | 'escalate' | 'approve' | 'reduce' | 'reject' | null
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log and shown in the appeal history)', kind: 'textarea', required: true, min: 3 }
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)
const DECIDABLE = ['PENDING', 'UNDER_REVIEW', 'ESCALATED']

export default function AppealDetailPage() {
  const id = Number(useParams().id)
  const { has } = usePermission()
  const [op, setOp] = useState<Op>(null)
  const { state, refetch } = useApiQuery(() => appealService.get(id), [id])
  const wrap = async (fn: () => Promise<unknown>, ok: string) => {
    try { await fn(); toast.success(ok); refetch() } catch (e) { throw new Error(toApiError(e).message) }
  }
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const a = state.data
  const can = has('appeals.review')
  const decidable = can && DECIDABLE.includes(a.status)
  const act = a.action
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'
  const reducible = !!act && act.status === 'ACTIVE' && !!act.expiresAt

  const decide = async (decision: 'APPROVE' | 'REDUCE' | 'REJECT', v: Record<string, string | string[]>, ok: string) => {
    try {
      const r = await appealService.decide(id, { version: a.version, decision, reason: str(v.reason), newExpiresAt: decision === 'REDUCE' ? new Date(str(v.newExpiresAt)).toISOString() : undefined })
      if (r.enforcement === 'PENDING_RETRY') toast.warning(`${ok}. The change is queued and will be applied automatically.`); else toast.success(ok)
      refetch()
    } catch (e) { throw new Error(toApiError(e).message) }
  }

  return (
    <div className="space-y-4">
      <Link to="/appeals" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All appeals</Link>
      <div className="flex flex-wrap items-center gap-3"><h1 className="text-xl font-semibold">Appeal #{a.id}</h1><StatusBadge value={a.status} />{a.outcome && <span className="text-sm text-muted">Outcome: {label(a.outcome)}</span>}</div>
      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4 text-sm">
            <h2 className="mb-2 font-medium text-muted">The user&apos;s appeal</h2>
            <p className="font-medium">{a.reason}</p>
            <p className="mt-1 whitespace-pre-wrap">{a.description || <span className="text-muted">No further explanation provided.</span>}</p>
            <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 sm:grid-cols-3">
              <div><dt className="text-muted">User</dt><dd><Link className="text-primary hover:underline" to={`/users/${a.userId}`}>#{a.userId}</Link></dd></div>
              <div><dt className="text-muted">Submitted</dt><dd>{when(a.createdAt)}</dd></div>
              <div><dt className="text-muted">Reviewer</dt><dd>{a.assignedName ?? 'Unassigned'}</dd></div>
              {a.reportId && <div><dt className="text-muted">Related report</dt><dd><Link className="text-primary hover:underline" to={`/reports/${a.reportId}`}>#{a.reportId}</Link></dd></div>}
            </dl>
            {a.infoRequest && <div className="mt-3 rounded-md bg-surface-muted p-2"><b>Information requested:</b> {a.infoRequest}</div>}
            {a.userResponse && <div className="mt-2 rounded-md bg-surface-muted p-2"><b>User replied:</b> {a.userResponse}</div>}
            {a.decisionReason && <div className="mt-2 rounded-md border border-border p-2"><b>Decision:</b> {a.decisionReason}{a.newExpiresAt && <> · new end date {when(a.newExpiresAt)}</>}</div>}
          </Card>
          {act && (
            <Card className="p-4 text-sm">
              <h2 className="mb-2 font-medium text-muted">Action under appeal</h2>
              <div className="flex flex-wrap items-center gap-2"><b>{label(act.type)}</b><StatusBadge value={act.status} /><span className="text-muted">#{act.id} · {label(act.targetType)} {act.targetId}</span></div>
              <p className="mt-1">{act.reason}</p>
              <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 sm:grid-cols-3">
                <div><dt className="text-muted">Issued</dt><dd>{when(act.createdAt)}</dd></div><div><dt className="text-muted">Ends</dt><dd>{act.expiresAt ? when(act.expiresAt) : 'No end date'}</dd></div>
                <div><dt className="text-muted">Evidence</dt><dd>{act.evidenceReference ?? '—'}</dd></div>
                {act.relatedReportId && <div><dt className="text-muted">Report</dt><dd><Link className="text-primary hover:underline" to={`/reports/${act.relatedReportId}`}>#{act.relatedReportId}</Link></dd></div>}
              </dl>
            </Card>)}
          <NoticeStatus notices={a.notices} />
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">History</h2>
            <ul className="space-y-2">{a.events.map((e) => (<li key={e.id} className="border-l-2 border-border pl-3"><div className="text-xs text-muted">{when(e.createdAt)} · {e.adminName ?? 'System'}</div>
              <div><b>{label(e.type)}</b>{e.toStatus && <> → <StatusBadge value={e.toStatus} /></>}</div>{e.note && <div className="text-muted">{e.note}</div>}</li>))}</ul></Card>
        </div>
        <div className="space-y-4">
          {can && (
            <Card className="p-4">
              <h2 className="mb-2 text-sm font-medium text-muted">Review</h2>
              <div className="grid grid-cols-2 gap-2">
                <button className={`${btn} col-span-2`} disabled={!DECIDABLE.includes(a.status)} onClick={() => wrap(() => appealService.claim(id, a.version), 'Appeal claimed').catch((e: Error) => toast.error(e.message))}>Claim appeal</button>
                <button className={btn} disabled={!['PENDING', 'UNDER_REVIEW'].includes(a.status)} onClick={() => setOp('info')}>Request info</button>
                <button className={btn} disabled={!['PENDING', 'UNDER_REVIEW'].includes(a.status)} onClick={() => setOp('escalate')}>Escalate</button>
                <button className={`${btn} border-success/50 text-success`} disabled={!decidable} onClick={() => setOp('approve')}>Approve</button>
                <button className={btn} disabled={!decidable || !reducible} title={reducible ? '' : 'Only active, time-limited restrictions can be shortened'} onClick={() => setOp('reduce')}>Reduce</button>
                <button className={`${btn} col-span-2 border-danger/50 text-danger`} disabled={!decidable} onClick={() => setOp('reject')}>Reject appeal</button>
              </div>
              <p className="mt-3 rounded-md bg-surface-muted p-2 text-xs text-muted"><b>Approve</b> reverses the action and re-syncs enforcement. <b>Reduce</b> shortens an active restriction. You cannot decide an appeal against an action you issued; escalate it. Escalated appeals need an Admin.</p>
            </Card>)}
        </div>
      </div>
      {op === 'info' && <FormModal title="Request more information" description="The user is asked to reply; the appeal returns to review when they do." fields={[REASON]} confirmLabel="Send request" onClose={() => setOp(null)} onSubmit={(v) => wrap(() => appealService.requestInfo(id, a.version, str(v.reason)), 'Information requested')} />}
      {op === 'escalate' && <FormModal title="Escalate appeal" description="An Admin or Super Admin will take over." fields={[REASON]} confirmLabel="Escalate" onClose={() => setOp(null)} onSubmit={(v) => wrap(() => appealService.escalate(id, a.version, str(v.reason)), 'Appeal escalated')} />}
      {op === 'approve' && <FormModal title="Approve appeal" description="The moderation action will be reversed." fields={[REASON]} confirmLabel="Approve and reverse" onClose={() => setOp(null)} onSubmit={(v) => decide('APPROVE', v, 'Appeal approved')} />}
      {op === 'reduce' && <FormModal title="Reduce restriction" description={`Currently ends ${when(act?.expiresAt)}. Choose an earlier end date.`} fields={[{ name: 'newExpiresAt', label: 'New end date', kind: 'date', required: true }, REASON]} confirmLabel="Shorten restriction" onClose={() => setOp(null)} onSubmit={(v) => decide('REDUCE', v, 'Restriction shortened')} />}
      {op === 'reject' && <FormModal title="Reject appeal" description="The action stays in effect. The user is shown your reason." fields={[REASON]} confirmLabel="Reject appeal" destructive onClose={() => setOp(null)} onSubmit={(v) => decide('REJECT', v, 'Appeal rejected')} />}
    </div>
  )
}
