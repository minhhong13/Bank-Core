import type { Account, Transaction } from '../types/bank'

/** Savings deposits made at opening cannot be reversed (BR05). */
export function isReversibleTransaction(transaction: Transaction, accounts: Account[]): boolean {
  if (!['NAP_TIEN', 'RUT_TIEN', 'CHUYEN_TIEN'].includes(transaction.type)) return false
  const ids = transaction.type === 'NAP_TIEN' ? [transaction.targetAccountId]
    : transaction.type === 'RUT_TIEN' ? [transaction.sourceAccountId]
      : [transaction.sourceAccountId, transaction.targetAccountId]
  return ids.every((id) => id !== null && accounts.some((account) => account.id === id && account.type === 'THANH_TOAN'))
    && !(transaction.postings ?? []).some((posting) => accounts.some((account) => account.id === posting.accountId && account.type === 'TIET_KIEM'))
}
