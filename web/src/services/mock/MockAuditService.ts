import type { AuditFilter, UserSession } from '../../types/bank'
import type { AuditService } from '../interfaces/AuditService'
import { MockStateStore } from './MockStateStore'

export class MockAuditService implements AuditService {
  constructor(private readonly store: MockStateStore) {}

  async search(actor: UserSession, filter: AuditFilter = {}) {
    this.store.assertActor(actor, ['KIEM_TOAN_VIEN'])
    const needle = filter.actor?.trim().toLocaleLowerCase('vi') ?? ''
    return structuredClone(this.store.state.auditLogs.filter((item) =>
      (!filter.tableName || filter.tableName === 'ALL' || item.tableName === filter.tableName) &&
      (!filter.action || filter.action === 'ALL' || item.action === filter.action) &&
      (!needle || item.actorName.toLocaleLowerCase('vi').includes(needle) || item.actorId.toLocaleLowerCase('vi').includes(needle)) &&
      (!filter.from || item.occurredAt.slice(0, 10) >= filter.from) &&
      (!filter.to || item.occurredAt.slice(0, 10) <= filter.to),
    ).sort((a, b) => b.occurredAt.localeCompare(a.occurredAt)))
  }
}
