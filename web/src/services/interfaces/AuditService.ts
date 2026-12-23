import type { AuditFilter, AuditLog, UserSession } from '../../types/bank'
export interface AuditService {
  search(actor: UserSession, filter?: AuditFilter): Promise<AuditLog[]>
}
