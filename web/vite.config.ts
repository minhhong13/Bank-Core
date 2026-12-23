import { defineConfig, type Plugin } from 'vite'
import process from 'node:process'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

// The test runner must verify that it reached its own Vite process.
function e2eReadiness(): Plugin {
  const runId = process.env.BANKCORE_E2E_RUN_ID
  return {
    name: 'bankcore-e2e-readiness',
    configureServer(server) {
      if (!runId) return
      server.middlewares.use((request, response, next) => {
        if (request.method !== 'GET' || request.url !== '/.bankcore-e2e-ready') return next()
        response.setHeader('Content-Type', 'text/plain; charset=utf-8')
        response.setHeader('Cache-Control', 'no-store')
        response.end(runId)
      })
    },
  }
}

export default defineConfig({
  plugins: [react(), tailwindcss(), e2eReadiness()],
})
