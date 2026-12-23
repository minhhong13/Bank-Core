import { spawn } from 'node:child_process'
import { createServer } from 'node:net'
import { randomUUID } from 'node:crypto'
import { setTimeout as delay } from 'node:timers/promises'
import process from 'node:process'

const mode = process.argv[2]
if (mode !== 'mock' && mode !== 'api' && mode !== 'readonly') {
  console.error('Usage: node scripts/run-e2e.mjs <mock|api|readonly> [Playwright arguments...]')
  process.exit(2)
}

async function availablePort() {
  const server = createServer()
  await new Promise((resolve, reject) => { server.once('error', reject); server.listen(0, '127.0.0.1', resolve) })
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  await new Promise((resolve, reject) => server.close((error) => error ? reject(error) : resolve()))
  if (!port) throw new Error('Không chọn được cổng kiểm thử.')
  return port
}

// Every run owns a fresh port. Fixed ports can belong to another Vite instance.
const port = await availablePort()
const runId = randomUUID()
const config = mode === 'readonly' ? 'playwright.readonly.config.ts' : mode === 'api' ? 'playwright.api.config.ts' : 'playwright.config.ts'
const baseUrl = `http://127.0.0.1:${port}/`
const appEnv = {
  ...process.env,
  BANKCORE_E2E_RUN_ID: runId,
  PW_E2E_PORT: String(port),
  VITE_READ_ONLY_OIDC: 'false',
  VITE_READ_ONLY_IDENTITY: 'false',
  VITE_DATA_SOURCE: mode === 'readonly' ? 'api' : mode,
  ...(mode !== 'mock' ? { VITE_API_BASE_URL: `http://127.0.0.1:${port}/api/v1` } : {}),
  ...(mode === 'readonly' ? { PW_READONLY_PORT: String(port), VITE_READ_ONLY_OIDC: 'true', VITE_READ_ONLY_IDENTITY: 'true',
    VITE_READ_ONLY_OIDC_AUTHORITY: 'https://identity.example.invalid',
    VITE_READ_ONLY_OIDC_CLIENT_ID: 'fixture-client', VITE_READ_ONLY_OIDC_SCOPE: 'openid fixture.read' } : {}),
}

function launch(command, args, env = process.env) {
  return spawn(command, args, {
    cwd: process.cwd(),
    env,
    stdio: 'inherit',
    windowsHide: true,
  })
}

async function waitForServer(child) {
  const deadline = Date.now() + 30_000
  while (Date.now() < deadline) {
    if (child.exitCode !== null) throw new Error(`Vite exited before becoming ready (code ${child.exitCode}).`)
    try {
      const response = await fetch(new URL('/.bankcore-e2e-ready', baseUrl), { signal: AbortSignal.timeout(1_000) })
      if (response.ok && await response.text() === runId && child.exitCode === null) return
    } catch {
      // Keep waiting while Vite starts.
    }
    await delay(250)
  }
  throw new Error(`Timed out waiting for Web at ${baseUrl}.`)
}

async function stop(child) {
  if (child.exitCode !== null) return
  child.kill()
  await Promise.race([
    new Promise((resolve) => child.once('close', resolve)),
    delay(5_000),
  ])
}

const vite = launch(process.execPath, [
  './node_modules/vite/bin/vite.js', '--host', '127.0.0.1', '--port', String(port), '--strictPort', '--bypass-lock',
], appEnv)

let result = 1
try {
  await waitForServer(vite)
  const runner = launch(process.execPath, [
    './node_modules/@playwright/test/cli.js', 'test', '--config', config, ...process.argv.slice(3),
  ], { ...appEnv, PW_E2E_EXTERNAL_SERVER: '1' })
  result = await new Promise((resolve, reject) => {
    runner.once('error', reject)
    runner.once('close', (code, signal) => resolve(code ?? (signal ? 1 : 0)))
  })
} catch (error) {
  console.error(error instanceof Error ? error.message : error)
} finally {
  await stop(vite)
}

process.exitCode = result
