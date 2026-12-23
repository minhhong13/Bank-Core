import type { UserSession } from '../../types/bank'

export type MockSessionStatus = 'ACTIVE' | 'REVOKED' | 'SIGNED_OUT' | 'EXPIRED'
export type SystemEventKind = 'LOGIN_OK' | 'LOGIN_FAILED' | 'LOGOUT' | 'ACCESS' | 'ACCESS_DENIED' | 'SESSION_REVOKED' | 'UI_ERROR' | 'CONFIG_UPDATED'

export interface SystemConfig {
  sessionHours: 1 | 4 | 8
  eventRetention: 50 | 100 | 300
}

export interface SystemSession {
  id: string
  userId: string
  username: string
  createdAt: string
  expiresAt: string
  status: MockSessionStatus
}

export interface SystemEvent {
  id: string
  kind: SystemEventKind
  actor: string | null
  occurredAt: string
  route?: string
}

export interface SystemHealth {
  source: 'mock' | 'api'
  backend: 'UP' | 'DOWN' | 'UNKNOWN'
  oracle: 'UP' | 'DOWN' | 'UNKNOWN'
  checkedAt: string
}

export interface SystemService {
  listSessions(actor: UserSession): Promise<SystemSession[]>
  revokeSession(actor: UserSession, id: string): Promise<void>
  listEvents(actor: UserSession): Promise<SystemEvent[]>
  health(actor: UserSession): Promise<SystemHealth>
  getConfig(actor: UserSession): Promise<SystemConfig>
  updateConfig(actor: UserSession, config: SystemConfig): Promise<SystemConfig>
  recordAccess(actor: UserSession, path: string, denied?: boolean): void
  recordUiError(actor: UserSession): void
}
