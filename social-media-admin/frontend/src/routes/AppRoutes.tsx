import { Link, Route, Routes } from 'react-router-dom'
import { NAV_ITEMS } from '@/constants/navigation'
import AdminLayout from '@/layouts/AdminLayout'
import LoginPage from '@/pages/auth/LoginPage'
import DashboardPage from '@/pages/dashboard/DashboardPage'
import AppealDetailPage from '@/pages/appeals/AppealDetailPage'
import AppealsPage from '@/pages/appeals/AppealsPage'
import PolicyDetailPage from '@/pages/policies/PolicyDetailPage'
import PoliciesPage from '@/pages/policies/PoliciesPage'
import ActionDetailPage from '@/pages/actions/ActionDetailPage'
import ActionsPage from '@/pages/actions/ActionsPage'
import NotificationsPage from '@/pages/notifications/NotificationsPage'
import SettingsPage from '@/pages/settings/SettingsPage'
import SearchPage from '@/pages/search/SearchPage'
import AdminsPage from '@/pages/admins/AdminsPage'
import AuditLogsPage from '@/pages/audit/AuditLogsPage'
import SecurityPage from '@/pages/security/SecurityPage'
import GroupDetailPage from '@/pages/groups/GroupDetailPage'
import GroupsPage from '@/pages/groups/GroupsPage'
import ChatsPage from '@/pages/chats/ChatsPage'
import ContentDetailPage from '@/pages/content/ContentDetailPage'
import ContentListPage from '@/pages/content/ContentListPage'
import UserDetailPage from '@/pages/users/UserDetailPage'
import UsersPage from '@/pages/users/UsersPage'
import ReportDetailPage from '@/pages/reports/ReportDetailPage'
import ReportsPage from '@/pages/reports/ReportsPage'
import ModulePending from '@/pages/placeholder/ModulePending'
import { RequireAuth, RequirePermission } from './guards'

export default function AppRoutes() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route element={<RequireAuth />}>
        <Route element={<AdminLayout />}>
          <Route index element={<RequirePermission permission="dashboard.view"><DashboardPage /></RequirePermission>} />
          {NAV_ITEMS.filter((i) => i.path !== '/' && i.path !== '/reports' && i.path !== '/users' && i.path !== '/posts' && i.path !== '/comments' && i.path !== '/chats' && i.path !== '/groups' && i.path !== '/stories' && i.path !== '/appeals' && i.path !== '/policies' && i.path !== '/moderation' && i.path !== '/notifications' && i.path !== '/settings' && i.path !== '/administrators' && i.path !== '/audit-logs').map((i) => (
            <Route key={i.path} path={`${i.path}/*`} element={<RequirePermission permission={i.permission}><ModulePending title={i.label} phase={i.phase} /></RequirePermission>} />
          ))}
          <Route path="reports" element={<RequirePermission permission="reports.view"><ReportsPage /></RequirePermission>} />
          <Route path="reports/:id" element={<RequirePermission permission="reports.view"><ReportDetailPage /></RequirePermission>} />
          <Route path="users" element={<RequirePermission permission="users.view"><UsersPage /></RequirePermission>} />
          <Route path="users/:id" element={<RequirePermission permission="users.view"><UserDetailPage /></RequirePermission>} />
          <Route path="posts" element={<RequirePermission permission="posts.moderate"><ContentListPage kind="posts" /></RequirePermission>} />
          <Route path="posts/:id" element={<RequirePermission permission="posts.moderate"><ContentDetailPage kind="posts" /></RequirePermission>} />
          <Route path="comments" element={<RequirePermission permission="comments.moderate"><ContentListPage kind="comments" /></RequirePermission>} />
          <Route path="comments/:id" element={<RequirePermission permission="comments.moderate"><ContentDetailPage kind="comments" /></RequirePermission>} />
          <Route path="chats" element={<RequirePermission permission="reports.view"><ChatsPage /></RequirePermission>} />
          <Route path="appeals" element={<RequirePermission permission="appeals.review"><AppealsPage /></RequirePermission>} />
          <Route path="appeals/:id" element={<RequirePermission permission="appeals.review"><AppealDetailPage /></RequirePermission>} />
          <Route path="policies" element={<RequirePermission permission="policies.manage"><PoliciesPage /></RequirePermission>} />
          <Route path="policies/:id" element={<RequirePermission permission="policies.manage"><PolicyDetailPage /></RequirePermission>} />
          <Route path="moderation" element={<RequirePermission permission="reports.view"><ActionsPage /></RequirePermission>} />
          <Route path="moderation/:id" element={<RequirePermission permission="reports.view"><ActionDetailPage /></RequirePermission>} />
          <Route path="notifications" element={<RequirePermission permission="dashboard.view"><NotificationsPage /></RequirePermission>} />
          <Route path="settings" element={<RequirePermission permission="settings.manage"><SettingsPage /></RequirePermission>} />
          <Route path="security" element={<SecurityPage />} />
          <Route path="search" element={<SearchPage />} />
          <Route path="administrators" element={<RequirePermission permission="admins.manage"><AdminsPage /></RequirePermission>} />
          <Route path="audit-logs" element={<RequirePermission permission="audit.view"><AuditLogsPage /></RequirePermission>} />
          <Route path="groups" element={<RequirePermission permission="groups.moderate"><GroupsPage /></RequirePermission>} />
          <Route path="groups/:id" element={<RequirePermission permission="groups.moderate"><GroupDetailPage /></RequirePermission>} />
          <Route path="stories" element={<RequirePermission permission="stories.moderate"><ContentListPage kind="stories" /></RequirePermission>} />
          <Route path="stories/:id" element={<RequirePermission permission="stories.moderate"><ContentDetailPage kind="stories" /></RequirePermission>} />
          <Route path="*" element={<div className="py-16 text-center"><p className="font-medium">Page not found</p><p className="mt-1 text-sm text-muted">That address doesn&apos;t exist in the admin panel.</p><Link to="/" className="mt-3 inline-block text-sm text-primary hover:underline">Go to the dashboard</Link></div>} />
        </Route>
      </Route>
    </Routes>
  )
}
