import type { Account, LedgerPosting, TransactionDraft, TransactionFilter, UserSession } from '../../types/bank'
import type { TransactionService } from '../interfaces/TransactionService'
import { MockStateStore } from './MockStateStore'
import { businessDate } from '../../utils/businessDate'
import { isReversibleTransaction } from '../../utils/transactionEligibility'

const today = businessDate
function isUuid(value: string) { return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value) }
function activeStatus(account: Account, mayReceiveFrozen = false) {
  if (account.status === 'DONG') throw new Error('ACCOUNT_CLOSED: Tài khoản đã đóng.')
  if (account.status === 'PHONG_TOA' && !mayReceiveFrozen) throw new Error('ACCOUNT_FROZEN: Tài khoản bị phong tỏa, không thể ghi nợ.')
}

export class MockTransactionService implements TransactionService {
  constructor(private readonly store: MockStateStore) {}

  async list(actor: UserSession, filter: TransactionFilter = {}) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const scope = this.store.branchScope(actor.branchId)
    const query = filter.query?.trim().toLocaleLowerCase('vi') ?? ''
    return structuredClone(this.store.state.transactions.filter((transaction) => {
      const accountIds = (transaction.postings ?? []).map((item) => item.accountId)
      const visible = scope.has(transaction.branchId ?? '') || accountIds.some((id) => { const account = this.store.customerAccountById(id); return Boolean(account && scope.has(account.branchId ?? '')) })
      const matchesQuery = !query || [transaction.code, transaction.referenceCode, transaction.description, transaction.sourceAccountId, transaction.targetAccountId].some((item) => item?.toLocaleLowerCase('vi').includes(query))
      return visible && matchesQuery && (!filter.type || filter.type === 'ALL' || transaction.type === filter.type) && (!filter.status || filter.status === 'ALL' || transaction.status === filter.status) && (!filter.from || (transaction.postedDate ?? transaction.createdAt.slice(0, 10)) >= filter.from) && (!filter.to || (transaction.postedDate ?? transaction.createdAt.slice(0, 10)) <= filter.to) && (!filter.branchId || filter.branchId === 'ALL' || transaction.branchId === filter.branchId)
    }).sort((a, b) => (b.postedDate ?? b.createdAt).localeCompare(a.postedDate ?? a.createdAt)))
  }

  async getById(actor: UserSession, transactionId: string) {
    const transactions = await this.list(actor)
    return transactions.find((transaction) => transaction.id === transactionId) ?? null
  }

  async quoteTransfer(actor: UserSession, sourceAccountId: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const source = this.store.customerAccountById(sourceAccountId)
    if (!source) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản nguồn.')
    this.store.requireScopedAccount(actor, source)
    if (source.type !== 'THANH_TOAN' || source.status !== 'HOAT_DONG') {
      throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Chọn tài khoản thanh toán đang hoạt động.')
    }
    const config = this.store.getAccountType(source.type)
    if (!config) throw new Error('Chưa có cấu hình phí chuyển tiền.')
    return config.transferFee
  }

  async create(actor: UserSession, draft: TransactionDraft) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    if (!isUuid(draft.referenceCode ?? '')) throw new Error('INVALID_REQUEST: Cần mã tham chiếu UUID cho giao dịch.')
    if (!Number.isSafeInteger(draft.amount) || draft.amount <= 0) throw new Error('INVALID_AMOUNT: Số tiền phải là số nguyên đồng lớn hơn 0.')
    if (!['NAP_TIEN', 'RUT_TIEN', 'CHUYEN_TIEN'].includes(draft.type)) throw new Error('INVALID_REQUEST: Loại giao dịch này dùng luồng nghiệp vụ riêng.')
    const fingerprint = JSON.stringify({ type: draft.type, source: draft.sourceAccountId, target: draft.targetAccountId, amount: draft.amount, description: draft.description.trim() })
    const priorId = this.store.findIdempotency(draft.referenceCode!, 'TRANSACTION', actor.userId, fingerprint)
    if (priorId) {
      const existing = this.store.state.transactions.find((item) => item.id === priorId)
      if (!existing) throw new Error('Không tìm thấy kết quả giao dịch đã lưu.')
      return structuredClone(existing)
    }

    let postings: LedgerPosting[] = []
    let fee = 0
    if (draft.type === 'NAP_TIEN') {
      if (draft.sourceAccountId || !draft.targetAccountId) throw new Error('INVALID_REQUEST: Chọn một tài khoản nhận tiền.')
      const target = this.store.customerAccountById(draft.targetAccountId)
      if (!target) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản nhận.')
      // BR14 permits a cash deposit into a payment account at any branch.
      activeStatus(target, true)
      if (target.type !== 'THANH_TOAN') throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Chỉ nạp tiền vào tài khoản thanh toán.')
      const cash = this.store.cashAccount(actor.branchId)
      if (!cash) throw new Error('CASH_INSUFFICIENT: Chi nhánh chưa có quỹ tiền mặt demo.')
      postings = [{ accountId: cash.id, side: 'NO', amount: draft.amount }, { accountId: target.id, side: 'CO', amount: draft.amount }]
    } else {
      if (!draft.sourceAccountId) throw new Error('INVALID_REQUEST: Chọn tài khoản nguồn.')
      const source = this.store.customerAccountById(draft.sourceAccountId)
      if (!source) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản nguồn.')
      this.store.requireScopedAccount(actor, source)
      activeStatus(source)
      if (source.type !== 'THANH_TOAN') throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Tài khoản tiết kiệm không được rút lẻ hoặc chuyển đi.')
      const config = this.store.getAccountType(source.type)
      if (config?.transactionLimit !== null && config?.transactionLimit !== undefined && draft.amount > config.transactionLimit) throw new Error('LIMIT_EXCEEDED: Vượt hạn mức mỗi giao dịch.')
      const todayTotal = this.store.state.transactions.filter((item) => item.sourceAccountId === source.id && item.postedDate === today() && item.status === 'THANH_CONG' && ['RUT_TIEN', 'CHUYEN_TIEN'].includes(item.type)).reduce((sum, item) => sum + item.amount, 0)
      if (config?.dailyLimit !== null && config?.dailyLimit !== undefined && todayTotal + draft.amount > config.dailyLimit) throw new Error('LIMIT_EXCEEDED: Vượt hạn mức giao dịch trong ngày.')

      if (draft.type === 'RUT_TIEN') {
        if (draft.targetAccountId) throw new Error('INVALID_REQUEST: Rút tiền mặt không chọn tài khoản nhận.')
        if (source.balance - draft.amount < (source.minimumBalance ?? config?.minimumBalance ?? 0)) throw new Error('INSUFFICIENT_FUNDS: Giao dịch sẽ làm số dư thấp hơn mức tối thiểu.')
        const cash = this.store.cashAccount(actor.branchId)
        if (!cash || -cash.balance < draft.amount) throw new Error('CASH_INSUFFICIENT: Quỹ tiền mặt chi nhánh không đủ.')
        postings = [{ accountId: source.id, side: 'NO', amount: draft.amount }, { accountId: cash.id, side: 'CO', amount: draft.amount }]
      } else {
        if (!draft.targetAccountId) throw new Error('INVALID_REQUEST: Chọn tài khoản nhận.')
        if (draft.targetAccountId === source.id) throw new Error('SAME_ACCOUNT: Tài khoản nguồn và nhận phải khác nhau.')
        const target = this.store.customerAccountById(draft.targetAccountId)
        if (!target) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản nhận.')
        activeStatus(target, true)
        if (target.type !== 'THANH_TOAN') throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Tài khoản tiết kiệm hoặc nội bộ không nhận chuyển khoản.')
        fee = config?.transferFee ?? 0
        if (source.balance - draft.amount - fee < (source.minimumBalance ?? config?.minimumBalance ?? 0)) throw new Error('INSUFFICIENT_FUNDS: Số dư không đủ sau khi trừ phí và mức tối thiểu.')
        postings = [{ accountId: source.id, side: 'NO', amount: draft.amount + fee }, { accountId: target.id, side: 'CO', amount: draft.amount }]
        if (fee > 0) {
          const collector = this.store.state.internalAccounts.find((item) => item.purpose === 'THU_PHI' && item.branchId === 'BR-HQ')
          if (!collector) throw new Error('Không tìm thấy tài khoản thu phí demo.')
          postings.push({ accountId: collector.id, side: 'CO', amount: fee })
        }
      }
    }
    return this.store.atomic(() => {
      const transaction = this.store.recordTransaction(actor, { ...draft, referenceCode: draft.referenceCode!, branchId: actor.branchId, fee, postings })
      this.store.saveIdempotency(draft.referenceCode!, 'TRANSACTION', actor.userId, fingerprint, transaction.id)
      return transaction
    })
  }

  async reverse(actor: UserSession, transactionId: string, referenceCode: string, reason: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    if (!isUuid(referenceCode)) throw new Error('INVALID_REQUEST: Mã tham chiếu phải là UUID.')
    if (!reason.trim()) throw new Error('INVALID_REQUEST: Nhập lý do hoàn tác.')
    const fingerprint = JSON.stringify({ transactionId, reason: reason.trim() })
    const priorId = this.store.findIdempotency(referenceCode, 'REVERSAL', actor.userId, fingerprint)
    if (priorId) return structuredClone(this.store.state.transactions.find((item) => item.id === priorId)!)
    const original = this.store.state.transactions.find((item) => item.id === transactionId)
    if (!original) throw new Error('TRANSACTION_NOT_FOUND: Không tìm thấy giao dịch gốc.')
    if (original.status === 'DA_HOAN_TAC' || this.store.state.transactions.some((item) => item.reversalOf === original.id)) throw new Error('ALREADY_REVERSED: Giao dịch đã được hoàn tác.')
    if (!['NAP_TIEN', 'RUT_TIEN', 'CHUYEN_TIEN'].includes(original.type)) throw new Error('REVERSAL_NOT_ALLOWED: Loại giao dịch này không được hoàn tác.')
    const postings = original.postings ?? []
    if (postings.length < 2) throw new Error('REVERSAL_NOT_ALLOWED: Giao dịch gốc thiếu bút toán.')
    const accounts = postings.map((item) => this.store.customerAccountById(item.accountId)).filter((item): item is Account => Boolean(item))
    const scope = this.store.branchScope(actor.branchId)
    if (accounts.some((item) => !scope.has(item.branchId ?? ''))) throw new Error('FORBIDDEN: Giao dịch liên quan tài khoản ngoài phạm vi chi nhánh.')
    if (!isReversibleTransaction(original, this.store.state.accounts)) throw new Error('REVERSAL_NOT_ALLOWED: Không hoàn tác giao dịch có tài khoản tiết kiệm.')
    for (const account of accounts) if (account.status === 'DONG') throw new Error('REVERSAL_NOT_ALLOWED: Có tài khoản liên quan đã đóng.')
    const reversed = postings.map((posting) => ({ accountId: posting.accountId, side: posting.side === 'NO' ? 'CO' as const : 'NO' as const, amount: posting.amount }))
    for (const posting of reversed) {
      const account = this.store.customerAccountById(posting.accountId)
      if (account && posting.side === 'NO') {
        if (account.status === 'PHONG_TOA') throw new Error('REVERSAL_NOT_ALLOWED: Không thể ghi nợ tài khoản đang phong tỏa.')
        if (account.balance < posting.amount) throw new Error('REVERSAL_NOT_ALLOWED: Số dư không đủ để hoàn tác.')
      }
      const internal = this.store.internalAccount(posting.accountId)
      if (internal?.purpose === 'QUY_TIEN_MAT' && posting.side === 'NO' && -internal.balance < posting.amount) throw new Error('CASH_INSUFFICIENT: Quỹ không đủ tiền để hoàn tác.')
    }
    return this.store.atomic(() => {
      const reversal = this.store.recordTransaction(actor, {
        type: 'HOAN_TAC', sourceAccountId: original.sourceAccountId, targetAccountId: original.targetAccountId,
        amount: original.amount, fee: original.fee ?? 0, description: `Hoàn tác ${original.code}: ${reason.trim()}`,
        referenceCode, branchId: actor.branchId, reversalOf: original.id, postings: reversed,
      })
      original.status = 'DA_HOAN_TAC'
      this.store.addAudit(actor, 'GIAO_DICH', original.id, 'UPDATE', { trang_thai: 'THANH_CONG' }, { trang_thai: 'DA_HOAN_TAC', gd_hoan_tac_id: reversal.id, ly_do: reason.trim() })
      this.store.saveIdempotency(referenceCode, 'REVERSAL', actor.userId, fingerprint, reversal.id)
      return reversal
    })
  }
}
