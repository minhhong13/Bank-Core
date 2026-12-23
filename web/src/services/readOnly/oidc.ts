import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts'
import type { ReportPage } from '../../types/bank'
import { isReadOnlyReport, reportControlsFor, type ReadOnlyReportId } from './reportCatalog'
export type { ReadOnlyReportId } from './reportCatalog'

export type ReadOnlyRole = 'GIAO_DICH_VIEN' | 'KIEM_TOAN_VIEN' | 'QUAN_TRI_HE_THONG' | 'QUAN_TRI_VIEN'
export interface ReadOnlyIdentity { subject: string; roles: ReadOnlyRole[] }
const knownRoles: readonly ReadOnlyRole[] = ['GIAO_DICH_VIEN', 'KIEM_TOAN_VIEN', 'QUAN_TRI_HE_THONG', 'QUAN_TRI_VIEN']

export function validateReadOnlyIdentity(value: ReadOnlyIdentity): ReadOnlyIdentity {
  if (!value || typeof value.subject !== 'string' || !value.subject.trim() || value.subject.length > 256
    || !Array.isArray(value.roles) || !value.roles.length || value.roles.some((role) => !knownRoles.includes(role))) {
    throw new ReadOnlyApiError(502, 'Danh tính trả về không hợp lệ.')
  }
  return value
}

export interface ReadOnlySession {
  subject: string
  role: 'KIEM_TOAN_VIEN'
  branchIds: number[]
  reports: ReadOnlyReportId[]
}

export interface OracleReportPage extends Omit<ReportPage, 'rows'> {
  rows: ReportPage['rows']
  source: 'ORACLE_REAL'
  status: 'QUERY_SUCCEEDED'
  queriedAt: string
  durationMs: number
}

export class ReadOnlyApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
    this.name = 'ReadOnlyApiError'
  }
}

/** Reject malformed or imprecise responses before displaying financial data. */
export function validateReadOnlyReport(data: OracleReportPage, report: ReadOnlyReportId, branches: number[], requestedBranch = '',
  expected?: { page: number; pageSize: number }): OracleReportPage {
  const invalid = () => new ReadOnlyApiError(502, 'Dữ liệu báo cáo không hợp lệ hoặc vượt giới hạn hiển thị chính xác.')
  if (!data || data.source !== 'ORACLE_REAL' || data.status !== 'QUERY_SUCCEEDED'
    || typeof data.queriedAt !== 'string' || !Number.isFinite(Date.parse(data.queriedAt))
    || !Number.isSafeInteger(data.durationMs) || data.durationMs < 0
    || data.reportId !== report || !Number.isSafeInteger(data.page) || data.page < 1 || data.page > 100000
    || !Number.isSafeInteger(data.pageSize) || data.pageSize < 1 || data.pageSize > 100
    || !Number.isSafeInteger(data.totalCount) || data.totalCount < 0
    || !Array.isArray(data.rows) || data.rows.length > data.pageSize
    || (expected && (data.page !== expected.page || data.pageSize !== expected.pageSize))) throw invalid()
  // Counts and rows must describe the same page. Concurrent source changes can
  // invalidate a page; surface that to the user instead of displaying partial data.
  const remaining = Math.max(0, data.totalCount - (data.page - 1) * data.pageSize)
  if (data.rows.length !== Math.min(data.pageSize, remaining)) throw invalid()
  const allowed = new Set(branches)
  if (!isReadOnlyReport(report)) throw invalid()
  const columns = reportControlsFor(report).columns
  const grouped = report === 'transactions-by-type' || report === 'transactions-by-status'
  const ids = new Set<string>()
  for (const row of data.rows) {
    if (!row || typeof row.id !== 'string' || !row.id || ids.has(row.id)) throw invalid()
    ids.add(row.id)
    if (!grouped) {
      const branch = typeof row.cnId === 'string' && /^[1-9]\d*$/.test(row.cnId) ? Number(row.cnId) : NaN
      if (!Number.isSafeInteger(branch) || !allowed.has(branch) || (requestedBranch !== '' && String(branch) !== requestedBranch)) throw invalid()
    }
    for (const [key] of columns) {
      const value = row[key]
      if (value === undefined) throw invalid()
      if (['soGiaoDich','soKhachHang','dong'].includes(key)) {
        if (typeof value !== 'number' || !Number.isSafeInteger(value) || value < 0) throw invalid()
      } else if (['tongSoTien','soTien','soDuSau','soDuCuoi'].includes(key)) {
        if (value !== null && (typeof value !== 'string' || !/^-?\d{1,40}(?:\.\d{1,40})?$/.test(value))) throw invalid()
      } else if (value !== null && typeof value !== 'string') throw invalid()
    }
  }
  return data
}

/** Format the decimal string without converting Oracle NUMBER to a JS number. */
export function formatOracleAmount(value: string, currency?: string): string {
  const [whole, fraction] = value.split('.')
  const amount = `${whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.')}${fraction ? `,${fraction}` : ''}`
  return currency ? `${amount}\u00a0${currency === 'VND' ? '₫' : currency}` : amount
}

let manager: UserManager | undefined

export const providerLogoutEnabled = import.meta.env.VITE_READ_ONLY_OIDC_END_SESSION === 'true'

function safeUrl(value: string, allowRelative = false): URL {
  let url: URL
  try {
    const relative = allowRelative && value.startsWith('/') && !value.startsWith('//')
    url = relative ? new URL(value, window.location.origin) : new URL(value)
  } catch {
    throw new Error('Cấu hình đăng nhập báo cáo không hợp lệ.')
  }
  const loopback = ['localhost', '127.0.0.1', '[::1]']
  const local = loopback.includes(url.hostname) && loopback.includes(window.location.hostname)
  if ((url.protocol !== 'https:' && !(local && url.protocol === 'http:')) || url.username || url.password || url.search || url.hash) {
    throw new Error('Cấu hình đăng nhập báo cáo không hợp lệ.')
  }
  return url
}

export function readOnlyOidc(): UserManager {
  if (manager) return manager
  const authority = import.meta.env.VITE_READ_ONLY_OIDC_AUTHORITY
  const clientId = import.meta.env.VITE_READ_ONLY_OIDC_CLIENT_ID
  const scope = import.meta.env.VITE_READ_ONLY_OIDC_SCOPE
  const resource = import.meta.env.VITE_READ_ONLY_OIDC_RESOURCE
  if (!authority || !clientId?.trim() || !scope?.split(/\s+/).includes('openid')) {
    throw new Error('Chưa cấu hình nhà cung cấp danh tính cho báo cáo.')
  }
  safeUrl(authority)
  if (resource) safeUrl(resource)
  const store = new WebStorageStateStore({ store: window.sessionStorage })
  manager = new UserManager({
    authority, client_id: clientId, scope, response_type: 'code', requestTimeoutInSeconds: 10,
    ...(resource ? { resource } : {}),
    redirect_uri: `${window.location.origin}/read-only/callback`,
    ...(providerLogoutEnabled ? { post_logout_redirect_uri: `${window.location.origin}/read-only/logout-callback` } : {}),
    disablePKCE: false,
    automaticSilentRenew: false, monitorSession: false, loadUserInfo: false,
    userStore: store, stateStore: store,
  })
  return manager
}

/** Check discovery before sending a browser or authorization code to an endpoint. */
export async function validateOidcMetadata(manager: UserManager): Promise<void> {
  const metadata = await manager.metadataService.getMetadata()
  const authority = import.meta.env.VITE_READ_ONLY_OIDC_AUTHORITY
  if (metadata.issuer !== authority || !metadata.authorization_endpoint || !metadata.token_endpoint || !metadata.jwks_uri
    || (providerLogoutEnabled && !metadata.end_session_endpoint)) {
    throw new Error('Cấu hình nhà cung cấp danh tính không hợp lệ.')
  }
  for (const endpoint of [metadata.authorization_endpoint, metadata.token_endpoint, metadata.jwks_uri,
    ...(providerLogoutEnabled ? [metadata.end_session_endpoint!] : [])]) safeUrl(endpoint)
}

/** Verify the ID token after the code exchange; API access tokens are verified separately by Backend. */
export async function validateIdToken(manager: UserManager, user: User): Promise<void> {
  const invalid = () => new Error('Không xác minh được danh tính nhà cung cấp.')
  const decode = (part: string): Uint8Array<ArrayBuffer> => {
    if (!/^[A-Za-z0-9_-]+$/.test(part)) throw invalid()
    const binary = atob(part.replace(/-/g, '+').replace(/_/g, '/'))
    return Uint8Array.from(binary, (char) => char.charCodeAt(0))
  }
  try {
    await validateOidcMetadata(manager)
    const metadata = await manager.metadataService.getMetadata()
    const parts = user.id_token?.split('.')
    if (!parts || parts.length !== 3 || !metadata.jwks_uri) throw invalid()
    const decoder = new TextDecoder('utf-8', { fatal: true })
    const header = JSON.parse(decoder.decode(decode(parts[0]))) as { alg?: string; kid?: string; crit?: unknown; b64?: boolean }
    const claims = JSON.parse(decoder.decode(decode(parts[1]))) as {
      iss?: unknown; aud?: unknown; sub?: unknown; exp?: unknown; iat?: unknown; nbf?: unknown; azp?: unknown
    }
    const issuer = import.meta.env.VITE_READ_ONLY_OIDC_AUTHORITY
    const client = import.meta.env.VITE_READ_ONLY_OIDC_CLIENT_ID
    const audiences = Array.isArray(claims.aud) ? claims.aud : [claims.aud]
    const now = Math.floor(Date.now() / 1000)
    if (header.alg !== 'RS256' || !header.kid || header.crit !== undefined || header.b64 === false
      || claims.iss !== issuer || !audiences.every((aud) => typeof aud === 'string' && aud.length > 0)
      || !audiences.includes(client) || (audiences.length > 1 && claims.azp !== client)
      || (claims.azp !== undefined && claims.azp !== client) || typeof claims.sub !== 'string' || !claims.sub.trim()
      || claims.sub.length > 256 || claims.sub !== user.profile.sub || typeof claims.exp !== 'number'
      || !Number.isFinite(claims.exp) || claims.exp <= now || typeof claims.iat !== 'number'
      || !Number.isFinite(claims.iat) || claims.iat > now + 60 || claims.exp <= claims.iat
      || (claims.nbf !== undefined && (typeof claims.nbf !== 'number' || !Number.isFinite(claims.nbf) || claims.nbf > now + 60))) throw invalid()
    const response = await fetch(safeUrl(metadata.jwks_uri).toString(), {
      credentials: 'omit', redirect: 'error', cache: 'no-store', signal: AbortSignal.timeout(10000),
    })
    if (!response.ok) throw invalid()
    const jwks = await response.json() as { keys?: Array<JsonWebKey & { kid?: string }> }
    if (!Array.isArray(jwks.keys)) throw invalid()
    const keys = jwks.keys.filter((key) => {
      if (!key || key.kid !== header.kid || key.kty !== 'RSA' || (key.use && key.use !== 'sig')
        || (key.alg && key.alg !== 'RS256') || (key.key_ops && !key.key_ops.includes('verify')) || typeof key.n !== 'string') return false
      const modulus = decode(key.n)
      return modulus[0] !== 0 && (modulus.length > 256 || (modulus.length === 256 && modulus[0] >= 128))
    })
    if (keys.length !== 1) throw invalid()
    const key = await crypto.subtle.importKey('jwk', keys[0], { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify'])
    const verified = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, decode(parts[2]), new TextEncoder().encode(`${parts[0]}.${parts[1]}`))
    if (!verified) throw invalid()
  } catch {
    throw invalid()
  }
}

export async function readOnlyRequest<T>(path: string, token: string, signal?: AbortSignal): Promise<T> {
  const configured = import.meta.env.VITE_API_BASE_URL?.trim()
  if (!configured) throw new Error('Chưa cấu hình địa chỉ Backend cho báo cáo.')
  const api = safeUrl(configured, true)
  if (!/\/api\/v1\/?$/.test(api.pathname)) throw new Error('Cấu hình địa chỉ Backend cho báo cáo không hợp lệ.')
  const base = api.toString().replace(/\/$/, '')
  const timeout = AbortSignal.timeout(15000)
  let response: Response
  try {
    response = await fetch(`${base}/read-only${path}`, {
      headers: { Authorization: `Bearer ${token}` }, credentials: 'omit', redirect: 'error',
      cache: 'no-store', signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    })
  } catch {
    throw new ReadOnlyApiError(0, 'Không kết nối được dịch vụ báo cáo trong thời gian chờ.')
  }
  if (!response.ok) {
    if (response.status === 401) throw new ReadOnlyApiError(401, 'Phiên đăng nhập đã hết hạn hoặc không hợp lệ.')
    if (response.status === 403) throw new ReadOnlyApiError(403, 'Bạn không có quyền xem báo cáo trong phạm vi này. Quyền có thể chưa được cấp hoặc đã hết hiệu lực. Vui lòng liên hệ quản trị viên.')
    if (response.status === 404) throw new ReadOnlyApiError(404, 'Không tìm thấy báo cáo.')
    throw new ReadOnlyApiError(response.status, 'Dịch vụ báo cáo chưa sẵn sàng. Vui lòng thử lại sau.')
  }
  try {
    return await response.json() as T
  } catch {
    throw new ReadOnlyApiError(502, 'Dịch vụ báo cáo trả dữ liệu không hợp lệ.')
  }
}
