import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { LoadingState } from '@/components/common/StateViews'
import { usePermission } from '@/hooks/usePermission'
import { useAppSelector } from '@/store'

/** Client-side convenience only. Every API call is authorised again by the backend. */
export function RequireAuth() {
  const status = useAppSelector((s) => s.auth.status)
  const loc = useLocation()
  if (status === 'booting') return <LoadingState label="Restoring session…" />
  if (status === 'anonymous') return <Navigate to="/login" replace state={{ from: loc.pathname }} />
  return <Outlet />
}

export function RequirePermission({ permission, children }: { permission: string; children: React.ReactNode }) {
  const { has } = usePermission()
  return has(permission) ? <>{children}</> : (
    <div role="alert" className="py-16 text-center"><p className="font-medium">Access denied</p><p className="text-sm text-muted">Your role does not include this area.</p></div>
  )
}
