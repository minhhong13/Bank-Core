import type { UserRole, UserSession } from '../../types/bank'
export interface AuthService {
  signIn(username: string, password: string): Promise<UserSession>
  validateSession(actor: UserSession): Promise<UserSession>
  changePassword(actor: UserSession, oldPassword: string, newPassword: string): Promise<UserSession>
  signOut?(actor: UserSession): Promise<void>
  assertActor(actor: UserSession, roles?: UserRole[]): UserSession
}
