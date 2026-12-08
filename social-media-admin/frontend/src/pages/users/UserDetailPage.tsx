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
import { userService } from '@/services/users/userService'
import { useAppSelector } from '@/store'
import { RESTRICTION_TYPES, type ActionResult, type UserDetail } from '@/types/users'
import { FormModal, type Field } from './FormModal'

type Dialog = 'warn' | 'suspend' | 'restrict' | 'ban' | 'restore' | 'revoke' | 'unlock' | null
const REASON: Field = { name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }
const NOTIFY: Field = { name: 'notificationMessage', label: 'Message shown to the user', kind: 'textarea' }
const NOTES: Field = { name: 'internalNotes', label: 'Internal notes', kind: 'textarea' }
const DURATIONS = [1, 3, 7, 14, 30, 90, 180, 365].map((d) => ({ value: String(d), label: `${d} day${d > 1 ? 's' : ''}` }))
const inDays = (d: number) => new Date(Date.now() + d * 86_400_000).toISOString()
const endOfDay = (date: string) => new Date(`${date}T23:59:59`).toISOString()

export default function UserDetailPage() {
  const id = Number(useParams().id)
  const { has } = usePermission()
  const me = useAppSelector((s) => s.auth.admin)
  const [dialog, setDialog] = useState<Dialog>(null)
  const [note, setNote] = useState('')
  const { state, refetch } = useApiQuery(() => userService.get(id), [id])
  const canEnforce = has('users.enforce')
  const canBan = canEnforce && (me?.role === 'ADMIN' || me?.role === 'SUPER_ADMIN')

  const done = (r: ActionResult | undefined, ok: string) => {
    if (r?.enforcement === 'PENDING_RETRY') toast.warning(`${ok}. Enforcement is queued and will retry automatically.`)
    else toast.success(ok)
    refetch()
  }
  const run = async <T,>(fn: () => Promise<T>, ok: string) => {
    try { done((await fn()) as ActionResult, ok) } catch (e) { throw new Error(toApiError(e).message) }
  }

  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const u: UserDetail = state.data
  const inEffect = u.restrictions.length > 0
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted disabled:opacity-40'
  const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

  return (
    <div className="space-y-4">
      <Link to="/users" className="inline-flex items-center gap-1 text-sm text-muted hover:text-foreground"><ArrowLeft className="size-3.5" />All users</Link>
      <div className="flex flex-wrap items-center gap-3">
        <h1 className="text-xl font-semibold">@{u.username}</h1><StatusBadge value={u.status} />
        <span className="text-sm text-muted">{u.fullName ?? ''} · ID {u.id}</span>
      </div>

      {u.loginLocked && (
        <Card className="flex flex-wrap items-center justify-between gap-3 border-warning/50 p-4">
          <div className="text-sm">
            <b className="text-warning">Login locked</b> after {u.failedLoginAttempts ?? 5} wrong passwords.{' '}
            <span className="text-muted">Unlocks by itself in {mins(u.loginLockedSeconds)}{u.loginLockedUntil ? ` (${when(u.loginLockedUntil)})` : ''}.</span>
          </div>
          {canEnforce && <button className="rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground" onClick={() => setDialog('unlock')}>Unlock now</button>}
        </Card>
      )}

      <div className="grid gap-4 lg:grid-cols-3">
        <div className="space-y-4 lg:col-span-2">
          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Account</h2>
            <dl className="grid grid-cols-2 gap-x-4 gap-y-2 text-sm sm:grid-cols-3">
              <Dt k="Email" v={`${u.email ?? '—'}${u.emailVerified ? ' ✓' : ''}`} /><Dt k="Phone" v={`${u.phoneNumber ?? '—'}${u.phoneVerified ? ' ✓' : ''}`} /><Dt k="2FA" v={u.twoFactorEnabled ? 'Enabled' : 'Off'} />
              <Dt k="Registered" v={when(u.createdAt)} /><Dt k="Last login" v={when(u.lastLogin)} /><Dt k="Last active" v={when(u.lastActive)} />
              <Dt k="Login lock" v={u.loginLocked ? `Locked · ${mins(u.loginLockedSeconds)} left` : 'Not locked'} /><Dt k="Wrong passwords in a row" v={String(u.failedLoginAttempts ?? 0)} />
              <Dt k="Followers" v={String(u.followers ?? '—')} /><Dt k="Following" v={String(u.following ?? '—')} /><Dt k="Posts" v={String(u.posts ?? '—')} />
              <Dt k="Reports received" v={String(u.reportsReceived)} /><Dt k="Reports submitted" v={String(u.reportsSubmitted)} /><Dt k="Warnings / violations" v={`${u.warnings} / ${u.violations}`} />
            </dl>
            {(u.email?.includes('***') || u.phoneNumber?.includes('***')) && <p className="mt-2 text-xs text-muted">Email and phone are masked because your role lacks PII access.</p>}
          </Card>

          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Restrictions in effect</h2>
            {!inEffect ? <p className="text-sm text-muted">None.</p> : (
              <ul className="divide-y divide-border text-sm">{u.restrictions.map((r) => (
                <li key={r.type} className="flex justify-between py-1.5"><b>{label(r.type)}</b><span className="text-muted">{r.expiresAt ? `until ${when(r.expiresAt)}` : 'no end date'}</span></li>))}</ul>)}
          </Card>

          <Card className="overflow-x-auto p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Moderation history</h2>
            {u.actions.length === 0 ? <p className="text-sm text-muted">No actions yet.</p> : (
              <table className="w-full min-w-[640px] text-left text-sm">
                <thead className="text-xs uppercase text-muted"><tr>{['Action', 'Status', 'Reason', 'Period', 'Report'].map((h) => <th key={h} className="py-1 pr-3 font-medium">{h}</th>)}</tr></thead>
                <tbody>{u.actions.map((a) => (
                  <tr key={a.id} className="border-t border-border align-top">
                    <td className="py-2 pr-3 font-medium">{label(a.type)}</td><td className="py-2 pr-3"><StatusBadge value={a.status} /></td>
                    <td className="py-2 pr-3">{a.reason}{a.reversalReason && <div className="text-xs text-muted">Reversed: {a.reversalReason}</div>}{a.evidenceReference && <div className="text-xs text-muted">Evidence: {a.evidenceReference}</div>}</td>
                    <td className="py-2 pr-3 whitespace-nowrap text-muted">{when(a.startAt)}{a.expiresAt && <> → {when(a.expiresAt)}</>}</td>
                    <td className="py-2 pr-3">{a.relatedReportId ? `#${a.relatedReportId}` : '—'}</td></tr>))}</tbody>
              </table>)}
          </Card>

          <div className="grid gap-4 sm:grid-cols-2">
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Reports received</h2>
              {u.reportsReceivedList.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{u.reportsReceivedList.map((r) => (
                <li key={r.id} className="flex justify-between gap-2"><Link className="text-primary hover:underline" to={`/reports/${r.id}`}>{r.reportNumber}</Link><span className="text-muted">{label(r.reason)}</span><StatusBadge value={r.status} /></li>))}</ul>}</Card>
            <Card className="p-4 text-sm"><h2 className="mb-2 font-medium text-muted">Appeals</h2>
              {u.appeals.length === 0 ? <p className="text-muted">None.</p> : <ul className="space-y-1">{u.appeals.map((a) => <li key={a.id} className="flex justify-between"><span>#{a.id} {a.reason}</span><StatusBadge value={a.status} /></li>)}</ul>}</Card>
          </div>

          <Card className="overflow-x-auto p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Recent sessions · {u.activeSessions} active</h2>
            {u.sessions.length === 0 ? <p className="text-sm text-muted">No sessions.</p> : (
              <table className="w-full min-w-[560px] text-left text-sm"><tbody>{u.sessions.map((s) => (
                <tr key={s.id} className="border-t border-border first:border-0"><td className="py-1.5 pr-3">{s.platform ?? '—'} {s.os ?? ''}</td><td className="pr-3 text-muted">{s.ipAddress ?? '—'}</td>
                  <td className="pr-3 text-muted">{when(s.lastActiveAt ?? s.createdAt)}</td><td><StatusBadge value={s.status === 'ACTIVE' ? 'ACTIVE' : 'CLOSED'} /></td></tr>))}</tbody></table>)}
          </Card>
        </div>

        <div className="space-y-4">
          {canEnforce && (
            <Card className="p-4">
              <h2 className="mb-2 text-sm font-medium text-muted">Actions</h2>
              <div className="grid grid-cols-2 gap-2">
                <button className={btn} onClick={() => setDialog('warn')}>Warn</button>
                <button className={btn} onClick={() => setDialog('restrict')}>Restrict</button>
                <button className={`${btn} border-warning/50 text-warning`} onClick={() => setDialog('suspend')}>Suspend</button>
                <button className={`${btn} border-danger/50 text-danger`} disabled={!canBan} title={canBan ? '' : 'Admins and above only'} onClick={() => setDialog('ban')}>Ban</button>
                <button className={btn} disabled={!inEffect} onClick={() => setDialog('restore')}>Restore</button>
                <button className={btn} onClick={() => setDialog('revoke')}>Sign out devices</button>
                <button className={btn} disabled={!u.loginLocked && !u.failedLoginAttempts} title="Lift the lock from too many wrong passwords" onClick={() => setDialog('unlock')}>Unlock login</button>
              </div>
              <p className="mt-3 rounded-md bg-surface-muted p-2 text-xs text-muted">Suspensions and bans block login and cut live sessions. Restrictions are enforced by the backend services, not just this screen.</p>
            </Card>
          )}
          <Card className="p-4">
            <h2 className="mb-2 text-sm font-medium text-muted">Internal notes</h2>
            {(canEnforce || has('reports.manage')) && (
              <form className="mb-3" onSubmit={async (e) => { e.preventDefault(); if (!note.trim()) return; try { await userService.addNote(id, note.trim()); setNote(''); toast.success('Note added'); refetch() } catch (er) { toast.error(toApiError(er).message) } }}>
                <textarea value={note} onChange={(e) => setNote(e.target.value)} rows={2} aria-label="Internal note" placeholder="Add an internal note…" className="w-full rounded-md border border-border bg-background px-3 py-2 text-sm" />
                <button className="mt-1 rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground">Add note</button></form>)}
            <ul className="space-y-3 text-sm">{u.notes.map((n) => (
              <li key={n.id} className="border-l-2 border-border pl-3"><div className="text-xs text-muted">{when(n.createdAt)} · {n.adminName}</div><div className="whitespace-pre-wrap">{n.note}</div></li>))}
              {u.notes.length === 0 && <li className="text-muted">No notes.</li>}</ul>
          </Card>
        </div>
      </div>

      {dialog === 'warn' && <FormModal title="Issue warning" confirmLabel="Issue warning" fields={[REASON, NOTIFY]} onClose={() => setDialog(null)}
        onSubmit={(v, k) => run(() => userService.warn(id, { reason: str(v.reason), notificationMessage: str(v.notificationMessage) || undefined }, k), 'Warning recorded')} />}
      {dialog === 'suspend' && <FormModal title="Temporarily suspend" confirmLabel="Suspend" destructive onClose={() => setDialog(null)}
        description="The user cannot sign in until the suspension ends. Their active sessions are ended immediately."
        fields={[{ name: 'days', label: 'Duration', kind: 'select', options: DURATIONS, required: true }, REASON, NOTIFY, NOTES]}
        onSubmit={(v, k) => run(() => userService.suspend(id, { reason: str(v.reason), endAt: inDays(Number(v.days)), notificationMessage: str(v.notificationMessage) || undefined, internalNotes: str(v.internalNotes) || undefined }, k), 'User suspended')} />}
      {dialog === 'restrict' && <FormModal title="Restrict account" confirmLabel="Apply restrictions" onClose={() => setDialog(null)}
        fields={[{ name: 'types', label: 'Restrict', kind: 'checks', options: [...RESTRICTION_TYPES], required: true }, { name: 'until', label: 'Until (leave empty for no end date)', kind: 'date' }, REASON, NOTIFY]}
        onSubmit={(v, k) => run(() => userService.restrict(id, { reason: str(v.reason), types: v.types as string[], expiresAt: v.until ? endOfDay(str(v.until)) : undefined, notificationMessage: str(v.notificationMessage) || undefined }, k), 'Restrictions applied')} />}
      {dialog === 'ban' && <FormModal title="Permanently ban" confirmLabel="Ban permanently" destructive onClose={() => setDialog(null)}
        description={<>This blocks sign-in permanently. Type <b>{u.username}</b> to confirm.</>}
        fields={[REASON, { name: 'evidenceReference', label: 'Evidence reference (e.g. report number)', kind: 'text', required: true }, { name: 'confirmUsername', label: 'Confirm username', kind: 'text', required: true }, NOTES]}
        onSubmit={(v, k) => run(() => userService.ban(id, { reason: str(v.reason), evidenceReference: str(v.evidenceReference), confirmUsername: str(v.confirmUsername), internalNotes: str(v.internalNotes) || undefined }, k), 'User banned')} />}
      {dialog === 'restore' && <FormModal title="Restore account" confirmLabel="Restore" onClose={() => setDialog(null)}
        description="Reverses every suspension, ban and restriction currently in effect. Lifting a ban requires an Admin."
        fields={[REASON]} onSubmit={(v) => run(() => userService.restore(id, { reason: str(v.reason) }), 'Account restored')} />}
      {dialog === 'unlock' && <FormModal title="Unlock login" confirmLabel="Unlock" onClose={() => setDialog(null)}
        description="Lifts the lock from too many wrong passwords and resets the counter, so the user can sign in again right away."
        fields={[{ name: 'reason', label: 'Reason (optional, recorded in the audit log)', kind: 'textarea' }]}
        onSubmit={(v) => run(async () => { await userService.unlockLogin(id, str(v.reason) || undefined); return undefined }, 'Login unlocked')} />}
      {dialog === 'revoke' && <FormModal title="Sign out all devices" confirmLabel="Revoke sessions" onClose={() => setDialog(null)} fields={[REASON]}
        onSubmit={(v) => run(async () => { const r = await userService.revokeSessions(id, str(v.reason)); toast.success(`${r.sessionsRevoked} session(s) ended`); refetch(); return undefined }, 'Sessions revoked').catch((e) => { throw e })} />}
    </div>
  )
}

const mins = (s?: number) => { const n = Math.max(0, s ?? 0); return n < 60 ? `${n} sec` : `${Math.ceil(n / 60)} min` }
const Dt = ({ k, v }: { k: string; v: string }) => (<div><dt className="text-muted">{k}</dt><dd className="break-words">{v}</dd></div>)
