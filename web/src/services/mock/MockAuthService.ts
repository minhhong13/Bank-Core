import type { AuthService } from '../interfaces/AuthService'
import type { UserRole, UserSession } from '../../types/bank'
import { MockStateStore } from './MockStateStore'
import { hashDemoPassword } from './passwordHash'

export class MockAuthService implements AuthService {
  private readonly legacySessions = new WeakMap<UserSession, string>()
  constructor(private readonly store: MockStateStore) {}

  private session(user: MockStateStore['state']['users'][number], mockSessionId: string): UserSession {
    return { userId: user.userId, username: user.username, displayName: user.displayName, role: user.role, branchId: user.branchId, branchName: user.branchName, sessionVersion: user.sessionVersion, mockSessionId }
  }

  private recordFailure(user: MockStateStore['state']['users'][number]) {
    user.failedLoginCount += 1
    if (user.failedLoginCount >= 5) user.lockedUntil = new Date(Date.now() + 15 * 60_000).toISOString()
    this.store.persist()
  }

  async signIn(username: string, password: string) {
    this.store.requireAvailable()
    const user = this.store.state.users.find((item) => item.username.toLowerCase() === username.trim().toLowerCase())
    if (!user) {
      this.store.operations.record('LOGIN_FAILED', null)
      throw new Error('AUTH_FAILED: Tên đăng nhập hoặc mật khẩu chưa chính xác.')
    }
    if (user.status !== 'HOAT_DONG') {
      this.store.operations.record('LOGIN_FAILED', user.username)
      throw new Error('AUTH_FAILED: Tên đăng nhập hoặc mật khẩu chưa chính xác.')
    }
    if (user.lockedUntil && new Date(user.lockedUntil) > new Date()) {
      this.store.operations.record('LOGIN_FAILED', user.username)
      throw new Error('ACCOUNT_LOCKED: Tài khoản tạm khóa do đăng nhập sai nhiều lần.')
    }
    if (user.lockedUntil && new Date(user.lockedUntil) <= new Date()) { user.lockedUntil = null; user.failedLoginCount = 0 }
    const hashed = await hashDemoPassword(password)
    if (hashed !== user.passwordHash) {
      this.recordFailure(user)
      this.store.operations.record('LOGIN_FAILED', user.username)
      if (user.lockedUntil) throw new Error('ACCOUNT_LOCKED: Tài khoản bị khóa 15 phút sau 5 lần đăng nhập sai.')
      throw new Error('AUTH_FAILED: Tên đăng nhập hoặc mật khẩu chưa chính xác.')
    }
    user.failedLoginCount = 0
    user.lockedUntil = null
    this.store.persist()
    const id = this.store.operations.open(user)
    this.store.operations.record('LOGIN_OK', user.username)
    return this.session(user, id)
  }

  async changePassword(actor: UserSession, oldPassword: string, newPassword: string) {
    const user = this.store.assertActor(actor)
    const oldHash = await hashDemoPassword(oldPassword)
    if (oldHash !== user.passwordHash) {
      this.recordFailure(user)
      throw new Error('AUTH_FAILED: Mật khẩu hiện tại chưa chính xác.')
    }
    if (newPassword.length < 8 || !/[A-Za-z]/.test(newPassword) || !/\d/.test(newPassword)) throw new Error('INVALID_REQUEST: Mật khẩu mới cần ít nhất 8 ký tự và có cả chữ lẫn số.')
    if (newPassword === oldPassword) throw new Error('INVALID_REQUEST: Mật khẩu mới phải khác mật khẩu hiện tại.')
    user.passwordHash = await hashDemoPassword(newPassword)
    user.sessionVersion += 1
    user.failedLoginCount = 0
    user.lockedUntil = null
    this.store.addAudit(actor, 'NGUOI_DUNG', user.userId, 'UPDATE', { sessionVersion: user.sessionVersion - 1 }, { sessionVersion: user.sessionVersion, passwordChanged: true })
    this.store.operations.close(actor.mockSessionId, 'SIGNED_OUT', user.username)
    this.store.persist()
    return this.session(user, this.store.operations.open(user))
  }

  assertActor(actor: UserSession, roles?: UserRole[]) {
    return this.session(this.store.assertActor(actor, roles), actor.mockSessionId!)
  }

  async validateSession(actor: UserSession) {
    const user = this.store.assertActor(actor, undefined, true)
    // Existing demo sessions created before the session journal are migrated once.
    let id = actor.mockSessionId ?? this.legacySessions.get(actor)
    if (!id) {
      id = this.store.operations.open(user)
      this.legacySessions.set(actor, id)
    }
    return this.session(user, id)
  }

  async signOut(actor: UserSession) {
    this.store.operations.close(actor.mockSessionId, 'SIGNED_OUT', actor.username)
  }
}
