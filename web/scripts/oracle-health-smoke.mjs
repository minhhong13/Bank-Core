import { spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { createServer } from 'node:net'
import { fileURLToPath } from 'node:url'
import { setTimeout as delay } from 'node:timers/promises'
import { chromium } from '@playwright/test'

// Starts isolated local processes and checks the real Oracle health indicator through Web.
// The read principal is forced and all package execution and writes are disabled.
const web = fileURLToPath(new URL('../', import.meta.url))
const backend = fileURLToPath(new URL('../../backend/', import.meta.url))
const jar = fileURLToPath(new URL('../../backend/target/bankcore-backend-0.1.0-SNAPSHOT-exec.jar', import.meta.url))

async function freePort() {
  const server = createServer()
  await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve) })
  const port = server.address().port
  await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()))
  return port
}

function launch(command, args, cwd, env) {
  const child = spawn(command, args, { cwd, env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] })
  child.stdout.resume()
  child.stderr.resume()
  child.on('error', () => {})
  return child
}

async function waitFor(url, child) {
  const deadline = Date.now() + 45000
  while (Date.now() < deadline) {
    if (child.exitCode !== null || child.signalCode !== null || child.pid === undefined) throw new Error('Tiến trình kiểm thử đã dừng.')
    try {
      const response = await fetch(url, { signal: AbortSignal.timeout(3000) })
      if (response.ok) return
    } catch { /* The process may still be starting. */ }
    await delay(400)
  }
  throw new Error('Backend hoặc Web chưa sẵn sàng trong thời gian chờ.')
}

async function stop(child) {
  if (!child || child.exitCode !== null || child.signalCode !== null || !child.pid) return
  child.kill()
  await Promise.race([new Promise((resolve) => child.once('close', resolve)), delay(3000)])
}

const apiPort = await freePort()
let webPort = await freePort()
while (webPort === apiPort) webPort = await freePort()
const api = `http://127.0.0.1:${apiPort}`
const webUrl = `http://127.0.0.1:${webPort}`
const env = {
  ...process.env, SERVER_ADDRESS: '127.0.0.1', SERVER_PORT: String(apiPort),
  ORACLE_USERNAME: 'DT08_READ', BANK_ORACLE_ACCESS_MODE: 'read',
  BANK_ORACLE_PACKAGE_EXECUTE_ENABLED: 'false', BANK_ORACLE_WRITE_ENABLED: 'false',
  BANK_READ_API_MODE: 'disabled', BANK_READ_ONLY_REPORTS_ENABLED: 'false', SPRING_PROFILES_ACTIVE: '',
  JWT_HMAC_SECRET_B64: randomBytes(32).toString('base64'), WEB_ALLOWED_ORIGINS: webUrl,
}
let apiProcess, webProcess, browser
try {
  apiProcess = launch('java', ['-jar', jar], backend, env)
  await waitFor(`${api}/actuator/health/readiness`, apiProcess)
  webProcess = launch(process.execPath, ['./node_modules/vite/bin/vite.js', '--host', '127.0.0.1',
    '--port', String(webPort), '--strictPort', '--bypass-lock'], web, {
    ...process.env, VITE_DATA_SOURCE: 'api', VITE_API_BASE_URL: `${api}/api/v1`,
    VITE_ORACLE_OPERATIONS_ENABLED: 'false', VITE_READ_ONLY_OIDC: 'false', VITE_READ_ONLY_IDENTITY: 'false',
  })
  await waitFor(webUrl, webProcess)
  browser = await chromium.launch({ channel: 'chrome', headless: true })
  const page = await browser.newPage()
  await page.goto(webUrl)
  await page.getByText('Oracle đã kết nối', { exact: true }).waitFor({ timeout: 15000 })
  await page.getByRole('button', { name: 'Kiểm tra lại' }).click()
  await page.getByText('Oracle đã kết nối', { exact: true }).waitFor({ timeout: 15000 })
  console.log('PASS: Web → Spring Boot → Oracle (DT08_READ); không ghi dữ liệu.')
} catch (error) {
  console.error(error instanceof Error ? error.message : 'Kiểm tra kết nối thất bại.')
  process.exitCode = 1
} finally {
  await browser?.close()
  await stop(webProcess)
  await stop(apiProcess)
}
