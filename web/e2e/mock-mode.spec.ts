import { expect, test, type Page } from '@playwright/test'
import { readFile } from 'node:fs/promises'

test('business dates follow Oracle month-end rules', async ({ page }) => {
  await page.goto('/login')
  const result = await page.evaluate(async () => {
    const path = '/src/utils/businessDate.ts'
    const dates = await import(path)
    return [dates.addBusinessMonths('2027-01-31', 1), dates.addBusinessMonths('2027-02-28', 1),
      dates.addBusinessMonths('2028-01-30', 1), dates.isBusinessDate('2027-02-31'), dates.isBusinessDate('2028-02-29'),
      dates.addBusinessDays('2028-03-01', -1), dates.businessDate(new Date('2026-12-17T18:00:00Z'))]
  })
  expect(result).toEqual(['2027-02-28', '2027-03-31', '2028-02-29', false, true, '2028-02-29', '2026-12-18'])
})

test('auditor can generate the daily summary and export the displayed rows', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  const date = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { transactions: Array<{ postedDate: string }> }
    return state.transactions[0].postedDate
  })
  await page.getByRole('link', { name: 'Báo cáo giao dịch ngày' }).click()
  await page.getByLabel('Từ ngày').fill(date)
  await page.getByLabel('Đến ngày').fill(date)
  await page.getByRole('button', { name: 'Lập báo cáo ngày' }).click()
  await expect(page.getByRole('heading', { name: 'Kết quả tổng hợp' })).toBeVisible()
  await expect(page.getByRole('table').getByRole('row').nth(1)).toBeVisible()
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Xuất CSV' }).click()
  expect((await download).suggestedFilename()).toBe('bank-core-bao-cao-giao-dich-ngay.csv')
  await page.getByLabel('Từ ngày').fill('2099-01-02')
  await page.getByLabel('Đến ngày').fill('2099-01-01')
  await page.getByRole('button', { name: 'Lập báo cáo ngày' }).click()
  await expect(page.getByRole('alert')).toContainText('khoảng ngày hợp lệ')
  await expect(page.getByRole('table')).toHaveCount(0)
})

test('daily and branch aggregates use the cash ledger branch', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await expect(page.getByRole('heading', { name: 'Xin chào, Kiểm toán viên Demo' })).toBeVisible()
  const fixture = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as {
      transactions: Array<{ id: string; branchId: string; postedDate: string; postings: Array<{ accountId: string }> }>
      internalAccounts: Array<{ id: string; branchId: string; purpose: string }>
    }
    const tx = state.transactions.find((item) => item.id === 'TX-02')!
    const cash = state.internalAccounts.find((item) => item.purpose === 'QUY_TIEN_MAT' && tx.postings.some((posting) => posting.accountId === item.id))!
    tx.branchId = cash.branchId === 'BR-HQ' ? 'BR-Q3' : 'BR-HQ'
    localStorage.setItem(key, JSON.stringify(state))
    return { date: tx.postedDate, branch: cash.branchId }
  })
  await page.reload()
  const result = await page.evaluate(async ({ date, branch }) => {
    const path = '/src/services/serviceFactory.ts'
    const { bankService } = await import(path)
    const actor = JSON.parse((sessionStorage.getItem('bankcore-web-demo-session') ?? localStorage.getItem('bankcore-web-demo-session'))!)
    const filter = { from: date, to: date, branchId: branch, type: 'NAP_TIEN' }
    const daily = (await bankService.reports.dailyReport(actor, filter)).find((row: { category: string }) => row.category === 'GIAO_DICH')
    const report = await bankService.reports.query(actor, 'transactions-by-day', { ...filter, pageSize: 100 })
    const row = report.rows.find((item: { cnId: string; trangThai: string }) => item.cnId === branch && item.trangThai === 'THANH_CONG')
    return { dailyCount: daily?.count, dailyTotal: daily?.totalAmount, count: row?.soGiaoDich, total: row?.tongSoTien }
  }, fixture)
  expect(result.dailyCount).toBeGreaterThan(0)
  expect(result.count).toBe(result.dailyCount)
  expect(result.total).toBe(result.dailyTotal)
})

test('a teller can deposit into a payment account at another branch', async ({ page }) => {
  await page.goto('/login')
  const fixture = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as {
      users: Array<{ username: string; branchId: string; branchName: string }>
      branches: Array<{ id: string; name: string }>
      accounts: Array<{ id: string; number: string; branchId: string; type: string; status: string; balance: number }>
    }
    const branch = state.branches.find((item) => item.id === 'BR-Q3')!
    const teller = state.users.find((item) => item.username === 'admin3')!
    teller.branchId = branch.id; teller.branchName = branch.name
    const account = state.accounts.find((item) => item.branchId === 'BR-HQ' && item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG')!
    localStorage.setItem(key, JSON.stringify(state))
    return { id: account.id, number: account.number, balance: account.balance, tellerBranch: branch.id }
  })
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('link', { name: 'Nạp tiền', exact: true }).click()
  await page.getByLabel('Số tài khoản nộp tiền (mọi chi nhánh)').fill(fixture.number)
  await page.getByRole('button', { name: 'Tra cứu tài khoản nhận' }).click()
  await expect(page.getByText(`Tài khoản nhận: ${fixture.number}`)).toBeVisible()
  await page.getByLabel('Số tiền VND').fill('1000')
  await page.getByRole('button', { name: 'Xác nhận nạp' }).click()
  await page.getByRole('button', { name: 'Xác nhận giao dịch', exact: true }).click()
  await expect(page.getByText('Đã nạp tiền thành công')).toBeVisible()
  await page.reload()
  const result = await page.evaluate(({ id, tellerBranch }) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      accounts: Array<{ id: string; balance: number }>
      transactions: Array<{ postings: Array<{ accountId: string }> }>
      internalAccounts: Array<{ id: string; branchId: string; purpose: string }>
    }
    const cash = state.internalAccounts.find((item) => item.branchId === tellerBranch && item.purpose === 'QUY_TIEN_MAT')!
    return { balance: state.accounts.find((item) => item.id === id)!.balance, cashPosted: state.transactions[0].postings.some((item) => item.accountId === cash.id) }
  }, fixture)
  expect(result).toEqual({ balance: fixture.balance + 1000, cashPosted: true })
})

test('mock transfers reuse a reference and reject a changed payload', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const result = await page.evaluate(async () => {
    const modulePath = '/src/services/serviceFactory.ts'
    const { bankService } = await import(modulePath)
    const actor = JSON.parse((sessionStorage.getItem('bankcore-web-demo-session') ?? localStorage.getItem('bankcore-web-demo-session'))!)
    const key = 'bankcore-web-usecases-v2'
    const before = JSON.parse(localStorage.getItem(key)!) as { accounts: Array<{ id: string; type: string; status: string; balance: number }>; transactions: unknown[] }
    const source = before.accounts.find((item) => item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG' && item.balance > 1000000)!
    const draft = { type: 'RUT_TIEN', sourceAccountId: source.id, targetAccountId: null, amount: 1000, description: 'Kiểm thử', referenceCode: crypto.randomUUID() }
    const first = await bankService.transactions.create(actor, draft)
    const second = await bankService.transactions.create(actor, draft)
    let conflict = false
    try { await bankService.transactions.create(actor, { ...draft, amount: 2000 }) } catch (cause) { conflict = String(cause).includes('REFERENCE_CONFLICT') }
    const after = JSON.parse(localStorage.getItem(key)!) as typeof before
    return { same: first.id === second.id, conflict, added: after.transactions.length - before.transactions.length,
      delta: after.accounts.find((item) => item.id === source.id)!.balance - source.balance }
  })
  expect(result).toEqual({ same: true, conflict: true, added: 1, delta: -1000 })
})

test('a savings opening deposit cannot be reversed or offered for reversal', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const result = await page.evaluate(async () => {
    const path = '/src/services/serviceFactory.ts'
    const { bankService } = await import(path)
    const actor = JSON.parse((sessionStorage.getItem('bankcore-web-demo-session') ?? localStorage.getItem('bankcore-web-demo-session'))!)
    const account = await bankService.accounts.open(actor, { customerId: 'KH-0001', type: 'TIET_KIEM', initialDeposit: 2_000_000, termMonths: 1, referenceCode: crypto.randomUUID() })
    const transaction = (await bankService.transactions.list(actor)).find((item: { targetAccountId: string }) => item.targetAccountId === account.id)
    let rejected = false
    try { await bankService.transactions.reverse(actor, transaction.id, crypto.randomUUID(), 'Kiểm thử') }
    catch (cause) { rejected = String(cause).includes('REVERSAL_NOT_ALLOWED') }
    return { code: transaction.code as string, rejected }
  })
  expect(result.rejected).toBe(true)
  await page.reload()
  await page.getByRole('link', { name: 'Lịch sử giao dịch' }).click()
  await page.getByPlaceholder('Tìm giao dịch…').fill(result.code)
  const row = page.getByRole('row').filter({ hasText: result.code })
  await expect(row).toBeVisible()
  await expect(row.getByRole('button', { name: 'Hoàn tác' })).toHaveCount(0)
})

test('a failed mock storage commit leaves the ledger unchanged', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const result = await page.evaluate(async () => {
    const modulePath = '/src/services/serviceFactory.ts'
    const { bankService } = await import(modulePath)
    const actor = JSON.parse((sessionStorage.getItem('bankcore-web-demo-session') ?? localStorage.getItem('bankcore-web-demo-session'))!)
    const key = 'bankcore-web-usecases-v2'
    const original = localStorage.getItem(key)!
    const state = JSON.parse(original) as { accounts: Array<{ id: string; type: string; status: string; balance: number }> }
    const source = state.accounts.find((item) => item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG' && item.balance > 1000000)!
    const setItem = Storage.prototype.setItem
    let rejected = false
    Storage.prototype.setItem = function (name, value) { if (name === key) throw new Error('Storage unavailable'); return setItem.call(this, name, value) }
    try { await bankService.transactions.create(actor, { type: 'RUT_TIEN', sourceAccountId: source.id, targetAccountId: null, amount: 1000, description: 'Kiểm thử', referenceCode: crypto.randomUUID() }) }
    catch { rejected = true }
    finally { Storage.prototype.setItem = setItem }
    return { rejected, unchanged: localStorage.getItem(key) === original }
  })
  expect(result).toEqual({ rejected: true, unchanged: true })
})

test('reconciliation detects an incorrect transaction even when debit equals credit', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await expect(page.getByRole('heading', { name: 'Xin chào, Kiểm toán viên Demo' })).toBeVisible()
  const code = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as {
      transactions: Array<{ code: string; type: string; postings: Array<{ accountId: string; side: string }> }>
    }
    const transfer = state.transactions.find((item) => item.type === 'CHUYEN_TIEN')!
    transfer.postings.find((item) => item.side === 'CO')!.accountId = transfer.postings.find((item) => item.side === 'NO')!.accountId
    localStorage.setItem(key, JSON.stringify(state))
    return transfer.code
  })
  await page.reload()
  await page.getByRole('link', { name: 'Đối soát', exact: true }).click()
  await page.getByRole('button', { name: 'Chạy kiểm tra chỉ đọc' }).click()
  await expect(page.getByText(`Giao dịch ${code} sai cấu trúc`)).toBeVisible()
})

async function authenticateWithMockFixture(page: Page, username: string, roleOverride?: string) {
  await page.goto('/login')
  await page.evaluate(({ fixtureUsername, roleOverride }) => {
    const raw = window.localStorage.getItem('bankcore-web-usecases-v2')
    if (!raw) throw new Error('Mock fixture state was not initialized.')
    const state = JSON.parse(raw) as { users?: Array<Record<string, unknown>> }
    const user = state.users?.find((item) => item.username === fixtureUsername)
    if (!user) throw new Error(`Mock fixture user ${fixtureUsername} was not found.`)
    if (roleOverride) {
      user.role = roleOverride
      window.localStorage.setItem('bankcore-web-usecases-v2', JSON.stringify(state))
    }
    const session = {
      userId: user.userId,
      username: user.username,
      displayName: user.displayName,
      role: user.role,
      branchId: user.branchId,
      branchName: user.branchName,
      sessionVersion: user.sessionVersion,
    }
    window.sessionStorage.removeItem('bankcore-web-session-signed-out')
    window.sessionStorage.removeItem('bankcore-web-demo-session')
    window.localStorage.setItem('bankcore-web-demo-session', JSON.stringify(session))
  }, { fixtureUsername: username, roleOverride })
  await page.reload()
}

test('login form validates required credentials', async ({ page }) => {
  await page.goto('/login')
  await expect(page.locator('input[name="username"]')).toBeVisible()
  await expect(page.locator('input[name="password"]')).toBeVisible()
  await expect(page.locator('input[name="username"]')).toHaveAttribute('required', '')
  await expect(page.locator('input[name="password"]')).toHaveAttribute('required', '')
})

test('login verifies a synthetic credential and rejects an incorrect one', async ({ page }) => {
  await page.goto('/login')
  await page.evaluate(async () => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { users: Array<Record<string, unknown>> }
    const user = state.users.find((item) => item.username === 'admin3')!
    const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode('fixture-password-123'))
    user.passwordHash = [...new Uint8Array(digest)].map((item) => item.toString(16).padStart(2, '0')).join('')
    localStorage.setItem(key, JSON.stringify(state))
  })
  await page.reload()
  await page.locator('input[name="username"]').fill('admin3')
  await page.locator('input[name="password"]').fill('incorrect-fixture')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByText(/Tên đăng nhập hoặc mật khẩu chưa chính xác/)).toBeVisible()
  await page.locator('input[name="password"]').fill('fixture-password-123')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
})

test('frozen payment accounts can receive cash but cannot be withdrawn from', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const frozenId = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { accounts: Array<{ id: string; type: string; status: string }> }
    const account = state.accounts.find((item) => item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG')!
    account.status = 'PHONG_TOA'
    localStorage.setItem(key, JSON.stringify(state))
    return account.id
  })
  await page.reload()
  await page.getByRole('link', { name: 'Nạp tiền', exact: true }).click()
  await expect(page.getByRole('combobox', { name: 'Tài khoản', exact: true }).locator(`option[value="${frozenId}"]`)).toHaveCount(1)
  await page.getByRole('link', { name: 'Rút tiền', exact: true }).click()
  await expect(page.getByRole('combobox', { name: 'Tài khoản', exact: true }).locator(`option[value="${frozenId}"]`)).toHaveCount(0)
})

test('cash and transfer flows persist balances and history across reload', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const fixture = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      accounts: Array<{ id: string; number: string; type: string; status: string; balance: number }>
      transactions: unknown[]
    }
    const eligible = state.accounts.filter((item) => item.type === 'THANH_TOAN' && item.status === 'HOAT_DONG' && item.balance > 1000000)
    return { source: eligible[0].id, sourceBalance: eligible[0].balance, target: eligible[1].id, targetNumber: eligible[1].number, targetBalance: eligible[1].balance, count: state.transactions.length }
  })
  await page.getByRole('link', { name: 'Nạp tiền', exact: true }).click()
  await page.getByRole('combobox', { name: 'Tài khoản', exact: true }).selectOption(fixture.source)
  await page.getByLabel('Số tiền VND').fill('1000')
  await page.locator('form').getByRole('button').last().click()
  await expect(page.getByRole('dialog', { name: 'Xác nhận giao dịch' })).toBeVisible()
  await page.getByRole('button', { name: 'Hủy', exact: true }).click()
  await page.locator('form').getByRole('button').last().click()
  await page.getByRole('button', { name: 'Xác nhận giao dịch', exact: true }).click()
  await expect(page.getByText('Đã nạp tiền thành công')).toBeVisible()
  await expect(page.getByRole('region', { name: 'Biên nhận giao dịch' })).toBeVisible()
  await page.getByRole('link', { name: 'Rút tiền', exact: true }).click()
  await page.getByRole('combobox', { name: 'Tài khoản', exact: true }).selectOption(fixture.source)
  await page.getByLabel('Số tiền VND').fill('1000')
  await page.locator('form').getByRole('button').last().click()
  await page.getByRole('button', { name: 'Xác nhận giao dịch', exact: true }).click()
  await expect(page.getByText('Đã rút tiền thành công')).toBeVisible()
  await page.getByRole('link', { name: 'Chuyển khoản', exact: true }).click()
  await page.getByRole('combobox', { name: 'Tài khoản nguồn' }).selectOption(fixture.source)
  await page.getByLabel('Tài khoản nhận').fill(fixture.targetNumber)
  await page.getByLabel('Số tiền VND').fill('1000')
  await page.getByRole('button', { name: /Xác nhận chuyển/ }).click()
  await page.getByRole('button', { name: 'Xác nhận giao dịch', exact: true }).click()
  await expect(page.getByText('Đã chuyển khoản demo')).toBeVisible()
  await page.reload()
  const result = await page.evaluate(({ source, target }) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      accounts: Array<{ id: string; balance: number }>; transactions: unknown[]
    }
    return { source: state.accounts.find((item) => item.id === source)!.balance, target: state.accounts.find((item) => item.id === target)!.balance, count: state.transactions.length }
  }, fixture)
  expect(result).toEqual({ source: fixture.sourceBalance - 1000, target: fixture.targetBalance + 1000, count: fixture.count + 3 })
  await page.getByRole('link', { name: /Lịch sử giao dịch/ }).click()
  await expect(page.getByRole('heading', { name: 'Lịch sử giao dịch' })).toBeVisible()
})

test('incompatible stored data is preserved and login fails safely', async ({ page }) => {
  await page.goto('/login')
  const original = JSON.stringify({ version: 999, customers: [{ id: 'fixture-user-data' }] })
  await page.evaluate((value) => localStorage.setItem('bankcore-web-usecases-v2', value), original)
  await page.reload()
  await page.locator('input[name="username"]').fill('fixture-user')
  await page.locator('input[name="password"]').fill('fixture-input')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByText(/không tương thích và được giữ nguyên/)).toBeVisible()
  expect(await page.evaluate(() => localStorage.getItem('bankcore-web-usecases-v2'))).toBe(original)
})

test('revoked mock sessions are not revived by a reload', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await expect(page.getByRole('heading', { name: 'Xin chào, Kiểm toán viên Demo' })).toBeVisible()
  await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { users: Array<{ username: string; sessionVersion: number }> }
    state.users.find((user) => user.username === 'admin2')!.sessionVersion += 1
    localStorage.setItem(key, JSON.stringify(state))
  })
  await page.reload()
  await expect(page).toHaveURL(/\/login$/)
})

test('reconciliation limits balances and postings to the selected branch', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await expect(page.getByRole('heading', { name: 'Xin chào, Kiểm toán viên Demo' })).toBeVisible()
  const fixture = await page.evaluate(() => {
    type Posting = { accountId: string; side: string; amount: number }
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as {
      branches: Array<{ id: string }>; accounts: Array<{ id: string; branchId: string; balance: number }>
      internalAccounts: Array<{ id: string; branchId: string; balance: number }>
      transactions: Array<{ postings?: Posting[] }>
    }
    const branch = state.branches.find((item) => item.id !== 'BR-HQ' && state.accounts.some((account) => account.branchId === item.id))!
    const outside = state.accounts.find((account) => account.branchId !== branch.id)!
    outside.balance += 123
    localStorage.setItem(key, JSON.stringify(state))
    const scoped = [...state.accounts, ...state.internalAccounts].filter((item) => item.branchId === branch.id)
    const ids = new Set(scoped.map((item) => item.id))
    const postings = state.transactions.flatMap((item) => item.postings ?? []).filter((item) => ids.has(item.accountId))
    return { branchId: branch.id, balance: scoped.reduce((sum, item) => sum + item.balance, 0),
      debit: postings.filter((item) => item.side === 'NO').reduce((sum, item) => sum + item.amount, 0),
      credit: postings.filter((item) => item.side === 'CO').reduce((sum, item) => sum + item.amount, 0) }
  })
  await page.reload()
  await page.getByRole('link', { name: 'Đối soát', exact: true }).click()
  await page.getByLabel('Phạm vi').selectOption(fixture.branchId)
  await page.getByRole('button', { name: 'Chạy kiểm tra chỉ đọc' }).click()
  await expect(page.getByText(new RegExp(`Nợ ${fixture.debit.toLocaleString('vi-VN')} · Có ${fixture.credit.toLocaleString('vi-VN')} · Số dư ${fixture.balance.toLocaleString('vi-VN')} VND`))).toBeVisible()
  await expect(page.getByText(/lệch sổ cái/)).toHaveCount(0)
})

test('mobile navigation and customer search remain usable', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('button', { name: 'Mở điều hướng' }).click()
  await page.getByRole('link', { name: 'Khách hàng', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Khách hàng', exact: true })).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('Demo')
  await expect(page.getByText(/Khách hàng Demo \d+/).first()).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true)
  await page.locator('button.profile-trigger').click()
  await page.getByRole('button', { name: 'Đăng xuất' }).click()
  await expect(page).toHaveURL(/\/login$/)
})

test('customer edit preserves identity and updates the selected record', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
  const customer = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      customers: Array<{ id: string; fullName: string; nationalId: string; birthDate: string; email: string; address: string }>
    }
    return state.customers[0]
  })
  await page.getByRole('link', { name: 'Khách hàng', exact: true }).click()
  const row = page.getByRole('row').filter({ hasText: customer.id })
  await row.getByRole('button', { name: 'Chi tiết' }).click()
  await page.getByRole('button', { name: 'Sửa hồ sơ khách hàng' }).click()
  const form = page.locator('form').filter({ has: page.getByRole('button', { name: 'Lưu cập nhật hồ sơ' }) })
  await form.getByLabel('Họ tên').fill('Khách hàng cập nhật kiểm thử')
  await form.getByLabel('CCCD 12 số').fill(customer.nationalId)
  await form.getByLabel('Ngày sinh').fill(customer.birthDate)
  await form.getByRole('textbox', { name: 'Email', exact: true }).fill(customer.email)
  await form.getByLabel('Địa chỉ').fill(customer.address)
  page.once('dialog', (dialog) => dialog.accept())
  await form.getByRole('button', { name: 'Lưu cập nhật hồ sơ' }).click()
  await expect(page.getByText('Đã cập nhật hồ sơ')).toBeVisible()
  await page.reload()
  await expect(page.getByRole('cell', { name: 'Khách hàng cập nhật kiểm thử' })).toBeVisible()
  const preserved = await page.evaluate((id) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { customers: Array<{ id: string; nationalId: string }> }
    return state.customers.find((item) => item.id === id)?.nationalId
  }, customer.id)
  expect(preserved).toBe(customer.nationalId)
})

test('end-of-day posts interest to the selected business date and saves snapshots', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin', 'QUAN_TRI_VIEN')
  await expect(page.getByRole('heading', { name: 'Xin chào, Quản trị viên Demo' })).toBeVisible()
  const date = await page.evaluate(() => JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!).activityStartDate as string)
  await page.getByRole('link', { name: 'Chốt sổ EOD', exact: true }).click()
  await page.getByLabel('Ngày nghiệp vụ đã kết thúc').fill(date)
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: /Chạy EOD/ }).click()
  await expect(page.getByRole('cell', { name: 'Hoàn tất' })).toBeVisible()
  const result = await page.evaluate((date) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      transactions: Array<{ type: string; postedDate: string; description: string }>
      dailySnapshots: Array<{ date: string }>
    }
    return { interest: state.transactions.filter((item) => item.type === 'TINH_LAI' && item.description.includes(date)).map((item) => item.postedDate),
      snapshots: state.dailySnapshots.filter((item) => item.date === date).length }
  }, date)
  expect(result.interest.length).toBeGreaterThan(0)
  expect(result.interest.every((item) => item === date)).toBe(true)
  expect(result.snapshots).toBeGreaterThan(0)
})

test('end-of-day accepts a zero interest rate without posting interest', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin', 'QUAN_TRI_VIEN')
  await expect(page.getByRole('heading', { name: 'Xin chào, Quản trị viên Demo' })).toBeVisible()
  const date = await page.evaluate(() => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { accounts: Array<{ id: string; annualRate?: number }>; activityStartDate: string }
    state.accounts.find((item) => item.id === 'TK-1009')!.annualRate = 0
    localStorage.setItem(key, JSON.stringify(state))
    return state.activityStartDate
  })
  await page.reload()
  await page.getByRole('link', { name: 'Chốt sổ EOD', exact: true }).click()
  await page.getByLabel('Ngày nghiệp vụ đã kết thúc').fill(date)
  page.once('dialog', (dialog) => dialog.accept())
  await page.getByRole('button', { name: /Chạy EOD/ }).click()
  await expect(page.getByRole('cell', { name: 'Hoàn tất' })).toBeVisible()
  const posted = await page.evaluate((date) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      transactions: Array<{ type: string; targetAccountId: string; postedDate: string }>
    }
    return state.transactions.some((item) => item.type === 'TINH_LAI' && item.targetAccountId === 'TK-1009' && item.postedDate === date)
  }, date)
  expect(posted).toBe(false)
})

test('auditor can inspect audit details and admin can view user status', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await page.getByRole('link', { name: 'Nhật ký kiểm toán', exact: true }).click()
  await page.getByRole('button', { name: 'Xem chi tiết' }).first().click()
  await expect(page.getByRole('region', { name: 'Chi tiết bản ghi kiểm toán' })).toBeVisible()
  await page.getByRole('button', { name: 'Đóng', exact: true }).click()
  await page.getByLabel('Từ ngày').fill('2099-01-01')
  await expect(page.getByText('Không có bản ghi kiểm toán')).toBeVisible()
  await page.getByLabel('Từ ngày').fill('')
  await expect(page.getByRole('button', { name: 'Xem chi tiết' }).first()).toBeVisible()
  await page.locator('button.profile-trigger').click()
  await page.getByRole('button', { name: 'Đăng xuất' }).click()
  await authenticateWithMockFixture(page, 'admin')
  await page.getByRole('link', { name: 'Người dùng', exact: true }).click()
  await expect(page.getByRole('cell', { name: 'Hoạt động', exact: true }).first()).toBeVisible()
})

test('account open, freeze, unfreeze and close work on an isolated mock account', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('link', { name: 'Tài khoản', exact: true }).click()
  const form = page.locator('form').filter({ has: page.getByRole('heading', { name: 'Mở tài khoản demo' }) })
  const customer = await form.getByRole('combobox', { name: 'Khách hàng' }).locator('option').nth(1).getAttribute('value')
  const before = await page.evaluate(() => JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!).accounts.length as number)
  await form.getByRole('combobox', { name: 'Khách hàng' }).selectOption(customer!)
  page.once('dialog', (dialog) => dialog.accept())
  await form.getByRole('button', { name: /Mở tài khoản/ }).click()
  await expect(page.getByText('Tài khoản demo đã mở')).toBeVisible()
  const created = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { accounts: Array<{ id: string }> }
    return state.accounts[0].id
  })
  expect(await page.evaluate(() => JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!).accounts.length)).toBe(before + 1)
  await page.getByRole('textbox', { name: 'Tìm tài khoản' }).fill(created)
  const row = page.getByRole('row').filter({ hasText: created })
  await page.getByLabel('Lý do phong tỏa / mở phong tỏa').fill('Kiểm thử')
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Phong tỏa', exact: true }).click()
  await expect(row.getByRole('cell', { name: 'Phong tỏa', exact: true })).toBeVisible()
  await page.getByLabel('Lý do phong tỏa / mở phong tỏa').fill('Kiểm thử mở lại')
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Mở phong tỏa' }).click()
  await expect(row.getByRole('cell', { name: 'Hoạt động', exact: true })).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Tất toán tiền mặt' }).click()
  await expect(row.getByRole('cell', { name: 'Đã đóng', exact: true })).toBeVisible()
})

test('closing a mock account by transfer moves its balance to the same owner', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('link', { name: 'Tài khoản', exact: true }).click()
  const form = page.locator('form').filter({ has: page.getByRole('heading', { name: 'Mở tài khoản demo' }) })
  await expect(form.getByRole('combobox', { name: 'Khách hàng' }).locator('option').nth(1)).toBeAttached()
  const choices = await form.getByRole('combobox', { name: 'Khách hàng' }).locator('option').evaluateAll((options) =>
    options.map((option) => (option as HTMLOptionElement).value).filter(Boolean))
  const target = await page.evaluate((choices) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as {
      accounts: Array<{ id: string; number: string; customerId: string; type: string; status: string; balance: number }>
    }
    return state.accounts.find((account) => choices.includes(account.customerId) && account.type === 'THANH_TOAN' && account.status === 'HOAT_DONG')!
  }, choices)
  await form.getByRole('combobox', { name: 'Khách hàng' }).selectOption(target.customerId)
  await form.getByLabel('Tiền gửi ban đầu (VND)').fill('1000')
  page.once('dialog', (dialog) => dialog.accept())
  await form.getByRole('button', { name: /Mở tài khoản/ }).click()
  await expect(page.getByText('Tài khoản demo đã mở')).toBeVisible()
  const source = await page.evaluate(() => JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!).accounts[0].id as string)
  await page.getByRole('textbox', { name: 'Tìm tài khoản' }).fill(source)
  await page.getByLabel('Tài khoản thanh toán nhận tất toán (số tài khoản hoặc mã)').fill(target.number)
  page.once('dialog', (dialog) => dialog.accept())
  const row = page.getByRole('row').filter({ hasText: source })
  await row.getByRole('button', { name: 'Tất toán chuyển khoản' }).click()
  await expect(row.getByRole('cell', { name: 'Đã đóng' })).toBeVisible()
  const balances = await page.evaluate(({ source, targetId }) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { accounts: Array<{ id: string; balance: number }> }
    return [state.accounts.find((item) => item.id === source)!.balance, state.accounts.find((item) => item.id === targetId)!.balance]
  }, { source, targetId: target.id })
  expect(balances).toEqual([0, target.balance + 1000])
  await page.reload()
  await page.getByRole('textbox', { name: 'Tìm tài khoản' }).fill(source)
  await expect(page.getByRole('row').filter({ hasText: source }).getByRole('cell', { name: 'Đã đóng' })).toBeVisible()
})

for (const [username, displayName, menu] of [
  ['admin', 'Quản trị viên Demo', 'Người dùng'],
  ['admin2', 'Kiểm toán viên Demo', 'Nhật ký kiểm toán'],
  ['admin3', 'Giao dịch viên Demo', 'Khách hàng'],
] as const) {
  test(`${username} sees the intended role menu`, async ({ page }) => {
    await authenticateWithMockFixture(page, username)
    await expect(page.getByRole('heading', { name: `Xin chào, ${displayName}` })).toBeVisible()
    await expect(page.getByRole('link', { name: menu, exact: true })).toBeVisible()
    await page.getByRole('button', { name: 'Trợ giúp & hướng dẫn' }).click()
    const help = page.getByRole('dialog', { name: 'Trợ giúp & hướng dẫn' })
    await expect(help).toBeVisible()
    await expect(help.getByRole('link', { name: /Quản lý khách hàng/ })).toHaveCount(username === 'admin3' ? 1 : 0)
    await expect(help.getByRole('link', { name: /Báo cáo/ })).toHaveCount(username === 'admin2' ? 1 : 0)
    await help.getByRole('button', { name: 'Đóng' }).click()
    await page.reload()
    await expect(page.getByRole('heading', { name: `Xin chào, ${displayName}` })).toBeVisible()
    await page.locator('button.profile-trigger').click()
    await page.getByRole('button', { name: 'Đăng xuất' }).click()
    await expect(page).toHaveURL(/\/login$/)
    await authenticateWithMockFixture(page, username)
    await expect(page.getByRole('link', { name: menu, exact: true })).toBeVisible()
  })
}

test('role route prevents direct navigation to a role-incompatible screen', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await page.goto('/customers')
  await expect(page).toHaveURL(/\/dashboard$/)
  await expect(page.getByRole('link', { name: 'Báo cáo', exact: true })).toBeVisible()
  await expect(page.getByRole('link', { name: 'Khách hàng', exact: true })).toHaveCount(0)
})

test('report filters follow the selected report and display Vietnamese labels', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await page.getByRole('link', { name: 'Báo cáo', exact: true }).click()
  await expect(page.getByRole('heading', { name: 'Trung tâm báo cáo' })).toBeVisible()
  const report = page.getByLabel('Báo cáo', { exact: true })
  await report.selectOption('accounts')
  await page.getByLabel('Loại', { exact: true }).selectOption('THANH_TOAN')
  await page.getByLabel('Trạng thái', { exact: true }).selectOption('HOAT_DONG')
  await page.getByRole('button', { name: 'Tìm kiếm báo cáo' }).click()
  await expect(page.getByRole('cell', { name: 'Hoạt động', exact: true }).first()).toBeVisible()
  await report.selectOption('transactions')
  await expect(page.getByLabel('Loại', { exact: true })).toHaveValue('ALL')
  await expect(page.getByLabel('Trạng thái', { exact: true }).locator('option', { hasText: 'Hoạt động' })).toHaveCount(0)
  await page.getByRole('button', { name: 'Tìm kiếm báo cáo' }).click()
  await expect(page.getByRole('heading', { name: 'Lịch sử giao dịch', exact: true })).toBeVisible()
  await report.selectOption('account-statement')
  await page.getByLabel('Tìm tài khoản sao kê').fill('KhongCoTaiKhoanNay')
  await expect(page.getByText('Không tìm thấy tài khoản phù hợp.')).toBeVisible()
  await page.getByLabel('Tìm tài khoản sao kê').fill('')
  await expect(page.getByLabel('Tài khoản', { exact: true }).locator('option').nth(1)).toBeAttached()
})

test('customer search, form validation and pagination work with isolated demo data', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('link', { name: 'Khách hàng', exact: true }).click()
  await expect(page.getByText('Khách hàng Demo 01')).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('Demo')
  await expect(page.getByText('Khách hàng Demo 01')).toBeVisible()
  await expect(page.getByText('Khách hàng Demo 02')).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('Demo 02')
  await expect(page.getByText('Khách hàng Demo 02')).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('KH-0002')
  await expect(page.getByText('Khách hàng Demo 02')).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('Khong co ban ghi')
  await expect(page.getByText('Không tìm thấy khách hàng')).toBeVisible()
  await page.getByLabel('Tìm tên, mã khách hàng, CCCD hoặc số tài khoản').fill('')

  const form = page.locator('form.panel.form-grid')
  const save = form.getByRole('button', { name: 'Lưu hồ sơ demo' })
  await save.click()
  await expect(form.locator('input[required]:invalid')).toHaveCount(5)

  for (let index = 1; index <= 3; index += 1) {
    await form.getByLabel('Họ tên').fill(`Khách hàng kiểm thử ${index}`)
    await form.getByLabel('CCCD 12 số').fill(`99000000000${index}`)
    await form.getByLabel('Ngày sinh').fill('1990-01-01')
    await form.getByLabel('Điện thoại 10 số').fill(`090000000${index}`)
    await form.getByLabel('Email').fill(`test${index}@example.invalid`)
    await form.getByLabel('Địa chỉ').fill('Địa chỉ kiểm thử')
    if (index === 1) {
      await form.getByLabel('Tạo thông tin đăng nhập ứng dụng').check()
      await form.getByLabel('Tên đăng nhập').fill('fixture-customer-login')
    }
    page.once('dialog', (dialog) => dialog.accept())
    await save.click()
    await expect(page.getByRole('cell', { name: `Khách hàng kiểm thử ${index}`, exact: true })).toBeVisible()
    if (index === 1) {
      await expect(page.getByText('Thông tin đăng nhập dùng một lần:')).toBeVisible()
      expect(await page.evaluate(() => Object.values(JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!).customerLoginHashes as Record<string, { username: string; passwordHash: string }>)
        .some((item) => item.username === 'fixture-customer-login' && /^[a-f0-9]{64}$/.test(item.passwordHash)))).toBe(true)
      await page.getByRole('button', { name: 'Đã ghi nhận' }).click()
      await form.getByLabel('Tạo thông tin đăng nhập ứng dụng').uncheck()
    }
  }

  await expect(page.locator('.pagination')).toContainText('11 kết quả')
  await page.getByRole('button', { name: 'Trang sau' }).click()
  await expect(page.getByRole('cell', { name: 'Khách hàng Demo 08', exact: true })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('cell', { name: 'Khách hàng kiểm thử 1', exact: true })).toBeVisible()
  await expect(page.getByRole('cell', { name: 'Khách hàng kiểm thử 3', exact: true })).toBeVisible()
})

test('password change rejects reuse and invalidates the previous mock session', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  const oldSession = await page.evaluate(() => localStorage.getItem('bankcore-web-demo-session'))
  await page.evaluate(async () => {
    const key = 'bankcore-web-usecases-v2'
    const state = JSON.parse(localStorage.getItem(key)!) as { users: Array<{ username: string; passwordHash: string }> }
    const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode('fixture-old-123'))
    state.users.find((user) => user.username === 'admin3')!.passwordHash = [...new Uint8Array(digest)].map((part) => part.toString(16).padStart(2, '0')).join('')
    localStorage.setItem(key, JSON.stringify(state))
  })
  await page.goto('/password')
  await page.getByLabel('Mật khẩu hiện tại').fill('fixture-old-123')
  await page.getByLabel('Mật khẩu mới', { exact: true }).fill('fixture-old-123')
  await page.getByLabel('Nhập lại mật khẩu mới').fill('fixture-old-123')
  await page.getByRole('button', { name: 'Đổi mật khẩu' }).click()
  await expect(page.getByRole('alert')).toContainText('phải khác')
  await page.getByLabel('Mật khẩu mới', { exact: true }).fill('fixture-new-456')
  await page.getByLabel('Nhập lại mật khẩu mới').fill('fixture-new-456')
  await page.getByRole('button', { name: 'Đổi mật khẩu' }).click()
  await expect(page.getByText('Đã đổi mật khẩu')).toBeVisible()
  await page.evaluate((previous) => localStorage.setItem('bankcore-web-demo-session', previous!), oldSession)
  await page.reload()
  await expect(page).toHaveURL(/\/login$/)
  await page.locator('input[name="username"]').fill('admin3')
  await page.locator('input[name="password"]').fill('fixture-new-456')
  await page.getByRole('button', { name: 'Đăng nhập' }).click()
  await expect(page.getByRole('heading', { name: 'Xin chào, Giao dịch viên Demo' })).toBeVisible()
})

test('transaction detail and reversal preserve the original mock record', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin3')
  await page.getByRole('link', { name: 'Nạp tiền', exact: true }).click()
  await page.getByRole('combobox', { name: 'Tài khoản', exact: true }).selectOption({ index: 1 })
  await page.getByLabel('Số tiền VND').fill('1000')
  await page.getByRole('button', { name: 'Xác nhận nạp' }).click()
  await page.getByRole('button', { name: 'Xác nhận giao dịch', exact: true }).click()
  await expect(page.getByRole('region', { name: 'Biên nhận giao dịch' })).toBeVisible()
  const code = await page.evaluate(() => (JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { transactions: Array<{ code: string }> }).transactions[0].code)
  await page.getByRole('link', { name: /Lịch sử giao dịch/ }).click()
  await page.getByPlaceholder('Tìm giao dịch…').fill(code)
  const row = page.getByRole('row').filter({ hasText: code })
  await row.getByRole('button', { name: 'Xem chi tiết' }).click()
  await expect(page.getByRole('dialog', { name: 'Chi tiết giao dịch' })).toContainText(code)
  await page.getByRole('button', { name: 'Đóng', exact: true }).click()
  await page.getByLabel('Lý do hoàn tác').fill('Kiểm thử hoàn tác')
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Hoàn tác', exact: true }).click()
  await expect(row).toContainText('Đã hoàn tác')
  expect(await page.evaluate((originalCode) => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { transactions: Array<{ id: string; code: string; reversalOf?: string }> }
    const original = state.transactions.find((item) => item.code === originalCode)!
    return state.transactions.some((item) => item.reversalOf === original.id)
  }, code)).toBe(true)
})

test('all twelve mock reports return a result or an explicit empty state', async ({ page }) => {
  test.setTimeout(90_000)
  await authenticateWithMockFixture(page, 'admin2')
  await page.getByRole('link', { name: 'Báo cáo', exact: true }).click()
  const picker = page.getByLabel('Báo cáo', { exact: true })
  await expect(picker.locator('option')).toHaveCount(12)
  const options = await picker.locator('option').evaluateAll((items) => items.map((item) => ({
    value: (item as HTMLOptionElement).value, title: item.textContent!.replace(/^\d+ · /, ''),
  })))
  expect(options).toHaveLength(12)
  for (const option of options) {
    await picker.selectOption(option.value)
    if (option.value === 'account-statement') {
      const account = page.getByLabel('Tài khoản', { exact: true })
      await expect(account.locator('option').nth(1)).toBeAttached()
      await account.selectOption({ index: 1 })
    }
    await page.getByRole('button', { name: 'Tìm kiếm báo cáo' }).click()
    await expect(page.locator('.report-result-panel h2')).toHaveText(option.title)
    await expect(page.locator('.report-result-panel')).toContainText(/bản ghi phù hợp/)
    await expect(page.locator('.report-result-panel').getByRole('alert')).toHaveCount(0)
  }
})

test('mock report exports the displayed page as CSV', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin2')
  await page.getByRole('link', { name: 'Báo cáo', exact: true }).click()
  await page.getByLabel('Báo cáo', { exact: true }).selectOption('accounts')
  await page.getByRole('button', { name: 'Tìm kiếm báo cáo' }).click()
  const exportButton = page.getByRole('button', { name: 'Xuất CSV trang này' })
  await expect(exportButton).toBeEnabled()
  const pending = page.waitForEvent('download')
  await exportButton.click()
  const download = await pending
  expect(download.suggestedFilename()).toMatch(/^bank-core-accounts-trang-\d+\.csv$/)
  const path = await download.path()
  expect(path).toBeTruthy()
  const csv = await readFile(path!, 'utf8')
  expect(csv).toContain('Số tài khoản')
  expect(csv.split('\r\n').length).toBeGreaterThan(1)
})

test('repeated incorrect mock logins lock the account', async ({ page }) => {
  await page.goto('/login')
  await page.locator('input[name="username"]').fill('admin3')
  for (let attempt = 0; attempt < 5; attempt += 1) {
    await page.locator('input[name="password"]').fill('incorrect-test-input')
    await page.getByRole('button', { name: 'Đăng nhập' }).click()
    await expect(page.getByRole('button', { name: 'Đăng nhập' })).toBeEnabled()
  }
  await expect(page.getByText(/Tài khoản bị khóa 15 phút/)).toBeVisible()
  const locked = await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { users: Array<{ username: string; lockedUntil: string | null }> }
    return Boolean(state.users.find((user) => user.username === 'admin3')?.lockedUntil)
  })
  expect(locked).toBe(true)
})

test('admin creates, filters, changes role and locks an isolated mock user', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin')
  await page.getByRole('link', { name: 'Người dùng', exact: true }).click()
  const form = page.locator('form').filter({ has: page.getByRole('heading', { name: 'Tạo nhân viên' }) })
  await form.getByLabel('Mã nhân viên').fill('NV-TEST-001')
  await form.getByLabel('Họ và tên').fill('Nhân viên kiểm thử')
  await form.getByLabel('Tên đăng nhập').fill('fixture-employee')
  page.once('dialog', (dialog) => dialog.accept())
  await form.getByRole('button', { name: 'Tạo và sinh mật khẩu tạm' }).click()
  await expect(page.getByText('Mật khẩu tạm (hiển thị một lần):')).toBeVisible()
  expect(await page.evaluate(() => {
    const state = JSON.parse(localStorage.getItem('bankcore-web-usecases-v2')!) as { users: Array<{ userId: string }> }
    return new Set(state.users.map((user) => user.userId)).size === state.users.length
  })).toBe(true)
  await page.getByLabel('Tìm nhân viên').fill('fixture-employee')
  const row = page.getByRole('row').filter({ hasText: 'fixture-employee' })
  await expect(row).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('combobox').selectOption('KIEM_TOAN_VIEN')
  await expect(row.getByRole('combobox')).toHaveValue('KIEM_TOAN_VIEN')
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Khóa', exact: true }).click()
  await expect(row.getByRole('cell', { name: 'Đã khóa' })).toBeVisible()
  page.once('dialog', (dialog) => dialog.accept())
  await row.getByRole('button', { name: 'Mở khóa' }).click()
  await expect(row.getByRole('cell', { name: 'Hoạt động' })).toBeVisible()
  await page.reload()
  await page.getByLabel('Tìm nhân viên').fill('fixture-employee')
  await expect(page.getByRole('row').filter({ hasText: 'fixture-employee' }).getByRole('combobox')).toHaveValue('KIEM_TOAN_VIEN')
})

test('admin saves limits and adds a new mock interest rate', async ({ page }) => {
  await authenticateWithMockFixture(page, 'admin', 'QUAN_TRI_VIEN')
  await page.getByRole('link', { name: 'Cấu hình', exact: true }).click()
  const payment = page.locator('.account-type-config-grid').filter({ has: page.getByRole('heading', { name: /Thanh toán/i }) })
  await payment.getByLabel('Phí chuyển tiền').fill('2500')
  page.once('dialog', (dialog) => dialog.accept())
  await payment.getByRole('button', { name: 'Lưu hạn mức và phí' }).click()
  await expect(page.getByText('Đã cập nhật cấu hình demo')).toBeVisible()
  const rate = page.locator('form').filter({ has: page.getByRole('heading', { name: /Thêm lãi suất/ }) })
  await rate.getByLabel('Lãi suất %/năm').fill('5.25')
  await rate.getByLabel('Ngày hiệu lực').fill('2099-01-01')
  page.once('dialog', (dialog) => dialog.accept())
  await rate.getByRole('button', { name: 'Thêm biểu mới' }).click()
  await expect(page.getByRole('cell', { name: '5.25%' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('cell', { name: '5.25%' })).toBeVisible()
  await expect(payment.getByLabel('Phí chuyển tiền')).toHaveValue('2.500')
})
