import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'
import { test } from 'node:test'

const require = createRequire(import.meta.url)
const ts = require('typescript')
const sourceRoot = new URL('../src/services/', import.meta.url)

function transpile(source, moduleKind = ts.ModuleKind.ES2022) {
  return ts.transpileModule(source, {
    compilerOptions: { module: moduleKind, target: ts.ScriptTarget.ES2022 },
  }).outputText
}

function dataUrl(source) {
  return `data:text/javascript;base64,${Buffer.from(source).toString('base64')}`
}

async function loadApi() {
  const errorSource = await readFile(new URL('errorHandling.ts', sourceRoot), 'utf8')
  const reportSource = await readFile(new URL('api/ApiReportService.ts', sourceRoot), 'utf8')
  const systemSource = await readFile(new URL('api/ApiSystemService.ts', sourceRoot), 'utf8')
  const bankSource = await readFile(new URL('api/ApiBankService.ts', sourceRoot), 'utf8')
  const errorUrl = dataUrl(transpile(errorSource))
  const reportUrl = dataUrl(transpile(reportSource))
  const systemUrl = dataUrl(transpile(systemSource))
  const bankJs = transpile(bankSource)
    .replace(/from ["']\.\.\/errorHandling["']/g, `from "${errorUrl}"`)
    .replace(/from ["']\.\/ApiReportService["']/g, `from "${reportUrl}"`)
    .replace(/from ["']\.\/ApiSystemService["']/g, `from "${systemUrl}"`)
  return {
    ...(await import(errorUrl)),
    ...(await import(dataUrl(bankJs))),
  }
}

const { toServiceError, ApiBankService, API_SESSION_EXPIRED_EVENT } = await loadApi()

test('Oracle health works without newer AbortSignal methods and respects cancellation', async () => {
  const source = await readFile(new URL('api/ApiSystemService.ts', sourceRoot), 'utf8')
  const { readOracleHealth } = await import(dataUrl(transpile(source)))
  const previousWindow = globalThis.window
  const previousFetch = globalThis.fetch
  const any = Object.getOwnPropertyDescriptor(AbortSignal, 'any')
  const timeout = Object.getOwnPropertyDescriptor(AbortSignal, 'timeout')
  try {
    globalThis.window = { location: { origin: 'https://bankcore-nhom5.pages.dev' } }
    Object.defineProperty(AbortSignal, 'any', { configurable: true, value: undefined })
    Object.defineProperty(AbortSignal, 'timeout', { configurable: true, value: undefined })
    globalThis.fetch = async (url, init) => {
      assert.equal(String(url), 'https://bank-core-api.onrender.com/actuator/health')
      if (init.signal.aborted) throw new DOMException('Aborted', 'AbortError')
      return new Response(JSON.stringify({ components: { oracle: { status: 'UP' } } }))
    }
    const url = 'https://bank-core-api.onrender.com/api/v1'
    assert.equal(await readOracleHealth(url, new AbortController().signal), 'UP')
    const cancelled = new AbortController()
    cancelled.abort()
    await assert.rejects(readOracleHealth(url, cancelled.signal), { name: 'AbortError' })
  } finally {
    if (previousWindow === undefined) delete globalThis.window
    else globalThis.window = previousWindow
    globalThis.fetch = previousFetch
    if (any) Object.defineProperty(AbortSignal, 'any', any)
    else delete AbortSignal.any
    if (timeout) Object.defineProperty(AbortSignal, 'timeout', timeout)
    else delete AbortSignal.timeout
  }
})

test('admin workspaces separate mock roles and preserve legacy API compatibility', async () => {
  const source = await readFile(new URL('../src/constants/adminWorkspaces.ts', import.meta.url), 'utf8')
  const { canAccessAdminWorkspace, roleWorkspaceRoutes } = await import(dataUrl(transpile(source)))
  for (const workspace of ['QUAN_TRI_HE_THONG', 'QUAN_TRI_VIEN']) {
    assert.equal(canAccessAdminWorkspace('QUAN_TRI', workspace, true), true)
    assert.equal(canAccessAdminWorkspace('QUAN_TRI_HE_THONG', workspace), workspace === 'QUAN_TRI_HE_THONG')
    assert.equal(canAccessAdminWorkspace('QUAN_TRI_VIEN', workspace), workspace === 'QUAN_TRI_VIEN')
    assert.equal(canAccessAdminWorkspace('GIAO_DICH_VIEN', workspace), false)
    assert.equal(canAccessAdminWorkspace('KIEM_TOAN_VIEN', workspace), false)
  }
  assert.ok(roleWorkspaceRoutes.QUAN_TRI.includes('/system'))
  assert.ok(roleWorkspaceRoutes.QUAN_TRI.includes('/eod'))
})

test('read-only OIDC mode requires API mode and never silently selects Mock', async () => {
  const source = await readFile(new URL('readOnly/config.ts', sourceRoot), 'utf8')
  const loadConfig = (env) => import(dataUrl(transpile(source.replaceAll('import.meta.env', JSON.stringify(env)))))
  assert.equal((await loadConfig({})).readOnlyReportsEnabled, false)
  assert.equal((await loadConfig({ VITE_DATA_SOURCE: 'api', VITE_READ_ONLY_OIDC: 'true' })).readOnlyReportsEnabled, true)
  await assert.rejects(loadConfig({ VITE_DATA_SOURCE: 'mock', VITE_READ_ONLY_OIDC: 'true' }), /VITE_DATA_SOURCE=api/)
})

test('request timeout covers the response body and never retries', async () => {
  const previousFetch = globalThis.fetch
  const previousSetTimeout = globalThis.setTimeout
  let calls = 0
  let watchdog
  globalThis.setTimeout = (callback, _delay, ...args) => previousSetTimeout(callback, 0, ...args)
  globalThis.fetch = async (_url, init) => {
    calls += 1
    return {
      ok: true, status: 200,
      json: () => new Promise((_resolve, reject) => {
        init.signal.addEventListener('abort', () => reject(new DOMException('Aborted', 'AbortError')), { once: true })
      }),
    }
  }
  try {
    const service = new ApiBankService('http://backend/api/v1')
    const deadline = new Promise((_resolve, reject) => {
      watchdog = previousSetTimeout(() => reject(new Error('Test watchdog expired')), 500)
    })
    await assert.rejects(Promise.race([service.accounts.getById({}, '7'), deadline]), /Backend không phản hồi trong thời gian chờ/)
    assert.equal(calls, 1)
  } finally {
    clearTimeout(watchdog)
    globalThis.fetch = previousFetch
    globalThis.setTimeout = previousSetTimeout
  }
})

test('network and invalid JSON errors do not expose browser or server details', async () => {
  const previousFetch = globalThis.fetch
  try {
    const service = new ApiBankService('http://backend/api/v1')
    globalThis.fetch = async () => { throw new TypeError('private network details') }
    await assert.rejects(service.accounts.getById({}, '7'), /Không kết nối được Backend/)
    globalThis.fetch = async () => new Response('invalid response', { status: 200 })
    await assert.rejects(service.accounts.getById({}, '7'), /Backend trả dữ liệu không đúng định dạng/)
  } finally {
    globalThis.fetch = previousFetch
  }
})

test('maps contract business errors and hides 5xx/503 internals', () => {
  assert.equal(toServiceError(422, 'INSUFFICIENT_FUNDS', 'SQL detail').message,
    'Số dư không đủ để thực hiện giao dịch')
  assert.equal(toServiceError(409, 'REFERENCE_CONFLICT', 'trigger detail').message,
    'Yêu cầu trùng mã với một yêu cầu khác')
  assert.equal(toServiceError(500, 'INTEGRITY_VIOLATION', 'private SQL').message,
    'Lỗi hệ thống, vui lòng báo quản trị viên')
  assert.equal(toServiceError(503, 'SERVICE_UNAVAILABLE', 'host/password').message,
    'Dịch vụ hiện chưa sẵn sàng. Vui lòng thử lại sau.')
  assert.equal(toServiceError(501, 'NOT_IMPLEMENTED', 'Stub PKG_BAO_CAO').message,
    'Stub PKG_BAO_CAO')
  assert.equal(toServiceError(400, 'INVALID_REQUEST', 'Vai trò không phù hợp với loại người dùng.', 'EMPLOYEE_ROLE_MISMATCH').message,
    'Vai trò không phù hợp với loại người dùng')
})

test('account and transaction detail adapters use their contracted GET endpoints', async () => {
  const previousFetch = globalThis.fetch
  const paths = []
  globalThis.fetch = async (url) => {
    paths.push(String(url))
    if (String(url).endsWith('/accounts/7')) {
      return new Response(JSON.stringify({
        id: '7', number: '00000000000007', customerId: '3', customerName: 'Demo', type: 'THANH_TOAN',
        balance: '120000', currency: 'VND', status: 'HOAT_DONG', openedAt: '2026-01-01T00:00:00+07:00', branchId: '2',
      }), { status: 200 })
    }
    return new Response(JSON.stringify({
      id: '9', code: 'GD-9', type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: '7', amount: 120000,
      fee: 0, description: 'test', status: 'THANH_CONG', createdAt: '2026-01-01T00:00:00+07:00', postings: [],
    }), { status: 200 })
  }
  try {
    const service = new ApiBankService('http://backend/api/v1')
    const account = await service.accounts.getById({ accessToken: 'opaque-test-token' }, '7')
    const transaction = await service.transactions.getById({ accessToken: 'opaque-test-token' }, '9')
    assert.equal(account.balance, 120000)
    assert.equal(transaction.id, '9')
    assert.deepEqual(paths, ['http://backend/api/v1/accounts/7', 'http://backend/api/v1/transactions/9'])
  } finally {
    globalThis.fetch = previousFetch
  }
})

test('read-only API mode blocks all writes before sending a request', async () => {
  const previousFetch = globalThis.fetch
  let calls = 0
  globalThis.fetch = async () => { calls += 1; throw new Error('Unexpected request') }
  try {
    const service = new ApiBankService('http://backend/api/v1')
    const actor = { accessToken: 'opaque-test-token' }
    await assert.rejects(service.transactions.create(actor, {
      type: 'NAP_TIEN', sourceAccountId: null, targetAccountId: '7', amount: 1000,
      description: 'Test', referenceCode: '11111111-1111-4111-8111-111111111111',
    }), /chưa được cấp phép/)
    await assert.rejects(service.admin.updateAccountType(actor, {
      id: '1', code: 'THANH_TOAN', name: 'Thanh toán', minimumBalance: 500000,
      transactionLimit: 10000000, dailyLimit: 50000000, transferFee: 2000,
    }), /chưa được cấp phép/)
    await assert.rejects(service.auth.changePassword(actor, 'old', 'new-password-1'), /chưa được cấp phép/)
    assert.equal(calls, 0)
  } finally {
    globalThis.fetch = previousFetch
  }
})

test('Oracle operations require a verified backend capability before writes', async () => {
  const previousFetch = globalThis.fetch
  const paths = []
  const session = { userId: '1', username: 'test', displayName: 'Test', role: 'GIAO_DICH_VIEN',
    branchId: '1', branchName: 'Branch', sessionVersion: 1, accessToken: 'token', tokenType: 'Bearer', expiresIn: 900 }
  let allowed = false
  globalThis.fetch = async (url, init) => {
    paths.push([url, init.method ?? 'GET'])
    const body = url.endsWith('/auth/login') ? session
      : url.endsWith('/auth/capabilities') ? { oracleWrites: allowed }
      : url.endsWith('/transfer-fee') ? { fee: 2000 } : null
    return new Response(JSON.stringify(body), { status: 200, headers: { 'Content-Type': 'application/json' } })
  }
  try {
    const service = new ApiBankService('http://backend/api/v1', true)
    await assert.rejects(service.auth.signIn('test', 'password'), /chưa bật quyền nghiệp vụ/)
    await assert.rejects(service.auth.changePassword(session, 'old', 'new'), /chưa được cấp phép/)
    allowed = true
    const actor = await service.auth.signIn('test', 'password')
    assert.equal(await service.transactions.quoteTransfer(actor, '7'), 2000)
    assert.deepEqual(paths.map(([url]) => url.replace('http://backend/api/v1', '')),
      ['/auth/login', '/auth/capabilities', '/auth/login', '/auth/capabilities', '/accounts/7/transfer-fee'])
  } finally { globalThis.fetch = previousFetch }
})

test('active API token 401 expires session and sends exactly one request', async () => {
  const previousFetch = globalThis.fetch
  const previousWindow = globalThis.window
  let calls = 0
  const events = []
  globalThis.window = { dispatchEvent: (event) => events.push(event.type) }
  globalThis.fetch = async () => {
    calls += 1
    return new Response(JSON.stringify({ code: 'AUTH_FAILED', message: 'credentials' }), { status: 401 })
  }
  try {
    const service = new ApiBankService('http://backend/api/v1')
    await assert.rejects(service.customers.search({ accessToken: 'opaque-test-token' }), /đăng nhập lại/)
    assert.equal(calls, 1)
    assert.deepEqual(events, [API_SESSION_EXPIRED_EVENT])
  } finally {
    globalThis.fetch = previousFetch
    globalThis.window = previousWindow
  }
})

test('request timeout aborts without retry', async () => {
  const previousFetch = globalThis.fetch
  const previousSetTimeout = globalThis.setTimeout
  const previousClearTimeout = globalThis.clearTimeout
  let calls = 0
  globalThis.setTimeout = (callback, ms, ...args) => {
    assert.equal(ms, 15_000)
    queueMicrotask(callback)
    return 1
  }
  globalThis.clearTimeout = () => {}
  globalThis.fetch = async (_url, init) => {
    calls += 1
    return await new Promise((_resolve, reject) => {
      init.signal.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')), { once: true })
    })
  }
  try {
    const service = new ApiBankService('http://backend/api/v1')
    await assert.rejects(service.customers.search({ accessToken: 'opaque-test-token' }), /Không tự động gửi lại/)
    assert.equal(calls, 1)
  } finally {
    globalThis.fetch = previousFetch
    globalThis.setTimeout = previousSetTimeout
    globalThis.clearTimeout = previousClearTimeout
  }
})
