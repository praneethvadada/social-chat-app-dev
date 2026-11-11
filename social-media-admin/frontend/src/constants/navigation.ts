import { Bell, FileWarning, Gavel, LayoutDashboard, MessageSquareWarning, MessagesSquare, ScrollText, Settings, ShieldCheck, Scale, Users, Image, MessageCircle, UsersRound, CircleDot, type LucideIcon } from 'lucide-react'
import { PERMISSIONS } from './permissions'

export interface NavItem { label: string; path: string; icon: LucideIcon; permission: string; phase: string }

export const NAV_ITEMS: NavItem[] = [
  { label: 'Dashboard', path: '/', icon: LayoutDashboard, permission: PERMISSIONS.DASHBOARD_VIEW, phase: '2' },
  { label: 'Reports', path: '/reports', icon: FileWarning, permission: PERMISSIONS.REPORTS_VIEW, phase: '3' },
  { label: 'Users', path: '/users', icon: Users, permission: PERMISSIONS.USERS_VIEW, phase: '4' },
  { label: 'Posts', path: '/posts', icon: Image, permission: PERMISSIONS.POSTS_MODERATE, phase: '5' },
  { label: 'Comments', path: '/comments', icon: MessageCircle, permission: PERMISSIONS.COMMENTS_MODERATE, phase: '5' },
  { label: 'Chat Moderation', path: '/chats', icon: MessageSquareWarning, permission: PERMISSIONS.REPORTS_VIEW, phase: '5' },
  { label: 'Groups', path: '/groups', icon: UsersRound, permission: PERMISSIONS.GROUPS_MODERATE, phase: '5' },
  { label: 'Stories', path: '/stories', icon: CircleDot, permission: PERMISSIONS.STORIES_MODERATE, phase: '5' },
  { label: 'Moderation Actions', path: '/moderation', icon: Gavel, permission: PERMISSIONS.REPORTS_VIEW, phase: '6' },
  { label: 'Appeals', path: '/appeals', icon: Scale, permission: PERMISSIONS.APPEALS_REVIEW, phase: '6' },
  { label: 'Moderation Policies', path: '/policies', icon: ShieldCheck, permission: PERMISSIONS.POLICIES_MANAGE, phase: '6' },
  { label: 'Administrators', path: '/administrators', icon: MessagesSquare, permission: PERMISSIONS.ADMINS_MANAGE, phase: '6' },
  { label: 'Audit Logs', path: '/audit-logs', icon: ScrollText, permission: PERMISSIONS.AUDIT_VIEW, phase: '6' },
  { label: 'Notifications', path: '/notifications', icon: Bell, permission: PERMISSIONS.DASHBOARD_VIEW, phase: '2' },
  { label: 'Settings', path: '/settings', icon: Settings, permission: PERMISSIONS.SETTINGS_MANAGE, phase: '8' },
]
