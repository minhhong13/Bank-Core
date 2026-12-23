import { useEffect, useMemo, useState } from 'react'
import { EmptyState, LoadingBlock } from '../components/ui'
import { Pagination } from '../components/TableTools'
import { useBankData } from '../hooks/useBankData'
import type { EmployeeDraft, EmployeeView, UserRole, UserStatus } from '../types/bank'
import type { ServiceErrorScenario } from '../services/errorHandling'
import { branchOptions as mockBranchOptions } from '../constants/branches'
import { dataSource, writesAvailable } from '../services/serviceFactory'
import { useAuth } from '../hooks/useAuth'
import { assignableEmployeeRoles } from '../constants/adminWorkspaces'
import { roleLabels } from '../types/bank'

const employeeFields: Array<{ key: 'employeeCode' | 'displayName' | 'username'; label: string }> = [
  { key: 'employeeCode', label: 'Mã nhân viên' },
  { key: 'displayName', label: 'Họ và tên' },
  { key: 'username', label: 'Tên đăng nhập' },
]

const statusLabels: Record<UserStatus, string> = {
  HOAT_DONG: 'Hoạt động',
  KHOA: 'Đã khóa',
}

export function AdminUsersPage() {
  const { services, branches, notify } = useBankData()
  const { session } = useAuth()
  const roleOptions: readonly UserRole[] = dataSource === 'api' ? ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI']
    : session ? assignableEmployeeRoles(session.role) : []
  const option = (role: UserRole) => <option key={role} value={role}>{roleLabels[role]}</option>
  const branchChoices = branches.length
    ? branches.map((b) => [b.id, b.name] as const)
    : dataSource === 'mock' ? mockBranchOptions : []
  const defaultBranch = branchChoices[0]?.[0] ?? ''

  const [users, setUsers] = useState<EmployeeView[]>([])
  const [draft, setDraft] = useState<EmployeeDraft>({ employeeCode: '', displayName: '', branchId: defaultBranch, username: '', role: 'GIAO_DICH_VIEN' })
  const [temp, setTemp] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [busyUserId, setBusyUserId] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [roleFilter, setRoleFilter] = useState<UserRole | 'ALL'>('ALL')
  const [statusFilter, setStatusFilter] = useState<UserStatus | 'ALL'>('ALL')
  const [page, setPage] = useState(1)
  const [loadError, setLoadError] = useState('')
  const filtered = useMemo(() => users.filter((user) => {
    const needle = query.trim().toLocaleLowerCase('vi')
    return (!needle || [user.displayName, user.username, user.employeeCode, user.branchName].some((value) => value.toLocaleLowerCase('vi').includes(needle)))
      && (roleFilter === 'ALL' || user.role === roleFilter) && (statusFilter === 'ALL' || user.status === statusFilter)
  }), [users, query, roleFilter, statusFilter])
  const pages = Math.max(1, Math.ceil(filtered.length / 10))
  useEffect(() => { setPage(1) }, [query, roleFilter, statusFilter])
  useEffect(() => { if (page > pages) setPage(pages) }, [page, pages])

  useEffect(() => {
    if (!draft.branchId && defaultBranch) {
      setDraft((current) => ({ ...current, branchId: defaultBranch }))
    }
  }, [defaultBranch, draft.branchId])

  async function load() {
    setLoading(true); setLoadError('')
    try { setUsers(await services.admin.listUsers()) }
    catch (cause) { setLoadError(cause instanceof Error ? cause.message : 'Không tải được danh sách người dùng.') }
    finally { setLoading(false) }
  }

  useEffect(() => { void load() }, [services])

  async function create(event: React.FormEvent) {
    event.preventDefault()
    if (!window.confirm('Xác nhận tạo nhân viên và sinh mật khẩu tạm?')) return
    setError('')
    setSaving(true)
    try {
      const result = await services.admin.createEmployee(draft)
      setTemp(`${result.user.username} / ${result.temporaryPassword}`)
      setDraft({ employeeCode: '', displayName: '', branchId: defaultBranch, username: '', role: 'GIAO_DICH_VIEN' })
      await load()
      notify(dataSource === 'api' ? 'Đã tạo người dùng' : 'Đã tạo người dùng demo', result.user.username)
    } catch (cause) { setError(cause instanceof Error ? cause.message : 'Không tạo được người dùng.') }
    finally { setSaving(false) }
  }

  async function role(id: string, nextRole: UserRole) {
    if (!window.confirm('Xác nhận thay đổi vai trò người dùng? Phiên cũ sẽ hết hiệu lực.')) return
    setError('')
    setBusyUserId(id)
    try { await services.admin.setRole(id, nextRole); await load(); notify('Đã cập nhật vai trò', id) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không đổi được vai trò.') }
    finally { setBusyUserId(null) }
  }

  async function status(id: string, nextStatus: 'HOAT_DONG' | 'KHOA') {
    if (!window.confirm(nextStatus === 'KHOA' ? 'Xác nhận khóa người dùng?' : 'Xác nhận mở khóa người dùng?')) return
    setError('')
    setBusyUserId(id)
    try { await services.admin.setStatus(id, nextStatus); await load(); notify('Đã cập nhật trạng thái', id) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không đổi được trạng thái.') }
    finally { setBusyUserId(null) }
  }

  async function simulateError(scenario: ServiceErrorScenario) {
    setError('')
    try { await services.admin.simulateError?.(scenario) }
    catch (cause) { setError(cause instanceof Error ? cause.message : 'Không thể mô phỏng lỗi.') }
  }

  return <section className="page-stack">
    <h1>Quản lý người dùng</h1>
    <div className="panel">
      <div className="filter-row">
        <label>Tìm nhân viên<input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tên, mã, tài khoản hoặc chi nhánh" /></label>
        <label>Vai trò<select value={roleFilter} onChange={(event) => setRoleFilter(event.target.value as typeof roleFilter)}><option value="ALL">Tất cả vai trò</option>{roleOptions.map(option)}</select></label>
        <label>Trạng thái<select value={statusFilter} onChange={(event) => setStatusFilter(event.target.value as typeof statusFilter)}><option value="ALL">Tất cả trạng thái</option><option value="HOAT_DONG">Hoạt động</option><option value="KHOA">Đã khóa</option></select></label>
      </div>
      {loading ? <LoadingBlock label="Đang tải người dùng…" /> : loadError ? <p role="alert">{loadError} <button type="button" onClick={() => void load()}>Thử tải lại</button></p> : filtered.length === 0 ? <EmptyState title="Không tìm thấy người dùng" text="Thử thay đổi bộ lọc hoặc kiểm tra danh sách nhân viên." /> : <><div className="table-scroll">
        <table className="data-table"><thead><tr><th>Nhân viên</th><th>Tên đăng nhập</th><th>Chi nhánh</th><th>Vai trò</th><th>Trạng thái</th><th>Thao tác</th></tr></thead>
          <tbody>{filtered.slice((page - 1) * 10, page * 10).map((user) => <tr key={user.userId}>
            <td>{user.displayName} · {user.employeeCode}</td><td>{user.username}</td><td>{user.branchName}</td>
            <td><select value={user.role} disabled={!writesAvailable || busyUserId === user.userId} onChange={(event) => void role(user.userId, event.target.value as UserRole)}>
              {roleOptions.map(option)}
            </select></td>
            <td>{statusLabels[user.status]}</td>
            <td><button type="button" disabled={!writesAvailable || busyUserId === user.userId} onClick={() => void status(user.userId, user.status === 'KHOA' ? 'HOAT_DONG' : 'KHOA')}>
              {user.status === 'KHOA' ? 'Mở khóa' : 'Khóa'}
            </button></td>
          </tr>)}</tbody>
        </table>
      </div><Pagination page={page} pages={pages} total={filtered.length} pageSize={10} onChange={setPage} /></>}
    </div>

    <form className="panel form-grid" onSubmit={create}>
      <h2>Tạo nhân viên</h2>
      {employeeFields.map(({ key, label }) => <label key={key}>{label}
        <input required disabled={saving} value={draft[key]} onChange={(event) => setDraft({ ...draft, [key]: event.target.value })} />
      </label>)}
      <label>Chi nhánh<select required disabled={saving} value={draft.branchId} onChange={(event) => setDraft({ ...draft, branchId: event.target.value })}>
        {branchChoices.map(([id, name]) => <option key={id} value={id}>{name}</option>)}
      </select></label>
      <label>Vai trò<select disabled={saving} value={draft.role} onChange={(event) => setDraft({ ...draft, role: event.target.value as UserRole })}>
        {roleOptions.map(option)}
      </select></label>
      {error && <p role="alert">{error}</p>}
      <button className="button button-primary" disabled={!writesAvailable || saving || !draft.branchId}>{saving ? 'Đang tạo…' : 'Tạo và sinh mật khẩu tạm'}</button>
    </form>

    {services.admin.simulateError && <div className="panel">
      <h2>Thử xử lý lỗi (mock)</h2><p className="demo-footnote">Các nút chỉ mô phỏng phản hồi lỗi; không tạo nhân viên hay thay đổi dữ liệu.</p>
      <button type="button" onClick={() => void simulateError('EMPLOYEE_ROLE_MISMATCH')}>Vai trò không khớp loại người dùng</button>{' '}
      <button type="button" onClick={() => void simulateError('INTEGRITY_VIOLATION')}>Lỗi toàn vẹn dữ liệu</button>
    </div>}

    {temp && <div className="panel">Mật khẩu tạm (hiển thị một lần): <strong>{temp}</strong> <button type="button" onClick={() => setTemp('')}>Đã lưu</button></div>}
  </section>
}
