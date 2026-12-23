import { expect, test, type Page } from '@playwright/test'
import { createHash, generateKeyPairSync, sign } from 'node:crypto'
import { readFile } from 'node:fs/promises'

const oracleMetadata = { source: 'ORACLE_REAL', status: 'QUERY_SUCCEEDED', queriedAt: '2026-12-17T08:00:00Z', durationMs: 23 }

test('OIDC login rejects insecure discovery endpoints before redirecting', async ({ page }) => {
  await page.route('https://identity.example.invalid/**', (route) => route.fulfill({
    headers: { 'access-control-allow-origin': '*' }, json: {
      issuer: 'https://identity.example.invalid', authorization_endpoint: 'http://untrusted.example.invalid/authorize',
      token_endpoint: 'https://identity.example.invalid/token', jwks_uri: 'https://identity.example.invalid/keys',
    },
  }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('Không mở được nhà cung cấp danh tính')
  await expect(page).toHaveURL(/\/read-only$/)
})

test('OIDC login requests authorization code with PKCE and the registered callback', async ({ page }) => {
  await page.route('https://identity.example.invalid/**', async (route) => {
    const url = new URL(route.request().url())
    if (url.pathname === '/authorize') {
      expect(url.searchParams.get('response_type')).toBe('code')
      expect(url.searchParams.get('code_challenge_method')).toBe('S256')
      expect(url.searchParams.get('code_challenge')).toBeTruthy()
      expect(url.searchParams.get('nonce')).toBeTruthy()
      expect(url.searchParams.get('redirect_uri')).toMatch(/\/read-only\/callback$/)
      await route.fulfill({ contentType: 'text/html', body: '<p>Test authorization endpoint</p>' })
    } else {
      await route.fulfill({ headers: { 'access-control-allow-origin': '*' }, json: {
        issuer: 'https://identity.example.invalid', authorization_endpoint: 'https://identity.example.invalid/authorize',
        token_endpoint: 'https://identity.example.invalid/token', jwks_uri: 'https://identity.example.invalid/keys',
      } })
    }
  })
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).click()
  await expect(page.getByText('Test authorization endpoint')).toBeVisible()
})

for (const scenario of ['valid', 'signature', 'issuer', 'audience', 'expiry', 'nonce'] as const) test(`local OIDC code exchange validates ID token ${scenario}`, async ({ page }) => {
  // Browser-only test IdP. No real identity, credentials or Oracle are used.
  const issuer = 'https://identity.example.invalid'
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
  const jwksKey = scenario !== 'signature' ? publicKey : generateKeyPairSync('rsa', { modulusLength: 2048 }).publicKey
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const jwt = (claims: object, type: string) => {
    const payload = `${encode({ alg: 'RS256', typ: type, kid: 'fixture-key' })}.${encode(claims)}`
    return `${payload}.${sign('RSA-SHA256', Buffer.from(payload), privateKey).toString('base64url')}`
  }
  let challenge = ''
  let nonce = ''
  let accessToken = ''
  let exchanges = 0
  const cors = { 'access-control-allow-origin': '*', 'access-control-allow-headers': 'content-type', 'access-control-allow-methods': 'GET, POST, OPTIONS' }
  await page.route(`${issuer}/**`, async (route) => {
    const url = new URL(route.request().url())
    if (route.request().method() === 'OPTIONS') { await route.fulfill({ status: 204, headers: cors }); return }
    if (url.pathname === '/authorize') {
      challenge = url.searchParams.get('code_challenge') ?? ''
      nonce = url.searchParams.get('nonce') ?? ''
      expect(url.searchParams.get('code_challenge_method')).toBe('S256')
      expect(nonce).toBeTruthy()
      const callback = new URL(url.searchParams.get('redirect_uri')!)
      callback.searchParams.set('code', 'fixture-code')
      callback.searchParams.set('state', url.searchParams.get('state')!)
      await route.fulfill({ status: 302, headers: { location: callback.toString() } })
    } else if (url.pathname === '/keys') {
      await route.fulfill({ headers: cors, json: { keys: [{ ...jwksKey.export({ format: 'jwk' }), kid: 'fixture-key', alg: 'RS256', use: 'sig' }] } })
    } else if (url.pathname === '/token') {
      const body = new URLSearchParams(route.request().postData() ?? '')
      expect(body.get('code')).toBe('fixture-code')
      expect(createHash('sha256').update(body.get('code_verifier') ?? '').digest('base64url')).toBe(challenge)
      exchanges++
      const now = Math.floor(Date.now() / 1000)
      const claims = { iss: issuer, sub: 'fixture-auditor', iat: now, exp: now + 300 }
      accessToken = jwt({ ...claims, aud: 'fixture-api' }, 'at+jwt')
      const idClaims = { ...claims, aud: 'fixture-client', nonce,
        ...(scenario === 'issuer' ? { iss: 'https://other.example.invalid' } : {}),
        ...(scenario === 'audience' ? { aud: 'other-client' } : {}),
        ...(scenario === 'expiry' ? { exp: now - 10 } : {}),
        ...(scenario === 'nonce' ? { nonce: 'other-nonce' } : {}) }
      await route.fulfill({ headers: cors, json: { access_token: accessToken, token_type: 'Bearer', expires_in: 300,
        scope: 'openid fixture.read', id_token: jwt(idClaims, 'JWT') } })
    } else {
      await route.fulfill({ headers: cors, json: { issuer, authorization_endpoint: `${issuer}/authorize`,
        token_endpoint: `${issuer}/token`, jwks_uri: `${issuer}/keys` } })
    }
  })
  await page.route('**/api/v1/read-only/session', (route) => {
    expect(route.request().headers().authorization).toBe(`Bearer ${accessToken}`)
    return route.fulfill({ json: { subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [7], reports: ['transactions-by-day'] } })
  })
  await page.route('**/api/v1/read-only/identity', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', roles: ['KIEM_TOAN_VIEN'],
  } }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).click()
  if (scenario !== 'valid') {
    await expect(page.getByRole('alert')).toBeVisible()
    await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
    expect(await page.evaluate(() => sessionStorage.getItem('oidc.user:https://identity.example.invalid:fixture-client'))).toBeNull()
    expect(exchanges).toBe(1)
    return
  }
  await expect(page.getByText('Phiên báo cáo đã được Backend xác minh')).toBeVisible()
  expect(exchanges).toBe(1)
  await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  expect(await page.evaluate(() => sessionStorage.getItem('oidc.user:https://identity.example.invalid:fixture-client'))).toBeNull()
})

test('provider logout validates the returned state', async ({ page }) => {
  test.skip(process.env.VITE_READ_ONLY_OIDC_END_SESSION !== 'true', 'Requires the provider-logout build flag')
  const idToken = await fixtureIdentity(page)
  await page.addInitScript((idToken) => {
    if (sessionStorage.getItem('fixture-initialized')) return
    sessionStorage.setItem('fixture-initialized', '1')
    sessionStorage.setItem('oidc.user:https://identity.example.invalid:fixture-client', JSON.stringify({
      access_token: 'fixture-access', id_token: idToken, token_type: 'Bearer', scope: 'openid fixture.read',
      profile: { sub: 'fixture-auditor' }, expires_at: Math.floor(Date.now() / 1000) + 600,
    }))
  }, idToken)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [7], reports: ['transactions-by-day'],
  } }))
  let logoutRequests = 0
  await page.route('https://identity.example.invalid/**', async (route) => {
    const url = new URL(route.request().url())
    if (url.pathname === '/logout') {
      logoutRequests++
      expect(url.searchParams.get('id_token_hint')).toBe(idToken)
      expect(url.searchParams.get('state')).toBeTruthy()
      const callback = new URL(url.searchParams.get('post_logout_redirect_uri')!)
      expect(callback.pathname).toBe('/read-only/logout-callback')
      callback.searchParams.set('state', url.searchParams.get('state')!)
      await route.fulfill({ status: 302, headers: { location: callback.toString() } })
    } else {
      await route.fallback()
    }
  })
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
  await expect(page).toHaveURL(/\/read-only$/)
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  expect(logoutRequests).toBe(1)
  expect(await page.evaluate(() => sessionStorage.getItem('oidc.user:https://identity.example.invalid:fixture-client'))).toBeNull()
})

// Browser-only fixtures. No real identity provider or Oracle is contacted.
async function fixtureIdentity(page: Page): Promise<string> {
  const issuer = 'https://identity.example.invalid'
  const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 })
  const encode = (value: unknown) => Buffer.from(JSON.stringify(value)).toString('base64url')
  const now = Math.floor(Date.now() / 1000)
  const data = `${encode({ alg: 'RS256', kid: 'fixture-key', typ: 'JWT' })}.${encode({
    iss: issuer, aud: 'fixture-client', sub: 'fixture-auditor', iat: now, exp: now + 600,
  })}`
  const idToken = `${data}.${sign('RSA-SHA256', Buffer.from(data), privateKey).toString('base64url')}`
  await page.route('**/api/v1/read-only/identity', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', roles: ['KIEM_TOAN_VIEN'],
  } }))
  await page.route(`${issuer}/**`, (route) => {
    const path = new URL(route.request().url()).pathname
    const json = path === '/keys' ? { keys: [{ ...publicKey.export({ format: 'jwk' }), kid: 'fixture-key', alg: 'RS256', use: 'sig' }] }
      : { issuer, authorization_endpoint: `${issuer}/authorize`, token_endpoint: `${issuer}/token`,
        jwks_uri: `${issuer}/keys`, end_session_endpoint: `${issuer}/logout` }
    return route.fulfill({ headers: { 'access-control-allow-origin': '*' }, json })
  })
  return idToken
}

async function fixtureSession(page: Page, reports: string[] = ['transactions-by-day', 'transactions-by-branch']) {
  const idToken = await fixtureIdentity(page)
  await page.addInitScript((idToken) => {
    sessionStorage.setItem('oidc.user:https://identity.example.invalid:fixture-client', JSON.stringify({
      access_token: 'fixture-browser-token', id_token: idToken, token_type: 'Bearer', scope: 'openid fixture.read',
      profile: { sub: 'fixture-auditor' }, expires_at: Math.floor(Date.now() / 1000) + 600,
    }))
  }, idToken)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [7],
    reports,
  } }))
}

const detailFixtures = [
  ['customers', { id: '1', khId: '1', hoTen: 'Khách hàng kiểm thử', cnId: '7', trangThai: 'HOAT_DONG', ngayTao: '2026-01-01T08:00:00' }, 'Khách hàng kiểm thử'],
  ['customers-by-branch', { id: '7', cnId: '7', soKhachHang: 3 }, '3'],
  ['transactions', { id: '2', gdId: '2', maThamChieu: 'REF-TEST', loaiGd: 'NAP_TIEN', trangThai: 'THANH_CONG', soTien: '100.50', cnId: '7', ngayHachToan: '2026-01-01', thoiGian: '2026-01-01T08:00:00', gdGocId: null, moTa: null }, 'REF-TEST'],
  ['transactions-by-type', { id: 'NAP_TIEN', loaiGd: 'NAP_TIEN', soGiaoDich: 2, tongSoTien: '100.50' }, 'Nạp tiền'],
  ['transactions-by-status', { id: 'THANH_CONG', trangThai: 'THANH_CONG', soGiaoDich: 2, tongSoTien: '100.50' }, 'Thành công'],
  ['account-statement', { id: '2-1', tkId: '42', gdId: '2', dong: 1, ngayHachToan: '2026-01-01', thoiGian: '2026-01-01T08:00:00', loaiGd: 'NAP_TIEN', trangThai: 'THANH_CONG', maThamChieu: 'REF-TEST', gdGocId: null, loaiButToan: 'CO', soTien: '100.50', soDuSau: '200.50', cnId: '7', moTa: null }, 'REF-TEST'],
  ['end-of-day-balances', { id: '2026-01-01-42', ngay: '2026-01-01', tkId: '42', soTaiKhoan: 'TEST-42', khId: '1', hoTen: 'Khách hàng kiểm thử', cnId: '7', tienTe: 'VND', trangThaiHienTai: 'HOAT_DONG', soDuCuoi: '200.50' }, 'TEST-42'],
] as const

for (const [report, row, expected] of detailFixtures) {
  test(`scoped ${report} renders its API response without mock fallback`, async ({ page }) => {
    await fixtureSession(page, [report])
    let requests = 0
    await page.route('**/api/v1/read-only/reports/**', (route) => {
      const url = new URL(route.request().url())
      expect(url.pathname).toBe(`/api/v1/read-only/reports/${report}`)
      expect(url.searchParams.get('branchId')).toBe('7')
      if (report === 'account-statement') expect(url.searchParams.get('accountId')).toBe('42')
      if (report === 'transactions-by-type' || report === 'transactions-by-status') {
        expect(url.searchParams.get('from')).toBe('2026-01-01')
        expect(url.searchParams.get('to')).toBe('2026-01-31')
        expect(url.searchParams.get('type')).toBe('NAP_TIEN')
        expect(url.searchParams.get('status')).toBe('THANH_CONG')
      }
      requests++
      return route.fulfill({ json: { ...oracleMetadata, reportId: report, page: 1, pageSize: 10, totalCount: 1, rows: [row] } })
    })
    await page.goto('/read-only')
    await page.getByRole('combobox', { name: 'Chi nhánh', exact: true }).selectOption('7')
    if (report === 'transactions-by-type' || report === 'transactions-by-status') {
      await page.getByLabel('Từ ngày').fill('2026-01-01')
      await page.getByLabel('Đến ngày').fill('2026-01-31')
      await page.getByRole('combobox', { name: 'Loại giao dịch' }).selectOption('NAP_TIEN')
      await page.getByRole('combobox', { name: 'Trạng thái giao dịch' }).selectOption('THANH_CONG')
    }
    if (report === 'account-statement') {
      await page.getByRole('button', { name: 'Tải báo cáo' }).click()
      await expect(page.getByRole('alert')).toContainText('mã tài khoản')
      expect(requests).toBe(0)
      await page.getByLabel('Mã tài khoản').fill('42')
    }
    await page.getByRole('button', { name: 'Tải báo cáo' }).click()
    await expect(page.getByRole('cell', { name: expected, exact: true })).toBeVisible()
    await expect(page.getByRole('status')).toContainText('ORACLE REAL')
    expect(requests).toBe(1)
  })
}

test('read-only report uses the API, shows scoped rows and restores after refresh', async ({ page }) => {
  await fixtureSession(page)
  let requests = 0
  await page.route('**/api/v1/read-only/reports/transactions-by-day**', async (route) => {
    requests++
    expect(route.request().headers().authorization).toBe('Bearer fixture-browser-token')
    await route.fulfill({ json: { ...oracleMetadata, reportId: 'transactions-by-day', page: 1, pageSize: 10, totalCount: 1,
      rows: [{ id: 'fixture-row', ngayHachToan: '2026-01-01', loaiGd: 'NAP_TIEN', trangThai: 'THANH_CONG', cnId: '7', soGiaoDich: 2, tongSoTien: '1000' }] } })
  })
  await page.goto('/read-only')
  await expect(page.getByText('Phiên báo cáo đã được Backend xác minh')).toBeVisible()
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByText('#7', { exact: true })).toBeVisible()
  await expect(page.getByRole('status')).toContainText('ORACLE REAL')
  await page.reload()
  await expect(page.getByText('Phiên báo cáo đã được Backend xác minh')).toBeVisible()
  expect(requests).toBe(1)
})

test('daily report validates dates, sends filters and exports every scoped page', async ({ page }) => {
  await fixtureSession(page)
  const requests: URL[] = []
  await page.route('**/api/v1/read-only/reports/transactions-by-day**', async (route) => {
    const url = new URL(route.request().url())
    requests.push(url)
    const pageNumber = Number(url.searchParams.get('page'))
    const pageSize = Number(url.searchParams.get('pageSize'))
    const length = Math.min(pageSize, 101 - (pageNumber - 1) * pageSize)
    await route.fulfill({ json: { ...oracleMetadata, reportId: 'transactions-by-day', page: pageNumber, pageSize, totalCount: 101,
      rows: Array.from({ length }, (_, i) => ({ id: `fixture-row-${(pageNumber - 1) * pageSize + i}`,
        ngayHachToan: '2026-01-01', loaiGd: 'NAP_TIEN', trangThai: 'THANH_CONG', cnId: '7', soGiaoDich: 2,
        tongSoTien: i === 0 && pageNumber === 2 ? '9999.50' : '1000.50' })) } })
  })
  await page.goto('/read-only')
  await expect(page.getByText('Phiên báo cáo đã được Backend xác minh')).toBeVisible()
  await page.getByLabel('Từ ngày').fill('2025-01-01')
  await page.getByLabel('Đến ngày').fill('2026-01-02')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('366 ngày')
  expect(requests).toHaveLength(0)
  await page.getByLabel('Từ ngày').fill('2026-01-01')
  await page.getByLabel('Đến ngày').fill('2026-01-01')
  await page.getByLabel('Loại giao dịch').selectOption('NAP_TIEN')
  await page.getByLabel('Trạng thái giao dịch').selectOption('THANH_CONG')
  await page.getByRole('combobox', { name: 'Chi nhánh', exact: true }).selectOption('7')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('table')).toBeVisible()
  expect(requests).toHaveLength(1)
  expect(Object.fromEntries(requests[0].searchParams)).toMatchObject({
    from: '2026-01-01', to: '2026-01-01', type: 'NAP_TIEN', status: 'THANH_CONG', branchId: '7',
  })
  const downloadPromise = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Xuất CSV báo cáo' }).click()
  const download = await downloadPromise
  expect(download.suggestedFilename()).toContain('transactions-by-day.csv')
  const path = await download.path()
  expect(path).not.toBeNull()
  const csv = await readFile(path!, 'utf8')
  expect(csv).toContain('"1000.50"')
  expect(csv).toContain('"9999.50"')
  expect(requests).toHaveLength(3)
  expect(requests.slice(1).map((url) => url.searchParams.get('page'))).toEqual(['1', '2'])
})

test('report export rejects an out-of-scope later page without downloading partial data', async ({ page }) => {
  await fixtureSession(page)
  let downloads = 0
  page.on('download', () => { downloads++ })
  await page.route('**/api/v1/read-only/reports/transactions-by-day**', async (route) => {
    const params = new URL(route.request().url()).searchParams
    const index = Number(params.get('page'))
    const size = Number(params.get('pageSize'))
    const rows = Array.from({ length: size === 10 ? 10 : index === 1 ? 100 : 1 }, (_, i) => ({
      id: `row-${(index - 1) * size + i}`, ngayHachToan: '2026-01-01', loaiGd: 'NAP_TIEN',
      trangThai: 'THANH_CONG', cnId: index === 2 ? '8' : '7', soGiaoDich: 1, tongSoTien: '1000',
    }))
    await route.fulfill({ json: { ...oracleMetadata, reportId: 'transactions-by-day', page: index, pageSize: size, totalCount: 101, rows } })
  })
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await page.getByRole('button', { name: 'Xuất CSV báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('không hợp lệ')
  expect(downloads).toBe(0)
})

test('denied session never requests report data or falls back to Mock', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ status: 403, json: { code: 'FORBIDDEN' } }))
  let reports = 0
  await page.route('**/api/v1/read-only/reports/**', (route) => { reports++; return route.abort() })
  await page.goto('/read-only')
  await expect(page.getByRole('alert')).toContainText('không có quyền')
  await expect(page.getByRole('button', { name: 'Tải báo cáo' })).toHaveCount(0)
  expect(reports).toBe(0)
})

test('a revoked branch scope clears displayed data and can be rechecked', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ status: 403, json: { code: 'FORBIDDEN' } }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('không có quyền')
  await expect(page.getByRole('button', { name: 'Tải báo cáo' })).toHaveCount(0)
  await expect(page.getByText('ORACLE REAL', { exact: false })).toHaveCount(0)
  await page.getByRole('button', { name: 'Kiểm tra lại quyền' }).click()
  await expect(page.getByRole('button', { name: 'Tải báo cáo' })).toBeVisible()
})

test('report unavailability is displayed without mock data', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE' } }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('chưa sẵn sàng')
  await expect(page.getByRole('table')).toHaveCount(0)
})

test('read-only mode ignores legacy sessions and redirects business routes', async ({ page }) => {
  await page.addInitScript(() => {
    sessionStorage.setItem('bankcore-web-demo-session', JSON.stringify({
      userId: 'fixture-legacy', role: 'GIAO_DICH_VIEN', sessionVersion: 1, accessToken: 'fixture-legacy-token',
    }))
  })
  let requests = 0
  await page.route('**/api/v1/**', (route) => { requests++; return route.abort() })
  await page.goto('/customers')
  await expect(page).toHaveURL(/\/read-only$/)
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  await page.goto('/login')
  await expect(page).toHaveURL(/\/read-only$/)
  expect(requests).toBe(0)
})

test('an expired report session is cleared without retry or mock fallback', async ({ page }) => {
  await fixtureSession(page)
  let requests = 0
  await page.route('**/api/v1/read-only/reports/**', (route) => {
    requests++
    return route.fulfill({ status: 401, json: { code: 'AUTH_FAILED' } })
  })
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('hết hạn')
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  await expect(page.getByRole('table')).toHaveCount(0)
  expect(await page.evaluate(() => sessionStorage.getItem('oidc.user:https://identity.example.invalid:fixture-client'))).toBeNull()
  expect(requests).toBe(1)
})

test('local session expiry clears the report without another request', async ({ page }) => {
  const idToken = await fixtureIdentity(page)
  await page.addInitScript((idToken) => {
    sessionStorage.setItem('oidc.user:https://identity.example.invalid:fixture-client', JSON.stringify({
      access_token: 'fixture-browser-token', id_token: idToken, token_type: 'Bearer', scope: 'openid fixture.read',
      profile: { sub: 'fixture-auditor' }, expires_at: Math.floor(Date.now() / 1000) + 4,
    }))
  }, idToken)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [7], reports: ['transactions-by-day'],
  } }))
  let reports = 0
  await page.route('**/api/v1/read-only/reports/**', (route) => { reports++; return route.abort() })
  await page.goto('/read-only')
  await expect(page.getByText('Phiên báo cáo đã được Backend xác minh')).toBeVisible()
  await expect(page.getByRole('alert')).toContainText('Phiên đăng nhập đã hết hạn', { timeout: 8000 })
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  expect(reports).toBe(0)
  expect(await page.evaluate(() => sessionStorage.getItem('oidc.user:https://identity.example.invalid:fixture-client'))).toBeNull()
})

test('signing out cancels an in-flight report and never displays its late response', async ({ page }) => {
  await fixtureSession(page)
  let started!: () => void
  let release!: () => void
  const requestStarted = new Promise<void>((resolve) => { started = resolve })
  const responseReleased = new Promise<void>((resolve) => { release = resolve })
  await page.route('**/api/v1/read-only/reports/**', async (route) => {
    started()
    await responseReleased
    await route.fulfill({ json: { ...oracleMetadata, reportId: 'transactions-by-day', page: 1, pageSize: 10, totalCount: 1,
      rows: [{ id: 'late-row', cnId: '7', soGiaoDich: 2, tongSoTien: '1000' }] } }).catch(() => undefined)
  })
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await requestStarted
  await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
  release()
  await expect(page.getByRole('button', { name: 'Đăng nhập báo cáo' })).toBeVisible()
  await expect(page.getByRole('table')).toHaveCount(0)
  await expect(page.getByRole('alert')).toHaveCount(0)
})

test('invalid server scope is rejected before requesting report data', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [0], reports: ['transactions-by-day'],
  } }))
  let requests = 0
  await page.route('**/api/v1/read-only/reports/**', (route) => { requests++; return route.abort() })
  await page.goto('/read-only')
  await expect(page.getByRole('alert')).toContainText('chưa được cấp quyền')
  await expect(page.getByRole('button', { name: 'Tải báo cáo' })).toHaveCount(0)
  expect(requests).toBe(0)
})

test('a selected branch cannot display another granted branch', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', role: 'KIEM_TOAN_VIEN', branchIds: [7, 9], reports: ['transactions-by-day'],
  } }))
  await page.route('**/api/v1/read-only/reports/**', (route) => {
    expect(new URL(route.request().url()).searchParams.get('branchId')).toBe('7')
    return route.fulfill({ json: { ...oracleMetadata, reportId: 'transactions-by-day', page: 1, pageSize: 10,
      totalCount: 1, rows: [{ id: 'other-branch', cnId: '9', soGiaoDich: 1, tongSoTien: '100' }] } })
  })
  await page.goto('/read-only')
  await page.getByLabel('Chi nhánh').selectOption('7')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('Dữ liệu báo cáo không hợp lệ')
  await expect(page.getByRole('table')).toHaveCount(0)
})

for (const [name, row] of [
  ['an out-of-scope branch', { id: 'row', cnId: '99', soGiaoDich: 1, tongSoTien: 100 }],
  ['an imprecise amount', { id: 'row', cnId: '7', soGiaoDich: 1, tongSoTien: Number.MAX_SAFE_INTEGER + 1 }],
] as const) {
  test(`a report with ${name} is not displayed`, async ({ page }) => {
    await fixtureSession(page)
    await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ json: { ...oracleMetadata,
      reportId: 'transactions-by-day', page: 1, pageSize: 10, totalCount: 1, rows: [row],
    } }))
    await page.goto('/read-only')
    await page.getByRole('button', { name: 'Tải báo cáo' }).click()
    await expect(page.getByRole('alert')).toContainText('Dữ liệu báo cáo không hợp lệ')
    await expect(page.getByRole('table')).toHaveCount(0)
  })
}

test('empty Oracle results retain query metadata and show an empty state', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ json: {
    ...oracleMetadata, reportId: 'transactions-by-day', page: 1, pageSize: 10, totalCount: 0, rows: [],
  } }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('status')).toContainText('ORACLE REAL')
  await expect(page.getByText('Không có dữ liệu phù hợp trong phạm vi được cấp.')).toBeVisible()
})

for (const scenario of ['wrong page', 'wrong page size', 'incomplete rows', 'duplicate IDs'] as const) {
  test(`rejects a report with ${scenario}`, async ({ page }) => {
    await fixtureSession(page)
    const row = { id: 'fixture-row', ngayHachToan: '2026-01-01', loaiGd: 'NAP_TIEN',
      trangThai: 'THANH_CONG', cnId: '7', soGiaoDich: 1, tongSoTien: '100' }
    await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ json: {
      ...oracleMetadata, reportId: 'transactions-by-day',
      page: scenario === 'wrong page' ? 2 : 1, pageSize: scenario === 'wrong page size' ? 20 : 10,
      totalCount: 2, rows: scenario === 'incomplete rows' ? [row] : [row, row],
    } }))
    await page.goto('/read-only')
    await page.getByRole('button', { name: 'Tải báo cáo' }).click()
    await expect(page.getByRole('alert')).toContainText('Dữ liệu báo cáo không hợp lệ')
    await expect(page.getByRole('table')).toHaveCount(0)
  })
}

test('account reports without an approved source are explained and cannot be selected', async ({ page }) => {
  await fixtureSession(page)
  await page.goto('/read-only')
  await page.getByText('Báo cáo tài khoản chưa khả dụng').click()
  await expect(page.getByText('Chưa có nguồn đọc tài khoản được cấp phạm vi an toàn.')).toBeVisible()
  await expect(page.getByRole('combobox', { name: 'Báo cáo' }).locator('option')).toHaveCount(2)
})

test('verified teller sees write actions disabled while report access remains denied', async ({ page }) => {
  let writes = 0
  await page.route('**/api/v1/**', (route) => { writes++; return route.abort() })
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/identity', (route) => route.fulfill({ json: {
    subject: 'fixture-auditor', roles: ['GIAO_DICH_VIEN'],
  } }))
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ status: 403, json: { code: 'FORBIDDEN' } }))
  await page.goto('/read-only')
  await expect(page.getByText('Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu.')).toBeVisible()
  await page.getByText('Thao tác cập nhật đang khóa').click()
  await expect(page.getByRole('button', { name: 'Nộp tiền' })).toBeDisabled()
  await expect(page.getByRole('button', { name: 'Đảo giao dịch' })).toBeDisabled()
  expect(writes).toBe(0)
})

test('rejects a report session belonging to a different identity', async ({ page }) => {
  await fixtureSession(page)
  await page.route('**/api/v1/read-only/session', (route) => route.fulfill({ json: {
    subject: 'different-fixture', role: 'KIEM_TOAN_VIEN', branchIds: [7], reports: ['transactions-by-day'],
  } }))
  await page.goto('/read-only')
  await expect(page.getByText('Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Tải báo cáo' })).toHaveCount(0)
})

test('Oracle amounts retain precision and unlabelled responses are rejected', async ({ page }) => {
  await fixtureSession(page)
  let valid = true
  await page.route('**/api/v1/read-only/reports/**', (route) => route.fulfill({ json: {
    ...oracleMetadata, source: valid ? 'ORACLE_REAL' : 'MOCK', reportId: 'transactions-by-day',
    page: 1, pageSize: 10, totalCount: 1,
    rows: [{ id: 'precision', ngayHachToan: '2026-01-01', loaiGd: 'NAP_TIEN', trangThai: 'THANH_CONG', cnId: '7', soGiaoDich: 1, tongSoTien: '123456789012345678.50' }],
  } }))
  await page.goto('/read-only')
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByText('123.456.789.012.345.678,50', { exact: false })).toBeVisible()
  valid = false
  await page.getByRole('button', { name: 'Tải báo cáo' }).click()
  await expect(page.getByRole('alert')).toContainText('Dữ liệu báo cáo không hợp lệ')
  await expect(page.getByRole('table')).toHaveCount(0)
})
