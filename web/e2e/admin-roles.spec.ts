import { expect, test, type Page } from '@playwright/test'

async function login(page: Page, username: string, password: string) {
  await page.goto('/login')
  await page.getByLabel('Ghi nhớ trên thiết bị').uncheck()
  await page.locator('input[name="username"]').fill(username)
  await page.locator('input[name="password"]').fill(password)
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
}

test('system and business administrators have separate permissions', async ({ page }) => {
  const fixture = 'isolated-role-test-123'
  await page.goto('/login')
  await page.evaluate(async (password) => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { users: Array<{ username: string; passwordHash: string }> }
    const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(password))
    const hash = [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, '0')).join('')
    state.users.find((user) => user.username === 'admin')!.passwordHash = hash
    localStorage.setItem(key, JSON.stringify(state))
  }, fixture)
  await login(page, 'admin', fixture)
  await expect(page.getByRole('link', { name: 'Quản trị hệ thống', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Cấu hình', exact: true })).toHaveCount(0)
  const deniedSystem = await page.evaluate(async () => {
    const path = '/src/services/serviceFactory.ts'
    const { bankService } = await import(path)
    const actor = JSON.parse(sessionStorage.getItem('bankcore-web-demo-session')!)
    try { await bankService.eod.listRuns(actor); return false } catch { return true }
  })
  expect(deniedSystem).toBe(true)
  await page.goto('/settings')
  await expect(page).toHaveURL(/\/dashboard$/)
  await page.getByRole('link', { name: 'Người dùng', exact: true }).click()
  const form = page.locator('form').filter({ has: page.getByRole('heading', { name: 'Tạo nhân viên' }) })
  await form.getByLabel('Mã nhân viên').fill('NV-BUSINESS-TEST')
  await form.getByLabel('Họ và tên').fill('Quản trị nghiệp vụ thử nghiệm')
  await form.getByLabel('Tên đăng nhập').fill('business-fixture')
  await form.getByLabel('Vai trò').selectOption('QUAN_TRI_VIEN')
  page.once('dialog', (dialog) => void dialog.accept())
  await form.getByRole('button', { name: 'Tạo và sinh mật khẩu tạm' }).click()
  const temporary = await page.locator('.panel strong').filter({ hasText: 'business-fixture /' }).textContent()
  expect(temporary).toBeTruthy()
  const password = temporary!.split(' / ')[1]
  await page.locator('button.profile-trigger').click()
  await page.getByRole('button', { name: 'Đăng xuất' }).click()
  await login(page, 'business-fixture', password)
  await expect(page.getByRole('link', { name: 'Cấu hình', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Chốt sổ EOD', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Quản trị hệ thống' })).toHaveCount(0)
  await page.goto('/system')
  await expect(page).toHaveURL(/\/dashboard$/)
  const deniedBusiness = await page.evaluate(async () => {
    const path = '/src/services/serviceFactory.ts'
    const { bankService } = await import(path)
    const actor = JSON.parse(sessionStorage.getItem('bankcore-web-demo-session')!)
    const rejected = async (action: () => Promise<unknown>) => { try { await action(); return false } catch { return true } }
    return [
      await rejected(() => bankService.system.listSessions(actor)),
      await rejected(() => bankService.admin.setRole(actor, actor.userId, 'QUAN_TRI_HE_THONG')),
      await rejected(() => bankService.admin.createEmployee(actor, {
        employeeCode: 'NV-ESCALATE', displayName: 'Test', username: 'escalate', branchId: actor.branchId, role: 'QUAN_TRI_HE_THONG',
      })),
    ]
  })
  expect(deniedBusiness).toEqual([true, true, true])
  await page.getByRole('link', { name: 'Người dùng', exact: true }).click()
  await expect(page.locator('form').getByLabel('Vai trò').locator('option')).toHaveCount(2)
})

test('legacy mock administrators migrate without changing credentials or business data', async ({ page }) => {
  await page.goto('/login')
  const before = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as {
      dataRevision: number; users: Array<{ username: string; role: string; sessionVersion: number; passwordHash: string }>;
      customers: unknown[]; accounts: unknown[]; transactions: unknown[]
    }
    const admin = state.users.find((user) => user.username === 'admin')!
    state.dataRevision = 4
    admin.role = 'QUAN_TRI'
    localStorage.setItem(key, JSON.stringify(state))
    return { version: admin.sessionVersion, hash: admin.passwordHash, customers: state.customers.length,
      accounts: state.accounts.length, transactions: state.transactions.length }
  })
  await page.reload()
  const after = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!)
    const admin = state.users.find((user: { username: string }) => user.username === 'admin')
    return { role: admin.role, version: admin.sessionVersion, hash: admin.passwordHash, customers: state.customers.length,
      accounts: state.accounts.length, transactions: state.transactions.length }
  })
  expect(after).toEqual({ ...before, role: 'QUAN_TRI_HE_THONG', version: before.version + 1 })
})
