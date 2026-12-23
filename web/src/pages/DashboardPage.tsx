import { Link, useLocation } from 'react-router-dom'
import { useAuth } from '../hooks/useAuth'
import { useBankData } from '../hooks/useBankData'
import { formatCurrency } from '../utils/format'
import { dataSource } from '../services/serviceFactory'
import { canAccessAdminWorkspace } from '../constants/adminWorkspaces'

export function DashboardPage() {
  const { session } = useAuth()
  const { summary, loading, error, refresh } = useBankData()
  const location = useLocation()
  const role = session?.role
  const system = role && canAccessAdminWorkspace(role, 'QUAN_TRI_HE_THONG', dataSource === 'api')
  const business = role && canAccessAdminWorkspace(role, 'QUAN_TRI_VIEN', dataSource === 'api')
  const links = role === 'GIAO_DICH_VIEN'
    ? [['/customers', 'Khách hàng'], ['/accounts', 'Tài khoản'], ['/deposit', 'Nạp tiền'], ['/withdraw', 'Rút tiền'], ['/transfer', 'Chuyển khoản'], ['/transactions', 'Giao dịch']]
    : role === 'KIEM_TOAN_VIEN'
      ? [['/audit', 'Nhật ký kiểm toán'], ['/reconciliation', 'Đối soát'], ['/reports', 'Báo cáo']]
      : [...(system ? [['/system', 'Quản trị hệ thống']] : []), ['/users', 'Người dùng'],
        ...(business ? [['/settings', 'Cấu hình'], ['/eod', 'Chốt sổ EOD']] : [])]

  return <section className="page-stack">
    <header className="page-title">
      <div>
        <small>{session?.branchName} · {dataSource === 'api' ? 'KẾT NỐI API' : 'MÔI TRƯỜNG DEMO'}</small>
        <h1>Xin chào, {session?.displayName}</h1>
        <p>{role === 'GIAO_DICH_VIEN'
          ? 'Tác nghiệp tại quầy trong phạm vi chi nhánh.'
          : role === 'KIEM_TOAN_VIEN'
            ? 'Tra cứu nhật ký, báo cáo và thực hiện đối soát chỉ đọc.'
            : system && !business ? 'Quản lý người dùng, phiên và trạng thái hệ thống.'
              : business && !system ? 'Quản lý người dùng nghiệp vụ, cấu hình, cấp quỹ và chốt sổ.'
                : 'Quản lý người dùng và cấu hình hệ thống.'}</p>
      </div>
      <button onClick={() => void refresh()} disabled={loading}>Làm mới</button>
    </header>
    {(location.state as { accessDenied?: boolean } | null)?.accessDenied && <p role="alert">Bạn không có quyền truy cập chức năng này.</p>}
    {error && <p role="alert">{error}</p>}
    {loading ? <p>Đang tải…</p> : summary && <div className="dashboard-kpis">
      {[
        ['Khách hàng', String(summary.customerCount)],
        ['Tài khoản', String(summary.accountCount)],
        ['Giao dịch', String(summary.transactionCount)],
        ['Tổng giá trị', formatCurrency(summary.transactionVolume)],
      ].map(([label, val]) => <div className="panel" key={label}><small>{label}</small><h2>{val}</h2></div>)}
    </div>}
    <div className="dashboard-kpis">
      {links.map(([to, label]) => <Link className="panel" key={to} to={to}><strong>{label}</strong><p>Mở chức năng</p></Link>)}
    </div>
    <p className="demo-footnote">{dataSource === 'api'
      ? 'Dữ liệu được tải trực tiếp từ Backend / Oracle khi có phiên JWT hợp lệ; lỗi API không chuyển sang Mock.'
      : 'Dữ liệu và thao tác chỉ nằm trong trình duyệt này. Không kết nối backend hoặc Oracle.'}</p>
  </section>
}
