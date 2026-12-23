import { defineConfig, devices } from '@playwright/test'

const port = Number(process.env.PW_READONLY_PORT ?? 5272)
export default defineConfig({
  testDir: './e2e', testMatch: 'read-only.spec.ts', outputDir: './test-results/read-only',
  reporter: 'list', use: { baseURL: `http://127.0.0.1:${port}`, channel: 'chrome', ...devices['Desktop Chrome'], trace: 'off' },
  webServer: process.env.PW_E2E_EXTERNAL_SERVER === '1' ? undefined : {
    command: `node ./node_modules/vite/bin/vite.js --host 127.0.0.1 --port ${port} --strictPort --bypass-lock`,
    url: `http://127.0.0.1:${port}`, reuseExistingServer: false,
    env: { ...process.env, VITE_DATA_SOURCE: 'api', VITE_API_BASE_URL: `http://127.0.0.1:${port}/api/v1`,
      VITE_READ_ONLY_OIDC: 'true', VITE_READ_ONLY_IDENTITY: 'true', VITE_READ_ONLY_OIDC_AUTHORITY: 'https://identity.example.invalid',
      VITE_READ_ONLY_OIDC_CLIENT_ID: 'fixture-client', VITE_READ_ONLY_OIDC_SCOPE: 'openid fixture.read' },
  },
})
