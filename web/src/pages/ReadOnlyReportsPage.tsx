import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { readOnlyIdentityEnabled, readOnlyReportsEnabled } from '../services/readOnly/config'
import { blockedReadOnlyReports, isReadOnlyReport, reportControlsFor } from '../services/readOnly/reportCatalog'
import { formatOracleAmount, providerLogoutEnabled, ReadOnlyApiError, readOnlyOidc, readOnlyRequest, validateIdToken, validateOidcMetadata, validateReadOnlyIdentity, validateReadOnlyReport, type OracleReportPage, type ReadOnlyIdentity, type ReadOnlyReportId, type ReadOnlyRole, type ReadOnlySession } from '../services/readOnly/oidc'
import { formatDateTime } from '../utils/format'
import { csvCell, reportStatusOptions, reportTypeOptions, reportValueLabel } from '../utils/reportPresentation'
import type { User } from 'oidc-client-ts'

let callback: { search: string; result: Promise<User> } | undefined
let logoutCallback: { search: string; result: Promise<unknown> } | undefined
const roleLabels: Record<ReadOnlyRole, string> = {
  GIAO_DICH_VIEN: 'Giao dịch viên', KIEM_TOAN_VIEN: 'Kiểm toán viên',
  QUAN_TRI_HE_THONG: 'Quản trị hệ thống', QUAN_TRI_VIEN: 'Quản trị viên',
}
const writeActions: Record<ReadOnlyRole, readonly string[]> = {
  GIAO_DICH_VIEN: ['Tạo hồ sơ khách hàng', 'Mở tài khoản', 'Nộp tiền', 'Rút tiền', 'Chuyển khoản', 'Phong tỏa', 'Mở phong tỏa', 'Tất toán tài khoản', 'Đảo giao dịch'],
  KIEM_TOAN_VIEN: [],
  QUAN_TRI_HE_THONG: ['Quản lý người dùng và vai trò', 'Quản lý phiên đăng nhập', 'Cấu hình hệ thống'],
  QUAN_TRI_VIEN: ['Quản lý người dùng và vai trò', 'Cấu hình hạn mức, phí và lãi suất', 'Chốt ngày', 'Tính lãi cuối ngày'],
}

function ReadOnlyWriteNotice({ roles }: { roles: readonly ReadOnlyRole[] }) {
  const actions = [...new Set(roles.flatMap((role) => writeActions[role]))]
  if (!actions.length) return null
  return <details className="panel">
    <summary>Thao tác cập nhật đang khóa</summary>
    <p>DT08_READ chỉ được đọc. Các thao tác này cần Backend và tài khoản Oracle được cấp quyền ghi phù hợp.</p>
    <div className="title-actions">{actions.map((action) => <button key={action} type="button" disabled>{action}</button>)}</div>
  </details>
}

function downloadReportRows(reportId: ReadOnlyReportId, data: OracleReportPage['rows']) {
  const columns = reportControlsFor(reportId).columns
  const rows = [
    columns.map(([, label]) => label),
    ...data.map((row) => columns.map(([key]) => reportValueLabel(key, String(row[key] ?? '')))),
  ]
  const url = URL.createObjectURL(new Blob(['\uFEFF' + rows.map((row) => row.map(csvCell).join(',')).join('\r\n')], { type: 'text/csv;charset=utf-8' }))
  const link = document.createElement('a')
  link.href = url
  link.download = `bank-core-${reportId}.csv`
  link.click()
  URL.revokeObjectURL(url)
}

export function ReadOnlyReportsPage() {
  const location = useLocation()
  const navigate = useNavigate()
  const [session, setSession] = useState<ReadOnlySession | null>(null)
  const [identity, setIdentity] = useState<ReadOnlyIdentity | null>(null)
  const [accountName, setAccountName] = useState('')
  const [token, setToken] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [accessDenied, setAccessDenied] = useState(false)
  const [scopeCheck, setScopeCheck] = useState(0)
  const [report, setReport] = useState<ReadOnlyReportId>('transactions-by-day')
  const [branch, setBranch] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [type, setType] = useState('')
  const [status, setStatus] = useState('')
  const [query, setQuery] = useState('')
  const [accountId, setAccountId] = useState('')
  const [page, setPage] = useState(1)
  const [result, setResult] = useState<OracleReportPage | null>(null)
  const [searching, setSearching] = useState(false)
  const [exporting, setExporting] = useState(false)
  const pendingReport = useRef<AbortController | null>(null)
  const pendingExport = useRef<AbortController | null>(null)

  useEffect(() => () => { pendingReport.current?.abort(); pendingExport.current?.abort() }, [])

  useEffect(() => {
    let active = true
    if (!readOnlyReportsEnabled) { setLoading(false); return }
    async function restore() {
      let identityVerified = false
      let verifiedSubject: string | undefined
      try {
        const manager = readOnlyOidc()
        if (location.pathname === '/read-only/callback') {
          if (!callback || callback.search !== window.location.search) {
            callback = { search: window.location.search, result: validateOidcMetadata(manager).then(async () => {
              try {
                const user = await manager.signinRedirectCallback()
                await validateIdToken(manager, user)
                return user
              } catch (failure) {
                await manager.removeUser().catch(() => undefined)
                throw failure
              }
            }) }
          }
          await callback.result
          if (active) navigate('/read-only', { replace: true })
          return
        }
        if (location.pathname === '/read-only/logout-callback') {
          if (!providerLogoutEnabled) throw new Error('Đăng xuất nhà cung cấp chưa được cấu hình.')
          if (!new URLSearchParams(window.location.search).get('state')) throw new Error('Thiếu trạng thái đăng xuất.')
          if (!logoutCallback || logoutCallback.search !== window.location.search) {
            logoutCallback = { search: window.location.search, result: manager.signoutRedirectCallback() }
          }
          await logoutCallback.result
          await manager.removeUser()
          if (active) navigate('/read-only', { replace: true })
          return
        }
        const user = await manager.getUser()
        if (!user || user.expired || !user.access_token || !Number.isFinite(user.expires_at)) {
          if (user) await manager.removeUser()
          if (active) {
            setIdentity(null); setAccountName(''); setSession(null); setToken(''); setResult(null); setAccessDenied(false)
          }
          return
        }
        try { await validateIdToken(manager, user) } catch (failure) {
          await manager.removeUser()
          throw failure
        }
        if (readOnlyIdentityEnabled) {
          const verifiedIdentity = validateReadOnlyIdentity(await readOnlyRequest<ReadOnlyIdentity>('/identity', user.access_token))
          if (!active) return
          identityVerified = true
          verifiedSubject = verifiedIdentity.subject
          setIdentity(verifiedIdentity)
          setAccountName(typeof user.profile.preferred_username === 'string' ? user.profile.preferred_username : verifiedIdentity.subject)
          setToken(user.access_token)
        }
        const verified = await readOnlyRequest<ReadOnlySession>('/session', user.access_token)
        if (!active) return
        if (typeof verified.subject !== 'string' || !verified.subject.trim()
          || (identityVerified && verified.subject !== verifiedSubject)
          || verified.role !== 'KIEM_TOAN_VIEN' || !Array.isArray(verified.reports) || !verified.reports.length
          || verified.reports.some((id) => !isReadOnlyReport(id))
          || new Set(verified.reports).size !== verified.reports.length
          || !Array.isArray(verified.branchIds) || !verified.branchIds.length
          || verified.branchIds.some((id) => !Number.isSafeInteger(id) || id <= 0 || id > 9999999999)
          || new Set(verified.branchIds).size !== verified.branchIds.length) {
          throw new ReadOnlyApiError(403, 'Phiên báo cáo chưa được cấp quyền.')
        }
        setSession(verified); setToken(user.access_token); setReport(verified.reports[0])
        setAccessDenied(false)
      } catch (cause) {
        if (!active) return
        if (cause instanceof ReadOnlyApiError && cause.status === 403) {
          setAccessDenied(true); setSession(null); setResult(null); setBranch('')
          if (!identityVerified) { setIdentity(null); setAccountName(''); setToken('') }
        }
        if (cause instanceof ReadOnlyApiError && cause.status === 401) {
          setIdentity(null); setAccountName(''); setToken(''); setSession(null); setResult(null); setAccessDenied(false)
          await readOnlyOidc().removeUser().catch(() => undefined)
        }
        if (location.pathname === '/read-only/callback' || location.pathname === '/read-only/logout-callback') {
          navigate('/read-only', { replace: true, state: { authError: true } })
        } else {
          setError(cause instanceof ReadOnlyApiError ? cause.message : 'Không xác minh được phiên báo cáo hoặc cấu hình đăng nhập.')
        }
      } finally { if (active) setLoading(false) }
    }
    void restore()
    return () => { active = false }
  }, [location.pathname, navigate, scopeCheck])

  useEffect(() => {
    if (!token) return
    let active = true
    let timer: ReturnType<typeof setTimeout> | undefined
    const expire = () => {
      if (!active) return
      pendingReport.current?.abort(); pendingReport.current = null
      pendingExport.current?.abort(); pendingExport.current = null
      setSearching(false); setExporting(false); setIdentity(null); setAccountName(''); setSession(null); setToken(''); setResult(null); setBranch('')
      setAccessDenied(false)
      setError('Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.')
      void readOnlyOidc().removeUser().catch(() => undefined)
    }
    void readOnlyOidc().getUser().then((user) => {
      if (!active) return
      if (!user?.expires_at || user.expired) { expire(); return }
      timer = setTimeout(expire, Math.min(2147483647, Math.max(0, user.expires_at * 1000 - Date.now())))
    }).catch(expire)
    return () => { active = false; if (timer) clearTimeout(timer) }
  }, [token])

  async function signIn() {
    setError('')
    try {
      const manager = readOnlyOidc()
      await validateOidcMetadata(manager)
      // Bind the ID token to this authorization request in addition to state and PKCE.
      await manager.signinRedirect({ nonce: crypto.randomUUID() })
    } catch { setError('Không mở được nhà cung cấp danh tính. Kiểm tra cấu hình đăng nhập.') }
  }

  function recheckScope() {
    setError(''); setLoading(true); setScopeCheck((value) => value + 1)
  }

  async function signOut() {
    pendingReport.current?.abort(); pendingReport.current = null
    pendingExport.current?.abort(); pendingExport.current = null
    setSearching(false); setExporting(false); setBranch(''); setFrom(''); setTo(''); setType(''); setStatus(''); setQuery(''); setAccountId(''); setPage(1)
    setIdentity(null); setAccountName(''); setSession(null); setToken(''); setResult(null); setError(''); setAccessDenied(false)
    try {
      const manager = readOnlyOidc()
      const user = providerLogoutEnabled ? await manager.getUser() : null
      await manager.removeUser()
      if (providerLogoutEnabled) {
        if (!user?.id_token) { setError('Đã xóa phiên cục bộ. Không thể xác nhận đăng xuất tại nhà cung cấp.'); return }
        await validateOidcMetadata(manager)
        await manager.signoutRedirect({ id_token_hint: user.id_token, state: true })
      }
    } catch { setError('Không hoàn tất đăng xuất. Vui lòng đóng thẻ và kiểm tra phiên tại nhà cung cấp.') }
  }

  function reportParams(nextPage: number, pageSize: number) {
    const params = new URLSearchParams({ page: String(nextPage), pageSize: String(pageSize) })
    if (branch) params.set('branchId', branch)
    const controls = reportControlsFor(report)
    if (controls.dates && from && to) { params.set('from', from); params.set('to', to) }
    if (controls.type && type) params.set('type', type)
    if (controls.status && status) params.set('status', status)
    if (controls.account && accountId) params.set('accountId', accountId)
    if (query.trim()) params.set('query', query.trim())
    return params
  }

  async function search(nextPage = 1) {
    if (!token || !session || pendingReport.current || pendingExport.current) return
    if (reportControlsFor(report).account && !/^[1-9]\d{0,9}$/.test(accountId)) {
      setError('Vui lòng nhập mã tài khoản hợp lệ.'); return
    }
    if ((from && !to) || (!from && to) || (from && to && from > to)) { setError('Khoảng ngày không hợp lệ.'); return }
    if (from && to && (Date.parse(to) - Date.parse(from)) / 86_400_000 >= 366) {
      setError('Khoảng báo cáo không được vượt quá 366 ngày.'); return
    }
    const controller = new AbortController()
    pendingReport.current = controller
    setError(''); setSearching(true); setResult(null)
    const params = reportParams(nextPage, 10)
    try {
      const data = await readOnlyRequest<OracleReportPage>(`/reports/${report}?${params}`, token, controller.signal)
      if (controller.signal.aborted) return
      setResult(validateReadOnlyReport(data, report, session.branchIds, branch, { page: nextPage, pageSize: 10 })); setPage(nextPage)
    } catch (cause) {
      if (controller.signal.aborted) return
      if (cause instanceof ReadOnlyApiError && cause.status === 403) {
        setAccessDenied(true); setSession(null); setResult(null); setBranch('')
      }
      if (cause instanceof ReadOnlyApiError && cause.status === 401) {
        setIdentity(null); setAccountName(''); setSession(null); setToken(''); setResult(null); setAccessDenied(false)
        await readOnlyOidc().removeUser().catch(() => undefined)
      }
      setError(cause instanceof Error ? cause.message : 'Không tải được báo cáo.')
    } finally {
      if (pendingReport.current === controller) { pendingReport.current = null; setSearching(false) }
    }
  }

  async function exportReport() {
    if (!token || !session || !result || pendingReport.current || pendingExport.current) return
    const controller = new AbortController()
    pendingExport.current = controller
    setExporting(true); setError('')
    try {
      const rows: OracleReportPage['rows'] = []
      const ids = new Set<string>()
      let total: number | undefined
      for (let index = 1; total === undefined || rows.length < total; index++) {
        const params = reportParams(index, 100)
        const pageData = validateReadOnlyReport(
          await readOnlyRequest<OracleReportPage>(`/reports/${report}?${params}`, token, controller.signal), report, session.branchIds, branch,
          { page: index, pageSize: 100 })
        if (controller.signal.aborted) return
        if (pageData.page !== index || pageData.pageSize !== 100 || index > 100 || pageData.totalCount > 10000
          || pageData.totalCount !== result.totalCount
          || (total !== undefined && total !== pageData.totalCount)) throw new Error('Kết quả đã thay đổi hoặc quá lớn. Vui lòng thu hẹp bộ lọc và thử lại.')
        total = pageData.totalCount
        if (pageData.rows.length !== Math.min(100, total - rows.length)) throw new Error('Không lấy đủ dữ liệu để xuất báo cáo.')
        for (const row of pageData.rows) {
          if (ids.has(row.id)) throw new Error('Kết quả đã thay đổi trong khi xuất. Vui lòng thử lại.')
          ids.add(row.id); rows.push(row)
        }
        if (rows.length > total) throw new Error('Kết quả đã thay đổi trong khi xuất. Vui lòng thử lại.')
      }
      if (rows.length && !controller.signal.aborted) downloadReportRows(report, rows)
    } catch (cause) {
      if (controller.signal.aborted) return
      if (cause instanceof ReadOnlyApiError && cause.status === 403) {
        setAccessDenied(true); setSession(null); setResult(null); setBranch('')
      }
      if (cause instanceof ReadOnlyApiError && cause.status === 401) {
        setIdentity(null); setAccountName(''); setSession(null); setToken(''); setResult(null); setAccessDenied(false)
        await readOnlyOidc().removeUser().catch(() => undefined)
      }
      setError(cause instanceof Error ? cause.message : 'Không xuất được báo cáo.')
    } finally {
      if (pendingExport.current === controller) { pendingExport.current = null; setExporting(false) }
    }
  }

  const controls = reportControlsFor(report)
  const chartReport = report === 'transactions-by-day' || report === 'transactions-by-branch'
  return <main className="page-stack" style={{ maxWidth: 1000, margin: '2rem auto', padding: '1rem' }}>
    {!readOnlyReportsEnabled && <Link to="/login">Quay lại đăng nhập Bank-Core</Link>}
    <header className="page-title"><div><small>API · CHỈ ĐỌC</small><h1>{readOnlyIdentityEnabled ? 'Tổng quan giao dịch ngày' : 'Báo cáo Oracle theo phạm vi'}</h1><p>Dữ liệu tổng hợp qua Backend, giới hạn theo chi nhánh được cấp.</p></div></header>
    {!readOnlyReportsEnabled ? <p role="status">Chế độ báo cáo chỉ đọc chưa được cấu hình.</p>
      : loading ? <p role="status">Đang xác minh phiên báo cáo…</p>
      : accessDenied ? <div className="panel page-stack">
        {identity && <p>Đã đăng nhập {accountName} · {identity.roles.map((role) => roleLabels[role]).join(', ')}</p>}
        <p>Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu.</p>
        <p>Hãy liên hệ người quản lý quyền để kiểm tra phạm vi chi nhánh và quyền báo cáo đã phê duyệt.</p>
        <button type="button" onClick={recheckScope}>Kiểm tra lại quyền</button>
        <button type="button" onClick={() => void signOut()}>Đăng xuất báo cáo</button>
      </div>
      : !session && identity ? <div className="panel page-stack">
        <p>Đã xác minh vai trò {identity.roles.map((role) => roleLabels[role]).join(', ')}.</p>
        <p>Chưa xác minh được phạm vi truy cập báo cáo.</p>
        <button type="button" onClick={recheckScope}>Kiểm tra lại quyền</button>
        <button type="button" onClick={() => void signOut()}>Đăng xuất báo cáo</button>
      </div>
      : !session ? <div className="panel"><p>Đăng nhập qua nhà cung cấp danh tính được phê duyệt.</p><button className="button button-primary" onClick={() => void signIn()}>Đăng nhập báo cáo</button></div>
      : <div className="panel page-stack">
        <p>Phiên báo cáo đã được Backend xác minh{identity && ` · ${accountName} · ${identity.roles.map((role) => roleLabels[role]).join(', ')}`} · <button onClick={() => void signOut()}>Đăng xuất báo cáo</button></p>
        <label>Báo cáo<select value={report} disabled={searching || exporting} onChange={(event) => { if (!isReadOnlyReport(event.target.value)) return; setReport(event.target.value); setResult(null); setPage(1); setFrom(''); setTo(''); setType(''); setStatus(''); setQuery(''); setAccountId(''); setError('') }}>
          {session.reports.map((id) => <option key={id} value={id}>{reportControlsFor(id).label}</option>)}
        </select></label>
        <details><summary>Báo cáo tài khoản chưa khả dụng</summary>
          <p>Chưa có nguồn đọc tài khoản được cấp phạm vi an toàn.</p>
          <ul>{blockedReadOnlyReports.map((name) => <li key={name}>{name}</li>)}</ul>
        </details>
        {(report === 'transactions-by-type' || report === 'transactions-by-status') && <p>Tổng tiền gồm giao dịch đảo và chưa quy đổi tiền tệ.</p>}
        {(report === 'account-statement' || report === 'end-of-day-balances') && <p>Phạm vi theo chi nhánh hiện tại của tài khoản, có thể gồm tài khoản nội bộ.</p>}
        <label>Chi nhánh<select value={branch} disabled={searching || exporting} onChange={(event) => { setBranch(event.target.value); setResult(null); setPage(1); setError('') }}>
          <option value="">Tất cả chi nhánh được cấp</option>{session.branchIds.map((id) => <option key={id} value={id}>Chi nhánh #{id}</option>)}
        </select></label>
        {controls.dates && <><label>Từ ngày<input type="date" disabled={searching || exporting} value={from} onChange={(event) => { setFrom(event.target.value); setResult(null); setPage(1) }} /></label><label>Đến ngày<input type="date" disabled={searching || exporting} value={to} onChange={(event) => { setTo(event.target.value); setResult(null); setPage(1) }} /></label></>}
        {controls.account && <label>Mã tài khoản<input inputMode="numeric" maxLength={10} disabled={searching || exporting} value={accountId} onChange={(event) => { setAccountId(event.target.value); setResult(null); setPage(1) }} /></label>}
        <label>Tìm kiếm<input maxLength={100} disabled={searching || exporting} value={query} onChange={(event) => { setQuery(event.target.value); setResult(null); setPage(1) }} /></label>
        {controls.type && <label>Loại giao dịch<select value={type} disabled={searching || exporting} onChange={(event) => { setType(event.target.value); setResult(null); setPage(1) }}>
          {reportTypeOptions.transaction.map(([value, label]) => <option key={value} value={value === 'ALL' ? '' : value}>{label}</option>)}
        </select></label>}
        {controls.status && <>
          <label>{controls.status === 'transaction' ? 'Trạng thái giao dịch' : 'Trạng thái'}<select value={status} disabled={searching || exporting} onChange={(event) => { setStatus(event.target.value); setResult(null); setPage(1) }}>
            {reportStatusOptions[controls.status].map(([value, label]) => <option key={value} value={value === 'ALL' ? '' : value}>{label}</option>)}
          </select></label>
        </>}
        <button className="button button-primary" disabled={searching || exporting} onClick={() => void search()}>{searching ? 'Đang tải…' : 'Tải báo cáo'}</button>
        {result && <><p className="data-source-notice" role="status">ORACLE REAL · Truy vấn thành công · <time dateTime={result.queriedAt}>{formatDateTime(result.queriedAt)}</time> · {result.durationMs} ms</p>
          <p>Thời điểm cập nhật dữ liệu nguồn: chưa được cung cấp.</p></>}
        {result && (result.rows.length ? <div className="table-scroll"><table className="data-table"><thead><tr>
          {controls.columns.map(([key, name]) => <th key={key}>{name}</th>)}
        </tr></thead><tbody>{result.rows.map((row) => <tr key={row.id}>
          {controls.columns.map(([key]) => <td key={key}>{row[key] == null ? '—'
            : key === 'cnId' ? `#${row[key]}`
            : ['soTien','tongSoTien','soDuSau','soDuCuoi'].includes(key) && typeof row[key] === 'string' ? formatOracleAmount(String(row[key]), typeof row.tienTe === 'string' ? row.tienTe : undefined)
            : reportValueLabel(key, String(row[key]))}</td>)}
        </tr>)}</tbody></table></div> : <p>Không có dữ liệu phù hợp trong phạm vi được cấp.</p>)}
        {result && result.rows.length > 0 && <>
          <div className="panel-heading"><strong>{chartReport ? 'Số giao dịch trên trang' : 'Dữ liệu trên trang'}</strong><button type="button" disabled={exporting || searching} onClick={() => void exportReport()}>{exporting ? 'Đang xuất…' : 'Xuất CSV báo cáo'}</button></div>
          {chartReport && <div className="dashboard-chart" aria-label="Biểu đồ số giao dịch trên trang">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={result.rows.map((row) => ({
                label: report === 'transactions-by-day' ? `${row.ngayHachToan} · ${reportValueLabel('loaiGd', String(row.loaiGd ?? ''))} · #${row.cnId}` : `#${row.cnId}`,
                count: row.soGiaoDich,
              }))}>
                <CartesianGrid stroke="#edf0f5" vertical={false} /><XAxis dataKey="label" hide /><YAxis allowDecimals={false} width={42} /><Tooltip /><Bar dataKey="count" name="Số giao dịch" fill="#6484d1" />
              </BarChart>
            </ResponsiveContainer>
          </div>}
        </>}
        {result && result.totalCount > result.pageSize && <div><button disabled={page <= 1 || searching || exporting} onClick={() => void search(page - 1)}>Trang trước</button> <span>Trang {page}</span> <button disabled={page * result.pageSize >= result.totalCount || searching || exporting} onClick={() => void search(page + 1)}>Trang sau</button></div>}
      </div>}
    {(error || (location.state as { authError?: boolean } | null)?.authError) && <p role="alert">{error || 'Không xác minh được phản hồi đăng nhập. Vui lòng đăng nhập lại.'}</p>}
    {identity && <ReadOnlyWriteNotice roles={identity.roles} />}
  </main>
}
