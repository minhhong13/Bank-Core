import type { EodProgress, EodRun, UserSession } from '../../types/bank'
import type { EodService } from '../interfaces/EodService'
import { MockStateStore } from './MockStateStore'
import { addBusinessDays, businessDate, isBusinessDate } from '../../utils/businessDate'

const today = businessDate
function balanceAt(store: MockStateStore, accountId: string, date: string) {
  return (store.state.openingBalances[accountId] ?? 0) + store.state.transactions.filter((item) => (item.postedDate ?? item.createdAt.slice(0, 10)) <= date).flatMap((item) => item.postings ?? []).filter((item) => item.accountId === accountId).reduce((sum, item) => sum + (item.side === 'CO' ? item.amount : -item.amount), 0)
}

export class MockEodService implements EodService {
  constructor(private readonly store: MockStateStore) {}

  async listRuns(actor: UserSession) {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    return structuredClone(this.store.state.eodRuns.sort((a, b) => b.date.localeCompare(a.date)))
  }

  async run(actor: UserSession, date: string, onProgress?: (progress: EodProgress) => void) {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    if (!isBusinessDate(date) || date < this.store.state.activityStartDate || date >= today()) throw new Error('EOD_NOT_ALLOWED: Chỉ chốt ngày hợp lệ đã kết thúc, từ ngày bắt đầu hoạt động trở đi.')
    const existing = this.store.state.eodRuns.find((item) => item.date === date)
    if (existing?.status === 'HOAN_TAT') throw new Error('EOD_ALREADY_RUN: Ngày này đã hoàn tất, không thể chạy lại.')
    if (existing?.status === 'DANG_CHAY') throw new Error('EOD_NOT_ALLOWED: Ngày này đang có phiên chốt sổ.')
    const previous = addBusinessDays(date, -1)
    if (date !== this.store.state.activityStartDate && !this.store.state.eodRuns.some((item) => item.date === previous && item.status === 'HOAN_TAT')) throw new Error('EOD_NOT_ALLOWED: Ngày trước đó chưa chốt sổ HOAN_TAT.')
    const run: EodRun = existing ?? { date, status: 'DANG_CHAY', phase: 'TINH_LAI', startedAt: new Date().toISOString(), finishedAt: null, accountsProcessed: 0, errors: [], actorName: actor.displayName }
    run.status = 'DANG_CHAY'; run.phase = 'TINH_LAI'; run.startedAt = new Date().toISOString(); run.finishedAt = null; run.errors = []; run.accountsProcessed = 0; run.actorName = actor.displayName
    if (!existing) this.store.state.eodRuns.unshift(run)
    this.store.persist()
    const savings = this.store.state.accounts.filter((item) => item.type === 'TIET_KIEM' && item.openedAt <= date && (item.maturityDate ?? '') > date)
    let processed = 0
    const interestAccount = this.store.state.internalAccounts.find((item) => item.branchId === 'BR-HQ' && item.purpose === 'CHI_LAI')
    for (const account of savings) {
      try {
        if (!account.principal || account.annualRate === undefined) throw new Error(`Thiếu gốc hoặc lãi suất của ${account.id}.`)
        const reference = `LAI-${date.replaceAll('-', '')}-${account.id}`
        const priorInterest = this.store.state.transactions.find((item) => item.referenceCode === reference)
        const interest = Math.round(account.principal * account.annualRate / 100 / 365)
        if (!priorInterest && interest >= 1) {
          if (!interestAccount) throw new Error('Thiếu tài khoản CHI_LAI tại hội sở.')
          this.store.recordTransaction(actor, { type: 'TINH_LAI', sourceAccountId: interestAccount.id, targetAccountId: account.id, amount: interest, description: `Lãi đơn ngày ${date}`, referenceCode: reference, branchId: 'BR-HQ', postedDate: date, postings: [{ accountId: interestAccount.id, side: 'NO', amount: interest }, { accountId: account.id, side: 'CO', amount: interest }] })
        }
      } catch (cause) { run.errors.push(cause instanceof Error ? cause.message : 'Lỗi tính lãi.') }
      processed += 1; run.accountsProcessed = processed
      onProgress?.({ phase: 'TINH_LAI', accountsProcessed: processed, totalAccounts: savings.length, message: `Đã tính lãi ${processed}/${savings.length} tài khoản tiết kiệm.` })
      this.store.persist(); await new Promise((resolve) => setTimeout(resolve, 25))
    }
    if (run.errors.length) {
      run.status = 'CO_LOI'; run.finishedAt = new Date().toISOString(); this.store.persist(); return structuredClone(run)
    }

    run.phase = 'CHOT_SO_DU'; run.accountsProcessed = 0; this.store.persist()
    const eligible = [
      ...this.store.state.accounts.filter((item) => item.openedAt <= date && (!item.closedAt || item.closedAt >= date)).map((item) => item.id),
      ...this.store.state.internalAccounts.map((item) => item.id),
    ]
    for (const [index, accountId] of eligible.entries()) {
      const snapshot = this.store.state.dailySnapshots.find((item) => item.accountId === accountId && item.date === date)
      const value = balanceAt(this.store, accountId, date)
      if (snapshot) snapshot.balance = value
      else this.store.state.dailySnapshots.push({ accountId, date, balance: value })
      run.accountsProcessed = index + 1
      onProgress?.({ phase: 'CHOT_SO_DU', accountsProcessed: index + 1, totalAccounts: eligible.length, message: `Đã chốt số dư ${index + 1}/${eligible.length} tài khoản.` })
      this.store.persist(); await new Promise((resolve) => setTimeout(resolve, 15))
    }
    run.status = 'HOAN_TAT'; run.finishedAt = new Date().toISOString(); this.store.persist()
    return structuredClone(run)
  }
}
