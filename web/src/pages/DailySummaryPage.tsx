import { useState } from 'react'
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { EmptyState, LoadingBlock } from '../components/ui'
import { useBankData } from '../hooks/useBankData'
import { dataSource } from '../services/serviceFactory'
import type { DailyReportRow, TransactionType } from '../types/bank'
import { businessDate, isBusinessDate } from '../utils/businessDate'
import { formatCurrency, transactionTypeLabel } from '../utils/format'
import { csvCell } from '../utils/reportPresentation'

const categories: Record<DailyReportRow['category'], string> = {
  GIAO_DICH: 'Giao dịch', DA_HOAN_TAC: 'Đã hoàn tác', GIAO_DICH_HOAN_TAC: 'Giao dịch đảo',
}
const types: TransactionType[] = ['NAP_TIEN', 'RUT_TIEN', 'CHUYEN_TIEN', 'TAT_TOAN', 'TINH_LAI', 'HOAN_TAC', 'CAP_QUY']

function exportRows(rows: DailyReportRow[]) {
  const values = [['Ngày hạch toán', 'Loại', 'Chi nhánh', 'Nhóm', 'Số giao dịch', 'Tổng số tiền'],
    ...rows.map((row) => [row.date, transactionTypeLabel[row.type], row.branchName, categories[row.category], String(row.count), String(row.totalAmount)])]
  const url = URL.createObjectURL(new Blob(['\uFEFF' + values.map((row) => row.map(csvCell).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url; link.download = 'bank-core-bao-cao-giao-dich-ngay.csv'; link.click()
  URL.revokeObjectURL(url)
}

export function DailySummaryPage() {
  const { services, branches } = useBankData()
  const [from, setFrom] = useState(() => businessDate())
  const [to, setTo] = useState(() => businessDate())
  const [branch, setBranch] = useState('ALL')
  const [type, setType] = useState<TransactionType | 'ALL'>('ALL')
  const [rows, setRows] = useState<DailyReportRow[] | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  function invalidate() { setRows(null); setError('') }

  async function search(event: React.FormEvent) {
    event.preventDefault()
    setRows(null); setError('')
    if (!isBusinessDate(from) || !isBusinessDate(to) || from > to) {
      setError('Nhập khoảng ngày hợp lệ, với ngày bắt đầu không sau ngày kết thúc.'); return
    }
    const days = (Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000 + 1
    if (days > 366) { setError('Khoảng báo cáo không được vượt quá 366 ngày.'); return }
    setLoading(true)
    try { setRows(await services.reports.dailyReport({ from, to, branchId: branch, type })) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không tải được báo cáo giao dịch ngày.') }
    finally { setLoading(false) }
  }

  return <section className="page-stack">
    <header className="page-title"><div><small>KIỂM TOÁN VIÊN · UC16</small><h1>Báo cáo giao dịch ngày</h1><p>Tổng hợp theo ngày hạch toán, loại giao dịch và chi nhánh thực hiện.</p></div></header>
    <p className="data-source-notice">{dataSource === 'mock' ? 'Nguồn dữ liệu mô phỏng trong trình duyệt.' : 'Nguồn dữ liệu qua Backend API.'}</p>
    <form className="panel form-grid" onSubmit={(event) => void search(event)}>
      <label>Từ ngày<input type="date" required disabled={loading} value={from} onChange={(event) => { setFrom(event.target.value); invalidate() }} /></label>
      <label>Đến ngày<input type="date" required disabled={loading} value={to} onChange={(event) => { setTo(event.target.value); invalidate() }} /></label>
      <label>Chi nhánh thực hiện<select disabled={loading} value={branch} onChange={(event) => { setBranch(event.target.value); invalidate() }}><option value="ALL">Tất cả chi nhánh</option>{branches.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}</select></label>
      <label>Loại giao dịch<select disabled={loading} value={type} onChange={(event) => { setType(event.target.value as TransactionType | 'ALL'); invalidate() }}><option value="ALL">Tất cả loại</option>{types.map((item) => <option key={item} value={item}>{transactionTypeLabel[item]}</option>)}</select></label>
      <button className="button button-primary" disabled={loading}>{loading ? 'Đang tải…' : 'Lập báo cáo ngày'}</button>
    </form>
    {error && <p className="form-alert" role="alert">{error}</p>}
    {loading ? <LoadingBlock label="Đang tổng hợp giao dịch…" /> : rows && (rows.length === 0
      ? <EmptyState title="Không có giao dịch phù hợp" text="Thử thay đổi khoảng ngày hoặc chi nhánh." />
      : <>
        <section className="panel report-chart-panel"><h2>Số giao dịch theo nhóm</h2><div className="dashboard-chart">
          <ResponsiveContainer width="100%" height="100%"><BarChart data={rows.map((row) => ({ ...row, label: `${row.date} · ${transactionTypeLabel[row.type]} · ${row.branchName} · ${categories[row.category]}` }))}>
            <CartesianGrid stroke="#edf0f5" vertical={false} /><XAxis dataKey="label" hide /><YAxis allowDecimals={false} width={42} /><Tooltip /><Bar dataKey="count" name="Số giao dịch" fill="#6484d1" />
          </BarChart></ResponsiveContainer>
        </div></section>
        <section className="panel"><div className="panel-heading"><h2>Kết quả tổng hợp</h2><button type="button" onClick={() => exportRows(rows)}>Xuất CSV</button></div>
          <div className="table-scroll"><table className="data-table"><thead><tr><th>Ngày hạch toán</th><th>Loại</th><th>Chi nhánh</th><th>Nhóm</th><th>Số giao dịch</th><th>Tổng số tiền</th></tr></thead><tbody>
            {rows.map((row) => <tr key={`${row.date}|${row.type}|${row.branchId}|${row.category}`}><td>{row.date}</td><td>{transactionTypeLabel[row.type]}</td><td>{row.branchName}</td><td>{categories[row.category]}</td><td>{row.count.toLocaleString('vi-VN')}</td><td>{formatCurrency(row.totalAmount)}</td></tr>)}
          </tbody></table></div>
        </section>
      </>)}
  </section>
}
