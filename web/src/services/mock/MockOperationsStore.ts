import type { UserSession } from '../../types/bank'
import type { SystemConfig, SystemEvent, SystemEventKind, SystemSession } from '../interfaces/SystemService'

const KEY = 'bankcore-web-mock-operations-v1'
const DEFAULT_CONFIG: SystemConfig = { sessionHours: 8, eventRetention: 300 }
const routes = new Set(['/dashboard', '/password', '/customers', '/accounts', '/deposit', '/withdraw',
  '/transfer', '/transactions', '/audit', '/reconciliation', '/reports', '/daily-summary', '/users', '/settings', '/eod', '/system'])
interface StoredSession extends SystemSession { sessionVersion: number }
interface Journal { version: 1; sessions: StoredSession[]; events: SystemEvent[]; config?: SystemConfig }

export function isSystemConfig(value: unknown): value is SystemConfig {
  if (!value || typeof value !== 'object') return false
  const config = value as SystemConfig
  return [1, 4, 8].includes(config.sessionHours) && [50, 100, 300].includes(config.eventRetention)
}

/** Browser-only demo journal. Never used as an API authentication or authorization source. */
export class MockOperationsStore {
  private memory: Journal = { version: 1, sessions: [], events: [] }
  private storageUnavailable = false

  private read(): Journal {
    let raw: string | null
    if (this.storageUnavailable) return structuredClone(this.memory)
    try { raw = window.localStorage.getItem(KEY) } catch { this.storageUnavailable = true; return structuredClone(this.memory) }
    if (!raw) return structuredClone(this.memory)
    try {
      const value = JSON.parse(raw) as Journal
      if (value.version !== 1 || !Array.isArray(value.sessions) || !Array.isArray(value.events)
        || (value.config !== undefined && !isSystemConfig(value.config))
        || value.sessions.some((s) => !s || typeof s.id !== 'string' || typeof s.userId !== 'string'
          || typeof s.username !== 'string' || !Number.isFinite(Date.parse(s.createdAt))
          || typeof s.sessionVersion !== 'number' || !Number.isFinite(Date.parse(s.expiresAt))
          || !['ACTIVE', 'REVOKED', 'SIGNED_OUT', 'EXPIRED'].includes(s.status))
        || value.events.some((e) => !e || typeof e.id !== 'string'
          || !['LOGIN_OK', 'LOGIN_FAILED', 'LOGOUT', 'ACCESS', 'ACCESS_DENIED', 'SESSION_REVOKED', 'UI_ERROR', 'CONFIG_UPDATED'].includes(e.kind)
          || !Number.isFinite(Date.parse(e.occurredAt)) || (e.actor !== null && typeof e.actor !== 'string')
          || (e.route !== undefined && !routes.has(e.route)))) throw new Error()
      return value
    } catch {
      throw new Error('Nhật ký mô phỏng không tương thích. Dữ liệu đã lưu được giữ nguyên.')
    }
  }

  private write(value: Journal) {
    this.memory = structuredClone(value)
    if (this.storageUnavailable) return
    try { window.localStorage.setItem(KEY, JSON.stringify(value)) } catch { this.storageUnavailable = true }
  }

  private event(journal: Journal, kind: SystemEventKind, actor: string | null, route?: string) {
    journal.events.unshift({ id: crypto.randomUUID(), kind, actor, occurredAt: new Date().toISOString(),
      ...(route && routes.has(route) ? { route } : {}) })
    journal.events = journal.events.slice(0, (journal.config ?? DEFAULT_CONFIG).eventRetention)
  }

  record(kind: SystemEventKind, actor: string | null, route?: string) {
    const journal = this.read()
    const safeRoute = route && routes.has(route) ? route : undefined
    if ((kind === 'ACCESS' || kind === 'ACCESS_DENIED') && journal.events.some((item) =>
      item.kind === kind && item.actor === actor && item.route === safeRoute
      && Date.now() - Date.parse(item.occurredAt) < 500)) return
    this.event(journal, kind, actor, route)
    this.write(journal)
  }

  open(user: Pick<UserSession, 'userId' | 'username' | 'sessionVersion'>): string {
    const journal = this.read()
    const now = Date.now()
    const id = crypto.randomUUID()
    journal.sessions = journal.sessions.filter((s) => s.status === 'ACTIVE' && Date.parse(s.expiresAt) > now)
      .concat(journal.sessions.filter((s) => s.status !== 'ACTIVE' || Date.parse(s.expiresAt) <= now).slice(0, 300))
    journal.sessions.unshift({ id, userId: user.userId, username: user.username, sessionVersion: user.sessionVersion,
      createdAt: new Date(now).toISOString(), expiresAt: new Date(now + (journal.config ?? DEFAULT_CONFIG).sessionHours * 60 * 60_000).toISOString(), status: 'ACTIVE' })
    this.write(journal)
    return id
  }

  requireActive(actor: UserSession) {
    const session = this.read().sessions.find((s) => s.id === actor.mockSessionId && s.userId === actor.userId
      && s.sessionVersion === actor.sessionVersion && s.status === 'ACTIVE' && Date.parse(s.expiresAt) > Date.now())
    if (!session) throw new Error('Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.')
  }

  close(id: string | undefined, status: 'REVOKED' | 'SIGNED_OUT', actor: string) {
    if (!id) return
    const journal = this.read()
    const session = journal.sessions.find((s) => s.id === id)
    if (!session || session.status !== 'ACTIVE') return
    session.status = status
    this.event(journal, status === 'REVOKED' ? 'SESSION_REVOKED' : 'LOGOUT', actor)
    this.write(journal)
  }

  sessions(users: Array<{ userId: string; sessionVersion: number; status: string }>): SystemSession[] {
    return this.read().sessions.map(({ sessionVersion: _version, ...s }) => ({
      ...s, status: s.status !== 'ACTIVE' ? s.status : Date.parse(s.expiresAt) <= Date.now() ? 'EXPIRED'
        : !users.some((u) => u.userId === s.userId && u.status === 'HOAT_DONG' && u.sessionVersion === _version) ? 'REVOKED' : 'ACTIVE',
    }))
  }

  events() { return structuredClone(this.read().events) }

  config(): SystemConfig { return { ...(this.read().config ?? DEFAULT_CONFIG) } }

  updateConfig(config: SystemConfig, actor: string): SystemConfig {
    if (!isSystemConfig(config)) throw new Error('Cấu hình mô phỏng không hợp lệ.')
    const journal = this.read()
    journal.config = { ...config }
    this.event(journal, 'CONFIG_UPDATED', actor)
    this.write(journal)
    return { ...config }
  }
}
