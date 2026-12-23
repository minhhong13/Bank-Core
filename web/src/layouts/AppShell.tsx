import { useEffect, useMemo, useState } from 'react'
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Activity, ArrowDownLeft, ArrowLeftRight, ArrowUpRight, Bell, ChevronDown, CircleHelp, FileBarChart2, LayoutDashboard, Landmark, LogOut, Menu, Search, Settings2, ShieldCheck, Server, UsersRound, WalletCards, X } from 'lucide-react'
import { useAuth } from '../hooks/useAuth'
import { roleLabels } from '../types/bank'
import { useBankData } from '../hooks/useBankData'
import { formatCurrency } from '../utils/format'
import { Avatar, Modal, ToastViewport } from '../components/ui'
import { bankService, dataSource, writesAvailable } from '../services/serviceFactory'
import { adminWorkspaces, canAccessAdminWorkspace, roleWorkspaceRoutes } from '../constants/adminWorkspaces'

const tellerNav = [{ label: 'Tổng quan', to: '/dashboard', icon: LayoutDashboard },{ label: 'Khách hàng', to: '/customers', icon: UsersRound },{ label: 'Tài khoản', to: '/accounts', icon: WalletCards },{ label: 'Nạp tiền', to: '/deposit', icon: ArrowDownLeft },{ label: 'Rút tiền', to: '/withdraw', icon: ArrowUpRight },{ label: 'Chuyển khoản', to: '/transfer', icon: ArrowLeftRight },{ label: 'Lịch sử giao dịch', to: '/transactions', icon: Activity }]
const auditorNav = [{ label: 'Tổng quan', to: '/dashboard', icon: LayoutDashboard },{ label: 'Nhật ký kiểm toán', to: '/audit', icon: ShieldCheck },{ label: 'Đối soát', to: '/reconciliation', icon: Activity },{ label: 'Báo cáo', to: '/reports', icon: FileBarChart2 },{ label: 'Báo cáo giao dịch ngày', to: '/daily-summary', icon: FileBarChart2 }]
const adminNav = [{ label: 'Tổng quan', to: '/dashboard', icon: LayoutDashboard },{ label: 'Quản trị hệ thống', to: '/system', icon: Server },{ label: 'Người dùng', to: '/users', icon: UsersRound },{ label: 'Cấu hình', to: '/settings', icon: Settings2 },{ label: 'Chốt sổ EOD', to: '/eod', icon: Activity }]

export function AppShell() {
  const { displayName, signOut, session } = useAuth()
  const { customers, accounts, transactions, toasts, dismissToast } = useBankData()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  useEffect(() => {
    if (session && roleWorkspaceRoutes[session.role]?.includes(pathname)) bankService.system.recordAccess(session, pathname)
  }, [session, pathname])
  useEffect(() => {
    if (!session) return
    const record = () => bankService.system.recordUiError(session)
    window.addEventListener('error', record)
    window.addEventListener('unhandledrejection', record)
    return () => {
      window.removeEventListener('error', record)
      window.removeEventListener('unhandledrejection', record)
    }
  }, [session])
  const [mobileNav, setMobileNav] = useState(false)
  const [query, setQuery] = useState('')
  const [searchOpen, setSearchOpen] = useState(false)
  const [noticeOpen, setNoticeOpen] = useState(false)
  const [profileOpen, setProfileOpen] = useState(false)
  const [helpOpen, setHelpOpen] = useState(false)
  const systemAccess = Boolean(session && canAccessAdminWorkspace(session.role, 'QUAN_TRI_HE_THONG', dataSource === 'api'))
  const businessAccess = Boolean(session && canAccessAdminWorkspace(session.role, 'QUAN_TRI_VIEN', dataSource === 'api'))
  const navigation = session?.role === 'GIAO_DICH_VIEN' ? tellerNav : session?.role === 'KIEM_TOAN_VIEN' ? auditorNav
    : adminNav.filter(({ to }) => to === '/dashboard' || to === '/users' && (systemAccess || businessAccess)
      || to === '/system' && systemAccess || (to === '/settings' || to === '/eod') && businessAccess)
  const trimmedQuery = query.trim().toLocaleLowerCase('vi')
  const results = useMemo(() => {
    if (!trimmedQuery) return []
    const customerResults = customers.filter((item) => item.fullName.toLocaleLowerCase('vi').includes(trimmedQuery) || item.id.toLowerCase().includes(trimmedQuery)).slice(0, 3).map((item) => ({ title: item.fullName, subtitle: `Khách hàng · ${item.id}`, route: '/customers' }))
    const accountResults = accounts.filter((item) => item.number.replaceAll(' ', '').includes(trimmedQuery.replaceAll(' ', ''))).slice(0, 3).map((item) => ({ title: item.number, subtitle: `Tài khoản · ${formatCurrency(item.balance)}`, route: '/accounts' }))
    const transactionResults = transactions.filter((item) => item.code.toLowerCase().includes(trimmedQuery)).slice(0, 2).map((item) => ({ title: item.code, subtitle: `Giao dịch · ${formatCurrency(item.amount)}`, route: '/transactions' }))
    return [...customerResults, ...accountResults, ...transactionResults].slice(0, 6)
  }, [trimmedQuery, customers, accounts, transactions])

  const leave = () => { signOut(); navigate('/login', { replace: true }) }
  const activeLabel = navigation.find((item) => window.location.pathname.startsWith(item.to))?.label ?? 'Tổng quan'
  const today = new Intl.DateTimeFormat('vi-VN', { weekday: 'long', day: '2-digit', month: 'long', year: 'numeric' }).format(new Date())

  return <div className="app-frame">
    <div className={`mobile-scrim ${mobileNav ? 'visible' : ''}`} onClick={() => setMobileNav(false)} />
    <aside className={`sidebar ${mobileNav ? 'sidebar-open' : ''}`}>
      <Link to="/dashboard" className="brand-lockup" onClick={() => setMobileNav(false)}>
        <span className="brand-mark"><Landmark size={22} strokeWidth={1.8} /></span>
          <span><strong>bank<span>core</span>-nhom5</strong><small>OPERATIONS</small></span>
        <button type="button" className="mobile-close icon-button" aria-label="Đóng điều hướng" onClick={(event) => { event.preventDefault(); setMobileNav(false) }}><X size={20} /></button>
      </Link>
      <div className="environment-label"><span className="environment-dot" />{dataSource === 'mock' ? 'MÔI TRƯỜNG MÔ PHỎNG' : 'CHẾ ĐỘ API'}</div>
      <nav className="side-navigation" aria-label="Điều hướng chính">
        <div className="nav-caption">KHÔNG GIAN LÀM VIỆC</div>
        {navigation.map(({ label, to, icon: Icon }) => <div key={to}>
          {systemAccess && to === '/system' && <div className="nav-caption">{adminWorkspaces.QUAN_TRI_HE_THONG.label}</div>}
          {businessAccess && to === '/settings' && <div className="nav-caption">{adminWorkspaces.QUAN_TRI_VIEN.label}</div>}
          <NavLink to={to} onClick={() => setMobileNav(false)} className={({ isActive }) => `nav-link ${isActive ? 'nav-active' : ''}`}>
            <Icon size={18} strokeWidth={1.8} /><span>{label}</span>{label === 'Lịch sử giao dịch' && <span className="nav-count">{transactions.length}</span>}
          </NavLink>
        </div>)}
      </nav>
      <div className="sidebar-bottom">
        <div className="support-card"><span className="support-icon"><ShieldCheck size={17} /></span><div><strong>{dataSource === 'mock' ? 'Không gian an toàn' : 'Kết nối Backend'}</strong><span>{dataSource === 'mock' ? 'Dữ liệu lưu trên thiết bị này' : 'API lỗi không chuyển sang dữ liệu mô phỏng'}</span></div></div>
        <button className="nav-link sidebar-help" onClick={() => setHelpOpen(true)}><CircleHelp size={18} /><span>Trợ giúp & hướng dẫn</span></button>
        <div className="sidebar-version"><span>Bank Core Web</span><span>v0.1 · Demo</span></div>
      </div>
    </aside>

    <div className="workspace">
      <header className="topbar">
        <div className="topbar-left"><button className="icon-button mobile-menu" aria-label="Mở điều hướng" onClick={() => setMobileNav(true)}><Menu size={21} /></button><div className="breadcrumbs"><span>Bank Core</span><span className="crumb-divider">/</span><strong>{activeLabel}</strong></div></div>
        <div className="topbar-tools">
          <div className="global-search"><Search size={17} /><input value={query} onChange={(event) => setQuery(event.target.value)} onFocus={() => setSearchOpen(true)} onKeyDown={(event) => { if (event.key === 'Escape') setSearchOpen(false); if (event.key === 'Enter' && results[0]) { navigate(results[0].route); setSearchOpen(false) } }} placeholder="Tìm khách hàng, tài khoản…" aria-label="Tìm kiếm toàn cục" />{query && <button className="search-clear" onClick={() => setQuery('')} aria-label="Xóa tìm kiếm"><X size={14} /></button>}
            {searchOpen && query && <div className="search-popover">{results.length ? results.map((item) => <button key={`${item.route}-${item.title}`} onClick={() => { navigate(item.route); setSearchOpen(false); setQuery('') }}><Search size={15} /><span><strong>{item.title}</strong><small>{item.subtitle}</small></span></button>) : <div className="search-empty">Không tìm thấy kết quả phù hợp.</div>}</div>}
            {searchOpen && <button className="click-away" aria-label="Đóng tìm kiếm" onClick={() => setSearchOpen(false)} />}
          </div>
          <span className="today-label">{today}</span>
          <div className="toolbar-popover-wrap"><button className={`icon-button notification-button ${noticeOpen ? 'icon-button-active' : ''}`} aria-label="Thông báo" onClick={() => { setNoticeOpen(!noticeOpen); setProfileOpen(false) }}><Bell size={19} /><i /></button>{noticeOpen && <div className="toolbar-popover"><div className="popover-title"><strong>Thông báo</strong><span>Hôm nay</span></div>{dataSource === 'mock' ? <><div className="notice-item"><span className="notice-dot green" /><div><strong>Dữ liệu mô phỏng đã sẵn sàng</strong><p>Mọi thao tác chỉ lưu trên trình duyệt này.</p><small>Vừa xong</small></div></div><div className="notice-item"><span className="notice-dot blue" /><div><strong>Không kết nối ngân hàng thật</strong><p>Mock service đang được sử dụng.</p><small>Phiên hiện tại</small></div></div></> : <div className="notice-item"><span className="notice-dot blue" /><div><strong>Đang dùng Backend API</strong><p>Lỗi API không chuyển sang dữ liệu mô phỏng.</p><small>Phiên hiện tại</small></div></div>}</div>}</div>
          <div className="toolbar-popover-wrap"><button className="profile-trigger" onClick={() => { setProfileOpen(!profileOpen); setNoticeOpen(false) }}><Avatar name={displayName} size="small" /><span className="profile-name"><strong>{displayName}</strong><small>{session ? roleLabels[session.role] : ''}</small></span><ChevronDown size={15} /></button>{profileOpen && <div className="toolbar-popover profile-menu"><div className="profile-menu-head"><Avatar name={displayName} /><div><strong>{displayName}</strong><small>{session?.username} · {session ? roleLabels[session.role] : ''}</small></div></div><button onClick={() => { navigate('/password'); setProfileOpen(false) }}><Settings2 size={16} />Đổi mật khẩu</button><button className="signout-link" onClick={leave}><LogOut size={16} />Đăng xuất</button></div>}</div>
        </div>
      </header>
      <main className="main-content" onClick={() => { if (noticeOpen) setNoticeOpen(false); if (profileOpen) setProfileOpen(false) }}>
        {!writesAvailable && <p className="data-source-notice" role="status">API đang ở chế độ chỉ đọc. Các thao tác thay đổi dữ liệu được khóa.</p>}
        <Outlet />
      </main>
      <footer className="workspace-footer"><span>© 2026 Bank Core · Nền tảng ngân hàng lõi</span><span><span className="footer-indicator" />{dataSource === 'mock' ? 'MOCK SERVICE ĐANG HOẠT ĐỘNG' : 'BACKEND API · KHÔNG DÙNG MOCK'}</span></footer>
    </div>
    {helpOpen && <Modal title="Trợ giúp & hướng dẫn" subtitle={`Bank Core Web · ${dataSource === 'mock' ? 'môi trường mô phỏng' : 'chế độ API'}`} onClose={() => setHelpOpen(false)}><div className="help-content">{dataSource === 'mock' ? <><div className="help-demo-label"><ShieldCheck size={17} /><span><strong>Dữ liệu demo đang bật</strong><small>Mọi thay đổi chỉ được lưu trên thiết bị và trình duyệt này.</small></span></div><div className="help-grid">{session?.role === 'GIAO_DICH_VIEN' && <Link to="/customers" onClick={() => setHelpOpen(false)}><UsersRound size={17} /><span><strong>Quản lý khách hàng</strong><small>Tìm kiếm, thêm và chỉnh sửa hồ sơ.</small></span></Link>}{session?.role === 'GIAO_DICH_VIEN' && <Link to="/accounts" onClick={() => setHelpOpen(false)}><WalletCards size={17} /><span><strong>Tài khoản</strong><small>Xem số dư và lịch sử liên quan.</small></span></Link>}{session?.role === 'GIAO_DICH_VIEN' && <Link to="/transactions" onClick={() => setHelpOpen(false)}><Activity size={17} /><span><strong>Giao dịch demo</strong><small>Nạp, rút và chuyển khoản nội bộ.</small></span></Link>}{session?.role === 'KIEM_TOAN_VIEN' && <Link to="/reports" onClick={() => setHelpOpen(false)}><FileBarChart2 size={17} /><span><strong>Báo cáo</strong><small>Xem biểu đồ và xuất CSV.</small></span></Link>}</div><p className="help-disclaimer">Không nhập mật khẩu ngân hàng, thông tin thẻ hoặc dữ liệu nhạy cảm. Ứng dụng chưa kết nối backend hay Oracle.</p></> : <><div className="help-demo-label"><ShieldCheck size={17} /><span><strong>Chế độ API đang bật</strong><small>Dữ liệu nghiệp vụ chỉ đến từ Backend.</small></span></div><p className="help-disclaimer">Khi Backend lỗi hoặc chưa sẵn sàng, ứng dụng hiển thị trạng thái lỗi và không chuyển sang dữ liệu mô phỏng.</p></>}</div></Modal>}
    <ToastViewport toasts={toasts} dismiss={dismissToast} />
  </div>
}
