import { ShieldAlert, ShieldCheck } from 'lucide-react'
import QRCode from 'qrcode'
import { useEffect, useState } from 'react'
import { toast } from 'sonner'
import { Card, ErrorState, LoadingState } from '@/components/common/StateViews'
import { useApiQuery } from '@/hooks/useApiQuery'
import { toApiError } from '@/services/api/client'
import { authService } from '@/services/auth/authService'
import { FormModal } from '@/pages/users/FormModal'
import { restoreSession } from '@/store/authSlice'
import { useAppDispatch, useAppSelector } from '@/store'

const field = 'mt-1 w-full max-w-xs rounded-md border border-border bg-background px-3 py-2 text-sm outline-none focus:border-primary'
const str = (v: string | string[]) => (Array.isArray(v) ? v.join(',') : v)

export default function SecurityPage() {
  const dispatch = useAppDispatch()
  const admin = useAppSelector((s) => s.auth.admin)
  const { state, refetch } = useApiQuery(() => authService.mfaStatus(), [])
  const [setup, setSetup] = useState<{ secret: string; otpauthUri: string } | null>(null)
  const [qr, setQr] = useState('')
  const [code, setCode] = useState('')
  const [busy, setBusy] = useState(false)
  const [codes, setCodes] = useState<string[] | null>(null)
  const [modal, setModal] = useState<'disable' | 'regen' | null>(null)

  useEffect(() => { if (setup) QRCode.toDataURL(setup.otpauthUri, { margin: 1, width: 192 }).then(setQr).catch(() => setQr('')) }, [setup])
  const refreshProfile = () => { refetch(); dispatch(restoreSession()) } // updates the "setup required" flag everywhere

  if (state.status === 'loading') return <LoadingState />
  if (state.status === 'error') return <ErrorState error={state.error} onRetry={refetch} />
  const s = state.data

  const start = async () => { try { setSetup(await authService.mfaSetup()); setCode('') } catch (e) { toast.error(toApiError(e).message) } }
  const enable = async () => {
    setBusy(true)
    try { const r = await authService.mfaEnable(code.trim()); setCodes(r.recoveryCodes); setSetup(null); setQr(''); toast.success('Two-factor is on'); refreshProfile() }
    catch (e) { toast.error(toApiError(e).message) } finally { setBusy(false) }
  }
  const btn = 'rounded-md border border-border px-3 py-1.5 text-sm hover:bg-surface-muted'

  return (
    <div className="max-w-2xl space-y-4">
      <h1 className="text-xl font-semibold">Account security</h1>
      <p className="text-sm text-muted">{admin?.name} · {admin?.email}</p>

      {s.requiredForYou && !s.enabled && (
        <div role="alert" className="flex gap-3 rounded-lg border border-warning/50 bg-warning/10 p-3 text-sm"><ShieldAlert className="mt-0.5 size-4 shrink-0 text-warning" />
          <p><b>Two-factor is required for your role.</b> Set it up below to keep using the admin panel. Until then, everything else is locked.</p></div>)}

      {codes && (
        <Card className="space-y-3 border-success/40 p-4">
          <h2 className="font-medium">Save your recovery codes</h2>
          <p className="text-sm text-muted">Each code works once if you lose your phone. They are shown <b>only now</b>. Store them somewhere safe, like a password manager.</p>
          <ul className="grid grid-cols-2 gap-2 font-mono text-sm sm:grid-cols-4">{codes.map((c) => <li key={c} className="rounded-md bg-surface-muted px-2 py-1.5 text-center">{c}</li>)}</ul>
          <div className="flex gap-2"><button className={btn} onClick={() => navigator.clipboard?.writeText(codes.join('\n')).then(() => toast.success('Copied'))}>Copy all</button>
            <button className={btn} onClick={() => setCodes(null)}>I have saved them</button></div>
        </Card>)}

      <Card className="p-4">
        <div className="flex items-center gap-2"><ShieldCheck className={`size-5 ${s.enabled ? 'text-success' : 'text-muted'}`} /><h2 className="font-medium">Two-factor authentication</h2>
          <span className={`rounded-full border px-2 py-0.5 text-xs ${s.enabled ? 'border-success/40 text-success' : 'border-border text-muted'}`}>{s.enabled ? 'On' : 'Off'}</span></div>
        <p className="mt-1 text-sm text-muted">After your password, sign-in also asks for a 6-digit code from an authenticator app (Google Authenticator, Microsoft Authenticator, Authy, 1Password…).</p>

        {!s.enabled && !setup && <button className="mt-3 rounded-md bg-primary px-3 py-1.5 text-sm font-medium text-primary-foreground" onClick={start}>Set up two-factor</button>}

        {setup && (
          <div className="mt-4 space-y-3 text-sm">
            <p><b>1.</b> Scan this with your authenticator app.</p>
            {qr ? <img src={qr} alt="QR code to add this account to your authenticator app" width={192} height={192} className="rounded-md border border-border bg-white p-1" /> : <LoadingState label="Making QR code…" />}
            <p className="text-muted">Can&apos;t scan? Enter this key by hand: <code className="select-all break-all rounded bg-surface-muted px-1.5 py-0.5 font-mono text-foreground">{setup.secret}</code></p>
            <label className="block"><b>2.</b> Type the 6-digit code it shows to confirm.
              <input value={code} onChange={(e) => setCode(e.target.value)} inputMode="numeric" autoComplete="one-time-code" maxLength={6} className={field} /></label>
            <div className="flex gap-2"><button disabled={busy || code.trim().length !== 6} onClick={enable} className="rounded-md bg-primary px-3 py-1.5 font-medium text-primary-foreground disabled:opacity-50">Turn on</button>
              <button className={btn} onClick={() => { setSetup(null); setQr('') }}>Cancel</button></div>
          </div>)}

        {s.enabled && (
          <div className="mt-3 space-y-2 text-sm">
            <p>Recovery codes left: <b className={s.recoveryCodesLeft <= 2 ? 'text-warning' : ''}>{s.recoveryCodesLeft}</b></p>
            <div className="flex flex-wrap gap-2"><button className={btn} onClick={() => setModal('regen')}>Make new recovery codes</button>
              {!s.requiredForYou && <button className={`${btn} text-danger`} onClick={() => setModal('disable')}>Turn off</button>}</div>
            {s.requiredForYou && <p className="text-xs text-muted">Your role requires two-factor, so it can&apos;t be turned off. If you lose your phone, another administrator can reset it for you.</p>}
          </div>)}
      </Card>

      {modal === 'regen' && <FormModal title="Make new recovery codes" description="Your old codes stop working. Enter a current code from your authenticator app to confirm." fields={[{ name: 'code', label: '6-digit code', kind: 'text', required: true }]} confirmLabel="Make new codes" onClose={() => setModal(null)}
        onSubmit={async (v) => { try { setCodes((await authService.mfaRecoveryCodes(str(v.code).trim())).recoveryCodes); refreshProfile() } catch (e) { throw new Error(toApiError(e).message) } }} />}
      {modal === 'disable' && <FormModal title="Turn off two-factor" description="You will need your password and a current code. Your account will be protected by the password alone." destructive
        fields={[{ name: 'password', label: 'Password', kind: 'password', required: true }, { name: 'code', label: '6-digit code or recovery code', kind: 'text', required: true }]} confirmLabel="Turn off" onClose={() => setModal(null)}
        onSubmit={async (v) => { try { await authService.mfaDisable(str(v.password), str(v.code).trim()); toast.success('Two-factor is off'); refreshProfile() } catch (e) { throw new Error(toApiError(e).message) } }} />}
    </div>
  )
}
