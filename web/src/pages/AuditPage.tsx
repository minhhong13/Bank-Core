import { useEffect, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import type { AuditLog } from '../types/bank'

const tableLabels: Record<string, string> = {
  KHACH_HANG: 'Khách hàng',
  TAI_KHOAN: 'Tài khoản',
  GIAO_DICH: 'Giao dịch',
  NGUOI_DUNG: 'Người dùng',
  LOAI_TAI_KHOAN: 'Loại tài khoản',
  BIEU_LAI_SUAT: 'Biểu lãi suất',
}

const actionLabels: Record<AuditLog['action'], string> = {
  INSERT: 'Tạo mới',
  UPDATE: 'Cập nhật',
  DELETE: 'Xóa',
}

const fieldLabels: Record<string, string> = {
  username: 'Tên đăng nhập',
  role: 'Vai trò',
  status: 'Trạng thái',
  sessionVersion: 'Phiên đăng nhập',
  failedLoginCount: 'Số lần đăng nhập sai',
  lockedUntil: 'Thời điểm hết khóa',
  employeeCode: 'Mã nhân viên',
  displayName: 'Họ và tên',
  branchId: 'Mã chi nhánh',
  branchName: 'Chi nhánh',
  fullName: 'Họ và tên',
  phone: 'Số điện thoại',
  email: 'Email',
  address: 'Địa chỉ',
  nationalIdMasked: 'Số giấy tờ đã che',
  ho_ten: 'Họ và tên',
  cn_quan_ly_id: 'Mã chi nhánh quản lý',
  so_tai_khoan: 'Số tài khoản',
  ltk: 'Loại tài khoản',
  kh_id: 'Mã khách hàng',
  cn_id: 'Mã chi nhánh',
  trang_thai: 'Trạng thái',
  so_du: 'Số dư',
  ngay_dong: 'Ngày đóng',
  freezeReason: 'Lý do phong tỏa',
  unfreezeReason: 'Lý do mở phong tỏa',
  ky_han_thang: 'Kỳ hạn (tháng)',
  lai_suat_nam: 'Lãi suất năm',
  hieu_luc_tu: 'Hiệu lực từ',
  minimumBalance: 'Số dư tối thiểu',
  transactionLimit: 'Hạn mức mỗi giao dịch',
  dailyLimit: 'Hạn mức mỗi ngày',
  transferFee: 'Phí chuyển tiền',
  gd_hoan_tac_id: 'Mã giao dịch hoàn tác',
  ly_do: 'Lý do',
  passwordChanged: 'Đã đổi mật khẩu',
}

const valueLabels: Record<string, string> = {
  HOAT_DONG: 'Hoạt động',
  KHOA: 'Đã khóa',
  TAM_KHOA: 'Tạm khóa',
  PHONG_TOA: 'Phong tỏa',
  DONG: 'Đã đóng',
  GIAO_DICH_VIEN: 'Giao dịch viên',
  KIEM_TOAN_VIEN: 'Kiểm toán viên',
  QUAN_TRI: 'Quản trị',
  THANH_TOAN: 'Thanh toán',
  TIET_KIEM: 'Tiết kiệm',
  true: 'Có',
  false: 'Không',
}

const tableOptions = [
  ['ALL', 'Tất cả đối tượng'],
  ...Object.entries(tableLabels),
]

function formatDateTime(value: string) {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeStyle: 'medium', timeZone: 'Asia/Ho_Chi_Minh' }).format(date)
}

function flattenAuditValue(value: Record<string, unknown> | null) {
  const rows: Array<{ label: string; value: unknown }> = []
  const visit = (key: string, current: unknown) => {
    if (Array.isArray(current)) {
      current.forEach((item, index) => visit(`${key} ${index + 1}`, item))
      return
    }
    if (current !== null && typeof current === 'object') {
      Object.entries(current as Record<string, unknown>).forEach(([childKey, child]) => visit(key ? `${key}.${childKey}` : childKey, child))
      return
    }
    rows.push({ label: key, value: current })
  }

  if (value) Object.entries(value).forEach(([key, current]) => visit(key, current))
  return rows.map((row, index) => ({
    label: row.label.split('.').map((part) => fieldLabels[part] ?? fieldLabels[part.replace(/ \d+$/, '')] ?? `Thông tin khác ${index + 1}`).join(' · '),
    value: row.value,
  }))
}

function displayValue(value: unknown) {
  if (value === null || value === undefined || value === '') return '—'
  const text = String(value)
  return valueLabels[text] ?? text
}

function AuditValues({ title, value }: { title: string; value: Record<string, unknown> | null }) {
  const rows = flattenAuditValue(value)
  return <section className="audit-values-section">
    <h3>{title}</h3>
    {rows.length === 0 ? <p className="audit-no-values">Không có thông tin.</p> : <div className="table-scroll">
      <table className="data-table audit-values-table">
        <thead><tr><th>Thông tin</th><th>Giá trị</th></tr></thead>
        <tbody>{rows.map((row, index) => <tr key={`${row.label}-${index}`}><td>{row.label}</td><td>{displayValue(row.value)}</td></tr>)}</tbody>
      </table>
    </div>}
  </section>
}

export function AuditPage() {
  const { services } = useBankData()
  const [rows, setRows] = useState<AuditLog[]>([])
  const [table, setTable] = useState('ALL')
  const [action, setAction] = useState<'ALL' | AuditLog['action']>('ALL')
  const [actor, setActor] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(1)
  const [detail, setDetail] = useState<AuditLog | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    setLoading(true)
    setError('')
    setDetail(null)
    setPage(1)
    if (from && to && from > to) {
      setRows([]); setError('Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.'); setLoading(false)
      return () => { active = false }
    }
    void services.audit.search({ tableName: table, action, actor, from, to })
      .then((result) => { if (active) setRows(result) })
      .catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : 'Không tải được nhật ký kiểm toán.') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [services, table, action, actor, from, to])

  const pageSize = 15
  const pages = Math.max(1, Math.ceil(rows.length / pageSize))

  return <section className="page-stack">
    <h1>Nhật ký kiểm toán</h1>
    <div className="panel">
      <div className="filter-row">
        <label>Đối tượng<select value={table} onChange={(event) => setTable(event.target.value)}>{tableOptions.map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
        <label>Thao tác<select value={action} onChange={(event) => setAction(event.target.value as typeof action)}><option value="ALL">Tất cả</option>{Object.entries(actionLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}</select></label>
        <label>Tài khoản thực hiện<input value={actor} placeholder="Tìm theo tài khoản" onChange={(event) => setActor(event.target.value)} /></label>
        <label>Từ ngày<input type="date" value={from} max={to || undefined} onChange={(event) => setFrom(event.target.value)} /></label>
        <label>Đến ngày<input type="date" value={to} min={from || undefined} onChange={(event) => setTo(event.target.value)} /></label>
      </div>
      {error && <p role="alert">{error}</p>}
      {loading ? <LoadingBlock label="Đang tải nhật ký…" /> : rows.length === 0 ? <EmptyState title="Không có bản ghi kiểm toán" text="Thử thay đổi bộ lọc hoặc kiểm tra lại sau." /> : <div className="table-scroll">
        <table className="data-table"><thead><tr><th>Thời điểm</th><th>Đối tượng / mã bản ghi</th><th>Thao tác</th><th>Tài khoản thực hiện</th><th></th></tr></thead>
          <tbody>{rows.slice((page - 1) * pageSize, page * pageSize).map((row) => <tr key={row.id}><td>{formatDateTime(row.occurredAt)}</td><td>{tableLabels[row.tableName] ?? 'Đối tượng khác'} / {row.recordKey}</td><td>{actionLabels[row.action]}</td><td>{row.actorName}</td><td><button onClick={() => setDetail(row)}>Xem chi tiết</button></td></tr>)}</tbody>
        </table>
      </div>}
      {!loading && !error && rows.length > 0 && <Pagination page={page} pages={pages} total={rows.length} pageSize={pageSize} onChange={setPage} />}
      {detail && <section className="panel audit-detail-panel" aria-label="Chi tiết bản ghi kiểm toán">
        <div className="audit-detail-heading"><h2>Chi tiết bản ghi</h2><button type="button" onClick={() => setDetail(null)}>Đóng</button></div>
        <dl className="audit-detail-meta">
          <div><dt>Mã kiểm toán</dt><dd>{detail.id}</dd></div>
          <div><dt>Thời điểm</dt><dd>{formatDateTime(detail.occurredAt)}</dd></div>
          <div><dt>Người thực hiện</dt><dd>{detail.actorName}</dd></div>
          <div><dt>Mã người thực hiện</dt><dd>{detail.actorId}</dd></div>
          <div><dt>Thao tác</dt><dd>{actionLabels[detail.action]}</dd></div>
          <div><dt>Đối tượng</dt><dd>{tableLabels[detail.tableName] ?? 'Đối tượng khác'} · {detail.recordKey}</dd></div>
        </dl>
        <div className="audit-values-grid">
          <AuditValues title="Thông tin trước thao tác" value={detail.oldValue} />
          <AuditValues title="Thông tin sau thao tác" value={detail.newValue} />
        </div>
      </section>}
    </div>
  </section>
}
