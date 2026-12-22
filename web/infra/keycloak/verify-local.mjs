import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'

// Uses only locally provisioned development identities. Never prints credentials or tokens.
const require = createRequire(new URL('../../web/package.json', import.meta.url))
const { chromium } = require('@playwright/test')
const users = JSON.parse(await readFile(new URL('./local/users.json', import.meta.url), 'utf8'))
const web = 'http://127.0.0.1:5173'
const localStack = JSON.parse(await readFile(new URL('./local-stack.json', import.meta.url), 'utf8'))
const port = Number(process.env.BANKCORE_LOCAL_BACKEND_PORT ?? localStack.backendPort)
if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid local backend port.')
const api = `http://127.0.0.1:${port}/api/v1/read-only`
const approvedE2e = process.argv.includes('--approved-e2e')
const reportFields = {
  customers: ['khId'], 'customers-by-branch': ['cnId', 'soKhachHang'],
  transactions: ['gdId'], 'transactions-by-type': ['soGiaoDich'],
  'transactions-by-status': ['soGiaoDich'], 'account-statement': ['gdId'],
  'end-of-day-balances': ['tkId'], 'transactions-by-day': ['cnId', 'soGiaoDich'],
  'transactions-by-branch': ['cnId', 'soGiaoDich'],
}
class ScopeBlocked extends Error {}
class EmptyReport extends Error {}
const check = (condition) => { if (!condition) throw new Error('Verification failed') }
let stage = 'browser startup'
let browser
try {
  browser = await chromium.launch({ channel: 'chrome', headless: true })
  const selected = users.filter(user => !approvedE2e || user.role === 'KIEM_TOAN_VIEN')
  check(selected.length === (approvedE2e ? 1 : 4))
  for (const user of selected) {
    stage = 'OIDC login'
    const context = await browser.newContext()
    try {
      const page = await context.newPage()
      let identityStatus, sessionResponse
      page.on('response', response => {
        if (response.url() === api + '/identity') identityStatus = response.status()
        if (response.url() === api + '/session') sessionResponse = response
      })
      stage = 'open Web'
      await page.goto(web + '/read-only')
      stage = 'start authorization'
      await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).click()
      stage = 'Keycloak login form'
      await page.locator('#username').fill(user.username)
      await page.locator('#password').fill(user.password)
      stage = 'submit Keycloak login'
      await page.locator('#kc-login').click()
      stage = 'OIDC callback and scope denial'
      if (approvedE2e) {
        stage = 'approved report session'
        await page.getByText(/Phiên báo cáo đã được Backend xác minh|Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu/).waitFor({ timeout: 30000 })
        check(identityStatus === 200)
        if (await page.getByText('Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu.').isVisible()) {
          await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
          await page.waitForURL(url => url.origin === web && url.pathname === '/read-only', { timeout: 30000 })
          throw new ScopeBlocked()
        }
        stage = 'live Oracle report'
        check(sessionResponse?.status() === 200)
        const session = await sessionResponse.json()
        check(Array.isArray(session.reports) && session.reports.length > 0
          && session.reports.every(id => Object.hasOwn(reportFields, id)))
        let incomplete = false, permittedAccount
        // An account-statement input can come only from an already authorized Oracle response.
        const reports = [...session.reports].sort((a, b) => Number(b === 'end-of-day-balances') - Number(a === 'end-of-day-balances'))
        for (const reportId of reports) {
          if (reportId === 'account-statement' && !permittedAccount) {
            console.log(reportId + ': NOT_TESTED (no authorized account ID available).')
            incomplete = true; continue
          }
          await page.getByLabel('Báo cáo', { exact: true }).selectOption(reportId)
          if (reportId === 'account-statement') await page.getByLabel('Mã tài khoản').fill(permittedAccount)
          const responsePromise = page.waitForResponse(response =>
            response.url().startsWith(api + '/reports/' + reportId + '?') && response.request().method() === 'GET')
          await page.getByRole('button', { name: 'Tải báo cáo' }).click()
          const response = await responsePromise
          check(response.status() === 200)
          const report = await response.json()
          check(report.reportId === reportId && report.source === 'ORACLE_REAL'
            && report.status === 'QUERY_SUCCEEDED' && Array.isArray(report.rows))
          await page.getByText('ORACLE REAL', { exact: false }).waitFor()
          if (!report.rows.length) {
            await page.getByText('Không có dữ liệu phù hợp trong phạm vi được cấp.').waitFor()
            console.log(reportId + ': QUERY_PASS, NO_DATA (rendered empty state).')
            incomplete = true; continue
          }
          if (reportId === 'end-of-day-balances') {
            const id = report.rows.find(row => typeof row.tkId === 'string' && /^[1-9]\d{0,9}$/.test(row.tkId))?.tkId
            if (id) permittedAccount = id
          }
          check(await page.locator('tbody tr').count() === report.rows.length)
          for (let i = 0; i < report.rows.length; i++) {
            const row = report.rows[i], text = await page.locator('tbody tr').nth(i).innerText()
            for (const field of reportFields[reportId]) check(row[field] != null && text.includes(String(row[field])))
            if (reportId === 'transactions-by-day' && row.ngayHachToan) check(text.includes(String(row.ngayHachToan)))
          }
          console.log(reportId + ': ORACLE_API_AND_WEB_PASS, rows=' + report.rows.length)
        }
        await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
        await page.waitForURL(url => url.origin === web && url.pathname === '/read-only', { timeout: 30000 })
        if (incomplete) throw new EmptyReport()
        console.log('Approved Oracle API and Dashboard record display PASS (no row values logged).')
        continue
      }
      await page.getByText('Chưa có quyền truy cập báo cáo trong phạm vi yêu cầu.').waitFor({ timeout: 30000 })
      stage = 'verified identity response'
      check(identityStatus === 200)
      stage = 'role and scope enforcement'
      const token = await page.evaluate(() => {
        const key = Object.keys(sessionStorage).find(item => item.startsWith('oidc.user:'))
        return key ? JSON.parse(sessionStorage.getItem(key)).access_token : null
      })
      check(typeof token === 'string' && token.length > 0)
      const headers = { Authorization: 'Bearer ' + token }
      const identity = await context.request.get(api + '/identity', { headers })
      check(identity.status() === 200)
      const body = await identity.json()
      check(typeof body.subject === 'string' && body.roles.includes(user.role))
      // Claims are inspected only after the real Backend has verified the token.
      const claims = JSON.parse(Buffer.from(token.split('.')[1], 'base64url').toString('utf8'))
      check(claims.sub === body.subject && claims.preferred_username === user.username
        && Array.isArray(claims.bank_roles) && claims.bank_roles.includes(user.role))
      check((await context.request.get(api + '/session', { headers })).status() === 403)
      for (const report of ['transactions-by-day', 'transactions-by-branch']) {
        check((await context.request.get(api + '/reports/' + report, { headers })).status() === 403)
      }
      check((await context.request.get(api + '/identity')).status() === 401)
      stage = 'provider logout'
      await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
      await page.waitForURL(url => url.origin === web && url.pathname === '/read-only', { timeout: 30000 })
      await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).waitFor()
      console.log(user.role + ': local login, verified subject/username/roles, scope denial, logout PASS'
        + ' (ND_ID claim=' + Object.hasOwn(claims, 'nd_id') + ', CN_ID claim=' + Object.hasOwn(claims, 'cn_id') + ')')
    } finally { await context.close() }
  }
} catch (failure) {
  if (failure instanceof ScopeBlocked) {
    console.error('BLOCKED: authenticated user has no approved report scope.')
    process.exitCode = 2
  } else if (failure instanceof EmptyReport) {
    console.error('INCOMPLETE: at least one authorized report had no rows or required input; populated E2E is not verified.')
    process.exitCode = 2
  } else {
    console.error('Local verification FAIL at ' + stage + '. No credentials or tokens were logged.')
    process.exitCode = 1
  }
} finally { await browser?.close() }
