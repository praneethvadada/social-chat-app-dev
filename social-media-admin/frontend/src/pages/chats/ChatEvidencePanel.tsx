import { LockKeyhole } from 'lucide-react'
import { useEffect, useState } from 'react'
import { toast } from 'sonner'
import { Card } from '@/components/common/StateViews'
import { usePermission } from '@/hooks/usePermission'
import { label, when } from '@/lib/format'
import { toApiError } from '@/services/api/client'
import { chatService } from '@/services/chats/chatService'
import type { ChatEvidence } from '@/types/chats'
import type { ReportRow } from '@/types/reports'
import { FormModal } from '@/pages/users/FormModal'

/**
 * Private chat evidence. Nothing is fetched until the reviewer states a reason (audited server-side). The content lives only
 * in this component's state: it is dropped when the panel unmounts, the reviewer hides it, or after 5 minutes.
 */
export default function ChatEvidencePanel({ report, onChanged }: { report: ReportRow; onChanged: () => void }) {
  const { has } = usePermission()
  const [ask, setAsk] = useState<null | 'open' | 'remove' | 'restore'>(null)
  const [ev, setEv] = useState<ChatEvidence | null>(null)

  useEffect(() => {
    if (!ev) return
    const t = setTimeout(() => { setEv(null); toast.info('Private evidence hidden after 5 minutes') }, 5 * 60_000)
    return () => clearTimeout(t)
  }, [ev])

  if (!has('chats.evidence.view')) {
    return (
      <Card className="p-4 text-sm"><h2 className="mb-1 flex items-center gap-1.5 font-medium text-muted"><LockKeyhole className="size-4" />Private chat evidence</h2>
        <p className="text-muted">Your role is not authorized to open private chat evidence. Escalate this report to a senior reviewer.</p></Card>
    )
  }

  const who = (id: number) => (id === report.reportedUserId ? `@${report.reportedUsername ?? report.reportedUserId} (reported)` : id === report.reporterId ? `@${report.reporterUsername ?? id} (reporter)` : `user #${id}`)
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted'

  return (
    <Card className="p-4">
      <div className="mb-2 flex items-center justify-between"><h2 className="flex items-center gap-1.5 text-sm font-medium text-muted"><LockKeyhole className="size-4" />Private chat evidence</h2>
        {ev && <button className="text-xs text-primary" onClick={() => setEv(null)}>Hide</button>}</div>
      {!ev ? (
        <div className="text-sm"><p className="mb-2 text-muted">Opening this records who, when and why in the audit log. You will see only the reported message and a few messages before it, as captured when it was reported.</p>
          <button className={btn} onClick={() => setAsk('open')}>Open private evidence…</button></div>
      ) : (
        <div className="space-y-3 text-sm">
          <div className="text-xs text-muted">{label(ev.conversation.type)} chat{ev.conversation.name ? ` · ${ev.conversation.name}` : ''}</div>
          {ev.removedByModeration && <p className="rounded-md bg-warning/10 p-2 text-xs text-warning">This message has been removed by moderation; the text below is the preserved snapshot.</p>}
          {ev.context.length > 0 && (<div><div className="mb-1 text-xs font-medium text-muted">Messages before</div>
            <ul className="space-y-1">{ev.context.map((m) => (<li key={m.id} className="rounded-md bg-surface-muted p-2"><div className="text-xs text-muted">{who(m.senderId)} · {when(m.createdAt)}</div><div className="whitespace-pre-wrap">{m.content}</div></li>))}</ul></div>)}
          <div><div className="mb-1 text-xs font-medium text-danger">Reported message</div>
            <div className="rounded-md border border-danger/40 bg-danger/5 p-2"><div className="text-xs text-muted">{who(ev.message.senderId)} · {when(ev.message.createdAt)}</div>
              <div className="whitespace-pre-wrap">{ev.message.content || <i className="text-muted">(no text)</i>}</div>
              {ev.message.mediaUrl && <div className="mt-1 break-all text-xs text-muted">Attachment: {ev.message.mediaName || ev.message.mediaType} — {ev.message.mediaUrl}</div>}</div></div>
          {ev.members.length > 0 && <div className="text-xs text-muted">Members at the time: {ev.members.map((m) => `#${m.userId} ${label(m.role)}`).join(' · ')}</div>}
          <div className="flex gap-2 pt-1">
            <button className={`${btn} border-danger/50 text-danger`} disabled={ev.removedByModeration} onClick={() => setAsk('remove')}>Remove message</button>
            <button className={btn} disabled={!ev.removedByModeration} onClick={() => setAsk('restore')}>Restore message</button>
          </div>
        </div>
      )}

      {ask === 'open' && (
        <FormModal title="Open private chat evidence" confirmLabel="Open evidence" onClose={() => setAsk(null)}
          description="You are about to view private messages. State why; this is recorded in the audit log with your name and the report."
          fields={[{ name: 'reason', label: 'Reason for access', kind: 'textarea', required: true, min: 3 }]}
          onSubmit={async (v) => { try { setEv(await chatService.evidence(report.id, String(v.reason).trim())) } catch (e) { throw new Error(toApiError(e).message) } }} />)}
      {ask === 'remove' && ev && (
        <FormModal title="Remove message" confirmLabel="Remove message" destructive onClose={() => setAsk(null)}
          description="The message disappears for everyone in the conversation (they are updated live). The original text is preserved as evidence and can be restored."
          fields={[{ name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }]}
          onSubmit={async (v, k) => { try { const r = await chatService.moderate('remove', ev.message.id, { reportId: report.id, reason: String(v.reason) }, k); toast[r.enforcement === 'APPLIED' ? 'success' : 'warning'](r.enforcement === 'APPLIED' ? 'Message removed' : 'Removal queued; it will be applied automatically'); setEv({ ...ev, removedByModeration: true }); onChanged() } catch (e) { throw new Error(toApiError(e).message) } }} />)}
      {ask === 'restore' && ev && (
        <FormModal title="Restore message" confirmLabel="Restore message" onClose={() => setAsk(null)}
          fields={[{ name: 'reason', label: 'Reason (recorded in the audit log)', kind: 'textarea', required: true, min: 3 }]}
          onSubmit={async (v, k) => { try { await chatService.moderate('restore', ev.message.id, { reportId: report.id, reason: String(v.reason) }, k); toast.success('Message restored'); setEv({ ...ev, removedByModeration: false }); onChanged() } catch (e) { throw new Error(toApiError(e).message) } }} />)}
    </Card>
  )
}
