import { NavLink } from 'react-router-dom'
import { NAV_ITEMS } from '@/constants/navigation'
import { usePermission } from '@/hooks/usePermission'
import { cn } from '@/lib/utils'

export function Sidebar({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { has } = usePermission()
  return (
    <>
      {open && <div className="fixed inset-0 z-30 bg-black/40 lg:hidden" onClick={onClose} aria-hidden />}
      <aside className={cn('fixed inset-y-0 left-0 z-40 w-60 shrink-0 overflow-y-auto border-r border-border bg-surface p-3 transition-transform lg:static lg:translate-x-0', open ? 'translate-x-0' : '-translate-x-full')}>
        <div className="mb-4 px-2 text-sm font-semibold tracking-tight">Trust &amp; Safety</div>
        <nav aria-label="Primary" className="space-y-0.5">
          {NAV_ITEMS.filter((i) => has(i.permission)).map(({ label, path, icon: Icon }) => (
            <NavLink key={path} to={path} end={path === '/'} onClick={onClose}
              className={({ isActive }) => cn('flex items-center gap-2.5 rounded-md px-2.5 py-2 text-sm', isActive ? 'bg-primary/10 font-medium text-primary' : 'text-muted hover:bg-surface-muted hover:text-foreground')}>
              <Icon className="size-4" />{label}
            </NavLink>
          ))}
        </nav>
      </aside>
    </>
  )
}
