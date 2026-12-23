import type { UserRole } from '../types/bank'

/** Mock roles have separate permissions; the existing API still uses QUAN_TRI. */
export const adminWorkspaces = {
  QUAN_TRI_HE_THONG: { label: 'Quản trị hệ thống', routes: ['/system', '/users'] },
  QUAN_TRI_VIEN: { label: 'Quản trị nghiệp vụ', routes: ['/users', '/settings', '/eod'] },
} as const

export type AdminWorkspace = keyof typeof adminWorkspaces

const adminWorkspaceAccess: Record<UserRole, readonly AdminWorkspace[]> = {
  GIAO_DICH_VIEN: [],
  KIEM_TOAN_VIEN: [],
  QUAN_TRI: ['QUAN_TRI_HE_THONG'],
  QUAN_TRI_HE_THONG: ['QUAN_TRI_HE_THONG'],
  QUAN_TRI_VIEN: ['QUAN_TRI_VIEN'],
}

export function canAccessAdminWorkspace(role: UserRole, workspace: AdminWorkspace, legacyApi = false): boolean {
  if (role === 'QUAN_TRI' && legacyApi) return true
  const workspaces = adminWorkspaceAccess[role]
  return Array.isArray(workspaces) && workspaces.includes(workspace)
}

export function canManageUsers(role: UserRole): boolean {
  return role === 'QUAN_TRI' || role === 'QUAN_TRI_HE_THONG' || role === 'QUAN_TRI_VIEN'
}

export const mockEmployeeRoles: readonly UserRole[] = ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI_HE_THONG', 'QUAN_TRI_VIEN']
export function assignableEmployeeRoles(role: UserRole): readonly UserRole[] {
  if (role === 'QUAN_TRI_HE_THONG') return mockEmployeeRoles
  if (role === 'QUAN_TRI_VIEN') return ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN']
  return []
}

export const roleWorkspaceRoutes: Record<UserRole, string[]> = {
  GIAO_DICH_VIEN: ['/dashboard', '/customers', '/accounts', '/deposit', '/withdraw', '/transfer', '/transactions', '/password'],
  KIEM_TOAN_VIEN: ['/dashboard', '/audit', '/reconciliation', '/reports', '/password'],
  QUAN_TRI: ['/dashboard', '/system', '/users', '/settings', '/eod', '/password'],
  QUAN_TRI_HE_THONG: ['/dashboard', ...adminWorkspaces.QUAN_TRI_HE_THONG.routes, '/password'],
  QUAN_TRI_VIEN: ['/dashboard', ...adminWorkspaces.QUAN_TRI_VIEN.routes, '/password'],
}
