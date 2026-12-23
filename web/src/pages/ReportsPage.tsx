import { useEffect, useMemo, useRef, useState } from 'react'
import { Activity, Building2, Download, FileSpreadsheet, Landmark, RefreshCw, UsersRound, WalletCards } from 'lucide-react'
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { EmptyState, LoadingBlock } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import type { ReportFilters, ReportId, ReportOverview, ReportPage, ReportRow } from '../types/bank'
import { formatCurrency } from '../utils/format'
import { branchOptions as mockBranchOptions } from '../constants/branches'
import { dataSource } from '../services/serviceFactory'
import { csvCell, reportControls, reportStatusOptions, reportTypeOptions, reportValueLabel } from '../utils/reportPresentation'

const PAGE_SIZE = 10
const REPORTS: Array<{ id: ReportId; title: string; description: string; columns: Array<[string, string]>; csv: boolean }> = [
  { id: 'customers', title: 'Danh sách khách hàng', description: 'Thông tin hồ sơ cần thiết, không hiển thị CCCD đầy đủ.', columns: [['khId', 'Mã KH'], ['hoTen', 'Khách hàng'], ['chiNhanh', 'Chi nhánh'], ['trangThai', 'Trạng thái'], ['ngayTao', 'Ngày tạo']], csv: true },
  { id: 'customers-by-branch', title: 'Khách hàng theo chi nhánh', description: 'Đếm hồ sơ theo mã chi nhánh, giữ riêng mã chi nhánh chưa xác định.', columns: [['cnId', 'Mã CN'], ['chiNhanh', 'Chi nhánh'], ['soKhachHang', 'Số khách hàng']], csv: true },
  { id: 'accounts', title: 'Danh sách tài khoản', description: 'Danh sách tài khoản khách hàng và số dư hiện tại.', columns: [['soTaiKhoan', 'Số tài khoản'], ['khId', 'Mã KH'], ['hoTen', 'Khách hàng'], ['maLoai', 'Loại'], ['chiNhanh', 'Chi nhánh'], ['soDu', 'Số dư'], ['tienTe', 'Tiền tệ'], ['trangThai', 'Trạng thái'], ['ngayMo', 'Ngày mở'], ['ngayDong', 'Ngày đóng']], csv: true },
  { id: 'balances-by-status-currency', title: 'Số dư theo trạng thái và tiền tệ', description: 'Cộng số dư tài khoản khách hàng theo trạng thái và đơn vị tiền tệ.', columns: [['trangThai', 'Trạng thái'], ['tienTe', 'Tiền tệ'], ['soTaiKhoan', 'Số tài khoản'], ['tongSoDu', 'Tổng số dư']], csv: true },
  { id: 'accounts-by-type', title: 'Số lượng tài khoản theo loại', description: 'Đếm và cộng số dư tài khoản theo loại tài khoản.', columns: [['maLoai', 'Mã loại'], ['soTaiKhoan', 'Số tài khoản'], ['tongSoDu', 'Tổng số dư']], csv: true },
  { id: 'transactions', title: 'Lịch sử giao dịch', description: 'Một dòng cho mỗi giao dịch; giá trị lấy từ giao dịch, không cộng các dòng bút toán.', columns: [['gdId', 'Mã GD'], ['maThamChieu', 'Mã tham chiếu'], ['loaiGd', 'Loại'], ['trangThai', 'Trạng thái'], ['soTien', 'Số tiền'], ['thoiGian', 'Thời gian'], ['ngayHachToan', 'Ngày hạch toán'], ['chiNhanh', 'Chi nhánh'], ['moTa', 'Nội dung']], csv: true },
  { id: 'transactions-by-type', title: 'Tổng hợp giao dịch theo loại', description: 'Đếm và cộng SO_TIEN một lần trên từng giao dịch theo loại.', columns: [['loaiGd', 'Loại giao dịch'], ['soGiaoDich', 'Số giao dịch'], ['tongSoTien', 'Tổng số tiền']], csv: true },
  { id: 'transactions-by-status', title: 'Tổng hợp giao dịch theo trạng thái', description: 'Đếm và cộng SO_TIEN một lần trên từng giao dịch theo trạng thái.', columns: [['trangThai', 'Trạng thái'], ['soGiaoDich', 'Số giao dịch'], ['tongSoTien', 'Tổng số tiền']], csv: true },
  { id: 'transactions-by-day', title: 'Tổng hợp giao dịch theo ngày', description: 'Nhóm ngày hạch toán, loại, trạng thái và chi nhánh; không nhân tổng theo bút toán.', columns: [['ngayHachToan', 'Ngày hạch toán'], ['loaiGd', 'Loại'], ['trangThai', 'Trạng thái'], ['cnId', 'Mã CN'], ['soGiaoDich', 'Số giao dịch'], ['tongSoTien', 'Tổng số tiền']], csv: true },
  { id: 'account-statement', title: 'Sao kê tài khoản', description: 'Giữ từng dòng posting, kể cả nhiều posting cùng giao dịch; số dư chạy theo thứ tự hạch toán.', columns: [['ngayHachToan', 'Ngày hạch toán'], ['thoiGian', 'Thời gian'], ['gdId', 'Mã GD'], ['maThamChieu', 'Mã tham chiếu'], ['loaiGd', 'Loại GD'], ['trangThai', 'Trạng thái GD'], ['loaiButToan', 'Nợ/Có'], ['soTien', 'Số tiền bút toán'], ['soDuSau', 'Số dư sau bút toán'], ['moTa', 'Nội dung']], csv: true },
  { id: 'end-of-day-balances', title: 'Số dư cuối ngày', description: 'Ảnh chụp số dư do các lần chốt sổ EOD tạo; không tự suy diễn snapshot còn thiếu.', columns: [['ngay', 'Ngày'], ['tkId', 'Mã TK'], ['soTaiKhoan', 'Số tài khoản'], ['khId', 'Mã KH'], ['hoTen', 'Khách hàng / loại TK'], ['soDuCuoi', 'Số dư cuối'], ['tienTe', 'Tiền tệ'], ['trangThai', 'Trạng thái'], ['cnId', 'Mã CN']], csv: true },
  { id: 'transactions-by-branch', title: 'Tổng hợp giao dịch theo chi nhánh', description: 'Nhóm CN_ID NULL được giữ riêng, không loại bỏ khi không có chi nhánh khớp.', columns: [['cnId', 'Mã CN'], ['chiNhanh', 'Chi nhánh'], ['soGiaoDich', 'Số giao dịch'], ['tongSoTien', 'Tổng số tiền']], csv: true },
]

function display(value: string | number | null, key: string) {
  if (value == null || value === '') return '—'
  if (['soDu', 'tongSoDu', 'soTien', 'tongSoTien', 'soDuSau', 'soDuCuoi'].includes(key) && typeof value === 'number') return formatCurrency(value)
  if (key === 'thoiGian') {
    const date = new Date(String(value))
    return Number.isNaN(date.getTime()) ? 'Chưa có dữ liệu thời gian' : new Intl.DateTimeFormat('vi-VN', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh' }).format(date)
  }
  return reportValueLabel(key, String(value))
}

function downloadCsv(report: typeof REPORTS[number], rows: ReportRow[], page: number) {
  const lines = [report.columns.map(([, label]) => label), ...rows.map((row) => report.columns.map(([key]) => display(row[key] ?? null, key)))]
  const csv = '\uFEFF' + lines.map((line) => line.map(csvCell).join(',')).join('\r\n')
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }))
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = `bank-core-${report.id}-trang-${page}.csv`
  anchor.click()
  URL.revokeObjectURL(url)
}

function ChartPanel({ title, subtitle, rows, category, value, currency = false }: { title: string; subtitle: string; rows: Array<Record<string, string | number | null>>; category: string; value: string; currency?: boolean }) {
  return <section className="panel report-chart-panel">
    <div className="panel-heading"><div><h2>{title}</h2><p>{subtitle}</p></div></div>
    {rows.length === 0 ? <EmptyState title="Chưa có dữ liệu biểu đồ" text="Thử chọn khoảng ngày hoặc chi nhánh khác." /> : <div className="dashboard-chart">
      <ResponsiveContainer width="100%" height="100%"><BarChart data={rows} margin={{ top: 8, right: 8, left: 0, bottom: 0 }}>
        <CartesianGrid stroke="#edf0f5" vertical={false} />
        <XAxis dataKey={category} tick={{ fontSize: 10, fill: '#8794a6' }} tickLine={false} axisLine={false} />
        <YAxis tick={{ fontSize: 9, fill: '#98a3b2' }} tickLine={false} axisLine={false} width={42} />
        <Tooltip formatter={(amount) => currency ? formatCurrency(Number(amount)) : Number(amount).toLocaleString('vi-VN')} />
        <Bar dataKey={value} fill="#6484d1" radius={[5, 5, 0, 0]} />
      </BarChart></ResponsiveContainer>
    </div>}
  </section>
}

export function ReportsPage() {
  const { services, branches } = useBankData()
  const [reportId, setReportId] = useState<ReportId>('customers')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [branchId, setBranchId] = useState('ALL')
  const [status, setStatus] = useState('ALL')
  const [type, setType] = useState('ALL')
  const [currencyFilter, setCurrencyFilter] = useState('ALL')
  const [accountId, setAccountId] = useState('ALL')
  const [statementAccounts, setStatementAccounts] = useState<Array<{ id: string; number: string; name: string }>>([])
  const [statementQuery, setStatementQuery] = useState('')
  const [statementPage, setStatementPage] = useState(1)
  const [statementRetry, setStatementRetry] = useState(0)
  const [statementTotal, setStatementTotal] = useState(0)
  const [statementLoading, setStatementLoading] = useState(false)
  const [statementError, setStatementError] = useState('')
  const [query, setQuery] = useState('')
  const [overview, setOverview] = useState<ReportOverview | null>(null)
  const [overviewError, setOverviewError] = useState('')
  const requestGeneration = useRef(0)
  const [result, setResult] = useState<ReportPage | null>(null)
  const [page, setPage] = useState(1)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [hasRun, setHasRun] = useState(false)
  const report = useMemo(() => REPORTS.find((item) => item.id === reportId)!, [reportId])
  const controls = reportControls[reportId]

  useEffect(() => {
    if (reportId !== 'account-statement') return
    let active = true
    setStatementLoading(true); setStatementError('')
    const timer = window.setTimeout(() => {
      void services.reports.query('accounts', { query: statementQuery.trim(), page: statementPage, pageSize: 50 })
        .then((pageData) => {
          if (!active) return
          const rows = pageData.rows.map((row) => ({
            id: String(row.id), number: String(row.soTaiKhoan ?? row.id), name: String(row.hoTen ?? row.id),
          }))
          setStatementAccounts((current) => statementPage === 1 ? rows : [...current, ...rows])
          setStatementTotal(pageData.totalCount)
        })
        .catch((cause: unknown) => {
          if (active) setStatementError(cause instanceof Error ? cause.message : 'Không tải được danh sách tài khoản.')
        })
        .finally(() => { if (active) setStatementLoading(false) })
    }, 250)
    return () => { active = false; window.clearTimeout(timer) }
  }, [reportId, services, statementQuery, statementPage, statementRetry])

  async function refresh(nextPage = 1) {
    setError('')
    if (controls.dates && ((from && to && from > to) || (!!from !== !!to))) { setError('Hãy nhập đủ ngày bắt đầu/kết thúc và bảo đảm ngày bắt đầu không sau ngày kết thúc.'); return }
    if (reportId === 'account-statement' && accountId === 'ALL') { setError('Chọn tài khoản để lập sao kê.'); setResult(null); setHasRun(false); return }
    const generation = ++requestGeneration.current
    setLoading(true); setOverviewError(''); setOverview(null)
    setPage(nextPage)
    const filter: ReportFilters = {
      from: controls.dates ? from || undefined : undefined, to: controls.dates ? to || undefined : undefined,
      branchId: controls.branch ? branchId : undefined, status: controls.status ? status : undefined,
      type: controls.type ? type : undefined, currency: controls.currency ? currencyFilter : undefined,
      accountId: controls.account ? accountId : undefined, query, page: nextPage, pageSize: PAGE_SIZE,
    }
    try {
      const [overviewResponse, resultResponse] = await Promise.allSettled([
        services.reports.overview({ from: filter.from, to: filter.to, branchId: filter.branchId }),
        services.reports.query(reportId, filter),
      ] as const)
      if (generation !== requestGeneration.current) return
      if (overviewResponse.status === 'fulfilled') setOverview(overviewResponse.value)
      else setOverviewError(overviewResponse.reason instanceof Error ? overviewResponse.reason.message : 'Không tải được tổng quan.')
      if (resultResponse.status === 'fulfilled') {
        setResult(resultResponse.value); setHasRun(true)
      } else {
        setError(resultResponse.reason instanceof Error ? resultResponse.reason.message : 'Không tải được báo cáo.')
        setResult(null); setHasRun(false)
      }
    } finally { if (generation === requestGeneration.current) setLoading(false) }
  }

  useEffect(() => {
    void refresh(1)
    return () => { requestGeneration.current++ }
  }, [])

  function changeReport(value: ReportId) {
    setReportId(value); setPage(1); setResult(null); setHasRun(false); setError('')
    setFrom(''); setTo(''); setBranchId('ALL'); setStatus('ALL'); setType('ALL')
    setCurrencyFilter('ALL'); setAccountId('ALL'); setQuery(''); setOverview(null); setOverviewError('')
    setStatementQuery(''); setStatementPage(1); setStatementTotal(0); setStatementAccounts([]); setStatementError('')
  }

  function updateFilter<T>(setter: (value: T) => void, value: T) {
    setter(value); setPage(1)
  }

  const currency = (value: number) => formatCurrency(value)
  const statementRequired = reportId === 'account-statement'
  const branchChoices = [['ALL', 'Tất cả chi nhánh'], ...(branches.length ? branches.map((b) => [b.id, b.name] as const) : (dataSource === 'mock' ? mockBranchOptions : []))]

  return <section className="page-stack reports-workspace">
    <header className="page-title-row">
      <div><div className="eyebrow">KIỂM TOÁN VIÊN · PHÂN TÍCH DỮ LIỆU</div><h1>Trung tâm báo cáo</h1><p>{dataSource === 'api' ? '12 báo cáo nghiệp vụ qua Backend API.' : '12 báo cáo nghiệp vụ từ dữ liệu mock nhất quán trong trình duyệt.'}</p></div>
      <div className="title-actions"><button className="button button-outline" disabled={loading} onClick={() => void refresh(page)}><RefreshCw size={15} />Làm mới</button><button className="button button-primary" disabled={loading || !result?.rows.length || !report.csv} onClick={() => result && downloadCsv(report, result.rows, result.page)}><Download size={15} />Xuất CSV trang này</button></div>
    </header>

    {overview && <div className="report-kpi-grid">
      {[
        { label: 'TỔNG KHÁCH HÀNG', value: overview.customerCount.toLocaleString('vi-VN'), icon: UsersRound, tone: 'report-kpi-blue' },
        { label: 'TỔNG TÀI KHOẢN', value: overview.accountCount.toLocaleString('vi-VN'), icon: WalletCards, tone: 'report-kpi-green' },
        { label: dataSource === 'api' ? 'TỔNG SỐ DƯ API' : 'TỔNG SỐ DƯ MOCK', value: currency(overview.totalBalance), icon: Landmark, tone: 'report-kpi-violet' },
        { label: 'SỐ GIAO DỊCH', value: overview.transactionCount.toLocaleString('vi-VN'), icon: Activity, tone: 'report-kpi-orange' },
      ].map(({ label, value, icon: Icon, tone }) => <div className="report-kpi" key={label}><span className={`report-kpi-icon ${tone}`}><Icon size={17} /></span><small>{label}</small><strong>{value}</strong><span className="report-kpi-caption">Theo phạm vi lọc hiện tại</span></div>)}
    </div>}

    {overviewError && <p className="form-alert" role="alert">Không tải được tổng quan: {overviewError}</p>}
    {overview && <div className="report-chart-grid">
      <ChartPanel title="Giao dịch theo ngày" subtitle="Số giao dịch · ngày hạch toán" rows={(overview?.transactionsByDay ?? []).map((item) => ({ ...item, label: item.date.slice(5) }))} category="label" value="count" />
      <ChartPanel title="Giao dịch theo loại" subtitle="Số giao dịch · giá trị giao dịch gốc" rows={(overview?.transactionsByType ?? []).map((item) => ({ ...item, label: reportValueLabel('loaiGd', item.type) }))} category="label" value="count" />
      <ChartPanel title="Giao dịch theo chi nhánh" subtitle="Bao gồm nhóm chưa xác định chi nhánh" rows={(overview?.transactionsByBranch ?? []).map((item) => ({ ...item, label: item.branchName }))} category="label" value="count" />
    </div>}

    <div className="panel report-controls">
      <div className="report-picker-heading"><span className="report-kpi-icon report-kpi-blue"><FileSpreadsheet size={17} /></span><div><strong>Chọn báo cáo</strong><small>Danh mục 12 báo cáo nghiệp vụ</small></div></div>
      <label className="report-select-label">Báo cáo<select aria-label="Báo cáo" value={reportId} disabled={loading} onChange={(event) => changeReport(event.target.value as ReportId)}>{REPORTS.map((item, index) => <option key={item.id} value={item.id}>{String(index + 1).padStart(2, '0')} · {item.title}</option>)}</select></label>
      <p className="report-description">{report.description}</p>
      <div className="report-filter-grid">
        {controls.dates && <><label>Từ ngày<input type="date" value={from} disabled={loading} onChange={(event) => updateFilter(setFrom, event.target.value)} /></label><label>Đến ngày<input type="date" value={to} disabled={loading} onChange={(event) => updateFilter(setTo, event.target.value)} /></label></>}
        {controls.branch && <label>Chi nhánh<select value={branchId} disabled={loading} onChange={(event) => updateFilter(setBranchId, event.target.value)}>{branchChoices.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>}
        {controls.type && <label>Loại<select aria-label="Loại" value={type} disabled={loading} onChange={(event) => updateFilter(setType, event.target.value)}>{reportTypeOptions[controls.type].map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>}
        {controls.status && <label>Trạng thái<select aria-label="Trạng thái" value={status} disabled={loading} onChange={(event) => updateFilter(setStatus, event.target.value)}>{reportStatusOptions[controls.status].map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>}
        {reportId === 'balances-by-status-currency' && <label>Tiền tệ<select value={currencyFilter} disabled={loading} onChange={(event) => updateFilter(setCurrencyFilter, event.target.value)}><option value="ALL">Tất cả</option><option value="VND">VND</option></select></label>}
        {statementRequired && <>
          <label>Tìm tài khoản sao kê<input value={statementQuery} disabled={loading} onChange={(event) => {
            setStatementQuery(event.target.value); setStatementPage(1); setStatementAccounts([]); setStatementTotal(0); setAccountId('ALL')
          }} placeholder="Số tài khoản hoặc tên khách hàng" /></label>
          <label>Tài khoản<select aria-label="Tài khoản" value={accountId} disabled={loading || statementLoading} onChange={(event) => updateFilter(setAccountId, event.target.value)}><option value="ALL">Chọn tài khoản</option>{statementAccounts.map((item) => <option key={item.id} value={item.id}>{item.number} · {item.name}</option>)}</select></label>
          {statementLoading && <span>Đang tải tài khoản…</span>}
          {statementError && <span role="alert">{statementError} <button type="button" onClick={() => setStatementRetry((current) => current + 1)}>Thử tải lại</button></span>}
          {!statementLoading && !statementError && !statementAccounts.length && <span>Không tìm thấy tài khoản phù hợp.</span>}
          {!statementLoading && !statementError && statementAccounts.length > 0 && statementAccounts.length < statementTotal && <button type="button" onClick={() => setStatementPage((current) => current + 1)}>Tải thêm tài khoản</button>}
        </>}
        <label>Tìm trong kết quả<input value={query} disabled={loading} onChange={(event) => updateFilter(setQuery, event.target.value)} placeholder="Nhập từ khóa" /></label>
        <button className="button button-primary report-search-button" disabled={loading || (Boolean(controls.dates) && !!from && !!to && from > to)} onClick={() => void refresh(1)}>{loading ? 'Đang tải…' : 'Tìm kiếm báo cáo'}</button>
      </div>
      {error && <p className="form-alert" role="alert">{error}</p>}
    </div>

    <section className="panel report-result-panel">
      <div className="panel-heading"><div><span className="eyebrow">KẾT QUẢ TRUY VẤN</span><h2>{report.title}</h2><p>{hasRun && result ? `${result.totalCount.toLocaleString('vi-VN')} bản ghi phù hợp` : report.description}</p></div><span className="report-source-badge"><Building2 size={13} /> {dataSource === 'api' ? 'BACKEND API' : 'MOCK SERVICE'}</span></div>
      {loading ? <LoadingBlock label="Đang tổng hợp dữ liệu báo cáo…" /> : error && !result ? <EmptyState title="Không tải được báo cáo" text={error} /> : !hasRun || !result ? <EmptyState title="Chưa có kết quả" text="Chọn bộ lọc và tìm kiếm để xem dữ liệu." /> : result.rows.length === 0 ? <EmptyState title="Không có dữ liệu phù hợp" text="Thử thay đổi bộ lọc hoặc khoảng ngày." /> : <>
        <div className="table-scroll"><table className="data-table report-data-table"><thead><tr>{report.columns.map(([key, label]) => <th key={key}>{label}</th>)}</tr></thead><tbody>
          {result.rows.map((row) => <tr key={row.id}>{report.columns.map(([key]) => <td key={key} className={['soDu', 'tongSoDu', 'soTien', 'tongSoTien', 'soDuSau', 'soDuCuoi'].includes(key) ? 'amount-cell' : undefined}>{display(row[key] ?? null, key)}</td>)}</tr>)}
        </tbody></table></div>
        <Pagination page={result.page} pages={Math.ceil(result.totalCount / result.pageSize)} total={result.totalCount} pageSize={result.pageSize} onChange={(next) => void refresh(next)} />
        <p className="demo-footnote"><span className="demo-footnote-icon">i</span>{dataSource === 'api' ? 'CSV tải xuống chứa các dòng Backend đã trả về trên trang hiện tại.' : 'CSV tải xuống chứa các dòng đang hiển thị trên trang hiện tại. Dữ liệu là mock, không truy vấn Backend hoặc Oracle.'}</p>
      </>}
    </section>
  </section>
}
