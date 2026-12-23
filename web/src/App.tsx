import { lazy, Suspense, useEffect } from 'react'
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { BankDataProvider } from './hooks/useBankData'
import { AuthProvider, useAuth } from './hooks/useAuth'
import { AppShell } from './layouts/AppShell'
import { LoginPage } from './pages/LoginPage'
import { LoadingBlock } from './components/ui'
import { readOnlyReportsEnabled } from './services/readOnly/config'
import type { PropsWithChildren } from 'react'
import type { UserRole } from './types/bank'
import { bankService, dataSource } from './services/serviceFactory'
import { canAccessAdminWorkspace, canManageUsers, type AdminWorkspace } from './constants/adminWorkspaces'

const DashboardPage = lazy(() => import('./pages/DashboardPage').then((module) => ({ default: module.DashboardPage })))
const CustomersPage = lazy(() => import('./pages/CustomersPage').then((module) => ({ default: module.CustomersPage })))
const AccountsPage = lazy(() => import('./pages/AccountsPage').then((module) => ({ default: module.AccountsPage })))
const CashFlowPage = lazy(() => import('./pages/CashFlowPage').then((module) => ({ default: module.CashFlowPage })))
const TransferPage = lazy(() => import('./pages/TransferPage').then((module) => ({ default: module.TransferPage })))
const TransactionsPage = lazy(() => import('./pages/TransactionsPage').then((module) => ({ default: module.TransactionsPage })))
const ReportsPage = lazy(() => import('./pages/ReportsPage').then((module) => ({ default: module.ReportsPage })))
const DailySummaryPage = lazy(() => import('./pages/DailySummaryPage').then((module) => ({ default: module.DailySummaryPage })))
const ChangePasswordPage = lazy(() => import('./pages/ChangePasswordPage').then((module) => ({ default: module.ChangePasswordPage })))
const AuditPage = lazy(() => import('./pages/AuditPage').then((module) => ({ default: module.AuditPage })))
const ReconciliationPage = lazy(() => import('./pages/ReconciliationPage').then((module) => ({ default: module.ReconciliationPage })))
const AdminUsersPage = lazy(() => import('./pages/AdminUsersPage').then((module) => ({ default: module.AdminUsersPage })))
const AdminSettingsPage = lazy(() => import('./pages/AdminSettingsPage').then((module) => ({ default: module.AdminSettingsPage })))
const EodPage = lazy(() => import('./pages/EodPage').then((module) => ({ default: module.EodPage })))
const ReadOnlyReportsPage = lazy(() => import('./pages/ReadOnlyReportsPage').then((module) => ({ default: module.ReadOnlyReportsPage })))
const SystemAdminPage = lazy(() => import('./pages/SystemAdminPage').then((module) => ({ default: module.SystemAdminPage })))

function RoleRoute({ roles, workspace, manageUsers, children }: PropsWithChildren<
  { roles: UserRole[]; workspace?: never; manageUsers?: never } | { workspace: AdminWorkspace; roles?: never; manageUsers?: never } | { manageUsers: true; roles?: never; workspace?: never }
>) {
  const { session } = useAuth()
  const { pathname } = useLocation()
  const allowed = Boolean(session && (manageUsers ? canManageUsers(session.role)
    : workspace ? canAccessAdminWorkspace(session.role, workspace, dataSource === 'api') : roles?.includes(session.role)))
  useEffect(() => {
    if (session && !allowed) bankService.system.recordAccess(session, pathname, true)
  }, [session, allowed, pathname])
  return allowed ? children : <Navigate to="/dashboard" replace state={{ accessDenied: true }} />
}

function ProtectedRoutes() {
  const { authenticated } = useAuth()
  if (!authenticated) return <Navigate to="/login" replace />
  const teller: UserRole[] = ['GIAO_DICH_VIEN']
  const auditor: UserRole[] = ['KIEM_TOAN_VIEN']
  return <Routes>
    <Route element={<AppShell />}>
      <Route index element={<Navigate to="/dashboard" replace />} />
      <Route path="dashboard" element={<DashboardPage />} />
      <Route path="password" element={<ChangePasswordPage />} />
      <Route path="customers" element={<RoleRoute roles={teller}><CustomersPage /></RoleRoute>} />
      <Route path="accounts" element={<RoleRoute roles={teller}><AccountsPage /></RoleRoute>} />
      <Route path="deposit" element={<RoleRoute roles={teller}><CashFlowPage kind="deposit" /></RoleRoute>} />
      <Route path="withdraw" element={<RoleRoute roles={teller}><CashFlowPage kind="withdraw" /></RoleRoute>} />
      <Route path="transfer" element={<RoleRoute roles={teller}><TransferPage /></RoleRoute>} />
      <Route path="transactions" element={<RoleRoute roles={teller}><TransactionsPage /></RoleRoute>} />
      <Route path="audit" element={<RoleRoute roles={auditor}><AuditPage /></RoleRoute>} />
      <Route path="reconciliation" element={<RoleRoute roles={auditor}><ReconciliationPage /></RoleRoute>} />
      <Route path="reports" element={<RoleRoute roles={auditor}><ReportsPage /></RoleRoute>} />
      <Route path="daily-summary" element={<RoleRoute roles={auditor}><DailySummaryPage /></RoleRoute>} />
      <Route path="users" element={<RoleRoute manageUsers><AdminUsersPage /></RoleRoute>} />
      <Route path="system" element={<RoleRoute workspace="QUAN_TRI_HE_THONG"><SystemAdminPage /></RoleRoute>} />
      <Route path="settings" element={<RoleRoute workspace="QUAN_TRI_VIEN"><AdminSettingsPage /></RoleRoute>} />
      <Route path="eod" element={<RoleRoute workspace="QUAN_TRI_VIEN"><EodPage /></RoleRoute>} />
      <Route path="*" element={<Navigate to="/dashboard" replace />} />
    </Route>
  </Routes>
}

function AppRoutes() {
  const { initializing } = useAuth()
  if (initializing) return <LoadingBlock />
  if (readOnlyReportsEnabled) return <Suspense fallback={<LoadingBlock />}><Routes>
    <Route path="/read-only" element={<ReadOnlyReportsPage />} />
    <Route path="/read-only/callback" element={<ReadOnlyReportsPage />} />
    <Route path="/read-only/logout-callback" element={<ReadOnlyReportsPage />} />
    <Route path="*" element={<Navigate to="/read-only" replace />} />
  </Routes></Suspense>
  return <Suspense fallback={<LoadingBlock />}><Routes>
    <Route path="/login" element={<LoginPage />} />
    <Route path="/read-only" element={<ReadOnlyReportsPage />} />
    <Route path="/read-only/callback" element={<ReadOnlyReportsPage />} />
      <Route path="/read-only/logout-callback" element={<ReadOnlyReportsPage />} />
    <Route path="/*" element={<ProtectedRoutes />} />
  </Routes></Suspense>
}

export function App() {
  return <BrowserRouter><AuthProvider><BankDataProvider><AppRoutes /></BankDataProvider></AuthProvider></BrowserRouter>
}
