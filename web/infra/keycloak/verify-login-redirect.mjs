import { readFile } from 'node:fs/promises'
import { createRequire } from 'node:module'

// Local verification only. Credentials, codes and tokens are never printed.
const require = createRequire(new URL('../../web/package.json', import.meta.url))
const { chromium } = require('@playwright/test')
const users = JSON.parse(await readFile(new URL('./local/users.json', import.meta.url), 'utf8'))
const user = users.find((item) => item.role === 'KIEM_TOAN_VIEN')
const web = 'http://127.0.0.1:5173'
const localStack = JSON.parse(await readFile(new URL('./local-stack.json', import.meta.url), 'utf8'))
const port = Number(process.env.BANKCORE_LOCAL_BACKEND_PORT ?? localStack.backendPort)
if (!user || !Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid local test configuration.')
const api = `http://127.0.0.1:${port}/api/v1/read-only`
const check = (condition) => { if (!condition) throw new Error('Verification failed') }
const corrupt = (token) => {
  const parts = token.split('.')
  check(parts.length === 3 && parts[2].length > 1)
  parts[2] = (parts[2][0] === 'A' ? 'B' : 'A') + parts[2].slice(1)
  return parts.join('.')
}
async function login(page) {
  await page.goto(web)
  await page.waitForURL((url) => url.origin === web && url.pathname === '/read-only')
  await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).click()
  await page.locator('#username').fill(user.username)
  await page.locator('#password').fill(user.password)
  await page.locator('#kc-login').click()
}

const browser = await chromium.launch({ channel: 'chrome', headless: true })
let failures = 0
try {
  for (const scenario of ['login-refresh-logout', 'wrong-state', 'invalid-id-token', 'invalid-access-token', 'session-expiry']) {
    const context = await browser.newContext()
    try {
      const page = await context.newPage()
      const identityStatuses = []
      let exchanges = 0
      let modified = false
      let authorizationValidated = false
      page.on('request', (request) => {
        const url = new URL(request.url())
        if (url.pathname.endsWith('/protocol/openid-connect/auth')) {
          authorizationValidated = url.searchParams.get('response_type') === 'code'
            && url.searchParams.get('code_challenge_method') === 'S256'
            && !!url.searchParams.get('code_challenge') && !!url.searchParams.get('state')
            && !!url.searchParams.get('nonce') && url.searchParams.get('redirect_uri') === `${web}/read-only/callback`
        }
      })
      page.on('response', (response) => {
        if (response.url() === `${api}/identity`) identityStatuses.push(response.status())
      })
      await page.route('**/protocol/openid-connect/token', async (route) => {
        if (route.request().method() !== 'POST') { await route.continue(); return }
        exchanges++
        if (scenario !== 'invalid-id-token' && scenario !== 'invalid-access-token') { await route.continue(); return }
        const response = await route.fetch()
        const body = await response.json()
        const field = scenario === 'invalid-id-token' ? 'id_token' : 'access_token'
        body[field] = corrupt(body[field])
        modified = true
        await route.fulfill({ response, json: body })
      })
      if (scenario === 'wrong-state') {
        // Redirect targets are not reliably intercepted after a browser redirect.
        // Modify only the callback Location returned by the actual login POST.
        await page.route('**/login-actions/authenticate?**', async (route) => {
          if (route.request().method() !== 'POST') { await route.continue(); return }
          const response = await route.fetch({ maxRedirects: 0 })
          const location = response.headers().location
          check(response.status() >= 300 && response.status() < 400 && !!location)
          const url = new URL(location, web)
          check(url.origin === web && url.pathname === '/read-only/callback')
          url.searchParams.set('state', 'invalid-local-test-state')
          modified = true
          await route.fulfill({ response, headers: { ...response.headers(), location: url.toString() } })
        }, { times: 1 })
      }
      if (scenario === 'session-expiry') await page.clock.install()
      await login(page)
      check(authorizationValidated)
      if (['wrong-state', 'invalid-id-token', 'invalid-access-token'].includes(scenario)) {
        await page.getByRole('alert').waitFor({ timeout: 30000 })
        await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).waitFor()
        check(modified)
        if (scenario === 'wrong-state') check(exchanges === 0 && identityStatuses.length === 0)
        if (scenario === 'invalid-id-token') check(exchanges === 1 && identityStatuses.length === 0)
        if (scenario === 'invalid-access-token') check(exchanges === 1 && identityStatuses.includes(401))
      } else {
        await page.getByText(/Đã đăng nhập|Phiên báo cáo đã được Backend xác minh/).waitFor({ timeout: 30000 })
        check(identityStatuses.includes(200))
        await page.getByText(user.username, { exact: false }).waitFor()
        await page.getByText('Kiểm toán viên', { exact: false }).waitFor()
        if (scenario === 'login-refresh-logout') {
          await page.reload()
          await page.getByText(/Đã đăng nhập|Phiên báo cáo đã được Backend xác minh/).waitFor()
          check(identityStatuses.filter((status) => status === 200).length >= 2)
          await page.getByRole('button', { name: 'Đăng xuất báo cáo' }).click()
          await page.waitForURL((url) => url.origin === web && url.pathname === '/read-only', { timeout: 30000 })
          await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).waitFor()
        } else {
          const remaining = await page.evaluate(() => {
            const key = Object.keys(sessionStorage).find((item) => item.startsWith('oidc.user:'))
            return key ? JSON.parse(sessionStorage.getItem(key)).expires_at * 1000 - Date.now() : 0
          })
          check(Number.isFinite(remaining) && remaining > 0)
          await page.clock.fastForward(remaining + 2000)
          await page.getByRole('alert').waitFor()
          await page.getByRole('button', { name: 'Đăng nhập báo cáo' }).waitFor()
        }
      }
      console.log(`${scenario}: PASS`)
    } catch {
      failures++
      console.error(`${scenario}: FAIL (sensitive details omitted)`)
    } finally { await context.close() }
  }
} finally { await browser.close() }
if (failures) process.exitCode = 1
