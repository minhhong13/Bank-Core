import type { Account, CustomerAccountType, FreezeHistoryEntry, StatementEntry, UserSession } from '../../types/bank'
export interface AccountService {
  listForTeller(actor: UserSession): Promise<Account[]>
  getById(actor: UserSession, accountId: string): Promise<Account | null>
  lookupPayment(actor: UserSession, number: string): Promise<Account | null>
  getStatement(actor: UserSession, accountId: string): Promise<StatementEntry[]>
  getFreezeHistory(actor: UserSession, accountId: string): Promise<FreezeHistoryEntry[] | null>
  open(actor: UserSession, draft: { customerId: string; type: CustomerAccountType; initialDeposit: number; termMonths?: 1 | 3 | 6 | 12; referenceCode: string }): Promise<Account>
  freeze(actor: UserSession, accountId: string, reason: string): Promise<Account>
  unfreeze(actor: UserSession, accountId: string, reason: string): Promise<Account>
  close(actor: UserSession, accountId: string, payout: 'CASH' | 'TRANSFER', targetAccountId: string | null, referenceCode: string): Promise<Account>
}
