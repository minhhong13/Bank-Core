import { defineConfig, devices } from '@playwright/test'

const port = Number(process.env.PW_E2E_PORT ?? 5271)

export default defineConfig({
  testDir: './e2e',
  outputDir: './test-results/api',
  testMatch: 'api-mode.spec.ts',
  fullyParallel: false,
  reporter: 'list',
  use: {
    baseURL: `http://127.0.0.1:${port}`,
    channel: 'chrome',
    ...devices['Desktop Chrome'],
    trace: 'retain-on-failure',
  },
  webServer: process.env.PW_E2E_EXTERNAL_SERVER === '1' ? undefined : {
    command: `node ./node_modules/vite/bin/vite.js --host 127.0.0.1 --port ${port} --strictPort --bypass-lock`,
    url: `http://127.0.0.1:${port}`,
    reuseExistingServer: false,
    env: { ...process.env, VITE_DATA_SOURCE: 'api', VITE_API_BASE_URL: `http://127.0.0.1:${port}/api/v1` },
  },
})
