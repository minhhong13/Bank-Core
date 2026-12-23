import type { Account, Transaction } from '../../types/bank'
import type { InternalAccount } from './MockStateStore'
import { isReversibleTransaction } from '../../utils/transactionEligibility'

/** Validate the simulated posting structure for UC15, including cross-branch lines. */
export function hasValidStructure(transaction: Transaction, accounts: Account[], internal: InternalAccount[], transactions: Transaction[]): boolean {
  const lines = transaction.postings ?? []
  if (lines.some((line) => !Number.isSafeInteger(line.amount) || line.amount <= 0)) return false
  const customer = new Map(accounts.map((account) => [account.id, account]))
  const system = new Map(internal.map((account) => [account.id, account]))
  const matches = (index: number, side: 'NO' | 'CO', amount: number, kind: 'customer' | InternalAccount['purpose']) => {
    const line = lines[index]
    if (!line || line.side !== side || line.amount !== amount) return false
    return kind === 'customer' ? customer.has(line.accountId) : system.get(line.accountId)?.purpose === kind
  }
  const hasPair = (first: (index: number) => boolean, second: (index: number) => boolean) =>
    lines.length === 2 && ((first(0) && second(1)) || (first(1) && second(0)))
  const amount = transaction.amount
  if (!Number.isSafeInteger(amount) || amount <= 0) return false
  switch (transaction.type) {
    case 'CHUYEN_TIEN': {
      const fee = transaction.fee ?? 0
      if (!Number.isSafeInteger(fee) || fee < 0 || lines.length !== (fee ? 3 : 2)) return false
      const debit = lines.findIndex((line) => line.side === 'NO' && customer.get(line.accountId)?.type === 'THANH_TOAN')
      const credit = lines.findIndex((line) => line.side === 'CO' && customer.get(line.accountId)?.type === 'THANH_TOAN')
      if (!matches(debit, 'NO', amount + fee, 'customer') || !matches(credit, 'CO', amount, 'customer') || lines[debit].accountId === lines[credit].accountId) return false
      return !fee || lines.some((_, index) => matches(index, 'CO', fee, 'THU_PHI'))
    }
    case 'NAP_TIEN':
      return hasPair((i) => matches(i, 'NO', amount, 'QUY_TIEN_MAT'), (i) => {
        if (!matches(i, 'CO', amount, 'customer')) return false
        const account = customer.get(lines[i].accountId)!
        return account.type === 'THANH_TOAN' || account.openedAt.slice(0, 10) === (transaction.postedDate ?? transaction.createdAt.slice(0, 10))
      })
    case 'RUT_TIEN':
      return hasPair((i) => matches(i, 'NO', amount, 'customer') && customer.get(lines[i].accountId)?.type === 'THANH_TOAN', (i) => matches(i, 'CO', amount, 'QUY_TIEN_MAT'))
    case 'TAT_TOAN':
      return hasPair((i) => matches(i, 'NO', amount, 'customer'), (i) => matches(i, 'CO', amount, 'QUY_TIEN_MAT')
        || matches(i, 'CO', amount, 'customer') && customer.get(lines[i].accountId)?.type === 'THANH_TOAN'
        && customer.get(lines[i].accountId)?.customerId === customer.get(lines.find((line) => line.side === 'NO')?.accountId ?? '')?.customerId)
    case 'TINH_LAI':
      return hasPair((i) => matches(i, 'NO', amount, 'CHI_LAI'), (i) => matches(i, 'CO', amount, 'customer') && customer.get(lines[i].accountId)?.type === 'TIET_KIEM')
    case 'CAP_QUY':
      return hasPair((i) => matches(i, 'NO', amount, 'QUY_TIEN_MAT'), (i) => matches(i, 'CO', amount, 'NGUON_VON'))
    case 'HOAN_TAC': {
      const original = transactions.find((item) => item.id === transaction.reversalOf)
      if (!original || !isReversibleTransaction(original, accounts)) return false
      const remaining = [...(original.postings ?? [])]
      for (const line of lines) {
        const index = remaining.findIndex((item) => item.accountId === line.accountId && item.side !== line.side && item.amount === line.amount)
        if (index < 0) return false
        remaining.splice(index, 1)
      }
      return remaining.length === 0 && lines.length >= 2
    }
  }
}
