import { Link } from 'react-router-dom'
import { label } from '@/lib/format'

const ROUTES: Record<string, string> = { USER: '/users', POST: '/posts', COMMENT: '/comments', STORY: '/stories', GROUP: '/groups' }

/** Links to the owning module's page. Messages have no page: private content is only reachable through a report's audited evidence. */
export function TargetLink({ type, id }: { type: string; id: string }) {
  const base = ROUTES[type]
  return base ? <Link className="text-primary hover:underline" to={`${base}/${id}`}>{label(type)} #{id}</Link> : <span>{label(type)} #{id}</span>
}
