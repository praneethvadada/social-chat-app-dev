import { Bell } from 'lucide-react'
import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { notificationService } from '@/services/notifications/notificationService'

/** Unread badge, refreshed every minute and whenever the notifications page changes something. */
export function NotificationBell() {
  const [count, setCount] = useState(0)
  useEffect(() => {
    let alive = true
    const load = () => notificationService.unreadCount().then((n) => { if (alive) setCount(n) }).catch(() => undefined)
    load()
    const t = setInterval(load, 60_000)
    window.addEventListener('notifications-changed', load)
    return () => { alive = false; clearInterval(t); window.removeEventListener('notifications-changed', load) }
  }, [])
  return (
    <Link to="/notifications" aria-label={count > 0 ? `Notifications, ${count} unread` : 'Notifications'} className="relative rounded-md p-2 text-muted hover:bg-surface-muted hover:text-foreground">
      <Bell className="size-4" />
      {count > 0 && <span className="absolute right-0.5 top-0.5 flex min-w-4 items-center justify-center rounded-full bg-danger px-1 text-[10px] font-semibold leading-4 text-white">{count > 99 ? '99+' : count}</span>}
    </Link>
  )
}
