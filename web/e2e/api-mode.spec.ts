import { expect, test, type Page } from '@playwright/test'

const apiSession = {
  userId: 'test-actor', username: 'api-user', displayName: 'Người dùng API', role: 'GIAO_DICH_VIEN',
  branchId: 'branch-test', branchName: 'Chi nhánh kiểm thử', sessionVersion: 1,
  accessToken: 'browser-test-token', tokenType: 'Bearer', expiresIn: 300,
}

test('system administration shows actual API health and no local sessions in API mode', async ({ page }) => {
  await page.route('**/api/v1/auth/login', (route) => route.fulfill({ json: { ...apiSession, role: 'QUAN_TRI' } }))
  await page.route('**/api/v1/dashboard/summary', (route) => route.fulfill({ json: {
    customerCount: 0, accountCount: 0, transactionCount: 0, transactionVolume: 0, chart: [],
  } }))
  await page.route('**/api/v1/branches', (route) => route.fulfill({ json: [] }))
  let healthCalls = 0
  await page.route('**/actuator/health', (route) => {
    healthCalls++
    return route.fulfill({ status: 503, json: { status: 'DOWN', components: { oracle: { status: 'DOWN' } } } })
  })
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('fixture-admin')
  await page.locator('input[name="password"]').fill('isolated-api-fixture')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.getByRole('link', { name: 'Quản trị hệ thống', exact: true }).click()
  await expect(page.getByText('Chưa có API được duyệt')).toBeVisible()
  await page.getByRole('button', { name: 'Trạng thái dịch vụ' }).click()
  const previousHealthCalls = healthCalls
  await page.getByRole('button', { name: 'Kiểm tra trạng thái' }).click()
  await expect(page.getByRole('status').filter({ hasText: 'Oracle ·' })).toContainText('Oracle · Không sẵn sàng')
  expect(healthCalls).toBe(previousHealthCalls + 1)
  await expect(page.getByText('Dữ liệu MOCK lưu trên trình duyệt này.')).toHaveCount(0)
})

test('API login describes tab-scoped storage without offering persistent login', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByText('Phiên chỉ lưu trong thẻ trình duyệt này')).toBeVisible()
  await expect(page.getByRole('checkbox', { name: 'Ghi nhớ trên thiết bị' })).toHaveCount(0)
})

test('a stored API session is validated before protected data is requested', async ({ page }) => {
  let release!: () => void
  let started!: () => void
  const wait = new Promise<void>((resolve) => { release = resolve })
  const validating = new Promise<void>((resolve) => { started = resolve })
  const protectedRequests: string[] = []
  page.on('request', (request) => {
    if (request.url().includes('/api/v1/') && !request.url().includes('/auth/me')) protectedRequests.push(request.url())
  })
  await page.route('**/api/v1/auth/me', async (route) => {
    started()
    await wait
    await route.fulfill({ status: 401, json: { code: 'AUTH_FAILED' } })
  })
  await page.goto('/login')
  await page.evaluate((session) => sessionStorage.setItem('bankcore-web-demo-session', JSON.stringify(session)), apiSession)
  await page.goto('/dashboard')
  await validating
  expect(protectedRequests).toEqual([])
  await expect(page.getByRole('heading', { name: 'Xin chào, Người dùng API' })).toHaveCount(0)
  release()
  await expect(page).toHaveURL(/\/login$/)
  expect(protectedRequests).toEqual([])
})

test('a failed transaction list does not hide accounts and statement errors remain visible', async ({ page }) => {
  await page.route('**/api/v1/auth/login', (route) => route.fulfill({ json: apiSession }))
  await page.route('**/api/v1/dashboard/summary', (route) => route.fulfill({ json: { customerCount: 1, accountCount: 1, transactionCount: 0, transactionVolume: 0, chart: [] } }))
  await page.route('**/api/v1/branches', (route) => route.fulfill({ json: [] }))
  await page.route('**/api/v1/customers**', (route) => route.fulfill({ json: { items: [], page: 0, size: 50, total: 0 } }))
  await page.route('**/api/v1/transactions**', (route) => route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE' } }))
  await page.route('**/api/v1/accounts**', (route) => route.fulfill({ json: { items: [{ id: 'test-account', number: '0000000001', customerId: 'test-customer', customerName: 'Khách kiểm thử', type: 'THANH_TOAN', balance: '1000', currency: 'VND', status: 'HOAT_DONG', openedAt: '2026-01-01', branchId: 'branch-test' }], page: 0, size: 100, total: 1 } }))
  await page.route('**/api/v1/accounts/test-account/statement**', (route) => route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE' } }))
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('fixture-user')
  await page.locator('input[name="password"]').fill('fixture-input')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.getByRole('link', { name: 'Tài khoản', exact: true }).click()
  await expect(page.getByText('0000000001')).toBeVisible()
  await page.getByRole('button', { name: 'Chi tiết', exact: true }).click()
  const detail = page.getByRole('region', { name: /Chi tiết tài khoản/ })
  await expect(detail.getByRole('alert')).toBeVisible()
  await expect(detail.getByText('Chưa có giao dịch liên quan.')).toHaveCount(0)
})

async function mockLogin(page: Page, customerStatus: number) {
  await page.route('**/api/v1/auth/login', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(apiSession) }))
  await page.route('**/api/v1/dashboard/summary', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ customerCount: 0, accountCount: 0, transactionCount: 0, transactionVolume: 0, deposits: 0, withdrawals: 0, transfers: 0, chart: [] }) }))
  await page.route('**/api/v1/branches', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify([]) }))
  await page.route('**/api/v1/transactions**', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ items: [], page: 0, size: 100, total: 0 }) }))
  const errorCode = customerStatus === 401 ? 'AUTH_FAILED' : customerStatus === 404 ? 'NOT_FOUND' : customerStatus === 500 ? 'INTEGRITY_VIOLATION' : 'SERVICE_UNAVAILABLE'
  await page.route('**/api/v1/customers**', (route) => route.fulfill({ status: customerStatus, contentType: 'application/json', body: JSON.stringify({ code: errorCode, message: 'API test response' }) }))
  await page.route('**/api/v1/accounts**', (route) => route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ items: [], page: 0, size: 100, total: 0 }) }))
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('api-user')
  await page.locator('input[name="password"]').fill('non-production-test-secret')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
}

test('API 401 expires the session and does not use Mock data', async ({ page }) => {
  await mockLogin(page, 401)
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
})

test('API 503 shows unavailable state and never falls back to Mock', async ({ page }) => {
  await mockLogin(page, 503)
  await expect(page.getByRole('heading', { name: 'Xin chào, Người dùng API' })).toBeVisible()
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
  await expect(page.getByText('MÔI TRƯỜNG MÔ PHỎNG')).toHaveCount(0)
  await expect(page.getByText('BACKEND API · KHÔNG DÙNG MOCK')).toBeVisible()
  await page.getByRole('button', { name: 'Trợ giúp & hướng dẫn' }).click()
  await expect(page.getByText('Chế độ API đang bật')).toBeVisible()
  await expect(page.getByText('Dữ liệu demo đang bật')).toHaveCount(0)
})

test('customer failure is not presented as an empty customer list', async ({ page }) => {
  await mockLogin(page, 503)
  await page.getByRole('link', { name: 'Khách hàng', exact: true }).click()
  await expect(page.getByRole('alert').filter({ hasText: 'Dịch vụ hiện chưa sẵn sàng. Vui lòng thử lại sau.' })).toBeVisible()
  await expect(page.getByText('Không tìm thấy khách hàng', { exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Thử tải lại' })).toBeVisible()
})

test('a failed report overview does not hide a successful report result', async ({ page }) => {
  await page.route('**/api/v1/auth/login', (route) => route.fulfill({ json: { ...apiSession, role: 'KIEM_TOAN_VIEN' } }))
  await page.route('**/api/v1/dashboard/summary', (route) => route.fulfill({ json: { customerCount: 0, accountCount: 0, transactionCount: 0, transactionVolume: 0, chart: [] } }))
  await page.route('**/api/v1/branches', (route) => route.fulfill({ json: [] }))
  await page.route('**/api/v1/reports/overview**', (route) => route.fulfill({ status: 503, json: { code: 'SERVICE_UNAVAILABLE' } }))
  await page.route('**/api/v1/reports/customers**', (route) => route.fulfill({ json: {
    reportId: 'customers', page: 1, pageSize: 10, totalCount: 1,
    rows: [{ id: 'test-customer', khId: 'test-customer', hoTen: 'Khách kiểm thử báo cáo', chiNhanh: 'Chi nhánh kiểm thử', trangThai: 'HOAT_DONG' }],
  } }))
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('fixture-user')
  await page.locator('input[name="password"]').fill('fixture-input')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await page.getByRole('link', { name: 'Báo cáo', exact: true }).click()
  await expect(page.getByText(/Không tải được tổng quan/)).toBeVisible()
  await expect(page.getByText('Khách kiểm thử báo cáo')).toBeVisible()
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
})

test('API 403 is displayed as access denial without loading Mock data', async ({ page }) => {
  await page.route('**/api/v1/auth/login', (route) => route.fulfill({ status: 403, contentType: 'application/json', body: JSON.stringify({ code: 'FORBIDDEN', message: 'Not allowed' }) }))
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('blocked-user')
  await page.locator('input[name="password"]').fill('non-production-test-secret')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByText('Bạn không có quyền truy cập chức năng này.')).toBeVisible()
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
})

test('API 404 remains a not-found response and does not use Mock data', async ({ page }) => {
  await mockLogin(page, 404)
  await expect(page.getByText('Không tìm thấy dữ liệu yêu cầu.')).toBeVisible()
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
})

test('API 500 shows a safe generic message and does not use Mock data', async ({ page }) => {
  await mockLogin(page, 500)
  await expect(page.getByText('Lỗi hệ thống, vui lòng báo quản trị viên')).toBeVisible()
  await expect(page.getByText('API test response')).toHaveCount(0)
  await expect(page.getByText('Khách hàng Demo 01')).toHaveCount(0)
})

test('a late 401 from a previous session cannot log out the next user', async ({ page }) => {
  let releaseOldRequest!: () => void
  let oldRequestStarted!: () => void
  const release = new Promise<void>((resolve) => { releaseOldRequest = resolve })
  const started = new Promise<void>((resolve) => { oldRequestStarted = resolve })
  await page.route('**/api/v1/auth/login', async (route) => {
    const isSecond = route.request().postDataJSON().username === 'second-user'
    const session = isSecond ? { ...apiSession, userId: 'second', username: 'second-user', displayName: 'Người dùng thứ hai', role: 'QUAN_TRI', accessToken: 'second-test-token' } : apiSession
    await route.fulfill({ json: session })
  })
  await page.route('**/api/v1/auth/logout', (route) => route.fulfill({ status: 204 }))
  await page.route('**/api/v1/dashboard/summary', (route) => route.fulfill({ json: { customerCount: 0, accountCount: 0, transactionCount: 0, transactionVolume: 0, chart: [] } }))
  await page.route('**/api/v1/branches', (route) => route.fulfill({ json: [] }))
  await page.route('**/api/v1/accounts**', (route) => route.fulfill({ json: { items: [], page: 0, size: 100, total: 0 } }))
  await page.route('**/api/v1/transactions**', (route) => route.fulfill({ json: { items: [], page: 0, size: 100, total: 0 } }))
  await page.route('**/api/v1/customers**', async (route) => {
    oldRequestStarted()
    await release
    await route.fulfill({ status: 401, json: { code: 'AUTH_FAILED' } })
  })
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('first-user')
  await page.locator('input[name="password"]').fill('test-only-input')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await started
  await page.locator('.profile-trigger').click()
  await page.getByRole('button', { name: 'Đăng xuất' }).click()
  await page.locator('input[name="username"]').fill('second-user')
  await page.locator('input[name="password"]').fill('test-only-input')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByRole('heading', { name: 'Xin chào, Người dùng thứ hai' })).toBeVisible()
  const lateResponse = page.waitForResponse((response) => response.url().includes('/api/v1/customers') && response.status() === 401)
  releaseOldRequest()
  await lateResponse
  await expect(page.getByRole('heading', { name: 'Xin chào, Người dùng thứ hai' })).toBeVisible()
  await expect(page).not.toHaveURL(/\/login$/)
})
