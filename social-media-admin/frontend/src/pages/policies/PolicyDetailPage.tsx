import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { toast } from 'sonner'
import { StatusBadge } from '@/components/common/Badges'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { policyService } from '@/services/policies/policyService'
import { FormModal, type Field } from '@/pages/users/FormModal'
import { contentFields, toContent } from './policyFields'

type Op = 'edit' | 'revise' | 'approve' | 'reject' | 'archive' | null
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

export default function PolicyDetailPage() {
  const id = Number(useParams().id)
  const { has } = usePermission()
  const [op, setOp] = useState<Op>(null)
  const { state, refetch } = useApiQuery(() => policyService.get(id), [id])
  const run = async (fn: () => Promise<unknown>, ok: string) => {
    try { await fn(); toast.success(ok); refetch() } catch (e) { throw new Error(toApiError(e).message) }
  }
  const quick = (fn: () => Promise<unknown>, ok: string) => run(fn, ok).catch((e: Error) => toast.error(e.message))
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const p = state.data
  const active = p.revisions.find((r) => r.id === p.activeRevisionId)
  const open = p.revisions.find((r) => r.status === 'DRAFT' || r.status === 'PENDING_APPROVAL')
  const canApprove = has('policies.approve')
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'
  const shown = open ?? active ?? p.revisions[0]
  const initial = (r: typeof shown) => ({ title: r.title, category: r.category, summary: r.summary, body: r.body, defaultAction: r.defaultAction, severity: r.severity, changeNote: '' })

  return (
    <div className="space-y-4">
      <Link to="/policies" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All policies</Link>
      <div className="flex flex-wrap items-center gap-3"><h1 className="text-xl font-semibold">{(active ?? shown).title}</h1><StatusBadge value={p.status} /><span className="text-sm text-muted">{p.policyKey}</span></div>
      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          {open && (
            <Card className="border-warning/40 p-4 text-sm">
              <div className="mb-2 flex items-center gap-2"><h2 className="font-medium">Revision {open.revisionNo}</h2><StatusBadge value={open.status} /><span className="text-muted">by {open.createdByName}</span></div>
              <p className="font-medium">{open.summary}</p>
              <p className="mt-2 whitespace-pre-wrap">{open.body}</p>
              <p className="mt-2 text-muted">Recommended action: {label(open.defaultAction)} · Severity: {label(open.severity)}</p>
              {open.changeNote && <p className="mt-2 rounded-md bg-surface-muted p-2"><b>Change note:</b> {open.changeNote}</p>}
            </Card>)}
          {active && (
            <Card className="p-4 text-sm">
              <div className="mb-2 flex items-center gap-2"><h2 className="font-medium text-muted">In force: revision {active.revisionNo}</h2><StatusBadge value={p.status} /></div>
              <p className="font-medium">{active.summary}</p>
              <p className="mt-2 whitespace-pre-wrap">{active.body}</p>
              <p className="mt-2 text-muted">{active.category} · Recommended action: {label(active.defaultAction)} · Severity: {label(active.severity)} · Approved by {active.decidedByName} on {when(active.decidedAt)}</p>
            </Card>)}
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Revision history</h2>
            <ul className="space-y-2">{p.revisions.map((r) => (<li key={r.id} className="border-l-2 border-border pl-3">
              <div className="text-xs text-muted">{when(r.createdAt)} · {r.createdByName}</div>
              <div><b>Revision {r.revisionNo}</b> <StatusBadge value={r.status} /></div>
              {r.changeNote && <div className="text-muted">{r.changeNote}</div>}
              {r.decidedByName && <div className="text-muted">{label(r.status)} by {r.decidedByName}{r.decisionReason ? `: ${r.decisionReason}` : ''}</div>}</li>))}</ul></Card>
        </div>
        <div className="space-y-4">
          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Actions</h2>
            <div className="grid grid-cols-2 gap-2">
              {open?.status === 'DRAFT' && (<>
                <button className={btn} onClick={() => setOp('edit')}>Edit draft</button>
                <button className={`${btn} border-primary/50 text-primary`} onClick={() => quick(() => policyService.submit(id, open.version), 'Submitted for approval')}>Submit</button>
                <button className={`${btn} col-span-2`} onClick={() => quick(() => policyService.discard(id, open.version), 'Draft discarded')}>Discard draft</button></>)}
              {open?.status === 'PENDING_APPROVAL' && (<>
                <button className={`${btn} col-span-2`} onClick={() => quick(() => policyService.withdraw(id, open.version), 'Moved back to draft')}>Withdraw to draft</button>
                {canApprove && <button className={`${btn} border-success/50 text-success`} onClick={() => setOp('approve')}>Approve</button>}
                {canApprove && <button className={`${btn} border-danger/50 text-danger`} onClick={() => setOp('reject')}>Reject</button>}</>)}
              {!open && p.status !== 'ARCHIVED' && <button className={`${btn} col-span-2`} onClick={() => setOp('revise')}>Propose a change</button>}
              {!open && canApprove && p.status !== 'ARCHIVED' && <button className={`${btn} col-span-2 border-danger/50 text-danger`} onClick={() => setOp('archive')}>Archive policy</button>}
            </div>
            <p className="mt-3 rounded-md bg-surface-muted p-2 text-xs text-muted">Changes go live only when approved by a different person. Editing a pending revision isn&apos;t possible; withdraw it to draft first.</p>
          </Card>
        </div>
      </div>
      {op === 'edit' && open && <FormModal title={`Edit revision ${open.revisionNo}`} fields={contentFields(false)} initial={{ ...initial(open), changeNote: open.changeNote ?? '' }} confirmLabel="Save draft" onClose={() => setOp(null)} onSubmit={(v) => run(() => policyService.editDraft(id, open.version, toContent(v)), 'Draft saved')} />}
      {op === 'revise' && <FormModal title="Propose a change" description="Starts from the current text. Nothing changes until approved." fields={contentFields(false)} initial={initial(shown)} confirmLabel="Create draft revision" onClose={() => setOp(null)} onSubmit={(v) => run(() => policyService.newRevision(id, toContent(v)), 'Draft revision created')} />}
      {op === 'approve' && open && <FormModal title="Approve revision" description="It becomes the policy in force immediately." fields={[REASON]} confirmLabel="Approve" onClose={() => setOp(null)} onSubmit={(v) => run(() => policyService.approve(id, open.version, str(v.reason)), 'Policy approved')} />}
      {op === 'reject' && open && <FormModal title="Reject revision" fields={[REASON]} confirmLabel="Reject" destructive onClose={() => setOp(null)} onSubmit={(v) => run(() => policyService.reject(id, open.version, str(v.reason)), 'Revision rejected')} />}
      {op === 'archive' && <FormModal title="Archive policy" description="Archived policies disappear from the reviewer list and can't be edited." fields={[REASON]} confirmLabel="Archive" destructive onClose={() => setOp(null)} onSubmit={(v) => run(() => policyService.archive(id, str(v.reason)), 'Policy archived')} />}
    </div>
  )
}
