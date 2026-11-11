import { useAppSelector } from '@/store'

/** UI-only convenience. The backend enforces every permission independently. */
export function usePermission() {
  const admin = useAppSelector((s) => s.auth.admin)
  return {
    has: (p: string) => !!admin && (admin.role === 'SUPER_ADMIN' || admin.permissions.includes(p)),
  }
}
