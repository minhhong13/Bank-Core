import type { UserSession } from '../../types/bank'
import type { SystemConfig, SystemHealth, SystemService } from '../interfaces/SystemService'

const unavailable = () => new Error('Chức năng quản trị này chưa có API được phê duyệt.')
const healthState = (value: unknown): SystemHealth['oracle'] =>
  value === 'UP' ? 'UP' : value === 'DOWN' || value === 'OUT_OF_SERVICE' ? 'DOWN' : 'UNKNOWN'

/** Read the public, credential-free Oracle readiness indicator. */
export async function readOracleHealth(baseUrl: string, signal?: AbortSignal): Promise<SystemHealth['oracle']> {
  const url = new URL(baseUrl, window.location.origin)
  if (url.username || url.password || url.search || url.hash || !/\/api\/v1\/?$/.test(url.pathname)
    || !['http:', 'https:'].includes(url.protocol)) throw new Error('Cấu hình địa chỉ Backend không hợp lệ.')
  url.pathname = url.pathname.replace(/\/api\/v1\/?$/, '/actuator/health')
  // AbortController also works in browsers without AbortSignal.any/timeout.
  const controller = new AbortController()
  const cancel = () => controller.abort()
  if (signal?.aborted) cancel()
  else signal?.addEventListener('abort', cancel, { once: true })
  const timeout = setTimeout(cancel, 60_000)
  try {
    const response = await fetch(url, {
      credentials: 'omit', redirect: 'error', cache: 'no-store', signal: controller.signal,
    })
    if (!response.ok && response.status !== 503) throw new Error('Không đọc được trạng thái Backend.')
    const body = await response.json().catch(() => null) as { components?: { oracle?: { status?: unknown } } } | null
    if (!body) throw new Error('Backend trả trạng thái không đúng định dạng.')
    return healthState(body.components?.oracle?.status)
  } finally {
    clearTimeout(timeout)
    signal?.removeEventListener('abort', cancel)
  }
}

/** Only the existing health endpoint is used. No local data is substituted for API responses. */
export class ApiSystemService implements SystemService {
  constructor(private readonly baseUrl: () => string) {}

  async listSessions(_actor: UserSession): Promise<never> { throw unavailable() }
  async revokeSession(_actor: UserSession, _id: string): Promise<never> { throw unavailable() }
  async listEvents(_actor: UserSession): Promise<never> { throw unavailable() }
  async getConfig(_actor: UserSession): Promise<never> { throw unavailable() }
  async updateConfig(_actor: UserSession, _config: SystemConfig): Promise<never> { throw unavailable() }
  recordAccess(_actor: UserSession, _path: string, _denied?: boolean) {}
  recordUiError(_actor: UserSession) {}

  async health(actor: UserSession): Promise<SystemHealth> {
    if (actor.role !== 'QUAN_TRI') throw new Error('Bạn không có quyền truy cập.')
    let oracle: SystemHealth['oracle']
    try {
      oracle = await readOracleHealth(this.baseUrl())
    } catch {
      throw new Error('Không kết nối được trang trạng thái Backend trong thời gian chờ.')
    }
    return { source: 'api', backend: 'UP', oracle, checkedAt: new Date().toISOString() }
  }
}
