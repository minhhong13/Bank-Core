import type { Transaction, TransactionDraft, TransactionFilter, UserSession } from '../../types/bank'
export interface TransactionService {
  list(actor: UserSession, filter?: TransactionFilter): Promise<Transaction[]>
  getById(actor: UserSession, transactionId: string): Promise<Transaction | null>
  quoteTransfer(actor: UserSession, sourceAccountId: string): Promise<number>
  create(actor: UserSession, draft: TransactionDraft): Promise<Transaction>
  reverse(actor: UserSession, transactionId: string, referenceCode: string, reason: string): Promise<Transaction>
}
