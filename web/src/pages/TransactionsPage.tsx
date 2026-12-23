import { useEffect, useMemo, useState } from 'react'
import { EmptyState, LoadingBlock, Modal } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import { formatCurrency, formatDateTime, transactionTypeLabel } from '../utils/format'
import { writesAvailable } from '../services/serviceFactory'
import type { Transaction } from '../types/bank'
import { isReversibleTransaction } from '../utils/transactionEligibility'

const PAGE_SIZE = 15

export function TransactionsPage() {
  const { accounts, transactions, services, notify, loading, dataErrors, refresh } = useBankData()
  const [reason, setReason] = useState('')
  const [query, setQuery] = useState('')
  const [typeFilter, setTypeFilter] = useState('ALL')
  const [statusFilter, setStatusFilter] = useState('ALL')
  const [page, setPage] = useState(1)
  const [error, setError] = useState('')
  const [busyId, setBusyId] = useState<string | null>(null)
  const [detailId, setDetailId] = useState<string | null>(null)
  const [detail, setDetail] = useState<Transaction | null>(null)
  const [detailError, setDetailError] = useState('')
  const [detailLoading, setDetailLoading] = useState(false)

  useEffect(() => {
    if (!detailId) return
    let active = true
    setDetail(null); setDetailError(''); setDetailLoading(true)
    void services.transactions.getById(detailId)
      .then((result) => { if (active) { setDetail(result); if (!result) setDetailError('Không tìm thấy giao dịch trong phạm vi được phép.') } })
      .catch((cause: unknown) => { if (active) setDetailError(cause instanceof Error ? cause.message : 'Không tải được giao dịch.') })
      .finally(() => { if (active) setDetailLoading(false) })
    return () => { active = false }
  }, [detailId, services])

  const filtered = useMemo(() => transactions.filter((tx) => {
    const q = query.trim().toLowerCase()
    const matchQuery = !q
      || tx.code.toLowerCase().includes(q)
      || (tx.referenceCode ?? '').toLowerCase().includes(q)
      || tx.description.toLowerCase().includes(q)
      || (tx.sourceAccountId ?? '').toLowerCase().includes(q)
      || (tx.targetAccountId ?? '').toLowerCase().includes(q)
    const matchType = typeFilter === 'ALL' || tx.type === typeFilter
    const matchStatus = statusFilter === 'ALL' || tx.status === statusFilter
    return matchQuery && matchType && matchStatus
  }), [transactions, query, typeFilter, statusFilter])

  const pages = Math.max(1, Math.ceil(filtered.length / PAGE_SIZE))
  const pageRows = useMemo(() => filtered.slice((page - 1) * PAGE_SIZE, page * PAGE_SIZE), [filtered, page])
  useEffect(() => { setPage(1) }, [query, typeFilter, statusFilter])
  useEffect(() => { if (page > pages) setPage(pages) }, [page, pages])

  async function reverse(id: string, code: string) {
    if (!reason.trim()) { setError('Nhập lý do hoàn tác trước khi tiếp tục.'); return }
    if (!window.confirm(`Xác nhận hoàn tác giao dịch ${code}? Thao tác này sẽ tạo giao dịch đảo và không sửa bút toán gốc.`)) return
    setError(''); setBusyId(id)
    try {
      const transaction = await services.transactions.reverse(id, crypto.randomUUID(), reason.trim())
      notify('Đã ghi giao dịch hoàn tác', transaction.code)
      setReason('')
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không thể hoàn tác.') }
    finally { setBusyId(null) }
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>GIAO DỊCH VIÊN · SỔ GIAO DỊCH</small><h1>Lịch sử giao dịch</h1><p>Tra cứu và hoàn tác giao dịch đủ điều kiện; bút toán gốc được giữ lại.</p></div></header>
    <div className="panel">
      <div className="filter-row">
        <label>Tìm mã GD, tham chiếu, nội dung<input value={query} placeholder="Tìm giao dịch…" onChange={(event) => setQuery(event.target.value)} /></label>
        <label>Loại giao dịch<select value={typeFilter} onChange={(event) => setTypeFilter(event.target.value)}>
          <option value="ALL">Tất cả</option>
          <option value="NAP_TIEN">Nạp tiền</option>
          <option value="RUT_TIEN">Rút tiền</option>
          <option value="CHUYEN_TIEN">Chuyển tiền</option>
          <option value="TAT_TOAN">Tất toán</option>
          <option value="TINH_LAI">Tính lãi</option>
          <option value="HOAN_TAC">Hoàn tác</option>
          <option value="CAP_QUY">Cấp quỹ</option>
        </select></label>
        <label>Trạng thái<select value={statusFilter} onChange={(event) => setStatusFilter(event.target.value)}>
          <option value="ALL">Tất cả</option>
          <option value="THANH_CONG">Thành công</option>
          <option value="DA_HOAN_TAC">Đã hoàn tác</option>
        </select></label>
      </div>
      <label>Lý do hoàn tác<input value={reason} placeholder="Nhập lý do bắt buộc nếu hoàn tác giao dịch" onChange={(event) => setReason(event.target.value)} /></label>
      {error && <p role="alert">{error}</p>}
      {loading ? <LoadingBlock label="Đang tải giao dịch…" /> : dataErrors.transactions ? <p role="alert">Không tải được giao dịch. {dataErrors.transactions} <button type="button" onClick={() => void refresh()}>Thử tải lại</button></p> : pageRows.length === 0 ? <EmptyState title="Chưa có giao dịch" text="Giao dịch trong phạm vi của bạn sẽ xuất hiện tại đây." /> : <>
        <div className="table-scroll">
          <table className="data-table"><thead><tr><th>Mã</th><th>Thời gian</th><th>Loại</th><th>Nguồn / đích</th><th>Số tiền</th><th>Trạng thái</th><th></th></tr></thead>
            <tbody>{pageRows.map((transaction) => <tr key={transaction.id}>
              <td>{transaction.code}<small>{transaction.referenceCode}</small></td>
              <td>{formatDateTime(transaction.createdAt)}</td>
              <td>{transactionTypeLabel[transaction.type]}</td>
              <td>{transaction.sourceAccountId ?? 'Quỹ'} → {transaction.targetAccountId ?? 'Quỹ'}</td>
              <td>{formatCurrency(transaction.amount)}</td>
              <td>{transaction.status === 'THANH_CONG' ? 'Thành công' : 'Đã hoàn tác'}</td>
              <td><button type="button" onClick={() => setDetailId(transaction.id)}>Xem chi tiết</button> {transaction.status === 'THANH_CONG' && isReversibleTransaction(transaction, accounts) && <button type="button" disabled={!writesAvailable || busyId === transaction.id} onClick={() => void reverse(transaction.id, transaction.code)}>{busyId === transaction.id ? 'Đang hoàn tác…' : 'Hoàn tác'}</button>}</td>
            </tr>)}</tbody>
          </table>
        </div>
        <Pagination page={page} pages={pages} total={filtered.length} pageSize={PAGE_SIZE} onChange={setPage} />
      </>}
    </div>
    {detailId && <Modal title="Chi tiết giao dịch" onClose={() => setDetailId(null)}>
      {detailLoading ? <LoadingBlock label="Đang tải giao dịch…" /> : detailError ? <p role="alert">{detailError}</p> : detail && <dl className="transaction-summary">
        <div><dt>Mã giao dịch</dt><dd>{detail.code}</dd></div>
        <div><dt>Thời gian</dt><dd>{formatDateTime(detail.createdAt)}</dd></div>
        <div><dt>Loại</dt><dd>{transactionTypeLabel[detail.type]}</dd></div>
        <div><dt>Nguồn</dt><dd>{detail.sourceAccountId ?? 'Quỹ'}</dd></div>
        <div><dt>Đích</dt><dd>{detail.targetAccountId ?? 'Quỹ'}</dd></div>
        <div><dt>Số tiền</dt><dd>{formatCurrency(detail.amount)}</dd></div>
        <div><dt>Phí</dt><dd>{detail.fee === undefined ? 'Chưa có dữ liệu' : formatCurrency(detail.fee)}</dd></div>
        <div><dt>Tham chiếu</dt><dd>{detail.referenceCode || 'Chưa có dữ liệu'}</dd></div>
        <div><dt>Nội dung</dt><dd>{detail.description || '—'}</dd></div>
        <div><dt>Trạng thái</dt><dd>{detail.status === 'THANH_CONG' ? 'Thành công' : 'Đã hoàn tác'}</dd></div>
        {detail.reversalOf && <div><dt>Giao dịch gốc</dt><dd>{detail.reversalOf}</dd></div>}
      </dl>}
    </Modal>}
  </section>
}
