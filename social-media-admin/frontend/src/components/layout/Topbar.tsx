import { LogOut, Menu, Moon, Search, ShieldCheck, Sun } from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { NotificationBell } from './NotificationBell'
import { useAppDispatch, useAppSelector } from '@/store'
import { logout } from '@/store/authSlice'
import { toggleTheme } from '@/store/themeSlice'

export function Topbar({ onMenu }: { onMenu: () => void }) {
  const dispatch = useAppDispatch()
  const navigate = useNavigate()
  const admin = useAppSelector((s) => s.auth.admin)
  const dark = useAppSelector((s) => s.theme.mode) === 'dark'
  const [q, setQ] = useState('')
  const submit = (e: FormEvent) => { e.preventDefault(); if (q.trim()) navigate(`/search?q=${encodeURIComponent(q.trim())}`) }
  const icon = 'rounded-md p-2 text-muted hover:bg-surface-muted hover:text-foreground'
  return (
    <header className="flex h-14 items-center gap-3 border-b border-border bg-surface px-4">
      <button className={`${icon} lg:hidden`} onClick={onMenu} aria-label="Open navigation"><Menu className="size-5" /></button>
      <form onSubmit={submit} role="search" className="relative max-w-md flex-1">
        <Search className="pointer-events-none absolute left-2.5 top-2.5 size-4 text-muted" />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Search users, reports, posts by ID…" aria-label="Global search"
          className="w-full rounded-md border border-border bg-background py-2 pl-8 pr-3 text-sm outline-none focus:border-primary" />
      </form>
      <div className="ml-auto flex items-center gap-1">
        <NotificationBell />
        <Link to="/security" aria-label="Account security" title="Account security" className={`${icon} relative`}><ShieldCheck className="size-4" />{admin && admin.mfaEnabled === false && <span className="absolute right-1 top-1 size-2 rounded-full bg-warning" aria-hidden />}</Link>
        <button className={icon} onClick={() => dispatch(toggleTheme())} aria-label="Toggle theme">{dark ? <Sun className="size-4" /> : <Moon className="size-4" />}</button>
        <div className="mx-2 hidden text-right text-xs leading-tight sm:block">
          <div className="font-medium">{admin?.name}</div><div className="text-muted">{admin?.role.replaceAll('_', ' ')}</div>
        </div>
        <button className={icon} onClick={() => dispatch(logout())} aria-label="Sign out"><LogOut className="size-4" /></button>
      </div>
    </header>
  )
}
