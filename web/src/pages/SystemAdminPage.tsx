import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { EmptyState, LoadingBlock, PageTitle } from '../components/ui'
import { Pagination, TableToolbar } from '../components/TableTools'
import { canAccessAdminWorkspace, roleWorkspaceRoutes } from '../constants/adminWorkspaces'
import { useAuth } from '../hooks/useAuth'
import { bankService, dataSource } from '../services/serviceFactory'
import type { SystemConfig, SystemEvent, SystemEventKind, SystemHealth, SystemSession } from '../services/interfaces/SystemService'
import { roleLabels, type UserRole, type UserSession } from '../types/bank'

type Tab = 'sessions' | 'events' | 'health' | 'config'
const tabs: Array<[Tab, string]> = [
  ['sessions', 'Phiên đăng nhập'], ['events', 'Nhật ký truy cập và lỗi'],
  ['health', 'Trạng thái dịch vụ'], ['config', 'Cấu hình và phân quyền'],
]
const eventLabels: Record<SystemEventKind, string> = {
  LOGIN_OK: 'Đăng nhập thành công', LOGIN_FAILED: 'Đăng nhập thất bại', LOGOUT: 'Đăng xuất',
  ACCESS: 'Truy cập trang', ACCESS_DENIED: 'Từ chối truy cập', SESSION_REVOKED: 'Thu hồi phiên', UI_ERROR: 'Lỗi giao diện',
  CONFIG_UPDATED: 'Cập nhật cấu hình',
}
const sessionLabels: Record<SystemSession['status'], string> = {
  ACTIVE: 'Đang hoạt động', REVOKED: 'Đã thu hồi', SIGNED_OUT: 'Đã đăng xuất', EXPIRED: 'Hết hạn',
}
const routeLabels: Record<string, string> = {
  '/dashboard': 'Tổng quan', '/password': 'Đổi mật khẩu', '/customers': 'Khách hàng', '/accounts': 'Tài khoản',
  '/deposit': 'Nộp tiền', '/withdraw': 'Rút tiền', '/transfer': 'Chuyển khoản', '/transactions': 'Lịch sử giao dịch',
  '/audit': 'Nhật ký kiểm toán', '/reconciliation': 'Đối soát', '/reports': 'Báo cáo', '/daily-summary': 'Báo cáo giao dịch ngày',
  '/system': 'Quản trị hệ thống', '/users': 'Người dùng', '/settings': 'Cấu hình nghiệp vụ', '/eod': 'Chốt sổ',
}
const formatTime = (value: string) => new Intl.DateTimeFormat('vi-VN', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value))
const healthLabels = { UP: 'Hoạt động', DOWN: 'Không sẵn sàng', UNKNOWN: 'Chưa xác định' }
const pageSize = 10

function MockSystemConfig({ actor }: { actor: UserSession }) {
  const [config, setConfig] = useState<SystemConfig | null>(null)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    let active = true
    void bankService.system.getConfig(actor).then((value) => { if (active) setConfig(value) })
      .catch(() => { if (active) setError('Không tải được cấu hình mô phỏng.') })
    return () => { active = false }
  }, [actor])

  async function save(event: React.FormEvent) {
    event.preventDefault()
    if (!config || !window.confirm('Lưu cấu hình mô phỏng? Giới hạn nhật ký mới có thể loại bỏ sự kiện cũ nhất.')) return
    setBusy(true); setError(''); setMessage('')
    try {
      setConfig(await bankService.system.updateConfig(actor, config))
      setMessage('Đã lưu cấu hình mô phỏng. Thời hạn mới áp dụng cho phiên tạo sau đó.')
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không lưu được cấu hình.') }
    finally { setBusy(false) }
  }

  return <form className="form-grid" onSubmit={save}>
    <h3>Cấu hình hệ thống mô phỏng</h3>
    {error && <p role="alert">{error}</p>}{message && <p role="status">{message}</p>}
    {!config ? !error && <LoadingBlock /> : <>
      <label>Thời hạn phiên mới<select value={config.sessionHours} onChange={(event) => setConfig({ ...config, sessionHours: Number(event.target.value) as SystemConfig['sessionHours'] })}>
        {[1, 4, 8].map((hours) => <option key={hours} value={hours}>{hours} giờ</option>)}
      </select></label>
      <label>Số sự kiện lưu tối đa<select value={config.eventRetention} onChange={(event) => setConfig({ ...config, eventRetention: Number(event.target.value) as SystemConfig['eventRetention'] })}>
        {[50, 100, 300].map((count) => <option key={count} value={count}>{count}</option>)}
      </select></label>
      <button className="button button-primary" disabled={busy}>{busy ? 'Đang lưu…' : 'Lưu cấu hình mô phỏng'}</button>
    </>}
  </form>
}

export function SystemAdminPage() {
  const { session, signOut } = useAuth()
  const navigate = useNavigate()
  const [tab, setTab] = useState<Tab>('sessions')
  const [sessions, setSessions] = useState<SystemSession[]>([])
  const [events, setEvents] = useState<SystemEvent[]>([])
  const [health, setHealth] = useState<SystemHealth | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [query, setQuery] = useState('')
  const [kind, setKind] = useState<SystemEventKind | 'ALL'>('ALL')
  const [page, setPage] = useState(1)
  const [revision, setRevision] = useState(0)

  useEffect(() => {
    let active = true
    setError(''); setNotice(''); setQuery(''); setKind('ALL'); setPage(1)
    if (!session || (tab !== 'sessions' && tab !== 'events')) { setLoading(false); return }
    if (dataSource === 'api') { setLoading(false); return }
    setLoading(true)
    const request = tab === 'sessions'
      ? bankService.system.listSessions(session).then((rows) => { if (active) setSessions(rows) })
      : bankService.system.listEvents(session).then((rows) => { if (active) setEvents(rows) })
    void request.catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : 'Không tải được dữ liệu.') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [session, tab, revision])

  const filteredSessions = useMemo(() => sessions.filter((item) =>
    item.username.toLowerCase().includes(query.trim().toLowerCase())), [sessions, query])
  const filteredEvents = useMemo(() => events.filter((item) =>
    (kind === 'ALL' || item.kind === kind) && (!query.trim() || (item.actor ?? '').toLowerCase().includes(query.trim().toLowerCase())
      || (item.route ? routeLabels[item.route] ?? '' : '').toLowerCase().includes(query.trim().toLowerCase()))), [events, query, kind])

  async function revoke(item: SystemSession) {
    if (!session || !window.confirm('Xác nhận thu hồi phiên đăng nhập mô phỏng này?')) return
    setError(''); setNotice('')
    try {
      await bankService.system.revokeSession(session, item.id)
      if (item.id === session.mockSessionId) { signOut(); navigate('/login', { replace: true }); return }
      setSessions(await bankService.system.listSessions(session))
      setNotice('Đã thu hồi phiên mô phỏng.')
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không thu hồi được phiên.') }
  }

  async function checkHealth() {
    if (!session) return
    setLoading(true); setError(''); setHealth(null)
    try { setHealth(await bankService.system.health(session)) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không kiểm tra được trạng thái.') }
    finally { setLoading(false) }
  }

  if (!session || !canAccessAdminWorkspace(session.role, 'QUAN_TRI_HE_THONG', dataSource === 'api')) return <p role="alert">Bạn không có quyền truy cập.</p>
  const total = tab === 'sessions' ? filteredSessions.length : filteredEvents.length
  const pages = Math.max(1, Math.ceil(total / pageSize))
  const currentPage = Math.min(page, pages)
  const slice = <T,>(items: T[]) => items.slice((currentPage - 1) * pageSize, currentPage * pageSize)

  return <section className="page-stack">
    <PageTitle eyebrow="QUẢN TRỊ" title="Quản trị hệ thống"
      subtitle="Theo dõi phiên, truy cập và trạng thái dịch vụ." />
    <div className="panel page-stack">
      <div className="pagination-controls" aria-label="Nội dung quản trị">
        {tabs.map(([id, label]) => <button key={id} className={tab === id ? 'button button-primary' : 'button button-secondary'}
          aria-pressed={tab === id} onClick={() => { setTab(id); setError(''); setHealth(null) }}>{label}</button>)}
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {(tab === 'sessions' || tab === 'events') && dataSource === 'api' ? <EmptyState title="Chưa có API được duyệt"
        text="Phiên và nhật ký kỹ thuật cần hợp đồng và quyền Backend được xác nhận." /> : null}
      {(tab === 'sessions' || tab === 'events') && dataSource === 'mock' && <>
        <p className="data-source-notice">Dữ liệu MOCK lưu trên trình duyệt này.</p>
        <TableToolbar query={query} setQuery={(value) => { setQuery(value); setPage(1) }}
          placeholder={tab === 'sessions' ? 'Tìm tên đăng nhập' : 'Tìm người dùng hoặc trang'}>
          {tab === 'events' && <select aria-label="Loại nhật ký" value={kind} onChange={(event) => { setKind(event.target.value as SystemEventKind | 'ALL'); setPage(1) }}>
            <option value="ALL">Tất cả sự kiện</option>{Object.entries(eventLabels).map(([id, label]) => <option key={id} value={id}>{label}</option>)}
          </select>}
          <button className="button button-secondary" onClick={() => setRevision((value) => value + 1)}>Làm mới</button>
        </TableToolbar>
        {loading ? <LoadingBlock /> : !error && total === 0 ? <EmptyState title="Không có kết quả" text="Thử thay đổi bộ lọc hoặc làm mới." /> : !error && <div className="table-scroll">
          {tab === 'sessions' ? <table className="data-table"><thead><tr><th>Người dùng</th><th>Bắt đầu</th><th>Hết hạn</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
            <tbody>{slice(filteredSessions).map((item) => <tr key={item.id}><td>{item.username}</td><td>{formatTime(item.createdAt)}</td><td>{formatTime(item.expiresAt)}</td>
              <td>{sessionLabels[item.status]}</td><td>{item.status === 'ACTIVE' ? <button className="button button-secondary" onClick={() => void revoke(item)}>Thu hồi</button> : '—'}</td></tr>)}</tbody></table>
            : <table className="data-table"><thead><tr><th>Thời gian</th><th>Người dùng</th><th>Sự kiện</th><th>Trang</th></tr></thead>
              <tbody>{slice(filteredEvents).map((item) => <tr key={item.id}><td>{formatTime(item.occurredAt)}</td><td>{item.actor ?? 'Chưa xác định'}</td>
                <td>{eventLabels[item.kind] ?? 'Sự kiện khác'}</td><td>{item.route ? routeLabels[item.route] ?? '—' : '—'}</td></tr>)}</tbody></table>}
        </div>}
        {!loading && !error && <Pagination page={currentPage} pages={pages} total={total} pageSize={pageSize} onChange={setPage} />}
      </>}
      {tab === 'health' && <>
        <p>{dataSource === 'mock' ? 'Chế độ MOCK không kiểm tra Backend hoặc Oracle.' : 'Kiểm tra qua điểm trạng thái Backend hiện có.'}</p>
        <button className="button button-primary" disabled={loading} onClick={() => void checkHealth()}>{loading ? 'Đang kiểm tra…' : 'Kiểm tra trạng thái'}</button>
        {health && <div role="status"><p>Backend · {health.source === 'mock' ? 'Chưa kiểm tra' : healthLabels[health.backend]}</p>
          <p>Oracle · {health.source === 'mock' ? 'Chưa kiểm tra' : healthLabels[health.oracle]}</p><small>{formatTime(health.checkedAt)}</small></div>}
      </>}
      {tab === 'config' && <>
        <p>Nguồn dữ liệu hiện tại · {dataSource === 'mock' ? 'MOCK' : 'API'}</p>
        <p>{dataSource === 'mock' ? 'Hai vai trò quản trị được kiểm tra riêng trong dịch vụ Mock.'
          : 'Backend hiện dùng vai trò QUAN_TRI. Phân quyền riêng cần được triển khai tại Backend.'}</p>
        <p>Quyền điều hướng hiện tại</p>
        <div className="table-scroll"><table className="data-table"><thead><tr><th>Vai trò</th><th>Trang</th></tr></thead>
          <tbody>{(Object.keys(roleWorkspaceRoutes) as UserRole[]).filter((role) => dataSource === 'api'
            ? role !== 'QUAN_TRI_HE_THONG' && role !== 'QUAN_TRI_VIEN' : role !== 'QUAN_TRI').map((role) => <tr key={role}><td>{roleLabels[role]}</td>
            <td>{roleWorkspaceRoutes[role].map((path) => routeLabels[path]).join(', ')}</td></tr>)}</tbody></table></div>
        <p><Link to="/users">Quản lý người dùng và vai trò</Link>{dataSource === 'api' && <> · <Link to="/settings">Cấu hình nghiệp vụ</Link> · <Link to="/eod">Chốt sổ</Link></>}</p>
        <p>Phân quyền dữ liệu và cấu hình xác thực thật do Backend và nhà cung cấp danh tính quản lý.</p>
        {dataSource === 'mock' ? <MockSystemConfig actor={session} /> : <p>Chưa có API quản lý cấu hình hệ thống được duyệt.</p>}
      </>}
    </div>
  </section>
}
