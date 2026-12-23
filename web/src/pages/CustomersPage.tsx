import { useEffect, useMemo, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import type { CustomerDraft, CustomerSearchResult } from '../types/bank'
import { dataSource, writesAvailable } from '../services/serviceFactory'
import { formatCurrency, formatDate, formatDateTime, transactionTypeLabel } from '../utils/format'
import { businessDate } from '../utils/businessDate'

const PAGE_SIZE = 10
const blank: CustomerDraft = { fullName: '', nationalId: '', birthDate: '', phone: '', email: '', address: '', branch: '', status: 'HOAT_DONG' }

const todayInVietnam = businessDate

const statusLabels = { HOAT_DONG: 'Hoạt động', TAM_KHOA: 'Tạm khóa', KHOA: 'Đã khóa' } as const
const accountTypeLabels = { THANH_TOAN: 'Thanh toán', TIET_KIEM: 'Tiết kiệm' } as const
const accountStatusLabels = { HOAT_DONG: 'Hoạt động', PHONG_TOA: 'Phong tỏa', DONG: 'Đã đóng' } as const

export function CustomersPage() {
  const { customers, branches, transactions, services, notify, loading: dataLoading, dataErrors, refresh } = useBankData()
  const [query, setQuery] = useState('')
  const [branchFilter, setBranchFilter] = useState('ALL')
  const [results, setResults] = useState(customers)
  const [draft, setDraft] = useState(blank)
  const [searchError, setSearchError] = useState('')
  const [formError, setFormError] = useState('')
  const [detailId, setDetailId] = useState<string | null>(null)
  const [detail, setDetail] = useState<CustomerSearchResult | null>(null)
  const [detailError, setDetailError] = useState('')
  const [detailLoading, setDetailLoading] = useState(false)
  const [editingId, setEditingId] = useState<string | null>(null)
  const [noEmail, setNoEmail] = useState(false)
  const [login, setLogin] = useState<{ username: string; password: string } | null>(null)
  const [searching, setSearching] = useState(false)
  const [searchRetry, setSearchRetry] = useState(0)
  const [saving, setSaving] = useState(false)
  const [page, setPage] = useState(1)

  useEffect(() => {
    let active = true
    const needle = query.trim()
    setSearchError('')
    setPage(1)
    if (needle.length < 2) {
      setResults(customers)
      setSearching(false)
      return () => { active = false }
    }
    setSearching(true)
    void services.customers.search(needle)
      .then((rows) => { if (active) setResults(rows) })
      .catch((cause: unknown) => { if (active) { setResults([]); setSearchError(cause instanceof Error ? cause.message : 'Tra cứu lỗi.') } })
      .finally(() => { if (active) setSearching(false) })
    return () => { active = false }
  }, [query, customers, services, searchRetry])

  useEffect(() => {
    if (!detailId) { setDetail(null); setDetailError(''); setDetailLoading(false); return }
    let active = true
    setDetail(null)
    setDetailError('')
    setDetailLoading(true)
    void services.customers.getById(detailId)
      .then((row) => {
        if (!active) return
        if (!row) setDetailError('Không tìm thấy khách hàng trong phạm vi được phép tra cứu.')
        else setDetail(row)
      })
      .catch((cause: unknown) => { if (active) setDetailError(cause instanceof Error ? cause.message : 'Không tải được chi tiết khách hàng.') })
      .finally(() => { if (active) setDetailLoading(false) })
    return () => { active = false }
  }, [detailId, services])

  const filtered = useMemo(() => results.filter((customer) => branchFilter === 'ALL' || customer.branchId === branchFilter), [results, branchFilter])
  const pages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))
  const pageRows = useMemo(() => filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE), [filtered, page])
  useEffect(() => { setPage(1); setDetailId(null) }, [branchFilter])
  useEffect(() => { if (page > pages) setPage(pages) }, [page, pages])
  const customerAccountIds = useMemo(() => new Set(detail?.accounts.map((account) => account.id) ?? []), [detail])
  const customerActivity = transactions.filter((transaction) => customerAccountIds.has(transaction.sourceAccountId ?? '') || customerAccountIds.has(transaction.targetAccountId ?? ''))
  const customerError = query.trim().length < 2 ? dataErrors.customers : searchError

  async function save(event: React.FormEvent) {
    event.preventDefault()
    if (!window.confirm(editingId ? 'Xác nhận cập nhật hồ sơ khách hàng?' : 'Xác nhận tạo hồ sơ khách hàng?')) return
    setFormError('')
    setSaving(true)
    try {
      const result = await services.customers.save(draft, editingId ?? undefined)
      setDraft(blank)
      setEditingId(null); setNoEmail(false)
      if (editingId) setDetailId(null)
      setLogin(result.temporaryLogin ?? null)
      notify(editingId ? 'Đã cập nhật hồ sơ' : dataSource === 'api' ? 'Đã tạo hồ sơ khách hàng' : 'Đã tạo hồ sơ demo', result.customer.fullName)
    } catch (cause) { setFormError(cause instanceof Error ? cause.message : 'Không lưu được hồ sơ.') }
    finally { setSaving(false) }
  }

  function editCustomer() {
    if (!detail) return
    setEditingId(detail.id)
    setDraft({ ...blank, fullName: detail.fullName, phone: (detail.phone ?? '').replace(/\D/g, ''), status: detail.status, branch: detail.branch })
    setNoEmail(false); setFormError(''); setLogin(null)
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>GIAO DỊCH VIÊN · HỒ SƠ</small><h1>Khách hàng</h1><p>Tìm kiếm trong phạm vi chi nhánh và tạo hồ sơ mới.</p></div></header>
    {dataSource === 'mock' && <p className="data-source-notice">Dữ liệu mô phỏng trong trình duyệt; không phải dữ liệu Oracle.</p>}
    <div className="panel">
      <label>Tìm tên, mã khách hàng, CCCD hoặc số tài khoản<input value={query} onChange={(event) => { setQuery(event.target.value); setDetailId(null) }} placeholder="Nhập ít nhất 2 ký tự" /></label>
      <label>Chi nhánh<select value={branchFilter} onChange={(event) => setBranchFilter(event.target.value)}><option value="ALL">Tất cả trong phạm vi</option>{branches.filter((branch) => results.some((customer) => customer.branchId === branch.id)).map((branch) => <option key={branch.id} value={branch.id}>{branch.name}</option>)}</select></label>
      {customerError && <p role="alert">{customerError} <button type="button" onClick={() => query.trim().length < 2 ? void refresh() : setSearchRetry((value) => value + 1)}>Thử tải lại</button></p>}
      {searching || (dataLoading && results.length === 0) ? <LoadingBlock label="Đang tìm khách hàng…" /> : customerError && results.length === 0 ? null : filtered.length === 0 ? <EmptyState title="Không tìm thấy khách hàng" text="Thử tên, mã khách hàng, CCCD, số tài khoản hoặc chi nhánh khác." /> : <>
        <div className="table-scroll">
          <table className="data-table"><thead><tr><th>Mã</th><th>Khách hàng</th><th>CCCD</th><th>Chi nhánh</th><th>Tài khoản</th><th></th></tr></thead>
            <tbody>{pageRows.map((customer) => <tr key={customer.id}><td>{customer.id}</td><td>{customer.fullName}</td><td>{customer.nationalIdMasked || '—'}</td><td>{customer.branch || 'Chưa có dữ liệu'}</td><td>{customer.accounts.map((account) => account.number).join(', ') || '—'}</td><td><button type="button" aria-expanded={detailId === customer.id} onClick={() => setDetailId(detailId === customer.id ? null : customer.id)}>Chi tiết</button></td></tr>)}</tbody>
          </table>
        </div>
        <Pagination page={page} pages={pages} total={filtered.length} pageSize={PAGE_SIZE} onChange={setPage} />
      </>}
      {detailId && <section className="customer-detail-card" aria-label="Chi tiết khách hàng">
        <header className="customer-detail-heading"><div><small>HỒ SƠ KHÁCH HÀNG</small><h2>{detail?.fullName ?? 'Chi tiết khách hàng'}</h2>{detail && <p>{detail.id} · {detail.branch || 'Chưa có dữ liệu chi nhánh'}</p>}</div><button type="button" aria-label="Đóng chi tiết khách hàng" onClick={() => setDetailId(null)}>Đóng</button></header>
        {detailLoading ? <LoadingBlock label="Đang tải chi tiết khách hàng…" /> : detailError ? <p role="alert">{detailError}</p> : detail && <>
          <dl className="customer-detail-fields">
            <div><dt>Số điện thoại</dt><dd>{detail.phone || 'Chưa có dữ liệu'}</dd></div>
            <div><dt>CCCD</dt><dd>{detail.nationalIdMasked || 'Chưa có dữ liệu'}</dd></div>
            <div><dt>Trạng thái</dt><dd>{statusLabels[detail.status]}</dd></div>
            <div><dt>Ngày tạo</dt><dd>{detail.createdAt ? formatDate(detail.createdAt) : 'Chưa có dữ liệu'}</dd></div>
          </dl>
          <div className="customer-detail-accounts"><h3>Tài khoản liên kết <span>{detail.accounts.length}</span></h3>
            {detail.accounts.length ? <div className="table-scroll"><table className="data-table"><thead><tr><th>Số tài khoản</th><th>Loại</th><th>Trạng thái</th></tr></thead><tbody>
              {detail.accounts.map((account) => <tr key={account.id}><td>{account.number}</td><td>{accountTypeLabels[account.type]}</td><td>{accountStatusLabels[account.status]}</td></tr>)}
            </tbody></table></div> : <p className="customer-detail-empty">Khách hàng chưa có tài khoản trong phạm vi tra cứu.</p>}
          </div>
          <div className="customer-detail-accounts"><h3>Lịch sử giao dịch liên quan</h3>
            {dataErrors.transactions ? <p role="alert">Không tải được lịch sử giao dịch: {dataErrors.transactions} <button type="button" onClick={() => void refresh()}>Thử tải lại</button></p> : customerActivity.length === 0 ? <p className="customer-detail-empty">Chưa có giao dịch liên quan.</p> : <div className="table-scroll"><table className="data-table"><thead><tr><th>Thời gian</th><th>Mã giao dịch</th><th>Loại</th><th>Số tiền</th><th>Trạng thái</th></tr></thead><tbody>
              {customerActivity.slice(0, 10).map((transaction) => <tr key={transaction.id}><td>{formatDateTime(transaction.createdAt)}</td><td>{transaction.code}</td><td>{transactionTypeLabel[transaction.type]}</td><td>{formatCurrency(transaction.amount)}</td><td>{transaction.status === 'THANH_CONG' ? 'Thành công' : 'Đã hoàn tác'}</td></tr>)}
            </tbody></table></div>}
          </div>
          <button type="button" disabled={!writesAvailable} onClick={editCustomer}>Sửa hồ sơ khách hàng</button>
        </>}
      </section>}
    </div>
    <form className="panel form-grid" onSubmit={save}>
      <h2>{editingId ? `Cập nhật hồ sơ ${editingId}` : dataSource === 'api' ? 'Tạo khách hàng mới' : 'Tạo khách hàng demo'}</h2>
      {editingId && <p>Nhập lại giấy tờ, ngày sinh, email và địa chỉ để xác nhận thông tin đầy đủ trước khi lưu.</p>}
      <label>Họ tên<input required disabled={saving} value={draft.fullName} onChange={(event) => setDraft({ ...draft, fullName: event.target.value })} /></label>
      <label>CCCD 12 số<input required disabled={saving} inputMode="numeric" pattern="[0-9]{12}" value={draft.nationalId} onChange={(event) => setDraft({ ...draft, nationalId: event.target.value })} /></label>
      <label>Ngày sinh<input required disabled={saving} type="date" max={todayInVietnam()} value={draft.birthDate} onChange={(event) => setDraft({ ...draft, birthDate: event.target.value })} /></label>
      <label>Điện thoại 10 số<input required disabled={saving} inputMode="numeric" pattern="[0-9]{10}" value={draft.phone} onChange={(event) => setDraft({ ...draft, phone: event.target.value })} /></label>
      <label>Email<input type="email" required={Boolean(editingId) && !noEmail} disabled={saving || noEmail} value={draft.email} onChange={(event) => setDraft({ ...draft, email: event.target.value })} /></label>
      {editingId && <label className="check-row"><input type="checkbox" checked={noEmail} disabled={saving} onChange={(event) => { setNoEmail(event.target.checked); if (event.target.checked) setDraft({ ...draft, email: '' }) }} />Xác nhận hồ sơ không có email</label>}
      <label>Địa chỉ<input required disabled={saving} value={draft.address} onChange={(event) => setDraft({ ...draft, address: event.target.value })} /></label>
      {!editingId && <label className="check-row"><input type="checkbox" disabled={saving} checked={!!draft.createAppLogin} onChange={(event) => setDraft({ ...draft, createAppLogin: event.target.checked })} /> Tạo thông tin đăng nhập ứng dụng</label>}
      {draft.createAppLogin && <label>Tên đăng nhập<input required minLength={4} disabled={saving} value={draft.loginName ?? ''} onChange={(event) => setDraft({ ...draft, loginName: event.target.value })} /></label>}
      {formError && <p role="alert">{formError}</p>}
      <button className="button button-primary" disabled={saving || !writesAvailable}>{saving ? 'Đang lưu…' : editingId ? 'Lưu cập nhật hồ sơ' : dataSource === 'api' ? 'Lưu hồ sơ khách hàng' : 'Lưu hồ sơ demo'}</button>
      {editingId && <button type="button" disabled={saving} onClick={() => { setEditingId(null); setNoEmail(false); setDraft(blank); setFormError('') }}>Hủy cập nhật</button>}
    </form>
    {login && <div className="panel"><strong>Thông tin đăng nhập dùng một lần:</strong> {login.username} / {login.password} <button type="button" onClick={() => setLogin(null)}>Đã ghi nhận</button></div>}
  </section>
}
