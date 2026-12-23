import type { AccountTypeConfig, Branch, DailyReportRow, DashboardSummary, InterestRate, LedgerPosting, ReconciliationIssue, ReconciliationResult, ReportFilters, ReportId, ReportOverview, ReportPage, ReportRow, Transaction, TransactionFilter, UserSession } from '../../types/bank'
import type { ReportService } from '../interfaces/ReportService'
import { MockStateStore } from './MockStateStore'
import { businessDate, isBusinessDate } from '../../utils/businessDate'
import { hasValidStructure } from './ledgerValidation'

const isoDay = businessDate
function delta(side: LedgerPosting['side'], amount: number) { return side === 'CO' ? amount : -amount }
function transactionDate(transaction: Transaction) { return transaction.postedDate ?? isoDay(new Date(transaction.createdAt)) }

function paginate(reportId: ReportId, rows: ReportRow[], filter: ReportFilters): ReportPage {
  const pageSize = Math.min(100, Math.max(1, Math.trunc(filter.pageSize ?? 10)))
  const page = Math.max(1, Math.trunc(filter.page ?? 1))
  const query = filter.query?.trim().toLocaleLowerCase('vi') ?? ''
  const filtered = rows.filter((row) => {
    const values = Object.entries(row)
    if (query && !values.some(([key, value]) => key !== 'id' && String(value ?? '').toLocaleLowerCase('vi').includes(query))) return false
    const date = String(row.ngayHachToan ?? row.ngay ?? row.ngayMo ?? row.ngayTao ?? row.thoiGian ?? '')
    if (filter.from && date && date.slice(0, 10) < filter.from) return false
    if (filter.to && date && date.slice(0, 10) > filter.to) return false
    if (filter.status && filter.status !== 'ALL' && row.trangThai !== undefined && String(row.trangThai ?? '') !== filter.status) return false
    if (filter.type && filter.type !== 'ALL' && (row.loaiGd !== undefined || row.maLoai !== undefined || row.loaiTaiKhoan !== undefined) && String(row.loaiGd ?? row.maLoai ?? row.loaiTaiKhoan ?? '') !== filter.type) return false
    if (filter.currency && filter.currency !== 'ALL' && row.tienTe !== undefined && String(row.tienTe) !== filter.currency) return false
    if (filter.branchId && filter.branchId !== 'ALL' && row.cnId !== undefined && String(row.cnId ?? '') !== filter.branchId) return false
    if (filter.accountId && filter.accountId !== 'ALL' && row.tkId !== undefined && String(row.tkId ?? '') !== filter.accountId) return false
    return true
  })
  const start = (page - 1) * pageSize
  return { reportId, page, pageSize, totalCount: filtered.length, rows: filtered.slice(start, start + pageSize) }
}

export class MockReportService implements ReportService {
  constructor(private readonly store: MockStateStore) {}

  private reportingBranch(transaction: Transaction): string | null {
    const cashBranches = (transaction.postings ?? []).flatMap((posting) => {
      const account = this.store.internalAccount(posting.accountId)
      return account?.purpose === 'QUY_TIEN_MAT' ? [account.branchId] : []
    }).sort()
    return cashBranches.at(-1) ?? transaction.branchId ?? null
  }

  async dashboard(actor: UserSession): Promise<DashboardSummary> {
    this.store.assertActor(actor, ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN'])
    const scope = this.store.branchScope(actor.branchId)
    const teller = actor.role === 'GIAO_DICH_VIEN'
    const customers = teller ? this.store.state.customers.filter((item) => scope.has(item.branchId ?? '')) : this.store.state.customers
    const accounts = teller ? this.store.state.accounts.filter((item) => scope.has(item.branchId ?? '')) : this.store.state.accounts
    const transactions = teller ? this.store.state.transactions.filter((item) => scope.has(item.branchId ?? '')) : this.store.state.transactions
    const successful = transactions.filter((item) => item.status === 'THANH_CONG' && item.type !== 'HOAN_TAC')
    const recentSixMonths = Array.from({ length: 6 }, (_, index) => {
      const date = new Date(); date.setDate(1); date.setMonth(date.getMonth() - 5 + index)
      const label = date.toLocaleDateString('vi-VN', { month: 'short' }).replace('.', '')
      const monthTransactions = successful.filter((item) => (item.postedDate ?? item.createdAt.slice(0, 10)).slice(0, 7) === isoDay(date).slice(0, 7))
      return {
        label,
        deposits: monthTransactions.filter((item) => item.type === 'NAP_TIEN').reduce((sum, item) => sum + item.amount, 0),
        withdrawals: monthTransactions.filter((item) => item.type === 'RUT_TIEN').reduce((sum, item) => sum + item.amount, 0),
        transfers: monthTransactions.filter((item) => item.type === 'CHUYEN_TIEN').reduce((sum, item) => sum + item.amount, 0),
      }
    })
    const sum = (type: Transaction['type']) => successful.filter((item) => item.type === type).reduce((total, item) => total + item.amount, 0)
    return {
      customerCount: customers.length,
      accountCount: accounts.length,
      transactionCount: transactions.length,
      transactionVolume: successful.reduce((total, item) => total + item.amount, 0),
      deposits: sum('NAP_TIEN'), withdrawals: sum('RUT_TIEN'), transfers: sum('CHUYEN_TIEN'), chart: recentSixMonths,
    }
  }

  async dailyReport(actor: UserSession, filter: TransactionFilter): Promise<DailyReportRow[]> {
    this.store.assertActor(actor, ['KIEM_TOAN_VIEN'])
    if (!filter.from || !filter.to || !isBusinessDate(filter.from) || !isBusinessDate(filter.to) || filter.from > filter.to) throw new Error('INVALID_REQUEST: Nhập khoảng ngày hợp lệ, với ngày bắt đầu không sau ngày kết thúc.')
    const days = Math.round((Date.parse(`${filter.to}T00:00:00Z`) - Date.parse(`${filter.from}T00:00:00Z`)) / 86_400_000) + 1
    if (days > 366) throw new Error('INVALID_REQUEST: Khoảng báo cáo không được vượt quá 366 ngày.')
    const branches = new Map(this.store.state.branches.map((item) => [item.id, item.name]))
    const grouped = new Map<string, DailyReportRow>()
    for (const transaction of this.store.state.transactions) {
      const date = transactionDate(transaction)
      // Cash reports follow the cash ledger account, including cross-branch deposits.
      const branchId = this.reportingBranch(transaction) ?? ''
      if (date < filter.from || date > filter.to || filter.branchId && filter.branchId !== 'ALL' && branchId !== filter.branchId || filter.type && filter.type !== 'ALL' && transaction.type !== filter.type) continue
      const category: DailyReportRow['category'] = transaction.type === 'HOAN_TAC' ? 'GIAO_DICH_HOAN_TAC' : transaction.status === 'DA_HOAN_TAC' ? 'DA_HOAN_TAC' : 'GIAO_DICH'
      const key = `${date}|${transaction.type}|${branchId}|${category}`
      const row = grouped.get(key) ?? { date, type: transaction.type, branchId, branchName: branches.get(branchId) ?? 'Chưa xác định chi nhánh', count: 0, totalAmount: 0, category }
      row.count += 1; row.totalAmount += transaction.amount; grouped.set(key, row)
    }
    return [...grouped.values()].sort((a, b) => b.date.localeCompare(a.date) || a.type.localeCompare(b.type) || a.branchName.localeCompare(b.branchName))
  }

  async overview(actor: UserSession, filter: Pick<ReportFilters, 'from' | 'to' | 'branchId'>): Promise<ReportOverview> {
    this.store.assertActor(actor, ['KIEM_TOAN_VIEN'])
    if (filter.from && filter.to && filter.from > filter.to) throw new Error('INVALID_REQUEST: Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.')
    const matches = (transaction: Transaction) => {
      const date = transactionDate(transaction)
      return (!filter.from || date >= filter.from) && (!filter.to || date <= filter.to)
        && (!filter.branchId || filter.branchId === 'ALL' || this.reportingBranch(transaction) === filter.branchId)
    }
    const transactions = this.store.state.transactions.filter(matches)
    const byDay = new Map<string, { date: string; count: number; totalAmount: number }>()
    const byType = new Map<string, { type: string; count: number; totalAmount: number }>()
    const byBranch = new Map<string, { branchId: string | null; branchName: string; count: number; totalAmount: number }>()
    for (const transaction of transactions) {
      const date = transactionDate(transaction)
      const day = byDay.get(date) ?? { date, count: 0, totalAmount: 0 }
      day.count += 1; day.totalAmount += transaction.amount; byDay.set(date, day)
      const type = byType.get(transaction.type) ?? { type: transaction.type, count: 0, totalAmount: 0 }
      type.count += 1; type.totalAmount += transaction.amount; byType.set(transaction.type, type)
      const branchId = this.reportingBranch(transaction)
      const branch = byBranch.get(branchId ?? 'NULL') ?? { branchId, branchName: branchId ? this.store.state.branches.find((item) => item.id === branchId)?.name ?? branchId : 'Chưa xác định chi nhánh', count: 0, totalAmount: 0 }
      branch.count += 1; branch.totalAmount += transaction.amount; byBranch.set(branchId ?? 'NULL', branch)
    }
    const accounts = this.store.state.accounts.filter((account) => !filter.branchId || filter.branchId === 'ALL' || (account.branchId ?? '') === filter.branchId)
    const customers = this.store.state.customers.filter((customer) => !filter.branchId || filter.branchId === 'ALL' || (customer.branchId ?? '') === filter.branchId)
    return {
      customerCount: customers.length,
      accountCount: accounts.length,
      totalBalance: accounts.reduce((sum, account) => sum + account.balance, 0),
      transactionCount: transactions.length,
      transactionsByDay: [...byDay.values()].sort((a, b) => a.date.localeCompare(b.date)),
      transactionsByType: [...byType.values()].sort((a, b) => a.type.localeCompare(b.type)),
      transactionsByBranch: [...byBranch.values()].sort((a, b) => a.branchName.localeCompare(b.branchName)),
    }
  }

  async query(actor: UserSession, reportId: ReportId, filter: ReportFilters): Promise<ReportPage> {
    this.store.assertActor(actor, ['KIEM_TOAN_VIEN'])
    if (filter.from && !isBusinessDate(filter.from) || filter.to && !isBusinessDate(filter.to)) throw new Error('INVALID_REQUEST: Ngày báo cáo không hợp lệ.')
    if (filter.from && filter.to) {
      if (filter.from > filter.to) throw new Error('INVALID_REQUEST: Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.')
      const span = Math.ceil((new Date(`${filter.to}T00:00:00Z`).getTime() - new Date(`${filter.from}T00:00:00Z`).getTime()) / 86_400_000) + 1
      if (span > 366) throw new Error('INVALID_REQUEST: Khoảng báo cáo không được vượt quá 366 ngày.')
    }
    const branches = new Map(this.store.state.branches.map((item) => [item.id, item.name]))
    const customers = new Map(this.store.state.customers.map((item) => [item.id, item]))
    const accounts = new Map(this.store.state.accounts.map((item) => [item.id, item]))
    const transactions = this.store.state.transactions
    const aggregateByReportingBranch = reportId === 'transactions-by-day' || reportId === 'transactions-by-branch'
    const filteredTransactions = transactions.filter((transaction) => {
      const date = transactionDate(transaction)
      return (!filter.from || date >= filter.from) && (!filter.to || date <= filter.to)
        && (!filter.branchId || filter.branchId === 'ALL' || (aggregateByReportingBranch ? this.reportingBranch(transaction) : transaction.branchId) === filter.branchId)
        && (!filter.status || filter.status === 'ALL' || transaction.status === filter.status)
        && (!filter.type || filter.type === 'ALL' || transaction.type === filter.type)
    })
    let rows: ReportRow[] = []

    switch (reportId) {
      case 'customers':
        rows = this.store.state.customers.filter((item) => (!filter.branchId || filter.branchId === 'ALL' || (item.branchId ?? '') === filter.branchId) && (!filter.status || filter.status === 'ALL' || item.status === filter.status)).map((item) => ({ id: item.id, khId: item.id, hoTen: item.fullName, cnId: item.branchId ?? null, chiNhanh: item.branch, trangThai: item.status, ngayTao: item.createdAt.slice(0, 10) }))
        break
      case 'customers-by-branch': {
        const grouped = new Map<string, ReportRow>()
        for (const customer of this.store.state.customers.filter((item) => !filter.branchId || filter.branchId === 'ALL' || (item.branchId ?? '') === filter.branchId)) {
          const cnId = customer.branchId ?? null; const key = cnId ?? 'NULL'
          const row = grouped.get(key) ?? { id: key, cnId, chiNhanh: cnId ? branches.get(cnId) ?? cnId : 'Chưa xác định chi nhánh', soKhachHang: 0 }
          row.soKhachHang = Number(row.soKhachHang) + 1; grouped.set(key, row)
        }
        rows = [...grouped.values()]
        break
      }
      case 'accounts':
        rows = this.store.state.accounts.map((item) => ({ id: item.id, tkId: item.id, soTaiKhoan: item.number, khId: item.customerId, hoTen: customers.get(item.customerId)?.fullName ?? 'Không rõ', maLoai: item.type, cnId: item.branchId ?? null, chiNhanh: item.branchId ? branches.get(item.branchId) ?? item.branchId : 'Chưa xác định chi nhánh', soDu: item.balance, tienTe: item.currency, trangThai: item.status, ngayMo: item.openedAt, ngayDong: item.closedAt ?? null }))
        break
      case 'balances-by-status-currency': {
        const grouped = new Map<string, ReportRow>()
        for (const account of this.store.state.accounts.filter((item) => (!filter.branchId || filter.branchId === 'ALL' || (item.branchId ?? '') === filter.branchId) && (!filter.status || filter.status === 'ALL' || item.status === filter.status) && (!filter.currency || filter.currency === 'ALL' || item.currency === filter.currency))) {
          const key = `${account.status}|${account.currency}`
          const row = grouped.get(key) ?? { id: key, trangThai: account.status, tienTe: account.currency, soTaiKhoan: 0, tongSoDu: 0 }
          row.soTaiKhoan = Number(row.soTaiKhoan) + 1; row.tongSoDu = Number(row.tongSoDu) + account.balance; grouped.set(key, row)
        }
        rows = [...grouped.values()]
        break
      }
      case 'accounts-by-type': {
        const grouped = new Map<string, ReportRow>()
        for (const account of this.store.state.accounts.filter((item) => (!filter.branchId || filter.branchId === 'ALL' || (item.branchId ?? '') === filter.branchId) && (!filter.type || filter.type === 'ALL' || item.type === filter.type) && (!filter.status || filter.status === 'ALL' || item.status === filter.status))) {
          const key = account.type
          const row = grouped.get(key) ?? { id: key, maLoai: key, soTaiKhoan: 0, tongSoDu: 0 }
          row.soTaiKhoan = Number(row.soTaiKhoan) + 1; row.tongSoDu = Number(row.tongSoDu) + account.balance; grouped.set(key, row)
        }
        rows = [...grouped.values()]
        break
      }
      case 'transactions':
        rows = filteredTransactions.map((item) => ({ id: item.id, gdId: item.id, maThamChieu: item.referenceCode ?? item.code, loaiGd: item.type, trangThai: item.status, soTien: item.amount, thoiGian: item.createdAt, ngayHachToan: transactionDate(item), cnId: item.branchId ?? null, chiNhanh: item.branchId ? branches.get(item.branchId) ?? item.branchId : 'Chưa xác định chi nhánh', moTa: item.description }))
        break
      case 'transactions-by-type':
      case 'transactions-by-status':
      case 'transactions-by-day':
      case 'transactions-by-branch': {
        const grouped = new Map<string, ReportRow>()
        for (const transaction of filteredTransactions) {
          const date = transactionDate(transaction); const branchId = aggregateByReportingBranch ? this.reportingBranch(transaction) : transaction.branchId ?? null
          const key = reportId === 'transactions-by-type' ? transaction.type
            : reportId === 'transactions-by-status' ? transaction.status
              : reportId === 'transactions-by-day' ? `${date}|${transaction.type}|${transaction.status}|${branchId ?? 'NULL'}`
                : branchId ?? 'NULL'
          const dimensions: Record<string, string | number | null> = reportId === 'transactions-by-type' ? { loaiGd: transaction.type }
            : reportId === 'transactions-by-status' ? { trangThai: transaction.status }
              : reportId === 'transactions-by-day' ? { ngayHachToan: date, loaiGd: transaction.type, trangThai: transaction.status, cnId: branchId }
                : { cnId: branchId, chiNhanh: branchId ? branches.get(branchId) ?? branchId : 'Chưa xác định chi nhánh' }
          const row: ReportRow = grouped.get(key) ?? { id: key, ...dimensions, soGiaoDich: 0, tongSoTien: 0 }
          row.soGiaoDich = Number(row.soGiaoDich) + 1; row.tongSoTien = Number(row.tongSoTien) + transaction.amount; grouped.set(key, row)
        }
        rows = [...grouped.values()]
        break
      }
      case 'account-statement': {
        if (!filter.accountId || filter.accountId === 'ALL') return paginate(reportId, [], filter)
        const accountId = filter.accountId
        const relevant = transactions.flatMap((transaction) => (transaction.postings ?? []).flatMap((posting, index) => posting.accountId === accountId ? [{ transaction, posting, index }] : []))
          .sort((a, b) => transactionDate(a.transaction).localeCompare(transactionDate(b.transaction)) || a.transaction.createdAt.localeCompare(b.transaction.createdAt) || a.transaction.id.localeCompare(b.transaction.id) || a.index - b.index)
        let balance = this.store.state.openingBalances[accountId] ?? 0
        rows = relevant.map(({ transaction, posting, index }) => {
          balance += delta(posting.side, posting.amount)
          return { id: `${transaction.id}-${index}`, tkId: accountId, gdId: transaction.id, ngayHachToan: transactionDate(transaction), thoiGian: transaction.createdAt, loaiGd: transaction.type, trangThai: transaction.status, maThamChieu: transaction.referenceCode ?? transaction.code, loaiButToan: posting.side, soTien: posting.amount, soDuSau: balance, moTa: transaction.description }
        })
        break
      }
      case 'end-of-day-balances':
        const internalAccounts = new Map(this.store.state.internalAccounts.map((item) => [item.id, item]))
        rows = this.store.state.dailySnapshots.filter((snapshot) => {
          const account = accounts.get(snapshot.accountId)
          const internal = internalAccounts.get(snapshot.accountId)
          return (!filter.branchId || filter.branchId === 'ALL' || (account?.branchId ?? internal?.branchId ?? '') === filter.branchId)
            && (!filter.status || filter.status === 'ALL' || (account?.status ?? internal?.status) === filter.status)
        }).map((snapshot, index) => {
          const account = accounts.get(snapshot.accountId)
          const internal = internalAccounts.get(snapshot.accountId)
          const branchId = account?.branchId ?? internal?.branchId ?? null
          return { id: `${snapshot.accountId}-${snapshot.date}-${index}`, tkId: snapshot.accountId, soTaiKhoan: account?.number ?? internal?.number ?? snapshot.accountId, khId: account?.customerId ?? null, hoTen: account ? customers.get(account.customerId)?.fullName ?? null : internal?.purpose ?? 'Tài khoản nội bộ', ngay: snapshot.date, soDuCuoi: snapshot.balance, tienTe: account?.currency ?? 'VND', trangThai: account?.status ?? internal?.status ?? 'HOAT_DONG', cnId: branchId }
        })
        break
    }
    return paginate(reportId, rows, filter)
  }

  async reconcile(actor: UserSession, branchId: string | 'ALL' = 'ALL'): Promise<ReconciliationResult> {
    this.store.assertActor(actor, ['KIEM_TOAN_VIEN'])
    const issues: ReconciliationIssue[] = []
    const isAll = branchId === 'ALL'
    if (!isAll && !this.store.state.branches.some((item) => item.id === branchId)) throw new Error('INVALID_REQUEST: Không tìm thấy chi nhánh.')
    const internal = this.store.state.internalAccounts.filter((item) => isAll || item.branchId === branchId)
    const customerAccounts = this.store.state.accounts.filter((item) => isAll || item.branchId === branchId)
    const allBalances = [...customerAccounts.map((item) => [item.id, item.balance] as const), ...internal.map((item) => [item.id, item.balance] as const)]
    const totalSystemBalance = allBalances.reduce((sum, item) => sum + item[1], 0)
    const scopedIds = new Set(allBalances.map(([id]) => id))
    const transactions = this.store.state.transactions.filter((item) => isAll || (item.postings ?? []).some((posting) => scopedIds.has(posting.accountId)))
    let debitTotal = 0, creditTotal = 0
    for (const transaction of transactions) {
      const postings = transaction.postings ?? []
      const debit = postings.filter((item) => item.side === 'NO').reduce((sum, item) => sum + item.amount, 0)
      const credit = postings.filter((item) => item.side === 'CO').reduce((sum, item) => sum + item.amount, 0)
      debitTotal += postings.filter((item) => item.side === 'NO' && (isAll || scopedIds.has(item.accountId))).reduce((sum, item) => sum + item.amount, 0)
      creditTotal += postings.filter((item) => item.side === 'CO' && (isAll || scopedIds.has(item.accountId))).reduce((sum, item) => sum + item.amount, 0)
      if (postings.length < 2 || debit !== credit) issues.push({ code: 'LEDGER_NOT_BALANCED', title: `Giao dịch ${transaction.code} không cân`, detail: isAll ? `Nợ ${debit.toLocaleString('vi-VN')} VND, Có ${credit.toLocaleString('vi-VN')} VND.` : 'Tổng bút toán Nợ và Có của giao dịch không khớp.' })
      if (!hasValidStructure(transaction, this.store.state.accounts, this.store.state.internalAccounts, this.store.state.transactions)) {
        issues.push({ code: 'TRANSACTION_STRUCTURE', title: `Giao dịch ${transaction.code} sai cấu trúc`, detail: 'Các dòng Nợ/Có không khớp loại giao dịch, số tiền hoặc giao dịch gốc.' })
      }
    }
    const movement = new Map<string, number>()
    for (const transaction of this.store.state.transactions) for (const posting of transaction.postings ?? []) movement.set(posting.accountId, (movement.get(posting.accountId) ?? 0) + delta(posting.side, posting.amount))
    for (const [id, balance] of allBalances) {
      const expected = (this.store.state.openingBalances[id] ?? 0) + (movement.get(id) ?? 0)
      if (balance !== expected) issues.push({ code: 'ACCOUNT_BALANCE_MISMATCH', title: `Số dư tài khoản ${id} lệch sổ cái`, detail: `Sổ cái ${expected.toLocaleString('vi-VN')} VND, số dư hiện tại ${balance.toLocaleString('vi-VN')} VND.` })
    }
    if (isAll && totalSystemBalance !== 0) issues.push({ code: 'SYSTEM_TOTAL_NOT_ZERO', title: 'Tổng số dư toàn hệ thống khác 0', detail: `Tổng hiện tại ${totalSystemBalance.toLocaleString('vi-VN')} VND.` })
    for (const account of customerAccounts) {
      const activeFreezes = this.store.state.freezes.filter((item) => item.accountId === account.id && !item.endedAt).length
      if (activeFreezes !== (account.status === 'PHONG_TOA' ? 1 : 0)) issues.push({ code: 'FREEZE_STATUS_MISMATCH', title: `Trạng thái phong tỏa của ${account.id} không khớp`, detail: 'Tài khoản phong tỏa phải có đúng một bản ghi PHONG_TOA đang mở.' })
      if (account.type === 'TIET_KIEM' && (!account.termMonths || account.annualRate === undefined || !account.maturityDate)) issues.push({ code: 'SAVINGS_METADATA_MISSING', title: `Thiếu thông tin tiết kiệm cho ${account.id}`, detail: 'Tài khoản tiết kiệm cần kỳ hạn, lãi suất và ngày đáo hạn.' })
    }
    for (const branch of this.store.state.branches.filter((item) => isAll || item.id === branchId)) if (internal.filter((item) => item.branchId === branch.id && item.purpose === 'QUY_TIEN_MAT').length !== 1) issues.push({ code: 'BRANCH_CASH_ACCOUNT_COUNT', title: `Số lượng quỹ tiền mặt tại ${branch.name} không đúng`, detail: 'Mỗi chi nhánh cần có đúng một tài khoản quỹ nội bộ.' })
    if (isAll || branchId === 'BR-HQ') for (const purpose of ['THU_PHI', 'CHI_LAI', 'NGUON_VON'] as const) if (!internal.some((item) => item.branchId === 'BR-HQ' && item.purpose === purpose)) issues.push({ code: 'HQ_INTERNAL_ACCOUNT_MISSING', title: `Thiếu tài khoản nội bộ ${purpose}`, detail: 'Hội sở cần đủ tài khoản thu phí, chi lãi và nguồn vốn.' })
    for (const snapshot of this.store.state.dailySnapshots) {
      if (!isAll && !scopedIds.has(snapshot.accountId)) continue
      const expected = (this.store.state.openingBalances[snapshot.accountId] ?? 0) + this.store.state.transactions.filter((transaction) => (transaction.postedDate ?? transaction.createdAt.slice(0, 10)) <= snapshot.date).flatMap((transaction) => transaction.postings ?? []).filter((posting) => posting.accountId === snapshot.accountId).reduce((sum, posting) => sum + delta(posting.side, posting.amount), 0)
      if (snapshot.balance !== expected) issues.push({ code: 'DAILY_BALANCE_MISMATCH', title: `Số dư cuối ngày của ${snapshot.accountId} lệch`, detail: `${snapshot.date}: lưu ${snapshot.balance.toLocaleString('vi-VN')} VND, sổ cái ${expected.toLocaleString('vi-VN')} VND.` })
    }
    for (const run of this.store.state.eodRuns.filter((item) => item.status === 'HOAN_TAT')) {
      const eligible = [
        ...customerAccounts.filter((item) => item.openedAt.slice(0, 10) <= run.date && (!item.closedAt || item.closedAt.slice(0, 10) >= run.date)).map((item) => item.id),
        ...internal.map((item) => item.id),
      ]
      for (const id of eligible) {
        const count = this.store.state.dailySnapshots.filter((item) => item.accountId === id && item.date === run.date).length
        if (count !== 1) issues.push({ code: 'DAILY_SNAPSHOT_COUNT', title: `Ảnh chụp số dư ${id} không đúng`, detail: `${run.date}: cần đúng một bản ghi chốt số dư, hiện có ${count}.` })
      }
    }
    return { scope: isAll ? 'Toàn hệ thống' : this.store.state.branches.find((item) => item.id === branchId)?.name ?? branchId, checkedAt: new Date().toISOString(), status: issues.length ? 'CHENH_LECH' : 'CAN', totalSystemBalance, debitTotal, creditTotal, transactionCount: transactions.length, issues }
  }

  async getAccountTypes(actor: UserSession): Promise<AccountTypeConfig[]> {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    return structuredClone(this.store.state.accountTypes)
  }

  async getInterestRates(actor: UserSession): Promise<InterestRate[]> {
    this.store.assertActor(actor, ['QUAN_TRI_VIEN'])
    return structuredClone(this.store.state.interestRates.sort((a, b) => a.effectiveFrom.localeCompare(b.effectiveFrom) || a.termMonths - b.termMonths))
  }

  async getBranches(actor: UserSession): Promise<Branch[]> {
    this.store.assertActor(actor)
    return structuredClone(this.store.state.branches)
  }
}
