import { useMemo, useState } from 'react'
import { Modal } from '@/components/common/Modal'

export interface Field {
  name: string; label: string; kind: 'text' | 'textarea' | 'select' | 'checks' | 'date' | 'password'
  options?: { value: string; label: string }[]; required?: boolean; min?: number; help?: string; optionalNote?: boolean
}
type Values = Record<string, string | string[]>

/** Config-driven moderation form. Fields marked required are validated client-side; the backend validates again. */
export function FormModal({ title, description, fields, confirmLabel, destructive, initial, onClose, onSubmit }: {
  initial?: Record<string, string>; title: string; description?: React.ReactNode; fields: Field[]; confirmLabel: string; destructive?: boolean
  onClose: () => void; onSubmit: (v: Values, idempotencyKey: string) => Promise<void>
}) {
  const key = useMemo(() => crypto.randomUUID(), [])
  const [v, setV] = useState<Values>(() => Object.fromEntries(fields.map((f) => [f.name, initial?.[f.name] ?? (f.kind === 'checks' ? [] : f.kind === 'select' ? f.options?.[0]?.value ?? '' : '')])))
  const [errs, setErrs] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [fail, setFail] = useState<string | null>(null)
  const input = 'mt-1 w-full rounded-md border border-border bg-background px-3 py-2 text-sm outline-none focus:border-primary'

  const submit = async (e: React.FormEvent) => {
    e.preventDefault()
    const next: Record<string, string> = {}
    for (const f of fields) {
      const val = v[f.name]
      const empty = Array.isArray(val) ? val.length === 0 : !String(val).trim()
      if (f.required && empty) next[f.name] = 'Required'
      else if (f.min && !Array.isArray(val) && String(val).trim().length > 0 && String(val).trim().length < f.min) next[f.name] = `At least ${f.min} characters`
    }
    setErrs(next)
    if (Object.keys(next).length) return
    setBusy(true); setFail(null)
    try { await onSubmit(v, key); onClose() } catch (er) { setFail(er instanceof Error ? er.message : 'Failed'); setBusy(false) }
  }

  return (
    <Modal title={title} onClose={onClose}>
      <form noValidate onSubmit={submit} className="space-y-3">
        {description && <div className="text-sm text-muted">{description}</div>}
        {fields.map((f) => (
          <div key={f.name} className="text-sm">
            <label className="block" htmlFor={`f-${f.name}`}>{f.label}{!f.required && <span className="text-muted"> (optional)</span>}</label>
            {f.kind === 'textarea' && <textarea id={`f-${f.name}`} rows={3} className={input} value={v[f.name] as string} onChange={(e) => setV({ ...v, [f.name]: e.target.value })} />}
            {f.kind === 'text' && <input id={`f-${f.name}`} className={input} value={v[f.name] as string} onChange={(e) => setV({ ...v, [f.name]: e.target.value })} autoComplete="off" />}
            {f.kind === 'password' && <input id={`f-${f.name}`} type="password" autoComplete="new-password" className={input} value={v[f.name] as string} onChange={(e) => setV({ ...v, [f.name]: e.target.value })} />}
            {f.kind === 'date' && <input id={`f-${f.name}`} type="date" className={input} value={v[f.name] as string} onChange={(e) => setV({ ...v, [f.name]: e.target.value })} />}
            {f.kind === 'select' && <select id={`f-${f.name}`} className={input} value={v[f.name] as string} onChange={(e) => setV({ ...v, [f.name]: e.target.value })}>{f.options?.map((o) => <option key={o.value} value={o.value}>{o.label}</option>)}</select>}
            {f.kind === 'checks' && (
              <div className="mt-1 space-y-1">{f.options?.map((o) => (
                <label key={o.value} className="flex items-center gap-2"><input type="checkbox" checked={(v[f.name] as string[]).includes(o.value)}
                  onChange={(e) => setV({ ...v, [f.name]: e.target.checked ? [...(v[f.name] as string[]), o.value] : (v[f.name] as string[]).filter((x) => x !== o.value) })} />{o.label}</label>))}</div>)}
            {f.help && <p className="text-xs text-muted">{f.help}</p>}
            {errs[f.name] && <p className="text-xs text-danger">{errs[f.name]}</p>}
          </div>
        ))}
        {fail && <p role="alert" className="text-sm text-danger">{fail}</p>}
        <div className="flex justify-end gap-2 pt-1">
          <button type="button" onClick={onClose} className="rounded-md border border-border px-3 py-1.5 text-sm">Cancel</button>
          <button disabled={busy} className={`rounded-md px-3 py-1.5 text-sm font-medium disabled:opacity-60 ${destructive ? 'bg-danger text-white' : 'bg-primary text-primary-foreground'}`}>{confirmLabel}</button>
        </div>
      </form>
    </Modal>
  )
}
