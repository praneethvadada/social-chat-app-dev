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
import { groupService } from '@/services/groups/groupService'
import { FormModal, type Field } from '@/pages/users/FormModal'

type Op = 'restrict' | 'suspend' | 'restore' | null
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }
const NOTES: Field = { name: 'internalNotes', label: 'Internal notes', kind: 'textarea' }
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

export default function GroupDetailPage() {
  const id = Number(useParams().id)
  const { has } = usePermission()
  const [op, setOp] = useState<Op>(null)
  const { state, refetch } = useApiQuery(() => groupService.get(id), [id])
  const run = async (o: 'restrict' | 'suspend' | 'restore', v: Record<string, string | string[]>, key: string, ok: string) => {
    try {
      const r = await groupService.act(id, o, { reason: str(v.reason), internalNotes: str(v.internalNotes ?? '') || undefined }, key)
      if (r.enforcement === 'PENDING_RETRY') toast.warning(`${ok}. It is queued and will be applied automatically.`); else toast.success(ok)
      refetch()
    } catch (e) { throw new Error(toApiError(e).message) }
  }
  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const g = state.data
  const st = g.moderationStatus
  const canAct = has('groups.moderate')
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'
  const who = (m: { userId: number; username: string | null }) => <Link className="hover:underline" to={`/users/${m.userId}`}>{m.username ? `@${m.username}` : `#${m.userId}`}</Link>

  return (
    <div className="space-y-4">
      <Link to="/groups" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All groups</Link>
      <div className="flex flex-wrap items-center gap-3"><h1 className="text-xl font-semibold">{g.name}</h1><StatusBadge value={st} /><span className="text-sm text-muted">Group #{g.id}</span></div>
      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4 text-sm">
            <h2 className="mb-2 font-medium text-muted">Group</h2>
            <p className="whitespace-pre-wrap">{g.description || <span className="text-muted">No description</span>}</p>
            <dl className="mt-3 grid grid-cols-2 gap-x-4 gap-y-2 sm:grid-cols-4">
              <div><dt className="text-muted">Owner</dt><dd>{who({ userId: g.ownerId, username: g.ownerUsername })}</dd></div><div><dt className="text-muted">Members</dt><dd>{g.memberCount}</dd></div>
              <div><dt className="text-muted">Messages</dt><dd>{g.messageCount} <span className="text-xs text-muted">(count only)</span></dd></div><div><dt className="text-muted">Created</dt><dd>{when(g.createdAt)}</dd></div>
              <div><dt className="text-muted">Who can send</dt><dd>{label(g.permissions.send)}</dd></div><div><dt className="text-muted">Who can add members</dt><dd>{label(g.permissions.addMembers)}</dd></div>
              <div><dt className="text-muted">Join requests pending</dt><dd>{g.joinRequestCount}</dd></div><div><dt className="text-muted">Invite links</dt><dd>{g.activeInviteLinks > 0 ? `${g.activeInviteLinks} active` : 'None'}</dd></div>
            </dl>
          </Card>
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Members</h2>
            <ul className="divide-y divide-border">{g.members.map((m) => (<li key={m.userId} className="flex justify-between py-1.5"><span>{who(m)}</span><span className="text-muted">{label(m.role)} · joined {when(m.joinedAt)}</span></li>))}</ul>
            {g.bannedMembers.length > 0 && (<><h3 className="mb-1 mt-4 text-xs font-medium uppercase text-muted">Banned members</h3>
              <ul className="divide-y divide-border">{g.bannedMembers.map((m) => (<li key={m.userId} className="flex justify-between py-1.5"><span>{who(m)}</span><span className="text-muted">{m.reason ?? 'No reason'}</span></li>))}</ul></>)}
          </Card>
          <div className="grid gap-4 sm:grid-cols-2">
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reports about this group</h2>
              {g.reports.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{g.reports.map((r) => (<li key={r.id} className="flex justify-between gap-2"><Link className="text-primary hover:underline" to={`/reports/${r.id}`}>{r.reportNumber}</Link><span className="text-muted">{label(r.reason)}</span><StatusBadge value={r.status} /></li>))}</ul>}</Card>
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reported messages in this group</h2>
              {g.messageReports.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{g.messageReports.map((r) => (<li key={r.id} className="flex justify-between gap-2"><Link className="text-primary hover:underline" to={`/reports/${r.id}`}>{r.reportNumber}</Link><span className="text-muted">{label(r.reason)}</span><StatusBadge value={r.status} /></li>))}</ul>}
              <p className="mt-2 text-xs text-muted">Identifiers only; message text needs the audited evidence flow.</p></Card>
          </div>
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Moderation history</h2>
            {g.history.length === 0 ? <p className="text-muted">No actions.</p> : <ul className="space-y-2">{g.history.map((h) => (<li key={h.id} className="border-l-2 border-border pl-3"><div className="text-xs text-muted">{when(h.createdAt)}</div><div><b>{label(h.type.replace('GROUP_', ''))}</b> <StatusBadge value={h.status} /></div><div className="text-muted">{h.reason}</div></li>))}</ul>}</Card>
        </div>
        <div className="space-y-4">
          {canAct && (
            <Card className="p-4">
              <h2 className="mb-2 text-sm font-medium text-muted">Actions</h2>
              <div className="grid grid-cols-2 gap-2">
                <button className={btn} disabled={st !== 'ACTIVE'} onClick={() => setOp('restrict')}>Restrict</button>
                <button className={`${btn} border-warning/50 text-warning`} disabled={st === 'SUSPENDED'} onClick={() => setOp('suspend')}>Suspend</button>
                <button className={`${btn} col-span-2`} disabled={st === 'ACTIVE'} onClick={() => setOp('restore')}>Restore group</button>
              </div>
              <p className="mt-3 rounded-md bg-surface-muted p-2 text-xs text-muted"><b>Restrict</b>: only the group&apos;s admins can send messages. <b>Suspend</b>: nobody can send and no one can be added; members can still read. Both are enforced by the chat service and fully reversible. Nothing here deletes a group.</p>
            </Card>)}
          <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Review the people</h2>
            <p><Link className="text-primary hover:underline" to={`/users/${g.ownerId}`}>Open the owner {g.ownerUsername ? `@${g.ownerUsername}` : ''}</Link> to warn, restrict or suspend.</p>
            <p className="mt-1 text-xs text-muted">To escalate a group investigation, escalate the related report from the Reports page.</p></Card>
        </div>
      </div>
      {op === 'restrict' && <FormModal title="Restrict group" confirmLabel="Restrict" onClose={() => setOp(null)} description="Only group admins will be able to send messages." fields={[REASON, NOTES]} onSubmit={(v, k) => run('restrict', v, k, 'Group restricted')} />}
      {op === 'suspend' && <FormModal title="Suspend group" confirmLabel="Suspend group" destructive onClose={() => setOp(null)} description="The group becomes read-only for everyone and no members can be added. Reversible." fields={[REASON, NOTES]} onSubmit={(v, k) => run('suspend', v, k, 'Group suspended')} />}
      {op === 'restore' && <FormModal title="Restore group" confirmLabel="Restore" onClose={() => setOp(null)} fields={[REASON]} onSubmit={(v, k) => run('restore', v, k, 'Group restored')} />}
    </div>
  )
}
