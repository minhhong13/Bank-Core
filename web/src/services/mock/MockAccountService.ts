import type { Account, CustomerAccountType, StatementEntry, UserSession } from '../../types/bank'
import type { AccountService } from '../interfaces/AccountService'
import { MockStateStore } from './MockStateStore'
import { addBusinessDays, addBusinessMonths, businessDate } from '../../utils/businessDate'

const today = businessDate
function isUuid(value: string) { return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value) }

export class MockAccountService implements AccountService {
  constructor(private readonly store: MockStateStore) {}

  async listForTeller(actor: UserSession) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const scope = this.store.branchScope(actor.branchId)
    return structuredClone(this.store.state.accounts.filter((item) => scope.has(item.branchId ?? '')))
  }

  async getById(actor: UserSession, accountId: string) {
    const accounts = await this.listForTeller(actor)
    return accounts.find((account) => account.id === accountId) ?? null
  }

  async lookupPayment(actor: UserSession, number: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const account = this.store.state.accounts.find((item) => item.number.replaceAll(' ', '') === number.replaceAll(' ', '') && item.type === 'THANH_TOAN' && item.status !== 'DONG')
    return account ? structuredClone(account) : null
  }

  async getStatement(actor: UserSession, accountId: string): Promise<StatementEntry[]> {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const account = this.store.customerAccountById(accountId)
    if (!account) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản.')
    this.store.requireScopedAccount(actor, account)
    let balance = this.store.state.openingBalances[accountId] ?? 0
    const ordered = this.store.state.transactions
      .flatMap((tx) => (tx.postings ?? []).flatMap((posting, index) => posting.accountId === accountId ? [{ tx, posting, index }] : []))
      .sort((a, b) => (a.tx.postedDate ?? a.tx.createdAt.slice(0, 10)).localeCompare(b.tx.postedDate ?? b.tx.createdAt.slice(0, 10)) || a.tx.createdAt.localeCompare(b.tx.createdAt) || a.index - b.index)
    const entries: StatementEntry[] = ordered.map(({ tx, posting, index }) => {
      balance += posting.side === 'CO' ? posting.amount : -posting.amount
      return {
        id: `${tx.id}-${index + 1}`,
        accountId,
        transactionId: tx.id,
        lineNumber: index + 1,
        postedDate: tx.postedDate ?? tx.createdAt.slice(0, 10),
        createdAt: tx.createdAt,
        type: tx.type,
        status: tx.status,
        referenceCode: tx.referenceCode ?? tx.code,
        reversalOf: tx.reversalOf ?? null,
        side: posting.side,
        amount: posting.amount,
        balanceAfter: balance,
        description: tx.description,
      }
    })
    return entries.reverse()
  }

  async getFreezeHistory(actor: UserSession, accountId: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const account = this.store.customerAccountById(accountId)
    if (!account) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản.')
    this.store.requireScopedAccount(actor, account)
    return structuredClone(this.store.state.freezes.filter((item) => item.accountId === accountId)
      .map(({ id, reason, startedAt, endedAt, unfreezeReason }) => ({ id, reason, startedAt, endedAt, unfreezeReason })))
  }

  async open(actor: UserSession, draft: { customerId: string; type: CustomerAccountType; initialDeposit: number; termMonths?: 1 | 3 | 6 | 12; referenceCode: string }) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    if (!isUuid(draft.referenceCode)) throw new Error('INVALID_REQUEST: Mã tham chiếu phải là UUID.')
    const fingerprint = JSON.stringify({ customerId: draft.customerId, type: draft.type, initialDeposit: draft.initialDeposit, termMonths: draft.termMonths })
    const prior = this.store.findIdempotency(draft.referenceCode, 'OPEN_ACCOUNT', actor.userId, fingerprint)
    if (prior) {
      const existing = this.store.customerAccountById(prior)
      if (!existing) throw new Error('Không tìm thấy kết quả mở tài khoản đã lưu.')
      return structuredClone(existing)
    }
    const customer = this.store.state.customers.find((item) => item.id === draft.customerId)
    if (!customer || customer.status !== 'HOAT_DONG') throw new Error('CUSTOMER_INACTIVE: Khách hàng không tồn tại hoặc đang bị khóa.')
    const scope = this.store.branchScope(actor.branchId)
    if (!scope.has(customer.branchId ?? '') && !this.store.state.accounts.some((item) => item.customerId === customer.id && scope.has(item.branchId ?? ''))) throw new Error('FORBIDDEN: Khách hàng ngoài phạm vi chi nhánh.')
    const config = this.store.getAccountType(draft.type)
    if (!config) throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Không mở được loại tài khoản này.')
    if (!Number.isSafeInteger(draft.initialDeposit) || draft.initialDeposit < 0) throw new Error('INVALID_AMOUNT: Tiền gửi ban đầu phải là số nguyên không âm.')
    if (draft.type === 'TIET_KIEM') {
      if (![1, 3, 6, 12].includes(draft.termMonths ?? 0)) throw new Error('INVALID_TERM: Kỳ hạn hợp lệ là 1, 3, 6 hoặc 12 tháng.')
      if (draft.initialDeposit <= 0 || draft.initialDeposit < config.minimumBalance) throw new Error(`BELOW_MINIMUM: Tiền gửi tối thiểu là ${config.minimumBalance.toLocaleString('vi-VN')} VND.`)
    }
    const rate = draft.type === 'TIET_KIEM' ? this.store.state.interestRates.filter((item) => item.termMonths === draft.termMonths && item.effectiveFrom <= today()).sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom))[0] : undefined
    if (draft.type === 'TIET_KIEM' && !rate) throw new Error('INVALID_TERM: Kỳ hạn chưa có biểu lãi suất hiệu lực.')
    const cash = this.store.cashAccount(actor.branchId)
    if (draft.initialDeposit > 0 && !cash) throw new Error('CASH_INSUFFICIENT: Chi nhánh chưa có quỹ tiền mặt.')

    const next = Math.max(1009, ...this.store.state.accounts.map((item) => Number(item.id.replace(/\D/g, '')) || 0)) + 1
    const openedAt = today()
    const usedNumbers = new Set([...this.store.state.accounts, ...this.store.state.internalAccounts].map((item) => item.number.replaceAll(' ', '')))
    let number = Date.now()
    while (usedNumbers.has(String(number).padStart(14, '0'))) number += 1
    const account: Account = {
      id: `TK-${next}`, number: String(number).padStart(14, '0'), customerId: customer.id,
      type: draft.type, balance: 0, status: 'HOAT_DONG', openedAt, currency: 'VND', branchId: actor.branchId,
      minimumBalance: config.minimumBalance, principal: draft.type === 'TIET_KIEM' ? draft.initialDeposit : 0,
      termMonths: draft.type === 'TIET_KIEM' ? draft.termMonths : undefined,
      annualRate: rate?.annualRate,
      maturityDate: draft.type === 'TIET_KIEM' && draft.termMonths ? addBusinessMonths(openedAt, draft.termMonths) : undefined,
      openingReference: draft.referenceCode,
    }
    return this.store.atomic(() => {
      this.store.state.accounts.unshift(account)
      this.store.state.openingBalances[account.id] = 0
      this.store.addAudit(actor, 'TAI_KHOAN', account.id, 'INSERT', null, { so_tai_khoan: account.number, ltk: account.type, kh_id: customer.id, cn_id: actor.branchId })
      if (draft.initialDeposit > 0) {
        this.store.recordTransaction(actor, {
          type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: account.id, amount: draft.initialDeposit,
          description: `Tiền gửi ban đầu khi mở ${account.type === 'TIET_KIEM' ? 'tiết kiệm' : 'thanh toán'}`,
          referenceCode: draft.referenceCode, branchId: actor.branchId,
          postings: [{ accountId: cash!.id, side: 'NO', amount: draft.initialDeposit }, { accountId: account.id, side: 'CO', amount: draft.initialDeposit }],
        })
      }
      this.store.saveIdempotency(draft.referenceCode, 'OPEN_ACCOUNT', actor.userId, fingerprint, account.id)
      return structuredClone(account)
    })
  }

  async freeze(actor: UserSession, accountId: string, reason: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const account = this.store.customerAccountById(accountId)
    if (!account) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản.')
    this.store.requireScopedAccount(actor, account)
    if (!reason.trim()) throw new Error('INVALID_REQUEST: Cần nhập lý do phong tỏa.')
    if (account.status === 'PHONG_TOA') throw new Error('ACCOUNT_FROZEN: Tài khoản đang bị phong tỏa.')
    if (account.status === 'DONG') throw new Error('ACCOUNT_CLOSED: Tài khoản đã đóng.')
    const oldValue = { trang_thai: account.status, freezeReason: account.freezeReason ?? null }
    account.status = 'PHONG_TOA'; account.freezeReason = reason.trim()
    this.store.state.freezes.unshift({ id: `PT-${crypto.randomUUID()}`, accountId, reason: reason.trim(), frozenBy: actor.userId, startedAt: new Date().toISOString(), endedAt: null, unfrozenBy: null, unfreezeReason: null })
    this.store.addAudit(actor, 'TAI_KHOAN', account.id, 'UPDATE', oldValue, { trang_thai: account.status, freezeReason: account.freezeReason })
    this.store.persist()
    return structuredClone(account)
  }

  async unfreeze(actor: UserSession, accountId: string, reason: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    const account = this.store.customerAccountById(accountId)
    if (!account) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản.')
    this.store.requireScopedAccount(actor, account)
    if (!reason.trim()) throw new Error('INVALID_REQUEST: Cần nhập lý do mở phong tỏa.')
    if (account.status !== 'PHONG_TOA') throw new Error(account.status === 'DONG' ? 'ACCOUNT_CLOSED: Tài khoản đã đóng.' : 'ACCOUNT_NOT_FROZEN: Tài khoản không bị phong tỏa.')
    const oldValue = { trang_thai: account.status, freezeReason: account.freezeReason ?? null }
    account.status = 'HOAT_DONG'; account.freezeReason = undefined
    const freeze = this.store.state.freezes.find((item) => item.accountId === accountId && !item.endedAt)
    if (freeze) { freeze.endedAt = new Date().toISOString(); freeze.unfrozenBy = actor.userId; freeze.unfreezeReason = reason.trim() }
    this.store.addAudit(actor, 'TAI_KHOAN', account.id, 'UPDATE', oldValue, { trang_thai: account.status, unfreezeReason: reason.trim() })
    this.store.persist()
    return structuredClone(account)
  }

  async close(actor: UserSession, accountId: string, payout: 'CASH' | 'TRANSFER', targetAccountId: string | null, referenceCode: string) {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN'])
    if (!isUuid(referenceCode)) throw new Error('INVALID_REQUEST: Mã tham chiếu phải là UUID.')
    const fingerprint = JSON.stringify({ accountId, payout, targetAccountId })
    const prior = this.store.findIdempotency(referenceCode, 'CLOSE_ACCOUNT', actor.userId, fingerprint)
    if (prior) return structuredClone(this.store.customerAccountById(prior)!)
    const account = this.store.customerAccountById(accountId)
    if (!account) throw new Error('ACCOUNT_NOT_FOUND: Không tìm thấy tài khoản.')
    this.store.requireScopedAccount(actor, account)
    if (account.status === 'PHONG_TOA') throw new Error('ACCOUNT_FROZEN: Mở phong tỏa trước khi đóng tài khoản.')
    if (account.status === 'DONG') throw new Error('ACCOUNT_CLOSED: Tài khoản đã đóng.')
    if (account.type === 'TIET_KIEM') {
      if (!account.maturityDate || account.maturityDate > today()) throw new Error('TERM_NOT_REACHED: Tài khoản tiết kiệm chưa đến ngày đáo hạn.')
      const requiredEod = addBusinessDays(account.maturityDate, -1)
      if (!this.store.state.eodRuns.some((item) => item.date === requiredEod && item.status === 'HOAN_TAT')) throw new Error('INTEREST_PENDING: Chưa chốt sổ ngày trước đáo hạn.')
    }
    const target = targetAccountId ? this.store.customerAccountById(targetAccountId) : undefined
    if (payout === 'TRANSFER') {
      if (!target || target.id === account.id) throw new Error('SAME_ACCOUNT: Chọn tài khoản nhận khác tài khoản tất toán.')
      if (target.customerId !== account.customerId || target.type !== 'THANH_TOAN' || target.status !== 'HOAT_DONG') throw new Error('ACCOUNT_TYPE_NOT_ALLOWED: Tài khoản nhận phải là tài khoản thanh toán đang hoạt động của cùng khách hàng.')
    }
    const amount = account.balance
    const cash = payout === 'CASH' ? this.store.cashAccount(actor.branchId) : undefined
    if (cash && -cash.balance < amount) throw new Error('CASH_INSUFFICIENT: Quỹ tiền mặt chi nhánh không đủ.')
    if (amount > 0 && payout === 'CASH' && !cash) throw new Error('CASH_INSUFFICIENT: Chi nhánh chưa có quỹ tiền mặt.')
    return this.store.atomic(() => {
      if (amount > 0) {
        const postings = payout === 'CASH'
          ? [{ accountId: account.id, side: 'NO' as const, amount }, { accountId: cash!.id, side: 'CO' as const, amount }]
          : [{ accountId: account.id, side: 'NO' as const, amount }, { accountId: target!.id, side: 'CO' as const, amount }]
        this.store.recordTransaction(actor, { type: 'TAT_TOAN', sourceAccountId: account.id, targetAccountId: payout === 'CASH' ? null : target!.id, amount, description: payout === 'CASH' ? 'Tất toán chi tiền mặt' : 'Tất toán chuyển khoản', referenceCode, branchId: actor.branchId, postings })
      }
      const oldValue = { trang_thai: account.status, so_du: amount }
      account.balance = 0; account.status = 'DONG'; account.closedAt = today()
      this.store.addAudit(actor, 'TAI_KHOAN', account.id, 'UPDATE', oldValue, { trang_thai: account.status, so_du: account.balance, ngay_dong: account.closedAt })
      this.store.saveIdempotency(referenceCode, 'CLOSE_ACCOUNT', actor.userId, fingerprint, account.id)
      return structuredClone(account)
    })
  }
}
