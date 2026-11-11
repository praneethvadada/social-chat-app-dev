import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { Navigate, useLocation } from 'react-router-dom'
import { z } from 'zod'
import { useAppDispatch, useAppSelector } from '@/store'
import { cancelMfa, login, verifyMfa } from '@/store/authSlice'

const loginSchema = z.object({ identifier: z.string().trim().min(1, 'Enter your email or username').max(100), password: z.string().min(1, 'Enter your password').max(200) })
const mfaSchema = z.object({ code: z.string().trim().regex(/^(\d{6}|[A-Za-z0-9]{4}-?[A-Za-z0-9]{4})$/, 'Enter the 6-digit code, or a recovery code like ABCD-EFGH') })
const field = 'mt-1 w-full rounded-md border border-border bg-background px-3 py-2 text-sm outline-none focus:border-primary'

export default function LoginPage() {
  const dispatch = useAppDispatch()
  const { status, error, mfaChallengeToken } = useAppSelector((s) => s.auth)
  const from = (useLocation().state as { from?: string } | null)?.from ?? '/'
  const lf = useForm({ resolver: zodResolver(loginSchema) })
  const mf = useForm({ resolver: zodResolver(mfaSchema) })

  if (status === 'authenticated') return <Navigate to={from} replace />
  return (
    <div className="grid min-h-screen place-items-center p-4">
      <div className="w-full max-w-sm rounded-xl border border-border bg-surface p-6">
        <h1 className="text-lg font-semibold">Admin sign in</h1>
        <p className="mb-4 text-sm text-muted">Authorized moderation staff only. Mobile app accounts cannot sign in here.</p>
        {error && <p role="alert" className="mb-3 rounded-md border border-danger/40 bg-danger/10 px-3 py-2 text-sm text-danger">{error}</p>}
        {!mfaChallengeToken ? (
          <form noValidate onSubmit={lf.handleSubmit((v) => dispatch(login(v)))}>
            <label className="block text-sm">Email or username
              <input {...lf.register('identifier')} autoComplete="username" className={field} />
              <span className="text-xs text-danger">{lf.formState.errors.identifier?.message}</span></label>
            <label className="mt-3 block text-sm">Password
              <input type="password" {...lf.register('password')} autoComplete="current-password" className={field} />
              <span className="text-xs text-danger">{lf.formState.errors.password?.message}</span></label>
            <button disabled={lf.formState.isSubmitting} className="mt-4 w-full rounded-md bg-primary px-3 py-2 text-sm font-medium text-primary-foreground disabled:opacity-60">Sign in</button>
          </form>
        ) : (
          <form noValidate onSubmit={mf.handleSubmit((v) => dispatch(verifyMfa({ token: mfaChallengeToken, code: v.code })))}>
            <label className="block text-sm">Verification code
              <p className="text-xs text-muted">Open your authenticator app and enter the 6-digit code, or use one of your recovery codes.</p>
              <input autoComplete="one-time-code" {...mf.register('code')} className={field} />
              <span className="text-xs text-danger">{mf.formState.errors.code?.message}</span></label>
            <button className="mt-4 w-full rounded-md bg-primary px-3 py-2 text-sm font-medium text-primary-foreground">Verify</button>
            <button type="button" onClick={() => dispatch(cancelMfa())} className="mt-2 w-full text-sm text-muted">Back</button>
          </form>
        )}
      </div>
    </div>
  )
}
