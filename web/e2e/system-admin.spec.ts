import { expect, test, type Page } from '@playwright/test'

const fixturePassword = 'isolated-session-test-123'

async function login(page: Page, username: string, remember = false) {
  await page.goto('/login')
  await page.getByLabel('Ghi nhớ trên thiết bị').setChecked(remember)
  await page.locator('input[name="username"]').fill(username)
  await page.locator('input[name="password"]').fill(fixturePassword)
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page).toHaveURL(/\/dashboard$/)
}

test('system administration revokes a demo session and records access without credentials', async ({ page, context }) => {
  await page.goto('/login')
  await page.evaluate(async (password) => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { users: Array<{ username: string; passwordHash: string }> }
    const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(password))
    const hash = [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, '0')).join('')
    for (const user of state.users) if (['admin', 'admin2', 'admin3'].includes(user.username)) user.passwordHash = hash
    localStorage.setItem(key, JSON.stringify(state))
  }, fixturePassword)

  await login(page, 'admin3')
  await page.goto('/system')
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.getByRole('link', { name: 'Quản trị hệ thống' })).toHaveCount(0)

  const admin = await context.newPage()
  await login(admin, 'admin')
  const invalidChanges = await admin.evaluate(async () => {
    const servicePath = '/src/services/serviceFactory.ts'
    const { bankService } = await import(servicePath)
    const actor = JSON.parse(sessionStorage.getItem('bankcore-web-demo-session')!)
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { users: Array<{ username: string; userId: string }> }
    const id = state.users.find((user) => user.username === 'admin3')!.userId
    const rejected = async (action: () => Promise<unknown>) => { try { await action(); return false } catch { return true } }
    return [await rejected(() => bankService.admin.setRole(actor, id, 'UNRECOGNIZED')),
      await rejected(() => bankService.admin.setStatus(actor, id, 'UNRECOGNIZED'))]
  })
  expect(invalidChanges).toEqual([true, true])
  await admin.getByRole('link', { name: 'Quản trị hệ thống', exact: true }).click()
  await expect(admin.getByRole('heading', { name: 'Quản trị hệ thống' })).toBeVisible()
  const teller = admin.getByRole('row').filter({ hasText: 'admin3' })
  await expect(teller).toContainText('Đang hoạt động')
  admin.once('dialog', (dialog) => void dialog.accept())
  await teller.getByRole('button', { name: 'Thu hồi' }).click()
  await expect(teller).toContainText('Đã thu hồi')
  await expect(page).toHaveURL(/\/login$/)

  await admin.getByRole('button', { name: 'Nhật ký truy cập và lỗi' }).click()
  await admin.getByLabel('Loại nhật ký').selectOption('SESSION_REVOKED')
  await expect(admin.getByRole('row').filter({ hasText: 'Thu hồi phiên' })).toHaveCount(1)
  await admin.getByLabel('Loại nhật ký').selectOption('ACCESS_DENIED')
  await expect(admin.getByRole('row').filter({ hasText: 'Từ chối truy cập' })).toHaveCount(1)
  const journal = await admin.evaluate(() => localStorage.getItem('bankcore-web-mock-operations-v1') ?? '')
  expect(journal).not.toContain(fixturePassword)
  expect(journal).not.toContain('?')
  await admin.getByRole('button', { name: 'Trạng thái dịch vụ' }).click()
  await admin.getByRole('button', { name: 'Kiểm tra trạng thái' }).click()
  await expect(admin.getByRole('status')).toContainText('Chưa kiểm tra')
  await admin.getByRole('button', { name: 'Cấu hình và phân quyền' }).click()
  await expect(admin.getByText(/Hai vai trò quản trị được kiểm tra riêng/)).toBeVisible()
  await admin.getByLabel('Thời hạn phiên mới').selectOption('4')
  admin.once('dialog', (dialog) => void dialog.accept())
  await admin.getByRole('button', { name: 'Lưu cấu hình mô phỏng' }).click()
  await expect(admin.getByRole('status').filter({ hasText: 'Đã lưu cấu hình mô phỏng' })).toBeVisible()
  await admin.reload()
  await admin.getByRole('button', { name: 'Cấu hình và phân quyền' }).click()
  await expect(admin.getByLabel('Thời hạn phiên mới')).toHaveValue('4')

  await login(page, 'admin3')
  await admin.getByRole('link', { name: 'Người dùng', exact: true }).click()
  await admin.getByLabel('Tìm nhân viên').fill('admin3')
  const user = admin.getByRole('row').filter({ hasText: 'admin3' })
  admin.once('dialog', (dialog) => void dialog.accept())
  await user.getByRole('button', { name: 'Khóa', exact: true }).click()
  await expect(user).toContainText('Đã khóa')
  await expect(page).toHaveURL(/\/login$/)

  await login(page, 'admin2', true)
  await admin.reload()
  await expect(admin.getByRole('button', { name: /Quản trị viên Demo/ })).toBeVisible()
  await admin.locator('button.profile-trigger').click()
  await admin.getByRole('button', { name: 'Đăng xuất' }).click()
  await admin.reload()
  await expect(admin).toHaveURL(/\/login$/)
  await expect(page.getByRole('heading', { name: 'Xin chào, Kiểm toán viên Demo' })).toBeVisible()
})
