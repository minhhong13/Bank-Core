import { useEffect, useMemo, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import { formatCurrency, formatDate, formatDateTime, transactionTypeLabel } from '../utils/format'
import { dataSource, writesAvailable } from '../services/serviceFactory'
import { branchDefinitions } from '../constants/branches'
import type { Account, FreezeHistoryEntry, StatementEntry } from '../types/bank'

const PAGE_SIZE = 10
const accountTypeLabels = { THANH_TOAN: 'Thanh toán', TIET_KIEM: 'Tiết kiệm' } as const
const accountStatusLabels = { HOAT_DONG: 'Hoạt động', PHONG_TOA: 'Phong tỏa', DONG: 'Đã đóng' } as const

export function AccountsPage() {
  const { accounts, customers, branches, services, notify, loading: dataLoading, dataErrors, refresh } = useBankData()
  const [customerId, setCustomerId] = useState('')
  const [type, setType] = useState<'THANH_TOAN' | 'TIET_KIEM'>('THANH_TOAN')
  const [term, setTerm] = useState<1 | 3 | 6 | 12>(12)
  const [deposit, setDeposit] = useState(0)
  const [error, setError] = useState('')
  const [reason, setReason] = useState('')
  const [search, setSearch] = useState('')
  const [typeFilter, setTypeFilter] = useState<'ALL' | 'THANH_TOAN' | 'TIET_KIEM'>('ALL')
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'HOAT_DONG' | 'PHONG_TOA' | 'DONG'>('ALL')
  const [payoutNumber, setPayoutNumber] = useState('')
  const [saving, setSaving] = useState(false)
  const [busyAccount, setBusyAccount] = useState<string | null>(null)
  const [result, setResult] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [statement, setStatement] = useState<StatementEntry[]>([])
  const [statementLoading, setStatementLoading] = useState(false)
  const [statementError, setStatementError] = useState('')
  const [statementPage, setStatementPage] = useState(1)
  const [freezeHistory, setFreezeHistory] = useState<FreezeHistoryEntry[] | null>(null)
  const [freezeLoading, setFreezeLoading] = useState(false)
  const [freezeError, setFreezeError] = useState('')
  const [page, setPage] = useState(1)

  const branchName = (branchId?: string) => {
    if (!branchId) return 'Chưa có dữ liệu chi nhánh'
    const fromState = branches.find((b) => b.id === branchId)?.name
    if (fromState) return fromState
    return dataSource === 'mock' ? (branchDefinitions.find((b) => b.id === branchId)?.name ?? branchId) : `Chi nhánh #${branchId}`
  }

  useEffect(() => {
    setStatement([])
    setStatementError('')
    setStatementPage(1)
    setFreezeHistory(null)
    setFreezeError('')
    if (!selectedId) { setStatementLoading(false); return }
    let active = true
    setStatementLoading(true)
    setFreezeLoading(true)
    void services.accounts.getFreezeHistory(selectedId)
      .then((rows) => { if (active) setFreezeHistory(rows) })
      .catch((cause: unknown) => { if (active) setFreezeError(cause instanceof Error ? cause.message : 'Không tải được lịch sử phong tỏa.') })
      .finally(() => { if (active) setFreezeLoading(false) })
    void services.accounts.getStatement(selectedId)
      .then((rows) => { if (active) setStatement(rows) })
      .catch((cause: unknown) => { if (active) setStatementError(cause instanceof Error ? cause.message : 'Không tải được sao kê.') })
      .finally(() => { if (active) setStatementLoading(false) })
    return () => { active = false }
  }, [selectedId, services])

  async function open(event: React.FormEvent) {
    event.preventDefault(); setError('')
    if (!window.confirm('Xác nhận mở tài khoản với thông tin đã nhập?')) return
    setResult(''); setSaving(true)
    try {
      const account = await services.accounts.open({
        customerId,
        type,
        initialDeposit: Number(deposit),
        termMonths: type === 'TIET_KIEM' ? term : undefined,
        referenceCode: crypto.randomUUID(),
      })
      notify(dataSource === 'api' ? 'Đã mở tài khoản' : 'Tài khoản demo đã mở', account.number)
      setResult(`Đã mở tài khoản ${account.number} · ${accountTypeLabels[account.type]}.`)
      setCustomerId(''); setDeposit(0)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không mở được tài khoản.') }
    finally { setSaving(false) }
  }

  async function toggle(id: string, frozen: boolean) {
    const why = reason.trim()
    if (!why) { setError('Nhập lý do trước khi đổi trạng thái.'); return }
    if (!window.confirm(`Xác nhận ${frozen ? 'mở phong tỏa' : 'phong tỏa'} tài khoản?`)) return
    setError(''); setBusyAccount(id)
    try {
      if (frozen) await services.accounts.unfreeze(id, why)
      else await services.accounts.freeze(id, why)
      setReason(''); notify('Đã cập nhật trạng thái', id)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Lỗi cập nhật.') }
    finally { setBusyAccount(null) }
  }

  async function closeCash(id: string) {
    if (!window.confirm('Tất toán tài khoản và chi toàn bộ số dư bằng tiền mặt?')) return
    setError(''); setBusyAccount(id)
    try {
      await services.accounts.close(id, 'CASH', null, crypto.randomUUID())
      notify('Đã tất toán tài khoản', id)
      setResult(`Đã tất toán ${id} bằng tiền mặt.`)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không thể tất toán.') }
    finally { setBusyAccount(null) }
  }

  async function closeTransfer(id: string) {
    const account = accounts.find((item) => item.id === id)
    const target = accounts.find((item) => (item.number === payoutNumber || item.id === payoutNumber)
      && item.id !== id && item.customerId === account?.customerId && item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG')
    if (!target) { setError('Chọn số tài khoản thanh toán đang hoạt động của cùng khách hàng.'); return }
    if (!window.confirm(`Tất toán và chuyển số dư sang ${target.number}?`)) return
    setError(''); setBusyAccount(id)
    try {
      await services.accounts.close(id, 'TRANSFER', target.id, crypto.randomUUID())
      notify('Đã tất toán và chuyển khoản', id)
      setResult(`Đã tất toán ${id} và chuyển số dư sang ${target.number}.`)
      setPayoutNumber('')
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không thể tất toán.') }
    finally { setBusyAccount(null) }
  }

  const rows = useMemo(() => accounts.filter((account) => {
    const matchesSearch = !search
      || account.number.toLowerCase().includes(search.toLowerCase())
      || account.id.toLowerCase().includes(search.toLowerCase())
      || customers.some((customer) => customer.id === account.customerId && customer.fullName.toLowerCase().includes(search.toLowerCase()))
    const matchesType = typeFilter === 'ALL' || account.type === typeFilter
    const matchesStatus = statusFilter === 'ALL' || account.status === statusFilter
    return matchesSearch && matchesType && matchesStatus
  }), [accounts, customers, search, typeFilter, statusFilter])

  const pages = Math.max(1, Math.ceil(rows.length / PAGE_SIZE))
  const pageRows = useMemo(() => rows.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE), [rows, page])
  const selectedAccount = accounts.find((account) => account.id === selectedId) ?? null
  const selectedCustomer = selectedAccount ? customers.find((customer) => customer.id === selectedAccount.customerId) : undefined

  useEffect(() => { setPage(1) }, [search, typeFilter, statusFilter])
  useEffect(() => { if (page > pages) setPage(pages) }, [page, pages])
  useEffect(() => { if (selectedId && !accounts.some((account) => account.id === selectedId)) setSelectedId(null) }, [accounts, selectedId])

  function accountDetails(account: Account) {
    return <section className="customer-detail-card account-detail-card" aria-label={`Chi tiết tài khoản ${account.number}`}>
      <header className="customer-detail-heading"><div><small>CHI TIẾT TÀI KHOẢN</small><h2>{account.number}</h2><p>{account.id} · {accountStatusLabels[account.status]}</p></div><button type="button" aria-label="Đóng chi tiết tài khoản" onClick={() => setSelectedId(null)}>Đóng</button></header>
      <dl className="customer-detail-fields">
        <div><dt>Chủ tài khoản</dt><dd>{selectedCustomer ? `${selectedCustomer.fullName} · ${selectedCustomer.id}` : `Khách hàng #${account.customerId}`}</dd></div>
        <div><dt>Loại tài khoản</dt><dd>{accountTypeLabels[account.type]}</dd></div>
        <div><dt>Chi nhánh</dt><dd>{branchName(account.branchId)}</dd></div>
        <div><dt>Số dư hiện tại</dt><dd>{formatCurrency(account.balance)}</dd></div>
        <div><dt>Ngày mở</dt><dd>{account.openedAt ? formatDate(account.openedAt) : 'Chưa có dữ liệu'}</dd></div>
        <div><dt>Người tạo tài khoản</dt><dd>Chưa có dữ liệu người tạo</dd></div>
        <div><dt>Ngày đóng</dt><dd>{account.status === 'DONG' ? (account.closedAt ? formatDate(account.closedAt) : 'Chưa có dữ liệu ngày đóng') : 'Chưa đóng'}</dd></div>
        {account.type === 'TIET_KIEM' && <>
          <div><dt>Kỳ hạn</dt><dd>{account.termMonths ? `${account.termMonths} tháng` : 'Chưa có dữ liệu'}</dd></div>
          <div><dt>Lãi suất</dt><dd>{account.annualRate !== undefined ? `${account.annualRate}%/năm` : 'Chưa có dữ liệu'}</dd></div>
          <div><dt>Ngày đáo hạn</dt><dd>{account.maturityDate ? formatDate(account.maturityDate) : 'Chưa có dữ liệu'}</dd></div>
          <div><dt>Tiền gốc</dt><dd>{account.principal !== undefined ? formatCurrency(account.principal) : 'Chưa có dữ liệu'}</dd></div>
        </>}
        {account.status === 'PHONG_TOA' && <div><dt>Lý do phong tỏa</dt><dd>{account.freezeReason || 'Chưa có dữ liệu'}</dd></div>}
      </dl>
      <div className="customer-detail-accounts"><h3>Sao kê & lịch sử giao dịch</h3>
        {statementLoading ? <LoadingBlock label="Đang tải sao kê…" /> : statementError ? <p role="alert">{statementError}</p> : statement.length > 0 ? <div className="table-scroll"><table className="data-table"><thead><tr><th>Thời gian</th><th>Mã GD</th><th>Loại</th><th>Nợ/Có</th><th>Số tiền</th><th>Số dư sau</th><th>Trạng thái</th></tr></thead><tbody>
          {statement.slice((statementPage - 1) * 15, statementPage * 15).map((entry) => <tr key={entry.id}><td>{formatDateTime(entry.createdAt)}</td><td>GD-{entry.transactionId}</td><td>{transactionTypeLabel[entry.type]}</td><td>{entry.side === 'NO' ? 'Nợ' : 'Có'}</td><td>{formatCurrency(entry.amount)}</td><td>{formatCurrency(entry.balanceAfter)}</td><td>{entry.status === 'THANH_CONG' ? 'Thành công' : 'Đã hoàn tác'}</td></tr>)}
        </tbody></table></div> : <p className="customer-detail-empty">Chưa có giao dịch liên quan.</p>}
        {!statementLoading && !statementError && statement.length > 15 && <Pagination page={statementPage} pages={Math.ceil(statement.length / 15)} total={statement.length} pageSize={15} onChange={setStatementPage} />}
      </div>
      <div className="customer-detail-accounts"><h3>Lịch sử phong tỏa</h3>
        {freezeLoading ? <LoadingBlock label="Đang tải lịch sử phong tỏa…" /> : freezeError ? <p role="alert">{freezeError}</p> : freezeHistory === null ? <p className="customer-detail-empty">Backend chưa cung cấp lịch sử phong tỏa.</p> : freezeHistory.length === 0 ? <p className="customer-detail-empty">Chưa có lịch sử phong tỏa.</p> : <div className="table-scroll"><table className="data-table"><thead><tr><th>Thời điểm phong tỏa</th><th>Lý do</th><th>Thời điểm mở</th><th>Lý do mở</th></tr></thead><tbody>
          {freezeHistory.map((item) => <tr key={item.id}><td>{formatDateTime(item.startedAt)}</td><td>{item.reason}</td><td>{item.endedAt ? formatDateTime(item.endedAt) : 'Đang phong tỏa'}</td><td>{item.unfreezeReason || '—'}</td></tr>)}
        </tbody></table></div>}
      </div>
      {account.openingReference && <p className="customer-detail-empty">Mã tham chiếu mở tài khoản: {account.openingReference}</p>}
    </section>
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>GIAO DỊCH VIÊN · TÀI KHOẢN</small><h1>Tài khoản</h1><p>Mở, tra cứu, phong tỏa, mở phong tỏa, tiết kiệm và tất toán theo điều kiện nghiệp vụ.</p></div></header>
    {dataSource === 'mock' && <p className="data-source-notice">Dữ liệu mô phỏng trong trình duyệt; không phải dữ liệu Oracle.</p>}
    {result && <div className="panel" role="status"><strong>Kết quả giao dịch</strong><p>{result}</p><button type="button" onClick={() => setResult('')}>Đóng kết quả</button></div>}
    <div className="panel">
      <div className="filter-row">
        <label>Tìm theo số tài khoản, mã hoặc tên khách hàng<input aria-label="Tìm tài khoản" placeholder="Nhập số tài khoản, mã hoặc tên khách hàng" value={search} onChange={(event) => { setSearch(event.target.value); setSelectedId(null) }} /></label>
        <label>Loại tài khoản<select value={typeFilter} onChange={(event) => setTypeFilter(event.target.value as typeof typeFilter)}><option value="ALL">Tất cả loại</option><option value="THANH_TOAN">Thanh toán</option><option value="TIET_KIEM">Tiết kiệm</option></select></label>
        <label>Trạng thái<select value={statusFilter} onChange={(event) => setStatusFilter(event.target.value as typeof statusFilter)}><option value="ALL">Tất cả trạng thái</option><option value="HOAT_DONG">Hoạt động</option><option value="PHONG_TOA">Phong tỏa</option><option value="DONG">Đã đóng</option></select></label>
      </div>
      <div className="account-operations-controls">
        <label>Lý do phong tỏa / mở phong tỏa<input value={reason} onChange={(event) => setReason(event.target.value)} placeholder="Nhập lý do bắt buộc khi phong tỏa/mở" /></label>
        <label>Tài khoản thanh toán nhận tất toán (số tài khoản hoặc mã)<input value={payoutNumber} onChange={(event) => setPayoutNumber(event.target.value)} placeholder="Số TK thanh toán cùng chủ" /></label>
      </div>
      {error && <p role="alert">{error}</p>}
      {dataLoading ? <LoadingBlock label="Đang tải tài khoản…" /> : dataErrors.accounts ? <p role="alert">Không tải được tài khoản. {dataErrors.accounts} <button type="button" onClick={() => void refresh()}>Thử tải lại</button></p> : rows.length === 0 ? <EmptyState title={accounts.length ? 'Không tìm thấy tài khoản' : 'Chưa có tài khoản'} text={accounts.length ? 'Thử mã tài khoản, số tài khoản hoặc tên khách hàng khác.' : 'Chưa có dữ liệu tài khoản trong phạm vi của bạn.'} /> : <>
        <div className="table-scroll">
          <table className="data-table"><thead><tr><th>Số tài khoản</th><th>Khách hàng</th><th>Loại</th><th>Chi nhánh</th><th>Số dư</th><th>Trạng thái</th><th>Hành động</th></tr></thead>
            <tbody>{pageRows.map((account) => <tr key={account.id}>
              <td>{account.number}<small>{account.id}</small></td>
              <td>{customers.find((customer) => customer.id === account.customerId)?.fullName ?? `KH #${account.customerId}`}</td>
              <td>{accountTypeLabels[account.type]}{account.type === 'TIET_KIEM' && account.termMonths ? ` (${account.termMonths}T · ${account.annualRate ?? '?'}%)` : ''}</td>
              <td>{branchName(account.branchId)}</td>
              <td>{formatCurrency(account.balance)}</td>
              <td>{accountStatusLabels[account.status]}</td>
              <td><button type="button" aria-expanded={selectedId === account.id} onClick={() => setSelectedId(selectedId === account.id ? null : account.id)}>Chi tiết</button>{account.status !== 'DONG' && <>
                {' '}<button type="button" disabled={!writesAvailable || busyAccount === account.id} onClick={() => void toggle(account.id, account.status === 'PHONG_TOA')}>{busyAccount === account.id ? 'Đang lưu…' : account.status === 'PHONG_TOA' ? 'Mở phong tỏa' : 'Phong tỏa'}</button>{' '}
                <button type="button" disabled={!writesAvailable || busyAccount === account.id || account.status === 'PHONG_TOA'} onClick={() => void closeCash(account.id)}>Tất toán tiền mặt</button>{' '}
                <button type="button" disabled={!writesAvailable || busyAccount === account.id || account.status === 'PHONG_TOA'} onClick={() => void closeTransfer(account.id)}>Tất toán chuyển khoản</button>
              </>}</td>
            </tr>)}</tbody>
          </table>
        </div>
        <Pagination page={page} pages={pages} total={rows.length} pageSize={PAGE_SIZE} onChange={setPage} />
      </>}
      {selectedAccount && accountDetails(selectedAccount)}
    </div>
    <form className="panel form-grid" onSubmit={open}>
      <h2>{dataSource === 'api' ? 'Mở tài khoản mới' : 'Mở tài khoản demo'}</h2>
      <label>Khách hàng<select required value={customerId} disabled={saving || dataLoading} onChange={(event) => setCustomerId(event.target.value)}><option value="">Chọn khách hàng</option>{customers.map((customer) => <option key={customer.id} value={customer.id}>{customer.fullName} · {customer.id}</option>)}</select></label>
      <label>Loại<select value={type} disabled={saving} onChange={(event) => setType(event.target.value as typeof type)}><option value="THANH_TOAN">Thanh toán</option><option value="TIET_KIEM">Tiết kiệm</option></select></label>
      {type === 'TIET_KIEM' && <label>Kỳ hạn<select value={term} disabled={saving} onChange={(event) => setTerm(Number(event.target.value) as typeof term)}>{[1, 3, 6, 12].map((months) => <option key={months} value={months}>{months} tháng</option>)}</select></label>}
      <label>Tiền gửi ban đầu (VND)<input type="number" min="0" step="1" required value={deposit} disabled={saving} onChange={(event) => setDeposit(Number(event.target.value))} /></label>
      <button className="button button-primary" disabled={!writesAvailable || saving || dataLoading}>{saving ? 'Đang mở…' : 'Mở tài khoản'}</button>
    </form>
  </section>
}
