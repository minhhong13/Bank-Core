import type { UserSession } from '../../types/bank'
import type { SystemConfig, SystemService } from '../interfaces/SystemService'
import type { MockStateStore } from './MockStateStore'

export class MockSystemService implements SystemService {
  constructor(private readonly store: MockStateStore) {}

  async listSessions(actor: UserSession) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    return this.store.operations.sessions(this.store.state.users)
  }

  async revokeSession(actor: UserSession, id: string) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    const session = this.store.operations.sessions(this.store.state.users).find((item) => item.id === id)
    if (!session || session.status !== 'ACTIVE') throw new Error('Phiên không còn hoạt động.')
    this.store.operations.close(id, 'REVOKED', actor.username)
  }

  async listEvents(actor: UserSession) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    return this.store.operations.events()
  }

  async health(actor: UserSession) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    return { source: 'mock' as const, backend: 'UNKNOWN' as const, oracle: 'UNKNOWN' as const, checkedAt: new Date().toISOString() }
  }

  async getConfig(actor: UserSession) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    return this.store.operations.config()
  }

  async updateConfig(actor: UserSession, config: SystemConfig) {
    this.store.assertActor(actor, ['QUAN_TRI_HE_THONG'])
    return this.store.operations.updateConfig(config, actor.username)
  }

  recordAccess(actor: UserSession, path: string, denied = false) {
    try {
      this.store.assertActor(actor)
      this.store.operations.record(denied ? 'ACCESS_DENIED' : 'ACCESS', actor.username, path)
    } catch { /* a demo journal failure must not interrupt navigation */ }
  }

  recordUiError(actor: UserSession) {
    try {
      this.store.assertActor(actor)
      this.store.operations.record('UI_ERROR', actor.username)
    } catch { /* never record raw error messages */ }
  }
}
